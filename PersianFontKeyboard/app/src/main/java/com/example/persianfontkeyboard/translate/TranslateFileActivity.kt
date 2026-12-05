package com.example.persianfontkeyboard.translate

import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.dictionary.BaseDictActivity
import com.example.persianfontkeyboard.library.reader.PdfTextEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * ترجمهٔ یک فایل کامل (PDF یا متنی) بخش‌به‌بخش، با نوار پیشرفت، امکان توقف و ذخیرهٔ خروجی (حتی ناقص).
 * خروجی به صورت متن/مارک‌داون است: هر صفحه یا بخش با عنوان، با گزینهٔ نمایش متن اصلی کنار ترجمه.
 */
class TranslateFileActivity : BaseDictActivity() {

    private val codes = TranslateLangs.targetCodes()
    private val fromCodes = TranslateLangs.sourceCodes()
    private lateinit var spFrom: Spinner
    private lateinit var spTo: Spinner
    private lateinit var fileInfo: TextView
    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private lateinit var preview: TextView
    private lateinit var rangeFrom: android.widget.EditText
    private lateinit var rangeTo: android.widget.EditText
    private lateinit var bilingual: SwitchCompat
    private lateinit var startBtn: android.widget.Button

    private var cacheFile: File? = null
    private var isPdf = false
    private var units = 0
    private var name = "file"
    private var job: Job? = null
    private val output = StringBuilder()

