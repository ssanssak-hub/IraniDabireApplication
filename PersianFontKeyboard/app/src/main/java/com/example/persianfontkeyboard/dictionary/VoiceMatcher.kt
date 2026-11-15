package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.SystemClock
import com.example.persianfontkeyboard.AudioExtractor
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * هستهٔ «تطبیق صدا» در موتور تبدیل صدا به متن.
 *
 * هر گفته به ماتریس ویژگی (MFCC نرمال‌شده + دلتا) تبدیل می‌شود و با صدای مرجع هر واژه (ضبط کاربر، صدای دیکشنری
 * دانلودشده، یا صدای ساخته‌شده با موتور گفتار) با الگوریتم DTW مقایسه می‌شود. این روش به مدل و اینترنت نیاز ندارد
 * و برای زبان‌های باستانی که هیچ مدل تشخیص گفتاری ندارند هم کار می‌کند.
 */
class VoiceFeatures(val frames: Int, val dims: Int, val data: FloatArray)

/** رمزگشایی فایل صوتی (m4a / mp3 / ogg / wav …) به PCM تک‌کاناله، ۱۶ کیلوهرتز، ۱۶ بیتی. */
object PcmDecoder {
    const val RATE = 16000

    /** در خطا null برمی‌گرداند. maxSeconds: سقف طول صدا (واژه‌ها کوتاه‌اند). */
    fun decode(c: Context, f: File, maxSeconds: Int = 12): ShortArray? {
        if (!f.isFile || f.length() <= 0L) return null
        val wav = try { readWav(f, maxSeconds) } catch (_: Throwable) { null }
        if (wav != null) return wav
        val codec = try { viaCodec(f, maxSeconds) } catch (_: Throwable) { null }
        if (codec != null && codec.isNotEmpty()) return codec
        return viaFfmpeg(c, f, maxSeconds)
    }

