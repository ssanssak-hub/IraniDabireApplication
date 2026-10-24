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
 */
class FreeDesignCanvasView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    enum class Tool { DRAW, MOVE_LETTERS, SELECT_TEXT, MOVE_DRAWING, LINE, RECTANGLE, OVAL, ARROW, EYEDROPPER, FILL }
    enum class Symmetry { OFF, HORIZONTAL, VERTICAL, QUAD }

    var tool: Tool = Tool.DRAW

    /** نسبت عرض به ارتفاع بوم؛ صفر یعنی بوم آزاد (کل فضای موجود). */
    var aspectRatio: Float = 0f
        set(value) {
            val v = if (value > 0f) value else 0f
            if (field != v) { field = v; requestLayout(); invalidate() }
        }

    /** وقتی خود بوم ابزار را عوض می‌کند (مثلاً بعد از قطره‌چکان) صدا زده می‌شود. */
    var onToolChanged: (() -> Unit)? = null

    // پیش‌نمایش زندهٔ شکل در حال کشیدن
    private var shapeDragging = false
    private var shapeCurX = 0f
    private var shapeCurY = 0f
    var scriptMode: Boolean = true
        set(value) { field = value; invalidate() }
    var rtlLetters: Boolean = true
        set(value) { field = value; invalidate() }
    var letters: List<String> = emptyList()
        set(value) { field = value; invalidate() }

    var letterTypeface: Typeface = Typeface.DEFAULT
    /**
     * رنگ‌بندی حروف: تک‌رنگ، رنگین‌کمان، چندرنگی (پالت) یا تصادفی؛ همان گزینه‌های رنگ قلم.
     * در حالت غیرتک‌رنگ، رنگ حروف به‌ترتیب نویسه‌ها در طول متن عوض می‌شود.
     */
    var letterStyle: PenColorStyle = PenColorStyle.solid(Color.BLACK)
        set(value) {
            field = value
            synchronized(letterLock) { letterCacheKey = null; letterCacheLines = emptyList() }
            invalidate()
        }

    /** رنگ پایهٔ حروف؛ در حالت تک‌رنگ همان رنگ انتخابی و در بقیه اولین رنگ طیف. */
    var letterColor: Int
        get() = if (letterStyle.isSolid()) letterStyle.color else letterStyle.firstColor()
        set(value) { letterStyle = PenColorStyle.solid(value) }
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
        set(value) { field = value.coerceIn(0, 255); invalidate() }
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

    /** افکت متنِ نوشته‌شدهٔ اصلی بوم (از فهرست مرکزی). */
    var letterFx: SubtitleEffect = SubtitleEffect.NONE
        set(value) { field = value; synchronized(letterLock) { letterCacheKey = null; letterCacheLines = emptyList() }; invalidate() }

    /** افکت را روی یک متن مستقل یا همهٔ متن‌ها (مستقل + نوشته‌شده) می‌گذارد. */
    fun applyTextFx(fx: SubtitleEffect, target: Int, selectedId: Long?) {
        // target: 0 = متن مستقل انتخاب‌شده، 1 = متن نوشته‌شده، 2 = همه
        pushObjectHistory()
        if (target == 0 || target == 2) {
            textObjects.filter { target == 2 || it.id == selectedId }.forEach { it.fxName = fx.name }
        }
        if (target == 1 || target == 2) letterFx = fx
        invalidate()
        onStrokesChanged?.invoke()
    }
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
        val letterOy: Float,
        /** ضربه‌هایی که با ابزار «جابه‌جایی نقاشی» حرکت کرده‌اند و نقاط قبلی‌شان. */
        val moved: List<Pair<DesignStroke, List<StrokePoint>>> = emptyList()
    )
    private val objectUndo = ArrayList<ObjectSnapshot>()
    private val objectRedo = ArrayList<ObjectSnapshot>()
    private val maxObjectHistory = 40

    // ترتیب زمانی عملیات برای واگرد: 'O' = تغییر متن/شکل/حروف، 'S' = یک ضربهٔ قلم (یا گروه متقارن)
    private val undoKinds = ArrayList<Char>()
    private val redoKinds = ArrayList<Char>()

    fun pushObjectHistory(moved: List<DesignStroke> = emptyList()) {
        val snap = ObjectSnapshot(
            texts = textObjects.map { it.copy() },
            shapes = shapes.map { it.copy() },
            letterOx = letterOffsetX,
            letterOy = letterOffsetY,
            moved = moved.map { it to it.points.toList() }
        )
        objectUndo.add(snap)
        undoKinds.add('O')
        if (objectUndo.size > maxObjectHistory) {
            objectUndo.removeAt(0)
            val first = undoKinds.indexOf('O')
            if (first >= 0) undoKinds.removeAt(first)
        }
        objectRedo.clear()
        redo.clear()
        redoKinds.clear()
    }

    private fun restoreObjectSnapshot(s: ObjectSnapshot) {
        textObjects.clear()
        textObjects.addAll(s.texts.map { it.copy() })
        shapes.clear()
        shapes.addAll(s.shapes.map { it.copy() })
        letterOffsetX = s.letterOx
        letterOffsetY = s.letterOy
        for ((st, pts) in s.moved) {
            st.points.clear()
            st.points.addAll(pts)
        }
        if (s.moved.isNotEmpty()) cacheDirty = true
        selectedTextId = null
        invalidate()
        onStrokesChanged?.invoke()
    }

    /** وضعیت فعلی همان ضربه‌هایی که در [like] ثبت شده‌اند (برای بازگرد/واگرد جابه‌جایی). */
    private fun currentSnapshotLike(like: ObjectSnapshot) = ObjectSnapshot(
        texts = textObjects.map { it.copy() },
        shapes = shapes.map { it.copy() },
        letterOx = letterOffsetX,
        letterOy = letterOffsetY,
        moved = like.moved.map { it.first to it.first.points.toList() }
    )
    private var cache: Bitmap? = null
    private var cacheCanvas: Canvas? = null
    private var cacheDirty = true

    var groupCounter = 0

    private val norm = IdentityHashMap<DesignStroke, Long>()
    private var normTotal = 400L
    private var timelineDirty = true

    var playbackCutoff: Long? = null
    var playing: Boolean = false

    private var animMode: String = "forever"
    private var animDurationMs: Long = 3000L

    init {
        refreshAnimatedPenSettings()
    }

    fun refreshAnimatedPenSettings() {
        val prefs = context.getSharedPreferences("free_design_animated_pen", Context.MODE_PRIVATE)
        animMode = prefs.getString("mode", "forever") ?: "forever"
        animDurationMs = prefs.getInt("seconds", 3).coerceIn(1, 120) * 1000L
        invalidate()
    }

    private var dragLastX = 0f
    private var dragLastY = 0f
    private var draggingLetters = false
    private var dragNeedsHistory = false

    private var pendingWhenSized: (() -> Unit)? = null

    var onStrokesChanged: (() -> Unit)? = null
    var onLettersMoved: (() -> Unit)? = null

    companion object {
        private const val IDLE_CAP_MS = 350L
        private const val LAYOUT_WIDTH = 20000
        private const val ANIM_SEED_STEP_MS = 45L

        /**
         * قلم‌هایی که ذاتاً نورشان پالسی است؛ فقط برای این‌ها آلفا کم و زیاد می‌شود.
         * بقیهٔ قلم‌های متحرک نور ثابت دارند تا طبیعی‌تر باشند.
         */
        private val PULSY_KINDS: Set<PenKind> = setOf(
            // قلم‌های پالسی اصلی
            PenKind.FIRE, PenKind.FLAME, PenKind.LIGHTNING, PenKind.NEON,
            PenKind.GLOW, PenKind.SOFT_GLOW, PenKind.SPARKLE, PenKind.GLITTER,
            PenKind.SPARKLER, PenKind.GALAXY, PenKind.COLOR_BEAM,
            PenKind.PRISM_TRAIL, PenKind.COMET_DUST, PenKind.STAR_STAMP,
            PenKind.TWINKLE, PenKind.FIREWORK,
            // برای قلم‌های متحرک تازه
            PenKind.STAR, PenKind.RINGS,
            PenKind.GLOSSY_HEART, PenKind.MOON, PenKind.GEM,
            PenKind.ICE, PenKind.CONFETTI,
            // ★ برای قلم‌های متحرک پیشرفته
            PenKind.INK_BURST,   // سیاه‌چاله
            PenKind.COMET,       // شهاب‌سنگ

            // ★★★ ۵۰ قلم متحرک تازه ★★★
            // کیهانی — همگی پالسی
            PenKind.GALAXY_SPIRAL, PenKind.STAR_CLUSTER, PenKind.SUPERNOVA,
            PenKind.NEBULA, PenKind.ORBITAL_RINGS, PenKind.PULSAR,
            PenKind.QUASAR, PenKind.ECLIPSE,
            // دریایی
            PenKind.JELLYFISH, PenKind.BIOLUMINESCENCE, PenKind.BUBBLE_STREAM,
            PenKind.TIDE_POOL,
            // گیاهی
            PenKind.BLOOM_BURST, PenKind.POLLEN_DRIFT, PenKind.WHEAT_SWAY,
            PenKind.MAPLE_LEAVES,
            // آتش و انرژی — بیشترشان پالسی
            PenKind.PLASMA_ORB, PenKind.LIGHTNING_CHAIN, PenKind.LAVA_FLOW,
            PenKind.SOLAR_WIND, PenKind.ENERGY_PULSE, PenKind.STATIC_FIELD,
            PenKind.EMBER_RISE, PenKind.PHOENIX_FEATHER,
            // جادویی
            PenKind.RUNE_GLOW, PenKind.FAIRY_DUST, PenKind.PORTAL_SWIRL,
            PenKind.SPELL_CIRCLE, PenKind.ENCHANTED_RIBBON, PenKind.DRAGON_BREATH,
            PenKind.UNICORN_SPARKLE,
            // هندسی
            PenKind.MOBIUS_STRIP, PenKind.FRACTAL_ECHO, PenKind.LISSAJOUS_CURVE,
            PenKind.SPIROGRAPH, PenKind.PENDULUM, PenKind.VORTEX_TUNNEL,
            PenKind.KALEIDOSCOPE
            // (قلم‌هایی مثل ASTEROID_BELT, SPACE_DUST, WAVE_CREST,
            //  SEA_FOAM, WATER_SPIRAL, VINE_GROWTH, MOSS_GROWTH, FERN_CURL,
            //  BAMBOO_SEGMENTS, CORAL_REEF, MYSTIC_SMOKE, ROTATING_CUBES
            //  عمداً پالسی نیستند تا نور ثابت و طبیعی‌تری داشته باشند.)
        )
    }

    // ---------- جابه‌جایی نقاشی (ابزار MOVE_DRAWING) ----------
    private var draggingDrawing = false
    private var drawDragNeedsHistory = false
    private var drawDragLastX = 0f
    private var drawDragLastY = 0f
    private var drawDragStrokes: List<DesignStroke> = emptyList()
    private var drawDragShapes: List<FreeDesignShape> = emptyList()
    private val dragSet: MutableSet<DesignStroke> =
        java.util.Collections.newSetFromMap(IdentityHashMap<DesignStroke, Boolean>())

    /** وقتی کاربر روی یک متن مستقلِ از قبل انتخاب‌شده می‌زند (برای ویرایش/حذف). */
    var onTextTapped: ((FreeDesignTextObject) -> Unit)? = null
    private var tapDownX = 0f
    private var tapDownY = 0f
    private var tapWasSelected = false
    private var tapMoved = false
    private var tapHitId: Long? = null

    private fun distToPolyline(pts: List<StrokePoint>, x: Float, y: Float): Float {
        if (pts.isEmpty()) return Float.MAX_VALUE
        if (pts.size == 1) return hypot((x - pts[0].x).toDouble(), (y - pts[0].y).toDouble()).toFloat()
        var best = Float.MAX_VALUE
        for (i in 1 until pts.size) {
            val ax = pts[i - 1].x
            val ay = pts[i - 1].y
            val vx = pts[i].x - ax
            val vy = pts[i].y - ay
            val l2 = vx * vx + vy * vy
            val u = if (l2 < 1e-6f) 0f else (((x - ax) * vx + (y - ay) * vy) / l2).coerceIn(0f, 1f)
            val d = hypot((x - (ax + u * vx)).toDouble(), (y - (ay + u * vy)).toDouble()).toFloat()
            if (d < best) best = d
        }
        return best
    }

    private fun hitStroke(x: Float, y: Float): DesignStroke? {
        val tolMin = 18f * resources.displayMetrics.density
        for (s in strokes.asReversed()) {
            if (!isLayerVisible(s.layerId) || isLayerLocked(s.layerId)) continue
            val tol = max(s.size * 0.8f, tolMin)
            if (distToPolyline(s.points, x, y) <= tol) return s
        }
        return null
    }

    private fun hitShape(x: Float, y: Float): FreeDesignShape? {
        val tol = 18f * resources.displayMetrics.density
        for (sh in shapes.asReversed()) {
            if (!sh.visible || sh.locked || !isLayerVisible(sh.layerId) || isLayerLocked(sh.layerId)) continue
            val hit = when (sh.type) {
                FreeDesignShapeType.LINE, FreeDesignShapeType.ARROW -> {
                    val pts = listOf(StrokePoint(sh.x1, sh.y1, 0L), StrokePoint(sh.x2, sh.y2, 0L))
                    distToPolyline(pts, x, y) <= tol
                }
                else -> {
                    val l = min(sh.x1, sh.x2) - tol
                    val r = max(sh.x1, sh.x2) + tol
                    val t = min(sh.y1, sh.y2) - tol
                    val b = max(sh.y1, sh.y2) + tol
                    x in l..r && y in t..b
                }
            }
            if (hit) return sh
        }
        return null
    }

    /** با لمس یک ضربه/شکل همان را برمی‌دارد؛ با لمس جای خالی کل نقاشی را حرکت می‌دهد. */
    private fun beginDrawingDrag(x: Float, y: Float) {
        val hitS = hitStroke(x, y)
        val hitSh = if (hitS == null) hitShape(x, y) else null
        val moveStrokes: List<DesignStroke>
        val moveShapes: List<FreeDesignShape>
        if (hitS != null) {
            moveStrokes = listOf(hitS); moveShapes = emptyList()
        } else if (hitSh != null) {
            moveStrokes = emptyList(); moveShapes = listOf(hitSh)
        } else {
            moveStrokes = strokes.filter { isLayerVisible(it.layerId) && !isLayerLocked(it.layerId) }
            moveShapes = shapes.filter { it.visible && !it.locked && isLayerVisible(it.layerId) && !isLayerLocked(it.layerId) }
        }
        if (moveStrokes.isEmpty() && moveShapes.isEmpty()) return
        drawDragStrokes = moveStrokes
        drawDragShapes = moveShapes
        draggingDrawing = true
        drawDragNeedsHistory = true
        drawDragLastX = x
        drawDragLastY = y
        dragSet.clear()
        dragSet.addAll(moveStrokes)
        cacheDirty = true
    }

    private fun dragDrawingTo(x: Float, y: Float) {
        val dx = x - drawDragLastX
        val dy = y - drawDragLastY
        if (drawDragNeedsHistory) {
            if (abs(dx) <= 0.5f && abs(dy) <= 0.5f) return
            pushObjectHistory(drawDragStrokes)
            drawDragNeedsHistory = false
        }
        for (s in drawDragStrokes) {
            val pts = s.points
            for (i in pts.indices) {
                val p = pts[i]
                pts[i] = p.copy(x = p.x + dx, y = p.y + dy)
            }
        }
        for (sh in drawDragShapes) {
            sh.x1 += dx; sh.y1 += dy; sh.x2 += dx; sh.y2 += dy
        }
        drawDragLastX = x
        drawDragLastY = y
        invalidate()
    }

    private fun endDrawingDrag() {
        val moved = !drawDragNeedsHistory
        draggingDrawing = false
        drawDragNeedsHistory = false
        dragSet.clear()
        drawDragStrokes = emptyList()
        drawDragShapes = emptyList()
        cacheDirty = true
        invalidate()
        if (moved) onStrokesChanged?.invoke()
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

    fun updateTextObject(id: Long, text: String, recordHistory: Boolean = true) {
        if (recordHistory) pushObjectHistory()
        textObjects.firstOrNull { it.id == id }?.let {
            it.text = text
            selectedTextId = id
            invalidate()
            onStrokesChanged?.invoke()
        }
    }

    fun duplicateSelectedText(): Long? {
        val src = textObjects.firstOrNull { it.id == selectedTextId } ?: return null
        if (src.locked) return null
        pushObjectHistory()
        val id = nextObjectId()
        textObjects.add(src.copy(id = id, x = src.x + 24f, y = src.y + 24f))
        selectedTextId = id
        invalidate()
        onStrokesChanged?.invoke()
        return id
    }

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

    fun deleteSelectedText() {
        val id = selectedTextId ?: return
        pushObjectHistory()
        textObjects.removeAll { it.id == id }
        selectedTextId = null
        invalidate()
        onStrokesChanged?.invoke()
    }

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

    /** تاریخچهٔ واگرد/بازگرد را کاملاً پاک می‌کند (برای طراحی جدید یا باز کردن پروژه). */
    fun clearHistory() {
        objectUndo.clear()
        objectRedo.clear()
        redo.clear()
        undoKinds.clear()
        redoKinds.clear()
    }

    /** لایه‌ها را به حالت پیش‌فرض برمی‌گرداند (طراحی جدید). */
    fun resetLayers() {
        layers.clear()
        layers.add(FreeDesignLayer(0, "نقاشی"))
        layers.add(FreeDesignLayer(1, "متن"))
        activeLayerId = 0
        cacheDirty = true
        invalidate()
    }

    fun resetGuides() {
        guides.x = null
        guides.y = null
        showGrid = false
        selectedTextId = null
        invalidate()
    }

    fun useSampledColor(color: Int) {
        useDefaultPenStyle = false
        penStyle = PenColorStyle.solid(color)
        invalidate()
    }

    fun fillRegionAt(x: Float, y: Float, color: Int) {
        if (width <= 0 || height <= 0) return
        val w = width; val h = height
        val boundary = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(w * h)
        try {
            val bc = Canvas(boundary)
            for (s in strokes) if (isLayerVisible(s.layerId)) drawStroke(bc, s, null)
            drawShapes(bc, w, h)
            boundary.getPixels(pixels, 0, w, 0, 0, w, h)
        } finally {
            boundary.recycle()
        }
        val px = x.toInt().coerceIn(0, w - 1); val py = y.toInt().coerceIn(0, h - 1)
        val target = pixels[py * w + px]
        if ((target ushr 24) > 20) { invalidate(); return }

        // پرکردن‌های قبلی حفظ می‌شوند؛ فقط ناحیهٔ جدید روی آن‌ها نوشته می‌شود.
        val out = IntArray(w * h)
        val old = fillBitmap?.takeIf { !it.isRecycled }
        if (old != null) {
            val src = if (old.width == w && old.height == h) old
            else Bitmap.createScaledBitmap(old, w, h, true)
            src.getPixels(out, 0, w, 0, 0, w, h)
            if (src !== old) src.recycle()
        }

        val fill = Color.argb(Color.alpha(color), Color.red(color), Color.green(color), Color.blue(color))
        val stack = IntArray(w * h); var top = 0
        stack[top++] = py * w + px
        val visited = BooleanArray(w * h)
        visited[py * w + px] = true
        while (top > 0) {
            val idx = stack[--top]
            val xx = idx % w; val yy = idx / w
            out[idx] = fill
            if (xx > 0) { val ni = idx - 1; if (!visited[ni] && (pixels[ni] ushr 24) <= 20) { visited[ni] = true; stack[top++] = ni } }
            if (xx < w - 1) { val ni = idx + 1; if (!visited[ni] && (pixels[ni] ushr 24) <= 20) { visited[ni] = true; stack[top++] = ni } }
            if (yy > 0) { val ni = idx - w; if (!visited[ni] && (pixels[ni] ushr 24) <= 20) { visited[ni] = true; stack[top++] = ni } }
            if (yy < h - 1) { val ni = idx + w; if (!visited[ni] && (pixels[ni] ushr 24) <= 20) { visited[ni] = true; stack[top++] = ni } }
        }
        val result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        result.setPixels(out, 0, w, 0, 0, w, h)
        fillBitmap?.takeIf { !it.isRecycled }?.recycle()
        fillBitmap = result
        invalidate()
        onStrokesChanged?.invoke()
    }

    fun fillBackgroundAt(color: Int) = fillRegionAt(width / 2f, height / 2f, color)

    fun snapCurrentGuides() {
        guides.x = width / 2f
        guides.y = height / 2f
        invalidate()
    }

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

    private fun undoObjects() {
        val s = objectUndo.removeAt(objectUndo.lastIndex)
        objectRedo.add(currentSnapshotLike(s))
        restoreObjectSnapshot(s)
    }

    private fun redoObjects() {
        val s = objectRedo.removeAt(objectRedo.lastIndex)
        objectUndo.add(currentSnapshotLike(s))
        restoreObjectSnapshot(s)
    }

    fun undo() {
        val kind = undoKinds.lastOrNull()
        if (kind == 'O' && objectUndo.isNotEmpty()) {
            undoKinds.removeAt(undoKinds.lastIndex)
            redoKinds.add('O')
            undoObjects()
            return
        }
        if (strokes.isEmpty()) {
            if (objectUndo.isNotEmpty()) {
                val i = undoKinds.lastIndexOf('O')
                if (i >= 0) undoKinds.removeAt(i)
                redoKinds.add('O')
                undoObjects()
            }
            return
        }
        val removed = ArrayList<DesignStroke>()
        val g = strokes.last().group
        do {
            removed.add(0, strokes.removeAt(strokes.lastIndex))
        } while (g != 0 && strokes.isNotEmpty() && strokes.last().group == g)
        redo.add(removed)
        if (kind == 'S') undoKinds.removeAt(undoKinds.lastIndex)
        redoKinds.add('S')
        markInkChanged()
    }

    fun redo() {
        val kind = redoKinds.lastOrNull()
        if (kind == 'O' && objectRedo.isNotEmpty()) {
            redoKinds.removeAt(redoKinds.lastIndex)
            undoKinds.add('O')
            redoObjects()
            return
        }
        if (redo.isNotEmpty()) {
            if (kind == 'S') redoKinds.removeAt(redoKinds.lastIndex)
            undoKinds.add('S')
            strokes.addAll(redo.removeAt(redo.lastIndex))
            markInkChanged()
            return
        }
        if (objectRedo.isNotEmpty()) {
            val i = redoKinds.lastIndexOf('O')
            if (i >= 0) redoKinds.removeAt(i)
            undoKinds.add('O')
            redoObjects()
        }
    }

    fun clearInk() {
        strokes.clear()
        redo.clear()
        undoKinds.removeAll { it == 'S' }
        redoKinds.removeAll { it == 'S' }
        live.clear()
        shapes.clear()
        fillBitmap?.takeIf { !it.isRecycled }?.recycle()
        fillBitmap = null
        markInkChanged()
    }

    fun replaceStrokes(list: List<DesignStroke>) {
        strokes.clear()
        redo.clear()
        live.clear()
        strokes.addAll(list)
        groupCounter = max(groupCounter, list.maxOfOrNull { it.group } ?: 0)
        clearHistory()
        markInkChanged()
    }

    fun runWhenSized(block: () -> Unit) {
        if (width > 0 && height > 0) block() else pendingWhenSized = block
    }

    private fun markInkChanged() {
        cacheDirty = true
        timelineDirty = true
        invalidate()
        onStrokesChanged?.invoke()
    }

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

    /** اگر false باشد افکت‌های متن در ویرایشگر ثابت نمایش داده می‌شوند. */
    var liveTextFx: Boolean = true
    private val fxStartMs = SystemClock.uptimeMillis()

    /** افکت‌های متحرکی که روی متن‌های فعلی هستند (متن مستقل و متن نوشته‌شده). */
    private fun activeMotionFx(): List<SubtitleEffect> {
        val out = ArrayList<SubtitleEffect>()
        for (obj in textObjects) {
            if (!obj.visible || !isLayerVisible(obj.layerId) || obj.text.isBlank()) continue
            val fx = TextEffectCatalog.fromName(obj.fxName)
            if (TextFxMotion.isMotion(fx)) out.add(fx)
        }
        if (scriptMode && letters.isNotEmpty() && isLayerVisible(1) && TextFxMotion.isMotion(letterFx)) out.add(letterFx)
        return out
    }

    /** آیا متنی با افکت متحرک روی بوم هست؟ */
    fun hasMotionText(): Boolean = activeMotionFx().isNotEmpty()

    fun durationMs(): Long {
        val fxMs = activeMotionFx().maxOfOrNull { TextFxMotion.exportDurationMs(it) } ?: 0L
        if (strokes.isEmpty()) return maxOf(800L, fxMs)
        ensureTimeline()
        return maxOf(normTotal.coerceAtLeast(400L), fxMs)
    }

    fun renderAt(timeMs: Long, dest: Bitmap, transparent: Boolean = false) {
        val c = Canvas(dest)
        val vw = width.coerceAtLeast(1).toFloat()
        val vh = height.coerceAtLeast(1).toFloat()
        c.scale(dest.width / vw, dest.height / vh)
        drawScene(c, width.coerceAtLeast(1), height.coerceAtLeast(1), timeMs, transparent)
    }

    fun renderFinal(scale: Float = 1f, transparent: Boolean = false): Bitmap {
        val w = (width.coerceAtLeast(1) * scale).toInt().coerceAtLeast(1)
        val h = (height.coerceAtLeast(1) * scale).toInt().coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        renderAt(Long.MAX_VALUE, bmp, transparent)
        return bmp
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val ratio = aspectRatio
        val maxW = MeasureSpec.getSize(widthMeasureSpec)
        val maxH = MeasureSpec.getSize(heightMeasureSpec)
        if (ratio <= 0f || maxW <= 0 || maxH <= 0) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            return
        }
        var w = maxW.toFloat()
        var h = w / ratio
        if (h > maxH) {
            h = maxH.toFloat()
            w = h * ratio
        }
        setMeasuredDimension(w.toInt().coerceAtLeast(1), h.toInt().coerceAtLeast(1))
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

    private fun rescaleContent(sx: Float, sy: Float) {
        // میانگین هندسی: با بسته و باز شدن پنل‌ها اندازه‌ها دقیقاً به حالت اول برمی‌گردند
        val sm = kotlin.math.sqrt(sx * sy)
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
        for (obj in textObjects) { obj.x *= sx; obj.y *= sy; obj.scale *= sm }
        for (s in shapes) { s.x1 *= sx; s.x2 *= sx; s.y1 *= sy; s.y2 *= sy; s.strokeWidth *= sm }
        guides.x = guides.x?.times(sx)
        guides.y = guides.y?.times(sy)
        gridSizePx *= sm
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
        drawScene(canvas, width, height, playbackCutoff, false, overlays = true)
        drawShapePreview(canvas)
    }

    /** خط/مستطیل/بیضی/پیکان در حال کشیدن را نشان می‌دهد تا کاربر بداند چه می‌کشد. */
    private fun drawShapePreview(canvas: Canvas) {
        if (!shapeDragging) return
        val type = when (tool) {
            Tool.LINE -> FreeDesignShapeType.LINE
            Tool.RECTANGLE -> FreeDesignShapeType.RECTANGLE
            Tool.OVAL -> FreeDesignShapeType.OVAL
            Tool.ARROW -> FreeDesignShapeType.ARROW
            else -> return
        }
        val color = if (useDefaultPenStyle) FreeDesignColors.defaultFor(pen).firstColor() else penStyle.firstColor()
        val tmp = FreeDesignShape(
            -1L, type, shapeStartX, shapeStartY, shapeCurX, shapeCurY,
            color, penSize, (penAlpha * 0.7f).toInt().coerceIn(40, 255), activeLayerId
        )
        drawShapes(canvas, width, height, listOf(tmp))
    }

    private fun drawScene(canvas: Canvas, w: Int, h: Int, cutoff: Long?, transparent: Boolean, overlays: Boolean = false) {
        if (!transparent) {
            canvas.drawColor(Color.WHITE)
            drawBackground(canvas, w, h)
        }
        fillBitmap?.let { fb ->
            if (!fb.isRecycled) canvas.drawBitmap(fb, null, RectF(0f, 0f, w.toFloat(), h.toFloat()), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        }
        // ساعت افکت‌های متن: زنده (حلقه‌ای) در ویرایشگر، خطی در پخش/خروجی، ثابت در تصویر نهایی
        val fxLive = cutoff == null && liveTextFx && hasMotionText()
        val fxTime = when {
            cutoff == null -> if (fxLive) SystemClock.uptimeMillis() - fxStartMs else TextFxStatic.REST
            cutoff == Long.MAX_VALUE -> TextFxStatic.REST
            else -> cutoff ?: 0L
        }
        val fxLoop = cutoff == null
        if (scriptMode && letters.isNotEmpty() && isLayerVisible(1)) drawLetters(canvas, w, h, fxTime, fxLoop)
        drawAdvancedTexts(canvas, w, h, overlays, fxTime, fxLoop)
        if (fxLive) postInvalidateDelayed(33L)
        drawShapes(canvas, w, h)
        if (overlays) drawGuides(canvas, w, h)

        val layer = canvas.saveLayer(0f, 0f, w.toFloat(), h.toFloat(), null)
        if (cutoff == null) {
            val animatedStrokes = strokes.filter { it.penId.startsWith("anim_") && isLayerVisible(it.layerId) }
            if (animatedStrokes.isNotEmpty()) {
                for (s in strokes) if (isLayerVisible(s.layerId)) drawStroke(canvas, s, null)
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
                for (s in dragSet) if (isLayerVisible(s.layerId)) drawStroke(canvas, s, null)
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
            p.alpha = (Color.alpha(bs.color) * bgAlpha / 255)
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

    private val letterLock = Any()
    private var letterCacheKey: String? = null
    private var letterCacheLines: List<StaticLayout> = emptyList()

    private fun shapedText(): String {
        val raw = letters.joinToString("").replace("\u202E", "").replace("\u202C", "")
        return if (rtlLetters) BookPahlavi.forInsert(raw) else raw
    }

    private fun uiScale(): Float = resources.displayMetrics.density * 2.4f

    /**
     * رنگین‌کمان، چندرنگی و تصادفی برای حروف: هر نویسه رنگ خودش را می‌گیرد.
     * نشانه‌های ترکیبی (اعراب و ...) و نویسه‌های بعدی جانشین همرنگ نویسهٔ پایه می‌مانند
     * و فاصله‌ها شمرده نمی‌شوند؛ شمارش از ابتدای کل متن ادامه دارد تا خطوط جدید هم هماهنگ باشند.
     */
    private fun applyLetterStyleSpans(styled: android.text.SpannableStringBuilder, fullText: String, lineStart: Int, alpha: Int) {
        val st = letterStyle
        if (st.isSolid() || styled.isEmpty()) return
        var index = 0
        run {
            var k = 0
            while (k < lineStart && k < fullText.length) {
                val cp = fullText.codePointAt(k)
                if (!Character.isWhitespace(cp) && !isMarkCodePoint(cp)) index++
                k += Character.charCount(cp)
            }
        }
        val step = when (st.kind) {
            PenColorStyle.Kind.RAINBOW -> 58f
            PenColorStyle.Kind.PALETTE -> 120f
            else -> 14f
        }
        var i = 0
        var spanStart = -1
        var spanColor = 0
        fun flush(end: Int) {
            if (spanStart >= 0 && end > spanStart) {
                styled.setSpan(
                    android.text.style.ForegroundColorSpan(
                        (spanColor and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)
                    ),
                    spanStart, end, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
            spanStart = -1
        }
        while (i < styled.length) {
            val cp = Character.codePointAt(styled, i)
            val n = Character.charCount(cp)
            if (Character.isWhitespace(cp)) {
                flush(i)
            } else if (isMarkCodePoint(cp) && spanStart >= 0) {
                // همرنگ نویسهٔ پایه
            } else {
                flush(i)
                spanStart = i
                spanColor = st.colorAt(index * step)
                index++
            }
            i += n
        }
        flush(styled.length)
    }

    private fun isMarkCodePoint(cp: Int): Boolean {
        val t = Character.getType(cp)
        return t == Character.NON_SPACING_MARK.toInt() ||
            t == Character.COMBINING_SPACING_MARK.toInt() ||
            t == Character.ENCLOSING_MARK.toInt() ||
            cp == 0x200D || cp == 0x200C || (cp in 0xFE00..0xFE0F) || cp == 0x202E || cp == 0x202C
    }

    private fun buildLines(text: String, size: Float, outline: Boolean = false): List<StaticLayout> {
        val scale = uiScale()
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = letterTypeface
            color = if (outline) textSettings.outlineColor else letterColor
            alpha = letterAlpha
            textSize = size
            letterSpacing = letterGap + textSettings.letterSpacing + (if (outline) 0f else TextFxStatic.extraLetterSpacing(letterFx))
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
        var consumed = 0
        return text.split('\n').map { raw ->
            val lineStartOffset = consumed
            consumed += raw.length + 1
            val line = if (raw.isEmpty()) " " else raw
            val styled = android.text.SpannableStringBuilder(line)
            val st = if (outline) textSettings.copy(colorEffect = 0, highlight = false, decoration = 0, textAlpha = 100) else textSettings
            TextSettingsApplier.applySpansTo(
                styled, st, if (outline) 255 else letterAlpha,
                scale, size * line.length * 0.6f, size * 1.4f
            )
            if (!outline) applyLetterStyleSpans(styled, text, lineStartOffset, letterAlpha)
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
        val key = "$text|$size|$letterGap|$rtlLetters|${System.identityHashCode(letterTypeface)}|$letterAlpha|${textSettings.hashCode()}|${letterFx.name}"
        if (outlineCacheKey != key) {
            outlineCacheLines = buildLines(text, size, outline = true)
            outlineCacheKey = key
        }
        return outlineCacheLines
    }

    private fun lineWidth(l: StaticLayout): Float = (l.getLineRight(0) - l.getLineLeft(0)).coerceAtLeast(0f)

    private fun drawLetters(canvas: Canvas, w: Int, h: Int, fxTime: Long = TextFxStatic.REST, fxLoop: Boolean = true) {
        if (letters.isEmpty()) return
        synchronized(letterLock) {
            val text = shapedText()
            if (text.isBlank()) return
            val maxW = w * 0.94f
            val maxH = h * 0.9f

            fun key(size: Float) =
                "$text|$size|$letterGap|$rtlLetters|${System.identityHashCode(letterTypeface)}|$letterStyle|$letterAlpha|${textSettings.hashCode()}|${letterFx.name}"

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
                outlines?.getOrNull(i)?.draw(canvas)
                TextFxStatic.draw(canvas, ln, letterFx, letterColor, size, i, fxTime, fxLoop)
                canvas.restore()
                y += ln.height + gapPx
            }
        }
    }

    private fun drawAdvancedTexts(
        canvas: Canvas, w: Int, h: Int, overlays: Boolean = false,
        fxTime: Long = TextFxStatic.REST, fxLoop: Boolean = true
    ) {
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
                drawCurvedText(canvas, obj, size, ow, oc, scale, overlays, fxTime, fxLoop)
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
                TextFxStatic.draw(canvas, layout, TextEffectCatalog.fromName(obj.fxName), obj.color, size, obj.id.toInt(), fxTime, fxLoop)
                canvas.restore()
                if (overlays && selectedTextId == obj.id) {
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

    private fun drawCurvedText(
        canvas: Canvas, obj: FreeDesignTextObject,
        size: Float, ow: Float, oc: Int, scale: Float, overlays: Boolean = false,
        fxTime: Long = TextFxStatic.REST, fxLoop: Boolean = true
    ) {
        val text = obj.text
        if (text.isEmpty()) return
        val curveFx = TextEffectCatalog.fromName(obj.fxName)
        // متن منحنی: حرکت کلی (شفافیت، مقیاس، جابه‌جایی، چرخش) روی کل متن
        val motion = FloatArray(6)
        val curveLive = fxTime >= 0L && TextFxMotion.isMotion(curveFx)
        if (curveLive) {
            val kp = TextFxMotion.progress(curveFx, fxTime, fxLoop)
            TextFxMotion.transform(curveFx, kp, obj.id.toInt(), fxTime, size * 1.1f, size / 18f, motion)
        } else {
            motion[0] = 1f; motion[1] = 1f; motion[2] = 1f
        }
        val motionAlpha = motion[0].coerceIn(0f, 1f)
        if (motionAlpha <= 0f) return
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = letterTypeface
            color = obj.color
            alpha = obj.alpha
            textSize = size
            textAlign = Paint.Align.CENTER
            // متن منحنی: افکت‌های رنگی/درخششی روی هر حرف (افکت‌های چندلایه فقط روی متن صاف کامل‌اند)
            when (curveFx) {
                SubtitleEffect.NONE -> {}
                SubtitleEffect.BLOOD_DRIP -> color = android.graphics.Color.rgb(200, 20, 20)
                SubtitleEffect.FIRE -> color = android.graphics.Color.rgb(255, 140, 0)
                SubtitleEffect.ICE_FROST -> color = android.graphics.Color.rgb(190, 235, 255)
                SubtitleEffect.GOLD_SHINE -> color = android.graphics.Color.rgb(212, 175, 55)
                else -> setShadowLayer(size * 0.22f, 0f, 0f, (obj.color and 0xFFFFFF) or 0xAA000000.toInt())
            }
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
        canvas.translate(obj.x + motion[3], obj.y + motion[4])
        canvas.rotate(obj.rotation + motion[5])
        canvas.scale(motion[1], motion[2])
        tp.alpha = (tp.alpha * motionAlpha).toInt().coerceIn(0, 255)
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
                    alpha = (android.graphics.Color.alpha(oc) * motionAlpha).toInt().coerceIn(0, 255)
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
        if (overlays && selectedTextId == obj.id) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = 2f; color = 0x8842A5F5.toInt()
            }
            val r = radius * 0.35f + size
            canvas.drawCircle(obj.x, obj.y, r, p)
        }
    }

    private fun drawShapes(canvas: Canvas, w: Int, h: Int, list: List<FreeDesignShape> = shapes) {
        for (s in list) {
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
            for (s in strokes) if (isLayerVisible(s.layerId) && s !in dragSet) drawStroke(cacheCanvas!!, s, null)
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

        val animationTime = cutoff ?: SystemClock.uptimeMillis()

        if (isAnimated && cutoff != Long.MAX_VALUE) {
            val mode = animMode
            val duration = animDurationMs
            val endTimeline = if (cutoff == null) stroke.endTime
                else (norm[stroke] ?: 0L) + (stroke.endTime - stroke.startTime)
            val age = (animationTime - endTimeline).coerceAtLeast(0L)
            // هر ضربه فاز پالس مخصوص خودش را دارد تا همه با هم چشمک نزنند
            val phase = (animationTime + (stroke.seed and 1023) * 7L).toDouble()
            when (mode) {
                "fade" -> {
                    if (age >= duration) return
                    drawAlpha = (stroke.alpha * (1f - age.toFloat() / duration).coerceIn(0f, 1f)).toInt()
                }
                "stop" -> {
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
                        val pulse = if (strokePen.kind in PULSY_KINDS) {
                            0.62f + 0.38f * kotlin.math.abs(kotlin.math.sin(phase / 145.0)).toFloat()
                        } else {
                            0.88f + 0.12f * kotlin.math.abs(kotlin.math.sin(phase / 200.0)).toFloat()
                        }
                        drawAlpha = (stroke.alpha * pulse).toInt()
                    }
                }
                else -> {
                    if (strokePen.kind in PULSY_KINDS) {
                        val pulse = 0.72f + 0.28f * kotlin.math.abs(kotlin.math.sin(phase / 165.0)).toFloat()
                        drawAlpha = (stroke.alpha * pulse).toInt()
                    } else {
                        drawAlpha = stroke.alpha
                    }
                }
            }
        }

        // ساعت انیمیشن: در حالت «توقف» پس از پایان مدت یخ می‌زند؛ برای قلم ثابت منفی (غیرفعال) است
        var clockTime = -1L
        val drawSeed = if (isAnimated) {
            val endTimeline = if (cutoff == null) stroke.endTime
                else (norm[stroke] ?: 0L) + (stroke.endTime - stroke.startTime)
            clockTime = if (animMode == "stop") minOf(animationTime, endTimeline + animDurationMs) else animationTime
            // قلم‌های آرام کندتر و پرانرژی تندتر تازه می‌شوند؛ قلم‌های زمان‌محور دانهٔ ثابت دارند
            stroke.seed xor (clockTime / FreeDesignPens.animSeedStep(strokePen)).toInt()
        } else stroke.seed

        FreeDesignPens.animClockMs = clockTime
        try {
            FreeDesignPens.drawStyled(
                canvas, pts, strokePen, stroke.style,
                stroke.size, drawAlpha.coerceIn(0, 255),
                Random(drawSeed)
            )
        } finally {
            FreeDesignPens.animClockMs = -1L
        }
    }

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

        if (event.pointerCount >= 2 && selectedTextId != null && tool == Tool.SELECT_TEXT) {
            val x1 = event.getX(0); val y1 = event.getY(0)
            val x2 = event.getX(1); val y2 = event.getY(1)
            val dist = hypot((x2-x1).toDouble(), (y2-y1).toDouble()).toFloat().coerceAtLeast(1f)
            val angle = Math.toDegrees(atan2((y2-y1).toDouble(), (x2-x1).toDouble())).toFloat()
            val cx = (x1+x2)/2f; val cy = (y1+y2)/2f
            val obj = textObjects.firstOrNull { it.id == selectedTextId } ?: return true
            if (event.actionMasked == MotionEvent.ACTION_POINTER_DOWN) {
                if (!obj.locked && !isLayerLocked(obj.layerId)) pushObjectHistory()
                draggingLetters = false
                gestureInitialDistance = dist; gestureInitialAngle = angle
                gestureInitialScale = obj.scale; gestureInitialRotation = obj.rotation
                gestureInitialX = obj.x; gestureInitialY = obj.y
                gestureInitialCenter.set(cx, cy); lastGestureCenter.set(cx, cy)
            } else if (gestureInitialDistance > 0f && !obj.locked && !isLayerLocked(obj.layerId)) {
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
                        tool = Tool.DRAW
                        onToolChanged?.invoke()
                        return true
                    }
                    Tool.FILL -> {
                        val c = if (useDefaultPenStyle) FreeDesignColors.defaultFor(pen).firstColor() else penStyle.firstColor()
                        fillRegionAt(x0, y0, c); return true
                    }
                    Tool.MOVE_DRAWING -> {
                        beginDrawingDrag(x0, y0)
                        invalidate(); return true
                    }
                    Tool.SELECT_TEXT -> {
                        val hit = hitText(x0, y0)
                        tapWasSelected = hit != null && hit.id == selectedTextId
                        tapHitId = hit?.id
                        tapMoved = false
                        tapDownX = x0; tapDownY = y0
                        selectedTextId = hit?.id
                        if (hit != null) {
                            if (!hit.locked && !isLayerLocked(hit.layerId)) {
                                dragNeedsHistory = true
                                draggingLetters = true; dragLastX = x0; dragLastY = y0
                            }
                        } else if (scriptMode && letters.isNotEmpty() && !isLayerLocked(1)) {
                            dragNeedsHistory = true
                            draggingLetters = true; dragLastX = x0; dragLastY = y0
                        }
                        invalidate(); return true
                    }
                    Tool.LINE, Tool.RECTANGLE, Tool.OVAL, Tool.ARROW -> {
                        if (isLayerLocked(activeLayerId)) return true
                        shapeStartX = x; shapeStartY = y
                        shapeCurX = x; shapeCurY = y
                        shapeDragging = true
                        return true
                    }
                    else -> {
                        if (tool == Tool.MOVE_LETTERS && scriptMode) {
                            if (!isLayerLocked(1)) {
                                dragNeedsHistory = true
                                draggingLetters = true; dragLastX = x0; dragLastY = y0
                            }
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
                if (draggingDrawing) {
                    dragDrawingTo(x0, y0)
                    return true
                }
                if (tool == Tool.SELECT_TEXT && !tapMoved &&
                    hypot((x0 - tapDownX).toDouble(), (y0 - tapDownY).toDouble()) > 12.0 * resources.displayMetrics.density
                ) tapMoved = true
                if (draggingLetters) {
                    if (dragNeedsHistory && (abs(x0 - dragLastX) > 0.5f || abs(y0 - dragLastY) > 0.5f)) {
                        pushObjectHistory()
                        dragNeedsHistory = false
                    }
                    val obj = textObjects.firstOrNull { it.id == selectedTextId }
                    if (tool == Tool.SELECT_TEXT && obj != null) {
                        obj.x += x0 - dragLastX; obj.y += y0 - dragLastY
                    } else {
                        letterOffsetX += x0 - dragLastX; letterOffsetY += y0 - dragLastY
                    }
                    dragLastX = x0; dragLastY = y0; invalidate(); return true
                }
                if (tool == Tool.LINE || tool == Tool.RECTANGLE || tool == Tool.OVAL || tool == Tool.ARROW) {
                    if (shapeDragging) {
                        shapeCurX = snapPoint(x0, guides.x); shapeCurY = snapPoint(y0, guides.y)
                    }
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
                parent?.requestDisallowInterceptTouchEvent(false)
                if (draggingDrawing) endDrawingDrag()
                tapHitId = null
                draggingLetters = false
                shapeDragging = false
                live.clear()
                gestureInitialDistance = 0f
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                if (draggingDrawing) {
                    endDrawingDrag()
                    return true
                }
                val tappedId = tapHitId
                tapHitId = null
                if (tool == Tool.SELECT_TEXT && tappedId != null && tapWasSelected && !tapMoved) {
                    textObjects.firstOrNull { it.id == tappedId }?.let { onTextTapped?.invoke(it) }
                }
                if (draggingLetters) {
                    draggingLetters = false; dragNeedsHistory = false; onLettersMoved?.invoke()
                } else if (tool == Tool.LINE || tool == Tool.RECTANGLE || tool == Tool.OVAL || tool == Tool.ARROW) {
                    val wasDragging = shapeDragging
                    shapeDragging = false
                    val x = snapPoint(x0, guides.x); val y = snapPoint(y0, guides.y)
                    if (wasDragging && (abs(x-shapeStartX) > 2f || abs(y-shapeStartY) > 2f))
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
                    undoKinds.add('S')
                    objectRedo.clear()
                    redoKinds.clear()
                    live.clear(); timelineDirty = true; onStrokesChanged?.invoke()
                }
                invalidate(); return true
            }
        }
        return super.onTouchEvent(event)
    }
}
