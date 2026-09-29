package com.example.persianfontkeyboard

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * چک دوره‌ای نسخهٔ جدید در پس‌زمینه (حتی وقتی اپ بسته است).
 *
 * - فقط وقتی بروزرسانی خودکار روشن باشد کار می‌کند.
 * - اگر نسخهٔ جدیدی باشد، یک اعلان نشان می‌دهد؛ با زدن روی اعلان، اپ باز می‌شود
 *   و همان مسیر دانلود و نصب خودکار اجرا می‌شود.
 * - برای هر نسخه فقط یک بار اعلان می‌دهد.
 */
class UpdateWorker(
    context: Context,
    params: WorkerParameters
) : Worker(context, params) {

    override fun doWork(): Result {
        val ctx = applicationContext

        try {
            if (!UpdateChecker.isAutoUpdateEnabled(ctx)) return Result.success()

            val result = UpdateChecker.checkForUpdateBlocking()
            if (result is UpdateChecker.CheckResult.UpdateAvailable) {
                val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                val lastNotified = prefs.getString(KEY_LAST_NOTIFIED, "") ?: ""

                if (lastNotified != result.latestVersion &&
                    showUpdateNotification(ctx, result.latestVersion)
                ) {
                    prefs.edit().putString(KEY_LAST_NOTIFIED, result.latestVersion).apply()
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Background update check failed", e)
        }

        // خطای شبکه و مانند آن: منتظر نوبت بعدی می‌مانیم تا سهمیهٔ API گیت‌هاب هدر نرود
        return Result.success()
    }

    private fun showUpdateNotification(ctx: Context, version: String): Boolean {
        val manager = NotificationManagerCompat.from(ctx)
        if (!manager.areNotificationsEnabled()) return false

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ctx.getSystemService(NotificationManager::class.java)
                .createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        "بروزرسانی برنامه",
                        NotificationManager.IMPORTANCE_DEFAULT
                    )
                )
        }

        val openIntent = Intent(ctx, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            putExtra(EXTRA_CHECK_UPDATE, true)
        }
        val pending = PendingIntent.getActivity(
            ctx,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("نسخهٔ جدید دبیره ایرانی آماده است")
            .setContentText("نسخهٔ $version؛ برای دانلود و نصب اینجا را لمس کنید")
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        return try {
            manager.notify(NOTIFICATION_ID, notification)
            true
        } catch (e: SecurityException) {
            Log.e(TAG, "Notification permission missing", e)
            false
        }
    }

    companion object {
        private const val TAG = "UpdateWorker"
        private const val WORK_NAME = "background_update_check"
        private const val CHANNEL_ID = "app_update"
        private const val NOTIFICATION_ID = 4101
        private const val PREFS = "update_prefs"
        private const val KEY_LAST_NOTIFIED = "last_notified_version"

        /** اکسترایی که اعلان به MainActivity می‌دهد تا چک و نصب را شروع کند */
        const val EXTRA_CHECK_UPDATE = "extra_check_update"

        /** زمان‌بندی چک هر ۱۲ ساعت (فقط با اینترنت). اگر قبلاً زمان‌بندی شده، دست نمی‌زند. */
        fun schedule(context: Context) {
            try {
                val request = PeriodicWorkRequestBuilder<UpdateWorker>(12, TimeUnit.HOURS)
                    .setConstraints(
                        Constraints.Builder()
                            .setRequiredNetworkType(NetworkType.CONNECTED)
                            .build()
                    )
                    .build()

                WorkManager.getInstance(context.applicationContext)
                    .enqueueUniquePeriodicWork(
                        WORK_NAME,
                        ExistingPeriodicWorkPolicy.KEEP,
                        request
                    )
            } catch (e: Exception) {
                Log.e(TAG, "Cannot schedule background check", e)
            }
        }

        fun cancel(context: Context) {
            try {
                WorkManager.getInstance(context.applicationContext).cancelUniqueWork(WORK_NAME)
            } catch (e: Exception) {
                Log.e(TAG, "Cannot cancel background check", e)
            }
        }
    }
}
