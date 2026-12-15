package com.example.persianfontkeyboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.GestureDetector
import android.view.Gravity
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
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.persianfontkeyboard.translate.LiveTranslateController
import com.example.persianfontkeyboard.translate.LiveTranslateSettings
import java.util.Locale

/**
 * پخش‌کنندهٔ «تماشای آنلاین شبکه‌های ماهواره‌ای» (Media3 / ExoPlayer).
 *
 *  • پخش زنده HLS/TS با هدرهای لازم (Referer، User-Agent، نام کاربری/رمز)، تلاش مجدد و جابه‌جایی خودکار بین لینک‌های یک کانال
 *  • کیفیت: خودکار، سقف کیفیت، صرفه‌جویی در داده، انتخاب دستی ترک، لینک دیگر
 *  • صدا و زیرنویس داخلی استریم، حالت تصویر، تایمر خواب، تصویر در تصویر (PiP)
 *  • پرش بین کانال‌ها (کشیدن انگشت به چپ/راست یا دکمه‌ها)
 *  • ترجمه و دوبلهٔ زنده با «موتور ترجمه» برنامه ([LiveTranslateController]) برای کانال‌های HLS
 */
@OptIn(UnstableApi::class)
class SatelliteTvPlayerActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_KEY = "key"
    }

    private val handler = Handler(Looper.getMainLooper())
    private var player: ExoPlayer? = null
    private var cur: SatItem? = null
    private var varIdx = 0
    private var formats: List<String?> = listOf(null)
    private var attempt = 0
    private var retries = 0
    private var authProblem = false
    private var inPip = false
    private var wasPlaying = true

    /** پخش فقط صدا: تصویر خاموش می‌شود (مصرف اینترنت و باتری کمتر) و با رفتن به پس‌زمینه پخش قطع نمی‌شود. */
    private var audioOnly = false

    /** راهنمای برنامهٔ کانال فعلی (اگر منبع EPG داشته باشد). */
    private var epgList: List<SatEpg.Prog> = emptyList()
    private var epgNote: String = ""
    private var epgKey: String = ""
    private var live: LiveTranslateController? = null
    private var liveStarted = false

    /** پخش روی Chromecast؛ null اگر Google Play در دسترس نیست. */
    private var cast: SatCast? = null

    private lateinit var playerView: PlayerView
    private lateinit var captionView: TextView
    private lateinit var loading: ProgressBar
    private lateinit var errorBox: LinearLayout
    private lateinit var errorText: TextView
    private lateinit var credButton: Button
    private lateinit var topBar: LinearLayout
    private lateinit var bottomBar: HorizontalScrollView
    private lateinit var titleView: TextView
    private lateinit var infoView: TextView
    private lateinit var starView: TextView
    private lateinit var playPause: Button
    private lateinit var recBtn: Button
    private var controlsVisible = true
    private var resizeIdx = 0
    private val resizeModes = intArrayOf(AspectRatioFrameLayout.RESIZE_MODE_FIT, AspectRatioFrameLayout.RESIZE_MODE_ZOOM, AspectRatioFrameLayout.RESIZE_MODE_FILL)

    /** نتیجهٔ ضبط: دکمه تازه می‌شود و بعد از پایان، «ساخت زیرنویس / دوبله» پیشنهاد می‌شود. */
    private val recListener = object : SatRecorder.Listener {
        override fun onRecorderChanged(state: SatRecorder.State, file: java.io.File?, error: String?) {
            updateRecButton()
            if (error != null) toast(error)
            if (state == SatRecorder.State.IDLE && file != null && !isFinishing) {
                toast(AppLang.t("ضبط ذخیره شد", "Recording saved"))
                RecordFollowUp.showDialog(this@SatelliteTvPlayerActivity, file)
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
        val item = key?.let { SatRepo.find(it) }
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
        initPlayer()
        setupCast()
        startChannel(item, SatStore.lastVariant(this, item.key))
        SatRecorder.addListener(recListener)
        updateRecButton()
        handler.post(tick)
        handler.post(recTick)
        try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            if (cm.isActiveNetworkMetered && SatStore.maxHeight(this) == 0) {
                toast(AppLang.t("از اینترنت سیم‌کارت استفاده می‌کنید؛ از «کیفیت ← صرفه‌جویی در داده» می‌توانید مصرف را کم کنید", "You're on mobile data; use Quality → Data saver to reduce usage"))
            }
        } catch (_: Exception) {
        }
    }

    override fun onStart() {
        super.onStart()
        if (wasPlaying && cast?.casting != true) player?.play()
    }

    override fun onStop() {
        wasPlaying = player?.playWhenReady ?: false
        // بستن پنجرهٔ تصویر در تصویر هم onStop را صدا می‌زند؛ آن‌جا باید پخش (و اتصال کانال) تمام شود
        if (inPip) finish() else if (!audioOnly) player?.pause()
        super.onStop()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (player?.isPlaying == true && Build.VERSION.SDK_INT >= 26) enterPip()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip = isInPictureInPictureMode
        if (isInPictureInPictureMode) setControls(false)
    }

    override fun onDestroy() {
        SatRecorder.removeListener(recListener)
        handler.removeCallbacksAndMessages(null)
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
            textSize = 17f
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

        loading = ProgressBar(this)
        root.addView(loading, FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER))

        errorBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            visibility = View.GONE
            setPadding(dp(24), dp(16), dp(24), dp(16))
            background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(0xCC000000.toInt()) }
        }
        errorText = TextView(this).apply { setTextColor(Color.WHITE); textSize = 14f; gravity = Gravity.CENTER }
        errorBox.addView(errorText)
        val er = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        er.addView(tb(AppLang.t("🔁 تلاش دوباره", "🔁 Retry")) { retryNow() })
        er.addView(tb(AppLang.t("➡ کانال بعدی", "➡ Next channel")) { zap(1) })
        errorBox.addView(er)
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
                updateStar(SatStore.toggleFavorite(this@SatelliteTvPlayerActivity, k))
                scheduleHide()
            }
        }
        topBar.addView(starView)
        root.addView(topBar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP))

        // نوار پایین
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(tb("⏮") { zap(-1) })
        playPause = tb("⏸") { togglePlay() }
        row.addView(playPause)
        row.addView(tb("⏭") { zap(1) })
        row.addView(tb(AppLang.t("⚙ کیفیت", "⚙ Quality")) { showQualityDialog() })
        row.addView(tb(AppLang.t("🔊 صدا", "🔊 Audio")) { showTrackDialog(C.TRACK_TYPE_AUDIO) })
        row.addView(tb(AppLang.t("💬 زیرنویس", "💬 Subtitles")) { showTrackDialog(C.TRACK_TYPE_TEXT) })
        recBtn = tb("") { toggleRecord() }
        row.addView(recBtn)
        row.addView(tb(AppLang.t("✂ کلیپ", "✂ Clip")) { clipNow() })
        row.addView(tb(AppLang.t("🌐 تنظیمات ترجمه و دوبله", "🌐 Translation & dubbing settings")) { openLiveTranslate() })
        row.addView(tb(AppLang.t("⋯ بیشتر", "⋯ More")) { showMore() })
        bottomBar = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setBackgroundColor(0x99000000.toInt())
            addView(row)
        }
        root.addView(bottomBar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))

        val detector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true
            override fun onSingleTapUp(e: MotionEvent): Boolean { setControls(!controlsVisible); return true }
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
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

    private fun setControls(show: Boolean) {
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
        val q = SatSession.queue
        val pos = q.indexOf(it.key)
        titleView.text = (if (pos >= 0) "${n(pos + 1)}/${n(q.size)}  " else "") + it.name
        updateStar(SatStore.favorites(this).contains(it.key))
        updateInfo()
    }

    private fun updateInfo() {
        val it = cur ?: return
        val parts = ArrayList<String>()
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

    private fun epgChannel(item: SatItem): SatChannel? =
        item.variants.getOrNull(varIdx)?.takeIf { it.epgUrl.isNotBlank() && it.tvgId.isNotBlank() }
            ?: item.variants.firstOrNull { it.epgUrl.isNotBlank() && it.tvgId.isNotBlank() }

    private fun fmtProg(p: SatEpg.Prog): String {
        val t = SatEpg.hhmm(p.start) + "–" + SatEpg.hhmm(p.stop)
        return (if (en()) t else TehranTime.faDigits(t)) + "  " + p.title
    }

    /** «الان / بعدی» را در پس‌زمینه می‌گیرد و زیر نام کانال نشان می‌دهد. بدون EPG چیزی نشان داده نمی‌شود. */
    private fun loadEpg(item: SatItem) {
        epgNote = ""
        epgList = emptyList()
        epgKey = item.key
        val ch = epgChannel(item) ?: return
        val app = applicationContext
        Thread {
            val list = try { SatEpg.programmes(app, ch.epgUrl, ch.tvgId) } catch (_: Throwable) { emptyList() }
            runOnUiThread {
                if (isFinishing || isDestroyed || cur?.key != item.key) return@runOnUiThread
                epgList = list
                refreshEpgNote()
            }
        }.start()
    }

    private fun refreshEpgNote() {
        val it = cur ?: return
        val (now, next) = SatEpg.nowNext(epgList)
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
                        cur?.variants?.getOrNull(varIdx)?.url?.let { u -> SatHealth.mark(applicationContext, u, SatHealth.OK) }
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
        playerView.player = p
        player = p
        applyQuality()
    }

    private fun formatsFor(url: String): List<String?> {
        val l = url.lowercase(Locale.ROOT)
        val path = l.substringBefore('?')
        return when {
            l.contains(".m3u8") -> listOf(MimeTypes.APPLICATION_M3U8)
            path.endsWith(".mpd") -> listOf(null)
            l.startsWith("udp://") -> listOf(MimeTypes.VIDEO_MP2T)
            path.endsWith(".ts") || path.endsWith(".mp4") || path.endsWith(".mkv") || path.endsWith(".flv") -> listOf(null)
            // آدرس بدون پسوند (مثل بیشتر سرویس‌های IPTV): اول تشخیص خودکار، بعد HLS، بعد TS
            else -> listOf(null, MimeTypes.APPLICATION_M3U8, MimeTypes.VIDEO_MP2T)
        }
    }

    private fun startChannel(item: SatItem, variant: Int) {
        cur = item
        varIdx = variant.coerceIn(0, item.variants.lastIndex)
        formats = formatsFor(item.variants[varIdx].url)
        attempt = 0
        retries = 0
        authProblem = false
        SatStore.addRecent(this, item.key)
        SatStore.setLastVariant(this, item.key, varIdx)
        live?.onSourceChanged()
        prepareCurrent()
        loadEpg(item)
        cast?.channelChanged()
    }

    private fun buildSource(ch: SatChannel, headers: Map<String, String>, mime: String?): MediaSource {
        val ua = headers.entries.firstOrNull { it.key.equals("User-Agent", true) }?.value ?: SatRepo.DEFAULT_UA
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
        return DefaultMediaSourceFactory(DefaultDataSource.Factory(this, http)).createMediaSource(mb.build())
    }

    private fun prepareCurrent() {
        val p = player ?: return
        val item = cur ?: return
        val ch = item.variants[varIdx]
        val headers = SatRepo.headersFor(this, item, ch)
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

    private fun httpCodeOf(e: Throwable): Int {
        var t: Throwable? = e
        while (t != null) {
            if (t is HttpDataSource.InvalidResponseCodeException) return t.responseCode
            t = t.cause
        }
        return 0
    }

    private fun handleError(e: PlaybackException) {
        val p = player ?: return
        if (cur == null) return
        if (e.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
            p.seekToDefaultPosition()
            p.prepare()
            return
        }
        val code = httpCodeOf(e)
        if (code == 401 || code == 403) {
            // نیاز به رمز یا محدودیت منطقه‌ای: نه قالب عوض می‌شود نه تکرار می‌شود
            if (nextVariant()) return
            authProblem = true
            showError(AppLang.t(
                "سرور دسترسی را رد کرد (کد ${n(code)}). یا این کانال نام کاربری و رمز (اشتراک) می‌خواهد، یا فقط در منطقه‌ای دیگر قابل پخش است.",
                "The server refused access (code $code). This channel may need a username and password (a subscription) or be limited to another region."
            ), true)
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
        if (!formatError && retries < 2) {
            retries++
            loading.visibility = View.VISIBLE
            handler.postDelayed({ if (player != null) prepareCurrent() }, 2000L * retries)
            return
        }
        if (nextVariant()) return
        showError(AppLang.t(
            "پخش نشد (${e.errorCodeName}). ممکن است لینک قطع شده، محدود به منطقه یا دارای رمزگذاری DRM باشد.",
            "Couldn't play (${e.errorCodeName}). The link may be down, region-limited or DRM-protected."
        ), false)
    }

    /** به لینک بعدی همین کانال (کیفیت/منبع دیگر) می‌رود؛ false اگر لینک دیگری نیست. */
    private fun nextVariant(): Boolean {
        val item = cur ?: return false
        if (varIdx + 1 >= item.variants.size) return false
        toast(AppLang.t("لینک بعدی این کانال امتحان می‌شود…", "Trying this channel's next link…"))
        startChannel(item, varIdx + 1)
        return true
    }

    private fun showError(msg: String, auth: Boolean) {
        loading.visibility = View.GONE
        errorText.text = msg
        credButton.visibility = if (auth) View.VISIBLE else View.GONE
        errorBox.visibility = View.VISIBLE
        setControls(true)
    }

    private fun hideError() {
        errorBox.visibility = View.GONE
    }

    private fun togglePlay() {
        val p = player ?: return
        if (p.isPlaying) p.pause() else {
            // بعد از مکث طولانی در پخش زنده، به لبهٔ زنده برمی‌گردیم
            p.seekToDefaultPosition()
            p.play()
        }
    }

    private fun zap(dir: Int) {
        val q = SatSession.queue
        val curKey = cur?.key ?: return
        if (q.size < 2) { toast(AppLang.t("کانال دیگری در این فهرست نیست", "No other channel in this list")); return }
        val i = q.indexOf(curKey).let { if (it < 0) 0 else it }
        var tries = 0
        var j = i
        while (tries < q.size) {
            j = (j + dir + q.size) % q.size
            val next = SatRepo.find(q[j])
            // کانال‌های قفل‌شدهٔ والدین هنگام زپینگ رد می‌شوند (بدون رمز باز نمی‌شوند)
            if (next != null && SatParental.isLocked(this, next)) { tries++; continue }
            if (next != null) {
                startChannel(next, SatStore.lastVariant(this, next.key))
                return
            }
            tries++
        }
    }

    // ------------------------------------------------------------------ کیفیت و ترک‌ها

    private fun applyQuality() {
        val p = player ?: return
        val h = SatStore.maxHeight(this)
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
        SatStore.setMaxHeight(this, h)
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
        val cur = SatStore.maxHeight(this)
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
            if (SatRecorder.state != SatRecorder.State.IDLE) updateRecButton()
            // «الان / بعدی» هر نیم‌دقیقه با ساعت تازه می‌شود
            if (epgList.isNotEmpty() && (System.currentTimeMillis() / 1000) % 30L == 0L) refreshEpgNote()
            handler.postDelayed(this, 1000)
        }
    }

    private fun updateRecButton() {
        if (!::recBtn.isInitialized) return
        val sec = SatRecorder.elapsedSec()
        recBtn.text = when (SatRecorder.state) {
            SatRecorder.State.IDLE -> AppLang.t("⏺ ضبط", "⏺ Record")
            SatRecorder.State.FINISHING -> AppLang.t("⏳ در حال ذخیره…", "⏳ Saving…")
            SatRecorder.State.RECORDING -> "⏹ " + AppLang.t("توقف ضبط", "Stop") + " " + clock(sec) +
                " · " + MovieFormat.bytes(SatRecorder.currentSize, AppLang.isPersian)
        }
        recBtn.isEnabled = SatRecorder.state != SatRecorder.State.FINISHING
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
        val headers = SatRepo.headersFor(this, item, ch)
        SatClip.showDialog(this, item.name, ch.url, headers, 6.0, { f ->
            toast(AppLang.t("کلیپ ذخیره شد", "Clip saved"))
            if (!isFinishing) RecordFollowUp.showDialog(this, f)
        }, { toast(it) })
    }

    /** دکمهٔ Chromecast در نوار بالا. */
    private fun setupCast() {
        val c = SatCast(this, { player }, {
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
        val b = c.button() ?: return
        topBar.addView(b, topBar.childCount - 1, LinearLayout.LayoutParams(dp(40), dp(40)))
    }

    private fun toggleRecord() {
        scheduleHide()
        when (SatRecorder.state) {
            SatRecorder.State.RECORDING -> SatRecorder.stop()
            SatRecorder.State.FINISHING -> {}
            SatRecorder.State.IDLE -> {
                val item = cur ?: return
                val ch = item.variants.getOrNull(varIdx) ?: return
                val headers = SatRepo.headersFor(this, item, ch)
                val err = SatRecorder.start(this, item.name, ch.url, headers, LiveTranslateSettings.recordLimitMin(this))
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

    private fun openLiveTranslate() {
        if (!liveSupported()) {
            toast(AppLang.t("ترجمه و دوبلهٔ زنده فقط برای کانال‌هایی که لینکشان HLS (m3u8) است فعال است؛ از «لینک دیگر» در منوی کیفیت استفاده کنید", "Live translation and dubbing work only for HLS (m3u8) links; try another link from the Quality menu"))
            return
        }
        live?.showDialog()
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
            if (audioOnly) AppLang.t("🖼 برگرداندن تصویر", "🖼 Turn video back on") else AppLang.t("🎧 فقط صدا (کم‌مصرف)", "🎧 Audio only (low data)")
        )
        AlertDialog.Builder(this)
            .setItems(labels) { _, which ->
                when (which) {
                    0 -> {
                        resizeIdx = (resizeIdx + 1) % resizeModes.size
                        playerView.resizeMode = resizeModes[resizeIdx]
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
        val saved = SatStore.channelCred(this, item.key)
        val u = EditText(this).apply { hint = AppLang.t("نام کاربری", "Username"); setSingleLine(true); setText(saved?.first.orEmpty()); textDirection = View.TEXT_DIRECTION_LTR }
        val p = EditText(this).apply {
            hint = AppLang.t("رمز عبور", "Password"); setSingleLine(true); setText(saved?.second.orEmpty()); textDirection = View.TEXT_DIRECTION_LTR
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        box.addView(u)
        box.addView(p)
        AlertDialog.Builder(this).setTitle(item.name).setView(box)
            .setPositiveButton(AppLang.t("ذخیره و پخش", "Save and play")) { _, _ ->
                val ok = SatStore.setChannelCred(this, item.key, u.text.toString(), p.text.toString())
                if (!ok) toast(AppLang.t("ذخیرهٔ امن روی این گوشی در دسترس نیست؛ رمز ذخیره نشد", "Secure storage isn't available on this phone; the password wasn't saved"))
                startChannel(item, varIdx)
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }
}
