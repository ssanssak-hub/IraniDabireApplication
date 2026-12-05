package com.example.persianfontkeyboard

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/**
 * سرویس پیش‌زمینهٔ دانلود فیلم: تا وقتی دانلودی در جریان است، با بستن صفحه یا قفل‌شدن گوشی قطع نمی‌شود.
 * خودِ دانلود در [MovieDownloadManager] انجام می‌شود؛ این سرویس فقط اعلان پیشرفت و قفل بیداری را نگه می‌دارد
 * و وقتی دانلود فعالی نماند، خودش را می‌بندد.
 */
class MovieDownloadService : Service(), MovieDownloadManager.Listener {

    companion object {
        const val ACTION_PAUSE_ALL = "com.example.persianfontkeyboard.MOVIE_PAUSE_ALL"
        private const val CHANNEL = "movie_download"
        private const val CHANNEL_DONE = "movie_download_done"
        private const val NOTIFICATION_ID = 7321
        private const val DONE_NOTIFICATION_ID = 7322

        /** اگر دانلود فعالی هست سرویس را (دوباره) راه می‌اندازد تا اعلان به‌روز بماند. */
        fun sync(context: Context) {
            try {
                if (MovieDownloadManager.activeCount() > 0) {
                    ContextCompat.startForegroundService(context, Intent(context, MovieDownloadService::class.java))
                }
            } catch (_: Exception) {
                // شروع سرویس از پس‌زمینه ممکن است در بعضی نسخه‌ها مجاز نباشد؛ دانلود بدون اعلان ادامه می‌یابد
            }
        }
    }

    private var wakeLock: PowerManager.WakeLock? = null
    private var lastUpdate = 0L

    override fun onCreate() {
        super.onCreate()
        MovieDownloadManager.ensure(this)
        createChannels()
        MovieDownloadManager.addListener(this)
        acquireWakeLock()
    }

    override fun onDestroy() {
        MovieDownloadManager.removeListener(this)
        releaseWakeLock()
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // startForegroundService همیشه باید به startForeground برسد
        startForeground(NOTIFICATION_ID, buildNotification())
        if (intent?.action == ACTION_PAUSE_ALL) MovieDownloadManager.pauseAll()
        if (MovieDownloadManager.activeCount() == 0) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDownloadChanged(task: MovieDownload) {
        if (task.state == DlState.COMPLETED) notifyDone(task)
        if (MovieDownloadManager.activeCount() == 0) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        val now = System.currentTimeMillis()
        if (now - lastUpdate < 1000 && task.state == DlState.DOWNLOADING) return
        lastUpdate = now
        try {
            getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, buildNotification())
        } catch (_: Exception) {
        }
    }

    private fun buildNotification(): Notification {
        val active = MovieDownloadManager.all().filter { it.isActive }
        val fa = !AppLang.isEnglish
        val current = active.firstOrNull { it.state == DlState.DOWNLOADING } ?: active.firstOrNull()
        val title = AppLang.t("دانلود فیلم", "Downloading movie")
        val text = when {
            current == null -> AppLang.t("آماده‌سازی…", "Preparing…")
            current.state == DlState.PROCESSING ->
                AppLang.t("تبدیل کیفیت «${current.title}»… ${TehranTime.faDigits(current.processPercent.toString())}٪", "Converting “${current.title}”… ${current.processPercent}%")
            else -> {
                val extra = if (active.size > 1) AppLang.t(" (+${TehranTime.faDigits((active.size - 1).toString())} دیگر)", " (+${active.size - 1} more)") else ""
                TehranTime.faDigits("${current.percent()}") + (if (fa) "٪ " else "% ") + "• " +
                    MovieFormat.speed(current.speedBps, fa).let { TehranTime.faDigits(it) } + " • " + current.title + extra
            }
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, LiveMovieActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val pauseAll = PendingIntent.getService(
            this, 98, Intent(this, MovieDownloadService::class.java).setAction(ACTION_PAUSE_ALL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val pct = current?.let { if (it.state == DlState.PROCESSING) it.processPercent else it.percent() } ?: 0
        val indeterminate = current != null && current.state == DlState.DOWNLOADING && current.totalBytes <= 0
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(text)
            .setProgress(100, pct, indeterminate)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(android.R.drawable.ic_media_pause, AppLang.t("توقف همه", "Pause all"), pauseAll)
            .build()
    }

    private fun notifyDone(task: MovieDownload) {
        try {
            val open = PendingIntent.getActivity(
                this, 1, Intent(this, LiveMovieActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val n = NotificationCompat.Builder(this, CHANNEL_DONE)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(AppLang.t("دانلود فیلم تمام شد", "Movie download finished"))
                .setContentText(task.title)
                .setAutoCancel(true)
                .setContentIntent(open)
                .build()
            getSystemService(NotificationManager::class.java)?.notify(DONE_NOTIFICATION_ID, n)
        } catch (_: Exception) {
        }
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, AppLang.t("دانلود فیلم", "Movie downloads"), NotificationManager.IMPORTANCE_LOW))
            nm.createNotificationChannel(NotificationChannel(CHANNEL_DONE, AppLang.t("پایان دانلود فیلم", "Movie download finished"), NotificationManager.IMPORTANCE_DEFAULT))
        }
    }

    private fun acquireWakeLock() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "dabire:moviedownload").apply { acquire(4L * 60 * 60 * 1000) }
        } catch (_: Exception) {
        }
    }

    private fun releaseWakeLock() {
        try { wakeLock?.takeIf { it.isHeld }?.release() } catch (_: Exception) {}
        wakeLock = null
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
