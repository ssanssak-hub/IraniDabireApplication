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

/**
 * «فایل‌های یادگیری من» در مخزن عمومی گیت‌هاب: آپلود فایل تازه، دانلود روی گوشی، به‌روزرسانی با یادگیری فعلی، حذف و کپی لینک.
 * مسیر فایل: learningdatafiles/{آیدی-اختصاصی}-{uid8}/{خط}_{زبان}_{تاریخ-ساعت}.json
 */
class LearningFilesActivity : BaseDictActivity() {

    override fun screenTitle(): String = "فایل‌های یادگیری من"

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
                "یادگیری خودتان (ترجمه‌های اصلاح‌شده و شکل نشانه‌ها) را برای یک خط و زبان در مخزن عمومی بگذارید تا دیگران هم بتوانند " +
                    "از آن استفاده کنند. فقط آیدی اختصاصی شما و اطلاعات فایل ثبت می‌شود و فایل با نام شما قابل جعل نیست. " +
                    "نام نمایشی و محتوای فایل برای همه دیده می‌شود.",
                12.5f, secondary = true
            ),
            lp(0)
        )
        uploadBtn = button("⬆️ آپلود فایل یادگیری جدید") { chooseScopeAndUpload() }
        content.addView(uploadBtn, lp(10))
        content.addView(
            button("⬇️ دانلود همهٔ فایل‌های من", filled = false) { LearningDownloads.downloadAll(this, shown) },
            lp(6)
        )
        content.addView(
            button("📥 یادگیری دیگران (دانلود و ادغام)", filled = false) {
                startActivity(android.content.Intent(this, LearningBrowseActivity::class.java))
            },
            lp(6)
        )
        listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(listBox, lp(10))

        addBarAction("بازخوانی") { load() }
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
            listBox.addView(label("برای دیدن و مدیریت فایل‌هایتان ابتدا وارد حساب شوید.", 13f, secondary = true))
            return
        }
        listBox.addView(label("در حال بارگیری…", 13f, secondary = true))
        lifecycleScope.launch {
            val files = try {
                LearningCloud.myFiles()
            } catch (e: Throwable) {
                listBox.removeAllViews()
                listBox.addView(label("خواندن فهرست ناموفق بود: ${e.message ?: "خطای نامشخص"}", 13f, secondary = true))
                return@launch
            }
            listBox.removeAllViews()
            shown = files
            if (files.isEmpty()) {
                listBox.addView(label("هنوز فایلی در مخزن عمومی ندارید.", 13f, secondary = true))
            } else {
                files.forEach { listBox.addView(fileCard(it), lp(8)) }
            }
        }
    }

    private fun fileCard(f: LearningFile): LinearLayout {
        val fmt = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US)
        val c = card()
        val langText = if (f.lang == "any") "زبان نامشخص" else LanguageCatalog.byId(f.lang)?.fa ?: f.lang
        c.addView(label("${LearningExchange.scopeLabel(f.scope)} — $langText", 15f, bold = true))
        c.addView(
            label(
                "نسخهٔ ${f.version} • ${fmt.format(Date(f.updatedAt))} • ${f.sizeBytes / 1024 + 1} کیلوبایت\n" +
                    "${f.translations} ترجمه • ${f.glyphs} نمونه شکل نشانه • ${f.downloads} دانلود",
                11.5f, secondary = true
            ),
            lp(3)
        )
        c.addView(label(f.path, 10.5f, secondary = true), lp(3))
        if (f.status == "flagged") {
            c.addView(label("⚠️ این فایل به‌خاطر گزارش‌ها موقتاً پنهان است و ادمین بررسی می‌کند.", 12f), lp(4))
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
        row1.add(button("⬇️ دانلود", filled = true) { download(f) })
        row1.add(button("کپی لینک", filled = false) {
            (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("link", f.rawUrl))
            toast("لینک فایل کپی شد.")
        })
        c.addView(row1, lp(8))
        // ردیف دوم: به‌روزرسانی و حذف
        val row2 = newRow()
        if (f.status == "active") row2.add(button("به‌روزرسانی", filled = false) { confirmUpdate(f) })
        row2.add(button("حذف", filled = false) { confirmDelete(f) })
        c.addView(row2, lp(2))
        return c
    }

    // ───────────────────────── دانلود روی گوشی ─────────────────────────

    /** فایل را از گیت‌هاب می‌گیرد (با سنجش هش) و در «Download/DabireIrani» گوشی ذخیره می‌کند. */
    private fun download(f: LearningFile) {
        if (busy) return
        setBusy(true)
        toast("در حال دانلود…")
        lifecycleScope.launch {
            try {
                toast(LearningDownloads.saveToDevice(this@LearningFilesActivity, f).message)
            } catch (e: Throwable) {
                toast(e.message ?: "دانلود انجام نشد.")
            } finally {
                setBusy(false)
            }
        }
    }

    // ───────────────────────── آپلود ─────────────────────────

    private fun chooseScopeAndUpload() {
        if (busy) return
        if (AuthRepository.currentUser() == null) { toast("ابتدا وارد حساب شوید."); return }
        val scopes = LearningExchange.scopes(this)
        if (scopes.isEmpty()) { toast("هنوز یادگیری‌ای برای اشتراک ندارید؛ ابتدا چند اصلاح یا تأیید نشانه انجام دهید."); return }

        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), 0)
        }
        form.addView(label("خط (یا دامنهٔ یادگیری)", 12.5f, secondary = true))
        val scopeSp = spinner(scopes.map { "${it.label}  (${it.translations} ترجمه، ${it.glyphs} نمونه)" })
        form.addView(scopeSp, lp(4))

        form.addView(label("زبان فایل", 12.5f, secondary = true), lp(10))
        val langs = LanguageCatalog.all
        val langSp = spinner(listOf("نامشخص / هر زبان") + langs.map { "${it.fa} - ${it.en}" })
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
            .setTitle("آپلود فایل یادگیری")
            .setView(form)
            .setPositiveButton("آپلود") { _, _ ->
                val scope = scopes[scopeSp.selectedItemPosition].scope
                val li = langSp.selectedItemPosition
                val lang = if (li <= 0) "any" else langs[li - 1].id
                if (lang != "any" && !Regex("^[a-z0-9_]{1,40}$").matches(lang)) {
                    toast("شناسهٔ این زبان برای نام فایل مجاز نیست؛ «نامشخص» را انتخاب کنید.")
                } else upload(scope, lang)
            }
            .setNegativeButton("انصراف", null)
            .showStyled()
    }

    private fun upload(scope: String, lang: String) {
        setBusy(true)
        toast("در حال آپلود…")
        lifecycleScope.launch {
            try {
                LearningCloud.upload(this@LearningFilesActivity, scope, lang)
                toast("فایل یادگیری در مخزن عمومی گذاشته شد.")
                load()
            } catch (e: Throwable) {
                toast(e.message ?: "آپلود انجام نشد.")
            } finally {
                setBusy(false)
            }
        }
    }

    // ───────────────────────── به‌روزرسانی و حذف ─────────────────────────

    private fun confirmUpdate(f: LearningFile) {
        if (busy) return
        AlertDialog.Builder(this)
            .setTitle("به‌روزرسانی فایل")
            .setMessage("محتوای این فایل با یادگیری فعلی شما برای همین خط جایگزین می‌شود (نسخهٔ ${f.version + 1}). ادامه می‌دهید؟")
            .setPositiveButton("به‌روزرسانی") { _, _ ->
                setBusy(true)
                lifecycleScope.launch {
                    try {
                        LearningCloud.update(this@LearningFilesActivity, f)
                        toast("فایل به‌روز شد.")
                        load()
                    } catch (e: Throwable) {
                        toast(e.message ?: "به‌روزرسانی انجام نشد.")
                    } finally {
                        setBusy(false)
                    }
                }
            }
            .setNegativeButton("انصراف", null)
            .showStyled()
    }

    private fun confirmDelete(f: LearningFile) {
        if (busy) return
        AlertDialog.Builder(this)
            .setTitle("حذف فایل")
            .setMessage("فایل از مخزن عمومی گیت‌هاب حذف می‌شود و دیگر قابل دانلود نیست. کسانی که پیش‌تر دانلودش کرده‌اند نگه می‌دارند. حذف شود؟")
            .setPositiveButton("حذف") { _, _ ->
                setBusy(true)
                lifecycleScope.launch {
                    try {
                        LearningCloud.delete(f.id)
                        toast("فایل حذف شد.")
                        load()
                    } catch (e: Throwable) {
                        toast(e.message ?: "حذف انجام نشد.")
                    } finally {
                        setBusy(false)
                    }
                }
            }
            .setNegativeButton("انصراف", null)
            .showStyled()
    }
}
