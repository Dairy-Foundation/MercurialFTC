package dev.frozenmilk.dairy.mercurial.pedro

import com.pedropathing.config.ConfigVar
import com.pedropathing.config.Configuration
import com.pedropathing.config.Validator
import com.pedropathing.drivetrain.DrivePowers
import com.pedropathing.drivetrain.Drivetrain
import com.pedropathing.utils.Utils
import com.qualcomm.robotcore.hardware.DcMotor
import com.qualcomm.robotcore.hardware.DcMotorSimple
import dev.frozenmilk.dairy.mercurial.ftc.Hardware
import dev.frozenmilk.dairy.mercurial.ftc.hub.Motor
import dev.frozenmilk.dairy.mercurial.messaging.SignalSink
import dev.frozenmilk.dairy.mercurial.messaging.SignalSource
import dev.frozenmilk.dairy.mercurial.processes.BuildWindow
import dev.frozenmilk.dairy.mercurial.processes.Reactive
import dev.frozenmilk.dairy.mercurial.processes.Scope
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sign
import kotlin.math.sin

/**
 * Pedro's `Mecanum` drivetrain, on Mercurial: the same kinematics, power scaling and brake modes,
 * driving four hub motors (claimed by their configured names) through their ports.
 *
 * It is a reactive of its own, which owns the wheel power and brake sources:
 * [drive] and [stop] are safe from any thread (so your follower can call them from its own),
 * and the latest call wins.
 *
 * Adapted from Pedro Pathing's `com.pedropathing.revhub.drivetrains.Mecanum`
 * (BSD 3-Clause License, Copyright (c) 2026, Pedro Pathing).
 */
