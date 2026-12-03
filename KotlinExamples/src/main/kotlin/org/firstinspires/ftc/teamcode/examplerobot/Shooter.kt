package org.firstinspires.ftc.teamcode.examplerobot

import com.pedropathing.localization.MotionState
import com.pedropathing.math.Vector2D
import dev.frozenmilk.dairy.mercurial.ftc.devices.Motor
import dev.frozenmilk.dairy.mercurial.messaging.Port
import dev.frozenmilk.dairy.mercurial.messaging.SignalPort
import dev.frozenmilk.dairy.mercurial.processes.StateMachine
import kotlin.math.hypot

class Shooter(private val motor: Motor) : StateMachine("shooter") {
    // the port motion states arrive on. the shooter doesn't know where they come from
    val motionStates: SignalPort<MotionState> = signalPort("motionStates", Port.Need.Optional)

    // when you enter the idle mode, turn off the motor
    private val idleMode = mode("idle") {
        motor.setPower(0.0)
    }

    // a fixed power
    private fun fixedMode(power: Double) = mode("fixed") {
        motor.setPower(power)
    }

    // targeting a point
    private fun targetMode(target: Vector2D) = mode("targeting") {
        // runs for every new motion state, while this mode is current
        on(motionStates) { motionState ->
            // calculate the power from the position of the robot and the target position
            motor.setPower(
                0.1 + 0.001 * hypot(
                    target.x() - motionState.pose().x(),
                    target.y() - motionState.pose().y(),
                )
            )
        }
    }

    // we start in the idle mode
    override fun initial() = idleMode

    // public api: safe from any thread
    fun target(point: Vector2D) = switchTo(targetMode(point))

    fun idle() = switchTo(idleMode)

    fun fixed(power: Double) = switchTo(fixedMode(power))
}
