package com.example.persianfontkeyboard

/**
 * اطلاعات نسخه اپلیکیشن
 *
 * نسخه کامل شامل شماره بیلد گیت‌هاب هم می‌شود.
 * مثال: 1.5.0.97
 */
object AppInfo {

    /**
     * نسخه کامل با شماره بیلد - مثال: 1.5.0.97
     */
    val fullVersion: String
        get() = "${BuildConfig.VERSION_NAME}.${BuildConfig.BUILD_NUMBER}"

    /**
     * فقط نسخه اصلی - مثال: 1.5.0
     */
    val shortVersion: String
        get() = BuildConfig.VERSION_NAME

    /**
     * شماره بیلد به‌تنهایی - مثال: 97
     */
    val buildNumber: String
        get() = BuildConfig.BUILD_NUMBER
}
