package dev.frozenmilk.dairy.mercurial.ftc.hub

/**
 * One hub link cycle's view of its hardware: immutable, and coherent.
 *
 * Read it with the devices you claimed: `s.position(encoder)`, `s.get(beam)`, `s.voltage(pot)`.
 * Reading never allocates. Times are in the runtime's nanoseconds (`System.nanoTime`).
 *
 * Each hub's values are kept in fixed fields, so a cycle allocates one object per hub and this one.
 */
class Snapshot internal constructor(
    @get:JvmSynthetic internal val link: HubLink,
    /**
     * Counts up by one every cycle.
     */
    @get:JvmName("cycle")
    val cycle: Long,
    /**
     * Counts up every time a hub resets. Values from different epochs may not be comparable
     * (encoders restart from zero after a reset).
     */
    @get:JvmName("epoch")
    val epoch: Int,
    /**
     * Whether outputs were enabled this cycle (the opmode was running, or servos in init).
     */
    @get:JvmName("enabled")
    val enabled: Boolean,
    @get:JvmName("cycleStartNanos")
    val cycleStartNanos: Long,
    /**
     * When this cycle's writes had all been sent.
     */
    @get:JvmName("writesDoneNanos")
    val writesDoneNanos: Long,
    private val first: HubSample?,
    private val second: HubSample?,
    // only for USB devices with more than two hubs
    private val more: Array<HubSample>?,
    /**
     * Battery voltage, as last read (it is read every slow period, not every cycle).
     */
    @get:JvmName("battery")
    val battery: Double,
    /**
     * The cycle the battery and motor currents were last read in.
     */
    @get:JvmName("slowCycle")
    val slowCycle: Long,
    /**
     * With a fixed period, whether this cycle ran past its slot.
     */
    @get:JvmName("overran")
    val overran: Boolean,
    /**
     * When the next sample of the first hub is expected.
     */
    @get:JvmName("predictedNextSampleNanos")
    val predictedNextSampleNanos: Long,
) {
    private fun sample(hub: Hub): HubSample {
        require(hub.link === link) { "$hub is on ${hub.link.name}, not ${link.name}" }
        return when (val i = hub.index) {
            0 -> first!!
            1 -> second!!
            else -> more!![i - 2]
        }
    }

    /**
     * The encoder's position in ticks, with its direction applied.
     */
    fun position(encoder: Encoder): Int = sample(encoder.hub).position(encoder.number) * encoder.sign

    /**
     * The encoder's velocity in ticks per second, as the hub measures it, with its direction applied.
     */
    fun velocity(encoder: Encoder): Double = (sample(encoder.hub).velocity(encoder.number) * encoder.sign).toDouble()

    /**
     * The digital channel's state: true when high.
     */
    fun get(input: DigitalInput): Boolean = sample(input.hub).digital(input.number)

    /**
     * The analog input's voltage.
     */
    fun voltage(input: AnalogInput): Double = sample(input.hub).analog(input.number)

    /**
     * What was applied to the output this cycle, in the hub's terms (direction applied):
     * its source's value, or the safe value. NaN for a servo that has never been sent a position,
     * or whose PWM is disabled.
     */
    fun applied(output: Output): Double = when (output) {
        is Motor -> sample(output.hub).motor(output.number)
        is Servo -> sample(output.hub).servo(output.number)
    }

    /**
     * The motor's current in amps, as last read (every slow period), or NaN unless the motor
     * was made with `readCurrent`.
     */
    fun current(motor: Motor): Double = sample(motor.hub).current(motor.number)

    /**
     * Whether the hub reports the motor over its current alert this cycle.
     */
    fun isOverCurrent(motor: Motor): Boolean = sample(motor.hub).overCurrent(motor.number)

    /**
     * The time [device]'s hub was sampled: the midpoint of its bulk read.
     * Use it, rather than the cycle start, for velocities and latency compensation.
     */
    fun sampleTime(device: HubDevice): Long = sampleTime(device.hub)

    fun sampleTime(hub: Hub): Long {
        val sample = sample(hub)
        return sample.requestNanos + (sample.responseNanos - sample.requestNanos) / 2
    }

    /**
     * When [hub]'s bulk read was sent, and when its answer arrived.
     */
    fun requestNanos(hub: Hub): Long = sample(hub).requestNanos

    fun responseNanos(hub: Hub): Long = sample(hub).responseNanos

    /**
     * Whether [hub] answered its bulk read. If not, its inputs are zero.
     */
    fun isResponding(hub: Hub): Boolean = sample(hub).responding

    override fun toString() = "Snapshot(${link.name}, cycle $cycle, epoch $epoch)"
}
