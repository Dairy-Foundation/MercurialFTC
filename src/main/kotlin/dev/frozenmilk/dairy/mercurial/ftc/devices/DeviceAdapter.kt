package dev.frozenmilk.dairy.mercurial.ftc.devices

import com.qualcomm.robotcore.hardware.HardwareDevice
import dev.frozenmilk.dairy.mercurial.ftc.Placed
import dev.frozenmilk.dairy.mercurial.messaging.Source
import dev.frozenmilk.dairy.mercurial.processes.Adapter
import dev.frozenmilk.dairy.mercurial.processes.BuildWindow
import dev.frozenmilk.dairy.mercurial.processes.Scope

/**
 * An adapter for one SDK device, on the host [dev.frozenmilk.dairy.mercurial.ftc.Hardware] placed it on.
 *
 * Only touch [device] from [setup], [step] and [teardown] (and work sent with [sendWork] or [ask]),
 * which all run on the host's thread.
 *
 * Most devices only need reading while something listens: [isListened] is true while any of this
 * adapter's sources has a subscriber, and [sample] gives the deadline for the next read.
 */
abstract class DeviceAdapter<D : HardwareDevice> @JvmOverloads constructor(
    name: String,
    placed: Placed<D>,
    /**
     * How often to read the device while something listens.
     */
    @get:JvmName("periodMillis")
    val periodMillis: Double = 5.0,
    scope: Scope = BuildWindow.current().scope,
) : Adapter(name, placed.host, scope) {
    /**
     * The SDK device. Only touch it on the host's thread.
     */
    @get:JvmName("device")
    protected val device: D = placed.device

    private val periodNanos = (periodMillis * 1_000_000.0).toLong().coerceAtLeast(0L)

    // owner context
    private var listenedSources = 0

    /**
     * Owner context only. Whether any of this adapter's sources has a subscriber.
     */
    protected val isListened: Boolean
        get() = listenedSources > 0

    /**
     * Owner context only. The deadline for the next read after one at [now],
     * or [IDLE] if nothing listens.
     */
    protected fun sample(now: Long): Long = if (isListened) now + periodNanos else IDLE

    override fun onFirstSubscriber(source: Source<*>) {
        listenedSources++
    }

    override fun onLastSubscriber(source: Source<*>) {
        listenedSources--
    }
}
