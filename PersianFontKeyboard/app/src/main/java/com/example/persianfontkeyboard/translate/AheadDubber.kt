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
 * دوبلهٔ «زمان‌بندی‌شده» با تولید صدای جلوتر از پخش:
 *
 *  ۱) جمله‌های مترجم‌شدهٔ نزدیک به موقعیت پخش با «موتور گفتار» برنامه (همان صدا، سرعت و موتور عصبی/گوشی)
 *     پیشاپیش به فایل صوتی تبدیل و در کش ذخیره می‌شوند (بنابراین تأخیر شبکه/موتور روی پخش اثر نمی‌گذارد)؛
 *  ۲) هر جمله درست سر زمان شروع گفتار اصلیِ خودش پخش می‌شود. اگر صدای دوبله از بازهٔ گفتار بلندتر
 *     باشد، با تندتر خواندن (تا ۱٫۲۵×) جا می‌شود؛ اگر بعد از آن مکثِ بین دو جمله است،
 *     بازهٔ جاشدن از همان مکث هم استفاده می‌کند (نه روی جملهٔ بعدی می‌افتد). اگر کوتاه‌تر باشد،
 *     سکوت می‌ماند؛ کشیده نمی‌شود؛
 *  ۳) صدای اصلی فیلم فقط در بازهٔ خواندن هر جمله به دلخواه کاربر بی‌صدا یا کم‌صدا می‌شود؛
 *     موسیقی و افکت‌های بین جمله‌ها دست‌نخورده می‌ماند؛
 *  ۴) اگر صدای جمله‌ای به موقع آماده نشد، آن جمله رها می‌شود و صدای اصلی باقی می‌ماند (نه سکوت؛ نه دیرکرد).
 *
 * توجه: این «همگام‌سازی با زمان‌بندی فیلم» است؛ همگام‌سازی با حرکت لب نیاز به پردازش تصویر دارد.
 *
 * همهٔ توابع روی نخ اصلی صدا زده می‌شوند.
 */
