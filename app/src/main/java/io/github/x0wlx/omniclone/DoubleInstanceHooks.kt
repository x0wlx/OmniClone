package io.github.x0wlx.omniclone

import android.content.Context
import android.content.pm.PackageManager
import io.github.libxposed.api.XposedInterface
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
    private val allowedSettingsPkgs = ConcurrentHashMap.newKeySet<String>()

    fun installUiHooks(module: XposedInterface, classLoader: ClassLoader) {
        runCatching {
            val managerClass = classLoader.loadClass("com.vivo.doubleinstance.c")
            val managerPmField = managerClass.getDeclaredField("j").apply { isAccessible = true }

            val targetMethod = managerClass.getDeclaredMethod(
                "N",
                Int::class.javaPrimitiveType,
                String::class.java
            )
            module.hook(targetMethod)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val shouldAllow = try {
                        val type = chain.args.getOrNull(0) as? Int
                        val pkg = chain.args.getOrNull(1) as? String
                        if ((type != 0 && type != 1) ||
                            pkg.isNullOrEmpty() ||
                            pkg == OmniCloneLog.SELF_DOUBLE_INSTANCE_PKG
                        ) {
                            false
                        } else {
                            val pm = managerPmField.get(chain.thisObject) as? PackageManager
                            if (pm == null) {
                                false
                            } else {
                                val appInfo = try {
                                    pm.getApplicationInfo(pkg, 0)
                                } catch (_: PackageManager.NameNotFoundException) {
                                    null
                                }

                                if (appInfo == null) {
                                    // Allow PACKAGE_REMOVED refresh in c$h for packages we previously unlocked.
                                    type == 0 && allowedSettingsPkgs.remove(pkg)
                                } else if (OmniCloneLog.isSystemApp(appInfo)) {
                                    false
                                } else {
                                    allowedSettingsPkgs.add(pkg)
                                    OmniCloneLog.logAllowOnce("doubleinstance:ui", pkg)
                                    true
                                }
                            }
                        }
                    } catch (t: Throwable) {
                        OmniCloneLog.e("[doubleinstance:ui] error in SettingsEligibilityHooker", t)
                        false
                    }
                    if (shouldAllow) true else chain.proceed()
                }
            OmniCloneLog.i("[doubleinstance:ui] hooked com.vivo.doubleinstance.c.N(int, String)")
        }.onFailure { t ->
            OmniCloneLog.w("[doubleinstance:ui] failed to hook c.N, degrading safely", t)
        }
    }

    fun installSpsHooks(module: XposedInterface, classLoader: ClassLoader) {
        runCatching {
            val configHelperClass = classLoader.loadClass("com.vivo.doubleinstance.ConfigHelper")
            val configContextField = configHelperClass.getDeclaredField("X").apply { isAccessible = true }
            val configGetInstalledThirdPartyMethod = configHelperClass.getDeclaredMethod("p").apply {
                isAccessible = true
            }

            runCatching {
                val isInWhitelistMethod = configHelperClass.getDeclaredMethod("y", String::class.java)
                module.hook(isInWhitelistMethod)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val shouldAllow = try {
                            val pkg = chain.args.getOrNull(0) as? String
                            if (pkg.isNullOrEmpty() || pkg == OmniCloneLog.SELF_DOUBLE_INSTANCE_PKG) {
                                false
                            } else {
                                val ctx = configContextField.get(null) as? Context
                                if (ctx == null) {
                                    false
                                } else {
                                    val appInfo = try {
                                        ctx.packageManager.getApplicationInfo(pkg, 0)
                                    } catch (_: PackageManager.NameNotFoundException) {
                                        null
                                    }

                                    if (appInfo == null || OmniCloneLog.isSystemApp(appInfo)) {
                                        false
                                    } else {
                                        OmniCloneLog.logAllowOnce("sps:isInWhitelist", pkg)
                                        true
                                    }
                                }
                            }
                        } catch (t: Throwable) {
                            OmniCloneLog.e("[sps] error in ConfigIsInWhitelistHooker", t)
                            false
                        }
                        if (shouldAllow) true else chain.proceed()
                    }
                OmniCloneLog.i("[sps] hooked com.vivo.doubleinstance.ConfigHelper.y(String)")
            }.onFailure { t ->
                OmniCloneLog.w("[sps] failed to hook ConfigHelper.y(String)", t)
            }

            runCatching {
                val getPkgNameListMethod = configHelperClass.getDeclaredMethod("t")
                module.hook(getPkgNameListMethod)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val original = chain.proceed()
                        try {
                            val configHelper = chain.thisObject ?: return@intercept original
                            val installedThirdParty = configGetInstalledThirdPartyMethod
                                .invoke(configHelper) as? List<*>
                                ?: return@intercept original

                            val merged = LinkedHashSet<String>()
                            val originalList = original as? List<*>
                            if (originalList != null) {
                                for (item in originalList) {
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
                                OmniCloneLog.i(
                                    "[sps] ConfigHelper.t() merged +$addedCount third-party pkgs (total=${merged.size})"
                                )
                                ArrayList(merged)
                            } else {
                                original
                            }
                        } catch (t: Throwable) {
                            OmniCloneLog.e("[sps] error in ConfigGetPkgListHooker", t)
                            original
                        }
                    }
                OmniCloneLog.i("[sps] hooked com.vivo.doubleinstance.ConfigHelper.t()")
            }.onFailure { t ->
                OmniCloneLog.w("[sps] failed to hook ConfigHelper.t()", t)
            }
        }.onFailure { t ->
            OmniCloneLog.w("[sps] failed to locate ConfigHelper, degrading safely", t)
        }
    }
}
