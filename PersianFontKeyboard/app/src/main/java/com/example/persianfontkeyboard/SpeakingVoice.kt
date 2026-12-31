package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.physical.showPersian
import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.example.persianfontkeyboard.dictionary.SttDialog

/**
 * پیوند «اپلیکیشن سخنگو» (TalkBack) با «موتور تبدیل صدا به متن»:
 * بازخوانی متن دیکته‌شده، دیکتهٔ پیوسته و فرمان‌های صوتی.
 */
object SpeakingVoice {

    enum class Command { READ_ALL, READ_SENTENCE, READ_WORD, DELETE_WORD, CLEAR, NEW_LINE, COUNT, HELP,
        UNDO, NEXT, PREVIOUS, SPELL, DOT, COMMA, QUESTION, EXCLAIM, COLON,
        KEYBOARD, DICTIONARY, TRANSLATE, TIME, DATE, SIGNATURE, COPY, SHARE }

    private val COMMANDS = mapOf(
        Command.READ_ALL to listOf("بخوان", "متن را بخوان", "همه را بخوان", "read", "read all"),
        Command.READ_SENTENCE to listOf("جمله آخر", "جمله آخر را بخوان", "last sentence"),
        Command.READ_WORD to listOf("واژه آخر", "کلمه آخر", "last word"),
        Command.DELETE_WORD to listOf("پاک کن", "واژه آخر را پاک کن", "کلمه آخر را پاک کن", "delete word"),
        Command.CLEAR to listOf("همه را پاک کن", "پاک کردن همه", "clear all"),
        Command.NEW_LINE to listOf("خط جدید", "سطر بعد", "new line"),
        Command.COUNT to listOf("شمارش", "چند واژه", "چند کلمه", "count"),
        Command.HELP to listOf("راهنما", "کمک", "help"),
        Command.UNDO to listOf("برگردان", "undo"),
        Command.NEXT to listOf("بعدی", "جمله بعدی", "next"),
        Command.PREVIOUS to listOf("قبلی", "جمله قبلی", "previous"),
        Command.SPELL to listOf("هجی کن", "spell"),
        Command.DOT to listOf("نقطه", "period"),
        Command.COMMA to listOf("ویرگول", "comma"),
        Command.QUESTION to listOf("علامت سوال", "علامت سؤال", "question mark"),
        Command.EXCLAIM to listOf("علامت تعجب", "exclamation mark"),
        Command.COLON to listOf("دو نقطه", "colon"),
        Command.KEYBOARD to listOf("کیبورد", "صفحه کلید", "keyboard"),
        Command.DICTIONARY to listOf("فرهنگ", "فرهنگ واژگان", "dictionary"),
        Command.TRANSLATE to listOf("ترجمه کن", "ترجمه", "translate"),
        Command.TIME to listOf("ساعت", "time"),
        Command.DATE to listOf("تاریخ", "date"),
        Command.SIGNATURE to listOf("امضا", "signature"),
        Command.COPY to listOf("کپی", "رونوشت", "copy"),
        Command.SHARE to listOf("اشتراک", "ارسال", "share")
    )

    private val STOP_WORDS = listOf("تمام", "پایان", "توقف", "stop")

    private const val K_READBACK = "speaking_dictation"
    private val main = Handler(Looper.getMainLooper())

    private fun prefs(c: Context) = c.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
    fun readBack(c: Context): Boolean = prefs(c).getBoolean(K_READBACK, true)
    fun setReadBack(c: Context, on: Boolean) = prefs(c).edit().putBoolean(K_READBACK, on).apply()

    // ───────── منطق خالص (بدون وابستگی به اندروید) ─────────

    fun normalize(s: String): String = s.replace('ي', 'ی').replace('ك', 'ک').replace('\u200c', ' ')
        .replace(Regex("[.!?؟۔،,:؛]"), " ").trim().replace(Regex("\\s+"), " ").lowercase()

    /** فقط تطبیق کامل، تا گفتار عادی اشتباهاً فرمان (به‌ویژه فرمان پاک‌کردن) حساب نشود. */
    fun parse(spoken: String): Command? {
        val n = normalize(spoken)
        return COMMANDS.entries.firstOrNull { n in it.value }?.key
    }

    fun isStop(spoken: String): Boolean = normalize(spoken) in STOP_WORDS

    fun lastWord(text: String): String = text.trim().split(Regex("\\s+")).lastOrNull().orEmpty()

    fun lastSentence(text: String): String =
        text.split(Regex("[.!?؟۔\\n]+")).map { it.trim() }.lastOrNull { it.isNotEmpty() }.orEmpty()

    fun wordCount(text: String): Int = text.split(Regex("\\s+")).count { it.isNotBlank() }

