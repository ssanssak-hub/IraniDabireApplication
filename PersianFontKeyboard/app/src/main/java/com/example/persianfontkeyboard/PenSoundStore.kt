package com.example.persianfontkeyboard

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.arthenica.ffmpegkit.FFmpegKit
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import java.util.concurrent.CopyOnWriteArrayList

/**
 * صدای قلم‌ها (وویس کاربر برای هر قلم).
 *
 * هر قلم می‌تواند یک صدا داشته باشد؛ صدا با شناسهٔ قلم ([DesignPen.id]) ذخیره می‌شود، نه با فهرست ثابتی از قلم‌ها.
 * به همین دلیل هر قلمی که بعداً به کاتالوگ [FreeDesignPens] اضافه شود، خودکار در پنجرهٔ صدا دیده می‌شود
 * و اگر «صدای پیش‌فرض همهٔ قلم‌ها» تنظیم شده باشد همان را می‌گیرد.
 */
enum class PenSoundMode {
    /** تا وقتی قلم روی بوم است تکرار می‌شود و با برداشتن قلم محو می‌شود. */
    LOOP,

    /** با شروع هر ضربه یک بار کامل پخش می‌شود (حتی اگر ضربه کوتاه باشد). */
    ONCE,

    /** با شروع ضربه پخش می‌شود و با پایان ضربه (با محوشدن) قطع می‌شود. */
    CUT,

    /**
     * صدای زمینه: تا وقتی چیزی با این قلم روی بوم یا در متن هست (کاملاً پاک نشده) پیوسته تکرار می‌شود
     * و با پاک‌شدن همهٔ آن‌ها، قطع‌کردنِ کاربر یا حذف صدا قطع می‌شود.
     */
    AMBIENT;

    companion object {
        fun from(i: Int): PenSoundMode = values().getOrElse(i) { LOOP }
    }
}

data class PenSound(
    val penId: String,
    /** نام فایل داخل پوشهٔ pen_sounds. */
    val file: String,
    val label: String,
    val durationMs: Long,
    val volume: Float = 1f,
    val mode: PenSoundMode = PenSoundMode.LOOP,
    val fadeOutMs: Int = 180,
    /** سرعت پخش (۰٫۵ تا ۲). */
    val rate: Float = 1f,
    /** true = بلندی صدا با سرعت کشیدن قلم تغییر می‌کند (فقط هنگام کشیدن روی بوم). */
    val speedReactive: Boolean = false,
    val enabled: Boolean = true,
    /** true = بلندی صدا با فشار قلم روی صفحه تغییر می‌کند (فقط هنگام کشیدن روی بوم). */
    val pressureReactive: Boolean = false,
    /** نام فایل اصلیِ صدا پیش از برش/افکت (برای «بازگردانی اصل»)؛ null = ویرایش نشده. */
    val orig: String? = null,
    /** مدت ثابت پخش برحسب ثانیه در هر بار فعال‌شدن (۰ = خودکار). اگر صدا کوتاه‌تر باشد تکرار می‌شود. */
    val playSeconds: Float = 0f,
    /** تعداد دفعات پخش در هر بار فعال‌شدن (۰ = خودکار). */
    val repeatCount: Int = 0,
    /** افکت‌های اعمال‌شده روی فایل اصلی (نام‌ها با کاما). */
    val fx: String = "",
    /** بازهٔ برش نسبت به فایل اصلی؛ ۰ و ۰ = بدون برش. */
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = 0L
) {
    /** true = طول پخش را خود کاربر تعیین کرده (ثانیه یا تعداد) و با برداشتن قلم قطع نمی‌شود. */
    val fixedLength: Boolean get() = mode != PenSoundMode.AMBIENT && (repeatCount > 0 || playSeconds > 0f)

    fun toJson(): JSONObject = JSONObject()
        .put("pen", penId).put("file", file).put("label", label).put("dur", durationMs)
        .put("vol", volume.toDouble()).put("mode", mode.ordinal).put("fade", fadeOutMs)
        .put("rate", rate.toDouble()).put("spd", speedReactive).put("on", enabled)
        .put("prs", pressureReactive).put("sec", playSeconds.toDouble()).put("rep", repeatCount)
        .put("fx", fx).put("ts", trimStartMs).put("te", trimEndMs)
        .apply { if (orig != null) put("orig", orig) }

    companion object {
        fun fromJson(o: JSONObject): PenSound? {
            val pen = o.optString("pen", "")
            val file = o.optString("file", "")
            if (pen.isEmpty() || file.isEmpty()) return null
            return PenSound(
                penId = pen, file = file, label = o.optString("label", file),
                durationMs = o.optLong("dur", 0L),
                volume = o.optDouble("vol", 1.0).toFloat().coerceIn(0f, 1f),
                mode = PenSoundMode.from(o.optInt("mode", 0)),
                fadeOutMs = o.optInt("fade", 180).coerceIn(0, 2000),
                rate = o.optDouble("rate", 1.0).toFloat().coerceIn(0.5f, 2f),
                speedReactive = o.optBoolean("spd", false),
                enabled = o.optBoolean("on", true),
                pressureReactive = o.optBoolean("prs", false),
                orig = o.optString("orig", "").ifEmpty { null },
                playSeconds = o.optDouble("sec", 0.0).toFloat().coerceIn(0f, 600f),
                repeatCount = o.optInt("rep", 0).coerceIn(0, 100),
                fx = o.optString("fx", "").take(200),
                trimStartMs = o.optLong("ts", 0L).coerceAtLeast(0L),
                trimEndMs = o.optLong("te", 0L).coerceAtLeast(0L)
            )
        }
    }
}

