package com.example.persianfontkeyboard.dictionary

import com.example.persianfontkeyboard.AncientScript
import com.example.persianfontkeyboard.AppLang
import java.util.Locale

/**
 * آمار متنِ مشترک بین «ترجمه با واقعیت افزوده»، «عکس کتیبه» و «جستجو با عکس کتیبه».
 * شمارش در [TextStats] انجام می‌شود (بدون اندروید و تست‌شده)؛ اینجا فقط متنِ دوزبانهٔ نمایش و خروجی است.
 */
object ScanStats {

    /** نشانه‌ای که اطمینان خوانشش از این کمتر باشد «مشکوک» است. */
    const val LOW_CONFIDENCE = 0.6f

    /** حداکثر واژه‌ای که در فهرست «واژه‌ها به ترتیب» نشان داده می‌شود. */
    const val MAX_LISTED_WORDS = 30

    /** حداکثر حرف/واژه‌ای که در یک ردیفِ چیپ‌ها نشان داده می‌شود. */
    const val MAX_CHIPS = 60

    /** آیا این عنوان، عنوان یکی از دبیره‌های باستانیِ اپلیکیشن است؟ (برای انتخاب حالت دقیق) */
    fun isAncientTitle(title: String?): Boolean =
        !title.isNullOrBlank() && AncientScript.values().any { it.title == title }

    /** دبیرهٔ باستانی ← شمارش دقیق (هیچ نشانه‌ای با دیگری یکی گرفته نمی‌شود)؛ وگرنه فارسی/لاتینِ یکدست‌شده. */
    fun analyze(text: String, script: AncientScript?): TextStats.Result =
        TextStats.analyze(text, script == null)

    fun analyzeForTitle(text: String, scriptTitle: String?): TextStats.Result =
        TextStats.analyze(text, !isAncientTitle(scriptTitle))

    /** کیفیت خوانش؛ اگر امتیازی نباشد null. */
    fun quality(scores: FloatArray?): TextStats.Quality? {
        if (scores == null || scores.isEmpty()) return null
        return TextStats.quality(scores, LOW_CONFIDENCE)
    }

    fun decimal(v: Double): String = String.format(Locale.US, "%.1f", v)

    fun percent(v: Double): String = decimal(v) + AppLang.t("٪", "%")

    private fun nWords(n: Int): String = AppLang.t("${n} واژه", if (n == 1) "1 word" else "${n} words")

    private fun nLetters(n: Int): String = AppLang.t("${n} حرف", if (n == 1) "1 letter" else "${n} letters")

    /** خلاصهٔ یک‌خطی؛ مثلاً «5 واژه · 23 حرف · 6 حرف تکراری». */
    fun summaryLine(r: TextStats.Result): String {
        val rep = AppLang.t(
            "${r.repeatedLetterKinds} حرف تکراری",
            if (r.repeatedLetterKinds == 1) "1 repeated letter" else "${r.repeatedLetterKinds} repeated letters"
        )
        return nWords(r.words) + "  ·  " + nLetters(r.letters) + "  ·  " + rep
    }

    /** «حرف تکراری» را برای کاربر روشن می‌کند: چند نوع حرف، جمعاً چند بار، و چند بارِ اضافه. */
    fun repeatedLettersSentence(r: TextStats.Result): String =
        if (r.repeatedLetterKinds == 0) {
            AppLang.t(
                "هیچ حرفی تکرار نشده؛ همهٔ ${r.uniqueLetters} حرف یکتا هستند.",
                "No letter is repeated; all ${r.uniqueLetters} letters are unique."
            )
        } else {
            AppLang.t(
                "${r.repeatedLetterKinds} حرفِ متفاوت تکرار شده‌اند؛ جمعاً ${r.repeatedLetterOccurrences} بار آمده‌اند (${r.extraLetterRepeats} بار اضافه بر اولین‌بارها).",
                "${r.repeatedLetterKinds} different letters are repeated; they appear ${r.repeatedLetterOccurrences} times in total (${r.extraLetterRepeats} beyond their first appearance)."
            )
        }

