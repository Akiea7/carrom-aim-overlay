package com.sam.carromhelper

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot

class AimOverlayView(context: Context) : View(context) {

    // النقطة الخضراء: الضارب | الحمراء: القطعة الهدف (أو نقطة الارتداد على الجدار) | الصفراء: الجيب
    private var striker = PointF(540f, 1550f)
    private var target = PointF(540f, 1050f)
    private var pocket = PointF(140f, 620f)

    // أبعاد اللوح الداخلي (تُعدّل من config.json لتطابق شاشتك)
    var boardRect = RectF(70f, 560f, 1010f, 1500f)
    var showGuideLines = true
    var showBankShot = true
    var handleRadius = 28f

    // المسافة التقريبية لنقطة تلامس الضارب خلف القطعة الهدف (بالبكسل)
    var contactOffset = 34f

    private var activePoint: PointF? = null
    private val touchRadius = 65f

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.CYAN
        strokeWidth = 5f
        style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(20f, 15f), 0f)
    }

    private val aimToGhostPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.GREEN
        strokeWidth = 5f
        style = Paint.Style.STROKE
    }

    private val reflectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.YELLOW
        strokeWidth = 5f
        style = Paint.Style.STROKE
    }

    private val boardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(110, 255, 255, 255)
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

        // إطار اللوح لمعايرة مقاسه على شاشتك
        canvas.drawRect(boardRect, boardPaint)

        // حساب نقطة التلامس (Ghost Point) خلف القطعة الهدف بالاتجاه المعاكس للجيب
        val vx = pocket.x - target.x
        val vy = pocket.y - target.y
        val dist = hypot(vx, vy)
        val ghostPoint = if (dist > 1f) {
            PointF(
                target.x - (vx / dist) * contactOffset,
                target.y - (vy / dist) * contactOffset
            )
        } else {
            PointF(target.x, target.y)
        }

        if (showGuideLines) {
            // خط مسار القطعة من الهدف إلى الجيب
            canvas.drawLine(target.x, target.y, pocket.x, pocket.y, linePaint)
            // خط تصويب الضارب نحو نقطة التلامس الصحيحة خلف القطعة
            canvas.drawLine(striker.x, striker.y, ghostPoint.x, ghostPoint.y, aimToGhostPaint)
            // دائرة صغيرة توضح نقطة التلامس
            pointPaint.color = Color.argb(150, 0, 255, 120)
            pointPaint.style = Paint.Style.STROKE
            pointPaint.strokeWidth = 3f
            canvas.drawCircle(ghostPoint.x, ghostPoint.y, contactOffset * 0.65f, pointPaint)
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

            canvas.drawLine(hitX, hitY, hitX + refDx * 1.2f, hitY + refDy * 1.2f, reflectionPaint)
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
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                activePoint = listOf(striker, target, pocket).minByOrNull {
                    hypot(event.x - it.x, event.y - it.y)
                }?.takeIf { hypot(event.x - it.x, event.y - it.y) <= touchRadius }
                // نرجع true فقط إذا لمس المستخدم إحدى النقاط الثلاث؛ وإلا نرجع false ليمر اللمس للعبة/النظام
                return activePoint != null
            }
            MotionEvent.ACTION_MOVE -> {
                val point = activePoint ?: return false
                point.x = event.x
                point.y = event.y
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val hadActive = activePoint != null
                activePoint = null
                return hadActive
            }
        }
        return false
    }
}
