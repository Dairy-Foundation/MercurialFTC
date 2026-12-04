package dev.frozenmilk.dairy.mercurial.ftc.hub

/**
 * Reads the SDK's connection info strings, which look like
 * `USB <serial>; module <address>; digital port <n>`.
 */
internal object ConnectionInfo {
    /**
     * The USB serial number, or null if the device isn't on a USB device.
     */
    fun serial(info: String?): String? {
        if (info === null || !info.startsWith("USB ")) return null
        return info.removePrefix("USB ").substringBefore(';').trim().ifEmpty { null }
    }

    /**
     * The part that names the module: `USB <serial>; module <address>`,
     * which is exactly a LynxModule's own connection info.
     */
    fun module(info: String?): String? {
        if (info === null) return null
        val parts = info.split(';')
        if (parts.size < 2 || !parts[1].trim().startsWith("module")) return null
        return parts[0].trim() + "; " + parts[1].trim()
    }

    /**
     * The number after the last `bus`, or null: an I2C device's bus.
     */
    fun bus(info: String?): Int? {
        if (info === null) return null
        val at = info.lastIndexOf("bus ")
        if (at < 0) return null
        return info.substring(at + 4).trim().takeWhile { it.isDigit() }.toIntOrNull()
    }

    /**
     * The number after the last `port`, or null.
     */
    fun port(info: String?): Int? {
        if (info === null) return null
        val at = info.lastIndexOf("port ")
        if (at < 0) return null
        return info.substring(at + 5).trim().takeWhile { it.isDigit() }.toIntOrNull()
    }
}