    fun repeatedWordsSentence(r: TextStats.Result): String =
        if (r.repeatedWordKinds == 0) {
            AppLang.t("هیچ واژه‌ای تکرار نشده.", "No word is repeated.")
        } else {
            AppLang.t(
                "${r.repeatedWordKinds} واژهٔ متفاوت تکرار شده‌اند (${r.repeatedWordExtra} بار اضافه).",
                "${r.repeatedWordKinds} different words are repeated (${r.repeatedWordExtra} extra times)."
            )
        }

    /** پوشش فرهنگ: از واژه‌های ترجمه‌شده، چندتا معنی دارند. */
    fun coverageLine(words: List<SmartTranslateEngine.WordGloss>?): String? {
        if (words.isNullOrEmpty()) return null
        val known = words.count { it.fa.isNotBlank() }
        val p = (known * 100.0 / words.size).toInt()
        return AppLang.t(
            "پوشش فرهنگ: از ${words.size} واژهٔ ترجمه‌شده، ${known} واژه معنی دارد (${p}٪).",
            "Dictionary coverage: of ${words.size} translated words, ${known} have a meaning (${p}%)."
        )
    }

    /** اطمینان خوانش نشانه‌ها (فقط وقتی امتیاز داریم). */
    fun qualityLine(q: TextStats.Quality?): String? {
        if (q == null || q.total == 0) return null
        val avg = (q.average * 100).toInt()
        val th = (LOW_CONFIDENCE * 100).toInt()
        val base = AppLang.t(
            "اطمینان خوانش نشانه‌ها: میانگین ${avg}٪ (کمترین ${(q.min * 100).toInt()}٪).",
            "Sign-reading confidence: average ${avg}% (lowest ${(q.min * 100).toInt()}%)."
        )
        return if (q.low > 0) {
            base + " " + AppLang.t(
                "${q.low} نشانه زیر ${th}٪ است؛ آن‌ها را لمس و در صورت لزوم اصلاح کنید.",
                "${q.low} sign(s) are below ${th}%; tap them and correct if needed."
            )
        } else {
            base
        }
    }

    /** توضیح روش شمارش، تا کاربر بداند «دقیق» یعنی چه. */
    fun methodNote(exact: Boolean): String =
        if (exact) {
            AppLang.t(
                "روش شمارش: دقیق. هر نشانه همراه نشانه‌های ترکیبی‌اش یک حرف است؛ هیچ نشانه‌ای با نشانهٔ دیگر یکی گرفته نمی‌شود. نشانهٔ جداکنندهٔ واژه و اعداد حرف حساب نمی‌شوند.",
                "Counting method: exact. Each sign with its combining marks is one letter; no sign is merged with another. Word dividers and numbers are not counted as letters."
            )
        } else {
            AppLang.t(
                "روش شمارش: ی/ي و ک/ك یکی‌اند، حروف بزرگ و کوچک لاتین یکی‌اند، اعراب و کشیده و نیم‌فاصله نادیده گرفته می‌شوند. عددها واژه و حرف حساب نمی‌شوند.",
                "Counting method: ی/ي and ک/ك are the same, Latin upper and lower case are the same; diacritics, tatweel and ZWNJ are ignored. Numbers are not counted as words or letters."
            )
        }

    private fun joinCounts(list: List<TextStats.Count>, limit: Int): String {
        val shown = list.take(limit).joinToString(AppLang.t("،  ", ",  ")) { "${it.key} ×${it.count}" }
        return if (list.size > limit) shown + "  …" else shown
    }

