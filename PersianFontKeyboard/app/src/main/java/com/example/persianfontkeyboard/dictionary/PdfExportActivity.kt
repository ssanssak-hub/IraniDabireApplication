package com.example.persianfontkeyboard.dictionary

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.example.persianfontkeyboard.AppLang

/** ساخت PDF از یک دیکشنری با تنظیمات صفحه، فونت، چیدمان، فهرست، شماره صفحه و واترمارک. */
class PdfExportActivity : BaseDictActivity() {

    companion object {
        const val EXTRA_DICT_ID = "dict_id"
    }

    private lateinit var repo: DictionaryRepository
    private lateinit var dictSpinner: Spinner
    private lateinit var titleBox: EditText
    private lateinit var subtitleBox: EditText
    private lateinit var sizeSpinner: Spinner
    private lateinit var orientSpinner: Spinner
    private lateinit var fontSizeSpinner: Spinner
    private lateinit var layoutSpinner: Spinner
    private lateinit var fontSpinner: Spinner
    private lateinit var tocCheck: CheckBox
    private lateinit var pageNoCheck: CheckBox
    private lateinit var qrCheck: CheckBox
    private lateinit var watermarkBox: EditText
    private val fieldChecks = LinkedHashMap<String, CheckBox>()
    private lateinit var resultBox: LinearLayout
    private lateinit var makeButton: android.widget.Button
    private var dicts: List<DictionaryWithCount> = emptyList()

