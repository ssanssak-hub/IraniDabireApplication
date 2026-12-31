package com.example.persianfontkeyboard.print

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.Typeface
import android.net.Uri
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import com.example.persianfontkeyboard.AppLang
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.ArrayDeque
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/** بخش‌های وابسته به Android در برش لیزری: بارگذاری تصویر/PDF، مسیر حروف، پیش‌نمایش و ارسال شبکه‌ای. */
object LaserAndroid {

    private const val MAX_SIDE = 2400

    /** عکس یا اولین صفحهٔ PDF را به تصویر خاکستری تبدیل می‌کند. */
    fun loadGray(ctx: Context, uri: Uri, pdf: Boolean): GrayImage {
        var bmp: Bitmap? = null
        if (pdf) {
            val src = PdfSource(ctx, uri)
            try {
                if (src.pageCount <= 0) throw IllegalStateException(AppLang.t("این PDF صفحه‌ای ندارد", "This PDF has no pages"))
                val nat = src.naturalSize(0)
                var w = Math.round(nat[0] * 200f / 72f)
                var h = Math.round(nat[1] * 200f / 72f)
                val k = MAX_SIDE.toFloat() / max(w, h)
                if (k < 1f) { w = Math.round(w * k); h = Math.round(h * k) }
                bmp = src.render(0, max(1, w), max(1, h))
            } finally {
                src.close()
            }
        } else {
            val src = ImageSource(ctx, listOf(uri))
            val px = src.nativePixels(0) ?: throw IllegalStateException(AppLang.t("عکس خوانده نشد", "The photo couldn't be read"))
            var w = px[0]
            var h = px[1]
            val k = MAX_SIDE.toFloat() / max(w, h)
            if (k < 1f) { w = Math.round(w * k); h = Math.round(h * k) }
            bmp = src.render(0, max(1, w), max(1, h))
            src.close()
        }
        val b = bmp ?: throw IllegalStateException(AppLang.t("تصویر ساخته نشد", "The image couldn't be created"))
        val w = b.width
        val h = b.height
        val px = IntArray(w * h)
        b.getPixels(px, 0, w, 0, 0, w, h)
        b.recycle()
        val lum = ByteArray(w * h)
        for (i in px.indices) {
            val c = px[i]
            val a = Color.alpha(c)
            var l = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000
            if (a < 255) l = (l * a + 255 * (255 - a)) / 255
            lum[i] = l.toByte()
        }
        return GrayImage(w, h, lum)
    }

    /** سازندهٔ مسیر حروف با فونت داده‌شده (فارسی و لاتین؛ شکل‌گیری حروف را خود Android انجام می‌دهد). */
    fun textBuilder(tf: Typeface): (String, Float, LaserAlign, Float) -> List<LPath> {
        return { text, heightMm, align, lineSpacing ->
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.typeface = tf
            paint.textSize = 200f
            val fm = paint.fontMetrics
            val lineH = (fm.descent - fm.ascent) * lineSpacing
            val scale = heightMm / 200f
            val step = max(0.5f, 0.08f / scale)
            val lines = text.split('\n')
            var maxW = 0f
            for (l in lines) maxW = max(maxW, paint.measureText(l))
            val out = ArrayList<LPath>()
            for ((i, line) in lines.withIndex()) {
                if (line.isBlank()) continue
                val w = paint.measureText(line)
                val x = when (align) {
                    LaserAlign.LEFT -> 0f
                    LaserAlign.CENTER -> (maxW - w) / 2f
                    LaserAlign.RIGHT -> maxW - w
                }
                val baseline = -fm.ascent + i * lineH
                val path = Path()
                paint.getTextPath(line, 0, line.length, x, baseline, path)
                flatten(path, step, scale, out)
            }
            out
        }
    }

    private fun flatten(path: Path, step: Float, scale: Float, out: MutableList<LPath>) {
        val pm = PathMeasure(path, false)
        val pos = FloatArray(2)
        do {
            val len = pm.length
            if (len > 0f) {
                val n = ceil((len / step).toDouble()).toInt().coerceIn(2, 4000)
                val closed = pm.isClosed
                val cnt = if (closed) n else n + 1
                val f = FloatList(cnt * 2 + 2)
                for (i in 0 until cnt) {
                    pm.getPosTan(len * i / n, pos, null)
                    f.add(pos[0] * scale)
                    f.add(pos[1] * scale)
                }
                val p = LGeo.make(f, closed)
                if (p.count >= 2) out.add(p)
            }
        } while (pm.nextContour())
    }

    /** فایل متنی را (با خواندن از Uri) برمی‌گرداند. */
    fun readText(ctx: Context, uri: Uri, maxBytes: Int = 40 * 1024 * 1024): String {
        val ins = ctx.contentResolver.openInputStream(uri) ?: throw IllegalStateException(AppLang.t("فایل باز نشد", "The file couldn't be opened"))
        ins.use {
            val bytes = it.readBytes()
            if (bytes.size > maxBytes) throw IllegalStateException(AppLang.t("فایل خیلی بزرگ است", "The file is too large"))
            return String(bytes, Charsets.UTF_8)
        }
    }
}

