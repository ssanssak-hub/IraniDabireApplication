package com.example.persianfontkeyboard

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.io.File

/**
 * موتور پخش صدای قلم‌ها. همهٔ توابع از هر نخی صدا زده می‌شوند و روی نخ اصلی اجرا می‌شوند.
 *
 * کاربردها:
 *  - هنگام کشیدن روی بوم: [startStroke] / [updateStroke] / [endStroke]
 *  - پخش دوبارهٔ طراحی روی بوم: [playTimeline]
 *  - درج متن/طراحی با قلم در ویرایشگر اصلی: [playForBlock] / [playDesignBlock]
 *  - پیش‌شنیدن هنگام انتخاب قلم: [playOnce]، و با نگه‌داشتن انگشت روی قلم در نوار قلم‌ها: [startPreview] / [endPreview]
 *
 * هر صدا می‌تواند علاوه بر صدای اصلی، یک صدای «شروع ضربه» و یک صدای «پایان ضربه» داشته باشد، و چند نمونهٔ اضافه
 * (هر ضربه یکی را تصادفی یا به‌ترتیب برمی‌دارد، با تغییر کوچک زیر و بمی).
 */
object PenSoundPlayer {

    private val main = Handler(Looper.getMainLooper())
    private const val MAX_VOICES = 8
    private const val SPEED_FULL_DP_PER_SEC = 1200f

    private inline fun onMain(crossinline block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post { block() }
    }

    /** یک نمونهٔ در حال پخش (یک MediaPlayer). */
    private class Voice(
        val sound: PenSound,
        val file: File,
        val loop: Boolean,
        val master: Float,
        /** تعداد دفعات پخش (۰ = بی‌اهمیت/طبق loop). */
        plays: Int = 0,
        /** حداکثر مدت پخش به میلی‌ثانیه (۰ = نامحدود). */
        val maxMs: Long = 0L,
        val ambient: Boolean = false,
        /** ضریب تصادفی زیر و بمی برای همین بار پخش (۱ = بدون تغییر). */
        val pitch: Float = 1f
    ) {
        private var playsLeft = plays
        private var maxTask: Runnable? = null
        private var mp: MediaPlayer? = null
        private var prepared = false
        private var stopWanted = false
        private var stopFadeMs = 0
        private var released = false
        private var level = 1f
        private var fade = 1f
        private var fadeTask: Runnable? = null
        var onDone: ((Voice) -> Unit)? = null

        fun start() {
            val p = MediaPlayer()
            mp = p
            try {
                p.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                p.setDataSource(file.absolutePath)
                p.isLooping = loop
                p.setOnPreparedListener { player ->
                    if (released) return@setOnPreparedListener
                    prepared = true
                    if (stopWanted && stopFadeMs <= 20) { release(); return@setOnPreparedListener }
                    applyVolume()
                    try {
                        player.start()
                        if (sound.rate != 1f || pitch != 1f) {
                            try { player.playbackParams = PlaybackParams().setSpeed(sound.rate).setPitch(pitch) } catch (_: Throwable) {}
                        }
                    } catch (_: Throwable) {
                        release(); return@setOnPreparedListener
                    }
                    if (maxMs > 0L) {
                        val t = Runnable { stop(sound.fadeOutMs) }
                        maxTask = t
                        main.postDelayed(t, maxMs)
                    }
                    if (stopWanted) beginFade(stopFadeMs)
                }
                p.setOnCompletionListener { player ->
                    if (playsLeft > 1 && !stopWanted && !released) {
                        playsLeft--
                        try {
                            player.seekTo(0)
                            player.start()
                        } catch (_: Throwable) { release() }
                    } else {
                        release()
                    }
                }
                p.setOnErrorListener { _, _, _ -> release(); true }
                p.prepareAsync()
            } catch (_: Throwable) {
                release()
            }
        }

        fun setLevel(l: Float) {
            level = l
            applyVolume()
        }

        private fun applyVolume() {
            val v = (sound.volume * master * level * fade).coerceIn(0f, 1f)
            try { mp?.setVolume(v, v) } catch (_: Throwable) {}
        }

        /** با محوشدنِ [fadeMs] میلی‌ثانیه‌ای قطع می‌کند. */
        fun stop(fadeMs: Int) {
            if (released) return
            stopWanted = true
            stopFadeMs = fadeMs
            if (prepared) beginFade(fadeMs)
        }

        private fun beginFade(ms: Int) {
            fadeTask?.let { main.removeCallbacks(it) }
            if (ms <= 20) { release(); return }
            val t0 = SystemClock.uptimeMillis()
            val task = object : Runnable {
                override fun run() {
                    if (released) return
                    val f = 1f - (SystemClock.uptimeMillis() - t0).toFloat() / ms
                    if (f <= 0f) { release(); return }
                    fade = f
                    applyVolume()
                    main.postDelayed(this, 20L)
                }
            }
            fadeTask = task
            main.post(task)
        }

        fun release() {
            if (released) return
            released = true
            fadeTask?.let { main.removeCallbacks(it) }
            maxTask?.let { main.removeCallbacks(it) }
            val p = mp
            mp = null
            try { p?.setOnPreparedListener(null); p?.setOnCompletionListener(null); p?.setOnErrorListener(null) } catch (_: Throwable) {}
            try { if (prepared) p?.stop() } catch (_: Throwable) {}
            try { p?.release() } catch (_: Throwable) {}
            onDone?.invoke(this)
        }
    }

