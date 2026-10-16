package com.example.persianfontkeyboard.dictionary

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.net.HttpURLConnection
import java.net.URL

/**
 * سرور ایمیل اختصاصی روی Vercel.
 * این سرور با Firebase Admin SDK لینک امن می‌سازه و با Brevo ایمیل فارسی می‌فرسته
 * از دامنه ssanssak.ir — دور زدن محدودیت گوگل در Action URL.
 */
object EmailServer {

    // 🔧 اینا رو با مقادیر خودت جایگزین کن
    private const val BASE_URL = "https://dabire-email-server.vercel.app"
    private const val API_KEY = "dabire-2026-secret-key-xyz"

    /**
     * ارسال ایمیل بازیابی رمز عبور.
     * @return true اگر سرور ایمیل رو قبول کرد
     */
    suspend fun sendResetEmail(email: String): Boolean =
        postJson("$BASE_URL/api/send-reset", email)

    /**
     * ارسال ایمیل تأیید آدرس ایمیل (برای ثبت‌نام جدید).
     * @return true اگر سرور ایمیل رو قبول کرد
     */
    suspend fun sendVerifyEmail(email: String): Boolean =
        postJson("$BASE_URL/api/send-verify", email)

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
                if (code in 200..299) {
                    true
                } else {
                    // بدنه خطا رو بخون تا پیام بهتری بدیم
                    val err = (conn.errorStream ?: conn.inputStream)?.bufferedReader()?.use(BufferedReader::readText)
                    val msg = try {
                        JSONObject(err ?: "").optString("error").ifBlank { "خطای سرور (کد $code)" }
                    } catch (e: Exception) {
                        "خطای سرور (کد $code)"
                    }
                    throw IllegalStateException(msg)
                }
            } finally {
                conn.disconnect()
            }
        }
}
