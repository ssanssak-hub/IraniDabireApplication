package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.text.TextPaint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.max
import kotlin.random.Random

/**
 * بوم طراحی آزاد: پس‌زمینه (رنگ یا عکس) + حروف دبیره + ضربه‌های قلم.
 * هر ضربه با زمان ثبت می‌شود تا پخش و خروجی متحرک ممکن باشد.
 */
class FreeDesignCanvasView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    enum class Tool { DRAW, MOVE_LETTERS }

    var tool: Tool = Tool.DRAW
    var scriptMode: Boolean = true
    var rtlLetters: Boolean = true
    var letters: List<String> = emptyList()
        set(value) { field = value; invalidate() }

    var letterTypeface: Typeface = Typeface.DEFAULT
    var letterColor: Int = Color.BLACK
    var letterSizePx: Float = 96f
        set(value) { field = value.coerceAtLeast(12f); invalidate() }
    var letterAlpha: Int = 255
        set(value) { field = value.coerceIn(0, 255); invalidate() }
    var letterOffsetX = 0f
    var letterOffsetY = 0f

    var bgColor: Int = Color.WHITE
    var bgBitmap: Bitmap? = null
        set(value) {
            field = value
            invalidate()
        }
    var bgAlpha: Int = 255
        set(value) { field = value.coerceIn(0, 255); invalidate() }

    var pen: DesignPen = FreeDesignPens.all.first()
    var penColor: Int = Color.BLACK
    var penSize: Float = 18f
    var penAlpha: Int = 255

    val strokes = ArrayList<DesignStroke>()
    private val redo = ArrayList<DesignStroke>()
    private var live: DesignStroke? = null
    private var cache: Bitmap? = null
    private var cacheCanvas: Canvas? = null
    private var cacheDirty = true

    var playbackCutoff: Long? = null
    var playing: Boolean = false

    private var dragLastX = 0f
    private var dragLastY = 0f
    private var draggingLetters = false

    var onStrokesChanged: (() -> Unit)? = null

    fun canUndo(): Boolean = strokes.isNotEmpty()
    fun canRedo(): Boolean = redo.isNotEmpty()
    fun hasInk(): Boolean = strokes.isNotEmpty() || live != null

    fun undo() {
        if (strokes.isEmpty()) return
        redo.add(strokes.removeAt(strokes.lastIndex))
        cacheDirty = true
        invalidate()
        onStrokesChanged?.invoke()
    }

    fun redo() {
        if (redo.isEmpty()) return
        strokes.add(redo.removeAt(redo.lastIndex))
        cacheDirty = true
        invalidate()
        onStrokesChanged?.invoke()
    }

    fun clearInk() {
        strokes.clear()
        redo.clear()
        live = null
        cacheDirty = true
        invalidate()
        onStrokesChanged?.invoke()
    }

    fun durationMs(): Long {
        if (strokes.isEmpty()) return 800L
        val start = strokes.first().startTime
        val end = strokes.maxOf { it.endTime }
        return (end - start).coerceAtLeast(400L)
    }

    /** لحظهٔ نسبی ۰ تا duration را روی بوم می‌کشد (برای پخش و فریم خروجی). */
    fun renderAt(timeMs: Long, dest: Bitmap) {
        val c = Canvas(dest)
        val vw = width.coerceAtLeast(1).toFloat()
        val vh = height.coerceAtLeast(1).toFloat()
        c.scale(dest.width / vw, dest.height / vh)
        drawScene(c, width.coerceAtLeast(1), height.coerceAtLeast(1), timeMs)
    }

    fun renderFinal(width: Int = measuredWidth.coerceAtLeast(1), height: Int = measuredHeight.coerceAtLeast(1)): Bitmap {
        val bmp = Bitmap.createBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        renderAt(Long.MAX_VALUE, bmp)
        return bmp
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        cache?.recycle()
        cache = null
        cacheCanvas = null
        cacheDirty = true
    }

    override fun onDraw(canvas: Canvas) {
        drawScene(canvas, width, height, playbackCutoff)
    }

    private fun drawScene(canvas: Canvas, w: Int, h: Int, cutoff: Long?) {
        canvas.drawColor(Color.WHITE)
        drawBackground(canvas, w, h)
        if (scriptMode && letters.isNotEmpty()) drawLetters(canvas, w, h)
        if (cutoff == null) {
            ensureCache(w, h)
            cache?.let { canvas.drawBitmap(it, 0f, 0f, null) }
            live?.let { drawStroke(canvas, it, null) }
        } else {
            for (s in strokes) drawStroke(canvas, s, cutoff)
            live?.let { drawStroke(canvas, it, cutoff) }
        }
    }

    private fun drawBackground(canvas: Canvas, w: Int, h: Int) {
        val bmp = bgBitmap
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { alpha = bgAlpha }
        if (bmp != null && !bmp.isRecycled) {
            val scale = max(w / bmp.width.toFloat(), h / bmp.height.toFloat())
            val dw = bmp.width * scale
            val dh = bmp.height * scale
            val dx = (w - dw) / 2f
            val dy = (h - dh) / 2f
            canvas.drawBitmap(bmp, Rect(0, 0, bmp.width, bmp.height), RectF(dx, dy, dx + dw, dy + dh), paint)
        } else {
            val p = Paint().apply {
                color = bgColor
                alpha = bgAlpha
                style = Paint.Style.FILL
            }
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        }
    }

    private fun drawLetters(canvas: Canvas, w: Int, h: Int) {
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = letterTypeface
            color = letterColor
            alpha = letterAlpha
            textSize = letterSizePx
            textAlign = Paint.Align.CENTER
        }
        val gap = letterSizePx * 0.18f
        val widths = letters.map { tp.measureText(it) }
        val total = widths.sum() + gap * (letters.size - 1).coerceAtLeast(0)
        var x = w / 2f - total / 2f + (if (rtlLetters) total else 0f)
        val y = h / 2f + letterSizePx * 0.35f + letterOffsetY
        val ordered = if (rtlLetters) letters else letters
        val seq = if (rtlLetters) ordered else ordered
        for (i in seq.indices) {
            val glyph = seq[i]
            val gw = widths[i]
            if (rtlLetters) x -= gw / 2f
            else x += gw / 2f
            canvas.drawText(glyph, x + letterOffsetX, y, tp)
            if (rtlLetters) x -= gw / 2f + gap
            else x += gw / 2f + gap
        }
    }

    private fun ensureCache(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        if (cache == null || cache!!.width != w || cache!!.height != h) {
            cache?.recycle()
            cache = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            cacheCanvas = Canvas(cache!!)
            cacheDirty = true
        }
        if (cacheDirty) {
            cacheCanvas!!.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            for (s in strokes) drawStroke(cacheCanvas!!, s, null)
            cacheDirty = false
        }
    }

    private fun drawStroke(canvas: Canvas, stroke: DesignStroke, cutoff: Long?) {
        val origin = strokes.firstOrNull()?.startTime ?: stroke.startTime
        val pts = if (cutoff == null) stroke.points
        else stroke.points.filter { it.t - origin <= cutoff }
        if (pts.isEmpty()) return
        val pen = FreeDesignPens.byId(stroke.penId)
        FreeDesignPens.draw(canvas, pts, pen, stroke.color, stroke.size, stroke.alpha, Random(stroke.seed))
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (playing) return true
        val x = event.x
        val y = event.y
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                if (tool == Tool.MOVE_LETTERS && scriptMode) {
                    draggingLetters = true
                    dragLastX = x
                    dragLastY = y
                } else {
                    val now = SystemClock.uptimeMillis()
                    live = DesignStroke(
                        points = mutableListOf(StrokePoint(x, y, now)),
                        penId = pen.id,
                        color = penColor,
                        size = penSize,
                        alpha = penAlpha,
                        seed = now.toInt(),
                        startTime = now
                    )
                    redo.clear()
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (draggingLetters) {
                    letterOffsetX += x - dragLastX
                    letterOffsetY += y - dragLastY
                    dragLastX = x
                    dragLastY = y
                    invalidate()
                } else {
                    live?.points?.add(StrokePoint(x, y, SystemClock.uptimeMillis()))
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                if (draggingLetters) {
                    draggingLetters = false
                } else {
                    live?.let { s ->
                        if (s.points.size == 1) {
                            s.points.add(StrokePoint(s.points[0].x + 0.4f, s.points[0].y, s.points[0].t + 16))
                        }
                        strokes.add(s)
                        cacheCanvas?.let { drawStroke(it, s, null) }
                        cacheDirty = false
                    }
                    live = null
                    onStrokesChanged?.invoke()
                }
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    fun relativeTime(stroke: DesignStroke, point: StrokePoint): Long {
        val origin = strokes.firstOrNull()?.startTime ?: stroke.startTime
        return point.t - origin
    }
}
