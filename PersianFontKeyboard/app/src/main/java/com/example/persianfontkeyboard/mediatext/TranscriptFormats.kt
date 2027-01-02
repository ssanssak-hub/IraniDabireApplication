package com.example.persianfontkeyboard.mediatext

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.roundToLong

/**
 * هستهٔ خالص (بدون وابستگی به اندروید) «تبدیل چندرسانه به متن»:
 * قالب‌های خروجی، زمان‌بندی، متن اصلی / ترجمه / هر دو، تکه‌کردن متن برای تبدیل به صدا و محاسبهٔ پیشرفت.
 * هم در صفحهٔ «تبدیل چندرسانه به متن و برعکس» و هم در «پخش زنده فیلم» استفاده می‌شود تا هر دو یک خروجی بدهند.
 */

/** یک خط متن زمان‌دار؛ [translated] ترجمهٔ زبانِ انتخاب‌شده است (یا null). */
class TLine(val start: Double, val end: Double, val original: String, val translated: String? = null)

/** در فایل خروجی چه متنی بیاید. */
enum class TextMode { ORIGINAL, TRANSLATED, BOTH }

/**
 * قالب‌های خروجی. [timeRequired] = قالب زیرنویس است و بدون زمان معنا ندارد (زمان را نمی‌شود حذف کرد)؛
 * بقیه (متن، CSV، JSON، PDF) اجازهٔ آوردن یا نیاوردن زمان را می‌دهند.
 */
enum class OutFormat(val ext: String, val mime: String, val timeRequired: Boolean, val isSubtitle: Boolean) {
    SRT("srt", "application/x-subrip", true, true),
    VTT("vtt", "text/vtt", true, true),
    SBV("sbv", "text/plain", true, true),
    LRC("lrc", "text/plain", true, true),
    TXT("txt", "text/plain", false, false),
    CSV("csv", "text/csv", false, false),
    JSON("json", "application/json", false, false),
    PDF("pdf", "application/pdf", false, false);

    companion object {
        fun fromExt(e: String): OutFormat? = values().firstOrNull { it.ext == e.lowercase(Locale.ROOT).trimStart('.') }
    }
}

object TranscriptFormats {

    // ───────────────────────── متن هر خط ─────────────────────────

    /** متن یک خط بر اساس حالت؛ اگر ترجمه‌ای نیست همان متن اصلی می‌آید تا خطی خالی نماند. */
    fun lineText(l: TLine, mode: TextMode): String {
        val orig = l.original.trim()
        val tr = l.translated?.trim().orEmpty()
        return when (mode) {
            TextMode.ORIGINAL -> orig
            TextMode.TRANSLATED -> if (tr.isEmpty()) orig else tr
            TextMode.BOTH -> if (tr.isEmpty() || tr == orig) orig else tr + "\n" + orig
        }
    }

    /** زمان در قالب‌های زیرنویس همیشه هست؛ در بقیه به انتخاب کاربر. */
    fun effectiveTimes(fmt: OutFormat, wanted: Boolean): Boolean = if (fmt.timeRequired) true else wanted

    fun hasTranslation(lines: List<TLine>): Boolean = lines.any { !it.translated.isNullOrBlank() }

    // ───────────────────────── زمان‌ها ─────────────────────────

    private fun parts(seconds: Double): LongArray {
        val ms = (seconds * 1000.0).roundToLong().coerceAtLeast(0L)
        return longArrayOf(ms / 3_600_000, (ms % 3_600_000) / 60_000, (ms % 60_000) / 1000, ms % 1000)
    }

    fun srtTime(sec: Double): String {
        val p = parts(sec)
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", p[0], p[1], p[2], p[3])
    }

    fun vttTime(sec: Double): String {
        val p = parts(sec)
        return String.format(Locale.US, "%02d:%02d:%02d.%03d", p[0], p[1], p[2], p[3])
    }

    fun sbvTime(sec: Double): String {
        val p = parts(sec)
        return String.format(Locale.US, "%d:%02d:%02d.%03d", p[0], p[1], p[2], p[3])
    }

