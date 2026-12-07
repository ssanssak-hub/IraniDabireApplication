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
import kotlin.random.Random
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

/**
 * صدای کوتاهِ کمکی برای لحظهٔ «گذاشتن قلم» یا «برداشتن قلم» (مثلاً یک «تق» ملایم و یک «تیک» کوتاه).
 * فایل داخل همان پوشهٔ pen_sounds است و مثل بقیهٔ صداها با پروژه، بسته و پشتیبان همراه می‌شود.
 */
data class PenCue(
    val file: String,
    val durationMs: Long,
    val volume: Float = 1f
) {
    fun toJson(): JSONObject = JSONObject().put("f", file).put("d", durationMs).put("v", volume.toDouble())

    companion object {
        fun fromJson(o: JSONObject?): PenCue? {
            if (o == null) return null
            val f = o.optString("f", "")
            if (f.isEmpty()) return null
            return PenCue(f, o.optLong("d", 0L).coerceAtLeast(0L), o.optDouble("v", 1.0).toFloat().coerceIn(0f, 1f))
        }
    }
}

/** جایگاه‌های کمکیِ صدای یک قلم. */
enum class PenSoundSlot { START, END, VARIANT }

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
    val trimEndMs: Long = 0L,
    /** صدای لحظهٔ گذاشتن قلم روی بوم (اختیاری). */
    val startCue: PenCue? = null,
    /** صدای لحظهٔ برداشتن قلم (اختیاری). */
    val endCue: PenCue? = null,
    /** نمونه‌های اضافهٔ همین صدا (نام فایل)؛ هر ضربه یکی از «اصلی + نمونه‌ها» را برمی‌دارد. */
    val variants: List<String> = emptyList(),
    /** true = نمونه‌ها به‌ترتیب پخش شوند؛ false = تصادفی (بدون تکرارِ پشت‌سرهم). */
    val variantOrder: Boolean = false,
    /** تغییر تصادفیِ کوچک زیر و بمی در هر بار پخش (۰ تا ۰٫۳ یعنی حداکثر ±۳۰٪). */
    val pitchJitter: Float = 0f
) {
    /** همهٔ فایل‌هایی که این صدا به آن‌ها وابسته است (اصلی، نسخهٔ اصل، صدای شروع و پایان، نمونه‌ها). */
    val allFiles: List<String>
        get() = (listOfNotNull(file, orig, startCue?.file, endCue?.file) + variants).distinct()

    /** true = طول پخش را خود کاربر تعیین کرده (ثانیه یا تعداد) و با برداشتن قلم قطع نمی‌شود. */
    val fixedLength: Boolean get() = mode != PenSoundMode.AMBIENT && (repeatCount > 0 || playSeconds > 0f)

    fun toJson(): JSONObject = JSONObject()
        .put("pen", penId).put("file", file).put("label", label).put("dur", durationMs)
        .put("vol", volume.toDouble()).put("mode", mode.ordinal).put("fade", fadeOutMs)
        .put("rate", rate.toDouble()).put("spd", speedReactive).put("on", enabled)
        .put("prs", pressureReactive).put("sec", playSeconds.toDouble()).put("rep", repeatCount)
        .put("fx", fx).put("ts", trimStartMs).put("te", trimEndMs)
        .apply {
            if (orig != null) put("orig", orig)
            startCue?.let { put("cs", it.toJson()) }
            endCue?.let { put("ce", it.toJson()) }
            if (variants.isNotEmpty()) put("vars", JSONArray(variants))
            if (variantOrder) put("vord", true)
            if (pitchJitter > 0f) put("pj", pitchJitter.toDouble())
        }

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
                trimEndMs = o.optLong("te", 0L).coerceAtLeast(0L),
                startCue = PenCue.fromJson(o.optJSONObject("cs")),
                endCue = PenCue.fromJson(o.optJSONObject("ce")),
                variants = o.optJSONArray("vars")?.let { a ->
                    val l = ArrayList<String>()
                    for (i in 0 until minOf(a.length(), PenSoundStore.MAX_VARIANTS)) {
                        val n = a.optString(i, "")
                        if (n.isNotEmpty()) l.add(n)
                    }
                    l
                } ?: emptyList(),
                variantOrder = o.optBoolean("vord", false),
                pitchJitter = o.optDouble("pj", 0.0).toFloat().coerceIn(0f, 0.3f)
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
    val stepMs: Long = 100L,
    /** اگر پر باشد، این رویداد «خوانش متن» است (نام فایل در [TextNarrationStore]) و [penId] بی‌اثر است. */
    val narration: String? = null,
    /** بلندی خوانش (فقط برای رویداد خوانش). */
    val volume: Float = 1f
)

