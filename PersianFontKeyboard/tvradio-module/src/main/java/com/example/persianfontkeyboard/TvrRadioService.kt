package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.tvradio.TvRadioModule

import android.app.*
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.*
import android.media.RingtoneManager
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.*
import android.widget.RemoteViews
import androidx.media3.common.*
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

class RadioStation(val name: String, val urls: List<String>)

fun StreamItem.toStation() = RadioStation(name, variants.map { it.url })

object RadioStore {
    fun prefs(c: Context): SharedPreferences = c.getSharedPreferences("radio_plus", Context.MODE_PRIVATE)

    fun get(c: Context, key: String): List<RadioStation> = try {
        val a = JSONArray(prefs(c).getString(key, "[]"))
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            val u = o.getJSONArray("u")
            RadioStation(o.getString("n"), (0 until u.length()).map { u.getString(it) })
        }
    } catch (_: Exception) { emptyList() }

    fun put(c: Context, key: String, list: List<RadioStation>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("n", it.name).put("u", JSONArray(it.urls))) }
        prefs(c).edit().putString(key, a.toString()).apply()
        if (key == "mine") RadioWidget.update(c)
    }

    fun play(c: Context, queue: List<RadioStation>, index: Int) {
        put(c, "queue", queue)
        start(c, Intent(c, TvrRadioService::class.java).setAction("play").putExtra("i", index))
    }

    fun start(c: Context, i: Intent) {
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i) else c.startService(i)
    }

    fun pending(c: Context, action: String, code: Int, index: Int = 0): PendingIntent {
        val i = Intent(c, TvrRadioService::class.java).setAction(action).putExtra("i", index)
        val f = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return if (Build.VERSION.SDK_INT >= 26) PendingIntent.getForegroundService(c, code, i, f) else PendingIntent.getService(c, code, i, f)
    }

    const val REMINDERS = 5

    /** یادآورهای هفتگی: «rem$id» = روز هفته × ۱۰۰۰۰ + دقیقهٔ روز. false = اجازهٔ زنگ دقیق نیست */
    fun scheduleReminders(c: Context): Boolean {
        val am = c.getSystemService(AlarmManager::class.java)
        for (id in 0 until REMINDERS) {
            val pi = PendingIntent.getBroadcast(c, 100 + id, Intent(c, RadioAlarmReceiver::class.java).setAction("remind").putExtra("id", id),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            am.cancel(pi)
            val v = prefs(c).getInt("rem$id", -1)
            if (v < 0) continue
            if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) return false
            val t = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, v % 10000 / 60); set(Calendar.MINUTE, v % 10000 % 60)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                while (get(Calendar.DAY_OF_WEEK) != v / 10000 || timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_MONTH, 1)
            }
            am.setAlarmClock(AlarmManager.AlarmClockInfo(t.timeInMillis, pi), pi)
        }
        return true
    }

    /** بازهٔ روز: صبح، ظهر، عصر، شب */
    fun period(): Int = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) { in 5..10 -> 0; in 11..15 -> 1; in 16..20 -> 2; else -> 3 }

    /** پرشنیده‌ترین ایستگاه این بازه از روز؛ فقط روی همین گوشی نگه داشته می‌شود */
    fun favoriteNow(c: Context): RadioStation? {
        val head = "habit${period()}|"
        val best = prefs(c).all.filterKeys { it.startsWith(head) }.maxByOrNull { it.value as? Int ?: 0 } ?: return null
        val name = best.key.removePrefix(head)
        return get(c, "known|$name").firstOrNull()
    }

    fun songs(c: Context): List<String> = prefs(c).getString("songs", "").orEmpty().split("\n").filter { it.isNotEmpty() }

    fun bad(c: Context): Set<String> = prefs(c).getStringSet("bad", emptySet())!!.toSet()

    /** ضبط زمان‌بندی‌شده (یک‌بار)؛ false = اجازهٔ زنگ دقیق داده نشده */
    fun scheduleRecording(c: Context): Boolean {
        val am = c.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(c, 78, Intent(c, RadioAlarmReceiver::class.java).setAction("rec"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        am.cancel(pi)
        val at = prefs(c).getLong("recAt", 0L)
        if (at <= System.currentTimeMillis()) return true
        if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) return false
        am.setAlarmClock(AlarmManager.AlarmClockInfo(at, pi), pi)
        return true
    }

    /** زنگ بعدی؛ false = اجازهٔ زنگ دقیق داده نشده */
    fun schedule(c: Context): Boolean {
        val am = c.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(c, 77, Intent(c, RadioAlarmReceiver::class.java).setAction("alarm"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        am.cancel(pi)
        val minutes = prefs(c).getInt("alarm", -1)
        if (minutes < 0) return true
        if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) return false
        val t = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, minutes / 60); set(Calendar.MINUTE, minutes % 60); set(Calendar.SECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_MONTH, 1)
        }
        am.setAlarmClock(AlarmManager.AlarmClockInfo(t.timeInMillis, pi), pi)
        return true
    }
}

