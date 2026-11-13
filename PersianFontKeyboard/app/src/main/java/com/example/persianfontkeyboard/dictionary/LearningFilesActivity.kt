package com.example.persianfontkeyboard.dictionary

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.showStyled
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.example.persianfontkeyboard.AppLang

/**
 * «فایل‌های یادگیری من» در مخزن عمومی گیت‌هاب: آپلود فایل تازه، دانلود روی گوشی، به‌روزرسانی با یادگیری فعلی، حذف و کپی لینک.
 * مسیر فایل: learningdatafiles/{آیدی-اختصاصی}-{uid8}/{خط}_{زبان}_{تاریخ-ساعت}.json
 */
class LearningFilesActivity : BaseDictActivity() {

    override fun screenTitle(): String = AppLang.t("فایل‌های یادگیری من", "My learning files")

    private lateinit var listBox: LinearLayout
    private lateinit var uploadBtn: android.widget.Button
    private var busy = false

    /** فایل‌هایی که همین حالا در فهرست دیده می‌شوند (برای «دانلود همه»). */
    private var shown: List<LearningFile> = emptyList()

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
                AppLang.t("یادگیری خودتان (ترجمه‌های اصلاح‌شده و شکل نشانه‌ها) را برای یک خط و زبان در مخزن عمومی بگذارید تا دیگران هم بتوانند ", "Put your own learning (corrected translations and sign shapes) for a script and language in the public repository so others can ") +
                    AppLang.t("از آن استفاده کنند. فقط آیدی اختصاصی شما و اطلاعات فایل ثبت می‌شود و فایل با نام شما قابل جعل نیست. ", "use it too. Only your personal ID and the file's info are recorded, and the file can't be forged under your name. ") +
                    AppLang.t("نام نمایشی و محتوای فایل برای همه دیده می‌شود.", "Your display name and the file's content are visible to everyone."),
                12.5f, secondary = true
            ),
            lp(0)
        )
        uploadBtn = button(AppLang.t("⬆️ آپلود فایل یادگیری جدید", "⬆️ Upload a new learning file")) { chooseScopeAndUpload() }
        content.addView(uploadBtn, lp(10))
        content.addView(
            button(AppLang.t("⬇️ دانلود همهٔ فایل‌های من", "⬇️ Download all my files"), filled = false) { LearningDownloads.downloadAll(this, shown) },
            lp(6)
        )
        content.addView(
            button(AppLang.t("📥 یادگیری دیگران (دانلود و ادغام)", "📥 Others' learning (download and merge)"), filled = false) {
                startActivity(android.content.Intent(this, LearningBrowseActivity::class.java))
            },
            lp(6)
        )
        listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(listBox, lp(10))

        addBarAction(AppLang.t("بازخوانی", "Reload")) { load() }
        load()
    }

    private fun setBusy(b: Boolean) {
        busy = b
        uploadBtn.isEnabled = !b
    }

    private fun load() {
        shown = emptyList()
        listBox.removeAllViews()
        if (AuthRepository.currentUser() == null) {
            listBox.addView(label(AppLang.t("برای دیدن و مدیریت فایل‌هایتان ابتدا وارد حساب شوید.", "To see and manage your files, first sign in."), 13f, secondary = true))
            return
        }
        listBox.addView(label(AppLang.t("در حال بارگیری…", "Loading…"), 13f, secondary = true))
        lifecycleScope.launch {
            val files = try {
                LearningCloud.myFiles()
            } catch (e: Throwable) {
                listBox.removeAllViews()
                listBox.addView(label(AppLang.t("خواندن فهرست ناموفق بود: ${e.message ?: "خطای نامشخص"}", "Reading the list failed: ${e.message ?: "unknown error"}"), 13f, secondary = true))
                return@launch
            }
            listBox.removeAllViews()
            shown = files
            if (files.isEmpty()) {
                listBox.addView(label(AppLang.t("هنوز فایلی در مخزن عمومی ندارید.", "You don't have any file in the public repository yet."), 13f, secondary = true))
            } else {
                files.forEach { listBox.addView(fileCard(it), lp(8)) }
            }
        }
    }

    private fun fileCard(f: LearningFile): LinearLayout {
        val fmt = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US)
        val c = card()
        val langText = if (f.lang == "any") AppLang.t("زبان نامشخص", "Unknown language") else LanguageCatalog.byId(f.lang)?.fa ?: f.lang
        c.addView(label("${LearningExchange.scopeLabel(f.scope)} — $langText", 15f, bold = true))
        c.addView(
            label(
                AppLang.t("نسخهٔ ${f.version} • ${fmt.format(Date(f.updatedAt))} • ${f.sizeBytes / 1024 + 1} کیلوبایت\n", "Version ${f.version} • ${fmt.format(Date(f.updatedAt))} • ${f.sizeBytes / 1024 + 1} KB\n") +
                    AppLang.t("${f.translations} ترجمه • ${f.glyphs} نمونه شکل نشانه • ${f.downloads} دانلود", "${f.translations} translations • ${f.glyphs} glyph samples • ${f.downloads} downloads"),
                11.5f, secondary = true
            ),
            lp(3)
        )
        c.addView(label(f.path, 10.5f, secondary = true), lp(3))
        if (f.status == "flagged") {
            c.addView(label(AppLang.t("⚠️ این فایل به‌خاطر گزارش‌ها موقتاً پنهان است و ادمین بررسی می‌کند.", "⚠️ This file is temporarily hidden because of reports and the admin is reviewing it."), 12f), lp(4))
        }

        fun newRow() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun LinearLayout.add(b: android.widget.Button) {
            b.textSize = 11.5f
            b.minWidth = 0; b.minimumWidth = 0
            addView(b, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(2); marginEnd = dp(2)
            })
        }
        // ردیف اول: دانلود روی گوشی + کپی لینک
        val row1 = newRow()
        row1.add(button(AppLang.t("⬇️ دانلود", "⬇️ Download"), filled = true) { download(f) })
        row1.add(button(AppLang.t("کپی لینک", "Copy link"), filled = false) {
            (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("link", f.rawUrl))
            toast(AppLang.t("لینک فایل کپی شد.", "The file link was copied."))
        })
        c.addView(row1, lp(8))
        // ردیف دوم: به‌روزرسانی و حذف
        val row2 = newRow()
        if (f.status == "active") row2.add(button(AppLang.t("به‌روزرسانی", "Update"), filled = false) { confirmUpdate(f) })
        row2.add(button(AppLang.t("حذف", "Delete"), filled = false) { confirmDelete(f) })
        c.addView(row2, lp(2))
        return c
    }

    // ───────────────────────── دانلود روی گوشی ─────────────────────────

    /** فایل را از گیت‌هاب می‌گیرد (با سنجش هش) و در «Download/DabireIrani» گوشی ذخیره می‌کند. */
    private fun download(f: LearningFile) {
        if (busy) return
        setBusy(true)
        toast(AppLang.t("در حال دانلود…", "Downloading…"))
        lifecycleScope.launch {
            try {
                toast(LearningDownloads.saveToDevice(this@LearningFilesActivity, f).message)
            } catch (e: Throwable) {
                toast(e.message ?: AppLang.t("دانلود انجام نشد.", "The download wasn't done."))
            } finally {
                setBusy(false)
            }
        }
    }

    // ───────────────────────── آپلود ─────────────────────────

    private fun chooseScopeAndUpload() {
        if (busy) return
        if (AuthRepository.currentUser() == null) { toast(AppLang.t("ابتدا وارد حساب شوید.", "First sign in.")); return }
        val scopes = LearningExchange.scopes(this)
        if (scopes.isEmpty()) { toast(AppLang.t("هنوز یادگیری‌ای برای اشتراک ندارید؛ ابتدا چند اصلاح یا تأیید نشانه انجام دهید.", "You don't have any learning to share yet; first make a few corrections or sign confirmations.")); return }

        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), 0)
        }
        form.addView(label(AppLang.t("خط (یا دامنهٔ یادگیری)", "Script (or learning scope)"), 12.5f, secondary = true))
        val scopeSp = spinner(scopes.map { AppLang.t("${it.label}  (${it.translations} ترجمه، ${it.glyphs} نمونه)", "${it.label}  (${it.translations} translations, ${it.glyphs} samples)") })
        form.addView(scopeSp, lp(4))

        form.addView(label(AppLang.t("زبان فایل", "File language"), 12.5f, secondary = true), lp(10))
        val langs = LanguageCatalog.all
        val langSp = spinner(listOf(AppLang.t("نامشخص / هر زبان", "Unknown / any language")) + langs.map { "${it.fa} - ${it.en}" })
        form.addView(langSp, lp(4))
        scopeSp.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: android.widget.AdapterView<*>?, v: android.view.View?, pos: Int, id: Long) {
                val s = scopes[pos].scope
                if (s.startsWith("lang:")) {
                    val i = langs.indexOfFirst { it.id == s.removePrefix("lang:") }
                    if (i >= 0) langSp.setSelection(i + 1)
                }
            }
            override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
        }

        AlertDialog.Builder(this)
            .setTitle(AppLang.t("آپلود فایل یادگیری", "Upload learning file"))
            .setView(form)
            .setPositiveButton(AppLang.t("آپلود", "Upload")) { _, _ ->
                val scope = scopes[scopeSp.selectedItemPosition].scope
                val li = langSp.selectedItemPosition
                val lang = if (li <= 0) "any" else langs[li - 1].id
                if (lang != "any" && !Regex("^[a-z0-9_]{1,40}$").matches(lang)) {
                    toast(AppLang.t("شناسهٔ این زبان برای نام فایل مجاز نیست؛ «نامشخص» را انتخاب کنید.", "This language's ID isn't allowed in the file name; choose “Unknown”."))
                } else upload(scope, lang)
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun upload(scope: String, lang: String) {
        setBusy(true)
        toast(AppLang.t("در حال آپلود…", "Uploading…"))
        lifecycleScope.launch {
            try {
                LearningCloud.upload(this@LearningFilesActivity, scope, lang)
                toast(AppLang.t("فایل یادگیری در مخزن عمومی گذاشته شد.", "The learning file was put in the public repository."))
                load()
            } catch (e: Throwable) {
                toast(e.message ?: AppLang.t("آپلود انجام نشد.", "The upload wasn't done."))
            } finally {
                setBusy(false)
            }
        }
    }

    // ───────────────────────── به‌روزرسانی و حذف ─────────────────────────

    private fun confirmUpdate(f: LearningFile) {
        if (busy) return
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("به‌روزرسانی فایل", "Update the file"))
            .setMessage(AppLang.t("محتوای این فایل با یادگیری فعلی شما برای همین خط جایگزین می‌شود (نسخهٔ ${f.version + 1}). ادامه می‌دهید؟", "This file's content is replaced with your current learning for the same script (version ${f.version + 1}). Continue?"))
            .setPositiveButton(AppLang.t("به‌روزرسانی", "Update")) { _, _ ->
                setBusy(true)
                lifecycleScope.launch {
                    try {
                        LearningCloud.update(this@LearningFilesActivity, f)
                        toast(AppLang.t("فایل به‌روز شد.", "The file was updated."))
                        load()
                    } catch (e: Throwable) {
                        toast(e.message ?: AppLang.t("به‌روزرسانی انجام نشد.", "The update wasn't done."))
                    } finally {
                        setBusy(false)
                    }
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun confirmDelete(f: LearningFile) {
        if (busy) return
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("حذف فایل", "Delete file"))
            .setMessage(AppLang.t("فایل از مخزن عمومی گیت‌هاب حذف می‌شود و دیگر قابل دانلود نیست. کسانی که پیش‌تر دانلودش کرده‌اند نگه می‌دارند. حذف شود؟", "The file is deleted from the public GitHub repository and can no longer be downloaded. People who already downloaded it keep it. Delete?"))
            .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ ->
                setBusy(true)
                lifecycleScope.launch {
                    try {
                        LearningCloud.delete(f.id)
                        toast(AppLang.t("فایل حذف شد.", "The file was deleted."))
                        load()
                    } catch (e: Throwable) {
                        toast(e.message ?: AppLang.t("حذف انجام نشد.", "The deletion wasn't done."))
                    } finally {
                        setBusy(false)
                    }
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }
}
