package com.example.persianfontkeyboard.dictionary

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import com.example.persianfontkeyboard.AppLang

/**
 * پخش پشت‌سرهم فهرست واژه‌ها (مثلاً همهٔ علاقه‌مندی‌ها یا نتایج یک جستجو) برای گوش‌دادن موقع
 * رانندگی یا پیاده‌روی. سرویس پیش‌زمینه است، پس با خاموش‌شدن صفحه یا بستن برنامه هم ادامه می‌دهد،
 * و از اعلان (قبلی / مکث / بعدی / توقف) کنترل می‌شود.
 *
 * هر واژه با [AudioHelper.playWord] پخش می‌شود: صدای ضبط‌شده ← لینک صوتی ← تلفظ ماشینی.
 */
class WordPlaylistService : Service() {

    companion object {
        private const val ACTION_START = "com.example.persianfontkeyboard.PLAYLIST_START"
        private const val ACTION_TOGGLE = "com.example.persianfontkeyboard.PLAYLIST_TOGGLE"
        private const val ACTION_NEXT = "com.example.persianfontkeyboard.PLAYLIST_NEXT"
        private const val ACTION_PREV = "com.example.persianfontkeyboard.PLAYLIST_PREV"
        private const val ACTION_STOP = "com.example.persianfontkeyboard.PLAYLIST_STOP"
        private const val EXTRA_IDS = "ids"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_GAP = "gap_ms"
        private const val EXTRA_MEANING = "meaning"
        private const val EXTRA_LOOP = "loop"
        private const val CHANNEL_ID = "word_playlist"
        private const val NOTIFICATION_ID = 4310
        private const val WORD_WATCHDOG_MS = 30_000L
        private const val MEANING_WATCHDOG_MS = 20_000L
        private const val MAX_FAIL_STREAK = 8

        /** سقف تعداد واژه‌های یک فهرست (برای سبک ماندن Intent). */
        const val MAX_WORDS = 600

        /** آیا پخش فعال است؟ (برای دکمهٔ «پخش همه / توقف» در صفحهٔ جستجو) */
        @Volatile
        var running = false
            private set

        @Volatile
        var paused = false
            private set

        /** وقتی وضعیت پخش عوض می‌شود (روی نخ اصلی) صدا زده می‌شود. */
        var onStateChanged: (() -> Unit)? = null

        fun start(
            ctx: Context,
            ids: List<String>,
            title: String,
            gapMs: Long,
            readMeaning: Boolean,
            loop: Boolean
        ) {
            val i = Intent(ctx, WordPlaylistService::class.java)
                .setAction(ACTION_START)
                .putStringArrayListExtra(EXTRA_IDS, ArrayList(ids.take(MAX_WORDS)))
                .putExtra(EXTRA_TITLE, title)
                .putExtra(EXTRA_GAP, gapMs)
                .putExtra(EXTRA_MEANING, readMeaning)
                .putExtra(EXTRA_LOOP, loop)
            ContextCompat.startForegroundService(ctx, i)
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, WordPlaylistService::class.java))
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val repo by lazy { DictionaryRepository.get(applicationContext) }
    private val helper by lazy { AudioHelper(this) }

