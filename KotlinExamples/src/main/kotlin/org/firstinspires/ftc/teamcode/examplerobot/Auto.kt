package org.firstinspires.ftc.teamcode.examplerobot

import com.pedropathing.api.Paths
import com.pedropathing.api.PoseFactory
import com.pedropathing.math.Pose
import com.pedropathing.paths.Path
import dev.frozenmilk.dairy.mercurial.ftc.Program
import org.firstinspires.ftc.teamcode.examplerobot.Drivetrain.FollowResult

private val p = PoseFactory.degrees()
private val start: Pose = p.of(24.0, 24.0, 0.0)
private val end: Pose = p.of(48.0, 48.0, 90.0)
private val path1: Path = Paths.line(start, end).linear(start, end)
private val path2: Path = Paths.line(end, start).linear(end, start)

val auto = Program { ctx ->
    val r = Robot(ctx)
    r.drivetrain.setPose(start)

    // the auto's sequence runs on a fiber, which can block without holding anything else up
    ctx.scope.spawnTask("auto") { fiber ->
        // wait for the opmode to start
        fiber.await(ctx.started)

        if (fiber.await(r.drivetrain.follow(path1)) != FollowResult.Ok) return@spawnTask
        fiber.sleep(10_000.0)
        if (fiber.await(r.drivetrain.follow(path2)) != FollowResult.Ok) return@spawnTask

        // when the auto stops, switch straight into teleop, from where the robot ended up
        ctx.next(teleop(r.drivetrain.pose() ?: end))
    }
}
