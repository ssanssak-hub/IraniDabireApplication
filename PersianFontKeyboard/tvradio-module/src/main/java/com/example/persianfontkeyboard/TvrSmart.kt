package com.example.persianfontkeyboard

import kotlin.math.roundToInt

/**
 * منطق خالص (بدون وابستگی به اندروید؛ با TvrSmartTest آزموده می‌شود) برای امکانات هوشمند
 * «پخش زنده شبکه‌های تلویزیونی و رادیویی»:
 *  • [TvrPick]: انتخاب سالم‌ترین و سریع‌ترین لینک یک کانال + وضعیت «سالم / خراب» کل کانال
 *  • [TvNumberEntry]: شماره‌گیری کانال مثل کنترل تلویزیون
 *  • [TvGestureMath]: کشیدن انگشت بالا/پایین برای صدا و روشنایی
 *  • [TvSeekMath]: ۱۰ ثانیه عقب/جلو با دوبار ضربه روی لبه‌ها
 */

/** نتیجهٔ سنجش یک لینک: [status] همان مقدارهای TvrHealth (۱ سالم، ۰ نامشخص، ‎-۱ مرده)، [latencyMs] زمان رسیدن اولین بایت‌ها. */
class TvrProbe(val index: Int, val status: Int, val latencyMs: Long, val height: Int)

object TvrPick {
    // همان مقدارهای TvrHealth.OK / UNKNOWN / DEAD (جدا نوشته شده تا این فایل به اندروید وابسته نباشد)
    const val OK = 1
    const val UNKNOWN = 0
    const val DEAD = -1

    /**
     * بهترین لینک از میان [probes]:
     *  ۱) فقط لینک‌های سالم؛ سریع‌ترین لینک مبناست، ولی اگر لینکی با کیفیت بالاتر کمتر از ۵۰٪ + ۳۰۰ میلی‌ثانیه کندتر
     *     بود همان انتخاب می‌شود (کیفیت بهتر با تأخیر ناچیز).
     *  ۲) اگر هیچ لینکی قطعاً سالم نبود: اولین لینکِ «نامشخص» به ترتیب ذخیره‌شده (مثلاً لینک نیازمند ورود).
     *  ۳) اگر همه مرده بودند: [fallback].
     */
    fun best(probes: List<TvrProbe>, fallback: Int = 0): Int {
        val ok = probes.filter { it.status == OK }
        if (ok.isNotEmpty()) {
            val fastest = ok.minOf { it.latencyMs }
            val pool = ok.filter { it.latencyMs <= fastest * 1.5 + 300.0 }
            return pool.sortedWith(compareByDescending<TvrProbe> { it.height }.thenBy { it.latencyMs }.thenBy { it.index }).first().index
        }
        val unknown = probes.filter { it.status == UNKNOWN }
        if (unknown.isNotEmpty()) return unknown.minOf { it.index }
        return fallback
    }

    /**
     * وضعیت کل کانال از روی وضعیت لینک‌هایش (به ترتیب لینک‌ها؛ لینکِ سنجیده‌نشده = نامشخص):
     * سالم اگر دست‌کم یک لینک سالم باشد؛ «مرده» فقط وقتی هر لینکِ سنجیده‌شده مرده باشد و دست‌کم
     * min(تعداد لینک‌ها، ۲) لینک سنجیده شده باشد؛ وگرنه نامشخص.
     */
    fun itemState(statuses: List<Int>): Int {
        if (statuses.isEmpty()) return UNKNOWN
        if (statuses.any { it == OK }) return OK
        val tested = statuses.count { it != UNKNOWN }
        if (tested == 0) return UNKNOWN
        val allTestedDead = statuses.filter { it != UNKNOWN }.all { it == DEAD }
        return if (allTestedDead && tested >= minOf(statuses.size, 2)) DEAD else UNKNOWN
    }
}

/**
 * شماره‌گیری کانال: رقم‌ها پشت‌سرهم جمع می‌شوند؛ اگر [timeoutMs] رقم تازه‌ای نیاید یا تعداد رقم‌ها به
 * [maxDigits] برسد، شماره آمادهٔ پرش است. شماره‌ها از ۱ شروع می‌شوند (همان شمارهٔ «۳/۱۲۰» بالای صفحهٔ پخش).
 */
