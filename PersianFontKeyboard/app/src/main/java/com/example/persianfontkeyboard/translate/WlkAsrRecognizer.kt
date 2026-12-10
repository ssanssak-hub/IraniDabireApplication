package com.example.persianfontkeyboard.translate

import com.example.persianfontkeyboard.SubtitleSegmenter
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.min

/**
 * کلاینت WebSocket برای WhisperLiveKit (مسیر /asr، براساس کد منبع basic_server.py پروژه).
 *
 * پروتکل:
 *  • اتصال به ws://host:port/asr?mode=full[&language=xx]؛ توکن (اگر سرور داشته باشد) با هدر Authorization: Bearer.
 *  • سرور اول یک پیام {"type":"config","useAudioWorklet":...} می‌فرستد. اگر useAudioWorklet برابر true باشد سرور با
 *    گزینهٔ --pcm-input بالا آمده و PCM خام (s16le، ۱۶ کیلوهرتز، تک‌کاناله) می‌پذیرد؛ وگرنه فقط فایل webm می‌خواهد
 *    که این‌جا شناخته نمی‌شود → خطای روشن.
 *  • به هر پیام باینری صدا می‌فرستیم؛ پیام باینری خالی یعنی پایان صدا و سرور پس از پردازش باقی‌مانده
 *    پیام {"type":"ready_to_stop"} می‌فرستد.
 *  • نتیجه: JSON با lines (هر خط: text، start، end به شکل H:MM:SS.cc، speaker) و buffer_transcription. حالت full همهٔ خط‌های
 *    تا الان را دوباره می‌فرستد؛ پس خط‌های قبل از آخرین را نهایی می‌دانیم و آخرین خط + بافر نیمه‌کاره است.
 *
 * نتیجه‌ها روی نخ OkHttp می‌آیند ولی فقط در feed()/restart() (نخ کارگر موتور) به برنامه تحویل داده می‌شوند.
 * سرعت ارسال صدا حداکثر ۳ برابر زمان واقعی است تا سرور غرق نشود.
 */
