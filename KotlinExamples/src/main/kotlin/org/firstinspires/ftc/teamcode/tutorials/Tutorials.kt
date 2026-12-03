package org.firstinspires.ftc.teamcode.tutorials

import dev.frozenmilk.dairy.mercurial.ftc.Main
import dev.frozenmilk.dairy.mercurial.ftc.UserMain

// registers an opmode for each tutorial.
// Mercurial finds every static UserMain when the robot app starts (and after every Sloth reload)
// and runs it
@Suppress("unused")
object Tutorials : UserMain {
    override fun main(main: Main) {
        main.teleop("Reactives", reactives, group = "Tutorials")
        main.teleop("State Machines", stateMachines, group = "Tutorials")
        main.teleop("Op Modes", opModes, group = "Tutorials")
        main.autonomous("Op Mode Phases", phases, group = "Tutorials")
        main.teleop("Hardware", devices, group = "Tutorials")
        main.autonomous("Sequential Programming", sequential, group = "Tutorials")
        main.teleop("I2C Drivers", i2cDrivers, group = "Tutorials")
        main.teleop("Logging and Tunables", loggingAndTunables, group = "Tutorials")
    }
}
