package com.example.persianfontkeyboard.tvradio

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.persianfontkeyboard.AppLang
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** بررسی نسخه و دانلود ماژول (دستی و خودکار) با توقف، ادامه و لغو. */
object TvRadioUpdates {
    private const val BASE = "https://github.com/ssanssak-hub/Ancient-Iranian-script-download-/releases/download/tv-radio-module/"
    private const val JSON_NAME = "tvradio-module.json"
    private const val ZIP_NAME = "tvradio-module.zip"
    private const val WORK = "tvradio_module_check"

    data class Remote(val version: Long, val name: String, val size: Long, val sha256: String,
                      val changelog: String, val minAppBuild: Long, val hostApi: Int)

    enum class State { IDLE, CHECKING, AVAILABLE, UP_TO_DATE, DOWNLOADING, PAUSED, INSTALLING, INSTALLED, ERROR }

    @Volatile var state = State.IDLE
        private set
    @Volatile var remote: Remote? = null
        private set
    @Volatile var done = 0L
        private set
    @Volatile var message = ""
        private set
    var listener: (() -> Unit)? = null

    private val stop = AtomicBoolean(false)
    @Volatile private var cancelled = false
    @Volatile private var busy = false
    private val main = Handler(Looper.getMainLooper())

    fun prefs(c: Context) = c.getSharedPreferences("tvradio_updates", Context.MODE_PRIVATE)
    fun autoCheck(c: Context) = prefs(c).getBoolean("auto_check", true)
    fun autoDownload(c: Context) = prefs(c).getBoolean("auto_download", false)
    fun wifiOnly(c: Context) = prefs(c).getBoolean("wifi_only", true)
    fun notifyNew(c: Context) = prefs(c).getBoolean("notify", true)
    fun intervalDays(c: Context) = prefs(c).getInt("interval_days", 1)
    fun lastCheck(c: Context) = prefs(c).getLong("last_check", 0L)

    private fun part(c: Context, r: Remote) = File(c.filesDir, "tvradio_download/${r.version}-${r.sha256.take(12)}.part")
    fun partialBytes(c: Context): Long = File(c.filesDir, "tvradio_download").listFiles()?.sumOf { it.length() } ?: 0L

    private fun set(s: State, text: String = "") {
        state = s
        message = text
        main.post { listener?.invoke() }
    }

    private fun fetchRemote(c: Context): Remote {
        val conn = URL(BASE + JSON_NAME).openConnection() as HttpURLConnection
        conn.connectTimeout = 20000
        conn.readTimeout = 20000
        conn.useCaches = false
        try {
            if (conn.responseCode == 404) throw java.io.IOException(AppLang.t("هنوز نسخه‌ای منتشر نشده است.", "No version has been published yet."))
            if (conn.responseCode != 200) throw java.io.IOException("HTTP ${conn.responseCode}")
            val o = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            prefs(c).edit().putLong("last_check", System.currentTimeMillis()).apply()
            return Remote(o.getLong("versionCode"), o.optString("versionName"), o.getLong("size"), o.getString("sha256"),
                o.optString("changelog"), o.optLong("minAppBuild"), o.optInt("hostApi", 1))
        } finally {
            conn.disconnect()
        }
    }

    private fun isNewer(c: Context, r: Remote) = !TvRadioModule.isInstalled(c) || r.version > TvRadioModule.installedVersion(c)

    fun check(c: Context) {
        val app = c.applicationContext
        if (busy) return
        busy = true
        set(State.CHECKING)
        Thread {
            try {
                val r = fetchRemote(app)
                remote = r
                set(if (!isNewer(app, r)) State.UP_TO_DATE else if (part(app, r).length() > 0) State.PAUSED else State.AVAILABLE)
                done = part(app, r).length()
            } catch (e: Exception) {
                set(State.ERROR, e.message ?: e.javaClass.simpleName)
            } finally {
                busy = false
                main.post { listener?.invoke() }
            }
        }.start()
    }

