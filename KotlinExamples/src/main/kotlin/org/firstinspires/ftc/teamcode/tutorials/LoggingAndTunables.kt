package org.firstinspires.ftc.teamcode.tutorials

import dev.frozenmilk.dairy.mercurial.ftc.Program
import dev.frozenmilk.dairy.mercurial.ftc.log.DriverStationLog
import dev.frozenmilk.dairy.mercurial.ftc.log.Pose2d
import dev.frozenmilk.dairy.mercurial.messaging.EventSource
import dev.frozenmilk.dairy.mercurial.messaging.Port
import dev.frozenmilk.dairy.mercurial.messaging.SignalPort
import dev.frozenmilk.dairy.mercurial.messaging.SignalSource
import dev.frozenmilk.dairy.mercurial.processes.Reactive
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// moves a point around a circle on the field.
// its speed and radius are ports: it doesn't know they come from the dashboard
class Orbiter : Reactive("orbiter") {
    val speed: SignalPort<Double> = signalPort("speed", Port.Need.Optional)
    val radius: SignalPort<Double> = signalPort("radius", Port.Need.Optional)

    val pose: SignalSource<Pose2d> = signalSource("pose", null)
    val laps: EventSource<Int> = eventSource("laps")

    private var turnsPerSecond = 0.25
    private var size = 24.0
    private var angle = 0.0
    private var lap = 0

    init {
        val _ = listen(speed) { turnsPerSecond = it }
        val _ = listen(radius) { size = it }
        val _ = every(20.0) {
            angle += 2 * PI * turnsPerSecond * 0.02
            if (angle >= 2 * PI) {
                angle -= 2 * PI
                publish(laps, ++lap)
            }
            // around the middle of the field, in Pedro's coordinates (inches)
            publish(pose, Pose2d(72 + size * cos(angle), 72 + size * sin(angle), angle + PI / 2))
        }
    }
}

val loggingAndTunables = Program { ctx ->
    val log = ctx.log
    val orbiter = Orbiter()

    // tunable values: change them from FTC Dashboard's configuration panel while this runs.
    // they're sources, so connect them like anything else.
    // changes are kept until your code is reloaded, so they carry to the next run
    ctx.scope.connect(ctx.tunables.value("Orbiter/turnsPerSecond", 0.25).values, orbiter.speed)
    ctx.scope.connect(ctx.tunables.value("Orbiter/radius", 24.0).values, orbiter.radius)

    // values: everything logged goes to the dashboard (and any other log backends).
    // a logged pose is drawn on the dashboard's field
    log.put("Orbiter/Pose", orbiter.pose)
    // numbers can be graphed on the dashboard
    log.put("Orbiter/Heading", orbiter.pose) { Math.toDegrees(it.heading) }
    // log a value yourself, from any process or thread
    log.put("Orbiter/Status", "orbiting")

    // messages: under the lines on the driver station, on the dashboard, and in the robot log
    log.message(orbiter.laps) { "lap $it" }

    // the driver station shows only what you choose
    log.driverStation.show("Orbiter/Status")
    log.driverStation.showAs("Orbiter/Pose", "pose")
    log.driverStation.decimals = 1
    log.driverStation.messageCapacity = 5
    log.driverStation.messageOrder = DriverStationLog.MessageOrder.NEWEST_FIRST

    // drawings of your own go on top of the logged poses, on the dashboard only
    log.dashboard.layer("centre").draw { field -> field.stroke("#9E9E9E").circle(72.0, 72.0, 2.0) }
}
