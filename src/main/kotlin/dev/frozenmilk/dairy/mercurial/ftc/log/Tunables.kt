package dev.frozenmilk.dairy.mercurial.ftc.log

import dev.frozenmilk.dairy.mercurial.messaging.SignalSource
import dev.frozenmilk.dairy.mercurial.processes.Reactive
import dev.frozenmilk.dairy.mercurial.processes.Scope
import java.util.concurrent.CopyOnWriteArrayList
import java.util.function.Consumer

/**
 * Values you can change while the robot runs: from FTC Dashboard's configuration panel, and
 * from any backend added with [Logging.addTunableBackend].
 *
 * ```kotlin
 * val gain = ctx.tunables.value("Shooter/distanceGain", 0.001)
 * ctx.scope.connect(gain.values, shooter.distanceGain)
 * ```
 *
 * Every opmode that asks for the same key shares one value, and changes last until your code is
 * reloaded, so tuned values carry from one run to the next. Each value is also logged, under
 * `Tunables/` and its key, whenever it changes.
 */
class Tunables internal constructor(
    private val registry: TunableRegistry,
    private val scope: Scope,
    private val log: Log,
) {
    /**
     * The value for [key] (like `"Shooter/kP"`), starting at [default]. It can be a boolean, a
     * number, a string or an enum. Call it while building.
     */
    fun <T : Any> value(key: String, default: T): Tunable<T> {
        val cell = registry.cell(key, default)
        return Tunable(cell, scope.inBuild { Publisher(cell) }.source)
    }

    /**
     * Publishes one tunable's changes in this opmode, and logs them. Each is made in the build in
     * progress (or a build of its own), as the opmode's context is built before the program.
     */
    private inner class Publisher<T : Any>(cell: TunableCell<T>) : Reactive("tunable ${cell.key}", scope) {
        val source: SignalSource<T> = signalSource(cell.key, cell.get())

        init {
            log.putValue(LOG_PREFIX + cell.key, cell.get())
            val stop = cell.listen { value ->
                sendWork { publish(source, value) }
                log.putValue(LOG_PREFIX + cell.key, value)
            }
            val _ = scope.onClose(stop)
        }
    }

    private companion object {
        const val LOG_PREFIX = "Tunables/"
    }
}

/**
 * One tunable value, in one opmode.
 */
class Tunable<T : Any> internal constructor(
    private val cell: TunableCell<T>,
    /**
     * The value, and every change to it.
     */
    @get:JvmName("values") val values: SignalSource<T>,
) {
    @get:JvmName("key")
    val key: String get() = cell.key

    /**
     * The current value. Safe from any thread.
     */
    fun get(): T = cell.get()

    /**
     * Changes the value, as if it was changed from the dashboard. Safe from any thread.
     */
    fun set(value: T) = cell.set(value)

    override fun toString() = "$key = ${get()}"
}

/**
 * One tunable value, shared by every opmode that asks for it.
 */
internal class TunableCell<T : Any>(
    override val key: String,
    override val type: Class<T>,
    override val default: T,
) : TunableEntry<T> {
    @Volatile
    private var value: T = default

    private val listeners = CopyOnWriteArrayList<Consumer<T>>()

    // the backends showing it: guarded by the registry
    val shownBy = HashSet<TunableBackend>()

    override fun get(): T = value

    override fun set(value: T) {
        require(type.isInstance(value)) { "$key holds ${type.simpleName}, not ${value.javaClass.simpleName}" }
        this.value = value
        for (listener in listeners) listener.accept(value)
    }

    override fun listen(listener: Consumer<T>): Runnable {
        listeners.add(listener)
        return Runnable { val _ = listeners.remove(listener) }
    }

    override fun toString() = "$key = $value"

    companion object {
        private val SUPPORTED: Set<Class<*>> = setOf(
            // boxed, as values are stored
            Boolean::class.javaObjectType,
            Int::class.javaObjectType,
            Long::class.javaObjectType,
            Float::class.javaObjectType,
            Double::class.javaObjectType,
            String::class.java,
        )

        /**
         * The class a value is stored as: its class, or its enum's class.
         */
        @Suppress("UNCHECKED_CAST")
        fun <T : Any> typeOf(value: T): Class<T> =
            ((value as? Enum<*>)?.declaringJavaClass ?: value.javaClass) as Class<T>

        fun check(type: Class<*>) = require(type in SUPPORTED || type.isEnum) {
            "tunable values can be booleans, numbers, strings or enums, not ${type.name}"
        }
    }
}

/**
 * Every tunable value, from when it's first asked for until the main scope closes (a reload).
 */
internal class TunableRegistry(private val builtIn: TunableBackend?) {
    private val cells = LinkedHashMap<String, TunableCell<*>>()

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> cell(key: String, default: T): TunableCell<T> = synchronized(this) {
        val type = TunableCell.typeOf(default)
        TunableCell.check(type)
        val cell = cells[key]?.let { existing ->
            require(existing.type == type) {
                "$key is already a ${existing.type.simpleName}, so it can't be a ${type.simpleName}"
            }
            existing as TunableCell<T>
        } ?: TunableCell(key, type, default).also { cells[key] = it }
        // a backend may not have been ready last time, or may be new
        for (backend in backends()) {
            if (backend !in cell.shownBy && backend.add(cell)) {
                val _ = cell.shownBy.add(backend)
            }
        }
        cell
    }

    fun clear() {
        val all = synchronized(this) {
            val all = cells.values.toList()
            cells.clear()
            all
        }
        for (cell in all) for (backend in cell.shownBy) backend.remove(cell)
    }

    private fun backends(): List<TunableBackend> = listOfNotNull(builtIn) + Logging.tunableBackends
}
