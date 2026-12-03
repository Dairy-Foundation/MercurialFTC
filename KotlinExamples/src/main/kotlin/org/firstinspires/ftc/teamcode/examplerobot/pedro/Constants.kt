package org.firstinspires.ftc.teamcode.examplerobot.pedro

import com.pedropathing.algorithm.Foresight
import com.pedropathing.algorithm.ForesightConfig
import com.pedropathing.revhub.drivetrains.Mecanum
import com.pedropathing.revhub.drivetrains.MecanumConfig
import com.pedropathing.revhub.localizers.PinpointConfig
import com.pedropathing.revhub.localizers.PinpointLocalizer
import dev.frozenmilk.dairy.mercurial.ftc.Hardware
import dev.frozenmilk.dairy.mercurial.pedro.MercurialFollower
import dev.frozenmilk.dairy.mercurial.pedro.MercurialLocalizer

object Constants {
    val pinpointConfig = PinpointConfig { c ->
        c.name.set("pinpoint")
        // TODO: this is a stub!
    }
    val mecanumConfig = MecanumConfig { c ->
        c.backLeftName.set("bl")
        // TODO: this is a stub!
    }
    val foresightConfig = ForesightConfig { c ->
        // TODO: this is a stub!
    }

    // the localizer runs on the I2C thread for the hub the pinpoint is on
    fun createLocalizer(h: Hardware) = MercurialLocalizer(
        PinpointLocalizer(h.map, pinpointConfig),
        h.i2cHost("pinpoint"),
    )

    // the follower runs on the thread for the hub the drive motors are on
    fun createFollower(h: Hardware) = MercurialFollower(
        Mecanum(h.map, mecanumConfig),
        Foresight(foresightConfig),
        h.host("bl"),
    )
}
