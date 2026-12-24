package com.example.persianfontkeyboard.translate

import java.net.URI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/*
 * ریاضی و تحلیل‌گرهای «تأخیر عمدی + FFmpeg جدا» برای ترجمه و دوبلهٔ کانال‌های زندهٔ HLS.
 * این فایل عمداً هیچ وابستگی‌ای به اندروید ندارد تا با تست‌های JUnit معمولی آزمایش شود.
 *
 * ایدهٔ کلی:
 *   پلیر اصلی عمداً D ثانیه عقب‌تر از لبهٔ زنده پخش می‌کند، و یک FFmpeg جدا صدای نزدیک لبهٔ زنده را
 *   می‌خواند. موتور زیرنویس/دوبله D ثانیه فرصت دارد پیش از آن‌که پلیر به آن لحظه برسد نتیجه را آماده کند.
 */

/** کیفیتِ دریافتِ صدا برای خواندنِ جدا (انتخاب کاربر). */
object LiveEdgeQuality {
    const val AUTO = 0
    const val LOWEST = 1
    const val MEDIUM = 2
    const val HIGHEST = 3
    const val MAX_MODE = 3
}

/** حالتِ تأخیرِ پلیر. صفر یعنی خودکار؛ بقیه ثانیهٔ ثابت. */
object LiveEdgeDelay {
    const val AUTO = 0
    val FIXED_CHOICES = listOf(20, 30, 45, 60, 90)

    /** کمترین و بیشترین تأخیر مجاز (ثانیه). */
    const val MIN_SEC = 8.0
    const val MAX_SEC = 120.0

    /** حاشیهٔ امن از ابتدای پنجرهٔ زنده تا پلیر از آن بیرون نیفتد. */
    const val WINDOW_SAFETY_SEC = 8.0

    /**
     * تأخیر هدف (ثانیه).
     *  - [fixedSec] > 0: همان مقدار (با سقف پنجره)
     *  - خودکار: زیرنویس حدود ۱۵ تا ۳۰ ثانیه، دوبله ۳۰ تا ۹۰ ثانیه، بر پایهٔ p95 تأخیر پردازش
     * [windowSec]: طول پنجرهٔ زندهٔ کانال؛ null/نامعلوم یعنی محدودیتی اعمال نشود.
     */
    fun target(fixedSec: Int, dubbing: Boolean, p95LatencySec: Double?, windowSec: Double?, maxExtra: Double = MAX_SEC, slow: Boolean = false): Double {
        var t = if (fixedSec > 0) {
            fixedSec.toDouble()
        } else {
            val lat = p95LatencySec
            if (dubbing) {
                val base = if (lat == null || lat <= 0.0) 45.0 else lat * 1.5 + 20.0
                base.coerceIn(30.0, 90.0)
            } else {
                val base = if (lat == null || lat <= 0.0) 20.0 else lat * 1.5 + 8.0
                if (slow) (if (lat == null || lat <= 0.0) 45.0 else base).coerceIn(30.0, 90.0) else base.coerceIn(15.0, 30.0)
            }
        }
        t = t.coerceIn(MIN_SEC, maxExtra)
        if (windowSec != null && windowSec > 0.0) {
            val cap = max(MIN_SEC, windowSec - WINDOW_SAFETY_SEC)
            t = min(t, cap)
        }
        return t
    }
}

/** یک خط رنگ/کیفیت در فهرست اصلی HLS. */
data class HlsVariant(
    val bandwidth: Long,
    val uri: String,
    val hasVideo: Boolean,
    val audioGroup: String?
)

/** یک مسیر صدای جدا (EXT-X-MEDIA:TYPE=AUDIO با URI). */
data class HlsAudioRendition(
    val group: String,
    val uri: String,
    val language: String?,
    val isDefault: Boolean,
    val name: String?
)

sealed class HlsDoc {
    class Master(val variants: List<HlsVariant>, val audio: List<HlsAudioRendition>) : HlsDoc()

    class Media(
        val durations: List<Double>,
        val targetDuration: Double,
        val mediaSequence: Long,
        val ended: Boolean
    ) : HlsDoc() {
        val totalSec: Double get() = durations.sum()
    }
}

object HlsParse {

