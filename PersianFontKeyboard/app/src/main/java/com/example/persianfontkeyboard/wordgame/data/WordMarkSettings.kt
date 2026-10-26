package com.example.persianfontkeyboard.wordgame.data

import android.content.Context

/**
 * تنظیم «تیک واژه‌ها»: کاربر می‌تواند ثبت و نمایش تیک (درست ✓ / خطا ✗) را به‌کلی خاموش کند،
 * یا فقط برای بعضی بخش‌ها روشن بگذارد، یا فقط خطاها/درست‌ها را ببیند.
 * اگر یک بخش خاموش باشد، در آن بخش نه تیکی ثبت می‌شود و نه نمایش داده می‌شود.
 */
object WordMarkSettings {
    private const val PREFS = "word_mark_settings"

    /** بخش‌هایی که تیک ثبت می‌کنند. */
    const val SRC_GAME = "game"
    const val SRC_REVIEW = "review"
    const val SRC_DAILY = "daily"
    const val SRC_QUIZ = "quiz"
    const val SRC_DICT = "dict"

    class Source(val id: String, val title: String)

    val SOURCES: List<Source> = listOf(
        Source(SRC_GAME, "بازی واژگان"),
        Source(SRC_REVIEW, "کارت‌های مرور واژگان"),
        Source(SRC_DAILY, "واژهٔ روز"),
        Source(SRC_QUIZ, "کوییز و تمرین دبیره‌ها"),
        Source(SRC_DICT, "فرهنگ واژگان")
    )

    private fun p(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** کلید اصلی: ثبت و نمایش تیک‌ها (پیش‌فرض: روشن). */
    fun enabled(c: Context): Boolean = p(c).getBoolean("enabled", true)
    fun setEnabled(c: Context, v: Boolean) = p(c).edit().putBoolean("enabled", v).apply()

    fun sourceEnabled(c: Context, source: String): Boolean = p(c).getBoolean("src_$source", true)
    fun setSourceEnabled(c: Context, source: String, v: Boolean) =
        p(c).edit().putBoolean("src_$source", v).apply()

    fun showCorrect(c: Context): Boolean = p(c).getBoolean("show_correct", true)
    fun setShowCorrect(c: Context, v: Boolean) = p(c).edit().putBoolean("show_correct", v).apply()

    fun showWrong(c: Context): Boolean = p(c).getBoolean("show_wrong", true)
    fun setShowWrong(c: Context, v: Boolean) = p(c).edit().putBoolean("show_wrong", v).apply()

    /** آیا در این بخش تیک ثبت/نمایش شود؟ */
    fun isActive(c: Context, source: String): Boolean = enabled(c) && sourceEnabled(c, source)
}
