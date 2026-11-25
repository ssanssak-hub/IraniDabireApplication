package com.example.persianfontkeyboard.dictionary.vr

import com.example.persianfontkeyboard.AppLang
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * آب‌وهوای تالار. باران و برف فقط زیر سقف باز (آسمان) دیده می‌شوند؛ زیر سقف چوبی فقط تاریکی و رعد.
 * باد و طوفان شن از درگاه و میان ستون‌ها وارد تالار می‌شوند و در همهٔ تم‌ها دیده می‌شوند.
 */
enum class VrWeather(val key: String, val titleFa: String, val titleEn: String) {
    CLEAR("clear", "صاف", "Clear"),
    RAIN("rain", "باران", "Rain"),
    STORM("storm", "طوفان و رعد", "Storm"),
    THUNDER("thunder", "رعد و برق", "Thunder & lightning"),
    SNOW("snow", "برف", "Snow"),
    FOG("fog", "مه", "Fog"),
    WIND("wind", "بادی", "Windy"),
    SANDSTORM("sandstorm", "طوفان شن", "Sandstorm");

    /** آب‌وهوایی که بادش را در تصویر و صدا نشان می‌دهیم. */
    val windy: Boolean get() = this == WIND || this == SANDSTORM || this == STORM || this == THUNDER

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
    /** رعد و برق: شناسهٔ برق جاری (برای شکل صاعقه؛ −۱ = برقی نیست) و قدرتش (۰٫۳۵ دور .. ۱ نزدیک). */
    var strikeSeed = -1
    var strikeStrength = 0f
    /** شدت تندباد در این لحظه: ۰..۱ (برای شعله‌ها، ذره‌ها و صدا). */
    var gust = 0f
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

    /**
     * تندباد: دو موج آرام که روی هم می‌افتند و گاهی اوج می‌گیرند. خروجی ۰..۱.
     * رندرر (شعله‌ها و ذره‌ها) و موتور صدا هر دو همین تابع را با یک ساعت می‌خوانند تا باد و صدایش هم‌زمان باشند.
     */
    fun gust(t: Float): Float {
        val a = 0.5f + 0.5f * sin(t * 0.9f)
        val b = 0.5f + 0.5f * sin(t * 0.37f + 1.3f)
        val k = (0.45f * a + 0.55f * b).coerceIn(0f, 1f)
        return k * k * (3f - 2f * k)
    }

    /** برق رعد: هر ۹ ثانیه یک برق دوبار. خروجی ۰..۱. */
    fun lightning(t: Float): Float {
        val ph = t % 9f
        return when {
            ph < 0.08f -> 1f - ph / 0.08f
            ph in 0.22f..0.30f -> 0.7f * (1f - (ph - 0.22f) / 0.08f)
            else -> 0f
        }
    }

    // ───────── رعد و برق (آب‌وهوای «رعد و برق»): برق‌های تصادفی، تکی یا دوتایی/سه‌تایی ─────────

    /** طول هر بازه: در هر بازه شاید یک برق (با چند فلاش) بزند. */
    private const val STRIKE_SLOT = 4.5f
    private const val FLASH_LEN = 0.11f

    private fun slotOf(t: Float): Int = kotlin.math.floor(t / STRIKE_SLOT).toInt()

    /** زمان اولین فلاش برق این بازه، یا −۱ اگر در این بازه برقی نیست. [density] تراکم (۱ = معمولی). */
    fun strikeStart(slot: Int, density: Float): Float {
        val p = (0.6f * density).coerceIn(0.05f, 0.95f)
        return if (VrParticles.hash(slot, 31) < p) slot * STRIKE_SLOT + 0.2f + 3.2f * VrParticles.hash(slot, 32) else -1f
    }

    /** قدرت برق: ۰٫۳۵ (دور) .. ۱ (نزدیک). */
    fun strikeStrength(slot: Int): Float = 0.35f + 0.65f * VrParticles.hash(slot, 33)

    private fun strikeFlashes(slot: Int): Int = 1 + (VrParticles.hash(slot, 34) * 3f).toInt().coerceAtMost(2)

    /** درخشش برق در لحظهٔ [t]: ۰..۱. */
    fun strikeFlash(t: Float, density: Float = 1f): Float {
        var best = 0f
        val s = slotOf(t)
        for (k in s - 1..s) {
            val st = strikeStart(k, density)
            if (st < 0f) continue
            val strength = strikeStrength(k)
            var tt = st
            for (j in 0 until strikeFlashes(k)) {
                val dt = t - tt
                if (dt in 0f..FLASH_LEN) {
                    val v = (1f - dt / FLASH_LEN) * (if (j == 0) 1f else 0.75f) * (0.6f + 0.4f * strength)
                    if (v > best) best = v
                }
                tt += FLASH_LEN + 0.14f * VrParticles.hash(k, 40 + j)
            }
        }
        return best
    }

    /** برقی که تا ۱٫۲ ثانیه پیش شروع شده: شناسهٔ بازه یا −۱. */
    fun activeStrike(t: Float, density: Float = 1f): Int {
        val s = slotOf(t)
        for (k in s downTo s - 1) {
            val st = strikeStart(k, density)
            if (st >= 0f && t >= st && t - st < 1.2f) return k
        }
        return -1
    }

