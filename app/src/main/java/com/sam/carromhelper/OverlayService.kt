package com.sam.carromhelper

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.RectF
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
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

    private lateinit var wm: WindowManager
    private val aimView by lazy { AimOverlayView(this) }
    private var added = false
    private var mode = AimOverlayView.Mode.PLAY
    private val mainHandler = Handler(Looper.getMainLooper())

    @Suppress("DEPRECATION")
    private val overlayType =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else
            WindowManager.LayoutParams.TYPE_PHONE

    // ✅ استخدام var بدلاً من val للسماح بتعديل flags
    private var aimParams = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.MATCH_PARENT,
        overlayType,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        alpha = 0.8f
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
        startForeground(NOTIF_ID, buildNotification())
        showOverlay()
        fetchRemoteConfig()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_RELOAD_CONFIG -> {
                if (!added) showOverlay()
                fetchRemoteConfig()
            }
            ACTION_TOGGLE_MODE -> {
                if (!added) showOverlay()
                val next = when (mode) {
                    AimOverlayView.Mode.PLAY -> AimOverlayView.Mode.AIM
                    AimOverlayView.Mode.AIM -> AimOverlayView.Mode.CALIBRATE
                    AimOverlayView.Mode.CALIBRATE -> AimOverlayView.Mode.PLAY
                }
                applyMode(next)
            }
            ACTION_SET_AIM -> {
                if (!added) showOverlay()
                applyMode(AimOverlayView.Mode.AIM)
            }
            ACTION_SET_PLAY -> {
                if (!added) showOverlay()
                applyMode(AimOverlayView.Mode.PLAY)
            }
            ACTION_SET_CALIBRATE -> {
                if (!added) showOverlay()
                applyMode(AimOverlayView.Mode.CALIBRATE)
            }
            else -> {
                if (!added) showOverlay()
            }
        }
        return START_STICKY
    }

    private fun showOverlay() {
        if (added) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
            !Settings.canDrawOverlays(this)) {
            return
        }
        try {
            wm.addView(aimView, aimParams)
            added = true
            applyMode(AimOverlayView.Mode.PLAY)
        } catch (_: Exception) {
        }
    }

    // ✅ إصلاح: إنشاء params جديد بدلاً من تعديل flags مباشرة
    private fun applyMode(newMode: AimOverlayView.Mode) {
        mode = newMode
        aimView.mode = newMode
        val touchable = newMode != AimOverlayView.Mode.PLAY

        val newFlags = if (touchable) {
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        } else {
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        }

        aimParams = WindowManager.LayoutParams(aimParams).apply {
            flags = newFlags
            alpha = if (touchable) 1f else 0.8f
        }

        if (added) {
            try {
                wm.updateViewLayout(aimView, aimParams)
            } catch (_: Exception) {
            }
        }
        updateNotification()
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
        val modeLabel = when (mode) {
            AimOverlayView.Mode.PLAY -> "وضع اللعب (اللمس يمر للعبة)"
            AimOverlayView.Mode.AIM -> "وضع التصويب (اسحب النقاط)"
            AimOverlayView.Mode.CALIBRATE -> "وضع المعايرة (اسحب زاويتي اللوح)"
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
            .addAction(android.R.drawable.ic_media_play, "لعب (لمس)", playPending)
            .addAction(android.R.drawable.ic_menu_edit, "تصويب", aimPending)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIF_ID, buildNotification())
    }

    // ✅ إصلاح: قراءة boardRect من config + تحويل handleRadius من dp إلى px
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
                val rect: RectF? = boardRectObj?.let { obj ->
                    RectF(
                        obj.optDouble("left", 0.0).toFloat(),
                        obj.optDouble("top", 0.0).toFloat(),
                        obj.optDouble("right", 0.0).toFloat(),
                        obj.optDouble("bottom", 0.0).toFloat()
                    )
                }

                // ✅ تحويل handleRadius من dp إلى pixels
                val handleRadiusDp = json.optDouble("handleRadius", 0.0).toFloat()
                val handleRadiusPx = if (handleRadiusDp > 0f) {
                    handleRadiusDp * resources.displayMetrics.density
                } else 0f

                mainHandler.post {
                    aimView.applyRemoteConfig(
                        rect = rect,
                        guideLines = showGuideLines,
                        bankShot = showBankShot,
                        lineColor = lineColor,
                        reflectionColor = refColor,
                        radius = handleRadiusPx
                    )
                }
            } catch (e: Exception) {
                android.util.Log.e("OverlayService", "Config fetch failed", e)
            }
        }
    }

    // ✅ إصلاح: onDestroy آمن على Main Thread
    override fun onDestroy() {
        super.onDestroy()
        mainHandler.post {
            if (added) {
                try {
                    wm.removeView(aimView)
                } catch (_: Exception) {
                }
                added = false
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
