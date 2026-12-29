package com.example.persianfontkeyboard

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * «استعلام خودکار وجود نسخهٔ جدید».
 *
 * اگر کاربر روشنش کند، یک کار دوره‌ای (هر ۶ ساعت، فقط با اینترنت) نسخهٔ منتشرشده را با
 * نسخهٔ نصب‌شده مقایسه می‌کند و هر نسخهٔ تازه را فقط یک‌بار با اعلان خبر می‌دهد؛
 * اعلان شمارهٔ نسخه و زمان انتشار (تاریخ هجری شمسی، وقت تهران) را دارد.
 *
 * این کلاس هم‌چنان چیزی دانلود یا نصب نمی‌کند؛ اعلان فقط صفحهٔ انتشار را باز می‌کند.
 */
object UpdateAutoCheck {

    private const val PREFS = "app_prefs"
    private const val KEY_ENABLED = "auto_update_check_enabled"
    private const val KEY_LAST_NOTIFIED = "auto_update_last_notified_version"

    // توجه: «background_update_check» نام کار قدیمی است که UpdateChecker.cleanupLegacy لغو می‌کند؛ نام این کار فرق دارد.
    private const val WORK_PERIODIC = "auto_update_check_periodic"
    private const val WORK_NOW = "auto_update_check_now"
    private const val CHANNEL_ID = "app_update_available"
    private const val NOTIFICATION_ID = 7301

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isEnabled(c: Context): Boolean = prefs(c).getBoolean(KEY_ENABLED, false)

    fun setEnabled(c: Context, on: Boolean) {
        val e = prefs(c).edit().putBoolean(KEY_ENABLED, on)
        if (on) e.remove(KEY_LAST_NOTIFIED) // با روشن‌کردن، اگر نسخهٔ جدیدی هست همین حالا خبر بده
        e.apply()
        if (on) {
            schedule(c, checkNow = true)
        } else {
            val wm = WorkManager.getInstance(c.applicationContext)
            wm.cancelUniqueWork(WORK_PERIODIC)
            wm.cancelUniqueWork(WORK_NOW)
            runCatching { NotificationManagerCompat.from(c).cancel(NOTIFICATION_ID) }
        }
    }

    /** با هر باز شدن برنامه صدا زده می‌شود تا اگر روشن است، زمان‌بندی از بین نرفته باشد. */
    fun ensureScheduled(c: Context) {
        if (isEnabled(c)) schedule(c, checkNow = false)
    }

    /** پس از تغییر فاصله یا شرط وای‌فای. */
    fun reschedule(c: Context) {
        if (isEnabled(c)) schedule(c, checkNow = false, policy = ExistingPeriodicWorkPolicy.UPDATE)
    }

    /** «برای این نسخه اعلان نده». */
    fun skip(c: Context, version: String) {
        prefs(c).edit().putString(KEY_LAST_NOTIFIED, version).apply()
        runCatching { NotificationManagerCompat.from(c).cancel(NOTIFICATION_ID) }
    }

    private fun schedule(c: Context, checkNow: Boolean, policy: ExistingPeriodicWorkPolicy = ExistingPeriodicWorkPolicy.KEEP) {
        val app = c.applicationContext
        val constraints = Constraints.Builder().setRequiredNetworkType(if (UpdateExtras.wifiOnly(app)) NetworkType.UNMETERED else NetworkType.CONNECTED).build()
        val wm = WorkManager.getInstance(app)
        wm.enqueueUniquePeriodicWork(
            WORK_PERIODIC,
            policy,
            PeriodicWorkRequestBuilder<UpdateCheckWorker>(UpdateExtras.intervalHours(app), TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
        )
        if (checkNow) {
            wm.enqueueUniqueWork(
                WORK_NOW,
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<UpdateCheckWorker>().setConstraints(constraints).build()
            )
        }
    }

    private fun ensureChannel(c: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            c.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, AppLang.t("نسخهٔ جدید برنامه", "New app version"), NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
    }

    /** اعلان نسخهٔ جدید؛ برای هر نسخه فقط یک‌بار. */
    internal fun notifyUpdate(c: Context, info: UpdateChecker.CheckResult.UpdateAvailable) {
        if (prefs(c).getString(KEY_LAST_NOTIFIED, null) == info.latestVersion) return
        val mgr = NotificationManagerCompat.from(c)
        if (!mgr.areNotificationsEnabled()) return
        ensureChannel(c)

        val published = TehranTime.full(info.publishedAt)
        val big = buildString {
            append(AppLang.t("نسخهٔ ", "Version ")).append(AppLang.t(TehranTime.faDigits(info.latestVersion), info.latestVersion)).append(AppLang.t(" منتشر شد.\n", "  was released.\n"))
            if (info.publishedAt > 0L) append(AppLang.t("زمان انتشار: ", "Release time: ")).append(published).append('\n')
            append(AppLang.t("نسخهٔ نصب‌شده: ", "Installed version: ")).append(TehranTime.faDigits(AppInfo.fullVersion))
        }
        val shortText = if (info.publishedAt > 0L)
            AppLang.t("نسخهٔ ${TehranTime.faDigits(info.latestVersion)} — ${TehranTime.short(info.publishedAt)} (وقت تهران)", "Version ${TehranTime.faDigits(info.latestVersion)} — ${TehranTime.short(info.publishedAt)} (Tehran time)")
        else
            AppLang.t("نسخهٔ ${TehranTime.faDigits(info.latestVersion)} در دسترس است", "Version ${TehranTime.faDigits(info.latestVersion)} is available")

        // اگر برنامه از فروشگاه نصب شده، اعلان به صفحهٔ برنامه در همان فروشگاه می‌رود (نه APK مستقیم)
        val url = StoreLinks.pageUrl(c) ?: info.releaseUrl.ifBlank { "https://ssanssak.ir" }
        val open = PendingIntent.getActivity(
            c, NOTIFICATION_ID,
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(c, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(AppLang.t("نسخهٔ جدید دبیره ایرانی در دسترس است", "A new version of Iranian Script is available"))
            .setContentText(shortText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(big))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        try {
            mgr.notify(NOTIFICATION_ID, n)
            prefs(c).edit().putString(KEY_LAST_NOTIFIED, info.latestVersion).apply()
        } catch (_: SecurityException) {
            // اجازهٔ اعلان داده نشده؛ دفعهٔ بعد دوباره تلاش می‌شود
        }
    }
}

/** کارگر پس‌زمینهٔ «استعلام خودکار». */
class UpdateCheckWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val c = applicationContext
        if (!UpdateAutoCheck.isEnabled(c)) return Result.success()
        val r = UpdateChecker.checkBlocking(c)
        UpdateExtras.record(c, r)
        if (r is UpdateChecker.CheckResult.UpdateAvailable) UpdateAutoCheck.notifyUpdate(c, r)
        // در خطا (مثلاً اینترنت ناپایدار) دوره‌ی بعدی دوباره تلاش می‌کند
        return Result.success()
    }
}
