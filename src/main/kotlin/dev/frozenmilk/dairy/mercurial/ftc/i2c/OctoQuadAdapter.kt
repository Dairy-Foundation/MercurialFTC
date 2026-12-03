package dev.frozenmilk.dairy.mercurial.ftc.i2c

import com.qualcomm.hardware.lynx.LynxI2cDeviceSynch
import dev.frozenmilk.dairy.mercurial.ftc.hub.Hub
import dev.frozenmilk.dairy.mercurial.ftc.hub.I2cPort
import dev.frozenmilk.dairy.mercurial.messaging.SignalSource
import dev.frozenmilk.dairy.mercurial.processes.BuildWindow
import dev.frozenmilk.dairy.mercurial.processes.Scope
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/**
 * A DigitalChickenLabs OctoQuad (firmware 3): eight encoder channels, and on the FTC edition,
 * an absolute localizer using two dead wheels and its own IMU.
 *
 * Reads the localizer and all eight encoders in one I2C read per period, checking both CRCs,
 * following DigitalChickenLabs' register map. Localizer poses are published as odometry
 * [readings]; encoder data on [encoders].
 */
class OctoQuadAdapter @JvmOverloads constructor(
    port: I2cPort,
    private val settings: OctoQuadSettings = OctoQuadSettings(),
    periodMillis: Double = 5.0,
    name: String = "octoquad",
    scope: Scope = BuildWindow.current().scope,
) : OdometryAdapter(name, port, periodMillis, scope) {
    /**
     * The OctoQuad at its default address on bus [bus] of [hub], at 400 kHz.
     */
    @JvmOverloads
    constructor(
        hub: Hub,
        bus: Int,
        settings: OctoQuadSettings = OctoQuadSettings(),
        periodMillis: Double = 5.0,
        name: String = "octoquad",
        scope: Scope = BuildWindow.current().scope,
    ) : this(hub.i2c(bus, ADDRESS, LynxI2cDeviceSynch.BusSpeed.FAST_400K), settings, periodMillis, name, scope)

    /**
     * The localizer's state, as the OctoQuad reports it, plus [NOT_DETECTED] and [BAD_FIRMWARE].
     */
    enum class Status { INVALID, NOT_INITIALIZED, WARMING_UP_IMU, CALIBRATING_IMU, RUNNING, FAULT_NO_IMU, NOT_DETECTED, BAD_FIRMWARE }

    /**
     * All eight encoder channels, every read whose CRC checked out.
     */
    @get:JvmName("encoders")
    val encoders: SignalSource<OctoQuadEncoders> = signalSource("encoders", null)

    // host thread
    private var usable = false
    private var unusable = Status.NOT_DETECTED

    override fun onOpen() {
        if (device.read8(REG_CHIP_ID) != CHIP_ID) return
        if (device.read8(REG_FIRMWARE_MAJOR) != FIRMWARE_MAJOR) {
            unusable = Status.BAD_FIRMWARE
            return
        }
        usable = true
        setParam(PARAM_I2C_RECOVERY_MODE, byteArrayOf(1))
        setParam(PARAM_ENCODER_DIRECTIONS, byteArrayOf(settings.reversedChannels.toByte()))
        for (channel in 0 until 8) {
            setParam(PARAM_CHANNEL_VEL_INTVL, byteArrayOf(channel.toByte(), settings.velocityIntervalMs.toByte()))
        }
        if (settings.useLocalizer) {
            setParam(PARAM_LOCALIZER_PORT_X, byteArrayOf(settings.localizerPortX.toByte()))
            setParam(PARAM_LOCALIZER_PORT_Y, byteArrayOf(settings.localizerPortY.toByte()))
            setFloat(PARAM_LOCALIZER_X_TICKS_PER_MM, settings.ticksPerMmX)
            setFloat(PARAM_LOCALIZER_Y_TICKS_PER_MM, settings.ticksPerMmY)
            setFloat(PARAM_LOCALIZER_TCP_OFFSET_X_MM, settings.tcpOffsetXMm)
            setFloat(PARAM_LOCALIZER_TCP_OFFSET_Y_MM, settings.tcpOffsetYMm)
            setFloat(PARAM_LOCALIZER_IMU_HEADING_SCALAR, settings.headingScalar)
            setParam(PARAM_LOCALIZER_VEL_INTVL, byteArrayOf(settings.localizerVelocityIntervalMs.toByte()))
            // applies the parameters, and calibrates the IMU: keep the robot still
            device.write(REG_COMMAND, byteArrayOf(CMD_RESET_LOCALIZER))
        }
    }

    override fun read(now: Long): OdometryReading? {
        val request = System.nanoTime()
        if (!usable) return reading(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, false, unusable, request, System.nanoTime())
        val bytes = device.read(REG_LOCALIZER_STATUS, BLOCK_LENGTH)
        val completion = System.nanoTime()
        val data = ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN)

        // encoders: 8 positions, 8 velocities, CRC
        if (crc16(bytes, ENCODERS_START, ENCODERS_LENGTH) == data.getShort(ENCODERS_START + ENCODERS_LENGTH)) {
            val positions = IntArray(8) { data.getInt(ENCODERS_START + it * 4) }
            val velocities = IntArray(8) { data.getShort(ENCODERS_START + 32 + it * 2).toInt() }
            publish(encoders, OctoQuadEncoders(positions, velocities, settings.velocityIntervalMs, request, completion))
        }

        if (!settings.useLocalizer) return null
        // localizer: status, vx, vy, vh, x, y, h, CRC
        if (crc16(bytes, 0, LOCALIZER_LENGTH) != data.getShort(LOCALIZER_LENGTH)) return null
        val code = bytes[0].toInt() and 0xff
        val status = if (code < 6) Status.entries[code] else Status.INVALID
        return reading(
            data.getShort(7) / 1000.0,
            data.getShort(9) / 1000.0,
            data.getShort(11) * HEADING_SCALE,
            data.getShort(1) / 1000.0,
            data.getShort(3) / 1000.0,
            data.getShort(5) * HEADING_VELOCITY_SCALE,
            status === Status.RUNNING,
            status,
            request,
            completion,
        )
    }

    override fun writePose(x: Double, y: Double, heading: Double) {
        if (!usable) return
        device.write(
            REG_LOCALIZER_X,
            I2cDevice.buffer(6)
                .putShort((x * 1000.0).roundToInt().toShort())
                .putShort((y * 1000.0).roundToInt().toShort())
                .putShort((heading / HEADING_SCALE).roundToInt().toShort())
                .array(),
        )
    }

    /**
     * Zeroes every encoder channel.
     */
    fun resetEncoders() = sendWork {
        if (usable) device.write(REG_COMMAND, byteArrayOf(CMD_RESET_ENCODERS, 0xFF.toByte()))
    }

    /**
     * Restarts the localizer, recalibrating its IMU. Keep the robot still until it is running again.
     */
    fun resetLocalizer() = sendWork {
        if (usable) {
            device.write(REG_COMMAND, byteArrayOf(CMD_RESET_LOCALIZER))
            poseChanged()
        }
    }

    private fun setParam(param: Byte, data: ByteArray) =
        device.write(REG_COMMAND, byteArrayOf(CMD_SET_PARAM, param) + data)

    private fun setFloat(param: Byte, value: Double) =
        setParam(param, I2cDevice.buffer(4).putFloat(value.toFloat()).array())

    companion object {
        /**
         * The OctoQuad's 7-bit I2C address.
         */
        const val ADDRESS = 0x30

        private const val CHIP_ID = 0x51
        private const val FIRMWARE_MAJOR = 3

        private const val REG_CHIP_ID = 0x00
        private const val REG_FIRMWARE_MAJOR = 0x01
        private const val REG_COMMAND = 0x04
        private const val REG_LOCALIZER_STATUS = 0x0D
        private const val REG_LOCALIZER_X = 0x14

        // status, vx, vy, vh, x, y, h (13 bytes) and CRC; then 48 bytes of encoder data and CRC
        private const val LOCALIZER_LENGTH = 13
        private const val ENCODERS_START = 15
        private const val ENCODERS_LENGTH = 48
        private const val BLOCK_LENGTH = ENCODERS_START + ENCODERS_LENGTH + 2

        private const val CMD_SET_PARAM: Byte = 1
        private const val CMD_RESET_ENCODERS: Byte = 21
        private const val CMD_RESET_LOCALIZER: Byte = 40

        private const val PARAM_ENCODER_DIRECTIONS: Byte = 0
        private const val PARAM_I2C_RECOVERY_MODE: Byte = 1
        private const val PARAM_CHANNEL_VEL_INTVL: Byte = 3
        private const val PARAM_LOCALIZER_X_TICKS_PER_MM: Byte = 50
        private const val PARAM_LOCALIZER_Y_TICKS_PER_MM: Byte = 51
        private const val PARAM_LOCALIZER_TCP_OFFSET_X_MM: Byte = 52
        private const val PARAM_LOCALIZER_TCP_OFFSET_Y_MM: Byte = 53
        private const val PARAM_LOCALIZER_IMU_HEADING_SCALAR: Byte = 54
        private const val PARAM_LOCALIZER_PORT_X: Byte = 55
        private const val PARAM_LOCALIZER_PORT_Y: Byte = 56
        private const val PARAM_LOCALIZER_VEL_INTVL: Byte = 57

        private const val HEADING_SCALE = 1.0 / 5000.0
        private const val HEADING_VELOCITY_SCALE = 1.0 / 600.0

        // CRC-16/PROFIBUS: polynomial 0x1DCF, initial value and final xor 0xFFFF
        private val crcTable = IntArray(256) { i ->
            var crc = i shl 8
            repeat(8) { crc = if (crc and 0x8000 != 0) (crc shl 1) xor 0x1DCF else crc shl 1 }
            crc and 0xFFFF
        }

        @JvmSynthetic
        internal fun crc16(data: ByteArray, offset: Int, length: Int): Short {
            var crc = 0xFFFF
            for (i in offset until offset + length) {
                crc = ((crc shl 8) xor crcTable[((crc shr 8) xor data[i].toInt()) and 0xFF]) and 0xFFFF
            }
            return (crc xor 0xFFFF).toShort()
        }
    }
}

