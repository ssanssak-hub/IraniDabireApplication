package com.example.persianfontkeyboard.glyphrender

import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.ThemeManager
import com.example.persianfontkeyboard.handwriting.GridThinning
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

// ───────────────────────── ۲) ترتیب کشیدن حرف ─────────────────────────

/** خطوط کشیدنیِ حدسی یک حرف یا واژه، برگرفته از اسکلتِ شکل رندرشده. */
object StrokeOrder {
    class Result(val strokes: List<List<SkeletonTracer.Pt>>, val w: Int, val h: Int)

    fun of(ctx: Context, text: String, script: RenderScript, typeface: Typeface? = null): Result? {
        val rw = GlyphRenderEngine.render(ctx, text, script, typeface) ?: return null
        val isWord = rw.glyphs.size > 1
        val bw = if (isWord) 160 else 96
        val bh = if (isWord) 64 else 96
        val mask = if (isWord) GlyphRenderEngine.maskOfWord(rw, bw, bh) else GlyphRenderEngine.maskOfGlyph(rw.glyphs[0], bw, bh)
        for (x in 0 until bw) { mask[x] = false; mask[(bh - 1) * bw + x] = false }
        for (y in 0 until bh) { mask[y * bw] = false; mask[y * bw + bw - 1] = false }
        GridThinning.thin(mask, bw, bh)
        val strokes = SkeletonTracer.trace(mask, bw, bh, rw.rtl)
        if (strokes.isEmpty()) return null
        return Result(strokes, bw, bh)
    }
}

/** پخش انیمیشن کشیدن خط‌ها یکی‌یکی؛ شمارهٔ هر خط در آغازش نوشته می‌شود. */
class StrokeAnimView(ctx: Context) : View(ctx) {
    private var res: StrokeOrder.Result? = null
    private var progress = 1f
    private var anim: ValueAnimator? = null
    private val pad = 8f * resources.displayMetrics.density
    private val faint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val live = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = 0xFFE53935.toInt() }
    private val num = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; isFakeBoldText = true }
    private val ink = ThemeManager.themeColor(ctx, R.attr.appText)
    private val accent = ThemeManager.themeColor(ctx, R.attr.appAccent)

    fun set(r: StrokeOrder.Result) {
        res = r
        play()
    }

    fun play() {
        val r = res ?: return
        anim?.cancel()
        val total = SkeletonTracer.totalLength(r.strokes)
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = (total * 45f).toLong().coerceIn(1500L, 7000L)
            addUpdateListener { progress = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        anim?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val r = res ?: return
        val s = min((width - 2 * pad) / r.w, (height - 2 * pad) / r.h)
        val ox = (width - r.w * s) / 2f
        val oy = (height - r.h * s) / 2f
        faint.strokeWidth = max(3f, s * 2.4f); faint.color = (ink and 0x00FFFFFF) or 0x30000000
        live.strokeWidth = faint.strokeWidth; live.color = accent
        num.textSize = max(26f, s * 6f); num.color = ink

        var remaining = progress * SkeletonTracer.totalLength(r.strokes)
        var hx = Float.NaN; var hy = Float.NaN
        for ((si, st) in r.strokes.withIndex()) {
            val full = Path(); val part = Path()
            for ((i, p) in st.withIndex()) {
                val x = (p.x + 0.5f) * s + ox; val y = (p.y + 0.5f) * s + oy
                if (i == 0) full.moveTo(x, y) else full.lineTo(x, y)
            }
            canvas.drawPath(full, faint)
            if (remaining <= 0f) continue
            for ((i, p) in st.withIndex()) {
                val x = (p.x + 0.5f) * s + ox; val y = (p.y + 0.5f) * s + oy
                if (i == 0) { part.moveTo(x, y); hx = x; hy = y; continue }
                val q = st[i - 1]
                val dx = p.x - q.x; val dy = p.y - q.y
                val seg = kotlin.math.sqrt(dx * dx + dy * dy)
                if (remaining < seg) {
                    val f = remaining / seg
                    hx = (q.x + dx * f + 0.5f) * s + ox; hy = (q.y + dy * f + 0.5f) * s + oy
                    part.lineTo(hx, hy)
                    remaining = 0f
                    break
                }
                part.lineTo(x, y)
                hx = x; hy = y
                remaining -= seg
            }
            canvas.drawPath(part, live)
            val p0 = st[0]
            canvas.drawText((si + 1).toString(), (p0.x + 0.5f) * s + ox, (p0.y + 0.5f) * s + oy - faint.strokeWidth * 1.2f, num)
        }
        if (!hx.isNaN()) canvas.drawCircle(hx, hy, faint.strokeWidth * 0.9f, dot)
    }
}