// =====================================================================================
//  پیش‌نمایش مسیرهای لیزر (چرخش با یک انگشت = جابه‌جایی، دو انگشت = بزرگ‌نمایی)
// =====================================================================================

class LaserPreviewView(ctx: Context) : View(ctx) {

    private var data: LaserPreviewData? = null
    private var bedX = 400f
    private var bedY = 400f
    private var frac = 1f
    private var showTravel = true
    private var zoom = 1f
    private var panX = 0f
    private var panY = 0f
    private var interacting = false
    private var lastX = 0f
    private var lastY = 0f
    private var mode = 0
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val buf = FloatArray(4 * 2048)
    private val colors = intArrayOf(
        Color.argb(110, 150, 150, 160),   // حرکت بدون لیزر
        Color.rgb(255, 80, 70),           // برش
        Color.rgb(255, 170, 40),          // خط / نشان‌گذاری
        Color.rgb(90, 170, 255),          // پر کردن
        Color.rgb(120, 220, 160)          // تصویر
    )
    private val scaleDetector = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean {
            zoom = (zoom * d.scaleFactor).coerceIn(0.5f, 40f)
            invalidate()
            return true
        }
    })

    init {
        text.textSize = 11f * resources.displayMetrics.density
        text.color = Color.LTGRAY
    }

    fun setData(d: LaserPreviewData?, bx: Int, by: Int) {
        data = d
        bedX = max(1, bx).toFloat()
        bedY = max(1, by).toFloat()
        invalidate()
    }

    fun setProgress(f: Float) {
        frac = f.coerceIn(0f, 1f)
        invalidate()
    }

    fun setShowTravel(b: Boolean) {
        showTravel = b
        invalidate()
    }

    fun resetView() {
        zoom = 1f
        panX = 0f
        panY = 0f
        invalidate()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                lastX = e.x; lastY = e.y; mode = 1; interacting = true
            }
            MotionEvent.ACTION_POINTER_DOWN -> mode = 2
            MotionEvent.ACTION_MOVE -> if (mode == 1 && e.pointerCount == 1 && !scaleDetector.isInProgress) {
                panX += e.x - lastX
                panY += e.y - lastY
                lastX = e.x; lastY = e.y
                invalidate()
            }
            MotionEvent.ACTION_POINTER_UP -> { mode = 0; lastX = e.x; lastY = e.y }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                mode = 0
                interacting = false
                parent?.requestDisallowInterceptTouchEvent(false)
                invalidate()
            }
        }
        return true
    }

    override fun onDraw(c: Canvas) {
        c.drawColor(Color.rgb(24, 26, 32))
        val pad = 14f * resources.displayMetrics.density
        val base = min((width - 2 * pad) / bedX, (height - 2 * pad) / bedY)
        val sc = base * zoom
        val ox = (width - bedX * sc) / 2f + panX
        val oy = (height - bedY * sc) / 2f + panY
        // میز
        paint.style = Paint.Style.FILL
        paint.color = Color.rgb(34, 38, 46)
        c.drawRect(ox, oy, ox + bedX * sc, oy + bedY * sc, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1f
        paint.color = Color.argb(60, 160, 170, 190)
        var g = 50f
        while (g < bedX) { c.drawLine(ox + g * sc, oy, ox + g * sc, oy + bedY * sc, paint); g += 50f }
        g = 50f
        while (g < bedY) { c.drawLine(ox, oy + (bedY - g) * sc, ox + bedX * sc, oy + (bedY - g) * sc, paint); g += 50f }
        paint.color = Color.rgb(100, 110, 130)
        c.drawRect(ox, oy, ox + bedX * sc, oy + bedY * sc, paint)
        // مبدأ
        paint.color = Color.rgb(120, 230, 120)
        paint.strokeWidth = 2f
        val oyb = oy + bedY * sc
        c.drawLine(ox - 8f, oyb, ox + 14f, oyb, paint)
        c.drawLine(ox, oyb + 8f, ox, oyb - 14f, paint)

        val d = data
        if (d == null || d.n == 0) {
            text.textAlign = Paint.Align.CENTER
            c.drawText(AppLang.t("پیش‌نمایش پس از ساخت کار نمایش داده می‌شود", "The preview appears after the job is built"), width / 2f, height / 2f, text)
            return
        }
        val total = (d.n * frac).toInt().coerceIn(0, d.n)
        val stride = if (interacting) max(1, total / 40000) else 1
        paint.strokeCap = Paint.Cap.ROUND
        for (t in 0..4) {
            if (t == 0 && !showTravel) continue
            paint.color = colors[t]
            paint.strokeWidth = if (t == 0) 1f else max(1.5f, 0.2f * sc)
            var cnt = 0
            var i = 0
            while (i < total) {
                if (d.type[i].toInt() == t) {
                    val k = i * 4
                    buf[cnt * 4] = ox + d.xy[k] * sc
                    buf[cnt * 4 + 1] = oy + (bedY - d.xy[k + 1]) * sc
                    buf[cnt * 4 + 2] = ox + d.xy[k + 2] * sc
                    buf[cnt * 4 + 3] = oy + (bedY - d.xy[k + 3]) * sc
                    cnt++
                    if (cnt == 2048) { c.drawLines(buf, 0, cnt * 4, paint); cnt = 0 }
                }
                i += stride
            }
            if (cnt > 0) c.drawLines(buf, 0, cnt * 4, paint)
        }
        text.textAlign = Paint.Align.CENTER
        c.drawText(AppLang.t("جابه‌جایی: یک انگشت · بزرگ‌نمایی: دو انگشت", "Pan: one finger · Zoom: two fingers"), width / 2f, height - 6f * resources.displayMetrics.density, text)
    }
}

