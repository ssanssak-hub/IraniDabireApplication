package com.example.persianfontkeyboard.dictionary

import android.content.Context
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import com.example.persianfontkeyboard.AppLang
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.net.URLEncoder
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * موتورهای گفتار عصبی «موتور گفتار» (جایگزین موتور گوشی):
 *  ▪ Microsoft Edge TTS (رایگان، بدون کلید، نیازمند اینترنت): صداهای fa-IR-DilaraNeural و fa-IR-FaridNeural.
 *  ▪ Piper (مثلاً با صدای فارسی) و XTTS (مثلاً با مدل ParsVoice): از راه سرور HTTP روی گوشی (Termux)،
 *    رایانهٔ خودتان در شبکهٔ محلی یا هر سرور دلخواه.
 *
 * همهٔ متدهای [synth] مسدودکننده‌اند و باید روی نخ پس‌زمینه صدا زده شوند. خروجی همیشه فایل WAV است تا با بقیهٔ
 * مسیر موتور گفتار (افکت صدا، ساخت فایل صوتی واژه، مقایسهٔ تلفظ) یکی باشد.
 */
object NeuralTts {

    // ───────────────────────────── Edge TTS ─────────────────────────────
    private const val EDGE_TOKEN = "6A5AA1D4EAFF4E9FB37E23D68491D6F4"
    // نسخهٔ Chromium فقط اعلام می‌شود و سرور مقدار آن را نمی‌سنجد؛ مهم پیشوندِ «2-» است که قالب توکن را مشخص می‌کند
    // (با «1-» یا بدون پیشوند، 403 می‌دهد). اگر باز هم همه‌چیز 403 شد، احتمالاً الگوریتم توکن دوباره عوض شده: EdgeGec را با edge-tts به‌روز کنید.
    private const val EDGE_VERSION = "143.0.3650.75"
    private const val EDGE_GEC_PREFIX = "2-"
    private const val EDGE_WSS = "wss://speech.platform.bing.com/consumer/speech/synthesize/readaloud/edge/v1"
    private const val EDGE_CHUNK_CHARS = 1500   // پیام SSML بیش از ~۴ کیلوبایت رد می‌شود؛ متن بلند تکه‌تکه فرستاده می‌شود

    /** (نام صدا، عنوان) صداهای فارسی Edge. */
    val EDGE_VOICES = listOf(
        "fa-IR-DilaraNeural" to AppLang.t("دلارا (زن)", "Dilara (female)"),
        "fa-IR-FaridNeural" to AppLang.t("فرید (مرد)", "Farid (male)")
    )

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    /** سرورهای Piper/XTTS روی CPU می‌توانند کند باشند. */
    private val httpSlow: OkHttpClient by lazy { http.newBuilder().readTimeout(120, TimeUnit.SECONDS).build() }

    /** اختلاف ساعت گوشی با سرور مایکروسافت (ثانیه)؛ پس از اولین 403 خودکار اصلاح می‌شود. */
    @Volatile private var edgeSkewSec = 0L

    /** صدای عصبی Edge برای یک برنامهٔ خواندن: فارسی ← صدای انتخاب‌شده، لاتین ← صدای پیش‌فرض همان زبان. */
    fun edgeVoiceFor(chosenFarsi: String, plan: SpeechSettings.Plan): String =
        if (plan.voice.startsWith("edge:")) plan.voice.removePrefix("edge:")
        else if (plan.farsi) chosenFarsi.ifBlank { EDGE_VOICES[0].first } else when (plan.langTag) {
            "de" -> "de-DE-KatjaNeural"
            "it" -> "it-IT-ElsaNeural"
            "es" -> "es-ES-ElviraNeural"
            else -> "en-US-AriaNeural"
        }

    /**
     * توکن Sec-MS-GEC نسخهٔ ۲ (از اکتبر ۲۰۲۶ اجباری است؛ نسخهٔ ۱ با HTTP 403 رد می‌شود).
     * فرم: «‹۱۶ هگز›-‹۶۴ هگز›» با حروف بزرگ؛ جزئیات در [EdgeGec].
     */
    fun edgeSecGec(unixSeconds: Long): String = EdgeGec.token(EDGE_TOKEN, unixSeconds)

    private fun xmlEscape(s: String): String = s
        .replace(Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F]"), " ")
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        .replace("\"", "&quot;").replace("'", "&apos;")

