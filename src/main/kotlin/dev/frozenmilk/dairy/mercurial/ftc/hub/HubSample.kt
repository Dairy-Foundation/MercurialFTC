package dev.frozenmilk.dairy.mercurial.ftc.hub

/**
 * One hub's part of a [Snapshot]: everything one bulk read (and the link's writes) said about it,
 * in fixed fields, one per port. Values are as the hub reports them; [Snapshot] applies directions.
 */
internal class HubSample(
    @JvmField val requestNanos: Long,
    @JvmField val responseNanos: Long,
    @JvmField val responding: Boolean,
    // encoder positions, ticks
    @JvmField val position0: Int,
    @JvmField val position1: Int,
    @JvmField val position2: Int,
    @JvmField val position3: Int,
    // encoder velocities, ticks per second
    @JvmField val velocity0: Int,
    @JvmField val velocity1: Int,
    @JvmField val velocity2: Int,
    @JvmField val velocity3: Int,
    // a bit per digital channel
    @JvmField val digital: Int,
    // analog inputs, volts
    @JvmField val analog0: Double,
    @JvmField val analog1: Double,
    @JvmField val analog2: Double,
    @JvmField val analog3: Double,
    // a bit per motor port
    @JvmField val overCurrent: Int,
    // motor currents, amps (NaN unless read)
    @JvmField val current0: Double,
    @JvmField val current1: Double,
    @JvmField val current2: Double,
    @JvmField val current3: Double,
    // motor powers applied this cycle
    @JvmField val motor0: Double,
    @JvmField val motor1: Double,
    @JvmField val motor2: Double,
    @JvmField val motor3: Double,
    // servo positions applied this cycle (NaN when not driven)
    @JvmField val servo0: Double,
    @JvmField val servo1: Double,
    @JvmField val servo2: Double,
    @JvmField val servo3: Double,
    @JvmField val servo4: Double,
    @JvmField val servo5: Double,
) {
    fun position(port: Int): Int = when (port) {
        0 -> position0
        1 -> position1
        2 -> position2
        else -> position3
    }

    fun velocity(port: Int): Int = when (port) {
        0 -> velocity0
        1 -> velocity1
        2 -> velocity2
        else -> velocity3
    }

    fun digital(channel: Int): Boolean = digital and (1 shl channel) != 0

    fun analog(channel: Int): Double = when (channel) {
        0 -> analog0
        1 -> analog1
        2 -> analog2
        else -> analog3
    }

    fun overCurrent(port: Int): Boolean = overCurrent and (1 shl port) != 0

    fun current(port: Int): Double = when (port) {
        0 -> current0
        1 -> current1
        2 -> current2
        else -> current3
    }

    fun motor(port: Int): Double = when (port) {
        0 -> motor0
        1 -> motor1
        2 -> motor2
        else -> motor3
    }

    fun servo(port: Int): Double = when (port) {
        0 -> servo0
        1 -> servo1
        2 -> servo2
        3 -> servo3
        4 -> servo4
        else -> servo5
    }
}
