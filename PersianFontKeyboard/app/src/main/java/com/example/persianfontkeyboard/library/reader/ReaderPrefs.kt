package com.example.persianfontkeyboard.library.reader

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** تنظیمات خواننده: مخفی‌شدن خودکار نوار ابزار و حالت تمام‌صفحه (ماندگار). */
@Singleton
class ReaderPrefs @Inject constructor(@ApplicationContext ctx: Context) {
    private val sp = ctx.getSharedPreferences("pdf_reader_prefs", Context.MODE_PRIVATE)

    var autoHide: Boolean
        get() = sp.getBoolean(KEY_AUTO_HIDE, true)
        set(v) { sp.edit().putBoolean(KEY_AUTO_HIDE, v).apply() }

    var fullScreen: Boolean
        get() = sp.getBoolean(KEY_FULL, false)
        set(v) { sp.edit().putBoolean(KEY_FULL, v).apply() }

    private companion object {
        const val KEY_AUTO_HIDE = "auto_hide_bars"
        const val KEY_FULL = "full_screen"
    }
}
