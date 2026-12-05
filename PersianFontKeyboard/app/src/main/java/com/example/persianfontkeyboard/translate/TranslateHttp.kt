package com.example.persianfontkeyboard.translate

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.HttpURLConnection
import java.net.URL

/** ابزار کوچک شبکهٔ موتور ترجمه (بدون وابستگی اضافه). این توابع مسدودکننده‌اند؛ همیشه روی Dispatchers.IO صدا بزنید. */
object TranslateHttp {

    class Resp(val code: Int, val body: String)

    fun request(
        url: String,
        method: String = "GET",
        headers: Map<String, String> = emptyMap(),
        body: String? = null,
        connectMs: Int = 12_000,
        readMs: Int = 45_000
    ): Resp {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = connectMs
            conn.readTimeout = readMs
            conn.setRequestProperty("User-Agent", "DabirehIrani/1.0 (Android)")
            for ((k, v) in headers) conn.setRequestProperty(k, v)
            if (body != null) {
                conn.doOutput = true
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            return Resp(code, text)
        } finally {
            conn.disconnect()
        }
    }

    /** آیا گوشی به اینترنت وصل است؟ (اگر نتوان فهمید، true) */
    fun isOnline(ctx: Context): Boolean = try {
        val cm = ctx.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = cm.activeNetwork
        val cap = if (net != null) cm.getNetworkCapabilities(net) else null
        cap != null && cap.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    } catch (_: Exception) {
        true
    }

    /** آیا اتصال فعلی بدون محدودیت حجمی (مثل Wi-Fi) است؟ */
    fun isUnmetered(ctx: Context): Boolean = try {
        val cm = ctx.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = cm.activeNetwork
        val cap = if (net != null) cm.getNetworkCapabilities(net) else null
        cap != null && cap.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    } catch (_: Exception) {
        false
    }
}
