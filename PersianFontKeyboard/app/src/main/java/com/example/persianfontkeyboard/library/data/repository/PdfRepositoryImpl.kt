package com.example.persianfontkeyboard.library.data.repository

import android.net.Uri
import com.example.persianfontkeyboard.library.data.local.PdfDao
import com.example.persianfontkeyboard.library.data.local.PdfEntity
import com.example.persianfontkeyboard.library.data.local.toDomain
import com.example.persianfontkeyboard.library.data.storage.PdfFileStorage
import com.example.persianfontkeyboard.library.data.storage.StoredPdf
import com.example.persianfontkeyboard.library.domain.model.DownloadSpec
import com.example.persianfontkeyboard.library.domain.model.ImportProgress
import com.example.persianfontkeyboard.library.domain.model.LibraryException
import com.example.persianfontkeyboard.library.domain.model.PdfDocument
import com.example.persianfontkeyboard.library.domain.model.PdfSource
import com.example.persianfontkeyboard.library.domain.repository.DownloadProgress
import com.example.persianfontkeyboard.library.domain.repository.DownloadRequest
import com.example.persianfontkeyboard.library.domain.repository.PdfDownloader
import com.example.persianfontkeyboard.library.domain.repository.PdfRepository
import com.example.persianfontkeyboard.library.sync.PdfSync
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import com.example.persianfontkeyboard.AppLang

