package com.example.persianfontkeyboard.stylus

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.os.Handler
import android.os.Looper
import com.example.persianfontkeyboard.AppLang
import java.io.File
import java.io.OutputStream
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * چند صفحه‌ای: هر صفحه دو فایل دارد (نوشته‌ها به‌صورت PNG شفاف، و تصویر پس‌زمینهٔ اختیاری JPEG).
 * فقط صفحهٔ فعلی در حافظه می‌ماند؛ با رفتن به صفحهٔ دیگر، این صفحه روی دیسک ذخیره می‌شود
 * (تاریخچهٔ برگرداندن و لایه‌های آن صفحه در این حالت از بین می‌رود).
 * تمام کارهای فایل در یک ریسمان ترتیبی انجام می‌شود تا نوشتن و خواندن با هم قاطی نشوند.
 */
class StylusPages(private val ctx: Context) {

    companion object {
        const val MAX_PAGES = 30
        private const val K_ORDER = "pages_order"
        private const val K_NEXT = "pages_next"
        private const val K_INDEX = "pages_index"
    }

    private val sp = StylusPrefs.prefs(ctx)
    private val ids = ArrayList<Int>()
    private var nextId = 1
    private val main = Handler(Looper.getMainLooper())
    private val dir = File(ctx.filesDir, "stylus").apply { mkdirs() }
    private val io: ExecutorService = Executors.newSingleThreadExecutor()

    var index = 0
        private set

    val count: Int get() = ids.size

    init {
        ids.addAll(sp.getString(K_ORDER, "").orEmpty().split(",").mapNotNull { it.toIntOrNull() })
        nextId = sp.getInt(K_NEXT, 1)
        index = sp.getInt(K_INDEX, 0)
        if (ids.isEmpty()) {
            val id = nextId++
            ids.add(id)
            // نسخهٔ پیش‌از-چندصفحه‌ای: یک فایل ذخیرهٔ خودکار
            val old = File(ctx.filesDir, "stylus_autosave.png")
            if (old.exists()) old.renameTo(inkFile(id))
            index = 0
        }
        index = index.coerceIn(0, ids.lastIndex)
        persist()
    }

    private fun persist() {
        sp.edit()
            .putString(K_ORDER, ids.joinToString(","))
            .putInt(K_NEXT, nextId)
            .putInt(K_INDEX, index)
            .apply()
    }

    private fun inkFile(id: Int) = File(dir, "page_$id.png")
    private fun bgFile(id: Int) = File(dir, "bg_$id.jpg")

    fun currentId(): Int = ids[index]

    // ----- ذخیره و بارگذاری

