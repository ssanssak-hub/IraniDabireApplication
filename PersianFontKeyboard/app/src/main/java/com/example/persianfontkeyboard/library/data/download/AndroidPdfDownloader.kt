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
import com.example.persianfontkeyboard.AppLang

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
            emit(DownloadProgress.Failed(AppLang.t("حافظهٔ دانلود در دسترس نیست.", "Download storage isn't available.")))
            return@flow
        }
        val tmpName = "tmp_${UUID.randomUUID()}.pdf"

        val dmRequest = DownloadManager.Request(Uri.parse(request.url))
            .setTitle(request.title)
            .setDescription(AppLang.t("دبیره ایرانی", "Iranian Script"))
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, tmpName)
            .addRequestHeader("User-Agent", config.userAgent)
        if (request.useGithubAuth) {
            tokenProvider.token()?.let { dmRequest.addRequestHeader("Authorization", "Bearer $it") }
        }

        val id = try {
            manager.enqueue(dmRequest)
        } catch (e: Exception) {
            emit(DownloadProgress.Failed(AppLang.t("شروع دانلود ممکن نشد.", "Starting the download wasn't possible.")))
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
                    emit(DownloadProgress.Failed(AppLang.t("دانلود لغو شد.", "The download was canceled.")))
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
                        else emit(DownloadProgress.Failed(AppLang.t("ذخیرهٔ فایل دانلودشده ممکن نشد.", "Saving the downloaded file wasn't possible.")))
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
        reason >= 100 -> AppLang.t("سرور پاسخ خطا داد (کد $reason)؛ آدرس را بررسی کنید.", "The server returned an error (code $reason); check the address.")
        reason == DownloadManager.ERROR_INSUFFICIENT_SPACE -> AppLang.t("فضای خالی گوشی کافی نیست.", "The phone doesn't have enough free space.")
        reason == DownloadManager.ERROR_HTTP_DATA_ERROR -> AppLang.t("ارتباط با سرور قطع شد.", "The connection to the server was lost.")
        reason == DownloadManager.ERROR_TOO_MANY_REDIRECTS -> AppLang.t("آدرس بیش از حد تغییر مسیر می‌دهد.", "The address redirects too many times.")
        else -> AppLang.t("دانلود ناموفق بود.", "The download failed.")
    }

    private companion object {
        const val POLL_MS = 400L
    }
}
