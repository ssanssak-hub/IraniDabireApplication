package com.example.persianfontkeyboard.translate

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.example.persianfontkeyboard.AudioFxLibrary
import com.example.persianfontkeyboard.dictionary.AudioHelper
import com.example.persianfontkeyboard.dictionary.SpeechSettings
import java.io.File

/**
 * صدای مرد/زن هر موتور گفتار و انتخاب خودکار افکت بر پایهٔ «نمایهٔ اندازه‌گیری‌شدهٔ» همان صدا.
 */
object CastVoices {
    // (مرد، زن) برای هر زبان در Microsoft Edge TTS
    private val EDGE = mapOf(
        "fa" to ("fa-IR-FaridNeural" to "fa-IR-DilaraNeural"),
        "en" to ("en-US-GuyNeural" to "en-US-AriaNeural"),
        "de" to ("de-DE-ConradNeural" to "de-DE-KatjaNeural"),
        "fr" to ("fr-FR-HenriNeural" to "fr-FR-DeniseNeural"),
        "es" to ("es-ES-AlvaroNeural" to "es-ES-ElviraNeural"),
        "it" to ("it-IT-DiegoNeural" to "it-IT-ElsaNeural"),
        "ru" to ("ru-RU-DmitryNeural" to "ru-RU-SvetlanaNeural"),
        "tr" to ("tr-TR-AhmetNeural" to "tr-TR-EmelNeural"),
        "ar" to ("ar-SA-HamedNeural" to "ar-SA-ZariyahNeural"),
        "zh" to ("zh-CN-YunxiNeural" to "zh-CN-XiaoxiaoNeural"),
        "ja" to ("ja-JP-KeitaNeural" to "ja-JP-NanamiNeural"),
        "ko" to ("ko-KR-InJoonNeural" to "ko-KR-SunHiNeural"),
        "hi" to ("hi-IN-MadhurNeural" to "hi-IN-SwaraNeural"),
        "pt" to ("pt-BR-AntonioNeural" to "pt-BR-FranciscaNeural"),
        "ur" to ("ur-PK-AsadNeural" to "ur-PK-UzmaNeural"),
        "nl" to ("nl-NL-MaartenNeural" to "nl-NL-ColetteNeural"),
        "pl" to ("pl-PL-MarekNeural" to "pl-PL-ZofiaNeural"),
        "uk" to ("uk-UA-OstapNeural" to "uk-UA-PolinaNeural")
    )

    private const val SAMPLE_FA = "سلام، امروز هوا خیلی خوب است و من می‌خواهم کمی قدم بزنم."
    private const val SAMPLE_EN = "Hello, the weather is really nice today and I would like to take a short walk."

    fun edgeVoice(lang: String, gender: Int): String? {
        val p = EDGE[lang.substringBefore('-').lowercase()] ?: return null
        return if (gender == CastGender.FEMALE) p.second else p.first
    }

    /** (نام صدا، عنوان) برای فهرست انتخاب در پنل. */
    fun edgeChoices(lang: String): List<Pair<String, String>> {
        val p = EDGE[lang.substringBefore('-').lowercase()] ?: return emptyList()
        return listOf(p.first to "👨 " + p.first, p.second to "👩 " + p.second)
    }

    fun prefixFor(backend: Int): String = when (backend) {
        SpeechSettings.BACKEND_EDGE -> "edge:"
        SpeechSettings.BACKEND_PIPER -> "piper:"
        SpeechSettings.BACKEND_XTTS -> "xtts:"
        else -> "sys:"
    }

    private fun prefs(c: Context) = CastSettings.prefs(c)

    /** نام صدای پیش‌فرض مرد/زن برای Piper، XTTS و موتور گوشی (در پنل تنظیم می‌شود). */
    fun setDefaultVoice(c: Context, gender: Int, lang: String, name: String) =
        prefs(c).edit().putString("voice_${SpeechSettings.backend(c)}_${gender}_$lang", name.trim()).apply()

    fun defaultVoice(c: Context, gender: Int, lang: String): String =
        prefs(c).getString("voice_${SpeechSettings.backend(c)}_${gender}_$lang", "") ?: ""

    /** صدای موتور برای این گوینده؛ با پیشوند موتور (خالی = صدای تنظیمات). */
    fun voiceFor(c: Context, m: CastMember?, lang: String, gender: Int): String {
        val pre = prefixFor(SpeechSettings.backend(c))
        if (m != null && m.voice.startsWith(pre)) return m.voice
        if (gender == CastGender.UNKNOWN) return ""
        return when (SpeechSettings.backend(c)) {
            SpeechSettings.BACKEND_EDGE -> edgeVoice(lang, gender)?.let { "edge:$it" } ?: ""
            else -> defaultVoice(c, gender, lang).let { if (it.isBlank()) "" else pre + it }
        }
    }

    private fun baseKey(c: Context, voice: String, lang: String): String {
        val b = SpeechSettings.backend(c)
        val extra = if (b == SpeechSettings.BACKEND_SYSTEM) SpeechSettings.engine(c) + SpeechSettings.voiceFarsi(c) + SpeechSettings.voiceLatin(c) else ""
        return "base_$b|${voice.ifBlank { "default" }}|$lang|${SpeechSettings.pitch(c)}|$extra"
    }

