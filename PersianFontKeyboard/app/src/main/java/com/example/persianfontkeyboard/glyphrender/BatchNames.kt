package com.example.persianfontkeyboard.glyphrender

/** منطق خالصِ «خروجی گروهی»: خواندن فهرست واژه‌ها و ساخت نام فایل امن و یکتا. */
object BatchNames {

    const val MAX_WORDS = 100
    private const val MAX_NAME = 24

    private val ILLEGAL = Regex("[\\\\/:*?\"<>|\\p{Cntrl}\\s]+")

    /** هر خط یک واژه یا عبارت؛ خط خالی و تکراری حذف و تعداد به [max] محدود می‌شود. */
    fun parseWords(text: String, max: Int = MAX_WORDS): List<String> {
        val seen = LinkedHashSet<String>()
        for (line in text.split('\n', '\r')) {
            val t = line.trim()
            if (t.isNotEmpty()) seen.add(t)
            if (seen.size >= max) break
        }
        return seen.toList()
    }

    /** نام امن برای فایل: نویسه‌های ممنوع و فاصله به «_» تبدیل می‌شود و طول محدود است. */
    fun safeName(text: String): String {
        val cleaned = text.trim().replace(ILLEGAL, "_").trim('_', '.')
        return cleaned.take(MAX_NAME).trim('_', '.').ifEmpty { "word" }
    }

    /** نام مدخل ZIP: «۰۱_واژه.پسوند» با شمارهٔ ردیف تا تکراری نشود. */
    fun entryName(index: Int, total: Int, text: String, ext: String): String {
        val digits = total.toString().length.coerceAtLeast(2)
        return "%0${digits}d_%s.%s".format(java.util.Locale.ROOT, index, safeName(text), ext.trimStart('.'))
    }
}
