package dev.frozenmilk.dairy.mercurial.ftc.log

import com.acmerobotics.dashboard.FtcDashboard
import com.acmerobotics.dashboard.canvas.Canvas
import com.acmerobotics.dashboard.config.ValueProvider
import com.acmerobotics.dashboard.telemetry.TelemetryPacket
import kotlin.math.PI

/**
 * What logging needs from FTC Dashboard. FTC Dashboard is optional: [instance] is only set when
 * it is on the classpath, and nothing else refers to its classes, so MercurialFTC works without it.
 *
 * It's also the built-in [TunableBackend]: tunable values show in the configuration panel.
 */
internal interface DashboardBridge : TunableBackend {
    /**
     * Whether the dashboard is running and enabled now.
     */
    fun enabled(): Boolean

    fun send(packet: Packet)

    /**
     * One update: values, message lines, and drawings on the field.
     */
    class Packet(
        val values: List<Pair<String, String>>,
        val messages: List<String>,
        val frame: FieldFrame,
        val drawings: List<Drawing>,
    )

    companion object {
        @get:JvmSynthetic
        internal val instance: DashboardBridge? by lazy {
            try {
                Class.forName("com.acmerobotics.dashboard.FtcDashboard")
                FtcDashboardBridge()
            } catch (_: Throwable) {
                null
            }
        }

        /**
         * A tunable's category and name in the configuration panel: `"Shooter/kP"` is `kP` in
         * `Shooter`, and a key without a `/` is in `Tunables`.
         */
        fun configName(key: String): Pair<String, String> {
            val slash = key.lastIndexOf('/')
            return if (slash < 0) "Tunables" to key else key.substring(0, slash) to key.substring(slash + 1)
        }
    }
}

private class FtcDashboardBridge : DashboardBridge {
    private fun dashboard(): FtcDashboard? = FtcDashboard.getInstance()

    override fun enabled() = dashboard()?.isEnabled == true

    override fun send(packet: DashboardBridge.Packet) {
        val dashboard = dashboard() ?: return
        val out = TelemetryPacket()
        for ((key, value) in packet.values) out.put(key, value)
        for (line in packet.messages) out.addLine(line)
        val canvas = out.fieldOverlay()
        if (packet.frame === FieldFrame.PEDRO) {
            // Pedro's frame to the FTC standard frame the dashboard draws in:
            // (x, y) -> (y - 72, 72 - x), as Pedro's own FTCCoordinates converts poses
            canvas.setTranslation(-72.0, 72.0)
            canvas.setRotation(-PI / 2)
        }
        for (drawing in packet.drawings) for (op in drawing.ops) draw(canvas, op)
        dashboard.sendTelemetryPacket(out)
    }

    private fun draw(canvas: Canvas, op: FieldOp) {
        val _ = when (op) {
            is FieldOp.Stroke -> canvas.setStroke(op.color)
            is FieldOp.Fill -> canvas.setFill(op.color)
            is FieldOp.StrokeWidth -> canvas.setStrokeWidth(op.width)
            is FieldOp.Alpha -> canvas.setAlpha(op.alpha)
            is FieldOp.Circle ->
                if (op.filled) canvas.fillCircle(op.x, op.y, op.radius) else canvas.strokeCircle(op.x, op.y, op.radius)
            is FieldOp.Line -> canvas.strokeLine(op.x1, op.y1, op.x2, op.y2)
            is FieldOp.Points -> when (op.shape) {
                FieldOp.Shape.POLYLINE -> canvas.strokePolyline(op.xs, op.ys)
                FieldOp.Shape.POLYGON -> canvas.strokePolygon(op.xs, op.ys)
                FieldOp.Shape.FILLED_POLYGON -> canvas.fillPolygon(op.xs, op.ys)
            }
            is FieldOp.Rect ->
                if (op.filled) canvas.fillRect(op.x, op.y, op.width, op.height)
                else canvas.strokeRect(op.x, op.y, op.width, op.height)
            is FieldOp.Text -> canvas.fillText(op.text, op.x, op.y, op.font, op.theta, false)
        }
    }

    override fun add(entry: TunableEntry<*>): Boolean {
        val dashboard = dashboard() ?: return false
        val (category, name) = DashboardBridge.configName(entry.key)
        dashboard.addConfigVariable(category, name, provider(entry))
        return true
    }

    private fun <T : Any> provider(entry: TunableEntry<T>) = object : ValueProvider<T> {
        override fun get(): T = entry.get()

        override fun set(value: T) = entry.set(value)
    }

    override fun remove(entry: TunableEntry<*>) {
        val (category, name) = DashboardBridge.configName(entry.key)
        dashboard()?.removeConfigVariable(category, name)
    }
}
