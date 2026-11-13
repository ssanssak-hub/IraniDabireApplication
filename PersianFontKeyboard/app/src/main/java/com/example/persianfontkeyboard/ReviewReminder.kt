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
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.Calendar
import java.util.concurrent.TimeUnit

/**
 * یادآور روزانهٔ «کارت‌های مرور»: هر روز ساعت ۱۹ اگر از واژه‌های ستاره‌دار کارتی سررسید شده باشد،
 * اعلانی با تعداد کارت‌ها می‌آید. اگر کارتی برای مرور نباشد اعلانی نمی‌آید.
 *
 * وضعیت روشن/خاموش در «review_prefs» است (در پشتیبان‌گیری هم می‌آید).
 */
object ReviewReminder {

    private const val PREFS = "review_prefs"
    private const val KEY_ENABLED = "reminder_enabled"
    private const val WORK_NAME = "review_reminder_notification"
    const val CHANNEL_ID = "review_reminder"
    const val NOTIFICATION_ID = 4203
    private const val HOUR = 19

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, enabled).apply()
        if (enabled) schedule(context) else cancel(context)
    }

    private fun delayUntilEvening(): Long {
        val now = Calendar.getInstance()
        val next = (now.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, HOUR)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (!after(now)) add(Calendar.DAY_OF_YEAR, 1)
        }
        return next.timeInMillis - now.timeInMillis
    }

    private fun schedule(context: Context) {
        try {
            val request = PeriodicWorkRequestBuilder<ReviewReminderWorker>(24, TimeUnit.HOURS)
                .setInitialDelay(delayUntilEvening(), TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        } catch (e: Exception) {
            Log.e("ReviewReminder", "Cannot schedule", e)
        }
    }

    private fun cancel(context: Context) {
        try {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(WORK_NAME)
        } catch (e: Exception) {
            Log.e("ReviewReminder", "Cannot cancel", e)
        }
    }

    /** تعداد کارت‌های سررسیدشدهٔ علاقه‌مندی‌ها (همان مجموعهٔ «علاقه‌مندی‌های من» در کارت‌های مرور). */
    fun dueCount(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val today = DailyWord.dayNumber()
        var count = 0
        for (script in AncientScript.values()) {
            val favs = WordFavorites.get(context, script)
            if (favs.isEmpty()) continue
            for (w in CommonWords.forScript(script)) {
                if (!favs.contains(w.key)) continue
                if (prefs.getLong("due_${w.key}", 0L) > today) continue
                if (w.converted().isNotBlank()) count++
            }
        }
        return count
    }

    /** اعلان را نشان می‌دهد؛ اگر کارتی نیست یا اجازه ندارد false برمی‌گرداند. */
    fun showNotification(context: Context): Boolean {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return false
        val due = dueCount(context)
        if (due <= 0) return false

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, AppLang.t("یادآور مرور کارت‌ها", "Card review reminder"), NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
        val open = Intent(context, ReviewCardsActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pending = PendingIntent.getActivity(
            context, 1, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_info_details)
            .setContentTitle(AppLang.t("وقت مرور واژه‌هاست", "Time to review words"))
            .setContentText(AppLang.t("$due کارت برای مرور امروز آماده است", "$due cards are ready for today's review"))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        return try {
            manager.notify(NOTIFICATION_ID, notification)
            true
        } catch (e: SecurityException) {
            Log.e("ReviewReminder", "Notification permission missing", e)
            false
        }
    }
}

/** کارگر روزانهٔ یادآور مرور. */
class ReviewReminderWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val ctx = applicationContext
        try {
            if (ReviewReminder.isEnabled(ctx)) ReviewReminder.showNotification(ctx)
        } catch (e: Exception) {
            Log.e("ReviewReminder", "Worker failed", e)
        }
        return Result.success()
    }
}
