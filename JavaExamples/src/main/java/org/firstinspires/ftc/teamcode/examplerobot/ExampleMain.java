package org.firstinspires.ftc.teamcode.examplerobot;

import com.pedropathing.math.Pose;

import dev.frozenmilk.dairy.mercurial.ftc.UserMain;

public class ExampleMain {
    // Mercurial finds this field when the robot app starts (and after every Sloth reload),
    // and runs it, which registers the opmodes
    @SuppressWarnings("unused")
    public static final UserMain main = main -> {
        main.teleop("Example Teleop", Teleop.teleop(new Pose(72.0, 72.0)));
        main.autonomous("Example Auto", Auto.auto);
    };
}
