package io.github.x0wlx.omniclone

import io.github.libxposed.api.XposedInterface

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

    fun install(module: XposedInterface, classLoader: ClassLoader) {
        runCatching {
            val cloneAppManagerClass = classLoader.loadClass("b0.c")
            val itemInfoClass = classLoader.loadClass("com.bbk.launcher2.data.info.i")
            val wrapperClass = classLoader.loadClass("com.bbk.launcher2.data.info.j")

            val methodGetPkg = itemInfoClass.getMethod("F").apply { isAccessible = true }
            val methodGetWrapper = itemInfoClass.getMethod("A").apply { isAccessible = true }
            val methodIsSystemApp = wrapperClass.getMethod("O").apply { isAccessible = true }

            val targetMethod = cloneAppManagerClass.getDeclaredMethod("N", itemInfoClass)
            module.hook(targetMethod)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val shouldAllow = try {
                        val itemInfo = chain.args.getOrNull(0)
                        if (itemInfo == null) {
                            false
                        } else {
                            val pkg = methodGetPkg.invoke(itemInfo) as? String
                            if (pkg.isNullOrEmpty() || pkg == OmniCloneLog.SELF_DOUBLE_INSTANCE_PKG) {
                                false
                            } else {
                                val wrapper = methodGetWrapper.invoke(itemInfo)
                                val isSystemApp = if (wrapper != null) {
                                    (methodIsSystemApp.invoke(wrapper) as? Boolean) ?: true
                                } else {
                                    true
                                }
                                if (isSystemApp) {
                                    false
                                } else {
                                    OmniCloneLog.logAllowOnce("launcher2", pkg)
                                    true
                                }
                            }
                        }
                    } catch (t: Throwable) {
                        OmniCloneLog.e("[launcher2] error in LauncherWhitelistHooker", t)
                        false
                    }
                    if (shouldAllow) true else chain.proceed()
                }
            OmniCloneLog.i("[launcher2] hooked b0.c.N(com.bbk.launcher2.data.info.i)")
        }.onFailure { t ->
            OmniCloneLog.w("[launcher2] failed to hook b0.c.N, degrading safely", t)
        }
    }
}
