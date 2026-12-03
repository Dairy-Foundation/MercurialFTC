package org.firstinspires.ftc.teamcode.examplerobot

import com.pedropathing.api.Paths
import com.pedropathing.api.PoseFactory
import com.pedropathing.math.Pose
import com.pedropathing.paths.Path
import dev.frozenmilk.dairy.mercurial.ftc.Program
import dev.frozenmilk.dairy.mercurial.pedro.PedroLogging
import org.firstinspires.ftc.teamcode.examplerobot.Drivetrain.FollowResult

private val p = PoseFactory.degrees()
private val start: Pose = p.of(24.0, 24.0, 0.0)
private val end: Pose = p.of(48.0, 48.0, 90.0)
private val path1: Path = Paths.line(start, end).linear(start, end)
private val path2: Path = Paths.line(end, start).linear(end, start)

val auto = Program { ctx ->
    val r = Robot(ctx)
    r.drivetrain.setPose(start)

    // logged poses are drawn on the dashboard's field: a path as a line, the robot as a circle
    ctx.log.put("Auto/Path 1", PedroLogging.path(path1))
    ctx.log.put("Auto/Path 2", PedroLogging.path(path2))

    // the auto's sequence runs on a fiber, which can block without holding anything else up
    ctx.scope.spawnTask("auto") { fiber ->
        // wait for the opmode to start
        fiber.await(ctx.started)

        // messages show on the driver station and the dashboard, and go to the robot log
        ctx.log.message("following path 1")
        if (fiber.await(r.drivetrain.follow(path1)) != FollowResult.Ok) return@spawnTask
        fiber.sleep(10_000.0)
        ctx.log.message("following path 2")
        if (fiber.await(r.drivetrain.follow(path2)) != FollowResult.Ok) return@spawnTask
        ctx.log.message("done")

        // when the auto stops, switch straight into teleop, from where the robot ended up
        ctx.next(teleop(r.drivetrain.pose() ?: end))
    }
}