    private var ids: List<String> = emptyList()
    private var index = 0
    private var title = ""
    private var gapMs = 1500L
    private var readMeaning = false
    private var loop = false
    private var current: WordEntity? = null
    private var generation = 0
    private var failStreak = 0
    private var wakeLock: PowerManager.WakeLock? = null
    private var focusRequest: AudioFocusRequest? = null

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            if (running && !paused) pausePlayback()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                // بعد از startForegroundService باید فوراً startForeground صدا زده شود
                ids = intent?.getStringArrayListExtra(EXTRA_IDS)?.toList().orEmpty()
                title = intent?.getStringExtra(EXTRA_TITLE).orEmpty()
                gapMs = (intent?.getLongExtra(EXTRA_GAP, 1500L) ?: 1500L).coerceIn(300L, 10_000L)
                readMeaning = intent?.getBooleanExtra(EXTRA_MEANING, false) ?: false
                loop = intent?.getBooleanExtra(EXTRA_LOOP, false) ?: false
                index = 0
                current = null
                failStreak = 0
                createChannel()
                goForeground()
                if (ids.isEmpty()) {
                    stopSelf()
                } else {
                    running = true
                    paused = false
                    acquireWakeLock()
                    requestFocus()
                    playCurrent()
                }
            }
            ACTION_TOGGLE -> if (running) togglePause()
            ACTION_NEXT -> if (running) move(+1)
            ACTION_PREV -> if (running) move(-1)
            ACTION_STOP -> stopSelf()
            else -> if (!running) stopSelf()
        }
        return START_NOT_STICKY
    }

    // ------------------------------------------------------------------ پخش

    private fun playCurrent() {
        handler.removeCallbacksAndMessages(null)
        if (ids.isEmpty()) {
            stopSelf()
            return
        }
        if (index >= ids.size) {
            if (loop) index = 0 else {
                stopSelf()
                return
            }
        }
        if (index < 0) index = 0
        paused = false
        val gen = ++generation
        val wordId = ids[index]
        scope.launch {
            val w = try {
                repo.word(wordId)
            } catch (e: Exception) {
                null
            }
            if (gen != generation) return@launch
            if (w == null) {
                // واژه در این فاصله حذف شده است
                index++
                playCurrent()
                return@launch
            }
            current = w
            refreshNotification()
            notifyState()
            // نگهبان: اگر موتور گفتار یا پخش‌کننده هیچ‌وقت پایان را خبر نداد، به واژهٔ بعد برو
            handler.postDelayed({ if (gen == generation) afterWord(gen, w, false) }, WORD_WATCHDOG_MS)
            helper.playWord(w, onError = { }, slow = false, onDone = { ok ->
                if (gen == generation) afterWord(gen, w, ok)
            })
        }
    }

    private fun afterWord(gen: Int, w: WordEntity, ok: Boolean) {
        handler.removeCallbacksAndMessages(null)
        if (!ok) {
            failStreak++
            if (failStreak >= MAX_FAIL_STREAK) {
                Toast.makeText(
                    this,
                    AppLang.t("پخش متوقف شد: واژه‌های پیاپی صدا یا آوانگاری ندارند یا موتور گفتار کار نمی‌کند.", "Playback stopped: consecutive words have no audio or transcription, or the speech engine isn't working."),
                    Toast.LENGTH_LONG
                ).show()
                stopSelf()
                return
            }
            handler.postDelayed({ if (gen == generation) advance() }, 250)
            return
        }
        failStreak = 0
        val next = { handler.postDelayed({ if (gen == generation) advance() }, gapMs) }
        if (readMeaning && (w.farsi.isNotBlank() || w.english.isNotBlank())) {
            handler.postDelayed({ if (gen == generation) advance() }, MEANING_WATCHDOG_MS)
            helper.speakMeaning(w, onError = { }, onDone = {
                if (gen == generation) {
                    handler.removeCallbacksAndMessages(null)
                    next()
                }
            })
        } else {
            next()
        }
    }

    private fun advance() {
        index++
        playCurrent()
    }

    private fun move(delta: Int) {
        generation++
        helper.stop()
        index = if (delta > 0) {
            if (index + 1 >= ids.size) (if (loop) 0 else ids.size - 1) else index + 1
        } else {
            maxOf(0, index - 1)
        }
        playCurrent()
    }

    private fun togglePause() {
        if (paused) playCurrent() else pausePlayback()
    }

    private fun pausePlayback() {
        generation++
        handler.removeCallbacksAndMessages(null)
        helper.stop()
        paused = true
        refreshNotification()
        notifyState()
    }

    private fun notifyState() {
        onStateChanged?.invoke()
    }

    // ------------------------------------------------------------------ اعلان

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, AppLang.t("پخش پشت‌سرهم واژه‌ها", "Continuous word playback"), NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    private fun action(icon: Int, text: String, act: String, req: Int) =
        NotificationCompat.Action(
            icon, text,
            PendingIntent.getService(
                this, req, Intent(this, WordPlaylistService::class.java).setAction(act),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )

    private fun buildNotification(): Notification {
        val total = ids.size
        val w = current
        val line = if (w == null) AppLang.t("در حال آماده‌سازی…", "Preparing…")
        else listOf(w.phonetic, w.farsi).filter { it.isNotBlank() }.joinToString("  —  ").ifBlank { w.term }
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, DictionaryHubActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val b = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(AppLang.t("پخش پشت‌سرهم · $title", "Continuous playback · $title"))
            .setContentText(line)
            .setSubText(if (total == 0) null else AppLang.t("${index + 1} از $total", "${index + 1} of $total") + if (paused) AppLang.t("  ·  مکث", "  ·  paused") else "")
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        if (total > 0) b.setProgress(total, (index + 1).coerceAtMost(total), false)
        b.addAction(action(android.R.drawable.ic_media_previous, AppLang.t("قبلی", "Previous"), ACTION_PREV, 1))
        b.addAction(
            if (paused) action(android.R.drawable.ic_media_play, AppLang.t("ادامه", "Resume"), ACTION_TOGGLE, 2)
            else action(android.R.drawable.ic_media_pause, AppLang.t("مکث", "Pause"), ACTION_TOGGLE, 2)
        )
        b.addAction(action(android.R.drawable.ic_media_next, AppLang.t("بعدی", "Next"), ACTION_NEXT, 3))
        b.addAction(action(android.R.drawable.ic_menu_close_clear_cancel, AppLang.t("توقف", "Stop"), ACTION_STOP, 4))
        return b.build()
    }

    private fun goForeground() {
        val n = buildNotification()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIFICATION_ID, n)
        }
    }

    private fun refreshNotification() {
        try {
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification())
        } catch (_: Exception) {
        }
    }

    // ------------------------------------------------------------------ منابع سیستم

    private fun acquireWakeLock() {
        try {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "dabireh:word_playlist").apply {
                    setReferenceCounted(false)
                    acquire(4 * 60 * 60 * 1000L)
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun requestFocus() {
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            if (Build.VERSION.SDK_INT >= 26) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
                    )
                    .setOnAudioFocusChangeListener(focusListener)
                    .build()
                focusRequest = req
                am.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
            }
        } catch (_: Exception) {
        }
    }

    private fun abandonFocus() {
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            if (Build.VERSION.SDK_INT >= 26) {
                focusRequest?.let { am.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(focusListener)
            }
        } catch (_: Exception) {
        }
        focusRequest = null
    }

    override fun onDestroy() {
        running = false
        paused = false
        generation++
        handler.removeCallbacksAndMessages(null)
        helper.release()
        scope.cancel()
        abandonFocus()
        try {
            wakeLock?.let { if (it.isHeld) it.release() }
        } catch (_: Exception) {
        }
        wakeLock = null
        notifyState()
        super.onDestroy()
    }
}
