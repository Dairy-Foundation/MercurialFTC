package dev.frozenmilk.dairy.mercurial.ftc.i2c

import com.qualcomm.hardware.lynx.LynxI2cDeviceSynch
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Register access to one I2C device, for writing drivers: what an [I2cAdapter] talks to its device with.
 * Every call blocks until the hub has answered, so only use it on the adapter's own host.
 */
class I2cDevice internal constructor(
    @get:JvmSynthetic internal val client: LynxI2cDeviceSynch,
) {
    /**
     * Reads [count] bytes, starting at register [register].
     */
    fun read(register: Int, count: Int): ByteArray = client.read(register, count)

    /**
     * Reads [count] bytes starting at [register], as a buffer in [order] (little endian by default).
     */
    @JvmOverloads
    fun readBuffer(register: Int, count: Int, order: ByteOrder = ByteOrder.LITTLE_ENDIAN): ByteBuffer =
        ByteBuffer.wrap(read(register, count)).order(order)

    /**
     * Reads one register, as an unsigned byte.
     */
    fun read8(register: Int): Int = client.read8(register).toInt() and 0xff

    /**
     * Writes [data], starting at register [register].
     */
    fun write(register: Int, data: ByteArray) = client.write(register, data)

    /**
     * Writes one byte to register [register].
     */
    fun write8(register: Int, value: Int) = client.write8(register, value)

    companion object {
        /**
         * A buffer of [size] bytes in [order], for building what to [write].
         */
        @JvmStatic
        @JvmOverloads
        fun buffer(size: Int, order: ByteOrder = ByteOrder.LITTLE_ENDIAN): ByteBuffer =
            ByteBuffer.allocate(size).order(order)
    }
}
