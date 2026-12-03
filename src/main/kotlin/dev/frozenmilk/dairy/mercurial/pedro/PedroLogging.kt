package dev.frozenmilk.dairy.mercurial.pedro

import com.pedropathing.math.Pose
import com.pedropathing.paths.Path
import dev.frozenmilk.dairy.mercurial.ftc.log.Field
import dev.frozenmilk.dairy.mercurial.ftc.log.Pose2d

/**
 * Logs and draws Pedro Pathing's poses and paths, in Pedro's coordinates (the dashboard's
 * default [dev.frozenmilk.dairy.mercurial.ftc.log.FieldFrame.PEDRO]).
 *
 * ```kotlin
 * ctx.log.put("Drivetrain/Pose", drivetrain.motionStates) { PedroLogging.pose(it.pose()) }
 * ctx.log.put("Auto/Path", PedroLogging.path(path))
 * ```
 */
object PedroLogging {
    /**
     * [pose], to log.
     */
    @JvmStatic
    fun pose(pose: Pose) = Pose2d(pose.x(), pose.y(), pose.heading())

    /**
     * [samples] points along [path]'s curve, to log (the dashboard draws them as a line).
     * Headings point along the curve.
     */
    @JvmStatic
    @JvmOverloads
    fun path(path: Path, samples: Int = 50): Array<Pose2d> {
        val n = samples.coerceAtLeast(2)
        val points = Array(n) { path.curve.get(it / (n - 1).toDouble()) }
        return Array(n) { i ->
            val from = points[if (i == n - 1) i - 1 else i]
            val to = points[if (i == n - 1) i else i + 1]
            Pose2d(points[i].x(), points[i].y(), Math.atan2(to.y() - from.y(), to.x() - from.x()))
        }
    }

    /**
     * Draws the robot at [pose], as a circle of [radius] inches with a line to its front.
     */
    @JvmStatic
    @JvmOverloads
    @IgnorableReturnValue
    fun robot(field: Field, pose: Pose, radius: Double = 9.0): Field = field.robot(pose.x(), pose.y(), pose.heading(), radius)

    /**
     * Draws [path]'s curve, as a line through [samples] points along it.
     */
    @JvmStatic
    @JvmOverloads
    @IgnorableReturnValue
    fun path(field: Field, path: Path, samples: Int = 50): Field {
        val poses = path(path, samples)
        return field.polyline(DoubleArray(poses.size) { poses[it].x }, DoubleArray(poses.size) { poses[it].y })
    }
}
