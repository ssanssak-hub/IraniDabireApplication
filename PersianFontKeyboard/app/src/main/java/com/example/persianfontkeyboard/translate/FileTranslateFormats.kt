package com.example.persianfontkeyboard.translate

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.IOException
import java.util.Locale

/**
 * قالب‌دانیِ «ترجمهٔ فایل»: فقط متنِ داخل فایل ترجمه می‌شود و ساختار می‌ماند.
 *  • srt: شمارهٔ بلوک و زمان‌ها دست‌نخورده، فقط متن هر زیرنویس ترجمه می‌شود.
 *  • json: کلیدها دست‌نخورده، فقط مقدارهای متنی ترجمه می‌شوند (فایل‌های زبان پروژه‌ها).
 *  • سایر متن‌ها: بخش‌بخش بر مرز بندها.
 * این‌ها بدون وابستگی به اندروید نوشته شده‌اند تا آزمون واحد شوند؛ [tr] هر تکه را ترجمه می‌کند.
 */
object FileTranslateFormats {

    /** متن ساده را به بخش‌های حدود [limit] نویسه‌ای بر مرز بندها می‌شکند. */
    fun splitText(all: String, limit: Int = 2500): List<String> {
        val parts = ArrayList<String>()
        val cur = StringBuilder()
        for (p in all.replace("\r\n", "\n").split(Regex("\\n\\s*\\n"))) {
            if (cur.isNotEmpty() && cur.length + p.length > limit) {
                parts.add(cur.toString())
                cur.setLength(0)
            }
            if (cur.isNotEmpty()) cur.append("\n\n")
            cur.append(p)
        }
        if (cur.isNotBlank()) parts.add(cur.toString())
        return parts
    }

    /** خط‌های شکستهٔ PDF را به بند تبدیل می‌کند (برای ترجمهٔ بهتر). */
    fun reflow(t: String): String =
        t.split(Regex("\\n\\s*\\n")).joinToString("\n\n") { it.replace(Regex("\\s*\\n\\s*"), " ").trim() }.trim()

    fun ext(name: String): String =
        if ('.' in name) name.substringAfterLast('.').lowercase(Locale.ROOT) else ""

    fun baseName(name: String): String = name.substringBeforeLast('.', name)

    /** پسوند فایل خروجی. PDF به مارک‌داون تبدیل می‌شود؛ srt و json در حالت جدا همان‌ها می‌مانند. */
    fun outExt(srcExt: String, merged: Boolean): String = when {
        srcExt == "pdf" -> "md"
        merged && (srcExt == "srt" || srcExt == "vtt") -> "txt"   // چند زیرنویس پشت هم، زمان‌بندی معنا ندارد
        srcExt == "pot" -> "po"
        srcExt in setOf("txt", "md", "srt", "json", "csv", "tsv", "vtt", "log", "xml", "po") -> srcExt
        else -> "txt"
    }

    // ───────── SRT ─────────

    /** هر بلوک زیرنویس: خط‌های شمارنده/زمان نگه داشته می‌شوند و فقط متن ترجمه می‌شود. */
    suspend fun translateSrt(text: String, tr: suspend (String) -> String): String {
        val blocks = text.trimStart('\uFEFF').replace("\r\n", "\n").split(Regex("\\n{2,}")).filter { it.isNotBlank() }
        val out = ArrayList<String>(blocks.size)
        for (b in blocks) {
            val lines = b.split("\n")
            val ti = lines.indexOfFirst { "-->" in it }
            if (ti < 0 || ti == lines.size - 1) {
                out.add(b)
                continue
            }
            val body = lines.drop(ti + 1).joinToString("\n").trim()
            val translated = if (body.any { it.isLetter() }) tr(body).trim() else body
            out.add((lines.take(ti + 1) + translated).joinToString("\n"))
        }
        return out.joinToString("\n\n") + "\n"
    }

    // ───────── JSON ─────────

    /** آیا این مقدار متنی ارزش ترجمه دارد؟ (نه نشانی، نه عدد، نه خالی) */
    fun worthTranslating(s: String): Boolean {
        val t = s.trim()
        if (t.length < 2 || !t.any { it.isLetter() }) return false
        return !(t.startsWith("http://") || t.startsWith("https://") || t.startsWith("@"))
    }

    suspend fun translateJson(text: String, tr: suspend (String) -> String): String {
        val root = try {
            JSONTokener(text.trimStart('\uFEFF')).nextValue()
        } catch (e: Exception) {
            throw IOException("JSON: " + (e.message ?: ""))
        }
        return when (val out = walk(root, tr)) {
            is JSONObject -> out.toString(2)
            is JSONArray -> out.toString(2)
            else -> throw IOException("JSON")
        }
    }