/** یک رویداد صدا روی خط زمانیِ طراحی یا خروجی. */
data class PenSoundEvent(
    val penId: String,
    val startMs: Long,
    val durationMs: Long,
    /** سرعت کشیدن (dp بر ثانیه) در هر [stepMs]؛ برای صدای وابسته به سرعت در خروجی ویدیو. null = نامعلوم. */
    val speed: FloatArray? = null,
    /** فشار قلم (۰ تا ۱) در هر [stepMs]؛ برای صدای وابسته به فشار در خروجی ویدیو. */
    val press: FloatArray? = null,
    val stepMs: Long = 100L
)

/** تنظیمات کلیِ صدای قلم‌ها. */
data class PenSoundSettings(
    val enabled: Boolean = true,
    val volume: Float = 1f,
    /** صدا در خروجی ویدیو (MP4) هم گذاشته شود. */
    val inVideo: Boolean = true,
    /** هنگام درج قلم/طراحی در ویرایشگر اصلی صدا پخش شود. */
    val inEditor: Boolean = true,
    /** صدای زمینه («تا وقتی قلم هست») کار کند. */
    val ambient: Boolean = true
)

object PenSoundStore {

    /** شناسهٔ ویژه برای «صدای پیش‌فرض همهٔ قلم‌ها». */
    const val DEFAULT_ID = "*"

    private const val PREFS = "pen_sound_prefs"
    private const val JSON_NAME = "pen_sounds.json"
    private const val BUNDLE_DIR = "pen_sounds"
    private const val MAX_BYTES = 25L * 1024 * 1024

    private val lock = Any()
    private val map = LinkedHashMap<String, PenSound>()
    @Volatile private var loaded = false
    @Volatile private var cachedSettings: PenSoundSettings? = null
    private val listeners = CopyOnWriteArrayList<() -> Unit>()

    fun dir(ctx: Context): File {
        val d = File(ctx.applicationContext.filesDir, "pen_sounds")
        if (!d.exists()) d.mkdirs()
        return d
    }

    fun file(ctx: Context, s: PenSound): File = File(dir(ctx), s.file)

    // ------------------------------------------------------------ تنظیمات کلی

