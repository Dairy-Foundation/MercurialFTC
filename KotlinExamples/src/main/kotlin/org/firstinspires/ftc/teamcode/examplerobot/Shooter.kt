package org.firstinspires.ftc.teamcode.examplerobot

import com.pedropathing.localization.MotionState
import com.pedropathing.math.Vector2D
import dev.frozenmilk.dairy.mercurial.messaging.Port
import dev.frozenmilk.dairy.mercurial.messaging.SignalPort
import dev.frozenmilk.dairy.mercurial.messaging.SignalSource
import dev.frozenmilk.dairy.mercurial.processes.StateMachine
import kotlin.math.hypot

class Shooter : StateMachine("shooter") {
    // the power the shooter wants: connect it to a motor's port
    val power: SignalSource<Double> = signalSource("power", 0.0)

    // the port motion states arrive on. the shooter doesn't know where they come from
    val motionStates: SignalPort<MotionState> = signalPort("motionStates", Port.Need.Optional)

    // how much power to add per inch from the target. it's a port, so the shooter doesn't know
    // where it comes from: the robot connects a value you can tune from the dashboard
    val distanceGain: SignalPort<Double> = signalPort("distanceGain", Port.Need.Optional)
    private var gain = 0.001

    init {
        // outside any mode, so it's kept up to date whichever mode is current
        val _ = listen(distanceGain) { gain = it }
    }

    // when you enter the idle mode, turn off the motor
    private val idleMode = mode("idle") {
        publish(power, 0.0)
    }

    // a fixed power
    private fun fixedMode(value: Double) = mode("fixed") {
        publish(power, value)
    }

    // targeting a point
    private fun targetMode(target: Vector2D) = mode("targeting") {
        // runs for every new motion state, while this mode is current
        on(motionStates) { motionState ->
            // calculate the power from the position of the robot and the target position
            publish(
                power,
                0.1 + gain * hypot(
                    target.x() - motionState.pose().x(),
                    target.y() - motionState.pose().y(),
                ),
            )
        }
    }

    // we start in the idle mode
    override fun initial() = idleMode

    // public api: safe from any thread
    fun target(point: Vector2D) = switchTo(targetMode(point))

    fun idle() = switchTo(idleMode)

    fun fixed(value: Double) = switchTo(fixedMode(value))
}
