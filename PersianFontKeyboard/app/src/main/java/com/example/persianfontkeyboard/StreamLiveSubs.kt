package com.example.persianfontkeyboard

import android.content.Context
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import com.example.persianfontkeyboard.translate.LiveTranslateController
import com.example.persianfontkeyboard.translate.LiveTranslateSettings
import java.io.File
import java.util.Locale

/** یک خط زیرنویس زنده (ورودی هستهٔ خالص): زمان‌ها به ثانیه در محور زمانی موتور ترجمهٔ زنده. */
class StreamLiveCueIn(val id: Long, val start: Double, val end: Double, val original: String, val translated: String?)

/**
 * هستهٔ خالص ذخیرهٔ زیرنویس زنده هنگام ضبط (بدون اندروید؛ با TvrLiveSubsTest آزموده می‌شود).
 *
 * زمان خط‌ها در «محور موتور ترجمه» است، ولی فیلم ضبط‌شده با ساعت دیوار شروع می‌شود. پس برای هر نمونه رابطهٔ
 * «ساعت دیوارِ محتوا = اکنون − تأخیر پخش از لبهٔ زنده» با «موقعیت روی محور» سنجیده می‌شود و هر خط در لحظهٔ اولین دیدنش
 * به ساعت دیوار (میلی‌ثانیه) تبدیل و ثابت می‌ماند؛ ترجمهٔ دیررسیده بعداً به همان خط افزوده می‌شود.
 * هنگام خروجی، زمان‌ها نسبت به لحظهٔ شروعِ محتوای فایل ضبط‌شده کم می‌شوند.
 */
class StreamLiveSubsCore {
    private class Stored(val startMs: Long, val endMs: Long, val original: String, var translated: String?)

    private val map = LinkedHashMap<Long, Stored>()

    @Synchronized fun size(): Int = map.size

    @Synchronized fun reset() = map.clear()

    /**
     * [epoch] با هر تعویض کانال/لینک عوض می‌شود (شناسهٔ خط‌ها در هر منبع از نو شروع می‌شود).
     * [liveOffsetMs] تأخیر پخش از لبهٔ زنده؛ منفی = نامعلوم (صفر فرض می‌شود).
     */
    @Synchronized
    fun update(nowMs: Long, liveOffsetMs: Long, timelineSec: Double, epoch: Int, cues: List<StreamLiveCueIn>) {
        val off = if (liveOffsetMs < 0L) 0L else liveOffsetMs
        val base = (nowMs - off).toDouble() - timelineSec * 1000.0
        for (c in cues) {
            val o = c.original.trim()
            if (o.isEmpty()) continue
            val key = (epoch.toLong() shl 32) or (c.id and 0xFFFFFFFFL)
            val st = map[key]
            if (st == null) {
                if (map.size >= MAX_CUES) continue
                val s = (base + c.start * 1000.0).toLong()
                val e = (base + c.end * 1000.0).toLong()
                map[key] = Stored(s, if (e > s) e else s + 1000L, o, c.translated)
            } else if (c.translated != null && st.translated != c.translated) {
                st.translated = c.translated
            }
        }
    }

    /**
     * متن SRT نسبت به [contentStartMs] (ساعت دیوارِ اولین لحظهٔ فایل ضبط‌شده). [display]:
     * ۰ = فقط ترجمه، ۱ = دوزبانه (ترجمه + اصلی)، ۲ = فقط اصلی (همان CaptionMix.SHOW_*).
     * خط‌های پیش از شروع فایل حذف می‌شوند. اگر چیزی نماند، رشتهٔ خالی.
     */
    @Synchronized
    fun toSrt(contentStartMs: Long, display: Int): String {
        val rows = map.values.sortedBy { it.startMs }.mapNotNull { st ->
            val s = st.startMs - contentStartMs
            val e = st.endMs - contentStartMs
            if (e <= 0L) return@mapNotNull null
            val start = if (s < 0L) 0L else s
            val end = if (e > start + 400L) e else start + 400L
            Triple(start, end, textOf(st, display))
        }
        if (rows.isEmpty()) return ""
        val sb = StringBuilder()
        rows.forEachIndexed { i, (s, e, t) ->
            sb.append(i + 1).append('\n').append(stamp(s)).append(" --> ").append(stamp(e)).append('\n').append(t).append("\n\n")
        }
        return sb.toString()
    }

