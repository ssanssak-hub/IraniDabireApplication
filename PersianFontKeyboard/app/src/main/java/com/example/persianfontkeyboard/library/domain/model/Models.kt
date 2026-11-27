package com.example.persianfontkeyboard.library.domain.model

/** منبع هر PDF: حافظهٔ گوشی، لینک مستقیم، مخزن گیت‌هاب، یا کتاب داخلیِ خود اپلیکیشن (حذف‌نشدنی). */
enum class PdfSource { LOCAL, LINK, GITHUB, BUILTIN }

/** یک PDF ذخیره‌شده در کتابخانه (رکورد دیتابیس + مسیر فایل در حافظهٔ خصوصی اپ). */
data class PdfDocument(
    val id: Long,
    val name: String,
    val source: PdfSource,
    val filePath: String,
    val sizeBytes: Long,
    val pageCount: Int,
    /** شمارهٔ صفحهٔ آخر (از ۰ شروع می‌شود). */
    val lastPage: Int,
    val lastReadAt: Long?,
    val addedAt: Long,
    /** کلید یکتا برای جلوگیری از دانلود دوباره (مسیر گیت‌هاب یا آدرس لینک). */
    val remoteKey: String?
) {
    /** کتاب داخلی اپلیکیشن: قابل حذف و تغییر نام نیست. */
    val isBuiltIn: Boolean get() = source == PdfSource.BUILTIN

    /** درصد پیشرفت مطالعه؛ تا وقتی کتاب باز نشده صفر است. */
    val progressPercent: Int
        get() = if (lastReadAt == null || pageCount <= 0) 0
        else (((lastPage + 1) * 100) / pageCount).coerceIn(0, 100)
}

/** مستطیل نسبت به اندازهٔ صفحه (۰ تا ۱)؛ مستقل از زوم و اندازهٔ صفحهٔ نمایش. */
data class NormRect(val left: Float, val top: Float, val right: Float, val bottom: Float)

/** هایلایت مجازی؛ فقط در دیتابیس ذخیره می‌شود و فایل PDF هرگز تغییر نمی‌کند. */
data class Highlight(
    val id: Long = 0,
    val pdfId: Long,
    val page: Int,
    val rects: List<NormRect>,
    /** رنگ ARGB */
    val color: Int,
    val note: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

/** یک کتاب در مخزن گیت‌هاب. */
data class GithubBook(
    val path: String,
    val name: String,
    /** پوشهٔ بالادستی نسبت به books/languages (برای گروه‌بندی)؛ ممکن است خالی باشد. */
    val folder: String,
    val sizeBytes: Long,
    val sha: String,
    val branch: String,
    val downloadUrl: String
) {
    /** کلید یکتا برای تشخیص اینکه این کتاب قبلاً دانلود شده یا نه. */
    val remoteKey: String get() = "github:$path"
}

data class GithubBooksResult(
    val books: List<GithubBook>,
    val fetchedAt: Long,
    /** true یعنی اینترنت/گیت‌هاب جواب نداد و داده از کش قدیمی آمده. */
    val isStale: Boolean,
    val warning: String?
)

/** مشخصات یک دانلود (لینک یا گیت‌هاب). */
data class DownloadSpec(
    val url: String,
    val fileName: String,
    val source: PdfSource,
    val remoteKey: String,
    val useGithubAuth: Boolean
)

/** پیشرفت کل فرایند «دانلود + ثبت در کتابخانه» برای نمایش در UI. */
sealed interface ImportProgress {
    /** total برابر -۱ یعنی حجم نامشخص است. */
    data class Downloading(val downloaded: Long, val total: Long) : ImportProgress {
        val fraction: Float? get() = if (total > 0) (downloaded.toFloat() / total).coerceIn(0f, 1f) else null
    }
    data class Done(val pdf: PdfDocument, val alreadyExisted: Boolean) : ImportProgress
    data class Failed(val message: String) : ImportProgress
}

/** خطای قابل‌نمایش به کاربر (پیام فارسی). */
class LibraryException(message: String) : Exception(message)
