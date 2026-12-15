package com.example.persianfontkeyboard.dictionary

import android.content.Context
import java.text.Normalizer
import java.util.Locale
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.AudioFx
import com.example.persianfontkeyboard.AudioFxLibrary

/** تنظیمات «موتور گفتار» (تلفظ ماشینی واژه‌ها) که در صفحهٔ «موتور گفتار» عوض می‌شود. */
object SpeechSettings {
    private const val PREFS = "dictionary_speech"

    const val MODE_AUTO = 0
    const val MODE_PHONETIC = 1
    const val MODE_FARSI = 2
    val MODE_TITLES = listOf(
        AppLang.t("خودکار (آوانگاری؛ اگر نبود متن فارسی)", "Automatic (transcription; Persian text if none)"),
        AppLang.t("همیشه آوانگاری لاتین", "Always Latin transcription"),
        AppLang.t("همیشه متن فارسی", "Always Persian text")
    )

    /** زبان‌های ممکن برای خواندن آوانگاری لاتین: (برچسب زبان، عنوان). */
    val READ_LANGS = listOf(
        "en" to AppLang.t("انگلیسی", "English"),
        "de" to AppLang.t("آلمانی (واکه‌های ساده‌تر)", "German (simpler vowels)"),
        "it" to AppLang.t("ایتالیایی (واکه‌های ساده‌تر)", "Italian (simpler vowels)"),
        "es" to AppLang.t("اسپانیایی (واکه‌های ساده‌تر)", "Spanish (simpler vowels)")
    )

    class Plan(
        val text: String,
        val langTag: String,
        val farsi: Boolean,
        /** صدای اختصاصی با پیشوند موتور (`edge:` / `piper:` / `xtts:` / `sys:`)؛ خالی = صدای تنظیمات. */
        val voice: String = "",
        /** افکت اختصاصی؛ null = افکت عمومی، `"none"` = بدون افکت. */
        val fxId: String? = null,
        /** سرعت خواندن؛ ۰ یا منفی = سرعتِ تنظیمات موتور گفتار. */
        val rate: Float = 0f
    ) {
        /** نام صدا بعد از پیشوند موتور؛ null اگر این برنامه صدای آن موتور را عوض نکرده باشد. */
        fun voiceArg(prefix: String): String? =
            if (voice.startsWith(prefix)) voice.removePrefix(prefix).trim().ifBlank { null } else null

        /** سرعت مؤثر: مقدار اختصاصی اگر داده شده، وگرنه سرعت تنظیمات. */
        fun rateOr(fallback: Float): Float = if (rate > 0f) rate else fallback
    }

    /** نوع موتور: موتور گوشی (پیش‌فرض)، Microsoft Edge TTS، Piper یا XTTS (دو تای آخر از راه سرور HTTP). */
    const val BACKEND_SYSTEM = 0
    const val BACKEND_EDGE = 1
    const val BACKEND_PIPER = 2
    const val BACKEND_XTTS = 3
    val BACKEND_TITLES = listOf(
        AppLang.t("موتور گفتار گوشی (پیش‌فرض)", "Phone speech engine (default)"),
        AppLang.t("Microsoft Edge TTS (رایگان، صدای عصبی فارسی؛ نیازمند اینترنت)", "Microsoft Edge TTS (free, Persian neural voices; needs internet)"),
        AppLang.t("Piper (آفلاین روی گوشی و/یا سرور؛ صدای فارسی)", "Piper (offline on the phone and/or server; Persian voice)"),
        AppLang.t("XTTS + ParsVoice (سرور XTTS)", "XTTS + ParsVoice (XTTS server)")
    )

