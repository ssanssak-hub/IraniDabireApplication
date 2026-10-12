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
import java.util.concurrent.atomic.AtomicBoolean

/**
 * چسباندن زیرنویس روی یک یا چند فیلم (به‌صورت صف؛ فیلم‌ها یکی‌یکی پردازش می‌شوند).
 *
 * ورودی جدید: EXTRA_INPUTS / EXTRA_OUTPUTS (لیست هم‌اندازه) و EXTRA_DURATIONS.
 * ورودی قدیمی تک‌فیلمی (EXTRA_INPUT / EXTRA_OUTPUT / EXTRA_DURATION) هم هنوز کار می‌کند.
 */
class SubtitleProcessingService : Service() {
    companion object {
        const val ACTION_START = "com.example.persianfontkeyboard.SUBTITLE_START"
        const val ACTION_CANCEL = "com.example.persianfontkeyboard.SUBTITLE_CANCEL"
        const val ACTION_PROGRESS = "com.example.persianfontkeyboard.SUBTITLE_PROGRESS"
        const val ACTION_FINISHED = "com.example.persianfontkeyboard.SUBTITLE_FINISHED"
        const val EXTRA_INPUT = "input"
        const val EXTRA_ASS = "ass"
        const val EXTRA_OUTPUT = "output"
        const val EXTRA_FILTER = "filter"
        const val EXTRA_REMOVE_AUDIO = "remove_original_audio"
        const val EXTRA_DURATION = "duration"
        const val EXTRA_INPUTS = "inputs"
        const val EXTRA_OUTPUTS = "outputs"
        const val EXTRA_DURATIONS = "durations"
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
            // startForegroundService همیشه باید به startForeground برسد، حتی وقتی پردازش دیگری در جریان است؛
            // وگرنه اندروید برنامه را با خطای «سرویس پیش‌زمینه شروع نشد» می‌بندد.
            startForeground(NOTIFICATION_ID, notification(0, "در حال پردازش زیرنویس…"))
            if (!running) {
                running = true
                cancelRequested = false
                start(intent)
            }
        }
        return START_NOT_STICKY
    }

    private fun start(i: Intent) {
        val filter = i.getStringExtra(EXTRA_FILTER)
        val removeAudio = i.getBooleanExtra(EXTRA_REMOVE_AUDIO, false)
        val inputs: List<String>? = i.getStringArrayListExtra(EXTRA_INPUTS)
            ?: i.getStringExtra(EXTRA_INPUT)?.let { listOf(it) }
        val outputs: List<String>? = i.getStringArrayListExtra(EXTRA_OUTPUTS)
            ?: i.getStringExtra(EXTRA_OUTPUT)?.let { listOf(it) }
        val durations: DoubleArray = i.getDoubleArrayExtra(EXTRA_DURATIONS)
            ?: doubleArrayOf(i.getDoubleExtra(EXTRA_DURATION, 0.0))

        if (filter == null || inputs.isNullOrEmpty() || outputs == null || inputs.size != outputs.size) {
            finishAll(0, 0, false, null)
            return
        }

        val fontsDir = File(filesDir, "ffmpeg_fonts")
        FFmpegKitConfig.setFontDirectoryList(this, listOf(fontsDir.absolutePath, "/system/fonts"), emptyMap())
        runNext(inputs, outputs, durations, filter, removeAudio, 0, 0)
    }

    /** پردازش فیلم شمارهٔ [index]؛ بعد از تمام شدن، خودش سراغ فیلم بعدی می‌رود. */
    private fun runNext(
        inputs: List<String>,
        outputs: List<String>,
        durations: DoubleArray,
        filter: String,
        removeAudio: Boolean,
        index: Int,
        okCount: Int
    ) {
        val total = inputs.size
        if (index >= total || cancelRequested) {
            finishAll(total, okCount, cancelRequested && okCount < total, outputs.getOrNull(index - 1))
            return
        }

        val duration = durations.getOrElse(index) { 0.0 }
        val label = if (total > 1) {
            "فیلم ${PersianDigits.toPersian((index + 1).toString())} از ${PersianDigits.toPersian(total.toString())} — "
        } else ""
        getSystemService(NotificationManager::class.java)
            ?.notify(NOTIFICATION_ID, notification(overallPercent(index, 0.0, total), label + "در حال پردازش زیرنویس…"))

        val audioArgs = if (removeAudio) "-an" else "-c:a copy"
        val command = "-y -i \"${inputs[index]}\" -vf \"$filter\" -c:v mpeg4 -q:v 3 $audioArgs \"${outputs[index]}\""
        val done = AtomicBoolean(false)

        val session = FFmpegKit.executeAsync(command, { s ->
            val success = ReturnCode.isSuccess(s.returnCode)
            if (ReturnCode.isCancel(s.returnCode)) cancelRequested = true
            // خروجی ناقص نباید در «فیلم‌های ساخته شده» بماند
            if (!success) try { File(outputs[index]).delete() } catch (_: Exception) {}
            done.set(true)
            currentSessionId = null
            runNext(inputs, outputs, durations, filter, removeAudio, index + 1, if (success) okCount + 1 else okCount)
        }, { }, { st: Statistics ->
            val fraction = if (duration > 0) (st.time / 1000.0 / duration).coerceIn(0.0, 1.0) else 0.0
            val percent = (fraction * 100).toInt()
            sendBroadcast(
                Intent(ACTION_PROGRESS).setPackage(packageName)
                    .putExtra("percent", percent)
                    .putExtra("index", index + 1)
                    .putExtra("total", total)
            )
            val overall = overallPercent(index, fraction, total)
            getSystemService(NotificationManager::class.java)
                ?.notify(NOTIFICATION_ID, notification(overall, label + "در حال پردازش زیرنویس… ${PersianDigits.toPersian(percent.toString())}٪"))
        })

        if (!done.get()) {
            currentSessionId = session.sessionId
            // اگر لغو درست در فاصلهٔ شروع سشن رسیده باشد
            if (cancelRequested) FFmpegKit.cancel(session.sessionId)
        }
    }

    private fun overallPercent(index: Int, fraction: Double, total: Int): Int =
        (((index + fraction) / total) * 100).toInt().coerceIn(0, 100)

    private fun finishAll(total: Int, okCount: Int, cancelled: Boolean, lastOutput: String?) {
        running = false
        currentSessionId = null
        sendBroadcast(
            Intent(ACTION_FINISHED).setPackage(packageName)
                .putExtra("success", !cancelled && total > 0 && okCount == total)
                .putExtra("cancelled", cancelled)
                .putExtra("okCount", okCount)
                .putExtra("total", total)
                .putExtra("output", lastOutput)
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
            .setContentTitle("استودیوی زیرنویس")
            .setContentText(text)
            .setProgress(100, percent, false)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "لغو پردازش", cancel)
            .build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, "پردازش زیرنویس", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
