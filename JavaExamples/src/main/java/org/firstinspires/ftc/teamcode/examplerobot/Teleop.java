package org.firstinspires.ftc.teamcode.examplerobot;

import com.pedropathing.api.PoseFactory;
import com.pedropathing.math.Pose;
import com.pedropathing.math.Vector2D;

import dev.frozenmilk.dairy.mercurial.ftc.GamepadDelta;
import dev.frozenmilk.dairy.mercurial.ftc.Program;

public class Teleop {
    private static final Vector2D targetA = Vector2D.cartesian(0.0, 10.0);
    private static final Vector2D targetB = Vector2D.cartesian(100.0, 10.0);
    private static final PoseFactory p = PoseFactory.degrees();

    // a teleop that starts from pose
    public static Program teleop(Pose pose) {
        return ctx -> {
            Robot r = new Robot(ctx);
            r.drivetrain.setPose(pose);
            r.drivetrain.fieldCentric();

            // driver bindings run for every gamepad update once the opmode starts.
            // each update has both gamepads, so one place decides what every input does,
            // and the subsystems never assume who drives them
            ctx.bindings(gamepads -> {
                GamepadDelta driver = gamepads.one();
                GamepadDelta operator = gamepads.two();

                // the driver drives
                r.drivetrain.drive(-driver.leftStickY(), driver.leftStickX(), driver.rightStickX());

                // the operator runs the shooter
                if (operator.aWasPressed()) r.shooter.target(targetA);
                else if (operator.bWasPressed()) r.shooter.target(targetB);
                else if (operator.xWasPressed()) r.shooter.idle();

                // and the intake
                if (operator.rightTriggerPassedOver(0.1)) r.intake.switchOn();
                else if (operator.rightTriggerPassedUnder(0.1)) r.intake.switchOff();

                // both of them hold back to reset the heading
                if (driver.back() && operator.back() && (driver.backWasPressed() || operator.backWasPressed())) {
                    Pose current = r.drivetrain.pose();
                    if (current != null) r.drivetrain.setPose(p.of(current.x(), current.y(), 0.0));
                }
            });
        };
    }
}
