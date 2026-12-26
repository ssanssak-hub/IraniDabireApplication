package com.example.persianfontkeyboard.translate

import com.example.persianfontkeyboard.StreamNet

import android.content.Context
import android.net.ConnectivityManager
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFmpegKitConfig
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.FfmpegSupport
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * خواندنِ صدای نزدیک «لبهٔ زنده»ی یک کانال HLS با یک FFmpeg جدا، مستقل از پلیر.
 *
 * چرا لازم است؟ موتور زیرنویس/دوبله چند ثانیه برای تشخیص گفتار، ترجمه و ساخت صدای دوبله وقت می‌خواهد.
 * اگر صدا را از خود پلیر بگیریم، نتیجه همیشه بعد از گفتار می‌رسد. این کلاس صدا را از جای دیگری
 * (یک اتصال جدا به همان کانال) می‌خواند و پلیر اصلی عمداً چند ثانیه عقب‌تر پخش می‌کند
 * ([LiveEdgeDelay])؛ همین فاصله زمانِ پردازش را می‌دهد.
 *
 * مراحل:
 *  ۱) فهرست HLS خوانده و (اگر فهرست اصلی باشد) بر پایهٔ [quality] یک مسیر انتخاب می‌شود؛ مسیر «فقط صدا»
 *     اگر باشد کم‌حجم‌ترین است.
 *  ۲) FFmpeg از چند قطعه مانده به آخرِ فهرست شروع می‌کند (همان جایی که پلیر عقب‌افتاده پخش می‌کند) و PCM تک‌کانالهٔ
 *     ۱۶ کیلوهرتزی را به یک لولهٔ نام‌دار می‌نویسد.
 *  ۳) این کلاس لوله را می‌خواند و به [LookAheadAudioFeeder.Sink] (همان موتور زیرنویس) می‌دهد.
 *     پر بودن صف موتور، لوله و در نتیجه FFmpeg را به‌طور طبیعی کند می‌کند (فشار معکوس).
 *
 * اگر FFmpegِ برنامه TLS نداشته باشد (خطای «https protocol not found»)، نشانی https از یک پراکسی HTTP محلی
 * ([LocalHlsProxy]) رد می‌شود؛ پراکسی با اتصال امنِ خود اندروید فهرست و قطعه‌ها را می‌آورد.
 *
 * برچسب زمانی هر نمونه از «سنِ تخمینیِ نمونهٔ اول» می‌آید ([LiveEdgeClock.readerLabel]) و خطای باقی‌مانده را
 * [EnvelopeAligner] با مقایسهٔ صدای پلیر اصلاح می‌کند.
 *
 * اگر FFmpeg بیفتد یا قطعه‌ای جا بماند، خواننده با دورهٔ (epoch) تازه خودکار دوباره شروع می‌کند.
 */
