package com.example.persianfontkeyboard.translate

import com.example.persianfontkeyboard.AudioFx
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow

/**
 * انتخاب «نزدیک‌ترین افکتِ موجود در موتور گفتار» به صدای بازیگر.
 * هزینه = فاصلهٔ گام (اکتاو) + نیمی از فاصلهٔ مرکز طیف، با پیش‌بینی اثر افکت روی صدای پایهٔ موتور گفتار.
 * اگر «بدون افکت» به‌اندازهٔ کافی نزدیک باشد، همان انتخاب می‌شود.
 */
object CastFxMatcher {

    class Result(val fxId: String, val score: Double, val noneScore: Double)

    private val VOICE_IDS = setOf(
        "man", "woman", "kid", "giant", "pitchup2", "pitchdown2", "bright", "warm", "dark",
        "fullbody", "vocalfocus", "airy", "bassboost", "bassreduce", "crystal", "studio"
    )
    private val TONE = mapOf(
        "bright" to 1.25, "warm" to 0.85, "dark" to 0.62, "fullbody" to 0.85, "vocalfocus" to 1.05,
        "airy" to 1.2, "bassboost" to 0.82, "bassreduce" to 1.1, "crystal" to 1.2, "giant" to 0.8
    )

    private fun lg2(x: Double) = ln(x) / ln(2.0)

    fun isVoiceFx(fx: AudioFx): Boolean = fx.id in VOICE_IDS || (fx.custom && fx.speed in 0.95f..1.05f)

    /** ضریب تغییر مرکز طیف برای افکت‌های رنگ صدا؛ برای افکت‌های ساخت کاربر از روی زنجیرهٔ FFmpeg حدس زده می‌شود. */
    fun toneOf(fx: AudioFx): Double {
        TONE[fx.id]?.let { return it }
        var t = 1.0
        Regex("lowpass=f=(\\d+)").find(fx.ff)?.let { t *= (it.groupValues[1].toDouble() / 5000.0).coerceIn(0.55, 1.0) }
        Regex("highpass=f=(\\d+)").find(fx.ff)?.let { t *= 1.0 + minOf(it.groupValues[1].toDouble(), 600.0) / 3000.0 }
        Regex("treble=g=(-?\\d+(?:\\.\\d+)?)").find(fx.ff)?.let { t *= 1.0 + 0.03 * it.groupValues[1].toDouble() }
        Regex("bass=g=(-?\\d+(?:\\.\\d+)?)").find(fx.ff)?.let { t *= 1.0 - 0.015 * it.groupValues[1].toDouble() }
        return t
    }

    fun pick(target: VoiceProfile, base: VoiceProfile, pool: List<AudioFx>): Result {
        if (target.f0 <= 0f || base.f0 <= 0f) return Result("none", 0.0, 0.0)
        fun cost(ratio: Double, tone: Double): Double {
            val f0 = base.f0 * ratio
            var c = abs(lg2(f0 / target.f0))
            if (target.centroid > 0f && base.centroid > 0f) {
                val cc = base.centroid * ratio.pow(0.8) * tone
                c += 0.5 * abs(lg2(cc / target.centroid))
            }
            return c
        }
        val noneCost = cost(1.0, 1.0)
        var best = "none"
        var bestCost = noneCost - 0.04
        for (fx in pool) {
            if (!isVoiceFx(fx)) continue
            // افکت‌های «شدید» فقط برای صدای واقعاً کودکانه یا واقعاً بم
            if (fx.id == "kid" && target.f0 < 250f) continue
            if (fx.id == "giant" && target.f0 > 90f) continue
            val c = cost(fx.pitch.toDouble(), toneOf(fx)) + 0.02
            if (c < bestCost) { best = fx.id; bestCost = c }
        }
        return Result(best, bestCost, noneCost)
    }
}
