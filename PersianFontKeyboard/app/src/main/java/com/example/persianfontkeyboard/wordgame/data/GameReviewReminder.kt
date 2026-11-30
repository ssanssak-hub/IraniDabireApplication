package com.example.persianfontkeyboard.wordgame.data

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
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.wordgame.domain.DailyChallenge
import com.example.persianfontkeyboard.wordgame.ui.WordGameActivity
import java.util.Calendar
import java.util.concurrent.TimeUnit

/**
 * یادآور روزانهٔ «مرور واژه‌های بازی» (ساعت ۱۹): اگر طبق مرور فاصله‌دار واژه‌ای موعدش رسیده باشد، اعلانی با
 * شمار آن‌ها می‌آید؛ اگر چیزی برای مرور نباشد اعلانی نمی‌آید. روشن/خاموش از تنظیمات بازی.
 */
object GameReviewReminder {
    private const val PREFS = "word_game_reminder"
    private const val KEY_ENABLED = "enabled"
    private const val WORK_NAME = "word_game_review_reminder"
    const val CHANNEL_ID = "word_game_review"
    const val NOTIFICATION_ID = 4311
    private const val HOUR = 19

    fun isEnabled(c: Context): Boolean =
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, false)

    fun setEnabled(c: Context, enabled: Boolean) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, enabled).apply()
        try {
            val wm = WorkManager.getInstance(c.applicationContext)
            if (enabled) {
                val request = PeriodicWorkRequestBuilder<GameReviewReminderWorker>(24, TimeUnit.HOURS)
                    .setInitialDelay(delayUntilEvening(), TimeUnit.MILLISECONDS)
                    .build()
                wm.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
            } else {
                wm.cancelUniqueWork(WORK_NAME)
            }
        } catch (e: Exception) {
            Log.e("GameReviewReminder", "Cannot (un)schedule", e)
        }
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

    /** اعلان را نشان می‌دهد؛ اگر واژه‌ای برای مرور نیست یا اجازه ندارد false برمی‌گرداند. */
    fun showNotification(c: Context): Boolean {
        val manager = NotificationManagerCompat.from(c)
        if (!manager.areNotificationsEnabled()) return false
        val due = GameSrs.dueCount(c, DailyChallenge.dayNumber())
        if (due <= 0) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            c.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, AppLang.t("یادآور مرور بازی واژگان", "Word game review reminder"), NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
        val open = Intent(c, WordGameActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pending = PendingIntent.getActivity(c, 2, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(c, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_info_details)
            .setContentTitle(AppLang.t("وقت مرور واژه‌های بازی است", "Time to review your game words"))
            .setContentText(AppLang.t("$due واژه برای مرور امروز آماده است", "$due words are ready for today's review"))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        return try {
            manager.notify(NOTIFICATION_ID, n)
            true
        } catch (e: SecurityException) {
            false
        }
    }
}

class GameReviewReminderWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        try {
            if (GameReviewReminder.isEnabled(applicationContext)) GameReviewReminder.showNotification(applicationContext)
        } catch (e: Exception) {
            Log.e("GameReviewReminder", "Worker failed", e)
        }
        return Result.success()
    }
}
