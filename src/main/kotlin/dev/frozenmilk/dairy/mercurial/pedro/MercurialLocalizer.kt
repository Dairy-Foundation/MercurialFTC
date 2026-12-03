package dev.frozenmilk.dairy.mercurial.pedro

import com.pedropathing.localization.Localizer
import com.pedropathing.localization.MotionState
import com.pedropathing.math.Matrix
import com.pedropathing.math.Pose
import com.pedropathing.math.Velocity
import dev.frozenmilk.dairy.mercurial.ftc.i2c.OdometryAdapter
import dev.frozenmilk.dairy.mercurial.ftc.i2c.OdometryReading
import dev.frozenmilk.dairy.mercurial.messaging.SignalSource
import org.firstinspires.ftc.robotcore.external.navigation.DistanceUnit
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * A Pedro [Localizer] fed by Mercurial: [update] takes the newest data its devices have published,
 * and never talks to hardware itself, so it is cheap to call as often as you like.
 *
 * Like every Pedro localizer, use it from one process only (the one running your follower):
 * listen to [updates], and call [update] when they arrive.
 */
interface MercurialLocalizer<U : Any> : Localizer {
    /**
     * Publishes whenever there is new data to update from: a follower can step on it.
     */
    val updates: SignalSource<U>
}

/**
 * The shared part of the localizers built on an [OdometryAdapter] (Pinpoint, OTOS, OctoQuad):
 * converts its readings to Pedro's units, and drops readings taken before the latest pose change.
 */
abstract class OdometryLocalizer internal constructor(
    /**
     * The device's adapter.
     */
    @get:JvmName("odometry")
    val odometry: OdometryAdapter,
    private val unit: DistanceUnit,
) : MercurialLocalizer<OdometryReading> {
    override val updates: SignalSource<OdometryReading>
        get() = odometry.readings

    private var motionState: MotionState = MotionState.ofVelocity(Pose.zero(), Velocity(0.0, 0.0, 0.0))
    private var used: OdometryReading? = null

    // readings from before the newest pose change we asked for are dropped
    @JvmSynthetic
    internal var expectedEpoch = 0

    /**
     * Whether a reading should be used: by default, any reading the device calls healthy.
     */
    protected open fun usable(reading: OdometryReading) = reading.healthy

    /**
     * The device's heading, turned into Pedro's.
     */
    protected open fun headingFromDevice(heading: Double) = heading

    protected open fun headingToDevice(heading: Double) = heading

    override fun update() {
        val reading = odometry.latest() ?: return
        if (reading === used || reading.poseEpoch < expectedEpoch || !usable(reading)) return
        used = reading
        motionState = MotionState.ofVelocity(
            Pose(unit.fromMeters(reading.x), unit.fromMeters(reading.y), headingFromDevice(reading.heading)),
            Velocity(unit.fromMeters(reading.vx), unit.fromMeters(reading.vy), reading.omega),
        )
    }

    override fun setPose(pose: Pose) {
        odometry.setPose(unit.toMeters(pose.x()), unit.toMeters(pose.y()), headingToDevice(pose.heading()))
        expectedEpoch++
        motionState = motionState.withPose(pose)
    }

    override fun state(): MotionState = motionState
}

/**
 * Pedro's dead wheel odometry step: how far, on the field, robot-relative [deltaX], [deltaY] and
 * [deltaRadians] move a robot at [pose], on a constant-curvature arc. Add it to [pose].
 *
 * Adapted from Pedro Pathing's wheel localizers (BSD 3-Clause License, Copyright (c) 2026, Pedro Pathing).
 */
internal fun globalDelta(pose: Pose, deltaX: Double, deltaY: Double, deltaRadians: Double): Pose {
    val prevRotationMatrix = Matrix.rotationTransform(pose.heading())
    val transformation = if (abs(deltaRadians) < 0.001) {
        val term = 1.0 - deltaRadians * deltaRadians / 6.0
        val halfDelta = deltaRadians / 2.0
        Matrix(
            arrayOf(
                doubleArrayOf(term, -halfDelta, 0.0),
                doubleArrayOf(halfDelta, term, 0.0),
                doubleArrayOf(0.0, 0.0, 1.0),
            )
        )
    } else {
        val sinD = sin(deltaRadians)
        val cosD = cos(deltaRadians)
        Matrix(
            arrayOf(
                doubleArrayOf(sinD / deltaRadians, (cosD - 1.0) / deltaRadians, 0.0),
                doubleArrayOf((1.0 - cosD) / deltaRadians, sinD / deltaRadians, 0.0),
                doubleArrayOf(0.0, 0.0, 1.0),
            )
        )
    }
    val robotDeltas = Matrix(arrayOf(doubleArrayOf(deltaX), doubleArrayOf(deltaY), doubleArrayOf(deltaRadians)))
    val global = prevRotationMatrix.times(transformation).times(robotDeltas)
    return Pose(global.get(0, 0), global.get(1, 0), global.get(2, 0))
}
