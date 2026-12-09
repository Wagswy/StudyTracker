package com.example.studytracker

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

class BootAndUnlockReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val appContext = context.applicationContext
        val protection = DeviceProtectionManager(appContext)

        when (action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                if (protection.isLockServiceEnabled()) {
                    try {
                        ContextCompat.startForegroundService(
                            appContext,
                            Intent(appContext, StudentLockService::class.java)
                        )
                    } catch (_: Exception) {
                    }
                }
                if (protection.isTabletLocked()) {
                    protection.showLockScreen()
                }
                TelemetryHelper(appContext).syncReportToFirebase(
                    tamperAlert = "🔄 Tablet Rebooted / Restarted"
                )
            }

            Intent.ACTION_USER_PRESENT -> {
                if (protection.isTabletLocked()) {
                    protection.showLockScreen()
                }
                TelemetryHelper(appContext).syncReportToFirebase()
            }
        }
    }
}
