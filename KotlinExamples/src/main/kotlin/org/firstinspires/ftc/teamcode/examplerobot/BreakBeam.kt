package org.firstinspires.ftc.teamcode.examplerobot

import com.qualcomm.robotcore.hardware.DigitalChannel
import dev.frozenmilk.dairy.mercurial.ftc.Placed
import dev.frozenmilk.dairy.mercurial.ftc.devices.DeviceAdapter
import dev.frozenmilk.dairy.mercurial.messaging.SignalSource

// this demonstrates how to write an adapter for a sensor.
// I recommend against putting sensors in subsystems when possible,
// as it allows them to be shared and composed more easily.
// (hardware.digital("breakBeam") with a scope.transform would do the same job:
// this shows how to write your own, for devices Mercurial doesn't cover)
class BreakBeam(placed: Placed<DigitalChannel>) : DeviceAdapter<DigitalChannel>("breakBeam", placed) {
    // true while the beam is broken
    val broken: SignalSource<Boolean> = signalSource("broken", null)

    private var previous: Boolean? = null

    // setup runs once, on the adapter's own thread
    override fun setup() {
        device.mode = DigitalChannel.Mode.INPUT
    }

    // step runs when it's due, also on the adapter's own thread
    override fun step(now: Long): Long {
        // NOTE: break beam sensors return true when they are not broken
        val read = !device.state
        if (read != previous) {
            previous = read
            publish(broken, read)
        }
        // read again in periodMillis, while anything listens
        return sample(now)
    }
}