    private fun nominal(gender: Int) =
        if (gender == CastGender.MALE) VoiceProfile(120f, 1500f, 0.3f, 99, 5f) else VoiceProfile(205f, 1900f, 0.35f, 99, 5f)

    /** نمایهٔ اندازه‌گیری‌شدهٔ صدای پایهٔ موتور (اگر هنوز اندازه نگرفته‌ایم، مقدار اسمی). */
    fun baseProfile(c: Context, voice: String, lang: String, gender: Int): VoiceProfile {
        val raw = prefs(c).getString(baseKey(c, voice, lang), null)
        if (raw != null) {
            val p = raw.split(';')
            if (p.size == 3) return VoiceProfile(p[0].toFloat(), p[1].toFloat(), p[2].toFloat(), 99, 5f)
        }
        return nominal(gender)
    }

    private fun hasMeasure(c: Context, voice: String, lang: String) = prefs(c).contains(baseKey(c, voice, lang))

    /** افکت نهایی گوینده (شناسهٔ افکت). */
    fun fxFor(c: Context, m: CastMember, voice: String, lang: String, gender: Int): String = when (m.fx) {
        CastFx.NONE -> "none"
        CastFx.AUTO -> if (!CastSettings.autoFx(c)) "none" else (m.autoFx ?: run {
            AudioFxLibrary.attach(c)
            val r = CastFxMatcher.pick(m.profile(), baseProfile(c, voice, lang, gender), AudioFxLibrary.all)
            m.autoFx = r.fxId
            r.fxId
        })
        else -> m.fx
    }

    class Req(val voice: String, val lang: String)

    /** هر صدای پایه یک‌بار با جملهٔ نمونه ساخته و گام واقعی‌اش اندازه گرفته می‌شود. */
    fun calibrate(c: Context, requests: List<Req>, done: () -> Unit) {
        val app = c.applicationContext
        val pending = requests.distinctBy { it.voice + "|" + it.lang }.filter { !hasMeasure(app, it.voice, it.lang) }
        if (pending.isEmpty()) { done(); return }
        val helper = AudioHelper(app)
        val main = Handler(Looper.getMainLooper())
        fun next(i: Int) {
            if (i >= pending.size) {
                try { helper.release() } catch (_: Throwable) { }
                done()
                return
            }
            val r = pending[i]
            val out = File(app.cacheDir, "cast_cal_${System.nanoTime()}.wav")
            val plan = SpeechSettings.Plan(if (r.lang == "fa") SAMPLE_FA else SAMPLE_EN, r.lang, r.lang == "fa", r.voice, "none")
            helper.synthesizeToFile(plan, out, false) { ok, _ ->
                if (!ok) { out.delete(); next(i + 1); return@synthesizeToFile }
                Thread {
                    val p = CastWav.profileOf(out)
                    out.delete()
                    if (p != null && p.usable) {
                        prefs(app).edit().putString(baseKey(app, r.voice, r.lang), "${p.f0};${p.centroid};${p.tilt}").apply()
                    }
                    main.post { next(i + 1) }
                }.start()
            }
        }
        next(0)
    }

    fun calibrateAll(c: Context, roster: CastRoster, lang: String, done: () -> Unit) {
        val planner = CastPlanner(c)
        val reqs = roster.snapshot().map { Req(planner.voiceOf(it, lang), lang) }
        calibrate(c, reqs) {
            roster.snapshot().forEach { it.autoFx = null }
            done()
        }
    }
}

/** ساخت «Plan»ی خواندن هر جمله با صدا و افکت گویندهٔ آن. */
class CastPlanner(ctx: Context) {
    private val app = ctx.applicationContext
    private var lastMember: CastMember? = null

    private fun genderOf(m: CastMember): Int {
        if (m.gender != CastGender.UNKNOWN) return m.gender
        return when (CastSettings.unknownPolicy(app)) {
            CastSettings.UNKNOWN_FEMALE -> CastGender.FEMALE
            CastSettings.UNKNOWN_MALE -> CastGender.MALE
            else -> CastGender.UNKNOWN
        }
    }

    fun voiceOf(m: CastMember, lang: String): String = CastVoices.voiceFor(app, m, lang, genderOf(m))

    fun plan(text: String, lang: String, member: CastMember?): SpeechSettings.Plan {
        val farsi = lang == "fa"
        if (!CastSettings.enabled(app)) return SpeechSettings.Plan(text, lang, farsi)
        var eff = member
        if (eff == null && CastSettings.unknownPolicy(app) == CastSettings.UNKNOWN_PREVIOUS) eff = lastMember
        if (eff == null) {
            val g = when (CastSettings.unknownPolicy(app)) {
                CastSettings.UNKNOWN_FEMALE -> CastGender.FEMALE
                CastSettings.UNKNOWN_MALE -> CastGender.MALE
                else -> CastGender.UNKNOWN
            }
            if (g == CastGender.UNKNOWN) return SpeechSettings.Plan(text, lang, farsi)
            return SpeechSettings.Plan(text, lang, farsi, CastVoices.voiceFor(app, null, lang, g), "none")
        }
        lastMember = eff
        val g = genderOf(eff)
        val voice = CastVoices.voiceFor(app, eff, lang, g)
        val fx = CastVoices.fxFor(app, eff, voice, lang, if (g == CastGender.UNKNOWN) CastGender.FEMALE else g)
        return SpeechSettings.Plan(text, lang, farsi, voice, fx)
    }
}
