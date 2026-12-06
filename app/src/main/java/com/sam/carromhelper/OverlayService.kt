package com.sam.carromhelper

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class OverlayService : Service() {
    companion object {
        const val ACTION_RELOAD_CONFIG = "com.sam.carromhelper.RELOAD_CONFIG"
        const val ACTION_TOGGLE_MODE = "com.sam.carromhelper.TOGGLE_MODE"
        const val ACTION_SET_AIM = "com.sam.carromhelper.SET_AIM"
        const val ACTION_SET_PLAY = "com.sam.carromhelper.SET_PLAY"
        const val ACTION_SET_CALIBRATE = "com.sam.carromhelper.SET_CALIBRATE"
        private const val CHANNEL_ID = "carrom_overlay_channel"
        private const val NOTIF_ID = 101
        private const val CONFIG_URL =
            "https://raw.githubusercontent.com/Akiea7/carrom-aim-overlay/main/config.json"
    }

    private val controller by lazy { OverlayController(this) }
    private var started = false
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForeground(NOTIF_ID, buildNotification())
        showOverlay()
        fetchRemoteConfig()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_RELOAD_CONFIG -> {
                if (!started) showOverlay()
                fetchRemoteConfig()
            }
            ACTION_TOGGLE_MODE -> {
                if (!started) showOverlay()
                val next = when (controller.mode) {
                    AimOverlayView.Mode.PLAY -> AimOverlayView.Mode.AIM
                    AimOverlayView.Mode.AIM -> AimOverlayView.Mode.CALIBRATE
                    AimOverlayView.Mode.CALIBRATE -> AimOverlayView.Mode.PLAY
                }
                controller.setMode(next)
            }
            ACTION_SET_AIM -> {
                if (!started) showOverlay()
                controller.setMode(AimOverlayView.Mode.AIM)
            }
            ACTION_SET_PLAY -> {
                if (!started) showOverlay()
                controller.setMode(AimOverlayView.Mode.PLAY)
            }
            ACTION_SET_CALIBRATE -> {
                if (!started) showOverlay()
                controller.setMode(AimOverlayView.Mode.CALIBRATE)
            }
            else -> {
                if (!started) showOverlay()
            }
        }
        return START_STICKY
    }

    private fun showOverlay() {
        if (started) return
        if (controller.show()) {
            started = true
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Carrom Aim Overlay",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val toggleIntent = Intent(this, OverlayService::class.java).apply {
            action = ACTION_TOGGLE_MODE
        }
        val togglePending = PendingIntent.getService(
            this, 1, toggleIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val playIntent = Intent(this, OverlayService::class.java).apply {
            action = ACTION_SET_PLAY
        }
        val playPending = PendingIntent.getService(
            this, 2, playIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val aimIntent = Intent(this, OverlayService::class.java).apply {
            action = ACTION_SET_AIM
        }
        val aimPending = PendingIntent.getService(
            this, 3, aimIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val modeLabel = when (controller.mode) {
            AimOverlayView.Mode.PLAY -> "وضع اللعب"
            AimOverlayView.Mode.AIM -> "وضع التصويب"
            AimOverlayView.Mode.CALIBRATE -> "وضع المعايرة"
        }
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setContentTitle("Aim Helper نشط")
            .setContentText(modeLabel)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentIntent(togglePending)
            .addAction(android.R.drawable.ic_media_play, "لعب", playPending)
            .addAction(android.R.drawable.ic_menu_edit, "تصويب", aimPending)
            .setOngoing(true)
            .build()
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

                // ✅ قراءة boardRect
                val boardRectObj = json.optJSONObject("boardRect")
                val rect = boardRectObj?.let { obj ->
                    android.graphics.RectF(
                        obj.optDouble("left", 0.0).toFloat(),
                        obj.optDouble("top", 0.0).toFloat(),
                        obj.optDouble("right", 0.0).toFloat(),
                        obj.optDouble("bottom", 0.0).toFloat()
                    )
                }

                // ✅ تحويل handleRadius من dp إلى px
                val handleRadiusDp = json.optDouble("handleRadius", 0.0).toFloat()
                val handleRadiusPx = if (handleRadiusDp > 0f) {
                    handleRadiusDp * resources.displayMetrics.density
                } else 0f

                mainHandler.post {
                    controller.aimView.applyRemoteConfig(
                        rect = rect,
                        guideLines = showGuideLines,
                        bankShot = showBankShot,
                        lineColor = lineColor,
                        reflectionColor = refColor,
                        radius = handleRadiusPx
                    )
                }
            } catch (e: Exception) {
                android.util.Log.e("OverlayService", "Config failed", e)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        mainHandler.post {
            controller.hide()
            started = false
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
