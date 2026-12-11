package com.example.persianfontkeyboard.mediatext

import java.util.Locale
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min

/** ضریب بلندی صدای اصلی فیلم که دوبلرها (دوبلهٔ ترجمه) هنگام بی‌صدا/کم‌صداکردن در آن ضرب می‌کنند. */
object AudioMix {
    @Volatile var originalFactor: Float = 1f
}

/** حالت پخش صدای اصلی و صدای افزوده (دوبله). */
enum class DubMode { DUB_ONLY, BOTH, ORIGINAL_ONLY }

/** منطق خالص: بلندی صدا، همگام‌سازی و چیدن جمله‌های دوبله روی خط زمان. */
object DubMath {

    /** ضریب صدای اصلی از حالت و اسلایدر (۰ تا ۱۰۰). */
    fun originalFactor(mode: DubMode, percent: Int): Float =
        if (mode == DubMode.DUB_ONLY) 0f else percent.coerceIn(0, 100) / 100f

    /** بلندی ExoPlayer برای صدای دوبله (حداکثر ۱)؛ بالاتر از ۱۰۰٪ را [boostMillibel] جبران می‌کند. */
    fun dubVolume(mode: DubMode, percent: Int): Float =
        if (mode == DubMode.ORIGINAL_ONLY) 0f else min(1f, percent.coerceIn(0, 200) / 100f)

    /** تقویت اضافه (میلی‌بل) برای درصد بالای ۱۰۰ (۲۰۰٪ ≈ ‎+۶ دسی‌بل). */
    fun boostMillibel(percent: Int): Int {
        val p = percent.coerceIn(0, 200)
        if (p <= 100) return 0
        return (2000 * log10(p / 100.0)).toInt()
    }

    /** آیا صدای دوبله باید با فیلم پخش شود؟ */
    fun dubShouldPlay(mode: DubMode): Boolean = mode != DubMode.ORIGINAL_ONLY

    /** موقعیت صدای دوبله برای موقعیت فیلم (میلی‌ثانیه)؛ [offsetMs] مثبت = دوبله دیرتر. */
    fun dubPosition(moviePosMs: Long, offsetMs: Long): Long = max(0L, moviePosMs - offsetMs)

    /** آیا فاصلهٔ دو صدا از حد مجاز بیشتر است و باید دوبله دوباره همگام شود؟ */
    fun needsResync(moviePosMs: Long, dubPosMs: Long, offsetMs: Long, toleranceMs: Long = 350): Boolean =
        abs(dubPosMs - dubPosition(moviePosMs, offsetMs)) > toleranceMs

    fun offsetLabel(ms: Long): String {
        val s = ms / 1000.0
        return String.format(Locale.US, "%+.1f s", s)
    }

    // ───────────── چیدن جمله‌های دوبله ─────────────

    class Placed(val start: Double, val tempo: Double)

    /**
     * جای هر جملهٔ دوبله روی خط زمان:
     *  - هر جمله سر زمان خودش شروع می‌شود، مگر جملهٔ قبلی هنوز تمام نشده که آن‌وقت پشت آن می‌آید (روی هم نمی‌افتد)؛
     *  - اگر از بازهٔ تا شروع جملهٔ بعد بلندتر باشد با ضریب [tempo] (تا [maxTempo]) تندتر خوانده می‌شود.
     * @param starts زمان شروع خواسته‌شده هر جمله (ثانیه، صعودی)
     * @param durs مدت صدای ساخته‌شدهٔ هر جمله (ثانیه)
     */
    fun place(starts: DoubleArray, durs: DoubleArray, maxTempo: Double = 1.5, gap: Double = 0.04): List<Placed> {
        val out = ArrayList<Placed>(starts.size)
        var cursor = 0.0
        for (i in starts.indices) {
            val want = starts[i]
            val dur = durs.getOrElse(i) { 0.0 }
            val begin = max(want, cursor)
            val slot = if (i + 1 < starts.size) starts[i + 1] - begin else Double.MAX_VALUE
            var tempo = 1.0
            if (dur > 0 && slot > 0.2 && dur > slot) tempo = min(maxTempo, dur / slot)
            out.add(Placed(begin, tempo))
            cursor = begin + (if (dur > 0) dur / tempo else 0.0) + gap
        }
        return out
    }
}

