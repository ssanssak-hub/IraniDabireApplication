package com.example.persianfontkeyboard.translate

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * هستهٔ ریاضیِ «دوبلهٔ پیشرفته»: جداکردن صدای گفتار از صدای محیط (موسیقی، افکت، ماشین، پرنده).
 * این فایل عمداً هیچ وابستگی‌ای به اندروید ندارد تا با تست‌های JUnit معمولی آزمایش شود.
 *
 * روش کار (دو مرحله):
 *  ۱) پس‌زمینه (روی صدای ۱۶ کیلوهرتز تک‌کانالهٔ فیلم): مدل «حذف نویز گفتار» (GTCRN / DPDFNet) فقط گفتار را برمی‌گرداند.
 *     نسبت انرژی گفتار به کل صدا در هر باند فرکانسی و هر ~۱۶ میلی‌ثانیه همان «ماسک» است؛
 *     ماسک فقط ۴۱ بایت برای هر قاب است (حدود ۱ مگابایت در دقیقه)، پس برای فیلم دو ساعته هم کوچک می‌ماند.
 *  ۲) هنگام پخش: همان ماسک روی صدای اصلیِ پلیر (با کیفیت و نرخ نمونهٔ خودش، هر تعداد کانال) اعمال می‌شود
 *     و فقط بخش «گفتار» هر باند کم می‌شود؛ بقیه (محیط) دست‌نخورده می‌ماند. چون فقط اندازه (نه فاز) استفاده می‌شود،
 *     هم‌ترازی چند میلی‌ثانیه‌ای هیچ مشکلی نمی‌سازد.
 */

/** FFT مختلط درجا (بر پایهٔ ۲)؛ [inverse] با تقسیم بر n. */
class Fft(val n: Int) {
    private val cosT = FloatArray(n / 2)
    private val sinT = FloatArray(n / 2)
    private val rev = IntArray(n)

    init {
        require(n >= 4 && (n and (n - 1)) == 0) { "size must be a power of two" }
        for (k in 0 until n / 2) {
            val a = 2.0 * PI * k / n
            cosT[k] = cos(a).toFloat()
            sinT[k] = sin(a).toFloat()
        }
        val bits = Integer.numberOfTrailingZeros(n)
        for (i in 0 until n) rev[i] = Integer.reverse(i) ushr (32 - bits)
    }

    fun transform(re: FloatArray, im: FloatArray, inverse: Boolean) {
        for (i in 0 until n) {
            val j = rev[i]
            if (j > i) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var size = 2
        while (size <= n) {
            val half = size shr 1
            val step = n / size
            var i = 0
            while (i < n) {
                var k = 0
                for (j in i until i + half) {
                    val wr = cosT[k]
                    val wi = if (inverse) sinT[k] else -sinT[k]
                    val xr = re[j + half]
                    val xi = im[j + half]
                    val tr = xr * wr - xi * wi
                    val ti = xr * wi + xi * wr
                    re[j + half] = re[j] - tr
                    im[j + half] = im[j] - ti
                    re[j] += tr
                    im[j] += ti
                    k += step
                }
                i += size
            }
            size = size shl 1
        }
        if (inverse) {
            val s = 1f / n
            for (i in 0 until n) {
                re[i] *= s
                im[i] *= s
            }
        }
    }
}

/** چیدمان ماسک: نرخ، اندازهٔ قاب، گام، و باندهای فرکانسی (مقیاس شبه‌مل تا ۸ کیلوهرتز). */
object AmbienceBands {
    const val RATE = 16_000
    const val FFT = 512
    const val HOP = 256
    const val BANDS = 40

    /** هر قاب: یک بایت «معتبر» + یک بایت برای هر باند (۲۵۵ = محیط کامل می‌ماند، ۰ = همه حذف). */
    const val REC = BANDS + 1

    /** مرز باندها به‌صورت شمارهٔ bin (۰ تا ۲۵۶)؛ اندازه BANDS+1، هر باند دست‌کم ۲ bin. */
    val edgeBins: IntArray = run {
        val e = IntArray(BANDS + 1)
        val melMax = 2595.0 * ln(1.0 + 8000.0 / 700.0) / ln(10.0)
        for (b in 0..BANDS) {
            val mel = melMax * b / BANDS
            val hz = 700.0 * (10.0.pow(mel / 2595.0) - 1.0)
            e[b] = (hz / (RATE.toDouble() / FFT)).roundToInt()
        }
        e[0] = 0
        e[BANDS] = FFT / 2
        for (b in 1..BANDS) if (e[b] < e[b - 1] + 2) e[b] = e[b - 1] + 2
        // اگر انباشتهٔ حداقل پهنا از ۲۵۶ گذشت، از آخر دوباره فشرده می‌کنیم
        e[BANDS] = FFT / 2
        for (b in BANDS - 1 downTo 0) if (e[b] > e[b + 1] - 2) e[b] = e[b + 1] - 2
        e
    }

