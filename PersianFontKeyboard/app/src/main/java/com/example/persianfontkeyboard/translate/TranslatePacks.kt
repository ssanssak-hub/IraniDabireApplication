package com.example.persianfontkeyboard.translate

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.Xml
import com.example.persianfontkeyboard.AppLang
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.IOException
import java.text.Normalizer
import java.util.Locale
import java.util.UUID

/**
 * «بسته‌های ترجمهٔ کاربر»: فایل‌هایی که کاربر خودش اضافه می‌کند یا از GitHub / Hugging Face می‌گیرد
 * (دیکشنری دوزبانه، حافظهٔ ترجمه TMX، فایل‌های PO، فایل‌های زبان پروژه‌های دیگر مثل en.json + fa.json یا strings.xml).
 * هر بسته به یک جدول SQLite تبدیل می‌شود و موتور [UserPackEngine] کاملاً آفلاین از آن ترجمه می‌دهد.
 *
 * توجه: این بسته‌ها «حافظهٔ ترجمه / دیکشنری» هستند (جمله یا واژهٔ دقیق)، نه مدل عصبی.
 * مدل‌های عصبی (GGUF، ONNX، CTranslate2) در برنامه اجرا نمی‌شوند؛ برای آنها از موتور LibreTranslate
 * یا «هوش مصنوعی شخصی» روی سرور خودتان استفاده کنید.
 */

/** نتیجهٔ خواندن یک فایل. */
sealed class PackParsed {
    /** فایل خودش جفت (مبدأ، مقصد) دارد. [from] و [to] اگر از خود فایل معلوم بود. */
    class Pairs(val items: List<Pair<String, String>>, val from: String?, val to: String?) : PackParsed()

    /** فایل زبان تک‌زبانه (کلید ← متن)؛ برای ساخت جفت باید فایل زبان مقابل هم باشد. */
    class Keys(val map: Map<String, String>, val lang: String?) : PackParsed()

    /** فایل بزرگ جدول‌مانند که جریانی (خط‌به‌خط) وارد پایگاه می‌شود؛ [file] تا پایان افزودن باید بماند. */
    class Stream(val file: File, val from: String?, val to: String?, val sample: List<Pair<String, String>>) : PackParsed()

    /** فایل متنیِ بزرگ «هر خط یک جمله»؛ با فایل مقابلش جریانی جفت می‌شود. */
    class Lines(val file: File, val lang: String?) : PackParsed()
}

class TPack(
    val id: String,
    val name: String,
    val from: String,
    val to: String,
    val both: Boolean,
    val count: Int,
    val source: String,
    val addedAt: Long,
    val enabled: Boolean,
    /** حجم تقریبی متن‌ها (بایت)؛ ۰ = نامعلوم (بستهٔ قدیمی). */
    val bytes: Long = 0L,
    /** نشانی‌های دانلود (هر کدام در یک خط)؛ خالی = از گوشی بوده و به‌روزرسانی ندارد. */
    val origin: String = ""
)

/** ابزارهای متنی خالص (بدون اندروید؛ قابل آزمایش واحد). */
object PackText {

    private val MARKS = Regex("[\\u064B-\\u065F\\u0670\\u0640\\u200C\\u200D\\u200E\\u200F]")
    private val SPACES = Regex("\\s+")
    private const val EDGE = " \t\r\n.,!?;:\"'()[]{}«»“”‘’…،؛؟۔-–—"

    /** شکل یکسان‌شدهٔ متن برای جستجو: حروف عربی→فارسی، بدون اعراب و نیم‌فاصله، کوچک‌حرف، بدون علامت لبه. */
    fun norm(s: String): String {
        var t = Normalizer.normalize(s, Normalizer.Form.NFKC)
        t = MARKS.replace(t, "")
        t = t.replace('ي', 'ی').replace('ك', 'ک')
        t = SPACES.replace(t, " ").trim().lowercase(Locale.ROOT)
        return t.trim { it in EDGE }
    }

    private val ISO3 = mapOf(
        "eng" to "en", "fas" to "fa", "per" to "fa", "pes" to "fa", "ara" to "ar", "tur" to "tr", "rus" to "ru",
        "deu" to "de", "ger" to "de", "fra" to "fr", "fre" to "fr", "spa" to "es", "ita" to "it", "por" to "pt",
        "zho" to "zh", "chi" to "zh", "jpn" to "ja", "kor" to "ko", "hin" to "hi", "urd" to "ur", "heb" to "he"
    )

    private val GENERIC = setOf(
        "source", "target", "src", "dst", "from", "to", "text", "translation", "word", "meaning", "term",
        "original", "key", "value", "lang1", "lang2"
    )

    /** کد زبان از یک واژه («fa»، «Persian»، «farsi»، «eng»)؛ نبود = null. */
    fun langFromWord(w: String): String? {
        val x = w.trim().lowercase(Locale.ROOT).replace('_', '-').substringBefore('-')
        if (x.isEmpty()) return null
        if (x == "farsi") return "fa"
        ISO3[x]?.let { return it }
        TranslateLangs.find(x)?.let { return it.code }
        return TranslateLangs.all.firstOrNull { it.en.equals(x, ignoreCase = true) }?.code
    }

