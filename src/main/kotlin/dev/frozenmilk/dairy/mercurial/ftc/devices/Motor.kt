package dev.frozenmilk.dairy.mercurial.ftc.devices

import com.qualcomm.robotcore.hardware.DcMotorEx
import dev.frozenmilk.dairy.mercurial.ftc.Placed
import dev.frozenmilk.dairy.mercurial.messaging.Port
import dev.frozenmilk.dairy.mercurial.messaging.SignalPort
import dev.frozenmilk.dairy.mercurial.messaging.SignalSink
import dev.frozenmilk.dairy.mercurial.messaging.SignalSource
import dev.frozenmilk.dairy.mercurial.processes.BuildWindow
import dev.frozenmilk.dairy.mercurial.processes.Scope
import java.util.function.Consumer
import kotlin.math.abs

/**
 * A motor. Set its power with [setPower] from anywhere, or connect a source of powers to [power];
 * the latest one wins.
 *
 * While something subscribes to [position] or [velocity] they are read every [periodMillis].
 * The motor is stopped when this adapter exits.
 */
class Motor @JvmOverloads constructor(
    name: String,
    placed: Placed<DcMotorEx>,
    private val configure: Consumer<DcMotorEx>? = null,
    periodMillis: Double = 5.0,
    scope: Scope = BuildWindow.current().scope,
) : DeviceAdapter<DcMotorEx>(name, placed, periodMillis, scope) {
    /**
     * Powers from -1 to 1. Any number of sources may be connected.
     */
    @get:JvmName("power")
    val power: SignalPort<Double> = signalPort("power", Port.Need.Optional, Port.Senders.Multiple)

    /**
     * The encoder position, in ticks. Read while subscribed.
     */
    @get:JvmName("position")
    val position: SignalSource<Int> = signalSource("position", null)

    /**
     * The encoder velocity, in ticks per second. Read while subscribed.
     */
    @get:JvmName("velocity")
    val velocity: SignalSource<Double> = signalSource("velocity", null)

    private val direct: SignalSink<Double> = signalSink()

    // owner context
    private var lastFromPort: Any? = null
    private var written = Double.NaN

    init {
        wakeOn(power)
        wakeOn(direct)
    }

    /**
     * Sets the motor's power, from -1 to 1. Safe from any thread.
     */
    fun setPower(power: Double) = direct.send(power)

    override fun setup() {
        configure?.accept(device)
    }

    override fun step(now: Long): Long {
        // boxed values: identity tells a new message from the one already applied
        val fromPort = power.query()
        var next = if (fromPort !== null && (fromPort as Any) !== lastFromPort) fromPort else null
        lastFromPort = fromPort
        direct.poll()?.let { next = it }
        next?.let { write(it) }

        if (isListened) {
            publish(position, device.currentPosition)
            publish(velocity, device.velocity)
        }
        return sample(now)
    }

    private fun write(power: Double) {
        val clamped = power.coerceIn(-1.0, 1.0)
        if (abs(clamped - written) < 1e-4) return
        written = clamped
        device.power = clamped
    }

    override fun teardown() {
        device.power = 0.0
    }
}
