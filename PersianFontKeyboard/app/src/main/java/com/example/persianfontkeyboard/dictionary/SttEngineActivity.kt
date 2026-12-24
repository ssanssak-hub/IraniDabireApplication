package com.example.persianfontkeyboard.dictionary

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.net.Uri
import android.provider.OpenableColumns
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import com.example.persianfontkeyboard.LangNames
import com.example.persianfontkeyboard.SpeechPacks
import com.example.persianfontkeyboard.TinyAsrCatalog
import com.example.persianfontkeyboard.translate.ExtAsrBrowser
import com.example.persianfontkeyboard.translate.ExtAsrRegistry
import com.example.persianfontkeyboard.showStyled
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.widget.AdapterView
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.AutoSubtitleActivity
import com.example.persianfontkeyboard.R
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * «موتور تبدیل صدا به متن»: کاربر واژه‌ای را می‌گوید و متن آن نوشته می‌شود.
 * ترتیب منبع‌ها: ۱) صدای واژه‌های دیکشنری (ضبط کاربر یا دانلودشده)، ۲) مدل روی گوشی / هوش مصنوعی،
 * ۳) تلفظ ماشینی «موتور گفتار» برای واژه‌های بی‌صدا؛ و در آخر تشخیص‌دهندهٔ خود گوشی.
 */
class SttEngineActivity : BaseDictActivity() {

    private val stt = SttDialog(this)
    private var langs: List<SttLang> = emptyList()
    private var dicts: List<Pair<String, String>> = listOf("" to "")
    private var indexJob: Job? = null

    private lateinit var langSpinner: Spinner
    private lateinit var scriptSpinner: Spinner
    private lateinit var dictSpinner: Spinner
    private lateinit var strictSpinner: Spinner
    private lateinit var stats: TextView
    private lateinit var packsBox: LinearLayout
    private lateinit var packStatus: TextView
    private lateinit var packSummary: TextView
    private lateinit var extSummary: TextView
    private lateinit var aiBox: LinearLayout
    private lateinit var cancelBtn: android.widget.Button
    @Volatile private var cancelDownload = false
    private var packBusy = false
    private val packChecks = LinkedHashMap<String, CheckBox>()
    private lateinit var resultView: TextView
    private lateinit var indexStatus: TextView
    private var lastText = ""
    private var dictsReady = false

