package com.example.persianfontkeyboard.translate

import android.Manifest
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.result.contract.ActivityResultContracts
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.SpeechPacks
import com.example.persianfontkeyboard.dictionary.BaseDictActivity
import com.example.persianfontkeyboard.showStyled
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** دانلود و مدیریت زبان‌های tinytranslate از فهرست زندهٔ مخزن. */
class TinyTranslateActivity : BaseDictActivity() {

    private var catalog: TinyTranslatePacks.Catalog? = null
    private var query = ""
    private var wasBusy = false
    private lateinit var status: TextView
    private lateinit var cancelBtn: android.widget.Button
    private lateinit var options: LinearLayout
    private lateinit var list: LinearLayout

    private val picker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) importFiles(uris)
    }
    private val notifyPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun screenTitle(): String = AppLang.t("زبان‌های tinytranslate", "tinytranslate languages")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(24))
        }
        root.addView(ScrollView(this).apply { addView(content, -1, -2) }, LinearLayout.LayoutParams(-1, 0, 1f))

        status = label("", 11.5f, secondary = true)
        content.addView(status, lp())
        cancelBtn = button(AppLang.t("✖ توقف دانلود", "✖ Stop download"), filled = false) { TinyTranslatePacks.cancel() }
        content.addView(cancelBtn, lp(4))
        content.addView(button(AppLang.t("📦 دانلود یک‌جای جفت‌زبان", "📦 Download a language pair")) { pairDialog() }, lp(4))
        content.addView(button(AppLang.t("📂 وارد کردن هر فایل مدل یا ترجمه از گوشی", "📂 Import any model or translation file"), filled = false) {
            if (TinyTranslatePacks.busy) toast(AppLang.t("تا پایان دانلود صبر کنید.", "Wait for the download to finish."))
            else picker.launch(arrayOf("*/*"))
        }, lp(4))
        content.addView(label(AppLang.t("پشتیبانی: ttpack، مدل هوش مصنوعی (gguf، litertlm، ONNX فشرده)، مدل گفتار (tzf، Whisper، Vosk)، دیکشنری و حافظهٔ ترجمه (tmx، po، csv، json…) و zip/gz آن‌ها. برای tinytranslate فایل core و سه فایل هر زبان لازم است.", "Supported: ttpack, AI models (gguf, litertlm, zipped ONNX), speech models (tzf, Whisper, Vosk), dictionaries and translation memories (tmx, po, csv, json…) and their zip/gz. tinytranslate needs core plus three files per language."), 10.5f, secondary = true), lp(2))
        options = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(options, lp(4))
        content.addView(button(AppLang.t("🔄 به‌روزرسانی فهرست", "🔄 Refresh the list"), filled = false) { load(true) }, lp(4))
        content.addView(button(AppLang.t("🔗 مخزن (مجوز Apache-2.0)", "🔗 Repository (Apache-2.0)"), filled = false) {
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(TinyTranslatePacks.REPO_URL))) }
        }, lp(4))
        val search = input(AppLang.t("جستجوی زبان (نام یا کد)…", "Search a language (name or code)…"))
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString()?.trim().orEmpty()
                renderList()
            }
        })
        content.addView(search, lp(8))
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(list, lp(4))
        renderOptions()
        load(false)
    }

    override fun onStart() {
        super.onStart()
        TinyTranslatePacks.listener = { update() }
        update()
        if (!TinyTranslatePacks.busy) renderList()
    }

    override fun onStop() {
        TinyTranslatePacks.listener = null
        super.onStop()
    }

    private fun load(force: Boolean) {
        status.text = AppLang.t("در حال دریافت فهرست…", "Loading the list…")
        lifecycleScope.launch {
            catalog = withContext(Dispatchers.IO) { TinyTranslatePacks.catalog(applicationContext, force) }
            update()
            renderList()
        }
    }

    private fun update() {
        val busy = TinyTranslatePacks.busy
        cancelBtn.visibility = if (busy) android.view.View.VISIBLE else android.view.View.GONE
        val pr = TinyTranslatePacks.progress
        status.text = when {
            pr != null -> AppLang.t("در حال دانلود", "Downloading") + " ${pr.name} (${pr.index}/${pr.count}) · " +
                SpeechPacks.sizeLabel(pr.done) + (if (pr.total > 0) " / " + SpeechPacks.sizeLabel(pr.total) else "")
            busy -> AppLang.t("در حال آماده‌سازی…", "Preparing…")
            else -> buildString {
                TinyTranslatePacks.lastError?.let { append("⚠ ").append(it).append('\n') }
                catalog?.error?.let { append(AppLang.t("فهرست آنلاین خوانده نشد؛ فهرست داخلی: ", "Online list unavailable; built-in list: ")).append(it).append('\n') }
                if (!TinyTranslateNative.available) append(AppLang.t("⚠ موتور بومی در این نسخه یا دستگاه در دسترس نیست.\n", "⚠ The native engine isn't available in this build or on this device.\n"))
                append(AppLang.t("برای ترجمه، زبان مبدأ و مقصد هر دو را دانلود کنید. فضای اشغال‌شده: ", "Download both the source and the target language. Space used: "))
                append(SpeechPacks.sizeLabel(TinyTranslatePacks.sizeOnDisk(this@TinyTranslateActivity)))
            }
        }
        if (wasBusy && !busy) renderList()
        wasBusy = busy
    }

    private fun renderOptions() {
        options.removeAllViews()
        fun option(title: String, values: List<Int>, names: List<String>, cur: Int, set: (Int) -> Unit) {
            val i = values.indexOf(cur).coerceAtLeast(0)
            options.addView(button("$title: ${names[i]}", filled = false) {
                set(values[(i + 1) % values.size])
                renderOptions()
            }, lp(4))
        }
        option(
            AppLang.t("کیفیت", "Quality"), listOf(1, 2, 4),
            listOf(AppLang.t("سریع‌ترین", "fastest"), AppLang.t("متعادل", "balanced"), AppLang.t("بهترین", "best")),
            TinyTranslateEngine.beam(this)
        ) { TinyTranslateEngine.setBeam(this, it) }
        option(
            AppLang.t("لحن", "Tone"), listOf(0, TinyTranslateEngine.CTRL_FORMAL, TinyTranslateEngine.CTRL_INFORMAL),
            listOf(AppLang.t("خودکار", "auto"), AppLang.t("رسمی", "formal"), AppLang.t("خودمانی", "informal")),
            TinyTranslateEngine.formality(this)
        ) { TinyTranslateEngine.setFormality(this, it) }
        option(
            AppLang.t("جنسیت گوینده", "Speaker gender"), listOf(0, TinyTranslateEngine.CTRL_SPEAKER_FEMALE, TinyTranslateEngine.CTRL_SPEAKER_MALE),
            listOf(AppLang.t("خودکار", "auto"), AppLang.t("زن", "female"), AppLang.t("مرد", "male")),
            TinyTranslateEngine.speaker(this)
        ) { TinyTranslateEngine.setSpeaker(this, it) }
    }

    private fun renderList() {
        val cat = catalog ?: return
        list.removeAllViews()
        // دانلودشده‌ها اول، بعد فارسی و انگلیسی، بعد بقیه
        val langs = cat.languages
            .filter { query.isEmpty() || it.equals(query, true) || TranslateLangs.nameOf(it).contains(query, true) || TranslateLangs.englishName(it).contains(query, true) }
            .sortedBy {
                when {
                    TinyTranslatePacks.has(this, it) -> 0
                    it == "fa" -> 1
                    it == "en" -> 2
                    else -> 3
                }
            }
        for (l in langs) {
            val src = TinyTranslatePacks.canSource(this, l)
            val tgt = TinyTranslatePacks.canTarget(this, l)
            val files = listOf(l, "${l}_in", "${l}_out").mapNotNull { cat.files[it] }
            val update = files.any { TinyTranslatePacks.updateAvailable(this, it) }
            val state = when {
                src && tgt -> AppLang.t("✅ مبدأ و مقصد", "✅ source and target")
                src -> AppLang.t("✅ فقط مبدأ", "✅ source only")
                tgt -> AppLang.t("✅ فقط مقصد", "✅ target only")
                else -> ""
            } + if (update) AppLang.t(" · 🆕 نسخهٔ تازه", " · 🆕 update") else ""
            val size = files.sumOf { it.size }
            val c = card()
            c.addView(label("${TranslateLangs.nameOf(l)} ($l)", 13f, bold = true))
            c.addView(label((state + (if (size > 0) " · " + SpeechPacks.sizeLabel(size) else "")).removePrefix(" · "), 10.5f, secondary = true))
            c.setOnClickListener { actions(l) }
            list.addView(c, lp(6))
        }
        if (langs.isEmpty()) list.addView(label(AppLang.t("زبانی پیدا نشد.", "No language found."), 11f, secondary = true))
    }

    private fun importFiles(uris: List<Uri>) {
        status.text = AppLang.t("در حال وارد کردن…", "Importing…")
        cancelBtn.visibility = android.view.View.GONE
        lifecycleScope.launch {
            val r = withContext(Dispatchers.IO) { SmartImport.run(applicationContext, uris) }
            update()
            renderList()
            fun openPacks() {
                if (r.textData.isEmpty()) return
                // فایل‌های دیکشنری/حافظهٔ ترجمه: همان صفحهٔ بسته‌ها (انتخاب نام و جهت زبان)
                val clip = ClipData.newRawUri("files", r.textData[0])
                r.textData.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
                startActivity(Intent(this@TinyTranslateActivity, TranslatePacksActivity::class.java).apply {
                    clipData = clip
                    action = SmartImport.ACTION_IMPORT
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                })
            }
            if (r.report.isEmpty()) openPacks()
            else AlertDialog.Builder(this@TinyTranslateActivity)
                .setTitle(AppLang.t("نتیجهٔ وارد کردن", "Import result"))
                .setMessage(r.report.joinToString("\n"))
                .setPositiveButton(AppLang.t("باشه", "OK"), null)
                .setOnDismissListener { openPacks() }
                .showStyled()
        }
    }

    private fun pairDialog() {
        val cat = catalog ?: return
        fun pair(a: String, b: String) = start(listOf(a, "${a}_in", "${a}_out", b, "${b}_in", "${b}_out"))
        val codes = cat.languages.sortedBy { if (it == "fa") 0 else if (it == "en") 1 else 2 }
        fun choose(title: String, items: List<String>, done: (String) -> Unit) {
            AlertDialog.Builder(this)
                .setTitle(title)
                .setItems(items.map { "${TranslateLangs.nameOf(it)} ($it)" }.toTypedArray()) { _, i -> done(items[i]) }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                .showStyled()
        }
        AlertDialog.Builder(this)
            .setItems(arrayOf(AppLang.t("فارسی ⇄ انگلیسی", "Persian ⇄ English"), AppLang.t("انتخاب دو زبان…", "Choose two languages…"))) { _, i ->
                if (i == 0) pair("fa", "en")
                else choose(AppLang.t("زبان اول", "First language"), codes) { a ->
                    choose(AppLang.t("زبان دوم", "Second language"), codes - a) { b -> pair(a, b) }
                }
            }
            .showStyled()
    }

    private fun actions(lang: String) {
        val cat = catalog ?: return
        val names = ArrayList<String>()
        val runs = ArrayList<() -> Unit>()
        fun add(n: String, r: () -> Unit) {
            names.add(n)
            runs.add(r)
        }
        add(AppLang.t("⬇ دانلود کامل (ترجمه از و به این زبان)", "⬇ Full download (from and to this language)")) { start(listOf(lang, "${lang}_in", "${lang}_out")) }
        add(AppLang.t("⬇ فقط مبدأ (ترجمه از این زبان)", "⬇ Source only (translate from it)")) { start(listOf(lang, "${lang}_in")) }
        add(AppLang.t("⬇ فقط مقصد (ترجمه به این زبان)", "⬇ Target only (translate into it)")) { start(listOf(lang, "${lang}_out")) }
        if (TinyTranslatePacks.has(this, lang)) add(AppLang.t("🗑 حذف", "🗑 Delete")) {
            if (TinyTranslatePacks.busy) toast(AppLang.t("تا پایان دانلود صبر کنید.", "Wait for the download to finish."))
            else lifecycleScope.launch {
                TinyTranslateEngine.release()
                TinyTranslatePacks.delete(this@TinyTranslateActivity, lang)
                update()
                renderList()
            }
        }
        if (cat.files.isEmpty()) return
        AlertDialog.Builder(this)
            .setTitle(TranslateLangs.nameOf(lang))
            .setItems(names.toTypedArray()) { _, i -> runs[i]() }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun start(names: List<String>) {
        val cat = catalog ?: return
        // core و فایل‌های موجودِ به‌روز دوباره دانلود نمی‌شوند
        val need = (listOf(TinyTranslatePacks.CORE) + names).mapNotNull { cat.files[it] }
            .filter { !TinyTranslatePacks.has(this, it.name) || TinyTranslatePacks.updateAvailable(this, it) }
        if (need.isEmpty()) {
            toast(AppLang.t("از پیش دانلود شده است.", "Already downloaded."))
            return
        }
        val go = {
            if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            if (!TinyTranslatePacks.download(this, need)) toast(AppLang.t("یک دانلود در جریان است.", "A download is already running."))
        }
        val metered = (getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager).isActiveNetworkMetered
        if (!metered) go() else AlertDialog.Builder(this)
            .setMessage(
                AppLang.t("روی اینترنت همراه هستید. دانلود شود؟ ", "You're on a metered connection. Download? ") +
                    SpeechPacks.sizeLabel(need.sumOf { it.size })
            )
            .setPositiveButton(AppLang.t("دانلود", "Download")) { _, _ -> go() }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }
}
