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
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFmpegKitConfig
import com.arthenica.ffmpegkit.ReturnCode
import com.arthenica.ffmpegkit.Statistics
import java.io.File
import java.io.Serializable
import java.util.concurrent.atomic.AtomicBoolean

/** یک فیلم در صف پردازش. همهٔ تنظیمات در [options] است (افکت، زیرنویس، موسیقی، لوگو، برش، سرعت و ...). */
class VideoJob(
    val input: String,
    val output: String,
    val durationSec: Double,
    val hasAudio: Boolean,
    val width: Int,
    val height: Int,
    val options: VideoCommandBuilder.Options
) : Serializable {
    companion object {
        private const val serialVersionUID = 5L
    }
}

/**
 * پردازش یک یا چند فیلم به‌صورت صف (یکی‌یکی) در سرویس پیش‌زمینه تا با بستن صفحه یا قفل‌شدن گوشی قطع نشود.
 * دستور FFmpeg را [VideoCommandBuilder] می‌سازد.
 */
class SubtitleProcessingService : Service() {
    companion object {
        const val ACTION_START = "com.example.persianfontkeyboard.SUBTITLE_START"
        const val ACTION_CANCEL = "com.example.persianfontkeyboard.SUBTITLE_CANCEL"
        const val ACTION_PROGRESS = "com.example.persianfontkeyboard.SUBTITLE_PROGRESS"
        const val ACTION_FINISHED = "com.example.persianfontkeyboard.SUBTITLE_FINISHED"
        const val EXTRA_JOBS = "jobs"
        private const val CHANNEL = "subtitle_processing"
        private const val CHANNEL_DONE = "subtitle_processing_done"
        private const val NOTIFICATION_ID = 7311
        private const val DONE_NOTIFICATION_ID = 7312

        @Volatile var currentSessionId: Long? = null
        @Volatile private var running = false
        @Volatile private var cancelRequested = false

        /** آیا همین الان فیلمی در حال ساخت است؟ (صفحهٔ استودیو هنگام بازشدن دوباره از این می‌پرسد) */
        val isRunning: Boolean get() = running
    }

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() { super.onCreate(); createChannel() }

