package com.example.persianfontkeyboard.mediatext

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.arthenica.ffmpegkit.FFmpegKitConfig
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.AudioExtractor
import com.example.persianfontkeyboard.translate.TranslateDetect
import com.example.persianfontkeyboard.translate.TranslateEngine
import com.example.persianfontkeyboard.translate.TranslateLangs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/** وضعیت کار جاری؛ صفحه هنگام بازشدن (حتی بعد از بستن و برگشتن) از اینجا می‌خواند. */
object MediaTextState {
    @Volatile var busy = false
    @Volatile var phase = ""               // "transcribe" | "translate" | ""
    @Volatile var percent = 0
    @Volatile var message = ""
    @Volatile var error: String? = null
    @Volatile var fileName = ""
    @Volatile var startedAt = 0L
    @Volatile var transcriptId: String? = null
    @Volatile var finished = false
    @Volatile var engine = ""
    @Volatile var translatedCount = 0
    @Volatile var translateTotal = 0
}

/** ذخیرهٔ متن‌های استخراج‌شده روی گوشی تا با بستن صفحه از دست نروند. */
object TranscriptStore {
    private fun dir(c: Context) = File(c.filesDir, "media_text").apply { mkdirs() }
    private const val PREFS = "media_text"

    fun file(c: Context, id: String) = File(dir(c), "$id.json")

    fun save(c: Context, id: String, d: TranscriptData) {
        file(c, id).writeText(d.toJson(), Charsets.UTF_8)
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("last", id).apply()
        prune(c)
    }

    fun load(c: Context, id: String): TranscriptData? = try {
        val f = file(c, id)
        if (f.isFile) TranscriptData.fromJson(f.readText(Charsets.UTF_8)) else null
    } catch (_: Throwable) {
        null
    }

    fun lastId(c: Context): String? = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("last", null)

    fun lastTranscript(c: Context): Pair<String, TranscriptData>? {
        val id = lastId(c) ?: return null
        val d = load(c, id) ?: return null
        return id to d
    }

    /** فقط ۲۰ متن آخر نگه داشته می‌شود. */
    private fun prune(c: Context) {
        val files = dir(c).listFiles()?.filter { it.name.endsWith(".json") }?.sortedByDescending { it.lastModified() } ?: return
        files.drop(20).forEach { it.delete() }
    }
}

/**
 * سرویس پیش‌زمینه: تبدیل رسانه به متن (و در صورت خواسته‌شدن ترجمه) تا با بستن صفحه یا قفل‌شدن گوشی قطع نشود.
 * پیشرفت با [MediaTextState] و پخش همگانی [ACTION_EVENT] به صفحه می‌رسد و در اعلان هم دیده می‌شود.
 */
class MediaTextService : Service() {

    companion object {
        const val ACTION_START = "com.example.persianfontkeyboard.MEDIATEXT_START"
        const val ACTION_TRANSLATE = "com.example.persianfontkeyboard.MEDIATEXT_TRANSLATE"
        const val ACTION_CANCEL = "com.example.persianfontkeyboard.MEDIATEXT_CANCEL"
        const val ACTION_EVENT = "com.example.persianfontkeyboard.MEDIATEXT_EVENT"

        const val EXTRA_URI = "uri"            // نشانی content:// یا مسیر فایل
        const val EXTRA_NAME = "name"
        const val EXTRA_LANG = "lang"          // کد زبان گفتار برای موتور (fa، en، auto …)
        const val EXTRA_CLEAN = "clean"
        const val EXTRA_MAX_CHARS = "max_chars"
        const val EXTRA_TARGETS = "targets"    // زبان‌های ترجمه، با ویرگول؛ خالی = بدون ترجمه
        const val EXTRA_ID = "id"              // شناسهٔ متن ذخیره‌شده (فقط برای ACTION_TRANSLATE)

        private const val CHANNEL = "media_text"
        private const val NOTIFICATION_ID = 7531
        private const val DONE_ID = 7532

        @Volatile private var cancelRequested = false
    }

