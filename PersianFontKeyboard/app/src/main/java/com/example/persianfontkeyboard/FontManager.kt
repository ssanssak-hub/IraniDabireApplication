package com.example.persianfontkeyboard

import android.app.Activity
import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.Locale

/**
 * مدیریت فونت‌ها.
 *
 * سه دستهٔ مستقل وجود دارد:
 *  1) فونت‌های همراه برنامه (پوشهٔ assets/fonts): فونت پیش‌فرض برنامه که در بخش‌های زیادی استفاده می‌شود.
 *     این فونت‌ها قابل حذف یا ویرایش نیستند. اگر نسخهٔ جدیدشان از مخزن دانلود شود، نسخهٔ رمزنگاری‌شده
 *     (SecureFontStore) به‌جای فایل داخل APK استفاده می‌شود و کاربر می‌تواند به نسخهٔ داخلی برگردد.
 *  2) فونت‌های دانلودشده از مخزن (SecureFontStore): همیشه رمزنگاری‌شده؛ کاربر نمی‌تواند ویرایش یا
 *     استخراجشان کند، فقط می‌تواند حذف یا (مثل فونت‌های همراه برنامه) به‌عنوان فونت پیش‌فرض انتخاب کند.
 *  3) فونت‌های کاربر (user_fonts در حافظهٔ خصوصی برنامه): فقط در «نوشتن روی عکس» و
 *     «ساخت فیلم و زیرنویس‌گذاری» اعمال می‌شوند و ظاهر بقیهٔ برنامه را تغییر نمی‌دهند.
 *
 * دو انتخاب جدا ذخیره می‌شود:
 *  - [getSelectedFontFile]: فونت عمومی برنامه (از فونت‌های همراه برنامه یا دانلودشده). فقط از منوی اصلی
 *    «افزودن و انتخاب فونت» تغییر می‌کند.
 *  - [getSelectedDesignFontFile]: فونت استودیوی عکس و فیلم/زیرنویس (می‌تواند فونت کاربر باشد).
 *    انتخاب فونت در این دو استودیو هرگز فونت عمومی برنامه را عوض نمی‌کند.
 */
object FontManager {
    private const val PREFS_NAME = "font_prefs"
    private const val KEY_SELECTED_FONT = "selected_font_file"
    private const val KEY_SELECTED_DESIGN_FONT = "selected_design_font_file"
    private const val FONTS_DIR = "fonts"
    private const val CUSTOM_DIR = "user_fonts"
    private const val MAX_FONT_BYTES = 60L * 1024L * 1024L

    /** برای سازگاری با کدهای قدیمی نگه داشته شده؛ دیگر استفاده نمی‌شود. */
    const val REQUEST_ADD_FONT = 7041

    private val typefaceCache = HashMap<String, Typeface>()

    // ---------------------------------------------------------------------------------
    // فهرست فونت‌ها
    // ---------------------------------------------------------------------------------

    fun isFontName(name: String): Boolean =
        name.endsWith(".ttf", true) || name.endsWith(".otf", true) || name.endsWith(".ttc", true)

    /** فونت‌های همراه برنامه (assets/fonts) به ترتیب نام. */
    /** فهرست فونت‌های داخل APK هیچ‌وقت هنگام اجرا عوض نمی‌شود؛ یک‌بار خوانده و نگه داشته می‌شود (assets.list کند است). */
    @Volatile
    private var bundledCache: List<String>? = null

