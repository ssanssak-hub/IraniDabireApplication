package com.example.persianfontkeyboard.glyphrender

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.LruCache
import kotlin.math.max
import kotlin.math.min

/**
 * یک حرف رندرشده: شکل برداری (Path) آن حرف «همان‌طور که در واژه دیده می‌شود» (با شکل آغازی/میانی/پایانی
 * در خط‌های پیوسته). مختصات در «فضای واحد» است: اندازهٔ قلم = [GlyphRenderEngine.UNIT] و خط پایه y = 0.
 */
class RenderedGlyph(
    /** شمارهٔ حرف در ترتیب نوشتن (منطقی). */
    val index: Int,
    /** نویسه‌های این حرف (نویسه + نشانه‌های چسبیده). */
    val text: String,
    val path: Path,
    val bounds: RectF,
    /** اگر برش دقیق Path ممکن نبود، کل شکلِ واژه نگه داشته می‌شود و هنگام کشیدن با این مستطیل بریده می‌شود. */
    private val clip: RectF?
) {
    fun draw(canvas: Canvas, paint: Paint) {
        if (clip == null) {
            canvas.drawPath(path, paint)
        } else {
            canvas.save()
            canvas.clipRect(clip)
            canvas.drawPath(path, paint)
            canvas.restore()
        }
    }
}

/** یک واژه (یا عبارت) رندرشده با فهرست حروفش. */
class RenderedWord(
    val text: String,
    val script: RenderScript,
    /** جهت اجرای متن (همان تصمیم Paint/TextView). */
    val rtl: Boolean,
    val whole: Path,
    val wholeBounds: RectF,
    /** به ترتیب نوشتن (منطقی)؛ برای ترتیب دیداری [GlyphRenderEngine.visualOrder] را بخواهید. */
    val glyphs: List<RenderedGlyph>,
    /** مرزهای خط (فضای واحد): ascent منفی و descent مثبت. */
    val ascent: Float,
    val descent: Float
) {
    val isEmpty: Boolean get() = glyphs.isEmpty() || wholeBounds.width() <= 0f || wholeBounds.height() <= 0f
}

/**
 * موتور رندر خودکار شکل حروف: برای هر واژه، در هر خطی (دبیره‌های باستانی، لاتین، فارسی/عربی)
 * شکل برداری حرف‌ها را از فونت درست می‌سازد؛ تیز در هر اندازه، بدون عکس و بدون وابستگی به دست‌خط.
 *
 * روش: کل واژه یک‌بار با Paint شکل‌دهی (shaping) می‌شود تا اتصال‌ها و شکل‌های بافتاریِ فارسی/عربی درست باشد؛
 * سپس مرز هر حرف از «پیشروی» (advance) همان فونت به‌دست می‌آید و Path کل واژه با آن مرز بریده می‌شود.
 */
object GlyphRenderEngine {

    /** اندازهٔ قلمِ فضای واحد. */
    const val UNIT = 100f

    /** سقف طول متن برای یک رندر (متن بلندتر بریده می‌شود تا کند نشود). */
    private const val MAX_CHARS = 160

    private val cache = LruCache<String, RenderedWord>(400)

    private fun key(text: String, script: RenderScript, tf: Typeface): String =
        script.id + "|" + System.identityHashCode(tf) + "|" + text

    /**
     * واژه را رندر می‌کند؛ null = چیزی برای کشیدن نبود (متن خالی یا فونت گلیفی نداشت).
     * [typeface] اگر داده شود به‌جای فونت پیش‌فرضِ خط به کار می‌رود.
     */
    fun render(ctx: Context, text: String, script: RenderScript, typeface: Typeface? = null): RenderedWord? {
        val tf = script.typeface(ctx, typeface)
        val clean = GlyphClusters.clean(text).let { if (it.length > MAX_CHARS) it.substring(0, MAX_CHARS) else it }
        if (clean.isEmpty()) return null
        val k = key(clean, script, tf)
        cache.get(k)?.let { return it }
        val built: RenderedWord? = try { build(clean, script, tf) } catch (_: Throwable) { null }
        if (built == null) return null
        cache.put(k, built)
        return built
    }

    /** یک حرفِ تنها (شکل جداافتادهٔ آن حرف)؛ برای جدول آموزشی و مقایسهٔ حرف‌به‌حرف. */
    fun renderIsolated(ctx: Context, letter: String, script: RenderScript, typeface: Typeface? = null): RenderedGlyph? =
        render(ctx, letter, script, typeface)?.glyphs?.firstOrNull()

