package dev.frozenmilk.dairy.mercurial.pedro

import com.pedropathing.config.ConfigVar
import com.pedropathing.config.Configuration
import com.pedropathing.localization.MotionState
import com.pedropathing.math.Pose
import com.pedropathing.math.Velocity
import com.pedropathing.utils.Angle
import com.qualcomm.robotcore.hardware.DcMotorSimple
import com.qualcomm.robotcore.hardware.ImuOrientationOnRobot
import dev.frozenmilk.dairy.mercurial.ftc.Hardware
import dev.frozenmilk.dairy.mercurial.ftc.hub.Encoder
import dev.frozenmilk.dairy.mercurial.ftc.hub.Snapshot
import dev.frozenmilk.dairy.mercurial.ftc.i2c.ImuAdapter
import dev.frozenmilk.dairy.mercurial.ftc.i2c.ImuReading
import dev.frozenmilk.dairy.mercurial.messaging.SignalSource
import kotlin.math.abs

/*
 * Pedro's dead wheel localizers, on Mercurial: encoder positions come from the hub link's snapshots
 * (so every update uses one bulk read, timed by its sample times), and IMU headings from an
 * [ImuAdapter] on the hub's I2C thread.
 *
 * Adapted from Pedro Pathing's `TwoWheelLocalizer`, `ThreeWheelLocalizer` and `ThreeWheelIMULocalizer`
 * (BSD 3-Clause License, Copyright (c) 2026, Pedro Pathing).
 */

private fun direction(multiplier: Double) =
    if (multiplier < 0.0) DcMotorSimple.Direction.REVERSE else DcMotorSimple.Direction.FORWARD

/**
 * Tracks encoder deltas between snapshots. Encoders can't be reset on the hub (the link owns the
 * motor modes), so a reset starts counting from the current positions instead.
 */
internal class WheelEncoders(private val encoders: Array<Encoder>) {
    private val link = encoders[0].hub.link

    init {
        require(encoders.all { it.hub.link === link }) { "dead wheel encoders must all be on one USB device" }
    }

    val updates: SignalSource<Snapshot> get() = link.snapshots

    private var last: Snapshot? = null
    private var rebase = true
    private val previous = IntArray(encoders.size)
    val deltas = DoubleArray(encoders.size)
    var seconds = 0.0
        private set

    /**
     * Takes the newest snapshot. False if there was nothing new to move by.
     */
    fun update(): Boolean {
        val snapshot = link.latest() ?: return false
        val last = last
        if (snapshot === last) return false
        this.last = snapshot
        // after a reset, or a hub reset (which zeroes its encoders), count from here
        if (rebase || last === null || snapshot.epoch != last.epoch) {
            rebase = false
            for (i in encoders.indices) previous[i] = snapshot.position(encoders[i])
            return false
        }
        for (i in encoders.indices) {
            val position = snapshot.position(encoders[i])
            deltas[i] = (position - previous[i]).toDouble()
            previous[i] = position
        }
        seconds = (snapshot.sampleTime(encoders[0]) - last.sampleTime(encoders[0])) / 1e9
        return seconds > 0.0
    }

    fun reset() {
        rebase = true
    }
}

/**
 * Tracks the IMU's heading changes, dropping readings from before a yaw reset.
 */
internal class ImuHeading(@JvmField val imu: ImuAdapter) {
    private var expectedEpoch = 0
    private var previous = Double.NaN
    private var used: ImuReading? = null

    /**
     * The heading change since the last call, or 0 if there is no new usable reading.
     */
    fun delta(): Double {
        val reading = imu.latest() ?: return 0.0
        if (reading === used || reading.yawEpoch < expectedEpoch) return 0.0
        used = reading
        val current = Angle.normalize(reading.yaw)
        val previous = previous
        this.previous = current
        if (previous.isNaN()) return 0.0
        return Angle.turnDirection(previous, current) * Angle.smallestDifference(current, previous)
    }

    fun reset() {
        imu.resetYaw()
        expectedEpoch++
        previous = Double.NaN
    }
}

/**
 * The shared part of the dead wheel localizers.
 */
abstract class WheelLocalizer internal constructor(
    internal val wheels: WheelEncoders,
) : MercurialLocalizer<Snapshot> {
    override val updates: SignalSource<Snapshot> get() = wheels.updates

    private var current: Pose = Pose.zero()
    private var motionState: MotionState = MotionState.ofVelocity(current, Velocity(0.0, 0.0, 0.0))

    /**
     * The robot-relative move since the last update: x, y and heading. Null for none.
     */
    internal abstract fun step(): DoubleArray?

    override fun update() {
        if (!wheels.update()) return
        val move = step() ?: return
        val delta = globalDelta(current, move[0], move[1], move[2])
        current = current.plus(delta)
        moved(delta.heading())
        val seconds = wheels.seconds
        motionState = MotionState.ofVelocity(current, Velocity(delta.x() / seconds, delta.y() / seconds, delta.heading() / seconds))
    }

    internal open fun moved(headingDelta: Double) {}

    override fun setPose(pose: Pose) {
        current = pose
        wheels.reset()
        motionState = motionState.withPose(pose)
    }

    override fun state(): MotionState = motionState

    override fun reset() {
        wheels.reset()
        current = Pose.zero()
    }
}

