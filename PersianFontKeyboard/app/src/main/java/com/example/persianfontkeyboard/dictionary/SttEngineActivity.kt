package com.example.persianfontkeyboard.dictionary

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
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
import com.example.persianfontkeyboard.SpeechModels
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
    private var models: List<SpeechModels.Model?> = listOf(null)
    private var indexJob: Job? = null

    private lateinit var langSpinner: Spinner
    private lateinit var scriptSpinner: Spinner
    private lateinit var dictSpinner: Spinner
    private lateinit var modelSpinner: Spinner
    private lateinit var strictSpinner: Spinner
    private lateinit var stats: TextView
    private lateinit var modelStatus: TextView
    private lateinit var resultView: TextView
    private lateinit var indexStatus: TextView
    private var lastText = ""
    private var dictsReady = false
    private var modelsReady = false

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

        fun section(title: String, v: View, top: Int = 12) {
            content.addView(label(title, 11.5f, secondary = true), lp(top))
            content.addView(v, lp(3))
        }

        langs = SttLanguages.all()
        langSpinner = spinner(langs.map { it.title })
        scriptSpinner = spinner(SttScripts.options().map { it.title })
        dictSpinner = spinner(listOf(AppLang.t("همهٔ دیکشنری‌ها", "All dictionaries")))
        modelSpinner = spinner(listOf(AppLang.t("خودکار", "Automatic")))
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
        check(AppLang.t("۲) مدل تشخیص گفتار روی گوشی (Whisper / Vosk)", "2) Speech model on the phone (Whisper / Vosk)"), SttSettings.useModel(this)) { SttSettings.setUseModel(this, it) }
        check(AppLang.t("۳) تلفظ ماشینی «موتور گفتار» برای واژه‌های بی‌صدا", "3) Machine pronunciation of the “Speech engine” for silent words"), SttSettings.useTts(this)) { SttSettings.setUseTts(this, it) }
        check(AppLang.t("۴) تشخیص‌دهندهٔ خود گوشی (دکمهٔ «گفتن دوباره»)", "4) The phone's own recognizer (the “say again” button)"), SttSettings.useSystem(this)) { SttSettings.setUseSystem(this, it) }
        check(AppLang.t("۵) هوش مصنوعی (نیازمند ورود به حساب و اینترنت)", "5) AI (needs sign-in and internet)"), SttSettings.useAi(this)) { SttSettings.setUseAi(this, it) }

        section(AppLang.t("مدل تشخیص گفتار", "Speech model"), modelSpinner)
        modelStatus = label("", 10.5f, secondary = true)
        content.addView(modelStatus, lp(3))
        content.addView(button(AppLang.t("دانلود / مدیریت مدل‌ها (Whisper، Vosk)", "Download / manage models (Whisper, Vosk)"), filled = false) {
            startActivity(Intent(this, AutoSubtitleActivity::class.java))
        }, lp(4))
        content.addView(button(AppLang.t("🗣 موتور گفتار (تلفظ ماشینی)", "🗣 Speech engine (machine pronunciation)"), filled = false) {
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
        modelSpinner.onItemSelectedListener = listener { pos ->
            if (!modelsReady) return@listener
            SttSettings.setModelId(this, models.getOrNull(pos)?.id.orEmpty())
        }
        loadDictionaries()
    }

    override fun onResume() {
        super.onResume()
        if (::modelSpinner.isInitialized) loadModels()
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

    private fun loadModels() {
        val inst = SttRecognizers.installed(this)
        models = listOf<SpeechModels.Model?>(null) + inst
        modelSpinner.adapter = ThemedSpinnerAdapter(
            this, listOf(AppLang.t("خودکار", "Automatic")) + inst.map { it.title }, textColor(), color(R.attr.appSurface)
        )
        modelSpinner.setSelection(models.indexOfFirst { it?.id == SttSettings.modelId(this) }.coerceAtLeast(0))
        modelsReady = true
        modelStatus.text = if (inst.isEmpty()) {
            AppLang.t(
                "هیچ مدلی نصب نیست. بدون مدل هم تطبیق با صدای واژه‌ها و تلفظ ماشینی کار می‌کند؛ ولی نوشتن واژه‌های بی‌صدا به مدل (یا هوش مصنوعی) نیاز دارد.",
                "No model is installed. Matching with word voices and machine pronunciation works without one; but writing silent words needs a model (or AI)."
            )
        } else {
            AppLang.t("${inst.size} مدل نصب است.", "${inst.size} models are installed.")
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

    override fun onDestroy() {
        indexJob?.cancel()
        super.onDestroy()
    }
}
