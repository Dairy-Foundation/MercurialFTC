# Pedro Pathing

Mercurial ships Mercurial versions of Pedro Pathing's drivetrain and localizers, so Pedro's path
building, path tracking and following algorithms work on Mercurial's hardware. It doesn't ship a
follower: you write your own, as a state machine, from Pedro's pieces. The example robot's
`Drivetrain` is a complete one, and a good starting point.

Mercurial is built against Pedro Pathing core 3.0.1. Add it to your dependencies as the
[README](../README.md) describes.

## The pieces

| Pedro's | Mercurial's | Reads from |
|---|---|---|
| `Mecanum` | `MercurialMecanum` | (drives four hub motors) |
| `PinpointLocalizer` | `MercurialPinpointLocalizer` | a `PinpointAdapter` |
| `OTOSLocalizer` | `MercurialOTOSLocalizer` | an `OtosAdapter` |
| `OctoQuadLocalizer` | `MercurialOctoQuadLocalizer` | an `OctoQuadAdapter` |
| `TwoWheelLocalizer` | `MercurialTwoWheelLocalizer` | snapshots, and an `ImuAdapter` |
| `ThreeWheelLocalizer` | `MercurialThreeWheelLocalizer` | snapshots |
| `ThreeWheelIMULocalizer` | `MercurialThreeWheelIMULocalizer` | snapshots, and an `ImuAdapter` |

Each takes a config in Pedro's style, with the same settings as Pedro's own, except that devices
are found through Mercurial: motors by their names in the robot configuration, I2C devices by
their hub and bus.

```kotlin
object Constants {
    val pinpointConfig = MercurialPinpointConfig { c ->
        c.bus.set(1)
        c.xPodDirection.set(DcMotorSimple.Direction.FORWARD)
        c.yPodDirection.set(DcMotorSimple.Direction.FORWARD)
        c.xPodOffset.set(-3.3)
        c.yPodOffset.set(-6.6)
    }
    val mecanumConfig = MercurialMecanumConfig { c ->
        c.frontLeftName.set("fl")
        // ...
    }
    val foresightConfig = ForesightConfig { c -> /* your tuned constants */ }

    fun createLocalizer(hardware: Hardware) = MercurialPinpointLocalizer(hardware, pinpointConfig)
    fun createDrivetrain(hardware: Hardware) = MercurialMecanum(hardware, mecanumConfig)
    fun createAlgorithm() = Foresight(foresightConfig)
}
```

Make them while a program builds, like any other process: they claim their hardware, and their
adapters start with everything else.

### The drivetrain

`MercurialMecanum` is Pedro's `Mecanum`: the same kinematics, power scaling and brake modes. It is a reactive of its own, which owns its four motors' power and brake
sources. `drive` and `stop` are safe to call from any thread, and the latest call wins. Like
Pedro's cached motors, it only publishes a wheel's power when it changes by more than the
config's threshold.

### The localizers

The localizers never talk to hardware. An odometry device is read by its adapter on its hub's
I2C thread, and dead wheels are read from the hub link's snapshots, so `update()` just takes the
newest reading, and is cheap to call as often as you like.

Each localizer has an `updates` source, which publishes whenever there's something new to update
from: the odometry adapter's readings, or the snapshots. A follower listens to it, calls
`update()`, and steps.

`setPose` works as in Pedro. Readings that were in flight when the pose changed are dropped, so
the pose never jumps back.

Use a localizer from one process only: the one running your follower.

## Writing your follower

The example robot's `Drivetrain` is a state machine that owns a localizer, a drivetrain and a
following algorithm. Only its own code touches them.

```kotlin
class Drivetrain(hardware: Hardware) : StateMachine("drivetrain") {
    private val localizer = Constants.createLocalizer(hardware)
    private val drivetrain = Constants.createDrivetrain(hardware)
    private val algorithm = Constants.createAlgorithm()

    val motionStates: SignalSource<MotionState> = signalSource("motionStates", null)

    init {
        listen(localizer.updates) { _ ->
            localizer.update()
            publish(motionStates, localizer.state())
        }
    }
    // ...
}
```

Whenever the localizer has something new, the drivetrain updates it and publishes the robot's
motion state. Its modes then step on each motion state:

- `idle` stops the robot.
- `fieldCentric` drives from the drivers' inputs, rotated by the robot's heading.
- `holding(pose)` holds a pose with the algorithm's `calculateHold`.
- `following(path, result)` follows a path with `calculatePath`, then completes `result` and
  switches to holding the path's end. Its `onExit` completes `result` as cancelled, so anything
  waiting finds out if something else takes over first.

Its public methods switch modes, so teleop bindings and auto fibers can both use them:
`follow(path)` returns a promise of how it went, which an auto awaits
([chapter 6](6-sequential-programming.md)).

Because it's your code, it's easy to change: add a mode that aims at a target, a timeout on
following, a different algorithm for teleop, or anything else your robot needs. Other subsystems
can subscribe to `motionStates` (the example shooter aims with it).

Each motion state is stepped once, as soon as it's published, so the follower runs exactly as fast
as the localizer has new data, and never on stale data.

## Tuning

Pedro's tuning opmodes use Pedro's own hardware classes. The simplest way to tune is to run Pedro's
tuners as normal SDK opmodes, with Pedro's own drivetrain and localizer configured for the same
robot, and copy the tuned constants into your Mercurial configs and your algorithm's config. The
settings have the same names and units on both sides.

Next: [lifetimes and failures](9-lifetimes-and-failures.md).
