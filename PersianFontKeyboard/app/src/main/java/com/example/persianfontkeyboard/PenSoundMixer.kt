package com.example.persianfontkeyboard

import android.content.Context
import android.text.Spanned
import com.arthenica.ffmpegkit.FFmpegKit
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * ساخت ترک صدای خروجی از رویدادهای صدای قلم‌ها و گذاشتن آن روی ویدیوی MP4.
 *
 * مراحل: هر صدا با FFmpeg به PCM استریو ۴۴٫۱ کیلوهرتز تبدیل می‌شود، سپس بر اساس حالت پخش (تکرار / یک‌بار / برش)،
 * بلندی، سرعت و محوشدن روی خط زمانی ترکیب می‌شود و در نهایت با ویدیو یکی می‌شود (AAC داخل MP4).
 * خروجی‌های ثابت (PNG/PDF…) و GIF/WebP/APNG اصولاً صدا ندارند؛ برای آن‌ها [exportAudioOnly] هست.
 */
object PenSoundMixer {

    private const val SR = 44100
    private const val MAX_TRACK_MS = 120_000L

    /** زمان‌های رویدادها را با ضریب [k] تغییر می‌دهد (برای تبدیل زمان طراحی به زمان ویدیو). */
    fun scale(events: List<PenSoundEvent>, k: Double): List<PenSoundEvent> =
        events.map {
            PenSoundEvent(it.penId, (it.startMs * k).toLong(), (it.durationMs * k).toLong().coerceAtLeast(1L))
        }

    /** رویدادهای صدای متنِ ویرایشگر اصلی (بلوک‌های متن با قلم و بلوک‌های طراحی). */
    fun eventsForRichText(source: CharSequence, videoMs: Long): List<PenSoundEvent> {
        if (source !is Spanned) return emptyList()
        val out = ArrayList<PenSoundEvent>()
        for (s in source.getSpans(0, source.length, BrushTextBlockSpan::class.java)) {
            val b = s.obj.brush ?: continue
            val dur = if (BrushTextRenderer.isAnimatedPen(b.penId)) videoMs else minOf(videoMs, 1500L)
            out.add(PenSoundEvent(b.penId, 0L, dur))
        }
        for (s in source.getSpans(0, source.length, DesignBlockSpan::class.java)) out.addAll(s.soundEvents())
        return out
    }

    /** آیا حداقل یکی از رویدادها صدای فعال دارد؟ */
    fun hasAnySound(ctx: Context, events: List<PenSoundEvent>): Boolean {
        val st = PenSoundStore.settings(ctx)
        if (!st.enabled) return false
        return events.any { PenSoundStore.isActive(ctx, it.penId) }
    }

    // ------------------------------------------------------------ رمزگشایی

    private fun decode(ctx: Context, f: File): ShortArray? {
        val tmp = File(ctx.cacheDir, "pen_sound_dec_${System.nanoTime()}.pcm")
        return try {
            val cmd = "-y -i \"${f.absolutePath}\" -vn -t 30 -ar $SR -ac 2 -f s16le \"${tmp.absolutePath}\""
            val session = FFmpegKit.execute(cmd)
            if (!session.returnCode.isValueSuccess || !tmp.exists() || tmp.length() < 8) {
                null
            } else {
                val bytes = tmp.readBytes()
                val n = bytes.size / 2
                val out = ShortArray(n - n % 2)
                ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(out)
                out
            }
        } catch (_: Throwable) {
            null
        } finally {
            tmp.delete()
        }
    }

    // ------------------------------------------------------------ ترکیب

    /** ترک صدا را به‌صورت WAV در [out] می‌نویسد. false یعنی هیچ صدایی برای ترکیب نبود. */
    fun renderTrack(ctx: Context, events: List<PenSoundEvent>, totalMs: Long, out: File): Boolean {
        val app = ctx.applicationContext
        val master = PenSoundStore.settings(app).volume
        val total = totalMs.coerceIn(200L, MAX_TRACK_MS)
        val frames = (total * SR / 1000L).toInt()
        val mix = FloatArray(frames * 2)
        val cache = HashMap<String, ShortArray?>()
        var any = false

        for (e in events) {
            val s = PenSoundStore.resolve(app, e.penId) ?: continue
            val f = PenSoundStore.file(app, s)
            val key = f.absolutePath
            val pcm = if (cache.containsKey(key)) cache[key] else decode(app, f).also { cache[key] = it }
            if (pcm == null || pcm.size < 4) continue

            val startFrame = (e.startMs * SR / 1000L).toInt()
            if (startFrame < 0 || startFrame >= frames) continue
            val lenFrames = (e.durationMs * SR / 1000L).toInt().coerceAtLeast(SR / 20)
            val once = s.mode == PenSoundMode.ONCE
            val loop = s.mode == PenSoundMode.LOOP
            val endLimit = if (once) frames else minOf(frames, startFrame + lenFrames)
            val srcFrames = pcm.size / 2
            val step = s.rate.toDouble()
            val vol = s.volume * master / 32768f
            val fadeOut = (s.fadeOutMs.toLong() * SR / 1000L).toInt()
            val fadeIn = SR / 125

            var pos = 0.0
            var i = startFrame
            while (i < endLimit) {
                var ip = pos.toInt()
                if (ip >= srcFrames) {
                    if (!loop) break
                    pos -= srcFrames
                    ip = pos.toInt()
                    if (ip >= srcFrames) break
                }
                val frac = (pos - ip).toFloat()
                val ip2 = if (ip + 1 < srcFrames) ip + 1 else if (loop) 0 else ip
                val l = pcm[ip * 2] * (1f - frac) + pcm[ip2 * 2] * frac
                val r = pcm[ip * 2 + 1] * (1f - frac) + pcm[ip2 * 2 + 1] * frac
                var g = vol
                val rel = i - startFrame
                if (rel < fadeIn) g *= rel / fadeIn.toFloat()
                if (!once && fadeOut > 0) {
                    val left = endLimit - i
                    if (left < fadeOut) g *= left / fadeOut.toFloat()
                }
                mix[i * 2] += l * g
                mix[i * 2 + 1] += r * g
                pos += step
                i++
            }
            any = true
        }
        if (!any) return false

        var peak = 0f
        for (v in mix) { val a = if (v < 0f) -v else v; if (a > peak) peak = a }
        val k = if (peak > 0.98f) 0.98f / peak else 1f
        val pcmOut = ShortArray(mix.size)
        for (j in mix.indices) pcmOut[j] = (mix[j] * k * 32767f).toInt().coerceIn(-32768, 32767).toShort()
        writeWav(out, pcmOut, SR, 2)
        return true
    }

