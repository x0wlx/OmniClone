package io.github.x0wlx.omniclone

import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.annotations.BeforeInvocation
import io.github.libxposed.api.annotations.XposedHooker
import java.lang.reflect.Method

/**
 * Hook #1: OriginOS Launcher (com.bbk.launcher2 15.0.1.660)
 * Target: b0.c.N(com.bbk.launcher2.data.info.i) : boolean
 *
 * State boundary preservation:
 * - CustomDeepShortcutView.u() already checks itemInfo.A().w() == 30 BEFORE N() (excludes user 999 clone icons w()==31).
 * - CustomDeepShortcutView.u() already checks !b0.c.B().L(pkg, ctx) AFTER N() (excludes already-cloned apps).
 * - Here we additionally check !itemInfo.A().O() (launcher's native isSystemApp flag) so system apps fall through untouched.
 */
internal object LauncherHooks {
    @Volatile
    private var methodGetPkg: Method? = null

    @Volatile
    private var methodGetWrapper: Method? = null

    @Volatile
    private var methodIsSystemApp: Method? = null

    fun install(module: XposedInterface, classLoader: ClassLoader) {
        runCatching {
            val cloneAppManagerClass = classLoader.loadClass("b0.c")
            val itemInfoClass = classLoader.loadClass("com.bbk.launcher2.data.info.i")
            val wrapperClass = classLoader.loadClass("com.bbk.launcher2.data.info.j")

            methodGetPkg = itemInfoClass.getMethod("F").apply { isAccessible = true }
            methodGetWrapper = itemInfoClass.getMethod("A").apply { isAccessible = true }
            methodIsSystemApp = wrapperClass.getMethod("O").apply { isAccessible = true }

            val targetMethod = cloneAppManagerClass.getDeclaredMethod("N", itemInfoClass)
            module.hook(targetMethod, LauncherWhitelistHooker::class.java)
            OmniCloneLog.i("[launcher2] hooked b0.c.N(com.bbk.launcher2.data.info.i)")
        }.onFailure { t ->
            OmniCloneLog.w("[launcher2] failed to hook b0.c.N, degrading safely", t)
        }
    }

    @XposedHooker
    class LauncherWhitelistHooker : XposedInterface.Hooker {
        companion object {
            @JvmStatic
            @BeforeInvocation
            fun before(callback: XposedInterface.BeforeHookCallback) {
                runCatching {
                    val itemInfo = callback.args.getOrNull(0) ?: return
                    val getPkg = methodGetPkg ?: return
                    val getWrapper = methodGetWrapper ?: return
                    val isSysMethod = methodIsSystemApp ?: return

                    val pkg = getPkg.invoke(itemInfo) as? String
                    if (pkg.isNullOrEmpty() || pkg == OmniCloneLog.SELF_DOUBLE_INSTANCE_PKG) {
                        return
                    }

                    val wrapper = getWrapper.invoke(itemInfo) ?: return
                    val isSystemApp = (isSysMethod.invoke(wrapper) as? Boolean) ?: true
                    if (isSystemApp) {
                        return
                    }

                    OmniCloneLog.logAllowOnce("launcher2", pkg)
                    callback.returnAndSkip(true)
                }.onFailure { t ->
                    OmniCloneLog.e("[launcher2] error in LauncherWhitelistHooker", t)
                }
            }
        }
    }
}
