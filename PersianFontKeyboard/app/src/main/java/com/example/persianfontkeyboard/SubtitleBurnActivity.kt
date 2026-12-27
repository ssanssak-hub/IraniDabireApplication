package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.tvradio.TvRadioModule

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.AlphaAnimation
import android.view.animation.Animation
import android.view.animation.AnimationSet
import android.view.animation.BounceInterpolator
import android.view.animation.CycleInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.view.animation.RotateAnimation
import android.view.animation.ScaleAnimation
import android.view.animation.TranslateAnimation
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * استودیوی ساخت فیلم و زیرنویس‌گذاری.
 *
 * زیرنویس: ورود SRT، استخراج خودکار، افزودن/ویرایش خط‌ها با کیبورد برنامه، استایل کامل (اندازه، رنگ، حاشیه،
 * سایه، جعبهٔ پس‌زمینه، ضخامت، مکان) و ۲۷ افکت ورود زیرنویس + دوزبانه‌کردن با دبیره‌های باستانی.
 * فیلم: ۳۷ افکت رنگ، روشنایی/کنتراست/اشباع، چرخش و آینه، برش ابتدا و انتها، سرعت، محو ابتدا/انتها،
 * لوگو/واترمارک، موسیقی پس‌زمینه (با میکس صدای اصلی)، حذف صدا، کیفیت/اندازه/فریم‌ریت، صف چندفیلمی.
 */
class SubtitleBurnActivity : AppCompatActivity() {

    private class VideoItem(val path: String, val name: String, val duration: Double, val width: Int, val height: Int, val hasAudio: Boolean)

    companion object {
        /** مسیر فایل SRT خودکار که از اعلانِ «زیرنویس آماده شد» به این صفحه داده می‌شود. */
        const val EXTRA_AUTO_SRT = "auto_srt_path"

        /** مسیر یک فیلم روی گوشی (مثلاً ضبط یک شبکه) که هنگام باز شدن استودیو بارگذاری می‌شود. */
        const val EXTRA_VIDEO_PATH = "studio_video_path"

        /** صف یک‌کلیکی: بعد از بارگذاری فیلم و زیرنویس، با آخرین استایل ذخیره‌شده سوزاندن در پس‌زمینه شروع شود. */
        const val EXTRA_AUTO_BURN = "studio_auto_burn"

        /** آیا صفحهٔ استودیو همین الان جلوی چشم کاربر است؟ (سرویس برای تصمیم دربارهٔ اعلان پایان کار می‌پرسد) */
        @Volatile var visibleNow = false
    }

    private val handler = Handler(Looper.getMainLooper())

    /** درخواست سوزاندن خودکار (صف یک‌کلیکی) که منتظر آماده‌شدن فیلم است. */
    private var pendingAutoBurn = false

    // ---------- داده ----------
    private val subtitleLines = mutableListOf<SubtitleLine>()
    private val videos = mutableListOf<VideoItem>()
    private var previewIndex = 0
    private var style = SubtitleStyle()
    private var selectedFontFile: String? = null
    private var fontFamilyName = "sans-serif"
    private var lastCueIndex = -1
    private var previewColorAnim: android.animation.ValueAnimator? = null
    private val undoStack = mutableListOf<List<SubtitleLine>>()
    private var undoButton: Button? = null
    private var processingShown = false

    // تنظیمات فیلم
    private var videoFx: VideoFx = VideoFxLibrary.all[0]
    private var brightness = 0
    private var contrast = 100
    private var saturation = 100
    private var rotate = 0
    private var flipH = false
    private var flipV = false
    private var speed = 1.0
    private var trimStart = 0.0
    private var trimEnd = 0.0
    private var fadeIn = false
    private var fadeOut = false
    private var removeOriginalAudio = false
    private var musicPath: String? = null
    private var musicName = ""
    private var musicVolume = 60
    private var origVolume = 100
    private var musicFadeOut = true
    private var watermarkPath: String? = null
    private var wmPosition = 8
    private var wmScale = 18
    private var wmOpacity = 85
    private var qualityIndex = 1
    private var resolutionIndex = 0
    private var fpsIndex = 0

    // ---------- نماها ----------
    private lateinit var adapter: SubtitleLineAdapter
    private lateinit var videoPreview: VideoView
    private lateinit var previewFrame: FrameLayout
    private lateinit var previewSubtitle: TextView
    private lateinit var timeline: SeekBar
    private lateinit var timeText: TextView
    private lateinit var playButton: Button
    private lateinit var root: LinearLayout
    private lateinit var videoInfoText: TextView
    private lateinit var fontText: TextView
    private lateinit var fxText: TextView
    private lateinit var musicText: TextView
    private lateinit var wmText: TextView
    private lateinit var transformText: TextView
    private lateinit var linesCountText: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var statusText: TextView
    private lateinit var cancelButton: Button
    private lateinit var startButton: Button
    private lateinit var backgroundButton: Button