/**
 * Pedro's `TwoWheelLocalizer`, on Mercurial: two dead wheels and the hub's IMU.
 */
class MercurialTwoWheelLocalizer(hardware: Hardware, config: MercurialTwoWheelConfig) : WheelLocalizer(
    WheelEncoders(
        arrayOf(
            hardware.encoder(config.xPodName.get(), direction(config.xPodDirection.get())),
            hardware.encoder(config.yPodName.get(), direction(config.yPodDirection.get())),
        )
    )
) {
    private val forwardTicksToInches = config.forwardTicksToInches.get()
    private val strafeTicksToInches = config.strafeTicksToInches.get()
    private val xPodOffset = config.xPodOffset.get()
    private val yPodOffset = config.yPodOffset.get()
    private val heading = ImuHeading(ImuAdapter(hardware.hub(config.imuHub.get()), config.imuOrientation.get()))

    /**
     * The IMU this localizer reads.
     */
    @get:JvmName("imu")
    val imu: ImuAdapter get() = heading.imu

    override fun step(): DoubleArray {
        val deltaRadians = heading.delta()
        return doubleArrayOf(
            forwardTicksToInches * wheels.deltas[0] - xPodOffset * deltaRadians,
            strafeTicksToInches * wheels.deltas[1] - yPodOffset * deltaRadians,
            deltaRadians,
        )
    }

    override fun reset() {
        super.reset()
        heading.reset()
    }
}

/**
 * Pedro's `ThreeWheelLocalizer`, on Mercurial: three dead wheels.
 */
open class MercurialThreeWheelLocalizer internal constructor(
    wheels: WheelEncoders,
    private val leftPodY: Double,
    private val rightPodY: Double,
    private val strafePodX: Double,
    private val forwardTicksToInches: Double,
    private val strafeTicksToInches: Double,
    private val turnTicksToRadians: Double,
) : WheelLocalizer(wheels) {
    constructor(hardware: Hardware, config: MercurialThreeWheelConfig) : this(
        WheelEncoders(
            arrayOf(
                hardware.encoder(config.leftEncoderName.get(), direction(config.leftEncoderDirection.get())),
                hardware.encoder(config.rightEncoderName.get(), direction(config.rightEncoderDirection.get())),
                hardware.encoder(config.strafeEncoderName.get(), direction(config.strafeEncoderDirection.get())),
            )
        ),
        config.leftPodY.get(),
        config.rightPodY.get(),
        config.strafePodX.get(),
        config.forwardTicksToInches.get(),
        config.strafeTicksToInches.get(),
        config.turnTicksToRadians.get(),
    )

    /**
     * The total heading turned through, without wrapping.
     */
    var totalHeading = 0.0
        private set

    /**
     * The heading change for this step, from the wheels.
     */
    internal open fun turn(wheelRadians: Double) = wheelRadians

    override fun step(): DoubleArray {
        val deltaLeft = wheels.deltas[0]
        val deltaRight = wheels.deltas[1]
        val deltaStrafe = wheels.deltas[2]
        val podYDiff = leftPodY - rightPodY
        return doubleArrayOf(
            forwardTicksToInches * (deltaRight * leftPodY - deltaLeft * rightPodY) / podYDiff,
            strafeTicksToInches * (deltaStrafe - strafePodX * ((deltaRight - deltaLeft) / podYDiff)),
            turn(turnTicksToRadians * (deltaRight - deltaLeft) / podYDiff),
        )
    }

    override fun moved(headingDelta: Double) {
        totalHeading += headingDelta
    }

    override fun reset() {
        super.reset()
        totalHeading = 0.0
    }
}

/**
 * Pedro's `ThreeWheelIMULocalizer`, on Mercurial: three dead wheels, with the hub's IMU for heading
 * whenever it reports a turn.
 */
class MercurialThreeWheelIMULocalizer(hardware: Hardware, config: MercurialThreeWheelIMUConfig) : MercurialThreeWheelLocalizer(
    WheelEncoders(
        arrayOf(
            hardware.encoder(config.leftEncoderName.get(), direction(config.leftEncoderDirection.get())),
            hardware.encoder(config.rightEncoderName.get(), direction(config.rightEncoderDirection.get())),
            hardware.encoder(config.strafeEncoderName.get(), direction(config.strafeEncoderDirection.get())),
        )
    ),
    config.leftPodY.get(),
    config.rightPodY.get(),
    config.strafePodX.get(),
    config.forwardTicksToInches.get(),
    config.strafeTicksToInches.get(),
    config.turnTicksToRadians.get(),
) {
    private val heading = ImuHeading(ImuAdapter(hardware.hub(config.imuHub.get()), config.imuOrientation.get()))
    private val useIMU = config.useIMU.get()

    /**
     * The IMU this localizer reads.
     */
    @get:JvmName("imu")
    val imu: ImuAdapter get() = heading.imu

    override fun turn(wheelRadians: Double): Double {
        val imuRadians = heading.delta()
        return if (useIMU && Angle.smallestDifference(0.0, imuRadians) > 0.00005) imuRadians else wheelRadians
    }

    override fun reset() {
        super.reset()
        heading.reset()
    }
}