    private fun readWav(f: File, maxSeconds: Int): ShortArray? {
        RandomAccessFile(f, "r").use { raf ->
            val len = raf.length()
            if (len < 44) return null
            val head = ByteArray(12)
            raf.readFully(head)
            if (String(head, 0, 4, Charsets.ISO_8859_1) != "RIFF" || String(head, 8, 4, Charsets.ISO_8859_1) != "WAVE") return null
            var rate = 0
            var ch = 0
            var bits = 0
            var tag = 0
            var pos = 12L
            while (pos + 8 <= len) {
                raf.seek(pos)
                val h = ByteArray(8)
                raf.readFully(h)
                val id = String(h, 0, 4, Charsets.ISO_8859_1)
                var size = ByteBuffer.wrap(h, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
                if (id == "fmt ") {
                    val b = ByteArray(16)
                    raf.readFully(b)
                    val bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
                    tag = bb.short.toInt() and 0xFFFF
                    ch = bb.short.toInt()
                    rate = bb.int
                    bb.int
                    bb.short
                    bits = bb.short.toInt()
                } else if (id == "data") {
                    if ((tag != 1 && tag != 0xFFFE) || bits != 16 || ch < 1 || rate <= 0) return null
                    val start = pos + 8
                    val avail = len - start
                    if (size <= 0L || size > avail) size = avail
                    val maxBytes = maxSeconds.toLong() * rate * ch * 2
                    var n = min(size, maxBytes).toInt()
                    n -= n % (2 * ch)
                    if (n <= 0) return null
                    val bytes = ByteArray(n)
                    raf.seek(start)
                    raf.readFully(bytes)
                    val inter = ShortArray(n / 2)
                    ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(inter)
                    return toMono16k(inter, ch, rate)
                }
                pos += 8 + size + (size and 1L)
            }
        }
        return null
    }

    private fun viaCodec(f: File, maxSeconds: Int): ShortArray? {
        val ex = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            ex.setDataSource(f.absolutePath)
            var track = -1
            var fmt: MediaFormat? = null
            for (i in 0 until ex.trackCount) {
                val tf = ex.getTrackFormat(i)
                val mime = tf.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    track = i
                    fmt = tf
                    break
                }
            }
            if (track < 0 || fmt == null) return null
            ex.selectTrack(track)
            val mime = fmt.getString(MediaFormat.KEY_MIME) ?: return null
            var rate = if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44100
            var ch = if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 1
            var enc = AudioFormat.ENCODING_PCM_16BIT
            val c = MediaCodec.createDecoderByType(mime)
            codec = c
            c.configure(fmt, null, null, 0)
            c.start()
            val info = MediaCodec.BufferInfo()
            val bos = ByteArrayOutputStream()
            var inputDone = false
            var outputDone = false
            val deadline = SystemClock.elapsedRealtime() + 15_000
            while (!outputDone && SystemClock.elapsedRealtime() < deadline) {
                if (!inputDone) {
                    val ib = c.dequeueInputBuffer(10_000)
                    if (ib >= 0) {
                        val buf = c.getInputBuffer(ib)
                        val n = if (buf == null) -1 else ex.readSampleData(buf, 0)
                        if (n < 0) {
                            c.queueInputBuffer(ib, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            c.queueInputBuffer(ib, 0, n, ex.sampleTime, 0)
                            ex.advance()
                        }
                    }
                }
                val ob = c.dequeueOutputBuffer(info, 10_000)
                if (ob >= 0) {
                    val buf = c.getOutputBuffer(ob)
                    if (buf != null && info.size > 0) {
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        val chunk = ByteArray(info.size)
                        buf.get(chunk)
                        bos.write(chunk)
                    }
                    c.releaseOutputBuffer(ob, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
                    if (bos.size() > maxSeconds.toLong() * rate * ch * 2) outputDone = true
                } else if (ob == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val nf = c.outputFormat
                    if (nf.containsKey(MediaFormat.KEY_SAMPLE_RATE)) rate = nf.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    if (nf.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) ch = nf.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    if (nf.containsKey(MediaFormat.KEY_PCM_ENCODING)) enc = nf.getInteger(MediaFormat.KEY_PCM_ENCODING)
                }
            }
            val bytes = bos.toByteArray()
            if (bytes.isEmpty() || ch < 1 || rate <= 0) return null
            val inter: ShortArray
            if (enc == AudioFormat.ENCODING_PCM_FLOAT) {
                val fb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
                inter = ShortArray(fb.remaining())
                for (i in inter.indices) inter[i] = (fb.get().coerceIn(-1f, 1f) * 32767f).toInt().toShort()
            } else {
                inter = ShortArray(bytes.size / 2)
                ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(inter)
            }
            return toMono16k(inter, ch, rate)
        } finally {
            try { codec?.stop() } catch (_: Throwable) { }
            try { codec?.release() } catch (_: Throwable) { }
            try { ex.release() } catch (_: Throwable) { }
        }
    }

    /** راه آخر برای قالب‌هایی که کدک خود اندروید نمی‌خواند (کندتر است). */
    private fun viaFfmpeg(c: Context, f: File, maxSeconds: Int): ShortArray? {
        val tmp = File(c.cacheDir, "stt_dec_${System.nanoTime()}.pcm")
        return try {
            AudioExtractor.extract(f.absolutePath, tmp, false)
            val total = min(tmp.length(), maxSeconds.toLong() * RATE * 2).toInt()
            val bytes = ByteArray(total - total % 2)
            RandomAccessFile(tmp, "r").use { it.readFully(bytes) }
            val out = ShortArray(bytes.size / 2)
            ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(out)
            if (out.isEmpty()) null else out
        } catch (_: Throwable) {
            null
        } finally {
            tmp.delete()
        }
    }

    private fun toMono16k(inter: ShortArray, ch: Int, rate: Int): ShortArray {
        val frames = inter.size / ch
        if (frames <= 0) return ShortArray(0)
        val mono = ShortArray(frames)
        if (ch == 1) {
            System.arraycopy(inter, 0, mono, 0, frames)
        } else {
            for (i in 0 until frames) {
                var s = 0
                for (k in 0 until ch) s += inter[i * ch + k]
                mono[i] = (s / ch).toShort()
            }
        }
        if (rate == RATE) return mono
        val ratio = rate.toDouble() / RATE
        val outLen = (frames / ratio).toInt()
        val out = ShortArray(outLen)
        for (i in 0 until outLen) {
            if (ratio > 1.0) {
                // کاهش نرخ: میانگین‌گیری روی پنجره (فیلتر پایین‌گذر ساده)
                val a = (i * ratio).toInt()
                val b = min(frames, max(a + 1, ((i + 1) * ratio).toInt()))
                var s = 0L
                for (k in a until b) s += mono[k]
                out[i] = (s / (b - a)).toInt().toShort()
            } else {
                val p = i * ratio
                val a = p.toInt()
                val fr = p - a
                val x0 = mono[a].toDouble()
                val x1 = mono[min(frames - 1, a + 1)].toDouble()
                out[i] = (x0 + (x1 - x0) * fr).toInt().toShort()
            }
        }
        return out
    }
}

object VoiceMatcher {
    private const val SR = PcmDecoder.RATE
    private const val FRAME = 480      // ۳۰ میلی‌ثانیه
    private const val HOP = 320        // ۲۰ میلی‌ثانیه
    private const val NFFT = 512
    private const val NMEL = 26
    private const val NC = 12
    private const val MAX_FRAMES = 220
    const val DIMS = NC * 2

