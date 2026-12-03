# Logging, tunable values and diagnostics

[Chapter 4](4-opmodes.md) introduced logging. This chapter covers the rest: what you can log,
where it goes, values you can change while the robot runs, and how Mercurial tells you when your
code is too slow.

FTC Dashboard is optional. If your robot has it (Slothboard, or the original), everything you log
and every tunable value shows up there too, with nothing to set up.

The tutorial for this chapter is `LoggingAndTunables`, in
[Kotlin](../KotlinExamples/src/main/kotlin/org/firstinspires/ftc/teamcode/tutorials/LoggingAndTunables.kt)
and [Java](../JavaExamples/src/main/java/org/firstinspires/ftc/teamcode/tutorials/LoggingAndTunables.java).

## Logging values

`ctx.log.put(key, value)` logs a value under a key. Keys are paths, like `"Shooter/Velocity"`,
so related values group together. You can log:

- booleans, whole numbers (as 64 bit integers), `float`s and `double`s;
- strings, and enums (as their names);
- arrays of any of those;
- `Pose2d`s, and arrays of them.

These are the types WPILOG files and NetworkTables use, so whatever you log can be stored as it
is. A key keeps the type it was first logged with: logging a string under a key that holds numbers
throws.

Logging is safe from any thread, and cheap: it only records the value and the time. A writer on
a thread of its own passes everything on to the log's **backends**, in the order it was logged.

To log everything a source publishes, give `put` the source, and optionally a function that
turns each value into something loggable (returning `null` skips one):

```kotlin
ctx.log.put("Shooter/Mode", shooter.currentMode)
ctx.log.put("Shooter/Current", snapshots) { it.current(shooterMotor) }
ctx.log.put("Drivetrain/Pose", drivetrain.motionStates) { PedroLogging.pose(it.pose()) }
```

### Poses

A `Pose2d` is a position on the field and a heading: inches and radians, in Pedro's coordinates
by default (the origin in a corner, both axes from 0 to 144). `PedroLogging.pose` and
`PedroLogging.path` turn Pedro's poses and paths into them.

### Messages

`ctx.log.message(text)` logs a line of text, and `ctx.log.message(source) { ... }` logs one for
each event from a source. Messages also go to the robot log, so you can read them after the match
(set `messagesToRobotLog` to false to stop that).

## The driver station

The driver station is one of the backends. It shows only the keys you choose, as
`caption : value` lines, then the most recent messages:

```kotlin
ctx.log.driverStation.show("Drivetrain/Mode", "Shooter/Mode")
ctx.log.driverStation.showAs("Drivetrain/Pose", "pose")
```

`show` captions each line with its key, and `showAs` lets you pick the caption. Lines show in
the order you add them, and `hide` removes one. A key with nothing logged yet shows just its
caption. You can change these at any time, from any thread.

It's sent every `periodMillis` (100 ms by default) when something it shows changed, and at least
once a second. Its other settings:

- `decimals`: how many decimal places numbers are shown with (3 by default).
- `messageCapacity`: how many messages are shown (9 by default; 0 for none).
- `messageOrder`: `OLDEST_FIRST` (the default) or `NEWEST_FIRST`.
- `displayFormat`: `CLASSIC`, `MONOSPACE` (to line columns up) or `HTML` (to colour values with
  tags like `<font color="red">`).

Mercurial never uses the SDK's own telemetry: it builds each driver station message itself. The
SDK adds the battery voltage to every message by reading each hub's voltage sensor, which
normally means waiting on the hub. While an opmode runs, Mercurial answers those reads with the
voltage the hub links last read, so showing the battery costs nothing.

## FTC Dashboard

Every `ctx.log.dashboard.periodMillis` (50 ms by default), the dashboard gets:

- the latest value of every key, so any number can be graphed;
- the most recent messages (`messageCapacity`, 9 by default);
- the field, with every logged `Pose2d` drawn as a robot, and every array of poses as a line
  through them (set `drawPoses` to false to stop that).

Set `fieldFrame` to `FieldFrame.FTC` if your poses use the FTC standard coordinates (the origin in
the middle of the field) instead of Pedro's.

