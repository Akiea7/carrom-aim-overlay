package com.sam.carromhelper

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.RectF
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.WindowManager
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class OverlayService : Service() {

    companion object {
        const val ACTION_RELOAD_CONFIG = "com.sam.carromhelper.RELOAD_CONFIG"
        private const val CONFIG_URL =
            "https://raw.githubusercontent.com/Akiea7/carrom-aim-overlay/main/config.json"
    }

    private lateinit var windowManager: WindowManager
    private lateinit var overlayView: AimOverlayView
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        overlayView = AimOverlayView(this)

        val layoutFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            layoutFlag,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )

        windowManager.addView(overlayView, params)
        fetchRemoteConfig()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_RELOAD_CONFIG) {
            fetchRemoteConfig()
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
                val rectObj = json.optJSONObject("boardRect")
                val newRect = rectObj?.let {
                    RectF(
                        it.optDouble("left", 70.0).toFloat(),
                        it.optDouble("top", 560.0).toFloat(),
                        it.optDouble("right", 1010.0).toFloat(),
                        it.optDouble("bottom", 1500.0).toFloat()
                    )
                }

                val showBankShot = json.optBoolean("showBankShot", true)
                val showGuideLines = json.optBoolean("showGuideLines", true)
                val lineColor = Color.parseColor(json.optString("lineColorHex", "#00FFFF"))
                val refColor = Color.parseColor(json.optString("reflectionColorHex", "#FFFF00"))
                val handleRadius = json.optDouble("handleRadius", 28.0).toFloat()

                mainHandler.post {
                    overlayView.applyRemoteConfig(
                        rect = newRect,
                        guideLines = showGuideLines,
                        bankShot = showBankShot,
                        lineColor = lineColor,
                        reflectionColor = refColor,
                        radius = handleRadius
                    )
                }
            } catch (_: Exception) {
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::overlayView.isInitialized) {
            windowManager.removeView(overlayView)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
