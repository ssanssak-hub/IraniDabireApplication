package com.example.persianfontkeyboard.assistant

import com.example.persianfontkeyboard.AncientScript
import com.example.persianfontkeyboard.ScriptConverter

/** «… را به پهلوی بنویس»: تبدیل با مبدل خود برنامه، نه مدل. */
object ScriptRequest {
    // نام‌های دقیق‌تر پیش از نام‌های کلی
    private val NAMES = listOf(
        "پهلوی کتابی" to AncientScript.BOOK_PAHLAVI, "پهلوی زبوری" to AncientScript.PSALTER_PAHLAVI,
        "پهلوی" to AncientScript.INSCR_PAHLAVI, "پارتی" to AncientScript.INSCR_PARTHIAN,
        "اوستایی" to AncientScript.AVESTAN, "میخی" to AncientScript.OLD_PERSIAN,
        "پارسی باستان" to AncientScript.OLD_PERSIAN, "مانوی" to AncientScript.MANICHAEAN,
        "آرامی" to AncientScript.IMPERIAL_ARAMAIC, "سغدی باستان" to AncientScript.OLD_SOGDIAN,
        "سغدی" to AncientScript.SOGDIAN, "خوارزمی" to AncientScript.CHORASMIAN, "ایلامی" to AncientScript.ELYMAIC
    )
    private val PATTERN = Regex("^(.+?)\\s+(?:به|با)\\s+(?:خط\\s+)?(" + NAMES.joinToString("|") { it.first } +
        ")\\s+(?:بنویس|تبدیل کن|برگردان)[.!؟]?$", RegexOption.DOT_MATCHES_ALL)

    /** previous: پاسخ قبلی، برای «این را …». null یعنی درخواست تبدیل خط نیست. */
    fun answer(question: String, previous: String?): String? {
        val m = PATTERN.find(question.trim()) ?: return null
        var text = m.groupValues[1].trim().removeSuffix(" را").removeSuffix(" رو").trim()
        if (text == "این" || text == "اینو") text = previous ?: return "متنی برای تبدیل نیست."
        val script = NAMES.first { it.first == m.groupValues[2] }.second
        return ScriptConverter.convert(text.removeSurrounding("«", "»"), script)
    }
}
