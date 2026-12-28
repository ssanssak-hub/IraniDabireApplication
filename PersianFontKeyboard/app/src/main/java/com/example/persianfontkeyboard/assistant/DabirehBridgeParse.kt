package com.example.persianfontkeyboard.assistant

/** فهمیدن دستورهای دستیار دربارهٔ سه بخش دبیره (بدون وابستگی به اندروید). */
object DabirehBridgeParse {
    const val IRANI = "IRANI"
    const val LATIN = "LATIN"
    const val PERSIAN = "PERSIAN"

    sealed class Action {
        /** تبدیل [text] به همهٔ [targets] (نام‌های AncientScript یا IRANI / LATIN / PERSIAN). */
        data class Convert(val text: String, val targets: List<String>) : Action()
        data class OpenConverter(val text: String) : Action()
        data class OpenAncient(val text: String, val script: String?) : Action()
        data class OpenTable(val script: String?) : Action()
        data class Letter(val letter: String, val targets: List<String>) : Action()
    }

    // نام‌های دقیق‌تر پیش از نام‌های کلی
    private val NAMES = listOf(
        "دبیر(?:ه|ۀ)?[\\s\\u200c]*(?:ی[\\s\\u200c]*)?ایرانی" to IRANI, "لاتین" to LATIN, "آوانویسی" to LATIN,
        "فارسی[\\s\\-]*عربی" to PERSIAN, "خط فارسی" to PERSIAN,
        "پهلوی کتابی" to "BOOK_PAHLAVI", "پهلوی زبوری" to "PSALTER_PAHLAVI", "پهلوی(?:[\\s\\u200c]*(?:سنگ[\\s\\u200c]*نبشته(?:[\\u200c ]?ای)?))?" to "INSCR_PAHLAVI",
        "پارتی(?:[\\s\\u200c]*سنگ[\\s\\u200c]*نبشته(?:[\\u200c ]?ای)?)?" to "INSCR_PARTHIAN", "اوستایی" to "AVESTAN",
        "(?:خط )?میخی|پارسی باستان" to "OLD_PERSIAN", "مانوی" to "MANICHAEAN", "آرامی" to "IMPERIAL_ARAMAIC",
        "سغدی باستان" to "OLD_SOGDIAN", "سغدی" to "SOGDIAN", "خوارزمی" to "CHORASMIAN", "ایلامی" to "ELYMAIC"
    )
    private val ALL = "(?:هر[\\s\\u200c]*سه|همه[\\u200c ]?ی?) ?(?:خط|دبیره)(?:[\\u200c ]?ها)?"
    private val nameRe = Regex("(?<!\\p{L})(?:${NAMES.joinToString("|") { "(${it.first})" }}|($ALL))(?!\\p{L})")
    private val verbRe = Regex("(?<!\\p{L})(?:بنویس(?:ش|ید)?|تبدیل (?:کن|بکن)(?:ید)?|برگردان|برگردون|نشان بده|نشون بده|باز کن(?:ید)?|بیاور|بیار)(?!\\p{L})")
    private val stepRe = Regex("\\s*(?:[؛;\\n]+|[،,]?\\s+(?:و )?(?:سپس|بعدش|بعد از آن|بعد هم|و بعد)\\s+)\\s*")
    private val filler = Regex("(?<!\\p{L})(?:لطفا[ً]?|برام|برای من|متن|واژه(?:[\\u200c ]?ها)?(?:ی)?|کلمه(?:[\\u200c ]?ی)?|عبارت|جمله(?:[\\u200c ]?ی)?|را|رو|به|با|در|تو|توی|خط|دبیره[\\u200c ]?ها(?:ی)?|دبیره|باستانی)(?!\\p{L})")
    private val tableRe = Regex("جدول (?:آموزشی )?(?:دبیره|خط|حروف|نشانه)")
    private val converterRe = Regex("مبدل (?:خط به خط|خط[\\u200c ]به[\\u200c ]خط)")
    private val ancientRe = Regex("(?:تبدیل متن به دبیره(?:[\\u200c ]?های)?(?: باستانی)?|مبدل (?:دبیره|خط)(?:[\\u200c ]?های)? باستانی)")
    private val letterRe = Regex("^(?:حرف|نشانه(?:[\\u200c ]?ی)?) «?([\\u0621-\\u06CC])»?(?!\\p{L})")
    private val pronoun = setOf("این", "اینو", "آن", "آن را", "همین", "همان", "")

