package com.example.persianfontkeyboard

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.widget.ListView
import android.widget.Toast

/**
 * مدیریت فونت‌های موجود در assets/fonts
 *
 * هیچ نام فونت خاصی در کد هاردکد نشده است.
 * اولین فونت موجود در لیست، به‌عنوان فونت پیش‌فرض استفاده می‌شود.
 */
object FontManager {

    private const val PREFS_NAME = "font_prefs"
    private const val KEY_SELECTED_FONT = "selected_font_file"
    private const val FONTS_DIR = "fonts"

    /**
     * تمام فونت‌های موجود در assets/fonts را پیدا می‌کند.
     * فرمت‌های پشتیبانی‌شده:
     * .ttf
     * .otf
     * .ttc
     */
    fun listAvailableFonts(context: Context): List<String> {
        return try {
            context.assets.list(FONTS_DIR)
                ?.filter {
                    it.endsWith(".ttf", ignoreCase = true) ||
                    it.endsWith(".otf", ignoreCase = true) ||
                    it.endsWith(".ttc", ignoreCase = true)
                }
                ?.sortedBy { displayName(it).lowercase() }
                ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    /**
     * اولین فونت موجود را به‌عنوان فونت پیش‌فرض برمی‌گرداند.
     *
     * بنابراین اگر نام فونت عوض شود، تا زمانی که فایل فونت
     * داخل assets/fonts باقی باشد، برنامه همچنان کار می‌کند.
     */
    fun getDefaultFontFile(context: Context): String? {
        return listAvailableFonts(context).firstOrNull()
    }

    fun displayName(fileName: String): String {
        return fileName.substringBeforeLast(".")
    }

    /**
     * فونت انتخاب‌شده توسط کاربر را برمی‌گرداند.
     *
     * اگر فونت قبلی حذف یا تغییرنام داده شده باشد،
     * اولین فونت موجود به‌عنوان فونت پیش‌فرض انتخاب می‌شود.
     */
    fun getSelectedFontFile(context: Context): String? {
        val available = listAvailableFonts(context)

        if (available.isEmpty()) {
            return null
        }

        val prefs = context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE
        )

        val saved = prefs.getString(KEY_SELECTED_FONT, null)

        return if (saved != null && available.contains(saved)) {
            saved
        } else {
            available.first()
        }
    }

    fun saveSelectedFontFile(
        context: Context,
        fileName: String
    ) {
        context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE
        )
            .edit()
            .putString(KEY_SELECTED_FONT, fileName)
            .apply()
    }

    /**
     * نمایش پنجره انتخاب فونت
     */
    fun showFontPickerDialog(
        activity: Activity,
        onFontSelected: (String) -> Unit
    ) {
        val fonts = listAvailableFonts(activity)

        if (fonts.isEmpty()) {
            Toast.makeText(
                activity,
                "هیچ فونتی در پوشه‌ی fonts پیدا نشد",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val currentFile = getSelectedFontFile(activity) ?: fonts.first()

        val listView = ListView(activity)
        val adapter = FontListAdapter(
            activity,
            fonts,
            currentFile
        )

        listView.adapter = adapter

        val dialog = AlertDialog.Builder(activity)
            .setTitle("انتخاب فونت")
            .setView(listView)
            .setNegativeButton("انصراف", null)
            .create()

        listView.setOnItemClickListener { _, _, position, _ ->
            val chosen = fonts[position]

            saveSelectedFontFile(
                activity,
                chosen
            )

            onFontSelected(chosen)

            dialog.dismiss()
        }

        dialog.show()
    }
}
