package com.example.persianfontkeyboard.wordgame.learn

import android.content.Context
import android.graphics.Typeface
import com.example.persianfontkeyboard.AncientGlyphs
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.dictionary.DictFile
import com.example.persianfontkeyboard.dictionary.DictMeta
import com.example.persianfontkeyboard.dictionary.DictionaryCsv
import com.example.persianfontkeyboard.dictionary.DictionaryEntity
import com.example.persianfontkeyboard.dictionary.DictionaryJson
import com.example.persianfontkeyboard.dictionary.DictionaryOffice
import com.example.persianfontkeyboard.dictionary.DictionarySqlite
import com.example.persianfontkeyboard.dictionary.ExportFormat
import com.example.persianfontkeyboard.dictionary.PdfExporter
import com.example.persianfontkeyboard.dictionary.PdfOptions
import com.example.persianfontkeyboard.dictionary.WordEntity
import com.example.persianfontkeyboard.library.sync.PdfSync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * خروجی مبدل خط (مبدل «خط به خط» در بازی واژگان و مبدل دبیره‌های باستانی در منوی اصلی).
 *
 * خروجی‌ها را خودِ «فرهنگ واژگان» می‌سازد، نه کد جدا: نتیجهٔ تبدیل به چند «واژه» (WordEntity) در یک
 * دیکشنری موقت بدل می‌شود و با همان نویسنده‌های فرهنگ واژگان نوشته می‌شود:
 *   CSV ← [DictionaryCsv] ، Excel و Word ← [DictionaryOffice] ، JSON ← [DictionaryJson] ،
 *   SQLite ← [DictionarySqlite] ، PDF ← [PdfExporter].
 * پس فایل ساخته‌شده همان ستون‌ها و ساختار فایل‌های فرهنگ واژگان را دارد و دوباره در آن وارد می‌شود.
 */
object LearnConverterExport {

    /** یک سطر نتیجه (معمولاً یک واژه). */
    data class Row(
        /** واژه به‌همان‌شکل که در فرهنگ واژگان می‌نشیند (دبیره ایرانی: فارسی-عربی؛ دبیره‌های باستانی: خودِ نشانه‌ها). */
        val term: String,
        /** آوانگاری / نگارش لاتین */
        val phonetic: String = "",
        /** نگارش فارسی-عربی */
        val farsi: String = "",
        /** نگارش با دبیره ایرانی (فونت اپلیکیشن)؛ فقط برای دبیره ایرانی */
        val iranian: String = "",
        /** نام دبیره */
        val script: String = ""
    )

    /** قالب‌هایی که برای مبدل پشتیبانی می‌شوند، به همین ترتیب. */
    val FORMATS = listOf(
        ExportFormat.PDF, ExportFormat.XLSX, ExportFormat.CSV,
        ExportFormat.DOCX, ExportFormat.JSON, ExportFormat.SQLITE
    )

    /** سطر دبیره ایرانی از سه نگارش یک واژه. */
    fun iraniRow(keys: String, latin: String, persian: String): Row = Row(
        term = persian.ifBlank { latin },
        phonetic = latin,
        iranian = keys,
        script = IRANI_TITLE
    )

    /**
     * ردیف‌های خروجی از سه‌تایی‌های (دبیره، لاتین، فارسی-عربی) که مبدل برای هر واژه ساخته است.
     * سه‌تایی‌ای که هر سه بخشش خالی باشد کنار گذاشته می‌شود؛ ترتیب واژه‌ها همان ترتیب نوشتن است.
     */
    fun rowsOf(triples: List<Triple<String, String, String>>): List<Row> =
        triples.filter { (k, l, p) -> k.isNotBlank() || l.isNotBlank() || p.isNotBlank() }
            .map { (k, l, p) -> iraniRow(k.trim(), l.trim(), p.trim()) }

    /**
     * سه رشتهٔ هم‌اندازه را واژه‌به‌واژه جفت می‌کند. اگر شمار واژه‌ها برابر نبود، سطر به سطر، و در بدترین
     * حالت یک سطر برای کل متن برمی‌گرداند؛ پس همیشه چیزی برای خروجی هست.
     */
    fun pairRows(keys: String, latin: String, persian: String): List<Row> {
        val ws = Regex("\\s+")
        fun words(s: String) = s.trim().split(ws).filter { it.isNotEmpty() }
        val k = words(keys)
        val l = words(latin)
        val p = words(persian)
        if (k.isNotEmpty() && k.size == l.size && k.size == p.size) {
            return k.indices.map { iraniRow(k[it], l[it], p[it]) }
        }
        val kl = keys.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val ll = latin.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val pl = persian.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (kl.isNotEmpty() && kl.size == ll.size && kl.size == pl.size) {
            return kl.indices.map { iraniRow(kl[it], ll[it], pl[it]) }
        }
        return if (keys.isBlank()) emptyList() else listOf(iraniRow(keys.trim(), latin.trim(), persian.trim()))
    }

    private val IRANI_TITLE: String get() = "دبیره ایرانی"

    private fun stamp(pattern: String) = SimpleDateFormat(pattern, Locale.US).format(Date())

    private fun dictionaryOf(rows: List<Row>): DictionaryEntity {
        val irani = rows.all { it.iranian.isNotBlank() }
        val scriptName = rows.map { it.script }.filter { it.isNotBlank() }.distinct().joinToString(" ، ")
        return DictionaryEntity(
            id = "converter_export",
            name = if (irani) AppLang.t("مبدل خط به خط — دبیره ایرانی", "Script converter — Iranian script")
            else AppLang.t("تبدیل متن به دبیره — ", "Text to script — ") + scriptName,
            description = AppLang.t("خروجی مبدل خط اپلیکیشن دبیره ایرانی", "Output of the Iranian Script app's converter"),
            language = if (irani) "fa" else "",
            script = scriptName,
            direction = "rtl"
        )
    }