    fun clearCache() = cache.evictAll()

    // ───────────────────────── ساخت ─────────────────────────

    private class Span(val cluster: GlyphClusters.Cluster, var x0: Float, var x1: Float, var text: String)

    private fun build(text: String, script: RenderScript, tf: Typeface): RenderedWord? {
        val n = text.length
        val rtl = GlyphClusters.firstStrongRtl(text)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = tf
            textSize = UNIT
            isLinearText = true
        }
        val whole = Path()
        paint.getTextPath(text, 0, n, 0f, 0f, whole)
        val wb = RectF()
        whole.computeBounds(wb, true)
        if (wb.width() <= 0f || wb.height() <= 0f) return null

        val total = paint.getRunAdvance(text, 0, n, 0, n, rtl, n)
        val clusters = GlyphClusters.split(text)
        if (clusters.isEmpty()) return null

        // بازهٔ دیداری (x) هر حرف
        val spans = ArrayList<Span>(clusters.size)
        for (c in clusters) {
            val a0 = paint.getRunAdvance(text, 0, n, 0, n, rtl, c.start)
            val a1 = paint.getRunAdvance(text, 0, n, 0, n, rtl, c.end)
            val x0 = if (rtl) total - a1 else a0
            val x1 = if (rtl) total - a0 else a1
            spans.add(Span(c, min(x0, x1), max(x0, x1), c.text))
        }
        // نویسه‌هایی که پیشروی ندارند (مثل نیمهٔ دوم یک لیگاتور) به حرف پیشین می‌چسبند
        val merged = ArrayList<Span>(spans.size)
        for (s in spans) {
            val prev = merged.lastOrNull()
            if (prev != null && (s.x1 - s.x0) < 0.5f) {
                prev.text += s.text
                prev.x0 = min(prev.x0, s.x0)
                prev.x1 = max(prev.x1, s.x1)
            } else {
                merged.add(s)
            }
        }
        // حرف‌های سرِ چپ و راست جلوتر از مرزشان را هم نگه دارند (کشیدگی‌ها و لبه‌های بیرون‌زده)
        val minX = merged.minOf { it.x0 }
        val maxX = merged.maxOf { it.x1 }

        val fm = paint.fontMetrics
        val top = min(fm.ascent, wb.top) - UNIT
        val bottom = max(fm.descent, wb.bottom) + UNIT