    /** شروع یا ادامهٔ دانلود و سپس نصب. */
    fun download(c: Context) {
        val app = c.applicationContext
        val r = remote ?: return
        if (busy) return
        busy = true
        stop.set(false)
        cancelled = false
        set(State.DOWNLOADING)
        Thread {
            try {
                if (fetchAndInstall(app, r) { stop.get() }) set(State.INSTALLED)
                else if (cancelled) {
                    part(app, r).delete()
                    done = 0L
                    set(State.AVAILABLE)
                } else set(State.PAUSED)
            } catch (e: Exception) {
                set(State.ERROR, e.message ?: e.javaClass.simpleName)
            } finally {
                busy = false
                main.post { listener?.invoke() }
            }
        }.start()
    }

    fun pause() = stop.set(true)

    fun cancel(c: Context) {
        cancelled = true
        stop.set(true)
        if (!busy) {
            File(c.filesDir, "tvradio_download").deleteRecursively()
            done = 0L
            set(if (remote != null) State.AVAILABLE else State.IDLE)
        }
    }

    @Synchronized
    private fun fetchAndInstall(app: Context, r: Remote, stopped: () -> Boolean): Boolean {
        val file = part(app, r)
        file.parentFile?.mkdirs()
        // فایل‌های ناتمام نسخه‌های دیگر
        file.parentFile?.listFiles()?.filter { it.name != file.name }?.forEach { it.delete() }
        val flag = AtomicBoolean(stopped())
        var last = 0L
        val ok = ResumableDownload.run(BASE + ZIP_NAME, file, r.size, r.sha256, flag) { got, _ ->
            done = got
            flag.set(stopped())
            val now = System.currentTimeMillis()
            if (now - last > 200) {
                last = now
                main.post { listener?.invoke() }
            }
        }
        if (!ok) return false
        set(State.INSTALLING)
        try {
            TvRadioModule.install(app, file)
        } finally {
            file.delete()
        }
        return true
    }

    fun runBackground(c: Context, isStopped: () -> Boolean) {
        if (!autoCheck(c) || !TvRadioModule.isInstalled(c) || busy) return
        val r = fetchRemote(c)
        if (!isNewer(c, r)) return
        remote = r
        if (autoDownload(c)) {
            busy = true
            try {
                if (fetchAndInstall(c, r, isStopped)) {
                    set(State.INSTALLED)
                    notify(c, AppLang.t("ماژول تلویزیون و رادیو به‌روز شد (${r.name}).", "The TV and radio module was updated (${r.name})."))
                }
            } finally {
                busy = false
            }
        } else notify(c, AppLang.t("نسخهٔ جدید ماژول تلویزیون و رادیو آماده است (${r.name}).", "A new TV and radio module is available (${r.name})."))
    }

    private fun notify(c: Context, text: String) {
        if (!notifyNew(c)) return
        try {
            val nm = NotificationManagerCompat.from(c)
            if (!nm.areNotificationsEnabled()) return
            if (Build.VERSION.SDK_INT >= 26) c.getSystemService(NotificationManager::class.java)
                .createNotificationChannel(NotificationChannel(WORK, AppLang.t("به‌روزرسانی تلویزیون و رادیو", "TV and radio updates"), NotificationManager.IMPORTANCE_DEFAULT))
            val open = PendingIntent.getActivity(c, 4730, Intent(c, TvRadioManagerActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            nm.notify(4730, NotificationCompat.Builder(c, WORK).setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(AppLang.t("پخش زنده تلویزیون و رادیو", "Live TV and radio")).setContentText(text)
                .setContentIntent(open).setAutoCancel(true).build())
        } catch (_: SecurityException) { }
    }

    fun schedule(c: Context) {
        val wm = WorkManager.getInstance(c)
        if (!autoCheck(c) || !TvRadioModule.isInstalled(c)) {
            wm.cancelUniqueWork(WORK)
            return
        }
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (wifiOnly(c)) NetworkType.UNMETERED else NetworkType.CONNECTED).build()
        wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<TvRadioCheckWorker>(intervalDays(c).toLong(), TimeUnit.DAYS).setConstraints(constraints).build())
    }
}
