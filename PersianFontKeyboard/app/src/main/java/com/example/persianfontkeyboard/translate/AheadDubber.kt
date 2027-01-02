package com.example.persianfontkeyboard.translate

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.os.Build
import com.example.persianfontkeyboard.dictionary.AudioHelper
import com.example.persianfontkeyboard.dictionary.SpeechSettings
import java.io.File
import java.security.MessageDigest
import java.util.ArrayDeque
import kotlin.math.abs

/**
 * دوبلهٔ «زمان‌بندی‌شده» با تولید صدای جلوتر از پخش (نسخهٔ گوینده‌آگاه و همگام‌تر):
 *
 *  ۱) جمله‌های مترجم‌شده با «موتور گفتار» پیشاپیش به فایل صوتی تبدیل می‌شوند؛ هر جمله می‌تواند
 *     صدا ([Item.voice]) و افکت ([Item.fxId]) اختصاصی گویندهٔ خودش را داشته باشد (مرد/زن/کاراکتر)؛
 *  ۲) سکوت ابتدا و انتهای هر صدا اندازه گرفته می‌شود و پخش از اولین هجای واقعی شروع می‌شود؛
 *     پس شروع صدا دقیقاً روی شروع گفتار اصلی می‌نشیند (نه با تأخیر سکوت ابتدایی موتور)؛
 *  ۳) اگر صدا از بازه بلندتر باشد: ابتدا یک‌بار با سرعت خواندنِ بیشترِ خود موتور دوباره ساخته می‌شود؛
 *     باقی‌مانده با تند کردن پخش (تا ۱٫۲۵×) جا می‌شود؛ کوتاه‌تر باشد سکوت می‌ماند؛
 *  ۴) صدای اصلی فیلم فقط در بازهٔ خواندن هر جمله به دلخواه کاربر بی‌صدا یا کم‌صدا می‌شود؛
 *  ۵) اگر صدای جمله‌ای به موقع آماده نشد، رها می‌شود و صدای اصلی می‌ماند.
 *
 * همهٔ توابع روی نخ اصلی صدا زده می‌شوند.
 */
