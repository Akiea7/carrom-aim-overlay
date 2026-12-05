package com.sam.carromhelper

import android.app.Service
import android.content.Intent
import android.graphics.Color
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
        private const val CONFIG_URL =
            "https://raw.githubusercontent.com/Akiea7/carrom-aim-overlay/main/config.json"
    }

    private var overlay: OverlayController? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onCreate() {
        super.onCreate()
        val controller = OverlayController(this)
        overlay = controller
        controller.show()
        fetchRemoteConfig()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_RELOAD_CONFIG) {
            if (overlay == null) {
                val controller = OverlayController(this)
                overlay = controller
                controller.show()
            }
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
                val showBankShot = json.optBoolean("showBankShot", true)
                val showGuideLines = json.optBoolean("showGuideLines", true)
                val lineColor = Color.parseColor(json.optString("lineColorHex", "#00FFFF"))
                val refColor = Color.parseColor(json.optString("reflectionColorHex", "#FFFF00"))
                val handleRadius = json.optDouble("handleRadius", 0.0).toFloat()

                mainHandler.post {
                    overlay?.aimView?.applyRemoteConfig(
                        rect = null,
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
        overlay?.hide()
        overlay = null
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
