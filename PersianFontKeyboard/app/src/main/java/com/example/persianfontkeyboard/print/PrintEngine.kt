package com.example.persianfontkeyboard.print

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.pdf.PrintedPdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import androidx.exifinterface.media.ExifInterface
import com.example.persianfontkeyboard.TehranTime
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import java.io.FileInputStream
import kotlin.math.abs
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import com.example.persianfontkeyboard.AppLang

// =====================================================================================
//  منبع‌های صفحه
// =====================================================================================

/** منبع صفحه‌ها برای چاپ دوبعدی: PDF، عکس، متن، کد، صفحهٔ تست. */
interface PageSource {
    val pageCount: Int

    /** اندازهٔ ناحیهٔ محتوا (نقطه = ۱/۷۲ اینچ)؛ برای منبع‌هایی که خودشان صفحه‌بندی می‌کنند (متن). */
    fun prepare(contentWpts: Float, contentHpts: Float) {}

    /** اندازهٔ طبیعی صفحه به نقطه (عرض، ارتفاع). */
    fun naturalSize(index: Int): FloatArray

    /** صفحه را در بیت‌مپ w×h پیکسل رسم می‌کند (نسبت w/h برابر نسبت طبیعی است). */
    fun render(index: Int, widthPx: Int, heightPx: Int): Bitmap?

    /** آیا می‌تواند صفحه را «نواری» رسم کند (برای وضوح خیلی بالا با حافظهٔ کم)؟ */
    val supportsBands: Boolean get() = false

    /** نوار [top, top+bandH) از صفحه‌ای که در w×h پیکسل رسم می‌شد؛ بیت‌مپ w×bandH. */
    fun renderBand(index: Int, widthPx: Int, heightPx: Int, top: Int, bandH: Int): Bitmap? = null

    /** اندازهٔ پیکسلی واقعی منبع (برای جلوگیری از بزرگ‌کردن بی‌فایدهٔ عکس) یا null. */
    fun nativePixels(index: Int): IntArray? = null

    fun close()
}

class PdfSource(private val ctx: Context, private val uri: Uri) : PageSource {
    private var pfd: ParcelFileDescriptor? = null
    private var renderer: PdfRenderer? = null
    private val sizes = ArrayList<FloatArray>()
    private val lock = Any()
    private var tmp: File? = null

    init {
        try {
            openDirect()
        } catch (e: SecurityException) {
            closeQuiet()
            throw IllegalStateException(AppLang.t("این PDF رمزدار است؛ ابتدا رمز آن را بردارید.", "This PDF is password-protected; remove its password first."))
        } catch (e: Exception) {
            closeQuiet()
            try {
                openViaCopy()
            } catch (e2: SecurityException) {
                closeQuiet()
                throw IllegalStateException(AppLang.t("این PDF رمزدار است؛ ابتدا رمز آن را بردارید.", "This PDF is password-protected; remove its password first."))
            } catch (e2: Exception) {
                closeQuiet()
                throw IllegalStateException(AppLang.t("فایل PDF باز نشد یا خراب است.", "The PDF file couldn't be opened or is corrupt."))
            }
        }
        val r = renderer!!
        for (i in 0 until r.pageCount) {
            val p = r.openPage(i)
            try {
                sizes.add(floatArrayOf(p.width.toFloat(), p.height.toFloat()))
            } finally {
                p.close()
            }
        }
    }

    private fun openDirect() {
        val d = ctx.contentResolver.openFileDescriptor(uri, "r") ?: throw IllegalStateException("null fd")
        pfd = d
        renderer = PdfRenderer(d)
    }

    private fun openViaCopy() {
        val f = File(ctx.cacheDir, "print_src_${System.currentTimeMillis()}.pdf")
        ctx.contentResolver.openInputStream(uri)!!.use { input ->
            FileOutputStream(f).use { out -> input.copyTo(out) }
        }
        tmp = f
        val d = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
        pfd = d
        renderer = PdfRenderer(d)
    }

    private fun closeQuiet() {
        try { renderer?.close() } catch (_: Exception) {}
        try { pfd?.close() } catch (_: Exception) {}
        renderer = null
        pfd = null
    }

    override val pageCount: Int get() = sizes.size

    override fun naturalSize(index: Int): FloatArray = sizes[index]

    fun pageSizes(): List<FloatArray> = sizes

    /** خود فایل PDF روی دیسک (برای چاپ برداری مستقیم)؛ در صورت نیاز یک نسخهٔ موقت می‌سازد. */
    fun asFile(): File? {
        try {
            if (uri.scheme == "file") {
                val p = uri.path
                if (p != null) return File(p)
            }
            tmp?.let { return it }
            val f = File(ctx.cacheDir, "print_pass_${System.currentTimeMillis()}.pdf")
            ctx.contentResolver.openInputStream(uri)!!.use { i -> FileOutputStream(f).use { o -> i.copyTo(o) } }
            tmp = f
            return f
        } catch (_: Exception) {
            return null
        }
    }

    override val supportsBands: Boolean get() = true

    override fun renderBand(index: Int, widthPx: Int, heightPx: Int, top: Int, bandH: Int): Bitmap? {
        val r = renderer ?: return null
        val bmp = Bitmap.createBitmap(max(1, widthPx), max(1, bandH), Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.WHITE)
        val nat = sizes[index]
        val m = Matrix()
        m.setScale(widthPx / nat[0], heightPx / nat[1])
        m.postTranslate(0f, -top.toFloat())
        synchronized(lock) {
            val p = r.openPage(index)
            try {
                p.render(bmp, null, m, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
            } finally {
                p.close()
            }
        }
        return bmp
    }

    override fun render(index: Int, widthPx: Int, heightPx: Int): Bitmap? {
        val r = renderer ?: return null
        val bmp = Bitmap.createBitmap(max(1, widthPx), max(1, heightPx), Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.WHITE)
        synchronized(lock) {
            val p = r.openPage(index)
            try {
                p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
            } finally {
                p.close()
            }
        }
        return bmp
    }

    override fun close() {
        closeQuiet()
        try { tmp?.delete() } catch (_: Exception) {}
    }
}

class ImageSource(private val ctx: Context, private val uris: List<Uri>) : PageSource {
    private val pxSizes = ArrayList<IntArray>()
    private val rots = ArrayList<Int>()

