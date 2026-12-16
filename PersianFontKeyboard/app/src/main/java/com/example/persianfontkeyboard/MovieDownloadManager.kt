package com.example.persianfontkeyboard

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFprobeKit
import com.arthenica.ffmpegkit.ReturnCode
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

enum class DlState { QUEUED, DOWNLOADING, PAUSED, PROCESSING, COMPLETED, FAILED, CANCELED }

/** یک بخش از فایل در دانلود چندبخشی: بایت‌های [start, end) که تا [pos] نوشته شده‌اند. */
class Seg(val start: Long, val end: Long) {
    @Volatile var pos: Long = start
}

/** یک دانلود (یا کپی از گوشی). فیلدهای پویا @Volatile هستند چون رشتهٔ دانلود و رابط کاربری هر دو می‌خوانند. */
class MovieDownload(
    val id: String,
    /** لینک http(s) یا (برای کپی از گوشی) آدرس content:// */
    val source: String,
    val isLocal: Boolean,
    @Volatile var title: String,
    /** ۰ = بدون تغییر؛ در غیر این صورت بیشینهٔ ارتفاع (۷۲۰، ۴۸۰، ۳۶۰) برای تبدیل پس از دانلود */
    val qualityHeight: Int,
    /** هدرهای اختیاری درخواست (هر خط «Name: value») */
    val headers: String = "",
    /** پوشهٔ ذخیره (حافظهٔ داخلی یا کارت SD)؛ خالی = پوشهٔ انتخاب‌شدهٔ فعلی */
    val dirPath: String = ""
) {
    @Volatile var state: DlState = DlState.QUEUED
    @Volatile var totalBytes: Long = -1L
    @Volatile var downloadedBytes: Long = 0L
    @Volatile var speedBps: Double = 0.0
    @Volatile var error: String? = null
    @Volatile var note: String? = null
    @Volatile var processPercent: Int = 0
    @Volatile var ext: String = "mp4"
    @Volatile var finalPath: String? = null
    /** true وقتی فایل اصلی با نسخهٔ کم‌کیفیت‌تر جایگزین شده (پلیر همزمان باید به فایل نهایی برود) */
    @Volatile var converted = false
    @Volatile var pauseRequested = false
    @Volatile var cancelRequested = false
    @Volatile var connection: HttpURLConnection? = null
    @Volatile var future: Future<*>? = null
    @Volatile var ffmpegSession: Long = -1L
    /** بخش‌های دانلود چندبخشی (null = دانلود تک‌رشته‌ای) */
    @Volatile var segs: Array<Seg>? = null
    val segConns = CopyOnWriteArrayList<HttpURLConnection>()
    @Volatile internal var lastNotify = 0L

    val isActive: Boolean get() = state == DlState.QUEUED || state == DlState.DOWNLOADING || state == DlState.PROCESSING
    val isAdaptive: Boolean get() = !isLocal && MovieFormat.isAdaptive(source)

    fun percent(): Int = MovieFormat.percent(downloadedBytes, totalBytes)
    fun etaSeconds(): Long = MovieFormat.etaSeconds(downloadedBytes, totalBytes, speedBps)

    /** چند بایت از [p] به بعد همین حالا روی دیسک آماده است (برای پخش همزمان). */
    fun availableFrom(p: Long): Long {
        val s = segs ?: return downloadedBytes - p
        for (g in s) if (p >= g.start && p < g.end) return maxOf(0L, g.pos - p)
        return 0L
    }
}

/** مسیرهای ذخیرهٔ فیلم‌های دانلودشده (حافظهٔ داخلی و کارت SD). */
object MovieStore {
    const val DIR_NAME = "downloaded_movies"
    private const val PREFS = "movie_downloads"
    private const val KEY_STORAGE = "storage_index"

    /** همهٔ پوشه‌های قابل‌استفاده؛ اولی حافظهٔ داخلی، بقیه کارت SD یا حافظهٔ دوم. */
    fun dirs(context: Context): List<File> {
        val list = try { context.getExternalFilesDirs(DIR_NAME)?.filterNotNull() ?: emptyList() } catch (_: Exception) { emptyList() }
        val out = if (list.isEmpty()) listOf(File(context.filesDir, DIR_NAME)) else list
        out.forEach { if (!it.exists()) it.mkdirs() }
        return out
    }

    fun selectedIndex(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_STORAGE, 0).coerceIn(0, dirs(context).size - 1)

    fun setSelectedIndex(context: Context, i: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_STORAGE, i).apply()
    }

    /** پوشهٔ انتخاب‌شده برای دانلودهای تازه. */
    fun dir(context: Context): File = dirs(context)[selectedIndex(context)]

    fun isVideo(f: File): Boolean = f.isFile && f.length() > 0 && f.extension.lowercase() in MovieFormat.VIDEO_EXTS

    /** فیلم‌های کامل‌شده در همهٔ پوشه‌ها (فایل‌های .part نیمه‌کاره نمایش داده نمی‌شوند). */
    fun list(context: Context): List<File> =
        dirs(context).flatMap { d -> d.listFiles()?.filter { isVideo(it) } ?: emptyList() }.sortedByDescending { it.lastModified() }

    fun mimeOf(f: File): String = when (f.extension.lowercase()) {
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "mov" -> "video/quicktime"
        "avi" -> "video/x-msvideo"
        "ts" -> "video/mp2t"
        "3gp" -> "video/3gpp"
        "flv" -> "video/x-flv"
        "wmv" -> "video/x-ms-wmv"
        "mpg", "mpeg" -> "video/mpeg"
        else -> "video/mp4"
    }
}

