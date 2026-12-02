package com.example.persianfontkeyboard.library.reader

import android.content.Context
import android.util.LruCache
import com.example.persianfontkeyboard.library.domain.model.NormRect
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineNode
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.File
import java.io.IOException

/** یک سطر از فهرست مطالب (TOC). page از ۰ شروع می‌شود؛ -۱ یعنی مقصد پیدا نشد. */
data class TocItem(val title: String, val page: Int, val level: Int)

/** یک نتیجهٔ جستجو: صفحه، جای شروع/طول در متن همان صفحه و چند کلمهٔ اطراف. */
data class SearchHit(val page: Int, val start: Int, val length: Int, val snippet: String, val snippetOffset: Int)

/** پیام ساده برای رمز نادرست/لازم؛ رابط کاربری با این دو حالت فرق می‌گذارد. */
class PdfPasswordException(val wrong: Boolean) : IOException("password")

/**
 * ابزارهای مبتنی بر PdfBox (جاوای خالص، بدون کتابخانهٔ بومی):
 *  • رمزگشایی PDF رمزدار به یک نسخهٔ موقت (فقط برای نمایش؛ فایل اصلی دست‌نخورده و رمزدار می‌ماند)
 *  • خواندن فهرست مطالب (Outline)
 *  • استخراج متن و جای هر نویسه برای جستجو و هایلایت نتایج
 * نمایش صفحه‌ها همچنان با PdfRenderer خود اندروید است (بدون افزایش حجم بومی).
 */
object PdfBoxTools {

    @Volatile
    private var inited = false

    fun init(ctx: Context) {
        if (inited) return
        synchronized(this) {
            if (!inited) {
                PDFBoxResourceLoader.init(ctx.applicationContext)
                inited = true
            }
        }
    }

    /** باز کردن سند؛ رمز نادرست/لازم → [PdfPasswordException]. */
    fun openDoc(ctx: Context, file: File, password: String?): PDDocument {
        init(ctx)
        try {
            return PDDocument.load(file, password ?: "", MemoryUsageSetting.setupTempFileOnly())
        } catch (e: InvalidPasswordException) {
            throw PdfPasswordException(wrong = !password.isNullOrEmpty())
        }
    }

    /** آیا فایل برای باز شدن به رمز نیاز دارد؟ (رمز خالی را هم امتحان می‌کند) */
    fun needsPassword(ctx: Context, file: File): Boolean = try {
        openDoc(ctx, file, null).close()
        false
    } catch (e: PdfPasswordException) {
        true
    } catch (e: Exception) {
        false
    }

    /**
     * نسخهٔ بدون رمز را فقط برای نمایش در [dest] (پوشهٔ cache) می‌سازد.
     * فایل اصلی تغییری نمی‌کند، پس اشتراک‌گذاری و ذخیره همچنان نسخهٔ رمزدار را می‌دهد.
     */
    fun decryptTo(ctx: Context, src: File, password: String, dest: File): Int {
        openDoc(ctx, src, password).use { doc ->
            val pages = doc.numberOfPages
            doc.setAllSecurityToBeRemoved(true)
            dest.parentFile?.mkdirs()
            doc.save(dest)
            return pages
        }
    }

    fun readToc(doc: PDDocument): List<TocItem> {
        val outline = doc.documentCatalog.documentOutline ?: return emptyList()
        val out = ArrayList<TocItem>()
        fun walk(node: PDOutlineNode, level: Int) {
            var item: PDOutlineItem? = node.firstChild
            var guard = 0
            while (item != null && guard++ < 5000) {
                val page = try {
                    val p = item.findDestinationPage(doc)
                    if (p == null) -1 else doc.pages.indexOf(p)
                } catch (e: Exception) {
                    -1
                }
                out.add(TocItem((item.title ?: "").trim().ifEmpty { "—" }, page, level))
                if (item.hasChildren() && level < 8) walk(item, level + 1)
                item = item.nextSibling
            }
        }
        walk(outline, 0)
        return out
    }
}

/** متن یک صفحه همراه با مستطیل نسبی (۰ تا ۱) هر نویسه؛ rects[i] برای نویسهٔ i است (null برای فاصله‌ها). */
class PageText(val text: String, val rects: Array<NormRect?>)

/**
 * موتور جستجوی متن یک PDF. سند PdfBox فقط هنگام نیاز باز می‌شود و پشت یک قفل است (PdfBox هم‌زمان امن نیست).
 * متن صفحه‌ها در حافظه کش می‌شود تا جستجوی بعدی سریع باشد.
 */
class PdfTextEngine(private val ctx: Context, private val file: File, private val password: String?) {

    private val lock = Any()
    private var doc: PDDocument? = null

    @Volatile
    private var closed = false

    // کش متن؛ اندازه بر حسب تعداد نویسه (حدود ۶ میلیون نویسه)
    private val textCache = object : LruCache<Int, String>(6_000_000) {
        override fun sizeOf(key: Int, value: String): Int = value.length + 16
    }

    // کش مستطیل‌ها فقط برای چند صفحهٔ اخیر (حافظه‌بر است)
    private val rectCache = object : LruCache<Int, PageText>(6) {}

    private fun document(): PDDocument {
        check(!closed) { "engine closed" }
        return doc ?: PdfBoxTools.openDoc(ctx, file, password).also { doc = it }
    }

    val toc: List<TocItem>
        get() = synchronized(lock) { PdfBoxTools.readToc(document()) }

    val pageCount: Int
        get() = synchronized(lock) { document().numberOfPages }

    private class Extractor : PDFTextStripper() {
        val sb = StringBuilder()
        val rects = ArrayList<NormRect?>()