    /** زبان‌هایی که در نام فایل یا مسیر آمده (به ترتیب)، مثل «en-fa.tsv» یا «values-fa/strings.xml». */
    fun guessLangs(name: String): List<String> {
        val out = ArrayList<String>()
        for (tok in name.substringBeforeLast('.').split(Regex("[^A-Za-z]+"))) {
            if (tok.length !in 2..3) continue
            val c = langFromWord(tok) ?: continue
            if (c !in out) out.add(c)
        }
        return out
    }

    fun splitCsvLine(line: String, d: Char): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        var q = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                q && ch == '"' && i + 1 < line.length && line[i + 1] == '"' -> { sb.append('"'); i++ }
                ch == '"' -> q = !q
                !q && ch == d -> { out.add(sb.toString()); sb.setLength(0) }
                else -> sb.append(ch)
            }
            i++
        }
        out.add(sb.toString())
        return out
    }

    /** برنامهٔ خواندن یک فایل جدول‌مانند: خط چطور بریده شود، سرستون دارد یا نه، و زبان‌ها اگر از سرستون معلوم بود. */
    class DelimPlan(val cut: (String) -> List<String>, val skipHeader: Boolean, val from: String?, val to: String?)

    /** از چند خط نخست (حداکثر ۳۰ تا استفاده می‌شود) قالب فایل را تشخیص می‌دهد. */
    fun planDelimited(lines: List<String>): DelimPlan {
        if (lines.isEmpty()) throw IOException(AppLang.t("فایل خالی است.", "The file is empty."))
        val sample = lines.take(30)
        val cut: (String) -> List<String> = when {
            sample.any { '\t' in it } -> { l -> l.split('\t') }
            sample.all { " ||| " in it } -> { l -> l.split(" ||| ") }
            sample.all { " = " in it } -> { l -> listOf(l.substringBefore(" = "), l.substringAfter(" = ")) }
            sample.all { it.count { c -> c == '|' } == 1 } -> { l -> l.split('|') }
            sample.all { ';' in it } -> { l -> splitCsvLine(l, ';') }
            sample.all { ',' in it } -> { l -> splitCsvLine(l, ',') }
            sample.all { it.trim().count { c -> c == ' ' } == 1 } -> { l -> l.trim().split(' ') }
            else -> throw IOException(
                AppLang.t(
                    "قالب فایل شناخته نشد. هر خط باید «مبدأ ⇥ مقصد» (Tab)، «مبدأ,مقصد» یا «مبدأ = مقصد» باشد.",
                    "The file format wasn't recognized. Each line must be “source<Tab>target”, “source,target” or “source = target”."
                )
            )
        }
        var fromL: String? = null
        var toL: String? = null
        var skip = false
        val head = cut(lines[0]).map { it.trim() }
        if (head.size >= 2) {
            val a = head[0].lowercase(Locale.ROOT)
            val b = head[1].lowercase(Locale.ROOT)
            val la = langFromWord(a)
            val lb = langFromWord(b)
            val generic = (a in GENERIC || la != null) && (b in GENERIC || lb != null)
            if (generic && (la != null || lb != null || a in GENERIC)) {
                skip = true
                fromL = la
                toL = lb
            }
        }
        return DelimPlan(cut, skip, fromL, toL)
    }

    /** دو سلول نخست یک خط ← جفت (بدون نقل‌قول و فاصلهٔ کناری)؛ ناقص = null. */
    fun pairOfCells(c: List<String>): Pair<String, String>? {
        if (c.size < 2) return null
        val s = c[0].trim().trim('"')
        val d = c[1].trim().trim('"')
        if (s.isEmpty() || d.isEmpty()) return null
        return s to d
    }

    /** فایل جدول‌مانند (TSV، CSV، «الف = ب»، «الف ||| ب»، «واژه ترجمه»). */
    fun parseDelimited(text: String, maxRows: Int): PackParsed.Pairs {
        val lines = text.trimStart('\uFEFF').lineSequence().map { it.trimEnd('\r') }
            .filter { it.isNotBlank() && !it.startsWith("#") }.toList()
        if (lines.isEmpty()) throw IOException(AppLang.t("فایل خالی است.", "The file is empty."))
        val plan = planDelimited(lines)
        val items = ArrayList<Pair<String, String>>()
        for (i in (if (plan.skipHeader) 1 else 0) until lines.size) {
            val p = pairOfCells(plan.cut(lines[i])) ?: continue
            items.add(p)
            if (items.size >= maxRows) break
        }
        return PackParsed.Pairs(items, plan.from, plan.to)
    }

    /** دو فایل زبان با کلید یکسان ← جفت‌ها (فقط کلیدهای مشترک). */
    fun mergeKeys(a: Map<String, String>, b: Map<String, String>): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        for ((k, va) in a) {
            val vb = b[k] ?: continue
            if (va.isBlank() || vb.isBlank() || va == vb) continue
            out.add(va to vb)
        }
        return out
    }

    fun unescapeC(s: String): String {
        if ('\\' !in s) return s
        val sb = StringBuilder()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                val n = s[i + 1]
                when (n) {
                    'n' -> { sb.append('\n'); i += 2 }
                    't' -> { sb.append('\t'); i += 2 }
                    'r' -> { i += 2 }
                    '"', '\'', '\\', '@', '?' -> { sb.append(n); i += 2 }
                    'u' -> {
                        val hex = if (i + 6 <= s.length) s.substring(i + 2, i + 6) else ""
                        val v = hex.toIntOrNull(16)
                        if (v != null) { sb.append(v.toChar()); i += 6 } else { sb.append(c); i++ }
                    }
                    else -> { sb.append(n); i += 2 }
                }
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString()
    }
}

