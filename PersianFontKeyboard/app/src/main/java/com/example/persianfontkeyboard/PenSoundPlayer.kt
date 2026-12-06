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
 *  - پیش‌شنیدن هنگام انتخاب قلم: [playOnce]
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
        val master: Float
    ) {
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
                        if (sound.rate != 1f) {
                            try { player.playbackParams = PlaybackParams().setSpeed(sound.rate) } catch (_: Throwable) {}
                        }
                    } catch (_: Throwable) {
                        release(); return@setOnPreparedListener
                    }
                    if (stopWanted) beginFade(stopFadeMs)
                }
                p.setOnCompletionListener { release() }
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
            val p = mp
            mp = null
            try { p?.setOnPreparedListener(null); p?.setOnCompletionListener(null); p?.setOnErrorListener(null) } catch (_: Throwable) {}
            try { if (prepared) p?.stop() } catch (_: Throwable) {}
            try { p?.release() } catch (_: Throwable) {}
            onDone?.invoke(this)
        }
    }

    private val active = ArrayList<Voice>()
    private val strokeVoices = HashMap<Int, Voice>()
    private val timelineVoices = ArrayList<Voice>()
    private val timelineTasks = ArrayList<Runnable>()

    private fun makeVoice(ctx: Context, penId: String, forceLoop: Boolean? = null): Voice? {
        val app = ctx.applicationContext
        val settings = PenSoundStore.settings(app)
        if (!settings.enabled) return null
        val s = PenSoundStore.resolve(app, penId) ?: return null
        val f = PenSoundStore.file(app, s)
        if (!f.exists()) return null
        var guard = 0
        while (active.size >= MAX_VOICES && guard++ < MAX_VOICES) active.firstOrNull()?.release()
        val v = Voice(s, f, forceLoop ?: (s.mode == PenSoundMode.LOOP), settings.volume)
        v.onDone = { d ->
            active.remove(d)
            timelineVoices.remove(d)
            strokeVoices.entries.removeAll { it.value === d }
        }
        active.add(v)
        return v
    }

    // ------------------------------------------------------------ هنگام کشیدن روی بوم

    /** شروع ضربه. [key] شناسهٔ انگشت است تا چند انگشت هم‌زمان هر کدام صدای خودشان را داشته باشند. */
    fun startStroke(ctx: Context, key: Int, penId: String) = onMain {
        strokeVoices.remove(key)?.stop(60)
        val v = makeVoice(ctx, penId) ?: return@onMain
        if (v.sound.mode != PenSoundMode.ONCE) strokeVoices[key] = v
        v.start()
    }

    /** سرعت کشیدن بر حسب dp بر ثانیه؛ فقط برای صدای دارای «بلندی وابسته به سرعت». */
    fun updateStroke(key: Int, speedDpPerSec: Float) = onMain {
        val v = strokeVoices[key] ?: return@onMain
        if (!v.sound.speedReactive) return@onMain
        v.setLevel(0.2f + 0.8f * (speedDpPerSec / SPEED_FULL_DP_PER_SEC).coerceIn(0f, 1f))
    }

    fun endStroke(key: Int) = onMain {
        val v = strokeVoices.remove(key) ?: return@onMain
        v.stop(v.sound.fadeOutMs)
    }

    fun endAllStrokes() = onMain {
        for (v in strokeVoices.values.toList()) v.stop(v.sound.fadeOutMs)
        strokeVoices.clear()
    }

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
        val v = makeVoice(ctx, penId) ?: return@onMain
        v.start()
        if (v.sound.mode != PenSoundMode.ONCE) {
            main.postDelayed({ v.stop(v.sound.fadeOutMs) }, durationMs.coerceAtLeast(150L))
        }
    }

    /** متن با قلم که در ویرایشگر اصلی درج یا از طراحی آزاد به آن فرستاده شد. */
    fun playForBlock(ctx: Context, obj: FreeDesignTextObject) {
        val b = obj.brush ?: return
        if (!PenSoundStore.settings(ctx).inEditor) return
        val dur = if (BrushTextRenderer.isAnimatedPen(b.penId)) 3000L else 1500L
        playForDuration(ctx, b.penId, dur)
    }

    /** طراحی (ضربه‌های قلم‌ها) که به ویرایشگر اصلی فرستاده شد. */
    fun playDesignBlock(ctx: Context, events: List<PenSoundEvent>) {
        if (!PenSoundStore.settings(ctx).inEditor) return
        playTimeline(ctx, events, 1f)
    }

    // ------------------------------------------------------------ خط زمانی (پخش طراحی)

    fun playTimeline(ctx: Context, events: List<PenSoundEvent>, speed: Float = 1f) = onMain {
        stopTimelineInternal()
        val app = ctx.applicationContext
        if (!PenSoundStore.settings(app).enabled) return@onMain
        val sp = speed.coerceIn(0.1f, 8f)
        for (e in events.sortedBy { it.startMs }.take(400)) {
            if (!PenSoundStore.isActive(app, e.penId)) continue
            val begin = Runnable {
                val v = makeVoice(app, e.penId) ?: return@Runnable
                timelineVoices.add(v)
                v.start()
                if (v.sound.mode != PenSoundMode.ONCE) {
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

    /** همه‌چیز را قطع می‌کند (مثلاً هنگام رفتن صفحه به پس‌زمینه). */
    fun stopAll() = onMain {
        stopTimelineInternal()
        strokeVoices.clear()
        for (v in active.toList()) v.stop(60)
    }
}
