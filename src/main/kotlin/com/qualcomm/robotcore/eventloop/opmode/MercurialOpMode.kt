package com.qualcomm.robotcore.eventloop.opmode

import com.qualcomm.robotcore.hardware.Gamepad
import com.qualcomm.robotcore.robocol.Command
import com.qualcomm.robotcore.robocol.TelemetryMessage
import dev.frozenmilk.dairy.mercurial.ftc.Diagnostics
import dev.frozenmilk.dairy.mercurial.ftc.GamepadData
import dev.frozenmilk.dairy.mercurial.ftc.GamepadDelta
import dev.frozenmilk.dairy.mercurial.ftc.GamepadUpdate
import dev.frozenmilk.dairy.mercurial.ftc.Hardware
import dev.frozenmilk.dairy.mercurial.ftc.MercurialFTC
import dev.frozenmilk.dairy.mercurial.ftc.OpModeContext
import dev.frozenmilk.dairy.mercurial.ftc.OpModeState
import dev.frozenmilk.dairy.mercurial.ftc.Program
import dev.frozenmilk.dairy.mercurial.ftc.log.DashboardBridge
import dev.frozenmilk.dairy.mercurial.ftc.log.DriverStationLink
import dev.frozenmilk.dairy.mercurial.ftc.log.Log
import dev.frozenmilk.dairy.mercurial.ftc.log.LogInfo
import dev.frozenmilk.dairy.mercurial.ftc.log.Tunables
import dev.frozenmilk.dairy.mercurial.messaging.EventSource
import dev.frozenmilk.dairy.mercurial.messaging.Promise
import dev.frozenmilk.dairy.mercurial.messaging.SignalSource
import dev.frozenmilk.dairy.mercurial.processes.Reactive
import dev.frozenmilk.dairy.mercurial.processes.Scope
import dev.frozenmilk.sinister.sdk.opmodes.SinisterRegisteredOpModes
import dev.frozenmilk.sinister.util.log.Logger
import org.firstinspires.ftc.robotcore.internal.network.NetworkConnectionHandler
import org.firstinspires.ftc.robotcore.internal.network.RobotCoreCommandList
import org.firstinspires.ftc.robotcore.internal.opmode.OpModeMeta
import org.firstinspires.ftc.robotcore.external.Telemetry as SdkTelemetry

/**
 * Runs a [Program] as an SDK opmode.
 *
 * On init it opens a scope for the opmode (a child of the main scope), builds the program into it,
 * and everything the program built starts. Its own thread then only waits: for start
 * (publishing [OpModeState.LOOP]) and for stop (publishing [OpModeState.STOP]),
 * then closes the scope, which stops every process and adapter the program made.
 *
 * Gamepad data arrives on the SDK's thread and is published as [GamepadUpdate]s.
 *
 * If the program set a next phase with [OpModeContext.next] and the opmode ran,
 * the same opmode is re-registered with that program and initialised again.
 */
