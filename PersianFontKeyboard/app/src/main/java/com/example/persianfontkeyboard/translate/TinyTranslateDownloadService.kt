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

/** سرویس پیش‌زمینه تا دانلود بسته‌های tinytranslate با بستن صفحه قطع نشود. خودِ دانلود در [TinyTranslatePacks] است. */
class TinyTranslateDownloadService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            val n = build(true, AppLang.t("در حال آماده‌سازی…", "Preparing…"), 0, 0)
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else startForeground(ID, n)
        } catch (_: Throwable) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_CANCEL) TinyTranslatePacks.cancel()
        TinyTranslatePacks.serviceListener = { update() }
        update()
        return START_NOT_STICKY
    }

    private fun update() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (TinyTranslatePacks.busy) {
            val p = TinyTranslatePacks.progress ?: return
            val percent = if (p.total > 0) (p.done * 100 / p.total).toInt() else 0
            nm.notify(ID, build(true, "${p.name} (${p.index}/${p.count})", percent, 100))
        } else {
            TinyTranslatePacks.serviceListener = null
            stopForeground(STOP_FOREGROUND_REMOVE)
            TinyTranslatePacks.lastError?.let { nm.notify(ID + 1, build(false, it, 0, -1)) }
            stopSelf()
        }
    }

    /** اندروید ۱۵: سقف زمانی سرویس dataSync؛ دانلود بعداً از همان‌جا ادامه می‌یابد. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        TinyTranslatePacks.cancel()
        stopSelf()
    }

    override fun onDestroy() {
        TinyTranslatePacks.serviceListener = null
        super.onDestroy()
    }

    private fun build(ongoing: Boolean, text: String, done: Int, max: Int): Notification {
        if (Build.VERSION.SDK_INT >= 26) {
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(
                NotificationChannel(CHANNEL, AppLang.t("دانلود مدل ترجمه", "Translation model download"), NotificationManager.IMPORTANCE_LOW)
            )
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, TinyTranslateActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val b = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(
                if (ongoing) AppLang.t("دانلود tinytranslate", "Downloading tinytranslate")
                else AppLang.t("دانلود tinytranslate ناموفق بود", "tinytranslate download failed")
            )
            .setContentText(text.take(120))
            .setContentIntent(open)
            .setOnlyAlertOnce(true)
            .setOngoing(ongoing)
        if (ongoing) {
            val cancel = PendingIntent.getService(
                this, 1, Intent(this, TinyTranslateDownloadService::class.java).setAction(ACTION_CANCEL),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            b.setProgress(max, done, max <= 0).addAction(0, AppLang.t("توقف", "Stop"), cancel)
        }
        return b.build()
    }

    companion object {
        private const val CHANNEL = "tinytranslate_download"
        private const val ID = 4131
        private const val ACTION_CANCEL = "tinytranslate.CANCEL"

        fun start(c: Context) {
            try {
                val i = Intent(c, TinyTranslateDownloadService::class.java)
                if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i) else c.startService(i)
            } catch (_: Throwable) { /* بدون اعلان هم دانلود ادامه می‌یابد */ }
        }
    }
}
