package com.example.persianfontkeyboard

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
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
    CUT;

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
    val enabled: Boolean = true
) {
    fun toJson(): JSONObject = JSONObject()
        .put("pen", penId).put("file", file).put("label", label).put("dur", durationMs)
        .put("vol", volume.toDouble()).put("mode", mode.ordinal).put("fade", fadeOutMs)
        .put("rate", rate.toDouble()).put("spd", speedReactive).put("on", enabled)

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
                enabled = o.optBoolean("on", true)
            )
        }
    }
}

/** یک رویداد صدا روی خط زمانیِ طراحی یا خروجی. */
data class PenSoundEvent(val penId: String, val startMs: Long, val durationMs: Long)

/** تنظیمات کلیِ صدای قلم‌ها. */
data class PenSoundSettings(
    val enabled: Boolean = true,
    val volume: Float = 1f,
    /** صدا در خروجی ویدیو (MP4) هم گذاشته شود. */
    val inVideo: Boolean = true,
    /** هنگام درج قلم/طراحی در ویرایشگر اصلی صدا پخش شود. */
    val inEditor: Boolean = true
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
            inEditor = p.getBoolean("in_editor", true)
        )
        cachedSettings = s
        return s
    }

    fun saveSettings(ctx: Context, s: PenSoundSettings) {
        cachedSettings = s
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("enabled", s.enabled).putFloat("volume", s.volume)
            .putBoolean("in_video", s.inVideo).putBoolean("in_editor", s.inEditor).apply()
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
        synchronized(lock) { map.values.any { it.penId != exceptPen && it.file == file } }

    private fun put(ctx: Context, s: PenSound) {
        ensureLoaded(ctx)
        val old = synchronized(lock) { map.put(s.penId, s) }
        if (old != null && old.file != s.file && !fileUsedElsewhere(old.file, s.penId)) {
            runCatching { File(dir(ctx), old.file).delete() }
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
            penId = penId, file = dest.name, label = label, durationMs = dur, enabled = true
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
        if (old != null && !fileUsedElsewhere(old.file, penId)) runCatching { File(dir(ctx), old.file).delete() }
        persist(ctx)
        notifyChanged()
    }

    fun removeAll(ctx: Context) {
        ensureLoaded(ctx)
        val files = synchronized(lock) { val f = map.values.map { it.file }.distinct(); map.clear(); f }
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
            arr.put(s.copy(penId = id).toJson())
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
            synchronized(lock) { map[s.penId] = s }
            changed = true
        }
        if (changed) { persist(ctx); notifyChanged() }
    }
}
