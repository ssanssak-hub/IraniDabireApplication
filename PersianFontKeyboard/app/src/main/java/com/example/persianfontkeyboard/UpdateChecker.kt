package com.example.persianfontkeyboard

import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * مدیریت بروزرسانی اپلیکیشن
 *
 * - چک آخرین نسخه از GitHub Releases
 * - نمایش حجم فایل قبل از دانلود
 * - دانلود APK با DownloadManager سیستم
 * - نصب خودکار بعد از دانلود
 * - پاک کردن APK قدیمی
 * - همه‌چیز در try/catch (اپ هیچ‌وقت کرش نمی‌کند)
 */
object UpdateChecker {

    private const val TAG = "UpdateChecker"
    private const val REPO = "ssanssak-hub/Ancient-Iranian-script-download-"
    private const val API_URL = "https://api.github.com/repos/$REPO/releases/latest"
    private const val APK_FILENAME = "dabire_irani_update.apk"
    private const val PREF_NAME = "update_prefs"
    private const val PREF_AUTO_UPDATE = "auto_update_enabled"

    // جلوگیری از دانلود هم‌زمان/تکراری (مثلاً بعد از چرخش صفحه یا تغییر تم)
    private const val DOWNLOAD_GUARD_MS = 10 * 60 * 1000L
    @Volatile private var downloadStartedAt = 0L

    // نتیجهٔ نصب از طریق PackageInstaller به این اکشن برمی‌گردد
    private const val ACTION_INSTALL_STATUS = "com.example.persianfontkeyboard.INSTALL_STATUS"
    @Volatile private var installReceiver: BroadcastReceiver? = null

    private fun isDownloadInProgress(): Boolean =
        downloadStartedAt != 0L &&
            System.currentTimeMillis() - downloadStartedAt < DOWNLOAD_GUARD_MS

    // ====================== نتیجه چک ======================
    sealed class CheckResult {
        data class UpdateAvailable(
            val latestVersion: String,
            val downloadUrl: String,
            val releaseUrl: String,
            val fileSize: Long = 0L
        ) : CheckResult()

        object UpToDate : CheckResult()
        data class Error(val message: String) : CheckResult()
    }

    // ====================== تنظیمات بروزرسانی خودکار ======================
    fun isAutoUpdateEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(PREF_AUTO_UPDATE, false)

    fun setAutoUpdateEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(PREF_AUTO_UPDATE, enabled).apply()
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

