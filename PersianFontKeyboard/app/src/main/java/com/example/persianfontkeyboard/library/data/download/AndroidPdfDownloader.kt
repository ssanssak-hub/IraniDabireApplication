package com.example.persianfontkeyboard.library.data.download

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import com.example.persianfontkeyboard.library.data.remote.AuthTokenProvider
import com.example.persianfontkeyboard.library.data.remote.LibraryGithubConfig
import com.example.persianfontkeyboard.library.data.storage.PdfFileStorage
import com.example.persianfontkeyboard.library.domain.repository.DownloadProgress
import com.example.persianfontkeyboard.library.domain.repository.DownloadRequest
import com.example.persianfontkeyboard.library.domain.repository.PdfDownloader
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.io.File
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * پوشش (wrapper) روی DownloadManager سیستم.
 *
 * DownloadManager نمی‌تواند مستقیم داخل filesDir بنویسد؛ پس فایل ابتدا در پوشهٔ
 * اختصاصی اپ روی حافظهٔ خارجی (بدون نیاز به مجوز) دانلود و بعد به
 * filesDir/pdfs/ منتقل می‌شود و رکورد سیستمی پاک می‌شود.
 * پیشرفت با polling هر ۴۰۰ میلی‌ثانیه به‌صورت Flow برگردانده می‌شود.
 */
@Singleton
class AndroidPdfDownloader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val storage: PdfFileStorage,
    private val tokenProvider: AuthTokenProvider,
    private val config: LibraryGithubConfig
) : PdfDownloader {

    override fun download(request: DownloadRequest): Flow<DownloadProgress> = flow {
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val tmpDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
        if (tmpDir == null) {
            emit(DownloadProgress.Failed("حافظهٔ دانلود در دسترس نیست."))
            return@flow
        }
        val tmpName = "tmp_${UUID.randomUUID()}.pdf"

        val dmRequest = DownloadManager.Request(Uri.parse(request.url))
            .setTitle(request.title)
            .setDescription("دبیره ایرانی")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, tmpName)
            .addRequestHeader("User-Agent", config.userAgent)
        if (request.useGithubAuth) {
            tokenProvider.token()?.let { dmRequest.addRequestHeader("Authorization", "Bearer $it") }
        }

        val id = try {
            manager.enqueue(dmRequest)
        } catch (e: Exception) {
            emit(DownloadProgress.Failed("شروع دانلود ممکن نشد."))
            return@flow
        }

        try {
            while (true) {
                val row = manager.query(DownloadManager.Query().setFilterById(id))?.use { c ->
                    if (!c.moveToFirst()) null else Row(
                        status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)),
                        downloaded = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
                        total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)),
                        reason = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
                    )
                }
                if (row == null) {
                    emit(DownloadProgress.Failed("دانلود لغو شد."))
                    return@flow
                }
                when (row.status) {
                    DownloadManager.STATUS_SUCCESSFUL -> {
                        val dest = storage.newPdfFile()
                        val copied = try {
                            File(tmpDir, tmpName).copyTo(dest, overwrite = true)
                            true
                        } catch (e: IOException) {
                            dest.delete()
                            false
                        }
                        if (copied) emit(DownloadProgress.Finished(dest.absolutePath))
                        else emit(DownloadProgress.Failed("ذخیرهٔ فایل دانلودشده ممکن نشد."))
                        return@flow
                    }
                    DownloadManager.STATUS_FAILED -> {
                        emit(DownloadProgress.Failed(reasonText(row.reason)))
                        return@flow
                    }
                    else -> emit(DownloadProgress.Running(row.downloaded, row.total))
                }
                delay(POLL_MS)
            }
        } finally {
            // هم در موفقیت (فایل موقت قبلاً کپی شده) و هم در لغو/خطا: رکورد و فایل موقت پاک شود
            runCatching { manager.remove(id) }
        }
    }

    private class Row(val status: Int, val downloaded: Long, val total: Long, val reason: Int)

    private fun reasonText(reason: Int): String = when {
        reason >= 100 -> "سرور پاسخ خطا داد (کد $reason)؛ آدرس را بررسی کنید."
        reason == DownloadManager.ERROR_INSUFFICIENT_SPACE -> "فضای خالی گوشی کافی نیست."
        reason == DownloadManager.ERROR_HTTP_DATA_ERROR -> "ارتباط با سرور قطع شد."
        reason == DownloadManager.ERROR_TOO_MANY_REDIRECTS -> "آدرس بیش از حد تغییر مسیر می‌دهد."
        else -> "دانلود ناموفق بود."
    }

    private companion object {
        const val POLL_MS = 400L
    }
}
