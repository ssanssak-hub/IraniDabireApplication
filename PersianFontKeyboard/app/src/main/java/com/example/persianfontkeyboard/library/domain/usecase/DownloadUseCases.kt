package com.example.persianfontkeyboard.library.domain.usecase

import com.example.persianfontkeyboard.library.domain.model.DownloadSpec
import com.example.persianfontkeyboard.library.domain.model.GithubBook
import com.example.persianfontkeyboard.library.domain.model.ImportProgress
import com.example.persianfontkeyboard.library.domain.model.PdfSource
import com.example.persianfontkeyboard.library.domain.repository.PdfRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import java.net.URI
import java.net.URLDecoder
import javax.inject.Inject
import com.example.persianfontkeyboard.AppLang

/** دانلود از لینک مستقیمی که کاربر وارد کرده. */
class DownloadPdfFromLinkUseCase @Inject constructor(private val repo: PdfRepository) {

    operator fun invoke(rawUrl: String): Flow<ImportProgress> {
        val url = rawUrl.trim()
        val uri = runCatching { URI(url) }.getOrNull()
        val scheme = uri?.scheme?.lowercase()
        val host = uri?.host
        if (uri == null || (scheme != "http" && scheme != "https") || host.isNullOrBlank()) {
            return flowOf(ImportProgress.Failed(AppLang.t("آدرس معتبر نیست؛ باید با https:// شروع شود.", "The address isn't valid; it must start with https://.")))
        }
        val fileName = uri.path.orEmpty().substringAfterLast('/')
            .let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
            .ifBlank { "PDF" }
        return repo.download(
            DownloadSpec(
                url = url,
                fileName = fileName,
                source = PdfSource.LINK,
                remoteKey = "url:$url",
                // توکن گیت‌هاب فقط برای خود گیت‌هاب فرستاده می‌شود، نه هر سایتی
                useGithubAuth = host.equals("raw.githubusercontent.com", ignoreCase = true)
            )
        )
    }
}

/** دانلود یک کتاب از لیست مخزن گیت‌هاب. */
class DownloadGithubBookUseCase @Inject constructor(private val repo: PdfRepository) {
    operator fun invoke(book: GithubBook): Flow<ImportProgress> = repo.download(
        DownloadSpec(
            url = book.downloadUrl,
            fileName = book.name,
            source = PdfSource.GITHUB,
            remoteKey = book.remoteKey,
            useGithubAuth = true
        )
    )
}