    fun writeWav(out: File, pcm: ShortArray, sampleRate: Int, channels: Int) {
        val dataLen = pcm.size * 2
        val bb = ByteBuffer.allocate(44 + dataLen).order(ByteOrder.LITTLE_ENDIAN)
        bb.put("RIFF".toByteArray(Charsets.US_ASCII))
        bb.putInt(36 + dataLen)
        bb.put("WAVE".toByteArray(Charsets.US_ASCII))
        bb.put("fmt ".toByteArray(Charsets.US_ASCII))
        bb.putInt(16)
        bb.putShort(1.toShort())
        bb.putShort(channels.toShort())
        bb.putInt(sampleRate)
        bb.putInt(sampleRate * channels * 2)
        bb.putShort((channels * 2).toShort())
        bb.putShort(16.toShort())
        bb.put("data".toByteArray(Charsets.US_ASCII))
        bb.putInt(dataLen)
        bb.asShortBuffer().put(pcm)
        out.writeBytes(bb.array())
    }

    // ------------------------------------------------------------ خروجی

    /**
     * صدای قلم‌ها را روی ویدیوی MP4 می‌گذارد (همان فایل بازنویسی می‌شود).
     * اگر صدا خاموش باشد، در تنظیمات «صدا در خروجی ویدیو» خاموش باشد یا هیچ قلمی صدا نداشته باشد false برمی‌گرداند
     * و ویدیو دست‌نخورده می‌ماند.
     */
    fun muxIntoVideo(ctx: Context, video: File, events: List<PenSoundEvent>, totalMs: Long): Boolean {
        val app = ctx.applicationContext
        val st = PenSoundStore.settings(app)
        if (!st.enabled || !st.inVideo || events.isEmpty() || !video.exists()) return false
        val stamp = System.nanoTime()
        val wav = File(app.cacheDir, "pen_sound_mix_$stamp.wav")
        val tmp = File(app.cacheDir, "pen_sound_mux_$stamp.mp4")
        return try {
            if (!renderTrack(app, events, totalMs, wav)) return false
            val cmd = "-y -i \"${video.absolutePath}\" -i \"${wav.absolutePath}\" " +
                "-map 0:v:0 -map 1:a:0 -c:v copy -c:a aac -b:a 128k -shortest -movflags +faststart \"${tmp.absolutePath}\""
            val session = FFmpegKit.execute(cmd)
            if (!session.returnCode.isValueSuccess || !tmp.exists() || tmp.length() == 0L) return false
            tmp.copyTo(video, overwrite = true)
            true
        } catch (_: Throwable) {
            false
        } finally {
            wav.delete()
            tmp.delete()
        }
    }

    /** فقط ترک صدا را به‌صورت M4A (AAC) می‌سازد؛ برای کسی که خروجی GIF/WebP می‌گیرد و صدا را جدا می‌خواهد. */
    fun exportAudioOnly(ctx: Context, events: List<PenSoundEvent>, totalMs: Long, out: File): Boolean {
        val app = ctx.applicationContext
        if (!PenSoundStore.settings(app).enabled || events.isEmpty()) return false
        val wav = File(app.cacheDir, "pen_sound_only_${System.nanoTime()}.wav")
        return try {
            if (!renderTrack(app, events, totalMs, wav)) return false
            val cmd = "-y -i \"${wav.absolutePath}\" -c:a aac -b:a 160k \"${out.absolutePath}\""
            val session = FFmpegKit.execute(cmd)
            session.returnCode.isValueSuccess && out.exists() && out.length() > 0L
        } catch (_: Throwable) {
            false
        } finally {
            wav.delete()
        }
    }
}
