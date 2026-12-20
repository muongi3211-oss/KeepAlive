package com.kinh.gmsprotect

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.util.Log
import java.util.LinkedHashSet

object MilletNoRestrict {
    private const val TAG = "MilletNoRestrict"

    const val KEY = "MILLET_NO_RESTRICT_APP"
    val GMS_PACKAGE: String = GmsProtector.GMS_PACKAGE
    const val PLAY_STORE_PACKAGE = "com.android.vending"

    private const val PREFS = "millet_no_restrict_state"
    private const val PREF_LAST_GOOD = "last_good_$KEY"
    private val LOCK = Any()

    enum class Result {
        ALREADY_PRESENT,
        ADDED,
        NO_PERMISSION,
        VERIFY_FAILED,
        FAILED
    }

    fun canRead(context: Context): Boolean {
        return try {
            Settings.System.getString(context.applicationContext.contentResolver, KEY)
            true
        } catch (t: Throwable) {
            Log.w(TAG, "canRead FAILED error=" + errorOf(t))
            false
        }
    }

    fun canWrite(context: Context): Boolean {
        return try {
            val app = context.applicationContext
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
                app.checkCallingOrSelfPermission(android.Manifest.permission.WRITE_SETTINGS) ==
                    PackageManager.PERMISSION_GRANTED
            } else {
                Settings.System.canWrite(app)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "canWrite FAILED error=" + errorOf(t))
            false
        }
    }

    fun containsGms(context: Context): Boolean = containsPackage(context, GMS_PACKAGE)
    fun containsPlayStore(context: Context): Boolean = containsPackage(context, PLAY_STORE_PACKAGE)
    fun containsSelf(context: Context): Boolean {
        val app = context.applicationContext
        return containsPackage(app, app.packageName)
    }

    fun containsPackage(context: Context, packageName: String): Boolean {
        return try {
            val raw = Settings.System.getString(context.applicationContext.contentResolver, KEY)
            parse(raw).contains(packageName)
        } catch (_: Throwable) {
            false
        }
    }

    // Cung cấp đồng thời applyProtection và ensureGms để tương thích mọi tệp gọi
    fun applyProtection(context: Context): Result = ensureGms(context)

    fun ensureGms(context: Context): Result {
        val app = context.applicationContext
        if (!canWrite(app)) return Result.NO_PERMISSION

        synchronized(LOCK) {
            return try {
                val resolver = app.contentResolver
                val before = Settings.System.getString(resolver, KEY)
                val packages = parse(before)

                val hasGms = packages.contains(GMS_PACKAGE)
                val hasPlayStore = packages.contains(PLAY_STORE_PACKAGE)
                val hasSelf = packages.contains(app.packageName)

                if (hasGms && hasPlayStore && hasSelf) {
                    rememberLastGood(app, packages)
                    return Result.ALREADY_PRESENT
                }

                if (packages.isEmpty()) {
                    val cached = parse(readLastGood(app))
                    if (cached.isNotEmpty()) {
                        packages.addAll(cached)
                    }
                }

                packages.add(GMS_PACKAGE)
                packages.add(PLAY_STORE_PACKAGE)
                packages.add(app.packageName)
                val merged = packages.joinToString(",")

                val writeAccepted = Settings.System.putString(resolver, KEY, merged)
                if (!writeAccepted) return Result.FAILED

                val after = Settings.System.getString(resolver, KEY)
                val verified = parse(after)
                if (!verified.contains(GMS_PACKAGE) ||
                    !verified.contains(PLAY_STORE_PACKAGE) ||
                    !verified.contains(app.packageName)
                ) {
                    return Result.VERIFY_FAILED
                }

                rememberLastGood(app, verified)
                Result.ADDED
            } catch (_: Throwable) {
                Result.FAILED
            }
        }
    }

    fun readRaw(context: Context): String {
        return try {
            Settings.System.getString(context.applicationContext.contentResolver, KEY).orEmpty()
        } catch (_: Throwable) {
            ""
        }
    }

    private fun prefsContext(context: Context): Context {
        val app = context.applicationContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            try {
                return app.createDeviceProtectedStorageContext()
            } catch (_: Throwable) {
            }
        }
        return app
    }

    private fun readLastGood(context: Context): String? {
        return try {
            val prefs = prefsContext(context).getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            prefs.getString(PREF_LAST_GOOD, null)
        } catch (_: Throwable) {
            null
        }
    }

    private fun rememberLastGood(context: Context, packages: LinkedHashSet<String>) {
        if (packages.isEmpty()) return
        val normalized = packages.joinToString(",")
        try {
            val prefs = prefsContext(context).getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val old = prefs.getString(PREF_LAST_GOOD, null)
            if (normalized != old) {
                prefs.edit().putString(PREF_LAST_GOOD, normalized).apply()
            }
        } catch (_: Throwable) {
        }
    }

    private fun parse(raw: String?): LinkedHashSet<String> {
        val out = LinkedHashSet<String>()
        if (raw.isNullOrBlank()) return out
        val normalized = raw.replace(';', ',').replace('\n', ',').replace('\t', ',')
        for (token in normalized.split(",")) {
            val value = token.trim()
            if (value.isNotEmpty()) out.add(value)
        }
        return out
    }

    private fun errorOf(t: Throwable?): String {
        if (t == null) return "unknown"
        return t.javaClass.simpleName + ":" + t.message
    }
}
