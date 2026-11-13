package com.example.persianfontkeyboard.dictionary

import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.example.persianfontkeyboard.showStyled
import com.example.persianfontkeyboard.AppLang

/** دانلود دیکشنری‌های آماده: فیلتر، نوار پیشرفت، توقف/ادامه، به‌روزرسانی و حذف. */
class DownloadActivity : BaseDictActivity() {

    companion object {
        /** شناسهٔ دیکشنری آنلاین که از لینک/QR آمده و باید پیشنهاد دانلود شود. */
        const val EXTRA_OPEN_ID = "open_id"
    }

    private var pendingOpenId: String? = null

    private lateinit var repo: DictionaryRepository
    private lateinit var list: LinearLayout
    private lateinit var status: TextView
    private lateinit var langSpinner: Spinner
    private lateinit var scriptSpinner: Spinner
    private lateinit var levelSpinner: Spinner
    private var all: List<RemoteDictionary> = emptyList()
    private val jobs = HashMap<String, Job>()
    private val bars = HashMap<String, ProgressBar>()
    private val infos = HashMap<String, TextView>()
    private var scriptOptions: List<String> = listOf(AppLang.t("همهٔ دبیره‌ها", "All scripts"))

    private val levels = listOf(AppLang.t("همهٔ سطح‌ها", "All levels"), AppLang.t("پایه", "Basic"), AppLang.t("متوسط", "Intermediate"), AppLang.t("پیشرفته", "Advanced"))
    private val levelKeys = listOf("", "basic", "intermediate", "advanced")

