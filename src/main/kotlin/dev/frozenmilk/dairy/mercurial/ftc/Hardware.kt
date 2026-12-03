package dev.frozenmilk.dairy.mercurial.ftc

import com.qualcomm.hardware.lynx.LynxModule
import com.qualcomm.robotcore.hardware.AnalogInput
import com.qualcomm.robotcore.hardware.DcMotorEx
import com.qualcomm.robotcore.hardware.DigitalChannel
import com.qualcomm.robotcore.hardware.HardwareDevice
import com.qualcomm.robotcore.hardware.HardwareMap
import com.qualcomm.robotcore.hardware.Servo
import dev.frozenmilk.dairy.mercurial.ftc.devices.Analog
import dev.frozenmilk.dairy.mercurial.ftc.devices.Digital
import dev.frozenmilk.dairy.mercurial.ftc.devices.Motor
import dev.frozenmilk.dairy.mercurial.ftc.devices.ServoOutput
import dev.frozenmilk.dairy.mercurial.processes.Host
import java.util.function.Consumer

/**
 * A device, and the host its adapter should run on. See [Hardware.device] and [Hardware.i2cDevice].
 */
class Placed<D : HardwareDevice> internal constructor(
    @get:JvmName("device")
    val device: D,
    @get:JvmName("host")
    val host: Host,
)

/**
 * The opmode's hardware: SDK devices, and the hosts their adapters run on.
 *
 * Hardware is only touched by adapters, each on the host for the USB device its hardware is on
 * (see [Hosts]), so every device is only ever used from one thread.
 * The ready-made adapters ([motor], [servo], [digital], [analog]) cover the common devices;
 * extend [dev.frozenmilk.dairy.mercurial.ftc.devices.DeviceAdapter] for anything else.
 *
 * Until the hub link replaces it, hubs read with the SDK's automatic bulk caching.
 */
class Hardware internal constructor(
    /**
     * The SDK's hardware map. Only touch the devices you get from it from an adapter's code.
     */
    @get:JvmName("map")
    val map: HardwareMap,
    private val hosts: Hosts,
) {
    init {
        for (module in map.getAll(LynxModule::class.java)) {
            module.bulkCachingMode = LynxModule.BulkCachingMode.AUTO
        }
    }

    //
    // hosts
    //

    /**
     * The serial number of the USB device [device] is on, or null if it isn't on one.
     * Every Lynx-backed device's connection info starts with `USB <serial>`.
     */
    fun usbSerial(device: HardwareDevice): String? {
        val info = device.connectionInfo ?: return null
        if (!info.startsWith("USB ")) return null
        return info.removePrefix("USB ").substringBefore(';').trim().ifEmpty { null }
    }

    /**
     * The host for [device]'s USB device: for motors, servos, and digital and analog channels.
     */
    fun host(device: HardwareDevice): Host = usbSerial(device)?.let(hosts::usb) ?: hosts.other

    /**
     * The I2C host for [device]'s USB device: for I2C sensors and odometry computers.
     */
    fun i2cHost(device: HardwareDevice): Host = usbSerial(device)?.let(hosts::i2c) ?: hosts.other

    /**
     * The host for the device called [name]. For adapters around libraries that look their
     * devices up themselves (a Pedro drivetrain, say): pass the name of any of its motors.
     */
    fun host(name: String): Host = host(map.get(HardwareDevice::class.java, name))

    /**
     * The I2C host for the device called [name]. For adapters around libraries that look their
     * devices up themselves (a Pedro localizer, say).
     */
    fun i2cHost(name: String): Host = i2cHost(map.get(HardwareDevice::class.java, name))

    /**
     * The host for the camera called [name].
     */
    fun cameraHost(name: String): Host = hosts.camera(name)

    //
    // devices
    //

    /**
     * The device called [name], placed on its USB device's host.
     */
    fun <D : HardwareDevice> device(type: Class<D>, name: String): Placed<D> {
        val device = map.get(type, name)
        return Placed(device, host(device))
    }

    /**
     * The I2C device called [name], placed on its USB device's I2C host.
     */
    fun <D : HardwareDevice> i2cDevice(type: Class<D>, name: String): Placed<D> {
        val device = map.get(type, name)
        return Placed(device, i2cHost(device))
    }

    /**
     * A motor adapter for the motor called [name]. [configure] runs on its host before it starts.
     */
    @JvmOverloads
    fun motor(name: String, configure: Consumer<DcMotorEx>? = null): Motor =
        Motor(name, device(DcMotorEx::class.java, name), configure)

    /**
     * A servo adapter for the servo called [name]. [configure] runs on its host before it starts.
     */
    @JvmOverloads
    fun servo(name: String, configure: Consumer<Servo>? = null): ServoOutput =
        ServoOutput(name, device(Servo::class.java, name), configure)

    /**
     * A digital input for the channel called [name].
     */
    fun digital(name: String): Digital = Digital(name, device(DigitalChannel::class.java, name))

    /**
     * An analog input for the channel called [name].
     */
    fun analog(name: String): Analog = Analog(name, device(AnalogInput::class.java, name))
}