// ───────────────────────── ۳) همپوشانی ─────────────────────────

/** رندر خودکار، شکل اسکن‌شده و (اگر باشد) دست‌خط را با سه رنگ روی هم می‌اندازد تا جای اختلاف دیده شود. */
class OverlayView(ctx: Context) : View(ctx) {
    private var auto: RenderedWord? = null
    private var scan: Bitmap? = null
    private var hand: Bitmap? = null
    private val pad = 6f * resources.displayMetrics.density

    companion object {
        const val C_AUTO = 0xFF1E88E5.toInt()
        const val C_SCAN = 0xFFFB8C00.toInt()
        const val C_HAND = 0xFF43A047.toInt()
        private const val ALPHA = 165
    }

    fun set(a: RenderedWord?, s: Bitmap?, h: Bitmap?) {
        auto = a; scan = s; hand = h
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val a = auto ?: return
        val b = a.wholeBounds
        if (b.width() <= 0f || b.height() <= 0f) return
        val bw = width - 2 * pad
        val bh = height - 2 * pad
        val sc = min(bw / b.width(), bh / b.height())
        val w = b.width() * sc; val h = b.height() * sc
        val rect = RectF((width - w) / 2f, (height - h) / 2f, (width + w) / 2f, (height + h) / 2f)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = C_AUTO; alpha = ALPHA }
        canvas.save()
        canvas.translate(rect.left - b.left * sc, rect.top - b.top * sc)
        canvas.scale(sc, sc)
        canvas.drawPath(a.whole, p)
        canvas.restore()
        val bp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        // اسکن و دست‌خط با «نسبت واقعی خودشان» (بدون کشیدگی) در همان کادر می‌نشینند؛ پس اختلاف شکل راست‌گو دیده می‌شود
        fun fitRect(bmp: Bitmap): RectF {
            val s2 = min(bw / bmp.width, bh / bmp.height)
            val w2 = bmp.width * s2; val h2 = bmp.height * s2
            return RectF((width - w2) / 2f, (height - h2) / 2f, (width + w2) / 2f, (height + h2) / 2f)
        }
        scan?.let {
            bp.colorFilter = PorterDuffColorFilter(C_SCAN, PorterDuff.Mode.SRC_IN); bp.alpha = ALPHA
            canvas.drawBitmap(it, null, fitRect(it), bp)
        }
        hand?.let {
            bp.colorFilter = PorterDuffColorFilter(C_HAND, PorterDuff.Mode.SRC_IN); bp.alpha = ALPHA
            canvas.drawBitmap(it, null, fitRect(it), bp)
        }
    }
}

/** نمودار ساده: چند سری درصد (۰..۱) روی ۰٪، ۵۰٪ و ۱۰۰٪؛ مقدار null نقطه را رد می‌کند. */
class SparklineView(ctx: Context) : View(ctx) {
    class Series(val color: Int, val values: List<Float?>)

    private var series: List<Series> = emptyList()
    private val pad = 10f * resources.displayMetrics.density
    private val grid = Paint().apply { color = (ThemeManager.themeColor(ctx, R.attr.appSecondaryText) and 0x00FFFFFF) or 0x55000000; strokeWidth = 1f }

    fun set(s: List<Series>) { series = s; invalidate() }

    override fun onDraw(canvas: Canvas) {
        val n = series.maxOfOrNull { it.values.size } ?: return
        val w = width - 2 * pad; val h = height - 2 * pad
        for (g in listOf(0f, 0.5f, 1f)) canvas.drawLine(pad, pad + h * (1 - g), pad + w, pad + h * (1 - g), grid)
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f }
        val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        for (s in series) {
            line.color = s.color; dot.color = s.color
            var prevX = Float.NaN; var prevY = Float.NaN
            for ((i, v) in s.values.withIndex()) {
                if (v == null) continue
                val x = if (n <= 1) pad + w / 2f else pad + w * i / (n - 1)
                val y = pad + h * (1 - v.coerceIn(0f, 1f))
                if (!prevX.isNaN()) canvas.drawLine(prevX, prevY, x, y, line)
                canvas.drawCircle(x, y, 5f, dot)
                prevX = x; prevY = y
            }
        }
    }
}

// ───────────────────────── ۵) خروجی SVG / PNG ─────────────────────────

object GlyphExport {

