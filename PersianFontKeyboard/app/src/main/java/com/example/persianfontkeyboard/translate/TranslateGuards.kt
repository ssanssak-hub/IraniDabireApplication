package com.example.persianfontkeyboard.translate

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap

/**
 * حفظ «متغیرها» هنگام ترجمه: %s، %1$d، {name}، {{name}}، ${x}، تگ‌های HTML و &amp; پیش از ارسال به موتور
 * با نشانک امن عوض می‌شوند و بعد از ترجمه سر جایشان برمی‌گردند (وگرنه فایل زبان پروژه‌ها خراب می‌شود).
 */
object Placeholders {

    private val PATTERN = Regex(
        "%(?:\\d+\\$)?[-#+0,(]*\\d*(?:\\.\\d+)?[sdfxXoeEgGcb@]|%%" +
            "|\\{\\{[^{}\\n]{1,40}\\}\\}|\\$\\{[^{}\\n]{1,40}\\}|\\{[A-Za-z0-9_.:,\\- ]{1,40}\\}" +
            "|</?[A-Za-z][^<>\\n]{0,200}>|&(?:[A-Za-z]+|#\\d+);"
    )
    private val TOKEN = Regex("[Pp]\\s*[xX]\\s*(\\d+)\\s*[kK]")

    class Protected(val text: String, val items: List<String>)
    class Restored(val text: String, val complete: Boolean)

    fun protect(text: String): Protected {
        val items = ArrayList<String>()
        val out = PATTERN.replace(text) { m ->
            items.add(m.value)
            "Px${items.size - 1}k"
        }
        return Protected(out, items)
    }

    fun restore(text: String, items: List<String>): Restored {
        if (items.isEmpty()) return Restored(text, true)
        val seen = HashSet<Int>()
        val out = TOKEN.replace(text) { m ->
            val i = m.groupValues[1].toIntOrNull()
            if (i != null && i in items.indices) {
                seen.add(i)
                items[i]
            } else m.value
        }
        return Restored(out, seen.size == items.size)
    }
}

/** موتوری که به سقف/کلید نامعتبر خورده چند دقیقه کنار می‌رود تا هر تکه دوباره معطلش نشود. */
object EngineHealth {
    private val until = ConcurrentHashMap<String, Long>()

    fun coolDownMillis(msg: String?): Long {
        val m = (msg ?: "").lowercase(Locale.ROOT)
        return when {
            "429" in m || "limit" in m || "quota" in m || "too many" in m || "سقف" in m -> 5 * 60_000L
            "401" in m || "403" in m || "invalid token" in m || "کلید" in m -> 10 * 60_000L
            else -> 0L
        }
    }

    fun fail(id: String, msg: String?, now: Long = System.currentTimeMillis()) {
        val d = coolDownMillis(msg)
        if (d > 0) until[id] = now + d
    }

    fun ok(id: String) { until.remove(id) }

    fun cooling(id: String, now: Long = System.currentTimeMillis()): Boolean = (until[id] ?: 0L) > now

    fun reset() = until.clear()
}

/** شمارش تقریبی نویسه‌های ترجمه‌شدهٔ هر موتور آنلاین در ماه (مثلاً سهمیهٔ رایگان ۲ میلیون نویسهٔ مایکروسافت). */
object TranslateUsage {
    const val MS_FREE_MONTHLY = 2_000_000L

    fun monthKey(millis: Long): String {
        val c = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = millis }
        return String.format(Locale.US, "%04d-%02d", c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1)
    }

    private fun p(c: Context) = c.applicationContext.getSharedPreferences("translate_usage", Context.MODE_PRIVATE)

    fun add(c: Context, engine: String, chars: Int) {
        val k = monthKey(System.currentTimeMillis()) + "_" + engine
        val sp = p(c)
        sp.edit().putLong(k, sp.getLong(k, 0L) + chars).apply()
    }

    fun month(c: Context, engine: String): Long = p(c).getLong(monthKey(System.currentTimeMillis()) + "_" + engine, 0L)

    /** برآورد کلِ نویسه‌های یک فایل از روی حجم آن؛ فقط برای هشدار پیش از شروع. */
    fun estimateChars(ext: String, bytes: Long): Long = when (ext) {
        "pdf" -> bytes / 8
        "srt", "vtt", "json" -> bytes * 6 / 10
        else -> bytes * 10 / 16
    }
}

/** ذخیرهٔ بخش‌های تمام‌شدهٔ ترجمهٔ فایل‌ها تا بعد از قطع شدن بشود ادامه داد. */
class FileJobStore(root: File, val key: String) {
    private val dir = File(root, key)

    private fun id(name: String, lang: String): String = sha("$name\u0000$lang")

    fun save(p: FileTranslateFormats.Piece) {
        dir.mkdirs()
        val o = JSONObject().put("n", p.srcName).put("l", p.lang).put("t", p.text)
        File(dir, id(p.srcName, p.lang) + ".json").writeText(o.toString(), Charsets.UTF_8)
    }

    fun load(): Map<String, FileTranslateFormats.Piece> {
        val out = LinkedHashMap<String, FileTranslateFormats.Piece>()
        for (f in dir.listFiles().orEmpty()) {
            try {
                val o = JSONObject(f.readText(Charsets.UTF_8))
                out[o.getString("n") + "\u0000" + o.getString("l")] = FileTranslateFormats.Piece(o.getString("n"), o.getString("l"), o.getString("t"))
            } catch (_: Exception) { }
        }
        return out
    }

    fun clear() { dir.deleteRecursively() }

    companion object {
        fun sha(s: String): String =
            MessageDigest.getInstance("SHA-1").digest(s.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }.take(24)

        /** شناسهٔ کار: فهرست فایل‌ها + زبان مبدأ + زبان‌های مقصد + حالت دوزبانه. */
        fun keyOf(names: List<String>, from: String, langs: List<String>, both: Boolean): String =
            sha(names.joinToString("|") + "#" + from + "#" + langs.joinToString(",") + "#" + both)
    }
}
