package com.example.persianfontkeyboard.dictionary

import android.net.Uri

/** تنظیمات ثابت اشتراک‌گذاری روی گیت‌هاب (پارت ۲). توکن گیت‌هاب هرگز در اپ نیست؛ آپلود فقط از راه Worker انجام می‌شود. */
object GithubConfig {
    const val WORKER_URL = "https://autumn-morning-10a4.ssanssak.workers.dev/"
    const val OWNER = "ssanssak-hub"
    const val REPO = "Ancient-Iranian-script-download-"

    /** ریشهٔ دیکشنری‌ها در مخزن: dictionaries/Languages/[زبان]/[کاربر]/[فایل] */
    const val ROOT = "dictionaries/Languages"
    const val API = "https://api.github.com/repos/$OWNER/$REPO/contents/"

    /** سقف حجم هر فایل آپلودی (بایت)؛ Base64 حدود ۳۳٪ بزرگ‌تر می‌شود. */
    const val MAX_UPLOAD_FILE_BYTES = 20L * 1024 * 1024

    val DICTIONARY_EXT = setOf("json", "sqlite", "csv")
    val AUDIO_EXT = setOf("mp3", "m4a", "aac", "ogg", "opus", "wav", "amr", "3gp", "webm", "flac")

    /**
     * یک بخش از مسیر (نام زبان/کاربر/فایل) را امن می‌کند. Worker هر بخش را encodeURIComponent می‌کند و گیت‌هاب
     * آن را دوباره decode می‌کند؛ پس «/» در نام یعنی ساخت زیرپوشهٔ ناخواسته. اینجا نویسه‌های خطرناک حذف می‌شوند.
     */
    fun safeSegment(raw: String, fallback: String): String {
        val s = raw.replace(Regex("[\\\\/:*?\"<>|%#\\p{Cntrl}]+"), "_")
            .replace(Regex("\\s+"), " ")
            .trim().trim('.', '_', ' ')
            .take(60)
        return s.ifEmpty { fallback }
    }

    /** نام پوشهٔ زبان بر پایهٔ شناسهٔ زبان (انگلیسی؛ پایدار و بدون مشکل URL). */
    fun folderForLanguage(languageId: String): String {
        val name = if (languageId == "multi") "Multilingual"
        else LanguageCatalog.byId(languageId)?.en ?: languageId.ifBlank { "Other" }
        return safeSegment(name, "Other")
    }

    /**
     * نام پوشهٔ زبان برای یک دیکشنری. فقط از روی خودِ دیکشنری؛ اگر واژه‌ها در دسترس‌اند
     * از [languageFolder] نسخهٔ دوم (با واژه‌ها) استفاده کنید تا «چندزبانه» اشتباهی نیاید.
     */
    fun languageFolder(d: DictionaryEntity): String = folderForLanguage(d.language)

    /** نام پوشهٔ زبان با نگاه به زبان واقعی واژه‌ها؛ فقط وقتی چند زبان هست «Multilingual». */
    fun languageFolder(d: DictionaryEntity, words: List<WordEntity>): String =
        DictionaryIdentity.folder(d, words)
}

/** یک ردیف از فهرست پوشهٔ گیت‌هاب. */
data class GhEntry(
    val name: String,
    val path: String,
    val isDir: Boolean,
    val size: Long,
    val downloadUrl: String?,
    /** وضعیت سند در Firestore: approved / pending / rejected (فقط برای فایل‌ها). */
    val status: String = "approved",
    /** آیا کاربر فعلی سازندهٔ این فایل است؟ */
    val mine: Boolean = false
) {
    val ext: String get() = name.substringAfterLast('.', "").lowercase()
    val isDictionaryFile: Boolean get() = !isDir && ext in GithubConfig.DICTIONARY_EXT
    val isAudioFile: Boolean get() = !isDir && ext in GithubConfig.AUDIO_EXT
}

/**
 * مرور پوشه‌ها. از پارت ۳ فهرست از روی سندهای Firestore ساخته می‌شود (نه GitHub API)؛ پس
 *  - فایل‌های تأییدنشده برای عموم دیده نمی‌شوند (سازنده و ادمین می‌بینند)،
 *  - محدودیت ۶۰ درخواست در ساعتِ گیت‌هاب دیگر مطرح نیست.
 * فایل‌هایی که دستی در مخزن گذاشته شده و سند Firestore ندارند در اپ فهرست نمی‌شوند.
 */
object GithubApi {
    suspend fun list(path: String, force: Boolean = false): List<GhEntry> = PublishedFiles.listFolder(path, force)

    /** کش فهرست را پاک می‌کند (بعد از آپلود/حذف). */
    fun invalidate() = PublishedFiles.invalidateCache()
}

/** تشخیص و یکسان‌سازی لینک مستقیم فایل گیت‌هاب. فقط https و فقط دو میزبان گیت‌هاب پذیرفته می‌شود. */
object GithubLinks {
    /**
     * raw.githubusercontent.com/... همان‌طور می‌ماند؛ github.com/<o>/<r>/blob|raw/<branch>/<path>
     * به نشانی raw تبدیل می‌شود. هر چیز دیگر null است.
     */
    fun normalize(text: String): String? {
        val t = text.trim()
        if (!t.startsWith("https://", ignoreCase = true) || t.any { it.isWhitespace() }) return null
        val uri = Uri.parse(t)
        val segs = uri.pathSegments
        return when (uri.host?.lowercase()) {
            "raw.githubusercontent.com" ->
                if (segs.size >= 4) t.substringBefore('#').substringBefore('?') else null
            "github.com" ->
                if (segs.size >= 5 && (segs[2] == "blob" || segs[2] == "raw")) {
                    "https://raw.githubusercontent.com/" +
                        (listOf(segs[0], segs[1]) + segs.drop(3)).joinToString("/") { Uri.encode(it) }
                } else null
            else -> null
        }
    }
}
