package dev.frozenmilk.dairy.mercurial.pedro

import com.pedropathing.config.ConfigVar
import com.pedropathing.config.Configuration
import com.qualcomm.robotcore.hardware.DcMotorSimple
import dev.frozenmilk.dairy.mercurial.ftc.Hardware
import dev.frozenmilk.dairy.mercurial.ftc.i2c.OctoQuadAdapter
import dev.frozenmilk.dairy.mercurial.ftc.i2c.OctoQuadSettings
import org.firstinspires.ftc.robotcore.external.navigation.DistanceUnit

/**
 * Pedro's `OctoQuadLocalizer`, on Mercurial: the OctoQuad is read by an [OctoQuadAdapter] on its
 * hub's I2C thread, and this localizer takes its newest reading once the localizer is running.
 *
 * Make it while building (the adapter joins the build).
 */
class MercurialOctoQuadLocalizer(hardware: Hardware, config: MercurialOctoQuadConfig) : OdometryLocalizer(
    OctoQuadAdapter(
        hardware.odometryPort(config.name, config.hub, config.bus, OctoQuadAdapter.ADDRESS),
        settings(config),
    ),
    config.globalDistanceUnit.get(),
) {
    private val octoQuad = odometry as OctoQuadAdapter

    /**
     * Restarts the localizer, recalibrating its IMU. Keep the robot still until it runs again.
     */
    override fun reset() {
        octoQuad.resetLocalizer()
        expectedEpoch++
    }

    private companion object {
        fun settings(config: MercurialOctoQuadConfig): OctoQuadSettings {
            val ticksPerMm = config.ticksPerUnit.get() / config.encoderResolutionUnit.get().toMm(1.0)
            var reversed = 0
            if (config.xPodDirection.get() === DcMotorSimple.Direction.REVERSE) reversed = reversed or (1 shl config.xPodPort.get())
            if (config.yPodDirection.get() === DcMotorSimple.Direction.REVERSE) reversed = reversed or (1 shl config.yPodPort.get())
            return OctoQuadSettings(
                reversedChannels = reversed,
                useLocalizer = true,
                localizerPortX = config.xPodPort.get(),
                localizerPortY = config.yPodPort.get(),
                ticksPerMmX = ticksPerMm,
                ticksPerMmY = ticksPerMm,
                tcpOffsetXMm = -config.offsetUnits.get().toMm(config.yPodOffset.get()),
                tcpOffsetYMm = -config.offsetUnits.get().toMm(config.xPodOffset.get()),
                headingScalar = config.headingScalar.get(),
                localizerVelocityIntervalMs = config.localizerVelocityIntervalMS.get(),
            )
        }
    }
}

/**
 * [MercurialOctoQuadLocalizer]'s configuration: Pedro's `OctoQuadConfig`, with the OctoQuad found by
 * its configured name, or by its hub and I2C bus.
 */
class MercurialOctoQuadConfig(config: Configuration<MercurialOctoQuadConfig>) {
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
    @JvmField val xPodDirection: ConfigVar<DcMotorSimple.Direction> = ConfigVar.required()
    @JvmField val yPodDirection: ConfigVar<DcMotorSimple.Direction> = ConfigVar.required()
    @JvmField val xPodPort: ConfigVar<Int> = ConfigVar.of(0)
    @JvmField val yPodPort: ConfigVar<Int> = ConfigVar.of(1)
    @JvmField val xPodOffset: ConfigVar<Double> = ConfigVar.required()
    @JvmField val yPodOffset: ConfigVar<Double> = ConfigVar.required()
    @JvmField val offsetUnits: ConfigVar<DistanceUnit> = ConfigVar.of(DistanceUnit.INCH)
    @JvmField val globalDistanceUnit: ConfigVar<DistanceUnit> = ConfigVar.of(DistanceUnit.INCH)
    @JvmField val encoderResolutionUnit: ConfigVar<DistanceUnit> = ConfigVar.of(DistanceUnit.INCH)
    @JvmField val ticksPerUnit: ConfigVar<Double> = ConfigVar.required()
    @JvmField val headingScalar: ConfigVar<Double> = ConfigVar.of(1.0)
    @JvmField val localizerVelocityIntervalMS: ConfigVar<Int> = ConfigVar.of(25)

    init {
        config.configure(this)
    }
}
