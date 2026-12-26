package com.example.persianfontkeyboard

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * ضبط یک شبکهٔ زنده («پخش زنده شبکه‌های تلویزیونی و رادیویی») با FFmpeg، بدون دوباره‌رمزگذاری (`-c copy`).
 *
 * ضبط اول در قالب TS نوشته می‌شود (با قطع ناگهانی خراب نمی‌شود)؛ بعد از توقف، فایل بی‌افت کیفیت به MP4
 * تبدیل می‌شود (اگر تبدیل شکست خورد همان TS می‌ماند). فایل در پوشهٔ «فیلم‌های دانلودشدهٔ پخش زنده» ذخیره
 * می‌شود تا در استودیوی فیلم، «تبدیل چندرسانه به متن» و پلیر زنده هم دیده شود.
 *
 * یک ضبط در هر زمان؛ ضبط با بستن صفحهٔ پخش ادامه می‌یابد (تا زمانی که برنامه زنده است) و با [stop] یا
 * رسیدن به سقف زمانی تمام می‌شود.
 *
 * اگر FFmpegِ برنامه https نداشته باشد، نشانی از پراکسی محلی می‌گذرد ([FfmpegHttpsBridge]).
 */
object StreamRecorder {

    enum class State { IDLE, RECORDING, FINISHING }

    interface Listener {
        /** روی نخ اصلی صدا زده می‌شود. [file] فقط وقتی [State.IDLE] و ضبط موفق بوده پر است. */
        fun onRecorderChanged(state: State, file: File?, error: String?)
    }

    private val main = Handler(Looper.getMainLooper())
    private val listeners = java.util.concurrent.CopyOnWriteArrayList<Listener>()

    @Volatile var state: State = State.IDLE
        private set
    @Volatile var channelName: String = ""
        private set
    @Volatile var startedAt: Long = 0L
        private set
    @Volatile var currentSize: Long = 0L
        private set

    /** لحظهٔ (ساعت دیوار) نوشته‌شدن اولین بایت‌ها در فایل؛ ۰ = هنوز نه. برای هم‌ترازی زیرنویس زنده. */
    @Volatile var firstDataAt: Long = 0L
        private set
    @Volatile private var hlsLiveStart = false

    @Volatile private var appCtx: Context? = null
    private var sessionId: Long = -1L
    private var tsFile: File? = null
    private var stopRequested = false
    private var limitRunnable: Runnable? = null
    @Volatile private var bridge: FfmpegHttpsBridge.Handle? = null

    fun addListener(l: Listener) { if (!listeners.contains(l)) listeners.add(l) }
    fun removeListener(l: Listener) { listeners.remove(l) }

    private fun notifyAll(file: File?, error: String?) {
        val st = state
        main.post { listeners.forEach { it.onRecorderChanged(st, file, error) } }
    }

    private fun safeName(s: String): String =
        s.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(40).ifEmpty { "channel" }

    private fun closeBridge() {
        val b = bridge
        bridge = null
        b?.close()
    }

    /**
     * ضبط را شروع می‌کند. [headers] همان هدرهای پخش (Referer، User-Agent، …) است.
     * [limitMin] بیشتر از صفر یعنی بعد از این مدت (دقیقه) خودکار متوقف شود.
     * خروجی: null اگر شروع شد، وگرنه متن خطا.
     */
    @Synchronized
    fun start(ctx: Context, name: String, url: String, headers: Map<String, String>, limitMin: Int): String? {
        if (state != State.IDLE) {
            return AppLang.t("یک ضبط در جریان است.", "A recording is already running.")
        }
        val caps = try { FfmpegSupport.caps() } catch (_: Throwable) { null }
        if (caps != null && !caps.ok) {
            return AppLang.t("FFmpeg روی این گوشی کار نمی‌کند: ", "FFmpeg doesn't work on this phone: ") + (caps.problem ?: "")
        }
        val app = ctx.applicationContext
        appCtx = app
        val dir = MovieStore.dir(app)
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        // تا پایان ضبط پسوند «.recording» دارد تا نیمه‌کاره در فهرست فیلم‌ها دیده نشود
        val ts = File(dir, "rec_${safeName(name)}_$stamp.recording")
        val ua = (headers.entries.firstOrNull { it.key.equals("User-Agent", true) }?.value ?: StreamNet.DEFAULT_UA).replace("\"", "")
        // مثل دانلودر فیلم: فقط User-Agent و Referer (هدرهای دیگر با FFmpegKit بی‌خطر عبور نمی‌کنند)
        val ref = headers.entries.firstOrNull { it.key.equals("Referer", true) }?.value?.replace("\"", "")
        val extra = if (ref != null) "-referer \"$ref\" " else ""
        // HLS زنده: ضبط از آخرین قطعه شروع شود (پیش‌فرض FFmpeg سه قطعهٔ قبل است)؛ هم‌ترازی زیرنویس زندهٔ ذخیره‌شده دقیق‌تر می‌شود
        val hls = MovieFormat.isHls(url)
        val liveStart = if (hls) "-live_start_index -1 " else ""
        // اگر FFmpeg https ندارد، از پراکسی محلی می‌گذرد (هدرها را پراکسی روی درخواست بالادستی می‌گذارد)
        val h = FfmpegHttpsBridge.open(url, headers)
        bridge = h
        val cmd = "-y -user_agent \"$ua\" $extra" +
            "-reconnect 1 -reconnect_streamed 1 -reconnect_delay_max 5 " + liveStart +
            "-i \"${h.url}\" -map 0:v:0? -map 0:a? -c copy -f mpegts \"${ts.absolutePath}\""

        stopRequested = false
        tsFile = ts
        channelName = name
        startedAt = System.currentTimeMillis()
        currentSize = 0L
        firstDataAt = 0L
        hlsLiveStart = hls
        state = State.RECORDING
        val session = try { FFmpegKit.executeAsync(cmd, { s ->
            // پایان جلسه (توقف دستی، سقف زمانی یا خطا)
            val ok = ts.isFile && ts.length() > 188L * 20
            val cancelled = stopRequested
            if (!ok && !cancelled) {
                val why = FfmpegSupport.logTail(s)
                finishWith(null, AppLang.t("ضبط ناموفق بود", "Recording failed") + if (why.isBlank()) "" else ": $why")
            } else {
                finishRecording(app, ts, ok)
            }
        }, { }, { st ->
            currentSize = try { st.size } catch (_: Throwable) { currentSize }
            if (currentSize > 0L && firstDataAt == 0L) firstDataAt = System.currentTimeMillis()
        }) } catch (t: Throwable) {
            state = State.IDLE
            closeBridge()
            return AppLang.t("شروع ضبط ممکن نشد: ", "Couldn't start recording: ") + (t.message ?: t.javaClass.simpleName)
        }
        sessionId = session.sessionId
        limitRunnable?.let { main.removeCallbacks(it) }
        if (limitMin > 0) {
            val r = Runnable { stop() }
            limitRunnable = r
            main.postDelayed(r, limitMin * 60_000L)
        }
        notifyAll(null, null)
        return null
    }

