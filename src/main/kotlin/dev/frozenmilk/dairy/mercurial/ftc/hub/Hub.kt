package dev.frozenmilk.dairy.mercurial.ftc.hub

import com.qualcomm.hardware.lynx.LynxDcMotorController
import com.qualcomm.hardware.lynx.LynxI2cDeviceSynch
import com.qualcomm.hardware.lynx.LynxModule
import com.qualcomm.hardware.lynx.LynxServoController
import com.qualcomm.robotcore.hardware.DcMotor
import com.qualcomm.robotcore.hardware.DcMotorSimple
import com.qualcomm.robotcore.hardware.PwmControl
import com.qualcomm.robotcore.hardware.Servo as SdkServo

/**
 * One Control Hub or Expansion Hub, by its name in the robot configuration.
 *
 * Its factory methods claim the hub's resources (ports, channels and I2C addresses) and describe
 * them: claim each one once
 * (a second claim fails, naming where the first was made). Claims are made while building,
 * before the hub link starts; after that the registry is frozen.
 */
class Hub internal constructor(
    @get:JvmName("name")
    val name: String,
    @get:JvmSynthetic internal val module: LynxModule,
    @get:JvmSynthetic internal val motors: LynxDcMotorController,
    @get:JvmSynthetic internal val servos: LynxServoController,
    /**
     * The hub link that reads and writes this hub, shared by every hub on the same USB device.
     */
    @get:JvmName("link")
    val link: HubLink,
) {
    // position in the link's module list
    @get:JvmSynthetic
    internal var index = -1

    /**
     * Claims motor port [port] (0 to 3).
     */
    @JvmOverloads
    fun motor(
        port: Int,
        direction: DcMotorSimple.Direction = DcMotorSimple.Direction.FORWARD,
        zeroPowerBehavior: DcMotor.ZeroPowerBehavior = DcMotor.ZeroPowerBehavior.BRAKE,
        safePower: Double = 0.0,
        readCurrent: Boolean = false,
        currentAlertAmps: Double = Double.NaN,
    ): Motor {
        require(port in 0..3) { "motor ports are 0 to 3, not $port" }
        return link.claim(Motor(this, port, direction, zeroPowerBehavior, safePower, readCurrent, currentAlertAmps))
    }

    /**
     * Claims servo port [port] (0 to 5).
     */
    @JvmOverloads
    fun servo(
        port: Int,
        direction: SdkServo.Direction = SdkServo.Direction.FORWARD,
        safe: ServoSafe = ServoSafe.Hold,
        moveInInit: Boolean = true,
        range: PwmControl.PwmRange? = null,
    ): Servo {
        require(port in 0..5) { "servo ports are 0 to 5, not $port" }
        return link.claim(Servo(this, port, direction, safe, moveInInit, range))
    }

    /**
     * Claims the encoder on motor port [port] (0 to 3).
     */
    @JvmOverloads
    fun encoder(port: Int, direction: DcMotorSimple.Direction = DcMotorSimple.Direction.FORWARD): Encoder {
        require(port in 0..3) { "encoder ports are 0 to 3, not $port" }
        return link.claim(Encoder(this, port, direction))
    }

    /**
     * Claims digital channel [channel] (0 to 7), as an input.
     */
    fun digital(channel: Int): DigitalInput {
        require(channel in 0..7) { "digital channels are 0 to 7, not $channel" }
        return link.claim(DigitalInput(this, channel))
    }

    /**
     * Claims analog input [channel] (0 to 3).
     */
    fun analog(channel: Int): AnalogInput {
        require(channel in 0..3) { "analog inputs are 0 to 3, not $channel" }
        return link.claim(AnalogInput(this, channel))
    }

    /**
     * Claims the I2C device at 7-bit [address] on bus [bus] (0 to 3).
     */
    @JvmOverloads
    fun i2c(
        bus: Int,
        address: Int,
        speed: LynxI2cDeviceSynch.BusSpeed = LynxI2cDeviceSynch.BusSpeed.STANDARD_100K,
    ): I2cPort {
        require(bus in 0..3) { "I2C buses are 0 to 3, not $bus" }
        require(address in 0..0x7f) { "I2C addresses are 7 bits, not $address" }
        return link.claim(I2cPort(this, bus, address, speed))
    }

    /**
     * Claims the I2C device the SDK's [client] talks to, to talk to it through that client.
     */
    @JvmSynthetic
    internal fun i2c(client: LynxI2cDeviceSynch, bus: Int, speed: LynxI2cDeviceSynch.BusSpeed): I2cPort {
        require(bus in 0..3) { "I2C buses are 0 to 3, not $bus" }
        return link.claim(I2cPort(this, bus, client.i2cAddress.get7Bit(), speed, client))
    }

    override fun toString() = name
}
