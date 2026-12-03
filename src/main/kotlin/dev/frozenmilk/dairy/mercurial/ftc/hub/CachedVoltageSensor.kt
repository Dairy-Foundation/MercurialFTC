package dev.frozenmilk.dairy.mercurial.ftc.hub

import com.qualcomm.robotcore.hardware.VoltageSensor

/**
 * Stands in for one of the SDK's voltage sensors while an opmode runs.
 *
 * The SDK reads every voltage sensor in the hardware map to put the battery voltage on the
 * driver station: whenever telemetry is sent, and whenever the driver station sends a command.
 * Each read is a transaction on the hub, which waits for the hub's lock (held by its hub link
 * for each bulk read) on whichever thread sent the telemetry.
 *
 * While a hub link owns the hub, this answers with the voltage the link last read instead, which
 * costs nothing. Before the link's first read it answers 0, which the SDK ignores. Hubs without
 * a link are read as usual.
 */
internal class CachedVoltageSensor(
    @get:JvmSynthetic internal val original: VoltageSensor,
    private val link: () -> HubLink?,
) : VoltageSensor by original {
    override fun getVoltage(): Double {
        val link = link() ?: return original.voltage
        val battery = link.battery()
        return if (battery.isNaN()) 0.0 else battery
    }

    companion object {
        /**
         * Replaces every voltage sensor in [sensors] (the hardware map's voltage sensor mapping, as
         * name and sensor pairs) with one that answers from the hub link [linkFor] finds for its
         * connection info. Returns what puts the originals back.
         */
        @JvmSynthetic
        internal fun install(
            sensors: List<Pair<String, VoltageSensor>>,
            put: (String, VoltageSensor) -> Unit,
            linkFor: (String?) -> HubLink?,
        ): Runnable {
            val replaced = ArrayList<Pair<String, VoltageSensor>>()
            for ((name, sensor) in sensors) {
                if (sensor is CachedVoltageSensor) continue
                val info = sensor.connectionInfo
                put(name, CachedVoltageSensor(sensor) { linkFor(info) })
                replaced += name to sensor
            }
            return Runnable { for ((name, sensor) in replaced) put(name, sensor) }
        }
    }
}