    private fun wordOf(i: Int, r: Row, dictId: String): WordEntity = WordEntity(
        id = "conv_%04d".format(i + 1),
        dictionaryId = dictId,
        term = r.term,
        farsi = r.farsi,
        phonetic = r.phonetic,
        language = if (r.iranian.isNotBlank()) "fa" else "",
        script = r.script,
        iranianWriting = r.iranian
    )

    /** فایل خروجی را در پوشهٔ کش «shared» (همانی که FileProvider می‌شناسد) می‌سازد و برمی‌گرداند. */
    suspend fun write(ctx: Context, rows: List<Row>, format: ExportFormat): File = withContext(Dispatchers.IO) {
        val clean = rows.filter { it.term.isNotBlank() || it.iranian.isNotBlank() }
        require(clean.isNotEmpty()) { AppLang.t("چیزی برای خروجی نیست.", "There is nothing to export.") }
        val dict = dictionaryOf(clean)
        val words = clean.mapIndexed { i, r -> wordOf(i, r, dict.id) }

        val dir = File(ctx.cacheDir, "shared").apply { mkdirs() }
        val file = File(dir, "script_converter_${stamp("yyyyMMdd_HHmmss")}.${format.ext}")

        when (format) {
            // BOM تا Excel فارسی را درست بخواند (همان کار فرهنگ واژگان)
            ExportFormat.CSV -> file.writeText("\uFEFF" + DictionaryCsv.toCsv(words), Charsets.UTF_8)
            ExportFormat.XLSX -> file.outputStream().use { DictionaryOffice.writeXlsx(dict, words, it) }
            ExportFormat.DOCX -> file.outputStream().use { DictionaryOffice.writeDocx(dict, words, it) }
            ExportFormat.JSON -> {
                val meta = DictMeta(
                    name = dict.name, description = dict.description,
                    language = dict.language, script = dict.script, direction = dict.direction,
                    version = 1, createdAt = stamp("yyyy-MM-dd'T'HH:mm:ss"),
                    author = "", wordCount = words.size, defaultFont = ""
                )
                val text = DictionaryJson.toJson(DictFile(meta, words.map { DictionaryJson.fromWord(it) }))
                file.writeText(text, Charsets.UTF_8)
            }
            ExportFormat.SQLITE -> DictionarySqlite.write(file, dict, words, includeAudioUrl = false)
            ExportFormat.PDF -> {
                val base = AncientGlyphs.baseTypeface(ctx) ?: Typeface.DEFAULT
                val irani = clean.any { it.iranian.isNotBlank() }
                val fields = LinkedHashSet<String>().apply {
                    add("term")
                    if (irani) add("iranianWriting")
                    if (clean.any { it.phonetic.isNotBlank() }) add("phonetic")
                    if (clean.any { it.farsi.isNotBlank() }) add("farsi")
                }
                val opts = PdfOptions(
                    title = dict.name,
                    // شمار واژه‌ها خودِ صفحهٔ عنوان زیر عنوان می‌نویسد؛ اینجا فقط تاریخ (پیش‌تر شمار دو بار چاپ می‌شد)
                    subtitle = stamp("yyyy/MM/dd"),
                    fields = fields,
                    // ترتیب نوشتهٔ کاربر حفظ شود و فهرست حرفی نیاید (پیش‌تر جمله مثل فرهنگ لغت مرتب می‌شد)
                    keepOrder = true,
                    toc = false
                )
                // دبیره ایرانی: «واژه» فارسی است (فونت گوشی)؛ دبیره‌های باستانی: «واژه» همان نشانه‌هاست (فونت اپلیکیشن)
                val termFace = if (irani) Typeface.DEFAULT else base
                FileOutputStream(file).use { PdfExporter(opts, termFace, Typeface.DEFAULT, base).export(words, it) }
                // نسخه‌ای در «پی‌دی‌اف‌های ذخیره‌شده» هم می‌ماند (مثل خروجی PDF فرهنگ واژگان)
                try { PdfSync.saveCopy(ctx, file, file.nameWithoutExtension) } catch (_: Throwable) {}
            }
            else -> throw IllegalArgumentException(AppLang.t("قالب پشتیبانی‌نشده", "Unsupported format"))
        }
        file
    }

    /** نام کوتاه قالب برای دکمه و پیام. */
    fun title(f: ExportFormat): String = when (f) {
        ExportFormat.PDF -> "PDF"
        ExportFormat.XLSX -> "Excel"
        ExportFormat.CSV -> "CSV"
        ExportFormat.DOCX -> "Word"
        ExportFormat.JSON -> "JSON"
        ExportFormat.SQLITE -> "SQLite"
        else -> f.ext.uppercase()
    }

    /** آیکون دکمهٔ هر قالب (PDF و DOCX همان آیکون‌های صفحهٔ اصلی‌اند). */
    fun icon(f: ExportFormat): Int = when (f) {
        ExportFormat.PDF -> com.example.persianfontkeyboard.R.drawable.ic_btn_pdf
        ExportFormat.XLSX -> com.example.persianfontkeyboard.R.drawable.ic_btn_xlsx
        ExportFormat.CSV -> com.example.persianfontkeyboard.R.drawable.ic_btn_csv
        ExportFormat.DOCX -> com.example.persianfontkeyboard.R.drawable.ic_btn_docx
        ExportFormat.JSON -> com.example.persianfontkeyboard.R.drawable.ic_btn_json
        else -> com.example.persianfontkeyboard.R.drawable.ic_btn_sqlite
    }
}
