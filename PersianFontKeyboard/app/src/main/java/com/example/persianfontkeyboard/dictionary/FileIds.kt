package com.example.persianfontkeyboard.dictionary

import android.content.Context
import java.util.UUID

/**
 * شناسهٔ غیرقابل‌تغییر فایل (fileId، یک UUID) برای هر دیکشنریِ قابل‌اشتراک (پارت ۳).
 *  - در اولین خروجی ساخته می‌شود و از آن به بعد هرگز عوض نمی‌شود.
 *  - داخل هر فایل JSON/SQLite (meta.fileId) نوشته می‌شود و با ورود فایل، همراه دیکشنری می‌ماند؛
 *    پس مالکیتِ ثبت‌شده در Firestore (authorId) به خود فایل وصل است نه به نامش.
 *  - همین شناسه، نام سند در کالکشن dictionaries است.
 */
object FileIds {
    private const val PREFS = "dictionary_file_ids"
    private val UUID_RE = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun get(c: Context, localId: String): String? = prefs(c).getString("id_$localId", null)

    @Synchronized
    fun getOrCreate(c: Context, localId: String): String =
        get(c, localId) ?: UUID.randomUUID().toString().also {
            prefs(c).edit().putString("id_$localId", it).apply()
        }

    /**
     * هنگام ورود فایل: شناسهٔ داخل فایل را به دیکشنری محلی می‌دهد، فقط اگر هنوز شناسه‌ای نداشته باشد
     * (ادغام/جایگزینی در دیکشنری خودمان شناسهٔ خودمان را نگه می‌دارد). مقدار نامعتبر نادیده گرفته می‌شود.
     */
    @Synchronized
    fun adopt(c: Context, localId: String, fileId: String?) {
        if (get(c, localId) != null) return
        val id = fileId?.trim()?.lowercase()?.takeIf { UUID_RE.matches(it) } ?: return
        prefs(c).edit().putString("id_$localId", id).apply()
    }

    fun isPublished(c: Context, localId: String): Boolean = prefs(c).getBoolean("pub_$localId", false)

    fun setPublished(c: Context, localId: String, value: Boolean) {
        prefs(c).edit().putBoolean("pub_$localId", value).apply()
    }
}
