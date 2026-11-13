package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.Locale

/**
 * «تم چندرسانه‌ای» — استیکر متحرک (WebP)، گیف یا فیلم به‌عنوان تم اپلیکیشن.
 *
 * این شیء فقط «داده و تنظیمات» را نگه می‌دارد (انتخاب فایل، ذخیره، تنظیمات، فیلتر رنگ)؛
 * نمایش روی صفحه کار MultimediaThemeOverlay / MultimediaThemeView است و دیالوگ‌ها
 * در MultimediaThemeUi هستند.
 *
 * ▪ تنظیمات از سه جا آمده است و همه در یک‌جا جمع شده‌اند:
 *   ۱) تم متحرک: شدت، نمایش روی صفحه‌های ویرایش، توقف در صرفه‌جویی باتری
 *   ۲) تم ثابت (پس‌زمینه): حالت نمایش اصلی/بلور/محو/تیره/روشن/سیاه‌وسفید
 *   ۳) دکمهٔ «زیرنویس فیلم»: افکت رنگ، روشنایی/کنتراست/اشباع، چرخش و آینه،
 *      برش ابتدا/انتها، سرعت، محو، صدا
 * ▪ فهرست افکت‌های رنگ از VideoFxLibrary خوانده می‌شود؛ پس هر افکتی که آن‌جا
 *   اضافه شود و معادل ماتریس رنگ داشته باشد خودکار این‌جا هم می‌آید.
 * ▪ انتخاب فایل جدید ابتدا «مرحله‌ای» (stage) ذخیره می‌شود و فقط با دکمهٔ «اعمال» جای
 *   فایل فعلی را می‌گیرد؛ پس «انصراف» هیچ چیزی را عوض نمی‌کند.
 */
object MultimediaThemeManager {

    enum class MediaKind(val title: String) {
        NONE(AppLang.t("بدون رسانه", "No media")),
        ANIMATED_IMAGE(AppLang.t("استیکر متحرک / گیف", "Animated sticker / GIF")),
        STATIC_IMAGE(AppLang.t("تصویر ثابت", "Still image")),
        VIDEO(AppLang.t("فیلم", "Video"))
    }

    enum class FitMode(val title: String) {
        COVER(AppLang.t("پر کردن صفحه (برش حاشیه‌ها)", "Fill the page (crop edges)")),
        CONTAIN(AppLang.t("کامل در صفحه (بدون برش)", "Fit in page (no crop)")),
        STRETCH(AppLang.t("کشیده تا لبه‌ها", "Stretch to the edges"))
    }

    enum class DisplayMode(val title: String) {
        ORIGINAL(AppLang.t("اصلی", "Original")),
        BLURRED(AppLang.t("بلور (اندروید ۱۲ به بالا)", "Blur (Android 12 and above)")),
        FADED(AppLang.t("محو", "Fade")),
        DARK(AppLang.t("تیره", "Dark")),
        LIGHT(AppLang.t("روشن", "Light")),
        GRAYSCALE(AppLang.t("سیاه‌وسفید", "Black and white"))
    }

    /** اطلاعات یک فایل رسانهٔ ذخیره‌شده. */
    data class MediaInfo(
        val path: String,
        val kind: MediaKind,
        val name: String,
        val durationMs: Long,
        val width: Int,
        val height: Int
    ) {
        val file: File get() = File(path)
        val isVideo: Boolean get() = kind == MediaKind.VIDEO
        val durationSec: Float get() = durationMs / 1000f
    }

    data class ImportResult(val ok: Boolean, val message: String, val info: MediaInfo? = null)

    data class Settings(
        val intensity: Int,
        val displayMode: DisplayMode,
        val fit: FitMode,
        val zoomPercent: Int,
        val speedPercent: Int,
        val loop: Boolean,
        val muted: Boolean,
        val volume: Int,
        val trimStartSec: Float,
        val trimEndSec: Float,
        val fadeEdges: Boolean,
        val fxId: String,
        val brightness: Int,
        val contrast: Int,
        val saturation: Int,
        val rotate: Int,
        val flipH: Boolean,
        val flipV: Boolean,
        val showOnEditors: Boolean,
        val pauseInPowerSave: Boolean
    )

