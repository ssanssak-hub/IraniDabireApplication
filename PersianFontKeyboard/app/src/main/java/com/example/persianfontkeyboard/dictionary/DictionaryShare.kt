package com.example.persianfontkeyboard.dictionary

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.persianfontkeyboard.AncientGlyphs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.example.persianfontkeyboard.AppLang

/**
 * اشتراک‌گذاری پیشرفتهٔ یک دیکشنری با Share Intent: فایل JSON (قابل ورود مستقیم در اپ گیرنده)،
 * CSV، Excel، Word، PDF و متن ساده؛ می‌شود چند قالب را هم‌زمان فرستاد.
 */
object DictionaryShare {
    const val FMT_JSON = "json"
    const val FMT_CSV = "csv"
    const val FMT_XLSX = "xlsx"
    const val FMT_DOCX = "docx"
    const val FMT_PDF = "pdf"
    const val FMT_TEXT = "text"
    const val FMT_SQLITE = "sqlite"

    val FORMAT_TITLES = listOf(
        FMT_JSON to AppLang.t("فایل JSON (کامل؛ با «باز کردن با» در اپ گیرنده وارد می‌شود)", "JSON file (complete; imported with “Open with” in the receiving app)"),
        FMT_CSV to AppLang.t("فایل CSV (اکسل و Google Sheets)", "CSV file (Excel and Google Sheets)"),
        FMT_XLSX to AppLang.t("فایل Excel ‏(XLSX؛ جدول واژه‌ها)", "Excel file (XLSX; the word table)"),
        FMT_DOCX to AppLang.t("فایل Word ‏(DOCX؛ جدول واژه‌ها)", "Word file (DOCX; the word table)"),
        FMT_PDF to AppLang.t("فایل PDF (برای چاپ و مطالعه)", "PDF file (for printing and reading)"),
        FMT_SQLITE to AppLang.t("فایل SQLite (برای ابزارهای پایگاه‌داده)", "SQLite file (for database tools)"),
        FMT_TEXT to AppLang.t("متن ساده (فهرست واژه‌ها در پیام)", "Plain text (word list in the message)")
    )

    private const val MAX_TEXT_WORDS = 150
    private const val MAX_TEXT_CHARS = 6000

    private fun dir(c: Context) = File(c.cacheDir, "shared").apply { mkdirs() }

    fun textSummary(d: DictionaryEntity, words: List<WordEntity>): String {
        val sb = StringBuilder()
        val lang = if (d.language == "multi") AppLang.t("چندزبانه", "Multilingual") else LanguageCatalog.displayName(d.language)
        sb.append(AppLang.t("📚 «${d.name}» — ${words.size} واژه", "📚 “${d.name}” — ${words.size} words"))
        if (lang.isNotBlank()) sb.append(" ($lang)")
        sb.append('\n')
        if (d.description.isNotBlank()) sb.append(d.description).append('\n')
        sb.append('\n')
        var shown = 0
        for (w in words) {
            val line = buildString {
                append(w.term)
                if (w.phonetic.isNotBlank()) append("  (").append(w.phonetic).append(")")
                append("  =  ").append(w.farsi.ifBlank { w.english })
                append('\n')
            }
            if (shown >= MAX_TEXT_WORDS || sb.length + line.length > MAX_TEXT_CHARS) break
            sb.append(line)
            shown++
        }
        if (shown < words.size) sb.append(AppLang.t("\n… و ${words.size - shown} واژهٔ دیگر (برای فهرست کامل فایل JSON یا PDF را بفرستید)\n", "\n… and ${words.size - shown} more words (send the JSON or PDF file for the full list)\n"))
        sb.append(AppLang.t("\nساخته‌شده با اپ «دبیره ایرانی» — فرهنگ واژگان", "\nMade with the “Iranian Script” app — Dictionary"))
        return sb.toString()
    }