    private fun contoursOf(path: Path, step: Float = 1.2f): List<FloatArray> {
        val out = ArrayList<FloatArray>()
        val pm = PathMeasure(path, false)
        val pos = FloatArray(2)
        do {
            val len = pm.length
            if (len > 0.5f) {
                val n = max(8, ceil(len / step).toInt())
                val arr = FloatArray(n * 2)
                for (i in 0 until n) {
                    pm.getPosTan(len * i / n, pos, null)
                    arr[i * 2] = pos[0]; arr[i * 2 + 1] = pos[1]
                }
                out.add(arr)
            }
        } while (pm.nextContour())
        return out
    }

    private fun viewBox(w: RenderedWord): FloatArray {
        val b = w.wholeBounds
        val pad = 6f
        return floatArrayOf(b.left - pad, b.top - pad, b.width() + 2 * pad, b.height() + 2 * pad)
    }

    /** SVG کل واژه (یک مسیر). */
    fun svgWhole(w: RenderedWord, fill: String = "#000000", bg: String? = null): String =
        SvgExport.svg(viewBox(w), listOf(SvgExport.Piece("word", contoursOf(w.whole), fill)), bg, w.text)

    /** SVG حرف‌به‌حرف: هر حرف یک مسیر جدا با شناسهٔ letter-N و رنگ یکی‌درمیان. */
    fun svgLetters(w: RenderedWord, bg: String? = null): String {
        val pieces = w.glyphs.mapIndexed { i, g ->
            SvgExport.Piece("letter-${i + 1}", contoursOf(g.path), if (i % 2 == 0) "#111111" else "#1E88E5")
        }
        return SvgExport.svg(viewBox(w), pieces, bg, w.text)
    }

    fun png(w: RenderedWord, whiteBg: Boolean, widthPx: Int = 1024): ByteArray {
        val b = w.wholeBounds
        val hPx = (widthPx * (b.height() / max(b.width(), 1f))).toInt().coerceIn(64, 2048)
        val bmp = Bitmap.createBitmap(widthPx, hPx, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        if (whiteBg) c.drawColor(Color.WHITE)
        val m = widthPx * 0.04f
        GlyphRenderEngine.drawWord(c, w, RectF(m, m, widthPx - m, hPx - m), Color.BLACK)
        val bos = java.io.ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, bos)
        bmp.recycle()
        return bos.toByteArray()
    }

    private fun share(ctx: Context, name: String, mime: String, bytes: ByteArray) {
        try {
            val dir = File(ctx.cacheDir, "glyph_export").apply { mkdirs() }
            val f = File(dir, name)
            f.writeBytes(bytes)
            val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(send, AppLang.t("ذخیره یا اشتراک رندر", "Save or share the render"))
            if (ctx !is android.app.Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(chooser)
        } catch (_: Throwable) {
            Toast.makeText(ctx, AppLang.t("خروجی ساخته نشد.", "The export couldn't be created."), Toast.LENGTH_LONG).show()
        }
    }

    /** گفتگوی انتخاب قالب خروجی برای یک واژهٔ رندرشده. */
    fun showDialog(ctx: Context, w: RenderedWord) {
        // با Activity: همان مجموعهٔ خروجی‌های ویرایشگر اصلی (ثابت + متحرک + پس‌زمینهٔ مشترک)
        if (ctx is android.app.Activity) { GlyphMediaExport.showDialog(ctx, w); return }
        val items = arrayOf(
            AppLang.t("SVG برداری (کل واژه)", "Vector SVG (whole word)"),
            AppLang.t("SVG برداری (حرف‌به‌حرف، هر حرف یک مسیر)", "Vector SVG (letter by letter, one path each)"),
            AppLang.t("PNG با زمینهٔ شفاف", "PNG with a transparent background"),
            AppLang.t("PNG روی زمینهٔ سفید", "PNG on a white background")
        )
        AlertDialog.Builder(ctx).setTitle(AppLang.t("ذخیرهٔ رندر خودکار", "Save the automatic render"))
            .setItems(items) { _, i ->
                val stamp = System.currentTimeMillis()
                when (i) {
                    0 -> share(ctx, "glyph_render_$stamp.svg", "image/svg+xml", svgWhole(w).toByteArray(Charsets.UTF_8))
                    1 -> share(ctx, "glyph_letters_$stamp.svg", "image/svg+xml", svgLetters(w).toByteArray(Charsets.UTF_8))
                    2 -> share(ctx, "glyph_render_$stamp.png", "image/png", png(w, false))
                    else -> share(ctx, "glyph_render_${stamp}_white.png", "image/png", png(w, true))
                }
            }.setNegativeButton(AppLang.t("بستن", "Close"), null).show()
    }
}

// ───────────────────────── ۱) تمرین شکل حروف ─────────────────────────

/** بوم کشیدن با انگشت؛ راهنمای کم‌رنگِ رندر خودکار زیر آن دیده می‌شود. */
class PracticeCanvas(ctx: Context) : View(ctx) {
    var guide: RenderedWord? = null
        set(v) { field = v; invalidate() }
    var showGuide: Boolean = true
        set(v) { field = v; invalidate() }
    /** راهنمای دست‌خط ذخیره‌شدهٔ کاربر (برای مقایسهٔ دست‌خط تازه با قدیمی). */
    var guideHand: com.example.persianfontkeyboard.handwriting.HandwritingShape? = null
        set(v) { field = v; invalidate() }
    private val strokes = ArrayList<Path>()
    private var cur: Path? = null
    private var lastX = 0f
    private var lastY = 0f
    private val pad = 10f * resources.displayMetrics.density
    private val ink = ThemeManager.themeColor(ctx, R.attr.appText)
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }

    val hasInk: Boolean get() = strokes.isNotEmpty()

    fun clear() { strokes.clear(); cur = null; invalidate() }

    private fun penWidth() = max(6f, min(width, height) * 0.045f)

    override fun onDraw(canvas: Canvas) {
        val g = guide
        if (showGuide && g != null) GlyphRenderEngine.drawWord(canvas, g, RectF(pad, pad, width - pad, height - pad), (ink and 0x00FFFFFF) or 0x40000000)
        val gh = guideHand
        if (showGuide && gh != null) com.example.persianfontkeyboard.handwriting.HandwritingRender.draw(canvas, gh, RectF(pad, pad, width - pad, height - pad), (ink and 0x00FFFFFF) or 0x40000000)
        pen.color = ThemeManager.themeColor(context, R.attr.appAccent)
        pen.strokeWidth = penWidth()
        for (p in strokes) canvas.drawPath(p, pen)
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        when (ev.action) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val p = Path().apply { moveTo(ev.x, ev.y); lineTo(ev.x + 0.1f, ev.y + 0.1f) }
                cur = p; strokes.add(p); lastX = ev.x; lastY = ev.y
            }
            MotionEvent.ACTION_MOVE -> {
                cur?.quadTo(lastX, lastY, (ev.x + lastX) / 2f, (ev.y + lastY) / 2f)
                lastX = ev.x; lastY = ev.y
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                cur?.lineTo(ev.x, ev.y)
                cur = null
                if (ev.action == MotionEvent.ACTION_UP) performClick()
            }
        }
        invalidate()
        return true
    }

    override fun performClick(): Boolean = super.performClick()

    /** نقاشی کاربر روی زمینهٔ سفید (قلم سیاه)؛ برای مقایسه. */
    fun rasterize(): Bitmap? {
        if (width < 8 || height < 8 || strokes.isEmpty()) return null
        val s = min(1f, 256f / max(width, height))
        val bmp = Bitmap.createBitmap(max(1, (width * s).toInt()), max(1, (height * s).toInt()), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.WHITE)
        c.scale(s, s)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; color = Color.BLACK; strokeWidth = penWidth() }
        for (st in strokes) c.drawPath(st, p)
        return bmp
    }
}

object GlyphPractice {

    private fun dp(c: Context, v: Int) = (v * c.resources.displayMetrics.density).toInt()

    /** شباهت (۰..۱) نقاشی کاربر با شکل رندر خودکار؛ null = چیزی کشیده نشده یا قابل سنجش نبود. */
    fun scoreOf(canvasView: PracticeCanvas, target: RenderedWord): Float? {
        val bmp = canvasView.rasterize() ?: return null
        val isWord = target.glyphs.size > 1
        val bw = if (isWord) 160 else 96
        val bh = if (isWord) 64 else 96
        val um = GlyphCompare.maskOfBitmap(bmp, bw, bh)
        bmp.recycle()
        val ue = um?.let { GlyphCompare.entryOfMask(it, bw, bh) } ?: return null
        val tm = if (isWord) GlyphRenderEngine.maskOfWord(target, bw, bh) else GlyphRenderEngine.maskOfGlyph(target.glyphs[0], bw, bh)
        val te = GlyphCompare.entryOfMask(tm, bw, bh) ?: return null
        return GlyphCompare.score(ue, te)
    }

