package dev.frozenmilk.dairy.mercurial.ftc.hub

import com.qualcomm.hardware.lynx.LynxModule
import com.qualcomm.robotcore.hardware.DcMotor
import dev.frozenmilk.dairy.mercurial.ftc.OpModeState
import dev.frozenmilk.dairy.mercurial.messaging.EventSource
import dev.frozenmilk.dairy.mercurial.messaging.Port
import dev.frozenmilk.dairy.mercurial.messaging.SignalPort
import dev.frozenmilk.dairy.mercurial.messaging.SignalSink
import dev.frozenmilk.dairy.mercurial.messaging.SignalSource
import dev.frozenmilk.dairy.mercurial.processes.Adapter
import dev.frozenmilk.dairy.mercurial.processes.BuildWindow
import dev.frozenmilk.dairy.mercurial.processes.Host
import dev.frozenmilk.dairy.mercurial.processes.Scope
import dev.frozenmilk.dairy.mercurial.processes.TimeSource
import org.firstinspires.ftc.robotcore.external.navigation.CurrentUnit
import org.firstinspires.ftc.robotcore.external.navigation.VoltageUnit
import kotlin.math.roundToLong

/**
 * The hardware driver for one USB device (a Control Hub, and any Expansion Hub on its RS485 bus):
 * the only code that writes its outputs or bulk reads its hubs, on that USB device's host.
 *
 * Every [Output] is one of its signal ports: connect a source to it. A cycle:
 * 1. takes each output's latest value, and the opmode's state;
 * 2. decides each output: that value, or its safe value if outputs are disabled
 *    or no source is connected;
 * 3. writes only outputs whose value changed;
 * 4. bulk reads each hub once, timing it (positions, velocities, digital and analog inputs, over-current flags);
 * 5. now and then, reads the battery and the motor currents that were asked for;
 * 6. builds a [Snapshot] and publishes it on [snapshots].
 *
 * It runs free (as fast as the hubs answer) unless given a period.
 * Outputs are enabled while the opmode is running; servos made with `moveInInit` also in init.
 * The link never runs user code and never waits on another process.
 */
