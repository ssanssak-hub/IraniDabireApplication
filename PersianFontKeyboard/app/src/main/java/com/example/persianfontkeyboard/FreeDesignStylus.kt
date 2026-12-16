package com.example.persianfontkeyboard

import android.app.Activity
import android.app.Application
import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import com.example.persianfontkeyboard.stylus.AirAction
import com.example.persianfontkeyboard.stylus.AirGesture
import com.example.persianfontkeyboard.stylus.ButtonAction
import com.example.persianfontkeyboard.stylus.FingerMode
import com.example.persianfontkeyboard.stylus.StylusAirActions
import com.example.persianfontkeyboard.stylus.StylusConfig
import com.example.persianfontkeyboard.stylus.StylusMath
import com.example.persianfontkeyboard.stylus.StylusPrefs
import com.example.persianfontkeyboard.stylus.StylusSettings
import java.lang.ref.WeakReference
import kotlin.math.abs

/**
 * پل «سامانه قلم نوری» (ماژول stylus) به طراحی آزاد.
 *
 * بدون دست‌زدن به بوم ([FreeDesignCanvasView]) و فایل‌های بزرگ، یک شنونده روی بوم می‌نشیند و همهٔ ضربه‌ها را
 * (قلم‌های ۲ و ۳ بعدی، ثابت و متحرک، شکل‌های هندسی، متن و ابزارهای دیگر) پیش از رسیدن به بوم پردازش می‌کند:
 *
 *  - منحنی فشار، حساسیت و واسنجی همان تنظیمات «سامانه قلم نوری» روی فشار قلم اعمال می‌شود؛ چون بوم فشار را از خود
 *    MotionEvent می‌خواند، همهٔ قلم‌ها (از جمله قلم‌های تاریخی) از آن بهره می‌برند.
 *  - شیب قلم (Tilt) با ضریب «حساسیت به شیب» به فشار مؤثر اضافه می‌شود (خوابیده‌نوشتن = ضخیم‌تر)؛ چون در فشار می‌نشیند،
 *    همراه ضربه ذخیره می‌شود.
 *  - جهت و شیب هر نقطه در یک حافظهٔ کوتاه‌مدت نگه داشته می‌شود ([tiltAt] و [orientationAt]) تا قلم‌هایی مثل
 *    «قلم نی هوشمند» زاویهٔ نوک را از قلم بگیرند.
 *  - شکل‌های هندسی (خط، مستطیل، بیضی، پیکان، شکل‌های آماده): ضخامت شکل با فشار قلم در حین کشیدن تغییر می‌کند.
 *  - ته قلم (Eraser) و دکمهٔ کنار قلم: پاک‌کن (در ابزار قلم)، برگرداندن (در همهٔ ابزارها، از جمله متن و شکل)،
 *    قطره‌چکان رنگ (در ابزار قلم).
 *  - ردّ کف دست (Palm rejection) و (اختیاری) رفتار انگشت؛ حالت بدون تأخیر.
 *  - نشانگر شناور (Hover): حلقه‌ای که قبل از لمس نشان می‌دهد قلم کجا می‌نشیند.
 *  - حرکات هوایی S-Pen (کلیک و تکان دادن قلم): برگرداندن، انجام دوباره، بزرگ/کوچک کردن قلم؛ طبق همان
 *    تنظیمات «سامانه قلم نوری» (نیاز به فایل SDK سامسونگ در app/libs دارد؛ بدون آن هیچ اتفاقی نمی‌افتد).
 *
 * تا وقتی قلم نوری روی صفحه دیده نشود هیچ رویدادی دست‌کاری نمی‌شود؛ پس طراحی با انگشت دقیقاً مثل قبل است.
 * نصب: [attach] از FreeDesignBrushAssets.init در شروع Activity فراخوانی می‌شود.
 */
object FreeDesignStylus {

    private const val PREFS = "free_design_stylus"
    private const val CAP = 8192
    private const val TOL_MS = 40L
    private const val HAND_WINDOW_MS = 600L

    private val ts = LongArray(CAP)
    private val tilts = FloatArray(CAP)
    private val orients = FloatArray(CAP)
    private var start = 0
    private var count = 0
    private val lock = Any()
    private var attachedTo: WeakReference<View>? = null

    // ---------------------------------------------------------------- تنظیمات (مخصوص طراحی آزاد)

    fun isEnabled(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("enabled", true)

    fun setEnabled(ctx: Context, on: Boolean) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("enabled", on).apply()
    }

