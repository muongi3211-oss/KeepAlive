package com.kinh.gmsprotect

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log

/**
 * Best-effort maintenance for EXPLICITLY selected third-party packages.
 * Game Allowlist (GameWatch) integration has been removed to cut background wakeups.
 * MiPush uses an unacknowledged broadcast: "sent" is NOT "Xiaomi accepted".
 */
object AdvancedAppProtector {
    private const val TAG = "AdvancedApps"

    @Synchronized
    fun maintain(context: Context, reason: String) {
        val app = context.applicationContext
        val rows = AdvancedAppStore.list(app)
        var requests = 0

        for (e in rows) {
            if (!e.enabled) continue
            if (!isInstalled(app, e.pkg)) {
                Log.i(TAG, "SKIP missing app=" + e.pkg)
                continue
            }
            // Same action/payload as before, without FCM reconnect or
            // GMS compatibility evidence changes. Broadcast is not an ack.
            try {
                val request = Intent("com.xiaomi.mipush.RECEIVE_MESSAGE").apply {
                    setPackage("com.miui.securitycenter")
                    putExtra("message_type", "push_whitelist")
                    putExtra("package_name", e.pkg)
                }
                app.sendBroadcast(request)
                AdvancedAppStore.noteMiPush(app, e.pkg, true, null)
                requests++
            } catch (error: Throwable) {
                AdvancedAppStore.noteMiPush(app, e.pkg, false, error.toString())
                Log.w(TAG, "MiPush request failed pkg=" + e.pkg, error)
            }
        }

        Log.i(
            TAG,
            "MAINTAIN " + reason + " rows=" + rows.size + " mipushRequestsSent=" + requests
        )
    }

    fun isInstalled(c: Context, pkg: String): Boolean {
        return try {
            val app = c.applicationContext
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                app.packageManager.getApplicationInfo(
                    pkg,
                    PackageManager.ApplicationInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                app.packageManager.getApplicationInfo(pkg, 0)
            }
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        } catch (error: Throwable) {
            Log.w(TAG, "Package check unavailable: $pkg", error)
            false
        }
    }

    fun gameStatus(c: Context, pkg: String): String {
        if (pkg.indexOf('_') >= 0) return "unsupported"
        if (!isInstalled(c, pkg)) return "missing"
        return "disabled_game_watch"
    }
}
