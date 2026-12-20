package com.kinh.gmsprotect

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_LOCKED_BOOT_COMPLETED &&
            action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_USER_UNLOCKED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }

        val app = context.applicationContext
        // Dùng goAsync() để xin hệ thống thêm thời gian xử lý mà không block giao diện.
        val pending = goAsync()

        Thread {
            try {
                // 1. Phục hồi cấu hình ứng dụng nâng cao & dọn dẹp nền cũ sau khi mở khóa/cập nhật
                if (action != Intent.ACTION_LOCKED_BOOT_COMPLETED) {
                    try {
                        AdvancedAppProtector.maintain(app, "BOOT_$action")
                    } catch (_: Throwable) {
                    }
                    try {
                        LegacyBackgroundCleanup.runOnce(app)
                    } catch (_: Throwable) {
                    }
                }

                // 2. Vá lại MILLET whitelist (Settings.System) và MiPush Protect
                MilletNoRestrict.ensureGms(app)
                GmsProtector.sendHyperOsProtectionRequest(app)

                // 3. Đặt lại JobScheduler watcher theo dõi MILLET_NO_RESTRICT_APP
                MilletWatchScheduler.schedule(app)
            } catch (_: Throwable) {
                // Bỏ qua lỗi để đảm bảo quá trình khởi động an toàn.
            } finally {
                pending.finish()
            }
        }.start()
    }
}
