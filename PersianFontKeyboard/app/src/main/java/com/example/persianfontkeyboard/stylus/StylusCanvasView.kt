package com.example.persianfontkeyboard.stylus

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import com.example.persianfontkeyboard.AppLang
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** اطلاعات زندهٔ قلم برای نوار وضعیت. */
data class StylusLive(
    val tool: String,
    val rawPressure: Float,
    val pressure: Float,
    val tiltDeg: Float,
    val orientationDeg: Float,
    val speed: Float,
    val buttons: Int,
    val hoverDistance: Float,
    val down: Boolean
)

/** آنچه در این نشست از سخت‌افزار دیده شده (برای صفحهٔ «اطلاعات قلم»). */
data class StylusObserved(
    val stylusSeen: Boolean,
    val eraserEndSeen: Boolean,
    val tiltSeen: Boolean,
    val buttonSeen: Boolean,
    val hoverSeen: Boolean,
    val maxPressure: Float
)

/** یک خط کشیده‌شده (برای بازسازی، برگرداندن و تشخیص دست‌خط). */
class InkStroke(
    val cfg: StylusConfig,
    val eraser: Boolean,
    val eraserSize: Float,
    val layer: Int = 0,
    /** خطِ قرینه (آینه‌شدهٔ خط اصلی). */
    val flipX: Boolean = false,
    val flipY: Boolean = false
) {
    val mirrored: Boolean get() = flipX || flipY
    val pts = ArrayList<InkPoint>()
}

/** وضعیت یک لایه. */
class LayerInfo(var visible: Boolean = true, var locked: Boolean = false)

/**
 * بوم «سامانه قلم نوری».
 *  • فشار، شیب و سرعت قلم روی ضخامت/شفافیت اثر می‌گذارد؛ مداد و قلم‌مو بافت دانه‌دار دارند.
 *  • ته قلم، دکمهٔ کنار قلم، نشانگر شناور، رد کف دست و حالت انگشت.
 *  • ۴ لایه (نمایش/قفل)، پاک‌کن پیکسلی و پاک‌کن خطی، تاریخچهٔ نامحدود بر پایهٔ عملیات.
 *  • تشخیص شکل (خط/دایره/مستطیل) با نگه‌داشتن قلم، تصویر پس‌زمینه برای حاشیه‌نویسی.
 */
class StylusCanvasView(context: Context) : View(context) {

    companion object {
        /** اندازهٔ ثابت صفحهٔ منطقی (نسبت A4)، مستقل از چرخش گوشی. */
        const val PAGE_W = 1600
        const val PAGE_H = 2263
        const val LAYER_COUNT = 4
        private const val SNAP_HOLD_MS = 600L
    }

    private enum class Mode { NONE, DRAW, ERASE, ERASE_STROKE, PICK, PAN }

    var settings: StylusSettings = StylusSettings()
        set(value) {
            field = value
            invalidate()
        }

    var onLive: ((StylusLive) -> Unit)? = null
    var onHistoryChanged: (() -> Unit)? = null
    var onColorPicked: ((Int) -> Unit)? = null

    /** وقتی روی لایهٔ مخفی/قفل‌شده می‌خواهند بکشند. */
    var onBlocked: (() -> Unit)? = null

    /** ابزار پاک‌کنِ روی صفحه (برای انگشت یا قلم‌هایی که ته‌قلم/دکمه ندارند). ذخیره نمی‌شود. */
    var forceEraser: EraserKind? = null

    val layers: Array<LayerInfo> = Array(LAYER_COUNT) { LayerInfo() }
    var activeLayer = 0

    private val page: Bitmap = Bitmap.createBitmap(PAGE_W, PAGE_H, Bitmap.Config.ARGB_8888)
    private val pageCanvas = Canvas(page)
    private var base: Bitmap? = null

    /** تصویر پس‌زمینه (حاشیه‌نویسی روی اسکرین‌شات/عکس)؛ زیر همهٔ لایه‌هاست. */
    var backgroundImage: Bitmap? = null
        private set

    private val store = StrokeStore<InkStroke>()
    private val pendingErase = HashSet<InkStroke>()

