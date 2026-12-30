package com.example.persianfontkeyboard.translate

import android.os.Bundle
import android.provider.OpenableColumns
import android.text.InputType
import android.net.Uri
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.dictionary.AppFeatures
import com.example.persianfontkeyboard.dictionary.AuthRepository
import com.example.persianfontkeyboard.dictionary.BaseDictActivity
import com.example.persianfontkeyboard.showStyled
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.Locale
import kotlin.coroutines.resume

/**
 * «بسته‌ها و فایل‌های زبان» در موتور ترجمه:
 *  • افزودن فایل از گوشی (TSV، CSV، JSON، TMX، PO، properties، strings.xml؛ دو فایل زبان با کلید یکسان هم ادغام می‌شود)
 *  • مرور و دانلود فایل از GitHub و Hugging Face (با نوار پیشرفت، سرعت و قابلیت ادامه)
 *  • روشن/خاموش و حذف بسته‌ها
 * بسته‌ها را موتور «بسته‌های ترجمهٔ من» به‌صورت آفلاین به کار می‌برد.
 */
class TranslatePacksActivity : BaseDictActivity() {

    private lateinit var listBox: LinearLayout
    private lateinit var noticeBox: LinearLayout
    private var allowed = true
    private var job: Job? = null
    private val uiPrefs by lazy { getSharedPreferences("translate_packs_ui", MODE_PRIVATE) }

    override fun screenTitle(): String = AppLang.t("بسته‌ها و فایل‌های زبان", "Packs and language files")

