package com.example.persianfontkeyboard.dictionary

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.net.HttpURLConnection
import java.net.URL

/**
 * سرور ایمیل اختصاصی روی Vercel.
 * Firebase Admin SDK لینک امن را می‌سازد و Brevo ایمیل فارسی را از دامنه ssanssak.ir می‌فرستد
 * (دور زدن محدودیت Action URL در کنسول Firebase).
 *
 * ⚠️ قبل از استفاده، API_KEY را با کلیدی که در Vercel گذاشتی یکی کن.
 */
object EmailServer {

    // 🔧 اینا رو با مقادیر واقعی خودت جایگزین کن
    private const val BASE_URL = "https://dabire-email-server.vercel.app"
    private const val API_KEY = "dabire-2026-secret-key-xyz"

    /** ارسال ایمیل بازیابی رمز. true = سرور قبول کرد. */
    suspend fun sendResetEmail(email: String): Boolean =
        postJson("$BASE_URL/api/send-reset", email)

    /** ارسال ایمیل تأیید آدرس ایمیل. true = سرور قبول کرد. */
    suspend fun sendVerifyEmail(email: String): Boolean =
        postJson("$BASE_URL/api/send-verify", email)

    /** خطای سرور با کد HTTP؛ code=0 یعنی سرور اصلاً در دسترس نبود. */
    class ServerException(val code: Int, message: String) : Exception(message)

    /**
     * حذف کامل حساب (ورود Firebase + داده‌ها) توسط سرور. فقط با توکن ورود ادمین کار می‌کند.
     * @throws ServerException
     */
    suspend fun deleteUser(idToken: String, uid: String, username: String, email: String) {
        val body = JSONObject().put("uid", uid).put("username", username).put("email", email)
        postAdmin("$BASE_URL/api/delete-user", idToken, body)
    }

    /**
     * غیرفعال (disabled=true) یا فعال (disabled=false) کردن ورود کاربر سمت Firebase Auth.
     * @throws ServerException
     */
    suspend fun disableUser(idToken: String, uid: String, disabled: Boolean) {
        val body = JSONObject().put("uid", uid).put("disabled", disabled)
        postAdmin("$BASE_URL/api/disable-user", idToken, body)
    }

    /** درخواست ادمین: به‌جای کلید ثابت داخل APK، توکن ورود ادمین در هدر Authorization می‌رود. */
    private suspend fun postAdmin(url: String, idToken: String, json: JSONObject) =
        withContext(Dispatchers.IO) {
            val conn = try {
                (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 15_000
                    readTimeout = 60_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    setRequestProperty("Authorization", "Bearer $idToken")
                }
            } catch (e: java.io.IOException) {
                throw ServerException(0, "سرور در دسترس نیست.")
            }
            try {
                try {
                    conn.outputStream.use { it.write(json.toString().toByteArray(Charsets.UTF_8)) }
                    val code = conn.responseCode
                    if (code in 200..299) return@withContext
                    val err = (conn.errorStream ?: conn.inputStream)
                        ?.bufferedReader()?.use(BufferedReader::readText)
                    val msg = try {
                        JSONObject(err ?: "").optString("error").ifBlank { "خطای سرور (کد $code)" }
                    } catch (_: Exception) {
                        "خطای سرور (کد $code)"
                    }
                    throw ServerException(code, msg)
                } catch (e: java.io.IOException) {
                    throw ServerException(0, "سرور در دسترس نیست.")
                }
            } finally {
                conn.disconnect()
            }
        }

    private suspend fun postJson(url: String, email: String): Boolean =
        withContext(Dispatchers.IO) {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 30_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("x-api-key", API_KEY)
            }
            try {
                val body = JSONObject().put("email", email).toString()
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }

                val code = conn.responseCode
                if (code in 200..299) return@withContext true

                // بدنهٔ خطا را بخوان تا پیام معنادار بدهیم
                val err = (conn.errorStream ?: conn.inputStream)
                    ?.bufferedReader()?.use(BufferedReader::readText)
                val msg = try {
                    JSONObject(err ?: "").optString("error").ifBlank { "خطای سرور (کد $code)" }
                } catch (_: Exception) {
                    "خطای سرور (کد $code)"
                }
                throw IllegalStateException(msg)
            } finally {
                conn.disconnect()
            }
        }
}
