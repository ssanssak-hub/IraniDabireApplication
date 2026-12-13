package com.example.persianfontkeyboard.translate

import com.example.persianfontkeyboard.AppLang
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** جنسیت گوینده. */
object CastGender {
    const val UNKNOWN = 0
    const val MALE = 1
    const val FEMALE = 2

    fun label(g: Int): String = when (g) {
        MALE -> AppLang.t("مرد", "Male")
        FEMALE -> AppLang.t("زن", "Female")
        else -> AppLang.t("نامشخص", "Unknown")
    }

    fun icon(g: Int): String = when (g) { MALE -> "👨"; FEMALE -> "👩"; else -> "❔" }
}

/** نمایهٔ صوتی یک گفتار: گام (F0)، مرکز طیف، شیب طیف. */
class VoiceProfile(val f0: Float, val centroid: Float, val tilt: Float, val voicedFrames: Int, val seconds: Float) {
    val usable: Boolean get() = f0 in 60f..420f && voicedFrames >= 3
}

class GenderGuess(val gender: Int, val confidence: Float)

class Span(val start: Float, val end: Float)

/**
 * پردازش سیگنال خالص (بدون اندروید) برای تشخیص جنسیت و گوینده. همهٔ ورودی‌ها PCM تک‌کاناله ۱۶بیتی با نرخ ۸ کیلوهرتز.
 * گام با همبستگی نرمال‌شده، مرکز طیف با FFT، و بخش‌بندی گفتار با انرژی.
 */
object CastDsp {
    const val RATE = 8000
    const val VAD_HOP = 160
    private const val PITCH_FRAME = 400
    private const val HOP_P = 200
    private const val MIN_LAG = 20
    private const val MAX_LAG = 133
    private const val FFT_N = 256
    private const val MIN_RMS = 150f

    private val hann = FloatArray(FFT_N) { (0.5 - 0.5 * cos(2.0 * PI * it / (FFT_N - 1))).toFloat() }

    fun downsample2(pcm16k: ShortArray): ShortArray {
        val n = pcm16k.size / 2
        return ShortArray(n) { ((pcm16k[2 * it] + pcm16k[2 * it + 1]) shr 1).toShort() }
    }

    /** تبدیل نرخ دلخواه به ۸ کیلوهرتز (میانگین جعبه‌ای هنگام کاهش). */
    fun resampleTo8k(pcm: ShortArray, rate: Int): ShortArray {
        if (rate == RATE || rate <= 0) return pcm
        val f = rate.toDouble() / RATE
        val n = (pcm.size / f).toInt()
        val out = ShortArray(n)
        for (i in 0 until n) {
            val a = (i * f).toInt()
            val b = min(pcm.size, max(a + 1, ((i + 1) * f).toInt()))
            var s = 0L
            for (k in a until b) s += pcm[k]
            out[i] = (s / (b - a)).toInt().toShort()
        }
        return out
    }

    fun classify(f0: Float, centroid: Float): GenderGuess {
        if (f0 <= 0f) return GenderGuess(CastGender.UNKNOWN, 0f)
        val c = if (centroid > 0f) (centroid - 1700f) / 500f else 0f
        val score = (f0 - 165f) / 22f + 0.4f * c
        return GenderGuess(if (score >= 0f) CastGender.FEMALE else CastGender.MALE, min(1f, abs(score) / 2f))
    }

    private fun rmsOf(p: ShortArray, s: Int, n: Int): Float {
        var e = 0.0
        for (i in s until s + n) { val v = p[i].toDouble(); e += v * v }
        return sqrt(e / n).toFloat()
    }

    fun analyze(pcm: ShortArray, from: Int = 0, to: Int = pcm.size, maxFrames: Int = 20): VoiceProfile {
        val a = max(0, from)
        val b = min(pcm.size, to)
        val seconds = max(0, b - a) / RATE.toFloat()
        val empty = VoiceProfile(0f, 0f, 0f, 0, seconds)
        if (b - a < PITCH_FRAME + HOP_P) return empty
        val starts = ArrayList<Int>()
        val rms = ArrayList<Float>()
        var s = a
        while (s + PITCH_FRAME <= b) { starts.add(s); rms.add(rmsOf(pcm, s, PITCH_FRAME)); s += HOP_P }
        var peak = 0f
        for (r in rms) if (r > peak) peak = r
        if (peak < MIN_RMS) return empty
        val loud = ArrayList<Int>()
        for (i in starts.indices) if (rms[i] >= peak * 0.3f) loud.add(starts[i])
        if (loud.size < 3) return empty
        val chosen: List<Int> =
            if (loud.size <= maxFrames) loud else List(maxFrames) { loud[it * (loud.size - 1) / (maxFrames - 1)] }
        val f0s = ArrayList<Float>()
        val spec = FloatArray(FFT_N / 2)
        var specN = 0
        for (st in chosen) {
            val f = pitchOf(pcm, st)
            if (f <= 0f) continue
            f0s.add(f)
            if (specN < 10) { addSpectrum(pcm, st, spec); specN++ }
        }
        if (f0s.size < 3) return VoiceProfile(0f, 0f, 0f, f0s.size, seconds)
        f0s.sort()
        val med = f0s[f0s.size / 2]
        var num = 0.0
        var den = 0.0
        var hi = 0.0
        val binHz = RATE.toFloat() / FFT_N
        for (k in 3 until FFT_N / 2) {
            val f = k * binHz
            if (f < 100f || f > 3800f) continue
            val p = spec[k].toDouble()
            num += f * p; den += p
            if (f > 1500f) hi += p
        }
        val centroid = if (den > 0) (num / den).toFloat() else 0f
        val tilt = if (den > 0) (hi / den).toFloat() else 0f
        return VoiceProfile(med, centroid, tilt, f0s.size, seconds)
    }