    fun verdict(ctx: Context, s: Float): String {
        val t = ScoreCalibration.get(ctx)
        return when {
            s >= t.excellent -> AppLang.t("عالی 🎯", "Excellent 🎯")
            s >= t.good -> AppLang.t("خوب 👍", "Good 👍")
            s >= t.close -> AppLang.t("نزدیک است؛ دوباره امتحان کنید", "Close; try again")
            else -> AppLang.t("شکل متفاوت است؛ راهنما را روشن کنید", "The shape differs; turn the guide on")
        }
    }

    /** شباهت نقاشی کاربر با یک دست‌خط ذخیره‌شده. */
    fun scoreAgainstHand(canvasView: PracticeCanvas, shape: com.example.persianfontkeyboard.handwriting.HandwritingShape): Float? {
        val bmp = canvasView.rasterize() ?: return null
        val um = GlyphCompare.maskOfBitmap(bmp, 160, 64)
        bmp.recycle()
        val ue = um?.let { GlyphCompare.entryOfMask(it, 160, 64) } ?: return null
        val te = GlyphCompare.maskOfHandwriting(shape, 160, 64)?.let { GlyphCompare.entryOfMask(it, 160, 64) } ?: return null
        return GlyphCompare.score(ue, te)
    }

    /**
     * پنجرهٔ تمرین: [target] حرف یا واژه‌ای که باید کشیده شود؛ [pool] حرف‌هایی که «حرف بعدی» از آن‌ها انتخاب می‌شود.
     * نتیجه‌ها در تاریخچه ثبت می‌شوند.
     */
    fun show(
        act: AppCompatActivity, script: RenderScript, target: String, pool: List<String> = emptyList(),
        /** حالت مرور (صف لایتنر): فقط عنوان تغییر می‌کند؛ نتیجه همیشه در صف مرور هم ثبت می‌شود. */
        review: Boolean = false
    ) {
        var current = GlyphClusters.clean(target)
        val col = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(act, 16), dp(act, 8), dp(act, 16), dp(act, 4))
        }
        val title = TextView(act).apply {
            textSize = 26f
            gravity = android.view.Gravity.CENTER
            typeface = script.typeface(act)
            setTextColor(ThemeManager.themeColor(act, R.attr.appText))
        }
        col.addView(title, LinearLayout.LayoutParams(-1, -2))
        val cv = PracticeCanvas(act).apply {
            background = GradientDrawable().apply {
                setColor(ThemeManager.themeColor(act, R.attr.appSurface))
                cornerRadius = dp(act, 12).toFloat()
                setStroke(dp(act, 1), ThemeManager.themeColor(act, R.attr.appSecondaryText))
            }
        }
        col.addView(cv, LinearLayout.LayoutParams(-1, dp(act, 230)).apply { topMargin = dp(act, 6) })
        val result = TextView(act).apply {
            textSize = 14f
            gravity = android.view.Gravity.CENTER
            setTextColor(ThemeManager.themeColor(act, R.attr.appText))
            text = AppLang.t("با انگشت بکشید، سپس «بررسی» را بزنید.", "Draw with your finger, then tap “Check”.")
        }
        col.addView(result, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(act, 6) })

        fun load() {
            title.text = current
            cv.guide = GlyphRenderEngine.render(act, current, script)
            cv.clear()
            result.text = AppLang.t("با انگشت بکشید، سپس «بررسی» را بزنید.", "Draw with your finger, then tap “Check”.")
        }

        fun btn(t: String, onClick: () -> Unit) = Button(act).apply {
            text = t; isAllCaps = false; textSize = 12f
            minWidth = 0; minimumWidth = 0
            setOnClickListener { onClick() }
        }
        val row1 = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        row1.addView(btn(AppLang.t("✔ بررسی", "✔ Check")) {
            val tw = cv.guide
            val s = if (tw != null) scoreOf(cv, tw) else null
            if (s == null) {
                result.text = AppLang.t("هنوز چیزی نکشیده‌اید.", "You haven't drawn anything yet.")
            } else {
                result.text = AppLang.t("شباهت: ٪${MaskOps.percent(s)} — ", "Similarity: ${MaskOps.percent(s)}% — ") + verdict(act, s) +
                    "\n" + AppLang.t("(سنجش شکل مسیر است، نه اندازه و جای نوشتن؛ درصد تقریبی است)", "(It measures the path shape, not size or position; the percentage is approximate)")
                CompareHistory.record(act, current, script, "practice", s, null, null)
                // مرور فاصله‌دار: موفقیت یک جعبه بالا، شکست (یا ضعیف بودن) وارد صف
                ReviewQueue.report(act, script, current, s >= ScoreCalibration.get(act).good)
            }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        row1.addView(btn(AppLang.t("🧽 پاک", "🧽 Clear")) { cv.clear() }, LinearLayout.LayoutParams(0, -2, 1f))
        row1.addView(btn(AppLang.t("👁 راهنما", "👁 Guide")) { cv.showGuide = !cv.showGuide }, LinearLayout.LayoutParams(0, -2, 1f))
        col.addView(row1)
        val row2 = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        row2.addView(btn(AppLang.t("▶ ترتیب کشیدن", "▶ Stroke order")) { showStrokeOrder(act, script, current) }, LinearLayout.LayoutParams(0, -2, 1f))
        if (pool.size > 1) {
            row2.addView(btn(AppLang.t("🎲 بعدی", "🎲 Next")) {
                val others = pool.filter { it != current }
                if (others.isNotEmpty()) { current = others.random(); load() }
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        row2.addView(btn(AppLang.t("📈 تاریخچه", "📈 History")) { CompareHistoryUi.showWord(act, current, script) }, LinearLayout.LayoutParams(0, -2, 1f))
        col.addView(row2)
        val row3 = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        row3.addView(btn(AppLang.t("🧠 مرور (${ReviewQueue.due(act).size})", "🧠 Review (${ReviewQueue.due(act).size})")) { ReviewUi.start(act) }, LinearLayout.LayoutParams(0, -2, 1f))
        row3.addView(btn(AppLang.t("🎚 کالیبره", "🎚 Calibrate")) { CalibrationUi.show(act, script) }, LinearLayout.LayoutParams(0, -2, 1f))
        row3.addView(btn(AppLang.t("📄 برگهٔ PDF", "📄 PDF sheet")) { PracticeSheetUi.show(act, script, current) }, LinearLayout.LayoutParams(0, -2, 1f))
        col.addView(row3)
        load()
        AlertDialog.Builder(act).setTitle((if (review) AppLang.t("مرور حرف‌ها — ", "Letter review — ") else AppLang.t("تمرین شکل حروف — ", "Letter shape practice — ")) + script.title)
            .setView(ScrollView(act).apply { addView(col) })
            .setPositiveButton(AppLang.t("بستن", "Close"), null).show()
    }

    /**
     * با دست‌خط تازه روی دست‌خط ذخیره‌شدهٔ همین واژه بکشید و شباهت (پایداری دست‌خط در طول زمان) را ببینید.
     * [text] واژه‌ای که دست‌خطش ذخیره شده؛ [shape] همان دست‌خط.
     */
    fun showAgainstHandwriting(act: AppCompatActivity, term: String, shape: com.example.persianfontkeyboard.handwriting.HandwritingShape) {
        val script = RenderScript.forTerm(term, null) ?: RenderScript.PERSIAN_ARABIC
        val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(act, 16), dp(act, 8), dp(act, 16), dp(act, 4)) }
        val cv = PracticeCanvas(act).apply {
            guideHand = shape
            background = GradientDrawable().apply {
                setColor(ThemeManager.themeColor(act, R.attr.appSurface)); cornerRadius = dp(act, 12).toFloat()
                setStroke(dp(act, 1), ThemeManager.themeColor(act, R.attr.appSecondaryText))
            }
        }
        col.addView(cv, LinearLayout.LayoutParams(-1, dp(act, 200)))
        val res = TextView(act).apply {
            textSize = 14f; gravity = android.view.Gravity.CENTER
            setTextColor(ThemeManager.themeColor(act, R.attr.appText))
            text = AppLang.t("«$term» را با دست‌خط امروزتان بنویسید؛ دست‌خط ذخیره‌شده کم‌رنگ زیر آن است.", "Write “$term” in today's handwriting; the saved handwriting is faint underneath.")
        }
        col.addView(res)
        val row = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(Button(act).apply {
            this.text = AppLang.t("✔ مقایسه", "✔ Compare"); isAllCaps = false
            setOnClickListener {
                val s = scoreAgainstHand(cv, shape)
                if (s == null) res.text = AppLang.t("هنوز چیزی نکشیده‌اید.", "You haven't drawn anything yet.")
                else {
                    res.text = AppLang.t("شباهت با دست‌خط ذخیره‌شده: ٪${MaskOps.percent(s)}", "Similarity to the saved handwriting: ${MaskOps.percent(s)}%")
                    CompareHistory.record(act, term, script, "practice", s, null, null)
                }
            }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(Button(act).apply { this.text = AppLang.t("🧽 پاک", "🧽 Clear"); isAllCaps = false; setOnClickListener { cv.clear() } }, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(Button(act).apply { this.text = AppLang.t("👁 راهنما", "👁 Guide"); isAllCaps = false; setOnClickListener { cv.showGuide = !cv.showGuide } }, LinearLayout.LayoutParams(0, -2, 1f))
        col.addView(row)
        AlertDialog.Builder(act).setTitle(AppLang.t("دست‌خط تازه با ذخیره‌شده", "New vs saved handwriting"))
            .setView(ScrollView(act).apply { addView(col) }).setPositiveButton(AppLang.t("بستن", "Close"), null).show()
    }

    /** پنجرهٔ انیمیشن ترتیب کشیدن (حدسی، برگرفته از اسکلت شکل). */
    fun showStrokeOrder(act: Context, script: RenderScript, text: String) {
        val r = StrokeOrder.of(act, text, script)
        if (r == null) {
            Toast.makeText(act, AppLang.t("برای این متن ترتیب کشیدن ساخته نشد.", "No stroke order could be built for this text."), Toast.LENGTH_LONG).show()
            return
        }
        val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(act, 16), dp(act, 8), dp(act, 16), dp(act, 4)) }
        val v = StrokeAnimView(act)
        col.addView(v, LinearLayout.LayoutParams(-1, dp(act, 220)))
        v.set(r)
        col.addView(TextView(act).apply {
            textSize = 11.5f
            setTextColor(ThemeManager.themeColor(act, R.attr.appSecondaryText))
            this.text = AppLang.t("ترتیب و جهت کشیدن از روی اسکلت شکل حدس زده می‌شود و ترتیب رسمی خوشنویسی نیست.", "The order and direction are guessed from the shape's skeleton; it isn't an official calligraphic order.")
        })
        col.addView(Button(act).apply { this.text = AppLang.t("↻ دوباره پخش", "↻ Replay"); isAllCaps = false; setOnClickListener { v.play() } })
        AlertDialog.Builder(act).setTitle(AppLang.t("ترتیب کشیدن — ", "Stroke order — ") + text).setView(col)
            .setPositiveButton(AppLang.t("بستن", "Close"), null).show()
    }
}

// ───────────────────────── ۶) تاریخچه ─────────────────────────

object CompareHistoryUi {

    private fun dp(c: Context, v: Int) = (v * c.resources.displayMetrics.density).toInt()
    private fun pct(f: Float) = "٪" + MaskOps.percent(f)

    private fun line(ctx: Context, t: String, bold: Boolean = false) = TextView(ctx).apply {
        text = t; textSize = 12.5f
        if (bold) setTypeface(typeface, Typeface.BOLD)
        setTextColor(ThemeManager.themeColor(ctx, R.attr.appText))
        textDirection = View.TEXT_DIRECTION_FIRST_STRONG_RTL
        setPadding(0, dp(ctx, 3), 0, dp(ctx, 3))
    }

    private fun summaryText(label: String, vs: List<Float>): String? {
        val s = HistoryCodec.summarize(vs) ?: return null
        val tr = s.trend?.let { t ->
            if (t > 0.03f) AppLang.t(" · رو به بهبود ↗", " · improving ↗")
            else if (t < -0.03f) AppLang.t(" · رو به کاهش ↘", " · declining ↘")
            else AppLang.t(" · تقریباً ثابت", " · about flat")
        }.orEmpty()
        return "$label: " + AppLang.t("${s.count} بار، میانگین ${pct(s.avg)}، بهترین ${pct(s.best)}", "${s.count}×, avg ${pct(s.avg)}, best ${pct(s.best)}") + tr
    }

    fun showWord(act: AppCompatActivity, text: String, script: RenderScript) {
        val es = CompareHistory.forWord(act, text, script)
        val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(act, 16), dp(act, 8), dp(act, 16), dp(act, 4)) }
        if (es.isEmpty()) {
            col.addView(line(act, AppLang.t("هنوز مقایسه یا تمرینی برای «$text» ثبت نشده است.", "No comparison or practice has been recorded for “$text” yet.")))
        } else {
            val sp = SparklineView(act)
            sp.set(listOf(
                SparklineView.Series(OverlayView.C_SCAN, es.map { if (it.kind == "scan") it.a else null }),
                SparklineView.Series(OverlayView.C_HAND, es.map { if (it.kind == "scan") it.b else null }),
                SparklineView.Series(OverlayView.C_AUTO, es.map { if (it.kind == "practice") it.a else null })
            ))
            col.addView(sp, LinearLayout.LayoutParams(-1, dp(act, 130)))
            val legend = SpannableString(AppLang.t("■ اسکن↔رندر    ■ اسکن↔دست‌خط    ■ تمرین", "■ scan↔render    ■ scan↔handwriting    ■ practice"))
            for ((mark, c) in listOf(0 to OverlayView.C_SCAN, 1 to OverlayView.C_HAND, 2 to OverlayView.C_AUTO)) {
                var idx = -1
                repeat(mark + 1) { idx = legend.indexOf('■', idx + 1) }
                if (idx >= 0) legend.setSpan(ForegroundColorSpan(c), idx, idx + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            col.addView(TextView(act).apply { this.text = legend; textSize = 11.5f })
            summaryText(AppLang.t("اسکن↔رندر خودکار", "Scan↔auto render"), es.filter { it.kind == "scan" }.mapNotNull { it.a })?.let { col.addView(line(act, it)) }
            summaryText(AppLang.t("اسکن↔دست‌خط من", "Scan↔my handwriting"), es.filter { it.kind == "scan" }.mapNotNull { it.b })?.let { col.addView(line(act, it)) }
            summaryText(AppLang.t("تمرین", "Practice"), es.filter { it.kind == "practice" }.mapNotNull { it.a })?.let { col.addView(line(act, it)) }
            val df = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
            col.addView(line(act, AppLang.t("آخرین ثبت‌ها", "Latest records"), bold = true))
            for (e in es.takeLast(8).reversed()) {
                val what = if (e.kind == "practice") AppLang.t("تمرین ${e.a?.let { pct(it) } ?: "—"}", "practice ${e.a?.let { pct(it) } ?: "—"}")
                else AppLang.t("اسکن↔رندر ${e.a?.let { pct(it) } ?: "—"} · اسکن↔دست‌خط ${e.b?.let { pct(it) } ?: "—"}", "scan↔render ${e.a?.let { pct(it) } ?: "—"} · scan↔hand ${e.b?.let { pct(it) } ?: "—"}")
                col.addView(line(act, df.format(Date(e.ts)) + "  ·  " + what))
            }
        }
        AlertDialog.Builder(act).setTitle(AppLang.t("تاریخچه — ", "History — ") + text)
            .setView(ScrollView(act).apply { addView(col) })
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .apply {
                if (es.isNotEmpty()) setNeutralButton(AppLang.t("حذف تاریخچهٔ این واژه", "Delete this word's history")) { _, _ -> CompareHistory.clearWord(act, text, script) }
            }.show()
    }

    /** فهرست همهٔ واژه‌هایی که مقایسه یا تمرین داشته‌اند. */
    fun showAll(act: AppCompatActivity) {
        val all = CompareHistory.all(act)
        val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(act, 12), dp(act, 8), dp(act, 12), dp(act, 4)) }
        if (all.isEmpty()) col.addView(line(act, AppLang.t("هنوز چیزی ثبت نشده است. با مقایسهٔ اسکن یا تمرین حروف شروع کنید.", "Nothing is recorded yet. Start with a scan comparison or letter practice.")))
        for (h in all.take(100)) {
            val rs = RenderScript.byId(h.scriptId) ?: continue
            val last = h.last
            val lastPct = last?.a?.let { " · " + pct(it) }.orEmpty()
            col.addView(Button(act).apply {
                text = "${h.text}   (${rs.title}) · ${h.entries.size}×$lastPct"
                isAllCaps = false
                textSize = 12.5f
                setOnClickListener { showWord(act, h.text, rs) }
            })
        }
        AlertDialog.Builder(act).setTitle(AppLang.t("تاریخچهٔ مقایسه و تمرین", "Comparison and practice history"))
            .setView(ScrollView(act).apply { addView(col) })
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .apply {
                if (all.isNotEmpty()) setNeutralButton(AppLang.t("پاک کردن همه", "Clear all")) { _, _ ->
                    AlertDialog.Builder(act).setMessage(AppLang.t("همهٔ تاریخچه پاک شود؟", "Clear all history?"))
                        .setPositiveButton(AppLang.t("پاک شود", "Clear")) { _, _ -> CompareHistory.clear(act) }
                        .setNegativeButton(AppLang.t("نه", "No"), null).show()
                }
            }.show()
    }
}
