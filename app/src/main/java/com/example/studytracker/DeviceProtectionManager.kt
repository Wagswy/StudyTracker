package com.example.studytracker

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build

class DeviceProtectionManager(private val context: Context) {

    companion object {
        const val PREFS_NAME = "study_tracker_protection_prefs"
        const val KEY_TEACHER_PIN = "teacher_pin"
        const val KEY_TABLET_NAME = "tablet_name"
        const val KEY_TAMPER_SHIELD_ENABLED = "tamper_shield_enabled"
        const val KEY_LOCK_SERVICE_ENABLED = "lock_service_enabled"
        const val KEY_MAINTENANCE_UNTIL = "maintenance_until_ms"
        const val KEY_IS_LOCKED = "tablet_is_locked"

        const val DEFAULT_PIN = "1234"
        const val UDP_DISCOVERY_PORT = 8889
        const val TCP_COMMAND_PORT = 8888
        const val MAINTENANCE_DURATION_MS = 5 * 60 * 1000L
    }

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
    val adminComponent = ComponentName(context, StudyDeviceAdminReceiver::class.java)

    fun isDeviceAdmin(): Boolean = dpm.isAdminActive(adminComponent)

    fun getTeacherPin(): String = prefs.getString(KEY_TEACHER_PIN, DEFAULT_PIN) ?: DEFAULT_PIN

    fun setTeacherPin(pin: String) {
        prefs.edit().putString(KEY_TEACHER_PIN, pin).apply()
    }

    fun getTabletName(): String = prefs.getString(KEY_TABLET_NAME, Build.MODEL) ?: Build.MODEL

    fun setTabletName(name: String) {
        prefs.edit().putString(KEY_TABLET_NAME, name).apply()
    }

    fun isTamperShieldEnabled(): Boolean = prefs.getBoolean(KEY_TAMPER_SHIELD_ENABLED, true)

    fun setTamperShieldEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_TAMPER_SHIELD_ENABLED, enabled).apply()
    }

    fun isLockServiceEnabled(): Boolean = prefs.getBoolean(KEY_LOCK_SERVICE_ENABLED, false)

    fun setLockServiceEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_LOCK_SERVICE_ENABLED, enabled).apply()
    }

    fun isTabletLocked(): Boolean = prefs.getBoolean(KEY_IS_LOCKED, false)

    fun setTabletLocked(locked: Boolean) {
        prefs.edit().putBoolean(KEY_IS_LOCKED, locked).apply()
    }

    fun enableMaintenanceMode(durationMs: Long = MAINTENANCE_DURATION_MS) {
        prefs.edit().putLong(KEY_MAINTENANCE_UNTIL, System.currentTimeMillis() + durationMs).apply()
    }

    fun disableMaintenanceMode() {
        prefs.edit().putLong(KEY_MAINTENANCE_UNTIL, 0L).apply()
    }

    fun isMaintenanceModeActive(): Boolean {
        return System.currentTimeMillis() < prefs.getLong(KEY_MAINTENANCE_UNTIL, 0L)
    }

    fun getMaintenanceRemainingSeconds(): Long {
        val remaining = prefs.getLong(KEY_MAINTENANCE_UNTIL, 0L) - System.currentTimeMillis()
        return if (remaining > 0) remaining / 1000L else 0L
    }

    fun createEnableDeviceAdminIntent(): Intent {
        return Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent)
            putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "Required to prevent unauthorized uninstall and allow teachers to lock this school tablet."
            )
        }
    }

    fun showLockScreen() {
        try {
            val intent = Intent(context, LockOverlayActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                )
            }
            context.startActivity(intent)
        } catch (_: Exception) {
        }
    }

    fun triggerFullLock(): Boolean {
        setTabletLocked(true)
        showLockScreen()
        return true
    }

    fun unlockTablet() {
        setTabletLocked(false)
        try {
            val intent = Intent(LockOverlayActivity.ACTION_UNLOCK_BROADCAST).apply {
                setPackage(context.packageName)
            }
            context.sendBroadcast(intent)
        } catch (_: Exception) {
        }
    }

    fun lockTabletNow(): Boolean {
        return triggerFullLock()
    }

    fun getProtectionSummary(): String {
        val adminText = if (isDeviceAdmin()) "ACTIVE" else "NOT ENABLED"
        val shieldText = when {
            isMaintenanceModeActive() -> "PAUSED (Teacher Mode: ${getMaintenanceRemainingSeconds()}s left)"
            isTamperShieldEnabled() -> "ACTIVE"
            else -> "OFF"
        }
        val lockText = if (isTabletLocked()) "LOCKED" else "Unlocked"
        return "Device Admin: $adminText\nTamper Shield: $shieldText | Screen: $lockText"
    }
}