/**
 * موتور دانلود فیلم (بدون وابستگی به صفحه):
 *  - دانلود تک‌رشته‌ای یا چندبخشی (۲ تا ۸ اتصال همزمان) با قابلیت «ادامه» (سرآیند Range)
 *  - توقف، ادامه، لغو؛ درصد، حجم، سرعت و زمان باقی‌مانده؛ محدودیت سرعت؛ «فقط با وای‌فای»
 *  - هدرهای دلخواه (Referer، User-Agent، Cookie، …) برای لینک‌های محافظت‌شده
 *  - لینک‌های m3u8 و mpd با FFmpeg (بدون قابلیت ادامه؛ ادامه = شروع دوباره)
 *  - کپی فیلم از گوشی؛ تبدیل اختیاری به کیفیت پایین‌تر
 *  - فایل نیمه‌کاره «<id>.part» همزمان نوشته می‌شود تا پلیر بخش دانلودشده را ببیند
 */
object MovieDownloadManager {

    interface Listener {
        fun onDownloadChanged(task: MovieDownload)
    }

    private const val PREFS = "movie_downloads"
    private const val KEY = "tasks"
    private const val KEY_AUTO_GALLERY = "auto_gallery"
    private const val KEY_WIFI_ONLY = "wifi_only"
    private const val KEY_LIMIT = "speed_limit_kbps"
    private const val KEY_CONN = "connections"
    private const val UA = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120 Mobile Safari/537.36"
    private const val BUFFER = 64 * 1024
    private const val MIN_SEGMENT_TOTAL = 8L * 1024 * 1024

    private val main = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArrayList<Listener>()
    private val tasks = LinkedHashMap<String, MovieDownload>()
    private val pool = Executors.newFixedThreadPool(2)

    @Volatile private var app: Context? = null

    // ------------------------------------------------------------------ راه‌اندازی و فهرست

    fun ensure(context: Context) {
        if (app != null) return
        synchronized(tasks) {
            if (app != null) return
            app = context.applicationContext
            load()
        }
    }

    fun addListener(l: Listener) { if (!listeners.contains(l)) listeners.add(l) }
    fun removeListener(l: Listener) { listeners.remove(l) }

    fun all(): List<MovieDownload> = synchronized(tasks) { tasks.values.toList().sortedByDescending { it.id } }
    fun get(id: String): MovieDownload? = synchronized(tasks) { tasks[id] }
    fun activeCount(): Int = synchronized(tasks) { tasks.values.count { it.isActive } }

    private fun dirOf(t: MovieDownload): File {
        val d = if (t.dirPath.isBlank()) MovieStore.dir(requireApp()) else File(t.dirPath)
        if (!d.exists()) d.mkdirs()
        return d
    }

    fun partFile(t: MovieDownload): File = File(dirOf(t), "${t.id}.part")
    private fun segFile(t: MovieDownload): File = File(dirOf(t), "${t.id}.seg")

    /** فایل فعلی که پلیر باید از آن بخواند: .part در حال دانلود، یا فایل نهایی. */
    fun currentFile(t: MovieDownload): File {
        val fp = t.finalPath
        if (t.state == DlState.COMPLETED && fp != null && File(fp).exists()) return File(fp)
        val part = partFile(t)
        if (part.exists()) return part
        return if (fp != null) File(fp) else part
    }

    var autoSaveToGallery: Boolean
        get() = prefs().getBoolean(KEY_AUTO_GALLERY, false)
        set(v) { prefs().edit().putBoolean(KEY_AUTO_GALLERY, v).apply() }

    /** فقط با شبکهٔ بدون‌حجم (وای‌فای) دانلود کن. */
    var wifiOnly: Boolean
        get() = prefs().getBoolean(KEY_WIFI_ONLY, false)
        set(v) { prefs().edit().putBoolean(KEY_WIFI_ONLY, v).apply() }

    /** سقف سرعت به کیلوبایت بر ثانیه؛ ۰ = نامحدود. */
    var speedLimitKBps: Int
        get() = prefs().getInt(KEY_LIMIT, 0)
        set(v) { prefs().edit().putInt(KEY_LIMIT, v).apply() }

    /** تعداد اتصال همزمان برای هر دانلود (۱، ۲، ۴ یا ۸). */
    var connections: Int
        get() = prefs().getInt(KEY_CONN, 4).coerceIn(1, 8)
        set(v) { prefs().edit().putInt(KEY_CONN, v.coerceIn(1, 8)).apply() }

    // ------------------------------------------------------------------ دستورها

    /** صف کردن دانلود تازه (لینک) یا کپی از گوشی. */
    fun enqueue(source: String, isLocal: Boolean, title: String, qualityHeight: Int, headers: String = ""): MovieDownload {
        val t = MovieDownload(
            id = System.currentTimeMillis().toString() + (1000..9999).random(),
            source = source,
            isLocal = isLocal,
            title = MovieFormat.sanitize(title),
            qualityHeight = qualityHeight,
            headers = headers,
            dirPath = MovieStore.dir(requireApp()).absolutePath
        )
        if (!isLocal) {
            MovieFormat.extFromUrl(source)?.let { t.ext = it }
            if (t.isAdaptive) t.ext = "mp4"
        }
        synchronized(tasks) { tasks[t.id] = t }
        persist()
        start(t)
        return t
    }

