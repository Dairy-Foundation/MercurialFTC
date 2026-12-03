package org.firstinspires.ftc.teamcode.examplerobot

import com.pedropathing.math.Pose
import dev.frozenmilk.dairy.mercurial.ftc.Main
import dev.frozenmilk.dairy.mercurial.ftc.UserMain

// Mercurial finds this object when the robot app starts (and after every Sloth reload),
// and runs main, which registers the opmodes
@Suppress("unused")
object ExampleMain : UserMain {
    override fun main(main: Main) {
        main.teleop("Example Teleop", teleop(Pose(72.0, 72.0)))
        main.autonomous("Example Auto", auto)
    }
}