    /** مرز باندها به هرتز (برای ساخت جدول bin→باند در هر نرخ نمونه). */
    val edgesHz: FloatArray = FloatArray(BANDS + 1) { edgeBins[it] * RATE.toFloat() / FFT }
    val centersHz: FloatArray = FloatArray(BANDS) { 0.5f * (edgesHz[it] + edgesHz[it + 1]) }
    const val TOP_HZ = 8000f
}

/** نتیجهٔ یک دسته ماسک: [frames] قاب پشت‌سرهم از قاب [firstFrame] (هر قاب [AmbienceBands.REC] بایت). */
class MaskFrames(val firstFrame: Int, val frames: Int, val data: ByteArray)

/**
 * ساخت ماسک از صدای اصلی [x] و برآورد «فقط گفتار» [s] (هر دو ۱۶ کیلوهرتز و هم‌طول).
 * شمارهٔ قاب k روی شبکهٔ مطلق نمونه‌هاست: قاب k از نمونهٔ k×HOP شروع می‌شود (نسبت به آغاز فیلم).
 * فقط روی یک نخ استفاده شود.
 */
class AmbienceMaskBuilder(private val floorGain: Float = 0.04f) {
    private val fft = Fft(AmbienceBands.FFT)
    private val win = FloatArray(AmbienceBands.FFT) { (0.5 - 0.5 * cos(2.0 * PI * it / AmbienceBands.FFT)).toFloat() }
    private val xr = FloatArray(AmbienceBands.FFT)
    private val xi = FloatArray(AmbienceBands.FFT)
    private val sr = FloatArray(AmbienceBands.FFT)
    private val si = FloatArray(AmbienceBands.FFT)

    /**
     * @param absStart شمارهٔ مطلق نمونهٔ اول [x]
     * @param minFrame کوچک‌ترین قابی که باید ساخته شود (قاب‌های پیشین پیش‌تر ساخته شده‌اند)
     * @return null اگر هیچ قاب کاملی ساخته نشد
     */
    fun compute(x: FloatArray, s: FloatArray, n: Int, absStart: Long, minFrame: Int): MaskFrames? {
        val len = min(n, min(x.size, s.size))
        if (len < AmbienceBands.FFT) return null
        val hop = AmbienceBands.HOP
        val first = max(minFrame.toLong(), Math.floorDiv(absStart + hop - 1, hop.toLong())).toInt()
        val last = Math.floorDiv(absStart + len - AmbienceBands.FFT, hop.toLong()).toInt()
        if (last < first) return null
        val count = last - first + 1
        val out = ByteArray(count * AmbienceBands.REC)
        val edges = AmbienceBands.edgeBins
        for (f in 0 until count) {
            val k = first + f
            val off = (k.toLong() * hop - absStart).toInt()
            for (i in 0 until AmbienceBands.FFT) {
                val w = win[i]
                xr[i] = x[off + i] * w
                xi[i] = 0f
                sr[i] = s[off + i] * w
                si[i] = 0f
            }
            fft.transform(xr, xi, false)
            fft.transform(sr, si, false)
            val base = f * AmbienceBands.REC
            out[base] = 1
            for (b in 0 until AmbienceBands.BANDS) {
                val lo = edges[b]
                val hi = if (b == AmbienceBands.BANDS - 1) edges[b + 1] + 1 else edges[b + 1]
                var ex = 0.0
                var es = 0.0
                for (bin in lo until hi) {
                    ex += (xr[bin] * xr[bin] + xi[bin] * xi[bin]).toDouble()
                    es += (sr[bin] * sr[bin] + si[bin] * si[bin]).toDouble()
                }
                val g: Float = if (ex < SILENCE_ENERGY_PER_BIN * (hi - lo)) {
                    1f
                } else {
                    val m = sqrt(es / ex).toFloat().coerceIn(0f, 1f)
                    (1f - m).coerceIn(floorGain, 1f)
                }
                out[base + 1 + b] = (g * 255f).roundToInt().coerceIn(0, 255).toByte()
            }
        }
        return MaskFrames(first, count, out)
    }

    private companion object {
        const val SILENCE_ENERGY_PER_BIN = 1e-6
    }
}

/** منبع بهرهٔ باندها برای زمان [timeSec]؛ اگر دادهٔ آن لحظه آماده نیست false می‌دهد. */
interface AmbienceGainSource {
    /** [out] به اندازهٔ [AmbienceBands.BANDS]؛ مقدارها ۰ تا ۱. */
    fun bandGains(timeSec: Double, out: FloatArray): Boolean
}

/**
 * پردازندهٔ STFT جریانی: صدای چندکاناله (interleaved، float) را می‌گیرد، در هر گام بهرهٔ باندها را روی همهٔ کانال‌ها اعمال
 * و صدای هم‌اندازه برمی‌گرداند. تأخیر حدود ۳/۴ اندازهٔ پنجره (۱۶ میلی‌ثانیه در ۴۸ کیلوهرتز) است.
 * اگر بهرهٔ آن لحظه در دسترس نباشد، بهرهٔ ۱ (بدون تغییر) به کار می‌رود.
 */
class AmbienceStft(val sampleRate: Int, val channels: Int) {
    val n: Int = when {
        sampleRate < 12_000 -> 256
        sampleRate <= 26_000 -> 512
        sampleRate <= 64_000 -> 1024
        else -> 2048
    }
    val hop: Int = n / 4
    private val half = n / 2

