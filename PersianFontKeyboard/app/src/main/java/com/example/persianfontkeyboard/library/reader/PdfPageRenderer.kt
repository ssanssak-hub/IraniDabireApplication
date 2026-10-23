package com.example.persianfontkeyboard.library.reader

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * پوشش امن روی PdfRenderer داخلی اندروید (بدون افزایش حجم APK).
 * PdfRenderer در هر لحظه فقط یک صفحهٔ باز را اجازه می‌دهد، پس همهٔ دسترسی‌ها
 * پشت یک قفل است. صفحه‌های رندرشده در یک LruCache (حدود یک‌هشتم حافظهٔ برنامه) می‌مانند.
 */
class PdfPageRenderer(file: File) {

    private val lock = ReentrantLock()
    private val pfd: ParcelFileDescriptor =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    private val renderer: PdfRenderer = try {
        PdfRenderer(pfd)
    } catch (e: Exception) {
        pfd.close()
        throw e
    }

    @Volatile
    private var closed = false

    val pageCount: Int = renderer.pageCount

    private val aspects = ConcurrentHashMap<Int, Float>()

    private val cache = object : LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 8).toInt().coerceAtLeast(8 * 1024 * 1024)
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    /** نسبت عرض به ارتفاع صفحه (برای تعیین اندازهٔ نمایش قبل از رندر). */
    suspend fun aspect(index: Int): Float {
        aspects[index]?.let { return it }
        return withContext(Dispatchers.IO) {
            lock.withLock {
                check(!closed) { "renderer closed" }
                renderer.openPage(index).use { it.width.toFloat() / it.height.toFloat() }
            }.also { aspects[index] = it }
        }
    }

    /** رندر صفحه با اندازهٔ دقیق پیکسلی (زمینهٔ سفید؛ بعضی PDFها پس‌زمینه ندارند). */
    suspend fun render(index: Int, widthPx: Int, heightPx: Int): Bitmap = withContext(Dispatchers.IO) {
        val key = "$index:$widthPx:$heightPx"
        cache.get(key)?.let { return@withContext it }
        lock.withLock {
            check(!closed) { "renderer closed" }
            renderer.openPage(index).use { page ->
                val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                cache.put(key, bitmap)
                bitmap
            }
        }
    }

    fun close() {
        lock.withLock {
            if (closed) return
            closed = true
            cache.evictAll()
            runCatching { renderer.close() }
            runCatching { pfd.close() }
        }
    }
}
