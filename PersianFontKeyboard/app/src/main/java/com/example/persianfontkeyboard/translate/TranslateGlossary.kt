package com.example.persianfontkeyboard.translate

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * واژه‌نامهٔ اصطلاحات ثابت: هر جا «src» در متن باشد، در ترجمه به زبان «to» همیشه «dst» نوشته می‌شود
 * (نام‌های باستانی، اصطلاح‌های دبیره‌شناسی …). هوش مصنوعی آن را در دستور می‌گیرد و موتورهای دیگر با نشانک جایگزین می‌کنند.
 */
object TranslateGlossary {

    class Term(val src: String, val dst: String, val to: String)

    private const val FILE = "translate_glossary.json"
    private val lock = Any()
    private var cache: MutableList<Term>? = null

    /** دستور واژه‌نامه برای هوش مصنوعی در ترجمهٔ جاری (توسط [TranslateEngine] تنظیم می‌شود). */
    @Volatile
    var hint: String = ""

    private fun file(ctx: Context) = File(ctx.applicationContext.filesDir, FILE)

    private fun load(ctx: Context): MutableList<Term> {
        cache?.let { return it }
        val l = ArrayList<Term>()
        try {
            val f = file(ctx)
            if (f.exists()) {
                val a = JSONArray(f.readText(Charsets.UTF_8))
                for (i in 0 until a.length()) {
                    val o = a.optJSONObject(i) ?: continue
                    l.add(Term(o.optString("s"), o.optString("d"), o.optString("t")))
                }
            }
        } catch (_: Exception) {
        }
        cache = l
        return l
    }

    private fun save(ctx: Context) {
        try {
            val a = JSONArray()
            for (t in cache ?: return) a.put(JSONObject().put("s", t.src).put("d", t.dst).put("t", t.to))
            // اول فایل موقت، بعد جایگزینی؛ تا بسته‌شدن ناگهانی برنامه داده را خالی نکند
            val tmp = File(file(ctx).path + ".tmp")
            tmp.writeText(a.toString(), Charsets.UTF_8)
            tmp.renameTo(file(ctx))
        } catch (_: Exception) {
        }
    }

    fun all(ctx: Context): List<Term> = synchronized(lock) { load(ctx).toList() }

    fun add(ctx: Context, src: String, dst: String, to: String) {
        val s = src.trim()
        val d = dst.trim()
        if (s.isEmpty() || d.isEmpty()) return
        synchronized(lock) {
            val l = load(ctx)
            l.removeAll { it.src.equals(s, true) && it.to == to }
            l.add(0, Term(s, d, to))
            save(ctx)
        }
    }

    fun remove(ctx: Context, t: Term) = synchronized(lock) {
        load(ctx).remove(t)
        save(ctx)
    }

    /** ورود گروهی: هر خط «اصطلاح = معادل». */
    fun importLines(ctx: Context, text: String, to: String): Int {
        var n = 0
        for (line in text.lines()) {
            val i = line.indexOf('=').takeIf { it > 0 } ?: line.indexOf('\t').takeIf { it > 0 } ?: continue
            val s = line.substring(0, i).trim()
            val d = line.substring(i + 1).trim()
            if (s.isNotEmpty() && d.isNotEmpty()) {
                add(ctx, s, d, to)
                n++
            }
        }
        return n
    }

    fun exportLines(ctx: Context): String = all(ctx).joinToString("\n") { "${it.src} = ${it.dst}   [${it.to}]" }

    /** اصطلاح‌هایی که در این متن هستند و برای زبان مقصد تعریف شده‌اند (طولانی‌ترین اول). */
    fun matches(ctx: Context, text: String, to: String): List<Term> =
        all(ctx).filter { it.to == to && termRegex(it.src).containsMatchIn(text) }.sortedByDescending { it.src.length }

    private val NO_SPACE_SCRIPT = Regex("[\\u0E00-\\u0EFF\\u1000-\\u109F\\u1780-\\u17FF\\u3040-\\u30FF\\u3400-\\u9FFF\\uAC00-\\uD7AF]")

    /** اصطلاح فقط به‌صورت واژهٔ کامل پیدا می‌شود («art» داخل «part» نه)؛ خط‌های بی‌فاصله استثنا هستند. */
    fun termRegex(src: String): Regex {
        val e = Regex.escape(src)
        val pattern = if (NO_SPACE_SCRIPT.containsMatchIn(src)) e else "(?<![\\p{L}\\p{M}\\p{N}])$e(?![\\p{L}\\p{M}\\p{N}])"
        return Regex(pattern, RegexOption.IGNORE_CASE)
    }

    private fun token(i: Int) = "Qx${i}z"

    /** نشانک‌گذاری اصطلاح‌ها پیش از ارسال به موتورهای غیر هوش مصنوعی. */
    fun protect(text: String, terms: List<Term>): String {
        var out = text
        for ((i, t) in terms.withIndex()) out = out.replace(termRegex(t.src), token(i))
        return out
    }

    /** برگرداندن معادل اصطلاح‌ها به‌جای نشانک‌ها بعد از ترجمه. */
    fun restore(text: String, terms: List<Term>): String {
        var out = text
        for ((i, t) in terms.withIndex()) out = out.replace(Regex("Q\\s*x\\s*$i\\s*z", RegexOption.IGNORE_CASE), t.dst)
        return out
    }

    fun hintFor(terms: List<Term>): String =
        if (terms.isEmpty()) "" else "Always translate these terms exactly as given: " + terms.joinToString("; ") { "\"${it.src}\" → \"${it.dst}\"" } + "."
}
