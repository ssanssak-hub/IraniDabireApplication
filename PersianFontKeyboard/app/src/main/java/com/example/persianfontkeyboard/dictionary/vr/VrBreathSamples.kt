package com.example.persianfontkeyboard.dictionary.vr

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import com.example.persianfontkeyboard.R
import java.nio.ByteOrder

/**
 * خواندن دو ضبط نفس از `res/raw` (mp3) و تبدیلشان به نمونهٔ تک‌کانالهٔ −۱..۱ با نرخ [VrAudio.RATE].
 * اگر دستگاه نتوانست رمزگشایی کند، null برمی‌گردد و [VrAudio] به نفس ساخته‌شده از نویز برمی‌گردد.
 */
object VrBreathSamples {

    /** «نفس کشیدن» (آرام) و «نفس‌نفس زدن». */
    fun load(ctx: Context, rate: Int): VrSampleBreath? {
        val calm = decode(ctx, R.raw.nafas_keshidan, rate) ?: return null
        val pant = decode(ctx, R.raw.nafas_nafas_zadan, rate) ?: return null
        if (calm.isEmpty() || pant.isEmpty()) return null
        return VrSampleBreath(rate, calm, pant)
    }

    private fun decode(ctx: Context, resId: Int, outRate: Int): FloatArray? {
        val ex = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            val afd = ctx.resources.openRawResourceFd(resId)
            try { ex.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length) } finally { afd.close() }
            var track = -1
            var fmt: MediaFormat? = null
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                if ((f.getString(MediaFormat.KEY_MIME) ?: "").startsWith("audio/")) { track = i; fmt = f; break }
            }
            if (track < 0 || fmt == null) return null
            ex.selectTrack(track)
            val mime = fmt.getString(MediaFormat.KEY_MIME) ?: return null
            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(fmt, null, null, 0)
            codec.start()

            var srcRate = if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44100
            var ch = if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 1
            var mono = FloatArray(1 shl 18)
            var count = 0
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            while (!outputDone) {
                if (!inputDone) {
                    val ii = codec.dequeueInputBuffer(10_000)
                    if (ii >= 0) {
                        val buf = codec.getInputBuffer(ii)
                        val size = if (buf != null) ex.readSampleData(buf, 0) else -1
                        if (size < 0) {
                            codec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(ii, 0, size, ex.sampleTime, 0)
                            ex.advance()
                        }
                    }
                }
                val oi = codec.dequeueOutputBuffer(info, 10_000)
                if (oi >= 0) {
                    val out = codec.getOutputBuffer(oi)
                    if (out != null && info.size > 0) {
                        out.position(info.offset)
                        out.limit(info.offset + info.size)
                        val sh = out.order(ByteOrder.nativeOrder()).asShortBuffer()
                        val frames = sh.remaining() / ch.coerceAtLeast(1)
                        if (count + frames > mono.size) mono = mono.copyOf(maxOf(mono.size * 2, count + frames))
                        for (f in 0 until frames) {
                            var sum = 0f
                            for (c in 0 until ch) sum += sh.get().toFloat()
                            mono[count++] = sum / ch / 32768f
                        }
                    }
                    codec.releaseOutputBuffer(oi, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                } else if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val nf = codec.outputFormat
                    if (nf.containsKey(MediaFormat.KEY_SAMPLE_RATE)) srcRate = nf.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    if (nf.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) ch = nf.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                }
            }
            if (count == 0) return null
            return resample(mono, count, srcRate, outRate)
        } catch (_: Throwable) {
            return null
        } finally {
            try { codec?.stop() } catch (_: Throwable) {}
            try { codec?.release() } catch (_: Throwable) {}
            try { ex.release() } catch (_: Throwable) {}
        }
    }

    /** نمونه‌برداری مجدد خطی (برای نفس کافی است). */
    private fun resample(a: FloatArray, n: Int, from: Int, to: Int): FloatArray {
        if (from == to) return a.copyOf(n)
        val outN = (n.toLong() * to / from).toInt()
        val out = FloatArray(outN)
        val step = from.toDouble() / to
        for (i in 0 until outN) {
            val p = i * step
            val i0 = p.toInt().coerceAtMost(n - 1)
            val i1 = (i0 + 1).coerceAtMost(n - 1)
            val fr = (p - i0).toFloat()
            out[i] = a[i0] * (1f - fr) + a[i1] * fr
        }
        return out
    }
}

/** خواندن نمونه‌های قدم زدن و دویدن از `assets/vr_steps` (ساخته‌شده از ضبط‌های کفش روی چوب و دویدن روی برگ). */
object VrStepSampleLoader {
    fun load(ctx: Context, rate: Int): VrStepSamples? {
        return try {
            val walk = ctx.assets.open("vr_steps/walk.bin").use { VrStepSamples.parse(it, rate) } ?: return null
            val run = ctx.assets.open("vr_steps/run.bin").use { VrStepSamples.parse(it, rate) } ?: return null
            VrStepSamples(walk, run)
        } catch (_: Throwable) {
            null
        }
    }
}
