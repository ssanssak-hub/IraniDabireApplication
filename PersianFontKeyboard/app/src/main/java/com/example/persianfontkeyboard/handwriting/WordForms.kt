package com.example.persianfontkeyboard.handwriting

import android.content.Context
import com.example.persianfontkeyboard.AncientScript
import com.example.persianfontkeyboard.IraniDabireh
import com.example.persianfontkeyboard.ScriptReverse
import com.example.persianfontkeyboard.dictionary.DictionaryRepository
import com.example.persianfontkeyboard.dictionary.LanguageCatalog
import com.example.persianfontkeyboard.dictionary.TextNormalizer
import com.example.persianfontkeyboard.dictionary.WordEntity

/** همهٔ نگارش‌ها و اطلاعاتی که زیر کادر دست‌خط یک واژه نشان داده می‌شود. */
class WordInfo(
    val term: String,
    /** نام خطِ اصلی واژه (مثلاً «پارسی باستان (میخی هخامنشی)»). */
    val scriptTitle: String,
    val ancient: AncientScript?,
    /** نگارش لاتین (با فونت پیش‌فرض گوشی نمایش داده شود). */
    val latin: String,
    /** نگارش عربی/فارسی (با فونت پیش‌فرض گوشی نمایش داده شود). */
    val arabic: String,
    /** نگارش با دبیرهٔ ایرانی (با فونت پیش‌فرض اپلیکیشن نمایش داده شود). */
    val irani: String,
    val languageName: String,
    /** آوانویسی لاتین (با فونت پیش‌فرض گوشی نمایش داده شود). */
    val phoneticLatin: String,
    val dictionaryName: String,
    val farsi: String,
    val english: String,
    val partOfSpeech: String,
    val word: WordEntity?,
    /** واج‌نویسی با خط لاتین (با فونت پیش‌فرض گوشی نمایش داده شود). */
    val phonemic: String = ""
) {
    /** مقدارهای ویرایش‌شدهٔ کاربر را جای مقدارهای خودکار می‌گذارد (مقدار خالی = بدون تغییر). */
    fun withOverrides(o: WordOverrides, phonemicText: String? = null): WordInfo = WordInfo(
        term, scriptTitle, ancient,
        o.latin.ifBlank { latin }, o.arabic.ifBlank { arabic }, o.irani.ifBlank { irani },
        languageName, phoneticLatin, dictionaryName, farsi, english, partOfSpeech, word,
        phonemicText ?: phonemic
    )
}

/** نگارش‌هایی که کاربر دستی تصحیح کرده؛ خالی = همان نگارش خودکار. */
data class WordOverrides(
    val latin: String = "",
    val arabic: String = "",
    val irani: String = ""
)

object WordForms {

    const val SCRIPT_PERSIAN_ARABIC = "فارسی / عربی"
    const val SCRIPT_LATIN = "لاتین"
    const val SCRIPT_OTHER = "سایر"

    /** گزینه‌های «خط واژه» در فرم: دبیره‌های باستانی + سه گزینهٔ عمومی. */
    fun scriptOptions(): List<String> =
        AncientScript.values().map { it.title } + listOf(SCRIPT_PERSIAN_ARABIC, SCRIPT_LATIN, SCRIPT_OTHER)

    fun ancientFor(title: String?): AncientScript? =
        if (title.isNullOrBlank()) null else AncientScript.values().firstOrNull { it.title == title }

    fun hasLatin(s: String?): Boolean {
        if (s.isNullOrEmpty()) return false
        for (ch in s) {
            if ((ch in 'a'..'z') || (ch in 'A'..'Z') || (ch in '\u00C0'..'\u024F') || ch == '\u02BE' || ch == '\u02BF') return true
        }
        return false
    }

    fun hasArabicScript(s: String?): Boolean {
        if (s.isNullOrEmpty()) return false
        for (ch in s) {
            val c = ch.code
            if (c in 0x0600..0x06FF || c in 0x0750..0x077F || c in 0xFB50..0xFDFF || c in 0xFE70..0xFEFF) return true
        }
        return false
    }