    /** سرعت ۱.۰ = «+۰٪»؛ زیر و بمی ۱.۰ = «+۰Hz» (هر ۰٫۰۱ ≈ ۰٫۵Hz). */
    fun edgeSsml(text: String, voice: String, rate: Float, pitch: Float): String {
        val r = Math.round((rate - 1f) * 100)
        val p = Math.round((pitch - 1f) * 50)
        val rs = String.format(Locale.ROOT, "%+d%%", r)
        val ps = String.format(Locale.ROOT, "%+dHz", p)
        return "<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' xml:lang='en-US'>" +
            "<voice name='$voice'><prosody pitch='$ps' rate='$rs' volume='+0%'>${xmlEscape(text)}</prosody></voice></speak>"
    }

    /** متن بلند را در مرز جمله/فاصله به تکه‌های حداکثر [max] نویسه‌ای می‌شکند. */
    fun splitText(text: String, max: Int = EDGE_CHUNK_CHARS): List<String> {
        val t = text.trim()
        if (t.length <= max) return if (t.isEmpty()) emptyList() else listOf(t)
        val out = ArrayList<String>()
        var rest = t
        while (rest.length > max) {
            val window = rest.substring(0, max)
            // اول پایان جمله (نه نقطهٔ وسط عدد)، بعد ویرگول یا فاصله
            var cut = window.indices.lastOrNull { window[it] in ".!?؟\n" && rest[it + 1].isWhitespace() } ?: -1
            if (cut < max / 3) cut = window.lastIndexOfAny(charArrayOf('،', ',', ' ', '\n'))
            // نویسهٔ دوجایگاهی از وسط بریده نشود
            if (cut < max / 3) cut = if (Character.isHighSurrogate(window[max - 1])) max - 2 else max - 1
            out += rest.substring(0, cut + 1).trim()
            rest = rest.substring(cut + 1).trim()
        }
        if (rest.isNotEmpty()) out += rest
        return out.filter { it.isNotEmpty() }
    }

    private fun edgeStamp(): String {
        val f = SimpleDateFormat("EEE MMM dd yyyy HH:mm:ss", Locale.US)
        f.timeZone = TimeZone.getTimeZone("UTC")
        return f.format(Date()) + " GMT+0000 (Coordinated Universal Time)"
    }

    private class EdgeOutcome(val ok: Boolean, val error: String?, val serverDate: Date?, val forbidden: Boolean)

