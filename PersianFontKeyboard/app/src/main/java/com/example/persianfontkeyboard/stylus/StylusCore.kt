package com.example.persianfontkeyboard.stylus

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * هستهٔ محاسباتی «سامانه قلم نوری» (Stylus / S-Pen).
 * هیچ وابستگی به Android ندارد؛ پس با تست واحد و بدون گوشی قابل اجراست.
 */

/** نوع قلم. */
enum class StylusPenType(val key: String) {
    /** خودکار: ضخامت تقریباً ثابت با کمی تغییر فشار. */
    BALLPOINT("ballpoint"),

    /** خودنویس: ضخامت با فشار و سرعت تغییر می‌کند. */
    FOUNTAIN("fountain"),

    /** قلم‌مو: فشار شدید و شیب بیشتر ← ضخامت بیشتر. */
    BRUSH("brush"),

    /** مداد: شدت رنگ با فشار و پهنای خط با شیب قلم. */
    PENCIL("pencil"),

    /** ماژیک: ضخامت ثابت، شفافیت با فشار. */
    MARKER("marker"),

    /** های‌لایتر: پهن، نیمه‌شفاف و بدون وابستگی به فشار. */
    HIGHLIGHTER("highlighter"),

    /** خوشنویسی: نوک تخت؛ ضخامت از زاویهٔ حرکت و جهت نوک. */
    CALLIGRAPHY("calligraphy");

    companion object {
        fun fromKey(k: String?): StylusPenType = values().firstOrNull { it.key == k } ?: FOUNTAIN
    }
}

/** رفتار انگشت وقتی صفحه با قلم کار می‌کند. */
enum class FingerMode(val key: String) {
    /** انگشت هم می‌کشد (مثل قلم). */
    DRAW("draw"),

    /** انگشت فقط بوم را جابه‌جا و بزرگ/کوچک می‌کند. */
    PAN("pan"),

    /** انگشت نادیده گرفته می‌شود. */
    IGNORE("ignore");

    companion object {
        fun fromKey(k: String?): FingerMode = values().firstOrNull { it.key == k } ?: PAN
    }
}

/** کار دکمهٔ کنار قلم (S-Pen button). */
enum class ButtonAction(val key: String) {
    NONE("none"),

    /** تا وقتی دکمه نگه داشته شود پاک‌کن است. */
    ERASER("eraser"),

    /** با هر فشار دکمه، برگرداندن آخرین خط. */
    UNDO("undo"),

    /** تا وقتی دکمه نگه داشته شود، قلم انتخاب‌گر رنگ (قطره‌چکان) است. */
    PICK_COLOR("pick_color"),

    /** تا وقتی دکمه نگه داشته شود، کشیدن قلم بوم را جابه‌جا می‌کند. */
    PAN("pan");

    companion object {
        fun fromKey(k: String?): ButtonAction = values().firstOrNull { it.key == k } ?: ERASER
    }
}

/** کاری که یک حرکت هوایی (Air Action) سامسونگ انجام می‌دهد. */
enum class AirAction(val key: String) {
    NONE("none"),
    UNDO("undo"),
    REDO("redo"),

    /** رنگ بعدیِ پالت. */
    NEXT_COLOR("next_color"),
    SIZE_UP("size_up"),
    SIZE_DOWN("size_down");

    companion object {
        fun fromKey(k: String?, default: AirAction): AirAction = values().firstOrNull { it.key == k } ?: default
    }
}

/** منحنی حساسیت به فشار. */
enum class PressureCurve(val key: String) {
    SOFT("soft"),
    NORMAL("normal"),
    FIRM("firm"),

    /** با «واسنجی» کاربر ساخته می‌شود. */
    CUSTOM("custom");

    companion object {
        fun fromKey(k: String?): PressureCurve = values().firstOrNull { it.key == k } ?: NORMAL
    }
}

/** یک نقطهٔ خام که از قلم گرفته می‌شود. */
data class InkPoint(
    val x: Float,
    val y: Float,
    /** فشار ۰..۱ (پس از اعمال منحنی). */
    val pressure: Float,
    /** زمان به میلی‌ثانیه. */
    val t: Long,
    /** شیب قلم نسبت به عمود، ۰..π/2 رادیان (۰ = عمود). */
    val tilt: Float = 0f,
    /** جهت شیب (رادیان). */
    val orientation: Float = 0f
)

