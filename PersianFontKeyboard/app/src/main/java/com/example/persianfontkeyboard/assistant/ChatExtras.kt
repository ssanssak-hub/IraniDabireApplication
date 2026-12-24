package com.example.persianfontkeyboard.assistant

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.text.SpannableString
import android.text.Spanned
import android.text.method.LinkMovementMethod
import android.text.style.BackgroundColorSpan
import android.text.style.ClickableSpan
import android.view.View
import android.widget.ScrollView
import android.widget.TextView
import com.example.persianfontkeyboard.SpeechQuick
import java.io.File

/** خواندن جمله‌به‌جمله با لمس، و نقل‌قول از بخشی از پاسخ. */
object SentenceReader {
    fun show(act: Activity, text: String, quote: (String) -> Unit) {
        val parts = Regex("[^.!?؟\\n]+[.!?؟]*").findAll(text).filter { it.value.isNotBlank() }.toList()
        val span = SpannableString(text)
        val mark = BackgroundColorSpan(0x55FFC107)
        val view = TextView(act).apply { textSize = 17f; setPadding(40, 24, 40, 24); setTextIsSelectable(true) }
        var current = -1
        var turn = 0
        fun stop() { turn++; current = -1; SpeechQuick.stop() }
        fun read(i: Int) {
            stop()
            if (i >= parts.size || !view.isAttachedToWindow) return
            current = i
            val mine = turn
            span.setSpan(mark, parts[i].range.first, parts[i].range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            view.text = span
            SpeechQuick.speakHighlighted(act, parts[i].value, {}) { act.runOnUiThread { if (mine == turn) read(i + 1) } }
        }
        parts.forEachIndexed { i, m ->
            span.setSpan(object : ClickableSpan() {
                override fun onClick(widget: View) { if (current == i) stop() else read(i) }
                override fun updateDrawState(ds: android.text.TextPaint) {}
            }, m.range.first, m.range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        view.text = span
        view.movementMethod = LinkMovementMethod.getInstance()
        AlertDialog.Builder(act).setTitle("جمله‌ای را لمس کنید؛ لمس دوباره: توقف")
            .setView(ScrollView(act).apply { addView(view) })
            .setPositiveButton("نقل‌قول") { _, _ ->
                val a = minOf(view.selectionStart, view.selectionEnd)
                val b = maxOf(view.selectionStart, view.selectionEnd)
                val picked = if (a >= 0 && b > a) text.substring(a, b) else parts.getOrNull(current)?.value
                if (picked != null) quote(picked.trim().take(500))
            }
            .setNegativeButton("بستن", null)
            .setOnDismissListener { stop() }.show()
    }
}

/** سنجاق پاسخ‌ها و شخصیت دستیار. */
object ChatPrefs {
    private fun p(c: Context) = c.getSharedPreferences("assistant_extras", Context.MODE_PRIVATE)
    fun pins(c: Context) = p(c).getStringSet("pins", emptySet()).orEmpty().sorted()
    fun pin(c: Context, text: String, on: Boolean) {
        val set = pins(c).toMutableSet()
        if (on) set.add(text) else set.remove(text)
        p(c).edit().putStringSet("pins", set).apply()
    }

    val PERSONAS = listOf(
        "دستیار معمولی" to "",
        "معلم" to " مثل یک معلم صبور، ساده و با مثال توضیح بده.",
        "ویراستار" to " تو ویراستار دقیق فارسی هستی؛ متن را بهتر کن و دلیل تغییرهای مهم را کوتاه بگو.",
        "راهنمای سفر" to " تو راهنمای سفر هستی؛ پیشنهاد عملی و مرحله‌به‌مرحله بده.",
        "کارشناس خط‌های باستانی" to " تو کارشناس خط‌ها و زبان‌های باستانی ایران هستی؛ اگر مطمئن نیستی صریح بگو."
    )
    fun persona(c: Context) = p(c).getInt("persona", 0).coerceIn(0, PERSONAS.lastIndex)
    fun setPersona(c: Context, i: Int) = p(c).edit().putInt("persona", i).apply()
}

/** پوشهٔ دانش شخصی: متن فایل‌ها روی گوشی می‌ماند و بخش‌های مرتبط به پرسش داده می‌شود. */
object Knowledge {
    private fun dir(c: Context) = File(c.noBackupFilesDir, "assistant_knowledge").apply { mkdirs() }
    fun files(c: Context): List<File> = dir(c).listFiles().orEmpty().sortedBy { it.name }

    fun add(c: Context, a: AttachReader.Attachment) {
        val name = a.text.substringBefore('\n').substringBeforeLast(" (").replace('/', '_').take(80)
        File(dir(c), name).writeText(a.text.substringAfter('\n').take(200_000))
    }

    /** نام فایل‌ها و بخش‌های مرتبط؛ اگر چیزی مرتبط نبود null. */
    fun find(c: Context, question: String, max: Int = 1500): Pair<List<String>, String>? {
        val words = question.split(Regex("[\\s؟?!.،,:]+")).filter { it.length > 2 }.map { it.lowercase() }.toSet()
        val best = files(c).flatMap { f -> f.readText().chunked(500).map { f.name to it } }
            .map { it to words.count { w -> w in it.second.lowercase() } }
            .filter { it.second > 0 }.sortedByDescending { it.second }.take(max / 500).map { it.first }
        if (best.isEmpty()) return null
        return best.map { it.first }.distinct() to best.joinToString("\n") { "[فایل ${it.first}] ${it.second}" }
    }
}
