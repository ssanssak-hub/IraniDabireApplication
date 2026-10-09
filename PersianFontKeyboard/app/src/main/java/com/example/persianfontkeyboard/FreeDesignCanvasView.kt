package com.example.persianfontkeyboard

import android.content.Context
import android.os.SystemClock
import android.graphics.Bitmap
import android.graphics.PointF
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.cos
import kotlin.math.sin
import android.view.View
import java.util.IdentityHashMap
import kotlin.math.max
import kotlin.math.min
import kotlin.math.abs
import kotlin.random.Random

/**
 * بوم طراحی آزاد: پس‌زمینه (رنگ یا عکس) + حروف دبیره + ضربه‌های قلم.
 *
 * ویژگی‌ها:
 *  - پاک‌کن واقعی، حالت تقارن، جا شدن خودکار حروف در عرض بوم
 *  - با چرخش یا تغییر اندازهٔ بوم، نقاشی در جای نسبی خودش می‌ماند
 *  - خروجی با پس‌زمینهٔ شفاف و کیفیت دلخواه
 *  - تنظیمات قلم متحرک کش می‌شود (بدون I/O در حلقهٔ رسم)
 *  - بذر قلم‌های متحرک هر فریم تازه می‌شود؛ پس ذرات/جرقه/شعله زنده‌اند
 *  - ضربان نور فقط برای قلم‌های ذاتاً پالسی (آتش، نئون، کهکشان، ...) اعمال می‌شود
 */