    // ------------------------------------------------------------------
    // کلیدها و مسیرها
    // ------------------------------------------------------------------

    private const val PREFS = "app_prefs"
    private const val DIR = "multimedia_theme"
    private const val MAX_IMAGE_BYTES = 40L * 1024 * 1024
    private const val MAX_VIDEO_BYTES = 300L * 1024 * 1024

    private const val K_ENABLED = "mm_theme_enabled"
    private const val K_REV = "mm_theme_rev"

    // فایل فعال
    private const val K_PATH = "mm_theme_path"
    private const val K_KIND = "mm_theme_kind"
    private const val K_NAME = "mm_theme_name"
    private const val K_DUR = "mm_theme_duration_ms"
    private const val K_W = "mm_theme_w"
    private const val K_H = "mm_theme_h"

    // فایل در انتظار تأیید (مرحله‌ای)
    private const val S_PATH = "mm_theme_stage_path"
    private const val S_KIND = "mm_theme_stage_kind"
    private const val S_NAME = "mm_theme_stage_name"
    private const val S_DUR = "mm_theme_stage_duration_ms"
    private const val S_W = "mm_theme_stage_w"
    private const val S_H = "mm_theme_stage_h"

    // تنظیمات
    private const val K_INTENSITY = "mm_theme_intensity"
    private const val K_DISPLAY = "mm_theme_display_mode"
    private const val K_FIT = "mm_theme_fit"
    private const val K_ZOOM = "mm_theme_zoom"
    private const val K_SPEED = "mm_theme_speed"
    private const val K_LOOP = "mm_theme_loop"
    private const val K_MUTED = "mm_theme_muted"
    private const val K_VOLUME = "mm_theme_volume"
    private const val K_TRIM_START = "mm_theme_trim_start"
    private const val K_TRIM_END = "mm_theme_trim_end"
    private const val K_FADE_EDGES = "mm_theme_fade_edges"
    private const val K_FX = "mm_theme_fx"
    private const val K_BRIGHTNESS = "mm_theme_brightness"
    private const val K_CONTRAST = "mm_theme_contrast"
    private const val K_SATURATION = "mm_theme_saturation"
    private const val K_ROTATE = "mm_theme_rotate"
    private const val K_FLIP_H = "mm_theme_flip_h"
    private const val K_FLIP_V = "mm_theme_flip_v"
    private const val K_EDITORS = "mm_theme_on_editors"
    private const val K_POWER_SAVE = "mm_theme_pause_power_save"

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun mediaDir(c: Context): File =
        File(c.filesDir, DIR).also { if (!it.exists()) it.mkdirs() }

    // ------------------------------------------------------------------
    // وضعیت
    // ------------------------------------------------------------------

    /** نسخهٔ رسانه؛ با هر تغییر فایل فعال بالا می‌رود تا نمایش دوباره بارگذاری شود. */
    fun revision(c: Context): Int = prefs(c).getInt(K_REV, 0)

    fun activeMedia(c: Context): MediaInfo? = readInfo(c, K_PATH, K_KIND, K_NAME, K_DUR, K_W, K_H)

    fun stagedMedia(c: Context): MediaInfo? = readInfo(c, S_PATH, S_KIND, S_NAME, S_DUR, S_W, S_H)

    fun hasMedia(c: Context): Boolean = activeMedia(c) != null

    /** تم چندرسانه‌ای فقط وقتی روشن حساب می‌شود که فایلش واقعاً موجود باشد. */
    fun isEnabled(c: Context): Boolean = prefs(c).getBoolean(K_ENABLED, false) && hasMedia(c)

    fun setEnabled(c: Context, enabled: Boolean) {
        prefs(c).edit().putBoolean(K_ENABLED, enabled).apply()
    }

