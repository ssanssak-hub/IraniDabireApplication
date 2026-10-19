package com.example.persianfontkeyboard.dictionary

/**
 * حالت‌های مدیریت صدا هنگام خروجی گرفتن از دیکشنری (پارت ۱).
 * فقط قالب‌هایی که از صدا پشتیبانی می‌کنند (JSON و SQLite) این گزینه‌ها را به کاربر نشان می‌دهند.
 */
enum class AudioMode(val title: String, val description: String) {
    /** تلفظ هر واژه (Base64 / BLOB) داخل خود فایل خروجی قرار می‌گیرد. */
    EMBEDDED(
        "افزودن تلفظ واژگان به فایل خروجی",
        "یک فایل کامل و مستقل؛ صدای هر واژه داخل همان فایل ذخیره می‌شود."
    ),

    /** فایل خروجی بدون صدا ساخته می‌شود و فایل‌های صوتی جداگانه کنارش ذخیره/ارسال می‌شوند. */
    SEPARATE(
        "فایل بدون تلفظ + فایل‌های صوتی مجزا",
        "فایل دیکشنری سبک می‌ماند و صدای واژه‌ها به‌صورت فایل‌های جدا ساخته می‌شود."
    ),

    /** هیچ داده یا اشاره‌ای به صدا در خروجی نیست. */
    NONE(
        "کاملاً بدون صدا",
        "فقط متن واژه‌ها؛ هیچ صدا و لینک صوتی در خروجی نمی‌آید."
    )
}

/** قالب‌های خروجی دیکشنری و اینکه هرکدام از صدا پشتیبانی می‌کنند یا نه. */
enum class ExportFormat(val ext: String, val mime: String, val supportsAudio: Boolean) {
    JSON("json", "application/json", true),
    SQLITE("sqlite", "application/x-sqlite3", true),
    CSV("csv", "text/csv", false),
    PDF("pdf", "application/pdf", false),
    TEXT("txt", "text/plain", false);

    companion object {
        /** کلیدهای DictionaryShare.FMT_* را به ExportFormat تبدیل می‌کند. */
        fun fromShareKey(key: String): ExportFormat? = when (key) {
            DictionaryShare.FMT_JSON -> JSON
            DictionaryShare.FMT_SQLITE -> SQLITE
            DictionaryShare.FMT_CSV -> CSV
            DictionaryShare.FMT_PDF -> PDF
            DictionaryShare.FMT_TEXT -> TEXT
            else -> null
        }
    }
}

/** بررسی پشتیبانی قالب‌ها از صدا. */
object AudioSupport {

    /** آیا این قالب اصلاً می‌تواند صدا داشته باشد؟ (PDF، CSV و TXT نه) */
    fun supportsAudio(format: ExportFormat): Boolean = format.supportsAudio

    /** حالت‌هایی که باید به کاربر نشان داده شود؛ برای قالب‌های بدون پشتیبانی، لیست خالی است. */
    fun availableModes(format: ExportFormat): List<AudioMode> =
        if (format.supportsAudio) AudioMode.values().toList() else emptyList()

    /** اگر قالب صدا ندارد، هر انتخابی به NONE تبدیل می‌شود (ایمنی در برابر ورودی نادرست). */
    fun resolve(format: ExportFormat, requested: AudioMode): AudioMode =
        if (format.supportsAudio) requested else AudioMode.NONE

    /** اگر دست‌کم یکی از قالب‌ها صدا را پشتیبانی کند، پرسش انتخاب حالت صدا لازم است. */
    fun anySupportsAudio(formats: Collection<ExportFormat>): Boolean = formats.any { it.supportsAudio }
}
