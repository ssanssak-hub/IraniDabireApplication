package com.example.persianfontkeyboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.net.ConnectivityManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.GestureDetector
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.hls.DefaultHlsExtractorFactory
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.persianfontkeyboard.translate.LiveTranslateController
import com.example.persianfontkeyboard.translate.LiveTranslateSettings
import java.io.IOException
import java.util.Locale

/**
 * پخش‌کنندهٔ «پخش زنده شبکه‌های تلویزیونی و رادیویی» (Media3 / ExoPlayer).
 *
 *  • پخش زنده HLS/TS با هدرهای لازم (Referer، User-Agent، نام کاربری/رمز)، تلاش مجدد و جابه‌جایی خودکار بین لینک‌های یک کانال
 *  • کیفیت: خودکار، سقف کیفیت، صرفه‌جویی در داده، انتخاب دستی ترک، لینک دیگر
 *  • صدا و زیرنویس داخلی استریم، حالت تصویر، تایمر خواب، تصویر در تصویر (PiP)
 *  • پرش بین کانال‌ها (کشیدن انگشت به چپ/راست یا دکمه‌ها)
 *  • ترجمه و دوبلهٔ زنده با «موتور ترجمه» برنامه ([LiveTranslateController]) برای کانال‌های HLS
 *    — کانالی که هم HLS دارد و هم لینک دیگر، اول با HLS شروع می‌شود ([TvrFailover.preferredStart]) و اگر روی لینکِ غیر HLS
 *      باشیم، دکمهٔ «ترجمه و دوبله» رفتن به لینک HLS را پیشنهاد می‌دهد
 *  • «🩺 بررسی این کانال» ([StreamDiagnose]) و جابه‌جایی هوشمند بین لینک‌ها ([TvrFailover]) با ثبت علت شکست ([StreamFailLog])
 *  • علت خطا به زبان ساده با دکمهٔ رفع ([StreamErrorExplain]): ساعت گوشی، VPN، لینک منقضی؛ پلیر بیرونی و گزارش بی‌رمز
 */