    /**
     * اگر پایگاه تنظیمات از پشتیبان برگشته ولی فایل رسانه روی این گوشی نیست،
     * پرچم «روشن» را خاموش می‌کند تا چیزی خراب نشود.
     */
    fun normalize(c: Context) {
        val p = prefs(c)
        if (p.getBoolean(K_ENABLED, false) && !hasMedia(c)) {
            p.edit().putBoolean(K_ENABLED, false).apply()
        }
    }

    private fun readInfo(
        c: Context, kPath: String, kKind: String, kName: String, kDur: String, kW: String, kH: String
    ): MediaInfo? {
        val p = prefs(c)
        val path = p.getString(kPath, null)?.takeIf { it.isNotBlank() } ?: return null
        if (!File(path).exists()) return null
        val kind = runCatching { MediaKind.valueOf(p.getString(kKind, "") ?: "") }.getOrNull() ?: return null
        if (kind == MediaKind.NONE) return null
        return MediaInfo(
            path = path,
            kind = kind,
            name = p.getString(kName, "") ?: "",
            durationMs = p.getLong(kDur, 0L),
            width = p.getInt(kW, 0),
            height = p.getInt(kH, 0)
        )
    }

    // ------------------------------------------------------------------
    // انتخاب و ذخیرهٔ فایل (مرحله‌ای)
    // ------------------------------------------------------------------

    /** فایل را از Uri می‌خواند و (در پس‌زمینه) به‌صورت مرحله‌ای در حافظهٔ برنامه ذخیره می‌کند. */
    fun stageFromUri(context: Context, uri: Uri, onDone: (ImportResult) -> Unit) {
        val app = context.applicationContext
        runAsync(onDone) {
            val name = displayName(app, uri)
            val input = app.contentResolver.openInputStream(uri)
            if (input == null) ImportResult(false, AppLang.t("فایل باز نشد", "The file couldn't be opened"))
            else input.use { stageStream(app, name, it) }
        }
    }

    /** مثل stageFromUri ولی برای فایلی که داخل خود برنامه است (مثلاً استیکرهای ساخته‌شده). */
    fun stageFromFile(context: Context, file: File, onDone: (ImportResult) -> Unit) {
        val app = context.applicationContext
        runAsync(onDone) {
            if (!file.exists()) ImportResult(false, AppLang.t("فایل پیدا نشد", "File not found"))
            else file.inputStream().use { stageStream(app, file.name, it) }
        }
    }

    private fun runAsync(onDone: (ImportResult) -> Unit, work: () -> ImportResult) {
        val main = Handler(Looper.getMainLooper())
        Thread {
            val result = try {
                work()
            } catch (e: Exception) {
                ImportResult(false, AppLang.t("خواندن فایل ممکن نشد", "Reading the file wasn't possible"))
            } catch (e: OutOfMemoryError) {
                ImportResult(false, AppLang.t("حافظهٔ گوشی برای این فایل کافی نیست", "The phone's storage isn't enough for this file"))
            }
            main.post { onDone(result) }
        }.start()
    }

