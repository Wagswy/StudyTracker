package com.example.studytracker

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.net.Inet4Address
import java.net.NetworkInterface

class MainActivity : AppCompatActivity() {

    private lateinit var telemetryHelper: TelemetryHelper
    private lateinit var protection: DeviceProtectionManager
    private lateinit var outputText: TextView
    private lateinit var statusBanner: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        telemetryHelper = TelemetryHelper(this)
        protection = DeviceProtectionManager(this)

        requestNotificationPermissionIfNeeded()

        val rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 32, 32, 32)
        }

        statusBanner = TextView(this).apply {
            textSize = 13f
            setPadding(0, 0, 0, 16)
        }

        val btnGrantUsage = Button(this).apply {
            text = "1. Grant Usage Access (Screen Time & Apps)"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            }
        }

        val btnEnableAccessibility = Button(this).apply {
            text = "2. Enable Background Engine (Accessibility)"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }

        val btnRefreshAndSync = Button(this).apply {
            text = "3. Refresh Screen & Sync Now"
            setOnClickListener {
                renderAndSync()
            }
        }

        val btnEnableDeviceAdmin = Button(this).apply {
            text = "4. Enable Device Admin (Anti-Uninstall & Lock)"
            setOnClickListener {
                startActivity(protection.createEnableDeviceAdminIntent())
            }
        }

        val btnStartLockService = Button(this).apply {
            text = "5. Start Classroom Lock Service (Wi-Fi + Shield)"
            setOnClickListener {
                if (!protection.isDeviceAdmin()) {
                    Toast.makeText(
                        this@MainActivity,
                        "Please enable Device Admin (Step 4) first.",
                        Toast.LENGTH_LONG
                    ).show()
                    return@setOnClickListener
                }
                protection.setTamperShieldEnabled(true)
                protection.setLockServiceEnabled(true)
                ContextCompat.startForegroundService(
                    this@MainActivity,
                    Intent(this@MainActivity, StudentLockService::class.java)
                )
                updateStatusBanner()
                Toast.makeText(
                    this@MainActivity,
                    "Classroom Protection & Lock Service started (IP: ${getLocalIpAddress()})",
                    Toast.LENGTH_LONG
                ).show()
            }
        }

        val btnDeviceOwnerLockdown = Button(this).apply {
            text = "6. Apply Full Device Owner Lockdown (Free Knox Alt)"
            setOnClickListener {
                if (protection.isDeviceOwner()) {
                    val ok = protection.applyDeviceOwnerRestrictions()
                    Toast.makeText(
                        this@MainActivity,
                        if (ok) "Full OS Lockdown applied (Uninstall, Safe Mode, Factory Reset & Force Stop blocked)!"
                        else "Could not apply all restrictions.",
                        Toast.LENGTH_LONG
                    ).show()
                    updateStatusBanner()
                } else {
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle("Free Device Owner Setup (One-Time ADB)")
                        .setMessage(
                            "Standard Device Admin + Accessibility Tamper Shield are already available without a PC.\n\n" +
                                "To permanently hard-block Uninstall, Safe Mode reboot, Factory Reset, and Force Stop at the Android OS level (like Knox Manage, for free), connect this tablet to a PC once (with no Google accounts signed in yet) and run:\n\n" +
                                "adb shell dpm set-device-owner com.example.studytracker/.StudyDeviceAdminReceiver\n\n" +
                                "Then tap this button again."
                        )
                        .setPositiveButton("OK", null)
                        .show()
                }
            }
        }

        val btnTeacherMode = Button(this).apply {
            text = "7. Teacher Mode (Remote Lock / PIN / Unlock)"
            setOnClickListener {
                promptTeacherPin {
                    showTeacherMenu()
                }
            }
        }

        outputText = TextView(this).apply {
            textSize = 13f
            setPadding(0, 24, 0, 24)
        }

        val scrollView = ScrollView(this).apply {
            addView(outputText)
        }

        rootLayout.addView(statusBanner)
        rootLayout.addView(btnGrantUsage)
        rootLayout.addView(btnEnableAccessibility)
        rootLayout.addView(btnRefreshAndSync)
        rootLayout.addView(btnEnableDeviceAdmin)
        rootLayout.addView(btnStartLockService)
        rootLayout.addView(btnDeviceOwnerLockdown)
        rootLayout.addView(btnTeacherMode)
        rootLayout.addView(scrollView)

        setContentView(rootLayout)
        renderAndSync()
    }

    override fun onResume() {
        super.onResume()
        updateStatusBanner()
    }

    private fun updateStatusBanner() {
        val serviceState = if (protection.isLockServiceEnabled()) "Running" else "Stopped"
        statusBanner.text = "${protection.getProtectionSummary()}\n" +
            "Lock Service: $serviceState | Tablet IP: ${getLocalIpAddress()} | Name: ${protection.getTabletName()}"
    }

    private fun renderAndSync() {
        updateStatusBanner()
        outputText.text = telemetryHelper.buildFormattedTextReport()
        telemetryHelper.syncReportToFirebase { success ->
            runOnUiThread {
                val msg = if (success) "Synced to Cloud!" else "Local view updated"
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun promptTeacherPin(onSuccess: () -> Unit) {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            hint = "Enter Teacher PIN (default: 1234)"
        }

        AlertDialog.Builder(this)
            .setTitle("Teacher Access")
            .setMessage("Enter the Classroom Teacher PIN.")
            .setView(input)
            .setPositiveButton("Unlock") { _, _ ->
                if (input.text.toString().trim() == protection.getTeacherPin()) {
                    onSuccess()
                } else {
                    Toast.makeText(this, "Incorrect PIN", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showTeacherMenu() {
        val options = arrayOf(
            "Open Teacher Remote Lock Controller (Wi-Fi)",
            "Enable 5-Min Teacher Maintenance Mode (Pause Tamper Shield)",
            "Stop Classroom Lock Service",
            "Set Tablet Name & Teacher PIN",
            "Remove Device Owner OS Restrictions (For Servicing)",
            "Start Study Kiosk Mode (Lock Task / Screen Pin)",
            "Exit Study Kiosk Mode",
            "Configure Allowed Study Kiosk Apps"
        )

        AlertDialog.Builder(this)
            .setTitle("Teacher Controls")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> startActivity(Intent(this, TeacherControlActivity::class.java))
                    1 -> {
                        protection.enableMaintenanceMode()
                        updateStatusBanner()
                        Toast.makeText(
                            this,
                            "Maintenance Mode active for 5 minutes (Tamper Shield paused).",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                    2 -> {
                        protection.setLockServiceEnabled(false)
                        stopService(Intent(this, StudentLockService::class.java))
                        updateStatusBanner()
                        Toast.makeText(this, "Classroom Lock Service stopped.", Toast.LENGTH_SHORT).show()
                    }
                    3 -> showNameAndPinDialog()
                    4 -> {
                        if (protection.removeDeviceOwnerRestrictions()) {
                            Toast.makeText(this, "Device Owner restrictions removed.", Toast.LENGTH_LONG).show()
                        } else {
                            Toast.makeText(this, "App is not currently Device Owner.", Toast.LENGTH_SHORT).show()
                        }
                        updateStatusBanner()
                    }
                5 -> startStudyKioskMode()
                6 -> stopStudyKioskMode()
                7 -> showKioskAppsDialog()
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }
    private fun startStudyKioskMode() {
        if (protection.isDeviceOwner()) {
            protection.configureKioskLockTaskPackages()
        }
        try {
            startLockTask()
            Toast.makeText(
                this,
                if (protection.isDeviceOwner()) "Study Kiosk Mode active (PIN required to exit)."
                else "Screen Pinning started (provision Device Owner for full lock-task kiosk).",
                Toast.LENGTH_LONG
            ).show()
        } catch (_: Exception) {
            Toast.makeText(this, "Could not start Kiosk Mode on this device.", Toast.LENGTH_LONG).show()
        }
    }

    private fun stopStudyKioskMode() {
        try {
            stopLockTask()
            Toast.makeText(this, "Exited Study Kiosk Mode.", Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            Toast.makeText(this, "Tablet is not currently in Kiosk Mode.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showKioskAppsDialog() {
        val current = protection.getKioskAllowedPackages()
            .filter { it != packageName }
            .joinToString(", ")
        val input = EditText(this).apply {
            hint = "Comma-separated package names (e.g. com.android.chrome)"
            setText(current)
        }
        AlertDialog.Builder(this)
            .setTitle("Allowed Study Kiosk Apps")
            .setMessage("Enter extra app package names allowed during Device Owner Kiosk Mode (StudyTracker is always included).")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                protection.setKioskAllowedPackages(input.text.toString().trim())
                if (protection.isDeviceOwner()) {
                    protection.configureKioskLockTaskPackages()
                }
                Toast.makeText(this, "Kiosk app allowlist saved.", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
    

    private fun showNameAndPinDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 8)
        }
        val etName = EditText(this).apply {
            hint = "Tablet Name (e.g., Tab 01)"
            setText(protection.getTabletName())
        }
        val etPin = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            hint = "Teacher PIN (min 4 digits)"
            setText(protection.getTeacherPin())
        }
        container.addView(etName)
        container.addView(etPin)

        AlertDialog.Builder(this)
            .setTitle("Tablet Name & Classroom PIN")
            .setView(container)
            .setPositiveButton("Save") { _, _ ->
                val name = etName.text.toString().trim()
                val pin = etPin.text.toString().trim()
                if (name.isNotEmpty()) protection.setTabletName(name)
                if (pin.length >= 4) {
                    protection.setTeacherPin(pin)
                    Toast.makeText(this, "Saved!", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "PIN must be at least 4 digits.", Toast.LENGTH_SHORT).show()
                }
                updateStatusBanner()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                    2001
                )
            }
        }
    }

    private fun getLocalIpAddress(): String {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                val addresses = iface.inetAddresses
                while (addresses.hasMoreElements()) {
                    val addr = addresses.nextElement()
                    if (!addr.isLoopbackAddress && addr is Inet4Address) {
                        return addr.hostAddress ?: "Unknown"
                    }
                }
            }
            "Not connected"
        } catch (_: Exception) {
            "Unknown"
        }
    }
}
