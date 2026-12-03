package org.firstinspires.ftc.teamcode.tutorials

import com.qualcomm.robotcore.hardware.DcMotor
import com.qualcomm.robotcore.hardware.DcMotorSimple
import dev.frozenmilk.dairy.mercurial.ftc.Program
import dev.frozenmilk.dairy.mercurial.ftc.hub.ServoSafe
import dev.frozenmilk.dairy.mercurial.messaging.SignalSource
import dev.frozenmilk.dairy.mercurial.processes.Reactive

// a claw: it decides the position, the hub link sends it
class Claw : Reactive("claw") {
    val position: SignalSource<Double> = signalSource("position", OPEN)

    fun open() = sendWork { publish(position, OPEN) }

    fun close() = sendWork { publish(position, CLOSED) }

    private companion object {
        const val OPEN = 0.2
        const val CLOSED = 0.8
    }
}

// a flywheel that wants a speed, and drives its motor's power to get there
class Flywheel(private val velocity: SignalSource<Double>) : Reactive("flywheel") {
    val power: SignalSource<Double> = signalSource("power", 0.0)
    private var target = 0.0

    init {
        // a transform of the snapshots (below) gives us the flywheel's velocity
        val _ = listen(velocity) { measured ->
            val feedforward = target / 2800.0
            val feedback = (target - measured) * 0.0005
            publish(power, if (target == 0.0) 0.0 else (feedforward + feedback).coerceIn(-1.0, 1.0))
        }
    }

    fun spinTo(ticksPerSecond: Double) = sendWork { target = ticksPerSecond }
}

val devices = Program { ctx ->
    val hardware = ctx.hardware

    // devices by their names in the robot configuration...
    val flywheelMotor = hardware.motor(
        "flywheel",
        zeroPowerBehavior = DcMotor.ZeroPowerBehavior.FLOAT,
        // read its current every slow period, for telemetry
        readCurrent = true,
    )
    val flywheelEncoder = hardware.encoder("flywheel", DcMotorSimple.Direction.REVERSE)

    // ...or by hub and port
    val controlHub = hardware.hub("Control Hub")
    val clawServo = controlHub.servo(
        0,
        // the claw may move during init, so it can grip a preload
        moveInInit = true,
        // and keeps its last position when nothing drives it
        safe = ServoSafe.Hold,
    )
    val limit = controlHub.digital(1)
    val potentiometer = controlHub.analog(0)

    // every cycle, the hub link publishes a snapshot of the hub: one bulk read
    val snapshots = hardware.snapshots(controlHub)

    // read inputs from snapshots, with the devices you claimed as keys
    val flywheelVelocity = ctx.scope.transform("flywheel velocity", snapshots) { it.velocity(flywheelEncoder) }

    val claw = Claw()
    val flywheel = Flywheel(flywheelVelocity)

    // outputs are ports of the hub link: connect a source to drive one.
    // a port takes one source at a time, so only one process can drive an output
    ctx.scope.connect(claw.position, clawServo.port)
    ctx.scope.connect(flywheel.power, flywheelMotor.port)

    ctx.telemetry.show("flywheel velocity", flywheelVelocity)
    ctx.telemetry.show("flywheel current", snapshots) { "%.2f A".format(it.current(flywheelMotor)) }
    ctx.telemetry.show("limit", snapshots) { it.get(limit) }
    ctx.telemetry.show("potentiometer", snapshots) { "%.2f V".format(it.voltage(potentiometer)) }
    ctx.telemetry.show("battery", snapshots) { "%.2f V".format(it.battery) }

    ctx.bindings { gamepads ->
        val operator = gamepads.two
        if (operator.aWasPressed) claw.close()
        if (operator.bWasPressed) claw.open()
        if (operator.yWasPressed) flywheel.spinTo(2000.0)
        if (operator.xWasPressed) flywheel.spinTo(0.0)
    }
}
