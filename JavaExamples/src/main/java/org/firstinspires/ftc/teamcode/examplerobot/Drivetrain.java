package org.firstinspires.ftc.teamcode.examplerobot;

import com.pedropathing.algorithm.Foresight;
import com.pedropathing.drivetrain.DrivePowers;
import com.pedropathing.follower.ManualDrive;
import com.pedropathing.localization.MotionState;
import com.pedropathing.math.Pose;
import com.pedropathing.paths.Path;
import com.pedropathing.paths.PathTracker;

import org.firstinspires.ftc.teamcode.examplerobot.pedro.Constants;

import dev.frozenmilk.dairy.mercurial.ftc.Hardware;
import dev.frozenmilk.dairy.mercurial.messaging.Promise;
import dev.frozenmilk.dairy.mercurial.messaging.SignalSink;
import dev.frozenmilk.dairy.mercurial.messaging.SignalSource;
import dev.frozenmilk.dairy.mercurial.pedro.MercurialMecanum;
import dev.frozenmilk.dairy.mercurial.pedro.MercurialPinpointLocalizer;
import dev.frozenmilk.dairy.mercurial.processes.StateMachine;

// our own follower, built from Pedro's pieces:
// Mercurial's pinpoint localizer and mecanum drivetrain, and Pedro's foresight algorithm.
// the state machine is the only thing that touches them
public class Drivetrain extends StateMachine {
    private final MercurialPinpointLocalizer localizer;
    private final MercurialMecanum drivetrain;
    private final Foresight algorithm = Constants.createAlgorithm();

    // every motion state, for anything else that wants to know where the robot is
    public final SignalSource<MotionState> motionStates = signalSource("motionStates", null);

    private volatile MotionState latest = null;

    // driver inputs: a signal sink keeps only the latest
    private final SignalSink<DrivePowers> drivePowers = signalSink();

    private final Mode idle, fieldCentric;

    // you might want to add more results, like timed out
    public enum FollowResult {
        Ok,
        Cancelled,
    }

    public Drivetrain(Hardware hardware) {
        super("drivetrain");
        localizer = Constants.createLocalizer(hardware);
        drivetrain = Constants.createDrivetrain(hardware);

        // whenever the pinpoint has a new reading, update the localizer and publish where we are.
        // the modes below step on each motion state
        listen(localizer.getUpdates(), reading -> {
            localizer.update();
            MotionState state = localizer.state();
            latest = state;
            publish(motionStates, state);
        });

        // the idle mode just stops the robot when you enter it
        idle = mode("idle", m -> drivetrain.stop());

        // field centric uses the most recent motion state to drive the robot
        fieldCentric = mode("field centric", m -> m.on(drivePowers, powers -> {
            MotionState state = latest;
            double heading = state == null ? 0.0 : state.pose().heading();
            drivetrain.drive(ManualDrive.fieldCentric(powers, heading), true);
        }));
    }

    // holds a pose, stepping on every new motion state
    private Mode holding(Pose pose) {
        return mode("holding pose", m -> {
            long[] last = {0L};
            m.on(motionStates, state -> {
                long now = System.nanoTime();
                double dt = last[0] == 0L ? 0.0 : (now - last[0]) / 1e9;
                last[0] = now;
                drivetrain.drive(algorithm.calculateHold(drivetrain, pose, state, true, dt), false);
            });
        });
    }

    // follows a path, then holds its end
    private Mode following(Path path, Promise<FollowResult> result) {
        return mode("following path", m -> {
            PathTracker tracker = new PathTracker(path);
            algorithm.reset();
            long[] last = {0L};
            m.on(motionStates, state -> {
                if (tracker.done()) {
                    // tell whoever is waiting to move on
                    result.complete(FollowResult.Ok);
                    switchTo(holding(tracker.endPose()));
                    return;
                }
                long now = System.nanoTime();
                double dt = last[0] == 0L ? 0.0 : (now - last[0]) / 1e9;
                last[0] = now;
                drivetrain.drive(algorithm.calculatePath(drivetrain, tracker, state, dt), false);
            });
            // this runs when we leave the mode for any reason
            m.onExit(() -> {
                tracker.release();
                // does nothing if the path finished first
                result.complete(FollowResult.Cancelled);
            });
        });
    }

    // init into idle
    @Override
    protected Mode initial() {
        return idle;
    }

    // public api: safe from any thread
    public void idle() {
        switchTo(idle);
    }

    public void fieldCentric() {
        switchTo(fieldCentric);
    }

    public void drive(double forward, double strafe, double turn) {
        drivePowers.send(new DrivePowers(forward, strafe, turn));
    }

    public void holdPose(Pose pose) {
        switchTo(holding(pose));
    }

    public void setPose(Pose pose) {
        sendWork(() -> localizer.setPose(pose));
    }

    // the latest pose, or null before the first reading
    public Pose pose() {
        MotionState state = latest;
        return state == null ? null : state.pose();
    }

    // completes when the path is finished, or is cancelled if something else starts first.
    // a fiber can await it
    public Promise<FollowResult> follow(Path path) {
        Promise<FollowResult> result = new Promise<>();
        switchTo(following(path, result));
        return result;
    }
}
