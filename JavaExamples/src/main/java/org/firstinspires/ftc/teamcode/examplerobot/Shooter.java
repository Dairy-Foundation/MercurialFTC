package org.firstinspires.ftc.teamcode.examplerobot;

import com.pedropathing.localization.MotionState;
import com.pedropathing.math.Vector2D;

import dev.frozenmilk.dairy.mercurial.messaging.Port;
import dev.frozenmilk.dairy.mercurial.messaging.SignalPort;
import dev.frozenmilk.dairy.mercurial.messaging.SignalSource;
import dev.frozenmilk.dairy.mercurial.processes.StateMachine;

public class Shooter extends StateMachine {
    // the power the shooter wants: connect it to a motor's port
    public final SignalSource<Double> power = signalSource("power", 0.0);

    // the port motion states arrive on. the shooter doesn't know where they come from
    public final SignalPort<MotionState> motionStates = signalPort("motionStates", Port.Need.Optional);

    private final Mode idleMode;

    public Shooter() {
        super("shooter");
        // when you enter the idle mode, turn off the motor
        idleMode = mode("idle", m -> publish(power, 0.0));
    }

    // a fixed power
    private Mode fixedMode(double value) {
        return mode("fixed", m -> publish(power, value));
    }

    // targeting a point
    private Mode targetMode(Vector2D target) {
        return mode("targeting", m ->
            // runs for every new motion state, while this mode is current
            m.on(motionStates, motionState ->
                // calculate the power from the position of the robot and the target position
                publish(power, 0.1 + 0.001 * Math.hypot(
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

    public void fixed(double value) {
        switchTo(fixedMode(value));
    }
}
