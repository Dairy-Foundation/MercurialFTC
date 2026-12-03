# Sequential programming

Reactives and state machines are the right shape for most robot code: they react to what's
happening. Some code is better written as a sequence: "drive to the basket, then raise the lift,
then wait until it's up, then score". That's what **fibers** are for.

A fiber is a process whose code runs from top to bottom, and may **wait** in the middle: for some
time, for a message, or for an answer. Autos are usually a fiber that drives the robot's
subsystems, which are still state machines.

The tutorial for this chapter is `SequentialProgramming`, in
[Kotlin](../KotlinExamples/src/main/kotlin/org/firstinspires/ftc/teamcode/tutorials/SequentialProgramming.kt)
and [Java](../JavaExamples/src/main/java/org/firstinspires/ftc/teamcode/tutorials/SequentialProgramming.java).

## Spawning a fiber

```kotlin
ctx.scope.spawnTask("auto") { fiber ->
    fiber.await(ctx.started)

    fiber.sleep(1000.0)

    val total = fiber.await(counter.total())
}
```

```java
ctx.scope().spawnTask("auto", fiber -> {
    fiber.await(ctx.started());

    fiber.sleep(1000.0);

    int total = fiber.await(counter.total());
});
```

`spawnTask` starts a fiber that returns nothing. `spawnFiber` starts one that returns a value,
available as its `result` promise.

A fiber made while a program builds starts with everything else, at init. An auto's first step
is usually to wait for start: `fiber.await(ctx.started)`.

## Waiting

A fiber can wait in several ways:

- `fiber.sleep(millis)`: for some time.
- `fiber.await(promise)`: for a promise, returning its value. Promises come from a reactive's
  `ask`, from a subsystem command that completes later (the example drivetrain's `follow(path)`),
  or from another fiber's `result`.
- `fiber.await(promise, timeoutMillis)`: the same, giving up after a timeout. It returns whether
  the promise completed.
- `receive(port)` and `receive(port, timeoutMillis)`: for the next message on one of the fiber's
  own ports.
- `select(timeoutMillis, port1, port2, ...)`: for whichever of several ports has a message first.
  It returns that port (or `null` on timeout) without taking the message; `receive` it next.

A fiber that loops without waiting should call `checkpoint()` now and then.

Waiting is the one thing reactives can't do, and the one thing fibers are for. If you find
yourself writing a loop that waits for a condition in a reactive, that's a fiber, or a state
machine mode that reacts when the condition becomes true.

## Fibers with ports

To receive messages, a fiber needs ports of its own, so it's written as a class:

```kotlin
class MilestoneWaiter : Fiber<Int>("milestone waiter") {
    val milestones: EventPort<Int> = eventPort("milestones")

    override fun run(): Int {
        return receive(milestones, 5000.0) ?: -1
    }
}
```

Connect a source to its port like any other process. Messages wait in the port until the fiber
receives them.

## Doing several things at once

Spawn a fiber for each, and wait for their results:

```kotlin
val left = ctx.scope.spawnFiber<Int>("left") { f -> f.sleep(500.0); 1 }
val right = ctx.scope.spawnFiber<Int>("right") { f -> f.sleep(800.0); 2 }
val both = fiber.await(left.result) + fiber.await(right.result)
```

Often you don't need to: telling two subsystems to change mode starts both at once, because each
runs on its own. A fiber only needs to wait for the ones whose results matter to the next step.

## Stopping

When the opmode stops, every fiber is stopped, wherever it is waiting: a waiting call throws
`ProcessKilled`, and the fiber ends. You never need to check whether an auto should keep going.
Don't catch `ProcessKilled` (or `Throwable`) around waiting calls; if you need to clean up, use
`finally`.

If a fiber's code throws anything else, the fiber fails. The failure is logged, and its `result`
promise fails, so whatever awaits it finds out.

## Autos

The example robot's auto puts this together:

```kotlin
ctx.scope.spawnTask("auto") { fiber ->
    fiber.await(ctx.started)

    if (fiber.await(r.drivetrain.follow(path1)) != FollowResult.Ok) return@spawnTask
    fiber.sleep(10_000.0)
    if (fiber.await(r.drivetrain.follow(path2)) != FollowResult.Ok) return@spawnTask

    ctx.next(teleop(r.drivetrain.pose() ?: end))
}
```

The drivetrain is a state machine. `follow` switches it into its following mode and returns a
promise that completes when the path is done; the auto waits for it, then moves on. The
drivetrain does the driving; the fiber only decides what comes next.

## Threads

A fiber runs on a thread of its own while it's alive, borrowed from a pool. That's why it can
wait, and why you shouldn't spawn thousands of them. Pass `dedicated = true` when spawning to give
a fiber a fresh thread instead of a pooled one (for a fiber that needs its own thread priority).

Next: [I2C devices and cameras](7-i2c-and-cameras.md).
