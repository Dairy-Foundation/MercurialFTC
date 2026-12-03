package org.firstinspires.ftc.teamcode.examplerobot;

import com.qualcomm.robotcore.hardware.DcMotor;
import com.qualcomm.robotcore.hardware.DcMotorSimple;

import dev.frozenmilk.dairy.mercurial.ftc.Hardware;
import dev.frozenmilk.dairy.mercurial.ftc.OpModeContext;
import dev.frozenmilk.dairy.mercurial.ftc.hub.DigitalInput;
import dev.frozenmilk.dairy.mercurial.ftc.hub.Motor;
import dev.frozenmilk.dairy.mercurial.ftc.hub.Snapshot;
import dev.frozenmilk.dairy.mercurial.messaging.SignalSource;
import dev.frozenmilk.dairy.mercurial.processes.Reactive;
import dev.frozenmilk.dairy.mercurial.processes.Scope;

// a robot class bundles together systems, so they are reusable across different opmodes.
// it is made while the opmode's program is building: everything it creates starts when the
// program returns, and is closed when the opmode stops
public class Robot {
    public final Drivetrain drivetrain;
    public final Shooter shooter;
    public final Intake intake;

    public Robot(OpModeContext ctx) {
        Hardware hardware = ctx.hardware();

        // our follower, built from Pedro's pieces
        drivetrain = new Drivetrain(hardware);

        // the shooter's motor reads its current, so we can watch it spin up
        Motor shooterMotor = hardware.motor(
            "shooter",
            DcMotorSimple.Direction.FORWARD,
            DcMotor.ZeroPowerBehavior.FLOAT,
            0.0,
            true
        );
        shooter = new Shooter();

        intake = new Intake();

        // inputs are keys into the hub link's snapshots, which it publishes every cycle
        DigitalInput breakBeam = hardware.digital("breakBeam");
        SignalSource<Snapshot> snapshots = hardware.snapshots(breakBeam.hub());

        Scope scope = ctx.scope();
        // a system publishes what it wants; connecting its sources to motor ports is what drives the motors.
        // a port takes one source, so only one system can ever drive a motor
        scope.connect(shooter.power, shooterMotor.port());
        scope.connect(intake.power, hardware.motor("intake").port());

        // the shooter aims using the drivetrain's motion states
        scope.connect(drivetrain.motionStates, shooter.motionStates);

        // telemetry follows sources, and sends what changed every 50 ms
        ctx.telemetry().show("Drivetrain/Pose", drivetrain.motionStates, state -> state.pose());
        ctx.telemetry().show("Drivetrain/Mode", drivetrain.getCurrentMode());
        ctx.telemetry().show("Shooter/Mode", shooter.getCurrentMode());
        ctx.telemetry().show("Intake/Mode", intake.getCurrentMode());
        ctx.telemetry().show("Battery", snapshots, s -> String.format("%.2f V", s.battery()));
        ctx.telemetry().show("Shooter/Current", snapshots, s -> String.format("%.2f A", s.current(shooterMotor)));

        // the shooter and intake don't know about the break beam:
        // this links them together from outside
        new Interlock(snapshots, breakBeam, shooter, intake);
    }

    // you can make several different robot classes for different purposes
    // i.e. one for testing each system independently, or for tuning just your shooter.
    // the way we structured our code means each system does not know about the others,
    // or even any sensors.
    // instead, we link systems and sensors together externally.
    // this keeps everything reusable and independent,
    // and makes it easy to recombine them in different ways,
    // substitute out data sources,
    // and to make changes to one system without needing to adjust others

    // a reactive that runs the shooter and intake from the break beam
    private static class Interlock extends Reactive {
        private Boolean broken = null;

        Interlock(SignalSource<Snapshot> snapshots, DigitalInput beam, Shooter shooter, Intake intake) {
            super("interlock");
            listen(snapshots, snapshot -> {
                // NOTE: break beam sensors read high when they are not broken
                boolean now = !snapshot.get(beam);
                if (broken != null && broken == now) return;
                broken = now;
                if (now) {
                    // when the break beam is broken, we have stored 4 pollen in our robot,
                    // so we spin up the shooter, and disable the intake to prevent over possession
                    shooter.fixed(1.0);
                    intake.setEnabled(false);
                } else {
                    // once it's unbroken, we have shot all the pollen
                    shooter.idle();
                    intake.setEnabled(true);
                }
            });
        }
    }
}