    /** گزارش متنیِ کامل: برای «کپی آمار»، «دانلود» و پیوست‌شدن به فایل خروجیِ ترجمه. */
    fun plainReport(
        r: TextStats.Result,
        q: TextStats.Quality? = null,
        coverage: String? = null,
        scriptTitle: String? = null
    ): String {
        val sb = StringBuilder()
        sb.append(AppLang.t("📊 آمار متن", "📊 Text statistics")).append('\n')
        if (!scriptTitle.isNullOrBlank()) sb.append(AppLang.t("دبیره/زبان: ", "Script/language: ")).append(scriptTitle).append('\n')
        sb.append(AppLang.t("واژه‌ها: ", "Words: ")).append(r.words)
            .append(AppLang.t("  (یکتا: ${r.uniqueWords}، تکراری: ${r.repeatedWordKinds} نوع)", "  (unique: ${r.uniqueWords}, repeated: ${r.repeatedWordKinds} kinds)")).append('\n')
        sb.append(AppLang.t("حرف‌ها: ", "Letters: ")).append(r.letters)
            .append(AppLang.t("  (یکتا: ${r.uniqueLetters})", "  (unique: ${r.uniqueLetters})")).append('\n')
        sb.append(AppLang.t("حرف‌های تکراری: ", "Repeated letters: ")).append(repeatedLettersSentence(r)).append('\n')
        val rep = r.repeatedLetters()
        if (rep.isNotEmpty()) sb.append("  ").append(joinCounts(rep, MAX_CHIPS)).append('\n')
        if (r.adjacentRepeats > 0) {
            sb.append(AppLang.t("تکرار پشت‌سرهم (حرف یکسانِ کنار هم): ", "Back-to-back repeats (same letter next to each other): "))
                .append(r.adjacentRepeats).append("  —  ").append(joinCounts(r.adjacentLetters, MAX_CHIPS)).append('\n')
        }
        sb.append(AppLang.t("واژه‌های تکراری: ", "Repeated words: ")).append(repeatedWordsSentence(r)).append('\n')
        val repWords = r.repeatedWords()
        if (repWords.isNotEmpty()) sb.append("  ").append(joinCounts(repWords, MAX_CHIPS)).append('\n')
        if (r.words > 0) {
            sb.append(AppLang.t("میانگین حرف در هر واژه: ", "Average letters per word: ")).append(decimal(r.averageLettersPerWord))
                .append(AppLang.t("  ·  تنوع واژگان: ", "  ·  Word diversity: ")).append(percent(r.wordDiversity * 100)).append('\n')
            sb.append(AppLang.t("بلندترین واژه: ", "Longest word: ")).append(r.longestWord)
                .append(AppLang.t(" (${r.longestLetters} حرف)", " (${r.longestLetters} letters)")).append('\n')
            sb.append(AppLang.t("کوتاه‌ترین واژه: ", "Shortest word: ")).append(r.shortestWord)
                .append(AppLang.t(" (${r.shortestLetters} حرف)", " (${r.shortestLetters} letters)")).append('\n')
        }
        val top = r.letterFreq.firstOrNull()
        if (top != null) {
            sb.append(AppLang.t("پرتکرارترین حرف: ", "Most frequent letter: ")).append(top.key)
                .append(" ×").append(top.count).append(" (").append(percent(top.percent)).append(")\n")
        }
        sb.append(AppLang.t("سطرها: ", "Lines: ")).append(r.lines)
            .append(AppLang.t("  ·  نویسه‌ها: ", "  ·  Characters: ")).append(r.charsWithSpaces)
            .append(AppLang.t(" (بدون فاصله: ${r.charsNoSpaces})", " (without spaces: ${r.charsNoSpaces})")).append('\n')
        if (r.digits > 0 || r.numberTokens > 0) {
            sb.append(AppLang.t("رقم‌ها: ", "Digits: ")).append(r.digits)
                .append(AppLang.t("  ·  عددها: ", "  ·  Numbers: ")).append(r.numberTokens).append('\n')
        }
        if (r.punctuation > 0 || r.dividers > 0) {
            sb.append(AppLang.t("نشانه‌گذاری: ", "Punctuation: ")).append(r.punctuation)
            if (r.dividers > 0) sb.append(AppLang.t("  ·  جداکنندهٔ واژه: ", "  ·  Word dividers: ")).append(r.dividers)
            sb.append('\n')
        }
        qualityLine(q)?.let { sb.append(it).append('\n') }
        coverage?.let { sb.append(it).append('\n') }
        return sb.toString()
    }
}
