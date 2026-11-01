package com.example.persianfontkeyboard.dictionary

import java.text.Normalizer

/**
 * نرمال‌سازی متن برای جستجو: یکسان‌سازی ی/ک عربی و فارسی، حذف اعراب و نشانه‌های
 * ترکیبی (مثلاً ā → a و š → s)، تبدیل ارقام فارسی/عربی، حروف کوچک و فاصلهٔ یکنواخت.
 * ورودی جستجو و داده‌های ذخیره‌شده با همین تابع نرمال می‌شوند، پس همیشه با هم می‌خوانند.
 */
object TextNormalizer {

    private val SPLIT = Regex("[\\s،,;؛/()\\[\\]:.!?؟\"'«»]+")

    fun normalize(input: String?): String {
        if (input.isNullOrBlank()) return ""
        val decomposed = Normalizer.normalize(input, Normalizer.Form.NFD)
        val sb = StringBuilder(decomposed.length)
        for (ch in decomposed) {
            if (Character.getType(ch) == Character.NON_SPACING_MARK.toInt()) continue
            when (ch) {
                'ي', 'ى' -> sb.append('ی')
                'ك' -> sb.append('ک')
                'ة' -> sb.append('ه')
                'ـ', '\u200D' -> Unit
                '\u200C' -> sb.append(' ')
                'θ' -> sb.append("th")
                'ɑ' -> sb.append('a')
                'ə' -> sb.append('e')
                'ɣ' -> sb.append("gh")
                in '۰'..'۹' -> sb.append('0' + (ch - '۰'))
                in '٠'..'٩' -> sb.append('0' + (ch - '٠'))
                else -> sb.append(ch.lowercaseChar())
            }
        }
        return sb.toString().replace(Regex("\\s+"), " ").trim()
    }

    /** نرمال می‌کند و به واژه‌های جدا می‌شکند. */
    fun tokens(input: String?): List<String> =
        normalize(input).split(SPLIT).filter { it.isNotEmpty() }

    /**
     * کلمات کلیدی جستجو را از فیلدهای اصلی می‌سازد (searchTerms).
     * extra: کلمات دستیِ اضافه که کاربر نوشته یا از فایل واردشده آمده.
     */
    fun autoTerms(w: WordEntity, extra: List<String> = emptyList()): List<String> {
        val set = LinkedHashSet<String>()
        fun addWhole(s: String) {
            val n = normalize(s)
            if (n.isNotEmpty()) set.add(n)
        }
        fun addAll(s: String) {
            addWhole(s)
            tokens(s).forEach { set.add(it) }
        }
        addWhole(w.term)
        addAll(w.farsi)
        addAll(w.english)
        addAll(w.phonetic)
        addWhole(w.iranianWriting)
        addAll(w.phonemic)
        addWhole(w.latinWriting)
        addWhole(w.arabicWriting)
        w.synonyms.forEach { addAll(it) }
        w.tags.forEach { addWhole(it) }
        w.cognateList().forEach { addWhole(it.form) }
        w.customValues().values.forEach { addAll(it) }
        extra.forEach { addWhole(it) }
        return set.take(60)
    }
}

/** شاخص‌های جستجو (termKey, searchTerms, searchBlob) را دوباره می‌سازد. */
fun WordEntity.reindexed(extraTerms: List<String> = emptyList()): WordEntity {
    val terms = TextNormalizer.autoTerms(this, extraTerms)
    return copy(
        termKey = TextNormalizer.normalize(term),
        searchTerms = terms,
        searchBlob = terms.joinToString(" ") + " " + TextNormalizer.normalize(farsi) +
            " " + TextNormalizer.normalize(english)
    )
}
