package org.firstinspires.ftc.teamcode.tutorials

import dev.frozenmilk.dairy.mercurial.ftc.GamepadUpdate
import dev.frozenmilk.dairy.mercurial.ftc.OpModeState
import dev.frozenmilk.dairy.mercurial.ftc.Program
import dev.frozenmilk.dairy.mercurial.ftc.Telemetry
import dev.frozenmilk.dairy.mercurial.messaging.EventSource
import dev.frozenmilk.dairy.mercurial.messaging.SignalSource
import dev.frozenmilk.dairy.mercurial.processes.Reactive

// times the match: it listens to the opmode's state, and ticks once a second while running
class MatchTimer(state: SignalSource<OpModeState>, telemetry: Telemetry) : Reactive("match timer") {
    // a telemetry item can be set from any process, whenever its value changes
    private val elapsed = telemetry.item("elapsed")
    private var startedAt = 0L

    init {
        // a signal source sends its current value as soon as we listen:
        // INIT at first, then LOOP when start is pressed, then STOP
        val _ = listen(state) { current ->
            if (current === OpModeState.LOOP) startedAt = System.nanoTime()
        }
        val _ = every(1000.0) {
            if (startedAt != 0L) elapsed.set("%.0f s".format((System.nanoTime() - startedAt) / 1e9))
        }
    }
}

// gamepads arrive as one event per update, holding both gamepads,
// so a reactive can react to combinations across both drivers
class Combos(gamepads: EventSource<GamepadUpdate>, telemetry: Telemetry) : Reactive("combos") {
    private val last = telemetry.item("last combo")

    init {
        val _ = listen(gamepads) { update ->
            // both drivers press a at once
            if (update.one.a && update.two.a && (update.one.aWasPressed || update.two.aWasPressed)) last.set("both a")
            // gamepad 1 holds the left bumper and presses x
            if (update.one.leftBumper && update.one.xWasPressed) last.set("bumper x")
        }
    }
}

val opModes = Program { ctx ->
    // the program runs once, at init. it only builds: everything it makes runs on its own
    MatchTimer(ctx.state, ctx.telemetry)
    Combos(ctx.gamepads, ctx.telemetry)

    // telemetry can also follow a source
    ctx.telemetry.show("state", ctx.state)
}

// an opmode can hand over to another program when it stops: this auto initialises the
// "Op Modes" program in its place, so the drivers just press start again
val phases = Program { ctx ->
    ctx.telemetry.item("note").set("when this stops, the opmode starts again as the Op Modes tutorial")
    ctx.next(opModes)
}
