package com.example.persianfontkeyboard.library.data.repository

import android.net.Uri
import com.example.persianfontkeyboard.library.data.local.GithubCacheDao
import com.example.persianfontkeyboard.library.data.local.GithubCacheMetaEntity
import com.example.persianfontkeyboard.library.data.local.toDomain
import com.example.persianfontkeyboard.library.data.local.toEntity
import com.example.persianfontkeyboard.library.data.remote.GithubApi
import com.example.persianfontkeyboard.library.data.remote.GitTreeDto
import com.example.persianfontkeyboard.library.data.remote.LibraryGithubConfig
import com.example.persianfontkeyboard.library.domain.model.GithubBook
import com.example.persianfontkeyboard.library.domain.model.GithubBooksResult
import com.example.persianfontkeyboard.library.domain.model.LibraryException
import com.example.persianfontkeyboard.library.domain.repository.GithubBooksRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.Response
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import com.example.persianfontkeyboard.AppLang

/**
 * لیست کتاب‌ها با یک درخواست Git Trees (recursive) گرفته می‌شود، فقط PDFهای
 * زیر books/languages فیلتر می‌شوند و نتیجه یک ساعت در Room کش می‌ماند.
 * اگر شبکه/گیت‌هاب خطا بدهد و کش (حتی منقضی) وجود داشته باشد، همان نمایش داده می‌شود.
 */
@Singleton
class GithubBooksRepositoryImpl @Inject constructor(
    private val api: GithubApi,
    private val dao: GithubCacheDao,
    private val config: LibraryGithubConfig
) : GithubBooksRepository {

    override suspend fun getBooks(forceRefresh: Boolean): Result<GithubBooksResult> =
        withContext(Dispatchers.IO) {
            val key = config.cacheKey
            val meta = dao.meta(key)
            val now = System.currentTimeMillis()

            if (!forceRefresh && meta != null && now - meta.fetchedAt < config.cacheTtlMillis) {
                return@withContext Result.success(
                    GithubBooksResult(dao.books(key).map { it.toDomain() }, meta.fetchedAt, false, null)
                )
            }

            try {
                val books = fetchFromNetwork()
                dao.replace(key, books.map { it.toEntity(key) }, GithubCacheMetaEntity(key, now))
                Result.success(GithubBooksResult(books, now, false, null))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = friendlyMessage(e)
                if (meta != null) {
                    Result.success(
                        GithubBooksResult(dao.books(key).map { it.toDomain() }, meta.fetchedAt, true, message)
                    )
                } else {
                    Result.failure(LibraryException(message))
                }
            }
        }

    private suspend fun fetchFromNetwork(): List<GithubBook> {
        var branch = config.branch
        var response = api.getTree(config.owner, config.repo, branch)

        // اگر نام شاخه اشتباه بود، شاخهٔ پیش‌فرض مخزن را پیدا و دوباره امتحان می‌کنیم
        if (response.code() == 404) {
            val repoResp = api.getRepo(config.owner, config.repo)
            val default = repoResp.body()?.defaultBranch
            if (repoResp.isSuccessful && !default.isNullOrBlank() && default != branch) {
                branch = default
                response = api.getTree(config.owner, config.repo, branch)
            }
        }
        val tree = unwrap(response)
        return mapBooks(tree, branch)
    }

    private fun unwrap(response: Response<GitTreeDto>): GitTreeDto {
        if (response.isSuccessful) {
            return response.body() ?: throw LibraryException(AppLang.t("پاسخ خالی از گیت‌هاب دریافت شد.", "An empty response was received from GitHub."))
        }
        val code = response.code()
        val remaining = response.headers()["X-RateLimit-Remaining"]
        if ((code == 403 || code == 429) && remaining == "0") {
            val resetSec = response.headers()["X-RateLimit-Reset"]?.toLongOrNull()
            val minutes = resetSec?.let { ((it * 1000 - System.currentTimeMillis()) / 60_000).coerceAtLeast(1) }
            val hint = minutes?.let { AppLang.t("؛ حدود $it دقیقهٔ دیگر دوباره امتحان کنید.", "; try again in about $it minutes.") } ?: "."
            throw LibraryException(AppLang.t("محدودیت تعداد درخواست گیت‌هاب پر شده است$hint", "The GitHub request rate limit is reached$hint"))
        }
        throw when (code) {
            404 -> LibraryException(AppLang.t("مخزن یا مسیر کتاب‌ها پیدا نشد (یا مخزن خصوصی است).", "The repository or the books path wasn't found (or the repository is private)."))
            401 -> LibraryException(AppLang.t("توکن گیت‌هاب معتبر نیست.", "The GitHub token isn't valid."))
            else -> LibraryException(AppLang.t("پاسخ نامعتبر از گیت‌هاب (کد $code).", "Invalid response from GitHub (code $code)."))
        }
    }

    private fun mapBooks(tree: GitTreeDto, branch: String): List<GithubBook> {
        val prefix = config.booksPath.trim('/') + "/"
        return tree.tree
            .asSequence()
            .filter { it.type == "blob" && it.path.startsWith(prefix) && it.path.endsWith(".pdf", ignoreCase = true) }
            .map { item ->
                val relative = item.path.removePrefix(prefix)
                GithubBook(
                    path = item.path,
                    name = item.path.substringAfterLast('/'),
                    folder = relative.substringBeforeLast('/', missingDelimiterValue = ""),
                    sizeBytes = item.size ?: 0L,
                    sha = item.sha,
                    branch = branch,
                    downloadUrl = rawUrl(branch, item.path)
                )
            }
            .sortedBy { it.name.lowercase() }
            .toList()
    }

    /** آدرس خام فایل؛ هر بخش مسیر جداگانه درصدکدگذاری می‌شود (فاصله، حروف فارسی و...). */
    private fun rawUrl(branch: String, path: String): String {
        val encodedPath = path.split('/').joinToString("/") { Uri.encode(it) }
        return "https://raw.githubusercontent.com/${config.owner}/${config.repo}/${Uri.encode(branch)}/$encodedPath"
    }

    private fun friendlyMessage(e: Exception): String = when (e) {
        is LibraryException -> e.message ?: AppLang.t("دریافت لیست کتاب‌ها ناموفق بود.", "Getting the list of books failed.")
        is IOException -> AppLang.t("اتصال اینترنت برقرار نیست یا پاسخی نرسید.", "There is no internet connection or no response arrived.")
        else -> AppLang.t("دریافت لیست کتاب‌ها ناموفق بود.", "Getting the list of books failed.")
    }
}
