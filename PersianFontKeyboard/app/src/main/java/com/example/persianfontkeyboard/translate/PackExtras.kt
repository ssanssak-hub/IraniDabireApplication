package com.example.persianfontkeyboard.translate

import com.example.persianfontkeyboard.AppLang
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream

/**
 * ابزارهای خالصِ (بدون اندروید، قابل آزمایش واحد) «بسته‌های ترجمه»:
 *  • [PackLang]    تشخیص زبان از روی خط (فارسی، عربی، لاتین، سیریلیک …)
 *  • [PackClean]   پاک‌سازی جفت‌ها (تگ HTML، تکراری، بی‌حرف، نامتناسب)
 *  • [PackArchive] باز کردن ZIP و GZ
 *  • [PackLfs]     تبدیل «اشاره‌گر Git LFS» به نشانی واقعی فایل در GitHub
 *  • [PackFuzzy]   امتیاز شباهت جمله‌ها برای ترجمهٔ تقریبی
 *  • [PackStream]  خواندن جریانی (خط‌به‌خط) فایل‌های بزرگ
 */

// ───────────────────────── تشخیص زبان ─────────────────────────

object PackLang {

    private const val LATIN = 0
    private const val ARABIC = 1
    private const val CYRILLIC = 2
    private const val HAN = 3
    private const val KANA = 4
    private const val HANGUL = 5
    private const val DEVANAGARI = 6
    private const val HEBREW = 7
    private const val GREEK = 8
    private const val THAI = 9
    private const val SCRIPTS = 10

    private fun scriptOf(c: Char): Int {
        val x = c.code
        return when {
            (x in 0x41..0x5A) || (x in 0x61..0x7A) || (x in 0xC0..0x24F) -> LATIN
            (x in 0x600..0x6FF) || (x in 0x750..0x77F) || (x in 0xFB50..0xFDFF) || (x in 0xFE70..0xFEFF) -> ARABIC
            x in 0x400..0x4FF -> CYRILLIC
            (x in 0x4E00..0x9FFF) || (x in 0x3400..0x4DBF) -> HAN
            x in 0x3040..0x30FF -> KANA
            (x in 0xAC00..0xD7AF) || (x in 0x1100..0x11FF) -> HANGUL
            x in 0x900..0x97F -> DEVANAGARI
            x in 0x590..0x5FF -> HEBREW
            x in 0x370..0x3FF -> GREEK
            x in 0xE00..0xE7F -> THAI
            else -> -1
        }
    }

    private const val FA_ONLY = "پچژگکی"
    private const val AR_ONLY = "يكةىأإؤئ"

    /** حداقل تعداد حرف برای اینکه تشخیص قابل‌اعتماد باشد. */
    private const val MIN_LETTERS = 3

    /** زبان غالب یک متن یا فهرست متن (نمونه‌ها)؛ نامطمئن = null. لاتین را «en» فرض می‌کند. */
    fun detectColumn(samples: List<String>): String? {
        val count = IntArray(SCRIPTS)
        var fa = 0
        var ar = 0
        var total = 0
        for (s in samples) {
            for (ch in s) {
                if (!ch.isLetter()) continue
                val sc = scriptOf(ch)
                if (sc < 0) continue
                count[sc]++
                total++
                if (sc == ARABIC) {
                    if (ch in FA_ONLY) fa++ else if (ch in AR_ONLY) ar++
                }
            }
        }
        if (total < MIN_LETTERS) return null
        var best = 0
        for (i in 1 until SCRIPTS) if (count[i] > count[best]) best = i
        if (count[best] * 10 < total * 6) return null // کمتر از ۶۰٪ = آمیخته؛ حدس نمی‌زنیم
        return when (best) {
            LATIN -> "en"
            ARABIC -> if (ar > fa) "ar" else "fa"
            CYRILLIC -> "ru"
            HAN -> if (count[KANA] > 0) "ja" else "zh"
            KANA -> "ja"
            HANGUL -> "ko"
            DEVANAGARI -> "hi"
            HEBREW -> "he"
            GREEK -> "el"
            THAI -> "th"
            else -> null
        }
    }

    fun detect(text: String): String? = detectColumn(listOf(text))

    /**
     * زبان ستون اول و دوم یک فایل جفتی. اگر خود فایل زبانی گفته باشد همان می‌ماند؛
     * اگر هر دو ستون یک زبان تشخیص داده شوند (مثلاً هر دو لاتین) حدس را کنار می‌گذاریم.
     */
    fun detectPair(sample: List<Pair<String, String>>, from: String?, to: String?): Pair<String?, String?> {
        val head = sample.take(200)
        val f = from ?: detectColumn(head.map { it.first })
        val t = to ?: detectColumn(head.map { it.second })
        if (f != null && f == t) return from to to
        return f to t
    }
}

// ───────────────────────── پاک‌سازی ─────────────────────────

object PackClean {
    private val TAGS = Regex("</?[A-Za-z][^<>]{0,80}>")
    private val SPACES = Regex("\\s+")

