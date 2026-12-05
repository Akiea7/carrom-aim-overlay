package com.sam.carromhelper

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.acos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

class AimOverlayView(context: Context) : View(context) {

    enum class Mode { PLAY, AIM, CALIBRATE }

    private val dp = resources.displayMetrics.density
    private val prefs = context.getSharedPreferences("carrom_aim", Context.MODE_PRIVATE)

    private val striker = PointF()
    private val target = PointF()
    private val pocket = PointF()
    private val boardTL = PointF()
    private val boardBR = PointF()
    private val board = RectF()

    private val aimHandles = arrayOf(striker, target, pocket)
    private val calHandles = arrayOf(boardTL, boardBR)

    private var boardReady = false
    private var pointsReady = false

    var boardRect: RectF
        get() = RectF(board)
        set(value) {
            boardTL.set(value.left, value.top)
            boardBR.set(value.right, value.bottom)
            syncBoard()
            saveBoard()
            boardReady = true
            invalidate()
        }

    var showGuideLines = true
    var showBankShot = true
    var showBoardFrame = false
    var handleRadius = 10f * dp
    var contactOffset = 0f

    var mode: Mode = Mode.AIM
        set(value) {
            field = value
            active = null
            activePointerId = -1
            invalidate()
        }

    private var active: PointF? = null
    private var activePointerId = -1
    private var grabDx = 0f
    private var grabDy = 0f
    private val touchRadius = 26f * dp