class AheadDubber(
    ctx: Context,
    /** تنظیم بلندی صدای فیلم (۰ تا ۱). */
    private val setMovieVolume: (Float) -> Unit,
    /** بلندی صدای فیلم در بازهٔ جملهٔ دوبله (با توجه به انتخاب کاربر). */
    private val originalLevel: () -> Float,
    /** آیا صدای دوبله برای جاشدن در بازه تندتر شود؟ */
    private val fitEnabled: () -> Boolean,
    /** سرعت پخش فیلم (دوبله هم‌نسبت با آن تند/کند می‌شود). */
    private val movieSpeed: () -> Float,
    /** مدت ساخت هر جمله (ثانیه)؛ برای محاسبهٔ فاصلهٔ پیش‌پردازش. */
    private val onSynthLatency: (Double) -> Unit
) {

    class Item(val key: String, val start: Double, val end: Double, val text: String)

    private class Ready(val file: File, val durSec: Double)

    companion object {
        private const val MAX_QUEUE = 10
        private const val EARLY_SEC = 0.12
        private const val LATE_SEC = 1.0
        /** حداکثر چه مدت از مکثِ بعد از جمله هم برای جاشدن استفاده شود. */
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

    /** چند جمله آمادهٔ پخش است (برای نمایش وضعیت). */
    val readyCount: Int get() = ready.size

    fun isReady(key: String): Boolean = ready.containsKey(key)
    fun isFailed(key: String): Boolean = failed.contains(key)

    /**
     * هر ضربه (۲۰۰ میلی‌ثانیه) از کنترلر صدا زده می‌شود.
     * [items] = جمله‌های مترجم‌شدهٔ نزدیک به جلوی موقعیت فیلم (مرتب بر پایهٔ شروع).
     * [moviePlaying] = آیا فیلم همین الان پخش می‌شود (در مکث/بافر اولیه، فقط پیش‌ساخت انجام می‌شود).
     */
    fun update(posSec: Double, moviePlaying: Boolean, items: List<Item>, targetLang: String) {
        lang = targetLang
        lastPos = posSec

        // پیش‌ساخت
        for (item in items) {
            if (queue.size >= MAX_QUEUE) break
            if (item.start < posSec - 1.0) continue
            if (ready.containsKey(item.key) || failed.contains(item.key) || queuedKeys.contains(item.key)) continue
            queue.addLast(item)
            queuedKeys.add(item.key)
        }
        pump()

        // جمله‌ای که الان نوبتش است
        var due: Item? = null
        for (item in items) {
            if (played.contains(item.key)) continue
            if (posSec >= item.start - EARLY_SEC && posSec <= item.start + LATE_SEC) due = item
        }
        // پنجره‌شان گذشته و پخش نشده (آماده نبوده): رها می‌شود، صدای اصلی می‌ماند
        if (moviePlaying) {
            for (item in items) if (!played.contains(item.key) && posSec > item.start + LATE_SEC) played.add(item.key)
        }
        if (moviePlaying && due != null) {
            val r = ready[due.key]
            if (r != null) play(due, r, slotFor(due, items))
        }

        // مکث/ادامهٔ هم‌زمان با فیلم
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

    /**
     * بازهٔ دردسترس برای جمله: خودِ بازهٔ گفتار اصلی، و اگر بعد از آن مکثی تا جملهٔ بعدی هست،
     * همان مکث (تا [MAX_EXTRA_SLOT_SEC]) هم. به این ترتیب جمله‌های بلندترِ دوبله بدون رویهم‌افتادن
     * و بدون تند شدن بی‌مورد جا می‌شوند.
     */
    private fun slotFor(due: Item, items: List<Item>): Double {
        val own = (due.end - due.start).coerceAtLeast(0.8)
        val next = items.firstOrNull { it.start > due.start + 0.2 }
        val gap = if (next != null) next.start - due.start - 0.1 else own + MAX_EXTRA_SLOT_SEC
        return maxOf(own, minOf(gap, own + MAX_EXTRA_SLOT_SEC))
    }

    /** کاربر پرش کرد: همه‌چیز از نوبت‌بندی قدیمی پاک می‌شود؛ صداهای آماده‌شده می‌مانند. */
    fun onSeek() {
        stopPlayer(restoreVolume = true)
        queue.clear()
        queuedKeys.clear()
        played.clear()
    }

    /** فیلم/زیرنویس عوض شد: کلیدهای قدیم معنی ندارند. فایل‌های صوتی در کش دیسک می‌مانند. */
    fun reset() {
        generation++
        stopPlayer(restoreVolume = true)
        queue.clear()
        queuedKeys.clear()
        played.clear()
        ready.clear()
        failed.clear()
        synthBusy = false
    }

    /** تنظیمات صدا/موتور عوض شد: صداهای آماده باید دوباره ساخته شوند. */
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

    private fun plan(item: Item) = SpeechSettings.Plan(item.text, lang, lang == "fa")

    private fun fileFor(item: Item): File {
        val p = plan(item)
        val sig = "${item.text}|$lang|${SpeechSettings.neuralId(app, p)}|${SpeechSettings.rate(app)}|${SpeechSettings.pitch(app)}|" +
            "${SpeechSettings.voiceFarsi(app)}|${SpeechSettings.voiceLatin(app)}|${SpeechSettings.engine(app)}"
        return File(dir, sha1(sig) + ".wav")
    }

    private fun pump() {
        if (synthBusy) return
        var item: Item? = null
        while (true) {
            val next = queue.pollFirst() ?: break
            queuedKeys.remove(next.key)
            if (next.start < lastPos - 2.0) continue   // دیگر لازم نیست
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
        if (dur > 0.0) ready[item.key] = Ready(file, dur) else failed.add(item.key)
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
            mp.setOnPreparedListener { p ->
                if (mine != token) return@setOnPreparedListener
                val fit = if (fitEnabled()) LookAheadMath.dubFitSpeed(r.durSec, slot) else 1.0
                val speed = (fit * movieSpeed()).coerceIn(0.5, 2.5).toFloat()
                if (Build.VERSION.SDK_INT >= 23 && abs(speed - 1f) > 0.02f) {
                    try {
                        p.playbackParams = p.playbackParams.setSpeed(speed)
                    } catch (_: Exception) {
                    }
                }
                p.start()
            }
            mp.setOnCompletionListener {
                if (mine == token) stopPlayer(restoreVolume = true)
            }
            mp.setOnErrorListener { _, _, _ ->
                if (mine == token) stopPlayer(restoreVolume = true)
                true
            }
            // صدای اصلی فیلم همان لحظه کم/قطع می‌شود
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
            if (rest.size > 300) rest.drop(300).forEach { it.delete() }
        } catch (_: Exception) {
        }
    }

    private fun sha1(s: String): String =
        MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