    override fun onDestroy() {
        releaseWakeLock()
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            cancelRequested = true
            currentSessionId?.let { FFmpegKit.cancel(it) }
            if (!running) stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_START) {
            // startForegroundService همیشه باید به startForeground برسد، حتی وقتی پردازش دیگری در جریان است.
            startForeground(NOTIFICATION_ID, notification(0, AppLang.t("در حال پردازش فیلم…", "Processing the video…")))
            if (!running) {
                running = true
                cancelRequested = false
                start(intent)
            }
        }
        return START_NOT_STICKY
    }

    @Suppress("DEPRECATION")
    private fun start(i: Intent) {
        val raw = i.getSerializableExtra(EXTRA_JOBS) as? ArrayList<*>
        val jobs = raw?.filterIsInstance<VideoJob>() ?: emptyList()
        if (jobs.isEmpty()) {
            finishAll(0, 0, false, null, AppLang.t("فهرست پردازش خالی بود", "The processing list was empty"))
            return
        }
        val fontsDir = File(filesDir, "ffmpeg_fonts")
        FFmpegKitConfig.setFontDirectoryList(this, listOf(fontsDir.absolutePath, "/system/fonts"), emptyMap())
        acquireWakeLock()
        runNext(jobs, 0, 0, null)
    }

    /** پردازش فیلم شمارهٔ [index]؛ بعد از تمام‌شدن، خودش سراغ فیلم بعدی می‌رود. */
    private fun runNext(jobs: List<VideoJob>, index: Int, okCount: Int, lastError: String?) {
        val total = jobs.size
        if (index >= total || cancelRequested) {
            finishAll(total, okCount, cancelRequested && okCount < total, jobs.getOrNull(index - 1)?.output, lastError)
            return
        }
        val job = jobs[index]
        val outLen = VideoCommandBuilder.outputLength(job.durationSec, job.options)
        val label = if (total > 1) {
            AppLang.t("فیلم ${TehranTime.faDigits((index + 1).toString())} از ${TehranTime.faDigits(total.toString())} — ", "Video ${TehranTime.faDigits((index + 1).toString())} of ${TehranTime.faDigits(total.toString())} — ")
        } else ""
        getSystemService(NotificationManager::class.java)
            ?.notify(NOTIFICATION_ID, notification(overallPercent(index, 0.0, total), label + AppLang.t("در حال پردازش…", "Processing…")))

        val command = try {
            VideoCommandBuilder.build(job.input, job.output, job.durationSec, job.hasAudio, job.width, job.height, job.options)
        } catch (e: Exception) {
            runNext(jobs, index + 1, okCount, AppLang.t("ساخت دستور ناموفق بود", "Building the command failed"))
            return
        }
        val done = AtomicBoolean(false)

        val session = FFmpegKit.executeAsync(command, { s ->
            val success = ReturnCode.isSuccess(s.returnCode) && File(job.output).length() > 0
            if (ReturnCode.isCancel(s.returnCode)) cancelRequested = true
            var err: String? = lastError
            if (!success) {
                // خروجی ناقص نباید در «فیلم‌های ساخته شده» بماند
                try { File(job.output).delete() } catch (_: Exception) {}
                if (!cancelRequested) {
                    err = try { s.allLogsAsString?.takeLast(600) } catch (_: Exception) { null }
                }
            }
            done.set(true)
            currentSessionId = null
            runNext(jobs, index + 1, if (success) okCount + 1 else okCount, err)
        }, { }, { st: Statistics ->
            val fraction = if (outLen > 0) (st.time / 1000.0 / outLen).coerceIn(0.0, 1.0) else 0.0
            val percent = (fraction * 100).toInt()
            sendBroadcast(
                Intent(ACTION_PROGRESS).setPackage(packageName)
                    .putExtra("percent", percent)
                    .putExtra("index", index + 1)
                    .putExtra("total", total)
            )
            val overall = overallPercent(index, fraction, total)
            getSystemService(NotificationManager::class.java)
                ?.notify(NOTIFICATION_ID, notification(overall, label + AppLang.t("در حال پردازش… ${TehranTime.faDigits(percent.toString())}٪", "Processing… ${TehranTime.faDigits(percent.toString())}%")))
        })

        if (!done.get()) {
            currentSessionId = session.sessionId
            // اگر لغو درست در فاصلهٔ شروع سشن رسیده باشد
            if (cancelRequested) FFmpegKit.cancel(session.sessionId)
        }
    }

    private fun overallPercent(index: Int, fraction: Double, total: Int): Int =
        (((index + fraction) / total) * 100).toInt().coerceIn(0, 100)

    private fun finishAll(total: Int, okCount: Int, cancelled: Boolean, lastOutput: String?, error: String?) {
        running = false
        currentSessionId = null
        releaseWakeLock()
        sendBroadcast(
            Intent(ACTION_FINISHED).setPackage(packageName)
                .putExtra("success", !cancelled && total > 0 && okCount == total)
                .putExtra("cancelled", cancelled)
                .putExtra("okCount", okCount)
                .putExtra("total", total)
                .putExtra("output", lastOutput)
                .putExtra("error", error)
        )
        stopForeground(STOP_FOREGROUND_REMOVE)
        notifyDone(total, okCount, cancelled)
        stopSelf()
    }

    /**
     * وقتی کاربر در حالت «ساخت در پس‌زمینه» از صفحه بیرون رفته، تنها راه باخبرشدنش از پایان کار همین اعلان است
     * (قبلاً اعلان پیشرفت بی‌صدا ناپدید می‌شد). اگر صفحهٔ استودیو باز است، خودش پیام نشان می‌دهد.
     */
    private fun notifyDone(total: Int, okCount: Int, cancelled: Boolean) {
        if (cancelled || SubtitleBurnActivity.visibleNow) return
        try {
            val allOk = total > 0 && okCount == total
            val text = when {
                allOk && total > 1 -> AppLang.t("${TehranTime.faDigits(okCount.toString())} فیلم ساخته شد؛ برای دیدن لمس کنید", "${TehranTime.faDigits(okCount.toString())} videos were made; tap to view")
                allOk -> AppLang.t("فیلم ساخته شد؛ برای دیدن لمس کنید", "The video was made; tap to view")
                okCount > 0 -> AppLang.t("${TehranTime.faDigits(okCount.toString())} فیلم از ${TehranTime.faDigits(total.toString())} ساخته شد", "${TehranTime.faDigits(okCount.toString())} of ${TehranTime.faDigits(total.toString())} videos were made")
                else -> AppLang.t("ساخت فیلم کامل نشد؛ تنظیمات را ساده‌تر کنید و دوباره امتحان کنید", "Making the video didn't complete; simplify the settings and try again")
            }
            val open = PendingIntent.getActivity(
                this, 0,
                Intent(this, SubtitleLibraryActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val n = NotificationCompat.Builder(this, CHANNEL_DONE)
                .setSmallIcon(if (allOk) android.R.drawable.stat_sys_download_done else android.R.drawable.stat_notify_error)
                .setContentTitle(AppLang.t("استودیوی فیلم و زیرنویس", "Video and subtitle studio"))
                .setContentText(text)
                .setAutoCancel(true)
                .setContentIntent(open)
                .build()
            getSystemService(NotificationManager::class.java)?.notify(DONE_NOTIFICATION_ID, n)
        } catch (_: Exception) {
        }
    }

    /** بدون قفل بیداری، با خاموش‌شدن صفحه CPU کند می‌شد و ساخت فیلم چند برابر طول می‌کشید. */
    private fun acquireWakeLock() {
        try {
            releaseWakeLock()
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "dabire:subtitleburn").apply {
                acquire(3L * 60 * 60 * 1000)
            }
        } catch (_: Exception) {
        }
    }

    private fun releaseWakeLock() {
        try {
            wakeLock?.takeIf { it.isHeld }?.release()
        } catch (_: Exception) {
        }
        wakeLock = null
    }

    private fun notification(percent: Int, text: String): Notification {
        val cancel = PendingIntent.getService(
            this, 99, Intent(this, javaClass).setAction(ACTION_CANCEL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(AppLang.t("استودیوی فیلم و زیرنویس", "Video and subtitle studio"))
            .setContentText(text)
            .setProgress(100, percent, false)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, AppLang.t("لغو پردازش", "Cancel processing"), cancel)
            .build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, AppLang.t("پردازش فیلم و زیرنویس", "Video and subtitle processing"), NotificationManager.IMPORTANCE_LOW)
            )
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_DONE, AppLang.t("پایان ساخت فیلم", "Video making finished"), NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