    fun compute(theme: VrTheme, weather: VrWeather, phase: Float, t: Float, out: VrEnvState) {
        val d = dayK(phase)
        val dusk = duskK(phase)
        val s = when {
            theme.ceiling == VrCeiling.SKY -> 1f
            theme == VrTheme.PERSEPOLIS -> 0.8f      // نور از میان ستون‌ها: روز و شب و غروب پیداست
            else -> 0.35f
        }
        val ambScale = 1f + s * ((0.35f + 0.95f * d) - 1f)
        val gainScale = 1f + s * ((1.35f - 0.45f * d) - 1f)
        val wDim = when (weather) {
            VrWeather.CLEAR -> 1f
            VrWeather.RAIN -> 0.8f
            VrWeather.STORM -> 0.62f
            VrWeather.THUNDER -> 0.55f
            VrWeather.SNOW -> 1.05f
            VrWeather.FOG -> 0.9f
            VrWeather.WIND -> 0.95f
            VrWeather.SANDSTORM -> 0.6f
        }
        val flash = when (weather) {
            VrWeather.STORM -> lightning(t)
            VrWeather.THUNDER -> strikeFlash(t, 1.3f)
            else -> 0f
        }
        val strike = if (weather == VrWeather.THUNDER) activeStrike(t, 1.3f) else -1
        out.strikeSeed = strike
        out.strikeStrength = if (strike >= 0) strikeStrength(strike) else 0f
        val fogDayScale = 1f + s * ((0.2f + 0.8f * d) - 1f)
        val fogMix = if (weather == VrWeather.FOG) 0.55f else 0f
        val sandMix = if (weather == VrWeather.SANDSTORM) 0.6f else 0f
        val sand = floatArrayOf(0.80f, 0.62f, 0.38f)
        val gray = floatArrayOf(0.62f, 0.64f, 0.68f)
        val nightTint = floatArrayOf(0.25f, 0.32f, 0.55f)
        val duskTint = floatArrayOf(1f, 0.62f, 0.42f)
        for (i in 0..2) {
            out.ambient[i] = (rgbF(theme.ambient, i) * ambScale * wDim + flash * 0.55f).coerceIn(0f, 1.5f)
            var lc = rgbF(theme.lightColor, i)
            if (theme == VrTheme.PERSEPOLIS) lc += (duskTint[i] - lc) * dusk * 0.55f + (nightTint[i] - lc) * (1f - d) * 0.25f
            out.light[i] = lc
            val base = rgbF(theme.fog, i) * fogDayScale
            val fogc = gray[i] * (0.25f + 0.75f * d)
            var fogv = base + (fogc - base) * fogMix
            fogv += (sand[i] * (0.3f + 0.7f * d) - fogv) * sandMix
            out.fog[i] = (fogv + flash * 0.4f).coerceIn(0f, 1f)
            var v = nightTint[i] * (1f - d) + d
            v += (duskTint[i] - v) * dusk * 0.55f
            v *= wDim
            if (weather == VrWeather.STORM || weather == VrWeather.THUNDER) v = v * 0.6f + 0.45f * 0.4f
            if (weather == VrWeather.SANDSTORM) v = v * 0.5f + sand[i] * 0.5f * (0.4f + 0.6f * d)
            out.sky[i] = (v + flash).coerceIn(0f, 1.5f)
        }
        out.gain = theme.lightGain * gainScale
        out.fogDist = theme.fogDist * when (weather) {
            VrWeather.FOG -> 0.45f
            VrWeather.SANDSTORM -> 0.4f
            else -> 1f
        }
        out.night = 1f - d
        out.flash = flash
        val g = gust(t)
        out.gust = when (weather) {
            VrWeather.WIND -> 0.35f + 0.65f * g
            VrWeather.SANDSTORM -> 0.5f + 0.5f * g
            VrWeather.STORM -> 0.25f + 0.55f * g
            VrWeather.THUNDER -> 0.2f + 0.45f * g
            else -> 0f
        }
    }

    /** ذره‌های باران/برف: همان قالب [VrParticles] (x, y, z, اندازه، شفافیت). برای باران «اندازه» = طول خط. */
    fun weatherFill(kind: VrWeather, count: Int, t: Float, out: FloatArray) {
        val n = minOf(count, VrParticles.MAX, out.size / VrParticles.FLOATS)
        for (i in 0 until n) {
            val h1 = VrParticles.hash(i, 11); val h2 = VrParticles.hash(i, 12)
            val h3 = VrParticles.hash(i, 13); val h4 = VrParticles.hash(i, 14)
            val x: Float; val y: Float; val z: Float; val size: Float; val alpha: Float
            if (kind == VrWeather.WIND || kind == VrWeather.SANDSTORM) {
                // باد از چپ به راست می‌وزد: هر ذره هر چند ثانیه یک بار از دیوار چپ تا دیوار راست می‌رود
                val sand = kind == VrWeather.SANDSTORM
                val speed = (if (sand) 7f else 4.5f) * (0.6f + 0.8f * h4)
                val span = 14.8f
                val run = (h1 * span + t * speed) % span
                x = -7.4f + run
                y = 0.25f + h2 * (if (sand) 3.4f else 4.6f) + 0.18f * sin(t * 1.7f + h3 * 6.2831853f)
                z = (h3 * 2f - 1f) * 13f
                size = if (sand) 0.05f + 0.05f * h4 else 0.12f + 0.1f * h4
                val g = gust(t)
                val edge = minOf(1f, run / 1.2f, (span - run) / 1.2f).coerceAtLeast(0f)
                alpha = ((if (sand) 0.4f else 0.22f) + 0.4f * g) * edge
            } else if (kind == VrWeather.SNOW) {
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
