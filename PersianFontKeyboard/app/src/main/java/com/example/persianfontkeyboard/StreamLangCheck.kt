package com.example.persianfontkeyboard

import android.content.Context
import com.example.persianfontkeyboard.translate.LiveTranslateSettings
import com.example.persianfontkeyboard.translate.TranslateLangs

/**
 * هشدار ناسازگاری «مدل تشخیص گفتار» با «زبان گفتار کانال».
 *
 * اگر مدل انتخاب‌شده برای زبانی است که با زبان گفتار تنظیم‌شده نمی‌خواند (مثلاً مدل انگلیسی روی کانال عربی)،
 * زیرنویس خالی یا بی‌ربط می‌شود و کاربر دلیلش را نمی‌فهمد. این شیء فقط حدس می‌زند (از روی نام مدل) و هیچ
 * چیزی را عوض نمی‌کند؛ اگر مطمئن نباشد [Verdict.UNKNOWN] می‌دهد و هشدار نشان داده نمی‌شود.
 *
 * بخش خالص (بدون اندروید) با TvrLangCheckTest آزموده می‌شود.
 */
object StreamLangCheck {

    enum class Verdict { OK, UNKNOWN, MISMATCH }

    class Result(val verdict: Verdict, val modelLangs: Set<String>, val expected: String)

    /** کدهای زبانِ رایج. «id» و «it» عمداً نیستند (در نام مدل‌ها معنای دیگر هم دارند). */
    private val CODES = setOf(
        "fa", "en", "ar", "tr", "ru", "ku", "az", "de", "fr", "es", "pt", "hi", "ur", "zh", "ja", "ko",
        "uk", "nl", "pl", "cs", "he", "iw", "hy", "ka", "tg", "tk", "ps", "sv", "el", "vi", "th", "ca",
        "fi", "hu", "ro", "bg", "sr", "hr", "kk", "uz", "yue", "ckb"
    )

    /** نشانه‌های مدل‌های چندزبانه (برای آن‌ها هشدار نمی‌دهیم). */
    private val MULTI = listOf("whisper", "multi", "sensevoice", "sense-voice", "canary", "http:", "openai")

    fun isMultilingual(modelId: String): Boolean {
        val id = modelId.lowercase()
        return MULTI.any { id.contains(it) }
    }

    /** کدهای زبانی که در نام مدل دیده می‌شود (مثلاً «en-fa.tzf» ← {en, fa}). */
    fun langsFromModelId(modelId: String): Set<String> {
        val out = LinkedHashSet<String>()
        for (t in modelId.lowercase().split(Regex("[^a-z]+"))) if (t in CODES) out.add(t)
        return out
    }

    /** «ar-SA» ← «ar»؛ «auto»/خالی ← ""؛ «prs» (دری) ← «fa». */
    fun normalizeLang(code: String): String {
        val c = code.trim().lowercase().substringBefore('-').substringBefore('_')
        return when (c) {
            "", "auto" -> ""
            "prs" -> "fa"
            else -> c
        }
    }

    fun check(modelId: String, speechLang: String): Result {
        val expected = normalizeLang(speechLang)
        val id = modelId.trim()
        // مدل‌های Vosk زبان را از خودِ مدل می‌گیرند و تنظیم زبان گفتار برایشان نادیده گرفته می‌شود
        if (id.isEmpty() || id.contains("vosk", true)) return Result(Verdict.UNKNOWN, emptySet(), expected)
        if (isMultilingual(id)) return Result(Verdict.OK, emptySet(), expected)
        val langs = langsFromModelId(id)
        if (langs.isEmpty() || expected.isEmpty()) return Result(Verdict.UNKNOWN, langs, expected)
        return Result(if (expected in langs) Verdict.OK else Verdict.MISMATCH, langs, expected)
    }

    fun checkSettings(ctx: Context): Result =
        check(LiveTranslateSettings.modelId(ctx), LiveTranslateSettings.speechLang(ctx))

    private fun names(codes: Set<String>): String = codes.joinToString("، ") { TranslateLangs.nameOf(it) }

    /** متن هشدار برای نمایش به کاربر. */
    fun describe(r: Result): String = AppLang.t(
        "مدل تشخیص گفتار برای «${names(r.modelLangs)}» است ولی زبان گفتار روی «${TranslateLangs.nameOf(r.expected)}» تنظیم شده؛ زیرنویس ممکن است خالی یا اشتباه شود. " +
            "در «مدیریت و دانلود مدل‌ها» مدل همان زبان را انتخاب کنید، یا زبان گفتار را روی «تشخیص خودکار» بگذارید.",
        "The speech model is for ${names(r.modelLangs)} but the speech language is set to ${TranslateLangs.nameOf(r.expected)}; captions may be empty or wrong. " +
            "Pick a model for that language under “Manage and download models”, or set the speech language to Auto-detect."
    )

    /** هشدار برای تنظیمات فعلی، یا null اگر ناسازگاری دیده نشد. */
    fun hint(ctx: Context): String? {
        val r = checkSettings(ctx)
        return if (r.verdict == Verdict.MISMATCH) describe(r) else null
    }
}
