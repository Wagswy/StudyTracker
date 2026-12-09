# StudyTracker (Free School Tablet Monitoring & Anti-Tamper MDM)

An open-source Android app for monitoring and protecting school-owned student tablets without paid MDM subscriptions (such as Knox Manage).

## Features Included

### Existing Monitoring & Telemetry (100% Preserved)
- **Daily Screen Time & App Usage Timestamps** via Usage Access (`PACKAGE_USAGE_STATS`).
- **Real-Time Browser URL Logging** across Chrome, Samsung Internet, Firefox, Edge, Brave, Opera, and DuckDuckGo via `BrowserUrlService`.
- **Installed User Apps Inventory** synced to Firebase Realtime Database every 5 minutes and on unlock/boot.
- **Emergency Tamper Alerts** sent immediately to Firebase if Accessibility or Device Admin is tampered with.

### New Anti-Tamper, Anti-Uninstall & Remote Lock Features
- **Device Admin Protection (`StudyDeviceAdminReceiver`)**: Blocks direct uninstallation, enables remote screen locking, and sends instant Firebase alerts if a student tries to deactivate Device Admin.
- **Active Accessibility Tamper Shield**:
  - Blocks the on-screen **Power / Restart menu** when Tamper Shield is active and alerts Firebase.
  - Blocks attempts to **Uninstall**, **Force Stop**, **Clear Data**, or **Disable Device Admin / Accessibility** for StudyTracker in Android Settings—immediately returning Home, locking the screen, and alerting Firebase.
- **Boot Persistence (`BootAndUnlockReceiver`)**: Automatically restarts the protection service, re-applies Device Owner policies, and logs a reboot alert to Firebase whenever a tablet is restarted.
- **Free Device Owner Lockdown (Full Knox Manage Replacement)**: When provisioned once via ADB, hard-blocks at the Android OS level:
  - Uninstalling StudyTracker (`setUninstallBlocked`)
  - Safe Mode reboot (`DISALLOW_SAFE_BOOT`)
  - Factory Reset (`DISALLOW_FACTORY_RESET`)
  - Force Stop / Clear Data (`DISALLOW_APPS_CONTROL`)
  - Adding Guest/Secondary Users (`DISALLOW_ADD_USER`)
  - Changing Date/Time (`DISALLOW_CONFIG_DATE_TIME`)
- **Teacher Remote Lock Controller (`TeacherControlActivity` & `StudentLockService`)**:
  - Discover student tablets automatically over classroom Wi-Fi (or add manual IP) and tap **LOCK** or **LOCK ALL TABLETS** (PIN-protected, default PIN: `1234`).
  - Also supports cloud remote locking via Firebase at `/commands/<tabletId>.json` with `{"action": "LOCK"}`.
- **Teacher Maintenance Mode**: PIN-protected 5-minute pause of the Tamper Shield so teachers can safely update or service tablets.

## How to Build the APK
Push changes to `main` and open the **Actions** tab on GitHub. Download the **StudyTracker-APK** artifact from the latest **Build StudyTracker APK** run.

## Setup on Student Tablets
1. Install `app-debug.apk` and open **Study Accountability Tracker**.
2. Tap **1. Grant Usage Access** and enable it.
3. Tap **2. Enable Background Engine (Accessibility)** and turn on **Study Browser URL Logger**.
4. Tap **4. Enable Device Admin** and tap **Activate**.
5. Tap **5. Start Classroom Lock Service** (enables Wi-Fi remote lock and active Tamper Shield).
6. *(Optional — Full Free Knox Manage Replacement)* On a fresh/account-free tablet connected to a PC with USB Debugging enabled, run once:
   ```bash
   adb shell dpm set-device-owner com.example.studytracker/.StudyDeviceAdminReceiver
   ```
   Then tap **6. Apply Full Device Owner Lockdown** in the app.

## Setup on Teacher Device
1. Install the same `app-debug.apk`.
2. Tap **7. Teacher Mode** and enter the Teacher PIN (default: `1234`; change it right away under **Set Tablet Name & Teacher PIN**).
3. Choose **Open Teacher Remote Lock Controller (Wi-Fi)** to view and lock connected student tablets.
## Study Kiosk Mode (Lock Task / Screen Pinning)
1. Tap **7. Teacher Mode** and enter the Teacher PIN.
2. *(Optional)* Tap **Configure Allowed Study Kiosk Apps** to allow additional study apps (for example, `com.android.chrome`) alongside StudyTracker when provisioned as Device Owner.
3. Tap **Start Study Kiosk Mode (Lock Task / Screen Pin)** to pin the tablet into study mode.
4. To exit, tap **7. Teacher Mode** -> **Exit Study Kiosk Mode** (requires Teacher PIN).

## Teacher Web Dashboard (Firebase Monitoring & Remote Lock)
- Open `dashboard/index.html` in any browser on a teacher's phone or laptop (or enable **GitHub Pages** in repository Settings -> Pages -> Deploy from `main` branch).
- Paste your Firebase Realtime Database URL (from `TelemetryHelper.kt`) once and click **Save DB**.
- View live tamper alerts, screen time, visited domains, and trigger remote **Lock**, **OS Lockdown**, or **Servicing Unlock** commands for any tablet or all tablets at once.
