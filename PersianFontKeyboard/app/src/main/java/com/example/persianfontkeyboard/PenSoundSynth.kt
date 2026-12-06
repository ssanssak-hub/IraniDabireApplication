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
        SPARKLE("درخشش", "Sparkle", PenSoundMode.ONCE)
    }

    private const val SR = 44100

    fun create(ctx: Context, preset: Preset, penId: String, keep: PenSound? = null): PenSound? {
        val pcm = when (preset) {
            Preset.SCRATCH -> scratch()
            Preset.WHOOSH -> whoosh()
            Preset.CHIME -> chime()
            Preset.POP -> pop()
            Preset.SPARKLE -> sparkle()
        }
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
