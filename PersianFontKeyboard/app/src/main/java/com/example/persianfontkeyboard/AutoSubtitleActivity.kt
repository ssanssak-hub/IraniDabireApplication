package com.example.persianfontkeyboard

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.translate.LiveSubtitleTranslator
import com.example.persianfontkeyboard.translate.LiveTranslateSettings
import com.example.persianfontkeyboard.translate.TranslateLangs
import com.example.persianfontkeyboard.translate.TranslateSettings
import kotlinx.coroutines.launch
import java.io.File

/**
 * استخراج خودکار زیرنویس از صدای فیلم.
 *  - انتخاب موتور (Vosk سبک و سریع / Whisper دقیق‌تر) و مدل؛ مدل بار اول دانلود می‌شود
 *    (یا از فایل دستی وارد می‌شود). همهٔ نسخه‌های منتشرشدهٔ Vosk و Whisper از «همهٔ مدل‌ها و نسخه‌ها» قابل انتخاب‌اند.
 *  - پردازش در سرویس پیش‌زمینه انجام می‌شود و با رفتن به پس‌زمینه ادامه می‌یابد.
 *  - نتیجه فایل SRT است که به ویرایشگر زیرنویس برمی‌گردد یا اشتراک‌گذاری می‌شود.
 */
class AutoSubtitleActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_VIDEO = "video_path"
        const val RESULT_SRT = "srt_path"
    }

    private var videoPath: String? = null
    private val engines = SpeechModels.Engine.values()
    private var models: List<SpeechModels.Model> = emptyList()
    private val handler = Handler(Looper.getMainLooper())
    private var importing = false
    private var updating = false
    private var suggestModel: SpeechModels.Model? = null

    private val languages = listOf(
        AppLang.t("خودکار (تشخیص زبان)", "Auto (detect language)") to "auto", "فارسی" to "fa", "English" to "en", "العربية" to "ar",
        "Türkçe" to "tr", "Русский" to "ru", "Deutsch" to "de", "Français" to "fr", "Español" to "es"
    )
    private val charOptions = listOf(28, 38, 50, 70)
    private val threadOptions = listOf(0, 2, 4, 6)

    private lateinit var engineSpinner: Spinner
    private lateinit var modelSpinner: Spinner
    private lateinit var modelStatus: TextView
    private lateinit var btnBrowse: Button
    private lateinit var btnSuggest: Button
    private lateinit var btnDownload: Button
    private lateinit var btnDelete: Button
    private lateinit var btnImport: Button
    private lateinit var whisperOptions: LinearLayout
    private lateinit var langSpinner: Spinner
    private lateinit var beamSpinner: Spinner
    private lateinit var threadsSpinner: Spinner
    private lateinit var charsSpinner: Spinner
    private lateinit var cleanSwitch: SwitchCompat
    private lateinit var btnStart: Button
    private lateinit var btnCancel: Button
    private lateinit var progress: ProgressBar
    private lateinit var status: TextView
    private lateinit var resultCard: LinearLayout
    private lateinit var preview: TextView
    private lateinit var btnTranslate: Button
    private var translating = false

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun color(attr: Int): Int = ThemeManager.themeColor(this, attr)
    private fun textColor(): Int = TextColorManager.getColor(this)

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            handler.post { render() }
        }
    }

    private val pickModelFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importModel(uri)
    }

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        videoPath = intent.getStringExtra(EXTRA_VIDEO) ?: AutoSubState.videoPath
        AutoSubState.videoPath = videoPath

        buildUi()
        ContextCompat.registerReceiver(
            this, receiver, IntentFilter(AutoSubtitleService.ACTION_EVENT), ContextCompat.RECEIVER_NOT_EXPORTED
        )
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        reloadModels()
        render()
        // فهرست آنلاین نسخه‌ها (هر ۱۲ ساعت یک‌بار؛ اگر اینترنت نباشد همان فهرست ذخیره‌شده می‌ماند)
        SpeechCatalog.refresh(this) {
            if (!isFinishing) {
                reloadModels()
                render()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    override fun onDestroy() {
        try {
            unregisterReceiver(receiver)
        } catch (_: Exception) {
        }
        super.onDestroy()
    }

    // ---------------------------------------------------------------------------------
    // ساخت صفحه
    // ---------------------------------------------------------------------------------

    private fun label(text: String, size: Float = 12f, bold: Boolean = false): TextView =
        TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(textColor())
            textDirection = AppLang.textDirection
            setLineSpacing(0f, 1.2f)
            if (bold) setTypeface(Typeface.DEFAULT_BOLD)
        }

    private fun params(top: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = dp(top) }

    private fun button(text: String, onClick: () -> Unit): Button =
        Button(this).apply {
            this.text = text
            textSize = 12.5f
            setTextColor(color(R.attr.appOnAccent))
            backgroundTintList = ColorStateList.valueOf(color(R.attr.appAccent))
            setOnClickListener { onClick() }
        }

    private fun spinner(items: List<String>, selected: Int = 0, onChange: (Int) -> Unit = {}): Spinner =
        Spinner(this).apply {
            adapter = ArrayAdapter(this@AutoSubtitleActivity, android.R.layout.simple_spinner_item, items)
                .also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
            setSelection(selected)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                    if (!updating) onChange(pos)
                }

                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(color(R.attr.appBackground))
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setBackgroundColor(color(R.attr.appToolbar))
        }
        bar.addView(
            ImageButton(this).apply {
                setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
                setBackgroundResource(android.R.color.transparent)
                contentDescription = AppLang.t("بازگشت", "Back")
                setOnClickListener { finish() }
            },
            LinearLayout.LayoutParams(dp(34), dp(34))
        )
        bar.addView(
            TextView(this).apply {
                text = AppLang.t("استخراج خودکار زیرنویس", "Auto subtitle extraction")
                setTextColor(color(R.attr.appToolbarText))
                textSize = 13f
                setTypeface(Typeface.DEFAULT_BOLD)
                setPadding(dp(8), 0, 0, 0)
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        root.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(24))
        }

        val videoName = videoPath?.let { File(it).name }
        content.addView(
            label(
                if (videoName == null) AppLang.t("فیلمی انتخاب نشده است؛ ابتدا در صفحهٔ زیرنویس یک فیلم انتخاب کنید.", "No video has been chosen; first choose a video on the subtitle page.")
                else AppLang.t("فیلم: $videoName", "Video: $videoName"),
                12.5f, bold = true
            ),
            params()
        )
        content.addView(
            label(
                AppLang.t("گفتار فیلم به متن زیرنویس زمان‌دار تبدیل می‌شود. Vosk سبک‌تر و سریع‌تر است؛ Whisper دقیق‌تر است و برای فارسی بهتر جواب می‌دهد، ولی کندتر است و مدل سنگین‌تری دارد. مدل‌ها فقط بار اول دانلود می‌شوند و بعد از آن همه‌چیز بدون اینترنت کار می‌کند.", "The video's speech is converted into timed subtitle text. Vosk is lighter and faster; Whisper is more accurate and works better for Persian, but is slower and has a heavier model. Models are only downloaded the first time and after that everything works without internet."),
                11.5f
            ),
            params(6)
        )

        // موتور و مدل
        content.addView(label(AppLang.t("موتور تشخیص گفتار", "Speech recognition engine"), 12f, bold = true), params(14))
        engineSpinner = spinner(
            listOf(AppLang.t("Vosk (سبک و سریع)", "Vosk (light and fast)"), AppLang.t("Whisper (دقیق‌تر، کندتر)", "Whisper (more accurate, slower)")),
            getSharedPreferences("auto_subtitle_prefs", MODE_PRIVATE).getInt("engine", 1).coerceIn(0, 1)
        ) {
            getSharedPreferences("auto_subtitle_prefs", MODE_PRIVATE).edit().putInt("engine", it).apply()
            reloadModels()
            render()
        }
        content.addView(engineSpinner, params())

        content.addView(label(AppLang.t("مدل", "Model"), 12f, bold = true), params(8))
        modelSpinner = spinner(listOf("—")) { render() }
        content.addView(modelSpinner, params())
        modelStatus = label("", 11.5f)
        content.addView(modelStatus, params(4))

        btnBrowse = button(AppLang.t("🔎 همهٔ مدل‌ها و نسخه‌ها (جدیدترین و قدیمی)…", "🔎 All models and versions (latest and older)…")) {
            SpeechModelBrowser.show(this, selectedEngine(), selectedModel()?.id) { m -> chooseModel(m) }
        }
        content.addView(btnBrowse, params(4))
        btnSuggest = button("") { suggestModel?.let { chooseModel(it) } }
        content.addView(btnSuggest, params(4))

        btnDownload = button(AppLang.t("دانلود مدل", "Download model")) { startDownload() }
        content.addView(btnDownload, params(6))
        btnImport = button(AppLang.t("انتخاب فایل مدل از حافظه (اگر دانلود ممکن نیست)", "Choose the model file from storage (if downloading isn't possible)")) { pickModelFile.launch(arrayOf("*/*")) }
        content.addView(btnImport, params(4))
        btnDelete = button(AppLang.t("حذف مدل از دستگاه", "Delete the model from the device")) { confirmDelete() }
        content.addView(btnDelete, params(4))

        // گزینه‌های Whisper
        whisperOptions = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        whisperOptions.addView(label(AppLang.t("زبان گفتار", "Speech language"), 12f, bold = true), params(10))
        langSpinner = spinner(languages.map { it.first }, 1)
        whisperOptions.addView(langSpinner, params())
        whisperOptions.addView(label(AppLang.t("کیفیت رمزگشایی", "Decoding quality"), 12f, bold = true), params(8))
        beamSpinner = spinner(listOf(AppLang.t("سریع", "Fast"), AppLang.t("دقیق‌تر (کندتر)", "More accurate (slower)")), 0)
        whisperOptions.addView(beamSpinner, params())
        whisperOptions.addView(label(AppLang.t("تعداد رشته‌های پردازنده", "Number of processor threads"), 12f, bold = true), params(8))
        threadsSpinner = spinner(listOf(AppLang.t("خودکار", "Auto"), AppLang.t("۲", "2"), AppLang.t("۴", "4"), AppLang.t("۶", "6")), 0)
        whisperOptions.addView(threadsSpinner, params())
        content.addView(whisperOptions, params())

        content.addView(label(AppLang.t("حداکثر طول هر خط زیرنویس (حرف)", "Maximum length of each subtitle line (letters)"), 12f, bold = true), params(10))
        charsSpinner = spinner(charOptions.map { it.toString() }, 1)
        content.addView(charsSpinner, params())

        cleanSwitch = SwitchCompat(this).apply {
            text = AppLang.t("پاک‌سازی صدا پیش از تشخیص (توصیه می‌شود)", "Clean the audio before recognition (recommended)")
            setTextColor(textColor())
            textSize = 12.5f
            isChecked = true
        }
        content.addView(cleanSwitch, params(10))

        btnStart = button(AppLang.t("شروع استخراج زیرنویس", "Start subtitle extraction")) { startTranscribe() }
        content.addView(btnStart, params(14))
        btnCancel = button(AppLang.t("لغو", "Cancel")) {
            startService(Intent(this, AutoSubtitleService::class.java).setAction(AutoSubtitleService.ACTION_CANCEL))
        }
        content.addView(btnCancel, params(6))

        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        content.addView(progress, params(10))
        status = label("", 12f)
        content.addView(status, params(4))

        // نتیجه
        resultCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(color(R.attr.appSurface))
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }
        resultCard.addView(label(AppLang.t("پیش‌نمایش زیرنویس ساخته‌شده", "Preview the generated subtitles"), 12.5f, bold = true))
        preview = label("", 12f).apply { setTextIsSelectable(true) }
        resultCard.addView(preview, params(6))
        btnTranslate = button(AppLang.t("🌐 ترجمهٔ این زیرنویس با موتور ترجمه", "🌐 Translate this subtitle with the Translation engine")) { askTranslate() }
        resultCard.addView(btnTranslate, params(10))
        resultCard.addView(button(AppLang.t("استفاده در ویرایشگر زیرنویس", "Use in the subtitle editor")) { useResult() }, params(4))
        resultCard.addView(button(AppLang.t("ذخیره و اشتراک‌گذاری فایل SRT", "Save and share the SRT file")) { shareResult() }, params(4))
        content.addView(resultCard, params(14))

        val scroll = ScrollView(this)
        scroll.addView(content, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        MainMenuApply.attach(this, MenuTarget.SUBTITLE_CREATE)
    }

    // ---------------------------------------------------------------------------------
    // مدل‌ها
    // ---------------------------------------------------------------------------------

    private fun selectedEngine(): SpeechModels.Engine = engines[engineSpinner.selectedItemPosition.coerceIn(0, engines.size - 1)]

    private fun selectedModel(): SpeechModels.Model? = models.getOrNull(modelSpinner.selectedItemPosition)

    /** یک مدل (مثلاً از «همهٔ نسخه‌ها» یا پیشنهاد جایگزین) را انتخاب می‌کند. */
    private fun chooseModel(m: SpeechModels.Model) {
        val prefs = getSharedPreferences("auto_subtitle_prefs", MODE_PRIVATE)
        prefs.edit().putString("model_${m.engine.name}", m.id).putInt("engine", engines.indexOf(m.engine).coerceAtLeast(0)).apply()
        if (m.engine != selectedEngine()) {
            updating = true
            engineSpinner.setSelection(engines.indexOf(m.engine).coerceAtLeast(0))
            updating = false
        }
        reloadModels()
        render()
    }

    private fun reloadModels() {
        val prefs = getSharedPreferences("auto_subtitle_prefs", MODE_PRIVATE)
        val lastId = prefs.getString("model_${selectedEngine().name}", null)
        // در فهرست کشویی: مدل‌های داخلی + هر نسخه‌ای که نصب شده یا انتخاب شده؛
        // همهٔ نسخه‌ها (صدها مدل) از دکمهٔ «همهٔ مدل‌ها و نسخه‌ها» دیده می‌شوند.
        models = SpeechModels.forEngine(selectedEngine()).filter {
            it.builtIn || it.id == lastId || SpeechModels.isInstalled(this, it)
        }
        // پیش‌فرض: آخرین مدل انتخابی، وگرنه نخستین مدل نصب‌شده، وگرنه مدل پیشنهادی (Whisper small / Vosk فارسی)
        val preferred = models.indexOfFirst { it.id == lastId }.takeIf { it >= 0 }
            ?: models.indexOfFirst { SpeechModels.isInstalled(this, it) }.takeIf { it >= 0 }
            ?: models.indexOfFirst { it.id == "whisper-small" || it.id == "vosk-fa-small" }.coerceAtLeast(0)
        updating = true
        modelSpinner.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_item,
            models.map { m -> m.title + if (SpeechModels.isInstalled(this, m)) "  ✓" else "" }
        ).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
        modelSpinner.setSelection(preferred)
        updating = false
    }

    private fun startDownload() {
        val model = selectedModel() ?: return
        getSharedPreferences("auto_subtitle_prefs", MODE_PRIVATE).edit()
            .putString("model_${selectedEngine().name}", model.id).apply()
        ContextCompat.startForegroundService(
            this,
            Intent(this, AutoSubtitleService::class.java)
                .setAction(AutoSubtitleService.ACTION_DOWNLOAD)
                .putExtra(AutoSubtitleService.EXTRA_MODEL, model.id)
        )
        handler.postDelayed({ render() }, 400)
        // مدل Vosk بدون موتور Vosk کار نمی‌کند؛ موتور همراه برنامه نیست، پس نصبش را پیشنهاد می‌دهیم
        if (model.engine == SpeechModels.Engine.VOSK && !VoskRuntime.isAvailable(this)) {
            VoskRuntime.confirmInstall(this) { render() }
        }
    }

    private fun confirmDelete() {
        val model = selectedModel() ?: return
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("حذف مدل", "Delete model"))
            .setMessage(AppLang.t("مدل «${model.title}» از دستگاه پاک شود؟ برای استفادهٔ بعدی باید دوباره دانلود شود.", "Delete the model “${model.title}” from the device? It must be downloaded again for next use."))
            .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ ->
                SpeechModels.delete(this, model)
                reloadModels()
                render()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun importModel(uri: Uri) {
        val model = selectedModel() ?: return
        importing = true
        render()
        Thread {
            val error = try {
                contentResolver.openInputStream(uri)?.use { SpeechModels.importModel(this, model, it) }
                    ?: AppLang.t("فایل خوانده نشد", "The file couldn't be read")
            } catch (e: Exception) {
                AppLang.t("وارد کردن مدل ناموفق بود: ${e.message}", "Importing the model failed: ${e.message}")
            }
            handler.post {
                importing = false
                reloadModels()
                render()
                Toast.makeText(this, error ?: AppLang.t("مدل نصب شد ✓", "Model installed ✓"), Toast.LENGTH_LONG).show()
            }
        }.start()
    }

    // ---------------------------------------------------------------------------------
    // اجرا
    // ---------------------------------------------------------------------------------

    private fun startTranscribe() {
        val model = selectedModel() ?: return
        val video = videoPath
        if (video == null || !File(video).isFile) {
            Toast.makeText(this, AppLang.t("ابتدا در صفحهٔ زیرنویس یک فیلم انتخاب کنید", "First choose a video on the subtitle page"), Toast.LENGTH_LONG).show()
            return
        }
        if (model.engine == SpeechModels.Engine.VOSK && !VoskRuntime.isAvailable(this)) {
            VoskRuntime.confirmInstall(this) { render() }
            return
        }
        getSharedPreferences("auto_subtitle_prefs", MODE_PRIVATE).edit()
            .putString("model_${selectedEngine().name}", model.id).apply()
        val language = if (model.engine == SpeechModels.Engine.WHISPER) {
            languages[langSpinner.selectedItemPosition.coerceIn(0, languages.size - 1)].second
        } else {
            "fa"
        }
        ContextCompat.startForegroundService(
            this,
            Intent(this, AutoSubtitleService::class.java)
                .setAction(AutoSubtitleService.ACTION_TRANSCRIBE)
                .putExtra(AutoSubtitleService.EXTRA_VIDEO, video)
                .putExtra(AutoSubtitleService.EXTRA_MODEL, model.id)
                .putExtra(AutoSubtitleService.EXTRA_LANG, language)
                .putExtra(AutoSubtitleService.EXTRA_CLEAN, cleanSwitch.isChecked)
                .putExtra(AutoSubtitleService.EXTRA_MAX_CHARS, charOptions[charsSpinner.selectedItemPosition.coerceIn(0, charOptions.size - 1)])
                .putExtra(AutoSubtitleService.EXTRA_THREADS, threadOptions[threadsSpinner.selectedItemPosition.coerceIn(0, threadOptions.size - 1)])
                .putExtra(AutoSubtitleService.EXTRA_BEAM, if (beamSpinner.selectedItemPosition == 1) 5 else 1)
        )
        handler.postDelayed({ render() }, 400)
    }

    // ---------------------------------------------------------------------------------
    // نمایش وضعیت
    // ---------------------------------------------------------------------------------

    private fun render() {
        if (!::btnStart.isInitialized) return
        val busy = AutoSubState.busy || importing
        val engine = selectedEngine()
        val model = selectedModel()
        val installed = model != null && SpeechModels.isInstalled(this, model)
        val fit = if (model != null) ModelFit.check(this, model) else null
        val blocked = fit?.level == ModelFit.Level.BLOCKED
        val newer = if (model != null) SpeechCatalog.newerVersion(model) else null

        val base = when {
            model == null -> ""
            installed -> AppLang.t("${model.note}\nنصب شده ✓", "${model.note}\nInstalled ✓")
            else -> {
                val partial = SpeechModels.partialBytes(this, model) / 1_048_576
                AppLang.t("${model.note}\nحجم دانلود حدود ${model.sizeMb} مگابایت", "${model.note}\nDownload size about ${model.sizeMb} MB") + if (partial > 0) AppLang.t(" (${partial} مگابایت دانلود شده؛ ادامه می‌یابد)", " (${partial} MB downloaded; it will resume)") else ""
            }
        }
        modelStatus.text = if (fit != null && fit.level != ModelFit.Level.OK) base + "\n⚠ " + fit.reason else base

        // پیشنهاد: جایگزینِ سازگار (اگر مدل روی این دستگاه مشکل دارد) یا نسخهٔ جدیدتر
        val fb = fit?.fallback
        suggestModel = if (fit != null && fit.level != ModelFit.Level.OK && fb != null) fb else newer
        val sug = suggestModel
        btnSuggest.visibility = if (sug != null && !busy) View.VISIBLE else View.GONE
        if (sug != null) {
            btnSuggest.text = if (sug === fb && fit.level != ModelFit.Level.OK) {
                AppLang.t("استفاده از مدل پیشنهادی: ${sug.title}", "Use the suggested model: ${sug.title}")
            } else {
                AppLang.t("⬆ نسخهٔ جدیدتر: ${sug.title}", "⬆ Newer version: ${sug.title}")
            }
        }
        btnBrowse.isEnabled = !busy

        btnDownload.visibility = if (!installed && !busy && !blocked) View.VISIBLE else View.GONE
        btnImport.visibility = if (!installed && !busy && !blocked) View.VISIBLE else View.GONE
        btnDelete.visibility = if (installed && !busy) View.VISIBLE else View.GONE
        whisperOptions.visibility = if (engine == SpeechModels.Engine.WHISPER) View.VISIBLE else View.GONE

        listOf<View>(engineSpinner, modelSpinner, langSpinner, beamSpinner, threadsSpinner, charsSpinner, cleanSwitch)
            .forEach { it.isEnabled = !busy }
        btnStart.isEnabled = installed && !busy && !blocked && videoPath != null
        btnCancel.visibility = if (AutoSubState.busy) View.VISIBLE else View.GONE
        btnTranslate.visibility = if (TranslateSettings.placeEnabled(this, LiveTranslateSettings.PLACE_SUBTITLE_CREATE)) View.VISIBLE else View.GONE
        btnTranslate.isEnabled = !translating
        progress.visibility = if (AutoSubState.busy) View.VISIBLE else View.GONE
        progress.progress = AutoSubState.percent

        status.text = when {
            importing -> AppLang.t("در حال وارد کردن مدل…", "Importing the model…")
            AutoSubState.busy -> AutoSubState.message
            AutoSubState.error != null -> AutoSubState.error
            else -> ""
        }

        val path = AutoSubState.resultPath
        if (!busy && path != null && File(path).isFile) {
            val lines = try {
                SrtSubtitleParser.parse(File(path).readText(Charsets.UTF_8))
            } catch (_: Exception) {
                emptyList()
            }
            if (lines.isNotEmpty()) {
                preview.text = AppLang.t("${TehranTime.faDigits(lines.size.toString())} خط؛ ۱۰ خط نخست:\n", "${TehranTime.faDigits(lines.size.toString())} lines; first 10 lines:\n") +
                    lines.take(10).joinToString("\n") { "[${AssSubtitleBuilder.formatForDisplay(it.startSeconds)}] ${it.text}" }
                resultCard.visibility = View.VISIBLE
                return
            }
        }
        resultCard.visibility = View.GONE
    }

    // ---------------------------------------------------------------------------------
    // ترجمهٔ زیرنویس ساخته‌شده با «موتور ترجمه»
    // ---------------------------------------------------------------------------------

    private fun askTranslate() {
        val path = AutoSubState.resultPath ?: return
        if (!File(path).isFile) return
        val codes = TranslateLangs.targetCodes()
        val saved = TranslateSettings.toFor(this, LiveTranslateSettings.PLACE_SUBTITLE_CREATE)
        val sp = spinner(codes.map { TranslateLangs.nameOf(it) }, codes.indexOf(saved).coerceAtLeast(0))
        val bi = SwitchCompat(this).apply {
            text = AppLang.t("دوزبانه (ترجمه بالا، متن اصلی پایین)", "Bilingual (translation on top, original below)")
            setTextColor(textColor())
            textSize = 12.5f
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(label(AppLang.t("ترجمه به", "Translate to"), 12f, bold = true))
            addView(sp, params())
            addView(bi, params(10))
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("ترجمهٔ زیرنویس", "Translate the subtitle"))
            .setView(box)
            .setPositiveButton(AppLang.t("شروع", "Start")) { _, _ ->
                val to = codes[sp.selectedItemPosition.coerceIn(0, codes.size - 1)]
                TranslateSettings.setPlaceTarget(this, LiveTranslateSettings.PLACE_SUBTITLE_CREATE, to)
                runTranslate(path, to, bi.isChecked)
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun runTranslate(path: String, to: String, bilingual: Boolean) {
        val lines = try {
            SrtSubtitleParser.parse(File(path).readText(Charsets.UTF_8))
        } catch (_: Exception) {
            emptyList()
        }
        if (lines.isEmpty()) return
        translating = true
        btnTranslate.isEnabled = false
        val tr = LiveSubtitleTranslator(applicationContext, lifecycleScope)
        tr.onProgress = { p -> status.text = LiveSubtitleTranslator.describe(p) }
        val job = tr.start(lines, TranslateLangs.AUTO, to, null)
        lifecycleScope.launch {
            job.join()
            translating = false
            val p = tr.progress()
            if (p.done == 0 || p.done - p.failed <= 0) {
                Toast.makeText(
                    this@AutoSubtitleActivity,
                    AppLang.t("ترجمه انجام نشد: ", "Translation failed: ") + (p.error ?: ""),
                    Toast.LENGTH_LONG
                ).show()
            } else {
                val out = File(File(path).parentFile, "auto_${System.currentTimeMillis()}.$to.srt")
                out.writeText(SubtitleSegmenter.toSrt(tr.exportLines(bilingual)), Charsets.UTF_8)
                AutoSubState.resultPath = out.absolutePath
                Toast.makeText(
                    this@AutoSubtitleActivity,
                    AppLang.t("زیرنویس ترجمه شد ✓ (دکمه‌های پایین حالا روی همین فایل کار می‌کنند)", "Subtitle translated ✓ (the buttons below now use this file)"),
                    Toast.LENGTH_LONG
                ).show()
            }
            render()
        }
    }

    private fun useResult() {
        val path = AutoSubState.resultPath ?: return
        if (callingActivity != null) {
            // از صفحهٔ زیرنویس باز شده؛ نتیجه به همان‌جا برمی‌گردد
            setResult(RESULT_OK, Intent().putExtra(RESULT_SRT, path))
        } else {
            // از اعلانِ «زیرنویس آماده شد» باز شده؛ نتیجه‌ای برای برگرداندن وجود ندارد، پس خودمان
            // صفحهٔ زیرنویس را (با حفظ وضعیتش) باز می‌کنیم و فایل را به آن می‌دهیم.
            startActivity(
                Intent(this, SubtitleBurnActivity::class.java)
                    .putExtra(SubtitleBurnActivity.EXTRA_AUTO_SRT, path)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
        }
        finish()
    }

    private fun shareResult() {
        val path = AutoSubState.resultPath ?: return
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", File(path))
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "application/x-subrip"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(send, AppLang.t("اشتراک‌گذاری فایل SRT", "Share the SRT file")))
        } catch (e: Exception) {
            Toast.makeText(this, AppLang.t("اشتراک‌گذاری ناموفق بود: ${e.message}", "Sharing failed: ${e.message}"), Toast.LENGTH_LONG).show()
        }
    }
}
