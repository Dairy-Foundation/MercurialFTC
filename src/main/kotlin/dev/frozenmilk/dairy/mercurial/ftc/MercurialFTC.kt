package dev.frozenmilk.dairy.mercurial.ftc

import android.content.Context
import com.qualcomm.ftccommon.FtcEventLoop
import com.qualcomm.robotcore.eventloop.opmode.OpModeManagerImpl
import dev.frozenmilk.dairy.mercurial.ftc.log.DashboardBridge
import dev.frozenmilk.dairy.mercurial.ftc.log.TunableRegistry
import dev.frozenmilk.dairy.mercurial.processes.Runtime
import dev.frozenmilk.dairy.mercurial.processes.Scope
import dev.frozenmilk.sinister.loading.Pinned
import dev.frozenmilk.sinister.loading.Preload
import dev.frozenmilk.sinister.sdk.apphooks.OnCreateEventLoop
import dev.frozenmilk.sinister.sdk.apphooks.OnDestroy
import dev.frozenmilk.sinister.util.log.Logger

/**
 * The robot app's Mercurial runtime, and the scopes it is organised into:
 *
 * - the root scope: core services, for the life of the app;
 * - the main scope: everything your [UserMain]s set up, rebuilt on every Sloth reload;
 * - an opmode scope: everything an opmode's [Program] builds, closed when the opmode stops.
 */
@Preload
@Pinned
object MercurialFTC {
    private val TAG = MercurialFTC::class.java.simpleName

    @Volatile
    private var _runtime: Runtime? = null

    /**
     * The app's runtime, created the first time it's needed and kept until the app is destroyed.
     */
    @JvmStatic
    val runtime: Runtime
        get() = _runtime ?: synchronized(this) {
            _runtime ?: Runtime(
                "mercurial",
                // logged, and shown on the driver station when it needs attention
                reporter = { message, error -> Diagnostics.report(message, error) },
            ).also { _runtime = it }
        }

    @Volatile
    private var _hosts: Hosts? = null

    /**
     * The hosts hardware adapters run on: one per USB device, one for each USB device's I2C,
     * and one per camera. Kept for the life of the app.
     */
    @JvmStatic
    val hosts: Hosts
        get() = _hosts ?: synchronized(this) {
            _hosts ?: Hosts(runtime).also { _hosts = it }
        }

    //
    // the main scope
    //

    private val mainLock = Any()
    private var main: Scope? = null
    private var mainTunables: TunableRegistry? = null

    /**
     * The scope your [UserMain]s build into. Opmode scopes are its children,
     * so a reload closes any running opmode first.
     */
    @JvmStatic
    val mainScope: Scope
        get() = synchronized(mainLock) {
            main ?: newMain()
        }

    /**
     * Tunable values, kept until the main scope closes (a reload).
     */
    @get:JvmSynthetic
    internal val tunables: TunableRegistry
        get() = synchronized(mainLock) {
            if (main === null) {
                val _ = newMain()
            }
            checkNotNull(mainTunables)
        }

    // mainLock held
    private fun newMain(): Scope {
        val scope = runtime.root.child("main")
        val tunables = TunableRegistry(DashboardBridge.instance)
        val _ = scope.onClose { tunables.clear() }
        main = scope
        mainTunables = tunables
        return scope
    }

    /**
     * Closes the main scope (undoing every opmode registration and service it holds),
     * then runs every [UserMain] again into a fresh one.
     */
    @JvmSynthetic
    internal fun rebuildMain(mains: List<UserMain>) {
        synchronized(mainLock) {
            main?.let { old ->
                val stragglers = old.close(1000L)
                if (stragglers.isNotEmpty()) Logger.w(TAG, "still alive after closing main: $stragglers")
            }
            val scope = newMain()
            val helper = Main(scope)
            for (userMain in mains) {
                try {
                    scope.build { userMain.main(helper) }
                } catch (e: Throwable) {
                    Logger.e(TAG, "user main $userMain failed", e)
                }
            }
        }
    }

    //
    // app hooks
    //

    @Volatile
    @get:JvmSynthetic
    internal var opModeManager: OpModeManagerImpl? = null
        private set

    @Suppress("unused")
    private object OnCreateEventLoopHandler : OnCreateEventLoop {
        override fun onCreateEventLoop(context: Context, ftcEventLoop: FtcEventLoop) {
            opModeManager = ftcEventLoop.opModeManager
            Diagnostics.register()
        }
    }

    @Suppress("unused")
    private object OnDestroyHandler : OnDestroy {
        override fun onDestroy(context: Context) {
            opModeManager = null
            Diagnostics.unregister()
            synchronized(mainLock) {
                main = null
                mainTunables = null
            }
            val (runtime, hosts) = synchronized(this@MercurialFTC) {
                val r = _runtime to _hosts
                _runtime = null
                _hosts = null
                r
            }
            // close everything first: adapters need their hosts running to exit
            runtime?.let {
                val stragglers = it.shutdown(1000L)
                if (stragglers.isNotEmpty()) Logger.w(TAG, "still alive at shutdown: $stragglers")
            }
            hosts?.shutdown()
        }
    }
}
