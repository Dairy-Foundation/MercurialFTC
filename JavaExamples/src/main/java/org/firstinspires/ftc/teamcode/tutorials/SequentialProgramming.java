package org.firstinspires.ftc.teamcode.tutorials;

import dev.frozenmilk.dairy.mercurial.ftc.Program;
import dev.frozenmilk.dairy.mercurial.ftc.Telemetry;
import dev.frozenmilk.dairy.mercurial.messaging.EventPort;
import dev.frozenmilk.dairy.mercurial.processes.Fiber;

public class SequentialProgramming {
    // a fiber is a process whose code runs top to bottom, and may block: it is how you write
    // "do this, then wait for that, then do this".
    // a fiber with its own ports can receive messages, one at a time, when it is ready for them
    public static class MilestoneWaiter extends Fiber<Integer> {
        public final EventPort<Integer> milestones = eventPort("milestones");

        public MilestoneWaiter() {
            super("milestone waiter");
        }

        @Override
        protected Integer run() {
            // waits for the next message on the port, or gives up after 5 seconds
            Integer milestone = receive(milestones, 5000.0);
            return milestone == null ? -1 : milestone;
        }
    }

    public static final Program program = ctx -> {
        // the reactives from the reactives tutorial
        Reactives.Counter counter = new Reactives.Counter();
        Reactives.Ticker ticker = new Reactives.Ticker(100.0);
        ctx.scope().connect(ticker.ticks, counter.increments);

        MilestoneWaiter waiter = new MilestoneWaiter();
        ctx.scope().connect(counter.milestones, waiter.milestones);

        Telemetry.Item status = ctx.telemetry().item("auto");

        // a task is a fiber that returns nothing: a good shape for an auto
        ctx.scope().spawnTask("auto", fiber -> {
            // wait for start
            fiber.await(ctx.started());

            status.set("waiting a second");
            fiber.sleep(1000.0);

            // ask a reactive a question, and wait for the answer
            int total = fiber.await(counter.total());
            status.set("the counter was at " + total);
            fiber.sleep(1000.0);

            // do two things at once, and wait for both: each fiber's result completes when it returns
            Fiber<Integer> left = ctx.scope().spawnFiber("left", f -> {
                f.sleep(500.0);
                return 1;
            });
            Fiber<Integer> right = ctx.scope().spawnFiber("right", f -> {
                f.sleep(800.0);
                return 2;
            });
            int both = fiber.await(left.getResult()) + fiber.await(right.getResult());
            status.set("both finished: " + both);

            // wait for another fiber, with a timeout
            if (fiber.await(waiter.getResult(), 2000.0)) status.set("reached " + waiter.getResult().get());
            else status.set("no milestone yet");

            // returning ends the fiber. if the opmode stops first, the fiber is stopped wherever it
            // is waiting, so an auto never has to check whether it should keep going
        });
    };
}
