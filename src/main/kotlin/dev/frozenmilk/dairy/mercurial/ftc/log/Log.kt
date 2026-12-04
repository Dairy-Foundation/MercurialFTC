package dev.frozenmilk.dairy.mercurial.ftc.log

import dev.frozenmilk.dairy.mercurial.messaging.EventSource
import dev.frozenmilk.dairy.mercurial.messaging.SignalSource
import dev.frozenmilk.dairy.mercurial.processes.Adapter
import dev.frozenmilk.dairy.mercurial.processes.BuildWindow
import dev.frozenmilk.dairy.mercurial.processes.Host
import dev.frozenmilk.dairy.mercurial.processes.Reactive
import dev.frozenmilk.dairy.mercurial.processes.Scope
import dev.frozenmilk.dairy.mercurial.processes.TimeSource
import dev.frozenmilk.sinister.util.log.Logger
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.function.Consumer
import java.util.function.Function
import kotlin.math.min

/**
 * The opmode's log: values and messages, from any process, sent on to every backend.
 *
 * - **Values**: `put(key, value)` logs a value under a key like `"Shooter/Velocity"`. A key keeps
 *   the type it was first logged with. `put(key, source)` logs every value a source publishes.
 * - **Messages**: [message] logs a line of text.
 *
 * Logging is safe from any thread, and cheap: it only records the value. A writer on a thread of
 * its own passes everything on to the backends:
 *
 * - the [driverStation], which shows the keys you choose, and recent messages;
 * - FTC Dashboard ([dashboard]), when the robot has it, which shows everything, graphs numbers,
 *   and draws poses on its field;
 * - any added with [Logging.addBackend], such as a NetworkTables server or a WPILOG file.
 */
