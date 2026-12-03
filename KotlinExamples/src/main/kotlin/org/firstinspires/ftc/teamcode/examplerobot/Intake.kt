package org.firstinspires.ftc.teamcode.examplerobot

import dev.frozenmilk.dairy.mercurial.ftc.devices.Motor
import dev.frozenmilk.dairy.mercurial.messaging.SignalSink
import dev.frozenmilk.dairy.mercurial.processes.StateMachine

// this is a very simple intake subsystem
class Intake(private val motor: Motor) : StateMachine("intake") {
    // whether the intake may run: a signal sink keeps only the latest value
    private val enabled: SignalSink<Boolean> = signalSink()

    // off is always off
    private val off = mode("off") {
        motor.setPower(0.0)
    }

    // on runs while the intake is enabled
    private val on = mode("on") {
        motor.setPower(if (enabled.query() != false) 1.0 else 0.0)
        // this handler is only installed while the mode is current
        on(enabled) { isEnabled -> motor.setPower(if (isEnabled) 1.0 else 0.0) }
    }

    override fun initial() = off

    // public api: safe from any thread
    fun switchOn() = switchTo(on)

    fun switchOff() = switchTo(off)

    fun setEnabled(enabled: Boolean) = this.enabled.send(enabled)
}
