package com.example.persianfontkeyboard.dictionary

import android.content.Context
import com.example.persianfontkeyboard.AncientScript
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.ScriptConverter
import com.example.persianfontkeyboard.handwriting.WordForms

/** تنظیمات «موتور تبدیل صدا به متن» که در صفحهٔ همین نام عوض می‌شود. */
object SttSettings {
    private const val PREFS = "dictionary_stt"

    /** سختگیری تطبیق صدا: ۰ آسان، ۱ متوسط، ۲ سخت. */
    val STRICT_TITLES = listOf(
        AppLang.t("آسان (نتیجه‌های بیشتر)", "Easy (more results)"),
        AppLang.t("متوسط (پیشنهادی)", "Medium (recommended)"),
        AppLang.t("سخت (فقط نتیجه‌های مطمئن)", "Strict (only confident results)")
    )

    private fun p(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** شناسهٔ زبان گفتار (از [SttLanguages]). */
    fun language(c: Context): String = p(c).getString("lang", "persian") ?: "persian"
    fun setLanguage(c: Context, v: String) = p(c).edit().putString("lang", v).apply()

    /** خط خروجی: "" خودکار، "latin"، "perso_arabic" یا نام یکی از [AncientScript]. */
    fun script(c: Context): String = p(c).getString("script", SttScripts.AUTO) ?: SttScripts.AUTO
    fun setScript(c: Context, v: String) = p(c).edit().putString("script", v).apply()

    /**
     * نوشتن واژهٔ پیداشده «همان‌گونه که هست»: اگر روشن باشد، پس از تشخیص صدا و یافتن واژه در دیکشنری،
     * همان واژه با خط و زبان خودش نوشته می‌شود (مثلاً «مرد» با خط پهلوی کتابی اگر واژه پهلوی است)
     * و خط انتخاب‌شدهٔ بالا برای آن واژه نادیده گرفته می‌شود. جستجو هم میان همهٔ زبان‌های دیکشنری است.
     * متن با فونت پیش‌فرض اپلیکیشن نمایش داده می‌شود.
     */
    fun writeOwnScript(c: Context): Boolean = p(c).getBoolean("own_script", false)
    fun setWriteOwnScript(c: Context, v: Boolean) = p(c).edit().putBoolean("own_script", v).apply()

    /** "" = همهٔ دیکشنری‌ها، وگرنه شناسهٔ یک دیکشنری. */
    fun dictionary(c: Context): String = p(c).getString("dict", "") ?: ""
    fun setDictionary(c: Context, v: String) = p(c).edit().putString("dict", v).apply()

    /** منبع ۱: صدای واژه‌های دیکشنری (ضبط‌شدهٔ کاربر یا دانلودشده). */
    fun useVoices(c: Context): Boolean = p(c).getBoolean("src_voices", true)
    fun setUseVoices(c: Context, v: Boolean) = p(c).edit().putBoolean("src_voices", v).apply()

    /** منبع ۲: تلفظ ماشینی (موتور گفتار) برای واژه‌هایی که صدا ندارند. */
    fun useTts(c: Context): Boolean = p(c).getBoolean("src_tts", true)
    fun setUseTts(c: Context, v: Boolean) = p(c).edit().putBoolean("src_tts", v).apply()

    /** منبع ۳: مدل‌های تشخیص گفتار روی گوشی (Whisper / Vosk). */
    fun useModel(c: Context): Boolean = p(c).getBoolean("src_model", true)
    fun setUseModel(c: Context, v: Boolean) = p(c).edit().putBoolean("src_model", v).apply()

    /** منبع ۴: تشخیص‌دهندهٔ خود گوشی (گفتن دوباره، زنده). */
    fun useSystem(c: Context): Boolean = p(c).getBoolean("src_system", true)
    fun setUseSystem(c: Context, v: Boolean) = p(c).edit().putBoolean("src_system", v).apply()

    /** منبع ۵: هوش مصنوعی روی سرور (نیازمند ورود به حساب و پشتیبانی سرور). */
    fun useAi(c: Context): Boolean = p(c).getBoolean("src_ai", false)
    fun setUseAi(c: Context, v: Boolean) = p(c).edit().putBoolean("src_ai", v).apply()

    /** شناسهٔ مدل انتخابی؛ "" = خودکار. */
    fun modelId(c: Context): String = p(c).getString("model", "") ?: ""
    fun setModelId(c: Context, v: String) = p(c).edit().putString("model", v).apply()

    /**
     * فایل‌های موتور (مدل‌ها و بسته‌های افزوده‌شده) که کاربر انتخاب کرده است.
     * null = همه (خودکار: زبان و بهترین فایل خودش تشخیص داده می‌شود)، وگرنه مجموعهٔ شناسه‌ها.
     * اگر پیش‌تر یک مدل تکی انتخاب شده بود، همان انتخاب حفظ می‌شود.
     */
    fun packSelection(c: Context): Set<String>? {
        val sp = p(c)
        if (sp.contains("pack_sel")) {
            val raw = sp.getString("pack_sel", "*") ?: "*"
            if (raw == "*") return null
            return raw.split('\n').filter { it.isNotBlank() }.toSet().ifEmpty { null }
        }
        val legacy = modelId(c)
        return if (legacy.isBlank()) null else setOf(legacy)
    }
    fun setPackSelection(c: Context, v: Set<String>?) =
        p(c).edit().putString("pack_sel", if (v.isNullOrEmpty()) "*" else v.joinToString("\n")).apply()

    fun strictness(c: Context): Int = p(c).getInt("strict", 1).coerceIn(0, 2)
    fun setStrictness(c: Context, v: Int) = p(c).edit().putInt("strict", v.coerceIn(0, 2)).apply()

    /** حداکثر تعداد واژه برای ساخت تلفظ ماشینی در هر بار تشخیص. */
    fun maxTtsWords(c: Context): Int = p(c).getInt("max_tts", 12).coerceIn(4, 60)
    fun setMaxTtsWords(c: Context, v: Int) = p(c).edit().putInt("max_tts", v.coerceIn(4, 60)).apply()

    /** نمایش پنجرهٔ «بگویید تا بنویسم»؛ خاموش = ضبط بی‌پنجره و نتیجه طبق گزینه‌های «حالت بی‌پنجره». */
    fun showDialog(c: Context): Boolean = p(c).getBoolean("show_dialog", true)
    fun setShowDialog(c: Context, v: Boolean) = p(c).edit().putBoolean("show_dialog", v).apply()

    /** حالت بی‌پنجره: [SttQuietPolicy.ASK] / [SttQuietPolicy.AUTO_IF_SURE] / [SttQuietPolicy.ALWAYS_BEST]. */
    fun quietMode(c: Context): Int = p(c).getInt("quiet_mode", SttQuietPolicy.ASK).coerceIn(0, 2)
    fun setQuietMode(c: Context, v: Int) = p(c).edit().putInt("quiet_mode", v.coerceIn(0, 2)).apply()

    /** کمترین مطابقت (٪) برای نوشتن خودکار بهترین نتیجه. */
    fun quietMinAuto(c: Context): Int = p(c).getInt("quiet_min_auto", 80).coerceIn(0, 100)
    fun setQuietMinAuto(c: Context, v: Int) = p(c).edit().putInt("quiet_min_auto", v.coerceIn(0, 100)).apply()

    /** کمترین مطابقت (٪) برای دیده‌شدن یک گزینه در فهرست. */
    fun quietMinShow(c: Context): Int = p(c).getInt("quiet_min_show", 0).coerceIn(0, 100)
    fun setQuietMinShow(c: Context, v: Int) = p(c).edit().putInt("quiet_min_show", v.coerceIn(0, 100)).apply()

    fun quietMaxOptions(c: Context): Int = p(c).getInt("quiet_max", 5).coerceIn(1, 12)
    fun setQuietMaxOptions(c: Context, v: Int) = p(c).edit().putInt("quiet_max", v.coerceIn(1, 12)).apply()

    /** نمایش درصد مطابقت و منبع کنار هر گزینهٔ فهرست. */
    fun quietMeta(c: Context): Boolean = p(c).getBoolean("quiet_meta", true)
    fun setQuietMeta(c: Context, v: Boolean) = p(c).edit().putBoolean("quiet_meta", v).apply()

    /** پیام کوتاه «گوش می‌دهم / در حال تشخیص» در حالت بی‌پنجره. */
    fun quietToast(c: Context): Boolean = p(c).getBoolean("quiet_toast", true)
    fun setQuietToast(c: Context, v: Boolean) = p(c).edit().putBoolean("quiet_toast", v).apply()

    fun reset(c: Context) = p(c).edit().clear().apply()
}

/** منطق خالصِ «حالت بی‌پنجره»: کدام نتیجه‌ها دیده شوند و کِی بهترین نتیجه خودکار نوشته شود. */
object SttQuietPolicy {
    const val ASK = 0
    const val AUTO_IF_SURE = 1
    const val ALWAYS_BEST = 2