    fun listBundledFonts(context: Context): List<String> {
        bundledCache?.let { return it }
        return try {
            val list = context.assets.list(FONTS_DIR)
                ?.filter { isFontName(it) }
                ?.sortedBy { displayName(it).lowercase(Locale.ROOT) }
                ?: emptyList()
            // نتیجهٔ خالی (احتمال خطا) نگه داشته نمی‌شود تا دفعهٔ بعد دوباره امتحان شود
            if (list.isNotEmpty()) bundledCache = list
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** فونت‌هایی که کاربر خودش اضافه کرده است. */
    fun listCustomFonts(context: Context): List<String> =
        customDir(context).listFiles()
            ?.filter { it.isFile && isFontName(it.name) }
            ?.map { it.name }
            ?.sortedBy { displayName(it).lowercase(Locale.ROOT) }
            ?: emptyList()

    /**
     * فونت‌های دانلودشده از مخزن که در فونت‌های همراه برنامه نیستند (فونت‌هایی که فقط نسخهٔ جدیدِ
     * یک فونت همراه برنامه‌اند، اینجا نمی‌آیند؛ آن‌ها جزو فونت‌های همراه برنامه می‌مانند).
     */
    fun listDownloadedFonts(context: Context): List<String> {
        val bundled = listBundledFonts(context)
        return SecureFontStore.list(context)
            .map { it.name }
            .filter { n -> isFontName(n) && bundled.none { b -> b.equals(n, ignoreCase = true) } }
            .sortedBy { displayName(it).lowercase(Locale.ROOT) }
    }

    /** نام دقیق فونت همراه برنامه که با این نام (بدون حساسیت به بزرگی/کوچکی) یکی است؛ وگرنه null. */
    fun bundledNameFor(context: Context, name: String): String? =
        listBundledFonts(context).firstOrNull { it.equals(name, ignoreCase = true) }

    fun isBundledName(context: Context, name: String): Boolean = bundledNameFor(context, name) != null

    fun isDownloadedFont(context: Context, name: String): Boolean =
        listDownloadedFonts(context).contains(name)

    /** آیا برای این فونت همراه برنامه، نسخهٔ جدیدتری دانلود و جایگزین شده است؟ */
    fun hasUpdatedBundledVersion(context: Context, name: String): Boolean {
        val b = bundledNameFor(context, name) ?: return false
        return SecureFontStore.has(context, b)
    }

    /** همهٔ فونت‌های قابل‌استفاده در استودیوها: ابتدا فونت‌های برنامه، بعد دانلودشده‌ها، بعد فونت‌های کاربر. */
    fun listAvailableFonts(context: Context): List<String> =
        (listBundledFonts(context) + listDownloadedFonts(context) + listCustomFonts(context)).distinct()

    private fun customDir(context: Context): File =
        File(context.filesDir, CUSTOM_DIR).apply { mkdirs() }

    fun isCustomFont(context: Context, name: String): Boolean = File(customDir(context), name).isFile

    fun displayName(fileName: String): String =
        fileName.removePrefix("user_").substringBeforeLast(".")

    // ---------------------------------------------------------------------------------
    // انتخاب فونت
    // ---------------------------------------------------------------------------------

    fun getDefaultFontFile(context: Context): String? =
        listBundledFonts(context).firstOrNull()
            ?: listDownloadedFonts(context).firstOrNull()
            ?: listCustomFonts(context).firstOrNull()

    /** فونت عمومی کیبورد و بخش‌های اصلی برنامه: فونت همراه برنامه یا فونت دانلودشده از مخزن. */
    fun getSelectedFontFile(context: Context): String? {
        val bundled = listBundledFonts(context)
        val saved = prefs(context).getString(KEY_SELECTED_FONT, null)
        if (saved != null) {
            if (bundled.contains(saved)) return saved
            if (listDownloadedFonts(context).contains(saved)) return saved
        }
        return bundled.firstOrNull() ?: listDownloadedFonts(context).firstOrNull()
    }

    /** فونت مستقل برای استودیوی عکس و استودیوی فیلم/زیرنویس. اگر فونت ذخیره‌شده حذف شده باشد، فونت پیش‌فرض برمی‌گردد. */
    fun getSelectedDesignFontFile(context: Context): String? {
        val saved = prefs(context).getString(KEY_SELECTED_DESIGN_FONT, null)
        if (saved != null && fontExists(context, saved)) return saved
        return getSelectedFontFile(context)
    }

    /**
     * ذخیرهٔ فونت انتخابی استودیوها (عکس و فیلم/زیرنویس).
     * این تابع عمداً فونت عمومی برنامه را تغییر نمی‌دهد.
     */
    fun saveSelectedFontFile(context: Context, fileName: String) {
        if (!fontExists(context, fileName)) return
        prefs(context).edit().putString(KEY_SELECTED_DESIGN_FONT, fileName).apply()
    }

    /** ذخیرهٔ فونت عمومی برنامه؛ فقط فونت‌های همراه برنامه یا دانلودشده از مخزن مجازند. */
    fun saveGlobalFontFile(context: Context, fileName: String) {
        if (!listBundledFonts(context).contains(fileName) && !listDownloadedFonts(context).contains(fileName)) return
        prefs(context).edit()
            .putString(KEY_SELECTED_FONT, fileName)
            .putString(KEY_SELECTED_DESIGN_FONT, fileName)
            .apply()
    }

    /** مقدار خامِ فونت‌های انتخاب‌شده (عمومی و استودیو)؛ فقط برای برگرداندن بعد از انتخابی که نباید آن‌ها را عوض کند. */
    class FontSelectionSnapshot(val global: String?, val design: String?)

    fun snapshotSelection(context: Context): FontSelectionSnapshot =
        FontSelectionSnapshot(
            prefs(context).getString(KEY_SELECTED_FONT, null),
            prefs(context).getString(KEY_SELECTED_DESIGN_FONT, null)
        )

    fun restoreSelection(context: Context, snapshot: FontSelectionSnapshot) {
        prefs(context).edit().apply {
            if (snapshot.global == null) remove(KEY_SELECTED_FONT) else putString(KEY_SELECTED_FONT, snapshot.global)
            if (snapshot.design == null) remove(KEY_SELECTED_DESIGN_FONT) else putString(KEY_SELECTED_DESIGN_FONT, snapshot.design)
        }.apply()
    }

    private fun fontExists(context: Context, name: String): Boolean =
        isCustomFont(context, name) ||
            listBundledFonts(context).contains(name) ||
            listDownloadedFonts(context).contains(name)

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // ---------------------------------------------------------------------------------
    // ساخت Typeface و خواندن بایت‌ها
    // ---------------------------------------------------------------------------------

    fun createTypeface(context: Context, fileName: String?): Typeface =
        createTypefaceOrNull(context, fileName) ?: Typeface.DEFAULT

    /**
     * مثل [createTypeface] ولی در شکست null می‌دهد (برای حلقه‌های «فونت بعدی را امتحان کن»).
     * ترتیب منبع: فونت کاربر ← فونت رمزنگاری‌شدهٔ دانلودی (یا نسخهٔ به‌روزشدهٔ فونت داخلی) ← فایل داخل APK.
     */
    fun createTypefaceOrNull(context: Context, fileName: String?): Typeface? {
        if (fileName.isNullOrBlank()) return null
        synchronized(typefaceCache) {
            typefaceCache[fileName]?.let { return it }
        }
        val created: Typeface? = try {
            when {
                isCustomFont(context, fileName) -> Typeface.createFromFile(File(customDir(context), fileName))
                SecureFontStore.has(context, fileName) -> SecureFontStore.typeface(context, fileName)
                else -> Typeface.createFromAsset(context.assets, "$FONTS_DIR/$fileName")
            }
        } catch (_: Exception) {
            null
        }
        if (created == null) return null
        synchronized(typefaceCache) { typefaceCache[fileName] = created }
        return created
    }

    /** بایت‌های فونت (برای خواندن حروف پشتیبانی‌شده، FFmpeg و ...). فونت دانلودی فقط در حافظه رمزگشایی می‌شود. */
    fun readFontBytes(context: Context, fileName: String): ByteArray =
        when {
            isCustomFont(context, fileName) -> File(customDir(context), fileName).readBytes()
            SecureFontStore.has(context, fileName) -> SecureFontStore.readBytes(context, fileName)
            else -> context.assets.open("$FONTS_DIR/$fileName").use { it.readBytes() }
        }

    /** بعد از نصب/آپدیت/حذف فونت صدا زده می‌شود تا Typefaceٔ قدیمیِ درون حافظه دور ریخته شود. */
    fun evictTypeface(fileName: String) {
        synchronized(typefaceCache) {
            val stale = typefaceCache.keys.filter { k -> k.equals(fileName, ignoreCase = true) }
            for (k in stale) typefaceCache.remove(k)
        }
        SecureFontStore.evict(fileName)
    }

    /** با هر نصب/آپدیتِ فونت عوض می‌شود؛ صفحه‌ها با مقایسهٔ آن می‌فهمند فونت را دوباره بارگذاری کنند. */
    fun fontStamp(context: Context, fileName: String?): Long {
        if (fileName.isNullOrBlank()) return 0L
        return SecureFontStore.get(context, fileName)?.installedAt ?: 0L
    }

    // ---------------------------------------------------------------------------------
    // افزودن و حذف فونت کاربر
    // ---------------------------------------------------------------------------------

    sealed class ImportResult {
        data class Success(val fileName: String) : ImportResult()
        data class Failure(val message: String) : ImportResult()
    }

    /** نام نمایشی فایل در یک Uri (می‌تواند null باشد). */
    fun queryDisplayName(context: Context, uri: Uri): String? = try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: uri.lastPathSegment?.substringAfterLast('/')
    } catch (_: Exception) {
        uri.lastPathSegment?.substringAfterLast('/')
    }

    /** فونت را از یک Uri (مثلاً انتخاب‌گر فایل) به حافظهٔ برنامه کپی می‌کند. */
    fun importFont(context: Context, uri: Uri): ImportResult {
        val name = queryDisplayName(context, uri) ?: "font"
        return try {
            val stream = context.contentResolver.openInputStream(uri)
                ?: return ImportResult.Failure(AppLang.t("فایل باز نشد", "The file couldn't be opened"))
            stream.use { importFont(context, name, it) }
        } catch (e: Exception) {
            ImportResult.Failure(AppLang.t("خواندن فایل ممکن نشد", "Reading the file wasn't possible"))
        }
    }

    /** فونت را از یک فایل معمولی (مثلاً پوشهٔ فونت گوشی) به حافظهٔ برنامه کپی می‌کند. */
    fun importFont(context: Context, file: File): ImportResult = try {
        file.inputStream().use { importFont(context, file.name, it) }
    } catch (e: Exception) {
        ImportResult.Failure(AppLang.t("خواندن فایل ممکن نشد", "Reading the file wasn't possible"))
    }

    /**
     * هستهٔ افزودن: داده در یک فایل موقت نوشته، اعتبارسنجی و سپس با نام یکتا ذخیره می‌شود،
     * تا فایل خراب هیچ‌وقت در فهرست فونت‌ها نماند. فونت جدید به‌عنوان فونت استودیوها انتخاب می‌شود.
     */
    fun importFont(context: Context, displayFileName: String, input: InputStream): ImportResult {
        val dir = customDir(context)
        val tmp = File(dir, "import_${System.nanoTime()}.tmp")
        try {
            var total = 0L
            FileOutputStream(tmp).use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > MAX_FONT_BYTES) return ImportResult.Failure(AppLang.t("حجم فایل فونت بیش از حد مجاز است", "The font file is larger than allowed"))
                    out.write(buf, 0, n)
                }
            }
            if (total < 64) return ImportResult.Failure(AppLang.t("فایل فونت خالی یا خراب است", "The font file is empty or corrupt"))