    /** بدون تگ HTML، با فاصله‌های یکدست. */
    fun tidy(x: String): String {
        val noTags = if ('<' in x) TAGS.replace(x, " ") else x
        return SPACES.replace(noTags, " ").trim()
    }

    /**
     * جفت پاک‌شده، یا null اگر باید حذف شود:
     * خالی، هر دو طرف یکسان (ترجمه نشده)، یک طرف بدون هیچ حرف (فقط عدد و نشانه)،
     * یا طول‌های بسیار نامتناسب (معمولاً خط‌های ناهم‌تراز).
     */
    fun clean(s: String, t: String): Pair<String, String>? {
        val a = tidy(s)
        val b = tidy(t)
        if (a.isEmpty() || b.isEmpty()) return null
        if (a == b) return null
        if (a.none { it.isLetter() } || b.none { it.isLetter() }) return null
        val la = a.length
        val lb = b.length
        if (maxOf(la, lb) >= 40 && (la > lb * 8 || lb > la * 8)) return null
        return a to b
    }
}

// ───────────────────────── ZIP و GZ ─────────────────────────

object PackArchive {

    const val MAX_ENTRIES = 200
    const val MAX_TOTAL_BYTES = 900L * 1024 * 1024

    class Expanded(val files: List<Pair<File, String>>, val skipped: List<String>)

    private fun ext(name: String) = name.substringAfterLast('.', "").lowercase(Locale.ROOT)

    fun isArchive(name: String): Boolean = ext(name) in setOf("zip", "gz")

    private fun safe(name: String) = name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(70).ifBlank { "file" }

    /** کپی با سقف حجم (در برابر بمب فشرده‌سازی)؛ تعداد بایت‌های نوشته‌شده را برمی‌گرداند. */
    private fun copyLimited(input: InputStream, out: OutputStream, limit: Long): Long {
        val buf = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > limit) throw IOException("limit")
            out.write(buf, 0, n)
        }
        return total
    }

    /**
     * یک فایل ZIP یا GZ را باز می‌کند. فقط فایل‌هایی که [accept] می‌پذیرد در [outDir] ساخته می‌شوند؛
     * بقیه (و فایل‌های بیش از [maxEntryBytes]) در [Expanded.skipped] گزارش می‌شوند.
     */
    fun expand(src: File, name: String, outDir: File, accept: (String) -> Boolean, maxEntryBytes: Long): Expanded {
        outDir.mkdirs()
        val files = ArrayList<Pair<File, String>>()
        val skipped = ArrayList<String>()
        val kind = ext(name)
        try {
            if (kind == "gz") {
                val inner = name.substring(0, name.length - 3).ifBlank { "file" }
                if (ext(inner) == "tar") {
                    skipped.add(AppLang.t("$inner (فایل tar پشتیبانی نمی‌شود)", "$inner (tar files aren't supported)"))
                } else if (!accept(inner)) {
                    skipped.add(AppLang.t("$inner (قالب پشتیبانی نمی‌شود)", "$inner (format isn't supported)"))
                } else {
                    val out = File(outDir, "gz_" + safe(inner))
                    try {
                        GZIPInputStream(src.inputStream().buffered()).use { gz -> out.outputStream().use { copyLimited(gz, it, maxEntryBytes) } }
                        files.add(out to inner)
                    } catch (e: IOException) {
                        out.delete()
                        if (e.message == "limit") skipped.add(AppLang.t("$inner (بسیار بزرگ است)", "$inner (too large)")) else throw e
                    }
                }
            } else {
                var total = 0L
                var idx = 0
                ZipInputStream(src.inputStream().buffered()).use { zin ->
                    while (true) {
                        val e = zin.nextEntry ?: break
                        if (e.isDirectory) continue
                        val inner = e.name.substringAfterLast('/')
                        if (inner.isBlank() || inner.startsWith("._") || e.name.startsWith("__MACOSX")) continue
                        if (!accept(inner)) { skipped.add(AppLang.t("$inner (قالب پشتیبانی نمی‌شود)", "$inner (format isn't supported)")); continue }
                        if (files.size >= MAX_ENTRIES) { skipped.add(AppLang.t("$inner (بیش از $MAX_ENTRIES فایل)", "$inner (more than $MAX_ENTRIES files)")); continue }
                        val out = File(outDir, "z${idx++}_" + safe(inner))
                        try {
                            total += out.outputStream().use { copyLimited(zin, it, minOf(maxEntryBytes, MAX_TOTAL_BYTES - total)) }
                            files.add(out to inner)
                        } catch (ex: IOException) {
                            out.delete()
                            if (ex.message == "limit") skipped.add(AppLang.t("$inner (بسیار بزرگ است)", "$inner (too large)")) else throw ex
                        }
                    }
                }
            }
        } catch (e: IOException) {
            files.forEach { it.first.delete() }
            throw IOException(AppLang.t("آرشیو خراب است یا باز نشد: ", "The archive is damaged or couldn't be opened: ") + (e.message ?: ""))
        }
        return Expanded(files, skipped)
    }
}