class MercurialOpMode @JvmOverloads constructor(
    val metadata: OpModeMeta,
    val program: Program,
    private val original: Program = program,
    private val phase: Int = 0,
) : LinearOpMode() {
    private companion object {
        val TAG: String = MercurialOpMode::class.java.simpleName

        /**
         * How long stopping waits for the opmode's processes to exit.
         */
        const val CLOSE_TIMEOUT_MILLIS = 500L
    }

    @Volatile
    private var bridge: Bridge? = null

    // guarded by this
    private var previous1 = GamepadData()
    private var previous2 = GamepadData()

    override fun newGamepadDataAvailable(latestGamepad1Data: Gamepad, latestGamepad2Data: Gamepad) {
        super.newGamepadDataAvailable(latestGamepad1Data, latestGamepad2Data)
        val bridge = bridge ?: return
        synchronized(this) {
            val data1 = GamepadData(gamepad1)
            val data2 = GamepadData(gamepad2)
            bridge.gamepads(
                GamepadUpdate(
                    GamepadDelta(latestGamepad1Data.type, previous1, data1),
                    GamepadDelta(latestGamepad2Data.type, previous2, data2),
                )
            )
            previous1 = data1
            previous2 = data2
        }
    }

    override fun runOpMode() {
        Diagnostics.opModeInitialised()
        val scope = MercurialFTC.mainScope.child(metadata.name)
        var next: Program? = null
        try {
            val context = scope.build {
                val bridge = Bridge(scope)
                this.bridge = bridge
                val hardware = Hardware(hardwareMap, MercurialFTC.hosts, bridge.state, MercurialFTC.runtime.time)
                // the SDK reads voltage sensors to show the battery: answer from the hub links instead
                val _ = scope.onClose(hardware.cacheVoltageSensors())
                val log = Log(
                    LogInfo(metadata.name, MercurialFTC.runtime.time.nanos()),
                    MercurialFTC.runtime.time,
                    scope,
                    MercurialFTC.hosts.log,
                    DriverStation(),
                    DashboardBridge.instance,
                )
                OpModeContext(
                    metadata,
                    scope,
                    hardware,
                    log,
                    Tunables(MercurialFTC.tunables, scope, log),
                    bridge.gamepadUpdates,
                    bridge.state,
                    bridge.startedPromise,
                )
            }
            scope.build { program.build(context) }

            waitForStart()
            if (!isStopRequested) {
                bridge?.publishState(OpModeState.LOOP)
                while (opModeIsActive()) sleep(20)
                next = context.nextProgram
            }
        } finally {
            // publish STOP before closing: a kill is applied before queued work, so wait for it to go out
            bridge?.let { awaitBriefly(it.publishState(OpModeState.STOP)) }
            bridge = null
            val stragglers = scope.close(CLOSE_TIMEOUT_MILLIS)
            if (stragglers.isNotEmpty()) Logger.w(TAG, "${metadata.name}: still alive after stopping: $stragglers")
            transition(next)
        }
    }

    private fun awaitBriefly(promise: Promise<*>) {
        val deadline = System.nanoTime() + 50_000_000L
        try {
            while (!promise.isDone && System.nanoTime() < deadline) Thread.sleep(1)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    /**
     * Registers what the opmode runs next time: the next phase if there is one,
     * otherwise the original program if this was a later phase.
     */
    private fun transition(next: Program?) {
        if (next === null && phase == 0) return
        SinisterRegisteredOpModes.unregister(metadata)
        if (next === null) {
            Logger.d(TAG, "${metadata.name}: phase $phase ended, restoring the original program")
            SinisterRegisteredOpModes.register(metadata) { MercurialOpMode(metadata, original) }
            return
        }
        Logger.d(TAG, "${metadata.name}: moving to phase ${phase + 1}")
        SinisterRegisteredOpModes.register(metadata) { MercurialOpMode(metadata, next, original, phase + 1) }
        MercurialFTC.opModeManager?.initOpMode(metadata.name)
    }

    /**
     * Sends to the driver station the way the SDK's own telemetry does, without using it: through the opmode,
     * which adds the battery voltage (from the cached voltage sensors) and sends the message.
     * Display formats are a driver station command.
     */
    private inner class DriverStation : DriverStationLink {
        override fun send(message: TelemetryMessage) = internalUpdateTelemetryNow(message)

        override fun displayFormat(format: SdkTelemetry.DisplayFormat) =
            NetworkConnectionHandler.getInstance().sendCommand(
                Command(RobotCoreCommandList.CMD_SET_TELEMETRY_DISPLAY_FORMAT, format.toString())
            )
    }

    /**
     * Owns the opmode's state and gamepad sources, publishing what the SDK's threads hand it.
     */
    private class Bridge(scope: Scope) : Reactive("opmode", scope) {
        val gamepadUpdates: EventSource<GamepadUpdate> = eventSource("gamepads")
        val state: SignalSource<OpModeState> = signalSource("state", OpModeState.INIT)
        val startedPromise = Promise<Unit>()

        fun gamepads(update: GamepadUpdate) = sendWork { publish(gamepadUpdates, update) }

        @IgnorableReturnValue
        fun publishState(state: OpModeState): Promise<Unit> = ask {
            publish(this.state, state)
            if (state === OpModeState.LOOP) {
                val _ = startedPromise.complete(Unit)
            }
        }
    }
}
