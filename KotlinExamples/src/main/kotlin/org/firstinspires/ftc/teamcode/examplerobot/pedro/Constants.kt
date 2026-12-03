package org.firstinspires.ftc.teamcode.examplerobot.pedro

import com.pedropathing.algorithm.Foresight
import com.pedropathing.algorithm.ForesightConfig
import com.qualcomm.robotcore.hardware.DcMotorSimple
import dev.frozenmilk.dairy.mercurial.ftc.Hardware
import dev.frozenmilk.dairy.mercurial.pedro.MercurialMecanum
import dev.frozenmilk.dairy.mercurial.pedro.MercurialMecanumConfig
import dev.frozenmilk.dairy.mercurial.pedro.MercurialPinpointConfig
import dev.frozenmilk.dairy.mercurial.pedro.MercurialPinpointLocalizer

// Pedro's configuration, using the Mercurial versions of its drivetrain and localizer
object Constants {
    val pinpointConfig = MercurialPinpointConfig { c ->
        c.bus.set(1)
        c.xPodDirection.set(DcMotorSimple.Direction.FORWARD)
        c.yPodDirection.set(DcMotorSimple.Direction.FORWARD)
        c.xPodOffset.set(-3.3)
        c.yPodOffset.set(-6.6)
    }
    val mecanumConfig = MercurialMecanumConfig { c ->
        c.frontLeftName.set("fl")
        c.frontRightName.set("fr")
        c.backLeftName.set("bl")
        c.backRightName.set("br")
        c.frontLeftDirection.set(DcMotorSimple.Direction.REVERSE)
        c.backLeftDirection.set(DcMotorSimple.Direction.REVERSE)
        c.frontRightDirection.set(DcMotorSimple.Direction.FORWARD)
        c.backRightDirection.set(DcMotorSimple.Direction.FORWARD)
    }
    val foresightConfig = ForesightConfig { c ->
        // TODO: this is a stub!
    }

    // the localizer reads the pinpoint's adapter, and the drivetrain drives the hub motors
    fun createLocalizer(hardware: Hardware) = MercurialPinpointLocalizer(hardware, pinpointConfig)

    fun createDrivetrain(hardware: Hardware) = MercurialMecanum(hardware, mecanumConfig)

    fun createAlgorithm() = Foresight(foresightConfig)
}
