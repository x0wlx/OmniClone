package io.github.x0wlx.omniclone

import android.content.Context
import android.content.pm.PackageManager
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.annotations.AfterInvocation
import io.github.libxposed.api.annotations.BeforeInvocation
import io.github.libxposed.api.annotations.XposedHooker
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.concurrent.ConcurrentHashMap

/**
 * Hook #2 (com.vivo.doubleinstance:ui):
 *   com.vivo.doubleinstance.c.N(int type, String pkgName) : boolean
 *   Unlocks all non-system third-party apps in DoubleInstanceSettingsPreferenceActivity (type 0 & 1),
 *   while leaving TrialApp (type 3) and system apps untouched.
 *
 * Hook #3 (com.vivo.sps hosting com.vivo.doubleinstance):
 *   com.vivo.doubleinstance.ConfigHelper.y(String pkgName) : boolean   (isInWhitelist)
 *   com.vivo.doubleinstance.ConfigHelper.t() : ArrayList<String>       (getPkgNameList)
 *   Does NOT mutate ConfigHelper.g or SharedPreferences on disk.
 */
internal object DoubleInstanceHooks {
    @Volatile
    private var managerPmField: Field? = null

    @Volatile
    private var configContextField: Field? = null

    @Volatile
    private var configGetInstalledThirdPartyMethod: Method? = null

    private val allowedSettingsPkgs = ConcurrentHashMap.newKeySet<String>()

    fun installUiHooks(module: XposedInterface, classLoader: ClassLoader) {
        runCatching {
            val managerClass = classLoader.loadClass("com.vivo.doubleinstance.c")
            managerPmField = managerClass.getDeclaredField("j").apply { isAccessible = true }

            val targetMethod = managerClass.getDeclaredMethod(
                "N",
                Int::class.javaPrimitiveType,
                String::class.java
            )
            module.hook(targetMethod, SettingsEligibilityHooker::class.java)
            OmniCloneLog.i("[doubleinstance:ui] hooked com.vivo.doubleinstance.c.N(int, String)")
        }.onFailure { t ->
            OmniCloneLog.w("[doubleinstance:ui] failed to hook c.N, degrading safely", t)
        }
    }

    fun installSpsHooks(module: XposedInterface, classLoader: ClassLoader) {
        runCatching {
            val configHelperClass = classLoader.loadClass("com.vivo.doubleinstance.ConfigHelper")
            configContextField = configHelperClass.getDeclaredField("X").apply { isAccessible = true }
            configGetInstalledThirdPartyMethod = configHelperClass.getDeclaredMethod("p").apply {
                isAccessible = true
            }

            runCatching {
                val isInWhitelistMethod = configHelperClass.getDeclaredMethod("y", String::class.java)
                module.hook(isInWhitelistMethod, ConfigIsInWhitelistHooker::class.java)
                OmniCloneLog.i("[sps] hooked com.vivo.doubleinstance.ConfigHelper.y(String)")
            }.onFailure { t ->
                OmniCloneLog.w("[sps] failed to hook ConfigHelper.y(String)", t)
            }

            runCatching {
                val getPkgNameListMethod = configHelperClass.getDeclaredMethod("t")
                module.hook(getPkgNameListMethod, ConfigGetPkgListHooker::class.java)
                OmniCloneLog.i("[sps] hooked com.vivo.doubleinstance.ConfigHelper.t()")
            }.onFailure { t ->
                OmniCloneLog.w("[sps] failed to hook ConfigHelper.t()", t)
            }
        }.onFailure { t ->
            OmniCloneLog.w("[sps] failed to locate ConfigHelper, degrading safely", t)
        }
    }

    @XposedHooker
    class SettingsEligibilityHooker : XposedInterface.Hooker {
        companion object {
            @JvmStatic
            @BeforeInvocation
            fun before(callback: XposedInterface.BeforeHookCallback) {
                runCatching {
                    val type = callback.args.getOrNull(0) as? Int ?: return
                    if (type != 0 && type != 1) return

                    val pkg = callback.args.getOrNull(1) as? String
                    if (pkg.isNullOrEmpty() || pkg == OmniCloneLog.SELF_DOUBLE_INSTANCE_PKG) {
                        return
                    }

                    val pm = managerPmField?.get(callback.thisObject) as? PackageManager ?: return
                    val appInfo = try {
                        pm.getApplicationInfo(pkg, 0)
                    } catch (_: PackageManager.NameNotFoundException) {
                        // Allow PACKAGE_REMOVED refresh in c$h for packages we previously unlocked.
                        if (type == 0 && allowedSettingsPkgs.remove(pkg)) {
                            callback.returnAndSkip(true)
                        }
                        return
                    }

                    if (OmniCloneLog.isSystemApp(appInfo)) {
                        return
                    }

                    allowedSettingsPkgs.add(pkg)
                    OmniCloneLog.logAllowOnce("doubleinstance:ui", pkg)
                    callback.returnAndSkip(true)
                }.onFailure { t ->
                    OmniCloneLog.e("[doubleinstance:ui] error in SettingsEligibilityHooker", t)
                }
            }
        }
    }

    @XposedHooker
    class ConfigIsInWhitelistHooker : XposedInterface.Hooker {
        companion object {
            @JvmStatic
            @BeforeInvocation
            fun before(callback: XposedInterface.BeforeHookCallback) {
                runCatching {
                    val pkg = callback.args.getOrNull(0) as? String
                    if (pkg.isNullOrEmpty() || pkg == OmniCloneLog.SELF_DOUBLE_INSTANCE_PKG) {
                        return
                    }

                    val ctx = configContextField?.get(null) as? Context ?: return
                    val appInfo = try {
                        ctx.packageManager.getApplicationInfo(pkg, 0)
                    } catch (_: PackageManager.NameNotFoundException) {
                        return
                    }

                    if (OmniCloneLog.isSystemApp(appInfo)) {
                        return
                    }

                    OmniCloneLog.logAllowOnce("sps:isInWhitelist", pkg)
                    callback.returnAndSkip(true)
                }.onFailure { t ->
                    OmniCloneLog.e("[sps] error in ConfigIsInWhitelistHooker", t)
                }
            }
        }
    }

    @XposedHooker
    class ConfigGetPkgListHooker : XposedInterface.Hooker {
        companion object {
            @JvmStatic
            @AfterInvocation
            fun after(callback: XposedInterface.AfterHookCallback) {
                runCatching {
                    val configHelper = callback.thisObject ?: return
                    val getInstalledMethod = configGetInstalledThirdPartyMethod ?: return
                    val installedThirdParty = getInstalledMethod.invoke(configHelper) as? List<*> ?: return

                    val merged = LinkedHashSet<String>()
                    val original = callback.result as? List<*>
                    if (original != null) {
                        for (item in original) {
                            if (item is String && item.isNotEmpty()) {
                                merged.add(item)
                            }
                        }
                    }

                    var addedCount = 0
                    for (item in installedThirdParty) {
                        if (item is String &&
                            item.isNotEmpty() &&
                            item != OmniCloneLog.SELF_DOUBLE_INSTANCE_PKG &&
                            merged.add(item)
                        ) {
                            addedCount++
                        }
                    }

                    if (addedCount > 0) {
                        callback.result = ArrayList(merged)
                        OmniCloneLog.i("[sps] ConfigHelper.t() merged +$addedCount third-party pkgs (total=${merged.size})")
                    }
                }.onFailure { t ->
                    OmniCloneLog.e("[sps] error in ConfigGetPkgListHooker", t)
                }
            }
        }
    }
}
