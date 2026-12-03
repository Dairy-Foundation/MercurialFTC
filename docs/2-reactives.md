# Reactives

A reactive is a process that only runs when a message arrives for it. It handles the message,
and goes back to waiting. Most robot code is reactive.

The tutorial for this chapter is `Reactives`, in
[Kotlin](../KotlinExamples/src/main/kotlin/org/firstinspires/ftc/teamcode/tutorials/Reactives.kt)
and [Java](../JavaExamples/src/main/java/org/firstinspires/ftc/teamcode/tutorials/Reactives.java).

## A counter

```kotlin
class Counter : Reactive("counter") {
    val increments: EventPort<Int> = eventPort("increments", Port.Need.Optional, Port.Senders.Multiple)
    val count: SignalSource<Int> = signalSource("count", 0)
    val milestones: EventSource<Int> = eventSource("milestones")

    private var total = 0

    init {
        listen(increments) { by ->
            total += by
            publish(count, total)
            if (total % 10 == 0) publish(milestones, total)
        }
    }

    fun reset() = sendWork {
        total = 0
        publish(count, total)
    }

    fun total(): Promise<Int> = ask { total }
}
```

```java
public static class Counter extends Reactive {
    public final EventPort<Integer> increments = eventPort("increments", Port.Need.Optional, Port.Senders.Multiple);
    public final SignalSource<Integer> count = signalSource("count", 0);
    public final EventSource<Integer> milestones = eventSource("milestones");

    private int total = 0;

    public Counter() {
        super("counter");
        listen(increments, by -> {
            total += by;
            publish(count, total);
            if (total % 10 == 0) publish(milestones, total);
        });
    }

    public void reset() {
        sendWork(() -> {
            total = 0;
            publish(count, total);
        });
    }

    public Promise<Integer> total() {
        return ask(() -> total);
    }
}
```

Everything a reactive needs is in this example.

**Its interface** is its ports, its sources and its public methods:

- `increments` is an input. Other processes connect a source to it. It's an event port, because
  every increment counts. `Port.Need.Optional` means the counter is happy with nothing connected
  (the default, `Required`, refuses to start without a connection), and `Port.Senders.Multiple`
  means several sources can be connected at once (the default, `Single`, allows one).
- `count` is a signal source: there's always a current count, and a new subscriber gets it
  straight away. It starts at `0`.
- `milestones` is an event source: each milestone happens once.

**Its state** is `total`. Only the counter's own code touches it, so it needs no locks.

**Its behaviour** is its handlers. `listen(increments) { ... }` handles every message that
arrives on the port, one at a time. Handlers should be quick: they share their thread with every
other reactive, so do the work and return. Never sleep or wait in a handler; waiting is what
fibers are for ([chapter 6](6-sequential-programming.md)).

**`publish`** sends a message to everything connected to one of the counter's sources. Only the
counter can publish to its own sources.

## Commands and questions

Other code can't touch `total`, so how does anything reset the counter?

- **`sendWork { ... }`** runs a block of code on the reactive's next turn, as if it were a handler.
  It's safe to call from any thread. Public methods that change a reactive are written this way:
  `reset()` can be called from a gamepad binding, a fiber, or another reactive.
- **`ask { ... }`** runs a block on the reactive's next turn and returns a **promise** of its result.
  A fiber can wait for it with `fiber.await(counter.total())`; a reactive can be called back when
  it completes with `onComplete(promise) { ... }`.

## Timers

A reactive can run code on a timer:

```kotlin
class Ticker(periodMillis: Double) : Reactive("ticker") {
    val ticks: EventSource<Int> = eventSource("ticks")

    init {
        every(periodMillis) { publish(ticks, 1) }
    }
}
```

`every(periodMillis) { ... }` runs a block repeatedly, and `after(delayMillis) { ... }` runs one
once. Both return a timer you can `cancel()`. If a reactive falls behind, `every` runs once to
catch up, not once for every missed period.

## Wiring reactives together

```kotlin
val counter = Counter()
val ticker = Ticker(250.0)
ctx.scope.connect(ticker.ticks, counter.increments)
```

`connect` joins a source to a port. You can connect:

- an event source to an event port,
- a signal source to a signal port,
- a signal source to an event port (every value it publishes becomes an event).

Processes made while a program is building start together when it finishes, so the order you
make them in doesn't matter, and nothing runs before everything is connected.

## Listening to a source directly

A reactive can also subscribe to a source itself, without a port:

```kotlin
listen(state) { current -> ... }
```

This is handy when a reactive is given a source when it's made (the match timer and gamepad
examples in chapter 4 do this). `listen` returns the sink the messages arrive on; pass it
to `unlisten` to stop. Prefer ports for a subsystem's main inputs: they make the wiring visible
from outside.

## Transforms

A **transform** is a tiny reactive that turns one source into another:

```kotlin
val presses = ctx.scope.transform("a presses", ctx.gamepads) { if (it.one.aWasPressed) 5 else null }
ctx.scope.connect(presses, counter.increments)
```

The function runs for every message. Returning `null` drops it, so a transform filters as well
as maps. A transform of a signal source is a signal source, and of an event source an event
source.

## Logging

The log follows sources too, and the driver station shows the keys you choose:

```kotlin
ctx.log.put("count", counter.count)
ctx.log.put("last milestone", counter.milestones) { it }
ctx.log.driverStation.show("count", "last milestone")
```

Logging is covered properly in [chapter 4](4-opmodes.md).

## Kotlin shorthand

In Kotlin, ports and sources can be named after the property they're stored in:

```kotlin
val count by signalSource(0)
val increments by eventPort<Int>(Port.Need.Optional, Port.Senders.Multiple)
```

## Other tools

You won't need these often:

- `afterTurn()`, which you can override, runs at the end of every turn, once a batch of
  messages has been handled. Use it to publish one result after handling several messages.
- `defer { ... }` runs a block right after the current handler returns.
- `eventSink()` and `signalSink()` make private sinks for commands, which a public method sends to.
  State machines use them for driver inputs (see the example robot's drivetrain).

Next: [state machines](3-state-machines.md).
