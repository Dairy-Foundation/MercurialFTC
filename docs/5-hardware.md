# Hardware

Mercurial talks to the hardware on your Control Hub and Expansion Hubs for you. Your code never
touches an SDK device: it publishes what it wants outputs to do, and reads what inputs measured
from **snapshots**.

The tutorial for this chapter is `Hardware`, in
[Kotlin](../KotlinExamples/src/main/kotlin/org/firstinspires/ftc/teamcode/tutorials/Hardware.kt)
and [Java](../JavaExamples/src/main/java/org/firstinspires/ftc/teamcode/tutorials/Hardware.java).

## The hub link

Each USB device (a Control Hub, and any Expansion Hub on its RS485 cable; or an Expansion Hub
plugged into USB) gets a **hub link**: a driver running on a thread of its own. Over and over,
as fast as the hubs answer, it:

1. takes the latest value for every output,
2. writes the outputs whose values changed,
3. bulk reads each hub once (every encoder, digital and analog input at the same moment),
4. now and then, reads the battery and any motor currents you asked for,
5. publishes a **snapshot** of everything it read.

Nothing else writes your outputs or reads your hubs, so there are no conflicting writes, no
unnecessary reads, and every value in a snapshot comes from the same instant.

## Claiming devices

Before using a port on a hub, you **claim** it. You can claim it by its name in the robot
configuration:

```kotlin
val flywheel = ctx.hardware.motor("flywheel", zeroPowerBehavior = DcMotor.ZeroPowerBehavior.FLOAT)
val encoder = ctx.hardware.encoder("flywheel", DcMotorSimple.Direction.REVERSE)
val limit = ctx.hardware.digital("limit")
```

or by hub and port:

```kotlin
val controlHub = ctx.hardware.hub("Control Hub")
val claw = controlHub.servo(0)
val potentiometer = controlHub.analog(0)
```

A claim gives you a **device**: a description of the port, used as a key to read it or a port to
drive it. Each port can be claimed once; claiming one twice fails, and the error says where the
first claim was made. A motor port and its encoder are separate claims, so you can read an
encoder whose motor drives something else (or nothing).

Claims are made while a program builds. Directions and zero power behaviour are set when claiming;
the robot configuration's settings for them aren't used.

## Outputs: connect a source

A motor or servo has a **port**. Connect a source to it, and the hub link sends that source's
latest value:

```kotlin
ctx.scope.connect(claw.position, clawServo.port)
ctx.scope.connect(flywheel.power, flywheelMotor.port)
```

A port takes **one source at a time**: connecting a second one fails. So at most one process can
ever drive a motor, and reading your program's connections tells you which.

Motors take power from -1 to 1. There's no velocity or position mode on the hub: close those
loops in your own processes (like the tutorial's flywheel, or the lift in the previous chapter),
with readings from snapshots.

Servos take position from 0 to 1, with the direction applied.

### Safe values

An output is at its **safe value** when nothing is connected to it, when the process that
published to it has stopped, or while outputs are disabled:

- **Motors** only run while the opmode is running. In init, and once stopped, they get their
  safe power (0 by default; set `safePower` when claiming).
- **Servos** may move during init (`moveInInit`, on by default) so they can grip a preload. Their
  safe value is set with `safe`: hold the last position (`ServoSafe.Hold`, the default), go limp
  (`ServoSafe.Disable`), or move to a position (`ServoSafe.Position`).

So if a subsystem crashes, its motors stop.

### Brake or float

Each motor also has a `brake` port. With nothing connected, the motor uses the zero power
behaviour it was claimed with; connect a source of booleans to switch between braking and
floating while it runs. The Pedro mecanum drivetrain uses this to brake when driven by hand.

## Inputs: snapshots

Every cycle, each hub link publishes a snapshot, a signal source:

```kotlin
val snapshots = ctx.hardware.snapshots(controlHub)
```

Read a snapshot with the devices you claimed:

```kotlin
snapshot.position(encoder)   // ticks, with the encoder's direction applied
snapshot.velocity(encoder)   // ticks per second, as the hub measures it
snapshot.get(limit)          // a digital channel: true when high
snapshot.voltage(potentiometer)
snapshot.current(motor)      // amps, if the motor was claimed with readCurrent
snapshot.isOverCurrent(motor)
snapshot.applied(output)     // what the output was actually sent this cycle
snapshot.battery
snapshot.sampleTime(encoder) // when the hub was read, in System.nanoTime
```

Reading a snapshot never allocates, and snapshots are immutable, so any process can keep one.

Because snapshots are a signal, a slow reader skips straight to the newest one. A subsystem that
needs one value usually takes a transform of the snapshots:

```kotlin
val velocity = ctx.scope.transform("flywheel velocity", snapshots) { it.velocity(flywheelEncoder) }
```

Use `sampleTime` rather than the time you received a snapshot when you work out velocities or
compensate for latency.

### Current

Reading a motor's current takes an extra command to the hub, so it's only done for motors claimed
with `readCurrent = true`, and only every slow period (50 ms). Every motor's **over current** flag
comes free with each bulk read; set `currentAlertAmps` when claiming to choose the threshold.

## Hubs that stop responding

If a hub stops answering, its inputs read zero and `isResponding(hub)` is false. When it answers
again, it may have reset (after a brownout, say), so the hub link sets it up again and rewrites
every output. Each reset increases the snapshot's `epoch`; encoder positions from different epochs
aren't comparable. The hub link's `events` source publishes `NotResponding` and `HubReset` as they
happen.

## Speed

The hub link runs as fast as the hubs answer. To run it at a fixed period instead, set
`hardware.linkPeriodMillis` before claiming anything.

## What about the hardware map?

Your code doesn't get the SDK's hardware map. Everything goes through claims, so nothing can
quietly write a motor, read a sensor in the middle of a cycle, or fight another piece of code for
a device. I2C devices and cameras have drivers of their own ([chapter 7](7-i2c-and-cameras.md)).

Next: [sequential programming](6-sequential-programming.md).