    val MODE_TITLES = listOf(
        AppLang.t("فهرست کوچک برای انتخاب (پیش‌فرض)", "A small list to choose from (default)"),
        AppLang.t("نوشتن خودکار بهترین نتیجه اگر مطابقت کافی بود، وگرنه فهرست", "Write the best result automatically if the match is high enough, otherwise show the list"),
        AppLang.t("همیشه بهترین نتیجه خودکار نوشته شود", "Always write the best result automatically")
    )
    val AUTO_LEVELS = listOf(50, 60, 70, 80, 90, 95)
    val SHOW_LEVELS = listOf(0, 30, 50, 70)
    val MAX_LEVELS = listOf(1, 3, 5, 8)

    /**
     * شمارهٔ نتیجه‌هایی که در فهرست می‌آیند (به ترتیب امتیاز): امتیاز ≥ [minShowPct] و حداکثر [maxN] تا.
     * اگر هیچ‌کدام به حد نرسید، بهترین نتیجه می‌ماند تا کاربر دست‌خالی نماند.
     */
    fun visible(scores: List<Float>, minShowPct: Int, maxN: Int): List<Int> {
        if (scores.isEmpty()) return emptyList()
        val ok = scores.indices.filter { scores[it] * 100f >= minShowPct }.take(maxN.coerceAtLeast(1))
        return ok.ifEmpty { listOf(0) }
    }