        val glyphs = ArrayList<RenderedGlyph>(merged.size)
        for ((i, s) in merged.withIndex()) {
            val left = if (s.x0 <= minX + 0.01f) -10_000f else s.x0
            val right = if (s.x1 >= maxX - 0.01f) 10_000f else s.x1
            val box = RectF(left, top, right, bottom)
            val clipPath = Path().apply { addRect(box, Path.Direction.CW) }
            val piece = Path(whole)
            val ok = try { piece.op(clipPath, Path.Op.INTERSECT) } catch (_: Throwable) { false }
            val gb = RectF()
            if (ok) {
                piece.computeBounds(gb, true)
                if (gb.width() <= 0f && gb.height() <= 0f) continue
                glyphs.add(RenderedGlyph(i, s.text, piece, gb, null))
            } else {
                gb.set(wb)
                if (!gb.intersect(box)) continue
                glyphs.add(RenderedGlyph(i, s.text, Path(whole), gb, box))
            }
        }
        if (glyphs.isEmpty()) return null
        return RenderedWord(text, script, rtl, whole, wb, glyphs, fm.ascent, fm.descent)
    }

    // ───────────────────────── ترتیب و چیدمان ─────────────────────────

    /** حروف به ترتیب دیداری، چپ به راست. */
    fun visualOrder(w: RenderedWord): List<RenderedGlyph> = w.glyphs.sortedBy { it.bounds.centerX() }

    /** فاصلهٔ میان حروف در حالت «حرف‌به‌حرف» (فضای واحد). */
    const val LETTER_GAP = 14f

    /** نتیجهٔ چیدمان حرف‌به‌حرف: مستطیل هر حرف، مقیاس مشترک و بالاترین نقطهٔ حرف‌ها (برای خط پایهٔ مشترک). */
    class LettersLayout(val cells: List<Pair<RenderedGlyph, RectF>>, val scale: Float, val top: Float) {
        val isEmpty: Boolean get() = cells.isEmpty()
    }

    /** چیدمان حالت حرف‌به‌حرف: مستطیل هر حرف در [box] (به ترتیب دیداری)، با حفظ خط پایهٔ مشترک. */
    fun lettersLayout(w: RenderedWord, box: RectF, gap: Float = LETTER_GAP): LettersLayout {
        val order = visualOrder(w)
        if (order.isEmpty() || box.width() <= 0f || box.height() <= 0f) return LettersLayout(emptyList(), 1f, 0f)
        var total = 0f
        var top = Float.MAX_VALUE
        var bottom = -Float.MAX_VALUE
        for (g in order) {
            total += g.bounds.width()
            top = min(top, g.bounds.top)
            bottom = max(bottom, g.bounds.bottom)
        }
        total += gap * (order.size - 1)
        val h = max(bottom - top, 1f)
        val scale = min(box.width() / total, box.height() / h)
        var x = box.left + (box.width() - total * scale) / 2f
        val y0 = box.top + (box.height() - h * scale) / 2f
        val out = ArrayList<Pair<RenderedGlyph, RectF>>(order.size)
        for (g in order) {
            val w1 = g.bounds.width() * scale
            out.add(g to RectF(x, y0, x + w1, y0 + h * scale))
            x += w1 + gap * scale
        }
        return LettersLayout(out, scale, top)
    }

    /**
     * واژه را با حفظ نسبت در [box] می‌کشد. [maxScale] سقف بزرگ‌نمایی (برای واژه‌های کوتاه) است.
     */
    fun drawWord(canvas: Canvas, w: RenderedWord, box: RectF, color: Int, maxScale: Float = Float.MAX_VALUE) {
        if (w.isEmpty || box.width() <= 0f || box.height() <= 0f) return
        val b = w.wholeBounds
        val s = min(min(box.width() / b.width(), box.height() / b.height()), maxScale)
        val dx = box.left + (box.width() - b.width() * s) / 2f - b.left * s
        val dy = box.top + (box.height() - b.height() * s) / 2f - b.top * s
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; this.color = color }
        canvas.save()
        canvas.translate(dx, dy)
        canvas.scale(s, s)
        canvas.drawPath(w.whole, p)
        canvas.restore()
    }

    /** مثل [drawWord] ولی حرف‌ها جدا از هم و یکی‌درمیان با دو رنگ تا مرز حرف‌ها دیده شود. */
    fun drawLetters(canvas: Canvas, w: RenderedWord, box: RectF, colorA: Int, colorB: Int, highlight: Set<Int> = emptySet(), highlightColor: Int = colorA) {
        val lay = lettersLayout(w, box)
        if (lay.isEmpty) return
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val scale = lay.scale
        val top = lay.top
        for ((k, pr) in lay.cells.withIndex()) {
            val (g, r) = pr
            p.color = if (g.index in highlight) highlightColor else if (k % 2 == 0) colorA else colorB
            canvas.save()
            canvas.translate(r.left - g.bounds.left * scale, r.top - top * scale)
            canvas.scale(scale, scale)
            g.draw(canvas, p)
            canvas.restore()
        }
    }

    // ───────────────────────── ماسک برای مقایسه ─────────────────────────

    /** ماسک جوهر (true = جوهر) یک واژه با اندازهٔ [bw]×[bh]. */
    fun maskOfWord(w: RenderedWord, bw: Int, bh: Int): BooleanArray = maskOf(bw, bh) { c, box -> drawWord(c, w, box, Color.WHITE) }

    /** ماسک جوهر یک حرف. */
    fun maskOfGlyph(g: RenderedGlyph, bw: Int, bh: Int): BooleanArray = maskOf(bw, bh) { c, box ->
        val b = g.bounds
        val s = min(box.width() / max(b.width(), 1f), box.height() / max(b.height(), 1f))
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = Color.WHITE }
        c.save()
        c.translate(box.left + (box.width() - b.width() * s) / 2f - b.left * s, box.top + (box.height() - b.height() * s) / 2f - b.top * s)
        c.scale(s, s)
        g.draw(c, p)
        c.restore()
    }

    private fun maskOf(bw: Int, bh: Int, draw: (Canvas, RectF) -> Unit): BooleanArray {
        val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        draw(c, RectF(3f, 3f, bw - 3f, bh - 3f))
        val px = IntArray(bw * bh)
        bmp.getPixels(px, 0, bw, 0, 0, bw, bh)
        bmp.recycle()
        return BooleanArray(px.size) { (px[it] ushr 24) > 110 }
    }
}