    /** ضبط را تمام می‌کند؛ نتیجه با [Listener] می‌رسد. */
    @Synchronized
    fun stop() {
        if (state != State.RECORDING) return
        stopRequested = true
        state = State.FINISHING
        limitRunnable?.let { main.removeCallbacks(it) }
        limitRunnable = null
        notifyAll(null, null)
        try { FFmpegKit.cancel(sessionId) } catch (_: Throwable) { }
    }

    private fun finishWith(file: File?, error: String?) {
        closeBridge()
        synchronized(this) {
            state = State.IDLE
            sessionId = -1L
            limitRunnable?.let { main.removeCallbacks(it) }
            limitRunnable = null
        }
        // زیرنویس زندهٔ جمع‌شده هنگام ضبط کنار فیلم نوشته می‌شود (پیش از خبر دادن به شنونده‌ها تا پنجرهٔ بعد از ضبط آن را ببیند)
        val a0 = appCtx
        if (file != null && a0 != null) {
            try { StreamLiveSubs.onRecordingFinished(a0, file) } catch (_: Throwable) { }
        }
        notifyAll(file, error)
        // صفحهٔ پخش بسته شده و کسی منتظر نتیجه نیست: دست‌کم خبر بده که فایل کجا ذخیره شد
        main.post {
            val a = appCtx
            if (listeners.isEmpty() && a != null) {
                val msg = if (file != null) AppLang.t("ضبط ذخیره شد: ${file.name} (در «فیلم‌های دانلودشده»)", "Recording saved: ${file.name} (in Downloaded movies)")
                else error ?: return@post
                android.widget.Toast.makeText(a, msg, android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    /** TS ضبط‌شده را بدون افت کیفیت به MP4 تبدیل می‌کند؛ اگر نشد، همان TS نتیجه است. */
    private fun finishRecording(app: Context, rec: File, ok: Boolean) {
        if (!ok) {
            try { rec.delete() } catch (_: Throwable) { }
            finishWith(null, AppLang.t("چیزی ضبط نشد.", "Nothing was recorded."))
            return
        }
        Thread {
            var ts = File(rec.parentFile, rec.nameWithoutExtension + ".ts")
            if (!rec.renameTo(ts)) ts = rec
            var result: File = ts
            try {
                val mp4 = File(ts.parentFile, ts.nameWithoutExtension + ".mp4")
                val s = FFmpegKit.execute("-y -i \"${ts.absolutePath}\" -c copy -bsf:a aac_adtstoasc -movflags +faststart \"${mp4.absolutePath}\"")
                if (ReturnCode.isSuccess(s.returnCode) && mp4.isFile && mp4.length() > 0) {
                    result = mp4
                    try { ts.delete() } catch (_: Throwable) { }
                } else {
                    try { mp4.delete() } catch (_: Throwable) { }
                }
            } catch (_: Throwable) {
            }
            finishWith(result, null)
        }.start()
    }

    /**
     * ساعت دیوارِ اولین لحظهٔ محتوای فایل ضبط‌شده (تقریبی): لحظهٔ نوشته‌شدن اولین بایت‌ها، و برای HLS زنده
     * کمی عقب‌تر (قطعهٔ آخر پیش از لبهٔ زنده شروع می‌شود).
     */
    fun contentStartMs(): Long {
        val first = firstDataAt
        if (first <= 0L) return startedAt
        return if (hlsLiveStart) first - HLS_START_BACKOFF_MS else first
    }

    private const val HLS_START_BACKOFF_MS = 3_000L

    /** مدت ضبط تا الان به ثانیه. */
    fun elapsedSec(): Long = if (state == State.IDLE) 0L else ((System.currentTimeMillis() - startedAt) / 1000L).coerceAtLeast(0L)
}
