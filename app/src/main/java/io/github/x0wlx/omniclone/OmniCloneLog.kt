package io.github.x0wlx.omniclone

import android.content.pm.ApplicationInfo
import android.util.Log
import java.util.concurrent.ConcurrentHashMap

internal object OmniCloneLog {
    const val TAG = "OmniClone"
    const val SELF_DOUBLE_INSTANCE_PKG = "com.vivo.doubleinstance"

    private val loggedAllows = ConcurrentHashMap.newKeySet<String>()

    fun i(msg: String) {
        runCatching { Log.i(TAG, msg) }
    }

    fun w(msg: String, tr: Throwable? = null) {
        runCatching {
            if (tr != null) Log.w(TAG, msg, tr) else Log.w(TAG, msg)
        }
    }

    fun e(msg: String, tr: Throwable? = null) {
        runCatching {
            if (tr != null) Log.e(TAG, msg, tr) else Log.e(TAG, msg)
        }
    }

    fun logAllowOnce(scope: String, pkg: String) {
        if (loggedAllows.add("$scope:$pkg")) {
            i("[$scope] allow third-party pkg=$pkg")
        }
    }

    /**
     * Matches native vivo system-app predicate in com.vivo.doubleinstance.c.O()
     * and f0.b.f(): (flags & FLAG_SYSTEM) != 0 || (flags & FLAG_UPDATED_SYSTEM_APP) != 0 || uid < 10000.
     */
    fun isSystemApp(info: ApplicationInfo?): Boolean {
        if (info == null) return true
        val flags = info.flags
        return (flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
            (flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0 ||
            info.uid < 10000
    }
}