/** خواندن قالب‌های فایل (از روی گوشی یا دانلودشده). */
object PackParser {

    const val MAX_FILE_BYTES = 80L * 1024 * 1024
    const val MAX_ENTRIES = 800_000

    /** فایل‌های جدول‌مانند بزرگ‌تر از این جریانی خوانده می‌شوند (کم‌مصرف برای حافظه). */
    const val STREAM_THRESHOLD = 12L * 1024 * 1024
    const val MAX_STREAM_BYTES = 600L * 1024 * 1024
    const val STREAM_MAX_ENTRIES = 4_000_000

    val EXTENSIONS = setOf("tsv", "csv", "txt", "tab", "json", "arb", "tmx", "po", "pot", "properties", "xml")

    /** پسوندهایی که در مرورگر مخزن نشان داده می‌شوند: قالب‌های بالا + آرشیو. */
    val LIST_EXTENSIONS = EXTENSIONS + setOf("zip", "gz")

    private val STREAMABLE = setOf("tsv", "csv", "txt", "tab")

    fun ext(name: String): String = name.substringAfterLast('.', "").lowercase(Locale.ROOT)

    /**
     * مثل [parse]، ولی فایل جدول‌مانندِ بزرگ (تا ۶۰۰ مگابایت) را نمی‌خواند و فقط «برنامهٔ جریانی» برمی‌گرداند:
     * [PackParsed.Stream] برای TSV/CSV، یا [PackParsed.Lines] برای فایل «هر خط یک جمله».
     * فایل‌های جریانی باید تا پایان افزودن نگه داشته شوند.
     */
    fun parseOrStream(file: File, displayName: String): PackParsed {
        val len = file.length()
        if (len > MAX_STREAM_BYTES) throw IOException(AppLang.t("فایل بیش از ۶۰۰ مگابایت است.", "The file is larger than 600 MB."))
        val e = ext(displayName)
        if (len > STREAM_THRESHOLD && e in STREAMABLE) {
            val head = PackStream.head(file)
            if (head.isEmpty()) throw IOException(AppLang.t("فایل خالی است.", "The file is empty."))
            return try {
                val plan = PackText.planDelimited(head)
                val sample = head.drop(if (plan.skipHeader) 1 else 0).mapNotNull { PackText.pairOfCells(plan.cut(it)) }
                PackParsed.Stream(file, plan.from, plan.to, sample)
            } catch (ex: IOException) {
                if (e == "txt") PackParsed.Lines(file, PackText.guessLangs(displayName).firstOrNull()) else throw ex
            }
        }
        return parse(file, displayName)
    }

    fun parse(file: File, displayName: String): PackParsed {
        if (file.length() > MAX_FILE_BYTES) {
            throw IOException(AppLang.t("فایل بیش از ۸۰ مگابایت است.", "The file is larger than 80 MB."))
        }
        val ext = displayName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        // فایل‌های قدیمی فارسی (ویندوز-۱۲۵۶) و خروجی UTF-16 اکسل هم درست خوانده شوند
        val text = com.example.persianfontkeyboard.SrtSubtitleParser.decode(file.readBytes())
        if (text.isBlank()) throw IOException(AppLang.t("فایل خالی است.", "The file is empty."))
        // فایل‌های بزرگ مخزن‌ها گاهی با Git LFS ذخیره می‌شوند و به‌جای متن فقط یک «اشاره‌گر» کوچک دانلود می‌شود
        if (text.length < 400 && text.startsWith("version https://git-lfs")) {
            throw IOException(AppLang.t("این فایل با Git LFS ذخیره شده و فقط اشاره‌گر آن دانلود شد؛ نسخهٔ کامل را از شاخهٔ دیگر یا آینهٔ مخزن بگیرید.", "This file is stored with Git LFS and only its pointer was downloaded; get the full file from another branch or a mirror of the repository."))
        }
        val parsed = when (ext) {
            "tmx" -> parseTmx(text)
            "po", "pot" -> parsePo(text)
            "json", "arb" -> parseJson(text)
            "properties" -> parseProperties(text)
            "xml" -> parseAndroidXml(text)
            else -> try {
                PackText.parseDelimited(text, MAX_ENTRIES)
            } catch (e: IOException) {
                // فایل متنیِ «هر خط یک جمله» (مثل پیکره‌های موازی): با فایل زبان مقابل، خط‌به‌خط جفت می‌شود
                if (ext == "txt") parseLines(text, displayName) else throw e
            }
        }
        return parsed
    }

