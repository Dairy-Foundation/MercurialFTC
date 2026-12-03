package org.firstinspires.ftc.teamcode.examplerobot;

import com.qualcomm.robotcore.hardware.DigitalChannel;

import dev.frozenmilk.dairy.mercurial.ftc.Placed;
import dev.frozenmilk.dairy.mercurial.ftc.devices.DeviceAdapter;
import dev.frozenmilk.dairy.mercurial.messaging.SignalSource;

// this demonstrates how to write an adapter for a sensor.
// I recommend against putting sensors in subsystems when possible,
// as it allows them to be shared and composed more easily.
// (hardware.digital("breakBeam") with a scope.transform would do the same job:
// this shows how to write your own, for devices Mercurial doesn't cover)
public class BreakBeam extends DeviceAdapter<DigitalChannel> {
    // true while the beam is broken
    public final SignalSource<Boolean> broken = signalSource("broken", null);

    private Boolean previous = null;

    public BreakBeam(Placed<DigitalChannel> placed) {
        super("breakBeam", placed);
    }

    // setup runs once, on the adapter's own thread
    @Override
    protected void setup() {
        device().setMode(DigitalChannel.Mode.INPUT);
    }

    // step runs when it's due, also on the adapter's own thread
    @Override
    protected long step(long now) {
        // NOTE: break beam sensors return true when they are not broken
        boolean read = !device().getState();
        if (previous == null || read != previous) {
            previous = read;
            publish(broken, read);
        }
        // read again in periodMillis, while anything listens
        return sample(now);
    }
}