    private val fft = Fft(n)
    private val win = FloatArray(n) { sqrt(0.5 - 0.5 * cos(2.0 * PI * it / n)).toFloat() }
    private val inRing = Array(channels) { FloatArray(n) }
    private val olaRing = Array(channels) { FloatArray(n) }
    private val re = FloatArray(n)
    private val im = FloatArray(n)

    private var wpos = 0
    private var rpos = 0
    private var sinceHop = 0
    private var totalIn = 0L
    private var baseSec = 0.0
    private var baseSample = 0L
    private var synced = false

    // جدول bin → (باند پایین، وزن)؛ lo = -1 یعنی بالاتر از ۸ کیلوهرتز (بهرهٔ ۱)
    private val binLo = IntArray(half + 1)
    private val binW = FloatArray(half + 1)
    private val bandGain = FloatArray(AmbienceBands.BANDS)
    private val targetGain = FloatArray(half + 1) { 1f }
    private val smoothGain = FloatArray(half + 1) { 1f }

    init {
        val centers = AmbienceBands.centersHz
        val last = AmbienceBands.BANDS - 1
        for (k in 0..half) {
            val f = k * sampleRate.toFloat() / n
            if (f >= AmbienceBands.TOP_HZ) {
                binLo[k] = -1
                continue
            }
            when {
                f <= centers[0] -> { binLo[k] = 0; binW[k] = 0f }
                f >= centers[last] -> { binLo[k] = last; binW[k] = 0f }
                else -> {
                    var b = 0
                    while (b < last - 1 && f >= centers[b + 1]) b++
                    binLo[k] = b
                    binW[k] = ((f - centers[b]) / (centers[b + 1] - centers[b])).coerceIn(0f, 1f)
                }
            }
        }
    }

    /** بازنشانی کامل (پرش یا تغییر قالب). */
    fun reset() {
        for (c in 0 until channels) {
            inRing[c].fill(0f)
            olaRing[c].fill(0f)
        }
        wpos = 0
        rpos = 0
        sinceHop = 0
        totalIn = 0L
        synced = false
        smoothGain.fill(1f)
    }

    private fun timeOf(sampleIdx: Long): Double = baseSec + (sampleIdx - baseSample).toDouble() / sampleRate

    /**
     * @param input نمونه‌های interleaved به تعداد frames×channels
     * @param startSec زمان فیلم برای نخستین نمونه
     * @param output دست‌کم (frames + hop)×channels جا داشته باشد
     * @return تعداد قاب‌های نوشته‌شده در [output]
     */
    fun process(input: FloatArray, frames: Int, startSec: Double, src: AmbienceGainSource?, output: FloatArray): Int {
        if (!synced || abs(startSec - timeOf(totalIn)) > 0.03) {
            baseSec = startSec
            baseSample = totalIn
            synced = true
        }
        var outFrames = 0
        var idx = 0
        for (f in 0 until frames) {
            for (c in 0 until channels) inRing[c][wpos] = input[idx++]
            wpos++
            if (wpos == n) wpos = 0
            totalIn++
            sinceHop++
            if (sinceHop == hop) {
                sinceHop = 0
                processHop(src)
                // یک گام خروجی آماده شد
                for (i in 0 until hop) {
                    val p = (rpos + i) % n
                    for (c in 0 until channels) {
                        output[(outFrames + i) * channels + c] = olaRing[c][p]
                        olaRing[c][p] = 0f
                    }
                }
                rpos = (rpos + hop) % n
                outFrames += hop
            }
        }
        return outFrames
    }

    private fun processHop(src: AmbienceGainSource?) {
        val centerTime = timeOf(totalIn - half)
        val ok = src != null && src.bandGains(centerTime, bandGain)
        for (k in 0..half) {
            val t: Float = if (!ok || binLo[k] < 0) {
                1f
            } else {
                val lo = binLo[k]
                val w = binW[k]
                if (w <= 0f) bandGain[lo] else bandGain[lo] * (1f - w) + bandGain[lo + 1] * w
            }
            targetGain[k] = t
            smoothGain[k] += (t - smoothGain[k]) * SMOOTH
        }
        for (c in 0 until channels) {
            val ring = inRing[c]
            for (i in 0 until n) {
                re[i] = ring[(wpos + i) % n] * win[i]
                im[i] = 0f
            }
            fft.transform(re, im, false)
            for (k in 0..half) {
                val g = smoothGain[k]
                re[k] *= g
                im[k] *= g
                if (k in 1 until half) {
                    re[n - k] *= g
                    im[n - k] *= g
                }
            }
            fft.transform(re, im, true)
            val ola = olaRing[c]
            for (i in 0 until n) {
                val p = (rpos + i) % n
                ola[p] += re[i] * win[i] * OLA_SCALE
            }
        }
    }

    private companion object {
        /** مجموع پنجرهٔ هان با هم‌پوشانی ۷۵٪ برابر ۲ است. */
        const val OLA_SCALE = 0.5f
        const val SMOOTH = 0.6f
    }
}