    /** صفت‌های یک خط «#EXT-X-…:A=1,B="x,y"» را جدا می‌کند (کاما داخل نقل‌قول جدا نمی‌شود). */
    fun attributes(s: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        var i = 0
        val n = s.length
        while (i < n) {
            while (i < n && (s[i] == ',' || s[i] == ' ')) i++
            val eq = s.indexOf('=', i)
            if (eq < 0) break
            val key = s.substring(i, eq).trim().uppercase()
            i = eq + 1
            val value: String
            if (i < n && s[i] == '"') {
                val end = s.indexOf('"', i + 1).let { if (it < 0) n else it }
                value = s.substring(i + 1, end)
                i = min(n, end + 1)
            } else {
                val end = s.indexOf(',', i).let { if (it < 0) n else it }
                value = s.substring(i, end).trim()
                i = end
            }
            if (key.isNotEmpty()) out[key] = value
        }
        return out
    }

    /** نشانی نسبی را نسبت به [base] کامل می‌کند؛ اگر خراب بود همان ورودی. */
    fun resolve(base: String, ref: String): String {
        return try {
            URI(base).resolve(ref.trim()).toString()
        } catch (_: Throwable) {
            ref.trim()
        }
    }

    private val VIDEO_CODEC = Regex("(avc|hvc|hev|dvh|vp0|vp9|av01|mp4v)", RegexOption.IGNORE_CASE)