/** پارامترهای رفتاری (از تنظیمات کاربر). */
data class StylusConfig(
    val pen: StylusPenType = StylusPenType.FOUNTAIN,
    /** اندازهٔ پایهٔ قلم (پیکسل در بوم). */
    val baseSize: Float = 6f,
    val color: Int = 0xFF1A1A1A.toInt(),
    val curve: PressureCurve = PressureCurve.NORMAL,
    /** حساسیت کلی به فشار: ۰ (بی‌اثر) تا ۱ (کامل). */
    val pressureSensitivity: Float = 1f,
    /** کمترین ضخامت نسبی در فشار صفر (۰..۱). */
    val minWidthRatio: Float = 0.25f,
    /** بیشترین ضخامت نسبی در فشار کامل (≥ ۱). */
    val maxWidthRatio: Float = 2.2f,
    /** اثر شیب روی ضخامت (فقط مداد/قلم‌مو). ۰..۱ */
    val tiltSensitivity: Float = 0.6f,
    /** هموارسازی خط ۰..۱ (۰ = خام). */
    val smoothing: Float = 0.45f,
    /** اثر سرعت روی ضخامت: حرکت سریع ← نازک‌تر. ۰..۱ */
    val velocityThinning: Float = 0.35f,
    /** مقدار فشار کالیبره‌شده برای CUSTOM: ماکسیمم فشاری که قلم می‌دهد. */
    val customMaxPressure: Float = 1f,
    /** شدت بافت (دانهٔ کاغذ) برای مداد و قلم‌مو. ۰ = صاف. */
    val texture: Float = 0.5f
)

object StylusMath {

    /** نگاشت فشار خام ۰..۱ به فشار مؤثر ۰..۱ با منحنی و حساسیت. */
    fun applyCurve(
        raw: Float,
        curve: PressureCurve,
        sensitivity: Float = 1f,
        customMax: Float = 1f
    ): Float {
        var p = raw.coerceIn(0f, 1f)
        if (curve == PressureCurve.CUSTOM) {
            // فشار بیشینه‌ای که قلم واقعاً می‌دهد را به ۱ می‌رسانیم.
            val m = customMax.coerceIn(0.05f, 1f)
            p = (p / m).coerceIn(0f, 1f)
        }
        val gamma = when (curve) {
            PressureCurve.SOFT -> 0.55f   // با فشار کم هم ضخیم می‌شود
            PressureCurve.NORMAL, PressureCurve.CUSTOM -> 1f
            PressureCurve.FIRM -> 1.8f    // برای ضخیم شدن باید محکم‌تر فشرد
        }
        val shaped = p.toDouble().pow(gamma.toDouble()).toFloat()
        val s = sensitivity.coerceIn(0f, 1f)
        // s=0 ← فشار ثابت ۰٫۵؛ s=1 ← فشار کامل
        return (0.5f + (shaped - 0.5f) * s).coerceIn(0f, 1f)
    }

    /** ضخامت نهایی یک نقطه. */
    fun widthFor(cfg: StylusConfig, p: InkPoint, speedPxPerMs: Float = 0f): Float {
        val base = cfg.baseSize.coerceAtLeast(0.5f)
        val pr = p.pressure.coerceIn(0f, 1f)
        val lo = cfg.minWidthRatio.coerceIn(0.02f, 1f)
        val hi = cfg.maxWidthRatio.coerceIn(1f, 6f)
        var ratio = when (cfg.pen) {
            StylusPenType.BALLPOINT -> 0.85f + 0.3f * pr
            StylusPenType.MARKER -> 1f
            StylusPenType.HIGHLIGHTER -> 3.2f
            StylusPenType.FOUNTAIN, StylusPenType.BRUSH -> lo + (hi - lo) * pr
            StylusPenType.PENCIL -> {
                // پهنای مداد با شیب بیشتر می‌شود (خوابیده نوشتن = سایه‌زدن)
                val tiltN = (p.tilt / HALF_PI).coerceIn(0f, 1f)
                (0.7f + 0.6f * pr) + tiltN * 3.0f * cfg.tiltSensitivity
            }
            StylusPenType.CALLIGRAPHY -> 1f
        }
        if (cfg.pen == StylusPenType.BRUSH) {
            val tiltN = (p.tilt / HALF_PI).coerceIn(0f, 1f)
            ratio *= 1f + tiltN * 0.8f * cfg.tiltSensitivity
        }
        if (cfg.pen == StylusPenType.FOUNTAIN || cfg.pen == StylusPenType.BRUSH) {
            val v = (speedPxPerMs / 4f).coerceIn(0f, 1f)
            ratio *= 1f - v * 0.5f * cfg.velocityThinning.coerceIn(0f, 1f)
        }
        return max(0.4f, base * ratio)
    }