/** موسیقی پس‌زمینهٔ خروجی ویدیو؛ [duck] سطحِ باقی‌مانده هنگام پخش صدای قلم است (۰ = کاملاً کم، ۱ = بدون کاهش). */
data class PenMusic(
    val file: String,
    val label: String,
    val volume: Float = 0.6f,
    val duck: Float = 0.25f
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

    /** شناسهٔ ویژهٔ رویدادهای «خوانش متن» روی خط زمانی. */
    const val NARRATION_ID = "#narration"

    /** حداکثر نمونهٔ اضافه برای هر صدا. */
    const val MAX_VARIANTS = 8

    private const val PREFS = "pen_sound_prefs"
    private const val JSON_NAME = "pen_sounds.json"
    private const val BUNDLE_DIR = "pen_sounds"
    private const val MAX_BYTES = 25L * 1024 * 1024

    private val lock = Any()
    private val map = LinkedHashMap<String, PenSound>()
    @Volatile private var loaded = false
    @Volatile private var cachedSettings: PenSoundSettings? = null
    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    private val seq = HashMap<String, Int>()
    private val lastPick = HashMap<String, Int>()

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
        synchronized(lock) { map.values.any { it.penId != exceptPen && file in it.allFiles } }

    private fun put(ctx: Context, s: PenSound) {
        ensureLoaded(ctx)
        val old = synchronized(lock) { map.put(s.penId, s) }
        if (old != null) {
            val keep = s.allFiles
            for (name in old.allFiles) {
                if (name !in keep && !fileUsedElsewhere(name, s.penId)) {
                    runCatching { File(dir(ctx), name).delete() }
                }
            }
        }
        persist(ctx)
        notifyChanged()
    }

    /** فایل انتخاب‌شده را داخل پوشهٔ صدا کپی می‌کند؛ نتیجه: (فایل مقصد، برچسب) یا null اگر خوانده نشد یا بزرگ بود. */
    private fun copyUri(app: Context, penId: String, uri: Uri): Pair<File, String>? {
        var display: String? = null
        try {
            app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) display = c.getString(0)
            }
        } catch (_: Throwable) {}
        val name = display ?: "audio"
        val ext = name.substringAfterLast('.', "m4a").lowercase(Locale.US).filter { it.isLetterOrDigit() }.take(5).ifEmpty { "m4a" }
        val dest = File(dir(app), "${safe(penId)}_${System.nanoTime()}.$ext")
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
        return dest to name.substringBeforeLast('.').take(40)
    }

    /** فایل صوتی انتخاب‌شده توسط کاربر را کپی و برای قلم ثبت می‌کند. نتیجه null یعنی فایل معتبر نبود. */
    fun importUri(ctx: Context, penId: String, uri: Uri, keep: PenSound? = null): PenSound? {
        val app = ctx.applicationContext
        val r = copyUri(app, penId, uri) ?: return null
        return registerFile(app, penId, r.first, r.second, keep)
    }

    /** مثل [importUri] ولی فایل را برای صدای شروع/پایان یا نمونهٔ اضافهٔ همین قلم ثبت می‌کند. */
    fun attachUri(ctx: Context, penId: String, uri: Uri, slot: PenSoundSlot): Boolean {
        val app = ctx.applicationContext
        val r = copyUri(app, penId, uri) ?: return false
        return attachDest(app, penId, r.first, slot)
    }

    /** فایلی که همین حالا ساخته شده (ضبط، صدای آماده) را برای شروع/پایان یا نمونهٔ اضافه کپی و ثبت می‌کند. */
    fun attachFile(ctx: Context, penId: String, src: File, slot: PenSoundSlot): Boolean {
        val app = ctx.applicationContext
        val ext = src.extension.lowercase(Locale.US).ifEmpty { "m4a" }
        val dest = File(dir(app), "${safe(penId)}_${System.nanoTime()}.$ext")
        return try {
            src.copyTo(dest, overwrite = true)
            attachDest(app, penId, dest, slot)
        } catch (_: Throwable) {
            dest.delete()
            false
        }
    }

    private fun attachDest(app: Context, penId: String, dest: File, slot: PenSoundSlot): Boolean {
        val dur = durationOf(dest)
        if (dur <= 0L) { dest.delete(); return false }
        val cur = materialize(app, penId)
        if (cur == null) { dest.delete(); return false }
        if (slot == PenSoundSlot.VARIANT && cur.variants.size >= MAX_VARIANTS) { dest.delete(); return false }
        rememberName(app, dest.name)
        val updated = when (slot) {
            PenSoundSlot.START -> cur.copy(startCue = PenCue(dest.name, dur, cur.startCue?.volume ?: 1f))
            PenSoundSlot.END -> cur.copy(endCue = PenCue(dest.name, dur, cur.endCue?.volume ?: 1f))
            PenSoundSlot.VARIANT -> cur.copy(variants = cur.variants + dest.name)
        }
        put(app, updated.copy(penId = penId))
        return true
    }

    /** صدای شروع/پایان را برمی‌دارد یا (برای نمونه‌ها) نمونهٔ شمارهٔ [index] را. */
    fun removeSlot(ctx: Context, penId: String, slot: PenSoundSlot, index: Int = 0) {
        val cur = own(ctx, penId) ?: return
        val updated = when (slot) {
            PenSoundSlot.START -> cur.copy(startCue = null)
            PenSoundSlot.END -> cur.copy(endCue = null)
            PenSoundSlot.VARIANT -> cur.copy(variants = cur.variants.filterIndexed { i, _ -> i != index })
        }
        put(ctx, updated)
    }

    /**
     * صدای پیش‌فرض یا قلمی را یک‌جا از چند فایل می‌سازد (برای بسته‌های آمادهٔ درون برنامه). فایل‌ها کپی می‌شوند.
     * [base] تنظیم‌های پخش (حالت، بلندی، محوشدن و…) را می‌دهد. نتیجه null یعنی فایل اصلی معتبر نبود.
     */
    fun installSet(
        ctx: Context, penId: String, label: String, base: PenSound,
        main: File, start: File?, end: File?, variantFiles: List<File>
    ): PenSound? {
        val app = ctx.applicationContext
        fun copyIn(src: File): Pair<String, Long>? {
            val ext = src.extension.lowercase(Locale.US).ifEmpty { "wav" }
            val dest = File(dir(app), "${safe(penId)}_${System.nanoTime()}.$ext")
            return try {
                src.copyTo(dest, overwrite = true)
                val d = durationOf(dest)
                if (d <= 0L) { dest.delete(); null } else { rememberName(app, dest.name); dest.name to d }
            } catch (_: Throwable) {
                dest.delete()
                null
            }
        }
        val m = copyIn(main) ?: return null
        val sc = start?.let { f -> copyIn(f)?.let { PenCue(it.first, it.second, 1f) } }
        val ec = end?.let { f -> copyIn(f)?.let { PenCue(it.first, it.second, 1f) } }
        val vs = ArrayList<String>()
        for (f in variantFiles.take(MAX_VARIANTS)) copyIn(f)?.let { vs.add(it.first) }
        val s = base.copy(
            penId = penId, file = m.first, label = label, durationMs = m.second, enabled = true, orig = null,
            fx = "", trimStartMs = 0L, trimEndMs = 0L, startCue = sc, endCue = ec, variants = vs
        )
        put(app, s)
        return s
    }

    // ------------------------------------------------------------ انتخاب نمونه و تغییر زیر و بمی

    /**
     * فایلی که این بار باید پخش شود: صدای اصلی یا یکی از نمونه‌های اضافه (تصادفی بدون تکرار پشت‌سرهم، یا به‌ترتیب).
     * [forceIndex] ≥ ۰ برای انتخاب ثابت (مثلاً پیش‌شنیدنِ نمونهٔ مشخص).
     */
    fun pickMainFile(ctx: Context, s: PenSound, forceIndex: Int = -1): File {
        val d = dir(ctx)
        if (s.variants.isEmpty()) return File(d, s.file)
        val names = ArrayList<String>(1 + s.variants.size)
        names.add(s.file)
        names.addAll(s.variants)
        val ok = names.filter { File(d, it).exists() }
        if (ok.size <= 1) return File(d, ok.firstOrNull() ?: s.file)
        val i = when {
            forceIndex >= 0 -> forceIndex % ok.size
            s.variantOrder -> synchronized(lock) {
                val n = seq[s.penId] ?: 0
                seq[s.penId] = n + 1
                n % ok.size
            }
            else -> synchronized(lock) {
                val last = lastPick[s.penId] ?: -1
                var r = Random.nextInt(ok.size)
                if (r == last) r = (r + 1 + Random.nextInt(ok.size - 1)) % ok.size
                lastPick[s.penId] = r
                r
            }
        }
        return File(d, ok[i])
    }

    /** ضریب تصادفی زیر و بمی برای این بار پخش (۱ = بدون تغییر). */
    fun jitterFactor(s: PenSound): Float =
        if (s.pitchJitter <= 0f) 1f else 1f + (Random.nextFloat() * 2f - 1f) * s.pitchJitter

    // ------------------------------------------------------------ موسیقی پس‌زمینهٔ خروجی ویدیو

    private fun musicDir(ctx: Context): File {
        val d = File(ctx.applicationContext.filesDir, "pen_sound_music")
        if (!d.exists()) d.mkdirs()
        return d
    }

    fun musicFile(ctx: Context, m: PenMusic): File = File(musicDir(ctx), m.file)

    /** آخرین موسیقی انتخاب‌شده (اگر هنوز فایلش هست). */
    fun music(ctx: Context): PenMusic? {
        val p = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val f = p.getString("music_file", "") ?: ""
        if (f.isEmpty() || !isSafeFileName(f)) return null
        if (!File(musicDir(ctx), f).exists()) return null
        return PenMusic(
            file = f, label = p.getString("music_label", f) ?: f,
            volume = p.getFloat("music_vol", 0.6f).coerceIn(0f, 1f),
            duck = p.getFloat("music_duck", 0.25f).coerceIn(0f, 1f)
        )
    }

    fun saveMusicLevels(ctx: Context, volume: Float, duck: Float) {
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putFloat("music_vol", volume.coerceIn(0f, 1f)).putFloat("music_duck", duck.coerceIn(0f, 1f)).apply()
    }

    fun clearMusic(ctx: Context) {
        val app = ctx.applicationContext
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove("music_file").remove("music_label").apply()
        musicDir(app).listFiles()?.forEach { runCatching { it.delete() } }
    }

    /** فایل موسیقی را کپی و به‌عنوان موسیقی خروجی ثبت می‌کند (روی نخ پس‌زمینه صدا بزنید). */
    fun setMusicFromUri(ctx: Context, uri: Uri): PenMusic? {
        val app = ctx.applicationContext
        var display: String? = null
        try {
            app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) display = c.getString(0)
            }
        } catch (_: Throwable) {}
        val name = display ?: "music"
        val ext = name.substringAfterLast('.', "m4a").lowercase(Locale.US).filter { it.isLetterOrDigit() }.take(5).ifEmpty { "m4a" }
        val tmp = File(musicDir(app), "tmp_${System.nanoTime()}.$ext")
        try {
            val input = app.contentResolver.openInputStream(uri) ?: return null
            input.use { ins ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val n = ins.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > MAX_BYTES) { tmp.delete(); return null }
                        out.write(buf, 0, n)
                    }
                }
            }
        } catch (_: Throwable) {
            tmp.delete()
            return null
        }
        if (durationOf(tmp) <= 0L) { tmp.delete(); return null }
        val keepName = "music_${System.currentTimeMillis()}.$ext"
        val dest = File(musicDir(app), keepName)
        if (!tmp.renameTo(dest)) {
            try { tmp.copyTo(dest, overwrite = true) } catch (_: Throwable) { tmp.delete(); return null }
            tmp.delete()
        }
        musicDir(app).listFiles()?.forEach { if (it.name != keepName) runCatching { it.delete() } }
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("music_file", keepName).putString("music_label", name.substringBeforeLast('.').take(40)).apply()
        return music(app)
    }

    // ------------------------------------------------------------ انتخاب کاربر برای خروجی GIF/WebP

    /** -۱ = هر بار بپرس؛ ۰ = MP4 صدادار؛ ۱ = همان فرمت بی‌صدا؛ ۲ = همان فرمت + فایل صدا؛ ۳ = MP4 بی‌صدا + فایل صدا. */
    fun animSoundChoice(ctx: Context): Int =
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("anim_sound_choice", -1)

    fun setAnimSoundChoice(ctx: Context, choice: Int) {
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt("anim_sound_choice", choice).apply()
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
            for (name in old.allFiles) {
                if (!fileUsedElsewhere(name, penId)) runCatching { File(dir(ctx), name).delete() }
            }
        }
        persist(ctx)
        notifyChanged()
    }

    fun removeAll(ctx: Context) {
        ensureLoaded(ctx)
        val files = synchronized(lock) { val f = map.values.flatMap { it.allFiles }.distinct(); map.clear(); f }
        files.forEach { runCatching { File(dir(ctx), it).delete() } }
        persist(ctx)
        notifyChanged()
    }

    /** همهٔ صداها را حذف می‌کند جز صدای [keepId] (مثلاً صدای پیش‌فرضِ تازه‌ساخته). */
    fun removeAllExcept(ctx: Context, keepId: String) {
        ensureLoaded(ctx)
        val removed = synchronized(lock) {
            val ids = map.keys.filter { it != keepId }
            ids.mapNotNull { map.remove(it) }
        }
        val stillUsed = synchronized(lock) { map.values.flatMap { it.allFiles }.toSet() }
        for (s in removed) for (name in s.allFiles) {
            if (name !in stillUsed) runCatching { File(dir(ctx), name).delete() }
        }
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
            val resolved = resolve(ctx, id) ?: continue
            val s = sanitize(resolved.copy(penId = id, orig = null), dir(ctx), Long.MAX_VALUE) ?: continue
            for (name in s.allFiles) {
                val src = File(dir(ctx), name)
                if (copied.add(name)) {
                    out.mkdirs()
                    val dst = File(out, name)
                    if (!dst.exists() || dst.length() != src.length()) src.copyTo(dst, overwrite = true)
                }
            }
            arr.put(s.toJson())
        }
        if (arr.length() == 0) { out.deleteRecursively(); return }
        File(out, JSON_NAME).writeText(arr.toString(), Charsets.UTF_8)
        // فایل‌های دیگری که دیگر استفاده نمی‌شوند پاک شوند
        out.listFiles()?.forEach { if (it.name != JSON_NAME && it.name !in copied) it.delete() }
    }

    /**
     * صدا را برای همراه‌کردن با پروژه/بسته پاک‌سازی می‌کند: اگر فایل اصلی نباشد (یا بزرگ‌تر از [maxBytes] باشد) null؛
     * صدای شروع/پایان یا نمونه‌ای که فایلش نیست یا نام ناامن دارد برداشته می‌شود.
     */
    private fun sanitize(s: PenSound, base: File, maxBytes: Long): PenSound? {
        fun good(name: String): Boolean {
            if (!isSafeFileName(name)) return false
            val f = File(base, name)
            return f.exists() && f.length() <= maxBytes
        }
        if (!good(s.file)) return null
        return s.copy(
            startCue = s.startCue?.takeIf { good(it.file) },
            endCue = s.endCue?.takeIf { good(it.file) },
            variants = s.variants.filter { good(it) }
        )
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
            val clean = sanitize(s.copy(orig = null), bundle, Long.MAX_VALUE) ?: continue
            for (name in clean.allFiles) {
                val local = File(dir(ctx), name)
                if (!local.exists()) File(bundle, name).copyTo(local, overwrite = false)
                rememberName(ctx, name)
            }
            synchronized(lock) { map[clean.penId] = clean }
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
        for (s0 in all(ctx)) {
            if (!SAFE_PEN.matches(s0.penId)) continue
            val s = sanitize(s0.copy(orig = null), dir(ctx), maxFileBytes) ?: continue
            for (name in s.allFiles) {
                if (!added.add(name)) continue
                zip.putNextEntry(ZipEntry("${prefix}files/$name"))
                File(dir(ctx), name).inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
            arr.put(s.toJson())
            n++
        }
        zip.putNextEntry(ZipEntry("$prefix$PACK_JSON"))
        zip.write(JSONObject().put("app", "PenSounds").put("v", 2).put("sounds", arr).toString().toByteArray(Charsets.UTF_8))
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

        // هر فایل بسته فقط یک بار کپی می‌شود (صداهایی که فایل مشترک دارند یک نسخه می‌گیرند)
        fun importOne(name: String): String? {
            local[name]?.let { return it }
            if (!isSafeFileName(name)) return null
            val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
            if (ext !in AUDIO_EXT) return null
            val src = File(filesDir, name)
            if (!src.exists()) return null
            val d = File(dir(app), "imp_${System.currentTimeMillis()}_${local.size}.$ext")
            try { src.copyTo(d, overwrite = true) } catch (_: Throwable) { d.delete(); return null }
            if (durationOf(d) <= 0L) { d.delete(); return null }
            local[name] = d.name
            rememberName(app, d.name)
            return d.name
        }

        var n = 0
        for (i in 0 until arr.length()) {
            val s = PenSound.fromJson(arr.optJSONObject(i) ?: continue) ?: continue
            if (!SAFE_PEN.matches(s.penId)) continue
            if (!replace && hasOwn(app, s.penId)) continue
            val mainName = importOne(s.file) ?: continue
            val sc = s.startCue?.let { c -> importOne(c.file)?.let { nm -> c.copy(file = nm, durationMs = durationOf(File(dir(app), nm))) } }
            val ec = s.endCue?.let { c -> importOne(c.file)?.let { nm -> c.copy(file = nm, durationMs = durationOf(File(dir(app), nm))) } }
            val vs = s.variants.take(MAX_VARIANTS).mapNotNull { importOne(it) }
            put(app, s.copy(
                file = mainName, durationMs = durationOf(File(dir(app), mainName)), orig = null,
                startCue = sc, endCue = ec, variants = vs
            ))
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
