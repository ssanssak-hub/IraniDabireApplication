package com.example.persianfontkeyboard.translate

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

/**
 * صدای فیلم را «جلوتر از پخش» و مستقل از پلیر بازگشایی می‌کند (MediaExtractor + MediaCodec)
 * و به صورت PCM تک‌کانالهٔ ۱۶ کیلوهرتزی به [Sink] (موتور زیرنویس زنده) می‌دهد.
 *
 * این کار برای منابع زیر ممکن است: فایل واردشده از گوشی (content://)، فایل دانلودشده (file://)،
 * و لینک مستقیم http(s) (مثل mp4). برای HLS/DASH و لینک‌هایی که هدر خاص لازم دارند ناممکن است
 * (در آن حالت کنترلر به روش هم‌زمان با پخش برمی‌گردد).
 *
 * سرعت دیکود از سرعت تشخیص گفتار خیلی بیشتر است؛ پس دو محدودیت این نخ را آهسته می‌کند:
 *   ۱) صف موتور از ۲۵ ثانیه بیشتر نشود
 *   ۲) دیکود از پخش بیش از [leadSec] ثانیه جلو نرود (بافر پویا، نه درصد ثابت)
 *
 * هیچ دسترسی‌ای به پلیر از این نخ انجام نمی‌شود: موقعیت پخش از بیرون داده می‌شود.
 */
