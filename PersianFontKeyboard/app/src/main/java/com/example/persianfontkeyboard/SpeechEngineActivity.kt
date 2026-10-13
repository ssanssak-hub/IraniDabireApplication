package com.example.persianfontkeyboard.dictionary

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.view.View
import android.widget.AdapterView
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import java.util.Locale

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
    private lateinit var status: TextView
    private lateinit var prepared: TextView
    private lateinit var testBox: EditText
    private lateinit var rateLabel: TextView
    private lateinit var pitchLabel: TextView
    private val audio by lazy { AudioHelper(this) }

    override fun screenTitle(): String = "موتور گفتار"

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
                "واژه‌هایی که صدای ضبط‌شده ندارند با موتور گفتار گوشی خوانده می‌شوند (نماد 🔈). " +
                    "کیفیت و صدای آن به موتور و صداهای نصب‌شدهٔ گوشی شما بستگی دارد؛ همین‌جا می‌توانید آن‌ها را تنظیم کنید.",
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
        latinVoiceSpinner = spinner(listOf("خودکار"))
        farsiVoiceSpinner = spinner(listOf("خودکار"))
        modeSpinner = spinner(SpeechSettings.MODE_TITLES)

        section("موتور گفتار", engineSpinner)
        section("چه چیزی خوانده شود؟", modeSpinner)
        section("زبان خواندن آوانگاری لاتین", langSpinner)
        content.addView(
            label(
                "برای آوانگاری‌هایی مثل adam یا ahura، صدای آلمانی/ایتالیایی/اسپانیایی گاهی واکه‌ها را ساده‌تر و نزدیک‌تر به فارسی می‌خواند.",
                10.5f, secondary = true
            ),
            lp(2)
        )
        section("صدا برای آوانگاری (تغییر صدا)", latinVoiceSpinner)
        section("صدا برای متن فارسی", farsiVoiceSpinner)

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

        // گزینه‌ها
        content.addView(
            CheckBox(this).apply {
                text = "اصلاح آوانگاری برای تلفظ دقیق‌تر (ā→aa، š→sh، x→kh، θ→th و…)"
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
                text = "پخش خودکار تلفظ هنگام باز شدن جزئیات واژه"
                textSize = 12.5f
                setTextColor(textColor())
                isChecked = SpeechSettings.autoPlay(this@SpeechEngineActivity)
                setOnCheckedChangeListener { _, on -> SpeechSettings.setAutoPlay(this@SpeechEngineActivity, on) }
            },
            lp(4)
        )

        // آزمایش
        content.addView(label("آزمایش صدا (آوانگاری را بنویسید)", 11.5f, secondary = true), lp(14))
        testBox = input("مثلاً: xšāyaθiya یا ahura-mazdā").apply { setText("ahura-mazdā") }
        content.addView(testBox, lp(3))
        prepared = label("", 11f, secondary = true)
        content.addView(prepared, lp(4))
        testBox.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) = Unit
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) = refreshPrepared()
        })
        content.addView(button("🔈 آزمایش با این تنظیمات") {
            audio.speakPlan(SpeechSettings.plan(this, testBox.text.toString(), ""), { toast(it) })
        }, lp(8))
        content.addView(button("🐢 آزمایش آهسته", filled = false) {
            audio.speakPlan(SpeechSettings.plan(this, testBox.text.toString(), ""), { toast(it) }, slow = true)
        }, lp(4))

        // ابزارهای سیستم
        content.addView(button("تنظیمات موتور گفتار سیستم (دانلود صدا و زبان)", filled = false) { openSystemTts() }, lp(14))
        content.addView(button("نصب / به‌روزرسانی داده‌های صدا", filled = false) { installVoiceData() }, lp(4))
        content.addView(button("بازنشانی همهٔ تنظیمات", filled = false) {
            SpeechSettings.reset(this)
            toast("تنظیمات به پیش‌فرض برگشت.")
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

    private fun listener(on: (Int) -> Unit) = object : AdapterView.OnItemSelectedListener {
        override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) = on(pos)
        override fun onNothingSelected(p: AdapterView<*>?) = Unit
    }

    private fun updateRateLabel(v: Float) {
        rateLabel.text = "سرعت خواندن: ${(v * 100).toInt()}٪ (پیشنهادی برای تلفظ روشن: ۹۰٪)"
    }

    private fun updatePitchLabel(v: Float) {
        pitchLabel.text = "زیر و بمی صدا: ${(v * 100).toInt()}٪"
    }

    private fun refreshPrepared() {
        if (!::prepared.isInitialized) return
        val plan = SpeechSettings.plan(this, testBox.text.toString(), "")
        prepared.text = if (plan == null) "" else "متنی که به موتور داده می‌شود: ${plan.text}"
    }

    /** یک نمونهٔ موتور برای خواندن فهرست موتورها و صداها می‌سازد. */
    private fun startTts() {
        loading = true
        status.text = "در حال خواندن موتورها و صداها…"
        try { tts?.shutdown() } catch (_: Exception) { }
        tts = null
        val pkg = SpeechSettings.engine(this)
        val l = TextToSpeech.OnInitListener { code ->
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (code != TextToSpeech.SUCCESS) {
                    status.text = "موتور گفتار اجرا نشد. در گوشی یک موتور گفتار (مثل Google Text-to-speech) نصب و فعال کنید."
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
            t.engines.map { it.name to (it.label?.toString() ?: it.name) }
        } catch (e: Exception) {
            emptyList()
        }
        val cur = SpeechSettings.engine(this).ifEmpty { t.defaultEngine.orEmpty() }
        val labels = engines.map { it.second }.ifEmpty { listOf("موتور پیش‌فرض گوشی") }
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
        latinVoices = listOf("" to "خودکار") + latin.map { it.name to voiceTitle(it) }
        farsiVoices = listOf("" to "خودکار") + farsi.map { it.name to voiceTitle(it) }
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
        msgs.add("${engines.size.coerceAtLeast(1)} موتور · ${all.size} صدا")
        if (latin.isEmpty()) msgs.add("برای این زبان صدایی نصب نیست؛ زبان دیگری را برگزینید یا داده صدا را نصب کنید.")
        if (farsi.isEmpty()) msgs.add("صدای فارسی روی این موتور نصب نیست؛ حالت «آوانگاری» کار می‌کند.")
        status.text = msgs.joinToString("\n")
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
        toast("تنظیمات سیستم باز نشد.")
    }

    private fun installVoiceData() {
        try {
            startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA))
        } catch (e: Exception) {
            toast("این گوشی نصب داده صدا را از این مسیر پشتیبانی نمی‌کند؛ «تنظیمات موتور گفتار سیستم» را بزنید.")
        }
    }

    override fun onDestroy() {
        try { tts?.shutdown() } catch (_: Exception) { }
        tts = null
        audio.release()
        super.onDestroy()
    }
}
