package com.example.persianfontkeyboard

import android.content.Context
import java.io.File
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * چند «صدای آمادهٔ» ساخته‌شده با کد، برای کسی که نمی‌خواهد وویس ضبط کند یا فایل بیاورد.
 * هیچ فایل صوتی داخل اپ نمی‌ماند؛ هنگام انتخاب، یک WAV کوچک ساخته و مثل بقیهٔ صداها ثبت می‌شود.
 */
object PenSoundSynth {

    enum class Preset(val fa: String, val en: String, val mode: PenSoundMode) {
        SCRATCH("خش‌خش قلم", "Pen scratch", PenSoundMode.LOOP),
        WHOOSH("وزش نرم", "Soft whoosh", PenSoundMode.CUT),
        CHIME("زنگوله", "Chime", PenSoundMode.ONCE),
        POP("تق", "Pop", PenSoundMode.ONCE),
        SPARKLE("درخشش", "Sparkle", PenSoundMode.ONCE),
        /** «تق» ملایمِ گذاشتن قلم؛ مناسب صدای شروع ضربه. */
        SOFT_TAP("تق ملایم (شروع)", "Soft tap (start)", PenSoundMode.ONCE),
        /** «تیک» کوتاهِ برداشتن قلم؛ مناسب صدای پایان ضربه. */
        TICK("تیک کوتاه (پایان)", "Short tick (end)", PenSoundMode.ONCE)
    }

    private const val SR = 44100

    private fun pcmOf(preset: Preset): ShortArray = when (preset) {
        Preset.SCRATCH -> scratch()
        Preset.WHOOSH -> whoosh()
        Preset.CHIME -> chime()
        Preset.POP -> pop()
        Preset.SPARKLE -> sparkle()
        Preset.SOFT_TAP -> softTap()
        Preset.TICK -> tick()
    }

    /** صدای آماده را در یک فایل WAV موقت (در کش) می‌سازد؛ فایل را خودِ صدازننده پاک کند. */
    fun renderToTemp(ctx: Context, preset: Preset): File? {
        val tmp = File(ctx.cacheDir, "pen_preset_${System.nanoTime()}.wav")
        return try {
            PenSoundMixer.writeWav(tmp, pcmOf(preset), SR, 1)
            tmp
        } catch (_: Throwable) {
            tmp.delete()
            null
        }
    }

    /** صدای آماده را برای شروع/پایان ضربه یا نمونهٔ اضافهٔ قلم ثبت می‌کند. قلم باید صدای اصلی (یا پیش‌فرض) داشته باشد. */
    fun attachPreset(ctx: Context, preset: Preset, penId: String, slot: PenSoundSlot): Boolean {
        val tmp = renderToTemp(ctx, preset) ?: return false
        return try {
            PenSoundStore.attachFile(ctx, penId, tmp, slot)
        } finally {
            tmp.delete()
        }
    }

    /** ترکیب آمادهٔ «تق ملایم هنگام گذاشتن + خش‌خش هنگام کشیدن + تیک هنگام برداشتن». */
    fun createCombo(ctx: Context, penId: String, keep: PenSound? = null): PenSound? {
        create(ctx, Preset.SCRATCH, penId, keep) ?: return null
        attachPreset(ctx, Preset.SOFT_TAP, penId, PenSoundSlot.START)
        attachPreset(ctx, Preset.TICK, penId, PenSoundSlot.END)
        return PenSoundStore.own(ctx, penId)
    }

    fun create(ctx: Context, preset: Preset, penId: String, keep: PenSound? = null): PenSound? {
        val pcm = pcmOf(preset)
        val tmp = File(ctx.cacheDir, "pen_preset_${System.nanoTime()}.wav")
        return try {
            PenSoundMixer.writeWav(tmp, pcm, SR, 1)
            val label = AppLang.t(preset.fa, preset.en)
            val base = (keep ?: PenSound(penId, "", label, 0L)).copy(mode = preset.mode)
            PenSoundStore.importFile(ctx, penId, tmp, label, base)
        } catch (_: Throwable) {
            null
        } finally {
            tmp.delete()
        }
    }

    private fun toShorts(f: FloatArray, gain: Float): ShortArray =
        ShortArray(f.size) { (f[it] * gain * 32767f).toInt().coerceIn(-32768, 32767).toShort() }

