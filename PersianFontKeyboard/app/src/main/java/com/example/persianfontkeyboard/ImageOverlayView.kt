package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.util.AttributeSet
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.PointerIcon
import android.view.ViewConfiguration
import android.os.Build
import android.view.View
import java.util.Random
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * بوم ویرایش عکس با چند لایه (متن و تصویر)، همراه با فیلتر رنگ، تنظیم رنگ و افکت‌های ویژه.
 *
 *  - هر لایه جدا انتخاب می‌شود: یک انگشت = جابه‌جایی؛ دو انگشت = بزرگ/کوچک‌کردن و چرخاندن.
 *  - همهٔ اندازه‌ها نسبت به پهنای عکس‌اند؛ پس خروجی نهایی دقیقاً همان چیزی است که در پیش‌نمایش دیده می‌شود.
 *  - Undo / Redo برای همهٔ تغییرات لایه‌ها.
 */
class ImageOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    abstract class Layer {
        /** مرکز لایه به‌صورت نسبت (۰ تا ۱) از پهنا و ارتفاع عکس */
        var x = 0.5f
        var y = 0.5f
        var rotation = 0f
        /** ۰ تا ۲۵۵ */
        var opacity = 255
        abstract fun copy(): Layer
        protected fun <T : Layer> fill(target: T): T {
            target.x = x; target.y = y; target.rotation = rotation; target.opacity = opacity
            return target
        }
    }

    class TextLayer(var text: String = "") : Layer() {
        var fontFile: String? = null
        var typeface: Typeface = Typeface.DEFAULT
        var sizeSp = 32f
        var color = Color.WHITE
        var bold = false
        var italic = false
        /** 0 وسط، 1 ابتدای خط (راست برای فارسی)، 2 انتهای خط */
        var align = 0
        var outlineWidth = 0
        var outlineColor = Color.BLACK
        var shadow = 4
        var boxEnabled = false
        var boxColor = Color.argb(170, 0, 0, 0)
        /** فاصلهٔ حروف به‌صورت صدم em (۰ تا ۳۰) */
        var letterSpacing = 0
        /** افکت انتخابی از فهرست مرکزی ([TextEffectCatalog]) */
        var fx: SubtitleEffect = SubtitleEffect.NONE

        override fun copy(): Layer {
            val t = TextLayer(text)
            fill(t)
            t.fontFile = fontFile; t.typeface = typeface; t.sizeSp = sizeSp; t.color = color
            t.bold = bold; t.italic = italic; t.align = align; t.outlineWidth = outlineWidth
            t.outlineColor = outlineColor; t.shadow = shadow; t.boxEnabled = boxEnabled
            t.boxColor = boxColor; t.letterSpacing = letterSpacing; t.fx = fx
            return t
        }
    }

    class ImageLayer(val bitmap: Bitmap) : Layer() {
        /** پهنای تصویر نسبت به پهنای عکس */
        var widthFrac = 0.3f
        override fun copy(): Layer {
            val i = ImageLayer(bitmap)
            fill(i)
            i.widthFrac = widthFrac
            return i
        }
    }

    // ---------------------------------------------------------------------------------
    // وضعیت
    // ---------------------------------------------------------------------------------

    private var source: Bitmap? = null
    private var processed: Bitmap? = null
    private var processedKey = ""
    private var glowBitmap: Bitmap? = null
    private var glowKey = -1

    val layers = ArrayList<Layer>()
    var selectedIndex = -1
        private set

    private var showChecker = false
    private var filterMatrix: ColorMatrix? = null
    private var adjustMatrix: ColorMatrix? = null
    private var blur = 0
    private var pixelate = 0
    private var glow = 0
    private var vignette = 0
    private var grain = 0

    var onSelectionChanged: (() -> Unit)? = null
    var onLayersChanged: (() -> Unit)? = null

    private val undoStack = ArrayList<List<Layer>>()
    private val redoStack = ArrayList<List<Layer>>()

    private val basePaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.rgb(0, 180, 255)
        strokeWidth = 3f
        pathEffect = DashPathEffect(floatArrayOf(14f, 10f), 0f)
    }
    private val checkerA = Paint().apply { color = Color.rgb(230, 230, 230) }
    private val checkerB = Paint().apply { color = Color.rgb(190, 190, 190) }
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.GRAY; textAlign = Paint.Align.CENTER }

    private val grainTile: Bitmap by lazy {
        val size = 128
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val px = IntArray(size * size)
        val r = Random(7)
        for (i in px.indices) {
            val v = r.nextInt(256)
            px[i] = Color.argb(255, v, v, v)
        }
        b.setPixels(px, 0, size, 0, 0, size, size)
        b
    }

    // نگاشت بین مختصات نما و مختصات عکس
    private var fitScale = 1f
    private var offX = 0f
    private var offY = 0f

    // ---------------------------------------------------------------------------------
    // API عمومی: عکس و افکت
    // ---------------------------------------------------------------------------------

    fun hasImage(): Boolean = source != null

    fun imageSize(): Pair<Int, Int>? = source?.let { Pair(it.width, it.height) }

    /** عکس پایه را عوض می‌کند. لایه‌ها (متن و تصاویر) و موقعیتشان حفظ می‌شود. */
    fun setImage(bitmap: Bitmap) {
        val old = source
        // نسخهٔ پردازش‌شده (مثلاً محو) فقط وقتی آزاد می‌شود که خودِ عکس پایه نباشد؛ عکس پایه مالکش صفحه است.
        val p = processed
        if (p != null && p !== old && p !== bitmap && !p.isRecycled) p.recycle()
        processed = null
        processedKey = ""
        glowBitmap?.let { if (it !== old && it !== bitmap && !it.isRecycled) it.recycle() }
        glowBitmap = null
        glowKey = -1
        source = bitmap
        requestLayout()
        invalidate()
    }

    fun setShowChecker(show: Boolean) { showChecker = show; invalidate() }

    fun setFilter(m: ColorMatrix?) { filterMatrix = m; invalidate() }

    fun setAdjustments(m: ColorMatrix?) { adjustMatrix = m; invalidate() }

    fun setEffects(blur: Int, pixelate: Int, glow: Int, vignette: Int, grain: Int) {
        this.blur = blur.coerceIn(0, 100)
        this.pixelate = pixelate.coerceIn(0, 100)
        this.glow = glow.coerceIn(0, 100)
        this.vignette = vignette.coerceIn(0, 100)
        this.grain = grain.coerceIn(0, 100)
        invalidate()
    }

    // ---------------------------------------------------------------------------------
    // لایه‌ها
    // ---------------------------------------------------------------------------------

    fun selectedLayer(): Layer? = layers.getOrNull(selectedIndex)
    fun selectedText(): TextLayer? = selectedLayer() as? TextLayer

    fun select(index: Int) {
        selectedIndex = if (index in layers.indices) index else -1
        invalidate()
        onSelectionChanged?.invoke()
    }

    private fun snapshot(): List<Layer> = layers.map { it.copy() }

    /** قبل از هر تغییر لایه‌ها صدا زده می‌شود تا بتوان آن را برگرداند. */
    fun pushUndo() {
        undoStack.add(snapshot())
        changeCount++
        groupKey = ""
        if (undoStack.size > 40) undoStack.removeAt(0)
        redoStack.clear()
    }

    /** چرخ ماوس و جهت‌ها پیاپی می‌آیند؛ تغییرهای پشت‌سرهم یک قدم «واگرد» می‌شوند. */
    private var groupKey = ""
    private var groupAt = 0L

    fun pushUndoGrouped(key: String) {
        val now = SystemClock.uptimeMillis()
        val k = "$key:$selectedIndex"
        if (k != groupKey || now - groupAt > 700L) pushUndo()
        groupKey = k
        groupAt = now
    }

    /** شمارندهٔ تغییرها؛ صفحه با آن می‌فهمد کار ذخیره‌نشده هست یا نه. */
    var changeCount = 0
        private set

    fun canUndo() = undoStack.isNotEmpty()
    fun canRedo() = redoStack.isNotEmpty()

    fun undo() {
        if (undoStack.isEmpty()) return
        changeCount++
        groupKey = ""
        redoStack.add(snapshot())
        val prev = undoStack.removeAt(undoStack.size - 1)
        layers.clear(); layers.addAll(prev)
        if (selectedIndex >= layers.size) selectedIndex = layers.size - 1
        invalidate(); onSelectionChanged?.invoke(); onLayersChanged?.invoke()
    }

    fun redo() {
        if (redoStack.isEmpty()) return
        changeCount++
        groupKey = ""
        undoStack.add(snapshot())
        val next = redoStack.removeAt(redoStack.size - 1)
        layers.clear(); layers.addAll(next)
        if (selectedIndex >= layers.size) selectedIndex = layers.size - 1
        invalidate(); onSelectionChanged?.invoke(); onLayersChanged?.invoke()
    }

    /** لایه‌های یک پروژهٔ بازشده؛ تاریخچهٔ «واگرد» از نو شروع می‌شود. */
    fun replaceLayers(list: List<Layer>) {
        layers.clear(); layers.addAll(list)
        undoStack.clear(); redoStack.clear()
        selectedIndex = -1
        changeCount++
        invalidate(); onSelectionChanged?.invoke(); onLayersChanged?.invoke()
    }

    fun addLayer(layer: Layer) {
        pushUndo()
        layers.add(layer)
        selectedIndex = layers.size - 1
        invalidate(); onSelectionChanged?.invoke(); onLayersChanged?.invoke()
    }

    fun removeSelected() {
        if (selectedIndex !in layers.indices) return
        pushUndo()
        layers.removeAt(selectedIndex)
        selectedIndex = layers.size - 1
        invalidate(); onSelectionChanged?.invoke(); onLayersChanged?.invoke()
    }

    fun duplicateSelected() {
        val l = selectedLayer() ?: return
        pushUndo()
        val c = l.copy()
        c.x = (c.x + 0.05f).coerceAtMost(0.95f)
        c.y = (c.y + 0.05f).coerceAtMost(0.95f)
        layers.add(c)
        selectedIndex = layers.size - 1
        invalidate(); onSelectionChanged?.invoke(); onLayersChanged?.invoke()
    }

    /** delta = +1 یعنی یک لایه به رو، -1 یک لایه به پایین */
    fun moveSelected(delta: Int) {
        val i = selectedIndex
        val j = i + delta
        if (i !in layers.indices || j !in layers.indices) return
        pushUndo()
        val l = layers.removeAt(i)
        layers.add(j, l)
        selectedIndex = j
        invalidate(); onLayersChanged?.invoke()
    }

    fun clearLayers() {
        if (layers.isEmpty()) return
        pushUndo()
        layers.clear()
        selectedIndex = -1
        invalidate(); onSelectionChanged?.invoke(); onLayersChanged?.invoke()
    }

    /** تغییرات پارامتری لایه (مثل رنگ یا اندازه) را بدون undo جداگانهٔ هر حرکت نوار اعمال می‌کند. */
    fun touch() { invalidate() }

    // ---------------------------------------------------------------------------------
    // رسم
    // ---------------------------------------------------------------------------------

    private fun processedBase(src: Bitmap): Bitmap {
        val key = "$blur|$pixelate"
        val cur = processed
        if (cur != null && processedKey == key && !cur.isRecycled) return cur
        if (cur != null && cur !== source && !cur.isRecycled) cur.recycle()
        var result: Bitmap = src
        try {
            if (blur > 0) result = softBlur(result, blur)
            if (pixelate > 0) {
                val cells = (src.width / (2f + pixelate * src.width / 1000f)).toInt().coerceAtLeast(6)
                val ch = (cells.toFloat() * src.height / src.width).toInt().coerceAtLeast(4)
                val small = Bitmap.createScaledBitmap(result, cells, ch, true)
                val up = Bitmap.createScaledBitmap(small, src.width, src.height, false)
                if (small !== result) small.recycle()
                if (result !== src) result.recycle()
                result = up
            }
        } catch (_: OutOfMemoryError) {
            result = src
        }
        processed = result
        processedKey = key
        return result
    }

    /** محوکردن سریع و پایدار: کوچک‌کردن چندمرحله‌ای و بزرگ‌کردن نرم (بدون RenderScript). */
    private fun softBlur(src: Bitmap, strength: Int): Bitmap {
        val f = 1f + strength * 0.35f
        val w1 = (src.width / f).toInt().coerceAtLeast(2)
        val h1 = (src.height / f).toInt().coerceAtLeast(2)
        val small = Bitmap.createScaledBitmap(src, w1, h1, true)
        val mid = Bitmap.createScaledBitmap(small, (w1 * 2.2f).toInt().coerceAtLeast(3), (h1 * 2.2f).toInt().coerceAtLeast(3), true)
        val up = Bitmap.createScaledBitmap(mid, src.width, src.height, true)
        if (small !== up) small.recycle()
        if (mid !== up) mid.recycle()
        return up
    }

    private fun glowBase(src: Bitmap): Bitmap {
        val gb = glowBitmap
        if (gb != null && glowKey == 1 && !gb.isRecycled) return gb
        glowBitmap?.let { if (!it.isRecycled) it.recycle() }
        val b = try { softBlur(src, 45) } catch (_: OutOfMemoryError) { src }
        glowBitmap = b
        glowKey = 1
        return b
    }

    private fun textLayout(t: TextLayer, w: Int): StaticLayout {
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG)
        tp.textSize = t.sizeSp * w / 360f
        val style = when {
            t.bold && t.italic -> Typeface.BOLD_ITALIC
            t.bold -> Typeface.BOLD
            t.italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        tp.typeface = Typeface.create(t.typeface, style)
        tp.letterSpacing = t.letterSpacing / 100f + TextFxStatic.extraLetterSpacing(t.fx)
        val text = if (t.text.isEmpty()) " " else t.text
        val maxW = max(40, (w * 0.9f).toInt())
        val desired = Layout.getDesiredWidth(text, tp)
        val width = min(maxW, Math.ceil(desired.toDouble()).toInt().coerceAtLeast(10))
        val align = when (t.align) {
            1 -> Layout.Alignment.ALIGN_NORMAL
            2 -> Layout.Alignment.ALIGN_OPPOSITE
            else -> Layout.Alignment.ALIGN_CENTER
        }
        return StaticLayout.Builder.obtain(text, 0, text.length, tp, width)
            .setAlignment(align)
            .setLineSpacing(0f, 1.12f)
            .setIncludePad(false)
            .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_RTL)
            .build()
    }

    private fun boxPad(t: TextLayer, w: Int): Float = if (t.boxEnabled) t.sizeSp * w / 360f * 0.35f else 0f

    /** اندازهٔ مستطیل لایه (قبل از چرخش) به پیکسل عکس */
    private fun layerSize(l: Layer, w: Int, h: Int): Pair<Float, Float> = when (l) {
        is TextLayer -> {
            val sl = textLayout(l, w)
            val pad = boxPad(l, w)
            Pair(sl.width + pad * 2, sl.height + pad * 2)
        }
        is ImageLayer -> {
            val lw = l.widthFrac * w
            Pair(lw, lw * l.bitmap.height / max(1, l.bitmap.width))
        }
        else -> Pair(0f, 0f)
    }

    /** اگر false باشد افکت‌های متن در ویرایشگر ثابت نمایش داده می‌شوند. */
    var liveTextFx: Boolean = true
    private val fxStartMs = SystemClock.uptimeMillis()

    /** آیا حداقل یک متن افکت متحرک دارد؟ */
    fun hasMotionText(): Boolean = layers.any { it is TextLayer && TextFxStatic.isAnimated(it.fx) }

    /** طول مناسب خروجی متحرک (میلی‌ثانیه)؛ ۰ یعنی متن متحرکی نیست. */
    fun motionDurationMs(): Long =
        layers.filterIsInstance<TextLayer>().filter { TextFxStatic.isAnimated(it.fx) }
            .maxOfOrNull { TextFxMotion.exportDurationMs(it.fx) } ?: 0L

    /** یک فریم از انیمیشن در لحظهٔ [timeMs]، کوچک‌شده تا ضلع بلندش از [maxSide] بیشتر نشود (اندازه‌ها زوج). */
    fun renderFrame(timeMs: Long, maxSide: Int): Bitmap? {
        val src = source ?: return null
        val sc = min(1f, maxSide / max(src.width, src.height).toFloat())
        val bw = max(2, (src.width * sc).toInt() and 1.inv())
        val bh = max(2, (src.height * sc).toInt() and 1.inv())
        val out = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.scale(bw / src.width.toFloat(), bh / src.height.toFloat())
        drawScene(c, src.width, src.height, false, timeMs, false)
        return out
    }

    private fun drawScene(
        canvas: Canvas, w: Int, h: Int, forView: Boolean,
        fxTime: Long = TextFxStatic.REST, fxLoop: Boolean = true
    ) {
        val src = source ?: return
        if (forView && showChecker) {
            val tile = max(8f, w / 24f)
            var row = 0
            var yy = 0f
            while (yy < h) {
                var col = 0
                var xx = 0f
                while (xx < w) {
                    canvas.drawRect(xx, yy, min(w.toFloat(), xx + tile), min(h.toFloat(), yy + tile), if ((row + col) % 2 == 0) checkerA else checkerB)
                    xx += tile; col++
                }
                yy += tile; row++
            }
        }
        val fm = ColorMatrix()
        filterMatrix?.let { fm.postConcat(it) }
        adjustMatrix?.let { fm.postConcat(it) }
        basePaint.colorFilter = ColorMatrixColorFilter(fm)
        canvas.drawBitmap(processedBase(src), 0f, 0f, basePaint)
        basePaint.colorFilter = null

        if (glow > 0) {
            val p = Paint(Paint.FILTER_BITMAP_FLAG)
            p.xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
            p.alpha = (glow * 2.2f).toInt().coerceIn(0, 255)
            canvas.drawBitmap(glowBase(src), 0f, 0f, p)
        }
        if (vignette > 0) {
            val cx = w / 2f
            val cy = h / 2f
            val radius = hypot(cx, cy)
            val a = (vignette * 2.4f).toInt().coerceIn(0, 255)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.shader = RadialGradient(cx, cy, radius, intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(a, 0, 0, 0)), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        }
        if (grain > 0) {
            val p = Paint()
            p.shader = BitmapShader(grainTile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            p.xfermode = PorterDuffXfermode(PorterDuff.Mode.OVERLAY)
            p.alpha = (grain * 2.0f).toInt().coerceIn(0, 255)
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        }

        for (layer in layers) drawLayer(canvas, layer, w, h, fxTime, fxLoop)
    }

    private fun drawLayer(canvas: Canvas, layer: Layer, w: Int, h: Int, fxTime: Long, fxLoop: Boolean) {
        val (lw, lh) = layerSize(layer, w, h)
        val cx = layer.x * w
        val cy = layer.y * h
        val extra = if (layer is TextLayer && layer.fx != SubtitleEffect.NONE)
            layer.sizeSp * w / 360f * TextFxStatic.overflow(layer.fx) + 8f else 0f
        val bounds = RectF(cx - lw - extra, cy - lh - extra, cx + lw + extra, cy + lh + extra)
        val saveCount = if (layer.opacity < 255) canvas.saveLayerAlpha(bounds, layer.opacity) else canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(layer.rotation)
        when (layer) {
            is TextLayer -> drawText(canvas, layer, w, lw, lh, fxTime, fxLoop)
            is ImageLayer -> {
                val dst = RectF(-lw / 2f, -lh / 2f, lw / 2f, lh / 2f)
                canvas.drawBitmap(layer.bitmap, null, dst, basePaint)
            }
        }
        canvas.restoreToCount(saveCount)
    }

    private fun drawText(canvas: Canvas, t: TextLayer, w: Int, lw: Float, lh: Float, fxTime: Long, fxLoop: Boolean) {
        val sl = textLayout(t, w)
        val pad = boxPad(t, w)
        if (t.boxEnabled) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.color = t.boxColor
            canvas.drawRoundRect(RectF(-lw / 2f, -lh / 2f, lw / 2f, lh / 2f), pad, pad, p)
        }
        canvas.save()
        canvas.translate(-sl.width / 2f, -sl.height / 2f)
        val paint = sl.paint
        val unit = t.sizeSp * w / 360f
        if (t.outlineWidth > 0) {
            paint.style = Paint.Style.STROKE
            paint.strokeJoin = Paint.Join.ROUND
            paint.strokeWidth = t.outlineWidth * unit / 14f
            paint.color = t.outlineColor
            paint.clearShadowLayer()
            sl.draw(canvas)
        }
        paint.style = Paint.Style.FILL
        paint.color = t.color
        if (t.shadow > 0) paint.setShadowLayer(t.shadow * unit / 18f, unit / 22f, unit / 22f, Color.argb(190, 0, 0, 0))
        else paint.clearShadowLayer()
        TextFxStatic.draw(canvas, sl, t.fx, t.color, unit, System.identityHashCode(t) and 0xFFFF, fxTime, fxLoop)
        paint.clearShadowLayer()
        canvas.restore()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val src = source
        if (src == null) {
            hintPaint.textSize = 16f * resources.displayMetrics.density
            canvas.drawText("عکسی انتخاب نشده است", width / 2f, height / 2f, hintPaint)
            return
        }
        val w = src.width
        val h = src.height
        fitScale = min(width / w.toFloat(), height / h.toFloat())
        offX = (width - w * fitScale) / 2f
        offY = (height - h * fitScale) / 2f
        canvas.save()
        canvas.translate(offX, offY)
        canvas.scale(fitScale, fitScale)
        canvas.clipRect(0f, 0f, w.toFloat(), h.toFloat())
        val animate = liveTextFx && hasMotionText()
        val clock = if (animate) SystemClock.uptimeMillis() - fxStartMs else TextFxStatic.REST
        drawScene(canvas, w, h, true, clock, true)
        // قاب انتخاب
        val sel = selectedLayer()
        if (sel != null) {
            val (lw, lh) = layerSize(sel, w, h)
            canvas.save()
            canvas.translate(sel.x * w, sel.y * h)
            canvas.rotate(sel.rotation)
            framePaint.strokeWidth = 3f / fitScale
            framePaint.pathEffect = DashPathEffect(floatArrayOf(14f / fitScale, 10f / fitScale), 0f)
            canvas.drawRect(-lw / 2f - 6f / fitScale, -lh / 2f - 6f / fitScale, lw / 2f + 6f / fitScale, lh / 2f + 6f / fitScale, framePaint)
            canvas.restore()
        }
        if (guideX || guideY) {
            val gp = Paint().apply { color = Color.rgb(255, 64, 129); strokeWidth = 2f / fitScale }
            if (guideX) canvas.drawLine(w / 2f, 0f, w / 2f, h.toFloat(), gp)
            if (guideY) canvas.drawLine(0f, h / 2f, w.toFloat(), h / 2f, gp)
        }
        canvas.restore()
        // افکت متحرک: بازکشیِ پیاپی (حدود ۳۰ فریم بر ثانیه)
        if (animate) postInvalidateDelayed(33L)
    }

    /** خروجی نهایی با همان ابعاد عکس پایه. */
    fun renderFinalBitmap(): Bitmap? {
        val src = source ?: return null
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        drawScene(Canvas(out), src.width, src.height, false)
        return out
    }

    // ---------------------------------------------------------------------------------
    // لمس
    // ---------------------------------------------------------------------------------

    private var dragIndex = -1
    private var lastX = 0f
    private var lastY = 0f
    private var gestureStarted = false
    private var rawX = 0.5f
    private var rawY = 0.5f
    private var pinchStartDist = 0f
    private var pinchStartAngle = 0f
    private var pinchStartSize = 0f
    private var pinchStartRotation = 0f

    private fun toImageX(vx: Float) = (vx - offX) / fitScale
    private fun toImageY(vy: Float) = (vy - offY) / fitScale

    private fun hit(ix: Float, iy: Float): Int {
        val src = source ?: return -1
        for (i in layers.indices.reversed()) {
            val l = layers[i]
            val (lw, lh) = layerSize(l, src.width, src.height)
            val dx = ix - l.x * src.width
            val dy = iy - l.y * src.height
            val a = Math.toRadians(-l.rotation.toDouble())
            val rx = (dx * cos(a) - dy * sin(a)).toFloat()
            val ry = (dx * sin(a) + dy * cos(a)).toFloat()
            val slop = 18f / fitScale
            if (kotlin.math.abs(rx) <= lw / 2f + slop && kotlin.math.abs(ry) <= lh / 2f + slop) return i
        }
        return -1
    }

    private fun pinchSize(l: Layer): Float = when (l) {
        is TextLayer -> l.sizeSp
        is ImageLayer -> l.widthFrac
        else -> 1f
    }

    private fun applyPinchSize(l: Layer, value: Float) {
        when (l) {
            is TextLayer -> l.sizeSp = value.coerceIn(8f, 200f)
            is ImageLayer -> l.widthFrac = value.coerceIn(0.03f, 1.5f)
        }
    }

    // ---------------------------------------------------------------------------------
    // ماوس و کیبورد
    // ---------------------------------------------------------------------------------

    /** کلیک راست روی لایه (انتخاب‌شده) یا جای خالی. */
    var onContextRequest: (() -> Unit)? = null
    /** دوبار زدن روی متن. */
    var onTextDoubleTap: (() -> Unit)? = null

    private var pointerX = -1f
    private var pointerY = -1f
    private var lastContextAt = 0L
    private var lastTapAt = 0L
    private var lastTapIndex = -1
    private var downX = 0f
    private var downY = 0f
    private var secondaryGesture = false
    private var guideX = false
    private var guideY = false

    /** لایهٔ زیر آخرین جای نشانگر را انتخاب و منو را باز می‌کند (کلیک راست؛ دو بار پشت هم اجرا نمی‌شود). */
    fun requestContextAtPointer() {
        val now = SystemClock.uptimeMillis()
        if (source == null || now - lastContextAt < 400L) return
        lastContextAt = now
        if (pointerX >= 0f) select(hit(toImageX(pointerX), toImageY(pointerY)))
        onContextRequest?.invoke()
    }

    fun nudgeSelected(dx: Float, dy: Float) {
        val l = selectedLayer() ?: return
        pushUndoGrouped("move")
        l.x = (l.x + dx).coerceIn(0f, 1f)
        l.y = (l.y + dy).coerceIn(0f, 1f)
        invalidate()
    }

    fun resizeSelected(factor: Float) {
        val l = selectedLayer() ?: return
        pushUndoGrouped("size")
        applyPinchSize(l, pinchSize(l) * factor)
        invalidate(); onSelectionChanged?.invoke()
    }

    fun rotateSelected(deg: Float) {
        val l = selectedLayer() ?: return
        pushUndoGrouped("rotate")
        l.rotation = normalizeAngle(l.rotation + deg)
        invalidate()
    }

    fun fadeSelected(delta: Int) {
        val l = selectedLayer() ?: return
        pushUndoGrouped("opacity")
        l.opacity = (l.opacity + delta).coerceIn(25, 255)
        invalidate()
    }

    fun centerSelected(horizontal: Boolean, vertical: Boolean) {
        val l = selectedLayer() ?: return
        pushUndo()
        if (horizontal) l.x = 0.5f
        if (vertical) l.y = 0.5f
        invalidate(); onLayersChanged?.invoke()
    }

    private fun normalizeAngle(a: Float): Float {
        var r = a % 360f
        if (r > 180f) r -= 360f
        if (r < -180f) r += 360f
        return r
    }

    override fun onHoverEvent(e: MotionEvent): Boolean {
        pointerX = e.x; pointerY = e.y
        return super.onHoverEvent(e)
    }

    override fun onGenericMotionEvent(e: MotionEvent): Boolean {
        if (source != null && e.isFromSource(InputDevice.SOURCE_MOUSE)) {
            pointerX = e.x; pointerY = e.y
            when (e.actionMasked) {
                MotionEvent.ACTION_SCROLL -> {
                    val v = e.getAxisValue(MotionEvent.AXIS_VSCROLL)
                    if (v == 0f) return false
                    val under = hit(toImageX(e.x), toImageY(e.y))
                    if (under >= 0 && under != selectedIndex) select(under)
                    if (selectedLayer() == null) return false
                    val dir = if (v > 0f) 1 else -1
                    when {
                        e.metaState and KeyEvent.META_CTRL_ON != 0 -> fadeSelected(dir * 15)
                        e.metaState and KeyEvent.META_SHIFT_ON != 0 -> rotateSelected(dir * 5f)
                        else -> resizeSelected(if (dir > 0) 1.08f else 1f / 1.08f)
                    }
                    return true
                }
                // مصرف دکمهٔ راست تا اندروید آن را به «بازگشت» تبدیل نکند
                MotionEvent.ACTION_BUTTON_PRESS, MotionEvent.ACTION_BUTTON_RELEASE ->
                    if (e.actionButton == MotionEvent.BUTTON_SECONDARY) return true
            }
        }
        return super.onGenericMotionEvent(e)
    }

    override fun onResolvePointerIcon(event: MotionEvent, pointerIndex: Int): PointerIcon? {
        if (Build.VERSION.SDK_INT >= 24 && source != null &&
            hit(toImageX(event.getX(pointerIndex)), toImageY(event.getY(pointerIndex))) >= 0
        ) return PointerIcon.getSystemIcon(context, PointerIcon.TYPE_HAND)
        return if (Build.VERSION.SDK_INT >= 24) super.onResolvePointerIcon(event, pointerIndex) else null
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val src = source ?: return false
        pointerX = e.x; pointerY = e.y
        if (e.actionMasked == MotionEvent.ACTION_DOWN) {
            secondaryGesture = e.buttonState and MotionEvent.BUTTON_SECONDARY != 0
            if (secondaryGesture) { requestContextAtPointer(); return true }
        } else if (secondaryGesture) {
            return true
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val idx = hit(toImageX(e.x), toImageY(e.y))
                select(idx)
                dragIndex = idx
                lastX = e.x; lastY = e.y
                downX = e.x; downY = e.y
                gestureStarted = false
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                val l = selectedLayer() ?: return true
                if (e.pointerCount >= 2) {
                    if (!gestureStarted) { pushUndo(); gestureStarted = true }
                    val dx = e.getX(1) - e.getX(0)
                    val dy = e.getY(1) - e.getY(0)
                    pinchStartDist = hypot(dx, dy).coerceAtLeast(1f)
                    pinchStartAngle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
                    pinchStartSize = pinchSize(l)
                    pinchStartRotation = l.rotation
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val l = selectedLayer() ?: return true
                if (e.pointerCount >= 2) {
                    val dx = e.getX(1) - e.getX(0)
                    val dy = e.getY(1) - e.getY(0)
                    val dist = hypot(dx, dy).coerceAtLeast(1f)
                    val ang = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
                    applyPinchSize(l, pinchStartSize * dist / pinchStartDist)
                    l.rotation = normalizeAngle(pinchStartRotation + (ang - pinchStartAngle))
                    invalidate()
                    onLayersChanged?.invoke()
                } else if (dragIndex == layers.indexOf(l)) {
                    val mdx = (e.x - lastX) / fitScale
                    val mdy = (e.y - lastY) / fitScale
                    // آستانهٔ استاندارد، تا لرزش انگشت هنگام «زدن» لایه را جابه‌جا نکند
                    val slop = ViewConfiguration.get(context).scaledTouchSlop / 2f
                    if (!gestureStarted && (kotlin.math.abs(e.x - lastX) > slop || kotlin.math.abs(e.y - lastY) > slop)) {
                        pushUndo(); gestureStarted = true
                        rawX = l.x; rawY = l.y
                    }
                    if (gestureStarted) {
                        // مختصات خام نگه داشته می‌شود تا لایه از خط وسط «رها» شود
                        rawX = (rawX + mdx / src.width).coerceIn(0f, 1f)
                        rawY = (rawY + mdy / src.height).coerceIn(0f, 1f)
                        val snap = 8f * resources.displayMetrics.density / fitScale
                        guideX = kotlin.math.abs(rawX - 0.5f) * src.width < snap
                        guideY = kotlin.math.abs(rawY - 0.5f) * src.height < snap
                        l.x = if (guideX) 0.5f else rawX
                        l.y = if (guideY) 0.5f else rawY
                        lastX = e.x; lastY = e.y
                        invalidate()
                    }
                }
                return true
            }
            MotionEvent.ACTION_POINTER_UP -> {
                // انگشت باقی‌مانده به‌عنوان نقطهٔ جدید حرکت ثبت می‌شود تا لایه نپرد
                val remaining = if (e.actionIndex == 0) 1 else 0
                if (remaining < e.pointerCount) { lastX = e.getX(remaining); lastY = e.getY(remaining) }
                selectedLayer()?.let { rawX = it.x; rawY = it.y }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                val tapped = e.actionMasked == MotionEvent.ACTION_UP && !gestureStarted &&
                    kotlin.math.hypot(e.x - downX, e.y - downY) < ViewConfiguration.get(context).scaledTouchSlop
                if (tapped && dragIndex >= 0 && selectedText() != null) {
                    val now = e.eventTime
                    if (dragIndex == lastTapIndex && now - lastTapAt < ViewConfiguration.getDoubleTapTimeout()) {
                        lastTapAt = 0L
                        post { onTextDoubleTap?.invoke() }
                    } else {
                        lastTapAt = now; lastTapIndex = dragIndex
                    }
                }
                dragIndex = -1
                guideX = false; guideY = false
                invalidate()
                if (gestureStarted) onLayersChanged?.invoke()
                gestureStarted = false
                return true
            }
        }
        return super.onTouchEvent(e)
    }
}
