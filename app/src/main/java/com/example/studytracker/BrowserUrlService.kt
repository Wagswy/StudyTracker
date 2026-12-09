package com.example.studytracker

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.text.SimpleDateFormat
import java.util.Collections
import java.util.Date
import java.util.Locale

class BrowserUrlService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var lastPeriodicSyncTime = 0L
    private var lastTamperActionTime = 0L
    private var lastLockEnforceTime = 0L

    companion object {
        val loggedDomains: MutableList<String> = Collections.synchronizedList(mutableListOf())
    }

    private val browserPackages = setOf(
        "com.android.chrome",
        "com.sec.android.app.sbrowser",
        "org.mozilla.firefox",
        "com.microsoft.emmx",
        "com.brave.browser",
        "com.brave.browser_nightly",
        "com.brave.browser_beta",
        "com.opera.browser",
        "com.duckduckgo.mobile.android"
    )

    private val settingsAndInstallerPackages = setOf(
        "com.android.settings",
        "com.google.android.packageinstaller",
        "com.android.packageinstaller",
        "com.samsung.android.packageinstaller",
        "com.sec.android.app.launcher"
    )

    private val urlBarIds = listOf(
        "com.android.chrome:id/url_bar",
        "com.sec.android.app.sbrowser:id/location_bar_edit_text",
        "com.sec.android.app.sbrowser:id/url_bar_text",
        "org.mozilla.firefox:id/mozac_browser_toolbar_url_view",
        "com.microsoft.emmx:id/url_bar",
        "com.brave.browser:id/url_bar",
        "com.brave.browser_nightly:id/url_bar",
        "com.brave.browser_beta:id/url_bar",
        "com.duckduckgo.mobile.android:id/omnibarTextInput"
    )

    private val domainRegex = Regex(
        "^(https?://)?([a-zA-Z0-9-]+\\.)+[a-zA-Z]{2,}(/.*)?$"
    )

    private val syncRunnable = object : Runnable {
        override fun run() {
            triggerSync()
            handler.postDelayed(this, 5 * 60 * 1000L)
        }
    }

    private val lockWatchdogRunnable = object : Runnable {
        override fun run() {
            val protection = DeviceProtectionManager(applicationContext)
            if (protection.isTabletLocked()) {
                val activePkg = rootInActiveWindow?.packageName?.toString() ?: ""
                if (activePkg != packageName) {
                    protection.showLockScreen()
                }
            }
            handler.postDelayed(this, 1000L)
        }
    }

    private val commandPollRunnable = object : Runnable {
        override fun run() {
            TelemetryHelper(applicationContext).pollRemoteCommandsOnly()
            handler.postDelayed(this, 30 * 1000L)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        handler.removeCallbacks(syncRunnable)
        handler.removeCallbacks(lockWatchdogRunnable)
        handler.removeCallbacks(commandPollRunnable)
        handler.post(syncRunnable)
        handler.post(lockWatchdogRunnable)
        handler.postDelayed(commandPollRunnable, 10 * 1000L)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val now = System.currentTimeMillis()
        if (now - lastPeriodicSyncTime >= 5 * 60 * 1000L) {
            triggerSync()
        }

        val pkg = event?.packageName?.toString() ?: ""
        val cls = event?.className?.toString() ?: ""
        val protection = DeviceProtectionManager(applicationContext)

        // 0. If tablet is locked by teacher, block EVERY other app/screen until Teacher PIN is entered
        if (protection.isTabletLocked()) {
            val isLockActivity = pkg == packageName &&
                (cls.contains("LockOverlayActivity") || cls.isEmpty())
            val isInputMethod = pkg.contains("inputmethod") || pkg.contains("keyboard") || pkg.contains("gboard") || pkg.contains("honeyboard")
            if (!isLockActivity && !isInputMethod && pkg != packageName) {
                if (now - lastLockEnforceTime > 250L) {
                    lastLockEnforceTime = now
                    protection.showLockScreen()
                }
            }
            return
        }

        // 1. Active Anti-Tamper Shield (blocks turning off Device Admin, Power menu, Uninstall, Force Stop)
        val rootNode = rootInActiveWindow ?: event?.source
        if (rootNode != null && checkAndBlockTampering(pkg, cls, rootNode, protection)) {
            return
        }

        // 2. Existing Browser URL Logging (preserved 100%)
        val isBrowser = browserPackages.contains(pkg) ||
            pkg.contains("browser") ||
            pkg.contains("chrome")

        if (!isBrowser || rootNode == null) return

        for (viewId in urlBarIds) {
            val nodes = rootNode.findAccessibilityNodeInfosByViewId(viewId)
            if (!nodes.isNullOrEmpty()) {
                for (node in nodes) {
                    val text = node.text?.toString()?.trim() ?: ""
                    if (looksLikeUrl(text)) {
                        logCapturedUrl(pkg, text)
                        return
                    }
                }
            }
        }

        scanNodesForUrl(pkg, rootNode, 0)
    }

    private fun checkAndBlockTampering(
        pkg: String,
        cls: String,
        rootNode: AccessibilityNodeInfo,
        protection: DeviceProtectionManager
    ): Boolean {
        if (!protection.isTamperShieldEnabled() || protection.isMaintenanceModeActive()) {
            return false
        }

        val now = System.currentTimeMillis()
        val lowerCls = cls.lowercase(Locale.getDefault())
        val combinedText = collectNodeText(rootNode, 0, StringBuilder()).toString().lowercase(Locale.getDefault())

        // A. Block Power / Restart Menu (SystemUI global actions dialog)
        if (pkg == "com.android.systemui" || pkg == "android") {
            val looksLikePowerMenu = (combinedText.contains("power off") || combinedText.contains("shut down")) &&
                (combinedText.contains("restart") || combinedText.contains("reboot") || combinedText.contains("emergency"))
            if (looksLikePowerMenu) {
                performGlobalAction(GLOBAL_ACTION_BACK)
                if (now - lastTamperActionTime > 5000L) {
                    lastTamperActionTime = now
                    TelemetryHelper(applicationContext).syncReportToFirebase(
                        tamperAlert = "⚠️ ALERT: Student opened Power/Restart menu (Blocked)"
                    )
                }
                return true
            }
        }

        // B. Hard-Block turning OFF Device Admin once it is ON (matches class name AND screen text across Android/Samsung)
        val inSettingsOrInstaller = settingsAndInstallerPackages.contains(pkg) ||
            pkg.contains("settings") ||
            pkg.contains("packageinstaller")

        if (inSettingsOrInstaller) {
            if (protection.isDeviceAdmin()) {
                val isDeviceAdminScreen = lowerCls.contains("deviceadmin") ||
                    combinedText.contains("device admin") ||
                    combinedText.contains("deactivate this device admin") ||
                    combinedText.contains("remove active admin") ||
                    combinedText.contains("studytracker device protection")

                if (isDeviceAdminScreen) {
                    performGlobalAction(GLOBAL_ACTION_HOME)
                    if (now - lastTamperActionTime > 3000L) {
                        lastTamperActionTime = now
                        protection.triggerFullLock()
                        TelemetryHelper(applicationContext).syncReportToFirebase(
                            tamperAlert = "🚨 CRITICAL: Student tried to turn OFF Device Admin (Blocked & Locked)"
                        )
                    }
                    return true
                }
            }

            // C. Block Uninstall / Force Stop / Clear Data / Disable Accessibility for StudyTracker
            val mentionsApp = combinedText.contains("study accountability tracker") ||
                combinedText.contains("studytracker") ||
                combinedText.contains("study browser url logger") ||
                combinedText.contains("studytracker device protection")

            val dangerousAction = combinedText.contains("uninstall") ||
                combinedText.contains("force stop") ||
                combinedText.contains("deactivate") ||
                combinedText.contains("device admin") ||
                combinedText.contains("clear data") ||
                combinedText.contains("clear storage") ||
                combinedText.contains("disable") ||
                combinedText.contains("turn off") ||
                combinedText.contains("use study browser url logger")

            if (mentionsApp && dangerousAction) {
                performGlobalAction(GLOBAL_ACTION_HOME)
                if (now - lastTamperActionTime > 3000L) {
                    lastTamperActionTime = now
                    protection.triggerFullLock()
                    TelemetryHelper(applicationContext).syncReportToFirebase(
                        tamperAlert = "🚨 CRITICAL: Student attempted to uninstall/disable StudyTracker (Blocked & Locked)"
                    )
                }
                return true
            }
        }

        return false
    }

    private fun collectNodeText(node: AccessibilityNodeInfo?, depth: Int, sb: StringBuilder): StringBuilder {
        if (node == null || depth > 8 || sb.length > 2000) return sb
        node.text?.let {
            if (it.isNotBlank()) {
                sb.append(it).append(' ')
            }
        }
        node.contentDescription?.let {
            if (it.isNotBlank()) {
                sb.append(it).append(' ')
            }
        }
        for (i in 0 until node.childCount) {
            collectNodeText(node.getChild(i), depth + 1, sb)
        }
        return sb
    }

    private fun scanNodesForUrl(pkg: String, node: AccessibilityNodeInfo?, depth: Int) {
        if (node == null || depth > 12) return

        val viewId = node.viewIdResourceName ?: ""
        val className = node.className?.toString() ?: ""
        val text = node.text?.toString()?.trim() ?: ""

        if (text.isNotEmpty()) {
            val isUrlField = viewId.contains("url") ||
                viewId.contains("location_bar") ||
                viewId.contains("omnibar") ||
                className.contains("EditText") ||
                className.contains("TextView")

            if (isUrlField && looksLikeUrl(text)) {
                logCapturedUrl(pkg, text)
                return
            }
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i)
            if (child != null) {
                scanNodesForUrl(pkg, child, depth + 1)
            }
        }
    }

    private fun looksLikeUrl(input: String): Boolean {
        if (input.contains(" ") || input.length < 4 || input.length > 300) return false
        val clean = input.removePrefix("https://").removePrefix("http://")
        return domainRegex.matches(clean) && !clean.endsWith(".apk") && !clean.endsWith(".pdf")
    }

    private fun logCapturedUrl(pkg: String, url: String) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        val shortBrowser = pkg.substringAfterLast('.')
        val entry = "[$time] ($shortBrowser) $url"

        if (loggedDomains.isEmpty() || !loggedDomains[0].endsWith(url)) {
            loggedDomains.add(0, entry)
            if (loggedDomains.size > 200) loggedDomains.removeAt(loggedDomains.lastIndex)
            triggerSync()
        }
    }

    private fun triggerSync() {
        lastPeriodicSyncTime = System.currentTimeMillis()
        TelemetryHelper(applicationContext).syncReportToFirebase()
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        handler.removeCallbacks(syncRunnable)
        handler.removeCallbacks(lockWatchdogRunnable)
        handler.removeCallbacks(commandPollRunnable)
        TelemetryHelper(applicationContext).syncReportToFirebase(
            tamperAlert = "🚨 CRITICAL: Accessibility Service Turned OFF by User!",
            accessibilityActive = false
        )
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        handler.removeCallbacks(syncRunnable)
        handler.removeCallbacks(lockWatchdogRunnable)
        handler.removeCallbacks(commandPollRunnable)
        super.onDestroy()
    }
}