/** تنظیمات ماندگار صدای دوبلهٔ هر فیلم. */
class DubSettings(
    var source: String? = null,
    var name: String = "",
    var mode: DubMode = DubMode.DUB_ONLY,
    var origPercent: Int = 100,
    var dubPercent: Int = 100,
    var offsetMs: Long = 0L
) {
    fun toJson(): String = org.json.JSONObject()
        .put("source", source ?: org.json.JSONObject.NULL).put("name", name).put("mode", mode.name)
        .put("orig", origPercent).put("dub", dubPercent).put("offset", offsetMs).toString()

    companion object {
        fun fromJson(s: String?): DubSettings {
            if (s.isNullOrBlank()) return DubSettings()
            return try {
                val o = org.json.JSONObject(s)
                DubSettings(
                    if (o.isNull("source")) null else o.optString("source"),
                    o.optString("name"),
                    try { DubMode.valueOf(o.optString("mode")) } catch (_: Throwable) { DubMode.DUB_ONLY },
                    o.optInt("orig", 100).coerceIn(0, 100),
                    o.optInt("dub", 100).coerceIn(0, 200),
                    o.optLong("offset", 0L).coerceIn(-60_000L, 60_000L)
                )
            } catch (_: Throwable) {
                DubSettings()
            }
        }
    }
}

/** ساخت دستور FFmpeg برای گذاشتن صدای دوبله روی فیلم (تصویر بدون بازکدگذاری کپی می‌شود). */
object DubCommand {

    private fun q(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    private fun vol(percent: Int) = String.format(Locale.US, "%.3f", percent.coerceIn(0, 200) / 100.0)

    /** فیلتر جابه‌جایی زمانی صدای دوبله: مثبت = دیرتر، منفی = زودتر. */
    fun offsetFilter(offsetMs: Long): String = when {
        offsetMs > 0 -> "adelay=$offsetMs:all=1,"
        offsetMs < 0 -> String.format(Locale.US, "atrim=start=%.3f,asetpts=PTS-STARTPTS,", -offsetMs / 1000.0)
        else -> ""
    }

    /**
     * @param keepOriginal false = صدای اصلی کاملاً حذف شود و فقط دوبله بماند؛ true = هر دو با بلندی‌های داده‌شده
     * @param originalHasAudio اگر فیلم صدا ندارد، همیشه فقط دوبله گذاشته می‌شود
     * @param mp4 true = خروجی mp4 (با faststart)، false = mkv
     */
    fun merge(
        video: String,
        dubAudio: String,
        out: String,
        keepOriginal: Boolean,
        originalHasAudio: Boolean,
        origPercent: Int,
        dubPercent: Int,
        offsetMs: Long,
        mp4: Boolean
    ): String {
        val sb = StringBuilder("-y -i ").append(q(video)).append(" -i ").append(q(dubAudio)).append(' ')
        val dubChain = offsetFilter(offsetMs) + "volume=" + vol(dubPercent)
        if (keepOriginal && originalHasAudio) {
            sb.append("-filter_complex ")
                .append(q("[0:a:0]volume=${vol(origPercent)}[a0];[1:a:0]$dubChain[a1];[a0][a1]amix=inputs=2:duration=first:normalize=0[a]"))
        } else {
            // apad + -shortest: فیلم طول خروجی را تعیین می‌کند، حتی اگر دوبله کوتاه‌تر یا بلندتر باشد
            sb.append("-filter_complex ").append(q("[1:a:0]$dubChain,apad[a]")).append(" -shortest")
        }
        sb.append(" -map 0:v:0 -map \"[a]\" -sn -dn -c:v copy -c:a aac -b:a 192k")
        if (mp4) sb.append(" -movflags +faststart")
        sb.append(' ').append(q(out))
        return sb.toString()
    }

    /** پسوند خروجی: mp4 فقط برای کانتینرهای سازگار؛ بقیه mkv تا کپی تصویر شکست نخورد. */
    fun outputExt(sourceName: String): String =
        if (sourceName.substringAfterLast('.', "").lowercase(Locale.ROOT) in setOf("mp4", "m4v", "mov")) "mp4" else "mkv"
}
