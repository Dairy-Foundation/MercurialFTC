package org.firstinspires.ftc.teamcode.tutorials;

import dev.frozenmilk.dairy.mercurial.ftc.GamepadUpdate;
import dev.frozenmilk.dairy.mercurial.ftc.OpModeState;
import dev.frozenmilk.dairy.mercurial.ftc.Program;
import dev.frozenmilk.dairy.mercurial.ftc.Telemetry;
import dev.frozenmilk.dairy.mercurial.messaging.EventSource;
import dev.frozenmilk.dairy.mercurial.messaging.SignalSource;
import dev.frozenmilk.dairy.mercurial.processes.Reactive;

public class OpModes {
    // times the match: it listens to the opmode's state, and ticks once a second while running
    public static class MatchTimer extends Reactive {
        // a telemetry item can be set from any process, whenever its value changes
        private final Telemetry.Item elapsed;
        private long startedAt = 0;

        public MatchTimer(SignalSource<OpModeState> state, Telemetry telemetry) {
            super("match timer");
            elapsed = telemetry.item("elapsed");
            // a signal source sends its current value as soon as we listen:
            // INIT at first, then LOOP when start is pressed, then STOP
            listen(state, current -> {
                if (current == OpModeState.LOOP) startedAt = System.nanoTime();
            });
            every(1000.0, () -> {
                if (startedAt != 0) elapsed.set(String.format("%.0f s", (System.nanoTime() - startedAt) / 1e9));
            });
        }
    }

    // gamepads arrive as one event per update, holding both gamepads,
    // so a reactive can react to combinations across both drivers
    public static class Combos extends Reactive {
        private final Telemetry.Item last;

        public Combos(EventSource<GamepadUpdate> gamepads, Telemetry telemetry) {
            super("combos");
            last = telemetry.item("last combo");
            listen(gamepads, update -> {
                // both drivers press a at once
                if (update.one().a() && update.two().a() && (update.one().aWasPressed() || update.two().aWasPressed())) {
                    last.set("both a");
                }
                // gamepad 1 holds the left bumper and presses x
                if (update.one().leftBumper() && update.one().xWasPressed()) last.set("bumper x");
            });
        }
    }

    public static final Program program = ctx -> {
        // the program runs once, at init. it only builds: everything it makes runs on its own
        new MatchTimer(ctx.state(), ctx.telemetry());
        new Combos(ctx.gamepads(), ctx.telemetry());

        // telemetry can also follow a source
        ctx.telemetry().show("state", ctx.state());
    };

    // an opmode can hand over to another program when it stops: this auto initialises the
    // "Op Modes" program in its place, so the drivers just press start again
    public static final Program phases = ctx -> {
        ctx.telemetry().item("note").set("when this stops, the opmode starts again as the Op Modes tutorial");
        ctx.next(program);
    };
}
