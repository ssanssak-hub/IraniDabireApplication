package com.example.persianfontkeyboard

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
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
 * زمان‌بندی بررسی دوره‌ایِ نسخهٔ جدید فونت‌ها (هر ۶ ساعت، فقط با اینترنت).
 * فقط وقتی زمان‌بندی می‌شود که کاربر دست‌کم برای یک فونت «اعلان» یا «دانلود خودکار» را روشن کرده باشد؛
 * اگر همه خاموش باشند هیچ کاری در پس‌زمینه اجرا نمی‌شود.
 */
object FontUpdateScheduler {

    private const val WORK_PERIODIC = "font_update_check_periodic"
    private const val WORK_NOW = "font_update_check_now"

    /** با هر بار اجرای برنامه صدا زده می‌شود تا زمان‌بندی از بین نرفته باشد. */
    fun ensureScheduled(c: Context) {
        try {
            if (FontUpdateManager.anyBackgroundEnabled(c)) schedule(c, false) else cancel(c)
        } catch (_: Exception) {
        }
    }

    /** بعد از هر تغییر در تنظیمات اعلان/دانلود خودکار صدا زده می‌شود؛ اگر فعال شد همین حالا هم یک بار بررسی می‌کند. */
    fun onSettingsChanged(c: Context) {
        try {
            if (FontUpdateManager.anyBackgroundEnabled(c)) schedule(c, true) else cancel(c)
        } catch (_: Exception) {
        }
    }

    private fun schedule(c: Context, checkNow: Boolean) {
        val app = c.applicationContext
        val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        val wm = WorkManager.getInstance(app)
        wm.enqueueUniquePeriodicWork(
            WORK_PERIODIC,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<FontUpdateWorker>(6, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
        )
        if (checkNow) {
            wm.enqueueUniqueWork(
                WORK_NOW,
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<FontUpdateWorker>().setConstraints(constraints).build()
            )
        }
    }

    private fun cancel(c: Context) {
        val wm = WorkManager.getInstance(c.applicationContext)
        wm.cancelUniqueWork(WORK_PERIODIC)
        wm.cancelUniqueWork(WORK_NOW)
    }
}

/** کارگر پس‌زمینهٔ بررسی نسخهٔ جدید فونت‌ها. */
class FontUpdateWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        try {
            FontUpdateManager.runBackgroundCheck(applicationContext)
        } catch (_: Exception) {
            // خطای شبکه و مانند آن؛ دورهٔ بعد دوباره تلاش می‌شود
        }
        return Result.success()
    }
}

/** اعلان‌های فونت: «نسخهٔ جدید دارد» (برای تصمیم کاربر) و «خودکار به‌روز شد» (اطلاع‌رسانی بی‌صدا). */
object FontUpdateNotifications {

    private const val CH_AVAILABLE = "font_updates_available"
    private const val CH_APPLIED = "font_updates_applied"
    private const val ID_AVAILABLE = 7311
    private const val ID_APPLIED = 7312

    private fun ensureChannels(c: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = c.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CH_AVAILABLE, AppLang.t("نسخهٔ جدید فونت‌ها", "New font versions"), NotificationManager.IMPORTANCE_DEFAULT)
            )
            nm.createNotificationChannel(
                NotificationChannel(CH_APPLIED, AppLang.t("به‌روزرسانی خودکار فونت‌ها", "Automatic font updates"), NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    private fun openScreen(c: Context, requestCode: Int): PendingIntent {
        val intent = Intent(c, FontDownloadActivity::class.java)
            .putExtra(FontDownloadActivity.EXTRA_FOR_APP, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(
            c, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /** @return true اگر اعلان واقعاً نمایش داده شد (تا برای همان نسخه دوباره ارسال نشود) */
    fun showAvailable(c: Context, fonts: List<FontRemote.RemoteFont>): Boolean {
        if (fonts.isEmpty()) return false
        val mgr = NotificationManagerCompat.from(c)
        if (!mgr.areNotificationsEnabled()) return false
        ensureChannels(c)

        fun line(f: FontRemote.RemoteFont): String =
            if (f.revisionMilli > 0L) AppLang.t("${f.family} ← نسخهٔ ${FontMeta.displayVersion(f.revisionMilli)}", "${f.family} ← version ${FontMeta.displayVersion(f.revisionMilli)}") else f.family

        val title = if (fonts.size == 1) {
            AppLang.t("نسخهٔ جدید فونت «${fonts[0].family}» منتشر شد", "A new version of the font “${fonts[0].family}” was released")
        } else {
            AppLang.t("نسخهٔ جدید برای ${TehranTime.faDigits(fonts.size.toString())} فونت منتشر شد", "A new version was released for ${TehranTime.faDigits(fonts.size.toString())} fonts")
        }
        val big = fonts.take(8).joinToString("\n") { line(it) } +
            (if (fonts.size > 8) "\n…" else "")
        val n = NotificationCompat.Builder(c, CH_AVAILABLE)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title)
            .setContentText(line(fonts[0]))
            .setStyle(NotificationCompat.BigTextStyle().bigText(big))
            .setContentIntent(openScreen(c, ID_AVAILABLE))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        return try {
            mgr.notify(ID_AVAILABLE, n)
            true
        } catch (_: SecurityException) {
            false // اجازهٔ اعلان داده نشده؛ دفعهٔ بعد دوباره تلاش می‌شود
        }
    }

    fun showAutoUpdated(c: Context, families: List<String>) {
        if (families.isEmpty()) return
        val mgr = NotificationManagerCompat.from(c)
        if (!mgr.areNotificationsEnabled()) return
        ensureChannels(c)
        val title = if (families.size == 1) {
            AppLang.t("فونت «${families[0]}» به‌روزرسانی شد", "The font “${families[0]}” was updated")
        } else {
            AppLang.t("${TehranTime.faDigits(families.size.toString())} فونت به‌صورت خودکار به‌روزرسانی شد", "${TehranTime.faDigits(families.size.toString())} fonts were updated automatically")
        }
        val n = NotificationCompat.Builder(c, CH_APPLIED)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title)
            .setContentText(families.take(4).joinToString("، "))
            .setContentIntent(openScreen(c, ID_APPLIED))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        try {
            mgr.notify(ID_APPLIED, n)
        } catch (_: SecurityException) {
        }
    }

    fun cancelAvailable(c: Context) {
        try {
            NotificationManagerCompat.from(c).cancel(ID_AVAILABLE)
        } catch (_: Exception) {
        }
    }
}
