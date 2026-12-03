package org.firstinspires.ftc.teamcode.examplerobot;

import static com.pedropathing.api.Paths.line;

import com.pedropathing.api.PoseFactory;
import com.pedropathing.math.Pose;
import com.pedropathing.paths.Path;

import dev.frozenmilk.dairy.mercurial.ftc.Program;
import dev.frozenmilk.dairy.mercurial.pedro.PedroLogging;
import org.firstinspires.ftc.teamcode.examplerobot.Drivetrain.FollowResult;

public class Auto {
    private static final PoseFactory p = PoseFactory.degrees();
    private static final Pose start = p.of(24.0, 24.0, 0.0);
    private static final Pose end = p.of(48.0, 48.0, 90.0);
    private static final Path path1 = line(start, end).linear(start, end);
    private static final Path path2 = line(end, start).linear(end, start);

    public static final Program auto = ctx -> {
        Robot r = new Robot(ctx);
        r.drivetrain.setPose(start);

        // logged poses are drawn on the dashboard's field: a path as a line, the robot as a circle
        ctx.log().put("Auto/Path 1", PedroLogging.path(path1));
        ctx.log().put("Auto/Path 2", PedroLogging.path(path2));

        // the auto's sequence runs on a fiber, which can block without holding anything else up
        ctx.scope().spawnTask("auto", fiber -> {
            // wait for the opmode to start
            fiber.await(ctx.started());

            // messages show on the driver station and the dashboard, and go to the robot log
            ctx.log().message("following path 1");
            if (fiber.await(r.drivetrain.follow(path1)) != FollowResult.Ok) return;
            fiber.sleep(10_000.0);
            ctx.log().message("following path 2");
            if (fiber.await(r.drivetrain.follow(path2)) != FollowResult.Ok) return;
            ctx.log().message("done");

            // when the auto stops, switch straight into teleop, from where the robot ended up
            Pose last = r.drivetrain.pose();
            ctx.next(Teleop.teleop(last != null ? last : end));
        });
    };
}