    /** شفافیت ۰..۲۵۵ نقطه. */
    fun alphaFor(cfg: StylusConfig, p: InkPoint): Int = when (cfg.pen) {
        StylusPenType.HIGHLIGHTER -> 90
        StylusPenType.MARKER -> (140 + 115 * p.pressure).toInt().coerceIn(0, 255)
        StylusPenType.PENCIL -> (90 + 165 * p.pressure).toInt().coerceIn(0, 255)
        // قلم‌مو: غلظت از ضخامت می‌آید؛ شفافیت متغیر در محل اتصال تکه‌ها لکه می‌اندازد
        StylusPenType.BRUSH -> 255
        else -> 255
    }

    /**
     * زاویهٔ نوک تخت برای خوشنویسی (رادیان). ضخامت = |sin(زاویهٔ حرکت − زاویهٔ نوک)|.
     */
    fun calligraphyWidth(base: Float, moveAngle: Float, nibAngle: Float = (Math.PI / 4).toFloat()): Float {
        val k = abs(kotlin.math.sin((moveAngle - nibAngle).toDouble())).toFloat()
        return max(base * 0.18f, base * 2.4f * k)
    }

    /** فاصلهٔ دو نقطه. */
    fun dist(a: InkPoint, b: InkPoint): Float = hypot(b.x - a.x, b.y - a.y)

    /** سرعت (پیکسل بر میلی‌ثانیه). */
    fun speed(a: InkPoint, b: InkPoint): Float {
        val dt = max(1L, b.t - a.t)
        return dist(a, b) / dt
    }

    /**
     * هموارسازی نمایی (EMA) روی مختصات و فشار؛ [amount] ۰ = بدون هموارسازی، ۱ = بسیار نرم.
     */
    fun smooth(prev: InkPoint?, cur: InkPoint, amount: Float): InkPoint {
        if (prev == null) return cur
        val a = amount.coerceIn(0f, 0.92f)
        val k = 1f - a
        return cur.copy(
            x = prev.x + (cur.x - prev.x) * k,
            y = prev.y + (cur.y - prev.y) * k,
            pressure = prev.pressure + (cur.pressure - prev.pressure) * max(k, 0.35f)
        )
    }

    /** میان‌یابی نقاط بین دو نقطه با گام [step] پیکسل (برای قلم‌های مهرمانند). */
    fun interpolate(a: InkPoint, b: InkPoint, step: Float): List<InkPoint> {
        val d = dist(a, b)
        if (d <= step || step <= 0f) return listOf(b)
        val n = (d / step).toInt().coerceAtLeast(1)
        val out = ArrayList<InkPoint>(n)
        for (i in 1..n) {
            val u = i.toFloat() / n
            out += InkPoint(
                a.x + (b.x - a.x) * u,
                a.y + (b.y - a.y) * u,
                a.pressure + (b.pressure - a.pressure) * u,
                a.t + ((b.t - a.t) * u).toLong(),
                a.tilt + (b.tilt - a.tilt) * u,
                a.orientation + (b.orientation - a.orientation) * u
            )
        }
        return out
    }

    /** آیا نقطه به‌اندازهٔ کافی از نقطهٔ قبل فاصله دارد (حذف لرزش بسیار ریز). */
    fun movedEnough(a: InkPoint, b: InkPoint, minDist: Float): Boolean = dist(a, b) >= minDist

    const val HALF_PI = (Math.PI / 2).toFloat()
}

/**
 * واسنجی (Calibration) فشار: چند نمونهٔ فشار می‌گیرد و بیشینه/میانگین را می‌سازد تا
 * قلم‌هایی که هیچ‌وقت به فشار ۱ نمی‌رسند هم کل بازهٔ ضخامت را بدهند.
 */
class PressureCalibrator {
    private val samples = ArrayList<Float>()

    fun add(rawPressure: Float) {
        if (rawPressure > 0f) samples += rawPressure.coerceIn(0f, 1f)
    }

    val count: Int get() = samples.size

    fun reset() = samples.clear()

    /** صدک ۹۵ام نمونه‌ها (تا یک جهش تصادفی بیشینه را خراب نکند)؛ بدون نمونه ← ۱. */
    fun maxPressure(): Float {
        if (samples.size < 8) return 1f
        val sorted = samples.sorted()
        val idx = ((sorted.size - 1) * 0.95f).toInt().coerceIn(0, sorted.size - 1)
        return min(1f, max(0.05f, sorted[idx]))
    }

    fun minPressure(): Float = if (samples.isEmpty()) 0f else samples.min()
}

/** گزارش توانایی‌های دستگاه ورودی قلم (برای صفحهٔ «اطلاعات قلم»). */
data class StylusCapabilities(
    val hasStylusDevice: Boolean,
    val deviceName: String,
    val supportsPressure: Boolean,
    val supportsTilt: Boolean,
    val supportsDistance: Boolean,
    val supportsEraserEnd: Boolean,
    val supportsButton: Boolean,
    val pressureMax: Float
)
