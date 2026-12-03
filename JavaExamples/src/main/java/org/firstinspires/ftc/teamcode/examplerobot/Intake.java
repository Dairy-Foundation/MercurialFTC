package org.firstinspires.ftc.teamcode.examplerobot;

import dev.frozenmilk.dairy.mercurial.ftc.devices.Motor;
import dev.frozenmilk.dairy.mercurial.messaging.SignalSink;
import dev.frozenmilk.dairy.mercurial.processes.StateMachine;

// this is a very simple intake subsystem
public class Intake extends StateMachine {
    private final Motor motor;

    // whether the intake may run: a signal sink keeps only the latest value
    private final SignalSink<Boolean> enabled = signalSink();

    private final Mode off, on;

    public Intake(Motor motor) {
        super("intake");
        this.motor = motor;

        // off is always off
        off = mode("off", m -> motor.setPower(0.0));

        // on runs while the intake is enabled
        on = mode("on", m -> {
            motor.setPower(enabled.query() != Boolean.FALSE ? 1.0 : 0.0);
            // this handler is only installed while the mode is current
            m.on(enabled, isEnabled -> motor.setPower(isEnabled ? 1.0 : 0.0));
        });
    }

    @Override
    protected Mode initial() {
        return off;
    }

    // public api: safe from any thread
    public void switchOn() {
        switchTo(on);
    }

    public void switchOff() {
        switchTo(off);
    }

    public void setEnabled(boolean enabled) {
        this.enabled.send(enabled);
    }
}
