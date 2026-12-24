package com.example.persianfontkeyboard.assistant

/** دستورالعمل کاربر: نام و میانبرها ← قدم‌ها. [page] خالی یعنی از هر صفحه. (بدون اندروید) */
data class Routine(
    val name: String,
    val aliases: List<String> = emptyList(),
    val page: String = "",
    val steps: List<String>,
    val onOpen: Boolean = false,
    /** اجرای روزانه: دقیقه از نیمه‌شب؛ ۱- یعنی ندارد. */
    val time: Int = -1
)

object Routines {
    private val separator = Regex("\\s*(?:\\n|\\sو بعدش\\s|\\sو بعد\\s|\\sبعدش\\s|\\sسپس\\s|\\sبعد از (?:ان|آن|اون)\\s)\\s*")
    private val create = Regex(
        "^\\s*(?:در صفحه(?:\\u200c?ی)? (.+?) )?(?:وقتی گفتم|دستور ?العمل(?: جدید)?) (.+?)(?: در صفحه(?:\\u200c?ی)? (.+?))? یعنی (.+)$",
        RegexOption.DOT_MATCHES_ALL
    )

    fun split(raw: String): List<String> = raw.split(separator).map { it.trim() }.filter { it.isNotEmpty() }

    private fun key(s: String) = AssistantCore.normalize(s).replace("دستور العمل", "دستورالعمل")

    /** «ساکت کن را اجرا کن» یا فقط نام/میانبر. */
    fun find(said: String, all: List<Routine>): Routine? {
        val n = key(said)
        val bare = n.removePrefix("اجرای ").removeSuffix(" اجرا کن").removeSuffix(" انجام بده")
            .removeSuffix(" را").removeSuffix(" رو")
        return all.firstOrNull { r -> (r.aliases + r.name).any { val k = key(it); k == n || k == bare } }
    }

    /** ساختن با گفتار؛ [pageOf] نام صفحه را به نام کلاس تبدیل می‌کند. null یعنی این جمله ساختن نیست. */
    fun parse(raw: String, pageOf: (String) -> String?): Pair<Routine?, String>? {
        val m = create.find(raw.replace('ي', 'ی').replace('ك', 'ک')) ?: return null
        val pageName = m.groupValues[1].ifBlank { m.groupValues[3] }.trim()
        val page = if (pageName.isEmpty()) "" else pageOf(key(pageName)) ?: return null to "صفحهٔ «$pageName» را نمی‌شناسم"
        val name = m.groupValues[2].trim()
        val steps = split(m.groupValues[4])
        if (name.isEmpty() || steps.isEmpty()) return null to "نام یا قدم‌ها خالی است"
        return Routine(name, page = page, steps = steps) to "دستورالعمل «$name» ذخیره شد"
    }

    private val slot = Regex("\\{([^{}]+)\\}")

    /** نام‌های ورودیِ «{…}» در نام، میانبرها و قدم‌ها. */
    fun params(r: Routine): List<String> = (listOf(r.name) + r.aliases + r.steps)
        .flatMap { s -> slot.findAll(s).map { it.groupValues[1] }.toList() }.distinct()

    fun fill(steps: List<String>, values: Map<String, String>): List<String> =
        steps.map { s -> slot.replace(s) { values[it.groupValues[1]] ?: it.value } }

    /** «کانال {نام}» در برابر «کانال سه»؛ مقدار از متن اصلی برداشته می‌شود. */
    fun match(raw: String, all: List<Routine>): Pair<Routine, Map<String, String>>? {
        find(raw, all)?.let { return it to emptyMap() }
        val said = raw.replace('ي', 'ی').replace('ك', 'ک').trim().trimEnd('.', '!', '?', '؟')
        fun literal(s: String) = s.map { c ->
            when {
                c in "اآأ" -> "[اآأ]"
                c == ' ' || c == '\u200c' -> "[\\s\\u200c]+"
                else -> Regex.escape(c.toString())
            }
        }.joinToString("")
        for (r in all) for (name in r.aliases + r.name) {
            val slots = slot.findAll(name).toList()
            // نامی که فقط ورودی است همهٔ جمله‌ها را می‌گرفت
            if (slots.isEmpty() || slot.replace(name, "").isBlank()) continue
            var at = 0
            val pattern = StringBuilder()
            for (m in slots) {
                pattern.append(literal(name.substring(at, m.range.first))).append("(.+?)")
                at = m.range.last + 1
            }
            pattern.append(literal(name.substring(at)))
            val found = Regex(pattern.toString()).matchEntire(said) ?: continue
            return r to slots.mapIndexed { i, m -> m.groupValues[1] to found.groupValues[i + 1].trim() }.toMap()
        }
        return null
    }

    private val daily = Regex("^هر (روز|شب|صبح|عصر) ساعت (\\S+)(?: و (\\S+) دقیقه)? (.+?)(?: را| رو)?(?: اجرا کن)?$")

    /** «هر شب ساعت ۹ رادیو» ← (دقیقه از نیمه‌شب، نام). */
    fun parseDaily(raw: String): Pair<Int, String>? {
        val m = daily.find(key(raw)) ?: return null
        var hour = spokenNumber(m.groupValues[2]) ?: return null
        val minute = if (m.groupValues[3].isEmpty()) 0 else spokenNumber(m.groupValues[3]) ?: return null
        if (m.groupValues[1] in setOf("شب", "عصر") && hour in 1..11) hour += 12
        return if (hour in 0..23 && minute in 0..59) hour * 60 + minute to m.groupValues[4] else null
    }

    /** «21:30» یا «۹:۰۵»؛ null یعنی نادرست. */
    fun parseTime(text: String): Int? {
        val latin = text.trim().map { if (it in '۰'..'۹') '0' + (it - '۰') else it }.joinToString("")
        val m = Regex("^(\\d{1,2}):(\\d{2})$").find(latin) ?: return null
        val (h, min) = m.destructured
        return if (h.toInt() <= 23 && min.toInt() <= 59) h.toInt() * 60 + min.toInt() else null
    }

    fun formatTime(time: Int) = "%02d:%02d".format(java.util.Locale.US, time / 60, time % 60)

    fun waitSeconds(step: String): Int? = Regex("^صبر کن (.+?)(?: ثانیه)?$").find(key(step))
        ?.let { spokenNumber(it.groupValues[1]) }?.coerceIn(1, 60)
}
