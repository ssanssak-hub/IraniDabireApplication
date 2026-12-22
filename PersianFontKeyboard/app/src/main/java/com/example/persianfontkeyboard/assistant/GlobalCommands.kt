package com.example.persianfontkeyboard.assistant

/** مقصدهای «برو به …»؛ صفحه‌های مدیریتی عمداً نیامده‌اند. */
val DESTINATIONS = linkedMapOf(
    "صفحه اصلی" to "MainActivity", "طراحی ازاد" to "FreeDesignActivity", "فایل های ذخیره" to "SavedFilesActivity",
    "ماهواره" to "SatelliteTvActivity", "استودیو صدا" to "AudioStudioActivity", "دانلود فونت" to "FontDownloadActivity",
    "جدول الفبا" to "AlphabetTableActivity", "واژه روز" to "DailyWordActivity", "ازمون" to "QuizActivity",
    "مبدل خط" to "ScriptConverterActivity", "موتور گفتار" to "dictionary.SttEngineActivity",
    "کتابخانه" to "library.presentation.LibraryActivity"
)

private val NUMBERS = listOf("یک", "دو", "سه", "چهار", "پنج", "شش", "هفت", "هشت", "نه", "ده",
    "یازده", "دوازده", "سیزده", "چهارده", "پانزده", "شانزده", "هفده", "هجده", "نوزده", "بیست")

fun spokenNumber(text: String): Int? {
    val t = text.removePrefix("شماره ").removePrefix("عدد ")
    val digits = t.map { c -> if (c in '۰'..'۹') '0' + (c - '۰') else c }.joinToString("")
    return digits.toIntOrNull() ?: (NUMBERS.indexOf(if (t == "یه") "یک" else t) + 1).takeIf { it > 0 }
}

fun globalCommands(open: (String) -> String, back: () -> String, showNumbers: () -> String, hideNumbers: () -> String): List<VoiceCommand> =
    (DESTINATIONS + SCREENS.associate { AssistantCore.normalize(it.name) to it.cls }).entries
        .sortedByDescending { it.key.length }.map { (name, activity) ->
        VoiceCommand("go:$activity", "برو به $name", matches = { _, t ->
            val s = t.replace("واژه ی", "واژه").replace("صفحه ی", "صفحه")
            (s.startsWith("برو ") || s.endsWith("باز کن")) && name in s
        }, run = { open(activity) })
    } + listOf(
        VoiceCommand("back", "برگرد", matches = { _, t -> t == "برگرد" || t == "برو عقب" }, run = back),
        VoiceCommand("numbers", "شماره‌ها را نشان بده", matches = { w, t -> "شماره" in t && "نشان" in w }, run = showNumbers),
        VoiceCommand("hideNumbers", "شماره‌ها را ببند", matches = { w, t -> "شماره" in t && ("ببند" in w || "بردار" in w) }, run = hideNumbers)
    )