    /** صفحهٔ فعلی را (نوشته‌ها و تصویر پس‌زمینه) روی دیسک می‌نویسد. [ink] باید نسخهٔ جداگانه (copy) باشد. */
    fun saveCurrent(ink: Bitmap?, bg: Bitmap?) {
        val id = currentId()
        io.execute {
            try {
                val f = inkFile(id)
                if (ink == null) f.delete() else f.outputStream().use { ink.compress(Bitmap.CompressFormat.PNG, 100, it) }
                val b = bgFile(id)
                if (bg == null) b.delete() else b.outputStream().use { bg.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            } catch (_: Exception) {
            }
        }
    }

    /** صفحهٔ فعلی را می‌خواند و روی ریسمان اصلی تحویل می‌دهد. */
    fun loadCurrent(onLoaded: (ink: Bitmap?, bg: Bitmap?) -> Unit) {
        val id = currentId()
        io.execute {
            var ink: Bitmap? = null
            var bg: Bitmap? = null
            try {
                val f = inkFile(id)
                if (f.exists()) ink = BitmapFactory.decodeFile(f.absolutePath)
                val b = bgFile(id)
                if (b.exists()) bg = BitmapFactory.decodeFile(b.absolutePath)
            } catch (_: Exception) {
            }
            main.post { onLoaded(ink, bg) }
        }
    }

    // ----- مدیریت صفحه‌ها

    fun goTo(i: Int) {
        index = i.coerceIn(0, ids.lastIndex)
        persist()
    }

    /** صفحهٔ تازه بعد از صفحهٔ فعلی؛ اگر به سقف رسیده باشد false. */
    fun addAfterCurrent(): Boolean {
        if (ids.size >= MAX_PAGES) return false
        val id = nextId++
        ids.add(index + 1, id)
        index += 1
        persist()
        return true
    }

    /** صفحهٔ تازه‌ای بعد از صفحهٔ فعلی با همان محتوا؛ اگر به سقف رسیده باشد false. */
    fun duplicateCurrent(ink: Bitmap?, bg: Bitmap?): Boolean {
        saveCurrent(ink, bg)
        if (!addAfterCurrent()) return false
        saveCurrent(ink, bg)
        return true
    }

    /** صفحهٔ فعلی حذف می‌شود؛ اگر آخرین صفحه بود، یک صفحهٔ خالی جایش می‌آید. */
    fun deleteCurrent() {
        val id = currentId()
        io.execute {
            inkFile(id).delete()
            bgFile(id).delete()
        }
        ids.removeAt(index)
        if (ids.isEmpty()) ids.add(nextId++)
        index = index.coerceIn(0, ids.lastIndex)
        persist()
    }

    // ----- PDF

    /**
     * همهٔ صفحه‌ها را در یک PDF (A4) می‌نویسد. [currentComposite] خروجی کامل صفحهٔ فعلی است
     * (چون هنوز روی دیسک نیامده). این تابع باید روی ریسمان پس‌زمینه صدا زده شود.
     */
    fun writePdf(currentComposite: Bitmap, paper: Int, out: OutputStream) {
        // نوشتن‌های در صف تمام شود تا فایل‌ها کامل باشند
        io.submit(Runnable { }).get()
        val doc = PdfDocument()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val rect = RectF(0f, 0f, 595f, 842f)
        try {
            for ((n, id) in ids.withIndex()) {
                val info = PdfDocument.PageInfo.Builder(595, 842, n + 1).create()
                val pg = doc.startPage(info)
                if (id == currentId()) {
                    pg.canvas.drawBitmap(currentComposite, null, rect, paint)
                } else {
                    val comp = composeFromFiles(id, paper)
                    pg.canvas.drawBitmap(comp, null, rect, paint)
                    comp.recycle()
                }
                doc.finishPage(pg)
            }
            doc.writeTo(out)
        } finally {
            doc.close()
        }
    }

    private fun composeFromFiles(id: Int, paper: Int): Bitmap {
        val w = StylusCanvasView.PAGE_W
        val h = StylusCanvasView.PAGE_H
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        StylusPaper.draw(c, paper, w, h)
        val bgF = bgFile(id)
        if (bgF.exists()) BitmapFactory.decodeFile(bgF.absolutePath)?.let {
            StylusPaper.drawFit(c, it, w, h)
            it.recycle()
        }
        val inkF = inkFile(id)
        if (inkF.exists()) BitmapFactory.decodeFile(inkF.absolutePath)?.let {
            c.drawBitmap(it, 0f, 0f, null)
            it.recycle()
        }
        return out
    }

    /** پایان کار؛ نوشتن‌های در صف هنوز تمام می‌شود. */
    fun shutdown() {
        io.shutdown()
    }
}

/** پریست‌های قلم: چند پریست آمادهٔ برنامه + پریست‌هایی که کاربر ذخیره کرده. */
object StylusPresetStore {

    private fun fa(n: String, e: String) = AppLang.t(n, e)

    fun builtIns(): List<StylusPreset> {
        val d = StylusConfig()
        return listOf(
            StylusPreset(fa("نوشتن (خودنویس)", "Writing (fountain)"),
                d.copy(pen = StylusPenType.FOUNTAIN, baseSize = 5f, smoothing = 0.5f), true),
            StylusPreset(fa("خودکار دقیق", "Fine ballpoint"),
                d.copy(pen = StylusPenType.BALLPOINT, baseSize = 3f, smoothing = 0.2f, color = 0xFF1565C0.toInt()), true),
            StylusPreset(fa("طراحی با مداد", "Pencil sketch"),
                d.copy(pen = StylusPenType.PENCIL, baseSize = 4f, tiltSensitivity = 0.8f, texture = 0.7f), true),
            StylusPreset(fa("قلم‌موی نقاشی", "Paint brush"),
                d.copy(pen = StylusPenType.BRUSH, baseSize = 14f, texture = 0.5f, color = 0xFFD32F2F.toInt()), true),
            StylusPreset(fa("هایلایتر زرد", "Yellow highlighter"),
                d.copy(pen = StylusPenType.HIGHLIGHTER, baseSize = 8f, color = 0xFFFBC02D.toInt()), true),
            StylusPreset(fa("خوشنویسی", "Calligraphy"),
                d.copy(pen = StylusPenType.CALLIGRAPHY, baseSize = 9f, smoothing = 0.6f), true)
        )
    }

    fun user(c: Context): List<StylusPreset> = StylusPrefs.loadPresets(c)

    fun all(c: Context): List<StylusPreset> = builtIns() + user(c)

    /** پریست را با همین نام می‌سازد یا جایگزین می‌کند. */
    fun saveUser(c: Context, name: String, cfg: StylusConfig) {
        val n = name.trim().take(40)
        if (n.isEmpty()) return
        val list = user(c).filter { it.name != n } + StylusPreset(n, cfg)
        StylusPrefs.savePresets(c, list)
    }

    fun deleteUser(c: Context, name: String) {
        StylusPrefs.savePresets(c, user(c).filter { it.name != name })
    }
}
