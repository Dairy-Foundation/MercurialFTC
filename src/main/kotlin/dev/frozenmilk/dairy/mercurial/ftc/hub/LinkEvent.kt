package dev.frozenmilk.dairy.mercurial.ftc.hub

/**
 * Something that happened to a hub link's hubs.
 */
sealed class LinkEvent(
    @get:JvmName("hub")
    val hub: Hub,
) {
    /**
     * [hub] stopped answering bulk reads. Its inputs in snapshots are stale until it is back.
     */
    class NotResponding internal constructor(hub: Hub, @get:JvmName("cycle") val cycle: Long) : LinkEvent(hub) {
        override fun toString() = "${hub.name} not responding (cycle $cycle)"
    }

    /**
     * [hub] answered again after not responding, so it may have reset: its configuration was
     * applied again and every output rewritten. [epoch] is the link's new epoch.
     */
    class HubReset internal constructor(hub: Hub, @get:JvmName("epoch") val epoch: Int) : LinkEvent(hub) {
        override fun toString() = "${hub.name} reset (epoch $epoch)"
    }
}