    override fun screenTitle(): String = AppLang.t("دانلود دیکشنری", "Download dictionary")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = DictionaryRepository.get(this)
        pendingOpenId = intent.getStringExtra(EXTRA_OPEN_ID)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(24))
        }
        langSpinner = spinner(listOf(AppLang.t("همهٔ زبان‌ها", "All languages")) + LanguageCatalog.all.map { it.fa })
        scriptSpinner = spinner(scriptOptions)
        levelSpinner = spinner(levels)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(langSpinner, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(4) })
        row.addView(scriptSpinner, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(4) })
        row.addView(levelSpinner, LinearLayout.LayoutParams(0, -2, 1f))
        content.addView(row, lp())
        status = label("", 12f, secondary = true, center = true)
        content.addView(status, lp(8))
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(list, lp(6))
        val scroll = ScrollView(this)
        scroll.addView(content, -1, -2)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        addBarAction(AppLang.t("تازه‌سازی", "Refresh")) { loadList() }
        addBarAction(AppLang.t("تاریخچه", "History")) { showHistory() }
        addBarAction(AppLang.t("اسکن QR", "Scan QR")) {
            startActivity(
                android.content.Intent(this, MyDictionariesActivity::class.java)
                    .putExtra(MyDictionariesActivity.EXTRA_ACTION, MyDictionariesActivity.ACTION_LINK_MENU)
            )
        }

        val l = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) = render()
            override fun onNothingSelected(p: AdapterView<*>?) = Unit
        }
        langSpinner.onItemSelectedListener = l
        scriptSpinner.onItemSelectedListener = l
        levelSpinner.onItemSelectedListener = l
        loadList()
    }

    private fun loadList() {
        status.text = AppLang.t("در حال دریافت فهرست…", "Receiving the list…")
        lifecycleScope.launch {
            runSafely { RemoteDictionaries.list() }
                .onSuccess {
                    all = it
                    scriptOptions = listOf(AppLang.t("همهٔ دبیره‌ها", "All scripts")) + it.map { d -> d.script }.filter { s -> s.isNotBlank() }.distinct()
                    scriptSpinner.onItemSelectedListener = null
                    scriptSpinner.adapter = ThemedSpinnerAdapter(
                        this@DownloadActivity, scriptOptions, textColor(),
                        color(com.example.persianfontkeyboard.R.attr.appSurface)
                    )
                    scriptSpinner.setSelection(0, false)
                    scriptSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                        override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) = render()
                        override fun onNothingSelected(p: AdapterView<*>?) = Unit
                    }
                    render()
                    handlePendingOpen()
                }
                .onFailure {
                    status.text = friendlyError(it)
                    handlePendingOpen()
                }
        }
    }

    /** لینک/QR: دیکشنری مورد نظر را پیدا و دانلودش را پیشنهاد می‌دهد. */
    private fun handlePendingOpen() {
        val id = pendingOpenId ?: return
        pendingOpenId = null
        lifecycleScope.launch {
            var d = all.firstOrNull { it.id == id }
            if (d == null) {
                d = runSafely { RemoteDictionaries.get(id) }.getOrNull()
                if (d != null) {
                    all = all + d
                    render()
                }
            }
            if (d == null) {
                toast(AppLang.t("این دیکشنری پیدا نشد یا هنوز تأیید نشده است.", "This dictionary wasn't found or hasn't been approved yet."))
                return@launch
            }
            val found = d
            AlertDialog.Builder(this@DownloadActivity)
                .setTitle(AppLang.t("دانلود از لینک", "Download from link"))
                .setMessage(AppLang.t("«${found.name}» (${found.wordCount} واژه) دانلود شود؟", "Download “${found.name}” (${found.wordCount} words)?"))
                .setPositiveButton(AppLang.t("دانلود", "Download")) { _, _ -> start(found) }
                .setNegativeButton(AppLang.t("بعداً", "Later"), null)
                .showStyled()
        }
    }

    private fun fmtSize(b: Long): String = when {
        b <= 0 -> AppLang.t("حجم نامشخص", "Unknown size")
        b < 1024 * 1024 -> "${b / 1024} KB"
        else -> String.format(Locale.US, "%.1f MB", b / 1048576.0)
    }

    private fun filtered(): List<RemoteDictionary> {
        val lang = langSpinner.selectedItemPosition.let { if (it <= 0) "" else LanguageCatalog.all[it - 1].id }
        val script = scriptSpinner.selectedItemPosition.let { if (it <= 0) "" else scriptOptions.getOrElse(it) { "" } }
        val level = levelKeys.getOrElse(levelSpinner.selectedItemPosition) { "" }
        return all.filter {
            (lang.isEmpty() || (LanguageCatalog.find(it.language)?.id ?: it.language) == lang) &&
                (script.isEmpty() || it.script == script) &&
                (level.isEmpty() || it.level == level)
        }
    }

    private fun levelTitle(k: String) = when (k) {
        "basic" -> AppLang.t("پایه", "Basic")
        "intermediate" -> AppLang.t("متوسط", "Intermediate")
        "advanced" -> AppLang.t("پیشرفته", "Advanced")
        else -> ""
    }

    private fun render() {
        list.removeAllViews()
        bars.clear()
        infos.clear()
        val items = filtered()
        status.text = if (all.isEmpty()) AppLang.t("هنوز دیکشنری آمادهٔ دانلودی منتشر نشده است.", "No ready dictionary has been published for download yet.") else AppLang.t("${items.size} دیکشنری", "${items.size} dictionaries")
        val df = SimpleDateFormat("yyyy/MM/dd", Locale.US)
        for (d in items) {
            val installed = DownloadRegistry.version(this, d.id)
            val partial = Downloader.partialBytes(this, d.id)
            val running = jobs[d.id]?.isActive == true
            val c = card()
            c.addView(label(d.name, 15f, bold = true))
            val sub = listOf(
                AppLang.t("${d.wordCount} واژه", "${d.wordCount} words"), fmtSize(d.sizeBytes), d.author,
                if (d.updatedAt > 0) df.format(Date(d.updatedAt)) else "", levelTitle(d.level),
                AppLang.t("نسخهٔ ${d.version}", "Version ${d.version}")
            ).filter { it.isNotBlank() }.joinToString("  ·  ")
            c.addView(label(sub, 11f, secondary = true), lp(2))
            if (d.description.isNotBlank()) c.addView(label(d.description, 12f), lp(4))

            val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100
                visibility = if (running || partial > 0 && installed == null) View.VISIBLE else View.GONE
                if (d.sizeBytes > 0) progress = (partial * 100 / d.sizeBytes).toInt().coerceIn(0, 100)
            }
            val info = label("", 10.5f, secondary = true)
            bars[d.id] = bar
            infos[d.id] = info
            c.addView(bar, lp(6))
            c.addView(info, lp(2))

            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            when {
                running -> row.addView(button(AppLang.t("توقف", "Stop"), filled = false) { pause(d) }, LinearLayout.LayoutParams(0, -2, 1f))
                installed == null -> row.addView(
                    button(if (partial > 0) AppLang.t("ادامهٔ دانلود", "Resume download") else AppLang.t("دانلود", "Download")) { start(d) },
                    LinearLayout.LayoutParams(0, -2, 1f)
                )
                installed < d.version -> {
                    row.addView(button(AppLang.t("به‌روزرسانی", "Update")) { start(d) }, LinearLayout.LayoutParams(0, -2, 1f))
                    row.addView(button(AppLang.t("حذف", "Delete"), filled = false) { confirmDelete(d) }, LinearLayout.LayoutParams(0, -2, 1f))
                }
                else -> {
                    row.addView(button(AppLang.t("دریافت‌شده ✓", "Downloaded ✓"), filled = false) {
                        startActivity(
                            android.content.Intent(this, WordSearchActivity::class.java)
                                .putExtra(WordSearchActivity.EXTRA_DICT_ID, DownloadRegistry.localId(d.id))
                        )
                    }, LinearLayout.LayoutParams(0, -2, 1f))
                    row.addView(button(AppLang.t("حذف", "Delete"), filled = false) { confirmDelete(d) }, LinearLayout.LayoutParams(0, -2, 1f))
                }
            }
            c.addView(row, lp(6))
            c.addView(button(AppLang.t("QR / لینک مستقیم", "QR / direct link"), filled = false) {
                startActivity(
                    DictionaryQrActivity.intent(
                        this, d.name, DictionaryLink.remoteLink(d.id),
                        AppLang.t("با اسکن این QR یا بازکردن لینک، همین دیکشنری برای دانلود باز می‌شود.", "By scanning this QR or opening the link, this same dictionary opens for download.")
                    )
                )
            }, lp(2))
            list.addView(c, lp(8))
        }
    }

    private fun start(d: RemoteDictionary) {
        if (jobs[d.id]?.isActive == true) return
        jobs[d.id] = lifecycleScope.launch {
            val r = runSafely {
                val progress = { done: Long, total: Long ->
                    runOnUiThread {
                        bars[d.id]?.let {
                            it.visibility = View.VISIBLE
                            if (total > 0) it.progress = (done * 100 / total).toInt().coerceIn(0, 100)
                        }
                        infos[d.id]?.text = AppLang.t("${fmtSize(done)} از ${fmtSize(total)}", "${fmtSize(done)} of ${fmtSize(total)}")
                    }
                }
                val file = if (d.downloadUrl.isBlank() && d.chunkCount > 0) {
                    ChunkDownloader.download(this@DownloadActivity, d.id, d.chunkCount, d.sizeBytes, progress)
                } else {
                    Downloader.download(this@DownloadActivity, d.id, d.downloadUrl, d.sizeBytes, progress)
                }
                infos[d.id]?.text = AppLang.t("در حال نصب واژه‌ها…", "Installing the words…")
                val base = repo.parseImport(Uri.fromFile(file), d.name)
                // واژه‌های تأییدشدهٔ مشارکت‌کنندگان که برای همین دیکشنری فرستاده شده‌اند هم اضافه می‌شود
                val community = runSafely { DictionaryRemote.approvedForDictionary(d.id) }.getOrNull().orEmpty()
                val known = base.words.map { it.termKey }.toSet()
                val now = System.currentTimeMillis()
                val extra = community.filter { it.termKey !in known }
                    .map { it.copy(id = java.util.UUID.randomUUID().toString(), contributorId = "community", createdAt = now, updatedAt = now) }
                val preview = ImportPreview(base.meta, base.words + extra, base.invalid, base.duplicatesInFile, base.existing, base.name)
                val n = repo.installDownloaded(preview, d)
                file.delete()
                DownloadRegistry.set(this@DownloadActivity, d.id, d.version)
                n
            }
            jobs.remove(d.id)
            r.onSuccess { toast(AppLang.t("«${d.name}» نصب شد ($it واژه)", "“${d.name}” installed ($it words)")) }
                .onFailure { toast(AppLang.t("دانلود ناموفق: ${friendlyError(it)}", "Download failed: ${friendlyError(it)}")) }
            render()
        }
        render()
    }

    private fun showHistory() {
        lifecycleScope.launch {
            val items = repo.downloadHistory()
            val df = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US)
            val text = if (items.isEmpty()) AppLang.t("هنوز دانلودی ثبت نشده است.", "No download has been recorded yet.") else items.joinToString("\n\n") {
                val kind = when (it.kind) { "update" -> AppLang.t("به‌روزرسانی", "Update"); "delete" -> AppLang.t("حذف", "Delete"); else -> AppLang.t("نصب", "Install") }
                AppLang.t("${df.format(Date(it.atTime))}\n$kind: ${it.name} (نسخهٔ ${it.version}", "${df.format(Date(it.atTime))}\n$kind: ${it.name} (version ${it.version}") +
                    (if (it.kind != "delete") AppLang.t(", ${it.wordCount} واژه", ", ${it.wordCount} words") else "") + ")"
            }
            AlertDialog.Builder(this@DownloadActivity)
                .setTitle(AppLang.t("تاریخچهٔ دانلود", "Download history"))
                .setMessage(text)
                .setPositiveButton(AppLang.t("بستن", "Close"), null)
                .showStyled()
        }
    }

    private fun pause(d: RemoteDictionary) {
        jobs[d.id]?.cancel()
        jobs.remove(d.id)
        render()
    }

    private fun confirmDelete(d: RemoteDictionary) {
        AlertDialog.Builder(this)
            .setMessage(AppLang.t("«${d.name}» از گوشی حذف شود؟ (دوباره می‌توانید دانلود کنید.)", "Delete “${d.name}” from the phone? (You can download it again.)"))
            .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ ->
                lifecycleScope.launch {
                    repo.recordDownload(d, 0, "delete")
                    repo.deleteDictionary(DownloadRegistry.localId(d.id))
                    DownloadRegistry.remove(this@DownloadActivity, d.id)
                    Downloader.clearPartial(this@DownloadActivity, d.id)
                    render()
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }
}
