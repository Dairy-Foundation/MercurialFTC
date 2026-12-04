package dev.frozenmilk.dairy.mercurial.pedro

import com.pedropathing.config.ConfigVar
import com.pedropathing.config.Configuration
import com.qualcomm.robotcore.hardware.DcMotorSimple
import dev.frozenmilk.dairy.mercurial.ftc.Hardware
import dev.frozenmilk.dairy.mercurial.ftc.i2c.PinpointAdapter
import dev.frozenmilk.dairy.mercurial.ftc.i2c.PinpointSettings
import org.firstinspires.ftc.robotcore.external.navigation.DistanceUnit
import java.util.OptionalDouble

/**
 * Pedro's `PinpointLocalizer`, on Mercurial: the Pinpoint is read by a [PinpointAdapter]
 * on its hub's I2C thread, and this localizer takes its newest reading.
 *
 * Make it while building (the adapter joins the build).
 */
class MercurialPinpointLocalizer(hardware: Hardware, config: MercurialPinpointConfig) : OdometryLocalizer(
    PinpointAdapter(
        hardware.odometryPort(config.name, config.hub, config.bus, PinpointAdapter.ADDRESS),
        PinpointSettings(
            config.offsetUnits.get().toMm(config.xPodOffset.get()),
            config.offsetUnits.get().toMm(config.yPodOffset.get()),
            config.ticksPerUnit.get().let { if (it.isPresent) it.asDouble / config.encoderResolutionUnit.get().toMm(1.0) else config.podType.get().ticksPerMm },
            config.xPodDirection.get() === DcMotorSimple.Direction.REVERSE,
            config.yPodDirection.get() === DcMotorSimple.Direction.REVERSE,
            resetOnStart = false,
        ),
    ),
    config.globalDistanceUnit.get(),
) {
    enum class ResetMode { RECALIBRATE_IMU, RESET_AND_RECALIBRATE_IMU, NONE }

    enum class Pods(@get:JvmName("ticksPerMm") val ticksPerMm: Double) {
        SWINGARM(PinpointAdapter.SWINGARM_POD),
        FOUR_BAR(PinpointAdapter.FOUR_BAR_POD),
    }

    private val pinpoint = odometry as PinpointAdapter
    private val resetMode = config.resetMode.get()

    init {
        reset()
    }

    /**
     * Recalibrates the IMU, and zeroes the pose too, as the config's reset mode says.
     * Keep the robot still for a quarter of a second.
     */
    override fun reset() {
        when (resetMode) {
            ResetMode.RESET_AND_RECALIBRATE_IMU -> pinpoint.resetPoseAndImu()
            ResetMode.RECALIBRATE_IMU -> pinpoint.recalibrateImu()
            ResetMode.NONE -> return
        }
        expectedEpoch++
    }
}

/**
 * [MercurialPinpointLocalizer]'s configuration: Pedro's `PinpointConfig`, with the Pinpoint found by
 * its configured name, or by its hub and I2C bus.
 */
class MercurialPinpointConfig(config: Configuration<MercurialPinpointConfig>) {
    /**
     * Its name in the robot configuration, to take it over from the SDK (so Pedro's tuners can use it
     * too). Leave it empty to find it by [hub] and [bus] instead, with it left out of the configuration.
     */
    @JvmField val name: ConfigVar<String> = ConfigVar.of("")

    /**
     * The hub it's plugged into, without a [name].
     */
    @JvmField val hub: ConfigVar<String> = ConfigVar.of("Control Hub")

    /**
     * The I2C bus it's on, without a [name].
     */
    @JvmField val bus: ConfigVar<Int> = ConfigVar.required()

    /**
     * FORWARD if the X (forward) pod counts up as the robot moves forward,
     * and the Y (strafe) pod as it moves left.
     */
    @JvmField val xPodDirection: ConfigVar<DcMotorSimple.Direction> = ConfigVar.required()
    @JvmField val yPodDirection: ConfigVar<DcMotorSimple.Direction> = ConfigVar.required()
    @JvmField val xPodOffset: ConfigVar<Double> = ConfigVar.required()
    @JvmField val yPodOffset: ConfigVar<Double> = ConfigVar.required()
    @JvmField val offsetUnits: ConfigVar<DistanceUnit> = ConfigVar.of(DistanceUnit.INCH)
    @JvmField val globalDistanceUnit: ConfigVar<DistanceUnit> = ConfigVar.of(DistanceUnit.INCH)
    @JvmField val encoderResolutionUnit: ConfigVar<DistanceUnit> = ConfigVar.of(DistanceUnit.INCH)
    @JvmField val podType: ConfigVar<MercurialPinpointLocalizer.Pods> = ConfigVar.of(MercurialPinpointLocalizer.Pods.FOUR_BAR)
    @JvmField val ticksPerUnit: ConfigVar<OptionalDouble> = ConfigVar.of(OptionalDouble.empty())
    @JvmField val resetMode: ConfigVar<MercurialPinpointLocalizer.ResetMode> =
        ConfigVar.of(MercurialPinpointLocalizer.ResetMode.RECALIBRATE_IMU)

    init {
        config.configure(this)
    }
}
