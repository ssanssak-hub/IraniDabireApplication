package com.example.persianfontkeyboard.dictionary.vr

import com.example.persianfontkeyboard.AppLang
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos

/** آب‌وهوای تالار. باران و برف فقط زیر سقف باز (آسمان) دیده می‌شوند؛ زیر سقف چوبی فقط تاریکی و رعد. */
enum class VrWeather(val key: String, val titleFa: String, val titleEn: String) {
    CLEAR("clear", "صاف", "Clear"),
    RAIN("rain", "باران", "Rain"),
    STORM("storm", "طوفان و رعد", "Storm"),
    SNOW("snow", "برف", "Snow"),
    FOG("fog", "مه", "Fog");

    val title: String get() = AppLang.t(titleFa, titleEn)

    fun next(): VrWeather {
        val all = values()
        return all[(ordinal + 1) % all.size]
    }

    companion object {
        fun fromKey(key: String?): VrWeather = values().firstOrNull { it.key == key } ?: CLEAR
    }
}

/** وضعیت محیط در یک لحظه (روشنایی، مه، رنگ آسمان) که رندرر هر فریم می‌خواند. */
class VrEnvState {
    val ambient = FloatArray(3)
    val light = FloatArray(3)
    var gain = 1f
    val fog = FloatArray(3)
    var fogDist = 30f
    val sky = FloatArray(3)
    /** ۰ = روز روشن، ۱ = نیمه‌شب. */
    var night = 0f
    var flash = 0f
}

/** ریاضی خالص چرخهٔ شبانه‌روز، رعد و ذره‌های آب‌وهوا (قابل آزمون). فاز: ۰ = نیمه‌شب، ۰٫۲۵ = سپیده، ۰٫۵ = ظهر، ۰٫۷۵ = غروب. */
object VrEnvMath {
    const val DAY_SECONDS = 240f

    private fun smooth(k: Float): Float { val x = k.coerceIn(0f, 1f); return x * x * (3f - 2f * x) }

    /** ارتفاع خورشید: −۱ (نیمه‌شب) تا +۱ (ظهر). */
    fun elevation(phase: Float): Float = -cos(2.0 * PI * phase).toFloat()

    /** ۰ = شب، ۱ = روز. */
    fun dayK(phase: Float): Float = smooth((elevation(phase) + 0.15f) / 0.5f)

    /** نزدیکی به افق (سپیده/غروب) برای رنگ نارنجی. */
    fun duskK(phase: Float): Float = (1f - abs(elevation(phase)) / 0.35f).coerceIn(0f, 1f)

    /** برق رعد: هر ۹ ثانیه یک برق دوبار. خروجی ۰..۱. */
    fun lightning(t: Float): Float {
        val ph = t % 9f
        return when {
            ph < 0.08f -> 1f - ph / 0.08f
            ph in 0.22f..0.30f -> 0.7f * (1f - (ph - 0.22f) / 0.08f)
            else -> 0f
        }
    }

    fun compute(theme: VrTheme, weather: VrWeather, phase: Float, t: Float, out: VrEnvState) {
        val d = dayK(phase)
        val dusk = duskK(phase)
        val s = if (theme.ceiling == VrCeiling.SKY) 1f else 0.35f
        val ambScale = 1f + s * ((0.35f + 0.95f * d) - 1f)
        val gainScale = 1f + s * ((1.35f - 0.45f * d) - 1f)
        val wDim = when (weather) {
            VrWeather.CLEAR -> 1f
            VrWeather.RAIN -> 0.8f
            VrWeather.STORM -> 0.62f
            VrWeather.SNOW -> 1.05f
            VrWeather.FOG -> 0.9f
        }
        val flash = if (weather == VrWeather.STORM) lightning(t) else 0f
        val fogDayScale = 1f + s * ((0.2f + 0.8f * d) - 1f)
        val fogMix = if (weather == VrWeather.FOG) 0.55f else 0f
        val gray = floatArrayOf(0.62f, 0.64f, 0.68f)
        val nightTint = floatArrayOf(0.25f, 0.32f, 0.55f)
        val duskTint = floatArrayOf(1f, 0.62f, 0.42f)
        for (i in 0..2) {
            out.ambient[i] = (rgbF(theme.ambient, i) * ambScale * wDim + flash * 0.55f).coerceIn(0f, 1.5f)
            out.light[i] = rgbF(theme.lightColor, i)
            val base = rgbF(theme.fog, i) * fogDayScale
            val fogc = gray[i] * (0.25f + 0.75f * d)
            out.fog[i] = (base + (fogc - base) * fogMix + flash * 0.4f).coerceIn(0f, 1f)
            var v = nightTint[i] * (1f - d) + d
            v += (duskTint[i] - v) * dusk * 0.55f
            v *= wDim
            if (weather == VrWeather.STORM) v = v * 0.6f + 0.45f * 0.4f
            out.sky[i] = (v + flash).coerceIn(0f, 1.5f)
        }
        out.gain = theme.lightGain * gainScale
        out.fogDist = theme.fogDist * (if (weather == VrWeather.FOG) 0.45f else 1f)
        out.night = 1f - d
        out.flash = flash
    }

    /** ذره‌های باران/برف: همان قالب [VrParticles] (x, y, z, اندازه، شفافیت). برای باران «اندازه» = طول خط. */
    fun weatherFill(kind: VrWeather, count: Int, t: Float, out: FloatArray) {
        val n = minOf(count, VrParticles.MAX, out.size / VrParticles.FLOATS)
        for (i in 0 until n) {
            val h1 = VrParticles.hash(i, 11); val h2 = VrParticles.hash(i, 12)
            val h3 = VrParticles.hash(i, 13); val h4 = VrParticles.hash(i, 14)
            val x: Float; val y: Float; val z: Float; val size: Float; val alpha: Float
            if (kind == VrWeather.SNOW) {
                val fall = (t * (0.12f + 0.06f * h4) + h3).let { it - kotlin.math.floor(it) }
                y = (VrHallLayout.HEIGHT - 0.1f) - fall * (VrHallLayout.HEIGHT - 0.2f)
                x = (h1 * 2f - 1f) * 7.4f + 0.5f * kotlin.math.sin(t * 0.6f + h2 * 6.2831853f)
                z = (h2 * 2f - 1f) * 13f
                size = 0.07f + 0.05f * h4
                alpha = 0.85f
            } else {
                val fall = (t * (1.6f + 0.8f * h4) + h3).let { it - kotlin.math.floor(it) }
                y = (VrHallLayout.HEIGHT - 0.1f) - fall * (VrHallLayout.HEIGHT - 0.2f)
                x = (h1 * 2f - 1f) * 7.4f
                z = (h2 * 2f - 1f) * 13f
                size = 0.35f
                alpha = 0.5f
            }
            val o = i * VrParticles.FLOATS
            out[o] = x; out[o + 1] = y; out[o + 2] = z; out[o + 3] = size; out[o + 4] = alpha
        }
    }
}