    fun parse(text: String, baseUrl: String): HlsDoc? {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty() || !lines[0].startsWith("#EXTM3U")) return null
        return if (lines.any { it.startsWith("#EXT-X-STREAM-INF") }) parseMaster(lines, baseUrl) else parseMedia(lines)
    }

    private fun parseMaster(lines: List<String>, baseUrl: String): HlsDoc {
        val variants = ArrayList<HlsVariant>()
        val audio = ArrayList<HlsAudioRendition>()
        var i = 0
        while (i < lines.size) {
            val l = lines[i]
            if (l.startsWith("#EXT-X-MEDIA:")) {
                val a = attributes(l.substringAfter(':'))
                val uri = a["URI"]
                if (a["TYPE"].equals("AUDIO", true) && !uri.isNullOrBlank()) {
                    audio.add(
                        HlsAudioRendition(
                            group = a["GROUP-ID"].orEmpty(),
                            uri = resolve(baseUrl, uri),
                            language = a["LANGUAGE"],
                            isDefault = a["DEFAULT"].equals("YES", true),
                            name = a["NAME"]
                        )
                    )
                }
            } else if (l.startsWith("#EXT-X-STREAM-INF:")) {
                val a = attributes(l.substringAfter(':'))
                var j = i + 1
                while (j < lines.size && lines[j].startsWith("#")) j++
                if (j < lines.size) {
                    val codecs = a["CODECS"]
                    val hasVideo = a.containsKey("RESOLUTION") || (codecs != null && VIDEO_CODEC.containsMatchIn(codecs))
                    variants.add(
                        HlsVariant(
                            bandwidth = (a["AVERAGE-BANDWIDTH"] ?: a["BANDWIDTH"])?.toLongOrNull() ?: 0L,
                            uri = resolve(baseUrl, lines[j]),
                            hasVideo = hasVideo,
                            audioGroup = a["AUDIO"]
                        )
                    )
                    i = j
                }
            }
            i++
        }
        return HlsDoc.Master(variants, audio)
    }

    private fun parseMedia(lines: List<String>): HlsDoc {
        val durs = ArrayList<Double>()
        var target = 0.0
        var seq = 0L
        var ended = false
        for (l in lines) {
            when {
                l.startsWith("#EXT-X-TARGETDURATION:") -> target = l.substringAfter(':').trim().toDoubleOrNull() ?: target
                l.startsWith("#EXT-X-MEDIA-SEQUENCE:") -> seq = l.substringAfter(':').trim().toLongOrNull() ?: seq
                l.startsWith("#EXT-X-ENDLIST") -> ended = true
                l.startsWith("#EXTINF:") -> {
                    val d = l.substringAfter(':').substringBefore(',').trim().toDoubleOrNull()
                    if (d != null && d > 0.0) durs.add(d)
                }
            }
        }
        if (target <= 0.0 && durs.isNotEmpty()) target = ceil(durs.maxOrNull() ?: 0.0)
        return HlsDoc.Media(durs, target, seq, ended)
    }

    /**
     * کدام فهرست را بخوانیم؟ بر پایهٔ کیفیتِ انتخابی.
     * اگر خط‌های رنگ به یک «مسیر صدای جدا» وصل باشند، همان مسیر صدا (کم‌حجم‌ترین، فقط صدا) خوانده می‌شود.
     *
     * @param estBitrateBps سرعت تخمینیِ اینترنت (بیت بر ثانیه)؛ ۰ یعنی نامعلوم
     * @param metered اینترنت سیم‌کارت/حجمی
     * @param preferLang زبان صدای دلخواه (مثل en)؛ فقط برای مسیرهای صدای جدا
     */
    fun pick(master: HlsDoc.Master, quality: Int, estBitrateBps: Long, metered: Boolean, preferLang: String?): String? {
        if (master.variants.isEmpty()) return master.audio.firstOrNull()?.uri
        val sorted = master.variants.sortedBy { it.bandwidth }
        val chosen: HlsVariant = when (quality) {
            LiveEdgeQuality.LOWEST -> sorted.first()
            LiveEdgeQuality.HIGHEST -> sorted.last()
            LiveEdgeQuality.MEDIUM -> {
                val pool = sorted.filter { it.hasVideo }.ifEmpty { sorted }
                pool[pool.size / 2]
            }
            else -> {
                // خودکار: بالاترین کیفیتی که حداکثر ۳۰٪ سرعت اینترنت را بگیرد؛ حجمی یا نامعلوم → پایین‌ترین
                if (metered || estBitrateBps <= 0L) {
                    sorted.first()
                } else {
                    val budget = estBitrateBps * 0.30
                    sorted.lastOrNull { it.bandwidth <= budget } ?: sorted.first()
                }
            }
        }
        // مسیر صدای جدا: فقط صدا، کم‌حجم‌تر از هر خط رنگ
        val g = chosen.audioGroup
        if (g != null) {
            val inGroup = master.audio.filter { it.group == g }
            if (inGroup.isNotEmpty()) {
                val byLang = if (!preferLang.isNullOrBlank()) {
                    inGroup.firstOrNull { sameLang(it.language, preferLang) }
                } else null
                val pick = byLang ?: inGroup.firstOrNull { it.isDefault } ?: inGroup.first()
                return pick.uri
            }
        }
        return chosen.uri
    }

    fun sameLang(a: String?, b: String?): Boolean {
        if (a.isNullOrBlank() || b.isNullOrBlank()) return false
        val x = a.trim().lowercase()
        val y = b.trim().lowercase()
        return x == y || (x.length >= 2 && y.length >= 2 && x.substring(0, 2) == y.substring(0, 2))
    }

    /**
     * چند قطعه از انتهای فهرست پیش برویم تا FFmpeg حدود [ageSec] ثانیه عقب‌تر از لبهٔ زنده شروع کند؟
     * خروجی: (تعداد قطعه از انتها، سنِ تخمینیِ آغاز آن قطعه نسبت به لبهٔ زنده بر حسب ثانیه).
     */
    fun startFromEnd(media: HlsDoc.Media, ageSec: Double): Pair<Int, Double> {
        val d = media.durations
        if (d.isEmpty()) return 1 to 0.0
        var acc = 0.0
        var n = 0
        for (i in d.indices.reversed()) {
            acc += d[i]
            n++
            if (acc >= ageSec) break
        }
        return n to acc
    }
}

/**
 * ساعت مشترکِ «زمان محتوا» برای موتور زیرنویس/دوبله.
 *
 *  • برچسبِ زمانیِ نمونه‌های FFmpeg: ثانیه از [t0WallMs]، بر پایهٔ سنِ تخمینیِ همان نمونه.
 *  • موقعیتِ پلیر در همین محور: (اکنون − تأخیر زنده) − t0 + [driftSec].
 *    [driftSec] خطای تخمینِ آغازِ FFmpeg است که با هم‌ترازکنندهٔ صدا و تنظیم دستی اصلاح می‌شود.
 */
class LiveEdgeClock(val t0WallMs: Long) {
    @Volatile var autoDriftSec = 0.0
    @Volatile var manualSec = 0.0

    /**
     * آخرین «تأخیر از لبهٔ زنده»ی پلیر (میلی‌ثانیه). پلیر فقط از نخ اصلی پرسیده می‌شود؛ نخ اصلی هر ۲۰۰ میلی‌ثانیه
     * این مقدار را اینجا می‌گذارد تا نخ‌های دیگر (خواندن FFmpeg، شنود صدا) بدون دست‌زدن به پلیر از آن بخوانند.
     */
    @Volatile var liveOffsetMs = 0L

