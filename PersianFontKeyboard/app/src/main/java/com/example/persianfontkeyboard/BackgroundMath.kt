package com.example.persianfontkeyboard

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * منطق خالصِ پس‌زمینه‌های مشترک (بدون وابستگی به اندروید تا آزمون‌پذیر باشد):
 * تاری، تیرگی، برچسب‌ها و قواعد امنِ ZIP کتابخانه.
 */

/** تاری جعبه‌ای (Box blur) روی آرایهٔ پیکسل ARGB؛ دو گذر برای نرمی بیشتر. */
object BoxBlur {

    /** بیشینهٔ تیرگی (٪) تا عکس کاملاً سیاه نشود. */
    const val MAX_DIM_PCT = 80
    const val MAX_BLUR_PCT = 100

    /** مقدار آلفای لایهٔ سیاه برای تیرگی [pct] درصد. */
    fun dimAlpha(pct: Int): Int = (pct.coerceIn(0, MAX_DIM_PCT) * 255 / 100)

    /** شعاع تاری (پیکسل) برای تصویری با ضلع کوتاهِ [shortSide] و شدت [pct] درصد. */
    fun radiusFor(pct: Int, shortSide: Int): Int {
        if (pct <= 0 || shortSide <= 0) return 0
        return max(1, (pct.coerceIn(0, MAX_BLUR_PCT) / 100f * shortSide * 0.05f).roundToInt())
    }

    fun blurArgb(src: IntArray, w: Int, h: Int, radius: Int): IntArray {
        if (radius <= 0 || w <= 0 || h <= 0 || src.size < w * h) return src.copyOf()
        val a = src.copyOf()
        val b = IntArray(src.size)
        repeat(2) {
            pass(a, b, w, h, radius, true)
            pass(b, a, w, h, radius, false)
        }
        return a
    }

    private fun pass(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val n = if (horizontal) w else h
        val lines = if (horizontal) h else w
        val step = if (horizontal) 1 else w
        val div = 2 * r + 1
        for (line in 0 until lines) {
            val base = if (horizontal) line * w else line
            var sa = 0; var sr = 0; var sg = 0; var sb = 0
            for (k in -r..r) {
                val p = src[base + min(max(k, 0), n - 1) * step]
                sa += p ushr 24; sr += (p shr 16) and 255; sg += (p shr 8) and 255; sb += p and 255
            }
            for (i in 0 until n) {
                dst[base + i * step] = ((sa / div) shl 24) or ((sr / div) shl 16) or ((sg / div) shl 8) or (sb / div)
                val rem = src[base + min(max(i - r, 0), n - 1) * step]
                val add = src[base + min(max(i + r + 1, 0), n - 1) * step]
                sa += (add ushr 24) - (rem ushr 24)
                sr += ((add shr 16) and 255) - ((rem shr 16) and 255)
                sg += ((add shr 8) and 255) - ((rem shr 8) and 255)
                sb += (add and 255) - (rem and 255)
            }
        }
    }
}

/** ذخیره و خواندنِ برچسب عکس‌های کتابخانه: هر خط «نام فایل ⇥ برچسب». */
object BgTagCodec {

    const val MAX_TAG_LEN = 24

    fun clean(tag: String?): String =
        (tag ?: "").replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim().take(MAX_TAG_LEN)

    fun encode(map: Map<String, String>): String =
        map.entries
            .filter { clean(it.value).isNotEmpty() && it.key.isNotBlank() && !it.key.contains('\t') && !it.key.contains('\n') }
            .joinToString("\n") { it.key + "\t" + clean(it.value) }

    fun decode(text: String?): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        if (text.isNullOrEmpty()) return out
        for (line in text.split('\n')) {
            val i = line.indexOf('\t')
            if (i <= 0) continue
            val name = line.substring(0, i).trim()
            val tag = clean(line.substring(i + 1))
            if (name.isNotEmpty() && tag.isNotEmpty()) out[name] = tag
        }
        return out
    }

    /** برچسب‌های یکتای نام‌های موجود، مرتب. */
    fun distinctTags(map: Map<String, String>, existing: Collection<String>): List<String> {
        val have = existing.toHashSet()
        return map.filterKeys { it in have }.values.map { clean(it) }.filter { it.isNotEmpty() }.distinct().sorted()
    }
}

/** قواعد امنِ ورودی ZIP: فقط نام‌های خودِ برنامه، اندازهٔ محدود و بدون مسیر. */
object BgArchiveRules {

    const val META = "meta.txt"
    const val MAX_ENTRIES = 400
    const val MAX_ENTRY_BYTES = 12L * 1024 * 1024
    const val MAX_TOTAL_BYTES = 220L * 1024 * 1024
    const val MAX_META_BYTES = 128 * 1024

    private val NAME = Regex("^bg_[0-9a-f]{6,40}\\.jpg$")

    /** فقط نام ساده (بدون پوشه، «..» یا مسیر) و با قالب عکس‌های کتابخانه. */
    fun isSafeImageName(entryName: String): Boolean = NAME.matches(entryName)

    /** نام پایانی مدخل (هر مسیری بریده می‌شود تا Zip-Slip ممکن نباشد). */
    fun baseName(entryName: String): String = entryName.substringAfterLast('/').substringAfterLast('\\')
}