    private fun clean(s: String) = s.replace('\r', ' ').replace('\n', ' ').trim()

    private fun textOf(st: Stored, display: Int): String {
        val o = clean(st.original)
        val tr = clean(st.translated.orEmpty())
        if (display == 2 || tr.isEmpty() || tr == o) return o
        return if (display == 1) tr + "\n" + o else tr
    }

    companion object {
        const val MAX_CUES = 20_000

        fun stamp(ms: Long): String {
            val t = if (ms < 0L) 0L else ms
            return String.format(Locale.US, "%02d:%02d:%02d,%03d", t / 3_600_000L, (t / 60_000L) % 60L, (t / 1000L) % 60L, t % 1000L)
        }
    }
}

/**
 * اتصال هستهٔ بالا به پخش‌کننده و ضبط‌کننده: هنگام ضبط یک شبکه، زیرنویس زندهٔ ساخته‌شده (اگر «تشخیص صدا» روشن باشد)
 * جمع می‌شود و با پایان ضبط کنار فیلم ذخیره می‌شود (`<نام فیلم>.srt`) تا در استودیو مستقیم به فیلم وصل شود.
 * حالت نمایش (ترجمه / دوزبانه / اصلی) همان «نحوهٔ نمایش» تنظیمات ترجمه و دوبله است.
 *
 * هم‌ترازی زمان تقریبی است (نیم‌ثانیه تا چند ثانیه)؛ در پنجرهٔ بعد از ضبط «هم‌تراز کردن زمان زیرنویس» هست.
 */
object StreamLiveSubs {
    private val core = StreamLiveSubsCore()
    @Volatile private var sessionStart = 0L
    @Volatile private var epoch = 0
    @Volatile private var lastSample = 0L

    /** با هر تعویض کانال یا لینک در پخش‌کننده صدا زده می‌شود. */
    fun onChannelChanged() { epoch++ }

    /** از ضرباهنگ پخش‌کننده؛ فقط وقتی همین کانال در حال ضبط است کار می‌کند و هر ثانیه یک‌بار نمونه می‌گیرد. */
    fun sample(ctx: Context, ctl: LiveTranslateController, player: ExoPlayer?, channelName: String) {
        if (StreamRecorder.state != StreamRecorder.State.RECORDING) return
        if (!StreamSmartSettings.saveLiveSubs(ctx)) return
        if (StreamRecorder.channelName != channelName) return
        val now = System.currentTimeMillis()
        if (now - lastSample < 1000L) return
        lastSample = now
        val start = StreamRecorder.startedAt
        if (start != sessionStart) {
            core.reset()
            sessionStart = start
        }
        val cues = ctl.liveCuesSnapshot()
        if (cues.isEmpty()) return
        val pos = (player?.currentPosition ?: 0L) / 1000.0
        val off = try { player?.let { com.example.persianfontkeyboard.translate.LiveEdgeSession.liveOffsetOf(it) } ?: C.TIME_UNSET } catch (_: Throwable) { C.TIME_UNSET }
        core.update(
            now, if (off == C.TIME_UNSET) -1L else off, ctl.liveTimelineSec(pos), epoch,
            cues.map { StreamLiveCueIn(it.id, it.start, it.end, it.original, it.translated) }
        )
    }

    /** فایل زیرنویس کنار فیلم؛ null اگر نیست. */
    fun srtFor(video: File): File? {
        val f = File(video.parentFile, video.nameWithoutExtension + ".srt")
        return f.takeIf { it.isFile && it.length() > 0L }
    }

    /** پایان ضبط: زیرنویس جمع‌شده کنار فیلم نوشته می‌شود (از نخ پس‌زمینه صدا زده می‌شود). */
    fun onRecordingFinished(app: Context, video: File) {
        try {
            if (sessionStart == 0L || core.size() == 0 || sessionStart != StreamRecorder.startedAt) return
            val srt = core.toSrt(StreamRecorder.contentStartMs(), LiveTranslateSettings.display(app))
            if (srt.isBlank()) return
            File(video.parentFile, video.nameWithoutExtension + ".srt").writeText("\uFEFF" + srt, Charsets.UTF_8)
        } catch (_: Throwable) {
        } finally {
            core.reset()
            sessionStart = 0L
        }
    }
}