    private val active = ArrayList<Voice>()
    /** صداهای زمینه؛ کلید = «شناسهٔ مالک|شناسهٔ صدا». */
    private val ambientVoices = HashMap<String, Voice>()
    @Volatile private var ambientPaused = false
    private val strokeVoices = HashMap<Int, Voice>()
    /** صدای مؤثرِ هر ضربهٔ در حال کشیدن (برای پخش صدای پایان ضربه هنگام برداشتن قلم). */
    private val strokeSounds = HashMap<Int, PenSound>()
    @Volatile private var appCtx: Context? = null
    private val timelineVoices = ArrayList<Voice>()
    private val timelineTasks = ArrayList<Runnable>()

    /** بلندی نسبی (۰ تا ۱) برای سرعت و فشارِ داده‌شده، طبق تنظیم همان صدا. */
    fun levelFor(s: PenSound, speedDpPerSec: Float, pressure: Float): Float {
        var level = 1f
        if (s.speedReactive) level *= 0.2f + 0.8f * (speedDpPerSec / SPEED_FULL_DP_PER_SEC).coerceIn(0f, 1f)
        if (s.pressureReactive) level *= 0.2f + 0.8f * pressure.coerceIn(0f, 1f)
        return level
    }

    /** اگر جای صدای تازه نیست، قدیمی‌ترین صدای غیرِ زمینه را آزاد می‌کند. */
    private fun evictIfFull() {
        var guard = 0
        while (active.size >= MAX_VOICES && guard++ < MAX_VOICES) (active.firstOrNull { !it.ambient } ?: active.firstOrNull())?.release()
    }

    private fun registerVoice(v: Voice): Voice {
        v.onDone = { d ->
            active.remove(d)
            timelineVoices.remove(d)
            strokeVoices.entries.removeAll { it.value === d }
            ambientVoices.entries.removeAll { it.value === d }
        }
        active.add(v)
        return v
    }

    private fun makeVoice(ctx: Context, penId: String, forceLoop: Boolean? = null, ambient: Boolean = false): Voice? {
        val app = ctx.applicationContext
        val settings = PenSoundStore.settings(app)
        if (!settings.enabled) return null
        val s = PenSoundStore.resolve(app, penId) ?: return null
        // اگر نمونه‌های اضافه دارد، این بار یکی از «اصلی + نمونه‌ها» برداشته می‌شود
        val f = PenSoundStore.pickMainFile(app, s)
        if (!f.exists()) return null
        evictIfFull()
        val plays = if (!ambient && s.mode != PenSoundMode.AMBIENT && s.repeatCount > 0) s.repeatCount else 0
        val maxMs = if (!ambient && s.mode != PenSoundMode.AMBIENT && s.playSeconds > 0f) (s.playSeconds * 1000f).toLong() else 0L
        val wantLoop = forceLoop ?: (s.mode == PenSoundMode.LOOP || s.mode == PenSoundMode.AMBIENT)
        // با «تعداد پخش» تکرار دستی انجام می‌شود؛ با «ثانیه» صدا تا پر شدن مدت تکرار می‌شود
        val loop = if (plays > 0) false else (wantLoop || maxMs > 0L)
        return registerVoice(Voice(s, f, loop, settings.volume, plays, maxMs, ambient, PenSoundStore.jitterFactor(s)))
    }