    private fun killNetwork(t: MovieDownload) {
        try { t.connection?.disconnect() } catch (_: Exception) {}
        for (c in t.segConns) try { c.disconnect() } catch (_: Exception) {}
    }

    fun pause(id: String) {
        val t = get(id) ?: return
        if (t.state == DlState.PROCESSING) {
            // تبدیل کیفیت قابل توقف نیست؛ «رد کردن تبدیل» = نگه داشتن فایل اصلی
            t.cancelRequested = true
            if (t.ffmpegSession >= 0) FFmpegKit.cancel(t.ffmpegSession)
            return
        }
        if (!t.isActive) return
        t.pauseRequested = true
        killNetwork(t)
        if (t.state == DlState.DOWNLOADING && t.ffmpegSession >= 0) FFmpegKit.cancel(t.ffmpegSession)
        if (t.state == DlState.QUEUED) {
            t.future?.cancel(false)
            setState(t, DlState.PAUSED)
        }
    }

    fun resume(id: String) {
        val t = get(id) ?: return
        if (t.state != DlState.PAUSED && t.state != DlState.FAILED) return
        t.pauseRequested = false
        t.cancelRequested = false
        t.error = null
        start(t)
    }

    fun pauseAll() { all().filter { it.isActive }.forEach { pause(it.id) } }

    /** لغو کامل: فایل نیمه‌کاره پاک و دانلود از فهرست برداشته می‌شود. */
    fun cancel(id: String) {
        val t = get(id) ?: return
        t.cancelRequested = true
        t.pauseRequested = false
        killNetwork(t)
        if (t.ffmpegSession >= 0) FFmpegKit.cancel(t.ffmpegSession)
        t.future?.cancel(false)
        if (!t.isActive || t.state == DlState.QUEUED) discard(t)
        // اگر در حال اجراست، خود رشتهٔ کار هنگام دیدن cancelRequested discard می‌کند
    }

    /** حذف از فهرست؛ با [deleteFile] خودِ فیلم هم پاک می‌شود. */
    fun remove(id: String, deleteFile: Boolean) {
        val t = get(id) ?: return
        if (t.isActive) { cancel(id); return }
        if (deleteFile) {
            try { t.finalPath?.let { File(it).delete() } } catch (_: Exception) {}
            try { partFile(t).delete() } catch (_: Exception) {}
            try { segFile(t).delete() } catch (_: Exception) {}
        }
        synchronized(tasks) { tasks.remove(id) }
        persist()
        t.state = DlState.CANCELED
        notifyChanged(t, true)
    }

    private fun discard(t: MovieDownload) {
        try { partFile(t).delete() } catch (_: Exception) {}
        try { segFile(t).delete() } catch (_: Exception) {}
        synchronized(tasks) { tasks.remove(t.id) }
        persist()
        t.state = DlState.CANCELED
        notifyChanged(t, true)
    }

    private fun start(t: MovieDownload) {
        setState(t, DlState.QUEUED)
        t.future = pool.submit { run(t) }
    }

    // ------------------------------------------------------------------ اجرای کار

    private fun run(t: MovieDownload) {
        try {
            if (t.cancelRequested) { discard(t); return }
            if (t.pauseRequested) { setState(t, DlState.PAUSED); return }
            t.error = null
            setState(t, DlState.DOWNLOADING)
            val done = when {
                t.isLocal -> copyLocal(t)
                t.isAdaptive -> adaptiveDownload(t)
                else -> httpDownload(t)
            }
            when {
                t.cancelRequested -> discard(t)
                !done || t.pauseRequested -> { t.speedBps = 0.0; setState(t, DlState.PAUSED) }
                else -> finish(t)
            }
        } catch (e: Exception) {
            if (t.cancelRequested) { discard(t); return }
            if (t.pauseRequested) { t.speedBps = 0.0; setState(t, DlState.PAUSED); return }
            t.speedBps = 0.0
            t.error = e.message ?: e.javaClass.simpleName
            setState(t, DlState.FAILED)
        }
    }

    private class FatalHttp(msg: String) : IOException(msg)

    /** محدودکنندهٔ سرعت (پنجرهٔ لغزان). */
    private class Limiter {
        private var windowStart = System.nanoTime()
        private var bytes = 0L
        fun acquire(n: Int, limitBps: Long) {
            if (limitBps <= 0L) return
            bytes += n
            val now = System.nanoTime()
            val elapsed = (now - windowStart) / 1e9
            val expected = bytes / limitBps.toDouble()
            if (expected > elapsed) {
                try { Thread.sleep(minOf(((expected - elapsed) * 1000).toLong(), 400L)) } catch (_: InterruptedException) {}
            }
            if (elapsed > 2.0) { windowStart = now; bytes = 0L }
        }
    }

    private fun limitBps(shareOf: Int = 1): Long {
        val k = speedLimitKBps
        return if (k <= 0) 0L else maxOf(1024L, k * 1024L / maxOf(1, shareOf))
    }

