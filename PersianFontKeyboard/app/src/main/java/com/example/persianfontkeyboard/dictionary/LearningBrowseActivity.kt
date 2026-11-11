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

/**
 * فایل‌های یادگیریِ دیگران در مخزن عمومی: فهرست (با فیلتر خط)، دانلود روی گوشی، دانلود با سنجش هش و ادغام ایمن.
 * ادغام همیشه مبدأ را ثبت می‌کند و از «ادغام‌های من» قابل بازگردانی است.
 */
class LearningBrowseActivity : BaseDictActivity() {

    override fun screenTitle(): String = "یادگیری دیگران"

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
                "فایل‌های یادگیریِ کاربران دیگر را ببینید و به یادگیری خودتان اضافه کنید. هر فایل پیش از ادغام با هشِ ثبت‌شده در سرور " +
                    "سنجیده می‌شود. اصلاح‌های دستیِ خودتان همیشه بر داده‌های فایل می‌چربد و هر ادغام را می‌توانید برگردانید.",
                12.5f, secondary = true
            ),
            lp(0)
        )

        scopes = listOf<String?>(null) + AncientScript.values().map { it.name }
        val sp = spinner(listOf("همهٔ خط‌ها") + AncientScript.values().map { it.title })
        content.addView(sp, lp(10))
        sp.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: android.view.View?, pos: Int, id: Long) {
                val s = scopes[pos]
                if (s != scopeFilter || listBox.childCount == 0) { scopeFilter = s; load() }
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }

        content.addView(
            button("⬇️ دانلود همهٔ فایل‌های این فهرست", filled = false) { LearningDownloads.downloadAll(this, shown) },
            lp(8)
        )
        content.addView(
            button("📂 ادغام از فایل دانلودشده روی گوشی", filled = false) {
                openLocal.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "*/*"))
            },
            lp(4)
        )

        listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(listBox, lp(10))

        addBarAction("ادغام‌های من") { showLearningImports(this) }
        addBarAction("بازخوانی") { load() }
    }

    private fun load() {
        shown = emptyList()
        listBox.removeAllViews()
        if (AuthRepository.currentUser() == null) {
            listBox.addView(label("برای دیدن فایل‌های دیگران ابتدا وارد حساب شوید.", 13f, secondary = true))
            return
        }
        listBox.addView(label("در حال بارگیری…", 13f, secondary = true))
        val filter = scopeFilter
        lifecycleScope.launch {
            isAdminUser = try { AuthRepository.isAdmin() } catch (_: Throwable) { false }
            val files = try {
                LearningCloud.publicFiles(filter)
            } catch (e: Throwable) {
                listBox.removeAllViews()
                listBox.addView(label("خواندن فهرست ناموفق بود: ${e.message ?: "خطای نامشخص"}", 13f, secondary = true))
                return@launch
            }
            if (filter != scopeFilter) return@launch   // فیلتر در این میان عوض شده
            listBox.removeAllViews()
            shown = files
            if (files.isEmpty()) {
                listBox.addView(label("فایلی پیدا نشد.", 13f, secondary = true))
            } else {
                val me = AuthRepository.currentUser()?.uid
                files.forEach { listBox.addView(fileCard(it, it.ownerUid == me), lp(8)) }
            }
        }
    }

    private fun fileCard(f: LearningFile, mine: Boolean): LinearLayout {
        val fmt = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US)
        val c = card()
        val langText = if (f.lang == "any") "زبان نامشخص" else LanguageCatalog.byId(f.lang)?.fa ?: f.lang
        c.addView(label("${LearningExchange.scopeLabel(f.scope)} — $langText", 15f, bold = true))
        c.addView(
            label(
                "از @${f.ownerHandle}${if (mine) "  (فایل شما)" else ""}\n" +
                    "نسخهٔ ${f.version} • ${fmt.format(Date(f.updatedAt))} • ${f.sizeBytes / 1024 + 1} کیلوبایت\n" +
                    "${f.translations} ترجمه • ${f.glyphs} نمونه شکل نشانه • ${f.downloads} دانلود",
                11.5f, secondary = true
            ),
            lp(3)
        )
        // دانلود روی گوشی برای همهٔ فایل‌های فهرست (از جمله فایل خودِ کاربر)
        c.addView(button("⬇️ دانلود فایل (ذخیره روی گوشی)", filled = !mine) { downloadFile(f) }, lp(8))
        if (!mine) {
            c.addView(button("دانلود و ادغام در یادگیری من", filled = true) { confirmMerge(f) }, lp(4))
            c.addView(button("🚩 گزارش این فایل", filled = false) { reportDialog(f) }, lp(4))
        }
        if (isAdminUser) {
            c.addView(button("🛡 حذف فایل (ادمین)", filled = false) {
                AlertDialog.Builder(this)
                    .setTitle("حذف فایل توسط ادمین")
                    .setMessage("فایل @${f.ownerHandle} از گیت‌هاب حذف می‌شود. ادامه می‌دهید؟")
                    .setPositiveButton("حذف") { _, _ ->
                        lifecycleScope.launch {
                            try {
                                LearningCloud.adminResolve(f.id, "remove", "حذف توسط ادمین")
                                toast("فایل حذف شد.")
                                load()
                            } catch (e: Throwable) { toast(e.message ?: "حذف انجام نشد.") }
                        }
                    }
                    .setNegativeButton("انصراف", null)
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
        form.addView(label("دلیل گزارش فایل @${f.ownerHandle}", 12.5f, secondary = true))
        val sp = spinner(reasons.map { it.second })
        form.addView(sp, lp(4))
        val note = input("توضیح (اختیاری، حداکثر ۳۰۰ نویسه)")
        form.addView(note, lp(8))
        AlertDialog.Builder(this)
            .setTitle("گزارش فایل")
            .setView(form)
            .setPositiveButton("ارسال گزارش") { _, _ ->
                lifecycleScope.launch {
                    try {
                        val hidden = LearningCloud.report(f.id, reasons[sp.selectedItemPosition].first, note.text.toString().trim())
                        toast(if (hidden) "گزارش ثبت شد و فایل تا بررسی ادمین پنهان شد." else "گزارش شما ثبت شد؛ ممنون.")
                        if (hidden) load()
                    } catch (e: Throwable) {
                        toast(e.message ?: "ثبت گزارش انجام نشد.")
                    }
                }
            }
            .setNegativeButton("انصراف", null)
            .showStyled()
    }

    private fun confirmMerge(f: LearningFile) {
        if (busy) return
        AlertDialog.Builder(this)
            .setTitle("ادغام فایل @${f.ownerHandle}")
            .setMessage(
                "${f.translations} ترجمه و ${f.glyphs} نمونه شکل نشانه از این فایل به یادگیری شما اضافه می‌شود.\n\n" +
                    "• اصلاح‌های دستیِ خودتان تغییر نمی‌کند.\n" +
                    "• بعداً از «ادغام‌های من» می‌توانید این ادغام را کامل برگردانید.\n" +
                    "• فقط از افراد مطمئن بگیرید؛ می‌توانید فایل نامناسب را به ادمین گزارش دهید."
            )
            .setPositiveButton("ادغام کن") { _, _ -> merge(f) }
            .setNegativeButton("انصراف", null)
            .showStyled()
    }

    /**
     * فایل را از گیت‌هاب می‌گیرد (با سنجش هش) و در «Download/DabireIrani» گوشی ذخیره می‌کند.
     * برای فایل دیگران بعد از ذخیره می‌پرسد که همین حالا با یادگیری کاربر ادغام شود یا نه.
     */
    private fun downloadFile(f: LearningFile) {
        if (busy) return
        busy = true
        toast("در حال دانلود…")
        lifecycleScope.launch {
            try {
                val saved = LearningDownloads.saveToDevice(this@LearningBrowseActivity, f)
                toast(saved.message)
                LearningDownloads.countOnce(this@LearningBrowseActivity, f)
                if (f.ownerUid != AuthRepository.currentUser()?.uid) offerMerge(f, saved.json)
            } catch (e: Throwable) {
                toast(e.message ?: "دانلود انجام نشد.")
            } finally {
                busy = false
            }
        }
    }

    private fun offerMerge(f: LearningFile, json: String) {
        AlertDialog.Builder(this)
            .setTitle("ادغام با یادگیری من؟")
            .setMessage(
                "فایل روی گوشی ذخیره شد. می‌خواهید همین حالا ${f.translations} ترجمه و ${f.glyphs} نمونه شکل نشانهٔ آن " +
                    "به یادگیری شما اضافه شود؟\nبعداً هم از «ادغام‌های من» می‌توانید آن را برگردانید."
            )
            .setPositiveButton("ادغام کن") { _, _ ->
                lifecycleScope.launch {
                    try { importDownloaded(f, json) } catch (e: Throwable) { toast(e.message ?: "ادغام انجام نشد.") }
                }
            }
            .setNegativeButton("فقط ذخیره", null)
            .showStyled()
    }

    private fun merge(f: LearningFile) {
        busy = true
        toast("در حال دانلود…")
        lifecycleScope.launch {
            try {
                importDownloaded(f, LearningCloud.download(f))
            } catch (e: Throwable) {
                toast(e.message ?: "ادغام انجام نشد.")
            } finally {
                busy = false
            }
        }
    }

    /** متن دانلودشدهٔ [f] را (با ثبت مبدأ، قابل‌بازگردانی) ادغام می‌کند و شمارندهٔ دانلود را می‌زند. */
    private suspend fun importDownloaded(f: LearningFile, json: String) {
        val label = "از @${f.ownerHandle} • ${LearningExchange.scopeLabel(f.scope)} • نسخهٔ ${f.version}"
        val r = LearningExchange.importJson(this, json, label, f.scope)
        toast(
            if (r.total == 0) "چیز تازه‌ای در این فایل نبود."
            else "اضافه شد: ${r.translations} ترجمه، ${r.glyphs} نمونه شکل نشانه."
        )
        LearningDownloads.countOnce(this, f)
    }

    // ───────────────────────── ادغام از فایل دانلودشده روی گوشی ─────────────────────────

    private fun confirmLocalImport(uri: android.net.Uri) {
        AlertDialog.Builder(this)
            .setTitle("ادغام فایل از گوشی")
            .setMessage(
                "ترجمه‌ها و شکل نشانه‌های این فایل با یادگیری شما ادغام می‌شود. اصلاح‌های دستیِ شما تغییر نمی‌کند و " +
                    "هر ادغام از «ادغام‌های من» قابل بازگردانی است. فقط فایل افراد مطمئن را بگیرید."
            )
            .setPositiveButton("ادغام کن") { _, _ -> importLocal(uri) }
            .setNegativeButton("انصراف", null)
            .showStyled()
    }

    private fun importLocal(uri: android.net.Uri) {
        lifecycleScope.launch {
            val result = withContext<Result<LearningExchange.ImportResult>>(Dispatchers.IO) {
                try {
                    val bytes = contentResolver.openInputStream(uri)?.use { it.readUpTo(LearningExchange.MAX_BYTES + 1) }
                        ?: throw IllegalArgumentException("فایل باز نشد.")
                    if (bytes.size > LearningExchange.MAX_BYTES) {
                        throw IllegalArgumentException("فایل بزرگ‌تر از ${LearningExchange.MAX_BYTES / (1024 * 1024)} مگابایت است.")
                    }
                    Result.success(
                        LearningExchange.importJson(this@LearningBrowseActivity, String(bytes, Charsets.UTF_8), "فایل دانلودشده روی گوشی")
                    )
                } catch (e: IllegalArgumentException) {
                    Result.failure(e)
                } catch (e: Throwable) {
                    Result.failure(IllegalArgumentException("فایل خوانده نشد."))
                }
            }
            result.onSuccess { r ->
                toast(
                    if (r.total == 0) "چیز تازه‌ای در این فایل نبود."
                    else "اضافه شد: ${r.translations} ترجمه، ${r.ocrFixes} اصلاح متن، ${r.glyphs} نمونه شکل نشانه."
                )
            }.onFailure { toast(it.message ?: "ادغام انجام نشد.") }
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
        android.widget.Toast.makeText(act, "هنوز ادغامی انجام نداده‌اید.", android.widget.Toast.LENGTH_LONG).show()
        return
    }
    val fmt = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US)
    val items = list.map {
        "${it.label}\n${fmt.format(Date(it.at))} • ${it.translations} ترجمه" +
            (if (it.ocrFixes > 0) " • ${it.ocrFixes} اصلاح متن" else "") +
            (if (it.glyphs > 0) " • ${it.glyphs} شکل نشانه" else "")
    }.toTypedArray()
    AlertDialog.Builder(act)
        .setTitle("ادغام‌های من (برای بازگردانی بزنید)")
        .setItems(items) { _, i ->
            val b = list[i]
            AlertDialog.Builder(act)
                .setTitle("بازگردانی ادغام")
                .setMessage("همهٔ چیزهایی که این ادغام اضافه کرده بود برداشته می‌شود. مواردی که بعداً خودتان اصلاح کرده‌اید می‌ماند.")
                .setPositiveButton("بازگردان") { _, _ ->
                    val r = LearningExchange.rollback(act, b.id)
                    android.widget.Toast.makeText(
                        act, "برگردانده شد: ${r.translations} ترجمه، ${r.glyphs} نمونه شکل نشانه.", android.widget.Toast.LENGTH_LONG
                    ).show()
                }
                .setNegativeButton("انصراف", null)
                .showStyled()
        }
        .setNegativeButton("بستن", null)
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
