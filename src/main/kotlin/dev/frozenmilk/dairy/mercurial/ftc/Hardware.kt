package dev.frozenmilk.dairy.mercurial.ftc

import com.qualcomm.hardware.lynx.LynxDcMotorController
import com.qualcomm.hardware.lynx.LynxI2cDeviceSynch
import com.qualcomm.hardware.lynx.LynxModule
import com.qualcomm.hardware.lynx.LynxServoController
import com.qualcomm.robotcore.hardware.DcMotor
import com.qualcomm.robotcore.hardware.DcMotorSimple
import com.qualcomm.robotcore.hardware.DigitalChannel
import com.qualcomm.robotcore.hardware.HardwareDevice
import com.qualcomm.robotcore.hardware.HardwareMap
import com.qualcomm.robotcore.hardware.I2cDeviceSynchDevice
import dev.frozenmilk.dairy.mercurial.ftc.hub.AnalogInput
import dev.frozenmilk.dairy.mercurial.ftc.hub.CachedVoltageSensor
import dev.frozenmilk.dairy.mercurial.ftc.hub.ConnectionInfo
import dev.frozenmilk.dairy.mercurial.ftc.hub.DigitalInput
import dev.frozenmilk.dairy.mercurial.ftc.hub.Encoder
import dev.frozenmilk.dairy.mercurial.ftc.hub.Hub
import dev.frozenmilk.dairy.mercurial.ftc.hub.HubLink
import dev.frozenmilk.dairy.mercurial.ftc.hub.I2cPort
import dev.frozenmilk.dairy.mercurial.ftc.hub.Motor
import dev.frozenmilk.dairy.mercurial.ftc.hub.Servo
import dev.frozenmilk.dairy.mercurial.ftc.hub.ServoSafe
import dev.frozenmilk.dairy.mercurial.messaging.SignalSource
import dev.frozenmilk.dairy.mercurial.processes.Host
import dev.frozenmilk.dairy.mercurial.processes.TimeSource
import java.util.concurrent.ConcurrentHashMap
import com.qualcomm.robotcore.hardware.AnalogInput as SdkAnalogInput
import com.qualcomm.robotcore.hardware.Servo as SdkServo

/**
 * The opmode's hardware.
 *
 * Hubs: [hub] (by its name in the robot configuration) claims motors, servos, encoders,
 * digital and analog channels and I2C devices by port; [motor], [servo], [encoder], [digital],
 * [analog] and [i2c] claim them by their configured names instead. Either way, one [HubLink] per USB device
 * writes the outputs and bulk reads the inputs, publishing a [dev.frozenmilk.dairy.mercurial.ftc.hub.Snapshot]
 * every cycle: connect a source to an output's port to drive it, and read inputs from snapshots.
 *
 * I2C devices are owned by drivers ([dev.frozenmilk.dairy.mercurial.ftc.i2c.I2cAdapter]) on their
 * USB device's I2C host; cameras each get a host of their own. Nothing else touches the hardware.
 */
