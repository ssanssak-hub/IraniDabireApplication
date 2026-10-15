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
 * دو دستهٔ مستقل وجود دارد:
 *  1) فونت‌های همراه برنامه (پوشهٔ assets/fonts): فونت پیش‌فرض برنامه که در بخش‌های زیادی استفاده می‌شود.
 *  2) فونت‌های کاربر (user_fonts در حافظهٔ خصوصی برنامه): فقط در «نوشتن روی عکس» و
 *     «ساخت فیلم و زیرنویس‌گذاری» اعمال می‌شوند و ظاهر بقیهٔ برنامه را تغییر نمی‌دهند.
 *
 * دو انتخاب جدا ذخیره می‌شود:
 *  - [getSelectedFontFile]: فونت عمومی برنامه (فقط از فونت‌های همراه برنامه). فقط از منوی اصلی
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
    fun listBundledFonts(context: Context): List<String> = try {
        context.assets.list(FONTS_DIR)
            ?.filter { isFontName(it) }
            ?.sortedBy { displayName(it).lowercase(Locale.ROOT) }
            ?: emptyList()
    } catch (_: Exception) {
        emptyList()
    }

    /** فونت‌هایی که کاربر خودش اضافه کرده است. */
    fun listCustomFonts(context: Context): List<String> =
        customDir(context).listFiles()
            ?.filter { it.isFile && isFontName(it.name) }
            ?.map { it.name }
            ?.sortedBy { displayName(it).lowercase(Locale.ROOT) }
            ?: emptyList()

    /** همهٔ فونت‌های قابل‌استفاده در استودیوها: ابتدا فونت‌های برنامه، بعد فونت‌های کاربر. */
    fun listAvailableFonts(context: Context): List<String> =
        (listBundledFonts(context) + listCustomFonts(context)).distinct()

    private fun customDir(context: Context): File =
        File(context.filesDir, CUSTOM_DIR).apply { mkdirs() }

    fun isCustomFont(context: Context, name: String): Boolean = File(customDir(context), name).isFile

    fun displayName(fileName: String): String =
        fileName.removePrefix("user_").substringBeforeLast(".")

    // ---------------------------------------------------------------------------------
    // انتخاب فونت
    // ---------------------------------------------------------------------------------

    fun getDefaultFontFile(context: Context): String? =
        listBundledFonts(context).firstOrNull() ?: listCustomFonts(context).firstOrNull()

    /** فونت عمومی کیبورد و بخش‌های اصلی برنامه: فقط فونت‌های همراه برنامه. */
    fun getSelectedFontFile(context: Context): String? {
        val bundled = listBundledFonts(context)
        val saved = prefs(context).getString(KEY_SELECTED_FONT, null)
        return if (saved != null && bundled.contains(saved)) saved else bundled.firstOrNull()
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

    /** ذخیرهٔ فونت عمومی برنامه؛ فقط فونت‌های همراه برنامه مجازند. */
    fun saveGlobalFontFile(context: Context, fileName: String) {
        if (!listBundledFonts(context).contains(fileName)) return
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
        isCustomFont(context, name) || listBundledFonts(context).contains(name)

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // ---------------------------------------------------------------------------------
    // ساخت Typeface و خواندن بایت‌ها
    // ---------------------------------------------------------------------------------

    fun createTypeface(context: Context, fileName: String?): Typeface {
        if (fileName.isNullOrBlank()) return Typeface.DEFAULT
        synchronized(typefaceCache) {
            typefaceCache[fileName]?.let { return it }
        }
        val created: Typeface = try {
            if (isCustomFont(context, fileName)) Typeface.createFromFile(File(customDir(context), fileName))
            else Typeface.createFromAsset(context.assets, "$FONTS_DIR/$fileName")
        } catch (_: Exception) {
            return Typeface.DEFAULT
        }
        synchronized(typefaceCache) { typefaceCache[fileName] = created }
        return created
    }

    fun readFontBytes(context: Context, fileName: String): ByteArray =
        if (isCustomFont(context, fileName)) File(customDir(context), fileName).readBytes()
        else context.assets.open("$FONTS_DIR/$fileName").use { it.readBytes() }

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
                ?: return ImportResult.Failure("فایل باز نشد")
            stream.use { importFont(context, name, it) }
        } catch (e: Exception) {
            ImportResult.Failure("خواندن فایل ممکن نشد")
        }
    }

    /** فونت را از یک فایل معمولی (مثلاً پوشهٔ فونت گوشی) به حافظهٔ برنامه کپی می‌کند. */
    fun importFont(context: Context, file: File): ImportResult = try {
        file.inputStream().use { importFont(context, file.name, it) }
    } catch (e: Exception) {
        ImportResult.Failure("خواندن فایل ممکن نشد")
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
                    if (total > MAX_FONT_BYTES) return ImportResult.Failure("حجم فایل فونت بیش از حد مجاز است")
                    out.write(buf, 0, n)
                }
            }
            if (total < 64) return ImportResult.Failure("فایل فونت خالی یا خراب است")

            val ext = detectFontExtension(tmp)
                ?: return ImportResult.Failure("فقط فایل‌های TTF، OTF یا TTC پشتیبانی می‌شوند")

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
            while (candidate.exists() && candidate.length() != tmp.length()) {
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
                return ImportResult.Failure("فایل فونت معتبر نیست یا اندروید نمی‌تواند آن را باز کند")
            }
            synchronized(typefaceCache) { typefaceCache.remove(candidate.name) }
            saveSelectedFontFile(context, candidate.name)
            return ImportResult.Success(candidate.name)
        } catch (e: Exception) {
            return ImportResult.Failure("افزودن فونت ناموفق بود")
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }

    /** سازگاری با کد قدیمی: افزودن با پیام Toast. */
    fun importFontFromUri(activity: Activity, uri: Uri): String? =
        when (val r = importFont(activity, uri)) {
            is ImportResult.Success -> {
                Toast.makeText(activity, "فونت اضافه شد. این فونت فقط در «نوشتن روی عکس» و «ساخت فیلم و زیرنویس‌گذاری» استفاده می‌شود.", Toast.LENGTH_LONG).show()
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
