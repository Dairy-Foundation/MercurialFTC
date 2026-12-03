package dev.frozenmilk.dairy.mercurial.pedro

import com.pedropathing.config.ConfigVar
import com.pedropathing.config.Configuration
import com.pedropathing.math.Pose
import dev.frozenmilk.dairy.mercurial.ftc.Hardware
import dev.frozenmilk.dairy.mercurial.ftc.i2c.OtosAdapter
import dev.frozenmilk.dairy.mercurial.ftc.i2c.OtosSettings
import org.firstinspires.ftc.robotcore.external.navigation.DistanceUnit
import kotlin.math.PI

/**
 * Pedro's `OTOSLocalizer`, on Mercurial: the OTOS is read by an [OtosAdapter] on its hub's
 * I2C thread, and this localizer takes its newest reading. Like Pedro's, it turns the sensor's
 * heading by a quarter turn.
 *
 * Make it while building (the adapter joins the build).
 */
class MercurialOTOSLocalizer(hardware: Hardware, config: MercurialOTOSConfig) : OdometryLocalizer(
    OtosAdapter(
        hardware.hub(config.hub.get()),
        config.bus.get(),
        OtosSettings(
            config.linearUnit.get().toMeters(config.offset.get().x()),
            config.linearUnit.get().toMeters(config.offset.get().y()),
            config.offset.get().heading() + PI / 2,
            config.linearScalar.get(),
            config.angularScalar.get(),
        ),
    ),
    config.linearUnit.get(),
) {
    private val otos = odometry as OtosAdapter

    override fun headingFromDevice(heading: Double) = heading - PI / 2

    override fun headingToDevice(heading: Double) = heading + PI / 2

    // like Pedro's, it doesn't wait for the IMU calibration to finish
    override fun usable(reading: dev.frozenmilk.dairy.mercurial.ftc.i2c.OdometryReading) =
        reading.status !== OtosAdapter.Status.NOT_DETECTED

    /**
     * Zeroes the tracked pose.
     */
    override fun reset() {
        otos.resetTracking()
        expectedEpoch++
    }
}

/**
 * [MercurialOTOSLocalizer]'s configuration: Pedro's `OTOSConfig`, with the OTOS found by its hub and I2C bus.
 */
class MercurialOTOSConfig(config: Configuration<MercurialOTOSConfig>) {
    @JvmField val hub: ConfigVar<String> = ConfigVar.of("Control Hub")
    @JvmField val bus: ConfigVar<Int> = ConfigVar.required()
    @JvmField val linearUnit: ConfigVar<DistanceUnit> = ConfigVar.of(DistanceUnit.INCH)
    @JvmField val linearScalar: ConfigVar<Double> = ConfigVar.of(1.0)
    @JvmField val angularScalar: ConfigVar<Double> = ConfigVar.of(1.0)
    @JvmField val offset: ConfigVar<Pose> = ConfigVar.required()

    init {
        config.configure(this)
    }
}