    fun settings(ctx: Context): PenSoundSettings {
        cachedSettings?.let { return it }
        val p = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val s = PenSoundSettings(
            enabled = p.getBoolean("enabled", true),
            volume = p.getFloat("volume", 1f).coerceIn(0f, 1f),
            inVideo = p.getBoolean("in_video", true),
            inEditor = p.getBoolean("in_editor", true),
            ambient = p.getBoolean("ambient", true)
        )
        cachedSettings = s
        return s
    }

    /** بعد از بازیابی پشتیبان، تنظیمات ذخیره‌شده دوباره از prefs خوانده شوند. */
    fun invalidateSettingsCache() { cachedSettings = null }

    fun saveSettings(ctx: Context, s: PenSoundSettings) {
        cachedSettings = s
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("enabled", s.enabled).putFloat("volume", s.volume)
            .putBoolean("in_video", s.inVideo).putBoolean("in_editor", s.inEditor)
            .putBoolean("ambient", s.ambient).apply()
        notifyChanged()
    }

    // ------------------------------------------------------------ بارگذاری و ذخیره

    private fun ensureLoaded(ctx: Context) {
        if (loaded) return
        synchronized(lock) {
            if (loaded) return
            runCatching {
                val f = File(dir(ctx), JSON_NAME)
                if (f.exists()) {
                    val arr = JSONArray(f.readText(Charsets.UTF_8))
                    for (i in 0 until arr.length()) {
                        val s = PenSound.fromJson(arr.getJSONObject(i)) ?: continue
                        if (File(dir(ctx), s.file).exists()) map[s.penId] = s
                    }
                }
            }
            loaded = true
        }
    }

