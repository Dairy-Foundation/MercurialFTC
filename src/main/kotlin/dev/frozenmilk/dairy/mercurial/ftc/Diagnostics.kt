package dev.frozenmilk.dairy.mercurial.ftc

import com.qualcomm.robotcore.util.GlobalWarningSource
import com.qualcomm.robotcore.util.RobotLog
import dev.frozenmilk.dairy.mercurial.processes.StuckTrace
import dev.frozenmilk.sinister.util.log.Logger

/**
 * Puts Mercurial's problems where drivers and programmers will see them.
 *
 * Everything the runtime reports goes to the robot log, as before. Problems that need attention
 * also go to the driver station:
 *
 * - **Warnings** (yellow, in the SDK's warning area): reactives taking too long in one turn
 *   (slow, or severe, which also plays the warning sound), turns or adapter steps that are stuck,
 *   and too many fibers alive.
 * - **Errors** (red, in the SDK's error area): a process that threw, or a host that failed.
 *
 * Each points to the robot log for the details. Warnings and errors are cleared when the next
 * opmode is initialised, as the SDK clears its own.
 *
 * Slow (but not severe) turns in the first [slowTurnGraceMillis] after an opmode is initialised
 * are only logged, since the first turns are often slow while Java loads classes.
 */
object Diagnostics : GlobalWarningSource {
    private const val TAG = "Mercurial"
    private const val CHECK_LOG = "Check the robot log for details."
    private const val MAX_SHOWN = 3

    /**
     * Whether slow turns are shown on the driver station at all (they are always logged).
     */
    @JvmStatic
    @Volatile
    var showSlowTurns = true

    /**
     * How long after an opmode is initialised slow (but not severe) turns are only logged.
     */
    @JvmStatic
    @Volatile
    var slowTurnGraceMillis = 1000.0

    private enum class Kind { LOG, WARNING, LOUD_WARNING, SLOW, ERROR }

    private val lock = Any()

    // guarded by lock: the warnings shown, oldest first, and how many more were dropped
    private val warnings = ArrayList<String>()
    private var dropped = 0
    private var loud = false
    private var suppression = 0

    @Volatile
    private var initialisedAt = System.nanoTime()

    /**
     * Reports [message] (and [error], if any) from the runtime.
     */
    @JvmSynthetic
    internal fun report(message: String, error: Throwable?) {
        val kind = classify(message, error)
        when {
            error === null -> Logger.w(TAG, message)
            kind === Kind.ERROR -> Logger.e(TAG, message, error)
            else -> Logger.w(TAG, message, error)
        }
        when (kind) {
            Kind.LOG -> {}
            Kind.SLOW -> {
                val sinceInit = (System.nanoTime() - initialisedAt) / 1_000_000.0
                if (showSlowTurns && sinceInit >= slowTurnGraceMillis) warn(message, false)
            }
            Kind.WARNING -> warn(message, false)
            Kind.LOUD_WARNING -> warn(message, true)
            Kind.ERROR -> {
                val cause = error?.let { ": ${it.javaClass.simpleName}" + (it.message?.let { m -> " ($m)" } ?: "") } ?: ""
                val _ = RobotLog.setGlobalErrorMsg("Mercurial: $message$cause. $CHECK_LOG")
            }
        }
    }

    /**
     * Sorts the runtime's reports, by the wording the Mercurial runtime reports them with.
     */
    private fun classify(message: String, error: Throwable?): Kind = when {
        // a turn or adapter step that hasn't finished: the stack trace shows where it is
        error is StuckTrace -> Kind.LOUD_WARNING
        message.startsWith("severe:") -> Kind.LOUD_WARNING
        message.startsWith("slow turn:") -> Kind.SLOW
        message.contains(" slow turns in the last ") -> Kind.SLOW
        // overlapping a GC or OS pause: not the process's fault
        message.contains("overlapping a system pause") -> Kind.LOG
        message.contains("fibers are alive") -> Kind.WARNING
        message.startsWith("host '") && message.endsWith("' failed") -> Kind.ERROR
        message.endsWith(" failed") && error !== null -> Kind.ERROR
        error !== null -> Kind.WARNING
        else -> Kind.LOG
    }

    private fun warn(message: String, loud: Boolean) {
        synchronized(lock) {
            if (message in warnings) return
            warnings += message
            if (warnings.size > MAX_SHOWN) {
                warnings.removeAt(0)
                dropped++
            }
            if (loud) this.loud = true
        }
    }

    /**
     * An opmode is being initialised: clear what earlier opmodes reported.
     */
    @JvmSynthetic
    internal fun opModeInitialised() {
        initialisedAt = System.nanoTime()
        clearGlobalWarning()
    }

    //
    // GlobalWarningSource: the SDK polls this for the driver station
    //

    override fun getGlobalWarning(): String? = synchronized(lock) {
        if (suppression > 0 || warnings.isEmpty()) return null
        buildString {
            append("Mercurial: ")
            append(warnings.joinToString("; "))
            if (dropped > 0) append(" (and $dropped more)")
            append(". ")
            append(CHECK_LOG)
        }
    }

    override fun shouldTriggerWarningSound(): Boolean = synchronized(lock) { loud && warnings.isNotEmpty() }

    override fun suppressGlobalWarning(suppress: Boolean) {
        synchronized(lock) { suppression += if (suppress) 1 else -1 }
    }

    override fun setGlobalWarning(warning: String?) {
        if (!warning.isNullOrBlank()) warn(warning, false)
    }

    override fun clearGlobalWarning() {
        synchronized(lock) {
            warnings.clear()
            dropped = 0
            loud = false
        }
    }

    @JvmSynthetic
    internal fun register() = RobotLog.registerGlobalWarningSource(this)

    @JvmSynthetic
    internal fun unregister() = RobotLog.unregisterGlobalWarningSource(this)
}