// ───────────────────────── Git LFS ─────────────────────────

object PackLfs {
    fun isPointer(text: String): Boolean = text.length < 600 && text.startsWith("version https://git-lfs")

    /** raw.githubusercontent.com/کاربر/مخزن/شاخه/مسیر ← media.githubusercontent.com/media/… (محتوای واقعیِ فایل LFS). */
    fun mediaUrl(url: String): String? {
        val m = Regex("^https://raw\\.githubusercontent\\.com/([^/]+)/([^/]+)/(.+)$").find(url) ?: return null
        return "https://media.githubusercontent.com/media/${m.groupValues[1]}/${m.groupValues[2]}/${m.groupValues[3]}"
    }
}

// ───────────────────────── شباهت جمله‌ها ─────────────────────────

object PackFuzzy {

    fun tokens(norm: String): List<String> = norm.split(' ').filter { it.isNotEmpty() }

    /** ضریب Dice روی مجموعهٔ واژه‌ها؛ ۱ = یکسان، ۰ = بی‌ارتباط. هر دو ورودی «یکسان‌شده» (norm) باشند. */
    fun score(a: String, b: String): Double {
        if (a == b) return 1.0
        val x = tokens(a).toSet()
        val y = tokens(b).toSet()
        if (x.isEmpty() || y.isEmpty()) return 0.0
        val common = x.count { it in y }
        return 2.0 * common / (x.size + y.size)
    }

    /** بلندترین واژه (حداقل ۳ حرف) برای جستجوی نامزدها. */
    fun longestToken(norm: String): String? = tokens(norm).filter { it.length >= 3 }.maxByOrNull { it.length }

    /** فرار از % و _ و \ برای LIKE … ESCAPE '\'. */
    fun likeEscape(s: String): String = s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")

    /** بهترین نامزد (کلید یکسان‌شده، مقدار) با امتیاز دست‌کم [min]؛ نبود = null. */
    fun pick(query: String, candidates: List<Pair<String, String>>, min: Double): String? {
        var bestScore = 0.0
        var best: String? = null
        for ((k, v) in candidates) {
            val s = score(query, k)
            if (s > bestScore) { bestScore = s; best = v }
        }
        return if (bestScore >= min) best else null
    }
}

// ───────────────────────── خواندن جریانی ─────────────────────────

object PackStream {

    /** تا ۳۰ خط معنادار ابتدای فایل (بدون خط خالی و توضیح) برای تشخیص قالب. */
    fun head(file: File, max: Int = 30): List<String> {
        val out = ArrayList<String>()
        file.bufferedReader(Charsets.UTF_8).use { r ->
            var first = true
            while (out.size < max) {
                var l = (r.readLine() ?: break).trimEnd('\r')
                if (first) { l = l.trimStart('\uFEFF'); first = false }
                if (l.isBlank() || l.startsWith("#")) continue
                out.add(l)
            }
        }
        return out
    }

    /** چند خط اول فایل متنی (خط خالی هم می‌ماند تا هم‌ترازی حفظ شود)، فقط برای پیش‌نمایش و حدس زبان. */
    fun headLines(file: File, max: Int): List<String> {
        val out = ArrayList<String>()
        file.bufferedReader(Charsets.UTF_8).use { r ->
            while (out.size < max) out.add((r.readLine() ?: break).trim().trimStart('\uFEFF'))
        }
        return out.filter { it.isNotBlank() }
    }

    /** خواندن جدول‌مانند خط‌به‌خط؛ اگر [emit] مقدار false بدهد خواندن متوقف می‌شود. */
    fun delimited(file: File, emit: (String, String) -> Boolean) {
        val plan = PackText.planDelimited(head(file))
        file.bufferedReader(Charsets.UTF_8).use { r ->
            var started = false
            while (true) {
                var l = (r.readLine() ?: break).trimEnd('\r')
                if (!started) l = l.trimStart('\uFEFF')
                if (l.isBlank() || l.startsWith("#")) continue
                if (!started) {
                    started = true
                    if (plan.skipHeader) continue
                }
                val p = PackText.pairOfCells(plan.cut(l)) ?: continue
                if (!emit(p.first, p.second)) break
            }
        }
    }

    /** دو فایل «هر خط یک جمله» را خط‌به‌خط جفت می‌کند (خط خالی در هر دو فایل رد می‌شود ولی هم‌ترازی می‌ماند). */
    fun aligned(a: File, b: File, emit: (String, String) -> Boolean) {
        a.bufferedReader(Charsets.UTF_8).use { ra ->
            b.bufferedReader(Charsets.UTF_8).use { rb ->
                var first = true
                while (true) {
                    var x = ra.readLine() ?: break
                    val y = rb.readLine() ?: break
                    if (first) { x = x.trimStart('\uFEFF'); first = false }
                    val s = x.trim()
                    val t = y.trim()
                    if (s.isEmpty() || t.isEmpty()) continue
                    if (!emit(s, t)) break
                }
            }
        }
    }
}
