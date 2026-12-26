package com.example.persianfontkeyboard

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil

/**
 * «کلیپ لحظه‌ای» از یک کانال زنده (بدون دوباره‌رمزگذاری، `-c copy`).
 *
 *  • [Mode.LAST]: آخرین N ثانیه؛ فقط وقتی کانال HLS است و پنجرهٔ زندهٔ کانال آن‌قدر بزرگ است
 *    (قطعه‌های قبلی همان لحظه از پنجره خوانده می‌شود). اگر پنجره کوچک‌تر باشد، همان‌قدر که هست.
 *  • [Mode.NEXT]: N ثانیهٔ بعد از همین لحظه.
 *
 * فایل در پوشهٔ ضبط‌ها ([MovieStore]) ذخیره می‌شود تا مثل ضبط‌ها در استودیو و پخش زنده دیده شود.
 * اگر FFmpegِ برنامه https نداشته باشد، نشانی از پراکسی محلی می‌گذرد ([FfmpegHttpsBridge]).
 */
object StreamClip {
    enum class Mode { LAST, NEXT }

    val durations = listOf(15, 30, 60, 120)

    private val main = Handler(Looper.getMainLooper())
    @Volatile var running = false
        private set
    @Volatile private var sessionId = -1L
    @Volatile private var bridge: FfmpegHttpsBridge.Handle? = null

    fun cancel() {
        val id = sessionId
        if (id >= 0) try { FFmpegKit.cancel(id) } catch (_: Throwable) { }
    }

    private fun closeBridge() {
        val b = bridge
        bridge = null
        b?.close()
    }

    /** شروع؛ [done] روی نخ اصلی صدا زده می‌شود: (فایل، خطا). */
    fun start(ctx: Context, name: String, url: String, headers: Map<String, String>, mode: Mode, seconds: Int, segSec: Double, done: (File?, String?) -> Unit) {
        if (running) { done(null, AppLang.t("یک کلیپ در جریان است.", "A clip is already being saved.")); return }
        val caps = try { FfmpegSupport.caps() } catch (_: Throwable) { null }
        if (caps != null && !caps.ok) { done(null, AppLang.t("FFmpeg روی این گوشی کار نمی‌کند: ", "FFmpeg doesn't work on this phone: ") + (caps.problem ?: "")); return }
        val app = ctx.applicationContext
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val safe = name.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(30).ifEmpty { "channel" }
        val dir = MovieStore.dir(app)
        val ts = File(dir, "clip_${safe}_$stamp.ts")
        val ua = (headers.entries.firstOrNull { it.key.equals("User-Agent", true) }?.value ?: StreamNet.DEFAULT_UA).replace("\"", "")
        val extra = StringBuilder()
        for ((k, v) in headers) {
            if (k.equals("User-Agent", true)) continue
            val value = v.replace("\r", "").replace("\n", "").trim()
            if (k.isBlank() || value.isEmpty() || k.any { it.isWhitespace() || it == ':' }) continue
            extra.append(k.trim()).append(": ").append(value).append("\r\n")
        }
        // اگر FFmpeg https ندارد، از پراکسی محلی می‌گذرد (هدرها را پراکسی روی درخواست بالادستی می‌گذارد)
        val h = FfmpegHttpsBridge.open(url, headers)
        bridge = h
        val a = ArrayList<String>()
        a += listOf("-hide_banner", "-nostdin", "-y", "-user_agent", ua)
        if (extra.isNotEmpty()) a += listOf("-headers", extra.toString())
        a += listOf("-reconnect", "1", "-reconnect_streamed", "1", "-reconnect_delay_max", "5", "-allowed_extensions", "ALL")
        if (mode == Mode.LAST && MovieFormat.isHls(url)) {
            // چند قطعه از انتهای فهرست (اگر پنجره کوتاه‌تر باشد، ffmpeg خودش به ابتدای پنجره می‌چسباند)
            val k = ceil(seconds / segSec.coerceAtLeast(1.0)).toInt().coerceIn(1, 200)
            a += listOf("-live_start_index", (-k).toString())
        }
        a += listOf("-i", h.url, "-t", seconds.toString(), "-map", "0:v:0?", "-map", "0:a?", "-c", "copy", "-f", "mpegts", ts.absolutePath)
        running = true
        val session = try {
            FFmpegKit.executeWithArgumentsAsync(a.toTypedArray(), { s ->
                val ok = ts.isFile && ts.length() > 188L * 20
                if (!ok) {
                    val why = FfmpegSupport.logTail(s)
                    try { ts.delete() } catch (_: Throwable) { }
                    finish(null, AppLang.t("ذخیرهٔ کلیپ ناموفق بود", "Saving the clip failed") + if (why.isBlank()) "" else ": $why", done)
                } else {
                    // تلاش برای MP4 (بی‌افت)؛ اگر نشد همان TS می‌ماند
                    val mp4 = File(dir, ts.nameWithoutExtension + ".mp4")
                    val r = try {
                        FFmpegKit.executeWithArguments(arrayOf("-y", "-i", ts.absolutePath, "-c", "copy", "-bsf:a", "aac_adtstoasc", "-movflags", "+faststart", mp4.absolutePath))
                    } catch (_: Throwable) { null }
                    if (r != null && ReturnCode.isSuccess(r.returnCode) && mp4.isFile && mp4.length() > 1024) {
                        try { ts.delete() } catch (_: Throwable) { }
                        finish(mp4, null, done)
                    } else {
                        try { mp4.delete() } catch (_: Throwable) { }
                        finish(ts, null, done)
                    }
                }
            }, { }, { })
        } catch (t: Throwable) {
            running = false
            closeBridge()
            done(null, t.message ?: t.javaClass.simpleName)
            return
        }
        sessionId = session.sessionId
    }

    private fun finish(f: File?, err: String?, done: (File?, String?) -> Unit) {
        closeBridge()
        running = false
        sessionId = -1L
        main.post { done(f, err) }
    }

    fun showDialog(act: Activity, name: String, url: String, headers: Map<String, String>, segSec: Double, onSaved: (File) -> Unit, toast: (String) -> Unit) {
        val hls = MovieFormat.isHls(url)
        val items = ArrayList<Pair<Mode, Int>>()
        val labels = ArrayList<String>()
        for (d in durations) {
            if (hls) { items.add(Mode.LAST to d); labels.add(AppLang.t("✂ آخرین $d ثانیه", "✂ Last $d seconds")) }
        }
        for (d in durations) { items.add(Mode.NEXT to d); labels.add(AppLang.t("✂ $d ثانیهٔ بعد", "✂ Next $d seconds")) }
        androidx.appcompat.app.AlertDialog.Builder(act)
            .setTitle(AppLang.t("کلیپ لحظه‌ای", "Instant clip"))
            .setItems(labels.toTypedArray()) { _, i ->
                val (m, d) = items[i]
                toast(AppLang.t("کلیپ در حال ذخیره است…", "Saving the clip…"))
                start(act, name, url, headers, m, d, segSec) { f, e ->
                    if (e != null) toast(e) else if (f != null) onSaved(f)
                }
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .show()
    }
}