    private fun stageStream(c: Context, name: String, input: InputStream): ImportResult {
        // فایل قبلیِ در انتظار تأیید دور ریخته می‌شود
        discardStaged(c)
        val tmp = File(mediaDir(c), "incoming_${System.currentTimeMillis()}.tmp")
        try {
            if (!copyLimited(input, tmp, MAX_VIDEO_BYTES)) {
                tmp.delete()
                return ImportResult(false, AppLang.t("حجم فایل زیاد است (حداکثر ۳۰۰ مگابایت برای فیلم و ۴۰ مگابایت برای تصویر)", "The file is too large (at most 300 MB for video and 40 MB for images)"))
            }
            val sniffed = sniff(tmp)
            if (sniffed == null) {
                tmp.delete()
                return ImportResult(false, AppLang.t("این فرمت پشتیبانی نمی‌شود؛ گیف، WebP، PNG، JPG یا فیلم انتخاب کنید", "This format isn't supported; choose a GIF, WebP, PNG, JPG or video"))
            }
            val (kind, ext) = sniffed
            if (kind != MediaKind.VIDEO && tmp.length() > MAX_IMAGE_BYTES) {
                tmp.delete()
                return ImportResult(false, AppLang.t("حجم تصویر زیاد است (حداکثر ۴۰ مگابایت)", "The image is too large (at most 40 MB)"))
            }
            val target = File(mediaDir(c), "stage_${System.currentTimeMillis()}.$ext")
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }

            var duration = 0L
            var w = 0
            var h = 0
            if (kind == MediaKind.VIDEO) {
                val meta = probeVideo(target)
                if (meta == null) {
                    target.delete()
                    return ImportResult(false, AppLang.t("این فیلم قابل پخش نیست", "This video can't be played"))
                }
                duration = meta[0]
                w = meta[1].toInt()
                h = meta[2].toInt()
            } else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(target.absolutePath, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                    target.delete()
                    return ImportResult(false, AppLang.t("تصویر خوانده نشد", "The image couldn't be read"))
                }
                w = bounds.outWidth
                h = bounds.outHeight
            }