    /** شکل نرمال‌شدهٔ واژه؛ کلید پیوند دست‌خط با واژه. */
    fun termKey(term: String): String = TextNormalizer.normalize(term)

    /**
     * اطلاعات واژه را از دیکشنری (اگر واژه آنجا بود) و تبدیل‌های برنامه می‌سازد.
     * [scriptHint] و [languageHint] وقتی به کار می‌آیند که واژه هنوز در دیکشنری نیست.
     */
    suspend fun resolve(
        ctx: Context,
        term: String,
        scriptHint: String,
        languageHint: String,
        wordHint: WordEntity? = null
    ): WordInfo {
        val repo = DictionaryRepository.get(ctx)
        val clean = term.trim()
        val w = wordHint ?: if (clean.isEmpty()) null else runCatching {
            repo.bestMatchForTerm(clean, scriptHint) ?: repo.bestMatchForTerm(clean, "")
        }.getOrNull()

        val scriptTitle = w?.script?.takeIf { it.isNotBlank() } ?: scriptHint
        val ancient = ancientFor(scriptTitle)

        // نگارش لاتین
        var latin = ""
        var arabic = ""
        if (clean.isNotEmpty()) {
            if (ancient != null) {
                val r = runCatching { ScriptReverse.reverse(clean, ancient) }.getOrNull()
                if (r != null) {
                    latin = r.latin
                    arabic = r.persian
                }
            } else {
                if (hasLatin(clean)) latin = clean
                if (hasArabicScript(clean)) arabic = clean
            }
        }
        if (latin.isBlank() && w != null && hasLatin(w.phonetic)) latin = w.phonetic
        // نگارش‌هایی که کاربر در دیکشنری تصحیح کرده بر نگارش خودکار پیشی می‌گیرند
        if (w != null && w.latinWriting.isNotBlank()) latin = w.latinWriting
        if (w != null && w.arabicWriting.isNotBlank()) arabic = w.arabicWriting

        // دبیرهٔ ایرانی: نگارش ثبت‌شده در دیکشنری، وگرنه تبدیل خودکار
        var irani = w?.iranianWriting.orEmpty()
        if (irani.isBlank() && clean.isNotEmpty()) {
            irani = when {
                ancient == AncientScript.IRANI -> clean
                latin.isNotBlank() && !latin.contains('؟') -> runCatching { IraniDabireh.convert(latin) }.getOrDefault("")
                hasArabicScript(clean) -> runCatching { IraniDabireh.convert(clean) }.getOrDefault("")
                hasLatin(clean) -> runCatching { IraniDabireh.convert(clean) }.getOrDefault("")
                else -> ""
            }
        }

        // آوانویسی لاتین
        val phoneticLatin = when {
            w != null && hasLatin(w.phonetic) -> w.phonetic
            latin.isNotBlank() -> latin
            else -> ""
        }

        val langName = when {
            w != null && w.language.isNotBlank() -> LanguageCatalog.displayName(w.language)
            languageHint.isNotBlank() -> LanguageCatalog.displayName(languageHint)
            ancient != null -> LanguageCatalog.displayName(repo.languageIdFor(ancient))
            else -> ""
        }

        val dictName = if (w != null) runCatching { repo.dictionary(w.dictionaryId)?.name.orEmpty() }.getOrDefault("") else ""

        return WordInfo(
            term = clean,
            scriptTitle = scriptTitle,
            ancient = ancient,
            latin = latin,
            arabic = arabic,
            irani = irani,
            languageName = langName,
            phoneticLatin = phoneticLatin,
            dictionaryName = dictName,
            farsi = w?.farsi.orEmpty(),
            english = w?.english.orEmpty(),
            partOfSpeech = w?.partOfSpeech.orEmpty(),
            word = w,
            phonemic = w?.phonemic.orEmpty()
        )
    }
}