    /** جای شروع واژهٔ آخر (همراه فاصلهٔ پیش از آن) برای پاک‌کردن. */
    fun lastWordStart(text: String): Int = text.trimEnd().replace(Regex("\\S+$"), "").trimEnd().length

    private val REPLACE = listOf(
        Regex("^(.+?) را با (.+?) (?:جایگزین|عوض) کن$"),
        Regex("^replace (.+?) with (.+?)$", RegexOption.IGNORE_CASE)
    )

    /** «X را با Y جایگزین کن» → (X, Y)؛ وگرنه null. */
    fun parseReplace(spoken: String): Pair<String, String>? {
        val s = spoken.trim().trimEnd('.', '!', '؟', '?', '۔')
        val m = REPLACE.firstNotNullOfOrNull { it.find(s) } ?: return null
        return m.groupValues[1] to m.groupValues[2]
    }

    fun sentences(text: String): List<String> =
        text.split(Regex("[.!?؟۔\\n]+")).map { it.trim() }.filter { it.isNotEmpty() }

    fun spell(word: String): String =
        word.map { if (it == '\u200c') "نیم‌فاصله" else it.toString() }.joinToString("، ")

    fun signature(c: Context): String = prefs(c).getString("speaking_signature", "").orEmpty()
    fun setSignature(c: Context, s: String) = prefs(c).edit().putString("speaking_signature", s).apply()

    /** متن‌های پیش از هر تغییر صوتی، برای «برگردان» (همراه قالب‌بندی). */
    private val history = ArrayDeque<CharSequence>()
    private var sentenceIndex = -1

    private fun snapshot(box: EditText) {
        history.addLast(android.text.SpannableStringBuilder(box.text))
        if (history.size > 20) history.removeFirst()
    }

    // ───────── اعلام و دیکته ─────────

    /** با کمی تأخیر می‌خواند تا بسته‌شدن پنجره، اعلام TalkBack را قطع نکند. */
    fun say(act: Activity, text: String) {
        main.postDelayed({
            if (!act.isDestroyed) SpeakingApp.speak(act.window.decorView, text, force = true)
        }, 700L)
    }

    /** پس از هر دیکته (از هر جای برنامه، از جمله کلید میکروفون کیبورد). */
    fun onDictated(ctx: Context, text: String) {
        val act = SpeechQuick.activityOf(ctx) ?: return
        if (SpeakingApp.enabled(act) && readBack(act)) say(act, AppLang.t("نوشته شد: $text", "Typed: $text"))
    }

    /** دیکتهٔ پیوسته: پس از هر نتیجه دوباره گوش می‌دهد؛ با «تمام»، بستن پنجره یا سکوت پایان می‌یابد. */
    fun dictateContinuously(act: Activity, stt: SttDialog, insert: (String) -> Unit) {
        if (act.isFinishing || act.isDestroyed) return
        stt.show { pick ->
            val t = pick.text
            if (t.isBlank()) return@show
            if (isStop(t)) {
                say(act, AppLang.t("دیکتهٔ پیوسته تمام شد", "Continuous dictation ended"))
                return@show
            }
            insert("$t ")
            onDictated(act, t)
            val wait = 2000L + if (SpeakingApp.isScreenReaderOn(act)) (t.length * 80L).coerceAtMost(10_000L) else 0L
            main.postDelayed({ dictateContinuously(act, stt, insert) }, wait)
        }
    }

    // ───────── فرمان صوتی ─────────

    fun help(): String = AppLang.t(
        "فرمان‌ها: «بخوان»، «جمله آخر»، «واژه آخر»، «پاک کن»، «همه را پاک کن»، «خط جدید»، «شمارش»، «برگردان»، «بعدی»، «قبلی»، «هجی کن»، «علی را با رضا جایگزین کن»، «نقطه»، «ویرگول»، «علامت سؤال»، «علامت تعجب»، «دو نقطه»، «کیبورد»، «فرهنگ»، «ترجمه کن»، «ساعت»، «تاریخ»، «امضا»، «کپی»، «اشتراک»، «راهنما».",
        "Commands: “read”, “last sentence”, “last word”, “delete word”, “clear all”, “new line”, “count”, “undo”, “next”, “previous”, “spell”, “replace A with B”, “period”, “comma”, “keyboard”, “dictionary”, “translate”, “time”, “date”, “signature”, “copy”, “share”, “help”."
    )

    fun listenCommand(act: Activity, stt: SttDialog, box: EditText, insert: (String) -> Unit) {
        stt.show(ownScript = false) { pick -> run(act, box, pick.text, insert) }
    }

    private fun report(act: Activity, message: String) {
        Toast.makeText(act, message, Toast.LENGTH_LONG).show()
        say(act, message)
    }

