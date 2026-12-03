package org.firstinspires.ftc.teamcode.examplerobot.pedro;

import com.pedropathing.algorithm.Foresight;
import com.pedropathing.algorithm.ForesightConfig;
import com.pedropathing.revhub.drivetrains.Mecanum;
import com.pedropathing.revhub.drivetrains.MecanumConfig;
import com.pedropathing.revhub.localizers.PinpointConfig;
import com.pedropathing.revhub.localizers.PinpointLocalizer;

import dev.frozenmilk.dairy.mercurial.ftc.Hardware;
import dev.frozenmilk.dairy.mercurial.pedro.MercurialFollower;
import dev.frozenmilk.dairy.mercurial.pedro.MercurialLocalizer;

public class Constants {
    private static final PinpointConfig pinpointConfig = new PinpointConfig(c -> {
        c.name.set("pinpoint");
        // TODO: this is a stub!
    });
    private static final MecanumConfig mecanumConfig = new MecanumConfig(c -> {
        c.backLeftName.set("bl");
        // TODO: this is a stub!
    });
    private static final ForesightConfig foresightConfig = new ForesightConfig(c -> {
        // TODO: this is a stub!
    });
    
    // the follower runs on the thread for the hub the drive motors are on
    public static MercurialFollower createFollower(Hardware h) {
        return new MercurialFollower(
            new Mecanum(h.map(), mecanumConfig),
            new Foresight(foresightConfig),
            h.host("bl")
        );
    }
    
    // the localizer runs on the I2C thread for the hub the pinpoint is on
    public static MercurialLocalizer createLocalizer(Hardware h) {
        return new MercurialLocalizer(
            new PinpointLocalizer(h.map(), pinpointConfig),
            h.i2cHost("pinpoint")
        );
    }
}
