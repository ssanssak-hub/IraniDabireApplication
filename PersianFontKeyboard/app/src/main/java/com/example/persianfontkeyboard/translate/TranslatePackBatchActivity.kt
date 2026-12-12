package com.example.persianfontkeyboard.translate

import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.dictionary.BaseDictActivity
import com.example.persianfontkeyboard.showStyled
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * افزودن گروهی فایل‌های زبان: تا ۱۰۰ فایل برای «زبان مبدأ» و تا ۱۰۰ فایل برای «زبان مقصد».
 * اگر کاربر بخواهد، فایل‌های هم‌فرمتِ هر زبان پیش از جفت‌شدن در یک فایل ادغام می‌شوند (مثلاً ۳۰ فایل json مبدأ ← یک فایل).
 * منطق جفت‌کردن و ادغام در [PackBatch] است؛ این‌جا فقط انتخاب فایل، خواندن و ساخت بسته‌ها.
 */
class TranslatePackBatchActivity : BaseDictActivity() {

    private class Picked(val uri: Uri, val name: String)

    private var srcFiles: List<Picked> = emptyList()
    private var dstFiles: List<Picked> = emptyList()
    private lateinit var srcInfo: TextView
    private lateinit var dstInfo: TextView
    private lateinit var spFrom: Spinner
    private lateinit var spTo: Spinner
    private lateinit var swMerge: SwitchCompat
    private lateinit var swBoth: SwitchCompat
    private lateinit var prefix: android.widget.EditText
    private val codes = TranslateLangs.targetCodes()
    private var job: Job? = null

    override fun screenTitle(): String = AppLang.t("افزودن گروهی فایل‌های زبان", "Add language files in bulk")

