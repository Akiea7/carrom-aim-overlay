package com.sam.carromhelper

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot

class AimOverlayView(context: Context) : View(context) {

    private var striker = PointF(540f, 500f)
    private var target = PointF(540f, 1100f)
    private var pocket = PointF(150f, 1650f)

    var boardRect = RectF(90f, 580f, 990f, 1480f)
    var showGuideLines = true
    var showBankShot = true
    var handleRadius = 28f

    private var activePoint: PointF? = null
    private val touchRadius = 70f

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.CYAN
        strokeWidth = 5f
        style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(20f, 15f), 0f)
    }

    private val reflectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.YELLOW
        strokeWidth = 5f
        style = Paint.Style.STROKE
    }

    private val boardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(90, 255, 255, 255)
        strokeWidth = 3f
        style = Paint.Style.STROKE
    }

    private val pointPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun applyRemoteConfig(
        rect: RectF?,
        guideLines: Boolean,
        bankShot: Boolean,
        lineColor: Int,
        reflectionColor: Int,
        radius: Float
    ) {
        rect?.let { boardRect = it }
        showGuideLines = guideLines
        showBankShot = bankShot
        linePaint.color = lineColor
        reflectionPaint.color = reflectionColor
        handleRadius = radius
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        canvas.drawRect(boardRect, boardPaint)

        if (showGuideLines) {
            canvas.drawLine(striker.x, striker.y, target.x, target.y, linePaint)
            canvas.drawLine(target.x, target.y, pocket.x, pocket.y, linePaint)
        }

        if (showBankShot) {
            drawReflectionRay(canvas)
        }

        drawHandle(canvas, striker, Color.GREEN)
        drawHandle(canvas, target, Color.RED)
        drawHandle(canvas, pocket, Color.YELLOW)
    }

    private fun drawReflectionRay(canvas: Canvas) {
        val dx = target.x - striker.x
        val dy = target.y - striker.y
        if (dx == 0f && dy == 0f) return

        var tMin = Float.MAX_VALUE
        var hitVertical = false

        if (dx > 0) {
            val t = (boardRect.right - striker.x) / dx
            if (t > 0 && t < tMin) { tMin = t; hitVertical = true }
        } else if (dx < 0) {
            val t = (boardRect.left - striker.x) / dx
            if (t > 0 && t < tMin) { tMin = t; hitVertical = true }
        }

        if (dy > 0) {
            val t = (boardRect.bottom - striker.y) / dy
            if (t > 0 && t < tMin) { tMin = t; hitVertical = false }
        } else if (dy < 0) {
            val t = (boardRect.top - striker.y) / dy
            if (t > 0 && t < tMin) { tMin = t; hitVertical = false }
        }

        if (tMin < Float.MAX_VALUE) {
            val hitX = striker.x + dx * tMin
            val hitY = striker.y + dy * tMin

            val refDx = if (hitVertical) -dx else dx
            val refDy = if (hitVertical) dy else -dy

            canvas.drawLine(hitX, hitY, hitX + refDx * 1.5f, hitY + refDy * 1.5f, reflectionPaint)
        }
    }

    private fun drawHandle(canvas: Canvas, p: PointF, color: Int) {
        pointPaint.color = Color.argb(140, Color.red(color), Color.green(color), Color.blue(color))
        pointPaint.style = Paint.Style.FILL
        canvas.drawCircle(p.x, p.y, handleRadius, pointPaint)

        pointPaint.color = Color.WHITE
        pointPaint.style = Paint.Style.STROKE
        pointPaint.strokeWidth = 4f
        canvas.drawCircle(p.x, p.y, handleRadius, pointPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                activePoint = listOf(striker, target, pocket).minByOrNull {
                    hypot(event.x - it.x, event.y - it.y)
                }?.takeIf { hypot(event.x - it.x, event.y - it.y) <= touchRadius }
                return activePoint != null
            }
            MotionEvent.ACTION_MOVE -> {
                activePoint?.let {
                    it.x = event.x
                    it.y = event.y
                    invalidate()
                    return true
                }
            }
            MotionEvent.ACTION_UP -> {
                activePoint = null
            }
        }
        return false
    }
}
