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

    override fun screenTitle(): String = "مدیریت فایل‌های PDF"

    private val pickPdfs =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (!uris.isNullOrEmpty()) uploadAll(uris)
        }

    private fun currentFolder(): String = stack.joinToString("/")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        addBarAction("بازخوانی") { reload() }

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
        list.addView(label("در حال دریافت از گیت‌هاب…", 13f, center = true, secondary = true), lp(24))
        lifecycleScope.launch {
            if (!AuthRepository.isAdmin()) {
                list.removeAllViews()
                list.addView(label("این بخش فقط برای ادمین است.", 13f, center = true), lp(24))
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
                    list.addView(label("دریافت فهرست ناموفق بود:\n${it.message ?: friendlyError(it)}", 13f, center = true), lp(24))
                    list.addView(button("تلاش دوباره") { reload() }, lp(12))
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
        crumb.text = if (folder.isEmpty()) "books/languages  (پوشه‌ها)" else "books/languages/$folder"
        list.removeAllViews()

        // نوار عملیات
        val actions = card()
        if (folder.isEmpty()) {
            actions.addView(button("➕ ساخت پوشهٔ جدید در languages") { askNewFolder() })
        } else {
            actions.addView(button("⬆️ افزودن PDF به این پوشه") {
                pickPdfs.launch(arrayOf("application/pdf"))
            })
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(button("➕ زیرپوشه", filled = false) { askNewFolder() }, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(button("🗑 حذف این پوشه", filled = false) { askDeleteFolder(folder) }, LinearLayout.LayoutParams(0, -2, 1f))
            actions.addView(row, lp(4))
        }
        list.addView(actions, lp())

        val children = nodes.filter { it.parent == folder && it.name != ".gitkeep" }
        val dirs = children.filter { it.isDir }.sortedBy { it.name.lowercase() }
        val files = children.filter { !it.isDir }.sortedBy { it.name.lowercase() }

        if (dirs.isEmpty() && files.isEmpty()) {
            list.addView(label("اینجا چیزی نیست.", 13f, center = true, secondary = true), lp(24))
            return
        }

        for (d in dirs) {
            val c = card()
            c.addView(label("📁 ${d.name}", 14.5f, bold = true))
            c.addView(label("${pdfCountUnder(d.rel)} فایل PDF", 11.5f, secondary = true), lp(2))
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(
                button("باز کردن") {
                    stack.clear()
                    stack.addAll(d.rel.split('/'))
                    render()
                },
                LinearLayout.LayoutParams(0, -2, 1f)
            )
            row.addView(button("حذف پوشه", filled = false) { askDeleteFolder(d.rel) }, LinearLayout.LayoutParams(0, -2, 1f))
            c.addView(row, lp(6))
            list.addView(c, lp(8))
        }
        for (f in files) {
            val c = card()
            c.addView(label("📄 ${f.name}", 13.5f, bold = true))
            c.addView(label("${(f.size + 1023) / 1024} کیلوبایت", 11.5f, secondary = true), lp(2))
            c.addView(button("حذف این فایل", filled = false) { askDeleteFile(f) }, lp(6))
            list.addView(c, lp(8))
        }
    }

    // ───────────────────────── ساخت پوشه ─────────────────────────

    private fun askNewFolder() {
        val et = input("نام پوشه (مثلاً pahlavi)")
        val box = LinearLayout(this).apply {
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(et, LinearLayout.LayoutParams(-1, -2))
        }
        AlertDialog.Builder(this)
            .setTitle("ساخت پوشه")
            .setMessage(if (stack.isEmpty()) "پوشه مستقیم زیر books/languages ساخته می‌شود." else "پوشه داخل «${currentFolder()}» ساخته می‌شود.")
            .setView(box)
            .setPositiveButton("ساخت") { _, _ ->
                val name = GithubConfig.safeSegment(et.text.toString(), "")
                if (name.isBlank()) {
                    toast("نام پوشه معتبر نیست.")
                } else {
                    runTask("در حال ساخت پوشه…") { GithubAdminApi.mkdir(currentFolder(), name) }
                }
            }
            .setNegativeButton("انصراف", null)
            .showStyled()
    }

    // ───────────────────────── حذف ─────────────────────────

    private fun askDeleteFolder(rel: String) {
        val n = pdfCountUnder(rel)
        AlertDialog.Builder(this)
            .setTitle("حذف پوشه")
            .setMessage(
                "پوشهٔ «${rel.substringAfterLast('/')}» با همهٔ فایل‌هایش ($n فایل PDF؛ از خودتان و دیگران) " +
                    "برای همیشه از مخزن گیت‌هاب حذف می‌شود."
            )
            .setPositiveButton("حذف") { _, _ ->
                runTask("در حال حذف پوشه…") { GithubAdminApi.delete("${GithubAdminApi.BOOKS_ROOT}/$rel", recursive = true) }
            }
            .setNegativeButton("انصراف", null)
            .showStyled()
    }

    private fun askDeleteFile(f: BookNode) {
        AlertDialog.Builder(this)
            .setTitle("حذف فایل")
            .setMessage("«${f.name}» برای همیشه از مخزن گیت‌هاب حذف شود؟")
            .setPositiveButton("حذف") { _, _ ->
                runTask("در حال حذف فایل…") { GithubAdminApi.delete("${GithubAdminApi.BOOKS_ROOT}/${f.rel}", recursive = false) }
            }
            .setNegativeButton("انصراف", null)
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
                    toast("انجام شد. کاربران با «تازه‌سازی» در کتابخانه تغییر را می‌بینند.")
                    reload()
                }
                .onFailure {
                    dlg.dismiss()
                    toast("ناموفق: ${it.message ?: friendlyError(it)}")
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
        val msg = label("در حال آماده‌سازی…", 13f).apply { setPadding(dp(20), dp(16), dp(20), dp(8)) }
        val dlg = AlertDialog.Builder(this).setTitle("آپلود PDF").setView(msg).setCancelable(false).showStyled()
        lifecycleScope.launch {
            var ok = 0
            val errors = ArrayList<String>()
            for ((i, uri) in uris.withIndex()) {
                val (rawName, size) = queryMeta(uri)
                val base = rawName.substringBeforeLast('.', rawName)
                val fileName = GithubConfig.safeSegment(base, "book") + ".pdf"
                msg.text = "(${i + 1} از ${uris.size})  $fileName"
                when {
                    size > GithubAdminApi.MAX_PDF_BYTES ->
                        errors.add("$fileName: بزرگ‌تر از ${GithubAdminApi.MAX_PDF_BYTES / (1024 * 1024)} مگابایت است.")
                    !looksLikePdf(uri) -> errors.add("$fileName: فایل PDF معتبر نیست.")
                    else -> runSafely {
                        GithubAdminApi.uploadPdf(folder, fileName) {
                            contentResolver.openInputStream(uri) ?: throw java.io.IOException("خواندن فایل ممکن نشد.")
                        }
                    }.onSuccess { ok++ }
                        .onFailure { errors.add("$fileName: ${it.message ?: friendlyError(it)}") }
                }
            }
            dlg.dismiss()
            val text = "$ok فایل آپلود شد." +
                if (errors.isNotEmpty()) "\n\n${errors.size} خطا:\n" + errors.take(4).joinToString("\n") else ""
            AlertDialog.Builder(this@AdminPdfManagerActivity)
                .setTitle("نتیجهٔ آپلود")
                .setMessage(text + "\n\nکاربران با «تازه‌سازی» در کتابخانه فایل جدید را می‌بینند.")
                .setPositiveButton("باشه", null)
                .showStyled()
            reload()
        }
    }
}
