package com.example.persianfontkeyboard.library.domain.usecase

import com.example.persianfontkeyboard.library.di.ApplicationScope
import com.example.persianfontkeyboard.library.domain.model.GithubBooksResult
import com.example.persianfontkeyboard.library.domain.model.PdfDocument
import com.example.persianfontkeyboard.library.domain.repository.GithubBooksRepository
import com.example.persianfontkeyboard.library.domain.repository.PdfRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** فهرست «فایل‌های من» (جدیدترین مطالعه اول). */
class ObservePdfsUseCase @Inject constructor(private val repo: PdfRepository) {
    operator fun invoke(): Flow<List<PdfDocument>> = repo.observeAll()
}

class ObservePdfUseCase @Inject constructor(private val repo: PdfRepository) {
    operator fun invoke(id: Long): Flow<PdfDocument?> = repo.observe(id)
}

class GetPdfUseCase @Inject constructor(private val repo: PdfRepository) {
    suspend operator fun invoke(id: Long): PdfDocument? = repo.get(id)
}

/** ایمپورت از حافظهٔ گوشی؛ uri را از ActivityResultContracts.OpenDocument بدهید. */
class ImportPdfFromUriUseCase @Inject constructor(private val repo: PdfRepository) {
    suspend operator fun invoke(uri: String): Result<PdfDocument> = repo.importFromUri(uri)
}

class DeletePdfUseCase @Inject constructor(private val repo: PdfRepository) {
    suspend operator fun invoke(id: Long) = repo.delete(id)
}

class RenamePdfUseCase @Inject constructor(private val repo: PdfRepository) {
    suspend operator fun invoke(id: Long, newName: String): Result<Unit> = repo.rename(id, newName)
}

/**
 * ذخیرهٔ شمارهٔ صفحه. در scope برنامه اجرا می‌شود تا حتی وقتی ViewModel
 * در onCleared است (بستن خواننده) ذخیره‌سازی نیمه‌کاره لغو نشود.
 */
class SaveLastPageUseCase @Inject constructor(
    private val repo: PdfRepository,
    @ApplicationScope private val appScope: CoroutineScope
) {
    operator fun invoke(pdfId: Long, page: Int) {
        appScope.launch { repo.saveLastPage(pdfId, page) }
    }
}

class GetGithubBooksUseCase @Inject constructor(private val repo: GithubBooksRepository) {
    suspend operator fun invoke(forceRefresh: Boolean = false): Result<GithubBooksResult> =
        repo.getBooks(forceRefresh)
}

/** ذخیرهٔ تعداد واقعی صفحه‌های یک PDF رمزدار پس از وارد کردن رمز درست. */
class UpdatePageCountUseCase @Inject constructor(
    private val repo: PdfRepository,
    @ApplicationScope private val appScope: CoroutineScope
) {
    operator fun invoke(pdfId: Long, pageCount: Int) {
        appScope.launch { repo.updatePageCount(pdfId, pageCount) }
    }
}
