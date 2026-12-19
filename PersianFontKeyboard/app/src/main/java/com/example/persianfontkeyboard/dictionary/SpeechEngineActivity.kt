package com.example.persianfontkeyboard.dictionary

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import android.widget.AdapterView
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import java.util.Locale
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.AudioFxUi
import com.example.persianfontkeyboard.SpeechQuick
import com.example.persianfontkeyboard.showStyled
import androidx.appcompat.app.AlertDialog

/**
 * «موتور گفتار»: انتخاب موتور و صدای تلفظ ماشینی، زبان خواندن آوانگاری، سرعت و زیر و بمی،
 * اصلاح آوانگاری برای تلفظ دقیق‌تر، و آزمایش صدا.
 */
class SpeechEngineActivity : BaseDictActivity() {

    private var tts: TextToSpeech? = null
    private var engines: List<Pair<String, String>> = emptyList()      // (بسته، برچسب)
    private var latinVoices: List<Pair<String, String>> = emptyList()  // (نام صدا، عنوان)
    private var farsiVoices: List<Pair<String, String>> = emptyList()
    private var loading = true

    private lateinit var engineSpinner: Spinner
    private lateinit var langSpinner: Spinner
    private lateinit var latinVoiceSpinner: Spinner
    private lateinit var farsiVoiceSpinner: Spinner
    private lateinit var modeSpinner: Spinner
    private lateinit var backendSpinner: Spinner
    private lateinit var edgeBox: LinearLayout
    private lateinit var piperBox: LinearLayout
    private lateinit var xttsBox: LinearLayout
    private lateinit var piperModeSpinner: Spinner
    private lateinit var piperOfflineBox: LinearLayout
    private lateinit var piperServerBox: LinearLayout
    private lateinit var piperStatus: TextView
    private lateinit var piperHealth: TextView
    private lateinit var piperDownloadBtn: android.widget.Button
    private lateinit var piperTestBtn: android.widget.Button
    private lateinit var installedVoicesBox: LinearLayout
    @Volatile private var piperDownloading = false
    @Volatile private var piperCancel = false
    private lateinit var status: TextView
    private lateinit var prepared: TextView
    private lateinit var testBox: EditText
    private lateinit var rateLabel: TextView
    private lateinit var pitchLabel: TextView
    private lateinit var fxLabel: TextView
    private lateinit var fxCacheBtn: android.widget.Button
    private val audio by lazy { AudioHelper(this) }

    override fun screenTitle(): String = AppLang.t("موتور گفتار", "Speech engine")

