package dev.frozenmilk.dairy.mercurial.ftc

import dev.frozenmilk.dairy.mercurial.processes.Host
import dev.frozenmilk.dairy.mercurial.processes.Runtime
import java.util.concurrent.ConcurrentHashMap

/**
 * The threads hardware adapters run on, kept for the life of the app and reused by every opmode.
 *
 * - One host per USB device. A Control Hub and any Expansion Hub on its RS485 bus are one USB device,
 *   so their motors, servos and digital and analog channels share a host;
 *   an Expansion Hub plugged into USB gets a host of its own.
 * - One more host per USB device for its I2C devices, so slow I2C reads never delay
 *   the hub's motors and sensors.
 * - One host per camera.
 * - One host for anything that isn't on a USB device.
 * - One host for logging, so writing to the driver station, the dashboard and other backends
 *   never delays anything else.
 *
 * Every adapter on a host runs on that host's thread, so each device is only ever touched from one thread.
 */
class Hosts internal constructor(private val runtime: Runtime) {
    private val reporter = Runtime.Reporter { message, error -> runtime.report(message, error) }
    private val usb = ConcurrentHashMap<String, Host>()
    private val i2c = ConcurrentHashMap<String, Host>()
    private val cameras = ConcurrentHashMap<String, Host>()

    private val otherLazy = lazy { Host("hardware-other", Thread.NORM_PRIORITY + 1, runtime.time, reporter) }

    private val logLazy = lazy { Host("log", Thread.NORM_PRIORITY, runtime.time, reporter) }

    /**
     * For logging: writing to the driver station, FTC Dashboard and other backends.
     */
    val log: Host by logLazy

    /**
     * For devices that aren't on a USB device.
     */
    val other: Host by otherLazy

    /**
     * The host for the USB device with [serial].
     */
    fun usb(serial: String): Host = usb.computeIfAbsent(serial) {
        Host("usb-$it", Thread.MAX_PRIORITY - 1, runtime.time, reporter)
    }

    /**
     * The host for the I2C devices of the USB device with [serial].
     */
    fun i2c(serial: String): Host = i2c.computeIfAbsent(serial) {
        Host("i2c-$it", Thread.NORM_PRIORITY + 1, runtime.time, reporter)
    }

    /**
     * The host for the camera called [name].
     */
    fun camera(name: String): Host = cameras.computeIfAbsent(name) {
        Host("camera-$it", Thread.NORM_PRIORITY, runtime.time, reporter)
    }

    @JvmSynthetic
    internal fun shutdown() {
        usb.values.forEach(Host::shutdown)
        i2c.values.forEach(Host::shutdown)
        cameras.values.forEach(Host::shutdown)
        if (otherLazy.isInitialized()) other.shutdown()
        if (logLazy.isInitialized()) log.shutdown()
    }
}
