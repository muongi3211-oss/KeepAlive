package com.kinh.gmsprotect

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.util.Log

/** Public Android evidence only; it cannot read Xiaomi PowerKeeper bgControl. */
object BatterySetupState {
    private const val TAG = "BatterySetupState"

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return false
        return try {
            val app = context.applicationContext
            val pm = app.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm != null && pm.isIgnoringBatteryOptimizations(app.packageName)
        } catch (t: Throwable) {
            Log.w(TAG, "isIgnoringBatteryOptimizations unavailable", t)
            false
        }
    }

    fun isBackgroundRestricted(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        return try {
            val app = context.applicationContext
            val am = app.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            @Suppress("DEPRECATION")
            am != null && am.isBackgroundRestricted
        } catch (t: Throwable) {
            Log.w(TAG, "isBackgroundRestricted unavailable", t)
            false
        }
    }
}
