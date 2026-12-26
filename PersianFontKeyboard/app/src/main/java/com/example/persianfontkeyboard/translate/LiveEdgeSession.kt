package com.example.persianfontkeyboard.translate

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.StreamFailLog
import com.example.persianfontkeyboard.StreamLangCheck
import kotlin.math.abs
import kotlin.math.max

/**
 * «تأخیر عمدی + FFmpeg جدا» برای ترجمه و دوبلهٔ کانال‌های زندهٔ HLS (پخش زنده شبکه‌های تلویزیونی و رادیویی).
 *
 * موتور ترجمه صدا را از خود پلیر نمی‌گیرد (آن‌وقت نتیجه همیشه دیر می‌رسد)، بلکه:
 *  • پلیر اصلی را [LiveEdgeDelay] ثانیه عقب‌تر از لبهٔ زنده پخش می‌کنیم؛
 *  • یک FFmpeg جدا ([LiveEdgeReader]) صدای همان کانال را از نزدیک لبهٔ زنده می‌خواند و به موتور می‌دهد.
 * هر خطی که موتور می‌سازد پیش از رسیدن پلیر به آن لحظه آماده است.
 *
 * زمانِ نتیجه‌ها روی «ساعت مشترک» ([LiveEdgeClock]) است. برای این‌که زیرنویس دقیق بنشیند،
 * [EnvelopeAligner] پوشهٔ انرژیِ صدای پلیر (از [LiveAudioTap]) و صدای FFmpeg را مقایسه و خطا را اصلاح می‌کند؛
 * کاربر هم می‌تواند دستی جابه‌جا کند.
 *
 * علت هر شکست در [StreamFailLog] ثبت می‌شود (نشان ⚠ کنار نام کانال)، و اگر مدل گفتار با زبان گفتار نخواند
 * ([StreamLangCheck]) در متن وضعیت هشدار می‌آید.
 *
 * همهٔ تابع‌های عمومیِ این کلاس باید از نخ اصلی صدا زده شوند (به پلیر دست می‌زنند)، جز [tapListener] که روی نخ صدا کار می‌کند.
 */