    private fun persist(ctx: Context) {
        val arr = JSONArray()
        synchronized(lock) { map.values.forEach { arr.put(it.toJson()) } }
        runCatching {
            val d = dir(ctx)
            val tmp = File(d, "$JSON_NAME.tmp")
            tmp.writeText(arr.toString(), Charsets.UTF_8)
            val target = File(d, JSON_NAME)
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) { target.writeText(arr.toString(), Charsets.UTF_8); tmp.delete() }
        }
    }

    fun addListener(l: () -> Unit) { listeners.addIfAbsent(l) }
    fun removeListener(l: () -> Unit) { listeners.remove(l) }
    private fun notifyChanged() { listeners.forEach { runCatching { it() } } }

    // ------------------------------------------------------------ پرس‌وجو

    /** صدای خودِ این قلم (بدون در نظر گرفتن پیش‌فرض). */
    fun own(ctx: Context, penId: String): PenSound? {
        ensureLoaded(ctx)
        return synchronized(lock) { map[penId] }
    }

    /** صدایی که واقعاً برای این قلم پخش می‌شود: صدای خودش، وگرنه پیش‌فرضِ همهٔ قلم‌ها. فقط صدای روشن. */
    fun resolve(ctx: Context, penId: String): PenSound? {
        ensureLoaded(ctx)
        val s = synchronized(lock) { map[penId] ?: map[DEFAULT_ID] } ?: return null
        if (!s.enabled) return null
        return s.takeIf { File(dir(ctx), it.file).exists() }
    }

    fun isActive(ctx: Context, penId: String): Boolean = resolve(ctx, penId) != null

    fun hasOwn(ctx: Context, penId: String): Boolean = own(ctx, penId) != null

    fun all(ctx: Context): List<PenSound> {
        ensureLoaded(ctx)
        return synchronized(lock) { map.values.toList() }
    }

    // ------------------------------------------------------------ ثبت و ویرایش

    private fun safe(id: String): String =
        if (id == DEFAULT_ID) "default" else id.filter { it.isLetterOrDigit() || it == '_' }.take(40).ifEmpty { "pen" }

    private fun rememberName(ctx: Context, name: String) {
        val p = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val set = (p.getStringSet("known_files", emptySet()) ?: emptySet()).toMutableSet()
        if (set.add(name)) p.edit().putStringSet("known_files", set).apply()
    }

    private fun isKnownName(ctx: Context, name: String): Boolean =
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet("known_files", emptySet())?.contains(name) == true

    /** مدت یک فایل صوتی (میلی‌ثانیه)؛ ۰ یعنی فایل صوتی معتبر نیست. */
    fun durationOf(f: File): Long {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(f.absolutePath)
            if (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) != "yes") 0L
            else r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Throwable) {
            0L
        } finally {
            try { r.release() } catch (_: Throwable) {}
        }
    }

    private fun fileUsedElsewhere(file: String, exceptPen: String): Boolean =
        synchronized(lock) { map.values.any { it.penId != exceptPen && (it.file == file || it.orig == file) } }

    private fun put(ctx: Context, s: PenSound) {
        ensureLoaded(ctx)
        val old = synchronized(lock) { map.put(s.penId, s) }
        if (old != null) {
            for (name in listOfNotNull(old.file, old.orig)) {
                if (name != s.file && name != s.orig && !fileUsedElsewhere(name, s.penId)) {
                    runCatching { File(dir(ctx), name).delete() }
                }
            }
        }
        persist(ctx)
        notifyChanged()
    }

    /** فایل صوتی انتخاب‌شده توسط کاربر را کپی و برای قلم ثبت می‌کند. نتیجه null یعنی فایل معتبر نبود. */
    fun importUri(ctx: Context, penId: String, uri: Uri, keep: PenSound? = null): PenSound? {
        val app = ctx.applicationContext
        var display: String? = null
        try {
            app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) display = c.getString(0)
            }
        } catch (_: Throwable) {}
        val name = display ?: "audio"
        val ext = name.substringAfterLast('.', "m4a").lowercase(Locale.US).filter { it.isLetterOrDigit() }.take(5).ifEmpty { "m4a" }
        val dest = File(dir(app), "${safe(penId)}_${System.currentTimeMillis()}.$ext")
        try {
            val input = app.contentResolver.openInputStream(uri) ?: return null
            input.use { ins ->
                dest.outputStream().use { out ->
                    val buf = ByteArray(32 * 1024)
                    var total = 0L
                    while (true) {
                        val n = ins.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > MAX_BYTES) { dest.delete(); return null }
                        out.write(buf, 0, n)
                    }
                }
            }
        } catch (_: Throwable) {
            dest.delete()
            return null
        }
        return registerFile(app, penId, dest, name.substringBeforeLast('.').take(40), keep)
    }

    /** فایلی که همین حالا داخل پوشهٔ صدا (یا هر جای دیگر) ساخته شده را برای قلم ثبت می‌کند. */
    fun importFile(ctx: Context, penId: String, src: File, label: String, keep: PenSound? = null): PenSound? {
        val app = ctx.applicationContext
        val ext = src.extension.lowercase(Locale.US).ifEmpty { "m4a" }
        val dest = File(dir(app), "${safe(penId)}_${System.currentTimeMillis()}.$ext")
        return try {
            src.copyTo(dest, overwrite = true)
            registerFile(app, penId, dest, label, keep)
        } catch (_: Throwable) {
            dest.delete()
            null
        }
    }

    private fun registerFile(app: Context, penId: String, dest: File, label: String, keep: PenSound?): PenSound? {
        val dur = durationOf(dest)
        if (dur <= 0L) { dest.delete(); return null }
        rememberName(app, dest.name)
        val s = (keep ?: PenSound(penId, dest.name, label, dur)).copy(
            penId = penId, file = dest.name, label = label, durationMs = dur, enabled = true, orig = null
        )
        put(app, s)
        return s
    }

    fun update(ctx: Context, penId: String, change: (PenSound) -> PenSound) {
        val cur = own(ctx, penId) ?: return
        put(ctx, change(cur).copy(penId = penId))
    }

    /** اگر قلم صدای خودش را ندارد ولی پیش‌فرض دارد، یک نسخهٔ مستقل از پیش‌فرض برایش ساخته می‌شود تا قابل ویرایش شود. */
    fun materialize(ctx: Context, penId: String): PenSound? {
        own(ctx, penId)?.let { return it }
        val def = own(ctx, DEFAULT_ID) ?: return null
        val s = def.copy(penId = penId)
        put(ctx, s)
        return s
    }

    fun remove(ctx: Context, penId: String) {
        ensureLoaded(ctx)
        val old = synchronized(lock) { map.remove(penId) }
        if (old != null) {
            for (name in listOfNotNull(old.file, old.orig)) {
                if (!fileUsedElsewhere(name, penId)) runCatching { File(dir(ctx), name).delete() }
            }
        }
        persist(ctx)
        notifyChanged()
    }

    fun removeAll(ctx: Context) {
        ensureLoaded(ctx)
        val files = synchronized(lock) { val f = map.values.flatMap { listOfNotNull(it.file, it.orig) }.distinct(); map.clear(); f }
        files.forEach { runCatching { File(dir(ctx), it).delete() } }
        persist(ctx)
        notifyChanged()
    }

    /** صدای یک قلم را برای قلم دیگر هم می‌گذارد (فایل مشترک می‌ماند). */
    fun copy(ctx: Context, fromId: String, toId: String): Boolean {
        val s = own(ctx, fromId) ?: return false
        put(ctx, s.copy(penId = toId))
        return true
    }

    // ------------------------------------------------------------ همراهی با پروژه

    /**
     * صدای قلم‌های استفاده‌شده را داخل پوشهٔ پروژه می‌گذارد تا با اشتراک/پشتیبان/بلوک طراحی همراه شود.
     * هر قلم صدای خودش، وگرنه پیش‌فرض را می‌برد.
     */
    fun bundleInto(ctx: Context, projectDir: File, penIds: Collection<String>) {
        ensureLoaded(ctx)
        val out = File(projectDir, BUNDLE_DIR)
        val arr = JSONArray()
        val copied = HashSet<String>()
        for (id in penIds.distinct()) {
            val s = resolve(ctx, id) ?: continue
            val src = File(dir(ctx), s.file)
            if (!src.exists()) continue
            if (copied.add(s.file)) {
                out.mkdirs()
                val dst = File(out, s.file)
                if (!dst.exists() || dst.length() != src.length()) src.copyTo(dst, overwrite = true)
            }
            arr.put(s.copy(penId = id, orig = null).toJson())
        }
        if (arr.length() == 0) { out.deleteRecursively(); return }
        File(out, JSON_NAME).writeText(arr.toString(), Charsets.UTF_8)
        // فایل‌های دیگری که دیگر استفاده نمی‌شوند پاک شوند
        out.listFiles()?.forEach { if (it.name != JSON_NAME && it.name !in copied) it.delete() }
    }

    /**
     * صدای همراه پروژه را (فقط برای قلم‌هایی که در این دستگاه صدایی ندارند و صدای همان فایل قبلاً حذف نشده) وارد می‌کند.
     * صدایی که کاربر خودش حذف کرده با باز کردن پروژهٔ قدیمی برنمی‌گردد.
     */
    fun restoreFrom(ctx: Context, projectDir: File) {
        val bundle = File(projectDir, BUNDLE_DIR)
        val json = File(bundle, JSON_NAME)
        if (!json.exists()) return
        ensureLoaded(ctx)
        val arr = JSONArray(json.readText(Charsets.UTF_8))
        var changed = false
        for (i in 0 until arr.length()) {
            val s = PenSound.fromJson(arr.getJSONObject(i)) ?: continue
            if (hasOwn(ctx, s.penId)) continue
            val src = File(bundle, s.file)
            if (!src.exists()) continue
            if (isKnownName(ctx, s.file)) continue
            val local = File(dir(ctx), s.file)
            if (!local.exists()) src.copyTo(local, overwrite = false)
            rememberName(ctx, s.file)
            synchronized(lock) { map[s.penId] = s.copy(orig = null) }
            changed = true
        }
        if (changed) { persist(ctx); notifyChanged() }
    }

    // ------------------------------------------------------------ ویرایش صدا (برش و افکت)

    /**
     * صدای قلم را با یک فرمان FFmpeg به فایل تازه‌ای تبدیل می‌کند و جایگزین می‌کند؛ فایل اصلی برای «بازگردانی» می‌ماند.
     * روی نخ پس‌زمینه صدا بزنید. نتیجه false یعنی FFmpeg ناموفق بود و چیزی عوض نشد.
     */
    fun bake(
        ctx: Context, penId: String,
        meta: (PenSound) -> PenSound = { it },
        buildCmd: (input: String, output: String) -> String
    ): Boolean {
        val app = ctx.applicationContext
        val cur = own(app, penId) ?: return false
        // همیشه از فایل اصلی دوباره ساخته می‌شود تا افکت‌ها روی هم انباشته و خراب نشوند
        val src = File(dir(app), cur.orig ?: cur.file)
        if (!src.exists()) return false
        val dest = File(dir(app), "${safe(penId)}_${System.currentTimeMillis()}.m4a")
        return try {
            val session = FFmpegKit.execute(buildCmd(src.absolutePath, dest.absolutePath))
            val dur = if (session.returnCode.isValueSuccess && dest.exists()) durationOf(dest) else 0L
            if (dur <= 0L) {
                dest.delete()
                false
            } else {
                rememberName(app, dest.name)
                put(app, meta(cur.copy(file = dest.name, durationMs = dur, orig = cur.orig ?: cur.file)))
                true
            }
        } catch (_: Throwable) {
            dest.delete()
            false
        }
    }

    /** برگرداندن صدا به فایل اصلیِ پیش از برش/افکت. */
    fun revertOriginal(ctx: Context, penId: String): Boolean {
        val app = ctx.applicationContext
        val cur = own(app, penId) ?: return false
        val o = cur.orig ?: return false
        val f = File(dir(app), o)
        if (!f.exists()) return false
        val dur = durationOf(f)
        if (dur <= 0L) return false
        put(app, cur.copy(file = o, durationMs = dur, orig = null, fx = "", trimStartMs = 0L, trimEndMs = 0L))
        return true
    }

    /** آیا صدای زمینهٔ فعالی (برای قلمی) تنظیم شده است؟ ارزان است؛ برای پرسش‌های دوره‌ای. */
    fun hasAmbient(ctx: Context): Boolean {
        ensureLoaded(ctx)
        return synchronized(lock) { map.values.any { it.enabled && it.mode == PenSoundMode.AMBIENT } }
    }

    /** شناسهٔ صدایی که برای یک متنِ دارای قلم پخش می‌شود: «صدای مخصوص متن» اگر تنظیم و معتبر باشد، وگرنه صدای قلم. */
    fun idFor(ctx: Context, spec: BrushTextSpec): String {
        val sp = spec.soundPen
        return if (sp != null && resolve(ctx, sp) != null) sp else spec.penId
    }

    // ------------------------------------------------------------ بسته‌های صدا و پشتیبان

    private val AUDIO_EXT = setOf("m4a", "mp3", "wav", "ogg", "aac", "flac", "opus", "3gp", "amr", "mp4")
    private val SAFE_FILE = Regex("^[A-Za-z0-9._-]{1,120}$")
    private val SAFE_PEN = Regex("^[A-Za-z0-9_*.-]{1,80}$")
    private const val PACK_JSON = "pack.json"
    private const val MAX_PACK_TOTAL = 200L * 1024 * 1024
    private const val MAX_JSON_BYTES = 2 * 1024 * 1024

    fun isSafeFileName(n: String): Boolean = SAFE_FILE.matches(n) && !n.contains("..")

    fun safePackName(n: String): String =
        n.filter { it.isLetterOrDigit() || it == '_' || it == '-' || it == ' ' }.trim().take(40).replace(' ', '_')

    private fun packsDir(ctx: Context): File {
        val d = File(ctx.applicationContext.filesDir, "pen_sound_packs")
        if (!d.exists()) d.mkdirs()
        return d
    }

    /** پوشهٔ موقت برای وارد کردن بسته یا پشتیبان؛ هر بار خالی می‌شود. */
    fun importTmpDir(ctx: Context): File {
        val d = File(ctx.applicationContext.cacheDir, "pen_sound_import")
        d.deleteRecursively()
        d.mkdirs()
        return d
    }

    /** همهٔ صداها را (فایل‌های کوچک‌تر از [maxFileBytes]) با پیشوند [prefix] داخل یک zip می‌نویسد. خروجی: تعداد صدا. */
    fun writePack(ctx: Context, zip: ZipOutputStream, prefix: String, maxFileBytes: Long): Int {
        ensureLoaded(ctx)
        val arr = JSONArray()
        val added = HashSet<String>()
        var n = 0
        for (s in all(ctx)) {
            val f = File(dir(ctx), s.file)
            if (!f.exists() || f.length() > maxFileBytes) continue
            if (!isSafeFileName(s.file) || !SAFE_PEN.matches(s.penId)) continue
            if (added.add(s.file)) {
                zip.putNextEntry(ZipEntry("${prefix}files/${s.file}"))
                f.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
            arr.put(s.copy(orig = null).toJson())
            n++
        }
        zip.putNextEntry(ZipEntry("$prefix$PACK_JSON"))
        zip.write(JSONObject().put("app", "PenSounds").put("v", 1).put("sounds", arr).toString().toByteArray(Charsets.UTF_8))
        zip.closeEntry()
        return n
    }

    fun exportPackZip(ctx: Context, out: OutputStream): Int = ZipOutputStream(out).use { writePack(ctx, it, "", MAX_BYTES) }

    /** zip را با بررسی امنیتی (نام‌های تخت، پسوند صوتی، سقف حجم) در [tmp] باز می‌کند و متن pack.json را برمی‌گرداند. */
    private fun readPackZip(input: InputStream, tmp: File): String? {
        var json: String? = null
        var total = 0L
        ZipInputStream(input).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                if (e.isDirectory) continue
                val name = e.name
                if (name == PACK_JSON) {
                    val bo = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    while (true) {
                        val k = zip.read(buf)
                        if (k < 0) break
                        bo.write(buf, 0, k)
                        if (bo.size() > MAX_JSON_BYTES) throw IllegalArgumentException("pack too large")
                    }
                    json = bo.toString("UTF-8")
                } else if (name.startsWith("files/")) {
                    val fn = name.removePrefix("files/")
                    if (!isSafeFileName(fn)) continue
                    if (fn.substringAfterLast('.', "").lowercase(Locale.US) !in AUDIO_EXT) continue
                    var size = 0L
                    File(tmp, fn).outputStream().use { o ->
                        val buf = ByteArray(32 * 1024)
                        while (true) {
                            val k = zip.read(buf)
                            if (k < 0) break
                            size += k; total += k
                            if (size > MAX_BYTES || total > MAX_PACK_TOTAL) throw IllegalArgumentException("pack too large")
                            o.write(buf, 0, k)
                        }
                    }
                }
            }
        }
        return json
    }

    /**
     * صداهای یک بسته را (که فایل‌هایش در [filesDir] است) وارد می‌کند. با [replace] = false قلمی که صدای خودش را دارد دست نمی‌خورد.
     * هر ورودی جداگانه اعتبارسنجی می‌شود (شناسهٔ قلم، نام و پسوند فایل، قابل‌پخش‌بودن). خروجی: تعداد صدای واردشده.
     */
    fun importPackDir(ctx: Context, packJson: String, filesDir: File, replace: Boolean): Int {
        val app = ctx.applicationContext
        ensureLoaded(app)
        val root = JSONObject(packJson)
        if (root.optString("app") != "PenSounds") {
            throw IllegalArgumentException(AppLang.t("این فایل، بستهٔ صدای قلم‌ها نیست", "This isn't a pen sound pack"))
        }
        val arr = root.optJSONArray("sounds") ?: return 0
        val local = HashMap<String, String>()
        var n = 0
        for (i in 0 until arr.length()) {
            val s = PenSound.fromJson(arr.optJSONObject(i) ?: continue) ?: continue
            if (!SAFE_PEN.matches(s.penId) || !isSafeFileName(s.file)) continue
            if (!replace && hasOwn(app, s.penId)) continue
            val ext = s.file.substringAfterLast('.', "").lowercase(Locale.US)
            if (ext !in AUDIO_EXT) continue
            val src = File(filesDir, s.file)
            if (!src.exists()) continue
            var name = local[s.file]
            if (name == null) {
                val d = File(dir(app), "imp_${System.currentTimeMillis()}_${local.size}.$ext")
                try { src.copyTo(d, overwrite = true) } catch (_: Throwable) { d.delete(); continue }
                if (durationOf(d) <= 0L) { d.delete(); continue }
                name = d.name
                local[s.file] = name
                rememberName(app, name)
            }
            put(app, s.copy(file = name, durationMs = durationOf(File(dir(app), name)), orig = null))
            n++
        }
        return n
    }

    fun importPackZip(ctx: Context, input: InputStream, replace: Boolean): Int {
        val tmp = importTmpDir(ctx)
        try {
            val json = readPackZip(input, tmp)
                ?: throw IllegalArgumentException(AppLang.t("این فایل، بستهٔ صدای قلم‌ها نیست", "This isn't a pen sound pack"))
            return importPackDir(ctx, json, tmp, replace)
        } finally {
            tmp.deleteRecursively()
        }
    }

    fun listPacks(ctx: Context): List<String> =
        packsDir(ctx).listFiles { f -> f.isFile && f.name.endsWith(".zip") }?.map { it.name.removeSuffix(".zip") }?.sorted() ?: emptyList()

    /** وضعیت فعلی صداها را به‌عنوان یک بسته ذخیره می‌کند. خروجی: تعداد صدا؛ ۰ = چیزی برای ذخیره نبود؛ ‎-۱ = نام نامعتبر. */
    fun savePack(ctx: Context, name: String): Int {
        val n = safePackName(name)
        if (n.isEmpty()) return -1
        val dir = packsDir(ctx)
        val tmp = File(dir, "$n.zip.tmp")
        val count = try { tmp.outputStream().use { exportPackZip(ctx, it) } } catch (_: Throwable) { tmp.delete(); 0 }
        if (count == 0) { tmp.delete(); return 0 }
        val f = File(dir, "$n.zip")
        if (f.exists()) f.delete()
        if (!tmp.renameTo(f)) { tmp.copyTo(f, overwrite = true); tmp.delete() }
        return count
    }

    fun applyPack(ctx: Context, name: String, replace: Boolean): Int {
        val f = File(packsDir(ctx), safePackName(name) + ".zip")
        if (!f.exists()) return 0
        return f.inputStream().use { importPackZip(ctx, it, replace) }
    }

    fun deletePack(ctx: Context, name: String) {
        runCatching { File(packsDir(ctx), safePackName(name) + ".zip").delete() }
    }

    /** برای پشتیبان‌گیری عمومی برنامه ([BackupManager]). فایل‌های بزرگ‌تر از ۸ مگابایت در پشتیبان نمی‌آیند. */
    fun writeBackupEntries(ctx: Context, zip: ZipOutputStream): Int = writePack(ctx, zip, "pensounds/", 8L * 1024 * 1024)
}
