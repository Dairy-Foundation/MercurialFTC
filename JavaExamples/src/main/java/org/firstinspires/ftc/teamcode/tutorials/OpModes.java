package org.firstinspires.ftc.teamcode.tutorials;

import dev.frozenmilk.dairy.mercurial.ftc.GamepadUpdate;
import dev.frozenmilk.dairy.mercurial.ftc.OpModeState;
import dev.frozenmilk.dairy.mercurial.ftc.Program;
import dev.frozenmilk.dairy.mercurial.ftc.log.Log;
import dev.frozenmilk.dairy.mercurial.messaging.EventSource;
import dev.frozenmilk.dairy.mercurial.messaging.SignalSource;
import dev.frozenmilk.dairy.mercurial.processes.Reactive;

public class OpModes {
    // times the match: it listens to the opmode's state, and ticks once a second while running
    public static class MatchTimer extends Reactive {
        private long startedAt = 0;

        public MatchTimer(SignalSource<OpModeState> state, Log log) {
            super("match timer");
            // a signal source sends its current value as soon as we listen:
            // INIT at first, then LOOP when start is pressed, then STOP
            listen(state, current -> {
                if (current == OpModeState.LOOP) startedAt = System.nanoTime();
            });
            every(1000.0, () -> {
                // any process can log, from any thread, whenever it has something new
                if (startedAt != 0) log.put("elapsed", String.format("%.0f s", (System.nanoTime() - startedAt) / 1e9));
            });
        }
    }

    // gamepads arrive as one event per update, holding both gamepads,
    // so a reactive can react to combinations across both drivers
    public static class Combos extends Reactive {
        public Combos(EventSource<GamepadUpdate> gamepads, Log log) {
            super("combos");
            listen(gamepads, update -> {
                // both drivers press a at once
                if (update.one().a() && update.two().a() && (update.one().aWasPressed() || update.two().aWasPressed())) {
                    log.put("last combo", "both a");
                }
                // gamepad 1 holds the left bumper and presses x
                if (update.one().leftBumper() && update.one().xWasPressed()) log.put("last combo", "bumper x");
            });
        }
    }

    public static final Program program = ctx -> {
        // the program runs once, at init. it only builds: everything it makes runs on its own
        new MatchTimer(ctx.state(), ctx.log());
        new Combos(ctx.gamepads(), ctx.log());

        // the log can also follow a source
        ctx.log().put("state", ctx.state());

        // the driver station shows the keys you choose, in order
        ctx.log().driverStation().show("state", "elapsed", "last combo");
    };

    // an opmode can hand over to another program when it stops: this auto initialises the
    // "Op Modes" program in its place, so the drivers just press start again
    public static final Program phases = ctx -> {
        // messages show under the lines on the driver station
        ctx.log().message("when this stops, the opmode starts again as the Op Modes tutorial");
        ctx.next(program);
    };
}
