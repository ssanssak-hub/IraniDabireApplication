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
import java.io.File

/** وضعیت کار جاری سرویس؛ صفحهٔ «استخراج خودکار زیرنویس» هنگام بازشدن از اینجا می‌خواند. */
object AutoSubState {
    @Volatile var busy = false
    @Volatile var job = ""                 // "download" | "transcribe" | ""
    @Volatile var percent = 0
    @Volatile var message = ""
    @Volatile var error: String? = null
    @Volatile var resultPath: String? = null
    @Volatile var videoPath: String? = null
}

/**
 * سرویس پیش‌زمینه برای دو کار طولانی:
 *  - دانلود مدل تشخیص گفتار (قابل‌ازسرگیری)
 *  - استخراج زیرنویس از صدای فیلم (استخراج صدا ← Vosk یا Whisper ← خط‌های زیرنویس ← فایل SRT)
 * پیشرفت با پخش همگانی (broadcast) به صفحه می‌رسد و در اعلان هم دیده می‌شود.
 */
class AutoSubtitleService : Service() {

    companion object {
        const val ACTION_TRANSCRIBE = "com.example.persianfontkeyboard.AUTOSUB_TRANSCRIBE"
        const val ACTION_DOWNLOAD = "com.example.persianfontkeyboard.AUTOSUB_DOWNLOAD"
        const val ACTION_CANCEL = "com.example.persianfontkeyboard.AUTOSUB_CANCEL"
        const val ACTION_EVENT = "com.example.persianfontkeyboard.AUTOSUB_EVENT"

        const val EXTRA_VIDEO = "video"
        const val EXTRA_MODEL = "model"
        const val EXTRA_LANG = "lang"
        const val EXTRA_CLEAN = "clean"
        const val EXTRA_MAX_CHARS = "max_chars"
        const val EXTRA_THREADS = "threads"
        const val EXTRA_BEAM = "beam"

        private const val CHANNEL = "auto_subtitle"
        private const val NOTIFICATION_ID = 7421
        private const val DONE_ID = 7422

        @Volatile private var cancelRequested = false
    }

    private class Cancelled : Exception()

