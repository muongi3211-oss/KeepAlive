package com.kinh.gmsprotect

import android.app.AppOpsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager

/**
 * Read-only, fail-closed indicators for the selected app list and detail page.
 * UNKNOWN must never be shown as permission granted, especially for Xiaomi OEM
 * battery mode and restricted MIUI AppOps reads. This class never changes settings,
 * grants permissions, or runs maintenance.
 */
object AdvancedAppStatusReader {
    const val UNKNOWN = 0
    const val VERIFIED = 1
    const val ATTENTION = 2
    const val OFF = 3
    const val SENT_UNVERIFIED = 4

    class Status(val kind: Int, val message: Int)

    class Snapshot(
        val installed: Boolean,
        val autostart: Status,
        val doze: Status,
        val battery: Status,
        val millet: Status,
        val game: Status,
        val mipush: Status
    )

    fun read(
        context: Context, entry: AdvancedAppStore.Entry,
        gameRaw: String?, gameReadOk: Boolean, milletRaw: String?, milletReadOk: Boolean
    ): Snapshot {
        val installed = AdvancedAppProtector.isInstalled(context, entry.pkg)
        val autostart = if (installed) autostart(context, entry.pkg) else unknown()
        val doze = if (installed) doze(context, entry.pkg) else unknown()
        // Xiaomi's selected Battery Saver/No restrictions mode has no verified
        // unprivileged read API on the tested ROM. Never infer it from Android Doze.
        val battery = unknownBattery()
        val millet = if (installed) millet(entry.pkg, milletRaw, milletReadOk) else unknown()
        val game = game(entry, installed, gameRaw, gameReadOk)
        val mipush = mipush(context, entry, installed)
        return Snapshot(installed, autostart, doze, battery, millet, game, mipush)
    }

    private fun unknown(): Status = Status(UNKNOWN, R.string.adv_unknown)
    private fun unknownBattery(): Status {
        return Status(UNKNOWN, R.string.adv_xiaomi_battery_unverified)
    }

    /** Xiaomi-private operation 10008; non-allow or blocked reads aren't assumed OK. */
    private fun autostart(c: Context, pkg: String): Status {
        try {
            val app = c.applicationContext
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                app.packageManager.getApplicationInfo(
                    pkg,
                    PackageManager.ApplicationInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                app.packageManager.getApplicationInfo(pkg, 0)
            }
            val ops = app.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return unknown()
            val method = AppOpsManager::class.java.getDeclaredMethod(
                "checkOpNoThrow",
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                String::class.java
            )
            method.isAccessible = true
            val result = method.invoke(ops, 10008, info.uid, pkg)
            if (result !is Int) return unknown()
            return when (result) {
                AppOpsManager.MODE_ALLOWED -> Status(VERIFIED, R.string.adv_auto_allowed)
                AppOpsManager.MODE_IGNORED, AppOpsManager.MODE_ERRORED -> Status(ATTENTION, R.string.adv_denied)
                else -> unknown()
            }
        } catch (_: Throwable) {
            // OEM reflection/access restriction is UNKNOWN, never a negative result.
            return unknown()
        }
    }

    /**
     * MILLET_NO_RESTRICT_APP is Xiaomi's separate no-freeze list, not the
     * SecurityCenter battery mode. Exact token matching only.
     */
    private fun millet(pkg: String, raw: String?, readable: Boolean): Status {
        if (!readable || raw == null) return Status(UNKNOWN, R.string.adv_millet_unknown)
        for (token in raw.split("[,;\n\t]".toRegex()).dropLastWhile { it.isEmpty() }.toTypedArray()) {
            if (pkg == token.trim()) return Status(VERIFIED, R.string.adv_millet_present)
        }
        return Status(ATTENTION, R.string.adv_millet_absent)
    }

    /** Android's public Doze exemption, explicitly NOT Xiaomi battery mode. */
    private fun doze(c: Context, pkg: String): Status {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return unknown()
        return try {
            val pm = c.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
                ?: return unknown()
            if (pm.isIgnoringBatteryOptimizations(pkg)) {
                Status(VERIFIED, R.string.adv_doze_exempt)
            } else {
                Status(ATTENTION, R.string.adv_not_exempt)
            }
        } catch (_: Throwable) {
            unknown()
        }
    }

    private fun game(
        entry: AdvancedAppStore.Entry,
        installed: Boolean,
        @Suppress("UNUSED_PARAMETER") raw: String?,
        @Suppress("UNUSED_PARAMETER") readable: Boolean
    ): Status {
        if (!entry.enabled) return Status(OFF, R.string.adv_off)
        if (!installed) return Status(ATTENTION, R.string.adv_app_missing)
        if (entry.pkg.indexOf('_') >= 0) return Status(ATTENTION, R.string.adv_game_unsupported)
        return Status(OFF, R.string.adv_off)
    }

    private fun mipush(c: Context, entry: AdvancedAppStore.Entry, installed: Boolean): Status {
        if (!entry.enabled) return Status(OFF, R.string.adv_off)
        if (!installed) return Status(ATTENTION, R.string.adv_app_missing)
        if (AdvancedAppStore.lastMiPushAttempt(c, entry.pkg) == 0L) {
            return Status(UNKNOWN, R.string.adv_mipush_waiting)
        }
        return if (AdvancedAppStore.lastMiPushSent(c, entry.pkg)) {
            Status(SENT_UNVERIFIED, R.string.adv_mipush_sent)
        } else {
            Status(ATTENTION, R.string.adv_mipush_failed)
        }
    }
}