    /** محور پلیر (بدون اصلاح) در لحظهٔ [nowWallMs] با آخرین تأخیر ثبت‌شده. */
    fun playerAxisNow(nowWallMs: Long): Double = rawPlayerAxis(nowWallMs, liveOffsetMs)

    /** موقعیت با آخرین تأخیر ثبت‌شده. */
    fun positionNow(nowWallMs: Long): Double = position(nowWallMs, liveOffsetMs)

    /** موقعیتِ محتوایی که الان در گوشی شنیده می‌شود، در محور برچسب‌های FFmpeg. */
    fun position(nowWallMs: Long, liveOffsetMs: Long): Double =
        (nowWallMs - liveOffsetMs - t0WallMs) / 1000.0 + autoDriftSec + manualSec

    /** محور بدون اصلاح (برای هم‌تراز کردن). */
    fun rawPlayerAxis(wallMs: Long, liveOffsetMs: Long): Double = (wallMs - liveOffsetMs - t0WallMs) / 1000.0

    /** برچسبِ زمانیِ نمونه‌ای که [sinceStartSec] ثانیه بعد از نمونهٔ اول رسیده، وقتی نمونهٔ اول [firstAgeSec] ثانیه پیر بود. */
    fun readerLabel(startWallMs: Long, firstAgeSec: Double, sinceStartSec: Double): Double =
        (startWallMs - t0WallMs) / 1000.0 - firstAgeSec + sinceStartSec
}

/**
 * هم‌ترازکنندهٔ صدا: پوشهٔ انرژیِ دو صدا را (صدای پلیر و صدای FFmpeg) با هم مقایسه می‌کند تا فاصلهٔ
 * دقیقشان پیدا شود. هر قاب [FRAME_SEC] ثانیه است.
 *
 * محور هر دو بر حسب «قاب» است: صدای پلیر در محور [LiveEdgeClock.rawPlayerAxis]، صدای FFmpeg در محور برچسبش.
 * رابطه: envPlayer(y) ≈ envReader(y + drift) ⇒ drift را پیدا می‌کنیم.
 */
class EnvelopeAligner(private val capacityFrames: Int = 6000) {
    companion object {
        const val FRAME_SEC = 0.05

        /** حداقل همبستگی برای پذیرفتن نتیجه. */
        const val MIN_CORR = 0.45

        /** نتیجه باید از بهترین همبستگی در فاصلهٔ بیش از ۱ ثانیه دست‌کم این‌قدر بهتر باشد. */
        const val MIN_MARGIN = 0.08

        /** کمترین انرژیِ ورودی (RMS روی ۳۲۷۶۸) تا پنجره «گفتار/صدا» حساب شود. */
        const val MIN_ACTIVITY = 0.15
    }

    class Result(val driftSec: Double, val corr: Double)

    private val lock = Any()
    private val player = HashMap<Long, Float>()
    private val reader = HashMap<Long, Float>()

    private fun put(m: HashMap<Long, Float>, frame: Long, v: Float) {
        m[frame] = v
        if (m.size > capacityFrames) {
            val minKey = m.keys.minOrNull() ?: return
            // یک‌جا ۱۰٪ از قدیمی‌ترها را حذف می‌کنیم تا هر بار جستجوی کمینه لازم نباشد
            val cut = minKey + capacityFrames / 10
            val iter = m.keys.iterator()
            while (iter.hasNext()) if (iter.next() < cut) iter.remove()
        }
    }

    /** انرژیِ یک قاب (RMS نرمال‌شده)؛ هر دو منبع باید با همین تابع پوشه بسازند. */
    fun rms(pcm: ShortArray, from: Int, to: Int): Float {
        if (to <= from) return 0f
        var s = 0.0
        for (i in from until to) {
            val v = pcm[i].toDouble() / 32768.0
            s += v * v
        }
        return sqrt(s / (to - from)).toFloat()
    }

    fun addPlayer(axisSec: Double, rms: Float) = synchronized(lock) { put(player, Math.floor(axisSec / FRAME_SEC).toLong(), rms) }
    fun addReader(axisSec: Double, rms: Float) = synchronized(lock) { put(reader, Math.floor(axisSec / FRAME_SEC).toLong(), rms) }

