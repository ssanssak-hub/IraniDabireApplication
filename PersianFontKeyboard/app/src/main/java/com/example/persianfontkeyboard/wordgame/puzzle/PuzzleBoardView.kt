package com.example.persianfontkeyboard.wordgame.puzzle

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import com.example.persianfontkeyboard.AppLang
import kotlin.math.hypot

/**
 * صفحهٔ جورچین نگاره: تصویر مربعی به n×n تکه بریده و درهم‌ریخته می‌شود.
 * جابه‌جایی: تکه را با انگشت بکشید و روی تکهٔ دیگر رها کنید، یا دو تکه را پشت‌سرهم لمس کنید.
 * (هر جابه‌جاییِ دو تکه یک «حرکت» است؛ هر درهم‌ریختگی با جابه‌جایی حل‌شدنی است.)
 */
class PuzzleBoardView(ctx: Context) : View(ctx) {

    var n = 3
        private set
    var moves = 0
        private set
    var solved = false
        private set
    var locked = false

    var onMove: (() -> Unit)? = null
    var onSolved: (() -> Unit)? = null

    /** دور تکه‌هایی که در جای درست‌اند خط سبز می‌کشد. */
    var showHints = false
        set(v) { field = v; invalidate() }

    /** تصویر کامل را (نیمه‌شفاف) روی صفحه نشان می‌دهد. */
    var showPreview = false
        set(v) { field = v; invalidate() }

    var boardColor: Int = Color.DKGRAY
    var hintColor: Int = Color.GREEN
    var selectColor: Int = Color.YELLOW

    private var bmp: Bitmap? = null
    private var perm = IntArray(0)          // perm[جا] = شمارهٔ تکه‌ای که اکنون آنجاست
    private var selected = -1
    private var dragFrom = -1
    private var dragging = false
    private var dragX = 0f
    private var dragY = 0f
    private var downX = 0f
    private var downY = 0f
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x66000000 }
    private val src = Rect()
    private val dst = RectF()

    private fun dp(v: Float): Float = v * resources.displayMetrics.density

    fun start(b: Bitmap, size: Int) {
        bmp = b
        n = size.coerceAtLeast(2)
        val total = n * n
        val rnd = java.util.Random()
        var p: IntArray
        do {
            p = IntArray(total) { it }
            for (i in total - 1 downTo 1) {
                val j = rnd.nextInt(i + 1)
                val t = p[i]; p[i] = p[j]; p[j] = t
            }
        } while (p.indices.count { p[it] == it } > total / 3)   // حداکثر یک‌سوم تکه‌ها از اول درست باشند
        perm = p
        moves = 0
        selected = -1
        dragFrom = -1
        dragging = false
        solved = false
        showHints = false
        showPreview = false
        updateDesc()
        invalidate()
    }

    fun reshuffle() { bmp?.let { start(it, n) } }

    fun correctCount(): Int = perm.indices.count { perm[it] == it }

    private fun updateDesc() {
        contentDescription = AppLang.t(
            "جورچین ${n}×$n؛ ${correctCount()} تکه از ${n * n} در جای درست است",
            "Puzzle ${n}x$n; ${correctCount()} of ${n * n} pieces are in place"
        )
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec).let { if (it <= 0) dp(300f).toInt() else it }
        setMeasuredDimension(w, w)
    }

    private fun cellAt(x: Float, y: Float): Int {
        if (x < 0f || y < 0f || x >= width || y >= height) return -1
        val cell = width / n.toFloat()
        val c = (x / cell).toInt().coerceIn(0, n - 1)
        val r = (y / cell).toInt().coerceIn(0, n - 1)
        return r * n + c
    }

    private fun drawPiece(canvas: Canvas, b: Bitmap, pos: Int, piece: Int, left: Float, top: Float, size: Float) {
        val s = minOf(b.width, b.height) / n
        val pr = piece / n
        val pc = piece % n
        src.set(pc * s, pr * s, (pc + 1) * s, (pr + 1) * s)
        val g = dp(1.5f)
        dst.set(left + g, top + g, left + size - g, top + size - g)
        canvas.drawBitmap(b, src, dst, paint)
        if (pos >= 0 && showHints && piece == pos) {
            stroke.color = hintColor
            stroke.strokeWidth = dp(3f)
            canvas.drawRect(dst, stroke)
        }
        if (pos >= 0 && pos == selected) {
            stroke.color = selectColor
            stroke.strokeWidth = dp(4f)
            canvas.drawRect(dst, stroke)
        }
    }

    override fun onDraw(canvas: Canvas) {
        val b = bmp ?: return
        val w = width.toFloat()
        dst.set(0f, 0f, w, w)
        if (solved) {
            canvas.drawBitmap(b, null, dst, paint)
            return
        }
        canvas.drawColor(boardColor)
        val cell = w / n
        for (pos in perm.indices) {
            if (dragging && pos == dragFrom) continue
            drawPiece(canvas, b, pos, perm[pos], (pos % n) * cell, (pos / n) * cell, cell)
        }
        if (dragging && dragFrom >= 0) {
            // خانهٔ مقصد را پررنگ می‌کند
            val to = cellAt(dragX, dragY)
            if (to >= 0) {
                stroke.color = selectColor
                stroke.strokeWidth = dp(4f)
                val l = (to % n) * cell
                val t = (to / n) * cell
                canvas.drawRect(l + dp(2f), t + dp(2f), l + cell - dp(2f), t + cell - dp(2f), stroke)
            }
            val size = cell * 1.06f
            val l = dragX - size / 2
            val t = dragY - size / 2
            canvas.drawRect(l + dp(4f), t + dp(4f), l + size + dp(4f), t + size + dp(4f), shadow)
            drawPiece(canvas, b, -1, perm[dragFrom], l, t, size)
        }
        if (showPreview) {
            paint.alpha = 215
            dst.set(0f, 0f, w, w)
            canvas.drawBitmap(b, null, dst, paint)
            paint.alpha = 255
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (bmp == null || solved || locked) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                downX = e.x
                downY = e.y
                dragFrom = cellAt(e.x, e.y)
                dragging = false
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragFrom >= 0) {
                    if (!dragging && hypot(e.x - downX, e.y - downY) > slop) {
                        dragging = true
                        selected = -1
                    }
                    if (dragging) {
                        dragX = e.x
                        dragY = e.y
                        invalidate()
                    }
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                val from = dragFrom
                if (from >= 0) {
                    if (dragging) {
                        val to = cellAt(e.x, e.y)
                        dragging = false
                        dragFrom = -1
                        if (to >= 0 && to != from) swap(from, to) else invalidate()
                    } else {
                        dragFrom = -1
                        tap(from)
                    }
                }
                performClick()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                dragging = false
                dragFrom = -1
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(e)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun tap(pos: Int) {
        when {
            selected < 0 -> { selected = pos; invalidate() }
            selected == pos -> { selected = -1; invalidate() }
            else -> { val a = selected; selected = -1; swap(a, pos) }
        }
    }

    private fun swap(a: Int, b: Int) {
        val t = perm[a]; perm[a] = perm[b]; perm[b] = t
        moves++
        updateDesc()
        invalidate()
        onMove?.invoke()
        if (perm.indices.all { perm[it] == it }) {
            solved = true
            showHints = false
            showPreview = false
            invalidate()
            onSolved?.invoke()
        }
    }
}
