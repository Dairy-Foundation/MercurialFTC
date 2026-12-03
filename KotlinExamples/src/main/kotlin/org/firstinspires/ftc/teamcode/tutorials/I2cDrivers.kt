package org.firstinspires.ftc.teamcode.tutorials

import com.qualcomm.hardware.lynx.LynxI2cDeviceSynch
import dev.frozenmilk.dairy.mercurial.ftc.Program
import dev.frozenmilk.dairy.mercurial.ftc.hub.I2cPort
import dev.frozenmilk.dairy.mercurial.ftc.i2c.I2cAdapter
import java.nio.ByteOrder

// a reading: immutable, in SI units, with when it was taken
class Temperature(val celsius: Double, val sampleNanos: Long)

// a driver for a TMP102 temperature sensor, written from its datasheet.
// it runs on its hub's I2C thread with every other I2C device on that hub,
// reading the device every period
class Tmp102(port: I2cPort) : I2cAdapter<Temperature>("tmp102", port, periodMillis = 250.0) {
    // runs once, on the I2C thread, when the device is opened
    override fun onOpen() {
        // configuration register: continuous conversion, the defaults
        device.write(CONFIG, byteArrayOf(0x60, 0xA0.toByte()))
    }

    // runs every period: read the device, and return a reading to publish (or null for none)
    override fun read(now: Long): Temperature {
        val raw = device.readBuffer(TEMPERATURE, 2, ByteOrder.BIG_ENDIAN).short.toInt()
        // 12 bits, left aligned, 0.0625 degrees per bit
        return Temperature((raw shr 4) * 0.0625, now)
    }

    companion object {
        const val ADDRESS = 0x48
        private const val TEMPERATURE = 0x00
        private const val CONFIG = 0x01
    }
}

val i2cDrivers = Program { ctx ->
    // claim the device: bus 2 of the control hub, at the TMP102's address, at 400 kHz
    val port = ctx.hardware.hub("Control Hub").i2c(2, Tmp102.ADDRESS, LynxI2cDeviceSynch.BusSpeed.FAST_400K)
    val sensor = Tmp102(port)

    // its readings are a source, like anything else
    ctx.log.put("temperature", sensor.readings) { it.celsius }
    ctx.log.driverStation.show("temperature")
}