    /** [mm:ss.xx] برای LRC؛ دقیقه می‌تواند از ۹۹ بیشتر شود. */
    fun lrcTime(sec: Double): String {
        val cs = (sec * 100.0).roundToLong().coerceAtLeast(0L)
        return String.format(Locale.US, "%02d:%02d.%02d", cs / 6000, (cs % 6000) / 100, cs % 100)
    }

    /** ساعت:دقیقه:ثانیه برای متن ساده و PDF. */
    fun clock(sec: Double): String {
        val p = parts(sec)
        return String.format(Locale.US, "%02d:%02d:%02d", p[0], p[1], p[2])
    }

    // ───────────────────────── ساخت متن خروجی ─────────────────────────

    /**
     * متن فایل خروجی. برای PDF این تابع «متن قابل‌چاپ» را می‌دهد (خود PDF را [TranscriptPdf] می‌کشد).
     * خط‌های بی‌متن حذف می‌شوند.
     */
    fun render(lines: List<TLine>, fmt: OutFormat, mode: TextMode, withTimes: Boolean): String {
        val times = effectiveTimes(fmt, withTimes)
        val subtitle = fmt == OutFormat.SRT || fmt == OutFormat.VTT || fmt == OutFormat.SBV
        val items = lines.map { it to lineText(it, mode).let { t -> if (subtitle) wrapCue(t) else t } }
            .filter { it.second.isNotBlank() }
        val sb = StringBuilder()
        when (fmt) {
            OutFormat.SRT -> items.forEachIndexed { i, (l, t) ->
                sb.append(i + 1).append('\n')
                    .append(srtTime(l.start)).append(" --> ").append(srtTime(l.end)).append('\n')
                    .append(t).append("\n\n")
            }
            OutFormat.VTT -> {
                sb.append("WEBVTT\n\n")
                items.forEach { (l, t) ->
                    sb.append(vttTime(l.start)).append(" --> ").append(vttTime(l.end)).append('\n')
                        .append(t).append("\n\n")
                }
            }
            OutFormat.SBV -> items.forEach { (l, t) ->
                sb.append(sbvTime(l.start)).append(',').append(sbvTime(l.end)).append('\n')
                    .append(t).append("\n\n")
            }
            OutFormat.LRC -> items.forEach { (l, t) ->
                // هر خط از متن چندخطی همان مهر زمانی را می‌گیرد تا پخش‌کننده‌ها درست نشان دهند
                for (part in t.split('\n')) sb.append('[').append(lrcTime(l.start)).append(']').append(part).append('\n')
            }
            OutFormat.TXT, OutFormat.PDF -> items.forEachIndexed { i, (l, t) ->
                val body = t.split('\n')
                if (times) {
                    sb.append('[').append(clock(l.start)).append("] ").append(body.first()).append('\n')
                    for (extra in body.drop(1)) sb.append("           ").append(extra).append('\n')
                } else {
                    for (part in body) sb.append(part).append('\n')
                }
                if (mode == TextMode.BOTH && i < items.size - 1) sb.append('\n')
            }
            OutFormat.CSV -> {
                val both = mode == TextMode.BOTH
                val header = ArrayList<String>()
                header.add("#")
                if (times) { header.add("start"); header.add("end") }
                if (both) { header.add("original"); header.add("translation") } else header.add("text")
                sb.append(header.joinToString(",")).append('\n')
                items.forEachIndexed { i, (l, t) ->
                    val row = ArrayList<String>()
                    row.add((i + 1).toString())
                    if (times) { row.add(srtTime(l.start)); row.add(srtTime(l.end)) }
                    if (both) {
                        row.add(csv(l.original.trim()))
                        row.add(csv(l.translated?.trim().orEmpty()))
                    } else row.add(csv(t))
                    sb.append(row.joinToString(",")).append('\n')
                }
            }
            OutFormat.JSON -> {
                val arr = JSONArray()
                items.forEachIndexed { i, (l, t) ->
                    val o = JSONObject()
                    o.put("index", i + 1)
                    if (times) {
                        o.put("start", Math.round(l.start * 1000.0) / 1000.0)
                        o.put("end", Math.round(l.end * 1000.0) / 1000.0)
                    }
                    when (mode) {
                        TextMode.BOTH -> {
                            o.put("original", l.original.trim())
                            o.put("translation", l.translated?.trim().orEmpty())
                        }
                        else -> o.put("text", t)
                    }
                    arr.put(o)
                }
                sb.append(arr.toString(2)).append('\n')
            }
        }
        return sb.toString()
    }