@OptIn(UnstableApi::class)
class TvRadioPlayerActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_KEY = "key"

        /** آخرین «مسابقهٔ لینک‌ها» هر کانال: کلید ← (زمان، لینک برنده)؛ تا ۱۰ دقیقه دوباره اجرا نمی‌شود (زپینگ سریع). */
        private val raceCache = HashMap<String, Pair<Long, Int>>()
        private const val RACE_TTL_MS = 10L * 60_000L
    }

    private val handler = Handler(Looper.getMainLooper())
    private var player: ExoPlayer? = null
    private var cur: StreamItem? = null
    private var varIdx = 0
    private var formats: List<String?> = listOf(null)
    private var attempt = 0
    private var retries = 0
    private var authProblem = false
    private var inPip = false
    private var wasPlaying = true

    /** لینک‌هایی از کانال فعلی که در همین نشست شکست خورده‌اند (برای [TvrFailover]؛ با اولین پخش موفق خالی می‌شود). */
    private val triedUrls = HashSet<String>()
    private var triedFor = ""

    /** متن کوتاه آخرین خطای پخش (مثل «ERROR_CODE_IO_… (HTTP 403)») برای ثبت در [StreamFailLog]. */
    private var lastErrorText = ""

    /** کد HTTP، نوع (مانیفست/قطعه) و ساعت سرور (از سرآیند Date) مربوط به آخرین خطای شبکهٔ پخش؛ برای توضیح ساده و دکمهٔ رفع. */
    private var lastFailCode = 0
    private var lastFailKind = ""
    private var lastFailDateMs = 0L

    /** بعد از برگشت از تنظیمات تاریخ/ساعت یا VPN، پخش خودکار دوباره امتحان می‌شود. */
    private var retryAfterSettings = false

    /** کانال‌هایی که یک‌بار نکتهٔ «لینک HLS برای ترجمه/دوبله» بهشان نشان داده شده. */
    private val hlsHinted = HashSet<String>()

    /** پخش فقط صدا: تصویر خاموش می‌شود (مصرف اینترنت و باتری کمتر) و با رفتن به پس‌زمینه پخش قطع نمی‌شود. */
    private var audioOnly = false

    /** راهنمای برنامهٔ کانال فعلی (اگر منبع EPG داشته باشد). */
    private var epgList: List<TvrEpg.Prog> = emptyList()
    private var epgNote: String = ""
    private var epgKey: String = ""
    private var live: LiveTranslateController? = null
    private var liveStarted = false

    /** پخش روی Chromecast؛ null اگر Google Play در دسترس نیست. */
    private var cast: StreamCast? = null

    private lateinit var playerView: PlayerView
    private lateinit var captionView: TextView
    private lateinit var loading: ProgressBar
    private lateinit var radioView: TextView
    private lateinit var errorBox: LinearLayout
    private lateinit var errorText: TextView
    private lateinit var fixRow: LinearLayout
    private lateinit var credButton: Button
    private lateinit var topBar: LinearLayout
    private lateinit var bottomBar: HorizontalScrollView
    private lateinit var titleView: TextView
    private lateinit var infoView: TextView
    private lateinit var starView: TextView
    private lateinit var fsBtn: TextView
    private lateinit var playPause: Button
    private lateinit var recBtn: Button
    private var controlsVisible = true

    /** قفل صفحه (مثل پخش زنده فیلم): فقط دکمهٔ «باز کردن قفل» کار می‌کند. */
    private var locked = false
    private lateinit var unlockBtn: TextView

    // ── حالت «شبیه تلویزیون» ──
    private val tvEntry = TvNumberEntry()
    private lateinit var hud: TextView
    private lateinit var audioManager: AudioManager
    private var gestureMode = 0 // ۰ هنوز نامعلوم، ۱ روشنایی (چپ)، ۲ صدا (راست)، ۳ افقی/نادیده
    private var volFraction = 0f
    private var brightnessNow = 0.5f
    private val hideHud = Runnable { if (::hud.isInitialized) hud.visibility = View.GONE }
    private val numberRunnable = Runnable {
        val idx = tvEntry.commit(TvrSession.queue.size)
        if (idx < 0) showHud(AppLang.t("⚠ چنین شماره‌ای نیست", "⚠ No such channel number")) else zapToIndex(idx)
    }

    /** شمارندهٔ مسابقهٔ لینک‌ها؛ با هر تعویض کانال بالا می‌رود تا نتیجهٔ کهنه نادیده گرفته شود. */
    private var raceToken = 0

    /** بعد از ۴۰۱/۴۰۳ یک بار با Referer/Origin مرورگرمانند دوباره امتحان می‌شود. */
    private var headerFallback = false

    /** حالت «HLS سخت‌گیرانه‌تر» برای استریم‌های ناقص (کدک‌های اعلام‌نشده، کلیدفریم غیر IDR). */
    private var lenientHls = false

    /** در حال دریافت لینک‌های تازهٔ کانال از اینترنت. */
    private var refreshing = false

    /** در حال یافتن جایگزین برای لینکی که کاربر «خراب است» زده. */
    private var reporting = false

    /** کانال‌هایی که در این صفحه یک بار خودکار به‌روزرسانی لینک شده‌اند (تا حلقه نشود). */
    private val refreshedKeys = HashSet<String>()
    private var resizeIdx = 0
    private val resizeModes = intArrayOf(AspectRatioFrameLayout.RESIZE_MODE_FIT, AspectRatioFrameLayout.RESIZE_MODE_ZOOM, AspectRatioFrameLayout.RESIZE_MODE_FILL)

    /** نتیجهٔ ضبط: دکمه تازه می‌شود و بعد از پایان، «ساخت زیرنویس / دوبله» پیشنهاد می‌شود. */
    private val recListener = object : StreamRecorder.Listener {
        override fun onRecorderChanged(state: StreamRecorder.State, file: java.io.File?, error: String?) {
            updateRecButton()
            if (error != null) toast(error)
            if (state == StreamRecorder.State.IDLE && file != null && !isFinishing) {
                toast(AppLang.t("ضبط ذخیره شد", "Recording saved"))
                RecordFollowUp.showDialog(this@TvRadioPlayerActivity, file)
            }
        }
    }

    private val hideControls = Runnable { setControls(false) }
    private val sleepRunnable = Runnable {
        player?.pause()
        toast(AppLang.t("تایمر خواب تمام شد", "Sleep timer finished"))
        finish()
    }
    private val tick = object : Runnable {
        override fun run() {
            val p = player
            val l = live
            if (p != null && l != null) {
                try {
                    if (!liveSupported()) {
                        // ترجمه و دوبلهٔ زنده فقط برای لینک HLS؛ برای بقیه موتور ترجمه (و اتصال دوم به استریم) راه نمی‌افتد
                        captionView.visibility = View.GONE
                    } else {
                        val pos = p.currentPosition / 1000.0
                        if (!liveStarted) {
                            l.onPlayerReady()
                            liveStarted = true
                        }
                        l.onTick(pos)
                        cur?.let { c -> StreamLiveSubs.sample(applicationContext, l, p, c.name) }
                        val cap = l.liveCaptionAt(pos)
                        if (cap != null && cap.isNotEmpty()) {
                            captionView.text = cap
                            captionView.visibility = View.VISIBLE
                        } else {
                            captionView.visibility = View.GONE
                        }
                    }
                } catch (_: Throwable) {
                }
            }
            handler.postDelayed(this, 200)
        }
    }

    // ------------------------------------------------------------------ چرخهٔ حیات

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        buildUi()
        goImmersive()
        val key = intent.getStringExtra(EXTRA_KEY)
        val item = key?.let { TvrRepo.find(it) }
        if (item == null) {
            toast(AppLang.t("کانال پیدا نشد؛ فهرست را دوباره بارگذاری کنید", "Channel not found; reload the list"))
            finish()
            return
        }
        live = LiveTranslateController(
            this, { player }, { emptyList() }, { 0.0 }, { Integer.toHexString((cur?.key ?: "sat").hashCode()) },
            { _, _ -> toast(AppLang.t("زیرنویس برای پخش زنده قابل بارگذاری نیست؛ از «ذخیره» یا «اشتراک‌گذاری» استفاده کنید", "A subtitle can't be loaded into live playback; use Save or Share")) },
            { toast(it) }
        )
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        initPlayer()
        setupCast()
        startChannelSmart(item, TvrStore.lastVariant(this, item.key))
        StreamRecorder.addListener(recListener)
        updateRecButton()
        handler.post(tick)
        handler.post(recTick)
        try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            if (cm.isActiveNetworkMetered && TvrStore.maxHeight(this) == 0) {
                toast(AppLang.t("از اینترنت سیم‌کارت استفاده می‌کنید؛ از «کیفیت ← صرفه‌جویی در داده» می‌توانید مصرف را کم کنید", "You're on mobile data; use Quality → Data saver to reduce usage"))
            }
        } catch (_: Exception) {
        }
    }

    override fun onStart() {
        super.onStart()
        TvrAdultPrivacy.onStart()
        TvrMore.playerStarted(this)
        if (retryAfterSettings) {
            // برگشتیم از تنظیمات تاریخ/ساعت یا VPN: پخش را دوباره امتحان کن
            retryAfterSettings = false
            retryNow()
        } else if (wasPlaying && cast?.casting != true) {
            player?.play()
        }
    }

    override fun onStop() {
        TvrMore.playerStopped(this)
        wasPlaying = player?.playWhenReady ?: false
        // بستن پنجرهٔ تصویر در تصویر هم onStop را صدا می‌زند؛ آن‌جا باید پخش (و اتصال کانال) تمام شود
        if (inPip) finish() else if (isRadio()) handOffRadio() else if (!audioOnly) player?.pause()
        TvrAdultPrivacy.onStop(this)
        super.onStop()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // باز شدن انتخاب‌گر فایل یا تنظیمات از خود پخش‌کننده «ترک برنامه» نیست؛ نباید مینی‌پلیر شود
        if (openingScreen) return
        if (player?.isPlaying == true && Build.VERSION.SDK_INT >= 26 && !locked && !isRadio() && autoMini()) enterPip()
    }

    private var openingScreen = false
    private var handedOff = false

    /** بیرون از برنامه، پخش رادیو به سرویس دارای اعلان سپرده می‌شود. */
    private fun handOffRadio() {
        val item = cur ?: return
        if (isFinishing || isChangingConfigurations || player?.playWhenReady != true) return
        try {
            val mine = RadioStore.get(this, "mine").filterNot { it.name == item.name }
            RadioStore.play(this, listOf(item.toStation()) + mine, 0)
            player?.pause()
            handedOff = true
        } catch (_: Exception) {
            // اجازهٔ شروع سرویس نبود: همین پخش‌کننده ادامه می‌دهد
        }
    }

    /** رادیوی صوتی تصویر ندارد: با خاموش شدن صفحه یا رفتن به پس‌زمینه هم پخش ادامه دارد. */
    private fun isRadio() = cur?.info?.category == StreamCategory.RADIO

    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        openingScreen = true
        super.startActivityForResult(intent, requestCode, options)
    }

    override fun onResume() {
        super.onResume()
        openingScreen = false
        if (handedOff) {
            handedOff = false
            stopService(Intent(this, TvrRadioService::class.java))
            player?.play()
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip = isInPictureInPictureMode
        if (isInPictureInPictureMode) setControls(false)
    }

    override fun onDestroy() {
        StreamRecorder.removeListener(recListener)
        handler.removeCallbacksAndMessages(null)
        // پیش‌تنظیم کانال فقط تا پایان پخش‌کننده است؛ تنظیمات عمومی برمی‌گردد
        try { TvrChannelPresets.restore(applicationContext) } catch (_: Throwable) {}
        try { live?.release() } catch (_: Throwable) {}
        live = null
        try { cast?.release() } catch (_: Throwable) {}
        cast = null
        player?.release()
        player = null
        super.onDestroy()
    }

    // ------------------------------------------------------------------ ساخت صفحه

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
    private fun en() = AppLang.isEnglish
    private fun n(i: Int): String = if (en()) i.toString() else TehranTime.faDigits(i.toString())

    /** ترجمه و دوبلهٔ زنده فقط روی لینک‌های HLS فعال است. */
    private fun liveSupported(): Boolean {
        val url = cur?.variants?.getOrNull(varIdx)?.url ?: return false
        return MovieFormat.isHls(url)
    }

    private fun goImmersive() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        // تمام‌صفحهٔ واقعی روی گوشی‌های دارای ناچ/پانچ (در حالت افقی تصویر زیر برش دوربین هم می‌رود)
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                val lp = window.attributes
                lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                window.attributes = lp
            } catch (_: Throwable) {
            }
        }
        val c = WindowInsetsControllerCompat(window, window.decorView)
        c.hide(WindowInsetsCompat.Type.systemBars())
        c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    private fun tb(text: String, onClick: () -> Unit): Button = Button(this).apply {
        this.text = text
        textSize = 13f
        isAllCaps = false
        minWidth = 0
        minimumWidth = 0
        setTextColor(Color.WHITE)
        setBackgroundColor(Color.TRANSPARENT)
        setPadding(dp(12), dp(6), dp(12), dp(6))
        setOnClickListener { onClick(); scheduleHide() }
    }

    private fun buildUi() {
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        playerView = PlayerView(this).apply {
            useController = false
            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            setShutterBackgroundColor(Color.BLACK)
        }
        root.addView(playerView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        captionView = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = capSizeSp()
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(4), dp(10), dp(4))
            setShadowLayer(4f, 1f, 1f, Color.BLACK)
            setBackgroundColor(0x99000000.toInt())
            visibility = View.GONE
            textDirection = AppLang.textDirection
        }
        root.addView(captionView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = dp(86)
            leftMargin = dp(16)
            rightMargin = dp(16)
        })

        // رادیوی صوتی تصویر ندارد؛ به‌جای صفحهٔ سیاه نام ایستگاه نشان داده می‌شود
        radioView = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 24f
            gravity = Gravity.CENTER
            setPadding(dp(24), 0, dp(24), dp(140))
            visibility = View.GONE
        }
        root.addView(radioView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))

        loading = ProgressBar(this)
        root.addView(loading, FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER))

        // پیام کوتاه حالت تلویزیون (شماره کانال، صدا، روشنایی، ±۱۰ ثانیه)
        hud = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 22f
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(10), dp(18), dp(10))
            background = GradientDrawable().apply { cornerRadius = dp(12).toFloat(); setColor(0xCC000000.toInt()) }
            visibility = View.GONE
        }
        root.addView(hud, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(90) })

        errorBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            visibility = View.GONE
            setPadding(dp(24), dp(16), dp(24), dp(16))
            background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(0xCC000000.toInt()) }
        }
        errorText = TextView(this).apply { setTextColor(Color.WHITE); textSize = 14f; gravity = Gravity.CENTER }
        errorBox.addView(errorText)
        // دکمه‌های «رفع مشکل» مخصوص هر خطا (تاریخ و ساعت، VPN، لینک دیگر، …)؛ با هر خطا پر می‌شود
        fixRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        errorBox.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(fixRow)
        })
        val er = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        er.addView(tb(AppLang.t("🔁 تلاش دوباره", "🔁 Retry")) { retryNow() })
        er.addView(tb(AppLang.t("➡ کانال بعدی", "➡ Next channel")) { zap(1) })
        errorBox.addView(er)
        errorBox.addView(tb(AppLang.t("🔄 به‌روزرسانی لینک‌های این کانال", "🔄 Refresh this channel's links")) {
            val c = cur
            if (c != null) refreshLinks(c, true)
        })
        errorBox.addView(tb(AppLang.t("🩺 بررسی این کانال (علت مشکل)", "🩺 Check this channel (find the cause)")) { runDiagnose() })
        errorBox.addView(tb(AppLang.t("▶ باز کردن در پلیر دیگر (VLC / MX Player)", "▶ Open in another player (VLC / MX Player)")) { openExternalPlayer() })
        errorBox.addView(tb(AppLang.t("🚩 این لینک خراب است", "🚩 This link is broken")) { reportBrokenLink() })
        credButton = tb(AppLang.t("🔐 نام کاربری و رمز این کانال", "🔐 Username and password")) { showCredDialog() }
        credButton.visibility = View.GONE
        errorBox.addView(credButton)
        root.addView(errorBox, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))

        // نوار بالا
        topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setBackgroundColor(0x99000000.toInt())
        }
        topBar.addView(ImageButton(this).apply {
            setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
            setBackgroundColor(Color.TRANSPARENT)
            contentDescription = AppLang.t("بازگشت", "Back")
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(dp(40), dp(40)))
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(8), 0, dp(8), 0) }
        titleView = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 16f; setTypeface(null, Typeface.BOLD); maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG
        }
        infoView = TextView(this).apply { setTextColor(0xCCFFFFFF.toInt()); textSize = 12f; maxLines = 1 }
        col.addView(titleView)
        col.addView(infoView)
        topBar.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        starView = TextView(this).apply {
            textSize = 24f
            setPadding(dp(10), 0, dp(10), 0)
            setOnClickListener {
                val k = cur?.key ?: return@setOnClickListener
                updateStar(TvrStore.toggleFavorite(this@TvRadioPlayerActivity, k))
                scheduleHide()
            }
        }
        topBar.addView(starView)
        topBar.addView(TextView(this).apply {
            text = "🔒"
            textSize = 20f
            setTextColor(Color.WHITE)
            setPadding(dp(10), 0, dp(10), 0)
            contentDescription = AppLang.t("قفل صفحه", "Lock screen")
            setOnClickListener { setLocked(true) }
        })
        // دکمهٔ «تمام صفحه»: تصویر را افقی و تمام‌صفحه می‌کند؛ چرخش خودکار بین دو حالت افقی به
        // آیتم «چرخش خودکار» منوی اصلی برنامه (RotationManager) وصل است.
        fsBtn = TextView(this).apply {
            textSize = 24f
            setTextColor(Color.WHITE)
            setPadding(dp(10), 0, dp(10), 0)
            contentDescription = AppLang.t("تمام صفحه", "Full screen")
            setOnClickListener { toggleFullscreen(); scheduleHide() }
        }
        topBar.addView(fsBtn)
        updateFullscreenIcon()
        root.addView(topBar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP))

        // نوار پایین
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(tb("⏮") { zap(-1) })
        playPause = tb("⏸") { togglePlay() }
        row.addView(playPause)
        row.addView(tb("⏭") { zap(1) })
        row.addView(tb("🔢") { showNumberDialog() })
        row.addView(tb(AppLang.t("⚙ کیفیت", "⚙ Quality")) { showQualityDialog() })
        row.addView(tb(AppLang.t("🔊 صدا", "🔊 Audio")) { showTrackDialog(C.TRACK_TYPE_AUDIO) })
        row.addView(tb(AppLang.t("💬 زیرنویس", "💬 Subtitles")) { showTrackDialog(C.TRACK_TYPE_TEXT) })
        recBtn = tb("") { toggleRecord() }
        row.addView(recBtn)
        row.addView(tb(AppLang.t("✂ کلیپ", "✂ Clip")) { clipNow() })
        row.addView(tb(AppLang.t("🌐 تنظیمات ترجمه و دوبله", "🌐 Translation & dubbing settings")) { openLiveTranslate() })
        row.addView(tb(AppLang.t("🚩 لینک خراب", "🚩 Broken link")) { reportBrokenLink() })
        row.addView(tb(AppLang.t("⋯ بیشتر", "⋯ More")) { showMore() })
        bottomBar = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setBackgroundColor(0x99000000.toInt())
            addView(row)
        }
        root.addView(bottomBar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))

        unlockBtn = TextView(this).apply {
            text = AppLang.t("🔓 باز کردن قفل", "🔓 Unlock")
            setTextColor(Color.WHITE)
            textSize = 15f
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = GradientDrawable().apply { setColor(0xAA000000.toInt()); cornerRadius = dp(20).toFloat() }
            visibility = View.GONE
            setOnClickListener { setLocked(false) }
        }
        root.addView(unlockBtn, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL or Gravity.START).apply {
            leftMargin = dp(24)
        })

        val detector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean { gestureMode = 0; return true }

            // تک‌ضربه: نمایش/پنهان کردن کنترل‌ها (بعد از اطمینان از اینکه دوبار ضربه نیست)
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (locked) showUnlockTemporarily() else setControls(!controlsVisible)
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (locked) return true
                if (!StreamSmartSettings.tvMode(this@TvRadioPlayerActivity)) return false
                when (TvGestureMath.zone(e.x, root.width.toFloat())) {
                    TvGestureMath.Zone.LEFT -> seekBy(-TvSeekMath.STEP_MS)
                    TvGestureMath.Zone.RIGHT -> seekBy(TvSeekMath.STEP_MS)
                    TvGestureMath.Zone.CENTER -> togglePlay()
                }
                return true
            }

            override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
                if (locked || e1 == null || !StreamSmartSettings.tvMode(this@TvRadioPlayerActivity)) return false
                val tdx = e2.x - e1.x
                val tdy = e2.y - e1.y
                if (gestureMode == 0) {
                    if (Math.abs(tdy) > dp(16) && Math.abs(tdy) > 1.5f * Math.abs(tdx)) {
                        gestureMode = when (TvGestureMath.zone(e1.x, root.width.toFloat())) {
                            TvGestureMath.Zone.LEFT -> { brightnessNow = currentBrightness(); 1 }
                            TvGestureMath.Zone.RIGHT -> {
                                val mx = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                volFraction = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / mx
                                2
                            }
                            else -> 3
                        }
                    } else if (Math.abs(tdx) > dp(16)) gestureMode = 3
                }
                val delta = TvGestureMath.fractionDelta(-distanceY, root.height.toFloat())
                when (gestureMode) {
                    1 -> {
                        brightnessNow = TvGestureMath.brightness(brightnessNow, delta)
                        val lp = window.attributes
                        lp.screenBrightness = brightnessNow
                        window.attributes = lp
                        showHud("🔆 " + n((brightnessNow * 100).toInt()) + "٪")
                        return true
                    }
                    2 -> {
                        volFraction = (volFraction + delta).coerceIn(0f, 1f)
                        val mx = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, TvGestureMath.volumeIndex(mx, volFraction), 0)
                        showHud((if (volFraction <= 0f) "🔇 " else "🔊 ") + n((volFraction * 100).toInt()) + "٪")
                        return true
                    }
                }
                return false
            }

            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                if (locked) return false
                val dx = e2.x - (e1?.x ?: e2.x)
                val dy = e2.y - (e1?.y ?: e2.y)
                if (Math.abs(dx) > dp(120) && Math.abs(dx) > 2 * Math.abs(dy) && Math.abs(vx) > 900) {
                    zap(if (dx < 0) 1 else -1)
                    return true
                }
                return false
            }
        })
        root.setOnTouchListener { _, ev -> detector.onTouchEvent(ev); true }
        setContentView(root)
        scheduleHide()
    }

    private fun updateFullscreenIcon() {
        if (!::fsBtn.isInitialized) return
        fsBtn.text = if (RotationManager.isFullscreenLandscape(this)) "⤡" else "⛶"
    }

    /** تمام صفحه ⇄ حالت عادی. در تمام صفحه، تصویر افقی می‌شود و با چرخش گوشی بین دو جهت افقی می‌چرخد. */
    private fun toggleFullscreen() {
        val on = !RotationManager.isFullscreenLandscape(this)
        RotationManager.setFullscreenLandscape(this, on)
        updateFullscreenIcon()
        if (on) {
            if (!RotationManager.isEnabled(this)) {
                toast(AppLang.t(
                    "«چرخش خودکار» منوی اصلی خاموش است؛ تصویر در حالت افقی قفل شد. برای چرخش خودکار، آن را در منوی اصلی روشن کنید.",
                    "Auto-rotate is off in the main menu; the picture is locked in landscape. Turn it on in the main menu to rotate automatically."
                ))
            } else if (!RotationManager.isSystemAutoRotateOn(this)) {
                toast(AppLang.t(
                    "چرخش خودکار خود گوشی خاموش است؛ برای چرخش خودکار بین دو حالت افقی، آن را از پنل تنظیمات سریع روشن کنید.",
                    "The phone's own auto-rotate is off; turn it on in quick settings to flip between the two landscape sides."
                ))
            }
        }
    }

    private fun setControls(show: Boolean) {
        if (locked && show) return
        controlsVisible = show
        val v = if (show && !inPip) View.VISIBLE else View.GONE
        topBar.visibility = v
        bottomBar.visibility = v
        handler.removeCallbacks(hideControls)
        if (show) scheduleHide()
    }

    private fun scheduleHide() {
        handler.removeCallbacks(hideControls)
        handler.postDelayed(hideControls, 5000)
    }

    private fun updateStar(fav: Boolean) {
        starView.text = if (fav) "★" else "☆"
        starView.setTextColor(if (fav) Color.rgb(255, 193, 7) else Color.WHITE)
    }

    private fun updateTitle() {
        val it = cur ?: return
        val q = TvrSession.queue
        val pos = q.indexOf(it.key)
        titleView.text = (if (pos >= 0) "${n(pos + 1)}/${n(q.size)}  " else "") + it.name
        updateStar(TvrStore.favorites(this).contains(it.key))
        updateInfo()
    }

    private fun updateInfo() {
        val it = cur ?: return
        val parts = ArrayList<String>()
        // علت آخرین شکست این کانال (اگر هست)، مثل «⚠ از این کانال صدایی نرسید»
        StreamFailLog.badge(this, it)?.let { b -> parts.add(b) }
        parts.add(it.info.category.icon + " " + it.info.category.title(en()))
        val f = player?.videoFormat
        if (f != null && f.height > 0) {
            var s = n(f.height) + "p"
            if (f.bitrate > 0) s += " • " + n(f.bitrate / 1000) + " kbps"
            parts.add(s)
        }
        if (it.variants.size > 1) parts.add(AppLang.t("لینک ${n(varIdx + 1)} از ${n(it.variants.size)}", "link ${n(varIdx + 1)} of ${n(it.variants.size)}"))
        if (audioOnly) parts.add(AppLang.t("🎧 فقط صدا", "🎧 audio only"))
        val base = parts.joinToString(" • ")
        infoView.text = if (epgNote.isNotBlank() && epgKey == it.key) base + "\n" + epgNote else base
    }

    // ------------------------------------------------------------------ راهنمای برنامه (EPG)

    private fun epgChannel(item: StreamItem): StreamChannel? =
        item.variants.getOrNull(varIdx)?.takeIf { it.epgUrl.isNotBlank() && it.tvgId.isNotBlank() }
            ?: item.variants.firstOrNull { it.epgUrl.isNotBlank() && it.tvgId.isNotBlank() }

    private fun fmtProg(p: TvrEpg.Prog): String {
        val t = TvrEpg.hhmm(p.start) + "–" + TvrEpg.hhmm(p.stop)
        return (if (en()) t else TehranTime.faDigits(t)) + "  " + p.title
    }

    /** «الان / بعدی» را در پس‌زمینه می‌گیرد و زیر نام کانال نشان می‌دهد. بدون EPG چیزی نشان داده نمی‌شود. */
    private fun loadEpg(item: StreamItem) {
        epgNote = ""
        epgList = emptyList()
        epgKey = item.key
        val ch = epgChannel(item) ?: return
        val app = applicationContext
        Thread {
            val list = try { TvrEpg.programmes(app, ch.epgUrl, ch.tvgId) } catch (_: Throwable) { emptyList() }
            runOnUiThread {
                if (isFinishing || isDestroyed || cur?.key != item.key) return@runOnUiThread
                epgList = list
                refreshEpgNote()
            }
        }.start()
    }

    private fun refreshEpgNote() {
        val it = cur ?: return
        val (now, next) = TvrEpg.nowNext(epgList)
        epgNote = listOfNotNull(
            now?.let { AppLang.t("الان: ", "Now: ") + fmtProg(it) },
            next?.let { AppLang.t("بعدی: ", "Next: ") + fmtProg(it) }
        ).joinToString("\n")
        epgKey = it.key
        updateInfo()
    }

    private fun showGuide() {
        val it = cur ?: return
        if (epgChannel(it) == null) {
            toast(AppLang.t("این کانال راهنمای برنامه (EPG) ندارد؛ فهرست‌هایی که آدرس EPG دارند (مثل اشتراک Xtream یا M3U با url-tvg) پشتیبانی می‌شوند.", "This channel has no program guide (EPG); lists that provide an EPG url (Xtream, or M3U with url-tvg) are supported."))
            return
        }
        if (epgList.isEmpty()) {
            toast(AppLang.t("راهنما هنوز دریافت نشده یا برنامه‌ای برای این کانال نیست.", "The guide isn't loaded yet or has no programmes for this channel."))
            return
        }
        val now = System.currentTimeMillis()
        val shown = epgList.filter { p -> p.stop > now }
        val labels = shown.map { p -> (if (p.start <= now) "▶ " else "") + fmtProg(p) }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("📅 راهنمای برنامه: ", "📅 Guide: ") + it.name)
            .setItems(labels) { _, i ->
                val p = shown[i]
                AlertDialog.Builder(this)
                    .setTitle(p.title)
                    .setMessage(fmtProg(p) + (if (p.desc.isNotBlank()) "\n\n" + p.desc else ""))
                    .setPositiveButton(AppLang.t("باشه", "OK"), null)
                    .setNeutralButton(AppLang.t("🔔 یادآور", "🔔 Remind me")) { _, _ -> TvrReminders.showAddDialog(this, it, p) }
                    .showStyled()
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    // ------------------------------------------------------------------ فقط صدا

    private fun toggleAudioOnly() {
        val p = player ?: return
        audioOnly = !audioOnly
        val b = p.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, audioOnly)
        p.trackSelectionParameters = b.build()
        toast(
            if (audioOnly) AppLang.t("فقط صدا روشن شد: تصویر دریافت نمی‌شود (اینترنت کمتر). پخش با رفتن به پس‌زمینه ادامه می‌یابد.", "Audio only on: no video is downloaded (less data). Playback continues in the background.")
            else AppLang.t("تصویر دوباره روشن شد", "Video is back on")
        )
        updateInfo()
    }

    // ------------------------------------------------------------------ پخش

    private fun initPlayer() {
        val ts = DefaultTrackSelector(this)
        val lc = DefaultLoadControl.Builder().setBufferDurationsMs(15_000, 50_000, 2_500, 5_000).build()
        val p = ExoPlayer.Builder(this, live!!.renderersFactory(this))
            .setTrackSelector(ts)
            .setLoadControl(lc)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .build()
        p.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                when (state) {
                    Player.STATE_BUFFERING -> loading.visibility = View.VISIBLE
                    Player.STATE_READY -> {
                        loading.visibility = View.GONE; hideError(); retries = 0
                        // پخش موفق: حلقهٔ «لینک بعدی» و علت شکست قبلیِ این لینک پاک می‌شود
                        triedUrls.clear()
                        lastErrorText = ""
                        lastFailCode = 0
                        lastFailKind = ""
                        lastFailDateMs = 0L
                        cur?.variants?.getOrNull(varIdx)?.url?.let { u ->
                            TvrHealth.mark(applicationContext, u, TvrHealth.OK)
                            StreamFailLog.clear(applicationContext, u)
                        }
                        maybeHintHls()
                    }
                    else -> {}
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playPause.text = if (isPlaying) "⏸" else "▶"
            }

            override fun onTracksChanged(tracks: Tracks) { updateInfo() }

            override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) { updateInfo() }

            override fun onPlayerError(error: PlaybackException) { handleError(error) }
        })
        // خطاهای شبکهٔ مانیفست یا قطعه (حتی اگر هنوز تلاش مجدد می‌شود): کد HTTP و ساعت سرور برای توضیح ساده
        p.addAnalyticsListener(object : AnalyticsListener {
            override fun onLoadError(
                eventTime: AnalyticsListener.EventTime,
                loadEventInfo: LoadEventInfo,
                mediaLoadData: MediaLoadData,
                error: IOException,
                wasCanceled: Boolean
            ) {
                if (!wasCanceled) noteLoadError(mediaLoadData.dataType, error)
            }
        })
        playerView.player = p
        player = p
        applyQuality()
    }

    private fun formatsFor(url: String): List<String?> {
        val l = url.lowercase(Locale.ROOT)
        val path = l.substringBefore('?')
        return when {
            // بعضی آدرس‌های «.m3u8» در واقع جریان خام TS می‌دهند؛ اگر HLS خوانده نشد، TS امتحان می‌شود
            l.contains(".m3u8") -> listOf(MimeTypes.APPLICATION_M3U8, MimeTypes.VIDEO_MP2T)
            path.endsWith(".mpd") -> listOf(null)
            l.startsWith("udp://") -> listOf(MimeTypes.VIDEO_MP2T)
            path.endsWith(".ts") || path.endsWith(".mp4") || path.endsWith(".mkv") || path.endsWith(".flv") -> listOf(null)
            // آدرس بدون پسوند (مثل بیشتر سرویس‌های IPTV): اول تشخیص خودکار، بعد HLS، بعد TS
            else -> listOf(null, MimeTypes.APPLICATION_M3U8, MimeTypes.VIDEO_MP2T)
        }
    }

    private fun startChannel(item: StreamItem, variant: Int) {
        cur = item
        radioView.text = "📻\n" + item.name
        radioView.visibility = if (isRadio()) View.VISIBLE else View.GONE
        // برای رادیو صفحه می‌تواند خاموش شود (مصرف باتری کمتر)
        if (isRadio()) window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        player?.setWakeMode(if (isRadio()) C.WAKE_MODE_NETWORK else C.WAKE_MODE_NONE)
        // لینک‌های امتحان‌شده فقط تا عوض‌شدن کانال نگه داشته می‌شوند (تعویض لینک همان کانال آن‌ها را نگه می‌دارد)
        if (triedFor != item.key) {
            triedUrls.clear()
            triedFor = item.key
            TvrPlus.countPlay(this, item)
            lastErrorText = ""
        }
        varIdx = variant.coerceIn(0, item.variants.lastIndex)
        formats = formatsFor(item.variants[varIdx].url)
        attempt = 0
        retries = 0
        authProblem = false
        headerFallback = false
        lenientHls = false
        lastFailCode = 0
        lastFailKind = ""
        lastFailDateMs = 0L
        // «ثبت‌نشدن کانال‌های ۱۸+ در اخیر» و «جلوگیری از اسکرین‌شات» (هر دو اختیاری، از ابزارهای ۱۸+)
        if (!(item.info.adult && TvrAdultTools.noHistory(this))) TvrStore.addRecent(this, item.key)
        TvrAdultPrivacy.applySecure(this, item.info.adult && TvrAdultTools.secureScreen(this))
        TvrStore.setLastVariant(this, item.key, varIdx)
        // پیش‌تنظیم ترجمه/دوبلهٔ این کانال (یا بازگشت به تنظیمات عمومی)؛ باید پیش از شروع پخش و تشخیص صدا اعمال شود
        try { TvrChannelPresets.applyFor(applicationContext, item.key) } catch (_: Throwable) {}
        StreamLiveSubs.onChannelChanged()
        live?.onSourceChanged()
        prepareCurrent()
        loadEpg(item)
        cast?.channelChanged()
    }

    private fun buildSource(ch: StreamChannel, headers: Map<String, String>, mime: String?): MediaSource {
        val ua = headers.entries.firstOrNull { it.key.equals("User-Agent", true) }?.value ?: TvrRepo.DEFAULT_UA
        val http = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
            .setUserAgent(ua)
            .setDefaultRequestProperties(headers.filterKeys { !it.equals("User-Agent", true) })
        val mb = MediaItem.Builder().setUri(ch.url)
        if (mime != null) mb.setMimeType(mime)
        // ترجمه/دوبلهٔ زنده: پلیر عمداً عقب‌تر از لبهٔ زنده پخش می‌کند تا صدای خوانده‌شده با FFmpeg جدا جلوتر باشد
        live?.liveEdgeLiveConfiguration()?.let { mb.setLiveConfiguration(it) }
        val dsf = DefaultDataSource.Factory(this, http)
        if (lenientHls && MovieFormat.isHls(ch.url) && mime != MimeTypes.VIDEO_MP2T) {
            // استریم‌های IPTV ناقص: کلیدفریم غیر IDR و تشخیص واحد دسترسی را مجاز می‌کند و کدک‌ها را از خود قطعه می‌خواند
            val flags = DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS
            return HlsMediaSource.Factory(dsf)
                .setExtractorFactory(DefaultHlsExtractorFactory(flags, true))
                .setAllowChunklessPreparation(false)
                .createMediaSource(mb.build())
        }
        return DefaultMediaSourceFactory(dsf).createMediaSource(mb.build())
    }

    /** هدرهای «مرورگرمانند» برای سرورهایی که بدون Referer/Origin ۴۰۳ می‌دهند. */
    private fun withBrowserHeaders(url: String, h: Map<String, String>): Map<String, String> {
        val out = LinkedHashMap(h)
        try {
            val u = java.net.URI(url)
            val origin = u.scheme + "://" + u.host + (if (u.port > 0) ":" + u.port else "")
            if (out.keys.none { it.equals("Referer", true) }) out["Referer"] = "$origin/"
            if (out.keys.none { it.equals("Origin", true) }) out["Origin"] = origin
        } catch (_: Throwable) {
        }
        return out
    }

    private fun online(): Boolean = try {
        (getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).activeNetwork != null
    } catch (_: Throwable) { true }

    private fun prepareCurrent() {
        val p = player ?: return
        val item = cur ?: return
        val ch = item.variants[varIdx]
        var headers = TvrRepo.headersFor(this, item, ch)
        if (headerFallback) headers = withBrowserHeaders(ch.url, headers)
        live?.requestHeaders = headers
        live?.liveEdgeUrl = if (liveSupported()) ch.url else null
        hideError()
        loading.visibility = View.VISIBLE
        p.setMediaSource(buildSource(ch, headers, formats.getOrNull(attempt)))
        p.prepare()
        // وقتی روی تلویزیون پخش می‌شود، گوشی ساکت می‌ماند
        p.playWhenReady = cast?.casting != true
        updateTitle()
    }

    private fun retryNow() {
        attempt = 0
        retries = 0
        prepareCurrent()
    }

    /** «🩺 بررسی این کانال»: علت مشکل را مرحله‌به‌مرحله نشان می‌دهد ([StreamDiagnose]). */
    private fun runDiagnose() {
        val item = cur ?: return
        val ch = item.variants.getOrNull(varIdx) ?: return
        StreamDiagnose.show(this, item.name, ch.url, TvrRepo.headersFor(this, item, ch))
    }

    private fun httpCodeOf(e: Throwable): Int {
        var t: Throwable? = e
        while (t != null) {
            if (t is HttpDataSource.InvalidResponseCodeException) return t.responseCode
            t = t.cause
        }
        return 0
    }

    /** ساعت سرور (میلی‌ثانیه) از سرآیند Dateِ پاسخ خطا؛ ۰ اگر نبود. */
    private fun dateHeaderMs(e: Throwable): Long {
        var t: Throwable? = e
        while (t != null) {
            if (t is HttpDataSource.InvalidResponseCodeException) {
                return try {
                    // headerFields ممکن است در زمان اجرا null باشد (سرورهای +۱۸/CDN)؛ کلید و مقدارها هم
                    val hf: Map<String?, List<String?>?>? = t.headerFields as? Map<String?, List<String?>?>
                    var r = 0L
                    if (hf != null) {
                        for (entry in hf.entries) {
                            val k = entry.key ?: continue
                            if (k.equals("Date", true)) {
                                r = StreamErrorExplain.parseHttpDate(entry.value?.firstOrNull())
                                break
                            }
                        }
                    }
                    r
                } catch (_: Throwable) {
                    0L
                }
            }
            t = t.cause
        }
        return 0L
    }

    /** از AnalyticsListener: هر خطای HTTP مانیفست یا قطعه را (کد، نوع، ساعت سرور) برای توضیح ساده نگه می‌دارد. */
    private fun noteLoadError(dataType: Int, error: IOException) {
        try {
            noteLoadErrorImpl(dataType, error)
        } catch (_: Throwable) {
            // فقط برای توضیح خطاست؛ نباید برنامه را ببندد
        }
    }

    private fun noteLoadErrorImpl(dataType: Int, error: IOException) {
        val code = httpCodeOf(error)
        if (code <= 0) return
        lastFailCode = code
        val d = dateHeaderMs(error)
        if (d > 0L) lastFailDateMs = d
        lastFailKind = when (dataType) {
            C.DATA_TYPE_MANIFEST -> AppLang.t("مانیفست", "manifest")
            C.DATA_TYPE_MEDIA, C.DATA_TYPE_MEDIA_INITIALIZATION -> AppLang.t("قطعه", "segment")
            else -> ""
        }
    }

    /** " (HTTP 403 · seg.m4s)": کد وضعیت و نام فایلی که خطا داده (مانیفست یا قطعه)؛ آدرس کامل (بدون توکن) در Logcat با تگ TvrPlayer. */
    private fun httpDetail(e: Throwable, code: Int): String {
        if (code <= 0) return ""
        var t: Throwable? = e
        while (t != null) {
            if (t is HttpDataSource.InvalidResponseCodeException) {
                val spec: androidx.media3.datasource.DataSpec? = t.dataSpec
                val uri: android.net.Uri? = spec?.uri
                val name = uri?.lastPathSegment.orEmpty().take(40)
                android.util.Log.e("TvrPlayer", "HTTP ${t.responseCode} ${StreamRedact.redact(uri?.toString().orEmpty())}")
                return " (HTTP $code" + (if (name.isNotEmpty()) " \u00B7 $name" else "") + ")"
            }
            t = t.cause
        }
        return " (HTTP $code)"
    }

    private fun handleError(e: PlaybackException) {
        val p = player ?: return
        val item = cur ?: return
        if (e.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
            p.seekToDefaultPosition()
            p.prepare()
            return
        }
        val code = httpCodeOf(e)
        lastErrorText = e.errorCodeName + httpDetail(e, code)
        lastFailCode = code
        val fatalDate = dateHeaderMs(e)
        if (fatalDate > 0L) lastFailDateMs = fatalDate
        val url = item.variants.getOrNull(varIdx)?.url
        if ((code == 400 || code == 416) && !headerFallback && TvrStore.channelCred(this, item.key) == null) {
            // بعضی CDNها بدون هدرهای مرورگرمانند ۴۰۰/۴۱۶ می‌دهند: یک بار با آن‌ها دوباره امتحان می‌شود
            headerFallback = true
            loading.visibility = View.VISIBLE
            prepareCurrent()
            return
        }
        if (code == 401 || code == 403) {
            // اول یک بار با Referer/Origin مرورگرمانند (اگر کاربر رمز اختصاصی نگذاشته)
            if (!headerFallback && TvrStore.channelCred(this, item.key) == null) {
                headerFallback = true
                loading.visibility = View.VISIBLE
                prepareCurrent()
                return
            }
            // نیاز به رمز یا محدودیت منطقه‌ای: نه قالب عوض می‌شود نه تکرار می‌شود
            if (nextVariant()) return
            // لینک‌های توکن‌دار بعد از مدتی ۴۰۳ می‌دهند؛ لینک تازه شاید کار کند
            if (autoRefreshLinks(item)) return
            authProblem = true
            showError(AppLang.t(
                "سرور دسترسی را رد کرد (کد ${n(code)}). یا این کانال نام کاربری و رمز (اشتراک) می‌خواهد، یا فقط در منطقه‌ای دیگر قابل پخش است (با VPN هم ممکن است رد شود).",
                "The server refused access (code $code). This channel may need a username and password (a subscription) or be limited to another region (a VPN may still be refused)."
            ), true, true)
            return
        }
        if (code == 404 || code == 410) {
            // لینک منقضی/حذف‌شده: تکرار فایده ندارد؛ فوری سراغ لینک بعدی یا لینک تازه
            url?.let { u -> TvrHealth.mark(applicationContext, u, TvrHealth.DEAD) }
            if (nextVariant()) return
            if (autoRefreshLinks(item)) return
            showError(AppLang.t(
                "لینک این کانال منقضی یا حذف شده است (کد ${n(code)}). «به‌روزرسانی لینک‌های این کانال» را بزنید.",
                "This channel's link has expired or been removed (code $code). Tap “Refresh this channel's links”."
            ), false, true)
            return
        }
        val formatError = e.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
            e.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
            e.errorCode == PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED ||
            e.errorCode == PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED
        if (formatError && attempt + 1 < formats.size) {
            attempt++
            prepareCurrent()
            return
        }
        // آخرین شانس برای استریم‌های HLS ناقص: استخراج‌گر سخت‌گیرانه‌تر
        if (formatError && !lenientHls && url != null && MovieFormat.isHls(url)) {
            lenientHls = true
            attempt = 0
            prepareCurrent()
            return
        }
        if (!formatError && retries < 2) {
            retries++
            loading.visibility = View.VISIBLE
            handler.postDelayed({ if (player != null) prepareCurrent() }, 2000L * retries)
            return
        }
        // فقط وقتی اینترنت وصل است لینک «مرده» ثبت می‌شود (قطعی اینترنت یا تعویض VPN نباید کانال را خراب کند)
        if (online()) url?.let { u -> TvrHealth.mark(applicationContext, u, TvrHealth.DEAD) }
        if (nextVariant()) return
        if (online() && autoRefreshLinks(item)) return
        showError(AppLang.t(
            "پخش نشد (${e.errorCodeName}). ممکن است لینک قطع شده، محدود به منطقه یا دارای رمزنگاری DRM باشد. «به‌روزرسانی لینک‌های این کانال» را امتحان کنید.",
            "Couldn't play (${e.errorCodeName}). The link may be down, region-limited or DRM-protected. Try “Refresh this channel's links”."
        ), false, true)
    }

    /** یک بار برای هر کانال، لینک‌های تازه را خودکار می‌گیرد. true = شروع شد. */
    private fun autoRefreshLinks(item: StreamItem): Boolean {
        if (refreshing || !refreshedKeys.add(item.key)) return false
        refreshLinks(item, false)
        return true
    }

    /**
     * فهرست‌های کانال را دوباره از اینترنت می‌گیرد، کانال را با همان کلید پیدا می‌کند و اگر لینک تازه‌ای
     * (غیر از لینک‌های فعلی) داشته باشد با آن پخش را دوباره شروع می‌کند.
     */
    private fun refreshLinks(item: StreamItem, manual: Boolean) {
        if (refreshing) return
        refreshing = true
        hideError()
        loading.visibility = View.VISIBLE
        toast(AppLang.t("در حال گرفتن لینک‌های تازهٔ این کانال…", "Fetching fresh links for this channel…"))
        val app = applicationContext
        val key = item.key
        val oldUrls = item.variants.map { it.url }.toSet()
        Thread {
            val fresh = try { TvrRepo.refreshItem(app, key) } catch (_: Throwable) { null }
            runOnUiThread {
                refreshing = false
                if (isFinishing || isDestroyed || cur?.key != key) return@runOnUiThread
                if (fresh == null) {
                    showError(AppLang.t(
                        "گرفتن لینک‌های تازه ناموفق بود. اینترنت (یا VPN) را بررسی و دوباره امتحان کنید.",
                        "Couldn't fetch fresh links. Check your internet (or VPN) and try again."
                    ), false)
                    return@runOnUiThread
                }
                val idx = fresh.variants.indexOfFirst { it.url !in oldUrls }
                if (idx < 0) {
                    showError(AppLang.t(
                        "لینک تازه‌ای برای این کانال در منبع‌ها پیدا نشد. ممکن است کانال موقتاً قطع باشد؛ بعداً دوباره امتحان کنید یا کانال دیگری ببینید.",
                        "No new link for this channel was found in the sources. The channel may be down for now; try again later or pick another channel."
                    ), false)
                    return@runOnUiThread
                }
                toast(AppLang.t("لینک تازه پیدا شد؛ پخش دوباره شروع می‌شود", "Found a fresh link; restarting playback"))
                startChannel(fresh, idx)
            }
        }.start()
    }

    /**
     * به لینک بعدیِ همین کانال می‌رود؛ false اگر لینک دیگری نیست. لینک فعلی با علت شکست در [StreamFailLog] ثبت می‌شود
     * و [TvrFailover] بهترین لینکِ امتحان‌نشده را برمی‌گزیند (HLS اول اگر تنظیمش روشن باشد؛ سالم‌ها اول؛ مرده‌ها و شکست‌خورده‌ها آخر یا هیچ).
     */
    private fun nextVariant(): Boolean {
        val item = cur ?: return false
        val curUrl = item.variants.getOrNull(varIdx)?.url ?: return false
        triedUrls.add(curUrl)
        if (lastErrorText.isNotBlank()) StreamFailLog.record(applicationContext, curUrl, lastErrorText)
        val next = TvrFailover.next(this, item, curUrl, triedUrls) ?: return false
        val idx = item.variants.indexOf(next)
        if (idx < 0) return false
        toast(AppLang.t("لینک بعدی این کانال امتحان می‌شود…", "Trying this channel's next link…"))
        startChannel(item, idx)
        return true
    }

    /**
     * «این لینک خراب است»: لینک فعلی علامت می‌خورد، منبع‌ها دوباره خوانده می‌شود و سالم‌ترین لینک جایگزین همان لحظه پخش می‌شود.
     */
    private fun reportBrokenLink() {
        val item = cur ?: return
        val bad = item.variants.getOrNull(varIdx) ?: return
        if (reporting) return
        reporting = true
        hideError()
        loading.visibility = View.VISIBLE
        toast(AppLang.t("لینک علامت زده شد؛ در حال یافتن جایگزین از منبع‌ها…", "Link flagged; looking for a replacement in the sources…"))
        val app = applicationContext
        val key = item.key
        val url = bad.url
        StreamFailLog.record(app, url, AppLang.t("گزارش کاربر: لینک خراب است", "User report: link is broken"))
        triedUrls.add(url)
        Thread {
            val rep = try { TvrRepo.replaceBroken(app, key, url) } catch (_: Throwable) { null }
            runOnUiThread {
                reporting = false
                if (isFinishing || isDestroyed || cur?.key != key) return@runOnUiThread
                loading.visibility = View.GONE
                val next = rep?.item
                if (rep != null && next != null && rep.index >= 0) {
                    raceCache.remove(key)
                    toast(TvrUpdateUi.replacementMessage(rep))
                    startChannel(next, rep.index)
                } else {
                    lastErrorText = ""
                    showError(TvrUpdateUi.replacementMessage(rep), false)
                }
            }
        }.start()
    }

    // ------------------------------------------------------------------ خطا: توضیح ساده و دکمهٔ رفع

    /** توضیح سادهٔ آخرین خطای HTTP (ارقام فارسی شده)؛ null اگر علت مشخصی نمی‌شناسیم. */
    private fun explainNow(): StreamExplained? {
        val item = cur ?: return null
        if (lastFailCode <= 0) return null
        val skew = StreamErrorExplain.skewSec(lastFailDateMs, System.currentTimeMillis())
        val ex = StreamErrorExplain.explain(lastFailCode, skew, StreamPlayerAssist.isVpnActive(this), item.variants.size > 1, en()) ?: return null
        return if (en()) ex else StreamExplained(TehranTime.faDigits(ex.title), TehranTime.faDigits(ex.detail), ex.actions)
    }

    /** دکمه‌های رفع مشکل در پنجرهٔ خطا («تلاش دوباره» و «به‌روزرسانی لینک‌ها» از قبل پایین پنجره هستند). */
    private fun populateFixRow(ex: StreamExplained?, auth: Boolean) {
        if (!::fixRow.isInitialized) return
        fixRow.removeAllViews()
        if (ex == null) return
        for (a in ex.actions) {
            if (a == StreamFixAction.RETRY || a == StreamFixAction.REFRESH_LINKS) continue
            if (a == StreamFixAction.CREDENTIALS && auth) continue
            val b = tb(StreamErrorExplain.label(a, en())) { runFix(a) }
            b.setBackgroundColor(0x44FFFFFF)
            fixRow.addView(b)
        }
    }

    private fun runFix(a: StreamFixAction) {
        when (a) {
            StreamFixAction.DATE_SETTINGS -> {
                if (StreamPlayerAssist.openDateSettings(this)) retryAfterSettings = true
                else toast(AppLang.t("تنظیمات تاریخ و ساعت باز نشد", "Couldn't open date & time settings"))
            }
            StreamFixAction.CHANGE_VPN -> {
                if (StreamPlayerAssist.openVpnSettings(this)) retryAfterSettings = true
                else toast(AppLang.t("تنظیمات VPN باز نشد", "Couldn't open VPN settings"))
            }
            StreamFixAction.REFRESH_LINKS -> cur?.let { refreshLinks(it, true) }
            StreamFixAction.OTHER_LINK -> showVariants()
            StreamFixAction.CREDENTIALS -> showCredDialog()
            StreamFixAction.RETRY -> retryNow()
            StreamFixAction.EXTERNAL_PLAYER -> openExternalPlayer()
        }
    }

    private fun showError(msg: String, auth: Boolean, explain: Boolean = false) {
        loading.visibility = View.GONE
        // توضیح سادهٔ علت (ساعت گوشی، VPN، لینک منقضی) فقط برای خطاهای مرگبارِ پخش؛ پیام‌های دیگر (مثل نشدن گرفتن لینک تازه) همان متن خودشان
        val ex = if (explain) explainNow() else null
        val body = if (ex != null) ex.title + "\n" + ex.detail else msg
        // کد خطا و نام فایل (مثل «HTTP 403 · seg.m4s») زیر پیام نشان داده می‌شود
        errorText.text = if (lastErrorText.isNotBlank() && !body.contains(lastErrorText)) body + "\n\n" + lastErrorText else body
        populateFixRow(ex, auth)
        // وقتی هیچ لینکی از این کانال پخش نشد، کانال مشابه پیشنهاد می‌شود
        val failed = cur
        if (explain && failed != null && ::fixRow.isInitialized) {
            val similar = tb(AppLang.t("📺 کانال‌های مشابه", "📺 Similar channels")) {
                TvrPlus.similar(this, failed) { startChannelSmart(it, TvrStore.lastVariant(this, it.key)) }
            }
            similar.setBackgroundColor(0x44FFFFFF)
            fixRow.addView(similar)
        }
        credButton.visibility = if (auth) View.VISIBLE else View.GONE
        errorBox.visibility = View.VISIBLE
        // علت را برای نشان ⚠ کنار کانال نگه می‌داریم
        if (lastErrorText.isNotBlank()) {
            cur?.variants?.getOrNull(varIdx)?.url?.let { u -> StreamFailLog.record(applicationContext, u, lastErrorText) }
            updateInfo()
        }
        setControls(true)
    }

    private fun hideError() {
        errorBox.visibility = View.GONE
    }

    /** لینک را (با هدرهای لازم) در پلیر دیگری مثل VLC یا MX Player باز می‌کند. */
    private fun openExternalPlayer() {
        val item = cur ?: return
        val ch = item.variants.getOrNull(varIdx) ?: return
        val headers = TvrRepo.headersFor(this, item, ch)
        if (!StreamPlayerAssist.openExternal(this, ch.url, item.name, headers)) {
            toast(AppLang.t("پلیر دیگری برای باز کردن این لینک پیدا نشد (مثلاً VLC یا MX Player را نصب کنید)", "No other player found for this link (e.g. install VLC or MX Player)"))
        }
    }

    /** گزارش خطا به کلیپ‌بورد کپی می‌شود بدون توکن، کلید، رمز و user:pass@ ([StreamRedact]). */
    private fun copySafeReport() {
        val item = cur ?: return
        val url = item.variants.getOrNull(varIdx)?.url ?: return
        val skew = StreamErrorExplain.skewSec(lastFailDateMs, System.currentTimeMillis())
        val txt = StreamPlayerAssist.safeReport(
            item.name, url, varIdx, item.variants.size, lastErrorText, lastFailCode, lastFailKind,
            skew, lastFailDateMs > 0L, StreamPlayerAssist.isVpnActive(this)
        )
        (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("sat-report", txt))
        toast(AppLang.t("گزارش کپی شد؛ توکن‌ها و رمزها پنهان شده‌اند", "Report copied; tokens and passwords are hidden"))
    }

    private fun togglePlay() {
        val p = player ?: return
        if (p.isPlaying) p.pause() else {
            // بعد از مکث طولانی در پخش زنده، به لبهٔ زنده برمی‌گردیم
            p.seekToDefaultPosition()
            p.play()
        }
    }

    /**
     * شروع کانال از «بهترین لینک»: برای کانالِ چندلینکی، لینک‌ها هم‌زمان و سریع آزموده می‌شوند و سالم‌ترین/سریع‌ترین
     * اول پخش می‌شود (به‌جای ترتیب ذخیره‌شده). تا ۱۰ دقیقه نتیجه نگه داشته می‌شود. با خاموش بودن گزینه، آفلاین بودن یا
     * تک‌لینک بودن همان رفتار قبلی است.
     * همهٔ این مسیرها از [TvrFailover.preferredStart] می‌گذرند: اگر کانال لینک HLS هم دارد، اول آن پخش می‌شود تا
     * ترجمه و دوبلهٔ زنده کار کند (با تنظیم «HLS اول» در «امکانات هوشمند» خاموش می‌شود).
     */
    private fun startChannelSmart(item: StreamItem, fallbackVariant: Int) {
        val token = ++raceToken
        if (!StreamSmartSettings.bestLink(this) || item.variants.size < 2 || !online()) {
            startChannel(item, TvrFailover.preferredStart(this, item, fallbackVariant))
            return
        }
        val hit = raceCache[item.key]
        if (hit != null && System.currentTimeMillis() - hit.first < RACE_TTL_MS && hit.second in item.variants.indices) {
            startChannel(item, TvrFailover.preferredStart(this, item, hit.second))
            return
        }
        loading.visibility = View.VISIBLE
        titleView.text = item.name
        val app = applicationContext
        Thread {
            val idx = try { TvrHealth.raceBest(app, item) } catch (_: Throwable) { fallbackVariant }
            runOnUiThread {
                if (isFinishing || isDestroyed || token != raceToken) return@runOnUiThread
                raceCache[item.key] = System.currentTimeMillis() to idx
                val finalIdx = TvrFailover.preferredStart(this, item, idx)
                if (finalIdx != idx) {
                    toast(AppLang.t("لینک HLS انتخاب شد تا ترجمه و دوبلهٔ زنده کار کند", "An HLS link was chosen so live translation and dubbing can work"))
                } else if (idx != fallbackVariant) {
                    toast(AppLang.t("لینک ${n(idx + 1)} سریع‌تر و سالم‌تر بود؛ از همان پخش می‌شود", "Link ${idx + 1} was faster and healthier; playing from it"))
                }
                startChannel(item, finalIdx)
            }
        }.start()
    }

    // ------------------------------------------------------------------ حالت شبیه تلویزیون

    private fun showHud(t: String) {
        if (!::hud.isInitialized) return
        hud.text = t
        hud.visibility = View.VISIBLE
        handler.removeCallbacks(hideHud)
        handler.postDelayed(hideHud, 900)
    }

    private fun currentBrightness(): Float {
        val b = window.attributes.screenBrightness
        if (b >= 0f) return b
        return try {
            android.provider.Settings.System.getInt(contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS) / 255f
        } catch (_: Throwable) { 0.5f }
    }

    /** ۱۰ ثانیه عقب/جلو؛ فقط در پخش‌هایی که بافر (پنجرهٔ قابل‌جستجو) دارند. */
    private fun seekBy(deltaMs: Long) {
        val p = player ?: return
        val dur = p.duration
        val seekable = try { p.isCurrentMediaItemSeekable } catch (_: Throwable) { false }
        val target = if (seekable) TvSeekMath.target(p.currentPosition, deltaMs, if (dur == C.TIME_UNSET) 0L else dur) else -1L
        if (target < 0L) {
            showHud(AppLang.t("این پخش بافر ندارد", "This stream has no buffer"))
            return
        }
        if (deltaMs > 0 && TvSeekMath.reachesLiveEdge(target, dur)) p.seekToDefaultPosition() else p.seekTo(target)
        showHud((if (deltaMs < 0) "⏪ " else "⏩ ") + n((Math.abs(deltaMs) / 1000).toInt()) + AppLang.t(" ثانیه", " s"))
    }

    private fun pressDigit(d: Int) {
        val t = tvEntry.press(d, System.currentTimeMillis())
        showHud("🔢 " + (if (en()) t else TehranTime.faDigits(t)))
        handler.removeCallbacks(numberRunnable)
        handler.postDelayed(numberRunnable, if (tvEntry.isFull) 0L else 1500L)
    }

    private fun zapToIndex(idx: Int) {
        val key = TvrSession.queue.getOrNull(idx) ?: return
        val next = TvrRepo.find(key) ?: return
        if (TvrParental.isLocked(this, next)) { toast(AppLang.t("این کانال قفل والدین دارد", "This channel is parental-locked")); return }
        startChannelSmart(next, TvrStore.lastVariant(this, next.key))
    }

    private fun showNumberDialog() {
        val q = TvrSession.queue
        if (q.isEmpty()) { toast(AppLang.t("فهرستی برای شماره‌گیری نیست", "No list to dial in")); return }
        val et = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            hint = AppLang.t("شمارهٔ کانال (۱ تا ${n(q.size)})", "Channel number (1 to ${q.size})")
            setSingleLine(true)
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("🔢 رفتن به شمارهٔ کانال", "🔢 Go to channel number"))
            .setView(et)
            .setPositiveButton(AppLang.t("برو", "Go")) { _, _ ->
                val v = et.text.toString().trim().toIntOrNull()
                if (v == null || v < 1 || v > q.size) toast(AppLang.t("شمارهٔ نامعتبر", "Invalid number")) else zapToIndex(v - 1)
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (!locked && StreamSmartSettings.tvMode(this)) {
            val d = when (keyCode) {
                in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> keyCode - KeyEvent.KEYCODE_0
                in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> keyCode - KeyEvent.KEYCODE_NUMPAD_0
                else -> -1
            }
            if (d >= 0) { pressDigit(d); return true }
            when (keyCode) {
                KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_PAGE_UP -> { zap(1); return true }
                KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_PAGE_DOWN -> { zap(-1); return true }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    // ------------------------------------------------------------------ پیش‌تنظیم کانال

    private fun showPresetDialog() {
        val item = cur ?: return
        TvrChannelPresets.showDialog(this, item) {
            // تنظیمات را همین حالا روی کانال فعلی اعمال کن (بدون راه‌اندازی دوبارهٔ پخش)
            try { TvrChannelPresets.applyFor(applicationContext, item.key) } catch (_: Throwable) {}
            live?.applySettingsNow()
        }
    }

    private fun zap(dir: Int) {
        val q = TvrSession.queue
        val curKey = cur?.key ?: return
        if (q.size < 2) { toast(AppLang.t("کانال دیگری در این فهرست نیست", "No other channel in this list")); return }
        val i = q.indexOf(curKey).let { if (it < 0) 0 else it }
        var tries = 0
        var j = i
        while (tries < q.size) {
            j = (j + dir + q.size) % q.size
            val next = TvrRepo.find(q[j])
            // کانال‌های قفل‌شدهٔ والدین هنگام زپینگ رد می‌شوند (بدون رمز باز نمی‌شوند)
            if (next != null && TvrParental.isLocked(this, next)) { tries++; continue }
            if (next != null) {
                startChannelSmart(next, TvrStore.lastVariant(this, next.key))
                return
            }
            tries++
        }
    }

    // ------------------------------------------------------------------ کیفیت و ترک‌ها

    private fun applyQuality() {
        val p = player ?: return
        val h = TvrStore.maxHeight(this)
        val b = p.trackSelectionParameters.buildUpon()
        when (h) {
            0 -> { b.setMaxVideoSize(Int.MAX_VALUE, Int.MAX_VALUE); b.setMaxVideoBitrate(Int.MAX_VALUE) }
            -1 -> { b.setMaxVideoSize(Int.MAX_VALUE, 360); b.setMaxVideoBitrate(700_000) }
            else -> { b.setMaxVideoSize(Int.MAX_VALUE, h); b.setMaxVideoBitrate(Int.MAX_VALUE) }
        }
        b.clearOverridesOfType(C.TRACK_TYPE_VIDEO)
        p.trackSelectionParameters = b.build()
    }

    private fun setQuality(h: Int) {
        TvrStore.setMaxHeight(this, h)
        applyQuality()
        toast(when (h) {
            0 -> AppLang.t("کیفیت: خودکار", "Quality: auto")
            -1 -> AppLang.t("صرفه‌جویی در داده فعال شد", "Data saver on")
            else -> AppLang.t("حداکثر کیفیت: ${n(h)}p", "Max quality: ${h}p")
        })
    }

    private fun trackLabel(f: Format, type: Int): String {
        return when (type) {
            C.TRACK_TYPE_VIDEO -> {
                var s = if (f.height > 0) n(f.height) + "p" else AppLang.t("ناشناس", "unknown")
                if (f.frameRate > 0) s += " " + n(Math.round(f.frameRate))
                if (f.bitrate > 0) s += " • " + n(f.bitrate / 1000) + " kbps"
                s
            }
            else -> {
                val name = f.label ?: f.language ?: AppLang.t("ترک", "Track")
                if (type == C.TRACK_TYPE_AUDIO && f.channelCount > 0) name + " • " + n(f.channelCount) + "ch" else name
            }
        }
    }

    private fun overrideTrack(g: Tracks.Group, index: Int) {
        val p = player ?: return
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, listOf(index)))
            .setTrackTypeDisabled(g.type, false)
            .build()
    }

    private fun showQualityDialog() {
        val p = player ?: return
        val cur = TvrStore.maxHeight(this)
        val items = ArrayList<String>()
        val acts = ArrayList<() -> Unit>()
        fun add(t: String, selected: Boolean = false, a: () -> Unit) { items.add((if (selected) "✓ " else "") + t); acts.add(a) }
        add(AppLang.t("🅰 خودکار (بهترین کیفیتِ ممکن)", "🅰 Auto (best possible)"), cur == 0) { setQuality(0) }
        for (h in intArrayOf(1080, 720, 480, 360, 240)) add(AppLang.t("حداکثر ${n(h)}p", "Up to ${h}p"), cur == h) { setQuality(h) }
        add(AppLang.t("💾 صرفه‌جویی در داده (۳۶۰p، حداکثر ۷۰۰ کیلوبیت)", "💾 Data saver (360p, max 700 kbps)"), cur == -1) { setQuality(-1) }
        val vids = p.currentTracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
        if (vids.any { it.length > 1 } || vids.size > 1) add(AppLang.t("🎚 انتخاب دستی کیفیت از لینک پخش…", "🎚 Pick a stream quality manually…")) { showManualVideo() }
        val ci = this.cur
        if (ci != null && ci.variants.size > 1) add(AppLang.t("🔁 لینک دیگر این کانال (${n(ci.variants.size)})…", "🔁 Other links of this channel (${ci.variants.size})…")) { showVariants() }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("کیفیت تصویر", "Video quality"))
            .setItems(items.toTypedArray()) { _, which -> acts[which]() }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun showManualVideo() {
        val p = player ?: return
        val entries = ArrayList<Pair<Tracks.Group, Int>>()
        for (g in p.currentTracks.groups) {
            if (g.type != C.TRACK_TYPE_VIDEO) continue
            for (i in 0 until g.length) if (g.isTrackSupported(i)) entries.add(g to i)
        }
        if (entries.isEmpty()) { toast(AppLang.t("ترکی برای انتخاب نیست", "No tracks to choose")); return }
        val sorted = entries.sortedByDescending { it.first.getTrackFormat(it.second).height }
        val labels = sorted.map { (g, i) -> (if (g.isTrackSelected(i)) "✓ " else "") + trackLabel(g.getTrackFormat(i), C.TRACK_TYPE_VIDEO) }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("کیفیت دستی", "Manual quality"))
            .setItems(labels.toTypedArray()) { _, which -> overrideTrack(sorted[which].first, sorted[which].second) }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun showVariants() {
        val item = cur ?: return
        val labels = item.variants.mapIndexed { i, v ->
            (if (i == varIdx) "✓ " else "") + n(i + 1) + ") " + (if (v.height > 0) n(v.height) + "p " else "") +
                (if (v.geoBlocked) AppLang.t("[محدود به منطقه] ", "[geo-blocked] ") else "") + v.url.substringAfter("://").substringBefore('/')
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("لینک‌های این کانال", "Links of this channel"))
            .setItems(labels.toTypedArray()) { _, which -> startChannel(item, which) }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun showTrackDialog(type: Int) {
        val p = player ?: return
        val groups = p.currentTracks.groups.filter { it.type == type }
        val entries = ArrayList<Pair<Tracks.Group, Int>>()
        for (g in groups) for (i in 0 until g.length) if (g.isTrackSupported(i)) entries.add(g to i)
        if (entries.isEmpty()) {
            toast(if (type == C.TRACK_TYPE_TEXT) AppLang.t("این کانال زیرنویس داخل استریم ندارد (برای زیرنویس زنده از «ترجمه و دوبله زنده» استفاده کنید)", "This channel has no embedded subtitles (use Live translate for live subtitles)")
            else AppLang.t("ترک صدای دیگری نیست", "No other audio track"))
            return
        }
        val labels = ArrayList<String>()
        if (type == C.TRACK_TYPE_TEXT) labels.add((if (p.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)) "✓ " else "") + AppLang.t("⛔ خاموش", "⛔ Off"))
        entries.forEach { (g, i) -> labels.add((if (g.isTrackSelected(i)) "✓ " else "") + trackLabel(g.getTrackFormat(i), type)) }
        AlertDialog.Builder(this)
            .setTitle(if (type == C.TRACK_TYPE_TEXT) AppLang.t("زیرنویس", "Subtitles") else AppLang.t("صدا", "Audio"))
            .setItems(labels.toTypedArray()) { _, which ->
                if (type == C.TRACK_TYPE_TEXT) {
                    if (which == 0) {
                        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
                    } else overrideTrack(entries[which - 1].first, entries[which - 1].second)
                } else overrideTrack(entries[which].first, entries[which].second)
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    // ------------------------------------------------------------------ ضبط

    /** هر ثانیه زمان و حجم ضبط را در دکمه تازه می‌کند (فقط وقتی ضبط در جریان است). */
    private val recTick = object : Runnable {
        override fun run() {
            if (StreamRecorder.state != StreamRecorder.State.IDLE) updateRecButton()
            // «الان / بعدی» هر نیم‌دقیقه با ساعت تازه می‌شود
            if (epgList.isNotEmpty() && (System.currentTimeMillis() / 1000) % 30L == 0L) refreshEpgNote()
            handler.postDelayed(this, 1000)
        }
    }

    private fun updateRecButton() {
        if (!::recBtn.isInitialized) return
        val sec = StreamRecorder.elapsedSec()
        recBtn.text = when (StreamRecorder.state) {
            StreamRecorder.State.IDLE -> AppLang.t("⏺ ضبط", "⏺ Record")
            StreamRecorder.State.FINISHING -> AppLang.t("⏳ در حال ذخیره…", "⏳ Saving…")
            StreamRecorder.State.RECORDING -> "⏹ " + AppLang.t("توقف ضبط", "Stop") + " " + clock(sec) +
                " · " + MovieFormat.bytes(StreamRecorder.currentSize, AppLang.isPersian)
        }
        recBtn.isEnabled = StreamRecorder.state != StreamRecorder.State.FINISHING
    }

    private fun clock(sec: Long): String {
        val h = sec / 3600
        val m = (sec % 3600) / 60
        val s = sec % 60
        val t = if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s) else String.format(Locale.US, "%02d:%02d", m, s)
        return if (en()) t else TehranTime.faDigits(t)
    }

    /** کلیپ لحظه‌ای: آخرین N ثانیه یا N ثانیهٔ بعد، بدون دوباره‌رمزگذاری. */
    private fun clipNow() {
        scheduleHide()
        val item = cur ?: return
        val ch = item.variants.getOrNull(varIdx) ?: return
        val headers = TvrRepo.headersFor(this, item, ch)
        StreamClip.showDialog(this, item.name, ch.url, headers, 6.0, { f ->
            toast(AppLang.t("کلیپ ذخیره شد", "Clip saved"))
            if (!isFinishing) RecordFollowUp.showDialog(this, f)
        }, { toast(it) })
    }

    /** دکمهٔ Chromecast در نوار بالا. */
    private fun setupCast() {
        val c = StreamCast(this, { player }, {
            val it0 = cur
            val ch = it0?.variants?.getOrNull(varIdx)
            if (it0 == null || ch == null) null else Triple(ch.url, it0.name, it0.logo)
        }) { on ->
            if (on) toast(AppLang.t(
                "روی تلویزیون پخش می‌شود. اگر کانال هدر ویژه یا رمز می‌خواهد، گیرنده نمی‌تواند آن را باز کند. ترجمه و دوبلهٔ زنده فقط روی گوشی کار می‌کند.",
                "Now casting. Channels that need special headers or a password may not open on the receiver. Live translation and dubbing work on the phone only."
            ))
        }
        cast = c
        // اگر ترجمه/دوبلهٔ زنده روشن است، پیش از ارسال می‌پرسیم (روی تلویزیون کار نمی‌کند)
        c.onSessionStart = { if (liveTranslateActive()) { askCastWithTranslation(); true } else false }
        val b = c.button() ?: return
        topBar.addView(b, topBar.childCount - 1, LinearLayout.LayoutParams(dp(40), dp(40)))
    }

    private fun toggleRecord() {
        scheduleHide()
        when (StreamRecorder.state) {
            StreamRecorder.State.RECORDING -> StreamRecorder.stop()
            StreamRecorder.State.FINISHING -> {}
            StreamRecorder.State.IDLE -> {
                val item = cur ?: return
                val ch = item.variants.getOrNull(varIdx) ?: return
                val headers = TvrRepo.headersFor(this, item, ch)
                val err = StreamRecorder.start(this, item.name, ch.url, headers, LiveTranslateSettings.recordLimitMin(this))
                if (err != null) toast(err)
                else toast(AppLang.t(
                    "ضبط شروع شد؛ با بستن این صفحه هم ادامه می‌یابد. برای پایان، «توقف ضبط» را بزنید.",
                    "Recording started; it continues even if you close this screen. Tap Stop to finish."
                ))
                updateRecButton()
            }
        }
    }

    // ------------------------------------------------------------------ ترجمه و دوبلهٔ زنده

    /** اندیس یک لینک HLSِ غیرمردهٔ همین کانال که فعلی نیست؛ -۱ اگر نیست. */
    private fun hlsIndexNow(): Int {
        val item = cur ?: return -1
        return TvrFailover.otherHlsIndex(this, item, varIdx)
    }

    /**
     * اگر ترجمه/دوبله روشن است ولی لینک فعلی HLS نیست و کانال لینک HLS دارد، یک‌بار (به ازای هر کانال) نکته می‌دهد
     * که برای دیدن زیرنویس و شنیدن دوبله باید به آن لینک برود.
     */
    private fun maybeHintHls() {
        val k = cur?.key ?: return
        if (k in hlsHinted || !liveTranslateActive() || liveSupported()) return
        if (hlsIndexNow() < 0) return
        hlsHinted.add(k)
        toast(AppLang.t(
            "ℹ ترجمه و دوبلهٔ زنده روی این لینک کار نمی‌کند، ولی این کانال لینک HLS هم دارد. از «🌐 تنظیمات ترجمه و دوبله» به آن بروید.",
            "ℹ Live translation and dubbing don't work on this link, but this channel also has an HLS link. Use “🌐 Translation & dubbing settings” to switch to it."
        ))
    }

    private fun offerHls(idx: Int) {
        val item = cur ?: return
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("🌐 ترجمه و دوبلهٔ زنده", "🌐 Live translation & dubbing"))
            .setMessage(AppLang.t(
                "ترجمه و دوبلهٔ زنده فقط روی لینک HLS (m3u8) کار می‌کند، و لینک فعلی این کانال HLS نیست. این کانال لینک HLS دارد؛ به آن بروم؟",
                "Live translation and dubbing only work on an HLS (m3u8) link, and this channel's current link isn't HLS. It has an HLS link; switch to it?"
            ))
            .setPositiveButton(AppLang.t("برو به لینک HLS", "Switch to the HLS link")) { _, _ -> startChannel(item, idx) }
            .setNegativeButton(AppLang.t("همین لینک", "Stay here"), null)
            .showStyled()
    }

    private fun openLiveTranslate() {
        if (!liveSupported()) {
            val i = hlsIndexNow()
            if (i >= 0) {
                offerHls(i)
                return
            }
            toast(AppLang.t("ترجمه و دوبلهٔ زنده فقط برای کانال‌هایی که لینکشان HLS (m3u8) است فعال است؛ از «لینک دیگر» در منوی کیفیت استفاده کنید", "Live translation and dubbing work only for HLS (m3u8) links; try another link from the Quality menu"))
            return
        }
        live?.showDialog()
    }

    // ------------------------------------------------------------------ امکانات مشترک با «پخش زنده فیلم»
    // قفل صفحه، اندازهٔ زیرنویس زنده، مینی‌پلیر خودکار، مشخصات پخش، ارسال به تلویزیون با انتخاب کاربر

    private fun sharedPrefs() = getSharedPreferences("live_movie", Context.MODE_PRIVATE)

    /** اندازهٔ زیرنویس زنده؛ همان تنظیمِ «پخش زنده فیلم» (بین دو پخش‌کننده مشترک است). */
    private fun capSizeSp(): Float = sharedPrefs().getFloat("sub_size", 17f).coerceIn(10f, 40f)

    private fun autoMini(): Boolean = sharedPrefs().getBoolean("auto_mini", true)

    private fun toggleAutoMini() {
        val v = !autoMini()
        sharedPrefs().edit().putBoolean("auto_mini", v).apply()
        toast(
            if (v) AppLang.t("با رفتن به صفحهٔ خانه، تصویر در تصویر (مینی‌پلیر) باز می‌شود", "Going Home opens picture-in-picture")
            else AppLang.t("با رفتن به صفحهٔ خانه، مینی‌پلیر باز نمی‌شود", "Going Home no longer opens picture-in-picture")
        )
    }

    private fun resizeName(): String = when (resizeModes[resizeIdx]) {
        AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AppLang.t("برش (زوم)", "Crop (zoom)")
        AspectRatioFrameLayout.RESIZE_MODE_FILL -> AppLang.t("پُر کردن", "Fill")
        else -> AppLang.t("متناسب", "Fit")
    }

    private val hideUnlock = Runnable { if (locked && ::unlockBtn.isInitialized) unlockBtn.visibility = View.GONE }

    private fun showUnlockTemporarily() {
        if (!::unlockBtn.isInitialized) return
        unlockBtn.visibility = View.VISIBLE
        handler.removeCallbacks(hideUnlock)
        handler.postDelayed(hideUnlock, 3000)
    }

    private fun setLocked(on: Boolean) {
        locked = on
        if (on) {
            setControls(false)
            showUnlockTemporarily()
            toast(AppLang.t("صفحه قفل شد؛ برای باز کردن، صفحه را لمس کنید", "Screen locked; tap the screen to unlock"))
        } else {
            if (::unlockBtn.isInitialized) unlockBtn.visibility = View.GONE
            setControls(true)
        }
    }

    private fun showCaptionSizeDialog() {
        var size = capSizeSp()
        val label = TextView(this).apply { textSize = 16f; gravity = Gravity.CENTER; setPadding(0, dp(8), 0, dp(8)) }
        fun refresh() { label.text = AppLang.t("اندازه: ", "Size: ") + n(size.toInt()) }
        refresh()
        val sb = SeekBar(this).apply {
            max = 30 // ۱۰ تا ۴۰
            progress = (size - 10f).toInt().coerceIn(0, 30)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) {
                    size = 10f + p
                    captionView.textSize = size
                    sharedPrefs().edit().putFloat("sub_size", size).apply()
                    refresh()
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0); addView(label); addView(sb) }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("اندازهٔ زیرنویس زنده", "Live subtitle size"))
            .setView(box)
            .setPositiveButton(AppLang.t("باشه", "OK"), null)
            .showStyled()
    }

    /** مشخصات فنی پخش فعلی (اندازه، فریم‌ریت، نرخ بیت، کدک، لینک). */
    private fun showStreamInfo() {
        val item = cur ?: return
        val p = player
        val sb = StringBuilder()
        sb.append(AppLang.t("نام: ", "Name: ")).append(item.name).append('\n')
        p?.videoFormat?.let { f ->
            if (f.width > 0) sb.append(AppLang.t("اندازهٔ تصویر: ", "Picture size: ")).append(f.width).append('×').append(f.height).append('\n')
            if (f.frameRate > 0f) sb.append(AppLang.t("فریم‌ریت: ", "Frame rate: ")).append(String.format(Locale.US, "%.1f", f.frameRate)).append('\n')
            if (f.bitrate > 0) sb.append(AppLang.t("نرخ بیت تصویر: ", "Video bitrate: ")).append(f.bitrate / 1000).append(" kbps").append('\n')
            f.codecs?.let { sb.append(AppLang.t("کدک تصویر: ", "Video codec: ")).append(it).append('\n') }
        }
        p?.audioFormat?.let { f ->
            f.codecs?.let { sb.append(AppLang.t("کدک صدا: ", "Audio codec: ")).append(it).append('\n') }
            if (f.channelCount > 0) sb.append(AppLang.t("کانال صدا: ", "Audio channels: ")).append(f.channelCount).append('\n')
        }
        val head = sb.toString().trim()
        val link = item.variants.getOrNull(varIdx)?.url
        val text = (if (en()) head else TehranTime.faDigits(head)) + (if (link != null) "\n" + AppLang.t("لینک: ", "Link: ") + link else "")
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("مشخصات پخش", "Stream info"))
            .setMessage(text)
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    // ---- ارسال به تلویزیون ----

    /** ترجمه/دوبلهٔ زندهٔ برنامه روشن است؟ */
    private fun liveTranslateActive(): Boolean = try {
        val a = applicationContext
        LiveTranslateSettings.placeEnabled(a) && (LiveTranslateSettings.audioEnabled(a) || LiveTranslateSettings.dubEnabled(a))
    } catch (_: Throwable) {
        false
    }

    /** وقتی تلویزیون وصل شد و ترجمه/دوبله روشن است: کاربر انتخاب می‌کند چه چیزی فرستاده شود. */
    private fun askCastWithTranslation() {
        if (isFinishing || isDestroyed) return
        val c = cast ?: return
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("📺 ارسال به تلویزیون", "📺 Send to the TV"))
            .setMessage(AppLang.t(
                "ترجمه و دوبلهٔ زنده فقط روی گوشی کار می‌کند و روی تلویزیون پخش نمی‌شود. می‌خواهید کانال اصلی (بدون ترجمه و دوبله) روی تلویزیون پخش شود، یا روی گوشی با ترجمه و دوبله بماند؟ (برای دیدن ترجمه/دوبله روی تلویزیون، کانال را ضبط کنید و نسخهٔ ساخته‌شده را در «پخش زنده فیلم» بفرستید.)",
                "Live translation and dubbing work on the phone only, not on the TV. Do you want the original channel (without translation and dubbing) on the TV, or keep it on the phone with translation and dubbing? (To see them on the TV, record the channel and send the finished version from “Live movie player”.)"
            ))
            .setPositiveButton(AppLang.t("پخش اصلی روی تلویزیون", "Original on the TV")) { _, _ -> c.startRemote() }
            .setNegativeButton(AppLang.t("ماندن روی گوشی (با ترجمه و دوبله)", "Keep on the phone (with translation and dubbing)"), null)
            .showStyled()
    }

    /** ارسال دستی کانال (وقتی کاربر قبلاً «ماندن روی گوشی» را انتخاب کرده بود). */
    private fun sendToTv() {
        val c = cast
        if (c == null || !c.available) {
            toast(AppLang.t("Cast روی این گوشی در دسترس نیست", "Cast isn't available on this phone"))
        } else if (!c.sessionAvailable) {
            toast(AppLang.t("اول از دکمهٔ Cast بالای صفحه، تلویزیون را انتخاب کنید", "First pick your TV with the Cast button at the top"))
        } else if (c.casting) {
            toast(AppLang.t("همین حالا روی تلویزیون پخش می‌شود", "It's already playing on the TV"))
        } else {
            c.startRemote()
        }
    }

    // ------------------------------------------------------------------ منوی «بیشتر»

    private fun showMore() {
        val labels = arrayOf(
            AppLang.t("🖼 حالت تصویر (مناسب، پر، کشیده)", "🖼 Picture mode (fit, zoom, stretch)"),
            AppLang.t("🌙 تایمر خواب", "🌙 Sleep timer"),
            AppLang.t("⧉ تصویر در تصویر (PiP)", "⧉ Picture-in-picture"),
            AppLang.t("🔐 نام کاربری و رمز این کانال", "🔐 Username and password for this channel"),
            AppLang.t("📋 کپی لینک پخش", "📋 Copy stream link"),
            AppLang.t("⚙ صفحهٔ کامل تنظیمات ترجمه و دوبله", "⚙ Full Translation and dubbing settings"),
            AppLang.t("🎞 ضبط‌های من (زیرنویس / دوبله)", "🎞 My recordings (subtitles / dubbing)"),
            AppLang.t("📅 راهنمای برنامه (الان و بعدی)", "📅 Program guide (now and next)"),
            if (audioOnly) AppLang.t("🖼 برگرداندن تصویر", "🖼 Turn video back on") else AppLang.t("🎧 فقط صدا (کم‌مصرف)", "🎧 Audio only (low data)"),
            AppLang.t("🔄 به‌روزرسانی لینک‌های این کانال", "🔄 Refresh this channel's links"),
            AppLang.t("⛶ تمام صفحه (افقی)", "⛶ Full screen (landscape)"),
            AppLang.t("🔢 رفتن به شمارهٔ کانال", "🔢 Go to channel number"),
            AppLang.t("🎛 پیش‌تنظیم ترجمه و دوبلهٔ این کانال", "🎛 Translation & dubbing preset for this channel"),
            AppLang.t("🔔 یادآورهای من", "🔔 My reminders"),
            AppLang.t("⚙ امکانات هوشمند (بهترین لینک، HLS اول، حالت تلویزیون، …)", "⚙ Smart features (best link, HLS first, TV mode, …)"),
            AppLang.t("🩺 بررسی این کانال (علت مشکل)", "🩺 Check this channel (find the cause)"),
            AppLang.t("🔠 اندازهٔ زیرنویس زنده", "🔠 Live subtitle size"),
            AppLang.t("🔒 قفل صفحه", "🔒 Lock screen"),
            AppLang.t("⏪ ۱۰ ثانیه عقب", "⏪ Back 10 seconds"),
            AppLang.t("⏩ ۱۰ ثانیه جلو", "⏩ Forward 10 seconds"),
            AppLang.t("ℹ مشخصات پخش", "ℹ Stream info"),
            if (autoMini()) AppLang.t("خودکار مینی شدن با رفتن به خانه: روشن", "Auto mini on Home: on") else AppLang.t("خودکار مینی شدن با رفتن به خانه: خاموش", "Auto mini on Home: off"),
            AppLang.t("📺 ارسال کانال به تلویزیون", "📺 Send the channel to the TV"),
            AppLang.t("🚩 این لینک خراب است (یافتن جایگزین)", "🚩 This link is broken (find a replacement)"),
            AppLang.t("🧾 کپی گزارش خطا (بدون رمز و توکن)", "🧾 Copy error report (no passwords or tokens)"),
            AppLang.t("▶ باز کردن در پلیر دیگر (VLC / MX Player)", "▶ Open in another player (VLC / MX Player)")
        )
        AlertDialog.Builder(this)
            .setItems(labels) { _, which ->
                when (which) {
                    0 -> {
                        resizeIdx = (resizeIdx + 1) % resizeModes.size
                        playerView.resizeMode = resizeModes[resizeIdx]
                        showHud(resizeName())
                    }
                    1 -> showSleepDialog()
                    2 -> enterPip()
                    3 -> showCredDialog()
                    4 -> {
                        val u = cur?.variants?.getOrNull(varIdx)?.url ?: return@setItems
                        (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("link", u))
                        toast(AppLang.t("لینک کپی شد", "Link copied"))
                    }
                    5 -> startActivity(Intent(this, com.example.persianfontkeyboard.translate.TranslateDubSettingsActivity::class.java))
                    6 -> showMyRecordings()
                    7 -> showGuide()
                    8 -> toggleAudioOnly()
                    9 -> cur?.let { c -> refreshLinks(c, true) }
                    10 -> toggleFullscreen()
                    11 -> showNumberDialog()
                    12 -> showPresetDialog()
                    13 -> TvrReminders.showListDialog(this) { key ->
                        TvrRepo.find(key)?.let { c -> startChannelSmart(c, TvrStore.lastVariant(this, c.key)) }
                    }
                    14 -> StreamSmartSettings.showDialog(this)
                    15 -> runDiagnose()
                    16 -> showCaptionSizeDialog()
                    17 -> setLocked(true)
                    18 -> seekBy(-TvSeekMath.STEP_MS)
                    19 -> seekBy(TvSeekMath.STEP_MS)
                    20 -> showStreamInfo()
                    21 -> toggleAutoMini()
                    22 -> sendToTv()
                    23 -> reportBrokenLink()
                    24 -> copySafeReport()
                    25 -> openExternalPlayer()
                }
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    /** فیلم‌های ضبط‌شده (پیشوند rec_) برای ساخت زیرنویس یا دوبله. */
    private fun showMyRecordings() {
        val list = try { MovieStore.list(this).filter { it.name.startsWith("rec_") } } catch (_: Exception) { emptyList() }
        if (list.isEmpty()) {
            toast(AppLang.t("هنوز چیزی ضبط نکرده‌اید", "You haven't recorded anything yet"))
            return
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("ضبط‌های من", "My recordings"))
            .setItems(list.map { it.nameWithoutExtension }.toTypedArray()) { _, i -> RecordFollowUp.showDialog(this, list[i]) }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun showSleepDialog() {
        val mins = intArrayOf(0, 15, 30, 60, 90)
        val labels = mins.map { if (it == 0) AppLang.t("خاموش", "Off") else AppLang.t("${n(it)} دقیقه", "$it minutes") }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("تایمر خواب", "Sleep timer"))
            .setItems(labels.toTypedArray()) { _, which ->
                handler.removeCallbacks(sleepRunnable)
                if (mins[which] > 0) {
                    handler.postDelayed(sleepRunnable, mins[which] * 60_000L)
                    toast(AppLang.t("پخش در ${n(mins[which])} دقیقه متوقف می‌شود", "Playback stops in ${mins[which]} minutes"))
                } else toast(AppLang.t("تایمر خاموش شد", "Timer off"))
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun enterPip() {
        if (Build.VERSION.SDK_INT < 26) {
            toast(AppLang.t("تصویر در تصویر از اندروید ۸ به بالا پشتیبانی می‌شود", "Picture-in-picture needs Android 8 or later"))
            return
        }
        try {
            enterPictureInPictureMode(android.app.PictureInPictureParams.Builder().setAspectRatio(android.util.Rational(16, 9)).build())
        } catch (_: Exception) {
            toast(AppLang.t("این گوشی تصویر در تصویر را پشتیبانی نمی‌کند", "This phone doesn't support picture-in-picture"))
        }
    }

    /** نام کاربری و رمز اختصاصی کانال (رمزنگاری‌شده ذخیره می‌شود) و پخش دوباره. */
    private fun showCredDialog() {
        val item = cur ?: return
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), dp(4)) }
        val saved = TvrStore.channelCred(this, item.key)
        val u = EditText(this).apply { hint = AppLang.t("نام کاربری", "Username"); setSingleLine(true); setText(saved?.first.orEmpty()); textDirection = View.TEXT_DIRECTION_LTR }
        val p = EditText(this).apply {
            hint = AppLang.t("رمز عبور", "Password"); setSingleLine(true); setText(saved?.second.orEmpty()); textDirection = View.TEXT_DIRECTION_LTR
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        box.addView(u)
        box.addView(p)
        AlertDialog.Builder(this).setTitle(item.name).setView(box)
            .setPositiveButton(AppLang.t("ذخیره و پخش", "Save and play")) { _, _ ->
                val ok = TvrStore.setChannelCred(this, item.key, u.text.toString(), p.text.toString())
                if (!ok) toast(AppLang.t("ذخیرهٔ امن روی این گوشی در دسترس نیست؛ رمز ذخیره نشد", "Secure storage isn't available on this phone; the password wasn't saved"))
                startChannel(item, varIdx)
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }
}
