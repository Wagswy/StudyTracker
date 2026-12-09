package com.example.studytracker

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

class StudentLockService : Service() {

    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        if (running.compareAndSet(false, true)) {
            DeviceProtectionManager(applicationContext).setLockServiceEnabled(true)
            startUdpBroadcaster()
            startTcpCommandServer()
        }
        return START_STICKY
    }

    private fun buildNotification(): Notification {
        val channelId = "study_tracker_lock_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Classroom Protection Service",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
        return NotificationCompat.Builder(this, channelId)
            .setContentTitle("Classroom Protection Active")
            .setContentText("Tablet protected & connected to classroom Wi-Fi")
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setOngoing(true)
            .build()
    }

    private fun startUdpBroadcaster() {
        thread(start = true, name = "StudyTrackerUdpBeacon") {
            var socket: DatagramSocket? = null
            try {
                socket = DatagramSocket().apply { broadcast = true }
                while (running.get()) {
                    val protection = DeviceProtectionManager(applicationContext)
                    val payload = JSONObject().apply {
                        put("type", "STUDENT_BEACON")
                        put("name", protection.getTabletName())
                        put("tabletId", TelemetryHelper(applicationContext).getUniqueTabletId())
                        put("port", DeviceProtectionManager.TCP_COMMAND_PORT)
                    }.toString().toByteArray(Charsets.UTF_8)

                    try {
                        val packet = DatagramPacket(
                            payload,
                            payload.size,
                            InetAddress.getByName("255.255.255.255"),
                            DeviceProtectionManager.UDP_DISCOVERY_PORT
                        )
                        socket.send(packet)
                    } catch (_: Exception) {
                    }
                    Thread.sleep(3000L)
                }
            } catch (_: Exception) {
            } finally {
                socket?.close()
            }
        }
    }

    private fun startTcpCommandServer() {
        thread(start = true, name = "StudyTrackerTcpServer") {
            try {
                serverSocket?.close()
                serverSocket = ServerSocket(DeviceProtectionManager.TCP_COMMAND_PORT)
                while (running.get()) {
                    val client = serverSocket?.accept() ?: break
                    thread(start = true) {
                        try {
                            client.soTimeout = 5000
                            val reader = BufferedReader(InputStreamReader(client.getInputStream()))
                            val writer = PrintWriter(client.getOutputStream(), true)
                            val command = reader.readLine()?.trim() ?: ""

                            val protection = DeviceProtectionManager(applicationContext)
                            val expectedPin = protection.getTeacherPin()

                            when {
                                command == "LOCK:$expectedPin" -> {
                                    val locked = protection.lockTabletNow()
                                    writer.println(if (locked) "OK_LOCKED" else "ERR_NO_ADMIN")
                                    if (locked) {
                                        TelemetryHelper(applicationContext).syncReportToFirebase(
                                            tamperAlert = "🔒 Locked remotely by teacher"
                                        )
                                    }
                                }
                                command == "UNLOCK:$expectedPin" -> {
                                    protection.unlockTablet()
                                    writer.println("OK_UNLOCKED")
                                    TelemetryHelper(applicationContext).syncReportToFirebase(
                                        tamperAlert = "OK - Normal"
                                    )
                                }


                                command == "SYNC:$expectedPin" -> {
                                    TelemetryHelper(applicationContext).syncReportToFirebase()
                                    writer.println("OK_SYNCED")
                                }
                                command == "PING" -> {
                                    writer.println("PONG")
                                }
                                else -> {
                                    writer.println("ERR_INVALID_PIN")
                                }
                            }
                        } catch (_: Exception) {
                        } finally {
                            try {
                                client.close()
                            } catch (_: Exception) {
                            }
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    override fun onDestroy() {
        running.set(false)
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val NOTIFICATION_ID = 1001
    }
}