    private suspend fun walk(v: Any?, tr: suspend (String) -> String): Any? = when (v) {
        is String -> if (worthTranslating(v)) tr(v) else v
        is JSONObject -> {
            val o = JSONObject()
            val iter = v.keys()
            val keys = ArrayList<String>()
            while (iter.hasNext()) keys.add(iter.next())
            for (k in keys) {
                // فراداده‌های ARB (کلیدهایی که با @ شروع می‌شوند) ترجمه نمی‌شوند
                o.put(k, if (k.startsWith("@")) v.opt(k) else walk(v.opt(k), tr))
            }
            o
        }
        is JSONArray -> {
            val a = JSONArray()
            for (i in 0 until v.length()) a.put(walk(v.opt(i), tr))
            a
        }
        else -> v
    }

    /** چند فایل JSON ترجمه‌شده ← یک JSON معتبر به‌شکل { "نام فایل": محتوا }. */
    fun mergeJson(parts: List<Pair<String, String>>): String {
        val o = JSONObject()
        for ((name, body) in parts) {
            val v: Any = try { JSONTokener(body).nextValue() ?: body } catch (_: Exception) { body }
            o.put(name, v)
        }
        return o.toString(2)
    }

    // ───────── ساخت فایل‌های خروجی ─────────

    /** ترجمهٔ یک فایل به یک زبان. */
    class Piece(val srcName: String, val lang: String, val text: String)

    /** قالب یکسان‌شدهٔ ورودی برای گروه‌بندی هنگام ادغام. */
    private fun canonical(e: String): String = when (e) { "markdown" -> "md"; "pot" -> "po"; else -> e }

