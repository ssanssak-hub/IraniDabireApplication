package com.example.persianfontkeyboard

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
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
        private const val NOTIFICATION_ID = 7311

        @Volatile var currentSessionId: Long? = null
        @Volatile private var running = false
        @Volatile private var cancelRequested = false
    }

    override fun onCreate() { super.onCreate(); createChannel() }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            cancelRequested = true
            currentSessionId?.let { FFmpegKit.cancel(it) }
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_START) {
            // startForegroundService همیشه باید به startForeground برسد، حتی وقتی پردازش دیگری در جریان است.
            startForeground(NOTIFICATION_ID, notification(0, "در حال پردازش فیلم…"))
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
            finishAll(0, 0, false, null, "فهرست پردازش خالی بود")
            return
        }
        val fontsDir = File(filesDir, "ffmpeg_fonts")
        FFmpegKitConfig.setFontDirectoryList(this, listOf(fontsDir.absolutePath, "/system/fonts"), emptyMap())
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
            "فیلم ${PersianDigits.toPersian((index + 1).toString())} از ${PersianDigits.toPersian(total.toString())} — "
        } else ""
        getSystemService(NotificationManager::class.java)
            ?.notify(NOTIFICATION_ID, notification(overallPercent(index, 0.0, total), label + "در حال پردازش…"))

        val command = try {
            VideoCommandBuilder.build(job.input, job.output, job.durationSec, job.hasAudio, job.width, job.height, job.options)
        } catch (e: Exception) {
            runNext(jobs, index + 1, okCount, "ساخت دستور ناموفق بود")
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
                ?.notify(NOTIFICATION_ID, notification(overall, label + "در حال پردازش… ${PersianDigits.toPersian(percent.toString())}٪"))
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
        stopSelf()
    }

    private fun notification(percent: Int, text: String): Notification {
        val cancel = PendingIntent.getService(
            this, 99, Intent(this, javaClass).setAction(ACTION_CANCEL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("استودیوی فیلم و زیرنویس")
            .setContentText(text)
            .setProgress(100, percent, false)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "لغو پردازش", cancel)
            .build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, "پردازش فیلم و زیرنویس", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
