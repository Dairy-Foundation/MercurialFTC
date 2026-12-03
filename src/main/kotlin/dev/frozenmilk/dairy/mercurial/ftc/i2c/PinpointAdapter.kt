package dev.frozenmilk.dairy.mercurial.ftc.i2c

import com.qualcomm.hardware.lynx.LynxI2cDeviceSynch
import dev.frozenmilk.dairy.mercurial.ftc.hub.Hub
import dev.frozenmilk.dairy.mercurial.ftc.hub.I2cPort
import dev.frozenmilk.dairy.mercurial.processes.BuildWindow
import dev.frozenmilk.dairy.mercurial.processes.Scope

/**
 * A goBILDA Pinpoint odometry computer.
 *
 * Talks to it directly over I2C (one bulk read per period), following goBILDA's register map.
 */
class PinpointAdapter @JvmOverloads constructor(
    port: I2cPort,
    private val settings: PinpointSettings = PinpointSettings(),
    periodMillis: Double = 5.0,
    name: String = "pinpoint",
    scope: Scope = BuildWindow.current().scope,
) : OdometryAdapter(name, port, periodMillis, scope) {
    /**
     * The Pinpoint at its default address on bus [bus] of [hub], at 400 kHz.
     */
    @JvmOverloads
    constructor(
        hub: Hub,
        bus: Int,
        settings: PinpointSettings = PinpointSettings(),
        periodMillis: Double = 5.0,
        name: String = "pinpoint",
        scope: Scope = BuildWindow.current().scope,
    ) : this(hub.i2c(bus, ADDRESS, LynxI2cDeviceSynch.BusSpeed.FAST_400K), settings, periodMillis, name, scope)

    enum class Status { NOT_READY, READY, CALIBRATING, FAULT_X_POD_NOT_DETECTED, FAULT_Y_POD_NOT_DETECTED, FAULT_NO_PODS_DETECTED, FAULT_IMU_RUNAWAY }

    override fun onOpen() {
        writeFloat(X_POD_OFFSET, settings.xOffsetMm.toFloat())
        writeFloat(Y_POD_OFFSET, settings.yOffsetMm.toFloat())
        writeFloat(MM_PER_TICK, settings.ticksPerMm.toFloat())
        control(if (settings.xReversed) 1 shl 4 else 1 shl 5)
        control(if (settings.yReversed) 1 shl 2 else 1 shl 3)
        if (settings.yawScalar != 1.0) writeFloat(YAW_SCALAR, settings.yawScalar.toFloat())
        if (settings.resetOnStart) control(1 shl 1)
    }

    override fun read(now: Long): OdometryReading? {
        val request = System.nanoTime()
        val data = device.readBuffer(BULK_READ, 40)
        val completion = System.nanoTime()
        val rawStatus = data.getInt(0)
        val x = data.getFloat(16) / 1000.0
        val y = data.getFloat(20) / 1000.0
        val heading = data.getFloat(24).toDouble()
        val vx = data.getFloat(28) / 1000.0
        val vy = data.getFloat(32) / 1000.0
        val omega = data.getFloat(36).toDouble()
        // a corrupted read: skip it, the next one is a period away
        if (x.isNaN() || y.isNaN() || heading.isNaN() || vx.isNaN() || vy.isNaN() || omega.isNaN()) return null
        val status = status(rawStatus)
        return reading(x, y, heading, vx, vy, omega, status === Status.READY, status, request, completion)
    }

    override fun writePose(x: Double, y: Double, heading: Double) {
        writeFloat(X_POSITION, (x * 1000.0).toFloat())
        writeFloat(Y_POSITION, (y * 1000.0).toFloat())
        writeFloat(H_ORIENTATION, heading.toFloat())
    }

    /**
     * Zeroes the pose and recalibrates the IMU. Keep the robot still for a quarter of a second.
     */
    fun resetPoseAndImu() = sendWork {
        control(1 shl 1)
        poseChanged()
    }

    /**
     * Recalibrates the IMU, keeping the pose. Keep the robot still for a quarter of a second.
     */
    fun recalibrateImu() = sendWork {
        control(1 shl 0)
        poseChanged()
    }

    private fun control(bits: Int) = device.write(DEVICE_CONTROL, I2cDevice.buffer(4).putInt(bits).array())

    private fun writeFloat(register: Int, value: Float) = device.write(register, I2cDevice.buffer(4).putFloat(value).array())

    private fun status(s: Int): Status {
        if (s and (1 shl 1) != 0) return Status.CALIBRATING
        val xMissing = s and (1 shl 2) != 0
        val yMissing = s and (1 shl 3) != 0
        if (xMissing && yMissing) return Status.FAULT_NO_PODS_DETECTED
        if (xMissing) return Status.FAULT_X_POD_NOT_DETECTED
        if (yMissing) return Status.FAULT_Y_POD_NOT_DETECTED
        if (s and (1 shl 4) != 0) return Status.FAULT_IMU_RUNAWAY
        return if (s and 1 != 0) Status.READY else Status.NOT_READY
    }

    companion object {
        /**
         * The Pinpoint's 7-bit I2C address.
         */
        const val ADDRESS = 0x31

        private const val DEVICE_CONTROL = 4
        private const val X_POSITION = 8
        private const val Y_POSITION = 9
        private const val H_ORIENTATION = 10
        private const val MM_PER_TICK = 14
        private const val X_POD_OFFSET = 15
        private const val Y_POD_OFFSET = 16
        private const val YAW_SCALAR = 17
        private const val BULK_READ = 18

        /**
         * Ticks per millimetre of goBILDA's pods.
         */
        const val SWINGARM_POD = 13.26291192
        const val FOUR_BAR_POD = 19.89436789
    }
}

/**
 * How a Pinpoint is set up when it opens.
 */
class PinpointSettings @JvmOverloads constructor(
    /**
     * How far sideways from the tracking centre the X (forward) pod is, in millimetres; left is positive.
     */
    @get:JvmName("xOffsetMm") val xOffsetMm: Double = 0.0,
    /**
     * How far forwards from the tracking centre the Y (strafe) pod is, in millimetres; forward is positive.
     */
    @get:JvmName("yOffsetMm") val yOffsetMm: Double = 0.0,
    /**
     * Encoder ticks per millimetre of travel; see [PinpointAdapter.SWINGARM_POD] and [PinpointAdapter.FOUR_BAR_POD].
     */
    @get:JvmName("ticksPerMm") val ticksPerMm: Double = PinpointAdapter.FOUR_BAR_POD,
    /**
     * Whether the X pod counts down as the robot moves forward.
     */
    @get:JvmName("xReversed") val xReversed: Boolean = false,
    /**
     * Whether the Y pod counts down as the robot moves left.
     */
    @get:JvmName("yReversed") val yReversed: Boolean = false,
    @get:JvmName("yawScalar") val yawScalar: Double = 1.0,
    /**
     * Whether to zero the pose and recalibrate the IMU on opening.
     */
    @get:JvmName("resetOnStart") val resetOnStart: Boolean = true,
)
