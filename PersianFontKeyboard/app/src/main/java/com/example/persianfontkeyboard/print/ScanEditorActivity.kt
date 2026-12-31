package com.example.persianfontkeyboard.print

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.ThemeManager
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import com.example.persianfontkeyboard.AppLang

/** مؤثرهای سند: خاکستری، سیاه‌وسفید تطبیقی و حذف سایه. */
object DocFx {

    fun gray(src: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val m = ColorMatrix()
        m.setSaturation(0f)
        val p = Paint()
        p.colorFilter = ColorMatrixColorFilter(m)
        Canvas(out).drawBitmap(src, 0f, 0f, p)
        return out
    }

    private fun luminance(px: IntArray): ByteArray {
        val l = ByteArray(px.size)
        for (i in px.indices) {
            val c = px[i]
            l[i] = ((Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000).toByte()
        }
        return l
    }

    private fun integral(l: ByteArray, w: Int, h: Int): IntArray {
        val ig = IntArray((w + 1) * (h + 1))
        for (y in 0 until h) {
            var rowSum = 0
            for (x in 0 until w) {
                rowSum += l[y * w + x].toInt() and 0xFF
                ig[(y + 1) * (w + 1) + (x + 1)] = ig[y * (w + 1) + (x + 1)] + rowSum
            }
        }
        return ig
    }

    private fun mean(ig: IntArray, w: Int, h: Int, x: Int, y: Int, r: Int): Float {
        val x0 = max(0, x - r)
        val y0 = max(0, y - r)
        val x1 = min(w, x + r + 1)
        val y1 = min(h, y + r + 1)
        val s = ig[y1 * (w + 1) + x1] - ig[y0 * (w + 1) + x1] - ig[y1 * (w + 1) + x0] + ig[y0 * (w + 1) + x0]
        return s.toFloat() / ((x1 - x0) * (y1 - y0))
    }

    /** سیاه‌وسفید تطبیقی (مثل اسکنر): متن مشکی، کاغذ سفید، بدون اثر سایه. */
    fun blackWhiteDoc(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        val l = luminance(px)
        val ig = integral(l, w, h)
        val r = max(8, min(w, h) / 24)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val v = l[y * w + x].toInt() and 0xFF
                val m = mean(ig, w, h, x, y, r)
                px[y * w + x] = if (v < m * 0.90f - 4f) Color.BLACK else Color.WHITE
            }
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(px, 0, w, 0, 0, w, h)
        return out
    }