/**
 * All eight OctoQuad channels from one read.
 */
class OctoQuadEncoders internal constructor(
    private val positions: IntArray,
    private val velocities: IntArray,
    /**
     * The interval velocities are measured over.
     */
    @get:JvmName("velocityIntervalMs") val velocityIntervalMs: Int,
    @get:JvmName("requestNanos") val requestNanos: Long,
    @get:JvmName("completionNanos") val completionNanos: Long,
) {
    /**
     * Channel [channel]'s position, in counts (or its pulse width in microseconds, for a pulse width channel).
     */
    fun position(channel: Int): Int = positions[channel]

    /**
     * Channel [channel]'s velocity, in counts per second.
     */
    fun velocity(channel: Int): Double = velocities[channel] * 1000.0 / velocityIntervalMs

    override fun toString() = "OctoQuadEncoders(${positions.contentToString()})"
}

/**
 * How an OctoQuad is set up when it opens.
 */
class OctoQuadSettings @JvmOverloads constructor(
    /**
     * A bit per channel: set to reverse that channel.
     */
    @get:JvmName("reversedChannels") val reversedChannels: Int = 0,
    /**
     * The interval every channel's velocity is measured over, from 1 to 255 ms.
     */
    @get:JvmName("velocityIntervalMs") val velocityIntervalMs: Int = 50,
    /**
     * Whether to run the absolute localizer (FTC edition only).
     */
    @get:JvmName("useLocalizer") val useLocalizer: Boolean = true,
    @get:JvmName("localizerPortX") val localizerPortX: Int = 0,
    @get:JvmName("localizerPortY") val localizerPortY: Int = 1,
    @get:JvmName("ticksPerMmX") val ticksPerMmX: Double = 19.89436789,
    @get:JvmName("ticksPerMmY") val ticksPerMmY: Double = 19.89436789,
    /**
     * Where the tracking centre is, relative to the pods, in millimetres.
     */
    @get:JvmName("tcpOffsetXMm") val tcpOffsetXMm: Double = 0.0,
    @get:JvmName("tcpOffsetYMm") val tcpOffsetYMm: Double = 0.0,
    @get:JvmName("headingScalar") val headingScalar: Double = 1.0,
    @get:JvmName("localizerVelocityIntervalMs") val localizerVelocityIntervalMs: Int = 25,
) {
    init {
        require(velocityIntervalMs in 1..255) { "velocity intervals are 1 to 255 ms, not $velocityIntervalMs" }
        require(localizerVelocityIntervalMs in 1..255) { "velocity intervals are 1 to 255 ms, not $localizerVelocityIntervalMs" }
        require(localizerPortX in 0..7 && localizerPortY in 0..7) { "localizer ports are 0 to 7" }
    }
}
