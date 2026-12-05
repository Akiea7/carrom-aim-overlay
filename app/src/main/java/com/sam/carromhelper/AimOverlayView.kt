package com.sam.carromhelper

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import android.view.View
import kotlin.math.acos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * طبقة رسم فقط: لا تستقبل اللمس أبداً (FLAG_NOT_TOUCHABLE).
 * جميع الحسابات الهندسية تتم في recalculate() عند تغير المواقع، وليس داخل onDraw().
 */
class AimOverlayView(context: Context) : View(context) {

    private val dp = resources.displayMetrics.density
    private val prefs = context.getSharedPreferences("carrom_aim", Context.MODE_PRIVATE)

    val striker = PointF()
    val target = PointF()
    val pocket = PointF()
    val boardTL = PointF()
    val boardBR = PointF()
    private val board = RectF()

    var showGuideLines = true
    var showBankShot = true
    var showBoardFrame = false
    var contactOffset = 0f

    private var initialized = false

    // ───────── الأقلام ─────────
    private val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(140, 255, 255, 255)
        strokeWidth = 1.5f * dp
        style = Paint.Style.STROKE
    }

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.CYAN
        strokeWidth = 2.2f * dp
        style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(8f * dp, 6f * dp), 0f)
    }

    private val aimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.GREEN
        strokeWidth = 2.5f * dp
        style = Paint.Style.STROKE
    }

    private val reflectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.YELLOW
        strokeWidth = 2f * dp
        style = Paint.Style.STROKE
    }

    private val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * dp
    }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 14f * dp
        setShadowLayer(3f * dp, 0f, 0f, Color.BLACK)
    }

    // ───────── نتائج محسوبة مسبقاً ─────────
    private val ghost = PointF()
    private var ghostOk = false
    private var dirX = 0f
    private var dirY = 0f
    private var cutDeg = 0f
    private var angleCol = Color.GREEN
    private var degText = ""
    private var cachedSr = 0f
    private var cachedPr = 0f

    private val bankPts = FloatArray(8)
    private val bankLen = FloatArray(4)
    private val bankOk = BooleanArray(4)
    private var bestBank = -1

    fun ensureInitialized(screenW: Int, screenH: Int) {
        if (initialized || screenW <= 0 || screenH <= 0) return
        if (!loadBoard(screenW, screenH)) {
            val side = screenW * 0.87f
            val cx = screenW / 2f
            val cy = screenH * 0.43f
            boardTL.set(cx - side / 2f, cy - side / 2f)
            boardBR.set(cx + side / 2f, cy + side / 2f)
        }
        syncBoard()
        val bw = board.width()
        striker.set(board.centerX(), board.bottom - bw * 0.11f)
        target.set(board.centerX(), board.centerY())
        pocket.set(board.left + bw * 0.05f, board.top + bw * 0.05f)
        initialized = true
        recalculate()
    }

    fun updateBoardCorners(tlX: Float, tlY: Float, brX: Float, brY: Float, save: Boolean = false) {
        boardTL.set(tlX, tlY)
        boardBR.set(brX, brY)
        syncBoard()
        if (save) saveBoard()
        recalculate()
        invalidate()
    }

    fun updateHandles(sX: Float, sY: Float, tX: Float, tY: Float, pX: Float, pY: Float) {
        striker.set(sX, sY)
        target.set(tX, tY)
        pocket.set(pX, pY)
        recalculate()
        invalidate()
    }

    fun applyRemoteConfig(
        rect: RectF?,
        guideLines: Boolean,
        bankShot: Boolean,
        lineColor: Int,
        reflectionColor: Int
    ) {
        post {
            rect?.takeIf { it.width() > 50f && it.height() > 50f }?.let {
                boardTL.set(it.left, it.top)
                boardBR.set(it.right, it.bottom)
                syncBoard()
            }
            showGuideLines = guideLines
            showBankShot = bankShot
            linePaint.color = lineColor
            reflectionPaint.color = reflectionColor
            recalculate()
            invalidate()
        }
    }

    private fun syncBoard() {
        board.set(
            min(boardTL.x, boardBR.x), min(boardTL.y, boardBR.y),
            max(boardTL.x, boardBR.x), max(boardTL.y, boardBR.y)
        )
    }

    private fun saveBoard() {
        val w = resources.displayMetrics.widthPixels
        val h = resources.displayMetrics.heightPixels
        if (w <= 0 || h <= 0) return
        prefs.edit()
            .putFloat("l", board.left / w)
            .putFloat("t", board.top / h)
            .putFloat("r", board.right / w)
            .putFloat("b", board.bottom / h)
            .apply()
    }

    private fun loadBoard(w: Int, h: Int): Boolean {
        if (!prefs.contains("l")) return false
        boardTL.set(prefs.getFloat("l", 0f) * w, prefs.getFloat("t", 0f) * h)
        boardBR.set(prefs.getFloat("r", 1f) * w, prefs.getFloat("b", 1f) * h)
        return true
    }

    private fun contact(): Float =
        if (contactOffset > 0f) contactOffset else board.width() * 0.049f

    private fun distToSegment(
        px: Float, py: Float,
        ax: Float, ay: Float,
        bx: Float, by: Float
    ): Float {
        val abx = bx - ax
        val aby = by - ay
        val len2 = abx * abx + aby * aby
        if (len2 < 0.001f) return hypot(px - ax, py - ay)
        val t = (((px - ax) * abx + (py - ay) * aby) / len2).coerceIn(0f, 1f)
        return hypot(px - (ax + t * abx), py - (ay + t * aby))
    }

    /** يعيد حساب Ghost Ball وزاوية القطع ومسارات الارتداد عند تغيير المواقع فقط */
    fun recalculate() {
        val vx = pocket.x - target.x
        val vy = pocket.y - target.y
        val d = hypot(vx, vy)
        if (d < 1f) {
            ghostOk = false
            bestBank = -1
            return
        }

        dirX = vx / d
        dirY = vy / d
        val c = contact()
        cachedSr = c * 0.56f
        cachedPr = c - cachedSr

        ghost.set(target.x - dirX * c, target.y - dirY * c)
        ghostOk = true

        val ix = ghost.x - striker.x
        val iy = ghost.y - striker.y
        val il = hypot(ix, iy)
        cutDeg = if (il < 1f) {
            0f
        } else {
            val cos = ((ix * dirX + iy * dirY) / il).coerceIn(-1f, 1f)
            Math.toDegrees(acos(cos.toDouble())).toFloat()
        }

        angleCol = when {
            cutDeg <= 60f -> Color.GREEN
            cutDeg <= 80f -> Color.rgb(255, 165, 0)
            else -> Color.RED
        }
        degText = "${cutDeg.toInt()}°"

        computeBankShots(c, cachedSr)
    }

    private fun computeBankShots(c: Float, inset: Float) {
        bestBank = -1
        for (i in 0..3) bankOk[i] = false

        val l = board.left + inset
        val r = board.right - inset
        val t = board.top + inset
        val b = board.bottom - inset
        val sx = striker.x
        val sy = striker.y
        val gx = ghost.x
        val gy = ghost.y

        if (sx <= l || sx >= r || sy <= t || sy >= b) return
        if (gx <= l || gx >= r || gy <= t || gy >= b) return

        for (i in 0..3) {
            var bx = 0f
            var by = 0f
            when (i) {
                0 -> {
                    val k = (sx - l) / ((sx - l) + (gx - l))
                    bx = l
                    by = sy + (gy - sy) * k
                }
                1 -> {
                    val k = (r - sx) / ((r - sx) + (r - gx))
                    bx = r
                    by = sy + (gy - sy) * k
                }
                2 -> {
                    val k = (sy - t) / ((sy - t) + (gy - t))
                    bx = sx + (gx - sx) * k
                    by = t
                }
                else -> {
                    val k = (b - sy) / ((b - sy) + (b - gy))
                    bx = sx + (gx - sx) * k
                    by = b
                }
            }

            val ix = gx - bx
            val iy = gy - by
            val il = hypot(ix, iy)
            if (il < 1f) continue
            if ((ix * dirX + iy * dirY) / il < 0.17f) continue
            if (distToSegment(target.x, target.y, sx, sy, bx, by) < c * 0.98f) continue

            val len = hypot(bx - sx, by - sy) + il
            bankOk[i] = true
            bankPts[2 * i] = bx
            bankPts[2 * i + 1] = by
            bankLen[i] = len
            if (bestBank < 0 || len < bankLen[bestBank]) bestBank = i
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!initialized) return

        if (showBoardFrame) {
            canvas.drawRect(board, framePaint)
        }

        if (!ghostOk) return

        if (showGuideLines) {
            canvas.drawLine(target.x, target.y, pocket.x, pocket.y, linePaint)

            aimPaint.color = angleCol
            canvas.drawLine(striker.x, striker.y, ghost.x, ghost.y, aimPaint)

            circlePaint.color = angleCol
            canvas.drawCircle(ghost.x, ghost.y, cachedSr, circlePaint)

            circlePaint.color = Color.argb(200, 255, 255, 255)
            canvas.drawCircle(target.x, target.y, cachedPr, circlePaint)

            textPaint.color = angleCol
            canvas.drawText(degText, ghost.x + cachedSr + 4f * dp, ghost.y - cachedSr, textPaint)
        }

        if (showBankShot && bestBank >= 0) {
            for (i in 0..3) {
                if (!bankOk[i]) continue
                val bx = bankPts[2 * i]
                val by = bankPts[2 * i + 1]
                reflectionPaint.alpha = if (i == bestBank) 255 else 80
                canvas.drawLine(striker.x, striker.y, bx, by, reflectionPaint)
                canvas.drawLine(bx, by, ghost.x, ghost.y, reflectionPaint)
            }
            reflectionPaint.alpha = 255
            canvas.drawCircle(bankPts[2 * bestBank], bankPts[2 * bestBank + 1], 4f * dp, reflectionPaint)
        }
    }
}
