package com.example.persianfontkeyboard

import android.app.Application
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.PresetReverb
import android.media.audiofx.Virtualizer
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.widget.Toast
import androidx.core.content.ContextCompat
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * پخش‌کنندهٔ تنظیم آهنگ که به صفحه وابسته نیست.
 *
 * کاربر می‌تواند پخش را بزند و از «تنظیم آهنگ» خارج شود. زمان قطع شدن را خودش انتخاب می‌کند:
 * فقط همین صفحه، تا وقتی برنامه باز است، تا بستن کامل برنامه، تا توقف دستی،
 * تا پایان آهنگ، تا پایان فهرست، یا تا خاموش شدن صفحه.
 */
object StudioPlayback {

    const val POLICY_THIS_SCREEN = 0
    const val POLICY_WHILE_OPEN = 1
    const val POLICY_UNTIL_CLOSED = 2
    const val POLICY_UNTIL_USER = 3
    const val POLICY_END_TRACK = 4
    const val POLICY_END_QUEUE = 5
    const val POLICY_SCREEN_OFF = 6

    class Item(val path: String, val title: String, var durationMs: Long)

    /**
     * پروفایل پخش. **بعد از ساخت تغییر نده** (immutable by convention).
     * [manualEq] کپی جداگانه دارد.
     */
    class Profile(
        val fx: AudioFx = AudioFxLibrary.none,
        val manualBass: Int = 0,
        val manualVirt: Int = 0,
        val manualReverb: Int = -1,
        val volume: Float = 0.7f,
        val userSpeed: Float = 1f,
        val repeatMode: Int = 2,
        val userPitchSemis: Int = 0,
        val loudGain: Int = 0,
        val manualEq: FloatArray = FloatArray(5),
        val autoFade: Boolean = false
    )

    interface Ui {
        /** نوار زمان و دکمهٔ پخش؛ کتابخانه را دوباره نساز. */
        fun onProgress()
        /** عوض شدن آهنگ، توقف، یا وضعیت کلی. */
        fun onState()
    }

    /** اطلاعات هر policy در یک جا (رفع تکرار منطق). */
    private class PolicyInfo(val title: String, val help: String)

    private val policies: Map<Int, PolicyInfo> = mapOf(
        POLICY_THIS_SCREEN to PolicyInfo(
            AppLang.t("فقط تا وقتی این صفحه باز است", "Only while this page is open"),
            AppLang.t("با برگشت از تنظیم آهنگ، پخش قطع می‌شود.", "Going back from the audio studio stops playback.")
        ),
        POLICY_WHILE_OPEN to PolicyInfo(
            AppLang.t("تا وقتی اپلیکیشن باز است", "While the app is open"),
            AppLang.t("می‌توانی از این صفحه خارج شوی و با بقیهٔ برنامه کار کنی. با رفتن به برنامهٔ دیگر پخش مکث می‌شود و با برگشتن ادامه پیدا می‌کند.", "You can leave this page and use the rest of the app. Switching to another app pauses playback, and coming back resumes it.")
        ),
        POLICY_UNTIL_CLOSED to PolicyInfo(
            AppLang.t("تا وقتی اپلیکیشن کامل بسته شود", "Until the app is fully closed"),
            AppLang.t("بیرون از برنامه هم پخش ادامه دارد. با بستن کامل برنامه (خروج یا کشیدن از برنامه‌های اخیر) قطع می‌شود.", "Playback continues outside the app too. It stops when the app is fully closed (exit or swiping it away from recents).")
        ),
        POLICY_UNTIL_USER to PolicyInfo(
            AppLang.t("تا وقتی خودم آهنگ را قطع کنم", "Until I stop the song myself"),
            AppLang.t("حتی بعد از بستن کامل برنامه هم ادامه دارد. فقط با دکمهٔ توقف یا اعلان قطع می‌شود.", "It continues even after the app is fully closed. It stops only with the stop button or the notification.")
        ),
        POLICY_END_TRACK to PolicyInfo(
            AppLang.t("تا پایان همین آهنگ", "Until the end of this song"),
            AppLang.t("خارج شدن از این صفحه قطعش نمی‌کند. وقتی همین آهنگ تمام شود قطع می‌شود.", "Leaving this page doesn't stop it. It stops when this song ends.")
        ),
        POLICY_END_QUEUE to PolicyInfo(
            AppLang.t("تا پایان فهرست پخش", "Until the end of the playlist"),
            AppLang.t("آهنگ‌های باقی‌مانده پشت سر هم پخش می‌شوند و بعد قطع می‌شود.", "The remaining songs play one after another and then it stops.")
        ),
        POLICY_SCREEN_OFF to PolicyInfo(
            AppLang.t("تا خاموش شدن صفحه", "Until the screen turns off"),
            AppLang.t("تا خاموش شدن صفحه ادامه دارد، حتی اگر از این صفحه خارج شوی.", "It continues until the screen turns off, even if you leave this page.")
        )
    )

