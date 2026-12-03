# Opmodes

This chapter covers how your code becomes opmodes on the driver station, and what an opmode gives
it: hardware, gamepads, logging, and its own state.

The tutorials for this chapter are `Tutorials`, which registers every tutorial, and `OpModes`, in
[Kotlin](../KotlinExamples/src/main/kotlin/org/firstinspires/ftc/teamcode/tutorials)
and [Java](../JavaExamples/src/main/java/org/firstinspires/ftc/teamcode/tutorials).

## Registering opmodes: UserMain

Mercurial doesn't use `@TeleOp` and `@Autonomous`. Instead, you write a **user main**: a static
`UserMain` (a Kotlin `object`, or a `public static final` field in Java) that registers your
opmodes.

```kotlin
object ExampleMain : UserMain {
    override fun main(main: Main) {
        main.teleop("Example Teleop", teleop(Pose(72.0, 72.0)))
        main.autonomous("Example Auto", auto)
    }
}
```

```java
public static final UserMain main = main -> {
    main.teleop("Example Teleop", Teleop.teleop(new Pose(72.0, 72.0)));
    main.autonomous("Example Auto", Auto.auto);
};
```

Mercurial finds every user main when the robot app starts, and runs it. `main.teleop`,
`main.autonomous` and `main.utility` take a name, a program, and optionally a group;
`autonomous` can also name a transition target.

Because registering is just code, you can register the same program several times with different
arguments (a red and a blue auto, say) or skip opmodes you don't want on the driver station.

When Sloth reloads your code, everything your user mains registered is unregistered, and they run
again. Anything they built in the main scope is stopped first.

## Programs

A **program** is what an opmode runs: a function that takes the opmode's context and builds
processes.

```kotlin
val reactives = Program { ctx ->
    val counter = Counter()
    val ticker = Ticker(250.0)
    ctx.scope.connect(ticker.ticks, counter.increments)
}
```

```java
public static final Program program = ctx -> {
    Counter counter = new Counter();
    Ticker ticker = new Ticker(250.0);
    ctx.scope().connect(ticker.ticks, counter.increments);
};
```

The program runs **once**, when the opmode is initialised. It doesn't loop. It builds the
processes the opmode needs, connects them, and returns; then everything it built starts. When the
opmode stops, everything it built is stopped. There's no `loop()`, `waitForStart()` or
`opModeIsActive()` to write: reactives react, and fibers wait for start themselves
([chapter 6](6-sequential-programming.md)).

A program that needs arguments is a function that returns a program, like `teleop(pose)` above.

## The context

The context a program is given holds:

- `scope`: the opmode's scope, for `connect`, `transform` and spawning fibers.
- `hardware`: the robot's hardware ([chapter 5](5-hardware.md)).
- `log`: the opmode's log, for the driver station, FTC Dashboard and other backends.
- `tunables`: values you can change while the robot runs ([chapter 10](10-logging-and-tunables.md)).
- `gamepads`: one event per gamepad update, holding both gamepads.
- `state`: the opmode's state, as a signal: `INIT`, then `LOOP` once start is pressed, then `STOP`.
- `started`: a promise that completes when start is pressed.
- `metadata`: the opmode's name, group and flavour.

## Gamepads

Gamepad updates arrive as one event holding **both** gamepads: `update.one` and `update.two`.
Each has the current state of every button and stick, and `...WasPressed` and `...WasReleased`
for every button, so you can react to presses, and to combinations across both drivers.

The simplest way to use them is **bindings**:

```kotlin
ctx.bindings { gamepads ->
    val driver = gamepads.one
    val operator = gamepads.two
    r.drivetrain.drive(-driver.leftStickY, driver.leftStickX, driver.rightStickX)
    if (operator.aWasPressed) r.shooter.target(targetA)
}
```

Bindings run for every gamepad update **while the opmode is running** (not during init). Keep
all of your driver inputs in one place like this, and have it call your subsystems' commands. The
subsystems then never depend on which driver, button or stick controls them.

A reactive can also listen to `ctx.gamepads` itself, which is useful for inputs that should work
during init too. The `OpModes` tutorial does this to react to button combinations.

## Logging

Mercurial doesn't have telemetry lines to keep up to date. Instead, processes **log** values,
and the driver station shows the ones you choose.

Any process can log a value under a key, from any thread, whenever it has something new:

```kotlin
log.put("elapsed", "12 s")
```

or have the log follow a source:

```kotlin
ctx.log.put("count", counter.count)
ctx.log.put("Battery", snapshots) { it.battery }
```

Then pick what the driver station shows, in order:

```kotlin
ctx.log.driverStation.show("elapsed", "count")
```

Messages (`ctx.log.message("following path 1")`) show under those lines.

Everything logged also goes to FTC Dashboard, if your robot has it, and to any other log
backends. [Chapter 10](10-logging-and-tunables.md) covers the rest: the types you can log,
the dashboard and its field, tunable values, and adding backends.

## The opmode's state

`ctx.state` is a signal: a reactive that listens to it gets the current state straight away, then
every change. The `OpModes` tutorial's match timer starts timing when the state becomes `LOOP`.
`STOP` is published just before the opmode's processes are stopped.

## Phases: handing over to another program

An auto can hand over to its teleop when it stops:

```kotlin
ctx.next(teleop(r.drivetrain.pose() ?: end))
```

When an opmode that called `next` stops, the same opmode is initialised again, running the next
program. The drivers just press start again. Pass the next program whatever it needs from the
first one, like the robot's last pose. Afterwards, the opmode goes back to its original program.

## Robot classes

Subsystems don't know about each other, so something has to wire them together. The example
robot does this in a **robot class**: it makes the subsystems, connects their sources to motor
ports and to each other, and sets up logging. Teleops and autos each make a robot, and add their
own bindings or fibers.

You can make several robot classes: one for the full robot, one for testing a single subsystem,
one for tuning. Because the wiring is outside the subsystems, recombining them is easy.

Next: [hardware](5-hardware.md).