class LiveEdgeReader(
    private val app: Context,
    private val sink: LookAheadAudioFeeder.Sink,
    private val clock: LiveEdgeClock,
    private val aligner: EnvelopeAligner,
    /** سرعت تخمینیِ اینترنت (بیت بر ثانیه)؛ ۰ یعنی نامعلوم. */
    private val bitrateEstimate: () -> Long
) {
    companion object {
        private const val RATE = 16_000
        private const val BYTES_PER_SAMPLE = 2
        private const val CHUNK_BYTES = RATE * BYTES_PER_SAMPLE / 5 // ۲۰۰ میلی‌ثانیه
        /** هر قابِ پوشهٔ انرژی ۵۰ میلی‌ثانیه (= ۸۰۰ نمونه در ۱۶ کیلوهرتز)؛ باید با [EnvelopeAligner.FRAME_SEC] یکی باشد. */
        private const val FRAME_SAMPLES = 800
        private const val MAX_QUEUE_SEC = 25.0
        private const val MAX_CONSECUTIVE_FAILURES = 5
        private const val HTTP_TIMEOUT_MS = 10_000
        private const val MAX_PLAYLIST_BYTES = 2 * 1024 * 1024
    }

    @Volatile var active = false
        private set

    /** آخرین خطا (وقتی دیگر تلاش نمی‌شود). */
    @Volatile var error: String? = null
        private set

    /** نشانی فهرستی که واقعاً خوانده می‌شود (برای وضعیت). */
    @Volatile var readingUrl: String? = null
        private set

    /** تا کجا (برچسب زمانیِ ساعت مشترک) صدا به موتور داده شده. */
    @Volatile var decodedUntilSec = 0.0
        private set

    /** چند بار خواننده دوباره شروع کرده. */
    @Volatile var restarts = 0
        private set

    /** صدای دریافتی در حال جریان است. */
    @Volatile var streaming = false
        private set

    /** مدت هر قطعهٔ HLS (ثانیه، از فهرست)؛ برای پهنای جستجوی هم‌ترازی. */
    @Volatile var targetSec = 6.0
        private set

    /** سنی که پلیر الان از لبهٔ زنده دارد (ثانیه)؛ نخ اصلی به‌روز می‌کند، برای انتخاب نقطهٔ شروع. */
    @Volatile var playerOffsetSec = 30.0

    @Volatile private var generation = 0
    @Volatile private var sessionId = -1L
    @Volatile private var thread: Thread? = null
    private val epochCounter = AtomicInteger(2_000_000)

    private class Params(
        val url: String,
        val headers: Map<String, String>,
        val quality: Int,
        val preferLang: String?
    )

    /** شروع (یا شروع مجدد). از هر نخی می‌شود صدا زد. */
    fun start(url: String, headers: Map<String, String>?, quality: Int, preferLang: String?) {
        stop()
        generation++
        val gen = generation
        error = null
        streaming = false
        restarts = 0
        active = true
        val p = Params(url, headers ?: emptyMap(), quality, preferLang)
        thread = Thread({ supervise(gen, p) }, "live-edge").also {
            it.isDaemon = true
            it.start()
        }
    }

    fun stop() {
        generation++
        active = false
        streaming = false
        cancelSession()
        thread?.interrupt()
        thread = null
    }

    private fun cancelSession() {
        val id = sessionId
        sessionId = -1L
        if (id >= 0L) try { FFmpegKit.cancel(id) } catch (_: Throwable) { }
    }

    // ─────────── نخ سرپرست ───────────

    private fun supervise(gen: Int, p: Params) {
        var failures = 0
        try {
            val caps = try { FfmpegSupport.caps() } catch (_: Throwable) { null }
            if (caps != null && !caps.ok) {
                error = AppLang.t("FFmpeg روی این گوشی کار نمی‌کند: ", "FFmpeg doesn't work on this phone: ") + (caps.problem ?: "")
                return
            }
            while (gen == generation) {
                val outcome = try { runOnce(gen, p) } catch (_: InterruptedException) { return } catch (t: Throwable) {
                    error = t.message ?: t.javaClass.simpleName
                    Outcome.FAILED
                }
                if (gen != generation) return
                when (outcome) {
                    Outcome.RESTART -> { failures = 0; restarts++ }
                    Outcome.ENDED_OK -> { failures = 0; restarts++ }
                    Outcome.FATAL -> return
                    Outcome.FAILED -> {
                        failures++
                        if (failures >= MAX_CONSECUTIVE_FAILURES) return
                    }
                }
                streaming = false
                Thread.sleep(if (outcome == Outcome.FAILED) minOf(8000L, 1500L * failures) else 500L)
            }
        } catch (_: InterruptedException) {
        } finally {
            if (gen == generation) {
                active = false
                streaming = false
            }
        }
    }

    private enum class Outcome { RESTART, ENDED_OK, FAILED, FATAL }

    // ─────────── یک دور کار ───────────

    private fun runOnce(gen: Int, p: Params): Outcome {
        // ۱) فهرست
        val first = fetch(p.url, p.headers) ?: run {
            error = AppLang.t("فهرست کانال خوانده نشد.", "Couldn't read the channel playlist.")
            return Outcome.FAILED
        }
        var doc = HlsParse.parse(first.first, first.second)
        var mediaUrl = p.url
        var fetchedAt = System.currentTimeMillis()
        if (doc is HlsDoc.Master) {
            val chosen = HlsParse.pick(doc, p.quality, bitrateEstimate(), isMetered(), p.preferLang)
            if (chosen == null) {
                error = AppLang.t("در فهرست کانال هیچ مسیری پیدا نشد.", "No stream found in the channel playlist.")
                return Outcome.FATAL
            }
            mediaUrl = chosen
            val second = fetch(chosen, p.headers) ?: run {
                error = AppLang.t("فهرست مسیر انتخاب‌شده خوانده نشد.", "Couldn't read the chosen stream's playlist.")
                return Outcome.FAILED
            }
            doc = HlsParse.parse(second.first, second.second)
            mediaUrl = second.second
            fetchedAt = System.currentTimeMillis()
        }
        val media = doc as? HlsDoc.Media ?: run {
            error = AppLang.t("این نشانی فهرست HLS نیست.", "This address isn't an HLS playlist.")
            return Outcome.FATAL
        }
        if (media.ended || media.durations.isEmpty()) {
            error = AppLang.t("این پخش زنده نیست (فهرست پایان‌یافته است).", "This isn't a live stream (the playlist has ended).")
            return Outcome.FATAL
        }
        readingUrl = mediaUrl
        targetSec = media.targetDuration.coerceAtLeast(1.0)

        // ۲) از کجا شروع کنیم: حدود سنِ فعلیِ پلیر (کمی عقب‌تر تا اولین جمله‌ها از دست نروند)
        val wantAge = (playerOffsetSec + 1.5).coerceAtLeast(media.targetDuration)
        val (fromEnd, age) = HlsParse.startFromEnd(media, wantAge)

        // ۳) FFmpeg + لوله
        val pipe = try { FFmpegKitConfig.registerNewFFmpegPipe(app) } catch (_: Throwable) { null }
        if (pipe == null) {
            error = AppLang.t("ساخت لولهٔ صدا ممکن نشد.", "Couldn't create the audio pipe.")
            return Outcome.FATAL
        }

        // اگر FFmpeg پروتکل https ندارد («https protocol not found»)، از پراکسی HTTP محلی رد می‌کنیم
        var proxy: LocalHlsProxy? = null
        var ffUrl = mediaUrl
        if (mediaUrl.startsWith("https", true) && !FfmpegSupport.supportsHttps()) {
            val ua = p.headers.entries.firstOrNull { it.key.equals("User-Agent", true) }?.value ?: StreamNet.DEFAULT_UA
            val px = LocalHlsProxy(p.headers, ua)
            if (!px.start()) {
                try { FFmpegKitConfig.closeFFmpegPipe(pipe) } catch (_: Throwable) { }
                error = AppLang.t("راه‌اندازی پراکسی محلی برای https ممکن نشد.", "Couldn't start the local https proxy.")
                return Outcome.FAILED
            }
            proxy = px
            ffUrl = px.wrap(mediaUrl)
        }
        // سرآیندهای کانال را پراکسی خودش روی درخواست بالادستی می‌گذارد؛ به FFmpegِ محلی لازم نیست
        val args = buildArgs(ffUrl, if (proxy != null) emptyMap() else p.headers, fromEnd, pipe)

        val needRestart = AtomicBoolean(false)
        val readerOpened = AtomicBoolean(false)
        val tail = AtomicReference("")
        val session = try {
            FFmpegKit.executeWithArgumentsAsync(args, { s ->
                tail.set(FfmpegSupport.logTail(s))
                // اگر FFmpeg پیش از باز کردن لوله مرد، خواندن در open گیر نکند
                if (!readerOpened.get()) {
                    Thread {
                        try { FileOutputStream(pipe).close() } catch (_: Throwable) { }
                    }.also { it.isDaemon = true }.start()
                }
            }, { log ->
                val m = try { log.message } catch (_: Throwable) { null }
                // قطعه‌ها جا ماندند (پردازش کندتر از زمان واقعی بود): با برچسب تازه دوباره شروع می‌کنیم
                if (m != null && m.contains("skipping", true) && m.contains("segment", true)) needRestart.set(true)
            }, { })
        } catch (t: Throwable) {
            try { FFmpegKitConfig.closeFFmpegPipe(pipe) } catch (_: Throwable) { }
            proxy?.stop()
            error = AppLang.t("شروع FFmpeg ممکن نشد: ", "Couldn't start FFmpeg: ") + (t.message ?: t.javaClass.simpleName)
            return Outcome.FAILED
        }
        sessionId = session.sessionId

        // ۴) برچسبِ زمانیِ نمونهٔ اول و دورهٔ تازه
        val epoch = epochCounter.incrementAndGet()
        val base = clock.readerLabel(fetchedAt, age, 0.0)
        sink.aheadFlush(epoch, base)
        decodedUntilSec = base

        var samples = 0L
        var frameAcc = 0
        var frameSumSq = 0.0
        var gotAudio = false
        // یک بایتِ اضافه (نمونهٔ ناقص) در ابتدای بافر به دور بعد می‌رود
        val buf = ByteArray(CHUNK_BYTES + 1)
        var carryLen = 0
        try {
            FileInputStream(pipe).use { input ->
                readerOpened.set(true)
                while (gen == generation && !needRestart.get()) {
                    // فشار معکوس: صف موتور پر است → نمی‌خوانیم → لوله پر می‌شود → FFmpeg منتظر می‌ماند
                    while (gen == generation && !needRestart.get() && sink.queuedSeconds() > MAX_QUEUE_SEC) Thread.sleep(120)
                    if (gen != generation || needRestart.get()) break
                    val n = input.read(buf, carryLen, CHUNK_BYTES)
                    if (n < 0) break
                    if (n == 0) continue
                    val total = carryLen + n
                    val even = total and 1.inv()
                    val bb = ByteBuffer.wrap(buf, 0, even).order(ByteOrder.LITTLE_ENDIAN)
                    val pcm = ShortArray(even / 2)
                    bb.asShortBuffer().get(pcm)
                    if (total != even) {
                        buf[0] = buf[even]
                        carryLen = 1
                    } else {
                        carryLen = 0
                    }
                    if (pcm.isEmpty()) continue

                    if (!gotAudio) {
                        gotAudio = true
                        streaming = true
                        error = null
                    }
                    // پوشهٔ انرژی برای هم‌ترازکردن با صدای پلیر
                    for (v in pcm) {
                        val x = v / 32768.0
                        frameSumSq += x * x
                        frameAcc++
                        if (frameAcc == FRAME_SAMPLES) {
                            val axis = base + (samples + 1 - FRAME_SAMPLES).toDouble() / RATE
                            aligner.addReader(axis, Math.sqrt(frameSumSq / FRAME_SAMPLES).toFloat())
                            frameAcc = 0
                            frameSumSq = 0.0
                        }
                        samples++
                    }
                    sink.aheadPcm(epoch, samples - pcm.size, pcm)
                    decodedUntilSec = base + samples.toDouble() / RATE
                }
            }
        } finally {
            cancelSession()
            try { FFmpegKitConfig.closeFFmpegPipe(pipe) } catch (_: Throwable) { }
            proxy?.stop()
        }
        if (gen != generation) return Outcome.ENDED_OK
        if (needRestart.get()) return Outcome.RESTART
        if (!gotAudio) {
            val why = tail.get()
            error = AppLang.t("از این کانال صدایی نرسید", "No audio arrived from this channel") +
                if (why.isBlank()) "" else ": $why"
            return Outcome.FAILED
        }
        return Outcome.ENDED_OK
    }

    private fun buildArgs(mediaUrl: String, headers: Map<String, String>, fromEnd: Int, pipe: String): Array<String> {
        val ua = headers.entries.firstOrNull { it.key.equals("User-Agent", true) }?.value ?: StreamNet.DEFAULT_UA
        val extra = StringBuilder()
        for ((k, v) in headers) {
            if (k.equals("User-Agent", true)) continue
            val key = k.trim()
            val value = v.replace("\r", "").replace("\n", "").trim()
            if (key.isEmpty() || value.isEmpty() || key.any { it.isWhitespace() || it == ':' }) continue
            extra.append(key).append(": ").append(value).append("\r\n")
        }
        val a = ArrayList<String>()
        a.add("-hide_banner"); a.add("-nostdin")
        a.add("-loglevel"); a.add("warning")
        a.add("-user_agent"); a.add(ua.replace("\"", ""))
        if (extra.isNotEmpty()) { a.add("-headers"); a.add(extra.toString()) }
        a.add("-reconnect"); a.add("1")
        a.add("-reconnect_streamed"); a.add("1")
        a.add("-reconnect_delay_max"); a.add("5")
        a.add("-rw_timeout"); a.add("15000000")
        a.add("-allowed_extensions"); a.add("ALL")
        a.add("-live_start_index"); a.add((-fromEnd).toString())
        a.add("-i"); a.add(mediaUrl)
        a.add("-vn"); a.add("-sn"); a.add("-dn")
        a.add("-map"); a.add("0:a:0?")
        a.add("-ac"); a.add("1")
        a.add("-ar"); a.add(RATE.toString())
        a.add("-f"); a.add("s16le")
        a.add("-y"); a.add(pipe)
        return a.toTypedArray()
    }

    // ─────────── شبکه ───────────

    /** متن و نشانیِ نهایی (پس از تغییر مسیر)؛ null اگر نشد. */
    private fun fetch(url: String, headers: Map<String, String>): Pair<String, String>? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = HTTP_TIMEOUT_MS
                readTimeout = HTTP_TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", headers.entries.firstOrNull { it.key.equals("User-Agent", true) }?.value ?: StreamNet.DEFAULT_UA)
                for ((k, v) in headers) {
                    if (k.equals("User-Agent", true)) continue
                    val value = v.replace("\r", "").replace("\n", "")
                    if (k.isNotBlank() && value.isNotBlank()) setRequestProperty(k, value)
                }
            }
            if (conn.responseCode !in 200..299) return null
            val out = java.io.ByteArrayOutputStream()
            conn.inputStream.use { ins ->
                val b = ByteArray(8192)
                while (true) {
                    val n = ins.read(b)
                    if (n < 0) break
                    out.write(b, 0, n)
                    if (out.size() > MAX_PLAYLIST_BYTES) return null
                }
            }
            out.toString("UTF-8") to conn.url.toString()
        } catch (_: Throwable) {
            null
        } finally {
            try { conn?.disconnect() } catch (_: Throwable) { }
        }
    }

    private fun isMetered(): Boolean = try {
        (app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).isActiveNetworkMetered
    } catch (_: Throwable) {
        false
    }
}