    /** آیا بهترین نتیجه بدون پرسیدن نوشته شود؟ */
    fun autoPick(mode: Int, minAutoPct: Int, bestScore: Float): Boolean = when (mode) {
        ALWAYS_BEST -> true
        AUTO_IF_SURE -> bestScore * 100f >= minAutoPct
        else -> false
    }
}

/** یک زبان گفتار: شناسهٔ زبان در فهرست زبان‌های برنامه (یا en) و کد زبان برای موتورهای تشخیص. */
class SttLang(val id: String, val title: String, val recog: String, val catalogId: String)

object SttLanguages {
    /** زبان را خود موتور و متن شنیده‌شده تشخیص می‌دهد. */
    const val AUTO = "auto"

    /** زبان‌های امروزی‌ای که موتورهای تشخیص گفتار (Whisper و…) پشتیبانی می‌کنند. */
    private val RECOG = mapOf(
        "persian" to "fa", "sistani" to "fa", "natanzi" to "fa", "naini" to "fa", "yazdi" to "fa",
        "kermani" to "fa", "semnani" to "fa", "raji" to "fa", "gilaki" to "fa", "mazandarani" to "fa",
        "talysh" to "fa", "tati" to "fa", "luri_bakhtiari" to "fa", "luri_south" to "fa", "laki" to "fa",
        "arabic" to "ar", "khuzestani_arabic" to "ar", "azerbaijani" to "az", "qashqai" to "az",
        "turkmen" to "tk", "armenian" to "hy", "georgian" to "ka", "pashto" to "ps",
        "ancient_hebrew" to "he"
    )

    /** فارسی، انگلیسی، و بعد همهٔ زبان‌های فرهنگ واژگان. */
    fun all(): List<SttLang> {
        val list = ArrayList<SttLang>()
        list.add(SttLang("persian", LanguageCatalog.byId("persian")?.let { LanguageCatalog.nameOf(it) } ?: "فارسی", "fa", "persian"))
        list.add(SttLang("en", AppLang.t("انگلیسی (گفتن معنی انگلیسی)", "English (say the English meaning)"), "en", ""))
        list.add(SttLang(AUTO, AppLang.t("تشخیص خودکار زبان", "Automatic language detection"), "auto", ""))
        for (l in LanguageCatalog.all) {
            if (l.id == "persian") continue
            list.add(SttLang(l.id, LanguageCatalog.nameOf(l), RECOG[l.id] ?: "en", l.id))
        }
        return list
    }

    fun byId(id: String): SttLang = all().firstOrNull { it.id == id } ?: all().first()