class TvNumberEntry(private val timeoutMs: Long = 1500L, private val maxDigits: Int = 4) {
    private val sb = StringBuilder()
    private var last = 0L

    val text: String get() = sb.toString()
    val isEmpty: Boolean get() = sb.isEmpty()
    val isFull: Boolean get() = sb.length >= maxDigits

    /** رقم را اضافه می‌کند و متن فعلی را برمی‌گرداند؛ اگر مکث طولانی بوده از نو شروع می‌شود. */
    fun press(digit: Int, now: Long): String {
        if (digit !in 0..9) return text
        if (sb.isNotEmpty() && now - last > timeoutMs) sb.setLength(0)
        if (sb.length >= maxDigits) sb.setLength(0)
        sb.append(digit)
        last = now
        return text
    }

    /** آیا مهلت رقم بعدی تمام شده (یا رقم‌ها پر شده) و باید پرش انجام شود؟ */
    fun due(now: Long): Boolean = sb.isNotEmpty() && (isFull || now - last >= timeoutMs)

    /** شمارهٔ ۱-مبنا را به اندیس ۰-مبنا در فهرستی به اندازهٔ [size] تبدیل می‌کند و ورودی را پاک می‌کند؛ ‎-۱ = نامعتبر. */
    fun commit(size: Int): Int {
        val n = sb.toString().toIntOrNull()
        sb.setLength(0)
        return if (n == null || n < 1 || n > size) -1 else n - 1
    }

    fun clear() = sb.setLength(0)
}

object TvGestureMath {
    /** کشیدن به‌اندازهٔ ۸۰٪ ارتفاع صفحه = تغییر کامل (۱٫۰). انگشت بالا = مثبت. */
    fun fractionDelta(dyPx: Float, heightPx: Float): Float =
        if (heightPx <= 0f) 0f else (-dyPx / (heightPx * 0.8f))

    /** روشنایی پنجره بین ۰٫۰۲ تا ۱ (صفر کامل صفحه را سیاه می‌کند). */
    fun brightness(current: Float, delta: Float): Float = (current + delta).coerceIn(0.02f, 1f)

    /** اندیس صدای سیستم برای کسر [fraction] (۰ تا ۱) از [maxVol]. */
    fun volumeIndex(maxVol: Int, fraction: Float): Int =
        (fraction.coerceIn(0f, 1f) * maxVol).roundToInt().coerceIn(0, maxVol)

    enum class Zone { LEFT, CENTER, RIGHT }

    /** سمت صفحه: ۳۵٪ چپ، ۳۰٪ وسط، ۳۵٪ راست. */
    fun zone(x: Float, width: Float): Zone {
        if (width <= 0f) return Zone.CENTER
        val f = x / width
        return when {
            f < 0.35f -> Zone.LEFT
            f > 0.65f -> Zone.RIGHT
            else -> Zone.CENTER
        }
    }
}

object TvSeekMath {
    const val STEP_MS = 10_000L

    /** اگر مقصد به این اندازه (میلی‌ثانیه) به انتهای بافر برسد، به لبهٔ زنده می‌رویم. */
    const val LIVE_EDGE_MARGIN_MS = 3_000L

    /**
     * موقعیت مقصد (میلی‌ثانیه) پس از [deltaMs] جابه‌جایی؛ ‎-۱ اگر پخش بافرِ قابل‌جستجو ندارد
     * ([windowDurMs] ≤ ۰ یعنی مدت نامعلوم/غیرقابل‌جستجو).
     */
    fun target(posMs: Long, deltaMs: Long, windowDurMs: Long): Long {
        if (windowDurMs <= 0L) return -1L
        return (posMs + deltaMs).coerceIn(0L, windowDurMs)
    }

    fun reachesLiveEdge(targetMs: Long, windowDurMs: Long): Boolean =
        windowDurMs > 0L && targetMs >= windowDurMs - LIVE_EDGE_MARGIN_MS
}