    init {
        for (u in uris) {
            val o = BitmapFactory.Options()
            o.inJustDecodeBounds = true
            ctx.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, o) }
            if (o.outWidth <= 0 || o.outHeight <= 0) throw IllegalStateException(AppLang.t("عکس خوانده نشد", "The photo couldn't be read"))
            var deg = 0
            try {
                ctx.contentResolver.openInputStream(u)?.use { s ->
                    val ex = ExifInterface(s)
                    deg = when (ex.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                        ExifInterface.ORIENTATION_ROTATE_90 -> 90
                        ExifInterface.ORIENTATION_ROTATE_180 -> 180
                        ExifInterface.ORIENTATION_ROTATE_270 -> 270
                        else -> 0
                    }
                }
            } catch (_: Exception) {
            }
            rots.add(deg)
            if (deg == 90 || deg == 270) pxSizes.add(intArrayOf(o.outHeight, o.outWidth))
            else pxSizes.add(intArrayOf(o.outWidth, o.outHeight))
        }
    }

    override val pageCount: Int get() = uris.size

    override fun nativePixels(index: Int): IntArray? = pxSizes[index]

    /** فرض می‌کنیم عکس‌ها ۳۰۰ نقطه در اینچ هستند (برای «اندازهٔ واقعی»). */
    override fun naturalSize(index: Int): FloatArray {
        val p = pxSizes[index]
        return floatArrayOf(p[0] * 72f / 300f, p[1] * 72f / 300f)
    }

    override fun render(index: Int, widthPx: Int, heightPx: Int): Bitmap? {
        val deg = rots[index]
        val o = BitmapFactory.Options()
        o.inJustDecodeBounds = true
        ctx.contentResolver.openInputStream(uris[index])?.use { BitmapFactory.decodeStream(it, null, o) }
        val srcW = if (deg == 90 || deg == 270) o.outHeight else o.outWidth
        var sample = 1
        while (srcW / (sample * 2) >= widthPx && sample < 64) sample *= 2
        val o2 = BitmapFactory.Options()
        o2.inSampleSize = sample
        o2.inPreferredConfig = Bitmap.Config.ARGB_8888
        var decoded = ctx.contentResolver.openInputStream(uris[index])?.use { BitmapFactory.decodeStream(it, null, o2) }
            ?: return null
        if (deg != 0) {
            val m = Matrix()
            m.postRotate(deg.toFloat())
            val r = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, m, true)
            if (r !== decoded) decoded.recycle()
            decoded = r
        }
        val out = Bitmap.createBitmap(max(1, widthPx), max(1, heightPx), Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(Color.WHITE)
        c.drawBitmap(decoded, null, RectF(0f, 0f, out.width.toFloat(), out.height.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
        decoded.recycle()
        return out
    }

    override fun close() {}
}

class TextSource(
    private val text: String,
    private val typeface: Typeface,
    private val s: PrintSettings
) : PageSource {
    private var pw = 500f
    private var ph = 700f
    private var layout: StaticLayout? = null
    private val starts = ArrayList<Int>()

    override val pageCount: Int get() = if (starts.size < 2) 1 else starts.size - 1

    override fun prepare(contentWpts: Float, contentHpts: Float) {
        pw = max(50f, contentWpts)
        ph = max(50f, contentHpts)
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
        paint.typeface = typeface
        paint.textSize = s.textSizePt.coerceIn(4f, 96f)
        paint.color = Color.BLACK
        val dir = when (s.textDir) {
            TextDir.RTL -> TextDirectionHeuristics.RTL
            TextDir.LTR -> TextDirectionHeuristics.LTR
            TextDir.AUTO -> TextDirectionHeuristics.FIRSTSTRONG_RTL
        }
        val align = when (s.textAlign) {
            TextAlignMode.START -> Layout.Alignment.ALIGN_NORMAL
            TextAlignMode.CENTER -> Layout.Alignment.ALIGN_CENTER
            TextAlignMode.END -> Layout.Alignment.ALIGN_OPPOSITE
        }
        val t = if (text.isEmpty()) " " else text
        val l = StaticLayout.Builder.obtain(t, 0, t.length, paint, pw.toInt())
            .setAlignment(align)
            .setTextDirection(dir)
            .setLineSpacing(0f, s.textLineSpacing.coerceIn(0.8f, 3f))
            .setIncludePad(false)
            .build()
        layout = l
        starts.clear()
        starts.add(0)
        var pageTop = 0f
        for (i in 0 until l.lineCount) {
            val bottom = l.getLineBottom(i).toFloat()
            if (bottom - pageTop > ph && i > starts.last()) {
                starts.add(i)
                pageTop = l.getLineTop(i).toFloat()
            }
        }
        starts.add(l.lineCount)
    }

    override fun naturalSize(index: Int): FloatArray = floatArrayOf(pw, ph)

    override val supportsBands: Boolean get() = true

    override fun render(index: Int, widthPx: Int, heightPx: Int): Bitmap? = renderBand(index, widthPx, heightPx, 0, heightPx)

    override fun renderBand(index: Int, widthPx: Int, heightPx: Int, top: Int, bandH: Int): Bitmap? {
        val l = layout ?: return null
        val bmp = Bitmap.createBitmap(max(1, widthPx), max(1, bandH), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.WHITE)
        c.translate(0f, -top.toFloat())
        c.scale(widthPx / pw, heightPx / ph)
        val first = starts[index.coerceIn(0, starts.size - 2)]
        val end = starts[(index + 1).coerceIn(1, starts.size - 1)]
        if (end > first) {
            val lineTop = l.getLineTop(first).toFloat()
            val h = l.getLineBottom(end - 1) - lineTop
            c.save()
            c.clipRect(0f, 0f, pw, h)
            c.translate(0f, -lineTop)
            l.draw(c)
            c.restore()
        }
        return bmp
    }

    override fun close() {}
}

/** یک صفحه با یک کد (QR و …) وسط صفحه. */
class CodePageSource(
    private val text: String,
    private val kind: CodeKind,
    private val ec: String,
    private val sizeMm: Float,
    private val pageWpts: Float,
    private val pageHpts: Float
) : PageSource {
    private val matrix: CodeMatrix = CodeDrawer.encode(kind, text, ec)
    override val pageCount: Int get() = 1
    override fun naturalSize(index: Int): FloatArray = floatArrayOf(pageWpts, pageHpts)
    override val supportsBands: Boolean get() = true

    override fun render(index: Int, widthPx: Int, heightPx: Int): Bitmap? = renderBand(index, widthPx, heightPx, 0, heightPx)

    override fun renderBand(index: Int, widthPx: Int, heightPx: Int, top: Int, bandH: Int): Bitmap? {
        val bmp = Bitmap.createBitmap(max(1, widthPx), max(1, bandH), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.WHITE)
        c.translate(0f, -top.toFloat())
        c.scale(widthPx / pageWpts, heightPx / pageHpts)
        val side = sizeMm.coerceIn(10f, 400f) * 72f / 25.4f
        var w = if (kind.is2D && kind != CodeKind.PDF_417) side else side * 1.6f
        var h = side
        // کد بزرگ‌تر از کاغذ بریده و غیرقابل‌خواندن می‌شد؛ با حاشیه جا داده می‌شود
        val fit = min(1f, min((pageWpts - 36f) / w, (pageHpts - 36f) / h))
        w *= fit
        h *= fit
        val r = RectF((pageWpts - w) / 2f, (pageHpts - h) / 2f, (pageWpts + w) / 2f, (pageHpts + h) / 2f)
        CodeDrawer.draw(c, kind, matrix, r, 2)
        return bmp
    }

    override fun close() {}
}

/** صفحهٔ تست چاپگر: رنگ‌ها، طیف خاکستری، خطوط ریز، ستارهٔ وضوح، شبکهٔ هم‌ترازی و متن. */
class TestPageSource : PageSource {
    private val w = 595f
    private val h = 842f
    override val pageCount: Int get() = 1
    override fun naturalSize(index: Int): FloatArray = floatArrayOf(w, h)
    override fun close() {}

    override val supportsBands: Boolean get() = true

    override fun render(index: Int, widthPx: Int, heightPx: Int): Bitmap? = renderBand(index, widthPx, heightPx, 0, heightPx)

    override fun renderBand(index: Int, widthPx: Int, heightPx: Int, top: Int, bandH: Int): Bitmap? {
        val bmp = Bitmap.createBitmap(max(1, widthPx), max(1, bandH), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.WHITE)
        c.translate(0f, -top.toFloat())
        c.scale(widthPx / w, heightPx / h)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        fill.style = Paint.Style.FILL
        val line = Paint(Paint.ANTI_ALIAS_FLAG)
        line.style = Paint.Style.STROKE
        line.color = Color.BLACK
        val text = Paint(Paint.ANTI_ALIAS_FLAG)
        text.color = Color.BLACK

        text.textSize = 20f
        text.typeface = Typeface.DEFAULT_BOLD
        text.textAlign = Paint.Align.CENTER
        c.drawText(AppLang.t("صفحهٔ تست چاپگر — Dabireh Print Test", "Printer test page — Dabireh Print Test"), w / 2f, 52f, text)
        text.typeface = Typeface.DEFAULT
        text.textSize = 8f

        // لبهٔ ۵ میلی‌متری و علامت‌های گوشه
        line.strokeWidth = 0.5f
        val e = 14.2f
        c.drawRect(e, e, w - e, h - e, line)
        line.strokeWidth = 1f
        val corners = arrayOf(floatArrayOf(e, e), floatArrayOf(w - e, e), floatArrayOf(e, h - e), floatArrayOf(w - e, h - e))
        for (p in corners) {
            c.drawLine(p[0] - 10f, p[1], p[0] + 10f, p[1], line)
            c.drawLine(p[0], p[1] - 10f, p[0], p[1] + 10f, line)
        }

        // لکه‌های رنگ
        val names = arrayOf("C", "M", "Y", "K", "R", "G", "B", "Rich")
        val cols = intArrayOf(
            0xFF00AEEF.toInt(), 0xFFEC008C.toInt(), 0xFFFFF200.toInt(), Color.BLACK,
            0xFFED1C24.toInt(), 0xFF00A651.toInt(), 0xFF2E3192.toInt(), 0xFF101010.toInt()
        )
        for (i in cols.indices) {
            fill.color = cols[i]
            val x = 40f + i * 64f
            c.drawRect(x, 80f, x + 56f, 130f, fill)
            c.drawText(names[i], x + 28f, 142f, text)
        }

        // گرادیان‌ها
        val grads = intArrayOf(0xFF00AEEF.toInt(), 0xFFEC008C.toInt(), 0xFFFFF200.toInt(), Color.BLACK)
        for (i in grads.indices) {
            fill.shader = LinearGradient(40f, 0f, w - 40f, 0f, Color.WHITE, grads[i], Shader.TileMode.CLAMP)
            c.drawRect(40f, 160f + i * 22f, w - 40f, 176f + i * 22f, fill)
        }
        fill.shader = null

        // طیف خاکستری ۲۱ پله
        for (i in 0..20) {
            val g = 255 - (i * 255 / 20)
            fill.color = Color.rgb(g, g, g)
            val x = 40f + i * 25f
            c.drawRect(x, 262f, x + 25f, 302f, fill)
        }
        c.drawText(AppLang.t("۰٪ ← ۱۰۰٪", "0% → 100%"), w / 2f, 316f, text)

        // خطوط ریز (بررسی نازل‌ها)
        val widths = floatArrayOf(0.25f, 0.5f, 0.75f, 1f, 1.5f, 2f)
        for (i in widths.indices) {
            line.strokeWidth = widths[i]
            val y = 332f + i * 9f
            c.drawLine(40f, y, 280f, y, line)
        }
        for (i in 0 until 40) {
            line.strokeWidth = 0.5f
            val x = 300f + i * 6f
            c.drawLine(x, 330f, x, 384f, line)
        }

        // ستارهٔ وضوح
        val cx = 140f
        val cy = 470f
        fill.color = Color.BLACK
        val spokes = 36
        for (i in 0 until spokes) {
            val a0 = (2.0 * Math.PI * i / spokes)
            val a1 = a0 + Math.PI / spokes
            val path = Path()
            path.moveTo(cx, cy)
            path.lineTo(cx + (70f * cos(a0)).toFloat(), cy + (70f * sin(a0)).toFloat())
            path.lineTo(cx + (70f * cos(a1)).toFloat(), cy + (70f * sin(a1)).toFloat())
            path.close()
            c.drawPath(path, fill)
        }
        c.drawText(AppLang.t("ستارهٔ وضوح", "Resolution star"), cx, cy + 86f, text)

        // شبکهٔ هم‌ترازی ۱۰ میلی‌متری
        line.strokeWidth = 0.4f
        val gx = 330f
        val gy = 400f
        val step = 28.35f
        for (i in 0..5) {
            c.drawLine(gx + i * step, gy, gx + i * step, gy + 5 * step, line)
            c.drawLine(gx, gy + i * step, gx + 5 * step, gy + i * step, line)
        }
        line.strokeWidth = 1f
        c.drawCircle(gx + 2.5f * step, gy + 2.5f * step, 2.5f * step, line)
        c.drawText(AppLang.t("شبکه ۱۰ میلی‌متری", "10 mm grid"), gx + 2.5f * step, gy + 5 * step + 14f, text)

        // الگوی چک‌بورد (بررسی نوارشدگی)
        for (i in 0 until 20) for (j in 0 until 4) {
            fill.color = if ((i + j) % 2 == 0) Color.BLACK else Color.WHITE
            c.drawRect(40f + i * 6f, 590f + j * 6f, 46f + i * 6f, 596f + j * 6f, fill)
        }
        fill.color = Color.BLACK
        c.drawRect(170f, 590f, 270f, 614f, fill)

        // نمونه متن در اندازه‌های مختلف
        text.textAlign = Paint.Align.LEFT
        val sizes = floatArrayOf(6f, 8f, 10f, 12f, 16f, 22f)
        var y = 650f
        for (sz in sizes) {
            text.textSize = sz
            c.drawText(AppLang.t("Dabireh 0123456789 — چاپگر دبیره ایرانی ${sz.toInt()}pt", "Dabireh 0123456789 — Iranian Script printer ${sz.toInt()}pt"), 40f, y, text)
            y += sz + 8f
        }
        return bmp
    }
}

/** تفسیر محدودهٔ صفحه‌ها («۱-۳، ۵، ۷-۹») — جدا نوشته شده تا قابل تست باشد. */
object PageRanges {
    fun parse(text: String, n: Int): List<Int> {
        if (text.isBlank()) return (0 until n).toList()
        val set = java.util.TreeSet<Int>()
        val norm = text.replace('،', ',').replace('؛', ',').replace(';', ',').replace('–', '-').replace('—', '-')
            .replace('۰', '0').replace('۱', '1').replace('۲', '2').replace('۳', '3').replace('۴', '4')
            .replace('۵', '5').replace('۶', '6').replace('۷', '7').replace('۸', '8').replace('۹', '9')
            .replace("تا", "-").replace("آخر", n.toString()).replace("اخر", n.toString())
            .replace("end", n.toString(), ignoreCase = true)
        for (tok in norm.split(',')) {
            val t = tok.trim()
            if (t.isEmpty()) continue
            val dash = t.indexOf('-')
            try {
                if (dash >= 0) {
                    val left = t.substring(0, dash).trim()
                    val right = t.substring(dash + 1).trim()
                    if (left.isEmpty() && right.isEmpty()) continue
                    val a = if (left.isEmpty()) 1 else left.toInt()
                    val b = if (right.isEmpty()) n else right.toInt()
                    // محدود به صفحه‌های موجود؛ عدد خیلی بزرگ نباید حلقه را قفل کند
                    for (p in max(1, min(a, b))..min(n, max(a, b))) set.add(p - 1)
                } else {
                    val p = t.toInt()
                    if (p in 1..n) set.add(p - 1)
                }
            } catch (_: Exception) {
            }
        }
        return set.toList()
    }
}

// =====================================================================================
//  رندرر برگه‌ها
// =====================================================================================

/** هر چیزی که بتواند برگه‌های چاپ را بکشد. */
interface SheetRenderer {
    val sheetCount: Int
    fun prepare(pageWpts: Float, pageHpts: Float)
    fun paint(canvas: Canvas, pageW: Float, pageH: Float, sheetIndex: Int, cancelled: () -> Boolean)

    /** بعد از finishPage صدا زده می‌شود تا بیت‌مپ‌های موقت آزاد شوند. */
    fun afterSheet()
    fun release()
}

/** چیدمان صفحه‌های یک [PageSource]: چند صفحه در برگه، کتابچه، پوستر، حاشیه، سرصفحه، واترمارک و … */
class RasterSheetRenderer(
    private val source: PageSource,
    private val s: PrintSettings,
    private val title: String
) : SheetRenderer {

    private class Cell(val page: Int, val tileC: Int, val tileR: Int)
    private class Sheet(val cells: List<Cell?>)

    private var sheets: List<Sheet> = emptyList()
    private var gridCols = 1
    private var gridRows = 1
    private val toRecycle = ArrayList<Bitmap>()
    private var cache: Bitmap? = null
    private var cacheKey = ""

    override val sheetCount: Int get() = sheets.size

    private fun mm(v: Float): Float = v * 72f / 25.4f

    private fun isPoster(): Boolean = s.layout == SheetLayout.ONE && s.posterCols * s.posterRows > 1

    private fun contentRect(pw: Float, ph: Float, sheetIndex: Int): RectF {
        var left = mm(s.marginLeftMm.coerceIn(0f, 100f))
        var right = mm(s.marginRightMm.coerceIn(0f, 100f))
        val gut = mm(s.gutterMm.coerceIn(0f, 60f))
        if (gut > 0f) {
            val onRight = s.mirrorGutter && s.duplex != DuplexChoice.NONE && sheetIndex % 2 == 1
            if (onRight) right += gut else left += gut
        }
        var top = mm(s.marginTopMm.coerceIn(0f, 100f))
        var bottom = mm(s.marginBottomMm.coerceIn(0f, 100f))
        if (s.headerText.isNotBlank()) top += mm(7f)
        if (s.footerText.isNotBlank() || s.pageNumbers) bottom += mm(7f)
        val r = RectF(left, top, pw - right, ph - bottom)
        if (r.width() < 20f || r.height() < 20f) return RectF(10f, 10f, pw - 10f, ph - 10f)
        return r
    }

    private fun gridFor(landscape: Boolean): IntArray = when (s.layout) {
        SheetLayout.ONE -> intArrayOf(1, 1)
        SheetLayout.UP2 -> if (landscape) intArrayOf(2, 1) else intArrayOf(1, 2)
        SheetLayout.UP4 -> intArrayOf(2, 2)
        SheetLayout.UP6 -> if (landscape) intArrayOf(3, 2) else intArrayOf(2, 3)
        SheetLayout.UP9 -> intArrayOf(3, 3)
        SheetLayout.UP16 -> intArrayOf(4, 4)
        SheetLayout.BOOKLET -> intArrayOf(2, 1)
        SheetLayout.FIXED -> intArrayOf(1, 1)
    }

    private fun parseRange(text: String, n: Int): List<Int> = PageRanges.parse(text, n)

    private fun pageOrder(n: Int): List<Int> {
        var l = parseRange(s.rangeText, n)
        l = when (s.pageSel) {
            PageSel.ALL -> l
            PageSel.ODD -> l.filter { (it + 1) % 2 == 1 }
            PageSel.EVEN -> l.filter { (it + 1) % 2 == 0 }
        }
        if (s.reverse) l = l.reversed()
        if (s.repeatEach > 1) {
            val rep = s.repeatEach.coerceIn(1, 200)
            val out = ArrayList<Int>(l.size * rep)
            for (p in l) for (k in 0 until rep) out.add(p)
            l = out
        }
        return l
    }

    override fun prepare(pageWpts: Float, pageHpts: Float) {
        val content = contentRect(pageWpts, pageHpts, 0)
        source.prepare(content.width(), content.height())
        val order = pageOrder(source.pageCount)
        val landscape = pageWpts > pageHpts
        val g = gridFor(landscape)
        gridCols = g[0]
        gridRows = g[1]
        if (s.layout == SheetLayout.FIXED) {
            val gp = mm(s.cellGapMm.coerceIn(0f, 30f))
            val cwF = mm(s.fixedWmm.coerceIn(10f, 400f))
            val chF = mm(s.fixedHmm.coerceIn(10f, 400f))
            gridCols = max(1, floor((content.width() + gp) / (cwF + gp)).toInt())
            gridRows = max(1, floor((content.height() + gp) / (chF + gp)).toInt())
        }
        val out = ArrayList<Sheet>()
        when {
            s.layout == SheetLayout.BOOKLET -> {
                val l = ArrayList<Int>(order)
                while (l.size % 4 != 0) l.add(-1)
                val m = l.size
                for (k in 0 until m / 4) {
                    val frontA = l[m - 1 - 2 * k]
                    val frontB = l[2 * k]
                    val backA = l[2 * k + 1]
                    val backB = l[m - 2 - 2 * k]
                    val f = if (s.bookletRtl) listOf(frontB, frontA) else listOf(frontA, frontB)
                    val b = if (s.bookletRtl) listOf(backB, backA) else listOf(backA, backB)
                    out.add(Sheet(f.map { if (it < 0) null else Cell(it, 0, 0) }))
                    out.add(Sheet(b.map { if (it < 0) null else Cell(it, 0, 0) }))
                }
            }
            isPoster() -> {
                for (p in order) {
                    for (r in 0 until s.posterRows) {
                        for (c in 0 until s.posterCols) {
                            out.add(Sheet(listOf(Cell(p, c, r))))
                        }
                    }
                }
            }
            else -> {
                val per = if (s.layout == SheetLayout.FIXED) gridCols * gridRows else s.layout.perSheet
                var i = 0
                while (i < order.size) {
                    val cells = ArrayList<Cell?>()
                    for (k in 0 until per) {
                        cells.add(if (i + k < order.size) Cell(order[i + k], 0, 0) else null)
                    }
                    out.add(Sheet(cells))
                    i += per
                }
            }
        }
        sheets = out
    }

    override fun paint(canvas: Canvas, pageW: Float, pageH: Float, sheetIndex: Int, cancelled: () -> Boolean) {
        canvas.drawColor(Color.WHITE)
        if (sheetIndex !in sheets.indices) return
        val sheet = sheets[sheetIndex]
        val content = contentRect(pageW, pageH, sheetIndex)
        val cols = gridCols
        val rows = gridRows
        val multi = cols * rows > 1
        val fixed = s.layout == SheetLayout.FIXED
        val gap = if (multi || fixed) mm(s.cellGapMm.coerceIn(0f, 30f)) else 0f
        val cw = if (fixed) mm(s.fixedWmm.coerceIn(10f, 400f)) else max(1f, (content.width() - gap * (cols - 1)) / cols)
        val ch = if (fixed) mm(s.fixedHmm.coerceIn(10f, 400f)) else max(1f, (content.height() - gap * (rows - 1)) / rows)
        val blockLeft = if (fixed) content.left + (content.width() - (cols * cw + (cols - 1) * gap)) / 2f else content.left
        val border = Paint()
        border.style = Paint.Style.STROKE
        border.strokeWidth = 0.5f
        border.color = Color.GRAY
        for (i in sheet.cells.indices) {
            val cell = sheet.cells[i] ?: continue
            if (cancelled()) return
            val c = i % cols
            val r = i / cols
            val x = blockLeft + c * (cw + gap)
            val y = content.top + r * (ch + gap)
            val rect = RectF(x, y, x + cw, y + ch)
            drawCell(canvas, cell, rect)
            if (s.cellBorder && multi) canvas.drawRect(rect, border)
        }
        drawOverlays(canvas, pageW, pageH, sheetIndex, content)
    }

    private fun drawCell(canvas: Canvas, cell: Cell, rect: RectF) {
        val nat = source.naturalSize(cell.page)
        var nw = nat[0]
        var nh = nat[1]
        val rot = ((s.rotateDeg % 360) + 360) % 360
        val swap = rot == 90 || rot == 270
        if (swap) {
            val t = nw
            nw = nh
            nh = t
        }
        if (nw <= 0f || nh <= 0f) return
        val bp = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

        if (isPoster()) {
            val ov = mm(s.posterOverlapMm.coerceIn(0f, 50f))
            val virtW = s.posterCols * rect.width() - (s.posterCols - 1) * ov
            val virtH = s.posterRows * rect.height() - (s.posterRows - 1) * ov
            val k = min(virtW / nw, virtH / nh)
            val dw = nw * k
            val dh = nh * k
            val dx = (virtW - dw) / 2f
            val dy = (virtH - dh) / 2f
            val x0 = cell.tileC * (rect.width() - ov)
            val y0 = cell.tileR * (rect.height() - ov)
            val bmp = obtainBitmap(cell.page, dw, dh, swap) ?: return
            canvas.save()
            canvas.clipRect(rect)
            canvas.translate(rect.left - x0, rect.top - y0)
            canvas.drawBitmap(bmp, null, RectF(dx, dy, dx + dw, dy + dh), bp)
            canvas.restore()
            if (s.posterGuides) {
                val gp = Paint(Paint.ANTI_ALIAS_FLAG)
                gp.style = Paint.Style.STROKE
                gp.strokeWidth = 0.5f
                gp.color = Color.GRAY
                gp.pathEffect = DashPathEffect(floatArrayOf(4f, 4f), 0f)
                if (cell.tileC < s.posterCols - 1) canvas.drawLine(rect.right - ov, rect.top, rect.right - ov, rect.bottom, gp)
                if (cell.tileR < s.posterRows - 1) canvas.drawLine(rect.left, rect.bottom - ov, rect.right, rect.bottom - ov, gp)
                val tp = Paint(Paint.ANTI_ALIAS_FLAG)
                tp.textSize = 7f
                tp.color = Color.GRAY
                tp.textAlign = Paint.Align.RIGHT
                canvas.drawText(AppLang.t("ردیف ${cell.tileR + 1}/${s.posterRows} · ستون ${cell.tileC + 1}/${s.posterCols}", "Row ${cell.tileR + 1}/${s.posterRows} · Column ${cell.tileC + 1}/${s.posterCols}"), rect.right - 4f, rect.bottom - 4f, tp)
            }
            return
        }

        var sx = 1f
        var sy = 1f
        when (s.scaleMode) {
            ScaleMode.FIT -> {
                val k = min(rect.width() / nw, rect.height() / nh)
                sx = k
                sy = k
            }
            ScaleMode.FILL -> {
                val k = max(rect.width() / nw, rect.height() / nh)
                sx = k
                sy = k
            }
            ScaleMode.ACTUAL -> {
                sx = 1f
                sy = 1f
            }
            ScaleMode.STRETCH -> {
                sx = rect.width() / nw
                sy = rect.height() / nh
            }
            ScaleMode.CUSTOM -> {
                val k = s.customScalePct.coerceIn(5, 800) / 100f
                sx = k
                sy = k
            }
        }
        val dw = nw * sx
        val dh = nh * sy
        val dx = when (s.align) {
            AlignMode.TOP_LEFT -> rect.left
            AlignMode.TOP_RIGHT -> rect.right - dw
            else -> rect.left + (rect.width() - dw) / 2f
        }
        val dy = if (s.align == AlignMode.CENTER) rect.top + (rect.height() - dh) / 2f else rect.top
        val bmp = obtainBitmap(cell.page, dw, dh, swap) ?: return
        canvas.save()
        canvas.clipRect(rect)
        canvas.drawBitmap(bmp, null, RectF(dx, dy, dx + dw, dy + dh), bp)
        canvas.restore()
    }

    private fun isMono(): Boolean =
        s.colorMode == ColorMode.GRAY || s.colorMode == ColorMode.BW || s.colorMode == ColorMode.DITHER

    /** سیاه‌وسفید با وضوح خیلی بالا: صفحه نوار‌نوار رسم می‌شود و در بیت‌مپ تک‌کاناله (۱ بایت/پیکسل) جمع می‌شود. */
    private fun buildMonoBitmap(page: Int, wi: Int, hi: Int): Bitmap? {
        return try {
            val out = Bitmap.createBitmap(wi, hi, Bitmap.Config.ALPHA_8)
            val oc = Canvas(out)
            val lumToAlpha = ColorMatrix(
                floatArrayOf(
                    0f, 0f, 0f, 0f, 0f,
                    0f, 0f, 0f, 0f, 0f,
                    0f, 0f, 0f, 0f, 0f,
                    -0.299f, -0.587f, -0.114f, 0f, 255f
                )
            )
            val p = Paint()
            p.colorFilter = ColorMatrixColorFilter(lumToAlpha)
            val bandH = max(64, 2_500_000 / wi)
            var top = 0
            while (top < hi) {
                val bh = min(bandH, hi - top)
                val band = source.renderBand(page, wi, hi, top, bh)
                if (band == null) {
                    out.recycle()
                    return null
                }
                val processed = PrintImageFx.process(band, s)
                oc.drawBitmap(processed, 0f, top.toFloat(), p)
                if (processed !== band) processed.recycle()
                band.recycle()
                top += bh
            }
            out
        } catch (_: Throwable) {
            null
        }
    }

    private fun obtainBitmap(page: Int, dwPts: Float, dhPts: Float, swap: Boolean): Bitmap? {
        val dpi = s.quality.dpi.toFloat()
        var pxW = dwPts / 72f * dpi
        var pxH = dhPts / 72f * dpi
        // عکس را بیشتر از وضوح واقعی خودش بزرگ نمی‌کنیم
        val nat = source.nativePixels(page)
        if (nat != null) {
            val nw = (if (swap) nat[1] else nat[0]).toFloat()
            if (pxW > nw && nw > 0f) {
                val k = nw / pxW
                pxW *= k
                pxH *= k
            }
        }
        val canBand = isMono() && source.supportsBands && !swap && ((s.rotateDeg % 360) + 360) % 360 == 0 && !s.mirror
        val colorCap = 14_000_000f
        val limit = if (canBand) 45_000_000f else colorCap
        val px = pxW * pxH
        if (px > limit) {
            val k = sqrt(limit / px)
            pxW *= k
            pxH *= k
        }
        var wi = max(1, pxW.roundToInt())
        var hi = max(1, pxH.roundToInt())
        val key = "$page|$wi|$hi"
        val c = cache
        if (c != null && key == cacheKey && !c.isRecycled) return c
        if (c != null) toRecycle.add(c)
        cache = null
        cacheKey = ""
        if (canBand && wi.toLong() * hi > colorCap.toLong()) {
            val m = buildMonoBitmap(page, wi, hi)
            if (m != null) {
                cache = m
                cacheKey = key
                return m
            }
            // حافظه یا قابلیت کم بود؛ به حالت معمولی با سقف کمتر برمی‌گردیم
            val k = sqrt(colorCap / (wi.toFloat() * hi))
            wi = max(1, (wi * k).roundToInt())
            hi = max(1, (hi * k).roundToInt())
        }
        val raw = (if (swap) source.render(page, hi, wi) else source.render(page, wi, hi)) ?: return null
        val processed = PrintImageFx.process(raw, s)
        if (processed !== raw) raw.recycle()
        cache = processed
        cacheKey = "$page|$wi|$hi"
        return processed
    }

    private fun tokens(t: String, idx: Int): String {
        val now = System.currentTimeMillis()
        val date = SimpleDateFormat("yyyy/MM/dd", Locale.US).format(Date(now))
        var r = t.replace("{page}", (idx + 1).toString())
            .replace("{pages}", sheets.size.toString())
            .replace("{date}", date)
            .replace("{shamsi}", TehranTime.jalaliDate(now))
            .replace("{shamsi_long}", TehranTime.full(now))
            .replace("{time}", TehranTime.time(now))
            .replace("{title}", title)
        if (s.persianDigits) r = TehranTime.faDigits(r)
        return r
    }

    private fun drawOverlays(canvas: Canvas, pw: Float, ph: Float, idx: Int, content: RectF) {
        val tp = Paint(Paint.ANTI_ALIAS_FLAG)
        tp.color = Color.DKGRAY
        tp.textSize = 8f
        tp.textAlign = Paint.Align.CENTER
        if (s.headerText.isNotBlank()) {
            CodeDrawer.drawFitted(canvas, tokens(s.headerText, idx), pw / 2f, mm(s.marginTopMm) + mm(5f), pw - 2 * mm(10f), tp)
        }
        var footer = s.footerText
        if (s.pageNumbers) footer = if (footer.isBlank()) "{page} / {pages}" else "$footer     {page} / {pages}"
        if (footer.isNotBlank()) {
            CodeDrawer.drawFitted(canvas, tokens(footer, idx), pw / 2f, ph - mm(s.marginBottomMm) - mm(2f), pw - 2 * mm(10f), tp)
        }
        if (s.watermarkText.isNotBlank()) {
            val wp = Paint(Paint.ANTI_ALIAS_FLAG)
            wp.color = Color.BLACK
            wp.alpha = (s.watermarkOpacity.coerceIn(2, 80) * 255 / 100)
            wp.textSize = s.watermarkSizePt.coerceIn(12, 300).toFloat()
            wp.textAlign = Paint.Align.CENTER
            wp.typeface = Typeface.DEFAULT_BOLD
            canvas.save()
            canvas.translate(pw / 2f, ph / 2f)
            canvas.rotate(-s.watermarkAngle.toFloat())
            canvas.drawText(tokens(s.watermarkText, idx), 0f, wp.textSize / 3f, wp)
            canvas.restore()
        }
        if (s.cropMarks) {
            val lp = Paint()
            lp.color = Color.BLACK
            lp.strokeWidth = 0.5f
            val off = mm(2f)
            val len = mm(5f)
            val xs = floatArrayOf(content.left, content.right)
            val ys = floatArrayOf(content.top, content.bottom)
            for (xi in 0..1) {
                for (yi in 0..1) {
                    val x = xs[xi]
                    val y = ys[yi]
                    val sxg = if (xi == 0) -1f else 1f
                    val syg = if (yi == 0) -1f else 1f
                    canvas.drawLine(x + sxg * off, y, x + sxg * (off + len), y, lp)
                    canvas.drawLine(x, y + syg * off, x, y + syg * (off + len), lp)
                }
            }
        }
        if (s.pageBorder) {
            val bp = Paint()
            bp.style = Paint.Style.STROKE
            bp.strokeWidth = 0.7f
            bp.color = Color.BLACK
            canvas.drawRect(content, bp)
        }
    }

    override fun afterSheet() {
        for (b in toRecycle) {
            if (!b.isRecycled) b.recycle()
        }
        toRecycle.clear()
    }

    /** فقط بیت‌مپ‌های موقت را آزاد می‌کند و منبع را باز نگه می‌دارد (برای پیش‌نمایش). */
    fun releaseBitmaps() {
        afterSheet()
        cache?.let { if (!it.isRecycled) it.recycle() }
        cache = null
        cacheKey = ""
    }

    override fun release() {
        releaseBitmaps()
        try { source.close() } catch (_: Exception) {}
    }
}

/** صفحهٔ آزمایشی که فقط یک رندرر آماده را با یک اندازهٔ دلخواه به بیت‌مپ تبدیل می‌کند (برای پیش‌نمایش). */
object PreviewRenderer {
    fun render(r: SheetRenderer, pageWpts: Float, pageHpts: Float, sheetIndex: Int, maxSidePx: Int): Bitmap? {
        return try {
            r.prepare(pageWpts, pageHpts)
            if (r.sheetCount <= 0) return null
            val idx = sheetIndex.coerceIn(0, r.sheetCount - 1)
            val k = maxSidePx / max(pageWpts, pageHpts)
            val bmp = Bitmap.createBitmap(max(1, (pageWpts * k).roundToInt()), max(1, (pageHpts * k).roundToInt()), Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            c.scale(k, k)
            r.paint(c, pageWpts, pageHpts, idx) { false }
            r.afterSheet()
            bmp
        } catch (_: Exception) {
            null
        }
    }
}

// =====================================================================================
//  آداپتور رسمی سیستم چاپ اندروید
// =====================================================================================

class SheetPrintAdapter(
    private val ctx: Context,
    private val jobName: String,
    private val renderer: SheetRenderer,
    private val contentType: Int,
    private val onDone: (() -> Unit)? = null,
    /** اگر داده شود و اندازهٔ صفحه‌ها با کاغذ بخواند، همین PDF خام (برداری) چاپ می‌شود. */
    private val passFile: File? = null,
    private val passSizes: List<FloatArray>? = null
) : PrintDocumentAdapter() {

    @Volatile private var usePass = false
    @Volatile private var cancelled = false
    private var attrs: PrintAttributes? = null
    private var sheetCount = 0
    private val handler = Handler(Looper.getMainLooper())
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()

    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback,
        extras: Bundle?
    ) {
        if (cancellationSignal?.isCanceled == true) {
            callback.onLayoutCancelled()
            return
        }
        attrs = newAttributes
        val ms = newAttributes.mediaSize
        if (ms == null) {
            callback.onLayoutFailed(AppLang.t("اندازهٔ کاغذ نامشخص است", "The paper size is unknown"))
            return
        }
        val pw = ms.widthMils * 72f / 1000f
        val ph = ms.heightMils * 72f / 1000f
        val changed = oldAttributes == null || oldAttributes != newAttributes
        executor.execute {
            try {
                renderer.prepare(pw, ph)
                sheetCount = renderer.sheetCount
                usePass = false
                val pf = passFile
                val ps = passSizes
                if (pf != null && ps != null && ps.size == sheetCount && sheetCount > 0) {
                    var ok = true
                    for (sz in ps) {
                        if (abs(sz[0] - pw) / pw > 0.02f || abs(sz[1] - ph) / ph > 0.02f) {
                            ok = false
                            break
                        }
                    }
                    usePass = ok
                }
                handler.post {
                    if (sheetCount <= 0) {
                        callback.onLayoutFailed(AppLang.t("هیچ صفحه‌ای برای چاپ انتخاب نشده است", "No page is selected for printing"))
                    } else {
                        val info = PrintDocumentInfo.Builder(jobName)
                            .setContentType(contentType)
                            .setPageCount(sheetCount)
                            .build()
                        callback.onLayoutFinished(info, changed)
                    }
                }
            } catch (e: Throwable) {
                PrintLog.e(ctx, "onLayout", e)
                handler.post { callback.onLayoutFailed(AppLang.t("آماده‌سازی چاپ ناموفق بود: ${e.message}", "Preparing the print failed: ${e.message}")) }
            }
        }
    }

    override fun onWrite(
        pages: Array<out PageRange>,
        destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal,
        callback: WriteResultCallback
    ) {
        cancelled = false
        cancellationSignal.setOnCancelListener { cancelled = true }
        val a = attrs
        if (a == null) {
            callback.onWriteFailed(AppLang.t("تنظیمات چاپ آماده نیست", "The print settings aren't ready"))
            return
        }
        val ranges = pages.map { PageRange(it.start, it.end) }
        val pf = passFile
        if (usePass && pf != null) {
            var all = false
            for (r in ranges) if (r.start <= 0 && r.end >= sheetCount - 1) all = true
            if (all) {
                executor.execute {
                    try {
                        FileInputStream(pf).use { input ->
                            val out = FileOutputStream(destination.fileDescriptor)
                            input.copyTo(out)
                            out.flush()
                        }
                        handler.post { callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES)) }
                    } catch (t: Throwable) {
                        handler.post { callback.onWriteFailed(AppLang.t("ارسال PDF ناموفق بود: ${t.message}", "Sending the PDF failed: ${t.message}")) }
                    }
                }
                return
            }
        }
        executor.execute {
            val doc = PrintedPdfDocument(ctx, a)
            try {
                val written = ArrayList<Int>()
                for (i in 0 until sheetCount) {
                    if (cancelled) break
                    var inside = false
                    for (r in ranges) {
                        if (i >= r.start && i <= r.end) {
                            inside = true
                            break
                        }
                    }
                    if (!inside) continue
                    val page = doc.startPage(i)
                    renderer.paint(page.canvas, page.info.pageWidth.toFloat(), page.info.pageHeight.toFloat(), i) { cancelled }
                    doc.finishPage(page)
                    renderer.afterSheet()
                    written.add(i)
                }
                if (cancelled) {
                    handler.post { callback.onWriteCancelled() }
                } else {
                    doc.writeTo(FileOutputStream(destination.fileDescriptor))
                    val out = ArrayList<PageRange>()
                    var k = 0
                    while (k < written.size) {
                        var e = k
                        while (e + 1 < written.size && written[e + 1] == written[e] + 1) e++
                        out.add(PageRange(written[k], written[e]))
                        k = e + 1
                    }
                    handler.post { callback.onWriteFinished(out.toTypedArray()) }
                }
            } catch (t: Throwable) {
                PrintLog.e(ctx, "onWrite", t)
                handler.post { callback.onWriteFailed(AppLang.t("ساخت صفحه‌های چاپ ناموفق بود: ${t.message}", "Creating the print pages failed: ${t.message}")) }
            } finally {
                try { doc.close() } catch (_: Exception) {}
            }
        }
    }

    override fun onFinish() {
        super.onFinish()
        executor.execute {
            try { renderer.release() } catch (_: Exception) {}
        }
        executor.shutdown()
        handler.post { onDone?.invoke() }
    }
}
