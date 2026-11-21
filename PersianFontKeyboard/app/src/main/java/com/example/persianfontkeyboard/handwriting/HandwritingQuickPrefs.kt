package com.example.persianfontkeyboard.handwriting

import android.content.Context

/**
 * فعال/غیرفعال بودن هر «دست‌خط سریع ذخیره‌شده».
 * دست‌خطِ غیرفعال در فهرست می‌ماند، ولی برای پیشنهاد واژه (کادر نوشتن، قلم نوری، ویرایشگر)
 * و پنجرهٔ انتخاب دست‌خط سریع به کار نمی‌رود. به‌صورت پیش‌فرض همه فعال‌اند.
 * (شناسه‌های غیرفعال در SharedPreferences نگه داشته می‌شود؛ نیازی به تغییر پایگاه‌داده نیست.)
 */
object HandwritingQuickPrefs {
    private const val FILE = "hw_quick_prefs"
    private const val KEY_DISABLED = "disabled_ids"

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun disabledIds(ctx: Context): Set<String> =
        prefs(ctx).getStringSet(KEY_DISABLED, emptySet())?.toSet() ?: emptySet()

    fun isEnabled(ctx: Context, id: String): Boolean = id !in disabledIds(ctx)

    fun setEnabled(ctx: Context, id: String, enabled: Boolean) {
        val set = disabledIds(ctx).toMutableSet()
        if (enabled) set.remove(id) else set.add(id)
        prefs(ctx).edit().putStringSet(KEY_DISABLED, set).apply()
    }

    /** شناسه‌های ماندهٔ غیرفعال که دیگر دست‌خطی ندارند (حذف‌شده‌ها) را پاک می‌کند. */
    fun prune(ctx: Context, existingIds: Collection<String>) {
        val cur = disabledIds(ctx)
        val keep = cur.intersect(existingIds.toSet())
        if (keep.size != cur.size) prefs(ctx).edit().putStringSet(KEY_DISABLED, keep).apply()
    }
}