class LookAheadAudioFeeder(
    private val app: Context,
    private val sink: Sink,
    /** موقعیت پخش (ثانیه)؛ از نخ دیکود خوانده می‌شود، پس باید از نخِ امن باشد. */
    private val playheadSec: () -> Double,
    /** فاصلهٔ هدف از پخش (ثانیه). */
    private val leadSec: () -> Double
) {

    interface Sink {
        /** صف قدیمی را خالی کن (پیش از شروع مجدد از جای دیگر). */
        fun aheadReset()

        /** دورهٔ تازه: نخستین نمونهٔ این دوره در زمان [baseSec] فیلم است. */
        fun aheadFlush(epoch: Int, baseSec: Double)

        fun aheadPcm(epoch: Int, startSample: Long, pcm: ShortArray)

        /** چند ثانیه صدا همین الان در صف پردازش مانده. */
        fun queuedSeconds(): Double
    }

    companion object {
        private const val RATE = 16_000
        private const val MAX_QUEUE_SEC = 25.0
        private const val TIMEOUT_US = 10_000L
        private const val GAP_SEC = 0.5

        /** مقایسهٔ سادهٔ کد زبان (en / eng / fa / fas …) با دو حرف نخست. */
        fun sameLang(a: String?, b: String?): Boolean {
            if (a.isNullOrBlank() || b.isNullOrBlank()) return false
            val x = a.trim().lowercase()
            val y = b.trim().lowercase()
            return x == y || (x.length >= 2 && y.length >= 2 && x.substring(0, 2) == y.substring(0, 2))
        }
    }

    /** تا کجای فیلم (ثانیه) دیکود و به پردازش داده شده است. */
    @Volatile var decodedUntilSec = 0.0
        private set

    /** به پایان فایل رسیده؛ همهٔ صدا دیکود شد. */
    @Volatile var finished = false
        private set

    @Volatile var error: String? = null
        private set

    @Volatile var active = false
        private set

    /** زبان مسیر صدایی که انتخاب شد (اگر فایل بیان کرده باشد). */
    @Volatile var chosenLanguage: String? = null
        private set

    @Volatile private var generation = 0
    private var thread: Thread? = null
    private val epochCounter = AtomicInteger(1_000_000)

    /** شروع (یا شروع مجدد) از موقعیت [fromSec]. فقط از نخ اصلی صدا بزنید. */
    fun start(uri: Uri, headers: Map<String, String>?, fromSec: Double, preferLang: String?) {
        stop()
        generation++
        val gen = generation
        finished = false
        error = null
        decodedUntilSec = fromSec
        chosenLanguage = null
        active = true
        thread = Thread({ run(gen, uri, headers, fromSec, preferLang) }, "live-ahead").also {
            it.isDaemon = true
            it.start()
        }
    }

    fun stop() {
        generation++
        active = false
        thread?.interrupt()
        thread = null
    }

    // ─────────── نخ دیکود ───────────

    private fun run(gen: Int, uri: Uri, headers: Map<String, String>?, fromSec: Double, preferLang: String?) {
        var extractor: MediaExtractor? = null
        var codec: MediaCodec? = null
        try {
            val ex = MediaExtractor()
            extractor = ex
            val scheme = uri.scheme?.lowercase()
            if (scheme == "http" || scheme == "https") {
                ex.setDataSource(uri.toString(), headers ?: emptyMap())
            } else {
                ex.setDataSource(app, uri, null)
            }
            val track = pickAudioTrack(ex, preferLang)
            if (track < 0) {
                if (gen == generation) error = "no audio track"
                return
            }
            ex.selectTrack(track)
            val format = ex.getTrackFormat(track)
            chosenLanguage = if (format.containsKey(MediaFormat.KEY_LANGUAGE)) format.getString(MediaFormat.KEY_LANGUAGE) else null
            val mime = format.getString(MediaFormat.KEY_MIME)
            if (mime == null) {
                if (gen == generation) error = "unknown audio format"
                return
            }
            val c = MediaCodec.createDecoderByType(mime)
            codec = c
            c.configure(format, null, null, 0)
            c.start()
            decode(gen, ex, c, fromSec)
        } catch (_: InterruptedException) {
            // توقف عادی
        } catch (t: Throwable) {
            if (gen == generation) error = t.message ?: t.javaClass.simpleName
        } finally {
            try {
                codec?.stop()
            } catch (_: Throwable) {
            }
            try {
                codec?.release()
            } catch (_: Throwable) {
            }
            try {
                extractor?.release()
            } catch (_: Throwable) {
            }
            if (gen == generation) active = false
        }
    }

    private fun pickAudioTrack(ex: MediaExtractor, preferLang: String?): Int {
        var first = -1
        for (i in 0 until ex.trackCount) {
            val f = ex.getTrackFormat(i)
            val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
            if (!mime.startsWith("audio/")) continue
            if (first < 0) first = i
            val lang = if (f.containsKey(MediaFormat.KEY_LANGUAGE)) f.getString(MediaFormat.KEY_LANGUAGE) else null
            if (!preferLang.isNullOrBlank() && sameLang(lang, preferLang)) return i
        }
        return first
    }

    private fun buildResampler(fmt: MediaFormat): PcmResampler16k? {
        return try {
            if (!fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE) || !fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) return null
            val rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val ch = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val enc = if (fmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) fmt.getInteger(MediaFormat.KEY_PCM_ENCODING) else AudioFormat.ENCODING_PCM_16BIT
            val isFloat = enc == AudioFormat.ENCODING_PCM_FLOAT
            if (!isFloat && enc != AudioFormat.ENCODING_PCM_16BIT) return null
            PcmResampler16k(rate, ch, if (isFloat) 4 else 2, isFloat).takeIf { it.supported() }
        } catch (_: Throwable) {
            null
        }
    }

    private fun decode(gen: Int, ex: MediaExtractor, codec: MediaCodec, fromSec: Double) {
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var outputDone = false
        var resampler: PcmResampler16k? = null
        var epoch = 0
        var baseSec = 0.0
        var samples = 0L
        var needEpoch = true

        if (fromSec > 0.5) ex.seekTo((fromSec * 1_000_000.0).toLong(), MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

        while (!outputDone && gen == generation) {
            // فشار معکوس: صف پر است یا از فاصلهٔ هدف جلوتر رفته‌ایم
            while (gen == generation && (sink.queuedSeconds() > MAX_QUEUE_SEC ||
                    LookAheadMath.shouldThrottle(decodedUntilSec, playheadSec(), leadSec()))
            ) {
                Thread.sleep(150)
            }
            if (gen != generation) break

            if (!inputDone) {
                val ib = codec.dequeueInputBuffer(TIMEOUT_US)
                if (ib >= 0) {
                    val buf = codec.getInputBuffer(ib)
                    val n = if (buf != null) ex.readSampleData(buf, 0) else -1
                    if (n < 0) {
                        codec.queueInputBuffer(ib, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        codec.queueInputBuffer(ib, 0, n, ex.sampleTime, 0)
                        ex.advance()
                    }
                }
            }

            val ob = codec.dequeueOutputBuffer(info, TIMEOUT_US)
            if (ob == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                resampler = buildResampler(codec.outputFormat)
            } else if (ob >= 0) {
                val out = codec.getOutputBuffer(ob)
                val real = out != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0
                if (real && out != null) {
                    if (resampler == null) resampler = buildResampler(codec.outputFormat)
                    val rs = resampler
                    if (rs != null) {
                        out.position(info.offset)
                        out.limit(info.offset + info.size)
                        val pts = info.presentationTimeUs / 1_000_000.0
                        if (needEpoch || abs(pts - (baseSec + samples.toDouble() / RATE)) > GAP_SEC) {
                            epoch = epochCounter.incrementAndGet()
                            baseSec = pts
                            samples = 0L
                            needEpoch = false
                            if (gen == generation) sink.aheadFlush(epoch, baseSec)
                        }
                        val pcm = rs.convert(out)
                        if (pcm.isNotEmpty() && gen == generation) {
                            sink.aheadPcm(epoch, samples, pcm)
                            samples += pcm.size
                            decodedUntilSec = baseSec + samples.toDouble() / RATE
                        }
                    }
                }
                codec.releaseOutputBuffer(ob, false)
                if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
            }
        }
        if (gen == generation && outputDone) finished = true
    }
}