    private fun scratch(): ShortArray {
        val n = SR
        val rnd = Random(11)
        val out = FloatArray(n)
        var lp = 0f
        for (i in 0 until n) {
            val x = rnd.nextFloat() * 2f - 1f
            lp += 0.12f * (x - lp)
            val hp = x - lp
            val t = i / SR.toFloat()
            val env = 0.55f + 0.45f * sin(2.0 * PI * 7.0 * t).toFloat()
            out[i] = hp * env
        }
        return toShorts(out, 0.35f)
    }

    private fun whoosh(): ShortArray {
        val n = (SR * 1.2f).toInt()
        val rnd = Random(5)
        val out = FloatArray(n)
        var lp = 0f
        for (i in 0 until n) {
            val x = rnd.nextFloat() * 2f - 1f
            lp += 0.03f * (x - lp)
            val p = i / n.toFloat()
            val env = sin(PI * p).toFloat().let { it * it }
            out[i] = lp * env * 6f
        }
        return toShorts(out, 0.6f)
    }

    private fun chime(): ShortArray {
        val n = (SR * 1.6f).toInt()
        val out = FloatArray(n)
        val freqs = floatArrayOf(784f, 1175f, 1568f)
        val amps = floatArrayOf(0.5f, 0.3f, 0.2f)
        for (i in 0 until n) {
            val t = i / SR.toFloat()
            var v = 0f
            for (k in freqs.indices) v += amps[k] * sin(2.0 * PI * freqs[k] * t).toFloat()
            val attack = (t / 0.005f).coerceAtMost(1f)
            out[i] = v * attack * exp(-3.2f * t)
        }
        return toShorts(out, 0.8f)
    }

    private fun pop(): ShortArray {
        val n = (SR * 0.2f).toInt()
        val out = FloatArray(n)
        var phase = 0.0
        for (i in 0 until n) {
            val t = i / SR.toFloat()
            val f = 180.0 + 520.0 * exp(-40.0 * t)
            phase += 2.0 * PI * f / SR
            out[i] = sin(phase).toFloat() * exp(-22f * t)
        }
        return toShorts(out, 0.9f)
    }

    private fun softTap(): ShortArray {
        val n = (SR * 0.11f).toInt()
        val rnd = Random(31)
        val out = FloatArray(n)
        var phase = 0.0
        var lp = 0f
        for (i in 0 until n) {
            val t = i / SR.toFloat()
            val f = 95.0 + 160.0 * exp(-55.0 * t)
            phase += 2.0 * PI * f / SR
            val body = sin(phase).toFloat() * exp(-38f * t)
            // کمی صدای نرمِ تماس نوک قلم با صفحه
            lp += 0.25f * ((rnd.nextFloat() * 2f - 1f) - lp)
            val touch = lp * exp(-120f * t) * 0.25f
            val attack = (t / 0.002f).coerceAtMost(1f)
            out[i] = (body + touch) * attack
        }
        return toShorts(out, 0.6f)
    }

    private fun tick(): ShortArray {
        val n = (SR * 0.06f).toInt()
        val rnd = Random(33)
        val out = FloatArray(n)
        var prev = 0f
        for (i in 0 until n) {
            val t = i / SR.toFloat()
            val click = sin(2.0 * PI * 3100.0 * t).toFloat() * exp(-260f * t)
            val x = rnd.nextFloat() * 2f - 1f
            val hp = x - prev          // نویز بالاگذر برای «تیکِ» روشن
            prev = x
            out[i] = click * 0.7f + hp * exp(-420f * t) * 0.25f
        }
        return toShorts(out, 0.5f)
    }

    private fun sparkle(): ShortArray {
        val n = (SR * 1.3f).toInt()
        val rnd = Random(21)
        val out = FloatArray(n)
        repeat(10) {
            val start = rnd.nextInt(0, n - SR / 8)
            val freq = 2000f + rnd.nextFloat() * 3000f
            val amp = 0.4f + rnd.nextFloat() * 0.5f
            val len = SR / 12
            for (j in 0 until len) {
                val t = j / SR.toFloat()
                out[start + j] += amp * sin(2.0 * PI * freq * t).toFloat() * exp(-35f * t)
            }
        }
        return toShorts(out, 0.55f)
    }
}