    private fun pitchOf(p: ShortArray, st: Int): Float {
        val n = PITCH_FRAME
        var mean = 0.0
        for (i in 0 until n) mean += p[st + i]
        mean /= n
        val x = FloatArray(n) { (p[st + it] - mean).toFloat() }
        val sq = DoubleArray(n + 1)
        for (i in 0 until n) sq[i + 1] = sq[i] + x[i].toDouble() * x[i]
        val ncc = FloatArray(MAX_LAG + 2)
        var best = 0f
        for (lag in MIN_LAG..MAX_LAG) {
            var c = 0.0
            for (i in 0 until n - lag) c += x[i].toDouble() * x[i + lag]
            val e1 = sq[n - lag]
            val e2 = sq[n] - sq[lag]
            val d = sqrt(e1 * e2)
            val v = if (d > 1e-6) (c / d).toFloat() else 0f
            ncc[lag] = v
            if (v > best) best = v
        }
        if (best < 0.5f) return 0f
        for (lag in MIN_LAG + 1 until MAX_LAG) {
            if (ncc[lag] >= 0.9f * best && ncc[lag] >= ncc[lag - 1] && ncc[lag] >= ncc[lag + 1]) {
                val y0 = ncc[lag - 1]
                val y1 = ncc[lag]
                val y2 = ncc[lag + 1]
                val den = y0 - 2 * y1 + y2
                val shift = if (abs(den) > 1e-6f) 0.5f * (y0 - y2) / den else 0f
                return RATE / (lag + shift.coerceIn(-0.5f, 0.5f))
            }
        }
        return 0f
    }

    private fun addSpectrum(p: ShortArray, st: Int, acc: FloatArray) {
        val re = FloatArray(FFT_N) { p[st + it] * hann[it] }
        val im = FloatArray(FFT_N)
        fft(re, im)
        for (k in 0 until FFT_N / 2) acc[k] += re[k] * re[k] + im[k] * im[k]
    }

    private fun fft(re: FloatArray, im: FloatArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while ((j and bit) != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val ang = -2.0 * PI / len
            val wr = cos(ang).toFloat()
            val wi = sin(ang).toFloat()
            val half = len / 2
            var i = 0
            while (i < n) {
                var cr = 1f
                var ci = 0f
                for (k in 0 until half) {
                    val ur = re[i + k]; val ui = im[i + k]
                    val vr = re[i + k + half] * cr - im[i + k + half] * ci
                    val vi = re[i + k + half] * ci + im[i + k + half] * cr
                    re[i + k] = ur + vr; im[i + k] = ui + vi
                    re[i + k + half] = ur - vr; im[i + k + half] = ui - vi
                    val ncr = cr * wr - ci * wi
                    ci = cr * wi + ci * wr
                    cr = ncr
                }
                i += len
            }
            len = len shl 1
        }
    }

    /** بلندی (dB) هر ۲۰ میلی‌ثانیه. */
    fun frameDb(pcm: ShortArray, len: Int = pcm.size): FloatArray {
        val n = len / VAD_HOP
        val out = FloatArray(n)
        for (f in 0 until n) {
            var e = 0.0
            val o = f * VAD_HOP
            for (i in 0 until VAD_HOP) { val v = pcm[o + i].toDouble(); e += v * v }
            out[f] = (20.0 * log10(max(sqrt(e / VAD_HOP), 1.0))).toFloat()
        }
        return out
    }

    /** بازه‌های گفتار از روی بلندی؛ شکاف‌های کوتاه پل می‌شوند و بازهٔ بلند تکه می‌شود. */
    fun speechSegments(db: FloatArray, minSec: Float = 0.6f, bridgeSec: Float = 0.35f, maxSec: Float = 12f): List<Span> {
        if (db.size < 10) return emptyList()
        val sorted = db.copyOf()
        sorted.sort()
        val floor = sorted[(sorted.size * 0.10).toInt()]
        val peak = sorted[min(sorted.size - 1, (sorted.size * 0.98).toInt())]
        val thr = max(floor + 10f, peak - 38f)
        val hop = VAD_HOP / RATE.toFloat()
        val bridge = (bridgeSec / hop).toInt()
        val out = ArrayList<Span>()
        fun emit(a: Int, b: Int) {
            val s = a * hop
            val e = (b + 1) * hop
            if (e - s < minSec) return
            val parts = max(1, ceil((e - s) / maxSec).toInt())
            val step = (e - s) / parts
            for (k in 0 until parts) out.add(Span(s + k * step, s + (k + 1) * step))
        }
        var start = -1
        var lastLoud = -1
        for (i in db.indices) {
            if (db[i] >= thr) {
                if (start < 0) start = i
                lastLoud = i
            } else if (start >= 0 && i - lastLoud > bridge) {
                emit(start, lastLoud); start = -1
            }
        }
        if (start >= 0) emit(start, lastLoud)
        return out
    }
}