    private fun onUnmetered(): Boolean = try {
        val cm = requireApp().getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val n = cm.activeNetwork
        val c = if (n != null) cm.getNetworkCapabilities(n) else null
        c != null && c.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    } catch (_: Exception) { true }

    /** اگر «فقط وای‌فای» روشن است تا وصل‌شدن وای‌فای منتظر می‌ماند. false = با توقف/لغو قطع شد. */
    private fun waitForNetwork(t: MovieDownload): Boolean {
        if (!wifiOnly || onUnmetered()) return true
        t.note = AppLang.t("منتظر اتصال وای‌فای…", "Waiting for Wi-Fi…")
        t.speedBps = 0.0
        notifyChanged(t, true)
        while (!onUnmetered()) {
            if (t.cancelRequested || t.pauseRequested) { t.note = null; return false }
            try { Thread.sleep(1000) } catch (_: InterruptedException) { t.note = null; return false }
            if (!wifiOnly) break
        }
        t.note = null
        return true
    }

    private fun openConnection(t: MovieDownload, range: String?, url0: String = t.source): HttpURLConnection {
        var url = URL(url0)
        var hops = 0
        val custom = MovieFormat.parseHeaders(t.headers)
        while (true) {
            val c = url.openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 20000
            c.readTimeout = 30000
            c.setRequestProperty("User-Agent", UA)
            c.setRequestProperty("Accept", "*/*")
            c.setRequestProperty("Accept-Encoding", "identity")
            for ((k, v) in custom) c.setRequestProperty(k, v)
            if (range != null) c.setRequestProperty("Range", "bytes=$range")
            val code = c.responseCode
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                val loc = c.getHeaderField("Location") ?: throw IOException("redirect without location")
                c.disconnect()
                url = URL(url, loc)
                if (++hops > 8) throw IOException("too many redirects")
                continue
            }
            return c
        }
    }

    private fun checkSpace(t: MovieDownload, existing: Long) {
        val need = if (t.totalBytes > 0) t.totalBytes - existing else 0L
        if (need > 0 && dirOf(t).usableSpace < need + 50L * 1024 * 1024) {
            throw FatalHttp(AppLang.t("فضای خالی محل ذخیره کافی نیست", "Not enough free space in the storage location"))
        }
    }

    /** نوع محتوا و پسوند را از سرآیندها می‌خواند؛ true یعنی لینک در واقع m3u8 است. */
    private fun inspectHeaders(t: MovieDownload, conn: HttpURLConnection): Boolean {
        val ctype = conn.contentType?.lowercase() ?: ""
        if (ctype.startsWith("text/html")) throw FatalHttp(AppLang.t("این لینک، فایل فیلم نیست (صفحهٔ وب است). لینک را دوباره در همین صفحه بچسبانید تا برنامه لینک واقعی فیلم را پیدا کند.", "This link isn't a video file (it's a web page). Paste it again on this page so the app can find the real movie link."))
        if (ctype.contains("mpegurl")) return true
        if (t.ext == "mp4" || MovieFormat.extFromUrl(t.source) == null) MovieFormat.extFromMime(ctype)?.let { t.ext = it }
        MovieFormat.filenameFromDisposition(conn.getHeaderField("Content-Disposition"))?.let { fn ->
            val e = fn.substringAfterLast('.', "").lowercase()
            if (e in MovieFormat.VIDEO_EXTS) t.ext = e
        }
        return false
    }

    /** آیا سرور Range را می‌پذیرد؟ اندازهٔ کل را برمی‌گرداند؛ ‎-1 یعنی نه (یا نامشخص). */
    private fun probeRange(t: MovieDownload): Long {
        var conn: HttpURLConnection? = null
        try {
            conn = openConnection(t, "0-0")
            if (conn.responseCode != 206) return -1L
            if (inspectHeaders(t, conn)) return -1L
            return MovieFormat.contentRangeTotal(conn.getHeaderField("Content-Range"))
        } finally {
            try { conn?.disconnect() } catch (_: Exception) {}
        }
    }

    /** true = همهٔ بایت‌ها دریافت شد؛ false = با توقف/لغو قطع شد. */
    private fun httpDownload(t: MovieDownload): Boolean {
        val part = partFile(t)
        if (t.segs == null && segFile(t).exists()) loadSegs(t)
        if (t.segs != null) return segmentedDownload(t)
        val firstExisting = if (part.exists()) part.length() else 0L
        if (firstExisting == 0L && connections > 1) {
            if (!waitForNetwork(t)) return false
            val total = try { probeRange(t) } catch (e: FatalHttp) { throw e } catch (e: Exception) { -1L }
            if (total >= MIN_SEGMENT_TOTAL) {
                setupSegments(t, total)
                return segmentedDownload(t)
            }
        }
        val limiter = Limiter()
        var attempt = 0
        while (true) {
            if (t.cancelRequested || t.pauseRequested) return false
            if (!waitForNetwork(t)) return false
            var conn: HttpURLConnection? = null
            try {
                val existing = if (part.exists()) part.length() else 0L
                conn = openConnection(t, if (existing > 0) "$existing-" else null)
                t.connection = conn
                val code = conn.responseCode
                var start = existing
                when {
                    code == 206 -> {
                        val tot = MovieFormat.contentRangeTotal(conn.getHeaderField("Content-Range"))
                        t.totalBytes = if (tot > 0) tot else (conn.contentLengthLong.takeIf { it > 0 }?.plus(existing) ?: -1L)
                    }
                    code == 200 -> {
                        start = 0L
                        t.totalBytes = conn.contentLengthLong
                    }
                    code == 416 -> {
                        if (existing > 0 && t.totalBytes in 1..existing) return true
                        part.delete()
                        throw IOException("HTTP 416")
                    }
                    code in 400..499 -> throw FatalHttp("HTTP $code")
                    else -> throw IOException("HTTP $code")
                }
                if (inspectHeaders(t, conn)) {
                    try { conn.disconnect() } catch (_: Exception) {}
                    return adaptiveDownload(t)
                }
                checkSpace(t, start)

                RandomAccessFile(part, "rw").use { raf ->
                    if (start == 0L) raf.setLength(0)
                    raf.seek(start)
                    t.downloadedBytes = start
                    val buf = ByteArray(BUFFER)
                    var lastTime = System.nanoTime()
                    var lastBytes = start
                    var lastNet = System.currentTimeMillis()
                    conn.inputStream.use { ins ->
                        while (true) {
                            if (t.cancelRequested || t.pauseRequested) return false
                            val n = ins.read(buf)
                            if (n < 0) break
                            raf.write(buf, 0, n)
                            t.downloadedBytes += n
                            attempt = 0
                            limiter.acquire(n, limitBps())
                            val now = System.nanoTime()
                            val dt = (now - lastTime) / 1e9
                            if (dt >= 0.7) {
                                val inst = (t.downloadedBytes - lastBytes) / dt
                                t.speedBps = if (t.speedBps <= 0.0) inst else t.speedBps * 0.6 + inst * 0.4
                                lastTime = now
                                lastBytes = t.downloadedBytes
                            }
                            notifyChanged(t, false)
                            if (wifiOnly && System.currentTimeMillis() - lastNet > 2000) {
                                lastNet = System.currentTimeMillis()
                                if (!onUnmetered()) throw IOException("wifi lost")
                            }
                        }
                    }
                }
                if (t.totalBytes > 0 && t.downloadedBytes < t.totalBytes) throw IOException(AppLang.t("دانلود ناقام ماند", "The download ended early"))
                return true
            } catch (e: FatalHttp) {
                throw e
            } catch (e: Exception) {
                if (t.cancelRequested || t.pauseRequested) return false
                attempt++
                if (attempt > 6) throw e
                t.speedBps = 0.0
                t.note = AppLang.t("قطع شد؛ تلاش دوباره (${TehranTime.faDigits(attempt.toString())})…", "Connection lost; retrying ($attempt)…")
                notifyChanged(t, true)
                if (!sleepChecking(t, minOf(2000 * attempt, 10000))) return false
                t.note = null
            } finally {
                try { conn?.disconnect() } catch (_: Exception) {}
                t.connection = null
            }
        }
    }

    /** خواب با بررسی توقف/لغو؛ false = قطع شد. */
    private fun sleepChecking(t: MovieDownload, ms: Int): Boolean {
        var waited = 0
        while (waited < ms) {
            if (t.cancelRequested || t.pauseRequested) return false
            try { Thread.sleep(250) } catch (_: InterruptedException) { return false }
            waited += 250
        }
        return true
    }

    // ------------------------------------------------------------------ دانلود چندبخشی

    private fun setupSegments(t: MovieDownload, total: Long) {
        t.totalBytes = total
        checkSpace(t, 0L)
        val n = connections
        val chunk = (total + n - 1) / n
        val list = ArrayList<Seg>()
        var s = 0L
        while (s < total) {
            list.add(Seg(s, minOf(total, s + chunk)))
            s += chunk
        }
        RandomAccessFile(partFile(t), "rw").use { it.setLength(total) }
        t.segs = list.toTypedArray()
        t.downloadedBytes = 0L
        persistSegs(t)
    }

    private fun persistSegs(t: MovieDownload) {
        val g = t.segs ?: return
        try {
            val arr = JSONArray()
            for (x in g) arr.put(JSONArray().put(x.start).put(x.end).put(x.pos))
            segFile(t).writeText(JSONObject().put("total", t.totalBytes).put("segs", arr).toString())
        } catch (_: Exception) {
        }
    }

    private fun loadSegs(t: MovieDownload) {
        try {
            val o = JSONObject(segFile(t).readText())
            val total = o.getLong("total")
            val part = partFile(t)
            if (!part.exists() || part.length() != total) {
                segFile(t).delete()
                part.delete()
                return
            }
            val arr = o.getJSONArray("segs")
            val list = ArrayList<Seg>()
            for (i in 0 until arr.length()) {
                val a = arr.getJSONArray(i)
                list.add(Seg(a.getLong(0), a.getLong(1)).also { it.pos = a.getLong(2).coerceIn(it.start, it.end) })
            }
            t.totalBytes = total
            t.segs = list.toTypedArray()
            t.downloadedBytes = list.sumOf { it.pos - it.start }
        } catch (_: Exception) {
            try { segFile(t).delete() } catch (_: Exception) {}
        }
    }

    private fun segmentedDownload(t: MovieDownload): Boolean {
        val segs = t.segs ?: return false
        val failure = AtomicReference<Exception?>(null)
        val stop = AtomicBoolean(false)
        t.downloadedBytes = segs.sumOf { it.pos - it.start }
        val threads = segs.filter { it.pos < it.end }.map { g ->
            Thread { segmentWorker(t, g, segs.size, failure, stop) }.also { it.start() }
        }
        var lastTime = System.nanoTime()
        var lastBytes = t.downloadedBytes
        var lastPersist = System.currentTimeMillis()
        while (threads.any { it.isAlive }) {
            try { Thread.sleep(300) } catch (_: InterruptedException) {}
            t.downloadedBytes = segs.sumOf { it.pos - it.start }
            val now = System.nanoTime()
            val dt = (now - lastTime) / 1e9
            if (dt >= 0.7) {
                val inst = (t.downloadedBytes - lastBytes) / dt
                t.speedBps = if (t.speedBps <= 0.0) inst else t.speedBps * 0.6 + inst * 0.4
                lastTime = now
                lastBytes = t.downloadedBytes
            }
            if (System.currentTimeMillis() - lastPersist > 1500) { persistSegs(t); lastPersist = System.currentTimeMillis() }
            if (failure.get() != null || t.cancelRequested || t.pauseRequested) {
                stop.set(true)
                killNetwork(t)
            }
            notifyChanged(t, false)
        }
        threads.forEach { try { it.join() } catch (_: InterruptedException) {} }
        t.downloadedBytes = segs.sumOf { it.pos - it.start }
        persistSegs(t)
        if (t.cancelRequested || t.pauseRequested) return false
        failure.get()?.let { throw it }
        if (segs.any { it.pos < it.end }) throw IOException(AppLang.t("دانلود ناقام ماند", "The download ended early"))
        try { segFile(t).delete() } catch (_: Exception) {}
        return true
    }

    private fun segmentWorker(t: MovieDownload, g: Seg, count: Int, failure: AtomicReference<Exception?>, stop: AtomicBoolean) {
        val part = partFile(t)
        val limiter = Limiter()
        var attempt = 0
        val buf = ByteArray(BUFFER)
        while (g.pos < g.end && !stop.get() && !t.cancelRequested && !t.pauseRequested) {
            var conn: HttpURLConnection? = null
            try {
                if (!waitForNetwork(t)) return
                conn = openConnection(t, "${g.pos}-${g.end - 1}")
                t.segConns.add(conn)
                val code = conn.responseCode
                if (code != 206) throw FatalHttp(if (code in 400..499) "HTTP $code" else AppLang.t("سرور دانلود چندبخشی را نپذیرفت؛ در تنظیمات تعداد اتصال را ۱ بگذارید", "The server refused multi-part download; set connections to 1 in the settings"))
                RandomAccessFile(part, "rw").use { raf ->
                    raf.seek(g.pos)
                    conn.inputStream.use { ins ->
                        while (g.pos < g.end) {
                            if (stop.get() || t.cancelRequested || t.pauseRequested) return
                            val want = minOf(buf.size.toLong(), g.end - g.pos).toInt()
                            val n = ins.read(buf, 0, want)
                            if (n < 0) break
                            raf.write(buf, 0, n)
                            g.pos += n
                            attempt = 0
                            limiter.acquire(n, limitBps(count))
                        }
                    }
                }
                if (g.pos < g.end) throw IOException("segment ended early")
            } catch (e: FatalHttp) {
                failure.compareAndSet(null, e)
                stop.set(true)
                return
            } catch (e: Exception) {
                if (stop.get() || t.cancelRequested || t.pauseRequested) return
                attempt++
                if (attempt > 6) {
                    failure.compareAndSet(null, e)
                    stop.set(true)
                    return
                }
                var waited = 0
                while (waited < minOf(2000 * attempt, 10000) && !stop.get() && !t.cancelRequested && !t.pauseRequested) {
                    try { Thread.sleep(250) } catch (_: InterruptedException) { return }
                    waited += 250
                }
            } finally {
                conn?.let {
                    t.segConns.remove(it)
                    try { it.disconnect() } catch (_: Exception) {}
                }
            }
        }
    }

    // ------------------------------------------------------------------ m3u8 / mpd با FFmpeg

    /** دانلود پخش تطبیقی به mp4 با FFmpeg. توقف ممکن نیست؛ «ادامه» از اول شروع می‌کند. */
    private fun adaptiveDownload(t: MovieDownload): Boolean {
        val part = partFile(t)
        part.delete()
        t.ext = "mp4"
        t.downloadedBytes = 0L
        t.totalBytes = -1L
        t.note = AppLang.t("در حال آماده‌سازی…", "Preparing…")
        notifyChanged(t, true)
        var durationMs = 0L
        try {
            val info = FFprobeKit.getMediaInformation(t.source)
            durationMs = (((info.mediaInformation?.duration)?.toDoubleOrNull() ?: 0.0) * 1000).toLong()
        } catch (_: Exception) {
        }
        t.note = null
        if (t.cancelRequested || t.pauseRequested) return false
        val h = MovieFormat.parseHeaders(t.headers)
        val ua = (h.entries.firstOrNull { it.key.equals("User-Agent", true) }?.value ?: UA).replace("\"", "")
        val ref = h.entries.firstOrNull { it.key.equals("Referer", true) }?.value?.replace("\"", "")
        val cmd = "-y -user_agent \"$ua\" " + (if (ref != null) "-referer \"$ref\" " else "") +
            "-i \"${t.source}\" -map 0:v:0? -map 0:a:0? -c copy -f mp4 \"${part.absolutePath}\""
        val latch = CountDownLatch(1)
        var ok = false
        var logs = ""
        var lastTime = System.nanoTime()
        var lastBytes = 0L
        val session = FFmpegKit.executeAsync(cmd, { s ->
            ok = ReturnCode.isSuccess(s.returnCode) && part.length() > 0
            if (!ok) logs = try { s.allLogsAsString?.takeLast(300) ?: "" } catch (_: Exception) { "" }
            latch.countDown()
        }, { }, { st ->
            val size = st.size
            t.downloadedBytes = size
            val timeMs = st.time.toLong()
            if (durationMs > 0 && timeMs > 3000) t.totalBytes = (size.toDouble() * durationMs / timeMs).toLong()
            val now = System.nanoTime()
            val dt = (now - lastTime) / 1e9
            if (dt >= 0.7) {
                val inst = (size - lastBytes) / dt
                t.speedBps = if (t.speedBps <= 0.0) inst else t.speedBps * 0.6 + inst * 0.4
                lastTime = now
                lastBytes = size
            }
            notifyChanged(t, false)
        })
        t.ffmpegSession = session.sessionId
        if (t.cancelRequested || t.pauseRequested) FFmpegKit.cancel(session.sessionId)
        try { latch.await() } catch (_: InterruptedException) {}
        t.ffmpegSession = -1L
        if (t.cancelRequested || t.pauseRequested) {
            try { part.delete() } catch (_: Exception) {}
            t.downloadedBytes = 0L
            return false
        }
        if (!ok) throw IOException(AppLang.t("دانلود لینک m3u8/mpd ناموفق بود", "Downloading the m3u8/mpd link failed") + if (logs.isNotBlank()) ": $logs" else "")
        return true
    }

    // ------------------------------------------------------------------ کپی از گوشی

    private fun querySize(uri: Uri): Long = try {
        requireApp().contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use {
            if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else -1L
        } ?: -1L
    } catch (_: Exception) { -1L }

    private fun copyLocal(t: MovieDownload): Boolean {
        val uri = Uri.parse(t.source)
        val part = partFile(t)
        val existing = if (part.exists()) part.length() else 0L
        t.totalBytes = querySize(uri)
        checkSpace(t, existing)
        val ins = requireApp().contentResolver.openInputStream(uri) ?: throw IOException(AppLang.t("فایل باز نشد", "Couldn't open the file"))
        ins.use { input ->
            var skipped = 0L
            while (skipped < existing) {
                val s = input.skip(existing - skipped)
                if (s <= 0) { if (input.read() < 0) break else skipped++ } else skipped += s
            }
            val start = if (skipped == existing) existing else 0L
            RandomAccessFile(part, "rw").use { raf ->
                if (start == 0L) raf.setLength(0)
                raf.seek(start)
                t.downloadedBytes = start
                val buf = ByteArray(BUFFER)
                val limiter = Limiter()
                var lastTime = System.nanoTime()
                var lastBytes = start
                while (true) {
                    if (t.cancelRequested || t.pauseRequested) return false
                    val n = input.read(buf)
                    if (n < 0) break
                    raf.write(buf, 0, n)
                    t.downloadedBytes += n
                    limiter.acquire(n, limitBps())
                    val now = System.nanoTime()
                    val dt = (now - lastTime) / 1e9
                    if (dt >= 0.7) {
                        val inst = (t.downloadedBytes - lastBytes) / dt
                        t.speedBps = if (t.speedBps <= 0.0) inst else t.speedBps * 0.6 + inst * 0.4
                        lastTime = now
                        lastBytes = t.downloadedBytes
                    }
                    notifyChanged(t, false)
                }
            }
        }
        if (t.totalBytes <= 0) t.totalBytes = t.downloadedBytes
        return true
    }

    // ------------------------------------------------------------------ پایان کار و تبدیل کیفیت

    private fun uniqueFile(t: MovieDownload, base: String, ext: String): File {
        val d = dirOf(t)
        var f = File(d, "$base.$ext")
        var i = 2
        while (f.exists()) { f = File(d, "$base ($i).$ext"); i++ }
        return f
    }

    private fun finish(t: MovieDownload) {
        val part = partFile(t)
        if (!part.exists() || part.length() == 0L) throw IOException(AppLang.t("فایل خالی دریافت شد", "An empty file was received"))
        t.totalBytes = part.length()
        t.downloadedBytes = part.length()
        t.speedBps = 0.0
        val dest = uniqueFile(t, MovieFormat.sanitize(t.title), t.ext)
        if (!part.renameTo(dest)) {
            part.inputStream().use { i -> dest.outputStream().use { o -> i.copyTo(o) } }
            part.delete()
        }
        t.finalPath = dest.absolutePath

        if (t.qualityHeight > 0 && !t.cancelRequested) convertQuality(t, dest)

        t.cancelRequested = false
        t.segs = null
        setState(t, DlState.COMPLETED)
        if (autoSaveToGallery && MediaExport.isSupported()) {
            try { MediaExport.saveVideoToGallery(requireApp(), File(t.finalPath!!), MovieStore.mimeOf(File(t.finalPath!!))) } catch (_: Exception) {}
        }
    }

    /** تبدیل به کیفیت پایین‌تر؛ اگر فیلم از قبل کوچک‌تر است یا تبدیل ناموفق بود، فایل اصلی می‌ماند. */
    private fun convertQuality(t: MovieDownload, src: File) {
        var height = 0
        var durationMs = 0L
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(src.absolutePath)
            val w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            height = if (rot == 90 || rot == 270) w else h
            durationMs = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
        } finally {
            try { r.release() } catch (_: Exception) {}
        }
        if (height in 1..t.qualityHeight) return // از قبل به اندازهٔ خواسته (یا کمتر) است

        t.processPercent = 0
        t.note = null
        setState(t, DlState.PROCESSING)
        val out = uniqueFile(t, src.nameWithoutExtension + "_" + t.qualityHeight + "p", "mp4")
        val q = when (t.qualityHeight) { 720 -> 4; 480 -> 6; else -> 8 }
        val cmd = "-y -i \"${src.absolutePath}\" -map 0:v:0 -map 0:a:0? -vf scale=-2:${t.qualityHeight} " +
            "-c:v mpeg4 -q:v $q -c:a aac -b:a 128k -movflags +faststart \"${out.absolutePath}\""
        val latch = CountDownLatch(1)
        var ok = false
        val session = FFmpegKit.executeAsync(cmd, { s ->
            ok = ReturnCode.isSuccess(s.returnCode) && out.length() > 0
            latch.countDown()
        }, { }, { st ->
            if (durationMs > 0) {
                t.processPercent = ((st.time / durationMs) * 100.0).toInt().coerceIn(0, 100)
                notifyChanged(t, false)
            }
        })
        t.ffmpegSession = session.sessionId
        if (t.cancelRequested) FFmpegKit.cancel(session.sessionId)
        try { latch.await() } catch (_: InterruptedException) {}
        t.ffmpegSession = -1L
        if (ok && !t.cancelRequested) {
            try { src.delete() } catch (_: Exception) {}
            t.finalPath = out.absolutePath
            t.ext = "mp4"
            t.converted = true
        } else {
            try { out.delete() } catch (_: Exception) {}
        }
    }

    // ------------------------------------------------------------------ وضعیت، اطلاع‌رسانی، ذخیره

    private fun requireApp(): Context = app ?: throw IllegalStateException("MovieDownloadManager.ensure(context) was not called")

    private fun prefs() = requireApp().getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun setState(t: MovieDownload, s: DlState) {
        t.state = s
        if (s == DlState.PROCESSING) t.speedBps = 0.0
        persist()
        notifyChanged(t, true)
        MovieDownloadService.sync(requireApp())
    }

    private fun notifyChanged(t: MovieDownload, force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - t.lastNotify < 250) return
        t.lastNotify = now
        main.post { for (l in listeners) l.onDownloadChanged(t) }
    }

    private fun persist() {
        val arr = JSONArray()
        synchronized(tasks) {
            for (t in tasks.values) {
                arr.put(JSONObject().apply {
                    put("id", t.id); put("source", t.source); put("local", t.isLocal)
                    put("title", t.title); put("q", t.qualityHeight); put("state", t.state.name)
                    put("total", t.totalBytes); put("ext", t.ext)
                    put("headers", t.headers); put("dir", t.dirPath)
                    put("final", t.finalPath ?: JSONObject.NULL)
                    put("error", t.error ?: JSONObject.NULL)
                })
            }
        }
        prefs().edit().putString(KEY, arr.toString()).apply()
    }

    private fun load() {
        try {
            val arr = JSONArray(prefs().getString(KEY, "[]") ?: "[]")
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val t = MovieDownload(
                    o.getString("id"), o.getString("source"), o.optBoolean("local"), o.optString("title", "movie"), o.optInt("q", 0),
                    o.optString("headers", ""), o.optString("dir", "")
                )
                t.totalBytes = o.optLong("total", -1L)
                t.ext = o.optString("ext", "mp4")
                t.finalPath = if (o.isNull("final")) null else o.optString("final")
                t.error = if (o.isNull("error")) null else o.optString("error")
                val saved = try { DlState.valueOf(o.optString("state", "PAUSED")) } catch (_: Exception) { DlState.PAUSED }
                t.state = when (saved) {
                    DlState.COMPLETED -> if (t.finalPath?.let { File(it).exists() } == true) DlState.COMPLETED else continue
                    DlState.FAILED -> DlState.FAILED
                    DlState.CANCELED -> continue
                    else -> DlState.PAUSED // برنامه وسط کار بسته شده بود
                }
                if (t.state != DlState.COMPLETED) {
                    val part = partFile(t)
                    if (segFile(t).exists()) loadSegs(t)
                    if (t.segs == null) {
                        if (part.exists()) t.downloadedBytes = part.length()
                        else if (t.state == DlState.PAUSED && !t.isAdaptive) continue
                    }
                } else {
                    t.downloadedBytes = t.totalBytes
                }
                tasks[t.id] = t
            }
        } catch (_: Exception) {
        }
    }
}
