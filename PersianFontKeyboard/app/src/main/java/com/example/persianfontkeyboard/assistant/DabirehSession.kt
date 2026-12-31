package com.example.persianfontkeyboard.assistant

import com.example.persianfontkeyboard.physical.showPersian
import android.app.Activity
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import com.example.persianfontkeyboard.wordgame.learn.DabirehCore
import com.example.persianfontkeyboard.wordgame.learn.LearnSettings

/** گفت‌وگوی چندجمله‌ای دبیره: املا، اصلاح تلفظ، تبدیل متن انتخاب‌شده و پیشنهاد اعراب. */
class DabirehSession(
    private val act: Activity,
    private val editor: () -> EditText?,
    private val write: (String, Boolean) -> Unit,
    private val undoWrite: () -> Boolean
) {
    private var mode = false
    private var last: DabirehWrite.Result? = null
    private var written = false
    private var waiting = false
    private var replaced: Replaced? = null
    private class Replaced(val field: EditText, val start: Int, val old: String, val new: String)

    private val begin = Regex("^شروع (?:نوشتن|املا(?:ی)?) (?:(?:به|با) )?" + DabirehParse.KEY + "$")
    private val selection = Regex("^(?:این(?:و| را| رو)?|متن انتخاب[\\s\u200c]?شده(?: را| رو)?) (?:(?:به|با) )?" +
        DabirehParse.KEY + " (?:کن|بنویس|تبدیل کن)$")
    private val persianWords = Regex("[\u0621-\u0655\u067E\u0686\u0698\u06A9\u06AF\u06CC\u200c\uE002\uE003\uE004]+")

    val busy get() = mode || waiting

    fun reset() { mode = false; waiting = false }

    fun handle(raw: String): Reply? {
        if (!DabirehWrite.enabled(act)) { reset(); return null }
        val s = DabirehParse.unify(raw)
        waiting = false
        correction(s)?.let { return it }
        if (mode) return dictate(s, raw.trim())
        if (begin.matches(s)) { mode = true; return Reply("املای دبیره؛ برای پایان: «پایان نوشتن»", true) }
        if (selection.matches(s)) return convertSelection()
        if (s == "این را فارسی کن" || s == "اینو فارسی کن") return undo() ?: Reply("متن تبدیل‌شده‌ای نیست")
        DabirehWrite.lastResult = null
        var ok = false
        val reply = DabirehWrite.handle(act, raw) { write(it, true); ok = true } ?: return null
        val r = DabirehWrite.lastResult ?: return reply
        replaced = null
        return ask(r, ok, reply.message)
    }

    private fun ask(r: DabirehWrite.Result, ok: Boolean, message: String): Reply {
        last = r
        written = ok
        if (!r.guessed) return Reply(message, mode, spoken = r.persian)
        waiting = true
        suggest(r.persian)
        return Reply("$message\nدرست است؟ بگویید «درسته» یا «درستش …»", true, spoken = "${r.persian}. درست است؟")
    }

    private fun dictate(s: String, raw: String): Reply {
        if (s == "پایان نوشتن" || s == "تمام نوشتن") { mode = false; return Reply("نوشتن تمام شد") }
        return runCatching {
            when (s) {
                "نقطه" -> { write(".", false); Reply("…", true) }
                "خط بعد", "سطر بعد" -> { write("\n", false); Reply("…", true) }
                else -> {
                    val r = DabirehWrite.convert(act, raw)
                    DabirehWrite.remember(act, r)
                    write(r.keys, true)
                    replaced = null
                    if (r.guessed) ask(r, true, r.message) else { last = r; written = true; Reply("…", true) }
                }
            }
        }.getOrElse { mode = false; Reply(it.message ?: "نوشته نشد") }
    }

    private fun correction(s: String): Reply? {
        val r = last ?: return null
        if (s == "درسته" || s == "درست است" || s == "بله درسته") {
            DabirehWrite.saveSay(act, r.persian, "@" + r.keys)
            last = null
            return Reply("یاد گرفتم", mode)
        }
        val said = Regex("^(?:درستش|تلفظش) (.+)$").find(s)?.groupValues?.get(1)?.trim() ?: return null
        if (DabirehCore.isArabicScript(said) && DabirehCore.stripMarks(said) != DabirehCore.stripMarks(r.persian))
            return Reply("همان واژه را با اعراب یا لاتین بگویید", true).also { waiting = true }
        DabirehWrite.saveSay(act, r.persian, said)
        val fixed = DabirehWrite.convert(act, r.persian)
        DabirehWrite.remember(act, fixed)
        if (written && undoWrite()) runCatching { write(fixed.keys, true) }
        last = fixed
        return Reply("اصلاح و ذخیره شد: " + fixed.keys, mode, spoken = fixed.persian)
    }

    private fun convertSelection(): Reply {
        val field = editor() ?: return Reply("کادر متنی پیدا نشد")
        val a = minOf(field.selectionStart, field.selectionEnd)
        val b = maxOf(field.selectionStart, field.selectionEnd)
        if (a < 0 || a == b) return Reply("اول متنی را انتخاب کنید")
        val old = field.text.substring(a, b)
        var guessed = 0
        val joined = if (LearnSettings.shenaseRule(act)) DabirehCore.joinShenase(old) else old
        LearnSettings.loadKnown(act)
        val dropped = DabirehCore.markYe(joined, LearnSettings.exceptionMap(act))
        val source = if (LearnSettings.ezafeRule(act)) DabirehCore.markEzafe(dropped) else dropped
        val new = persianWords.replace(source) {
            val r = DabirehWrite.convert(act, it.value)
            DabirehWrite.remember(act, r)
            if (r.guessed) guessed++
            r.keys
        }
        field.text.replace(a, b, new)
        replaced = Replaced(field, a, old, new)
        last = null
        return Reply("تبدیل شد" + (if (guessed > 0) "؛ مصوت‌های $guessed واژه حدسی است" else "") + ". برای بازگشت: «برگردون»", spoken = old)
    }

    /** بازگرداندن متن انتخاب‌شده؛ null یعنی آخرین کار تبدیل انتخاب نبوده. */
    fun undo(): Reply? {
        val x = replaced ?: return null
        replaced = null
        val end = x.start + x.new.length
        if (end > x.field.text.length || x.field.text.substring(x.start, end) != x.new) return null
        x.field.text.replace(x.start, end, x.old)
        return Reply("به فارسی برگشت")
    }

    /** مدل داخل برنامه فقط پیشنهاد می‌دهد؛ بدون تأیید کاربر ذخیره نمی‌شود. */
    private fun suggest(word: String) {
        val app = act.applicationContext
        if (' ' in word || !AssistantPrefs.flag(app, "useModel", false) || !AiModel.file(app).exists()) return
        AiRuntime.executor.execute {
            val said = runCatching {
                AiRuntime.ask(app, "فقط همان واژهٔ فارسی را با اعراب کامل بنویس. هیچ توضیحی نده.", word).trim()
            }.getOrNull() ?: return@execute
            if (said == word || DabirehCore.stripMarks(said) != DabirehCore.stripMarks(word)) return@execute
            act.runOnUiThread {
                if (!act.isFinishing) runCatching {
                    AlertDialog.Builder(act)
                        .setMessage("پیشنهاد مدل (شاید اشتباه باشد): $said\n" + DabirehCore.persianToKeys(said))
                        .setPositiveButton("درست است، ذخیره کن") { _, _ -> DabirehWrite.saveSay(app, word, said) }
                        .setNegativeButton("نه", null).showPersian()
                }
            }
        }
    }
}
