package dev.frozenmilk.dairy.mercurial.ftc.i2c

import dev.frozenmilk.dairy.mercurial.ftc.hub.I2cPort
import dev.frozenmilk.dairy.mercurial.messaging.EventSource
import dev.frozenmilk.dairy.mercurial.processes.BuildWindow
import dev.frozenmilk.dairy.mercurial.processes.Scope

/**
 * One odometry read, from any odometry device: pose in metres and radians (field-relative, as the
 * device tracks it), velocities in metres and radians per second, and when the read was taken.
 */
class OdometryReading internal constructor(
    @get:JvmName("x") val x: Double,
    @get:JvmName("y") val y: Double,
    @get:JvmName("heading") val heading: Double,
    @get:JvmName("vx") val vx: Double,
    @get:JvmName("vy") val vy: Double,
    @get:JvmName("omega") val omega: Double,
    /**
     * Whether the device reported itself working (faults show up here, never as exceptions).
     */
    @get:JvmName("healthy") val healthy: Boolean,
    /**
     * The device's own status, as one of its driver's status values.
     */
    @get:JvmName("status") val status: Enum<*>,
    /**
     * Counts up every time a command changes the pose, so a consumer can drop a reading that was
     * in flight when the pose changed.
     */
    @get:JvmName("poseEpoch") val poseEpoch: Int,
    @get:JvmName("sequence") val sequence: Long,
    @get:JvmName("requestNanos") val requestNanos: Long,
    @get:JvmName("completionNanos") val completionNanos: Long,
) {
    /**
     * The midpoint of the read.
     */
    @get:JvmName("sampleNanos")
    val sampleNanos: Long
        get() = requestNanos + (completionNanos - requestNanos) / 2

    override fun toString() = "Odometry(%.3f m, %.3f m, %.3f rad, %s)".format(x, y, heading, status)
}

/**
 * Events from an odometry device.
 */
sealed class OdometryEvent {
    class StatusChanged internal constructor(
        @get:JvmName("from") val from: Enum<*>?,
        @get:JvmName("to") val to: Enum<*>,
    ) : OdometryEvent() {
        override fun toString() = "odometry status $from -> $to"
    }

    class PoseChanged internal constructor(@get:JvmName("poseEpoch") val poseEpoch: Int) : OdometryEvent() {
        override fun toString() = "odometry pose changed (epoch $poseEpoch)"
    }
}

/**
 * The base of every odometry driver ([PinpointAdapter], [OtosAdapter], [OctoQuadAdapter]),
 * so code that only needs a pose doesn't depend on the device.
 */
abstract class OdometryAdapter @JvmOverloads constructor(
    name: String,
    port: I2cPort,
    periodMillis: Double = 5.0,
    scope: Scope = BuildWindow.current().scope,
) : I2cAdapter<OdometryReading>(name, port, periodMillis, scope) {
    /**
     * Status changes and pose changes.
     */
    @get:JvmName("events")
    val events: EventSource<OdometryEvent> = eventSource("events")

    // host thread
    private var sequence = 0L
    private var lastStatus: Enum<*>? = null

    /**
     * Host thread: counts up every time a command changes the pose.
     */
    protected var poseEpoch = 0
        private set

    /**
     * Moves the tracked pose to [x], [y] (metres) and [heading] (radians), between reads.
     */
    fun setPose(x: Double, y: Double, heading: Double) = sendWork {
        writePose(x, y, heading)
        poseChanged()
    }

    /**
     * Host thread: writes the pose to the device.
     */
    protected abstract fun writePose(x: Double, y: Double, heading: Double)

    /**
     * Host thread: call after any command that moves the pose.
     */
    protected fun poseChanged() {
        poseEpoch++
        publish(events, OdometryEvent.PoseChanged(poseEpoch))
    }

    /**
     * Host thread: builds a reading, publishing a status change if there was one.
     */
    protected fun reading(
        x: Double,
        y: Double,
        heading: Double,
        vx: Double,
        vy: Double,
        omega: Double,
        healthy: Boolean,
        status: Enum<*>,
        requestNanos: Long,
        completionNanos: Long,
    ): OdometryReading {
        if (status !== lastStatus) {
            publish(events, OdometryEvent.StatusChanged(lastStatus, status))
            lastStatus = status
        }
        return OdometryReading(x, y, heading, vx, vy, omega, healthy, status, poseEpoch, ++sequence, requestNanos, completionNanos)
    }
}
