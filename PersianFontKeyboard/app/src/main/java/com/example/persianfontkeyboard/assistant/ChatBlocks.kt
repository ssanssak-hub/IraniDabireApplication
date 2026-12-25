package com.example.persianfontkeyboard.assistant

/** تکه‌بندی پاسخ به متن و «بلوک قابل کپی»، و پیشنهادهای فوری بعدی (بدون اندروید). */
object ChatBlocks {
    class Segment(val text: String, val isBlock: Boolean, val label: String = "")

    private val fence = Regex("(?s)```([^\\n`]*)\\n(.*?)(?:\\n?```|$)")
    private val table = Regex("(?m)(?:^[ \\t]*\\|.*\\|[ \\t]*(?:\\n|$)){2,}")

    fun split(body: String): List<Segment> {
        val out = ArrayList<Segment>()
        fun prose(part: String) {
            var last = 0
            table.findAll(part).forEach {
                val before = part.substring(last, it.range.first).trim('\n')
                if (before.isNotBlank()) out.add(Segment(before, false))
                out.add(Segment(it.value.trimEnd(), true, "جدول"))
                last = it.range.last + 1
            }
            val rest = part.substring(last).trim('\n')
            if (rest.isNotBlank()) out.add(Segment(rest, false))
        }
        var last = 0
        fence.findAll(body).forEach {
            prose(body.substring(last, it.range.first))
            val code = it.groupValues[2].trimEnd()
            if (code.isNotBlank()) out.add(Segment(code, true, it.groupValues[1].trim().ifEmpty { "متن آمادهٔ کپی" }))
            last = it.range.last + 1
        }
        prose(body.substring(last))
        return out
    }

    /** سه پیشنهاد متناسب با نوع درخواست کاربر. */
    fun followUps(question: String): List<String> {
        val q = question.lowercase()
        fun has(vararg words: String) = words.any { it in q }
        return when {
            has("ترجمه", "translate") -> listOf("ترجمه را رسمی‌تر کن", "ترجمه را محاوره‌ای کن", "واژه‌های مهم این ترجمه را توضیح بده")
            has("کد", "code", "برنامه‌نویسی", "تابع", "kotlin", "python") -> listOf("این کد را خط‌به‌خط توضیح بده", "حالت‌های خطا را هم اضافه کن", "برای این کد یک آزمون بنویس")
            has("پرامپت", "prompt") -> listOf("پرامپت را دقیق‌تر و کامل‌تر کن", "نسخهٔ انگلیسی پرامپت را بنویس", "سه نسخهٔ متفاوت از آن بده")
            has("نامه", "ایمیل", "بنویس", "متن", "پیام") -> listOf("آن را رسمی‌تر کن", "کوتاه‌ترش کن", "یک نسخهٔ دیگر با لحن دوستانه بنویس")
            has("چطور", "چگونه", "روش", "آموزش", "how") -> listOf("مرحله‌به‌مرحله و با مثال بگو", "اشتباه‌های رایج در این کار چیست؟", "یک چک‌لیست کوتاه از آن بساز")
            has("مقایسه", "فرق", "تفاوت") -> listOf("در یک جدول مقایسه کن", "کدام را پیشنهاد می‌کنی و چرا؟", "یک مثال واقعی بزن")
            else -> listOf("بیشتر توضیح بده", "یک مثال بزن", "نکته‌های مهم را فهرست کن")
        }
    }
}
