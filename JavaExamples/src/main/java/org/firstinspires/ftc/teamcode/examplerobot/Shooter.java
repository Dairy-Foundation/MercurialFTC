package org.firstinspires.ftc.teamcode.examplerobot;

import com.pedropathing.localization.MotionState;
import com.pedropathing.math.Vector2D;

import dev.frozenmilk.dairy.mercurial.ftc.devices.Motor;
import dev.frozenmilk.dairy.mercurial.messaging.Port;
import dev.frozenmilk.dairy.mercurial.messaging.SignalPort;
import dev.frozenmilk.dairy.mercurial.processes.StateMachine;

public class Shooter extends StateMachine {
    private final Motor motor;

    // the port motion states arrive on. the shooter doesn't know where they come from
    public final SignalPort<MotionState> motionStates = signalPort("motionStates", Port.Need.Optional);

    private final Mode idleMode;

    public Shooter(Motor motor) {
        super("shooter");
        this.motor = motor;
        // when you enter the idle mode, turn off the motor
        idleMode = mode("idle", m -> motor.setPower(0.0));
    }

    // a fixed power
    private Mode fixedMode(double power) {
        return mode("fixed", m -> motor.setPower(power));
    }

    // targeting a point
    private Mode targetMode(Vector2D target) {
        return mode("targeting", m ->
            // runs for every new motion state, while this mode is current
            m.on(motionStates, motionState ->
                // calculate the power from the position of the robot and the target position
                motor.setPower(0.1 + 0.001 * Math.hypot(
                    target.x() - motionState.pose().x(),
                    target.y() - motionState.pose().y()
                ))
            )
        );
    }

    // we start in the idle mode
    @Override
    protected Mode initial() {
        return idleMode;
    }

    // public api: safe from any thread
    public void target(Vector2D point) {
        switchTo(targetMode(point));
    }

    public void idle() {
        switchTo(idleMode);
    }

    public void fixed(double power) {
        switchTo(fixedMode(power));
    }
}
