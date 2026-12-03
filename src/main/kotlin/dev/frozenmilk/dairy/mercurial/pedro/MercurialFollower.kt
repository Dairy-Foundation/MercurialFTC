package dev.frozenmilk.dairy.mercurial.pedro

import com.pedropathing.algorithm.Algorithm
import com.pedropathing.drivetrain.DrivePowers
import com.pedropathing.drivetrain.Drivetrain
import com.pedropathing.localization.MotionState
import com.pedropathing.math.Pose
import com.pedropathing.paths.Path
import com.pedropathing.paths.PathTracker
import dev.frozenmilk.dairy.mercurial.messaging.Promise
import dev.frozenmilk.dairy.mercurial.messaging.SignalPort
import dev.frozenmilk.dairy.mercurial.processes.Adapter
import dev.frozenmilk.dairy.mercurial.processes.BuildWindow
import dev.frozenmilk.dairy.mercurial.processes.ExitReason
import dev.frozenmilk.dairy.mercurial.processes.Host
import dev.frozenmilk.dairy.mercurial.processes.Scope
import java.util.concurrent.ConcurrentHashMap

/**
 * Drives a Pedro [Drivetrain] on [host] (the host of its motors: `hardware.host("fl")`, say).
 *
 * It is always doing one thing: idling, driving with powers it was given ([manual]),
 * holding a pose ([hold]), or following a path ([follow]).
 * Holding and following take a step for every new motion state that arrives on [motionStates].
 * Starting anything else stops what it was doing.
 *
 * Every command is safe from any thread. The drivetrain is stopped when this adapter exits.
 */
class MercurialFollower @JvmOverloads constructor(
    @get:JvmName("drivetrain")
    val drivetrain: Drivetrain,
    @get:JvmName("algorithm")
    val algorithm: Algorithm,
    host: Host,
    name: String = "follower",
    scope: Scope = BuildWindow.current().scope,
) : Adapter(name, host, scope) {
    /**
     * How a [follow] ended.
     */
    enum class FollowResult {
        /**
         * The path was finished.
         */
        Ok,

        /**
         * Something else was started first, or the follower exited.
         */
        Cancelled,
    }

    /**
     * Motion states, from a [MercurialLocalizer] or anything else.
     */
    @get:JvmName("motionStates")
    val motionStates: SignalPort<MotionState> = signalPort("motionStates")

    private sealed class Mode {
        object Idle : Mode()
        class Hold(val pose: Pose, val useScaling: Boolean) : Mode()
        class Follow(val tracker: PathTracker, val holdEnd: Boolean, val result: Promise<FollowResult>) : Mode()
    }

    // owner context
    private var mode: Mode = Mode.Idle
    private var lastMotionState: MotionState? = null
    private var lastStepNanos = 0L

    // every follow not yet answered, so an exit can cancel those whose work never ran
    private val unanswered: MutableSet<Promise<FollowResult>> = ConcurrentHashMap.newKeySet()

    init {
        wakeOn(motionStates)
    }

    /**
     * Stops the drivetrain.
     */
    fun idle() = sendWork { switchTo(Mode.Idle); drivetrain.stop() }

    /**
     * Drives with [powers], robot-centric. Use `ManualDrive.fieldCentric` first for field-centric driving.
     */
    fun manual(powers: DrivePowers) = sendWork {
        if (mode !== Mode.Idle) switchTo(Mode.Idle)
        drivetrain.drive(powers, true)
    }

    /**
     * Holds [pose].
     */
    @JvmOverloads
    fun hold(pose: Pose, useScaling: Boolean = true) = sendWork { switchTo(Mode.Hold(pose, useScaling)) }

    /**
     * Follows [path], then holds its end if [holdEnd]. The promise completes when the path is
     * finished, or is cancelled when something else starts first; a fiber can `await` it.
     */
    @JvmOverloads
    fun follow(path: Path, holdEnd: Boolean = true): Promise<FollowResult> {
        val result = Promise<FollowResult>()
        val _ = unanswered.add(result)
        sendWork { switchTo(Mode.Follow(PathTracker(path), holdEnd, result)) }
        // work sent after an exit never runs
        if (exited) cancelUnanswered()
        return result
    }

    private fun switchTo(next: Mode) {
        val previous = mode
        if (previous is Mode.Follow) finish(previous, FollowResult.Cancelled)
        mode = next
        lastStepNanos = 0L
    }

    private fun finish(follow: Mode.Follow, result: FollowResult) {
        follow.tracker.release()
        val _ = follow.result.complete(result)
        val _ = unanswered.remove(follow.result)
    }

    override fun step(now: Long): Long {
        val motionState = motionStates.query() ?: return IDLE
        // only step for a new motion state
        if (motionState === lastMotionState) return IDLE
        lastMotionState = motionState

        val dt = if (lastStepNanos == 0L) 0.0 else (now - lastStepNanos) / 1e9
        when (val mode = mode) {
            Mode.Idle -> return IDLE
            is Mode.Hold -> drivetrain.drive(
                algorithm.calculateHold(drivetrain, mode.pose, motionState, mode.useScaling, dt),
                false,
            )

            is Mode.Follow -> {
                if (mode.tracker.done()) {
                    val end = mode.tracker.endPose()
                    finish(mode, FollowResult.Ok)
                    if (mode.holdEnd) switchTo(Mode.Hold(end, true))
                    else {
                        switchTo(Mode.Idle)
                        drivetrain.stop()
                    }
                    return IDLE
                }
                drivetrain.drive(algorithm.calculatePath(drivetrain, mode.tracker, motionState, dt), false)
            }
        }
        lastStepNanos = now
        return IDLE
    }

    override fun teardown() {
        switchTo(Mode.Idle)
        drivetrain.stop()
    }

    override fun onExit(reason: ExitReason) {
        try {
            super.onExit(reason)
        } finally {
            cancelUnanswered()
        }
    }

    private fun cancelUnanswered() {
        for (result in unanswered) {
            val _ = result.complete(FollowResult.Cancelled)
            val _ = unanswered.remove(result)
        }
    }
}
