package com.example.persianfontkeyboard

import android.app.Activity
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import com.example.persianfontkeyboard.stylus.ButtonAction
import com.example.persianfontkeyboard.stylus.FingerMode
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
 *  - ته قلم (Eraser) و دکمهٔ کنار قلم: پاک‌کن، برگرداندن، قطره‌چکان رنگ.
 *  - ردّ کف دست (Palm rejection) و (اختیاری) رفتار انگشت؛ حالت بدون تأخیر.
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
        attachedTo = WeakReference(view)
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

        private fun refresh() {
            settings = StylusPrefs.load(ctx)
            enabled = isEnabled(ctx)
            honorFinger = honorFingerMode(ctx)
        }

        private fun isStylus(e: MotionEvent, i: Int): Boolean {
            val tt = e.getToolType(i)
            return tt == MotionEvent.TOOL_TYPE_STYLUS || tt == MotionEvent.TOOL_TYPE_ERASER
        }

        override fun onHover(v: View, e: MotionEvent): Boolean {
            for (i in 0 until e.pointerCount) {
                if (isStylus(e, i)) {
                    stylusSeen = true
                    lastStylusMs = SystemClock.uptimeMillis()
                }
            }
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
            if (settings.lowLatency && Build.VERSION.SDK_INT >= 21) v.requestUnbufferedDispatch(e)
            if (canvas.tool != FreeDesignCanvasView.Tool.DRAW) return true
            val idx = e.actionIndex
            val eraserEnd = e.getToolType(idx) == MotionEvent.TOOL_TYPE_ERASER && settings.eraserEndEnabled
            val button = (e.buttonState and (MotionEvent.BUTTON_STYLUS_PRIMARY or MotionEvent.BUTTON_SECONDARY)) != 0
            if (eraserEnd) {
                beginErase(v)
                return true
            }
            if (button) {
                when (settings.buttonAction) {
                    ButtonAction.ERASER -> beginErase(v)
                    ButtonAction.PICK_COLOR -> {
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
            stylusDown = false
            val sp = savedPen
            if (sp != null) {
                savedPen = null
                v.post { canvas.pen = sp }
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
            }

            if ((act == MotionEvent.ACTION_DOWN || act == MotionEvent.ACTION_POINTER_DOWN) && isStylus(e, e.actionIndex)) {
                stylusDown = true
                if (!startStylus(v, e)) {
                    swallow = true
                    return true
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
