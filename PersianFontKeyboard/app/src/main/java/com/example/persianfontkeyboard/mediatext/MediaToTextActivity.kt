package com.example.persianfontkeyboard.mediatext

import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.view.Gravity
import android.view.View
import android.widget.AdapterView
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.MenuTarget
import com.example.persianfontkeyboard.MovieStore
import com.example.persianfontkeyboard.RecordFollowUp
import com.example.persianfontkeyboard.translate.LiveTranslateSettings
import com.example.persianfontkeyboard.translate.TranslateDubSettingsActivity
import com.example.persianfontkeyboard.SrtSubtitleParser
import com.example.persianfontkeyboard.dictionary.AudioHelper
import com.example.persianfontkeyboard.dictionary.BaseDictActivity
import com.example.persianfontkeyboard.dictionary.SpeechEngineActivity
import com.example.persianfontkeyboard.dictionary.SttEngineActivity
import com.example.persianfontkeyboard.dictionary.SttLanguages
import com.example.persianfontkeyboard.dictionary.SttSettings
import com.example.persianfontkeyboard.dictionary.SpeechSettings
import com.example.persianfontkeyboard.showStyled
import com.example.persianfontkeyboard.translate.TranslateDetect
import com.example.persianfontkeyboard.translate.TranslateEngine
import com.example.persianfontkeyboard.translate.TranslateLangs
import com.example.persianfontkeyboard.translate.TranslateSettings
import com.example.persianfontkeyboard.MediaExport
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File

/**
 * «تبدیل چندرسانه به متن و برعکس + ترجمه» (زیر «پخش زنده فیلم» در «ایجاد زیرنویس فیلم»).
 *
 * رسانه ← متن: فیلم، صدا یا موسیقی با هر قالب ← متن زمان‌دار با موتور «تبدیل صدا به متن» فرهنگ واژگان، مستقیم و بدون
 *   نیاز به تماشا یا گوش‌دادن (موسیقی را می‌شود همزمان گوش داد). درصد انجام‌شده و باقی‌مانده نشان داده می‌شود.
 *   ترجمه به یک یا چند زبان با «موتور ترجمه»؛ خروجی SRT/VTT/SBV/LRC/TXT/CSV/JSON/PDF، با یا بدون زمان، اصلی/ترجمه/هر دو.
 * متن ← صدا: متن (یا فایل متن/زیرنویس) ← فایل صوتی با «موتور گفتار» فرهنگ واژگان؛ ذخیره و اشتراک‌گذاری.
 *   بالای کادر متن چهار آیکون هست: موتور تبدیل صدا به متن، دست‌خط شخصی، موتور گفتار و موتور ترجمه.
 *   دست‌خط و ترجمه روی خودِ متنِ کادر کار می‌کنند (نگاه کنید به [TextEngineActions]).
 */
class MediaToTextActivity : BaseDictActivity() {

    companion object {
        const val EXTRA_PATH = "media_path"
        const val EXTRA_NAME = "media_name"
        const val EXTRA_TAB_SPEECH = "tab_speech"

        /** از «استودیوی زیرنویس» باز شده: دکمهٔ «استفاده در استودیو» فایل SRT را با [RESULT_SRT] برمی‌گرداند. */
        const val EXTRA_RETURN_SRT = "return_srt"

        /** همان کلید «استخراج خودکار زیرنویس» پیشین؛ استودیو نتیجه را با همین کلید می‌خواند. */
        const val RESULT_SRT = "srt_path"

        /** بی‌درنگ تبدیل را شروع کن (مثلاً بعد از ضبط یک شبکه). */
        const val EXTRA_AUTO_START = "auto_start"

        /** همراه با شروع خودکار، متن را به زبان مقصد تنظیمات ترجمه و دوبله هم ترجمه کن. */
        const val EXTRA_AUTO_TRANSLATE = "auto_translate"

        /** یکی از `LiveTranslateSettings.REC_*`: بعد از پایان تبدیل، ساخت فیلم با زیرنویس / دوبله پیشنهاد شود. */
        const val EXTRA_FOLLOW = "follow_mode"
    }

    override fun screenTitle(): String = AppLang.t("تبدیل چندرسانه به متن و برعکس + ترجمه", "Media ↔ text + translation")
    override fun menuTarget(): MenuTarget = MenuTarget.SUBTITLE_CREATE

