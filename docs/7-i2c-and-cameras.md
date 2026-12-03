# I2C devices and cameras

Motors, servos and the hub's own inputs go through the hub link. Everything else (odometry
computers, IMUs, sensors and cameras) gets an **adapter**: a process that owns one device, talks to
it on a thread made for that kind of device, and publishes what it reads as a source.

To the rest of your code, an adapter looks just like a reactive: it has sources to subscribe to,
and methods that are safe to call from anywhere.

The tutorial for this chapter is `I2cDrivers`, in
[Kotlin](../KotlinExamples/src/main/kotlin/org/firstinspires/ftc/teamcode/tutorials/I2cDrivers.kt)
and [Java](../JavaExamples/src/main/java/org/firstinspires/ftc/teamcode/tutorials/I2cDrivers.java).

## I2C

Each USB device has one **I2C thread**, shared by every I2C adapter on its hubs. Each adapter reads
its device on its own schedule (every 5 ms by default), so I2C devices never fight over the SDK's
locks, and never hold up the hub link's bulk reads.

Like any other port, an I2C device is claimed once, on a bus and address:

```kotlin
val port = controlHub.i2c(2, 0x48, LynxI2cDeviceSynch.BusSpeed.FAST_400K)
```

The built-in drivers can claim their own port, at the device's usual address and speed: give
them the hub and the bus.

Every reading an I2C driver publishes is immutable, in SI units (metres, radians, seconds), and
says when it was taken. Each driver also keeps its newest reading at `latest()`, for code that only
wants to look now and then.

### Odometry: Pinpoint, OTOS and OctoQuad

```kotlin
val pinpoint = PinpointAdapter(controlHub, 1, PinpointSettings(/* pod offsets, directions */))
ctx.telemetry.show("pose", pinpoint.readings) { "%.2f m, %.2f m, %.2f rad".format(it.x, it.y, it.heading) }
```

`PinpointAdapter`, `OtosAdapter` and `OctoQuadAdapter` are all **odometry adapters**, so code that
only needs a pose can take any of them. Each reading has:

- the field relative pose (`x`, `y`, `heading`) and velocity (`vx`, `vy`, `omega`);
- `healthy`, and the device's own `status`: faults show up here, never as exceptions;
- `poseEpoch`, which counts up every time the pose is changed;
- `requestNanos`, `completionNanos` and `sampleNanos`, when the read was made.

`setPose(x, y, heading)` moves the tracked pose between reads. A reading that was in flight while
the pose changed has the old epoch, so drop readings whose epoch is behind the newest one you've
seen. The adapter's `events` source tells you when its status or pose changes.

Each device also has commands of its own: `resetTracking()` and `calibrateImu()` on the OTOS,
`resetEncoders()` and `resetLocalizer()` on the OctoQuad. The OctoQuad also publishes all eight of
its encoder channels on `encoders`.

### The hub's IMU

```kotlin
val imu = ImuAdapter(controlHub, RevHubOrientationOnRobot(logoDirection, usbDirection))
```

`ImuAdapter` uses the SDK's own IMU drivers (for the BHI260AP, or the BNO055 on older hubs), on a
connection the adapter owns. Its readings have yaw, pitch and roll, their rates, and `yawEpoch`.
`resetYaw()` resets the yaw.

### Writing your own driver

To support another I2C device, extend `I2cAdapter`, giving it the type of reading it publishes:

```kotlin
class Temperature(val celsius: Double, val sampleNanos: Long)

class Tmp102(port: I2cPort) : I2cAdapter<Temperature>("tmp102", port, periodMillis = 250.0) {
    override fun onOpen() {
        device.write(CONFIG, byteArrayOf(0x60, 0xA0.toByte()))
    }

    override fun read(now: Long): Temperature {
        val raw = device.readBuffer(TEMPERATURE, 2, ByteOrder.BIG_ENDIAN).short.toInt()
        return Temperature((raw shr 4) * 0.0625, now)
    }

    companion object {
        const val ADDRESS = 0x48
        private const val TEMPERATURE = 0x00
        private const val CONFIG = 0x01
    }
}
```

- `onOpen()` runs once, on the I2C thread, when the device is open: set it up here.
- `read(now)` runs every period. Return the reading to publish, or `null` to publish nothing this
  time.
- `onClose()` runs when the adapter stops, before the device is closed.
- `device` gives you register access: `read`, `readBuffer`, `read8`, `write` and `write8`. Every
  call waits for the hub to answer, so only use it from those three methods.

A command that changes the device (a reset, a new setting) is a public method that uses `sendWork`
or `ask`, just like a reactive. It runs on the I2C thread, between reads:

```kotlin
fun setRate(hz: Int) = sendWork { device.write8(CONFIG, rateBits(hz)) }
```

Keep `read` short. It shares its thread with every other I2C device on the same USB device, so a
slow read delays all of them. Read everything you need in as few transactions as you can (the
built-in drivers each make one read per period).

If a driver throws, it stops, and so does every other I2C adapter on its thread
([chapter 9](9-lifetimes-and-failures.md)). Report device faults in your readings instead.

## Cameras

Each camera gets a thread of its own, so processing frames never delays the hubs or another
camera.

### Webcams and VisionPortal

`VisionCamera` runs a VisionPortal with your processors. Subclass it, read your processors'
results in `onFrame`, and publish them:

```kotlin
class SampleCamera(hardware: Hardware) :
    VisionCamera("samples", hardware, "Webcam 1", listOf(SampleProcessor())) {
    val samples: SignalSource<List<Sample>> = signalSource("samples", null)

    override fun onFrame(captureNanos: Long) {
        publish(samples, (processors[0] as SampleProcessor).latest())
    }
}
```

The portal processes frames on its own thread as usual. Once your processors have run on a frame,
`onFrame` is called on the camera's thread with the frame's capture time. Use the capture time
when you combine a result with odometry: by the time a result arrives, the robot has moved.

Pass a `configure` function to set the resolution, stream format and live view before the portal
is built. Camera controls wait for the camera, so they run on the camera's thread too:
`setExposure(millis, gain)`, `autoExposure()`, `setProcessorEnabled(processor, enabled)`,
`stopStreaming()` and `resumeStreaming()` all return promises. `withPortal { ... }` runs anything
else you need on the portal. The camera's `state` source follows the portal's camera state.

### Limelight

```kotlin
val limelight = LimelightCamera(ctx.hardware, "limelight", initialPipeline = 0)
```

`LimelightCamera` runs whichever of the Limelight's pipelines you set up in its own interface
(AprilTags, colour, neural networks or Python). Each new result is published on `results`, with
when it arrived and an estimate of when its frame was captured. `switchPipeline(index)` changes
pipeline at any time; `pipeline` and `deviceStatus` follow the Limelight's state.

Next: [Pedro Pathing](8-pedro.md).
