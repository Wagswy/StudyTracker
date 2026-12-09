package com.example.studytracker

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast

class StudyDeviceAdminReceiver : DeviceAdminReceiver() {

    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        Toast.makeText(context, "StudyTracker Device Admin Enabled", Toast.LENGTH_SHORT).show()
        val protection = DeviceProtectionManager(context.applicationContext)
        if (protection.isDeviceOwner()) {
            protection.applyDeviceOwnerRestrictions()
        }
        TelemetryHelper(context.applicationContext).syncReportToFirebase(
            tamperAlert = "OK - Normal"
        )
    }

    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        val protection = DeviceProtectionManager(context.applicationContext)
        if (!protection.isMaintenanceModeActive()) {
            TelemetryHelper(context.applicationContext).syncReportToFirebase(
                tamperAlert = "🚨 CRITICAL: Student attempted to disable Device Admin!"
            )
        }
        return "Disabling StudyTracker Device Admin is prohibited on school tablets and has been reported to teachers."
    }

    override fun onDisabled(context: Context, intent: Intent) {
        super.onDisabled(context, intent)
        Toast.makeText(context, "StudyTracker Device Admin Disabled", Toast.LENGTH_SHORT).show()
        TelemetryHelper(context.applicationContext).syncReportToFirebase(
            tamperAlert = "🚨 CRITICAL: Device Admin was DISABLED on student tablet!"
        )
    }
}