@OptIn(UnstableApi::class)
class LiveEdgeSession(
    private val app: Context,
    private val player: () -> ExoPlayer?,
    private val sink: LookAheadAudioFeeder.Sink
) {
    enum class State { IDLE, WAITING, RUNNING, SUSPENDED, FAILED }

    companion object {
        /**
         * فاصلهٔ پلیر از لبهٔ زنده (میلی‌ثانیه) یا [C.TIME_UNSET].
         *
         * بعضی کانال‌های HLS (مثل شبکه‌های استانی؛ مثلاً «دنا») در فهرست خود `EXT-X-PROGRAM-DATE-TIME` ندارند و ExoPlayer برایشان
         * `currentLiveOffset` را نامعلوم می‌گذارد؛ در این حالت فاصله را از پنجرهٔ زنده حساب می‌کنیم
         * (طول پنجره منهای جای فعلیِ پخش در همان پنجره).
         */
        fun liveOffsetOf(p: ExoPlayer): Long {
            val direct = try { p.currentLiveOffset } catch (_: Throwable) { C.TIME_UNSET }
            if (direct != C.TIME_UNSET) return direct
            return try {
                if (!p.isCurrentMediaItemLive) return C.TIME_UNSET
                val tl = p.currentTimeline
                if (tl.isEmpty) return C.TIME_UNSET
                val w = tl.getWindow(p.currentMediaItemIndex, Timeline.Window())
                val d = w.durationMs
                if (d == C.TIME_UNSET || d <= 0L) C.TIME_UNSET else LiveEdgeOffsetMath.fromWindow(d, p.currentPosition)
            } catch (_: Throwable) {
                C.TIME_UNSET
            }
        }

        private const val RATE = 16_000
        private const val FRAME = 800
        /** مهلت آماده‌شدن پلیر وقتی در حال بارگذاری نیست (مثلاً بی‌حرکت یا بدون پخش). */
        private const val WAIT_TIMEOUT_MS = 25_000L
        /** مهلت بیشتر وقتی پلیر در حال بارگذاری (BUFFERING) است؛ روی اینترنت کند یا فیلترشده ۲۵ ثانیه کم بود. */
        private const val WAIT_BUFFERING_MS = 90_000L
        /** اگر پلیر خطای قطعی داد، بعد از این مدت (برای فرصت بازیابی خودکار) شکست اعلام می‌شود. */
        private const val WAIT_ERROR_MS = 8_000L
        private const val PAUSE_RELEASE_MS = 45_000L
        private const val FIRST_SOLVE_AFTER_MS = 20_000L
        private const val SOLVE_EVERY_LOCKED_MS = 60_000L
        private const val SOLVE_EVERY_SEARCH_MS = 6_000L

        /** تنظیمات تأخیر عمدی را به یک [MediaItem.LiveConfiguration] تبدیل می‌کند (پلیر از همان آغاز عقب‌تر شروع کند). */
        fun liveConfiguration(delaySec: Double): MediaItem.LiveConfiguration {
            val ms = (delaySec * 1000.0).toLong().coerceAtLeast(1000L)
            return MediaItem.LiveConfiguration.Builder()
                .setTargetOffsetMs(ms)
                .setMinOffsetMs((ms - 5_000L).coerceAtLeast(0L))
                .setMaxOffsetMs(ms + 600_000L)
                // سرعت ثابت: وگرنه پلیر برای رسیدن به لبهٔ زنده تند می‌شود و تأخیر را از بین می‌برد
                .setMinPlaybackSpeed(1f)
                .setMaxPlaybackSpeed(1f)
                .build()
        }
    }

    @Volatile var state = State.IDLE
        private set
    @Volatile var failure: String? = null
        private set

    /** هشدار ناسازگاری مدل گفتار و زبان ([StreamLangCheck])؛ null = مشکلی دیده نشد. */
    @Volatile var langHint: String? = null
        private set

    /** مقدارِ ساعت مشترک؛ تا [arm] نشده معنایی ندارد. */
    @Volatile var clock = LiveEdgeClock(System.currentTimeMillis() - 600_000L)
        private set
    val aligner = EnvelopeAligner()

    /** پس از شروع واقعیِ خواندن صدا (روی نخ اصلی). */
    var onRunning: (() -> Unit)? = null

    /** وقتی کار نکرد (روی نخ اصلی)؛ کنترلر به روش هم‌زمان با پخش برمی‌گردد. */
    var onFailed: ((String) -> Unit)? = null

    private var reader: LiveEdgeReader? = null
    private var url = ""
    private var headers: Map<String, String>? = null
    private var waitingSince = 0L
    private var runningSince = 0L
    private var lastSolveWall = 0L
    private var lastDelayCheck = 0L
    private var lastRestarts = 0
    private var pausedSince = 0L
    private var lastFixed = -1
    private var failCleared = false
    @Volatile private var solving = false
    @Volatile private var locked = false
    @Volatile private var lastCorr = 0.0
    @Volatile private var solveFailures = 0
    private var windowSecCached: Double? = null
    @Volatile private var targetSec = 0.0

    val active: Boolean get() = state == State.RUNNING

    // ─────────── محاسبهٔ تأخیر ───────────

    fun windowSec(): Double? {
        return try {
            val p = player() ?: return windowSecCached
            val tl = p.currentTimeline
            if (tl.isEmpty) return windowSecCached
            val w = tl.getWindow(p.currentMediaItemIndex, Timeline.Window())
            val d = w.durationMs
            if (d == C.TIME_UNSET || d <= 0L) windowSecCached else (d / 1000.0).also { windowSecCached = it }
        } catch (_: Throwable) {
            windowSecCached
        }
    }

    /** تأخیر هدف (ثانیه) با تنظیمات فعلی. */
    fun targetDelaySec(dubbing: Boolean, p95LatencySec: Double?): Double =
        LiveEdgeDelay.target(LiveTranslateSettings.liveEdgeDelaySec(app), dubbing, p95LatencySec, windowSec(), slow = TranslateSettings.localAiFirst(app))

    /** تأخیر هدف پیش از آماده‌شدن پلیر (پنجرهٔ کانال هنوز معلوم نیست، پس سقفی از پنجره اعمال نمی‌شود). */
    fun configuredDelaySec(dubbing: Boolean, p95LatencySec: Double?): Double =
        LiveEdgeDelay.target(LiveTranslateSettings.liveEdgeDelaySec(app), dubbing, p95LatencySec, null, slow = TranslateSettings.localAiFirst(app))

    fun currentDelaySec(): Double? {
        val p = player() ?: return null
        val off = liveOffsetOf(p)
        return if (off == C.TIME_UNSET) null else off / 1000.0
    }

    fun windowText(): String? = windowSec()?.let { "${it.toInt()}" }

    // ─────────── چرخهٔ حیات ───────────

    /** آمادهٔ شروع شو؛ خواندن وقتی پلیر آمادهٔ پخش زنده شد (و تأخیرش معلوم شد) شروع می‌شود. */
    fun arm(url: String, headers: Map<String, String>?, tap: LiveAudioTap) {
        stop(false, tap)
        this.url = url
        this.headers = headers
        clock = LiveEdgeClock(System.currentTimeMillis() - 600_000L)
        aligner.clear()
        locked = false
        solveFailures = 0
        lastRestarts = 0
        lastFixed = -1
        failure = null
        failCleared = false
        langHint = try { StreamLangCheck.hint(app) } catch (_: Throwable) { null }
        windowSecCached = null
        waitingSince = System.currentTimeMillis()
        state = State.WAITING
        tap.listener = tapListener
    }

    /**
     * متوقف می‌کند. [goLive] درست یعنی پلیر دوباره به لبهٔ زنده (با چند ثانیه فاصله) برگردد؛
     * وقتی کاربر ویژگی را خاموش کرده لازم است.
     */
    fun stop(goLive: Boolean, tap: LiveAudioTap?) {
        reader?.stop()
        reader = null
        if (tap != null && tap.listener === tapListener) tap.listener = null
        val was = state
        state = State.IDLE
        if (goLive && was == State.RUNNING) goLive()
    }

    /** پلیر را به نزدیک لبهٔ زنده برمی‌گرداند (چند ثانیه فاصله برای بافر). */
    fun goLive() {
        try {
            val p = player() ?: return
            val off = liveOffsetOf(p)
            if (off != C.TIME_UNSET && off > 8_000L) p.seekTo(p.currentPosition + off - 4_000L)
        } catch (_: Throwable) {
        }
    }

    // ─────────── نخ اصلی: هر ۲۰۰ میلی‌ثانیه ───────────

    /** موقعیتِ محتوایی که الان شنیده می‌شود (محور برچسب‌های FFmpeg). */
    fun position(): Double = clock.positionNow(System.currentTimeMillis())

    fun tick(dubbing: Boolean, p95LatencySec: Double?) {
        val p = player() ?: return
        val now = System.currentTimeMillis()
        val off = liveOffsetOf(p)
        if (off != C.TIME_UNSET) {
            clock.liveOffsetMs = off
            reader?.playerOffsetSec = off / 1000.0
        }
        clock.manualSec = -LiveTranslateSettings.liveEdgeSyncMs(app) / 1000.0

        when (state) {
            State.SUSPENDED -> {
                // کاربر دوباره پخش را زده: از نو آماده می‌شویم
                if (p.playWhenReady) {
                    waitingSince = now
                    state = State.WAITING
                }
            }
            State.WAITING -> {
                val ps = try { p.playbackState } catch (_: Throwable) { Player.STATE_IDLE }
                val live = try { p.isCurrentMediaItemLive } catch (_: Throwable) { false }
                val ready = ps == Player.STATE_READY && live && off != C.TIME_UNSET
                if (ready) {
                    begin(p, dubbing, p95LatencySec)
                } else {
                    val waited = now - waitingSince
                    val perr = try { p.playerError } catch (_: Throwable) { null }
                    if (perr != null && waited > WAIT_ERROR_MS) {
                        fail(
                            AppLang.t(
                                "پلیر کانال زنده خطا داد (${perr.errorCodeName}). لینک کانال یا اینترنت را بررسی کنید.",
                                "The live channel player reported an error (${perr.errorCodeName}). Check the channel link or your connection."
                            )
                        )
                    } else {
                        // در حال بارگذاری (اینترنت کند/فیلترشده): مهلت بلندتر
                        val limit = if (ps == Player.STATE_BUFFERING) WAIT_BUFFERING_MS else WAIT_TIMEOUT_MS
                        if (waited > limit) fail(waitFailReason(ps, live, off))
                    }
                }
            }
            State.RUNNING -> {
                val r = reader
                if (r == null) {
                    fail(AppLang.t("خواندن صدا متوقف شد.", "Audio reading stopped."))
                    return
                }
                if (!r.active && r.error != null) {
                    fail(r.error ?: "")
                    return
                }
                // با اولین صدای دریافتی، شکست قبلیِ ثبت‌شده برای این لینک پاک می‌شود
                if (r.streaming && !failCleared) {
                    failCleared = true
                    try { StreamFailLog.clear(app, url) } catch (_: Throwable) { }
                }
                if (r.restarts != lastRestarts) {
                    // دورهٔ تازه با تخمین تازه: هم‌ترازی از نو
                    lastRestarts = r.restarts
                    aligner.clear()
                    locked = false
                    lastSolveWall = now
                }
                // توقف طولانی: خواندن صدا را رها می‌کنیم (وگرنه اینترنت و باتری هدر می‌رود و قطعه‌ها از پنجرهٔ کانال می‌افتند)
                if (!p.playWhenReady) {
                    if (pausedSince == 0L) pausedSince = now
                    if (now - pausedSince > PAUSE_RELEASE_MS) {
                        reader?.stop()
                        reader = null
                        pausedSince = 0L
                        state = State.SUSPENDED
                        return
                    }
                } else {
                    pausedSince = 0L
                }
                maybeAlign(now, r)
                maintainDelay(p, dubbing, p95LatencySec, now, off)
            }
            else -> {}
        }
    }

    /** علتِ دقیقِ «پلیر آماده نشد» برای نمایش به کاربر (به‌جای پیام کلی). */
    private fun waitFailReason(ps: Int, live: Boolean, off: Long): String = when {
        ps == Player.STATE_BUFFERING -> AppLang.t(
            "پلیر کانال زنده تا ۹۰ ثانیه بارگذاری شد ولی شروع نشد (اینترنت کند، لینک محدود یا فیلتر).",
            "The live channel player kept buffering for 90 s and never started (slow connection, restricted link or filtering)."
        )
        ps == Player.STATE_IDLE -> AppLang.t(
            "پلیر کانال زنده شروع به پخش نکرد؛ لینک کانال را عوض کنید یا دوباره امتحان کنید.",
            "The live channel player never started; try another link for this channel or retry."
        )
        ps == Player.STATE_ENDED -> AppLang.t(
            "پخش کانال پایان یافت (فهرست HLS پایان‌یافته است).",
            "The channel playback ended (the HLS playlist has ended)."
        )
        !live -> AppLang.t(
            "این پخش «زنده» شناخته نشد (فهرست HLS زنده نیست)؛ ترجمهٔ لبهٔ زنده فقط روی کانال‌های زنده کار می‌کند.",
            "This stream isn't recognised as live (the HLS playlist isn't live); live-edge translation only works on live channels."
        )
        off == C.TIME_UNSET -> AppLang.t(
            "پلیر تأخیر نسبت به پخش زنده را گزارش نکرد و از روی پنجرهٔ کانال هم محاسبه نشد (فهرست HLS این کانال پنجرهٔ زندهٔ معتبر ندارد).",
            "The player didn't report its offset from the live edge and it couldn't be derived from the channel window either (this channel's HLS playlist has no valid live window)."
        )
        else -> AppLang.t("پلیر کانال زنده آماده نشد.", "The live channel player wasn't ready.")
    }

    private fun begin(p: ExoPlayer, dubbing: Boolean, p95: Double?) {
        val target = targetDelaySec(dubbing, p95)
        targetSec = target
        lastFixed = LiveTranslateSettings.liveEdgeDelaySec(app)
        var offMs = liveOffsetOf(p).let { if (it == C.TIME_UNSET) (target * 1000.0).toLong() else it }
        val diff = offMs - (target * 1000.0).toLong()
        if (abs(diff) > 6_000L) {
            // پلیر هنوز روی تأخیر دلخواه نیست (مثلاً از لبهٔ زنده شروع کرده)
            try {
                p.seekTo(max(0L, p.currentPosition + diff))
                offMs = (target * 1000.0).toLong()
            } catch (_: Throwable) {
            }
        }
        clock.liveOffsetMs = offMs
        aligner.clear()
        locked = false
        solveFailures = 0
        lastRestarts = 0
        pausedSince = 0L
        val r = LiveEdgeReader(app, sink, clock, aligner) { bitrate() }
        r.playerOffsetSec = offMs / 1000.0
        reader = r
        runningSince = System.currentTimeMillis()
        lastSolveWall = runningSince
        lastDelayCheck = runningSince
        state = State.RUNNING
        r.start(url, headers, LiveTranslateSettings.liveEdgeQuality(app), p.audioFormat?.language)
        onRunning?.invoke()
    }

    private fun fail(why: String) {
        reader?.stop()
        reader = null
        failure = why
        state = State.FAILED
        // علت را برای نشان ⚠ کنار کانال و «بررسی این کانال» نگه می‌داریم
        try { StreamFailLog.record(app, url, why) } catch (_: Throwable) { }
        onFailed?.invoke(why)
    }

    private fun bitrate(): Long = try {
        DefaultBandwidthMeter.getSingletonInstance(app).bitrateEstimate
    } catch (_: Throwable) {
        0L
    }

    // ─────────── هم‌ترازی خودکار ───────────

    private fun maybeAlign(now: Long, r: LiveEdgeReader) {
        if (!LiveTranslateSettings.liveEdgeAutoSync(app)) {
            return
        }
        if (!r.streaming || solving) return
        if (now - runningSince < FIRST_SOLVE_AFTER_MS) return
        val every = if (locked) SOLVE_EVERY_LOCKED_MS else SOLVE_EVERY_SEARCH_MS
        if (now - lastSolveWall < every) return
        lastSolveWall = now
        solving = true
        val range = 2.0 * max(4.0, r.targetSec) + 4.0
        val th = Thread({
            try {
                val res = aligner.solve(-range, range)
                if (res != null) {
                    val cur = clock.autoDriftSec
                    // اولین بار: همان مقدار. بعدی‌ها: اگر کم عوض شده نرم، اگر زیاد (دورهٔ تازه) یک‌جا
                    clock.autoDriftSec = if (!locked || abs(res.driftSec - cur) > 1.5) res.driftSec else cur + (res.driftSec - cur) * 0.5
                    lastCorr = res.corr
                    locked = true
                    solveFailures = 0
                } else {
                    solveFailures++
                }
            } catch (_: Throwable) {
                solveFailures++
            } finally {
                solving = false
            }
        }, "live-edge-align")
        th.isDaemon = true
        th.start()
    }

    // ─────────── نگه‌داشتن تأخیر ───────────

    /**
     * اگر پلیر خیلی از تأخیر هدف دورتر شده (مثلاً بعد از توقف‌های طولانی) یا کاربر تأخیر ثابتِ تازه‌ای انتخاب کرده،
     * پرش می‌کند. تغییرهای کوچک خودکار نادیده گرفته می‌شود تا زیرنویس/دوبله بی‌خود پرش نکند.
     */
    private fun maintainDelay(p: ExoPlayer, dubbing: Boolean, p95: Double?, now: Long, offMs: Long) {
        if (now - lastDelayCheck < 5_000L || offMs == C.TIME_UNSET) return
        lastDelayCheck = now
        val offSec = offMs / 1000.0
        val fixed = LiveTranslateSettings.liveEdgeDelaySec(app)
        val target = targetDelaySec(dubbing, p95)
        targetSec = target
        val userChanged = fixed != lastFixed
        lastFixed = fixed
        val tooFar = offSec - target > max(30.0, 0.75 * target)
        if (!userChanged && !tooFar) return
        if (!userChanged && !p.isPlaying) return
        val diffMs = ((offSec - target) * 1000.0).toLong()
        if (abs(diffMs) < 3_000L) return
        try {
            p.seekTo(max(0L, p.currentPosition + diffMs))
        } catch (_: Throwable) {
        }
    }

    // ─────────── شنود صدای پلیر (نخ صدا) ───────────

    val tapListener = object : LiveAudioTap.Listener {
        private var acc = 0
        private var sumSq = 0.0

        override fun onPcm(epoch: Int, startSample: Long, pcm: ShortArray) {
            if (state != State.RUNNING && state != State.WAITING) return
            val nowAxis = clock.playerAxisNow(System.currentTimeMillis())
            val last = pcm.size - 1
            for (i in pcm.indices) {
                val x = pcm[i] / 32768.0
                sumSq += x * x
                acc++
                if (acc == FRAME) {
                    // لحظهٔ پایان این قاب: اکنون منهای نمونه‌های باقی‌ماندهٔ همین بسته
                    val endAxis = nowAxis - (last - i).toDouble() / RATE
                    aligner.addPlayer(endAxis - EnvelopeAligner.FRAME_SEC, Math.sqrt(sumSq / FRAME).toFloat())
                    acc = 0
                    sumSq = 0.0
                }
            }
        }

        override fun onFlush(epoch: Int) {
            acc = 0
            sumSq = 0.0
        }
    }

    // ─────────── وضعیت برای نمایش ───────────

    /** متن وضعیت؛ اگر مدل گفتار با زبان نخواند، یک خط هشدار هم ته آن می‌آید. */
    fun statusText(): String {
        val base = statusCore()
        val hint = langHint
        return if (hint != null && (state == State.WAITING || state == State.RUNNING)) base + "\n⚠ " + hint else base
    }

    private fun statusCore(): String {
        val r = reader
        return when (state) {
            State.IDLE -> ""
            State.SUSPENDED -> AppLang.t("📡 پخش متوقف است؛ با ادامهٔ پخش، خواندن صدا از سر گرفته می‌شود.", "📡 Playback is paused; audio reading resumes when you play again.")
            State.WAITING -> AppLang.t("📡 منتظر آماده شدن پخش زنده…", "📡 Waiting for the live playback to be ready…")
            State.FAILED -> AppLang.t("📡 خواندن جدای صدا ممکن نشد: ", "📡 Separate audio reading failed: ") + (failure ?: "")
            State.RUNNING -> {
                val delay = currentDelaySec()?.toInt()
                val sb = StringBuilder()
                sb.append(AppLang.t("📡 پلیر ", "📡 Player is ")).append(delay ?: "?")
                    .append(AppLang.t(" ثانیه عقب‌تر از پخش زنده است؛ صدا با FFmpeg جدا خوانده می‌شود", " s behind live; audio is read by a separate FFmpeg"))
                windowText()?.let { sb.append(AppLang.t(" (پنجرهٔ کانال ", " (channel window ")).append(it).append(AppLang.t(" ثانیه).", " s).")) }
                if (r != null) {
                    if (r.streaming) {
                        val lead = r.decodedUntilSec - position()
                        sb.append('\n').append(AppLang.t("پیش‌پردازش: ", "Look-ahead: ")).append(lead.toInt().coerceAtLeast(0))
                            .append(AppLang.t(" ثانیه جلوتر از پخش.", " s ahead of playback."))
                    } else {
                        sb.append('\n').append(AppLang.t("در حال اتصال به کانال برای خواندن صدا…", "Connecting to the channel to read its audio…"))
                    }
                    if (r.restarts > 0) sb.append(' ').append(AppLang.t("(بازشروع‌ها: ", "(restarts: ")).append(r.restarts).append(')')
                    r.error?.takeIf { r.active }?.let { sb.append('\n').append("⚠ ").append(it) }
                }
                if (LiveTranslateSettings.liveEdgeAutoSync(app)) {
                    sb.append('\n')
                    if (locked) {
                        sb.append(AppLang.t("هم‌ترازی خودکار: ", "Auto sync: ")).append(String.format(java.util.Locale.US, "%+.1f", clock.autoDriftSec))
                            .append(AppLang.t(" ثانیه", " s"))
                    } else if (solveFailures >= 3) {
                        sb.append(AppLang.t("هم‌ترازی خودکار هنوز مطمئن نیست (صدا کم یا یکنواخت)؛ در صورت نیاز دستی تنظیم کنید.", "Auto sync isn't sure yet (quiet or monotonous audio); adjust manually if needed."))
                    } else {
                        sb.append(AppLang.t("هم‌ترازی خودکار در حال اندازه‌گیری…", "Auto sync is measuring…"))
                    }
                }
                sb.toString()
            }
        }
    }
}
