package dev.frozenmilk.dairy.mercurial.ftc.devices

import com.qualcomm.robotcore.hardware.DigitalChannel
import dev.frozenmilk.dairy.mercurial.ftc.Placed
import dev.frozenmilk.dairy.mercurial.messaging.SignalSource
import dev.frozenmilk.dairy.mercurial.processes.BuildWindow
import dev.frozenmilk.dairy.mercurial.processes.Scope

/**
 * A digital input. While something subscribes to [state], it is read every [periodMillis],
 * and published when it changes.
 */
class Digital @JvmOverloads constructor(
    name: String,
    placed: Placed<DigitalChannel>,
    periodMillis: Double = 5.0,
    scope: Scope = BuildWindow.current().scope,
) : DeviceAdapter<DigitalChannel>(name, placed, periodMillis, scope) {
    /**
     * The channel's state: true when high.
     */
    @get:JvmName("state")
    val state: SignalSource<Boolean> = signalSource("state", null)

    // owner context
    private var last: Boolean? = null

    override fun setup() {
        device.mode = DigitalChannel.Mode.INPUT
    }

    override fun step(now: Long): Long {
        if (isListened) {
            val read = device.state
            if (read != last) {
                last = read
                publish(state, read)
            }
        } else {
            // read again for whoever subscribes next
            last = null
        }
        return sample(now)
    }
}