    private val pick = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (!uris.isNullOrEmpty()) importUris(uris)
    }

    private class Pending(
        val name: String,
        val items: List<Pair<String, String>>,
        val from: String?,
        val to: String?,
        val source: String,
        /** نشانی‌های دانلود (هر کدام یک خط)؛ خالی = قابل‌به‌روزرسانی نیست. */
        val origin: String = "",
        /** فایل بزرگ جدول‌مانند که خط‌به‌خط خوانده می‌شود (در این حالت [items] خالی است). */
        val stream: PackParsed.Stream? = null,
        /** دو فایل بزرگ «هر خط یک جمله» که خط‌به‌خط جفت می‌شوند. */
        val aligned: Pair<File, File>? = null,
        /** فایل‌هایی که تا پایان افزودن باید بمانند. */
        val keep: List<File> = emptyList(),
        val preview: List<Pair<String, String>> = items.take(3)
    )

    // ───────────────────────── صفحه ─────────────────────────

    private fun header(t: String): TextView = label(t, 15f, bold = true).apply { setTextColor(color(R.attr.appAccent)) }

    private fun note(t: String): TextView = label(t, 11.5f, secondary = true)

    private fun sw(text: String, on: Boolean, change: (Boolean) -> Unit): SwitchCompat = SwitchCompat(this).apply {
        this.text = text
        textSize = 12.5f
        setTextColor(textColor())
        isChecked = on
        setOnCheckedChangeListener { _, v -> change(v) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        addBarAction(AppLang.t("راهنما", "Help")) { showHelp() }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(24))
        }
        val scroll = ScrollView(this)
        scroll.addView(content, -1, -2)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        noticeBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(noticeBox, lp())

        content.addView(
            note(
                AppLang.t(
                    "فایل زبان یا دیکشنری خودتان را اضافه کنید یا از پروژه‌های دیگر (GitHub / Hugging Face) بگیرید. موتور «بسته‌های ترجمهٔ من» از آنها کاملاً آفلاین ترجمه می‌دهد (جمله یا واژهٔ دقیق).",
                    "Add your own language file or dictionary, or fetch one from other projects (GitHub / Hugging Face). The “My translation packs” engine translates from them fully offline (exact sentence or word)."
                )
            )
        )

        val c = card()
        c.addView(button(AppLang.t("📂 افزودن فایل از گوشی (یک یا دو فایل)", "📂 Add a file from the phone (one or two files)"), filled = true) {
            if (gate()) pick.launch(arrayOf("*/*"))
        })
        c.addView(button(AppLang.t("📚 افزودن گروهی (تا ۱۰۰ فایل مبدأ و ۱۰۰ فایل مقصد، با ادغام هم‌فرمت‌ها)", "📚 Add in bulk (up to 100 source and 100 target files, with same-format merging)"), filled = true) {
            if (gate()) startActivity(android.content.Intent(this, TranslatePackBatchActivity::class.java))
        }, lp(4))
        c.addView(button(AppLang.t("⭐ مخزن‌های پیشنهادی و جستجو (GitHub / Hugging Face)", "⭐ Suggested repositories and search (GitHub / Hugging Face)"), filled = true) {
            if (gate()) showRepoHub()
        }, lp(4))
        c.addView(button(AppLang.t("🌐 دانلود از GitHub / Hugging Face", "🌐 Download from GitHub / Hugging Face"), filled = false) {
            if (gate()) showWebDialog()
        }, lp(4))
        c.addView(button(AppLang.t("⚙ تنظیمات منبع‌ها (آینهٔ Hugging Face، توکن‌ها)", "⚙ Source settings (Hugging Face mirror, tokens)"), filled = false) {
            showSourceSettings()
        }, lp(4))
        c.addView(button(AppLang.t("🧹 پاک کردن فایل‌های موقت دانلود", "🧹 Clear temporary download files"), filled = false) {
            TranslateSources.clearCache(this)
            toast(AppLang.t("پاک شد.", "Cleared."))
        }, lp(4))
        content.addView(c, lp(10))

        val opts = card()
        opts.addView(sw(AppLang.t("🧼 پاک‌سازی خودکار هنگام افزودن", "🧼 Clean automatically when adding"), TranslatePacks.cleanEnabled(this)) { TranslatePacks.setClean(this, it) })
        opts.addView(
            note(
                AppLang.t(
                    "تگ‌های HTML برداشته می‌شود و جفت‌های خالی، ترجمه‌نشده (دو طرف یکسان)، فقط‌عدد و ناهم‌تراز (یک طرف چند برابر دیگری) حذف می‌شوند. تکراری‌ها همیشه حذف می‌شوند.",
                    "HTML tags are stripped and empty, untranslated (both sides equal), numbers-only and misaligned (one side many times longer) pairs are dropped. Duplicates are always dropped."
                )
            ), lp(2)
        )
        opts.addView(sw(AppLang.t("🎯 ترجمهٔ تقریبی وقتی جملهٔ دقیق نبود", "🎯 Approximate translation when no exact match"), TranslatePacks.fuzzyEnabled(this)) { TranslatePacks.setFuzzy(this, it) }, lp(10))
        opts.addView(
            note(
                AppLang.t(
                    "اگر جملهٔ دقیق پیدا نشود نزدیک‌ترین جملهٔ ثبت‌شده (شباهت واژگانی بالا) یا ترجمهٔ واژه‌به‌واژه (فقط اگر معادل همهٔ واژه‌ها ثبت باشد) داده می‌شود. کمی کندتر است و پیش از موتورهای بعدی در زنجیره جواب می‌دهد، پس پیش‌فرض خاموش است.",
                    "If there is no exact match, the closest stored sentence (high word overlap) or a word-by-word translation (only when every word has an entry) is returned. It is a bit slower and answers before the later engines in the chain, so it is off by default."
                )
            ), lp(2)
        )
        content.addView(opts, lp(10))

        content.addView(header(AppLang.t("📦 بسته‌های نصب‌شده", "📦 Installed packs")), lp(16))
        listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(listBox, lp(6))
        refreshList()

        val unfinished = loadQueue()
        if (unfinished.isNotEmpty()) {
            AlertDialog.Builder(this)
                .setTitle(AppLang.t("دانلود نیمه‌کاره", "Unfinished download"))
                .setMessage(
                    AppLang.t(
                        "دانلود ${unfinished.size} فایل نیمه‌کاره مانده بود. ادامه بدهم؟ (از همان‌جا که قطع شده ادامه می‌یابد)",
                        "A download of ${unfinished.size} files was left unfinished. Continue it? (It resumes from where it stopped.)"
                    )
                )
                .setPositiveButton(AppLang.t("ادامه", "Continue")) { _, _ -> if (gate()) downloadAndImport(unfinished, 0L) }
                .setNegativeButton(AppLang.t("حذف از صف", "Drop it")) { _, _ ->
                    clearQueue()
                    TranslateSources.clearCache(this)
                }
                .setNeutralButton(AppLang.t("بعداً", "Later"), null)
                .showStyled()
        }

        lifecycleScope.launch {
            val st = try { AppFeatures.state(force = true) } catch (_: Throwable) { null }
            val admin = try { AuthRepository.isAdmin() } catch (_: Throwable) { false }
            allowed = st?.packs != false || admin
            if (!allowed) {
                noticeBox.addView(
                    label(
                        AppLang.t(
                            "⛔ ادمین اصلی افزودن و دانلود بسته را موقتاً برای همه بسته است. بسته‌های نصب‌شده همچنان کار می‌کنند.",
                            "⛔ The main admin has temporarily turned off adding and downloading packs for everyone. Installed packs keep working."
                        ), 12.5f, bold = true
                    ), lp(4)
                )
            }
            // فایل‌هایی که از «وارد کردن هر فایل» فرستاده شده‌اند (فقط بار اول، نه پس از چرخش صفحه)
            val clip = intent?.clipData
            if (savedInstanceState == null && intent?.action == SmartImport.ACTION_IMPORT && clip != null) {
                importUris((0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri })
            }
        }
    }

    override fun onDestroy() {
        job?.cancel()
        super.onDestroy()
    }

    override fun onRestart() {
        super.onRestart()
        // برگشت از «افزودن گروهی»: فهرست بسته‌ها تازه شود
        refreshList()
    }

    private fun gate(): Boolean {
        if (!allowed) toast(AppLang.t("ادمین اصلی این بخش را موقتاً بسته است.", "The main admin has turned this off for now."))
        return allowed
    }

    private fun message(title: String, msg: String) {
        AlertDialog.Builder(this).setTitle(title).setMessage(msg).setPositiveButton(AppLang.t("باشه", "OK"), null).showStyled()
    }

    private fun busyDialog(text: String, onCancel: (() -> Unit)? = null): Pair<AlertDialog, TextView> {
        val msg = label(text, 13f).apply { setPadding(dp(18), dp(14), dp(18), dp(6)) }
        val b = AlertDialog.Builder(this).setView(msg).setCancelable(false)
        if (onCancel != null) b.setNegativeButton(AppLang.t("لغو", "Cancel")) { _, _ -> onCancel() }
        val d = b.create()
        d.showStyled()
        return d to msg
    }

    // ───────────────────────── فهرست بسته‌ها ─────────────────────────

    private fun refreshList() {
        lifecycleScope.launch {
            val packs = try { withContext(Dispatchers.IO) { TranslatePacks.list(this@TranslatePacksActivity) } } catch (_: Throwable) { emptyList() }
            listBox.removeAllViews()
            if (packs.isEmpty()) listBox.addView(note(AppLang.t("هنوز بسته‌ای اضافه نشده است.", "No pack has been added yet.")))
            for (p in packs) listBox.addView(packCard(p), lp(8))
        }
    }

    private fun packCard(p: TPack): LinearLayout {
        val c = card()
        c.addView(sw(p.name, p.enabled) { on ->
            lifecycleScope.launch(Dispatchers.IO) { TranslatePacks.setEnabled(this@TranslatePacksActivity, p.id, on) }
        })
        c.addView(
            note(
                TranslateLangs.nameOf(p.from) + (if (p.both) " ⇄ " else " → ") + TranslateLangs.nameOf(p.to) +
                    "  ·  " + p.count + " " + AppLang.t("جفت", "pairs") +
                    (if (p.bytes > 0) "  ·  " + fmtBytes(p.bytes) else "")
            ), lp(2)
        )
        if (p.source.isNotBlank()) c.addView(note(p.source.take(100)), lp(2))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(button(AppLang.t("🔍 نمونه", "🔍 Sample"), filled = false) { showSample(p) }, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(button(AppLang.t("🗑 حذف", "🗑 Delete"), filled = false) {
            AlertDialog.Builder(this)
                .setMessage(AppLang.t("بستهٔ «${p.name}» حذف شود؟", "Delete the pack “${p.name}”?"))
                .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ ->
                    lifecycleScope.launch {
                        withContext(Dispatchers.IO) { TranslatePacks.delete(this@TranslatePacksActivity, p.id) }
                        refreshList()
                    }
                }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                .showStyled()
        }, LinearLayout.LayoutParams(0, -2, 1f))
        c.addView(row, lp(4))
        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row2.addView(button(AppLang.t("✏ تغییر نام", "✏ Rename"), filled = false) { renamePack(p) }, LinearLayout.LayoutParams(0, -2, 1f))
        if (p.origin.isNotBlank()) {
            row2.addView(button(AppLang.t("🔄 به‌روزرسانی", "🔄 Update"), filled = false) { if (gate()) updatePack(p) }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        c.addView(row2, lp(2))
        return c
    }

    private fun renamePack(p: TPack) {
        ask(AppLang.t("نام تازهٔ بسته", "New pack name"), p.name, p.name, false) { v ->
            val nn = v.trim()
            if (nn.isNotBlank()) lifecycleScope.launch {
                withContext(Dispatchers.IO) { TranslatePacks.rename(this@TranslatePacksActivity, p.id, nn.take(80)) }
                refreshList()
            }
        }
    }

    /** فایل‌ها را دوباره از همان نشانی‌ها می‌گیرد؛ اگر درست خوانده شد جای بستهٔ قدیمی می‌نشیند (نامش و زبان‌هایش حفظ می‌شود). */
    private fun updatePack(p: TPack) {
        val urls = p.origin.split('\n').filter { it.startsWith("https://") }
        if (urls.isEmpty()) {
            toast(AppLang.t("نشانی منبع این بسته ثبت نشده.", "This pack has no recorded source address."))
            return
        }
        replacing = p
        downloadAndImport(urls.map { u -> u to (u.substringBefore('?').substringAfterLast('/').ifBlank { "file" }) }, 0L)
    }

    private fun showSample(p: TPack) {
        lifecycleScope.launch {
            val s = withContext(Dispatchers.IO) { TranslatePacks.sample(this@TranslatePacksActivity, p.id, 10) }
            message(p.name, if (s.isEmpty()) AppLang.t("خالی", "Empty") else s.joinToString("\n\n") { it.first + "\n⇣ " + it.second })
        }
    }

    // ───────────────────────── افزودن از گوشی ─────────────────────────

    private fun displayName(uri: Uri): String {
        try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0)?.let { if (it.isNotBlank()) return it }
            }
        } catch (_: Throwable) { }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "file"
    }

    private fun importUris(uris: List<Uri>) {
        if (!gate()) return
        lifecycleScope.launch {
            val files = ArrayList<Pair<File, String>>()
            try {
                withContext(Dispatchers.IO) {
                    for ((i, u) in uris.withIndex()) {
                        val name = displayName(u)
                        val f = File(TranslateSources.cacheDir(this@TranslatePacksActivity), "imp_${i}_" + name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(60))
                        var total = 0L
                        val ins = contentResolver.openInputStream(u) ?: throw IOException(name)
                        ins.use { input ->
                            f.outputStream().use { out ->
                                val buf = ByteArray(64 * 1024)
                                while (true) {
                                    val n = input.read(buf)
                                    if (n < 0) break
                                    total += n
                                    if (total > PackParser.MAX_STREAM_BYTES) throw IOException(AppLang.t("$name بیش از ۶۰۰ مگابایت است.", "$name is larger than 600 MB."))
                                    out.write(buf, 0, n)
                                }
                            }
                        }
                        files.add(f to name)
                    }
                }
            } catch (e: Throwable) {
                files.forEach { it.first.delete() }
                message(AppLang.t("خواندن فایل ناموفق بود", "Couldn't read the file"), e.message ?: e.javaClass.simpleName)
                return@launch
            }
            handleFiles(files, AppLang.t("فایل از گوشی: ", "Phone file: ") + files.joinToString(", ") { it.second })
        }
    }

    // ───────────────────────── پردازش فایل‌ها ─────────────────────────

    private fun handleFiles(files: List<Pair<File, String>>, source: String, urls: Map<String, String> = emptyMap()) {
        lifecycleScope.launch {
            val (dlg, msg) = busyDialog(AppLang.t("در حال خواندن فایل‌ها…", "Reading the files…"))
            val app = this@TranslatePacksActivity
            val urlMap = HashMap<String, String>(urls)
            val errors = ArrayList<String>()
            val notes = ArrayList<String>()

            // ۱) باز کردن آرشیوهای zip و gz (هر فایل داخلشان مثل یک فایل جدا حساب می‌شود)
            val ready = ArrayList<Pair<File, String>>()
            for ((f, n) in files) {
                if (!PackArchive.isArchive(n)) { ready.add(f to n); continue }
                msg.text = AppLang.t("در حال باز کردن ", "Opening ") + n
                try {
                    val ex = withContext(Dispatchers.IO) {
                        PackArchive.expand(f, n, TranslateSources.cacheDir(app), { PackParser.ext(it) in PackParser.EXTENSIONS }, PackParser.MAX_STREAM_BYTES)
                    }
                    for ((ef, en) in ex.files) {
                        ready.add(ef to en)
                        urls[n]?.let { urlMap[en] = it }
                    }
                    for (sk in ex.skipped) notes.add("$n ← $sk")
                    if (ex.files.isEmpty()) errors.add("$n: " + AppLang.t("فایل قابل‌استفاده‌ای داخلش نبود.", "No usable file inside."))
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Throwable) {
                    errors.add("$n: " + (e.message ?: e.javaClass.simpleName))
                }
                f.delete()
            }

            // ۲) خواندن؛ فایل‌های بزرگ فقط «برنامهٔ جریانی» می‌شوند و فایلشان می‌ماند
            val parsed = ArrayList<Pair<String, PackParsed>>()
            for ((f, n) in ready) {
                msg.text = AppLang.t("در حال خواندن ", "Reading ") + n
                try {
                    val r = withContext(Dispatchers.IO) { PackParser.parseOrStream(f, n) }
                    parsed.add(n to r)
                    if (r !is PackParsed.Stream && r !is PackParsed.Lines) f.delete()
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Throwable) {
                    f.delete()
                    errors.add("$n: " + (e.message ?: e.javaClass.simpleName))
                }
            }
            dlg.dismiss()
            if (errors.isNotEmpty()) message(AppLang.t("مشکل در خواندن", "Problem reading"), errors.joinToString("\n\n"))
            if (notes.isNotEmpty()) message(AppLang.t("چند فایل از آرشیو رد شد", "Some archive entries were skipped"), notes.joinToString("\n"))

            fun originOf(vararg names: String): String {
                val u = names.mapNotNull { urlMap[it] }
                return if (u.size == names.size) u.joinToString("\n") else ""
            }

            val queue = ArrayList<Pending>()
            for ((n, p) in parsed) {
                when (p) {
                    is PackParsed.Pairs -> {
                        if (p.items.isEmpty()) {
                            message(AppLang.t("خالی", "Empty"), AppLang.t("در «$n» جفت معتبری پیدا نشد.", "No valid pair was found in “$n”."))
                        } else {
                            val (f, t) = PackLang.detectPair(p.items, p.from, p.to)
                            queue.add(Pending(n.substringBeforeLast('.'), p.items, f, t, source, originOf(n)))
                        }
                    }
                    is PackParsed.Stream -> {
                        val (f, t) = PackLang.detectPair(p.sample, p.from, p.to)
                        queue.add(Pending(n.substringBeforeLast('.'), emptyList(), f, t, source, originOf(n), stream = p, keep = listOf(p.file), preview = p.sample.take(3)))
                    }
                    else -> Unit
                }
            }

            // فایل‌های بزرگِ «هر خط یک جمله»: باید دقیقاً دو فایل (مبدأ و مقصد) باشند
            val lines = parsed.filter { it.second is PackParsed.Lines }.map { it.first to (it.second as PackParsed.Lines) }
            if (lines.size == 2) {
                val head = withContext(Dispatchers.IO) {
                    val ha = PackStream.headLines(lines[0].second.file, 200)
                    val hb = PackStream.headLines(lines[1].second.file, 200)
                    Triple(
                        lines[0].second.lang ?: PackLang.detectColumn(ha),
                        lines[1].second.lang ?: PackLang.detectColumn(hb),
                        ha.zip(hb).take(3)
                    )
                }
                val (la, lb, pv) = head
                val swap = lb == "en" && la != "en"
                val (n1, f1) = if (swap) lines[1] else lines[0]
                val (n2, f2) = if (swap) lines[0] else lines[1]
                val l1 = if (swap) lb else la
                val l2 = if (swap) la else lb
                val (d1, d2) = if (l1 != null && l1 == l2) (null to null) else (l1 to l2)
                val pv2 = if (swap) pv.map { it.second to it.first } else pv
                queue.add(
                    Pending(
                        n1.substringBeforeLast('.') + " + " + n2.substringBeforeLast('.'), emptyList(), d1, d2, source, originOf(n1, n2),
                        aligned = f1.file to f2.file, keep = listOf(f1.file, f2.file), preview = pv2
                    )
                )
            } else if (lines.isNotEmpty()) {
                lines.forEach { it.second.file.delete() }
                message(
                    AppLang.t("فایل‌های متنیِ بزرگ", "Large text files"),
                    if (lines.size == 1) AppLang.t(
                        "«${lines[0].first}» به شکل «هر خط یک جمله» است و برای جفت‌شدن فایل زبان مقابلش را هم لازم دارد؛ هر دو فایل را با هم انتخاب کنید.",
                        "“${lines[0].first}” is “one sentence per line” and needs its counterpart file too; pick both files together."
                    ) else AppLang.t(
                        "برای فایل‌های بزرگِ «هر خط یک جمله» هر بار دقیقاً دو فایل (مبدأ و مقصد) انتخاب کنید.",
                        "For large “one sentence per line” files, pick exactly two files (source and target) at a time."
                    )
                )
            }

            /** فایل‌هایی که هر کدام «واژه ← معنی» هستند: برای کامل بودنشان جفت لازم نیست (مثل A.json … Z.json یک واژه‌نامه). */
            fun offerDictionaries(dict: List<PackBatch.Named>, notes: String) {
                fun entriesOf(d: PackBatch.Named) = (d.parsed as PackParsed.Keys).map.entries.map { it.key to it.value }
                fun add(merge: Boolean) {
                    if (merge) {
                        val all = ArrayList<Pair<String, String>>()
                        for (d in dict) all.addAll(entriesOf(d))
                        val (f, t) = PackLang.detectPair(all, null, null)
                        queue.add(Pending(AppLang.t("دیکشنری (${dict.size} فایل)", "Dictionary (${dict.size} files)"), all, f, t, source))
                    } else {
                        for (d in dict) {
                            val all = entriesOf(d)
                            val (f, t) = PackLang.detectPair(all, null, null)
                            queue.add(Pending(d.name.substringBeforeLast('.'), all, f, t, source))
                        }
                    }
                    runQueue(queue, 0)
                }
                val names = dict.joinToString("، ") { it.name.take(30) }
                AlertDialog.Builder(this@TranslatePacksActivity)
                    .setTitle(AppLang.t("فایل‌های دیکشنری", "Dictionary files"))
                    .setMessage(
                        notes + AppLang.t(
                            "${dict.size} فایل پیدا شد ($names) که کلیدهایشان خودشان واژه یا جمله‌اند (مثل {\"hello\": \"سلام\"}). این فایل‌ها برای کامل‌بودن به فایل جفت نیاز ندارند. چطور اضافه شوند؟",
                            "${dict.size} files were found ($names) whose keys are words or sentences themselves (like {\"hello\": \"سلام\"}). Such files don't need a counterpart. How should they be added?"
                        )
                    )
                    .setPositiveButton(AppLang.t("همه در یک بسته", "All in one pack")) { _, _ -> add(true) }
                    .setNeutralButton(AppLang.t("هرکدام جدا", "One pack each")) { _, _ -> add(false) }
                    .setNegativeButton(AppLang.t("رد شود", "Skip")) { _, _ -> runQueue(queue, 0) }
                    .showStyled()
            }

            val keys = parsed.filter { it.second is PackParsed.Keys }.map { it.first to (it.second as PackParsed.Keys) }
            when {
                keys.size == 2 -> {
                    val (na, a) = keys[0]
                    val (nb, b) = keys[1]
                    val ga = PackText.guessLangs(na)
                    val gb = PackText.guessLangs(nb)
                    val la = a.lang ?: ga.firstOrNull() ?: PackLang.detectColumn(a.map.values.take(200).toList())
                    val lb = b.lang ?: gb.firstOrNull { it != la } ?: gb.firstOrNull() ?: PackLang.detectColumn(b.map.values.take(200).toList())
                    val merged = PackText.mergeKeys(a.map, b.map)
                    val dictPair = listOf(PackBatch.Named(na, a), PackBatch.Named(nb, b)).filter { PackBatch.looksLikeSourceText((it.parsed as PackParsed.Keys).map) }
                    if (merged.isEmpty() && dictPair.size == 2) {
                        offerDictionaries(dictPair, "")
                        return@launch
                    }
                    if (merged.isEmpty()) {
                        message(
                            AppLang.t("ادغام ناموفق", "Merge failed"),
                            AppLang.t("این دو فایل کلید مشترکِ دارای متن متفاوت ندارند. دو فایل باید کلیدهای یکسان داشته باشند (مثل en.json و fa.json).", "These two files share no key with differing text. Both files must use the same keys (like en.json and fa.json).")
                        )
                    } else {
                        queue.add(Pending(na.substringBeforeLast('.') + " + " + nb.substringBeforeLast('.'), merged, la, lb, source, originOf(na, nb)))
                    }
                    runQueue(queue, 0)
                }
                keys.size == 1 -> {
                    val (na, a) = keys[0]
                    AlertDialog.Builder(this@TranslatePacksActivity)
                        .setTitle(AppLang.t("فایل تک‌زبانه", "Single-language file"))
                        .setMessage(
                            AppLang.t(
                                "«$na» فقط یک زبان دارد (${a.map.size} مورد). یا فایل زبان مقابلش را هم انتخاب کنید (مثلاً en.json و fa.json با هم)، یا اگر کلیدها خودشان متن مبدأ هستند (مثل {\"hello\": \"سلام\"}) آن را دیکشنری حساب کنیم.",
                                "“$na” has only one language (${a.map.size} entries). Either pick its counterpart too (e.g. en.json and fa.json together), or, if the keys are the source text themselves (like {\"hello\": \"سلام\"}), treat it as a dictionary."
                            )
                        )
                        .setPositiveButton(AppLang.t("کلیدها = متن مبدأ", "Keys = source text")) { _, _ ->
                            queue.add(Pending(na.substringBeforeLast('.'), a.map.entries.map { it.key to it.value }, null, a.lang ?: PackText.guessLangs(na).firstOrNull() ?: PackLang.detectColumn(a.map.values.take(200).toList()), source, originOf(na)))
                            runQueue(queue, 0)
                        }
                        .setNegativeButton(AppLang.t("انصراف", "Cancel")) { _, _ -> runQueue(queue, 0) }
                        .showStyled()
                }
                keys.size > 2 -> {
                    // چند فایل تک‌زبانه: زبان هر فایل از نامش (en.json، fa.json …) یا از خود فایل حدس زده و جفت می‌شود
                    val auto = PackBatch.autoAssign(keys.map { (n, k) -> PackBatch.Named(n, k) })
                    for (b in auto.packs) queue.add(Pending(b.name, b.items, auto.from, auto.to, source))
                    val dictLike = auto.unassigned.filter { PackBatch.looksLikeSourceText((it.parsed as PackParsed.Keys).map) }
                    val unusable = auto.unassigned.filter { u -> dictLike.none { it === u } }
                    val notes = StringBuilder()
                    for (w in auto.warnings) notes.append("• ").append(PackBatch.warnText(w)).append('\n')
                    for (u in unusable) notes.append("• ").append(AppLang.t("شناخته نشد (نه نشانهٔ زبان در نام دارد، نه کلیدهایش واژه یا جمله‌اند): ", "Not recognized (no language tag in the name, and its keys aren't words or sentences): ")).append(u.name).append('\n')
                    if (dictLike.isNotEmpty()) {
                        offerDictionaries(dictLike, notes.toString())
                    } else {
                        if (notes.isNotEmpty() || queue.isEmpty()) {
                            message(
                                AppLang.t("نتیجهٔ جفت‌کردن", "Pairing result"),
                                if (notes.isNotEmpty()) notes.toString().trim()
                                else AppLang.t("چیزی از این فایل‌ها ساخته نشد. اگر هر فایل دو زبانه است (واژه ← معنی) باید کلید و مقدارش واژه باشد؛ اگر فایل هر زبان جداست، نام فایل‌ها باید نشانهٔ زبان داشته باشد (مثل en.json و fa.json).", "Nothing could be built from these files. If each file is bilingual (word → meaning), its keys and values must be words; if there is one file per language, file names should carry a language tag (like en.json and fa.json).")
                            )
                        }
                        runQueue(queue, 0)
                    }
                }
                else -> runQueue(queue, 0)
            }
        }
    }

    // ───────────────────────── صف افزودن ─────────────────────────

    /** به‌روزرسانیِ یک بسته: فایل‌های تازه جای بستهٔ قدیمی را می‌گیرند. */
    private var replacing: TPack? = null
    private var importJob: Job? = null

    private fun cleanup(queue: List<Pending>, from: Int = 0) {
        for (k in from until queue.size) queue[k].keep.forEach { it.delete() }
    }

    /** چند بسته: یک‌بار زبان‌ها را می‌پرسد (به‌جای یک پنجره برای هر فایل)؛ یک بسته: همان پنجرهٔ قبلی. */
    private fun runQueue(queue: List<Pending>, i: Int) {
        val rep = replacing
        if (rep != null && i == 0) {
            replacing = null
            updateTo(rep, queue)
            return
        }
        if (i == 0 && queue.size > 1) askBulk(queue) else runEach(queue, i)
    }

    private fun runEach(queue: List<Pending>, i: Int) {
        if (i >= queue.size) {
            refreshList()
            return
        }
        askMeta(queue[i]) { ok ->
            if (ok) runEach(queue, i + 1) else {
                cleanup(queue, i)
                refreshList()
            }
        }
    }

    private fun updateTo(rep: TPack, queue: List<Pending>) {
        if (queue.size != 1) {
            cleanup(queue)
            message(
                AppLang.t("به‌روزرسانی ممکن نشد", "Update not possible"),
                AppLang.t(
                    "ساختار فایل‌های منبع عوض شده است؛ بستهٔ قبلی دست‌نخورده ماند. بستهٔ تازه را جداگانه اضافه کنید.",
                    "The structure of the source files has changed; the old pack was left untouched. Add the new pack separately."
                )
            )
            return
        }
        doImport(queue[0], rep.name, rep.from, rep.to, rep.both, { refreshList() }, rep.id, rep.origin)
    }

    private fun askBulk(queue: List<Pending>) {
        val codes = TranslateLangs.targetCodes()
        val names = codes.map { TranslateLangs.nameOf(it) }
        val fromSp = spinner(names)
        val toSp = spinner(names)
        val defFrom = queue.firstNotNullOfOrNull { it.from }?.takeIf { it in codes } ?: "en"
        var defTo = queue.firstNotNullOfOrNull { it.to }?.takeIf { it in codes } ?: TranslateSettings.to(this)
        if (defTo == defFrom) defTo = if (defFrom == "fa") "en" else "fa"
        fromSp.setSelection(codes.indexOf(defFrom).coerceAtLeast(0))
        toSp.setSelection(codes.indexOf(defTo).coerceAtLeast(0))
        val both = sw(AppLang.t("در جهت برعکس هم استفاده شود", "Also use in the reverse direction"), true) { }
        val total = queue.sumOf { it.items.size }
        val big = queue.count { it.stream != null || it.aligned != null }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), 0)
            addView(
                note(
                    AppLang.t(
                        "${queue.size} بسته آماده است" + (if (total > 0) " (روی هم $total جفت)" else "") +
                            (if (big > 0) "؛ $big فایل بزرگ خط‌به‌خط خوانده می‌شود" else "") +
                            ". زبان‌ها برای همهٔ آنها یکی گذاشته می‌شود؛ نام هر بسته همان نام فایل است. بسته‌ای که از همین نشانی قبلاً افزوده شده باشد جایگزین می‌شود.",
                        "${queue.size} packs are ready" + (if (total > 0) " ($total pairs in all)" else "") +
                            (if (big > 0) "; $big large files are read line by line" else "") +
                            ". The same languages are used for all of them; each pack is named after its file. A pack already added from the same address is replaced."
                    )
                )
            )
            addView(label(AppLang.t("زبان مبدأ (ستون اول)", "Source language (first column)"), 11.5f, secondary = true), lp(8))
            addView(fromSp)
            addView(label(AppLang.t("زبان مقصد (ستون دوم)", "Target language (second column)"), 11.5f, secondary = true), lp(8))
            addView(toSp)
            addView(both, lp(8))
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("افزودن ${queue.size} بسته", "Add ${queue.size} packs"))
            .setView(ScrollView(this).apply { addView(box) })
            .setCancelable(false)
            .setPositiveButton(AppLang.t("افزودن همه", "Add all")) { _, _ ->
                val f = codes[fromSp.selectedItemPosition.coerceIn(0, codes.size - 1)]
                val t = codes[toSp.selectedItemPosition.coerceIn(0, codes.size - 1)]
                if (f == t) {
                    toast(AppLang.t("زبان مبدأ و مقصد نباید یکی باشند.", "Source and target must differ."))
                    askBulk(queue)
                } else importAll(queue, f, t, both.isChecked)
            }
            .setNeutralButton(AppLang.t("تنظیم جداگانه", "Set one by one")) { _, _ -> runEach(queue, 0) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel")) { _, _ ->
                cleanup(queue)
                refreshList()
            }
            .showStyled()
    }

    private fun importAll(queue: List<Pending>, from: String, to: String, both: Boolean) {
        importJob = lifecycleScope.launch {
            val (dlg, msg) = busyDialog(AppLang.t("در حال ساخت بسته‌ها…", "Building the packs…")) { importJob?.cancel() }
            var ok = 0
            var pairs = 0
            var replaced = 0
            val errors = ArrayList<String>()
            try {
                for ((i, p) in queue.withIndex()) {
                    val head = AppLang.t("ساخت بسته ${i + 1} از ${queue.size}: ", "Building pack ${i + 1} of ${queue.size}: ") + p.name
                    msg.text = head
                    try {
                        val dup = if (p.origin.isBlank()) null else withContext(Dispatchers.IO) { TranslatePacks.findByOrigin(this@TranslatePacksActivity, p.origin) }
                        pairs += withContext(Dispatchers.IO) {
                            importPending(p, p.name, from, to, both, true, p.origin, { c -> runOnUiThread { msg.text = "$head  ·  $c" } }, { importJob?.isActive == false })
                        }
                        if (dup != null) {
                            withContext(Dispatchers.IO) { TranslatePacks.delete(this@TranslatePacksActivity, dup.id) }
                            replaced++
                        }
                        ok++
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Throwable) {
                        errors.add(p.name + ": " + (e.message ?: e.javaClass.simpleName))
                    }
                }
            } catch (ce: CancellationException) {
                cleanup(queue)
                dlg.dismiss()
                refreshList()
                throw ce
            }
            dlg.dismiss()
            refreshList()
            val report = StringBuilder(AppLang.t("$ok بسته با $pairs جفت افزوده شد.", "$ok packs were added with $pairs pairs."))
            if (replaced > 0) report.append(' ').append(AppLang.t("$replaced بستهٔ تکراری جایگزین شد.", "$replaced duplicate packs were replaced."))
            if (errors.isNotEmpty()) report.append("\n\n").append(AppLang.t("خطاها:\n", "Errors:\n")).append(errors.joinToString("\n") { "• $it" })
            message(AppLang.t("نتیجه", "Result"), report.toString())
        }
    }

    private fun askMeta(p: Pending, done: (Boolean) -> Unit) {
        val codes = TranslateLangs.targetCodes()
        val names = codes.map { TranslateLangs.nameOf(it) }
        val nameBox = input(AppLang.t("نام بسته", "Pack name")).apply { setText(p.name.take(60)) }
        val fromSp = spinner(names)
        val toSp = spinner(names)
        val defFrom = p.from?.takeIf { it in codes } ?: "en"
        var defTo = p.to?.takeIf { it in codes } ?: TranslateSettings.to(this)
        if (defTo == defFrom) defTo = if (defFrom == "fa") "en" else "fa"
        fromSp.setSelection(codes.indexOf(defFrom).coerceAtLeast(0))
        toSp.setSelection(codes.indexOf(defTo).coerceAtLeast(0))
        val both = sw(AppLang.t("در جهت برعکس هم استفاده شود", "Also use in the reverse direction"), true) { }
        val preview = p.preview.joinToString("\n") { it.first.take(50) + "  →  " + it.second.take(50) }
        val st = p.stream
        val al = p.aligned
        val found = when {
            st != null -> AppLang.t("فایل بزرگ (${fmtBytes(st.file.length())}) خط‌به‌خط خوانده می‌شود.", "A large file (${fmtBytes(st.file.length())}) is read line by line.")
            al != null -> AppLang.t("دو فایل بزرگ (${fmtBytes(al.first.length() + al.second.length())}) خط‌به‌خط جفت می‌شوند.", "Two large files (${fmtBytes(al.first.length() + al.second.length())}) are paired line by line.")
            else -> AppLang.t("${p.items.size} جفت پیدا شد.", "${p.items.size} pairs found.")
        }
        val guessed = if (p.from != null || p.to != null) "  " + AppLang.t("زبان‌ها خودکار تشخیص داده شد؛ درستی‌شان را ببینید.", "The languages were detected automatically; please check them.") else ""
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), 0)
            addView(note(found + " " + AppLang.t("ستون اول (چپ) = زبان مبدأ، ستون دوم = زبان مقصد.", "First column (left) = source language, second = target language.") + guessed))
            addView(note(preview), lp(4))
            addView(nameBox, lp(8))
            addView(label(AppLang.t("زبان مبدأ (ستون اول)", "Source language (first column)"), 11.5f, secondary = true), lp(8))
            addView(fromSp)
            addView(label(AppLang.t("زبان مقصد (ستون دوم)", "Target language (second column)"), 11.5f, secondary = true), lp(8))
            addView(toSp)
            addView(both, lp(8))
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("افزودن بسته", "Add pack"))
            .setView(ScrollView(this).apply { addView(box) })
            .setCancelable(false)
            .setPositiveButton(AppLang.t("افزودن", "Add")) { _, _ ->
                val f = codes[fromSp.selectedItemPosition.coerceIn(0, codes.size - 1)]
                val t = codes[toSp.selectedItemPosition.coerceIn(0, codes.size - 1)]
                if (f == t) {
                    toast(AppLang.t("زبان مبدأ و مقصد نباید یکی باشند.", "Source and target must differ."))
                    askMeta(p, done)
                    return@setPositiveButton
                }
                doImport(p, nameBox.text.toString().trim().ifBlank { p.name }, f, t, both.isChecked, done)
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel")) { _, _ -> done(false) }
            .showStyled()
    }

    /** پرسش وقتی بسته‌ای از همین نشانی قبلاً افزوده شده: ۰ = جایگزین، ۱ = جداگانه اضافه، ۲ = انصراف. */
    private suspend fun askReplace(dup: TPack): Int = suspendCancellableCoroutine { c ->
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("این منبع قبلاً افزوده شده", "This source was already added"))
            .setMessage(
                AppLang.t(
                    "بستهٔ «${dup.name}» (${dup.count} جفت) از همین نشانی ساخته شده بود. جایگزین شود؟",
                    "The pack “${dup.name}” (${dup.count} pairs) was built from this same address. Replace it?"
                )
            )
            .setCancelable(false)
            .setPositiveButton(AppLang.t("جایگزین شود", "Replace")) { _, _ -> if (c.isActive) c.resume(0) }
            .setNeutralButton(AppLang.t("جداگانه اضافه شود", "Add separately")) { _, _ -> if (c.isActive) c.resume(1) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel")) { _, _ -> if (c.isActive) c.resume(2) }
            .showStyled()
    }

    /**
     * افزودنِ یک بستهٔ آماده (هر سه حالت: فهرست در حافظه، فایل بزرگ جدول‌مانند، دو فایل بزرگ هم‌خط). روی نخ پس‌زمینه صدا بزنید.
     * فایل‌های بزرگِ نگه‌داشته‌شده در پایان (موفق یا ناموفق) پاک می‌شوند.
     */
    private fun importPending(
        p: Pending, name: String, from: String, to: String, both: Boolean, autoReverse: Boolean,
        origin: String, onProgress: (Int) -> Unit, cancelled: () -> Boolean
    ): Int {
        val app = this
        val clean = TranslatePacks.cleanEnabled(app)
        val rev = autoReverse && p.from != null && p.to != null && p.from == to && p.to == from
        val pname = name.take(80).ifBlank { "pack" }
        val st = p.stream
        val al = p.aligned
        try {
            return when {
                st != null ->
                    TranslatePacks.importFeed(app, pname, from, to, both, p.source, origin, clean, PackParser.STREAM_MAX_ENTRIES, false, onProgress, cancelled) { emit ->
                        PackStream.delimited(st.file) { s, t -> if (rev) emit(t, s) else emit(s, t) }
                    }
                al != null ->
                    TranslatePacks.importFeed(app, pname, from, to, both, p.source, origin, clean, PackParser.STREAM_MAX_ENTRIES, false, onProgress, cancelled) { emit ->
                        PackStream.aligned(al.first, al.second) { s, t -> if (rev) emit(t, s) else emit(s, t) }
                    }
                else ->
                    TranslatePacks.importFeed(app, pname, from, to, both, p.source, origin, clean, PackParser.MAX_ENTRIES, true, onProgress, cancelled) { emit ->
                        for ((s, t) in p.items) if (!(if (rev) emit(t, s) else emit(s, t))) break
                    }
            }
        } finally {
            p.keep.forEach { it.delete() }
        }
    }

    private fun doImport(
        p: Pending, name: String, from: String, to: String, both: Boolean, done: (Boolean) -> Unit,
        replaceId: String? = null, origin: String = p.origin
    ) {
        importJob = lifecycleScope.launch {
            var replace = replaceId
            if (replace == null && origin.isNotBlank()) {
                val dup = withContext(Dispatchers.IO) { TranslatePacks.findByOrigin(this@TranslatePacksActivity, origin) }
                if (dup != null) {
                    when (askReplace(dup)) {
                        0 -> replace = dup.id
                        2 -> {
                            p.keep.forEach { it.delete() }
                            done(false)
                            return@launch
                        }
                    }
                }
            }
            val (dlg, msg) = busyDialog(AppLang.t("در حال ساخت بسته…", "Building the pack…")) { importJob?.cancel() }
            try {
                val n = withContext(Dispatchers.IO) {
                    importPending(p, name, from, to, both, false, origin, { c ->
                        runOnUiThread { msg.text = AppLang.t("در حال ساخت بسته… $c", "Building the pack… $c") }
                    }, { importJob?.isActive == false })
                }
                val rid = replace
                if (rid != null) withContext(Dispatchers.IO) { TranslatePacks.delete(this@TranslatePacksActivity, rid) }
                dlg.dismiss()
                toast(AppLang.t("بستهٔ «$name» با $n جفت افزوده شد.", "Pack “$name” was added with $n pairs."))
                done(true)
            } catch (ce: CancellationException) {
                dlg.dismiss()
                toast(AppLang.t("افزودن لغو شد.", "Adding was canceled."))
                done(false)
                throw ce
            } catch (e: Throwable) {
                dlg.dismiss()
                message(AppLang.t("افزودن ناموفق بود", "Adding failed"), e.message ?: e.javaClass.simpleName)
                done(false)
            }
        }
    }

    // ───────────────────────── GitHub / Hugging Face ─────────────────────────

    private fun showWebDialog() {
        val ui = getSharedPreferences("translate_packs_ui", MODE_PRIVATE)
        val url = input("https://github.com/user/repo").apply { setText(ui.getString("last_url", "") ?: "") }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), 0)
            addView(url)
            addView(
                note(
                    AppLang.t(
                        "نمونه‌ها:\n• https://github.com/کاربر/مخزن (یا پوشه / فایل)\n• https://huggingface.co/datasets/کاربر/مخزن\n• gh:کاربر/مخزن   hf:کاربر/مخزن   hfd:کاربر/دیتاست\n• هر لینک مستقیم https به یک فایل",
                        "Examples:\n• https://github.com/user/repo (or a folder / file)\n• https://huggingface.co/datasets/user/repo\n• gh:user/repo   hf:user/repo   hfd:user/dataset\n• any direct https link to a file"
                    )
                ), lp(8)
            )
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("دانلود فایل زبان", "Download a language file"))
            .setView(box)
            .setPositiveButton(AppLang.t("بررسی", "Check")) { _, _ ->
                val raw = url.text.toString().trim()
                ui.edit().putString("last_url", raw).apply()
                val t = try { TranslateSources.parse(this, raw) } catch (e: IOException) { toast(e.message ?: ""); return@setPositiveButton }
                if (t is TranslateSources.Target.File) downloadAndImport(listOf(t.url to t.name), 0L) else browse(t)
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    /** مخزن‌های پیشنهادی، جستجوی زندهٔ GitHub و Hugging Face، و مخزن‌های اخیر. هر مورد همان مرورگر فایل‌ها را باز می‌کند. */
    private fun showRepoHub() {
        val ui = getSharedPreferences("translate_packs_ui", MODE_PRIVATE)
        var dlg: AlertDialog? = null
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        fun openSpec(spec: String, title: String) {
            val t = try { TranslateSources.parse(this, spec) } catch (e: IOException) { toast(e.message ?: ""); return }
            val recent = (ui.getString("recent_repos", "") ?: "").split('\n').filter { it.isNotBlank() && !it.startsWith(spec + "|") }
            ui.edit().putString("recent_repos", (listOf("$spec|$title") + recent).take(8).joinToString("\n")).apply()
            dlg?.dismiss()
            if (t is TranslateSources.Target.File) downloadAndImport(listOf(t.url to t.name), 0L) else browse(t)
        }
        fun favs(): List<String> = (ui.getString("fav_repos", "") ?: "").split('\n').filter { it.contains('|') }
        fun isFav(spec: String) = favs().any { it.startsWith("$spec|") }
        fun favLabel(spec: String) = if (isFav(spec)) AppLang.t("★ حذف از علاقه‌مندی‌ها", "★ Remove favorite") else AppLang.t("☆ علاقه‌مندی", "☆ Favorite")
        fun toggleFav(spec: String, title: String) {
            val rest = favs().filter { !it.startsWith("$spec|") }
            val next = if (isFav(spec)) rest else listOf("$spec|$title") + rest
            ui.edit().putString("fav_repos", next.take(30).joinToString("\n")).apply()
        }
        fun repoCard(title: String, desc: String, extra: String, spec: String): LinearLayout {
            val c = card()
            c.addView(label(title, 13f, bold = true).apply { textDirection = android.view.View.TEXT_DIRECTION_LTR })
            if (desc.isNotBlank()) c.addView(note(desc), lp(2))
            if (extra.isNotBlank()) c.addView(note(extra), lp(2))
            val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            r.addView(button(AppLang.t("📂 دیدن فایل‌ها", "📂 View files"), filled = false) { openSpec(spec, title) }, lp(0, 1f))
            lateinit var fb: android.widget.Button
            fb = button(favLabel(spec), filled = false) {
                toggleFav(spec, title)
                fb.text = favLabel(spec)
            }
            r.addView(fb, lp(0, 1f))
            c.addView(r, lp(6))
            return c
        }

        outer.addView(
            note(
                AppLang.t(
                    "مخزن‌های پیشنهادی از جستجو در GitHub و Hugging Face انتخاب شده‌اند. فهرست فایل‌ها زنده خوانده می‌شود و فقط قالب‌هایی که برنامه می‌فهمد نشان داده می‌شود؛ می‌توانید چند فایل را با هم تیک بزنید، دانلود را با «لغو» قطع کنید (دفعهٔ بعد ادامه می‌یابد) و درصد، سرعت و زمان باقی‌مانده را ببینید.",
                    "The suggested repositories were picked by searching GitHub and Hugging Face. The file list is read live and only formats the app understands are shown; you can tick several files, stop a download with “Cancel” (it resumes next time) and see percent, speed and time left."
                )
            )
        )
        val favList = favs()
        if (favList.isNotEmpty()) {
            outer.addView(label(AppLang.t("💛 علاقه‌مندی‌های من", "💛 My favorites"), 13.5f, bold = true), lp(10))
            for (f in favList) outer.addView(repoCard(f.substringAfter('|'), "", "", f.substringBefore('|')), lp(6))
        }
        outer.addView(label(AppLang.t("⭐ پیشنهادی", "⭐ Suggested"), 13.5f, bold = true), lp(10))
        for (p in TranslateRepoSearch.PICKS) outer.addView(repoCard(AppLang.t(p.titleFa, p.titleEn), AppLang.t(p.whyFa, p.whyEn), "", p.spec), lp(6))

        outer.addView(label(AppLang.t("🔎 جستجو", "🔎 Search"), 13.5f, bold = true), lp(12))
        val q = input(AppLang.t("مثلاً english persian translation", "e.g. english persian translation"))
        outer.addView(q, lp(4))
        val status = note("")
        val results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun search(hf: Boolean) {
            val text = q.text.toString().trim()
            if (text.isEmpty()) { toast(AppLang.t("عبارت جستجو را بنویسید.", "Type a search phrase.")); return }
            results.removeAllViews()
            status.text = AppLang.t("در حال جستجو…", "Searching…")
            lifecycleScope.launch {
                val hits = try {
                    if (hf) TranslateRepoSearch.searchHf(this@TranslatePacksActivity, text) else TranslateRepoSearch.searchGithub(this@TranslatePacksActivity, text)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Throwable) {
                    status.text = AppLang.t("جستجو ناموفق بود: ", "Search failed: ") + (e.message ?: e.javaClass.simpleName)
                    return@launch
                }
                status.text = if (hits.isEmpty()) AppLang.t("چیزی پیدا نشد.", "Nothing found.")
                else AppLang.t("${hits.size} نتیجه (${if (hf) "پردانلودترین‌ها" else "پرستاره‌ترین‌ها"} اول)", "${hits.size} results (${if (hf) "most downloaded" else "most starred"} first)")
                for (h in hits) results.addView(repoCard(h.title, h.desc, h.stats, h.spec), lp(6))
            }
        }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(button("GitHub", filled = true) { search(false) }, lp(0, 1f))
        row.addView(button("Hugging Face", filled = true) { search(true) }, lp(0, 1f))
        outer.addView(row, lp(4))
        outer.addView(status, lp(4))
        outer.addView(results, lp(2))

        val recent = (ui.getString("recent_repos", "") ?: "").split('\n').filter { it.contains('|') }
        if (recent.isNotEmpty()) {
            outer.addView(label(AppLang.t("🕘 اخیر", "🕘 Recent"), 13.5f, bold = true), lp(12))
            for (r in recent) {
                val spec = r.substringBefore('|')
                outer.addView(repoCard(r.substringAfter('|'), "", "", spec), lp(6))
            }
        }
        outer.addView(
            note(AppLang.t("مخزن خصوصی دارید؟ توکن را در «تنظیمات منبع‌ها» بدهید؛ جستجو و فهرست از آن استفاده می‌کنند.", "Have a private repository? Add your token in “Source settings”; search and listing use it.")),
            lp(12)
        )
        outer.addView(button(AppLang.t("⚙ تنظیمات منبع‌ها", "⚙ Source settings"), filled = false) { dlg?.dismiss(); showSourceSettings() }, lp(4))

        dlg = AlertDialog.Builder(this)
            .setTitle(AppLang.t("مخزن‌ها", "Repositories"))
            .setView(ScrollView(this).apply { addView(outer) })
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .create()
        dlg.showStyled()
    }

    private fun browse(dir: TranslateSources.Target) {
        lifecycleScope.launch {
            val (loading, _) = busyDialog(AppLang.t("در حال دریافت فهرست…", "Fetching the list…"))
            val listing = try {
                TranslateSources.list(this@TranslatePacksActivity, dir)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Throwable) {
                loading.dismiss()
                message(AppLang.t("فهرست دریافت نشد", "Couldn't get the list"), e.message ?: e.javaClass.simpleName)
                return@launch
            }
            loading.dismiss()
            showListing(dir, listing)
        }
    }

    private fun fmtBytes(b: Long): String = when {
        b <= 0 -> "?"
        b < 1024 -> "$b B"
        b < 1024 * 1024 -> String.format(Locale.US, "%.0f KB", b / 1024.0)
        else -> String.format(Locale.US, "%.1f MB", b / 1048576.0)
    }

    private fun showListing(dir: TranslateSources.Target, l: TranslateSources.Listing) {
        val selected = LinkedHashMap<String, TranslateSources.Item>()
        val boxes = ArrayList<CheckBox>()
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        var dlg: AlertDialog? = null
        outer.addView(note(l.title))
        if (l.hiddenModels > 0) {
            outer.addView(
                note(
                    AppLang.t(
                        "${l.hiddenModels} فایل مدل عصبی (GGUF / ONNX / safetensors …) پنهان شد: این قالب‌ها در برنامه اجرا نمی‌شوند؛ برای مدل عصبی از موتور LibreTranslate یا «هوش مصنوعی شخصی» روی سرور خودتان استفاده کنید.",
                        "${l.hiddenModels} neural-model files (GGUF / ONNX / safetensors …) are hidden: the app can't run these formats; for a neural model use the LibreTranslate engine or “Personal AI” on your own server."
                    )
                ), lp(4)
            )
        }
        val dl = button(AppLang.t("⬇ دانلود و افزودن (۰)", "⬇ Download and add (0)"), filled = true) {
            if (selected.isEmpty()) {
                toast(AppLang.t("ابتدا فایلی را تیک بزنید.", "Tick a file first."))
                return@button
            }
            val list = selected.values.mapNotNull { it.url?.let { u -> u to it.name } }
            val size = selected.values.sumOf { it.size }
            dlg?.dismiss()
            downloadAndImport(list, size)
        }
        l.parent?.let { parent ->
            outer.addView(button(AppLang.t("⬆ پوشهٔ بالاتر", "⬆ Parent folder"), filled = false) {
                dlg?.dismiss()
                browse(parent)
            }, lp(6))
        }
        var bySize = false
        var filter = ""
        val rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun render() {
            rows.removeAllViews()
            boxes.clear()
            val q = filter.trim().lowercase(Locale.ROOT)
            var shown = l.items.filter { q.isEmpty() || it.name.lowercase(Locale.ROOT).contains(q) }
            if (bySize) shown = shown.sortedWith(compareByDescending<TranslateSources.Item> { it.dir }.thenByDescending { it.size })
            if (shown.isEmpty()) {
                rows.addView(
                    note(
                        if (l.items.isEmpty()) AppLang.t("در این پوشه فایل قابل‌استفاده‌ای نیست.", "There is no usable file in this folder.")
                        else AppLang.t("فایلی با این نام پیدا نشد.", "No file matches this name.")
                    ), lp(8)
                )
            }
            for (item in shown) {
                if (item.dir) {
                    val c = card()
                    c.addView(label("📁 " + item.name, 13.5f, bold = true))
                    c.setOnClickListener {
                        dlg?.dismiss()
                        browse(TranslateSources.child(dir, item))
                    }
                    rows.addView(c, lp(6))
                } else {
                    val cb = CheckBox(this).apply {
                        text = item.name + "  (" + fmtBytes(item.size) + ")"
                        textSize = 12.5f
                        setTextColor(textColor())
                        isChecked = selected.containsKey(item.path)
                        setOnCheckedChangeListener { _, on ->
                            if (on) selected[item.path] = item else selected.remove(item.path)
                            dl.text = AppLang.t("⬇ دانلود و افزودن (${selected.size})", "⬇ Download and add (${selected.size})")
                        }
                    }
                    boxes.add(cb)
                    rows.addView(cb, lp(4))
                }
            }
        }
        if (l.items.count { !it.dir } > 1) {
            val find = input(AppLang.t("🔎 جستجو در نام فایل‌ها", "🔎 Filter by file name"))
            find.addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(e: android.text.Editable?) {
                    filter = e?.toString() ?: ""
                    render()
                }
            })
            outer.addView(find, lp(6))
            val tools = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            fun sortLabel() = if (bySize) AppLang.t("↕ مرتب‌سازی: حجم", "↕ Sort: size") else AppLang.t("↕ مرتب‌سازی: نام", "↕ Sort: name")
            lateinit var sortBtn: android.widget.Button
            sortBtn = button(sortLabel(), filled = false) {
                bySize = !bySize
                sortBtn.text = sortLabel()
                render()
            }
            tools.addView(sortBtn, lp(0, 1f))
            tools.addView(button(AppLang.t("☑ تیک همهٔ نمایان‌ها", "☑ Tick all shown"), filled = false) {
                val tickAll = boxes.any { !it.isChecked }
                boxes.forEach { it.isChecked = tickAll }
            }, lp(0, 1f))
            outer.addView(tools, lp(4))
        } else if (l.items.any { !it.dir }) {
            outer.addView(button(AppLang.t("☑ تیک همهٔ فایل‌ها / برداشتن", "☑ Tick all files / untick"), filled = false) {
                val tickAll = boxes.any { !it.isChecked }
                boxes.forEach { it.isChecked = tickAll }
            }, lp(6))
        }
        render()
        outer.addView(rows, lp(4))
        outer.addView(note(AppLang.t("هر تعداد فایل را می‌شود با هم تیک زد. فایل‌های زبان (مثل en.json و fa.json) بر اساس نام خودکار جفت می‌شوند و فایل‌های zip و gz خودکار باز می‌شوند.", "You can tick any number of files. Language files (like en.json and fa.json) are paired by name automatically, and zip and gz files are opened automatically.")), lp(8))
        outer.addView(dl, lp(8))
        dlg = AlertDialog.Builder(this)
            .setTitle(AppLang.t("فایل‌ها", "Files"))
            .setView(ScrollView(this).apply { addView(outer) })
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .create()
        dlg.showStyled()
    }

    private fun saveQueue(list: List<Pair<String, String>>) {
        uiPrefs.edit().putString("dl_queue", list.joinToString("\n") { it.first + "\t" + it.second }).apply()
    }

    private fun clearQueue() {
        uiPrefs.edit().remove("dl_queue").apply()
    }

    private fun loadQueue(): List<Pair<String, String>> =
        (uiPrefs.getString("dl_queue", "") ?: "").split('\n').mapNotNull { r ->
            val a = r.split('\t')
            if (a.size == 2 && a[0].startsWith("https://") && a[1].isNotBlank()) a[0] to a[1] else null
        }

    /**
     * دانلود چند فایل با هم (تا ۳ تا همزمان). صف روی گوشی نگه داشته می‌شود؛ اگر برنامه بسته یا دانلود لغو شود،
     * دفعهٔ بعد پیشنهاد ادامه می‌دهد و هر فایل از همان‌جا که مانده ادامه می‌یابد.
     */
    private fun downloadAndImport(list: List<Pair<String, String>>, approxBytes: Long) {
        if (list.isEmpty()) return
        val start = {
            saveQueue(list)
            val app = this
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(18), dp(14), dp(18), dp(6))
            }
            val status = label(AppLang.t("در حال اتصال…", "Connecting…"), 13f)
            val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 1000
                isIndeterminate = true
            }
            val speed = note("")
            box.addView(status)
            box.addView(bar, lp(8))
            box.addView(speed, lp(4))
            val dlg = AlertDialog.Builder(this)
                .setTitle(AppLang.t("دانلود", "Download"))
                .setView(box)
                .setCancelable(false)
                .setNegativeButton(AppLang.t("لغو", "Cancel")) { _, _ -> job?.cancel() }
                .create()
            dlg.showStyled()
            job = lifecycleScope.launch {
                val n = list.size
                val doneB = LongArray(n)
                val totalB = LongArray(n) { -1L }
                val speedB = LongArray(n)
                val completed = BooleanArray(n)
                val results = arrayOfNulls<File>(n)
                val errs = arrayOfNulls<String>(n)
                var finished = 0
                fun refresh() {
                    runOnUiThread {
                        var frac = 0.0
                        for (i in 0 until n) frac += if (completed[i]) 1.0 else if (totalB[i] > 0) doneB[i].toDouble() / totalB[i] else 0.0
                        bar.isIndeterminate = false
                        bar.progress = (frac / n * 1000).toInt().coerceIn(0, 1000)
                        status.text = AppLang.t("پایان $finished از $n فایل", "Finished $finished of $n files")
                        val running = (0 until n).filter { !completed[it] && doneB[it] > 0 }
                        val sumD = running.sumOf { doneB[it] }
                        val sumT = running.sumOf { totalB[it].coerceAtLeast(0L) }
                        val bps = speedB.sum()
                        val eta = if (sumT > 0 && bps > 0) "  ·  " + AppLang.t("باقی‌مانده ", "left ") + ((sumT - sumD) / bps) + "s" else ""
                        speed.text = fmtBytes(sumD) + (if (sumT > 0) " / " + fmtBytes(sumT) else "") + "  ·  " + fmtBytes(bps) + "/s" + eta
                    }
                }
                try {
                    coroutineScope {
                        val sem = Semaphore(3)
                        for ((i, entry) in list.withIndex()) {
                            launch {
                                sem.withPermit {
                                    var attempt = 0
                                    // هر فایل تا دو بار امتحان می‌شود؛ خرابیِ یک فایل بقیه را متوقف نمی‌کند
                                    while (results[i] == null) {
                                        try {
                                            results[i] = TranslateSources.download(app, entry.first, entry.second) { d, t, b ->
                                                doneB[i] = d
                                                totalB[i] = t
                                                speedB[i] = b
                                                refresh()
                                            }
                                        } catch (ce: CancellationException) {
                                            throw ce
                                        } catch (e: Throwable) {
                                            if (++attempt >= 2) {
                                                errs[i] = entry.second + ": " + (e.message ?: e.javaClass.simpleName)
                                                break
                                            }
                                        }
                                    }
                                    completed[i] = true
                                    speedB[i] = 0L
                                    finished++
                                    refresh()
                                }
                            }
                        }
                    }
                } catch (ce: CancellationException) {
                    dlg.dismiss()
                    replacing = null
                    toast(AppLang.t("دانلود لغو شد؛ دفعهٔ بعد از همان‌جا ادامه می‌یابد.", "Download canceled; next time it resumes from where it stopped."))
                    throw ce
                } catch (e: Throwable) {
                    dlg.dismiss()
                    replacing = null
                    message(AppLang.t("دانلود ناموفق بود", "Download failed"), e.message ?: e.javaClass.simpleName)
                    return@launch
                }
                dlg.dismiss()
                clearQueue()
                val got = ArrayList<Pair<File, String>>()
                for (i in 0 until n) results[i]?.let { got.add(it to list[i].second) }
                val errors = errs.filterNotNull()
                if (got.isEmpty()) {
                    replacing = null
                    message(AppLang.t("دانلود ناموفق بود", "Download failed"), errors.joinToString("\n\n"))
                    return@launch
                }
                if (errors.isNotEmpty()) {
                    message(
                        AppLang.t("برخی فایل‌ها دانلود نشدند (${errors.size} از ${list.size})", "Some files weren't downloaded (${errors.size} of ${list.size})"),
                        errors.joinToString("\n\n")
                    )
                }
                val src = list.first().first.removePrefix("https://").take(80) + if (list.size > 1) " (+${list.size - 1})" else ""
                handleFiles(got, src, list.associate { it.second to it.first })
            }
        }
        if (approxBytes > 10L * 1024 * 1024 && TranslateSettings.wifiOnly(this) && !TranslateHttp.isUnmetered(this)) {
            AlertDialog.Builder(this)
                .setMessage(
                    AppLang.t(
                        "حجم دانلود حدود ${fmtBytes(approxBytes)} است و اکنون روی داده موبایل هستید (گزینهٔ «فقط Wi-Fi» روشن است). ادامه می‌دهید؟",
                        "The download is about ${fmtBytes(approxBytes)} and you're on mobile data (“Wi-Fi only” is on). Continue?"
                    )
                )
                .setPositiveButton(AppLang.t("ادامه", "Continue")) { _, _ -> start() }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                .showStyled()
        } else start()
    }

    // ───────────────────────── تنظیمات منبع‌ها ─────────────────────────

    private fun showSourceSettings() {
        val mask = { s: String -> if (s.isBlank()) AppLang.t("تنظیم نشده", "Not set") else "••••••••" }
        val items = arrayOf(
            AppLang.t("آدرس Hugging Face: ", "Hugging Face address: ") + TranslateSettings.hfEndpoint(this),
            AppLang.t("توکن Hugging Face (برای مخزن‌های خصوصی): ", "Hugging Face token (private repos): ") + mask(TranslateSettings.hfToken(this)),
            AppLang.t("توکن GitHub (سقف درخواست بالاتر): ", "GitHub token (higher rate limit): ") + mask(TranslateSettings.ghToken(this))
        )
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("تنظیمات منبع‌ها", "Source settings"))
            .setItems(items) { _, which ->
                when (which) {
                    0 -> ask(AppLang.t("آدرس پایهٔ Hugging Face (آینه)", "Hugging Face base address (mirror)"), TranslateSettings.HF_DEFAULT, TranslateSettings.hfEndpoint(this), false) {
                        TranslateSettings.setHfEndpoint(this, if (it == TranslateSettings.HF_DEFAULT) "" else it)
                    }
                    1 -> ask(AppLang.t("توکن Hugging Face", "Hugging Face token"), "hf_…", "", true) { TranslateSettings.setHfToken(this, it) }
                    else -> ask(AppLang.t("توکن GitHub", "GitHub token"), "ghp_…", "", true) { TranslateSettings.setGhToken(this, it) }
                }
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun ask(title: String, hint: String, cur: String, secret: Boolean, onOk: (String) -> Unit) {
        val box = input(hint).apply {
            setText(cur)
            if (secret) inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(LinearLayout(this).apply { setPadding(dp(16), dp(8), dp(16), 0); addView(box, LinearLayout.LayoutParams(-1, -2)) })
            .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                onOk(box.text.toString().trim())
                showSourceSettings()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun showHelp() {
        message(
            AppLang.t("راهنمای بسته‌های ترجمه", "Translation packs help"),
            AppLang.t(
                "• قالب‌ها: TSV / CSV / «الف = ب» (هر خط یک جفت)، JSON (آرایهٔ جفت‌ها یا شیء)، TMX، PO، properties و strings.xml اندروید.\n" +
                    "• فایل‌های زبان پروژه‌های دیگر (مثل en.json + fa.json یا values/strings.xml + values-fa/strings.xml) را با هم انتخاب کنید؛ بر اساس کلید یکسان جفت می‌شوند.\n" +
                    "• دانلود از GitHub و Hugging Face: لینک مخزن، پوشه یا فایل را بدهید؛ می‌توانید در پوشه‌ها بگردید و هر تعداد فایل را با هم بگیرید. اگر چند فایل زبان (مثل en.json، fa.json، en2.json، fa2.json …) انتخاب شود، بر اساس نام فایل خودکار جفت می‌شوند و زبان‌ها فقط یک‌بار پرسیده می‌شود.\n" +
                    "• فایل متنی «هر خط یک جمله» (مثل en.txt و fa.txt) هم با فایل زبان مقابل خط‌به‌خط جفت می‌شود؛ فایل‌های بزرگ (تا ۶۰۰ مگابایت) خط‌به‌خط خوانده می‌شوند و حافظه پر نمی‌شود.\n" +
                    "• فایل‌های zip و gz خودکار باز می‌شوند. زبان ستون‌ها از روی خط (فارسی، لاتین، سیریلیک …) حدس زده می‌شود؛ پیش از افزودن می‌توانید اصلاحش کنید.\n" +
                    "• دانلودِ چند فایل تا ۳ تا با هم انجام می‌شود و اگر قطع شود دفعهٔ بعد ادامه می‌یابد. بسته‌ای که از همین نشانی ساخته شده باشد دوباره اضافه نمی‌شود (جایگزین می‌شود) و با «به‌روزرسانی» تازه می‌شود.\n" +
                    "• اگر Hugging Face فیلتر است، در «تنظیمات منبع‌ها» آدرس یک آینه (mirror) بگذارید.\n" +
                    "• این بسته‌ها حافظهٔ ترجمه / دیکشنری‌اند (جملهٔ دقیق یا واژه)، نه مدل عصبی. مدل‌های GGUF/ONNX اجرا نمی‌شوند؛ برای آنها سرور LibreTranslate یا هوش مصنوعی شخصی را وصل کنید.\n" +
                    "• موتور «بسته‌های ترجمهٔ من» در ترتیب پیش‌فرض بعد از دیکشنری‌های برنامه و پیش از ML Kit می‌آید.",
                "• Formats: TSV / CSV / “a = b” (one pair per line), JSON (array of pairs or an object), TMX, PO, properties and Android strings.xml.\n" +
                    "• Pick language files of other projects together (like en.json + fa.json or values/strings.xml + values-fa/strings.xml); they pair up by identical keys.\n" +
                    "• Download from GitHub and Hugging Face: give a repo, folder or file link; you can browse folders and fetch any number of files at once. When several language files are chosen (like en.json, fa.json, en2.json, fa2.json …) they are paired automatically by file name and the languages are asked only once.\n" +
                    "• A “one sentence per line” text file (like en.txt and fa.txt) is paired line by line with its counterpart; large files (up to 600 MB) are read line by line so memory doesn't fill up.\n" +
                    "• zip and gz files are opened automatically. The language of each column is guessed from the script (Persian, Latin, Cyrillic …); you can correct it before adding.\n" +
                    "• Up to 3 files download at once and an interrupted download resumes next time. A pack built from the same address isn't added twice (it is replaced) and “Update” refreshes it.\n" +
                    "• If Hugging Face is filtered, set a mirror address in “Source settings”.\n" +
                    "• These packs are translation memory / dictionaries (exact sentence or word), not neural models. GGUF/ONNX models don't run here; for those connect a LibreTranslate server or a personal AI.\n" +
                    "• The “My translation packs” engine sits after the app dictionaries and before ML Kit in the default order."
            )
        )
    }
}