/**
 * [MercurialTwoWheelLocalizer]'s configuration: Pedro's `TwoWheelConfig`, with the encoders named by
 * their motor ports' configured names, and the hub IMU's orientation in place of a `CustomIMU`.
 */
class MercurialTwoWheelConfig(config: Configuration<MercurialTwoWheelConfig>) {
    @JvmField val xPodName: ConfigVar<String> = ConfigVar.required()
    @JvmField val yPodName: ConfigVar<String> = ConfigVar.required()
    @JvmField val imuHub: ConfigVar<String> = ConfigVar.of("Control Hub")
    @JvmField val imuOrientation: ConfigVar<ImuOrientationOnRobot> = ConfigVar.required()
    @JvmField val xPodOffset: ConfigVar<Double> = ConfigVar.required()
    @JvmField val yPodOffset: ConfigVar<Double> = ConfigVar.required()
    @JvmField val forwardTicksToInches: ConfigVar<Double> = ConfigVar.required()
    @JvmField val strafeTicksToInches: ConfigVar<Double> = ConfigVar.required()

    /**
     * 1 or -1.
     */
    @JvmField val xPodDirection: ConfigVar<Double> = ConfigVar.required()
    @JvmField val yPodDirection: ConfigVar<Double> = ConfigVar.required()

    init {
        config.configure(this)
    }
}

/**
 * [MercurialThreeWheelLocalizer]'s configuration: Pedro's `ThreeWheelConfig`, with the encoders named
 * by their motor ports' configured names.
 */
class MercurialThreeWheelConfig(config: Configuration<MercurialThreeWheelConfig>) {
    @JvmField val leftEncoderName: ConfigVar<String> = ConfigVar.required()
    @JvmField val rightEncoderName: ConfigVar<String> = ConfigVar.required()
    @JvmField val strafeEncoderName: ConfigVar<String> = ConfigVar.required()
    @JvmField val leftPodY: ConfigVar<Double> = ConfigVar.required()
    @JvmField val rightPodY: ConfigVar<Double> = ConfigVar.required()
    @JvmField val strafePodX: ConfigVar<Double> = ConfigVar.required()
    @JvmField val forwardTicksToInches: ConfigVar<Double> = ConfigVar.required()
    @JvmField val strafeTicksToInches: ConfigVar<Double> = ConfigVar.required()
    @JvmField val turnTicksToRadians: ConfigVar<Double> = ConfigVar.required()

    /**
     * 1 or -1.
     */
    @JvmField val leftEncoderDirection: ConfigVar<Double> = ConfigVar.required()
    @JvmField val rightEncoderDirection: ConfigVar<Double> = ConfigVar.required()
    @JvmField val strafeEncoderDirection: ConfigVar<Double> = ConfigVar.required()

    init {
        config.configure(this)
    }
}

/**
 * [MercurialThreeWheelIMULocalizer]'s configuration: Pedro's `ThreeWheelIMUConfig`, with the encoders
 * named by their motor ports' configured names, and the hub IMU's orientation in place of a `CustomIMU`.
 */
class MercurialThreeWheelIMUConfig(config: Configuration<MercurialThreeWheelIMUConfig>) {
    @JvmField val leftEncoderName: ConfigVar<String> = ConfigVar.required()
    @JvmField val rightEncoderName: ConfigVar<String> = ConfigVar.required()
    @JvmField val strafeEncoderName: ConfigVar<String> = ConfigVar.required()
    @JvmField val imuHub: ConfigVar<String> = ConfigVar.of("Control Hub")
    @JvmField val imuOrientation: ConfigVar<ImuOrientationOnRobot> = ConfigVar.required()
    @JvmField val leftPodY: ConfigVar<Double> = ConfigVar.required()
    @JvmField val rightPodY: ConfigVar<Double> = ConfigVar.required()
    @JvmField val strafePodX: ConfigVar<Double> = ConfigVar.required()
    @JvmField val forwardTicksToInches: ConfigVar<Double> = ConfigVar.required()
    @JvmField val strafeTicksToInches: ConfigVar<Double> = ConfigVar.required()
    @JvmField val turnTicksToRadians: ConfigVar<Double> = ConfigVar.required()
    @JvmField val leftEncoderDirection: ConfigVar<Double> = ConfigVar.required()
    @JvmField val rightEncoderDirection: ConfigVar<Double> = ConfigVar.required()
    @JvmField val strafeEncoderDirection: ConfigVar<Double> = ConfigVar.required()

    /**
     * Whether to take heading from the IMU (when it reports a turn) rather than the wheels.
     */
    @JvmField val useIMU: ConfigVar<Boolean> = ConfigVar.of(true)

    init {
        config.configure(this)
    }
}