/** پخش پس‌زمینهٔ رادیو با اعلان، صفحهٔ قفل و دکمه‌های هندزفری. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class TvrRadioService : Service() {
    private var player: ExoPlayer? = null
    private lateinit var session: MediaSession
    private val handler = Handler(Looper.getMainLooper())
    private var queue = emptyList<RadioStation>()
    private var index = 0
    private var link = 0
    private var links = emptyList<String>()
    private var song = ""
    private var smart = false
    private var heardUntil = 0L
    private var hearing = false
    @Volatile private var destroyed = false
    /** «گوش به زنگ»: هر یک دقیقه صدای تازه‌رسیده متن می‌شود و کلمه‌های کاربر در آن جستجو می‌شود. */
    private val listener = object : Runnable {
        override fun run() {
            handler.postDelayed(this, 60_000)
            val words = RadioStt.words(this@TvrRadioService)
            val from = heardUntil
            heardUntil = System.currentTimeMillis()
            if (words.isEmpty() || hearing || player?.isPlaying != true || replaying) return
            val data = rewind.since(from)
            if (data.isEmpty()) return
            val station = current
            hearing = true
            kotlin.concurrent.thread {
                val file = java.io.File(cacheDir, "radio_listen.bin")
                try {
                    file.writeBytes(data)
                    val text = StreamClassifier.norm(RadioStt.lines(this@TvrRadioService, file) { destroyed }.joinToString(" ") { it.text })
                    val found = words.filter { text.contains(StreamClassifier.norm(it)) }
                    if (found.isNotEmpty()) handler.post { alert(found.joinToString("، ") + " — " + station) }
                } catch (e: Exception) {
                    handler.post { alert(e.message ?: "STT error") }
                } finally {
                    file.delete()
                    hearing = false
                }
            }
        }
    }
    private var lastAlert = ""

    private fun alert(message: String) {
        if (destroyed || message == lastAlert) return
        lastAlert = message
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(
            NotificationChannel("radio_words", "Radio keyword alert", NotificationManager.IMPORTANCE_HIGH))
        @Suppress("DEPRECATION")
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, "radio_words") else Notification.Builder(this)
        nm.notify(4723, b.setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle(AppLang.t("🔔 گوش به زنگ رادیو", "🔔 Radio alert"))
            .setContentText(message).setStyle(Notification.BigTextStyle().bigText(message)).setAutoCancel(true).build())
    }
    private val habit = object : Runnable {
        override fun run() {
            handler.postDelayed(this, 60_000)
            if (smart) {
                val best = RadioStore.favoriteNow(this@TvrRadioService)
                if (best != null && best.name != current && player?.playWhenReady == true) { queue = listOf(best); index = 0; tune() }
                return
            }
            val s = queue.getOrNull(index) ?: return
            if (player?.isPlaying != true || alarm || replaying) return
            val p = RadioStore.prefs(this@TvrRadioService)
            val key = "habit${RadioStore.period()}|${s.name}"
            p.edit().putInt(key, p.getInt(key, 0) + 1).apply()
            RadioStore.put(this@TvrRadioService, "known|${s.name}", listOf(s))
        }
    }
    private val rewind = RadioRewind()
    private var rewindName = ""
    private var replaying = false
    private var backSec = 0
    private val sunrise = object : Runnable {
        override fun run() {
            volume = (volume + 0.032f).coerceAtMost(1f)
            player?.volume = volume
            if (volume < 1f) handler.postDelayed(this, 2000)
        }
    }
    private var alarm = false
    private var ring: android.media.Ringtone? = null
    private val fallback = Runnable { if (player?.isPlaying != true) ringNow() }
    private val autoStop = Runnable { end() }
    private var wake: PowerManager.WakeLock? = null
    private var volume = 1f
    private val fade = object : Runnable {
        override fun run() {
            volume -= 1f / 30
            if (volume <= 0f) end() else { player?.volume = volume; handler.postDelayed(this, 1000) }
        }
    }
    private val recorder = object : StreamRecorder.Listener {
        override fun onRecorderChanged(state: StreamRecorder.State, file: java.io.File?, error: String?) {
            if (state != StreamRecorder.State.IDLE) { show(); return }
            val msg = if (file != null) AppLang.t("ضبط در «فیلم‌های دانلودشده» ذخیره شد", "Saved in Downloaded movies") else error
            if (msg != null) android.widget.Toast.makeText(this@TvrRadioService, msg, android.widget.Toast.LENGTH_LONG).show()
            wake?.let { if (it.isHeld) it.release() }
            if (player == null) stopSelf() else show()
        }
    }

    private fun end() {
        silence()
        handler.removeCallbacks(fade)
        volume = 1f
        player?.release()
        player = null
        current = ""
        if (StreamRecorder.state == StreamRecorder.State.IDLE) stopSelf() else show()
    }

    private fun record(s: RadioStation?, minutes: Int) {
        if (s == null) { if (player == null) end(); return }
        val error = StreamRecorder.start(this, s.name, s.urls.first(), emptyMap(), minutes)
        if (error != null) {
            android.widget.Toast.makeText(this, error, android.widget.Toast.LENGTH_LONG).show()
            if (player == null) end()
            return
        }
        wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "radio:rec")
            .apply { acquire((minutes + 5) * 60_000L) }
        show()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        session = MediaSession(this, "radio")
        session.setCallback(object : MediaSession.Callback() {
            override fun onPlay() { player?.play() }
            override fun onPause() { player?.pause() }
            override fun onSkipToNext() { smart = false; skip(1) }
            override fun onSkipToPrevious() { smart = false; skip(-1) }
            override fun onStop() = end()
        })
        session.isActive = true
        startBytes = android.net.TrafficStats.getUidRxBytes(applicationInfo.uid)
        StreamRecorder.addListener(recorder)
        handler.postDelayed(habit, 60_000)
        heardUntil = System.currentTimeMillis()
        handler.postDelayed(listener, 60_000)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        show()
        // ویجت («mine») هنگام قفل بودن برنامه پخش را شروع نمی‌کند؛ زنگ و ضبط زمان‌بندی‌شده دست‌نخورده‌اند
        if (intent?.action == "mine" && TvrLock.isLockedNow(this)) {
            android.widget.Toast.makeText(this, AppLang.t("اول قفل برنامه را باز کنید", "Unlock the app first"), android.widget.Toast.LENGTH_LONG).show()
            if (player == null) end()
            return START_NOT_STICKY
        }
        // انتخاب دستی ایستگاه، حالت هوشمند را خاموش می‌کند
        if (intent?.action in listOf("play", "mine", "alarm", "remind", "next", "prev")) smart = false
        when (intent?.action) {
            "smart" -> {
                val best = RadioStore.favoriteNow(this)
                if (best == null) { if (player == null) end() }
                else { silence(); alarm = false; smart = true; volume = 1f; queue = listOf(best); index = 0; tune() }
            }
            "play", "alarm" -> {
                silence()
                alarm = intent.action == "alarm"
                queue = RadioStore.get(this, if (alarm) "alarmStation" else "queue")
                index = intent.getIntExtra("i", 0)
                if (alarm) {
                    handler.postDelayed(fallback, 20_000)
                    handler.postDelayed(autoStop, 30 * 60_000L)
                    volume = 0.05f
                    handler.post(sunrise)
                    wakeScreen()
                } else volume = 1f
                tune()
            }
            "mine" -> { silence(); alarm = false; queue = RadioStore.get(this, "mine"); index = intent.getIntExtra("i", 0); tune() }
            "remind" -> { silence(); alarm = false; queue = RadioStore.get(this, "rem" + intent.getIntExtra("i", 0)); index = 0; tune() }
            "broken" -> broken()
            "back" -> back()
            "next" -> skip(1)
            "prev" -> skip(-1)
            "toggle" -> player?.let { if (it.playWhenReady) { silence(); it.pause() } else it.play() } ?: end()
            "sleep" -> {
                handler.removeCallbacks(fade)
                volume = 1f
                player?.volume = 1f
                val minutes = intent.getIntExtra("i", 0)
                if (player == null) end() else if (minutes > 0) handler.postDelayed(fade, minutes * 60_000L - 30_000L)
            }
            "record" -> record(queue.getOrNull(index), intent.getIntExtra("i", 60))
            "recAlarm" -> record(RadioStore.get(this, "recStation").firstOrNull(), RadioStore.prefs(this).getInt("recMin", 60))
            "recStop" -> { StreamRecorder.stop(); if (player == null && StreamRecorder.state == StreamRecorder.State.IDLE) stopSelf() }
            else -> end()
        }
        return START_NOT_STICKY
    }

    private fun skip(d: Int) {
        if (queue.isEmpty()) return
        silence()
        alarm = false
        index = (index + d + queue.size) % queue.size
        tune()
    }

    /** لینک فعلی خراب علامت می‌خورد و لینک بعدی (یا ایستگاه بعدی) پخش می‌شود. */
    private fun broken() {
        val url = links.getOrNull(link)
        if (player == null || url == null) { if (player == null) end(); return }
        RadioStore.prefs(this).edit().putStringSet("bad", RadioStore.bad(this) + url).apply()
        if (link + 1 < links.size) tune(link) else skip(1)
    }

    /** ۳۰ ثانیه عقب (هر بار لمس، ۳۰ ثانیه بیشتر)؛ در پایان دوباره پخش زنده. */
    private fun back() {
        val live = player
        if (live == null) { end(); return }
        backSec = if (replaying) backSec + 30 else 30
        val lag = if (replaying) 0L else live.totalBufferedDuration
        val data = rewind.since(System.currentTimeMillis() - lag - backSec * 1000L)
        if (data.isEmpty()) {
            android.widget.Toast.makeText(this, AppLang.t("هنوز چیزی برای برگشت نیست", "Nothing to rewind yet"), android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        val file = java.io.File(cacheDir, "radio_rewind.bin")
        file.writeBytes(data)
        live.release()
        replaying = true
        player = ExoPlayer.Builder(this).build().also { p ->
            p.setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            p.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) { if (playbackState == Player.STATE_ENDED) tune(link) }
                override fun onPlayerError(error: PlaybackException) = tune(link)
            })
            p.setMediaItem(MediaItem.fromUri(android.net.Uri.fromFile(file)))
            p.prepare()
            p.play()
        }
        show()
    }

    private fun wakeScreen() {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(
            NotificationChannel("radio_alarm", "Radio alarm", NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null) })
        @Suppress("DEPRECATION")
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, "radio_alarm") else Notification.Builder(this)
        val open = PendingIntent.getActivity(this, 3, Intent(this, TvrSunriseActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        nm.notify(4722, b.setSmallIcon(android.R.drawable.ic_lock_idle_alarm).setContentTitle(AppLang.t("زنگ رادیو", "Radio alarm"))
            .setCategory(Notification.CATEGORY_ALARM).setContentIntent(open).setFullScreenIntent(open, true).build())
    }

    private fun tune(variant: Int = 0) {
        val s = queue.getOrNull(index)
        if (s == null) { if (alarm) ringNow() else stopSelf(); return }
        link = variant
        replaying = false
        if (rewindName != s.name) { rewind.clear(); rewindName = s.name }
        song = ""
        // لینک‌های خراب کنار می‌روند؛ اگر همه خراب علامت خورده باشند دوباره همه امتحان می‌شوند
        val bad = RadioStore.bad(this)
        links = s.urls.filter { it !in bad }.ifEmpty { s.urls }
        player?.release()
        val http = DefaultHttpDataSource.Factory().setUserAgent(TvrRepo.DEFAULT_UA).setAllowCrossProtocolRedirects(true)
        player = ExoPlayer.Builder(this).setMediaSourceFactory(DefaultMediaSourceFactory(this).setDataSourceFactory { RewindSource(http.createDataSource(), rewind) }).build().also { p ->
            p.setAudioAttributes(AudioAttributes.Builder().setUsage(if (alarm) C.USAGE_ALARM else C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), !alarm)
            p.setHandleAudioBecomingNoisy(!alarm)
            p.setWakeMode(C.WAKE_MODE_NETWORK)
            p.volume = volume
            // کم‌مصرف: در لینک‌های چندکیفیتی پایین‌ترین کیفیت انتخاب می‌شود
            p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                .setForceLowestBitrate(RadioStore.prefs(this).getBoolean("low", false)).build()
            p.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) { show() }
                override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
                    val t = mediaMetadata.title?.toString()?.replace('\n', ' ')?.trim().orEmpty()
                    if (t.isEmpty() || t == song) return
                    song = t
                    val line = t + " — " + s.name
                    val old = RadioStore.songs(this@TvrRadioService)
                    if (old.firstOrNull() != line) RadioStore.prefs(this@TvrRadioService).edit()
                        .putString("songs", (listOf(line) + old).take(50).joinToString("\n")).apply()
                    show()
                }
                override fun onPlayerError(error: PlaybackException) {
                    if (link + 1 < links.size) tune(link + 1) else if (alarm) ringNow()
                }
            })
            p.setMediaItem(MediaItem.fromUri(links[variant.coerceAtMost(links.lastIndex)]))
            p.prepare()
            p.play()
        }
        current = s.name
        RadioStore.put(this, "last", listOf(s))
        show()
    }

    private fun ringNow() {
        if (ring != null) return
        player?.pause()
        ring = RingtoneManager.getRingtone(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))?.apply {
            audioAttributes = android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ALARM).build()
            play()
        }
    }

    private fun silence() {
        handler.removeCallbacks(sunrise)
        getSystemService(NotificationManager::class.java).cancel(4722)
        handler.removeCallbacks(fallback)
        handler.removeCallbacks(autoStop)
        ring?.stop()
        ring = null
    }

    private fun show() {
        val playing = player?.playWhenReady == true
        if (Build.VERSION.SDK_INT >= 26) getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("radio", "Radio", NotificationManager.IMPORTANCE_LOW))
        @Suppress("DEPRECATION")
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, "radio") else Notification.Builder(this)
        fun action(icon: Int, title: String, a: String, code: Int) =
            @Suppress("DEPRECATION") Notification.Action.Builder(icon, title, RadioStore.pending(this, a, code)).build()
        b.setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(if (StreamRecorder.state == StreamRecorder.State.IDLE) queue.getOrNull(index)?.name ?: AppLang.t("رادیو", "Radio")
                else "⏺ " + StreamRecorder.channelName)
            .setContentText(song)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(PendingIntent.getActivity(this, 1, Intent(this, TvrRadioHubActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .addAction(action(android.R.drawable.ic_media_previous, "◀", "prev", 11))
            .addAction(action(if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play, "⏯", "toggle", 12))
            .addAction(action(android.R.drawable.ic_media_next, "▶", "next", 13))
            .addAction(action(android.R.drawable.ic_menu_close_clear_cancel, "✕", "stop", 14))
            .setStyle(Notification.MediaStyle().setMediaSession(session.sessionToken).setShowActionsInCompactView(0, 1, 2))
        session.setMetadata(android.media.MediaMetadata.Builder()
            .putString(android.media.MediaMetadata.METADATA_KEY_TITLE, song.ifEmpty { current })
            .putString(android.media.MediaMetadata.METADATA_KEY_ARTIST, if (song.isEmpty()) "" else current).build())
        if (StreamRecorder.state != StreamRecorder.State.RECORDING)
            b.addAction(action(android.R.drawable.ic_menu_report_image, AppLang.t("خراب است", "Broken"), "broken", 16))
        if (StreamRecorder.state == StreamRecorder.State.RECORDING)
            b.addAction(action(android.R.drawable.ic_menu_save, "⏹ REC", "recStop", 15))
        session.setPlaybackState(PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
                PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_STOP)
            .setState(if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1f).build())
        startForeground(4721, b.build())
    }

    override fun onDestroy() {
        silence()
        handler.removeCallbacks(fade)
        handler.removeCallbacks(habit)
        handler.removeCallbacks(listener)
        destroyed = true
        StreamRecorder.removeListener(recorder)
        wake?.let { if (it.isHeld) it.release() }
        player?.release()
        player = null
        session.release()
        current = ""
        super.onDestroy()
    }

    companion object {
        var current = ""
        var startBytes = 0L
    }
}

class RadioAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == "alarm") RadioStore.start(context, Intent(context, TvrRadioService::class.java).setAction("alarm"))
        if (intent.action == "rec") {
            RadioStore.prefs(context).edit().remove("recAt").apply()
            RadioStore.start(context, Intent(context, TvrRadioService::class.java).setAction("recAlarm"))
        }
        if (intent.action == "remind") RadioStore.start(context,
            Intent(context, TvrRadioService::class.java).setAction("remind").putExtra("i", intent.getIntExtra("id", 0)))
        RadioStore.schedule(context)
        RadioStore.scheduleRecording(context)
        RadioStore.scheduleReminders(context)
    }
}

/** ویجت: چهار ایستگاه اول «ایستگاه‌های من» و دکمهٔ توقف. */
class RadioWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = update(context)

    companion object {
        fun update(c: Context) {
            val v = RemoteViews(c.packageName, TvRadioModule.res(c, "layout", "widget_radio"))
            val mine = RadioStore.get(c, "mine")
            listOf(TvRadioModule.res(c, "id", "radio_w1"), TvRadioModule.res(c, "id", "radio_w2"), TvRadioModule.res(c, "id", "radio_w3"), TvRadioModule.res(c, "id", "radio_w4")).forEachIndexed { i, id ->
                v.setTextViewText(id, mine.getOrNull(i)?.name ?: "⭐")
                v.setOnClickPendingIntent(id, if (i < mine.size) RadioStore.pending(c, "mine", 20 + i, i)
                else PendingIntent.getActivity(c, 2, Intent(c, TvrRadioHubActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            }
            v.setOnClickPendingIntent(TvRadioModule.res(c, "id", "radio_stop"), RadioStore.pending(c, "stop", 30))
            AppWidgetManager.getInstance(c).updateAppWidget(ComponentName(c, RadioWidget::class.java), v)
        }
    }
}
