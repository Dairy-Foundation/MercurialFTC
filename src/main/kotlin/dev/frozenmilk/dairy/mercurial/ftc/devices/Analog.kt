package dev.frozenmilk.dairy.mercurial.ftc.devices

import com.qualcomm.robotcore.hardware.AnalogInput
import dev.frozenmilk.dairy.mercurial.ftc.Placed
import dev.frozenmilk.dairy.mercurial.messaging.SignalSource
import dev.frozenmilk.dairy.mercurial.processes.BuildWindow
import dev.frozenmilk.dairy.mercurial.processes.Scope

/**
 * An analog input. While something subscribes to [voltage], it is read every [periodMillis].
 */
class Analog @JvmOverloads constructor(
    name: String,
    placed: Placed<AnalogInput>,
    periodMillis: Double = 5.0,
    scope: Scope = BuildWindow.current().scope,
) : DeviceAdapter<AnalogInput>(name, placed, periodMillis, scope) {
    /**
     * The input's voltage.
     */
    @get:JvmName("voltage")
    val voltage: SignalSource<Double> = signalSource("voltage", null)

    override fun step(now: Long): Long {
        if (isListened) publish(voltage, device.voltage)
        return sample(now)
    }
}