    private val window = DoubleArray(FRAME) { 0.54 - 0.46 * cos(2.0 * PI * it / (FRAME - 1)) }
    private val cosT = DoubleArray(NFFT / 2) { cos(2.0 * PI * it / NFFT) }
    private val sinT = DoubleArray(NFFT / 2) { -sin(2.0 * PI * it / NFFT) }

    private fun hz2mel(f: Double) = 2595.0 * log10(1.0 + f / 700.0)
    private fun mel2hz(m: Double) = 700.0 * (10.0.pow(m / 2595.0) - 1.0)

    /** فیلترهای مثلثی مل (۱۰۰ تا ۷۶۰۰ هرتز). */
    private val melFilters: Array<DoubleArray> = run {
        val lo = hz2mel(100.0)
        val hi = hz2mel(7600.0)
        val bins = IntArray(NMEL + 2) { i ->
            val hz = mel2hz(lo + (hi - lo) * i / (NMEL + 1))
            floor((NFFT + 1) * hz / SR).toInt()
        }
        Array(NMEL) { m ->
            val fb = DoubleArray(NFFT / 2 + 1)
            val l = bins[m]
            val c = bins[m + 1]
            val r = bins[m + 2]
            for (k in l until c) if (c > l) fb[k] = (k - l).toDouble() / (c - l)
            for (k in c until r) if (r > c) fb[k] = (r - k).toDouble() / (r - c)
            fb
        }
    }

    private val dct: Array<DoubleArray> = Array(NC) { i ->
        DoubleArray(NMEL) { m -> cos(PI * (i + 1) * (m + 0.5) / NMEL) }
    }

    private fun fft(re: DoubleArray, im: DoubleArray) {
        val n = NFFT
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while ((j and bit) != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val half = len / 2
            val step = n / len
            var i = 0
            while (i < n) {
                for (k in 0 until half) {
                    val wr = cosT[k * step]
                    val wi = sinT[k * step]
                    val a = i + k
                    val b = a + half
                    val xr = re[b] * wr - im[b] * wi
                    val xi = re[b] * wi + im[b] * wr
                    re[b] = re[a] - xr
                    im[b] = im[a] - xi
                    re[a] += xr
                    im[a] += xi
                }
                i += len
            }
            len = len shl 1
        }
    }

