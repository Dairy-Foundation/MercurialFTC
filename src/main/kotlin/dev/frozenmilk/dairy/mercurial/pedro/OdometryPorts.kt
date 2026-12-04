package dev.frozenmilk.dairy.mercurial.pedro

import com.pedropathing.config.ConfigVar
import com.qualcomm.hardware.lynx.LynxI2cDeviceSynch
import dev.frozenmilk.dairy.mercurial.ftc.Hardware
import dev.frozenmilk.dairy.mercurial.ftc.hub.I2cPort

/**
 * An odometry device's port, at 400 kHz: taken over from the robot configuration by its [name] if it
 * has one, otherwise the device at [address] on [bus] of the hub called [hub].
 */
internal fun Hardware.odometryPort(name: ConfigVar<String>, hub: ConfigVar<String>, bus: ConfigVar<Int>, address: Int): I2cPort =
    if (name.get().isNotEmpty()) i2c(name.get(), LynxI2cDeviceSynch.BusSpeed.FAST_400K)
    else hub(hub.get()).i2c(bus.get(), address, LynxI2cDeviceSynch.BusSpeed.FAST_400K)