    private var worker: Thread? = null
    private var wakeLock: PowerManager.WakeLock? = null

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
                if (!MediaTextState.busy) stopSelf()
            }
            ACTION_START, ACTION_TRANSLATE -> {
                startForeground(NOTIFICATION_ID, notification(AppLang.t("آماده‌سازی…", "Preparing…"), 0))
                if (!MediaTextState.busy) {
                    MediaTextState.busy = true
                    MediaTextState.finished = false
                    MediaTextState.error = null
                    MediaTextState.percent = 0
                    MediaTextState.phase = "transcribe"
                    MediaTextState.transcriptId = null
                    MediaTextState.translatedCount = 0
                    MediaTextState.translateTotal = 0
                    MediaTextState.engine = ""
                    MediaTextState.startedAt = System.currentTimeMillis()
                    MediaTextState.fileName = intent.getStringExtra(EXTRA_NAME).orEmpty()
                    cancelRequested = false
                    val req = intent
                    worker = Thread {
                        acquireWakeLock()
                        try {
                            if (req.action == ACTION_TRANSLATE) runTranslateOnly(req) else run(req)
                        } finally {
                            releaseWakeLock()
                            MediaTextState.busy = false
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

    // ─────────────────────────── کار اصلی ───────────────────────────

    private fun run(i: Intent) {
        val uriStr = i.getStringExtra(EXTRA_URI)
        val name = i.getStringExtra(EXTRA_NAME).orEmpty().ifBlank { "media" }
        val code = i.getStringExtra(EXTRA_LANG) ?: "auto"
        val clean = i.getBooleanExtra(EXTRA_CLEAN, true)
        val maxChars = i.getIntExtra(EXTRA_MAX_CHARS, 42).coerceIn(16, 120)
        val targets = (i.getStringExtra(EXTRA_TARGETS) ?: "").split(',').map { it.trim() }.filter { it.isNotEmpty() }
        if (uriStr.isNullOrBlank()) {
            fail(AppLang.t("فایلی انتخاب نشده است", "No file was chosen"))
            return
        }
        // فایلی از انتخابگر ← پارامتر SAF برای FFmpeg؛ مسیر معمولی همان‌طور می‌ماند
        val media = if (uriStr.startsWith("content://")) {
            try {
                FFmpegKitConfig.getSafParameterForRead(this, Uri.parse(uriStr)) ?: run {
                    fail(AppLang.t("به این فایل دسترسی نیست؛ دوباره آن را انتخاب کنید", "This file isn't accessible; choose it again"))
                    return
                }
            } catch (t: Throwable) {
                fail(AppLang.t("خواندن فایل ممکن نشد: ", "Couldn't read the file: ") + (t.message ?: ""))
                return
            }
        } else uriStr

        val transShare = if (targets.isEmpty()) 100 else 62
        try {
            val result = MediaTranscriber.transcribe(this, media, code, clean, maxChars, { p, m ->
                update("transcribe", p * transShare / 100, m)
            }, { cancelRequested })

            val id = "t_" + System.currentTimeMillis()
            val data = TranscriptData(name, code)
            for (l in result.lines) data.lines.add(TranscriptData.Base(l.startSeconds, l.endSeconds, l.text))
            MediaTextState.engine = result.engineTitle
            TranscriptStore.save(this, id, data)
            MediaTextState.transcriptId = id

            if (targets.isNotEmpty()) {
                translateAll(id, data, code, targets, transShare)
            }
            if (cancelRequested) {
                finish(AppLang.t("لغو شد؛ متن استخراج‌شده تا اینجا نگه داشته شد", "Canceled; the text extracted so far was kept"))
            } else {
                finish(AppLang.t("${data.lines.size} خط متن ساخته شد ✓", "${data.lines.size} lines of text were created ✓"))
            }
        } catch (_: MediaTranscriber.Cancelled) {
            finishCancelled()
        } catch (f: MediaTranscriber.Failure) {
            if (cancelRequested) finishCancelled() else fail(f.message ?: AppLang.t("تبدیل ناموفق بود", "The conversion failed"))
        } catch (_: OutOfMemoryError) {
            fail(AppLang.t("حافظهٔ دستگاه کافی نبود؛ یک مدل کوچک‌تر انتخاب کنید", "The device memory wasn't enough; choose a smaller model"))
        } catch (t: Throwable) {
            fail(AppLang.t("خطا: ", "Error: ") + (t.message ?: t.javaClass.simpleName))
        }
    }

    /** ترجمهٔ بیشتر روی متنی که پیش‌تر استخراج و ذخیره شده (بدون تشخیص گفتار دوباره). */
    private fun runTranslateOnly(i: Intent) {
        val id = i.getStringExtra(EXTRA_ID)
        val targets = (i.getStringExtra(EXTRA_TARGETS) ?: "").split(',').map { it.trim() }.filter { it.isNotEmpty() }
        val data = id?.let { TranscriptStore.load(this, it) }
        if (id == null || data == null || targets.isEmpty()) {
            fail(AppLang.t("متن ذخیره‌شده پیدا نشد", "The saved text wasn't found"))
            return
        }
        MediaTextState.transcriptId = id
        MediaTextState.fileName = data.source
        try {
            translateAll(id, data, data.lang, targets, 0)
            if (cancelRequested) finishCancelled()
            else finish(AppLang.t("ترجمه تمام شد ✓", "Translation finished ✓"))
        } catch (t: Throwable) {
            fail(AppLang.t("خطا: ", "Error: ") + (t.message ?: t.javaClass.simpleName))
        }
    }

    /** ترجمهٔ همهٔ خط‌ها به هر زبان مقصد؛ دو کارگر هم‌زمان. نتیجه بعد از هر زبان ذخیره می‌شود. */
    private fun translateAll(id: String, data: TranscriptData, sttCode: String, targets: List<String>, startShare: Int) {
        val n = data.lines.size
        if (n == 0) return
        MediaTextState.translateTotal = n * targets.size
        MediaTextState.phase = "translate"
        val src = runBlocking {
            when {
                sttCode != "auto" && TranslateLangs.find(sttCode) != null -> sttCode
                else -> try {
                    TranslateDetect.detect(this@MediaTextService, data.lines.take(60).joinToString(" ") { it.text })
                } catch (_: Throwable) {
                    TranslateLangs.AUTO
                }
            }
        }
        for ((ti, to) in targets.withIndex()) {
            if (cancelRequested) break
            val out = arrayOfNulls<String>(n)
            val next = AtomicInteger(0)
            val done = AtomicInteger(0)
            var lastError: String? = null
            runBlocking {
                coroutineScope {
                    repeat(2) {
                        launch {
                            while (!cancelRequested) {
                                val k = next.getAndIncrement()
                                if (k >= n) break
                                val text = data.lines[k].text.replace('\n', ' ').trim()
                                out[k] = if (src == to) text else try {
                                    TranslateEngine.translate(this@MediaTextService, text, src, to, useHistory = true, record = false).text
                                } catch (ce: CancellationException) {
                                    throw ce
                                } catch (t: Throwable) {
                                    lastError = (t as? TranslateEngine.Failure)?.details?.firstOrNull() ?: t.message
                                    null
                                }
                                val d = done.incrementAndGet()
                                MediaTextState.translatedCount = ti * n + d
                                val frac = (ti * n + d).toDouble() / (n * targets.size)
                                update(
                                    "translate",
                                    (startShare + (100 - startShare) * frac).toInt().coerceIn(0, 99),
                                    AppLang.t(
                                        "ترجمه به ${TranslateLangs.nameOf(to)}: $d از $n",
                                        "Translating to ${TranslateLangs.nameOf(to)}: $d of $n"
                                    )
                                )
                            }
                        }
                    }
                }
            }
            data.translations[to] = out
            TranscriptStore.save(this, id, data)
            if (lastError != null && out.all { it == null }) {
                MediaTextState.error = AppLang.t("ترجمه به ${TranslateLangs.nameOf(to)} ناموفق بود: ", "Translating to ${TranslateLangs.nameOf(to)} failed: ") + lastError
            }
        }
    }

    // ─────────────────────────── وضعیت و اعلان ───────────────────────────

    private fun update(phase: String, percent: Int, message: String) {
        val p = percent.coerceIn(0, 100)
        if (MediaTextState.percent == p && MediaTextState.message == message && MediaTextState.phase == phase) return
        MediaTextState.phase = phase
        MediaTextState.percent = p
        MediaTextState.message = message
        broadcast()
        try {
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(message, p))
        } catch (_: Exception) {
        }
    }

    private fun finish(message: String) {
        MediaTextState.percent = 100
        MediaTextState.message = message
        MediaTextState.finished = true
        MediaTextState.phase = ""
        showDone(message)
    }

    private fun finishCancelled() {
        MediaTextState.message = AppLang.t("لغو شد", "Canceled")
        MediaTextState.phase = ""
        MediaTextState.finished = false
        MediaTextState.transcriptId?.let { MediaTextState.finished = true }
        showDone(MediaTextState.message)
    }

    private fun fail(message: String) {
        MediaTextState.error = message
        MediaTextState.message = message
        MediaTextState.phase = ""
        MediaTextState.finished = false
        showDone(message)
    }

    private fun broadcast() {
        sendBroadcast(Intent(ACTION_EVENT).setPackage(packageName))
    }

    private fun openIntent(): PendingIntent {
        val intent = Intent(this, MediaToTextActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun notification(text: String, percent: Int): Notification {
        val cancel = PendingIntent.getService(
            this, 3, Intent(this, MediaTextService::class.java).setAction(ACTION_CANCEL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(AppLang.t("تبدیل رسانه به متن", "Media to text"))
            .setContentText(text)
            .setProgress(100, percent, false)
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
                .setContentTitle(AppLang.t("تبدیل رسانه به متن", "Media to text"))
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
                NotificationChannel(CHANNEL, AppLang.t("تبدیل رسانه به متن", "Media to text"), NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    private fun acquireWakeLock() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "dabire:mediatext").apply { acquire(4L * 60 * 60 * 1000) }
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
