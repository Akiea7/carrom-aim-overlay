package com.sam.carromhelper

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.TextView
import kotlin.math.abs

class OverlayController(private val context: Context) {

    companion object {
        private const val TAG = "OverlayController"
    }

    enum class ControlState { AIM_HANDLES, CALIBRATE_HANDLES, HIDDEN }

    val aimView = AimOverlayView(context)

    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val dm = context.resources.displayMetrics
    private val dp = dm.density

    private var added = false
    private var state = ControlState.AIM_HANDLES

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

    private val handleSize = (38 * dp).toInt()
    private val halfHandle = handleSize / 2f

    private val strikerHandle = createHandleView(Color.GREEN, "S")
    private val targetHandle = createHandleView(Color.RED, "T")
    private val pocketHandle = createHandleView(Color.YELLOW, "P")
    private val tlHandle = createHandleView(Color.WHITE, "↖")
    private val brHandle = createHandleView(Color.WHITE, "↘")

    private val strikerParams = createHandleParams()
    private val targetParams = createHandleParams()
    private val pocketParams = createHandleParams()
    private val tlParams = createHandleParams()
    private val brParams = createHandleParams()

    private val toggleBtn = TextView(context)
    private val btnWidth = (68 * dp).toInt()
    private val btnHeight = (40 * dp).toInt()
    private val btnParams = WindowManager.LayoutParams(
        btnWidth,
        btnHeight,
        overlayType,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        x = (16 * dp).toInt()
        y = (160 * dp).toInt()
        alpha = 0.9f
    }

    init {
        aimView.ensureInitialized(dm.widthPixels, dm.heightPixels)
        syncParamsFromView()

        toggleBtn.apply {
            gravity = Gravity.CENTER
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                cornerRadius = 20f * dp
                setColor(Color.argb(240, 20, 20, 20))
                setStroke((2 * dp).toInt(), Color.CYAN)
            }
        }

        setupHandleDrag(strikerHandle, strikerParams) { pushAimHandles() }
        setupHandleDrag(targetHandle, targetParams) { pushAimHandles() }
        setupHandleDrag(pocketHandle, pocketParams) { pushAimHandles() }

        setupHandleDrag(tlHandle, tlParams) { pushBoardHandles(save = false) }
        setupHandleDrag(brHandle, brParams) { pushBoardHandles(save = false) }

