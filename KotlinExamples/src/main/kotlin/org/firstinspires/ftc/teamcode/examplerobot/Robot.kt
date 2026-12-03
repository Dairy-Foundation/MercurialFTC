package org.firstinspires.ftc.teamcode.examplerobot

import com.qualcomm.robotcore.hardware.DcMotor
import dev.frozenmilk.dairy.mercurial.ftc.OpModeContext
import dev.frozenmilk.dairy.mercurial.ftc.hub.DigitalInput
import dev.frozenmilk.dairy.mercurial.ftc.hub.Snapshot
import dev.frozenmilk.dairy.mercurial.messaging.SignalSource
import dev.frozenmilk.dairy.mercurial.pedro.PedroLogging
import dev.frozenmilk.dairy.mercurial.processes.Reactive

// a robot class bundles together systems, so they are reusable across different opmodes.
// it is made while the opmode's program is building: everything it creates starts when the
// program returns, and is closed when the opmode stops
class Robot(ctx: OpModeContext) {
    private val hardware = ctx.hardware

    // our follower, built from Pedro's pieces
    val drivetrain = Drivetrain(hardware)

    // the shooter's motor reads its current, so we can watch it spin up
    private val shooterMotor = hardware.motor("shooter", zeroPowerBehavior = DcMotor.ZeroPowerBehavior.FLOAT, readCurrent = true)
    val shooter = Shooter()

    val intake = Intake()

    // inputs are keys into the hub link's snapshots, which it publishes every cycle
    private val breakBeam = hardware.digital("breakBeam")
    private val snapshots = hardware.snapshots(breakBeam.hub)

    init {
        val scope = ctx.scope
        // a system publishes what it wants; connecting its sources to motor ports is what drives the motors.
        // a port takes one source, so only one system can ever drive a motor
        scope.connect(shooter.power, shooterMotor.port)
        scope.connect(intake.power, hardware.motor("intake").port)

        // the shooter aims using the drivetrain's motion states
        scope.connect(drivetrain.motionStates, shooter.motionStates)

        // a value you can tune from FTC Dashboard while the robot runs, kept between opmodes
        scope.connect(ctx.tunables.value("Shooter/distanceGain", 0.001).values, shooter.distanceGain)

        // log what's worth knowing. everything logged goes to the dashboard (where numbers can be
        // graphed, and poses are drawn on the field), and to any other log backends
        val log = ctx.log
        log.put("Drivetrain/Pose", drivetrain.motionStates) { PedroLogging.pose(it.pose()) }
        log.put("Drivetrain/Mode", drivetrain.currentMode)
        log.put("Shooter/Mode", shooter.currentMode)
        log.put("Shooter/Current", snapshots) { it.current(shooterMotor) }
        log.put("Intake/Mode", intake.currentMode)
        log.put("Battery", snapshots) { it.battery }

        // the driver station only shows what you choose
        log.driverStation.show("Drivetrain/Mode", "Shooter/Mode", "Intake/Mode", "Drivetrain/Pose")

        // the shooter and intake don't know about the break beam:
        // this links them together from outside
        Interlock(snapshots, breakBeam, shooter, intake)
    }

    // you can make several different robot classes for different purposes
    // i.e. one for testing each system independently, or for tuning just your shooter.
    // the way we structured our code means each system does not know about the others,
    // or even any sensors.
    // instead, we link systems and sensors together externally.
    // this keeps everything reusable and independent,
    // and makes it easy to recombine them in different ways,
    // substitute out data sources,
    // and to make changes to one system without needing to adjust others
}

// a reactive that runs the shooter and intake from the break beam
private class Interlock(
    snapshots: SignalSource<Snapshot>,
    beam: DigitalInput,
    shooter: Shooter,
    intake: Intake,
) : Reactive("interlock") {
    private var broken: Boolean? = null

    init {
        val _ = listen(snapshots) { snapshot ->
            // NOTE: break beam sensors read high when they are not broken
            val now = !snapshot.get(beam)
            if (now == broken) return@listen
            broken = now
            if (now) {
                // when the break beam is broken, we have stored 4 pollen in our robot,
                // so we spin up the shooter, and disable the intake to prevent over possession
                shooter.fixed(1.0)
                intake.setEnabled(false)
            } else {
                // once it's unbroken, we have shot all the pollen
                shooter.idle()
                intake.setEnabled(true)
            }
        }
    }
}