    /** هر خط = یک جمله؛ کلید شمارهٔ خط است تا دو فایل هم‌خط (en.txt و fa.txt) با هم جفت شوند. */
    private fun parseLines(text: String, displayName: String): PackParsed {
        val map = LinkedHashMap<String, String>()
        var n = 0
        for (raw in text.trimStart('\uFEFF').lineSequence()) {
            n++
            val l = raw.trim()
            if (l.isNotEmpty()) map["L$n"] = l
            if (map.size >= MAX_ENTRIES) break
        }
        if (map.isEmpty()) throw IOException(AppLang.t("متنی در فایل پیدا نشد.", "No text was found in the file."))
        return PackParsed.Keys(map, PackText.guessLangs(displayName).firstOrNull())
    }

    // ───────── JSON ─────────

    private val PAIR_KEYS = listOf(
        "src" to "dst", "source" to "target", "from" to "to", "text" to "translation",
        "original" to "translation", "input" to "output", "word" to "meaning", "term" to "translation"
    )

    private fun pairFromObject(o: JSONObject): Triple<String, String, Pair<String?, String?>>? {
        o.optJSONObject("translation")?.let { tr ->
            val keys = ArrayList<String>()
            val it = tr.keys()
            while (it.hasNext()) {
                val k = it.next()
                if (tr.opt(k) is String) keys.add(k)
            }
            val langs = keys.filter { PackText.langFromWord(it) != null }
            if (langs.size >= 2) {
                return Triple(tr.optString(langs[0]), tr.optString(langs[1]), PackText.langFromWord(langs[0]) to PackText.langFromWord(langs[1]))
            }
        }
        for ((a, b) in PAIR_KEYS) {
            if (o.opt(a) is String && o.opt(b) is String) return Triple(o.getString(a), o.getString(b), null to null)
        }
        val strKeys = ArrayList<String>()
        val kit = o.keys()
        while (kit.hasNext()) {
            val k = kit.next()
            if (o.opt(k) is String) strKeys.add(k)
        }
        if (strKeys.size >= 2) {
            val la = PackText.langFromWord(strKeys[0])
            val lb = PackText.langFromWord(strKeys[1])
            return Triple(o.getString(strKeys[0]), o.getString(strKeys[1]), la to lb)
        }
        return null
    }

    private fun pairsFromArray(arr: JSONArray): PackParsed.Pairs {
        val items = ArrayList<Pair<String, String>>()
        var fromL: String? = null
        var toL: String? = null
        var first = true
        for (i in 0 until arr.length()) {
            if (items.size >= MAX_ENTRIES) break
            val e = arr.opt(i)
            var s: String? = null
            var d: String? = null
            if (e is JSONObject) {
                val p = pairFromObject(e) ?: continue
                s = p.first; d = p.second
                if (first) { fromL = p.third.first; toL = p.third.second }
            } else if (e is JSONArray && e.length() >= 2 && e.opt(0) is String && e.opt(1) is String) {
                s = e.getString(0); d = e.getString(1)
            }
            first = false
            if (!s.isNullOrBlank() && !d.isNullOrBlank()) items.add(s.trim() to d.trim())
        }
        return PackParsed.Pairs(items, fromL, toL)
    }

    private fun flatten(prefix: String, v: Any?, out: LinkedHashMap<String, String>) {
        when (v) {
            is String -> if (v.isNotBlank() && prefix.isNotEmpty()) out[prefix] = v
            is JSONObject -> {
                val it = v.keys()
                while (it.hasNext()) {
                    val k = it.next()
                    if (k.startsWith("@")) continue // فراداده‌های ARB
                    flatten(if (prefix.isEmpty()) k else "$prefix.$k", v.opt(k), out)
                }
            }
            is JSONArray -> for (i in 0 until v.length()) flatten("$prefix[$i]", v.opt(i), out)
            else -> Unit
        }
    }

    private fun parseJson(text: String): PackParsed {
        val root = try {
            JSONTokener(text.trimStart('\uFEFF')).nextValue()
        } catch (e: Exception) {
            throw IOException(AppLang.t("JSON معتبر نیست: ", "Invalid JSON: ") + (e.message ?: ""))
        }
        if (root is JSONArray) return pairsFromArray(root)
        if (root !is JSONObject) throw IOException(AppLang.t("قالب JSON پشتیبانی نمی‌شود.", "This JSON layout isn't supported."))
        for (k in listOf("data", "translations", "pairs", "entries", "rows", "items")) {
            val inner = root.opt(k)
            if (inner is JSONArray) {
                val r = pairsFromArray(inner)
                if (r.items.isNotEmpty()) return r
            }
        }
        val map = LinkedHashMap<String, String>()
        flatten("", root, map)
        if (map.isEmpty()) throw IOException(AppLang.t("متنی در فایل پیدا نشد.", "No text was found in the file."))
        val lang = root.optString("@@locale").ifBlank { root.optString("locale") }.let { PackText.langFromWord(it) }
        return PackParsed.Keys(map, lang)
    }