class Hardware internal constructor(
    // only for looking configured names up, and for cameras
    @get:JvmSynthetic internal val map: HardwareMap,
    private val hosts: Hosts,
    private val state: SignalSource<OpModeState>,
    private val time: TimeSource,
) {
    init {
        // until a hub link takes a hub over
        for (module in map.getAll(LynxModule::class.java)) {
            module.bulkCachingMode = LynxModule.BulkCachingMode.AUTO
        }
    }

    /**
     * The period of hub links made from now on: 0 (the default) to run free, as fast as the hubs answer.
     */
    @get:JvmName("linkPeriodMillis")
    @set:JvmName("linkPeriodMillis")
    @Volatile
    var linkPeriodMillis = 0.0

    /**
     * The host for the camera called [name].
     */
    @JvmSynthetic
    internal fun cameraHost(name: String): Host = hosts.camera(name)

    //
    // hubs
    //

    private val links = ConcurrentHashMap<String, HubLink>()
    private val hubs = ConcurrentHashMap<String, Hub>()

    /**
     * The hub called [name] in the robot configuration ("Control Hub", "Expansion Hub 2").
     * The first hub on each USB device makes that USB device's [HubLink], in the build in progress.
     */
    fun hub(name: String): Hub = hubs[name] ?: synchronized(this) {
        hubs[name] ?: makeHub(name, map.get(LynxModule::class.java, name)).also { hubs[name] = it }
    }

    private fun makeHub(name: String, module: LynxModule): Hub {
        val serial = requireNotNull(ConnectionInfo.serial(module.connectionInfo)) {
            "hub '$name' isn't on a USB device (${module.connectionInfo})"
        }
        val motors = map.getAll(LynxDcMotorController::class.java).firstOrNull { it.connectionInfo == module.connectionInfo }
            ?: throw IllegalStateException("no motor controller for hub '$name'")
        val servos = map.getAll(LynxServoController::class.java).firstOrNull { it.connectionInfo == module.connectionInfo }
            ?: throw IllegalStateException("no servo controller for hub '$name'")
        val link = links.getOrPut(serial) {
            HubLink(serial, hosts.usb(serial), hosts.i2c(serial), state, time, linkPeriodMillis)
        }
        return Hub(name, module, motors, servos, link).also { link.addHub(it) }
    }

    /**
     * The hub whose module [info] belongs to.
     */
    private fun hubOf(device: String, info: String?): Hub {
        val moduleInfo = ConnectionInfo.module(info)
            ?: throw IllegalArgumentException("'$device' isn't on a Control Hub or Expansion Hub ($info)")
        for (module in map.getAll(LynxModule::class.java)) {
            if (module.connectionInfo != moduleInfo) continue
            val name = map.getNamesOf(module).firstOrNull()
                ?: throw IllegalStateException("the hub '$device' is on has no name in the configuration")
            return hub(name)
        }
        throw IllegalArgumentException("no hub found for '$device' ($info)")
    }

    /**
     * Swaps the hardware map's voltage sensors for ones that answer with the battery voltage the
     * hub links last read, so the SDK putting the battery on the driver station never waits on a
     * hub. Returns what puts the originals back, for when the opmode stops.
     */
    @JvmSynthetic
    internal fun cacheVoltageSensors(): Runnable {
        val mapping = map.voltageSensor
        val sensors = mapping.entrySet().map { it.key to it.value }
        return CachedVoltageSensor.install(sensors, mapping::putLocal) { info ->
            ConnectionInfo.serial(info)?.let { links[it] }
        }
    }

    /**
     * The hub link for [hub]'s USB device.
     */
    fun link(hub: Hub): HubLink = hub.link

    /**
     * Snapshots of [hub]'s USB device, one per cycle.
     */
    fun snapshots(hub: Hub) = hub.link.snapshots

    //
    // hub devices, by their configured names
    //

    /**
     * Claims the motor port configured as [name]. Its configuration's direction and
     * zero power behaviour aren't used: pass them here.
     */
    @JvmOverloads
    fun motor(
        name: String,
        direction: DcMotorSimple.Direction = DcMotorSimple.Direction.FORWARD,
        zeroPowerBehavior: DcMotor.ZeroPowerBehavior = DcMotor.ZeroPowerBehavior.BRAKE,
        safePower: Double = 0.0,
        readCurrent: Boolean = false,
        currentAlertAmps: Double = Double.NaN,
    ): Motor {
        val motor = map.get(DcMotor::class.java, name)
        return hubOf(name, motor.controller.connectionInfo)
            .motor(motor.portNumber, direction, zeroPowerBehavior, safePower, readCurrent, currentAlertAmps)
    }

    /**
     * Claims the encoder on the motor port configured as [name].
     */
    @JvmOverloads
    fun encoder(name: String, direction: DcMotorSimple.Direction = DcMotorSimple.Direction.FORWARD): Encoder {
        val motor = map.get(DcMotor::class.java, name)
        return hubOf(name, motor.controller.connectionInfo).encoder(motor.portNumber, direction)
    }

    /**
     * Claims the servo port configured as [name].
     */
    @JvmOverloads
    fun servo(
        name: String,
        direction: SdkServo.Direction = SdkServo.Direction.FORWARD,
        safe: ServoSafe = ServoSafe.Hold,
        moveInInit: Boolean = true,
    ): Servo {
        val servo = map.get(SdkServo::class.java, name)
        return hubOf(name, servo.controller.connectionInfo).servo(servo.portNumber, direction, safe, moveInInit)
    }

    /**
     * Claims the digital channel configured as [name], as an input.
     */
    fun digital(name: String): DigitalInput {
        val info = map.get(DigitalChannel::class.java, name).connectionInfo
        val channel = requireNotNull(ConnectionInfo.port(info)) { "can't tell which channel '$name' is on ($info)" }
        return hubOf(name, info).digital(channel)
    }

    /**
     * Claims the I2C device configured as [name], taking it over from the SDK: its adapter talks to it
     * through the client the SDK made for it, so nothing else does while the opmode runs, and the SDK
     * has it back afterwards (for opmodes that use the SDK's driver, such as Pedro's tuners).
     *
     * Every device on a bus must ask for the same [speed].
     */
    @JvmOverloads
    fun i2c(name: String, speed: LynxI2cDeviceSynch.BusSpeed = LynxI2cDeviceSynch.BusSpeed.STANDARD_100K): I2cPort {
        val device = map.get(HardwareDevice::class.java, name)
        val client = when (device) {
            is LynxI2cDeviceSynch -> device
            is I2cDeviceSynchDevice<*> -> device.deviceClient as? LynxI2cDeviceSynch
            else -> null
        } ?: throw IllegalArgumentException("'$name' isn't an I2C device on a Control Hub or Expansion Hub")
        val info = client.connectionInfo
        val bus = requireNotNull(ConnectionInfo.bus(info)) { "can't tell which I2C bus '$name' is on ($info)" }
        return hubOf(name, info).i2c(client, bus, speed)
    }

    /**
     * Claims the analog input configured as [name].
     */
    fun analog(name: String): AnalogInput {
        val info = map.get(SdkAnalogInput::class.java, name).connectionInfo
        val channel = requireNotNull(ConnectionInfo.port(info)) { "can't tell which channel '$name' is on ($info)" }
        return hubOf(name, info).analog(channel)
    }
}
