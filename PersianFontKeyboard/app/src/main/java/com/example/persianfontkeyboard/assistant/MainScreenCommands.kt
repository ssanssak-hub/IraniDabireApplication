package com.example.persianfontkeyboard.assistant

/** دستورهای صفحهٔ اصلی؛ کارها به‌صورت تابع داده می‌شوند. */
fun mainScreenCommands(
    farsiKeyboard: () -> String,
    exportFaravahar: () -> String,
    clearText: () -> String,
    sharePhoto: () -> String,
    exportPdf: () -> String,
    exportWord: () -> String,
    copyText: () -> String,
    biggerText: () -> String,
    smallerText: () -> String,
    readText: () -> String,
    stopReading: () -> String,
    countWords: () -> String
): List<VoiceCommand> {
    fun Set<String>.has(vararg w: String) = w.any { it in this }
    // «برو به ساخت پی‌دی‌اف» رفتن به صفحه است، نه خروجی
    fun wantsFile(w: Set<String>) = !w.has("برو") && w.has("بگیر", "خروجی", "ذخیره", "بساز", "کن")
    fun aboutText(w: Set<String>) = w.has("متن", "نوشته", "فونت", "قلم", "حروف")
    fun resize(w: Set<String>, t: String, word: String) =
        (word in t.replace(" تر", "تر").split(' ')) && (aboutText(w) || w.has("کن", "کنید"))
    return listOf(
        VoiceCommand("read", "متن را بخوان", matches = { w, t ->
            w.has("بخوان", "بخون", "بخوانش", "بخونش", "بخان") && (w.size == 1 || w.has("متن", "متنو", "نوشته", "این", "اینو", "همین"))
        }, run = readText),
        VoiceCommand("stopReading", "خواندن را قطع کن", matches = { w, t ->
            t == "ساکت" || (w.has("خواندن", "خوندن") && w.has("قطع", "متوقف", "بس"))
        }, run = stopReading),
        VoiceCommand("count", "چند تا کلمه نوشتم", matches = { w, _ ->
            w.has("چند") && w.has("کلمه", "کلمات", "حرف", "حروف")
        }, run = countWords),
        VoiceCommand("pdf", "پی دی اف بگیر", matches = { w, t ->
            wantsFile(w) && ("pdf" in w || "پیدیاف" in t.replace(" ", ""))
        }, run = exportPdf),
        VoiceCommand("word", "خروجی ورد بگیر", matches = { w, _ ->
            wantsFile(w) && w.has("ورد", "word", "docx")
        }, run = exportWord),
        VoiceCommand("copy", "متن را کپی کن", matches = { w, _ ->
            w.has("کپی") && w.has("کن", "کنید", "بکن")
        }, run = copyText),
        VoiceCommand("bigger", "متن را بزرگ‌تر کن", matches = { w, t -> resize(w, t, "بزرگتر") }, run = biggerText),
        VoiceCommand("smaller", "متن را کوچک‌تر کن", matches = { w, t ->
            resize(w, t, "کوچکتر") || resize(w, t, "کوچیکتر")
        }, run = smallerText),
        VoiceCommand("farsi", "خط کیبورد را فارسی کن", matches = { w, _ ->
            w.has("فارسی") && w.has("کیبورد", "صفحه", "خط", "صفحهکلید") && w.has("کن", "کنید", "بکن", "بذار", "بزار", "برو")
        }, run = farsiKeyboard),
        VoiceCommand("export", "خروجی عکس با پس‌زمینهٔ فروهر", matches = { w, _ ->
            w.has("فروهر") && w.has("خروجی", "عکس", "تصویر")
        }, run = exportFaravahar),
        VoiceCommand("share", "همین متن را عکس کن و بفرست", sensitive = true, matches = { w, _ ->
            w.has("عکس") && w.has("بفرست", "بفرستش", "ارسال")
        }, run = sharePhoto),
        VoiceCommand("clear", "همهٔ متن را پاک کن", sensitive = true, matches = { w, _ ->
            w.has("متن", "همه", "همشو") && w.has("پاک") && w.has("کن", "کنید")
        }, run = clearText)
    )
}

/** کلمه = تکه‌ای که حرف یا عدد دارد (نیم‌فاصله کلمه را نمی‌شکند)؛ دبیره‌های باستانی هم درست شمرده می‌شوند. */
fun countText(text: String): String {
    fun letters(s: String) = s.codePoints().filter { Character.isLetterOrDigit(it) }.count()
    val words = text.split(Regex("\\s+")).count { letters(it) > 0 }
    return "$words کلمه و ${letters(text)} حرف"
}