    // ───────── properties / Android strings.xml ─────────

    private fun parseProperties(text: String): PackParsed {
        val map = LinkedHashMap<String, String>()
        for (raw in text.trimStart('\uFEFF').lineSequence()) {
            val l = raw.trim()
            if (l.isEmpty() || l.startsWith("#") || l.startsWith("!")) continue
            val idx = l.indexOfFirst { it == '=' || it == ':' }
            if (idx <= 0) continue
            val k = l.substring(0, idx).trim()
            val v = PackText.unescapeC(l.substring(idx + 1).trim())
            if (k.isNotEmpty() && v.isNotBlank()) map[k] = v
        }
        if (map.isEmpty()) throw IOException(AppLang.t("متنی در فایل پیدا نشد.", "No text was found in the file."))
        return PackParsed.Keys(map, null)
    }

    private fun newParser(text: String): XmlPullParser = Xml.newPullParser().apply {
        setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        setInput(java.io.StringReader(text.trimStart('\uFEFF')))
    }

    private fun parseAndroidXml(text: String): PackParsed {
        val map = LinkedHashMap<String, String>()
        try {
            val p = newParser(text)
            var ev = p.eventType
            var name: String? = null
            val sb = StringBuilder()
            var depth = 0
            while (ev != XmlPullParser.END_DOCUMENT) {
                when (ev) {
                    XmlPullParser.START_TAG -> {
                        if (name == null && p.name == "string") {
                            name = p.getAttributeValue(null, "name")
                            sb.setLength(0)
                            depth = 1
                        } else if (name != null) depth++
                    }
                    XmlPullParser.TEXT, XmlPullParser.CDSECT -> if (name != null) sb.append(p.text)
                    XmlPullParser.END_TAG -> if (name != null) {
                        depth--
                        if (depth == 0) {
                            val v = PackText.unescapeC(sb.toString().trim())
                            if (v.isNotBlank()) map[name] = v
                            name = null
                        }
                    }
                }
                ev = p.next()
            }
        } catch (e: Exception) {
            throw IOException(AppLang.t("XML معتبر نیست: ", "Invalid XML: ") + (e.message ?: ""))
        }
        if (map.isEmpty()) throw IOException(AppLang.t("رشته‌ای (<string>) در فایل پیدا نشد.", "No <string> entries were found in the file."))
        return PackParsed.Keys(map, null)
    }

    // ───────── TMX ─────────

    private fun parseTmx(text: String): PackParsed {
        val items = ArrayList<Pair<String, String>>()
        var fromL: String? = null
        var toL: String? = null
        try {
            val p = newParser(text)
            var ev = p.eventType
            val langs = ArrayList<String>()
            val segs = ArrayList<String>()
            var inSeg = false
            val sb = StringBuilder()
            var lang = ""
            while (ev != XmlPullParser.END_DOCUMENT) {
                when (ev) {
                    XmlPullParser.START_TAG -> when (p.name) {
                        "tu" -> { langs.clear(); segs.clear() }
                        "tuv" -> lang = p.getAttributeValue(null, "xml:lang") ?: p.getAttributeValue(null, "lang") ?: ""
                        "seg" -> { inSeg = true; sb.setLength(0) }
                    }
                    XmlPullParser.TEXT -> if (inSeg) sb.append(p.text)
                    XmlPullParser.END_TAG -> when (p.name) {
                        "seg" -> { inSeg = false; langs.add(lang); segs.add(sb.toString().trim()) }
                        "tu" -> if (segs.size >= 2 && segs[0].isNotBlank() && segs[1].isNotBlank() && items.size < MAX_ENTRIES) {
                            if (items.isEmpty()) { fromL = PackText.langFromWord(langs[0]); toL = PackText.langFromWord(langs[1]) }
                            items.add(segs[0] to segs[1])
                        }
                    }
                }
                ev = p.next()
            }
        } catch (e: Exception) {
            throw IOException(AppLang.t("TMX معتبر نیست: ", "Invalid TMX: ") + (e.message ?: ""))
        }
        return PackParsed.Pairs(items, fromL, toL)
    }

    // ───────── PO ─────────