    /** صدای کوتاهِ «شروع/پایان ضربه» را یک بار پخش می‌کند. */
    private fun playCue(app: Context, cue: PenCue): Voice? {
        val settings = PenSoundStore.settings(app)
        if (!settings.enabled) return null
        val f = File(PenSoundStore.dir(app), cue.file)
        if (!f.exists()) return null
        evictIfFull()
        val cs = PenSound(
            penId = "#cue", file = cue.file, label = "", durationMs = cue.durationMs,
            volume = cue.volume, mode = PenSoundMode.ONCE, fadeOutMs = 0
        )
        val v = registerVoice(Voice(cs, f, false, settings.volume))
        v.start()
        return v
    }

    /** خوانش متن (فایل در [TextNarrationStore]) را یک بار پخش می‌کند. */
    private fun playNarration(app: Context, name: String, volume: Float): Voice? {
        val settings = PenSoundStore.settings(app)
        if (!settings.enabled) return null
        val f = TextNarrationStore.file(app, name) ?: return null
        evictIfFull()
        val ns = PenSound(
            penId = PenSoundStore.NARRATION_ID, file = name, label = "", durationMs = 0L,
            volume = volume.coerceIn(0f, 1f), mode = PenSoundMode.ONCE, fadeOutMs = 0
        )
        val v = registerVoice(Voice(ns, f, false, settings.volume))
        v.start()
        return v
    }

    // ------------------------------------------------------------ هنگام کشیدن روی بوم

    /** شروع ضربه. [key] شناسهٔ انگشت است تا چند انگشت هم‌زمان هر کدام صدای خودشان را داشته باشند. */
    fun startStroke(ctx: Context, key: Int, penId: String) = onMain {
        strokeVoices.remove(key)?.stop(60)
        strokeSounds.remove(key)
        val app = ctx.applicationContext
        appCtx = app
        val s = PenSoundStore.resolve(app, penId) ?: return@onMain
        strokeSounds[key] = s
        // صدای «گذاشتن قلم» (مثلاً یک تق ملایم) پیش از صدای اصلی
        s.startCue?.let { playCue(app, it) }
        if (s.mode == PenSoundMode.AMBIENT) return@onMain   // صدای زمینه را syncAmbient اداره می‌کند
        val v = makeVoice(ctx, penId) ?: return@onMain
        strokeVoices[key] = v
        v.start()
    }

    /**
     * سرعت کشیدن (dp بر ثانیه) و فشار قلم (۰ تا ۱)؛ فقط برای صدایی که «بلندی وابسته به سرعت/فشار» دارد اثر می‌گذارد.
     */
    fun updateStroke(key: Int, speedDpPerSec: Float, pressure: Float = 1f) = onMain {
        val v = strokeVoices[key] ?: return@onMain
        if (!v.sound.speedReactive && !v.sound.pressureReactive) return@onMain
        v.setLevel(levelFor(v.sound, speedDpPerSec, pressure))
    }

    /** صدای «یک‌بار کامل» و صدایی که کاربر مدت یا تعدادش را تعیین کرده با برداشتن قلم قطع نمی‌شود. */
    private fun stopsAtLift(v: Voice): Boolean = v.sound.mode != PenSoundMode.ONCE && !v.sound.fixedLength

    fun endStroke(key: Int) = onMain {
        val s = strokeSounds.remove(key)
        val v = strokeVoices.remove(key)
        if (v != null && stopsAtLift(v)) v.stop(v.sound.fadeOutMs)
        // صدای «برداشتن قلم» (مثلاً یک تیک کوتاه)
        val ec = s?.endCue
        val app = appCtx
        if (ec != null && app != null) playCue(app, ec)
    }

    fun endAllStrokes() = onMain {
        for (v in strokeVoices.values.toList()) if (stopsAtLift(v)) v.stop(v.sound.fadeOutMs)
        strokeVoices.clear()
        strokeSounds.clear()
    }

    // ------------------------------------------------------------ پیش‌شنیدن با نگه‌داشتن روی قلم

    /** کلید ویژهٔ پیش‌شنیدن؛ از کلید انگشت‌ها (عدد نامنفی) جداست. */
    private const val PREVIEW_KEY = -7001

