package com.kinh.gmsprotect

import android.app.job.JobParameters
import android.app.job.JobService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log

/**
 * Event-driven MILLET repair service.
 *
 * JobScheduler/system_server watches MILLET_NO_RESTRICT_APP. When PowerKeeper
 * rebuilds that setting, this job is started without any polling loop. The job
 * writes only when GMS, Play Store, or GMS Protect itself is missing, then
 * immediately returns and rearms the one-shot content watcher.
 */
class MilletWatchJobService : JobService() {
    companion object {
        private const val TAG = MilletWatchScheduler.TAG
        private const val REARM_DELAY_MS = 500L
    }

    override fun onStartJob(params: JobParameters?): Boolean {
        val app = applicationContext

        // Chuyển toàn bộ logic xuống luồng nền để tránh block Main Thread.
        Thread {
            var repairResult: MilletNoRestrict.Result? = null

            try {
                val before = MilletNoRestrict.readRaw(app)
                val hasGmsBefore = containsPackage(before, MilletNoRestrict.GMS_PACKAGE)
                val hasPlayStoreBefore = containsPackage(before, MilletNoRestrict.PLAY_STORE_PACKAGE)
                val hasProtectorBefore = containsPackage(before, app.packageName)

                val milletTriggered = isMilletTrigger(params)

                Log.i(
                    TAG,
                    "JOB TRIGGERED" +
                        " jobId=" + (params?.jobId ?: -1) +
                        " containsGms=$hasGmsBefore" +
                        " containsPlayStore=$hasPlayStoreBefore" +
                        " containsProtector=$hasProtectorBefore" +
                        " milletTriggered=$milletTriggered" +
                        " triggeredUris=" + triggeredUris(params) +
                        " current=" + safeValue(before)
                )

                // This is the strongest passive compatibility proof: system_server
                // actually delivered the MILLET content change to our dead/background app.
                if (milletTriggered) {
                    CompatibilityVerification.markWatcherTriggered(app)
                }

                if (!hasGmsBefore || !hasPlayStoreBefore || !hasProtectorBefore) {
                    // Nút thắt 1: Vá lại danh sách MILLET (Settings.System)
                    repairResult = MilletNoRestrict.ensureGms(app)

                    // Nút thắt 2: Vá lại MiPush Protect (Trung tâm bảo mật)
                    GmsProtector.sendHyperOsProtectionRequest(app)

                    val after = MilletNoRestrict.readRaw(app)
                    val hasGmsAfter = containsPackage(after, MilletNoRestrict.GMS_PACKAGE)
                    val hasPlayStoreAfter = containsPackage(after, MilletNoRestrict.PLAY_STORE_PACKAGE)
                    val hasProtectorAfter = containsPackage(after, app.packageName)

                    Log.i(
                        TAG,
                        "AUTO_REPAIR result=$repairResult" +
                            " containsGms=$hasGmsAfter" +
                            " containsPlayStore=$hasPlayStoreAfter" +
                            " containsProtector=$hasProtectorAfter" +
                            " current=" + safeValue(after)
                    )

                    // Require a real MILLET trigger, GMS missing before, and a
                    // verified write by THIS app. A concurrent external repair returning
                    // ALREADY_PRESENT must not be counted as our successful repair.
                    if (milletTriggered &&
                        !hasGmsBefore &&
                        hasGmsAfter &&
                        hasPlayStoreAfter &&
                        hasProtectorAfter &&
                        repairResult == MilletNoRestrict.Result.ADDED
                    ) {
                        CompatibilityVerification.markAutoRepairVerified(app)
                    }
                } else {
                    Log.i(TAG, "AUTO_REPAIR skipped=already_present")
                }
            } catch (t: Throwable) {
                Log.e(TAG, "JOB exception=" + errorOf(t), t)
            }

            // Every MILLET watcher run also maintains user-selected MiPush targets.
            try {
                AdvancedAppProtector.maintain(app, "MILLET_JOB")
            } catch (error: Throwable) {
                Log.w(TAG, "Advanced list maintenance failed", error)
            }

            jobFinished(params, false)

            Handler(Looper.getMainLooper()).postDelayed(
                { MilletWatchScheduler.schedule(app) },
                REARM_DELAY_MS
            )
        }.start()

        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        Log.i(TAG, "JOB STOPPED jobId=" + (params?.jobId ?: -1))
        return true
    }

    private fun isMilletTrigger(params: JobParameters?): Boolean {
        if (params == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        return try {
            val uris = params.triggeredContentUris ?: return false
            val expected = Settings.System.getUriFor(MilletNoRestrict.KEY)
            uris.any { expected == it }
        } catch (_: Throwable) {
            false
        }
    }

    private fun triggeredUris(params: JobParameters?): String {
        if (params == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return "[]"
        return try {
            params.triggeredContentUris?.contentToString() ?: "[]"
        } catch (t: Throwable) {
            "<unavailable:" + errorOf(t) + ">"
        }
    }

    private fun containsPackage(raw: String?, packageName: String?): Boolean {
        if (raw.isNullOrEmpty() || packageName.isNullOrEmpty()) return false
        for (token in raw.split(',', ';', '\n', '\t')) {
            if (packageName == token.trim()) return true
        }
        return false
    }

    private fun safeValue(value: String?): String {
        if (value.isNullOrEmpty()) return "<empty>"
        if (value.length <= 1200) return value
        return value.substring(0, 1200) + "...(len=" + value.length + ")"
    }

    private fun errorOf(t: Throwable?): String {
        if (t == null) return "unknown"
        return t.javaClass.simpleName + ":" + t.message
    }
}