    private val pickPackFiles =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (!uris.isNullOrEmpty()) importUris(uris)
        }

    override fun screenTitle(): String = AppLang.t("موتور تبدیل صدا به متن", "Speech-to-text engine")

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
                AppLang.t(
                    "واژه‌ای را بگویید تا متنش نوشته شود. ابتدا صدای واژه‌های دیکشنری‌ها (ضبط خودتان یا دانلودشده) بررسی می‌شود؛ اگر صدایی نبود، از مدل تشخیص گفتار، هوش مصنوعی و تلفظ ماشینی «موتور گفتار» کمک گرفته می‌شود. ",
                    "Say a word and its text is written. First the voices of the dictionary words (your own or downloaded) are checked; if there's none, the speech model, the AI and the machine pronunciation of the “Speech engine” are used. "
                ) + AppLang.t(
                    "همین ورودی صوتی در جستجو، افزودن واژه، جزئیات واژه و تمرین هم هست.",
                    "The same voice input is also in search, add word, word details and practice."
                ),
                11.5f, secondary = true
            )
        )

        content.addView(
            android.widget.Button(this).apply {
                text = AppLang.t("🩺 عیب‌یابی و اشکال‌زدایی موتور تبدیل صدا به متن", "🩺 Speech-to-text engine diagnostics")
                isAllCaps = false
                setOnClickListener { SttDoctor.open(this@SttEngineActivity, langs[langSpinner.selectedItemPosition.coerceAtLeast(0)].recog.ifBlank { "auto" }) }
            },
            lp(10)
        )

        fun section(title: String, v: View, top: Int = 12) {
            content.addView(label(title, 11.5f, secondary = true), lp(top))
            content.addView(v, lp(3))
        }

        langs = SttLanguages.all()
        langSpinner = spinner(langs.map { it.title })
        scriptSpinner = spinner(SttScripts.options().map { it.title })
        dictSpinner = spinner(listOf(AppLang.t("همهٔ دیکشنری‌ها", "All dictionaries")))
        strictSpinner = spinner(SttSettings.STRICT_TITLES)

        section(AppLang.t("زبان گفتار", "Speech language"), langSpinner, 14)
        section(AppLang.t("نوشتن متن به خط", "Write the text in script"), scriptSpinner)
        stats = label("", 10.5f, secondary = true)
        content.addView(stats, lp(4))
        section(AppLang.t("جستجو در دیکشنری", "Search in dictionary"), dictSpinner)
        section(AppLang.t("سختگیری تطبیق صدا", "Voice-matching strictness"), strictSpinner)

        // نوشتن واژهٔ پیداشده با خط و زبان خودش (مثلاً «مرد» با خط پهلوی کتابی)
        content.addView(
            CheckBox(this).apply {
                text = AppLang.t(
                    "نوشتن واژه با خط خودش: پس از تشخیص صدا و یافتن واژه، همان واژه با خط و زبان خودش (مثلاً پهلوی کتابی) و با فونت پیش‌فرض اپلیکیشن نوشته شود",
                    "Write the word in its own script: after the voice is recognized and the word is found, write that word in its own script and language (e.g. Book Pahlavi) with the app's default font"
                )
                textSize = 12.5f
                setTextColor(textColor())
                isChecked = SttSettings.writeOwnScript(this@SttEngineActivity)
                setOnCheckedChangeListener { _, on -> SttSettings.setWriteOwnScript(this@SttEngineActivity, on) }
            },
            lp(10)
        )

        // منبع‌ها
        content.addView(label(AppLang.t("منبع‌ها (به این ترتیب)", "Sources (in this order)"), 11.5f, secondary = true), lp(14))
        fun check(title: String, on: Boolean, set: (Boolean) -> Unit) {
            content.addView(
                CheckBox(this).apply {
                    text = title
                    textSize = 12.5f
                    setTextColor(textColor())
                    isChecked = on
                    setOnCheckedChangeListener { _, v -> set(v) }
                },
                lp(2)
            )
        }
        check(AppLang.t("۱) صدای واژه‌های دیکشنری (ضبط‌شده یا دانلودشده)", "1) Voices of the dictionary words (recorded or downloaded)"), SttSettings.useVoices(this)) { SttSettings.setUseVoices(this, it) }
        check(AppLang.t("۲) مدل تشخیص گفتار روی گوشی (Whisper / Vosk / tinyasr / sherpa)", "2) Speech model on the phone (Whisper / Vosk / tinyasr / sherpa)"), SttSettings.useModel(this)) { SttSettings.setUseModel(this, it) }
        check(AppLang.t("۳) تلفظ ماشینی «موتور گفتار» برای واژه‌های بی‌صدا", "3) Machine pronunciation of the “Speech engine” for silent words"), SttSettings.useTts(this)) { SttSettings.setUseTts(this, it) }
        check(AppLang.t("۴) تشخیص‌دهندهٔ خود گوشی (دکمهٔ «گفتن دوباره»)", "4) The phone's own recognizer (the “say again” button)"), SttSettings.useSystem(this)) { SttSettings.setUseSystem(this, it) }
        check(AppLang.t("۵) هوش مصنوعی (نیازمند ورود به حساب و اینترنت)", "5) AI (needs sign-in and internet)"), SttSettings.useAi(this)) { SttSettings.setUseAi(this, it) }

        // مدل‌های هوش مصنوعی نصب‌شده (دانلودی و دستی) و توانایی‌هایشان
        content.addView(label(AppLang.t("مدل‌های هوش مصنوعی نصب‌شده", "Installed AI models"), 11.5f, secondary = true), lp(14))
        aiBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(aiBox, lp(3))
        content.addView(button(AppLang.t("🧠 مدیریت مدل‌های هوش مصنوعی", "🧠 Manage AI models"), filled = false) {
            com.example.persianfontkeyboard.assistant.AiModelUi.show(this)
        }, lp(4))

        // فایل‌های موتور: افزودن دستی، دانلود، پوشهٔ داخل برنامه و انتخاب چندتایی
        content.addView(label(AppLang.t("فایل‌های موتور (مدل‌ها و بسته‌ها)", "Engine files (models and packs)"), 11.5f, secondary = true), lp(14))
        content.addView(
            label(
                AppLang.t(
                    "فایل با فرمت gz، zip یا خام را دستی اضافه کنید یا فایل انگلیسی–فارسی را دانلود کنید. می‌توانید یکی، چندتا یا همه را تیک بزنید؛ اگر چندتا (یا همه) انتخاب باشد، زبان و خط خودکار تشخیص داده می‌شود و بهترین فایل به کار می‌رود. اگر در اپلیکیشن مدل صدایی گذاشته شده باشد، به شما نمایش داده خواهد شد.",
                    "Add a gz, zip or raw file manually, or download the English–Persian file. Tick one, several or all; with several (or all) selected, the language and script are detected automatically and the best file is used. If a voice model has been placed inside the app, it will be shown to you."
                ), 10.5f, secondary = true
            ), lp(3)
        )
        // فهرست همهٔ موتورهای پشتیبانی‌شده: دانلود آخرین مدل‌ها یا رفتن به مخزن
        content.addView(button(AppLang.t("🧰 موتورهای پشتیبانی‌شده (دانلود آخرین مدل‌ها / مخزن)", "🧰 Supported engines (download the latest models / repository)")) {
            SttEngineDirectory.show(
                this,
                SttEngineDirectory.Actions(
                    voskWhisper = { startActivity(Intent(this, AutoSubtitleActivity::class.java)) },
                    tinyasr = { showTinyCatalog() },
                    extBrowser = { ExtAsrBrowser.show(this) { renderExtSummary(); renderPacks() } },
                    silero = { downloadPack(SpeechPacks.SILERO_URL) }
                )
            )
        }, lp(6))
        content.addView(button(AppLang.t("➕ افزودن فایل از گوشی (gz، zip و …)", "➕ Add a file from the phone (gz, zip …)")) {
            if (!packBusy) pickPackFiles.launch(arrayOf("*/*"))
        }, lp(6))
        content.addView(button(AppLang.t("⬇ دانلود فایل انگلیسی–فارسی (en-fa.tzf.gz)", "⬇ Download the English–Persian file (en-fa.tzf.gz)"), filled = false) {
            downloadPack(SpeechPacks.EN_FA_URL)
        }, lp(4))
        content.addView(button(AppLang.t("⬇ دانلود silero_vad.onnx (لازم برای فایل‌های tinyasr / .tzf)", "⬇ Download silero_vad.onnx (needed for tinyasr / .tzf files)"), filled = false) {
            downloadPack(SpeechPacks.SILERO_URL)
        }, lp(4))
        content.addView(button(AppLang.t("⬇ دانلود از نشانی دلخواه", "⬇ Download from a custom link"), filled = false) { askUrl() }, lp(4))
        content.addView(
            button(AppLang.t("📚 همهٔ مدل‌های tinyasr (فهرست مخزن dkaraush)", "📚 All tinyasr models (dkaraush repository list)")) { showTinyCatalog() },
            lp(4)
        )
        // «مدل‌های گفتاری بیشتر» (sherpa-onnx، Hugging Face، سرویس ابری): پیش‌تر زیر «مدل تشخیص گفتار» در ترجمهٔ زنده بود
        content.addView(
            button(AppLang.t("🧩 مدل‌های گفتاری بیشتر (sherpa-onnx، Hugging Face، سرویس ابری)…", "🧩 More speech models (sherpa-onnx, Hugging Face, cloud)…")) {
                ExtAsrBrowser.show(this) { renderExtSummary(); renderPacks() }
            },
            lp(4)
        )
        extSummary = label("", 10.5f, secondary = true)
        content.addView(extSummary, lp(4))
        packStatus = label("", 10.5f, secondary = true)
        content.addView(packStatus, lp(4))
        cancelBtn = button(AppLang.t("لغو دانلود", "Cancel download"), filled = false) { cancelDownload = true }.apply { visibility = View.GONE }
        content.addView(cancelBtn, lp(2))
        packSummary = label("", 11f, bold = true)
        content.addView(packSummary, lp(8))
        val selRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        selRow.addView(button(AppLang.t("همه (خودکار)", "All (automatic)"), filled = false) {
            SttSettings.setPackSelection(this, null)
            renderPacks()
        }, lp(0, 1f))
        selRow.addView(button(AppLang.t("🔄 بازخوانی", "🔄 Reload"), filled = false) { syncAndRender() }, lp(0, 1f))
        content.addView(selRow, lp(2))
        packsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(packsBox, lp(4))
        content.addView(button(AppLang.t("دانلود / مدیریت مدل‌ها (Whisper، Vosk)", "Download / manage models (Whisper, Vosk)"), filled = false) {
            startActivity(Intent(this, AutoSubtitleActivity::class.java))
        }, lp(4))
        content.addView(button(AppLang.t("🗣 موتور گفتار (تلفظ ماشینی)", "🗣 Speech engine (machine pronunciation)"), filled = false) {
            startActivity(Intent(this, SpeechEngineActivity::class.java))
        }, lp(4))
        content.addView(button(AppLang.t("🎬 مدل جداسازی صدا برای دوبلهٔ پیشرفته (در موتور گفتار)", "🎬 Voice separation model for advanced dubbing (in Speech engine)"), filled = false) {
            startActivity(Intent(this, SpeechEngineActivity::class.java))
        }, lp(4))

        // نمایه
        content.addView(label(AppLang.t("نمایهٔ صدا (برای تشخیص سریع‌تر)", "Voice index (for faster recognition)"), 11.5f, secondary = true), lp(14))
        indexStatus = label(
            AppLang.t(
                "ویژگی‌های صدای واژه‌ها از پیش ساخته می‌شود؛ بار اول کمی طول می‌کشد و بعد تشخیص سریع است.",
                "The word voice features are prepared in advance; the first time takes a while, then recognition is fast."
            ), 10.5f, secondary = true
        )
        content.addView(indexStatus, lp(3))
        content.addView(button(AppLang.t("ساخت نمایه (صداها + تلفظ ماشینی تا ۲۰۰ واژه بی‌صدا)", "Build the index (voices + machine pronunciation of up to 200 silent words)")) { buildIndex() }, lp(4))
        content.addView(button(AppLang.t("پاک کردن نمایه", "Clear the index"), filled = false) {
            FeatureCache.clear(this)
            toast(AppLang.t("نمایه پاک شد.", "The index was cleared."))
        }, lp(4))

        // آزمایش
        content.addView(label(AppLang.t("آزمایش", "Test"), 11.5f, secondary = true), lp(14))
        content.addView(button(AppLang.t("🎤 بگویید و بنویسید", "🎤 Speak and write")) {
            stt.show { pick ->
                lastText = pick.text
                resultView.text = pick.text
            }
        }, lp(4))
        resultView = label("", 22f, bold = true, center = true).apply { setTextIsSelectable(true) }
        content.addView(resultView, lp(8))
        content.addView(button(AppLang.t("کپی متن", "Copy text"), filled = false) {
            if (lastText.isNotBlank()) {
                (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("stt", lastText))
                toast(AppLang.t("کپی شد.", "Copied."))
            }
        }, lp(4))
        content.addView(button(AppLang.t("🌐 ترجمهٔ متن تشخیص‌داده‌شده (موتور ترجمه)", "🌐 Translate the recognized text (translation engine)"), filled = false) {
            com.example.persianfontkeyboard.translate.TranslateQuick.translateText(this, lastText, "stt")
        }, lp(4))
        buildWindowSection(content)

        content.addView(button(AppLang.t("بازنشانی همهٔ تنظیمات", "Reset all settings"), filled = false) {
            SttSettings.reset(this)
            toast(AppLang.t("تنظیمات به پیش‌فرض برگشت.", "Settings went back to default."))
            recreate()
        }, lp(14))

        langSpinner.setSelection(langs.indexOfFirst { it.id == SttSettings.language(this) }.coerceAtLeast(0))
        scriptSpinner.setSelection(SttScripts.options().indexOfFirst { it.key == SttSettings.script(this) }.coerceAtLeast(0))
        strictSpinner.setSelection(SttSettings.strictness(this))
        langSpinner.onItemSelectedListener = listener { pos ->
            val id = langs.getOrNull(pos)?.id ?: return@listener
            if (id != SttSettings.language(this)) SttSettings.setLanguage(this, id)
            refreshStats()
        }
        scriptSpinner.onItemSelectedListener = listener { pos ->
            SttScripts.options().getOrNull(pos)?.let { SttSettings.setScript(this, it.key) }
        }
        strictSpinner.onItemSelectedListener = listener { pos -> SttSettings.setStrictness(this, pos) }
        dictSpinner.onItemSelectedListener = listener { pos ->
            if (!dictsReady) return@listener
            dicts.getOrNull(pos)?.let { SttSettings.setDictionary(this, it.first) }
            refreshStats()
        }
        renderPacks()
        loadDictionaries()
    }

    override fun onResume() {
        super.onResume()
        if (::packsBox.isInitialized) syncAndRender()
        renderAiModels()
    }

    private fun listener(on: (Int) -> Unit) = object : AdapterView.OnItemSelectedListener {
        override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) = on(pos)
        override fun onNothingSelected(p: AdapterView<*>?) = Unit
    }

    private fun loadDictionaries() {
        lifecycleScope.launch {
            val list = runSafely { DictionaryRepository.get(this@SttEngineActivity).allDictionaries() }.getOrDefault(emptyList())
            dicts = listOf("" to AppLang.t("همهٔ دیکشنری‌ها", "All dictionaries")) + list.map { it.dictionary.id to it.dictionary.name }
            dictSpinner.adapter = ThemedSpinnerAdapter(this@SttEngineActivity, dicts.map { it.second }, textColor(), color(R.attr.appSurface))
            dictSpinner.setSelection(dicts.indexOfFirst { it.first == SttSettings.dictionary(this@SttEngineActivity) }.coerceAtLeast(0))
            dictsReady = true
            refreshStats()
        }
    }

    // ---------------------------------------------------------------------------------
    // فایل‌های موتور
    // ---------------------------------------------------------------------------------

    private fun syncAndRender() {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { SpeechPacks.syncBundled(applicationContext) }
            renderPacks()
        }
    }

    private fun displayName(uri: Uri): String {
        try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) {
                    val n = it.getString(0)
                    if (!n.isNullOrBlank()) return n
                }
            }
        } catch (_: Throwable) {
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "pack.bin"
    }

    private fun afterInstall(r: SpeechPacks.Outcome) {
        val id = r.id
        if (r.ok && r.usable && id != null) {
            val sel = SttSettings.packSelection(this)
            if (sel != null) SttSettings.setPackSelection(this, sel + id)
        }
    }

    private fun importUris(uris: List<Uri>) {
        if (packBusy) return
        packBusy = true
        packStatus.text = AppLang.t("در حال افزودن…", "Adding…")
        lifecycleScope.launch {
            val lines = ArrayList<String>()
            for (u in uris) {
                val name = displayName(u)
                val r = withContext(Dispatchers.IO) {
                    try {
                        contentResolver.openInputStream(u)?.use { SpeechPacks.importStream(applicationContext, name, it) }
                            ?: SpeechPacks.Outcome(false, AppLang.t("فایل خوانده نشد", "The file couldn't be read"))
                    } catch (e: Exception) {
                        SpeechPacks.Outcome(false, e.message ?: "")
                    }
                }
                afterInstall(r)
                lines.add("$name: ${r.message}")
            }
            packBusy = false
            packStatus.text = lines.joinToString("\n")
            renderPacks()
        }
    }

    private fun askUrl() {
        val field = input("https://…/file.gz")
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("نشانی فایل (https)", "File link (https)"))
            .setView(field)
            .setPositiveButton(AppLang.t("دانلود", "Download")) { _, _ ->
                val u = field.text.toString().trim()
                if (u.isNotEmpty()) downloadPack(u)
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    /** پنجرهٔ فهرست زندهٔ پوشهٔ models مخزن dkaraush/tinyasr؛ هر مدل را می‌توان جداگانه دانلود و نصب کرد. */
    private fun showTinyCatalog() {
        var dlg: AlertDialog? = null
        var items: List<TinyAsrCatalog.Item> = emptyList()
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        val info = label(AppLang.t("در حال دریافت فهرست…", "Loading the list…"), 11f, secondary = true)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(info)
        body.addView(list, lp(6))

        fun render() {
            list.removeAllViews()
            for (m in items) {
                val installed = TinyAsrCatalog.isInstalled(this, m)
                val card = card()
                card.addView(label((if (installed) "✅ " else "") + m.title, 12.5f, bold = true))
                val what = when {
                    m.isVad -> AppLang.t("فایل کمکی تشخیص سکوت؛ برای همهٔ مدل‌ها لازم است", "helper voice-activity file; needed by every model")
                    m.langs.isEmpty() -> AppLang.t("چندزبانه / نامشخص", "multilingual / unknown")
                    else -> LangNames.join(m.langs)
                }
                val size = if (m.sizeBytes > 0L) " · " + SpeechPacks.sizeLabel(m.sizeBytes) else ""
                card.addView(label(what + size, 10.5f, secondary = true))
                card.addView(
                    button(if (installed) AppLang.t("↻ دانلود دوباره", "↻ Download again") else AppLang.t("⬇ دانلود و نصب", "⬇ Download and install")) {
                        if (packBusy) {
                            toast(AppLang.t("یک دانلود یا افزودن در جریان است؛ کمی صبر کنید.", "A download or import is in progress; please wait."))
                        } else {
                            dlg?.dismiss()
                            // اگر فایل VAD هنوز نیست، بعد از مدل خودکار دانلود می‌شود
                            val needVad = !m.isVad && SpeechPacks.vadFile(this) == null
                            val vadUrl = items.firstOrNull { it.isVad }?.url ?: SpeechPacks.SILERO_URL
                            downloadPack(m.url, if (needVad) listOf(vadUrl) else emptyList())
                        }
                    },
                    lp(4)
                )
                list.addView(card, lp(6))
            }
            if (items.isEmpty()) list.addView(label(AppLang.t("مدلی پیدا نشد.", "No model found."), 11f, secondary = true))
        }

        fun load(force: Boolean) {
            info.text = AppLang.t("در حال دریافت فهرست…", "Loading the list…")
            lifecycleScope.launch {
                val r = withContext(Dispatchers.IO) { TinyAsrCatalog.load(applicationContext, force) }
                items = r.items
                info.text = if (r.fromFallback) AppLang.t(
                    "فهرست آنلاین خوانده نشد (${r.error ?: ""}). فهرست داخلی برنامه نشان داده می‌شود؛ شاید برخی فایل‌ها دیگر در مخزن نباشند.",
                    "The online list couldn't be read (${r.error ?: ""}). The app's built-in list is shown; some files may no longer be in the repository."
                ) else AppLang.t(
                    "${r.items.size} فایل در پوشهٔ models مخزن. هر مدل حدود ۳۰ مگابایت است. مجوز مدل‌ها GPL-3.0 است.",
                    "${r.items.size} files in the repository's models folder. Each model is about 30 MB. The models are GPL-3.0 licensed."
                )
                render()
            }
        }

        body.addView(button(AppLang.t("🔄 به‌روزرسانی فهرست", "🔄 Refresh the list"), filled = false) { load(true) }, lp(8))
        body.addView(button(AppLang.t("🔗 باز کردن مخزن در مرورگر", "🔗 Open the repository in the browser"), filled = false) {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(TinyAsrCatalog.REPO_URL)))
            } catch (_: Exception) {
                toast(AppLang.t("برنامه‌ای برای باز کردن لینک پیدا نشد.", "No app found to open the link."))
            }
        }, lp(4))
        body.addView(
            label(
                AppLang.t(
                    "بعد از نصب، مدل در بخش «فایل‌های موتور» همین صفحه دیده می‌شود و می‌توانید تیکش را بزنید یا برش دارید.",
                    "After installing, the model appears under “Engine files” on this page where you can tick or untick it."
                ), 10.5f, secondary = true
            ), lp(8)
        )

        val scroll = ScrollView(this).apply { addView(body, -1, -2) }
        dlg = AlertDialog.Builder(this)
            .setTitle(AppLang.t("مدل‌های tinyasr", "tinyasr models"))
            .setView(scroll)
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
        load(false)
    }

    private fun downloadPack(url: String, next: List<String> = emptyList()) {
        com.example.persianfontkeyboard.dictionary.SttExtras.resourceWarning(this)?.let {
            android.widget.Toast.makeText(this, it, android.widget.Toast.LENGTH_LONG).show()
        }
        if (packBusy) return
        packBusy = true
        cancelDownload = false
        cancelBtn.visibility = View.VISIBLE
        packStatus.text = AppLang.t("در حال دانلود…", "Downloading…")
        lifecycleScope.launch {
            val r = withContext(Dispatchers.IO) {
                SpeechPacks.download(applicationContext, url, { done, total ->
                    runOnUiThread {
                        packStatus.text = if (total > 0) AppLang.t(
                            "دانلود: ${SpeechPacks.sizeLabel(done)} از ${SpeechPacks.sizeLabel(total)} (${done * 100 / total}%)",
                            "Download: ${SpeechPacks.sizeLabel(done)} of ${SpeechPacks.sizeLabel(total)} (${done * 100 / total}%)"
                        ) else AppLang.t("دانلود: ${SpeechPacks.sizeLabel(done)}", "Download: ${SpeechPacks.sizeLabel(done)}")
                    }
                }, { cancelDownload })
            }
            packBusy = false
            cancelBtn.visibility = View.GONE
            afterInstall(r)
            packStatus.text = r.message
            renderPacks()
            // فایل بعدی صف (مثلاً VAD بعد از مدل)
            if (r.ok && next.isNotEmpty()) downloadPack(next.first(), next.drop(1))
        }
    }

    private fun saveSelection(engines: List<SpeechPacks.Engine>) {
        val ids = packChecks.filter { it.value.isChecked }.keys
        val usable = engines.filter { it.usable }.map { it.id }.toSet()
        SttSettings.setPackSelection(this, if (ids.isEmpty() || ids.containsAll(usable)) null else ids.toSet())
        updateSummary(engines)
    }

    private fun updateSummary(engines: List<SpeechPacks.Engine>) {
        val usable = engines.filter { it.usable }
        val sel = SttSettings.packSelection(this)
        val n = if (sel == null) usable.size else usable.count { it.id in sel }
        packSummary.text = when {
            usable.isEmpty() -> AppLang.t(
                "هیچ فایل یا مدلی نصب نیست. بدون آن‌ها هم تطبیق با صدای واژه‌ها و تلفظ ماشینی کار می‌کند.",
                "No file or model is installed. Matching with word voices and machine pronunciation works without them."
            )
            sel == null -> AppLang.t("همهٔ $n فایل فعال است (خودکار: زبان و خط تشخیص داده می‌شود)", "All $n files are active (automatic: language and script are detected)")
            else -> AppLang.t("$n از ${usable.size} فایل انتخاب شده است", "$n of ${usable.size} files selected")
        }
    }

    /** پس از بستن پنجرهٔ مدیریت مدل‌ها، فهرست تازه می‌شود. */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) renderAiModels()
    }

    private fun renderAiModels() {
        if (!::aiBox.isInitialized) return
        val models = com.example.persianfontkeyboard.assistant.AiModel
        aiBox.removeAllViews()
        val installed = models.installed(this)
        if (installed.isEmpty()) aiBox.addView(label(AppLang.t("مدلی نصب نیست.", "No model is installed."), 11f, secondary = true))
        for (id in installed) {
            val custom = models.isCustom(id)
            val title = if (custom) models.customName(this, id) else models.title(id)
            val card = card()
            val active = if (id == models.activeId(this)) " ✅ فعال" else ""
            card.addView(label(title + (if (custom) " (دستی)" else " (دانلودی)") + active, 12.5f, bold = true))
            card.addView(label(com.example.persianfontkeyboard.assistant.ModelInfo.capabilities(id, title), 10.5f, secondary = true))
            aiBox.addView(card, lp(6))
        }
    }

    private fun renderPacks() {
        if (!::packsBox.isInitialized) return
        packsBox.removeAllViews()
        packChecks.clear()
        val engines = SpeechPacks.all(this)
        val sel = SttSettings.packSelection(this)
        for (e in engines) {
            val card = card()
            val langs = if (e.langs.isEmpty()) AppLang.t("چندزبانه", "multilingual") else e.langs.joinToString("، ")
            val info = "${SpeechPacks.kindLabel(e.kind)} · $langs · ${SpeechPacks.sizeLabel(e.sizeBytes)} · ${SpeechPacks.originLabel(e.origin)}"
            if (e.usable) {
                val cb = CheckBox(this).apply {
                    text = e.title
                    textSize = 12.5f
                    setTextColor(textColor())
                    isChecked = sel == null || e.id in sel
                }
                packChecks[e.id] = cb
                card.addView(cb)
                cb.setOnCheckedChangeListener { _, _ -> saveSelection(engines) }
            } else {
                val icon = if (e.kind == SpeechPacks.Kind.VAD) "🔧 " else "⚠ "
                card.addView(label(icon + e.title, 12.5f))
            }
            card.addView(label(info, 10.5f, secondary = true))
            if (e.usable) {
                val persian = when {
                    "fa" in e.langs || "fa" in e.title.lowercase().split('-', '_', '.', ' ') -> "✅"
                    e.langs.isEmpty() && e.kind == SpeechPacks.Kind.WHISPER -> "✅"
                    e.langs.isEmpty() -> "❔"
                    else -> "❌"
                }
                card.addView(label("فارسی: $persian · صدا به متن: ✅ · تصویر: ❌", 10.5f, secondary = true))
            }
            if (!e.usable && e.note.isNotBlank()) card.addView(label(e.note, 10.5f, secondary = true))
            SpeechPacks.problem(this, e)?.takeIf { e.usable }?.let { card.addView(label("⚠ $it", 10.5f, bold = true)) }
            if (e.origin == SpeechPacks.Origin.IMPORTED || e.origin == SpeechPacks.Origin.DOWNLOADED) {
                card.addView(button(AppLang.t("حذف", "Delete"), filled = false) {
                    SpeechPacks.remove(this, e.id)
                    val cur = SttSettings.packSelection(this)
                    if (cur != null) SttSettings.setPackSelection(this, cur - e.id)
                    renderPacks()
                }, lp(4))
            }
            packsBox.addView(card, lp(6))
        }
        updateSummary(engines)
        renderExtSummary()
    }

    /** مدل‌های اضافی (sherpa / سرویس ابری) نصب‌شده؛ این‌ها در فهرست «مدل تشخیص گفتار» ترجمهٔ زنده انتخاب می‌شوند. */
    private fun renderExtSummary() {
        if (!::extSummary.isInitialized) return
        val exts = try { ExtAsrRegistry.installed(this) } catch (_: Throwable) { emptyList() }
        extSummary.text = if (exts.isEmpty()) {
            AppLang.t(
                "مدل‌های بیشتر (sherpa / سرویس ابری) نصب یا تنظیم نشده‌اند. مدل‌های sherpa پس از نصب در همین فهرست «فایل‌های موتور» دیده می‌شوند و در آزمایش، استخراج زیرنویس و ترجمهٔ زنده هم به کار می‌روند؛ سرویس ابری فقط در «ترجمهٔ زنده ← مدل تشخیص گفتار» انتخاب می‌شود.",
                "No extra model (sherpa / cloud) is installed or set up. sherpa models show up in the “Engine files” list on this page after installing and are used in the test, subtitle extraction and live translation; the cloud service is only picked in “Live translation → Speech recognition model”."
            )
        } else {
            AppLang.t(
                "مدل‌های بیشتر نصب‌شده (مدل‌های sherpa در فهرست بالا هم هستند؛ سرویس ابری فقط در ترجمهٔ زنده انتخاب می‌شود): ",
                "Installed extra models (sherpa models are in the list above too; the cloud service is only picked in Live translation): "
            ) + exts.joinToString("، ") { it.title }
        }
    }

    private fun refreshStats() {
        if (!::stats.isInitialized) return
        val lang = langs.getOrNull(langSpinner.selectedItemPosition) ?: return
        if (lang.catalogId.isEmpty()) {
            stats.text = AppLang.t("برای این حالت صدای دیکشنری به کار نمی‌رود؛ مدل یا هوش مصنوعی لازم است.", "Dictionary voices aren't used in this mode; a model or AI is needed.")
            return
        }
        lifecycleScope.launch {
            val n = runSafely { SttEngine.voicePool(this@SttEngineActivity, lang.catalogId, SttSettings.dictionary(this@SttEngineActivity)).size }.getOrDefault(0)
            stats.text = if (n == 0) {
                AppLang.t(
                    "برای این زبان واژهٔ دارای صدا نیست؛ از «ضبط گروهی صدا» یا دانلود دیکشنری‌های صدادار استفاده کنید.",
                    "No word with audio exists for this language; use “Batch audio recording” or download dictionaries with audio."
                )
            } else {
                AppLang.t("$n واژهٔ دارای صدا برای تطبیق آماده است.", "$n words with audio are ready for matching.")
            }
        }
    }

    private fun buildIndex() {
        val lang = langs.getOrNull(langSpinner.selectedItemPosition) ?: return
        if (lang.catalogId.isEmpty()) {
            toast(AppLang.t("برای این زبان نمایه لازم نیست.", "No index is needed for this language."))
            return
        }
        indexJob?.cancel()
        indexJob = lifecycleScope.launch {
            indexStatus.text = AppLang.t("در حال ساخت نمایه…", "Building the index…")
            val ok = runSafely {
                SttEngine.buildIndex(this@SttEngineActivity, lang.catalogId, SttSettings.dictionary(this@SttEngineActivity), SttSettings.useTts(this@SttEngineActivity), 200) { done, total ->
                    runOnUiThread { indexStatus.text = AppLang.t("نمایه: $done از $total", "Index: $done of $total") }
                }
            }
            indexStatus.text = ok.fold(
                { AppLang.t("نمایه ساخته شد ($it مورد).", "Index built ($it items).") },
                { AppLang.t("ساخت نمایه ناموفق بود: ${it.message}", "Building the index failed: ${it.message}") }
            )
        }
    }

    /** «پنجرهٔ بگویید تا بنویسم» و حالت بی‌پنجره (فهرست کوچک یا نوشتن خودکار بر پایهٔ درصد مطابقت). */
    private fun buildWindowSection(content: LinearLayout) {
        fun spin(items: List<String>, selected: Int, on: (Int) -> Unit): Spinner = spinner(items).apply {
            setSelection(selected.coerceAtLeast(0), false)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) = on(pos)
                override fun onNothingSelected(p: AdapterView<*>?) = Unit
            }
        }
        fun head(t: String, top: Int = 10) = content.addView(label(t, 11.5f, secondary = true), lp(top))
        fun note(t: String) = content.addView(label(t, 10.5f, secondary = true), lp(2))
        fun check(t: String, on: Boolean, set: (Boolean) -> Unit) = content.addView(
            CheckBox(this).apply {
                text = t
                textSize = 12.5f
                setTextColor(textColor())
                isChecked = on
                setOnCheckedChangeListener { _, v -> set(v) }
            },
            lp(6)
        )

        head(AppLang.t("پنجرهٔ «بگویید تا بنویسم»", "The “Speak and I'll write” window"), 16)
        val boxes = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun refreshBoxes() { boxes.visibility = if (SttSettings.showDialog(this)) View.GONE else View.VISIBLE }
        check(AppLang.t("نمایش پنجرهٔ «بگویید تا بنویسم» هنگام ورودی صوتی", "Show the “Speak and I'll write” window on voice input"), SttSettings.showDialog(this)) {
            SttSettings.setShowDialog(this, it)
            refreshBoxes()
        }
        note(AppLang.t(
            "خاموش: بدون پنجره، ضبط با یک پیام کوتاه شروع می‌شود، با سکوت تمام می‌شود و نتیجه طبق گزینه‌های زیر نوشته یا پیشنهاد می‌شود. (در تمرین تلفظ همیشه پنجره می‌آید.)",
            "Off: no window; recording starts with a short message, stops on silence, and the result is written or offered as set below. (Pronunciation practice always shows the window.)"
        ))

        // گزینه‌های حالت بی‌پنجره (فقط وقتی پنجره خاموش است دیده می‌شوند)
        fun inBox(t: String, v: View) {
            boxes.addView(label(t, 11.5f, secondary = true), lp(12))
            boxes.addView(v, lp(3))
        }
        boxes.addView(label(AppLang.t("وقتی پنجره خاموش است", "While the window is off"), 12.5f, bold = true), lp(14))
        inBox(AppLang.t("با نتیجهٔ تشخیص چه شود؟", "What to do with the result?"),
            spin(SttQuietPolicy.MODE_TITLES, SttSettings.quietMode(this)) { SttSettings.setQuietMode(this, it) })
        inBox(AppLang.t("کمترین مطابقت با صدای شما برای نوشتن خودکار", "Minimum match with your voice to write automatically"),
            spin(SttQuietPolicy.AUTO_LEVELS.map { "$it٪" }, SttQuietPolicy.AUTO_LEVELS.indexOf(SttSettings.quietMinAuto(this))) {
                SttSettings.setQuietMinAuto(this, SttQuietPolicy.AUTO_LEVELS[it])
            })
        inBox(AppLang.t("کمترین مطابقت برای دیده‌شدن در فهرست", "Minimum match to appear in the list"),
            spin(SttQuietPolicy.SHOW_LEVELS.map { if (it == 0) AppLang.t("همه", "All") else "$it٪" }, SttQuietPolicy.SHOW_LEVELS.indexOf(SttSettings.quietMinShow(this))) {
                SttSettings.setQuietMinShow(this, SttQuietPolicy.SHOW_LEVELS[it])
            })
        inBox(AppLang.t("بیشترین تعداد گزینه در فهرست", "Maximum number of options in the list"),
            spin(SttQuietPolicy.MAX_LEVELS.map { "$it" }, SttQuietPolicy.MAX_LEVELS.indexOf(SttSettings.quietMaxOptions(this))) {
                SttSettings.setQuietMaxOptions(this, SttQuietPolicy.MAX_LEVELS[it])
            })
        boxes.addView(
            CheckBox(this).apply {
                text = AppLang.t("کنار هر گزینه درصد مطابقت، منبع و معنی نشان داده شود", "Show the match percentage, source and meaning beside each option")
                textSize = 12.5f
                setTextColor(textColor())
                isChecked = SttSettings.quietMeta(this@SttEngineActivity)
                setOnCheckedChangeListener { _, v -> SttSettings.setQuietMeta(this@SttEngineActivity, v) }
            },
            lp(12)
        )
        boxes.addView(
            CheckBox(this).apply {
                text = AppLang.t("پیام کوتاه «گوش می‌دهم / در حال تشخیص» نشان داده شود", "Show the short “listening / recognizing” messages")
                textSize = 12.5f
                setTextColor(textColor())
                isChecked = SttSettings.quietToast(this@SttEngineActivity)
                setOnCheckedChangeListener { _, v -> SttSettings.setQuietToast(this@SttEngineActivity, v) }
            },
            lp(6)
        )
        boxes.addView(label(AppLang.t(
            "نکته: درصد مطابقت همان شباهت صدای شما به صدای ضبط‌شده یا تلفظ ماشینیِ واژه است؛ با «سختگیری تطبیق صدا» هم تغییر می‌کند. اگر هیچ گزینه‌ای به حد نمایش نرسد، بهترین نتیجه همچنان نشان داده می‌شود.",
            "Note: the match is how similar your voice is to the word's recorded or machine pronunciation; it also changes with “Voice-matching strictness”. If no option reaches the display limit, the best result is still shown."
        ), 10.5f, secondary = true), lp(8))
        content.addView(boxes, lp(0))
        refreshBoxes()
    }

    override fun onDestroy() {
        indexJob?.cancel()
        super.onDestroy()
    }
}
