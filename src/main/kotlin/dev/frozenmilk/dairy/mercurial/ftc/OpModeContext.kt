package dev.frozenmilk.dairy.mercurial.ftc

import dev.frozenmilk.dairy.mercurial.ftc.log.Log
import dev.frozenmilk.dairy.mercurial.ftc.log.Tunables
import dev.frozenmilk.dairy.mercurial.messaging.EventSource
import dev.frozenmilk.dairy.mercurial.messaging.Handler
import dev.frozenmilk.dairy.mercurial.messaging.Promise
import dev.frozenmilk.dairy.mercurial.messaging.SignalSource
import dev.frozenmilk.dairy.mercurial.processes.Reactive
import dev.frozenmilk.dairy.mercurial.processes.Scope
import org.firstinspires.ftc.robotcore.internal.opmode.OpModeMeta

/**
 * Where an opmode is in its life.
 */
enum class OpModeState {
    /**
     * Initialised, waiting for start.
     */
    INIT,

    /**
     * Started.
     */
    LOOP,

    /**
     * Stopped: everything in the opmode's scope is about to be closed.
     */
    STOP,
}

/**
 * Everything a [Program] gets to build an opmode with.
 */
class OpModeContext internal constructor(
    @get:JvmName("metadata")
    val metadata: OpModeMeta,
    /**
     * The opmode's scope. The program builds into it, and it is closed when the opmode stops.
     */
    @get:JvmName("scope")
    val scope: Scope,
    @get:JvmName("hardware")
    val hardware: Hardware,
    /**
     * The opmode's log: values and messages, for the driver station, FTC Dashboard and any other
     * backends.
     */
    @get:JvmName("log")
    val log: Log,
    /**
     * Values you can change while the robot runs, from FTC Dashboard and any other backends.
     */
    @get:JvmName("tunables")
    val tunables: Tunables,
    /**
     * One event per gamepad update from the driver station, with both gamepads.
     */
    @get:JvmName("gamepads")
    val gamepads: EventSource<GamepadUpdate>,
    /**
     * The opmode's state: [OpModeState.INIT] at first, then [OpModeState.LOOP], then [OpModeState.STOP].
     */
    @get:JvmName("state")
    val state: SignalSource<OpModeState>,
    /**
     * Completes when the opmode starts. A fiber can `await` it in place of `waitForStart()`.
     */
    @get:JvmName("started")
    val started: Promise<Unit>,
) {
    @Volatile
    @get:JvmSynthetic
    internal var nextProgram: Program? = null
        private set

    /**
     * Makes [program] the next phase of this opmode: when this one stops after running,
     * the same opmode is initialised again running [program]. An auto can hand over to its teleop
     * this way, passing it whatever it needs (the robot's last pose, say). Safe from any thread.
     */
    fun next(program: Program) {
        nextProgram = program
    }

    /**
     * [next], for Kotlin.
     */
    @JvmSynthetic
    fun next(program: OpModeContext.() -> Unit) = next(Program { it.program() })

    /**
     * Driver bindings: runs [handler] for every gamepad update while the opmode is running,
     * on a reactive of its own. Keep driver inputs here, and have the handler call subsystems'
     * commands, so subsystems never depend on how they are driven.
     *
     * Call it while the program is building.
     */
    @JvmOverloads
    @IgnorableReturnValue
    fun bindings(name: String = "bindings", handler: Handler<GamepadUpdate>): Reactive =
        Bindings(name, scope, state, gamepads, handler)
}

/**
 * Passes gamepad updates to its handler only while the opmode is running.
 */
internal class Bindings(
    name: String,
    scope: Scope,
    state: SignalSource<OpModeState>,
    gamepads: EventSource<GamepadUpdate>,
    handler: Handler<GamepadUpdate>,
) : Reactive(name, scope) {
    private var running = false

    init {
        val _ = listen(state) { running = it === OpModeState.LOOP }
        val _ = listen(gamepads) { if (running) handler.handle(it) }
    }
}