### Drawing your own

For anything else, draw on the dashboard's field yourself. Drawings are made of **layers**, drawn
over the logged poses in the order you made them. Each layer shows one drawing, which you
replace whenever something changes:

```kotlin
ctx.log.dashboard.layer("centre").draw { field -> field.stroke("#9E9E9E").circle(72.0, 72.0, 2.0) }

ctx.log.dashboard.draw("target", shooter.targets) { field, target ->
    field.stroke("red").fillCircle(target.x, target.y, 2.0)
}
```

A `Field` has the usual drawing calls: `stroke`, `fill`, `strokeWidth` and `alpha` set how things
look, and `circle`, `line`, `polyline`, `polygon`, `rect`, `text` and `robot` draw. `PedroLogging`
can draw Pedro's poses and paths too. Drawings only go to the dashboard: they aren't logged.

## Tunable values

A tunable value is one you can change while the robot runs: a gain you're tuning, a target, a
speed.

```kotlin
val gain = ctx.tunables.value("Shooter/distanceGain", 0.001)
ctx.scope.connect(gain.values, shooter.distanceGain)
```

`value` takes a key and a default, which can be a boolean, a number, a string or an enum. It
returns a `Tunable`:

- `values` is a signal source: the current value, then every change. Connect it to a port, or
  listen to it, like any other source. The subsystem doesn't know the value can be tuned.
- `get()` is the current value, from any thread.
- `set(value)` changes it from code.

On FTC Dashboard, `"Shooter/distanceGain"` shows in the configuration panel as `distanceGain`
in `Shooter` (a key without a `/` goes in `Tunables`). Every change is also logged, under
`Tunables/` and its key, so a log shows what the values were.

Every opmode that asks for the same key shares one value, and a change lasts until your code is
reloaded. So you can tune in one run, stop, and carry on from the same values in the next. Write
the values you settle on back into your code, since a reload or a restart goes back to the
defaults. Without the dashboard (or another tunable backend), a tunable value stays at its default
unless your code sets it.

## Adding backends

The driver station and FTC Dashboard are built in. Others, like a NetworkTables server for
AdvantageScope or a WPILOG file, plug in the same way:

```kotlin
class ConsoleBackend : LogBackend {
    override fun value(record: Record) {
        // record.key, record.type (with its WPILOG name), record.value and record.nanos
    }

    override fun message(message: Message) {}
}

Logging.addBackend { info -> ConsoleBackend() }
```

Each opmode makes its own backends, with `LogInfo` saying which opmode it is. The log's writer
calls a backend only from its own thread: `open`, then each value and message in the order they
were logged, with `step` after each batch, then `close` when the opmode stops. So a backend needs
no locks, and can write files or talk to the network without holding up the processes that log.
A backend that throws is closed and dropped, and the rest carry on.

Tunable values work the same way: a `TunableBackend` added with `Logging.addTunableBackend` is
given each tunable value to show, and sets it when it's edited.

## Diagnostics: when your code is too slow

Reactives share a few threads, so a handler that takes too long holds up everything else
([chapter 9](9-lifetimes-and-failures.md)). Mercurial shows these problems on the driver
station, in the same places the SDK shows its own:

- **Warnings**, in yellow:
  - a reactive that took more than 5 ms in one turn (a slow turn);
  - one that took more than 20 ms (a severe turn), which also plays the warning sound;
  - a turn or adapter step that has been running for 50 ms (stuck);
  - too many fibers alive at once.
- **Errors**, in red: a process that threw, or a host that failed.

Each message names the process and tells you to check the robot log, where you'll find the
details: every report, and for stuck code, a stack trace showing where it was. Warnings and errors
are cleared when the next opmode is initialised.

The first turns after an opmode is initialised are often slow while Java loads classes, so slow
turns in the first second only go to the robot log. Severe and stuck turns always show. To change
this, set `Diagnostics.slowTurnGraceMillis`, or set `Diagnostics.showSlowTurns` to false to only
log slow turns.

Back to [the introduction](../introduction.md).
