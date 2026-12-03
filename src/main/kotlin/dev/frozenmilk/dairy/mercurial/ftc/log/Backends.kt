package dev.frozenmilk.dairy.mercurial.ftc.log

import java.util.concurrent.CopyOnWriteArrayList

/**
 * A pose on the field: inches and radians, in the dashboard's [FieldFrame] (Pedro's by default).
 * Logged as one value, like WPILib's `Pose2d` struct.
 */
class Pose2d(
    @get:JvmName("x") val x: Double,
    @get:JvmName("y") val y: Double,
    @get:JvmName("heading") val heading: Double,
) {
    override fun toString() = "Pose2d(x=$x, y=$y, heading=$heading)"
}

/**
 * The types a value can be logged as. They match WPILOG's and NetworkTables' types, so any
 * backend can store them as they are.
 */
enum class LogType(
    /**
     * The type's name in WPILOG files and NetworkTables.
     */
    @get:JvmName("typeName") val typeName: String,
) {
    BOOLEAN("boolean"),
    INT64("int64"),
    FLOAT("float"),
    DOUBLE("double"),
    STRING("string"),
    BOOLEAN_ARRAY("boolean[]"),
    INT64_ARRAY("int64[]"),
    FLOAT_ARRAY("float[]"),
    DOUBLE_ARRAY("double[]"),
    STRING_ARRAY("string[]"),

    /**
     * A [Pose2d].
     */
    POSE("struct:Pose2d"),

    /**
     * An array of [Pose2d]s.
     */
    POSE_ARRAY("struct:Pose2d[]"),
}

/**
 * One logged value: [value] is a `Boolean`, `Long`, `Float`, `Double`, `String`, a primitive
 * array, an array of strings, a [Pose2d] or an array of [Pose2d]s, as [type] says. Records are
 * immutable (arrays are copied when logged), so backends can keep them.
 */
class Record internal constructor(
    @get:JvmName("key") val key: String,
    @get:JvmName("type") val type: LogType,
    @get:JvmName("value") val value: Any,
    /**
     * When it was logged, from the runtime's clock.
     */
    @get:JvmName("nanos") val nanos: Long,
)

/**
 * One logged text message.
 */
class Message internal constructor(
    @get:JvmName("text") val text: String,
    @get:JvmName("nanos") val nanos: Long,
)

/**
 * The log a backend is writing for.
 */
class LogInfo internal constructor(
    /**
     * The opmode's name.
     */
    @get:JvmName("opModeName") val opModeName: String,
    /**
     * When the log was opened, from the runtime's clock.
     */
    @get:JvmName("startNanos") val startNanos: Long,
)

/**
 * Somewhere logged values go: the driver station and FTC Dashboard are built in, and a
 * NetworkTables server or a WPILOG file would be backends too.
 *
 * Each opmode's log makes its own backends (see [Logging.addBackend]), and calls them only from
 * its own thread, in order: [open], then [value]s and [message]s as they are logged (in the order
 * they were logged) with a [step] after each batch, then [close]. So a backend needs no locks, and
 * can do slow work (I/O) without holding up the processes that log.
 *
 * A backend that throws is closed and dropped, and the rest carry on.
 */
interface LogBackend {
    fun open(info: LogInfo) {}

    fun value(record: Record)

    fun message(message: Message) {}

    /**
     * Runs after each batch of values and messages, and when it asked to. Returns when it next
     * needs to run (on the runtime's clock), or `Long.MAX_VALUE` if only for new values.
     */
    fun step(now: Long): Long = Long.MAX_VALUE

    /**
     * The opmode stopped: everything logged has been passed on.
     */
    fun close() {}

    /**
     * Makes a backend for each opmode, or returns null to skip one.
     */
    fun interface Factory {
        fun create(info: LogInfo): LogBackend?
    }
}

/**
 * One tunable value, as a [TunableBackend] sees it.
 */
interface TunableEntry<T : Any> {
    /**
     * Its key, like `"Shooter/kP"`.
     */
    val key: String

    /**
     * The class of its values: a boxed primitive, `String`, or an enum class.
     */
    val type: Class<T>

    val default: T

    /**
     * The current value. Safe from any thread.
     */
    fun get(): T

    /**
     * Changes the value, as when a user edits it. Safe from any thread.
     */
    fun set(value: T)

    /**
     * Calls [listener] with each new value, on the thread that set it, until the returned
     * [Runnable] is run. For backends that show the value, to keep it current.
     */
    fun listen(listener: java.util.function.Consumer<T>): Runnable
}

/**
 * Somewhere tunable values can be edited from: FTC Dashboard's configuration panel is built in,
 * and NetworkTables would be a backend too.
 */
interface TunableBackend {
    /**
     * Makes [entry] editable. Returns false if this backend can't right now (it will be asked
     * again the next time an opmode asks for the value).
     */
    fun add(entry: TunableEntry<*>): Boolean

    /**
     * [entry] is gone (the code was reloaded).
     */
    fun remove(entry: TunableEntry<*>)
}

/**
 * Where to add your own log and tunable backends.
 */
object Logging {
    @get:JvmSynthetic
    internal val factories = CopyOnWriteArrayList<LogBackend.Factory>()

    @get:JvmSynthetic
    internal val tunableBackends = CopyOnWriteArrayList<TunableBackend>()

    /**
     * Adds a backend to every opmode initialised from now on.
     */
    @JvmStatic
    fun addBackend(factory: LogBackend.Factory) {
        val _ = factories.addIfAbsent(factory)
    }

    @JvmStatic
    fun removeBackend(factory: LogBackend.Factory) {
        val _ = factories.remove(factory)
    }

    /**
     * Makes tunable values editable from [backend], from the next time each is asked for.
     */
    @JvmStatic
    fun addTunableBackend(backend: TunableBackend) {
        val _ = tunableBackends.addIfAbsent(backend)
    }

    @JvmStatic
    fun removeTunableBackend(backend: TunableBackend) {
        val _ = tunableBackends.remove(backend)
    }
}