class MercurialMecanum @JvmOverloads constructor(
    hardware: Hardware,
    @get:JvmName("config")
    val config: MercurialMecanumConfig,
    name: String = "mecanum",
    scope: Scope = BuildWindow.current().scope,
) : Reactive(name, scope), Drivetrain {
    private val motors: Array<Motor> = arrayOf(
        hardware.motor(config.frontLeftName.get(), config.frontLeftDirection.get(), DcMotor.ZeroPowerBehavior.FLOAT),
        hardware.motor(config.frontRightName.get(), config.frontRightDirection.get(), DcMotor.ZeroPowerBehavior.FLOAT),
        hardware.motor(config.backLeftName.get(), config.backLeftDirection.get(), DcMotor.ZeroPowerBehavior.FLOAT),
        hardware.motor(config.backRightName.get(), config.backRightDirection.get(), DcMotor.ZeroPowerBehavior.FLOAT),
    )

    private val powers: Array<SignalSource<Double>> = Array(4) { signalSource(WHEELS[it], 0.0) }
    private val brake: SignalSource<Boolean> = signalSource("brake", false)

    private class Command(val wheels: DoubleArray, val brake: Boolean, val drive: DrivePowers, val scale: Double)

    private val commands: SignalSink<Command> = signalSink()

    @Volatile
    private var last = Command(DoubleArray(4), false, DrivePowers.zero(), 1.0)

    // owner context: what was last published
    private val published = DoubleArray(4)

    init {
        for (i in 0 until 4) {
            val _ = scope.connect(powers[i], motors[i].port)
            val _ = scope.connect(brake, motors[i].brake)
        }
        listen(commands) { command ->
            publish(brake, command.brake)
            for (i in 0 until 4) {
                val desired = command.wheels[i]
                // the same deadband as Pedro's cached motors
                if (abs(published[i] - desired) >= config.powerThreshold.get() || sign(published[i]) != sign(desired)) {
                    published[i] = desired
                    publish(powers[i], desired)
                }
            }
        }
    }

    /**
     * The wheel powers for [powers], before scaling: front left, front right, back left, back right.
     */
    fun computeWheelPowersUnnormalized(powers: DrivePowers): DoubleArray {
        val forward = powers.forward()
        val strafe = powers.strafe()
        val turn = powers.turn()
        return doubleArrayOf(
            forward - strafe - turn,
            forward + strafe + turn,
            forward + strafe - turn,
            forward - strafe + turn,
        )
    }

    private fun apply(powers: DrivePowers, brake: Boolean) {
        val wheels = computeWheelPowersUnnormalized(powers)
        var maxPower = 1.0
        for (power in wheels) maxPower = max(maxPower, abs(power))
        for (i in wheels.indices) {
            val power = wheels[i] / maxPower
            wheels[i] = if (power.isNaN() || power.isInfinite()) 0.0 else Utils.clamp(power, -1.0, 1.0)
        }
        val command = Command(wheels, brake, powers, 1.0 / maxPower)
        last = command
        commands.send(command)
    }

    override fun drive(powers: DrivePowers, manual: Boolean) = apply(powers, manual && config.manualBrakeMode.get())

    override fun maxScaling(current: DrivePowers, delta: DrivePowers): Double {
        var lambda = 1.0
        val currentPowers = computeWheelPowersUnnormalized(current)
        val deltaPowers = computeWheelPowersUnnormalized(delta)
        for (i in 0 until 4) {
            val a = currentPowers[i]
            val b = deltaPowers[i]
            if (abs(b) < 1e-9) continue
            val t1 = (1.0 - a) / b
            val t2 = (-1.0 - a) / b
            if (t1 >= 0.0 && t1 < lambda) lambda = t1
            if (t2 >= 0.0 && t2 < lambda) lambda = t2
        }
        return Utils.clamp(lambda, 0.0, 1.0)
    }

    override fun stop() = stop(config.manualBrakeMode.get())

    override fun stop(brake: Boolean) = apply(DrivePowers.zero(), brake)

    override fun debug(): Map<String, Any> {
        val command = last
        return hashMapOf(
            "forward" to command.drive.forward(),
            "strafe" to command.drive.strafe(),
            "turn" to command.drive.turn(),
            "powerScale" to command.scale,
            "leftFrontWheelPower" to command.wheels[0],
            "rightFrontWheelPower" to command.wheels[1],
            "leftBackWheelPower" to command.wheels[2],
            "rightBackWheelPower" to command.wheels[3],
        )
    }

    override fun interpolateVelocity(xRadius: Double, yRadius: Double, theta: Double): Double =
        1.0 / (abs(cos(theta)) / xRadius + abs(sin(theta)) / yRadius)

    /**
     * The four motors, for reading their currents from snapshots (claim them with `readCurrent` in the config).
     */
    fun motors(): List<Motor> = motors.toList()

    private companion object {
        val WHEELS = arrayOf("frontLeft", "frontRight", "backLeft", "backRight")
    }
}

/**
 * [MercurialMecanum]'s configuration: Pedro's `MecanumConfig`, with motors named as in the robot configuration.
 */
class MercurialMecanumConfig(config: Configuration<MercurialMecanumConfig>) {
    @JvmField val frontLeftName: ConfigVar<String> = ConfigVar.required()
    @JvmField val backLeftName: ConfigVar<String> = ConfigVar.required()
    @JvmField val frontRightName: ConfigVar<String> = ConfigVar.required()
    @JvmField val backRightName: ConfigVar<String> = ConfigVar.required()
    @JvmField val frontLeftDirection: ConfigVar<DcMotorSimple.Direction> = ConfigVar.required()
    @JvmField val backLeftDirection: ConfigVar<DcMotorSimple.Direction> = ConfigVar.required()
    @JvmField val frontRightDirection: ConfigVar<DcMotorSimple.Direction> = ConfigVar.required()
    @JvmField val backRightDirection: ConfigVar<DcMotorSimple.Direction> = ConfigVar.required()

    /**
     * Whether the motors brake at zero power while driven manually.
     */
    @JvmField val manualBrakeMode: ConfigVar<Boolean> = ConfigVar.of(true)

    /**
     * The smallest change in a wheel's power that is sent.
     */
    @JvmField val powerThreshold: ConfigVar<Double> = ConfigVar.of(0.01, Validator.nonnegative())

    init {
        config.configure(this)
    }
}
