package dev.frozenmilk.dairy.mercurial.ftc

import dev.frozenmilk.sinister.Scanner
import dev.frozenmilk.sinister.staticInstancesOf
import dev.frozenmilk.sinister.targeting.WideSearch

/**
 * Finds static [UserMain] instances as classes load, and rebuilds the main scope from them
 * after every round of loading and unloading: so a Sloth reload closes the old main scope
 * (undoing everything it registered) and runs the reloaded mains into a new one.
 */
@Suppress("unused")
object UserMainScanner : Scanner {
    override val loadAdjacencyRule = Scanner.INDEPENDENT
    override val unloadAdjacencyRule = Scanner.INDEPENDENT
    override val targets = WideSearch()

    // per class loader, in the order found; only touched by scanning, which Sinister serialises
    private val found = LinkedHashMap<ClassLoader, MutableList<UserMain>>()

    override fun scan(loader: ClassLoader, cls: Class<*>) {
        val mains = cls.staticInstancesOf(UserMain::class.java)
        if (mains.isNotEmpty()) found.getOrPut(loader) { mutableListOf() }.addAll(mains)
    }

    override fun afterScan(loader: ClassLoader) = rebuild()

    override fun unload(loader: ClassLoader, cls: Class<*>) {}

    override fun afterUnload(loader: ClassLoader) {
        if (found.remove(loader) !== null) rebuild()
    }

    private fun rebuild() = MercurialFTC.rebuildMain(found.values.flatten())
}