// =====================================================================================
//  ارسال مستقیم G-code از راه شبکه (Wi-Fi) به دستگاه‌های GRBL / FluidNC / Marlin
// =====================================================================================

object LaserLink {

    /** خطوط قابل‌ارسال یک فایل G-code (بدون توضیح و خط خالی). */
    fun linesOf(text: String): List<String> {
        val out = ArrayList<String>()
        for (raw in text.split('\n')) {
            var l = raw.trim()
            val sc = l.indexOf(';')
            if (sc >= 0) l = l.substring(0, sc).trim()
            if (l.isNotEmpty()) out.add(l)
        }
        return out
    }

    /**
     * خط‌ها را یکی‌یکی (برای GRBL با روش شمارش کاراکتر) می‌فرستد و منتظر «ok» می‌ماند.
     * در صورت موفقیت null، وگرنه پیام خطا. روی ریسمان پس‌زمینه صدا بزنید.
     */
    fun stream(host: String, port: Int, lines: List<String>, grbl: Boolean, progress: (Int, Int) -> Unit, cancelled: () -> Boolean): String? {
        if (host.isBlank()) return AppLang.t("نشانی دستگاه وارد نشده است", "The machine address hasn't been entered")
        if (lines.isEmpty()) return AppLang.t("چیزی برای ارسال نیست", "There is nothing to send")
        var sock: Socket? = null
        try {
            sock = Socket()
            sock.connect(InetSocketAddress(host.trim(), port), 6000)
            sock.soTimeout = 2000
            val out = sock.getOutputStream()
            val rd = BufferedReader(InputStreamReader(sock.getInputStream()))
            // خالی‌کردن پیام خوش‌آمد
            try {
                while (rd.ready()) rd.readLine()
            } catch (_: Exception) {
            }
            val total = lines.size
            val q = ArrayDeque<Int>()
            var sent = 0
            var acked = 0
            var inflight = 0
            var idleMs = 0
            // توقف دستگاه و خاموش‌کردن لیزر؛ خط‌های داخل بافر نباید ادامه پیدا کنند
            fun stop() {
                try {
                    if (grbl) {
                        out.write("!".toByteArray())
                        out.write(byteArrayOf(0x18))
                    }
                    out.write("\nM5\n".toByteArray())
                    out.flush()
                } catch (_: Exception) {
                }
            }
            while (acked < total) {
                if (cancelled()) {
                    stop()
                    return AppLang.t("ارسال لغو شد", "Sending was canceled")
                }
                while (sent < total) {
                    val len = lines[sent].length + 1
                    val fits = q.isEmpty() || (grbl && inflight + len <= 110)
                    if (!fits) break
                    out.write((lines[sent] + "\n").toByteArray())
                    out.flush()
                    q.addLast(len)
                    inflight += len
                    sent++
                }
                val r: String? = try {
                    rd.readLine()
                } catch (e: SocketTimeoutException) {
                    idleMs += 2000
                    if (idleMs > 180000) return AppLang.t("دستگاه پاسخ نمی‌دهد", "The machine isn't responding")
                    continue
                }
                if (r == null) return AppLang.t("اتصال قطع شد", "The connection was closed")
                idleMs = 0
                val t = r.trim()
                if (t.startsWith("ALARM", true)) {
                    stop()
                    return AppLang.t("دستگاه هشدار داد و کار متوقف شد: $t", "The machine raised an alarm and the job was stopped: $t")
                }
                if (t.equals("ok", true) || t.startsWith("error", true)) {
                    if (q.isNotEmpty()) inflight -= q.removeFirst()
                    acked++
                    progress(acked, total)
                    if (t.startsWith("error", true)) {
                        stop()
                        return AppLang.t("دستگاه خطا داد (خط $acked): $t", "The machine returned an error (line $acked): $t")
                    }
                }
            }
            return null
        } catch (e: Exception) {
            return AppLang.t("اتصال به دستگاه ممکن نشد: ${e.message ?: e.javaClass.simpleName}", "Connecting to the machine wasn't possible: ${e.message ?: e.javaClass.simpleName}")
        } finally {
            try { sock?.close() } catch (_: Exception) {}
        }
    }

    fun readLines(f: File): List<String> = linesOf(f.readText())
}