    private fun parsePo(text: String): PackParsed {
        val items = ArrayList<Pair<String, String>>()
        var id = StringBuilder()
        var str = StringBuilder()
        var mode = 0 // 1=msgid 2=msgstr
        var toL: String? = null
        fun quoted(l: String): String {
            val a = l.indexOf('"')
            val b = l.lastIndexOf('"')
            return if (a >= 0 && b > a) PackText.unescapeC(l.substring(a + 1, b)) else ""
        }
        fun flush() {
            val k = id.toString()
            val v = str.toString()
            if (k.isEmpty() && v.isNotEmpty() && toL == null) {
                Regex("(?im)^Language:\\s*([A-Za-z_\\-]+)").find(v)?.let { toL = PackText.langFromWord(it.groupValues[1]) }
            } else if (k.isNotBlank() && v.isNotBlank() && items.size < MAX_ENTRIES) {
                items.add(k.trim() to v.trim())
            }
            id = StringBuilder()
            str = StringBuilder()
            mode = 0
        }
        for (raw in text.trimStart('\uFEFF').lineSequence()) {
            val l = raw.trim()
            when {
                l.startsWith("msgctxt") -> { if (mode == 2) flush() }
                l.startsWith("msgid_plural") -> Unit
                l.startsWith("msgid") -> { if (mode == 2) flush(); mode = 1; id.append(quoted(l)) }
                l.startsWith("msgstr[0]") || l.startsWith("msgstr ") || l.startsWith("msgstr\"") -> { mode = 2; str.append(quoted(l)) }
                l.startsWith("msgstr[") -> Unit
                l.startsWith("\"") -> when (mode) { 1 -> id.append(quoted(l)); 2 -> str.append(quoted(l)) }
                l.isEmpty() -> { if (mode == 2) flush() }
            }
        }
        if (mode == 2) flush()
        return PackParsed.Pairs(items, null, toL)
    }
}

/** فروشگاه بسته‌ها (SQLite). */
object TranslatePacks {

