package dev.frozenmilk.dairy.mercurial.ftc.vision

import android.graphics.Canvas
import dev.frozenmilk.dairy.mercurial.ftc.Hardware
import dev.frozenmilk.dairy.mercurial.messaging.Promise
import dev.frozenmilk.dairy.mercurial.messaging.SignalSource
import dev.frozenmilk.dairy.mercurial.processes.BuildWindow
import dev.frozenmilk.dairy.mercurial.processes.Scope
import org.firstinspires.ftc.robotcore.external.hardware.camera.WebcamName
import org.firstinspires.ftc.robotcore.external.hardware.camera.controls.ExposureControl
import org.firstinspires.ftc.robotcore.external.hardware.camera.controls.GainControl
import org.firstinspires.ftc.robotcore.internal.camera.calibration.CameraCalibration
import org.firstinspires.ftc.vision.VisionPortal
import org.firstinspires.ftc.vision.VisionProcessor
import org.opencv.core.Mat
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.function.Consumer
import java.util.function.Function

/**
 * A webcam running a VisionPortal with your [processors] (its pipelines), owned by an adapter
 * on the camera's own host.
 *
 * The portal processes frames on its own thread, as usual. After the processors have run on
 * a frame, this adapter is woken on its host with the frame's capture time ([onFrame]):
 * read your processors' results there and publish them. Camera controls, which block,
 * also run on the host ([setExposure], [withPortal]), so they never stall anything else.
 *
 * Subclass it for your own pipelines.
 */
abstract class VisionCamera @JvmOverloads constructor(
    name: String,
    hardware: Hardware,
    cameraName: String,
    processors: List<VisionProcessor>,
    /**
     * Runs on the host before the portal is built: set the resolution, stream format and live view here.
     */
    private val configure: Consumer<VisionPortal.Builder>? = null,
    scope: Scope = BuildWindow.current().scope,
) : CameraAdapter(name, hardware, cameraName, scope) {
    private val webcam: WebcamName = hardware.map.get(WebcamName::class.java, cameraName)

    @get:JvmName("processors")
    val processors: List<VisionProcessor> = processors.toList()

    /**
     * The camera's state, checked every 100 ms.
     */
    @get:JvmName("state")
    val state: SignalSource<VisionPortal.CameraState> = signalSource("state", null)

    private var portalOrNull: VisionPortal? = null

    /**
     * Host thread only: the portal, once [setup] has built it.
     */
    @get:JvmName("portal")
    protected val portal: VisionPortal
        get() = checkNotNull(portalOrNull) { "$name's portal isn't built yet" }

    private var lastState: VisionPortal.CameraState? = null

    // frame handoff from the portal's thread: only the newest frame is handled
    @Volatile
    private var captureNanos = 0L
    private val handoffQueued = AtomicBoolean()
    private val handoff = Runnable {
        handoffQueued.set(false)
        onFrame(captureNanos)
    }

    private val tap = object : VisionProcessor {
        override fun init(width: Int, height: Int, calibration: CameraCalibration?) {}

        override fun processFrame(frame: Mat?, captureTimeNanos: Long): Any? {
            captureNanos = captureTimeNanos
            if (handoffQueued.compareAndSet(false, true)) sendWork(handoff)
            return null
        }

        override fun onDrawFrame(
            canvas: Canvas?,
            onscreenWidth: Int,
            onscreenHeight: Int,
            scaleBmpPxToCanvasPx: Float,
            scaleCanvasDensity: Float,
            userContext: Any?,
        ) {}
    }

    override fun setup() {
        val builder = VisionPortal.Builder().setCamera(webcam)
        for (processor in processors) builder.addProcessor(processor)
        // last, so it runs after every processor has seen the frame
        builder.addProcessor(tap)
        configure?.accept(builder)
        portalOrNull = builder.build()
    }

    override fun step(now: Long): Long {
        val current = portalOrNull?.cameraState
        if (current !== null && current !== lastState) {
            lastState = current
            publish(state, current)
        }
        return now + STATE_PERIOD_NANOS
    }

    /**
     * Host thread: called after the processors have run on a frame captured at [captureNanos]
     * (the runtime's clock). If the host was busy, frames in between are skipped.
     */
    protected open fun onFrame(captureNanos: Long) {}

    override fun teardown() {
        portalOrNull?.close()
        portalOrNull = null
    }

    //
    // commands: safe from any thread, run on the host
    //

    /**
     * Runs [question] with the portal on the host, for anything not covered here.
     */
    fun <R> withPortal(question: Function<VisionPortal, R>): Promise<R> = ask { question.apply(portal) }

    @IgnorableReturnValue
    fun setProcessorEnabled(processor: VisionProcessor, enabled: Boolean): Promise<Unit> =
        ask { portal.setProcessorEnabled(processor, enabled) }

    @IgnorableReturnValue
    fun stopStreaming(): Promise<Unit> = ask { portal.stopStreaming() }

    @IgnorableReturnValue
    fun resumeStreaming(): Promise<Unit> = ask { portal.resumeStreaming() }

    /**
     * Sets manual exposure and gain (a short exposure keeps frames sharp while the robot moves).
     * Completes with false if the camera isn't streaming yet.
     */
    @IgnorableReturnValue
    fun setExposure(exposureMillis: Long, gain: Int): Promise<Boolean> = ask {
        if (portal.cameraState != VisionPortal.CameraState.STREAMING) return@ask false
        val exposure = portal.getCameraControl(ExposureControl::class.java)
        if (exposure.mode != ExposureControl.Mode.Manual) {
            exposure.mode = ExposureControl.Mode.Manual
            Thread.sleep(50)
        }
        val _ = exposure.setExposure(exposureMillis, TimeUnit.MILLISECONDS)
        Thread.sleep(20)
        val _ = portal.getCameraControl(GainControl::class.java).setGain(gain)
        Thread.sleep(20)
        true
    }

    /**
     * Hands exposure back to the camera.
     */
    @IgnorableReturnValue
    fun autoExposure(): Promise<Boolean> = ask {
        if (portal.cameraState != VisionPortal.CameraState.STREAMING) return@ask false
        portal.getCameraControl(ExposureControl::class.java).mode = ExposureControl.Mode.Auto
        true
    }

    private companion object {
        const val STATE_PERIOD_NANOS = 100_000_000L
    }
}
