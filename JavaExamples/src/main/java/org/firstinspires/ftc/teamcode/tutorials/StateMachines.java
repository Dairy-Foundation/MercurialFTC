package org.firstinspires.ftc.teamcode.tutorials;

import dev.frozenmilk.dairy.mercurial.ftc.GamepadDelta;
import dev.frozenmilk.dairy.mercurial.ftc.Program;
import dev.frozenmilk.dairy.mercurial.ftc.hub.Encoder;
import dev.frozenmilk.dairy.mercurial.ftc.hub.Motor;
import dev.frozenmilk.dairy.mercurial.ftc.hub.Snapshot;
import dev.frozenmilk.dairy.mercurial.messaging.SignalSource;
import dev.frozenmilk.dairy.mercurial.processes.StateMachine;

public class StateMachines {
    // a state machine is a reactive that is always in exactly one mode.
    // a mode decides which messages the machine handles, and what it does with them.
    // subsystems are usually state machines: the subsystem is in charge of itself,
    // and other code asks it to change mode
    public static class Lift extends StateMachine {
        // where the lift's encoder readings come from
        private final SignalSource<Snapshot> snapshots;
        private final Encoder encoder;

        // what the lift wants its motor to do: connect it to the motor's port
        public final SignalSource<Double> power = signalSource("power", 0.0);

        private final Mode idle;

        public Lift(SignalSource<Snapshot> snapshots, Encoder encoder) {
            super("lift");
            this.snapshots = snapshots;
            this.encoder = encoder;
            // a mode with no handlers: it does its work as it is entered
            idle = mode("idle", m -> publish(power, 0.0));
        }

        // a mode with a parameter: a method that makes a mode
        private Mode manualMode(double value) {
            return mode("manual", m -> publish(power, value));
        }

        // modes declare their handlers as they are entered.
        // on(source) subscribes to a source for as long as the mode is current
        private Mode moving(int target) {
            return mode("moving", m -> m.on(snapshots, snapshot -> {
                int error = target - snapshot.position(encoder);
                // a mode can switch to another from one of its handlers.
                // the switch happens as soon as the handler returns
                if (Math.abs(error) < 20) switchTo(holding(target));
                else publish(power, Math.max(-1.0, Math.min(1.0, error * 0.01)));
            }));
        }

        private Mode holding(int target) {
            return mode("holding", m -> {
                m.on(snapshots, snapshot ->
                    publish(power, Math.max(-0.3, Math.min(0.3, (target - snapshot.position(encoder)) * 0.005)))
                );
                // runs when the machine leaves this mode, for any reason
                m.onExit(() -> publish(power, 0.0));
            });
        }

        // the mode the machine starts in
        @Override
        protected Mode initial() {
            return idle;
        }

        // commands: safe from any thread.
        // from outside, a switch happens on the machine's next turn
        public void idle() {
            switchTo(idle);
        }

        public void manual(double value) {
            switchTo(manualMode(value));
        }

        public void goTo(int target) {
            switchTo(moving(target));
        }
    }

    public static final Program program = ctx -> {
        Motor motor = ctx.hardware().motor("lift");
        Encoder encoder = ctx.hardware().encoder("lift");
        Lift lift = new Lift(ctx.hardware().snapshots(encoder.hub()), encoder);

        // the lift's power drives the motor
        ctx.scope().connect(lift.power, motor.port());

        // every state machine publishes its current mode
        ctx.log().put("lift", lift.getCurrentMode());
        ctx.log().driverStation().show("lift");

        ctx.bindings(gamepads -> {
            GamepadDelta operator = gamepads.two();
            if (operator.dpadUpWasPressed()) lift.goTo(1500);
            else if (operator.dpadDownWasPressed()) lift.goTo(0);
            else if (operator.rightTriggerPassedOver(0.1)) lift.manual(0.5);
            else if (operator.leftTriggerPassedOver(0.1)) lift.manual(-0.5);
            else if (operator.rightTriggerPassedUnder(0.1) || operator.leftTriggerPassedUnder(0.1)) lift.idle();
        });
    };
}
