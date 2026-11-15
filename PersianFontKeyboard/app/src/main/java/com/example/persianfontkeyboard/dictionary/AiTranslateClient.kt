package com.example.persianfontkeyboard.dictionary

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import com.example.persianfontkeyboard.AppLang

/**
 * ترجمه و خواندن متن با هوش مصنوعی. مثل تالار گفتگو، کلید هوش مصنوعی هرگز داخل اپ نیست:
 * اپ فقط درخواست را همراه توکن ورود Firebase به سرور می‌فرستد (فایل server/api/translate-ai.js).
 */
object AiTranslateClient {
    private const val URL_AI = "https://dabire-email-server.vercel.app/api/translate-ai"

    class AiWord(val src: String, val fa: String, val en: String, val phonetic: String)

    /** text = متنی که هوش مصنوعی از تصویر خوانده (برای حالت تصویر)؛ translation = ترجمهٔ فارسی کل متن. */
    class AiResult(val text: String, val translation: String, val words: List<AiWord>, val note: String)

    suspend fun translateText(text: String, scriptTitle: String, known: List<Pair<String, String>>): AiResult {
        val body = JSONObject()
            .put("mode", "text")
            .put("text", text.take(2000))
            .put("script", scriptTitle)
            .put("target", "fa")
        val arr = JSONArray()
        for ((s, f) in known.take(60)) arr.put(JSONObject().put("src", s).put("fa", f))
        body.put("known", arr)
        return call(body)
    }

    /** تصویر JPEG (حداکثر حدود ۱ مگابایت) را می‌خواند و ترجمه می‌کند. */
    suspend fun readImage(jpeg: ByteArray, scriptTitle: String): AiResult {
        val body = JSONObject()
            .put("mode", "image")
            .put("image", Base64.encodeToString(jpeg, Base64.NO_WRAP))
            .put("script", scriptTitle)
            .put("target", "fa")
        return call(body)
    }

    /**
     * گفتار (صدای کوتاه، حداکثر حدود ۱٫۵ مگابایت) را با هوش مصنوعی به متن برمی‌گرداند؛ متن در AiResult.text است.
     * سرور باید حالت «audio» را پشتیبانی کند (راهنما: docs/STT_AI_SERVER.md).
     */
    suspend fun transcribeAudio(audio: ByteArray, mime: String, language: String): AiResult {
        val body = JSONObject()
            .put("mode", "audio")
            .put("audio", Base64.encodeToString(audio, Base64.NO_WRAP))
            .put("mime", mime)
            .put("language", language)
            .put("target", "fa")
        return call(body)
    }

    private suspend fun call(body: JSONObject): AiResult = withContext(Dispatchers.IO) {
        if (!AppFeatures.aiEnabled()) throw IllegalStateException(AppLang.t("هوش مصنوعی توسط مدیر برنامه موقتاً خاموش شده است.", "The AI has been temporarily turned off by the app admin."))
        val user = AuthRepository.currentUser()
            ?: throw IllegalStateException(AppLang.t("برای استفاده از هوش مصنوعی ابتدا وارد حساب شوید.", "To use the AI, first sign in."))
        val token = user.getIdToken(false).await().token
            ?: throw IllegalStateException(AppLang.t("توکن ورود در دسترس نیست.", "The sign-in token isn't available."))
        val conn = (URL(URL_AI).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 60_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Authorization", "Bearer $token")
        }
        try {
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
            val txt = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val msg = try { JSONObject(txt).optString("error") } catch (_: Exception) { "" }
                throw IllegalStateException(msg.ifBlank { AppLang.t("خطای سرور هوش مصنوعی (کد $code)", "AI server error (code $code)") })
            }
            parse(txt)
        } finally {
            conn.disconnect()
        }
    }

    private fun parse(txt: String): AiResult {
        val o = try { JSONObject(txt) } catch (_: Exception) {
            throw IllegalStateException(AppLang.t("پاسخ هوش مصنوعی خوانده نشد.", "The AI response couldn't be read."))
        }
        val words = ArrayList<AiWord>()
        val arr = o.optJSONArray("words")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val w = arr.optJSONObject(i) ?: continue
                words.add(
                    AiWord(
                        w.optString("src"), w.optString("fa"), w.optString("en"), w.optString("phonetic")
                    )
                )
            }
        }
        return AiResult(o.optString("text"), o.optString("translation"), words, o.optString("note"))
    }
}