    /**
     * ویژگی‌های یک گفته. سکوت دو سر بریده می‌شود. اگر صدا خیلی کوتاه بود یا گفتار روشنی در آن نبود، null.
     */
    fun features(pcm: ShortArray): VoiceFeatures? {
        val n = pcm.size
        if (n < FRAME * 3) return null
        val y = DoubleArray(n)
        y[0] = pcm[0] / 32768.0
        for (i in 1 until n) y[i] = (pcm[i] - 0.97 * pcm[i - 1]) / 32768.0
        val nf = 1 + (n - FRAME) / HOP
        val energy = DoubleArray(nf)
        for (t in 0 until nf) {
            var s = 0.0
            val o = t * HOP
            for (k in 0 until FRAME) s += y[o + k] * y[o + k]
            energy[t] = 10.0 * log10(s / FRAME + 1e-9)
        }
        val sorted = energy.sortedArray()
        val noise = sorted[((nf - 1) * 0.10).toInt()]
        val peak = sorted[((nf - 1) * 0.95).toInt()]
        if (peak - noise < 10.0) return null
        val thr = noise + 0.25 * (peak - noise)
        var first = -1
        var last = -1
        for (t in 0 until nf) {
            if (energy[t] > thr) {
                if (first < 0) first = t
                last = t
            }
        }
        if (first < 0) return null
        val a = max(0, first - 3)
        var b = min(nf - 1, last + 3)
        if (b - a + 1 > MAX_FRAMES) b = a + MAX_FRAMES - 1
        val cnt = b - a + 1
        if (cnt < 8) return null

        val mf = Array(cnt) { DoubleArray(NC) }
        val re = DoubleArray(NFFT)
        val im = DoubleArray(NFFT)
        val logMel = DoubleArray(NMEL)
        for (t in 0 until cnt) {
            val o = (a + t) * HOP
            java.util.Arrays.fill(re, 0.0)
            java.util.Arrays.fill(im, 0.0)
            for (k in 0 until FRAME) re[k] = y[o + k] * window[k]
            fft(re, im)
            for (m in 0 until NMEL) {
                val fb = melFilters[m]
                var s = 0.0
                for (k in 0..NFFT / 2) {
                    val w = fb[k]
                    if (w != 0.0) s += w * (re[k] * re[k] + im[k] * im[k])
                }
                logMel[m] = ln(s + 1e-8)
            }
            for (i in 0 until NC) {
                var s = 0.0
                val row = dct[i]
                for (m in 0 until NMEL) s += row[m] * logMel[m]
                mf[t][i] = s
            }
        }
        // نرمال‌سازی میانگین و واریانس هر بعد (حذف اثر میکروفون و بلندی صدا)
        for (i in 0 until NC) {
            var mean = 0.0
            for (t in 0 until cnt) mean += mf[t][i]
            mean /= cnt
            var v = 0.0
            for (t in 0 until cnt) {
                val d = mf[t][i] - mean
                v += d * d
            }
            val sd = sqrt(v / cnt) + 1e-6
            for (t in 0 until cnt) mf[t][i] = (mf[t][i] - mean) / sd
        }
        val out = FloatArray(cnt * DIMS)
        for (t in 0 until cnt) {
            for (i in 0 until NC) {
                out[t * DIMS + i] = mf[t][i].toFloat()
                var num = 0.0
                var den = 0.0
                for (k in 1..2) {
                    val p = min(cnt - 1, t + k)
                    val q = max(0, t - k)
                    num += k * (mf[p][i] - mf[q][i])
                    den += 2.0 * k * k
                }
                out[t * DIMS + NC + i] = (num / den).toFloat()
            }
        }
        return VoiceFeatures(cnt, DIMS, out)
    }