    /** حذف سایه و روشن‌کردن کاغذ با حفظ رنگ. */
    fun enhance(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        val l = luminance(px)
        val ig = integral(l, w, h)
        val r = max(16, min(w, h) / 10)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val c = px[y * w + x]
                val bg = max(40f, mean(ig, w, h, x, y, r) * 1.06f)
                val k = 245f / bg
                fun ch(v: Int): Int {
                    val n = v * k
                    return (((n - 40f) * 255f / (235f - 40f))).roundToInt().coerceIn(0, 255)
                }
                px[y * w + x] = Color.rgb(ch(Color.red(c)), ch(Color.green(c)), ch(Color.blue(c)))
            }
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(px, 0, w, 0, 0, w, h)
        return out
    }

    /** اصلاح پرسپکتیو: چهارضلعی [q] (TL,TR,BR,BL) را به مستطیل تبدیل می‌کند. */
    fun warp(src: Bitmap, q: Array<PointF>): Bitmap {
        val w = max(hypot(q[1].x - q[0].x, q[1].y - q[0].y), hypot(q[2].x - q[3].x, q[2].y - q[3].y))
        val h = max(hypot(q[3].x - q[0].x, q[3].y - q[0].y), hypot(q[2].x - q[1].x, q[2].y - q[1].y))
        var ow = max(50f, w)
        var oh = max(50f, h)
        val cap = 2480f / max(ow, oh)
        if (cap < 1f) {
            ow *= cap
            oh *= cap
        }
        val out = Bitmap.createBitmap(ow.roundToInt(), oh.roundToInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(Color.WHITE)
        val s = floatArrayOf(q[0].x, q[0].y, q[1].x, q[1].y, q[2].x, q[2].y, q[3].x, q[3].y)
        val d = floatArrayOf(0f, 0f, out.width.toFloat(), 0f, out.width.toFloat(), out.height.toFloat(), 0f, out.height.toFloat())
        val m = Matrix()
        m.setPolyToPoly(s, 0, d, 0, 4)
        c.drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    /** تشخیص ساده‌ی کادر کاغذ: جعبهٔ نواحی روشن؛ در صورت شکست null. */
    fun detectQuad(src: Bitmap): Array<PointF>? {
        val sc = 200f / max(src.width, src.height)
        val sw = max(8, (src.width * sc).roundToInt())
        val sh = max(8, (src.height * sc).roundToInt())
        val small = Bitmap.createScaledBitmap(src, sw, sh, true)
        val hist = IntArray(256)
        val lum = IntArray(sw * sh)
        for (y in 0 until sh) for (x in 0 until sw) {
            val c = small.getPixel(x, y)
            val v = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000
            lum[y * sw + x] = v
            hist[v]++
        }
        small.recycle()
        // آستانهٔ Otsu
        val total = sw * sh
        var sum = 0f
        for (i in 0 until 256) sum += i * hist[i]
        var sumB = 0f
        var wB = 0
        var best = 0f
        var thr = 128
        for (i in 0 until 256) {
            wB += hist[i]
            if (wB == 0) continue
            val wF = total - wB
            if (wF == 0) break
            sumB += i * hist[i]
            val mB = sumB / wB
            val mF = (sum - sumB) / wF
            val between = wB.toFloat() * wF * (mB - mF) * (mB - mF)
            if (between > best) { best = between; thr = i }
        }
        var minX = sw; var minY = sh; var maxX = -1; var maxY = -1
        for (y in 0 until sh) for (x in 0 until sw) {
            if (lum[y * sw + x] > thr) {
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
            }
        }
        if (maxX < 0) return null
        val area = (maxX - minX + 1).toFloat() * (maxY - minY + 1) / total
        if (area < 0.2f || area > 0.985f) return null
        val k = 1f / sc
        return arrayOf(
            PointF(minX * k, minY * k), PointF((maxX + 1) * k, minY * k),
            PointF((maxX + 1) * k, (maxY + 1) * k), PointF(minX * k, (maxY + 1) * k)
        )
    }
}

/** نمای ویرایش چهارگوش: بیت‌مپ + چهار دستگیرهٔ قابل کشیدن. */
class CornerView(ctx: Context) : View(ctx) {
    private var bmp: Bitmap? = null
    var quad: Array<PointF> = arrayOf(PointF(), PointF(), PointF(), PointF())
    private val fit = Matrix()
    private val inv = Matrix()
    private var drag = -1
    private val line = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shade = Paint()
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        line.style = Paint.Style.STROKE
        line.strokeWidth = 3f
        line.color = Color.rgb(0, 200, 255)
        dot.color = Color.rgb(0, 200, 255)
        shade.color = Color.argb(90, 0, 0, 0)
        text.color = Color.LTGRAY
        text.textAlign = Paint.Align.CENTER
        text.textSize = 15f * resources.displayMetrics.density
    }

    fun setBitmap(b: Bitmap?) {
        bmp = b
        if (b != null) resetQuad(b)
        invalidate()
    }

    fun bitmap(): Bitmap? = bmp

    fun resetQuad(b: Bitmap) {
        val mx = b.width * 0.04f
        val my = b.height * 0.04f
        quad = arrayOf(PointF(mx, my), PointF(b.width - mx, my), PointF(b.width - mx, b.height - my), PointF(mx, b.height - my))
    }

    fun autoDetect(): Boolean {
        val b = bmp ?: return false
        val q = DocFx.detectQuad(b) ?: return false
        quad = q
        invalidate()
        return true
    }

    private fun computeFit(): Boolean {
        val b = bmp ?: return false
        val s = min(width.toFloat() / b.width, height.toFloat() / b.height)
        fit.reset()
        fit.postScale(s, s)
        fit.postTranslate((width - b.width * s) / 2f, (height - b.height * s) / 2f)
        return fit.invert(inv)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Color.rgb(28, 30, 36))
        val b = bmp
        if (b == null) {
            canvas.drawText(AppLang.t("یک عکس بگیرید یا از گالری انتخاب کنید", "Take a photo or choose one from the gallery"), width / 2f, height / 2f, text)
            return
        }
        computeFit()
        canvas.drawBitmap(b, fit, Paint(Paint.FILTER_BITMAP_FLAG))
        val pts = FloatArray(8)
        for (i in 0 until 4) { pts[i * 2] = quad[i].x; pts[i * 2 + 1] = quad[i].y }
        fit.mapPoints(pts)
        val path = Path()
        path.moveTo(pts[0], pts[1])
        for (i in 1 until 4) path.lineTo(pts[i * 2], pts[i * 2 + 1])
        path.close()
        canvas.drawPath(path, line)
        val r = 14f * resources.displayMetrics.density
        for (i in 0 until 4) canvas.drawCircle(pts[i * 2], pts[i * 2 + 1], r, dot)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val b = bmp ?: return true
        if (!computeFit()) return true
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val pts = FloatArray(8)
                for (i in 0 until 4) { pts[i * 2] = quad[i].x; pts[i * 2 + 1] = quad[i].y }
                fit.mapPoints(pts)
                var bestD = 70f * resources.displayMetrics.density
                drag = -1
                for (i in 0 until 4) {
                    val d = hypot(pts[i * 2] - e.x, pts[i * 2 + 1] - e.y)
                    if (d < bestD) { bestD = d; drag = i }
                }
            }
            MotionEvent.ACTION_MOVE -> if (drag >= 0) {
                val p = floatArrayOf(e.x, e.y)
                inv.mapPoints(p)
                quad[drag].set(p[0].coerceIn(0f, b.width.toFloat()), p[1].coerceIn(0f, b.height.toFloat()))
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                drag = -1
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        return true
    }
}