class WlkAsrRecognizer(
    url: String,
    private val key: String,
    private val language: String,
    private val persian: Boolean,
    private val maxChars: Int
) : LiveRecognizer {

    override var listener: LiveRecognizer.Listener? = null

    private class Line(val start: Double, val end: Double, val text: String)

    private val wsUrl: String = buildUrl(url, language)
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private var socket: WebSocket? = null
    @Volatile private var gen = 0
    @Volatile private var configured = false
    @Volatile private var pcmOk = false
    @Volatile private var failure: String? = null
    @Volatile private var stopped = false
    @Volatile private var connBase = 0.0
    @Volatile private var lines: List<Line> = emptyList()
    @Volatile private var buffer = ""
    private var configLatch = CountDownLatch(1)
    private var stopLatch = CountDownLatch(1)
    private var emitted = 0
    private var totalSent = 0.0
    private var sentSec = 0.0
    private var t0 = 0L
    private var reconnects = 0

    companion object {
        private const val SPEED = 3.0

        fun buildUrl(url: String, language: String): String {
            val u = url.trim().trimEnd('/')
            val base = when {
                u.startsWith("http://", true) -> "ws://" + u.substring(7)
                u.startsWith("https://", true) -> "wss://" + u.substring(8)
                else -> u
            }.removeSuffix("/asr")
            val q = StringBuilder("mode=full")
            if (language.isNotBlank() && language != "auto") q.append("&language=").append(URLEncoder.encode(language, "UTF-8"))
            return "$base/asr?$q"
        }

        /** "H:MM:SS.cc" → ثانیه */
        fun parseTime(s: String): Double {
            val p = s.split(":")
            return try {
                when (p.size) {
                    3 -> p[0].toInt() * 3600 + p[1].toInt() * 60 + p[2].toDouble()
                    2 -> p[0].toInt() * 60 + p[1].toDouble()
                    else -> p[0].toDouble()
                }
            } catch (_: Exception) {
                0.0
            }
        }
    }

    // ─────────── اتصال ───────────

    private fun connect() {
        val g = ++gen
        configured = false
        pcmOk = false
        failure = null
        stopped = false
        configLatch = CountDownLatch(1)
        stopLatch = CountDownLatch(1)
        lines = emptyList()
        buffer = ""
        emitted = 0
        sentSec = 0.0
        t0 = 0L
        connBase = totalSent
        val req = Request.Builder().url(wsUrl).apply {
            if (key.isNotBlank()) header("Authorization", "Bearer $key")
        }.build()
        socket = client.newWebSocket(req, object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                if (g == gen) handle(text)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                if (g == gen) end()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (g == gen) end()
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (g == gen) {
                    failure = t.message ?: "connection failed"
                    end()
                }
            }
        })
    }

    private fun end() {
        stopped = true
        configLatch.countDown()
        stopLatch.countDown()
    }

    private fun handle(text: String) {
        val j = try {
            JSONObject(text)
        } catch (_: Exception) {
            return
        }
        when (j.optString("type")) {
            "config" -> {
                pcmOk = j.optBoolean("useAudioWorklet", false)
                configured = true
                configLatch.countDown()
                return
            }
            "ready_to_stop" -> {
                stopLatch.countDown()
                return
            }
            "error" -> {
                failure = j.optString("error", "error")
                end()
                return
            }
        }
        if (j.optString("status") == "error") {
            failure = j.optString("error", "error")
            end()
            return
        }
        val arr = j.optJSONArray("lines") ?: return
        val out = ArrayList<Line>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optInt("speaker", 0) == -2) continue
            val t = o.optString("text", "").trim()
            if (t.isEmpty()) continue
            out.add(Line(connBase + parseTime(o.optString("start")), connBase + parseTime(o.optString("end")), t))
        }
        lines = out
        buffer = j.optString("buffer_transcription", "").trim()
        reconnects = 0
    }

    private fun ensureSession() {
        if (socket != null && stopped) {
            if (++reconnects > 3) {
                throw IllegalStateException(failure ?: AppLangText.closed())
            }
            closeQuiet()
        }
        if (socket == null) connect()
        if (!configured) configLatch.await(10, TimeUnit.SECONDS)
        failure?.let { throw IllegalStateException(it) }
        if (!configured) throw IllegalStateException(AppLangText.noConfig())
        if (!pcmOk) throw IllegalStateException(AppLangText.needPcm())
    }

    // ─────────── صدا ───────────

    override fun feed(pcm: ShortArray) {
        ensureSession()
        val bytes = ByteArray(pcm.size * 2)
        for (i in pcm.indices) {
            val v = pcm[i].toInt()
            bytes[2 * i] = (v and 0xFF).toByte()
            bytes[2 * i + 1] = ((v shr 8) and 0xFF).toByte()
        }
        val ws = socket ?: return
        while (ws.queueSize() > 1_000_000L && !stopped) Thread.sleep(50)
        ws.send(bytes.toByteString())
        sentSec += pcm.size / 16_000.0
        totalSent += pcm.size / 16_000.0
        pace()
        drain(false)
    }

    /** سرعت ارسال را به [SPEED] برابر زمان واقعی محدود می‌کند. */
    private fun pace() {
        val now = System.currentTimeMillis()
        if (t0 == 0L) t0 = now
        val minElapsed = (sentSec / SPEED * 1000.0).toLong()
        val wait = minElapsed - (now - t0)
        if (wait > 0) Thread.sleep(min(wait, 1000L))
    }

    private fun drain(final: Boolean) {
        val ls = lines
        val upto = if (final) ls.size else ls.size - 1
        while (emitted < upto) {
            val l = ls[emitted]
            emitted++
            val out = SubtitleSegmenter.fromSegments(
                listOf(SubtitleSegmenter.Seg(l.start - connBase + connBase, max(l.end, l.start + 0.5), l.text)), maxChars, persian
            )
            if (out.isNotEmpty()) listener?.onFinal(out)
        }
        if (!final) {
            val last = if (emitted < ls.size) ls.last().text else ""
            val tail = (last + " " + buffer).trim()
            if (tail.isNotEmpty()) listener?.onPartial(tail)
        }
    }

    private fun closeQuiet() {
        try {
            socket?.close(1000, null)
        } catch (_: Throwable) {
        }
        socket = null
        gen++
    }

    /** پایان این بخش از صدا (پرش، پایان فیلم): باقی‌مانده را از سرور می‌گیریم و جلسه را می‌بندیم. */
    override fun restart() {
        val ws = socket
        if (ws != null && configured && pcmOk && failure == null && !stopped) {
            ws.send(ByteString.EMPTY)
            stopLatch.await(10, TimeUnit.SECONDS)
        }
        if (ws != null) drain(true)
        closeQuiet()
        totalSent = 0.0
        reconnects = 0
    }

    override fun abort() {
        try {
            socket?.cancel()
        } catch (_: Throwable) {
        }
    }

    override fun close() {
        closeQuiet()
    }
}

/** متن خطاهای دوزبانه برای کلاینت WhisperLiveKit. */
internal object AppLangText {
    fun closed() = com.example.persianfontkeyboard.AppLang.t("اتصال با سرور WhisperLiveKit قطع شد.", "The WhisperLiveKit connection was closed.")
    fun noConfig() = com.example.persianfontkeyboard.AppLang.t("سرور WhisperLiveKit پاسخ نداد.", "The WhisperLiveKit server didn't answer.")
    fun needPcm() = com.example.persianfontkeyboard.AppLang.t(
        "سرور WhisperLiveKit باید با گزینهٔ --pcm-input اجرا شود تا صدای خام بپذیرد.",
        "Start the WhisperLiveKit server with --pcm-input so it accepts raw audio."
    )
}