    private fun p(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun engine(c: Context): String = p(c).getString("engine", "") ?: ""
    fun setEngine(c: Context, v: String) = p(c).edit().putString("engine", v).apply()

    fun backend(c: Context): Int = p(c).getInt("backend", BACKEND_SYSTEM).coerceIn(BACKEND_SYSTEM, BACKEND_XTTS)
    fun setBackend(c: Context, v: Int) = p(c).edit().putInt("backend", v).apply()
    fun isNeural(c: Context): Boolean = backend(c) != BACKEND_SYSTEM

    /** صدای فارسی Edge (fa-IR-DilaraNeural یا fa-IR-FaridNeural). */
    fun edgeVoice(c: Context): String = p(c).getString("edge_voice", "fa-IR-DilaraNeural") ?: "fa-IR-DilaraNeural"
    fun setEdgeVoice(c: Context, v: String) = p(c).edit().putString("edge_voice", v).apply()

    /** حالت Piper: خودکار (اول فایل آفلاین روی گوشی، اگر نشد سرور)، فقط آفلاین، یا فقط آنلاین (سرور). */
    const val PIPER_AUTO = 0
    const val PIPER_OFFLINE = 1
    const val PIPER_ONLINE = 2
    val PIPER_MODE_TITLES = listOf(
        AppLang.t("خودکار (اول آفلاین، بعد سرور)", "Automatic (offline first, then server)"),
        AppLang.t("فقط آفلاین (فایل مدل روی گوشی)", "Offline only (model file on the phone)"),
        AppLang.t("فقط آنلاین (سرور Piper)", "Online only (Piper server)")
    )
    fun piperMode(c: Context): Int = p(c).getInt("piper_mode", PIPER_AUTO).coerceIn(PIPER_AUTO, PIPER_ONLINE)
    fun setPiperMode(c: Context, v: Int) = p(c).edit().putInt("piper_mode", v).apply()

    fun piperUrl(c: Context): String = p(c).getString("piper_url", "http://127.0.0.1:5000") ?: ""
    fun setPiperUrl(c: Context, v: String) = p(c).edit().putString("piper_url", v.trim()).apply()
    fun piperVoice(c: Context): String = p(c).getString("piper_voice", "") ?: ""
    fun setPiperVoice(c: Context, v: String) = p(c).edit().putString("piper_voice", v.trim()).apply()

    fun xttsUrl(c: Context): String = p(c).getString("xtts_url", "http://127.0.0.1:8020") ?: ""
    fun setXttsUrl(c: Context, v: String) = p(c).edit().putString("xtts_url", v.trim()).apply()
    fun xttsSpeaker(c: Context): String = p(c).getString("xtts_speaker", "") ?: ""
    fun setXttsSpeaker(c: Context, v: String) = p(c).edit().putString("xtts_speaker", v.trim()).apply()

    /** زبان درخواست XTTS (پیش‌فرض fa؛ اگر سرورتان fa را نمی‌پذیرد مثلاً ar بنویسید). خالی = زبان خودکار برنامهٔ خواندن. */
    fun xttsLang(c: Context): String = p(c).getString("xtts_lang", "") ?: ""
    fun setXttsLang(c: Context, v: String) = p(c).edit().putString("xtts_lang", v.trim()).apply()

    /** شناسهٔ موتور و صدای فعلی برای کلید کش صدا (تا با عوض‌شدن موتور، صدای قدیمی پخش نشود). */
    fun neuralId(c: Context, plan: Plan): String = when (backend(c)) {
        BACKEND_EDGE -> plan.voiceArg("edge:")?.let { "edge:$it" }
            ?: "edge:" + NeuralTts.edgeVoiceFor(edgeVoice(c), plan)
        BACKEND_PIPER -> plan.voiceArg("piper:")?.let { "piper:" + piperMode(c) + "|" + it }
            ?: "piper:" + piperMode(c) + "|" + PiperLocal.cacheId(c) + "|" + piperUrl(c) + "|" + piperVoice(c)
        BACKEND_XTTS -> plan.voiceArg("xtts:")?.let { "xtts:" + xttsUrl(c) + "|" + it + "|" + xttsLang(c) }
            ?: "xtts:" + xttsUrl(c) + "|" + xttsSpeaker(c) + "|" + xttsLang(c)
        else -> plan.voiceArg("sys:")?.let { "sys:$it" } ?: "sys"
    }

    fun mode(c: Context): Int = p(c).getInt("mode", MODE_AUTO)
    fun setMode(c: Context, v: Int) = p(c).edit().putInt("mode", v).apply()

    fun readLang(c: Context): String = p(c).getString("read_lang", "en") ?: "en"
    fun setReadLang(c: Context, v: String) = p(c).edit().putString("read_lang", v).apply()

    fun voiceLatin(c: Context): String = p(c).getString("voice_latin", "") ?: ""
    fun setVoiceLatin(c: Context, v: String) = p(c).edit().putString("voice_latin", v).apply()

    fun voiceFarsi(c: Context): String = p(c).getString("voice_farsi", "") ?: ""
    fun setVoiceFarsi(c: Context, v: String) = p(c).edit().putString("voice_farsi", v).apply()

    /** سرعت خواندن؛ پیش‌فرض کمی آهسته‌تر از عادی تا تلفظ روشن‌تر باشد. */
    fun rate(c: Context): Float = p(c).getFloat("rate", 0.9f)
    fun setRate(c: Context, v: Float) = p(c).edit().putFloat("rate", v).apply()

    fun pitch(c: Context): Float = p(c).getFloat("pitch", 1.0f)
    fun setPitch(c: Context, v: Float) = p(c).edit().putFloat("pitch", v).apply()

    /** شناسهٔ «افکت صدا»ی موتور گفتار (از فهرست مشترک با «تنظیم آهنگ»). */
    fun fxId(c: Context): String = p(c).getString("fx", "none") ?: "none"
    fun setFxId(c: Context, v: String) = p(c).edit().putString("fx", v).apply()

    /** افکت انتخاب‌شده برای موتور گفتار؛ اگر حذف شده باشد «بدون افکت». */
    fun fx(c: Context): AudioFx {
        AudioFxLibrary.attach(c)
        return AudioFxLibrary.byId(fxId(c))
    }

    /** اعمال افکت روی صدای ضبط‌شده / لینک صوتی واژه‌ها (نه فقط تلفظ ماشینی). پیش‌فرض: خاموش. */
    fun fxOnRecorded(c: Context): Boolean = p(c).getBoolean("fx_recorded", false)
    fun setFxOnRecorded(c: Context, v: Boolean) = p(c).edit().putBoolean("fx_recorded", v).apply()

    /** اعمال افکت روی تلفظ ماشینیِ مسیر «تشخیص گفتار» (روی دقت مقایسه اثر می‌گذارد). پیش‌فرض: خاموش. */
    fun fxOnStt(c: Context): Boolean = p(c).getBoolean("fx_stt", false)
    fun setFxOnStt(c: Context, v: Boolean) = p(c).edit().putBoolean("fx_stt", v).apply()

    /** اعمال افکت روی راهنمای صوتی تالار VR. پیش‌فرض: خاموش. */
    fun fxOnVr(c: Context): Boolean = p(c).getBoolean("fx_vr", false)
    fun setFxOnVr(c: Context, v: Boolean) = p(c).edit().putBoolean("fx_vr", v).apply()

    fun smartPrep(c: Context): Boolean = p(c).getBoolean("prep", true)
    fun setSmartPrep(c: Context, v: Boolean) = p(c).edit().putBoolean("prep", v).apply()

    fun autoPlay(c: Context): Boolean = p(c).getBoolean("auto_play", false)
    fun setAutoPlay(c: Context, v: Boolean) = p(c).edit().putBoolean("auto_play", v).apply()

    fun reset(c: Context) = p(c).edit().clear().apply()

    /** برنامهٔ خواندن: چه متنی با چه زبانی به موتور داده شود (null = چیزی برای خواندن نیست). */
    fun plan(c: Context, phonetic: String, farsi: String): Plan? {
        val ph = phonetic.trim()
        val fa = farsi.trim()
        val usePhonetic = when (mode(c)) {
            MODE_PHONETIC -> true
            MODE_FARSI -> fa.isEmpty() && ph.isNotEmpty()
            else -> ph.isNotEmpty()
        }
        if (usePhonetic) {
            if (ph.isEmpty()) return null
            val lang = readLang(c)
            val text = if (smartPrep(c)) PhoneticPrep.forTts(ph, lang) else ph
            return if (text.isBlank()) null else Plan(text, lang, false)
        }
        val t = PhoneticPrep.cleanFarsi(fa)
        return if (t.isBlank()) null else Plan(t, "fa", true)
    }
}

/**
 * آماده‌سازی آوانگاری برای موتور گفتار: نشانه‌هایی مثل ā، š، č و θ برای موتورهای گفتار گوشی ناشناس‌اند و
 * اشتباه خوانده می‌شوند؛ این‌جا به املای ساده‌ای تبدیل می‌شوند که موتور درست‌تر بخواند.
 * (در این حالت x به «kh» تبدیل می‌شود؛ مطابق قرارداد آوانگاری فارسی.)
 */
object PhoneticPrep {

