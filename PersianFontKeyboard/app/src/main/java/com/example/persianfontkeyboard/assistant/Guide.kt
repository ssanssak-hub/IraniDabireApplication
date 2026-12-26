package com.example.persianfontkeyboard.assistant

/** راهنما فقط از نام دکمه‌های واقعی کد نوشته شده است؛ جواب ساختگی ندارد. */
class Topic(val page: String, val keys: List<String>, val answer: String)

object Guide {
    private const val MAIN = "MainActivity"
    private val main = listOf(
        Topic(MAIN, listOf("صفحه اصلی"), "صفحهٔ اصلی: نوشتن متن با کیبورد برنامه یا گوشی، و خروجی گرفتن از آن."),
        Topic(MAIN, listOf("عکس", "تصویر"), "صفحهٔ اصلی، دکمهٔ خروجی عکس. با صدا: «خروجی عکس با پس‌زمینهٔ فروهر»."),
        Topic(MAIN, listOf("pdf", "پی دی اف"), "صفحهٔ اصلی، دکمهٔ «ذخیره PDF» در نوار بالا."),
        Topic(MAIN, listOf("ورد", "docx", "word"), "صفحهٔ اصلی، دکمهٔ «ذخیره DOCX (Word)» در نوار بالا."),
        Topic(MAIN, listOf("qr", "کیو ار"), "صفحهٔ اصلی، دکمهٔ QR (خروجی QR Code)."),
        Topic(MAIN, listOf("رنگ"), "صفحهٔ اصلی، دکمهٔ رنگ متن. «پالت از روی عکس» هم هست."),
        Topic(MAIN, listOf("پاک"), "صفحهٔ اصلی، دکمهٔ پاک کردن متن. با صدا: «همهٔ متن را پاک کن» (تأیید می‌خواهد)."),
        Topic(MAIN, listOf("کیبورد"), "صفحهٔ اصلی می‌توانید کیبورد برنامه یا کیبورد گوشی را باز و بسته کنید."),
        Topic("FreeDesignActivity", listOf("طراحی ازاد"), "طراحی آزاد: دکمه‌های واگرد، بازگرد، گالری، اشتراک، چاپ طرح و تنظیم قلم متحرک. با صدا: «برو به طراحی آزاد»."),
        Topic("SavedFilesActivity", listOf("فایل ذخیره", "فایل های ذخیره"), "فایل‌های ذخیره‌شده: پی‌دی‌اف‌ها، متن‌ها و عکس‌ها؛ با تغییر نام، اشتراک و حذف."),
        Topic("TvRadioActivity", listOf("تلویزیون", "کانال"), "پخش زنده شبکه‌های تلویزیونی و رادیویی: جستجوی نام کانال، علاقه‌مندی، آخرین دیده‌شده و به‌روزرسانی فهرست."),
        Topic("AudioStudioActivity", listOf("استودیو صدا", "اهنگ"), "استودیوی صدا: پخش و توقف، ۱۰ ثانیه عقب و جلو، تکرار بخش A-B، حجم و سرعت پخش."),
        Topic("FontDownloadActivity", listOf("فونت"), "دانلود و به‌روزرسانی فونت: «دانلود انتخاب‌شده‌ها»، «دانلود همه» و «بررسی نسخهٔ جدید»."),
        Topic("AlphabetTableActivity", listOf("الفبا", "جدول حروف"), "جدول دبیره‌ها: خروجی PDF، Word، Excel و CSV، تشخیص نویسه از عکس و تمرین حروف."),
        Topic("DailyWordActivity", listOf("واژه روز"), "واژهٔ روز: پخش تلفظ، کپی، اشتراک، کارت‌های مرور و اعلان ساعت ۹ صبح."),
        Topic("QuizActivity", listOf("ازمون", "کوییز"), "کوییز دبیره‌ها: حالت نشانه‌ها یا واژه‌ها؛ «شروع» را بزنید."),
        Topic("ScriptConverterActivity", listOf("مبدل", "تبدیل خط"), "مبدل خط: متن را بنویسید، یا با دست‌خط و صدا وارد کنید."),
        Topic("SttEngineActivity", listOf("مدل", "موتور گفتار"), "موتور تبدیل صدا به متن: «افزودن فایل از گوشی»، «دانلود از نشانی دلخواه»، «آزمایش» و انتخاب فایل مدل.")
    )

    val topics = main + SCREENS.map {
        val name = AssistantCore.normalize(it.name)
        Topic(it.cls.substringAfterLast('.'), listOf(name), "${it.name}: ${it.about}. با صدا: «برو به ${it.name}».")
    }.filter { t -> main.none { m -> m.page == t.page || t.keys.any { it in m.keys } } }

    fun isQuestion(n: String) = Regex("(^| )(چطور|چطوری|چگونه|چجوری|چه جوری|کجا|کجاست|کجاس)( |$)|این صفحه (چیه|چیست|چه)").containsMatchIn(n)

    /** null یعنی در راهنما نیست (یا مبهم است). */
    fun answer(n: String, page: String): String? {
        if ("این صفحه" in n) return topics.firstOrNull { it.page == page }?.answer
        val text = " ${n.replace("‌", " ")} "
        // کلید باید اول واژه باشد
        val scored = topics.map { t -> t to t.keys.filter { " $it" in text }.sumOf { it.length } }.filter { it.second > 0 }
        val best = scored.maxOfOrNull { it.second } ?: return null
        val winners = scored.filter { it.second == best }.map { it.first }
        return (winners.singleOrNull { it.page == page } ?: winners.singleOrNull())?.answer
    }
}
