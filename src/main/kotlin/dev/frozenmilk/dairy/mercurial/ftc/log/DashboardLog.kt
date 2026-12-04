package dev.frozenmilk.dairy.mercurial.ftc.log

import dev.frozenmilk.dairy.mercurial.messaging.SignalSource
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import java.util.function.BiConsumer
import java.util.function.Consumer
import kotlin.math.roundToLong

/**
 * FTC Dashboard's settings, and drawing on its field. Safe to change from any thread, at any
 * time. Without the dashboard on the robot, this does nothing.
 *
 * Every [periodMillis], the dashboard is sent the latest value of every key (so numbers can be
 * graphed), the most recent messages, and the field: each logged [Pose2d] drawn as a robot, each
 * array of poses as a line through them, then your own [layer]s.
 */
class DashboardLog internal constructor(
    bridge: DashboardBridge?,
    // subscribes to a source for draw(), on the log's reactive
    private val follow: (SignalSource<Any>, Consumer<Any>) -> Unit,
) {
    /**
     * One layer of your own drawings on the field, drawn in the order layers were made, over the
     * logged poses. Safe to use from any thread.
     */
    class Layer internal constructor(@get:JvmName("name") val name: String) {
        @Volatile
        internal var drawing: Drawing = Drawing.EMPTY

        @Volatile
        internal var removed = false

        /**
         * Replaces what this layer draws.
         */
        fun set(drawing: Drawing) {
            this.drawing = drawing
        }

        /**
         * Replaces what this layer draws with what [draw] draws.
         */
        fun draw(draw: Consumer<Field>) = set(Drawing.of(draw))

        fun remove() {
            removed = true
        }
    }

    @get:JvmName("periodMillis")
    @set:JvmName("periodMillis")
    @Volatile
    var periodMillis = 50.0

    /**
     * The coordinates logged poses and drawings use.
     */
    @get:JvmName("fieldFrame")
    @set:JvmName("fieldFrame")
    @Volatile
    var fieldFrame = FieldFrame.PEDRO

    /**
     * Whether logged poses are drawn on the field.
     */
    @get:JvmName("drawPoses")
    @set:JvmName("drawPoses")
    @Volatile
    var drawPoses = true

    /**
     * How many messages are shown.
     */
    @get:JvmName("messageCapacity")
    @set:JvmName("messageCapacity")
    @Volatile
    var messageCapacity = 9

    private val layers = CopyOnWriteArrayList<Layer>()

    /**
     * A new layer, drawing nothing until it is set.
     */
    fun layer(name: String): Layer = Layer(name).also { layers.add(it) }

    /**
     * A layer drawing [source]'s latest value with [draw]. Call it while building.
     */
    @IgnorableReturnValue
    fun <T : Any> draw(name: String, source: SignalSource<T>, draw: BiConsumer<Field, T>): Layer {
        val layer = layer(name)
        @Suppress("UNCHECKED_CAST")
        follow(source as SignalSource<Any>) { value ->
            layer.draw { draw.accept(it, value as T) }
        }
        return layer
    }

    @get:JvmSynthetic
    internal val backend: LogBackend? = bridge?.let { Backend(it) }

    private inner class Backend(private val bridge: DashboardBridge) : LogBackend {
        // latest value of every key, in the order keys were first logged
        private val latest = LinkedHashMap<String, Record>()
        private val messages = ArrayDeque<String>()
        private var next = Long.MIN_VALUE

        override fun value(record: Record) {
            latest[record.key] = record
        }

        override fun message(message: Message) {
            messages.addLast(message.text)
            while (messages.size > MAX_MESSAGES) {
                val _ = messages.removeFirst()
            }
        }

        override fun step(now: Long): Long {
            if (now < next) return next
            next = now + (periodMillis * 1_000_000.0).roundToLong().coerceAtLeast(1_000_000L)
            if (!bridge.enabled()) return next
            val values = ArrayList<Pair<String, String>>(latest.size)
            val drawings = ArrayList<Drawing>()
            var colour = 0
            for (record in latest.values) {
                values += record.key to text(record)
                if (!drawPoses) continue
                when (record.type) {
                    LogType.POSE -> drawings += Drawing.of { field ->
                        val pose = record.value as Pose2d
                        field.stroke(PALETTE[colour++ % PALETTE.size]).robot(pose.x, pose.y, pose.heading)
                    }
                    LogType.POSE_ARRAY -> drawings += Drawing.of { field ->
                        @Suppress("UNCHECKED_CAST")
                        val poses = record.value as Array<Pose2d>
                        field.stroke(PALETTE[colour++ % PALETTE.size])
                            .polyline(DoubleArray(poses.size) { poses[it].x }, DoubleArray(poses.size) { poses[it].y })
                    }
                    else -> {}
                }
            }
            // not removeIf, which throws on Android 7's CopyOnWriteArrayList
            val _ = layers.removeAll(layers.filter { it.removed })
            for (layer in layers) drawings += layer.drawing
            val lines = messages.toList().takeLast(messageCapacity.coerceIn(0, MAX_MESSAGES))
            bridge.send(DashboardBridge.Packet(values, lines, fieldFrame, drawings))
            return next
        }

        // numbers as plain text, so the dashboard can graph them
        private fun text(record: Record): String = when (val value = record.value) {
            is DoubleArray -> value.joinToString(", ", "[", "]")
            is FloatArray -> value.joinToString(", ", "[", "]")
            is BooleanArray -> value.joinToString(", ", "[", "]")
            is LongArray -> value.joinToString(", ", "[", "]")
            is Pose2d -> String.format(Locale.ROOT, "x %.2f, y %.2f, heading %.1f°", value.x, value.y, Math.toDegrees(value.heading))
            is Array<*> -> if (record.type === LogType.POSE_ARRAY) "${value.size} poses" else value.joinToString(", ", "[", "]")
            else -> value.toString()
        }
    }

    private companion object {
        const val MAX_MESSAGES = 64
        val PALETTE = arrayOf("#3F51B5", "#E91E63", "#4CAF50", "#FF9800", "#9C27B0", "#009688")
    }
}