    private fun table(lang: String): Map<Char, String> = when (lang) {
        "de" -> mapOf(
            'ā' to "aa", 'ɑ' to "a", 'ī' to "ie", 'ū' to "uu", 'ē' to "ee", 'ō' to "oo", 'ə' to "e",
            'š' to "sch", 'č' to "tsch", 'ž' to "sch", 'ǰ' to "dsch", 'j' to "dsch",
            'θ' to "th", 'ð' to "d", 'γ' to "g", 'ɣ' to "g", 'x' to "ch"
        )
        "it" -> mapOf(
            'ā' to "a", 'ɑ' to "a", 'ī' to "i", 'ū' to "u", 'ē' to "e", 'ō' to "o", 'ə' to "e",
            'š' to "sci", 'č' to "ci", 'ž' to "gi", 'ǰ' to "gi", 'j' to "gi",
            'θ' to "t", 'ð' to "d", 'γ' to "gh", 'ɣ' to "gh", 'x' to "kh"
        )
        "es" -> mapOf(
            'ā' to "a", 'ɑ' to "a", 'ī' to "i", 'ū' to "u", 'ē' to "e", 'ō' to "o", 'ə' to "e",
            'š' to "ch", 'č' to "ch", 'ž' to "y", 'ǰ' to "y", 'j' to "y",
            'θ' to "z", 'ð' to "d", 'γ' to "g", 'ɣ' to "g", 'x' to "j"
        )
        else -> mapOf(
            'ā' to "aa", 'ɑ' to "aa", 'ī' to "ee", 'ū' to "oo", 'ē' to "ay", 'ō' to "oh", 'ə' to "uh",
            'š' to "sh", 'č' to "ch", 'ž' to "zh", 'ǰ' to "j",
            'θ' to "th", 'ð' to "dh", 'γ' to "gh", 'ɣ' to "gh", 'x' to "kh"
        )
    }