        setupToggleButton()
    }

    private fun createHandleView(color: Int, label: String): TextView {
        return TextView(context).apply {
            text = label
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(if (color == Color.YELLOW || color == Color.WHITE) Color.BLACK else Color.WHITE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(225, Color.red(color), Color.green(color), Color.blue(color)))
                setStroke((2 * dp).toInt(), Color.WHITE)
            }
        }
    }

    private fun createHandleParams(): WindowManager.LayoutParams {
        return WindowManager.LayoutParams(
            handleSize,
            handleSize,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            alpha = 0.92f
        }
    }

    private fun syncParamsFromView() {
        strikerParams.x = (aimView.striker.x - halfHandle).toInt().coerceIn(0, dm.widthPixels - handleSize)
        strikerParams.y = (aimView.striker.y - halfHandle).toInt().coerceIn(0, dm.heightPixels - handleSize)

        targetParams.x = (aimView.target.x - halfHandle).toInt().coerceIn(0, dm.widthPixels - handleSize)
        targetParams.y = (aimView.target.y - halfHandle).toInt().coerceIn(0, dm.heightPixels - handleSize)

        pocketParams.x = (aimView.pocket.x - halfHandle).toInt().coerceIn(0, dm.widthPixels - handleSize)
        pocketParams.y = (aimView.pocket.y - halfHandle).toInt().coerceIn(0, dm.heightPixels - handleSize)

        tlParams.x = (aimView.boardTL.x - halfHandle).toInt().coerceIn(0, dm.widthPixels - handleSize)
        tlParams.y = (aimView.boardTL.y - halfHandle).toInt().coerceIn(0, dm.heightPixels - handleSize)

        brParams.x = (aimView.boardBR.x - halfHandle).toInt().coerceIn(0, dm.widthPixels - handleSize)
        brParams.y = (aimView.boardBR.y - halfHandle).toInt().coerceIn(0, dm.heightPixels - handleSize)
    }

    private fun pushAimHandles() {
        aimView.updateHandles(
            sX = strikerParams.x + halfHandle,
            sY = strikerParams.y + halfHandle,
            tX = targetParams.x + halfHandle,
            tY = targetParams.y + halfHandle,
            pX = pocketParams.x + halfHandle,
            pY = pocketParams.y + halfHandle
        )
    }

    private fun pushBoardHandles(save: Boolean) {
        aimView.updateBoardCorners(
            tlX = tlParams.x + halfHandle,
            tlY = tlParams.y + halfHandle,
            brX = brParams.x + halfHandle,
            brY = brParams.y + halfHandle,
            save = save
        )
    }

    fun show(): Boolean {
        if (added) return true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) {
            Log.e(TAG, "Overlay permission not granted")
            return false
        }
        return try {
            aimView.ensureInitialized(dm.widthPixels, dm.heightPixels)
            syncParamsFromView()
            wm.addView(aimView, aimParams)
            wm.addView(strikerHandle, strikerParams)
            wm.addView(targetHandle, targetParams)
            wm.addView(pocketHandle, pocketParams)
            wm.addView(tlHandle, tlParams)
            wm.addView(brHandle, brParams)
            wm.addView(toggleBtn, btnParams)
            added = true
            setControlState(ControlState.AIM_HANDLES)
            aimView.invalidate()
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to add overlay views", e)
            hide()
            false
        }
    }

    fun hide() {
        if (!added && !aimView.isAttachedToWindow) return
        listOf(toggleBtn, brHandle, tlHandle, pocketHandle, targetHandle, strikerHandle, aimView).forEach { v ->
            try {
                if (v.isAttachedToWindow) wm.removeViewImmediate(v)
            } catch (_: Exception) {
                try { wm.removeView(v) } catch (_: Exception) {}
            }
        }
        added = false
    }

    fun setControlState(newState: ControlState) {
        if (state == ControlState.CALIBRATE_HANDLES && newState != ControlState.CALIBRATE_HANDLES) {
            pushBoardHandles(save = true)
        }
        state = newState

        val showAim = newState == ControlState.AIM_HANDLES
        val showCal = newState == ControlState.CALIBRATE_HANDLES

        strikerHandle.visibility = if (showAim) View.VISIBLE else View.GONE
        targetHandle.visibility = if (showAim) View.VISIBLE else View.GONE
        pocketHandle.visibility = if (showAim) View.VISIBLE else View.GONE

        tlHandle.visibility = if (showCal) View.VISIBLE else View.GONE
        brHandle.visibility = if (showCal) View.VISIBLE else View.GONE

        aimView.showBoardFrame = showCal
        aimView.invalidate()

        toggleBtn.text = when (newState) {
            ControlState.AIM_HANDLES -> "AIM"
            ControlState.CALIBRATE_HANDLES -> "CAL"
            ControlState.HIDDEN -> "HIDE"
        }
    }

    fun cycleControlState() {
        val next = when (state) {
            ControlState.AIM_HANDLES -> ControlState.CALIBRATE_HANDLES
            ControlState.CALIBRATE_HANDLES -> ControlState.HIDDEN
            ControlState.HIDDEN -> ControlState.AIM_HANDLES
        }
        setControlState(next)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupHandleDrag(
        view: View,
        params: WindowManager.LayoutParams,
        onMoved: () -> Unit
    ) {
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0

        view.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX
                    downY = e.rawY
                    startX = params.x
                    startY = params.y
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = (startX + (e.rawX - downX).toInt()).coerceIn(0, dm.widthPixels - handleSize)
                    params.y = (startY + (e.rawY - downY).toInt()).coerceIn(0, dm.heightPixels - handleSize)
                    if (added) {
                        try { wm.updateViewLayout(view, params) } catch (_: Exception) {}
                    }
                    onMoved()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (state == ControlState.CALIBRATE_HANDLES) {
                        pushBoardHandles(save = true)
                    }
                }
            }
            true
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupToggleButton() {
        val slop = ViewConfiguration.get(context).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false

        toggleBtn.setOnTouchListener { _, e ->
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
                        btnParams.x = (startX + dx.toInt()).coerceIn(0, dm.widthPixels - btnWidth)
                        btnParams.y = (startY + dy.toInt()).coerceIn(0, dm.heightPixels - btnHeight)
                        if (added) {
                            try { wm.updateViewLayout(toggleBtn, btnParams) } catch (_: Exception) {}
                        }
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        cycleControlState()
                    }
                }
            }
            true
        }
    }
}
