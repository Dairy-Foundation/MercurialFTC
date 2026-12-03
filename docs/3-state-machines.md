# State machines

A state machine is a reactive that is always in exactly one **mode**. Each mode decides which
messages the machine handles, and what it does with them. Switching mode switches behaviour.

Subsystems are written as state machines. The subsystem is in charge of itself: other code asks
it to change mode ("go to 1500", "hold", "stop"), and the subsystem decides what that means for
its motors. This is where Mercurial differs most from command based: there are no commands
fighting over a subsystem, only a subsystem deciding what to do.

The tutorial for this chapter is `StateMachines`, in
[Kotlin](../KotlinExamples/src/main/kotlin/org/firstinspires/ftc/teamcode/tutorials/StateMachines.kt)
and [Java](../JavaExamples/src/main/java/org/firstinspires/ftc/teamcode/tutorials/StateMachines.java).
It uses hardware from [chapter 5](5-hardware.md), but you don't need to have read it yet: a
snapshot is a reading of the hub, and a motor's port is where its power goes.

## A lift

```kotlin
class Lift(
    private val snapshots: SignalSource<Snapshot>,
    private val encoder: Encoder,
) : StateMachine("lift") {
    val power: SignalSource<Double> = signalSource("power", 0.0)

    private val idle = mode("idle") {
        publish(power, 0.0)
    }

    private fun manualMode(value: Double) = mode("manual") {
        publish(power, value)
    }

    private fun moving(target: Int) = mode("moving") {
        on(snapshots) { snapshot ->
            val error = target - snapshot.position(encoder)
            if (abs(error) < 20) switchTo(holding(target))
            else publish(power, (error * 0.01).coerceIn(-1.0, 1.0))
        }
    }

    private fun holding(target: Int) = mode("holding") {
        on(snapshots) { snapshot ->
            publish(power, ((target - snapshot.position(encoder)) * 0.005).coerceIn(-0.3, 0.3))
        }
        onExit { publish(power, 0.0) }
    }

    override fun initial() = idle

    fun idle() = switchTo(idle)
    fun manual(value: Double) = switchTo(manualMode(value))
    fun goTo(target: Int) = switchTo(moving(target))
}
```

In Java, a mode's body takes the mode as a parameter:

```java
private Mode moving(int target) {
    return mode("moving", m -> m.on(snapshots, snapshot -> {
        int error = target - snapshot.position(encoder);
        if (Math.abs(error) < 20) switchTo(holding(target));
        else publish(power, Math.max(-1.0, Math.min(1.0, error * 0.01)));
    }));
}
```

## Modes

`mode("moving") { ... }` makes a mode. Its body runs **each time the mode is entered**, and
declares what the mode does:

- Code in the body runs on entry: `idle` publishes zero power as it's entered, and needs nothing
  else.
- `on(...)` installs a handler for as long as the mode is current. `on` takes a port, one of the
  machine's own sinks, or a source. Given a source, the mode subscribes to it on entry and
  unsubscribes on exit, so `moving` only listens to snapshots while it's moving.
- `onExit { ... }` runs when the machine leaves the mode, for any reason, including the opmode
  stopping.

A mode that needs data is a function that makes a mode: `moving(target)` captures `target`, and
each call makes a fresh mode with its own target and its own local variables. A mode that needs
none (`idle`) can be made once and stored.

`initial()` returns the mode the machine starts in. It's entered on the machine's first turn,
before any message is handled.

## Switching modes

`switchTo(mode)` switches the machine to another mode:

- **From the machine's own code** (a handler, or a mode's body) the switch happens as soon as the
  current handler returns, before the next message. `moving` switches to `holding` from a handler
  when the lift arrives.
- **From anywhere else**, the switch happens on the machine's next turn. That's why `goTo` is safe
  to call from a gamepad binding or a fiber.
- If several switches are asked for before one happens, the last one wins.

Leaving a mode removes every handler it installed and runs its `onExit` actions, so a mode never
needs to clean up after another.

Every state machine publishes the label of its current mode on `currentMode`, which is handy for
telemetry:

```kotlin
ctx.telemetry.show("lift", lift.currentMode)
```

## Inputs that outlive a mode

When a mode subscribes to a source with `on(source)`, messages that haven't been handled yet are
dropped as the mode exits. That's usually what you want: the next mode starts fresh.

For inputs that must carry over between modes (a queue of commands, say) use a port, or one of
the machine's own sinks. Their messages stay where they are until a mode handles them.

## The subsystem pattern

The example robot's subsystems all follow the same shape:

- **Outputs are sources**: the lift publishes `power`, it doesn't own a motor. Something outside
  connects `power` to the motor's port. The same lift class could drive two motors, or a
  simulated one.
- **Inputs are ports or sources it's given**: the lift is given its snapshots, and the shooter in
  the example robot has a `motionStates` port. It doesn't know where they come from.
- **Commands are public methods** that call `switchTo` or `sendWork`, so they're safe from anywhere.
- **Nothing outside it decides its behaviour**: other code asks; the subsystem decides.

Because subsystems don't know about each other or about the gamepads, the same subsystem works in
teleop, in auto, in a test opmode, or with a different sensor. The robot class is where they're
wired together.

## Subclassing Mode

For a mode with a lot of its own state, you can subclass `Mode` and override `enter` and `exit`
instead of using `mode(...)`. Most modes are shorter as lambdas.

Next: [opmodes](4-opmodes.md).