    private class Helper(ctx: Context) : SQLiteOpenHelper(ctx.applicationContext, "translate_packs.db", null, 2) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE packs(id TEXT PRIMARY KEY, name TEXT, src_lang TEXT, dst_lang TEXT, both INTEGER, cnt INTEGER, source TEXT, added INTEGER, enabled INTEGER, bytes INTEGER DEFAULT 0, origin TEXT DEFAULT '')")
            db.execSQL("CREATE TABLE entries(pack TEXT, k TEXT, rk TEXT, src TEXT, dst TEXT)")
            db.execSQL("CREATE INDEX idx_entries_k ON entries(pack, k)")
            db.execSQL("CREATE INDEX idx_entries_rk ON entries(pack, rk)")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            if (oldVersion < 2) {
                db.execSQL("ALTER TABLE packs ADD COLUMN bytes INTEGER DEFAULT 0")
                db.execSQL("ALTER TABLE packs ADD COLUMN origin TEXT DEFAULT ''")
            }
        }
    }

    @Volatile
    private var helper: Helper? = null

    private fun db(ctx: Context): SQLiteDatabase {
        val h = helper ?: synchronized(this) { helper ?: Helper(ctx).also { helper = it } }
        return h.writableDatabase
    }

    fun list(ctx: Context): List<TPack> {
        val out = ArrayList<TPack>()
        db(ctx).rawQuery("SELECT id,name,src_lang,dst_lang,both,cnt,source,added,enabled,bytes,origin FROM packs ORDER BY added DESC", null).use { c ->
            while (c.moveToNext()) {
                out.add(
                    TPack(
                        c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getInt(4) == 1,
                        c.getInt(5), c.getString(6) ?: "", c.getLong(7), c.getInt(8) == 1,
                        c.getLong(9), c.getString(10) ?: ""
                    )
                )
            }
        }
        return out
    }

    fun count(ctx: Context): Int = try { list(ctx).size } catch (_: Throwable) { 0 }

    fun applicable(ctx: Context, from: String, to: String): List<TPack> = list(ctx).filter {
        it.enabled && ((it.from == from && it.to == to) || (it.both && it.from == to && it.to == from))
    }

    fun setEnabled(ctx: Context, id: String, on: Boolean) {
        val v = ContentValues().apply { put("enabled", if (on) 1 else 0) }
        db(ctx).update("packs", v, "id=?", arrayOf(id))
    }

    fun delete(ctx: Context, id: String) {
        val d = db(ctx)
        d.beginTransaction()
        try {
            d.delete("entries", "pack=?", arrayOf(id))
            d.delete("packs", "id=?", arrayOf(id))
            d.setTransactionSuccessful()
        } finally {
            d.endTransaction()
        }
    }

    /** چند نمونه از یک بسته (برای پیش‌نمایش). */
    fun sample(ctx: Context, id: String, n: Int): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        db(ctx).rawQuery("SELECT src,dst FROM entries WHERE pack=? LIMIT ?", arrayOf(id, n.toString())).use { c ->
            while (c.moveToNext()) out.add(c.getString(0) to c.getString(1))
        }
        return out
    }

    /** یک جملهٔ نمونه برای «آزمایش موتور». */
    fun anySample(ctx: Context): Triple<String, String, String>? {
        for (p in list(ctx).filter { it.enabled }) {
            val s = sample(ctx, p.id, 1).firstOrNull() ?: continue
            return Triple(s.first, p.from, p.to)
        }
        return null
    }

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("translate_packs_ui", Context.MODE_PRIVATE)

    /** پاک‌سازی خودکار جفت‌ها هنگام افزودن (پیش‌فرض روشن). */
    fun cleanEnabled(ctx: Context): Boolean = prefs(ctx).getBoolean("clean", true)
    fun setClean(ctx: Context, on: Boolean) { prefs(ctx).edit().putBoolean("clean", on).apply() }

    /** ترجمهٔ تقریبی (نزدیک‌ترین جمله و واژه‌به‌واژه) وقتی جملهٔ دقیق نبود (پیش‌فرض خاموش). */
    fun fuzzyEnabled(ctx: Context): Boolean = prefs(ctx).getBoolean("fuzzy", false)
    fun setFuzzy(ctx: Context, on: Boolean) { prefs(ctx).edit().putBoolean("fuzzy", on).apply() }

    fun rename(ctx: Context, id: String, name: String) {
        val v = ContentValues().apply { put("name", name) }
        db(ctx).update("packs", v, "id=?", arrayOf(id))
    }

    /** بسته‌ای که از همین نشانی(ها) ساخته شده (برای جلوگیری از افزودن دوباره)؛ نبود = null. */
    fun findByOrigin(ctx: Context, origin: String): TPack? =
        if (origin.isBlank()) null else list(ctx).firstOrNull { it.origin == origin }

    /** جفت‌ها را در یک بستهٔ تازه می‌ریزد. روی نخ پس‌زمینه صدا بزنید. تعداد واردشده را برمی‌گرداند. */
    fun importPairs(
        ctx: Context, name: String, from: String, to: String, both: Boolean,
        items: List<Pair<String, String>>, source: String, origin: String = "", clean: Boolean = cleanEnabled(ctx),
        onProgress: (Int) -> Unit = {}
    ): Int = importFeed(ctx, name, from, to, both, source, origin, clean, PackParser.MAX_ENTRIES, true, onProgress, { false }) { emit ->
        for ((s, t) in items) if (!emit(s, t)) break
    }

    /**
     * هستهٔ افزودن: [feed] جفت‌ها را یکی‌یکی به [emit] می‌دهد (از فهرست یا از خواندن جریانی فایل).
     * [dedupeInMemory] = false برای فایل‌های خیلی بزرگ: تکراری‌ها بعد از افزودن با SQL حذف می‌شوند (حافظهٔ کم‌تر).
     * [isCancelled] اگر true شود افزودن قطع و همه‌چیز برگردانده می‌شود.
     */
    fun importFeed(
        ctx: Context, name: String, from: String, to: String, both: Boolean, source: String,
        origin: String, clean: Boolean, maxEntries: Int, dedupeInMemory: Boolean,
        onProgress: (Int) -> Unit, isCancelled: () -> Boolean,
        feed: ((String, String) -> Boolean) -> Unit
    ): Int {
        val d = db(ctx)
        val id = UUID.randomUUID().toString().take(8)
        val seen: HashSet<String>? = if (dedupeInMemory) HashSet() else null
        var n = 0
        var bytes = 0L
        d.beginTransaction()
        try {
            val st = d.compileStatement("INSERT INTO entries(pack,k,rk,src,dst) VALUES(?,?,?,?,?)")
            val emit: (String, String) -> Boolean = emit@{ s0, t0 ->
                if (isCancelled()) throw kotlinx.coroutines.CancellationException("canceled")
                if (n >= maxEntries) return@emit false
                val pr = (if (clean) PackClean.clean(s0, t0) else (s0 to t0)) ?: return@emit true
                val s = pr.first
                val t = pr.second
                if (s.length > 1500 || t.length > 1500) return@emit true
                val k = PackText.norm(s)
                val rk = PackText.norm(t)
                if (k.isEmpty() || rk.isEmpty()) return@emit true
                if (seen != null && !seen.add(k + "\u0000" + rk)) return@emit true
                st.clearBindings()
                st.bindString(1, id)
                st.bindString(2, k)
                st.bindString(3, rk)
                st.bindString(4, s)
                st.bindString(5, t)
                st.executeInsert()
                n++
                bytes += s.length + t.length
                if (n % 5000 == 0) onProgress(n)
                true
            }
            feed(emit)
            if (n == 0) throw IOException(AppLang.t("هیچ جفت معتبری در فایل نبود.", "There was no valid pair in the file."))
            if (seen == null) {
                d.execSQL(
                    "DELETE FROM entries WHERE pack=? AND rowid NOT IN (SELECT MIN(rowid) FROM entries WHERE pack=? GROUP BY k, rk)",
                    arrayOf<Any>(id, id)
                )
                d.rawQuery("SELECT COUNT(*) FROM entries WHERE pack=?", arrayOf(id)).use { c -> if (c.moveToFirst()) n = c.getInt(0) }
            }
            val v = ContentValues().apply {
                put("id", id); put("name", name); put("src_lang", from); put("dst_lang", to)
                put("both", if (both) 1 else 0); put("cnt", n); put("source", source)
                put("added", System.currentTimeMillis()); put("enabled", 1)
                put("bytes", bytes * 2); put("origin", origin)
            }
            d.insertOrThrow("packs", null, v)
            d.setTransactionSuccessful()
        } finally {
            d.endTransaction()
        }
        return n
    }

    /** نزدیک‌ترین جملهٔ ثبت‌شده (شباهت واژگانی ≥ [min])؛ برای متن‌های دست‌کم دو واژه‌ای. */
    fun fuzzy(ctx: Context, packs: List<TPack>, text: String, from: String, to: String, min: Double = 0.75): String? {
        val q = PackText.norm(text)
        if (PackFuzzy.tokens(q).size < 2) return null
        val tok = PackFuzzy.longestToken(q) ?: return null
        val d = db(ctx)
        val cands = ArrayList<Pair<String, String>>()
        for (p in packs) {
            val reverse = !(p.from == from && p.to == to)
            val keyCol = if (reverse) "rk" else "k"
            val valCol = if (reverse) "src" else "dst"
            d.rawQuery(
                "SELECT $keyCol,$valCol FROM entries WHERE pack=? AND $keyCol LIKE ? ESCAPE '\\' LIMIT 400",
                arrayOf(p.id, "%" + PackFuzzy.likeEscape(tok) + "%")
            ).use { c ->
                while (c.moveToNext()) cands.add(c.getString(0) to c.getString(1))
            }
        }
        return PackFuzzy.pick(q, cands, min)
    }

    /** ترجمهٔ واژه‌به‌واژه (۲ تا ۱۲ واژه) فقط اگر برای هر واژه معادلی ثبت شده باشد؛ وگرنه null. */
    fun wordByWord(ctx: Context, packs: List<TPack>, text: String, from: String, to: String): String? {
        val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.size !in 2..12) return null
        val parts = ArrayList<String>()
        for (w in words) parts.add(lookup(ctx, packs, w, from, to).firstOrNull() ?: return null)
        return parts.joinToString(" ")
    }

    /** جستجوی دقیق یک متن در بسته‌های مناسب این جفت زبان؛ حداکثر ۳ معادل. */
    fun lookup(ctx: Context, packs: List<TPack>, text: String, from: String, to: String): List<String> {
        val key = PackText.norm(text)
        if (key.isEmpty()) return emptyList()
        val out = ArrayList<String>()
        val d = db(ctx)
        for (p in packs) {
            val reverse = !(p.from == from && p.to == to)
            val sql = if (reverse) "SELECT src FROM entries WHERE pack=? AND rk=? LIMIT 6" else "SELECT dst FROM entries WHERE pack=? AND k=? LIMIT 6"
            d.rawQuery(sql, arrayOf(p.id, key)).use { c ->
                while (c.moveToNext()) {
                    val v = c.getString(0)
                    if (v.isNotBlank() && v !in out) out.add(v)
                }
            }
            if (out.size >= 3) break
        }
        return out.take(3)
    }
}

