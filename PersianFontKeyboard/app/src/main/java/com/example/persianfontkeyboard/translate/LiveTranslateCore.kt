package com.example.persianfontkeyboard.translate

import com.example.persianfontkeyboard.SubtitleLine
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/*
 * هستهٔ منطقی «ترجمهٔ زنده» برای پلیر آنلاین فیلم.
 * این فایل عمداً هیچ وابستگی‌ای به اندروید ندارد تا با تست‌های JUnit معمولی آزمایش شود.
 */

/** جست‌وجوی خط زیرنویسِ در حال نمایش (همان منطقِ قدیمی پلیر، جدا شده تا قابل‌آزمایش باشد). */
object SubtitleLookup {
    /**
     * اندیس خطی که در لحظهٔ [t] باید دیده شود، یا ‎-۱‎.
     * خط‌ها باید بر پایهٔ زمان شروع مرتب باشند؛ تا چهار خطِ هم‌پوشان بررسی می‌شود.
     */
    fun cueIndexAt(lines: List<SubtitleLine>, t: Double): Int {
        if (lines.isEmpty()) return -1
        var lo = 0
        var hi = lines.size - 1
        var idx = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].startSeconds <= t) {
                idx = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        var i = idx
        while (i >= 0 && i > idx - 4) {
            if (t <= lines[i].endSeconds) return i
            i--
        }
        return -1
    }

    /** نخستین خطی که شروعش از [t] کمتر نیست (برای نقطهٔ شروعِ اولویت ترجمه)؛ اگر نبود آخرین خط. */
    fun firstIndexFrom(lines: List<SubtitleLine>, t: Double): Int {
        if (lines.isEmpty()) return 0
        var lo = 0
        var hi = lines.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].startSeconds < t) lo = mid + 1 else hi = mid
        }
        return lo.coerceAtMost(lines.size - 1)
    }
}

/** ترتیب ترجمهٔ خط‌ها: از جای فعلی فیلم به جلو، و بعد برای عقب. */
object TranslationOrder {
    /** نزدیک‌ترین خطِ هنوز «برداشته‌نشده» از [from] به بعد؛ اگر نبود، به عقب. ‎-۱‎ یعنی همه برداشته شده‌اند. */
    fun next(taken: BooleanArray, from: Int): Int {
        if (taken.isEmpty()) return -1
        val start = from.coerceIn(0, taken.size - 1)
        for (i in start until taken.size) if (!taken[i]) return i
        for (i in start - 1 downTo 0) if (!taken[i]) return i
        return -1
    }
}

/** یک خط زیرنویسِ دو‌زبانه برای نمایش؛ [secondary] اگر باشد با قلم کوچک‌تر زیر متن اصلی می‌آید. */
class CaptionText(val primary: String, val secondary: String?)

object CaptionMix {
    const val SHOW_TRANSLATED = 0
    const val SHOW_BILINGUAL = 1
    const val SHOW_ORIGINAL = 2

    fun mix(original: String, translated: String?, mode: Int): CaptionText {
        val tr = translated?.trim().orEmpty()
        if (tr.isEmpty() || mode == SHOW_ORIGINAL) return CaptionText(original, null)
        if (tr == original.trim()) return CaptionText(original, null)
        return if (mode == SHOW_BILINGUAL) CaptionText(tr, original) else CaptionText(tr, null)
    }

    /** مدت‌زمانِ لازم برای خواندنِ یک خط (ثانیه). */
    fun readSeconds(text: String): Double = (text.length / 14.0).coerceIn(1.6, 7.0)