/**
 * اسکن سند: عکس‌گرفتن یا انتخاب از گالری ← تنظیم چهارگوشهٔ کاغذ ← صاف‌کردن و تقویت ← افزودن به صفحه‌ها.
 * نتیجه (چند صفحه) به سامانهٔ چاپگری برمی‌گردد.
 */
class ScanEditorActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_RESULT_URIS = "scan_result_uris"
    }

    private lateinit var view: CornerView
    private lateinit var info: TextView
    private val pages = ArrayList<File>()
    private var mode = 3
    private val executor = Executors.newSingleThreadExecutor()
    private val camFile: File get() = File(cacheDir, "scan_camera.jpg")

    private val takePicture = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) loadUri(Uri.fromFile(camFile))
    }
    private val camPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) launchCamera() else Toast.makeText(this, AppLang.t("اجازهٔ دوربین داده نشد؛ از گالری انتخاب کنید", "Camera permission wasn't granted; choose from the gallery"), Toast.LENGTH_LONG).show()
    }
    private val pickImage = registerForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) loadUri(u)
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun col(a: Int): Int = ThemeManager.themeColor(this, a)

    private fun btn(text: String, color: Int = col(R.attr.appPrimary), onClick: () -> Unit): Button = Button(this).apply {
        this.text = text
        isAllCaps = false
        textSize = 11.5f
        minWidth = 0
        minimumWidth = 0
        setTextColor(col(R.attr.appToolbarText))
        backgroundTintList = ColorStateList.valueOf(color)
        setOnClickListener { onClick() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        // صفحه‌های ثبت‌شدهٔ قبلی، اگر سیستم این صفحه را بسته بود
        savedInstanceState?.let { b ->
            mode = b.getInt("mode", mode)
            b.getStringArrayList("pages")?.forEach { p -> File(p).takeIf { it.exists() }?.let { pages.add(it) } }
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(col(R.attr.appBackground))
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setBackgroundColor(col(R.attr.appToolbar))
        }
        top.addView(TextView(this).apply {
            text = AppLang.t("اسکن و ویرایش سند", "Scan and edit a document")
            setTextColor(col(R.attr.appToolbarText))
            textSize = 14f
            setTypeface(null, android.graphics.Typeface.BOLD)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(btn(AppLang.t("بستن", "Close")) { finish() })
        root.addView(top, LinearLayout.LayoutParams(-1, -2))

        view = CornerView(this)
        root.addView(view, LinearLayout.LayoutParams(-1, 0, 1f))

        info = TextView(this).apply {
            setTextColor(col(R.attr.appSecondaryText))
            textSize = 11.5f
            setPadding(dp(10), dp(4), dp(10), dp(2))
            text = AppLang.t("چهار دایره را روی گوشه‌های کاغذ بکشید.", "Drag the four circles onto the corners of the paper.")
        }
        root.addView(info, LinearLayout.LayoutParams(-1, -2))

        val modes = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(8), 0, dp(8), 0) }
        val names = listOf(AppLang.t("رنگی", "Color"), AppLang.t("خاکستری", "Grayscale"), AppLang.t("سیاه‌وسفید سند", "Document black and white"), AppLang.t("سند تقویت‌شده", "Enhanced document"))
        val mbtn = ArrayList<Button>()
        fun paintModes() {
            for (i in mbtn.indices) mbtn[i].backgroundTintList = ColorStateList.valueOf(if (i == mode) col(R.attr.appAccent) else col(R.attr.appSurface))
            for (i in mbtn.indices) mbtn[i].setTextColor(if (i == mode) col(R.attr.appToolbarText) else col(R.attr.appText))
        }
        for (i in names.indices) {
            val b = btn(names[i]) { mode = i; paintModes() }
            mbtn.add(b)
            modes.addView(b, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(3) })
        }
        paintModes()
        root.addView(modes, LinearLayout.LayoutParams(-1, -2))

        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(8), dp(4), dp(8), 0) }
        row1.addView(btn(AppLang.t("دوربین", "Camera")) { startCamera() }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(3) })
        row1.addView(btn(AppLang.t("گالری", "Gallery")) { pickImage.launch(arrayOf("image/*")) }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(3) })
        row1.addView(btn(AppLang.t("تشخیص خودکار", "Auto-detect")) {
            if (view.bitmap() == null) return@btn
            Toast.makeText(this, if (view.autoDetect()) AppLang.t("کادر کاغذ پیدا شد", "The paper frame was found") else AppLang.t("تشخیص خودکار نشد؛ دستی تنظیم کنید", "Auto-detection failed; adjust it manually"), Toast.LENGTH_SHORT).show()
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(3) })
        row1.addView(btn(AppLang.t("چرخش ۹۰°", "Rotate 90°")) { rotate90() }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(row1, LinearLayout.LayoutParams(-1, -2))

        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(8), dp(4), dp(8), dp(8)) }
        row2.addView(btn(AppLang.t("افزودن این صفحه", "Add this page"), col(R.attr.appAccent)) { addCurrent(false) }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(4) })
        row2.addView(btn(AppLang.t("پایان و چاپ", "Finish and print"), col(R.attr.appAccent)) { addCurrent(true) }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(row2, LinearLayout.LayoutParams(-1, -2))
        setContentView(root)
        if (pages.isNotEmpty()) {
            info.text = AppLang.t("${pages.size} صفحهٔ قبلی بازیابی شد.", "${pages.size} earlier pages were restored.")
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("mode", mode)
        outState.putStringArrayList("pages", ArrayList(pages.map { it.absolutePath }))
    }

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdown()
    }

    private fun startCamera() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) launchCamera()
        else camPermission.launch(Manifest.permission.CAMERA)
    }

    private fun launchCamera() {
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", camFile)
            takePicture.launch(uri)
        } catch (e: Exception) {
            Toast.makeText(this, AppLang.t("دوربین باز نشد", "The camera couldn't be opened"), Toast.LENGTH_SHORT).show()
        }
    }

    private fun decode(uri: Uri, maxDim: Int): Bitmap? {
        val o = BitmapFactory.Options()
        o.inJustDecodeBounds = true
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
        if (o.outWidth <= 0) return null
        var sample = 1
        while (max(o.outWidth, o.outHeight) / (sample * 2) >= maxDim) sample *= 2
        val o2 = BitmapFactory.Options()
        o2.inSampleSize = sample
        var b = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o2) } ?: return null
        var deg = 0
        try {
            contentResolver.openInputStream(uri)?.use { s ->
                deg = when (ExifInterface(s).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
            }
        } catch (_: Exception) {
        }
        if (deg != 0) {
            val m = Matrix()
            m.postRotate(deg.toFloat())
            val r = Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true)
            if (r !== b) b.recycle()
            b = r
        }
        return b
    }

    private fun loadUri(u: Uri) {
        info.text = AppLang.t("در حال بارگذاری…", "Loading…")
        executor.execute {
            val b = try { decode(u, 2600) } catch (_: Throwable) { null }
            runOnUiThread {
                if (b == null) {
                    info.text = AppLang.t("عکس خوانده نشد", "The photo couldn't be read")
                } else {
                    view.setBitmap(b)
                    val ok = view.autoDetect()
                    info.text = if (ok) AppLang.t("کادر کاغذ خودکار پیدا شد؛ در صورت نیاز گوشه‌ها را اصلاح کنید.", "The paper frame was found automatically; adjust the corners if needed.") else AppLang.t("چهار دایره را روی گوشه‌های کاغذ بکشید.", "Drag the four circles onto the corners of the paper.")
                }
            }
        }
    }

    private fun rotate90() {
        val b = view.bitmap() ?: return
        val m = Matrix()
        m.postRotate(90f)
        view.setBitmap(Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true))
    }

    /** در حال پردازش یک صفحه؛ جلوی ثبت دوبارهٔ همان صفحه را می‌گیرد. */
    private var busy = false

    private fun addCurrent(finishAfter: Boolean) {
        if (busy) return
        val b = view.bitmap()
        if (b == null) {
            if (finishAfter) finishWithResult() else Toast.makeText(this, AppLang.t("ابتدا یک عکس بگیرید یا انتخاب کنید", "First take or choose a photo"), Toast.LENGTH_SHORT).show()
            return
        }
        val q = Array(4) { PointF(view.quad[it].x, view.quad[it].y) }
        val m = mode
        info.text = AppLang.t("در حال پردازش…", "Processing…")
        busy = true
        executor.execute {
            try {
                var out = DocFx.warp(b, q)
                out = when (m) {
                    1 -> DocFx.gray(out)
                    2 -> DocFx.blackWhiteDoc(out)
                    3 -> DocFx.enhance(out)
                    else -> out
                }
                val f = File(cacheDir, "scan_${System.currentTimeMillis()}_${pages.size + 1}." + if (m == 2) "png" else "jpg")
                FileOutputStream(f).use {
                    if (m == 2) out.compress(Bitmap.CompressFormat.PNG, 100, it) else out.compress(Bitmap.CompressFormat.JPEG, 93, it)
                }
                out.recycle()
                pages.add(f)
                runOnUiThread {
                    busy = false
                    view.setBitmap(null)
                    info.text = AppLang.t("${pages.size} صفحه آماده است. صفحهٔ بعدی را بگیرید یا «پایان و چاپ» را بزنید.", "${pages.size} pages are ready. Take the next page or tap “Finish and print”.")
                    if (finishAfter) finishWithResult()
                }
            } catch (t: Throwable) {
                runOnUiThread { busy = false; info.text = AppLang.t("پردازش ناموفق بود: ${t.message}", "Processing failed: ${t.message}") }
            }
        }
    }

    private fun finishWithResult() {
        if (pages.isEmpty()) {
            finish()
            return
        }
        val i = Intent()
        i.putStringArrayListExtra(EXTRA_RESULT_URIS, ArrayList(pages.map { Uri.fromFile(it).toString() }))
        setResult(RESULT_OK, i)
        finish()
    }
}