    /** نسخهٔ همگام (بدون callback) برای استفاده در Worker پس‌زمینه؛ باید روی thread غیر از اصلی صدا زده شود */
    fun checkForUpdateBlocking(): CheckResult = try {
        doCheck()
    } catch (e: Exception) {
        Log.e(TAG, "checkForUpdateBlocking failed", e)
        CheckResult.Error("اتصال به سرور برقرار نشد")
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

            val json = conn.inputStream.bufferedReader().use { it.readText() }
            val obj = JSONObject(json)

            val tagName = obj.optString("tag_name", "")
            if (tagName.isEmpty()) return CheckResult.Error("اطلاعات نسخه دریافت نشد")

            val latestVersion = tagName.removePrefix("v")
            val releaseUrl = obj.optString("html_url", "")

            val assets = obj.optJSONArray("assets")
            var downloadUrl = ""
            var fileSize = 0L
            if (assets != null) {
                // اول فایل ثابت را ترجیح می‌دهیم
                for (i in 0 until assets.length()) {
                    val asset = assets.getJSONObject(i)
                    if (asset.optString("name") == "dabire_irani_iranian_script.apk") {
                        downloadUrl = asset.optString("browser_download_url", "")
                        fileSize = asset.optLong("size", 0L)
                        break
                    }
                }
                // اگر نبود، اولین APK را بردار
                if (downloadUrl.isEmpty()) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.getJSONObject(i)
                        if (asset.optString("name").endsWith(".apk", ignoreCase = true)) {
                            downloadUrl = asset.optString("browser_download_url", "")
                            fileSize = asset.optLong("size", 0L)
                            break
                        }
                    }
                }
            }

            if (downloadUrl.isEmpty()) {
                return CheckResult.Error("لینک دانلود در آخرین نسخه پیدا نشد")
            }

            val currentVersion = AppInfo.fullVersion
            return if (compareVersions(latestVersion, currentVersion) > 0) {
                CheckResult.UpdateAvailable(latestVersion, downloadUrl, releaseUrl, fileSize)
            } else {
                CheckResult.UpToDate
            }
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

    // ====================== دانلود و نصب ======================
    fun downloadAndInstall(
        activity: Activity,
        downloadUrl: String,
        onStarted: () -> Unit = {},
        onError: (String) -> Unit
    ) {
        try {
            // اگر دانلود قبلی هنوز در جریان است، دوباره شروع نکن
            if (isDownloadInProgress()) return

            // receiver و نصب‌کننده روی Application context می‌روند تا با بسته‌شدن
            // یا ساخته‌شدن دوبارهٔ Activity (چرخش، تغییر تم) از کار نیفتند
            val appContext = activity.applicationContext

            // ۱. بررسی مجوز نصب برنامه‌ها (اندروید ۸+)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                if (!activity.packageManager.canRequestPackageInstalls()) {
                    showInstallPermissionDialog(activity)
                    return
                }
            }

            // ۲. آماده‌سازی پوشه
            val dir = activity.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            if (dir == null) {
                onError("پوشه دانلود در دسترس نیست")
                return
            }
            if (!dir.exists()) dir.mkdirs()

            // ۳. پاک کردن فایل قدیمی (قبل از شروع دانلود جدید)
            val apkFile = File(dir, APK_FILENAME)
            if (apkFile.exists()) {
                try { apkFile.delete() } catch (_: Exception) {}
            }

            // ۴. شروع دانلود با DownloadManager
            val dm = appContext.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val request = DownloadManager.Request(Uri.parse(downloadUrl))
                .setTitle("بروزرسانی دبیره ایرانی")
                .setDescription("در حال دانلود نسخه جدید...")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalFilesDir(activity, Environment.DIRECTORY_DOWNLOADS, APK_FILENAME)
                .setMimeType("application/vnd.android.package-archive")
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(false)

            val downloadId = dm.enqueue(request)
            downloadStartedAt = System.currentTimeMillis()
            onStarted()

            // ۵. لیسنر برای اتمام دانلود
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    val id = intent?.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L) ?: -1L
                    if (id != downloadId) return

                    downloadStartedAt = 0L

                    // خودمان را unregister می‌کنیم
                    try { appContext.unregisterReceiver(this) } catch (_: Exception) {}

                    // بررسی وضعیت دانلود
                    try {
                        val query = DownloadManager.Query().setFilterById(downloadId)
                        val cursor = dm.query(query)
                        if (cursor != null && cursor.moveToFirst()) {
                            val statusIdx = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
                            val reasonIdx = cursor.getColumnIndex(DownloadManager.COLUMN_REASON)
                            val status = if (statusIdx >= 0) cursor.getInt(statusIdx) else -1
                            val reason = if (reasonIdx >= 0) cursor.getInt(reasonIdx) else 0
                            cursor.close()

                            if (status == DownloadManager.STATUS_SUCCESSFUL) {
                                // ۶. بررسی معتبر بودن فایل
                                if (!apkFile.exists() || apkFile.length() < 1024) {
                                    onError("فایل دانلود شده معتبر نیست")
                                    return
                                }
                                // ۷. نصب خودکار
                                Log.d(TAG, "Download complete, installing APK...")
                                installApk(appContext, apkFile, onError)
                            } else {
                                val msg = when (reason) {
                                    DownloadManager.ERROR_INSUFFICIENT_SPACE -> "فضای کافی وجود ندارد"
                                    DownloadManager.ERROR_DEVICE_NOT_FOUND -> "حافظه در دسترس نیست"
                                    DownloadManager.ERROR_HTTP_DATA_ERROR -> "خطا در دریافت داده"
                                    DownloadManager.ERROR_UNHANDLED_HTTP_CODE -> "خطای سرور"
                                    DownloadManager.ERROR_FILE_ERROR -> "خطای فایل"
                                    DownloadManager.ERROR_TOO_MANY_REDIRECTS -> "تعداد redirect بیش از حد"
                                    else -> "دانلود ناموفق بود (کد: $reason)"
                                }
                                Log.e(TAG, "Download failed: $msg")
                                onError(msg)
                            }
                        } else {
                            cursor?.close()
                            onError("وضعیت دانلود مشخص نشد")
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Error checking download status", e)
                        onError("خطا در بررسی دانلود: ${e.message}")
                    }
                }
            }

            ContextCompat.registerReceiver(
                appContext,
                receiver,
                IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
                ContextCompat.RECEIVER_EXPORTED
            )

        } catch (e: Exception) {
            Log.e(TAG, "Error starting download", e)
            downloadStartedAt = 0L
            onError("خطا در شروع دانلود: ${e.message}")
        }
    }

    // ═══════════════════════════════════════════════════════════
    // ✅ FIX: باز کردن صریح نصب‌کننده به‌جای خود اپ
    // ═══════════════════════════════════════════════════════════
    /** آیا دسترسی «نصب برنامه‌های ناشناس» برای این اپ داده شده؟ */
    fun hasInstallAccess(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            context.packageManager.canRequestPackageInstalls()

    /**
     * هنگام فعال‌کردن بروزرسانی خودکار صدا زده می‌شود و دسترسی نصب را می‌خواهد.
     * [onOpenSettings] وقتی صدا زده می‌شود که کاربر به صفحهٔ تنظیمات می‌رود،
     * و [onCancel] وقتی که انصراف می‌دهد.
     */
    fun requestInstallAccess(
        activity: Activity,
        onOpenSettings: () -> Unit,
        onCancel: () -> Unit
    ) {
        try {
            AlertDialog.Builder(activity)
                .setTitle("دسترسی نصب خودکار")
                .setMessage(
                    "برای اینکه نسخه‌های جدید بدون دردسر دانلود و نصب شوند، اندروید باید اجازهٔ " +
                    "«نصب برنامه‌ها» را به دبیره ایرانی بدهد.\n\n" +
                    "در صفحهٔ بعد، گزینهٔ «اجازه دادن از این منبع» را روشن کنید و برگردید."
                )
                .setCancelable(false)
                .setPositiveButton("دادن دسترسی") { _, _ ->
                    try {
                        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                            data = Uri.parse("package:${activity.packageName}")
                        }
                        onOpenSettings()
                        activity.startActivity(intent)
                    } catch (e: Exception) {
                        Toast.makeText(activity, "باز کردن تنظیمات ممکن نشد", Toast.LENGTH_SHORT).show()
                        onCancel()
                    }
                }
                .setNegativeButton("انصراف") { _, _ -> onCancel() }
                .show()
        } catch (_: Exception) {
            onCancel()
        }
    }

    /**
     * نصب با PackageInstaller. در اندروید ۱۲ به بالا اگر شرایط سیستم فراهم باشد،
     * بدون نمایش صفحهٔ تأیید نصب می‌شود؛ در غیر این صورت همان صفحهٔ تأیید سیستم باز می‌شود.
     * اگر خودِ ساخت نشست خطا بدهد، به روش قدیمی (باز کردن نصب‌کننده) برمی‌گردیم.
     */
    private fun installApk(context: Context, apkFile: File, onError: (String) -> Unit) {
        if (!apkFile.exists() || apkFile.length() == 0L) {
            onError("فایل دانلود شده معتبر نیست")
            return
        }
        if (!installWithSession(context, apkFile, onError)) {
            installApkViaIntent(context, apkFile, onError)
        }
    }

    @Suppress("DEPRECATION")
    private fun Intent.confirmIntent(): Intent? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        } else {
            getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        }

    private fun unregisterInstallReceiver(context: Context) {
        val old = installReceiver ?: return
        installReceiver = null
        try { context.unregisterReceiver(old) } catch (_: Exception) {}
    }

    /** @return true اگر نشست نصب با موفقیت ساخته و commit شد */
    private fun installWithSession(
        context: Context,
        apkFile: File,
        onError: (String) -> Unit
    ): Boolean {
        val installer = context.packageManager.packageInstaller
        var sessionId = -1
        return try {
            val params = PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL
            ).apply {
                setAppPackageName(context.packageName)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
            }

            sessionId = installer.createSession(params)
            val session = installer.openSession(sessionId)
            session.use { sess ->
                apkFile.inputStream().use { input ->
                    sess.openWrite("update.apk", 0, apkFile.length()).use { out ->
                        input.copyTo(out)
                        sess.fsync(out)
                    }
                }

                // receiver نتیجه را قبل از commit ثبت می‌کنیم تا چیزی از دست نرود
                unregisterInstallReceiver(context)
                val receiver = object : BroadcastReceiver() {
                    override fun onReceive(ctx: Context, intent: Intent) {
                        val status = intent.getIntExtra(
                            PackageInstaller.EXTRA_STATUS,
                            PackageInstaller.STATUS_FAILURE
                        )
                        when (status) {
                            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                                // سیستم نصب بی‌صدا را نپذیرفت؛ صفحهٔ تأیید را نشان بده
                                val confirm = intent.confirmIntent()
                                if (confirm != null) {
                                    try {
                                        confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        ctx.startActivity(confirm)
                                    } catch (e: Exception) {
                                        Log.e(TAG, "Cannot open install confirmation", e)
                                        unregisterInstallReceiver(ctx)
                                        onError("باز کردن صفحهٔ تأیید نصب ممکن نشد")
                                    }
                                }
                                // منتظر نتیجهٔ نهایی می‌مانیم
                            }
                            PackageInstaller.STATUS_SUCCESS -> {
                                unregisterInstallReceiver(ctx)
                            }
                            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                                // کاربر نصب را لغو کرد؛ خطا نیست
                                unregisterInstallReceiver(ctx)
                            }
                            else -> {
                                unregisterInstallReceiver(ctx)
                                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                                Log.e(TAG, "Install failed: status=$status msg=$msg")
                                onError("نصب ناموفق بود (کد: $status)")
                            }
                        }
                    }
                }
                installReceiver = receiver
                ContextCompat.registerReceiver(
                    context,
                    receiver,
                    IntentFilter(ACTION_INSTALL_STATUS),
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )

                val statusIntent = Intent(ACTION_INSTALL_STATUS).setPackage(context.packageName)
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
                val pending = PendingIntent.getBroadcast(context, sessionId, statusIntent, flags)
                sess.commit(pending.intentSender)
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "Session install failed, falling back to intent", e)
            unregisterInstallReceiver(context)
            if (sessionId != -1) {
                try { installer.abandonSession(sessionId) } catch (_: Exception) {}
            }
            false
        }
    }

    // ═══════════════════════════════════════════════════════════
    // روش قدیمی: باز کردن صریح نصب‌کنندهٔ سیستم (fallback)
    // ═══════════════════════════════════════════════════════════
    private fun installApkViaIntent(context: Context, apkFile: File, onError: (String) -> Unit) {
        try {
            if (!apkFile.exists() || apkFile.length() == 0L) {
                onError("فایل دانلود شده معتبر نیست")
                return
            }

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )

            // ساخت intent نصب
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
            } else {
                @Suppress("DEPRECATION")
                Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
                    data = uri
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
                    putExtra(Intent.EXTRA_RETURN_RESULT, true)
                }
            }

            // ✅ لیست package installer های معروف روی گوشی‌های مختلف
            val installerPackages = listOf(
                "com.google.android.packageinstaller",       // Google Pixel / AOSP
                "com.android.packageinstaller",              // AOSP
                "com.miui.packageinstaller",                 // Xiaomi / Redmi
                "com.samsung.android.packageinstaller",      // Samsung
                "com.huawei.android.packageinstaller",       // Huawei
                "com.oppo.packageinstaller",                 // Oppo
                "com.coloros.packageinstaller",              // Oppo / Realme
                "com.vivo.packageinstaller",                 // Vivo
                "com.transsion.packageinstaller"             // Infinix / Tecno
            )

            var launched = false
            for (pkg in installerPackages) {
                try {
                    intent.setPackage(pkg)
                    context.startActivity(intent)
                    Log.d(TAG, "Installer launched with package: $pkg")
                    launched = true
                    break
                } catch (_: Exception) {
                    // این package نصب نیست، بعدی رو امتحان کن
                }
            }

            // اگه هیچ‌کدوم از package installer ها نبود، بدون package خاص باز کن
            if (!launched) {
                intent.setPackage(null)
                context.startActivity(intent)
                Log.d(TAG, "Installer launched without specific package")
            }

        } catch (e: Exception) {
            Log.e(TAG, "Error launching installer", e)
            onError("خطا در باز کردن نصب‌کننده: ${e.message}")
        }
    }

    private fun showInstallPermissionDialog(activity: Activity) {
        try {
            AlertDialog.Builder(activity)
                .setTitle("اجازه‌ی نصب نیاز است")
                .setMessage(
                    "برای نصب نسخه‌ی جدید، لطفاً اجازه‌ی «نصب برنامه‌ها» را برای دبیره ایرانی فعال کنید.\n\n" +
                    "بعد از فعال‌سازی، دوباره روی «بروزرسانی» بزنید."
                )
                .setPositiveButton("تنظیمات") { _, _ ->
                    try {
                        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                            data = Uri.parse("package:${activity.packageName}")
                        }
                        activity.startActivity(intent)
                    } catch (e: Exception) {
                        Toast.makeText(
                            activity,
                            "باز کردن تنظیمات ممکن نشد",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
                .setNegativeButton("انصراف", null)
                .show()
        } catch (_: Exception) {}
    }
}
