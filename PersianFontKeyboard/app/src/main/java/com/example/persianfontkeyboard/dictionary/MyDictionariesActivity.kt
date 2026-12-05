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
import com.example.persianfontkeyboard.AppLang

/** دیکشنری‌های من: مشاهده، ساخت، ویرایش، حذف، ورود از فایل (JSON، CSV، SQLite، Excel، Word) و خروجی همین قالب‌ها + PDF. */
class MyDictionariesActivity : BaseDictActivity() {

    companion object {
        const val EXTRA_ACTION = "action"
        const val ACTION_CREATE = "create"
        const val ACTION_IMPORT = "import"
        /** منوی «ذخیره / دریافت از حافظه»: ورود فایل یا خروجی گرفتن از یک دیکشنری. */
        const val ACTION_STORAGE = "storage"
        const val ACTION_IMPORT_URI = "import_uri"
        const val ACTION_LINK_MENU = "link_menu"
        const val ACTION_IMPORT_LINK = "import_link"
        const val EXTRA_LINK = "link"
    }

    private lateinit var repo: DictionaryRepository
    private lateinit var list: LinearLayout
    /** ادمین اصلی؟ (در refresh خوانده می‌شود؛ برای نمایش گزینه‌های مدیریت دیکشنری مشارکتی) */
    private var superAdmin = false
    private var exportTarget: DictionaryEntity? = null
    /** انتخاب کاربر برای صدا در خروجی جاری (پارت ۱). */
    private var pendingAudioMode: AudioMode = AudioMode.NONE
    private var pendingFormat: ExportFormat = ExportFormat.JSON