class Log internal constructor(
    private val info: LogInfo,
    private val time: TimeSource,
    private val scope: Scope,
    host: Host,
    driverStationLink: DriverStationLink,
    dashboardBridge: DashboardBridge?,
) {
    /**
     * The driver station's settings: what it shows, and how.
     */
    @get:JvmName("driverStation")
    val driverStation = DriverStationLog(driverStationLink)

    /**
     * FTC Dashboard's settings, and drawing on its field. Does nothing without the dashboard.
     */
    @get:JvmName("dashboard")
    val dashboard = DashboardLog(dashboardBridge) { source, action -> follow(source, action) }

    /**
     * Whether messages are also written to the robot log (logcat, and the log files the driver
     * station and REV Hardware Client can download).
     */
    @get:JvmName("messagesToRobotLog")
    @set:JvmName("messagesToRobotLog")
    @Volatile
    var messagesToRobotLog = true

    private val types = ConcurrentHashMap<String, LogType>()

    // what was logged and not yet passed on: Records and Messages, in order
    private val pending = ConcurrentLinkedQueue<Any>()

    private val writer = Writer(host, scope)

    //
    // values
    //

    fun put(key: String, value: Boolean) = record(key, LogType.BOOLEAN, value)

    fun put(key: String, value: Int) = record(key, LogType.INT64, value.toLong())

    fun put(key: String, value: Long) = record(key, LogType.INT64, value)

    fun put(key: String, value: Float) = record(key, LogType.FLOAT, value)

    fun put(key: String, value: Double) = record(key, LogType.DOUBLE, value)

    fun put(key: String, value: String) = record(key, LogType.STRING, value)

    /**
     * Logs an enum constant's name, as a string.
     */
    fun put(key: String, value: Enum<*>) = record(key, LogType.STRING, value.name)

    fun put(key: String, value: BooleanArray) = record(key, LogType.BOOLEAN_ARRAY, value.copyOf())

    fun put(key: String, value: LongArray) = record(key, LogType.INT64_ARRAY, value.copyOf())

    fun put(key: String, value: FloatArray) = record(key, LogType.FLOAT_ARRAY, value.copyOf())

    fun put(key: String, value: DoubleArray) = record(key, LogType.DOUBLE_ARRAY, value.copyOf())

    fun put(key: String, value: Array<String>) = record(key, LogType.STRING_ARRAY, value.copyOf())

    fun put(key: String, value: Pose2d) = record(key, LogType.POSE, value)

    /**
     * Logs several poses as one value, such as the points along a path.
     */
    fun put(key: String, value: Array<Pose2d>) = record(key, LogType.POSE_ARRAY, value.copyOf())

    /**
     * Logs any value [put] can (boxed or not). Throws for anything else.
     */
    fun putValue(key: String, value: Any) {
        @Suppress("UNCHECKED_CAST")
        when (value) {
            is Boolean -> put(key, value)
            is Int -> put(key, value)
            is Long -> put(key, value)
            is Short -> put(key, value.toLong())
            is Byte -> put(key, value.toLong())
            is Float -> put(key, value)
            is Double -> put(key, value)
            is String -> put(key, value)
            is Enum<*> -> put(key, value)
            is BooleanArray -> put(key, value)
            is IntArray -> put(key, LongArray(value.size) { value[it].toLong() })
            is LongArray -> put(key, value)
            is FloatArray -> put(key, value)
            is DoubleArray -> put(key, value)
            is Pose2d -> put(key, value)
            is Array<*> -> when {
                value.isArrayOf<String>() -> put(key, value as Array<String>)
                value.isArrayOf<Pose2d>() -> put(key, value as Array<Pose2d>)
                else -> throw IllegalArgumentException("can't log an array of ${value.javaClass.componentType?.name} as $key")
            }
            else -> throw IllegalArgumentException(
                "can't log a ${value.javaClass.name} as $key: log a number, boolean, string, enum, array or Pose2d"
            )
        }
    }

    /**
     * Logs each value [source] publishes, turned into something loggable by [value]
     * (returning null skips one). Call it while building.
     */
    fun <T : Any> put(key: String, source: SignalSource<T>, value: Function<T, Any?>) =
        follow(source) { v -> value.apply(v)?.let { putValue(key, it) } }

    /**
     * Logs each value [source] publishes, which must be loggable. Call it while building.
     */
    fun <T : Any> put(key: String, source: SignalSource<T>) = put(key, source) { it }

    /**
     * Logs each event [source] publishes, turned into something loggable by [value]
     * (returning null skips one). Call it while building.
     */
    fun <T : Any> put(key: String, source: EventSource<T>, value: Function<T, Any?>) =
        follow(source) { v -> value.apply(v)?.let { putValue(key, it) } }

    private fun record(key: String, type: LogType, value: Any) {
        val existing = types.putIfAbsent(key, type)
        require(existing === null || existing === type) {
            "$key was first logged as ${existing!!.typeName}, so it can't be logged as ${type.typeName}"
        }
        val _ = pending.add(Record(key, type, value, time.nanos()))
    }

    //
    // messages
    //

    /**
     * Logs a line of text. Safe from any thread.
     */
    fun message(text: String) {
        val _ = pending.add(Message(text, time.nanos()))
        if (messagesToRobotLog) Logger.i(TAG, "${info.opModeName}: $text")
    }

    /**
     * Logs a message for each event [source] publishes, as [format] describes it. Call it while
     * building.
     */
    fun <T : Any> message(source: EventSource<T>, format: Function<T, String>) =
        follow(source) { message(format.apply(it)) }

    //
    // processes
    //

    // each source is followed by a reactive of its own, made in the build in progress (or a build
    // of its own): the opmode's context is built before the program, and a process can only
    // subscribe while it's being built, so one shared reactive couldn't follow what the program
    // (or anything built later) asks for

    private fun <T : Any> follow(source: SignalSource<T>, action: Consumer<T>) {
        val _ = scope.inBuild { SignalFollower(scope, source, action) }
    }

    private fun <T : Any> follow(source: EventSource<T>, action: Consumer<T>) {
        val _ = scope.inBuild { EventFollower(scope, source, action) }
    }

    /**
     * Passes [source]'s values to [action].
     */
    private class SignalFollower<T : Any>(scope: Scope, source: SignalSource<T>, action: Consumer<T>) :
        Reactive("log", scope) {
        init {
            val _ = listen(source) { action.accept(it) }
        }
    }

    /**
     * Passes [source]'s events to [action].
     */
    private class EventFollower<T : Any>(scope: Scope, source: EventSource<T>, action: Consumer<T>) :
        Reactive("log", scope) {
        init {
            val _ = listen(source) { action.accept(it) }
        }
    }

    /**
     * Passes what was logged on to the backends, on the log host.
     */
    private inner class Writer(host: Host, scope: Scope) : Adapter("log writer", host, scope) {
        private val backends = ArrayList<LogBackend>()

        override fun setup() {
            val all = ArrayList<LogBackend>()
            all += driverStation.backend
            dashboard.backend?.let { all += it }
            for (factory in Logging.factories) {
                val backend = attempt("creating a backend") { factory.create(info) } ?: continue
                all += backend
            }
            for (backend in all) if (attempt("opening $backend") { backend.open(info) } !== null) backends += backend
        }

        override fun step(now: Long): Long {
            drain()
            var next = now + MAX_DELAY_NANOS
            for (backend in backends.toList()) {
                val wanted = attempt("stepping $backend", backend) { backend.step(now) } ?: continue
                next = min(next, wanted)
            }
            return next
        }

        override fun teardown() {
            drain()
            for (backend in backends) {
                val _ = attempt("closing $backend") { backend.close() }
            }
            backends.clear()
        }

        private fun drain() {
            while (true) {
                val item = pending.poll() ?: return
                for (backend in backends.toList()) {
                    val _ = attempt("logging to $backend", backend) {
                        if (item is Record) backend.value(item) else backend.message(item as Message)
                    }
                }
            }
        }

        // a backend that throws is closed and dropped
        private inline fun <R> attempt(what: String, backend: LogBackend? = null, block: () -> R): R? = try {
            block()
        } catch (e: Exception) {
            Logger.e(TAG, "${info.opModeName}: $what failed", e)
            if (backend !== null && backends.remove(backend)) {
                try {
                    backend.close()
                } catch (_: Exception) {
                }
            }
            null
        }
    }

    private companion object {
        const val TAG = "Log"

        // what was logged is passed on at least this often
        const val MAX_DELAY_NANOS = 20_000_000L
    }
}

/**
 * Runs [block] in the build open for this scope, or in a build of its own: what it makes starts
 * with that build.
 */
internal fun <T> Scope.inBuild(block: () -> T): T =
    if (BuildWindow.currentOrNull()?.scope === this) block() else build(block)
