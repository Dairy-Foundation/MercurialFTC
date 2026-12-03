package dev.frozenmilk.dairy.mercurial.ftc.i2c

import com.qualcomm.hardware.lynx.LynxI2cDeviceSynch
import dev.frozenmilk.dairy.mercurial.ftc.hub.Hub
import dev.frozenmilk.dairy.mercurial.ftc.hub.I2cPort
import dev.frozenmilk.dairy.mercurial.processes.BuildWindow
import dev.frozenmilk.dairy.mercurial.processes.Scope
import kotlin.math.PI
import kotlin.math.roundToInt

/**
 * A SparkFun Optical Tracking Odometry Sensor (OTOS).
 *
 * Talks to it directly over I2C (status, position, velocity and acceleration in one read per period),
 * following SparkFun's register map.
 */
class OtosAdapter @JvmOverloads constructor(
    port: I2cPort,
    private val settings: OtosSettings = OtosSettings(),
    periodMillis: Double = 5.0,
    name: String = "otos",
    scope: Scope = BuildWindow.current().scope,
) : OdometryAdapter(name, port, periodMillis, scope) {
    /**
     * The OTOS at its default address on bus [bus] of [hub], at 400 kHz.
     */
    @JvmOverloads
    constructor(
        hub: Hub,
        bus: Int,
        settings: OtosSettings = OtosSettings(),
        periodMillis: Double = 5.0,
        name: String = "otos",
        scope: Scope = BuildWindow.current().scope,
    ) : this(hub.i2c(bus, ADDRESS, LynxI2cDeviceSynch.BusSpeed.FAST_400K), settings, periodMillis, name, scope)

    enum class Status { NOT_DETECTED, CALIBRATING, OK, WARN_TILT_ANGLE, WARN_OPTICAL_TRACKING, ERROR_PAA, ERROR_LSM }

    // host thread
    private var detected = false
    private var calibrating = false

    override fun onOpen() {
        detected = device.read8(REG_PRODUCT_ID) == PRODUCT_ID
        if (!detected) return
        device.write8(REG_SCALAR_LINEAR, scalar(settings.linearScalar))
        device.write8(REG_SCALAR_ANGULAR, scalar(settings.angularScalar))
        device.write(REG_OFFSET, poseBytes(settings.offsetX, settings.offsetY, settings.offsetHeading))
        if (settings.calibrateOnStart) calibrateNow()
        if (settings.resetOnStart) device.write8(REG_RESET, 0x01)
    }

    override fun read(now: Long): OdometryReading? {
        val request = System.nanoTime()
        if (!detected) {
            return reading(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, false, Status.NOT_DETECTED, request, System.nanoTime())
        }
        if (calibrating) calibrating = device.read8(REG_IMU_CALIB) != 0
        // the status register sits just before the pose registers
        val data = device.readBuffer(REG_STATUS, 19)
        val completion = System.nanoTime()
        val bits = data.get(0).toInt()
        val x = data.getShort(1) * INT16_TO_METRE
        val y = data.getShort(3) * INT16_TO_METRE
        val heading = data.getShort(5) * INT16_TO_RADIAN
        val vx = data.getShort(7) * INT16_TO_METRE_PER_SECOND
        val vy = data.getShort(9) * INT16_TO_METRE_PER_SECOND
        val omega = data.getShort(11) * INT16_TO_RADIAN_PER_SECOND
        val status = when {
            bits and 0x80 != 0 -> Status.ERROR_LSM
            bits and 0x40 != 0 -> Status.ERROR_PAA
            calibrating -> Status.CALIBRATING
            bits and 0x02 != 0 -> Status.WARN_OPTICAL_TRACKING
            bits and 0x01 != 0 -> Status.WARN_TILT_ANGLE
            else -> Status.OK
        }
        val healthy = status === Status.OK || status === Status.WARN_TILT_ANGLE
        return reading(x, y, heading, vx, vy, omega, healthy, status, request, completion)
    }

    override fun writePose(x: Double, y: Double, heading: Double) = device.write(REG_POSITION, poseBytes(x, y, heading))

    /**
     * Zeroes the tracked pose.
     */
    fun resetTracking() = sendWork {
        device.write8(REG_RESET, 0x01)
        poseChanged()
    }

    /**
     * Recalibrates the IMU over the next 255 samples (about 0.6 s). Keep the robot still.
     */
    fun calibrateImu() = sendWork { calibrateNow() }

    private fun calibrateNow() {
        device.write8(REG_IMU_CALIB, 255)
        calibrating = true
    }

    private fun scalar(scalar: Double): Int {
        require(scalar in MIN_SCALAR..MAX_SCALAR) { "OTOS scalars are from $MIN_SCALAR to $MAX_SCALAR, not $scalar" }
        return ((scalar - 1.0) * 1000.0).roundToInt() and 0xff
    }

    private fun poseBytes(x: Double, y: Double, heading: Double): ByteArray = I2cDevice.buffer(6)
        .putShort((x / INT16_TO_METRE).roundToInt().toShort())
        .putShort((y / INT16_TO_METRE).roundToInt().toShort())
        .putShort((heading / INT16_TO_RADIAN).roundToInt().toShort())
        .array()

    companion object {
        /**
         * The OTOS's 7-bit I2C address.
         */
        const val ADDRESS = 0x17

        const val MIN_SCALAR = 0.872
        const val MAX_SCALAR = 1.127

        private const val PRODUCT_ID = 0x5F
        private const val REG_PRODUCT_ID = 0x00
        private const val REG_SCALAR_LINEAR = 0x04
        private const val REG_SCALAR_ANGULAR = 0x05
        private const val REG_IMU_CALIB = 0x06
        private const val REG_RESET = 0x07
        private const val REG_OFFSET = 0x10
        private const val REG_STATUS = 0x1F
        private const val REG_POSITION = 0x20

        private const val INT16_TO_METRE = 10.0 / 32768.0
        private const val INT16_TO_METRE_PER_SECOND = 5.0 / 32768.0
        private const val INT16_TO_RADIAN = PI / 32768.0
        private const val INT16_TO_RADIAN_PER_SECOND = 2000.0 * PI / 180.0 / 32768.0
    }
}

/**
 * How an OTOS is set up when it opens.
 */
class OtosSettings @JvmOverloads constructor(
    /**
     * Where the sensor is on the robot, relative to the tracking centre: metres and radians.
     */
    @get:JvmName("offsetX") val offsetX: Double = 0.0,
    @get:JvmName("offsetY") val offsetY: Double = 0.0,
    @get:JvmName("offsetHeading") val offsetHeading: Double = 0.0,
    /**
     * Corrections for scale, from 0.872 to 1.127.
     */
    @get:JvmName("linearScalar") val linearScalar: Double = 1.0,
    @get:JvmName("angularScalar") val angularScalar: Double = 1.0,
    /**
     * Whether to calibrate the IMU on opening. Keep the robot still while it does.
     */
    @get:JvmName("calibrateOnStart") val calibrateOnStart: Boolean = true,
    /**
     * Whether to zero the pose on opening.
     */
    @get:JvmName("resetOnStart") val resetOnStart: Boolean = true,
)