    override fun screenTitle(): String = AppLang.t("دیکشنری‌های من", "My dictionaries")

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
                        .onFailure { toast(AppLang.t("خروجی ناموفق بود: ${friendlyError(it)}", "Export failed: ${friendlyError(it)}")) }
                }
            }
        }

    private val exportCsvLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
            val d = exportTarget
            if (uri != null && d != null) {
                lifecycleScope.launch {
                    runSafely { repo.exportCsv(d.id, uri) }
                        .onSuccess { toast(AppLang.t("$it واژه در فایل CSV ذخیره شد", "$it words saved in the CSV file")) }
                        .onFailure { toast(AppLang.t("خروجی ناموفق بود: ${friendlyError(it)}", "Export failed: ${friendlyError(it)}")) }
                }
            }
        }

    private val exportXlsxLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument(ExportFormat.XLSX.mime)) { uri ->
            val d = exportTarget
            if (uri != null && d != null) {
                lifecycleScope.launch {
                    runSafely { repo.exportXlsx(d.id, uri) }
                        .onSuccess { toast(AppLang.t("$it واژه در فایل Excel ذخیره شد", "$it words saved in the Excel file")) }
                        .onFailure { toast(AppLang.t("خروجی ناموفق بود: ${friendlyError(it)}", "Export failed: ${friendlyError(it)}")) }
                }
            }
        }

    private val exportDocxLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument(ExportFormat.DOCX.mime)) { uri ->
            val d = exportTarget
            if (uri != null && d != null) {
                lifecycleScope.launch {
                    runSafely { repo.exportDocx(d.id, uri) }
                        .onSuccess { toast(AppLang.t("$it واژه در فایل Word ذخیره شد", "$it words saved in the Word file")) }
                        .onFailure { toast(AppLang.t("خروجی ناموفق بود: ${friendlyError(it)}", "Export failed: ${friendlyError(it)}")) }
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
                        .onFailure { toast(AppLang.t("خروجی ناموفق بود: ${friendlyError(it)}", "Export failed: ${friendlyError(it)}")) }
                }
            }
        }

    /** حالت «فایل‌های صوتی مجزا»: کاربر پوشه را انتخاب می‌کند و فایل + پوشهٔ صوت‌ها در آن ساخته می‌شود. */
    private val exportTreeLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
            val d = exportTarget
            if (tree != null && d != null) {
                lifecycleScope.launch {
                    toast(AppLang.t("در حال ساخت فایل‌ها…", "Creating the files…"))
                    runSafely {
                        DictionaryExporter.exportToTree(this@MyDictionariesActivity, repo, d, pendingFormat, tree)
                    }
                        .onSuccess { toast(it.summary()) }
                        .onFailure { toast(AppLang.t("خروجی ناموفق بود: ${friendlyError(it)}", "Export failed: ${friendlyError(it)}")) }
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
        actions.addView(button(AppLang.t("＋ دیکشنری جدید", "＋ New dictionary")) { showEditDialog(null) }, LinearLayout.LayoutParams(0, -2, 1f))
        actions.addView(
            button(AppLang.t("ورود از فایل JSON / CSV / Excel / Word / SQLite", "Import from a JSON / CSV / Excel / Word / SQLite file"), filled = false) { importLauncher.launch(arrayOf("*/*")) },
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        content.addView(actions, lp())
        content.addView(button(AppLang.t("ورود با QR / لینک مستقیم", "Import with QR / direct link"), filled = false) { showLinkMenu() }, lp(4))
        content.addView(
            button(AppLang.t("مرور دیکشنری‌های گیت‌هاب", "Browse GitHub dictionaries"), filled = false) {
                startActivity(Intent(this, GithubBrowserActivity::class.java))
            },
            lp(4)
        )
        content.addView(button(AppLang.t("بازیابی دیکشنری‌ها از حساب", "Restore dictionaries from the account"), filled = false) { showRestore() }, lp(4))
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(list, lp(8))

        val scroll = ScrollView(this)
        scroll.addView(content, -1, -2)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        if (savedInstanceState == null) {
            when (intent.getStringExtra(EXTRA_ACTION)) {
                ACTION_CREATE -> showEditDialog(null)
                ACTION_IMPORT -> importLauncher.launch(arrayOf("*/*"))
                ACTION_STORAGE -> showStorageMenu()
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
        DictKind.OFFICIAL -> AppLang.t("رسمی", "Official")
        DictKind.PERSONAL -> AppLang.t("شخصی", "Personal")
        DictKind.IMPORTED -> AppLang.t("واردشده", "Imported")
        DictKind.DOWNLOADED -> AppLang.t("دانلودشده (رسمی)", "Downloaded (official)")
        DictKind.COLLAB -> AppLang.t("🤝 مشارکتی", "🤝 Collaborative")
        else -> AppLang.t("اشتراکی (کش)", "Shared (cache)")
    }

    private fun refresh() {
        lifecycleScope.launch {
            repo.ensureSeeded()
            val all = repo.allDictionaries()
            if (all.any { it.dictionary.isCollab() }) superAdmin = runSafely { CollabRemote.isSuperAdmin() }.getOrDefault(false)
            list.removeAllViews()
            for (item in all) {
                val d = item.dictionary
                val c = card().apply { setOnClickListener { openDictionary(d) } }
                c.addView(label(d.name, 15f, bold = true))
                val sub = listOf(
                    kindTitle(d.kind),
                    AppLang.t("${item.wordCount} واژه", "${item.wordCount} words"),
                    if (d.language == "multi") AppLang.t("چندزبانه", "Multilingual") else LanguageCatalog.displayName(d.language)
                ).filter { it.isNotBlank() }.joinToString("  ·  ")
                c.addView(label(sub, 11.5f, secondary = true), lp(2))
                if (d.isCollab()) c.addView(label(collabLine(d), 11f, secondary = true), lp(2))
                if (d.description.isNotBlank()) c.addView(label(d.description, 12f), lp(4))
                val row = LinearLayout(this@MyDictionariesActivity).apply { orientation = LinearLayout.HORIZONTAL }
                row.addView(button(AppLang.t("مشاهده", "View"), filled = false) { openDictionary(d) }, LinearLayout.LayoutParams(0, -2, 1f))
                row.addView(button(AppLang.t("اشتراک", "Share"), filled = false) { shareDialog(d) }, LinearLayout.LayoutParams(0, -2, 1f))
                row.addView(button(AppLang.t("گزینه‌ها", "Options")) { showOptions(d) }, LinearLayout.LayoutParams(0, -2, 1f))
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

    private fun myUid(): String = AuthRepository.currentUser()?.uid.orEmpty()

    private fun isOwnerOf(d: DictionaryEntity): Boolean = d.isCollab() && myUid().isNotBlank() && d.ownerId == myUid()

    /** «سازنده: …  ·  ویرایش دیگران: باز/بسته» برای کارت دیکشنری مشارکتی. */
    private fun collabLine(d: DictionaryEntity): String {
        val owner = if (isOwnerOf(d)) AppLang.t("شما سازنده‌اید", "You are the owner")
        else AppLang.t("سازنده: ${d.authorName}", "Owner: ${d.authorName}")
        val open = if (d.collabOpen) AppLang.t("ویرایش دیگران: باز", "Editing by others: open")
        else AppLang.t("ویرایش دیگران: بسته", "Editing by others: closed")
        return "$owner  ·  $open"
    }

    /** گزینه‌های دیکشنری مشارکتی: مالک/ادمین اصلی اطلاعات را عوض می‌کنند؛ همه می‌توانند واژه بیفزایند و همگام کنند. */
    private fun showCollabOptions(d: DictionaryEntity) {
        val owner = isOwnerOf(d)
        val options = ArrayList<Pair<String, () -> Unit>>()
        options.add(AppLang.t("افزودن واژه", "Add word") to {
            startActivity(Intent(this, AddEditWordActivity::class.java).putExtra(AddEditWordActivity.EXTRA_DICT_ID, d.id))
        })
        options.add(AppLang.t("همگام‌سازی با نسخهٔ آنلاین", "Sync with the online version") to { syncCollab(d) })
        if (owner || superAdmin) {
            options.add(
                (if (owner) AppLang.t("ویرایش اطلاعات دیکشنری", "Edit dictionary info")
                else AppLang.t("ویرایش اطلاعات (ادمین اصلی)", "Edit info (main admin)")) to { showEditDialog(d) }
            )
            options.add(
                (if (d.collabOpen) AppLang.t("بستن ویرایش برای دیگران", "Close editing for others")
                else AppLang.t("باز کردن ویرایش برای دیگران", "Open editing for others")) to { toggleCollabOpen(d) }
            )
        }
        options.add(AppLang.t("اشتراک‌گذاری…", "Share…") to { shareDialog(d) })
        if (owner || superAdmin) {
            options.add(AppLang.t("آپلود در گیت‌هاب (اشتراک عمومی)", "Upload to GitHub (public sharing)") to { startCollabGithub(d) })
            if (FileIds.isPublished(this, d.id)) {
                options.add(AppLang.t("وضعیت یا حذف از گیت‌هاب", "Status or delete from GitHub") to { showPublishedMenu(d) })
            }
        }
        options.add(AppLang.t("QR / لینک مستقیم", "QR / direct link") to { showQr(d) })
        options.add(AppLang.t("ساخت نسخهٔ کپی (شخصی و قابل‌ویرایش)", "Make a copy (personal and editable)") to { duplicate(d) })
        options.add(AppLang.t("خروجی فایل JSON", "Export JSON file") to { startAudioExport(d, ExportFormat.JSON) })
        options.add(AppLang.t("خروجی فایل CSV", "Export CSV file") to { exportCsv(d) })
        options.add(AppLang.t("خروجی فایل Excel (XLSX)", "Export Excel file (XLSX)") to { exportXlsx(d) })
        options.add(AppLang.t("خروجی فایل Word (DOCX)", "Export Word file (DOCX)") to { exportDocx(d) })
        options.add(AppLang.t("خروجی PDF", "Export PDF") to { exportPdf(d) })
        options.add(AppLang.t("حذف از این گوشی", "Remove from this phone") to { confirmDelete(d) })
        if (owner || superAdmin) {
            options.add(AppLang.t("حذف دیکشنری برای همه (آنلاین)", "Delete the dictionary for everyone (online)") to { confirmDeleteCollabEverywhere(d) })
        }
        AlertDialog.Builder(this)
            .setTitle(d.name)
            .setItems(options.map { it.first }.toTypedArray()) { _, i -> options[i].second() }
            .showStyled()
    }

    /**
     * انتشار یک «عکس لحظه‌ای» از دیکشنری مشارکتی در گیت‌هاب. اول با نسخهٔ آنلاین همگام می‌شود، صدای آنلاین واژه‌ها را
     * روی گوشی می‌گیرد (تا فایل منتشرشده صدا را همراه داشته باشد) و بعد همان جریان آپلود دیکشنری‌های عادی اجرا می‌شود.
     * فایل منتشرشده یک دیکشنری معمولی و دانلودشدنی است (مرور گیت‌هاب / فهرست دانلود پس از تأیید).
     */
    private fun startCollabGithub(d: DictionaryEntity) {
        if (needLogin()) return
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("آپلود دیکشنری مشارکتی در گیت‌هاب", "Upload the collaborative dictionary to GitHub"))
            .setMessage(
                AppLang.t(
                    "آخرین نسخهٔ دیکشنری (با واژه‌ها و صدای همهٔ مشارکت‌کنندگان) به‌صورت یک فایل ثابت در مخزن عمومی گیت‌هاب و به نام شما منتشر می‌شود و دیگران می‌توانند آن را دانلود کنند.\n\n" +
                        "این فایل یک عکس لحظه‌ای است و با تغییرهای بعدیِ دیکشنری مشارکتی خودکار به‌روز نمی‌شود؛ برای نسخهٔ جدید دوباره آپلود کنید. خودِ دیکشنری مشارکتی همچنان آنلاین و قابل‌ویرایش می‌ماند.",
                    "The latest version of the dictionary (with the words and audio of all contributors) is published as a fixed file in the public GitHub repository under your name, and others can download it.\n\n" +
                        "This file is a snapshot and doesn't update automatically with later changes to the collaborative dictionary; upload again for a new version. The collaborative dictionary itself stays online and editable."
                )
            )
            .setPositiveButton(AppLang.t("ادامه", "Continue")) { _, _ -> prepareCollabForGithub(d) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun prepareCollabForGithub(d: DictionaryEntity) {
        lateinit var job: kotlinx.coroutines.Job
        val (dlg, msg) = progressDialog(AppLang.t("آماده‌سازی برای گیت‌هاب", "Preparing for GitHub")) { job.cancel() }
        job = lifecycleScope.launch {
            runSafely {
                runOnUiThread { msg.text = AppLang.t("همگام‌سازی با نسخهٔ آنلاین…", "Syncing with the online version…") }
                val meta = CollabRemote.get(d.remoteId)
                    ?: throw CollabException(AppLang.t("این دیکشنری مشارکتی دیگر آنلاین نیست.", "This collaborative dictionary isn't online anymore."))
                val words = CollabRemote.fetchWords(meta.id, d.id)
                val local = repo.installCollab(meta, words)
                CollabAudio.pull(this@MyDictionariesActivity, repo, meta.id, local.id) { i, t ->
                    runOnUiThread { msg.text = AppLang.t("دریافت صدای مشارکتی ${minOf(i + 1, t)} از $t", "Receiving collaborative audio ${minOf(i + 1, t)} of $t") }
                }
                CollabAudio.cacheForPublish(this@MyDictionariesActivity, repo, local.id) { i, t ->
                    runOnUiThread { msg.text = AppLang.t("دریافت صدا ${minOf(i + 1, t)} از $t", "Receiving audio ${minOf(i + 1, t)} of $t") }
                }
                local
            }
                .onSuccess {
                    dlg.dismiss()
                    refresh()
                    startGithubUpload(it)
                }
                .onFailure {
                    dlg.dismiss()
                    toast(AppLang.t("آماده‌سازی ناموفق بود: ${CollabRemote.errorText(it)}", "Preparing failed: ${CollabRemote.errorText(it)}"))
                }
        }
    }

    private fun syncCollab(d: DictionaryEntity) {
        if (needLogin()) return
        lifecycleScope.launch {
            toast(AppLang.t("در حال همگام‌سازی…", "Syncing…"))
            runSafely {
                val meta = CollabRemote.get(d.remoteId)
                    ?: throw CollabException(AppLang.t("این دیکشنری مشارکتی دیگر آنلاین نیست (شاید سازنده آن را حذف کرده).", "This collaborative dictionary isn't online anymore (the owner may have deleted it)."))
                val words = CollabRemote.fetchWords(meta.id, d.id)
                repo.installCollab(meta, words)
                // صدای آنلاین واژه‌ها (در صورت وجود) روی گوشی گرفته می‌شود
                CollabAudio.pull(this@MyDictionariesActivity, repo, meta.id, d.id)
                words.size
            }
                .onSuccess { toast(AppLang.t("همگام شد؛ $it واژه", "Synced; $it words")); refresh() }
                .onFailure { toast(AppLang.t("همگام‌سازی ناموفق بود: ${CollabRemote.errorText(it)}", "Sync failed: ${CollabRemote.errorText(it)}")) }
        }
    }

    private fun toggleCollabOpen(d: DictionaryEntity) {
        lifecycleScope.launch {
            val open = !d.collabOpen
            runSafely {
                val meta = CollabRemote.updateMeta(
                    d.remoteId, d.name, d.description, d.language, d.script, d.direction,
                    d.defaultFont, d.customFields, open
                )
                repo.saveDictionary(d.copy(collabOpen = meta.open))
            }
                .onSuccess {
                    toast(if (open) AppLang.t("اکنون دیگران می‌توانند واژه بیفزایند و ویرایش کنند.", "Others can now add and edit words.")
                    else AppLang.t("ویرایش برای دیگران بسته شد؛ دیگران فقط می‌خوانند.", "Editing is closed for others; they can only read."))
                    refresh()
                }
                .onFailure { toast(CollabRemote.errorText(it)) }
        }
    }

    private fun confirmDeleteCollabEverywhere(d: DictionaryEntity) {
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("حذف برای همه", "Delete for everyone"))
            .setMessage(
                AppLang.t(
                    "«${d.name}» و همهٔ واژه‌هایش از فضای آنلاین پاک می‌شود و دیگران دیگر نمی‌توانند آن را دانلود یا همگام کنند. نسخهٔ دانلودشدهٔ آن‌ها روی گوشی‌شان می‌ماند. این کار برگشت‌پذیر نیست.",
                    "“${d.name}” and all its words are deleted from the online space and others can no longer download or sync it. Their downloaded copies stay on their phones. This can't be undone."
                )
            )
            .setPositiveButton(AppLang.t("حذف برای همه", "Delete for everyone")) { _, _ ->
                lifecycleScope.launch {
                    runSafely { CollabRemote.deleteDictionary(d.remoteId) }
                        .onSuccess {
                            repo.deleteDictionary(d.id)
                            toast(AppLang.t("دیکشنری مشارکتی حذف شد.", "The collaborative dictionary was deleted."))
                            refresh()
                        }
                        .onFailure { toast(AppLang.t("حذف ناموفق بود: ${CollabRemote.errorText(it)}", "Deleting failed: ${CollabRemote.errorText(it)}")) }
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun showOptions(d: DictionaryEntity) {
        if (d.isCollab()) {
            showCollabOptions(d)
            return
        }
        val options = ArrayList<Pair<String, () -> Unit>>()
        options.add(AppLang.t("🌐 ترجمهٔ نام و توضیحات", "🌐 Translate name and description") to {
            com.example.persianfontkeyboard.translate.TranslateQuick.translateText(this, d.name + (if (d.description.isNotBlank()) "\n" + d.description else ""), "my_dicts")
        })
        if (d.canEdit()) {
            options.add(AppLang.t("افزودن واژه", "Add word") to {
                startActivity(
                    Intent(this, AddEditWordActivity::class.java)
                        .putExtra(AddEditWordActivity.EXTRA_DICT_ID, d.id)
                )
            })
            options.add(AppLang.t("ویرایش اطلاعات دیکشنری", "Edit dictionary info") to { showEditDialog(d) })
            options.add(AppLang.t("پشتیبان‌گیری در حساب (همگام‌سازی گوشی‌ها)", "Back up to the account (sync phones)") to { backup(d) })
            options.add(AppLang.t("انتشار عمومی (با تأیید ادمین)", "Publish publicly (with admin approval)") to { confirmPublish(d) })
            if (DictionaryPublisher.remoteId(this, d.id) != null) {
                options.add(AppLang.t("وضعیت انتشار / پس‌گرفتن", "Publication status / withdraw") to { showPublishStatus(d) })
            }
        }
        if (d.canEdit()) {
            options.add(AppLang.t("ضبط گروهی صدا", "Batch audio recording") to {
                startActivity(
                    Intent(this, BatchRecordActivity::class.java).putExtra(BatchRecordActivity.EXTRA_DICT_ID, d.id)
                )
            })
        }
        options.add(AppLang.t("ادغام / یافتن واژه‌های تکراری", "Merge / find duplicate words") to {
            startActivity(Intent(this, DictionaryMergeActivity::class.java))
        })
        options.add(AppLang.t("اشتراک‌گذاری…", "Share…") to { shareDialog(d) })
        if (d.canEdit()) options.add(AppLang.t("آپلود در گیت‌هاب (اشتراک عمومی)", "Upload to GitHub (public sharing)") to { startGithubUpload(d) })
        if (d.canEdit() && FileIds.isPublished(this, d.id)) {
            options.add(AppLang.t("وضعیت یا حذف از گیت‌هاب", "Status or delete from GitHub") to { showPublishedMenu(d) })
        }
        options.add(AppLang.t("QR / لینک مستقیم", "QR / direct link") to { showQr(d) })
        options.add(AppLang.t("ساخت نسخهٔ کپی (قابل‌ویرایش)", "Make a copy (editable)") to { duplicate(d) })
        options.add(AppLang.t("خروجی فایل JSON", "Export JSON file") to { startAudioExport(d, ExportFormat.JSON) })
        options.add(AppLang.t("خروجی فایل SQLite", "Export SQLite file") to { startAudioExport(d, ExportFormat.SQLITE) })
        options.add(AppLang.t("خروجی فایل CSV", "Export CSV file") to { exportCsv(d) })
        options.add(AppLang.t("خروجی فایل Excel (XLSX)", "Export Excel file (XLSX)") to { exportXlsx(d) })
        options.add(AppLang.t("خروجی فایل Word (DOCX)", "Export Word file (DOCX)") to { exportDocx(d) })
        options.add(AppLang.t("خروجی PDF", "Export PDF") to { exportPdf(d) })
        if (d.kind != DictKind.OFFICIAL) {
            options.add(AppLang.t("حذف دیکشنری", "Delete dictionary") to { confirmDelete(d) })
        }
        AlertDialog.Builder(this)
            .setTitle(d.name)
            .setItems(options.map { it.first }.toTypedArray()) { _, i -> options[i].second() }
            .showStyled()
    }

    // ------------------------------------------------------------ خروجی تک‌فایلی (CSV / Excel / Word / PDF)

    private fun exportCsv(d: DictionaryEntity) {
        exportTarget = d
        exportCsvLauncher.launch(repo.suggestedFileName(d, "csv"))
    }

    private fun exportXlsx(d: DictionaryEntity) {
        exportTarget = d
        exportXlsxLauncher.launch(repo.suggestedFileName(d, "xlsx"))
    }

    private fun exportDocx(d: DictionaryEntity) {
        exportTarget = d
        exportDocxLauncher.launch(repo.suggestedFileName(d, "docx"))
    }

    private fun exportPdf(d: DictionaryEntity) {
        startActivity(Intent(this, PdfExportActivity::class.java).putExtra(PdfExportActivity.EXTRA_DICT_ID, d.id))
    }

    // ------------------------------------------------------------ ذخیره / دریافت از حافظه

    /** منوی کاشی «ذخیره / دریافت از حافظه» در فرهنگ واژگان: ورود فایل یا خروجی گرفتن از یک دیکشنری. */
    private fun showStorageMenu() {
        // نکته: AlertDialog وقتی هم پیام و هم فهرست دارد فهرست را نشان نمی‌دهد؛ پس توضیح قالب‌ها در خود گزینه‌هاست.
        val items = arrayOf(
            AppLang.t("📥 دریافت از حافظه — JSON، CSV، Excel، Word، SQLite", "📥 Import from storage — JSON, CSV, Excel, Word, SQLite"),
            AppLang.t("📤 ذخیره در حافظه — JSON، SQLite، Excel، Word، CSV، PDF", "📤 Save to storage — JSON, SQLite, Excel, Word, CSV, PDF")
        )
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("ذخیره / دریافت از حافظه", "Save / import from storage"))
            .setItems(items) { _, i -> if (i == 0) importLauncher.launch(arrayOf("*/*")) else pickDictionaryToExport() }
            .setNegativeButton(AppLang.t("بستن", "Close")) { _, _ -> finishIfStorageOnly() }
            .setOnCancelListener { finishIfStorageOnly() }
            .showStyled()
    }

    /** اگر صفحه فقط برای همین منو باز شده بود (از کاشی فرهنگ واژگان)، با بستن منو به صفحهٔ قبل برمی‌گردد. */
    private fun finishIfStorageOnly() {
        if (intent.getStringExtra(EXTRA_ACTION) == ACTION_STORAGE) finish()
    }

    private fun pickDictionaryToExport() {
        lifecycleScope.launch {
            repo.ensureSeeded()
            val all = repo.allDictionaries()
            if (all.isEmpty()) {
                toast(AppLang.t("هنوز دیکشنری‌ای نیست.", "There is no dictionary yet."))
                return@launch
            }
            val names = all.map { AppLang.t("${it.dictionary.name} (${it.wordCount} واژه)", "${it.dictionary.name} (${it.wordCount} words)") }.toTypedArray()
            AlertDialog.Builder(this@MyDictionariesActivity)
                .setTitle(AppLang.t("کدام دیکشنری ذخیره شود؟", "Which dictionary should be saved?"))
                .setItems(names) { _, i -> pickExportFormat(all[i].dictionary) }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                .showStyled()
        }
    }

    private fun pickExportFormat(d: DictionaryEntity) {
        val labels = arrayOf(
            "JSON (${AppLang.t("کامل، با صدا", "complete, with audio")})",
            "SQLite (${AppLang.t("کامل، با صدا", "complete, with audio")})",
            "Excel — XLSX",
            "Word — DOCX",
            "CSV",
            "PDF"
        )
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("قالب فایل برای «${d.name}»", "File format for “${d.name}”"))
            .setItems(labels) { _, i ->
                when (i) {
                    0 -> startAudioExport(d, ExportFormat.JSON)
                    1 -> startAudioExport(d, ExportFormat.SQLITE)
                    2 -> exportXlsx(d)
                    3 -> exportDocx(d)
                    4 -> exportCsv(d)
                    else -> exportPdf(d)
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    /** انتخاب قالب‌ها (یک یا چند) و ارسال با Share Intent. */
    private fun shareDialog(d: DictionaryEntity) {
        val keys = DictionaryShare.FORMAT_TITLES.map { it.first }
        val titles = DictionaryShare.FORMAT_TITLES.map { it.second }.toTypedArray()
        val checked = BooleanArray(keys.size) { keys[it] == DictionaryShare.FMT_JSON }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("اشتراک‌گذاری «${d.name}»", "Share “${d.name}”"))
            .setMultiChoiceItems(titles, checked) { _, i, on -> checked[i] = on }
            .setPositiveButton(AppLang.t("ارسال", "Send")) { _, _ ->
                val formats = keys.filterIndexed { i, _ -> checked[i] }.toSet()
                if (formats.isEmpty()) {
                    toast(AppLang.t("دست‌کم یک قالب را انتخاب کنید.", "Choose at least one format."))
                    return@setPositiveButton
                }
                // اگر قالب‌های انتخابی صدا را پشتیبانی کنند (JSON/SQLite) حالت صدا پرسیده می‌شود.
                val fmts = formats.mapNotNull { ExportFormat.fromShareKey(it) }
                askAudioMode(d, fmts) { mode -> doShare(d, formats, mode) }
            }
            .setNeutralButton(AppLang.t("QR / لینک", "QR / link")) { _, _ -> showQr(d) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    // ------------------------------------------------------------ گیت‌هاب (پارت ۲)

    /** دیالوگ پیشرفت با دکمهٔ لغو؛ متن پیام از بیرون به‌روز می‌شود. */
    private fun progressDialog(title: String, onCancel: () -> Unit): Pair<AlertDialog, android.widget.TextView> {
        val msg = label(AppLang.t("در حال آماده‌سازی…", "Preparing…"), 13f).apply { setPadding(dp(20), dp(16), dp(20), dp(8)) }
        val dlg = AlertDialog.Builder(this)
            .setTitle(title)
            .setView(msg)
            .setCancelable(false)
            .setNegativeButton(AppLang.t("لغو", "Cancel")) { _, _ -> onCancel() }
            .showStyled()
        return dlg to msg
    }

    private fun importFromGithub(url: String) {
        lateinit var job: kotlinx.coroutines.Job
        val (dlg, msg) = progressDialog(AppLang.t("دریافت از گیت‌هاب", "Download from GitHub")) { job.cancel() }
        job = lifecycleScope.launch {
            runSafely {
                GithubImporter.fetchPreview(this@MyDictionariesActivity, repo, url) { s ->
                    runOnUiThread { msg.text = s }
                }
            }
                .onSuccess {
                    dlg.dismiss()
                    showImportPreview(it.preview)
                    if (it.audioMissing > 0) toast(AppLang.t("${it.audioMissing} فایل صوتی دریافت نشد؛ آن واژه‌ها بدون صدا وارد می‌شوند.", "${it.audioMissing} audio files weren't received; those words are imported without sound."))
                }
                .onFailure {
                    dlg.dismiss()
                    toast(AppLang.t("دریافت ناموفق بود: ${it.message ?: friendlyError(it)}", "Download failed: ${it.message ?: friendlyError(it)}"))
                }
        }
    }

    private fun startGithubUpload(d: DictionaryEntity) {
        if (needLogin()) return
        val formats = listOf(ExportFormat.JSON, ExportFormat.SQLITE)
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("قالب فایل برای آپلود", "File format for upload"))
            .setItems(arrayOf(AppLang.t("JSON (پیشنهادی؛ با «باز کردن با» در اپ وارد می‌شود)", "JSON (recommended; imported in the app with “Open with”)"), "SQLite")) { _, i ->
                val format = formats[i]
                askAudioMode(d, listOf(format)) { mode -> confirmGithubUpload(d, format, mode) }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun confirmGithubUpload(d: DictionaryEntity, format: ExportFormat, mode: AudioMode) {
        lifecycleScope.launch {
            // پوشهٔ واقعی (بر پایهٔ زبان واژه‌ها)؛ اگر خواندن واژه‌ها نشد، از روی خودِ دیکشنری
            val folder = runSafely { GithubUploader.targetFolder(repo, d) }
                .getOrElse { GithubUploader.targetFolder(d) }
            AlertDialog.Builder(this@MyDictionariesActivity)
                .setTitle(AppLang.t("آپلود در گیت‌هاب", "Upload to GitHub"))
                .setMessage(
                    AppLang.t("فایل در مخزن عمومی گیت‌هاب ذخیره می‌شود و نام شما در مسیر دیده می‌شود:\n", "The file is saved in the public GitHub repository and your name is visible in the path:\n") +
                        "$folder\n\n" +
                        AppLang.t("تا تأیید ادمین، فایل در فهرست اپ فقط برای خودتان نمایش داده می‌شود. ", "Until the admin approves it, the file shows in the app's list only for you. ") +
                        AppLang.t("توجه: مخزن گیت‌هاب عمومی است و هر کس لینک مستقیم را داشته باشد به فایل دسترسی دارد.", "Note: the GitHub repository is public and anyone with the direct link can access the file.")
                )
                .setPositiveButton(AppLang.t("آپلود", "Upload")) { _, _ -> doGithubUpload(d, format, mode) }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                .showStyled()
        }
    }

    private fun doGithubUpload(d: DictionaryEntity, format: ExportFormat, mode: AudioMode) {
        lateinit var job: kotlinx.coroutines.Job
        val (dlg, msg) = progressDialog(AppLang.t("آپلود در گیت‌هاب", "Upload to GitHub")) { job.cancel() }
        job = lifecycleScope.launch {
            runSafely {
                GithubPublisher.publish(this@MyDictionariesActivity, repo, d, format, mode) { done, total, name ->
                    runOnUiThread { msg.text = AppLang.t("در حال ارسال ${minOf(done + 1, total)} از $total\n$name", "Sending ${minOf(done + 1, total)} of $total\n$name") }
                }
            }
                .onSuccess { dlg.dismiss(); showPublishDone(it) }
                .onFailure {
                    dlg.dismiss()
                    toast(AppLang.t("آپلود ناموفق بود: ${it.message ?: friendlyError(it)}", "Upload failed: ${it.message ?: friendlyError(it)}"))
                }
        }
    }

    private fun showPublishDone(r: PublishResult) {
        val state = if (r.status == "approved") AppLang.t("تأیید و منتشر شد.", "Approved and published.")
        else AppLang.t("ثبت شد و پس از تأیید ادمین برای عموم نمایش داده می‌شود (تا آن زمان فقط شما آن را می‌بینید).", "Recorded; it will be shown to everyone after admin approval (until then only you can see it).")
        val head = if (r.isUpdate) AppLang.t("نسخهٔ جدید فایل شما", "New version of your file") else AppLang.t("فایل شما", "Your file")
        val extra = if (r.upload.files.size > 1) AppLang.t("\n(${r.upload.files.size - 1} فایل صوتی هم آپلود شد)", "\n(${r.upload.files.size - 1} audio files were uploaded too)") else ""
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("آپلود شد", "Uploaded"))
            .setMessage(AppLang.t("$head $state\n\nلینک مستقیم:\n${r.downloadUrl}$extra", "$head $state\n\nDirect link:\n${r.downloadUrl}$extra"))
            .setPositiveButton(AppLang.t("کپی لینک", "Copy link")) { _, _ ->
                (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                    .setPrimaryClip(android.content.ClipData.newPlainText("dictionary link", r.downloadUrl))
                toast(AppLang.t("لینک کپی شد.", "Link copied."))
            }
            .setNeutralButton(AppLang.t("ارسال لینک", "Send link")) { _, _ ->
                startActivity(
                    Intent.createChooser(
                        Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, r.downloadUrl),
                        AppLang.t("ارسال لینک", "Send link")
                    )
                )
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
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
                                "approved" -> AppLang.t("تأییدشده و منتشر", "Approved and published")
                                "rejected" -> AppLang.t("ردشده", "Rejected") + if (st.rejectReason.isNotBlank()) AppLang.t("\nدلیل: ${st.rejectReason}", "\nReason: ${st.rejectReason}") else ""
                                "withdrawn" -> AppLang.t("از فهرست عمومی خارج شده (اگر فایل هنوز در گیت‌هاب مانده، دکمهٔ حذف را بزنید)", "Removed from the public list (if the file is still on GitHub, tap the delete button)")
                                else -> AppLang.t("در انتظار تأیید ادمین", "Waiting for admin approval")
                            }
                            AlertDialog.Builder(this@MyDictionariesActivity)
                                .setTitle(d.name)
                                .setMessage(AppLang.t("وضعیت: $label", "Status: $label"))
                                .setPositiveButton(AppLang.t("حذف از گیت‌هاب", "Delete from GitHub")) { _, _ -> confirmUnpublish(d, fileId) }
                                .setNegativeButton(AppLang.t("بستن", "Close"), null)
                                .showStyled()
                        }
                        FileCheck.New -> {
                            FileIds.setPublished(this@MyDictionariesActivity, d.id, false)
                            toast(AppLang.t("این فایل دیگر در فضای عمومی نیست.", "This file is no longer in the public space."))
                        }
                        else -> toast(PublishedFiles.NOT_OWNER_MSG)
                    }
                }
                .onFailure { toast(AppLang.t("بررسی ناموفق بود: ${it.message ?: friendlyError(it)}", "The check failed: ${it.message ?: friendlyError(it)}")) }
        }
    }

    private fun confirmUnpublish(d: DictionaryEntity, fileId: String) {
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("حذف از گیت‌هاب", "Delete from GitHub"))
            .setMessage(
                AppLang.t("فایل دیکشنری (و صوت‌های مجزای آن) از مخزن گیت‌هاب پاک می‌شود و از فهرست اپ برای همه حذف می‌شود.\n\n", "The dictionary file (and its separate audio files) is deleted from the GitHub repository and removed from the app's list for everyone.\n\n") +
                    AppLang.t("دیکشنری روی گوشی شما، پشتیبان ابری و اطلاعات ثبت‌شده‌اش در Firestore می‌ماند ", "The dictionary on your phone, its cloud backup and its recorded data in Firestore stay ") +
                    AppLang.t("و هر وقت خواستید می‌توانید دوباره آپلودش کنید.\n\nادامه می‌دهید؟", "and you can upload it again any time.\n\nContinue?")
            )
            .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ -> runUnpublish(d, fileId) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun runUnpublish(d: DictionaryEntity, fileId: String) {
        val (dlg, msg) = progressDialog(AppLang.t("حذف از گیت‌هاب", "Delete from GitHub")) { }
        msg.text = AppLang.t("در حال حذف فایل‌ها از مخزن…", "Deleting the files from the repository…")
        lifecycleScope.launch {
            runSafely { GithubRemoval.remove(fileId) }
                .onSuccess {
                    dlg.dismiss()
                    FileIds.setPublished(this@MyDictionariesActivity, d.id, false)
                    toast(AppLang.t("از گیت‌هاب حذف شد؛ اطلاعات دیکشنری شما در Firestore مانده است.", "Deleted from GitHub; your dictionary's data stays in Firestore."))
                }
                .onFailure {
                    dlg.dismiss()
                    toast(AppLang.t("حذف ناموفق بود: ${it.message ?: friendlyError(it)}", "Deleting failed: ${it.message ?: friendlyError(it)}"))
                }
        }
    }

    private fun doShare(d: DictionaryEntity, formats: Set<String>, mode: AudioMode) {
        lifecycleScope.launch {
            toast(AppLang.t("در حال آماده‌سازی…", "Preparing…"))
            runSafely { DictionaryShare.buildIntent(this@MyDictionariesActivity, repo, d, formats, mode) }
                .onSuccess { startActivity(it) }
                .onFailure { toast(AppLang.t("اشتراک‌گذاری ناموفق بود: ${it.message}", "Sharing failed: ${it.message}")) }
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
                .onFailure { toast(AppLang.t("خواندن اطلاعات صدا ناموفق بود: ${friendlyError(it)}", "Reading the audio info failed: ${friendlyError(it)}")) }
        }
    }

    /** خروجی JSON/SQLite با انتخاب حالت صدا؛ برای SEPARATE پوشه و برای بقیه فایل منفرد انتخاب می‌شود. */
    private fun startAudioExport(d: DictionaryEntity, format: ExportFormat) {
        exportTarget = d
        pendingFormat = format
        askAudioMode(d, listOf(format)) { mode ->
            pendingAudioMode = mode
            if (mode == AudioMode.SEPARATE) {
                toast(AppLang.t("پوشهٔ مقصد را انتخاب کنید؛ فایل دیکشنری و پوشهٔ صوت‌ها در آن ساخته می‌شود.", "Choose the destination folder; the dictionary file and the audio folder are created in it."))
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
        toast(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))
        startActivity(Intent(this, AuthActivity::class.java))
        return true
    }

    private fun backup(d: DictionaryEntity) {
        if (needLogin()) return
        lifecycleScope.launch {
            toast(AppLang.t("در حال پشتیبان‌گیری…", "Backing up…"))
            runSafely { CloudBackup.backup(this@MyDictionariesActivity, d, repo.wordsOf(d.id)) }
                .onSuccess { toast(AppLang.t("$it واژه در حساب شما ذخیره شد", "$it words saved in your account")) }
                .onFailure { toast(AppLang.t("پشتیبان‌گیری ناموفق بود: ${friendlyError(it)}", "Backup failed: ${friendlyError(it)}")) }
        }
    }

    private fun showRestore() {
        if (needLogin()) return
        lifecycleScope.launch {
            runSafely { CloudBackup.list() }
                .onSuccess { list ->
                    if (list.isEmpty()) {
                        toast(AppLang.t("پشتیبانی در حساب شما نیست.", "There is no backup in your account."))
                        return@onSuccess
                    }
                    val names = list.map { AppLang.t("${it.name} (${it.wordCount} واژه)", "${it.name} (${it.wordCount} words)") }.toTypedArray()
                    AlertDialog.Builder(this@MyDictionariesActivity)
                        .setTitle(AppLang.t("بازیابی از حساب", "Restore from the account"))
                        .setItems(names) { _, i -> restoreOrDelete(list[i]) }
                        .setNegativeButton(AppLang.t("بستن", "Close"), null)
                        .showStyled()
                }
                .onFailure { toast(friendlyError(it)) }
        }
    }

    private fun restoreOrDelete(b: BackupInfo) {
        AlertDialog.Builder(this)
            .setTitle(b.name)
            .setMessage(AppLang.t("بازیابی، دیکشنری هم‌شناسه روی این گوشی را با نسخهٔ حساب جایگزین می‌کند.", "Restoring replaces the dictionary with the same ID on this phone with the account's version."))
            .setPositiveButton(AppLang.t("بازیابی", "Restore")) { _, _ ->
                lifecycleScope.launch {
                    runSafely { CloudBackup.restore(this@MyDictionariesActivity, repo, b) }
                        .onSuccess { toast(AppLang.t("$it واژه بازیابی شد", "$it words restored")); refresh() }
                        .onFailure { toast(AppLang.t("بازیابی ناموفق بود: ${friendlyError(it)}", "Restoring failed: ${friendlyError(it)}")) }
                }
            }
            .setNeutralButton(AppLang.t("حذف پشتیبان", "Delete backup")) { _, _ ->
                lifecycleScope.launch {
                    runSafely { CloudBackup.delete(b) }
                        .onSuccess { toast(AppLang.t("پشتیبان حذف شد", "Backup deleted")) }
                        .onFailure { toast(friendlyError(it)) }
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun confirmPublish(d: DictionaryEntity) {
        if (!AuthRepository.isSignedIn()) {
            toast(AppLang.t("برای انتشار باید وارد حساب شوید.", "You must sign in to publish."))
            startActivity(Intent(this, AuthActivity::class.java))
            return
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("انتشار عمومی", "Publish publicly"))
            .setMessage(
                AppLang.t("«${d.name}» با همهٔ واژه‌هایش برای بررسی ادمین ارسال می‌شود و پس از تأیید همه می‌توانند آن را دانلود کنند.\n\n", "“${d.name}” with all its words is sent for admin review and after approval everyone can download it.\n\n") +
                    AppLang.t("با ارسال، تأیید می‌کنید محتوا را خودتان نوشته‌اید یا حق انتشارش را دارید و اجازهٔ استفادهٔ عمومی از آن را می‌دهید.", "By sending, you confirm you wrote the content yourself or have the right to publish it, and allow its public use.")
            )
            .setPositiveButton(AppLang.t("ارسال", "Send")) { _, _ ->
                lifecycleScope.launch {
                    toast(AppLang.t("در حال ارسال…", "Sending…"))
                    runSafely { DictionaryPublisher.publish(this@MyDictionariesActivity, d, repo.wordsOf(d.id)) }
                        .onSuccess { toast(if (it == "approved") AppLang.t("دیکشنری منتشر شد", "The dictionary was published") else AppLang.t("برای بررسی ادمین ارسال شد", "Sent for admin review")) }
                        .onFailure { toast(AppLang.t("انتشار ناموفق بود: ${friendlyError(it)}", "Publishing failed: ${friendlyError(it)}")) }
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun showPublishStatus(d: DictionaryEntity) {
        lifecycleScope.launch {
            runSafely { DictionaryPublisher.remoteStatus(this@MyDictionariesActivity, d.id) }
                .onSuccess { st ->
                    if (st == null) {
                        toast(AppLang.t("این انتشار دیگر وجود ندارد.", "This publication no longer exists."))
                        return@onSuccess
                    }
                    val text = when (st.first) {
                        "approved" -> AppLang.t("منتشر شده است.", "It's published.")
                        "rejected" -> AppLang.t("رد شده است.\nدلیل: ${st.second.ifBlank { "ثبت نشده" }}", "It's rejected.\nReason: ${st.second.ifBlank { "not recorded" }}")
                        else -> AppLang.t("در انتظار بررسی ادمین.", "Waiting for admin review.")
                    }
                    AlertDialog.Builder(this@MyDictionariesActivity)
                        .setTitle(AppLang.t("وضعیت انتشار", "Publication status"))
                        .setMessage(text)
                        .setPositiveButton(AppLang.t("پس‌گرفتن از انتشار", "Withdraw from publication")) { _, _ ->
                            lifecycleScope.launch {
                                runSafely { DictionaryPublisher.withdraw(this@MyDictionariesActivity, d.id) }
                                    .onSuccess { toast(AppLang.t("از انتشار پس گرفته شد", "Withdrawn from publication")) }
                                    .onFailure { toast(friendlyError(it)) }
                            }
                        }
                        .setNegativeButton(AppLang.t("بستن", "Close"), null)
                        .showStyled()
                }
                .onFailure { toast(friendlyError(it)) }
        }
    }

    private fun confirmDelete(d: DictionaryEntity) {
        AlertDialog.Builder(this)
            .setMessage(AppLang.t("«${d.name}» با همهٔ واژه‌هایش حذف شود؟ این کار برگشت‌پذیر نیست.", "Delete “${d.name}” with all its words? This can't be undone."))
            .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ ->
                lifecycleScope.launch {
                    repo.deleteDictionary(d.id)
                    refresh()
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private class DictDraft(
        var name: String = "",
        var desc: String = "",
        var langId: String = "multi",
        var script: String = "",
        var dir: String = "rtl",
        var font: String = "",
        /** دیکشنری مشارکتی (اجازه ویرایش به دیگران)؛ هنگام ساخت انتخاب می‌شود. */
        var collab: Boolean = false,
        /** فقط دیکشنری مشارکتیِ موجود: ویرایش دیگران باز است؟ */
        var collabOpen: Boolean = true,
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
            collab = existing?.isCollab() == true,
            collabOpen = existing?.collabOpen ?: true,
            fields = CustomFieldsJson.parseFields(existing?.customFields).toMutableList()
        )
        showInfoStep(draft, existing)
    }

    private fun showInfoStep(draft: DictDraft, existing: DictionaryEntity?) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(4))
        }
        val nameBox = EditText(this).apply { hint = AppLang.t("نام دیکشنری (اجباری)", "Dictionary name (required)"); setText(draft.name) }
        val descBox = EditText(this).apply { hint = AppLang.t("توضیحات (اختیاری)", "Description (optional)"); setText(draft.desc) }
        val langNames = listOf(AppLang.t("چندزبانه / نامشخص", "Multilingual / unknown")) + languageLabels()
        val langSpinner = Spinner(this).apply {
            adapter = android.widget.ArrayAdapter(this@MyDictionariesActivity, android.R.layout.simple_spinner_dropdown_item, langNames)
            val idx = LanguageCatalog.all.indexOfFirst { it.id == draft.langId }
            setSelection(if (idx >= 0) idx + 1 else 0)
        }
        val dirSpinner = Spinner(this).apply {
            adapter = android.widget.ArrayAdapter(
                this@MyDictionariesActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf(AppLang.t("راست به چپ (RTL)", "Right to left (RTL)"), AppLang.t("چپ به راست (LTR)", "Left to right (LTR)"))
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
        val scriptBox = EditText(this).apply { hint = AppLang.t("دبیره / خط پیش‌فرض (اختیاری)", "Default script (optional)"); setText(draft.script) }
        // «اجازه ویرایش به دیگران (دیکشنری مشارکتی)»: هنگام ساخت؛ برای دیکشنری مشارکتیِ موجود همان کلید باز/بسته‌کردن است.
        val collabBox = android.widget.CheckBox(this).apply {
            text = if (existing == null) AppLang.t("اجازه ویرایش به دیگران (دیکشنری مشارکتی)", "Allow others to edit (collaborative dictionary)")
            else AppLang.t("اجازهٔ ویرایش به دیگران", "Allow others to edit")
            isChecked = if (existing == null) draft.collab else draft.collabOpen
            setTextColor(textColor())
        }
        val collabNote = TextView(this).apply {
            text = AppLang.t(
                "با روشن‌بودن، دیکشنری آنلاین ساخته می‌شود و در «دانلود دیکشنری» با برچسب «مشارکتی» دیده می‌شود. دیگران می‌توانند واژه بیفزایند و واژه‌های قفل‌نشده را ویرایش کنند؛ " +
                    "مالکیت همیشه با شماست و نام، توضیحات، زبان، دبیره، آیدی، جهت نوشتار و فونت را فقط شما (و ادمین اصلی) می‌توانید تغییر دهید. " +
                    "شما می‌توانید واژه‌ها را قفل کنید تا دیگران نتوانند ویرایششان کنند. (نیاز به ورود به حساب و اینترنت)",
                "When on, an online dictionary is created and shown in “Download dictionary” with a “Collaborative” label. Others can add words and edit unlocked words; " +
                    "ownership always stays with you and only you (and the main admin) can change the name, description, language, script, ID, writing direction and font. " +
                    "You can lock words so others can't edit them. (Needs sign-in and internet)"
            )
            textSize = 11f
            setTextColor(color(R.attr.appSecondaryText))
        }
        val showCollabControls = existing == null || (existing.isCollab())
        box.addView(TextView(this).apply { text = if (existing == null) AppLang.t("گام ۱ از ۲ — اطلاعات پایه", "Step 1 of 2 — basic info") else AppLang.t("ویرایش — اطلاعات پایه", "Edit — basic info") })
        if (existing == null) {
            box.addView(android.widget.Button(this).apply {
                text = AppLang.t("ساخت از QR / لینک مستقیم", "Create from QR / direct link")
                isAllCaps = false
                setOnClickListener { showLinkMenu() }
            })
        }
        // آیکون موتور ترجمه کنار نام و توضیحات (ساخت دیکشنری جدید / ویرایش اطلاعات)
        val trPlace = if (existing == null) "new_dict" else "my_dicts"
        box.addView(com.example.persianfontkeyboard.translate.TranslateQuick.withIcon(this, nameBox, com.example.persianfontkeyboard.translate.TranslateQuick.button(this, nameBox, trPlace, 36)))
        box.addView(com.example.persianfontkeyboard.translate.TranslateQuick.withIcon(this, descBox, com.example.persianfontkeyboard.translate.TranslateQuick.button(this, descBox, trPlace, 36)))
        box.addView(TextView(this).apply { text = AppLang.t("زبان", "Language") })
        box.addView(langSpinner)
        box.addView(scriptBox)
        box.addView(TextView(this).apply { text = AppLang.t("جهت نوشتار", "Writing direction") })
        box.addView(dirSpinner)
        box.addView(TextView(this).apply { text = AppLang.t("فونت پیش‌فرض نمایش واژه‌های این دیکشنری", "Default display font for this dictionary's words") })
        box.addView(fontSpinner)
        if (showCollabControls) {
            box.addView(collabBox)
            if (existing == null) box.addView(collabNote)
        }

        AlertDialog.Builder(this)
            .setTitle(if (existing == null) AppLang.t("دیکشنری جدید", "New dictionary") else AppLang.t("ویرایش دیکشنری", "Edit dictionary"))
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton(AppLang.t("بعدی", "Next"), null)
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .create()
            .also { dlg ->
                dlg.setOnShowListener {
                    dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        val name = nameBox.text.toString().trim()
                        if (name.isEmpty()) {
                            nameBox.error = AppLang.t("نام را بنویسید", "Write the name")
                            return@setOnClickListener
                        }
                        draft.name = name
                        draft.desc = descBox.text.toString().trim()
                        draft.langId = if (langSpinner.selectedItemPosition == 0) "multi"
                        else LanguageCatalog.all[langSpinner.selectedItemPosition - 1].id
                        draft.script = scriptBox.text.toString().trim()
                        draft.dir = if (dirSpinner.selectedItemPosition == 1) "ltr" else "rtl"
                        draft.font = fontOptions[fontSpinner.selectedItemPosition].first
                        if (existing == null) draft.collab = collabBox.isChecked
                        else if (existing.isCollab()) draft.collabOpen = collabBox.isChecked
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
                listBox.addView(TextView(this).apply { text = AppLang.t("هنوز فیلد سفارشی‌ای تعریف نشده است. (اختیاری)", "No custom field has been defined yet. (optional)") })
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
            text = if (existing == null) AppLang.t("گام ۲ از ۲ — فیلدهای سفارشی (اختیاری)", "Step 2 of 2 — custom fields (optional)") else AppLang.t("فیلدهای سفارشی", "Custom fields")
        })
        box.addView(TextView(this).apply { text = AppLang.t("افزودن سریع:", "Quick add:") })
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
        box.addView(TextView(this).apply { text = AppLang.t("فیلد دلخواه:", "Custom field:") })
        val nameBox = EditText(this).apply { hint = AppLang.t("نام فیلد (مثلاً «منبع»)", "Field name (for example “Source”)") }
        val typeSpinner = Spinner(this).apply {
            adapter = android.widget.ArrayAdapter(
                this@MyDictionariesActivity, android.R.layout.simple_spinner_dropdown_item,
                CustomFieldsJson.TYPES.map { it.second }
            )
        }
        box.addView(nameBox)
        box.addView(typeSpinner)
        box.addView(android.widget.Button(this).apply {
            text = AppLang.t("افزودن فیلد", "Add field")
            isAllCaps = false
            setOnClickListener {
                val n = nameBox.text.toString().trim()
                when {
                    n.isEmpty() -> nameBox.error = AppLang.t("نام فیلد را بنویسید", "Write the field name")
                    draft.fields.any { it.name == n } -> nameBox.error = AppLang.t("این نام تکراری است", "This name is a duplicate")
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
            .setTitle(if (existing == null) AppLang.t("دیکشنری جدید", "New dictionary") else AppLang.t("ویرایش دیکشنری", "Edit dictionary"))
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton(if (existing == null) AppLang.t("ساخت دیکشنری", "Create dictionary") else AppLang.t("ذخیره", "Save")) { _, _ -> finishWizard(draft, existing) }
            .setNeutralButton(AppLang.t("بازگشت", "Back")) { _, _ -> showInfoStep(draft, existing) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun finishWizard(draft: DictDraft, existing: DictionaryEntity?) {
        lifecycleScope.launch {
            val fieldsJson = CustomFieldsJson.fieldsToJson(draft.fields)
            if (existing == null) {
                val d: DictionaryEntity = if (draft.collab) {
                    // دیکشنری مشارکتی: اول آنلاین ساخته می‌شود (مالک = حساب فعلی)، بعد نسخهٔ محلی
                    if (needLogin()) return@launch
                    val r = runSafely {
                        val meta = CollabRemote.create(
                            draft.name, draft.desc, draft.langId, draft.script, draft.dir, draft.font, fieldsJson, true
                        )
                        repo.createCollabLocal(meta)
                    }
                    val made = r.getOrNull()
                    if (made == null) {
                        toast(AppLang.t("ساخت دیکشنری مشارکتی ناموفق بود: ${CollabRemote.errorText(r.exceptionOrNull() ?: IllegalStateException())}", "Creating the collaborative dictionary failed: ${CollabRemote.errorText(r.exceptionOrNull() ?: IllegalStateException())}"))
                        return@launch
                    }
                    made
                } else {
                    repo.createDictionary(
                        draft.name, draft.desc, draft.langId, draft.script, draft.dir,
                        ProfileRepository.authorLabel(), draft.font, fieldsJson
                    )
                }
                refresh()
                // گام ۳: شروع افزودن واژه
                AlertDialog.Builder(this@MyDictionariesActivity)
                    .setTitle(AppLang.t("دیکشنری ساخته شد", "The dictionary was created"))
                    .setMessage(AppLang.t("«${d.name}» آماده است. اکنون اولین واژه را اضافه می‌کنید؟", "“${d.name}” is ready. Add the first word now?"))
                    .setPositiveButton(AppLang.t("افزودن واژه", "Add word")) { _, _ ->
                        startActivity(
                            Intent(this@MyDictionariesActivity, AddEditWordActivity::class.java)
                                .putExtra(AddEditWordActivity.EXTRA_DICT_ID, d.id)
                        )
                    }
                    .setNegativeButton(AppLang.t("بعداً", "Later"), null)
                    .showStyled()
            } else if (existing.isCollab()) {
                // دیکشنری مشارکتی: فقط سازنده/ادمین اصلی؛ اول سرور، بعد نسخهٔ محلی
                val r = runSafely {
                    CollabRemote.updateMeta(
                        existing.remoteId, draft.name, draft.desc, draft.langId, draft.script, draft.dir,
                        draft.font, fieldsJson, draft.collabOpen
                    )
                }
                val meta = r.getOrNull()
                if (meta == null) {
                    toast(CollabRemote.errorText(r.exceptionOrNull() ?: IllegalStateException()))
                    return@launch
                }
                repo.saveDictionary(
                    existing.copy(
                        name = meta.name, description = meta.description, language = meta.language,
                        script = meta.script, direction = meta.direction, defaultFont = meta.defaultFont,
                        customFields = meta.customFields, collabOpen = meta.open
                    )
                )
                val mapping = draft.origin.filter { it.key != it.value }.entries.associate { it.value to it.key }
                if (mapping.isNotEmpty()) toast(AppLang.t("نام فیلد در دیکشنری مشارکتی عوض شد؛ مقدارهای قبلی واژه‌ها زیر نام قدیم می‌مانند.", "The field name was changed in the collaborative dictionary; the words' earlier values stay under the old name."))
                refresh()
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
                    if (n > 0) toast(AppLang.t("مقدار فیلد در $n واژه به نام جدید منتقل شد", "The field value was moved to the new name in $n words"))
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
        val nameBox = EditText(this).apply { hint = AppLang.t("نام فیلد", "Field name"); setText(f.name) }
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
            text = AppLang.t("با تغییر نام، مقدارهایی که واژه‌ها برای این فیلد دارند حفظ و به نام جدید منتقل می‌شوند.", "When renamed, the values the words have for this field are kept and moved to the new name.")
            textSize = 11f
        })
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("ویرایش فیلد", "Edit field"))
            .setView(box)
            .setPositiveButton(AppLang.t("ثبت", "Save"), null)
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .create()
            .also { dlg ->
                dlg.setOnShowListener {
                    dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        val n = nameBox.text.toString().trim()
                        when {
                            n.isEmpty() -> nameBox.error = AppLang.t("نام فیلد را بنویسید", "Write the field name")
                            n != f.name && draft.fields.any { it.name == n } -> nameBox.error = AppLang.t("این نام تکراری است", "This name is a duplicate")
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
        val nameBox = EditText(this).apply { setText(AppLang.t("${d.name} (کپی)", "${d.name} (copy)")) }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("ساخت نسخهٔ کپی", "Make a copy"))
            .setMessage(AppLang.t("یک دیکشنری شخصی و قابل‌ویرایش با همهٔ واژه‌ها (و صداها) ساخته می‌شود.", "A personal, editable dictionary is created with all the words (and sounds)."))
            .setView(nameBox)
            .setPositiveButton(AppLang.t("بساز", "Create")) { _, _ ->
                val name = nameBox.text.toString().trim().ifEmpty { AppLang.t("${d.name} (کپی)", "${d.name} (copy)") }
                lifecycleScope.launch {
                    runSafely { repo.duplicateDictionary(d.id, name) }
                        .onSuccess { toast(AppLang.t("«${it.name}» ساخته شد", "“${it.name}” was created")); refresh() }
                        .onFailure { toast(it.message ?: AppLang.t("کپی ناموفق بود.", "Copying failed.")) }
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun showQr(d: DictionaryEntity) {
        lifecycleScope.launch {
            runSafely { DictionaryLink.forDictionary(this@MyDictionariesActivity, repo, d) }
                .onSuccess { startActivity(DictionaryQrActivity.intent(this@MyDictionariesActivity, "«${d.name}»", it.link, it.note)) }
                .onFailure { toast(it.message ?: AppLang.t("ساخت QR ناموفق بود.", "Creating the QR failed.")) }
        }
    }

    /** اسکن QR، تصویر QR از گالری، یا چسباندن لینک. */
    private fun showLinkMenu() {
        val items = arrayOf(AppLang.t("اسکن QR با دوربین", "Scan QR with the camera"), AppLang.t("انتخاب تصویر QR از گالری", "Choose a QR image from the gallery"), AppLang.t("چسباندن لینک", "Paste link"))
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("ورود با QR / لینک", "Import with QR / link"))
            .setItems(items) { _, i ->
                when (i) {
                    0 -> scanLauncher.launch(
                        ScanOptions().apply {
                            setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                            setPrompt(AppLang.t("QR دیکشنری را داخل کادر بگیرید", "Place the dictionary QR inside the frame"))
                            setBeepEnabled(false)
                            setOrientationLocked(false)
                        }
                    )
                    1 -> qrImageLauncher.launch("image/*")
                    else -> showPasteDialog()
                }
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun showPasteDialog() {
        val clip = (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager)
            .primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
        val box = EditText(this).apply {
            hint = AppLang.t("dabirelrani://dictionary/… یا لینک فایل گیت‌هاب", "dabirelrani://dictionary/… or a GitHub file link")
            if (DictionaryLink.parse(clip) != null || GithubLinks.normalize(clip) != null) setText(clip)
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("چسباندن لینک دیکشنری", "Paste the dictionary link"))
            .setView(box)
            .setPositiveButton(AppLang.t("ورود", "Import")) { _, _ -> handleLink(box.text.toString()) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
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
            if (text == null) toast(AppLang.t("QR در این تصویر پیدا نشد.", "No QR was found in this image.")) else handleLink(text)
        }
    }

    /** متن QR یا لینک را بررسی می‌کند: لینک آنلاین ← صفحهٔ دانلود، لینک فشرده ← پیش‌نمایش ورود. */
    private fun handleLink(text: String) {
        GithubLinks.normalize(text)?.let { importFromGithub(it); return }
        when (val p = DictionaryLink.parse(text)) {
            null -> toast(AppLang.t("این QR یا لینک، دیکشنری «دبیره ایرانی» نیست.", "This QR or link isn't an “Iranian Script” dictionary."))
            is DictionaryLink.Parsed.Remote -> startActivity(
                Intent(this, DownloadActivity::class.java).putExtra(DownloadActivity.EXTRA_OPEN_ID, p.id)
            )
            is DictionaryLink.Parsed.Inline -> lifecycleScope.launch {
                runSafely { repo.buildPreview(p.file, p.file.dictionary?.name ?: AppLang.t("دیکشنری QR", "QR dictionary")) }
                    .onSuccess { showImportPreview(it) }
                    .onFailure { toast(it.message ?: AppLang.t("خواندن QR ناموفق بود.", "Reading the QR failed.")) }
            }
        }
    }

    // ------------------------------------------------------------ ورود از فایل

    private fun startImport(uri: android.net.Uri) {
        val fallback = (uri.lastPathSegment ?: AppLang.t("دیکشنری واردشده", "Imported dictionary"))
            .substringAfterLast('/')
            .replace(Regex("\\.(json|csv|xlsx|docx|sqlite3?|db)$", RegexOption.IGNORE_CASE), "")
            .ifBlank { AppLang.t("دیکشنری واردشده", "Imported dictionary") }
        lifecycleScope.launch {
            runSafely { repo.parseImport(uri, fallback) }
                .onSuccess { showImportPreview(it) }
                .onFailure { toast(it.message ?: AppLang.t("فایل خوانده نشد.", "The file couldn't be read.")) }
        }
    }

    private fun showImportPreview(p: ImportPreview) {
        if (p.words.isEmpty()) {
            toast(AppLang.t("هیچ واژهٔ معتبری در فایل نبود. هر واژه دست‌کم به term و farsi (یا english) نیاز دارد. در Excel و Word سطر اول سرستون است (مثلاً «واژه | معنی»).", "There was no valid word in the file. Each word needs at least term and farsi (or english). In Excel and Word the first row is the header (for example “term | farsi”)."))
            return
        }
        val sample = p.words.take(3).joinToString("\n") { "${it.term}  =  ${it.farsi.ifBlank { it.english }}" }
        val msg = buildString {
            append(AppLang.t("نام: ${p.name}\n", "Name: ${p.name}\n"))
            append(AppLang.t("واژهٔ معتبر: ${p.words.size}\n", "Valid words: ${p.words.size}\n"))
            if (p.invalid > 0) append(AppLang.t("نامعتبر (نادیده): ${p.invalid}\n", "Invalid (ignored): ${p.invalid}\n"))
            if (p.duplicatesInFile > 0) append(AppLang.t("تکراری داخل فایل (نادیده): ${p.duplicatesInFile}\n", "Duplicates in the file (ignored): ${p.duplicatesInFile}\n"))
            append(AppLang.t("\nنمونه:\n$sample", "\nSample:\n$sample"))
            if (p.existing != null) append(AppLang.t("\n\nدیکشنری شخصی هم‌نامی وجود دارد؛ چه کنیم؟", "\n\nA personal dictionary with the same name exists; what should we do?"))
        }
        val b = AlertDialog.Builder(this).setTitle(AppLang.t("پیش‌نمایش ورود", "Import preview")).setMessage(msg)
        if (p.existing != null) {
            b.setPositiveButton(AppLang.t("ادغام", "Merge")) { _, _ -> doImport(p, ImportMode.MERGE) }
            b.setNeutralButton(AppLang.t("جایگزینی", "Replace")) { _, _ -> doImport(p, ImportMode.REPLACE) }
            b.setNegativeButton(AppLang.t("نسخهٔ جدید", "New version")) { _, _ -> doImport(p, ImportMode.NEW) }
        } else {
            b.setPositiveButton(AppLang.t("وارد کن", "Import")) { _, _ -> doImport(p, ImportMode.NEW) }
            b.setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
        }
        b.showStyled()
    }

    private fun doImport(p: ImportPreview, mode: ImportMode) {
        lifecycleScope.launch {
            runSafely { repo.applyImport(p, mode) }
                .onSuccess { (d, n) ->
                    // شناسهٔ غیرقابل‌تغییر فایل همراه دیکشنری می‌ماند (مالکیت در Firestore به آن وصل است).
                    FileIds.adopt(this@MyDictionariesActivity, d.id, p.meta?.fileId)
                    toast(AppLang.t("$n واژه در «${d.name}» وارد شد", "$n words imported into “${d.name}”"))
                    refresh()
                }
                .onFailure { toast(AppLang.t("ورود ناموفق بود: ${it.message}", "Import failed: ${it.message}")) }
        }
    }
}