    /**
     * پیش‌شنیدن مثل یک ضربهٔ واقعی: صدای شروع، صدای اصلی (تا وقتی انگشت روی قلم است) و با برداشتن انگشت
     * ([endPreview]) صدای پایان. صدای «زمینه» هم یک بار پخش می‌شود تا کاربر بداند قلم چه صدایی دارد.
     */
    fun startPreview(ctx: Context, penId: String) = onMain {
        val app = ctx.applicationContext
        appCtx = app
        strokeVoices.remove(PREVIEW_KEY)?.stop(60)
        strokeSounds.remove(PREVIEW_KEY)
        val s = PenSoundStore.resolve(app, penId) ?: return@onMain
        strokeSounds[PREVIEW_KEY] = s
        s.startCue?.let { playCue(app, it) }
        val v = makeVoice(app, penId, if (s.mode == PenSoundMode.AMBIENT) false else null) ?: return@onMain
        strokeVoices[PREVIEW_KEY] = v
        v.start()
    }

    fun endPreview() = endStroke(PREVIEW_KEY)

    // ------------------------------------------------------------ پخش یک‌باره و مدت‌دار

    /** پیش‌شنیدن (مثلاً هنگام انتخاب قلم). بیشتر از [maxMs] طول نمی‌کشد. */
    fun playOnce(ctx: Context, penId: String, maxMs: Long = 2500L) = onMain {
        val v = makeVoice(ctx, penId, forceLoop = false) ?: return@onMain
        v.start()
        if (maxMs > 0L && v.sound.durationMs > maxMs) {
            main.postDelayed({ v.stop(v.sound.fadeOutMs) }, maxMs)
        }
    }

    /** صدای قلم را به‌اندازهٔ [durationMs] (با توجه به حالت پخش) می‌گذارد. */
    fun playForDuration(ctx: Context, penId: String, durationMs: Long) = onMain {
        val s = PenSoundStore.resolve(ctx.applicationContext, penId) ?: return@onMain
        if (s.mode == PenSoundMode.AMBIENT) return@onMain   // صدای زمینه جداگانه اداره می‌شود
        val v = makeVoice(ctx, penId) ?: return@onMain
        v.start()
        if (stopsAtLift(v)) {
            main.postDelayed({ v.stop(v.sound.fadeOutMs) }, durationMs.coerceAtLeast(150L))
        }
    }

    /** متن با قلم که در ویرایشگر اصلی درج یا از طراحی آزاد به آن فرستاده شد. */
    fun playForBlock(ctx: Context, obj: FreeDesignTextObject) {
        if (!PenSoundStore.settings(ctx).inEditor) return
        obj.narration?.let { n ->
            playTimeline(ctx, listOf(PenSoundEvent(PenSoundStore.NARRATION_ID, 0L, n.durationMs, narration = n.file, volume = n.volume)), 1f)
        }
        val b = obj.brush ?: return
        val dur = if (BrushTextRenderer.isAnimatedPen(b.penId)) 3000L else 1500L
        playForDuration(ctx, PenSoundStore.idFor(ctx, b), dur)
    }

    /** طراحی (ضربه‌های قلم‌ها) که به ویرایشگر اصلی فرستاده شد. */
    fun playDesignBlock(ctx: Context, events: List<PenSoundEvent>) {
        if (!PenSoundStore.settings(ctx).inEditor) return
        playTimeline(ctx, events, 1f)
    }

    // ------------------------------------------------------------ خط زمانی (پخش طراحی)

    /** یک کار را روی خط زمانی برنامه‌ریزی می‌کند تا با [stopTimeline] لغو شود. */
    private fun postTimeline(delayMs: Long, block: () -> Unit) {
        val r = Runnable { block() }
        timelineTasks.add(r)
        main.postDelayed(r, delayMs.coerceAtLeast(0L))
    }

