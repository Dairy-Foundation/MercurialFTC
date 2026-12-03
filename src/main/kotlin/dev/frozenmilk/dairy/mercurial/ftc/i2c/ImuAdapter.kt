package dev.frozenmilk.dairy.mercurial.ftc.i2c

import com.qualcomm.hardware.bosch.BHI260IMU
import com.qualcomm.hardware.lynx.LynxEmbeddedBNO055IMUNew
import com.qualcomm.robotcore.hardware.IMU
import com.qualcomm.robotcore.hardware.ImuOrientationOnRobot
import dev.frozenmilk.dairy.mercurial.ftc.hub.Hub
import dev.frozenmilk.dairy.mercurial.ftc.hub.I2cPort
import dev.frozenmilk.dairy.mercurial.messaging.EventSource
import dev.frozenmilk.dairy.mercurial.processes.BuildWindow
import dev.frozenmilk.dairy.mercurial.processes.Scope
import org.firstinspires.ftc.robotcore.external.navigation.AngleUnit

/**
 * A hub's built-in IMU (a BHI260AP, or a BNO055 on older hubs), read every [periodMillis].
 *
 * Uses the SDK's IMU drivers, on an I2C connection this adapter owns.
 */
class ImuAdapter @JvmOverloads constructor(
    port: I2cPort,
    /**
     * How the hub is mounted on the robot (a `RevHubOrientationOnRobot`, usually).
     */
    private val orientation: ImuOrientationOnRobot,
    periodMillis: Double = 10.0,
    name: String = "imu",
    scope: Scope = BuildWindow.current().scope,
) : I2cAdapter<ImuReading>(name, port, periodMillis, scope) {
    /**
     * The built-in IMU of [hub] (bus 0).
     */
    @JvmOverloads
    constructor(
        hub: Hub,
        orientation: ImuOrientationOnRobot,
        periodMillis: Double = 10.0,
        name: String = "imu",
        scope: Scope = BuildWindow.current().scope,
    ) : this(hub.i2c(0, ADDRESS), orientation, periodMillis, name, scope)

    /**
     * Yaw resets.
     */
    @get:JvmName("events")
    val events: EventSource<Int> = eventSource("yawResets")

    // host thread
    private var imu: IMU? = null
    private var yawEpoch = 0
    private var sequence = 0L

    override fun onOpen() {
        val client = checkNotNull(client)
        val driver: IMU = if (BHI260IMU.imuIsPresent(client)) BHI260IMU(client, false) else LynxEmbeddedBNO055IMUNew(client, false)
        val _ = driver.initialize(IMU.Parameters(orientation))
        imu = driver
    }

    override fun read(now: Long): ImuReading? {
        val imu = imu ?: return null
        val request = System.nanoTime()
        val angles = imu.robotYawPitchRollAngles
        val rates = imu.getRobotAngularVelocity(AngleUnit.RADIANS)
        val completion = System.nanoTime()
        return ImuReading(
            angles.getYaw(AngleUnit.RADIANS),
            angles.getPitch(AngleUnit.RADIANS),
            angles.getRoll(AngleUnit.RADIANS),
            rates.zRotationRate.toDouble(),
            rates.xRotationRate.toDouble(),
            rates.yRotationRate.toDouble(),
            angles.acquisitionTime,
            yawEpoch,
            ++sequence,
            request,
            completion,
        )
    }

    /**
     * Makes the current heading yaw zero.
     */
    fun resetYaw() = sendWork {
        imu?.resetYaw()
        yawEpoch++
        publish(events, yawEpoch)
    }

    override fun onClose() {
        imu?.close()
        imu = null
    }

    companion object {
        /**
         * The built-in IMU's 7-bit I2C address.
         */
        const val ADDRESS = 0x28
    }
}

/**
 * One IMU read: angles in radians, rates in radians per second, all robot-relative.
 */
class ImuReading internal constructor(
    @get:JvmName("yaw") val yaw: Double,
    @get:JvmName("pitch") val pitch: Double,
    @get:JvmName("roll") val roll: Double,
    @get:JvmName("yawRate") val yawRate: Double,
    @get:JvmName("pitchRate") val pitchRate: Double,
    @get:JvmName("rollRate") val rollRate: Double,
    /**
     * When the IMU sampled the angles, as the SDK reports it.
     */
    @get:JvmName("acquisitionNanos") val acquisitionNanos: Long,
    /**
     * Counts up on every yaw reset.
     */
    @get:JvmName("yawEpoch") val yawEpoch: Int,
    @get:JvmName("sequence") val sequence: Long,
    @get:JvmName("requestNanos") val requestNanos: Long,
    @get:JvmName("completionNanos") val completionNanos: Long,
) {
    override fun toString() = "Imu(yaw %.3f rad)".format(yaw)
}
