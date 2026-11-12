package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.R
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.launch
import com.example.persianfontkeyboard.showStyled

/** دیکشنری‌های من: مشاهده، ساخت، ویرایش، حذف، ورود از فایل JSON و خروجی JSON. */
class MyDictionariesActivity : BaseDictActivity() {

    companion object {
        const val EXTRA_ACTION = "action"
        const val ACTION_CREATE = "create"
        const val ACTION_IMPORT = "import"
        const val ACTION_IMPORT_URI = "import_uri"
        const val ACTION_LINK_MENU = "link_menu"
        const val ACTION_IMPORT_LINK = "import_link"
        const val EXTRA_LINK = "link"
    }

    private lateinit var repo: DictionaryRepository
    private lateinit var list: LinearLayout
    private var exportTarget: DictionaryEntity? = null
    /** انتخاب کاربر برای صدا در خروجی جاری (پارت ۱). */
    private var pendingAudioMode: AudioMode = AudioMode.NONE
    private var pendingFormat: ExportFormat = ExportFormat.JSON

    override fun screenTitle(): String = "دیکشنری‌های من"

    private val importLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) startImport(uri)
        }

    private val exportLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            val d = exportTarget
            if (uri != null && d != null) {
                lifecycleScope.launch {
                    runSafely {
                        DictionaryExporter.exportToUri(
                            this@MyDictionariesActivity, repo, d, ExportFormat.JSON, pendingAudioMode, uri
                        )
                    }
                        .onSuccess { toast(it.summary()) }
                        .onFailure { toast("خروجی ناموفق بود: ${friendlyError(it)}") }
                }
            }
        }

    private val exportCsvLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
            val d = exportTarget
            if (uri != null && d != null) {
                lifecycleScope.launch {
                    runSafely { repo.exportCsv(d.id, uri) }
                        .onSuccess { toast("$it واژه در فایل CSV ذخیره شد") }
                        .onFailure { toast("خروجی ناموفق بود: ${friendlyError(it)}") }
                }
            }
        }

    private val exportSqliteLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/x-sqlite3")) { uri ->
            val d = exportTarget
            if (uri != null && d != null) {
                lifecycleScope.launch {
                    runSafely {
                        DictionaryExporter.exportToUri(
                            this@MyDictionariesActivity, repo, d, ExportFormat.SQLITE, pendingAudioMode, uri
                        )
                    }
                        .onSuccess { toast(it.summary()) }
                        .onFailure { toast("خروجی ناموفق بود: ${friendlyError(it)}") }
                }
            }
        }

    /** حالت «فایل‌های صوتی مجزا»: کاربر پوشه را انتخاب می‌کند و فایل + پوشهٔ صوت‌ها در آن ساخته می‌شود. */
    private val exportTreeLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
            val d = exportTarget
            if (tree != null && d != null) {
                lifecycleScope.launch {
                    toast("در حال ساخت فایل‌ها…")
                    runSafely {
                        DictionaryExporter.exportToTree(this@MyDictionariesActivity, repo, d, pendingFormat, tree)
                    }
                        .onSuccess { toast(it.summary()) }
                        .onFailure { toast("خروجی ناموفق بود: ${friendlyError(it)}") }
                }
            }
        }

    private val scanLauncher =
        registerForActivityResult(ScanContract()) { r ->
            val text = r.contents
            if (!text.isNullOrBlank()) handleLink(text)
        }

    private val qrImageLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) decodeQrImage(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = DictionaryRepository.get(this)

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(24))
        }
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(button("＋ دیکشنری جدید") { showEditDialog(null) }, LinearLayout.LayoutParams(0, -2, 1f))
        actions.addView(
            button("ورود از فایل JSON / CSV / SQLite", filled = false) { importLauncher.launch(arrayOf("*/*")) },
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        content.addView(actions, lp())
        content.addView(button("ورود با QR / لینک مستقیم", filled = false) { showLinkMenu() }, lp(4))
        content.addView(
            button("مرور دیکشنری‌های گیت‌هاب", filled = false) {
                startActivity(Intent(this, GithubBrowserActivity::class.java))
            },
            lp(4)
        )
        content.addView(button("بازیابی دیکشنری‌ها از حساب", filled = false) { showRestore() }, lp(4))
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(list, lp(8))

        val scroll = ScrollView(this)
        scroll.addView(content, -1, -2)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        if (savedInstanceState == null) {
            when (intent.getStringExtra(EXTRA_ACTION)) {
                ACTION_CREATE -> showEditDialog(null)
                ACTION_IMPORT -> importLauncher.launch(arrayOf("*/*"))
                ACTION_IMPORT_URI -> intent.data?.let { startImport(it) }
                ACTION_LINK_MENU -> showLinkMenu()
                ACTION_IMPORT_LINK -> intent.getStringExtra(EXTRA_LINK)?.let { handleLink(it) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun kindTitle(kind: String) = when (kind) {
        DictKind.OFFICIAL -> "رسمی"
        DictKind.PERSONAL -> "شخصی"
        DictKind.IMPORTED -> "واردشده"
        DictKind.DOWNLOADED -> "دانلودشده (رسمی)"
        else -> "اشتراکی (کش)"
    }

    private fun refresh() {
        lifecycleScope.launch {
            repo.ensureSeeded()
            val all = repo.allDictionaries()
            list.removeAllViews()
            for (item in all) {
                val d = item.dictionary
                val c = card().apply { setOnClickListener { openDictionary(d) } }
                c.addView(label(d.name, 15f, bold = true))
                val sub = listOf(
                    kindTitle(d.kind),
                    "${item.wordCount} واژه",
                    if (d.language == "multi") "چندزبانه" else LanguageCatalog.displayName(d.language)
                ).filter { it.isNotBlank() }.joinToString("  ·  ")
                c.addView(label(sub, 11.5f, secondary = true), lp(2))
                if (d.description.isNotBlank()) c.addView(label(d.description, 12f), lp(4))
                val row = LinearLayout(this@MyDictionariesActivity).apply { orientation = LinearLayout.HORIZONTAL }
                row.addView(button("مشاهده", filled = false) { openDictionary(d) }, LinearLayout.LayoutParams(0, -2, 1f))
                row.addView(button("اشتراک", filled = false) { shareDialog(d) }, LinearLayout.LayoutParams(0, -2, 1f))
                row.addView(button("گزینه‌ها") { showOptions(d) }, LinearLayout.LayoutParams(0, -2, 1f))
                c.addView(row, lp(6))
                list.addView(c, lp(8))
            }
        }
    }

    private fun openDictionary(d: DictionaryEntity) {
        startActivity(
            Intent(this, WordSearchActivity::class.java)
                .putExtra(WordSearchActivity.EXTRA_DICT_ID, d.id)
        )
    }

    private fun showOptions(d: DictionaryEntity) {
        val options = ArrayList<Pair<String, () -> Unit>>()
        if (d.canEdit()) {
            options.add("افزودن واژه" to {
                startActivity(
                    Intent(this, AddEditWordActivity::class.java)
                        .putExtra(AddEditWordActivity.EXTRA_DICT_ID, d.id)
                )
            })
            options.add("ویرایش اطلاعات دیکشنری" to { showEditDialog(d) })
            options.add("پشتیبان‌گیری در حساب (همگام‌سازی گوشی‌ها)" to { backup(d) })
            options.add("انتشار عمومی (با تأیید ادمین)" to { confirmPublish(d) })
            if (DictionaryPublisher.remoteId(this, d.id) != null) {
                options.add("وضعیت انتشار / پس‌گرفتن" to { showPublishStatus(d) })
            }
        }
        if (d.canEdit()) {
            options.add("ضبط گروهی صدا" to {
                startActivity(
                    Intent(this, BatchRecordActivity::class.java).putExtra(BatchRecordActivity.EXTRA_DICT_ID, d.id)
                )
            })
        }
        options.add("ادغام / یافتن واژه‌های تکراری" to {
            startActivity(Intent(this, DictionaryMergeActivity::class.java))
        })
        options.add("اشتراک‌گذاری…" to { shareDialog(d) })
        if (d.canEdit()) options.add("آپلود در گیت‌هاب (اشتراک عمومی)" to { startGithubUpload(d) })
        if (d.canEdit() && FileIds.isPublished(this, d.id)) {
            options.add("وضعیت یا حذف از گیت‌هاب" to { showPublishedMenu(d) })
        }
        options.add("QR / لینک مستقیم" to { showQr(d) })
        options.add("ساخت نسخهٔ کپی (قابل‌ویرایش)" to { duplicate(d) })
        options.add("خروجی فایل JSON" to { startAudioExport(d, ExportFormat.JSON) })
        options.add("خروجی فایل SQLite" to { startAudioExport(d, ExportFormat.SQLITE) })
        options.add("خروجی فایل CSV" to {
            exportTarget = d
            exportCsvLauncher.launch(repo.suggestedFileName(d, "csv"))
        })
        options.add("خروجی PDF" to {
            startActivity(
                Intent(this, PdfExportActivity::class.java)
                    .putExtra(PdfExportActivity.EXTRA_DICT_ID, d.id)
            )
        })
        if (d.kind != DictKind.OFFICIAL) {
            options.add("حذف دیکشنری" to { confirmDelete(d) })
        }
        AlertDialog.Builder(this)
            .setTitle(d.name)
            .setItems(options.map { it.first }.toTypedArray()) { _, i -> options[i].second() }
            .showStyled()
    }

    /** انتخاب قالب‌ها (یک یا چند) و ارسال با Share Intent. */
    private fun shareDialog(d: DictionaryEntity) {
        val keys = DictionaryShare.FORMAT_TITLES.map { it.first }
        val titles = DictionaryShare.FORMAT_TITLES.map { it.second }.toTypedArray()
        val checked = BooleanArray(keys.size) { keys[it] == DictionaryShare.FMT_JSON }
        AlertDialog.Builder(this)
            .setTitle("اشتراک‌گذاری «${d.name}»")
            .setMultiChoiceItems(titles, checked) { _, i, on -> checked[i] = on }
            .setPositiveButton("ارسال") { _, _ ->
                val formats = keys.filterIndexed { i, _ -> checked[i] }.toSet()
                if (formats.isEmpty()) {
                    toast("دست‌کم یک قالب را انتخاب کنید.")
                    return@setPositiveButton
                }
                // اگر قالب‌های انتخابی صدا را پشتیبانی کنند (JSON/SQLite) حالت صدا پرسیده می‌شود.
                val fmts = formats.mapNotNull { ExportFormat.fromShareKey(it) }
                askAudioMode(d, fmts) { mode -> doShare(d, formats, mode) }
            }
            .setNeutralButton("QR / لینک") { _, _ -> showQr(d) }
            .setNegativeButton("انصراف", null)
            .showStyled()
    }

    // ------------------------------------------------------------ گیت‌هاب (پارت ۲)

    /** دیالوگ پیشرفت با دکمهٔ لغو؛ متن پیام از بیرون به‌روز می‌شود. */
    private fun progressDialog(title: String, onCancel: () -> Unit): Pair<AlertDialog, android.widget.TextView> {
        val msg = label("در حال آماده‌سازی…", 13f).apply { setPadding(dp(20), dp(16), dp(20), dp(8)) }
        val dlg = AlertDialog.Builder(this)
            .setTitle(title)
            .setView(msg)
            .setCancelable(false)
            .setNegativeButton("لغو") { _, _ -> onCancel() }
            .showStyled()
        return dlg to msg
    }

    private fun importFromGithub(url: String) {
        lateinit var job: kotlinx.coroutines.Job
        val (dlg, msg) = progressDialog("دریافت از گیت‌هاب") { job.cancel() }
        job = lifecycleScope.launch {
            runSafely {
                GithubImporter.fetchPreview(this@MyDictionariesActivity, repo, url) { s ->
                    runOnUiThread { msg.text = s }
                }
            }
                .onSuccess {
                    dlg.dismiss()
                    showImportPreview(it.preview)
                    if (it.audioMissing > 0) toast("${it.audioMissing} فایل صوتی دریافت نشد؛ آن واژه‌ها بدون صدا وارد می‌شوند.")
                }
                .onFailure {
                    dlg.dismiss()
                    toast("دریافت ناموفق بود: ${it.message ?: friendlyError(it)}")
                }
        }
    }

    private fun startGithubUpload(d: DictionaryEntity) {
        if (needLogin()) return
        val formats = listOf(ExportFormat.JSON, ExportFormat.SQLITE)
        AlertDialog.Builder(this)
            .setTitle("قالب فایل برای آپلود")
            .setItems(arrayOf("JSON (پیشنهادی؛ با «باز کردن با» در اپ وارد می‌شود)", "SQLite")) { _, i ->
                val format = formats[i]
                askAudioMode(d, listOf(format)) { mode -> confirmGithubUpload(d, format, mode) }
            }
            .setNegativeButton("انصراف", null)
            .showStyled()
    }

    private fun confirmGithubUpload(d: DictionaryEntity, format: ExportFormat, mode: AudioMode) {
        lifecycleScope.launch {
            // پوشهٔ واقعی (بر پایهٔ زبان واژه‌ها)؛ اگر خواندن واژه‌ها نشد، از روی خودِ دیکشنری
            val folder = runSafely { GithubUploader.targetFolder(repo, d) }
                .getOrElse { GithubUploader.targetFolder(d) }
            AlertDialog.Builder(this@MyDictionariesActivity)
                .setTitle("آپلود در گیت‌هاب")
                .setMessage(
                    "فایل در مخزن عمومی گیت‌هاب ذخیره می‌شود و نام شما در مسیر دیده می‌شود:\n" +
                        "$folder\n\n" +
                        "تا تأیید ادمین، فایل در فهرست اپ فقط برای خودتان نمایش داده می‌شود. " +
                        "توجه: مخزن گیت‌هاب عمومی است و هر کس لینک مستقیم را داشته باشد به فایل دسترسی دارد."
                )
                .setPositiveButton("آپلود") { _, _ -> doGithubUpload(d, format, mode) }
                .setNegativeButton("انصراف", null)
                .showStyled()
        }
    }

    private fun doGithubUpload(d: DictionaryEntity, format: ExportFormat, mode: AudioMode) {
        lateinit var job: kotlinx.coroutines.Job
        val (dlg, msg) = progressDialog("آپلود در گیت‌هاب") { job.cancel() }
        job = lifecycleScope.launch {
            runSafely {
                GithubPublisher.publish(this@MyDictionariesActivity, repo, d, format, mode) { done, total, name ->
                    runOnUiThread { msg.text = "در حال ارسال ${minOf(done + 1, total)} از $total\n$name" }
                }
            }
                .onSuccess { dlg.dismiss(); showPublishDone(it) }
                .onFailure {
                    dlg.dismiss()
                    toast("آپلود ناموفق بود: ${it.message ?: friendlyError(it)}")
                }
        }
    }

    private fun showPublishDone(r: PublishResult) {
        val state = if (r.status == "approved") "تأیید و منتشر شد."
        else "ثبت شد و پس از تأیید ادمین برای عموم نمایش داده می‌شود (تا آن زمان فقط شما آن را می‌بینید)."
        val head = if (r.isUpdate) "نسخهٔ جدید فایل شما" else "فایل شما"
        val extra = if (r.upload.files.size > 1) "\n(${r.upload.files.size - 1} فایل صوتی هم آپلود شد)" else ""
        AlertDialog.Builder(this)
            .setTitle("آپلود شد")
            .setMessage("$head $state\n\nلینک مستقیم:\n${r.downloadUrl}$extra")
            .setPositiveButton("کپی لینک") { _, _ ->
                (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                    .setPrimaryClip(android.content.ClipData.newPlainText("dictionary link", r.downloadUrl))
                toast("لینک کپی شد.")
            }
            .setNeutralButton("ارسال لینک") { _, _ ->
                startActivity(
                    Intent.createChooser(
                        Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, r.downloadUrl),
                        "ارسال لینک"
                    )
                )
            }
            .setNegativeButton("بستن", null)
            .showStyled()
    }

    /** وضعیت فایل در فضای عمومی + حذف (فقط برای سازنده). */
    private fun showPublishedMenu(d: DictionaryEntity) {
        if (needLogin()) return
        val fileId = FileIds.get(this, d.id) ?: return
        lifecycleScope.launch {
            runSafely { PublishedFiles.check(fileId) }
                .onSuccess { st ->
                    when (st) {
                        is FileCheck.Mine -> {
                            val label = when (st.status) {
                                "approved" -> "تأییدشده و منتشر"
                                "rejected" -> "ردشده" + if (st.rejectReason.isNotBlank()) "\nدلیل: ${st.rejectReason}" else ""
                                "withdrawn" -> "از فهرست عمومی خارج شده (اگر فایل هنوز در گیت‌هاب مانده، دکمهٔ حذف را بزنید)"
                                else -> "در انتظار تأیید ادمین"
                            }
                            AlertDialog.Builder(this@MyDictionariesActivity)
                                .setTitle(d.name)
                                .setMessage("وضعیت: $label")
                                .setPositiveButton("حذف از گیت‌هاب") { _, _ -> confirmUnpublish(d, fileId) }
                                .setNegativeButton("بستن", null)
                                .showStyled()
                        }
                        FileCheck.New -> {
                            FileIds.setPublished(this@MyDictionariesActivity, d.id, false)
                            toast("این فایل دیگر در فضای عمومی نیست.")
                        }
                        else -> toast(PublishedFiles.NOT_OWNER_MSG)
                    }
                }
                .onFailure { toast("بررسی ناموفق بود: ${it.message ?: friendlyError(it)}") }
        }
    }

    private fun confirmUnpublish(d: DictionaryEntity, fileId: String) {
        AlertDialog.Builder(this)
            .setTitle("حذف از گیت‌هاب")
            .setMessage(
                "فایل دیکشنری (و صوت‌های مجزای آن) از مخزن گیت‌هاب پاک می‌شود و از فهرست اپ برای همه حذف می‌شود.\n\n" +
                    "دیکشنری روی گوشی شما، پشتیبان ابری و اطلاعات ثبت‌شده‌اش در Firestore می‌ماند " +
                    "و هر وقت خواستید می‌توانید دوباره آپلودش کنید.\n\nادامه می‌دهید؟"
            )
            .setPositiveButton("حذف") { _, _ -> runUnpublish(d, fileId) }
            .setNegativeButton("انصراف", null)
            .showStyled()
    }

    private fun runUnpublish(d: DictionaryEntity, fileId: String) {
        val (dlg, msg) = progressDialog("حذف از گیت‌هاب") { }
        msg.text = "در حال حذف فایل‌ها از مخزن…"
        lifecycleScope.launch {
            runSafely { GithubRemoval.remove(fileId) }
                .onSuccess {
                    dlg.dismiss()
                    FileIds.setPublished(this@MyDictionariesActivity, d.id, false)
                    toast("از گیت‌هاب حذف شد؛ اطلاعات دیکشنری شما در Firestore مانده است.")
                }
                .onFailure {
                    dlg.dismiss()
                    toast("حذف ناموفق بود: ${it.message ?: friendlyError(it)}")
                }
        }
    }

    private fun doShare(d: DictionaryEntity, formats: Set<String>, mode: AudioMode) {
        lifecycleScope.launch {
            toast("در حال آماده‌سازی…")
            runSafely { DictionaryShare.buildIntent(this@MyDictionariesActivity, repo, d, formats, mode) }
                .onSuccess { startActivity(it) }
                .onFailure { toast("اشتراک‌گذاری ناموفق بود: ${it.message}") }
        }
    }

    /** آمار صدا را می‌گیرد و (فقط در صورت نیاز) دیالوگ انتخاب حالت صدا را نشان می‌دهد. */
    private fun askAudioMode(d: DictionaryEntity, formats: Collection<ExportFormat>, onChosen: (AudioMode) -> Unit) {
        if (!AudioSupport.anySupportsAudio(formats)) { // مثلاً فقط PDF/CSV/متن: بدون پرسش
            onChosen(AudioMode.NONE)
            return
        }
        lifecycleScope.launch {
            runSafely { DictionaryExporter.audioStats(this@MyDictionariesActivity, repo.wordsOf(d.id)) }
                .onSuccess { ExportAudioDialog.show(this@MyDictionariesActivity, formats, it, onChosen) }
                .onFailure { toast("خواندن اطلاعات صدا ناموفق بود: ${friendlyError(it)}") }
        }
    }

    /** خروجی JSON/SQLite با انتخاب حالت صدا؛ برای SEPARATE پوشه و برای بقیه فایل منفرد انتخاب می‌شود. */
    private fun startAudioExport(d: DictionaryEntity, format: ExportFormat) {
        exportTarget = d
        pendingFormat = format
        askAudioMode(d, listOf(format)) { mode ->
            pendingAudioMode = mode
            if (mode == AudioMode.SEPARATE) {
                toast("پوشهٔ مقصد را انتخاب کنید؛ فایل دیکشنری و پوشهٔ صوت‌ها در آن ساخته می‌شود.")
                exportTreeLauncher.launch(null)
            } else when (format) {
                ExportFormat.JSON -> exportLauncher.launch(repo.suggestedFileName(d))
                ExportFormat.SQLITE -> exportSqliteLauncher.launch(repo.suggestedFileName(d, "sqlite"))
                else -> Unit
            }
        }
    }

    private fun needLogin(): Boolean {
        if (AuthRepository.isSignedIn()) return false
        toast("ابتدا وارد حساب شوید.")
        startActivity(Intent(this, AuthActivity::class.java))
        return true
    }

    private fun backup(d: DictionaryEntity) {
        if (needLogin()) return
        lifecycleScope.launch {
            toast("در حال پشتیبان‌گیری…")
            runSafely { CloudBackup.backup(this@MyDictionariesActivity, d, repo.wordsOf(d.id)) }
                .onSuccess { toast("$it واژه در حساب شما ذخیره شد") }
                .onFailure { toast("پشتیبان‌گیری ناموفق بود: ${friendlyError(it)}") }
        }
    }

    private fun showRestore() {
        if (needLogin()) return
        lifecycleScope.launch {
            runSafely { CloudBackup.list() }
                .onSuccess { list ->
                    if (list.isEmpty()) {
                        toast("پشتیبانی در حساب شما نیست.")
                        return@onSuccess
                    }
                    val names = list.map { "${it.name} (${it.wordCount} واژه)" }.toTypedArray()
                    AlertDialog.Builder(this@MyDictionariesActivity)
                        .setTitle("بازیابی از حساب")
                        .setItems(names) { _, i -> restoreOrDelete(list[i]) }
                        .setNegativeButton("بستن", null)
                        .showStyled()
                }
                .onFailure { toast(friendlyError(it)) }
        }
    }

    private fun restoreOrDelete(b: BackupInfo) {
        AlertDialog.Builder(this)
            .setTitle(b.name)
            .setMessage("بازیابی، دیکشنری هم‌شناسه روی این گوشی را با نسخهٔ حساب جایگزین می‌کند.")
            .setPositiveButton("بازیابی") { _, _ ->
                lifecycleScope.launch {
                    runSafely { CloudBackup.restore(this@MyDictionariesActivity, repo, b) }
                        .onSuccess { toast("$it واژه بازیابی شد"); refresh() }
                        .onFailure { toast("بازیابی ناموفق بود: ${friendlyError(it)}") }
                }
            }
            .setNeutralButton("حذف پشتیبان") { _, _ ->
                lifecycleScope.launch {
                    runSafely { CloudBackup.delete(b) }
                        .onSuccess { toast("پشتیبان حذف شد") }
                        .onFailure { toast(friendlyError(it)) }
                }
            }
            .setNegativeButton("انصراف", null)
            .showStyled()
    }

    private fun confirmPublish(d: DictionaryEntity) {
        if (!AuthRepository.isSignedIn()) {
            toast("برای انتشار باید وارد حساب شوید.")
            startActivity(Intent(this, AuthActivity::class.java))
            return
        }
        AlertDialog.Builder(this)
            .setTitle("انتشار عمومی")
            .setMessage(
                "«${d.name}» با همهٔ واژه‌هایش برای بررسی ادمین ارسال می‌شود و پس از تأیید همه می‌توانند آن را دانلود کنند.\n\n" +
                    "با ارسال، تأیید می‌کنید محتوا را خودتان نوشته‌اید یا حق انتشارش را دارید و اجازهٔ استفادهٔ عمومی از آن را می‌دهید."
            )
            .setPositiveButton("ارسال") { _, _ ->
                lifecycleScope.launch {
                    toast("در حال ارسال…")
                    runSafely { DictionaryPublisher.publish(this@MyDictionariesActivity, d, repo.wordsOf(d.id)) }
                        .onSuccess { toast(if (it == "approved") "دیکشنری منتشر شد" else "برای بررسی ادمین ارسال شد") }
                        .onFailure { toast("انتشار ناموفق بود: ${friendlyError(it)}") }
                }
            }
            .setNegativeButton("انصراف", null)
            .showStyled()
    }

    private fun showPublishStatus(d: DictionaryEntity) {
        lifecycleScope.launch {
            runSafely { DictionaryPublisher.remoteStatus(this@MyDictionariesActivity, d.id) }
                .onSuccess { st ->
                    if (st == null) {
                        toast("این انتشار دیگر وجود ندارد.")
                        return@onSuccess
                    }
                    val text = when (st.first) {
                        "approved" -> "منتشر شده است."
                        "rejected" -> "رد شده است.\nدلیل: ${st.second.ifBlank { "ثبت نشده" }}"
                        else -> "در انتظار بررسی ادمین."
                    }
                    AlertDialog.Builder(this@MyDictionariesActivity)
                        .setTitle("وضعیت انتشار")
                        .setMessage(text)
                        .setPositiveButton("پس‌گرفتن از انتشار") { _, _ ->
                            lifecycleScope.launch {
                                runSafely { DictionaryPublisher.withdraw(this@MyDictionariesActivity, d.id) }
                                    .onSuccess { toast("از انتشار پس گرفته شد") }
                                    .onFailure { toast(friendlyError(it)) }
                            }
                        }
                        .setNegativeButton("بستن", null)
                        .showStyled()
                }
                .onFailure { toast(friendlyError(it)) }
        }
    }

    private fun confirmDelete(d: DictionaryEntity) {
        AlertDialog.Builder(this)
            .setMessage("«${d.name}» با همهٔ واژه‌هایش حذف شود؟ این کار برگشت‌پذیر نیست.")
            .setPositiveButton("حذف") { _, _ ->
                lifecycleScope.launch {
                    repo.deleteDictionary(d.id)
                    refresh()
                }
            }
            .setNegativeButton("انصراف", null)
            .showStyled()
    }

    private class DictDraft(
        var name: String = "",
        var desc: String = "",
        var langId: String = "multi",
        var script: String = "",
        var dir: String = "rtl",
        var font: String = "",
        var fields: MutableList<CustomField> = ArrayList(),
        /** نام فعلی فیلد ← نام اصلی آن در دیکشنری (برای انتقال مقدارها هنگام تغییر نام). */
        val origin: HashMap<String, String> = HashMap()
    )

    /** ویزارد ساخت/ویرایش: گام ۱ اطلاعات پایه و فونت، گام ۲ فیلدهای سفارشی، گام ۳ شروع افزودن واژه. */
    private fun showEditDialog(existing: DictionaryEntity?) {
        val draft = DictDraft(
            name = existing?.name.orEmpty(),
            desc = existing?.description.orEmpty(),
            langId = existing?.language ?: "multi",
            script = existing?.script.orEmpty(),
            dir = existing?.direction ?: "rtl",
            font = existing?.defaultFont.orEmpty(),
            fields = CustomFieldsJson.parseFields(existing?.customFields).toMutableList()
        )
        showInfoStep(draft, existing)
    }

    private fun showInfoStep(draft: DictDraft, existing: DictionaryEntity?) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(4))
        }
        val nameBox = EditText(this).apply { hint = "نام دیکشنری (اجباری)"; setText(draft.name) }
        val descBox = EditText(this).apply { hint = "توضیحات (اختیاری)"; setText(draft.desc) }
        val langNames = listOf("چندزبانه / نامشخص") + languageLabels()
        val langSpinner = Spinner(this).apply {
            adapter = android.widget.ArrayAdapter(this@MyDictionariesActivity, android.R.layout.simple_spinner_dropdown_item, langNames)
            val idx = LanguageCatalog.all.indexOfFirst { it.id == draft.langId }
            setSelection(if (idx >= 0) idx + 1 else 0)
        }
        val dirSpinner = Spinner(this).apply {
            adapter = android.widget.ArrayAdapter(
                this@MyDictionariesActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("راست به چپ (RTL)", "چپ به راست (LTR)")
            )
            setSelection(if (draft.dir == "ltr") 1 else 0)
        }
        val fontOptions = FontResolver.options(this)
        val fontSpinner = Spinner(this).apply {
            adapter = android.widget.ArrayAdapter(
                this@MyDictionariesActivity, android.R.layout.simple_spinner_dropdown_item, fontOptions.map { it.second }
            )
            setSelection(fontOptions.indexOfFirst { it.first == draft.font }.coerceAtLeast(0))
        }
        val scriptBox = EditText(this).apply { hint = "دبیره / خط پیش‌فرض (اختیاری)"; setText(draft.script) }
        box.addView(TextView(this).apply { text = if (existing == null) "گام ۱ از ۲ — اطلاعات پایه" else "ویرایش — اطلاعات پایه" })
        if (existing == null) {
            box.addView(android.widget.Button(this).apply {
                text = "ساخت از QR / لینک مستقیم"
                isAllCaps = false
                setOnClickListener { showLinkMenu() }
            })
        }
        box.addView(nameBox)
        box.addView(descBox)
        box.addView(TextView(this).apply { text = "زبان" })
        box.addView(langSpinner)
        box.addView(scriptBox)
        box.addView(TextView(this).apply { text = "جهت نوشتار" })
        box.addView(dirSpinner)
        box.addView(TextView(this).apply { text = "فونت پیش‌فرض نمایش واژه‌های این دیکشنری" })
        box.addView(fontSpinner)

        AlertDialog.Builder(this)
            .setTitle(if (existing == null) "دیکشنری جدید" else "ویرایش دیکشنری")
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("بعدی", null)
            .setNegativeButton("انصراف", null)
            .create()
            .also { dlg ->
                dlg.setOnShowListener {
                    dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        val name = nameBox.text.toString().trim()
                        if (name.isEmpty()) {
                            nameBox.error = "نام را بنویسید"
                            return@setOnClickListener
                        }
                        draft.name = name
                        draft.desc = descBox.text.toString().trim()
                        draft.langId = if (langSpinner.selectedItemPosition == 0) "multi"
                        else LanguageCatalog.all[langSpinner.selectedItemPosition - 1].id
                        draft.script = scriptBox.text.toString().trim()
                        draft.dir = if (dirSpinner.selectedItemPosition == 1) "ltr" else "rtl"
                        draft.font = fontOptions[fontSpinner.selectedItemPosition].first
                        dlg.dismiss()
                        showFieldsStep(draft, existing)
                    }
                }
                dlg.showStyled()
            }
    }

    private fun showFieldsStep(draft: DictDraft, existing: DictionaryEntity?) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(4))
        }
        val listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        fun renderList() {
            listBox.removeAllViews()
            if (draft.fields.isEmpty()) {
                listBox.addView(TextView(this).apply { text = "هنوز فیلد سفارشی‌ای تعریف نشده است. (اختیاری)" })
            }
            for (f in draft.fields.toList()) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = android.view.Gravity.CENTER_VERTICAL
                }
                row.addView(
                    TextView(this).apply { text = "${f.name}  (${CustomFieldsJson.typeTitle(f.type)})" },
                    LinearLayout.LayoutParams(0, -2, 1f)
                )
                row.addView(TextView(this).apply {
                    text = "  ✎  "
                    textSize = 18f
                    setOnClickListener { editFieldDialog(draft, f) { renderList() } }
                })
                row.addView(TextView(this).apply {
                    text = "  ✕  "
                    textSize = 18f
                    setOnClickListener {
                        draft.fields.remove(f)
                        renderList()
                    }
                })
                listBox.addView(row)
            }
        }

        box.addView(TextView(this).apply {
            text = if (existing == null) "گام ۲ از ۲ — فیلدهای سفارشی (اختیاری)" else "فیلدهای سفارشی"
        })
        box.addView(TextView(this).apply { text = "افزودن سریع:" })
        val presets = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val presetScroll = android.widget.HorizontalScrollView(this).apply { addView(presets) }
        for (p in CustomFieldsJson.PRESETS) {
            presets.addView(android.widget.Button(this).apply {
                text = p.name
                isAllCaps = false
                setOnClickListener {
                    if (draft.fields.none { it.name == p.name }) draft.fields.add(p)
                    renderList()
                }
            })
        }
        box.addView(presetScroll)
        box.addView(listBox)
        box.addView(TextView(this).apply { text = "فیلد دلخواه:" })
        val nameBox = EditText(this).apply { hint = "نام فیلد (مثلاً «منبع»)" }
        val typeSpinner = Spinner(this).apply {
            adapter = android.widget.ArrayAdapter(
                this@MyDictionariesActivity, android.R.layout.simple_spinner_dropdown_item,
                CustomFieldsJson.TYPES.map { it.second }
            )
        }
        box.addView(nameBox)
        box.addView(typeSpinner)
        box.addView(android.widget.Button(this).apply {
            text = "افزودن فیلد"
            isAllCaps = false
            setOnClickListener {
                val n = nameBox.text.toString().trim()
                when {
                    n.isEmpty() -> nameBox.error = "نام فیلد را بنویسید"
                    draft.fields.any { it.name == n } -> nameBox.error = "این نام تکراری است"
                    else -> {
                        draft.fields.add(CustomField(n, CustomFieldsJson.TYPES[typeSpinner.selectedItemPosition].first))
                        nameBox.setText("")
                        renderList()
                    }
                }
            }
        })
        renderList()

        AlertDialog.Builder(this)
            .setTitle(if (existing == null) "دیکشنری جدید" else "ویرایش دیکشنری")
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton(if (existing == null) "ساخت دیکشنری" else "ذخیره") { _, _ -> finishWizard(draft, existing) }
            .setNeutralButton("بازگشت") { _, _ -> showInfoStep(draft, existing) }
            .setNegativeButton("انصراف", null)
            .showStyled()
    }

    private fun finishWizard(draft: DictDraft, existing: DictionaryEntity?) {
        lifecycleScope.launch {
            val fieldsJson = CustomFieldsJson.fieldsToJson(draft.fields)
            if (existing == null) {
                val d = repo.createDictionary(
                    draft.name, draft.desc, draft.langId, draft.script, draft.dir,
                    ProfileRepository.authorLabel(), draft.font, fieldsJson
                )
                refresh()
                // گام ۳: شروع افزودن واژه
                AlertDialog.Builder(this@MyDictionariesActivity)
                    .setTitle("دیکشنری ساخته شد")
                    .setMessage("«${d.name}» آماده است. اکنون اولین واژه را اضافه می‌کنید؟")
                    .setPositiveButton("افزودن واژه") { _, _ ->
                        startActivity(
                            Intent(this@MyDictionariesActivity, AddEditWordActivity::class.java)
                                .putExtra(AddEditWordActivity.EXTRA_DICT_ID, d.id)
                        )
                    }
                    .setNegativeButton("بعداً", null)
                    .showStyled()
            } else {
                repo.saveDictionary(
                    existing.copy(
                        name = draft.name, description = draft.desc, language = draft.langId,
                        script = draft.script, direction = draft.dir,
                        defaultFont = draft.font, customFields = fieldsJson
                    )
                )
                // فیلدهایی که فقط نامشان عوض شده: مقدار واژه‌ها زیر نام جدید منتقل می‌شود
                val mapping = draft.origin.filter { it.key != it.value }.entries.associate { it.value to it.key }
                if (mapping.isNotEmpty()) {
                    val n = repo.renameCustomFieldValues(existing.id, mapping)
                    if (n > 0) toast("مقدار فیلد در $n واژه به نام جدید منتقل شد")
                }
                refresh()
            }
        }
    }

    // ------------------------------------------------------------ تغییر نام فیلد (با حفظ مقدارها)

    private fun editFieldDialog(draft: DictDraft, f: CustomField, done: () -> Unit) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(4))
        }
        val nameBox = EditText(this).apply { hint = "نام فیلد"; setText(f.name) }
        val typeSpinner = Spinner(this).apply {
            adapter = android.widget.ArrayAdapter(
                this@MyDictionariesActivity, android.R.layout.simple_spinner_dropdown_item,
                CustomFieldsJson.TYPES.map { it.second }
            )
            setSelection(CustomFieldsJson.TYPES.indexOfFirst { it.first == f.type }.coerceAtLeast(0))
        }
        box.addView(nameBox)
        box.addView(typeSpinner)
        box.addView(TextView(this).apply {
            text = "با تغییر نام، مقدارهایی که واژه‌ها برای این فیلد دارند حفظ و به نام جدید منتقل می‌شوند."
            textSize = 11f
        })
        AlertDialog.Builder(this)
            .setTitle("ویرایش فیلد")
            .setView(box)
            .setPositiveButton("ثبت", null)
            .setNegativeButton("انصراف", null)
            .create()
            .also { dlg ->
                dlg.setOnShowListener {
                    dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        val n = nameBox.text.toString().trim()
                        when {
                            n.isEmpty() -> nameBox.error = "نام فیلد را بنویسید"
                            n != f.name && draft.fields.any { it.name == n } -> nameBox.error = "این نام تکراری است"
                            else -> {
                                val idx = draft.fields.indexOfFirst { it.name == f.name }
                                if (idx >= 0) {
                                    if (n != f.name) {
                                        val orig = draft.origin.remove(f.name) ?: f.name
                                        draft.origin[n] = orig
                                    }
                                    draft.fields[idx] = CustomField(n, CustomFieldsJson.TYPES[typeSpinner.selectedItemPosition].first)
                                }
                                dlg.dismiss()
                                done()
                            }
                        }
                    }
                }
                dlg.showStyled()
            }
    }

    // ------------------------------------------------------------ کپی، QR و لینک

    private fun duplicate(d: DictionaryEntity) {
        val nameBox = EditText(this).apply { setText("${d.name} (کپی)") }
        AlertDialog.Builder(this)
            .setTitle("ساخت نسخهٔ کپی")
            .setMessage("یک دیکشنری شخصی و قابل‌ویرایش با همهٔ واژه‌ها (و صداها) ساخته می‌شود.")
            .setView(nameBox)
            .setPositiveButton("بساز") { _, _ ->
                val name = nameBox.text.toString().trim().ifEmpty { "${d.name} (کپی)" }
                lifecycleScope.launch {
                    runSafely { repo.duplicateDictionary(d.id, name) }
                        .onSuccess { toast("«${it.name}» ساخته شد"); refresh() }
                        .onFailure { toast(it.message ?: "کپی ناموفق بود.") }
                }
            }
            .setNegativeButton("انصراف", null)
            .showStyled()
    }

    private fun showQr(d: DictionaryEntity) {
        lifecycleScope.launch {
            runSafely { DictionaryLink.forDictionary(this@MyDictionariesActivity, repo, d) }
                .onSuccess { startActivity(DictionaryQrActivity.intent(this@MyDictionariesActivity, "«${d.name}»", it.link, it.note)) }
                .onFailure { toast(it.message ?: "ساخت QR ناموفق بود.") }
        }
    }

    /** اسکن QR، تصویر QR از گالری، یا چسباندن لینک. */
    private fun showLinkMenu() {
        val items = arrayOf("اسکن QR با دوربین", "انتخاب تصویر QR از گالری", "چسباندن لینک")
        AlertDialog.Builder(this)
            .setTitle("ورود با QR / لینک")
            .setItems(items) { _, i ->
                when (i) {
                    0 -> scanLauncher.launch(
                        ScanOptions().apply {
                            setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                            setPrompt("QR دیکشنری را داخل کادر بگیرید")
                            setBeepEnabled(false)
                            setOrientationLocked(false)
                        }
                    )
                    1 -> qrImageLauncher.launch("image/*")
                    else -> showPasteDialog()
                }
            }
            .setNegativeButton("بستن", null)
            .showStyled()
    }

    private fun showPasteDialog() {
        val clip = (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager)
            .primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
        val box = EditText(this).apply {
            hint = "dabirelrani://dictionary/… یا لینک فایل گیت‌هاب"
            if (DictionaryLink.parse(clip) != null || GithubLinks.normalize(clip) != null) setText(clip)
        }
        AlertDialog.Builder(this)
            .setTitle("چسباندن لینک دیکشنری")
            .setView(box)
            .setPositiveButton("ورود") { _, _ -> handleLink(box.text.toString()) }
            .setNegativeButton("انصراف", null)
            .showStyled()
    }

    private fun decodeQrImage(uri: android.net.Uri) {
        lifecycleScope.launch {
            val text = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
                    var sample = 1
                    while (bounds.outWidth / sample > 1600 || bounds.outHeight / sample > 1600) sample *= 2
                    val bmp = contentResolver.openInputStream(uri)?.use {
                        android.graphics.BitmapFactory.decodeStream(
                            it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
                        )
                    }
                    bmp?.let { DictionaryLink.decodeBitmap(it) }
                } catch (e: Exception) {
                    null
                }
            }
            if (text == null) toast("QR در این تصویر پیدا نشد.") else handleLink(text)
        }
    }

    /** متن QR یا لینک را بررسی می‌کند: لینک آنلاین ← صفحهٔ دانلود، لینک فشرده ← پیش‌نمایش ورود. */
    private fun handleLink(text: String) {
        GithubLinks.normalize(text)?.let { importFromGithub(it); return }
        when (val p = DictionaryLink.parse(text)) {
            null -> toast("این QR یا لینک، دیکشنری «دبیره ایرانی» نیست.")
            is DictionaryLink.Parsed.Remote -> startActivity(
                Intent(this, DownloadActivity::class.java).putExtra(DownloadActivity.EXTRA_OPEN_ID, p.id)
            )
            is DictionaryLink.Parsed.Inline -> lifecycleScope.launch {
                runSafely { repo.buildPreview(p.file, p.file.dictionary?.name ?: "دیکشنری QR") }
                    .onSuccess { showImportPreview(it) }
                    .onFailure { toast(it.message ?: "خواندن QR ناموفق بود.") }
            }
        }
    }

    // ------------------------------------------------------------ ورود از فایل

    private fun startImport(uri: android.net.Uri) {
        val fallback = (uri.lastPathSegment ?: "دیکشنری واردشده")
            .substringAfterLast('/').removeSuffix(".json").ifBlank { "دیکشنری واردشده" }
        lifecycleScope.launch {
            runSafely { repo.parseImport(uri, fallback) }
                .onSuccess { showImportPreview(it) }
                .onFailure { toast(it.message ?: "فایل خوانده نشد.") }
        }
    }

    private fun showImportPreview(p: ImportPreview) {
        if (p.words.isEmpty()) {
            toast("هیچ واژهٔ معتبری در فایل نبود. هر واژه دست‌کم به term و farsi (یا english) نیاز دارد.")
            return
        }
        val sample = p.words.take(3).joinToString("\n") { "${it.term}  =  ${it.farsi.ifBlank { it.english }}" }
        val msg = buildString {
            append("نام: ${p.name}\n")
            append("واژهٔ معتبر: ${p.words.size}\n")
            if (p.invalid > 0) append("نامعتبر (نادیده): ${p.invalid}\n")
            if (p.duplicatesInFile > 0) append("تکراری داخل فایل (نادیده): ${p.duplicatesInFile}\n")
            append("\nنمونه:\n$sample")
            if (p.existing != null) append("\n\nدیکشنری شخصی هم‌نامی وجود دارد؛ چه کنیم؟")
        }
        val b = AlertDialog.Builder(this).setTitle("پیش‌نمایش ورود").setMessage(msg)
        if (p.existing != null) {
            b.setPositiveButton("ادغام") { _, _ -> doImport(p, ImportMode.MERGE) }
            b.setNeutralButton("جایگزینی") { _, _ -> doImport(p, ImportMode.REPLACE) }
            b.setNegativeButton("نسخهٔ جدید") { _, _ -> doImport(p, ImportMode.NEW) }
        } else {
            b.setPositiveButton("وارد کن") { _, _ -> doImport(p, ImportMode.NEW) }
            b.setNegativeButton("انصراف", null)
        }
        b.showStyled()
    }

    private fun doImport(p: ImportPreview, mode: ImportMode) {
        lifecycleScope.launch {
            runSafely { repo.applyImport(p, mode) }
                .onSuccess { (d, n) ->
                    // شناسهٔ غیرقابل‌تغییر فایل همراه دیکشنری می‌ماند (مالکیت در Firestore به آن وصل است).
                    FileIds.adopt(this@MyDictionariesActivity, d.id, p.meta?.fileId)
                    toast("$n واژه در «${d.name}» وارد شد")
                    refresh()
                }
                .onFailure { toast("ورود ناموفق بود: ${it.message}") }
        }
    }
}