    private val main = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("media_text_ui", Context.MODE_PRIVATE) }

    // ───────── رسانه ← متن ─────────
    private var mediaRef: String? = null
    private var mediaName = ""
    private var mediaAudio = false
    private var mediaDur = 0.0
    private var player: MediaPlayer? = null
    private var playerReady = false

    private var data: TranscriptData? = null
    private var transcriptId: String? = null
    private var viewLang: String? = null
    private var targets: List<String> = emptyList()
    private val sttCodes = listOf("auto") + TranslateLangs.all.map { it.code }

    private var awaitingStart = false
    private var awaitSince = 0L

    private var returnSrt = false
    private var followMode = LiveTranslateSettings.REC_NONE
    private var followPending = false

    private lateinit var paneA: LinearLayout
    private lateinit var paneB: LinearLayout
    private lateinit var tabA: Button
    private lateinit var tabB: Button
    private lateinit var fileInfo: TextView
    private lateinit var playerRow: LinearLayout
    private lateinit var playBtn: Button
    private lateinit var seek: SeekBar
    private lateinit var playTime: TextView
    private lateinit var spLang: Spinner
    private lateinit var engineInfo: TextView
    private lateinit var swClean: SwitchCompat
    private lateinit var etMaxChars: EditText
    private lateinit var swTranslate: SwitchCompat
    private lateinit var targetBtn: Button
    private lateinit var startBtn: Button
    private lateinit var stopBtn: Button
    private lateinit var progress: ProgressBar
    private lateinit var status: TextView
    private lateinit var resultCard: LinearLayout
    private lateinit var resultInfo: TextView
    private lateinit var spView: Spinner
    private lateinit var preview: TextView
    private var spViewListener = true

    // ───────── متن ← صدا ─────────
    private lateinit var ttsText: EditText
    private lateinit var spTtsLang: Spinner
    private lateinit var spTtsTranslate: Spinner
    private lateinit var spTtsFormat: Spinner
    private lateinit var ttsEngineInfo: TextView
    private lateinit var ttsStart: Button
    private lateinit var ttsStop: Button
    private lateinit var ttsProgress: ProgressBar
    private lateinit var ttsStatus: TextView
    private lateinit var ttsResult: LinearLayout
    private lateinit var ttsResultInfo: TextView
    private lateinit var ttsListenBtn: Button
    private var helper: AudioHelper? = null
    private var maker: SpeechFileMaker? = null
    private var ttsJob: Job? = null
    private var ttsFile: File? = null
    private var ttsOut = SpeechFileMaker.Out.MP3
    private var ttsPlayer: MediaPlayer? = null

    private val formats = SpeechFileMaker.Out.values().toList()

    private val pickMedia = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Throwable) { }
            loadUri(uri)
        }
    }
    private val pickTextFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importTextFile(uri)
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) = refreshProgress()
    }
    private val ticker = object : Runnable {
        override fun run() {
            if (MediaTextState.busy || awaitingStart) refreshProgress()
            updatePlayback()
            main.postDelayed(this, 700)
        }
    }

    // ═════════════════════════════ ساخت صفحه ═════════════════════════════

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(28))
        }
        val sv = ScrollView(this)
        sv.addView(content, -1, -2)
        root.addView(sv, LinearLayout.LayoutParams(-1, 0, 1f))

        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        tabA = button(AppLang.t("🎞 رسانه ← متن", "🎞 Media → text")) { showTab(false) }
        tabB = button(AppLang.t("🔊 متن ← صدا", "🔊 Text → audio"), filled = false) { showTab(true) }
        tabs.addView(tabA, lp(0, 1f))
        tabs.addView(tabB, lp(0, 1f).apply { marginStart = dp(8) })
        content.addView(tabs, lp(0))

        paneA = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        paneB = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        content.addView(paneA, lp(8))
        content.addView(paneB, lp(8))
        buildPaneA()
        buildPaneB()

        // فایلی که از جای دیگر (مثلاً پخش زنده) فرستاده شده
        val path = intent.getStringExtra(EXTRA_PATH)
        if (!path.isNullOrBlank() && File(path).isFile) {
            setMedia(path, intent.getStringExtra(EXTRA_NAME) ?: File(path).name, null, null)
        }
        if (intent.getBooleanExtra(EXTRA_TAB_SPEECH, false)) showTab(true)
        returnSrt = intent.getBooleanExtra(EXTRA_RETURN_SRT, false)
        followMode = intent.getIntExtra(EXTRA_FOLLOW, LiveTranslateSettings.REC_NONE)

        restoreState()
        if (intent.getBooleanExtra(EXTRA_AUTO_START, false) && mediaRef != null && !MediaTextState.busy) {
            if (intent.getBooleanExtra(EXTRA_AUTO_TRANSLATE, false)) {
                // زبان مقصد همان زبان زیرنویس در «تنظیمات ترجمه و دوبله» است
                targets = listOf(LiveTranslateSettings.target(this))
                prefs.edit().putString("targets", targets.joinToString(",")).putBoolean("translate", true).apply()
                swTranslate.isChecked = true
                targetBtn.visibility = View.VISIBLE
                refreshTargets()
            }
            followPending = followMode != LiveTranslateSettings.REC_NONE || returnSrt
            main.post { startConvert() }
        }
    }

    private fun showTab(speech: Boolean) {
        paneA.visibility = if (speech) View.GONE else View.VISIBLE
        paneB.visibility = if (speech) View.VISIBLE else View.GONE
        tabA.text = AppLang.t("🎞 رسانه ← متن", "🎞 Media → text")
        tabB.text = AppLang.t("🔊 متن ← صدا", "🔊 Text → audio")
        if (speech) refreshTtsEngineInfo()
    }

    private fun buildPaneA() {
        paneA.addView(button(AppLang.t("📂 انتخاب فیلم، صدا یا موسیقی", "📂 Choose a video, voice or music file")) {
            pickMedia.launch(arrayOf("audio/*", "video/*", "application/ogg", "application/x-matroska", "application/octet-stream"))
        })
        paneA.addView(button(AppLang.t("🎬 از فیلم‌های دانلودشدهٔ پخش زنده", "🎬 From the live-player downloads"), filled = false) { pickDownloaded() }, lp(4))
        fileInfo = label(AppLang.t("هنوز فایلی انتخاب نشده.", "No file chosen yet."), 12.5f, secondary = true)
        paneA.addView(fileInfo, lp(6))

        // پخش‌کنندهٔ موسیقی (فقط برای فایل صوتی؛ تبدیل بدون پخش هم انجام می‌شود)
        playerRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; visibility = View.GONE }
        playBtn = button(AppLang.t("▶ گوش دادن", "▶ Listen"), filled = false) { togglePlay() }
        playerRow.addView(playBtn)
        seek = SeekBar(this).apply {
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser && playerReady) try { player?.seekTo(p) } catch (_: Throwable) { }
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        playerRow.addView(seek, LinearLayout.LayoutParams(0, -2, 1f))
        playTime = label("0:00", 11.5f, secondary = true)
        playerRow.addView(playTime)
        paneA.addView(playerRow, lp(2))

        paneA.addView(label(AppLang.t("زبان گفتار در فایل", "Spoken language in the file"), 11.5f, secondary = true), lp(10))
        spLang = spinner(sttCodes.map { TranslateLangs.nameOf(it) })
        val savedLang = prefs.getString("lang", null) ?: SttLanguages.byId(SttSettings.language(this)).recog
        spLang.setSelection(sttCodes.indexOf(savedLang).coerceAtLeast(0))
        spLang.onItemSelectedListener = onSelected { prefs.edit().putString("lang", sttCodes[it]).apply(); refreshEngineInfo() }
        paneA.addView(spLang, lp(2))

        engineInfo = label("", 12f, secondary = true)
        paneA.addView(engineInfo, lp(4))
        paneA.addView(button(AppLang.t("⚙ موتور تبدیل صدا به متن (دانلود مدل)", "⚙ Speech-to-text engine (download a model)"), filled = false) {
            startActivity(Intent(this, SttEngineActivity::class.java))
        }, lp(2))
        paneA.addView(button(AppLang.t("🌐 تنظیمات ترجمه و دوبله", "🌐 Translation and dubbing settings"), filled = false) {
            startActivity(Intent(this, TranslateDubSettingsActivity::class.java))
        }, lp(2))

        swClean = SwitchCompat(this).apply {
            text = AppLang.t("پاک‌سازی صدا پیش از تشخیص (کم‌کردن نویز و یکنواخت‌کردن بلندی)", "Clean the audio before recognition (less noise, even loudness)")
            textSize = 12.5f
            setTextColor(textColor())
            isChecked = prefs.getBoolean("clean", true)
            setOnCheckedChangeListener { _, v -> prefs.edit().putBoolean("clean", v).apply() }
        }
        paneA.addView(swClean, lp(8))
        paneA.addView(label(AppLang.t("بیشترین نویسه در هر خط زیرنویس", "Maximum characters per subtitle line"), 11.5f, secondary = true), lp(6))
        etMaxChars = input("42").apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setText(prefs.getInt("max_chars", 42).toString())
        }
        paneA.addView(etMaxChars, lp(2))

        swTranslate = SwitchCompat(this).apply {
            text = AppLang.t("ترجمهٔ متن استخراج‌شده (با «موتور ترجمه»)", "Translate the extracted text (with the Translation engine)")
            textSize = 12.5f
            setTextColor(textColor())
            isChecked = prefs.getBoolean("translate", false)
            setOnCheckedChangeListener { _, v ->
                prefs.edit().putBoolean("translate", v).apply()
                targetBtn.visibility = if (v) View.VISIBLE else View.GONE
            }
        }
        paneA.addView(swTranslate, lp(8))
        targets = (prefs.getString("targets", null) ?: TranslateSettings.to(this)).split(',').filter { it.isNotBlank() }
        targetBtn = button("", filled = false) { chooseTargets { refreshTargets() } }
        targetBtn.visibility = if (swTranslate.isChecked) View.VISIBLE else View.GONE
        paneA.addView(targetBtn, lp(2))
        refreshTargets()

        startBtn = button(AppLang.t("▶ شروع تبدیل به متن", "▶ Start converting to text")) { startConvert() }
        paneA.addView(startBtn, lp(12))
        stopBtn = button(AppLang.t("⏹ توقف", "⏹ Stop"), filled = false) { stopConvert() }
        stopBtn.isEnabled = false
        paneA.addView(stopBtn, lp(4))
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; visibility = View.GONE }
        paneA.addView(progress, LinearLayout.LayoutParams(-1, dp(8)).apply { topMargin = dp(8) })
        status = label("", 12f, secondary = true)
        paneA.addView(status, lp(4))

        resultCard = card().apply { visibility = View.GONE }
        resultInfo = label("", 13f, bold = true)
        resultCard.addView(resultInfo)
        resultCard.addView(label(AppLang.t("متن نمایش‌داده‌شده", "Text shown"), 11.5f, secondary = true), lp(6))
        spView = spinner(listOf(AppLang.t("متن اصلی", "Original text")))
        spView.onItemSelectedListener = onSelected { i ->
            if (spViewListener) {
                val keys = data?.translations?.keys?.toList().orEmpty()
                viewLang = if (i == 0) null else keys.getOrNull(i - 1)
                renderPreview()
            }
        }
        resultCard.addView(spView, lp(2))
        preview = label("", 12.5f).apply { setTextIsSelectable(true); textDirection = View.TEXT_DIRECTION_FIRST_STRONG_LTR }
        resultCard.addView(preview, lp(8))
        resultCard.addView(button(AppLang.t("📤 خروجی گرفتن (SRT، TXT، PDF …)", "📤 Export (SRT, TXT, PDF …)")) { exportNow() }, lp(10))
        resultCard.addView(button(AppLang.t("🌐 ترجمه به زبان‌های بیشتر", "🌐 Translate into more languages"), filled = false) { translateMore() }, lp(4))
        resultCard.addView(button(AppLang.t("📋 کپی کردن متن", "📋 Copy the text"), filled = false) { copyText() }, lp(4))
        resultCard.addView(button(AppLang.t("🔊 تبدیل این متن به صدا", "🔊 Turn this text into audio"), filled = false) { textToSpeechFromResult() }, lp(4))
        // ادغام با «استخراج خودکار زیرنویس» پیشین: زیرنویس را به استودیو بده، یا فیلم را دوبله کن
        resultCard.addView(button(AppLang.t("✅ استفاده در استودیوی زیرنویس (برگرداندن SRT)", "✅ Use in the subtitle studio (return the SRT)")) { sendToStudioReturn() }.also {
            it.visibility = if (returnSrt) View.VISIBLE else View.GONE
        }, lp(10))
        resultCard.addView(button(AppLang.t("🎬 ساخت فیلم با این زیرنویس در استودیو", "🎬 Make a video with these subtitles in the studio"), filled = false) { openStudioWithResult() }, lp(4))
        resultCard.addView(button(AppLang.t("🎙 دوبلهٔ این فیلم (ترجمه + موتور گفتار)", "🎙 Dub this video (translation + speech engine)"), filled = false) { dubThisMedia() }, lp(4))
        paneA.addView(resultCard, lp(12))
    }

    private fun buildPaneB() {
        paneB.addView(label(AppLang.t("متن را بنویسید، بچسبانید یا از فایل وارد کنید؛ فایل صوتی مستقیم ساخته می‌شود (نیازی به گوش‌دادن نیست).", "Type, paste or import text; the audio file is made directly (no need to listen)."), 12f, secondary = true))
        ttsText = input(AppLang.t("متن…", "Text…"), 8)
        // کادر متن با نوار چهار آیکونِ موتورها (تبدیل صدا به متن، دست‌خط شخصی، موتور گفتار، موتور ترجمه)
        paneB.addView(engineIconBox(), lp(6))
        val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        r.addView(button(AppLang.t("📄 وارد کردن از فایل", "📄 Import from a file"), filled = false) {
            pickTextFile.launch(arrayOf("text/*", "application/x-subrip", "application/json", "application/octet-stream"))
        }, lp(0, 1f))
        r.addView(button(AppLang.t("📝 متن استخراج‌شده", "📝 Extracted text"), filled = false) { fillFromResult() }, lp(0, 1f).apply { marginStart = dp(8) })
        paneB.addView(r, lp(4))

        paneB.addView(label(AppLang.t("زبان متن (برای انتخاب صدا)", "Text language (to pick the voice)"), 11.5f, secondary = true), lp(10))
        spTtsLang = spinner(sttCodes.map { TranslateLangs.nameOf(it) })
        paneB.addView(spTtsLang, lp(2))
        paneB.addView(label(AppLang.t("ترجمه پیش از تبدیل به صدا (اختیاری)", "Translate before making the audio (optional)"), 11.5f, secondary = true), lp(8))
        val trItems = listOf(AppLang.t("بدون ترجمه", "No translation")) + TranslateLangs.all.map { it.name }
        spTtsTranslate = spinner(trItems)
        paneB.addView(spTtsTranslate, lp(2))
        paneB.addView(label(AppLang.t("قالب فایل صوتی", "Audio file format"), 11.5f, secondary = true), lp(8))
        spTtsFormat = spinner(listOf("MP3", "M4A (AAC)", "WAV"))
        paneB.addView(spTtsFormat, lp(2))

        ttsEngineInfo = label("", 12f, secondary = true)
        paneB.addView(ttsEngineInfo, lp(8))
        paneB.addView(button(AppLang.t("⚙ موتور گفتار (صدا، سرعت، موتور عصبی)", "⚙ Speech engine (voice, speed, neural engine)"), filled = false) {
            startActivity(Intent(this, SpeechEngineActivity::class.java))
        }, lp(2))

        ttsStart = button(AppLang.t("▶ ساخت فایل صوتی", "▶ Make the audio file")) { startSpeech() }
        paneB.addView(ttsStart, lp(12))
        ttsStop = button(AppLang.t("⏹ توقف", "⏹ Stop"), filled = false) { stopSpeech() }
        ttsStop.isEnabled = false
        paneB.addView(ttsStop, lp(4))
        ttsProgress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; visibility = View.GONE }
        paneB.addView(ttsProgress, LinearLayout.LayoutParams(-1, dp(8)).apply { topMargin = dp(8) })
        ttsStatus = label("", 12f, secondary = true)
        paneB.addView(ttsStatus, lp(4))

        ttsResult = card().apply { visibility = View.GONE }
        ttsResultInfo = label("", 13f, bold = true)
        ttsResult.addView(ttsResultInfo)
        ttsListenBtn = button(AppLang.t("▶ گوش دادن (اختیاری)", "▶ Listen (optional)"), filled = false) { listenResult() }
        ttsResult.addView(ttsListenBtn, lp(8))
        ttsResult.addView(button(AppLang.t("💾 ذخیره در دانلودها", "💾 Save to Downloads")) { saveSpeech() }, lp(6))
        ttsResult.addView(button(AppLang.t("📤 اشتراک‌گذاری", "📤 Share"), filled = false) { shareSpeech() }, lp(4))
        paneB.addView(ttsResult, lp(12))
    }

    /**
     * کادر متنِ «متن ← صدا» همراه با نوار چهار آیکونِ موتورها.
     * 🎙 و 🗣 صفحهٔ موتور را باز می‌کنند؛ ✍ و 🌐 منویی دارند که کار را روی متنِ کادر انجام می‌دهد
     * (نوشتن با دست‌خط من / ترجمهٔ متن) و راهی هم به صفحهٔ خودِ موتور.
     */
    private fun engineIconBox(): View = EngineIconBar.wrap(
        this,
        ttsText,
        listOf(
            EngineIconBar.Item("🎙", "موتور تبدیل صدا به متن", "Speech-to-text engine") {
                startActivity(Intent(this, SttEngineActivity::class.java))
            },
            EngineIconBar.Item("✍", "دست‌خط شخصی", "Personal handwriting") {
                TextEngineActions.handwritingMenu(this, ttsText)
            },
            EngineIconBar.Item("🗣", "موتور گفتار", "Speech engine") {
                startActivity(Intent(this, SpeechEngineActivity::class.java))
            },
            EngineIconBar.Item("🌐", "موتور ترجمه", "Translation engine") {
                TextEngineActions.translateMenu(this, ttsText) { code ->
                    // متن عوض شد: زبان صدا هم‌زبانِ متن تازه و ترجمهٔ پیش از صدا خاموش شود تا دوباره ترجمه نشود
                    spTtsLang.setSelection(sttCodes.indexOf(code).coerceAtLeast(0))
                    spTtsTranslate.setSelection(0)
                }
            }
        )
    )

    private fun onSelected(f: (Int) -> Unit) = object : AdapterView.OnItemSelectedListener {
        override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) = f(pos)
        override fun onNothingSelected(p: AdapterView<*>?) {}
    }

    // ═════════════════════════════ انتخاب فایل ═════════════════════════════

    private fun displayName(uri: Uri): String {
        try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0)?.let { if (it.isNotBlank()) return it }
            }
        } catch (_: Throwable) { }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "media"
    }

    private fun sizeOf(uri: Uri): Long {
        try {
            contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst() && !c.isNull(0)) return c.getLong(0)
            }
        } catch (_: Throwable) { }
        return 0L
    }

    private fun loadUri(uri: Uri) {
        val name = displayName(uri)
        val kind = MediaKinds.kindOf(name, contentResolver.getType(uri))
        if (kind == MediaKinds.Kind.UNKNOWN) toast(AppLang.t("قالب این فایل ناشناخته است؛ در صورت امکان تبدیل انجام می‌شود.", "This file's format is unknown; the conversion will be tried anyway."))
        setMedia(uri.toString(), name, kind == MediaKinds.Kind.AUDIO, sizeOf(uri))
    }

    private fun pickDownloaded() {
        val list = try { MovieStore.list(this) } catch (_: Throwable) { emptyList() }
        if (list.isEmpty()) {
            toast(AppLang.t("هنوز فیلمی دانلود نشده است.", "No movie has been downloaded yet."))
            return
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("فیلم‌های دانلودشده", "Downloaded movies"))
            .setItems(list.map { it.nameWithoutExtension }.toTypedArray()) { _, i -> setMedia(list[i].absolutePath, list[i].name, false, list[i].length()) }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    /** [audio] / [size] اگر null باشند از خود فایل خوانده می‌شوند. */
    private fun setMedia(ref: String, name: String, audio: Boolean?, size: Long?) {
        releasePlayer()
        mediaRef = ref
        mediaName = name
        mediaAudio = audio ?: (MediaKinds.kindOf(name, null) == MediaKinds.Kind.AUDIO)
        mediaDur = 0.0
        fileInfo.text = name
        Thread {
            var dur = 0.0
            try {
                val r = MediaMetadataRetriever()
                try {
                    if (ref.startsWith("content://")) r.setDataSource(this, Uri.parse(ref)) else r.setDataSource(ref)
                    dur = (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) / 1000.0
                } finally {
                    try { r.release() } catch (_: Throwable) { }
                }
            } catch (_: Throwable) { }
            val sz = size ?: if (ref.startsWith("content://")) 0L else File(ref).length()
            main.post {
                if (isFinishing || isDestroyed) return@post
                mediaDur = dur
                val kind = if (mediaAudio) AppLang.t("صدا/موسیقی", "Audio/music") else AppLang.t("فیلم", "Video")
                val parts = ArrayList<String>()
                parts.add(kind)
                if (dur > 0) parts.add(ProgressMath.duration(dur.toLong()))
                if (sz > 0) parts.add(com.example.persianfontkeyboard.MovieFormat.bytes(sz, AppLang.isPersian))
                fileInfo.text = name + "\n" + parts.joinToString(" · ")
                playerRow.visibility = if (mediaAudio) View.VISIBLE else View.GONE
            }
        }.start()
    }

    // ═════════════════════════════ موتور و ترجمه ═════════════════════════════

    private fun currentCode(): String = sttCodes[spLang.selectedItemPosition.coerceIn(0, sttCodes.size - 1)]

    private fun refreshEngineInfo() {
        val code = currentCode()
        engineInfo.text = AppLang.t("در حال بررسی موتور…", "Checking the engine…")
        Thread {
            val e = MediaTranscriber.engines(this, code)
            val why = if (e.isEmpty()) MediaTranscriber.noEngineMessage(this, code) else ""
            main.post {
                if (isFinishing || isDestroyed) return@post
                engineInfo.text = if (e.isEmpty()) {
                    "⚠ " + why
                } else {
                    AppLang.t("موتور: ", "Engine: ") + e.first().title + if (e.size > 1) AppLang.t(" (+${e.size - 1} پشتیبان)", " (+${e.size - 1} fallback)") else ""
                }
            }
        }.start()
    }

    private fun refreshTargets() {
        targetBtn.text = "🌐 " + AppLang.t("ترجمه به: ", "Translate to: ") + targets.joinToString("، ") { TranslateLangs.nameOf(it) }.ifBlank { "—" }
    }

    private fun chooseTargets(done: () -> Unit) {
        val codes = TranslateLangs.targetCodes()
        val names = codes.map { TranslateLangs.nameOf(it) }.toTypedArray()
        val checked = BooleanArray(codes.size) { codes[it] in targets }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("زبان‌های ترجمه (می‌شود چند زبان را با هم انتخاب کرد)", "Translation languages (you can pick several)"))
            .setMultiChoiceItems(names, checked) { _, i, c -> checked[i] = c }
            .setPositiveButton(AppLang.t("باشه", "OK")) { _, _ ->
                val sel = codes.filterIndexed { i, _ -> checked[i] }
                if (sel.isEmpty()) toast(AppLang.t("دست‌کم یک زبان لازم است.", "At least one language is needed."))
                else {
                    targets = sel
                    prefs.edit().putString("targets", sel.joinToString(",")).apply()
                    done()
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    // ═════════════════════════════ اجرا و پیشرفت ═════════════════════════════

    private fun startConvert() {
        val ref = mediaRef
        if (ref == null) {
            toast(AppLang.t("ابتدا یک فیلم یا فایل صوتی انتخاب کنید.", "Choose a video or audio file first."))
            return
        }
        if (MediaTextState.busy) {
            toast(AppLang.t("یک تبدیل در جریان است.", "A conversion is already running."))
            return
        }
        val code = currentCode()
        val maxChars = (etMaxChars.text.toString().toIntOrNull() ?: 42).coerceIn(16, 120)
        prefs.edit().putInt("max_chars", maxChars).apply()
        val translate = swTranslate.isChecked && targets.isNotEmpty()
        startBtn.isEnabled = false
        status.text = AppLang.t("در حال بررسی موتور…", "Checking the engine…")
        progress.visibility = View.VISIBLE
        progress.progress = 0
        Thread {
            val e = MediaTranscriber.engines(this, code)
            val why = if (e.isEmpty()) MediaTranscriber.noEngineMessage(this, code) else ""
            main.post {
                if (isFinishing || isDestroyed) return@post
                if (e.isEmpty()) {
                    startBtn.isEnabled = true
                    progress.visibility = View.GONE
                    status.text = ""
                    AlertDialog.Builder(this)
                        .setTitle(AppLang.t("موتور تشخیص گفتار آماده نیست", "No speech engine ready"))
                        .setMessage(why)
                        .setPositiveButton(AppLang.t("باز کردن موتور", "Open the engine")) { _, _ -> startActivity(Intent(this, SttEngineActivity::class.java)) }
                        .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                        .showStyled()
                    return@post
                }
                data = null
                transcriptId = null
                resultCard.visibility = View.GONE
                awaitingStart = true
                awaitSince = System.currentTimeMillis()
                stopBtn.isEnabled = true
                val i = Intent(this, MediaTextService::class.java).setAction(MediaTextService.ACTION_START)
                    .putExtra(MediaTextService.EXTRA_URI, ref)
                    .putExtra(MediaTextService.EXTRA_NAME, mediaName)
                    .putExtra(MediaTextService.EXTRA_LANG, code)
                    .putExtra(MediaTextService.EXTRA_CLEAN, swClean.isChecked)
                    .putExtra(MediaTextService.EXTRA_MAX_CHARS, maxChars)
                    .putExtra(MediaTextService.EXTRA_TARGETS, if (translate) targets.joinToString(",") else "")
                ContextCompat.startForegroundService(this, i)
            }
        }.start()
    }

    private fun stopConvert() {
        startService(Intent(this, MediaTextService::class.java).setAction(MediaTextService.ACTION_CANCEL))
        status.text = AppLang.t("در حال توقف…", "Stopping…")
    }

    private fun refreshProgress() {
        if (!::progress.isInitialized) return
        val busy = MediaTextState.busy
        if (busy) awaitingStart = false
        if (!busy && awaitingStart) {
            if (System.currentTimeMillis() - awaitSince < 5000) {
                status.text = AppLang.t("در حال آغاز…", "Starting…")
                return
            }
            awaitingStart = false
        }
        if (busy) {
            val p = MediaTextState.percent
            val el = System.currentTimeMillis() - MediaTextState.startedAt
            val eta = ProgressMath.etaSeconds(el, p)
            progress.visibility = View.VISIBLE
            progress.progress = p
            startBtn.isEnabled = false
            stopBtn.isEnabled = true
            val phase = if (MediaTextState.phase == "translate") AppLang.t("ترجمه", "Translating") else AppLang.t("تبدیل به متن", "Converting to text")
            status.text = phase + (if (MediaTextState.fileName.isNotBlank()) " — ${MediaTextState.fileName}" else "") + "\n" +
                AppLang.t("انجام‌شده: $p٪ · باقی‌مانده: ${ProgressMath.remaining(p)}٪", "Done: $p% · Remaining: ${ProgressMath.remaining(p)}%") + "\n" +
                AppLang.t("زمان گذشته: ${ProgressMath.duration(el / 1000)} · باقی‌ماندهٔ تقریبی: ${ProgressMath.duration(eta)}", "Elapsed: ${ProgressMath.duration(el / 1000)} · Estimated left: ${ProgressMath.duration(eta)}") + "\n" +
                MediaTextState.message
            return
        }
        // کار تمام شد
        startBtn.isEnabled = true
        stopBtn.isEnabled = false
        val err = MediaTextState.error
        val id = MediaTextState.transcriptId
        if (id != null && id != transcriptId) {
            progress.progress = 100
            loadResult(id)
            if (followPending && MediaTextState.finished && !MediaTextState.busy) {
                followPending = false
                main.post { offerFollowUp() }
            }
        }
        if (err != null && (id == null || !MediaTextState.finished)) {
            progress.visibility = View.GONE
            status.text = "⚠ $err"
        } else if (id != null) {
            progress.visibility = View.GONE
            status.text = MediaTextState.message + (if (err != null) "\n⚠ $err" else "")
        }
    }

    private fun restoreState() {
        refreshEngineInfo()
        if (MediaTextState.busy) {
            awaitingStart = true
            awaitSince = System.currentTimeMillis()
            refreshProgress()
            return
        }
        val last = TranscriptStore.lastTranscript(this)
        if (last != null && data == null) {
            transcriptId = null
            loadResult(last.first)
            status.text = AppLang.t("آخرین متن ذخیره‌شده نشان داده شد.", "The last saved text is shown.")
        }
    }

    private fun loadResult(id: String) {
        val d = TranscriptStore.load(this, id) ?: return
        transcriptId = id
        data = d
        viewLang = d.translations.keys.firstOrNull()
        fillViewSpinner()
        resultCard.visibility = View.VISIBLE
        resultInfo.text = d.source.ifBlank { mediaName } + "\n" +
            AppLang.t("${d.lines.size} خط", "${d.lines.size} lines") +
            (if (MediaTextState.engine.isNotBlank() && MediaTextState.transcriptId == id) " · " + MediaTextState.engine else "") +
            (if (d.translations.isNotEmpty()) " · " + AppLang.t("ترجمه: ", "Translated: ") + d.translations.keys.joinToString("، ") { TranslateLangs.nameOf(it) } else "")
        renderPreview()
    }

    private fun fillViewSpinner() {
        val d = data ?: return
        val names = listOf(AppLang.t("متن اصلی", "Original text")) + d.translations.keys.map { AppLang.t("ترجمه: ", "Translation: ") + TranslateLangs.nameOf(it) }
        spViewListener = false
        spView.adapter = com.example.persianfontkeyboard.dictionary.ThemedSpinnerAdapter(this, names, textColor(), color(com.example.persianfontkeyboard.R.attr.appSurface))
        val idx = if (viewLang == null) 0 else d.translations.keys.toList().indexOf(viewLang) + 1
        spView.setSelection(idx.coerceAtLeast(0))
        main.post { spViewListener = true }
    }

    private fun currentLines(): List<TLine> = data?.view(viewLang).orEmpty()

    private fun renderPreview() {
        val lines = currentLines()
        if (lines.isEmpty()) {
            preview.text = AppLang.t("متنی نیست.", "There's no text.")
            return
        }
        val pos = if (mediaAudio && playerReady) (try { player?.currentPosition ?: 0 } catch (_: Throwable) { 0 }) / 1000.0 else -1.0
        val cur = if (pos >= 0) lines.indexOfLast { it.start <= pos } else -1
        val from = if (cur > 3) cur - 3 else 0
        val to = minOf(lines.size, from + 60)
        val sb = SpannableStringBuilder()
        for (i in from until to) {
            val l = lines[i]
            val text = TranscriptFormats.lineText(l, if (viewLang != null) TextMode.TRANSLATED else TextMode.ORIGINAL)
            val start = sb.length
            sb.append('[').append(TranscriptFormats.clock(l.start)).append("] ").append(text.replace('\n', ' ')).append('\n')
            if (i == cur) sb.setSpan(BackgroundColorSpan(Color.argb(70, 255, 193, 7)), start, sb.length - 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        if (to < lines.size) sb.append("… ").append(AppLang.t("و ${lines.size - to} خط دیگر (در خروجی کامل می‌آید)", "and ${lines.size - to} more lines (all in the export)"))
        preview.text = sb
    }

    private fun exportNow() {
        val lines = currentLines()
        if (lines.isEmpty()) {
            toast(AppLang.t("هنوز متنی ساخته نشده.", "No text has been made yet."))
            return
        }
        TranscriptExportUi.show(this, mediaName.ifBlank { data?.source ?: "transcript" }, lines, viewLang ?: "")
    }

    private fun copyText() {
        val lines = currentLines()
        if (lines.isEmpty()) return
        val text = TranscriptFormats.render(lines, OutFormat.TXT, if (viewLang != null) TextMode.TRANSLATED else TextMode.ORIGINAL, false)
        (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("transcript", text))
        toast(AppLang.t("متن کپی شد.", "The text was copied."))
    }

    private fun translateMore() {
        val id = transcriptId
        if (id == null || data == null) return
        if (MediaTextState.busy) {
            toast(AppLang.t("یک کار در جریان است.", "A job is running."))
            return
        }
        chooseTargets {
            awaitingStart = true
            awaitSince = System.currentTimeMillis()
            stopBtn.isEnabled = true
            progress.visibility = View.VISIBLE
            ContextCompat.startForegroundService(
                this,
                Intent(this, MediaTextService::class.java).setAction(MediaTextService.ACTION_TRANSLATE)
                    .putExtra(MediaTextService.EXTRA_ID, id)
                    .putExtra(MediaTextService.EXTRA_TARGETS, targets.joinToString(","))
            )
            // بعد از پایان کار، همین متن با ترجمه‌های تازه دوباره بارگذاری می‌شود
            transcriptId = null
        }
    }

    // ═════════════════════════════ استودیو و دوبله (ادغام استخراج زیرنویس) ═════════════════════════════

    /** SRT متن فعلی را (اصلی، ترجمه یا دوزبانه) در حافظهٔ موقت می‌نویسد؛ null اگر متنی نیست. */
    private fun writeSrt(mode: TextMode): File? {
        val lines = data?.view(if (mode == TextMode.ORIGINAL) null else viewLang).orEmpty()
        if (lines.isEmpty()) return null
        val text = TranscriptFormats.render(lines, OutFormat.SRT, mode, true)
        if (text.isBlank()) return null
        return try {
            val dir = File(cacheDir, "media_text_srt").apply { mkdirs() }
            val base = mediaName.substringBeforeLast('.').filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(40).ifEmpty { "subtitle" }
            File(dir, base + "_" + System.currentTimeMillis() + ".srt").also { it.writeText(text, Charsets.UTF_8) }
        } catch (_: Throwable) {
            null
        }
    }

    /** پرسش «کدام متن؟» (اصلی / ترجمه / دوزبانه) و سپس [done] با فایل SRT. */
    private fun chooseSrt(done: (File) -> Unit) {
        if (data == null || currentLines().isEmpty()) {
            toast(AppLang.t("هنوز متنی ساخته نشده.", "No text has been made yet."))
            return
        }
        val hasTr = viewLang != null && TranscriptFormats.hasTranslation(currentLines())
        if (!hasTr) {
            writeSrt(TextMode.ORIGINAL)?.let(done) ?: toast(AppLang.t("ساخت فایل زیرنویس ناموفق بود.", "Making the subtitle file failed."))
            return
        }
        val modes = listOf(TextMode.TRANSLATED, TextMode.BOTH, TextMode.ORIGINAL)
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("کدام زیرنویس؟", "Which subtitle?"))
            .setItems(arrayOf(
                AppLang.t("ترجمه", "Translation"),
                AppLang.t("دوزبانه (ترجمه + متن اصلی)", "Bilingual (translation + original)"),
                AppLang.t("متن اصلی", "Original text")
            )) { _, i ->
                writeSrt(modes[i])?.let(done) ?: toast(AppLang.t("ساخت فایل زیرنویس ناموفق بود.", "Making the subtitle file failed."))
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    /** حالت «از استودیو باز شده»: SRT را به همان صفحه برمی‌گرداند. */
    private fun sendToStudioReturn() {
        chooseSrt { f ->
            if (callingActivity != null) {
                setResult(RESULT_OK, Intent().putExtra(RESULT_SRT, f.absolutePath))
                finish()
            } else {
                RecordFollowUp.openInStudio(this, mediaRef.orEmpty(), f.absolutePath)
            }
        }
    }

    private fun openStudioWithResult() {
        val ref = mediaRef
        if (ref == null || ref.startsWith("content://") || ref.startsWith("saf:") || !File(ref).isFile) {
            // فایلی که از انتخابگر آمده مسیر مستقیم ندارد؛ فقط زیرنویس به استودیو می‌رود
            chooseSrt { f -> RecordFollowUp.openInStudio(this, "", f.absolutePath) }
            toast(AppLang.t("در استودیو خودتان فیلم را انتخاب کنید.", "Choose the video in the studio yourself."))
            return
        }
        chooseSrt { f -> RecordFollowUp.openInStudio(this, ref, f.absolutePath) }
    }

    private fun dubThisMedia() {
        val ref = mediaRef
        if (ref == null || ref.startsWith("content://") || ref.startsWith("saf:") || !File(ref).isFile) {
            toast(AppLang.t("برای دوبله، فیلم را از «فیلم‌های دانلودشدهٔ پخش زنده» یا یک ضبط انتخاب کنید.", "To dub, pick the video from the live-player downloads or a recording."))
            return
        }
        if (mediaAudio) {
            toast(AppLang.t("دوبله مخصوص فیلم است.", "Dubbing is for videos."))
            return
        }
        RecordFollowUp.startDub(this, ref, mediaName.substringBeforeLast('.'))
    }

    /** بعد از پایان تبدیلِ خودکار (مثلاً بعد از ضبط): ساخت فیلم با زیرنویس یا دوبله را پیشنهاد می‌دهد. */
    private fun offerFollowUp() {
        if (isFinishing || data == null) return
        if (returnSrt && followMode == LiveTranslateSettings.REC_NONE) return
        val ref = mediaRef.orEmpty()
        val canVideo = ref.isNotEmpty() && !ref.startsWith("content://") && !ref.startsWith("saf:") && File(ref).isFile && !mediaAudio
        if (followMode == LiveTranslateSettings.REC_ONECLICK && canVideo) {
            // صف یک‌کلیکی: بدون پرسش، زیرنویس (ترجمه / دوزبانه / اصلی طبق «نحوهٔ نمایش») را به استودیو می‌دهیم و سوزاندن شروع می‌شود
            val hasTr = viewLang != null && TranscriptFormats.hasTranslation(currentLines())
            val mode = if (!hasTr) TextMode.ORIGINAL else when (LiveTranslateSettings.display(this)) {
                com.example.persianfontkeyboard.translate.CaptionMix.SHOW_BILINGUAL -> TextMode.BOTH
                com.example.persianfontkeyboard.translate.CaptionMix.SHOW_ORIGINAL -> TextMode.ORIGINAL
                else -> TextMode.TRANSLATED
            }
            val f = writeSrt(mode)
            if (f != null) {
                RecordFollowUp.openInStudio(this, ref, f.absolutePath, autoBurn = true)
                return
            }
        }
        val items = ArrayList<String>()
        val acts = ArrayList<() -> Unit>()
        items.add(AppLang.t("🎬 ساخت فیلم با زیرنویس در استودیو", "🎬 Make a video with subtitles in the studio"))
        acts.add { openStudioWithResult() }
        if (canVideo && (followMode == LiveTranslateSettings.REC_DUB || followMode == LiveTranslateSettings.REC_BOTH)) {
            items.add(AppLang.t("🎙 دوبله با ترجمهٔ زنده", "🎙 Dub with live translation"))
            acts.add { dubThisMedia() }
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("زیرنویس آماده شد ✓", "Subtitles are ready ✓"))
            .setItems(items.toTypedArray()) { _, i -> acts[i]() }
            .setNegativeButton(AppLang.t("بعداً", "Later"), null)
            .showStyled()
    }

    // ═════════════════════════════ پخش موسیقی (همزمان با تبدیل) ═════════════════════════════

    private fun togglePlay() {
        val ref = mediaRef ?: return
        if (player == null) {
            try {
                val p = MediaPlayer()
                if (ref.startsWith("content://")) p.setDataSource(this, Uri.parse(ref)) else p.setDataSource(ref)
                p.setOnPreparedListener {
                    playerReady = true
                    seek.max = it.duration
                    it.start()
                    playBtn.text = AppLang.t("⏸ مکث", "⏸ Pause")
                }
                p.setOnCompletionListener { playBtn.text = AppLang.t("▶ گوش دادن", "▶ Listen") }
                p.setOnErrorListener { _, _, _ ->
                    toast(AppLang.t("پخش این فایل ممکن نیست؛ تبدیل به متن همچنان کار می‌کند.", "This file can't be played; converting to text still works."))
                    releasePlayer()
                    true
                }
                player = p
                p.prepareAsync()
            } catch (_: Throwable) {
                releasePlayer()
                toast(AppLang.t("پخش این فایل ممکن نیست.", "This file can't be played."))
            }
            return
        }
        val p = player ?: return
        if (!playerReady) return
        try {
            if (p.isPlaying) { p.pause(); playBtn.text = AppLang.t("▶ گوش دادن", "▶ Listen") }
            else { p.start(); playBtn.text = AppLang.t("⏸ مکث", "⏸ Pause") }
        } catch (_: Throwable) { }
    }

    private var lastHighlight = -2

    private fun updatePlayback() {
        val p = player ?: return
        if (!playerReady) return
        try {
            val pos = p.currentPosition
            seek.progress = pos
            playTime.text = ProgressMath.duration((pos / 1000).toLong()) + " / " + ProgressMath.duration((p.duration / 1000).toLong())
            if (p.isPlaying && data != null) {
                val lines = currentLines()
                val cur = lines.indexOfLast { it.start <= pos / 1000.0 }
                if (cur != lastHighlight) { lastHighlight = cur; renderPreview() }
            }
        } catch (_: Throwable) { }
    }

    private fun releasePlayer() {
        try { player?.release() } catch (_: Throwable) { }
        player = null
        playerReady = false
        if (::playBtn.isInitialized) playBtn.text = AppLang.t("▶ گوش دادن", "▶ Listen")
    }

    // ═════════════════════════════ متن ← صدا ═════════════════════════════

    private fun refreshTtsEngineInfo() {
        val back = SpeechSettings.BACKEND_TITLES.getOrNull(SpeechSettings.backend(this)) ?: ""
        ttsEngineInfo.text = AppLang.t("موتور گفتار: ", "Speech engine: ") + back
    }

    private fun importTextFile(uri: Uri) {
        try {
            val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return
            if (bytes.size > 5_000_000) { toast(AppLang.t("فایل خیلی بزرگ است (حداکثر ۵ مگابایت).", "The file is too big (5 MB max).")); return }
            val name = displayName(uri).lowercase()
            val raw = SrtSubtitleParser.decode(bytes)
            val text = if (name.endsWith(".srt") || name.endsWith(".vtt")) {
                SrtSubtitleParser.parse(raw).joinToString("\n") { it.text.replace('\n', ' ') }
            } else raw
            ttsText.setText(text.trim())
            showTab(true)
        } catch (t: Throwable) {
            toast(AppLang.t("خواندن فایل ناموفق بود: ", "Reading the file failed: ") + (t.message ?: ""))
        }
    }

    private fun resultPlainText(): String {
        val lines = currentLines()
        return TranscriptFormats.render(lines, OutFormat.TXT, if (viewLang != null) TextMode.TRANSLATED else TextMode.ORIGINAL, false).trim()
    }

    private fun fillFromResult() {
        val t = resultPlainText()
        if (t.isEmpty()) toast(AppLang.t("هنوز متنی استخراج نشده.", "No text has been extracted yet."))
        else ttsText.setText(t)
    }

    private fun textToSpeechFromResult() {
        val t = resultPlainText()
        if (t.isEmpty()) return
        ttsText.setText(t)
        showTab(true)
    }

    private fun startSpeech() {
        val text = ttsText.text.toString().trim()
        if (text.isEmpty()) {
            toast(AppLang.t("ابتدا متن را بنویسید.", "Write the text first."))
            return
        }
        if (ttsJob?.isActive == true || maker?.isRunning == true) return
        ttsOut = when (spTtsFormat.selectedItemPosition) {
            1 -> SpeechFileMaker.Out.M4A
            2 -> SpeechFileMaker.Out.WAV
            else -> SpeechFileMaker.Out.MP3
        }
        val langCode = sttCodes[spTtsLang.selectedItemPosition.coerceIn(0, sttCodes.size - 1)]
        val trIdx = spTtsTranslate.selectedItemPosition
        val trTo = if (trIdx <= 0) null else TranslateLangs.all.getOrNull(trIdx - 1)?.code
        ttsStart.isEnabled = false
        ttsStop.isEnabled = true
        ttsResult.visibility = View.GONE
        ttsProgress.visibility = View.VISIBLE
        ttsProgress.progress = 0
        releaseTtsPlayer()
        val h = helper ?: AudioHelper(this).also { helper = it }
        val mk = SpeechFileMaker(this, h).also { maker = it }

        ttsJob = lifecycleScope.launch {
            var tag = langCode
            var finalText = text
            try {
                if (tag == "auto") {
                    ttsStatus.text = AppLang.t("تشخیص زبان متن…", "Detecting the text language…")
                    tag = try { TranslateDetect.detect(this@MediaToTextActivity, text.take(600)) } catch (ce: CancellationException) { throw ce } catch (_: Throwable) { "en" }
                    if (tag == TranslateLangs.AUTO || tag.isBlank()) tag = "en"
                }
                if (trTo != null && trTo != tag) {
                    val parts = TranscriptFormats.splitForSpeech(text, 500)
                    val out = ArrayList<String>()
                    for ((i, part) in parts.withIndex()) {
                        ttsStatus.text = AppLang.t("ترجمه: ${i + 1} از ${parts.size}", "Translating: ${i + 1} of ${parts.size}")
                        ttsProgress.progress = (i * 30 / parts.size.coerceAtLeast(1))
                        out.add(TranslateEngine.translate(this@MediaToTextActivity, part, tag, trTo, useHistory = true, record = false).text)
                    }
                    finalText = out.joinToString("\n")
                    tag = trTo
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                ttsStatus.text = "⚠ " + AppLang.t("ترجمه ناموفق بود: ", "Translation failed: ") + ((t as? TranslateEngine.Failure)?.details?.firstOrNull() ?: t.message ?: "")
                ttsStart.isEnabled = true; ttsStop.isEnabled = false; ttsProgress.visibility = View.GONE
                return@launch
            }
            val base = if (trTo != null) 30 else 0
            val chunks = TranscriptFormats.splitForSpeech(finalText, 350)
            val t0 = System.currentTimeMillis()
            mk.make(chunks, tag, mediaName.ifBlank { "speech" }.let { if (it == "media") "speech" else it }, ttsOut, { done, total ->
                val p = base + (100 - base) * done / total.coerceAtLeast(1)
                ttsProgress.progress = p.coerceIn(0, 99)
                val el = System.currentTimeMillis() - t0
                ttsStatus.text = AppLang.t("ساخت صدا: $p٪ انجام‌شده · ${100 - p}٪ باقی‌مانده", "Making audio: $p% done · ${100 - p}% left") +
                    "\n" + AppLang.t("تکهٔ $done از $total · باقی‌ماندهٔ تقریبی: ", "Part $done of $total · Estimated left: ") + ProgressMath.duration(ProgressMath.etaSeconds(el, ((done * 100) / total.coerceAtLeast(1))))
            }, { result, err ->
                ttsStart.isEnabled = true
                ttsStop.isEnabled = false
                if (result == null) {
                    ttsProgress.visibility = View.GONE
                    ttsStatus.text = "⚠ " + (err ?: AppLang.t("ساخت صدا ناموفق بود", "Making the audio failed"))
                } else {
                    ttsProgress.progress = 100
                    ttsProgress.visibility = View.GONE
                    ttsFile = result.file
                    ttsStatus.text = AppLang.t("فایل صوتی ساخته شد ✓", "The audio file is ready ✓")
                    ttsResult.visibility = View.VISIBLE
                    ttsResultInfo.text = result.file.name + "\n" + ProgressMath.duration(result.seconds.toLong()) + " · " + com.example.persianfontkeyboard.MovieFormat.bytes(result.file.length(), AppLang.isPersian)
                }
            })
        }
    }

    private fun stopSpeech() {
        maker?.cancel()
        ttsJob?.cancel()
        ttsStart.isEnabled = true
        ttsStop.isEnabled = false
        ttsProgress.visibility = View.GONE
        ttsStatus.text = AppLang.t("متوقف شد.", "Stopped.")
    }

    private fun releaseTtsPlayer() {
        try { ttsPlayer?.release() } catch (_: Throwable) { }
        ttsPlayer = null
        if (::ttsListenBtn.isInitialized) ttsListenBtn.text = AppLang.t("▶ گوش دادن (اختیاری)", "▶ Listen (optional)")
    }

    private fun listenResult() {
        val f = ttsFile ?: return
        val p = ttsPlayer
        if (p != null) {
            try {
                if (p.isPlaying) { p.pause(); ttsListenBtn.text = AppLang.t("▶ ادامه", "▶ Resume") }
                else { p.start(); ttsListenBtn.text = AppLang.t("⏸ مکث", "⏸ Pause") }
            } catch (_: Throwable) { releaseTtsPlayer() }
            return
        }
        try {
            val np = MediaPlayer()
            np.setDataSource(f.absolutePath)
            np.setOnPreparedListener { it.start(); ttsListenBtn.text = AppLang.t("⏸ مکث", "⏸ Pause") }
            np.setOnCompletionListener { releaseTtsPlayer() }
            np.setOnErrorListener { _, _, _ -> releaseTtsPlayer(); true }
            ttsPlayer = np
            np.prepareAsync()
        } catch (_: Throwable) {
            releaseTtsPlayer()
            toast(AppLang.t("پخش فایل ممکن نشد.", "Couldn't play the file."))
        }
    }

    private fun saveSpeech() {
        val f = ttsFile ?: return
        if (!MediaExport.isSupported()) { shareSpeech(); return }
        val ok = try { MediaExport.saveToDownloads(this, f, ttsOut.mime, "Speech") } catch (_: Throwable) { false }
        toast(if (ok) AppLang.t("ذخیره شد: دانلودها ← DabireIrani ← Speech", "Saved: Downloads → DabireIrani → Speech") else AppLang.t("ذخیره ناموفق بود", "Saving failed"))
    }

    private fun shareSpeech() {
        val f = ttsFile ?: return
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", f)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = ttsOut.mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(send, AppLang.t("اشتراک‌گذاری فایل صوتی", "Share the audio file")))
        } catch (e: Exception) {
            toast(AppLang.t("اشتراک‌گذاری ناموفق بود: ", "Sharing failed: ") + (e.message ?: ""))
        }
    }

    // ═════════════════════════════ چرخهٔ عمر ═════════════════════════════

    override fun onStart() {
        super.onStart()
        ContextCompat.registerReceiver(this, receiver, IntentFilter(MediaTextService.ACTION_EVENT), ContextCompat.RECEIVER_NOT_EXPORTED)
        main.post(ticker)
        refreshProgress()
    }

    override fun onStop() {
        main.removeCallbacks(ticker)
        try { unregisterReceiver(receiver) } catch (_: Throwable) { }
        try { if (player?.isPlaying == true) { player?.pause(); playBtn.text = AppLang.t("▶ گوش دادن", "▶ Listen") } } catch (_: Throwable) { }
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        refreshEngineInfo()
        if (::ttsEngineInfo.isInitialized) refreshTtsEngineInfo()
    }

    override fun onDestroy() {
        releasePlayer()
        releaseTtsPlayer()
        maker?.cancel()
        ttsJob?.cancel()
        try { helper?.release() } catch (_: Throwable) { }
        main.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
