package com.example.persianfontkeyboard.dictionary

import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.addCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.example.persianfontkeyboard.showStyled
import com.example.persianfontkeyboard.AppLang

/**
 * «مدیریت فایل‌های PDF» (فقط ادمین): مرور پوشه‌های books/languages در گیت‌هاب با امکان
 *  • ساخت پوشهٔ تازه،
 *  • آپلود PDF داخل یک پوشه،
 *  • حذف هر PDF (چه از ادمین و چه از دیگران) و حذف کل یک پوشه با همهٔ فایل‌هایش.
 * فهرست همیشه زنده از گیت‌هاب گرفته می‌شود (نه از کش کتابخانه).
 */
class AdminPdfManagerActivity : BaseDictActivity() {

    private lateinit var crumb: TextView
    private lateinit var list: LinearLayout

    /** بخش‌های مسیر نسبت به books/languages؛ خالی = ریشه. */
    private val stack = ArrayList<String>()
    private var nodes: List<BookNode> = emptyList()
    private var loaded = false

    override fun screenTitle(): String = AppLang.t("مدیریت فایل‌های PDF", "PDF file management")

    private val pickPdfs =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (!uris.isNullOrEmpty()) uploadAll(uris)
        }

    private fun currentFolder(): String = stack.joinToString("/")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        addBarAction(AppLang.t("بازخوانی", "Reload")) { reload() }

        crumb = label("", 12f, secondary = true).apply { setPadding(dp(14), dp(10), dp(14), dp(4)) }
        root.addView(crumb, lp())

        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(6), dp(14), dp(24))
        }
        val scroll = ScrollView(this)
        scroll.addView(list, -1, -2)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        onBackPressedDispatcher.addCallback(this) {
            if (stack.isNotEmpty()) {
                stack.removeAt(stack.lastIndex)
                render()
            } else {
                finish()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (!loaded) reload()
    }

    private fun reload() {
        list.removeAllViews()
        list.addView(label(AppLang.t("در حال دریافت از گیت‌هاب…", "Receiving from GitHub…"), 13f, center = true, secondary = true), lp(24))
        lifecycleScope.launch {
            if (!AuthRepository.isAdmin()) {
                list.removeAllViews()
                list.addView(label(AppLang.t("این بخش فقط برای ادمین است.", "This section is for admins only."), 13f, center = true), lp(24))
                return@launch
            }
            runSafely { GithubAdminApi.listBooks() }
                .onSuccess {
                    nodes = it
                    loaded = true
                    // اگر پوشهٔ فعلی دیگر وجود ندارد، به بالا برگرد
                    while (stack.isNotEmpty() && nodes.none { n -> n.isDir && n.rel == currentFolder() }) {
                        stack.removeAt(stack.lastIndex)
                    }
                    render()
                }
                .onFailure {
                    list.removeAllViews()
                    list.addView(label(AppLang.t("دریافت فهرست ناموفق بود:\n${it.message ?: friendlyError(it)}", "Getting the list failed:\n${it.message ?: friendlyError(it)}"), 13f, center = true), lp(24))
                    list.addView(button(AppLang.t("تلاش دوباره", "Try again")) { reload() }, lp(12))
                }
        }
    }

    // ───────────────────────── نمایش ─────────────────────────

    private fun pdfCountUnder(folder: String): Int {
        val p = "$folder/"
        return nodes.count { !it.isDir && it.rel.startsWith(p) && it.rel.endsWith(".pdf", ignoreCase = true) }
    }

    private fun render() {
        val folder = currentFolder()
        crumb.text = if (folder.isEmpty()) AppLang.t("books/languages  (پوشه‌ها)", "books/languages  (folders)") else "books/languages/$folder"
        list.removeAllViews()

        // نوار عملیات
        val actions = card()
        if (folder.isEmpty()) {
            actions.addView(button(AppLang.t("➕ ساخت پوشهٔ جدید در languages", "➕ Create a new folder in languages")) { askNewFolder() })
        } else {
            actions.addView(button(AppLang.t("⬆️ افزودن PDF به این پوشه", "⬆️ Add PDF to this folder")) {
                pickPdfs.launch(arrayOf("application/pdf"))
            })
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(button(AppLang.t("➕ زیرپوشه", "➕ Subfolder"), filled = false) { askNewFolder() }, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(button(AppLang.t("🗑 حذف این پوشه", "🗑 Delete this folder"), filled = false) { askDeleteFolder(folder) }, LinearLayout.LayoutParams(0, -2, 1f))
            actions.addView(row, lp(4))
        }
        list.addView(actions, lp())

        val children = nodes.filter { it.parent == folder && it.name != ".gitkeep" }
        val dirs = children.filter { it.isDir }.sortedBy { it.name.lowercase() }
        val files = children.filter { !it.isDir }.sortedBy { it.name.lowercase() }

        if (dirs.isEmpty() && files.isEmpty()) {
            list.addView(label(AppLang.t("اینجا چیزی نیست.", "There is nothing here."), 13f, center = true, secondary = true), lp(24))
            return
        }

        for (d in dirs) {
            val c = card()
            c.addView(label("📁 ${d.name}", 14.5f, bold = true))
            c.addView(label(AppLang.t("${pdfCountUnder(d.rel)} فایل PDF", "${pdfCountUnder(d.rel)} PDF files"), 11.5f, secondary = true), lp(2))
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(
                button(AppLang.t("باز کردن", "Open")) {
                    stack.clear()
                    stack.addAll(d.rel.split('/'))
                    render()
                },
                LinearLayout.LayoutParams(0, -2, 1f)
            )
            row.addView(button(AppLang.t("حذف پوشه", "Delete folder"), filled = false) { askDeleteFolder(d.rel) }, LinearLayout.LayoutParams(0, -2, 1f))
            c.addView(row, lp(6))
            list.addView(c, lp(8))
        }
        for (f in files) {
            val c = card()
            c.addView(label("📄 ${f.name}", 13.5f, bold = true))
            c.addView(label(AppLang.t("${(f.size + 1023) / 1024} کیلوبایت", "${(f.size + 1023) / 1024} KB"), 11.5f, secondary = true), lp(2))
            c.addView(button(AppLang.t("حذف این فایل", "Delete this file"), filled = false) { askDeleteFile(f) }, lp(6))
            list.addView(c, lp(8))
        }
    }

    // ───────────────────────── ساخت پوشه ─────────────────────────

    private fun askNewFolder() {
        val et = input(AppLang.t("نام پوشه (مثلاً pahlavi)", "Folder name (for example pahlavi)"))
        val box = LinearLayout(this).apply {
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(et, LinearLayout.LayoutParams(-1, -2))
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("ساخت پوشه", "Create folder"))
            .setMessage(if (stack.isEmpty()) AppLang.t("پوشه مستقیم زیر books/languages ساخته می‌شود.", "The folder is created directly under books/languages.") else AppLang.t("پوشه داخل «${currentFolder()}» ساخته می‌شود.", "The folder is created inside “${currentFolder()}”."))
            .setView(box)
            .setPositiveButton(AppLang.t("ساخت", "Create")) { _, _ ->
                val name = GithubConfig.safeSegment(et.text.toString(), "")
                if (name.isBlank()) {
                    toast(AppLang.t("نام پوشه معتبر نیست.", "The folder name isn't valid."))
                } else {
                    runTask(AppLang.t("در حال ساخت پوشه…", "Creating the folder…")) { GithubAdminApi.mkdir(currentFolder(), name) }
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    // ───────────────────────── حذف ─────────────────────────

    private fun askDeleteFolder(rel: String) {
        val n = pdfCountUnder(rel)
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("حذف پوشه", "Delete folder"))
            .setMessage(
                AppLang.t("پوشهٔ «${rel.substringAfterLast('/')}» با همهٔ فایل‌هایش ($n فایل PDF؛ از خودتان و دیگران) ", "The folder “${rel.substringAfterLast('/')}” with all its files ($n PDF files; yours and others') ") +
                    AppLang.t("برای همیشه از مخزن گیت‌هاب حذف می‌شود.", "is permanently deleted from the GitHub repository.")
            )
            .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ ->
                runTask(AppLang.t("در حال حذف پوشه…", "Deleting the folder…")) { GithubAdminApi.delete("${GithubAdminApi.BOOKS_ROOT}/$rel", recursive = true) }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun askDeleteFile(f: BookNode) {
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("حذف فایل", "Delete file"))
            .setMessage(AppLang.t("«${f.name}» برای همیشه از مخزن گیت‌هاب حذف شود؟", "Permanently delete “${f.name}” from the GitHub repository?"))
            .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ ->
                runTask(AppLang.t("در حال حذف فایل…", "Deleting the file…")) { GithubAdminApi.delete("${GithubAdminApi.BOOKS_ROOT}/${f.rel}", recursive = false) }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    /** اجرای یک عملیات با دیالوگ پیشرفت؛ در پایان فهرست دوباره گرفته می‌شود. */
    private fun runTask(title: String, block: suspend () -> Unit) {
        val msg = label(title, 13f).apply { setPadding(dp(20), dp(16), dp(20), dp(8)) }
        val dlg = AlertDialog.Builder(this).setView(msg).setCancelable(false).showStyled()
        lifecycleScope.launch {
            runSafely { block() }
                .onSuccess {
                    dlg.dismiss()
                    toast(AppLang.t("انجام شد. کاربران با «تازه‌سازی» در کتابخانه تغییر را می‌بینند.", "Done. Users see the change in the library with “Refresh”."))
                    reload()
                }
                .onFailure {
                    dlg.dismiss()
                    toast(AppLang.t("ناموفق: ${it.message ?: friendlyError(it)}", "Failed: ${it.message ?: friendlyError(it)}"))
                }
        }
    }

    // ───────────────────────── آپلود ─────────────────────────

    private fun queryMeta(uri: Uri): Pair<String, Long> {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "book.pdf"
        var size = -1L
        runCatching {
            contentResolver.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val si = c.getColumnIndex(OpenableColumns.SIZE)
                    if (ni >= 0 && !c.isNull(ni)) name = c.getString(ni)
                    if (si >= 0 && !c.isNull(si)) size = c.getLong(si)
                }
            }
        }
        return name to size
    }

    private fun looksLikePdf(uri: Uri): Boolean = runCatching {
        contentResolver.openInputStream(uri)?.use { s ->
            val h = ByteArray(5)
            s.read(h) == 5 && String(h, Charsets.US_ASCII) == "%PDF-"
        } ?: false
    }.getOrDefault(false)

    private fun uploadAll(uris: List<Uri>) {
        val folder = currentFolder()
        val msg = label(AppLang.t("در حال آماده‌سازی…", "Preparing…"), 13f).apply { setPadding(dp(20), dp(16), dp(20), dp(8)) }
        val dlg = AlertDialog.Builder(this).setTitle(AppLang.t("آپلود PDF", "Upload PDF")).setView(msg).setCancelable(false).showStyled()
        lifecycleScope.launch {
            var ok = 0
            val errors = ArrayList<String>()
            for ((i, uri) in uris.withIndex()) {
                val (rawName, size) = queryMeta(uri)
                val base = rawName.substringBeforeLast('.', rawName)
                val fileName = GithubConfig.safeSegment(base, "book") + ".pdf"
                msg.text = AppLang.t("(${i + 1} از ${uris.size})  $fileName", "(${i + 1} of ${uris.size})  $fileName")
                when {
                    size > GithubAdminApi.MAX_PDF_BYTES ->
                        errors.add(AppLang.t("$fileName: بزرگ‌تر از ${GithubAdminApi.MAX_PDF_BYTES / (1024 * 1024)} مگابایت است.", "$fileName: larger than ${GithubAdminApi.MAX_PDF_BYTES / (1024 * 1024)} MB."))
                    !looksLikePdf(uri) -> errors.add(AppLang.t("$fileName: فایل PDF معتبر نیست.", "$fileName: not a valid PDF file."))
                    else -> runSafely {
                        GithubAdminApi.uploadPdf(folder, fileName) {
                            contentResolver.openInputStream(uri) ?: throw java.io.IOException(AppLang.t("خواندن فایل ممکن نشد.", "Reading the file wasn't possible."))
                        }
                    }.onSuccess { ok++ }
                        .onFailure { errors.add("$fileName: ${it.message ?: friendlyError(it)}") }
                }
            }
            dlg.dismiss()
            val text = AppLang.t("$ok فایل آپلود شد.", "$ok files uploaded.") +
                if (errors.isNotEmpty()) AppLang.t("\n\n${errors.size} خطا:\n", "\n\n${errors.size} errors:\n") + errors.take(4).joinToString("\n") else ""
            AlertDialog.Builder(this@AdminPdfManagerActivity)
                .setTitle(AppLang.t("نتیجهٔ آپلود", "Upload result"))
                .setMessage(text + AppLang.t("\n\nکاربران با «تازه‌سازی» در کتابخانه فایل جدید را می‌بینند.", "\n\nUsers see the new file in the library with “Refresh”."))
                .setPositiveButton(AppLang.t("باشه", "OK"), null)
                .showStyled()
            reload()
        }
    }
}