    /**
     * برای زبان‌های باستانی مدل تشخیص گفتار وجود ندارد؛ آوانگاری لاتین واژه‌ها با تشخیص انگلیسی بهتر می‌خواند،
     * برای همین کد «en» به کار می‌رود (و مهم‌تر از آن، تطبیق مستقیم با صدای واژه‌های دیکشنری است).
     */
    fun hasOwnRecognizer(id: String): Boolean = RECOG.containsKey(id) || id == "en" || id == AUTO
}

/** خط خروجی و تبدیل متن تشخیص‌داده‌شده به آن. */
object SttScripts {
    const val AUTO = ""
    const val LATIN = "latin"
    const val PERSO_ARABIC = "perso_arabic"

    class Option(val key: String, val title: String)

    fun options(): List<Option> =
        listOf(
            Option(AUTO, AppLang.t("خودکار (همان خط واژه / متن شنیده‌شده)", "Automatic (the word's own script / the heard text)")),
            Option(LATIN, AppLang.t("لاتین (آوانگاری)", "Latin (transcription)")),
            Option(PERSO_ARABIC, AppLang.t("فارسی / عربی", "Persian / Arabic"))
        ) + AncientScript.values().map { Option(it.name, it.title) }

    fun ancient(key: String): AncientScript? = AncientScript.values().firstOrNull { it.name == key }

    fun title(key: String): String = options().firstOrNull { it.key == key }?.title ?: key

    /** نگارش یک واژهٔ دیکشنری به خط خواسته‌شده (از نگارش‌های ثبت‌شدهٔ خود واژه استفاده می‌شود). */
    suspend fun forWord(ctx: Context, w: WordEntity, key: String): String {
        if (key == AUTO) return w.term
        val info = try {
            WordForms.resolve(ctx, w.term, w.script, w.language, w)
        } catch (_: Throwable) {
            null
        }
        return when (key) {
            LATIN -> (info?.latin.orEmpty()).ifBlank { if (WordForms.hasLatin(w.phonetic)) w.phonetic else w.term }
            PERSO_ARABIC -> (info?.arabic.orEmpty()).ifBlank { w.arabicWriting.ifBlank { w.term } }
            else -> {
                val sc = ancient(key) ?: return w.term
                when {
                    w.script == sc.title -> w.term
                    sc == AncientScript.IRANI -> (info?.irani.orEmpty()).ifBlank { w.iranianWriting.ifBlank { w.term } }
                    else -> {
                        val src = (info?.latin.orEmpty()).ifBlank { if (WordForms.hasLatin(w.phonetic)) w.phonetic else w.term }
                        convert(src, sc).ifBlank { w.term }
                    }
                }
            }
        }
    }

    /**
     * نگارش واژه با خط و زبان خودش (بدون تبدیل به خط دیگر).
     * اگر نوع خط واژه یکی از دبیره‌های باستانی (مثل پهلوی کتابی) باشد و خود [WordEntity.term] به آن خط نباشد،
     * از نگارش‌های ثبت‌شدهٔ واژه یا تبدیل آوانگاری به همان خط استفاده می‌شود.
     */
    suspend fun forWordOwn(ctx: Context, w: WordEntity): String {
        val sc = AncientScript.values().firstOrNull { it.title == w.script }
        return if (sc != null) forWord(ctx, w, sc.name).ifBlank { w.term } else w.term
    }

    /** نگارش متنی که فقط «شنیده شده» (در دیکشنری نیست) به خط خواسته‌شده؛ تبدیل بین خط‌های امروزی تقریبی است. */
    fun forText(text: String, key: String): String {
        val t = text.trim()
        if (t.isEmpty() || key == AUTO) return t
        val arabic = WordForms.hasArabicScript(t)
        return when (key) {
            LATIN -> if (arabic) persianToLatin(t) else t
            PERSO_ARABIC -> if (arabic) t else latinToPersian(t)
            else -> {
                val sc = ancient(key) ?: return t
                convert(t, sc).ifBlank { t }
            }
        }
    }

    private fun convert(text: String, sc: AncientScript): String =
        try { ScriptConverter.convert(text, sc) } catch (_: Throwable) { "" }

    // ------------------------------------------------------------------ تبدیل‌های تقریبی