    /**
     * فاصلهٔ DTW (هرچه کمتر، شبیه‌تر). برای همان واژه با گوینده‌های متفاوت معمولاً حدود ۳ تا ۴، و برای واژه‌های
     * متفاوت حدود ۴ تا ۵٫۵ است. اگر طول دو گفته خیلی متفاوت باشد ۱e9 برمی‌گرداند.
     */
    fun distance(a: VoiceFeatures, b: VoiceFeatures): Double {
        val n = a.frames
        val m = b.frames
        if (n == 0 || m == 0) return 1e9
        val ratio = max(n, m).toDouble() / min(n, m)
        if (ratio > 2.5) return 1e9
        val band = max(8, (0.4 * max(n, m)).toInt())
        val inf = 1e18
        var prev = DoubleArray(m + 1) { inf }
        prev[0] = 0.0
        var cur = DoubleArray(m + 1)
        val dims = DIMS
        for (i in 1..n) {
            java.util.Arrays.fill(cur, inf)
            val center = (i.toLong() * m / n).toInt()
            val lo = max(1, center - band)
            val hi = min(m, center + band)
            val ao = (i - 1) * dims
            for (j in lo..hi) {
                val bo = (j - 1) * dims
                var s = 0.0
                for (k in 0 until dims) {
                    val d = (a.data[ao + k] - b.data[bo + k]).toDouble()
                    s += d * d
                }
                val dj = sqrt(s)
                var best = prev[j] + dj
                val left = cur[j - 1] + dj
                if (left < best) best = left
                val diag = prev[j - 1] + 2.0 * dj
                if (diag < best) best = diag
                cur[j] = best
            }
            val t = prev
            prev = cur
            cur = t
        }
        val r = prev[m]
        return if (r >= inf / 2) 1e9 else r / (n + m)
    }
}

/** کش ویژگی‌ها روی دیسک، تا هر صدای مرجع فقط یک‌بار رمزگشایی و پردازش شود. */
object FeatureCache {
    private const val MAGIC = 0x53545431
    private const val MAX_FILES = 6000

    private fun dir(c: Context) = File(c.cacheDir, "stt_features").apply { mkdirs() }

    private fun safe(key: String) = key.filter { it.isLetterOrDigit() || it == '_' || it == '-' || it == '.' }.take(120)

    fun load(c: Context, key: String): VoiceFeatures? {
        val f = File(dir(c), safe(key) + ".mfc")
        if (!f.isFile) return null
        return try {
            DataInputStream(f.inputStream().buffered()).use { ins ->
                if (ins.readInt() != MAGIC) return null
                val frames = ins.readInt()
                val dims = ins.readInt()
                if (dims != VoiceMatcher.DIMS || frames <= 0 || frames > 1000) return null
                val bytes = ByteArray(frames * dims * 4)
                ins.readFully(bytes)
                val data = FloatArray(frames * dims)
                ByteBuffer.wrap(bytes).asFloatBuffer().get(data)
                VoiceFeatures(frames, dims, data)
            }
        } catch (_: Throwable) {
            f.delete()
            null
        }
    }

    fun save(c: Context, key: String, v: VoiceFeatures) {
        try {
            val f = File(dir(c), safe(key) + ".mfc")
            DataOutputStream(f.outputStream().buffered()).use { out ->
                out.writeInt(MAGIC)
                out.writeInt(v.frames)
                out.writeInt(v.dims)
                val bb = ByteBuffer.allocate(v.data.size * 4)
                bb.asFloatBuffer().put(v.data)
                out.write(bb.array())
            }
        } catch (_: Throwable) {
        }
    }

    fun count(c: Context): Int = dir(c).listFiles()?.size ?: 0

    fun clear(c: Context) {
        dir(c).listFiles()?.forEach { it.delete() }
    }

    /** اگر پوشه خیلی بزرگ شد، قدیمی‌ترین‌ها پاک می‌شوند. */
    fun trim(c: Context) {
        val files = dir(c).listFiles() ?: return
        if (files.size <= MAX_FILES) return
        files.sortedBy { it.lastModified() }.take(files.size - MAX_FILES + 500).forEach { it.delete() }
    }
}
