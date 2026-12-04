package com.example.persianfontkeyboard

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * مدیریت «فونت‌های ایموجی» — کاملاً جدا از فونت‌های متن برنامه.
 *
 * فونت ایموجی فقط برای رسم خود ایموجی‌ها به کار می‌رود ([EmojiText]) و هرگز در فهرست فونت‌های
 * متنی، کیبورد یا استودیوها دیده نمی‌شود. سه منبع دارد:
 *  1) «سیستم»: فونت ایموجی خود اندروید/گوشی (پیش‌فرض). هیچ فایلی همراه برنامه نیست.
 *  2) دانلودشده از مخزن (پوشهٔ imoji-fonts): مثل فونت‌های متن، رمزنگاری‌شده (AES-GCM) ذخیره می‌شود.
 *  3) فونت‌هایی که کاربر خودش از گوشی اضافه کرده (کپی خصوصی در حافظهٔ برنامه).
 *
 * هر فونتی که اضافه یا دانلود شود باید واقعاً ایموجی داشته باشد (از روی جدول cmap بررسی می‌شود)؛
 * فونت متنِ معمولی به‌عنوان فونت ایموجی پذیرفته نمی‌شود.
 */
object EmojiFontManager {

    private const val TAG = "EmojiFont"
    const val SYSTEM_ID = "system"
    private const val PREFS = "emoji_prefs"
    private const val K_SELECTED = "selected_id"
    private const val K_RECENTS = "recents"
    private const val K_TONE = "skin_tone"
    private const val K_NOTIFY = "notify_updates"
    private const val K_AUTO = "auto_update"
    private const val K_WIFI_ONLY = "wifi_only"
    private const val K_CATALOG = "catalog_cache"
    private const val K_LAST_CHECK = "last_check_at"
    private const val K_UPDATE_SET = "update_available_set"
    private const val K_NOTIFIED_PREFIX = "notified_"
    private const val DL_DIR = "emoji_fonts"
    private const val USER_DIR = "user_emoji_fonts"
    private const val INDEX = "index.json"
    private const val MAX_FONT_BYTES = 60L * 1024L * 1024L
    private const val MAX_RECENTS = 36

    enum class Source { SYSTEM, DOWNLOADED, USER }

    class Entry(
        val id: String,
        val file: String,
        val family: String,
        val source: Source,
        val size: Long,
        val installedAt: Long,
        val revisionMilli: Long,
        val sha256: String,
        val gitSha: String
    )

    enum class Status { NOT_INSTALLED, UP_TO_DATE, UPDATE_AVAILABLE }

    class RemoteEmojiFont(
        val file: String,
        val family: String,
        val size: Long,
        val sha256: String,
        val gitSha: String,
        val revisionMilli: Long
    )

    class CheckReport(val catalog: List<RemoteEmojiFont>, val updates: List<RemoteEmojiFont>)

    sealed class InstallResult {
        class Ok(val entry: Entry) : InstallResult()
        class Fail(val message: String) : InstallResult()
    }

    class FetchException(message: String, cause: Throwable? = null) : Exception(message, cause)

    private val lock = Any()
    private var dlIndex: LinkedHashMap<String, Entry>? = null
    private val faceCache = HashMap<String, Pair<Long, Typeface>>()

    /** با هر تغییر فونت ایموجی (انتخاب، نصب، حذف) زیاد می‌شود؛ صفحه‌ها با آن می‌فهمند دوباره رسم کنند. */
    val version = AtomicInteger(0)

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun key(name: String): String = name.lowercase(Locale.ROOT)

    // ------------------------------------------------------------------ مسیرها و فهرست

    private fun dlDir(c: Context): File = File(c.applicationContext.noBackupFilesDir, DL_DIR).apply { mkdirs() }
    private fun userDir(c: Context): File = File(c.applicationContext.filesDir, USER_DIR).apply { mkdirs() }

    private fun blobFile(c: Context, name: String): File =
        File(dlDir(c), FontMeta.sha256OfText("dabire-emoji-font:" + key(name)).take(32) + ".dfe")