            val ext = detectFontExtension(tmp)
                ?: return ImportResult.Failure(AppLang.t("فقط فایل‌های TTF، OTF یا TTC پشتیبانی می‌شوند", "Only TTF, OTF or TTC files are supported"))

            val base = displayFileName.substringBeforeLast('.', displayFileName)
                .replace(Regex("[^\\p{L}\\p{N}._ -]"), "_")
                .replace(' ', '_')
                .trim('_', '.', ' ')
                .take(60)
                .ifBlank { "font" }
            val stem = if (base.startsWith("user_")) base else "user_$base"

            // اگر فونتی با همین نام و همین حجم هست، همان را استفاده می‌کنیم (تکرار ساخته نشود).
            var candidate = File(dir, "$stem.$ext")
            var counter = 2
            // هم‌حجم بودن کافی نیست؛ محتوا هم باید یکی باشد وگرنه فونت تازه بی‌صدا دور ریخته می‌شود
            while (candidate.exists() &&
                (candidate.length() != tmp.length() || !candidate.readBytes().contentEquals(tmp.readBytes()))
            ) {
                candidate = File(dir, "${stem}_$counter.$ext")
                counter++
            }
            if (!candidate.exists()) {
                if (!tmp.renameTo(candidate)) {
                    tmp.copyTo(candidate, overwrite = true)
                }
            }