    private const val PREFS = "audio_studio"
    private const val FADE_MS = 1800
    private const val SLEEP_FADE_MS = 15_000L
    // ✅ WakeLock کوتاه با renew خودکار (رفع باتری‌خوری)
    private const val WAKE_TIMEOUT_MS = 10 * 60 * 1000L
    private const val WAKE_RENEW_BEFORE_MS = 60 * 1000L
    // ✅ فاصلهٔ به‌روزرسانی UI (رفع فشار بیش از حد)
    private const val UI_TICK_MS = 250L

    private val handler = Handler(Looper.getMainLooper())
    private val queue = ArrayList<Item>()
    private var activePath: String? = null

    private var app: Application? = null
    private var installed = false
    private var profile = Profile()
    private var createdActivities = 0
    private var startedActivities = 0
    private var goneCheck: Runnable? = null

    var player: MediaPlayer? = null
        private set
    var prepared = false
        private set
    var index = -1
        private set
    // ✅ userSeeking با کنترل دسترسی
    @Volatile
    private var userSeekingState = false
    fun setUserSeeking(v: Boolean) { userSeekingState = v }
    fun isUserSeeking(): Boolean = userSeekingState

    var policy = POLICY_WHILE_OPEN
        private set
    var ui: Ui? = null
    var refresher: (() -> Unit)? = null
    var serviceAlive = false
        private set

    var sleepText = AppLang.t("تایمر خواب: خاموش", "Sleep timer: off")
        private set

    private var sleepRunnable: Runnable? = null
    private var sleepEndAt = 0L
    private var sleepAfterTrack = false
    private var paramsDirty = false
    private var errorStreak = 0
    private var abA = -1
    private var abB = -1
    private var pausedBecauseAppHidden = false
    private var serviceStartRequested = false
    private var hintShown = false

    private var focusRequest: AudioFocusRequest? = null
    private var hasFocus = false
    private var resumeOnGain = false
    private var ducked = false
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var reverbFx: PresetReverb? = null
    private var loudness: LoudnessEnhancer? = null
    private var mediaSession: MediaSession? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wakeRenewAt = 0L
    private var screenRegistered = false
    private var lastSessionAt = 0L
    private var ticking = false

