package com.example.persianfontkeyboard

import android.content.Context
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.work.WorkManager
import com.google.android.gms.tasks.Tasks
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.install.model.UpdateAvailability
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * استعلام نسخهٔ جدید بر اساس «منبع نصب» برنامه:
 *  • نصب از گوگل‌پلی  ← از خود گوگل‌پلی (Play In-App Updates API) پرسیده می‌شود؛ هیچ تماسی با GitHub نیست.
 *  • نصب از کافه‌بازار، مایکت یا دستی (APK، مرورگر، adb، …) ← شمارهٔ نسخه از GitHub Releases پرسیده می‌شود
 *    (فروشگاه‌ها فقط «پیوند نصب مستقیم» را ممنوع می‌کنند، نه پرسیدن نسخه). برای نصب‌های فروشگاهی، دکمهٔ
 *    بروزرسانی در دیالوگ فقط به صفحهٔ برنامه در همان فروشگاه می‌رود (StoreLinks).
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

    // مخزن اصلی: انتشارهای آن «نسخهٔ در حال توسعه» هستند و فقط برای اطلاع نشان داده می‌شوند
    private const val DEV_API_URL = "https://api.github.com/repos/ssanssak-hub/IraniDabireApplication/releases?per_page=15"

    data class DevRelease(val version: String, val publishedAt: Long)

    // ====================== نتیجه چک ======================
    sealed class CheckResult {
        /**
         * @param publishedAt زمان انتشار نسخهٔ جدید در GitHub (میلی‌ثانیهٔ UTC؛ ۰ یعنی نامشخص)
         * @param installedAt تاریخ نسخهٔ نصب‌شده روی گوشی (میلی‌ثانیهٔ UTC؛ ۰ یعنی نامشخص)
         */
        data class UpdateAvailable(
            val latestVersion: String,
            val releaseUrl: String,
            val fileSize: Long = 0L,
            val publishedAt: Long = 0L,
            val installedAt: Long = 0L,
            /** true = اطلاعات از فروشگاه آمده (فقط شمارهٔ ساخت را داریم، نه یادداشت‌های GitHub). */
            val fromStore: Boolean = false,
            /** نسخهٔ در حال توسعه (فقط اگر از نسخهٔ پایدار جدیدتر باشد). */
            val dev: DevRelease? = null
        ) : CheckResult()

        data class UpToDate(
            val latestVersion: String = "",
            val publishedAt: Long = 0L,
            val installedAt: Long = 0L,
            val dev: DevRelease? = null,
            /** نسخهٔ نصب‌شده از نسخهٔ پایدار جدیدتر است. */
            val aheadOfStable: Boolean = false,
            val releaseUrl: String = ""
        ) : CheckResult()

        data class Error(val message: String) : CheckResult()
    }

    // ====================== چک آپدیت ======================
    fun checkForUpdate(context: Context, callback: (CheckResult) -> Unit) {
        val app = context.applicationContext
        Thread {
            val result = checkBlocking(app)
            Handler(Looper.getMainLooper()).post { callback(result) }
        }.start()
    }

    /** نسخهٔ هم‌زمان (فقط روی نخ پس‌زمینه صدا بزنید)؛ استثنا نمی‌اندازد. منبع نصب را خودش تشخیص می‌دهد. */
    fun checkBlocking(context: Context): CheckResult = try {
        when (StoreLinks.detect(context)) {
            StoreLinks.Store.PLAY -> checkPlay(context)
            else -> doCheck()
        }
    } catch (e: Exception) {
        Log.e(TAG, "checkForUpdate failed", e)
        CheckResult.Error(AppLang.t("اتصال به سرور برقرار نشد. اینترنت خود را بررسی کنید.", "Couldn't connect to the server. Check your internet."))
    }

    /** گوگل‌پلی: «Play In-App Updates» فقط وضعیت را می‌گوید؛ چیزی دانلود یا نصب نمی‌کنیم. */
    private fun checkPlay(context: Context): CheckResult {
        val info = try {
            Tasks.await(AppUpdateManagerFactory.create(context).appUpdateInfo, 10, TimeUnit.SECONDS)
        } catch (e: Exception) {
            Log.w(TAG, "Play update check failed", e)
            return CheckResult.Error(AppLang.t(
                "پرسش از گوگل‌پلی ممکن نشد. اینترنت و حساب گوگل‌پلی را بررسی کنید.",
                "Couldn't ask Google Play. Check your internet and your Google Play account."
            ))
        }
        val installedAt = BuildConfig.BUILD_TIME_MILLIS
        return if (info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE) {
            CheckResult.UpdateAvailable(
                latestVersion = info.availableVersionCode().toString(),
                releaseUrl = StoreLinks.pageUrl(StoreLinks.Store.PLAY).orEmpty(),
                installedAt = installedAt,
                fromStore = true
            )
        } else {
            CheckResult.UpToDate(installedAt = installedAt)
        }
    }

    /** «2026-10-17T10:11:12Z» ← میلی‌ثانیه؛ در صورت خطا ۰. */
    private fun parseIsoUtc(value: String): Long {
        if (value.isBlank()) return 0L
        return try {
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }.parse(value)?.time ?: 0L
        } catch (_: Exception) {
            0L
        }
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
                return CheckResult.Error(AppLang.t("سرور پاسخ نداد (کد ${conn.responseCode})", "The server didn't respond (code ${conn.responseCode})"))
            }
            val releases = JSONArray(conn.inputStream.bufferedReader().use { it.readText() })

            var latestVersion: String? = null
            var latestUrl = ""
            var latestSize = 0L
            var latestPublished = 0L
            // زمان انتشارِ همان نسخه‌ای که روی گوشی نصب است (اگر در چند انتشار آخر باشد)
            var installedPublished = 0L

            // نخستین انتشارِ عمومی که برچسبش شمارهٔ نسخه است (مثلاً v1.9.9) «آخرین نسخه» است
            for (i in 0 until releases.length()) {
                val obj = releases.getJSONObject(i)
                if (obj.optBoolean("draft", false) || obj.optBoolean("prerelease", false)) continue
                val tag = obj.optString("tag_name", "")
                if (!VERSION_TAG.matches(tag)) continue
                val version = tag.removePrefix("v")
                val published = parseIsoUtc(obj.optString("published_at", ""))

                if (latestVersion == null) {
                    latestVersion = version
                    latestUrl = obj.optString("html_url", "")
                    latestPublished = published
                    val assets = obj.optJSONArray("assets")
                    if (assets != null) {
                        for (k in 0 until assets.length()) {
                            val asset = assets.getJSONObject(k)
                            if (asset.optString("name").endsWith(".apk", ignoreCase = true)) {
                                latestSize = asset.optLong("size", 0L)
                                break
                            }
                        }
                    }
                }
                if (installedPublished == 0L && compareVersions(version, AppInfo.fullVersion) == 0) {
                    installedPublished = published
                }
            }

            if (latestVersion == null) return CheckResult.Error(AppLang.t("اطلاعات نسخه دریافت نشد", "The version information wasn't received"))

            // اگر انتشار نسخهٔ نصب‌شده پیدا نشد، زمان ساخت همین APK را نشان می‌دهیم
            val installedAt = if (installedPublished > 0L) installedPublished else BuildConfig.BUILD_TIME_MILLIS

            val dev = fetchDev()?.takeIf { compareVersions(it.version, latestVersion) > 0 }
            // اگر نسخهٔ نصب‌شده همان نسخهٔ توسعه است، تاریخ دقیق انتشارش را داریم
            val installedDate = dev?.takeIf { compareVersions(it.version, AppInfo.fullVersion) == 0 }
                ?.publishedAt?.takeIf { it > 0L } ?: installedAt

            val diff = compareVersions(latestVersion, AppInfo.fullVersion)
            return if (diff > 0) {
                CheckResult.UpdateAvailable(latestVersion, latestUrl, latestSize, latestPublished, installedDate, dev = dev)
            } else {
                CheckResult.UpToDate(latestVersion, latestPublished, installedDate, dev, diff < 0, latestUrl)
            }
        } finally {
            try { conn.disconnect() } catch (_: Exception) {}
        }
    }

    /** بالاترین نسخهٔ مخزن توسعه؛ خطای آن نباید استعلام نسخهٔ پایدار را خراب کند. */
    private fun fetchDev(): DevRelease? = try {
        val conn = URL(DEV_API_URL).openConnection() as HttpURLConnection
        conn.connectTimeout = 7000
        conn.readTimeout = 7000
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("User-Agent", "DabireIrani-App")
        try {
            if (conn.responseCode != 200) null else {
                val releases = JSONArray(conn.inputStream.bufferedReader().use { it.readText() })
                var best: DevRelease? = null
                for (i in 0 until releases.length()) {
                    val obj = releases.getJSONObject(i)
                    val tag = obj.optString("tag_name", "")
                    if (obj.optBoolean("draft", false) || !VERSION_TAG.matches(tag)) continue
                    val version = tag.removePrefix("v")
                    val current = best
                    if (current == null || compareVersions(version, current.version) > 0) {
                        best = DevRelease(version, parseIsoUtc(obj.optString("published_at", "")))
                    }
                }
                best
            }
        } finally {
            conn.disconnect()
        }
    } catch (e: Exception) {
        Log.w(TAG, "dev version check failed", e)
        null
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
        if (bytes <= 0) return AppLang.t("نامشخص", "Unknown")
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
        // استعلام خودکار (اگر کاربر روشن کرده) پس از هر بار باز شدن برنامه دوباره تضمین می‌شود
        try { UpdateAutoCheck.ensureScheduled(context) } catch (_: Exception) {}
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
