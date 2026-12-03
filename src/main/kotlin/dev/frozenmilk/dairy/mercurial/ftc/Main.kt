package dev.frozenmilk.dairy.mercurial.ftc

import com.qualcomm.robotcore.eventloop.opmode.MercurialOpMode
import dev.frozenmilk.dairy.mercurial.processes.Scope
import dev.frozenmilk.sinister.sdk.opmodes.SinisterRegisteredOpModes
import org.firstinspires.ftc.robotcore.internal.opmode.OpModeMeta

/**
 * The entry point for your robot code. Make a static instance of it (a Kotlin `object`, or a
 * `public static final` field in Java), and Mercurial finds it and runs it when the app starts,
 * and again after every Sloth reload.
 *
 * ```kotlin
 * object Main : UserMain {
 *     override fun main(main: Main) {
 *         main.teleop("Teleop", ::teleop)
 *         main.autonomous("Auto", ::auto)
 *     }
 * }
 * ```
 */
fun interface UserMain {
    fun main(main: Main)
}

/**
 * The code an opmode runs when it is initialised: it builds the processes the opmode needs,
 * in the opmode's own scope. Everything it builds starts when it returns,
 * and is closed when the opmode stops.
 */
fun interface Program {
    fun build(opMode: OpModeContext)
}

/**
 * What a [UserMain] uses to set the robot up. Everything registered here is undone
 * when the main scope closes, before a Sloth reload runs your mains again.
 */
class Main internal constructor(
    /**
     * The main scope: build long-lived services here (they outlive opmodes, but not reloads).
     */
    val scope: Scope,
) {
    /**
     * Registers an opmode described by [metadata], running [program] when it is initialised.
     */
    fun register(metadata: OpModeMeta, program: Program) {
        SinisterRegisteredOpModes.register(metadata) { MercurialOpMode(metadata, program) }
        val _ = scope.onClose { SinisterRegisteredOpModes.unregister(metadata) }
    }

    @JvmOverloads
    fun teleop(name: String, program: Program, group: String = OpModeMeta.DefaultGroup) =
        register(meta(name, group, OpModeMeta.Flavor.TELEOP, null), program)

    /**
     * Registers an autonomous. If [transitionTarget] names another opmode,
     * the driver station initialises that one when this stops.
     */
    @JvmOverloads
    fun autonomous(
        name: String,
        program: Program,
        group: String = OpModeMeta.DefaultGroup,
        transitionTarget: String? = null,
    ) = register(meta(name, group, OpModeMeta.Flavor.AUTONOMOUS, transitionTarget), program)

    @JvmOverloads
    fun utility(name: String, program: Program, group: String = OpModeMeta.DefaultGroup) =
        register(meta(name, group, OpModeMeta.Flavor.UTILITY, null), program)

    //
    // Kotlin forms, with the opmode's context as receiver
    //

    @JvmSynthetic
    fun teleop(name: String, group: String = OpModeMeta.DefaultGroup, program: OpModeContext.() -> Unit) =
        teleop(name, Program { it.program() }, group)

    @JvmSynthetic
    fun autonomous(
        name: String,
        group: String = OpModeMeta.DefaultGroup,
        transitionTarget: String? = null,
        program: OpModeContext.() -> Unit,
    ) = autonomous(name, Program { it.program() }, group, transitionTarget)

    @JvmSynthetic
    fun utility(name: String, group: String = OpModeMeta.DefaultGroup, program: OpModeContext.() -> Unit) =
        utility(name, Program { it.program() }, group)

    private fun meta(name: String, group: String, flavor: OpModeMeta.Flavor, transitionTarget: String?) =
        OpModeMeta.Builder()
            .setName(name)
            .setGroup(group)
            .setFlavor(flavor)
            .setTransitionTarget(transitionTarget)
            .setSource(OpModeMeta.Source.ANDROID_STUDIO)
            .build()
}
