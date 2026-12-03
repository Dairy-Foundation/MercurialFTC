package org.firstinspires.ftc.teamcode.tutorials

import dev.frozenmilk.dairy.mercurial.ftc.Program
import dev.frozenmilk.dairy.mercurial.ftc.hub.Encoder
import dev.frozenmilk.dairy.mercurial.ftc.hub.Snapshot
import dev.frozenmilk.dairy.mercurial.messaging.SignalSource
import dev.frozenmilk.dairy.mercurial.processes.StateMachine
import kotlin.math.abs

// a state machine is a reactive that is always in exactly one mode.
// a mode decides which messages the machine handles, and what it does with them.
// subsystems are usually state machines: the subsystem is in charge of itself,
// and other code asks it to change mode
class Lift(
    // where the lift's encoder readings come from
    private val snapshots: SignalSource<Snapshot>,
    private val encoder: Encoder,
) : StateMachine("lift") {
    // what the lift wants its motor to do: connect it to the motor's port
    val power: SignalSource<Double> = signalSource("power", 0.0)

    // a mode with no handlers: it does its work as it is entered
    private val idle = mode("idle") {
        publish(power, 0.0)
    }

    // a mode with a parameter: a function that makes a mode
    private fun manualMode(value: Double) = mode("manual") {
        publish(power, value)
    }

    // modes declare their handlers as they are entered.
    // on(source) subscribes to a source for as long as the mode is current
    private fun moving(target: Int) = mode("moving") {
        on(snapshots) { snapshot ->
            val error = target - snapshot.position(encoder)
            // a mode can switch to another from one of its handlers.
            // the switch happens as soon as the handler returns
            if (abs(error) < 20) switchTo(holding(target))
            else publish(power, (error * 0.01).coerceIn(-1.0, 1.0))
        }
    }

    private fun holding(target: Int) = mode("holding") {
        on(snapshots) { snapshot ->
            publish(power, ((target - snapshot.position(encoder)) * 0.005).coerceIn(-0.3, 0.3))
        }
        // runs when the machine leaves this mode, for any reason
        onExit { publish(power, 0.0) }
    }

    // the mode the machine starts in
    override fun initial() = idle

    // commands: safe from any thread.
    // from outside, a switch happens on the machine's next turn
    fun idle() = switchTo(idle)

    fun manual(value: Double) = switchTo(manualMode(value))

    fun goTo(target: Int) = switchTo(moving(target))
}

val stateMachines = Program { ctx ->
    val motor = ctx.hardware.motor("lift")
    val encoder = ctx.hardware.encoder("lift")
    val lift = Lift(ctx.hardware.snapshots(encoder.hub), encoder)

    // the lift's power drives the motor
    ctx.scope.connect(lift.power, motor.port)

    // every state machine publishes its current mode
    ctx.log.put("lift", lift.currentMode)
    ctx.log.driverStation.show("lift")

    ctx.bindings { gamepads ->
        val operator = gamepads.two
        when {
            operator.dpadUpWasPressed -> lift.goTo(1500)
            operator.dpadDownWasPressed -> lift.goTo(0)
            operator.rightTriggerPassedOver(0.1) -> lift.manual(0.5)
            operator.leftTriggerPassedOver(0.1) -> lift.manual(-0.5)
            operator.rightTriggerPassedUnder(0.1) || operator.leftTriggerPassedUnder(0.1) -> lift.idle()
        }
    }
}
