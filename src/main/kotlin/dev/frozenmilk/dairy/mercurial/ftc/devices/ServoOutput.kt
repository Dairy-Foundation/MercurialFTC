package dev.frozenmilk.dairy.mercurial.ftc.devices

import com.qualcomm.robotcore.hardware.Servo
import dev.frozenmilk.dairy.mercurial.ftc.Placed
import dev.frozenmilk.dairy.mercurial.messaging.Port
import dev.frozenmilk.dairy.mercurial.messaging.SignalPort
import dev.frozenmilk.dairy.mercurial.messaging.SignalSink
import dev.frozenmilk.dairy.mercurial.processes.BuildWindow
import dev.frozenmilk.dairy.mercurial.processes.Scope
import java.util.function.Consumer

/**
 * A servo. Set its position with [setPosition] from anywhere, or connect a source of positions
 * to [position]; the latest one wins. Positions only go to the hub when they change.
 */
class ServoOutput @JvmOverloads constructor(
    name: String,
    placed: Placed<Servo>,
    private val configure: Consumer<Servo>? = null,
    scope: Scope = BuildWindow.current().scope,
) : DeviceAdapter<Servo>(name, placed, scope = scope) {
    /**
     * Positions from 0 to 1. Any number of sources may be connected.
     */
    @get:JvmName("position")
    val position: SignalPort<Double> = signalPort("position", Port.Need.Optional, Port.Senders.Multiple)

    private val direct: SignalSink<Double> = signalSink()

    // owner context
    private var lastFromPort: Any? = null
    private var written = Double.NaN

    init {
        wakeOn(position)
        wakeOn(direct)
    }

    /**
     * Sets the servo's position, from 0 to 1. Safe from any thread.
     */
    fun setPosition(position: Double) = direct.send(position)

    override fun setup() {
        configure?.accept(device)
    }

    override fun step(now: Long): Long {
        val fromPort = position.query()
        var next = if (fromPort !== null && (fromPort as Any) !== lastFromPort) fromPort else null
        lastFromPort = fromPort
        direct.poll()?.let { next = it }
        next?.let {
            val clamped = it.coerceIn(0.0, 1.0)
            if (clamped != written) {
                written = clamped
                device.position = clamped
            }
        }
        return IDLE
    }
}
