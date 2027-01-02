package com.example.persianfontkeyboard.translate

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.dictionary.BaseDictActivity
import com.example.persianfontkeyboard.library.reader.PdfTextEngine
import com.example.persianfontkeyboard.showStyled
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * ترجمهٔ فایل‌ها: تا ۱۰۰ فایل (PDF، متن، مارک‌داون، srt، json …) هم‌زمان، به یک یا چند زبان مقصد.
 *  • زبان مبدأ «تشخیص خودکار» یا یکی از زبان‌ها؛ زبان‌های مقصد چندتایی.
 *  • خروجی: هر فایل جدا (در یک ZIP) یا، اگر کاربر بخواهد، فایل‌های هم‌فرمت برای هر زبان در یک فایل ادغام شوند.
 *  • srt و json ساختارشان را حفظ می‌کنند (فقط متن ترجمه می‌شود)؛ PDF صفحه‌به‌صفحه به مارک‌داون.
 *  • با نوار پیشرفت، امکان توقف و ذخیرهٔ خروجی (حتی ناقص).
 */
class TranslateFileActivity : BaseDictActivity() {

    private class Item(val uri: Uri, val name: String, val size: Long)

    private val fromCodes = TranslateLangs.sourceCodes()
    private val targetCodes = TranslateLangs.targetCodes()
    private var targets: List<String> = emptyList()
    private var items: List<Item> = emptyList()
    private val results = ArrayList<FileTranslateFormats.Piece>()
    private var job: Job? = null
    private var pendingSave: List<Pair<String, String>> = emptyList()

    private lateinit var spFrom: Spinner
    private lateinit var fileInfo: TextView
    private lateinit var targetBtn: android.widget.Button
    private lateinit var rangeRow: LinearLayout
    private lateinit var rangeFrom: EditText
    private lateinit var rangeTo: EditText
    private lateinit var bilingual: SwitchCompat
    private lateinit var mergeSw: SwitchCompat
    private lateinit var startBtn: android.widget.Button
    private lateinit var progress: ProgressBar
    private lateinit var status: TextView
    private lateinit var preview: TextView