    private val pick = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) load(uri) }
    private val saveAs = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) {
            try {
                contentResolver.openOutputStream(uri)?.use { it.write(output.toString().toByteArray(Charsets.UTF_8)) }
                toast(AppLang.t("ذخیره شد.", "Saved."))
            } catch (e: Exception) {
                toast(e.message ?: "error")
            }
        }
    }

    override fun screenTitle(): String = AppLang.t("ترجمهٔ فایل (PDF و متن)", "File translation (PDF and text)")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(24))
        }
        val sv = ScrollView(this)
        sv.addView(content, -1, -2)
        root.addView(sv, LinearLayout.LayoutParams(-1, 0, 1f))

        content.addView(button(AppLang.t("📂 انتخاب فایل (PDF، txt، md، srt …)", "📂 Choose a file (PDF, txt, md, srt …)")) {
            pick.launch(arrayOf("application/pdf", "text/*", "application/json", "application/x-subrip"))
        })
        fileInfo = label("", 12.5f, secondary = true)
        content.addView(fileInfo, lp(6))

        spFrom = spinner(fromCodes.map { TranslateLangs.nameOf(it) })
        spTo = spinner(codes.map { TranslateLangs.nameOf(it) })
        spFrom.setSelection(fromCodes.indexOf(TranslateSettings.from(this)).coerceAtLeast(0))
        spTo.setSelection(codes.indexOf(TranslateSettings.toFor(this, "file")).coerceAtLeast(0))
        content.addView(label(AppLang.t("از زبان", "From"), 11.5f, secondary = true), lp(8))
        content.addView(spFrom, lp(2))
        content.addView(label(AppLang.t("به زبان", "To"), 11.5f, secondary = true), lp(8))
        content.addView(spTo, lp(2))

        val range = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        rangeFrom = input(AppLang.t("از صفحه/بخش", "From page/part")).apply { inputType = android.text.InputType.TYPE_CLASS_NUMBER }
        rangeTo = input(AppLang.t("تا", "To")).apply { inputType = android.text.InputType.TYPE_CLASS_NUMBER }
        range.addView(rangeFrom, LinearLayout.LayoutParams(0, -2, 1f))
        range.addView(rangeTo, LinearLayout.LayoutParams(0, -2, 1f))
        content.addView(range, lp(8))

        bilingual = SwitchCompat(this).apply {
            text = AppLang.t("متن اصلی هم کنار ترجمه بیاید (دوزبانه)", "Keep the original text next to the translation (bilingual)")
            textSize = 12.5f
            setTextColor(textColor())
        }
        content.addView(bilingual, lp(8))

        startBtn = button(AppLang.t("▶ شروع ترجمه", "▶ Start translating")) { start() }
        content.addView(startBtn, lp(10))
        content.addView(button(AppLang.t("⏹ توقف", "⏹ Stop"), filled = false) { job?.cancel() }, lp(4))

        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { visibility = View.GONE }
        content.addView(progress, LinearLayout.LayoutParams(-1, dp(8)).apply { topMargin = dp(8) })
        status = label("", 12f, secondary = true)
        content.addView(status, lp(4))

        preview = label("", 13.5f).apply { setTextIsSelectable(true) }
        content.addView(preview, lp(8))
        content.addView(button(AppLang.t("💾 ذخیره خروجی", "💾 Save the output"), filled = false) {
            if (output.isBlank()) toast(AppLang.t("هنوز چیزی ترجمه نشده.", "Nothing is translated yet."))
            else saveAs.launch(name.substringBeforeLast('.') + ".translated.txt")
        }, lp(8))
        content.addView(button(AppLang.t("📤 اشتراک‌گذاری خروجی", "📤 Share the output"), filled = false) { share() }, lp(4))
    }

    override fun onDestroy() {
        job?.cancel()
        super.onDestroy()
    }

    private fun load(uri: Uri) {
        job?.cancel()
        output.setLength(0)
        preview.text = ""
        fileInfo.text = AppLang.t("در حال خواندن فایل…", "Reading the file…")
        lifecycleScope.launch {
            try {
                val n = withContext(Dispatchers.IO) {
                    var nm = "file"
                    contentResolver.query(uri, null, null, null, null)?.use { c ->
                        val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (c.moveToFirst() && i >= 0) nm = c.getString(i)
                    }
                    val f = File(cacheDir, "translate_input.bin")
                    contentResolver.openInputStream(uri)?.use { ins -> f.outputStream().use { ins.copyTo(it) } }
                    cacheFile = f
                    nm
                }
                name = n
                isPdf = n.lowercase().endsWith(".pdf") || contentResolver.getType(uri) == "application/pdf"
                units = withContext(Dispatchers.IO) {
                    if (isPdf) {
                        val e = PdfTextEngine(this@TranslateFileActivity, cacheFile!!, null)
                        try { e.pageCount } finally { e.close() }
                    } else {
                        splitText(cacheFile!!.readText(Charsets.UTF_8)).size
                    }
                }
                fileInfo.text = n + " — " + if (isPdf) AppLang.t("$units صفحه", "$units pages") else AppLang.t("$units بخش", "$units parts")
                rangeFrom.setText("1")
                rangeTo.setText(units.toString())
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Throwable) {
                cacheFile = null
                units = 0
                fileInfo.text = AppLang.t("فایل خوانده نشد: ", "The file couldn't be read: ") + (e.message ?: e.javaClass.simpleName)
            }
        }
    }

    /** متن ساده را به بخش‌های حدود ۲۵۰۰ نویسه‌ای بر مرز بندها می‌شکند. */
    private fun splitText(all: String): List<String> {
        val parts = ArrayList<String>()
        val cur = StringBuilder()
        for (p in all.split(Regex("\\n\\s*\\n"))) {
            if (cur.isNotEmpty() && cur.length + p.length > 2500) {
                parts.add(cur.toString())
                cur.setLength(0)
            }
            if (cur.isNotEmpty()) cur.append("\n\n")
            cur.append(p)
        }
        if (cur.isNotBlank()) parts.add(cur.toString())
        return parts
    }

    /** خط‌های شکسته در PDF را به بند تبدیل می‌کند (برای ترجمهٔ بهتر). */
    private fun reflow(t: String): String =
        t.split(Regex("\\n\\s*\\n")).joinToString("\n\n") { it.replace(Regex("\\s*\\n\\s*"), " ").trim() }.trim()

    private fun start() {
        val f = cacheFile
        if (f == null || units == 0) {
            toast(AppLang.t("ابتدا یک فایل انتخاب کنید.", "Choose a file first."))
            return
        }
        val a = (rangeFrom.text.toString().toIntOrNull() ?: 1).coerceIn(1, units)
        val b = (rangeTo.text.toString().toIntOrNull() ?: units).coerceIn(a, units)
        val from = fromCodes[spFrom.selectedItemPosition.coerceIn(0, fromCodes.size - 1)]
        val to = codes[spTo.selectedItemPosition.coerceIn(0, codes.size - 1)]
        val both = bilingual.isChecked
        job?.cancel()
        output.setLength(0)
        preview.text = ""
        progress.visibility = View.VISIBLE
        progress.max = b - a + 1
        progress.progress = 0
        startBtn.isEnabled = false
        job = lifecycleScope.launch {
            var engine: PdfTextEngine? = null
            var textParts: List<String>? = null
            try {
                withContext(Dispatchers.IO) {
                    if (isPdf) engine = PdfTextEngine(this@TranslateFileActivity, f, null)
                    else textParts = splitText(f.readText(Charsets.UTF_8))
                }
                var failures = 0
                for (i in a..b) {
                    status.text = (if (isPdf) AppLang.t("صفحهٔ $i از $b", "Page $i of $b") else AppLang.t("بخش $i از $b", "Part $i of $b"))
                    val raw = withContext(Dispatchers.IO) {
                        if (isPdf) engine!!.text(i - 1) else textParts!![i - 1]
                    }
                    val src = reflow(raw)
                    output.append(if (isPdf) "## " + AppLang.t("صفحهٔ $i", "Page $i") else "## " + AppLang.t("بخش $i", "Part $i")).append("\n\n")
                    if (src.isBlank()) {
                        output.append(AppLang.t("(بدون متن قابل‌خواندن)", "(no readable text)")).append("\n\n")
                    } else {
                        try {
                            val r = TranslateEngine.translate(this@TranslateFileActivity, src, from, to, record = false)
                            output.append(r.text).append("\n\n")
                            if (both) output.append("> ").append(src.replace("\n\n", "\n\n> ")).append("\n\n")
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (e: Throwable) {
                            failures++
                            output.append("⚠ ").append(AppLang.t("ترجمه نشد: ", "Not translated: ")).append(e.message ?: "").append("\n\n")
                            if (both) output.append("> ").append(src).append("\n\n")
                        }
                    }
                    progress.progress = i - a + 1
                    preview.text = output.toString().takeLast(3000)
                }
                status.text = AppLang.t("پایان؛ ${b - a + 1} بخش پردازش شد، ناموفق: $failures", "Finished; ${b - a + 1} parts processed, failed: $failures")
            } catch (ce: CancellationException) {
                status.text = AppLang.t("متوقف شد؛ آنچه تا اینجا ترجمه شده قابل ذخیره است.", "Stopped; what is translated so far can be saved.")
            } catch (e: Throwable) {
                status.text = e.message ?: e.javaClass.simpleName
            } finally {
                try { engine?.close() } catch (_: Throwable) { }
                progress.visibility = View.GONE
                startBtn.isEnabled = true
            }
        }
    }

    private fun share() {
        if (output.isBlank()) {
            toast(AppLang.t("هنوز چیزی ترجمه نشده.", "Nothing is translated yet."))
            return
        }
        val f = File(cacheDir, "translation_output.txt")
        f.writeText(output.toString(), Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", f)
        val i = android.content.Intent(android.content.Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(android.content.Intent.EXTRA_STREAM, uri)
            .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(android.content.Intent.createChooser(i, AppLang.t("اشتراک‌گذاری ترجمه", "Share the translation")))
    }
}
