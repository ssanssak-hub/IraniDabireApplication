package com.example.persianfontkeyboard.dictionary

import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import android.widget.AdapterView
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AncientScript
import com.example.persianfontkeyboard.showStyled
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.example.persianfontkeyboard.AppLang

/**
 * فایل‌های یادگیریِ دیگران در مخزن عمومی: فهرست (با فیلتر خط)، دانلود روی گوشی، دانلود با سنجش هش و ادغام ایمن.
 * ادغام همیشه مبدأ را ثبت می‌کند و از «ادغام‌های من» قابل بازگردانی است.
 */
class LearningBrowseActivity : BaseDictActivity() {

    override fun screenTitle(): String = AppLang.t("یادگیری دیگران", "Others' learning")

    private lateinit var listBox: LinearLayout
    private var scopes: List<String?> = emptyList()   // null = همهٔ خط‌ها
    private var scopeFilter: String? = null
    private var busy = false
    private var isAdminUser = false

    /** فایل‌هایی که همین حالا در فهرست دیده می‌شوند (برای «دانلود همه»). */
    private var shown: List<LearningFile> = emptyList()

    /** انتخاب فایل یادگیریِ دانلودشده از گوشی برای ادغام. */
    private val openLocal =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) confirmLocalImport(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(24))
        }
        val scroll = ScrollView(this)
        scroll.addView(content, -1, -2)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        content.addView(
            label(
                AppLang.t("فایل‌های یادگیریِ کاربران دیگر را ببینید و به یادگیری خودتان اضافه کنید. هر فایل پیش از ادغام با هشِ ثبت‌شده در سرور ", "See other users' learning files and add them to your own learning. Each file is checked against the hash recorded on the server before merging. ") +
                    AppLang.t("سنجیده می‌شود. اصلاح‌های دستیِ خودتان همیشه بر داده‌های فایل می‌چربد و هر ادغام را می‌توانید برگردانید.", "Your own manual corrections always override the file's data, and you can undo any merge."),
                12.5f, secondary = true
            ),
            lp(0)
        )

        scopes = listOf<String?>(null) + AncientScript.values().map { it.name }
        val sp = spinner(listOf(AppLang.t("همهٔ خط‌ها", "All scripts")) + AncientScript.values().map { it.title })
        content.addView(sp, lp(10))
        sp.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: android.view.View?, pos: Int, id: Long) {
                val s = scopes[pos]
                if (s != scopeFilter || listBox.childCount == 0) { scopeFilter = s; load() }
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }

        content.addView(
            button(AppLang.t("⬇️ دانلود همهٔ فایل‌های این فهرست", "⬇️ Download all files in this list"), filled = false) { LearningDownloads.downloadAll(this, shown) },
            lp(8)
        )
        content.addView(
            button(AppLang.t("📂 ادغام از فایل دانلودشده روی گوشی", "📂 Merge from a file downloaded on the phone"), filled = false) {
                openLocal.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "*/*"))
            },
            lp(4)
        )

        listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(listBox, lp(10))

        addBarAction(AppLang.t("ادغام‌های من", "My merges")) { showLearningImports(this) }
        addBarAction(AppLang.t("بازخوانی", "Reload")) { load() }
    }

    private fun load() {
        shown = emptyList()
        listBox.removeAllViews()
        if (AuthRepository.currentUser() == null) {
            listBox.addView(label(AppLang.t("برای دیدن فایل‌های دیگران ابتدا وارد حساب شوید.", "To see other people's files, first sign in."), 13f, secondary = true))
            return
        }
        listBox.addView(label(AppLang.t("در حال بارگیری…", "Loading…"), 13f, secondary = true))
        val filter = scopeFilter
        lifecycleScope.launch {
            isAdminUser = try { AuthRepository.isAdmin() } catch (_: Throwable) { false }
            val files = try {
                LearningCloud.publicFiles(filter)
            } catch (e: Throwable) {
                listBox.removeAllViews()
                listBox.addView(label(AppLang.t("خواندن فهرست ناموفق بود: ${e.message ?: "خطای نامشخص"}", "Reading the list failed: ${e.message ?: "unknown error"}"), 13f, secondary = true))
                return@launch
            }
            if (filter != scopeFilter) return@launch   // فیلتر در این میان عوض شده
            listBox.removeAllViews()
            shown = files
            if (files.isEmpty()) {
                listBox.addView(label(AppLang.t("فایلی پیدا نشد.", "No file found."), 13f, secondary = true))
            } else {
                val me = AuthRepository.currentUser()?.uid
                files.forEach { listBox.addView(fileCard(it, it.ownerUid == me), lp(8)) }
            }
        }
    }

    private fun fileCard(f: LearningFile, mine: Boolean): LinearLayout {
        val fmt = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US)
        val c = card()
        val langText = if (f.lang == "any") AppLang.t("زبان نامشخص", "Unknown language") else LanguageCatalog.byId(f.lang)?.fa ?: f.lang
        c.addView(label("${LearningExchange.scopeLabel(f.scope)} — $langText", 15f, bold = true))
        c.addView(
            label(
                AppLang.t("از @${f.ownerHandle}${if (mine) "  (فایل شما)" else ""}\n", "From @${f.ownerHandle}${if (mine) "  (your file)" else ""}\n") +
                    AppLang.t("نسخهٔ ${f.version} • ${fmt.format(Date(f.updatedAt))} • ${f.sizeBytes / 1024 + 1} کیلوبایت\n", "Version ${f.version} • ${fmt.format(Date(f.updatedAt))} • ${f.sizeBytes / 1024 + 1} KB\n") +
                    AppLang.t("${f.translations} ترجمه • ${f.glyphs} نمونه شکل نشانه • ${f.downloads} دانلود", "${f.translations} translations • ${f.glyphs} glyph samples • ${f.downloads} downloads"),
                11.5f, secondary = true
            ),
            lp(3)
        )
        // دانلود روی گوشی برای همهٔ فایل‌های فهرست (از جمله فایل خودِ کاربر)
        c.addView(button(AppLang.t("⬇️ دانلود فایل (ذخیره روی گوشی)", "⬇️ Download file (save on the phone)"), filled = !mine) { downloadFile(f) }, lp(8))
        if (!mine) {
            c.addView(button(AppLang.t("دانلود و ادغام در یادگیری من", "Download and merge into my learning"), filled = true) { confirmMerge(f) }, lp(4))
            c.addView(button(AppLang.t("🚩 گزارش این فایل", "🚩 Report this file"), filled = false) { reportDialog(f) }, lp(4))
        }
        if (isAdminUser) {
            c.addView(button(AppLang.t("🛡 حذف فایل (ادمین)", "🛡 Delete file (admin)"), filled = false) {
                AlertDialog.Builder(this)
                    .setTitle(AppLang.t("حذف فایل توسط ادمین", "Delete file by admin"))
                    .setMessage(AppLang.t("فایل @${f.ownerHandle} از گیت‌هاب حذف می‌شود. ادامه می‌دهید؟", "The file of @${f.ownerHandle} will be deleted from GitHub. Continue?"))
                    .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ ->
                        lifecycleScope.launch {
                            try {
                                LearningCloud.adminResolve(f.id, "remove", AppLang.t("حذف توسط ادمین", "Deleted by admin"))
                                toast(AppLang.t("فایل حذف شد.", "The file was deleted."))
                                load()
                            } catch (e: Throwable) { toast(e.message ?: AppLang.t("حذف انجام نشد.", "Deleting wasn't done.")) }
                        }
                    }
                    .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                    .showStyled()
            }, lp(4))
        }
        return c
    }

    private fun reportDialog(f: LearningFile) {
        val reasons = LearningReasons.all
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), 0)
        }
        form.addView(label(AppLang.t("دلیل گزارش فایل @${f.ownerHandle}", "Reason for reporting the file of @${f.ownerHandle}"), 12.5f, secondary = true))
        val sp = spinner(reasons.map { it.second })
        form.addView(sp, lp(4))
        val note = input(AppLang.t("توضیح (اختیاری، حداکثر ۳۰۰ نویسه)", "Description (optional, at most 300 characters)"))
        form.addView(note, lp(8))
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("گزارش فایل", "Report file"))
            .setView(form)
            .setPositiveButton(AppLang.t("ارسال گزارش", "Send report")) { _, _ ->
                lifecycleScope.launch {
                    try {
                        val hidden = LearningCloud.report(f.id, reasons[sp.selectedItemPosition].first, note.text.toString().trim())
                        toast(if (hidden) AppLang.t("گزارش ثبت شد و فایل تا بررسی ادمین پنهان شد.", "The report was recorded and the file is hidden until admin review.") else AppLang.t("گزارش شما ثبت شد؛ ممنون.", "Your report was recorded; thank you."))
                        if (hidden) load()
                    } catch (e: Throwable) {
                        toast(e.message ?: AppLang.t("ثبت گزارش انجام نشد.", "Recording the report wasn't done."))
                    }
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun confirmMerge(f: LearningFile) {
        if (busy) return
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("ادغام فایل @${f.ownerHandle}", "Merge the file of @${f.ownerHandle}"))
            .setMessage(
                AppLang.t("${f.translations} ترجمه و ${f.glyphs} نمونه شکل نشانه از این فایل به یادگیری شما اضافه می‌شود.\n\n", "${f.translations} translations and ${f.glyphs} glyph samples from this file will be added to your learning.\n\n") +
                    AppLang.t("• اصلاح‌های دستیِ خودتان تغییر نمی‌کند.\n", "• Your own manual corrections aren't changed.\n") +
                    AppLang.t("• بعداً از «ادغام‌های من» می‌توانید این ادغام را کامل برگردانید.\n", "• Later, from “My merges”, you can fully undo this merge.\n") +
                    AppLang.t("• فقط از افراد مطمئن بگیرید؛ می‌توانید فایل نامناسب را به ادمین گزارش دهید.", "• Only take files from people you trust; you can report an inappropriate file to the admin.")
            )
            .setPositiveButton(AppLang.t("ادغام کن", "Merge")) { _, _ -> merge(f) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    /**
     * فایل را از گیت‌هاب می‌گیرد (با سنجش هش) و در «Download/DabireIrani» گوشی ذخیره می‌کند.
     * برای فایل دیگران بعد از ذخیره می‌پرسد که همین حالا با یادگیری کاربر ادغام شود یا نه.
     */
    private fun downloadFile(f: LearningFile) {
        if (busy) return
        busy = true
        toast(AppLang.t("در حال دانلود…", "Downloading…"))
        lifecycleScope.launch {
            try {
                val saved = LearningDownloads.saveToDevice(this@LearningBrowseActivity, f)
                toast(saved.message)
                LearningDownloads.countOnce(this@LearningBrowseActivity, f)
                if (f.ownerUid != AuthRepository.currentUser()?.uid) offerMerge(f, saved.json)
            } catch (e: Throwable) {
                toast(e.message ?: AppLang.t("دانلود انجام نشد.", "The download wasn't done."))
            } finally {
                busy = false
            }
        }
    }

    private fun offerMerge(f: LearningFile, json: String) {
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("ادغام با یادگیری من؟", "Merge with my learning?"))
            .setMessage(
                AppLang.t("فایل روی گوشی ذخیره شد. می‌خواهید همین حالا ${f.translations} ترجمه و ${f.glyphs} نمونه شکل نشانهٔ آن ", "The file was saved on the phone. Do you want its ${f.translations} translations and ${f.glyphs} glyph samples ") +
                    AppLang.t("به یادگیری شما اضافه شود؟\nبعداً هم از «ادغام‌های من» می‌توانید آن را برگردانید.", "to be added to your learning now?\nYou can also undo it later from “My merges”.")
            )
            .setPositiveButton(AppLang.t("ادغام کن", "Merge")) { _, _ ->
                lifecycleScope.launch {
                    try { importDownloaded(f, json) } catch (e: Throwable) { toast(e.message ?: AppLang.t("ادغام انجام نشد.", "The merge wasn't done.")) }
                }
            }
            .setNegativeButton(AppLang.t("فقط ذخیره", "Only save"), null)
            .showStyled()
    }

    private fun merge(f: LearningFile) {
        busy = true
        toast(AppLang.t("در حال دانلود…", "Downloading…"))
        lifecycleScope.launch {
            try {
                importDownloaded(f, LearningCloud.download(f))
            } catch (e: Throwable) {
                toast(e.message ?: AppLang.t("ادغام انجام نشد.", "The merge wasn't done."))
            } finally {
                busy = false
            }
        }
    }

    /** متن دانلودشدهٔ [f] را (با ثبت مبدأ، قابل‌بازگردانی) ادغام می‌کند و شمارندهٔ دانلود را می‌زند. */
    private suspend fun importDownloaded(f: LearningFile, json: String) {
        val label = AppLang.t("از @${f.ownerHandle} • ${LearningExchange.scopeLabel(f.scope)} • نسخهٔ ${f.version}", "From @${f.ownerHandle} • ${LearningExchange.scopeLabel(f.scope)} • version ${f.version}")
        val r = LearningExchange.importJson(this, json, label, f.scope)
        toast(
            if (r.total == 0) AppLang.t("چیز تازه‌ای در این فایل نبود.", "There was nothing new in this file.")
            else AppLang.t("اضافه شد: ${r.translations} ترجمه، ${r.glyphs} نمونه شکل نشانه.", "Added: ${r.translations} translations, ${r.glyphs} glyph samples.")
        )
        LearningDownloads.countOnce(this, f)
    }

    // ───────────────────────── ادغام از فایل دانلودشده روی گوشی ─────────────────────────

    private fun confirmLocalImport(uri: android.net.Uri) {
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("ادغام فایل از گوشی", "Merge a file from the phone"))
            .setMessage(
                AppLang.t("ترجمه‌ها و شکل نشانه‌های این فایل با یادگیری شما ادغام می‌شود. اصلاح‌های دستیِ شما تغییر نمی‌کند و ", "The translations and glyphs of this file are merged with your learning. Your manual corrections don't change and ") +
                    AppLang.t("هر ادغام از «ادغام‌های من» قابل بازگردانی است. فقط فایل افراد مطمئن را بگیرید.", "every merge can be undone from “My merges”. Only take files from people you trust.")
            )
            .setPositiveButton(AppLang.t("ادغام کن", "Merge")) { _, _ -> importLocal(uri) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun importLocal(uri: android.net.Uri) {
        lifecycleScope.launch {
            val result = withContext<Result<LearningExchange.ImportResult>>(Dispatchers.IO) {
                try {
                    val bytes = contentResolver.openInputStream(uri)?.use { it.readUpTo(LearningExchange.MAX_BYTES + 1) }
                        ?: throw IllegalArgumentException(AppLang.t("فایل باز نشد.", "The file couldn't be opened."))
                    if (bytes.size > LearningExchange.MAX_BYTES) {
                        throw IllegalArgumentException(AppLang.t("فایل بزرگ‌تر از ${LearningExchange.MAX_BYTES / (1024 * 1024)} مگابایت است.", "The file is larger than ${LearningExchange.MAX_BYTES / (1024 * 1024)} MB."))
                    }
                    Result.success(
                        LearningExchange.importJson(this@LearningBrowseActivity, String(bytes, Charsets.UTF_8), AppLang.t("فایل دانلودشده روی گوشی", "File downloaded on the phone"))
                    )
                } catch (e: IllegalArgumentException) {
                    Result.failure(e)
                } catch (e: Throwable) {
                    Result.failure(IllegalArgumentException(AppLang.t("فایل خوانده نشد.", "The file couldn't be read.")))
                }
            }
            result.onSuccess { r ->
                toast(
                    if (r.total == 0) AppLang.t("چیز تازه‌ای در این فایل نبود.", "There was nothing new in this file.")
                    else AppLang.t("اضافه شد: ${r.translations} ترجمه، ${r.ocrFixes} اصلاح متن، ${r.glyphs} نمونه شکل نشانه.", "Added: ${r.translations} translations, ${r.ocrFixes} text corrections, ${r.glyphs} glyph samples.")
                )
            }.onFailure { toast(it.message ?: AppLang.t("ادغام انجام نشد.", "The merge wasn't done.")) }
        }
    }

    /** خواندن حداکثر [max] بایت از ورودی. */
    private fun java.io.InputStream.readUpTo(max: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (total < max) {
            val n = read(buf, 0, minOf(buf.size, max - total))
            if (n < 0) break
            out.write(buf, 0, n)
            total += n
        }
        return out.toByteArray()
    }
}

/** فهرست ادغام‌های انجام‌شده با امکان بازگردانی هر کدام (از هر صفحه‌ای قابل صدا زدن است). */
fun showLearningImports(act: AppCompatActivity) {
    val list = LearningExchange.batches(act)
    if (list.isEmpty()) {
        android.widget.Toast.makeText(act, AppLang.t("هنوز ادغامی انجام نداده‌اید.", "You haven't done any merge yet."), android.widget.Toast.LENGTH_LONG).show()
        return
    }
    val fmt = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US)
    val items = list.map {
        AppLang.t("${it.label}\n${fmt.format(Date(it.at))} • ${it.translations} ترجمه", "${it.label}\n${fmt.format(Date(it.at))} • ${it.translations} translations") +
            (if (it.ocrFixes > 0) AppLang.t(" • ${it.ocrFixes} اصلاح متن", " • ${it.ocrFixes} text corrections") else "") +
            (if (it.glyphs > 0) AppLang.t(" • ${it.glyphs} شکل نشانه", " • ${it.glyphs} glyphs") else "")
    }.toTypedArray()
    AlertDialog.Builder(act)
        .setTitle(AppLang.t("ادغام‌های من (برای بازگردانی بزنید)", "My merges (tap to undo)"))
        .setItems(items) { _, i ->
            val b = list[i]
            AlertDialog.Builder(act)
                .setTitle(AppLang.t("بازگردانی ادغام", "Undo merge"))
                .setMessage(AppLang.t("همهٔ چیزهایی که این ادغام اضافه کرده بود برداشته می‌شود. مواردی که بعداً خودتان اصلاح کرده‌اید می‌ماند.", "Everything this merge added is removed. Items you corrected yourself later stay."))
                .setPositiveButton(AppLang.t("بازگردان", "Undo")) { _, _ ->
                    val r = LearningExchange.rollback(act, b.id)
                    android.widget.Toast.makeText(
                        act, AppLang.t("برگردانده شد: ${r.translations} ترجمه، ${r.glyphs} نمونه شکل نشانه.", "Undone: ${r.translations} translations, ${r.glyphs} glyph samples."), android.widget.Toast.LENGTH_LONG
                    ).show()
                }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                .showStyled()
        }
        .setNegativeButton(AppLang.t("بستن", "Close"), null)
        .showStyled()
}


/** دلیل‌های گزارش فایل: (کد برای سرور، برچسب فارسی). */
object LearningReasons {
    val all = listOf(
        "inappropriate" to "محتوای نامناسب",
        "offensive" to "توهین یا زبان آزاردهنده",
        "wrong" to "ترجمه‌ها یا نشانه‌های اشتباه عمدی",
        "spam" to "اسپم یا تبلیغ",
        "other" to "دلیل دیگر"
    )
    fun label(code: String): String = all.firstOrNull { it.first == code }?.second ?: code
}