class FreeDesignCanvasView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    enum class Tool { DRAW, MOVE_LETTERS, SELECT_TEXT, LINE, RECTANGLE, OVAL, ARROW, EYEDROPPER, FILL }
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
    var letterGap: Float = 0f
        set(value) { field = value.coerceIn(0f, 1.2f); invalidate() }

    var textSettings: TextSettings = TextSettings()
        set(value) { field = value; synchronized(letterLock) { letterCacheKey = null; letterCacheLines = emptyList() }; invalidate() }

    var letterOffsetX = 0f
    var letterOffsetY = 0f

    var bgStyle: PenColorStyle = PenColorStyle.solid(Color.WHITE)
        set(value) { field = value; invalidate() }
    var bgDir: Int = 0
        set(value) { field = value.coerceIn(0, 2); invalidate() }
    var bgColor: Int
        get() = bgStyle.color
        set(value) { bgStyle = PenColorStyle.solid(value) }
    var bgPresetId: String? = null
        set(value) { field = value; invalidate() }
    var bgBitmap: Bitmap? = null
        set(value) { field = value; invalidate() }
    var bgAlpha: Int = 255
    var fillBitmap: Bitmap? = null
        set(value) { field = value; invalidate() }

    var pen: DesignPen = FreeDesignPens.default

    var penColor: Int
        get() = penStyle.color
        set(value) {
            useDefaultPenStyle = false
            penStyle = PenColorStyle.solid(value)
        }

    var useDefaultPenStyle: Boolean = true
    var penStyle: PenColorStyle = PenColorStyle.solid(Color.RED)
    var penSize: Float = 18f
    var penAlpha: Int = 255
    var symmetry: Symmetry = Symmetry.OFF

    val layers = ArrayList<FreeDesignLayer>().apply {
        add(FreeDesignLayer(0, "نقاشی"))
        add(FreeDesignLayer(1, "متن"))
    }
    var activeLayerId: Int = 0
    var showGrid: Boolean = false
    var showGuides: Boolean = true
    var snapToGrid: Boolean = true
    var gridSizePx: Float = 32f
    val guides = FreeDesignGuide(x = null, y = null)
    val textObjects = ArrayList<FreeDesignTextObject>()
    val shapes = ArrayList<FreeDesignShape>()
    private var objectCounter = 1L
    private var shapeStartX = 0f
    private var shapeStartY = 0f
    private var selectedTextId: Long? = null
    private var gestureInitialDistance = 0f
    private var gestureInitialAngle = 0f
    private var gestureInitialScale = 1f
    private var gestureInitialRotation = 0f
    private var gestureInitialX = 0f
    private var gestureInitialY = 0f
    private var gestureInitialCenter = PointF()
    private var lastGestureCenter = PointF()

    val strokes = ArrayList<DesignStroke>()
    private val redo = ArrayList<List<DesignStroke>>()
    private val live = ArrayList<DesignStroke>()

    private data class ObjectSnapshot(
        val texts: List<FreeDesignTextObject>,
        val shapes: List<FreeDesignShape>,
        val letterOx: Float,
        val letterOy: Float
    )
    private val objectUndo = ArrayList<ObjectSnapshot>()
    private val objectRedo = ArrayList<ObjectSnapshot>()
    private val maxObjectHistory = 40

    fun pushObjectHistory() {
        val snap = ObjectSnapshot(
            texts = textObjects.map { it.copy() },
            shapes = shapes.map { it.copy() },
            letterOx = letterOffsetX,
            letterOy = letterOffsetY
        )
        objectUndo.add(snap)
        if (objectUndo.size > maxObjectHistory) objectUndo.removeAt(0)
        objectRedo.clear()
    }

    private fun restoreObjectSnapshot(s: ObjectSnapshot) {
        textObjects.clear()
        textObjects.addAll(s.texts.map { it.copy() })
        shapes.clear()
        shapes.addAll(s.shapes.map { it.copy() })
        letterOffsetX = s.letterOx
        letterOffsetY = s.letterOy
        selectedTextId = null
        invalidate()
        onStrokesChanged?.invoke()
    }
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

    // ---------- کش تنظیمات قلم متحرک ----------
    /** تنظیمات قلم متحرک؛ یک‌بار خوانده می‌شود تا در حلقهٔ رسم I/O نداشته باشیم. */
    private var animMode: String = "forever"
    private var animDurationMs: Long = 3000L

    init {
        refreshAnimatedPenSettings()
    }

    /** از بیرون (مثلاً بعد از دیالوگ تنظیمات) صدا زده می‌شود. */
    fun refreshAnimatedPenSettings() {
        val prefs = context.getSharedPreferences("free_design_animated_pen", Context.MODE_PRIVATE)
        animMode = prefs.getString("mode", "forever") ?: "forever"
        animDurationMs = prefs.getInt("seconds", 3).coerceIn(1, 120) * 1000L
        invalidate()
    }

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
        /** عرض چیدمان متن؛ آن‌قدر بزرگ که هیچ خطی شکسته نشود. */
        private const val LAYOUT_WIDTH = 20000
        /** گام زمانی (ms) برای تازه‌سازی بذر قلم‌های متحرک. */
        private const val ANIM_SEED_STEP_MS = 45L

        /**
         * قلم‌هایی که ذاتاً نورشان پالسی است؛ فقط برای این‌ها آلفا کم و زیاد می‌شود.
         * بقیهٔ قلم‌های متحرک (دود، آب، یخ، حباب، ...) نور ثابت دارند تا طبیعی‌تر باشند.
         */
        private val PULSY_KINDS: Set<PenKind> = setOf(
            // قلم‌های پالسی اصلی
            PenKind.FIRE, PenKind.FLAME, PenKind.LIGHTNING, PenKind.NEON,
            PenKind.GLOW, PenKind.SOFT_GLOW, PenKind.SPARKLE, PenKind.GLITTER,
            PenKind.SPARKLER, PenKind.GALAXY, PenKind.COLOR_BEAM,
            PenKind.PRISM_TRAIL, PenKind.COMET_DUST, PenKind.STAR_STAMP,
            PenKind.TWINKLE, PenKind.FIREWORK,
            // ★ برای ۳۰ قلم متحرک تازه
            PenKind.STAR, PenKind.RINGS,
            PenKind.GLOSSY_HEART, PenKind.MOON, PenKind.GEM,
            PenKind.ICE, PenKind.CONFETTI
        )
    }

    fun nextObjectId(): Long = objectCounter++

    fun addLayer(name: String): Int {
        val id = (layers.maxOfOrNull { it.id } ?: -1) + 1
        layers.add(FreeDesignLayer(id, name))
        activeLayerId = id
        invalidate()
        return id
    }

    fun toggleLayerVisible(id: Int) {
        layers.find { it.id == id }?.let { it.visible = !it.visible; cacheDirty = true; invalidate() }
    }

    fun toggleLayerLocked(id: Int) {
        layers.find { it.id == id }?.let { it.locked = !it.locked; invalidate() }
    }

    fun isLayerVisible(id: Int): Boolean = layers.find { it.id == id }?.visible != false
    fun isLayerLocked(id: Int): Boolean = layers.find { it.id == id }?.locked == true

    fun addTextObject(text: String, x: Float = width / 2f, y: Float = height / 2f): Long {
        pushObjectHistory()
        val id = nextObjectId()
        val textLayer = layers.firstOrNull { it.id == 1 }?.id ?: activeLayerId
        textObjects.add(FreeDesignTextObject(id, text, x, y, layerId = textLayer))
        selectedTextId = id
        invalidate()
        onStrokesChanged?.invoke()
        return id
    }

    fun addShape(type: FreeDesignShapeType, x1: Float, y1: Float, x2: Float, y2: Float) {
        pushObjectHistory()
        val id = nextObjectId()
        shapes.add(FreeDesignShape(
            id, type, x1, y1, x2, y2,
            if (useDefaultPenStyle) FreeDesignColors.defaultFor(pen).firstColor() else penStyle.firstColor(),
            penSize, penAlpha, activeLayerId
        ))
        invalidate()
        onStrokesChanged?.invoke()
    }

    fun setSelectedText(id: Long?) { selectedTextId = id; invalidate() }

    /** متن یک شیء مستقل را بدون ساختن شیء تازه تغییر می‌دهد. */
    fun updateTextObject(id: Long, text: String) {
        pushObjectHistory()
        textObjects.firstOrNull { it.id == id }?.let {
            it.text = text
            selectedTextId = id
            invalidate()
            onStrokesChanged?.invoke()
        }
    }

    /** کپی از شیء متن انتخاب‌شده با جابه‌جایی کمی. */
    fun duplicateSelectedText(): Long? {
        val src = textObjects.firstOrNull { it.id == selectedTextId } ?: return null
        if (src.locked) return null
        pushObjectHistory()
        val id = nextObjectId()
        textObjects.add(src.copy(
            id = id,
            x = src.x + 24f,
            y = src.y + 24f
        ))
        selectedTextId = id
        invalidate()
        onStrokesChanged?.invoke()
        return id
    }

    /** آینهٔ افقی یا عمودی شیء متن انتخاب‌شده. */
    fun mirrorSelectedText(horizontal: Boolean = true) {
        val obj = textObjects.firstOrNull { it.id == selectedTextId } ?: return
        if (obj.locked) return
        pushObjectHistory()
        if (horizontal) {
            obj.rotation = -obj.rotation
            obj.curveAngle = -obj.curveAngle
        } else {
            obj.rotation = 180f - obj.rotation
            obj.curveAngle = -obj.curveAngle
        }
        invalidate()
        onStrokesChanged?.invoke()
    }

    /** تنظیم زاویهٔ قوس متن انتخاب‌شده. */
    fun setSelectedTextCurve(angle: Float) {
        val obj = textObjects.firstOrNull { it.id == selectedTextId } ?: return
        if (obj.locked) return
        pushObjectHistory()
        obj.curveAngle = angle.coerceIn(-180f, 180f)
        invalidate()
        onStrokesChanged?.invoke()
    }

    fun getSelectedTextObject(): FreeDesignTextObject? =
        textObjects.firstOrNull { it.id == selectedTextId }

    /** حذف شیء متن انتخاب‌شده. */
    fun deleteSelectedText() {
        val id = selectedTextId ?: return
        pushObjectHistory()
        textObjects.removeAll { it.id == id }
        selectedTextId = null
        invalidate()
        onStrokesChanged?.invoke()
    }

    /** جابه‌جایی لایهٔ فعال به بالا/پایین در لیست. */
    fun moveLayer(id: Int, up: Boolean) {
        val idx = layers.indexOfFirst { it.id == id }
        if (idx < 0) return
        val target = if (up) idx + 1 else idx - 1
        if (target !in layers.indices) return
        val tmp = layers[idx]
        layers[idx] = layers[target]
        layers[target] = tmp
        cacheDirty = true
        invalidate()
    }

    /** رنگ نمونه‌برداری‌شده از کل صحنه؛ بدون تغییر دادن پس‌زمینه. */
    fun sampleColor(x: Float, y: Float): Int? {
        if (width <= 0 || height <= 0) return null
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            renderAt(Long.MAX_VALUE, bmp, false)
            val xx = x.toInt().coerceIn(0, width - 1)
            val yy = y.toInt().coerceIn(0, height - 1)
            return bmp.getPixel(xx, yy)
        } finally { bmp.recycle() }
    }

    private fun snapPoint(v: Float, guide: Float?): Float {
        var out = snapValue(v, gridSizePx, snapToGrid && showGrid)
        if (guide != null && kotlin.math.abs(out - guide) < gridSizePx * .45f) out = guide
        return out
    }

    /** انتخاب نزدیک‌ترین متن مستقل. */
    private fun hitText(x: Float, y: Float): FreeDesignTextObject? {
        for (obj in textObjects.asReversed()) {
            if (!obj.visible || !isLayerVisible(obj.layerId)) continue
            val halfW = (letterSizePx * obj.scale * obj.text.length.coerceAtLeast(1) * .32f)
            val halfH = letterSizePx * obj.scale
            if (x >= obj.x - halfW && x <= obj.x + halfW && y >= obj.y - halfH && y <= obj.y + halfH) return obj
        }
        return null
    }

    fun clearAdvancedObjects() {
        textObjects.clear(); shapes.clear(); selectedTextId = null; invalidate()
    }

    /** انتخاب یک رنگ و ثبت آن به‌عنوان رنگ قلم فعلی. */
    fun useSampledColor(color: Int) {
        useDefaultPenStyle = false
        penStyle = PenColorStyle.solid(color)
        invalidate()
    }

    /** سطل رنگ واقعی: ابتدا خطوط/اشکال را روی یک لایهٔ شفاف می‌کشد و ناحیهٔ متصل را پر می‌کند. */
    fun fillRegionAt(x: Float, y: Float, color: Int) {
        if (width <= 0 || height <= 0) return
        val w = width; val h = height
        val bmp = fillBitmap?.let { if (!it.isRecycled && it.width == w && it.height == h) it else null }
            ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val boundary = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val bc = Canvas(boundary)
        for (s in strokes) if (isLayerVisible(s.layerId)) drawStroke(bc, s, null)
        drawShapes(bc, w, h)
        val px = x.toInt().coerceIn(0, w - 1); val py = y.toInt().coerceIn(0, h - 1)
        val pixels = IntArray(w * h)
        boundary.getPixels(pixels, 0, w, 0, 0, w, h)
        val target = pixels[py * w + px]
        if ((target ushr 24) > 20) { boundary.recycle(); invalidate(); return }
        val fill = Color.argb(Color.alpha(color), Color.red(color), Color.green(color), Color.blue(color))
        val stack = IntArray(w * h); var top = 0
        stack[top++] = py * w + px
        val visited = BooleanArray(w * h)
        visited[py * w + px] = true
        while (top > 0) {
            val idx = stack[--top]
            val xx = idx % w; val yy = idx / w
            pixels[idx] = fill
            fun push(nx: Int, ny: Int) {
                if (nx !in 0 until w || ny !in 0 until h) return
                val ni = ny * w + nx
                if (!visited[ni] && (pixels[ni] ushr 24) <= 20) { visited[ni] = true; stack[top++] = ni }
            }
            push(xx-1, yy); push(xx+1, yy); push(xx, yy-1); push(xx, yy+1)
        }
        bmp.setPixels(pixels, 0, w, 0, 0, w, h)
        boundary.recycle()
        fillBitmap?.takeIf { it !== bmp && !it.isRecycled }?.recycle()
        fillBitmap = bmp
        invalidate()
        onStrokesChanged?.invoke()
    }

    fun fillBackgroundAt(color: Int) = fillRegionAt(width / 2f, height / 2f, color)

    /** انتخاب نقطهٔ فعلی را به خط/راهنمای مرکزی می‌چسباند. */
    fun snapCurrentGuides() {
        guides.x = width / 2f
        guides.y = height / 2f
        invalidate()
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

    fun canUndo(): Boolean = objectUndo.isNotEmpty() || strokes.isNotEmpty()
    fun canRedo(): Boolean = objectRedo.isNotEmpty() || redo.isNotEmpty()
    fun hasInk(): Boolean = strokes.isNotEmpty() || live.isNotEmpty() || shapes.isNotEmpty() || fillBitmap != null

    fun undo() {
        if (objectUndo.isNotEmpty()) {
            objectRedo.add(ObjectSnapshot(
                texts = textObjects.map { it.copy() },
                shapes = shapes.map { it.copy() },
                letterOx = letterOffsetX,
                letterOy = letterOffsetY
            ))
            restoreObjectSnapshot(objectUndo.removeAt(objectUndo.lastIndex))
            return
        }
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
        if (objectRedo.isNotEmpty()) {
            objectUndo.add(ObjectSnapshot(
                texts = textObjects.map { it.copy() },
                shapes = shapes.map { it.copy() },
                letterOx = letterOffsetX,
                letterOy = letterOffsetY
            ))
            restoreObjectSnapshot(objectRedo.removeAt(objectRedo.lastIndex))
            return
        }
        if (redo.isEmpty()) return
        strokes.addAll(redo.removeAt(redo.lastIndex))
        markInkChanged()
    }

    fun clearInk() {
        strokes.clear()
        redo.clear()
        live.clear()
        shapes.clear()
        fillBitmap?.takeIf { !it.isRecycled }?.recycle()
        fillBitmap = null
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
        for (obj in textObjects) { obj.x *= sx; obj.y *= sy; obj.scale *= (sx + sy) * .5f }
        for (s in shapes) { s.x1 *= sx; s.x2 *= sx; s.y1 *= sy; s.y2 *= sy; s.strokeWidth *= (sx + sy) * .5f }
        guides.x = guides.x?.times(sx)
        guides.y = guides.y?.times(sy)
        gridSizePx *= (sx + sy) * .5f
        timelineDirty = true
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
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
        fillBitmap?.let { fb ->
            if (!fb.isRecycled) canvas.drawBitmap(fb, null, RectF(0f, 0f, w.toFloat(), h.toFloat()), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        }
        if (scriptMode && letters.isNotEmpty() && isLayerVisible(1)) drawLetters(canvas, w, h)
        drawAdvancedTexts(canvas, w, h)
        drawShapes(canvas, w, h)
        drawGuides(canvas, w, h)

        // نقاشی در یک لایهٔ جدا کشیده می‌شود تا پاک‌کن فقط همین لایه را پاک کند.
        val layer = canvas.saveLayer(0f, 0f, w.toFloat(), h.toFloat(), null)
        if (cutoff == null) {
            val animatedStrokes = strokes.filter { it.penId.startsWith("anim_") && isLayerVisible(it.layerId) }
            if (animatedStrokes.isNotEmpty()) {
                // قلم‌های متحرک در هر فریم مستقیماً رسم می‌شوند تا افکت‌ها زنده بمانند.
                for (s in strokes) if (isLayerVisible(s.layerId)) drawStroke(canvas, s, null)
                // از مقادیر کش‌شده استفاده می‌کنیم (بدون I/O)
                val mode = animMode
                val duration = animDurationMs
                val now = SystemClock.uptimeMillis()
                val stillAnimating = animatedStrokes.any { s ->
                    val age = (now - s.endTime).coerceAtLeast(0L)
                    when (mode) {
                        "fade" -> age < duration
                        "stop" -> age < duration
                        "trail" -> age < duration
                        else -> true
                    }
                }
                if (stillAnimating) postInvalidateDelayed(42L)
            } else {
                ensureCache(w, h)
                cache?.let { canvas.drawBitmap(it, 0f, 0f, null) }
            }
            for (s in live) drawStroke(canvas, s, null)
        } else {
            ensureTimeline()
            for (s in strokes) if (isLayerVisible(s.layerId)) drawStroke(canvas, s, cutoff)
            for (s in live) if (isLayerVisible(s.layerId)) drawStroke(canvas, s, cutoff)
        }
        canvas.restoreToCount(layer)
    }

    private fun drawBackground(canvas: Canvas, w: Int, h: Int) {
        val bmp = bgBitmap
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { alpha = bgAlpha }
        val preset = bgPresetId
        if (preset != null && bmp == null) {
            if (FreeDesignBackgroundPresets.draw(canvas, w, h, preset, bgAlpha)) return
        }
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

    // کش چیدمان حروف: هنگام کشیدن ضربه‌ها onDraw بارها صدا زده می‌شود و ساختن StaticLayout گران است.
    private val letterLock = Any()
    private var letterCacheKey: String? = null
    private var letterCacheLines: List<StaticLayout> = emptyList()

    /** متنی که واقعاً شکل‌دهی می‌شود؛ نشانه‌های RLO/PDF قدیمی حذف و برای پهلوی کتابی (PUA) دوباره درست درج می‌شوند. */
    private fun shapedText(): String {
        val raw = letters.joinToString("").replace("\u202E", "").replace("\u202C", "")
        return if (rtlLetters) BookPahlavi.forInsert(raw) else raw
    }

    /** مقیاس dp به پیکسلِ بوم برای گزینه‌های تازهٔ متن (حروف روی بوم حدود ۲٫۴ برابر صفحه‌اند). */
    private fun uiScale(): Float = resources.displayMetrics.density * 2.4f

    private fun buildLines(text: String, size: Float, outline: Boolean = false): List<StaticLayout> {
        val scale = uiScale()
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = letterTypeface
            color = if (outline) textSettings.outlineColor else letterColor
            alpha = letterAlpha
            textSize = size
            letterSpacing = letterGap + textSettings.letterSpacing
            if (outline) {
                style = Paint.Style.STROKE
                strokeWidth = textSettings.outlineWidth * scale
                strokeJoin = Paint.Join.ROUND
            }
            if (android.os.Build.VERSION.SDK_INT >= 29 && textSettings.wordSpacing > 0f) {
                wordSpacing = textSettings.wordSpacing * scale
            }
            if (!outline && textSettings.shadow) setShadowLayer(textSettings.shadowRadius.coerceAtLeast(0.01f), textSettings.shadowDx, textSettings.shadowDy, textSettings.shadowColor)
            when (textSettings.effect) {
                1 -> typeface = Typeface.create(typeface, Typeface.BOLD)
                2 -> typeface = Typeface.create(typeface, Typeface.ITALIC)
                3 -> typeface = Typeface.create(typeface, Typeface.BOLD_ITALIC)
            }
        }
        val lineAdd = textSettings.lineSpacing * resources.displayMetrics.density
        val justify = textSettings.alignment == 3
        val dir = if (rtlLetters) TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR
        val alignment = when (textSettings.alignment) {
            1 -> Layout.Alignment.ALIGN_CENTER
            2 -> if (rtlLetters) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL
            3 -> Layout.Alignment.ALIGN_NORMAL
            else -> if (rtlLetters) Layout.Alignment.ALIGN_NORMAL else Layout.Alignment.ALIGN_OPPOSITE
        }
        return text.split('\n').map { raw ->
            val line = if (raw.isEmpty()) " " else raw
            val styled = android.text.SpannableStringBuilder(line)
            // لایهٔ دورخط فقط هندسهٔ یکسان لازم دارد؛ رنگ، هایلایت و خط‌کشی‌ها فقط روی لایهٔ اصلی‌اند
            val st = if (outline) textSettings.copy(colorEffect = 0, highlight = false, decoration = 0, textAlpha = 100) else textSettings
            TextSettingsApplier.applySpansTo(
                styled, st, if (outline) 255 else letterAlpha,
                scale, size * line.length * 0.6f, size * 1.4f
            )
            val b = StaticLayout.Builder.obtain(styled, 0, styled.length, tp, LAYOUT_WIDTH)
                .setAlignment(alignment)
                .setTextDirection(dir)
                .setLineSpacing(lineAdd, textSettings.lineSpacingMult)
                .setIncludePad(false)
            if (justify && android.os.Build.VERSION.SDK_INT >= 26) {
                b.setJustificationMode(android.text.Layout.JUSTIFICATION_MODE_INTER_WORD)
            }
            b.build()
        }
    }

    private var outlineCacheKey: String? = null
    private var outlineCacheLines: List<StaticLayout> = emptyList()

    private fun outlineLinesFor(text: String, size: Float): List<StaticLayout> {
        val key = "$text|$size|$letterGap|$rtlLetters|${System.identityHashCode(letterTypeface)}|$letterAlpha|${textSettings.hashCode()}"
        if (outlineCacheKey != key) {
            outlineCacheLines = buildLines(text, size, outline = true)
            outlineCacheKey = key
        }
        return outlineCacheLines
    }

    private fun lineWidth(l: StaticLayout): Float = (l.getLineRight(0) - l.getLineLeft(0)).coerceAtLeast(0f)

    /**
     * کل متن به‌صورت یک «ران» شکل‌دهی می‌شود (نه حرف‌به‌حرف)، پس همهٔ قوانین فونت پیش‌فرض برنامه
     * (اتصال حروف، شکل‌های آغازی/میانی/پایانی، ligature و جهت راست‌به‌چپ) مثل صفحهٔ اصلی اعمال می‌شود.
     */
    private fun drawLetters(canvas: Canvas, w: Int, h: Int) {
        if (letters.isEmpty()) return
        synchronized(letterLock) {
            val text = shapedText()
            if (text.isBlank()) return
            val maxW = w * 0.94f
            val maxH = h * 0.9f

            fun key(size: Float) =
                "$text|$size|$letterGap|$rtlLetters|${System.identityHashCode(letterTypeface)}|$letterColor|$letterAlpha|${textSettings.hashCode()}"

            var size = letterSizePx
            var lines: List<StaticLayout>
            val k1 = key(size)
            lines = if (letterCacheKey == k1) letterCacheLines else buildLines(text, size)
            val gapPx = textSettings.paragraphGap * uiScale()
            fun heightOf(l: List<StaticLayout>) = l.sumOf { it.height }.toFloat() + gapPx * (l.size - 1)
            var widest = lines.maxOf { lineWidth(it) }
            var totalH = heightOf(lines)
            if (widest <= 0f || totalH <= 0f) return

            val fit = min(1f, min(maxW / widest, maxH / totalH))
            if (fit < 1f) {
                // اگر متن از بوم بیشتر شد، خودکار کوچک می‌شود.
                size = (letterSizePx * fit).coerceAtLeast(8f)
                val k2 = key(size)
                lines = if (letterCacheKey == k2) letterCacheLines else buildLines(text, size)
                letterCacheKey = k2
                letterCacheLines = lines
                widest = lines.maxOf { lineWidth(it) }
                totalH = heightOf(lines)
            } else {
                letterCacheKey = k1
                letterCacheLines = lines
            }

            val outlines = if (textSettings.outlineWidth > 0f) outlineLinesFor(text, size) else null
            var y = h / 2f - totalH / 2f + letterOffsetY
            for ((i, ln) in lines.withIndex()) {
                val mid = (ln.getLineLeft(0) + ln.getLineRight(0)) / 2f
                canvas.save()
                canvas.translate(w / 2f + letterOffsetX - mid, y)
                // اول دورخط، بعد پرکردن حروف روی آن
                outlines?.getOrNull(i)?.draw(canvas)
                ln.draw(canvas)
                canvas.restore()
                y += ln.height + gapPx
            }
        }
    }

    private fun drawAdvancedTexts(canvas: Canvas, w: Int, h: Int) {
        for (obj in textObjects) {
            if (!obj.visible || !isLayerVisible(obj.layerId) || obj.text.isBlank()) continue
            val size = letterSizePx * obj.scale
            val scale = uiScale()
            val ow = if (obj.outlineWidth >= 0f) obj.outlineWidth else textSettings.outlineWidth
            val oc = if (obj.outlineWidth >= 0f) obj.outlineColor else textSettings.outlineColor

            fun makePaint(outline: Boolean): TextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = letterTypeface
                color = if (outline) oc else obj.color
                alpha = obj.alpha
                textSize = size
                textAlign = Paint.Align.CENTER
                if (outline) {
                    style = Paint.Style.STROKE
                    strokeWidth = (ow * scale).coerceAtLeast(1f)
                    strokeJoin = Paint.Join.ROUND
                }
                if (!outline && obj.useShadow && textSettings.shadow) {
                    setShadowLayer(
                        textSettings.shadowRadius.coerceAtLeast(0.01f),
                        textSettings.shadowDx, textSettings.shadowDy, textSettings.shadowColor
                    )
                }
                when (textSettings.effect) {
                    1 -> typeface = Typeface.create(typeface, Typeface.BOLD)
                    2 -> typeface = Typeface.create(typeface, Typeface.ITALIC)
                    3 -> typeface = Typeface.create(typeface, Typeface.BOLD_ITALIC)
                }
            }

            val curve = obj.curveAngle
            if (kotlin.math.abs(curve) > 0.5f) {
                // متن منحنی: هر کاراکتر روی قوس قرار می‌گیرد
                drawCurvedText(canvas, obj, size, ow, oc, scale)
            } else {
                val tp = makePaint(false)
                val styled = android.text.SpannableStringBuilder(obj.text)
                val st = textSettings.copy(
                    textColor = obj.color,
                    textAlpha = ((obj.alpha / 255f) * textSettings.textAlpha).toInt().coerceIn(10, 100)
                )
                TextSettingsApplier.applySpansTo(
                    styled, st, obj.alpha, scale, size * obj.text.length * 0.6f, size * 1.4f
                )
                val layout = StaticLayout.Builder.obtain(
                    styled, 0, styled.length, tp, (w * .92f).toInt().coerceAtLeast(1)
                ).setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setTextDirection(if (rtlLetters) TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR)
                    .setIncludePad(false).build()
                canvas.save()
                canvas.translate(obj.x, obj.y)
                canvas.rotate(obj.rotation)
                canvas.translate(-layout.width / 2f, -layout.height / 2f)
                if (ow > 0f) {
                    val otp = makePaint(true)
                    val plain = android.text.SpannableStringBuilder(obj.text)
                    val ol = StaticLayout.Builder.obtain(
                        plain, 0, plain.length, otp, (w * .92f).toInt().coerceAtLeast(1)
                    ).setAlignment(Layout.Alignment.ALIGN_CENTER)
                        .setTextDirection(if (rtlLetters) TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR)
                        .setIncludePad(false).build()
                    ol.draw(canvas)
                }
                layout.draw(canvas)
                canvas.restore()
                if (selectedTextId == obj.id) {
                    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = 2f
                        color = 0x8842A5F5.toInt()
                    }
                    canvas.drawRect(
                        obj.x - layout.width / 2f - 8f, obj.y - layout.height / 2f - 8f,
                        obj.x + layout.width / 2f + 8f, obj.y + layout.height / 2f + 8f, p
                    )
                }
            }
        }
    }

    /** رسم متن روی قوس دایره‌ای (مثبت = قوس بالا، منفی = قوس پایین). */
    private fun drawCurvedText(
        canvas: Canvas, obj: FreeDesignTextObject,
        size: Float, ow: Float, oc: Int, scale: Float
    ) {
        val text = obj.text
        if (text.isEmpty()) return
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = letterTypeface
            color = obj.color
            alpha = obj.alpha
            textSize = size
            textAlign = Paint.Align.CENTER
            when (textSettings.effect) {
                1 -> typeface = Typeface.create(typeface, Typeface.BOLD)
                2 -> typeface = Typeface.create(typeface, Typeface.ITALIC)
                3 -> typeface = Typeface.create(typeface, Typeface.BOLD_ITALIC)
            }
            if (obj.useShadow && textSettings.shadow) {
                setShadowLayer(
                    textSettings.shadowRadius.coerceAtLeast(0.01f),
                    textSettings.shadowDx, textSettings.shadowDy, textSettings.shadowColor
                )
            }
        }
        val widths = FloatArray(text.length)
        tp.getTextWidths(text, widths)
        val total = widths.sum()
        if (total <= 0f) return
        val angleRad = Math.toRadians(obj.curveAngle.toDouble()).toFloat()
        val radius = (total / kotlin.math.abs(angleRad)).coerceAtLeast(size * 1.2f)
        val startAngle = -angleRad / 2f
        canvas.save()
        canvas.translate(obj.x, obj.y)
        canvas.rotate(obj.rotation)
        var a = startAngle
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val n = Character.charCount(cp)
            val ch = String(Character.toChars(cp))
            val w = (0 until n).sumOf { widths[i + it].toDouble() }.toFloat()
            val mid = a + (w / total) * angleRad / 2f
            val x = radius * kotlin.math.sin(mid)
            val y = if (obj.curveAngle >= 0f) -radius * kotlin.math.cos(mid) + radius
                    else radius * kotlin.math.cos(mid) - radius
            canvas.save()
            canvas.translate(x, y)
            canvas.rotate(Math.toDegrees(mid.toDouble()).toFloat())
            if (ow > 0f) {
                val otp = TextPaint(tp).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = (ow * scale).coerceAtLeast(1f)
                    strokeJoin = Paint.Join.ROUND
                    color = oc
                    clearShadowLayer()
                }
                canvas.drawText(ch, 0f, 0f, otp)
            }
            canvas.drawText(ch, 0f, 0f, tp)
            canvas.restore()
            a += (w / total) * angleRad
            i += n
        }
        canvas.restore()
        if (selectedTextId == obj.id) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = 2f; color = 0x8842A5F5.toInt()
            }
            val r = radius * 0.35f + size
            canvas.drawCircle(obj.x, obj.y, r, p)
        }
    }

    private fun drawShapes(canvas: Canvas, w: Int, h: Int) {
        for (s in shapes) {
            if (!s.visible || !isLayerVisible(s.layerId)) continue
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = s.color; alpha = s.alpha
                style = if (s.filled) Paint.Style.FILL else Paint.Style.STROKE
                strokeWidth = s.strokeWidth.coerceAtLeast(1f)
                strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
            }
            val l = min(s.x1, s.x2); val r = max(s.x1, s.x2)
            val top = min(s.y1, s.y2); val bot = max(s.y1, s.y2)
            when (s.type) {
                FreeDesignShapeType.LINE -> canvas.drawLine(s.x1, s.y1, s.x2, s.y2, p)
                FreeDesignShapeType.RECTANGLE -> canvas.drawRect(l, top, r, bot, p)
                FreeDesignShapeType.OVAL -> canvas.drawOval(RectF(l, top, r, bot), p)
                FreeDesignShapeType.ARROW -> {
                    canvas.drawLine(s.x1, s.y1, s.x2, s.y2, p)
                    val a = atan2((s.y2-s.y1).toDouble(), (s.x2-s.x1).toDouble())
                    val len = max(10f, s.strokeWidth * 3f)
                    val a1 = a + Math.PI * .82
                    val a2 = a - Math.PI * .82
                    canvas.drawLine(s.x2, s.y2, s.x2 + (len*cos(a1)).toFloat(), s.y2 + (len*sin(a1)).toFloat(), p)
                    canvas.drawLine(s.x2, s.y2, s.x2 + (len*cos(a2)).toFloat(), s.y2 + (len*sin(a2)).toFloat(), p)
                }
            }
        }
    }

    private fun drawGuides(canvas: Canvas, w: Int, h: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x665B7FFF.toInt(); strokeWidth = 1f
        }
        if (showGrid) {
            var x = 0f
            while (x <= w) { canvas.drawLine(x, 0f, x, h.toFloat(), p); x += gridSizePx }
            var y = 0f
            while (y <= h) { canvas.drawLine(0f, y, w.toFloat(), y, p); y += gridSizePx }
        }
        if (showGuides) {
            guides.x?.let { canvas.drawLine(it, 0f, it, h.toFloat(), p) }
            guides.y?.let { canvas.drawLine(0f, it, w.toFloat(), it, p) }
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
            for (s in strokes) if (isLayerVisible(s.layerId)) drawStroke(cacheCanvas!!, s, null)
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
        var drawAlpha = stroke.alpha
        val isAnimated = stroke.penId.startsWith("anim_")

        // زمان مرجع انیمیشن: زنده = ساعت سیستم، پخش/خروجی = خود cutoff
        val animationTime = cutoff ?: SystemClock.uptimeMillis()

        if (isAnimated && cutoff != Long.MAX_VALUE) {
            // از مقادیر کش‌شده استفاده می‌کنیم (بدون I/O)
            val mode = animMode
            val duration = animDurationMs
            val endTimeline = if (cutoff == null) stroke.endTime
                else (norm[stroke] ?: 0L) + (stroke.endTime - stroke.startTime)
            val age = (animationTime - endTimeline).coerceAtLeast(0L)
            val phase = animationTime.toDouble()
            when (mode) {
                "fade" -> {
                    if (age >= duration) return
                    drawAlpha = (stroke.alpha * (1f - age.toFloat() / duration).coerceIn(0f, 1f)).toInt()
                }
                "stop" -> {
                    // ضربان نور فقط تا پایان مهلت؛ بعد از آن، کاملاً ثابت (بدون نبض)
                    if (age < duration) {
                        if (strokePen.kind in PULSY_KINDS) {
                            val pulse = 0.78f + 0.22f * kotlin.math.abs(kotlin.math.sin(phase / 180.0)).toFloat()
                            drawAlpha = (stroke.alpha * pulse).toInt()
                        } else {
                            drawAlpha = stroke.alpha
                        }
                    }
                }
                "trail" -> {
                    if (age >= duration) {
                        drawAlpha = (stroke.alpha * 0.30f).toInt()
                    } else {
                        // فقط قلم‌های ذاتاً پالسی در مهلت، نبض پررنگ دارند؛ بقیه ضربان ملایم
                        val pulse = if (strokePen.kind in PULSY_KINDS) {
                            0.62f + 0.38f * kotlin.math.abs(kotlin.math.sin(phase / 145.0)).toFloat()
                        } else {
                            0.88f + 0.12f * kotlin.math.abs(kotlin.math.sin(phase / 200.0)).toFloat()
                        }
                        drawAlpha = (stroke.alpha * pulse).toInt()
                    }
                }
                else -> {
                    // ★ فقط قلم‌هایی که ذاتاً پالسی‌اند نبض نور داشته باشند؛
                    // بقیه (دود، آب، یخ، حباب، ابر، ...) نور ثابت مثل پیش‌نمایش، ولی الگو زنده.
                    if (strokePen.kind in PULSY_KINDS) {
                        val pulse = 0.72f + 0.28f * kotlin.math.abs(kotlin.math.sin(phase / 165.0)).toFloat()
                        drawAlpha = (stroke.alpha * pulse).toInt()
                    } else {
                        drawAlpha = stroke.alpha
                    }
                }
            }
        }

        // ★ بذر قلم‌های متحرک هر فریم تازه می‌شود تا الگو (جرقه/ذرات/شعله/موج ...) زنده بماند.
        // برای قلم‌های غیرمتحرک همان بذر ثابت قبلی است (نتیجهٔ قطعی).
        // در حالت «stop» پس از پایان زمان، بذر روی لحظهٔ توقف قفل می‌شود تا کاملاً ثابت شود.
        val drawSeed = if (isAnimated) {
            val seedTime = if (animMode == "stop") {
                val endTimeline = if (cutoff == null) stroke.endTime
                    else (norm[stroke] ?: 0L) + (stroke.endTime - stroke.startTime)
                minOf(animationTime, endTimeline + animDurationMs)
            } else animationTime
            stroke.seed xor (seedTime / ANIM_SEED_STEP_MS).toInt()
        } else stroke.seed

        FreeDesignPens.drawStyled(
            canvas, pts, strokePen, stroke.style,
            stroke.size, drawAlpha.coerceIn(0, 255),
            Random(drawSeed)
        )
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
        val x0 = event.x
        val y0 = event.y

        // دو انگشت: متن انتخاب‌شده را هم‌زمان بزرگ/کوچک و بچرخان.
        if (event.pointerCount >= 2 && selectedTextId != null && tool == Tool.SELECT_TEXT) {
            val x1 = event.getX(0); val y1 = event.getY(0)
            val x2 = event.getX(1); val y2 = event.getY(1)
            val dist = hypot((x2-x1).toDouble(), (y2-y1).toDouble()).toFloat().coerceAtLeast(1f)
            val angle = Math.toDegrees(atan2((y2-y1).toDouble(), (x2-x1).toDouble())).toFloat()
            val cx = (x1+x2)/2f; val cy = (y1+y2)/2f
            val obj = textObjects.firstOrNull { it.id == selectedTextId } ?: return true
            if (event.actionMasked == MotionEvent.ACTION_POINTER_DOWN) {
                gestureInitialDistance = dist; gestureInitialAngle = angle
                gestureInitialScale = obj.scale; gestureInitialRotation = obj.rotation
                gestureInitialX = obj.x; gestureInitialY = obj.y
                gestureInitialCenter.set(cx, cy); lastGestureCenter.set(cx, cy)
            } else if (gestureInitialDistance > 0f) {
                obj.scale = (gestureInitialScale * dist / gestureInitialDistance).coerceIn(.15f, 8f)
                obj.rotation = gestureInitialRotation + angle - gestureInitialAngle
                obj.x = gestureInitialX + cx - gestureInitialCenter.x
                obj.y = gestureInitialY + cy - gestureInitialCenter.y
                invalidate()
            }
            if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) gestureInitialDistance = 0f
            return true
        }

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val x = snapPoint(x0, guides.x); val y = snapPoint(y0, guides.y)
                when (tool) {
                    Tool.EYEDROPPER -> {
                        sampleColor(x0, y0)?.let { useSampledColor(it); onStrokesChanged?.invoke() }
                        return true
                    }
                    Tool.FILL -> {
                        val c = if (useDefaultPenStyle) FreeDesignColors.defaultFor(pen).firstColor() else penStyle.firstColor()
                        fillRegionAt(x0, y0, c); return true
                    }
                    Tool.SELECT_TEXT -> {
                        val hit = hitText(x0, y0)
                        selectedTextId = hit?.id
                        if (hit != null && !hit.locked && !isLayerLocked(hit.layerId)) {
                            draggingLetters = true; dragLastX = x0; dragLastY = y0
                        }
                        invalidate(); return true
                    }
                    Tool.LINE, Tool.RECTANGLE, Tool.OVAL, Tool.ARROW -> {
                        shapeStartX = x; shapeStartY = y
                        return true
                    }
                    else -> {
                        if (tool == Tool.MOVE_LETTERS && scriptMode) {
                            draggingLetters = true; dragLastX = x0; dragLastY = y0
                        } else if (!isLayerLocked(activeLayerId)) {
                            val now = event.eventTime
                            val gid = ++groupCounter
                            live.clear()
                            val factors = mirrorFactors()
                            val style = if (useDefaultPenStyle) FreeDesignColors.defaultFor(pen) else penStyle
                            for ((i, f) in factors.withIndex()) {
                                live.add(DesignStroke(
                                    points = mutableListOf(StrokePoint(mapX(x, f.first), mapY(y, f.second), now, event.pressure)),
                                    penId = pen.id, color = style.firstColor(), size = penSize, alpha = penAlpha,
                                    seed = now.toInt() + i * 7919, startTime = now, group = gid,
                                    layerId = activeLayerId, style = style))
                            }
                            redo.clear()
                        }
                    }
                }
                invalidate(); return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (draggingLetters) {
                    val obj = textObjects.firstOrNull { it.id == selectedTextId }
                    if (tool == Tool.SELECT_TEXT && obj != null) {
                        obj.x += x0 - dragLastX; obj.y += y0 - dragLastY
                    } else {
                        letterOffsetX += x0 - dragLastX; letterOffsetY += y0 - dragLastY
                    }
                    dragLastX = x0; dragLastY = y0; invalidate(); return true
                }
                if (tool == Tool.LINE || tool == Tool.RECTANGLE || tool == Tool.OVAL || tool == Tool.ARROW) {
                    invalidate(); return true
                }
                if (live.isNotEmpty()) {
                    val factors = mirrorFactors()
                    for (h in 0 until event.historySize) {
                        val hx = snapPoint(event.getHistoricalX(h), guides.x)
                        val hy = snapPoint(event.getHistoricalY(h), guides.y)
                        val ht = event.getHistoricalEventTime(h)
                        for ((i,f) in factors.withIndex()) live[i].points.add(StrokePoint(mapX(hx,f.first), mapY(hy,f.second), ht, event.pressure))
                    }
                    val x = snapPoint(x0, guides.x); val y = snapPoint(y0, guides.y)
                    for ((i,f) in factors.withIndex()) live[i].points.add(StrokePoint(mapX(x,f.first), mapY(y,f.second), event.eventTime, event.pressure))
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                // لغو ژست نباید به‌اشتباه نقاشی/شکل نیمه‌کاره را ثبت کند.
                parent?.requestDisallowInterceptTouchEvent(false)
                draggingLetters = false
                live.clear()
                gestureInitialDistance = 0f
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                if (draggingLetters) {
                    draggingLetters = false; onLettersMoved?.invoke()
                } else if (tool == Tool.LINE || tool == Tool.RECTANGLE || tool == Tool.OVAL || tool == Tool.ARROW) {
                    val x = snapPoint(x0, guides.x); val y = snapPoint(y0, guides.y)
                    if (abs(x-shapeStartX) > 2f || abs(y-shapeStartY) > 2f)
                        addShape(
                            when (tool) {
                                Tool.LINE -> FreeDesignShapeType.LINE
                                Tool.RECTANGLE -> FreeDesignShapeType.RECTANGLE
                                Tool.OVAL -> FreeDesignShapeType.OVAL
                                else -> FreeDesignShapeType.ARROW
                            }, shapeStartX, shapeStartY, x, y)
                } else if (live.isNotEmpty()) {
                    for (s in live) {
                        if (s.points.size == 1) {
                            val p0 = s.points[0]
                            s.points.add(StrokePoint(p0.x + 0.4f, p0.y, p0.t + 16, p0.pressure))
                        }
                        strokes.add(s)
                        cacheCanvas?.let { drawStroke(it, s, null) }
                    }
                    live.clear(); timelineDirty = true; onStrokesChanged?.invoke()
                }
                invalidate(); return true
            }
        }
        return super.onTouchEvent(event)
    }
}