    /** فایل‌های قالب‌های خواسته‌شده را در کش می‌سازد و آدرس FileProvider آن‌ها را برمی‌گرداند. */
    private suspend fun makeFiles(
        c: Context, repo: DictionaryRepository, d: DictionaryEntity, formats: Set<String>,
        audioMode: AudioMode
    ): List<Uri> = withContext(Dispatchers.IO) {
        val uris = ArrayList<Uri>()
        fun uriOf(f: File) = FileProvider.getUriForFile(c, "${c.packageName}.fileprovider", f)
        // JSON و SQLite از DictionaryExporter می‌آیند (مدیریت صدا)؛ فایل‌های تکراری (صدای مجزا) فقط یک بار.
        val audioFiles = LinkedHashSet<File>()
        if (FMT_JSON in formats) {
            val r = DictionaryExporter.exportToCache(c, repo, d, ExportFormat.JSON, audioMode, dir(c))
            audioFiles.addAll(r.files)
        }
        if (FMT_CSV in formats) {
            val f = File(dir(c), repo.suggestedFileName(d, "csv"))
            f.writeText(repo.csvText(d.id), Charsets.UTF_8)
            uris.add(uriOf(f))
        }
        if (FMT_XLSX in formats) {
            val f = File(dir(c), repo.suggestedFileName(d, "xlsx"))
            f.outputStream().use { repo.writeXlsx(d.id, it) }
            uris.add(uriOf(f))
        }
        if (FMT_DOCX in formats) {
            val f = File(dir(c), repo.suggestedFileName(d, "docx"))
            f.outputStream().use { repo.writeDocx(d.id, it) }
            uris.add(uriOf(f))
        }
        if (FMT_SQLITE in formats) {
            val r = DictionaryExporter.exportToCache(c, repo, d, ExportFormat.SQLITE, audioMode, dir(c))
            audioFiles.addAll(r.files)
        }
        if (FMT_PDF in formats) {
            val glyph = FontResolver.byKey(c, d.defaultFont) ?: AncientGlyphs.baseTypeface(c) ?: Typeface.DEFAULT
            val date = SimpleDateFormat("yyyy/MM/dd", Locale.US).format(Date())
            val opts = PdfOptions(
                title = d.name,
                subtitle = listOf(d.authorName, date).filter { it.isNotBlank() }.joinToString("  ·  "),
                fields = setOf("term", "phonetic", "farsi", "english")
            )
            val f = File(dir(c), repo.suggestedFileName(d, "pdf"))
            FileOutputStream(f).use { PdfExporter(opts, glyph, glyph).export(repo.wordsOf(d.id), it) }
            // نسخه‌ای در «پی‌دی‌اف‌های ذخیره‌شده» (و خودکار «فایل‌های من») هم می‌ماند
            com.example.persianfontkeyboard.library.sync.PdfSync.saveCopy(c, f, f.nameWithoutExtension)
            uris.add(uriOf(f))
        }
        uris.addAll(0, audioFiles.map { uriOf(it) })
        uris
    }

    /** Intent آمادهٔ chooser را می‌سازد. */
    suspend fun buildIntent(
        c: Context, repo: DictionaryRepository, d: DictionaryEntity, formats: Set<String>,
        audioMode: AudioMode = AudioMode.EMBEDDED
    ): Intent {
        val words = repo.wordsOf(d.id)
        if (words.isEmpty()) throw IllegalStateException(AppLang.t("دیکشنری خالی است.", "The dictionary is empty."))
        val uris = makeFiles(c, repo, d, formats - FMT_TEXT, audioMode)
        val text = if (FMT_TEXT in formats) textSummary(d, words) else null

        val intent = when {
            uris.isEmpty() -> Intent(Intent.ACTION_SEND).setType("text/plain")
            uris.size == 1 -> Intent(Intent.ACTION_SEND).apply {
                type = when (uris[0].lastPathSegment?.substringAfterLast('.')) {
                    "json" -> "application/json"
                    "csv" -> "text/csv"
                    "sqlite" -> "application/x-sqlite3"
                    "xlsx" -> ExportFormat.XLSX.mime
                    "docx" -> ExportFormat.DOCX.mime
                    else -> "application/pdf"
                }
                putExtra(Intent.EXTRA_STREAM, uris[0])
            }
            else -> Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "*/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            }
        }
        if (text != null) intent.putExtra(Intent.EXTRA_TEXT, text)
        intent.putExtra(Intent.EXTRA_SUBJECT, AppLang.t("دیکشنری «${d.name}»", "Dictionary “${d.name}”"))
        if (uris.isNotEmpty()) {
            val clip = ClipData.newRawUri("dictionary", uris[0])
            for (i in 1 until uris.size) clip.addItem(ClipData.Item(uris[i]))
            intent.clipData = clip
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(intent, AppLang.t("اشتراک‌گذاری «${d.name}»", "Share “${d.name}”"))
    }
}