class HubLink internal constructor(
    @get:JvmName("serial")
    val serial: String,
    host: Host,
    /**
     * The host I2C adapters on this USB device run on.
     */
    @get:JvmName("i2cHost")
    val i2cHost: Host,
    state: SignalSource<OpModeState>,
    private val time: TimeSource,
    /**
     * 0 to run free, or the cycle period.
     */
    @get:JvmName("periodMillis")
    val periodMillis: Double = 0.0,
    /**
     * How often to read the battery and motor currents.
     */
    @get:JvmName("slowPeriodMillis")
    val slowPeriodMillis: Double = 50.0,
    scope: Scope = BuildWindow.current().scope,
) : Adapter("hub-link-$serial", host, scope) {
    /**
     * One per cycle.
     */
    @get:JvmName("snapshots")
    val snapshots: SignalSource<Snapshot> = signalSource("snapshots", null)

    /**
     * Hubs that stop responding, and come back.
     */
    @get:JvmName("events")
    val events: EventSource<LinkEvent> = eventSource("events")

    private val stateSink: SignalSink<OpModeState> = subscribe(state)

    init {
        // a change of state cycles straight away, so stopping is never a period late
        wakeOn(stateSink)
    }

    //
    // registry: built while building, frozen at setup
    //

    private val registryLock = Any()
    private var frozen = false
    private val hubList = ArrayList<Hub>(2)
    private val claims = HashMap<String, Throwable>()
    private val busSpeeds = HashMap<String, I2cPort>()
    private val outputList = ArrayList<Output>()

    @JvmSynthetic
    internal fun addHub(hub: Hub) = synchronized(registryLock) {
        check(!frozen) { "$name has started: hubs are added while building" }
        hub.index = hubList.size
        hubList.add(hub)
    }

    @JvmSynthetic
    internal fun <D : HubDevice> claim(device: D): D = synchronized(registryLock) {
        check(!frozen) { "$name has started: claim $device while building" }
        val site = Throwable("$device was first claimed here")
        val previous = claims.putIfAbsent(device.claimKey, site)
        if (previous !== null) throw IllegalStateException("$device is already claimed", previous)
        when (device) {
            is Output -> {
                // one source at a time: an output has one driver
                device.attach(signalPort("${device.hub.name}/${device.kind}${device.number}", Port.Need.Optional, Port.Senders.Single))
                if (device is Motor) {
                    device.attachBrake(signalPort("${device.hub.name}/${device.kind}${device.number}/brake", Port.Need.Optional, Port.Senders.Single))
                }
                device.index = outputList.size
                outputList.add(device)
            }

            // every input of a responding hub is read; claims only hand out the keys
            is Encoder, is DigitalInput, is AnalogInput -> {}

            is I2cPort -> {
                val bus = "${device.hub.name}/${device.bus}"
                val other = busSpeeds.putIfAbsent(bus, device)
                if (other !== null && other.speed !== device.speed) {
                    claims.remove(device.claimKey)
                    throw IllegalArgumentException("$device asks for ${device.speed}, but $other asked for ${other.speed} on the same bus")
                }
            }
        }
        device
    }

    //
    // the cycle's own state: host thread only, set up in setup()
    //

    private var hubs = emptyArray<Hub>()
    private var modules = emptyArray<LynxModule>()
    private var outputs = emptyArray<Output>()

    private var lastSent = LongArray(0)
    private var pwmOn = BooleanArray(0)
    private var braking = arrayOfNulls<Boolean>(0)
    private var wasResponding = BooleanArray(0)

    // per hub, per port: what was applied, and the last currents read
    private var motorApplied = emptyArray<DoubleArray>()
    private var servoApplied = emptyArray<DoubleArray>()
    private var currents = emptyArray<DoubleArray>()

    private var cycle = 0L
    private var epoch = 0
    private var battery = Double.NaN
    private var slowCycle = -1L
    private var nextSlow = Long.MIN_VALUE
    private var nextBoundary = Long.MIN_VALUE
    private var lastSample = 0L
    private var averagePeriod = 0.0

    private val periodNanos = (periodMillis * 1_000_000.0).roundToLong().coerceAtLeast(0L)
    private val slowNanos = (slowPeriodMillis * 1_000_000.0).roundToLong().coerceAtLeast(0L)

    @Volatile
    private var latest: Snapshot? = null

    // the last battery reading, for the SDK's voltage sensors (see CachedVoltageSensor)
    @Volatile
    private var latestBattery = Double.NaN

    /**
     * The battery voltage last read, or NaN before the first read. Safe from any thread.
     */
    @JvmSynthetic
    internal fun battery(): Double = latestBattery

    /**
     * The latest snapshot, or null before the first cycle. Safe from any thread.
     */
    fun latest(): Snapshot? = latest

    override fun setup() {
        synchronized(registryLock) {
            frozen = true
            hubs = hubList.toTypedArray()
            outputs = outputList.toTypedArray()
        }
        modules = Array(hubs.size) { hubs[it].module }
        lastSent = LongArray(outputs.size) { UNSENT }
        pwmOn = BooleanArray(outputs.size)
        braking = arrayOfNulls(outputs.size)
        wasResponding = BooleanArray(hubs.size) { true }
        motorApplied = Array(hubs.size) { DoubleArray(4) { Double.NaN } }
        servoApplied = Array(hubs.size) { DoubleArray(6) { Double.NaN } }
        currents = Array(hubs.size) { DoubleArray(4) { Double.NaN } }
        for (module in modules) module.bulkCachingMode = LynxModule.BulkCachingMode.MANUAL
        for (hub in hubs) configure(hub)
    }

    /**
     * Sets the hub's claimed motors and servos up, and forgets what was sent to them.
     */
    private fun configure(hub: Hub) {
        hub.motors.forgetLastKnown()
        hub.servos.forgetLastKnown()
        for (i in outputs.indices) {
            val output = outputs[i]
            if (output.hub !== hub) continue
            lastSent[i] = UNSENT
            pwmOn[i] = false
            braking[i] = null
            when (output) {
                is Motor -> {
                    hub.motors.setMotorMode(output.number, DcMotor.RunMode.RUN_WITHOUT_ENCODER)
                    if (!output.currentAlertAmps.isNaN()) {
                        hub.motors.setMotorCurrentAlert(output.number, output.currentAlertAmps, CurrentUnit.AMPS)
                    }
                }

                is Servo -> output.range?.let { hub.servos.setServoPwmRange(output.number, it) }
            }
        }
    }

    override fun step(now: Long): Long {
        val cycleStart = time.nanos()
        cycle++

        // 1, 2 and 3: decide each output, and write what changed
        val state = stateSink.query() ?: OpModeState.INIT
        for (i in outputs.indices) write(i, outputs[i], state)
        val writesDone = time.nanos()

        // 5, now and then: the battery and the motor currents asked for
        val slow = modules.isNotEmpty() && time.nanos() >= nextSlow
        if (slow) {
            battery = modules[0].getInputVoltage(VoltageUnit.VOLTS)
            latestBattery = battery
            for (output in outputs) {
                if (output is Motor && output.readCurrent && wasResponding[output.hub.index]) {
                    currents[output.hub.index][output.number] = output.hub.motors.getMotorCurrent(output.number, CurrentUnit.AMPS)
                }
            }
            slowCycle = cycle
            nextSlow = time.nanos() + slowNanos
        }

        // 4. a bulk read per hub
        var first: HubSample? = null
        var second: HubSample? = null
        val more = if (hubs.size > 2) arrayOfNulls<HubSample>(hubs.size - 2) else null
        for (m in hubs.indices) {
            val sample = read(m)
            when (m) {
                0 -> first = sample
                1 -> second = sample
                else -> more!![m - 2] = sample
            }
        }

        // prediction, from the first hub's sample times
        var predicted = 0L
        if (first !== null) {
            val sample = first.requestNanos + (first.responseNanos - first.requestNanos) / 2
            if (lastSample != 0L) {
                val period = (sample - lastSample).toDouble()
                averagePeriod = if (averagePeriod == 0.0) period else averagePeriod * 0.9 + period * 0.1
            }
            lastSample = sample
            predicted = sample + averagePeriod.toLong()
        }

        // 6. publish
        val end = time.nanos()
        val overran = periodNanos > 0L && nextBoundary != Long.MIN_VALUE && end > nextBoundary + periodNanos
        @Suppress("UNCHECKED_CAST")
        val snapshot = Snapshot(
            this, cycle, epoch, state === OpModeState.LOOP, cycleStart, writesDone,
            first, second, more as Array<HubSample>?,
            battery, slowCycle, overran, predicted,
        )
        latest = snapshot
        publish(snapshots, snapshot)

        if (periodNanos == 0L) return cycleStart + MIN_CYCLE_NANOS
        // the next boundary after now, skipping any we missed
        nextBoundary = if (nextBoundary == Long.MIN_VALUE) cycleStart + periodNanos else nextBoundary + periodNanos
        if (nextBoundary <= end) nextBoundary += ((end - nextBoundary) / periodNanos + 1) * periodNanos
        return nextBoundary
    }

    /**
     * Bulk reads hub [m], into a sample of every port.
     */
    private fun read(m: Int): HubSample {
        val request = time.nanos()
        val data = modules[m].bulkData
        val response = time.nanos()
        val ok = !data.isFake && !modules[m].isNotResponding
        respondingChanged(m, ok)
        val motors = motorApplied[m]
        val servos = servoApplied[m]
        val amps = currents[m]
        if (!ok) {
            return HubSample(
                request, response, false,
                0, 0, 0, 0, 0, 0, 0, 0, 0, 0.0, 0.0, 0.0, 0.0, 0,
                amps[0], amps[1], amps[2], amps[3],
                motors[0], motors[1], motors[2], motors[3],
                servos[0], servos[1], servos[2], servos[3], servos[4], servos[5],
            )
        }
        var digital = 0
        for (channel in 0 until 8) if (data.getDigitalChannelState(channel)) digital = digital or (1 shl channel)
        var overCurrent = 0
        for (port in 0 until 4) if (data.isMotorOverCurrent(port)) overCurrent = overCurrent or (1 shl port)
        return HubSample(
            request, response, true,
            data.getMotorCurrentPosition(0), data.getMotorCurrentPosition(1),
            data.getMotorCurrentPosition(2), data.getMotorCurrentPosition(3),
            data.getMotorVelocity(0), data.getMotorVelocity(1), data.getMotorVelocity(2), data.getMotorVelocity(3),
            digital,
            data.getAnalogInputVoltage(0), data.getAnalogInputVoltage(1),
            data.getAnalogInputVoltage(2), data.getAnalogInputVoltage(3),
            overCurrent,
            amps[0], amps[1], amps[2], amps[3],
            motors[0], motors[1], motors[2], motors[3],
            servos[0], servos[1], servos[2], servos[3], servos[4], servos[5],
        )
    }

    /**
     * The value driving [output], or null if nothing does.
     */
    private fun driven(output: Output): Double? {
        val port = output.port
        // a source whose owner has exited is disconnected, and its last value no longer counts
        if (port.senderCount == 0) return null
        return port.query()
    }

    private fun write(i: Int, output: Output, state: OpModeState) {
        when (output) {
            is Motor -> {
                // zero power behaviour: the brake port's source, or the motor's default
                val brake = (if (output.brake.senderCount > 0) output.brake.query() else null)
                    ?: (output.zeroPowerBehavior === DcMotor.ZeroPowerBehavior.BRAKE)
                if (brake != braking[i]) {
                    output.hub.motors.setMotorZeroPowerBehavior(
                        output.number,
                        if (brake) DcMotor.ZeroPowerBehavior.BRAKE else DcMotor.ZeroPowerBehavior.FLOAT,
                    )
                    braking[i] = brake
                }
                val value = if (state === OpModeState.LOOP) driven(output) else null
                val power = if (value !== null && !value.isNaN()) output.toNative(value) else output.safeNative
                val quantised = (power * 32767.0).roundToLong()
                if (quantised != lastSent[i]) {
                    output.hub.motors.setMotorPower(output.number, power)
                    lastSent[i] = quantised
                }
                motorApplied[output.hub.index][output.number] = power
            }

            is Servo -> {
                val enabled = state === OpModeState.LOOP || (state === OpModeState.INIT && output.moveInInit)
                val value = if (enabled) driven(output) else null
                val position = if (value !== null && !value.isNaN()) output.toNative(value) else when (val safe = output.safe) {
                    ServoSafe.Hold -> return
                    ServoSafe.Disable -> Double.NaN
                    is ServoSafe.Position -> output.toNative(safe.position)
                }
                if (position.isNaN()) {
                    if (pwmOn[i]) {
                        output.hub.servos.setServoPwmDisable(output.number)
                        pwmOn[i] = false
                        lastSent[i] = UNSENT
                    }
                    servoApplied[output.hub.index][output.number] = Double.NaN
                    return
                }
                val quantised = (position * 10_000.0).roundToLong()
                if (quantised != lastSent[i] || !pwmOn[i]) {
                    // setting a position also enables the servo's PWM
                    output.hub.servos.setServoPosition(output.number, position)
                    lastSent[i] = quantised
                    pwmOn[i] = true
                }
                servoApplied[output.hub.index][output.number] = position
            }
        }
    }

    private fun respondingChanged(m: Int, responding: Boolean) {
        if (responding == wasResponding[m]) return
        wasResponding[m] = responding
        val hub = hubs[m]
        if (!responding) {
            publish(events, LinkEvent.NotResponding(hub, cycle))
            return
        }
        // back: it may have reset, losing its configuration and outputs
        epoch++
        configure(hub)
        publish(events, LinkEvent.HubReset(hub, epoch))
    }

    override fun teardown() {
        var failure: Throwable? = null
        for (output in outputs) {
            try {
                when (output) {
                    is Motor -> output.hub.motors.setMotorPower(output.number, 0.0)
                    is Servo -> when (val safe = output.safe) {
                        ServoSafe.Hold -> {}
                        ServoSafe.Disable -> output.hub.servos.setServoPwmDisable(output.number)
                        is ServoSafe.Position -> output.hub.servos.setServoPosition(output.number, output.toNative(safe.position))
                    }
                }
            } catch (t: Throwable) {
                if (failure === null) failure = t else failure.addSuppressed(t)
            }
        }
        // hand bulk caching back to the SDK's automatic mode
        for (module in modules) {
            try {
                module.bulkCachingMode = LynxModule.BulkCachingMode.AUTO
            } catch (t: Throwable) {
                if (failure === null) failure = t else failure.addSuppressed(t)
            }
        }
        if (failure !== null) throw failure
    }

    private companion object {
        const val UNSENT = Long.MIN_VALUE

        // a free-running link still yields a little, should every hub answer instantly
        const val MIN_CYCLE_NANOS = 500_000L
    }
}
