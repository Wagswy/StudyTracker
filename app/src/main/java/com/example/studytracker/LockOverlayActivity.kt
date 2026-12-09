package com.example.studytracker

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class LockOverlayActivity : AppCompatActivity() {

    companion object {
        const val ACTION_UNLOCK_BROADCAST = "com.example.studytracker.ACTION_UNLOCK_LOCKSCREEN"
    }

    private lateinit var protection: DeviceProtectionManager
    private lateinit var etPin: EditText
    private lateinit var tvError: TextView

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (!protection.isTabletLocked()) {
                safeFinishUnlock()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        protection = DeviceProtectionManager(this)

        supportActionBar?.hide()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#111827"))
            setPadding(64, 64, 64, 64)
        }

        val tvIcon = TextView(this).apply {
            text = "🔒"
            textSize = 56f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 16)
        }

        val tvTitle = TextView(this).apply {
            text = "TABLET LOCKED"
            textSize = 28f
            setTextColor(Color.parseColor("#EF4444"))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 12)
        }

        val tvMessage = TextView(this).apply {
            text = "This tablet has been locked by your teacher.\nNothing can be accessed until this tablet's Teacher PIN is entered."
            textSize = 15f
            setTextColor(Color.parseColor("#E5E7EB"))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 32)
        }

        etPin = EditText(this).apply {
            hint = "Enter Teacher PIN"
            setHintTextColor(Color.parseColor("#9CA3AF"))
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#1F2937"))
            setPadding(32, 24, 32, 24)
            gravity = Gravity.CENTER
            textSize = 20f
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = 20
            }
        }

        tvError = TextView(this).apply {
            text = ""
            textSize = 14f
            setTextColor(Color.parseColor("#F87171"))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 16)
        }

        val btnUnlock = Button(this).apply {
            text = "UNLOCK TABLET"
            textSize = 16f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#2563EB"))
            setPadding(32, 24, 32, 24)
            setOnClickListener { verifyPinAndUnlock() }
        }

        root.addView(tvIcon)
        root.addView(tvTitle)
        root.addView(tvMessage)
        root.addView(etPin)
        root.addView(tvError)
        root.addView(btnUnlock)
        setContentView(root)

        // Block hardware/gesture Back button while locked
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                tvError.text = "Enter Teacher PIN to unlock this tablet."
            }
        })

        ContextCompat.registerReceiver(
            this,
            unlockReceiver,
            IntentFilter(ACTION_UNLOCK_BROADCAST),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        applyImmersiveMode()
    }

    override fun onResume() {
        super.onResume()
        if (!protection.isTabletLocked()) {
            safeFinishUnlock()
            return
        }
        applyImmersiveMode()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            applyImmersiveMode()
        } else if (protection.isTabletLocked()) {
            // Pull lock screen back to front if student tries to leave or open notification shade
            val relaunch = Intent(this, LockOverlayActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            }
            try {
                startActivity(relaunch)
            } catch (_: Exception) {
            }
        }
    }

    private fun verifyPinAndUnlock() {
        val entered = etPin.text.toString().trim()
        if (entered == protection.getTeacherPin()) {
            protection.setTabletLocked(false)
            TelemetryHelper(applicationContext).syncReportToFirebase(
                tamperAlert = "OK - Normal"
            )
            Toast.makeText(this, "Tablet unlocked", Toast.LENGTH_SHORT).show()
            safeFinishUnlock()
        } else {
            etPin.setText("")
            tvError.text = "Incorrect Teacher PIN."
        }
    }

    private fun safeFinishUnlock() {
        try {
            stopLockTask()
        } catch (_: Exception) {
        }
        finish()
    }

    private fun applyImmersiveMode() {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            )
    }

    override fun onDestroy() {
        try {
            unregisterReceiver(unlockReceiver)
        } catch (_: Exception) {
        }
        super.onDestroy()
    }
}
