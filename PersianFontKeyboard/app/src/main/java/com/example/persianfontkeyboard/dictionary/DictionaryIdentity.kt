package com.example.persianfontkeyboard.dictionary

/**
 * زبان و خطِ «واقعی» یک دیکشنری، بر پایهٔ واژه‌های داخل آن.
 *
 * چرا لازم است؟ «دیکشنری شخصی من» و هر دیکشنری که با گزینهٔ «چندزبانه / نامشخص» ساخته شود، در دیتابیس
 * زبان `multi` و خطِ خالی دارد؛ حتی اگر همهٔ واژه‌هایش پهلوی باشند. اگر خروجی، آپلود گیت‌هاب و سندِ
 * Firestore فقط از خودِ دیکشنری بخوانند، همه‌چیز «Multilingual» و بی‌خط ثبت می‌شود.
 *
 * قاعده:
 *  ▪ واژه‌ها فقط یک زبان دارند  → همان زبان (پوشهٔ گیت‌هاب = نام انگلیسی همان زبان)
 *  ▪ واژه‌ها چند زبان دارند      → `multi` (پوشهٔ Multilingual)
 *  ▪ هیچ واژه‌ای زبان ندارد      → زبان ثبت‌شدهٔ خودِ دیکشنری
 *  ▪ خط: اگر خودِ دیکشنری خطِ پیش‌فرض دارد همان؛ وگرنه اگر همهٔ واژه‌ها یک خط دارند همان؛
 *    وگرنه (فقط وقتی زبان یکی است) خطِ پیش‌فرض آن زبان؛ در غیر این صورت خالی.
 */
object DictionaryIdentity {

    const val MULTI = "multi"

    /** شناسهٔ یکتای زبان یک واژه (از شناسه یا متن آزاد)؛ خالی اگر زبان ندارد. */
    private fun canonical(raw: String): String {
        val t = raw.trim()
        if (t.isEmpty()) return ""
        if (t == MULTI) return ""
        return LanguageCatalog.byId(t)?.id ?: LanguageCatalog.find(t)?.id ?: t
    }

    /** زبان مؤثر: شناسهٔ زبان، یا `multi`، یا خالی (نامشخص). */
    fun languageId(d: DictionaryEntity, words: List<WordEntity>): String {
        val langs = LinkedHashSet<String>()
        for (w in words) {
            val c = canonical(w.language)
            if (c.isNotEmpty()) langs.add(c)
        }
        return when {
            langs.size == 1 -> langs.first()
            langs.size > 1 -> MULTI
            else -> d.language.ifBlank { "" }
        }
    }

    /** خط مؤثر (دبیره)؛ خالی اگر قابل‌تشخیص نباشد. */
    fun script(d: DictionaryEntity, words: List<WordEntity>, languageId: String): String {
        d.script.trim().takeIf { it.isNotEmpty() }?.let { return it }
        val scripts = LinkedHashSet<String>()
        for (w in words) w.script.trim().takeIf { it.isNotEmpty() }?.let { scripts.add(it) }
        if (scripts.size == 1) return scripts.first()
        if (scripts.isEmpty() && languageId.isNotEmpty() && languageId != MULTI) {
            LanguageCatalog.byId(languageId)?.script?.takeIf { it.isNotBlank() }?.let { return it }
        }
        return ""
    }

    /** نسخهٔ دیکشنری با زبان و خطِ درست؛ همهٔ نویسنده‌های خروجی (JSON، SQLite، Firestore) از همین می‌خوانند. */
    fun effective(d: DictionaryEntity, words: List<WordEntity>): DictionaryEntity {
        val lang = languageId(d, words)
        return d.copy(language = lang, script = script(d, words, lang))
    }

    /** واژه‌ای که زبان یا خطش خالی است، از دیکشنری (در صورت مشخص‌بودنِ آن) پر می‌شود. */
    fun fillBlanks(w: WordEntity, eff: DictionaryEntity): WordEntity {
        val needLang = w.language.isBlank() && eff.language.isNotBlank() && eff.language != MULTI
        val needScript = w.script.isBlank() && eff.script.isNotBlank()
        if (!needLang && !needScript) return w
        return w.copy(
            language = if (needLang) eff.language else w.language,
            script = if (needScript) eff.script else w.script
        )
    }

    fun fillBlanks(words: List<WordEntity>, eff: DictionaryEntity): List<WordEntity> =
        words.map { fillBlanks(it, eff) }

    /** نام پوشهٔ زبان در گیت‌هاب (انگلیسی و پایدار). */
    fun folder(d: DictionaryEntity, words: List<WordEntity>): String =
        GithubConfig.folderForLanguage(languageId(d, words))

    /** مقدار فیلد language در فایل/سند: «English - فارسی»، یا `multi`، یا خالی. */
    fun label(languageId: String): String =
        if (languageId == MULTI || languageId.isBlank()) languageId else LanguageCatalog.label(languageId)
}
