package org.firstinspires.ftc.teamcode.tutorials;

import com.qualcomm.robotcore.hardware.DcMotor;
import com.qualcomm.robotcore.hardware.DcMotorSimple;

import dev.frozenmilk.dairy.mercurial.ftc.GamepadDelta;
import dev.frozenmilk.dairy.mercurial.ftc.Program;
import dev.frozenmilk.dairy.mercurial.ftc.hub.AnalogInput;
import dev.frozenmilk.dairy.mercurial.ftc.hub.DigitalInput;
import dev.frozenmilk.dairy.mercurial.ftc.hub.Encoder;
import dev.frozenmilk.dairy.mercurial.ftc.hub.Hub;
import dev.frozenmilk.dairy.mercurial.ftc.hub.Motor;
import dev.frozenmilk.dairy.mercurial.ftc.hub.Servo;
import dev.frozenmilk.dairy.mercurial.ftc.hub.ServoSafe;
import dev.frozenmilk.dairy.mercurial.ftc.hub.Snapshot;
import dev.frozenmilk.dairy.mercurial.ftc.log.Log;
import dev.frozenmilk.dairy.mercurial.messaging.SignalSource;
import dev.frozenmilk.dairy.mercurial.processes.Reactive;

public class Hardware {
    // a claw: it decides the position, the hub link sends it
    public static class Claw extends Reactive {
        private static final double OPEN = 0.2;
        private static final double CLOSED = 0.8;

        public final SignalSource<Double> position = signalSource("position", OPEN);

        public Claw() {
            super("claw");
        }

        public void open() {
            sendWork(() -> publish(position, OPEN));
        }

        public void close() {
            sendWork(() -> publish(position, CLOSED));
        }
    }

    // a flywheel that wants a speed, and drives its motor's power to get there
    public static class Flywheel extends Reactive {
        public final SignalSource<Double> power = signalSource("power", 0.0);
        private double target = 0.0;

        public Flywheel(SignalSource<Double> velocity) {
            super("flywheel");
            // a transform of the snapshots (below) gives us the flywheel's velocity
            listen(velocity, measured -> {
                double feedforward = target / 2800.0;
                double feedback = (target - measured) * 0.0005;
                publish(power, target == 0.0 ? 0.0 : Math.max(-1.0, Math.min(1.0, feedforward + feedback)));
            });
        }

        public void spinTo(double ticksPerSecond) {
            sendWork(() -> target = ticksPerSecond);
        }
    }

    public static final Program program = ctx -> {
        dev.frozenmilk.dairy.mercurial.ftc.Hardware hardware = ctx.hardware();

        // devices by their names in the robot configuration...
        Motor flywheelMotor = hardware.motor(
            "flywheel",
            DcMotorSimple.Direction.FORWARD,
            DcMotor.ZeroPowerBehavior.FLOAT,
            0.0,
            // read its current every slow period, to log it
            true
        );
        Encoder flywheelEncoder = hardware.encoder("flywheel", DcMotorSimple.Direction.REVERSE);

        // ...or by hub and port
        Hub controlHub = hardware.hub("Control Hub");
        Servo clawServo = controlHub.servo(
            0,
            com.qualcomm.robotcore.hardware.Servo.Direction.FORWARD,
            // keeps its last position when nothing drives it
            ServoSafe.hold(),
            // may move during init, so it can grip a preload
            true
        );
        DigitalInput limit = controlHub.digital(1);
        AnalogInput potentiometer = controlHub.analog(0);

        // every cycle, the hub link publishes a snapshot of the hub: one bulk read
        SignalSource<Snapshot> snapshots = hardware.snapshots(controlHub);

        // read inputs from snapshots, with the devices you claimed as keys
        SignalSource<Double> flywheelVelocity = ctx.scope().transform(
            "flywheel velocity",
            snapshots,
            snapshot -> snapshot.velocity(flywheelEncoder)
        );

        Claw claw = new Claw();
        Flywheel flywheel = new Flywheel(flywheelVelocity);

        // outputs are ports of the hub link: connect a source to drive one.
        // a port takes one source at a time, so only one process can drive an output
        ctx.scope().connect(claw.position, clawServo.port());
        ctx.scope().connect(flywheel.power, flywheelMotor.port());

        // log readings as numbers, so the dashboard can graph them
        Log log = ctx.log();
        log.put("flywheel velocity", flywheelVelocity);
        log.put("flywheel current", snapshots, s -> s.current(flywheelMotor));
        log.put("limit", snapshots, s -> s.get(limit));
        log.put("potentiometer", snapshots, s -> s.voltage(potentiometer));
        log.put("battery", snapshots, s -> s.battery());
        log.driverStation().show("flywheel velocity", "flywheel current", "limit", "potentiometer", "battery");

        ctx.bindings(gamepads -> {
            GamepadDelta operator = gamepads.two();
            if (operator.aWasPressed()) claw.close();
            if (operator.bWasPressed()) claw.open();
            if (operator.yWasPressed()) flywheel.spinTo(2000.0);
            if (operator.xWasPressed()) flywheel.spinTo(0.0);
        });
    };
}