    private val P2L = mapOf(
        'آ' to "ā", 'ب' to "b", 'پ' to "p", 'ت' to "t", 'ث' to "s", 'ج' to "j", 'چ' to "ch", 'ح' to "h",
        'خ' to "kh", 'د' to "d", 'ذ' to "z", 'ر' to "r", 'ز' to "z", 'ژ' to "zh", 'س' to "s", 'ش' to "sh",
        'ص' to "s", 'ض' to "z", 'ط' to "t", 'ظ' to "z", 'ع' to "", 'غ' to "gh", 'ف' to "f", 'ق' to "q",
        'ک' to "k", 'ك' to "k", 'گ' to "g", 'ل' to "l", 'م' to "m", 'ن' to "n", 'ه' to "h", 'ة' to "h",
        'ء' to "", 'ئ' to "", 'ؤ' to "", '\u064E' to "a", '\u0650' to "e", '\u064F' to "o",
        '\u200C' to "-", '،' to ",", '؟' to "?"
    )

    /** فارسی ← لاتین، ساده و تقریبی (آواهای کوتاه در نوشتار فارسی نیامده‌اند، پس در خروجی هم نیستند). */
    fun persianToLatin(text: String): String {
        val sb = StringBuilder()
        var wordStart = true
        var prev = ' '
        for (ch in text) {
            when {
                ch == ' ' || ch == '\n' -> {
                    sb.append(ch)
                    wordStart = true
                }
                ch == 'ا' -> sb.append(if (wordStart) "a" else "ā")
                ch == 'و' -> sb.append(if (wordStart) "v" else "u")
                ch == 'ی' || ch == 'ي' || ch == 'ى' -> sb.append(if (wordStart) "y" else "i")
                ch == '\u0651' -> if (prev != ' ' && sb.isNotEmpty()) sb.append(sb.last())
                ch in '\u064B'..'\u0655' && ch != '\u064E' && ch != '\u0650' && ch != '\u064F' -> Unit
                else -> sb.append(P2L[ch] ?: ch.toString())
            }
            if (ch != ' ' && ch != '\n') wordStart = false
            prev = ch
        }
        return sb.toString().replace(Regex("\\s+"), " ").trim()
    }

    private val L2P = listOf(
        "sh" to "ش", "kh" to "خ", "ch" to "چ", "zh" to "ژ", "gh" to "غ", "th" to "ث", "aa" to "ا", "oo" to "و", "ee" to "ی",
        "ā" to "ا", "ū" to "و", "ī" to "ی", "š" to "ش", "č" to "چ", "ž" to "ژ", "x" to "خ", "θ" to "ث"
    )
    private val L2P_ONE = mapOf(
        'b' to "ب", 'p' to "پ", 't' to "ت", 'j' to "ج", 'h' to "ه", 'd' to "د", 'r' to "ر", 'z' to "ز", 's' to "س",
        'f' to "ف", 'q' to "ق", 'k' to "ک", 'g' to "گ", 'l' to "ل", 'm' to "م", 'n' to "ن", 'v' to "و", 'w' to "و",
        'c' to "ک", 'y' to "ی"
    )

    /** لاتین ← فارسی، تقریبی: فقط اسکلت همخوانی و واکه‌های بلند/آغازین نوشته می‌شود. */
    fun latinToPersian(text: String): String {
        val s = text.lowercase()
        val sb = StringBuilder()
        var i = 0
        var wordStart = true
        while (i < s.length) {
            val ch = s[i]
            if (!ch.isLetter()) {
                sb.append(if (ch == '-') "\u200C" else ch.toString())
                wordStart = true
                i++
                continue
            }
            var done = false
            for ((k, v) in L2P) {
                if (s.startsWith(k, i)) {
                    sb.append(v)
                    i += k.length
                    done = true
                    break
                }
            }
            if (!done) {
                val one = L2P_ONE[ch]
                val atEnd = i + 1 >= s.length || !s[i + 1].isLetter()
                when {
                    one != null -> sb.append(one)
                    ch == 'a' || ch == 'e' || ch == 'i' || ch == 'o' || ch == 'u' -> when {
                        wordStart -> sb.append(if (ch == 'a') "آ" else "ا")
                        atEnd && (ch == 'e' || ch == 'a') -> sb.append("ه")
                        atEnd && ch == 'i' -> sb.append("ی")
                        atEnd && (ch == 'o' || ch == 'u') -> sb.append("و")
                        else -> Unit
                    }
                    else -> sb.append(ch)
                }
                i++
            }
            wordStart = false
        }
        return sb.toString()
    }
}