    fun clear() = synchronized(lock) { player.clear(); reader.clear() }

    /**
     * فاصلهٔ drift را در بازهٔ [minDrift, maxDrift] (ثانیه) پیدا می‌کند؛ null اگر مطمئن نیست
     * (صدا ساکت، داده کم یا چند قلّهٔ هم‌ارزش).
     * [windowSec]: طول پنجرهٔ تازه‌ترین صدای پلیر که مقایسه می‌شود.
     */
    fun solve(minDrift: Double, maxDrift: Double, windowSec: Double = 30.0): Result? {
        val pl: Map<Long, Float>
        val rd: Map<Long, Float>
        synchronized(lock) {
            pl = HashMap(player)
            rd = HashMap(reader)
        }
        if (pl.size < 120 || rd.size < 120) return null
        val newest = pl.keys.maxOrNull() ?: return null
        val win = (windowSec / FRAME_SEC).toInt()
        val start = newest - win
        val frames = (start..newest).filter { pl.containsKey(it) }
        if (frames.size < win / 2) return null

        val pv = DoubleArray(frames.size) { pl[frames[it]]!!.toDouble() }
        // ساکت یا تقریباً ثابت
        val pMax = pv.maxOrNull() ?: return null
        val pMin = pv.minOrNull() ?: return null
        if (pMax < MIN_ACTIVITY * 0.2 || pMax - pMin < 1e-4) return null

        val lo = Math.floor(minDrift / FRAME_SEC).toInt()
        val hi = Math.ceil(maxDrift / FRAME_SEC).toInt()
        if (hi < lo) return null
        var best = Double.NEGATIVE_INFINITY
        var bestLag = 0
        val scores = DoubleArray(hi - lo + 1) { Double.NEGATIVE_INFINITY }
        val rv = DoubleArray(frames.size)
        val has = BooleanArray(frames.size)
        for (lag in lo..hi) {
            var n = 0
            var rSum = 0.0
            var pSum = 0.0
            for (k in frames.indices) {
                val r = rd[frames[k] + lag]
                has[k] = r != null
                if (r != null) {
                    rv[k] = r.toDouble()
                    rSum += rv[k]
                    pSum += pv[k]
                    n++
                }
            }
            if (n < frames.size * 0.6) continue
            val rMean = rSum / n
            val pMean = pSum / n
            var cov = 0.0
            var pVar = 0.0
            var rVar = 0.0
            for (k in frames.indices) {
                if (!has[k]) continue
                val a = pv[k] - pMean
                val b = rv[k] - rMean
                cov += a * b
                pVar += a * a
                rVar += b * b
            }
            val denom = sqrt(pVar * rVar)
            if (denom < 1e-9) continue
            val c = cov / denom
            scores[lag - lo] = c
            if (c > best) {
                best = c
                bestLag = lag
            }
        }
        if (best < MIN_CORR) return null
        // بهترین مقدار در فاصلهٔ بیش از ۱ ثانیه از قلّه نباید به آن نزدیک باشد (جلوگیری از تشخیص اشتباه روی موسیقی تکراری)
        var second = Double.NEGATIVE_INFINITY
        val excl = (1.0 / FRAME_SEC).toInt()
        for (lag in lo..hi) {
            if (abs(lag - bestLag) <= excl) continue
            val s = scores[lag - lo]
            if (s > second) second = s
        }
        if (second > Double.NEGATIVE_INFINITY && best - second < MIN_MARGIN) return null
        return Result(bestLag * FRAME_SEC, best)
    }
}


/** محاسبهٔ فاصلهٔ از لبهٔ زنده وقتی ExoPlayer آن را نمی‌دهد (HLS بدون PROGRAM-DATE-TIME)؛ با LiveEdgeOffsetTest آزموده می‌شود. */
object LiveEdgeOffsetMath {
    const val UNSET = Long.MIN_VALUE + 1

    /** [windowDurationMs] طول پنجرهٔ زنده و [positionInWindowMs] جای پخش در همان پنجره؛ [UNSET] اگر معلوم نیست. */
    fun fromWindow(windowDurationMs: Long, positionInWindowMs: Long): Long =
        if (windowDurationMs <= 0L) UNSET else (windowDurationMs - positionInWindowMs).coerceAtLeast(0L)
}
