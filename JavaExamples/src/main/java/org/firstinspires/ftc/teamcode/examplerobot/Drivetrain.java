package org.firstinspires.ftc.teamcode.examplerobot;

import com.pedropathing.drivetrain.DrivePowers;
import com.pedropathing.follower.ManualDrive;
import com.pedropathing.math.Pose;
import com.pedropathing.paths.Path;

import org.firstinspires.ftc.teamcode.examplerobot.pedro.Constants;

import dev.frozenmilk.dairy.mercurial.ftc.OpModeContext;
import dev.frozenmilk.dairy.mercurial.messaging.Promise;
import dev.frozenmilk.dairy.mercurial.pedro.MercurialFollower;
import dev.frozenmilk.dairy.mercurial.pedro.MercurialFollower.FollowResult;
import dev.frozenmilk.dairy.mercurial.pedro.MercurialLocalizer;

// the drivetrain bundles the localizer and follower adapters.
// it isn't a process itself: both adapters are safe to command from any thread
public class Drivetrain {
    // the localizer runs on the I2C thread for the hub the pinpoint is on
    public final MercurialLocalizer localizer;

    // the follower runs on the thread for the hub the drive motors are on
    public final MercurialFollower follower;

    public Drivetrain(OpModeContext ctx) {
        localizer = Constants.createLocalizer(ctx.hardware());
        follower = Constants.createFollower(ctx.hardware());
        // the follower steps for every new motion state
        ctx.scope().connect(localizer.motionStates(), follower.motionStates());
    }

    public void setPose(Pose pose) {
        localizer.setPose(pose);
    }

    // null before the localizer's first update
    public Pose pose() {
        return localizer.pose();
    }

    // drive with driver inputs, field centric
    public void driveFieldCentric(double forward, double strafe, double turn) {
        Pose pose = localizer.pose();
        double heading = pose == null ? 0.0 : pose.heading();
        follower.manual(ManualDrive.fieldCentric(new DrivePowers(forward, strafe, turn), heading));
    }

    public void idle() {
        follower.idle();
    }

    public void hold(Pose pose) {
        follower.hold(pose);
    }

    // completes when the path is finished, or is cancelled if something else starts first.
    // a fiber can await it
    public Promise<FollowResult> follow(Path path, boolean holdEnd) {
        return follower.follow(path, holdEnd);
    }
}
