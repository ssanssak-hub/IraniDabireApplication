package com.example.persianfontkeyboard.library.data.remote

/**
 * تنظیمات مخزن گیت‌هاب. برای تغییر مخزن/مسیر/شاخه فقط همین‌جا (یا فایل
 * NetworkModule) را عوض کنید.
 */
data class LibraryGithubConfig(
    val owner: String = "ssanssak-hub",
    val repo: String = "Ancient-Iranian-script-download-",
    val booksPath: String = "books/languages",
    /** اگر این شاخه وجود نداشت، شاخهٔ پیش‌فرض مخزن به‌صورت خودکار پیدا می‌شود. */
    val branch: String = "main",
    /** GitHub بدون User-Agent درخواست را رد می‌کند. */
    val userAgent: String,
    /** انقضای کش لیست کتاب‌ها (پیش‌فرض: یک ساعت). */
    val cacheTtlMillis: Long = 60L * 60L * 1000L
) {
    val cacheKey: String get() = "$owner/$repo/$booksPath"
}