    private var worker: Thread? = null
    private var wakeLock: PowerManager.WakeLock? = null
    @Volatile private var whisper: WhisperEngine? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                cancelRequested = true
                AudioExtractor.cancel()
                whisper?.abort()
                if (!AutoSubState.busy) stopSelf()
            }
            ACTION_DOWNLOAD, ACTION_TRANSCRIBE -> {
                // startForegroundService باید همیشه به startForeground برسد
                startForeground(NOTIFICATION_ID, notification(AppLang.t("آماده‌سازی…", "Preparing…"), 0, false))
                if (!AutoSubState.busy) {
                    AutoSubState.busy = true
                    AutoSubState.error = null
                    AutoSubState.resultPath = null
                    cancelRequested = false
                    val request = intent
                    worker = Thread {
                        acquireWakeLock()
                        try {
                            if (request.action == ACTION_DOWNLOAD) runDownload(request) else runTranscribe(request)
                        } finally {
                            releaseWakeLock()
                            AutoSubState.busy = false
                            broadcast()
                            stopForeground(STOP_FOREGROUND_REMOVE)
                            stopSelf()
                        }
                    }.also { it.start() }
                }
            }
        }
        return START_NOT_STICKY
    }

    // ---------------------------------------------------------------------------------
    // دانلود مدل
    // ---------------------------------------------------------------------------------

    private fun runDownload(i: Intent) {
        val model = SpeechModels.byId(i.getStringExtra(EXTRA_MODEL))
        if (model == null) {
            fail("download", AppLang.t("مدل ناشناخته است", "The model is unknown"))
            return
        }
        AutoSubState.job = "download"
        update(0, AppLang.t("در حال دانلود ${model.title}…", "Downloading ${model.title}…"))
        val error = SpeechModels.download(this, model, { done, total ->
            val mb = done / 1_048_576
            val totalMb = if (total > 0) total / 1_048_576 else model.sizeMb.toLong()
            val percent = if (total > 0) (done * 100 / total).toInt() else 0
            update(percent, AppLang.t("دانلود ${model.title}: $mb از $totalMb مگابایت", "Downloading ${model.title}: $mb of $totalMb MB"))
        }, { cancelRequested })
        when {
            error == null -> finish("download", AppLang.t("مدل نصب شد ✓", "Model installed ✓"), null)
            cancelRequested -> finish("download", AppLang.t("دانلود لغو شد؛ بعداً ادامه می‌یابد", "The download was canceled; it resumes later"), null)
            else -> fail("download", error)
        }
    }

    // ---------------------------------------------------------------------------------
    // استخراج زیرنویس
    // ---------------------------------------------------------------------------------

    private fun runTranscribe(i: Intent) {
        AutoSubState.job = "transcribe"
        val video = i.getStringExtra(EXTRA_VIDEO)
        val model = SpeechModels.byId(i.getStringExtra(EXTRA_MODEL))
        if (video == null || !File(video).isFile) {
            fail("transcribe", AppLang.t("فایل فیلم پیدا نشد؛ دوباره فیلم را انتخاب کنید", "The video file wasn't found; choose the video again"))
            return
        }
        if (model == null || !SpeechModels.isInstalled(this, model)) {
            fail("transcribe", AppLang.t("مدل هنوز نصب نشده است", "The model isn't installed yet"))
            return
        }
        val language = i.getStringExtra(EXTRA_LANG) ?: "fa"
        val cleanup = i.getBooleanExtra(EXTRA_CLEAN, true)
        val maxChars = i.getIntExtra(EXTRA_MAX_CHARS, 38)
        val threads = i.getIntExtra(EXTRA_THREADS, 0).takeIf { it > 0 }
            ?: Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
        val beam = i.getIntExtra(EXTRA_BEAM, 1)

        val dir = File(cacheDir, "auto_subtitles").apply { mkdirs() }
        dir.listFiles()?.forEach {
            if (it.name.endsWith(".pcm") || System.currentTimeMillis() - it.lastModified() > 7L * 24 * 3600 * 1000) it.delete()
        }
        val pcm = File(dir, "audio_${System.currentTimeMillis()}.pcm")

        try {
            update(0, AppLang.t("استخراج صدا از فیلم…", "Extracting audio from the video…"))
            AudioExtractor.extract(video, pcm, cleanup)
            if (cancelRequested) throw Cancelled()

            val modelPath = SpeechModels.target(this, model).absolutePath
            val persian = if (model.engine == SpeechModels.Engine.VOSK) model.id.contains("-fa") else language == "fa"

            val lines: List<SubtitleLine> = if (model.engine == SpeechModels.Engine.VOSK) {
                update(0, AppLang.t("بارگذاری مدل Vosk…", "Loading the Vosk model…"))
                val words = VoskEngine.transcribe(modelPath, pcm, { p -> update(p, AppLang.t("تشخیص گفتار (Vosk): $p٪", "Speech recognition (Vosk): $p%")) }, { cancelRequested })
                if (cancelRequested) throw Cancelled()
                SubtitleSegmenter.fromWords(words, maxChars, persian)
            } else {
                update(0, AppLang.t("بارگذاری مدل Whisper…", "Loading the Whisper model…"))
                val engine = WhisperEngine(modelPath)
                whisper = engine
                try {
                    engine.load()
                    val segs = engine.transcribe(pcm, language, threads, beam, { p -> update(p, AppLang.t("تشخیص گفتار (Whisper): $p٪", "Speech recognition (Whisper): $p%")) }, { cancelRequested })
                    if (cancelRequested) throw Cancelled()
                    SubtitleSegmenter.fromSegments(segs, maxChars, persian)
                } finally {
                    engine.close()
                    whisper = null
                }
            }

            if (lines.isEmpty()) {
                fail("transcribe", AppLang.t("گفتاری شناخته نشد. زبان یا مدل دیگری را امتحان کنید.", "No speech was recognized. Try another language or model."))
                return
            }
            val srt = File(dir, "auto_${System.currentTimeMillis()}.srt")
            srt.writeText(SubtitleSegmenter.toSrt(lines), Charsets.UTF_8)
            finish("transcribe", AppLang.t("${lines.size} خط زیرنویس ساخته شد ✓", "${lines.size} subtitle lines were created ✓"), srt.absolutePath)
        } catch (_: Cancelled) {
            finish("transcribe", AppLang.t("استخراج لغو شد", "Extraction was canceled"), null)
        } catch (e: AudioExtractor.ExtractException) {
            if (cancelRequested) finish("transcribe", AppLang.t("استخراج لغو شد", "Extraction was canceled"), null) else fail("transcribe", e.message ?: AppLang.t("استخراج صدا ناموفق بود", "Audio extraction failed"))
        } catch (e: WhisperEngine.WhisperException) {
            fail("transcribe", e.message ?: AppLang.t("خطای Whisper", "Whisper error"))
        } catch (_: OutOfMemoryError) {
            fail("transcribe", AppLang.t("حافظهٔ دستگاه کافی نبود؛ یک مدل کوچک‌تر انتخاب کنید", "The device memory wasn't enough; choose a smaller model"))
        } catch (e: Throwable) {
            fail("transcribe", AppLang.t("خطا: ${e.message ?: e.javaClass.simpleName}", "Error: ${e.message ?: e.javaClass.simpleName}"))
        } finally {
            pcm.delete()
        }
    }

    // ---------------------------------------------------------------------------------
    // وضعیت و اعلان
    // ---------------------------------------------------------------------------------

    private fun update(percent: Int, message: String) {
        if (AutoSubState.percent == percent && AutoSubState.message == message) return
        AutoSubState.percent = percent
        AutoSubState.message = message
        broadcast()
        try {
            getSystemService(NotificationManager::class.java)
                .notify(NOTIFICATION_ID, notification(message, percent, true))
        } catch (_: Exception) {
        }
    }

    private fun finish(job: String, message: String, resultPath: String?) {
        AutoSubState.job = job
        AutoSubState.message = message
        AutoSubState.percent = if (resultPath != null || job == "download") 100 else AutoSubState.percent
        AutoSubState.resultPath = resultPath
        AutoSubState.error = null
        showDone(message)
    }

    private fun fail(job: String, message: String) {
        AutoSubState.job = job
        AutoSubState.error = message
        AutoSubState.message = message
        AutoSubState.resultPath = null
        showDone(message)
    }

    private fun broadcast() {
        sendBroadcast(Intent(ACTION_EVENT).setPackage(packageName))
    }

    private fun openIntent(): PendingIntent {
        val intent = Intent(this, AutoSubtitleActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun notification(text: String, percent: Int, determinate: Boolean): Notification {
        val cancel = PendingIntent.getService(
            this, 1, Intent(this, AutoSubtitleService::class.java).setAction(ACTION_CANCEL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(AppLang.t("استخراج خودکار زیرنویس", "Auto subtitle extraction"))
            .setContentText(text)
            .setProgress(100, percent, !determinate)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent())
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, AppLang.t("لغو", "Cancel"), cancel)
            .build()
    }

    private fun showDone(message: String) {
        try {
            val n = NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(AppLang.t("استخراج خودکار زیرنویس", "Auto subtitle extraction"))
                .setContentText(message)
                .setAutoCancel(true)
                .setContentIntent(openIntent())
                .build()
            getSystemService(NotificationManager::class.java).notify(DONE_ID, n)
        } catch (_: Exception) {
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, AppLang.t("استخراج خودکار زیرنویس", "Auto subtitle extraction"), NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    private fun acquireWakeLock() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "dabire:autosubtitle").apply {
                acquire(4L * 60 * 60 * 1000)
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
}