            val tf = try { Typeface.createFromFile(candidate) } catch (_: Exception) { null }
            if (tf == null || tf === Typeface.DEFAULT) {
                candidate.delete()
                return ImportResult.Failure(AppLang.t("فایل فونت معتبر نیست یا اندروید نمی‌تواند آن را باز کند", "The font file isn't valid or Android can't open it"))
            }
            synchronized(typefaceCache) { typefaceCache.remove(candidate.name) }
            saveSelectedFontFile(context, candidate.name)
            return ImportResult.Success(candidate.name)
        } catch (e: Exception) {
            return ImportResult.Failure(AppLang.t("افزودن فونت ناموفق بود", "Adding the font failed"))
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }

    /** سازگاری با کد قدیمی: افزودن با پیام Toast. */
    fun importFontFromUri(activity: Activity, uri: Uri): String? =
        when (val r = importFont(activity, uri)) {
            is ImportResult.Success -> {
                Toast.makeText(activity, AppLang.t("فونت اضافه شد. این فونت فقط در «نوشتن روی عکس» و «ساخت فیلم و زیرنویس‌گذاری» استفاده می‌شود.", "Font added. This font is only used in “Write on Image” and “Video and subtitle making”."), Toast.LENGTH_LONG).show()
                r.fileName
            }
            is ImportResult.Failure -> {
                Toast.makeText(activity, r.message, Toast.LENGTH_LONG).show()
                null
            }
        }

    /** نوع فونت را از روی چهار بایت اول فایل تشخیص می‌دهد (نه از روی نام فایل). */
    private fun detectFontExtension(file: File): String? {
        val head = ByteArray(4)
        file.inputStream().use { if (it.read(head) < 4) return null }
        val tag = String(head, Charsets.ISO_8859_1)
        return when {
            head[0].toInt() == 0 && head[1].toInt() == 1 && head[2].toInt() == 0 && head[3].toInt() == 0 -> "ttf"
            tag == "true" -> "ttf"
            tag == "OTTO" -> "otf"
            tag == "ttcf" -> "ttc"
            else -> null
        }
    }

    /**
     * حذف فونت کاربر. فونت‌های همراه برنامه قابل حذف نیستند.
     * اگر فونت حذف‌شده، فونت انتخاب‌شدهٔ استودیوها بود، انتخاب خودکار به فونت پیش‌فرض برمی‌گردد.
     */
    fun deleteCustomFont(context: Context, fileName: String): Boolean {
        val f = File(customDir(context), fileName)
        if (!f.isFile) return false
        val ok = f.delete()
        if (ok) {
            synchronized(typefaceCache) { typefaceCache.remove(fileName) }
            val p = prefs(context)
            if (p.getString(KEY_SELECTED_DESIGN_FONT, null) == fileName) {
                p.edit().remove(KEY_SELECTED_DESIGN_FONT).apply()
            }
        }
        return ok
    }

    /**
     * حذف فونت دانلودشده. فونت‌های همراه برنامه هرگز با این تابع حذف نمی‌شوند (false برمی‌گردد).
     * اگر فونت حذف‌شده، فونت انتخابی بود، انتخاب خودکار به فونت پیش‌فرض برمی‌گردد.
     */
    fun deleteDownloadedFont(context: Context, fileName: String): Boolean {
        if (isBundledName(context, fileName)) return false
        val removed = SecureFontStore.delete(context, fileName)
        if (removed) {
            evictTypeface(fileName)
            val p = prefs(context)
            val e = p.edit()
            if (p.getString(KEY_SELECTED_FONT, null).equals(fileName, ignoreCase = true)) e.remove(KEY_SELECTED_FONT)
            if (p.getString(KEY_SELECTED_DESIGN_FONT, null).equals(fileName, ignoreCase = true)) e.remove(KEY_SELECTED_DESIGN_FONT)
            e.apply()
        }
        return removed
    }

    /**
     * برای فونت همراه برنامه: نسخهٔ دانلودشده را کنار می‌گذارد و به نسخهٔ داخل APK برمی‌گردد.
     * خود فونت همراه برنامه حذف نمی‌شود (اصلاً قابل‌حذف نیست).
     */
    fun revertToBundledVersion(context: Context, fileName: String): Boolean {
        val bundledName = bundledNameFor(context, fileName) ?: return false
        val removed = SecureFontStore.delete(context, bundledName)
        if (removed) evictTypeface(bundledName)
        return removed
    }

    // ---------------------------------------------------------------------------------
    // پنجرهٔ انتخاب فونت
    // ---------------------------------------------------------------------------------

    /**
     * پنجرهٔ «افزودن و انتخاب فونت».
     * @param forApp true فقط برای منوی اصلی برنامه: انتخاب یک فونت همراه برنامه، فونت عمومی برنامه را هم عوض می‌کند.
     *               در استودیوهای عکس و فیلم/زیرنویس false است و فونت عمومی هرگز تغییر نمی‌کند.
     * @param onFontSelected بعد از انتخاب، افزودن یا حذف فونتِ انتخاب‌شده با نام فایل فونت فعلی صدا زده می‌شود.
     */
    fun showFontPickerDialog(activity: Activity, forApp: Boolean = false, onFontSelected: (String) -> Unit) {
        FontPickerDialog.show(activity, forApp, onFontSelected)
    }
}
