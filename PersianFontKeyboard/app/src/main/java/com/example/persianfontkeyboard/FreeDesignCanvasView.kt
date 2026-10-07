package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import java.util.IdentityHashMap
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * بوم طراحی آزاد: پس‌زمینه (رنگ یا عکس) + حروف دبیره + ضربه‌های قلم.
 *
 * نسبت به نسخهٔ قبل:
 *  - پاک‌کن واقعی (فقط روی لایهٔ نقاشی اثر می‌گذارد، نه پس‌زمینه و حروف)
 *  - حالت تقارن (افقی / عمودی / چهارگانه)؛ واگرد یک لمس را یکجا برمی‌دارد
 *  - فشرده‌سازی زمان‌های بیکاری در پخش و خروجی متحرک
 *  - جا شدن خودکار حروف در عرض بوم (دیگر از صفحه بیرون نمی‌زنند)
 *  - با چرخش یا تغییر اندازهٔ بوم، نقاشی در جای نسبی خودش می‌ماند
 *  - خروجی با پس‌زمینهٔ شفاف و کیفیت دلخواه
 */
class FreeDesignCanvasView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    enum class Tool { DRAW, MOVE_LETTERS }
    enum class Symmetry { OFF, HORIZONTAL, VERTICAL, QUAD }

    var tool: Tool = Tool.DRAW
    var scriptMode: Boolean = true
        set(value) { field = value; invalidate() }
    var rtlLetters: Boolean = true
        set(value) { field = value; invalidate() }
    var letters: List<String> = emptyList()
        set(value) { field = value; invalidate() }

    var letterTypeface: Typeface = Typeface.DEFAULT
    var letterColor: Int = Color.BLACK
    var letterSizePx: Float = 96f
        set(value) { field = value.coerceAtLeast(12f); invalidate() }
    var letterAlpha: Int = 255
        set(value) { field = value.coerceIn(0, 255); invalidate() }
    /** فاصلهٔ حروف نسبت به اندازهٔ حرف (۰ تا ۱٫۲). */
    var letterGap: Float = 0.18f
        set(value) { field = value.coerceIn(0f, 1.2f); invalidate() }
    var letterOffsetX = 0f
    var letterOffsetY = 0f

    /** پس‌زمینه: تک‌رنگ، رنگین‌کمان یا چندرنگی (گرادیان) — یا عکس اگر bgBitmap پر باشد. */
    var bgStyle: PenColorStyle = PenColorStyle.solid(Color.WHITE)
        set(value) { field = value; invalidate() }
    /** جهت گرادیان پس‌زمینه: ۰ عمودی، ۱ افقی، ۲ مورب. */
    var bgDir: Int = 0
        set(value) { field = value.coerceIn(0, 2); invalidate() }
    var bgColor: Int
        get() = bgStyle.color
        set(value) { bgStyle = PenColorStyle.solid(value) }
    var bgBitmap: Bitmap? = null
        set(value) {
            field = value
            invalidate()
        }
    var bgAlpha: Int = 255
        set(value) { field = value.coerceIn(0, 255); invalidate() }

    var pen: DesignPen = FreeDesignPens.default

    /**
     * سازگاری با کدهای قدیمی که رنگ قلم را به‌صورت یک Int می‌خواندند/می‌نوشتند.
     *
     * در سیستم جدید، رنگ واقعی داخل PenColorStyle نگه‌داری می‌شود.
     * با نوشتن در penColor، حالت «رنگ سفارشی» فعال می‌شود تا انتخاب کاربر
     * روی قلم انتخاب‌شده غلبه کند.
     */
    var penColor: Int
        get() = penStyle.color
        set(value) {
            useDefaultPenStyle = false
            penStyle = PenColorStyle.solid(value)
        }

    /** اگر true باشد هر قلم با رنگ‌بندی پیش‌فرض خودش (رنگی) می‌کشد. */
    var useDefaultPenStyle: Boolean = true
    var penStyle: PenColorStyle = PenColorStyle.solid(Color.RED)
    var penSize: Float = 18f
    var penAlpha: Int = 255
    var symmetry: Symmetry = Symmetry.OFF

    val strokes = ArrayList<DesignStroke>()
    private val redo = ArrayList<List<DesignStroke>>()
    private val live = ArrayList<DesignStroke>()
    private var cache: Bitmap? = null
    private var cacheCanvas: Canvas? = null
    private var cacheDirty = true

    var groupCounter = 0

    // خط زمانی فشرده (برای پخش و خروجی متحرک)
    private val norm = IdentityHashMap<DesignStroke, Long>()
    private var normTotal = 400L
    private var timelineDirty = true

    var playbackCutoff: Long? = null
    var playing: Boolean = false

    private var dragLastX = 0f
    private var dragLastY = 0f
    private var draggingLetters = false

    private var pendingWhenSized: (() -> Unit)? = null

    var onStrokesChanged: (() -> Unit)? = null
    /** وقتی حروف با کشیدن جابه‌جا شدند. */
    var onLettersMoved: (() -> Unit)? = null

    companion object {
        /** حداکثر مکثی که در پخش/خروجی نگه داشته می‌شود. */
        private const val IDLE_CAP_MS = 350L
    }

    /** انتخاب یک قلم با حفظ/اعمال رنگ پیش‌فرض آن. */
    fun selectPen(newPen: DesignPen, useDefaultStyle: Boolean = true) {
        pen = newPen
        useDefaultPenStyle = useDefaultStyle
        if (useDefaultStyle) {
            penStyle = FreeDesignColors.defaultFor(newPen)
        }
        invalidate()
    }

    fun canUndo(): Boolean = strokes.isNotEmpty()
    fun canRedo(): Boolean = redo.isNotEmpty()
    fun hasInk(): Boolean = strokes.isNotEmpty() || live.isNotEmpty()

    fun undo() {
        if (strokes.isEmpty()) return
        val removed = ArrayList<DesignStroke>()
        val g = strokes.last().group
        do {
            removed.add(0, strokes.removeAt(strokes.lastIndex))
        } while (g != 0 && strokes.isNotEmpty() && strokes.last().group == g)
        redo.add(removed)
        markInkChanged()
    }

    fun redo() {
        if (redo.isEmpty()) return
        strokes.addAll(redo.removeAt(redo.lastIndex))
        markInkChanged()
    }

    fun clearInk() {
        strokes.clear()
        redo.clear()
        live.clear()
        markInkChanged()
    }

    /** برای بازیابی پروژه: کل ضربه‌ها را یکجا جایگزین می‌کند. */
    fun replaceStrokes(list: List<DesignStroke>) {
        strokes.clear()
        redo.clear()
        live.clear()
        strokes.addAll(list)
        groupCounter = max(groupCounter, list.maxOfOrNull { it.group } ?: 0)
        markInkChanged()
    }

    /** تا وقتی بوم اندازه نگرفته صبر می‌کند، بعد بلوک را اجرا می‌کند. */
    fun runWhenSized(block: () -> Unit) {
        if (width > 0 && height > 0) block() else pendingWhenSized = block
    }

    private fun markInkChanged() {
        cacheDirty = true
        timelineDirty = true
        invalidate()
        onStrokesChanged?.invoke()
    }

    // ---------- خط زمانی فشرده ----------

    private fun ensureTimeline() {
        if (!timelineDirty) return
        norm.clear()
        var cursor = 0L
        var lastEnd = Long.MIN_VALUE
        var i = 0
        while (i < strokes.size) {
            val g = strokes[i].group
            var j = i
            var gStart = strokes[i].startTime
            var gEnd = strokes[i].endTime
            while (g != 0 && j + 1 < strokes.size && strokes[j + 1].group == g) {
                j++
                gStart = min(gStart, strokes[j].startTime)
                gEnd = max(gEnd, strokes[j].endTime)
            }
            val gap = if (lastEnd == Long.MIN_VALUE) 0L else (gStart - lastEnd).coerceIn(0L, IDLE_CAP_MS)
            val start = cursor + gap
            for (k in i..j) norm[strokes[k]] = start + (strokes[k].startTime - gStart)
            cursor = start + (gEnd - gStart)
            lastEnd = gEnd
            i = j + 1
        }
        normTotal = cursor
        timelineDirty = false
    }

    fun durationMs(): Long {
        if (strokes.isEmpty()) return 800L
        ensureTimeline()
        return normTotal.coerceAtLeast(400L)
    }

    /** لحظهٔ نسبی ۰ تا duration را روی بوم می‌کشد (برای پخش و فریم خروجی). */
    fun renderAt(timeMs: Long, dest: Bitmap, transparent: Boolean = false) {
        val c = Canvas(dest)
        val vw = width.coerceAtLeast(1).toFloat()
        val vh = height.coerceAtLeast(1).toFloat()
        c.scale(dest.width / vw, dest.height / vh)
        drawScene(c, width.coerceAtLeast(1), height.coerceAtLeast(1), timeMs, transparent)
    }

    /**
     * خروجی نهایی. scale=2 یعنی دو برابر وضوح بوم روی صفحه.
     * transparent=true یعنی بدون پس‌زمینه (فقط حروف و نقاشی).
     */
    fun renderFinal(scale: Float = 1f, transparent: Boolean = false): Bitmap {
        val w = (width.coerceAtLeast(1) * scale).toInt().coerceAtLeast(1)
        val h = (height.coerceAtLeast(1) * scale).toInt().coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        renderAt(Long.MAX_VALUE, bmp, transparent)
        return bmp
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (oldw > 0 && oldh > 0 && w > 0 && h > 0 && (w != oldw || h != oldh)) {
            rescaleContent(w / oldw.toFloat(), h / oldh.toFloat())
        }
        cache?.recycle()
        cache = null
        cacheCanvas = null
        cacheDirty = true
        if (w > 0 && h > 0) {
            pendingWhenSized?.let {
                pendingWhenSized = null
                it()
            }
        }
    }

    /** با چرخش صفحه، نقاشی و حروف در همان جای نسبی می‌مانند. */
    private fun rescaleContent(sx: Float, sy: Float) {
        fun scaleList(list: List<DesignStroke>) {
            for (s in list) {
                val moved = s.points.map { StrokePoint(it.x * sx, it.y * sy, it.t, it.pressure) }
                s.points.clear()
                s.points.addAll(moved)
            }
        }
        scaleList(strokes)
        for (group in redo) scaleList(group)
        scaleList(live)
        letterOffsetX *= sx
        letterOffsetY *= sy
        timelineDirty = true
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        // آزادکردن حافظهٔ بیت‌مپ کش وقتی صفحه بسته می‌شود
        cache?.recycle()
        cache = null
        cacheCanvas = null
        cacheDirty = true
    }

    override fun onDraw(canvas: Canvas) {
        drawScene(canvas, width, height, playbackCutoff, false)
    }

    private fun drawScene(canvas: Canvas, w: Int, h: Int, cutoff: Long?, transparent: Boolean) {
        if (!transparent) {
            canvas.drawColor(Color.WHITE)
            drawBackground(canvas, w, h)
        }
        if (scriptMode && letters.isNotEmpty()) drawLetters(canvas, w, h)

        // نقاشی در یک لایهٔ جدا کشیده می‌شود تا پاک‌کن فقط همین لایه را پاک کند.
        val layer = canvas.saveLayer(0f, 0f, w.toFloat(), h.toFloat(), null)
        if (cutoff == null) {
            ensureCache(w, h)
            cache?.let { canvas.drawBitmap(it, 0f, 0f, null) }
            for (s in live) drawStroke(canvas, s, null)
        } else {
            ensureTimeline()
            for (s in strokes) drawStroke(canvas, s, cutoff)
            for (s in live) drawStroke(canvas, s, cutoff)
        }
        canvas.restoreToCount(layer)
    }

    private fun drawBackground(canvas: Canvas, w: Int, h: Int) {
        val bmp = bgBitmap
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { alpha = bgAlpha }
        if (bmp != null && !bmp.isRecycled) {
            val scale = max(w / bmp.width.toFloat(), h / bmp.height.toFloat())
            val dw = bmp.width * scale
            val dh = bmp.height * scale
            val dx = (w - dw) / 2f
            val dy = (h - dh) / 2f
            canvas.drawBitmap(bmp, Rect(0, 0, bmp.width, bmp.height), RectF(dx, dy, dx + dw, dy + dh), paint)
            return
        }
        val bs = bgStyle
        val p = Paint().apply {
            style = Paint.Style.FILL
            alpha = bgAlpha
        }
        if (bs.isSolid()) {
            p.color = bs.color
            p.alpha = bgAlpha
        } else {
            val fw = w.toFloat()
            val fh = h.toFloat()
            p.shader = when (bgDir) {
                1 -> LinearGradient(0f, fh / 2f, fw, fh / 2f, bs.gradientColors(), null, Shader.TileMode.CLAMP)
                2 -> LinearGradient(0f, 0f, fw, fh, bs.gradientColors(), null, Shader.TileMode.CLAMP)
                else -> LinearGradient(fw / 2f, 0f, fw / 2f, fh, bs.gradientColors(), null, Shader.TileMode.CLAMP)
            }
            p.alpha = bgAlpha
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
    }

    private fun drawLetters(canvas: Canvas, w: Int, h: Int) {
        val list = letters
        if (list.isEmpty()) return
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = letterTypeface
            color = letterColor
            alpha = letterAlpha
            textSize = letterSizePx
            textAlign = Paint.Align.CENTER
        }
        var widths = FloatArray(list.size) { tp.measureText(list[it]) }
        var gap = letterSizePx * letterGap
        var total = widths.sum() + gap * (list.size - 1).coerceAtLeast(0)
        val maxW = w * 0.94f
        if (total > maxW && total > 0f) {
            // اگر حروف از عرض بوم بیشتر شدند، خودکار کوچک می‌شوند.
            val k = maxW / total
            tp.textSize = letterSizePx * k
            gap *= k
            widths = FloatArray(list.size) { tp.measureText(list[it]) }
            total = widths.sum() + gap * (list.size - 1).coerceAtLeast(0)
        }
        val y = h / 2f + tp.textSize * 0.35f + letterOffsetY
        var x = if (rtlLetters) w / 2f + total / 2f else w / 2f - total / 2f
        for (i in list.indices) {
            val gw = widths[i]
            val cx = if (rtlLetters) x - gw / 2f else x + gw / 2f
            canvas.drawText(list[i], cx + letterOffsetX, y, tp)
            x = if (rtlLetters) x - gw - gap else x + gw + gap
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
        val pts = if (cutoff == null) stroke.points
        else {
            val base = norm[stroke] ?: 0L
            stroke.points.filter { base + (it.t - stroke.startTime) <= cutoff }
        }
        if (pts.isEmpty()) return
        val strokePen = FreeDesignPens.byId(stroke.penId)
        FreeDesignPens.drawStyled(canvas, pts, strokePen, stroke.style, stroke.size, stroke.alpha, Random(stroke.seed))
    }

    // ---------- تقارن ----------

    private fun mirrorFactors(): List<Pair<Int, Int>> = when (symmetry) {
        Symmetry.OFF -> listOf(1 to 1)
        Symmetry.HORIZONTAL -> listOf(1 to 1, -1 to 1)
        Symmetry.VERTICAL -> listOf(1 to 1, 1 to -1)
        Symmetry.QUAD -> listOf(1 to 1, -1 to 1, 1 to -1, -1 to -1)
    }

    private fun mapX(x: Float, f: Int): Float = if (f < 0) width - x else x
    private fun mapY(y: Float, f: Int): Float = if (f < 0) height - y else y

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
                    val now = event.eventTime
                    val gid = ++groupCounter
                    live.clear()
                    val factors = mirrorFactors()
                    val style = if (useDefaultPenStyle) FreeDesignColors.defaultFor(pen) else penStyle
                    for ((i, f) in factors.withIndex()) {
                        live.add(
                            DesignStroke(
                                points = mutableListOf(StrokePoint(mapX(x, f.first), mapY(y, f.second), now, event.pressure)),
                                penId = pen.id,
                                color = style.firstColor(),
                                size = penSize,
                                alpha = penAlpha,
                                seed = now.toInt() + i * 7919,
                                startTime = now,
                                group = gid,
                                style = style
                            )
                        )
                    }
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
                } else if (live.isNotEmpty()) {
                    val factors = mirrorFactors()
                    // نقاط میانی که اندروید برای سرعت دسته‌بندی کرده، حفظ می‌شوند تا خط نرم‌تر شود.
                    for (h in 0 until event.historySize) {
                        val hx = event.getHistoricalX(h)
                        val hy = event.getHistoricalY(h)
                        val ht = event.getHistoricalEventTime(h)
                        for ((i, f) in factors.withIndex()) {
                            live[i].points.add(StrokePoint(mapX(hx, f.first), mapY(hy, f.second), ht, event.pressure))
                        }
                    }
                    for ((i, f) in factors.withIndex()) {
                        live[i].points.add(StrokePoint(mapX(x, f.first), mapY(y, f.second), event.eventTime, event.pressure))
                    }
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                if (draggingLetters) {
                    draggingLetters = false
                    onLettersMoved?.invoke()
                } else if (live.isNotEmpty()) {
                    for (s in live) {
                        if (s.points.size == 1) {
                            val p0 = s.points[0]
                            s.points.add(StrokePoint(p0.x + 0.4f, p0.y, p0.t + 16, p0.pressure))
                        }
                        strokes.add(s)
                        cacheCanvas?.let { drawStroke(it, s, null) }
                    }
                    live.clear()
                    timelineDirty = true
                    onStrokesChanged?.invoke()
                }
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