    private val pick = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (!uris.isNullOrEmpty()) load(uris)
    }
    private val saveText = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) write(uri, zip = false)
    }
    private val saveZip = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) write(uri, zip = true)
    }

    override fun screenTitle(): String = AppLang.t("ترجمهٔ فایل‌ها (تا ۱۰۰ فایل)", "File translation (up to 100 files)")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(24))
        }
        val sv = ScrollView(this)
        sv.addView(content, -1, -2)
        root.addView(sv, LinearLayout.LayoutParams(-1, 0, 1f))

        targets = listOf(TranslateSettings.toFor(this, "file"))

        content.addView(button(AppLang.t("📂 انتخاب فایل‌ها (حداکثر ${PackBatch.MAX_FILES})", "📂 Choose files (up to ${PackBatch.MAX_FILES})")) {
            pick.launch(arrayOf("*/*"))
        })
        fileInfo = label("", 12.5f, secondary = true)
        content.addView(fileInfo, lp(6))

        spFrom = spinner(fromCodes.map { TranslateLangs.nameOf(it) })
        spFrom.setSelection(fromCodes.indexOf(TranslateSettings.from(this)).coerceAtLeast(0))
        content.addView(label(AppLang.t("از زبان (برای همهٔ فایل‌ها)", "From (for all files)"), 11.5f, secondary = true), lp(8))
        content.addView(spFrom, lp(2))

        content.addView(label(AppLang.t("به زبان‌ها (یک یا چند زبان)", "To language(s) (one or several)"), 11.5f, secondary = true), lp(8))
        targetBtn = button("", filled = false) { chooseTargets() }
        content.addView(targetBtn, lp(2))
        refreshTargets()

        rangeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; visibility = View.GONE }
        rangeFrom = input(AppLang.t("از صفحه/بخش", "From page/part")).apply { inputType = android.text.InputType.TYPE_CLASS_NUMBER }
        rangeTo = input(AppLang.t("تا", "To")).apply { inputType = android.text.InputType.TYPE_CLASS_NUMBER }
        rangeRow.addView(rangeFrom, LinearLayout.LayoutParams(0, -2, 1f))
        rangeRow.addView(rangeTo, LinearLayout.LayoutParams(0, -2, 1f))
        content.addView(rangeRow, lp(8))

        bilingual = SwitchCompat(this).apply {
            text = AppLang.t("متن اصلی هم کنار ترجمه بیاید (دوزبانه؛ در json اعمال نمی‌شود)", "Keep the original next to the translation (bilingual; not applied to json)")
            textSize = 12.5f
            setTextColor(textColor())
        }
        content.addView(bilingual, lp(8))
        mergeSw = SwitchCompat(this).apply {
            text = AppLang.t(
                "ادغام فایل‌های هم‌فرمت در یک فایل (برای هر زبان مقصد، از هر قالب یک فایل)",
                "Merge same-format files into one file (per target language, one file per format)"
            )
            textSize = 12.5f
            setTextColor(textColor())
        }
        content.addView(mergeSw, lp(6))
        content.addView(
            label(
                AppLang.t(
                    "خاموش: هر فایل جدا ترجمه و در یک ZIP ذخیره می‌شود. روشن: مثلاً همهٔ txtها یک فایل، همهٔ pdfها یک فایل، همهٔ jsonها یک json.",
                    "Off: each file is translated separately and saved in one ZIP. On: e.g. all txt in one file, all pdf in one file, all json in one json."
                ), 11f, secondary = true
            ), lp(2)
        )

        startBtn = button(AppLang.t("▶ شروع ترجمه", "▶ Start translating")) { start() }
        content.addView(startBtn, lp(10))
        content.addView(button(AppLang.t("⏹ توقف", "⏹ Stop"), filled = false) { job?.cancel() }, lp(4))

        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { visibility = View.GONE }
        content.addView(progress, LinearLayout.LayoutParams(-1, dp(8)).apply { topMargin = dp(8) })
        status = label("", 12f, secondary = true)
        content.addView(status, lp(4))

        preview = label("", 13.5f).apply { setTextIsSelectable(true) }
        content.addView(preview, lp(8))
        content.addView(button(AppLang.t("💾 ذخیره خروجی", "💾 Save the output"), filled = false) { save() }, lp(8))
        content.addView(button(AppLang.t("📤 اشتراک‌گذاری خروجی", "📤 Share the output"), filled = false) { share() }, lp(4))
        refreshInfo()
    }

    override fun onDestroy() {
        job?.cancel()
        TranslateJobNotifier.stop(this)
        super.onDestroy()
    }

    // ───────────────────────── انتخاب فایل و زبان ─────────────────────────

    private val allowedExt = setOf("pdf", "txt", "md", "markdown", "srt", "vtt", "json", "csv", "tsv", "log", "xml", "po", "pot")

    private fun displayName(uri: Uri): String {
        try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0)?.let { if (it.isNotBlank()) return it }
            }
        } catch (_: Throwable) { }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "file"
    }

    private fun sizeOf(uri: Uri): Long {
        try {
            contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst() && !c.isNull(0)) return c.getLong(0)
            }
        } catch (_: Throwable) { }
        return 0L
    }

    private fun load(uris: List<Uri>) {
        job?.cancel()
        results.clear()
        preview.text = ""
        val (kept, dropped) = PackBatch.limit(uris)
        val all = kept.map { Item(it, displayName(it), sizeOf(it)) }
        val ok = all.filter { FileTranslateFormats.ext(it.name) in allowedExt }
        val bad = all.size - ok.size
        items = ok
        if (dropped > 0) toast(AppLang.t("حداکثر ${PackBatch.MAX_FILES} فایل پذیرفته می‌شود؛ $dropped فایل کنار گذاشته شد.", "At most ${PackBatch.MAX_FILES} files are accepted; $dropped were left out."))
        if (bad > 0) toast(AppLang.t("$bad فایل با قالب پشتیبانی‌نشده رد شد (قالب‌های مجاز: PDF، txt، md، srt، vtt، json، csv، tsv، log، xml، po).", "$bad file(s) with an unsupported format were skipped (allowed: PDF, txt, md, srt, vtt, json, csv, tsv, log, xml, po)."))
        rangeRow.visibility = if (items.size == 1) View.VISIBLE else View.GONE
        rangeFrom.setText("")
        rangeTo.setText("")
        refreshInfo()
    }

    private fun refreshInfo() {
        if (items.isEmpty()) {
            fileInfo.text = AppLang.t("هنوز فایلی انتخاب نشده.", "No file chosen yet.")
            return
        }
        val fmts = items.groupingBy { FileTranslateFormats.ext(it.name) }.eachCount()
            .entries.sortedByDescending { it.value }.joinToString("، ") { ".${it.key} × ${it.value}" }
        val names = items.take(4).joinToString("، ") { it.name } + if (items.size > 4) " …" else ""
        fileInfo.text = AppLang.t("${items.size} فایل (", "${items.size} files (") + fmts + ")\n" + names
    }

    private fun refreshTargets() {
        targetBtn.text = "🌐 " + targets.joinToString("، ") { TranslateLangs.nameOf(it) }.ifBlank { "—" }
    }

    private fun chooseTargets() {
        val names = targetCodes.map { TranslateLangs.nameOf(it) }.toTypedArray()
        val checked = BooleanArray(targetCodes.size) { targetCodes[it] in targets }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("زبان‌های مقصد (تیک = ترجمه به آن زبان)", "Target languages (checked = translate into it)"))
            .setMultiChoiceItems(names, checked) { _, i, c -> checked[i] = c }
            .setPositiveButton(AppLang.t("باشه", "OK")) { _, _ ->
                val sel = targetCodes.filterIndexed { i, _ -> checked[i] }
                if (sel.isEmpty()) toast(AppLang.t("دست‌کم یک زبان لازم است.", "At least one language is needed."))
                else {
                    targets = sel
                    refreshTargets()
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    // ───────────────────────── ترجمه ─────────────────────────

    /** حافظهٔ ترجمهٔ همین کار: جمله‌های تکراری بین فایل‌ها فقط یک‌بار به موتور می‌رسند. */
    private val memo = HashMap<String, String>()

    private suspend fun tr1(s: String, from: String, to: String): String {
        val k = "$from>$to\u0000$s"
        memo[k]?.let { return it }
        val t = TranslateEngine.translate(this, s, from, to, record = false).text
        memo[k] = t
        return t
    }

    /** تابع ترجمهٔ تکه‌به‌تکه برای xml/po؛ خطای هر تکه شمرده و متن اصلی نگه داشته می‌شود. */
    private fun piecewise(name: String, from: String, to: String, fail: () -> Unit): suspend (String) -> String {
        var n = 0
        return { s ->
            status.text = AppLang.t("$name ← ${TranslateLangs.nameOf(to)} · متن ${++n}", "$name → ${TranslateLangs.nameOf(to)} · string $n")
            try {
                tr1(s, from, to)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Throwable) {
                fail()
                s
            }
        }
    }

    private fun start() {
        val list = items
        if (list.isEmpty()) {
            toast(AppLang.t("ابتدا فایل‌ها را انتخاب کنید.", "Choose the files first."))
            return
        }
        val from = fromCodes[spFrom.selectedItemPosition.coerceIn(0, fromCodes.size - 1)]
        val langs = targets.ifEmpty { listOf(TranslateSettings.to(this)) }
        val both = bilingual.isChecked

        // ۱) برآورد حجم و هشدار سهمیه
        val est = list.sumOf { TranslateUsage.estimateChars(FileTranslateFormats.ext(it.name), it.size) } * langs.size
        val msOn = TranslateSettings.enabled(this, TEngineIds.MICROSOFT) &&
            (TranslateSettings.msKey(this).isNotBlank() || TranslateSettings.msUrl(this).isNotBlank())
        val used = TranslateUsage.month(this, TEngineIds.MICROSOFT)
        val over = msOn && TranslateSettings.msUrl(this).isBlank() && used + est > TranslateUsage.MS_FREE_MONTHLY
        if (est > 30_000 || over) {
            val msg = StringBuilder(AppLang.t("حجم تقریبی: حدود $est نویسه (${list.size} فایل × ${langs.size} زبان).", "Approximate size: about $est characters (${list.size} files × ${langs.size} languages)."))
            if (msOn) msg.append("\n").append(AppLang.t("مصرف این ماه از مایکروسافت: $used از ${TranslateUsage.MS_FREE_MONTHLY}.", "Microsoft use this month: $used of ${TranslateUsage.MS_FREE_MONTHLY}."))
            if (over) msg.append("\n⚠ ").append(AppLang.t("این کار از سهمیهٔ رایگان ماهانه بیشتر می‌شود؛ ممکن است هزینه یا خطای سقف پیش بیاید.", "This exceeds the free monthly quota; it may cost money or hit the limit."))
            AlertDialog.Builder(this)
                .setTitle(AppLang.t("شروع ترجمه؟", "Start translating?"))
                .setMessage(msg.toString())
                .setPositiveButton(AppLang.t("شروع", "Start")) { _, _ -> askResume(list, from, langs, both) }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                .showStyled()
        } else askResume(list, from, langs, both)
    }

    /** ۲) اگر از اجرای قبلیِ همین فایل‌ها بخش‌های تمام‌شده مانده، بپرس ادامه بدهد یا از نو. */
    private fun askResume(list: List<Item>, from: String, langs: List<String>, both: Boolean) {
        val store = FileJobStore(File(filesDir, "translate_jobs"), FileJobStore.keyOf(list.map { it.name + ":" + it.size }, from, langs, both))
        val prev = try { store.load() } catch (_: Throwable) { emptyMap() }
        if (prev.isEmpty()) {
            runJob(list, from, langs, both, emptyMap(), store)
            return
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("ادامهٔ کار قبلی", "Resume the previous job"))
            .setMessage(AppLang.t("${prev.size} بخش از اجرای قبلی همین فایل‌ها آماده است. ادامه بدهیم یا از نو؟", "${prev.size} part(s) from the previous run of these files are ready. Resume or start over?"))
            .setPositiveButton(AppLang.t("ادامه", "Resume")) { _, _ -> runJob(list, from, langs, both, prev, store) }
            .setNegativeButton(AppLang.t("از نو", "Start over")) { _, _ ->
                store.clear()
                runJob(list, from, langs, both, emptyMap(), store)
            }
            .setNeutralButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun runJob(list: List<Item>, from: String, langs: List<String>, both: Boolean, resume: Map<String, FileTranslateFormats.Piece>, store: FileJobStore) {
        val single = list.size == 1
        val ra = if (single) rangeFrom.text.toString().toIntOrNull() else null
        val rb = if (single) rangeTo.text.toString().toIntOrNull() else null
        memo.clear()
        job?.cancel()
        results.clear()
        preview.text = ""
        progress.visibility = View.VISIBLE
        progress.max = list.size * langs.size * 100
        progress.progress = 0
        startBtn.isEnabled = false
        TranslateJobNotifier.start(this)
        job = lifecycleScope.launch {
            var failures = 0
            var step = 0
            val ticker = launch {
                while (true) {
                    kotlinx.coroutines.delay(1500)
                    TranslateJobNotifier.update(this@TranslateFileActivity, status.text.toString(), progress.progress, progress.max)
                }
            }
            try {
                for ((fi, item) in list.withIndex()) {
                    val ext = FileTranslateFormats.ext(item.name)
                    if (langs.all { resume.containsKey(item.name + "\u0000" + it) }) {
                        for (to in langs) { step++; results.add(resume.getValue(item.name + "\u0000" + to)) }
                        progress.progress = step * 100
                        continue
                    }
                    val file = File(cacheDir, "translate_in_$fi.bin")
                    var pdf: PdfTextEngine? = null
                    try {
                        status.text = AppLang.t("فایل ${fi + 1} از ${list.size}: ", "File ${fi + 1} of ${list.size}: ") + item.name
                        withContext(Dispatchers.IO) {
                            contentResolver.openInputStream(item.uri)?.use { ins -> file.outputStream().use { ins.copyTo(it) } }
                        }
                        var raw: String? = null
                        var pages = 0
                        if (ext == "pdf") {
                            pdf = withContext(Dispatchers.IO) { PdfTextEngine(this@TranslateFileActivity, file, null) }
                            pages = withContext(Dispatchers.IO) { pdf.pageCount }
                        } else {
                            // زیرنویس و متن فارسی قدیمی معمولاً UTF-8 نیست (ویندوز-۱۲۵۶ / UTF-16)
                            raw = withContext(Dispatchers.IO) { com.example.persianfontkeyboard.SrtSubtitleParser.decode(file.readBytes()) }
                        }
                        for (to in langs) {
                            step++
                            val base = (step - 1) * 100
                            val done = resume[item.name + "\u0000" + to]
                            if (done != null) {
                                results.add(done)
                                progress.progress = step * 100
                                continue
                            }
                            val sb = StringBuilder()
                            var completed = false
                            try {
                                when {
                                    pdf != null -> {
                                        val a = (ra ?: 1).coerceIn(1, maxOf(pages, 1))
                                        val b = (rb ?: pages).coerceIn(a, maxOf(pages, a))
                                        if (pages == 0) sb.append(AppLang.t("(بدون صفحه)", "(no pages)"))
                                        else for (p in a..b) {
                                            status.text = AppLang.t("${item.name} ← ${TranslateLangs.nameOf(to)} · صفحهٔ $p از $b", "${item.name} → ${TranslateLangs.nameOf(to)} · page $p of $b")
                                            val text = withContext(Dispatchers.IO) { pdf.text(p - 1) }
                                            failures += appendPiece(sb, "## " + AppLang.t("صفحهٔ $p", "Page $p"), FileTranslateFormats.reflow(text), from, to, both)
                                            progress.progress = base + (p - a + 1) * 100 / (b - a + 1)
                                        }
                                    }
                                    ext == "srt" -> {
                                        var n = 0
                                        sb.append(FileTranslateFormats.translateSrt(raw!!) { s ->
                                            status.text = AppLang.t("${item.name} ← ${TranslateLangs.nameOf(to)} · زیرنویس ${++n}", "${item.name} → ${TranslateLangs.nameOf(to)} · cue $n")
                                            try {
                                                val t = tr1(s, from, to)
                                                if (both) t + "\n" + s else t
                                            } catch (ce: CancellationException) {
                                                throw ce
                                            } catch (e: Throwable) {
                                                failures++
                                                s
                                            }
                                        })
                                    }
                                    ext == "xml" && FileTranslateFormats.hasAndroidStrings(raw!!) ->
                                        sb.append(FileTranslateFormats.translateAndroidXml(raw, piecewise(item.name, from, to) { failures++ }))
                                    ext == "po" || ext == "pot" ->
                                        sb.append(FileTranslateFormats.translatePo(raw!!, piecewise(item.name, from, to) { failures++ }))
                                    ext == "json" -> {
                                        var n = 0
                                        try {
                                            sb.append(FileTranslateFormats.translateJson(raw!!) { s ->
                                                status.text = AppLang.t("${item.name} ← ${TranslateLangs.nameOf(to)} · متن ${++n}", "${item.name} → ${TranslateLangs.nameOf(to)} · string $n")
                                                try {
                                                    tr1(s, from, to)
                                                } catch (ce: CancellationException) {
                                                    throw ce
                                                } catch (e: Throwable) {
                                                    failures++
                                                    s
                                                }
                                            })
                                        } catch (ce: CancellationException) {
                                            throw ce
                                        } catch (e: java.io.IOException) {
                                            // JSON معتبر نبود؛ مثل متن ساده ترجمه می‌شود
                                            sb.setLength(0)
                                            failures += translateParts(sb, raw!!, item.name, from, to, both, null, null, base)
                                        }
                                    }
                                    else -> failures += translateParts(sb, raw!!, item.name, from, to, both, ra, rb, base)
                                }
                                completed = true
                            } finally {
                                // حتی اگر وسط کار متوقف شد، آنچه ترجمه شده نگه داشته می‌شود
                                if (sb.isNotBlank()) {
                                    val pc = FileTranslateFormats.Piece(item.name, to, sb.toString())
                                    results.add(pc)
                                    preview.text = sb.toString().takeLast(3000)
                                    if (completed) try { store.save(pc) } catch (_: Throwable) { }
                                }
                            }
                            progress.progress = step * 100
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Throwable) {
                        failures++
                        status.text = item.name + ": " + (e.message ?: e.javaClass.simpleName)
                    } finally {
                        try { pdf?.close() } catch (_: Throwable) { }
                        file.delete()
                    }
                }
                if (failures == 0) store.clear()
                status.text = AppLang.t(
                    "پایان؛ ${list.size} فایل × ${langs.size} زبان، بخش‌های ناموفق: $failures",
                    "Finished; ${list.size} files × ${langs.size} languages, failed parts: $failures"
                )
            } catch (ce: CancellationException) {
                status.text = AppLang.t("متوقف شد؛ آنچه تا اینجا ترجمه شده قابل ذخیره است.", "Stopped; what is translated so far can be saved.")
            } catch (e: Throwable) {
                status.text = e.message ?: e.javaClass.simpleName
            } finally {
                ticker.cancel()
                TranslateJobNotifier.stop(this@TranslateFileActivity)
                progress.visibility = View.GONE
                startBtn.isEnabled = true
            }
        }
    }

    /** متن ساده/مارک‌داون: بخش‌بخش. تعداد بخش‌های ناموفق را برمی‌گرداند. */
    private suspend fun translateParts(
        sb: StringBuilder, raw: String, name: String, from: String, to: String, both: Boolean,
        ra: Int?, rb: Int?, base: Int
    ): Int {
        val parts = FileTranslateFormats.splitText(raw)
        if (parts.isEmpty()) {
            sb.append(AppLang.t("(بدون متن قابل‌خواندن)", "(no readable text)"))
            return 0
        }
        val a = (ra ?: 1).coerceIn(1, parts.size)
        val b = (rb ?: parts.size).coerceIn(a, parts.size)
        var failures = 0
        for (i in a..b) {
            status.text = AppLang.t("$name ← ${TranslateLangs.nameOf(to)} · بخش $i از $b", "$name → ${TranslateLangs.nameOf(to)} · part $i of $b")
            failures += appendPiece(sb, null, parts[i - 1].trim(), from, to, both)
            progress.progress = base + (i - a + 1) * 100 / (b - a + 1)
        }
        return failures
    }

    /** یک تکه را ترجمه می‌کند و به [sb] می‌افزاید؛ 1 اگر ناموفق بود. */
    private suspend fun appendPiece(sb: StringBuilder, header: String?, src: String, from: String, to: String, both: Boolean): Int {
        if (header != null) sb.append(header).append("\n\n")
        if (src.isBlank()) {
            if (header != null) sb.append(AppLang.t("(بدون متن قابل‌خواندن)", "(no readable text)")).append("\n\n")
            return 0
        }
        return try {
            val t = tr1(src, from, to)
            sb.append(t).append("\n\n")
            if (both) sb.append("> ").append(src.replace("\n\n", "\n\n> ")).append("\n\n")
            0
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Throwable) {
            sb.append("⚠ ").append(AppLang.t("ترجمه نشد: ", "Not translated: ")).append(e.message ?: "").append("\n\n")
            sb.append(src).append("\n\n")
            1
        }
    }

    // ───────────────────────── ذخیره و اشتراک ─────────────────────────

    private fun outputs(): List<Pair<String, String>> = FileTranslateFormats.assemble(results.toList(), mergeSw.isChecked)

    private fun save() {
        val out = outputs()
        if (out.isEmpty()) {
            toast(AppLang.t("هنوز چیزی ترجمه نشده.", "Nothing is translated yet."))
            return
        }
        pendingSave = out
        if (out.size == 1) saveText.launch(out[0].first) else saveZip.launch("translations.zip")
    }

    private fun writeTo(stream: java.io.OutputStream, out: List<Pair<String, String>>, zip: Boolean) {
        if (!zip) {
            stream.write(out[0].second.toByteArray(Charsets.UTF_8))
            return
        }
        ZipOutputStream(stream).use { z ->
            for ((name, body) in out) {
                z.putNextEntry(ZipEntry(name))
                z.write(body.toByteArray(Charsets.UTF_8))
                z.closeEntry()
            }
        }
    }

    private fun write(uri: Uri, zip: Boolean) {
        val out = pendingSave
        if (out.isEmpty()) return
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) { contentResolver.openOutputStream(uri)?.use { writeTo(it, out, zip) } }
                toast(AppLang.t("ذخیره شد.", "Saved."))
            } catch (e: Throwable) {
                toast(e.message ?: "error")
            }
        }
    }

    private fun share() {
        val out = outputs()
        if (out.isEmpty()) {
            toast(AppLang.t("هنوز چیزی ترجمه نشده.", "Nothing is translated yet."))
            return
        }
        lifecycleScope.launch {
            try {
                val zip = out.size > 1
                val f = File(cacheDir, if (zip) "translations.zip" else out[0].first.replace(Regex("[^A-Za-z0-9._-]"), "_"))
                withContext(Dispatchers.IO) { f.outputStream().use { writeTo(it, out, zip) } }
                val uri = FileProvider.getUriForFile(this@TranslateFileActivity, "$packageName.fileprovider", f)
                val i = Intent(Intent.ACTION_SEND)
                    .setType(if (zip) "application/zip" else "text/plain")
                    .putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                startActivity(Intent.createChooser(i, AppLang.t("اشتراک‌گذاری ترجمه", "Share the translation")))
            } catch (e: Throwable) {
                toast(e.message ?: "error")
            }
        }
    }
}
