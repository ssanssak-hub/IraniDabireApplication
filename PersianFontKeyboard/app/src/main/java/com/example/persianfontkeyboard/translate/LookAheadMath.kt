package com.example.persianfontkeyboard.translate

import kotlin.math.abs
import kotlin.math.ceil

/*
 * ریاضیِ «پردازش جلوتر از پخش» برای زیرنویس و دوبلهٔ خودکار.
 * این فایل عمداً هیچ وابستگی‌ای به اندروید ندارد تا با تست‌های JUnit معمولی آزمایش شود.
 */

object LookAheadMath {
    const val MIN_LEAD_SEC = 30.0
    const val MAX_LEAD_SEC = 240.0

    /** سقف فاصلهٔ جلوتر در «دوبلهٔ پیشرفته». */
    const val MAX_LEAD_ADVANCED_SEC = 600.0

    /** فاصلهٔ آغازین تا وقتی هنوز تأخیری اندازه‌گیری نشده. */
    const val DEFAULT_LEAD_SUBTITLE = 45.0
    const val DEFAULT_LEAD_DUB = 90.0

    private const val MARGIN_SUBTITLE = 10.0
    private const val MARGIN_DUB = 20.0

    /** بافر اولیه پیش از شروع پخش. */
    const val PREROLL_AUTO = 0
    const val PREROLL_SHORT = 1
    const val PREROLL_LONG = 2

    /** «خیلی بلند»: دوبله ۶۰۰ ثانیه، زیرنویس ۱۲۰ ثانیه. */
    const val PREROLL_VERY_LONG = 3
    const val PREROLL_MAX_MODE = 3

    /** رفتار صدای اصلی فیلم هنگام خواندن دوبله. */
    const val ORIG_MUTE = 0
    const val ORIG_DUCK = 1
    const val ORIG_KEEP = 2

    /** صدک [p] (۰ تا ۱) به روش «نزدیک‌ترین رتبه». */
    fun percentile(values: List<Double>, p: Double): Double {
        if (values.isEmpty()) return 0.0
        val s = values.sorted()
        val rank = ceil(p.coerceIn(0.0, 1.0) * s.size).toInt().coerceIn(1, s.size)
        return s[rank - 1]
    }

    /**
     * فاصلهٔ هدف از پخش (ثانیه): L = p95(تأخیر کل) × ۱٫۵ + حاشیهٔ امن.
     * تأخیر کل = تشخیص گفتار + ترجمه (+ ساخت صدای دوبله). اگر هنوز اندازه‌ای نیست، مقدار پیش‌فرض.
     */
    fun leadSeconds(p95LatencySec: Double?, dubbing: Boolean, maxLead: Double = MAX_LEAD_SEC): Double {
        if (p95LatencySec == null || p95LatencySec <= 0.0) {
            return if (dubbing) DEFAULT_LEAD_DUB else DEFAULT_LEAD_SUBTITLE
        }
        val margin = if (dubbing) MARGIN_DUB else MARGIN_SUBTITLE
        return (p95LatencySec * 1.5 + margin).coerceIn(MIN_LEAD_SEC, maxOf(MIN_LEAD_SEC, maxLead))
    }

    /** چند ثانیه از فیلم پیش از شروع پخش آماده شود (زیرنویس کمتر، دوبله بیشتر). */
    fun prerollSeconds(dubbing: Boolean, mode: Int): Double = when (mode) {
        PREROLL_SHORT -> if (dubbing) 45.0 else 15.0
        PREROLL_LONG -> if (dubbing) 180.0 else 60.0
        PREROLL_VERY_LONG -> if (dubbing) 600.0 else 120.0
        else -> if (dubbing) 90.0 else 30.0
    }

    /** پیشرفت آماده‌سازی در بازهٔ [0, 1]: چه کسری از [needSec] ثانیهٔ پس از [startSec] پردازش شده. */
    fun readiness(processedUntil: Double, startSec: Double, needSec: Double): Double {
        if (needSec <= 0.0) return 1.0
        return ((processedUntil - startSec) / needSec).coerceIn(0.0, 1.0)
    }

    /** پردازش وقتی نگه داشته می‌شود که دست‌کم [lead] ثانیه از پخش جلوتر باشد (تا منابع هدر نرود). */
    fun shouldThrottle(decodedUntil: Double, playhead: Double, lead: Double): Boolean =
        decodedUntil - playhead >= lead

    /** آیا موقعیت پخش پرش کرده؟ (نه پیشروی عادی). */
    fun isSeek(prevPosSec: Double, posSec: Double, wallDtSec: Double, speed: Double, playing: Boolean, thresholdSec: Double = 2.0): Boolean {
        val expected = if (playing) prevPosSec + wallDtSec * speed else prevPosSec
        return abs(posSec - expected) > thresholdSec
    }

    /**
     * سرعت پخش صدای دوبله برای جاشدن در بازهٔ گفتار اصلی.
     * فقط تندتر می‌شود (اگر کوتاه‌تر شد سکوت می‌ماند، نه کشیدن مصنوعی) و حداکثر تا [maxSpeed].
     */
    fun dubFitSpeed(dubSec: Double, slotSec: Double, maxSpeed: Double = 1.25): Double {
        if (dubSec <= 0.0 || slotSec <= 0.0) return 1.0
        return (dubSec / slotSec).coerceIn(1.0, maxSpeed)
    }

    /** بلندی صدای اصلی فیلم هنگام خواندن دوبله، بر پایهٔ انتخاب کاربر. */
    fun originalLevel(mode: Int, duck: Float): Float = when (mode) {
        ORIG_MUTE -> 0f
        ORIG_KEEP -> 1f
        else -> duck.coerceIn(0.05f, 1f)
    }
}

/** نگه‌دارندهٔ تأخیرهای اخیر (ثانیه) برای محاسبهٔ p95؛ ایمن برای چند نخ. */
class LatencyTracker(private val capacity: Int = 60) {
    private val lock = Any()
    private val values = ArrayList<Double>()

    fun record(sec: Double) {
        if (sec.isNaN() || sec < 0.0) return
        synchronized(lock) {
            values.add(sec)
            while (values.size > capacity) values.removeAt(0)
        }
    }

    /** p95؛ تا سه نمونه جمع نشده null. */
    fun p95(): Double? = synchronized(lock) {
        if (values.size < 3) null else LookAheadMath.percentile(ArrayList(values), 0.95)
    }

    fun clear() = synchronized(lock) { values.clear() }
}
