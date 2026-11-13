package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.dictionary.AuthRepository
import com.example.persianfontkeyboard.dictionary.GithubConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * «ترجمهٔ آنلاین تقریبی» برای «ترجمه زنده».
 *
 * متن از راه همان Cloudflare Worker برنامه (action = translate-ancient) به یک مدل زبانی فرستاده می‌شود؛
 * هیچ کلیدی در اپ نیست و Worker توکن ورود Firebase کاربر را بررسی می‌کند.
 * نتیجه ترجمهٔ ماشینی، تقریبی و بدون منبع است و ممکن است غلط باشد؛ برای همین جدا و با هشدار نمایش داده می‌شود.
 */
object OnlineTranslator {

    private const val MAX_CHARS = 400

    data class Result(val persian: String, val english: String, val confidence: String)

    suspend fun translate(text: String, script: AncientScript, languageName: String): Result {
        val user = AuthRepository.currentUser()
            ?: throw IllegalStateException(AppLang.t("برای ترجمهٔ آنلاین ابتدا وارد حساب شوید.", "For online translation, first sign in."))
        val token = user.getIdToken(false).await().token
            ?: throw IllegalStateException(AppLang.t("توکن ورود دریافت نشد؛ دوباره وارد حساب شوید.", "The sign-in token wasn't received; sign in again."))
        val translit = try {
            ScriptReverse.reverse(text, script).latin.let {
                // حرف‌های دقیق دبیره ایرانی (yˠ ʌ d͡z ...) برای ترجمه به حرف معمولی برمی‌گردند
                if (script == AncientScript.IRANI) IraniDabireh.toPlainLatin(it) else it
            }
        } catch (_: Exception) {
            ""
        }
        val body = JSONObject()
            .put("action", "translate-ancient")
            .put("idToken", token)
            .put("text", text.take(MAX_CHARS))
            .put("translit", translit.take(MAX_CHARS))
            .put("script", script.title)
            .put("language", languageName)
        return withContext(Dispatchers.IO) { post(body) }
    }

    private fun post(body: JSONObject): Result {
        val conn = URL(GithubConfig.WORKER_URL).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.connectTimeout = 20000
            conn.readTimeout = 60000
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val json = try {
                JSONObject(text)
            } catch (_: Exception) {
                null
            }
            if (json != null && code in 200..299 && json.optBoolean("success")) {
                return Result(
                    persian = json.optString("persian").trim(),
                    english = json.optString("english").trim(),
                    confidence = json.optString("confidence").trim().lowercase()
                )
            }
            val msg = json?.optString("message").orEmpty()
            val hint = if (msg.contains(AppLang.t("عملیات ناشناخته", "Unknown operation"))) AppLang.t("\n(Worker هنوز به‌روز نشده است.)", "\n(The Worker hasn't been updated yet.)") else ""
            throw IOException((if (msg.isNotBlank()) msg else AppLang.t("پاسخ سرور: $code", "Server response: $code")) + hint)
        } finally {
            conn.disconnect()
        }
    }
}
