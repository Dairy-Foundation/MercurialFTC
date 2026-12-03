package org.firstinspires.ftc.teamcode.tutorials;

import dev.frozenmilk.dairy.mercurial.ftc.UserMain;

public class Tutorials {
    // registers an opmode for each tutorial.
    // Mercurial finds every static UserMain when the robot app starts (and after every Sloth reload)
    // and runs it
    @SuppressWarnings("unused")
    public static final UserMain main = main -> {
        main.teleop("Reactives", Reactives.program, "Tutorials");
        main.teleop("State Machines", StateMachines.program, "Tutorials");
        main.teleop("Op Modes", OpModes.program, "Tutorials");
        main.autonomous("Op Mode Phases", OpModes.phases, "Tutorials");
        main.teleop("Hardware", Hardware.program, "Tutorials");
        main.autonomous("Sequential Programming", SequentialProgramming.program, "Tutorials");
        main.teleop("I2C Drivers", I2cDrivers.program, "Tutorials");
        main.teleop("Logging and Tunables", LoggingAndTunables.program, "Tutorials");
    };
}
