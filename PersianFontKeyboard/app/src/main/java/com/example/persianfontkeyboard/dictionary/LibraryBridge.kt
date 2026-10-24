package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.content.Intent
import com.example.persianfontkeyboard.library.data.local.GithubCacheDao
import com.example.persianfontkeyboard.library.data.local.PdfDao
import com.example.persianfontkeyboard.library.data.local.PdfEntity
import com.example.persianfontkeyboard.library.data.remote.LibraryGithubConfig
import com.example.persianfontkeyboard.library.presentation.LibraryActivity
import com.example.persianfontkeyboard.library.presentation.TAB_GITHUB
import com.example.persianfontkeyboard.library.reader.PdfReaderActivity
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** دسترسی صفحه‌های کلاسیک فرهنگ واژگان به دیتابیس کتابخانهٔ PDF (که با Hilt ساخته می‌شود). */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface LibraryBridgeEntryPoint {
    fun pdfDao(): PdfDao
    fun githubCacheDao(): GithubCacheDao
    fun githubConfig(): LibraryGithubConfig
}

/** یک کتاب قابل‌انتخاب به‌عنوان «منبع واژه». key = کلید یکتای کتابخانه (مثلاً github:books/languages/…) یا خالی. */
data class SourceChoice(val title: String, val key: String, val downloaded: Boolean)

/** پل بین واژه و کتابخانه: انتخاب کتاب به‌عنوان منبع، و باز کردن همان کتاب در همان صفحه. */
object LibraryBridge {

    private fun entry(ctx: Context): LibraryBridgeEntryPoint =
        EntryPointAccessors.fromApplication(ctx.applicationContext, LibraryBridgeEntryPoint::class.java)

    fun cleanTitle(name: String): String = name.trim().removeSuffix(".pdf").removeSuffix(".PDF").trim()

    /** کتاب‌های دانلودشدهٔ کتابخانه + کتاب‌های مخزن گیت‌هاب که فهرستشان قبلاً کش شده. */
    suspend fun choices(ctx: Context): List<SourceChoice> = withContext(Dispatchers.IO) {
        val e = entry(ctx)
        val out = ArrayList<SourceChoice>()
        val keys = HashSet<String>()
        for (p in e.pdfDao().observeAll().first()) {
            out.add(SourceChoice(cleanTitle(p.name), p.remoteKey.orEmpty(), true))
            p.remoteKey?.let { keys.add(it) }
        }
        val cached = runCatching { e.githubCacheDao().books(e.githubConfig().cacheKey) }.getOrDefault(emptyList())
        for (b in cached) {
            val key = "github:${b.path}"
            if (key !in keys) out.add(SourceChoice(cleanTitle(b.name), key, false))
        }
        out
    }

    private suspend fun findLocal(ctx: Context, title: String, key: String): PdfEntity? = withContext(Dispatchers.IO) {
        val dao = entry(ctx).pdfDao()
        if (key.isNotBlank()) dao.findByRemoteKey(key)?.let { return@withContext it }
        val t = cleanTitle(title)
        if (t.isBlank()) return@withContext null
        val all = dao.observeAll().first()
        all.firstOrNull { cleanTitle(it.name).equals(t, ignoreCase = true) }
            ?: all.firstOrNull { t.length >= 4 && cleanTitle(it.name).contains(t, ignoreCase = true) }
    }

    /**
     * کتاب را در خواننده باز می‌کند (صفحهٔ page با شمارش از ۱؛ ۰ = آخرین صفحهٔ خوانده‌شده).
     * اگر کتاب هنوز در کتابخانه نیست، تب «مخزن گیت‌هاب» باز می‌شود و false برمی‌گردد.
     * فقط از Activity صدا زده شود.
     */
    suspend fun open(ctx: Context, title: String, key: String, page: Int): Boolean {
        val pdf = findLocal(ctx, title, key)
        if (pdf != null) {
            val i = Intent(ctx, PdfReaderActivity::class.java).putExtra(PdfReaderActivity.EXTRA_PDF_ID, pdf.id)
            if (page > 0) i.putExtra(PdfReaderActivity.EXTRA_START_PAGE, page - 1)
            ctx.startActivity(i)
            return true
        }
        ctx.startActivity(LibraryActivity.intent(ctx, TAB_GITHUB))
        return false
    }
}
