package org.firstinspires.ftc.teamcode.examplerobot;

import dev.frozenmilk.dairy.mercurial.messaging.SignalSink;
import dev.frozenmilk.dairy.mercurial.messaging.SignalSource;
import dev.frozenmilk.dairy.mercurial.processes.StateMachine;

// this is a very simple intake subsystem
public class Intake extends StateMachine {
    // the power the intake wants: connect it to a motor's port
    public final SignalSource<Double> power = signalSource("power", 0.0);

    // whether the intake may run: a signal sink keeps only the latest value
    private final SignalSink<Boolean> enabled = signalSink();

    private final Mode off, on;

    public Intake() {
        super("intake");

        // off is always off
        off = mode("off", m -> publish(power, 0.0));

        // on runs while the intake is enabled
        on = mode("on", m -> {
            publish(power, enabled.query() != Boolean.FALSE ? 1.0 : 0.0);
            // this handler is only installed while the mode is current
            m.on(enabled, isEnabled -> publish(power, isEnabled ? 1.0 : 0.0));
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
