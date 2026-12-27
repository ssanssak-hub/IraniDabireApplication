package com.example.persianfontkeyboard.dictionary.vr

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sin

/** پوش بلندیِ صدا: یک عدد ۰..۱ برای هر [STEP_MS] میلی‌ثانیه. منطق خالص و آزمون‌پذیر. */
internal object VrEnvelope {
    const val STEP_MS = 30

    /** نمونه‌های ۱۶ بیتی (کانال‌ها درهم) به پوش نرمال‌شده. */
    fun of(samples: ShortArray, rate: Int, channels: Int): FloatArray {
        val block = (rate * STEP_MS / 1000 * channels).coerceAtLeast(1)
        val out = FloatArray((samples.size + block - 1) / block)
        for (k in out.indices) {
            val from = k * block; val to = minOf(samples.size, from + block)
            var sum = 0.0
            for (i in from until to) sum += samples[i].toDouble() * samples[i]
            out[k] = kotlin.math.sqrt(sum / (to - from)).toFloat()
        }
        val peak = out.maxOrNull() ?: 0f
        if (peak < 1f) return FloatArray(out.size)
        // زیر ۶٪ بیشینه سکوت است و دهان بسته می‌ماند
        for (k in out.indices) out[k] = ((out[k] / peak - 0.06f) / 0.6f).coerceIn(0f, 1f)
        return out
    }

    /** فایل WAV شانزده‌بیتی؛ برای قالب دیگر null. */
    fun fromWav(b: ByteArray): FloatArray? {
        fun le(at: Int, n: Int): Int { var v = 0; for (i in 0 until n) v = v or ((b[at + i].toInt() and 255) shl (8 * i)); return v }
        fun tag(at: Int) = String(b, at, 4, Charsets.US_ASCII)
        if (b.size < 44 || tag(0) != "RIFF" || tag(8) != "WAVE") return null
        var at = 12; var rate = 0; var channels = 1; var bits = 0
        while (at + 8 <= b.size) {
            val len = le(at + 4, 4)
            if (tag(at) == "fmt " && at + 24 <= b.size) { channels = le(at + 10, 2); rate = le(at + 12, 4); bits = le(at + 22, 2) }
            if (tag(at) == "data") {
                if (bits != 16 || rate <= 0 || channels <= 0) return null
                val room = b.size - at - 8
                val n = (if (len <= 0 || len > room) room else len) / 2
                return of(ShortArray(n) { le(at + 8 + it * 2, 2).toShort() }, rate, channels)
            }
            if (len < 0) return null
            at += 8 + len + (len and 1)
        }
        return null
    }

    /** وقتی پوش صدا در دست نیست: باز و بسته‌شدنِ هجاوار بر پایهٔ جای پخش. */
    fun rhythm(ms: Int): Float = 0.15f + 0.75f * abs(sin(ms * 0.011f) * sin(ms * 0.0037f + 0.7f))
}

/**
 * پخش صدای معرفی همراه با لب‌زدن. صدای گوشی اول در فایل ساخته می‌شود تا دهان دقیقاً از روی بلندیِ
 * همان صدا حرکت کند؛ صدای ضبط‌شدهٔ کاربر هم همین‌طور. برای موتورهای عصبی جای پخش گزارش می‌شود.
 */
