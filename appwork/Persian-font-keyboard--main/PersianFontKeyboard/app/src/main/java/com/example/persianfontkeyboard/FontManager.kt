package com.example.persianfontkeyboard

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.widget.ListView
import android.widget.Toast

/**
 * صاحب اپلیکیشن فایل‌های فونت (.ttf / .otf) را داخل پوشه‌ی assets/fonts می‌گذارد؛
 * این کلاس بدون نیاز به تغییر کد، خودش آن‌ها را در برنامه لیست می‌کند (دقیقاً
 * مثل منطق تشخیص خودکار کاراکترهای فونت که در FontUnicodeReader وجود دارد).
 */
object FontManager {

    private const val PREFS_NAME = "font_prefs"
    private const val KEY_SELECTED_FONT = "selected_font_file"
    private const val FONTS_DIR = "fonts"

    /** این نام فایل باید همیشه در پوشه‌ی fonts وجود داشته باشد */
    const val DEFAULT_FONT_FILE = "irani_dabir.ttf"

    fun listAvailableFonts(context: Context): List<String> {
        return try {
            context.assets.list(FONTS_DIR)
                ?.filter { it.endsWith(".ttf", ignoreCase = true) || it.endsWith(".otf", ignoreCase = true) }
                ?.sortedWith(compareBy { if (it == DEFAULT_FONT_FILE) "" else displayName(it) })
                ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun displayName(fileName: String): String {
        val base = fileName.substringBeforeLast(".")
        return if (fileName == DEFAULT_FONT_FILE) "$base (پیش‌فرض)" else base
    }

    /** فونت ذخیره‌شده‌ی کاربر را برمی‌گرداند؛ اگر آن فایل دیگر وجود نداشت، به پیش‌فرض برمی‌گردد */
    fun getSelectedFontFile(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_SELECTED_FONT, DEFAULT_FONT_FILE) ?: DEFAULT_FONT_FILE
        val available = listAvailableFonts(context)
        return if (available.contains(saved)) saved else DEFAULT_FONT_FILE
    }

    fun saveSelectedFontFile(context: Context, fileName: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SELECTED_FONT, fileName)
            .apply()
    }

    /** لیست فونت‌ها را نشان می‌دهد؛ هر گزینه با فونت خودش پیش‌نمایش داده می‌شود */
    fun showFontPickerDialog(activity: Activity, onFontSelected: (String) -> Unit) {
        val fonts = listAvailableFonts(activity)
        if (fonts.isEmpty()) {
            Toast.makeText(activity, "هیچ فونتی در پوشه‌ی fonts پیدا نشد", Toast.LENGTH_SHORT).show()
            return
        }

        val currentFile = getSelectedFontFile(activity)
        val listView = ListView(activity)
        val adapter = FontListAdapter(activity, fonts, currentFile)
        listView.adapter = adapter

        val dialog = AlertDialog.Builder(activity)
            .setTitle("انتخاب فونت")
            .setView(listView)
            .setNegativeButton("انصراف", null)
            .create()

        listView.setOnItemClickListener { _, _, position, _ ->
            val chosen = fonts[position]
            saveSelectedFontFile(activity, chosen)
            onFontSelected(chosen)
            dialog.dismiss()
        }

        dialog.show()
    }
}
