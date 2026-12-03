package dev.frozenmilk.dairy.mercurial.pedro

import com.pedropathing.localization.Localizer
import com.pedropathing.localization.MotionState
import com.pedropathing.math.Pose
import dev.frozenmilk.dairy.mercurial.messaging.SignalSource
import dev.frozenmilk.dairy.mercurial.processes.Adapter
import dev.frozenmilk.dairy.mercurial.processes.BuildWindow
import dev.frozenmilk.dairy.mercurial.processes.Host
import dev.frozenmilk.dairy.mercurial.processes.Scope

/**
 * Runs a Pedro [Localizer] on [host], updating it every [periodMillis] and publishing
 * each [MotionState] on [motionStates].
 *
 * Put it on the host of the hardware it reads: for a Pinpoint, its USB device's I2C host
 * (`hardware.i2cHost("pinpoint")`).
 */
class MercurialLocalizer @JvmOverloads constructor(
    @get:JvmName("localizer")
    val localizer: Localizer,
    host: Host,
    @get:JvmName("periodMillis")
    val periodMillis: Double = 5.0,
    name: String = "localizer",
    scope: Scope = BuildWindow.current().scope,
) : Adapter(name, host, scope) {
    /**
     * Every update's motion state.
     */
    @get:JvmName("motionStates")
    val motionStates: SignalSource<MotionState> = signalSource("motionStates", null)

    private val periodNanos = (periodMillis * 1_000_000.0).toLong().coerceAtLeast(0L)

    @Volatile
    private var latest: MotionState? = null

    /**
     * The latest motion state, or null before the first update. Safe from any thread.
     */
    fun latest(): MotionState? = latest

    /**
     * The latest pose, or null before the first update. Safe from any thread.
     */
    fun pose(): Pose? = latest?.pose()

    /**
     * Moves the localizer to [pose], before its next update. Safe from any thread.
     */
    fun setPose(pose: Pose) = sendWork {
        localizer.setX(pose.x())
        localizer.setY(pose.y())
        localizer.setHeading(pose.heading())
    }

    override fun step(now: Long): Long {
        localizer.update()
        val state = localizer.state()
        latest = state
        publish(motionStates, state)
        return now + periodNanos
    }
}
