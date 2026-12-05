package com.sam.carromhelper

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.TextView
import kotlin.math.abs

class OverlayController(private val context: Context) {

    val aimView = AimOverlayView(context)

    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val dp = context.resources.displayMetrics.density
    private val button = TextView(context)

    private var added = false
    // نبدأ بوضع PLAY حتى لا يحجب اللمس عند التشغيل، وبلمسة واحدة تفتح وضع AIM
    private var mode = AimOverlayView.Mode.PLAY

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
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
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

    private val btnSize = (58 * dp).toInt()

    private val btnParams = WindowManager.LayoutParams(
        btnSize,
        btnSize,
        overlayType,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        x = (16 * dp).toInt()
        y = (250 * dp).toInt()
        alpha = 0.8f
    }

    init {
        button.apply {
            gravity = Gravity.CENTER
            textSize = 22f
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(225, 25, 25, 25))
                setStroke((2.5f * dp).toInt(), Color.CYAN)
            }
        }
        setupButtonTouch()
    }

    fun show(): Boolean {
        if (added) return true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) {
            return false
        }
        wm.addView(aimView, aimParams)
        wm.addView(button, btnParams)
        added = true
        setMode(AimOverlayView.Mode.PLAY)
        return true
    }

    fun hide() {
        if (!added) return
        try {
            wm.removeViewImmediate(button)
        } catch (_: Exception) {
            try { wm.removeView(button) } catch (_: Exception) {}
        }
        try {
            wm.removeViewImmediate(aimView)
        } catch (_: Exception) {
            try { wm.removeView(aimView) } catch (_: Exception) {}
        }
        added = false
    }

    fun setMode(m: AimOverlayView.Mode) {
        mode = m
        aimView.mode = m

        val touchable = m != AimOverlayView.Mode.PLAY
        aimParams.flags = if (touchable) {
            aimParams.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        } else {
            aimParams.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
        aimParams.alpha = if (touchable) 1f else 0.8f

        button.text = when (m) {
            AimOverlayView.Mode.AIM -> "🎯"
            AimOverlayView.Mode.CALIBRATE -> "📐"
            AimOverlayView.Mode.PLAY -> "▶"
        }

        if (added) {
            try {
                wm.updateViewLayout(aimView, aimParams)
            } catch (_: Exception) {}
        }
    }

    private fun toggleAimPlay() {
        setMode(
            if (mode == AimOverlayView.Mode.AIM) AimOverlayView.Mode.PLAY
            else AimOverlayView.Mode.AIM
        )
    }

    private fun toggleCalibrate() {
        setMode(
            if (mode == AimOverlayView.Mode.CALIBRATE) AimOverlayView.Mode.PLAY
            else AimOverlayView.Mode.CALIBRATE
        )
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupButtonTouch() {
        val slop = ViewConfiguration.get(context).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false

        button.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX
                    downY = e.rawY
                    startX = btnParams.x
                    startY = btnParams.y
                    moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (moved || abs(dx) > slop || abs(dy) > slop) {
                        moved = true
                        btnParams.x = startX + dx.toInt()
                        btnParams.y = startY + dy.toInt()
                        if (added) {
                            try {
                                wm.updateViewLayout(button, btnParams)
                            } catch (_: Exception) {}
                        }
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        val held = e.eventTime - e.downTime
                        if (held >= ViewConfiguration.getLongPressTimeout()) {
                            toggleCalibrate()
                        } else {
                            toggleAimPlay()
                        }
                    }
                }
            }
            true
        }
    }
}