    private val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(150, 255, 255, 255)
        strokeWidth = 1.5f * dp
        style = Paint.Style.STROKE
    }

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.CYAN
        strokeWidth = 2f * dp
        style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(8f * dp, 6f * dp), 0f)
    }

    private val aimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.GREEN
        strokeWidth = 2f * dp
        style = Paint.Style.STROKE
    }

    private val reflectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.YELLOW
        strokeWidth = 2f * dp
        style = Paint.Style.STROKE
    }

    private val pointPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 14f * dp
        setShadowLayer(3f * dp, 0f, 0f, Color.BLACK)
    }

    private val ghost = PointF()
    private var ghostOk = false
    private var dirX = 0f
    private var dirY = 0f
    private var cutDeg = 0f
    private var lastDeg = -1
    private var degText = ""

    private val bankPts = FloatArray(8)
    private val bankLen = FloatArray(4)
    private val bankOk = BooleanArray(4)

    fun applyRemoteConfig(
        rect: RectF?,
        guideLines: Boolean,
        bankShot: Boolean,
        lineColor: Int,
        reflectionColor: Int,
        radius: Float
    ) {
        post {
            rect?.takeIf { it.width() > 50f && it.height() > 50f }?.let {
                boardRect = it
            }
            showGuideLines = guideLines
            showBankShot = bankShot
            linePaint.color = lineColor
            reflectionPaint.color = reflectionColor
            if (radius > 0f) handleRadius = radius
            invalidate()
        }
    }

    fun resetBoard() {
        prefs.edit().clear().apply()
        boardReady = false
        pointsReady = false
        if (width > 0 && height > 0) onSizeChanged(width, height, width, height)
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return

        if (!boardReady) {
            if (!loadBoard(w, h)) {
                val side = w * 0.87f
                val cx = w / 2f
                val cy = h * 0.43f
                boardTL.set(cx - side / 2f, cy - side / 2f)
                boardBR.set(cx + side / 2f, cy + side / 2f)
            }
            syncBoard()
            boardReady = true
        }

        if (!pointsReady) {
            val bw = board.width()
            striker.set(board.centerX(), board.bottom - bw * 0.11f)
            target.set(board.centerX(), board.centerY())
            pocket.set(board.left + bw * 0.05f, board.top + bw * 0.05f)
            pointsReady = true
        }
    }

    private fun syncBoard() {
        board.set(
            min(boardTL.x, boardBR.x), min(boardTL.y, boardBR.y),
            max(boardTL.x, boardBR.x), max(boardTL.y, boardBR.y)
        )
    }

    private fun saveBoard() {
        if (width <= 0 || height <= 0) return
        prefs.edit()
            .putFloat("l", board.left / width)
            .putFloat("t", board.top / height)
            .putFloat("r", board.right / width)
            .putFloat("b", board.bottom / height)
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

    private fun strikerR(): Float = contact() * 0.56f
    private fun pieceR(): Float = contact() - strikerR()

    private fun computeShot() {
        val vx = pocket.x - target.x
        val vy = pocket.y - target.y
        val d = hypot(vx, vy)
        if (d < 1f) {
            ghostOk = false
            cutDeg = 0f
            lastDeg = -1
            degText = ""
            return
        }
        dirX = vx / d
        dirY = vy / d
        val c = contact()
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
    }

    private fun angleColor(deg: Float): Int = when {
        deg <= 60f -> Color.GREEN
        deg <= 80f -> Color.rgb(255, 165, 0)
        else -> Color.RED
    }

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

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!boardReady) return

        val editing = mode != Mode.PLAY
        if (editing) canvas.drawColor(Color.argb(28, 0, 0, 0))

        if (editing || showBoardFrame) {
            framePaint.strokeWidth = (if (mode == Mode.CALIBRATE) 3f else 1.5f) * dp
            canvas.drawRect(board, framePaint)
        }

        if (mode != Mode.CALIBRATE) {
            computeShot()
            if (ghostOk) {
                if (showGuideLines) drawGuides(canvas)
                if (showBankShot) drawBankShots(canvas)
            }
        }

        when (mode) {
            Mode.AIM -> {
                drawHandle(canvas, striker, Color.GREEN)
                drawHandle(canvas, target, Color.RED)
                drawHandle(canvas, pocket, Color.YELLOW)
            }
            Mode.CALIBRATE -> {
                drawHandle(canvas, boardTL, Color.WHITE)
                drawHandle(canvas, boardBR, Color.WHITE)
            }
            Mode.PLAY -> {
                drawDot(canvas, striker, Color.GREEN)
                drawDot(canvas, target, Color.RED)
                drawDot(canvas, pocket, Color.YELLOW)
            }
        }
    }

    private fun drawGuides(canvas: Canvas) {
        val col = angleColor(cutDeg)
        val sr = strikerR()
        val pr = pieceR()

        canvas.drawLine(target.x, target.y, pocket.x, pocket.y, linePaint)

        aimPaint.color = col
        canvas.drawLine(striker.x, striker.y, ghost.x, ghost.y, aimPaint)

        pointPaint.style = Paint.Style.STROKE
        pointPaint.strokeWidth = 1.5f * dp
        pointPaint.color = col
        canvas.drawCircle(ghost.x, ghost.y, sr, pointPaint)
        pointPaint.color = Color.argb(200, 255, 255, 255)
        canvas.drawCircle(target.x, target.y, pr, pointPaint)

        val deg = cutDeg.toInt()
        if (deg != lastDeg) {
            lastDeg = deg
            degText = "${deg}°"
        }
        textPaint.color = col
        canvas.drawText(degText, ghost.x + sr + 4f * dp, ghost.y - sr, textPaint)
    }

    private fun drawBankShots(canvas: Canvas) {
        val c = contact()
        val inset = strikerR()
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

        var best = -1
        for (i in 0..3) {
            bankOk[i] = false
            var bx = 0f
            var by = 0f
            when (i) {
                0 -> {
                    val denom = (sx - l) + (gx - l)
                    if (denom == 0f) continue
                    val k = (sx - l) / denom
                    bx = l
                    by = sy + (gy - sy) * k
                }
                1 -> {
                    val denom = (r - sx) + (r - gx)
                    if (denom == 0f) continue
                    val k = (r - sx) / denom
                    bx = r
                    by = sy + (gy - sy) * k
                }
                2 -> {
                    val denom = (sy - t) + (gy - t)
                    if (denom == 0f) continue
                    val k = (sy - t) / denom
                    bx = sx + (gx - sx) * k
                    by = t
                }
                3 -> {
                    val denom = (b - sy) + (b - gy)
                    if (denom == 0f) continue
                    val k = (b - sy) / denom
                    bx = sx + (gx - sx) * k
                    by = b
                }
            }

            val ix = gx - bx
            val iy = gy - by
            val il = hypot(ix, iy)
            if (il < 1f) continue
            if ((ix * dirX + iy * dirY) / il < -0.17f) continue
            if (distToSegment(target.x, target.y, sx, sy, bx, by) < c * 1.05f) continue

            val len = hypot(bx - sx, by - sy) + il
            bankOk[i] = true
            bankPts[2 * i] = bx
            bankPts[2 * i + 1] = by
            bankLen[i] = len
            if (best < 0 || len < bankLen[best]) best = i
        }
        if (best < 0) return

        for (i in 0..3) {
            if (!bankOk[i]) continue
            val bx = bankPts[2 * i]
            val by = bankPts[2 * i + 1]
            reflectionPaint.alpha = if (i == best) 255 else 80
            canvas.drawLine(sx, sy, bx, by, reflectionPaint)
            canvas.drawLine(bx, by, gx, gy, reflectionPaint)
        }
        reflectionPaint.alpha = 255
        canvas.drawCircle(bankPts[2 * best], bankPts[2 * best + 1], 4f * dp, reflectionPaint)
    }

    private fun drawHandle(canvas: Canvas, p: PointF, color: Int) {
        pointPaint.style = Paint.Style.FILL
        pointPaint.color = Color.argb(140, Color.red(color), Color.green(color), Color.blue(color))
        canvas.drawCircle(p.x, p.y, handleRadius, pointPaint)

        pointPaint.style = Paint.Style.STROKE
        pointPaint.strokeWidth = 1.5f * dp
        pointPaint.color = Color.WHITE
        canvas.drawCircle(p.x, p.y, handleRadius, pointPaint)
    }

    private fun drawDot(canvas: Canvas, p: PointF, color: Int) {
        pointPaint.style = Paint.Style.FILL
        pointPaint.color = color
        canvas.drawCircle(p.x, p.y, handleRadius * 0.3f, pointPaint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (mode == Mode.PLAY) return false

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val handles = if (mode == Mode.CALIBRATE) calHandles else aimHandles
                var best: PointF? = null
                var bestDist = touchRadius
                for (p in handles) {
                    val d = hypot(event.x - p.x, event.y - p.y)
                    if (d <= bestDist) {
                        bestDist = d
                        best = p
                    }
                }
                active = best
                if (best == null) return false
                activePointerId = event.getPointerId(0)
                grabDx = best.x - event.x
                grabDy = best.y - event.y
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val p = active ?: return false
                val i = event.findPointerIndex(activePointerId)
                if (i < 0) return false
                p.x = (event.getX(i) + grabDx).coerceIn(0f, width.toFloat())
                p.y = (event.getY(i) + grabDy).coerceIn(0f, height.toFloat())
                if (mode == Mode.CALIBRATE) syncBoard()
                invalidate()
                return true
            }

            MotionEvent.ACTION_POINTER_UP -> {
                if (event.getPointerId(event.actionIndex) == activePointerId) endDrag()
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val had = active != null
                endDrag()
                return had
            }

            else -> return false  // ✅ إضافة else لإصلاح exhaustive when
        }
    }

    private fun endDrag() {
        if (active != null && mode == Mode.CALIBRATE) saveBoard()
        active = null
        activePointerId = -1
    }
}