    /**
     * انتخاب دستی مدل از حافظه (چندفایلی): بستهٔ tar.bz2 / tar.gz / zip، یا دو فایل x.onnx + x.onnx.json (مدل خام Piper که روی
     * گوشی تبدیل می‌شود)، یا یک وکودر Matcha (hifigan / vocos .onnx).
     */
    private val pickPiperModel = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNullOrEmpty()) return@registerForActivityResult
        piperStatus.text = AppLang.t("در حال نصب مدل…", "Installing the model…")
        Thread {
            val before = PiperLocal.installed(this)
            val err: String? = try {
                val dir = java.io.File(cacheDir, "tts_import").apply { deleteRecursively(); mkdirs() }
                val files = uris.mapIndexedNotNull { i, uri -> copyPicked(uri, dir, i) }
                if (files.isEmpty()) AppLang.t("فایل باز نشد.", "Couldn't open the file.")
                else PiperLocal.importFiles(this, files)
            } catch (e: Exception) {
                e.message ?: e.javaClass.simpleName
            }
            runOnUiThread {
                refreshPiperStatus()
                toast(err ?: AppLang.t("مدل نصب شد.", "The model is installed."))
                if (err == null && !isFinishing && !isDestroyed) {
                    checkInstalledVoice(PiperLocal.installed(this).firstOrNull { it !in before })
                }
            }
        }.start()
    }

    /** فایل انتخاب‌شده را با نام اصلی در [dir] کپی می‌کند (نام برای تشخیص نوع مدل لازم است). */
    private fun copyPicked(uri: Uri, dir: java.io.File, index: Int): java.io.File? {
        var name: String? = null
        try {
            contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) name = c.getString(0)
            }
        } catch (_: Exception) {
        }
        val safe = (name ?: uri.lastPathSegment ?: "file$index").substringAfterLast('/').ifBlank { "file$index" }
        val out = java.io.File(dir, safe)
        val stream = contentResolver.openInputStream(uri) ?: return null
        stream.use { ins -> out.outputStream().use { ins.copyTo(it) } }
        return out
    }

    /** «جداسازی صدا برای دوبلهٔ پیشرفته»: انتخاب دستی فایل مدل ONNX از حافظه. */
    private var dubSepPanel: DubSepPanel? = null
    private val pickDubSepModel = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) dubSepPanel?.onFilePicked(uri)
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
                AppLang.t("واژه‌هایی که صدای ضبط‌شده ندارند با موتور گفتار گوشی خوانده می‌شوند (نماد 🔈). ", "Words without recorded audio are read with the phone's speech engine (icon 🔈). ") +
                    AppLang.t("کیفیت و صدای آن به موتور و صداهای نصب‌شدهٔ گوشی شما بستگی دارد؛ همین‌جا می‌توانید آن‌ها را تنظیم کنید.", "Its quality and voice depend on the engine and installed voices on your phone; you can adjust them right here."),
                11.5f, secondary = true
            )
        )
        status = label("", 11.5f, secondary = true)
        content.addView(status, lp(8))

        fun section(title: String, v: View) {
            content.addView(label(title, 11.5f, secondary = true), lp(12))
            content.addView(v, lp(3))
        }

        engineSpinner = spinner(listOf("…"))
        langSpinner = spinner(SpeechSettings.READ_LANGS.map { it.second })
        latinVoiceSpinner = spinner(listOf(AppLang.t("خودکار", "Automatic")))
        farsiVoiceSpinner = spinner(listOf(AppLang.t("خودکار", "Automatic")))
        modeSpinner = spinner(SpeechSettings.MODE_TITLES)

        buildNeuralSection(content, ::section)

        // مدل جداسازی گفتار از صدای محیط (دوبلهٔ پیشرفته در ترجمهٔ زنده): دانلود، وارد کردن فایل، حذف
        val dubSep = DubSepPanel(this) { pickDubSepModel.launch(arrayOf("*/*")) }
        dubSepPanel = dubSep
        section(AppLang.t("🎬 جداسازی صدا برای دوبلهٔ پیشرفته", "🎬 Voice separation for advanced dubbing"), dubSep.view)

        section(AppLang.t("موتور گفتار گوشی", "Phone speech engine"), engineSpinner)
        content.addView(
            label(
                AppLang.t(
                    "برای زبان فارسی با خط عربی-فارسی حتما از پلی استور اپلیکیشن eSpeak NG را نصب کنید.",
                    "For Persian in the Arabic-Persian script, be sure to install the eSpeak NG app from the Play Store."
                ),
                11f, secondary = true
            ),
            lp(4)
        )
        content.addView(
            button(AppLang.t("⬇ دانلود eSpeak NG از پلی استور", "⬇ Get eSpeak NG on Google Play"), filled = false) { openEspeakNgOnPlay() },
            lp(4)
        )
        section(AppLang.t("چه چیزی خوانده شود؟", "What should be read?"), modeSpinner)
        section(AppLang.t("زبان خواندن آوانگاری لاتین", "Reading language of Latin transcription"), langSpinner)
        content.addView(
            label(
                AppLang.t("برای آوانگاری‌هایی مثل adam یا ahura، صدای آلمانی/ایتالیایی/اسپانیایی گاهی واکه‌ها را ساده‌تر و نزدیک‌تر به فارسی می‌خواند.", "For transcriptions like adam or ahura, a German/Italian/Spanish voice sometimes reads vowels more simply and closer to Persian."),
                10.5f, secondary = true
            ),
            lp(2)
        )
        section(AppLang.t("صدا برای آوانگاری (تغییر صدا)", "Voice for transcription (change voice)"), latinVoiceSpinner)
        section(AppLang.t("صدا برای متن فارسی", "Voice for Persian text"), farsiVoiceSpinner)

        // سرعت و زیر و بمی
        rateLabel = label("", 11.5f, secondary = true)
        content.addView(rateLabel, lp(14))
        val rateBar = SeekBar(this).apply { max = 150 }          // 0.50 .. 2.00
        content.addView(rateBar, lp(0))
        pitchLabel = label("", 11.5f, secondary = true)
        content.addView(pitchLabel, lp(10))
        val pitchBar = SeekBar(this).apply { max = 150 }         // 0.50 .. 2.00
        content.addView(pitchBar, lp(0))

        val rate0 = SpeechSettings.rate(this)
        val pitch0 = SpeechSettings.pitch(this)
        rateBar.progress = ((rate0 * 100) - 50).toInt().coerceIn(0, 150)
        pitchBar.progress = ((pitch0 * 100) - 50).toInt().coerceIn(0, 150)
        updateRateLabel(rate0)
        updatePitchLabel(pitch0)
        rateBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                val v = (50 + p) / 100f
                updateRateLabel(v)
                if (fromUser) SpeechSettings.setRate(this@SpeechEngineActivity, v)
            }
            override fun onStartTrackingTouch(s: SeekBar?) = Unit
            override fun onStopTrackingTouch(s: SeekBar?) = Unit
        })
        pitchBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                val v = (50 + p) / 100f
                updatePitchLabel(v)
                if (fromUser) SpeechSettings.setPitch(this@SpeechEngineActivity, v)
            }
            override fun onStartTrackingTouch(s: SeekBar?) = Unit
            override fun onStopTrackingTouch(s: SeekBar?) = Unit
        })

        // افکت صدا (فهرست آن با «تنظیم آهنگ ← افکت صدا» مشترک و همگام است)
        content.addView(label(AppLang.t("افکت صدا", "Sound effect"), 11.5f, secondary = true), lp(14))
        fxLabel = label("", 13f)
        content.addView(fxLabel, lp(3))
        content.addView(
            button(AppLang.t("🎛 انتخاب / افزودن افکت صدا", "🎛 Choose / add a sound effect"), filled = false) {
                AudioFxUi.pick(
                    this, SpeechSettings.fxId(this),
                    onPick = { fx ->
                        SpeechSettings.setFxId(this, fx.id)
                        updateFxLabel()
                    },
                    onDeleted = { id ->
                        if (id == SpeechSettings.fxId(this)) SpeechSettings.setFxId(this, "none")
                        updateFxLabel()
                    }
                )
            },
            lp(4)
        )
        content.addView(
            label(
                AppLang.t(
                    "افکت انتخاب‌شده روی همهٔ جاهایی که موتور گفتار می‌خواند اعمال می‌شود (جزئیات واژه، بازی واژه‌ها، پخش پشت‌سرهم، خواندن متن کیبورد و…). فهرست افکت‌ها با «تنظیم آهنگ ← افکت صدا» یکی است: هر افکتی که آن‌جا یا این‌جا اضافه شود در دیگری هم دیده می‌شود.",
                    "The chosen effect is applied everywhere the speech engine reads (word details, word game, continuous playback, keyboard text reading, …). The effect list is the same as “Audio studio → Audio effect”: any effect added there or here shows up in the other too."
                ),
                10.5f, secondary = true
            ),
            lp(2)
        )
        updateFxLabel()

        // کاربر تصمیم می‌گیرد افکت کجاهای دیگر هم اعمال شود
        content.addView(label(AppLang.t("افکت کجاهای دیگر هم اعمال شود؟", "Where else should the effect apply?"), 11.5f, secondary = true), lp(12))
        fun fxOption(text: String, note: String, get: () -> Boolean, set: (Boolean) -> Unit) {
            content.addView(
                CheckBox(this).apply {
                    this.text = text
                    textSize = 12.5f
                    setTextColor(textColor())
                    isChecked = get()
                    setOnCheckedChangeListener { _, on -> set(on) }
                },
                lp(4)
            )
            content.addView(label(note, 10.5f, secondary = true), lp(0))
        }
        fxOption(
            AppLang.t("روی صدای ضبط‌شده و لینک صوتی واژه‌ها هم اعمال شود", "Also apply to recorded audio and audio links of words"),
            AppLang.t("خاموش: فقط تلفظ ماشینی افکت می‌گیرد و صدای ضبط‌شده همان‌طور که هست پخش می‌شود.", "Off: only machine pronunciation gets the effect; recorded audio plays as it is."),
            { SpeechSettings.fxOnRecorded(this) }, { SpeechSettings.setFxOnRecorded(this, it) }
        )
        fxOption(
            AppLang.t("روی تلفظ ماشینیِ «تشخیص گفتار» هم اعمال شود", "Also apply to the machine pronunciation used by speech recognition"),
            AppLang.t("خاموش (پیشنهادی): افکت می‌تواند دقت مقایسهٔ تلفظ را کم کند.", "Off (recommended): the effect can lower the accuracy of pronunciation comparison."),
            { SpeechSettings.fxOnStt(this) }, { SpeechSettings.setFxOnStt(this, it) }
        )
        fxOption(
            AppLang.t("روی راهنمای صوتی تالار (VR) هم اعمال شود", "Also apply to the VR hall voice guide"),
            AppLang.t("روشن: راهنمای تالار هم با موتور و صدای همین صفحه خوانده می‌شود، نه با موتور پیش‌فرض گوشی.", "On: the hall guide is also read with this page's engine and voice, not the phone's default engine."),
            { SpeechSettings.fxOnVr(this) }, { SpeechSettings.setFxOnVr(this, it) }
        )

        // پاک‌کردن دستیِ کش افکت
        fxCacheBtn = button("", filled = false) {
            audio.stop()
            val n = AudioHelper.clearFxCache(this)
            updateFxCacheLabel()
            toast(
                if (n > 0) AppLang.t("کش افکت پاک شد (${n} فایل).", "Effect cache cleared ($n files).")
                else AppLang.t("کش افکت خالی بود.", "The effect cache was already empty.")
            )
        }
        content.addView(fxCacheBtn, lp(8))
        content.addView(
            label(
                AppLang.t(
                    "صداهای پردازش‌شده با افکت برای پخش سریع‌تر ذخیره می‌شوند (حداکثر حدود ۶۰ فایل). پاک‌کردن کش چیزی از واژه‌ها و تنظیمات کم نمی‌کند؛ صدا دوباره ساخته می‌شود.",
                    "Audio processed with the effect is stored for faster playback (up to about 60 files). Clearing the cache doesn't remove anything from your words or settings; the audio is simply rebuilt."
                ),
                10.5f, secondary = true
            ),
            lp(2)
        )
        updateFxCacheLabel()

        // گزینه‌ها
        content.addView(
            CheckBox(this).apply {
                text = AppLang.t("اصلاح آوانگاری برای تلفظ دقیق‌تر (ā→aa، š→sh، x→kh، θ→th و…)", "Fix the transcription for more accurate pronunciation (ā→aa, š→sh, x→kh, θ→th, …)")
                textSize = 12.5f
                setTextColor(textColor())
                isChecked = SpeechSettings.smartPrep(this@SpeechEngineActivity)
                setOnCheckedChangeListener { _, on ->
                    SpeechSettings.setSmartPrep(this@SpeechEngineActivity, on)
                    refreshPrepared()
                }
            },
            lp(14)
        )
        content.addView(
            CheckBox(this).apply {
                text = AppLang.t("پخش خودکار تلفظ هنگام باز شدن جزئیات واژه", "Auto-play the pronunciation when word details open")
                textSize = 12.5f
                setTextColor(textColor())
                isChecked = SpeechSettings.autoPlay(this@SpeechEngineActivity)
                setOnCheckedChangeListener { _, on -> SpeechSettings.setAutoPlay(this@SpeechEngineActivity, on) }
            },
            lp(4)
        )

        // آزمایش
        content.addView(label(AppLang.t("آزمایش صدا (آوانگاری لاتین، یا متن فارسی برای صدای فارسی)", "Test the voice (a Latin transcription, or Persian text for a Persian voice)"), 11.5f, secondary = true), lp(14))
        testBox = input(AppLang.t("مثلاً: xšāyaθiya یا ahura-mazdā", "For example: xšāyaθiya or ahura-mazdā")).apply { setText("ahura-mazdā") }
        content.addView(com.example.persianfontkeyboard.translate.TranslateQuick.withIcon(this, testBox, com.example.persianfontkeyboard.translate.TranslateQuick.button(this, testBox, "speech", 36)), lp(3))
        prepared = label("", 11f, secondary = true)
        content.addView(prepared, lp(4))
        testBox.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) = Unit
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) = refreshPrepared()
        })
        content.addView(button(AppLang.t("🔈 آزمایش با این تنظیمات", "🔈 Test with these settings")) {
            audio.speakPlan(testPlan(), { toast(it) })
        }, lp(8))
        content.addView(button(AppLang.t("🐢 آزمایش آهسته", "🐢 Test slowly"), filled = false) {
            audio.speakPlan(testPlan(), { toast(it) }, slow = true)
        }, lp(4))

        // ابزارهای سیستم
        content.addView(button(AppLang.t("تنظیمات موتور گفتار سیستم (دانلود صدا و زبان)", "System speech engine settings (download voices and languages)"), filled = false) { openSystemTts() }, lp(14))
        content.addView(button(AppLang.t("نصب / به‌روزرسانی داده‌های صدا", "Install / update voice data"), filled = false) { installVoiceData() }, lp(4))
        content.addView(button(AppLang.t("🎤 موتور تبدیل صدا به متن", "🎤 Speech-to-text engine"), filled = false) {
            startActivity(Intent(this, SttEngineActivity::class.java))
        }, lp(4))
        content.addView(button(AppLang.t("بازنشانی همهٔ تنظیمات", "Reset all settings"), filled = false) {
            SpeechSettings.reset(this)
            toast(AppLang.t("تنظیمات به پیش‌فرض برگشت.", "Settings went back to default."))
            recreate()
        }, lp(4))

        // رویدادها (پس از پر شدن اسپینرها فعال می‌شوند)
        modeSpinner.setSelection(SpeechSettings.mode(this))
        langSpinner.setSelection(
            SpeechSettings.READ_LANGS.indexOfFirst { it.first == SpeechSettings.readLang(this) }.coerceAtLeast(0)
        )
        modeSpinner.onItemSelectedListener = listener { pos ->
            SpeechSettings.setMode(this, pos)
            refreshPrepared()
        }
        langSpinner.onItemSelectedListener = listener { pos ->
            val newLang = SpeechSettings.READ_LANGS[pos].first
            if (newLang != SpeechSettings.readLang(this)) {
                SpeechSettings.setReadLang(this, newLang)
                SpeechSettings.setVoiceLatin(this, "")
                fillVoiceSpinners()
            }
            refreshPrepared()
        }
        latinVoiceSpinner.onItemSelectedListener = listener { pos ->
            val name = latinVoices.getOrNull(pos)?.first
            if (name != null && name != SpeechSettings.voiceLatin(this)) SpeechSettings.setVoiceLatin(this, name)
        }
        farsiVoiceSpinner.onItemSelectedListener = listener { pos ->
            val name = farsiVoices.getOrNull(pos)?.first
            if (name != null && name != SpeechSettings.voiceFarsi(this)) SpeechSettings.setVoiceFarsi(this, name)
        }
        engineSpinner.onItemSelectedListener = listener { pos ->
            val pkg = engines.getOrNull(pos)?.first.orEmpty()
            val effective = SpeechSettings.engine(this).ifEmpty {
                try { tts?.defaultEngine.orEmpty() } catch (e: Exception) { "" }
            }
            if (pkg.isNotEmpty() && pkg != effective) {
                SpeechSettings.setEngine(this, pkg)
                SpeechSettings.setVoiceLatin(this, "")
                SpeechSettings.setVoiceFarsi(this, "")
                startTts()
            }
        }
        refreshPrepared()
        startTts()
    }

    /** متن آزمایش: اگر با خط فارسی/عربی نوشته شده باشد برای صدای فارسی خوانده می‌شود، وگرنه همان قاعدهٔ آوانگاری. */
    private fun testPlan(): SpeechSettings.Plan? {
        val t = testBox.text.toString()
        val persian = t.any { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.ARABIC }
        return if (persian) SpeechQuick.planFor(this, t) else SpeechSettings.plan(this, t, "")
    }

    private fun watch(e: EditText, save: (String) -> Unit) {
        e.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) = Unit
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) = save(s?.toString().orEmpty())
        })
    }

    private fun urlInput(hint: String, value: String): EditText = input(hint).apply {
        inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
        textDirection = View.TEXT_DIRECTION_LTR
        setText(value)
    }

    /** نوع موتور (موتور گوشی / Edge TTS / Piper / XTTS) و تنظیمات هر کدام. */
    private fun buildNeuralSection(content: LinearLayout, section: (String, View) -> Unit) {
        backendSpinner = spinner(SpeechSettings.BACKEND_TITLES)
        section(AppLang.t("نوع موتور گفتار", "Speech engine type"), backendSpinner)

        fun box() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun note(text: String) = label(text, 10.5f, secondary = true)

        // Microsoft Edge TTS
        edgeBox = box()
        val edgeVoiceSpinner = spinner(NeuralTts.EDGE_VOICES.map { it.second })
        edgeBox.addView(label(AppLang.t("صدای فارسی Edge", "Edge Persian voice"), 11.5f, secondary = true), lp(8))
        edgeBox.addView(edgeVoiceSpinner, lp(3))
        edgeBox.addView(
            note(
                AppLang.t(
                    "رایگان و بدون کلید است، ولی به اینترنت نیاز دارد. صدای هر متن پس از اولین بار روی گوشی ذخیره می‌شود و دفعهٔ بعد بدون اینترنت پخش می‌شود. اگر اینترنت نبود، با موتور گوشی خوانده می‌شود. آوانگاری لاتین با صدای عصبی همان زبانِ «زبان خواندن آوانگاری» خوانده می‌شود.",
                    "Free and keyless, but it needs the internet. Each text's audio is stored on the phone after the first time and then plays offline. Without internet, the phone engine reads instead. Latin transcriptions are read by the neural voice of the chosen “reading language”."
                )
            ),
            lp(3)
        )
        edgeVoiceSpinner.setSelection(
            NeuralTts.EDGE_VOICES.indexOfFirst { it.first == SpeechSettings.edgeVoice(this) }.coerceAtLeast(0), false
        )
        edgeVoiceSpinner.onItemSelectedListener = listener { pos ->
            NeuralTts.EDGE_VOICES.getOrNull(pos)?.let { SpeechSettings.setEdgeVoice(this, it.first) }
        }

        // Piper (آفلاین روی گوشی و/یا سرور)
        piperBox = box()
        piperModeSpinner = spinner(SpeechSettings.PIPER_MODE_TITLES)
        piperBox.addView(label(AppLang.t("حالت Piper", "Piper mode"), 11.5f, secondary = true), lp(8))
        piperBox.addView(piperModeSpinner, lp(3))

        // — بخش آفلاین
        piperOfflineBox = box()
        piperOfflineBox.addView(label(AppLang.t("Piper آفلاین (روی خود گوشی؛ بدون اینترنت و بدون سرور)", "Offline Piper (on the phone itself; no internet, no server)"), 11.5f, secondary = true), lp(10))
        // نوار سلامت: نسخهٔ موتور · مدل فعال · آخرین آزمایش
        piperHealth = label("", 10.5f, secondary = true)
        piperOfflineBox.addView(piperHealth, lp(3))
        piperStatus = label("", 11f)
        piperOfflineBox.addView(piperStatus, lp(3))
        val voiceSpinner = spinner(PiperLocal.VOICES.map { "${it.title} · ≈${it.sizeMb} MB" })
        piperOfflineBox.addView(voiceSpinner, lp(4))
        piperDownloadBtn = button(AppLang.t("⬇ دانلود مدل صدا", "⬇ Download voice model")) {
            toggleVoiceDownload(PiperLocal.VOICES[voiceSpinner.selectedItemPosition.coerceIn(0, PiperLocal.VOICES.size - 1)])
        }
        piperOfflineBox.addView(piperDownloadBtn, lp(4))
        piperOfflineBox.addView(
            button(AppLang.t("📂 انتخاب فایل مدل (بسته، یا .onnx + .json، یا وکودر)", "📂 Choose model file (package, .onnx + .json, or vocoder)"), filled = false) {
                pickPiperModel.launch(arrayOf("*/*"))
            },
            lp(4)
        )
        piperOfflineBox.addView(
            button(AppLang.t("🗑 حذف مدل آفلاین", "🗑 Delete offline model"), filled = false) {
                PiperLocal.delete(this)
                refreshPiperStatus()
                toast(AppLang.t("مدل آفلاین حذف شد.", "The offline model was deleted."))
            },
            lp(4)
        )

        piperTestBtn = button(AppLang.t("🧪 آزمایش کامل موتور آفلاین", "🧪 Full offline engine test"), filled = false) { runPiperSelfTest() }
        piperOfflineBox.addView(piperTestBtn, lp(4))

        // صداهای نصب‌شده (انتخاب / حذف هر کدام)
        piperOfflineBox.addView(label(AppLang.t("صداهای نصب‌شده", "Installed voices"), 11.5f, secondary = true), lp(14))
        installedVoicesBox = box()
        piperOfflineBox.addView(installedVoicesBox, lp(3))

        // فهرست زندهٔ صداها، لینک مخزن‌ها و دانلود از نشانی دلخواه
        piperOfflineBox.addView(label(AppLang.t("صداهای بیشتر (زبان‌های دیگر)", "More voices (other languages)"), 11.5f, secondary = true), lp(14))
        piperOfflineBox.addView(
            button(AppLang.t("📚 همهٔ صداهای Piper (فهرست زنده)", "📚 All Piper voices (live list)")) { showPiperCatalog() },
            lp(4)
        )
        piperOfflineBox.addView(
            button(AppLang.t("🏪 مخازن مدل (GitHub / Hugging Face)", "🏪 Model stores (GitHub / Hugging Face)")) { showModelStores() },
            lp(4)
        )
        piperOfflineBox.addView(
            button(AppLang.t("🔗 لینک مخزن‌ها در مرورگر", "🔗 Repository links in the browser"), filled = false) { showRepoLinks() },
            lp(4)
        )
        piperOfflineBox.addView(
            button(AppLang.t("⬇ دانلود از نشانی دلخواه (tar.bz2 / zip)", "⬇ Download from a custom link (tar.bz2 / zip)"), filled = false) { askPiperUrl() },
            lp(4)
        )
        piperOfflineBox.addView(
            note(
                AppLang.t(
                    "موتور آفلاین (sherpa-onnx) هنگام ساخت برنامه همراه آن می‌شود. مدل صدا هم یا همراه برنامه است، یا همین‌جا دانلود می‌شود (بستهٔ vits-piper-fa_IR-… حدود ۶۰ مگابایت)، یا خودتان فایل بسته را انتخاب می‌کنید. بعد از نصب، صدا کاملاً بدون اینترنت ساخته می‌شود.",
                    "The offline engine (sherpa-onnx) is bundled at build time. The voice model is either bundled too, downloaded right here (the vits-piper-fa_IR-… package is about 60 MB), or you pick the package file yourself. Once installed, audio is created fully offline."
                )
            ),
            lp(3)
        )
        piperBox.addView(piperOfflineBox, lp(0))

        // — بخش سرور (آنلاین)
        piperServerBox = box()
        piperServerBox.addView(label(AppLang.t("نشانی سرور Piper (حالت آنلاین)", "Piper server address (online mode)"), 11.5f, secondary = true), lp(12))
        val piperUrlEdit = urlInput("http://192.168.1.10:5000", SpeechSettings.piperUrl(this)).also { e ->
            watch(e) { SpeechSettings.setPiperUrl(this, it) }
        }
        piperServerBox.addView(piperUrlEdit, lp(3))
        piperServerBox.addView(label(AppLang.t("نام صدا (اختیاری)", "Voice name (optional)"), 11.5f, secondary = true), lp(8))
        piperServerBox.addView(input(AppLang.t("نام صدای فارسی روی سرور، مثلاً Nava", "Persian voice name on the server, e.g. Nava")).also { e ->
            e.setText(SpeechSettings.piperVoice(this))
            watch(e) { SpeechSettings.setPiperVoice(this, it) }
        }, lp(3))
        piperServerBox.addView(
            button(AppLang.t("🔌 آزمایش اتصال به سرور", "🔌 Test the server connection"), filled = false) {
                pingServer(piperUrlEdit.text.toString())
            },
            lp(4)
        )
        piperServerBox.addView(
            note(
                AppLang.t(
                    "برای حالت آنلاین، سرور Piper را (مثلاً python -m piper.http_server) روی رایانه‌تان یا در Termux اجرا کنید و نشانی را بنویسید. ۱۲۷٫۰٫۰٫۱ یعنی خود گوشی؛ برای رایانه، IP رایانه را بنویسید (هر دو در یک وای‌فای). اگر سرورتان فقط GET دارد، نشانی را با {text} بنویسید: http://192.168.1.10:5000/?text={text}. نشانی http فقط برای شبکهٔ خودتان مناسب است.",
                    "For online mode, run a Piper server (e.g. python -m piper.http_server) on your computer or in Termux and enter its address. 127.0.0.1 means this phone itself; for a computer use its IP (same Wi-Fi). If your server only supports GET, put {text} in the address: http://192.168.1.10:5000/?text={text}. http addresses are only suitable for your own network."
                )
            ),
            lp(3)
        )
        piperBox.addView(piperServerBox, lp(0))

        piperModeSpinner.setSelection(SpeechSettings.piperMode(this), false)
        piperModeSpinner.onItemSelectedListener = listener { pos ->
            SpeechSettings.setPiperMode(this, pos)
            updatePiperVisibility()
        }
        updatePiperVisibility()
        refreshPiperStatus()
        // اگر مدل همراه برنامه است، یک‌بار در پس‌زمینه باز می‌شود
        Thread {
            PiperLocal.ensureBundled(this)
            runOnUiThread { if (!isFinishing && !isDestroyed) refreshPiperStatus() }
        }.start()

        // XTTS (+ ParsVoice)
        xttsBox = box()
        xttsBox.addView(label(AppLang.t("نشانی سرور XTTS", "XTTS server address"), 11.5f, secondary = true), lp(8))
        val xttsUrlEdit = urlInput("http://192.168.1.10:8020", SpeechSettings.xttsUrl(this)).also { e ->
            watch(e) { SpeechSettings.setXttsUrl(this, it) }
        }
        xttsBox.addView(xttsUrlEdit, lp(3))
        xttsBox.addView(label(AppLang.t("صدای مرجع (اختیاری)", "Reference voice (optional)"), 11.5f, secondary = true), lp(8))
        xttsBox.addView(input(AppLang.t("نام صدای مرجع روی سرور (speaker_wav)؛ خالی = نخستین صدای سرور", "Reference voice name on the server (speaker_wav); empty = the server's first voice")).also { e ->
            e.setText(SpeechSettings.xttsSpeaker(this))
            watch(e) { SpeechSettings.setXttsSpeaker(this, it) }
        }, lp(3))
        xttsBox.addView(label(AppLang.t("زبان درخواست (اختیاری)", "Request language (optional)"), 11.5f, secondary = true), lp(8))
        xttsBox.addView(input(AppLang.t("خالی = fa؛ اگر سرور fa را نمی‌پذیرد مثلاً ar", "Empty = fa; if the server rejects fa, try e.g. ar")).also { e ->
            e.setText(SpeechSettings.xttsLang(this))
            watch(e) { SpeechSettings.setXttsLang(this, it) }
        }, lp(3))
        xttsBox.addView(
            button(AppLang.t("🔌 آزمایش اتصال به سرور", "🔌 Test the server connection"), filled = false) {
                pingServer(xttsUrlEdit.text.toString())
            },
            lp(4)
        )
        xttsBox.addView(
            note(
                AppLang.t(
                    "سرور XTTS (مثلاً xtts-api-server) را اجرا کنید و مدل فارسی مثل ParsVoice را در آن بارگذاری کنید؛ این برنامه متن را به /tts_to_audio/ می‌فرستد و فایل WAV می‌گیرد. زبان درخواست «fa» است (برای آوانگاری لاتین، زبان خواندن آن). روی CPU ممکن است چند ثانیه طول بکشد.",
                    "Run an XTTS server (e.g. xtts-api-server) and load a Persian model such as ParsVoice in it; the app posts the text to /tts_to_audio/ and gets a WAV file. The request language is “fa” (for Latin transcriptions, the reading language). On a CPU it can take a few seconds."
                )
            ),
            lp(3)
        )

        content.addView(edgeBox, lp(0))
        content.addView(piperBox, lp(0))
        content.addView(xttsBox, lp(0))

        backendSpinner.setSelection(SpeechSettings.backend(this), false)
        updateBackendBoxes()
        backendSpinner.onItemSelectedListener = listener { pos ->
            SpeechSettings.setBackend(this, pos)
            updateBackendBoxes()
        }
    }

    private fun updateBackendBoxes() {
        val b = SpeechSettings.backend(this)
        edgeBox.visibility = if (b == SpeechSettings.BACKEND_EDGE) View.VISIBLE else View.GONE
        piperBox.visibility = if (b == SpeechSettings.BACKEND_PIPER) View.VISIBLE else View.GONE
        xttsBox.visibility = if (b == SpeechSettings.BACKEND_XTTS) View.VISIBLE else View.GONE
    }

    /** بخش آفلاین در حالت «خودکار» و «فقط آفلاین»، بخش سرور در «خودکار» و «فقط آنلاین» دیده می‌شود. */
    private fun updatePiperVisibility() {
        if (!::piperOfflineBox.isInitialized) return
        val m = SpeechSettings.piperMode(this)
        piperOfflineBox.visibility = if (m != SpeechSettings.PIPER_ONLINE) View.VISIBLE else View.GONE
        piperServerBox.visibility = if (m != SpeechSettings.PIPER_OFFLINE) View.VISIBLE else View.GONE
    }

    private fun refreshPiperStatus() {
        if (!::piperStatus.isInitialized || piperDownloading) return
        piperStatus.text = PiperLocal.statusText(this)
        if (::piperHealth.isInitialized) piperHealth.text = PiperLocal.healthLine(this)
        // موتور 2.x (بدون espeak-ng): دکمه‌های Piper خاکستری می‌شوند و توضیحش بالا در وضعیت آمده است
        val usable = PiperLocal.engineBlocked() == null
        if (::piperDownloadBtn.isInitialized) {
            piperDownloadBtn.isEnabled = usable
            piperDownloadBtn.alpha = if (usable) 1f else 0.45f
        }
        if (::piperTestBtn.isInitialized) {
            piperTestBtn.isEnabled = usable
            piperTestBtn.alpha = if (usable) 1f else 0.45f
        }
        renderInstalledVoices()
    }

    /** فهرست صداهای نصب‌شده با دکمهٔ «فعال کن» و «حذف». */
    private fun renderInstalledVoices() {
        if (!::installedVoicesBox.isInitialized) return
        installedVoicesBox.removeAllViews()
        val names = PiperLocal.installed(this)
        if (names.isEmpty()) {
            installedVoicesBox.addView(label(AppLang.t("هنوز صدایی نصب نشده است.", "No voice is installed yet."), 10.5f, secondary = true))
            return
        }
        val active = PiperLocal.selectedName(this)
        for (n in names) {
            val card = card()
            val isActive = n == active
            card.addView(label((if (isActive) "✅ " else "") + n, 12.5f, bold = isActive))
            val fnd = PiperLocal.foundFor(this, n)
            if (fnd != null) {
                val extra = when (fnd.kind) {
                    PiperLocal.Kind.MATCHA -> " · " + AppLang.t("وکودر: ", "vocoder: ") + (fnd.vocoder?.name ?: "—")
                    else -> ""
                }
                card.addView(label(AppLang.t("خانواده: ", "Family: ") + PiperLocal.kindLabel(fnd.kind) + extra, 10.5f, secondary = true))
                card.addView(button(AppLang.t("🎙 گوینده: ", "🎙 Speaker: ") + PiperLocal.speakerOf(this, n), filled = false) { askSpeaker(n) }, lp(2))
            }
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            if (!isActive) {
                row.addView(button(AppLang.t("فعال کن", "Use this"), filled = false) {
                    PiperLocal.select(this, n)
                    refreshPiperStatus()
                    toast(AppLang.t("صدای $n فعال شد.", "Voice $n is now active."))
                }, lp(0, 1f))
            }
            row.addView(button(AppLang.t("🗑 حذف", "🗑 Delete"), filled = false) {
                Thread {
                    PiperLocal.deleteVoice(this, n)
                    runOnUiThread { if (!isFinishing && !isDestroyed) refreshPiperStatus() }
                }.start()
            }, lp(0, 1f))
            card.addView(row, lp(4))
            installedVoicesBox.addView(card, lp(6))
        }
    }

    // ---------------------------------------------------------------------------------
    // فهرست زندهٔ صداها، لینک مخزن‌ها، نشانی دلخواه
    // ---------------------------------------------------------------------------------

    /** شروع دانلود از فهرست/لینک؛ اگر دانلود دیگری در جریان باشد، آن را لغو نمی‌کند. true = شروع شد. */
    private fun startVoiceDownloadFromList(v: PiperLocal.Voice): Boolean {
        if (piperDownloading) {
            toast(AppLang.t("یک دانلود در جریان است؛ اول آن را لغو کنید یا صبر کنید.", "A download is in progress; cancel it or wait."))
            return false
        }
        toggleVoiceDownload(v)
        return true
    }

    private fun openLink(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: ActivityNotFoundException) {
            toast(AppLang.t("برنامه‌ای برای باز کردن لینک پیدا نشد.", "No app found to open the link."))
        }
    }

    private fun copyLink(url: String) {
        (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("link", url))
        toast(AppLang.t("لینک کپی شد.", "Link copied."))
    }

    /** پنجرهٔ فهرست صداهای Piper با جستجو؛ لمس «دانلود» همان دانلود و نصب معمول را شروع می‌کند. */
    private fun showPiperCatalog() {
        var dlg: AlertDialog? = null
        var items: List<PiperCatalog.Item> = emptyList()
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        val filter = input(AppLang.t("جستجو: زبان یا نام صدا (مثلاً fa، en_US، amir)", "Search: language or voice (e.g. fa, en_US, amir)"))
        val info = label(AppLang.t("در حال دریافت فهرست…", "Loading the list…"), 11f, secondary = true)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(filter)
        body.addView(info, lp(6))
        body.addView(list, lp(6))

        fun render() {
            list.removeAllViews()
            val have = PiperLocal.installed(this).toSet()
            val shown = items.filter { PiperCatalog.matches(it, filter.text.toString()) }
            for (v in shown.take(80)) {
                val card = card()
                val mark = if (v.id in have) "✅ " else ""
                card.addView(label(mark + v.title, 12.5f, bold = true))
                val size = if (v.sizeBytes > 0) " · ≈${v.sizeBytes / 1_048_576L} MB" else ""
                card.addView(label(v.id + size, 10.5f, secondary = true))
                card.addView(button(if (v.id in have) AppLang.t("↻ دانلود دوباره", "↻ Download again") else AppLang.t("⬇ دانلود", "⬇ Download")) {
                    if (startVoiceDownloadFromList(v.toVoice())) dlg?.dismiss()
                }, lp(4))
                list.addView(card, lp(6))
            }
            if (shown.size > 80) {
                list.addView(
                    label(AppLang.t("${shown.size - 80} مورد دیگر هست؛ جستجو را دقیق‌تر کنید.", "${shown.size - 80} more; narrow your search."), 10.5f, secondary = true),
                    lp(6)
                )
            }
            if (shown.isEmpty() && items.isNotEmpty()) {
                list.addView(label(AppLang.t("صدایی با این جستجو پیدا نشد.", "No voice matches this search."), 11f, secondary = true))
            }
        }

        fun load(force: Boolean) {
            info.text = AppLang.t("در حال دریافت فهرست…", "Loading the list…")
            Thread {
                val r = PiperCatalog.load(this, force)
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    items = r.items
                    info.text = if (r.fromFallback) AppLang.t(
                        "فهرست آنلاین خوانده نشد (${r.error ?: ""}). فقط صداهای داخلی برنامه نشان داده می‌شود.",
                        "The online list couldn't be read (${r.error ?: ""}). Only the app's built-in voices are shown."
                    ) else AppLang.t(
                        "${r.items.size} صدا از مخزن sherpa-onnx. هر بسته حدود ۶۰ تا ۸۰ مگابایت است.",
                        "${r.items.size} voices from the sherpa-onnx repository. Each package is about 60–80 MB."
                    )
                    render()
                }
            }.start()
        }

        watch(filter) { render() }
        body.addView(button(AppLang.t("🔄 به‌روزرسانی فهرست", "🔄 Refresh the list"), filled = false) { load(true) }, lp(8))
        body.addView(button(AppLang.t("🔗 باز کردن مخزن در مرورگر", "🔗 Open the repository in the browser"), filled = false) {
            openLink(PiperCatalog.RELEASE_PAGE)
        }, lp(4))

        val scroll = ScrollView(this).apply { addView(body, -1, -2) }
        dlg = AlertDialog.Builder(this)
            .setTitle(AppLang.t("صداهای Piper", "Piper voices"))
            .setView(scroll)
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
        load(false)
    }

    /** انتخاب شمارهٔ گوینده (sid) برای مدل‌های چندگوینده؛ تعداد گوینده‌ها از خود موتور پرسیده می‌شود. */
    private fun askSpeaker(name: String) {
        Thread {
            val f = PiperLocal.foundFor(this, name)
            val count = if (f != null) PiperLocal.speakerCount(f) else 0
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                val field = input(AppLang.t("شمارهٔ گوینده", "Speaker number")).apply {
                    inputType = android.text.InputType.TYPE_CLASS_NUMBER
                    setText(PiperLocal.speakerOf(this@SpeechEngineActivity, name).toString())
                }
                val hint = when {
                    count > 1 -> AppLang.t("این مدل $count گوینده دارد: شماره ۰ تا ${count - 1}.", "This model has $count speakers: 0 to ${count - 1}.")
                    count == 1 -> AppLang.t("این مدل تک‌گوینده است.", "This model has a single speaker.")
                    else -> AppLang.t("تعداد گوینده‌ها خوانده نشد؛ شماره‌ای بدهید (۰ = پیش‌فرض).", "The speaker count couldn't be read; enter a number (0 = default).")
                }
                val box = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(16), dp(8), dp(16), dp(4))
                    addView(label(hint, 11f, secondary = true))
                    addView(field, lp(6))
                }
                AlertDialog.Builder(this)
                    .setTitle(AppLang.t("گوینده", "Speaker") + " · " + name)
                    .setView(box)
                    .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                        val v = field.text.toString().trim().toIntOrNull() ?: 0
                        val fixed = if (count > 0) v.coerceIn(0, count - 1) else v.coerceAtLeast(0)
                        PiperLocal.setSpeaker(this, name, fixed)
                        refreshPiperStatus()
                        toast(AppLang.t("گوینده $fixed ذخیره شد.", "Speaker $fixed saved."))
                    }
                    .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                    .showStyled()
            }
        }.start()
    }

    /** مخازن مدل: مخزن‌های آماده + مخزن‌های کاربر (GitHub / Hugging Face)؛ مرور، جستجو و دانلود جدیدترین نسخه‌ها. */
    private fun showModelStores() {
        var dlg: AlertDialog? = null
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        fun render() {
            body.removeAllViews()
            body.addView(
                label(
                    AppLang.t(
                        "یک مخزن را باز کنید تا جدیدترین مدل‌هایش فهرست شود. بسته‌های sherpa-onnx (Piper، VITS، Kokoro، Matcha، Kitten)، مدل خام Piper (.onnx + .json)، پوشهٔ کامل مدل و وکودر پشتیبانی می‌شود. می‌توانید مخزن خودتان را هم اضافه کنید.",
                        "Open a repository to list its newest models. sherpa-onnx packages (Piper, VITS, Kokoro, Matcha, Kitten), raw Piper models (.onnx + .json), complete model folders and vocoders are supported. You can add your own repository too."
                    ),
                    11f, secondary = true
                )
            )
            for (spec in TtsModelRepos.allRepos(this)) {
                val card = card()
                card.addView(label(spec.label, 12.5f, bold = true))
                val where = (if (spec.source == TtsModelRepos.Source.HF) "Hugging Face" else "GitHub") + " · " + spec.shortName +
                    (if (spec.tags.isNotEmpty()) " · " + spec.tags.joinToString(", ") else "")
                card.addView(label(where, 10f, secondary = true).apply { textDirection = View.TEXT_DIRECTION_LTR }, lp(2))
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                row.addView(button(AppLang.t("📂 مرور و دانلود", "📂 Browse and download")) {
                    dlg?.dismiss()
                    browseRepo(spec)
                }, lp(0, 1f))
                if (!spec.builtin) {
                    row.addView(button(AppLang.t("🗑 حذف", "🗑 Remove"), filled = false) {
                        TtsModelRepos.removeCustom(this, spec)
                        render()
                    }, lp(0, 1f))
                }
                card.addView(row, lp(4))
                body.addView(card, lp(6))
            }
            body.addView(button(AppLang.t("➕ افزودن مخزن (GitHub / Hugging Face)", "➕ Add a repository (GitHub / Hugging Face)")) {
                askAddRepo { render() }
            }, lp(8))
            val hasToken = TtsModelRepos.githubToken(this).isNotBlank()
            body.addView(
                button(
                    if (hasToken) AppLang.t("🔑 توکن GitHub: ذخیره شده ✅", "🔑 GitHub token: saved ✅")
                    else AppLang.t("🔑 توکن GitHub (اختیاری؛ رفع محدودیت ۶۰ درخواست در ساعت)", "🔑 GitHub token (optional; lifts the 60 requests/hour limit)"),
                    filled = false
                ) { askGithubToken { render() } },
                lp(4)
            )
            body.addView(button(AppLang.t("🌐 لینک مخزن‌ها در مرورگر", "🌐 Repository links in the browser"), filled = false) { showRepoLinks() }, lp(4))
        }
        render()
        dlg = AlertDialog.Builder(this)
            .setTitle(AppLang.t("مخازن مدل صدا", "Voice model stores"))
            .setView(ScrollView(this).apply { addView(body, -1, -2) })
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    /**
     * توکن شخصی GitHub (اختیاری). بدون توکن GitHub ساعتی ۶۰ درخواست API می‌دهد؛ با توکن ۵٬۰۰۰. توکن بدون هیچ مجوز ویژه‌ای
     * (public read-only) کافی است. فقط در حافظهٔ خصوصی برنامه می‌ماند و فقط به api.github.com فرستاده می‌شود.
     */
    private fun askGithubToken(onDone: () -> Unit) {
        val field = input(AppLang.t("ghp_… یا github_pat_…", "ghp_… or github_pat_…")).apply {
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            textDirection = View.TEXT_DIRECTION_LTR
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(4))
            addView(
                label(
                    AppLang.t(
                        "بدون توکن، GitHub ساعتی فقط ۶۰ درخواست می‌دهد و فهرست مخزن‌ها ممکن است «محدودیت درخواست» بدهد. در github.com ← Settings ← Developer settings ← Personal access tokens یک توکن بدون هیچ مجوزی بسازید و اینجا بگذارید (۵٬۰۰۰ درخواست در ساعت). توکن فقط روی همین گوشی و فقط برای api.github.com استفاده می‌شود.",
                        "Without a token GitHub allows only 60 requests per hour and repository lists may be rate-limited. Create a token with no scopes at github.com → Settings → Developer settings → Personal access tokens and paste it here (5,000 requests per hour). It stays on this phone and is only sent to api.github.com."
                    ),
                    11f, secondary = true
                )
            )
            addView(field, lp(6))
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("توکن GitHub", "GitHub token"))
            .setView(box)
            .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                TtsModelRepos.setGithubToken(this, field.text.toString())
                toast(AppLang.t("ذخیره شد.", "Saved."))
                onDone()
            }
            .setNeutralButton(AppLang.t("حذف توکن", "Remove token")) { _, _ ->
                TtsModelRepos.setGithubToken(this, "")
                toast(AppLang.t("توکن حذف شد.", "Token removed."))
                onDone()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun askAddRepo(onAdded: () -> Unit) {
        val field = urlInput("owner/repo  |  https://github.com/…  |  https://huggingface.co/…", "")
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("افزودن مخزن", "Add a repository"))
            .setView(field)
            .setPositiveButton(AppLang.t("افزودن", "Add")) { _, _ ->
                val spec = TtsModelRepos.parseSpec(field.text.toString())
                when {
                    spec == null -> toast(AppLang.t("نشانی مخزن را درست وارد کنید (مثلاً k2-fsa/sherpa-onnx یا hf:rhasspy/piper-voices).", "Enter a valid repository (e.g. k2-fsa/sherpa-onnx or hf:rhasspy/piper-voices)."))
                    !TtsModelRepos.addCustom(this, spec) -> toast(AppLang.t("این مخزن از قبل هست.", "This repository is already there."))
                    else -> {
                        toast(AppLang.t("مخزن افزوده شد.", "Repository added."))
                        onAdded()
                    }
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    /** فهرست مدل‌های یک مخزن با جستجو؛ «دانلود» همان دانلود و نصب معمول را شروع می‌کند. */
    private fun browseRepo(spec: TtsModelRepos.Spec) {
        var dlg: AlertDialog? = null
        var items: List<TtsModelRepos.Item> = emptyList()
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        val filter = input(AppLang.t("جستجو: زبان، نام یا خانواده (مثلاً fa، kokoro، matcha، amir)", "Search: language, name or family (e.g. fa, kokoro, matcha, amir)"))
        val info = label(AppLang.t("در حال دریافت فهرست…", "Loading the list…"), 11f, secondary = true)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(filter)
        body.addView(info, lp(6))
        body.addView(list, lp(6))

        fun render() {
            list.removeAllViews()
            val have = PiperLocal.installed(this).toSet()
            val shown = items.filter { TtsModelRepos.matches(it, filter.text.toString()) }
            for (m in shown.take(60)) {
                val card = card()
                val safeId = m.id.replace(Regex("[^A-Za-z0-9._-]"), "_")
                val mark = if (safeId in have) "✅ " else ""
                card.addView(label(mark + m.title, 12.5f, bold = true).apply { textDirection = View.TEXT_DIRECTION_LTR })
                val size = if (m.sizeBytes > 0) " · ≈${m.sizeBytes / 1_048_576L} MB" else ""
                card.addView(label(m.detail + size, 10.5f, secondary = true))
                val btnText = when {
                    m.kind == TtsModelRepos.Kind.VOCODER -> AppLang.t("⬇ دانلود وکودر", "⬇ Download vocoder")
                    safeId in have -> AppLang.t("↻ دانلود دوباره", "↻ Download again")
                    else -> AppLang.t("⬇ دانلود و نصب", "⬇ Download and install")
                }
                card.addView(button(btnText) {
                    if (startVoiceDownloadFromList(m.toVoice())) dlg?.dismiss()
                }, lp(4))
                list.addView(card, lp(6))
            }
            if (shown.size > 60) {
                list.addView(
                    label(AppLang.t("${shown.size - 60} مورد دیگر هست؛ جستجو را دقیق‌تر کنید.", "${shown.size - 60} more; narrow your search."), 10.5f, secondary = true),
                    lp(6)
                )
            }
            if (shown.isEmpty() && items.isNotEmpty()) {
                list.addView(label(AppLang.t("موردی با این جستجو پیدا نشد.", "Nothing matches this search."), 11f, secondary = true))
            }
        }

        fun load(force: Boolean) {
            info.text = AppLang.t("در حال دریافت فهرست…", "Loading the list…")
            Thread {
                val r = TtsModelRepos.list(this, spec, force)
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    items = r.items
                    info.text = when {
                        r.error != null && r.items.isEmpty() -> r.error
                        r.items.isEmpty() -> AppLang.t("در این مخزن مدل قابل‌نصبی پیدا نشد.", "No installable model was found in this repository.")
                        else -> AppLang.t("${r.items.size} مورد", "${r.items.size} items") +
                            (if (r.updated.isNotEmpty()) " · " + AppLang.t("آخرین به‌روزرسانی: ", "latest update: ") + r.updated else "") +
                            (if (r.fromCache) " · " + AppLang.t("(نسخهٔ ذخیره‌شده؛ اینترنت در دسترس نبود)", "(cached copy; no internet)") else "")
                    }
                    render()
                }
            }.start()
        }

        watch(filter) { render() }
        body.addView(button(AppLang.t("🔄 به‌روزرسانی فهرست", "🔄 Refresh the list"), filled = false) { load(true) }, lp(8))
        body.addView(button(AppLang.t("🌐 باز کردن مخزن در مرورگر", "🌐 Open the repository in the browser"), filled = false) { openLink(spec.webUrl) }, lp(4))

        dlg = AlertDialog.Builder(this)
            .setTitle(spec.label)
            .setView(ScrollView(this).apply { addView(body, -1, -2) })
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
        load(false)
    }

    /** مخزن‌های مدل صدا؛ هر ردیف را می‌توان در مرورگر باز یا لینکش را کپی کرد. */
    private fun showRepoLinks() {
        class Repo(val title: String, val note: String, val url: String)
        val repos = listOf(
            Repo(
                AppLang.t("sherpa-onnx ← مدل‌های گفتار (tts-models)", "sherpa-onnx ← speech models (tts-models)"),
                AppLang.t("بسته‌های آمادهٔ vits-piper-… برای همین برنامه. فایل tar.bz2 را دانلود و با «انتخاب فایل مدل» وارد کنید، یا از «همهٔ صداهای Piper» دانلودش کنید.",
                    "Ready vits-piper-… packages for this app. Download the tar.bz2 file and import it with “Choose model file”, or download it from “All Piper voices”."),
                PiperCatalog.RELEASE_PAGE
            ),
            Repo(
                AppLang.t("راهنما و فهرست مدل‌های sherpa-onnx", "sherpa-onnx pretrained models guide"),
                AppLang.t("توضیح هر مدل و نمونهٔ صدا.", "Description and samples of each model."),
                "https://k2-fsa.github.io/sherpa/onnx/tts/pretrained_models/index.html"
            ),
            Repo(
                AppLang.t("Piper ← صداهای اصلی (Hugging Face)", "Piper ← original voices (Hugging Face)"),
                AppLang.t("صداهای اصلی Piper با قالب .onnx و .json. مستقیم در این برنامه کار نمی‌کنند (قالب sherpa لازم است)؛ فقط برای دیدن و شنیدن نمونه‌ها.",
                    "The original Piper voices (.onnx and .json). They don't work directly in this app (sherpa format is needed); useful for browsing and samples."),
                "https://huggingface.co/rhasspy/piper-voices"
            ),
            Repo(
                AppLang.t("مخزن خود برنامه (صداهای فارسی)", "The app's own repository (Persian voices)"),
                AppLang.t("نسخهٔ جایگزین بستهٔ صدای فارسی.", "Mirror of the Persian voice package."),
                "https://github.com/ssanssak-hub/Ancient-Iranian-script-download-/releases/tag/speech-models"
            )
        )
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        for (r in repos) {
            val card = card()
            card.addView(label(r.title, 12.5f, bold = true))
            card.addView(label(r.note, 10.5f, secondary = true), lp(2))
            card.addView(label(r.url, 10f, secondary = true).apply { textDirection = View.TEXT_DIRECTION_LTR }, lp(2))
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(button(AppLang.t("باز کردن", "Open")) { openLink(r.url) }, lp(0, 1f))
            row.addView(button(AppLang.t("کپی لینک", "Copy link"), filled = false) { copyLink(r.url) }, lp(0, 1f))
            card.addView(row, lp(4))
            body.addView(card, lp(6))
        }
        val scroll = ScrollView(this).apply { addView(body, -1, -2) }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("مخزن‌های مدل صدا", "Voice model repositories"))
            .setView(scroll)
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    /** دانلود بستهٔ مدل از یک لینک https دلخواه (باید بستهٔ sherpa-onnx با espeak-ng-data باشد). */
    private fun askPiperUrl() {
        val field = urlInput("https://…/vits-piper-xx_XX-name-medium.tar.bz2", "")
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("نشانی بستهٔ مدل (https)", "Model package link (https)"))
            .setView(field)
            .setPositiveButton(AppLang.t("دانلود", "Download")) { _, _ ->
                val u = field.text.toString().trim()
                if (!u.startsWith("https://")) {
                    toast(AppLang.t("فقط نشانی https پذیرفته می‌شود.", "Only https links are accepted."))
                } else {
                    startVoiceDownloadFromList(PiperLocal.customVoice(u))
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    /** دانلود مدل صدای Piper؛ با دومین لمس لغو می‌شود (بخش دانلودشده برای ادامه می‌ماند). */
    private fun toggleVoiceDownload(v: PiperLocal.Voice) {
        if (piperDownloading) {
            piperCancel = true
            return
        }
        piperDownloading = true
        piperCancel = false
        piperDownloadBtn.text = AppLang.t("✖ لغو دانلود", "✖ Cancel download")
        piperStatus.text = AppLang.t("در حال آماده‌سازی دانلود…", "Preparing the download…")
        Thread {
            val err = PiperLocal.download(
                this, v,
                { done, total ->
                    runOnUiThread {
                        if (piperDownloading && ::piperStatus.isInitialized) {
                            val mb = done / 1_048_576
                            piperStatus.text = if (total > 0)
                                AppLang.t("در حال دانلود: ${done * 100 / total}٪ ($mb مگابایت)", "Downloading: ${done * 100 / total}% ($mb MB)")
                            else AppLang.t("در حال دانلود: $mb مگابایت", "Downloading: $mb MB")
                        }
                    }
                },
                { piperCancel }
            )
            runOnUiThread {
                piperDownloading = false
                if (isFinishing || isDestroyed) return@runOnUiThread
                piperDownloadBtn.text = AppLang.t("⬇ دانلود مدل صدا", "⬇ Download voice model")
                refreshPiperStatus()
                toast(
                    err ?: if (v.vocoder) AppLang.t("وکودر نصب شد.", "The vocoder is installed.")
                    else AppLang.t("مدل نصب شد؛ حالا آفلاین کار می‌کند.", "The model is installed; it now works offline.")
                )
                if (err == null) {
                    val installedNow = PiperLocal.installed(this)
                    val safeId = v.id.replace(Regex("[^A-Za-z0-9._-]"), "_")
                    checkInstalledVoice(if (safeId in installedNow) safeId else null)
                }
            }
        }.start()
    }

    /**
     * بررسی سریع پس از نصب مدل: یک جملهٔ کوتاه در پس‌زمینه ساخته می‌شود تا اگر مدل یا موتور مشکل دارد،
     * همان لحظه (نه وقتی بعداً متنی می‌خواند) به کاربر گفته شود.
     */
    private fun checkInstalledVoice(name: String?) {
        Thread {
            val problem = try {
                PiperLocal.quickCheck(this, name)
            } catch (t: Throwable) {
                t.message ?: t.javaClass.simpleName
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                refreshPiperStatus()
                if (problem != null) {
                    AlertDialog.Builder(this)
                        .setTitle(AppLang.t("مدل نصب شد، ولی صدا نمی‌سازد", "Model installed, but it makes no sound"))
                        .setMessage(problem)
                        .setPositiveButton(AppLang.t("باشه", "OK"), null)
                        .setNeutralButton(AppLang.t("آزمایش کامل", "Full test")) { _, _ -> runPiperSelfTest() }
                        .showStyled()
                } else {
                    toast(AppLang.t("✅ بررسی سریع: مدل صدا می‌سازد.", "✅ Quick check: the model makes sound."))
                }
            }
        }.start()
    }

    /** آزمایش کامل Piper آفلاین (نسخهٔ موتور، مدل، یک جملهٔ فارسی و یک آوانگاری لاتین)؛ گزارش در دیالوگ، قابل کپی. */
    private fun runPiperSelfTest() {
        toast(AppLang.t("در حال آزمایش موتور آفلاین…", "Testing the offline engine…"))
        Thread {
            val wav = java.io.File(cacheDir, "piper_selftest.wav")
            wav.delete()
            val report = try {
                PiperLocal.selfTest(this, wav)
            } catch (t: Throwable) {
                AppLang.t("آزمایش با خطا متوقف شد: ", "The test stopped with an error: ") + (t.message ?: t.javaClass.simpleName)
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                refreshPiperStatus()
                AlertDialog.Builder(this)
                    .setTitle(AppLang.t("آزمایش کامل موتور آفلاین", "Full offline engine test"))
                    .setMessage(report)
                    .setPositiveButton(AppLang.t("باشه", "OK"), null)
                    .setNeutralButton(AppLang.t("کپی گزارش", "Copy report")) { _, _ ->
                        try {
                            val cm = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            cm.setPrimaryClip(android.content.ClipData.newPlainText("piper-self-test", report))
                        } catch (_: Throwable) {
                        }
                    }
                    .apply {
                        if (wav.isFile && wav.length() > 44) {
                            setNegativeButton(AppLang.t("▶ پخش نمونه", "▶ Play sample")) { _, _ -> playSelfTestSample(wav) }
                        }
                    }
                    .showStyled()
            }
        }.start()
    }

    /** نمونهٔ صدای ساخته‌شده در آزمایش را پخش می‌کند تا شنیدنی‌بودنش (نه فقط خالی‌نبودنش) سنجیده شود. */
    private fun playSelfTestSample(wav: java.io.File) {
        try {
            val mp = android.media.MediaPlayer()
            mp.setDataSource(wav.absolutePath)
            mp.setOnCompletionListener { it.release() }
            mp.setOnErrorListener { m, _, _ -> m.release(); true }
            mp.prepare()
            mp.start()
        } catch (t: Throwable) {
            toast(AppLang.t("پخش نمونه ناموفق بود: ", "Playing the sample failed: ") + (t.message ?: t.javaClass.simpleName))
        }
    }

    /** آزمایش دسترسی به سرور Piper/XTTS؛ نتیجه به‌صورت پیام نمایش داده می‌شود. */
    private fun pingServer(url: String) {
        toast(AppLang.t("در حال آزمایش اتصال…", "Testing the connection…"))
        Thread {
            val msg = NeuralTts.ping(url)
            runOnUiThread { if (!isFinishing && !isDestroyed) toast(msg) }
        }.start()
    }

    private fun updateFxLabel() {
        if (!::fxLabel.isInitialized) return
        val fx = SpeechSettings.fx(this)
        fxLabel.text = AppLang.t("افکت فعلی موتور گفتار: ${fx.title}", "Current speech engine effect: ${fx.title}")
    }

    private fun updateFxCacheLabel() {
        if (!::fxCacheBtn.isInitialized) return
        val (count, bytes) = AudioHelper.fxCacheInfo(this)
        val size = android.text.format.Formatter.formatShortFileSize(this, bytes)
        fxCacheBtn.text = AppLang.t("🧹 پاک کردن کش افکت ($count فایل · $size)", "🧹 Clear effect cache ($count files · $size)")
    }

    override fun onResume() {
        super.onResume()
        updateFxCacheLabel()
        updateFxLabel()
    }

    private fun listener(on: (Int) -> Unit) = object : AdapterView.OnItemSelectedListener {
        override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) = on(pos)
        override fun onNothingSelected(p: AdapterView<*>?) = Unit
    }

    private fun updateRateLabel(v: Float) {
        rateLabel.text = AppLang.t("سرعت خواندن: ${(v * 100).toInt()}٪ (پیشنهادی برای تلفظ روشن: ۹۰٪)", "Reading speed: ${(v * 100).toInt()}% (suggested for clear pronunciation: 90%)")
    }

    private fun updatePitchLabel(v: Float) {
        pitchLabel.text = AppLang.t("زیر و بمی صدا: ${(v * 100).toInt()}٪", "Voice pitch: ${(v * 100).toInt()}%")
    }

    private fun refreshPrepared() {
        if (!::prepared.isInitialized) return
        val plan = testPlan()
        prepared.text = if (plan == null) "" else AppLang.t("متنی که به موتور داده می‌شود: ${plan.text}", "Text given to the engine: ${plan.text}")
    }

    /** یک نمونهٔ موتور برای خواندن فهرست موتورها و صداها می‌سازد. */
    private fun startTts() {
        loading = true
        status.text = AppLang.t("در حال خواندن موتورها و صداها…", "Reading engines and voices…")
        try { tts?.shutdown() } catch (_: Exception) { }
        tts = null
        val pkg = SpeechSettings.engine(this)
        val l = TextToSpeech.OnInitListener { code ->
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (code != TextToSpeech.SUCCESS) {
                    status.text = AppLang.t("موتور گفتار اجرا نشد. در گوشی یک موتور گفتار (مثل Google Text-to-speech) نصب و فعال کنید.", "The speech engine didn't start. Install and enable a speech engine (like Google Text-to-speech) on the phone.")
                    if (pkg.isNotEmpty()) {
                        SpeechSettings.setEngine(this, "")
                        startTts()
                    } else {
                        loading = false
                    }
                    return@runOnUiThread
                }
                fillEngineSpinner()
                fillVoiceSpinners()
                loading = false
            }
        }
        tts = if (pkg.isEmpty()) TextToSpeech(applicationContext, l) else TextToSpeech(applicationContext, l, pkg)
    }

    private fun fillEngineSpinner() {
        val t = tts ?: return
        engines = try {
            t.engines.map { it.name to (it.label ?: it.name) }
        } catch (e: Exception) {
            emptyList()
        }
        val cur = SpeechSettings.engine(this).ifEmpty { t.defaultEngine.orEmpty() }
        val labels = engines.map { it.second }.ifEmpty { listOf(AppLang.t("موتور پیش‌فرض گوشی", "The phone's default engine")) }
        engineSpinner.adapter = ThemedSpinnerAdapter(this, labels, textColor(), color(com.example.persianfontkeyboard.R.attr.appSurface))
        engineSpinner.setSelection(engines.indexOfFirst { it.first == cur }.coerceAtLeast(0), false)
    }

    private fun voiceTitle(v: android.speech.tts.Voice): String {
        val net = if (v.isNetworkConnectionRequired) " ☁" else ""
        return "${v.locale.getDisplayName(Locale("fa"))} · ${v.name}$net"
    }

    private fun fillVoiceSpinners() {
        val t = tts ?: return
        val all = try { t.voices?.toList().orEmpty() } catch (e: Exception) { emptyList() }
        val lang = SpeechSettings.readLang(this)
        val latin = all.filter { it.locale.language == lang }.sortedBy { it.name }
        val farsi = all.filter { it.locale.language == "fa" }.sortedBy { it.name }
        latinVoices = listOf("" to AppLang.t("خودکار", "Automatic")) + latin.map { it.name to voiceTitle(it) }
        farsiVoices = listOf("" to AppLang.t("خودکار", "Automatic")) + farsi.map { it.name to voiceTitle(it) }
        val bg = color(com.example.persianfontkeyboard.R.attr.appSurface)
        latinVoiceSpinner.adapter = ThemedSpinnerAdapter(this, latinVoices.map { it.second }, textColor(), bg)
        farsiVoiceSpinner.adapter = ThemedSpinnerAdapter(this, farsiVoices.map { it.second }, textColor(), bg)
        latinVoiceSpinner.setSelection(
            latinVoices.indexOfFirst { it.first == SpeechSettings.voiceLatin(this) }.coerceAtLeast(0), false
        )
        farsiVoiceSpinner.setSelection(
            farsiVoices.indexOfFirst { it.first == SpeechSettings.voiceFarsi(this) }.coerceAtLeast(0), false
        )
        val msgs = ArrayList<String>()
        msgs.add(AppLang.t("${engines.size.coerceAtLeast(1)} موتور · ${all.size} صدا", "${engines.size.coerceAtLeast(1)} engines · ${all.size} voices"))
        if (latin.isEmpty()) msgs.add(AppLang.t("برای این زبان صدایی نصب نیست؛ زبان دیگری را برگزینید یا داده صدا را نصب کنید.", "No voice is installed for this language; choose another language or install the voice data."))
        if (farsi.isEmpty()) msgs.add(AppLang.t("صدای فارسی روی این موتور نصب نیست؛ حالت «آوانگاری» کار می‌کند.", "The Persian voice isn't installed on this engine; “transcription” mode works."))
        status.text = msgs.joinToString("\n")
    }

    /** صفحهٔ eSpeak NG در پلی استور (اگر پلی استور نبود، همان نشانی در مرورگر). */
    private fun openEspeakNgOnPlay() {
        val id = "com.redzoc.ramees.tts.espeak"
        try {
            startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=$id")))
        } catch (_: Exception) {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://play.google.com/store/apps/details?id=$id")))
            } catch (_: Exception) {
                toast(AppLang.t("پلی استور یا مرورگر پیدا نشد.", "Couldn't find the Play Store or a browser."))
            }
        }
    }

    private fun openSystemTts() {
        val tries = listOf(
            Intent("com.android.settings.TTS_SETTINGS"),
            Intent(Settings.ACTION_VOICE_INPUT_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
        for (i in tries) {
            try {
                startActivity(i)
                return
            } catch (_: ActivityNotFoundException) {
            } catch (_: SecurityException) {
            }
        }
        toast(AppLang.t("تنظیمات سیستم باز نشد.", "The system settings didn't open."))
    }

    private fun installVoiceData() {
        try {
            startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA))
        } catch (e: Exception) {
            toast(AppLang.t("این گوشی نصب داده صدا را از این مسیر پشتیبانی نمی‌کند؛ «تنظیمات موتور گفتار سیستم» را بزنید.", "This phone doesn't support installing voice data this way; tap “System speech engine settings”."))
        }
    }

    override fun onDestroy() {
        piperCancel = true
        try { tts?.shutdown() } catch (_: Exception) { }
        tts = null
        audio.release()
        super.onDestroy()
    }
}
