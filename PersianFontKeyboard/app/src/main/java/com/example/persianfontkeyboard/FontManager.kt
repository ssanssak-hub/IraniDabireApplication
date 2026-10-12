package com.example.persianfontkeyboard

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.ListView
import android.widget.Toast
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/**
 * فونت‌های پیش‌فرض برنامه و فونت‌های واردشده توسط کاربر.
 * فونت‌های سفارشی فقط برای ویرایش عکس و ساخت فیلم/زیرنویس استفاده می‌شوند؛
 * فونت رابط کاربری و سایر بخش‌های برنامه تغییر نمی‌کند.
 */
object FontManager {
    private const val PREFS_NAME = "font_prefs"
    private const val KEY_SELECTED_FONT = "selected_font_file"
    private const val KEY_SELECTED_DESIGN_FONT = "selected_design_font_file"
    private const val FONTS_DIR = "fonts"
    private const val CUSTOM_DIR = "user_fonts"
    const val REQUEST_ADD_FONT = 7041

    fun listAvailableFonts(context: Context): List<String> {
        val bundled = try {
            context.assets.list(FONTS_DIR)?.filter(::isFontName)?.sortedBy { displayName(it).lowercase(Locale.ROOT) } ?: emptyList()
        } catch (_: Exception) { emptyList() }
        val custom = customDir(context).listFiles()?.filter { it.isFile && isFontName(it.name) }?.map { it.name } ?: emptyList()
        return (bundled + custom).distinct()
    }

    private fun isFontName(name: String): Boolean =
        name.endsWith(".ttf", true) || name.endsWith(".otf", true) || name.endsWith(".ttc", true)

    private fun customDir(context: Context) = File(context.filesDir, CUSTOM_DIR).apply { mkdirs() }
    fun isCustomFont(context: Context, name: String): Boolean = File(customDir(context), name).isFile

    fun displayName(fileName: String): String =
        fileName.removePrefix("user_").substringBeforeLast(".")

    fun getDefaultFontFile(context: Context): String? =
        listAvailableFonts(context).firstOrNull { !isCustomFont(context, it) } ?: listAvailableFonts(context).firstOrNull()

    /** فونت عمومی کیبورد اصلی: فقط فونت‌های همراه اپلیکیشن. */
    fun getSelectedFontFile(context: Context): String? {
        val bundled = try {
            context.assets.list(FONTS_DIR)?.filter(::isFontName)?.sortedBy { displayName(it).lowercase(Locale.ROOT) } ?: emptyList()
        } catch (_: Exception) { emptyList() }
        val saved = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_SELECTED_FONT, null)
        return if (saved != null && bundled.contains(saved)) saved else bundled.firstOrNull()
    }

    /** فونت مستقل برای استودیوی عکس و استودیوی فیلم/زیرنویس. */
    fun getSelectedDesignFontFile(context: Context): String? {
        val fonts = listAvailableFonts(context)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_SELECTED_DESIGN_FONT, null)
        return if (saved != null && fonts.contains(saved)) saved else getSelectedFontFile(context)
    }

    fun saveSelectedFontFile(context: Context, fileName: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_SELECTED_DESIGN_FONT, fileName)
        if (!isCustomFont(context, fileName)) prefs.putString(KEY_SELECTED_FONT, fileName)
        prefs.apply()
    }

    fun createTypeface(context: Context, fileName: String?): android.graphics.Typeface {
        if (fileName.isNullOrBlank()) return android.graphics.Typeface.DEFAULT
        return try {
            if (isCustomFont(context, fileName)) android.graphics.Typeface.createFromFile(File(customDir(context), fileName))
            else android.graphics.Typeface.createFromAsset(context.assets, "$FONTS_DIR/$fileName")
        } catch (_: Exception) { android.graphics.Typeface.DEFAULT }
    }

    fun readFontBytes(context: Context, fileName: String): ByteArray {
        return if (isCustomFont(context, fileName)) File(customDir(context), fileName).readBytes()
        else context.assets.open("$FONTS_DIR/$fileName").use { it.readBytes() }
    }

    fun importFontFromUri(activity: Activity, uri: Uri): String? {
        return try {
            val displayName = activity.contentResolver.query(uri, null, null, null, null)?.use { c ->
                val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (i >= 0 && c.moveToFirst()) c.getString(i) else null
            } ?: "custom_font.ttf"
            if (!isFontName(displayName)) {
                Toast.makeText(activity, "فقط فایل‌های TTF، OTF یا TTC پشتیبانی می‌شوند", Toast.LENGTH_LONG).show()
                return null
            }
            val safeName = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_").let {
                if (it.startsWith("user_")) it else "user_$it"
            }
            val out = File(customDir(activity), safeName)
            activity.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(out).use { output -> input.copyTo(output) }
            } ?: return null
            // اعتبارسنجی اولیه: Android باید بتواند فایل را به‌عنوان Typeface باز کند.
            android.graphics.Typeface.createFromFile(out)
            saveSelectedFontFile(activity, safeName)
            Toast.makeText(activity, "فونت اضافه شد. این فونت فقط در «نوشتن روی عکس» و «ساخت فیلم و زیرنویس‌گذاری» استفاده می‌شود.", Toast.LENGTH_LONG).show()
            safeName
        } catch (e: Exception) {
            Toast.makeText(activity, "افزودن فونت ناموفق بود؛ فایل فونت معتبر نیست", Toast.LENGTH_LONG).show()
            null
        }
    }

    fun showFontPickerDialog(activity: Activity, onFontSelected: (String) -> Unit) {
        val fonts = listAvailableFonts(activity)
        val currentFile = getSelectedDesignFontFile(activity) ?: fonts.firstOrNull().orEmpty()
        val listView = ListView(activity)
        listView.adapter = FontListAdapter(activity, fonts, currentFile)
        val dialog = AlertDialog.Builder(activity)
            .setTitle("افزودن و انتخاب فونت")
            .setView(listView)
            .setPositiveButton("افزودن فونت از گوشی") { _, _ ->
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                    putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("font/ttf", "font/otf", "application/x-font-ttf", "application/octet-stream"))
                }
                activity.startActivityForResult(intent, REQUEST_ADD_FONT)
            }
            .setNeutralButton("راهنما") { _, _ ->
                AlertDialog.Builder(activity)
                    .setMessage("فونت‌های اضافه‌شده فقط در بخش «نوشتن روی عکس» و «ساخت فیلم و زیرنویس‌گذاری» اعمال می‌شوند و ظاهر کل اپلیکیشن را تغییر نمی‌دهند.")
                    .setPositiveButton("متوجه شدم", null).show()
            }
            .setNegativeButton("بستن", null).create()
        listView.setOnItemClickListener { _, _, position, _ ->
            val chosen = fonts[position]
            saveSelectedFontFile(activity, chosen)
            onFontSelected(chosen)
            dialog.dismiss()
        }
        dialog.show()
    }
}
