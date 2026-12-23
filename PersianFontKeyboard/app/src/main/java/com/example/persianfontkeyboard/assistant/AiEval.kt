package com.example.persianfontkeyboard.assistant

/** آزمون ۵۰ جمله‌ای فهم فارسی مدل (بدون اندروید). */
object AiEval {
    private val data = mapOf(
        "keyboard" to "خط کیبورد رو فارسی کن|می‌خوام فارسی تایپ کنم|صفحه‌کلید فارسی بیار|حروف فارسی رو فعال کن|کیبوردو بذار رو فارسی",
        "export" to "از متنم عکس بساز|اینو به شکل تصویر ذخیره کن|یه عکس با فروهر می‌خوام|نوشته رو تصویرش کن|خروجی عکس بده",
        "pdf" to "پی‌دی‌اف بگیر|اینو به صورت PDF ذخیره کن|یه فایل پی دی اف از متن بساز|می‌خوام چاپش کنم به پی‌دی‌اف|سند PDF درست کن",
        "clear" to "همه رو پاک کن|متن رو خالی کن|هرچی نوشتم حذف بشه|صفحه رو تمیز کن|نوشته‌ها رو بریز دور",
        "satellite" to "می‌خوام تلویزیون ببینم|کانال‌های ماهواره رو باز کن|برو سراغ شبکه‌ها|یه شبکه تلویزیونی پخش کن|ماهواره رو بیار",
        "quiz" to "یه امتحان ازم بگیر|می‌خوام خودمو بسنجم|کوییز خط‌ها رو باز کن|از حروف باستانی سؤال بپرس|آزمون رو شروع کن",
        "font" to "فونت جدید دانلود کنم|قلم‌های تازه رو بگیر|فونت‌ها رو به‌روز کن|می‌خوام فونت اضافه کنم|صفحه دریافت فونت",
        "design" to "می‌خوام نقاشی بکشم|برو طراحی آزاد|یه طرح با قلم بزنم|صفحه طراحی رو باز کن|بذار خط‌خطی کنم",
        "files" to "فایل‌های ذخیره‌شده‌ام کو|چیزایی که ذخیره کردم رو نشون بده|عکس‌های قبلی‌ام رو باز کن|پوشه خروجی‌ها|برو سراغ ذخیره‌ها",
        "none" to "امروز هوا چطوره|ناهار چی بخورم|اسم من علیه|دیشب خوب نخوابیدم|فوتبال دیشب عالی بود"
    )
    val cases = data.flatMap { (label, s) -> s.split('|').map { it to label } }

    val system = "تو دسته‌بند دستور هستی. فقط و فقط یکی از این برچسب‌ها را بنویس: " + data.keys.joinToString(", ") +
        ". معنی: keyboard=فارسی کردن کیبورد، export=خروجی عکس، pdf=خروجی PDF، clear=پاک کردن متن، satellite=تلویزیون، quiz=آزمون، font=دانلود فونت، design=طراحی، files=فایل‌های ذخیره‌شده، none=هیچ‌کدام. /no_think"

    /** فقط نزدیک‌ترین دستورها به مدل می‌رسند تا سریع‌تر و دقیق‌تر جواب دهد. */
    fun shortlist(said: String, choices: Map<String, String>, size: Int = 12): Map<String, String> {
        fun pairs(s: String) = s.windowed(2).toSet()
        val a = pairs(said)
        return choices.entries.sortedByDescending { e ->
            val b = pairs(e.value)
            (a intersect b).size.toFloat() / maxOf(1, (a union b).size)
        }.take(size).associate { it.key to it.value }
    }

    fun commandPrompt(choices: Map<String, String>) =
        "تو دستور کاربر را به یکی از این دستورها وصل می‌کنی: " + choices.entries.joinToString("؛ ") { "${it.key} = ${it.value}" } +
            ". فقط همین JSON را بنویس: {\"command\":\"شناسه\"} و اگر هیچ‌کدام نیست یا مطمئن نیستی: {\"command\":\"none\"}. مثال: «امروز هوا خوبه» یعنی {\"command\":\"none\"} /no_think"

    /** هر خروجی غیر از دقیقاً همین JSON با شناسهٔ ثبت‌شده رد می‌شود. */
    fun commandId(output: String, allowed: Set<String>): String? {
        val clean = output.replace(Regex("<think>.*?</think>", RegexOption.DOT_MATCHES_ALL), "").trim()
        val id = Regex("^\\{\\s*\"command\"\\s*:\\s*\"([^\"]+)\"\\s*\\}$").find(clean)?.groupValues?.get(1)
        return id?.takeIf { it in allowed }
    }

    fun label(output: String): String? {
        val clean = output.replace(Regex("<think>.*?</think>", RegexOption.DOT_MATCHES_ALL), "").lowercase()
        return data.keys.filter { Regex("\\b$it\\b").containsMatchIn(clean) }.singleOrNull()
    }
}
