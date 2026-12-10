package com.example.persianfontkeyboard.translate

import android.content.Context
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.SubtitleSegmenter
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

/** یک مدل گفتاری اضافه که کاربر نصب/تنظیم کرده: مدل sherpa-onnx روی گوشی، یا سرویس/سرور (REST شبیه OpenAI یا WebSocket مثل WhisperLiveKit). */
sealed class ExtAsr(val id: String, val title: String) {
    class Sherpa(val entry: SherpaModels.Entry) : ExtAsr("sherpa:" + entry.id, "⚡ " + entry.title)

    class Http(val url: String, val key: String, val model: String) :
        ExtAsr(
            HTTP_ID,
            "☁ " + (if (isWebSocket(url)) "WhisperLiveKit" else model) + " (" + url.substringAfter("://").substringBefore('/') + ")"
        )

    companion object {
        const val HTTP_ID = "http:openai"

        /** آدرس ws:// یا wss:// یعنی سرور WhisperLiveKit (WebSocket)؛ بقیه REST شبیه OpenAI. */
        fun isWebSocket(url: String): Boolean = url.trim().lowercase().let { it.startsWith("ws://") || it.startsWith("wss://") }
    }
}

object ExtAsrRegistry {
    /** مدل‌های اضافی قابل استفاده همین الان (sherpa فقط وقتی کتابخانه‌اش در بیلد باشد). */
    fun installed(ctx: Context): List<ExtAsr> {
        val out = ArrayList<ExtAsr>()
        if (SherpaModels.runtimeAvailable()) SherpaModels.installed(ctx).forEach { out.add(ExtAsr.Sherpa(it)) }
        val url = LiveTranslateSettings.httpAsrUrl(ctx)
        val model = LiveTranslateSettings.httpAsrModel(ctx)
        // برای WebSocket نام مدل لازم نیست (سرور خودش مدل را می‌داند)
        if (url.isNotBlank() && (ExtAsr.isWebSocket(url) || model.isNotBlank())) {
            out.add(ExtAsr.Http(url, LiveTranslateSettings.httpAsrKey(ctx), model))
        }
        return out
    }

    fun byId(ctx: Context, id: String): ExtAsr? =
        if (id.startsWith("sherpa:") || id == ExtAsr.HTTP_ID) installed(ctx).firstOrNull { it.id == id } else null
}

/**
 * تشخیص گفتار با یک سرویس/سرور: اگر آدرس با ws:// یا wss:// شروع شود از [WlkAsrRecognizer] (WhisperLiveKit)،
 * وگرنه از [RestAsrRecognizer] (مسیر /audio/transcriptions شبیه OpenAI) استفاده می‌شود.
 * توجه: صدای فیلم از گوشی به آن سرویس فرستاده می‌شود و ممکن است هزینه داشته باشد.
 */
class HttpAsrRecognizer(
    url: String,
    key: String,
    model: String,
    language: String,
    persian: Boolean,
    maxChars: Int
) : LiveRecognizer {

    private val impl: LiveRecognizer =
        if (ExtAsr.isWebSocket(url)) WlkAsrRecognizer(url, key, language, persian, maxChars)
        else RestAsrRecognizer(url, key, model, language, persian, maxChars)

    override var listener: LiveRecognizer.Listener?
        get() = impl.listener
        set(v) {
            impl.listener = v
        }

    override fun feed(pcm: ShortArray) = impl.feed(pcm)
    override fun restart() = impl.restart()
    override fun abort() = impl.abort()
    override fun close() = impl.close()
}

/** تشخیص گفتار با سرویسی که مسیر /audio/transcriptions شبیه OpenAI دارد (GPT-4o Transcribe، Groq، سرور محلی Whisper، بخش REST در WhisperLiveKit …). */
class RestAsrRecognizer(
    url: String,
    private val key: String,
    private val model: String,
    private val language: String,
    private val persian: Boolean,
    private val maxChars: Int
) : LiveRecognizer {

    override var listener: LiveRecognizer.Listener? = null

    private val endpoint: String = url.trim().trimEnd('/').let { if (it.endsWith("/audio/transcriptions")) it else "$it/audio/transcriptions" }
    private val chunker = EnergyChunker()
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).writeTimeout(60, TimeUnit.SECONDS).build()
    @Volatile private var call: okhttp3.Call? = null
    private var failures = 0

    override fun feed(pcm: ShortArray) {
        chunker.push(pcm)
        while (true) {
            val c = chunker.poll() ?: break
            transcribe(c)
        }
    }

    override fun restart() {
        chunker.drain()?.let { transcribe(it) }
        chunker.reset()
        chunker.resetClock()
    }

    override fun abort() {
        call?.cancel()
    }

    private fun fail(msg: String) {
        failures++
        if (failures >= 5) {
            throw IllegalStateException(AppLang.t("سرویس تشخیص گفتار پاسخ نداد: ", "The speech service isn't responding: ") + msg)
        }
    }

    private fun transcribe(c: EnergyChunker.Chunk) {
        if (!c.hasSpeech) return
        val form = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("model", model)
            .addFormDataPart("response_format", "json")
        if (language.isNotBlank() && language != "auto") form.addFormDataPart("language", language)
        form.addFormDataPart("file", "audio.wav", wav(c.pcm).toRequestBody("audio/wav".toMediaType()))
        val req = Request.Builder().url(endpoint).post(form.build()).apply {
            if (key.isNotBlank()) header("Authorization", "Bearer $key")
        }.build()
        val text: String = try {
            val cl = client.newCall(req)
            call = cl
            cl.execute().use { r ->
                if (!r.isSuccessful) {
                    fail("HTTP ${r.code}")
                    return
                }
                JSONObject(r.body?.string().orEmpty()).optString("text", "").trim()
            }
        } catch (e: IOException) {
            if (call?.isCanceled() == true) return
            fail(e.message ?: "network")
            return
        }
        failures = 0
        if (text.isEmpty()) return
        val start = c.startSample.toDouble() / 16_000.0
        val end = start + c.pcm.size.toDouble() / 16_000.0
        val lines = SubtitleSegmenter.fromSegments(listOf(SubtitleSegmenter.Seg(start, end, text)), maxChars, persian)
        if (lines.isNotEmpty()) listener?.onFinal(lines)
    }

    /** PCM ۱۶ بیتی تک‌کانالهٔ ۱۶ کیلوهرتز → فایل WAV. */
    private fun wav(pcm: ShortArray): ByteArray {
        val dataLen = pcm.size * 2
        val o = ByteArrayOutputStream(44 + dataLen)
        fun i32(v: Int) { o.write(v and 0xFF); o.write((v shr 8) and 0xFF); o.write((v shr 16) and 0xFF); o.write((v shr 24) and 0xFF) }
        fun i16(v: Int) { o.write(v and 0xFF); o.write((v shr 8) and 0xFF) }
        o.write("RIFF".toByteArray()); i32(36 + dataLen); o.write("WAVE".toByteArray())
        o.write("fmt ".toByteArray()); i32(16); i16(1); i16(1); i32(16_000); i32(32_000); i16(2); i16(16)
        o.write("data".toByteArray()); i32(dataLen)
        for (s in pcm) i16(s.toInt())
        return o.toByteArray()
    }

    override fun close() {
        call?.cancel()
    }
}
