package org.firstinspires.ftc.teamcode.examplerobot

import com.qualcomm.robotcore.hardware.DcMotor
import com.qualcomm.robotcore.hardware.DcMotorSimple
import com.qualcomm.robotcore.hardware.DigitalChannel
import dev.frozenmilk.dairy.mercurial.ftc.OpModeContext
import dev.frozenmilk.dairy.mercurial.processes.Reactive

// a robot class bundles together systems, so they are reusable across different opmodes.
// it is made while the opmode's program is building: everything it creates starts when the
// program returns, and is closed when the opmode stops
class Robot(ctx: OpModeContext) {
    val drivetrain = Drivetrain(ctx)

    // hardware.motor makes a motor adapter, running on the thread for the hub the motor is on.
    // the configuration runs on that thread too, before the adapter starts
    val shooter = Shooter(ctx.hardware.motor("shooter") { motor ->
        motor.mode = DcMotor.RunMode.RUN_WITHOUT_ENCODER
        motor.zeroPowerBehavior = DcMotor.ZeroPowerBehavior.FLOAT
    })

    val intake = Intake(ctx.hardware.motor("intake") { motor ->
        motor.mode = DcMotor.RunMode.RUN_WITHOUT_ENCODER
        motor.zeroPowerBehavior = DcMotor.ZeroPowerBehavior.BRAKE
        motor.direction = DcMotorSimple.Direction.FORWARD
    })

    val breakBeam = BreakBeam(ctx.hardware.device(DigitalChannel::class.java, "breakBeam"))

    init {
        // the shooter aims using the localizer's motion states
        ctx.scope.connect(drivetrain.localizer.motionStates, shooter.motionStates)

        // telemetry follows sources, and sends what changed every 50 ms
        ctx.telemetry.show("Localizer/Pose", drivetrain.localizer.motionStates) { it.pose() }
        ctx.telemetry.show("Shooter/Mode", shooter.currentMode)
        ctx.telemetry.show("Intake/Mode", intake.currentMode)

        // the shooter and intake don't know about the break beam:
        // this links them together from outside
        Interlock(breakBeam, shooter, intake)
    }

    // you can make several different robot classes for different purposes
    // i.e. one for testing each system independently, or for tuning just your shooter.
    // the way we structured our code means each system does not know about the others,
    // or even any sensors.
    // instead, we link systems and sensors together externally.
    // this keeps everything reusable and independent,
    // and makes it easy to recombine them in different ways,
    // substitute out data sources,
    // and to make changes to one system without needing to adjust others
}

// a reactive that runs the shooter and intake from the break beam
private class Interlock(beam: BreakBeam, shooter: Shooter, intake: Intake) : Reactive("interlock") {
    init {
        val _ = listen(beam.broken) { broken ->
            if (broken) {
                // when the break beam is broken, we have stored 4 pollen in our robot,
                // so we spin up the shooter, and disable the intake to prevent over possession
                shooter.fixed(1.0)
                intake.setEnabled(false)
            } else {
                // once it's unbroken, we have shot all the pollen
                shooter.idle()
                intake.setEnabled(true)
            }
        }
    }
}