    private fun targets(s: String): List<String> = nameRe.findAll(s).flatMap { m ->
        val i = m.groupValues.drop(1).indexOfFirst { it.isNotEmpty() }
        if (i == NAMES.size) listOf(IRANI, LATIN, PERSIAN) else listOf(NAMES[i].second)
    }.distinct().toList()

    /** متنی که باید تبدیل شود: درون «» یا آنچه پس از برداشتن دستور می‌ماند. */
    private fun subject(s: String): String {
        Regex("«([^»]+)»").find(s)?.let { return it.groupValues[1].trim() }
        var t = s.substringAfter(':', s)
        if (t == s) {
            t = listOf(tableRe, converterRe, ancientRe, nameRe, verbRe, filler).fold(s) { acc, r -> r.replace(acc, " ") }
            t = t.replace(Regex("(?<!\\p{L})(?:و|هم)(?!\\p{L})(?=\\s*(?:[،,]|$|\\s+(?:و|هم)(?!\\p{L})))"), " ")
                .replace(Regex("(?:\\s*[،,])+\\s*$"), "").replace(Regex("\\s+"), " ").trim()
            t = t.replace(Regex("(?:\\s*(?<!\\p{L})و)+$"), "")
        }
        return t.trim().trim('،', ',', '.', ' ')
    }

    /** null یعنی جمله مال این بخش نیست (مسیرهای قبلی دستیار کارشان را می‌کنند). */
    fun parse(question: String, previous: String? = null): List<Action>? {
        val whole = question.replace('ي', 'ی').replace('ك', 'ک').trim().trimEnd('.', '!', '؟', '?')
        if (Regex("(?<!\\p{L})(?:نکن|ننویس|چطور|چگونه)(?!\\p{L})").containsMatchIn(whole)) return null
        val steps = whole.split(stepRe).filter { it.isNotBlank() }
        var last = previous.orEmpty()
        val out = ArrayList<Action>()
        var special = steps.size > 1
        for (s in steps) {
            val found = targets(s)
            fun text(): String {
                var t = subject(s)
                if (t in pronoun) t = last
                if (t.isNotBlank()) last = t
                return t
            }
            val letter = letterRe.find(s)
            val action = when {
                letter != null && (found.isNotEmpty() || "دبیره" in s || "جدول" in s) ->
                    Action.Letter(letter.groupValues[1], found.ifEmpty { listOf(IRANI) }).also { special = true }
                tableRe.containsMatchIn(s) && verbRe.containsMatchIn(s) ->
                    Action.OpenTable(found.firstOrNull { it != IRANI && it != LATIN && it != PERSIAN }).also { special = true }
                converterRe.containsMatchIn(s) && verbRe.containsMatchIn(s) -> Action.OpenConverter(text()).also { special = true }
                ancientRe.containsMatchIn(s) && verbRe.containsMatchIn(s) ->
                    Action.OpenAncient(text(), found.firstOrNull { it != IRANI && it != LATIN && it != PERSIAN }).also { special = true }
                found.isNotEmpty() && verbRe.containsMatchIn(s) -> {
                    if (found.size > 1 || found.first() == LATIN) special = true
                    val t = text()
                    if (t.isBlank()) return null
                    Action.Convert(t, found)
                }
                else -> return null
            }
            out.add(action)
        }
        return out.takeIf { special && it.isNotEmpty() }
    }
}
