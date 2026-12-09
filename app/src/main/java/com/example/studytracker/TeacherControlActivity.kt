package com.example.studytracker

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

data class DiscoveredTablet(
    val name: String,
    val ipAddress: String,
    val port: Int,
    val lastSeenMs: Long
)

class TeacherControlActivity : AppCompatActivity() {

    private val discoveredDevices = ConcurrentHashMap<String, DiscoveredTablet>()
    private val active = AtomicBoolean(true)
    private val uiHandler = Handler(Looper.getMainLooper())
    private var udpSocket: DatagramSocket? = null

    private lateinit var protection: DeviceProtectionManager
    private lateinit var tvStatus: TextView
    private lateinit var deviceListContainer: LinearLayout

    private val refreshRunnable = object : Runnable {
        override fun run() {
            if (!active.get()) return
            renderDeviceList()
            uiHandler.postDelayed(this, 2000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "Teacher Remote Controller"
        protection = DeviceProtectionManager(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 32, 32, 32)
        }

        tvStatus = TextView(this).apply {
            text = "Scanning classroom Wi-Fi for student tablets..."
            textSize = 15f
            setPadding(0, 0, 0, 16)
        }

        val btnLockAll = Button(this).apply {
            text = "LOCK ALL TABLETS NOW"
            setOnClickListener {
                val targets = discoveredDevices.values.toList()
                if (targets.isEmpty()) {
                    Toast.makeText(this@TeacherControlActivity, "No student tablets found yet.", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                AlertDialog.Builder(this@TeacherControlActivity)
                    .setTitle("Lock All Tablets?")
                    .setMessage("Immediately lock all ${targets.size} listed student tablets?")
                    .setPositiveButton("Lock All") { _, _ ->
                        targets.forEach { sendCommand(it, "LOCK") }
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
        }

        val btnAddIp = Button(this).apply {
            text = "+ Add Student Tablet IP Manually"
            setOnClickListener { showAddManualIpDialog() }
        }

        val btnChangePin = Button(this).apply {
            text = "Change Classroom Teacher PIN"
            setOnClickListener { showChangePinDialog() }
        }

        deviceListContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 16, 0, 16)
        }

        val scrollView = ScrollView(this).apply {
            addView(deviceListContainer)
        }

        root.addView(tvStatus)
        root.addView(btnLockAll)
        root.addView(btnAddIp)
        root.addView(btnChangePin)
        root.addView(scrollView)
        setContentView(root)

        startUdpDiscoveryListener()
        uiHandler.post(refreshRunnable)
    }

    private fun startUdpDiscoveryListener() {
        thread(start = true, name = "TeacherUdpDiscovery") {
            try {
                udpSocket = DatagramSocket(DeviceProtectionManager.UDP_DISCOVERY_PORT).apply {
                    broadcast = true
                }
                val buffer = ByteArray(1024)
                while (active.get()) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    udpSocket?.receive(packet)
                    val message = String(packet.data, 0, packet.length, Charsets.UTF_8)
                    val senderIp = packet.address.hostAddress ?: continue
                    try {
                        val json = JSONObject(message)
                        if (json.optString("type") == "STUDENT_BEACON") {
                            val name = json.optString("name", "Student Tablet")
                            val port = json.optInt("port", DeviceProtectionManager.TCP_COMMAND_PORT)
                            discoveredDevices[senderIp] = DiscoveredTablet(
                                name = name,
                                ipAddress = senderIp,
                                port = port,
                                lastSeenMs = System.currentTimeMillis()
                            )
                        }
                    } catch (_: Exception) {
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun renderDeviceList() {
        val sorted = discoveredDevices.values.sortedBy { it.name.lowercase() }
        tvStatus.text = "Connected student tablets on Wi-Fi: ${sorted.size}"
        deviceListContainer.removeAllViews()

        if (sorted.isEmpty()) {
            val empty = TextView(this).apply {
                text = "No tablets detected yet. Make sure Student Lock Service is running on the same Wi-Fi, or tap '+ Add Student Tablet IP Manually'."
                setPadding(0, 16, 0, 16)
            }
            deviceListContainer.addView(empty)
            return
        }

        val now = System.currentTimeMillis()
        for (device in sorted) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, 12, 0, 12)
            }
            val onlineLabel = when {
                device.lastSeenMs == 0L -> "Manual IP"
                now - device.lastSeenMs < 15_000L -> "Online"
                else -> "Last seen ${(now - device.lastSeenMs) / 1000}s ago"
            }
            val info = TextView(this).apply {
                text = "${device.name}\n${device.ipAddress} ($onlineLabel)"
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val lockBtn = Button(this).apply {
                text = "LOCK"
                setOnClickListener { sendCommand(device, "LOCK") }
            }
val unlockBtn = Button(this).apply {
text = "UNLOCK"
setOnClickListener { sendCommand(device, "UNLOCK") }
}
            row.addView(info)
            row.addView(lockBtn)
row.addView(unlockBtn)
            deviceListContainer.addView(row)
        }
    }

    private fun sendCommand(device: DiscoveredTablet, action: String) {
        val pin = protection.getTeacherPin()
        thread(start = true) {
            val resultMessage = try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(device.ipAddress, device.port), 3000)
                    socket.soTimeout = 3000
                    val writer = PrintWriter(socket.getOutputStream(), true)
                    val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
                    writer.println("$action:$pin")
                    when (reader.readLine()?.trim()) {
                        "OK_LOCKED" -> "Locked ${device.name}"
"OK_UNLOCKED" -> "Unlocked ${device.name}"
                        "OK_SYNCED" -> "Synced ${device.name}"
                        "ERR_NO_ADMIN" -> "${device.name}: Device Admin not enabled"
                        "ERR_INVALID_PIN" -> "${device.name}: Classroom PIN mismatch"
                        else -> "${device.name}: Unexpected response"
                    }
                }
            } catch (_: Exception) {
                "Could not reach ${device.name} (${device.ipAddress})"
            }

            runOnUiThread {
                Toast.makeText(this, resultMessage, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun showChangePinDialog() {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(protection.getTeacherPin())
            hint = "New 4-6 digit PIN"
        }

        AlertDialog.Builder(this)
            .setTitle("Classroom PIN")
            .setMessage("Use the same PIN on student tablets and teacher device.")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val newPin = input.text.toString().trim()
                if (newPin.length >= 4) {
                    protection.setTeacherPin(newPin)
                    Toast.makeText(this, "PIN updated", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "PIN must be at least 4 digits", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showAddManualIpDialog() {
        val input = EditText(this).apply {
            hint = "e.g., 192.168.1.25"
        }

        AlertDialog.Builder(this)
            .setTitle("Add Student Tablet IP")
            .setMessage("Use this if your school Wi-Fi blocks UDP broadcast discovery.")
            .setView(input)
            .setPositiveButton("Add") { _, _ ->
                val ip = input.text.toString().trim()
                if (ip.isNotEmpty()) {
                    discoveredDevices[ip] = DiscoveredTablet(
                        name = "Tablet ($ip)",
                        ipAddress = ip,
                        port = DeviceProtectionManager.TCP_COMMAND_PORT,
                        lastSeenMs = 0L
                    )
                    renderDeviceList()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    override fun onDestroy() {
        active.set(false)
        uiHandler.removeCallbacks(refreshRunnable)
        try {
            udpSocket?.close()
        } catch (_: Exception) {
        }
        super.onDestroy()
    }
}
