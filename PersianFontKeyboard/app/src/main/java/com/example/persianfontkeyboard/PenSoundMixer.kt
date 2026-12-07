package com.example.persianfontkeyboard

import android.content.Context
import android.text.Spanned
import com.arthenica.ffmpegkit.FFmpegKit
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.exp
import kotlin.random.Random

/**
 * ساخت ترک صدای خروجی از رویدادهای صدای قلم‌ها و گذاشتن آن روی ویدیوی MP4.
 *
 * مراحل: هر صدا با FFmpeg به PCM استریو ۴۴٫۱ کیلوهرتز تبدیل می‌شود، سپس بر اساس حالت پخش (تکرار / یک‌بار / برش)،
 * بلندی، سرعت و محوشدن روی خط زمانی ترکیب می‌شود و در نهایت با ویدیو یکی می‌شود (AAC داخل MP4).
 * خروجی‌های ثابت (PNG/PDF…) و GIF/WebP/APNG اصولاً صدا ندارند؛ برای آن‌ها [exportAudioOnly] هست
 * (یا خروجی MP4 صدادار که [muxIntoVideo] می‌سازد).
 *
 * علاوه بر صدای اصلی، صدای «شروع/پایان ضربه»، نمونه‌های تصادفی، خوانش متن و موسیقی پس‌زمینه (با کاهش خودکار
 * بلندی موسیقی هنگام پخش صدای قلم) ترکیب می‌شوند.
 */
object PenSoundMixer {

    private const val SR = 44100
    private const val MAX_TRACK_MS = 120_000L

    /** زمان‌های رویدادها را با ضریب [k] تغییر می‌دهد (برای تبدیل زمان طراحی به زمان ویدیو). */
    fun scale(events: List<PenSoundEvent>, k: Double): List<PenSoundEvent> =
        events.map {
            it.copy(
                startMs = (it.startMs * k).toLong(),
                durationMs = (it.durationMs * k).toLong().coerceAtLeast(1L),
                stepMs = (it.stepMs * k).toLong().coerceAtLeast(1L)
            )
        }

    /** رویدادهای صدای متنِ ویرایشگر اصلی (بلوک‌های متن با قلم و بلوک‌های طراحی). */
    fun eventsForRichText(ctx: Context, source: CharSequence, videoMs: Long): List<PenSoundEvent> {
        if (source !is Spanned) return emptyList()
        val out = ArrayList<PenSoundEvent>()
        for (s in source.getSpans(0, source.length, BrushTextBlockSpan::class.java)) {
            // خوانش متن هم‌زمان با شروع انیمیشن متن
            s.obj.narration?.let { n ->
                out.add(PenSoundEvent(PenSoundStore.NARRATION_ID, n.offsetMs.coerceAtLeast(0L), n.durationMs, narration = n.file, volume = n.volume))
            }
            val b = s.obj.brush ?: continue
            val dur = if (BrushTextRenderer.isAnimatedPen(b.penId)) videoMs else minOf(videoMs, 1500L)
            out.add(PenSoundEvent(PenSoundStore.idFor(ctx, b), 0L, dur))
        }
        for (s in source.getSpans(0, source.length, DesignBlockSpan::class.java)) out.addAll(s.soundEvents())
        return out
    }

    /** آیا حداقل یکی از رویدادها صدای فعال دارد؟ */
    fun hasAnySound(ctx: Context, events: List<PenSoundEvent>): Boolean {
        val st = PenSoundStore.settings(ctx)
        if (!st.enabled) return false
        return events.any { it.narration != null || PenSoundStore.isActive(ctx, it.penId) }
    }

    // ------------------------------------------------------------ رمزگشایی

    /** رمزگشاییِ فایل صوتی به PCM استریو ۴۴٫۱ کیلوهرتز (حداکثر ۳۰ ثانیه)؛ روی نخ پس‌زمینه صدا بزنید. */
    fun decodePcm(ctx: Context, f: File): ShortArray? = decode(ctx.applicationContext, f)

    /** رمزگشایی تک‌کاناله و کم‌کیفیت (۸ کیلوهرتز) برای کل فایل (تا ۱۰ دقیقه)، فقط برای رسم شکل موج و برش. */
    fun decodeWave(ctx: Context, f: File): ShortArray? = decodeRaw(ctx.applicationContext, f, 8000, 1, 600)