    /** یک تکهٔ متن را می‌فرستد و MP3 دریافتی را به [sink] می‌نویسد. */
    private fun edgeChunk(ssml: String, sink: OutputStream): EdgeOutcome {
        val latch = CountDownLatch(1)
        val outcome = AtomicReference<EdgeOutcome>()
        val gotAudio = AtomicBoolean(false)
        val finished = AtomicBoolean(false)
        fun finish(o: EdgeOutcome) {
            if (finished.compareAndSet(false, true)) {
                outcome.set(o)
                latch.countDown()
            }
        }
        val major = EDGE_VERSION.substringBefore('.')
        val gec = edgeSecGec(System.currentTimeMillis() / 1000 + edgeSkewSec)
        val url = "$EDGE_WSS?TrustedClientToken=$EDGE_TOKEN&Sec-MS-GEC=$gec&Sec-MS-GEC-Version=$EDGE_GEC_PREFIX$EDGE_VERSION" +
            "&ConnectionId=${UUID.randomUUID().toString().replace("-", "")}"
        val muid = UUID.randomUUID().toString().replace("-", "").uppercase(Locale.ROOT)
        val req = Request.Builder().url(url)
            .header("Pragma", "no-cache")
            .header("Cache-Control", "no-cache")
            .header("Origin", "chrome-extension://jdiccldimpdaibmpdkjnbmckianbfold")
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$major.0.0.0 Safari/537.36 Edg/$major.0.0.0")
            .header("Accept-Language", "en-US,en;q=0.9")
            .header("Cookie", "muid=$muid;")
            .build()
        val ws = http.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send(
                    "X-Timestamp:${edgeStamp()}\r\nContent-Type:application/json; charset=utf-8\r\nPath:speech.config\r\n\r\n" +
                        "{\"context\":{\"synthesis\":{\"audio\":{\"metadataoptions\":{\"sentenceBoundaryEnabled\":\"false\"," +
                        "\"wordBoundaryEnabled\":\"false\"},\"outputFormat\":\"audio-24khz-48kbitrate-mono-mp3\"}}}}\r\n"
                )
                webSocket.send(
                    "X-RequestId:${UUID.randomUUID().toString().replace("-", "")}\r\nContent-Type:application/ssml+xml\r\n" +
                        "X-Timestamp:${edgeStamp()}Z\r\nPath:ssml\r\n\r\n$ssml"
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (text.contains("Path:turn.end")) {
                    webSocket.close(1000, null)
                    finish(
                        if (gotAudio.get()) EdgeOutcome(true, null, null, false)
                        else EdgeOutcome(false, AppLang.t("Edge صدایی برنگرداند.", "Edge returned no audio."), null, false)
                    )
                }
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                if (bytes.size < 2) return
                val headerLen = ((bytes[0].toInt() and 0xFF) shl 8) or (bytes[1].toInt() and 0xFF)
                val start = 2 + headerLen
                if (start > bytes.size) return
                if (!bytes.substring(2, start).utf8().contains("Path:audio")) return
                val audio = bytes.substring(start)
                if (audio.size > 0) {
                    try {
                        sink.write(audio.toByteArray())
                        gotAudio.set(true)
                    } catch (e: Exception) {
                        finish(EdgeOutcome(false, e.message, null, false))
                        webSocket.cancel()
                    }
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val forbidden = response?.code == 403
                val date = try { response?.headers?.getDate("Date") } catch (_: Exception) { null }
                finish(
                    EdgeOutcome(
                        false,
                        if (forbidden) AppLang.t(
                            "Edge TTS خطای HTTP 403 داد (مایکروسافت قانون توکن را عوض کرده یا ساعت گوشی بسیار غلط است). برنامه را به‌روز کنید؛ تا آن موقع با موتور گوشی خوانده می‌شود.",
                            "Edge TTS returned HTTP 403 (Microsoft changed its token rule, or the phone clock is badly wrong). Update the app; meanwhile the phone engine reads instead."
                        ) else (t.message ?: t.javaClass.simpleName),
                        date, forbidden
                    )
                )
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                finish(EdgeOutcome(false, AppLang.t("اتصال Edge بسته شد.", "The Edge connection closed."), null, false))
            }
        })
        if (!latch.await(40, TimeUnit.SECONDS)) {
            ws.cancel()
            finish(EdgeOutcome(false, AppLang.t("Edge پاسخ نداد (زمان تمام شد).", "Edge didn't answer (timed out)."), null, false))
        }
        return outcome.get()
    }

    private fun edgeSynth(plan: SpeechSettings.Plan, voice: String, rate: Float, pitch: Float, outMp3: File): String? {
        val chunks = splitText(plan.text)
        if (chunks.isEmpty()) return AppLang.t("متنی برای خواندن نیست.", "There's no text to read.")
        FileOutputStream(outMp3).use { sink ->
            for (c in chunks) {
                val ssml = edgeSsml(c, voice, rate, pitch)
                // هر تکه جدا جمع می‌شود تا تلاش دوباره صدای نصفه در فایل نگذارد
                var buf = java.io.ByteArrayOutputStream()
                var o = edgeChunk(ssml, buf)
                if (!o.ok && o.forbidden) {
                    // ساعت گوشی با سرور فرق دارد: اختلاف را از هدر Date می‌خوانیم و یک بار دوباره می‌فرستیم
                    o.serverDate?.let { edgeSkewSec = it.time / 1000 - System.currentTimeMillis() / 1000 }
                    buf = java.io.ByteArrayOutputStream()
                    o = edgeChunk(ssml, buf)
                } else if (!o.ok) {
                    // قطع لحظه‌ای اینترنت: یک بار دیگر
                    buf = java.io.ByteArrayOutputStream()
                    o = edgeChunk(ssml, buf)
                }
                if (!o.ok) return o.error ?: AppLang.t("خطا در Edge TTS.", "Edge TTS error.")
                buf.writeTo(sink)
            }
        }
        return null
    }

    // ───────────────────────────── Piper / XTTS (سرور HTTP) ─────────────────────────────

    fun jsonStr(s: String): String {
        val sb = StringBuilder("\"")
        for (ch in s) when {
            ch == '"' -> sb.append("\\\"")
            ch == '\\' -> sb.append("\\\\")
            ch == '\n' -> sb.append("\\n")
            ch == '\r' -> sb.append("\\r")
            ch == '\t' -> sb.append("\\t")
            ch < ' ' -> sb.append(String.format(Locale.ROOT, "\\u%04x", ch.code))
            else -> sb.append(ch)
        }
        return sb.append('"').toString()
    }

    /** Piper: اگر نشانی «{text}» داشته باشد GET با جایگزینی متن؛ وگرنه POST با JSON {"text", "voice"?, "length_scale"}. */
    fun piperRequest(url: String, text: String, voice: String, rate: Float): Request {
        val u = url.trim()
        if (u.contains("{text}")) {
            return Request.Builder().url(u.replace("{text}", URLEncoder.encode(text, "UTF-8"))).get().build()
        }
        val sb = StringBuilder("{\"text\":").append(jsonStr(text))
        if (voice.isNotBlank()) sb.append(",\"voice\":").append(jsonStr(voice.trim()))
        sb.append(",\"length_scale\":").append(String.format(Locale.ROOT, "%.3f", 1f / rate.coerceIn(0.25f, 4f))).append('}')
        return Request.Builder().url(u).post(sb.toString().toRequestBody("application/json".toMediaType())).build()
    }

    /** XTTS (xtts-api-server): POST {base}/tts_to_audio/ با {"text","speaker_wav","language","speed"}. */
    fun xttsRequest(url: String, text: String, speaker: String, lang: String, rate: Float): Request {
        var u = url.trim().trimEnd('/')
        // فقط میزبان (بدون مسیر) داده شده؟ مسیر پیش‌فرض سرور را اضافه کن؛ وگرنه نشانی کاربر همان‌طور که هست
        if (Regex("^https?://[^/]+$").matches(u)) u += "/tts_to_audio/"
        val sb = StringBuilder("{\"text\":").append(jsonStr(text))
        if (speaker.isNotBlank()) sb.append(",\"speaker_wav\":").append(jsonStr(speaker.trim()))
        sb.append(",\"language\":").append(jsonStr(lang))
        sb.append(",\"speed\":").append(String.format(Locale.ROOT, "%.2f", rate.coerceIn(0.25f, 4f))).append('}')
        return Request.Builder().url(u).post(sb.toString().toRequestBody("application/json".toMediaType())).build()
    }

    private class AudioResult(val error: String?, val code: Int)

    /** اگر نشانی به خود گوشی اشاره کند (127.0.0.1 / localhost)، راهنمای رایج را می‌دهد. */
    private fun hostHint(url: String): String =
        if (Regex("^https?://(127\\.0\\.0\\.1|localhost|\\[::1\\])(:|/|$)", RegexOption.IGNORE_CASE).containsMatchIn(url.trim()))
            AppLang.t(
                " (۱۲۷٫۰٫۰٫۱ یعنی خود گوشی. اگر سرور روی رایانه است، نشانی IP رایانه را بنویسید، مثلاً http://192.168.1.10:5000، و گوشی و رایانه به یک وای‌فای وصل باشند؛ اگر در Termux اجرا می‌شود، خود سرور باید روشن باشد.)",
                " (127.0.0.1 means this phone itself. If the server runs on a computer, enter the computer's IP address, e.g. http://192.168.1.10:5000, with both on the same Wi-Fi; if it runs in Termux, the server itself must be running.)"
            )
        else ""

    private fun httpAudio(req: Request, out: File): AudioResult {
        try {
            httpSlow.newCall(req).execute().use { r ->
                if (!r.isSuccessful) {
                    val snippet = try { r.body.string().orEmpty().replace(Regex("\\s+"), " ").trim().take(160) } catch (_: Exception) { "" }
                    val msg = AppLang.t("سرور گفتار خطا داد (HTTP ${r.code}).", "The speech server returned an error (HTTP ${r.code}).") +
                        (if (snippet.isNotEmpty()) " — $snippet" else "")
                    return AudioResult(msg, r.code)
                }
                val body = r.body ?: return AudioResult(AppLang.t("سرور گفتار پاسخ خالی داد.", "The speech server sent an empty reply."), r.code)
                FileOutputStream(out).use { body.byteStream().copyTo(it) }
            }
        } catch (e: Exception) {
            return AudioResult(
                AppLang.t("اتصال به سرور گفتار نشد: ", "Couldn't reach the speech server: ") +
                    (e.message ?: e.javaClass.simpleName) + hostHint(req.url.toString()),
                -1
            )
        }
        return if (out.length() > 44) AudioResult(null, 200)
        else AudioResult(AppLang.t("سرور گفتار صدایی نفرستاد.", "The speech server sent no audio."), 200)
    }

    private fun piperServer(ctx: Context, plan: SpeechSettings.Plan, rate: Float, raw: File): String? {
        val url = SpeechSettings.piperUrl(ctx)
        if (badUrl(url)) return AppLang.t("نشانی سرور Piper درست نیست.", "The Piper server address isn't valid.")
        return httpAudio(piperRequest(url, plan.text, SpeechSettings.piperVoice(ctx), rate), raw).error
    }

    /** نام نخستین صدای مرجع روی سرور XTTS (xtts-api-server: /speakers_list یا /speakers)؛ null = پیدا نشد. */
    private fun xttsFirstSpeaker(url: String): String? {
        val base = Regex("^(https?://[^/]+)").find(url.trim())?.groupValues?.get(1) ?: return null
        for (path in listOf("/speakers_list", "/speakers")) {
            try {
                http.newCall(Request.Builder().url(base + path).get().build()).execute().use { r ->
                    if (!r.isSuccessful) return@use
                    val arr = org.json.JSONArray(r.body.string().orEmpty())
                    for (i in 0 until arr.length()) {
                        val v = arr.opt(i)
                        val name = when (v) {
                            is String -> v
                            is org.json.JSONObject -> v.optString("name").ifBlank { v.optString("voice_id") }
                            else -> ""
                        }
                        if (name.isNotBlank()) return name
                    }
                }
            } catch (_: Exception) { }
        }
        return null
    }

    private fun xttsServer(ctx: Context, plan: SpeechSettings.Plan, rate: Float, raw: File): String? {
        val url = SpeechSettings.xttsUrl(ctx)
        if (badUrl(url)) return AppLang.t("نشانی سرور XTTS درست نیست.", "The XTTS server address isn't valid.")
        val lang = SpeechSettings.xttsLang(ctx).ifBlank { plan.langTag }
        val speaker = if (plan.voice.startsWith("xtts:")) plan.voice.removePrefix("xtts:") else SpeechSettings.xttsSpeaker(ctx)
        var res = httpAudio(xttsRequest(url, plan.text, speaker, lang, rate), raw)
        val bareHost = Regex("^https?://[^/]+/?$").matches(url.trim())
        // برخی سرورها مسیر را بدون «/» پایانی می‌خواهند
        if (res.error != null && bareHost && (res.code == 404 || res.code == 405)) {
            res = httpAudio(xttsRequest(url.trim().trimEnd('/') + "/tts_to_audio", plan.text, speaker, lang, rate), raw)
        }
        // xtts-api-server فیلد speaker_wav را اجباری می‌داند؛ اگر کاربر چیزی ننوشته، نخستین صدای سرور را برمی‌داریم
        if (res.error != null && speaker.isBlank() && res.code in intArrayOf(400, 404, 422, 500)) {
            val first = xttsFirstSpeaker(url)
            if (first != null) {
                res = httpAudio(xttsRequest(url, plan.text, first, lang, rate), raw)
            } else {
                return res.error + "\n" + AppLang.t(
                    "نام «صدای مرجع» (speaker_wav) را در تنظیمات XTTS بنویسید؛ بیشتر سرورها بدون آن کار نمی‌کنند.",
                    "Enter the “Reference voice” (speaker_wav) name in the XTTS settings; most servers don't work without it."
                )
            }
        }
        return res.error
    }

    /** تست سادهٔ دسترسی به سرور (برای دکمهٔ «آزمایش اتصال»)؛ مسدودکننده است. */
    fun ping(url: String): String {
        if (badUrl(url)) return AppLang.t("نشانی درست نیست؛ باید با http:// یا https:// شروع شود.", "The address isn't valid; it must start with http:// or https://.")
        return try {
            val c = http.newBuilder().connectTimeout(6, TimeUnit.SECONDS).readTimeout(8, TimeUnit.SECONDS).build()
            c.newCall(Request.Builder().url(url.trim().replace("{text}", "test")).get().build()).execute().use { r ->
                AppLang.t("✅ سرور پاسخ داد (HTTP ${r.code}). اتصال برقرار است.", "✅ The server answered (HTTP ${r.code}). The connection works.")
            }
        } catch (e: Exception) {
            "❌ " + AppLang.t("اتصال برقرار نشد: ", "Couldn't connect: ") + (e.message ?: e.javaClass.simpleName) + hostHint(url)
        }
    }

    /** Piper طبق حالت انتخاب‌شده: آفلاین روی گوشی، سرور، یا خودکار (اول آفلاین). خروجی به [raw]. */
    private fun piperSynth(ctx: Context, plan: SpeechSettings.Plan, rate: Float, raw: File): String? {
        return when (SpeechSettings.piperMode(ctx)) {
            SpeechSettings.PIPER_OFFLINE -> PiperLocal.synth(ctx, plan.text, rate, raw)
            SpeechSettings.PIPER_ONLINE -> piperServer(ctx, plan, rate, raw)
            else -> {
                PiperLocal.ensureBundled(ctx)
                if (PiperLocal.ready(ctx)) {
                    val e = PiperLocal.synth(ctx, plan.text, rate, raw)
                    if (e == null) null
                    else {
                        // آفلاین نشد؛ اگر سرور هم تنظیم شده امتحان می‌کنیم
                        raw.delete()
                        piperServer(ctx, plan, rate, raw)?.let { e + "\n" + it }
                    }
                } else {
                    piperServer(ctx, plan, rate, raw)?.let {
                        it + "\n" + AppLang.t(
                            "برای کار کردن بدون سرور، مدل صدای Piper را روی گوشی نصب کنید («موتور گفتار» ← Piper ← دانلود مدل).",
                            "To work without a server, install the Piper voice model on the phone (“Speech engine” → Piper → download model)."
                        )
                    }
                }
            }
        }
    }

    // ───────────────────────────── نقطهٔ ورود ─────────────────────────────

    /** پیامی برای «خطای نشانی»؛ فقط http/https معتبر است. */
    fun badUrl(url: String): Boolean = !Regex("^https?://\\S+$").matches(url.trim())

    /**
     * متن [plan] را با موتور عصبی انتخاب‌شده می‌سازد و در [out] (WAV) می‌نویسد. null = موفق، وگرنه پیام خطا.
     * مسدودکننده است؛ روی نخ پس‌زمینه صدا بزنید.
     */
    fun synth(ctx: Context, plan: SpeechSettings.Plan, rate: Float, pitch: Float, out: File): String? {
        val dir = out.parentFile
        try { dir?.mkdirs() } catch (_: Exception) { }
        val raw = File(dir, "neural_${System.nanoTime()}.bin")
        try {
            val err = when (SpeechSettings.backend(ctx)) {
                SpeechSettings.BACKEND_EDGE ->
                    edgeSynth(plan, edgeVoiceFor(SpeechSettings.edgeVoice(ctx), plan), rate, pitch, raw)
                SpeechSettings.BACKEND_PIPER -> piperSynth(ctx, plan, rate, raw)
                SpeechSettings.BACKEND_XTTS -> xttsServer(ctx, plan, rate, raw)
                else -> AppLang.t("موتور عصبی انتخاب نشده است.", "No neural engine is selected.")
            }
            if (err != null) return err
            return toWav(raw, out)
        } catch (e: Exception) {
            return e.message ?: AppLang.t("ساخت صدا ناموفق بود.", "Creating the audio failed.")
        } finally {
            raw.delete()
        }
    }

    /** هر خروجی (MP3 از Edge، WAV از سرورها) به WAV تک‌کاناله ۱۶بیتی تبدیل می‌شود؛ ورودی به‌جای نام فایل از روی محتوا شناخته می‌شود. */
    private fun toWav(inp: File, out: File): String? {
        val q = { s: String -> "'" + s.replace("'", "'\\''") + "'" }
        val s = FFmpegKit.execute("-y -i ${q(inp.absolutePath)} -vn -ac 1 -c:a pcm_s16le ${q(out.absolutePath)}")
        return if (ReturnCode.isSuccess(s.returnCode) && out.length() > 44) null
        else {
            out.delete()
            AppLang.t("تبدیل صدا به WAV ناموفق بود.", "Converting the audio to WAV failed.")
        }
    }
}