@Singleton
class PdfRepositoryImpl @Inject constructor(
    private val dao: PdfDao,
    private val storage: PdfFileStorage,
    private val downloader: PdfDownloader
) : PdfRepository {

    override fun observeAll(): Flow<List<PdfDocument>> =
        dao.observeAll().map { list -> list.map { it.toDomain() } }

    override fun observe(id: Long): Flow<PdfDocument?> =
        dao.observe(id).map { it?.toDomain() }

    override suspend fun get(id: Long): PdfDocument? = dao.get(id)?.toDomain()

    override suspend fun findByRemoteKey(key: String): PdfDocument? =
        dao.findByRemoteKey(key)?.toDomain()

    override suspend fun importFromUri(uri: String): Result<PdfDocument> = withContext(Dispatchers.IO) {
        try {
            val stored = storage.copyFromUri(Uri.parse(uri))
            // اگر همین فایل (با همین محتوا) قبلاً در کتابخانه هست، دوباره اضافه نمی‌شود
            val key = "sha256:" + storage.sha256(stored.file)
            val existing = dao.findByRemoteKey(key)
            if (existing != null && File(existing.filePath).exists()) {
                storage.delete(stored.file.absolutePath)
                Result.success(existing.toDomain())
            } else {
                if (existing != null) dao.deleteById(existing.id)
                Result.success(insertRecord(stored, PdfSource.LOCAL, key))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(LibraryException(e.message ?: AppLang.t("ایمپورت فایل ناموفق بود.", "Importing the file failed.")))
        }
    }

    override fun download(spec: DownloadSpec): Flow<ImportProgress> = flow {
        // اگر قبلاً دانلود شده و فایلش هنوز هست، دوباره دانلود نمی‌کنیم
        val existing = dao.findByRemoteKey(spec.remoteKey)
        if (existing != null) {
            if (File(existing.filePath).exists()) {
                emit(ImportProgress.Done(existing.toDomain(), alreadyExisted = true))
                return@flow
            }
            dao.deleteById(existing.id) // رکورد یتیم (فایل پاک شده) → دوباره دانلود
        }

        var finalPath: String? = null
        var failure: String? = null
        downloader.download(DownloadRequest(spec.url, spec.fileName, spec.useGithubAuth))
            .collect { p ->
                when (p) {
                    is DownloadProgress.Running -> emit(ImportProgress.Downloading(p.downloaded, p.total))
                    is DownloadProgress.Finished -> finalPath = p.filePath
                    is DownloadProgress.Failed -> failure = p.reason
                }
            }

        failure?.let {
            emit(ImportProgress.Failed(it))
            return@flow
        }
        val path = finalPath
        if (path == null) {
            emit(ImportProgress.Failed(AppLang.t("دانلود ناتمام ماند.", "The download stayed incomplete.")))
            return@flow
        }

        // اعتبارسنجی: اگر لینک به‌جای PDF صفحهٔ HTML داده باشد اینجا رد می‌شود
        val result: Result<PdfDocument> = try {
            val stored = storage.inspect(File(path), spec.fileName)
            Result.success(insertRecord(stored, spec.source, spec.remoteKey))
        } catch (e: CancellationException) {
            withContext(NonCancellable) { storage.delete(path) }
            throw e
        } catch (e: Exception) {
            storage.delete(path)
            Result.failure(e)
        }
        result.fold(
            onSuccess = { emit(ImportProgress.Done(it, alreadyExisted = false)) },
            onFailure = {
                val msg = if (it is LibraryException) it.message else AppLang.t("فایل دانلودشده PDF معتبر نیست.", "The downloaded file isn't a valid PDF.")
                emit(ImportProgress.Failed(msg ?: AppLang.t("دانلود ناموفق بود.", "The download failed.")))
            }
        )
    }.flowOn(Dispatchers.IO)

    override suspend fun updatePageCount(id: Long, pageCount: Int) = withContext(Dispatchers.IO) {
        val e = dao.get(id) ?: return@withContext
        if (pageCount > 0 && e.pageCount != pageCount) {
            dao.updateMeta(id, e.sizeBytes, pageCount, e.lastPage.coerceIn(0, pageCount - 1))
        }
    }

    override suspend fun saveLastPage(id: Long, page: Int) = withContext(Dispatchers.IO + NonCancellable) {
        dao.updateLastPage(id, page.coerceAtLeast(0), System.currentTimeMillis())
    }

    override suspend fun delete(id: Long) = withContext(Dispatchers.IO) {
        val entity = dao.get(id) ?: return@withContext
        if (entity.source == PdfSource.BUILTIN.name) return@withContext // کتاب داخلی اپلیکیشن حذف نمی‌شود
        storage.delete(entity.filePath)
        dao.deleteById(id) // هایلایت‌ها با CASCADE پاک می‌شوند
    }

    override suspend fun rename(id: Long, newName: String): Result<Unit> = withContext(Dispatchers.IO) {
        PdfSync.withLock {
            try {
                val e = dao.get(id) ?: return@withLock Result.failure<Unit>(LibraryException(AppLang.t("کتاب پیدا نشد.", "The book wasn't found.")))
                if (e.source == PdfSource.BUILTIN.name) {
                    return@withLock Result.failure<Unit>(LibraryException(AppLang.t("نام کتاب داخلی اپلیکیشن تغییر نمی‌کند.", "The built-in book can't be renamed.")))
                }
                val dest = PdfSync.renameOnDisk(File(e.filePath), newName)
                dao.updateNameAndPath(id, dest.nameWithoutExtension, dest.absolutePath)
                Result.success(Unit)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                Result.failure<Unit>(LibraryException(ex.message ?: AppLang.t("تغییر نام ناموفق بود.", "Renaming failed.")))
            }
        }
    }

    /**
     * فایل به پوشهٔ مشترک «پی‌دی‌اف‌های ذخیره‌شده» منتقل و رکورد ثبت می‌شود. زیر قفل PdfSync است تا
     * دیده‌بان پوشه همان لحظه رکورد تکراری نسازد.
     */
    private suspend fun insertRecord(stored: StoredPdf, source: PdfSource, remoteKey: String?): PdfDocument =
        PdfSync.withLock {
            val published = try {
                storage.publishToSaved(stored.file, stored.displayName)
            } catch (e: Exception) {
                storage.delete(stored.file.absolutePath)
                throw e
            }
            val entity = PdfEntity(
                name = published.nameWithoutExtension,
                source = source.name,
                filePath = published.absolutePath,
                sizeBytes = published.length(),
                pageCount = stored.pageCount,
                addedAt = System.currentTimeMillis(),
                remoteKey = remoteKey
            )
            try {
                entity.copy(id = dao.insert(entity)).toDomain()
            } catch (e: Exception) {
                storage.delete(published.absolutePath)
                throw e
            }
        }
}
