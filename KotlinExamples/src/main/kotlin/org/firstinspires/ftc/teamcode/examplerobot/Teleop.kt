package org.firstinspires.ftc.teamcode.examplerobot

import com.pedropathing.api.PoseFactory
import com.pedropathing.math.Pose
import com.pedropathing.math.Vector2D
import dev.frozenmilk.dairy.mercurial.ftc.Program

private val targetA = Vector2D.cartesian(0.0, 10.0)
private val targetB = Vector2D.cartesian(100.0, 10.0)
private val p = PoseFactory.degrees()

// a teleop that starts from pose
fun teleop(pose: Pose) = Program { ctx ->
    val r = Robot(ctx)
    r.drivetrain.setPose(pose)
    r.drivetrain.fieldCentric()

    // driver bindings run for every gamepad update once the opmode starts.
    // each update has both gamepads, so one place decides what every input does,
    // and the subsystems never assume who drives them
    ctx.bindings { gamepads ->
        val driver = gamepads.one
        val operator = gamepads.two

        // the driver drives
        r.drivetrain.drive(-driver.leftStickY, driver.leftStickX, driver.rightStickX)

        // the operator runs the shooter
        if (operator.aWasPressed) r.shooter.target(targetA)
        else if (operator.bWasPressed) r.shooter.target(targetB)
        else if (operator.xWasPressed) r.shooter.idle()

        // and the intake
        if (operator.rightTriggerPassedOver(0.1)) r.intake.switchOn()
        else if (operator.rightTriggerPassedUnder(0.1)) r.intake.switchOff()

        // both of them hold back to reset the heading
        if (driver.back && operator.back && (driver.backWasPressed || operator.backWasPressed)) {
            r.drivetrain.pose()?.let { r.drivetrain.setPose(p.of(it.x(), it.y(), 0.0)) }
        }
    }
}
