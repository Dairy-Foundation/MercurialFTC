package org.firstinspires.ftc.teamcode.tutorials

import dev.frozenmilk.dairy.mercurial.ftc.Program
import dev.frozenmilk.dairy.mercurial.messaging.EventPort
import dev.frozenmilk.dairy.mercurial.messaging.EventSource
import dev.frozenmilk.dairy.mercurial.messaging.Port
import dev.frozenmilk.dairy.mercurial.messaging.Promise
import dev.frozenmilk.dairy.mercurial.messaging.SignalSource
import dev.frozenmilk.dairy.mercurial.processes.Reactive

// a reactive is a process that only runs when a message arrives for it.
// everything it owns (its fields) is only touched by its own code,
// so it never needs locks, however many threads talk to it
class Counter : Reactive("counter") {
    // an input: other processes connect their sources to a port.
    // nothing but a connection can put a message here
    val increments: EventPort<Int> = eventPort("increments", Port.Need.Optional, Port.Senders.Multiple)

    // outputs: only this reactive can publish to its sources.
    // a signal source has a latest value, and new subscribers get it straight away
    val count: SignalSource<Int> = signalSource("count", 0)

    // an event source has no latest value: every event goes to everyone subscribed at the time
    val milestones: EventSource<Int> = eventSource("milestones")

    // state: only this reactive's code ever touches it
    private var total = 0

    init {
        // a handler for every message that arrives on the port
        listen(increments) { by ->
            total += by
            publish(count, total)
            if (total % 10 == 0) publish(milestones, total)
        }
    }

    // a command, safe to call from any thread: the work runs on this reactive's next turn
    fun reset() = sendWork {
        total = 0
        publish(count, total)
    }

    // a question: the answer arrives in a promise, which a fiber can await
    fun total(): Promise<Int> = ask { total }
}

// a reactive with a timer: every period, it publishes an event
class Ticker(periodMillis: Double) : Reactive("ticker") {
    val ticks: EventSource<Int> = eventSource("ticks")

    init {
        val _ = every(periodMillis) { publish(ticks, 1) }
    }
}

val reactives = Program { ctx ->
    // processes made while the program builds start when it returns,
    // and stop when the opmode stops
    val counter = Counter()
    val ticker = Ticker(250.0)

    // connecting a source to a port is how processes are wired together
    ctx.scope.connect(ticker.ticks, counter.increments)

    // a transform is a tiny reactive that turns one source into another.
    // returning null drops the message, so this only passes on presses of a
    val presses = ctx.scope.transform("a presses", ctx.gamepads) { if (it.one.aWasPressed) 5 else null }
    ctx.scope.connect(presses, counter.increments)

    // the log follows sources too, and the driver station shows the keys you choose
    ctx.log.put("count", counter.count)
    ctx.log.put("last milestone", counter.milestones) { it }
    ctx.log.driverStation.show("count", "last milestone")

    // bindings run for every gamepad update while the opmode is running
    ctx.bindings { gamepads ->
        if (gamepads.one.bWasPressed) counter.reset()
    }
}
