package com.example.persianfontkeyboard

import android.content.Context
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.work.WorkManager
import org.json.JSONArray
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * استعلام نسخهٔ جدید از GitHub Releases.
 *
 * این کلاس فقط «می‌پرسد» که نسخهٔ تازه‌تری منتشر شده یا نه؛ هیچ فایلی دانلود یا نصب نمی‌کند
 * (دسترسی نصب برنامه‌ها به همین دلیل از برنامه حذف شده است).
 */
object UpdateChecker {

    private const val TAG = "UpdateChecker"
    private const val REPO = "ssanssak-hub/Ancient-Iranian-script-download-"
    // چند انتشار آخر را می‌گیریم تا انتشارهای غیرنسخه‌ای (مثل «speech-models») نتیجه را خراب نکنند
    private const val API_URL = "https://api.github.com/repos/$REPO/releases?per_page=15"
    private val VERSION_TAG = Regex("^v?\\d+(\\.\\d+)*$")

    // ====================== نتیجه چک ======================
    sealed class CheckResult {
        data class UpdateAvailable(
            val latestVersion: String,
            val releaseUrl: String,
            val fileSize: Long = 0L
        ) : CheckResult()

        object UpToDate : CheckResult()
        data class Error(val message: String) : CheckResult()
    }

    // ====================== چک آپدیت ======================
    fun checkForUpdate(context: Context, callback: (CheckResult) -> Unit) {
        Thread {
            val result = try {
                doCheck()
            } catch (e: Exception) {
                Log.e(TAG, "checkForUpdate failed", e)
                CheckResult.Error("اتصال به سرور برقرار نشد. اینترنت خود را بررسی کنید.")
            }
            Handler(Looper.getMainLooper()).post { callback(result) }
        }.start()
    }

    private fun doCheck(): CheckResult {
        val conn = URL(API_URL).openConnection() as HttpURLConnection
        conn.requestMethod = "GET"
        conn.connectTimeout = 10000
        conn.readTimeout = 10000
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("User-Agent", "DabireIrani-App")

        try {
            if (conn.responseCode != 200) {
                return CheckResult.Error("سرور پاسخ نداد (کد ${conn.responseCode})")
            }
            val releases = JSONArray(conn.inputStream.bufferedReader().use { it.readText() })

            // نخستین انتشارِ عمومی که برچسبش شمارهٔ نسخه است (مثلاً v1.9.9)
            for (i in 0 until releases.length()) {
                val obj = releases.getJSONObject(i)
                if (obj.optBoolean("draft", false) || obj.optBoolean("prerelease", false)) continue
                val tag = obj.optString("tag_name", "")
                if (!VERSION_TAG.matches(tag)) continue

                val latestVersion = tag.removePrefix("v")
                val releaseUrl = obj.optString("html_url", "")
                var fileSize = 0L
                val assets = obj.optJSONArray("assets")
                if (assets != null) {
                    for (k in 0 until assets.length()) {
                        val asset = assets.getJSONObject(k)
                        if (asset.optString("name").endsWith(".apk", ignoreCase = true)) {
                            fileSize = asset.optLong("size", 0L)
                            break
                        }
                    }
                }
                return if (compareVersions(latestVersion, AppInfo.fullVersion) > 0) {
                    CheckResult.UpdateAvailable(latestVersion, releaseUrl, fileSize)
                } else {
                    CheckResult.UpToDate
                }
            }
            return CheckResult.Error("اطلاعات نسخه دریافت نشد")
        } finally {
            try { conn.disconnect() } catch (_: Exception) {}
        }
    }

    private fun compareVersions(v1: String, v2: String): Int {
        val p1 = v1.split(".").mapNotNull { it.toIntOrNull() }
        val p2 = v2.split(".").mapNotNull { it.toIntOrNull() }
        val max = maxOf(p1.size, p2.size)
        for (i in 0 until max) {
            val a = p1.getOrElse(i) { 0 }
            val b = p2.getOrElse(i) { 0 }
            if (a != b) return a.compareTo(b)
        }
        return 0
    }

    // ====================== فرمت حجم فایل ======================
    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0) return "نامشخص"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        return when {
            mb >= 1 -> String.format("%.1f MB", mb)
            kb >= 1 -> String.format("%.0f KB", kb)
            else -> "$bytes B"
        }
    }

    /**
     * پاک‌کردن بازمانده‌های بروزرسانی خودکارِ نسخه‌های قبل: کار زمان‌بندی‌شدهٔ پس‌زمینه و APK دانلودشده.
     * هر بار با باز شدن برنامه صدا زده می‌شود؛ هزینه‌اش ناچیز است.
     */
    fun cleanupLegacy(context: Context) {
        try {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork("background_update_check")
        } catch (_: Exception) {
        }
        try {
            val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            File(dir, "dabire_irani_update.apk").takeIf { it.exists() }?.delete()
        } catch (_: Exception) {
        }
    }
}
