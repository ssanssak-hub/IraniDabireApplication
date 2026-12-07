package com.example.persianfontkeyboard.translate

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.persianfontkeyboard.AppLang

/**
 * اعلان پیشرفت ترجمهٔ فایل‌ها + سرویس پیش‌زمینهٔ سبک تا وقتی کاربر برنامه را می‌بندد (دکمهٔ خانه) یا
 * به برنامه‌ٔ دیگر می‌رود، سیستم پردازش را نکُشد و ترجمه ادامه یابد. خود کار همچنان در صفحهٔ ترجمهٔ فایل اجرا می‌شود؛
 * با بستن کامل صفحه متوقف می‌شود و بخش‌های تمام‌شده برای «ادامهٔ کار قبلی» می‌مانند.
 */
object TranslateJobNotifier {
    const val CHANNEL = "translate_job"
    const val ID = 4107

    private fun nm(c: Context) = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    fun build(c: Context, text: String, done: Int, max: Int): Notification {
        if (Build.VERSION.SDK_INT >= 26) {
            nm(c).createNotificationChannel(
                NotificationChannel(CHANNEL, AppLang.t("ترجمهٔ فایل‌ها", "File translation"), NotificationManager.IMPORTANCE_LOW)
            )
        }
        val open = PendingIntent.getActivity(
            c, 0, Intent(c, TranslateFileActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(c, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle(AppLang.t("در حال ترجمهٔ فایل‌ها…", "Translating files…"))
            .setContentText(text.take(120))
            .setProgress(max.coerceAtLeast(1), done.coerceIn(0, max.coerceAtLeast(1)), max <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .build()
    }

    fun start(c: Context) {
        try {
            val i = Intent(c, TranslateKeepAliveService::class.java)
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i) else c.startService(i)
        } catch (_: Throwable) { /* اگر اجازه نبود، ترجمه بدون اعلان ادامه می‌یابد */ }
    }

    fun update(c: Context, text: String, done: Int, max: Int) {
        try { nm(c).notify(ID, build(c, text, done, max)) } catch (_: Throwable) { }
    }

    fun stop(c: Context) {
        try { c.stopService(Intent(c, TranslateKeepAliveService::class.java)) } catch (_: Throwable) { }
    }
}

class TranslateKeepAliveService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = TranslateJobNotifier.build(this, AppLang.t("آماده‌سازی…", "Preparing…"), 0, 0)
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(TranslateJobNotifier.ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else startForeground(TranslateJobNotifier.ID, n)
        } catch (_: Throwable) {
            stopSelf()
        }
        return START_NOT_STICKY
    }
}