/** ───────── موتور «بسته‌های کاربر»: حافظهٔ ترجمه / دیکشنری‌های اضافه‌شده توسط خود کاربر، کاملاً آفلاین ───────── */
object UserPackEngine : TEngine {
    override val id = TEngineIds.USERPACK
    override val maxChunk = 1500

    private val SENTENCE = Regex("(?<=[.!?؟۔])\\s+")

    override suspend fun available(ctx: Context, from: String, to: String): Boolean = withContext(Dispatchers.IO) {
        try { TranslatePacks.applicable(ctx.applicationContext, from, to).isNotEmpty() } catch (_: Throwable) { false }
    }

    private fun joiner(to: String) = if (TranslateLangs.isRtl(to)) "، " else ", "

    override suspend fun translate(ctx: Context, text: String, from: String, to: String): String = withContext(Dispatchers.IO) {
        val app = ctx.applicationContext
        val packs = TranslatePacks.applicable(app, from, to)
        if (packs.isEmpty()) throw NoSuchElementException("userpack: no pack for this pair")
        try {
            exact(app, packs, text, from, to)
        } catch (e: NoSuchElementException) {
            if (!TranslatePacks.fuzzyEnabled(app)) throw e
            TranslatePacks.fuzzy(app, packs, text, from, to)?.let { return@withContext it }
            TranslatePacks.wordByWord(app, packs, text, from, to)?.let { return@withContext it }
            throw e
        }
    }

    /** جملهٔ دقیق (یا جمله‌به‌جمله)؛ نبود = NoSuchElementException. */
    private fun exact(app: Context, packs: List<TPack>, text: String, from: String, to: String): String {
        val whole = TranslatePacks.lookup(app, packs, text, from, to)
        if (whole.isNotEmpty()) {
            val words = text.trim().split(Regex("\\s+")).size
            return if (words <= 3) whole.joinToString(joiner(to)) else whole.first()
        }
        val out = StringBuilder()
        for (line in text.split("\n")) {
            if (line.isBlank()) { out.append('\n'); continue }
            val hit = TranslatePacks.lookup(app, packs, line, from, to)
            if (hit.isNotEmpty()) { out.append(hit.first()).append('\n'); continue }
            val parts = line.trim().split(SENTENCE).filter { it.isNotBlank() }
            val translated = ArrayList<String>()
            for (s in parts) {
                val h = TranslatePacks.lookup(app, packs, s, from, to)
                if (h.isEmpty()) throw NoSuchElementException("userpack: not found")
                translated.add(h.first())
            }
            out.append(translated.joinToString(" ")).append('\n')
        }
        return out.toString().trimEnd('\n')
    }
}