    /** اگر روشن باشد، «رفتار انگشت» سامانهٔ قلم نوری (فقط‌قلم / جابه‌جایی) در طراحی آزاد هم رعایت می‌شود. پیش‌فرض خاموش. */
    fun honorFingerMode(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("honorFingerMode", false)

    fun setHonorFingerMode(ctx: Context, on: Boolean) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("honorFingerMode", on).apply()
    }

    // ---------------------------------------------------------------- حافظهٔ شیب و جهت

    private fun push(t: Long, tilt: Float, orient: Float) {
        synchronized(lock) {
            if (count > 0 && t < ts[(start + count - 1) % CAP]) return
            if (count == CAP) {
                start = (start + 1) % CAP
                count--
            }
            val i = (start + count) % CAP
            ts[i] = t
            tilts[i] = tilt
            orients[i] = orient
            count++
        }
    }

    /** نزدیک‌ترین نمونه به زمان t (در ۴۰ میلی‌ثانیه)؛ اندیس فیزیکی یا ۱- . */
    private fun find(t: Long): Int {
        if (count == 0) return -1
        var lo = 0
        var hi = count - 1
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (ts[(start + mid) % CAP] < t) lo = mid + 1 else hi = mid
        }
        var best = -1
        var bestD = Long.MAX_VALUE
        for (k in intArrayOf(lo - 1, lo)) {
            if (k < 0 || k >= count) continue
            val d = abs(ts[(start + k) % CAP] - t)
            if (d < bestD) {
                bestD = d
                best = (start + k) % CAP
            }
        }
        return if (bestD <= TOL_MS) best else -1
    }

    /** شیب قلم (۰ تا π/2 رادیان، ۰ = عمود) در لحظهٔ t؛ ۱- یعنی داده‌ای نیست (مثلاً ضربه با انگشت یا طرح بازشده از فایل). */
    fun tiltAt(t: Long): Float = synchronized(lock) {
        val i = find(t)
        if (i < 0) -1f else tilts[i]
    }

    /** جهت قلم روی صفحه (رادیان) در لحظهٔ t؛ NaN یعنی داده‌ای نیست. */
    fun orientationAt(t: Long): Float = synchronized(lock) {
        val i = find(t)
        if (i < 0) Float.NaN else orients[i]
    }

    // ---------------------------------------------------------------- نصب

    fun attach(context: Context) {
        val act = context as? Activity ?: return
        val view = act.findViewById<View>(R.id.designCanvas) as? FreeDesignCanvasView ?: return
        if (attachedTo?.get() === view) return
        val bridge = Bridge(act, view)
        view.setOnTouchListener(bridge)
        view.setOnHoverListener(bridge)
        AirHost(act, view).begin()
        attachedTo = WeakReference(view)
    }

    /** حلقهٔ نشانگر شناور؛ روی ViewOverlay بوم رسم می‌شود پس نیازی به تغییر چیدمان نیست. */
    private class HoverRing : Drawable() {
        var x = 0f
        var y = 0f
        var radius = 14f
        var visible = false
        private val dark = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
            color = 0xCC000000.toInt()
        }
        private val light = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.2f
            color = 0xEEFFFFFF.toInt()
        }
        private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = 0xCC000000.toInt()
        }

        override fun draw(canvas: Canvas) {
            if (!visible) return
            canvas.drawCircle(x, y, radius, dark)
            canvas.drawCircle(x, y, radius, light)
            canvas.drawCircle(x, y, 2f, dot)
        }

        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: ColorFilter?) {}

        @Suppress("OVERRIDE_DEPRECATION")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    /** حرکات هوایی S-Pen سامسونگ: شروع در ادامهٔ Activity و توقف با توقف آن. */
    private class AirHost(
        private val act: Activity,
        private val canvas: FreeDesignCanvasView
    ) : Application.ActivityLifecycleCallbacks {

        private val air = StylusAirActions(act) { g -> perform(g) }

        fun begin() {
            act.application.registerActivityLifecycleCallbacks(this)
        }

        private fun perform(g: AirGesture) {
            val s = StylusPrefs.load(act)
            if (!s.airActions || !isEnabled(act)) return
            val action = when (g) {
                AirGesture.CLICK -> s.airClick
                AirGesture.LEFT -> s.airSwipeLeft
                AirGesture.RIGHT -> s.airSwipeRight
                AirGesture.UP -> s.airSwipeUp
                AirGesture.DOWN -> s.airSwipeDown
            }
            when (action) {
                AirAction.UNDO -> canvas.undo()
                AirAction.REDO -> canvas.redo()
                AirAction.SIZE_UP -> canvas.penSize = (canvas.penSize * 1.2f).coerceIn(1f, 120f)
                AirAction.SIZE_DOWN -> canvas.penSize = (canvas.penSize / 1.2f).coerceIn(1f, 120f)
                AirAction.NEXT_COLOR -> FreeDesignStylusExtras.nextColor(canvas)
                AirAction.NONE -> Unit
            }
        }

        override fun onActivityResumed(a: Activity) {
            if (a === act && StylusPrefs.load(act).airActions && isEnabled(act)) air.start()
        }

        override fun onActivityPaused(a: Activity) {
            if (a === act) air.stop()
        }

        override fun onActivityDestroyed(a: Activity) {
            if (a === act) {
                air.stop()
                act.application.unregisterActivityLifecycleCallbacks(this)
            }
        }

        override fun onActivityCreated(a: Activity, savedInstanceState: Bundle?) {}
        override fun onActivityStarted(a: Activity) {}
        override fun onActivityStopped(a: Activity) {}
        override fun onActivitySaveInstanceState(a: Activity, outState: Bundle) {}
    }

    private class Bridge(
        private val ctx: Context,
        private val canvas: FreeDesignCanvasView
    ) : View.OnTouchListener, View.OnHoverListener {

        private var reentrant = false
        private var enabled = true
        private var honorFinger = false
        private var settings: StylusSettings = StylusPrefs.load(ctx)
        private var stylusSeen = false
        private var stylusDown = false
        private var lastStylusMs = 0L
        private var swallow = false
        private var savedPen: DesignPen? = null

        // ضخامت شکل (خط/مستطیل/بیضی/پیکان/شکل آماده) با فشار قلم
        private var shapeBase = -1f
        private var shapeAvg = -1f

        private val ring = HoverRing()

        init {
            canvas.overlay.add(ring)
        }

        private fun refresh() {
            settings = StylusPrefs.load(ctx)
            enabled = isEnabled(ctx)
            honorFinger = honorFingerMode(ctx)
        }

        private fun isStylus(e: MotionEvent, i: Int): Boolean {
            val tt = e.getToolType(i)
            return tt == MotionEvent.TOOL_TYPE_STYLUS || tt == MotionEvent.TOOL_TYPE_ERASER
        }

        private fun firstStylus(e: MotionEvent): Int {
            for (i in 0 until e.pointerCount) if (isStylus(e, i)) return i
            return -1
        }

        private fun isShapeTool(): Boolean {
            val t = canvas.tool
            return t == FreeDesignCanvasView.Tool.LINE || t == FreeDesignCanvasView.Tool.RECTANGLE ||
                t == FreeDesignCanvasView.Tool.OVAL || t == FreeDesignCanvasView.Tool.ARROW ||
                t == FreeDesignCanvasView.Tool.SHAPE
        }

        private fun showRing(x: Float, y: Float) {
            ring.x = x
            ring.y = y
            ring.radius = (canvas.penSize / 2f).coerceIn(6f, 60f)
            ring.visible = true
            ring.setBounds(0, 0, canvas.width, canvas.height)
            ring.invalidateSelf()
        }

        private fun hideRing() {
            if (ring.visible) {
                ring.visible = false
                ring.invalidateSelf()
            }
        }

        override fun onHover(v: View, e: MotionEvent): Boolean {
            val si = firstStylus(e)
            if (si < 0) return false
            stylusSeen = true
            lastStylusMs = SystemClock.uptimeMillis()
            if (e.actionMasked == MotionEvent.ACTION_HOVER_ENTER) refresh()
            if (!enabled || !settings.hoverCursor) {
                hideRing()
                return false
            }
            if (e.actionMasked == MotionEvent.ACTION_HOVER_EXIT) hideRing() else showRing(e.getX(si), e.getY(si))
            return false
        }

        private fun haptic(v: View) {
            if (settings.haptics) v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        }

        private fun beginErase(v: View) {
            if (savedPen == null) {
                savedPen = canvas.pen
                canvas.pen = FreeDesignPens.byId("eraser")
            }
            haptic(v)
        }

        /** false = این ضربه کاملاً مصرف شد (مثلاً دکمهٔ برگرداندن) و به بوم نمی‌رسد. */
        private fun startStylus(v: View, e: MotionEvent): Boolean {
            hideRing()
            if (settings.lowLatency && Build.VERSION.SDK_INT >= 21) v.requestUnbufferedDispatch(e)
            val drawTool = canvas.tool == FreeDesignCanvasView.Tool.DRAW
            if (isShapeTool()) {
                shapeBase = canvas.penSize
                shapeAvg = -1f
            }
            val idx = e.actionIndex
            val eraserEnd = e.getToolType(idx) == MotionEvent.TOOL_TYPE_ERASER && settings.eraserEndEnabled
            val button = (e.buttonState and (MotionEvent.BUTTON_STYLUS_PRIMARY or MotionEvent.BUTTON_SECONDARY)) != 0
            if (eraserEnd && drawTool) {
                beginErase(v)
                return true
            }
            if (button) {
                when (settings.buttonAction) {
                    ButtonAction.ERASER -> if (drawTool) beginErase(v)
                    ButtonAction.PICK_COLOR -> if (drawTool) {
                        canvas.tool = FreeDesignCanvasView.Tool.EYEDROPPER
                        haptic(v)
                    }
                    ButtonAction.UNDO -> {
                        canvas.undo()
                        haptic(v)
                        return false
                    }
                    else -> Unit
                }
            }
            return true
        }

        private fun finishGesture(v: View) {
            FreeDesignStylusExtras.maybeSnap(v, canvas, settings, savedPen == null)
            stylusDown = false
            val sp = savedPen
            if (sp != null) {
                savedPen = null
                v.post { canvas.pen = sp }
            }
            if (shapeBase > 0f) {
                val b = shapeBase
                shapeBase = -1f
                shapeAvg = -1f
                v.post { canvas.penSize = b }
            }
        }

        private fun recordTilt(e: MotionEvent) {
            for (i in 0 until e.pointerCount) {
                if (!isStylus(e, i)) continue
                for (h in 0 until e.historySize) {
                    push(
                        e.getHistoricalEventTime(h),
                        e.getHistoricalAxisValue(MotionEvent.AXIS_TILT, i, h),
                        e.getHistoricalAxisValue(MotionEvent.AXIS_ORIENTATION, i, h)
                    )
                }
                push(
                    e.eventTime,
                    e.getAxisValue(MotionEvent.AXIS_TILT, i),
                    e.getAxisValue(MotionEvent.AXIS_ORIENTATION, i)
                )
            }
        }

        override fun onTouch(v: View, e: MotionEvent): Boolean {
            if (reentrant) return false
            val act = e.actionMasked
            if (act == MotionEvent.ACTION_DOWN) refresh()
            if (!enabled) return false

            if (swallow) {
                if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                    swallow = false
                    finishGesture(v)
                }
                return true
            }

            val n = e.pointerCount
            var hasStylus = false
            var fingers = 0
            for (i in 0 until n) {
                val tt = e.getToolType(i)
                if (tt == MotionEvent.TOOL_TYPE_STYLUS || tt == MotionEvent.TOOL_TYPE_ERASER) hasStylus = true
                else if (tt == MotionEvent.TOOL_TYPE_FINGER) fingers++
            }
            val now = SystemClock.uptimeMillis()
            if (hasStylus) {
                stylusSeen = true
                lastStylusMs = now
                recordTilt(e)
                FreeDesignStylusExtras.trackHold(e, now)
            }

            if ((act == MotionEvent.ACTION_DOWN || act == MotionEvent.ACTION_POINTER_DOWN) && isStylus(e, e.actionIndex)) {
                stylusDown = true
                if (!startStylus(v, e)) {
                    swallow = true
                    return true
                }
            }

            // ضخامت شکل با فشار قلم (در حین کشیدن، پیش‌نمایش هم تغییر می‌کند و با رهاکردن همان ثبت می‌شود)
            if (hasStylus && shapeBase > 0f && (act == MotionEvent.ACTION_DOWN || act == MotionEvent.ACTION_MOVE)) {
                val si = firstStylus(e)
                if (si >= 0) {
                    val p = mapPressure(e.getPressure(si), e.getAxisValue(MotionEvent.AXIS_TILT, si), settings.cfg)
                    shapeAvg = if (shapeAvg < 0f) p else shapeAvg * 0.85f + p * 0.15f
                    canvas.penSize = shapeBase * (0.4f + 1.2f * shapeAvg)
                }
            }

            val ending = act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL ||
                (act == MotionEvent.ACTION_POINTER_UP && isStylus(e, e.actionIndex))
            if (act == MotionEvent.ACTION_CANCEL) {
                finishGesture(v)
                return false
            }

            // کف دست و رفتار انگشت (فقط وقتی قلم نوری دیده شده باشد)
            val reject = BooleanArray(n)
            var anyReject = false
            val handNear = stylusDown || (now - lastStylusMs < HAND_WINDOW_MS)
            if (stylusSeen) {
                for (i in 0 until n) {
                    if (e.getToolType(i) != MotionEvent.TOOL_TYPE_FINGER) continue
                    var drop = settings.palmRejection && handNear
                    if (!drop && honorFinger) {
                        drop = when (settings.fingerMode) {
                            FingerMode.IGNORE -> true
                            FingerMode.PAN -> fingers < 2
                            FingerMode.DRAW -> false
                        }
                    }
                    if (drop) {
                        reject[i] = true
                        anyReject = true
                    }
                }
            }

            val mapPressure = hasStylus
            if (!anyReject && !mapPressure) {
                if (ending) finishGesture(v)
                return false
            }

            val ne = rebuild(e, reject, settings.cfg, mapPressure)
            if (ne == null) {
                if (ending) finishGesture(v)
                return true
            }
            reentrant = true
            try {
                canvas.onTouchEvent(ne)
            } finally {
                reentrant = false
                ne.recycle()
            }
            if (ending) finishGesture(v)
            return true
        }

        private fun mapPressure(raw: Float, tilt: Float, cfg: StylusConfig): Float {
            val base = StylusMath.applyCurve(raw, cfg.curve, cfg.pressureSensitivity, cfg.customMaxPressure)
            val tiltN = (tilt / StylusMath.HALF_PI).coerceIn(0f, 1f)
            return (base + 0.35f * tiltN * cfg.tiltSensitivity).coerceIn(0.05f, 1f)
        }

        /**
         * رویداد تازه با همان نمونه‌های تاریخی؛ نشانگرهای ردشده (کف دست) حذف و فشار قلم نوری با منحنی نگاشت می‌شود.
         * null = هیچ نشانگری نمانده.
         */
        private fun rebuild(e: MotionEvent, reject: BooleanArray, cfg: StylusConfig, mapP: Boolean): MotionEvent? {
            val n = e.pointerCount
            val keep = ArrayList<Int>(n)
            for (i in 0 until n) if (!reject[i]) keep.add(i)
            if (keep.isEmpty()) return null
            val m = keep.size
            val masked = e.actionMasked
            val actIdx = e.actionIndex
            var newAction = masked
            if (masked == MotionEvent.ACTION_POINTER_DOWN || masked == MotionEvent.ACTION_POINTER_UP) {
                val ni = keep.indexOf(actIdx)
                newAction = if (ni < 0) {
                    MotionEvent.ACTION_MOVE
                } else if (m == 1) {
                    if (masked == MotionEvent.ACTION_POINTER_DOWN) MotionEvent.ACTION_DOWN else MotionEvent.ACTION_UP
                } else {
                    masked or (ni shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
                }
            }
            val props = Array(m) { MotionEvent.PointerProperties() }
            val coords = Array(m) { MotionEvent.PointerCoords() }
            for ((j, i) in keep.withIndex()) e.getPointerProperties(i, props[j])
            val hs = e.historySize

            fun load(s: Int) {
                for ((j, i) in keep.withIndex()) {
                    val pc = coords[j]
                    val tilt: Float
                    if (s < hs) {
                        e.getHistoricalPointerCoords(i, s, pc)
                        tilt = e.getHistoricalAxisValue(MotionEvent.AXIS_TILT, i, s)
                    } else {
                        e.getPointerCoords(i, pc)
                        tilt = e.getAxisValue(MotionEvent.AXIS_TILT, i)
                    }
                    if (mapP && isStylus(e, i)) pc.pressure = mapPressure(pc.pressure, tilt, cfg)
                }
            }

            fun timeOf(s: Int): Long = if (s < hs) e.getHistoricalEventTime(s) else e.eventTime

            load(0)
            val ev = MotionEvent.obtain(
                e.downTime, timeOf(0), newAction, m, props, coords,
                e.metaState, e.buttonState, e.xPrecision, e.yPrecision,
                e.deviceId, e.edgeFlags, e.source, e.flags
            )
            for (s in 1..hs) {
                load(s)
                ev.addBatch(timeOf(s), coords, e.metaState)
            }
            return ev
        }
    }
}
