package com.example.persianfontkeyboard.dictionary

import com.example.persianfontkeyboard.AppLang

/**
 * حالت‌های مدیریت صدا هنگام خروجی گرفتن از دیکشنری (پارت ۱).
 * فقط قالب‌هایی که از صدا پشتیبانی می‌کنند (JSON و SQLite) این گزینه‌ها را به کاربر نشان می‌دهند.
 */
enum class AudioMode(val title: String, val description: String) {
    /** تلفظ هر واژه (Base64 / BLOB) داخل خود فایل خروجی قرار می‌گیرد. */
    EMBEDDED(
        AppLang.t("افزودن تلفظ واژگان به فایل خروجی", "Add word pronunciations to the output file"),
        AppLang.t("یک فایل کامل و مستقل؛ صدای هر واژه داخل همان فایل ذخیره می‌شود.", "One complete, standalone file; each word's audio is saved inside the same file.")
    ),

    /** فایل خروجی بدون صدا ساخته می‌شود و فایل‌های صوتی جداگانه کنارش ذخیره/ارسال می‌شوند. */
    SEPARATE(
        AppLang.t("فایل بدون تلفظ + فایل‌های صوتی مجزا", "File without pronunciation + separate audio files"),
        AppLang.t("فایل دیکشنری سبک می‌ماند و صدای واژه‌ها به‌صورت فایل‌های جدا ساخته می‌شود.", "The dictionary file stays light and the words' audio is made as separate files.")
    ),

    /** هیچ داده یا اشاره‌ای به صدا در خروجی نیست. */
    NONE(
        AppLang.t("کاملاً بدون صدا", "Completely without audio"),
        AppLang.t("فقط متن واژه‌ها؛ هیچ صدا و لینک صوتی در خروجی نمی‌آید.", "Only the words' text; no audio or audio link is in the output.")
    )
}

/** قالب‌های خروجی دیکشنری و اینکه هرکدام از صدا پشتیبانی می‌کنند یا نه. */
enum class ExportFormat(val ext: String, val mime: String, val supportsAudio: Boolean) {
    JSON("json", "application/json", true),
    SQLITE("sqlite", "application/x-sqlite3", true),
    CSV("csv", "text/csv", false),
    XLSX("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", false),
    DOCX("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", false),
    PDF("pdf", "application/pdf", false),
    TEXT("txt", "text/plain", false);

    companion object {
        /** کلیدهای DictionaryShare.FMT_* را به ExportFormat تبدیل می‌کند. */
        fun fromShareKey(key: String): ExportFormat? = when (key) {
            DictionaryShare.FMT_JSON -> JSON
            DictionaryShare.FMT_SQLITE -> SQLITE
            DictionaryShare.FMT_CSV -> CSV
            DictionaryShare.FMT_XLSX -> XLSX
            DictionaryShare.FMT_DOCX -> DOCX
            DictionaryShare.FMT_PDF -> PDF
            DictionaryShare.FMT_TEXT -> TEXT
            else -> null
        }
    }
}

/** بررسی پشتیبانی قالب‌ها از صدا. */
object AudioSupport {

    /** آیا این قالب اصلاً می‌تواند صدا داشته باشد؟ (PDF، CSV، XLSX، DOCX و TXT نه) */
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
