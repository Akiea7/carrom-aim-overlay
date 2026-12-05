package com.sam.carromhelper

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class OverlayService : Service() {

    companion object {
        private const val TAG = "CarromOverlayService"
        const val ACTION_RELOAD_CONFIG = "com.sam.carromhelper.RELOAD_CONFIG"
        const val ACTION_CYCLE_STATE = "com.sam.carromhelper.CYCLE_STATE"
        private const val CHANNEL_ID = "carrom_overlay_channel"
        private const val NOTIF_ID = 101
        private const val CONFIG_URL =
            "https://raw.githubusercontent.com/Akiea7/carrom-aim-overlay/main/config.json"
    }

    private var overlay: OverlayController? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForeground(NOTIF_ID, buildNotification())

        val controller = OverlayController(this)
        overlay = controller
        controller.show()
        fetchRemoteConfig()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_RELOAD_CONFIG -> {
                if (overlay == null) {
                    val controller = OverlayController(this)
                    overlay = controller
                    controller.show()
                }
                fetchRemoteConfig()
            }
            ACTION_CYCLE_STATE -> {
                overlay?.cycleControlState()
            }
            else -> {
                if (overlay == null) {
                    val controller = OverlayController(this)
                    overlay = controller
                    controller.show()
                }
            }
        }
        return START_STICKY
    }

    private fun fetchRemoteConfig() {
        thread {
            try {
                val url = URL("$CONFIG_URL?t=${System.currentTimeMillis()}")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 5000
                    readTimeout = 5000
                }
                val jsonText = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()

                val json = JSONObject(jsonText)
                val showBankShot = json.optBoolean("showBankShot", true)
                val showGuideLines = json.optBoolean("showGuideLines", true)
                val lineColor = Color.parseColor(json.optString("lineColorHex", "#00FFFF"))
                val refColor = Color.parseColor(json.optString("reflectionColorHex", "#FFFF00"))

                mainHandler.post {
                    overlay?.aimView?.applyRemoteConfig(
                        rect = null,
                        guideLines = showGuideLines,
                        bankShot = showBankShot,
                        lineColor = lineColor,
                        reflectionColor = refColor
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to fetch remote config", e)
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Carrom Aim Overlay",
                NotificationManager.IMPORTANCE_LOW
            )
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val cycleIntent = Intent(this, OverlayService::class.java).apply {
            action = ACTION_CYCLE_STATE
        }
        val cyclePending = PendingIntent.getService(
            this, 1, cycleIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        return builder
            .setContentTitle("Carrom Aim Helper")
            .setContentText("اللمس الحر مفعل • اضغط للتبديل بين المقابض والمعايرة")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentIntent(cyclePending)
            .addAction(android.R.drawable.ic_menu_manage, "تبديل المقابض", cyclePending)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        super.onDestroy()
        overlay?.hide()
        overlay = null
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