    /**
     * فایل‌های خروجی را می‌سازد: [merge] خاموش = برای هر فایل و هر زبان یک فایل (نام.زبان.پسوند)؛
     * روشن = برای هر قالب و هر زبان فقط یک فایل (merged_قالب.زبان.پسوند).
     */
    fun assemble(pieces: List<Piece>, merge: Boolean): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        if (!merge) {
            for (p in pieces) out.add("${baseName(p.srcName)}.${p.lang}.${outExt(canonical(ext(p.srcName)), false)}" to p.text)
        } else {
            val groups = LinkedHashMap<Pair<String, String>, MutableList<Piece>>()
            for (p in pieces) groups.getOrPut(canonical(ext(p.srcName)) to p.lang) { ArrayList() }.add(p)
            for ((key, g) in groups) {
                val (fmt, lang) = key
                val e = outExt(fmt, true)
                val body = if (fmt == "json") {
                    mergeJson(g.map { it.srcName to it.text })
                } else if (fmt == "xml" && g.all { "<resources" in it.text }) {
                    mergeXml(g.map { it.srcName to it.text })
                } else if (fmt == "po") {
                    mergePo(g.map { it.text })
                } else {
                    g.joinToString("\n\n") { (if (e == "md") "# " + it.srcName else "=== " + it.srcName + " ===") + "\n\n" + it.text.trim() }
                }
                out.add("merged_${fmt.ifEmpty { "txt" }}.$lang.$e" to body)
            }
        }
        return uniqueNames(out)
    }

    /** نام‌های تکراری را با «_۲، _۳ …» پیش از پسوند یکتا می‌کند. */
    fun uniqueNames(files: List<Pair<String, String>>): List<Pair<String, String>> {
        val seen = HashMap<String, Int>()
        return files.map { (name, body) ->
            val n = (seen[name] ?: 0) + 1
            seen[name] = n
            if (n == 1) name to body
            else {
                val dot = name.lastIndexOf('.')
                (if (dot > 0) name.substring(0, dot) + "_" + n + name.substring(dot) else name + "_" + n) to body
            }
        }
    }

    // ───────── Android strings.xml ─────────

    private val STRING_TAG = Regex("(<string(\\s[^>]*)?>)(.*?)(</string>)", RegexOption.DOT_MATCHES_ALL)
    private val ENTITY_AHEAD = Regex("&(?:lt|gt|amp|quot|apos|#\\d+);")

    fun hasAndroidStrings(text: String): Boolean = STRING_TAG.containsMatchIn(text)

    private fun unescapeAndroid(s: String): String = s.replace("\\'", "'").replace("\\\"", "\"").replace("&amp;", "&")

    private fun escapeAndroid(s: String): String {
        val sb = StringBuilder()
        var i = 0
        var inTag = false
        // رشته‌ای که کلاً در گیومه است (برای حفظ فاصله‌ها) گیومه‌های دو سرش می‌ماند
        val wrapped = s.length > 1 && s.first() == '"' && s.last() == '"'
        while (i < s.length) {
            val c = s[i]
            // گیومهٔ ویژگی‌های برچسب‌ها (مثل <xliff:g id="x">) نباید دست بخورد
            if (c == '<' && i + 1 < s.length && (s[i + 1].isLetter() || s[i + 1] == '/')) inTag = true
            if (c == '>') inTag = false
            when {
                // اندروید گیومهٔ بدون «\» را حذف می‌کند
                c == '"' && !inTag && !(wrapped && (i == 0 || i == s.length - 1)) && (i == 0 || s[i - 1] != '\\') -> sb.append("\\\"")
                c == '&' && ENTITY_AHEAD.find(s, i)?.range?.first != i -> sb.append("&amp;")
                c == '\'' && (i == 0 || s[i - 1] != '\\') -> sb.append("\\'")
                else -> sb.append(c)
            }
            i++
        }
        return sb.toString()
    }

    /** فقط متن داخل <string> ترجمه می‌شود؛ translatable="false" و CDATA دست‌نخورده می‌مانند. */
    suspend fun translateAndroidXml(text: String, tr: suspend (String) -> String): String {
        val sb = StringBuilder()
        var last = 0
        for (m in STRING_TAG.findAll(text)) {
            sb.append(text, last, m.range.first)
            val inner = m.groupValues[3]
            val src = unescapeAndroid(inner)
            if ("translatable=\"false\"" in m.groupValues[2] || "<![CDATA[" in inner || !worthTranslating(src)) {
                sb.append(m.value)
            } else {
                sb.append(m.groupValues[1]).append(escapeAndroid(tr(src).trim())).append(m.groupValues[4])
            }
            last = m.range.last + 1
        }
        sb.append(text, last, text.length)
        return sb.toString()
    }

    /** چند strings.xml ترجمه‌شده ← یک <resources>؛ نام تکراری فقط یک‌بار می‌آید. */
    fun mergeXml(parts: List<Pair<String, String>>): String {
        val names = HashSet<String>()
        val sb = StringBuilder("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n")
        for ((file, body) in parts) {
            sb.append("    <!-- ").append(file.replace("--", "-")).append(" -->\n")
            for (m in STRING_TAG.findAll(body)) {
                val name = Regex("name=\"([^\"]*)\"").find(m.groupValues[2])?.groupValues?.get(1) ?: continue
                if (names.add(name)) sb.append("    ").append(m.value).append('\n')
            }
        }
        return sb.append("</resources>\n").toString()
    }

    // ───────── PO (gettext) ─────────

    private fun poQuoted(l: String): String {
        val a = l.indexOf('"')
        val b = l.lastIndexOf('"')
        return if (a >= 0 && b > a) PackText.unescapeC(l.substring(a + 1, b)) else ""
    }

    private fun poEscape(s: String): String = s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")

    /** msgid هر ورودی ترجمه و در msgstr نوشته می‌شود؛ سرآیند و جمع (msgid_plural) دست‌نخورده می‌مانند. */
    suspend fun translatePo(text: String, tr: suspend (String) -> String): String {
        val blocks = text.trimStart('\uFEFF').replace("\r\n", "\n").split(Regex("\\n{2,}")).filter { it.isNotBlank() }
        val out = ArrayList<String>(blocks.size)
        for (b in blocks) {
            val lines = b.split("\n")
            val idIdx = lines.indexOfFirst { it.startsWith("msgid ") || it.startsWith("msgid\"") }
            val strIdx = lines.indexOfFirst { it.startsWith("msgstr ") || it.startsWith("msgstr\"") }
            if (idIdx < 0 || strIdx < idIdx || lines.any { it.startsWith("msgid_plural") }) {
                out.add(b)
                continue
            }
            val id = StringBuilder(poQuoted(lines[idIdx]))
            for (i in idIdx + 1 until strIdx) if (lines[i].startsWith("\"")) id.append(poQuoted(lines[i]))
            val src = id.toString()
            if (src.isEmpty() || !worthTranslating(src)) {
                out.add(b)
                continue
            }
            val head = lines.take(strIdx).filterNot { it.startsWith("#, fuzzy") }
            val msgstr = "msgstr \"" + poEscape(tr(src).trim()) + "\""
            out.add((head + msgstr).joinToString("\n"))
        }
        return out.joinToString("\n\n") + "\n"
    }

    /** چند فایل PO ← یکی: سرآیند اولی می‌ماند و ورودی‌های هم‌msgid فقط یک‌بار می‌آیند. */
    fun mergePo(parts: List<String>): String {
        val seen = HashSet<String>()
        val out = ArrayList<String>()
        for ((fi, p) in parts.withIndex()) {
            for (b in p.replace("\r\n", "\n").split(Regex("\\n{2,}")).filter { it.isNotBlank() }) {
                val idLine = b.lines().firstOrNull { it.startsWith("msgid") && !it.startsWith("msgid_plural") } ?: ""
                if (idLine == "msgid \"\"" && b.contains("Content-Type")) {
                    if (fi == 0 && seen.add("header")) out.add(b)
                    continue
                }
                if (seen.add(b.lines().filter { it.startsWith("msgid") || it.startsWith("\"") }.take(6).joinToString("\n"))) out.add(b)
            }
        }
        return out.joinToString("\n\n") + "\n"
    }
}
