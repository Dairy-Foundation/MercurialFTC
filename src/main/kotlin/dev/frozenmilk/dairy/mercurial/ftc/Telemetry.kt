package dev.frozenmilk.dairy.mercurial.ftc

import dev.frozenmilk.dairy.mercurial.messaging.EventSource
import dev.frozenmilk.dairy.mercurial.messaging.SignalSource
import dev.frozenmilk.dairy.mercurial.processes.Reactive
import dev.frozenmilk.dairy.mercurial.processes.Scope
import java.util.concurrent.CopyOnWriteArrayList
import java.util.function.Function
import org.firstinspires.ftc.robotcore.external.Telemetry as SdkTelemetry

/**
 * Driver station telemetry that any process can write to.
 *
 * You keep an [Item] and set its value whenever it changes, from any thread.
 * One process copies changed items to the SDK's telemetry and sends them, every [periodMillis],
 * so the SDK's telemetry (which isn't thread-safe) is only ever touched from one place.
 */
class Telemetry internal constructor(
    sdk: SdkTelemetry,
    scope: Scope,
    periodMillis: Double = 50.0,
) {
    /**
     * One line of telemetry: a caption and a value. Safe to use from any thread.
     */
    class Item internal constructor(val caption: String) {
        @Volatile
        internal var value: Any? = null

        @Volatile
        internal var dirty = true

        @Volatile
        internal var removed = false

        // flusher only
        internal var sdkItem: SdkTelemetry.Item? = null

        fun set(value: Any?) {
            this.value = value
            dirty = true
        }

        /**
         * Removes this line from the driver station.
         */
        fun remove() {
            removed = true
            dirty = true
        }
    }

    private val items = CopyOnWriteArrayList<Item>()
    private val flusher = Flusher(sdk, items, scope, periodMillis)

    /**
     * A new line, with [caption], showing nothing until it is set.
     */
    fun item(caption: String): Item = Item(caption).also { items.add(it) }

    /**
     * A line showing [source]'s latest value, transformed by [show]. Call it while building.
     */
    @IgnorableReturnValue
    fun <T : Any> show(caption: String, source: SignalSource<T>, show: Function<T, Any?>): Item =
        item(caption).also { flusher.follow(it, source, show) }

    /**
     * A line showing [source]'s latest value. Call it while building.
     */
    @IgnorableReturnValue
    fun <T : Any> show(caption: String, source: SignalSource<T>): Item = show(caption, source) { it }

    /**
     * A line showing the latest event from [source], transformed by [show]. Call it while building.
     */
    @IgnorableReturnValue
    fun <T : Any> show(caption: String, source: EventSource<T>, show: Function<T, Any?>): Item =
        item(caption).also { flusher.follow(it, source, show) }

    private class Flusher(
        private val sdk: SdkTelemetry,
        private val items: CopyOnWriteArrayList<Item>,
        scope: Scope,
        periodMillis: Double,
    ) : Reactive("telemetry", scope) {
        init {
            sdk.isAutoClear = false
            val _ = every(periodMillis) { flush() }
        }

        fun <T : Any> follow(item: Item, source: SignalSource<T>, show: Function<T, Any?>) {
            val _ = listen(source) { item.set(show.apply(it)) }
        }

        fun <T : Any> follow(item: Item, source: EventSource<T>, show: Function<T, Any?>) {
            val _ = listen(source) { item.set(show.apply(it)) }
        }

        private fun flush() {
            var changed = false
            for (item in items) {
                if (!item.dirty) continue
                item.dirty = false
                changed = true
                if (item.removed) {
                    item.sdkItem?.let { val _ = sdk.removeItem(it) }
                    item.sdkItem = null
                    val _ = items.remove(item)
                    continue
                }
                val value = item.value
                val sdkItem = item.sdkItem
                if (sdkItem === null) item.sdkItem = sdk.addData(item.caption, value)
                else {
                    val _ = sdkItem.setValue(value)
                }
            }
            if (changed) {
                val _ = sdk.update()
            }
        }
    }
}
