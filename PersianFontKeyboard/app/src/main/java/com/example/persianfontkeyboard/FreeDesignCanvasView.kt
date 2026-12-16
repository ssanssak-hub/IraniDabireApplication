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

    enum class Tool { DRAW, MOVE_LETTERS, SELECT_TEXT, MOVE_DRAWING, LINE, RECTANGLE, OVAL, ARROW, EYEDROPPER, FILL, SHAPE, CUT, JOIN, ROTATE_3D }
    enum class Symmetry { OFF, HORIZONTAL, VERTICAL, QUAD }

    var tool: Tool = Tool.DRAW

    /** شکلِ انتخاب‌شده وقتی ابزار SHAPE فعال است (مثلث، ستاره، سهمی و...). */
    var shapeType: FreeDesignShapeType = FreeDesignShapeType.TRIANGLE

    /** اگر true باشد شکل/خطِ بعدی که کشیده می‌شود سه‌بعدی است (خط، مستطیل، بیضی، پیکان و همهٔ شکل‌های SHAPE). */
    var shape3d: Boolean = false

    /** پیام کوتاه برای کاربر (از ابزار برش و اتصال). */
    var onMessage: ((String) -> Unit)? = null

    private fun isShapeTool(): Boolean =
        tool == Tool.LINE || tool == Tool.RECTANGLE || tool == Tool.OVAL || tool == Tool.ARROW || tool == Tool.SHAPE

    private fun activeShapeType(): FreeDesignShapeType = when (tool) {
        Tool.LINE -> FreeDesignShapeType.LINE
        Tool.RECTANGLE -> FreeDesignShapeType.RECTANGLE
        Tool.OVAL -> FreeDesignShapeType.OVAL
        Tool.ARROW -> FreeDesignShapeType.ARROW
        else -> shapeType
    }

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

    /** متریال: روشن = ضربه‌های تازه با متریال انتخابی کشیده می‌شوند؛ خاموش = تنظیمات رنگ فعلی قلم. */
    var materialEnabled: Boolean = false
    var materialSpec: MaterialSpec? = null

    /** سه‌بعدی‌سازی: روشن = ضربه‌های تازه با برجستگی/ضخامت کشیده می‌شوند و مثل ورق چرخش‌پذیرند؛ خاموش = حالت عادی. */
    var reliefEnabled: Boolean = false
    var reliefSpec: ReliefSpec? = null

    /** هنگام چرخاندن با لمس، برای روانی با کیفیت پایین‌تر رسم می‌شود. */
    private var rotatingNow = false

    /** سه‌بعدی‌سازی را روی همهٔ ضربه‌های موجود می‌گذارد ([spec] = null یعنی برداشتن). */
    fun applyReliefToAll(spec: ReliefSpec?) {
        for (s in strokes) {
            if (FreeDesignPens.byId(s.penId).kind == PenKind.ERASER) continue
            s.relief = spec
        }
        cacheDirty = true
        onStrokesChanged?.invoke()
        invalidate()
    }

    /** چرخش پیش‌فرضِ قلم‌های سه‌بعدیِ تازه (ماتریس ۳×۳)؛ با چرخاندنِ «همه» ست می‌شود. */
    var rot3dDefault: FloatArray? = null

    var useDefaultPenStyle: Boolean = true
    var penStyle: PenColorStyle = PenColorStyle.solid(Color.RED)
    var penSize: Float = 18f
    var penAlpha: Int = 255
    var symmetry: Symmetry = Symmetry.OFF

    val layers = ArrayList<FreeDesignLayer>().apply {
        add(FreeDesignLayer(0, AppLang.t("نقاشی", "Drawing")))
        add(FreeDesignLayer(1, AppLang.t("متن", "Text")))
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

    // ---------- صدای قلم‌ها (کلید = شناسهٔ انگشت)؛ کانواس‌های بدون‌نمایش این‌ها را نمی‌گذارند ----------
    var onPenSoundStart: ((key: Int, penId: String) -> Unit)? = null
    var onPenSoundMove: ((key: Int, speedDpPerSec: Float, pressure: Float) -> Unit)? = null
    /** صدای مخصوص هر لایه: شناسهٔ لایه ← شناسهٔ قلمی که صدایش پخش شود (جای صدای خودِ قلم). */
    val layerSounds = HashMap<Int, String>()

    /** Per-layer shift (ms) of the layer's sounds on the timeline. */
    val layerSoundOffset = HashMap<Int, Long>()
    var onPenSoundEnd: ((key: Int) -> Unit)? = null
    var onPenSoundCancel: (() -> Unit)? = null
    private class SoundTrack(var x: Float, var y: Float, var t: Long)
    private val soundTracks = HashMap<Int, SoundTrack>()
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
    private var drawDragTexts: List<FreeDesignTextObject> = emptyList()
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
        val hitT = if (hitS == null && hitSh == null) hitText(x, y)?.takeIf { it.link != 0 && !it.locked } else null
        val moveStrokes: List<DesignStroke>
        val moveShapes: List<FreeDesignShape>
        var moveTexts: List<FreeDesignTextObject> = emptyList()
        val grp = hitS?.link ?: hitSh?.link ?: hitT?.link ?: 0
        if (grp != 0) {
            // قطعه‌های متصل (حتی با قلم‌های مختلف) با هم حرکت می‌کنند
            moveStrokes = strokes.filter { it.link == grp && isLayerVisible(it.layerId) && !isLayerLocked(it.layerId) }
            moveShapes = shapes.filter { it.link == grp && it.visible && !it.locked && isLayerVisible(it.layerId) && !isLayerLocked(it.layerId) }
            moveTexts = textObjects.filter { it.link == grp && !it.locked && isLayerVisible(it.layerId) && !isLayerLocked(it.layerId) }
        } else if (hitS != null) {
            moveStrokes = listOf(hitS); moveShapes = emptyList()
        } else if (hitSh != null) {
            moveStrokes = emptyList(); moveShapes = listOf(hitSh)
        } else {
            moveStrokes = strokes.filter { isLayerVisible(it.layerId) && !isLayerLocked(it.layerId) }
            moveShapes = shapes.filter { it.visible && !it.locked && isLayerVisible(it.layerId) && !isLayerLocked(it.layerId) }
        }
        if (moveStrokes.isEmpty() && moveShapes.isEmpty() && moveTexts.isEmpty()) return
        drawDragStrokes = moveStrokes
        drawDragShapes = moveShapes
        drawDragTexts = moveTexts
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
        for (tx in drawDragTexts) { tx.x += dx; tx.y += dy }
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
        drawDragTexts = emptyList()
        cacheDirty = true
        invalidate()
        if (moved) onStrokesChanged?.invoke()
    }


    // ======================= برش و اتصال قطعه‌های قلم =======================

    /** عکس لحظه‌ای از ساختار ضربه‌ها (برای واگرد برش/اتصال): ضربه، نقطه‌هایش و شناسهٔ اتصالش. */
    private class StructSnap(val items: List<Triple<DesignStroke, List<StrokePoint>, Int>>)
    private val structUndo = ArrayList<StructSnap>()
    private val structRedo = ArrayList<StructSnap>()

    private fun snapStruct() = StructSnap(strokes.map { Triple(it, it.points.toList(), it.link) })

    private fun pushStruct() {
        structUndo.add(snapStruct())
        undoKinds.add('C')
        if (structUndo.size > 20) {
            structUndo.removeAt(0)
            val first = undoKinds.indexOf('C')
            if (first >= 0) undoKinds.removeAt(first)
        }
        structRedo.clear()
        objectRedo.clear()
        redo.clear()
        redoKinds.clear()
    }

    private fun restoreStruct(snap: StructSnap) {
        strokes.clear()
        for ((st, pts, lk) in snap.items) {
            st.points.clear(); st.points.addAll(pts); st.link = lk
            strokes.add(st)
        }
        joinFirst = null
        markInkChanged()
    }

    private var cutDragging = false
    private var cutStartX = 0f
    private var cutStartY = 0f
    private var cutCurX = 0f
    private var cutCurY = 0f

    /** اتصال: اگر true باشد لمس یک قطعه، آن را از گروه متصل جدا می‌کند. */
    var joinUnlinkMode: Boolean = false
    private var joinFirst: Any? = null
    private var joinMarkX = 0f
    private var joinMarkY = 0f

    fun resetJoinSelection() { joinFirst = null; invalidate() }

    private fun pathLen(pts: List<StrokePoint>): Float {
        var d = 0f
        for (i in 1 until pts.size) d += hypot((pts[i].x - pts[i - 1].x).toDouble(), (pts[i].y - pts[i - 1].y).toDouble()).toFloat()
        return d
    }

    /** نقطهٔ برخورد پارهٔ برش A→B با پارهٔ C→D؛ مقدار برگشتی جای برخورد روی C→D است (۰ تا ۱) یا null. */
    private fun segCross(ax: Float, ay: Float, bx: Float, by: Float, cx: Float, cy: Float, dx: Float, dy: Float): Float? {
        val r1x = bx - ax; val r1y = by - ay
        val r2x = dx - cx; val r2y = dy - cy
        val den = r1x * r2y - r1y * r2x
        if (abs(den) < 1e-6f) return null
        val t = ((cx - ax) * r2y - (cy - ay) * r2x) / den
        val u = ((cx - ax) * r1y - (cy - ay) * r1x) / den
        return if (t in 0f..1f && u in 0f..1f) u else null
    }

    /** یک قطعه از ضربهٔ اصلی می‌سازد؛ قلم، رنگ، اندازه، شفافیت، دانه و لایه عیناً حفظ می‌شود. */
    private fun makePiece(src: DesignStroke, pts: MutableList<StrokePoint>, startDist: Float): DesignStroke? {
        if (pts.size < 2 || pathLen(pts) < 1.5f) return null
        // فاز رنگ: رنگین‌کمان و پالت از همان جای اصلی ادامه پیدا می‌کنند، نه از اول
        val style = src.style.copy(phase = src.style.phase + startDist)
        return DesignStroke(
            points = pts, penId = src.penId, color = src.color, size = src.size, alpha = src.alpha,
            seed = src.seed, startTime = pts.first().t, group = src.group, layerId = src.layerId,
            style = style, link = src.link, material = src.material
        ).also {
            it.rot3d = src.rot3d?.copyOf(); it.relief = src.relief
            it.soundOffsetMs = src.soundOffsetMs; it.soundMuted = src.soundMuted
        }
    }

    private fun splitStroke(s: DesignStroke, cuts: List<Pair<Int, Float>>): List<DesignStroke> {
        val pts = s.points
        val sorted = cuts.sortedWith(compareBy({ it.first }, { it.second }))
        val out = ArrayList<DesignStroke>()
        var cur = mutableListOf(pts[0])
        var dist = 0f
        var pieceStart = 0f
        var ci = 0
        for (i in 1 until pts.size) {
            val a = pts[i - 1]; val b = pts[i]
            val segLen = hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble()).toFloat()
            while (ci < sorted.size && sorted[ci].first == i) {
                val u = sorted[ci].second
                val q = StrokePoint(a.x + (b.x - a.x) * u, a.y + (b.y - a.y) * u, a.t + ((b.t - a.t) * u).toLong(), a.pressure, a.tilt, a.orient)
                cur.add(q)
                makePiece(s, cur, pieceStart)?.let { out.add(it) }
                pieceStart = dist + segLen * u
                cur = mutableListOf(q)
                ci++
            }
            dist += segLen
            cur.add(b)
        }
        makePiece(s, cur, pieceStart)?.let { out.add(it) }
        return out
    }

    private fun applySplits(targets: List<Pair<DesignStroke, List<Pair<Int, Float>>>>): Int {
        if (targets.isEmpty()) return 0
        pushStruct()
        var total = 0
        for ((s, cuts) in targets) {
            val idx = strokes.indexOfFirst { it === s }
            if (idx < 0) continue
            val pieces = splitStroke(s, cuts)
            if (pieces.size < 2) continue
            strokes.removeAt(idx)
            strokes.addAll(idx, pieces)
            total += pieces.size - 1
        }
        if (total == 0) {
            // هیچ برشی انجام نشد؛ ورودی تاریخچه‌ای که ساخته شد برداشته می‌شود
            if (structUndo.isNotEmpty()) structUndo.removeAt(structUndo.lastIndex)
            val i = undoKinds.lastIndexOf('C')
            if (i >= 0) undoKinds.removeAt(i)
        } else markInkChanged()
        return total
    }

    /** با خط برش (کشیدن انگشت) همهٔ ضربه‌هایی را که خط از رویشان رد می‌شود می‌برد. */
    fun cutAlongLine(ax: Float, ay: Float, bx: Float, by: Float): Int {
        val targets = ArrayList<Pair<DesignStroke, List<Pair<Int, Float>>>>()
        for (s in strokes) {
            if (!isLayerVisible(s.layerId) || isLayerLocked(s.layerId)) continue
            val cuts = ArrayList<Pair<Int, Float>>()
            for (i in 1 until s.points.size) {
                val c = s.points[i - 1]; val d = s.points[i]
                segCross(ax, ay, bx, by, c.x, c.y, d.x, d.y)?.let { cuts.add(i to it) }
            }
            if (cuts.isNotEmpty()) targets.add(s to cuts)
        }
        return applySplits(targets)
    }

    /** با یک لمس، ضربهٔ زیر انگشت را در همان نقطه می‌برد. */
    fun cutAtPoint(x: Float, y: Float): Int {
        val s = hitStroke(x, y) ?: return 0
        val pts = s.points
        var bestD = Float.MAX_VALUE; var bestSeg = 1; var bestU = 0f
        for (i in 1 until pts.size) {
            val ax = pts[i - 1].x; val ay = pts[i - 1].y
            val vx = pts[i].x - ax; val vy = pts[i].y - ay
            val l2 = vx * vx + vy * vy
            val u = if (l2 < 1e-6f) 0f else (((x - ax) * vx + (y - ay) * vy) / l2).coerceIn(0f, 1f)
            val d = hypot((x - (ax + u * vx)).toDouble(), (y - (ay + u * vy)).toDouble()).toFloat()
            if (d < bestD) { bestD = d; bestSeg = i; bestU = u }
        }
        return applySplits(listOf(s to listOf(bestSeg to bestU)))
    }

    private fun finishCut(x: Float, y: Float) {
        val moved = hypot((x - cutStartX).toDouble(), (y - cutStartY).toDouble()) > 14.0 * resources.displayMetrics.density
        val n = if (moved) cutAlongLine(cutStartX, cutStartY, x, y) else cutAtPoint(x, y)
        onMessage?.invoke(
            if (n > 0) AppLang.t("برش انجام شد ($n)؛ با «جابه‌جایی نقاشی» هر قطعه را جدا کنید", "Cut done ($n); separate each piece with “Move drawing”")
            else AppLang.t("برشی انجام نشد؛ خط برش باید از روی یک قلم رد شود", "Nothing was cut; the cut line must cross a pen stroke")
        )
        invalidate()
    }

    // ---------- اتصال ----------

    private fun linkOf(o: Any): Int = when (o) {
        is DesignStroke -> o.link
        is FreeDesignShape -> o.link
        is FreeDesignTextObject -> o.link
        else -> 0
    }

    private fun setLink(o: Any, id: Int) {
        when (o) {
            is DesignStroke -> o.link = id
            is FreeDesignShape -> o.link = id
            is FreeDesignTextObject -> o.link = id
        }
    }

    private fun membersOf(o: Any): List<Any> {
        val g = linkOf(o)
        if (g == 0) return listOf(o)
        val list = ArrayList<Any>()
        list.addAll(strokes.filter { it.link == g })
        list.addAll(shapes.filter { it.link == g })
        list.addAll(textObjects.filter { it.link == g })
        return if (list.isEmpty()) listOf(o) else list
    }

    private fun nextLinkId(): Int {
        var m = 0
        for (s in strokes) m = max(m, s.link)
        for (s in shapes) m = max(m, s.link)
        for (t in textObjects) m = max(m, t.link)
        return m + 1
    }

    private fun hitItem(x: Float, y: Float): Any? =
        hitStroke(x, y) ?: hitShape(x, y) ?: hitText(x, y)?.takeIf { !it.locked && !isLayerLocked(it.layerId) }

    /** نقاط اتصال یک قطعه: دو سر ضربه، دو سر خط، یا لبه‌ها/گوشه‌ها/مرکز شکل و مرکز متن. */
    private fun anchorsOf(o: Any): List<PointF> = when (o) {
        is DesignStroke -> listOf(PointF(o.points.first().x, o.points.first().y), PointF(o.points.last().x, o.points.last().y))
        is FreeDesignShape -> {
            if (o.type == FreeDesignShapeType.LINE || o.type == FreeDesignShapeType.ARROW || o.type == FreeDesignShapeType.DOUBLE_ARROW)
                listOf(PointF(o.x1, o.y1), PointF(o.x2, o.y2))
            else {
                val l = min(o.x1, o.x2); val r = max(o.x1, o.x2)
                val t = min(o.y1, o.y2); val b = max(o.y1, o.y2)
                val cx = (l + r) / 2f; val cy = (t + b) / 2f
                listOf(PointF(l, t), PointF(r, t), PointF(l, b), PointF(r, b),
                    PointF(cx, t), PointF(cx, b), PointF(l, cy), PointF(r, cy), PointF(cx, cy))
            }
        }
        is FreeDesignTextObject -> listOf(PointF(o.x, o.y))
        else -> emptyList()
    }

    private fun translateItem(o: Any, dx: Float, dy: Float) {
        when (o) {
            is DesignStroke -> {
                val moved = o.points.map { it.copy(x = it.x + dx, y = it.y + dy) }
                o.points.clear(); o.points.addAll(moved)
            }
            is FreeDesignShape -> { o.x1 += dx; o.y1 += dy; o.x2 += dx; o.y2 += dy }
            is FreeDesignTextObject -> { o.x += dx; o.y += dy }
        }
    }

    private fun sameLook(a: DesignStroke, b: DesignStroke): Boolean =
        a.penId == b.penId && a.size == b.size && a.alpha == b.alpha && a.layerId == b.layerId &&
            a.style.kind == b.style.kind && a.style.color == b.style.color && a.style.palette == b.style.palette &&
            a.material == b.material && a.relief == b.relief

    private fun reversedRebased(pts: List<StrokePoint>): List<StrokePoint> {
        val t0 = pts.first().t
        val tl = pts.last().t
        return pts.asReversed().map { it.copy(t = t0 + (tl - it.t)) }
    }

    private fun joinTap(x: Float, y: Float) {
        val hit = hitItem(x, y)
        if (joinUnlinkMode) {
            if (hit == null) { onMessage?.invoke(AppLang.t("روی یک قطعهٔ متصل بزنید", "Tap a joined piece")); return }
            unlinkItem(hit)
            return
        }
        if (hit == null) { onMessage?.invoke(AppLang.t("روی یک قطعه بزنید", "Tap a piece")); return }
        val first = joinFirst
        if (first == null) {
            joinFirst = hit; joinMarkX = x; joinMarkY = y
            onMessage?.invoke(AppLang.t("قطعهٔ اول انتخاب شد؛ قطعهٔ دوم را لمس کنید (قطعهٔ دوم به اولی می‌چسبد)", "The first piece is selected; touch the second piece (the second sticks to the first)"))
            return
        }
        if (first === hit) { joinFirst = null; onMessage?.invoke(AppLang.t("انتخاب لغو شد", "Selection canceled")); return }
        joinFirst = null
        performJoin(first, hit)
    }

    private fun performJoin(a: Any, b: Any) {
        val gA = linkOf(a); val gB = linkOf(b)
        if (gA != 0 && gA == gB) { onMessage?.invoke(AppLang.t("این دو قطعه از قبل به هم متصل‌اند", "These two pieces are already joined")); return }
        val groupA = membersOf(a)
        val groupB = membersOf(b)
        // نزدیک‌ترین دو نقطهٔ اتصال بین قطعهٔ اول و دوم
        val aa = anchorsOf(a); val bb = anchorsOf(b)
        if (aa.isEmpty() || bb.isEmpty()) return
        var best = Float.MAX_VALUE; var ia = 0; var ib = 0
        for (i in aa.indices) for (j in bb.indices) {
            val d = hypot((aa[i].x - bb[j].x).toDouble(), (aa[i].y - bb[j].y).toDouble()).toFloat()
            if (d < best) { best = d; ia = i; ib = j }
        }
        val dx = aa[ia].x - bb[ib].x
        val dy = aa[ia].y - bb[ib].y

        val touchesObjects = groupA.any { it !is DesignStroke } || groupB.any { it !is DesignStroke }
        pushStruct()
        if (touchesObjects) pushObjectHistory()

        // قطعهٔ دوم (و گروهش) طوری جابه‌جا می‌شود که واقعاً به اولی بچسبد
        for (m in groupB) translateItem(m, dx, dy)

        val id = if (gA != 0) gA else if (gB != 0) gB else nextLinkId()
        for (m in groupA) setLink(m, id)
        for (m in groupB) setLink(m, id)

        var merged = false
        if (a is DesignStroke && b is DesignStroke && sameLook(a, b)) {
            // هم‌قلم و هم‌ویژگی: دو ضربه یکی می‌شوند تا اتصال بی‌درز باشد
            val pa = if (ia == 1) a.points.toList() else reversedRebased(a.points)
            val pbRaw = if (ib == 0) b.points.toList() else reversedRebased(b.points)
            val shift = pa.last().t + 16L - pbRaw.first().t
            val pb = pbRaw.drop(1).map { it.copy(t = it.t + shift) }
            val all = ArrayList<StrokePoint>(pa.size + pb.size)
            all.addAll(pa); all.addAll(pb)
            val m = DesignStroke(
                points = all, penId = a.penId, color = a.color, size = a.size, alpha = a.alpha,
                seed = a.seed, startTime = all.first().t, group = a.group, layerId = a.layerId,
                style = a.style, link = id, material = a.material
            ).also {
                it.rot3d = a.rot3d?.copyOf(); it.relief = a.relief
                it.soundOffsetMs = a.soundOffsetMs; it.soundMuted = a.soundMuted
            }
            val idx = strokes.indexOfFirst { it === a }
            if (idx >= 0) {
                strokes[idx] = m
                strokes.removeAll { it === b }
                merged = true
            }
        }

        // متنی که رنگش جدا قابل تغییر نیست به رنگ قلمِ قطعهٔ متصل وصل می‌شود
        val everyone = groupA + groupB
        val srcColor: Int? = everyone.firstNotNullOfOrNull {
            when (it) {
                is DesignStroke -> it.style.firstColor()
                is FreeDesignShape -> it.color
                else -> null
            }
        }
        if (srcColor != null) {
            for (m in everyone) if (m is FreeDesignTextObject) { m.followPenColor = true; m.color = srcColor; m.style = null }
        }
        markInkChanged()
        onMessage?.invoke(
            if (merged) AppLang.t("قطعه‌ها بی‌درز به هم چسبیدند و یکی شدند", "The pieces were seamlessly merged into one")
            else AppLang.t("قطعه‌ها به هم چسبیدند و با هم حرکت می‌کنند؛ ویژگی هر قلم حفظ شد", "The pieces are joined and move together; each pen's properties were kept")
        )
    }

    private fun unlinkItem(o: Any) {
        val g = linkOf(o)
        if (g == 0) { onMessage?.invoke(AppLang.t("این قطعه به جایی متصل نیست", "This piece isn't connected to anything")); return }
        val group = membersOf(o)
        pushStruct()
        if (group.any { it !is DesignStroke }) pushObjectHistory()
        for (m in group) {
            setLink(m, 0)
            if (m is FreeDesignTextObject) m.followPenColor = false
        }
        markInkChanged()
        onMessage?.invoke(AppLang.t("اتصال برداشته شد؛ قطعه‌ها دوباره مستقل‌اند", "The join was removed; the pieces are independent again"))
    }

    /** رنگ همهٔ متن‌های وصل‌شده به رنگ قلم را با رنگ فعلی قلم یکی می‌کند. */
    fun applyPenColorToLinkedTexts() {
        val c = (if (useDefaultPenStyle) FreeDesignColors.defaultFor(pen) else penStyle).firstColor()
        var changed = false
        for (t in textObjects) if (t.followPenColor && t.color != c) { t.color = c; changed = true }
        if (changed) { invalidate(); onStrokesChanged?.invoke() }
    }

    /** خط برش و نشانهٔ قطعهٔ اولِ اتصال را روی بوم می‌کشد. */
    private fun drawToolOverlay(canvas: Canvas) {
        val d = resources.displayMetrics.density
        if (cutDragging) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFE53935.toInt(); style = Paint.Style.STROKE
                strokeWidth = 2.5f * d; strokeCap = Paint.Cap.ROUND
                pathEffect = android.graphics.DashPathEffect(floatArrayOf(10f * d, 7f * d), 0f)
            }
            canvas.drawLine(cutStartX, cutStartY, cutCurX, cutCurY, p)
        }
        if (joinFirst != null) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF1E88E5.toInt(); style = Paint.Style.STROKE; strokeWidth = 3f * d
            }
            canvas.drawCircle(joinMarkX, joinMarkY, 16f * d, p)
        }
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

    /** متن مستقل تازه؛ رنگش از «رنگ حروف» (تک‌رنگ، رنگین‌کمان، پالت، تصادفی) گرفته می‌شود. */
    fun addTextObject(
        text: String, x: Float = width / 2f, y: Float = height / 2f,
        style: PenColorStyle = letterStyle
    ): Long {
        pushObjectHistory()
        val id = nextObjectId()
        val textLayer = layers.firstOrNull { it.id == 1 }?.id ?: activeLayerId
        textObjects.add(FreeDesignTextObject(
            id, text, x, y, color = style.firstColor(), layerId = textLayer,
            style = if (style.isSolid()) null else style
        ))
        selectedTextId = id
        invalidate()
        onStrokesChanged?.invoke()
        return id
    }

    fun addShape(type: FreeDesignShapeType, x1: Float, y1: Float, x2: Float, y2: Float) {
        pushObjectHistory()
        val id = nextObjectId()
        val look = if (useDefaultPenStyle) FreeDesignColors.defaultFor(pen) else penStyle
        shapes.add(FreeDesignShape(
            id, type, x1, y1, x2, y2,
            look.firstColor(),
            penSize, penAlpha, activeLayerId, relief3d = shape3d,
            // رنگ‌بندی چندرنگ، چرخشِ پیش‌فرض و متریالِ فعال همراه شکل سه‌بعدی ذخیره می‌شوند
            style = if (shape3d && !look.isSolid()) look else null,
            rot3d = if (shape3d) rot3dDefault?.copyOf() else null,
            material = if (shape3d && materialEnabled) materialSpec else null
        ))
        invalidate()
        onStrokesChanged?.invoke()
    }

    fun setSelectedText(id: Long?) { selectedTextId = id; invalidate() }

    /** رنگ یک متن مستقل را با گزینه‌های «رنگ حروف» عوض می‌کند. */
    fun setTextStyle(id: Long, st: PenColorStyle) {
        val obj = textObjects.firstOrNull { it.id == id } ?: return
        pushObjectHistory()
        obj.style = if (st.isSolid()) null else st
        obj.color = st.firstColor()
        obj.followPenColor = false
        invalidate()
        onStrokesChanged?.invoke()
    }

    /**
     * متنِ تازه‌ساخته‌ای که کاربر چیزی در آن ننوشت را برمی‌دارد و نقطهٔ واگردِ ساختنش را هم پاک می‌کند،
     * تا بسته‌شدن کیبورد روی تاریخچه اثری نگذارد.
     */
    fun discardNewText(id: Long) {
        if (!textObjects.removeAll { it.id == id }) return
        if (undoKinds.lastOrNull() == 'O' && objectUndo.isNotEmpty()) {
            objectUndo.removeAt(objectUndo.size - 1)
            undoKinds.removeAt(undoKinds.size - 1)
        }
        if (selectedTextId == id) selectedTextId = null
        invalidate()
        onStrokesChanged?.invoke()
    }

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

    // ---- دستگیره‌های لمسیِ متن (چرخش و اندازه) و خطوط راهنمای چسبنده
    private enum class HandleMode { NONE, ROTATE, SCALE }
    private var handleMode = HandleMode.NONE
    private var handleInitDist = 1f
    private var handleInitScale = 1f
    private var smartGuideX: Float? = null
    private var smartGuideY: Float? = null
    private var handleLabel: String? = null
    private var dragRawX = 0f
    private var dragRawY = 0f

    private fun textHalfExtent(obj: FreeDesignTextObject): Pair<Float, Float> {
        val size = letterSizePx * obj.scale
        if (obj.brush != null) {
            brushGeometryOf(obj)?.let { g ->
                return max(size * .5f, (g.maxX - g.minX) / 2f + 8f) to max(size * .5f, (g.maxY - g.minY) / 2f + 8f)
            }
        }
        val hw = max(size * .6f, min(width * .46f, size * obj.text.length.coerceAtLeast(1) * .32f))
        return hw to size * .75f
    }

    private fun toWorld(obj: FreeDesignTextObject, lx: Float, ly: Float): Pair<Float, Float> {
        val r = Math.toRadians(obj.rotation.toDouble())
        val c = cos(r).toFloat(); val sn = sin(r).toFloat()
        return (obj.x + lx * c - ly * sn) to (obj.y + lx * sn + ly * c)
    }

    private fun handleRadius(): Float = 14f * resources.displayMetrics.density / zoomScale.coerceAtLeast(0.2f)

    private fun selectedTextObj(): FreeDesignTextObject? =
        selectedTextId?.let { id -> textObjects.firstOrNull { it.id == id } }
            ?.takeIf { it.visible && !it.locked && isLayerVisible(it.layerId) && !isLayerLocked(it.layerId) && it.text.isNotBlank() }

    private fun handleHit(o: FreeDesignTextObject, x: Float, y: Float): HandleMode {
        val (hw, hh) = textHalfExtent(o)
        val k = 1f / zoomScale.coerceAtLeast(0.2f)
        val dpx = resources.displayMetrics.density * k
        val (rx, ry) = toWorld(o, 0f, -(hh + 34f * dpx))
        val (sx, sy) = toWorld(o, hw, hh)
        val reach = handleRadius() * 1.6f
        if (hypot((x - rx).toDouble(), (y - ry).toDouble()) <= reach) return HandleMode.ROTATE
        if (hypot((x - sx).toDouble(), (y - sy).toDouble()) <= reach) return HandleMode.SCALE
        return HandleMode.NONE
    }

    private fun drawTextHandles(canvas: Canvas) {
        if (playing || tool != Tool.SELECT_TEXT) return
        smartGuideX?.let { gx ->
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCCE91E63.toInt(); strokeWidth = 2f / zoomScale.coerceAtLeast(0.2f) }
            canvas.drawLine(gx, 0f, gx, height.toFloat(), p)
        }
        smartGuideY?.let { gy ->
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCCE91E63.toInt(); strokeWidth = 2f / zoomScale.coerceAtLeast(0.2f) }
            canvas.drawLine(0f, gy, width.toFloat(), gy, p)
        }
        val o = selectedTextObj() ?: return
        val (hw, hh) = textHalfExtent(o)
        val k = 1f / zoomScale.coerceAtLeast(0.2f)
        val dpx = resources.displayMetrics.density * k
        val blue = 0xFF42A5F5.toInt()
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.5f * dpx; color = blue }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = Color.WHITE }
        canvas.save()
        canvas.translate(o.x, o.y)
        canvas.rotate(o.rotation)
        line.pathEffect = android.graphics.DashPathEffect(floatArrayOf(8f * dpx, 6f * dpx), 0f)
        canvas.drawRect(-hw, -hh, hw, hh, line)
        line.pathEffect = null
        canvas.drawLine(0f, -hh, 0f, -(hh + 34f * dpx), line)
        canvas.drawCircle(0f, -(hh + 34f * dpx), handleRadius() * .8f, fill)
        canvas.drawCircle(0f, -(hh + 34f * dpx), handleRadius() * .8f, line)
        canvas.drawRect(hw - handleRadius() * .7f, hh - handleRadius() * .7f, hw + handleRadius() * .7f, hh + handleRadius() * .7f, fill)
        canvas.drawRect(hw - handleRadius() * .7f, hh - handleRadius() * .7f, hw + handleRadius() * .7f, hh + handleRadius() * .7f, line)
        canvas.restore()
        handleLabel?.let { label ->
            val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = blue; textSize = 14f * dpx; textAlign = Paint.Align.CENTER }
            canvas.drawText(label, o.x, o.y - hh - 48f * dpx, tp)
        }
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
        structUndo.clear()
        structRedo.clear()
        objectUndo.clear()
        objectRedo.clear()
        redo.clear()
        undoKinds.clear()
        redoKinds.clear()
    }

    /** لایه‌ها را به حالت پیش‌فرض برمی‌گرداند (طراحی جدید). */
    fun resetLayers() {
        layers.clear()
        layers.add(FreeDesignLayer(0, AppLang.t("نقاشی", "Drawing")))
        layers.add(FreeDesignLayer(1, AppLang.t("متن", "Text")))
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
        applyPenColorToLinkedTexts()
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

    fun canUndo(): Boolean = objectUndo.isNotEmpty() || strokes.isNotEmpty() || structUndo.isNotEmpty()
    fun canRedo(): Boolean = objectRedo.isNotEmpty() || redo.isNotEmpty() || structRedo.isNotEmpty()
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
        if (kind == 'C' && structUndo.isNotEmpty()) {
            undoKinds.removeAt(undoKinds.lastIndex)
            redoKinds.add('C')
            structRedo.add(snapStruct())
            restoreStruct(structUndo.removeAt(structUndo.lastIndex))
            return
        }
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
        if (kind == 'C' && structRedo.isNotEmpty()) {
            redoKinds.removeAt(redoKinds.lastIndex)
            undoKinds.add('C')
            structUndo.add(snapStruct())
            restoreStruct(structRedo.removeAt(structRedo.lastIndex))
            return
        }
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
        undoKinds.removeAll { it == 'S' || it == 'C' }
        redoKinds.removeAll { it == 'S' || it == 'C' }
        structUndo.clear(); structRedo.clear()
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
    fun hasMotionText(): Boolean = activeMotionFx().isNotEmpty() || hasAnimatedBrushText()

    /** آیا متنی با «قلم متحرک» روی بوم هست؟ (برای زنده‌ماندنِ بوم و خروجی GIF/ویدیو) */
    private fun hasAnimatedBrushText(): Boolean = textObjects.any { o ->
        val b = o.brush
        b != null && o.visible && isLayerVisible(o.layerId) && o.text.isNotBlank() &&
            BrushTextRenderer.isAnimatedPen(b.penId)
    }

    fun durationMs(): Long {
        val fxMs = maxOf(
            activeMotionFx().maxOfOrNull { TextFxMotion.exportDurationMs(it) } ?: 0L,
            if (hasAnimatedBrushText()) 3000L else 0L,
            narrationEndMs()
        )
        if (strokes.isEmpty()) return maxOf(800L, fxMs)
        ensureTimeline()
        return maxOf(normTotal.coerceAtLeast(400L), fxMs)
    }

    /**
     * خط زمانیِ صدای قلم‌ها روی همان زمان‌بندیِ پخش و خروجی: هر ضربه (ضربه‌های هم‌گروه، مثل تقارن، یکی حساب می‌شوند)
     * و هر متن مستقلِ دارای قلم. زمان‌ها بر حسب میلی‌ثانیه از شروع طراحی‌اند.
     */
    fun soundTimeline(): List<PenSoundEvent> {
        val out = ArrayList<PenSoundEvent>()
        val total = durationMs()
        if (strokes.isNotEmpty()) {
            ensureTimeline()
            val seen = HashSet<Long>()
            for (s in strokes) {
                if (!isLayerVisible(s.layerId)) continue
                if (s.group != 0 && !seen.add(s.group.toLong() * 100003L + s.penId.hashCode())) continue
                if (s.soundMuted) continue
                val base = norm[s] ?: continue
                val st = (base + s.soundOffsetMs + (layerSoundOffset[s.layerId] ?: 0L)).coerceAtLeast(0L)
                val env = soundEnvelope(s)
                out.add(
                    PenSoundEvent(
                        layerSounds[s.layerId] ?: s.penId, st, (s.endTime - s.startTime).coerceAtLeast(120L),
                        env?.first, env?.second, 100L
                    )
                )
            }
        }
        for (o in textObjects) {
            if (!o.visible || !isLayerVisible(o.layerId) || o.text.isBlank()) continue
            val shift = layerSoundOffset[o.layerId] ?: 0L
            // narration of the text starts together with the text animation
            o.narration?.let { n ->
                out.add(PenSoundEvent(
                    PenSoundStore.NARRATION_ID, (n.offsetMs + shift).coerceAtLeast(0L), n.durationMs,
                    narration = n.file, volume = n.volume
                ))
            }
            val b = o.brush ?: continue
            val dur = if (BrushTextRenderer.isAnimatedPen(b.penId)) total else minOf(total, 1500L)
            out.add(PenSoundEvent(PenSoundStore.idFor(context, b), shift.coerceAtLeast(0L), dur))
        }
        return out
    }

    /** Strokes with sound, one item per stroke (symmetric strokes of one group count as one), for the sound sync editor. */
    fun soundEditItems(): List<SoundEditItem> {
        val out = ArrayList<SoundEditItem>()
        if (strokes.isEmpty()) return out
        ensureTimeline()
        val byKey = HashMap<Long, MutableList<DesignStroke>>()
        val firsts = ArrayList<DesignStroke>()
        for (s in strokes) {
            if (!isLayerVisible(s.layerId)) continue
            if (s.group != 0) {
                val k = s.group.toLong() * 100003L + s.penId.hashCode()
                val lst = byKey[k]
                if (lst != null) { lst.add(s); continue }
                byKey[k] = mutableListOf(s)
            }
            firsts.add(s)
        }
        for (f in firsts) {
            val st = norm[f] ?: continue
            val list = if (f.group != 0) (byKey[f.group.toLong() * 100003L + f.penId.hashCode()] ?: listOf(f)) else listOf(f)
            out.add(SoundEditItem(list, layerSounds[f.layerId] ?: f.penId, f.layerId, st, (f.endTime - f.startTime).coerceAtLeast(120L)))
        }
        return out
    }

    fun setSoundOffset(item: SoundEditItem, ms: Long) {
        for (s in item.strokes) s.soundOffsetMs = ms
        onStrokesChanged?.invoke()
    }

    fun setSoundMuted(item: SoundEditItem, muted: Boolean) {
        for (s in item.strokes) s.soundMuted = muted
        onStrokesChanged?.invoke()
    }

    fun resetSoundEdits() {
        for (s in strokes) { s.soundOffsetMs = 0L; s.soundMuted = false }
        layerSoundOffset.clear()
        onStrokesChanged?.invoke()
    }

    /** Sets or removes the narration of a standalone text (no undo step; the audio file is kept by the store). */
    fun setTextNarration(id: Long, n: TextNarration?) {
        val o = textObjects.firstOrNull { it.id == id } ?: return
        o.narration = n
        invalidate()
        onStrokesChanged?.invoke()
    }

    /** End (ms) of the latest narration, so playback and video export last as long as the narration. */
    private fun narrationEndMs(): Long {
        var m = 0L
        for (o in textObjects) {
            val n = o.narration ?: continue
            if (!o.visible || !isLayerVisible(o.layerId) || o.text.isBlank()) continue
            m = maxOf(m, n.endMs + (layerSoundOffset[o.layerId] ?: 0L).coerceAtLeast(0L))
        }
        return m
    }

    /** سرعت (dp/s) و فشار هر ۱۰۰ میلی‌ثانیهٔ یک ضربه؛ برای صدای وابسته به سرعت/فشار در خروجی ویدیو. */
    private fun soundEnvelope(s: DesignStroke): Pair<FloatArray, FloatArray>? {
        val pts = s.points
        if (pts.size < 2) return null
        val step = 100L
        val n = (((s.endTime - s.startTime) / step) + 1).toInt().coerceIn(1, 3000)
        val len = FloatArray(n)
        val pr = FloatArray(n)
        val cnt = IntArray(n)
        val d = resources.displayMetrics.density
        var prev = pts[0]
        for (k in pts.indices) {
            val p = pts[k]
            val b = ((p.t - s.startTime) / step).toInt().coerceIn(0, n - 1)
            if (k > 0) len[b] += hypot((p.x - prev.x).toDouble(), (p.y - prev.y).toDouble()).toFloat()
            pr[b] += p.pressure
            cnt[b]++
            prev = p
        }
        val speed = FloatArray(n)
        val press = FloatArray(n)
        var lastPress = 1f
        for (b in 0 until n) {
            speed[b] = len[b] / (step / 1000f) / d
            if (cnt[b] > 0) lastPress = pr[b] / cnt[b]
            press[b] = lastPress
        }
        return speed to press
    }

    private var soundPensSig = Int.MIN_VALUE
    private var soundPensCache: Set<String> = emptySet()

    private fun segDist2(px: Float, py: Float, a: StrokePoint, b: StrokePoint): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val l2 = dx * dx + dy * dy
        var t = if (l2 <= 0f) 0f else ((px - a.x) * dx + (py - a.y) * dy) / l2
        t = t.coerceIn(0f, 1f)
        val cx = a.x + t * dx - px
        val cy = a.y + t * dy - py
        return cx * cx + cy * cy
    }

    private fun nearStroke(px: Float, py: Float, e: DesignStroke): Boolean {
        val r = e.size * 0.5f
        val r2 = r * r
        val ep = e.points
        if (ep.isEmpty()) return false
        if (ep.size == 1) {
            val dx = ep[0].x - px; val dy = ep[0].y - py
            return dx * dx + dy * dy <= r2
        }
        for (j in 1 until ep.size) if (segDist2(px, py, ep[j - 1], ep[j]) <= r2) return true
        return false
    }

    /** تقریب «کاملاً پاک‌شده»: همهٔ نقطه‌های نمونه‌برداری‌شدهٔ ضربه زیر ضربه‌های پاک‌کنِ بعدی (همان لایه) باشد. */
    private fun fullyErased(s: DesignStroke, idx: Int, erasers: List<Pair<Int, DesignStroke>>): Boolean {
        val pts = s.points
        if (pts.isEmpty()) return false
        val step = (pts.size / 24).coerceAtLeast(1)
        var k = 0
        while (true) {
            val p = pts[k.coerceAtMost(pts.size - 1)]
            var hit = false
            for ((ei, e) in erasers) {
                if (ei <= idx || e.layerId != s.layerId) continue
                if (nearStroke(p.x, p.y, e)) { hit = true; break }
            }
            if (!hit) return false
            if (k >= pts.size - 1) break
            k += step
        }
        return true
    }

    /**
     * شناسهٔ صدای قلم‌هایی که همین حالا چیزی از آن‌ها روی بوم هست: ضربه‌های دیده‌شده که پاک‌کن کاملاً رویشان نرفته
     * و متن‌های دارای قلم. برای صدای زمینه («تا وقتی قلم هست»). نتیجه تا وقتی بوم عوض نشود حافظه‌دار است.
     */
    fun soundPensInUse(): Set<String> {
        var sig = strokes.size * 31 + textObjects.size * 7 + layerSounds.hashCode()
        for (l in layers) if (l.visible) sig = sig * 17 + l.id + 1
        for (o in textObjects) sig = sig * 13 + (o.brush?.hashCode() ?: 0) + (if (o.visible) 1 else 0) + o.text.length
        if (sig == soundPensSig) return soundPensCache
        val out = HashSet<String>()
        val erasers = ArrayList<Pair<Int, DesignStroke>>()
        for ((i, s) in strokes.withIndex()) if (FreeDesignPens.byId(s.penId).kind == PenKind.ERASER) erasers.add(i to s)
        for ((i, s) in strokes.withIndex()) {
            if (!isLayerVisible(s.layerId)) continue
            if (FreeDesignPens.byId(s.penId).kind == PenKind.ERASER) continue
            if (erasers.isNotEmpty() && fullyErased(s, i, erasers)) continue
            out.add(layerSounds[s.layerId] ?: s.penId)
        }
        for (o in textObjects) {
            val b = o.brush ?: continue
            if (!o.visible || !isLayerVisible(o.layerId) || o.text.isBlank()) continue
            out.add(PenSoundStore.idFor(context, b))
        }
        soundPensSig = sig
        soundPensCache = out
        return out
    }

    fun renderAt(timeMs: Long, dest: Bitmap, transparent: Boolean = false) {
        val c = Canvas(dest)
        val vw = width.coerceAtLeast(1).toFloat()
        val vh = height.coerceAtLeast(1).toFloat()
        c.scale(dest.width / vw, dest.height / vh)
        drawScene(c, width.coerceAtLeast(1), height.coerceAtLeast(1), timeMs, transparent)
    }

    /**
     * اجزای طراحی را جدا از هم (از پایین به بالا) برای خروجی لایه‌دار PSD / AI می‌سازد و یکی‌یکی به [sink] می‌دهد:
     * پس‌زمینه، رنگ‌آمیزی (fill)، متن نوشته‌شده، هر متن مستقل، هر شکل، و ضربه‌های هر لایهٔ نقاشی.
     * بیت‌مپ هر لایه شفاف و هم‌اندازهٔ بوم (در مقیاس [scale]) است و فقط تا پایان همان فراخوانی معتبر است.
     * اگر [vectorShapes] درست باشد، شکل‌های ساده (غیرسه‌بعدی) به‌جای بیت‌مپ، خود شکل را (bitmap = null) می‌دهند.
     * لایه‌های پنهان خروجی نمی‌شوند.
     */
    fun forEachExportLayer(
        scale: Float,
        vectorShapes: Boolean,
        sink: (name: String, bitmap: Bitmap?, shape: FreeDesignShape?) -> Unit
    ) {
        val vw = width.coerceAtLeast(1)
        val vh = height.coerceAtLeast(1)
        val bw = (vw * scale).toInt().coerceAtLeast(1)
        val bh = (vh * scale).toInt().coerceAtLeast(1)

        fun emit(name: String, draw: (Canvas) -> Unit) {
            val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            try {
                val c = Canvas(bmp)
                c.scale(bw / vw.toFloat(), bh / vh.toFloat())
                draw(c)
                sink(name, bmp, null)
            } finally {
                bmp.recycle()
            }
        }

        emit(AppLang.t("پس‌زمینه", "Background")) { c ->
            c.drawColor(Color.WHITE)
            drawBackground(c, vw, vh)
        }
        fillBitmap?.takeIf { !it.isRecycled }?.let { fb ->
            emit(AppLang.t("رنگ‌آمیزی", "Fill")) { c ->
                c.drawBitmap(fb, null, RectF(0f, 0f, vw.toFloat(), vh.toFloat()), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            }
        }
        if (scriptMode && letters.isNotEmpty() && isLayerVisible(1)) {
            emit(AppLang.t("متن نوشته‌شده", "Written text")) { c -> drawLetters(c, vw, vh, TextFxStatic.REST, false) }
        }
        for (obj in ArrayList(textObjects)) {
            if (!obj.visible || !isLayerVisible(obj.layerId) || obj.text.isBlank()) continue
            val label = obj.text.replace('\n', ' ').trim().take(24)
            emit(AppLang.t("متن: ", "Text: ") + label) { c -> drawAdvancedTexts(c, vw, vh, false, TextFxStatic.REST, false, obj) }
        }
        var shapeNo = 0
        for (sh in ArrayList(shapes)) {
            if (!sh.visible || !isLayerVisible(sh.layerId)) continue
            shapeNo++
            val name = AppLang.t("شکل ", "Shape ") + shapeNo
            if (vectorShapes && !sh.relief3d) {
                sink(name, null, sh)
            } else {
                emit(name) { c -> drawShapes(c, vw, vh, listOf(sh)) }
            }
        }
        val snapshot = ArrayList(strokes)
        val layerIds = LinkedHashSet<Int>()
        for (l in layers) layerIds.add(l.id)
        for (st in snapshot) layerIds.add(st.layerId)
        for (id in layerIds) {
            if (!isLayerVisible(id)) continue
            val mine = snapshot.filter { it.layerId == id }
            if (mine.isEmpty()) continue
            val name = layers.find { it.id == id }?.name ?: (AppLang.t("لایه ", "Layer ") + id)
            emit(name) { c ->
                ensureTimeline()
                val sc = c.saveLayer(0f, 0f, vw.toFloat(), vh.toFloat(), null)
                for (st in mine) drawStroke(c, st, Long.MAX_VALUE)
                c.restoreToCount(sc)
            }
        }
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
                val moved = s.points.map { StrokePoint(it.x * sx, it.y * sy, it.t, it.pressure, it.tilt, it.orient) }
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

    /** هر قلمی به کاتالوگ اضافه/تغییر/حذف شود، متن‌های با قلم خودکار دوباره رندر می‌شوند. */
    private val brushCatalogListener: () -> Unit = { post { invalidate() } }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        FreeDesignPens.addCatalogListener(brushCatalogListener)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        FreeDesignPens.removeCatalogListener(brushCatalogListener)
        cache?.recycle()
        cache = null
        cacheCanvas = null
        cacheDirty = true
    }

    override fun onDraw(canvas: Canvas) {
        if (zoomScale != 1f || panX != 0f || panY != 0f) {
            canvas.save()
            canvas.translate(panX, panY)
            canvas.scale(zoomScale, zoomScale)
            drawScene(canvas, width, height, playbackCutoff, false, overlays = true)
            drawShapePreview(canvas)
            drawToolOverlay(canvas)
            drawTextHandles(canvas)
            canvas.restore()
        } else {
            drawScene(canvas, width, height, playbackCutoff, false, overlays = true)
            drawShapePreview(canvas)
            drawToolOverlay(canvas)
            drawTextHandles(canvas)
        }
    }

    /** خط/مستطیل/بیضی/پیکان در حال کشیدن را نشان می‌دهد تا کاربر بداند چه می‌کشد. */
    private fun drawShapePreview(canvas: Canvas) {
        if (!shapeDragging) return
        if (!isShapeTool()) return
        val type = activeShapeType()
        val look = if (useDefaultPenStyle) FreeDesignColors.defaultFor(pen) else penStyle
        val color = look.firstColor()
        val tmp = FreeDesignShape(
            -1L, type, shapeStartX, shapeStartY, shapeCurX, shapeCurY,
            color, penSize, (penAlpha * 0.7f).toInt().coerceIn(40, 255), activeLayerId, relief3d = shape3d,
            style = if (shape3d && !look.isSolid()) look else null,
            rot3d = if (shape3d) rot3dDefault?.copyOf() else null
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
            else -> cutoff
        }
        val fxLoop = cutoff == null
        if (scriptMode && letters.isNotEmpty() && isLayerVisible(1)) drawLetters(canvas, w, h, fxTime, fxLoop)
        val textT0 = SystemClock.uptimeMillis()
        drawAdvancedTexts(canvas, w, h, overlays, fxTime, fxLoop)
        // نرخ فریم خودکار: اگر رسم متن‌های متحرک کند است، فریم‌ها کمتر می‌شوند تا گوشی سنگین نشود؛ صفحهٔ دیده‌نشده بازکشی نمی‌شود
        val textMs = SystemClock.uptimeMillis() - textT0
        if (fxLive && isShown) postInvalidateDelayed((textMs * 1.3f).toLong().coerceIn(33L, 160L))
        drawShapes(canvas, w, h)
        if (overlays) drawGuides(canvas, w, h)

        val layer = canvas.saveLayer(0f, 0f, w.toFloat(), h.toFloat(), null)
        if (cutoff == null) {
            val animatedStrokes = strokes.filter { it.penId.startsWith("anim_") && isLayerVisible(it.layerId) }
            if (animatedStrokes.isNotEmpty() || zoomScale > 1.01f) {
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
    private fun applyLetterStyleSpans(
        styled: android.text.SpannableStringBuilder, fullText: String, lineStart: Int, alpha: Int,
        st: PenColorStyle = letterStyle
    ) {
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
        fxTime: Long = TextFxStatic.REST, fxLoop: Boolean = true,
        only: FreeDesignTextObject? = null
    ) {
        for (obj in textObjects) {
            if (only != null && obj !== only) continue
            if (!obj.visible || !isLayerVisible(obj.layerId)) continue
            if (obj.text.isBlank()) {
                // متنِ تازه‌ای که هنوز چیزی در آن نوشته نشده: کادر و مکان‌نما، تا کاربر بداند همین‌جا می‌نویسد
                if (overlays && selectedTextId == obj.id) drawEmptyTextBox(canvas, obj)
                continue
            }
            // متن با قلم: حروف با قلم انتخابی رسم می‌شوند؛ تا آماده‌شدن هندسه همان متن عادی دیده می‌شود
            var brushOver = false
            val bs = obj.brush
            if (bs != null) {
                // «متن زیر قلم»: اول خودِ متن (با افکتش) کشیده می‌شود و قلم بعد از آن؛ وگرنه فقط قلم
                if (bs.under) brushOver = true
                else if (drawBrushText(canvas, obj, w, overlays, fxTime, fxLoop)) continue
            }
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
            if (obj.pathKind.isNotEmpty()) {
                drawPathText(canvas, obj, size, ow, oc, scale, overlays, fxTime, fxLoop)
            } else if (kotlin.math.abs(curve) > 0.5f) {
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
                obj.style?.let { applyLetterStyleSpans(styled, obj.text, 0, obj.alpha, it) }
                val dirHeuristic = standaloneTextDirection(obj.text)
                val layout = StaticLayout.Builder.obtain(
                    styled, 0, styled.length, tp, (w * .92f).toInt().coerceAtLeast(1)
                ).setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setTextDirection(dirHeuristic)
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
                        .setTextDirection(dirHeuristic)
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
                    // کادر دقیقاً دور خود متن (نه کل عرض چیدمان) و هم‌چرخش با متن
                    var tw = 0f
                    for (li in 0 until layout.lineCount) tw = max(tw, layout.getLineWidth(li))
                    if (tw <= 0f) tw = layout.width.toFloat()
                    canvas.save()
                    canvas.rotate(obj.rotation, obj.x, obj.y)
                    canvas.drawRect(
                        obj.x - tw / 2f - 8f, obj.y - layout.height / 2f - 8f,
                        obj.x + tw / 2f + 8f, obj.y + layout.height / 2f + 8f, p
                    )
                    canvas.restore()
                }
            }
            if (brushOver) drawBrushText(canvas, obj, w, overlays, fxTime, fxLoop)
        }
    }

    private var brushTfBase: Typeface? = null
    private var brushTfEffect = -1
    private var brushTfOut: Typeface? = null

    /** فونتِ متن با اثر ضخیم/کج تنظیمات؛ نمونهٔ یکسان نگه داشته می‌شود تا کش هندسه از دست نرود. */
    private fun brushTypeface(): Typeface {
        val base = letterTypeface
        val eff = textSettings.effect
        val cached = brushTfOut
        if (cached != null && brushTfBase === base && brushTfEffect == eff) return cached
        val out = when (eff) {
            1 -> Typeface.create(base, Typeface.BOLD)
            2 -> Typeface.create(base, Typeface.ITALIC)
            3 -> Typeface.create(base, Typeface.BOLD_ITALIC)
            else -> base
        }
        brushTfBase = base; brushTfEffect = eff; brushTfOut = out
        return out
    }

    /** هندسهٔ آمادهٔ متنِ با قلم (با انحنا)؛ null = متن قلم ندارد یا هندسه هنوز در حال ساخت است. */
    private fun brushGeometryOf(obj: FreeDesignTextObject): BrushGeometry? {
        val spec = obj.brush ?: return null
        val size = letterSizePx * obj.scale
        val rtl = BrushTextGeometry.isRtl(obj.text, rtlLetters)
        val maxW = (width * .92f).toInt().coerceAtLeast(1)
        val base = BrushTextGeometry.get(obj.text, brushTypeface(), size, maxW, rtl, spec.mode) {
            postInvalidate()
            externalRedraw?.invoke()
        } ?: return null
        if (base.strokes.isEmpty()) return null
        return if (obj.pathKind.isNotEmpty()) base.alongPath(obj.pathKind, obj.pathAmp) else base.bent(obj.curveAngle)
    }

    /**
     * آیا این متنِ مستقل قلم دارد و با ابزار چرخش (آیکون چرخش سه‌بعدی) می‌چرخد؟
     * قلم سه‌بعدی (ثابت و متحرک) مثل یک جسم صلب می‌چرخد؛ قلم دوبعدی (ثابت و متحرک) مثل یک ورق (با پرسپکتیو).
     */
    private fun canRotateText(o: FreeDesignTextObject): Boolean {
        o.brush ?: return false
        if (!o.visible || o.locked || o.text.isBlank()) return false
        if (!isLayerVisible(o.layerId) || isLayerLocked(o.layerId)) return false
        return true
    }

    /** true = با قلم کشیده شد؛ false = هندسه هنوز آماده نیست (متن عادی کشیده شود). */
    private fun drawBrushText(
        canvas: Canvas, obj: FreeDesignTextObject, w: Int, overlays: Boolean,
        fxTime: Long, fxLoop: Boolean
    ): Boolean {
        val spec = obj.brush ?: return false
        val size = letterSizePx * obj.scale
        val rtl = BrushTextGeometry.isRtl(obj.text, rtlLetters)
        val maxW = (w * .92f).toInt().coerceAtLeast(1)
        val base = BrushTextGeometry.get(obj.text, brushTypeface(), size, maxW, rtl, spec.mode) {
            postInvalidate()
            externalRedraw?.invoke()
        } ?: return false
        if (base.strokes.isEmpty()) return false
        // متن منحنی: همان زاویهٔ «انحنای متن» روی هندسه اعمال می‌شود
        val geo = if (obj.pathKind.isNotEmpty()) base.alongPath(obj.pathKind, obj.pathAmp) else base.bent(obj.curveAngle)
        val style = obj.style ?: PenColorStyle.solid(obj.color)

        // افکت‌های حرکتی متن (محو، جابه‌جایی، مقیاس، چرخش، تایپ‌رایتر) روی لایهٔ قلم هم اثر می‌گذارند
        val fx = TextEffectCatalog.fromName(obj.fxName)
        val motion = floatArrayOf(1f, 1f, 1f, 0f, 0f, 0f)
        var reveal = 1f
        if (fxTime >= 0L && TextFxMotion.isMotion(fx)) {
            val kp = TextFxMotion.progress(fx, fxTime, fxLoop)
            if (fx == SubtitleEffect.TYPEWRITER && kp < 1f) reveal = kp
            TextFxMotion.transform(fx, kp, obj.id.toInt(), fxTime, size * 1.1f, size / 18f, motion)
        }
        val motionAlpha = motion[0].coerceIn(0f, 1f)
        if (motionAlpha <= 0f) return true
        val alpha = (obj.alpha * motionAlpha).toInt().coerceIn(0, 255)

        canvas.save()
        canvas.translate(obj.x + motion[3], obj.y + motion[4])
        canvas.rotate(obj.rotation + motion[5])
        canvas.scale(motion[1], motion[2])
        val animated = BrushTextRenderer.isAnimatedPen(spec.penId)
        // قلم دوبعدی (ثابت یا متحرک) که با ابزار چرخش چرخانده شده: کل متن مثل یک ورق می‌چرخد.
        // قلم سه‌بعدی چرخش را خودش داخل رسم می‌گیرد، پس این‌جا دوباره نمی‌چرخد.
        val sheetRot = if (FreeDesign3DRotate.is3D(BrushTextRenderer.penFor(spec.penId))) null else spec.rotArray()
        var visibleSheet = true
        if (sheetRot != null) {
            val sm = FreeDesign3DRotate.sheetMatrix(
                sheetRot, (geo.minX + geo.maxX) / 2f, (geo.minY + geo.maxY) / 2f,
                (geo.maxX - geo.minX) / 2f + 8f, (geo.maxY - geo.minY) / 2f + 8f
            )
            if (sm != null) canvas.concat(sm) else visibleSheet = false
        }
        if (!visibleSheet) {
            // ورق لبه‌به‌لبه است؛ چیزی کشیده نمی‌شود
        } else if (animated) {
            val clock = if (fxTime == TextFxStatic.REST) BrushTextRenderer.STATIC_CLOCK_MS else fxTime
            BrushTextRenderer.draw(canvas, geo, spec, style, alpha, clock, obj.id.toInt(), reveal, context)
        } else if (fxLoop && reveal >= 1f) {
            BrushTextRenderer.drawCached(canvas, geo, spec, style, alpha, obj.id.toInt(), context)
        } else {
            // خروجی (تصویر/ویدیو) در مقیاس بالا یا در حال تایپ: بدون کش بیت‌مپ
            BrushTextRenderer.draw(canvas, geo, spec, style, alpha, BrushTextRenderer.STATIC_CLOCK_MS, obj.id.toInt(), reveal, context)
        }
        if (overlays && selectedTextId == obj.id) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.STROKE
                strokeWidth = 2f
                color = 0x8842A5F5.toInt()
            }
            canvas.drawRect(geo.minX - 8f, geo.minY - 8f, geo.maxX + 8f, geo.maxY + 8f, p)
        }
        canvas.restore()
        return true
    }

    /**
     * استفادهٔ بدون‌نمایش (ویرایشگر اصلی): وقتی چیزی در این نمونه آماده شد (مثلاً هندسهٔ متن با قلم)،
     * میزبان خبردار می‌شود تا دوباره بکشد.
     */
    var externalRedraw: (() -> Unit)? = null

    /** آیا چیزی در این بوم زنده است (قلم متحرک یا افکت حرکتی متن)؟ برای حلقهٔ بازکشیِ میزبان. */
    fun hasLiveText(): Boolean = hasMotionText()

    /**
     * فقط متن‌های مستقل را (بدون پس‌زمینه و ضربه‌ها) با همان موتور رسم می‌کند؛
     * ویرایشگر اصلی با این تابع متنِ با قلم را «دقیقاً مثل طراحی آزاد» نشان می‌دهد.
     */
    fun drawTextObjectsOnly(canvas: Canvas, clockMs: Long? = null) {
        val live = liveTextFx && hasMotionText()
        // clockMs: ساعت ثابتِ خروجی (فریم‌به‌فریم)؛ TextFxStatic.REST = حالت ثابت. null = ساعت زندهٔ ویرایشگر
        val fxTime = clockMs ?: if (live) SystemClock.uptimeMillis() - fxStartMs else TextFxStatic.REST
        drawAdvancedTexts(canvas, width.coerceAtLeast(1), height.coerceAtLeast(1), false, fxTime, true)
    }

    /** نسخهٔ کامل یک شیء متن (همهٔ ویژگی‌ها) را به‌صورت متن مستقل تازه اضافه می‌کند. */
    fun addTextObjectFrom(template: FreeDesignTextObject, x: Float = width / 2f, y: Float = height / 2f): Long {
        pushObjectHistory()
        val id = nextObjectId()
        val textLayer = layers.firstOrNull { it.id == 1 }?.id ?: activeLayerId
        textObjects.add(template.copy(id = id, x = x, y = y, layerId = textLayer, link = 0))
        selectedTextId = id
        invalidate()
        onStrokesChanged?.invoke()
        return id
    }

    /** اعمال یا برداشتن قلمِ متن (با واگرد). */
    /** «متن روی مسیر»؛ kind خالی = برداشتن مسیر. */
    fun setTextPath(id: Long, kind: String, amp: Float, recordHistory: Boolean = true) {
        val o = textObjects.firstOrNull { it.id == id } ?: return
        if (recordHistory) pushObjectHistory()
        o.pathKind = kind
        o.pathAmp = amp.coerceIn(0.2f, 3f)
        invalidate()
        onStrokesChanged?.invoke()
    }

    /** سبک ذخیره‌شده را روی متن اعمال می‌کند (متن، اندازه، جا و چرخش دست‌نخورده). */
    fun applyTextStyle(id: Long, saved: BrushStyleStore.Saved) {
        val o = textObjects.firstOrNull { it.id == id } ?: return
        pushObjectHistory()
        BrushStyleStore.applyTo(o, saved)
        invalidate()
        onStrokesChanged?.invoke()
    }

    fun setTextBrush(id: Long, spec: BrushTextSpec?, recordHistory: Boolean = true) {
        val o = textObjects.firstOrNull { it.id == id } ?: return
        if (recordHistory) pushObjectHistory()
        o.brush = spec
        invalidate()
        onStrokesChanged?.invoke()
    }

    /**
     * جهت متنِ مستقل از خودِ متن (اولین نویسهٔ جهت‌دار، مثل جعبهٔ ورودی کیبورد) تعیین می‌شود تا آنچه روی بوم
     * دیده می‌شود با آنچه تایپ شده یکی باشد؛ اگر نویسهٔ جهت‌داری نبود همان تنظیم قبلی ([rtlLetters]).
     */
    private fun standaloneTextDirection(text: String): android.text.TextDirectionHeuristic {
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            i += Character.charCount(cp)
            if (cp in BookPahlavi.PRIVATE_RANGE) return TextDirectionHeuristics.RTL
            when (Character.getDirectionality(cp).toInt()) {
                Character.DIRECTIONALITY_RIGHT_TO_LEFT.toInt(),
                Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC.toInt() -> return TextDirectionHeuristics.RTL
                Character.DIRECTIONALITY_LEFT_TO_RIGHT.toInt() -> return TextDirectionHeuristics.LTR
            }
        }
        return if (rtlLetters) TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR
    }

    private fun drawEmptyTextBox(canvas: Canvas, obj: FreeDesignTextObject) {
        val h = letterSizePx * obj.scale * 1.3f
        val w = h * 2.6f
        val dash = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = 0xCC42A5F5.toInt()
            pathEffect = android.graphics.DashPathEffect(floatArrayOf(18f, 12f), 0f)
        }
        val caret = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 4f
            strokeCap = Paint.Cap.ROUND
            color = obj.color
        }
        canvas.save()
        canvas.rotate(obj.rotation, obj.x, obj.y)
        canvas.drawRect(obj.x - w / 2f, obj.y - h / 2f, obj.x + w / 2f, obj.y + h / 2f, dash)
        if ((SystemClock.uptimeMillis() / 500L) % 2L == 0L) {
            canvas.drawLine(obj.x, obj.y - h * 0.32f, obj.x, obj.y + h * 0.32f, caret)
        }
        canvas.restore()
        postInvalidateDelayed(250L)
    }

    /** متن عادی روی مسیر آماده (برای متن فارسی، متنِ با قلم روی مسیر شکل‌دهی بهتری دارد). */
    private fun drawPathText(
        canvas: Canvas, obj: FreeDesignTextObject,
        size: Float, ow: Float, oc: Int, scale: Float, overlays: Boolean,
        fxTime: Long, fxLoop: Boolean
    ) {
        val text = obj.text.replace('\n', ' ')
        if (text.isBlank()) return
        val fx = TextEffectCatalog.fromName(obj.fxName)
        val motion = floatArrayOf(1f, 1f, 1f, 0f, 0f, 0f)
        if (fxTime >= 0L && TextFxMotion.isMotion(fx)) {
            val kp = TextFxMotion.progress(fx, fxTime, fxLoop)
            TextFxMotion.transform(fx, kp, obj.id.toInt(), fxTime, size * 1.1f, size / 18f, motion)
        }
        val ma = motion[0].coerceIn(0f, 1f)
        if (ma <= 0f) return
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = letterTypeface
            color = obj.color
            alpha = (obj.alpha * ma).toInt().coerceIn(0, 255)
            textSize = size
            textAlign = Paint.Align.LEFT
            when (textSettings.effect) {
                1 -> typeface = Typeface.create(typeface, Typeface.BOLD)
                2 -> typeface = Typeface.create(typeface, Typeface.ITALIC)
                3 -> typeface = Typeface.create(typeface, Typeface.BOLD_ITALIC)
            }
            if (obj.useShadow && textSettings.shadow) {
                setShadowLayer(textSettings.shadowRadius.coerceAtLeast(0.01f), textSettings.shadowDx, textSettings.shadowDy, textSettings.shadowColor)
            }
        }
        val len = tp.measureText(text)
        if (len <= 0f) return
        val path = TextPathPresets.androidPath(obj.pathKind, len, obj.pathAmp * size * 1.2f)
        val b = RectF()
        path.computeBounds(b, true)
        path.offset(-b.centerX(), -b.centerY())
        val vOff = size * 0.33f // حروف دور خطِ مسیر وسط‌چین شوند
        canvas.save()
        canvas.translate(obj.x + motion[3], obj.y + motion[4])
        canvas.rotate(obj.rotation + motion[5])
        canvas.scale(motion[1], motion[2])
        if (ow > 0f) {
            val otp = TextPaint(tp).apply {
                style = Paint.Style.STROKE
                strokeWidth = (ow * scale).coerceAtLeast(1f)
                strokeJoin = Paint.Join.ROUND
                color = oc
                alpha = (android.graphics.Color.alpha(oc) * ma).toInt().coerceIn(0, 255)
                clearShadowLayer()
            }
            canvas.drawTextOnPath(text, path, 0f, vOff, otp)
        }
        canvas.drawTextOnPath(text, path, 0f, vOff, tp)
        if (overlays && selectedTextId == obj.id) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f; color = 0x8842A5F5.toInt() }
            canvas.drawRect(-b.width() / 2f - size * .4f, -b.height() / 2f - size * .8f, b.width() / 2f + size * .4f, b.height() / 2f + size * .8f, p)
        }
        canvas.restore()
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
        var typedChars = text.length
        if (curveLive) {
            val kp = TextFxMotion.progress(curveFx, fxTime, fxLoop)
            // تایپ‌رایتر و کلمه‌به‌کلمه: حرف‌ها یکی‌یکی پیدا می‌شوند (قبلاً روی متن منحنی فقط محو می‌شد)
            if (curveFx == SubtitleEffect.TYPEWRITER && kp < 1f) typedChars = (kp * text.length).toInt()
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
        var colorIdx = 0
        val objStyle = obj.style
        val styleStep = when (objStyle?.kind) {
            PenColorStyle.Kind.RAINBOW -> 58f
            PenColorStyle.Kind.PALETTE -> 120f
            else -> 14f
        }
        val baseAlpha = tp.alpha
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val n = Character.charCount(cp)
            val ch = String(Character.toChars(cp))
            if (objStyle != null && curveFx == SubtitleEffect.NONE && !Character.isWhitespace(cp) && !isMarkCodePoint(cp)) {
                tp.color = (objStyle.colorAt(colorIdx * styleStep) and 0x00FFFFFF) or (baseAlpha shl 24)
                colorIdx++
            }
            val w = (0 until n).sumOf { widths[i + it].toDouble() }.toFloat()
            val mid = a + (w / total) * angleRad / 2f
            val x = radius * kotlin.math.sin(mid)
            val y = if (obj.curveAngle >= 0f) -radius * kotlin.math.cos(mid) + radius
                    else radius * kotlin.math.cos(mid) - radius
            canvas.save()
            canvas.translate(x, y)
            canvas.rotate(Math.toDegrees(mid.toDouble()).toFloat())
            if (ow > 0f && i < typedChars) {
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
            if (i < typedChars) canvas.drawText(ch, 0f, 0f, tp)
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
            if (s.relief3d) { FreeDesignShapes3D.draw(canvas, s, context, w, h); continue }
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
                else -> FreeDesignShapePaths.path(s.type, l, top, r, bot)?.let { canvas.drawPath(it, p) }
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
        val rot = stroke.rot3d
        // قلم مش‌دار چرخش را در Mini3D می‌گیرد؛ قلم معمولی با سه‌بعدی‌سازی چرخش را مثل ورق (در FreeDesignRelief)
        if (rot == null || FreeDesign3DRotate.usesSheet(stroke)) { drawStrokeInner(canvas, stroke, cutoff); return }
        Mini3D.userRot.set(rot)
        try { drawStrokeInner(canvas, stroke, cutoff) } finally { Mini3D.userRot.set(null) }
    }

    private fun drawStrokeInner(canvas: Canvas, stroke: DesignStroke, cutoff: Long?) {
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

        // خودِ قلم (با متریال اگر باشد) روی بومِ داده‌شده؛ سه‌بعدی‌سازی بعداً روی همین خروجی اعمال می‌شود
        val paintBase: (Canvas) -> Unit = { c ->
            var done = false
            val mat = stroke.material
            if (mat != null && strokePen.kind != PenKind.ERASER) {
                done = FreeDesignMaterials.drawWithMaterial(
                    context, c, width, height, pts, stroke.size, mat,
                    if (isAnimated) clockTime else -1L, stroke.style
                ) { cc, st ->
                    FreeDesignPens.animClockMs = clockTime
                    try {
                        FreeDesignPens.drawStyled(cc, pts, strokePen, st, stroke.size, drawAlpha.coerceIn(0, 255), Random(drawSeed))
                    } finally {
                        FreeDesignPens.animClockMs = -1L
                    }
                }
            }
            if (!done) {
                FreeDesignPens.animClockMs = clockTime
                try {
                    FreeDesignPens.drawStyled(
                        c, pts, strokePen, stroke.style,
                        stroke.size, drawAlpha.coerceIn(0, 255),
                        Random(drawSeed)
                    )
                } finally {
                    FreeDesignPens.animClockMs = -1L
                }
            }
        }

        val rel = stroke.relief
        if (rel != null && strokePen.kind != PenKind.ERASER) {
            val sheetRot = if (FreeDesign3DRotate.usesSheet(stroke)) stroke.rot3d else null
            val isLive = live.any { it === stroke }
            // ضربهٔ ثابت: نتیجه کش می‌شود (چرخاندن فقط ماتریس را عوض می‌کند)؛ قلم متحرک هر فریم تازه ساخته می‌شود
            val key: Any? = if (isAnimated) null else listOf(
                System.identityHashCode(stroke), pts.size, pts.first().x, pts.first().y,
                pts.last().x, pts.last().y, stroke.size, stroke.alpha, stroke.penId,
                stroke.style, stroke.material, width, height,
                // قلم مش‌دارِ ثابت چرخش را داخل رسم خودش می‌گیرد، پس باید در کلید کش باشد
                if (sheetRot == null) stroke.rot3d?.toList() else null
            )
            val ok = FreeDesignRelief.draw(
                canvas, width, height, pts, stroke.size, rel, sheetRot,
                lowQuality = (isAnimated && cutoff == null) || isLive || rotatingNow || playing,
                cacheKey = key, render = paintBase
            )
            if (ok) return
        }
        paintBase(canvas)
    }

    private fun mirrorFactors(): List<Pair<Int, Int>> = when (symmetry) {
        Symmetry.OFF -> listOf(1 to 1)
        Symmetry.HORIZONTAL -> listOf(1 to 1, -1 to 1)
        Symmetry.VERTICAL -> listOf(1 to 1, 1 to -1)
        Symmetry.QUAD -> listOf(1 to 1, -1 to 1, 1 to -1, -1 to -1)
    }

    private fun mapX(x: Float, f: Int): Float = if (f < 0) width - x else x
    private fun mapY(y: Float, f: Int): Float = if (f < 0) height - y else y

    // ======================= زوم و لمس چندگانه =======================

    /** زوم با دو یا چند انگشت؛ وقتی روشن است دو انگشت زوم/جابه‌جایی می‌کنند، وگرنه همزمان نقاشی می‌کنند. */
    var zoomEnabled: Boolean = false
        set(value) { field = value; if (!value) zoomGestureActive = false; invalidate() }
    var zoomScale: Float = 1f
        private set
    private var panX = 0f
    private var panY = 0f
    private var zoomGestureActive = false
    private var zInitDist = 1f
    private var zInitScale = 1f
    private var zInitCx = 0f
    private var zInitCy = 0f
    private var zInitPanX = 0f
    private var zInitPanY = 0f
    private val inverse = android.graphics.Matrix()

    /** پایان زوم/جابه‌جایی هنگام تغییر بوم یا بازنشانی. */
    fun resetZoom() {
        zoomScale = 1f; panX = 0f; panY = 0f; zoomGestureActive = false
        cacheDirty = true
        invalidate()
    }

    fun zoomTo(scale: Float) {
        val old = zoomScale
        val ns = scale.coerceIn(1f, 8f)
        // زوم حول مرکز بوم
        val cx = width / 2f; val cy = height / 2f
        val px = (cx - panX) / old; val py = (cy - panY) / old
        zoomScale = ns
        panX = cx - px * ns; panY = cy - py * ns
        clampPan()
        invalidate()
    }

    private fun clampPan() {
        panX = panX.coerceIn(width * (1f - zoomScale), 0f)
        panY = panY.coerceIn(height * (1f - zoomScale), 0f)
    }

    /** میانگین مرکز و فاصلهٔ همهٔ انگشت‌ها از مرکز (برای دو یا بیشتر از دو انگشت). */
    private fun centroid(e: MotionEvent, out: FloatArray) {
        var sx = 0f; var sy = 0f
        for (i in 0 until e.pointerCount) { sx += e.getX(i); sy += e.getY(i) }
        val cx = sx / e.pointerCount; val cy = sy / e.pointerCount
        var d = 0f
        for (i in 0 until e.pointerCount) d += hypot((e.getX(i) - cx).toDouble(), (e.getY(i) - cy).toDouble()).toFloat()
        out[0] = cx; out[1] = cy; out[2] = (d / e.pointerCount).coerceAtLeast(1f)
    }

    private val zTmp = FloatArray(3)

    private fun handleZoomGesture(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_DOWN -> {
                if (e.pointerCount >= 2) {
                    // انگشت اولی که شروع به کشیدن کرده بود لغو می‌شود تا با زوم قاطی نشود
                    live.clear(); liveByPointer.clear()
                    draggingLetters = false; shapeDragging = false; cutDragging = false
                    if (draggingDrawing) endDrawingDrag()
                    zoomGestureActive = true
                    centroid(e, zTmp)
                    zInitCx = zTmp[0]; zInitCy = zTmp[1]; zInitDist = zTmp[2]
                    zInitScale = zoomScale; zInitPanX = panX; zInitPanY = panY
                    invalidate()
                }
            }
            MotionEvent.ACTION_POINTER_UP -> {
                // با برداشتن یک انگشت، مبنای زوم از نو ثبت می‌شود تا بوم نپرد
                if (e.pointerCount - 1 >= 2) {
                    val skip = e.actionIndex
                    var sx = 0f; var sy = 0f; var n = 0
                    for (i in 0 until e.pointerCount) if (i != skip) { sx += e.getX(i); sy += e.getY(i); n++ }
                    val cx = sx / n; val cy = sy / n
                    var d = 0f
                    for (i in 0 until e.pointerCount) if (i != skip) d += hypot((e.getX(i) - cx).toDouble(), (e.getY(i) - cy).toDouble()).toFloat()
                    zInitCx = cx; zInitCy = cy; zInitDist = (d / n).coerceAtLeast(1f)
                    zInitScale = zoomScale; zInitPanX = panX; zInitPanY = panY
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (zoomGestureActive && e.pointerCount >= 2) {
                    centroid(e, zTmp)
                    val ns = (zInitScale * zTmp[2] / zInitDist).coerceIn(1f, 8f)
                    // نقطهٔ زیر مرکز انگشت‌ها در شروع، همچنان زیر مرکز بماند
                    val px = (zInitCx - zInitPanX) / zInitScale
                    val py = (zInitCy - zInitPanY) / zInitScale
                    zoomScale = ns
                    panX = zTmp[0] - px * ns
                    panY = zTmp[1] - py * ns
                    clampPan()
                    cacheDirty = true
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                zoomGestureActive = false
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        return true
    }

    override fun onTouchEvent(raw: MotionEvent): Boolean {
        val selectingText = tool == Tool.SELECT_TEXT && selectedTextId != null
        if (zoomEnabled && !playing && !selectingText && tool != Tool.ROTATE_3D && (raw.pointerCount >= 2 || zoomGestureActive)) {
            parent?.requestDisallowInterceptTouchEvent(true)
            return handleZoomGesture(raw)
        }
        if (zoomScale == 1f && panX == 0f && panY == 0f) return handleTouch(raw)
        // مختصات لمس از قاب صفحه به مختصات بوم برمی‌گردد
        val m = android.graphics.Matrix()
        m.postTranslate(-panX, -panY)
        m.postScale(1f / zoomScale, 1f / zoomScale)
        val ev = MotionEvent.obtain(raw)
        ev.transform(m)
        try { return handleTouch(ev) } finally { ev.recycle() }
    }

    // ---------- نقاشی همزمان با چند انگشت ----------
    private val liveByPointer = HashMap<Int, List<DesignStroke>>()

    private fun beginPenStroke(event: MotionEvent, index: Int) {
        val x = snapPoint(event.getX(index), guides.x)
        val y = snapPoint(event.getY(index), guides.y)
        val now = event.eventTime
        val gid = ++groupCounter
        val factors = mirrorFactors()
        val style = if (useDefaultPenStyle) FreeDesignColors.defaultFor(pen) else penStyle
        val pid = event.getPointerId(index)
        val list = ArrayList<DesignStroke>()
        for ((i, f) in factors.withIndex()) {
            list.add(DesignStroke(
                points = mutableListOf(StrokePoint(mapX(x, f.first), mapY(y, f.second), now, event.getPressure(index), FreeDesignStylusExtras.tiltOf(event, index), FreeDesignStylusExtras.orientOf(event, index))),
                // دانهٔ هر انگشت جدا است تا ضربه‌های همزمان یک‌شکل نشوند
                penId = pen.id, color = style.firstColor(), size = penSize, alpha = penAlpha,
                seed = now.toInt() + i * 7919 + pid * 104729, startTime = now, group = gid,
                layerId = activeLayerId, style = style,
                material = if (materialEnabled && pen.kind != PenKind.ERASER) materialSpec else null).also { s ->
                    if (reliefEnabled && pen.kind != PenKind.ERASER) s.relief = reliefSpec
                    if (FreeDesign3DRotate.is3D(pen) || s.relief != null) s.rot3d = rot3dDefault?.copyOf()
                })
        }
        live.addAll(list)
        liveByPointer[pid] = list
        redo.clear()
        soundTracks[pid] = SoundTrack(event.getX(index), event.getY(index), event.eventTime)
        onPenSoundStart?.invoke(pid, layerSounds[activeLayerId] ?: pen.id)
    }

    private fun finishPenStroke(pid: Int) {
        val list = liveByPointer.remove(pid) ?: return
        soundTracks.remove(pid)
        onPenSoundEnd?.invoke(pid)
        for (s in list) {
            if (s.points.size == 1) {
                val p0 = s.points[0]
                s.points.add(StrokePoint(p0.x + 0.4f, p0.y, p0.t + 16, p0.pressure, p0.tilt, p0.orient))
            }
            strokes.add(s)
            cacheCanvas?.let { drawStroke(it, s, null) }
            live.removeAll { it === s }
        }
        undoKinds.add('S')
        objectRedo.clear()
        redoKinds.clear()
        timelineDirty = true
        onStrokesChanged?.invoke()
    }

    // ======================= چرخش قلم‌های سه‌بعدی با لمس =======================

    private var rotTargets: List<DesignStroke> = emptyList()
    /** شکل‌های سه‌بعدی‌ای که همین حالا با لمس می‌چرخند. */
    private var rotShapeTargets: List<FreeDesignShape> = emptyList()
    /** متن‌های مستقلِ با قلم سه‌بعدی که همین حالا با لمس می‌چرخند. */
    private var rotTextTargets: List<FreeDesignTextObject> = emptyList()
    private var rotAll = false
    private var rotLastX = 0f
    private var rotLastY = 0f
    private var rotLastAngle = 0f

    private fun hit3D(x: Float, y: Float): DesignStroke? {
        val tolMin = 24f * resources.displayMetrics.density
        for (s in strokes.asReversed()) {
            if (!isLayerVisible(s.layerId) || isLayerLocked(s.layerId)) continue
            if (!FreeDesign3DRotate.canRotate(s)) continue
            if (distToPolyline(hitPoints(s), x, y) <= max(s.size * 1.4f, tolMin)) return s
        }
        return null
    }

    /**
     * متنِ مستقلِ با قلم سه‌بعدی زیر انگشت (از رو به زیر). لمس در دستگاه مختصاتِ خودِ متن
     * (مرکز و زاویهٔ متن) با جعبهٔ دور هندسهٔ حروف سنجیده می‌شود.
     */
    private fun hitText3D(x: Float, y: Float): FreeDesignTextObject? {
        val pad = 24f * resources.displayMetrics.density
        for (o in textObjects.asReversed()) {
            if (!canRotateText(o)) continue
            val geo = brushGeometryOf(o) ?: continue
            val dx = x - o.x
            val dy = y - o.y
            val r = Math.toRadians(-o.rotation.toDouble())
            val c = cos(r).toFloat()
            val sn = sin(r).toFloat()
            val lx = dx * c - dy * sn
            val ly = dx * sn + dy * c
            val m = max(pad, geo.strokeW)
            if (o.brush?.rot3d != null) {
                // چرخیده: ورق از جعبهٔ اولیه بیرون می‌زند؛ دایرهٔ دربرگیرنده برای لمس
                val rad = hypot(geo.maxX - geo.minX, geo.maxY - geo.minY) / 2f + m
                if (hypot(lx - (geo.minX + geo.maxX) / 2f, ly - (geo.minY + geo.maxY) / 2f) <= rad) return o
                continue
            }
            if (lx >= geo.minX - m && lx <= geo.maxX + m && ly >= geo.minY - m && ly <= geo.maxY + m) return o
        }
        return null
    }

    /**
     * جای دیدنیِ ضربه برای تشخیص لمس: قلم سه‌بعدیِ متحرکِ چرخیده روی صفحه جابه‌جا می‌شود
     * (مسیرش در رسم دور مرکز ضربه می‌چرخد)، پس لمس باید با همان مسیرِ چرخیده سنجیده شود.
     */
    private fun hitPoints(s: DesignStroke): List<StrokePoint> {
        val rot = s.rot3d ?: return s.points
        if (s.points.isEmpty() || !FreeDesign3DRotate.isAnimated3D(FreeDesignPens.byId(s.penId))) return s.points
        val c = FreeDesign3DRotate.centerOf(s.points)
        return FreeDesign3DRotate.projectPoints(s.points, rot, c[0], c[1])
    }

    /** نزدیک‌ترین شکل سه‌بعدی زیر انگشت (از رو به زیر)؛ شکل تخت چرخش‌پذیر نیست. */
    private fun hitShape3D(x: Float, y: Float): FreeDesignShape? {
        val tol = 18f * resources.displayMetrics.density
        for (sh in shapes.asReversed()) {
            if (!sh.relief3d || !sh.visible || sh.locked || !isLayerVisible(sh.layerId) || isLayerLocked(sh.layerId)) continue
            val hit = when (sh.type) {
                FreeDesignShapeType.LINE, FreeDesignShapeType.ARROW -> {
                    val pts = listOf(StrokePoint(sh.x1, sh.y1, 0L), StrokePoint(sh.x2, sh.y2, 0L))
                    distToPolyline(pts, x, y) <= tol
                }
                else -> {
                    // مرکز و شعاع شکل (بعد از چرخش هم داخل همین دایره می‌ماند)
                    val cx = (sh.x1 + sh.x2) / 2f
                    val cy = (sh.y1 + sh.y2) / 2f
                    val rad = hypot(abs(sh.x2 - sh.x1), abs(sh.y2 - sh.y1)) / 2f + tol
                    hypot(x - cx, y - cy) <= rad
                }
            }
            if (hit) return sh
        }
        return null
    }

    private fun pairAngle(e: MotionEvent): Float =
        atan2((e.getY(1) - e.getY(0)).toDouble(), (e.getX(1) - e.getX(0)).toDouble()).toFloat()

    private fun applyRot3d(yaw: Float, pitch: Float, roll: Float) {
        for (s in rotTargets) s.rot3d = FreeDesign3DRotate.rotated(s.rot3d, yaw, pitch, roll)
        for (sh in rotShapeTargets) sh.rot3d = FreeDesign3DRotate.rotated(sh.rot3d, yaw, pitch, roll)
        for (t in rotTextTargets) {
            val b = t.brush ?: continue
            t.brush = b.copy(rot3d = FreeDesign3DRotate.rotated(b.rotArray(), yaw, pitch, roll).toList())
        }
        if (rotAll) rot3dDefault = FreeDesign3DRotate.rotated(rot3dDefault, yaw, pitch, roll)
        cacheDirty = true
        invalidate()
    }

    /**
     * یک انگشت: کشیدن در هر جهت، قلم را مثل ترک‌بال می‌چرخاند. دو انگشت: چرخش در صفحه (محور Z).
     * شروع لمس روی یک قلم سه‌بعدی = فقط همان؛ لمس جای خالی = همهٔ قلم‌های سه‌بعدی (و پیش‌فرضِ قلم‌های تازه).
     */
    private fun handleRotate3d(e: MotionEvent): Boolean {
        parent?.requestDisallowInterceptTouchEvent(true)
        val k = 0.010f
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // متن مستقلِ با قلم سه‌بعدی بالای ضربه‌ها کشیده می‌شود؛ پس اول آن بررسی می‌شود
                val hitTx = hitText3D(e.x, e.y)
                val hit = if (hitTx == null) hit3D(e.x, e.y) else null
                // اگر روی قلم نبود، شاید روی یک شکل سه‌بعدی باشد
                val hitSh = if (hit == null && hitTx == null) hitShape3D(e.x, e.y) else null
                rotAll = hit == null && hitSh == null && hitTx == null
                rotTextTargets = when {
                    hitTx != null -> textObjects.filter {
                        canRotateText(it) && (it === hitTx || (hitTx.link != 0 && it.link == hitTx.link))
                    }
                    hit != null -> textObjects.filter { hit.link != 0 && it.link == hit.link && canRotateText(it) }
                    hitSh != null -> textObjects.filter { hitSh.link != 0 && it.link == hitSh.link && canRotateText(it) }
                    else -> textObjects.filter { canRotateText(it) }
                }
                rotTargets = if (hitTx != null) {
                    emptyList()
                } else if (hit != null) {
                    strokes.filter { it === hit || (it.group != 0 && it.group == hit.group) }
                } else if (hitSh != null) {
                    emptyList()
                } else {
                    strokes.filter {
                        isLayerVisible(it.layerId) && !isLayerLocked(it.layerId) &&
                            FreeDesign3DRotate.canRotate(it)
                    }
                }
                rotShapeTargets = when {
                    hitTx != null -> emptyList()
                    hitSh != null -> shapes.filter {
                        it.relief3d && (it === hitSh || (hitSh.link != 0 && it.link == hitSh.link))
                    }
                    hit != null -> shapes.filter {
                        it.relief3d && hit.link != 0 && it.link == hit.link
                    }
                    else -> shapes.filter {
                        it.relief3d && it.visible && !it.locked &&
                            isLayerVisible(it.layerId) && !isLayerLocked(it.layerId)
                    }
                }
                rotLastX = e.x; rotLastY = e.y
                rotatingNow = true
            }
            MotionEvent.ACTION_POINTER_DOWN -> if (e.pointerCount == 2) rotLastAngle = pairAngle(e)
            MotionEvent.ACTION_MOVE -> {
                if (e.pointerCount >= 2) {
                    val a = pairAngle(e)
                    var d = a - rotLastAngle
                    val pi = Math.PI.toFloat()
                    while (d > pi) d -= 2f * pi
                    while (d < -pi) d += 2f * pi
                    rotLastAngle = a
                    applyRot3d(0f, 0f, -d)
                } else {
                    val dx = e.x - rotLastX
                    val dy = e.y - rotLastY
                    rotLastX = e.x; rotLastY = e.y
                    if (abs(dx) > 0f || abs(dy) > 0f) applyRot3d(dx * k, dy * k, 0f)
                }
            }
            MotionEvent.ACTION_POINTER_UP -> {
                val i = if (e.actionIndex == 0) 1 else 0
                if (i < e.pointerCount) { rotLastX = e.getX(i); rotLastY = e.getY(i) }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                if (rotTargets.isNotEmpty() || rotShapeTargets.isNotEmpty() || rotTextTargets.isNotEmpty() || rotAll) onStrokesChanged?.invoke()
                rotTargets = emptyList()
                rotShapeTargets = emptyList()
                rotTextTargets = emptyList()
                // با رها شدن انگشت، کیفیت کامل دوباره ساخته می‌شود
                rotatingNow = false
                cacheDirty = true
                invalidate()
            }
        }
        return true
    }

    /** چرخش همهٔ قلم‌های سه‌بعدی و پیش‌فرض را به حالت اول برمی‌گرداند. */
    fun resetRotate3d() {
        for (s in strokes) s.rot3d = null
        for (sh in shapes) sh.rot3d = null
        for (t in textObjects) { val b = t.brush; if (b != null && b.rot3d != null) t.brush = b.copy(rot3d = null) }
        rot3dDefault = null
        cacheDirty = true
        onStrokesChanged?.invoke()
        invalidate()
    }

    private fun handleTouch(event: MotionEvent): Boolean {
        if (playing) return true
        if (tool == Tool.ROTATE_3D) return handleRotate3d(event)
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
                        selectedTextObj()?.let { o ->
                            val m = handleHit(o, x0, y0)
                            if (m != HandleMode.NONE) {
                                handleMode = m
                                pushObjectHistory()
                                handleInitScale = o.scale
                                handleInitDist = max(1f, hypot((x0 - o.x).toDouble(), (y0 - o.y).toDouble()).toFloat())
                                tapHitId = null; tapMoved = true; tapWasSelected = false
                                invalidate(); return true
                            }
                        }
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
                                dragRawX = hit.x; dragRawY = hit.y
                            }
                        } else if (scriptMode && letters.isNotEmpty() && !isLayerLocked(1)) {
                            dragNeedsHistory = true
                            draggingLetters = true; dragLastX = x0; dragLastY = y0
                        }
                        invalidate(); return true
                    }
                    Tool.CUT -> {
                        cutDragging = true
                        cutStartX = x0; cutStartY = y0; cutCurX = x0; cutCurY = y0
                        invalidate(); return true
                    }
                    Tool.JOIN -> {
                        joinTap(x0, y0)
                        invalidate(); return true
                    }
                    Tool.LINE, Tool.RECTANGLE, Tool.OVAL, Tool.ARROW, Tool.SHAPE -> {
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
                            live.clear()
                            liveByPointer.clear()
                            beginPenStroke(event, 0)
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
                if (handleMode != HandleMode.NONE) {
                    val o = selectedTextObj()
                    if (o != null) {
                        if (handleMode == HandleMode.ROTATE) {
                            var a = Math.toDegrees(atan2((y0 - o.y).toDouble(), (x0 - o.x).toDouble())).toFloat() + 90f
                            while (a > 180f) a -= 360f
                            while (a <= -180f) a += 360f
                            val near = Math.round(a / 15f) * 15f
                            if (abs(a - near) < 4f) a = near
                            o.rotation = a
                            handleLabel = "${a.toInt()}°"
                        } else {
                            val d = hypot((x0 - o.x).toDouble(), (y0 - o.y).toDouble()).toFloat()
                            o.scale = (handleInitScale * d / handleInitDist).coerceIn(.15f, 8f)
                            handleLabel = "×" + String.format(java.util.Locale.US, "%.2f", o.scale)
                        }
                        invalidate()
                    }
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
                        // چسبیدن به مرکز و لبه‌های بوم (خط راهنمای صورتی)؛ موقعیت خام جدا نگه داشته می‌شود تا چسبندگی گیر نکند
                        dragRawX += x0 - dragLastX; dragRawY += y0 - dragLastY
                        var nx = dragRawX; var ny = dragRawY
                        val th = 8f * resources.displayMetrics.density / zoomScale.coerceAtLeast(0.2f)
                        val (hw, hh) = textHalfExtent(obj)
                        val cx = width / 2f; val cy = height / 2f
                        smartGuideX = null; smartGuideY = null
                        if (abs(nx - cx) < th) { nx = cx; smartGuideX = cx }
                        else if (abs(nx - hw) < th) { nx = hw; smartGuideX = 0f }
                        else if (abs(nx + hw - width) < th) { nx = width - hw; smartGuideX = width.toFloat() }
                        if (abs(ny - cy) < th) { ny = cy; smartGuideY = cy }
                        else if (abs(ny - hh) < th) { ny = hh; smartGuideY = 0f }
                        else if (abs(ny + hh - height) < th) { ny = height - hh; smartGuideY = height.toFloat() }
                        obj.x = nx; obj.y = ny
                    } else {
                        letterOffsetX += x0 - dragLastX; letterOffsetY += y0 - dragLastY
                    }
                    dragLastX = x0; dragLastY = y0; invalidate(); return true
                }
                if (cutDragging) {
                    cutCurX = x0; cutCurY = y0
                    invalidate(); return true
                }
                if (isShapeTool()) {
                    if (shapeDragging) {
                        shapeCurX = snapPoint(x0, guides.x); shapeCurY = snapPoint(y0, guides.y)
                    }
                    invalidate(); return true
                }
                if (liveByPointer.isNotEmpty()) {
                    // لمس چندگانه: هر انگشت ضربهٔ خودش را همزمان می‌کشد
                    val factors = mirrorFactors()
                    for (pi in 0 until event.pointerCount) {
                        val list = liveByPointer[event.getPointerId(pi)] ?: continue
                        val pr = event.getPressure(pi)
                        soundTracks[event.getPointerId(pi)]?.let { tr ->
                            val nx = event.getX(pi); val ny = event.getY(pi); val nt = event.eventTime
                            val dt = (nt - tr.t).coerceAtLeast(1L)
                            if (dt >= 16L) {
                                val dist = hypot((nx - tr.x).toDouble(), (ny - tr.y).toDouble()).toFloat()
                                onPenSoundMove?.invoke(event.getPointerId(pi), dist / dt * 1000f / resources.displayMetrics.density, pr)
                                tr.x = nx; tr.y = ny; tr.t = nt
                            }
                        }
                        for (h in 0 until event.historySize) {
                            val hx = snapPoint(event.getHistoricalX(pi, h), guides.x)
                            val hy = snapPoint(event.getHistoricalY(pi, h), guides.y)
                            val ht = event.getHistoricalEventTime(h)
                            for ((i, f) in factors.withIndex()) list[i].points.add(StrokePoint(mapX(hx, f.first), mapY(hy, f.second), ht, event.getHistoricalPressure(pi, h), FreeDesignStylusExtras.tiltOfH(event, pi, h), FreeDesignStylusExtras.orientOfH(event, pi, h)))
                        }
                        val x = snapPoint(event.getX(pi), guides.x); val y = snapPoint(event.getY(pi), guides.y)
                        for ((i, f) in factors.withIndex()) list[i].points.add(StrokePoint(mapX(x, f.first), mapY(y, f.second), event.eventTime, pr, FreeDesignStylusExtras.tiltOf(event, pi), FreeDesignStylusExtras.orientOf(event, pi)))
                    }
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (tool == Tool.DRAW && !isLayerLocked(activeLayerId)) {
                    beginPenStroke(event, event.actionIndex)
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (tool == Tool.DRAW) {
                    finishPenStroke(event.getPointerId(event.actionIndex))
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                if (draggingDrawing) endDrawingDrag()
                tapHitId = null
                handleMode = HandleMode.NONE; handleLabel = null
                smartGuideX = null; smartGuideY = null
                draggingLetters = false
                shapeDragging = false
                cutDragging = false
                live.clear()
                liveByPointer.clear()
                soundTracks.clear()
                onPenSoundCancel?.invoke()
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
                if (handleMode != HandleMode.NONE) {
                    handleMode = HandleMode.NONE; handleLabel = null
                    invalidate(); onLettersMoved?.invoke()
                    return true
                }
                smartGuideX = null; smartGuideY = null
                val tappedId = tapHitId
                tapHitId = null
                if (tool == Tool.SELECT_TEXT && tappedId != null && tapWasSelected && !tapMoved) {
                    textObjects.firstOrNull { it.id == tappedId }?.let { onTextTapped?.invoke(it) }
                }
                if (draggingLetters) {
                    draggingLetters = false; dragNeedsHistory = false; onLettersMoved?.invoke()
                } else if (cutDragging) {
                    cutDragging = false
                    finishCut(x0, y0)
                } else if (isShapeTool()) {
                    val wasDragging = shapeDragging
                    shapeDragging = false
                    val x = snapPoint(x0, guides.x); val y = snapPoint(y0, guides.y)
                    if (wasDragging && (abs(x-shapeStartX) > 2f || abs(y-shapeStartY) > 2f))
                        addShape(activeShapeType(), shapeStartX, shapeStartY, x, y)
                } else if (liveByPointer.isNotEmpty()) {
                    for (pid in liveByPointer.keys.toList()) finishPenStroke(pid)
                    live.clear()
                }
                invalidate(); return true
            }
        }
        return super.onTouchEvent(event)
    }
}