    private val COMMON = mapOf(
        'â' to 'ā', 'î' to 'ī', 'û' to 'ū', 'ê' to 'ē', 'ô' to 'ō',
        'ʃ' to 'š', 'ʒ' to 'ž', 'ɡ' to 'g', 'ʁ' to 'γ', 'ɛ' to 'e', 'ɔ' to 'o', 'ɪ' to 'i', 'ʊ' to 'u', 'ɒ' to 'o'
    )

    private val JUNK = Regex("[/\\[\\]()<>{}*ˈˌʾʿʔʕ'’`ʼ·._‿ʰʷʲ]")
    private val MARKS = Regex("\\p{Mn}+")

    fun forTts(raw: String, lang: String): String {
        var s = Normalizer.normalize(raw.trim(), Normalizer.Form.NFC).lowercase(Locale.ROOT)
        // کشش واکه: aː → aa
        s = s.replace(Regex("([aeiouāīūēōɑə])ː"), "$1$1")
        s = s.replace("ŋ", "ng").replace("ç", "ch")
        s = s.replace("x\u030C", "x").replace("x̌", "x")
        s = s.replace(JUNK, "")
        // خط تیره: میان دو بخش بلند (≥۴ حرف) فاصله، وگرنه چسباندن (a-dam → adam)
        s = s.split(' ').joinToString(" ") { tok ->
            if ('-' !in tok) tok else {
                val parts = tok.split('-').filter { it.isNotEmpty() }
                buildString {
                    for ((i, part) in parts.withIndex()) {
                        if (i > 0 && parts[i - 1].length >= 4 && part.length >= 4) append(' ')
                        append(part)
                    }
                }
            }
        }
        val t = table(lang)
        val sb = StringBuilder(s.length + 8)
        for (ch0 in s) {
            val ch = COMMON[ch0] ?: ch0
            sb.append(t[ch] ?: ch.toString())
        }
        var out = Normalizer.normalize(sb.toString(), Normalizer.Form.NFD).replace(MARKS, "")
        out = out.replace(Regex("\\s+"), " ").trim()
        return out
    }

    fun cleanFarsi(raw: String): String =
        raw.replace(Regex("\\([^)]*\\)"), " ")
            .replace(Regex("[/\\[\\]{}<>*]"), " ")
            .replace('،', ',')
            .replace(Regex("\\s+"), " ").trim()
}