    /** خط خالی داخل زیرنویس فایل را خراب می‌کند؛ خط‌های بلند هم برای خواندن راحت‌تر شکسته می‌شوند. */
    fun wrapCue(text: String, max: Int = 42): String =
        text.split('\n').filter { it.isNotBlank() }.joinToString("\n") { line ->
            val sb = StringBuilder()
            var len = 0
            for (w in line.trim().split(' ')) {
                if (len > 0 && len + 1 + w.length > max) { sb.append('\n'); len = 0 }
                else if (len > 0) { sb.append(' '); len++ }
                sb.append(w)
                len += w.length
            }
            sb.toString()
        }

    private fun csv(s: String): String = "\"" + s.replace("\"", "\"\"").replace("\n", " / ") + "\""

    /** نام فایل خروجی بی‌خطر؛ مثلاً «فیلم.fa.srt». */
    fun fileName(base: String, fmt: OutFormat, suffix: String = ""): String {
        val clean = base.substringBeforeLast('.').replace(Regex("[\\\\/:*?\"<>|\\n\\r\\t]"), "_").trim().ifBlank { "transcript" }.take(80)
        val s = if (suffix.isBlank()) "" else ".${suffix.replace(Regex("[^A-Za-z0-9_-]"), "")}"
        return "$clean$s.${fmt.ext}"
    }

    // ───────────────────────── تکه‌کردن متن برای تبدیل به صدا ─────────────────────────

    /**
     * متن بلند را به تکه‌های کوتاه (پایان جمله‌ها) تقسیم می‌کند تا موتور گفتار با ورودی بلند خطا ندهد
     * و بتوان درصد پیشرفت داد. هیچ تکه‌ای از [maxChars] بیشتر نمی‌شود (مگر یک واژهٔ بسیار بلند).
     */
    fun splitForSpeech(text: String, maxChars: Int = 400): List<String> {
        val limit = maxChars.coerceAtLeast(40)
        val clean = text.replace("\r\n", "\n").replace('\r', '\n').trim()
        if (clean.isEmpty()) return emptyList()
        val sentences = ArrayList<String>()
        val cur = StringBuilder()
        for ((i, ch) in clean.withIndex()) {
            cur.append(ch)
            // نقطهٔ وسط عدد و نشانی (۳.۱۴، example.com) پایان جمله نیست
            if (ch == '.' && clean.getOrNull(i + 1)?.isLetterOrDigit() == true) continue
            if (ch == '.' || ch == '!' || ch == '?' || ch == '؟' || ch == '۔' || ch == '…' || ch == '\n' || ch == '؛' || ch == ';') {
                val s = cur.toString().trim()
                if (s.isNotEmpty()) sentences.add(s)
                cur.setLength(0)
            }
        }
        val rest = cur.toString().trim()
        if (rest.isNotEmpty()) sentences.add(rest)

        val out = ArrayList<String>()
        val acc = StringBuilder()
        fun flush() {
            if (acc.isNotEmpty()) { out.add(acc.toString().trim()); acc.setLength(0) }
        }
        for (s in sentences) {
            if (s.length > limit) {
                flush()
                out.addAll(hardSplit(s, limit))
                continue
            }
            if (acc.isNotEmpty() && acc.length + 1 + s.length > limit) flush()
            if (acc.isNotEmpty()) acc.append(' ')
            acc.append(s)
        }
        flush()
        return out.filter { it.any { c -> c.isLetterOrDigit() } }
    }

    private fun hardSplit(s: String, limit: Int): List<String> {
        val out = ArrayList<String>()
        val words = s.split(' ').filter { it.isNotEmpty() }
        val cur = StringBuilder()
        for (w in words) {
            if (cur.isNotEmpty() && cur.length + 1 + w.length > limit) {
                out.add(cur.toString()); cur.setLength(0)
            }
            if (cur.isNotEmpty()) cur.append(' ')
            cur.append(w)
        }
        if (cur.isNotEmpty()) out.add(cur.toString())
        return out
    }
}