class AheadDubber(
    ctx: Context,
    /** تنظیم بلندی صدای فیلم (۰ تا ۱). */
    private val setMovieVolume: (Float) -> Unit,
    /** بلندی صدای فیلم در بازهٔ جملهٔ دوبله. */
    private val originalLevel: () -> Float,
    /** آیا صدای دوبله برای جاشدن در بازه تندتر شود؟ */
    private val fitEnabled: () -> Boolean,
    /** سرعت پخش فیلم. */
    private val movieSpeed: () -> Float,
    /** مدت ساخت هر جمله (ثانیه). */
    private val onSynthLatency: (Double) -> Unit,
    /** حداکثر فایل‌های صدای دوبلهٔ نگه‌داری‌شده در کش (دوبلهٔ پیشرفته بیشتر). */
    private val cacheLimit: () -> Int = { 300 }
) {

    class Item(
        val key: String,
        val start: Double,
        val end: Double,
        val text: String,
        /** صدای اختصاصی گوینده (با پیشوند موتور)؛ خالی = صدای تنظیمات. */
        val voice: String = "",
        /** افکت اختصاصی گوینده؛ null = افکت عمومی. */
        val fxId: String? = null
    )

    private class Ready(val file: File, val durSec: Double, val leadSec: Double, val tailSec: Double) {
        val speechSec: Double get() = (durSec - leadSec - tailSec).coerceAtLeast(0.2)
    }

    companion object {
        private const val MAX_QUEUE = 10
        private const val EARLY_SEC = 0.12
        private const val LATE_SEC = 1.0
        private const val MAX_EXTRA_SLOT_SEC = 4.0
    }

    private val app = ctx.applicationContext
    private val dir = File(app.cacheDir, "live_dub").apply { mkdirs() }
    private var synth: AudioHelper? = null

    private val ready = HashMap<String, Ready>()
    private val failed = HashSet<String>()
    private val played = HashSet<String>()
    private val queue = ArrayDeque<Item>()
    private val queuedKeys = HashSet<String>()
    private val slots = HashMap<String, Double>()
    private val refit = HashMap<String, Float>()
    private var synthBusy = false
    private var lang = "fa"
    private var lastPos = 0.0
    private var generation = 0

    private var player: MediaPlayer? = null
    private var pausedByUs = false
    private var token = 0

    init {
        trimCache()
    }

    val readyCount: Int get() = ready.size

    fun isReady(key: String): Boolean = ready.containsKey(key)
    fun isFailed(key: String): Boolean = failed.contains(key)

    fun update(posSec: Double, moviePlaying: Boolean, items: List<Item>, targetLang: String) {
        lang = targetLang
        lastPos = posSec

        for (item in items) slots[item.key] = slotFor(item, items)

        for (item in items) {
            if (queue.size >= MAX_QUEUE) break
            if (item.start < posSec - 1.0) continue
            if (ready.containsKey(item.key) || failed.contains(item.key) || queuedKeys.contains(item.key)) continue
            queue.addLast(item)
            queuedKeys.add(item.key)
        }
        pump()

        var due: Item? = null
        for (item in items) {
            if (played.contains(item.key)) continue
            if (posSec >= item.start - EARLY_SEC && posSec <= item.start + LATE_SEC) due = item
        }
        if (moviePlaying) {
            for (item in items) if (!played.contains(item.key) && posSec > item.start + LATE_SEC) played.add(item.key)
        }
        if (moviePlaying && due != null) {
            val r = ready[due.key]
            if (r != null) play(due, r, slots[due.key] ?: slotFor(due, items))
        }

        val p = player
        if (p != null) {
            try {
                if (!moviePlaying && p.isPlaying) {
                    p.pause()
                    pausedByUs = true
                } else if (moviePlaying && pausedByUs) {
                    p.start()
                    pausedByUs = false
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun slotFor(due: Item, items: List<Item>): Double {
        val own = (due.end - due.start).coerceAtLeast(0.8)
        val next = items.firstOrNull { it.start > due.start + 0.2 }
        val gap = if (next != null) next.start - due.start - 0.1 else own + MAX_EXTRA_SLOT_SEC
        return maxOf(own, minOf(gap, own + MAX_EXTRA_SLOT_SEC))
    }

    fun onSeek() {
        stopPlayer(restoreVolume = true)
        queue.clear()
        queuedKeys.clear()
        played.clear()
        // خطی که به‌خاطر قطع لحظه‌ای اینترنت ساخته نشده، با پرش دوباره امتحان می‌شود
        failed.clear()
    }

    fun reset() {
        generation++
        stopPlayer(restoreVolume = true)
        queue.clear()
        queuedKeys.clear()
        played.clear()
        ready.clear()
        failed.clear()
        slots.clear()
        refit.clear()
        synthBusy = false
    }

    fun invalidate() = reset()

    fun stop() {
        stopPlayer(restoreVolume = true)
        queue.clear()
        queuedKeys.clear()
    }

    fun release() {
        reset()
        try {
            synth?.release()
        } catch (_: Exception) {
        }
        synth = null
    }

    // ─────────── ساخت صدا ───────────

    private fun plan(item: Item): SpeechSettings.Plan {
        val mul = refit[item.key]
        val rate = if (mul != null) SpeechSettings.rate(app) * mul else 0f
        return SpeechSettings.Plan(item.text, lang, lang == "fa", item.voice, item.fxId, rate)
    }

    private fun fileFor(item: Item): File {
        val p = plan(item)
        val sig = "${item.text}|$lang|${SpeechSettings.neuralId(app, p)}|${SpeechSettings.rate(app)}|${SpeechSettings.pitch(app)}|" +
            "${SpeechSettings.voiceFarsi(app)}|${SpeechSettings.voiceLatin(app)}|${SpeechSettings.engine(app)}|" +
            "${item.voice}|${item.fxId}|${refit[item.key]}"
        return File(dir, sha1(sig) + ".wav")
    }

    private fun pump() {
        if (synthBusy) return
        var item: Item? = null
        while (true) {
            val next = queue.pollFirst() ?: break
            queuedKeys.remove(next.key)
            if (next.start < lastPos - 2.0) continue
            item = next
            break
        }
        val cur = item ?: return
        synthBusy = true
        val gen = generation
        val t0 = System.currentTimeMillis()
        val out = fileFor(cur)
        if (out.exists() && out.length() > 44) {
            finishSynth(cur, out, t0, gen, cached = true)
            return
        }
        val helper = synth ?: AudioHelper(app).also { synth = it }
        val tmp = File(dir, out.nameWithoutExtension + "." + System.nanoTime() + ".part.wav")
        helper.synthesizeToFile(plan(cur), tmp, false) { ok, _ ->
            if (gen != generation) {
                tmp.delete()
                return@synthesizeToFile
            }
            if (ok && tmp.exists() && tmp.length() > 44 && tmp.renameTo(out)) {
                finishSynth(cur, out, t0, gen, cached = false)
            } else {
                tmp.delete()
                failed.add(cur.key)
                synthBusy = false
                pump()
            }
        }
    }

    private fun finishSynth(item: Item, file: File, t0: Long, gen: Int, cached: Boolean) {
        if (gen != generation) return
        file.setLastModified(System.currentTimeMillis())
        val dur = durationOf(file)
        val trim = if (dur > 0.0) CastWav.trim(file) else null
        val lead = trim?.lead ?: 0.0
        val tail = trim?.tail ?: 0.0
        val speech = (dur - lead - tail).coerceAtLeast(0.1)
        val slot = slots[item.key] ?: (item.end - item.start).coerceAtLeast(0.8)
        // بلندتر از بازه؟ یک‌بار با سرعت خواندنِ بیشتر دوباره بساز (کیفیت بهتر از تند کردن صدای آماده)
        if (dur > 0.0 && fitEnabled() && !refit.containsKey(item.key) && speech > 1.0 && speech > slot * 1.3) {
            refit[item.key] = (speech / (slot * 1.1)).toFloat().coerceIn(1.15f, 1.8f)
            synthBusy = false
            queue.addFirst(item)
            queuedKeys.add(item.key)
            pump()
            return
        }
        if (dur > 0.0) ready[item.key] = Ready(file, dur, lead, tail) else failed.add(item.key)
        if (!cached) onSynthLatency((System.currentTimeMillis() - t0) / 1000.0)
        synthBusy = false
        pump()
    }

    private fun durationOf(f: File): Double {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(f.absolutePath)
            (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) / 1000.0
        } catch (_: Exception) {
            0.0
        } finally {
            try {
                r.release()
            } catch (_: Exception) {
            }
        }
    }

    // ─────────── پخش ───────────

    private fun play(item: Item, r: Ready, slot: Double) {
        stopPlayer(restoreVolume = false)
        played.add(item.key)
        val mine = ++token
        try {
            val mp = MediaPlayer()
            player = mp
            pausedByUs = false
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .build()
            )
            mp.setDataSource(r.file.absolutePath)
            fun begin(p: MediaPlayer) {
                if (mine != token) return
                val fit = if (fitEnabled()) LookAheadMath.dubFitSpeed(r.speechSec, slot) else 1.0
                val speed = (fit * movieSpeed()).coerceIn(0.5, 2.5).toFloat()
                if (Build.VERSION.SDK_INT >= 23 && abs(speed - 1f) > 0.02f) {
                    try {
                        p.playbackParams = p.playbackParams.setSpeed(speed)
                    } catch (_: Exception) {
                    }
                }
                try {
                    p.start()
                } catch (_: Exception) {
                }
            }
            mp.setOnPreparedListener { p ->
                if (mine != token) return@setOnPreparedListener
                // شروع از اولین هجای واقعی صدا (نه از سکوت ابتدایی موتور) → همگام با آغاز گفتار اصلی
                val leadMs = (r.leadSec * 1000).toLong()
                if (leadMs > 30L) {
                    p.setOnSeekCompleteListener { sp -> begin(sp) }
                    try {
                        if (Build.VERSION.SDK_INT >= 26) p.seekTo(leadMs, MediaPlayer.SEEK_CLOSEST) else p.seekTo(leadMs.toInt())
                    } catch (_: Exception) {
                        begin(p)
                    }
                } else begin(p)
            }
            mp.setOnCompletionListener {
                if (mine == token) stopPlayer(restoreVolume = true)
            }
            mp.setOnErrorListener { _, _, _ ->
                if (mine == token) stopPlayer(restoreVolume = true)
                true
            }
            setMovieVolume(originalLevel())
            mp.prepareAsync()
        } catch (_: Exception) {
            stopPlayer(restoreVolume = true)
        }
    }

    private fun stopPlayer(restoreVolume: Boolean) {
        token++
        val p = player
        player = null
        pausedByUs = false
        if (p != null) {
            try {
                p.release()
            } catch (_: Exception) {
            }
        }
        if (restoreVolume) setMovieVolume(1f)
    }

    // ─────────── کش ───────────

    private fun trimCache() {
        try {
            val now = System.currentTimeMillis()
            val all = dir.listFiles() ?: return
            for (f in all) if (f.name.contains(".part.") && now - f.lastModified() > 10 * 60_000L) f.delete()
            val rest = (dir.listFiles() ?: return).filter { it.isFile }.sortedByDescending { it.lastModified() }
            val limit = cacheLimit().coerceAtLeast(300)
            if (rest.size > limit) rest.drop(limit).forEach { it.delete() }
        } catch (_: Exception) {
        }
    }

    private fun sha1(s: String): String =
        MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