    // نمایش
    private val viewMatrix = Matrix()
    private val inverse = Matrix()
    private var fitScale = 1f
    private val tmp = FloatArray(2)
    private val values = FloatArray(9)
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val cursorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f }
    private val shadowPaint = Paint().apply { color = 0x33000000 }

    // وضعیت ورودی
    private var drawPointerId = -1
    private var activeStroke: InkStroke? = null
    private var renderer: StrokeRenderer? = null
    private val mirrors = ArrayList<Pair<InkStroke, StrokeRenderer?>>()

    /** حالت رسم قرینه؛ روی خط‌های بعدی اثر دارد. */
    var symmetry = SymmetryMode.NONE
        set(value) {
            field = value
            invalidate()
        }
    private val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x883F8CFF.toInt()
        strokeWidth = 3f
        pathEffect = android.graphics.DashPathEffect(floatArrayOf(18f, 14f), 0f)
        style = Paint.Style.STROKE
    }
    private var lastSmoothed: InkPoint? = null
    private var lastRaw: InkPoint? = null
    private var strokeIsFinger = false
    private var mode = Mode.NONE
    private var panLastX = 0f
    private var panLastY = 0f
    private val ignoredIds = HashSet<Int>()

    private var stylusDown = false
    private var stylusHovering = false
    private var lastStylusEventTime = 0L
    private var hoverX = 0f
    private var hoverY = 0f
    private var hoverVisible = false

    // پاک‌کن خطی: نشانگر
    private var eraserCursor = false
    private var eraserCursorX = 0f
    private var eraserCursorY = 0f
    private var eraserCursorRadiusPage = 12f

    // تشخیص شکل
    private val holdHandler = Handler(Looper.getMainLooper())
    private val holdRunnable = Runnable { trySnap() }
    private var holdAnchorX = 0f
    private var holdAnchorY = 0f
    private var snapped = false

    // حرکت انگشت‌ها
    private var gesturePrevCount = 0
    private var gesturePrevCx = 0f
    private var gesturePrevCy = 0f
    private var gesturePrevSpan = 0f

    // مشاهدات سخت‌افزار
    private var seenStylus = false
    private var seenEraserEnd = false
    private var seenTilt = false
    private var seenButton = false
    private var seenHover = false
    private var maxPressureSeen = 0f

    init {
        isFocusable = true
        setLayerType(LAYER_TYPE_HARDWARE, null)
    }

    // ------------------------------------------------------------------ نمایش و ماتریس

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        fitToView()
    }

    override fun onDetachedFromWindow() {
        holdHandler.removeCallbacks(holdRunnable)
        super.onDetachedFromWindow()
    }

    /** صفحه را وسط و کامل در دید می‌گذارد. */
    fun fitToView() {
        if (width <= 0 || height <= 0) return
        fitScale = min(width.toFloat() / PAGE_W, height.toFloat() / PAGE_H)
        viewMatrix.reset()
        viewMatrix.postScale(fitScale, fitScale)
        viewMatrix.postTranslate((width - PAGE_W * fitScale) / 2f, (height - PAGE_H * fitScale) / 2f)
        updateInverse()
        invalidate()
    }

    fun zoomBy(factor: Float) {
        applyScale(factor, width / 2f, height / 2f)
        invalidate()
    }

    private fun currentScale(): Float {
        viewMatrix.getValues(values)
        return values[Matrix.MSCALE_X]
    }

    private fun applyScale(factor: Float, px: Float, py: Float) {
        val s = currentScale()
        if (s <= 0f) return
        val target = (s * factor).coerceIn(fitScale * 0.5f, fitScale * 12f)
        val f = target / s
        viewMatrix.postScale(f, f, px, py)
        updateInverse()
    }

    private fun updateInverse() {
        viewMatrix.invert(inverse)
    }

    private fun toPage(x: Float, y: Float): FloatArray {
        tmp[0] = x
        tmp[1] = y
        inverse.mapPoints(tmp)
        return tmp
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(0xFF6E6E73.toInt())
        canvas.save()
        canvas.concat(viewMatrix)
        canvas.drawRect(6f, 8f, PAGE_W + 6f, PAGE_H + 8f, shadowPaint)
        StylusPaper.draw(canvas, settings.paper, PAGE_W, PAGE_H)
        backgroundImage?.let { StylusPaper.drawFit(canvas, it, PAGE_W, PAGE_H) }
        canvas.drawBitmap(page, 0f, 0f, bitmapPaint)
        renderer?.drawLive(canvas)
        if (renderer != null) mirrors.forEach { it.second?.drawLive(canvas) }
        if (symmetry == SymmetryMode.VERTICAL || symmetry == SymmetryMode.QUAD)
            canvas.drawLine(PAGE_W / 2f, 0f, PAGE_W / 2f, PAGE_H.toFloat(), guidePaint)
        if (symmetry == SymmetryMode.HORIZONTAL || symmetry == SymmetryMode.QUAD)
            canvas.drawLine(0f, PAGE_H / 2f, PAGE_W.toFloat(), PAGE_H / 2f, guidePaint)
        canvas.restore()

        if (settings.hoverCursor && hoverVisible && !stylusDown) {
            val r = max(3f, settings.cfg.baseSize * currentScale() * 0.5f)
            cursorPaint.color = 0xFF000000.toInt()
            canvas.drawCircle(hoverX, hoverY, r + 1f, cursorPaint)
            cursorPaint.color = 0xFFFFFFFF.toInt()
            canvas.drawCircle(hoverX, hoverY, r, cursorPaint)
        }
        if (eraserCursor) {
            val r = max(4f, eraserCursorRadiusPage * currentScale())
            cursorPaint.color = 0xFFE53935.toInt()
            canvas.drawCircle(eraserCursorX, eraserCursorY, r, cursorPaint)
        }
    }

    // ------------------------------------------------------------------ تاریخچه و لایه‌ها

    val canUndo: Boolean get() = store.canUndo
    val canRedo: Boolean get() = store.canRedo

    /** آیا هیچ نوشته‌ای (خط یا تصویر ذخیره‌شدهٔ قبلی) روی صفحه نیست؟ */
    val isEmpty: Boolean get() = store.items.isEmpty() && base == null

    fun undo() {
        if (activeStroke != null) return
        if (store.undo()) {
            rebuild()
            onHistoryChanged?.invoke()
        }
    }

    fun redo() {
        if (activeStroke != null) return
        if (store.redo()) {
            rebuild()
            onHistoryChanged?.invoke()
        }
    }

    /** همهٔ صفحه (خط‌ها، تصویر ذخیره‌شده و پس‌زمینه) پاک می‌شود. */
    fun clearAll() {
        cancelActiveStroke()
        store.clear()
        pendingErase.clear()
        base = null
        backgroundImage = null
        rebuild()
        onHistoryChanged?.invoke()
    }

    /** برای رفتن به صفحهٔ دیگر: همه‌چیز پاک می‌شود (بدون اعلان)؛ لایه‌ها به حالت عادی برمی‌گردند. */
    fun resetDocument() {
        cancelActiveStroke()
        store.clear()
        pendingErase.clear()
        base = null
        backgroundImage = null
        for (l in layers) {
            l.visible = true
            l.locked = false
        }
        activeLayer = 0
        rebuild()
        onHistoryChanged?.invoke()
    }

    fun layerStrokeCount(layer: Int): Int = store.items.count { it.layer == layer && !it.eraser }

    fun setLayerVisible(layer: Int, visible: Boolean) {
        layers[layer].visible = visible
        rebuild()
    }

    fun setLayerLocked(layer: Int, locked: Boolean) {
        layers[layer].locked = locked
    }

    /** خط‌های یک لایه حذف می‌شوند (قابل برگرداندن). */
    fun clearLayer(layer: Int) {
        if (activeStroke != null) return
        val targets = store.items.filter { it.layer == layer }
        if (targets.isEmpty()) return
        store.remove(targets)
        rebuild()
        onHistoryChanged?.invoke()
    }

    /** تصویر ذخیره‌شدهٔ قبلی را به‌عنوان لایهٔ زیرین می‌گذارد (برگرداندن فقط خط‌های جدید را برمی‌گرداند). */
    fun loadBase(bitmap: Bitmap) {
        base = if (bitmap.width == PAGE_W && bitmap.height == PAGE_H) bitmap
        else Bitmap.createScaledBitmap(bitmap, PAGE_W, PAGE_H, true)
        rebuild()
        onHistoryChanged?.invoke()
    }

    fun setBackgroundImage(bitmap: Bitmap?) {
        backgroundImage = bitmap
        invalidate()
    }

    /**
     * نسخهٔ بدون پس‌زمینهٔ نقاشی (برای ذخیرهٔ خودکار). لایه‌های مخفی هم ذخیره می‌شوند،
     * وگرنه با رفتن به صفحهٔ دیگر یا بستن برنامه برای همیشه از بین می‌رفتند.
     */
    fun snapshotInk(): Bitmap {
        val hidden = layers.filter { !it.visible }
        if (hidden.isEmpty()) return page.copy(Bitmap.Config.ARGB_8888, false)
        hidden.forEach { it.visible = true }
        rebuild()
        val copy = page.copy(Bitmap.Config.ARGB_8888, false)
        hidden.forEach { it.visible = false }
        rebuild()
        return copy
    }

    /** نوشته‌های ذخیره‌شدهٔ قبلی (که بعد از بازکردن دوباره در «لایه ۱» می‌نشینند). */
    val hasSavedInk: Boolean get() = base != null

    /** نوشته‌های ذخیره‌شدهٔ قبلی پاک می‌شوند (قابل برگشت نیست). */
    fun clearSavedInk() {
        base = null
        rebuild()
        onHistoryChanged?.invoke()
    }

    /** خروجی نهایی: با کاغذ و تصویر پس‌زمینه، یا فقط نوشته‌ها با زمینهٔ شفاف. */
    fun exportBitmap(transparent: Boolean): Bitmap {
        val out = Bitmap.createBitmap(PAGE_W, PAGE_H, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        if (!transparent) {
            StylusPaper.draw(c, settings.paper, PAGE_W, PAGE_H)
            backgroundImage?.let { StylusPaper.drawFit(c, it, PAGE_W, PAGE_H) }
        }
        c.drawBitmap(page, 0f, 0f, null)
        return out
    }

    /** فقط ناحیهٔ نوشته‌شده (با حاشیه)، با زمینهٔ شفاف؛ برای ساخت استیکر. صفحهٔ خالی ← null. */
    fun contentBitmap(padding: Int = 24): Bitmap? {
        val row = IntArray(PAGE_W)
        var top = -1
        var bottom = -1
        var left = PAGE_W
        var right = -1
        for (y in 0 until PAGE_H) {
            page.getPixels(row, 0, PAGE_W, 0, y, PAGE_W, 1)
            var rowHas = false
            for (x in 0 until PAGE_W) {
                if ((row[x] ushr 24) > 8) {
                    rowHas = true
                    if (x < left) left = x
                    if (x > right) right = x
                }
            }
            if (rowHas) {
                if (top < 0) top = y
                bottom = y
            }
        }
        if (top < 0) return null
        val l = max(0, left - padding)
        val t = max(0, top - padding)
        val r = min(PAGE_W - 1, right + padding)
        val b = min(PAGE_H - 1, bottom + padding)
        return Bitmap.createBitmap(page, l, t, r - l + 1, b - t + 1)
    }

    /** نقطه‌های خط‌های قابل‌تشخیص: لایهٔ فعالِ نمایان، بدون پاک‌کن، به ترتیب کشیدن. */
    fun inkForRecognition(): List<List<InkPoint>> =
        store.items.filter { it.layer == activeLayer && !it.eraser && !it.mirrored && layers[it.layer].visible }
            .map { it.pts.toList() }

    fun observed(): StylusObserved =
        StylusObserved(seenStylus, seenEraserEnd, seenTilt, seenButton, seenHover, maxPressureSeen)

    private fun replay(c: Canvas, s: InkStroke) {
        val r = StrokeRenderer(c, s, false)
        for (p in s.pts) r.add(p)
        r.finish()
    }

    private fun rebuild() {
        page.eraseColor(Color.TRANSPARENT)
        if (layers[0].visible) base?.let { pageCanvas.drawBitmap(it, 0f, 0f, null) }
        var scratch: Bitmap? = null
        for (li in 0 until LAYER_COUNT) {
            if (!layers[li].visible) continue
            val ls = store.items.filter { it.layer == li && it !in pendingErase }
            if (ls.isEmpty()) continue
            if (li > 0 && ls.any { it.eraser }) {
                // پاک‌کنِ یک لایه نباید لایه‌های زیرین را پاک کند ← جدا رسم و سپس ترکیب
                val sc = scratch ?: Bitmap.createBitmap(PAGE_W, PAGE_H, Bitmap.Config.ARGB_8888).also { scratch = it }
                sc.eraseColor(Color.TRANSPARENT)
                val c = Canvas(sc)
                for (s in ls) replay(c, s)
                pageCanvas.drawBitmap(sc, 0f, 0f, null)
            } else {
                for (s in ls) replay(pageCanvas, s)
            }
        }
        scratch?.recycle()
        invalidate()
    }

    // ------------------------------------------------------------------ رویدادها

    private fun isStylusTool(tool: Int) =
        tool == MotionEvent.TOOL_TYPE_STYLUS || tool == MotionEvent.TOOL_TYPE_ERASER

    private fun isPenLike(tool: Int) = isStylusTool(tool) || tool == MotionEvent.TOOL_TYPE_MOUSE

    private fun toolName(tool: Int): String = when (tool) {
        MotionEvent.TOOL_TYPE_STYLUS -> AppLang.t("قلم نوری", "Stylus")
        MotionEvent.TOOL_TYPE_ERASER -> AppLang.t("ته قلم (پاک‌کن)", "Pen eraser end")
        MotionEvent.TOOL_TYPE_MOUSE -> AppLang.t("ماوس", "Mouse")
        MotionEvent.TOOL_TYPE_FINGER -> AppLang.t("انگشت", "Finger")
        else -> AppLang.t("نامشخص", "Unknown")
    }

    private fun effectiveFingerMode(): FingerMode {
        val m = settings.fingerMode
        return if (m == FingerMode.DRAW && settings.autoStylusOnly && seenStylus) FingerMode.PAN else m
    }

    private fun stylusButtonDown(e: MotionEvent): Boolean =
        (e.buttonState and (MotionEvent.BUTTON_STYLUS_PRIMARY or MotionEvent.BUTTON_STYLUS_SECONDARY)) != 0

    private fun haptic() {
        if (settings.haptics) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val idx = e.actionIndex
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (e.actionMasked == MotionEvent.ACTION_DOWN && settings.lowLatency) requestUnbufferedDispatch(e)
                val tool = e.getToolType(idx)
                if (isPenLike(tool)) {
                    if (isStylusTool(tool)) {
                        lastStylusEventTime = e.eventTime
                        seenStylus = true
                        if (tool == MotionEvent.TOOL_TYPE_ERASER) seenEraserEnd = true
                        if (stylusButtonDown(e)) seenButton = true
                    }
                    if (strokeIsFinger) cancelActiveStroke()
                    gesturePrevCount = 0
                    if (drawPointerId == -1) beginPenInteraction(e, idx)
                } else {
                    onFingerDown(e, idx)
                }
            }

            MotionEvent.ACTION_MOVE -> {
                if (drawPointerId != -1) {
                    val i = e.findPointerIndex(drawPointerId)
                    if (i >= 0) handleDrawMove(e, i)
                }
                if (gestureAllowed(e)) handleGestureMove(e)
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val pid = e.getPointerId(idx)
                ignoredIds.remove(pid)
                gesturePrevCount = 0
                if (pid == drawPointerId) finishInteraction()
                if (e.actionMasked == MotionEvent.ACTION_UP) {
                    stylusDown = false
                    ignoredIds.clear()
                    if (drawPointerId != -1) finishInteraction()
                }
            }

            MotionEvent.ACTION_CANCEL -> {
                if (strokeIsFinger) cancelActiveStroke() else finishInteraction()
                stylusDown = false
                gesturePrevCount = 0
                ignoredIds.clear()
            }
        }
        return true
    }

    // ----- انگشت

    private fun fingerAllowed(e: MotionEvent, idx: Int): Boolean {
        val s = settings
        if (s.fingerMode == FingerMode.IGNORE) return false
        if (s.palmRejection) {
            if (stylusDown || (stylusHovering && e.eventTime - lastStylusEventTime < 2000)) return false
            if (e.eventTime - lastStylusEventTime < 700) return false
            val maxMajor = 14f / 25.4f * resources.displayMetrics.xdpi
            if (e.getTouchMajor(idx) > maxMajor) return false
        }
        return true
    }

    private fun onFingerDown(e: MotionEvent, idx: Int) {
        val pid = e.getPointerId(idx)
        if (!fingerAllowed(e, idx)) {
            ignoredIds.add(pid)
            return
        }
        gesturePrevCount = 0
        val fingers = fingerIndices(e)
        if (effectiveFingerMode() == FingerMode.DRAW) {
            if (fingers.size >= 2) {
                if (strokeIsFinger) cancelActiveStroke()
            } else if (drawPointerId == -1) {
                beginPenInteraction(e, idx)
            }
        }
    }

    private fun fingerIndices(e: MotionEvent): List<Int> {
        val out = ArrayList<Int>(2)
        for (i in 0 until e.pointerCount) {
            val tool = e.getToolType(i)
            if (isPenLike(tool)) continue
            if (e.getPointerId(i) in ignoredIds) continue
            out.add(i)
        }
        return out
    }

    private fun gestureAllowed(e: MotionEvent): Boolean {
        // وقتی قلم در حال کار است (کشیدن، پاک‌کردن، جابه‌جایی با دکمه)، انگشت بوم را حرکت نمی‌دهد
        if (drawPointerId != -1 && !strokeIsFinger) return false
        val fingers = fingerIndices(e)
        if (fingers.isEmpty()) return false
        return when (effectiveFingerMode()) {
            FingerMode.PAN -> true
            FingerMode.DRAW -> fingers.size >= 2
            FingerMode.IGNORE -> false
        }
    }

    private fun handleGestureMove(e: MotionEvent) {
        val fingers = fingerIndices(e)
        val n = fingers.size
        if (n == 0) return
        val cx: Float
        val cy: Float
        var span = 0f
        if (n == 1) {
            cx = e.getX(fingers[0])
            cy = e.getY(fingers[0])
        } else {
            val a = fingers[0]
            val b = fingers[1]
            cx = (e.getX(a) + e.getX(b)) / 2f
            cy = (e.getY(a) + e.getY(b)) / 2f
            span = hypot(e.getX(a) - e.getX(b), e.getY(a) - e.getY(b))
        }
        if (gesturePrevCount == n) {
            viewMatrix.postTranslate(cx - gesturePrevCx, cy - gesturePrevCy)
            if (n >= 2 && gesturePrevSpan > 8f && span > 8f) {
                applyScale(span / gesturePrevSpan, cx, cy)
            }
            updateInverse()
            invalidate()
        }
        gesturePrevCount = n
        gesturePrevCx = cx
        gesturePrevCy = cy
        gesturePrevSpan = span
    }

    // ----- قلم

    private fun eraseMode(k: EraserKind) = if (k == EraserKind.STROKE) Mode.ERASE_STROKE else Mode.ERASE

    private fun beginPenInteraction(e: MotionEvent, idx: Int) {
        val s = settings
        val tool = e.getToolType(idx)
        val stylus = isStylusTool(tool)
        val btn = stylus && stylusButtonDown(e)
        drawPointerId = e.getPointerId(idx)
        strokeIsFinger = !stylus
        if (stylus) stylusDown = true
        snapped = false

        val forced = forceEraser
        var m = when {
            forced != null -> eraseMode(forced)
            // ماوس: کشیدن با دکمهٔ راست یا وسط = جابه‌جایی بوم
            tool == MotionEvent.TOOL_TYPE_MOUSE &&
                (e.buttonState and (MotionEvent.BUTTON_SECONDARY or MotionEvent.BUTTON_TERTIARY)) != 0 -> Mode.PAN
            tool == MotionEvent.TOOL_TYPE_ERASER && s.eraserEndEnabled -> eraseMode(s.eraserKind)
            btn && s.buttonAction == ButtonAction.ERASER -> eraseMode(s.eraserKind)
            btn && s.buttonAction == ButtonAction.PICK_COLOR -> Mode.PICK
            btn && s.buttonAction == ButtonAction.PAN -> Mode.PAN
            btn && s.buttonAction == ButtonAction.UNDO -> {
                undo()
                haptic()
                Mode.NONE
            }
            else -> Mode.DRAW
        }

        // لایهٔ مخفی یا قفل‌شده قابل نوشتن نیست
        if ((m == Mode.DRAW || m == Mode.ERASE || m == Mode.ERASE_STROKE) &&
            (!layers[activeLayer].visible || layers[activeLayer].locked)
        ) {
            onBlocked?.invoke()
            m = Mode.NONE
        }
        mode = m

        val x = e.getX(idx)
        val y = e.getY(idx)
        when (mode) {
            Mode.DRAW, Mode.ERASE -> {
                val cfg = s.cfg
                val size = max(12f, cfg.baseSize * 3f)
                val st = InkStroke(cfg, mode == Mode.ERASE, size, activeLayer)
                activeStroke = st
                // پاک‌کن وقتی لایه‌ها/تصویر دیگری هست فقط به‌صورت پیش‌نمایش رسم می‌شود تا لایه‌های دیگر پاک نشوند
                val overlay = st.eraser && (activeLayer > 0 || store.items.any { it.layer != activeLayer })
                renderer = StrokeRenderer(pageCanvas, st, overlay)
                mirrors.clear()
                for ((fx, fy) in symmetry.mirrors()) {
                    val m = InkStroke(st.cfg, st.eraser, st.eraserSize, st.layer, fx, fy)
                    mirrors.add(m to StrokeRenderer(pageCanvas, m, overlay))
                }
                lastSmoothed = null
                lastRaw = null
                if (mode == Mode.ERASE) haptic()
                addPenPoint(pointAt(e, idx, -1, tool))
                holdAnchorX = x
                holdAnchorY = y
                scheduleHold()
                invalidate()
            }
            Mode.ERASE_STROKE -> {
                pendingErase.clear()
                haptic()
                eraseStrokesAt(e, idx, -1, tool)
            }
            Mode.PICK -> pickColorAt(x, y)
            Mode.PAN -> {
                panLastX = x
                panLastY = y
            }
            Mode.NONE -> Unit
        }
        emitLive(e, idx, true, 0f)
    }

    private fun handleDrawMove(e: MotionEvent, idx: Int) {
        val tool = e.getToolType(idx)
        if (isStylusTool(tool)) {
            lastStylusEventTime = e.eventTime
            if (e.getPressure(idx) > maxPressureSeen) maxPressureSeen = e.getPressure(idx)
        }
        when (mode) {
            Mode.DRAW, Mode.ERASE -> {
                if (!snapped) {
                    for (h in 0 until e.historySize) addPenPoint(pointAt(e, idx, h, tool))
                    addPenPoint(pointAt(e, idx, -1, tool))
                    if (mode == Mode.DRAW) {
                        val x = e.getX(idx)
                        val y = e.getY(idx)
                        if (hypot(x - holdAnchorX, y - holdAnchorY) > 10f) {
                            holdAnchorX = x
                            holdAnchorY = y
                            scheduleHold()
                        }
                    }
                    invalidate()
                }
            }
            Mode.ERASE_STROKE -> {
                for (h in 0 until e.historySize) eraseStrokesAt(e, idx, h, tool)
                eraseStrokesAt(e, idx, -1, tool)
            }
            Mode.PICK -> pickColorAt(e.getX(idx), e.getY(idx))
            Mode.PAN -> {
                val x = e.getX(idx)
                val y = e.getY(idx)
                viewMatrix.postTranslate(x - panLastX, y - panLastY)
                panLastX = x
                panLastY = y
                updateInverse()
                invalidate()
            }
            Mode.NONE -> Unit
        }
        val prev = lastSmoothed
        val raw = lastRaw
        val speed = if (prev != null && raw != null) StylusMath.speed(prev, raw) else 0f
        emitLive(e, idx, true, speed)
    }

    private fun pointAt(e: MotionEvent, idx: Int, h: Int, tool: Int): InkPoint {
        val hist = h >= 0
        val vx = if (hist) e.getHistoricalX(idx, h) else e.getX(idx)
        val vy = if (hist) e.getHistoricalY(idx, h) else e.getY(idx)
        val t = if (hist) e.getHistoricalEventTime(h) else e.eventTime
        val stylus = isStylusTool(tool)
        val raw = if (!stylus) 0.5f else if (hist) e.getHistoricalPressure(idx, h) else e.getPressure(idx)
        val tilt = if (!stylus) 0f
        else if (hist) e.getHistoricalAxisValue(MotionEvent.AXIS_TILT, idx, h)
        else e.getAxisValue(MotionEvent.AXIS_TILT, idx)
        val orient = if (!stylus) 0f
        else if (hist) e.getHistoricalOrientation(idx, h)
        else e.getOrientation(idx)
        if (tilt > 0.02f) seenTilt = true
        val cfg = settings.cfg
        val eff = if (!stylus) 0.5f
        else StylusMath.applyCurve(raw, cfg.curve, cfg.pressureSensitivity, cfg.customMaxPressure)
        val p = toPage(vx, vy)
        return InkPoint(p[0], p[1], eff, t, tilt, orient)
    }

    private fun addPenPoint(raw: InkPoint) {
        val st = activeStroke ?: return
        val r = renderer ?: return
        lastRaw = raw
        val amount = if (st.eraser) 0.1f else st.cfg.smoothing
        val sm = StylusMath.smooth(lastSmoothed, raw, amount)
        val prev = lastSmoothed
        if (prev != null && !StylusMath.movedEnough(prev, sm, 0.3f)) return
        st.pts.add(sm)
        r.add(sm)
        addMirrored(sm)
        lastSmoothed = sm
    }

    private fun mirrorPoint(p: InkPoint, s: InkStroke): InkPoint = p.copy(
        x = mirrorCoord(p.x, PAGE_W.toFloat(), s.flipX),
        y = mirrorCoord(p.y, PAGE_H.toFloat(), s.flipY)
    )

    private fun addMirrored(p: InkPoint) {
        for ((s, r) in mirrors) {
            val m = mirrorPoint(p, s)
            s.pts.add(m)
            r?.add(m)
        }
    }

    // ----- پاک‌کن خطی

    private fun eraseStrokesAt(e: MotionEvent, idx: Int, h: Int, tool: Int) {
        val p = pointAt(e, idx, h, tool)
        val r = max(12f, settings.cfg.baseSize * 3f) / 2f
        eraserCursorRadiusPage = r
        eraserCursor = true
        eraserCursorX = if (h >= 0) e.getHistoricalX(idx, h) else e.getX(idx)
        eraserCursorY = if (h >= 0) e.getHistoricalY(idx, h) else e.getY(idx)
        var changed = false
        for (s in store.items) {
            if (s.layer != activeLayer || s.eraser || s in pendingErase) continue
            if (StylusGeometry.hitsStroke(s.pts, p.x, p.y, r + s.cfg.baseSize / 2f)) {
                pendingErase.add(s)
                changed = true
            }
        }
        if (changed) {
            haptic()
            rebuild()
        } else {
            invalidate()
        }
    }

    // ----- تشخیص شکل

    private fun scheduleHold() {
        holdHandler.removeCallbacks(holdRunnable)
        if (settings.shapeSnap && mode == Mode.DRAW) holdHandler.postDelayed(holdRunnable, SNAP_HOLD_MS)
    }

    private fun trySnap() {
        val st = activeStroke ?: return
        if (mode != Mode.DRAW || snapped || !settings.shapeSnap || drawPointerId == -1) return
        val shape = ShapeSnap.detect(st.pts) ?: return
        val pts = ShapeSnap.toInkPoints(shape, st.pts)
        if (pts.size < 2) return
        st.pts.clear()
        st.pts.addAll(pts)
        snapped = true
        renderer = null
        for ((s, _) in mirrors) {
            s.pts.clear()
            pts.forEach { s.pts.add(mirrorPoint(it, s)) }
        }
        // خط نیمه‌کارهٔ دست‌ساز را از صفحه برمی‌داریم و شکل کامل را به‌جایش می‌کشیم
        rebuild()
        val r = StrokeRenderer(pageCanvas, st, false)
        for (p in pts) r.add(p)
        r.finish()
        for ((s, _) in mirrors) {
            val mr = StrokeRenderer(pageCanvas, s, false)
            for (p in s.pts) mr.add(p)
            mr.finish()
        }
        haptic()
        invalidate()
    }

    // ----- پایان و لغو

    private fun finishInteraction() {
        holdHandler.removeCallbacks(holdRunnable)
        if (!strokeIsFinger) stylusDown = false

        if (mode == Mode.ERASE_STROKE) {
            if (pendingErase.isNotEmpty()) {
                store.remove(pendingErase.toList())
                pendingErase.clear()
                onHistoryChanged?.invoke()
            }
            resetInteraction()
            invalidate()
            return
        }

        val st = activeStroke
        val r = renderer
        if (st != null) {
            if (r != null) {
                val raw = lastRaw
                val prev = lastSmoothed
                if (raw != null && prev != null && StylusMath.movedEnough(prev, raw, 0.5f)) {
                    val fp = raw.copy(pressure = prev.pressure)
                    st.pts.add(fp)
                    r.add(fp)
                    addMirrored(fp)
                }
                r.finish()
                mirrors.forEach { it.second?.finish() }
            }
            if (st.pts.isNotEmpty()) {
                store.addAll(listOf(st) + mirrors.map { it.first })
                // لایهٔ بالاتری هست یا پاک‌کنِ پیش‌نمایشی بود ← ترتیب لایه‌ها باید دوباره ساخته شود
                val needRebuild = store.items.any { it !== st && it.layer > st.layer } ||
                    (st.eraser && (st.layer > 0 || store.items.any { it.layer != st.layer }))
                if (needRebuild) rebuild()
                onHistoryChanged?.invoke()
            }
        }
        resetInteraction()
        invalidate()
    }

    /** خط نیمه‌کاره (مثلاً انگشت که قلم یا انگشت دوم آمد) دور انداخته می‌شود. */
    private fun cancelActiveStroke() {
        val had = activeStroke != null || pendingErase.isNotEmpty()
        pendingErase.clear()
        resetInteraction()
        if (had) rebuild()
    }

    private fun resetInteraction() {
        holdHandler.removeCallbacks(holdRunnable)
        activeStroke = null
        renderer = null
        mirrors.clear()
        drawPointerId = -1
        lastSmoothed = null
        lastRaw = null
        strokeIsFinger = false
        mode = Mode.NONE
        snapped = false
        eraserCursor = false
    }

    private fun pickColorAt(vx: Float, vy: Float) {
        val p = toPage(vx, vy)
        val x = p[0].toInt()
        val y = p[1].toInt()
        if (x < 0 || y < 0 || x >= PAGE_W || y >= PAGE_H) return
        val px = page.getPixel(x, y)
        val color = if (Color.alpha(px) < 40) StylusPaper.paperColor(settings.paper) else px or 0xFF000000.toInt()
        haptic()
        onColorPicked?.invoke(color)
    }

    // ----- شناور (Hover) و دکمهٔ هوایی

    override fun onHoverEvent(e: MotionEvent): Boolean {
        val tool = e.getToolType(0)
        if (isStylusTool(tool)) {
            when (e.actionMasked) {
                MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE -> {
                    stylusHovering = true
                    seenStylus = true
                    seenHover = true
                    lastStylusEventTime = e.eventTime
                    hoverX = e.x
                    hoverY = e.y
                    hoverVisible = true
                    if (stylusButtonDown(e)) seenButton = true
                    emitLive(e, 0, false, 0f)
                    if (settings.hoverCursor) invalidate()
                }
                MotionEvent.ACTION_HOVER_EXIT -> {
                    stylusHovering = false
                    hoverVisible = false
                    invalidate()
                }
            }
            return true
        }
        return super.onHoverEvent(e)
    }

    override fun onGenericMotionEvent(e: MotionEvent): Boolean {
        if (e.getToolType(0) == MotionEvent.TOOL_TYPE_MOUSE) {
            when (e.actionMasked) {
                // چرخ: جابه‌جایی؛ Shift = افقی؛ Ctrl = بزرگ‌نمایی زیر نشانگر
                MotionEvent.ACTION_SCROLL -> {
                    if (activeStroke != null) return true
                    var dx = e.getAxisValue(MotionEvent.AXIS_HSCROLL)
                    var dy = e.getAxisValue(MotionEvent.AXIS_VSCROLL)
                    val step = 48f * resources.displayMetrics.density
                    if (e.metaState and KeyEvent.META_CTRL_ON != 0) {
                        if (dy != 0f) applyScale(if (dy > 0f) 1.15f else 1f / 1.15f, e.x, e.y)
                    } else {
                        if (e.metaState and KeyEvent.META_SHIFT_ON != 0 && dx == 0f) { dx = -dy; dy = 0f }
                        viewMatrix.postTranslate(-dx * step, dy * step)
                        updateInverse()
                    }
                    invalidate()
                    return true
                }
                // مصرف دکمهٔ راست تا اندروید آن را به «بازگشت» تبدیل نکند
                MotionEvent.ACTION_BUTTON_PRESS, MotionEvent.ACTION_BUTTON_RELEASE ->
                    if (e.actionButton == MotionEvent.BUTTON_SECONDARY) return true
            }
        }
        if (e.actionMasked == MotionEvent.ACTION_BUTTON_PRESS && isStylusTool(e.getToolType(0))) {
            seenStylus = true
            seenButton = true
            lastStylusEventTime = e.eventTime
            if (e.actionButton == MotionEvent.BUTTON_STYLUS_PRIMARY &&
                settings.buttonAction == ButtonAction.UNDO && activeStroke == null
            ) {
                undo()
                haptic()
                return true
            }
        }
        return super.onGenericMotionEvent(e)
    }

    private fun emitLive(e: MotionEvent, idx: Int, down: Boolean, speed: Float) {
        val cb = onLive ?: return
        val tool = e.getToolType(idx)
        val stylus = isStylusTool(tool)
        val raw = if (stylus && down) e.getPressure(idx) else if (stylus) 0f else 0.5f
        val cfg = settings.cfg
        val eff = if (stylus && down) StylusMath.applyCurve(raw, cfg.curve, cfg.pressureSensitivity, cfg.customMaxPressure) else raw
        val tilt = if (stylus) Math.toDegrees(e.getAxisValue(MotionEvent.AXIS_TILT, idx).toDouble()).toFloat() else 0f
        val ori = if (stylus) Math.toDegrees(e.getOrientation(idx).toDouble()).toFloat() else 0f
        val dist = if (stylus && !down) e.getAxisValue(MotionEvent.AXIS_DISTANCE, idx) else 0f
        cb(StylusLive(toolName(tool), raw, eff, tilt, ori, speed, e.buttonState, dist, down))
    }
}

