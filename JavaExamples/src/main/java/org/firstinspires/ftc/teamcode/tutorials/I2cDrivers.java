package org.firstinspires.ftc.teamcode.tutorials;

import com.qualcomm.hardware.lynx.LynxI2cDeviceSynch;

import java.nio.ByteOrder;

import dev.frozenmilk.dairy.mercurial.ftc.Program;
import dev.frozenmilk.dairy.mercurial.ftc.hub.I2cPort;
import dev.frozenmilk.dairy.mercurial.ftc.i2c.I2cAdapter;

public class I2cDrivers {
    // a reading: immutable, in SI units, with when it was taken
    public static class Temperature {
        public final double celsius;
        public final long sampleNanos;

        public Temperature(double celsius, long sampleNanos) {
            this.celsius = celsius;
            this.sampleNanos = sampleNanos;
        }
    }

    // a driver for a TMP102 temperature sensor, written from its datasheet.
    // it runs on its hub's I2C thread with every other I2C device on that hub,
    // reading the device every period
    public static class Tmp102 extends I2cAdapter<Temperature> {
        public static final int ADDRESS = 0x48;
        private static final int TEMPERATURE = 0x00;
        private static final int CONFIG = 0x01;

        public Tmp102(I2cPort port) {
            super("tmp102", port, 250.0);
        }

        // runs once, on the I2C thread, when the device is opened
        @Override
        protected void onOpen() {
            // configuration register: continuous conversion, the defaults
            device().write(CONFIG, new byte[]{0x60, (byte) 0xA0});
        }

        // runs every period: read the device, and return a reading to publish (or null for none)
        @Override
        protected Temperature read(long now) {
            int raw = device().readBuffer(TEMPERATURE, 2, ByteOrder.BIG_ENDIAN).getShort();
            // 12 bits, left aligned, 0.0625 degrees per bit
            return new Temperature((raw >> 4) * 0.0625, now);
        }
    }

    public static final Program program = ctx -> {
        // claim the device: bus 2 of the control hub, at the TMP102's address, at 400 kHz
        I2cPort port = ctx.hardware().hub("Control Hub").i2c(2, Tmp102.ADDRESS, LynxI2cDeviceSynch.BusSpeed.FAST_400K);
        Tmp102 sensor = new Tmp102(port);

        // its readings are a source, like anything else
        ctx.log().put("temperature", sensor.readings(), t -> t.celsius);
        ctx.log().driverStation().show("temperature");
    };
}