internal class VrLipSync(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var player: MediaPlayer? = null
    @Volatile private var playing: MediaPlayer? = null
    @Volatile private var envelope: FloatArray? = null
    @Volatile private var externalPos = 0
    @Volatile private var externalAt = 0L
    @Volatile private var token = 0

    /** میزان باز بودن دهان (۰..۱)، یا −۱ وقتی صدایی پخش نمی‌شود. از نخ رندر خوانده می‌شود. */
    fun level(): Float {
        val p = playing
        if (p != null) {
            val ms = try { if (p.isPlaying) p.currentPosition else return -1f } catch (_: IllegalStateException) { return -1f }
            val e = envelope ?: return VrEnvelope.rhythm(ms)
            return e.getOrElse(ms / VrEnvelope.STEP_MS) { 0f }
        }
        return if (SystemClock.uptimeMillis() - externalAt < 250L) VrEnvelope.rhythm(externalPos) else -1f
    }

    fun external(positionMs: Int) { externalPos = positionMs; externalAt = SystemClock.uptimeMillis() }

    fun stop() {
        token++
        playing = null; externalAt = 0L
        try { tts?.stop() } catch (_: Exception) { }
        player?.release(); player = null
    }

    fun release() { stop(); tts?.shutdown(); tts = null }

    fun playFile(file: File) {
        stop()
        val mine = token
        Thread {
            val env = try { VrEnvelope.fromWav(file.readBytes()) ?: decode(file) } catch (_: Exception) { null }
            main.post { if (mine == token) start(file, env) }
        }.start()
    }

    private fun start(file: File, env: FloatArray?) {
        try {
            val p = MediaPlayer()
            player = p
            p.setAudioAttributes(AudioAttributes.Builder().setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .setUsage(AudioAttributes.USAGE_MEDIA).build())
            p.setDataSource(file.path); p.prepare()
            envelope = env
            p.setOnCompletionListener { if (player === it) stop() }
            p.start()
            playing = p
        } catch (_: Exception) {
            stop()
        }
    }

    /** خواندن با موتور گوشی و اگر فارسی نداشت با eSpeak NG. */
    fun speak(text: String, failed: () -> Unit) {
        stop()
        synthesize(text, null, token, failed)
    }

    private fun synthesize(text: String, engine: String?, mine: Int, failed: () -> Unit) {
        tts?.shutdown()
        tts = TextToSpeech(context, { status ->
            main.post {
                val t = tts
                if (t == null || mine != token) return@post
                fun fail() { if (engine == null) synthesize(text, "com.reecedunn.espeak", mine, failed) else failed() }
                if (status != TextToSpeech.SUCCESS || t.setLanguage(Locale("fa", "IR")) < TextToSpeech.LANG_AVAILABLE) return@post fail()
                val out = File(context.cacheDir, "vr_intro.wav")
                t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}
                    override fun onDone(id: String?) { main.post { if (mine == token) playFile(out) } }
                    @Deprecated("Deprecated in Java")
                    override fun onError(id: String?) { main.post { if (mine == token) failed() } }
                })
                if (t.synthesizeToFile(text, Bundle(), out, "vr$mine") != TextToSpeech.SUCCESS) fail()
            }
        }, engine)
    }

    /** پوش صدای فایل فشرده (مثل صدای ضبط‌شدهٔ کاربر، AAC) با رمزگشای خود اندروید. */
    private fun decode(file: File): FloatArray? {
        val ex = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            ex.setDataSource(file.path)
            val track = (0 until ex.trackCount).firstOrNull {
                ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return null
            ex.selectTrack(track)
            var format = ex.getTrackFormat(track)
            val c = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            codec = c
            c.configure(format, null, null, 0); c.start()
            var samples = ShortArray(1 shl 16); var size = 0
            val info = MediaCodec.BufferInfo()
            var fed = false
            val deadline = SystemClock.uptimeMillis() + 5000
            while (SystemClock.uptimeMillis() < deadline) {
                if (!fed) {
                    val i = c.dequeueInputBuffer(5000)
                    if (i >= 0) {
                        val n = ex.readSampleData(c.getInputBuffer(i)!!, 0)
                        if (n < 0) { c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true }
                        else { c.queueInputBuffer(i, 0, n, ex.sampleTime, 0); ex.advance() }
                    }
                }
                val o = c.dequeueOutputBuffer(info, 5000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) format = c.outputFormat
                if (o < 0) continue
                val buf = c.getOutputBuffer(o)!!
                buf.position(info.offset); buf.limit(info.offset + info.size)
                val pcm = buf.slice().order(java.nio.ByteOrder.nativeOrder()).asShortBuffer()
                val n = pcm.remaining()
                if (size + n > samples.size) samples = samples.copyOf(maxOf(samples.size * 2, size + n))
                pcm.get(samples, size, n); size += n
                c.releaseOutputBuffer(o, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
            return VrEnvelope.of(samples.copyOf(size), format.getInteger(MediaFormat.KEY_SAMPLE_RATE),
                format.getInteger(MediaFormat.KEY_CHANNEL_COUNT))
        } finally {
            try { codec?.stop() } catch (_: Exception) { }
            codec?.release(); ex.release()
        }
    }
}
