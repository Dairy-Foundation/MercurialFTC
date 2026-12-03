package dev.frozenmilk.dairy.mercurial.ftc.vision

import com.qualcomm.hardware.limelightvision.LLResult
import com.qualcomm.hardware.limelightvision.LLStatus
import com.qualcomm.hardware.limelightvision.Limelight3A
import dev.frozenmilk.dairy.mercurial.ftc.Hardware
import dev.frozenmilk.dairy.mercurial.messaging.Promise
import dev.frozenmilk.dairy.mercurial.messaging.SignalSource
import dev.frozenmilk.dairy.mercurial.processes.BuildWindow
import dev.frozenmilk.dairy.mercurial.processes.Scope
import java.util.function.Function
import kotlin.math.roundToLong

/**
 * A Limelight 3A, owned by an adapter on its own host, running one of its pipelines
 * (AprilTags, colour, neural networks or Python, set up in the Limelight's own interface).
 *
 * Each new result is published on [results] with when it arrived and an estimate of when its
 * frame was captured. [switchPipeline] changes pipeline at any time.
 */
class LimelightCamera @JvmOverloads constructor(
    hardware: Hardware,
    deviceName: String = "limelight",
    /**
     * The pipeline to start in.
     */
    private val initialPipeline: Int = 0,
    pollMillis: Double = 5.0,
    name: String = "limelight",
    scope: Scope = BuildWindow.current().scope,
) : CameraAdapter(name, hardware, deviceName, scope) {
    private val device: Limelight3A = hardware.map.get(Limelight3A::class.java, deviceName)
    private val pollNanos = (pollMillis * 1_000_000.0).roundToLong().coerceAtLeast(0L)

    /**
     * Every new result.
     */
    @get:JvmName("results")
    val results: SignalSource<LimelightFrame> = signalSource("results", null)

    /**
     * The Limelight's status (temperature, CPU, FPS, pipeline), every 500 ms.
     */
    @get:JvmName("deviceStatus")
    val deviceStatus: SignalSource<LLStatus> = signalSource("deviceStatus", null)

    /**
     * The pipeline last switched to.
     */
    @get:JvmName("pipeline")
    val pipeline: SignalSource<Int> = signalSource("pipeline", null)

    // host thread
    private var last: LLResult? = null
    private var sequence = 0L
    private var nextStatus = Long.MIN_VALUE

    override fun setup() {
        val _ = device.pipelineSwitch(initialPipeline)
        publish(pipeline, initialPipeline)
        device.start()
    }

    override fun step(now: Long): Long {
        val result = device.latestResult
        if (result !== null && result !== last) {
            last = result
            val received = System.nanoTime()
            val latencyMillis = result.captureLatency + result.targetingLatency + result.parseLatency
            publish(results, LimelightFrame(++sequence, result, received, received - (latencyMillis * 1_000_000.0).roundToLong()))
        }
        if (now >= nextStatus) {
            device.status?.let { publish(deviceStatus, it) }
            nextStatus = now + STATUS_PERIOD_NANOS
        }
        return now + pollNanos
    }

    override fun teardown() {
        device.stop()
    }

    /**
     * Switches to pipeline [index].
     */
    @IgnorableReturnValue
    fun switchPipeline(index: Int): Promise<Unit> = ask {
        val _ = device.pipelineSwitch(index)
        publish(pipeline, index)
    }

    /**
     * Runs [question] with the Limelight on the host, for anything not covered here
     * (sending the robot's heading for MegaTag 2, say).
     */
    fun <R> withDevice(question: Function<Limelight3A, R>): Promise<R> = ask { question.apply(device) }

    private companion object {
        const val STATUS_PERIOD_NANOS = 500_000_000L
    }
}

/**
 * One new Limelight result.
 */
class LimelightFrame internal constructor(
    @get:JvmName("sequence")
    val sequence: Long,
    @get:JvmName("result")
    val result: LLResult,
    /**
     * When it was received, on the runtime's clock.
     */
    @get:JvmName("receivedNanos")
    val receivedNanos: Long,
    /**
     * When its frame was captured, estimated from the latencies the Limelight reports.
     */
    @get:JvmName("captureNanos")
    val captureNanos: Long,
) {
    /**
     * Whether the pipeline found a target.
     */
    @get:JvmName("isValid")
    val isValid: Boolean
        get() = result.isValid

    override fun toString() = "LimelightFrame($sequence, valid $isValid)"
}