    override fun screenTitle(): String = AppLang.t("ساخت PDF", "Create PDF")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = DictionaryRepository.get(this)

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(24))
        }
        val scroll = ScrollView(this)
        scroll.addView(content, -1, -2)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        fun field(title: String, v: android.view.View, top: Int = 10) {
            content.addView(label(title, 11.5f, secondary = true), lp(top))
            content.addView(v, lp(3))
        }

        dictSpinner = spinner(listOf("…"))
        titleBox = input(AppLang.t("عنوان سند", "Document title"))
        subtitleBox = input(AppLang.t("زیرعنوان (سازنده، تاریخ)", "Subtitle (creator, date)"))
        sizeSpinner = spinner(listOf("A4", "A5", "Letter"))
        orientSpinner = spinner(listOf(AppLang.t("عمودی", "Portrait"), AppLang.t("افقی", "Landscape")))
        fontSizeSpinner = spinner(listOf(AppLang.t("کوچک", "Small"), AppLang.t("متوسط", "Medium"), AppLang.t("بزرگ", "Large")))
        fontSizeSpinner.setSelection(1)
        layoutSpinner = spinner(listOf(AppLang.t("جدولی", "Table"), AppLang.t("کارتی", "Cards"), AppLang.t("فشرده", "Compact")))
        fontSpinner = spinner(listOf(AppLang.t("فونت پیش‌فرض برنامه", "The app's default font"), AppLang.t("فونت سیستم", "System font")))
        watermarkBox = input(AppLang.t("واترمارک (اختیاری)", "Watermark (optional)"))

        field(AppLang.t("دیکشنری", "Dictionary"), dictSpinner, 0)
        field(AppLang.t("عنوان", "Title"), titleBox)
        field(AppLang.t("زیرعنوان", "Subtitle"), subtitleBox)
        field(AppLang.t("اندازهٔ صفحه", "Page size"), sizeSpinner)
        field(AppLang.t("جهت صفحه", "Page orientation"), orientSpinner)
        field(AppLang.t("اندازهٔ فونت", "Font size"), fontSizeSpinner)
        field(AppLang.t("فونت متن (واژهٔ باستانی همیشه با فونت برنامه چاپ می‌شود)", "Text font (ancient words are always printed with the app font)"), fontSpinner)
        field(AppLang.t("چیدمان", "Layout"), layoutSpinner)

        content.addView(label(AppLang.t("فیلدهای نمایشی", "Fields to show"), 11.5f, secondary = true), lp(12))
        val defaults = setOf("term", "iranianWriting", "phonetic", "farsi", "english")
        for (k in PdfOptions.FIELD_ORDER) {
            val cb = CheckBox(this).apply {
                text = PdfOptions.fieldTitle(k)
                isChecked = k in defaults
                textSize = 13f
                setTextColor(textColor())
            }
            fieldChecks[k] = cb
            content.addView(cb, lp(0))
        }
        tocCheck = CheckBox(this).apply {
            text = AppLang.t("فهرست مطالب خودکار", "Automatic table of contents"); isChecked = true; textSize = 13f; setTextColor(textColor())
        }
        pageNoCheck = CheckBox(this).apply {
            text = AppLang.t("شمارهٔ صفحه", "Page number"); isChecked = true; textSize = 13f; setTextColor(textColor())
        }
        qrCheck = CheckBox(this).apply {
            text = AppLang.t("QR لینک دیکشنری روی صفحهٔ اول (اسکن QR ← نسخهٔ زنده)", "Dictionary link QR on the first page (scan QR → live version)")
            isChecked = true; textSize = 13f; setTextColor(textColor())
        }
        content.addView(tocCheck, lp(8))
        content.addView(pageNoCheck, lp(0))
        content.addView(qrCheck, lp(0))
        field(AppLang.t("واترمارک", "Watermark"), watermarkBox)

        makeButton = button(AppLang.t("ساخت PDF", "Create PDF")) { generate() }
        content.addView(makeButton, lp(16))
        resultBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(resultBox, lp(10))

        lifecycleScope.launch {
            repo.ensureSeeded()
            dicts = repo.allDictionaries().filter { it.wordCount > 0 }
            dictSpinner.adapter = ThemedSpinnerAdapter(
                this@PdfExportActivity,
                dicts.map { "${it.dictionary.name} (${it.wordCount})" },
                textColor(), color(com.example.persianfontkeyboard.R.attr.appSurface)
            )
            val wanted = intent.getStringExtra(EXTRA_DICT_ID)
            val i = dicts.indexOfFirst { it.dictionary.id == wanted }
            if (i >= 0) dictSpinner.setSelection(i)
            fillTitles()
            dictSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: android.widget.AdapterView<*>?, v: android.view.View?, pos: Int, id: Long) = fillTitles()
                override fun onNothingSelected(p: android.widget.AdapterView<*>?) = Unit
            }
        }
    }

    private fun fillTitles() {
        val d = dicts.getOrNull(dictSpinner.selectedItemPosition)?.dictionary ?: return
        titleBox.setText(d.name)
        val date = SimpleDateFormat("yyyy/MM/dd", Locale.US).format(Date())
        subtitleBox.setText(listOf(d.authorName, date).filter { it.isNotBlank() }.joinToString("  ·  "))
    }

    private fun generate() {
        val item = dicts.getOrNull(dictSpinner.selectedItemPosition)
        if (item == null) {
            toast(AppLang.t("دیکشنری‌ای که واژه داشته باشد پیدا نشد.", "No dictionary with words was found."))
            return
        }
        val fields = fieldChecks.filter { it.value.isChecked }.keys.toSet()
        if (fields.isEmpty()) {
            toast(AppLang.t("دست‌کم یک فیلد را انتخاب کنید.", "Select at least one field."))
            return
        }
        val layout = when (layoutSpinner.selectedItemPosition) {
            1 -> PdfOptions.LAYOUT_CARD
            2 -> PdfOptions.LAYOUT_COMPACT
            else -> PdfOptions.LAYOUT_TABLE
        }
        makeButton.isEnabled = false
        lifecycleScope.launch {
            // لینک QR: دیکشنری منتشر/دانلودشده ← لینک آنلاین؛ دیکشنری کوچک ← لینک فشرده؛ وگرنه بدون QR
            var qrLink = ""
            var qrNote = ""
            if (qrCheck.isChecked) {
                runSafely { DictionaryLink.forDictionary(this@PdfExportActivity, repo, item.dictionary) }
                    .onSuccess { qrLink = it.link }
                    .onFailure { qrNote = it.message ?: AppLang.t("ساخت QR ممکن نشد.", "Creating the QR wasn't possible.") }
            }
            build(item, fields, layout, qrLink, qrNote)
        }
    }

    private fun build(item: DictionaryWithCount, fields: Set<String>, layout: String, qrLink: String, qrNote: String) {
        val opts = PdfOptions(
            title = titleBox.text.toString().trim().ifEmpty { item.dictionary.name },
            subtitle = subtitleBox.text.toString().trim(),
            pageSize = listOf("A4", "A5", "Letter")[sizeSpinner.selectedItemPosition],
            landscape = orientSpinner.selectedItemPosition == 1,
            fontScale = fontSizeSpinner.selectedItemPosition,
            fields = fields,
            layout = layout,
            toc = tocCheck.isChecked,
            pageNumbers = pageNoCheck.isChecked,
            watermark = watermarkBox.text.toString().trim(),
            qrLink = qrLink
        )
        val bodyTf = if (fontSpinner.selectedItemPosition == 0) glyphTypeface else Typeface.DEFAULT
        val fileName = repo.suggestedFileName(item.dictionary, "pdf")

        makeButton.isEnabled = false
        resultBox.removeAllViews()
        resultBox.addView(label(AppLang.t("در حال ساخت PDF…", "Creating the PDF…"), 12f, secondary = true, center = true))
        lifecycleScope.launch {
            val r = runSafely {
                withContext(Dispatchers.Default) {
                    val words = repo.wordsOf(item.dictionary.id)
                    val tmp = File(cacheDir, fileName)
                    val pages = FileOutputStream(tmp).use { PdfExporter(opts, FontResolver.byKey(this@PdfExportActivity, item.dictionary.defaultFont) ?: glyphTypeface, bodyTf, glyphTypeface).export(words, it) }
                    val where0 = PdfSaver.saveToDocuments(this@PdfExportActivity, tmp, fileName)
                    // کپی در «پی‌دی‌اف‌های ذخیره‌شده»؛ خودکار در «فایل‌های من» هم می‌آید
                    val inSaved = com.example.persianfontkeyboard.library.sync.PdfSync
                        .saveCopy(this@PdfExportActivity, tmp, fileName) != null
                    val where = if (inSaved) AppLang.t("$where0\nو در «پی‌دی‌اف‌های ذخیره‌شده» و «فایل‌های من»", "$where0\nand in “Saved PDFs” and “My files”") else where0
                    Triple(tmp, pages, where)
                }
            }
            makeButton.isEnabled = true
            resultBox.removeAllViews()
            r.onSuccess { (file, pages, where) ->
                showResult(file, pages, where)
                if (qrNote.isNotBlank()) {
                    resultBox.addView(label(AppLang.t("QR ساخته نشد: $qrNote", "QR wasn't created: $qrNote"), 11f, secondary = true, center = true), lp(6))
                }
            }
                .onFailure { resultBox.addView(label(AppLang.t("ساخت PDF ناموفق بود: ${it.message}", "Creating the PDF failed: ${it.message}"), 12f, center = true)) }
        }
    }

    private fun showResult(file: File, pages: Int, where: String) {
        resultBox.addView(label(AppLang.t("PDF ساخته شد ($pages صفحه)", "PDF created ($pages pages)"), 14f, bold = true, center = true))
        resultBox.addView(label(AppLang.t("ذخیره در: $where", "Saved in: $where"), 11f, secondary = true, center = true), lp(2))
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        resultBox.addView(button(AppLang.t("باز کردن", "Open")) {
            try {
                startActivity(
                    Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/pdf")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                )
            } catch (e: ActivityNotFoundException) {
                toast(AppLang.t("برنامه‌ای برای نمایش PDF روی گوشی نیست.", "There is no app on the phone to show PDFs."))
            }
        }, lp(8))
        resultBox.addView(button(AppLang.t("چاپ", "Print"), filled = false) {
            com.example.persianfontkeyboard.print.PrintHelper.onPrintFileClicked(this, file)
        }, lp(6))
        resultBox.addView(button(AppLang.t("اشتراک‌گذاری", "Share"), filled = false) {
            startActivity(
                Intent.createChooser(
                    Intent(Intent.ACTION_SEND).setType("application/pdf")
                        .putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                    AppLang.t("اشتراک‌گذاری PDF", "Share PDF")
                )
            )
        }, lp(6))
    }
}
