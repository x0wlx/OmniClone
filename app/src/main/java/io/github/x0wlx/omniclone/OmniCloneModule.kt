package io.github.x0wlx.omniclone

import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import java.util.concurrent.atomic.AtomicBoolean

class OmniCloneModule : XposedModule() {

    @Volatile
    private var processName: String = ""

    @Volatile
    private var isSystemServer: Boolean = false

    private val launcherHooked = AtomicBoolean(false)
    private val doubleInstanceUiHooked = AtomicBoolean(false)
    private val doubleInstanceSpsHooked = AtomicBoolean(false)

    override fun onModuleLoaded(param: XposedModuleInterface.ModuleLoadedParam) {
        processName = param.processName
        isSystemServer = param.isSystemServer
        OmniCloneLog.i(
            "Module loaded in process=$processName, isSystemServer=$isSystemServer, " +
                "api=$apiVersion, framework=$frameworkName($frameworkVersionCode)"
        )
    }

    override fun onPackageReady(param: XposedModuleInterface.PackageReadyParam) {
        if (isSystemServer) {
            OmniCloneLog.w("Ignoring system_server load by design")
            return
        }

        val pkg = param.packageName
        when (pkg) {
            PKG_LAUNCHER -> {
                if (processName == PKG_LAUNCHER && launcherHooked.compareAndSet(false, true)) {
                    OmniCloneLog.i("Target hit: pkg=$pkg process=$processName")
                    LauncherHooks.install(this, param.classLoader)
                }
            }

            PKG_DOUBLE_INSTANCE -> {
                when (processName) {
                    PROC_DOUBLE_INSTANCE_UI -> {
                        if (doubleInstanceUiHooked.compareAndSet(false, true)) {
                            OmniCloneLog.i("Target hit: pkg=$pkg process=$processName")
                            DoubleInstanceHooks.installUiHooks(this, param.classLoader)
                        }
                    }

                    PKG_SPS -> {
                        if (doubleInstanceSpsHooked.compareAndSet(false, true)) {
                            OmniCloneLog.i("Target hit: pkg=$pkg process=$processName (vivo_process host)")
                            DoubleInstanceHooks.installSpsHooks(this, param.classLoader)
                        }
                    }

                    else -> {
                        OmniCloneLog.i("Skipping unexpected doubleinstance process=$processName")
                    }
                }
            }

            PKG_SPS -> {
                // com.vivo.sps is the host process; actual DoubleInstance.apk classes arrive in
                // the subsequent onPackageReady(packageName == "com.vivo.doubleinstance") callback.
                OmniCloneLog.i("Host process com.vivo.sps initialized, waiting for com.vivo.doubleinstance load")
            }
        }
    }

    override fun onSystemServerStarting(param: XposedModuleInterface.SystemServerStartingParam) {
        // Explicitly do nothing in system_server to avoid any Watchdog reboot risk on temporary root.
    }

    companion object {
        private const val PKG_LAUNCHER = "com.bbk.launcher2"
        private const val PKG_DOUBLE_INSTANCE = "com.vivo.doubleinstance"
        private const val PROC_DOUBLE_INSTANCE_UI = "com.vivo.doubleinstance:ui"
        private const val PKG_SPS = "com.vivo.sps"
    }
}
