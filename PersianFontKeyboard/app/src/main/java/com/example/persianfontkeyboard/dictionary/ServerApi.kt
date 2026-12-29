package com.example.persianfontkeyboard.dictionary

import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** درخواست‌های سرور با توکن ورود کاربر (body = null یعنی GET). */
object ServerApi {
    suspend fun call(path: String, body: JSONObject? = null): JSONObject {
        val token = FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token
            ?: throw IllegalStateException("Sign in first")
        return withContext(Dispatchers.IO) {
            val c = URL("https://dabire-email-server.vercel.app/api/$path").openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 15_000
                c.readTimeout = 60_000
                c.setRequestProperty("Authorization", "Bearer $token")
                if (body != null) {
                    c.requestMethod = "POST"
                    c.doOutput = true
                    c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    c.outputStream.use { it.write(body.toString().toByteArray()) }
                }
                val ok = c.responseCode in 200..299
                val text = (if (ok) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
                val json = runCatching { JSONObject(text) }.getOrDefault(JSONObject())
                if (!ok) throw IllegalStateException(json.optString("error").ifBlank { "HTTP ${c.responseCode}" })
                json
            } finally {
                c.disconnect()
            }
        }
    }
}