    private fun run(act: Activity, box: EditText, spoken: String, insert: (String) -> Unit) {
        val text = box.text?.toString().orEmpty()
        val empty = AppLang.t("کادر خالی است", "The box is empty")
        fun read(t: String) {
            if (t.isBlank()) report(act, empty)
            else if (SpeakingApp.isScreenReaderOn(act)) say(act, t.take(1500))
            else SpeechQuick.speak(act, t)
        }
        parseReplace(spoken)?.let { (from, to) ->
            val count = text.split(from).size - 1
            if (count == 0) report(act, AppLang.t("«$from» پیدا نشد", "“$from” wasn't found"))
            else {
                snapshot(box)
                var i = text.lastIndexOf(from)
                while (i >= 0) {
                    box.text?.replace(i, i + from.length, to)
                    i = if (i >= from.length) text.lastIndexOf(from, i - from.length) else -1
                }
                report(act, AppLang.t("$count مورد جایگزین شد", "$count replaced"))
            }
            return
        }
        fun add(s: String) {
            snapshot(box)
            insert(s)
            report(act, AppLang.t("نوشته شد: $s", "Typed: $s"))
        }
        fun step(by: Int) {
            val list = sentences(text)
            if (list.isEmpty()) return report(act, empty)
            sentenceIndex = (if (sentenceIndex < 0) 0 else sentenceIndex + by).coerceIn(0, list.lastIndex)
            read(list[sentenceIndex])
        }
        fun now(pattern: String) = android.icu.text.SimpleDateFormat(
            pattern, android.icu.util.ULocale("fa_IR@calendar=persian")
        ).format(java.util.Date())

        when (parse(spoken)) {
            Command.UNDO -> history.removeLastOrNull()?.let {
                box.text?.replace(0, box.length(), it)
                box.setSelection(box.length())
                report(act, AppLang.t("برگردانده شد", "Undone"))
            } ?: report(act, AppLang.t("چیزی برای برگرداندن نیست", "Nothing to undo"))
            Command.NEXT -> step(1)
            Command.PREVIOUS -> step(-1)
            Command.SPELL -> read(spell(lastWord(text)))
            Command.DOT -> add(".")
            Command.COMMA -> add("،")
            Command.QUESTION -> add("؟")
            Command.EXCLAIM -> add("!")
            Command.COLON -> add(":")
            Command.TIME -> add(now("HH:mm"))
            Command.DATE -> add(now("d MMMM y"))
            Command.SIGNATURE -> signature(act).let {
                if (it.isBlank()) report(act, AppLang.t("هنوز امضایی ذخیره نکرده‌اید", "No signature saved yet")) else add(it)
            }
            Command.KEYBOARD -> {
                box.requestFocus()
                box.performClick()
            }
            Command.DICTIONARY -> act.startActivity(android.content.Intent(
                act, com.example.persianfontkeyboard.dictionary.DictionaryHubActivity::class.java))
            Command.TRANSLATE -> com.example.persianfontkeyboard.translate.TranslateQuick.run(act, box, "editor")
            Command.COPY -> if (text.isBlank()) report(act, empty) else {
                (act.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                    .setPrimaryClip(android.content.ClipData.newPlainText("text", text))
                report(act, AppLang.t("رونوشت شد", "Copied"))
            }
            Command.SHARE -> if (text.isBlank()) report(act, empty) else act.startActivity(
                android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND)
                    .setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, text), null))
            Command.READ_ALL -> read(text)
            Command.READ_SENTENCE -> read(lastSentence(text))
            Command.READ_WORD -> read(lastWord(text))
            Command.DELETE_WORD -> if (text.isBlank()) report(act, empty) else {
                val word = lastWord(text)
                snapshot(box)
                box.text?.delete(lastWordStart(text), text.length)
                box.setSelection(box.length())
                report(act, AppLang.t("پاک شد: $word", "Deleted: $word"))
            }
            Command.CLEAR -> AlertDialog.Builder(act)
                .setMessage(AppLang.t("همهٔ متن پاک شود؟", "Delete all the text?"))
                .setPositiveButton(AppLang.t("پاک کن", "Delete")) { _, _ ->
                    snapshot(box)
                    box.text?.clear()
                    report(act, AppLang.t("متن پاک شد", "Text cleared"))
                }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                .showPersian()
            Command.NEW_LINE -> {
                insert("\n")
                report(act, AppLang.t("خط جدید", "New line"))
            }
            Command.COUNT -> report(act, AppLang.t(
                "${wordCount(text)} واژه و ${text.length} نویسه", "${wordCount(text)} words, ${text.length} characters"))
            Command.HELP -> report(act, help())
            null -> report(act, AppLang.t("فرمان «$spoken» شناخته نشد. ", "Unknown command “$spoken”. ") + help())
        }
    }
}
