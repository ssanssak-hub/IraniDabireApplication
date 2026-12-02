package com.example.persianfontkeyboard.library.domain.repository

import com.example.persianfontkeyboard.library.domain.model.DownloadSpec
import com.example.persianfontkeyboard.library.domain.model.GithubBooksResult
import com.example.persianfontkeyboard.library.domain.model.Highlight
import com.example.persianfontkeyboard.library.domain.model.ImportProgress
import com.example.persianfontkeyboard.library.domain.model.PdfDocument
import kotlinx.coroutines.flow.Flow

interface PdfRepository {
    fun observeAll(): Flow<List<PdfDocument>>
    fun observe(id: Long): Flow<PdfDocument?>
    suspend fun get(id: Long): PdfDocument?
    suspend fun findByRemoteKey(key: String): PdfDocument?

    /** کپی فایل انتخاب‌شده با SAF به حافظهٔ خصوصی اپ و ثبت در دیتابیس. */
    suspend fun importFromUri(uri: String): Result<PdfDocument>

    /** دانلود + اعتبارسنجی + ثبت. اگر قبلاً دانلود شده باشد همان را برمی‌گرداند. */
    fun download(spec: DownloadSpec): Flow<ImportProgress>

    suspend fun saveLastPage(id: Long, page: Int)

    /** بعد از باز شدن PDF رمزدار، تعداد واقعی صفحه‌ها ذخیره می‌شود (هنگام ثبت ناشناخته بود). */
    suspend fun updatePageCount(id: Long, pageCount: Int)

    /** حذف فایل از حافظهٔ اپ + رکورد + هایلایت‌های آن (از «پی‌دی‌اف‌های ذخیره‌شده» هم حذف می‌شود). */
    suspend fun delete(id: Long)

    /** تغییر نام کتاب؛ نام همان فایل در «پی‌دی‌اف‌های ذخیره‌شده» هم عوض می‌شود. */
    suspend fun rename(id: Long, newName: String): Result<Unit>
}

interface HighlightRepository {
    fun observeForPdf(pdfId: Long): Flow<List<Highlight>>
    suspend fun add(highlight: Highlight): Long
    suspend fun updateColor(id: Long, color: Int)
    suspend fun delete(id: Long)
}

interface GithubBooksRepository {
    /** با کش یک‌ساعته؛ forceRefresh=true کش را نادیده می‌گیرد. */
    suspend fun getBooks(forceRefresh: Boolean = false): Result<GithubBooksResult>
}

/** مشخصات درخواست دانلود برای لایهٔ data (DownloadManager). */
data class DownloadRequest(
    val url: String,
    val title: String,
    val useGithubAuth: Boolean
)

sealed interface DownloadProgress {
    data class Running(val downloaded: Long, val total: Long) : DownloadProgress
    /** فایل کامل دانلود و داخل filesDir/pdfs/ کپی شده است. */
    data class Finished(val filePath: String) : DownloadProgress
    data class Failed(val reason: String) : DownloadProgress
}

interface PdfDownloader {
    /** لغو collect یعنی لغو دانلود. */
    fun download(request: DownloadRequest): Flow<DownloadProgress>
}