    private val ticker = object : Runnable {
        override fun run() {
            tick()
            if (player != null) handler.postDelayed(this, UI_TICK_MS) else ticking = false
        }
    }

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        handler.post {
            val p = player
            when (change) {
                AudioManager.AUDIOFOCUS_LOSS -> {
                    hasFocus = false
                    resumeOnGain = false
                    pausedBecauseAppHidden = false
                    try { if (p != null && prepared && p.isPlaying) p.pause() } catch (_: Exception) {}
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                    try {
                        if (p != null && prepared && p.isPlaying) {
                            resumeOnGain = true
                            p.pause()
                        }
                    } catch (_: Exception) {}
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                    ducked = true
                    applyVolume()
                }
                AudioManager.AUDIOFOCUS_GAIN -> {
                    hasFocus = true
                    ducked = false
                    applyVolume()
                    if (resumeOnGain) {
                        resumeOnGain = false
                        try { if (p != null && prepared && !p.isPlaying) p.start() } catch (_: Exception) {}
                    }
                }
            }
            updateSession()
            refreshNotification()
            ui?.onProgress()
        }
    }

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                handler.post {
                    pausedBecauseAppHidden = false
                    try { if (isPlaying()) player?.pause() } catch (_: Exception) {}
                    toast(AppLang.t("هدفون جدا شد؛ پخش مکث شد", "Headphones disconnected; playback paused"))
                    notifyState(sync = true)
                }
            }
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF && policy == POLICY_SCREEN_OFF) {
                handler.post { stopFromSystem(AppLang.t("صفحه خاموش شد؛ پخش قطع شد", "The screen turned off; playback stopped")) }
            }
        }
    }

    private val lifecycle = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(activity: Activity, savedInstanceState: android.os.Bundle?) {
            createdActivities++
            goneCheck?.let { handler.removeCallbacks(it) }
            goneCheck = null
        }

        override fun onActivityStarted(activity: Activity) {
            startedActivities++
            if (startedActivities == 1) onAppForeground()
        }

        override fun onActivityResumed(activity: Activity) {}
        override fun onActivityPaused(activity: Activity) {}

        override fun onActivityStopped(activity: Activity) {
            startedActivities = (startedActivities - 1).coerceAtLeast(0)
            if (startedActivities == 0) onAppBackground()
        }

        override fun onActivitySaveInstanceState(activity: Activity, outState: android.os.Bundle) {}

        override fun onActivityDestroyed(activity: Activity) {
            createdActivities = (createdActivities - 1).coerceAtLeast(0)
            if (createdActivities == 0) {
                val r = Runnable { if (createdActivities == 0) onAppUiGone() }
                goneCheck = r
                handler.postDelayed(r, 450)
            }
        }
    }

    // ---------------------------------------------------------------------------------
    // نصب و آماده‌سازی
    // ---------------------------------------------------------------------------------

    fun install(application: Application) {
        if (installed) return
        app = application
        val sp = application.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        policy = sp.getInt("stopPolicy", POLICY_WHILE_OPEN).coerceIn(POLICY_THIS_SCREEN, POLICY_SCREEN_OFF)
        hintShown = sp.getBoolean("leave_hint", false)
        application.registerActivityLifecycleCallbacks(lifecycle)
        val noisy = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        if (Build.VERSION.SDK_INT >= 33) {
            application.registerReceiver(noisyReceiver, noisy, Context.RECEIVER_NOT_EXPORTED)
        } else {
            application.registerReceiver(noisyReceiver, noisy)
        }
        updateScreenReceiver()
        installed = true
    }

    /** آیا موتور پخش نصب شده؟ (قبل از Activityها توسط StudioApp صدا زده می‌شود) */
    fun ready(): Boolean = installed

    // ---------------------------------------------------------------------------------
    // Policy
    // ---------------------------------------------------------------------------------

    fun policyTitle(): String = policies[policy]?.title ?: policies[POLICY_WHILE_OPEN]!!.title

    fun policyHelp(): String = policies[policy]?.help ?: policies[POLICY_WHILE_OPEN]!!.help

    fun needsNotification(): Boolean =
        policy != POLICY_THIS_SCREEN && policy != POLICY_WHILE_OPEN

    fun setPolicy(value: Int) {
        policy = value.coerceIn(POLICY_THIS_SCREEN, POLICY_SCREEN_OFF)
        app?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putInt("stopPolicy", policy)?.apply()
        updateScreenReceiver()
        syncLooping()
        if (policy == POLICY_WHILE_OPEN && startedActivities == 0 && isPlaying()) {
            pausedBecauseAppHidden = true
            try { player?.pause() } catch (_: Exception) {}
        }
        notifyState(sync = true)
    }

    // ---------------------------------------------------------------------------------
    // پروفایل و صف
    // ---------------------------------------------------------------------------------

    /**
     * به‌روزرسانی پروفایل. **بدون کپی اضافه** — [p] باید immutable باشه.
     * اگه قبل از [install] صدا زده بشه، بی‌صدا برمی‌گرده.
     */
    fun adopt(p: Profile, effects: Boolean, params: Boolean, volume: Boolean) {
        if (app == null) return
        profile = p
        if (effects) applyEffects()
        if (params) refreshParams()
        if (volume) applyVolume()
    }

    fun setQueue(items: List<Item>) {
        queue.clear()
        queue.addAll(items)
        val path = activePath
        if (path != null) {
            val ni = queue.indexOfFirst { it.path == path }
            if (ni >= 0) index = ni
            else if (player == null) {
                activePath = null
                index = -1
            }
        }
    }

    /** تنظیم صریح index از بیرون (به‌جای دسترسی مستقیم به var). */
    fun setIndex(i: Int) {
        index = i
    }

    // ---------------------------------------------------------------------------------
    // کوئری‌های وضعیت
    // ---------------------------------------------------------------------------------

    fun currentPath(): String? = activePath
    fun currentTitle(): String? =
        queue.firstOrNull { it.path == activePath }?.title ?: queue.getOrNull(index)?.title

    fun currentDuration(): Long {
        val d = try { if (prepared) player?.duration?.toLong() ?: 0L else 0L } catch (_: Exception) { 0L }
        return if (d > 0L) d else queue.getOrNull(index)?.durationMs ?: 0L
    }

    fun positionMs(): Long =
        try { if (prepared) player?.currentPosition?.toLong() ?: 0L else 0L } catch (_: Exception) { 0L }

    fun durationMs(): Long = currentDuration()

    fun isPlaying(): Boolean =
        try { player != null && prepared && player!!.isPlaying } catch (_: Exception) { false }

    fun sessionToken(): MediaSession.Token? =
        try { mediaSession?.sessionToken } catch (_: Exception) { null }

    // ---------------------------------------------------------------------------------
    // کنترل پخش
    // ---------------------------------------------------------------------------------

    fun play(i: Int) {
        if (i !in queue.indices) {
            toast(AppLang.t("آهنگی در کتابخانه نیست", "There is no song in the library"))
            return
        }
        releasePlayer()
        // ✅ ریست صریح وضعیت‌های موقت بین آهنگ‌ها
        paramsDirty = false
        errorStreak = 0
        index = i
        activePath = queue[i].path
        abA = -1
        abB = -1
        pausedBecauseAppHidden = false
        val t = queue[i]
        val mp = MediaPlayer()
        try {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            mp.setDataSource(t.path)
            mp.setOnPreparedListener { p ->
                if (player !== p) return@setOnPreparedListener
                prepared = true
                errorStreak = 0
                attachEffects(p)
                applyEffects()
                syncLooping()
                refreshParams()
                paramsDirty = false
                requestFocus()
                applyVolume()
                try { p.start() } catch (_: Exception) {}
                if (t.durationMs <= 0L) {
                    val d = try { p.duration.toLong() } catch (_: Exception) { 0L }
                    if (d > 0L) t.durationMs = d
                }
                ensureSession()
                updateSession()
                notifyState(sync = true)
            }
            mp.setOnCompletionListener { p ->
                if (player === p) handler.post { if (player === p) onTrackCompleted(p) }
            }
            mp.setOnErrorListener { p, _, _ ->
                if (player === p) {
                    val failed = queue.getOrNull(index)?.title ?: ""
                    releasePlayer()
                    errorStreak++
                    val canSkip = (profile.repeatMode == 2 || profile.repeatMode == 3) &&
                        queue.size > 1 && errorStreak < queue.size &&
                        policy != POLICY_END_TRACK
                    if (canSkip) {
                        toast(AppLang.t("«$failed» پخش نشد؛ رفتن به آهنگ بعدی", "“$failed” couldn't be played; moving to the next song"))
                        handler.post { step(1) }
                    } else {
                        toast(AppLang.t("پخش این فایل ممکن نیست", "This file can't be played"))
                        errorStreak = 0
                        notifyState(sync = true)
                    }
                }
                true
            }
            player = mp
            mp.prepareAsync()
            ensureTicker()
            ensureSession()
            notifyState(sync = true)
        } catch (_: Exception) {
            try { mp.release() } catch (_: Exception) {}
            if (player === mp) player = null
            prepared = false
            toast(AppLang.t("پخش این فایل ممکن نیست", "This file can't be played"))
            notifyState(sync = true)
        }
    }

    fun toggle() {
        val p = player
        if (p == null || !prepared) {
            if (queue.isEmpty()) {
                toast(AppLang.t("آهنگی در کتابخانه نیست", "There is no song in the library"))
                return
            }
            play(if (index in queue.indices) index else 0)
            return
        }
        try {
            if (p.isPlaying) {
                resumeOnGain = false
                pausedBecauseAppHidden = false
                p.pause()
            } else {
                if (paramsDirty) {
                    refreshParams()
                    paramsDirty = false
                }
                pausedBecauseAppHidden = false
                requestFocus()
                applyVolume()
                p.start()
            }
        } catch (_: Exception) {
            play(max(index, 0))
            return
        }
        notifyState(sync = true)
    }

    fun stopUser() {
        pausedBecauseAppHidden = false
        cancelSleep(resetLabel = true)
        releasePlayer()
        abandonFocus()
        sleepText = AppLang.t("تایمر خواب: خاموش", "Sleep timer: off")
        notifyState(sync = true)
    }

    fun step(delta: Int) {
        if (queue.isEmpty()) {
            toast(AppLang.t("آهنگی در کتابخانه نیست", "There is no song in the library"))
            return
        }
        val p = player
        if (delta < 0 && p != null && prepared) {
            val pos = try { p.currentPosition } catch (_: Exception) { 0 }
            if (pos > 3000) {
                try { p.seekTo(0) } catch (_: Exception) {}
                ui?.onProgress()
                return
            }
        }
        if (delta > 0 && profile.repeatMode == 3 && queue.size > 1 &&
            policy != POLICY_END_QUEUE && policy != POLICY_END_TRACK
        ) {
            play(randomOther())
            return
        }
        val base = if (index in queue.indices) index else if (delta > 0) -1 else 0
        val n = ((base + delta) % queue.size + queue.size) % queue.size
        play(n)
    }

    fun seekBy(deltaMs: Int) {
        val p = player ?: return
        if (!prepared) return
        try {
            val dur = p.duration
            p.seekTo((p.currentPosition + deltaMs).coerceIn(0, max(0, dur - 300)))
        } catch (_: Exception) {}
        ui?.onProgress()
    }

    fun seekFraction(fraction: Float) {
        val p = player ?: return
        if (!prepared) return
        try {
            p.seekTo((p.duration * fraction).toInt().coerceIn(0, max(0, p.duration - 200)))
        } catch (_: Exception) {}
    }

    fun seekTo(ms: Int) {
        val p = player ?: return
        if (!prepared) return
        try { p.seekTo(ms.coerceAtLeast(0)) } catch (_: Exception) {}
        ui?.onProgress()
    }

    // ---------------------------------------------------------------------------------
    // تکرار A-B
    // ---------------------------------------------------------------------------------

    fun setAb(isA: Boolean) {
        val p = player
        if (p == null || !prepared) {
            toast(AppLang.t("اول یک آهنگ را پخش کن", "Play a song first"))
            return
        }
        val pos = try { p.currentPosition } catch (_: Exception) { return }
        if (isA) {
            abA = pos
            if (abB in 0..abA) abB = -1
        } else {
            if (abA < 0) {
                toast(AppLang.t("اول نقطهٔ A را بزن", "Set point A first"))
                return
            }
            if (pos <= abA + 500) {
                toast(AppLang.t("نقطهٔ B باید کمی بعد از A باشد", "Point B must be a bit after A"))
                return
            }
            abB = pos
        }
        ui?.onState()
    }

    fun clearAb() {
        abA = -1
        abB = -1
        ui?.onState()
    }

    fun abText(): String = when {
        abA < 0 -> AppLang.t("تکرار بخش A-B: خاموش", "A-B section repeat: off")
        abB < 0 -> AppLang.t("A = ${fmt(abA.toLong())} — حالا نقطهٔ B را بزن", "A = ${fmt(abA.toLong())} — now set point B")
        else -> AppLang.t("تکرار بخش A-B: ${fmt(abA.toLong())} تا ${fmt(abB.toLong())}", "A-B section repeat: ${fmt(abA.toLong())} to ${fmt(abB.toLong())}")
    }

    // ---------------------------------------------------------------------------------
    // حلقه و پارامترها
    // ---------------------------------------------------------------------------------

    /**
     * همگام‌سازی isLooping پخش‌کننده با حالت تکرار.
     *
     * توجه: در POLICY_END_TRACK و POLICY_END_QUEUE، isLooping خاموش می‌شود تا
     * onTrackCompleted صدا زده شود و بتوانیم در پایان آهنگ/فهرست توقف کنیم.
     */
    fun syncLooping() {
        val loop = profile.repeatMode == 1 && !sleepAfterTrack &&
            policy != POLICY_END_TRACK && policy != POLICY_END_QUEUE
        try { player?.isLooping = loop } catch (_: Exception) {}
    }

    fun notePausedEdits() {
        val p = player ?: return
        if (prepared && !try { p.isPlaying } catch (_: Exception) { false }) paramsDirty = true
    }

    // ---------------------------------------------------------------------------------
    // تایمر خواب
    // ---------------------------------------------------------------------------------

    fun cancelSleep(resetLabel: Boolean = true) {
        sleepRunnable?.let { handler.removeCallbacks(it) }
        sleepRunnable = null
        sleepEndAt = 0L
        if (sleepAfterTrack) {
            sleepAfterTrack = false
            syncLooping()
        }
        if (resetLabel) sleepText = AppLang.t("تایمر خواب: خاموش", "Sleep timer: off")
        applyVolume()
        ui?.onState()
    }

    fun sleepAfterThisTrack() {
        cancelSleep(resetLabel = false)
        sleepAfterTrack = true
        syncLooping()
        sleepText = AppLang.t("تایمر خواب: توقف در پایان آهنگ فعلی", "Sleep timer: stop at the end of the current song")
        ui?.onState()
    }

    fun startSleep(minutes: Int) {
        cancelSleep(resetLabel = false)
        sleepEndAt = System.currentTimeMillis() + minutes * 60_000L
        val r = Runnable {
            try { player?.pause() } catch (_: Exception) {}
            sleepRunnable = null
            sleepEndAt = 0L
            pausedBecauseAppHidden = false
            applyVolume()
            sleepText = AppLang.t("تایمر خواب: پخش متوقف شد", "Sleep timer: playback stopped")
            notifyState(sync = true)
        }
        sleepRunnable = r
        handler.postDelayed(r, minutes * 60_000L)
        sleepText = AppLang.t("تایمر خواب: توقف بعد از ", "Sleep timer: stop after ") + PersianDigits.toPersian(minutes.toString()) +
            AppLang.t(" دقیقه (صدا در ۱۵ ثانیهٔ آخر کم می‌شود)", " minutes (the sound fades in the last 15 seconds)")
        ui?.onState()
    }

    // ---------------------------------------------------------------------------------
    // چرخهٔ حیات میزبان
    // ---------------------------------------------------------------------------------

    /** صفحهٔ تنظیم آهنگ بسته شد. بسته به گزینه، پخش می‌ماند یا قطع می‌شود. */
    fun onHostDestroyed(finishing: Boolean, changingConfig: Boolean) {
        if (changingConfig) return
        if (player == null) return
        if (policy == POLICY_THIS_SCREEN && finishing) {
            stopFromSystem(null)
            return
        }
        ensureSession()
        syncService()
        if (!hintShown && policy != POLICY_THIS_SCREEN && (isPlaying() || prepared)) {
            hintShown = true
            app?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putBoolean("leave_hint", true)?.apply()
            toast(AppLang.t("پخش ادامه دارد و طبق «", "Playback continues and stops according to “") + policyTitle() + AppLang.t("» قطع می‌شود", "”"))
        }
    }

    fun noteServiceAlive() {
        serviceAlive = true
    }

    fun onServiceStarted() {
        serviceAlive = true
        serviceStartRequested = true
        if (player == null) requestStopService()
        else {
            ensureSession()
            refreshNotification()
        }
    }

    fun onServiceDestroyed() {
        serviceAlive = false
        serviceStartRequested = false
        releaseWake()
        if (player == null) releaseSession()
    }

    /**
     * تسک از recents حذف شد. بسته به policy رفتار متفاوت است:
     * - UNTIL_USER / END_TRACK / END_QUEUE: سرویس foreground داره، ادامه بده
     * - بقیه: قطع کن
     */
    fun onTaskRemoved() {
        when (policy) {
            POLICY_UNTIL_USER, POLICY_END_TRACK, POLICY_END_QUEUE -> {
                // ادامه بده — کاربر خواسته پخش بمونه
                ensureSession()
                syncService()
            }
            else -> stopFromSystem(null)
        }
    }

    private fun onAppForeground() {
        if (policy == POLICY_WHILE_OPEN && pausedBecauseAppHidden) {
            pausedBecauseAppHidden = false
            try {
                if (player != null && prepared && !isPlaying()) {
                    requestFocus()
                    applyVolume()
                    player?.start()
                }
            } catch (_: Exception) {}
            notifyState(sync = true)
        }
    }

    private fun onAppBackground() {
        if (policy != POLICY_WHILE_OPEN) return
        if (isPlaying()) {
            pausedBecauseAppHidden = true
            try { player?.pause() } catch (_: Exception) {}
            notifyState(sync = true)
        }
    }

    private fun onAppUiGone() {
        if (player == null && !prepared) return
        when (policy) {
            POLICY_UNTIL_USER, POLICY_END_TRACK, POLICY_END_QUEUE -> {
                ensureSession()
                syncService()
            }
            else -> stopFromSystem(null)
        }
    }

    private fun stopFromSystem(message: String?) {
        pausedBecauseAppHidden = false
        cancelSleep(resetLabel = true)
        releasePlayer()
        abandonFocus()
        notifyState(sync = true)
        if (!message.isNullOrBlank()) toast(message)
    }

    // ---------------------------------------------------------------------------------
    // پایان آهنگ
    // ---------------------------------------------------------------------------------

    private fun onTrackCompleted(finished: MediaPlayer) {
        if (sleepAfterTrack) {
            sleepAfterTrack = false
            sleepText = AppLang.t("تایمر خواب: پخش متوقف شد", "Sleep timer: playback stopped")
            syncLooping()
            notifyState(sync = true)
            return
        }
        if (policy == POLICY_END_TRACK) {
            finishAndStop(AppLang.t("پخش این آهنگ تمام شد", "This song finished"))
            return
        }
        when (profile.repeatMode) {
            0 -> notifyState(sync = false)
            1 -> if (player === finished) play(index)
            2 -> {
                val next = index + 1
                if (next >= queue.size) {
                    if (policy == POLICY_END_QUEUE) finishAndStop(AppLang.t("فهرست تمام شد", "The list finished"))
                    else if (player === finished) play(0)
                } else if (player === finished) play(next)
            }
            else -> {
                if (policy == POLICY_END_QUEUE) {
                    val next = index + 1
                    if (next >= queue.size) finishAndStop(AppLang.t("فهرست تمام شد", "The list finished"))
                    else if (player === finished) play(next)
                } else if (player === finished) play(randomOther())
            }
        }
    }

    private fun finishAndStop(message: String) {
        releasePlayer()
        abandonFocus()
        toast(message)
        notifyState(sync = true)
    }

    private fun randomOther(): Int {
        if (queue.size <= 1) return 0
        var n = index
        var guard = 0
        while (n == index && guard < 8) {
            n = queue.indices.random()
            guard++
        }
        return n
    }

    // ---------------------------------------------------------------------------------
    // tick
    // ---------------------------------------------------------------------------------

    private fun tick() {
        val p = player ?: return
        if (!prepared) return
        try {
            val pos = p.currentPosition
            if (abA >= 0 && abB > abA && pos >= abB && p.isPlaying) p.seekTo(abA)
            if (profile.autoFade || sleepEndAt > 0L) applyVolume()
        } catch (_: Exception) {}

        // ✅ WakeLock renew خودکار
        if (wakeLock?.isHeld == true && System.currentTimeMillis() > wakeRenewAt) {
            acquireWake()
        }

        val now = System.currentTimeMillis()
        if (mediaSession != null && now - lastSessionAt > 1000L) {
            lastSessionAt = now
            updateSession()
        }
        ui?.onProgress()
    }

    private fun ensureTicker() {
        if (ticking) return
        ticking = true
        handler.post(ticker)
    }

    // ---------------------------------------------------------------------------------
    // پخش‌کننده — آزادسازی و حجم
    // ---------------------------------------------------------------------------------

    private fun releasePlayer() {
        val p = player
        player = null
        prepared = false
        if (p != null) {
            try {
                p.setOnCompletionListener(null)
                p.setOnPreparedListener(null)
                p.setOnErrorListener(null)
            } catch (_: Exception) {}
            try { p.attachAuxEffect(0) } catch (_: Throwable) {}
        }
        releaseEffects()
        if (p != null) {
            try { p.stop() } catch (_: Exception) {}
            try { p.release() } catch (_: Exception) {}
        }
        releaseWake()
    }

    private fun applyVolume() {
        val p = player ?: return
        if (!prepared) return
        var v = profile.volume
        if (ducked) v *= 0.3f
        if (profile.autoFade) {
            try {
                val dur = p.duration
                val pos = p.currentPosition
                if (dur > FADE_MS * 3) {
                    val m = min(pos.toFloat() / FADE_MS, (dur - pos).toFloat() / FADE_MS).coerceIn(0f, 1f)
                    v *= m
                }
            } catch (_: Exception) {}
        }
        if (sleepEndAt > 0L) {
            val left = sleepEndAt - System.currentTimeMillis()
            if (left < SLEEP_FADE_MS) v *= (left.toFloat() / SLEEP_FADE_MS).coerceIn(0f, 1f)
        }
        try { p.setVolume(v, v) } catch (_: Exception) {}
    }

    private fun refreshParams() {
        val p = player ?: return
        if (!prepared) return
        try {
            if (p.isPlaying) applyPlaybackParams(p) else paramsDirty = true
        } catch (_: Exception) {}
    }

    private fun applyPlaybackParams(p: MediaPlayer) {
        try {
            val params = PlaybackParams()
            params.setSpeed((profile.fx.speed * profile.userSpeed).coerceIn(0.5f, 2.0f))
            params.setPitch(
                (profile.fx.pitch * 2.0.pow(profile.userPitchSemis / 12.0).toFloat()).coerceIn(0.5f, 2.0f)
            )
            p.playbackParams = params
        } catch (_: Exception) {}
    }

    // ---------------------------------------------------------------------------------
    // افکت‌های صوتی زنده
    // ---------------------------------------------------------------------------------

    private fun attachEffects(p: MediaPlayer) {
        releaseEffects()
        val sid = try { p.audioSessionId } catch (_: Exception) { 0 }
        try { equalizer = Equalizer(0, sid).also { it.setEnabled(true) } } catch (_: Throwable) { equalizer = null }
        try { bassBoost = BassBoost(0, sid).also { it.setEnabled(true) } } catch (_: Throwable) { bassBoost = null }
        try { virtualizer = Virtualizer(0, sid).also { it.setEnabled(true) } } catch (_: Throwable) { virtualizer = null }
        try { loudness = LoudnessEnhancer(sid).also { it.setEnabled(true) } } catch (_: Throwable) { loudness = null }
        try {
            val r = PresetReverb(0, 0)
            r.setEnabled(true)
            reverbFx = r
            p.attachAuxEffect(r.id)
            p.setAuxEffectSendLevel(1.0f)
        } catch (_: Throwable) {
            reverbFx = null
        }
    }

    private fun releaseEffects() {
        try { equalizer?.release() } catch (_: Throwable) {}
        try { bassBoost?.release() } catch (_: Throwable) {}
        try { virtualizer?.release() } catch (_: Throwable) {}
        try { loudness?.release() } catch (_: Throwable) {}
        try { reverbFx?.release() } catch (_: Throwable) {}
        equalizer = null
        bassBoost = null
        virtualizer = null
        loudness = null
        reverbFx = null
    }

    private fun applyEffects() {
        val fx = profile.fx
        equalizer?.let { e ->
            try {
                val range = e.bandLevelRange
                val n = e.numberOfBands.toInt()
                val eqGains = fx.eq
                for (b in 0 until n) {
                    val base = if (eqGains == null) 0f
                    else eqGains[(b * (eqGains.size - 1) / max(1, n - 1)).coerceIn(0, eqGains.size - 1)]
                    val gi = (b * 4 / max(1, n - 1)).coerceIn(0, 4)
                    val frac = (base + profile.manualEq.getOrElse(gi) { 0f }).coerceIn(-1f, 1f)
                    val hi = range[1].toInt()
                    val lo = range[0].toInt()
                    val level = if (frac >= 0f) frac * hi else frac * (-lo)
                    e.setBandLevel(b.toShort(), level.toInt().coerceIn(lo, hi).toShort())
                }
            } catch (_: Throwable) {}
        }
        try { bassBoost?.setStrength(max(fx.bass, profile.manualBass).coerceIn(0, 1000).toShort()) } catch (_: Throwable) {}
        try { virtualizer?.setStrength(max(fx.virt, profile.manualVirt).coerceIn(0, 1000).toShort()) } catch (_: Throwable) {}
        try { loudness?.setTargetGain(profile.loudGain * 10) } catch (_: Throwable) {}
        val reverb = if (profile.manualReverb >= 0) profile.manualReverb else fx.reverb
        try { reverbFx?.preset = reverb.coerceIn(0, 6).toShort() } catch (_: Throwable) {}
    }

    // ---------------------------------------------------------------------------------
    // فوکوس صدا
    // ---------------------------------------------------------------------------------

    @Suppress("DEPRECATION")
    private fun requestFocus() {
        if (hasFocus) return
        val ctx = app ?: return
        try {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val res = if (Build.VERSION.SDK_INT >= 26) {
                val req = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setOnAudioFocusChangeListener(focusListener, handler)
                    .build().also { focusRequest = it }
                am.requestAudioFocus(req)
            } else {
                am.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
            }
            hasFocus = res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } catch (_: Exception) {}
    }

    @Suppress("DEPRECATION")
    private fun abandonFocus() {
        val ctx = app ?: return
        try {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            if (Build.VERSION.SDK_INT >= 26) focusRequest?.let { am.abandonAudioFocusRequest(it) }
            else am.abandonAudioFocus(focusListener)
        } catch (_: Exception) {}
        hasFocus = false
        resumeOnGain = false
        ducked = false
    }

    // ---------------------------------------------------------------------------------
    // MediaSession
    // ---------------------------------------------------------------------------------

    private fun ensureSession() {
        val ctx = app ?: return
        if (mediaSession == null) {
            mediaSession = MediaSession(ctx, "studio_playback").apply {
                setCallback(object : MediaSession.Callback() {
                    override fun onPlay() { handler.post { if (!isPlaying()) toggle() } }
                    override fun onPause() { handler.post { if (isPlaying()) toggle() } }
                    override fun onStop() { handler.post { stopUser() } }
                    override fun onSkipToNext() { handler.post { step(1) } }
                    override fun onSkipToPrevious() { handler.post { step(-1) } }
                    override fun onSeekTo(pos: Long) { handler.post { seekTo(pos.toInt()) } }
                }, handler)
                setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS or MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS)
                setPlaybackToLocal(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
            }
        }
        try { mediaSession?.isActive = true } catch (_: Exception) {}
        updateSession()
    }

    private fun updateSession() {
        val s = mediaSession ?: return
        try {
            val playing = isPlaying()
            val state = when {
                playing -> PlaybackState.STATE_PLAYING
                prepared -> PlaybackState.STATE_PAUSED
                else -> PlaybackState.STATE_STOPPED
            }
            s.setPlaybackState(
                PlaybackState.Builder()
                    .setActions(
                        PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_STOP or
                            PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                            PlaybackState.ACTION_SEEK_TO
                    )
                    .setState(state, positionMs(), if (playing) profile.userSpeed else 0f)
                    .build()
            )
            s.setMetadata(
                MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, currentTitle() ?: AppLang.t("تنظیم آهنگ", "Audio studio"))
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, policyTitle())
                    .putLong(MediaMetadata.METADATA_KEY_DURATION, durationMs())
                    .build()
            )
            
            if (playing && needsNotification()) acquireWake() else if (!playing) releaseWake()
        
        } catch (_: Exception) {}
        
    }

    private fun releaseSession() {
        try {
            mediaSession?.isActive = false
            mediaSession?.release()
        } catch (_: Exception) {}
        mediaSession = null
    }

    // ---------------------------------------------------------------------------------
    // سرویس
    // ---------------------------------------------------------------------------------

    private fun shouldHoldService(): Boolean = player != null && needsNotification()

    private fun syncService() {
        val ctx = app ?: return
        if (shouldHoldService()) {
            ensureSession()
            serviceStartRequested = true
            try {
                ContextCompat.startForegroundService(ctx, Intent(ctx, StudioPlaybackService::class.java))
            } catch (_: Exception) {
                serviceStartRequested = false
            }
        } else if (serviceAlive || serviceStartRequested) {
            requestStopService()
        }
    }

    private fun requestStopService() {
        val ctx = app ?: return
        serviceStartRequested = false
        try { ctx.stopService(Intent(ctx, StudioPlaybackService::class.java)) } catch (_: Exception) {}
    }

    private fun refreshNotification() {
        try { refresher?.invoke() } catch (_: Exception) {}
    }

    private fun notifyState(sync: Boolean) {
        updateSession()
        if (sync) syncService() else refreshNotification()
        ui?.onState()
    }

    // ---------------------------------------------------------------------------------
    // WakeLock با renew خودکار
    // ---------------------------------------------------------------------------------

    /** WakeLock با timeout کوتاه + renew خودکار در tick. */
    private fun acquireWake() {
        val ctx = app ?: return
        try {
            if (wakeLock?.isHeld == true) {
                // renew: فقط زمان‌بندی reset می‌شود
                wakeRenewAt = System.currentTimeMillis() + WAKE_TIMEOUT_MS - WAKE_RENEW_BEFORE_MS
                return
            }
            val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "dabireh:studio_playback").apply {
                setReferenceCounted(false)
                acquire(WAKE_TIMEOUT_MS)
            }
            wakeRenewAt = System.currentTimeMillis() + WAKE_TIMEOUT_MS - WAKE_RENEW_BEFORE_MS
        } catch (_: Exception) {}
    }

    private fun releaseWake() {
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Exception) {}
        wakeLock = null
        wakeRenewAt = 0L
    }

    // ---------------------------------------------------------------------------------
    // Screen receiver
    // ---------------------------------------------------------------------------------

    private fun updateScreenReceiver() {
        val ctx = app ?: return
        if (policy == POLICY_SCREEN_OFF && !screenRegistered) {
            val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
            if (Build.VERSION.SDK_INT >= 33) ctx.registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            else ctx.registerReceiver(screenReceiver, filter)
            screenRegistered = true
        } else if (policy != POLICY_SCREEN_OFF && screenRegistered) {
            try { ctx.unregisterReceiver(screenReceiver) } catch (_: Exception) {}
            screenRegistered = false
        }
    }

    // ---------------------------------------------------------------------------------
    // کمکی
    // ---------------------------------------------------------------------------------

    private fun toast(message: String) {
        val ctx = app ?: return
        handler.post {
            try { Toast.makeText(ctx, message, Toast.LENGTH_LONG).show() } catch (_: Exception) {}
        }
    }

    private fun fmt(ms: Long): String {
        val s = max(0L, ms / 1000L)
        return PersianDigits.toPersian(String.format(Locale.US, "%d:%02d", s / 60, s % 60))
    }
}
