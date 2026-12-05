package com.sam.carromhelper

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
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class OverlayService : Service() {

    companion object {
        private const val TAG = "OverlayService"
        const val ACTION_RELOAD_CONFIG = "com.sam.carromhelper.RELOAD_CONFIG"
        private const val CONFIG_URL =
            "https://raw.githubusercontent.com/Akiea7/carrom-aim-overlay/main/config.json"
    }

    private lateinit var wm: WindowManager
    private lateinit var aimView: AimOverlayView
    private var added = false
    private val mainHandler = Handler(Looper.getMainLooper())

    @Suppress("DEPRECATION")
    private val overlayType =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else
            WindowManager.LayoutParams.TYPE_PHONE

    private val aimParams = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.MATCH_PARENT,
        overlayType,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.START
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
        aimView = AimOverlayView(this)
        showOverlay()
        fetchRemoteConfig()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!added) {
            showOverlay()
        }
        if (intent?.action == ACTION_RELOAD_CONFIG) {
            fetchRemoteConfig()
        }
        return START_STICKY
    }

    private fun showOverlay() {
        if (added) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            return
        }
        mainHandler.post {
            if (added) return@post
            try {
                aimView.mode = AimOverlayView.Mode.AIM
                aimParams.flags = aimParams.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
                aimParams.alpha = 1f
                wm.addView(aimView, aimParams)
                added = true
                aimView.post { aimView.invalidate() }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to add aimView", e)
            }
        }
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
                val handleRadius = json.optDouble("handleRadius", 0.0).toFloat()

                val boardRectObj = json.optJSONObject("boardRect")
                val rect = boardRectObj?.let {
                    RectF(
                        it.optDouble("left", 0.0).toFloat(),
                        it.optDouble("top", 0.0).toFloat(),
                        it.optDouble("right", 0.0).toFloat(),
                        it.optDouble("bottom", 0.0).toFloat()
                    )
                }

                mainHandler.post {
                    if (added) {
                        aimView.applyRemoteConfig(
                            rect = rect,
                            guideLines = showGuideLines,
                            bankShot = showBankShot,
                            lineColor = lineColor,
                            reflectionColor = refColor,
                            radius = handleRadius
                        )
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Config fetch failed", e)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (added) {
            try {
                wm.removeView(aimView)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to remove aimView", e)
            }
            added = false
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