        init {
            sortByPosition = true
        }

        override fun writeString(text: String, textPositions: MutableList<TextPosition>) {
            val rot = currentPage?.rotation ?: 0
            for (tp in textPositions) {
                val u = tp.unicode ?: continue
                if (u.isEmpty()) continue
                val pw = tp.pageWidth
                val ph = tp.pageHeight
                val swap = rot % 180 != 0
                val dw = if (swap) ph else pw
                val dh = if (swap) pw else ph
                val r: NormRect? = if (dw > 0f && dh > 0f) {
                    val x = tp.xDirAdj
                    val y = tp.yDirAdj
                    val h = tp.heightDir
                    NormRect(
                        left = (x / dw).coerceIn(0f, 1f),
                        top = ((y - h) / dh).coerceIn(0f, 1f),
                        right = ((x + tp.widthDirAdj) / dw).coerceIn(0f, 1f),
                        bottom = ((y + h * 0.25f) / dh).coerceIn(0f, 1f)
                    )
                } else null
                for (ch in u) {
                    sb.append(ch)
                    rects.add(r)
                }
            }
        }

        override fun writeWordSeparator() {
            sb.append(' ')
            rects.add(null)
        }

        override fun writeLineSeparator() {
            sb.append('\n')
            rects.add(null)
        }

        override fun writeParagraphSeparator() {
            sb.append('\n')
            rects.add(null)
        }
    }

    private fun extract(page: Int): PageText = synchronized(lock) {
        val d = document()
        val ex = Extractor()
        ex.startPage = page + 1
        ex.endPage = page + 1
        try {
            ex.getText(d)
        } catch (e: Exception) {
            // صفحهٔ خراب: متن خالی
        }
        PageText(ex.sb.toString(), ex.rects.toTypedArray())
    }

    /** فقط متن (برای جستجو). */
    fun text(page: Int): String {
        textCache.get(page)?.let { return it }
        val t = extract(page)
        textCache.put(page, t.text)
        return t.text
    }

    /** متن به‌همراه مستطیل نویسه‌ها (برای هایلایت نتیجه). */
    fun pageWithRects(page: Int): PageText {
        rectCache.get(page)?.let { return it }
        val t = extract(page)
        textCache.put(page, t.text)
        rectCache.put(page, t)
        return t
    }

    /** مستطیل‌های یک نتیجه؛ نویسه‌های هم‌خط در یک مستطیل ادغام می‌شوند. */
    fun rectsFor(hit: SearchHit): List<NormRect> {
        val pt = pageWithRects(hit.page)
        val out = ArrayList<NormRect>()
        var cur: NormRect? = null
        val end = (hit.start + hit.length).coerceAtMost(pt.rects.size)
        for (i in hit.start.coerceAtLeast(0) until end) {
            val r = pt.rects[i] ?: continue
            val c = cur
            if (c == null) {
                cur = r
            } else {
                val h = (c.bottom - c.top).coerceAtLeast(0.001f)
                val sameLine = kotlin.math.abs(((r.top + r.bottom) / 2f) - ((c.top + c.bottom) / 2f)) < h * 0.6f
                cur = if (sameLine) {
                    NormRect(minOf(c.left, r.left), minOf(c.top, r.top), maxOf(c.right, r.right), maxOf(c.bottom, r.bottom))
                } else {
                    out.add(c)
                    r
                }
            }
        }
        cur?.let { out.add(it) }
        return out
    }

    fun close() {
        synchronized(lock) {
            closed = true
            runCatching { doc?.close() }
            doc = null
            textCache.evictAll()
            rectCache.evictAll()
        }
    }

    companion object {
        /** یکسان‌سازی فارسی/عربی با حفظ طول رشته (تا شمارهٔ نویسه‌ها با متن اصلی یکی بماند). */
        fun normalize(s: String): String {
            val sb = StringBuilder(s.length)
            for (c in s) {
                sb.append(
                    when (c) {
                        'ي', 'ى' -> 'ی'
                        'ك' -> 'ک'
                        'ۀ', 'ة' -> 'ه'
                        'أ', 'إ', 'ٱ' -> 'ا'
                        'ؤ' -> 'و'
                        '\u200c', '\u00a0' -> ' '
                        else -> c.lowercaseChar()
                    }
                )
            }
            return sb.toString()
        }

        private fun hasRtl(s: String) = s.any { it in '\u0590'..'\u08FF' || it in '\uFB1D'..'\uFEFF' }

        /** همهٔ جاهایی که [query] در [pageText] هست. برای متن راست‌به‌چپ، ترتیب برعکس (ظاهری) هم امتحان می‌شود. */
        fun findAll(page: Int, pageText: String, query: String, maxHits: Int): List<SearchHit> {
            val q = normalize(query.trim())
            if (q.isEmpty()) return emptyList()
            val hay = normalize(pageText)
            val needles = if (hasRtl(q) && q.length > 1) listOf(q, q.reversed()) else listOf(q)
            val starts = sortedSetOf<Int>()
            for (n in needles) {
                var from = 0
                while (starts.size < maxHits) {
                    val i = hay.indexOf(n, from)
                    if (i < 0) break
                    starts.add(i)
                    from = i + n.length.coerceAtLeast(1)
                }
            }
            return starts.map { i ->
                val a = (i - 30).coerceAtLeast(0)
                val b = (i + q.length + 40).coerceAtMost(pageText.length)
                // فقط جایگزینی نویسه‌به‌نویسه تا جای نتیجه در نمایش خلاصه درست بماند
                val snip = pageText.substring(a, b).replace('\n', ' ')
                SearchHit(page, i, q.length, snip, i - a)
            }
        }
    }
}