    private fun loadIndex(c: Context): LinkedHashMap<String, Entry> {
        dlIndex?.let { return it }
        val map = LinkedHashMap<String, Entry>()
        try {
            val f = File(dlDir(c), INDEX)
            if (f.isFile) {
                val arr = JSONObject(f.readText(Charsets.UTF_8)).getJSONArray("fonts")
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val file = o.getString("file")
                    map[key(file)] = Entry(
                        id = "dl:" + key(file), file = file,
                        family = o.optString("family", file.substringBeforeLast('.')),
                        source = Source.DOWNLOADED,
                        size = o.optLong("size", 0L), installedAt = o.optLong("at", 0L),
                        revisionMilli = o.optLong("rev", 0L),
                        sha256 = o.optString("sha", ""), gitSha = o.optString("git", "")
                    )
                }
            }
        } catch (_: Exception) {
            map.clear()
        }
        dlIndex = map
        return map
    }

    private fun saveIndex(c: Context, map: Map<String, Entry>) {
        val arr = JSONArray()
        for (e in map.values) {
            arr.put(
                JSONObject().put("file", e.file).put("family", e.family).put("size", e.size)
                    .put("at", e.installedAt).put("rev", e.revisionMilli).put("sha", e.sha256).put("git", e.gitSha)
            )
        }
        val d = dlDir(c)
        val tmp = File(d, "$INDEX.tmp")
        tmp.writeText(JSONObject().put("fonts", arr).toString(), Charsets.UTF_8)
        val target = File(d, INDEX)
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
    }

    /** فونت‌های ایموجیِ دانلودشده از مخزن. */
    fun listDownloaded(c: Context): List<Entry> = synchronized(lock) {
        val map = loadIndex(c)
        val missing = map.entries.filter { !blobFile(c, it.value.file).isFile }.map { it.key }
        if (missing.isNotEmpty()) {
            for (k in missing) map.remove(k)
            try { saveIndex(c, map) } catch (_: Exception) { }
        }
        map.values.sortedBy { it.family.lowercase(Locale.ROOT) }
    }

    /** فونت‌های ایموجیِ افزوده‌شده از گوشی. */
    fun listUser(c: Context): List<Entry> =
        userDir(c).listFiles()
            ?.filter { it.isFile && FontManager.isFontName(it.name) }
            ?.map {
                Entry(
                    id = "user:" + it.name, file = it.name,
                    family = it.name.removePrefix("user_").substringBeforeLast('.').replace('_', ' '),
                    source = Source.USER, size = it.length(), installedAt = it.lastModified(),
                    revisionMilli = 0L, sha256 = "", gitSha = ""
                )
            }
            ?.sortedBy { it.family.lowercase(Locale.ROOT) }
            ?: emptyList()

    fun downloadedEntry(c: Context, file: String): Entry? = synchronized(lock) {
        val e = loadIndex(c)[key(file)] ?: return@synchronized null
        if (blobFile(c, e.file).isFile) e else null
    }

    fun find(c: Context, id: String): Entry? = when {
        id.startsWith("dl:") -> listDownloaded(c).firstOrNull { it.id == id }
        id.startsWith("user:") -> listUser(c).firstOrNull { it.id == id }
        else -> null
    }

    // ------------------------------------------------------------------ انتخاب

    /** شناسهٔ فونت ایموجیِ انتخاب‌شده؛ اگر فایلش دیگر نیست، به فونت سیستم برمی‌گردد. */
    fun selectedId(c: Context): String {
        val saved = prefs(c).getString(K_SELECTED, SYSTEM_ID) ?: SYSTEM_ID
        if (saved == SYSTEM_ID) return SYSTEM_ID
        return if (find(c, saved) != null) saved else SYSTEM_ID
    }

    fun select(c: Context, id: String) {
        if (id != SYSTEM_ID && find(c, id) == null) return
        prefs(c).edit().putString(K_SELECTED, id).apply()
        version.incrementAndGet()
        // فونت‌های دانلودی بزرگ‌اند؛ آماده‌سازی (رمزگشایی) هرگز روی نخ اصلی انجام نمی‌شود
        if (id != SYSTEM_ID) warmAsync(c.applicationContext, id)
    }

    fun displayName(c: Context, id: String): String =
        if (id == SYSTEM_ID) AppLang.t("فونت ایموجی اندروید (پیش‌فرض گوشی)", "Android emoji font (phone default)")
        else find(c, id)?.family ?: id

    // ------------------------------------------------------------------ Typeface

    /** Typeface فونت ایموجی انتخاب‌شده (سیستم: [Typeface.DEFAULT] که ایموجی را از فونت ایموجی خود اندروید می‌گیرد). */
    fun typeface(c: Context): Typeface = typefaceFor(c, selectedId(c))

    private fun cachedFace(id: String, stamp: Long): Typeface? = synchronized(faceCache) {
        faceCache[id]?.let { if (it.first == stamp) it.second else null }
    }

    private val loadLocks = HashMap<String, Any>()
    private val warming = HashSet<String>()
    /** فونت‌هایی که بارگذاری‌شان شکست خورد (مثلاً کمبود حافظه)؛ تا تغییر فونت دوباره امتحان نمی‌شوند تا برنامه در حلقه نیفتد. */
    private val failedLoads = HashSet<String>()

    private fun lockFor(id: String): Any = synchronized(loadLocks) { loadLocks.getOrPut(id) { Any() } }

    private fun isMainThread(): Boolean = Looper.myLooper() == Looper.getMainLooper()

    /**
     * نسخهٔ رمزگشایی‌شدهٔ فونت دانلودی برای رسم (فقط در حافظهٔ خصوصی و بدون پشتیبان‌گیری).
     * فونت‌های ایموجی ده‌ها مگابایت‌اند؛ رمزگشایی در حافظهٔ RAM هر بار روی نخ اصلی باعث کرش (کمبود حافظه / ANR) می‌شد.
     * اکنون یک بار نوشته می‌شود و Typeface مستقیم از فایل (بدون بارکردن در RAM) ساخته می‌شود.
     */
    private fun runFile(c: Context, e: Entry): File =
        File(File(c.applicationContext.noBackupFilesDir, "emoji_run").apply { mkdirs() },
            FontMeta.sha256OfText("dabire-emoji-run:" + key(e.file) + ":" + e.installedAt).take(24) + ".ttf")

    private fun deleteRunFiles(c: Context, e: Entry) {
        try { runFile(c, e).delete() } catch (_: Exception) { }
    }

    /** Typeface فونت ایموجی انتخاب‌شده (سیستم: [Typeface.DEFAULT] که ایموجی را از فونت ایموجی خود اندروید می‌گیرد). */
    fun typefaceFor(c: Context, id: String): Typeface {
        if (id == SYSTEM_ID) return Typeface.DEFAULT
        val entry = find(c, id) ?: return Typeface.DEFAULT
        val stamp = entry.installedAt
        cachedFace(id, stamp)?.let { return it }
        return try {
            when (entry.source) {
                Source.USER -> {
                    val tf = Typeface.createFromFile(File(userDir(c), entry.file))
                    if (tf != null && tf !== Typeface.DEFAULT) synchronized(faceCache) { faceCache[id] = stamp to tf }
                    tf ?: Typeface.DEFAULT
                }
                Source.DOWNLOADED -> {
                    val rf = runFile(c, entry)
                    when {
                        // مسیر سریع: فایل آماده است؛ ساخت Typeface فقط نگاشت فایل است و روی هر نخی امن است
                        rf.isFile -> loadDownloaded(c, entry) ?: Typeface.DEFAULT
                        // نخ اصلی هرگز رمزگشایی نمی‌کند: فعلاً فونت سیستم، و در پس‌زمینه آماده می‌شود
                        isMainThread() -> { warmAsync(c.applicationContext, id); Typeface.DEFAULT }
                        else -> loadDownloaded(c, entry) ?: Typeface.DEFAULT
                    }
                }
                Source.SYSTEM -> Typeface.DEFAULT
            }
        } catch (t: Throwable) {
            Log.w(TAG, "typeface failed", t)
            Typeface.DEFAULT
        }
    }

    /** یک‌بار بارگذاری با قفل هر فونت: چند درخواست همزمان (نمونه‌ها، انتخاب‌گر…) یک بار رمزگشایی می‌کنند. */
    private fun loadDownloaded(c: Context, entry: Entry): Typeface? {
        val app = c.applicationContext
        val stamp = entry.installedAt
        synchronized(lockFor(entry.id)) {
            cachedFace(entry.id, stamp)?.let { return it }
            val failKey = entry.id + "@" + stamp
            if (synchronized(failedLoads) { failedLoads.contains(failKey) }) return null
            try {
                val rf = runFile(app, entry)
                if (!rf.isFile) {
                    val plain = readDownloadedBytes(app, entry.file) ?: return null
                    val tmp = File(rf.parentFile, rf.name + ".tmp")
                    tmp.writeBytes(plain)
                    if (!tmp.renameTo(rf)) {
                        tmp.copyTo(rf, overwrite = true)
                        tmp.delete()
                    }
                }
                val tf = Typeface.createFromFile(rf)
                if (tf == null || tf === Typeface.DEFAULT) {
                    rf.delete()
                    synchronized(failedLoads) { failedLoads.add(failKey) }
                    return null
                }
                synchronized(faceCache) { faceCache[entry.id] = stamp to tf }
                return tf
            } catch (t: Throwable) {
                // شامل OutOfMemoryError: برنامه نباید بسته شود؛ به فونت سیستم برمی‌گردیم
                Log.w(TAG, "emoji font load failed: ${entry.file}", t)
                try { runFile(app, entry).delete() } catch (_: Exception) { }
                synchronized(failedLoads) { failedLoads.add(failKey) }
                return null
            }
        }
    }

    /** آماده‌سازی فونت دانلودی در پس‌زمینه؛ پایان کار صفحه‌ها را وادار به رسم دوباره می‌کند. */
    private fun warmAsync(c: Context, id: String) {
        val app = c.applicationContext
        val entry = find(app, id) ?: return
        if (entry.source != Source.DOWNLOADED) return
        if (cachedFace(id, entry.installedAt) != null) return
        if (!synchronized(warming) { warming.add(id) }) return
        Thread {
            var ok = false
            try {
                ok = loadDownloaded(app, entry) != null
            } catch (_: Throwable) {
            } finally {
                synchronized(warming) { warming.remove(id) }
            }
            if (ok) {
                version.incrementAndGet()
                Handler(Looper.getMainLooper()).post {
                    try { EmojiText.rerenderAll() } catch (_: Throwable) { }
                }
            }
        }.also { it.name = "emoji-font-warm"; it.isDaemon = true }.start()
    }

    private fun readDownloadedBytes(c: Context, file: String): ByteArray? {
        val blob = synchronized(lock) {
            val e = loadIndex(c)[key(file)] ?: return null
            blobFile(c, e.file)
        }
        return try {
            FontCrypto.decrypt(c, blob.readBytes(), "emoji:" + key(file))
        } catch (_: Exception) {
            // فایل خراب یا کلید گم‌شده؛ همین فونت پاک می‌شود و برنامه به فونت سیستم برمی‌گردد
            deleteDownloaded(c, file)
            null
        }
    }

    // ------------------------------------------------------------------ اعتبارسنجی

    /** کدپوینت‌های نمونه‌ای که هر فونت ایموجی باید دست‌کم چندتایشان را داشته باشد. */
    private val SAMPLE = intArrayOf(
        0x1F600, 0x1F601, 0x1F602, 0x1F60D, 0x1F44D, 0x1F44B, 0x1F389, 0x1F525, 0x1F680, 0x1F34E,
        0x1F436, 0x1F431, 0x1F30D, 0x1F4A1, 0x1F4AF, 0x1F64F, 0x1F914, 0x1F970, 0x2764, 0x2705,
        0x2B50, 0x26BD, 0x1F1EE, 0x1F3E0
    )

    /** آیا این بایت‌ها واقعاً فونتِ دارای ایموجی‌اند؟ */
    fun looksLikeEmojiFont(bytes: ByteArray): Boolean {
        val cps = FontUnicodeReader.getSupportedCodePoints(bytes)
        if (cps.isEmpty()) return false
        return SAMPLE.count { cps.contains(it) } >= 8
    }

    private fun canLoad(c: Context, bytes: ByteArray): Boolean = SecureFontStore.canLoad(c, bytes)

    private fun gitBlobSha(bytes: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-1")
        md.update("blob ${bytes.size}\u0000".toByteArray(Charsets.UTF_8))
        md.update(bytes)
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    // ------------------------------------------------------------------ نصب / افزودن / حذف

    /** نصب رمزنگاری‌شدهٔ فونتی که از مخزن گرفته شده؛ در هر خطا نسخهٔ قبلی دست‌نخورده می‌ماند. */
    fun installDownloaded(c: Context, remote: RemoteEmojiFont, bytes: ByteArray, skipEmojiCheck: Boolean = false): InstallResult {
        val app = c.applicationContext
        if (!canLoad(app, bytes)) {
            return InstallResult.Fail(AppLang.t("اندروید نتوانست این فونت را باز کند", "Android couldn't open this font"))
        }
        if (!skipEmojiCheck && !looksLikeEmojiFont(bytes)) {
            return InstallResult.Fail(AppLang.t("این فایل فونت ایموجی نیست (ایموجی‌ای در آن پیدا نشد)", "This file isn't an emoji font (no emoji found in it)"))
        }
        val info = FontMeta.read(bytes, remote.file)
        return try {
            synchronized(lock) {
                val map = loadIndex(app)
                val blob = FontCrypto.encrypt(app, bytes, "emoji:" + key(remote.file))
                val target = blobFile(app, remote.file)
                val tmp = File(target.parentFile, target.name + ".tmp")
                tmp.writeBytes(blob)
                if (!tmp.renameTo(target)) {
                    tmp.copyTo(target, overwrite = true)
                    tmp.delete()
                }
                val entry = Entry(
                    id = "dl:" + key(remote.file), file = remote.file,
                    family = remote.family.ifBlank { info.family },
                    source = Source.DOWNLOADED, size = bytes.size.toLong(),
                    installedAt = System.currentTimeMillis(), revisionMilli = info.revisionMilli,
                    sha256 = FontMeta.sha256(bytes), gitSha = gitBlobSha(bytes)
                )
                map[key(remote.file)]?.let { deleteRunFiles(app, it) }
                // نسخهٔ آمادهٔ رسم همین‌جا نوشته می‌شود تا پس از انتخاب، رمزگشایی سنگین لازم نباشد
                try {
                    val rf = runFile(app, entry)
                    val rtmp = File(rf.parentFile, rf.name + ".tmp")
                    rtmp.writeBytes(bytes)
                    if (!rtmp.renameTo(rf)) {
                        rtmp.copyTo(rf, overwrite = true)
                        rtmp.delete()
                    }
                } catch (_: Throwable) {
                    // اشکالی نیست؛ هنگام نیاز در پس‌زمینه ساخته می‌شود
                }
                map[key(remote.file)] = entry
                saveIndex(app, map)
                synchronized(faceCache) { faceCache.remove(entry.id) }
                clearUpdateFlag(app, remote.file)
                version.incrementAndGet()
                InstallResult.Ok(entry)
            }
        } catch (e: OutOfMemoryError) {
            Log.w(TAG, "install failed: out of memory", e)
            InstallResult.Fail(AppLang.t("حافظهٔ گوشی برای نصب این فونت کافی نیست؛ برنامه‌های دیگر را ببندید و دوباره تلاش کنید.", "The phone doesn't have enough memory to install this font; close other apps and try again."))
        } catch (e: Exception) {
            Log.w(TAG, "install failed", e)
            InstallResult.Fail(AppLang.t("ذخیرهٔ رمزنگاری‌شدهٔ فونت ناموفق بود", "Saving the encrypted font failed"))
        }
    }

    /** افزودن فونت ایموجی از یک Uri (انتخاب‌گر فایل گوشی). */
    fun importUser(c: Context, uri: Uri): InstallResult {
        val name = FontManager.queryDisplayName(c, uri) ?: "emoji-font"
        return try {
            val stream = c.contentResolver.openInputStream(uri)
                ?: return InstallResult.Fail(AppLang.t("فایل باز نشد", "The file couldn't be opened"))
            stream.use { importUser(c, name, it) }
        } catch (_: Exception) {
            InstallResult.Fail(AppLang.t("خواندن فایل ممکن نشد", "Reading the file wasn't possible"))
        }
    }

    fun importUser(c: Context, file: File): InstallResult = try {
        file.inputStream().use { importUser(c, file.name, it) }
    } catch (_: Exception) {
        InstallResult.Fail(AppLang.t("خواندن فایل ممکن نشد", "Reading the file wasn't possible"))
    }

    fun importUser(c: Context, displayFileName: String, input: InputStream): InstallResult {
        val app = c.applicationContext
        val out = ByteArrayOutputStream()
        var total = 0L
        try {
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n
                if (total > MAX_FONT_BYTES) return InstallResult.Fail(AppLang.t("حجم فایل فونت بیش از حد مجاز است", "The font file is larger than allowed"))
                out.write(buf, 0, n)
            }
        } catch (_: Exception) {
            return InstallResult.Fail(AppLang.t("خواندن فایل ممکن نشد", "Reading the file wasn't possible"))
        }
        val bytes = out.toByteArray()
        if (!FontMeta.looksLikeFont(bytes)) {
            return InstallResult.Fail(AppLang.t("فقط فایل‌های TTF، OTF یا TTC پشتیبانی می‌شوند", "Only TTF, OTF or TTC files are supported"))
        }
        if (!canLoad(app, bytes)) {
            return InstallResult.Fail(AppLang.t("فایل فونت معتبر نیست یا اندروید نمی‌تواند آن را باز کند", "The font file isn't valid or Android can't open it"))
        }
        if (!looksLikeEmojiFont(bytes)) {
            return InstallResult.Fail(AppLang.t("این فونت ایموجی ندارد. فقط فونت‌های مخصوص ایموجی (مثل NotoColorEmoji یا Twemoji) پذیرفته می‌شوند.", "This font has no emoji. Only emoji-specific fonts (like NotoColorEmoji or Twemoji) are accepted."))
        }
        val ext = when (String(bytes, 0, 4, Charsets.ISO_8859_1)) { "OTTO" -> "otf"; "ttcf" -> "ttc"; else -> "ttf" }
        val base = displayFileName.substringBeforeLast('.', displayFileName)
            .replace(Regex("[^\\p{L}\\p{N}._ -]"), "_").replace(' ', '_')
            .trim('_', '.', ' ').take(60).ifBlank { "emoji" }
        val stem = if (base.startsWith("user_")) base else "user_$base"
        val dir = userDir(app)
        var candidate = File(dir, "$stem.$ext")
        var counter = 2
        while (candidate.exists() && candidate.length() != bytes.size.toLong()) {
            candidate = File(dir, "${stem}_$counter.$ext")
            counter++
        }
        return try {
            if (!candidate.exists()) {
                val tmp = File(dir, "import_${System.nanoTime()}.tmp")
                tmp.writeBytes(bytes)
                if (!tmp.renameTo(candidate)) {
                    tmp.copyTo(candidate, overwrite = true)
                    tmp.delete()
                }
            }
            val entry = listUser(app).first { it.file == candidate.name }
            version.incrementAndGet()
            InstallResult.Ok(entry)
        } catch (_: Exception) {
            candidate.delete()
            InstallResult.Fail(AppLang.t("افزودن فونت ناموفق بود", "Adding the font failed"))
        }
    }

    /** حذف فونت دانلودشده. اگر همان انتخاب بود، انتخاب به فونت سیستم برمی‌گردد. */
    fun deleteDownloaded(c: Context, file: String): Boolean {
        val app = c.applicationContext
        val removed = synchronized(lock) {
            val map = loadIndex(app)
            val e = map.remove(key(file)) ?: return@synchronized false
            blobFile(app, e.file).delete()
            deleteRunFiles(app, e)
            try { saveIndex(app, map) } catch (_: Exception) { }
            synchronized(faceCache) { faceCache.remove(e.id) }
            true
        }
        if (removed) {
            if (isIphoneFile(file)) prefs(app).edit().remove(KEY_IPHONE_TAG).remove(KEY_IPHONE_LATEST).apply()
            afterDelete(app, "dl:" + key(file))
        }
        return removed
    }

    fun deleteUser(c: Context, file: String): Boolean {
        val app = c.applicationContext
        val f = File(userDir(app), file)
        if (!f.isFile) return false
        val ok = f.delete()
        if (ok) {
            synchronized(faceCache) { faceCache.remove("user:$file") }
            afterDelete(app, "user:$file")
        }
        return ok
    }

    fun delete(c: Context, id: String): Boolean = when {
        id.startsWith("dl:") -> find(c, id)?.let { deleteDownloaded(c, it.file) } ?: false
        id.startsWith("user:") -> deleteUser(c, id.removePrefix("user:"))
        else -> false
    }

    private fun afterDelete(c: Context, id: String) {
        val p = prefs(c)
        if (p.getString(K_SELECTED, SYSTEM_ID) == id) p.edit().putString(K_SELECTED, SYSTEM_ID).apply()
        version.incrementAndGet()
    }

    // ------------------------------------------------------------------ مخزن (فقط خواندن)

    /** https://github.com/ssanssak-hub/Ancient-Iranian-script-download-/tree/main/imoji-fonts */
    const val BASE_URL = "https://raw.githubusercontent.com/ssanssak-hub/Ancient-Iranian-script-download-/main/imoji-fonts/"
    private const val API_URL = "https://api.github.com/repos/ssanssak-hub/Ancient-Iranian-script-download-/contents/imoji-fonts?ref=main"
    const val REPO_PAGE_URL = "https://github.com/ssanssak-hub/Ancient-Iranian-script-download-/tree/main/imoji-fonts"

    /**
     * فهرست فونت‌های ایموجی مخزن (روی نخ پس‌زمینه). ترتیب منبع‌ها:
     *  ۱) fonts-manifest.json داخل همان پوشه (اگر workflow ساخته باشد: نسخه و SHA-256 دارد)،
     *  ۲) فهرست خود گیت‌هاب (نام، اندازه و شناسهٔ git هر فایل؛ برای تشخیص نسخهٔ جدید کافی است)،
     *  ۳) fonts.json (فقط نام‌ها).
     */
    fun fetchCatalog(): List<RemoteEmojiFont> {
        var last: Exception? = null
        try {
            val text = String(httpGet(BASE_URL + "fonts-manifest.json" + bust(), 2L * 1024 * 1024, null, null), Charsets.UTF_8)
            FontRemote.parseManifest(text)?.takeIf { it.isNotEmpty() }?.let { list ->
                return list.map { RemoteEmojiFont(it.file, it.family, it.size, it.sha256, "", it.revisionMilli) }
            }
        } catch (e: Exception) {
            last = e
        }
        try {
            val text = String(httpGet(API_URL, 2L * 1024 * 1024, null, "application/vnd.github+json"), Charsets.UTF_8)
            val arr = JSONArray(text)
            val out = ArrayList<RemoteEmojiFont>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (o.optString("type") != "file") continue
                val name = o.optString("name")
                if (!FontRemote.isSafeFontName(name)) continue
                out.add(RemoteEmojiFont(name, name.substringBeforeLast('.'), o.optLong("size", -1L), "", o.optString("sha", "").lowercase(Locale.ROOT), 0L))
            }
            return out
        } catch (e: Exception) {
            last = e
        }
        try {
            val arr = JSONArray(String(httpGet(BASE_URL + "fonts.json" + bust(), 2L * 1024 * 1024, null, null), Charsets.UTF_8))
            val out = ArrayList<RemoteEmojiFont>()
            for (i in 0 until arr.length()) {
                val name = arr.optString(i, "")
                if (FontRemote.isSafeFontName(name)) out.add(RemoteEmojiFont(name, name.substringBeforeLast('.'), -1L, "", "", 0L))
            }
            return out
        } catch (e: Exception) {
            last = e
        }
        throw FetchException(AppLang.t("اتصال به مخزن فونت‌های ایموجی برقرار نشد. اینترنت خود را بررسی کنید.", "Couldn't connect to the emoji fonts repository. Check your internet."), last)
    }

    /** فایل را می‌گیرد و پیش از بازگرداندن، شکل فونت و چک‌سام (SHA-256 یا شناسهٔ git) را با فهرست تطبیق می‌دهد. */
    fun download(font: RemoteEmojiFont, onProgress: (Long, Long) -> Unit): ByteArray {
        val bytes = httpGet(BASE_URL + encodeName(font.file) + bust(), MAX_FONT_BYTES, { d, t ->
            onProgress(d, if (t > 0L) t else font.size)
        }, null)
        if (!FontMeta.looksLikeFont(bytes)) {
            throw FetchException(AppLang.t("فایل دریافتی فونت معتبر نیست", "The received font file isn't valid"))
        }
        val mismatch = when {
            font.sha256.isNotEmpty() -> !FontMeta.sha256(bytes).equals(font.sha256, ignoreCase = true)
            font.gitSha.isNotEmpty() -> !gitBlobSha(bytes).equals(font.gitSha, ignoreCase = true)
            else -> false
        }
        if (mismatch) {
            throw FetchException(AppLang.t("چک‌سام فایل با فهرست مخزن نمی‌خواند؛ شاید مخزن همین حالا در حال به‌روزرسانی است. کمی بعد دوباره تلاش کنید.", "The file checksum doesn't match the repository list; the repository may be updating right now. Try again a little later."))
        }
        return bytes
    }

    fun downloadAndInstall(c: Context, remote: RemoteEmojiFont, onProgress: (Long, Long) -> Unit): InstallResult {
        val bytes = try {
            download(remote, onProgress)
        } catch (e: Exception) {
            return InstallResult.Fail(e.message ?: AppLang.t("دانلود ناموفق بود", "The download failed"))
        }
        return installDownloaded(c, remote, bytes)
    }

    private fun bust(): String = "?t=" + (System.currentTimeMillis() / 60000L)

    private fun encodeName(name: String): String = URLEncoder.encode(name, "UTF-8").replace("+", "%20")

    private fun httpGet(url: String, maxBytes: Long, onProgress: ((Long, Long) -> Unit)?, accept: String?): ByteArray {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "GET"
            conn.connectTimeout = 15000
            conn.readTimeout = 30000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", "DabireIrani-App")
            conn.setRequestProperty("Cache-Control", "no-cache")
            if (accept != null) conn.setRequestProperty("Accept", accept)
            val code = conn.responseCode
            if (code != 200) throw FetchException(AppLang.t("پاسخ سرور: $code", "Server response: $code"))
            val total = conn.contentLengthLong
            if (total > maxBytes) throw FetchException(AppLang.t("حجم فایل بیش از حد مجاز است", "The file is larger than allowed"))
            val out = ByteArrayOutputStream(if (total in 1L..maxBytes) total.toInt() else 64 * 1024)
            conn.inputStream.use { input ->
                val buf = ByteArray(32 * 1024)
                var done = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    done += n
                    if (done > maxBytes) throw FetchException(AppLang.t("حجم فایل بیش از حد مجاز است", "The file is larger than allowed"))
                    out.write(buf, 0, n)
                    onProgress?.invoke(done, total)
                }
            }
            return out.toByteArray()
        } finally {
            conn.disconnect()
        }
    }


    // ------------------------------------------------------------------ فونت ایموجی آیفون (دانلود با آدرس مستقیم)

    /**
     * «فونت ایموجی آیفون» با آدرس مستقیم از بخش Releases مخزن دانلود می‌شود (نه از پوشهٔ imoji-fonts).
     * مثل بقیهٔ فونت‌های دانلودی رمزنگاری‌شده نصب می‌شود و در همین فهرست (انتخاب / حذف) می‌آید.
     * تا وقتی نصب است دوباره دانلود نمی‌شود؛ فقط پس از حذف می‌توان دوباره دانلودش کرد.
     */
    const val IPHONE_URL = "https://github.com/Keinta15/Magisk-iOS-Emoji/releases/download/v26.4/Magisk_iOS_Emoji_26.4.zip"
    /** برچسب نسخهٔ همان آدرس ثابت بالا؛ وقتی بررسی Releases ممکن نباشد برای نصب همین نسخه ثبت می‌شود. */
    const val IPHONE_DEFAULT_TAG = "v26.4"
    /** Releases مخزن؛ برای پیدا کردن نسخهٔ تازه (اگر صاحب اثر به‌روزرسانی کند و لینک بالا از کار بیفتد). */
    private const val IPHONE_LATEST_API = "https://api.github.com/repos/Keinta15/Magisk-iOS-Emoji/releases/latest"
    private const val IPHONE_LIST_API = "https://api.github.com/repos/Keinta15/Magisk-iOS-Emoji/releases?per_page=5"
    const val IPHONE_RELEASES_PAGE = "https://github.com/Keinta15/Magisk-iOS-Emoji/releases"
    /** نام فایل ثابت برای ورودی نصب‌شده (کلید فهرست)؛ برای سازگاری با نصب‌های قبلی تغییر نکرده است. */
    const val IPHONE_FILE = "Emoji-lO.17.4.ttf"
    private const val KEY_IPHONE_TAG = "iphone_installed_tag"
    private const val KEY_IPHONE_LATEST = "iphone_latest_tag"
    private const val KEY_IPHONE_CHECKED = "iphone_checked_at"
    private const val IPHONE_CHECK_EVERY_MS = 6L * 60L * 60L * 1000L
    private const val IPHONE_MAX_BYTES = 100L * 1024L * 1024L

    private val iphoneBusy = AtomicBoolean(false)
    @Volatile private var iphoneCancel = false
    @Volatile private var iphoneDone = 0L
    @Volatile private var iphoneTotal = 0L

    fun isIphoneFile(file: String): Boolean = key(file) == key(IPHONE_FILE)

    /** ورودی نصب‌شدهٔ فونت آیفون، یا null اگر نصب نیست. */
    fun iphoneInstalled(c: Context): Entry? = downloadedEntry(c, IPHONE_FILE)

    fun isIphoneDownloading(): Boolean = iphoneBusy.get()

    /** پیشرفت دانلود جاری: (دریافت‌شده، کل) به بایت؛ کل ۰ = هنوز نامعلوم. */
    fun iphoneProgress(): Pair<Long, Long> = iphoneDone to iphoneTotal

    /** دانلود در حال انجام را لغو می‌کند (در اولین تکهٔ بعدی قطع می‌شود و چیزی نصب نمی‌شود). */
    fun cancelIphoneDownload() { iphoneCancel = true }

    /** آیا اینترنت فعلی حجمی/سیمکارتی است؟ (برای هشدار پیش از دانلود فایل بزرگ) */
    fun onMeteredNetwork(c: Context): Boolean = isMetered(c)

    /** نسخهٔ منتشرشده در Releases: برچسب (مثل v26.4)، نشانی دانلود فایل ZIP و حجم آن. */
    class IphoneRelease(val tag: String, val url: String, val size: Long)

    /** نتیجهٔ بررسی به‌روزرسانی؛ [available] یعنی نسخهٔ نصب‌شده با آخرین Release فرق دارد. */
    class IphoneUpdate(val available: Boolean, val latest: IphoneRelease, val installedTag: String)

    private fun httpJson(url: String): String? {
        val conn = URL(url).openConnection() as HttpURLConnection
        return try {
            conn.requestMethod = "GET"
            conn.connectTimeout = 15000
            conn.readTimeout = 20000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", "DabireIrani-App")
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            if (conn.responseCode != 200) null else conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        } finally {
            conn.disconnect()
        }
    }

    private fun parseRelease(o: JSONObject): IphoneRelease? {
        if (o.optBoolean("draft", false)) return null
        val tag = o.optString("tag_name", "").trim()
        val assets = o.optJSONArray("assets") ?: return null
        var best: JSONObject? = null
        for (i in 0 until assets.length()) {
            val a = assets.optJSONObject(i) ?: continue
            val name = a.optString("name", "")
            if (!name.endsWith(".zip", true)) continue
            // فایل اصلی ایموجی آیفون (Magisk_iOS_Emoji_*.zip) بر بقیهٔ ZIPها ترجیح دارد
            if (best == null || (name.contains("emoji", true) && !best.optString("name", "").contains("emoji", true))) best = a
        }
        val a = best ?: return null
        val url = a.optString("browser_download_url", "")
        if (tag.isEmpty() || url.isEmpty()) return null
        return IphoneRelease(tag, url, a.optLong("size", 0L))
    }

    /**
     * آخرین Release مخزن را می‌خواند (روی نخ پس‌زمینه صدا بزنید). null = اینترنت/گیت‌هاب در دسترس نبود
     * یا Release قابل‌استفاده‌ای پیدا نشد؛ در این حالت از آدرس ثابت [IPHONE_URL] استفاده می‌شود.
     */
    fun fetchIphoneLatest(): IphoneRelease? {
        try {
            httpJson(IPHONE_LATEST_API)?.let { body ->
                parseRelease(JSONObject(body))?.let { return it }
            }
        } catch (e: Exception) {
            Log.w(TAG, "iphone latest release failed", e)
        }
        return try {
            val arr = JSONArray(httpJson(IPHONE_LIST_API) ?: return null)
            var found: IphoneRelease? = null
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (o.optBoolean("prerelease", false)) continue
                found = parseRelease(o)
                if (found != null) break
            }
            found
        } catch (e: Exception) {
            Log.w(TAG, "iphone release list failed", e)
            null
        }
    }

    /** برچسب نسخهٔ نصب‌شده؛ خالی = نامعلوم (مثلاً نصب از آدرس قدیمی). */
    fun iphoneInstalledTag(c: Context): String = prefs(c).getString(KEY_IPHONE_TAG, "") ?: ""

    /**
     * بررسی به‌روزرسانی (روی نخ پس‌زمینه). null = بررسی ممکن نشد.
     * نتیجه ثبت می‌شود تا کارت فونت بدون اینترنت هم بتواند «نسخهٔ جدید دارد» را نشان دهد.
     */
    fun checkIphoneUpdate(c: Context): IphoneUpdate? {
        val app = c.applicationContext
        val latest = fetchIphoneLatest() ?: return null
        prefs(app).edit().putString(KEY_IPHONE_LATEST, latest.tag).putLong(KEY_IPHONE_CHECKED, System.currentTimeMillis()).apply()
        val installed = iphoneInstalledTag(app)
        val avail = iphoneInstalled(app) != null && !latest.tag.equals(installed, ignoreCase = true)
        return IphoneUpdate(avail, latest, installed)
    }

    /** از آخرین بررسیِ موفق: آیا فونت نصب‌شده نسخهٔ جدیدتری در Releases دارد؟ (بدون اینترنت) */
    fun iphoneUpdateKnown(c: Context): Boolean {
        if (iphoneInstalled(c) == null) return false
        val latest = prefs(c).getString(KEY_IPHONE_LATEST, "") ?: ""
        return latest.isNotEmpty() && !latest.equals(iphoneInstalledTag(c), ignoreCase = true)
    }

    /** آیا وقت بررسی خودکار است؟ (حداکثر هر ۶ ساعت یک بار) */
    fun shouldAutoCheckIphone(c: Context): Boolean =
        iphoneInstalled(c) != null &&
            System.currentTimeMillis() - prefs(c).getLong(KEY_IPHONE_CHECKED, 0L) > IPHONE_CHECK_EVERY_MS

    private fun isZip(b: ByteArray): Boolean =
        b.size > 4 && b[0] == 'P'.code.toByte() && b[1] == 'K'.code.toByte()

    /**
     * فایل فونت ایموجی را از داخل ZIP ماژول بیرون می‌کشد: از میان همهٔ .ttf/.otf ها آن که نامش «emoji» دارد
     * و بزرگ‌تر است (فونت ایموجی رنگی از بقیه خیلی پرحجم‌تر است).
     */
    private fun extractFontFromZip(zip: ByteArray, maxBytes: Long): ByteArray? {
        var best: ByteArray? = null
        var bestScore = -1
        java.util.zip.ZipInputStream(zip.inputStream()).use { zin ->
            while (true) {
                val e = zin.nextEntry ?: break
                val name = e.name.lowercase(Locale.ROOT)
                if (e.isDirectory || !(name.endsWith(".ttf") || name.endsWith(".otf"))) continue
                val out = ByteArrayOutputStream(1024 * 1024)
                val buf = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val n = zin.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > maxBytes) throw FetchException(AppLang.t("حجم فایل بیش از حد مجاز است", "The file is larger than allowed"))
                    out.write(buf, 0, n)
                }
                val data = out.toByteArray()
                if (!FontMeta.looksLikeFont(data)) continue
                val score = (if (name.contains("emoji")) 1 else 0)
                val cur = best
                if (cur == null || score > bestScore || (score == bestScore && data.size > cur.size)) {
                    best = data
                    bestScore = score
                }
            }
        }
        return best
    }

    /**
     * دانلود و نصب فونت ایموجی آیفون (روی نخ پس‌زمینه صدا بزنید). اگر از قبل نصب باشد رد می‌شود،
     * مگر [replace] = true (به‌روزرسانی: نسخهٔ جدید ابتدا کامل دانلود می‌شود و بعد جای قبلی می‌نشیند).
     * ابتدا آخرین Release خوانده می‌شود؛ اگر ممکن نبود یا آن لینک جواب نداد، آدرس ثابت [IPHONE_URL] امتحان می‌شود.
     */
    fun downloadIphone(c: Context, replace: Boolean = false, onProgress: (Long, Long) -> Unit): InstallResult {
        val app = c.applicationContext
        if (!replace && iphoneInstalled(app) != null) {
            return InstallResult.Fail(AppLang.t(
                "فونت ایموجی آیفون قبلاً دانلود شده است. برای دانلود دوباره، ابتدا آن را حذف کنید.",
                "The iPhone emoji font is already downloaded. To download it again, delete it first."
            ))
        }
        if (!iphoneBusy.compareAndSet(false, true)) {
            return InstallResult.Fail(AppLang.t("دانلود فونت ایموجی آیفون در حال انجام است.", "The iPhone emoji font is already downloading."))
        }
        iphoneCancel = false
        iphoneDone = 0L
        iphoneTotal = 0L
        try {
            val latest = try { fetchIphoneLatest() } catch (_: Exception) { null }
            // اول لینک آخرین Release (اگر لینک ثابت خراب شده باشد)، بعد لینک ثابت
            val candidates = ArrayList<Pair<String, String>>()
            if (latest != null) candidates.add(latest.url to latest.tag)
            if (candidates.none { it.first == IPHONE_URL }) candidates.add(IPHONE_URL to IPHONE_DEFAULT_TAG)

            var raw: ByteArray? = null
            var tag = IPHONE_DEFAULT_TAG
            var lastError: String? = null
            for ((url, t) in candidates) {
                if (iphoneCancel) break
                try {
                    raw = downloadDirect(app, url, IPHONE_MAX_BYTES, { d, tot ->
                        iphoneDone = d; iphoneTotal = tot
                        onProgress(d, tot)
                    }, validateFont = false) { iphoneCancel }
                    tag = t
                    break
                } catch (e: OutOfMemoryError) {
                    return InstallResult.Fail(AppLang.t("حافظهٔ گوشی برای دانلود این فونت کافی نیست؛ برنامه‌های دیگر را ببندید و دوباره تلاش کنید.", "The phone doesn't have enough memory to download this font; close other apps and try again."))
                } catch (e: Exception) {
                    lastError = e.message
                    if (iphoneCancel) break
                }
            }
            val data = raw ?: return InstallResult.Fail(
                lastError ?: AppLang.t("دانلود ناموفق بود", "The download failed")
            )
            val bytes: ByteArray = try {
                if (isZip(data)) {
                    extractFontFromZip(data, IPHONE_MAX_BYTES)
                        ?: return InstallResult.Fail(AppLang.t("داخل فایل دریافتی فونت ایموجی پیدا نشد", "No emoji font was found inside the downloaded file"))
                } else data
            } catch (e: OutOfMemoryError) {
                return InstallResult.Fail(AppLang.t("حافظهٔ گوشی برای باز کردن این فونت کافی نیست؛ برنامه‌های دیگر را ببندید و دوباره تلاش کنید.", "The phone doesn't have enough memory to unpack this font; close other apps and try again."))
            } catch (e: Exception) {
                return InstallResult.Fail(e.message ?: AppLang.t("باز کردن فایل ZIP ناموفق بود", "Unpacking the ZIP file failed"))
            }
            if (!FontMeta.looksLikeFont(bytes)) {
                return InstallResult.Fail(AppLang.t("فایل دریافتی فونت معتبر نیست", "The received font file isn't valid"))
            }
            val remote = RemoteEmojiFont(IPHONE_FILE, AppLang.t("فونت ایموجی آیفون", "iPhone emoji font"), bytes.size.toLong(), "", "", 0L)
            // فایل از Releases است؛ اگر جدول cmap آن را نخواند هم نباید رد شود. بررسی «باز شدن در اندروید» می‌ماند.
            val res = installDownloaded(app, remote, bytes, skipEmojiCheck = true)
            if (res is InstallResult.Ok) {
                prefs(app).edit().putString(KEY_IPHONE_TAG, tag).putString(KEY_IPHONE_LATEST, latest?.tag ?: tag).apply()
            }
            return res
        } finally {
            iphoneBusy.set(false)
        }
    }

    /**
     * دانلود مستقیم یک فایل فونت در یک آرایهٔ از پیش‌اندازه‌شده (بدون کپی اضافه)، با بررسی جای خالی و حافظه،
     * پیگیری ریدایرکت (گیت‌هاب Releases به سرور دیگری هدایت می‌کند) و امکان لغو.
     */
    private fun downloadDirect(
        c: Context, url: String, maxBytes: Long,
        onProgress: (Long, Long) -> Unit, validateFont: Boolean = true, cancelled: () -> Boolean
    ): ByteArray {
        val cancelMsg = AppLang.t("دانلود لغو شد", "The download was cancelled")
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "GET"
            conn.connectTimeout = 20000
            conn.readTimeout = 30000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", "DabireIrani-App")
            conn.setRequestProperty("Accept", "application/octet-stream")
            val code = conn.responseCode
            if (code != 200) throw FetchException(AppLang.t("پاسخ سرور: $code", "Server response: $code"))
            val total = conn.contentLengthLong
            if (total > maxBytes) throw FetchException(AppLang.t("حجم فایل بیش از حد مجاز است", "The file is larger than allowed"))
            if (total > 0L) {
                val free = c.applicationContext.noBackupFilesDir.usableSpace
                if (free < total * 2L + 16L * 1024L * 1024L) {
                    throw FetchException(AppLang.t(
                        "جای خالی حافظه برای این فونت کافی نیست؛ کمی فضا آزاد کنید و دوباره تلاش کنید.",
                        "There isn't enough free storage for this font; free some space and try again."
                    ))
                }
                if (total * 3L + 24L * 1024L * 1024L > Runtime.getRuntime().maxMemory()) {
                    throw FetchException(AppLang.t(
                        "حافظهٔ (RAM) در دسترس برنامه برای رمزنگاری این فونت کافی نیست.",
                        "The memory available to the app isn't enough to encrypt this font."
                    ))
                }
            }
            val data: ByteArray = conn.inputStream.use { input ->
                if (total > 0L) {
                    val buf = ByteArray(total.toInt())
                    var done = 0
                    while (done < buf.size) {
                        if (cancelled()) throw FetchException(cancelMsg)
                        val n = input.read(buf, done, minOf(64 * 1024, buf.size - done))
                        if (n < 0) break
                        done += n
                        onProgress(done.toLong(), total)
                    }
                    if (done != buf.size) throw FetchException(AppLang.t("دانلود ناقص ماند؛ دوباره تلاش کنید.", "The download was incomplete; try again."))
                    buf
                } else {
                    // اندازه از سرور معلوم نشد؛ تکه‌تکه می‌خوانیم تا سقف مجاز
                    val out = ByteArrayOutputStream(1024 * 1024)
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        if (cancelled()) throw FetchException(cancelMsg)
                        val n = input.read(buf)
                        if (n < 0) break
                        done += n
                        if (done > maxBytes) throw FetchException(AppLang.t("حجم فایل بیش از حد مجاز است", "The file is larger than allowed"))
                        out.write(buf, 0, n)
                        onProgress(done, 0L)
                    }
                    out.toByteArray()
                }
            }
            if (validateFont && !FontMeta.looksLikeFont(data)) {
                throw FetchException(AppLang.t("فایل دریافتی فونت معتبر نیست", "The received font file isn't valid"))
            }
            return data
        } finally {
            conn.disconnect()
        }
    }

    // ------------------------------------------------------------------ نسخهٔ جدید

    fun statusOf(local: Entry?, remote: RemoteEmojiFont): Status {
        if (local == null) return Status.NOT_INSTALLED
        if (remote.sha256.isNotEmpty()) {
            if (remote.sha256.equals(local.sha256, ignoreCase = true)) return Status.UP_TO_DATE
            if (remote.revisionMilli > 0L && local.revisionMilli > remote.revisionMilli) return Status.UP_TO_DATE
            return Status.UPDATE_AVAILABLE
        }
        if (remote.gitSha.isNotEmpty()) {
            return if (remote.gitSha.equals(local.gitSha, ignoreCase = true)) Status.UP_TO_DATE else Status.UPDATE_AVAILABLE
        }
        return Status.UP_TO_DATE // فهرست قدیمی (فقط نام)؛ چیزی برای مقایسه نیست
    }

    /** فهرست مخزن را می‌گیرد و فونت‌های نصب‌شده‌ای را که نسخهٔ جدید دارند مشخص می‌کند. */
    fun check(c: Context): CheckReport {
        val app = c.applicationContext
        val catalog = fetchCatalog()
        prefs(app).edit().putString(K_CATALOG, catalogJson(catalog)).putLong(K_LAST_CHECK, System.currentTimeMillis()).apply()
        val updates = catalog.filter { statusOf(downloadedEntry(app, it.file), it) == Status.UPDATE_AVAILABLE }
        prefs(app).edit().putStringSet(K_UPDATE_SET, updates.map { key(it.file) }.toSet()).apply()
        return CheckReport(catalog, updates)
    }

    private fun catalogJson(list: List<RemoteEmojiFont>): String {
        val arr = JSONArray()
        for (f in list) {
            arr.put(JSONObject().put("file", f.file).put("family", f.family).put("size", f.size)
                .put("sha256", f.sha256).put("git", f.gitSha).put("rev", f.revisionMilli))
        }
        return JSONObject().put("fonts", arr).toString()
    }

    /** آخرین فهرست دریافت‌شده (نمایش آفلاین). */
    fun cachedCatalog(c: Context): List<RemoteEmojiFont> = try {
        val arr = JSONObject(prefs(c).getString(K_CATALOG, null) ?: return emptyList()).getJSONArray("fonts")
        (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            RemoteEmojiFont(o.getString("file"), o.optString("family"), o.optLong("size", -1L),
                o.optString("sha256"), o.optString("git"), o.optLong("rev", 0L))
        }
    } catch (_: Exception) {
        emptyList()
    }

    fun lastCheckAt(c: Context): Long = prefs(c).getLong(K_LAST_CHECK, 0L)

    fun hasUpdate(c: Context, file: String): Boolean =
        (prefs(c).getStringSet(K_UPDATE_SET, emptySet()) ?: emptySet()).contains(key(file))

    private fun clearUpdateFlag(c: Context, file: String) {
        val set = HashSet(prefs(c).getStringSet(K_UPDATE_SET, emptySet()) ?: emptySet())
        set.remove(key(file))
        prefs(c).edit().putStringSet(K_UPDATE_SET, set).remove(K_NOTIFIED_PREFIX + key(file)).apply()
    }

    // ------------------------------------------------------------------ تنظیمات اعلان / دانلود خودکار

    fun isNotify(c: Context): Boolean = prefs(c).getBoolean(K_NOTIFY, false)
    fun isAuto(c: Context): Boolean = prefs(c).getBoolean(K_AUTO, false)
    fun isWifiOnly(c: Context): Boolean = prefs(c).getBoolean(K_WIFI_ONLY, true)

    fun setNotify(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean(K_NOTIFY, on).apply()
        FontUpdateScheduler.onSettingsChanged(c)
    }

    fun setAuto(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean(K_AUTO, on).apply()
        FontUpdateScheduler.onSettingsChanged(c)
    }

    fun setWifiOnly(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean(K_WIFI_ONLY, on).apply()
    }

    /** کار پس‌زمینه فقط وقتی لازم است که اعلان یا دانلود خودکار روشن باشد و فونت ایموجی دانلودشده‌ای داشته باشیم. */
    fun anyBackgroundEnabled(c: Context): Boolean =
        (isNotify(c) || isAuto(c)) && listDownloaded(c).isNotEmpty()

    private fun isMetered(c: Context): Boolean = try {
        (c.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).isActiveNetworkMetered
    } catch (_: Exception) {
        true
    }

    /** یک دور بررسی در پس‌زمینه (از [FontUpdateManager.runBackgroundCheck] صدا زده می‌شود). */
    fun runBackgroundCheck(context: Context) {
        val app = context.applicationContext
        if (!anyBackgroundEnabled(app)) return
        val report = try { check(app) } catch (e: Exception) {
            Log.w(TAG, "background check failed: ${e.message}")
            return
        }
        if (report.updates.isEmpty()) {
            cancelNotification(app)
            return
        }
        val canDownload = !isWifiOnly(app) || !isMetered(app)
        val done = ArrayList<String>()
        val toNotify = ArrayList<RemoteEmojiFont>()
        for (r in report.updates) {
            if (isAuto(app) && canDownload) {
                if (downloadAndInstall(app, r) { _, _ -> } is InstallResult.Ok) {
                    done.add(r.family)
                    continue
                }
            }
            val stamp = r.sha256.ifEmpty { r.gitSha }
            if (isNotify(app) && prefs(app).getString(K_NOTIFIED_PREFIX + key(r.file), null) != stamp) toNotify.add(r)
        }
        if (done.isNotEmpty()) postNotification(app, AppLang.t("فونت ایموجی به‌روزرسانی شد", "Emoji font updated"), done.joinToString("، "), ID_APPLIED)
        if (toNotify.isNotEmpty() &&
            postNotification(app, AppLang.t("نسخهٔ جدید فونت ایموجی منتشر شد", "A new emoji font version was released"),
                toNotify.joinToString("، ") { it.family }, ID_AVAILABLE)
        ) {
            for (r in toNotify) prefs(app).edit().putString(K_NOTIFIED_PREFIX + key(r.file), r.sha256.ifEmpty { r.gitSha }).apply()
        }
    }

    private const val CH = "emoji_font_updates"
    private const val ID_AVAILABLE = 7321
    private const val ID_APPLIED = 7322

    private fun postNotification(c: Context, title: String, text: String, id: Int): Boolean {
        val mgr = NotificationManagerCompat.from(c)
        if (!mgr.areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            c.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CH, AppLang.t("فونت‌های ایموجی", "Emoji fonts"), NotificationManager.IMPORTANCE_LOW)
            )
        }
        val pi = PendingIntent.getActivity(
            c, id, Intent(c, EmojiFontActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(c, CH)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pi).setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_LOW).build()
        return try { mgr.notify(id, n); true } catch (_: SecurityException) { false }
    }

    private fun cancelNotification(c: Context) {
        try { NotificationManagerCompat.from(c).cancel(ID_AVAILABLE) } catch (_: Exception) { }
    }

    // ------------------------------------------------------------------ اخیرها و رنگ پوست

    fun recents(c: Context): List<String> = try {
        val arr = JSONArray(prefs(c).getString(K_RECENTS, "[]"))
        (0 until arr.length()).map { arr.getString(it) }
    } catch (_: Exception) {
        emptyList()
    }

    fun addRecent(c: Context, emoji: String) {
        val list = recents(c).toMutableList()
        list.remove(emoji)
        list.add(0, emoji)
        while (list.size > MAX_RECENTS) list.removeAt(list.size - 1)
        prefs(c).edit().putString(K_RECENTS, JSONArray(list).toString()).apply()
    }

    fun clearRecents(c: Context) {
        prefs(c).edit().remove(K_RECENTS).apply()
    }

    fun skinTone(c: Context): Int = prefs(c).getInt(K_TONE, 0).coerceIn(0, 5)

    fun setSkinTone(c: Context, tone: Int) {
        prefs(c).edit().putInt(K_TONE, tone.coerceIn(0, 5)).apply()
    }
}
