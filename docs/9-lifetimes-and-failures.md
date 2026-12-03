# Lifetimes and failures

This chapter covers what happens when processes stop, and when things go wrong. You don't need it
to write your first opmodes, but you will when you write longer-lived code, or want to know why a
subsystem stopped.

## Scopes

Every process belongs to a **scope**, and scopes are nested:

- the **core** scope lives as long as the robot app;
- the **main** scope holds whatever your user mains build, and is closed when Sloth reloads your
  code;
- each **opmode** gets its own scope, inside the main scope, closed when the opmode stops.

A process is made in whichever scope is being built: a program builds into its opmode's scope, so
everything a program makes (including everything its robot class makes) stops when the opmode
stops. Services that should outlive an opmode (a log, say) can be built in the main scope from a
user main.

### Building

A scope builds in one go: `scope.build { ... }`. Every process made inside starts only once the
block returns, after every required port has been checked. If the block throws (a claim fails, a
required port isn't connected, your own code throws), nothing it made starts: everything is
stopped, every hardware claim is released, and the error is shown on the driver station. You'll
never get half a robot.

A program is already run inside a build, so you rarely call `build` yourself. You might, to add
processes to a scope that's already running.

### Closing

Closing a scope stops every process in it, then runs whatever was registered with
`scope.onClose { ... }`, newest first. Hardware claims and SDK resources are released this way.
`close` waits for processes to stop, so don't call it from a reactive; use `closeAsync`.

When an opmode stops, its state becomes `STOP`, then its scope is closed. Reactives stop between
turns; fibers stop at their next wait ([chapter 6](6-sequential-programming.md)); adapters
stop between steps and close their devices. A process that hasn't stopped within half a second is
reported, and its outputs are ignored.

## Exit reasons

When a process stops, it has an **exit reason**:

- `Normal`: a fiber's code returned.
- `Killed`: it was stopped (its scope closed, `kill()` was called, or the build it was made in
  failed).
- `Failed`: its own code threw. The error is reported.
- `HostFailed`: another adapter sharing its thread threw (see below).

A failed process stops. The rest of the opmode keeps running: outputs it drove go to their safe
values ([chapter 5](5-hardware.md)), and anything waiting on its promises finds out. So a bug in
your intake's code doesn't stop your drivetrain.

## Watching other processes

To find out when a process stops, **monitor** it:

```kotlin
val downs: EventPort<Down> = eventPort("downs")

init {
    listen(downs) { down -> /* down.process, down.reason */ }
}

// while building
scope.monitor(intake, watcher.downs)
```

A `Down` arrives exactly once, even if the process had already stopped. A process can also monitor
another from its own code with `monitor(target, port)`. `cancel()` the returned monitor to stop
watching.

To make two processes stop together, **link** them: `link(other)`, from one of their own code. If
either stops for any reason except `Normal`, the other stops with the same reason. Link processes
that make no sense alone: a subsystem and the reactive that feeds it, say.

## Adapters share their threads

Adapters on the same thread (every I2C device on a USB device, say) run one after another. If one
throws, the thread can't be trusted any more, so every adapter on it stops: the one that threw with
`Failed`, the others with `HostFailed`. That's why drivers should report faults in their readings,
not throw.

## Slow code

Reactives share a few threads, so a handler that takes too long delays every other reactive. To
help you find slow code, Mercurial reports:

- a **slow turn** (a handler, or a batch of them, longer than 5 ms) once per process and mode, then
  as a summary;
- a **severe** turn (longer than 20 ms) every time;
- a turn or adapter step that's been running for 50 ms, with a stack trace showing where it is.

Reports go to the robot controller's log, and the driver station shows them as warnings, with
failed processes as errors ([chapter 10](10-logging-and-tunables.md#diagnostics-when-your-code-is-too-slow)).
Pauses that hit the whole app (garbage collection, the OS) aren't blamed on the process that
happened to be running.

The usual causes are waiting in a handler (use a fiber), talking to hardware in a handler (use an
adapter), and doing too much work on every message (do it in `afterTurn`, once per batch). The
first turns after an opmode starts are often slow while Java loads classes; that settles down.

Fibers are reported too if you have more than 16 alive at once, which usually means they're being
started faster than they finish.

Next: [logging, tunable values and diagnostics](10-logging-and-tunables.md). The
[philosophy](../philosophy.md) explains why Mercurial is built this way.