    private val pickSrc = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (!uris.isNullOrEmpty()) {
            srcFiles = cap(uris)
            refreshInfo()
            guessLang(srcFiles, spFrom)
        }
    }
    private val pickDst = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (!uris.isNullOrEmpty()) {
            dstFiles = cap(uris)
            refreshInfo()
            guessLang(dstFiles, spTo)
        }
    }

    private fun cap(uris: List<Uri>): List<Picked> {
        val (kept, dropped) = PackBatch.limit(uris)
        if (dropped > 0) {
            toast(AppLang.t("حداکثر ${PackBatch.MAX_FILES} فایل پذیرفته می‌شود؛ $dropped فایل کنار گذاشته شد.", "At most ${PackBatch.MAX_FILES} files are accepted; $dropped were left out."))
        }
        return kept.map { Picked(it, displayName(it)) }
    }

    private fun displayName(uri: Uri): String {
        try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0)?.let { if (it.isNotBlank()) return it }
            }
        } catch (_: Throwable) { }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "file"
    }

    /** زبان را از نام فایل‌ها حدس می‌زند و فقط اگر چیزی پیدا شد، فهرست را روی آن می‌گذارد. */
    private fun guessLang(files: List<Picked>, sp: Spinner) {
        val votes = HashMap<String, Int>()
        for (f in files) for (l in PackText.guessLangs(f.name).take(1)) votes[l] = (votes[l] ?: 0) + 1
        val best = votes.maxByOrNull { it.value }?.key ?: return
        val i = codes.indexOf(best)
        if (i >= 0) sp.setSelection(i)
    }

    private fun summary(files: List<Picked>): String {
        if (files.isEmpty()) return AppLang.t("هنوز فایلی انتخاب نشده.", "No file chosen yet.")
        val fmts = files.groupingBy { PackBatch.format(it.name).ifEmpty { "?" } }.eachCount()
            .entries.sortedByDescending { it.value }.joinToString("، ") { ".${it.key} × ${it.value}" }
        val names = files.take(4).joinToString("، ") { it.name } + if (files.size > 4) " …" else ""
        return AppLang.t("${files.size} فایل (", "${files.size} files (") + fmts + ")\n" + names
    }

    private fun refreshInfo() {
        srcInfo.text = summary(srcFiles)
        dstInfo.text = summary(dstFiles)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(24))
        }
        val sv = ScrollView(this)
        sv.addView(content, -1, -2)
        root.addView(sv, LinearLayout.LayoutParams(-1, 0, 1f))

        content.addView(
            label(
                AppLang.t(
                    "برای زبان مبدأ و برای زبان مقصد، هر کدام تا ${PackBatch.MAX_FILES} فایل انتخاب کنید (JSON، strings.xml، properties، PO، TMX، TSV، CSV …). فایل‌های هم‌نام (مثل en/strings.xml و fa/strings.xml) با هم جفت می‌شوند و بستهٔ ترجمهٔ آفلاین می‌سازند.",
                    "Choose up to ${PackBatch.MAX_FILES} files for the source language and up to ${PackBatch.MAX_FILES} for the target language (JSON, strings.xml, properties, PO, TMX, TSV, CSV …). Files with the same name (like en/strings.xml and fa/strings.xml) are paired and turned into offline translation packs."
                ), 12f, secondary = true
            )
        )

        val names = codes.map { TranslateLangs.nameOf(it) }
        spFrom = spinner(names).apply { setSelection(codes.indexOf("en").coerceAtLeast(0)) }
        spTo = spinner(names).apply { setSelection(codes.indexOf(TranslateSettings.to(this@TranslatePackBatchActivity).takeIf { it != "en" } ?: "fa").coerceAtLeast(0)) }

        val a = card()
        a.addView(label(AppLang.t("① فایل‌های زبان مبدأ", "① Source-language files"), 14f, bold = true))
        a.addView(spFrom, lp(6))
        a.addView(button(AppLang.t("📂 انتخاب فایل‌های مبدأ", "📂 Choose source files")) { pickSrc.launch(arrayOf("*/*")) }, lp(6))
        srcInfo = label("", 11.5f, secondary = true)
        a.addView(srcInfo, lp(4))
        content.addView(a, lp(10))

        val b = card()
        b.addView(label(AppLang.t("② فایل‌های زبان مقصد", "② Target-language files"), 14f, bold = true))
        b.addView(spTo, lp(6))
        b.addView(button(AppLang.t("📂 انتخاب فایل‌های مقصد", "📂 Choose target files")) { pickDst.launch(arrayOf("*/*")) }, lp(6))
        dstInfo = label("", 11.5f, secondary = true)
        b.addView(dstInfo, lp(4))
        content.addView(b, lp(8))

        val o = card()
        swMerge = SwitchCompat(this).apply {
            text = AppLang.t(
                "ادغام فایل‌های هم‌فرمتِ هر زبان در یک فایل (مثلاً همهٔ jsonها یکی، همهٔ xmlها یکی)",
                "Merge same-format files of each language into one file (all json into one, all xml into one)"
            )
            textSize = 12.5f
            setTextColor(textColor())
        }
        o.addView(swMerge)
        o.addView(
            label(
                AppLang.t(
                    "خاموش: هر فایل مبدأ با فایل هم‌نامش در مقصد جفت می‌شود و برای هر جفت یک بسته ساخته می‌شود. روشن: برای هر قالب فقط یک بسته.",
                    "Off: each source file is paired with the same-named target file, one pack per pair. On: just one pack per format."
                ), 11f, secondary = true
            ), lp(2)
        )
        swBoth = SwitchCompat(this).apply {
            text = AppLang.t("در جهت برعکس هم استفاده شود", "Also use in the reverse direction")
            textSize = 12.5f
            setTextColor(textColor())
            isChecked = true
        }
        o.addView(swBoth, lp(8))
        prefix = input(AppLang.t("پیشوند نام بسته‌ها (اختیاری)", "Pack name prefix (optional)"))
        o.addView(prefix, lp(8))
        content.addView(o, lp(8))

        content.addView(button(AppLang.t("▶ ساخت بسته‌ها", "▶ Build the packs")) { start() }, lp(12))
    }

    override fun onDestroy() {
        job?.cancel()
        super.onDestroy()
    }

    private fun warnText(w: PackBatch.Warn): String = PackBatch.warnText(w)

    private fun busy(text: String, onCancel: () -> Unit): Pair<AlertDialog, TextView> {
        val msg = label(text, 13f).apply { setPadding(dp(18), dp(14), dp(18), dp(6)) }
        val d = AlertDialog.Builder(this).setView(msg).setCancelable(false)
            .setNegativeButton(AppLang.t("لغو", "Cancel")) { _, _ -> onCancel() }.create()
        d.showStyled()
        return d to msg
    }

    /** یک فایل را در حافظهٔ موقت می‌ریزد و می‌خواند؛ فایل موقت همیشه پاک می‌شود. */
    private fun readOne(p: Picked, idx: Int): List<PackBatch.Named> {
        val f = File(TranslateSources.cacheDir(this), "batch_${idx}_" + p.name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(60))
        val extra = ArrayList<File>()
        try {
            var total = 0L
            val ins = contentResolver.openInputStream(p.uri) ?: throw IOException(p.name)
            ins.use { input ->
                f.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > PackParser.MAX_FILE_BYTES) throw IOException(AppLang.t("بیش از ۸۰ مگابایت است.", "It is larger than 80 MB."))
                        out.write(buf, 0, n)
                    }
                }
            }
            // zip / gz: هر فایل داخلش مثل یک فایل جدا (ولی با همان گروهِ مبدأ یا مقصد) حساب می‌شود
            if (PackArchive.isArchive(p.name)) {
                val ex = PackArchive.expand(f, p.name, TranslateSources.cacheDir(this), { PackParser.ext(it) in PackParser.EXTENSIONS }, PackParser.MAX_FILE_BYTES)
                ex.files.forEach { extra.add(it.first) }
                if (ex.files.isEmpty()) throw IOException(AppLang.t("فایل قابل‌استفاده‌ای داخل آرشیو نبود.", "No usable file inside the archive."))
                return ex.files.map { (ef, en) -> PackBatch.Named(en, PackParser.parse(ef, en)) }
            }
            return listOf(PackBatch.Named(p.name, PackParser.parse(f, p.name)))
        } finally {
            f.delete()
            extra.forEach { it.delete() }
        }
    }

    private fun start() {
        // فایل‌های دوزبانه (TSV / TMX / PO) به یک گروه هم کافی‌اند؛ فقط وقتی هر دو گروه خالی‌اند جلو نمی‌رویم
        if (srcFiles.isEmpty() && dstFiles.isEmpty()) {
            toast(AppLang.t("ابتدا فایل‌ها را انتخاب کنید.", "Choose the files first."))
            return
        }
        val from = codes[spFrom.selectedItemPosition.coerceIn(0, codes.size - 1)]
        val to = codes[spTo.selectedItemPosition.coerceIn(0, codes.size - 1)]
        if (from == to) {
            toast(AppLang.t("زبان مبدأ و مقصد نباید یکی باشند.", "Source and target must differ."))
            return
        }
        val merge = swMerge.isChecked
        val both = swBoth.isChecked
        val pre = prefix.text.toString().trim()
        job?.cancel()
        job = lifecycleScope.launch {
            val total = srcFiles.size + dstFiles.size
            var done = 0
            val (dlg, msg) = busy(AppLang.t("در حال خواندن…", "Reading…")) { job?.cancel() }
            try {
                val errors = ArrayList<String>()
                suspend fun readAll(list: List<Picked>): List<PackBatch.Named> {
                    val out = ArrayList<PackBatch.Named>()
                    for (p in list) {
                        msg.text = AppLang.t("در حال خواندن (${++done} از $total): ", "Reading (${done} of $total): ") + p.name
                        try {
                            out.addAll(withContext(Dispatchers.IO) { readOne(p, done) })
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (e: Throwable) {
                            errors.add(p.name + ": " + (e.message ?: e.javaClass.simpleName))
                        }
                    }
                    return out
                }
                val src = readAll(srcFiles)
                val dst = readAll(dstFiles)
                msg.text = AppLang.t("در حال جفت‌کردن و ادغام…", "Pairing and merging…")
                val built = withContext(Dispatchers.Default) { PackBatch.build(src, dst, from, to, merge) }
                var added = 0
                var pairs = 0
                for ((i, b) in built.packs.withIndex()) {
                    msg.text = AppLang.t("ساخت بسته ${i + 1} از ${built.packs.size}: ", "Building pack ${i + 1} of ${built.packs.size}: ") + b.name
                    val name = (if (pre.isNotEmpty()) "$pre " else "") + b.name
                    try {
                        pairs += withContext(Dispatchers.IO) {
                            TranslatePacks.importPairs(
                                this@TranslatePackBatchActivity, name.take(80), from, to, both, b.items,
                                AppLang.t("افزودن گروهی (${b.sources} فایل)", "Bulk add (${b.sources} files)")
                            )
                        }
                        added++
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Throwable) {
                        errors.add(b.name + ": " + (e.message ?: e.javaClass.simpleName))
                    }
                }
                dlg.dismiss()
                val report = StringBuilder()
                report.append(AppLang.t("$added بسته با $pairs جفت ساخته شد.", "$added packs were built with $pairs pairs."))
                if (built.warnings.isNotEmpty()) report.append("\n\n").append(built.warnings.joinToString("\n") { "• " + warnText(it) })
                if (errors.isNotEmpty()) report.append("\n\n").append(AppLang.t("خطاها:\n", "Errors:\n")).append(errors.joinToString("\n") { "• $it" })
                AlertDialog.Builder(this@TranslatePackBatchActivity)
                    .setTitle(AppLang.t("نتیجه", "Result"))
                    .setMessage(report.toString())
                    .setPositiveButton(AppLang.t("باشه", "OK")) { _, _ -> if (added > 0) finish() }
                    .showStyled()
            } catch (ce: CancellationException) {
                dlg.dismiss()
                toast(AppLang.t("متوقف شد.", "Stopped."))
            } catch (e: Throwable) {
                dlg.dismiss()
                toast(e.message ?: e.javaClass.simpleName)
            }
        }
    }
}