    fun playTimeline(ctx: Context, events: List<PenSoundEvent>, speed: Float = 1f) = onMain {
        stopTimelineInternal()
        val app = ctx.applicationContext
        if (!PenSoundStore.settings(app).enabled) return@onMain
        val sp = speed.coerceIn(0.1f, 8f)
        for (e in events.sortedBy { it.startMs }.take(400)) {
            // خوانش متن: فایل جدا، هم‌زمان با شروع انیمیشن متن
            val narr = e.narration
            if (narr != null) {
                postTimeline((e.startMs / sp).toLong()) {
                    playNarration(app, narr, e.volume)?.let { timelineVoices.add(it) }
                }
                continue
            }
            val es = PenSoundStore.resolve(app, e.penId) ?: continue
            es.startCue?.let { c ->
                postTimeline((e.startMs / sp).toLong()) { playCue(app, c)?.let { timelineVoices.add(it) } }
            }
            es.endCue?.let { c ->
                postTimeline(((e.startMs + e.durationMs) / sp).toLong()) { playCue(app, c)?.let { timelineVoices.add(it) } }
            }
            if (es.mode == PenSoundMode.AMBIENT) continue
            val begin = Runnable {
                val v = makeVoice(app, e.penId) ?: return@Runnable
                timelineVoices.add(v)
                v.start()
                if (stopsAtLift(v)) {
                    val stopTask = Runnable { v.stop(v.sound.fadeOutMs) }
                    timelineTasks.add(stopTask)
                    main.postDelayed(stopTask, (e.durationMs / sp).toLong().coerceAtLeast(120L))
                }
            }
            timelineTasks.add(begin)
            main.postDelayed(begin, (e.startMs / sp).toLong())
        }
    }

    fun stopTimeline() = onMain { stopTimelineInternal() }

    private fun stopTimelineInternal() {
        for (t in timelineTasks) main.removeCallbacks(t)
        timelineTasks.clear()
        for (v in timelineVoices.toList()) v.stop(80)
        timelineVoices.clear()
    }

    /** همه‌چیز را (به‌جز صدای زمینه) قطع می‌کند؛ مثلاً هنگام رفتن صفحه به پس‌زمینه. */
    fun stopAll() = onMain {
        stopTimelineInternal()
        strokeVoices.clear()
        strokeSounds.clear()
        for (v in active.toList()) if (!v.ambient) v.stop(60)
    }

    // ------------------------------------------------------------ صدای زمینه («تا وقتی قلم هست»)

    /**
     * صدای زمینهٔ قلم‌هایی که همین حالا در طراحی/متن هستند را روشن نگه می‌دارد و برای قلم‌هایی که دیگر نیستند
     * (کاملاً پاک شدند، صدا حذف یا تغییر کرد، یا کاربر قطع کرد) خاموش می‌کند. دوره‌ای صدا بزنید (مثلاً هر ~۷۰۰ میلی‌ثانیه).
     * [owner] صاحب این فهرست است (مثلاً صفحهٔ طراحی یا ویرایشگر) تا دو صفحه صدای هم را قطع نکنند.
     */
    fun syncAmbient(ctx: Context, owner: Int, penIds: Set<String>) = onMain {
        val app = ctx.applicationContext
        val st = PenSoundStore.settings(app)
        // کلید = شناسهٔ ورودیِ صدا (قلم‌هایی که صدای پیش‌فرض را می‌گیرند یک صدا را مشترک دارند، نه چند تکرار روی هم)
        val desired = HashMap<String, PenSound>()
        if (st.enabled && st.ambient && !ambientPaused) {
            for (id in penIds) {
                val s = PenSoundStore.resolve(app, id) ?: continue
                if (s.mode == PenSoundMode.AMBIENT) desired[s.penId] = s
            }
        }
        val prefix = "$owner|"
        for (k in ambientVoices.keys.filter { it.startsWith(prefix) }) {
            val v = ambientVoices[k] ?: continue
            val d = desired[k.removePrefix(prefix)]
            if (d == null || d != v.sound) {
                ambientVoices.remove(k)
                v.stop(if (d == null) v.sound.fadeOutMs else 120)
            }
        }
        for ((entryId, s) in desired) {
            val k = prefix + entryId
            if (ambientVoices.containsKey(k)) continue
            val v = makeVoice(app, s.penId, forceLoop = true, ambient = true) ?: continue
            ambientVoices[k] = v
            v.start()
        }
    }

    fun stopAmbient(owner: Int) = onMain {
        val prefix = "$owner|"
        for (k in ambientVoices.keys.filter { it.startsWith(prefix) }) {
            ambientVoices.remove(k)?.stop(120)
        }
    }

    /** قطع/ادامهٔ موقتِ همهٔ صداهای زمینه (تا بستن برنامه یا ادامهٔ دوباره). */
    fun setAmbientPaused(paused: Boolean) = onMain {
        ambientPaused = paused
        if (paused) {
            for (v in ambientVoices.values.toList()) v.stop(120)
            ambientVoices.clear()
        }
    }

    fun isAmbientPaused(): Boolean = ambientPaused
}
