package dev.frozenmilk.dairy.mercurial.ftc.log

import com.qualcomm.robotcore.robocol.TelemetryMessage
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.roundToLong
import org.firstinspires.ftc.robotcore.external.Telemetry as SdkTelemetry

/**
 * What the driver station shows: the keys you choose, as `caption : value` lines, then the most
 * recent messages. Safe to change from any thread, at any time.
 *
 * Nothing here touches the SDK's own telemetry: each message is built here and sent through the
 * opmode, every [periodMillis] when something it shows changed, and at least once a second
 * (which keeps the battery voltage on it current).
 */
class DriverStationLog internal constructor(private val link: DriverStationLink) {
    /**
     * Which end of the messages is shown first.
     */
    enum class MessageOrder { OLDEST_FIRST, NEWEST_FIRST }

    private class Line(val key: String, val caption: String)

    private val lines = CopyOnWriteArrayList<Line>()

    @Volatile
    private var changed = true

    @get:JvmName("periodMillis")
    @set:JvmName("periodMillis")
    @Volatile
    var periodMillis = 100.0

    /**
     * How many messages are shown (0 for none).
     */
    @get:JvmName("messageCapacity")
    @set:JvmName("messageCapacity")
    @Volatile
    var messageCapacity = 9
        set(value) {
            field = value
            changed = true
        }

    @get:JvmName("messageOrder")
    @set:JvmName("messageOrder")
    @Volatile
    var messageOrder = MessageOrder.OLDEST_FIRST
        set(value) {
            field = value
            changed = true
        }

    /**
     * How many decimal places numbers are shown with.
     */
    @get:JvmName("decimals")
    @set:JvmName("decimals")
    @Volatile
    var decimals = 3
        set(value) {
            field = value
            changed = true
        }

    /**
     * How lines are shown: [SdkTelemetry.DisplayFormat.HTML] lets values use HTML tags, and
     * [SdkTelemetry.DisplayFormat.MONOSPACE] lines columns up.
     */
    @get:JvmName("displayFormat")
    @set:JvmName("displayFormat")
    @Volatile
    var displayFormat = SdkTelemetry.DisplayFormat.CLASSIC
        set(value) {
            field = value
            formatChanged = true
        }

    @Volatile
    private var formatChanged = true

    /**
     * Shows each of [keys], in order after those already shown, captioned with its key.
     * A key that has nothing logged yet shows just its caption.
     */
    fun show(vararg keys: String) {
        for (key in keys) showAs(key, key)
    }

    /**
     * Shows [key], captioned [caption].
     */
    fun showAs(key: String, caption: String) {
        val _ = removeLines(key)
        lines.add(Line(key, caption))
        changed = true
    }

    /**
     * Stops showing [key].
     */
    fun hide(key: String) {
        if (removeLines(key)) changed = true
    }

    // CopyOnWriteArrayList's removeIf throws on Android 7 (the Control Hub's): its iterators can't remove
    private fun removeLines(key: String) = lines.removeAll(lines.filter { it.key == key })

    @get:JvmSynthetic
    internal val backend: LogBackend = Backend()

    private inner class Backend : LogBackend {
        private val latest = HashMap<String, Any>()
        private val messages = ArrayDeque<String>()
        private var next = Long.MIN_VALUE
        private var heartbeat = Long.MIN_VALUE
        private var dirty = true

        override fun value(record: Record) {
            latest[record.key] = record.value
            if (!dirty && lines.any { it.key == record.key }) dirty = true
        }

        override fun message(message: Message) {
            messages.addLast(message.text)
            // keep enough for the largest capacity it might be given
            while (messages.size > MAX_MESSAGES) {
                val _ = messages.removeFirst()
            }
            dirty = true
        }

        override fun step(now: Long): Long {
            if (formatChanged) {
                formatChanged = false
                link.displayFormat(displayFormat)
            }
            if (now < next) return next
            if (changed) {
                changed = false
                dirty = true
            }
            if (dirty || now >= heartbeat) send(now)
            next = now + nanos(periodMillis)
            return next
        }

        override fun close() = send(0L)

        private fun send(now: Long) {
            dirty = false
            heartbeat = now + HEARTBEAT_NANOS
            val message = TelemetryMessage()
            // keep our order: the keys are hidden, so they only need to be unique
            message.setSorted(false)
            var index = 0
            for (line in lines) {
                val value = latest[line.key]
                message.addData(key(index++), if (value === null) line.caption else "${line.caption} : ${format(value)}")
            }
            val capacity = messageCapacity.coerceIn(0, MAX_MESSAGES)
            val shown = messages.toList().takeLast(capacity)
            for (text in if (messageOrder === MessageOrder.NEWEST_FIRST) shown.asReversed() else shown) {
                message.addData(key(index++), text)
            }
            // an empty message would leave the last lines on the screen
            if (index == 0) message.addData(key(0), "")
            link.send(message)
        }

        private fun format(value: Any): String = when (value) {
            is Double -> number(value)
            is Float -> number(value.toDouble())
            is DoubleArray -> value.joinToString(", ", "[", "]") { number(it) }
            is FloatArray -> value.joinToString(", ", "[", "]") { number(it.toDouble()) }
            is BooleanArray -> value.joinToString(", ", "[", "]")
            is LongArray -> value.joinToString(", ", "[", "]")
            is Pose2d -> pose(value)
            is Array<*> -> if (value.isArrayOf<Pose2d>()) "${value.size} poses" else value.joinToString(", ", "[", "]")
            else -> value.toString()
        }

        private fun number(value: Double) = String.format(Locale.ROOT, "%.${decimals.coerceIn(0, 9)}f", value)

        private fun pose(pose: Pose2d) =
            "x ${number(pose.x)}, y ${number(pose.y)}, heading ${number(Math.toDegrees(pose.heading))}°"
    }

    private companion object {
        const val HEARTBEAT_NANOS = 1_000_000_000L
        const val MAX_MESSAGES = 64

        fun nanos(millis: Double) = (millis * 1_000_000.0).roundToLong().coerceAtLeast(1_000_000L)

        // the SDK's own scheme: a NUL hides the key, and each line's key sorts after the last
        fun key(line: Int) = "\u0000" + (0x180 + line).toChar()
    }
}

/**
 * How the log reaches the driver station: implemented by the opmode.
 */
internal interface DriverStationLink {
    /**
     * Sends [message] through the SDK, which adds the battery voltage and sends it.
     */
    fun send(message: TelemetryMessage)

    fun displayFormat(format: SdkTelemetry.DisplayFormat)
}
