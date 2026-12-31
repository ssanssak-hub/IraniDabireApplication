package com.example.persianfontkeyboard

/** نام فایل امن برای پروژه‌های «استودیو ویرایش نگاره». */
object ImageProjectNames {
    const val EXT = ".irproj"
    const val DRAFT = "_draft"

    fun sanitize(raw: String, fallback: String): String {
        val clean = raw.replace(Regex("[\\\\/:*?\"<>|\\x00-\\x1F]"), "_").trim().trimStart('.').take(60).trim()
        return when {
            clean.isEmpty() -> fallback
            clean == DRAFT -> clean + "_"
            else -> clean
        }
    }
}
