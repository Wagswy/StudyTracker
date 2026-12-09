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

    fun lockTabletNow(): Boolean {
        return if (isDeviceAdmin()) {
            try {
                dpm.lockNow()
                true
            } catch (_: Exception) {
                false
            }
        } else {
            false
        }
    }

    fun getProtectionSummary(): String {
        val adminText = if (isDeviceAdmin()) "ACTIVE" else "NOT ENABLED"
        val shieldText = when {
            isMaintenanceModeActive() -> "PAUSED (Teacher Mode: ${getMaintenanceRemainingSeconds()}s left)"
            isTamperShieldEnabled() -> "ACTIVE"
            else -> "OFF"
        }
        return "Device Admin: $adminText\nTamper Shield: $shieldText"
    }
}
import android.content.Intent
import android.os.Build
import android.os.UserManager

class DeviceProtectionManager(private val context: Context) {

    companion object {
        const val PREFS_NAME = "study_tracker_protection_prefs"
        const val KEY_TEACHER_PIN = "teacher_pin"
        const val KEY_TABLET_NAME = "tablet_name"
        const val KEY_TAMPER_SHIELD_ENABLED = "tamper_shield_enabled"
        const val KEY_LOCK_SERVICE_ENABLED = "lock_service_enabled"
        const val KEY_MAINTENANCE_UNTIL = "maintenance_until_ms"
        const val KEY_KIOSK_PACKAGES = "kiosk_allowed_packages"
        
        const val DEFAULT_PIN = "1234"
        const val UDP_DISCOVERY_PORT = 8889
        const val TCP_COMMAND_PORT = 8888
        const val MAINTENANCE_DURATION_MS = 5 * 60 * 1000L
    }

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
    val adminComponent = ComponentName(context, StudyDeviceAdminReceiver::class.java)

    fun isDeviceAdmin(): Boolean = dpm.isAdminActive(adminComponent)

    fun isDeviceOwner(): Boolean = dpm.isDeviceOwnerApp(context.packageName)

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

    fun lockTabletNow(): Boolean {
        return if (isDeviceAdmin()) {
            try {
                dpm.lockNow()
                true
            } catch (_: Exception) {
                false
            }
        } else {
            false
        }
    }

    fun applyDeviceOwnerRestrictions(): Boolean {
        if (!isDeviceOwner()) return false
        return try {
            dpm.setUninstallBlocked(adminComponent, context.packageName, true)
            dpm.addUserRestriction(adminComponent, UserManager.DISALLOW_SAFE_BOOT)
            dpm.addUserRestriction(adminComponent, UserManager.DISALLOW_FACTORY_RESET)
            dpm.addUserRestriction(adminComponent, UserManager.DISALLOW_APPS_CONTROL)
            dpm.addUserRestriction(adminComponent, UserManager.DISALLOW_ADD_USER)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                dpm.addUserRestriction(adminComponent, UserManager.DISALLOW_CONFIG_DATE_TIME)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun removeDeviceOwnerRestrictions(): Boolean {
        if (!isDeviceOwner()) return false
        return try {
            dpm.setUninstallBlocked(adminComponent, context.packageName, false)
            dpm.clearUserRestriction(adminComponent, UserManager.DISALLOW_SAFE_BOOT)
            dpm.clearUserRestriction(adminComponent, UserManager.DISALLOW_FACTORY_RESET)
            dpm.clearUserRestriction(adminComponent, UserManager.DISALLOW_APPS_CONTROL)
            dpm.clearUserRestriction(adminComponent, UserManager.DISALLOW_ADD_USER)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                dpm.clearUserRestriction(adminComponent, UserManager.DISALLOW_CONFIG_DATE_TIME)
            }
            true
        } catch (_: Exception) {
            false
        }
    }
    fun getKioskAllowedPackages(): Array<String> {
        val saved = prefs.getString(KEY_KIOSK_PACKAGES, "") ?: ""
        val extras = saved.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        return (listOf(context.packageName) + extras).distinct().toTypedArray()
    }

    fun setKioskAllowedPackages(csv: String) {
        prefs.edit().putString(KEY_KIOSK_PACKAGES, csv).apply()
    }

    fun configureKioskLockTaskPackages(): Boolean {
        if (!isDeviceOwner()) return false
        return try {
            dpm.setLockTaskPackages(adminComponent, getKioskAllowedPackages())
            true
        } catch (_: Exception) {
            false
        }
    }
    
    fun getProtectionSummary(): String {
        val adminText = if (isDeviceAdmin()) "ACTIVE" else "NOT ENABLED"
        val ownerText = if (isDeviceOwner()) "ACTIVE (Full OS Lockdown)" else "Not Provisioned (ADB optional)"
        val shieldText = when {
            isMaintenanceModeActive() -> "PAUSED (Teacher Mode: ${getMaintenanceRemainingSeconds()}s left)"
            isTamperShieldEnabled() -> "ACTIVE"
            else -> "OFF"
        }
        return "Device Admin: $adminText\nDevice Owner: $ownerText\nTamper Shield: $shieldText"
    }
}
