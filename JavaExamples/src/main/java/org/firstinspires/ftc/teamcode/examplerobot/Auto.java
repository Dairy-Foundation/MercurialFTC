package org.firstinspires.ftc.teamcode.examplerobot;

import static com.pedropathing.api.Paths.line;

import com.pedropathing.api.PoseFactory;
import com.pedropathing.math.Pose;
import com.pedropathing.paths.Path;

import dev.frozenmilk.dairy.mercurial.ftc.Program;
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

        // the auto's sequence runs on a fiber, which can block without holding anything else up
        ctx.scope().spawnTask("auto", fiber -> {
            // wait for the opmode to start
            fiber.await(ctx.started());

            if (fiber.await(r.drivetrain.follow(path1)) != FollowResult.Ok) return;
            fiber.sleep(10_000.0);
            if (fiber.await(r.drivetrain.follow(path2)) != FollowResult.Ok) return;

            // when the auto stops, switch straight into teleop, from where the robot ended up
            Pose last = r.drivetrain.pose();
            ctx.next(Teleop.teleop(last != null ? last : end));
        });
    };
}
