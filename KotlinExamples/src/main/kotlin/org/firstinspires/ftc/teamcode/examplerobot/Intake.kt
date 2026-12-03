package org.firstinspires.ftc.teamcode.examplerobot

import dev.frozenmilk.dairy.mercurial.messaging.SignalSink
import dev.frozenmilk.dairy.mercurial.messaging.SignalSource
import dev.frozenmilk.dairy.mercurial.processes.StateMachine

// this is a very simple intake subsystem
class Intake : StateMachine("intake") {
    // the power the intake wants: connect it to a motor's port
    val power: SignalSource<Double> = signalSource("power", 0.0)

    // whether the intake may run: a signal sink keeps only the latest value
    private val enabled: SignalSink<Boolean> = signalSink()

    // off is always off
    private val off = mode("off") {
        publish(power, 0.0)
    }

    // on runs while the intake is enabled
    private val on = mode("on") {
        publish(power, if (enabled.query() != false) 1.0 else 0.0)
        // this handler is only installed while the mode is current
        on(enabled) { isEnabled -> publish(power, if (isEnabled) 1.0 else 0.0) }
    }

    override fun initial() = off

    // public api: safe from any thread
    fun switchOn() = switchTo(on)

    fun switchOff() = switchTo(off)

    fun setEnabled(enabled: Boolean) = this.enabled.send(enabled)
}
