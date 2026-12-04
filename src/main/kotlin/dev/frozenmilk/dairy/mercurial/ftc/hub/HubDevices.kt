package dev.frozenmilk.dairy.mercurial.ftc.hub

import com.qualcomm.hardware.lynx.LynxI2cDeviceSynch
import com.qualcomm.robotcore.hardware.DcMotor
import com.qualcomm.robotcore.hardware.DcMotorSimple
import com.qualcomm.robotcore.hardware.PwmControl
import dev.frozenmilk.dairy.mercurial.messaging.SignalPort
import com.qualcomm.robotcore.hardware.Servo as SdkServo

/**
 * A resource on a hub: an immutable description, made by the hub's factory methods.
 * Inputs are keys into a [Snapshot]; outputs are ports of the hub link, which you connect a source to.
 */
sealed class HubDevice(
    @get:JvmName("hub")
    val hub: Hub,
    /**
     * The port, channel or bus number on the hub.
     */
    @get:JvmName("number")
    val number: Int,
) {
    // position in the link's list of devices of this kind
    @get:JvmSynthetic
    internal var index = -1

    internal abstract val kind: String

    internal open val claimKey: String
        get() = "${hub.name}/$kind/$number"

    override fun toString() = "$kind $number on ${hub.name}"
}

/**
 * Something the hub link writes: a [Motor] or a [Servo].
 *
 * Connect one source to its [port] (`scope.connect(shooter.power, motor.port)`): the hub link reads
 * the latest value every cycle. It takes one source at a time, so only one process ever drives an output.
 * With no source connected (or once that source's owner exits) it goes to its safe value.
 */
sealed class Output(hub: Hub, number: Int) : HubDevice(hub, number) {
    private var portOrNull: SignalPort<Double>? = null

    /**
     * The hub link's input for this output.
     */
    @get:JvmName("port")
    val port: SignalPort<Double>
        get() = checkNotNull(portOrNull) { "$this has no port yet" }

    @JvmSynthetic
    internal fun attach(port: SignalPort<Double>) {
        portOrNull = port
    }

    /**
     * From a value a source publishes to the value the hub is sent.
     */
    @JvmSynthetic
    internal abstract fun toNative(value: Double): Double
}

/**
 * A motor port, driven by power from -1 to 1 (the hub's own constant-power mode: there is no
 * velocity or position control on the hub; close those loops in your own processes).
 */
class Motor internal constructor(
    hub: Hub,
    number: Int,
    @get:JvmName("direction")
    val direction: DcMotorSimple.Direction,
    @get:JvmName("zeroPowerBehavior")
    val zeroPowerBehavior: DcMotor.ZeroPowerBehavior,
    /**
     * The power it gets while nothing drives it, or outputs are disabled.
     */
    @get:JvmName("safePower")
    val safePower: Double,
    /**
     * Whether to read its current (an extra command per motor, so only every few cycles).
     */
    @get:JvmName("readCurrent")
    val readCurrent: Boolean,
    /**
     * The current, in amps, above which the hub reports it as over current; NaN for the hub's default.
     */
    @get:JvmName("currentAlertAmps")
    val currentAlertAmps: Double,
) : Output(hub, number) {
    override val kind get() = "motor"

    private var brakeOrNull: SignalPort<Boolean>? = null

    /**
     * Whether the motor brakes at zero power (true) or floats (false). Connect a source to switch
     * it while running; with none connected it follows [zeroPowerBehavior].
     */
    @get:JvmName("brake")
    val brake: SignalPort<Boolean>
        get() = checkNotNull(brakeOrNull) { "$this has no brake port yet" }

    @JvmSynthetic
    internal fun attachBrake(port: SignalPort<Boolean>) {
        brakeOrNull = port
    }

    private val sign = if (direction === DcMotorSimple.Direction.REVERSE) -1.0 else 1.0

    @JvmSynthetic
    internal val safeNative = toNative(safePower)

    override fun toNative(value: Double) = value.coerceIn(-1.0, 1.0) * sign
}

/**
 * What a servo does while nothing drives it, or outputs are disabled.
 */
sealed class ServoSafe {
    /**
     * Keeps the last position it was sent.
     */
    object Hold : ServoSafe()

    /**
     * Stops sending a PWM signal, so the servo goes limp.
     */
    object Disable : ServoSafe()

    /**
     * Moves to [position].
     */
    class Position(@get:JvmName("position") val position: Double) : ServoSafe()

    companion object {
        @JvmStatic
        fun hold(): ServoSafe = Hold

        @JvmStatic
        fun disable(): ServoSafe = Disable

        @JvmStatic
        fun position(position: Double): ServoSafe = Position(position)
    }
}

/**
 * A servo port, driven by position from 0 to 1.
 */
class Servo internal constructor(
    hub: Hub,
    number: Int,
    @get:JvmName("direction")
    val direction: SdkServo.Direction,
    @get:JvmName("safe")
    val safe: ServoSafe,
    /**
     * Whether it may move before start. Motors never do.
     */
    @get:JvmName("moveInInit")
    val moveInInit: Boolean,
    /**
     * The pulse widths positions 0 and 1 map to, or null for the hub's default.
     */
    @get:JvmName("range")
    val range: PwmControl.PwmRange?,
) : Output(hub, number) {
    override val kind get() = "servo"

    override fun toNative(value: Double): Double {
        val clamped = value.coerceIn(0.0, 1.0)
        return if (direction === SdkServo.Direction.REVERSE) 1.0 - clamped else clamped
    }
}

/**
 * A motor port's encoder. Separate from the [Motor] on the same port:
 * you can read an encoder whose motor port drives something else, or nothing.
 */
class Encoder internal constructor(
    hub: Hub,
    number: Int,
    @get:JvmName("direction")
    val direction: DcMotorSimple.Direction,
) : HubDevice(hub, number) {
    override val kind get() = "encoder"

    @JvmSynthetic
    internal val sign = if (direction === DcMotorSimple.Direction.REVERSE) -1 else 1
}

/**
 * A digital channel, read as an input.
 */
class DigitalInput internal constructor(hub: Hub, number: Int) : HubDevice(hub, number) {
    override val kind get() = "digital channel"
}

/**
 * An analog input channel.
 */
class AnalogInput internal constructor(hub: Hub, number: Int) : HubDevice(hub, number) {
    override val kind get() = "analog input"
}

/**
 * One I2C device: an address on one of the hub's I2C buses. Give it to an
 * [dev.frozenmilk.dairy.mercurial.ftc.i2c.I2cAdapter], which owns the device and talks to it
 * on its USB device's I2C host.
 */
class I2cPort internal constructor(
    hub: Hub,
    bus: Int,
    /**
     * The device's 7-bit address.
     */
    @get:JvmName("address")
    val address: Int,
    /**
     * The bus's speed. Every device on a bus must ask for the same speed.
     */
    @get:JvmName("speed")
    val speed: LynxI2cDeviceSynch.BusSpeed,
    /**
     * The SDK's own client for the device, when it was taken over from the robot configuration:
     * the device's adapter talks through it, and leaves it open for the SDK afterwards.
     */
    @get:JvmSynthetic
    internal val taken: LynxI2cDeviceSynch? = null,
) : HubDevice(hub, bus) {
    override val kind get() = "i2c device"

    override val claimKey get() = "${hub.name}/i2c/$number/$address"

    /**
     * The bus number.
     */
    @get:JvmName("bus")
    val bus: Int
        get() = number

    override fun toString() = "I2C device 0x%02x on bus %d of %s".format(address, number, hub.name)
}
