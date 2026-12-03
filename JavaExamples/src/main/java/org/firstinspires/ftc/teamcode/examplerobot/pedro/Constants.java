package org.firstinspires.ftc.teamcode.examplerobot.pedro;

import com.pedropathing.algorithm.Foresight;
import com.pedropathing.algorithm.ForesightConfig;
import com.qualcomm.robotcore.hardware.DcMotorSimple;

import dev.frozenmilk.dairy.mercurial.ftc.Hardware;
import dev.frozenmilk.dairy.mercurial.pedro.MercurialMecanum;
import dev.frozenmilk.dairy.mercurial.pedro.MercurialMecanumConfig;
import dev.frozenmilk.dairy.mercurial.pedro.MercurialPinpointConfig;
import dev.frozenmilk.dairy.mercurial.pedro.MercurialPinpointLocalizer;

// Pedro's configuration, using the Mercurial versions of its drivetrain and localizer
public class Constants {
    private static final MercurialPinpointConfig pinpointConfig = new MercurialPinpointConfig(c -> {
        c.bus.set(1);
        c.xPodDirection.set(DcMotorSimple.Direction.FORWARD);
        c.yPodDirection.set(DcMotorSimple.Direction.FORWARD);
        c.xPodOffset.set(-3.3);
        c.yPodOffset.set(-6.6);
    });
    private static final MercurialMecanumConfig mecanumConfig = new MercurialMecanumConfig(c -> {
        c.frontLeftName.set("fl");
        c.frontRightName.set("fr");
        c.backLeftName.set("bl");
        c.backRightName.set("br");
        c.frontLeftDirection.set(DcMotorSimple.Direction.REVERSE);
        c.backLeftDirection.set(DcMotorSimple.Direction.REVERSE);
        c.frontRightDirection.set(DcMotorSimple.Direction.FORWARD);
        c.backRightDirection.set(DcMotorSimple.Direction.FORWARD);
    });
    private static final ForesightConfig foresightConfig = new ForesightConfig(c -> {
        // TODO: this is a stub!
    });

    // the localizer reads the pinpoint's adapter, and the drivetrain drives the hub motors
    public static MercurialPinpointLocalizer createLocalizer(Hardware hardware) {
        return new MercurialPinpointLocalizer(hardware, pinpointConfig);
    }

    public static MercurialMecanum createDrivetrain(Hardware hardware) {
        return new MercurialMecanum(hardware, mecanumConfig);
    }

    public static Foresight createAlgorithm() {
        return new Foresight(foresightConfig);
    }
}