/** درصد، درصد باقی‌مانده و زمان باقی‌مانده. */
object ProgressMath {
    fun remaining(percent: Int): Int = (100 - percent.coerceIn(0, 100))

    /** زمان باقی‌ماندهٔ تقریبی (ثانیه) از روی زمان گذشته و درصد؛ -1 یعنی هنوز قابل برآورد نیست. */
    fun etaSeconds(elapsedMs: Long, percent: Int): Long {
        if (percent <= 1 || percent >= 100 || elapsedMs < 3000) return -1L
        val total = elapsedMs * 100.0 / percent
        return ((total - elapsedMs) / 1000.0).toLong().coerceAtLeast(0L)
    }

    fun duration(sec: Long): String {
        if (sec < 0) return "—"
        val h = sec / 3600
        val m = (sec % 3600) / 60
        val s = sec % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s) else String.format(Locale.US, "%d:%02d", m, s)
    }
}

/** تشخیص نوع رسانه از نام یا MIME. */
object MediaKinds {
    val audioExt = setOf("mp3", "m4a", "aac", "wav", "ogg", "oga", "opus", "flac", "wma", "amr", "aiff", "aif", "mka", "3ga", "ac3", "mid")
    val videoExt = setOf("mp4", "mkv", "avi", "mov", "webm", "3gp", "flv", "wmv", "m4v", "ts", "mpg", "mpeg", "ogv", "mts", "m2ts", "vob")

    enum class Kind { AUDIO, VIDEO, UNKNOWN }

    fun kindOf(name: String, mime: String?): Kind {
        val m = mime?.lowercase(Locale.ROOT).orEmpty()
        if (m.startsWith("audio/")) return Kind.AUDIO
        if (m.startsWith("video/")) return Kind.VIDEO
        val e = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when (e) {
            in audioExt -> Kind.AUDIO
            in videoExt -> Kind.VIDEO
            else -> Kind.UNKNOWN
        }
    }
}

/**
 * متن استخراج‌شده + ترجمه‌ها (به‌ازای هر زبان) که برای باز‌شدن دوبارهٔ صفحه روی گوشی ذخیره می‌شود.
 * [view] خط‌ها را با ترجمهٔ زبان خواسته‌شده برمی‌گرداند.
 */
class TranscriptData(val source: String, val lang: String) {
    class Base(val start: Double, val end: Double, val text: String)

    val lines = ArrayList<Base>()
    val translations = LinkedHashMap<String, Array<String?>>()

    fun view(targetLang: String?): List<TLine> {
        val tr = if (targetLang == null) null else translations[targetLang]
        return lines.mapIndexed { i, b -> TLine(b.start, b.end, b.text, tr?.getOrNull(i)) }
    }

    fun toJson(): String {
        val o = JSONObject()
        o.put("source", source)
        o.put("lang", lang)
        val ls = JSONArray()
        for (b in lines) ls.put(JSONObject().put("s", b.start).put("e", b.end).put("t", b.text))
        o.put("lines", ls)
        val tr = JSONObject()
        for ((k, v) in translations) {
            val arr = JSONArray()
            for (s in v) arr.put(s ?: JSONObject.NULL)
            tr.put(k, arr)
        }
        o.put("translations", tr)
        return o.toString()
    }

    companion object {
        fun fromJson(json: String): TranscriptData? = try {
            val o = JSONObject(json)
            val d = TranscriptData(o.optString("source"), o.optString("lang"))
            val ls = o.getJSONArray("lines")
            for (i in 0 until ls.length()) {
                val x = ls.getJSONObject(i)
                d.lines.add(Base(x.getDouble("s"), x.getDouble("e"), x.getString("t")))
            }
            val tr = o.optJSONObject("translations")
            if (tr != null) {
                for (k in tr.keys()) {
                    val arr = tr.getJSONArray(k)
                    d.translations[k] = Array(d.lines.size) { i -> if (i < arr.length() && !arr.isNull(i)) arr.getString(i) else null }
                }
            }
            d
        } catch (_: Throwable) {
            null
        }
    }
}
