package org.firstinspires.ftc.teamcode.tutorials

import dev.frozenmilk.dairy.mercurial.ftc.Program
import dev.frozenmilk.dairy.mercurial.messaging.EventPort
import dev.frozenmilk.dairy.mercurial.processes.Fiber

// a fiber is a process whose code runs top to bottom, and may block: it is how you write
// "do this, then wait for that, then do this".
// a fiber with its own ports can receive messages, one at a time, when it is ready for them
class MilestoneWaiter : Fiber<Int>("milestone waiter") {
    val milestones: EventPort<Int> = eventPort("milestones")

    override fun run(): Int {
        // waits for the next message on the port, or gives up after 5 seconds
        return receive(milestones, 5000.0) ?: -1
    }
}

val sequential = Program { ctx ->
    // the reactives from the reactives tutorial
    val counter = Counter()
    val ticker = Ticker(100.0)
    ctx.scope.connect(ticker.ticks, counter.increments)

    val waiter = MilestoneWaiter()
    ctx.scope.connect(counter.milestones, waiter.milestones)

    val status = ctx.telemetry.item("auto")

    // a task is a fiber that returns nothing: a good shape for an auto
    ctx.scope.spawnTask("auto") { fiber ->
        // wait for start
        fiber.await(ctx.started)

        status.set("waiting a second")
        fiber.sleep(1000.0)

        // ask a reactive a question, and wait for the answer
        val total = fiber.await(counter.total())
        status.set("the counter was at $total")
        fiber.sleep(1000.0)

        // do two things at once, and wait for both: each fiber's result completes when it returns
        val left = ctx.scope.spawnFiber<Int>("left") { f ->
            f.sleep(500.0)
            1
        }
        val right = ctx.scope.spawnFiber<Int>("right") { f ->
            f.sleep(800.0)
            2
        }
        val both = fiber.await(left.result) + fiber.await(right.result)
        status.set("both finished: $both")

        // wait for another fiber, with a timeout
        if (fiber.await(waiter.result, 2000.0)) status.set("reached ${waiter.result.get()}")
        else status.set("no milestone yet")

        // returning ends the fiber. if the opmode stops first, the fiber is stopped wherever it
        // is waiting, so an auto never has to check whether it should keep going
    }
}
