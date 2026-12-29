package com.example.persianfontkeyboard.assistant

import java.util.Calendar

/** مقصدهای «برو به …»؛ صفحه‌های مدیریتی عمداً نیامده‌اند. */
val DESTINATIONS = linkedMapOf(
    "صفحه اصلی" to "MainActivity", "طراحی ازاد" to "FreeDesignActivity", "فایل های ذخیره" to "SavedFilesActivity",
    "تلویزیون" to "TvRadioActivity", "استودیو صدا" to "AudioStudioActivity", "دانلود فونت" to "FontDownloadActivity",
    "جدول الفبا" to "AlphabetTableActivity", "واژه روز" to "DailyWordActivity", "ازمون" to "QuizActivity",
    "مبدل خط" to "ScriptConverterActivity", "موتور گفتار" to "dictionary.SttEngineActivity",
    "کتابخانه" to "library.presentation.LibraryActivity"
)

/** نام‌های دیگرِ همان صفحه‌ها (به شکل نرمال‌شده: بدون آ و نیم‌فاصله). */
private val ALIASES = mapOf(
    "خانه" to "MainActivity", "منوی اصلی" to "MainActivity",
    "نقاشی" to "FreeDesignActivity", "فایل هام" to "SavedFilesActivity", "فایل های من" to "SavedFilesActivity",
    "تلویزیون" to "TvRadioActivity", "استودیو اهنگ" to "AudioStudioActivity", "فونت ها" to "FontDownloadActivity",
    "جدول حروف" to "AlphabetTableActivity", "کوییز" to "QuizActivity", "تبدیل خط" to "ScriptConverterActivity",
    "کتاب ها" to "library.presentation.LibraryActivity", "دیکشنری" to "dictionary.DictionaryHubActivity",
    "لغت نامه" to "dictionary.DictionaryHubActivity", "دوربین ترجمه" to "translate.TranslateCameraActivity",
    "پیام ها" to "dictionary.InboxActivity", "اسکنر" to "print.ScanEditorActivity",
    "بازی" to "wordgame.ui.WordGameActivity", "ساخت موسیقی" to "ComposerStudioActivity",
    "گفت و گو با دستیار" to "assistant.AssistantChatActivity", "چت با دستیار" to "assistant.AssistantChatActivity"
)

private val GO_START = listOf("برو ", "برم ", "ببر ", "منو ببر ", "من را ببر ", "برگرد به ", "می خوام برم ", "میخوام برم ")
private val GO_END = listOf("باز کن", "بیار", "بیاور", "نشان بده", "نشون بده")

private val BACK = setOf("برگرد", "برو عقب", "برگرد عقب", "بازگشت", "صفحه قبل", "برو صفحه قبل", "برگرد به صفحه قبل")
private val SHOW_NUMBERS = setOf("شماره ها", "شماره بزن", "شماره بذار", "شماره گذاری کن", "شماره ها رو بیار")

private val NUMBERS = listOf("یک", "دو", "سه", "چهار", "پنج", "شش", "هفت", "هشت", "نه", "ده",
    "یازده", "دوازده", "سیزده", "چهارده", "پانزده", "شانزده", "هفده", "هجده", "نوزده", "بیست")

fun spokenNumber(text: String): Int? {
    val t = text.removePrefix("شماره ").removePrefix("عدد ")
    val digits = t.map { c -> if (c in '۰'..'۹') '0' + (c - '۰') else c }.joinToString("")
    return digits.toIntOrNull() ?: (NUMBERS.indexOf(if (t == "یه") "یک" else t) + 1).takeIf { it > 0 }
}

private fun phrase(id: String, example: String, said: Set<String>, run: () -> String) =
    VoiceCommand(id, example, matches = { _, t -> t in said }, run = run)

private fun smallTalk() = listOf(
    phrase("time", "ساعت چنده", setOf("ساعت چنده", "ساعت چند است", "ساعت چند شده", "ساعت رو بگو", "ساعت را بگو")) {
        val now = Calendar.getInstance()
        val minute = now.get(Calendar.MINUTE)
        "ساعت ${now.get(Calendar.HOUR_OF_DAY)}${if (minute == 0) "" else " و $minute دقیقه"} است"
    },
    phrase("hello", "سلام", setOf("سلام", "درود", "سلام دستیار")) { "سلام! چه کاری انجام بدهم؟" },
    phrase("thanks", "ممنون", setOf("ممنون", "مرسی", "متشکرم", "دستت درد نکنه", "خسته نباشی")) { "خواهش می کنم" }
)

fun globalCommands(open: (String) -> String, back: () -> String, showNumbers: () -> String, hideNumbers: () -> String): List<VoiceCommand> {
    val main = DESTINATIONS + SCREENS.associate { AssistantCore.normalize(it.name) to it.cls }
    val names = ALIASES + main
    // بلندترین نامی که در جمله آمده برنده است تا «دیکشنری» جای «ادغام دیکشنری» را نگیرد
    val go = main.entries.distinctBy { it.value }.map { (name, activity) ->
        VoiceCommand("go:$activity", "برو به $name", matches = { _, t ->
            val s = t.replace("واژه ی", "واژه").replace("صفحه ی", "صفحه")
            (GO_START.any { s.startsWith(it) } || GO_END.any { s.endsWith(it) }) &&
                names.keys.filter { it in s }.maxByOrNull { it.length }?.let { names[it] } == activity
        }, run = { open(activity) })
    }
    return go + listOf(
        phrase("back", "برگرد", BACK, back),
        VoiceCommand("numbers", "شماره‌ها را نشان بده",
            matches = { w, t -> t in SHOW_NUMBERS || "شماره" in t && ("نشان" in w || "نشون" in w) }, run = showNumbers),
        VoiceCommand("hideNumbers", "شماره‌ها را ببند",
            matches = { w, t -> "شماره" in t && ("ببند" in w || "بردار" in w || "مخفی" in w) }, run = hideNumbers)
    ) + smallTalk()
}
