package com.example.persianfontkeyboard

import android.app.PictureInPictureParams
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.provider.Settings
import android.text.InputType
import android.util.Rational
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import com.example.persianfontkeyboard.translate.LiveTranslateController
import com.example.persianfontkeyboard.translate.SubtitleLookup
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * پلیر پیشرفتهٔ «پخش زنده فیلم» (بر پایهٔ ExoPlayer / Media3).
 *
 * منبع‌ها: لینک زنده (استریم)، فایل گوشی (content://)، فایل کتابخانه، و «دانلودِ در جریان یا کامل‌شده» (MODE_TASK)
 * که با [GrowingFileDataSource] همزمان با دانلود پخش می‌شود.
 *
 * امکانات: مینی‌پلیر (تصویر در تصویر)، سرعت ۰٫۲۵× تا ۴×، تمام‌صفحه و چرخش خودکار (متصل به «همگام‌سازی چرخش» برنامه)،
 * زیرنویس از گوشی یا لینک مستقیم (با فونت برنامه، هماهنگی زمان و اندازه)، کیفیت پخش و زبان صدا،
 * ایماءِ لمسی (دوبار لمس، روشنایی، صدا، پیمایش، نگه‌داشتن برای ۲×)، قفل صفحه، تایمر خواب، ادامه از آخرین نقطه،
 * نوار دانلود با توقف/ادامه/لغو، ذخیره در گالری و اشتراک‌گذاری.
 */
@OptIn(UnstableApi::class)
class LiveMoviePlayerActivity : AppCompatActivity(), MovieDownloadManager.Listener {

    companion object {
        const val EXTRA_MODE = "mode"
        const val MODE_STREAM = "stream"
        const val MODE_URI = "uri"
        const val MODE_FILE = "file"
        const val MODE_TASK = "task"
        const val EXTRA_URL = "url"
        const val EXTRA_URI = "uri_value"
        const val EXTRA_FILE = "file_path"
        const val EXTRA_TASK_ID = "task_id"
        const val EXTRA_TITLE = "movieTitle"
        const val EXTRA_HEADERS = "headers"
        /** لینک اصلیِ صفحه (یوتیوب، آپارات، …) وقتی EXTRA_URL لینک استخراج‌شده است؛ برای استخراج دوباره پس از انقضا. */
        const val EXTRA_ORIGIN = "origin_url"
        const val EXTRA_PLAYLIST = "playlist"
        const val EXTRA_INDEX = "playlist_index"

        private const val PREFS = "live_movie"
        private const val UA = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120 Mobile Safari/537.36"
        private const val MAX_SUBTITLE_BYTES = 5 * 1024 * 1024
    }

    private class VideoOpt(val width: Int, val height: Int, val bitrate: Int, val group: Tracks.Group, val index: Int, val selected: Boolean)

    // ---------- منبع ----------
    private var mode = MODE_STREAM
    private var movieTitle = ""
    private var streamUrl: String? = null
    private var sourceUri: Uri? = null
    private var sourceFile: File? = null
    private var task: MovieDownload? = null
    private var headersText = ""
    private var headers: Map<String, String> = emptyMap()
    private var originUrl: String? = null
    private var resolveTried = false
    private var httpFactory: DefaultHttpDataSource.Factory? = null
    private var playlist: List<File> = emptyList()
    private var playIndex = 0
    private var growing = false
    private var sourceKey = ""

    // ---------- پخش ----------
    private var player: ExoPlayer? = null
    private lateinit var playerView: PlayerView
    private var videoW = 0
    private var videoH = 0
    private var speed = 1f
    private var holdSpeed = false
    private var firstFrame = false
    private var bufferingSince = 0L
    private var hintShown = false
    private var resizeIndex = 0
    private var loopOn = false
    private var fullscreen = false
    private var locked = false
    private var controlsVisible = true
    private var inPip = false
    private var dragging = false
    private var errorDialog: AlertDialog? = null

    // ---------- امکانات مشترک با «پخش زنده شبکه‌های تلویزیونی و رادیویی» ----------
    private class CastTarget(val url: String, val title: String, val mime: String?)
    private var cast: StreamCast? = null
    private val castLan = CastLanServer()
    private var castTarget: CastTarget? = null
    private var audioOnly = false
    private var dataSaver = false
    private var netRetries = 0
    private var recStartedHere = false
    private var lastHighlightStamp = 0

    /** پایان ضبط (ضبط از همین پخش‌کننده): پیشنهاد «ساخت زیرنویس / دوبله». */
    private val recListener = object : StreamRecorder.Listener {
        override fun onRecorderChanged(state: StreamRecorder.State, file: File?, error: String?) {
            refreshTitle()
            if (error != null) toast(error)
            if (state == StreamRecorder.State.IDLE) {
                val mine = recStartedHere
                recStartedHere = false
                if (mine && file != null && !isFinishing) {
                    toast(AppLang.t("ضبط ذخیره شد", "Recording saved"))
                    RecordFollowUp.showDialog(this@LiveMoviePlayerActivity, file)
                }
            }
        }
    }

    // ---------- زیرنویس ----------
    private var subLines: List<SubtitleLine> = emptyList()
    private var subDelaySec = 0.0
    private var subSizeSp = 18f
    private var subOn = true

    // ---------- ترجمهٔ زنده (موتور ترجمهٔ فرهنگ واژگان) ----------
    private lateinit var live: LiveTranslateController

    // ---------- صدای دوبله / صدای افزوده ----------
    private lateinit var mixer: com.example.persianfontkeyboard.mediatext.ExtraAudioMixer
    private lateinit var dubUi: com.example.persianfontkeyboard.mediatext.DubUi
    private val pickDub = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) dubUi.onPicked(uri, displayNameOf(uri))
    }

    // ---------- نماها ----------
    private lateinit var rootFrame: FrameLayout
    private lateinit var gestureLayer: View
    private lateinit var subtitleView: TextView
    private lateinit var topBar: LinearLayout
    private lateinit var bottomBar: LinearLayout
    private lateinit var titleView: TextView
    private lateinit var seek: SeekBar
    private lateinit var timeCur: TextView
    private lateinit var timeDur: TextView
    private lateinit var btnPlay: ImageButton
    private lateinit var btnSpeed: TextView
    private lateinit var btnRotate: TextView
    private lateinit var btnFull: TextView
    private lateinit var spinner: ProgressBar
    private lateinit var centerLabel: TextView
    private lateinit var unlockBtn: TextView
    private lateinit var hintBar: LinearLayout
    private lateinit var hintText: TextView
    private lateinit var dlRow: LinearLayout
    private lateinit var dlText: TextView
    private lateinit var dlBar: ProgressBar
    private lateinit var dlToggle: Button
    private lateinit var dlCancel: Button
    private lateinit var btnPrev: TextView
    private lateinit var btnNext: TextView
    private lateinit var previewImage: android.widget.ImageView

    // پیش‌نمایش تصویر هنگام کشیدن نوار پیشرفت
    private val previewExec = java.util.concurrent.Executors.newSingleThreadExecutor()
    private var retriever: android.media.MediaMetadataRetriever? = null
    @Volatile private var retrieverFailed = false
    private val previewBusy = java.util.concurrent.atomic.AtomicBoolean(false)
    @Volatile private var pendingPreviewMs = -1L

    private val handler = Handler(Looper.getMainLooper())
    private var tickCount = 0
    private var sleepRunnable: Runnable? = null

    private val hideRunnable = Runnable { if (!dragging && player?.isPlaying == true) setControlsVisible(false) }
    private val tick = object : Runnable {
        override fun run() {
            onTick()
            handler.postDelayed(this, 200)
        }
    }

    private val pickSubtitle = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) loadSubtitleFromUri(uri)
    }

    // ------------------------------------------------------------------ چرخهٔ حیات

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        MovieDownloadManager.ensure(this)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        @Suppress("DEPRECATION")
        run {
            window.statusBarColor = Color.TRANSPARENT
            window.navigationBarColor = Color.TRANSPARENT
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= 28) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        if (!readIntent()) {
            finish()
            return
        }
        speed = getSharedPreferences(PREFS, Context.MODE_PRIVATE).getFloat("speed", 1f).coerceIn(0.25f, 4f)
        subSizeSp = getSharedPreferences(PREFS, Context.MODE_PRIVATE).getFloat("sub_size", 18f).coerceIn(10f, 40f)
        buildUi()
        MovieDownloadManager.addListener(this)
        live = LiveTranslateController(
            this, { player }, { subLines }, { subDelaySec }, { keyHash() },
            { bytes, name -> onSubtitleBytes(bytes, name) }, { toast(it) }
        )
        // هدرهای لینک (Referer، …) برای خواندن جدای صدا هنگام ترجمه/دوبله (مثل پخش‌کنندهٔ تلویزیون و رادیو)
        live.requestHeaders = headers.takeIf { it.isNotEmpty() }
        mixer = com.example.persianfontkeyboard.mediatext.ExtraAudioMixer(this, { player }, { keyHash() }, { toast(it) })
        dubUi = com.example.persianfontkeyboard.mediatext.DubUi(
            this, mixer,
            { pickDub.launch(arrayOf("audio/*", "video/*", "application/octet-stream")) },
            { dubVideoRef() }, { player?.duration?.takeIf { it > 0 } ?: 0L }, { keyHash() }, { live.dubSource() }
        )
        initPlayer()
        mixer.load()
        live.onPlayerReady()
        restoreSavedSubtitle()
        live.onSubtitleChanged(subLines)
        handler.post(tick)
        applyOrientationPolicy(resources.configuration)
        setupCast()
        StreamRecorder.addListener(recListener)
        warnIfMetered()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        MovieDownloadManager.removeListener(this)
        errorDialog?.dismiss()
        StreamRecorder.removeListener(recListener)
        saveProgress()
        try { if (cast?.casting == true) cast?.stopMedia() } catch (_: Throwable) { }
        try { cast?.release() } catch (_: Throwable) { }
        cast = null
        castLan.stop()
        live.release()
        mixer.release()
        player?.release()
        player = null
        previewExec.shutdownNow()
        try { retriever?.release() } catch (_: Exception) {}
        super.onDestroy()
    }

    override fun onStop() {
        super.onStop()
        saveProgress()
        // بستنِ پنجرهٔ مینی‌پلیر هم onStop را صدا می‌زند؛ آن‌جا باید پخش تمام شود
        if (!audioOnly || inPip) player?.pause()
        if (inPip) finish()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyOrientationPolicy(newConfig)
    }

    private var openingScreen = false

    /**
     * انتخاب فایل از گوشی، تنظیمات و اشتراک‌گذاری هم onUserLeaveHint را صدا می‌زنند. بدون این پرچم،
     * پخش‌کننده هنگام انتخاب فایل مینی‌پلیر می‌شد و با onStop بسته می‌شد.
     */
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        openingScreen = true
        resumeOnReturn = player?.playWhenReady == true
        super.startActivityForResult(intent, requestCode, options)
    }

    private var resumeOnReturn = false

    override fun onResume() {
        super.onResume()
        if (openingScreen && resumeOnReturn) player?.play()
        openingScreen = false
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (openingScreen) return
        if (player?.isPlaying == true && !locked && !audioOnly && getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("auto_mini", true)) {
            enterMini(silent = true)
        }
    }

    @Suppress("NewApi")
    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip = isInPictureInPictureMode
        topBar.visibility = if (inPip) View.GONE else View.VISIBLE
        bottomBar.visibility = if (inPip) View.GONE else View.VISIBLE
        subtitleView.translationY = 0f
        if (!inPip) {
            setControlsVisible(true)
            if (!castOn()) player?.play()
        }
    }

    // ------------------------------------------------------------------ ورودی

    private fun readIntent(): Boolean {
        mode = intent.getStringExtra(EXTRA_MODE) ?: MODE_STREAM
        movieTitle = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        headersText = intent.getStringExtra(EXTRA_HEADERS).orEmpty()
        when (mode) {
            MODE_STREAM -> {
                streamUrl = intent.getStringExtra(EXTRA_URL)
                if (streamUrl.isNullOrBlank()) return false
                sourceKey = "url:$streamUrl"
                originUrl = intent.getStringExtra(EXTRA_ORIGIN)?.takeIf { it.isNotBlank() }
                // اگر همزمان دانلود هم در جریان است (مثلاً m3u8)، نوار دانلود نشان داده می‌شود
                intent.getStringExtra(EXTRA_TASK_ID)?.let { task = MovieDownloadManager.get(it) }
            }
            MODE_URI -> {
                sourceUri = intent.getStringExtra(EXTRA_URI)?.let { Uri.parse(it) } ?: return false
                sourceKey = "uri:$sourceUri"
            }
            MODE_FILE -> {
                val f = File(intent.getStringExtra(EXTRA_FILE) ?: return false)
                if (!f.exists()) {
                    toast(AppLang.t("فایل فیلم پیدا نشد", "The movie file was not found"))
                    return false
                }
                sourceFile = f
                intent.getStringArrayExtra(EXTRA_PLAYLIST)?.let { arr ->
                    playlist = arr.map { File(it) }.filter { it.exists() }
                    playIndex = playlist.indexOfFirst { it.absolutePath == f.absolutePath }.coerceAtLeast(0)
                }
                if (movieTitle.isBlank()) movieTitle = f.nameWithoutExtension
                sourceKey = "file:${f.absolutePath}"
            }
            MODE_TASK -> {
                val t = MovieDownloadManager.get(intent.getStringExtra(EXTRA_TASK_ID) ?: return false)
                if (t == null) {
                    toast(AppLang.t("این دانلود دیگر وجود ندارد", "This download no longer exists"))
                    return false
                }
                task = t
                headersText = t.headers
                if (movieTitle.isBlank()) movieTitle = t.title
                sourceKey = "url:${t.source}"
            }
            else -> return false
        }
        headers = MovieFormat.parseHeaders(headersText)
        if (movieTitle.isBlank()) movieTitle = streamUrl?.let { MovieFormat.titleFromUrl(it) } ?: AppLang.t("فیلم", "Movie")
        return true
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun num(s: String) = TehranTime.faDigits(s)
    private fun fa() = !AppLang.isEnglish
    private fun prefs() = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun keyHash(): String = Integer.toHexString(sourceKey.hashCode())

    // ------------------------------------------------------------------ ساخت صفحه

    private fun currentAppTypeface(): Typeface = try {
        FontManager.getSelectedDesignFontFile(this)?.let { FontManager.createTypeface(this, it) } ?: Typeface.DEFAULT
    } catch (_: Exception) {
        Typeface.DEFAULT
    }

    private fun ctrlText(text: String, size: Float = 18f, onClick: () -> Unit): TextView = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        setPadding(dp(4), dp(8), dp(4), dp(8))
        setOnClickListener { onClick(); scheduleHide() }
    }

    private fun ctrlImage(res: Int, desc: String, onClick: () -> Unit): ImageButton = ImageButton(this).apply {
        setImageResource(res)
        contentDescription = desc
        setBackgroundColor(Color.TRANSPARENT)
        setColorFilter(Color.WHITE)
        setOnClickListener { onClick(); scheduleHide() }
    }

    private fun buildUi() {
        rootFrame = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }

        playerView = PlayerView(this).apply {
            useController = false
            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            setShutterBackgroundColor(Color.BLACK)
            setKeepContentOnPlayerReset(true)
            subtitleView?.apply {
                setApplyEmbeddedStyles(false)
                setStyle(CaptionStyleCompat(Color.WHITE, Color.TRANSPARENT, Color.TRANSPARENT, CaptionStyleCompat.EDGE_TYPE_OUTLINE, Color.BLACK, currentAppTypeface()))
            }
        }
        rootFrame.addView(playerView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        gestureLayer = View(this)
        rootFrame.addView(gestureLayer, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        setupGestures()

        subtitleView = TextView(this).apply {
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            textSize = subSizeSp
            typeface = currentAppTypeface()
            textDirection = View.TEXT_DIRECTION_ANY_RTL
            setShadowLayer(6f, 0f, 0f, Color.BLACK)
            setPadding(dp(10), dp(4), dp(10), dp(4))
            background = GradientDrawable().apply { setColor(0x66000000); cornerRadius = dp(6).toFloat() }
            visibility = View.GONE
        }
        rootFrame.addView(subtitleView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = dp(28)
            leftMargin = dp(24)
            rightMargin = dp(24)
        })

        spinner = ProgressBar(this).apply { visibility = View.GONE }
        rootFrame.addView(spinner, FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER))

        centerLabel = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 20f
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(10), dp(16), dp(10))
            background = GradientDrawable().apply { setColor(0x99000000.toInt()); cornerRadius = dp(10).toFloat() }
            visibility = View.GONE
        }
        rootFrame.addView(centerLabel, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))

        previewImage = android.widget.ImageView(this).apply {
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.BLACK)
            setPadding(dp(2), dp(2), dp(2), dp(2))
            visibility = View.GONE
        }
        rootFrame.addView(previewImage, FrameLayout.LayoutParams(dp(180), dp(101), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(130) })

        buildTopBar()
        buildBottomBar()
        buildHintBar()

        unlockBtn = TextView(this).apply {
            text = AppLang.t("🔓 باز کردن قفل", "🔓 Unlock")
            setTextColor(Color.WHITE)
            textSize = 15f
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = GradientDrawable().apply { setColor(0xAA000000.toInt()); cornerRadius = dp(20).toFloat() }
            visibility = View.GONE
            setOnClickListener { setLocked(false) }
        }
        rootFrame.addView(unlockBtn, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL or Gravity.START).apply {
            leftMargin = dp(24)
        })

        ViewCompat.setOnApplyWindowInsetsListener(rootFrame) { _, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            topBar.setPadding(dp(8) + b.left, dp(6) + b.top, dp(8) + b.right, dp(14))
            bottomBar.setPadding(dp(10) + b.left, dp(14), dp(10) + b.right, dp(8) + b.bottom)
            insets
        }
        setContentView(rootFrame)
        updatePlayButton()
        updateRotateLabel()
        updateSpeedLabel()
    }

    private fun buildTopBar() {
        topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xCC000000.toInt(), 0x00000000))
        }
        topBar.addView(ctrlText("✕", 20f) { finish() }, LinearLayout.LayoutParams(dp(44), dp(44)))
        titleView = TextView(this).apply {
            text = movieTitle
            setTextColor(Color.WHITE)
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setSingleLine(true)
            ellipsize = android.text.TextUtils.TruncateAt.END
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG
            setPadding(dp(6), 0, dp(6), 0)
        }
        topBar.addView(titleView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        btnPrev = ctrlText("⏮", 18f) { playAt(playIndex - 1) }
        btnNext = ctrlText("⏭", 18f) { playAt(playIndex + 1) }
        if (playlist.size <= 1) { btnPrev.visibility = View.GONE; btnNext.visibility = View.GONE }
        topBar.addView(btnPrev, LinearLayout.LayoutParams(dp(40), dp(44)))
        topBar.addView(btnNext, LinearLayout.LayoutParams(dp(40), dp(44)))
        topBar.addView(ctrlText("⧉", 20f) { enterMini(silent = false) }, LinearLayout.LayoutParams(dp(44), dp(44)))
        topBar.addView(ctrlText("🔒", 18f) { setLocked(true) }, LinearLayout.LayoutParams(dp(44), dp(44)))
        topBar.addView(ctrlText("⋮", 22f) { showMoreMenu() }, LinearLayout.LayoutParams(dp(44), dp(44)))
        rootFrame.addView(topBar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP))
    }

    private fun buildBottomBar() {
        bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, intArrayOf(0xCC000000.toInt(), 0x00000000))
        }
        // نوار دانلود (فقط وقتی دانلودی در کار است)
        dlRow = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        dlText = TextView(this).apply { setTextColor(Color.WHITE); textSize = 12f }
        dlRow.addView(dlText)
        val dlLine = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        dlBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 1000 }
        dlLine.addView(dlBar, LinearLayout.LayoutParams(0, dp(8), 1f))
        dlToggle = Button(this).apply {
            textSize = 11f
            minWidth = 0; minimumWidth = 0
            setOnClickListener { task?.let { t -> onDlToggle(t) }; scheduleHide() }
        }
        dlLine.addView(dlToggle, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(38)))
        dlCancel = Button(this).apply {
            textSize = 11f
            minWidth = 0; minimumWidth = 0
            text = AppLang.t("✕ لغو", "✕ Cancel")
            setOnClickListener { task?.let { t -> confirmCancelDownload(t) } }
        }
        dlLine.addView(dlCancel, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(38)))
        dlRow.addView(dlLine)
        bottomBar.addView(dlRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(4) })

        val seekRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_LTR }
        timeCur = TextView(this).apply { setTextColor(Color.WHITE); textSize = 12f; text = "0:00" }
        seekRow.addView(timeCur)
        seek = SeekBar(this).apply {
            max = 1000
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
                        val d = curDur()
                        if (d > 0) {
                            timeCur.text = num(MovieFormat.clock(d * progress / 1000))
                            requestPreview(d * progress / 1000)
                        }
                    }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) { dragging = true; handler.removeCallbacks(hideRunnable) }
                override fun onStopTrackingTouch(sb: SeekBar?) {
                    dragging = false
                    previewImage.visibility = View.GONE
                    val d = curDur()
                    if (d > 0) seekToMs(d * (sb?.progress ?: 0) / 1000)
                    scheduleHide()
                }
            })
        }
        seekRow.addView(seek, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        timeDur = TextView(this).apply { setTextColor(Color.WHITE); textSize = 12f; text = "0:00" }
        seekRow.addView(timeDur)
        bottomBar.addView(seekRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_LTR }
        val w = LinearLayout.LayoutParams(0, dp(46), 1f)
        row.addView(ctrlImage(android.R.drawable.ic_media_rew, AppLang.t("۱۰ ثانیه عقب", "Back 10 seconds")) { seekBy(-10_000) }, w)
        btnPlay = ctrlImage(android.R.drawable.ic_media_play, AppLang.t("پخش / مکث", "Play / Pause")) { togglePlay() }
        row.addView(btnPlay, LinearLayout.LayoutParams(0, dp(46), 1f))
        row.addView(ctrlImage(android.R.drawable.ic_media_ff, AppLang.t("۱۰ ثانیه جلو", "Forward 10 seconds")) { seekBy(10_000) }, LinearLayout.LayoutParams(0, dp(46), 1f))
        btnSpeed = ctrlText("1×", 15f) { showSpeedDialog() }
        row.addView(btnSpeed, LinearLayout.LayoutParams(0, dp(46), 1f))
        row.addView(ctrlText("CC", 15f) { showSubtitleMenu() }, LinearLayout.LayoutParams(0, dp(46), 1f))
        btnRotate = ctrlText("🔄", 18f) { toggleAutoRotate() }
        row.addView(btnRotate, LinearLayout.LayoutParams(0, dp(46), 1f))
        btnFull = ctrlText("⛶", 20f) { toggleFullscreen() }
        row.addView(btnFull, LinearLayout.LayoutParams(0, dp(46), 1f))
        bottomBar.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        rootFrame.addView(bottomBar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
    }

    private fun buildHintBar() {
        hintBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = GradientDrawable().apply { setColor(0xDD202020.toInt()); cornerRadius = dp(12).toFloat() }
            visibility = View.GONE
        }
        hintText = TextView(this).apply { setTextColor(Color.WHITE); textSize = 13f }
        hintBar.addView(hintText)
        val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val toStream = Button(this).apply {
            textSize = 12f
            text = AppLang.t("تبدیل به پخش زنده", "Switch to live play")
            setOnClickListener { switchToStream() }
        }
        val wait = Button(this).apply {
            textSize = 12f
            text = AppLang.t("صبر می‌کنم", "I'll wait")
            setOnClickListener { hintBar.visibility = View.GONE }
        }
        r.addView(toStream, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        r.addView(wait, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        hintBar.addView(r)
        hintBar.tag = toStream
        rootFrame.addView(hintBar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER).apply {
            leftMargin = dp(20); rightMargin = dp(20)
        })
    }

    // ------------------------------------------------------------------ پلیر

    private fun buildPlayer(): ExoPlayer {
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(userAgentFor(headers))
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(20_000)
            .setReadTimeoutMs(30_000)
            .setDefaultRequestProperties(headers)
        httpFactory = http
        val factory = DefaultMediaSourceFactory(DefaultDataSource.Factory(this, http))
        return ExoPlayer.Builder(this, live.renderersFactory(this).setEnableDecoderFallback(true))
            .setMediaSourceFactory(factory)
            .build()
    }

    private fun initPlayer() {
        val p = buildPlayer()
        player = p
        playerView.player = p
        p.addListener(listener)
        p.setPlaybackSpeed(speed)
        p.repeatMode = if (loopOn) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        startSource(p, savedPosition())
        p.playWhenReady = true
        p.prepare()
    }

    /** منبع مناسب را روی پلیر می‌گذارد. */
    private fun startSource(p: ExoPlayer, startMs: Long) {
        val t = task
        when {
            t != null && t.state == DlState.COMPLETED && t.finalPath?.let { File(it).exists() } == true -> {
                growing = false
                p.setMediaItem(MediaItem.fromUri(Uri.fromFile(File(t.finalPath!!))), startMs)
            }
            t != null && mode == MODE_TASK -> {
                growing = true
                val src = ProgressiveMediaSource.Factory(GrowingDataSourceFactory())
                    .createMediaSource(MediaItem.fromUri(GrowingFileDataSource.uriFor(t)))
                p.setMediaSource(src, startMs)
            }
            sourceFile != null -> {
                growing = false
                p.setMediaItem(MediaItem.fromUri(Uri.fromFile(sourceFile!!)), startMs)
            }
            sourceUri != null -> {
                growing = false
                p.setMediaItem(MediaItem.fromUri(sourceUri!!), startMs)
            }
            else -> {
                growing = false
                val url = streamUrl.orEmpty()
                val b = MediaItem.Builder().setUri(url)
                if (MovieFormat.isHls(url)) b.setMimeType(MimeTypes.APPLICATION_M3U8)
                else if (MovieFormat.isDash(url)) b.setMimeType(MimeTypes.APPLICATION_MPD)
                p.setMediaItem(b.build(), startMs)
            }
        }
    }

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(state: Int) {
            if (state == Player.STATE_READY) netRetries = 0
            updateBuffering()
            updatePlayButton()
            if (state == Player.STATE_ENDED) {
                prefs().edit().remove("pos_${keyHash()}").apply()
                if (playlist.size > 1 && playIndex < playlist.size - 1) playAt(playIndex + 1) else setControlsVisible(true)
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            updatePlayButton()
            if (isPlaying) scheduleHide() else handler.removeCallbacks(hideRunnable)
        }

        override fun onRenderedFirstFrame() {
            firstFrame = true
            hintBar.visibility = View.GONE
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            videoW = videoSize.width
            videoH = videoSize.height
            updatePipParams()
        }

        override fun onPlayerError(error: PlaybackException) {
            showError(error)
        }
    }

    private fun savedPosition(): Long {
        val t = task
        if (t != null && t.state != DlState.COMPLETED && t.totalBytes > 0 && t.downloadedBytes < t.totalBytes / 2) return 0L
        val pos = prefs().getLong("pos_${keyHash()}", 0L)
        if (pos > 5000) {
            toast(AppLang.t("ادامه از ${num(MovieFormat.clock(pos - 2000))}", "Resuming from ${MovieFormat.clock(pos - 2000)}"))
            return pos - 2000
        }
        return 0L
    }

    private fun saveProgress() {
        val p = player ?: return
        val pos = if (castOn()) curPos() else p.currentPosition
        val dur = if (castOn()) curDur() else p.duration
        val e = prefs().edit()
        if (dur > 0 && pos > dur - 10_000) e.remove("pos_${keyHash()}") else if (pos > 5000) e.putLong("pos_${keyHash()}", pos)
        e.apply()
    }

    private fun togglePlay() {
        if (castOn()) { cast?.remoteToggle(); return }
        val p = player ?: return
        if (p.playbackState == Player.STATE_ENDED) {
            p.seekTo(0)
            p.play()
        } else if (p.isPlaying) p.pause() else p.play()
    }

    private fun seekBy(deltaMs: Long) {
        if (player == null) return
        seekToMs(curPos() + deltaMs)
        showCenter((if (deltaMs > 0) "▶▶ " else "◀◀ ") + num((Math.abs(deltaMs) / 1000).toString()) + AppLang.t(" ثانیه", " s"))
    }

    /** حد قابل‌پرش هنگام دانلود (میلی‌ثانیه)؛ ‎-1 یعنی بدون محدودیت. */
    private fun downloadedLimitMs(): Long {
        val t = task ?: return -1L
        if (!growing || t.state == DlState.COMPLETED || t.totalBytes <= 0 || t.segs != null) return -1L
        val dur = player?.duration ?: return -1L
        if (dur <= 0) return -1L
        return (dur * (t.downloadedBytes.toDouble() / t.totalBytes) - 4000).toLong().coerceAtLeast(0L)
    }

    private fun seekToMs(target: Long) {
        val p = player ?: return
        var t = target.coerceAtLeast(0L)
        val dur = curDur()
        if (dur != C.TIME_UNSET && dur > 0) t = t.coerceAtMost(dur)
        val limit = downloadedLimitMs()
        if (limit >= 0 && t > limit) {
            t = limit
            Toast.makeText(this, AppLang.t("فقط تا بخش دانلودشده می‌توان رفت", "You can only go as far as the downloaded part"), Toast.LENGTH_SHORT).show()
        }
        if (castOn()) cast?.remoteSeekTo(t) else p.seekTo(t)
    }

    private fun setSpeed(s: Float) {
        speed = (Math.round(s.coerceIn(0.25f, 4f) * 100f) / 100f)
        player?.setPlaybackSpeed(speed)
        prefs().edit().putFloat("speed", speed).apply()
        updateSpeedLabel()
    }

    private fun updateSpeedLabel() { btnSpeed.text = num(MovieFormat.speedLabel(speed)) }

    private fun updatePlayButton() {
        val playing = if (castOn()) cast?.remoteIsPlaying() == true else player?.isPlaying == true
        btnPlay.setImageResource(if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play)
    }

    private fun updateBuffering() {
        val p = player ?: return
        val buffering = p.playbackState == Player.STATE_BUFFERING
        spinner.visibility = if (buffering) View.VISIBLE else View.GONE
        if (buffering) { if (bufferingSince == 0L) bufferingSince = System.currentTimeMillis() } else bufferingSince = 0L
    }

    // ------------------------------------------------------------------ ضرباهنگ

    private fun onTick() {
        val p = player ?: return
        tickCount++
        val casting = castOn()
        val dur = if (casting) curDur() else p.duration
        val pos = if (casting) curPos() else p.currentPosition
        if (!dragging && !inPip) {
            if (dur > 0) {
                seek.progress = (pos * 1000 / dur).toInt().coerceIn(0, 1000)
                val t = task
                seek.secondaryProgress = if (growing && t != null && t.state != DlState.COMPLETED && t.totalBytes > 0)
                    ((t.downloadedBytes.toDouble() / t.totalBytes) * 1000).toInt().coerceIn(0, 1000)
                else if (casting) 0 else (p.bufferedPosition * 1000 / dur).toInt().coerceIn(0, 1000)
                timeDur.text = num(MovieFormat.clock(dur))
            }
            timeCur.text = num(MovieFormat.clock(pos))
        }
        // هنگام ارسال به تلویزیون، زیرنویس/ترجمهٔ گوشی با موقعیت خودِ پلیر گوشی (متوقف) می‌ماند
        updateSubtitle(p.currentPosition / 1000.0)
        mixer.tick()
        updateDownloadRow()
        if (tickCount % 25 == 0) saveProgress()
        checkGrowingHint()
        if (casting) updatePlayButton()
        if (tickCount % 5 == 0) refreshTitle()
    }

    /** پخش همزمان گیر کرده؟ (مثلاً mp4 که اطلاعات آغازینش در انتهای فایل است) */
    private fun checkGrowingHint() {
        if (hintShown || !growing || firstFrame) return
        val t = task ?: return
        if (t.state != DlState.DOWNLOADING) return
        if (bufferingSince > 0 && System.currentTimeMillis() - bufferingSince > 15_000) {
            hintShown = true
            hintText.text = AppLang.t(
                "پخش شروع نشد. ممکن است ساختار این فایل اجازهٔ پخش همزمان ندارد (اطلاعات آغازین در انتهای فایل است). می‌توانید صبر کنید تا بخش لازم دانلود شود" +
                    (if (t.isLocal) "." else " یا به «پخش زنده» بروید."),
                "Playback hasn't started. This file's structure may not allow playing while downloading (its header is at the end). You can wait for the needed part to download" +
                    (if (t.isLocal) "." else " or switch to live play.")
            )
            (hintBar.tag as? Button)?.visibility = if (t.isLocal) View.GONE else View.VISIBLE
            hintBar.visibility = View.VISIBLE
        }
    }

    private fun switchToStream() {
        val t = task ?: return
        if (t.isLocal) return
        hintBar.visibility = View.GONE
        val p = player ?: return
        val pos = p.currentPosition
        streamUrl = t.source
        growing = false
        val url = t.source
        val b = MediaItem.Builder().setUri(url)
        p.setMediaItem(b.build(), pos)
        p.prepare()
        p.playWhenReady = true
        toast(AppLang.t("پخش زنده شروع شد؛ دانلود هم ادامه دارد", "Live play started; the download continues too"))
    }

    // ------------------------------------------------------------------ دانلود در پلیر

    override fun onDownloadChanged(task: MovieDownload) {
        val mine = this.task ?: return
        if (task.id != mine.id) return
        if (task.state == DlState.CANCELED) {
            this.task = null
            dlRow.visibility = View.GONE
            if (growing) {
                toast(AppLang.t("دانلود لغو شد", "The download was canceled"))
                finish()
            }
            return
        }
        updateDownloadRow()
        if (task.state == DlState.COMPLETED) {
            Toast.makeText(this, AppLang.t("دانلود کامل شد", "Download finished"), Toast.LENGTH_SHORT).show()
            if (growing && task.converted) task.finalPath?.let { swapToFile(File(it)) }
        }
    }

    private fun swapToFile(file: File) {
        val p = player ?: return
        val pos = p.currentPosition
        val was = p.playWhenReady
        growing = false
        p.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)), pos)
        p.prepare()
        p.playWhenReady = was
    }

    private fun updateDownloadRow() {
        val t = task
        if (t == null || t.state == DlState.COMPLETED) {
            dlRow.visibility = View.GONE
            return
        }
        dlRow.visibility = View.VISIBLE
        val fa = fa()
        val parts = mutableListOf<String>()
        when (t.state) {
            DlState.PROCESSING -> parts.add(AppLang.t("تبدیل کیفیت ", "Converting ") + t.processPercent + "%")
            DlState.PAUSED -> parts.add(AppLang.t("متوقف", "Paused"))
            DlState.FAILED -> parts.add(AppLang.t("ناموفق: ", "Failed: ") + (t.error ?: ""))
            else -> {}
        }
        if (t.state != DlState.PROCESSING) {
            if (t.totalBytes > 0) parts.add("${t.percent()}%")
            parts.add(MovieFormat.bytes(t.downloadedBytes, fa) + (if (t.totalBytes > 0) AppLang.t(" از ", " of ") + MovieFormat.bytes(t.totalBytes, fa) else ""))
            if (t.totalBytes > 0) parts.add(AppLang.t("باقی‌مانده ", "remaining ") + MovieFormat.bytes(t.totalBytes - t.downloadedBytes, fa))
            if (t.state == DlState.DOWNLOADING) {
                parts.add(MovieFormat.speed(t.speedBps, fa))
                parts.add(MovieFormat.eta(t.etaSeconds(), fa))
            }
        }
        dlText.text = num(parts.joinToString("  •  "))
        dlBar.isIndeterminate = t.state == DlState.DOWNLOADING && t.totalBytes <= 0
        if (!dlBar.isIndeterminate) {
            dlBar.progress = if (t.state == DlState.PROCESSING) t.processPercent * 10
            else if (t.totalBytes > 0) ((t.downloadedBytes.toDouble() / t.totalBytes) * 1000).toInt().coerceIn(0, 1000) else 0
        }
        dlToggle.text = when (t.state) {
            DlState.PAUSED, DlState.FAILED -> AppLang.t("▶ ادامه", "▶ Resume")
            DlState.PROCESSING -> AppLang.t("رد کردن", "Skip")
            else -> AppLang.t("⏸ توقف", "⏸ Pause")
        }
        dlCancel.visibility = if (t.state == DlState.PROCESSING) View.GONE else View.VISIBLE
    }

    private fun onDlToggle(t: MovieDownload) {
        when (t.state) {
            DlState.PAUSED, DlState.FAILED -> MovieDownloadManager.resume(t.id)
            else -> MovieDownloadManager.pause(t.id)
        }
    }

    private fun confirmCancelDownload(t: MovieDownload) {
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("لغو دانلود", "Cancel download"))
            .setMessage(AppLang.t("دانلود لغو و بخش دانلودشده پاک شود؟", "Cancel the download and delete what was downloaded?"))
            .setPositiveButton(AppLang.t("لغو دانلود", "Cancel download")) { _, _ -> MovieDownloadManager.cancel(t.id) }
            .setNegativeButton(AppLang.t("ادامه می‌دهم", "Keep it"), null)
            .showStyled()
    }

    /** از حالت استریم، دانلود همین فیلم را (با کیفیت دلخواه) شروع می‌کند. */
    private fun startDownloadFromStream() {
        val url = streamUrl ?: return
        val labels = arrayOf(
            AppLang.t("اصلی (بدون تغییر)", "Original (unchanged)"), "720p", "480p", "360p"
        )
        val heights = intArrayOf(0, 720, 480, 360)
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("کیفیت دانلود", "Download quality"))
            .setItems(labels) { _, which ->
                val t = MovieDownloadManager.enqueue(url, false, MovieFormat.titleFromUrl(url), heights[which], headersText)
                task = t
                updateDownloadRow()
                toast(AppLang.t("دانلود شروع شد", "The download started"))
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    // ------------------------------------------------------------------ لمس و ایماء

    private var scrollMode = 0 // ۱ پیمایش، ۲ روشنایی، ۳ صدا
    private var seekTarget = 0L
    private var volumeAccum = 0f

    private fun setupGestures() {
        val detector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean {
                scrollMode = 0
                return true
            }

            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (locked) showUnlockTemporarily() else setControlsVisible(!controlsVisible)
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (locked) return true
                val w = gestureLayer.width.toFloat()
                when {
                    e.x < w * 0.35f -> seekBy(-10_000)
                    e.x > w * 0.65f -> seekBy(10_000)
                    else -> togglePlay()
                }
                return true
            }

            override fun onLongPress(e: MotionEvent) {
                if (locked) return
                holdSpeed = true
                player?.setPlaybackSpeed(2f)
                showCenter(num("2×"), keep = true)
            }

            override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
                if (locked || holdSpeed || e1 == null) return false
                val p = player ?: return false
                if (scrollMode == 0) {
                    scrollMode = if (Math.abs(distanceX) > Math.abs(distanceY)) 1
                    else if (e1.x < gestureLayer.width / 2f) 2 else 3
                    if (scrollMode == 1) seekTarget = curPos()
                    if (scrollMode == 3) volumeAccum = 0f
                }
                when (scrollMode) {
                    1 -> {
                        val dur = curDur()
                        if (dur > 0) {
                            seekTarget = (seekTarget - distanceX * 90f).toLong().coerceIn(0L, dur)
                            val limit = downloadedLimitMs()
                            if (limit >= 0 && seekTarget > limit) seekTarget = limit
                            val delta = (seekTarget - curPos()) / 1000
                            showCenter(num(MovieFormat.clock(seekTarget) + " / " + MovieFormat.clock(dur) + "  (" + (if (delta >= 0) "+" else "") + delta + ")"), keep = true)
                        }
                    }
                    2 -> adjustBrightness(distanceY / gestureLayer.height.toFloat())
                    3 -> adjustVolume(distanceY / gestureLayer.height.toFloat())
                }
                return true
            }
        })
        gestureLayer.setOnTouchListener { _, ev ->
            detector.onTouchEvent(ev)
            if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) endGesture()
            true
        }
    }

    private fun endGesture() {
        if (scrollMode == 1) seekToMs(seekTarget)
        if (holdSpeed) {
            holdSpeed = false
            player?.setPlaybackSpeed(speed)
        }
        scrollMode = 0
        handler.postDelayed({ centerLabel.visibility = View.GONE }, 500)
    }

    private fun adjustBrightness(delta: Float) {
        val lp = window.attributes
        var cur = lp.screenBrightness
        if (cur < 0f) {
            cur = try { Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f } catch (_: Exception) { 0.5f }
        }
        lp.screenBrightness = (cur + delta * 1.3f).coerceIn(0.02f, 1f)
        window.attributes = lp
        showCenter("☀ " + num(((lp.screenBrightness) * 100).toInt().toString()) + "%", keep = true)
    }

    private fun adjustVolume(delta: Float) {
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        volumeAccum += delta * max * 1.3f
        if (Math.abs(volumeAccum) >= 1f) {
            val step = volumeAccum.toInt()
            volumeAccum -= step
            val v = (am.getStreamVolume(AudioManager.STREAM_MUSIC) + step).coerceIn(0, max)
            am.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0)
        }
        val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        showCenter("🔊 " + num((cur * 100 / max).toString()) + "%", keep = true)
    }

    private fun showCenter(text: String, keep: Boolean = false) {
        centerLabel.text = text
        centerLabel.visibility = View.VISIBLE
        handler.removeCallbacks(hideCenter)
        if (!keep) handler.postDelayed(hideCenter, 700)
    }

    private val hideCenter = Runnable { centerLabel.visibility = View.GONE }

    // ------------------------------------------------------------------ کنترل‌ها، قفل، تمام‌صفحه، چرخش

    private fun setControlsVisible(visible: Boolean) {
        if (locked && visible) return
        controlsVisible = visible
        val v = if (visible && !inPip) View.VISIBLE else View.GONE
        topBar.visibility = v
        bottomBar.visibility = v
        subtitleView.translationY = if (visible && !inPip) -(bottomBar.height.toFloat() * 0.8f) else 0f
        if (visible) scheduleHide() else handler.removeCallbacks(hideRunnable)
    }

    private fun scheduleHide() {
        handler.removeCallbacks(hideRunnable)
        if (player?.isPlaying == true && !dragging) handler.postDelayed(hideRunnable, 4000)
    }

    private fun setLocked(on: Boolean) {
        locked = on
        if (on) {
            setControlsVisible(false)
            showUnlockTemporarily()
            toast(AppLang.t("صفحه قفل شد؛ برای باز کردن، صفحه را لمس کنید", "Screen locked; tap the screen to unlock"))
        } else {
            unlockBtn.visibility = View.GONE
            setControlsVisible(true)
        }
    }

    private fun showUnlockTemporarily() {
        unlockBtn.visibility = View.VISIBLE
        handler.removeCallbacks(hideUnlock)
        handler.postDelayed(hideUnlock, 3000)
    }

    private val hideUnlock = Runnable { if (locked) unlockBtn.visibility = View.GONE }

    private fun systemBars(show: Boolean) {
        val c = WindowInsetsControllerCompat(window, window.decorView)
        if (show) c.show(WindowInsetsCompat.Type.systemBars())
        else {
            c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            c.hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    /** تمام‌صفحه: نوار سیستم پنهان می‌شود و اگر گوشی عمودی است، افقی می‌شود. */
    private fun toggleFullscreen() {
        if (!fullscreen) {
            fullscreen = true
            systemBars(false)
            if (resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE) {
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
        } else {
            fullscreen = false
            systemBars(true)
            RotationManager.apply(this) // به سیاست چرخش برنامه برمی‌گردد
        }
        btnFull.text = if (fullscreen) "⤢" else "⛶"
    }

    /** با «چرخش خودکار» روشن: افقی = تمام‌صفحه، عمودی = معمولی (مثل پلیرهای رایج). */
    private fun applyOrientationPolicy(cfg: Configuration) {
        if (RotationManager.isEnabled(this)) {
            val land = cfg.orientation == Configuration.ORIENTATION_LANDSCAPE
            fullscreen = land
            systemBars(!land)
            if (::btnFull.isInitialized) btnFull.text = if (fullscreen) "⤢" else "⛶"
        }
    }

    private fun toggleAutoRotate() {
        val now = RotationManager.isEnabled(this)
        RotationManager.setEnabled(this, !now)
        updateRotateLabel()
        toast(
            if (!now) AppLang.t("چرخش خودکار روشن شد (برای همهٔ صفحه‌های برنامه)", "Auto-rotate is on (for the whole app)")
            else AppLang.t("چرخش در همین جهت قفل شد (برای همهٔ صفحه‌های برنامه)", "Rotation is locked in this orientation (for the whole app)")
        )
    }

    private fun updateRotateLabel() {
        btnRotate.text = if (RotationManager.isEnabled(this)) "🔄" else "🔒↻"
    }

    // ------------------------------------------------------------------ مینی‌پلیر (تصویر در تصویر)

    private fun updatePipParams() {
        if (Build.VERSION.SDK_INT >= 26 && inPip) {
            try { setPictureInPictureParams(pipParams()) } catch (_: Exception) {}
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun pipParams(): PictureInPictureParams {
        val b = PictureInPictureParams.Builder()
        if (videoW > 0 && videoH > 0) {
            val ratio = videoW.toFloat() / videoH
            if (ratio in 0.45f..2.3f) b.setAspectRatio(Rational(videoW, videoH))
        }
        return b.build()
    }

    private fun enterMini(silent: Boolean) {
        if (Build.VERSION.SDK_INT < 26 || !packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
            if (!silent) toast(AppLang.t("حالت مینی‌پلیر روی این گوشی پشتیبانی نمی‌شود", "Mini player isn't supported on this phone"))
            return
        }
        try {
            enterPictureInPictureMode(pipParams())
        } catch (e: Exception) {
            if (!silent) toast(AppLang.t("ورود به حالت مینی ممکن نشد: ${e.message}", "Couldn't enter mini mode: ${e.message}"))
        }
    }

    // ------------------------------------------------------------------ زیرنویس

    private fun updateSubtitle(posSec: Double) {
        live.onTick(posSec)
        var shown: CharSequence? = null
        if (subOn) {
            if (subLines.isNotEmpty()) {
                val idx = SubtitleLookup.cueIndexAt(subLines, posSec - subDelaySec)
                if (idx >= 0) shown = live.composeFileCue(idx, subLines[idx].text)
            }
            // زیرنویس فایل نبود: زیرنویس لحظه‌ای ساخته‌شده از صدای فیلم
            if (shown == null) shown = live.liveCaptionAt(posSec)
        }
        if (shown == null) {
            if (subtitleView.visibility != View.GONE) subtitleView.visibility = View.GONE
        } else {
            // با عوض‌شدن کلمهٔ هایلایت‌شده فقط رنگ‌ها عوض می‌شوند و رشته همان است؛ پس نشانه هم سنجیده می‌شود
            val hl = live.highlightStamp
            if (subtitleView.text.toString() != shown.toString() || hl != lastHighlightStamp) {
                subtitleView.text = shown
                lastHighlightStamp = hl
            }
            if (subtitleView.visibility != View.VISIBLE) subtitleView.visibility = View.VISIBLE
        }
    }

    private fun applySubtitleSize() {
        subtitleView.textSize = subSizeSp
        prefs().edit().putFloat("sub_size", subSizeSp).apply()
    }

    private fun subFile(): File = File(File(filesDir, "live_subs").apply { mkdirs() }, "${keyHash()}.srt")

    private fun restoreSavedSubtitle() {
        try {
            val f = subFile()
            if (f.exists()) {
                val lines = SrtSubtitleParser.parseBytes(f.readBytes())
                if (lines.isNotEmpty()) subLines = lines
            }
        } catch (_: Exception) {
        }
    }

    private fun onSubtitleBytes(bytes: ByteArray, name: String) {
        val lines = try { SrtSubtitleParser.parseBytes(bytes) } catch (_: Exception) { emptyList() }
        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            if (lines.isEmpty()) {
                toast(AppLang.t("این فایل زیرنویس معتبر (SRT یا VTT) نیست", "This isn't a valid subtitle file (SRT or VTT)"))
            } else {
                subLines = lines
                subOn = true
                subDelaySec = 0.0
                try { subFile().writeBytes(bytes) } catch (_: Exception) {}
                live.onSubtitleChanged(lines)
                toast(AppLang.t("زیرنویس بارگذاری شد: ${num(lines.size.toString())} خط", "Subtitle loaded: ${lines.size} lines") + if (name.isNotBlank()) " ($name)" else "")
            }
        }
    }

    private fun loadSubtitleFromUri(uri: Uri) {
        Thread {
            try {
                val name = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else "" } ?: ""
                val bytes = contentResolver.openInputStream(uri)?.use { readLimited(it) } ?: throw IllegalStateException("empty")
                onSubtitleBytes(bytes, name)
            } catch (e: Exception) {
                runOnUiThread { toast(AppLang.t("خواندن زیرنویس ناموفق بود: ${e.message}", "Reading the subtitle failed: ${e.message}")) }
            }
        }.start()
    }

    private fun loadSubtitleFromUrl(url: String) {
        if (!MovieFormat.isHttpUrl(url)) {
            toast(AppLang.t("لینک معتبر نیست", "The link isn't valid"))
            return
        }
        toast(AppLang.t("در حال دریافت زیرنویس…", "Downloading the subtitle…"))
        Thread {
            var conn: HttpURLConnection? = null
            try {
                conn = URL(url).openConnection() as HttpURLConnection
                conn.connectTimeout = 15000
                conn.readTimeout = 20000
                conn.setRequestProperty("User-Agent", UA)
                if (conn.responseCode !in 200..299) throw IllegalStateException("HTTP ${conn.responseCode}")
                val bytes = conn.inputStream.use { readLimited(it) }
                onSubtitleBytes(bytes, MovieFormat.titleFromUrl(url))
            } catch (e: Exception) {
                runOnUiThread { toast(AppLang.t("دریافت زیرنویس ناموفق بود: ${e.message}", "Downloading the subtitle failed: ${e.message}")) }
            } finally {
                try { conn?.disconnect() } catch (_: Exception) {}
            }
        }.start()
    }

    private fun readLimited(ins: java.io.InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (true) {
            val n = ins.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            if (out.size() > MAX_SUBTITLE_BYTES) throw IllegalStateException(AppLang.t("فایل زیرنویس خیلی بزرگ است", "The subtitle file is too large"))
        }
        return out.toByteArray()
    }

    private fun showSubtitleMenu() {
        val items = mutableListOf<String>()
        val actions = mutableListOf<() -> Unit>()
        items.add(AppLang.t("🌐 تنظیمات ترجمه و دوبله", "🌐 Translation and dubbing settings")); actions.add { live.showDialog() }
        items.add(AppLang.t("📱 دریافت زیرنویس از گوشی", "📱 Get subtitle from the phone")); actions.add { pickSubtitle.launch(arrayOf("*/*")) }
        items.add(AppLang.t("🔗 دریافت زیرنویس از لینک مستقیم", "🔗 Get subtitle from a direct link")); actions.add { askSubtitleUrl() }
        if (subLines.isNotEmpty()) {
            items.add(if (subOn) AppLang.t("خاموش کردن زیرنویس", "Turn subtitles off") else AppLang.t("روشن کردن زیرنویس", "Turn subtitles on"))
            actions.add { subOn = !subOn }
            items.add(AppLang.t("⏱ هماهنگی زمان زیرنویس (${formatDelay()})", "⏱ Subtitle timing (${formatDelay()})")); actions.add { showSubtitleSyncDialog() }
            items.add(AppLang.t("🔠 اندازهٔ زیرنویس", "🔠 Subtitle size")); actions.add { showSubtitleSizeDialog() }
            items.add(AppLang.t("🗑 حذف زیرنویس بارگذاری‌شده", "🗑 Remove the loaded subtitle")); actions.add {
                subLines = emptyList()
                try { subFile().delete() } catch (_: Exception) {}
                live.onSubtitleChanged(subLines)
            }
        }
        if (embeddedTextGroups().isNotEmpty()) {
            items.add(AppLang.t("🎞 زیرنویس‌های داخل فیلم", "🎞 Subtitles inside the movie")); actions.add { showEmbeddedSubtitleDialog() }
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("زیرنویس", "Subtitles"))
            .setItems(items.toTypedArray()) { _, which -> actions.getOrNull(which)?.invoke() }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun formatDelay(): String {
        val s = String.format(java.util.Locale.US, "%+.1f", subDelaySec)
        return num(s) + AppLang.t(" ثانیه", " s")
    }

    private fun askSubtitleUrl() {
        val input = EditText(this).apply {
            hint = "https://…/subtitle.srt"
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            textDirection = View.TEXT_DIRECTION_LTR
            gravity = Gravity.START
        }
        try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()?.trim().orEmpty()
            if (MovieFormat.isHttpUrl(clip)) input.setText(clip)
        } catch (_: Exception) {
        }
        val box = LinearLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(input, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)) }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("لینک مستقیم زیرنویس (SRT یا VTT)", "Direct subtitle link (SRT or VTT)"))
            .setView(box)
            .setPositiveButton(AppLang.t("دریافت", "Get")) { _, _ -> loadSubtitleFromUrl(input.text.toString().trim()) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun showSubtitleSyncDialog() {
        val label = TextView(this).apply { textSize = 18f; gravity = Gravity.CENTER; text = formatDelay(); setPadding(0, dp(8), 0, dp(8)) }
        fun change(d: Double) { subDelaySec = Math.round((subDelaySec + d) * 10.0) / 10.0; label.text = formatDelay() }
        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun btn(parent: LinearLayout, t: String, d: Double) {
            parent.addView(Button(this).apply { text = t; setOnClickListener { change(d) } }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        btn(row1, "-1s", -1.0); btn(row1, "-0.5s", -0.5); btn(row1, "-0.1s", -0.1)
        btn(row2, "+0.1s", 0.1); btn(row2, "+0.5s", 0.5); btn(row2, "+1s", 1.0)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), 0)
            addView(TextView(context).apply {
                textSize = 12f
                text = AppLang.t("عدد مثبت، زیرنویس را دیرتر نشان می‌دهد؛ عدد منفی زودتر.", "A positive value shows subtitles later; a negative one earlier.")
            })
            addView(label); addView(row1); addView(row2)
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("هماهنگی زمان زیرنویس", "Subtitle timing"))
            .setView(box)
            .setPositiveButton(AppLang.t("باشه", "OK"), null)
            .setNeutralButton(AppLang.t("صفر", "Reset")) { _, _ -> subDelaySec = 0.0 }
            .showStyled()
    }

    private fun showSubtitleSizeDialog() {
        val label = TextView(this).apply { textSize = 16f; gravity = Gravity.CENTER; setPadding(0, dp(8), 0, dp(8)) }
        fun refresh() { label.text = AppLang.t("اندازه: ", "Size: ") + num(subSizeSp.toInt().toString()) }
        refresh()
        val sb = SeekBar(this).apply {
            max = 30 // ۱۰ تا ۴۰
            progress = (subSizeSp - 10f).toInt().coerceIn(0, 30)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) { subSizeSp = 10f + p; applySubtitleSize(); refresh() }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0); addView(label); addView(sb) }
        AlertDialog.Builder(this).setTitle(AppLang.t("اندازهٔ زیرنویس", "Subtitle size")).setView(box)
            .setPositiveButton(AppLang.t("باشه", "OK"), null).showStyled()
    }

    private fun embeddedTextGroups(): List<Tracks.Group> =
        player?.currentTracks?.groups?.filter { it.type == C.TRACK_TYPE_TEXT && it.length > 0 } ?: emptyList()

    private fun trackName(f: androidx.media3.common.Format, fallback: String): String {
        val parts = mutableListOf<String>()
        f.label?.let { parts.add(it) }
        f.language?.takeIf { it != "und" }?.let { parts.add(java.util.Locale(it).displayLanguage.ifBlank { it }) }
        if (f.channelCount > 0) parts.add(num(f.channelCount.toString()) + "ch")
        return if (parts.isEmpty()) fallback else parts.joinToString(" • ")
    }

    private fun showEmbeddedSubtitleDialog() {
        val p = player ?: return
        val groups = embeddedTextGroups()
        val names = mutableListOf(AppLang.t("خاموش", "Off"))
        val picks = mutableListOf<Pair<Tracks.Group, Int>>()
        groups.forEach { g ->
            for (i in 0 until g.length) {
                names.add(trackName(g.getTrackFormat(i), AppLang.t("زیرنویس ", "Subtitle ") + num((picks.size + 1).toString())))
                picks.add(g to i)
            }
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("زیرنویس‌های داخل فیلم", "Subtitles inside the movie"))
            .setItems(names.toTypedArray()) { _, which ->
                val b = p.trackSelectionParameters.buildUpon()
                if (which == 0) b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                else {
                    val (g, i) = picks[which - 1]
                    b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false).setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, i))
                }
                p.trackSelectionParameters = b.build()
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    // ------------------------------------------------------------------ سرعت، کیفیت، صدا

    private fun showSpeedDialog() {
        val label = TextView(this).apply { textSize = 22f; gravity = Gravity.CENTER; setPadding(0, dp(8), 0, dp(8)) }
        val sb = SeekBar(this).apply { max = 375 } // ۰٫۲۵ تا ۴٫۰ با گام ۰٫۰۱
        fun refresh() { label.text = num(MovieFormat.speedLabel(speed)) }
        sb.progress = ((speed - 0.25f) * 100f).toInt().coerceIn(0, 375)
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                if (fromUser) { setSpeed(0.25f + p / 100f); refresh() }
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        refresh()
        val presets = floatArrayOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 3f)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        presets.forEach { v ->
            row.addView(Button(this).apply {
                text = num(MovieFormat.speedLabel(v))
                textSize = 11f
                minWidth = 0; minimumWidth = 0
                setPadding(0, 0, 0, 0)
                setOnClickListener { setSpeed(v); sb.progress = ((speed - 0.25f) * 100f).toInt().coerceIn(0, 375); refresh() }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), 0); addView(label); addView(sb); addView(row) }
        AlertDialog.Builder(this).setTitle(AppLang.t("سرعت پخش", "Playback speed")).setView(box)
            .setPositiveButton(AppLang.t("باشه", "OK"), null).showStyled()
    }

    private fun videoOptions(): List<VideoOpt> {
        val p = player ?: return emptyList()
        val out = ArrayList<VideoOpt>()
        for (g in p.currentTracks.groups) {
            if (g.type != C.TRACK_TYPE_VIDEO) continue
            for (i in 0 until g.length) {
                if (!g.isTrackSupported(i)) continue
                val f = g.getTrackFormat(i)
                out.add(VideoOpt(f.width, f.height, f.bitrate, g, i, g.isTrackSelected(i)))
            }
        }
        return out
    }

    private fun showQualityDialog() {
        val p = player ?: return
        val opts = videoOptions().filter { it.height > 0 }.sortedByDescending { it.height }
        val distinct = opts.distinctBy { it.height }
        if (distinct.size <= 1) {
            val cur = if (videoW > 0) "${num(videoW.toString())}×${num(videoH.toString())}" else AppLang.t("نامشخص", "unknown")
            val b = AlertDialog.Builder(this)
                .setTitle(AppLang.t("کیفیت پخش", "Playback quality"))
                .setMessage(AppLang.t(
                    "این فیلم فقط یک کیفیت دارد ($cur)، پس کیفیت پخش قابل تغییر نیست. برای کیفیت‌های مختلف باید لینک پخش تطبیقی (m3u8 یا mpd) باشد. اگر حجم کمتر می‌خواهید، هنگام دانلود کیفیت پایین‌تر را انتخاب کنید.",
                    "This movie has only one quality ($cur), so the playback quality can't be changed. Different qualities need an adaptive link (m3u8 or mpd). If you want a smaller size, choose a lower quality when downloading."
                ))
                .setNegativeButton(AppLang.t("بستن", "Close"), null)
            if (streamUrl != null && task == null) b.setPositiveButton(AppLang.t("دانلود با کیفیت دلخواه", "Download in a chosen quality")) { _, _ -> startDownloadFromStream() }
            b.showStyled()
            return
        }
        val names = mutableListOf(
            AppLang.t("خودکار (بهترین برای اینترنت شما)", "Auto (best for your connection)"),
            (if (dataSaver) "✓ " else "") + AppLang.t("💾 صرفه‌جویی در داده (۳۶۰p، حداکثر ۷۰۰ کیلوبیت)", "💾 Data saver (360p, max 700 kbps)")
        )
        distinct.forEach { o ->
            val mbps = if (o.bitrate > 0) String.format(java.util.Locale.US, " • %.1f Mbps", o.bitrate / 1_000_000.0) else ""
            val sel = if (o.selected && p.trackSelectionParameters.overrides.isNotEmpty()) " ✓" else ""
            names.add(num("${o.height}p$mbps") + sel)
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("کیفیت پخش", "Playback quality"))
            .setItems(names.toTypedArray()) { _, which ->
                if (which == 1) {
                    setDataSaver(true)
                    p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_VIDEO).build()
                    return@setItems
                }
                setDataSaver(false)
                val b = p.trackSelectionParameters.buildUpon()
                if (which == 0) b.clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                else {
                    val h = distinct[which - 2].height
                    val best = opts.filter { it.height == h }.maxByOrNull { it.bitrate } ?: distinct[which - 2]
                    b.setOverrideForType(TrackSelectionOverride(best.group.mediaTrackGroup, best.index))
                }
                p.trackSelectionParameters = b.build()
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun showAudioDialog() {
        val p = player ?: return
        val names = mutableListOf<String>()
        val picks = mutableListOf<Pair<Tracks.Group, Int>>()
        p.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }.forEach { g ->
            for (i in 0 until g.length) {
                if (!g.isTrackSupported(i)) continue
                names.add(trackName(g.getTrackFormat(i), AppLang.t("صدا ", "Audio ") + num((picks.size + 1).toString())) + if (g.isTrackSelected(i)) " ✓" else "")
                picks.add(g to i)
            }
        }
        if (picks.isEmpty()) {
            toast(AppLang.t("مسیر صدای دیگری در این فیلم نیست", "This movie has no other audio track"))
            return
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("زبان / مسیر صدا", "Audio language / track"))
            .setItems(names.toTypedArray()) { _, which ->
                val (g, i) = picks[which]
                p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                    .setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, i)).build()
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    // ------------------------------------------------------------------ منوی بیشتر

    private fun displayNameOf(uri: Uri): String = try {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    } catch (_: Exception) { null } ?: (uri.lastPathSegment?.substringAfterLast('/') ?: "audio")

    /** فیلم فعلی برای ساخت فیلم دوبله‌شده. */
    private fun dubVideoRef(): com.example.persianfontkeyboard.mediatext.VideoRef? {
        currentFile()?.let { return com.example.persianfontkeyboard.mediatext.VideoRef(it.absolutePath, it.name) }
        sourceUri?.let { return com.example.persianfontkeyboard.mediatext.VideoRef(it.toString(), movieTitle) }
        streamUrl?.takeIf { it.isNotBlank() }?.let { return com.example.persianfontkeyboard.mediatext.VideoRef(it, movieTitle) }
        return null
    }

    private fun currentFile(): File? {
        val t = task
        if (t != null && t.state == DlState.COMPLETED) return t.finalPath?.let { File(it) }?.takeIf { it.exists() }
        return sourceFile
    }

    private fun showMoreMenu() {
        val items = mutableListOf<String>()
        val actions = mutableListOf<() -> Unit>()
        fun add(t: String, a: () -> Unit) { items.add(t); actions.add(a) }
        add(AppLang.t("⏩ سرعت پخش (${num(MovieFormat.speedLabel(speed))})", "⏩ Playback speed (${MovieFormat.speedLabel(speed)})")) { showSpeedDialog() }
        add(AppLang.t("🎚 کیفیت پخش", "🎚 Playback quality")) { showQualityDialog() }
        add(AppLang.t("🔊 زبان / مسیر صدا", "🔊 Audio language / track")) { showAudioDialog() }
        add(AppLang.t("🎙 صدای دوبله / صدای افزوده", "🎙 Dub / extra audio")) { dubUi.show() }
        add(AppLang.t("💬 زیرنویس", "💬 Subtitles")) { showSubtitleMenu() }
        add(AppLang.t("🌐 تنظیمات ترجمه و دوبله", "🌐 Translation and dubbing settings")) { live.showDialog() }
        add(AppLang.t("📐 اندازهٔ تصویر (${resizeName()})", "📐 Picture size (${resizeName()})")) { cycleResize() }
        add(if (loopOn) AppLang.t("🔁 تکرار فیلم: روشن", "🔁 Repeat movie: on") else AppLang.t("🔁 تکرار فیلم: خاموش", "🔁 Repeat movie: off")) { toggleLoop() }
        add(AppLang.t("⧉ حالت مینی‌پلیر", "⧉ Mini player")) { enterMini(silent = false) }
        add(
            if (prefs().getBoolean("auto_mini", true)) AppLang.t("خودکار مینی شدن با رفتن به خانه: روشن", "Auto mini on Home: on")
            else AppLang.t("خودکار مینی شدن با رفتن به خانه: خاموش", "Auto mini on Home: off")
        ) { prefs().edit().putBoolean("auto_mini", !prefs().getBoolean("auto_mini", true)).apply() }
        add(AppLang.t("😴 تایمر خواب", "😴 Sleep timer")) { showSleepDialog() }
        add(AppLang.t("🔄 چرخش خودکار (کل برنامه)", "🔄 Auto-rotate (whole app)")) { toggleAutoRotate() }
        if (streamUrl != null && task == null) add(AppLang.t("⬇ دانلود این فیلم", "⬇ Download this movie")) { startDownloadFromStream() }
        if (currentFile() != null) {
            add(AppLang.t("🖼 ذخیره در گالری", "🖼 Save to the gallery")) { saveToGallery() }
            add(AppLang.t("📤 اشتراک‌گذاری", "📤 Share")) { shareFile() }
        }
        // ── امکانات مشترک با پخش‌کنندهٔ تلویزیون و رادیو ──
        if (cast?.available == true) {
            add(AppLang.t("📺 ارسال به تلویزیون…", "📺 Send to the TV…")) { openCastChooser() }
            if (castOn()) add(AppLang.t("⏹ قطع ارسال به تلویزیون", "⏹ Stop casting")) { cast?.endSession() }
        }
        if (recordableUrl() != null) add(recLabel()) { toggleRecord() }
        if (streamHttpUrl() != null) add(AppLang.t("✂ کلیپ لحظه‌ای", "✂ Instant clip")) { clipNow() }
        add(if (audioOnly) AppLang.t("🖼 برگرداندن تصویر", "🖼 Turn video back on") else AppLang.t("🎧 فقط صدا (کم‌مصرف)", "🎧 Audio only (low data)")) { toggleAudioOnly() }
        if (streamUrl != null) {
            add(AppLang.t("📋 کپی لینک پخش", "📋 Copy stream link")) { copyStreamLink() }
            add(AppLang.t("🩺 بررسی این لینک (علت مشکل)", "🩺 Check this link (find the cause)")) { runDiagnose() }
        }
        add(AppLang.t("⚙ صفحهٔ کامل تنظیمات ترجمه و دوبله", "⚙ Full Translation and dubbing settings")) {
            startActivity(Intent(this, com.example.persianfontkeyboard.translate.TranslateDubSettingsActivity::class.java))
        }
        val followFile = currentFile()
        if (followFile != null) {
            add(AppLang.t("🎬 ساخت زیرنویس / دوبله از این فیلم", "🎬 Make subtitles / dubbing from this movie")) {
                RecordFollowUp.showDialog(this, followFile, AppLang.t("زیرنویس / دوبله برای این فیلم", "Subtitles / dubbing for this movie"))
            }
        }
        add(AppLang.t("ℹ مشخصات فیلم", "ℹ Movie info")) { showInfo() }
        AlertDialog.Builder(this)
            .setTitle(movieTitle)
            .setItems(items.toTypedArray()) { _, which -> actions.getOrNull(which)?.invoke() }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun resizeName(): String = when (resizeIndex) {
        1 -> AppLang.t("پُر کردن", "Fill")
        2 -> AppLang.t("برش (زوم)", "Crop (zoom)")
        else -> AppLang.t("متناسب", "Fit")
    }

    private fun cycleResize() {
        resizeIndex = (resizeIndex + 1) % 3
        playerView.resizeMode = when (resizeIndex) {
            1 -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            2 -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        }
        showCenter(resizeName())
    }

    private fun toggleLoop() {
        loopOn = !loopOn
        player?.repeatMode = if (loopOn) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        showCenter(if (loopOn) AppLang.t("تکرار روشن", "Repeat on") else AppLang.t("تکرار خاموش", "Repeat off"))
    }

    private fun showSleepDialog() {
        val mins = intArrayOf(0, 15, 30, 60, 90)
        val names = arrayOf(AppLang.t("خاموش", "Off"), AppLang.t("۱۵ دقیقه", "15 minutes"), AppLang.t("۳۰ دقیقه", "30 minutes"), AppLang.t("۱ ساعت", "1 hour"), AppLang.t("۱٫۵ ساعت", "1.5 hours"))
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("تایمر خواب", "Sleep timer"))
            .setItems(names) { _, which ->
                sleepRunnable?.let { handler.removeCallbacks(it) }
                sleepRunnable = null
                if (mins[which] > 0) {
                    val r = Runnable { player?.pause(); toast(AppLang.t("تایمر خواب: پخش متوقف شد", "Sleep timer: playback paused")) }
                    sleepRunnable = r
                    handler.postDelayed(r, mins[which] * 60_000L)
                    toast(AppLang.t("پخش بعد از ${names[which]} متوقف می‌شود", "Playback will pause after ${names[which]}"))
                }
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun saveToGallery() {
        val f = currentFile() ?: return
        if (!MediaExport.isSupported()) {
            toast(AppLang.t("ذخیرهٔ مستقیم در گالری از اندروید ۱۰ به بالا ممکن است؛ از «اشتراک‌گذاری» استفاده کنید", "Direct saving to the gallery needs Android 10 or later; use “Share”"))
            return
        }
        toast(AppLang.t("در حال ذخیره…", "Saving…"))
        Thread {
            val ok = MediaExport.saveVideoToGallery(this, f, MovieStore.mimeOf(f))
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                toast(if (ok) AppLang.t("فیلم در گالری (پوشهٔ Movies/DabireIrani) ذخیره شد", "The movie was saved in the gallery (Movies/DabireIrani folder)") else AppLang.t("ذخیره در گالری ناموفق بود", "Saving to the gallery failed"))
            }
        }.start()
    }

    private fun shareFile() {
        val f = currentFile() ?: return
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", f)
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type = MovieStore.mimeOf(f)
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }, AppLang.t("اشتراک‌گذاری فیلم", "Share video")))
        } catch (e: Exception) {
            toast(AppLang.t("اشتراک‌گذاری ناموفق بود: ${e.message}", "Sharing failed: ${e.message}"))
        }
    }

    private fun showInfo() {
        val p = player
        val sb = StringBuilder()
        sb.append(AppLang.t("نام: ", "Name: ")).append(movieTitle).append('\n')
        if (videoW > 0) sb.append(AppLang.t("اندازهٔ تصویر: ", "Picture size: ")).append("$videoW×$videoH").append('\n')
        p?.videoFormat?.let { f ->
            if (f.frameRate > 0) sb.append(AppLang.t("فریم‌ریت: ", "Frame rate: ")).append(String.format(java.util.Locale.US, "%.1f", f.frameRate)).append('\n')
            if (f.bitrate > 0) sb.append(AppLang.t("نرخ بیت تصویر: ", "Video bitrate: ")).append(f.bitrate / 1000).append(" kbps").append('\n')
            f.codecs?.let { sb.append(AppLang.t("کدک تصویر: ", "Video codec: ")).append(it).append('\n') }
        }
        p?.audioFormat?.let { f ->
            f.codecs?.let { sb.append(AppLang.t("کدک صدا: ", "Audio codec: ")).append(it).append('\n') }
            if (f.channelCount > 0) sb.append(AppLang.t("کانال صدا: ", "Audio channels: ")).append(f.channelCount).append('\n')
        }
        val dur = p?.duration ?: C.TIME_UNSET
        if (dur > 0) sb.append(AppLang.t("مدت: ", "Duration: ")).append(MovieFormat.clock(dur)).append('\n')
        currentFile()?.let { sb.append(AppLang.t("حجم فایل: ", "File size: ")).append(MovieFormat.bytes(it.length(), fa())).append('\n') }
        streamUrl?.let { sb.append(AppLang.t("لینک: ", "Link: ")).append(it).append('\n') }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("مشخصات فیلم", "Movie info"))
            .setMessage(num(sb.toString().trim()))
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    // ------------------------------------------------------------------ خطا

    /** سرآیند User-Agent لینک (مثلاً یوتیوب به UA همان کلاینت حساس است)؛ وگرنه UA پیش‌فرض. */
    private fun userAgentFor(h: Map<String, String>): String =
        h.entries.firstOrNull { it.key.equals("User-Agent", true) }?.value?.takeIf { it.isNotBlank() } ?: UA

    private fun isLinkProblem(code: Int): Boolean = code == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
        code == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
        code == PlaybackException.ERROR_CODE_IO_UNSPECIFIED ||
        code == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ||
        code == PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE ||
        code == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND

    /**
     * خطای «فرمت پشتیبانی نمی‌شود / خطای نامشخص» معمولاً یعنی لینک، صفحهٔ وب بوده یا لینک استخراج‌شده منقضی شده.
     * یک بار لینک اصلی دوباره استخراج و پخش از نو شروع می‌شود. true = تلاش شروع شد (دیالوگ خطا نشان داده نشود).
     */
    private fun tryReresolve(e: PlaybackException): Boolean {
        if (resolveTried || mode != MODE_STREAM || !isLinkProblem(e.errorCode)) return false
        val target = originUrl ?: streamUrl ?: return false
        if (MovieLinkResolver.kindOf(target) == MovieLinkResolver.Kind.DIRECT && originUrl == null) return false
        resolveTried = true
        toast(AppLang.t("در حال گرفتن لینک واقعی فیلم…", "Getting the real movie link…"))
        val appCtx = applicationContext
        val hdr = headersText
        Thread {
            try {
                val r = MovieLinkResolver.resolve(appCtx, target, hdr, 0)
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    val p = player ?: return@runOnUiThread
                    streamUrl = r.url
                    headersText = r.headers
                    headers = MovieFormat.parseHeaders(r.headers)
                    live.requestHeaders = headers.takeIf { it.isNotEmpty() }
                    httpFactory?.setUserAgent(userAgentFor(headers))
                    httpFactory?.setDefaultRequestProperties(headers)
                    startSource(p, p.currentPosition)
                    p.prepare()
                    p.playWhenReady = true
                }
            } catch (ex: Throwable) {
                val msg = (ex as? MovieLinkResolver.ResolveException)?.userMessage() ?: (ex.message ?: ex.javaClass.simpleName)
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    errorDialog?.dismiss()
                    errorDialog = AlertDialog.Builder(this)
                        .setTitle(AppLang.t("لینک فیلم پیدا نشد", "Couldn't get the movie link"))
                        .setMessage(msg)
                        .setPositiveButton(AppLang.t("بستن", "Close"), null)
                        .showStyled()
                }
            }
        }.start()
        return true
    }

    private fun showError(e: PlaybackException) {
        if (tryNetRetry(e)) return
        if (tryReresolve(e)) return
        val t = task
        // فایل با نسخهٔ کم‌کیفیت‌تر جایگزین شده؟ به آن برو
        if (growing && t != null && t.converted) {
            t.finalPath?.let { swapToFile(File(it)) }
            return
        }
        val msg = when (e.errorCode) {
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                AppLang.t("اتصال به اینترنت یا سرور برقرار نشد.", "Couldn't connect to the internet or the server.")
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
                AppLang.t("سرور لینک را نپذیرفت (لینک منقضی یا بدون دسترسی است).", "The server rejected the link (it may have expired or be restricted).")
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ->
                AppLang.t("قالب یا کدک این فیلم روی این گوشی پشتیبانی نمی‌شود یا فایل کامل نیست.", "This movie's format or codec isn't supported on this phone, or the file is incomplete.")
            else -> AppLang.t("پخش با خطا روبه‌رو شد.", "Playback hit an error.")
        }
        errorDialog?.dismiss()
        errorDialog = AlertDialog.Builder(this)
            .setTitle(AppLang.t("خطا در پخش", "Playback error"))
            .setMessage(msg + "\n\n(" + e.errorCodeName + ")")
            .setPositiveButton(AppLang.t("تلاش دوباره", "Try again")) { _, _ ->
                val p = player ?: return@setPositiveButton
                val pos = p.currentPosition
                startSource(p, pos)
                p.prepare()
                p.playWhenReady = true
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    // ------------------------------------------------------------------ فهرست پخش

    private fun playAt(i: Int) {
        if (i !in playlist.indices) return
        saveProgress()
        playIndex = i
        val f = playlist[i]
        sourceFile = f
        movieTitle = f.nameWithoutExtension
        sourceKey = "file:${f.absolutePath}"
        refreshTitle()
        subLines = emptyList()
        subDelaySec = 0.0
        restoreSavedSubtitle()
        live.onSourceChanged()
        live.onSubtitleChanged(subLines)
        firstFrame = false
        previewExec.execute {
            try { retriever?.release() } catch (_: Exception) {}
            retriever = null
            retrieverFailed = false
        }
        val p = player ?: return
        startSource(p, savedPosition())
        p.prepare()
        p.playWhenReady = !castOn()
        mixer.load() // صدای افزودهٔ هر فیلم جدا ذخیره می‌شود
        if (castOn()) { castStartMs = p.currentPosition; sendOriginalToTv() } // در حال ارسال به تلویزیون بودیم: فیلم بعدی هم فرستاده شود
    }

    // ------------------------------------------------------------------ امکانات مشترک با پخش‌کنندهٔ تلویزیون و رادیو
    // ارسال به تلویزیون (Chromecast)، ضبط و کلیپ، فقط صدا، صرفه‌جویی در داده، بررسی لینک، تلاش دوبارهٔ شبکه

    /** شروع ارسال از این موقعیت (میلی‌ثانیه)؛ ‎-1 = از موقعیت فعلی. */
    private var castStartMs = -1L

    private fun castOn(): Boolean = cast?.casting == true

    /** موقعیت فعلی: روی تلویزیون در حال ارسال، موقعیت تلویزیون؛ وگرنه پلیر گوشی. */
    private fun curPos(): Long = if (castOn()) (cast?.remotePosition() ?: 0L) else (player?.currentPosition ?: 0L)

    private fun curDur(): Long = if (castOn()) (cast?.remoteDuration() ?: 0L) else (player?.duration ?: C.TIME_UNSET)

    /** عنوان بالای صفحه با نشان‌های 📺 (ارسال)، ⏺ (ضبط) و 🎧 (فقط صدا). */
    private fun refreshTitle() {
        if (!::titleView.isInitialized) return
        val s = (if (castOn()) "📺 " else "") +
            (if (StreamRecorder.state == StreamRecorder.State.RECORDING) "⏺ " else "") +
            (if (audioOnly) "🎧 " else "") + movieTitle
        if (titleView.text.toString() != s) titleView.text = s
    }

    private fun setupCast() {
        val c = StreamCast(this, { player }, {
            val t = castTarget
            if (t == null) null else Triple(t.url, t.title, "")
        }) { on -> runOnUiThread { onCastState(on) } }
        c.vod = true
        c.startPositionMs = { if (castStartMs >= 0L) castStartMs else curPos() }
        c.mimeType = { castTarget?.mime }
        // با وصل‌شدن تلویزیون، اول از کاربر می‌پرسیم چه چیزی فرستاده شود (اصلی، یا نسخهٔ دوبله‌شده/زیرنویس‌دار)
        c.onSessionStart = { askCastChoice(); true }
        cast = c
        val b = c.button() ?: return
        val at = (topBar.indexOfChild(titleView) + 1).coerceAtLeast(1)
        topBar.addView(b, at, LinearLayout.LayoutParams(dp(40), dp(44)))
    }

    private fun onCastState(on: Boolean) {
        if (isFinishing || isDestroyed) return
        if (on) {
            toast(AppLang.t(
                "روی تلویزیون پخش می‌شود. پخش/مکث و پرش را از همین صفحه کنترل کنید. ترجمه و دوبلهٔ زنده فقط روی گوشی کار می‌کند؛ برای دیدن آن‌ها روی تلویزیون «نسخهٔ دوبله‌شده / زیرنویس‌دار» را بفرستید.",
                "Now casting. Control play/pause and seeking from this screen. Live translation and dubbing work on the phone only; to see them on the TV, send a dubbed / subtitled version."
            ))
        } else {
            castTarget = null
            castLan.stop()
        }
        refreshTitle()
        updatePlayButton()
    }

    private fun openCastChooser() {
        val c = cast ?: return
        if (!c.sessionAvailable) {
            toast(AppLang.t("اول از دکمهٔ Cast بالای صفحه، تلویزیون (Chromecast) را انتخاب کنید", "First pick your TV (Chromecast) with the Cast button at the top"))
            return
        }
        askCastChoice()
    }

    /** انتخاب کاربر: فیلم اصلی، نسخهٔ دوبله‌شده/زیرنویس‌دار آماده، یا ساختن چنین نسخه‌ای؛ یا ادامه روی گوشی. */
    private fun askCastChoice() {
        if (isFinishing || isDestroyed) return
        val c = cast ?: return
        val items = ArrayList<String>()
        val acts = ArrayList<() -> Unit>()
        fun add(t: String, a: () -> Unit) { items.add(t); acts.add(a) }
        add(AppLang.t("📺 ارسال همین فیلم (تصویر و صدای اصلی)", "📺 Send this movie (original picture and sound)")) { sendOriginalToTv() }
        add(AppLang.t("🎬 ارسال نسخهٔ دوبله‌شده / زیرنویس‌دار…", "🎬 Send a dubbed / subtitled version…")) { showReadyVersions() }
        if (currentFile() != null || sourceUri != null) {
            add(AppLang.t("🎙 ساخت نسخهٔ دوبله‌شده یا زیرنویس‌دار برای ارسال…", "🎙 Make a dubbed or subtitled version to send…")) { showBuildVersions() }
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("📺 ارسال به تلویزیون", "📺 Send to the TV"))
            .setMessage(AppLang.t(
                "ترجمه و دوبلهٔ زنده فقط روی گوشی کار می‌کند. برای دیدن فیلم همراه ترجمه و دوبله روی تلویزیون، نسخهٔ ساخته‌شده (دوبله‌شده یا زیرنویس‌دار) را بفرستید، یا فیلم اصلی را بفرستید.",
                "Live translation and dubbing work on the phone only. To watch the movie with translation and dubbing on the TV, send a finished (dubbed or subtitled) version, or send the original."
            ))
            .setItems(items.toTypedArray()) { _, which -> acts[which]() }
            .setNegativeButton(AppLang.t("ادامه روی گوشی (با ترجمه و دوبلهٔ زنده)", "Keep it on the phone (with live translation and dubbing)")) { _, _ ->
                if (c.casting) c.endSession()
            }
            .showStyled()
    }

    private fun mimeOfName(name: String): String = MovieStore.mimeOf(File(name))

    /** فیلم فعلی را همان‌طور که هست (بدون ترجمه/دوبلهٔ زنده) می‌فرستد. */
    private fun sendOriginalToTv() {
        if (growing) {
            toast(AppLang.t("این فیلم هنوز در حال دانلود است؛ بعد از کامل‌شدن دانلود بفرستید", "This movie is still downloading; send it after the download finishes"))
            return
        }
        val f = currentFile()
        val su = streamUrl
        val uri = sourceUri
        when {
            f != null -> castFile(f, movieTitle)
            uri != null -> {
                val name = displayNameOf(uri)
                val mime = mimeOfName(name)
                val src = CastLanServer.uriSource(this, uri, name, mime)
                if (src == null) {
                    toast(AppLang.t("خواندن این فایل برای ارسال ممکن نشد؛ آن را در کتابخانهٔ برنامه کپی کنید", "Couldn't read this file for sending; copy it into the app library"))
                    return
                }
                castSource(src, movieTitle, mime)
            }
            su != null && MovieFormat.isHttpUrl(su) -> {
                if (headers.keys.any { !it.equals("User-Agent", true) }) {
                    toast(AppLang.t("این لینک هدر/رمز ویژه دارد؛ تلویزیون آن را نمی‌فرستد و ممکن است باز نشود", "This link needs special headers/credentials that the TV can't send; it may not open"))
                }
                startCast(CastTarget(su, movieTitle, null))
            }
            else -> toast(AppLang.t("این منبع قابل ارسال به تلویزیون نیست", "This source can't be sent to the TV"))
        }
    }

    private fun castFile(f: File, title: String) {
        val mime = MovieStore.mimeOf(f)
        castSource(CastLanServer.fileSource(f, mime), title, mime)
    }

    /** فایل را روی شبکهٔ محلی در دسترس تلویزیون می‌گذارد و می‌فرستد. */
    private fun castSource(src: CastLanServer.Source, title: String, mime: String) {
        val url = castLan.serve(src)
        if (url == null) {
            toast(AppLang.t(
                "برای فرستادن فیلم گوشی، گوشی و تلویزیون باید به یک وای‌فای وصل باشند (شبکهٔ محلی پیدا نشد)",
                "To send a phone movie, the phone and the TV must be on the same Wi-Fi (no local network found)"
            ))
            return
        }
        startCast(CastTarget(url, title, mime))
    }

    private fun startCast(t: CastTarget) {
        val c = cast ?: return
        castTarget = t
        val ok = c.startRemote()
        castStartMs = -1L
        if (!ok) {
            castTarget = null
            toast(AppLang.t("ارسال به تلویزیون ممکن نشد", "Couldn't send to the TV"))
            if (castOn()) c.endSession()
        }
    }

    /** نسخه‌های ساخته‌شده: فیلم‌های دوبله‌شدهٔ «.dub.» و خروجی‌های «استودیوی زیرنویس»؛ نزدیک‌ترین به فیلم فعلی اول. */
    private fun readyVersions(): List<File> {
        val out = ArrayList<File>()
        try {
            MovieStore.list(this).filter { it.name.contains(".dub.", ignoreCase = true) }.forEach { out.add(it) }
        } catch (_: Throwable) {
        }
        try {
            getExternalFilesDir("subtitled_videos")?.listFiles()
                ?.filter { it.isFile && it.length() > 0L && it.extension.lowercase() in MovieFormat.VIDEO_EXTS }
                ?.forEach { out.add(it) }
        } catch (_: Throwable) {
        }
        val key = movieTitle.filter { it.isLetterOrDigit() }.lowercase().take(10)
        return out.sortedWith(
            compareByDescending<File> { key.isNotEmpty() && it.name.filter { ch -> ch.isLetterOrDigit() }.lowercase().contains(key) }
                .thenByDescending { it.lastModified() }
        ).take(15)
    }

    private fun showReadyVersions() {
        val list = readyVersions()
        if (list.isEmpty()) {
            toast(AppLang.t(
                "هنوز نسخهٔ دوبله‌شده یا زیرنویس‌دار ساخته نشده؛ «ساخت نسخهٔ دوبله‌شده یا زیرنویس‌دار» را بزنید",
                "No dubbed or subtitled version has been made yet; use “Make a dubbed or subtitled version”"
            ))
            return
        }
        val labels = list.map { it.name + "  (" + MovieFormat.bytes(it.length(), fa()) + ")" }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("نسخه‌های آمادهٔ ارسال", "Versions ready to send"))
            .setItems(labels.toTypedArray()) { _, i -> castFile(list[i], list[i].nameWithoutExtension) }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    /** راه ساخت نسخه با ابزارهای خود برنامه؛ نتیجه خودکار در فهرست «نسخه‌های آمادهٔ ارسال» می‌آید. */
    private fun showBuildVersions() {
        val file = currentFile()
        val items = ArrayList<String>()
        val acts = ArrayList<() -> Unit>()
        fun add(t: String, a: () -> Unit) { items.add(t); acts.add(a) }
        add(AppLang.t("🎙 ساخت فیلم با صدای دوبله (صدای افزوده / دوبلهٔ ترجمه)", "🎙 Make a movie with a dub (extra audio / dub from translation)")) { dubUi.show() }
        if (file != null) {
            add(AppLang.t("💬 زیرنویس، ترجمه و سوزاندن روی فیلم (استودیو)", "💬 Subtitles, translation and burn-in (studio)")) {
                RecordFollowUp.showDialog(this, file, AppLang.t("ساخت نسخه برای ارسال", "Make a version to send"))
            }
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("ساخت نسخه برای ارسال", "Make a version to send"))
            .setMessage(AppLang.t(
                "بعد از ساخته‌شدن، نسخه در «ارسال نسخهٔ دوبله‌شده / زیرنویس‌دار» دیده می‌شود.",
                "When it's ready, it shows up under “Send a dubbed / subtitled version”."
            ))
            .setItems(items.toTypedArray()) { _, which -> acts[which]() }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    // ---- ضبط و کلیپ (برای لینک‌های اینترنتی؛ همان موتور پخش‌کنندهٔ تلویزیون و رادیو) ----

    private fun streamHttpUrl(): String? {
        val u = streamUrl ?: return null
        return if (MovieFormat.isHttpUrl(u)) u else null
    }

    /** ضبط برای لینک‌های زنده/تطبیقی (m3u8، mpd)؛ فیلم‌های عادی را «دانلود» می‌گیرد. */
    private fun recordableUrl(): String? {
        val u = streamHttpUrl() ?: return null
        return if (MovieFormat.isAdaptive(u)) u else null
    }

    private fun recLabel(): String = when (StreamRecorder.state) {
        StreamRecorder.State.IDLE -> AppLang.t("⏺ ضبط این پخش", "⏺ Record this stream")
        StreamRecorder.State.FINISHING -> AppLang.t("⏳ در حال ذخیره…", "⏳ Saving…")
        StreamRecorder.State.RECORDING -> "⏹ " + AppLang.t("توقف ضبط", "Stop recording") + " · " + MovieFormat.bytes(StreamRecorder.currentSize, AppLang.isPersian)
    }

    private fun toggleRecord() {
        when (StreamRecorder.state) {
            StreamRecorder.State.RECORDING -> StreamRecorder.stop()
            StreamRecorder.State.FINISHING -> {}
            StreamRecorder.State.IDLE -> {
                val u = recordableUrl() ?: return
                val err = StreamRecorder.start(this, movieTitle, u, headers, com.example.persianfontkeyboard.translate.LiveTranslateSettings.recordLimitMin(this))
                if (err != null) {
                    toast(err)
                } else {
                    recStartedHere = true
                    toast(AppLang.t(
                        "ضبط شروع شد؛ با بستن این صفحه هم ادامه می‌یابد. برای پایان، «توقف ضبط» را بزنید.",
                        "Recording started; it continues even if you close this screen. Tap Stop to finish."
                    ))
                }
                refreshTitle()
            }
        }
    }

    /** کلیپ لحظه‌ای: آخرین N ثانیه یا N ثانیهٔ بعد، بدون دوباره‌رمزگذاری. */
    private fun clipNow() {
        val u = streamHttpUrl() ?: return
        StreamClip.showDialog(this, movieTitle, u, headers, 6.0, { f ->
            toast(AppLang.t("کلیپ ذخیره شد", "Clip saved"))
            if (!isFinishing) RecordFollowUp.showDialog(this, f, AppLang.t("کلیپ ذخیره شد", "Clip saved"))
        }, { toast(it) })
    }

    // ---- فقط صدا، صرفه‌جویی در داده، لینک ----

    private fun toggleAudioOnly() {
        val p = player ?: return
        audioOnly = !audioOnly
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, audioOnly).build()
        toast(
            if (audioOnly) AppLang.t("فقط صدا روشن شد: تصویر دریافت نمی‌شود (اینترنت کمتر). با رفتن به پس‌زمینه پخش ادامه می‌یابد.", "Audio only on: no video is downloaded (less data). Playback continues in the background.")
            else AppLang.t("تصویر دوباره روشن شد", "Video is back on")
        )
        refreshTitle()
    }

    /** سقف کیفیت ۳۶۰p و ۷۰۰ کیلوبیت (فقط برای همین بار پخش). */
    private fun setDataSaver(on: Boolean) {
        dataSaver = on
        val p = player ?: return
        val b = p.trackSelectionParameters.buildUpon()
        if (on) {
            b.setMaxVideoSize(Int.MAX_VALUE, 360)
            b.setMaxVideoBitrate(700_000)
        } else {
            b.setMaxVideoSize(Int.MAX_VALUE, Int.MAX_VALUE)
            b.setMaxVideoBitrate(Int.MAX_VALUE)
        }
        p.trackSelectionParameters = b.build()
    }

    private fun copyStreamLink() {
        val u = streamUrl ?: return
        (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("link", u))
        toast(AppLang.t("لینک کپی شد", "Link copied"))
    }

    /** «🩺 بررسی این لینک»: علت مشکل را مرحله‌به‌مرحله نشان می‌دهد. */
    private fun runDiagnose() {
        val u = streamHttpUrl() ?: return
        StreamDiagnose.show(this, movieTitle, u, headers)
    }

    /** قطعی کوتاه شبکه در پخش اینترنتی: تا دو بار خودکار دوباره امتحان می‌شود (مثل پخش‌کنندهٔ تلویزیون و رادیو). */
    private fun tryNetRetry(e: PlaybackException): Boolean {
        if (mode != MODE_STREAM || netRetries >= 2) return false
        if (e.errorCode != PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED &&
            e.errorCode != PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
        ) return false
        netRetries++
        spinner.visibility = View.VISIBLE
        handler.postDelayed({
            val p = player
            if (p != null && !isFinishing && !isDestroyed) {
                startSource(p, p.currentPosition)
                p.prepare()
                p.playWhenReady = !castOn()
            }
        }, 2000L * netRetries)
        return true
    }

    private fun warnIfMetered() {
        if (mode != MODE_STREAM) return
        try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            if (cm.isActiveNetworkMetered) {
                toast(AppLang.t(
                    "از اینترنت سیم‌کارت استفاده می‌کنید؛ از «⋮ ← کیفیت پخش ← صرفه‌جویی در داده» یا «فقط صدا» می‌توانید مصرف را کم کنید",
                    "You're on mobile data; use ⋮ → Playback quality → Data saver, or Audio only, to reduce usage"
                ))
            }
        } catch (_: Exception) {
        }
    }

    // ------------------------------------------------------------------ پیش‌نمایش تصویر روی نوار پیشرفت

    private fun openRetriever(): android.media.MediaMetadataRetriever? {
        val r = android.media.MediaMetadataRetriever()
        try {
            val f = currentFile()
            val su = streamUrl
            val uri = sourceUri
            when {
                f != null -> r.setDataSource(f.absolutePath)
                uri != null -> r.setDataSource(this, uri)
                su != null && !MovieFormat.isAdaptive(su) -> r.setDataSource(su, HashMap(headers))
                else -> { r.release(); return null }
            }
            retriever = r
            return r
        } catch (_: Exception) {
            try { r.release() } catch (_: Exception) {}
            return null
        }
    }

    private fun requestPreview(ms: Long) {
        val t = task
        if (retrieverFailed || (growing && t != null && t.state != DlState.COMPLETED)) return
        pendingPreviewMs = ms
        if (!previewBusy.compareAndSet(false, true)) return
        try {
            previewExec.execute {
                try {
                    while (true) {
                        val m = pendingPreviewMs
                        if (m < 0) break
                        pendingPreviewMs = -1L
                        val r = retriever ?: openRetriever()
                        if (r == null) { retrieverFailed = true; break }
                        val bmp = if (Build.VERSION.SDK_INT >= 27)
                            r.getScaledFrameAtTime(m * 1000, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 320, 180)
                        else r.getFrameAtTime(m * 1000, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        if (bmp != null) runOnUiThread {
                            if (dragging && !isDestroyed) {
                                previewImage.setImageBitmap(bmp)
                                previewImage.visibility = View.VISIBLE
                            }
                        }
                    }
                } catch (_: Exception) {
                    retrieverFailed = true
                } finally {
                    previewBusy.set(false)
                }
            }
        } catch (_: Exception) {
            previewBusy.set(false)
        }
    }
}