            val shownName = name.ifBlank { target.name }
            prefs(c).edit()
                .putString(S_PATH, target.absolutePath)
                .putString(S_KIND, kind.name)
                .putString(S_NAME, shownName)
                .putLong(S_DUR, duration)
                .putInt(S_W, w)
                .putInt(S_H, h)
                .apply()
            val info = MediaInfo(target.absolutePath, kind, shownName, duration, w, h)
            return ImportResult(true, AppLang.t("فایل آماده شد", "The file is ready"), info)
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }

    /** فایل مرحله‌ای را فعال می‌کند و فایل فعال قبلی را پاک می‌کند. true یعنی چیزی برای اعمال بود. */
    fun commitStaged(c: Context): Boolean {
        val staged = stagedMedia(c) ?: return false
        prefs(c).edit()
            .putString(K_PATH, staged.path)
            .putString(K_KIND, staged.kind.name)
            .putString(K_NAME, staged.name)
            .putLong(K_DUR, staged.durationMs)
            .putInt(K_W, staged.width)
            .putInt(K_H, staged.height)
            .putInt(K_REV, revision(c) + 1)
            .remove(S_PATH).remove(S_KIND).remove(S_NAME).remove(S_DUR).remove(S_W).remove(S_H)
            .apply()
        cleanOrphans(c)
        return true
    }

    /** فایل مرحله‌ای (تأییدنشده) را دور می‌ریزد. */
    fun discardStaged(c: Context) {
        val p = prefs(c)
        if (p.getString(S_PATH, null) != null) {
            p.edit().remove(S_PATH).remove(S_KIND).remove(S_NAME).remove(S_DUR).remove(S_W).remove(S_H).apply()
        }
        cleanOrphans(c)
    }

    /** رسانهٔ فعال را حذف و تم چندرسانه‌ای را خاموش می‌کند. */
    fun clearMedia(c: Context) {
        prefs(c).edit()
            .remove(K_PATH).remove(K_KIND).remove(K_NAME).remove(K_DUR).remove(K_W).remove(K_H)
            .putBoolean(K_ENABLED, false)
            .putInt(K_REV, revision(c) + 1)
            .apply()
        cleanOrphans(c)
    }

    /** هر فایلی در پوشهٔ رسانه که نه فعال است و نه مرحله‌ای، پاک می‌شود. */
    private fun cleanOrphans(c: Context) {
        val keep = HashSet<String>()
        activeMedia(c)?.let { keep.add(it.path) }
        stagedMedia(c)?.let { keep.add(it.path) }
        mediaDir(c).listFiles()?.forEach { f ->
            if (f.isFile && f.absolutePath !in keep) runCatching { f.delete() }
        }
    }

    /** استیکرها و عکس‌های ساخته‌شدهٔ خود برنامه که می‌شود مستقیم به‌عنوان تم انتخاب کرد. */
    fun listAppStickers(c: Context): List<File> {
        val ext = c.getExternalFilesDir(null) ?: c.filesDir
        val allowed = setOf("webp", "gif", "png", "jpg", "jpeg")
        val out = ArrayList<File>()
        File(ext, "Stickers").listFiles()
            ?.filter { it.isFile && it.extension.lowercase(Locale.ROOT) in allowed }
            ?.let { out.addAll(it) }
        ext.listFiles()
            ?.filter {
                it.isFile && it.name.startsWith("sticker_") &&
                    it.extension.lowercase(Locale.ROOT) in allowed
            }
            ?.let { out.addAll(it) }
        return out.distinctBy { it.absolutePath }.sortedByDescending { it.lastModified() }
    }

    private fun displayName(c: Context, uri: Uri): String {
        runCatching {
            c.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cur ->
                if (cur.moveToFirst()) {
                    val n = cur.getString(0)
                    if (!n.isNullOrBlank()) return n
                }
            }
        }
        return uri.lastPathSegment ?: ""
    }

    private fun copyLimited(input: InputStream, out: File, limit: Long): Boolean {
        var total = 0L
        FileOutputStream(out).use { o ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n
                if (total > limit) return false
                o.write(buf, 0, n)
            }
        }
        return true
    }

    /** نوع واقعی فایل را از «امضای» ابتدای آن تشخیص می‌دهد (نه از پسوند یا mime که ممکن است غلط باشد). */
    private fun sniff(file: File): Pair<MediaKind, String>? {
        val head = ByteArray(4096)
        val n = file.inputStream().use { it.read(head) }
        if (n < 12) return null
        fun s(off: Int, len: Int): String =
            if (off + len <= n) String(head, off, len, Charsets.ISO_8859_1) else ""
        fun b(i: Int): Int = head[i].toInt() and 0xFF

        return when {
            s(0, 4) == "GIF8" -> MediaKind.ANIMATED_IMAGE to "gif"
            s(0, 4) == "RIFF" && s(8, 4) == "WEBP" -> {
                val animated = s(12, 4) == "VP8X" && (b(20) and 0x02) != 0
                (if (animated) MediaKind.ANIMATED_IMAGE else MediaKind.STATIC_IMAGE) to "webp"
            }
            b(0) == 0x89 && s(1, 3) == "PNG" -> {
                val animated = String(head, 0, n, Charsets.ISO_8859_1).contains("acTL")
                (if (animated) MediaKind.ANIMATED_IMAGE else MediaKind.STATIC_IMAGE) to "png"
            }
            b(0) == 0xFF && b(1) == 0xD8 && b(2) == 0xFF -> MediaKind.STATIC_IMAGE to "jpg"
            s(4, 4) == "ftyp" -> {
                val brand = s(8, 4).lowercase(Locale.ROOT)
                when (brand) {
                    "heic", "heix", "mif1", "msf1", "heim", "heis" -> MediaKind.STATIC_IMAGE to "heic"
                    "avif", "avis" -> MediaKind.STATIC_IMAGE to "avif"
                    else -> MediaKind.VIDEO to "mp4"
                }
            }
            b(0) == 0x1A && b(1) == 0x45 && b(2) == 0xDF && b(3) == 0xA3 -> MediaKind.VIDEO to "webm"
            s(0, 4) == "RIFF" && s(8, 3) == "AVI" -> MediaKind.VIDEO to "avi"
            else -> null
        }
    }

    /** [مدت میلی‌ثانیه، عرض، ارتفاع] با درنظرگرفتن چرخش ذخیره‌شده در فیلم؛ null اگر قابل پخش نباشد. */
    private fun probeVideo(file: File): LongArray? {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(file.absolutePath)
            val dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            var w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            var h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (rot == 90 || rot == 270) {
                val t = w; w = h; h = t
            }
            if (dur <= 0L || w <= 0 || h <= 0) null else longArrayOf(dur, w.toLong(), h.toLong())
        } catch (_: Exception) {
            null
        } finally {
            runCatching { r.release() }
        }
    }

    // ------------------------------------------------------------------
    // تنظیمات
    // ------------------------------------------------------------------

    fun settings(c: Context): Settings {
        val p = prefs(c)
        return Settings(
            intensity = p.getInt(K_INTENSITY, 35).coerceIn(5, 100),
            displayMode = runCatching {
                DisplayMode.valueOf(p.getString(K_DISPLAY, DisplayMode.ORIGINAL.name) ?: DisplayMode.ORIGINAL.name)
            }.getOrDefault(DisplayMode.ORIGINAL),
            fit = runCatching {
                FitMode.valueOf(p.getString(K_FIT, FitMode.COVER.name) ?: FitMode.COVER.name)
            }.getOrDefault(FitMode.COVER),
            zoomPercent = p.getInt(K_ZOOM, 100).coerceIn(100, 300),
            speedPercent = p.getInt(K_SPEED, 100).coerceIn(25, 300),
            loop = p.getBoolean(K_LOOP, true),
            muted = p.getBoolean(K_MUTED, true),
            volume = p.getInt(K_VOLUME, 50).coerceIn(0, 100),
            trimStartSec = p.getFloat(K_TRIM_START, 0f).coerceAtLeast(0f),
            trimEndSec = p.getFloat(K_TRIM_END, 0f).coerceAtLeast(0f),
            fadeEdges = p.getBoolean(K_FADE_EDGES, false),
            fxId = p.getString(K_FX, "none") ?: "none",
            brightness = p.getInt(K_BRIGHTNESS, 0).coerceIn(-100, 100),
            contrast = p.getInt(K_CONTRAST, 100).coerceIn(50, 200),
            saturation = p.getInt(K_SATURATION, 100).coerceIn(0, 300),
            rotate = p.getInt(K_ROTATE, 0).let { if (it in intArrayOf(0, 90, 180, 270)) it else 0 },
            flipH = p.getBoolean(K_FLIP_H, false),
            flipV = p.getBoolean(K_FLIP_V, false),
            showOnEditors = p.getBoolean(K_EDITORS, false),
            pauseInPowerSave = p.getBoolean(K_POWER_SAVE, true)
        )
    }

    fun saveSettings(c: Context, s: Settings) {
        prefs(c).edit()
            .putInt(K_INTENSITY, s.intensity)
            .putString(K_DISPLAY, s.displayMode.name)
            .putString(K_FIT, s.fit.name)
            .putInt(K_ZOOM, s.zoomPercent)
            .putInt(K_SPEED, s.speedPercent)
            .putBoolean(K_LOOP, s.loop)
            .putBoolean(K_MUTED, s.muted)
            .putInt(K_VOLUME, s.volume)
            .putFloat(K_TRIM_START, s.trimStartSec)
            .putFloat(K_TRIM_END, s.trimEndSec)
            .putBoolean(K_FADE_EDGES, s.fadeEdges)
            .putString(K_FX, s.fxId)
            .putInt(K_BRIGHTNESS, s.brightness)
            .putInt(K_CONTRAST, s.contrast)
            .putInt(K_SATURATION, s.saturation)
            .putInt(K_ROTATE, s.rotate)
            .putBoolean(K_FLIP_H, s.flipH)
            .putBoolean(K_FLIP_V, s.flipV)
            .putBoolean(K_EDITORS, s.showOnEditors)
            .putBoolean(K_POWER_SAVE, s.pauseInPowerSave)
            .apply()
    }

    fun resetSettings(c: Context) {
        prefs(c).edit()
            .remove(K_INTENSITY).remove(K_DISPLAY).remove(K_FIT).remove(K_ZOOM).remove(K_SPEED)
            .remove(K_LOOP).remove(K_MUTED).remove(K_VOLUME).remove(K_TRIM_START).remove(K_TRIM_END)
            .remove(K_FADE_EDGES).remove(K_FX).remove(K_BRIGHTNESS).remove(K_CONTRAST)
            .remove(K_SATURATION).remove(K_ROTATE).remove(K_FLIP_H).remove(K_FLIP_V)
            .remove(K_EDITORS).remove(K_POWER_SAVE)
            .apply()
    }

    /** خلاصهٔ کوتاه برای نمایش در دیالوگ تم. */
    fun summary(c: Context): String {
        val m = activeMedia(c) ?: return AppLang.t("رسانه‌ای انتخاب نشده", "No media selected")
        return "${m.kind.title}: ${m.name}"
    }

    // ------------------------------------------------------------------
    // افکت‌های رنگ (معادل ماتریس رنگ افکت‌های فیلم)
    // ------------------------------------------------------------------

    private fun cm(vararg v: Float) = ColorMatrix(v)

    private fun satM(s: Float) = ColorMatrix().apply { setSaturation(s) }

    private fun contrastM(k: Float): ColorMatrix {
        val t = 128f * (1f - k)
        return cm(
            k, 0f, 0f, 0f, t,
            0f, k, 0f, 0f, t,
            0f, 0f, k, 0f, t,
            0f, 0f, 0f, 1f, 0f
        )
    }

    private fun offsetM(r: Float, g: Float, b: Float) = cm(
        1f, 0f, 0f, 0f, r,
        0f, 1f, 0f, 0f, g,
        0f, 0f, 1f, 0f, b,
        0f, 0f, 0f, 1f, 0f
    )

    private fun brightM(v: Float) = offsetM(v, v, v)

    private fun scaleM(r: Float, g: Float, b: Float) = cm(
        r, 0f, 0f, 0f, 0f,
        0f, g, 0f, 0f, 0f,
        0f, 0f, b, 0f, 0f,
        0f, 0f, 0f, 1f, 0f
    )

    private fun chain(vararg ms: ColorMatrix): ColorMatrix {
        val out = ColorMatrix()
        ms.forEach { out.postConcat(it) }
        return out
    }

    private fun mix(a: ColorMatrix, b: ColorMatrix, t: Float): ColorMatrix {
        val x = a.array
        val y = b.array
        return ColorMatrix(FloatArray(20) { i -> x[i] * (1f - t) + y[i] * t })
    }

    private val SEPIA = cm(
        .393f, .769f, .189f, 0f, 0f,
        .349f, .686f, .168f, 0f, 0f,
        .272f, .534f, .131f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f
    )

    private val NEGATIVE = cm(
        -1f, 0f, 0f, 0f, 255f,
        0f, -1f, 0f, 0f, 255f,
        0f, 0f, -1f, 0f, 255f,
        0f, 0f, 0f, 1f, 0f
    )

    /** شناسه‌ها همان شناسهٔ VideoFxLibrary هستند؛ افکت‌های بدون معادل ماتریس این‌جا نیستند. */
    private val fxBuilders: Map<String, () -> ColorMatrix> = mapOf(
        "bw" to { satM(0f) },
        "sepia" to { ColorMatrix(SEPIA) },
        "bright" to { brightM(25f) },
        "dark" to { brightM(-25f) },
        "contrast" to { chain(contrastM(1.3f), satM(1.1f)) },
        "vivid" to { chain(satM(1.6f), contrastM(1.08f)) },
        "muted" to { satM(0.6f) },
        "warm" to { scaleM(1.10f, 1.02f, 0.86f) },
        "cool" to { scaleM(0.88f, 1.0f, 1.14f) },
        "teal_orange" to { chain(scaleM(1.10f, 1.0f, 0.92f), contrastM(1.12f), satM(1.15f)) },
        "vintage" to { chain(mix(ColorMatrix(), SEPIA, 0.55f), contrastM(0.95f), brightM(6f)) },
        "old_film" to { chain(ColorMatrix(SEPIA), brightM(-8f), contrastM(1.05f)) },
        "dream" to { chain(brightM(12f), satM(1.2f)) },
        "negative" to { ColorMatrix(NEGATIVE) },
        "cross" to { chain(scaleM(1.12f, 1.0f, 0.88f), contrastM(1.2f)) },
        "strong_contrast" to { contrastM(1.5f) },
        "darker_curve" to { chain(brightM(-18f), contrastM(1.15f)) },
        "lighter_curve" to { chain(brightM(22f), satM(0.9f)) },
        "gray_soft" to { chain(satM(0.2f), contrastM(1.05f)) },
        "blue_tone" to { scaleM(0.90f, 1.0f, 1.20f) },
        "green_tone" to { scaleM(0.92f, 1.15f, 0.95f) },
        "purple_tone" to { scaleM(1.12f, 0.92f, 1.20f) },
        "night" to { chain(brightM(-20f), satM(0.7f), scaleM(0.90f, 0.97f, 1.20f)) },
        "sunset" to { chain(scaleM(1.20f, 1.02f, 0.82f), satM(1.2f)) },
        "fade_look" to { chain(contrastM(0.85f), brightM(15f), satM(0.75f)) },
        "glow" to { chain(brightM(15f), satM(1.2f)) }
    )

    /** افکت‌هایی که روی تم چندرسانه‌ای قابل اعمال‌اند (به‌ترتیب VideoFxLibrary؛ خودکار با آن هماهنگ). */
    fun availableFx(): List<VideoFx> =
        VideoFxLibrary.all.filter { it.id == "none" || fxBuilders.containsKey(it.id) }

    fun fxTitle(id: String): String =
        availableFx().firstOrNull { it.id == id }?.title ?: AppLang.t("بدون افکت", "No effect")

    /** ماتریس نهایی: افکت رنگ ← روشنایی/کنتراست/اشباع ← حالت نمایش (محو/تیره/روشن/سیاه‌وسفید). */
    fun buildColorMatrix(s: Settings): ColorMatrix {
        val out = ColorMatrix()
        fxBuilders[s.fxId]?.let { out.postConcat(it()) }
        if (s.brightness != 0) out.postConcat(brightM(s.brightness * 1.275f))
        if (s.contrast != 100) out.postConcat(contrastM(s.contrast / 100f))
        if (s.saturation != 100) out.postConcat(satM(s.saturation / 100f))
        when (s.displayMode) {
            DisplayMode.FADED -> out.postConcat(
                cm(
                    .52f, 0f, 0f, 0f, 122f,
                    0f, .52f, 0f, 0f, 122f,
                    0f, 0f, .52f, 0f, 122f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            DisplayMode.DARK -> out.postConcat(scaleM(.6f, .6f, .6f))
            DisplayMode.LIGHT -> out.postConcat(
                cm(
                    .6f, 0f, 0f, 0f, 102f,
                    0f, .6f, 0f, 0f, 102f,
                    0f, 0f, .6f, 0f, 102f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            DisplayMode.GRAYSCALE -> out.postConcat(satM(0f))
            else -> Unit
        }
        return out
    }

    /** null یعنی هیچ تغییر رنگی لازم نیست (برای سبک‌ماندن رسم). */
    fun colorFilter(s: Settings): ColorMatrixColorFilter? {
        val identity = s.fxId == "none" || !fxBuilders.containsKey(s.fxId)
        if (identity && s.brightness == 0 && s.contrast == 100 && s.saturation == 100 &&
            (s.displayMode == DisplayMode.ORIGINAL || s.displayMode == DisplayMode.BLURRED)
        ) return null
        return ColorMatrixColorFilter(buildColorMatrix(s))
    }

    /** شعاع بلور (پیکسل) برای حالت «بلور»؛ فقط اندروید ۱۲+ اعمال می‌شود. */
    fun blurRadiusPx(s: Settings, density: Float): Float =
        if (s.displayMode == DisplayMode.BLURRED) 14f * density else 0f
}
