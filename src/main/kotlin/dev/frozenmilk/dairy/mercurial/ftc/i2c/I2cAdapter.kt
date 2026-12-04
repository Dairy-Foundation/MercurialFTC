package dev.frozenmilk.dairy.mercurial.ftc.i2c

import com.qualcomm.hardware.lynx.LynxI2cDeviceSynch
import com.qualcomm.hardware.lynx.commands.core.LynxFirmwareVersionManager
import com.qualcomm.robotcore.hardware.I2cAddr
import dev.frozenmilk.dairy.mercurial.ftc.hub.I2cPort
import dev.frozenmilk.dairy.mercurial.messaging.SignalSource
import dev.frozenmilk.dairy.mercurial.processes.Adapter
import dev.frozenmilk.dairy.mercurial.processes.BuildWindow
import dev.frozenmilk.dairy.mercurial.processes.Scope
import org.firstinspires.ftc.robotcore.internal.system.AppUtil

/**
 * A driver for one I2C device: owns the device at [port], and reads it on its own schedule,
 * every [periodMillis], on its USB device's I2C host.
 *
 * Every adapter on an I2C host shares its thread, so I2C devices never compete for the SDK's lock,
 * and their order and spacing are under your control.
 *
 * To write a driver, extend it and:
 * - set the device up in [onOpen], with [device];
 * - read it in [read], returning an immutable reading (ideally in SI units, with when it was taken);
 * - take commands that change the device as work ([sendWork] or [ask]), so they run between reads.
 *
 * Each reading is published on [readings], and the newest is always at [latest].
 */
abstract class I2cAdapter<R : Any> @JvmOverloads constructor(
    name: String,
    /**
     * The device this adapter owns.
     */
    @get:JvmName("port")
    val port: I2cPort,
    /**
     * How often to read the device.
     */
    @get:JvmName("periodMillis")
    val periodMillis: Double = 5.0,
    scope: Scope = BuildWindow.current().scope,
) : Adapter(name, port.hub.link.i2cHost, scope) {
    /**
     * Every reading.
     */
    @get:JvmName("readings")
    val readings: SignalSource<R> = signalSource("readings", null)

    private val periodNanos = (periodMillis * 1_000_000.0).toLong().coerceAtLeast(0L)

    @Volatile
    private var latest: R? = null

    @get:JvmSynthetic
    internal var client: LynxI2cDeviceSynch? = null
        private set

    private var deviceOrNull: I2cDevice? = null

    /**
     * Host thread only: the device, once open.
     */
    @get:JvmName("device")
    protected val device: I2cDevice
        get() = checkNotNull(deviceOrNull) { "$name's device isn't open yet" }

    /**
     * The latest reading, or null before the first. Safe from any thread.
     */
    fun latest(): R? = latest

    /**
     * Host thread: the device is open; set it up.
     */
    protected open fun onOpen() {}

    /**
     * Host thread: reads the device. Returns the reading to publish, or null for none this time.
     */
    protected abstract fun read(now: Long): R?

    /**
     * Host thread: the adapter is exiting; the device closes after this.
     */
    protected open fun onClose() {}

    final override fun setup() {
        // a device taken over from the robot configuration is talked to through the SDK's client
        val opened = port.taken
            ?: LynxFirmwareVersionManager.createLynxI2cDeviceSynch(AppUtil.getDefContext(), port.hub.module, port.bus)
                .also { it.setI2cAddress(I2cAddr.create7bit(port.address)) }
        client = opened
        opened.setBusSpeed(port.speed)
        deviceOrNull = I2cDevice(opened)
        onOpen()
    }

    final override fun step(now: Long): Long {
        val reading = read(now)
        if (reading !== null) {
            latest = reading
            publish(readings, reading)
        }
        return now + periodNanos
    }

    final override fun teardown() {
        try {
            onClose()
        } finally {
            // the SDK keeps a client it made
            if (port.taken === null) client?.close()
            client = null
            deviceOrNull = null
        }
    }
}
