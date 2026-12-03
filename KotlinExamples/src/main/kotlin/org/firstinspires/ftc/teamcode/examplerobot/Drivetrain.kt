package org.firstinspires.ftc.teamcode.examplerobot

import com.pedropathing.drivetrain.DrivePowers
import com.pedropathing.follower.ManualDrive
import com.pedropathing.localization.MotionState
import com.pedropathing.math.Pose
import com.pedropathing.paths.Path
import com.pedropathing.paths.PathTracker
import dev.frozenmilk.dairy.mercurial.ftc.Hardware
import dev.frozenmilk.dairy.mercurial.messaging.Promise
import dev.frozenmilk.dairy.mercurial.messaging.SignalSink
import dev.frozenmilk.dairy.mercurial.messaging.SignalSource
import dev.frozenmilk.dairy.mercurial.processes.StateMachine
import org.firstinspires.ftc.teamcode.examplerobot.pedro.Constants

// our own follower, built from Pedro's pieces:
// Mercurial's pinpoint localizer and mecanum drivetrain, and Pedro's foresight algorithm.
// the state machine is the only thing that touches them
class Drivetrain(hardware: Hardware) : StateMachine("drivetrain") {
    private val localizer = Constants.createLocalizer(hardware)
    private val drivetrain = Constants.createDrivetrain(hardware)
    private val algorithm = Constants.createAlgorithm()

    // every motion state, for anything else that wants to know where the robot is
    val motionStates: SignalSource<MotionState> = signalSource("motionStates", null)

    @Volatile
    private var latest: MotionState? = null

    // driver inputs: a signal sink keeps only the latest
    private val drivePowers: SignalSink<DrivePowers> = signalSink()

    init {
        // whenever the pinpoint has a new reading, update the localizer and publish where we are.
        // the modes below step on each motion state
        val _ = listen(localizer.updates) { _ ->
            localizer.update()
            val state = localizer.state()
            latest = state
            publish(motionStates, state)
        }
    }

    // the idle mode just stops the robot when you enter it
    private val idle = mode("idle") {
        drivetrain.stop()
    }

    // field centric uses the most recent motion state to drive the robot
    private val fieldCentric = mode("field centric") {
        on(drivePowers) { powers ->
            val heading = latest?.pose()?.heading() ?: 0.0
            drivetrain.drive(ManualDrive.fieldCentric(powers, heading), true)
        }
    }

    // holds a pose, stepping on every new motion state
    private fun holding(pose: Pose) = mode("holding pose") {
        var last = 0L
        val _ = on(motionStates) { state ->
            val now = System.nanoTime()
            val dt = if (last == 0L) 0.0 else (now - last) / 1e9
            last = now
            drivetrain.drive(algorithm.calculateHold(drivetrain, pose, state, true, dt), false)
        }
    }

    // follows a path, then holds its end
    private fun following(path: Path, result: Promise<FollowResult>) = mode("following path") {
        val tracker = PathTracker(path)
        algorithm.reset()
        var last = 0L
        val _ = on(motionStates) { state ->
            if (tracker.done()) {
                // tell whoever is waiting to move on
                val _ = result.complete(FollowResult.Ok)
                switchTo(holding(tracker.endPose()))
                return@on
            }
            val now = System.nanoTime()
            val dt = if (last == 0L) 0.0 else (now - last) / 1e9
            last = now
            drivetrain.drive(algorithm.calculatePath(drivetrain, tracker, state, dt), false)
        }
        // this runs when we leave the mode for any reason
        onExit {
            tracker.release()
            // does nothing if the path finished first
            val _ = result.complete(FollowResult.Cancelled)
        }
    }

    // you might want to add more results, like timed out
    enum class FollowResult {
        Ok,
        Cancelled,
    }

    // init into idle
    override fun initial() = idle

    // public api: safe from any thread
    fun idle() = switchTo(idle)

    fun fieldCentric() = switchTo(fieldCentric)

    fun drive(forward: Double, strafe: Double, turn: Double) = drivePowers.send(DrivePowers(forward, strafe, turn))

    fun holdPose(pose: Pose) = switchTo(holding(pose))

    fun setPose(pose: Pose) = sendWork { localizer.setPose(pose) }

    // the latest pose, or null before the first reading
    fun pose(): Pose? = latest?.pose()

    // completes when the path is finished, or is cancelled if something else starts first.
    // a fiber can await it
    fun follow(path: Path): Promise<FollowResult> {
        val result = Promise<FollowResult>()
        switchTo(following(path, result))
        return result
    }
}