    // ---------- انتخابگرها ----------
    private val pickVideo = registerForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty()) loadVideos(uris)
    }
    // «text/*» فایل‌های .srt را در بسیاری از گوشی‌ها نشان نمی‌داد (نوعشان application/x-subrip یا octet-stream است)؛
    // پس همهٔ فایل‌ها نمایش داده می‌شود و خودِ پارسر اعتبار فایل را می‌سنجد.
    private val pickSrt = registerForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(::importSrt) }
    private val pickAuto = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == RESULT_OK) {
            r.data?.getStringExtra(com.example.persianfontkeyboard.mediatext.MediaToTextActivity.RESULT_SRT)?.let(::applyAutoSrt)
        }
    }
    private val pickMusic = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) copyToCache(uri, "music")?.let { f -> setMusic(f.absolutePath, displayNameOf(uri)) }
    }
    private val pickWatermark = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) copyToCache(uri, "wm")?.let { f -> setWatermark(f.absolutePath) }
    }
    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private val ticker = object : Runnable {
        override fun run() {
            try {
                if (videoPreview.isPlaying) {
                    val pos = videoPreview.currentPosition
                    timeline.progress = pos
                    updatePreviewSubtitle(pos / 1000.0)
                    timeText.text = fmt(pos / 1000.0)
                }
            } catch (_: Exception) {
            }
            handler.postDelayed(this, 100)
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            when (i?.action) {
                SubtitleProcessingService.ACTION_PROGRESS -> {
                    val total = i.getIntExtra("total", 1)
                    val percent = i.getIntExtra("percent", 0)
                    progressBar.progress = percent
                    val prefix = if (total > 1) AppLang.t("فیلم ${TehranTime.faDigits(i.getIntExtra("index", 1).toString())} از ${TehranTime.faDigits(total.toString())} — ", "Video ${TehranTime.faDigits(i.getIntExtra("index", 1).toString())} of ${TehranTime.faDigits(total.toString())} — ") else ""
                    statusText.text = prefix + AppLang.t("در حال پردازش… ${TehranTime.faDigits(percent.toString())}٪", "Processing… ${TehranTime.faDigits(percent.toString())}%")
                }
                SubtitleProcessingService.ACTION_FINISHED -> {
                    setProcessingUiState(false)
                    val total = i.getIntExtra("total", 1)
                    val ok = i.getIntExtra("okCount", 0)
                    val faTot = TehranTime.faDigits(total.toString())
                    val faOk = TehranTime.faDigits(ok.toString())
                    when {
                        i.getBooleanExtra("success", false) -> {
                            AlertDialog.Builder(this@SubtitleBurnActivity)
                                .setTitle(AppLang.t("پردازش تمام شد", "Processing finished"))
                                .setMessage(if (total > 1) AppLang.t("$faOk فیلم از $faTot ساخته شد و در «فیلم‌های ساخته شده» ذخیره شد.", "$faOk of $faTot videos were made and saved in “Videos created”.") else AppLang.t("فیلم ساخته شد و در «فیلم‌های ساخته شده» ذخیره شد.", "The video was made and saved in “Videos created”."))
                                .setPositiveButton(AppLang.t("دیدن فیلم‌های ساخته‌شده", "View created videos")) { _, _ -> startActivity(Intent(this@SubtitleBurnActivity, SubtitleLibraryActivity::class.java)) }
                                .setNegativeButton(AppLang.t("بستن", "Close"), null)
                                .showStyled()
                        }
                        i.getBooleanExtra("cancelled", false) -> toast(if (ok > 0) AppLang.t("پردازش لغو شد؛ $faOk فیلم از $faTot ساخته شده بود", "Processing was canceled; $faOk of $faTot videos had been made") else AppLang.t("پردازش لغو شد", "Processing was canceled"))
                        else -> {
                            val err = i.getStringExtra("error").orEmpty()
                            AlertDialog.Builder(this@SubtitleBurnActivity)
                                .setTitle(AppLang.t("پردازش کامل نشد", "Processing didn't complete"))
                                .setMessage((if (total > 1) AppLang.t("$faOk فیلم از $faTot ساخته شد.\n\n", "$faOk of $faTot videos were made.\n\n") else "") + AppLang.t("یکی از تنظیمات یا فرمت فیلم قابل پردازش نبود. تنظیمات را ساده‌تر کنید (مثلاً بدون موسیقی/لوگو) و دوباره امتحان کنید.", "One of the settings or the video format couldn't be processed. Simplify the settings (for example without music/logo) and try again.") + (if (err.isNotBlank()) AppLang.t("\n\nجزئیات فنی:\n$err", "\n\nTechnical details:\n$err") else ""))
                                .setPositiveButton(AppLang.t("باشه", "OK"), null)
                                .showStyled()
                        }
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------------------------
    // ساخت صفحه
    // ---------------------------------------------------------------------------------

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        // آخرین استایل ذخیره‌شده، پیش از ساخت صفحه برمی‌گردد تا انتخابگرها با آن شروع شوند
        try { SubtitleDraftStore.loadStyle(this)?.let { style = it } } catch (_: Exception) {}
        buildUi()
        ContextCompat.registerReceiver(
            this, receiver,
            IntentFilter().apply {
                addAction(SubtitleProcessingService.ACTION_PROGRESS)
                addAction(SubtitleProcessingService.ACTION_FINISHED)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        prepareSelectedFontForFfmpegAsync() // خواندن/رمزگشایی فونت روی نخ اصلی صفحه را چند ثانیه قفل می‌کرد
        handler.post(ticker)
        restoreDraftLines()
        handleAutoSrtIntent(intent)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    // چیدمان پویای عمودی/افقی (صفحه با چرخش دوباره ساخته نمی‌شود؛ view‌ها جابه‌جا می‌شوند)
    private var splitController: LandscapeSplitController? = null

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        splitController?.sync(newConfig)
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun attrColor(attr: Int, fallback: Int): Int {
        val tv = TypedValue()
        return if (theme.resolveAttribute(attr, tv, true)) tv.data else fallback
    }

    private fun textColorAttr() = attrColor(R.attr.appText, Color.BLACK)
    private fun secondaryAttr() = attrColor(R.attr.appSecondaryText, Color.GRAY)

    private fun card(title: String): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(attrColor(R.attr.appSurface, Color.LTGRAY))
            }
        }
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.setMargins(dp(10), dp(6), dp(10), dp(6))
        root.addView(box, lp)
        box.addView(TextView(this).apply {
            text = title
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textColorAttr())
            setPadding(0, 0, 0, dp(6))
        })
        return box
    }

    private fun label(parent: LinearLayout, text: String, size: Float = 13f): TextView {
        val tv = TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(textColorAttr())
            setPadding(0, dp(3), 0, dp(3))
        }
        parent.addView(tv)
        return tv
    }

    private fun button(parent: LinearLayout, text: String, onClick: () -> Unit): Button {
        val b = Button(this).apply {
            this.text = text
            textSize = 13f
            setOnClickListener { onClick() }
        }
        parent.addView(b, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return b
    }

    private fun rowOf(parent: LinearLayout): LinearLayout {
        val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        parent.addView(r, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return r
    }

    private fun smallButton(row: LinearLayout, text: String, onClick: () -> Unit): Button {
        val b = Button(this).apply {
            this.text = text
            textSize = 12f
            minWidth = 0
            minimumWidth = 0
            setOnClickListener { onClick() }
        }
        row.addView(b, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return b
    }

    private fun spinner(parent: LinearLayout, items: List<String>, selected: Int, onSelect: (Int) -> Unit): Spinner {
        val s = Spinner(this)
        s.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, items)
        s.setSelection(selected.coerceIn(0, max(0, items.size - 1)))
        s.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: AdapterView<*>?) {}
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) { onSelect(position) }
        }
        parent.addView(s)
        return s
    }

    private fun buildUi() {
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(attrColor(R.attr.appBackground, Color.WHITE))
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setBackgroundColor(attrColor(R.attr.appToolbar, Color.DKGRAY))
        }
        bar.addView(ImageButton(this).apply {
            setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
            setBackgroundColor(Color.TRANSPARENT)
            contentDescription = AppLang.t("بازگشت", "Back")
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(dp(40), dp(40)))
        bar.addView(TextView(this).apply {
            text = AppLang.t("استودیوی ساخت فیلم و زیرنویس", "Video and subtitle studio")
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(attrColor(R.attr.appToolbarText, Color.WHITE))
            setPadding(dp(8), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(Button(this).apply {
            text = AppLang.t("فیلم‌های ساخته‌شده", "Videos created")
            textSize = 11f
            setOnClickListener { startActivity(Intent(this@SubtitleBurnActivity, SubtitleLibraryActivity::class.java)) }
        })
        outer.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // پیش‌نمایش (ثابت بالای صفحه)
        previewFrame = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        videoPreview = VideoView(this)
        previewFrame.addView(videoPreview, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER))
        previewSubtitle = TextView(this).apply {
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            textDirection = AppLang.textDirection
        }
        previewFrame.addView(previewSubtitle, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
        outer.addView(previewFrame, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(215)))

        val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(8), 0, dp(8), 0) }
        playButton = Button(this).apply {
            text = AppLang.t("پخش / مکث", "Play / Pause")
            textSize = 12f
            setOnClickListener { try { if (videoPreview.isPlaying) videoPreview.pause() else videoPreview.start() } catch (_: Exception) {} }
        }
        controls.addView(playButton)
        timeText = TextView(this).apply { text = AppLang.t("۰:۰۰", "0:00"); setTextColor(textColorAttr()); setPadding(dp(8), 0, dp(8), 0) }
        controls.addView(timeText)
        timeline = SeekBar(this)
        controls.addView(timeline, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        outer.addView(controls, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val scroll = ScrollView(this)
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(4), 0, dp(28)) }
        scroll.addView(root)
        outer.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        // حالت افقی: پیش‌نمایش + نوار پخش در یک سمت، فهرست تنظیمات در سمت دیگر (قبلاً پیش‌نمایش
        // ثابت ۲۱۵dp تقریباً همهٔ ارتفاع صفحهٔ افقی را می‌گرفت و تنظیمات دیده نمی‌شد)
        splitController = LandscapeSplitController(
            root = outer,
            main = previewFrame,
            side = listOf(scroll),
            fraction = 0.5f,
            mainExtras = listOf(controls),
            sideScrolls = false
        ).also { it.sync() }
        setContentView(outer)
        MainMenuApply.attach(this, MenuTarget.SUBTITLE_CREATE)
        MainMenuApply.skip(previewSubtitle) // پیش‌نمایش باید استایل واقعی زیرنویس را نشان دهد

        configurePreview()
        buildLiveMovieCard()
        buildTvRadioCard()
        buildTranslateDubCard()
        buildMediaToTextCard()
        buildMediaCard()
        buildSubtitleCard()
        buildLookCard()
        buildVideoCard()
        buildAudioCard()
        buildOverlayCard()
        buildOutputCard()
    }

    /** «پخش زنده فیلم»: استریم، دانلود با توقف/ادامه و تماشای همزمان، پلیر پیشرفته. */
    private fun buildLiveMovieCard() {
        val c = card(AppLang.t("پخش زنده فیلم", "Live movie player"))
        label(c, AppLang.t("لینک مستقیم یا فیلم گوشی را پخش زنده کنید، یا دانلود و همزمان تماشا کنید.", "Play a direct link or a phone movie live, or download it and watch meanwhile."), 12f).setTextColor(secondaryAttr())
        button(c, AppLang.t("🎬 پخش زنده فیلم", "🎬 Live movie player")) {
            startActivity(Intent(this, LiveMovieActivity::class.java))
        }
    }

    /** ورودی «پخش زنده شبکه‌های تلویزیونی و رادیویی» (فهرست کانال‌های IPTV)؛ زیر «پخش زنده فیلم». */
    private fun buildTvRadioCard() {
        val c = card(AppLang.t("پخش زنده شبکه‌های تلویزیونی و رادیویی", "Live TV and radio channels"))
        label(
            c,
            AppLang.t(
                "فهرست شبکه‌های تلویزیونی (ایرانی و خارجی) را باز کنید و زنده ببینید، با ترجمه و دوبلهٔ زنده برای کانال‌های HLS. لینک‌های منقضی‌شده از داخل برنامه به‌روز می‌شوند.",
                "Open a list of TV channels (Persian and foreign) and watch live, with live translation and dubbing for HLS channels. Expired links can be refreshed from inside the app."
            ), 12f
        ).setTextColor(secondaryAttr())
        tvRadioButton = button(c, "") { TvRadioModule.open(this) }
        button(c, AppLang.t("⚙ دانلود و مدیریت این بخش", "⚙ Download and manage this part")) {
            startActivity(Intent(this, com.example.persianfontkeyboard.tvradio.TvRadioManagerActivity::class.java))
        }
        refreshTvRadioButton()
    }

    private var tvRadioButton: Button? = null

    private fun refreshTvRadioButton() {
        tvRadioButton?.text = if (TvRadioModule.isReady()) AppLang.t("📡 پخش زنده شبکه‌های تلویزیونی و رادیویی", "📡 Live TV and radio channels")
        else AppLang.t("🔒 قفل است — برای استفاده دانلود کنید", "🔒 Locked — download to use")
    }

    /** «تنظیمات ترجمه و دوبله»: مشترک برای پخش زنده فیلم، شبکه‌های تلویزیونی و رادیویی و تبدیل چندرسانه به متن. */
    private fun buildTranslateDubCard() {
        val c = card(AppLang.t("تنظیمات ترجمه و دوبله", "Translation and dubbing settings"))
        label(
            c,
            AppLang.t(
                "زبان و ظاهر زیرنویس زنده، دوبله، موتورهای گفتار و ترجمه، و کارهای بعد از ضبط؛ مشترک برای پخش زنده فیلم، شبکه‌های تلویزیونی و رادیویی و تبدیل چندرسانه به متن. داخل پلیر هم از منوی «🌐 تنظیمات ترجمه و دوبله» در دسترس است.",
                "Live subtitle language and look, dubbing, speech and translation engines, and what happens after a recording; shared by the live movie player, TV and radio channels and media-to-text. Also available in the player from the “🌐 Translation and dubbing settings” menu."
            ), 12f
        ).setTextColor(secondaryAttr())
        button(c, AppLang.t("🌐 تنظیمات ترجمه و دوبله", "🌐 Translation and dubbing settings")) {
            startActivity(Intent(this, com.example.persianfontkeyboard.translate.TranslateDubSettingsActivity::class.java))
        }
    }

    /** «تبدیل چندرسانه به متن و برعکس + ترجمه»: فیلم/صدا/موسیقی ← متن یا زیرنویس، و متن ← صدا. */
    private fun buildMediaToTextCard() {
        val c = card(AppLang.t("تبدیل چندرسانه به متن و برعکس + ترجمه", "Media ↔ text + translation"))
        label(c, AppLang.t("فیلم، صدا یا موسیقی را مستقیم (بدون تماشا) به متن یا زیرنویس تبدیل کنید (TXT، SRT، PDF …)، ترجمه کنید، یا متن را به فایل صوتی تبدیل کنید.", "Convert a video, voice or music file straight to text or subtitles (TXT, SRT, PDF …), translate it, or turn text into an audio file."), 12f).setTextColor(secondaryAttr())
        button(c, AppLang.t("🎞 تبدیل چندرسانه به متن و برعکس", "🎞 Media ↔ text")) {
            startActivity(Intent(this, com.example.persianfontkeyboard.mediatext.MediaToTextActivity::class.java))
        }
    }

    private fun buildMediaCard() {
        val c = card(AppLang.t("۱) فیلم‌ها", "1) Videos"))
        videoInfoText = label(c, AppLang.t("هنوز فیلمی انتخاب نشده است", "No video has been chosen yet"), 13f)
        videoInfoText.setOnClickListener { showVideoListDialog() }
        val r = rowOf(c)
        smallButton(r, AppLang.t("انتخاب فیلم (یک یا چند)", "Choose video (one or more)")) { pickVideo.launch("video/*") }
        smallButton(r, AppLang.t("ترتیب و پیش‌نمایش", "Order and preview")) { showVideoListDialog() }
        smallButton(r, AppLang.t("از دانلودشده‌ها", "From downloaded")) { pickDownloadedMovie() }
        label(c, AppLang.t("اگر چند فیلم انتخاب کنی، با همین تنظیمات به‌صورت صف و یکی‌یکی ساخته می‌شوند.", "If you choose several videos, they're made one by one in a queue with these same settings."), 11f).setTextColor(secondaryAttr())
    }

    /** فیلم‌های دانلودشدهٔ «پخش زنده فیلم» را برای زیرنویس‌گذاری برمی‌دارد. */
    private fun pickDownloadedMovie() {
        val list = try { MovieStore.list(this) } catch (_: Exception) { emptyList() }
        if (list.isEmpty()) {
            toast(AppLang.t("هنوز فیلمی دانلود نشده است", "No movie has been downloaded yet"))
            return
        }
        val chosen = BooleanArray(list.size)
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("فیلم‌های دانلودشده", "Downloaded movies"))
            .setMultiChoiceItems(list.map { it.nameWithoutExtension }.toTypedArray(), chosen) { _, i, on -> chosen[i] = on }
            .setPositiveButton(AppLang.t("انتخاب", "Choose")) { _, _ ->
                val uris = list.filterIndexed { i, _ -> chosen[i] }.map { FileProvider.getUriForFile(this, "$packageName.fileprovider", it) }
                if (uris.isNotEmpty()) loadVideos(uris)
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun buildSubtitleCard() {
        val c = card(AppLang.t("۲) زیرنویس", "2) Subtitles"))
        linesCountText = label(c, AppLang.t("هنوز خطی نیست", "There is no line yet"), 12f)
        linesCountText.setTextColor(secondaryAttr())
        val r1 = rowOf(c)
        smallButton(r1, AppLang.t("افزودن خط", "Add a line")) { showLineDialog(null) }
        smallButton(r1, AppLang.t("استخراج خودکار (تبدیل رسانه به متن)", "Auto-extract (Media → text)")) {
            val vp = videos.getOrNull(previewIndex)?.path
            if (vp == null) toast(AppLang.t("ابتدا یک فیلم انتخاب کن", "First choose a video"))
            else pickAuto.launch(
                // استخراج خودکار به «تبدیل چندرسانه به متن» منتقل و ادغام شد (موتورهای STT یکپارچه + ترجمه)
                Intent(this, com.example.persianfontkeyboard.mediatext.MediaToTextActivity::class.java)
                    .putExtra(com.example.persianfontkeyboard.mediatext.MediaToTextActivity.EXTRA_PATH, vp)
                    .putExtra(com.example.persianfontkeyboard.mediatext.MediaToTextActivity.EXTRA_NAME, java.io.File(vp).name)
                    .putExtra(com.example.persianfontkeyboard.mediatext.MediaToTextActivity.EXTRA_RETURN_SRT, true)
            )
        }
        val r2 = rowOf(c)
        smallButton(r2, AppLang.t("ورود SRT", "Import SRT")) { pickSrt.launch(arrayOf("*/*")) }
        smallButton(r2, AppLang.t("خروجی SRT", "Export SRT")) { exportSrt() }
        smallButton(r2, AppLang.t("پاک‌کردن همه", "Clear all")) { confirmClearLines() }
        val r3 = rowOf(c)
        undoButton = smallButton(r3, AppLang.t("واگرد", "Undo")) { undoLast() }.also { it.isEnabled = false }
        smallButton(r3, AppLang.t("جابه‌جایی زمان", "Shift time")) { showShiftDialog() }
        smallButton(r3, AppLang.t("جستجو و جایگزینی", "Find and replace")) { showReplaceDialog() }
        val list = RecyclerView(this)
        adapter = SubtitleLineAdapter({ currentAppTypeface() }, { i -> showLineDialog(i) }, { i ->
            if (i in subtitleLines.indices) {
                pushUndo()
                subtitleLines.removeAt(i)
                refreshLines()
            }
        })
        list.layoutManager = LinearLayoutManager(this)
        list.adapter = adapter
        list.isNestedScrollingEnabled = false
        c.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private fun buildLookCard() {
        val c = card(AppLang.t("۳) ظاهر زیرنویس", "3) Subtitle look"))
        fontText = label(c, AppLang.t("فونت: —", "Font: —"), 13f)
        val r = rowOf(c)
        smallButton(r, AppLang.t("انتخاب فونت", "Choose font")) {
            FontManager.showFontPickerDialog(this) {
                selectedFontFile = it
                prepareSelectedFontForFfmpeg()
                adapter.notifyDataSetChanged()
            }
        }
        smallButton(r, AppLang.t("استایل کامل", "Full style")) { showStyleDialog() }
        label(c, AppLang.t("افکت ورود زیرنویس", "Subtitle entry effect"))
        // فهرست افکت‌ها از فهرست مرکزی ([TextEffectCatalog]) می‌آید: هر افکتی که اضافه یا کم شود خودکار اینجا هم اعمال می‌شود
        TextEffectCatalog.sync(this)
        val effects = TextEffectCatalog.allWithNone()
        spinner(c, effects.map { TextEffectCatalog.label(this, it) }, effects.indexOf(style.effect).coerceAtLeast(0)) { pos ->
            style.effect = effects[pos]
            lastCueIndex = -1
            updatePreviewSubtitle(currentPreviewSec())
        }
        val r2 = rowOf(c)
        smallButton(r2, AppLang.t("ذخیرهٔ این استایل", "Save this style")) { promptSavePreset() }
        smallButton(r2, AppLang.t("پریست‌های من", "My presets")) {
            showPresetsDialog { p ->
                p.applyTo(style)
                lastCueIndex = -1
                applyPreviewStyle()
                updatePreviewSubtitle(currentPreviewSec())
                toast(AppLang.t("پریست «${p.name}» اعمال شد", "Preset “${p.name}” applied"))
            }
        }
        // اگر کاربر در «تنظیمات منو اصلی» این بخش را تیک زده باشد، ظاهر منو روی این کارت هم می‌نشیند
        MainMenuApply.attachView(c, MenuTarget.SUBTITLE_LOOK)
    }

    private fun buildVideoCard() {
        val c = card(AppLang.t("۴) تصویر و ویرایش فیلم", "4) Image and video editing"))
        fxText = label(c, AppLang.t("افکت رنگ: بدون افکت", "Color effect: none"), 13f)
        button(c, AppLang.t("انتخاب افکت رنگ و تصویر (۳۷ حالت)", "Choose color and image effect (37 modes)")) { showVideoFxDialog() }
        button(c, AppLang.t("روشنایی، کنتراست و اشباع رنگ", "Brightness, contrast and saturation")) { showAdjustDialog() }
        transformText = label(c, "", 12f)
        transformText.setTextColor(secondaryAttr())
        button(c, AppLang.t("چرخش و آینه", "Rotate and mirror")) { showTransformDialog() }
        button(c, AppLang.t("برش ابتدا/انتها، سرعت و محو", "Trim start/end, speed and fade")) { showTrimSpeedDialog() }
        refreshVideoSummary()
    }

    private fun buildAudioCard() {
        val c = card(AppLang.t("۵) صدا و موسیقی", "5) Sound and music"))
        musicText = label(c, AppLang.t("موسیقی پس‌زمینه: ندارد", "Background music: none"), 13f)
        button(c, AppLang.t("انتخاب موسیقی (از استودیوی موسیقی یا گوشی)", "Choose music (from the music studio or the phone)")) { showMusicSourceDialog() }
        button(c, AppLang.t("بلندی صدای موسیقی و صدای اصلی", "Volume of the music and the original sound")) { showVolumeDialog() }
        val removeBtn = button(c, AppLang.t("حذف صدای اصلی فیلم: خاموش", "Remove the video's original sound: off")) { }
        removeBtn.setOnClickListener {
            removeOriginalAudio = !removeOriginalAudio
            removeBtn.text = if (removeOriginalAudio) AppLang.t("✓ صدای اصلی فیلم حذف می‌شود", "✓ The video's original sound is removed") else AppLang.t("حذف صدای اصلی فیلم: خاموش", "Remove the video's original sound: off")
        }
        button(c, AppLang.t("حذف موسیقی انتخاب‌شده", "Remove the chosen music")) { setMusic(null, "") }
    }

    private fun buildOverlayCard() {
        val c = card(AppLang.t("۶) لوگو / واترمارک", "6) Logo / watermark"))
        wmText = label(c, AppLang.t("لوگو: ندارد", "Logo: none"), 13f)
        button(c, AppLang.t("انتخاب تصویر لوگو", "Choose logo image")) { showWatermarkSourceDialog() }
        button(c, AppLang.t("مکان، اندازه و شفافیت لوگو", "Logo position, size and opacity")) { showWatermarkDialog() }
        button(c, AppLang.t("حذف لوگو", "Remove logo")) { setWatermark(null) }
    }

    private fun buildOutputCard() {
        val c = card(AppLang.t("۷) خروجی", "7) Output"))
        label(c, AppLang.t("کیفیت و حجم", "Quality and size"))
        spinner(c, listOf(AppLang.t("بالا (حجم زیاد)", "High (large size)"), AppLang.t("معمولی", "Normal"), AppLang.t("کم‌حجم", "Small size")), qualityIndex) { qualityIndex = it }
        label(c, AppLang.t("اندازهٔ فیلم (فقط کوچک می‌شود، هرگز بزرگ نمی‌شود)", "Video size (it only shrinks, never enlarges)"))
        spinner(c, listOf(AppLang.t("اندازهٔ اصلی", "Original size"), AppLang.t("۴۸۰p", "480p"), AppLang.t("۷۲۰p", "720p"), AppLang.t("۱۰۸۰p", "1080p")), resolutionIndex) { resolutionIndex = it }
        label(c, AppLang.t("فریم‌ریت", "Frame rate"))
        spinner(c, listOf(AppLang.t("مثل فیلم اصلی", "Same as the original video"), AppLang.t("۲۴", "24"), AppLang.t("۲۵", "25"), AppLang.t("۳۰", "30"), AppLang.t("۶۰", "60")), fpsIndex) { fpsIndex = it }
        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; visibility = View.GONE }
        c.addView(progressBar)
        statusText = label(c, "", 13f)
        statusText.visibility = View.GONE
        startButton = button(c, AppLang.t("ساخت فیلم (همین‌جا)", "Make the video (here)")) { startBurning(false) }
        backgroundButton = button(c, AppLang.t("ساخت در پس‌زمینه (می‌توانی از صفحه بیرون بروی)", "Make in the background (you can leave the page)")) { startBurning(true) }
        cancelButton = button(c, AppLang.t("لغو پردازش", "Cancel processing")) {
            startService(Intent(this, SubtitleProcessingService::class.java).setAction(SubtitleProcessingService.ACTION_CANCEL))
        }
        cancelButton.visibility = View.GONE
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun fmt(sec: Double): String {
        val s = max(0.0, sec)
        return TehranTime.faDigits(String.format(Locale.US, "%d:%02d", (s / 60).toInt(), (s % 60).toInt()))
    }

    private fun fixDigits(s: String): String {
        val sb = StringBuilder()
        for (ch in s.trim()) {
            sb.append(
                when (ch) {
                    in '۰'..'۹' -> '0' + (ch - '۰')
                    in '٠'..'٩' -> '0' + (ch - '٠')
                    '٫', '،' -> '.'
                    else -> ch
                }
            )
        }
        return sb.toString().trim()
    }

    // ---------------------------------------------------------------------------------
    // پیش‌نمایش
    // ---------------------------------------------------------------------------------

    private fun configurePreview() {
        videoPreview.setOnPreparedListener { mp ->
            timeline.max = mp.duration.coerceAtLeast(1)
            updatePreviewTypeface()
            applyPreviewStyle()
        }
        videoPreview.setOnCompletionListener {
            timeline.progress = timeline.max
            updatePreviewSubtitle(videos.getOrNull(previewIndex)?.duration ?: 0.0)
        }
        timeline.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
                if (fromUser) {
                    videoPreview.seekTo(p)
                    updatePreviewSubtitle(p / 1000.0)
                    timeText.text = fmt(p / 1000.0)
                }
            }
            override fun onStartTrackingTouch(s: SeekBar) {}
            override fun onStopTrackingTouch(s: SeekBar) {}
        })
        updatePreviewTypeface()
        applyPreviewPosition()
        // اندازهٔ متن و حاشیهٔ زیرنویس پیش‌نمایش از اندازهٔ «فعلی» قاب محاسبه می‌شود؛ با چرخش
        // (و تغییر اندازهٔ قاب) باید دوباره حساب شود وگرنه زیرنویس بزرگ/کوچک و بی‌کیفیت دیده می‌شود.
        previewFrame.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, orr, ob ->
            if ((r - l) != (orr - ol) || (b - t) != (ob - ot)) {
                applyPreviewStyle()
                applyPreviewPosition()
            }
        }
    }

    private fun currentPreviewSec(): Double = try { videoPreview.currentPosition / 1000.0 } catch (_: Exception) { 0.0 }

    private fun updatePreviewTypeface() { previewSubtitle.typeface = currentAppTypeface() }

    private fun currentAppTypeface(): Typeface = try {
        FontManager.getSelectedDesignFontFile(this)?.let { FontManager.createTypeface(this, it) } ?: Typeface.DEFAULT
    } catch (_: Exception) {
        Typeface.DEFAULT
    }

    private fun updatePreviewSubtitle(sec: Double) {
        val idx = subtitleLines.indexOfFirst { sec >= it.startSeconds && sec <= it.endSeconds }
        if (idx < 0) {
            previewSubtitle.text = ""
            lastCueIndex = -1
            return
        }
        val cue = subtitleLines[idx]
        val first: CharSequence = when (style.effect) {
            SubtitleEffect.WORD_BY_WORD -> AssSubtitleBuilder.wordsVisibleAt(cue, sec).joinToString(" ")
            SubtitleEffect.KARAOKE -> {
                val words = AssSubtitleBuilder.wordsOf(cue.text)
                val done = AssSubtitleBuilder.karaokeWordsDone(cue, sec)
                val sp = SpannableStringBuilder(words.joinToString(" "))
                var pos = 0
                val dim = Color.argb(150, Color.red(style.textColor), Color.green(style.textColor), Color.blue(style.textColor))
                words.forEachIndexed { i, w ->
                    val color = if (i < done) style.textColor else dim
                    sp.setSpan(ForegroundColorSpan(color), pos, pos + w.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                    pos += w.length + 1
                }
                sp
            }
            else -> cue.text
        }
        previewSubtitle.text = withSecondLine(first, cue.text)
        applyPreviewPosition()
        applyPreviewStyle()
        if (idx != lastCueIndex) {
            lastCueIndex = idx
            playPreviewEffect()
        }
    }

    /** زیرنویس دوزبانه در پیش‌نمایش: خط دوم با فونت پایه (برای نشانه‌های دبیرهٔ باستانی) زیر خط اول می‌آید. */
    private fun withSecondLine(first: CharSequence, fullText: String): CharSequence {
        val sc = style.secondScript ?: return first
        val conv = try { ScriptConverter.convert(fullText, sc) } catch (_: Exception) { "" }.trim()
        if (conv.isEmpty()) return first
        return SpannableStringBuilder(first).append("\n").append(AncientGlyphs.style(this, conv) { false })
    }

    private fun applyPreviewStyle() {
        val item = videos.getOrNull(previewIndex)
        val vw = (item?.width ?: 16).coerceAtLeast(1)
        val vh = (item?.height ?: 9).coerceAtLeast(1)
        val fw = previewFrame.width.toFloat().coerceAtLeast(1f)
        val fh = previewFrame.height.toFloat().coerceAtLeast(1f)
        val fit = min(fw / vw, fh / vh)
        val shortPx = min(vw, vh) * fit
        val scale = shortPx / 720f
        previewSubtitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, (style.fontSizeSp * 2.4f * scale).coerceAtLeast(8f))
        previewSubtitle.setTypeface(currentAppTypeface(), if (style.bold) Typeface.BOLD else Typeface.NORMAL)
        if (previewColorAnim?.isRunning != true) previewSubtitle.setTextColor(style.textColor)
        if (style.boxEnabled) {
            previewSubtitle.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
            previewSubtitle.background = GradientDrawable().apply { setColor(style.boxColor); cornerRadius = 4f * scale * 2 }
            val pad = (6 * scale * 1.5f).toInt()
            previewSubtitle.setPadding(pad, pad / 2, pad, pad / 2)
        } else {
            previewSubtitle.background = null
            previewSubtitle.setPadding(0, 0, 0, 0)
            val glow = max(1f, style.outlineSize * scale * 1.5f)
            previewSubtitle.setShadowLayer(glow, style.shadowSize * scale, style.shadowSize * scale, style.outlineColor)
        }
    }

    private fun applyPreviewPosition() {
        val p = previewSubtitle.layoutParams as? FrameLayout.LayoutParams ?: return
        p.gravity = when (style.position) {
            SubtitlePosition.TOP_LEFT -> Gravity.TOP or Gravity.START
            SubtitlePosition.TOP_CENTER -> Gravity.TOP or Gravity.CENTER_HORIZONTAL
            SubtitlePosition.TOP_RIGHT -> Gravity.TOP or Gravity.END
            SubtitlePosition.MIDDLE_LEFT -> Gravity.CENTER_VERTICAL or Gravity.START
            SubtitlePosition.CENTER -> Gravity.CENTER
            SubtitlePosition.MIDDLE_RIGHT -> Gravity.CENTER_VERTICAL or Gravity.END
            SubtitlePosition.BOTTOM_LEFT -> Gravity.BOTTOM or Gravity.START
            SubtitlePosition.BOTTOM_CENTER -> Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            SubtitlePosition.BOTTOM_RIGHT -> Gravity.BOTTOM or Gravity.END
        }
        val side = dp(10)
        val vert = max(dp(6), (previewFrame.height * style.marginPercent / 100f).toInt())
        p.leftMargin = side; p.rightMargin = side; p.topMargin = vert; p.bottomMargin = vert
        previewSubtitle.layoutParams = p
    }

    private fun animSet(d: Long, vararg parts: Animation): Animation = AnimationSet(false).apply {
        parts.forEach { it.duration = d; addAnimation(it) }
        duration = d
    }

    private fun scaleAnim(from: Float, to: Float): ScaleAnimation =
        ScaleAnimation(from, to, from, to, Animation.RELATIVE_TO_SELF, .5f, Animation.RELATIVE_TO_SELF, .5f)

    /** اندازهٔ واقعی متن با فونت انتخابی (برای جای دقیق قطره‌های «چکیدن خون» روی حروف). */
    private fun measureForAss(): (String, Int) -> Double {
        // همان فونتی که روی فیلم نوشته می‌شود؛ اگر ساخته نشد، فونت برنامه
        val tf = try {
            selectedFontFile?.let { FontManager.createTypeface(this, it) } ?: currentAppTypeface()
        } catch (_: Exception) {
            currentAppTypeface()
        }
        return { text, px ->
            val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            p.typeface = tf
            p.textSize = px.toFloat()
            p.measureText(text).toDouble()
        }
    }

    private fun playPreviewEffect() {
        previewSubtitle.clearAnimation()
        previewColorAnim?.cancel()
        previewColorAnim = null
        previewSubtitle.setTextColor(style.textColor)
        if (style.effect == SubtitleEffect.RAINBOW) {
            previewColorAnim = android.animation.ValueAnimator.ofArgb(Color.YELLOW, Color.GREEN, Color.CYAN, Color.MAGENTA, style.textColor).apply {
                duration = 1250
                addUpdateListener { previewSubtitle.setTextColor(it.animatedValue as Int) }
                start()
            }
        } else {
            // افکت‌های رنگی تازه (خون، آتش، یخ، طلا، …) در پیش‌نمایش هم با رنگ خودشان دیده می‌شوند
            val colors: IntArray? = when (style.effect) {
                SubtitleEffect.BLOOD_DRIP -> intArrayOf(Color.rgb(200, 20, 20), Color.rgb(200, 20, 20))
                SubtitleEffect.FIRE -> intArrayOf(Color.rgb(255, 240, 0), Color.rgb(255, 165, 0), Color.rgb(255, 69, 0))
                SubtitleEffect.ICE_FROST -> intArrayOf(Color.rgb(200, 240, 255), Color.rgb(200, 240, 255))
                SubtitleEffect.GOLD_SHINE -> intArrayOf(Color.rgb(212, 175, 55), Color.rgb(255, 230, 127), Color.rgb(212, 175, 55), Color.rgb(255, 235, 140), Color.rgb(212, 175, 55))
                SubtitleEffect.ELECTRIC -> intArrayOf(Color.WHITE, Color.rgb(255, 224, 0), Color.WHITE)
                SubtitleEffect.NEON_FLICKER -> intArrayOf(Color.WHITE, Color.rgb(255, 40, 200), Color.WHITE)
                SubtitleEffect.HORROR_FLICKER -> intArrayOf(Color.rgb(192, 192, 192), Color.rgb(192, 192, 192))
                else -> null
            }
            if (colors != null) {
                previewColorAnim = android.animation.ValueAnimator.ofArgb(*colors).apply {
                    duration = 1100
                    addUpdateListener { previewSubtitle.setTextColor(it.animatedValue as Int) }
                    start()
                }
            }
        }
        val a: Animation? = when (style.effect) {
            SubtitleEffect.NONE, SubtitleEffect.RAINBOW, SubtitleEffect.WORD_BY_WORD, SubtitleEffect.KARAOKE -> null
            SubtitleEffect.FADE -> AlphaAnimation(0f, 1f).apply { duration = 320 }
            SubtitleEffect.ZOOM_IN, SubtitleEffect.POP -> scaleAnim(.65f, 1.1f).apply { duration = 300; interpolator = OvershootInterpolator() }
            SubtitleEffect.SLIDE_UP -> TranslateAnimation(0f, 0f, 70f, 0f).apply { duration = 350; interpolator = DecelerateInterpolator() }
            SubtitleEffect.SLIDE_DOWN -> TranslateAnimation(0f, 0f, -70f, 0f).apply { duration = 350; interpolator = DecelerateInterpolator() }
            SubtitleEffect.SLIDE_LEFT -> TranslateAnimation(100f, 0f, 0f, 0f).apply { duration = 350 }
            SubtitleEffect.SLIDE_RIGHT -> TranslateAnimation(-100f, 0f, 0f, 0f).apply { duration = 350 }
            SubtitleEffect.BOUNCE -> TranslateAnimation(0f, 0f, -35f, 0f).apply { duration = 450; interpolator = BounceInterpolator() }
            SubtitleEffect.ROTATE -> RotateAnimation(-12f, 0f, Animation.RELATIVE_TO_SELF, .5f, Animation.RELATIVE_TO_SELF, .5f).apply { duration = 350 }
            SubtitleEffect.SHAKE -> TranslateAnimation(-14f, 14f, 0f, 0f).apply { duration = 350; repeatCount = 1; repeatMode = Animation.REVERSE; interpolator = CycleInterpolator(3f) }
            SubtitleEffect.FLASH -> AlphaAnimation(.15f, 1f).apply { duration = 260; repeatCount = 1; repeatMode = Animation.REVERSE }
            SubtitleEffect.BLUR_IN -> AlphaAnimation(0f, 1f).apply { duration = 380; interpolator = DecelerateInterpolator() }
            SubtitleEffect.WAVE -> RotateAnimation(-8f, 8f, Animation.RELATIVE_TO_SELF, .5f, Animation.RELATIVE_TO_SELF, 0f).apply { duration = 600; repeatCount = 1; repeatMode = Animation.REVERSE }
            SubtitleEffect.ELASTIC -> scaleAnim(1.3f, 1f).apply { duration = 340; interpolator = OvershootInterpolator(4f) }
            SubtitleEffect.NEON_GLOW -> AlphaAnimation(.55f, 1f).apply { duration = 780; repeatCount = 1; repeatMode = Animation.REVERSE }
            SubtitleEffect.TYPEWRITER -> AlphaAnimation(0f, 1f).apply { duration = 600 }
            SubtitleEffect.ZOOM_OUT -> animSet(320, scaleAnim(2.2f, 1f), AlphaAnimation(0f, 1f))
            SubtitleEffect.SPIN_IN -> animSet(450, RotateAnimation(-360f, 0f, Animation.RELATIVE_TO_SELF, .5f, Animation.RELATIVE_TO_SELF, .5f), scaleAnim(.3f, 1f))
            SubtitleEffect.FLIP -> ScaleAnimation(1f, 1f, 0f, 1f, Animation.RELATIVE_TO_SELF, .5f, Animation.RELATIVE_TO_SELF, .5f).apply { duration = 350; interpolator = DecelerateInterpolator() }
            SubtitleEffect.WIPE_RIGHT -> ScaleAnimation(0f, 1f, 1f, 1f, Animation.RELATIVE_TO_SELF, 1f, Animation.RELATIVE_TO_SELF, .5f).apply { duration = 420 }
            SubtitleEffect.GLITCH -> animSet(240, TranslateAnimation(-12f, 12f, 0f, 0f).apply { interpolator = CycleInterpolator(4f) }, AlphaAnimation(.3f, 1f))
            SubtitleEffect.DROP_SHADOW -> animSet(350, scaleAnim(1.15f, 1f), AlphaAnimation(0f, 1f))
            SubtitleEffect.HEARTBEAT -> scaleAnim(1f, 1.12f).apply { duration = 200; repeatCount = 3; repeatMode = Animation.REVERSE }
            // ---------- افکت‌های حرفه‌ای تازه ----------
            SubtitleEffect.BLOOD_DRIP -> animSet(520, AlphaAnimation(0f, 1f), TranslateAnimation(0f, 0f, 0f, 6f).apply { repeatCount = 1; repeatMode = Animation.REVERSE })
            SubtitleEffect.FIRE -> animSet(420, AlphaAnimation(.4f, 1f), ScaleAnimation(1f, 1f, 1.12f, 1f, Animation.RELATIVE_TO_SELF, .5f, Animation.RELATIVE_TO_SELF, 1f))
            SubtitleEffect.ICE_FROST, SubtitleEffect.SMOKE_FADE -> animSet(420, AlphaAnimation(0f, 1f), scaleAnim(1.15f, 1f))
            SubtitleEffect.CINEMATIC_SPACING -> animSet(520, AlphaAnimation(0f, 1f), ScaleAnimation(1.45f, 1f, 1f, 1f, Animation.RELATIVE_TO_SELF, .5f, Animation.RELATIVE_TO_SELF, .5f))
            SubtitleEffect.GOLD_SHINE, SubtitleEffect.LIGHT_SWEEP -> AlphaAnimation(.55f, 1f).apply { duration = 700; repeatCount = 1; repeatMode = Animation.REVERSE }
            SubtitleEffect.RGB_SPLIT -> animSet(300, TranslateAnimation(-10f, 10f, 0f, 0f).apply { interpolator = CycleInterpolator(4f) }, AlphaAnimation(.5f, 1f))
            SubtitleEffect.ELECTRIC -> animSet(320, TranslateAnimation(-6f, 6f, 0f, 0f).apply { interpolator = CycleInterpolator(8f) }, AlphaAnimation(.3f, 1f).apply { repeatCount = 3; repeatMode = Animation.REVERSE })
            SubtitleEffect.NEON_FLICKER, SubtitleEffect.HORROR_FLICKER -> AlphaAnimation(.08f, 1f).apply { duration = 140; repeatCount = 5; repeatMode = Animation.REVERSE }
            SubtitleEffect.MELT -> animSet(500, AlphaAnimation(.1f, 1f), ScaleAnimation(.94f, 1f, 1.7f, 1f, Animation.RELATIVE_TO_SELF, .5f, Animation.RELATIVE_TO_SELF, 0f))
            SubtitleEffect.STAMP -> animSet(380, scaleAnim(2.6f, 1f).apply { interpolator = OvershootInterpolator(2f) }, AlphaAnimation(0f, 1f), RotateAnimation(-8f, 0f, Animation.RELATIVE_TO_SELF, .5f, Animation.RELATIVE_TO_SELF, .5f))
            // ---------- افکت‌های متحرک تازه (نسخهٔ دوم) ----------
            SubtitleEffect.SWING -> RotateAnimation(-14f, 0f, Animation.RELATIVE_TO_SELF, .5f, Animation.RELATIVE_TO_SELF, 0f).apply { duration = 700; interpolator = OvershootInterpolator(3f) }
            SubtitleEffect.JELLO -> ScaleAnimation(.6f, 1f, 1.4f, 1f, Animation.RELATIVE_TO_SELF, .5f, Animation.RELATIVE_TO_SELF, .5f).apply { duration = 500; interpolator = OvershootInterpolator(4f) }
            SubtitleEffect.BREATHE -> scaleAnim(1f, 1.07f).apply { duration = 600; repeatCount = 3; repeatMode = Animation.REVERSE }
            SubtitleEffect.WARP_SPEED -> animSet(320, TranslateAnimation(240f, 0f, 0f, 0f).apply { interpolator = DecelerateInterpolator(2f) }, AlphaAnimation(0f, 1f))
            SubtitleEffect.REVEAL_CENTER -> ScaleAnimation(0f, 1f, 1f, 1f, Animation.RELATIVE_TO_SELF, .5f, Animation.RELATIVE_TO_SELF, .5f).apply { duration = 450 }
            SubtitleEffect.OUTLINE_REVEAL -> animSet(600, AlphaAnimation(.2f, 1f), scaleAnim(1.1f, 1f))
            SubtitleEffect.TILT_3D -> animSet(500, ScaleAnimation(.6f, 1f, 1f, 1f, Animation.RELATIVE_TO_SELF, .5f, Animation.RELATIVE_TO_SELF, .5f), AlphaAnimation(0f, 1f), RotateAnimation(-7f, 0f, Animation.RELATIVE_TO_SELF, .5f, Animation.RELATIVE_TO_SELF, .5f))
            SubtitleEffect.SPARKLE -> AlphaAnimation(.5f, 1f).apply { duration = 160; repeatCount = 5; repeatMode = Animation.REVERSE }
            // جلوه‌های ثابت (سایه، درخشش، …) حرکت ندارند؛ افکتِ آیندهٔ بدون حرکت ویژه: ورود محو
            SubtitleEffect.STYLE_SHADOW, SubtitleEffect.STYLE_SOFT_SHADOW, SubtitleEffect.STYLE_GLOW, SubtitleEffect.STYLE_NEON,
            SubtitleEffect.STYLE_EMBOSS, SubtitleEffect.STYLE_SPACED, SubtitleEffect.STYLE_UNDERLINE -> null
            else -> AlphaAnimation(0f, 1f).apply { duration = 350 }
        }
        a?.let { previewSubtitle.startAnimation(it) }
    }

    // ---------------------------------------------------------------------------------
    // فونت
    // ---------------------------------------------------------------------------------

    /** فونت انتخاب‌شده را برای FFmpeg آماده می‌کند (کپی در پوشهٔ فونت‌های FFmpeg) و نام خانواده‌اش را می‌خواند. */
    /**
     * مثل [prepareSelectedFontForFfmpeg] ولی کار سنگین (خواندن و رمزگشایی فونت، نوشتن روی دیسک، خواندن نام خانواده)
     * در پس‌زمینه انجام می‌شود و فقط به‌روزرسانی صفحه روی نخ اصلی می‌آید. برای باز شدن سریع صفحه.
     * پیش از ساخت فیلم، نسخهٔ همگام دوباره صدا زده می‌شود، پس نتیجه همیشه آماده است.
     */
    private fun prepareSelectedFontForFfmpegAsync() {
        Thread {
            try {
                val f = selectedFontFile ?: FontManager.getSelectedDesignFontFile(this) ?: return@Thread
                val bytes = FontManager.readFontBytes(this, f)
                val dir = File(filesDir, "ffmpeg_fonts").apply { mkdirs() }
                val target = File(dir, f)
                if (!target.isFile || target.length() != bytes.size.toLong()) target.writeBytes(bytes)
                val family = FontNameReader.readFamilyName(bytes) ?: f.substringBeforeLast('.')
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    // اگر کاربر در این فاصله فونت دیگری برگزیده، نتیجهٔ قدیمی نادیده گرفته می‌شود
                    if (selectedFontFile != null && selectedFontFile != f) return@runOnUiThread
                    selectedFontFile = f
                    fontFamilyName = family
                    if (::fontText.isInitialized) fontText.text = AppLang.t("فونت: ${FontManager.displayName(f)}", "Font: ${FontManager.displayName(f)}")
                    updatePreviewTypeface()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) toast(AppLang.t("خطا در آماده‌سازی فونت: ${e.message}", "Error preparing the font: ${e.message}"))
                }
            }
        }.start()
    }

    private fun prepareSelectedFontForFfmpeg() {
        try {
            val f = selectedFontFile ?: FontManager.getSelectedDesignFontFile(this) ?: return
            selectedFontFile = f
            val bytes = FontManager.readFontBytes(this, f)
            val dir = File(filesDir, "ffmpeg_fonts").apply { mkdirs() }
            val target = File(dir, f)
            if (!target.isFile || target.length() != bytes.size.toLong()) target.writeBytes(bytes)
            fontFamilyName = FontNameReader.readFamilyName(bytes) ?: f.substringBeforeLast('.')
            if (::fontText.isInitialized) fontText.text = AppLang.t("فونت: ${FontManager.displayName(f)}", "Font: ${FontManager.displayName(f)}")
            updatePreviewTypeface()
        } catch (e: Exception) {
            toast(AppLang.t("خطا در آماده‌سازی فونت: ${e.message}", "Error preparing the font: ${e.message}"))
        }
    }

    /** فونت پایه را برای FFmpeg آماده می‌کند و نام خانواده‌اش را برمی‌گرداند؛ بدون خط دوم null. */
    private fun ancientFamilyIfNeeded(): String? {
        if (style.secondScript == null) return null
        return try {
            val b = FontManager.readFontBytes(this, AncientGlyphs.BASE_FONT)
            val dir = File(filesDir, "ffmpeg_fonts").apply { mkdirs() }
            File(dir, AncientGlyphs.BASE_FONT).writeBytes(b)
            FontNameReader.readFamilyName(b) ?: AncientGlyphs.BASE_FONT.substringBeforeLast('.')
        } catch (_: Exception) {
            null
        }
    }

    // ---------------------------------------------------------------------------------
    // انتخاب فیلم‌ها
    // ---------------------------------------------------------------------------------

    private fun displayNameOf(uri: Uri): String {
        try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val n = c.getString(0)
                    if (!n.isNullOrBlank()) return n
                }
            }
        } catch (_: Exception) {
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "file"
    }

    private fun copyToCache(uri: Uri, prefix: String): File? {
        return try {
            val dir = File(cacheDir, "studio_inputs").apply { mkdirs() }
            val ext = displayNameOf(uri).substringAfterLast('.', "").lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }.take(5)
            val f = File(dir, "${prefix}_${System.currentTimeMillis()}" + (if (ext.isNotEmpty()) ".$ext" else ""))
            contentResolver.openInputStream(uri)?.use { ins -> f.outputStream().use { ins.copyTo(it) } } ?: return null
            f
        } catch (_: Exception) {
            null
        }
    }

    private fun loadVideos(uris: List<Uri>) {
        toast(AppLang.t("در حال آماده‌سازی ${TehranTime.faDigits(uris.size.toString())} فیلم…", "Preparing ${TehranTime.faDigits(uris.size.toString())} videos…"))
        Thread {
            val found = mutableListOf<VideoItem>()
            var failed = 0
            var lastError = ""
            try {
                File(cacheDir, "input_videos").listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 6 * 3600 * 1000L }?.forEach { it.delete() }
            } catch (_: Exception) {
            }
            uris.forEachIndexed { i, u ->
                try {
                    val dir = File(cacheDir, "input_videos").apply { mkdirs() }
                    val f = File(dir, "input_${System.currentTimeMillis()}_$i.mp4")
                    contentResolver.openInputStream(u)!!.use { ins -> f.outputStream().use { out -> ins.copyTo(out) } }
                    val r = MediaMetadataRetriever()
                    try {
                        r.setDataSource(f.absolutePath)
                        val d = (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) / 1000.0
                        var w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 1280
                        var h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 720
                        val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                        if (rot == 90 || rot == 270) { val t = w; w = h; h = t }
                        val hasAudio = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
                        if (d <= 0.0) throw IllegalStateException(AppLang.t("فایل فیلم معتبر نیست", "The video file isn't valid"))
                        found.add(VideoItem(f.absolutePath, displayNameOf(u), d, w, h, hasAudio))
                    } finally {
                        try { r.release() } catch (_: Exception) {}
                    }
                } catch (e: Exception) {
                    failed++
                    lastError = e.message ?: ""
                }
            }
            handler.post {
                if (isFinishing || isDestroyed) return@post
                if (found.isEmpty()) {
                    pendingAutoBurn = false
                    toast(AppLang.t("بارگذاری فیلم ناموفق بود: $lastError", "Loading the video failed: $lastError"))
                } else {
                    videos.clear()
                    videos.addAll(found)
                    if (failed > 0) toast(AppLang.t("${TehranTime.faDigits(failed.toString())} فیلم بارگذاری نشد", "${TehranTime.faDigits(failed.toString())} videos couldn't be loaded"))
                    previewVideo(0)
                    if (pendingAutoBurn) {
                        pendingAutoBurn = false
                        if (subtitleLines.isNotEmpty()) startBurning(true)
                    }
                }
            }
        }.start()
    }

    private fun previewVideo(index: Int) {
        if (videos.isEmpty()) return
        previewIndex = index.coerceIn(0, videos.size - 1)
        val v = videos[previewIndex]
        refreshVideoInfo()
        videoPreview.setVideoPath(v.path)
        videoPreview.start()
        lastCueIndex = -1
        handler.postDelayed({ applyPreviewStyle(); applyPreviewPosition() }, 200)
    }

    private fun refreshVideoInfo() {
        if (videos.isEmpty()) { videoInfoText.text = AppLang.t("هنوز فیلمی انتخاب نشده است", "No video has been chosen yet"); return }
        val v = videos[previewIndex]
        videoInfoText.text = if (videos.size == 1)
            AppLang.t("فیلم: ${v.name}  (${fmt(v.duration)} — ${TehranTime.faDigits(v.width.toString())}×${TehranTime.faDigits(v.height.toString())})", "Video: ${v.name}  (${fmt(v.duration)} — ${TehranTime.faDigits(v.width.toString())}×${TehranTime.faDigits(v.height.toString())})")
        else
            AppLang.t("${TehranTime.faDigits(videos.size.toString())} فیلم در صف؛ پیش‌نمایش: ${v.name} (برای ترتیب لمس کن)", "${TehranTime.faDigits(videos.size.toString())} videos in the queue; preview: ${v.name} (tap to reorder)")
    }

    private fun showVideoListDialog() {
        if (videos.isEmpty()) { toast(AppLang.t("ابتدا فیلم انتخاب کن", "First choose a video")); return }
        val labels = videos.mapIndexed { i, v -> "${TehranTime.faDigits((i + 1).toString())}. ${v.name}" }.toTypedArray()
        AlertDialog.Builder(this).setTitle(AppLang.t("ترتیب فیلم‌ها (یکی را انتخاب کن)", "Video order (choose one)"))
            .setItems(labels) { _, which ->
                val actions = arrayOf(AppLang.t("پیش‌نمایش", "Preview"), AppLang.t("انتقال به ابتدای صف", "Move to the start of the queue"), AppLang.t("یک خانه بالا", "Move up one place"), AppLang.t("یک خانه پایین", "Move down one place"), AppLang.t("انتقال به انتهای صف", "Move to the end of the queue"), AppLang.t("حذف از صف", "Remove from the queue"))
                AlertDialog.Builder(this).setTitle(videos[which].name).setItems(actions) { _, action ->
                    when (action) {
                        0 -> previewVideo(which)
                        1 -> moveVideo(which, 0)
                        2 -> moveVideo(which, (which - 1).coerceAtLeast(0))
                        3 -> moveVideo(which, (which + 1).coerceAtMost(videos.lastIndex))
                        4 -> moveVideo(which, videos.lastIndex)
                        5 -> {
                            videos.removeAt(which)
                            when {
                                videos.isEmpty() -> {
                                    try { videoPreview.stopPlayback() } catch (_: Exception) {}
                                    previewIndex = 0
                                    refreshVideoInfo()
                                }
                                // فقط اگر خودِ فیلم در حال پیش‌نمایش حذف شد، فیلم دیگری پخش می‌شود
                                which == previewIndex -> previewVideo(min(previewIndex, videos.lastIndex))
                                else -> {
                                    if (which < previewIndex) previewIndex--
                                    refreshVideoInfo()
                                }
                            }
                        }
                    }
                }.setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showStyled()
            }.setPositiveButton(AppLang.t("پایان", "End"), null).showStyled()
    }

    private fun moveVideo(from: Int, to: Int) {
        if (from !in videos.indices || to !in videos.indices || from == to) return
        val item = videos.removeAt(from)
        videos.add(to, item)
        // ایندکس فیلم در حال پیش‌نمایش باید همراه خودِ فیلم جابه‌جا شود، نه سر جای قبلی بماند
        previewIndex = when {
            previewIndex == from -> to
            from < previewIndex && to >= previewIndex -> previewIndex - 1
            from > previewIndex && to <= previewIndex -> previewIndex + 1
            else -> previewIndex
        }
        refreshVideoInfo()
        showVideoListDialog()
    }

    // ---------------------------------------------------------------------------------
    // زیرنویس‌ها
    // ---------------------------------------------------------------------------------

    private fun fa(n: Int): String = TehranTime.faDigits(n.toString())

    private fun refreshLines() {
        subtitleLines.sortBy { it.startSeconds }
        adapter.submitList(subtitleLines.toList())
        linesCountText.text = if (subtitleLines.isEmpty()) AppLang.t("هنوز خطی نیست", "There is no line yet") else AppLang.t("${fa(subtitleLines.size)} خط زیرنویس", "${fa(subtitleLines.size)} subtitle lines")
        undoButton?.isEnabled = undoStack.isNotEmpty()
        saveDraft()
        lastCueIndex = -1
        updatePreviewSubtitle(currentPreviewSec())
    }

    // ---------- واگرد و پیش‌نویس ----------

    /** پیش از هر تغییر در خط‌ها صدا زده می‌شود تا کاربر بتواند با «واگرد» برگردد (حذف اشتباهی خط دیگر فاجعه نیست). */
    private fun pushUndo() {
        undoStack.add(subtitleLines.map { it.copy() })
        if (undoStack.size > 30) undoStack.removeAt(0)
        undoButton?.isEnabled = true
    }

    private fun undoLast() {
        if (undoStack.isEmpty()) { toast(AppLang.t("چیزی برای واگرد نیست", "There is nothing to undo")); return }
        val prev = undoStack.removeAt(undoStack.lastIndex)
        subtitleLines.clear()
        subtitleLines.addAll(prev)
        refreshLines()
        toast(AppLang.t("به حالت قبل برگشت", "Went back to the previous state"))
    }

    private fun saveDraft() {
        try { SubtitleDraftStore.save(this, subtitleLines, style) } catch (_: Exception) {}
    }

    /** خط‌هایی که در جلسهٔ قبلی تایپ یا ویرایش شده بودند (برنامه بسته یا از صفحه بیرون رفته بود) برمی‌گردند. */
    private fun restoreDraftLines() {
        val saved = try { SubtitleDraftStore.loadLines(this) } catch (_: Exception) { emptyList() }
        if (saved.isEmpty()) return
        subtitleLines.addAll(saved)
        refreshLines()
        toast(AppLang.t("${fa(saved.size)} خط زیرنویس از جلسهٔ قبل بازیابی شد (با «پاک‌کردن همه» پاک می‌شوند)", "${fa(saved.size)} subtitle lines were restored from the previous session (they're cleared with “Clear all”)"))
    }

    /** دکمهٔ مثبت را طوری تنظیم می‌کند که با ورودی نامعتبر دیالوگ بسته نشود و متنی که کاربر تایپ کرده از بین نرود. */
    private fun AlertDialog.onPositiveKeepOpen(action: () -> Boolean) {
        getButton(DialogInterface.BUTTON_POSITIVE)?.setOnClickListener { if (action()) dismiss() }
    }

    private fun confirmClearLines() {
        if (subtitleLines.isEmpty()) return
        AlertDialog.Builder(this).setMessage(AppLang.t("همهٔ خط‌های زیرنویس پاک شود؟ (با «واگرد» برمی‌گردد)", "Clear all subtitle lines? (“Undo” brings them back)"))
            .setPositiveButton(AppLang.t("پاک شود", "Clear")) { _, _ -> pushUndo(); subtitleLines.clear(); refreshLines() }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showStyled()
    }

    /** خط‌های واردشده (SRT/خودکار) را جایگزین یا به خط‌های فعلی اضافه می‌کند. */
    private fun applyParsedLines(parsed: List<SubtitleLine>, title: String) {
        fun apply(replace: Boolean) {
            pushUndo()
            if (replace) subtitleLines.clear()
            subtitleLines.addAll(parsed)
            refreshLines()
            toast(AppLang.t("${fa(parsed.size)} خط زیرنویس ${if (replace) "جایگزین شد" else "افزوده شد"}؛ می‌توانی ویرایششان کنی", "${fa(parsed.size)} subtitle lines ${if (replace) "replaced" else "added"}; you can edit them"))
        }
        if (subtitleLines.isEmpty() || pendingAutoBurn) { apply(true); return }
        AlertDialog.Builder(this).setTitle(title)
            .setMessage(AppLang.t("از قبل ${fa(subtitleLines.size)} خط زیرنویس داری. چه کنم؟", "You already have ${fa(subtitleLines.size)} subtitle lines. What should I do?"))
            .setPositiveButton(AppLang.t("جایگزین شود", "Replace them")) { _, _ -> apply(true) }
            .setNeutralButton(AppLang.t("به آن‌ها اضافه شود", "Add to them")) { _, _ -> apply(false) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showStyled()
    }

    private fun applyAutoSrt(path: String) {
        val parsed = try { SrtSubtitleParser.parse(SrtSubtitleParser.decode(File(path).readBytes())) } catch (_: Exception) { emptyList() }
        if (parsed.isEmpty()) { toast(AppLang.t("فایل زیرنویس خودکار خوانده نشد", "The auto subtitle file couldn't be read")); return }
        applyParsedLines(parsed, AppLang.t("زیرنویس خودکار آماده است", "The auto subtitles are ready"))
    }

    private fun importSrt(uri: Uri) {
        try {
            val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
            if (bytes.size > 8 * 1024 * 1024) { toast(AppLang.t("این فایل خیلی بزرگ‌تر از یک فایل زیرنویس است", "This file is much larger than a subtitle file")); return }
            val parsed = SrtSubtitleParser.parse(SrtSubtitleParser.decode(bytes))
            if (parsed.isEmpty()) { toast(AppLang.t("فایل قابل خواندن نیست؛ باید زیرنویس SRT یا VTT باشد", "The file can't be read; it must be an SRT or VTT subtitle")); return }
            applyParsedLines(parsed, AppLang.t("ورود زیرنویس", "Import subtitles"))
        } catch (e: Exception) {
            toast(AppLang.t("خطا در ورود SRT: ${e.message}", "Error importing SRT: ${e.message}"))
        }
    }

    private fun exportSrt() {
        if (subtitleLines.isEmpty()) { toast(AppLang.t("خطی برای خروجی گرفتن نیست", "There are no lines to export")); return }
        val file = try {
            val dir = (getExternalFilesDir("subtitles") ?: filesDir).apply { mkdirs() }
            val base = (videos.getOrNull(previewIndex)?.name?.substringBeforeLast('.')
                ?.filter { it.isLetterOrDigit() || it == '_' || it == '-' }?.take(40)).orEmpty()
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val f = File(dir, (if (base.isNotEmpty()) "${base}_" else "subtitle_") + stamp + ".srt")
            f.writeText("\uFEFF" + AssSubtitleBuilder.toSrt(subtitleLines), Charsets.UTF_8)
            f
        } catch (e: Exception) {
            toast(AppLang.t("ساخت فایل SRT ناموفق بود", "Creating the SRT file failed"))
            return
        }
        AlertDialog.Builder(this).setTitle(AppLang.t("خروجی SRT", "Export SRT"))
            .setItems(arrayOf(AppLang.t("اشتراک‌گذاری (ارسال به برنامهٔ دیگر)", "Share (send to another app)"), AppLang.t("ذخیره در پوشهٔ دانلودها", "Save to the Downloads folder"))) { _, which ->
                if (which == 0) shareSrt(file) else saveSrtToDownloads(file)
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null).showStyled()
    }

    private fun shareSrt(f: File) {
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", f)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "application/x-subrip"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(send, AppLang.t("خروجی SRT", "Export SRT")))
        } catch (e: Exception) {
            toast(AppLang.t("اشتراک‌گذاری ناموفق بود: ${e.message}", "Sharing failed: ${e.message}"))
        }
    }

    private fun saveSrtToDownloads(f: File) {
        if (!MediaExport.isSupported()) {
            toast(AppLang.t("ذخیرهٔ مستقیم از اندروید ۱۰ به بالا ممکن است؛ از «اشتراک‌گذاری» استفاده کن", "Direct saving is possible on Android 10 and above; use “Share”"))
            return
        }
        val ok = MediaExport.saveToDownloads(this, f, "application/x-subrip")
        toast(if (ok) AppLang.t("فایل در پوشهٔ Download/DabireIrani ذخیره شد", "The file was saved in Download/DabireIrani") else AppLang.t("ذخیره ناموفق بود", "Saving failed"))
    }

    private fun pauseIfPlaying() {
        try { if (videoPreview.isPlaying) videoPreview.pause() } catch (_: Exception) {}
    }

    private fun showLineDialog(editIndex: Int?) {
        // با باز شدن دیالوگ فیلم متوقف می‌شود تا «لحظهٔ فعلی» ثابت بماند
        pauseIfPlaying()
        val v = layoutInflater.inflate(R.layout.dialog_subtitle_line, null)
        val e = v.findViewById<EditText>(R.id.editSubtitleText)
        val s = v.findViewById<EditText>(R.id.editStartTime)
        val end = v.findViewById<EditText>(R.id.editEndTime)
        val kb = v.findViewById<CustomKeyboardView>(R.id.subtitleKeyboard)
        e.showSoftInputOnFocus = false
        e.typeface = currentAppTypeface()
        kb.setFontTypeface(currentAppTypeface())
        val scriptLabel = v.findViewById<TextView>(R.id.subtitleScriptLabel)
        loadKeyboard(kb, e, scriptLabel)
        ScriptPickerBar.attach(scriptLabel, kb)
        setupKeyboardSwitch(v, e, kb)
        v.findViewById<Button>(R.id.btnStartNow).setOnClickListener { s.setText(AssSubtitleBuilder.formatForDisplay(currentPreviewSec())) }
        v.findViewById<Button>(R.id.btnEndNow).setOnClickListener { end.setText(AssSubtitleBuilder.formatForDisplay(currentPreviewSec())) }
        if (editIndex != null && editIndex in subtitleLines.indices) {
            val l = subtitleLines[editIndex]
            e.setText(l.text)
            s.setText(AssSubtitleBuilder.formatForDisplay(l.startSeconds))
            end.setText(AssSubtitleBuilder.formatForDisplay(l.endSeconds))
        } else {
            // پیشنهاد زمان: از موقعیت فعلی پیش‌نمایش تا ۳ ثانیه بعد (نه بیشتر از پایان فیلم)
            val now = currentPreviewSec()
            val dur = videos.getOrNull(previewIndex)?.duration ?: 0.0
            val defEnd = if (dur > now + 0.5) min(now + 3.0, dur) else now + 3.0
            s.setText(AssSubtitleBuilder.formatForDisplay(now))
            end.setText(AssSubtitleBuilder.formatForDisplay(defEnd))
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(if (editIndex == null) AppLang.t("خط زیرنویس جدید", "New subtitle line") else AppLang.t("ویرایش خط زیرنویس", "Edit subtitle line"))
            .setView(v)
            .setPositiveButton(AppLang.t("ذخیره", "Save"), null)
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
        // با ورودی نامعتبر دیالوگ باز می‌ماند؛ قبلاً دیالوگ بسته می‌شد و متن تایپ‌شده از بین می‌رفت
        dialog.onPositiveKeepOpen {
            val text = e.text.toString().trim()
            val st = AssSubtitleBuilder.parseTimeInput(s.text.toString())
            val en = AssSubtitleBuilder.parseTimeInput(end.text.toString())
            when {
                text.isEmpty() -> { toast(AppLang.t("متن زیرنویس را بنویس", "Write the subtitle text")); false }
                st == null || en == null -> { toast(AppLang.t("زمان معتبر وارد کن؛ مثال: ۱:۰۵٫۵ یا ۶۵٫۵", "Enter a valid time; example: 1:05.5 or 65.5")); false }
                en <= st -> { toast(AppLang.t("زمان پایان باید بعد از شروع باشد", "The end time must be after the start")); false }
                else -> {
                    pushUndo()
                    if (editIndex != null && editIndex in subtitleLines.indices) subtitleLines[editIndex] = SubtitleLine(text, st, en)
                    else subtitleLines.add(SubtitleLine(text, st, en))
                    refreshLines()
                    true
                }
            }
        }
    }

    /** عدد ثانیهٔ علامت‌دار: «۲٫۵»، «-1.2»، «+۰:۳۰». */
    private fun parseSignedSeconds(raw: String): Double? {
        var s = fixDigits(raw).replace('−', '-').replace('–', '-')
        val neg = s.startsWith("-")
        if (neg || s.startsWith("+")) s = s.substring(1)
        val v = AssSubtitleBuilder.parseTimeInput(s) ?: return null
        return if (neg) -v else v
    }

    /** همگام‌سازی: همهٔ خط‌ها را جلو یا عقب می‌برد (برای SRTهایی که با نسخهٔ دیگری از فیلم ساخته شده‌اند). */
    private fun showShiftDialog() {
        if (subtitleLines.isEmpty()) { toast(AppLang.t("خطی برای جابه‌جایی نیست", "There are no lines to shift")); return }
        val box = dialogBox()
        addLabel(box, AppLang.t("همهٔ خط‌ها به‌اندازهٔ این مقدار (ثانیه) جابه‌جا می‌شوند. عدد مثبت = دیرتر نمایش داده شود، منفی = زودتر. مثال: 2.5 یا -1.2", "All lines are shifted by this amount (seconds). Positive = shown later, negative = shown earlier. Example: 2.5 or -1.2"))
        val input = EditText(this).apply { setSingleLine(true); setText("0.0") }
        box.addView(input)
        val dialog = AlertDialog.Builder(this).setTitle(AppLang.t("جابه‌جایی زمان همهٔ خط‌ها", "Shift the time of all lines")).setView(box)
            .setPositiveButton(AppLang.t("اعمال", "Apply"), null).setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showStyled()
        dialog.onPositiveKeepOpen {
            val shift = parseSignedSeconds(input.text.toString())
            if (shift == null || shift == 0.0) {
                toast(AppLang.t("عدد معتبر و غیر از صفر وارد کن؛ مثال: 2.5 یا -1.2", "Enter a valid non-zero number; example: 2.5 or -1.2"))
                false
            } else {
                pushUndo()
                var dropped = 0
                val moved = ArrayList<SubtitleLine>()
                for (l in subtitleLines) {
                    val e = l.endSeconds + shift
                    if (e <= 0.05) { dropped++; continue }
                    moved.add(SubtitleLine(l.text, max(0.0, l.startSeconds + shift), e))
                }
                subtitleLines.clear()
                subtitleLines.addAll(moved)
                refreshLines()
                toast(AppLang.t("زمان ${fa(moved.size)} خط جابه‌جا شد", "The time of ${fa(moved.size)} lines was shifted") + (if (dropped > 0) AppLang.t("؛ ${fa(dropped)} خط که پیش از آغاز فیلم می‌افتاد حذف شد", "; ${fa(dropped)} lines that fell before the start of the video were removed") else ""))
                true
            }
        }
    }

    /** جستجو و جایگزینی در متن همهٔ خط‌ها (برای اصلاح یک غلط تکراریِ تشخیص خودکار گفتار). */
    private fun showReplaceDialog() {
        if (subtitleLines.isEmpty()) { toast(AppLang.t("خطی برای ویرایش نیست", "There are no lines to edit")); return }
        val box = dialogBox()
        addLabel(box, AppLang.t("متنی که باید پیدا شود", "Text to find"))
        val find = EditText(this).apply { setSingleLine(true); textDirection = AppLang.textDirection }
        box.addView(find)
        addLabel(box, AppLang.t("جایگزین (خالی = حذف آن متن)", "Replace with (empty = delete that text)"))
        val rep = EditText(this).apply { setSingleLine(true); textDirection = AppLang.textDirection }
        box.addView(rep)
        val cs = CheckBox(this).apply { text = AppLang.t("حساس به حروف بزرگ و کوچک (انگلیسی)", "Case sensitive (English)") }
        box.addView(cs)
        val dialog = AlertDialog.Builder(this).setTitle(AppLang.t("جستجو و جایگزینی", "Find and replace")).setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton(AppLang.t("جایگزین کن", "Replace"), null).setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showStyled()
        dialog.onPositiveKeepOpen {
            val f = find.text.toString()
            val r = rep.text.toString()
            if (f.isEmpty()) {
                toast(AppLang.t("متن جستجو را بنویس", "Write the search text"))
                false
            } else {
                var changed = 0
                val result = ArrayList<SubtitleLine>()
                for (l in subtitleLines) {
                    val nt = l.text.replace(f, r, ignoreCase = !cs.isChecked)
                    if (nt != l.text) changed++
                    if (nt.isNotBlank()) result.add(SubtitleLine(nt.trim(), l.startSeconds, l.endSeconds))
                }
                if (changed == 0) {
                    toast(AppLang.t("موردی پیدا نشد", "Nothing found"))
                    false
                } else {
                    pushUndo()
                    subtitleLines.clear()
                    subtitleLines.addAll(result)
                    refreshLines()
                    toast(AppLang.t("در ${fa(changed)} خط جایگزین شد", "Replaced in ${fa(changed)} lines"))
                    true
                }
            }
        }
    }

    /** «کیبورد اپلیکیشن / کیبورد گوشی» در دیالوگ خط زیرنویس؛ انتخاب کاربر ماندگار است. */
    private fun setupKeyboardSwitch(v: View, e: EditText, kb: CustomKeyboardView) {
        val prefs = getSharedPreferences("app_prefs", MODE_PRIVATE)
        val scroll = v.findViewById<View>(R.id.subtitleKeyboardScroll)
        val label = v.findViewById<View>(R.id.subtitleScriptLabel)
        val bApp = v.findViewById<Button>(R.id.btnSubUseAppKb)
        val bPhone = v.findViewById<Button>(R.id.btnSubUsePhoneKb)
        fun apply(useApp: Boolean) {
            prefs.edit().putBoolean("subtitle_use_app_keyboard", useApp).apply()
            val imm = getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            scroll.visibility = if (useApp) View.VISIBLE else View.GONE
            label.visibility = if (useApp) View.VISIBLE else View.GONE
            bApp.alpha = if (useApp) 1f else 0.55f
            bPhone.alpha = if (useApp) 0.55f else 1f
            e.showSoftInputOnFocus = !useApp
            if (useApp) {
                imm.hideSoftInputFromWindow(e.windowToken, 0)
            } else {
                e.requestFocus()
                e.post { imm.showSoftInput(e, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT) }
            }
        }
        bApp.setOnClickListener { apply(true) }
        bPhone.setOnClickListener { apply(false) }
        apply(prefs.getBoolean("subtitle_use_app_keyboard", true))
    }

    private fun loadKeyboard(kb: CustomKeyboardView, target: EditText, scriptLabel: TextView? = null) {
        val f = FontManager.getSelectedDesignFontFile(this) ?: return
        Thread {
            val scripts = try {
                UnicodeScripts.buildScripts(FontUnicodeReader.getSupportedCodePoints(FontManager.readFontBytes(this, f)))
            } catch (_: Exception) {
                emptyList()
            }
            handler.post {
                // همان خطی که کیبورد صفحهٔ اصلی آخرین بار روی آن بود (همگام‌سازی با «last_script_name»)
                val savedScript = getSharedPreferences("app_prefs", MODE_PRIVATE).getString("last_script_name", null)
                kb.listener = object : CustomKeyboardView.KeyboardListener {
                    override fun onCharacter(text: String) {
                        val a = target.selectionStart.coerceAtLeast(0)
                        val b = target.selectionEnd.coerceAtLeast(0)
                        target.text.replace(min(a, b), max(a, b), text)
                        target.setSelection((min(a, b) + text.length).coerceAtMost(target.length()))
                    }
                    override fun onBackspace() {
                        val a = target.selectionStart
                        val b = target.selectionEnd
                        if (a != b) target.text.delete(min(a, b), max(a, b))
                        else if (a > 0) {
                            val st = BookPahlavi.deleteStart(target.text, a)
                            target.text.delete(if (st >= 0) st else Character.offsetByCodePoints(target.text, a, -1), a)
                        }
                    }
                    override fun onEnter() { target.text.insert(target.selectionStart.coerceAtLeast(0), "\n") }
                    override fun onScriptChanged(scriptName: String, scriptIndex: Int, totalScripts: Int) {
                        val note = kb.currentScriptNote()
                        scriptLabel?.text = AppLang.t("خط: $scriptName  (${scriptIndex + 1}/$totalScripts)", "Line: $scriptName  (${scriptIndex + 1}/$totalScripts)") + if (note.isNotEmpty()) "\n$note" else ""
                        getSharedPreferences("app_prefs", MODE_PRIVATE).edit().putString("last_script_name", scriptName).apply()
                    }
                }
                kb.setScripts(scripts, savedScript)
            }
        }.start()
    }

    // ---------------------------------------------------------------------------------
    // استایل زیرنویس
    // ---------------------------------------------------------------------------------

    private fun dialogBox(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(20), dp(8), dp(20), dp(4))
    }

    private fun addLabel(box: LinearLayout, text: String): TextView {
        val tv = TextView(this).apply { this.text = text; textSize = 13f; setPadding(0, dp(8), 0, dp(2)) }
        box.addView(tv)
        return tv
    }

    /** نوار لغزنده با برچسب زنده؛ مقدار واقعی = min + progress. */
    private fun seekRow(box: LinearLayout, title: String, min: Int, max: Int, init: Int, unit: String = "", onChange: (Int) -> Unit): SeekBar {
        val l = addLabel(box, "$title: ${TehranTime.faDigits(init.toString())}$unit")
        val sb = SeekBar(this).apply { this.max = max - min; progress = (init - min).coerceIn(0, max - min) }
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                val value = p + min
                l.text = "$title: ${TehranTime.faDigits(value.toString())}$unit"
                onChange(value)
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        box.addView(sb)
        return sb
    }

    private fun showStyleDialog() {
        val box = dialogBox()
        seekRow(box, AppLang.t("اندازهٔ متن", "Text size"), 12, 96, style.fontSizeSp, "") { style.fontSizeSp = it; applyPreviewStyle() }
        addLabel(box, AppLang.t("مکان زیرنویس", "Subtitle position"))
        val positions = SubtitlePosition.values()
        spinner(box, positions.map { it.displayName }, positions.indexOf(style.position)) { style.position = positions[it]; applyPreviewPosition() }
        seekRow(box, AppLang.t("فاصله از لبهٔ بالا/پایین (درصد)", "Distance from the top/bottom edge (percent)"), 0, 30, style.marginPercent, AppLang.t("٪", "%")) { style.marginPercent = it; applyPreviewPosition() }
        val boldBox = CheckBox(this).apply { text = AppLang.t("متن ضخیم (Bold)", "Bold text"); isChecked = style.bold }
        boldBox.setOnCheckedChangeListener { _, on -> style.bold = on; applyPreviewStyle() }
        box.addView(boldBox)
        val colorBtn = Button(this).apply { text = AppLang.t("رنگ متن", "Text color") }
        fun paint(b: Button, c: Int) { b.setBackgroundColor(c); b.setTextColor(if (Color.red(c) + Color.green(c) + Color.blue(c) > 380) Color.BLACK else Color.WHITE) }
        paint(colorBtn, style.textColor)
        colorBtn.setOnClickListener { showColorDialog(AppLang.t("رنگ متن", "Text color"), style.textColor) { style.textColor = it; paint(colorBtn, it); applyPreviewStyle() } }
        box.addView(colorBtn)
        seekRow(box, AppLang.t("ضخامت حاشیهٔ دور حروف", "Outline thickness"), 0, 10, style.outlineSize, "") { style.outlineSize = it; applyPreviewStyle() }
        val outBtn = Button(this).apply { text = AppLang.t("رنگ حاشیه", "Outline color") }
        paint(outBtn, style.outlineColor)
        outBtn.setOnClickListener { showColorDialog(AppLang.t("رنگ حاشیه", "Outline color"), style.outlineColor) { style.outlineColor = it; paint(outBtn, it); applyPreviewStyle() } }
        box.addView(outBtn)
        seekRow(box, AppLang.t("سایه", "Shadow"), 0, 8, style.shadowSize, "") { style.shadowSize = it; applyPreviewStyle() }
        val boxCheck = CheckBox(this).apply { text = AppLang.t("پس‌زمینهٔ جعبه‌ای پشت متن", "Box background behind the text"); isChecked = style.boxEnabled }
        boxCheck.setOnCheckedChangeListener { _, on -> style.boxEnabled = on; applyPreviewStyle() }
        box.addView(boxCheck)
        val boxBtn = Button(this).apply { text = AppLang.t("رنگ جعبه", "Box color") }
        paint(boxBtn, Color.rgb(Color.red(style.boxColor), Color.green(style.boxColor), Color.blue(style.boxColor)))
        boxBtn.setOnClickListener {
            val cur = Color.rgb(Color.red(style.boxColor), Color.green(style.boxColor), Color.blue(style.boxColor))
            showColorDialog(AppLang.t("رنگ جعبه", "Box color"), cur) { c ->
                style.boxColor = Color.argb(Color.alpha(style.boxColor), Color.red(c), Color.green(c), Color.blue(c))
                paint(boxBtn, c)
                applyPreviewStyle()
            }
        }
        box.addView(boxBtn)
        seekRow(box, AppLang.t("شفافیت جعبه (۰ = نامرئی)", "Box opacity (0 = invisible)"), 0, 100, Color.alpha(style.boxColor) * 100 / 255, AppLang.t("٪", "%")) { p ->
            style.boxColor = Color.argb(p * 255 / 100, Color.red(style.boxColor), Color.green(style.boxColor), Color.blue(style.boxColor))
            applyPreviewStyle()
        }
        addLabel(box, AppLang.t("زیرنویس دوزبانه: خط دوم با دبیرهٔ باستانی", "Bilingual subtitles: second line in an ancient script"))
        val scripts = AncientScript.values()
        spinner(box, listOf(AppLang.t("بدون خط دوم", "No second line")) + scripts.map { it.title }, if (style.secondScript == null) 0 else scripts.indexOf(style.secondScript) + 1) { pos ->
            style.secondScript = if (pos == 0) null else scripts[pos - 1]
            lastCueIndex = -1
            updatePreviewSubtitle(currentPreviewSec())
        }
        var styleDialog: AlertDialog? = null
        if (MainMenuApply.isOn(this, MenuTarget.SUBTITLE_LOOK)) {
            // ظاهر منو اصلی (رنگ، ضخامت، سایه، جعبه، افکت و فونت) را مستقیم به استایل زیرنویس می‌دهد
            box.addView(Button(this).apply {
                text = AppLang.t("گرفتن ظاهر از تنظیمات منو اصلی", "Take the look from the main menu settings")
                setOnClickListener {
                    MainMenuApply.applyToSubtitleStyle(this@SubtitleBurnActivity, style)
                    MainMenuApply.menuFontFile(this@SubtitleBurnActivity, MenuTarget.SUBTITLE_LOOK)?.let {
                        selectedFontFile = it
                        prepareSelectedFontForFfmpeg()
                        adapter.notifyDataSetChanged()
                    }
                    lastCueIndex = -1
                    applyPreviewStyle()
                    applyPreviewPosition()
                    updatePreviewSubtitle(currentPreviewSec())
                    styleDialog?.dismiss()
                    showStyleDialog()
                }
            })
        }
        val builtDialog = AlertDialog.Builder(this).setTitle(AppLang.t("استایل زیرنویس", "Subtitle style")).setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton(AppLang.t("تمام", "Done")) { _, _ -> applyPreviewStyle(); applyPreviewPosition() }
            .setNeutralButton(AppLang.t("ذخیره به‌عنوان پریست", "Save as preset")) { _, _ -> promptSavePreset() }
            .create()
        styleDialog = builtDialog
        MainMenuApply.show(builtDialog, MenuTarget.SUBTITLE_LOOK)
    }

    private fun showColorDialog(title: String, current: Int, onColor: (Int) -> Unit) {
        val names = listOf(
            AppLang.t("سفید", "White") to Color.WHITE, AppLang.t("زرد", "Yellow") to Color.YELLOW, AppLang.t("قرمز", "Red") to Color.RED, AppLang.t("سبز", "Green") to Color.GREEN,
            AppLang.t("آبی روشن", "Light blue") to Color.CYAN, AppLang.t("نارنجی", "Orange") to Color.rgb(255, 165, 0), AppLang.t("صورتی", "Pink") to Color.MAGENTA,
            AppLang.t("مشکی", "Black") to Color.BLACK, AppLang.t("خاکستری", "Gray") to Color.GRAY, AppLang.t("آبی", "Blue") to Color.rgb(30, 100, 255), AppLang.t("طلایی", "Gold") to Color.rgb(255, 200, 40)
        )
        val input = EditText(this).apply {
            hint = "#FFFFFF"
            setSingleLine(true)
            setText("#" + Integer.toHexString(current and 0xFFFFFF).uppercase(Locale.US).padStart(6, '0'))
        }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(10), dp(20), dp(10)) }
        box.addView(input)
        AlertDialog.Builder(this).setTitle(title).setView(box)
            .setItems(names.map { it.first }.toTypedArray()) { _, which -> onColor(names[which].second) }
            .setPositiveButton(AppLang.t("اعمال کد رنگ", "Apply color code")) { _, _ ->
                try { onColor(Color.parseColor(input.text.toString().trim())) } catch (_: Exception) { toast(AppLang.t("کد رنگ معتبر نیست", "The color code isn't valid")) }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showStyled()
    }

    private fun promptSavePreset() {
        val e = EditText(this)
        e.hint = AppLang.t("نام پریست", "Preset name")
        e.textDirection = AppLang.textDirection
        AlertDialog.Builder(this).setTitle(AppLang.t("ذخیره به‌عنوان پریست", "Save as preset")).setView(e)
            .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                val n = e.text.toString().trim().take(40)
                if (n.isEmpty()) toast(AppLang.t("نام پریست را بنویس", "Write the preset name"))
                else {
                    SubtitlePresetStore.save(this, SubtitlePreset.from(n, style))
                    toast(AppLang.t("پریست «$n» ذخیره شد", "Preset “$n” saved"))
                }
            }.setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showStyled()
    }

    private fun showPresetsDialog(onApply: (SubtitlePreset) -> Unit) {
        val list = SubtitlePresetStore.list(this)
        if (list.isEmpty()) { toast(AppLang.t("هنوز پریستی ذخیره نشده است", "No preset has been saved yet")); return }
        AlertDialog.Builder(this).setTitle(AppLang.t("پریست‌های ذخیره‌شده", "Saved presets"))
            .setItems(list.map { "${it.name} — ${it.effect.displayName}" }.toTypedArray()) { _, i -> onApply(list[i]) }
            .setNeutralButton(AppLang.t("حذف پریست", "Delete preset")) { _, _ -> showDeletePresetDialog() }
            .setNegativeButton(AppLang.t("بستن", "Close"), null).showStyled()
    }

    private fun showDeletePresetDialog() {
        val list = SubtitlePresetStore.list(this)
        if (list.isEmpty()) return
        AlertDialog.Builder(this).setTitle(AppLang.t("حذف کدام پریست؟", "Which preset to delete?"))
            .setItems(list.map { it.name }.toTypedArray()) { _, i ->
                SubtitlePresetStore.delete(this, list[i].name)
                toast(AppLang.t("پریست حذف شد", "Preset deleted"))
            }.setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showStyled()
    }

    // ---------------------------------------------------------------------------------
    // تصویر و ویرایش فیلم
    // ---------------------------------------------------------------------------------

    private fun showVideoFxDialog() {
        val all = VideoFxLibrary.all
        val current = all.indexOfFirst { it.id == videoFx.id }.coerceAtLeast(0)
        AlertDialog.Builder(this).setTitle(AppLang.t("افکت رنگ و تصویر", "Color and image effect"))
            .setSingleChoiceItems(all.map { it.title }.toTypedArray(), current) { d, which ->
                videoFx = all[which]
                fxText.text = AppLang.t("افکت رنگ: ${videoFx.title}", "Color effect: ${videoFx.title}")
                d.dismiss()
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null).showStyled()
    }

    private fun showAdjustDialog() {
        val box = dialogBox()
        seekRow(box, AppLang.t("روشنایی", "Brightness"), -100, 100, brightness) { brightness = it }
        seekRow(box, AppLang.t("کنتراست", "Contrast"), 50, 200, contrast, AppLang.t("٪", "%")) { contrast = it }
        seekRow(box, AppLang.t("اشباع رنگ", "Saturation"), 0, 300, saturation, AppLang.t("٪", "%")) { saturation = it }
        addLabel(box, AppLang.t("این تنظیمات روی خروجی نهایی اعمال می‌شوند (در پیش‌نمایش دیده نمی‌شوند).", "These settings apply to the final output (they aren't visible in the preview)."))
        AlertDialog.Builder(this).setTitle(AppLang.t("روشنایی و رنگ", "Brightness and color")).setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton(AppLang.t("تمام", "Done")) { _, _ -> refreshVideoSummary() }
            .setNeutralButton(AppLang.t("بازنشانی", "Reset")) { _, _ -> brightness = 0; contrast = 100; saturation = 100; refreshVideoSummary() }
            .showStyled()
    }

    private fun showTransformDialog() {
        val box = dialogBox()
        addLabel(box, AppLang.t("چرخش", "Rotation"))
        val rotations = listOf(AppLang.t("بدون چرخش", "No rotation"), AppLang.t("۹۰ درجه ساعت‌گرد", "90° clockwise"), AppLang.t("۱۸۰ درجه", "180°"), AppLang.t("۹۰ درجه پادساعت‌گرد", "90° counterclockwise"))
        spinner(box, rotations, when (rotate) { 90 -> 1; 180 -> 2; 270 -> 3; else -> 0 }) { rotate = when (it) { 1 -> 90; 2 -> 180; 3 -> 270; else -> 0 } }
        val h = CheckBox(this).apply { text = AppLang.t("آینهٔ افقی", "Horizontal mirror"); isChecked = flipH }
        h.setOnCheckedChangeListener { _, on -> flipH = on }
        box.addView(h)
        val vv = CheckBox(this).apply { text = AppLang.t("آینهٔ عمودی", "Vertical mirror"); isChecked = flipV }
        vv.setOnCheckedChangeListener { _, on -> flipV = on }
        box.addView(vv)
        AlertDialog.Builder(this).setTitle(AppLang.t("چرخش و آینه", "Rotate and mirror")).setView(box)
            .setPositiveButton(AppLang.t("تمام", "Done")) { _, _ -> refreshVideoSummary() }.showStyled()
    }

    private fun showTrimSpeedDialog() {
        val box = dialogBox()
        val minDur = videos.minOfOrNull { it.duration } ?: 0.0
        addLabel(box, AppLang.t("برای همهٔ فیلم‌های صف اعمال می‌شود. زمان را به ثانیه یا دقیقه:ثانیه بنویس.", "Applies to all videos in the queue. Write the time in seconds or minutes:seconds.") + (if (minDur > 0) AppLang.t(" (کوتاه‌ترین فیلم: ${fmt(minDur)})", " (shortest video: ${fmt(minDur)})") else ""))
        addLabel(box, AppLang.t("حذف از ابتدای فیلم", "Trim from the start of the video"))
        val st = EditText(this).apply { setText(String.format(Locale.US, "%.1f", trimStart)); setSingleLine(true) }
        box.addView(st)
        addLabel(box, AppLang.t("حذف از انتهای فیلم", "Trim from the end of the video"))
        val en = EditText(this).apply { setText(String.format(Locale.US, "%.1f", trimEnd)); setSingleLine(true) }
        box.addView(en)
        val sp = seekRow(box, AppLang.t("سرعت پخش (درصد)", "Playback speed (percent)"), 50, 200, (speed * 100).toInt(), AppLang.t("٪", "%")) { }
        val fi = CheckBox(this).apply { text = AppLang.t("محو شدن ابتدای فیلم (تصویر و صدا)", "Fade at the start of the video (picture and sound)"); isChecked = fadeIn }
        val fo = CheckBox(this).apply { text = AppLang.t("محو شدن انتهای فیلم (تصویر و صدا)", "Fade at the end of the video (picture and sound)"); isChecked = fadeOut }
        box.addView(fi)
        box.addView(fo)
        val dialog = AlertDialog.Builder(this).setTitle(AppLang.t("برش، سرعت و محو", "Trim, speed and fade")).setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton(AppLang.t("اعمال", "Apply"), null)
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showStyled()
        dialog.onPositiveKeepOpen {
            val aText = st.text.toString().trim()
            val bText = en.text.toString().trim()
            // خالی = صفر؛ ولی متن نامعتبر دیگر بی‌صدا صفر حساب نمی‌شود (قبلاً «abc» یعنی «برش نده» و کاربر نمی‌فهمید)
            val a = if (aText.isEmpty()) 0.0 else AssSubtitleBuilder.parseTimeInput(aText)
            val b = if (bText.isEmpty()) 0.0 else AssSubtitleBuilder.parseTimeInput(bText)
            if (a == null || b == null) {
                toast(AppLang.t("زمان برش معتبر نیست؛ مثال: 2.5 یا 0:30", "The trim time isn't valid; example: 2.5 or 0:30"))
                false
            } else if (minDur > 0 && a + b >= minDur - 0.5) {
                toast(AppLang.t("مقدار برش خیلی زیاد است؛ فیلم کوتاه‌تر از آن است", "The trim value is too large; the video is shorter than that"))
                false
            } else {
                trimStart = a
                trimEnd = b
                speed = (sp.progress + 50) / 100.0
                fadeIn = fi.isChecked
                fadeOut = fo.isChecked
                refreshVideoSummary()
                true
            }
        }
    }

    private fun refreshVideoSummary() {
        if (!::transformText.isInitialized) return
        val parts = ArrayList<String>()
        if (brightness != 0 || contrast != 100 || saturation != 100) parts.add(AppLang.t("تنظیم رنگ", "Color adjustment"))
        if (rotate != 0) parts.add(AppLang.t("چرخش ${TehranTime.faDigits(rotate.toString())}°", "Rotation ${TehranTime.faDigits(rotate.toString())}°"))
        if (flipH) parts.add(AppLang.t("آینهٔ افقی", "Horizontal mirror"))
        if (flipV) parts.add(AppLang.t("آینهٔ عمودی", "Vertical mirror"))
        if (trimStart > 0 || trimEnd > 0) parts.add(AppLang.t("برش", "Trim"))
        if (Math.abs(speed - 1.0) > 0.001) parts.add(AppLang.t("سرعت ${TehranTime.faDigits(String.format(Locale.US, "%.2f", speed))}×", "Speed ${TehranTime.faDigits(String.format(Locale.US, "%.2f", speed))}×"))
        if (fadeIn || fadeOut) parts.add(AppLang.t("محو", "Fade"))
        transformText.text = if (parts.isEmpty()) AppLang.t("ویرایش‌های فعال: هیچ", "Active edits: none") else AppLang.t("ویرایش‌های فعال: ", "Active edits: ") + parts.joinToString(AppLang.t("، ", ", "))
    }

    // ---------------------------------------------------------------------------------
    // موسیقی و لوگو
    // ---------------------------------------------------------------------------------

    private fun setMusic(path: String?, name: String) {
        musicPath = path
        musicName = name
        musicText.text = if (path == null) AppLang.t("موسیقی پس‌زمینه: ندارد", "Background music: none") else AppLang.t("موسیقی پس‌زمینه: $name", "Background music: $name")
    }

    private fun setWatermark(path: String?) {
        watermarkPath = path
        wmText.text = if (path == null) AppLang.t("لوگو: ندارد", "Logo: none") else AppLang.t("لوگو: انتخاب شد", "Logo: chosen")
    }

    /** فایل‌های موسیقی‌ای که استودیوی موسیقی ساخته یا نگه می‌دارد. */
    private fun appMusicFiles(): List<Pair<String, File>> {
        val out = ArrayList<Pair<String, File>>()
        val ext = getExternalFilesDir(null) ?: filesDir
        File(filesDir, "default_music").listFiles()?.filter { it.isFile && it.length() > 44 }?.sortedBy { it.name }?.forEach {
            out.add(StudyMusicSynth.titleOf(it.nameWithoutExtension) to it)
        }
        File(filesDir, "bundled_music").listFiles()?.filter { it.isFile }?.sortedBy { it.name }?.forEach {
            out.add(it.nameWithoutExtension.replace('_', ' ') to it)
        }
        File(ext, "my_music").listFiles()?.filter { it.isFile && it.length() > 0 }?.sortedByDescending { it.lastModified() }?.forEach {
            out.add(AppLang.t("ساخته‌شده: ${it.nameWithoutExtension}", "Created: ${it.nameWithoutExtension}") to it)
        }
        File(ext, "audio_sources").listFiles()?.filter { it.isFile && it.length() > 0 }?.sortedBy { it.name }?.forEach {
            val n = if (it.name.contains("__")) it.name.substringAfter("__") else it.name
            out.add(n.substringBeforeLast('.') to it)
        }
        return out
    }

    private fun showMusicSourceDialog() {
        val files = appMusicFiles()
        val items = ArrayList<String>()
        items.add(AppLang.t("انتخاب فایل از گوشی…", "Choose a file from the phone…"))
        files.forEach { items.add(it.first) }
        AlertDialog.Builder(this).setTitle(AppLang.t("موسیقی پس‌زمینه", "Background music"))
            .setItems(items.toTypedArray()) { _, which ->
                if (which == 0) pickMusic.launch("audio/*")
                else {
                    val f = files[which - 1]
                    setMusic(f.second.absolutePath, f.first)
                }
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null).showStyled()
        if (files.isEmpty()) toast(AppLang.t("آهنگی در استودیوی موسیقی نیست؛ می‌توانی از گوشی انتخاب کنی", "There is no song in the music studio; you can choose one from the phone"))
    }

    private fun showVolumeDialog() {
        val box = dialogBox()
        seekRow(box, AppLang.t("بلندی موسیقی", "Music volume"), 0, 200, musicVolume, AppLang.t("٪", "%")) { musicVolume = it }
        seekRow(box, AppLang.t("بلندی صدای اصلی فیلم", "Volume of the video's original sound"), 0, 200, origVolume, AppLang.t("٪", "%")) { origVolume = it }
        val fo = CheckBox(this).apply { text = AppLang.t("کم‌شدن تدریجی موسیقی در انتها", "Gradually lower the music at the end"); isChecked = musicFadeOut }
        fo.setOnCheckedChangeListener { _, on -> musicFadeOut = on }
        box.addView(fo)
        AlertDialog.Builder(this).setTitle(AppLang.t("بلندی صدا", "Volume")).setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton(AppLang.t("تمام", "Done"), null).showStyled()
    }

    private fun showWatermarkSourceDialog() {
        val ext = getExternalFilesDir(null) ?: filesDir
        val made = ArrayList<File>()
        val exts = listOf("png", "jpg", "jpeg", "webp")
        // خروجی‌های استودیوی عکس: فایل‌های image_text_* و sticker_* + پوشهٔ Stickers + «عکس‌های دریافتی من»
        ext.listFiles()?.filter { it.isFile && it.extension.lowercase(Locale.ROOT) in exts && (it.name.startsWith("image_text_") || it.name.startsWith("sticker_")) }?.let { made.addAll(it) }
        File(ext, "Stickers").listFiles()?.filter { it.isFile && it.extension.lowercase(Locale.ROOT) in exts }?.let { made.addAll(it) }
        File(filesDir, "ReceivedImages").listFiles()?.filter { it.isFile && it.extension.lowercase(Locale.ROOT) in exts }?.let { made.addAll(it) }
        made.sortByDescending { it.lastModified() }
        val items = ArrayList<String>()
        items.add(AppLang.t("انتخاب تصویر از گالری…", "Choose an image from the gallery…"))
        made.forEach { items.add(AppLang.t("ساخته‌شده: ${it.name}", "Created: ${it.name}")) }
        AlertDialog.Builder(this).setTitle(AppLang.t("تصویر لوگو (بهتر است PNG شفاف باشد)", "Logo image (a transparent PNG is best)"))
            .setItems(items.toTypedArray()) { _, which ->
                if (which == 0) pickWatermark.launch("image/*")
                else {
                    val f = made[which - 1]
                    val dst = File(File(cacheDir, "studio_inputs").apply { mkdirs() }, "wm_${System.currentTimeMillis()}.${f.extension}")
                    try { f.copyTo(dst, overwrite = true); setWatermark(dst.absolutePath) } catch (_: Exception) { toast(AppLang.t("کپی تصویر ناموفق بود", "Copying the image failed")) }
                }
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null).showStyled()
    }

    private fun showWatermarkDialog() {
        val box = dialogBox()
        addLabel(box, AppLang.t("مکان لوگو", "Logo position"))
        val names = listOf(AppLang.t("بالا - چپ", "Top - left"), AppLang.t("بالا - وسط", "Top - center"), AppLang.t("بالا - راست", "Top - right"), AppLang.t("وسط - چپ", "Middle - left"), AppLang.t("مرکز", "Center"), AppLang.t("وسط - راست", "Middle - right"), AppLang.t("پایین - چپ", "Bottom - left"), AppLang.t("پایین - وسط", "Bottom - center"), AppLang.t("پایین - راست", "Bottom - right"))
        spinner(box, names, wmPosition) { wmPosition = it }
        seekRow(box, AppLang.t("اندازه (درصد پهنای فیلم)", "Size (percent of the video's width)"), 5, 80, wmScale, AppLang.t("٪", "%")) { wmScale = it }
        seekRow(box, AppLang.t("شفافیت", "Opacity"), 10, 100, wmOpacity, AppLang.t("٪", "%")) { wmOpacity = it }
        AlertDialog.Builder(this).setTitle(AppLang.t("لوگو", "Logo")).setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton(AppLang.t("تمام", "Done"), null).showStyled()
    }

    // ---------------------------------------------------------------------------------
    // ساخت فیلم
    // ---------------------------------------------------------------------------------

    private fun setProcessingUiState(p: Boolean) {
        processingShown = p
        progressBar.visibility = if (p) View.VISIBLE else View.GONE
        statusText.visibility = if (p) View.VISIBLE else View.GONE
        cancelButton.visibility = if (p) View.VISIBLE else View.GONE
        startButton.isEnabled = !p
        backgroundButton.isEnabled = !p
        if (p) { progressBar.progress = 0; statusText.text = AppLang.t("در حال آماده‌سازی…", "Preparing…") }
    }

    private fun baseOptions(): VideoCommandBuilder.Options {
        val o = VideoCommandBuilder.Options()
        o.fontsDir = File(filesDir, "ffmpeg_fonts").absolutePath
        o.effectFilter = videoFx.filter
        o.effectSwapsDims = videoFx.id == "rot90"
        o.brightness = brightness
        o.contrast = contrast
        o.saturation = saturation
        o.rotate = rotate
        o.flipH = flipH
        o.flipV = flipV
        o.speed = speed
        o.trimStart = trimStart
        o.trimEnd = trimEnd
        o.fadeIn = fadeIn
        o.fadeOut = fadeOut
        o.watermarkPath = watermarkPath
        o.wmPosition = wmPosition
        o.wmScale = wmScale
        o.wmOpacity = wmOpacity
        o.musicPath = musicPath
        o.musicVolume = musicVolume
        o.origVolume = origVolume
        o.musicFadeOut = musicFadeOut
        o.removeOriginalAudio = removeOriginalAudio
        o.quality = qualityIndex
        o.targetShortSide = intArrayOf(0, 480, 720, 1080)[resolutionIndex.coerceIn(0, 3)]
        o.fps = intArrayOf(0, 24, 25, 30, 60)[fpsIndex.coerceIn(0, 4)]
        return o
    }

    private fun startBurning(background: Boolean) {
        if (videos.isEmpty()) { toast(AppLang.t("ابتدا فیلم انتخاب کن", "First choose a video")); return }
        if (SubtitleProcessingService.isRunning) {
            // قبلاً درخواست دوم بی‌صدا نادیده گرفته می‌شد و صفحه برای همیشه «در حال پردازش» می‌ماند
            toast(AppLang.t("یک پردازش دیگر هنوز در جریان است؛ تا پایانش صبر کن یا لغوش کن", "Another process is still running; wait for it to finish or cancel it"))
            setProcessingUiState(true)
            return
        }
        val hasAnyEdit = subtitleLines.isNotEmpty() || videoFx.id != "none" || brightness != 0 || contrast != 100 ||
            saturation != 100 || rotate != 0 || flipH || flipV || speed != 1.0 || trimStart > 0 || trimEnd > 0 ||
            fadeIn || fadeOut || musicPath != null || watermarkPath != null || removeOriginalAudio ||
            resolutionIndex != 0 || fpsIndex != 0
        if (!hasAnyEdit) { toast(AppLang.t("حداقل یک زیرنویس یا یک ویرایش (افکت، موسیقی، لوگو، ...) اضافه کن", "Add at least one subtitle or one edit (effect, music, logo, ...)")); return }
        try {
            prepareSelectedFontForFfmpeg()
            val ancient = ancientFamilyIfNeeded()
            val outDir = (getExternalFilesDir("subtitled_videos") ?: filesDir).apply { mkdirs() }
            // اگر جای خالی کم باشد، FFmpeg وسط کار با خطای مبهم متوقف می‌شد
            val needBytes = videos.sumOf { File(it.path).length() } * 2L + 50L * 1024 * 1024
            if (outDir.usableSpace < needBytes) {
                toast(AppLang.t("فضای خالی گوشی کافی نیست (حدود ${fa((needBytes / 1048576L).toInt())} مگابایت لازم است)", "The phone doesn't have enough free space (about ${fa((needBytes / 1048576L).toInt())} MB is needed)"))
                return
            }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val jobs = ArrayList<VideoJob>()
            videos.forEachIndexed { k, v ->
                val opts = baseOptions()
                // اندازهٔ تصویر پس از چرخش، برای ساخت فایل زیرنویس با ابعاد درست
                var w = v.width
                var h = v.height
                if ((rotate == 90 || rotate == 270) xor (videoFx.id == "rot90")) { val t = w; w = h; h = t }
                val srcLen = VideoCommandBuilder.sourceLength(v.duration, opts)
                val shifted = subtitleLines.mapNotNull { l ->
                    val s = l.startSeconds - trimStart
                    val e = l.endSeconds - trimStart
                    if (e <= 0.0 || s >= srcLen) null else SubtitleLine(l.text, max(0.0, s), min(srcLen, e))
                }.filter { it.endSeconds > it.startSeconds }
                if (shifted.isNotEmpty()) {
                    val ass = File(cacheDir, "subtitle_${System.currentTimeMillis()}_$k.ass")
                    AssSubtitleBuilder.writeToFile(AssSubtitleBuilder.build(shifted, fontFamilyName, style, ancient, w, h, measureForAss()), ass)
                    opts.assPath = ass.absolutePath
                }
                val out = File(outDir, "video_subtitled_$stamp" + (if (videos.size > 1) "_${k + 1}" else "") + ".mp4").absolutePath
                jobs.add(VideoJob(v.path, out, v.duration, v.hasAudio, v.width, v.height, opts))
            }
            val intent = Intent(this, SubtitleProcessingService::class.java).apply {
                action = SubtitleProcessingService.ACTION_START
                putExtra(SubtitleProcessingService.EXTRA_JOBS, jobs)
            }
            ContextCompat.startForegroundService(this, intent)
            setProcessingUiState(true)
            if (background) {
                toast(AppLang.t("پردازش در پس‌زمینه شروع شد؛ پیشرفت را در اعلان ببین", "Processing started in the background; see the progress in the notification"))
                finish()
            }
        } catch (e: Exception) {
            toast(AppLang.t("شروع پردازش ناموفق بود: ${e.message}", "Starting the process failed: ${e.message}"))
            setProcessingUiState(false)
        }
    }

    override fun onStart() {
        super.onStart()
        visibleNow = true
    }

    override fun onResume() {
        super.onResume()
        refreshTvRadioButton()
        // اگر پردازش در پس‌زمینه ادامه داشته و کاربر برگشته، صفحه باید وضعیت واقعی را نشان دهد
        val running = SubtitleProcessingService.isRunning
        if (running != processingShown) {
            setProcessingUiState(running)
            if (running) statusText.text = AppLang.t("پردازش در جریان است…", "Processing is in progress…")
        }
    }

    override fun onStop() {
        visibleNow = false
        saveDraft()
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAutoSrtIntent(intent)
    }

    /** نتیجهٔ استخراج خودکار که از اعلان آمده (صفحهٔ استخراج برای برگرداندن نتیجه باز نشده بود). */
    private fun handleAutoSrtIntent(i: Intent?) {
        if (i == null) return
        // فیلمِ فرستاده‌شده از ضبط شبکه یا «تبدیل چندرسانه به متن»
        i.getStringExtra(EXTRA_VIDEO_PATH)?.let { vp ->
            i.removeExtra(EXTRA_VIDEO_PATH)
            val f = java.io.File(vp)
            if (f.isFile) {
                try {
                    loadVideos(listOf(androidx.core.content.FileProvider.getUriForFile(this, "$packageName.fileprovider", f)))
                } catch (_: Exception) {
                    toast(AppLang.t("فیلم را نتوانستم باز کنم؛ از «انتخاب فیلم» بردارید.", "Couldn't open the video; pick it with “Choose video”."))
                }
            }
        }
        val path = i.getStringExtra(EXTRA_AUTO_SRT) ?: return
        i.removeExtra(EXTRA_AUTO_SRT)
        if (i.getBooleanExtra(EXTRA_AUTO_BURN, false)) {
            i.removeExtra(EXTRA_AUTO_BURN)
            pendingAutoBurn = true
        }
        applyAutoSrt(path)
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        previewColorAnim?.cancel()
        try { unregisterReceiver(receiver) } catch (_: Exception) {}
        super.onDestroy()
    }
}
