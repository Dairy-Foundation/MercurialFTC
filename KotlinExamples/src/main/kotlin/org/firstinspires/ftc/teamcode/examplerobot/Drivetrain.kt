package org.firstinspires.ftc.teamcode.examplerobot

import com.pedropathing.drivetrain.DrivePowers
import com.pedropathing.follower.ManualDrive
import com.pedropathing.math.Pose
import com.pedropathing.paths.Path
import dev.frozenmilk.dairy.mercurial.ftc.OpModeContext
import dev.frozenmilk.dairy.mercurial.messaging.Promise
import dev.frozenmilk.dairy.mercurial.pedro.MercurialFollower.FollowResult
import org.firstinspires.ftc.teamcode.examplerobot.pedro.Constants

// the drivetrain bundles the localizer and follower adapters.
// it isn't a process itself: both adapters are safe to command from any thread
class Drivetrain(ctx: OpModeContext) {
    // the localizer runs on the I2C thread for the hub the pinpoint is on
    val localizer = Constants.createLocalizer(ctx.hardware)

    // the follower runs on the thread for the hub the drive motors are on
    val follower = Constants.createFollower(ctx.hardware)

    init {
        // the follower steps for every new motion state
        ctx.scope.connect(localizer.motionStates, follower.motionStates)
    }

    fun setPose(pose: Pose) = localizer.setPose(pose)

    fun pose(): Pose? = localizer.pose()

    // drive with driver inputs, field centric
    fun driveFieldCentric(forward: Double, strafe: Double, turn: Double) {
        val heading = localizer.pose()?.heading() ?: 0.0
        follower.manual(ManualDrive.fieldCentric(DrivePowers(forward, strafe, turn), heading))
    }

    fun idle() = follower.idle()

    fun hold(pose: Pose) = follower.hold(pose)

    // completes when the path is finished, or is cancelled if something else starts first.
    // a fiber can await it
    fun follow(path: Path, holdEnd: Boolean): Promise<FollowResult> = follower.follow(path, holdEnd)
}
