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
        hardware.odometryPort(config.name, config.hub, config.bus, OtosAdapter.ADDRESS),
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
 * [MercurialOTOSLocalizer]'s configuration: Pedro's `OTOSConfig`, with the OTOS found by its configured
 * name, or by its hub and I2C bus.
 */
class MercurialOTOSConfig(config: Configuration<MercurialOTOSConfig>) {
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
    @JvmField val linearUnit: ConfigVar<DistanceUnit> = ConfigVar.of(DistanceUnit.INCH)
    @JvmField val linearScalar: ConfigVar<Double> = ConfigVar.of(1.0)
    @JvmField val angularScalar: ConfigVar<Double> = ConfigVar.of(1.0)
    @JvmField val offset: ConfigVar<Pose> = ConfigVar.required()

    init {
        config.configure(this)
    }
}
