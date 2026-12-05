package com.example.persianfontkeyboard

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import java.io.IOException
import java.io.InterruptedIOException
import java.io.RandomAccessFile

/**
 * منبع دادهٔ ExoPlayer برای «دیدن همزمان با دانلود».
 *
 * فایل نیمه‌کاره‌ای که [MovieDownloadManager] پشت‌سرهم می‌نویسد، همین‌طور که بزرگ می‌شود خوانده می‌شود:
 * اگر پلیر بایتی را بخواهد که هنوز دانلود نشده، خواندن منتظر می‌ماند (پلیر «در حال بارگذاری» نشان می‌دهد)
 * و اگر دانلود متوقف شود، همان‌جا می‌ایستد تا دانلود ادامه یابد. با دانلود کامل، به پایان فایل می‌رسد.
 *
 * نشانی: growing://dl/<شناسه‌ی دانلود>/<نام فایل> (پسوند نام فایل به تشخیص قالب کمک می‌کند).
 */
@OptIn(UnstableApi::class)
class GrowingFileDataSource : BaseDataSource(/* isNetwork = */ false) {

    private var raf: RandomAccessFile? = null
    private var task: MovieDownload? = null
    private var currentUri: Uri? = null
    private var position = 0L
    private var bytesRemaining = UNSET
    private var opened = false

    override fun open(dataSpec: DataSpec): Long {
        currentUri = dataSpec.uri
        transferInitializing(dataSpec)
        val id = dataSpec.uri.pathSegments.firstOrNull() ?: throw IOException("bad growing uri")
        val t = MovieDownloadManager.get(id) ?: throw IOException(AppLang.t("دانلود پیدا نشد", "The download was not found"))
        if (t.converted) throw IOException(AppLang.t("فایل با نسخهٔ تبدیل‌شده جایگزین شد", "The file was replaced with the converted version"))
        task = t
        position = dataSpec.position
        val total = if (t.totalBytes > 0) t.totalBytes else UNSET
        bytesRemaining = when {
            dataSpec.length != C.LENGTH_UNSET.toLong() -> dataSpec.length
            total != UNSET -> maxOf(0L, total - position)
            else -> UNSET
        }
        opened = true
        transferStarted(dataSpec)
        return bytesRemaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        val t = task ?: throw IOException("not opened")
        val want = if (bytesRemaining == UNSET) length else minOf(length.toLong(), bytesRemaining).toInt()
        while (true) {
            val file = MovieDownloadManager.currentFile(t)
            val avail = availableBytes(t, file)
            if (avail > 0) {
                val f = raf ?: RandomAccessFile(file, "r").also { raf = it }
                f.seek(position)
                val n = f.read(buffer, offset, minOf(want.toLong(), avail).toInt())
                if (n <= 0) {
                    sleepShort()
                    continue
                }
                position += n
                if (bytesRemaining != UNSET) bytesRemaining -= n
                bytesTransferred(n)
                return n
            }
            when (t.state) {
                DlState.COMPLETED -> return C.RESULT_END_OF_INPUT
                DlState.FAILED -> throw IOException(t.error ?: AppLang.t("دانلود ناموفق بود", "The download failed"))
                DlState.CANCELED -> throw IOException(AppLang.t("دانلود لغو شد", "The download was canceled"))
                else -> sleepShort() // در حال دانلود، توقف‌شده یا در صف: منتظر بایت‌های بعدی
            }
        }
    }

    /** بایت‌های قابل‌خواندن از [position] به بعد. */
    private fun availableBytes(t: MovieDownload, file: java.io.File): Long {
        if (t.state == DlState.COMPLETED) return file.length() - position
        return t.availableFrom(position)
    }

    private fun sleepShort() {
        try {
            Thread.sleep(120)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw InterruptedIOException()
        }
    }

    override fun getUri(): Uri? = currentUri

    override fun close() {
        try {
            raf?.close()
        } catch (_: Exception) {
        } finally {
            raf = null
            currentUri = null
            task = null
            if (opened) {
                opened = false
                transferEnded()
            }
        }
    }

    companion object {
        private const val UNSET = -1L

        /** نشانی رسانه برای یک دانلود. */
        fun uriFor(task: MovieDownload): Uri =
            Uri.parse("growing://dl/${task.id}/" + Uri.encode(MovieFormat.sanitize(task.title)) + "." + task.ext)
    }
}

@OptIn(UnstableApi::class)
class GrowingDataSourceFactory : DataSource.Factory {
    override fun createDataSource(): DataSource = GrowingFileDataSource()
}
