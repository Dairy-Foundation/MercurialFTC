package org.firstinspires.ftc.teamcode.tutorials;

import dev.frozenmilk.dairy.mercurial.ftc.Program;
import dev.frozenmilk.dairy.mercurial.ftc.log.DriverStationLog;
import dev.frozenmilk.dairy.mercurial.ftc.log.Log;
import dev.frozenmilk.dairy.mercurial.ftc.log.Pose2d;
import dev.frozenmilk.dairy.mercurial.messaging.EventSource;
import dev.frozenmilk.dairy.mercurial.messaging.Port;
import dev.frozenmilk.dairy.mercurial.messaging.SignalPort;
import dev.frozenmilk.dairy.mercurial.messaging.SignalSource;
import dev.frozenmilk.dairy.mercurial.processes.Reactive;

public class LoggingAndTunables {
    // moves a point around a circle on the field.
    // its speed and radius are ports: it doesn't know they come from the dashboard
    public static class Orbiter extends Reactive {
        public final SignalPort<Double> speed = signalPort("speed", Port.Need.Optional);
        public final SignalPort<Double> radius = signalPort("radius", Port.Need.Optional);

        public final SignalSource<Pose2d> pose = signalSource("pose", null);
        public final EventSource<Integer> laps = eventSource("laps");

        private double turnsPerSecond = 0.25;
        private double size = 24.0;
        private double angle = 0.0;
        private int lap = 0;

        public Orbiter() {
            super("orbiter");
            listen(speed, value -> turnsPerSecond = value);
            listen(radius, value -> size = value);
            every(20.0, () -> {
                angle += 2 * Math.PI * turnsPerSecond * 0.02;
                if (angle >= 2 * Math.PI) {
                    angle -= 2 * Math.PI;
                    publish(laps, ++lap);
                }
                // around the middle of the field, in Pedro's coordinates (inches)
                publish(pose, new Pose2d(72 + size * Math.cos(angle), 72 + size * Math.sin(angle), angle + Math.PI / 2));
            });
        }
    }

    public static final Program program = ctx -> {
        Log log = ctx.log();
        Orbiter orbiter = new Orbiter();

        // tunable values: change them from FTC Dashboard's configuration panel while this runs.
        // they're sources, so connect them like anything else.
        // changes are kept until your code is reloaded, so they carry to the next run
        ctx.scope().connect(ctx.tunables().value("Orbiter/turnsPerSecond", 0.25).values(), orbiter.speed);
        ctx.scope().connect(ctx.tunables().value("Orbiter/radius", 24.0).values(), orbiter.radius);

        // values: everything logged goes to the dashboard (and any other log backends).
        // a logged pose is drawn on the dashboard's field
        log.put("Orbiter/Pose", orbiter.pose);
        // numbers can be graphed on the dashboard
        log.put("Orbiter/Heading", orbiter.pose, p -> Math.toDegrees(p.heading()));
        // log a value yourself, from any process or thread
        log.put("Orbiter/Status", "orbiting");

        // messages: under the lines on the driver station, on the dashboard, and in the robot log
        log.message(orbiter.laps, lap -> "lap " + lap);

        // the driver station shows only what you choose
        DriverStationLog driverStation = log.driverStation();
        driverStation.show("Orbiter/Status");
        driverStation.showAs("Orbiter/Pose", "pose");
        driverStation.decimals(1);
        driverStation.messageCapacity(5);
        driverStation.messageOrder(DriverStationLog.MessageOrder.NEWEST_FIRST);

        // drawings of your own go on top of the logged poses, on the dashboard only
        log.dashboard().layer("centre").draw(field -> field.stroke("#9E9E9E").circle(72.0, 72.0, 2.0));
    };
}
