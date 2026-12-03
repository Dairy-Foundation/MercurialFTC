package org.firstinspires.ftc.teamcode.examplerobot;

import com.qualcomm.robotcore.hardware.DcMotor;
import com.qualcomm.robotcore.hardware.DcMotorSimple;
import com.qualcomm.robotcore.hardware.DigitalChannel;

import dev.frozenmilk.dairy.mercurial.ftc.OpModeContext;
import dev.frozenmilk.dairy.mercurial.processes.Reactive;

// a robot class bundles together systems, so they are reusable across different opmodes.
// it is made while the opmode's program is building: everything it creates starts when the
// program returns, and is closed when the opmode stops
public class Robot {
    public final Drivetrain drivetrain;
    public final Shooter shooter;
    public final Intake intake;
    public final BreakBeam breakBeam;

    public Robot(OpModeContext ctx) {
        drivetrain = new Drivetrain(ctx);

        // hardware.motor makes a motor adapter, running on the thread for the hub the motor is on.
        // the configuration runs on that thread too, before the adapter starts
        shooter = new Shooter(ctx.hardware().motor("shooter", motor -> {
            motor.setMode(DcMotor.RunMode.RUN_WITHOUT_ENCODER);
            motor.setZeroPowerBehavior(DcMotor.ZeroPowerBehavior.FLOAT);
        }));

        intake = new Intake(ctx.hardware().motor("intake", motor -> {
            motor.setMode(DcMotor.RunMode.RUN_WITHOUT_ENCODER);
            motor.setZeroPowerBehavior(DcMotor.ZeroPowerBehavior.BRAKE);
            motor.setDirection(DcMotorSimple.Direction.FORWARD);
        }));

        breakBeam = new BreakBeam(ctx.hardware().device(DigitalChannel.class, "breakBeam"));

        // the shooter aims using the localizer's motion states
        ctx.scope().connect(drivetrain.localizer.motionStates(), shooter.motionStates);

        // telemetry follows sources, and sends what changed every 50 ms
        ctx.telemetry().show("Localizer/Pose", drivetrain.localizer.motionStates(), state -> state.pose());
        ctx.telemetry().show("Shooter/Mode", shooter.getCurrentMode());
        ctx.telemetry().show("Intake/Mode", intake.getCurrentMode());

        // the shooter and intake don't know about the break beam:
        // this links them together from outside
        new Interlock(breakBeam, shooter, intake);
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
        Interlock(BreakBeam beam, Shooter shooter, Intake intake) {
            super("interlock");
            listen(beam.broken, broken -> {
                if (broken) {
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