/**
 * رسم یک خط با پشتیبانی از ضخامت متغیر (منحنی درجه‌دو میان نقطه‌های میانی).
 *  • ماژیک و هایلایتر «تخت» رسم می‌شوند تا هم‌پوشانی تکه‌ها رنگ را تیره نکند.
 *  • مداد و قلم‌مو با کاشی بافتِ تکرارشونده رسم می‌شوند.
 *  • [overlay]: پاک‌کنِ پیش‌نمایشی؛ فقط یک مسیر خاکستری نشان می‌دهد و چیزی روی بوم نمی‌کشد.
 */
private class StrokeRenderer(
    private val canvas: Canvas,
    private val stroke: InkStroke,
    private val overlay: Boolean
) {
    private val cfg = stroke.cfg
    private val flat = overlay || (!stroke.eraser &&
        (cfg.pen == StylusPenType.MARKER || cfg.pen == StylusPenType.HIGHLIGHTER))

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val seg = Path()
    private val path = Path()

    private var first: InkPoint? = null
    private var last: InkPoint? = null
    private var lastMidX = 0f
    private var lastMidY = 0f
    private var lastW = 0f
    private var count = 0

    init {
        if (stroke.eraser && !overlay) {
            val clear = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
            paint.xfermode = clear
            fill.xfermode = clear
        }
    }

    private fun configureFlat(p: InkPoint) {
        if (overlay) {
            paint.color = 0xFF808080.toInt()
            paint.alpha = 130
            paint.strokeWidth = stroke.eraserSize
            return
        }
        paint.color = cfg.color
        paint.alpha = StylusMath.alphaFor(cfg, p)
        paint.strokeWidth = StylusMath.widthFor(cfg, p, 0f)
    }

    private fun configure(prev: InkPoint, cur: InkPoint) {
        if (stroke.eraser) {
            paint.strokeWidth = stroke.eraserSize
            paint.alpha = 255
            return
        }
        val speed = StylusMath.speed(prev, cur)
        var w = if (cfg.pen == StylusPenType.CALLIGRAPHY) {
            // خطِ قرینه با زاویهٔ خط اصلی حساب می‌شود تا ضخامت‌ها واقعاً آینه باشند
            StylusMath.calligraphyWidth(
                cfg.baseSize,
                atan2(
                    (cur.y - prev.y) * (if (stroke.flipY) -1f else 1f),
                    (cur.x - prev.x) * (if (stroke.flipX) -1f else 1f)
                )
            )
        } else {
            StylusMath.widthFor(cfg, prev, speed)
        }
        if (lastW > 0f) w = lastW + (w - lastW) * 0.4f
        lastW = w
        paint.strokeWidth = w
        paint.color = cfg.color
        paint.shader = StylusTexture.shaderFor(cfg.pen, cfg.color, cfg.texture)
        paint.alpha = StylusMath.alphaFor(cfg, prev)
    }

    private fun dot(p: InkPoint) {
        configure(p, p)
        fill.color = paint.color
        fill.shader = paint.shader
        fill.alpha = paint.alpha
        canvas.drawCircle(p.x, p.y, paint.strokeWidth / 2f, fill)
    }

    fun add(p: InkPoint) {
        count++
        val prev = last
        if (prev == null) {
            first = p
            last = p
            lastMidX = p.x
            lastMidY = p.y
            path.moveTo(p.x, p.y)
            if (flat) configureFlat(p) else dot(p)
            return
        }
        val mx = (prev.x + p.x) / 2f
        val my = (prev.y + p.y) / 2f
        if (flat) {
            path.quadTo(prev.x, prev.y, mx, my)
        } else {
            configure(prev, p)
            seg.reset()
            seg.moveTo(lastMidX, lastMidY)
            seg.quadTo(prev.x, prev.y, mx, my)
            canvas.drawPath(seg, paint)
        }
        lastMidX = mx
        lastMidY = my
        last = p
    }

    /** پیش‌نمایش زندهٔ خط‌های تخت و پاک‌کنِ پیش‌نمایشی (تا پایان خط روی بوم اصلی نشسته نشده). */
    fun drawLive(c: Canvas) {
        if (flat && count > 1) c.drawPath(path, paint)
    }

    fun finish() {
        if (overlay) return
        val l = last ?: return
        if (flat) {
            if (count > 1) {
                path.lineTo(l.x, l.y)
                canvas.drawPath(path, paint)
            } else {
                val f = first ?: return
                fill.color = paint.color
                fill.alpha = paint.alpha
                canvas.drawCircle(f.x, f.y, paint.strokeWidth / 2f, fill)
            }
        } else if (count > 1) {
            configure(l, l)
            seg.reset()
            seg.moveTo(lastMidX, lastMidY)
            seg.lineTo(l.x, l.y)
            canvas.drawPath(seg, paint)
        }
    }
}