    /** متن خروجیِ SRT برای یک خط؛ در حالت دوزبانه ترجمه بالا و اصل پایین. */
    fun forExport(original: String, translated: String?, bilingual: Boolean): String {
        val tr = translated?.trim().orEmpty()
        if (tr.isEmpty() || tr == original.trim()) return original
        return if (bilingual) tr + "\n" + original else tr
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// ترک زیرنویسِ زنده (خط‌هایی که از صدای فیلم ساخته می‌شوند)
// ─────────────────────────────────────────────────────────────────────────────

class LiveCue(val id: Long, val start: Double, val end: Double, val original: String) {
    @Volatile var translated: String? = null
    /** تا کی نمایش داده شود؛ اگر ترجمه دیر برسد از «لحظهٔ رسیدن + زمان خواندن» بیشتر از [end] است. */
    @Volatile var showUntil: Double = end
}

/** فهرست مرتب و همگام (thread-safe) از خط‌های زنده. */
class LiveTrack(private val maxCues: Int = 4000) {
    private val lock = Any()
    private val list = ArrayList<LiveCue>()
    private var nextId = 1L

    val size: Int get() = synchronized(lock) { list.size }

    /**
     * یک خط می‌افزاید. اگر کاربر به عقب رفته و بخشی دوباره شناسایی شود، خط‌های قدیمیِ هم‌بازه حذف می‌شوند.
     */
    fun add(start: Double, end: Double, text: String): LiveCue = synchronized(lock) {
        val s = max(0.0, start)
        val e = max(s + 0.3, end)
        val iter = list.iterator()
        while (iter.hasNext()) {
            val old = iter.next()
            if (old.start >= s - 0.25 && old.start < e) iter.remove()
        }
        val cue = LiveCue(nextId++, s, e, text)
        var lo = 0
        var hi = list.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (list[mid].start <= s) lo = mid + 1 else hi = mid
        }
        list.add(lo, cue)
        while (list.size > maxCues) list.removeAt(0)
        cue
    }

    /** خطی که در لحظهٔ [t] باید دیده شود (بین شروع و [LiveCue.showUntil])، یا null. */
    fun cueAt(t: Double): LiveCue? = synchronized(lock) {
        var lo = 0
        var hi = list.size - 1
        var idx = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (list[mid].start <= t) {
                idx = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        var i = idx
        while (i >= 0 && i > idx - 4) {
            val c = list[i]
            if (t <= c.showUntil) return@synchronized c
            i--
        }
        null
    }

    fun snapshot(): List<LiveCue> = synchronized(lock) { ArrayList(list) }

    fun clear() = synchronized(lock) { list.clear() }
}

// ─────────────────────────────────────────────────────────────────────────────
// تبدیل صدای پخش‌شده به PCM تک‌کاناله ۱۶ کیلوهرتزی (ورودی موتورهای تشخیص گفتار)
// ─────────────────────────────────────────────────────────────────────────────

/**
 * نمونه‌های خام پلیر (هر نرخ/کانال/عمق بیت) را به PCM ‎۱۶ بیتی، تک‌کاناله، ۱۶ کیلوهرتز تبدیل می‌کند.
 * کاهش نرخ با میانگین‌گیریِ سطحی (box filter) انجام می‌شود که از نویز ناشی از تداخل فرکانسی جلوگیری می‌کند.
 * بین تکه‌ها حالت نگه داشته می‌شود، پس می‌توان صدا را تکه‌تکه داد.
 */
class PcmResampler16k(
    private val inRate: Int,
    private val channels: Int,
    private val bytesPerSample: Int,
    private val isFloat: Boolean
) {
    companion object {
        const val OUT_RATE = 16_000
    }

    private val step = inRate.toDouble() / OUT_RATE
    private var idx = 0L
    private var binEnd = step
    private var acc = 0.0
    private var accW = 0.0
    private var out = ShortArray(4096)
    private var outN = 0

    /** آیا این قالب را می‌شود تبدیل کرد؟ */
    fun supported(): Boolean =
        inRate > 0 && channels in 1..16 &&
            ((isFloat && bytesPerSample == 4) || (!isFloat && bytesPerSample in 2..4))

    /**
     * بایت‌های (little-endian) باقی‌ماندهٔ [input] را مصرف می‌کند و نمونه‌های ۱۶ کیلوهرتزی را برمی‌گرداند.
     */
    fun convert(input: ByteBuffer): ShortArray {
        input.order(java.nio.ByteOrder.LITTLE_ENDIAN)
        outN = 0
        val frameBytes = channels * bytesPerSample
        if (frameBytes <= 0) return ShortArray(0)
        var frames = input.remaining() / frameBytes
        while (frames > 0) {
            var sum = 0.0
            for (c in 0 until channels) sum += readSample(input)
            feed(sum / channels)
            frames--
        }
        return out.copyOf(outN)
    }

    private fun readSample(b: ByteBuffer): Double = when {
        isFloat -> b.getFloat().toDouble()
        bytesPerSample == 2 -> b.getShort() / 32768.0
        bytesPerSample == 3 -> {
            val v = (b.get().toInt() and 0xFF) or ((b.get().toInt() and 0xFF) shl 8) or (b.get().toInt() shl 16)
            v / 8388608.0
        }
        else -> b.getInt() / 2147483648.0
    }

    private fun feed(s: Double) {
        var start = idx.toDouble()
        val stop = start + 1.0
        while (start < stop - 1e-9) {
            val end = if (binEnd < stop) binEnd else stop
            val w = end - start
            acc += s * w
            accW += w
            start = end
            if (end >= binEnd - 1e-9) {
                emit(acc / accW)
                acc = 0.0
                accW = 0.0
                binEnd += step
            }
        }
        idx++
    }

    private fun emit(v: Double) {
        if (outN == out.size) out = out.copyOf(out.size * 2)
        val x = (v * 32767.0).toInt().coerceIn(-32768, 32767)
        out[outN++] = x.toShort()
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// برش گفتار برای موتورهای دسته‌ای (Whisper)
// ─────────────────────────────────────────────────────────────────────────────

/**
 * صدای ورودی را جمع می‌کند و در سکوتِ پایانی یا (برای گفتار بدون وقفه) در آرام‌ترین نقطه برش می‌دهد،
 * تا Whisper هر بار یک جملهٔ کامل ببیند. تکه‌های بدون گفتار با [Chunk.hasSpeech] = false علامت می‌خورند.
 */
class EnergyChunker(
    private val rate: Int = 16_000,
    minSec: Double = 2.5,
    maxSec: Double = 9.0,
    silenceSec: Double = 0.45,
    private val floorRms: Double = 350.0
) {
    class Chunk(val startSample: Long, val pcm: ShortArray, val hasSpeech: Boolean)

    private val frame = rate / 50                       // ۲۰ میلی‌ثانیه
    private val minSamples = (minSec * rate).toInt()
    private val maxSamples = (maxSec * rate).toInt()
    private val silenceFrames = max(1, (silenceSec * 50).toInt())
    private var buf = ShortArray(maxSamples + rate * 2)
    private var n = 0
    private var offset = 0L

    val bufferedSamples: Int get() = n

    fun push(pcm: ShortArray) {
        if (pcm.isEmpty()) return
        if (n + pcm.size > buf.size) buf = buf.copyOf(max(buf.size * 2, n + pcm.size))
        System.arraycopy(pcm, 0, buf, n, pcm.size)
        n += pcm.size
    }

    private fun rms(from: Int): Double {
        var s = 0.0
        for (i in from until from + frame) {
            val v = buf[i].toDouble()
            s += v * v
        }
        return sqrt(s / frame)
    }

    /**
     * آستانهٔ گفتار: ۳ برابر کم‌صداترین قاب (کف نویز)، ولی نه بالاتر از نصف میانگین؛
     * وگرنه برای صدای پیوسته و بلند (موسیقی، گفتار بی‌وقفه) همه‌چیز «سکوت» حساب می‌شد.
     */
    private fun threshold(frames: Int): Double {
        var lo = Double.MAX_VALUE
        var sum = 0.0
        for (f in 0 until frames) {
            val r = rms(f * frame)
            lo = min(lo, r)
            sum += r
        }
        val mean = if (frames > 0) sum / frames else 0.0
        return max(floorRms, min(lo * 3.0, mean * 0.5))
    }

    /** یک تکهٔ آمادهٔ پردازش، یا null اگر هنوز زود است. */
    fun poll(): Chunk? {
        if (n < minSamples) return null
        val frames = n / frame
        val thr = threshold(frames)
        var tail = 0
        var f = frames - 1
        while (f >= 0 && rms(f * frame) < thr) {
            tail++
            f--
        }
        val cut = when {
            tail >= silenceFrames -> n
            n >= maxSamples -> quietestCut(frames)
            else -> return null
        }
        return take(cut, thr)
    }

    /** باقی‌ماندهٔ صدا (مثلاً هنگام پرش یا پایان)؛ اگر کمتر از نیم ثانیه بود null. */
    fun drain(): Chunk? {
        if (n < rate / 2) {
            reset()
            return null
        }
        val frames = max(1, n / frame)
        val thr = if (n >= frame) threshold(frames) else floorRms
        return take(n, thr)
    }

    fun reset() {
        offset += n
        n = 0
    }

    /** ساعت محلی (شمارندهٔ نمونه‌ها) را صفر می‌کند؛ بعد از [reset] برای شروع دورهٔ تازه. */
    fun resetClock() {
        offset = 0L
    }

    private fun quietestCut(frames: Int): Int {
        val first = max(minSamples / frame, frames - 100)
        var best = frames - 1
        var bestRms = Double.MAX_VALUE
        for (f in first until frames) {
            val r = rms(f * frame)
            if (r < bestRms) {
                bestRms = r
                best = f
            }
        }
        return min(n, best * frame + frame / 2)
    }

    private fun take(cut: Int, thr: Double): Chunk {
        val c = cut.coerceIn(1, n)
        val pcm = buf.copyOfRange(0, c)
        val frames = c / frame
        var speech = 0
        for (f in 0 until frames) if (rms(f * frame) >= thr) speech++
        val chunk = Chunk(offset, pcm, speech >= 4)
        System.arraycopy(buf, c, buf, 0, n - c)
        n -= c
        offset += c
        return chunk
    }
}