    /** قله‌های نرمال‌شدهٔ [n] بازه برای رسم شکل موج. */
    fun peaks(pcm: ShortArray, n: Int, channels: Int = 2): FloatArray {
        val frames = pcm.size / channels
        val out = FloatArray(n)
        if (frames == 0) return out
        var mx = 1
        for (i in 0 until n) {
            val a = (i.toLong() * frames / n).toInt()
            val b = ((i + 1).toLong() * frames / n).toInt().coerceAtLeast(a + 1).coerceAtMost(frames)
            var p = 0
            for (j in a until b) { val v = kotlin.math.abs(pcm[j * channels].toInt()); if (v > p) p = v }
            out[i] = p.toFloat()
            if (p > mx) mx = p
        }
        for (i in 0 until n) out[i] /= mx
        return out
    }

    private fun decode(ctx: Context, f: File): ShortArray? = decodeRaw(ctx, f, SR, 2, 120)

    private fun decodeRaw(ctx: Context, f: File, rate: Int, ch: Int, maxSec: Int): ShortArray? {
        val tmp = File(ctx.cacheDir, "pen_sound_dec_${System.nanoTime()}.pcm")
        return try {
            val cmd = "-y -i \"${f.absolutePath}\" -vn -t $maxSec -ar $rate -ac $ch -f s16le \"${tmp.absolutePath}\""
            val session = FFmpegKit.execute(cmd)
            if (!session.returnCode.isValueSuccess || !tmp.exists() || tmp.length() < 4) {
                null
            } else {
                val bytes = tmp.readBytes()
                val n = bytes.size / 2
                val out = ShortArray(n - n % ch)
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

    /** صدای کوتاهِ [f] را یک بار (بدون تکرار) از لحظهٔ [atMs] روی [mix] می‌گذارد؛ true یعنی چیزی ترکیب شد. */
    private fun mixClip(
        app: Context, mix: FloatArray, frames: Int, cache: HashMap<String, ShortArray?>,
        f: File, volume: Float, atMs: Long, master: Float
    ): Boolean {
        val key = f.absolutePath
        val pcm = if (cache.containsKey(key)) cache[key] else decode(app, f).also { cache[key] = it }
        if (pcm == null || pcm.size < 4) return false
        val start = (atMs.coerceAtLeast(0L) * SR / 1000L).toInt()
        if (start >= frames) return false
        val n = pcm.size / 2
        val g = volume.coerceIn(0f, 1f) * master / 32768f
        val fadeOut = minOf(n / 4, SR / 50)
        var i = 0
        while (i < n && start + i < frames) {
            var k = g
            val left = n - i
            if (fadeOut > 0 && left < fadeOut) k *= left / fadeOut.toFloat()
            mix[(start + i) * 2] += pcm[i * 2] * k
            mix[(start + i) * 2 + 1] += pcm[i * 2 + 1] * k
            i++
        }
        return true
    }

    /** فایلی که برای رویداد شمارهٔ [idx] ترکیب می‌شود: اصلی یا یکی از نمونه‌های اضافه (با دانهٔ ثابت تا خروجی تکرارپذیر باشد). */
    private fun renderFile(app: Context, s: PenSound, seq: HashMap<String, Int>, rnd: Random): File {
        val d = PenSoundStore.dir(app)
        if (s.variants.isEmpty()) return File(d, s.file)
        val names = ArrayList<String>(1 + s.variants.size)
        names.add(s.file)
        names.addAll(s.variants)
        val ok = names.filter { File(d, it).exists() }
        if (ok.size <= 1) return File(d, ok.firstOrNull() ?: s.file)
        val i = if (s.variantOrder) {
            val n = seq[s.penId] ?: 0
            seq[s.penId] = n + 1
            n % ok.size
        } else {
            rnd.nextInt(ok.size)
        }
        return File(d, ok[i])
    }

    /**
     * ترکیب خام همهٔ رویدادها (استریو، شناور، بدون نرمال‌سازی)؛ null یعنی هیچ صدایی برای ترکیب نبود.
     * شامل: صدای اصلی، صدای شروع/پایان ضربه، نمونه‌های اضافه (با تغییر کوچک زیر و بمی) و خوانش متن.
     */
    private fun mixEvents(app: Context, events: List<PenSoundEvent>, total: Long): FloatArray? {
        val master = PenSoundStore.settings(app).volume
        val frames = (total * SR / 1000L).toInt()
        val mix = FloatArray(frames * 2)
        val cache = HashMap<String, ShortArray?>()
        var any = false
        val seq = HashMap<String, Int>()
        val rnd = Random(20240607L)
        val dirF = PenSoundStore.dir(app)

        // صدای زمینه: از اولین حضور آن قلم تا پایان خروجی پیوسته می‌ماند (قلم‌هایی که صدای پیش‌فرض را می‌گیرند یک بار)
        val prepared = ArrayList<PenSoundEvent>()
        val ambientFirst = HashMap<String, Long>()
        for (e in events) {
            // خوانش متن
            val narr = e.narration
            if (narr != null) {
                val nf = TextNarrationStore.file(app, narr)
                if (nf != null && mixClip(app, mix, frames, cache, nf, e.volume, e.startMs, master)) any = true
                continue
            }
            val rs = PenSoundStore.resolve(app, e.penId) ?: continue
            // صدای «گذاشتن» و «برداشتن» قلم برای هر ضربه
            rs.startCue?.let { c ->
                if (mixClip(app, mix, frames, cache, File(dirF, c.file), c.volume, e.startMs, master)) any = true
            }
            rs.endCue?.let { c ->
                if (mixClip(app, mix, frames, cache, File(dirF, c.file), c.volume, e.startMs + e.durationMs, master)) any = true
            }
            if (rs.mode == PenSoundMode.AMBIENT) {
                ambientFirst[rs.penId] = minOf(ambientFirst[rs.penId] ?: Long.MAX_VALUE, e.startMs)
            } else {
                prepared.add(e)
            }
        }
        for ((entryId, st0) in ambientFirst) prepared.add(PenSoundEvent(entryId, st0, total - st0))

        for (e in prepared) {
            val s = PenSoundStore.resolve(app, e.penId) ?: continue
            val f = renderFile(app, s, seq, rnd)
            val jitter = if (s.pitchJitter > 0f) 1.0 + (rnd.nextDouble() * 2.0 - 1.0) * s.pitchJitter else 1.0
            val key = f.absolutePath
            val pcm = if (cache.containsKey(key)) cache[key] else decode(app, f).also { cache[key] = it }
            if (pcm == null || pcm.size < 4) continue

            val startFrame = (e.startMs * SR / 1000L).toInt()
            if (startFrame < 0 || startFrame >= frames) continue
            val srcFrames = pcm.size / 2
            val step = s.rate.toDouble() * jitter
            // مدت/تعداد پخشِ تعیین‌شده توسط کاربر: صدا همان‌قدر (با تکرار) پخش می‌شود، نه به‌اندازهٔ طول ضربه
            val fixed = s.fixedLength
            var lenFrames = (e.durationMs * SR / 1000L).toInt().coerceAtLeast(SR / 20)
            if (fixed) {
                var l = Double.MAX_VALUE
                if (s.repeatCount > 0) l = s.repeatCount * (srcFrames / step)
                if (s.playSeconds > 0f) l = minOf(l, s.playSeconds.toDouble() * SR)
                lenFrames = l.coerceAtMost(frames.toDouble()).toInt().coerceAtLeast(SR / 50)
            }
            val once = s.mode == PenSoundMode.ONCE && !fixed
            val loop = s.mode == PenSoundMode.LOOP || s.mode == PenSoundMode.AMBIENT || fixed
            val endLimit = if (once) frames else minOf(frames, startFrame + lenFrames)
            val reactive = s.speedReactive || s.pressureReactive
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
                if (reactive && (e.speed != null || e.press != null)) {
                    val idx = (rel.toLong() * 1000L / SR / e.stepMs).toInt()
                    val sp = e.speed?.let { it[idx.coerceIn(0, it.size - 1)] } ?: 1200f
                    val pr = e.press?.let { it[idx.coerceIn(0, it.size - 1)] } ?: 1f
                    g *= PenSoundPlayer.levelFor(s, sp, pr)
                }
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
        return if (any) mix else null
    }

    /** نرمال‌سازی (جلوگیری از برش صدا) و نوشتن WAV. */
    private fun finishWav(mix: FloatArray, out: File) {
        var peak = 0f
        for (v in mix) { val a = if (v < 0f) -v else v; if (a > peak) peak = a }
        val k = if (peak > 0.98f) 0.98f / peak else 1f
        val pcmOut = ShortArray(mix.size)
        for (j in mix.indices) pcmOut[j] = (mix[j] * k * 32767f).toInt().coerceIn(-32768, 32767).toShort()
        writeWav(out, pcmOut, SR, 2)
    }

    /** ترک صدا را به‌صورت WAV در [out] می‌نویسد. false یعنی هیچ صدایی برای ترکیب نبود. */
    fun renderTrack(ctx: Context, events: List<PenSoundEvent>, totalMs: Long, out: File): Boolean {
        val app = ctx.applicationContext
        val total = totalMs.coerceIn(200L, MAX_TRACK_MS)
        val mix = mixEvents(app, events, total) ?: return false
        finishWav(mix, out)
        return true
    }

    /**
     * ترک نهایی: صدای قلم‌ها + (اختیاری) موسیقی پس‌زمینه. موسیقی تکرار می‌شود تا کل خروجی را بپوشاند، در آغاز و پایان
     * نرم محو می‌شود و هر وقت صدای قلم یا خوانش پخش می‌شود خودکار کم‌صدا می‌شود (و بعد آرام برمی‌گردد).
     */
    fun renderFinal(ctx: Context, events: List<PenSoundEvent>, totalMs: Long, music: PenMusic?, out: File): Boolean {
        val app = ctx.applicationContext
        val total = totalMs.coerceIn(200L, MAX_TRACK_MS)
        val frames = (total * SR / 1000L).toInt()
        val pen = if (events.isNotEmpty()) mixEvents(app, events, total) else null
        val musicPcm: ShortArray? = if (music != null) {
            val mf = PenSoundStore.musicFile(app, music)
            if (mf.exists()) decode(app, mf) else null
        } else null
        val hasMusic = music != null && musicPcm != null && musicPcm.size >= 4
        if (pen == null && !hasMusic) return false
        val mix = pen ?: FloatArray(frames * 2)
        if (music != null && musicPcm != null && hasMusic) addMusic(mix, musicPcm, frames, music, pen != null)
        finishWav(mix, out)
        return true
    }

    /** موسیقی را با کاهش خودکار بلندی (ducking) روی [mix] می‌افزاید؛ [mix] تا اینجا فقط صدای قلم‌ها و خوانش است. */
    private fun addMusic(mix: FloatArray, music: ShortArray, frames: Int, m: PenMusic, penPresent: Boolean) {
        val srcFrames = music.size / 2
        if (srcFrames <= 0 || frames <= 0) return
        val block = SR / 100                       // بلوک‌های ۱۰ میلی‌ثانیه‌ای
        val nBlocks = frames / block + 2
        val env = FloatArray(nBlocks)
        if (penPresent && m.duck < 0.999f) {
            val attack = 1f - exp(-1f / 3f)        // کم‌شدن سریع (~۳۰ میلی‌ثانیه)
            val release = 1f - exp(-1f / 50f)      // برگشت آرام (~۰٫۵ ثانیه)
            var cur = 0f
            for (b in 0 until nBlocks) {
                val a = b * block
                val e = minOf(frames, a + block)
                var p = 0f
                var i = a
                while (i < e) {
                    val l = abs(mix[i * 2]); val r = abs(mix[i * 2 + 1])
                    val v = if (l > r) l else r
                    if (v > p) p = v
                    i++
                }
                val target = (p / 0.04f).coerceIn(0f, 1f)
                cur += (target - cur) * (if (target > cur) attack else release)
                env[b] = cur
            }
        }
        val fadeIn = minOf(frames / 4, SR * 3 / 10)
        val fadeOut = minOf(frames / 3, SR)
        val vol = m.volume.coerceIn(0f, 1f)
        val duck = m.duck.coerceIn(0f, 1f)
        for (i in 0 until frames) {
            val sf = i % srcFrames
            var g = vol * (1f - (1f - duck) * env[i / block])
            if (i < fadeIn) g *= i / fadeIn.toFloat()
            val left = frames - i
            if (left < fadeOut) g *= left / fadeOut.toFloat()
            mix[i * 2] += music[sf * 2] / 32768f * g
            mix[i * 2 + 1] += music[sf * 2 + 1] / 32768f * g
        }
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
     * صدای قلم‌ها (و اگر [music] داده شود، موسیقی پس‌زمینه) را روی ویدیوی MP4 می‌گذارد (همان فایل بازنویسی می‌شود).
     * صدای قلم‌ها فقط وقتی گذاشته می‌شود که صدا روشن و «صدا در خروجی ویدیو» روشن باشد؛ موسیقی به این تنظیم وابسته نیست.
     * اگر هیچ صدایی برای گذاشتن نباشد false برمی‌گرداند و ویدیو دست‌نخورده می‌ماند.
     */
    fun muxIntoVideo(ctx: Context, video: File, events: List<PenSoundEvent>, totalMs: Long, music: PenMusic? = null): Boolean {
        val app = ctx.applicationContext
        val st = PenSoundStore.settings(app)
        val useEvents = if (st.enabled && st.inVideo) events else emptyList()
        if (!video.exists() || (useEvents.isEmpty() && music == null)) return false
        val stamp = System.nanoTime()
        val wav = File(app.cacheDir, "pen_sound_mix_$stamp.wav")
        val tmp = File(app.cacheDir, "pen_sound_mux_$stamp.mp4")
        return try {
            if (!renderFinal(app, useEvents, totalMs, music, wav)) return false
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
