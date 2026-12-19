package com.example.persianfontkeyboard.glyphrender

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PathMeasure
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.util.LruCache
import com.example.persianfontkeyboard.AppLang
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** سبک‌های انیمیشن «رندر خودکار». در همهٔ سبک‌ها فریم آخر دقیقاً همان واژهٔ کامل است. */
enum class AnimStyle(val id: String) {
    /** ظاهر شدن حرف‌به‌حرف (سبک اصلی). */
    LETTERS("letters"),
    /** ردگیری دورِ حرف‌ها و سپس پر شدن. */
    TRACE("trace"),
    /** موج: حرف‌ها با موجی که آرام می‌خوابد ظاهر می‌شوند. */
    WAVE("wave"),
    /** تایپ‌رایتر: حرف‌ها به ترتیب نوشتن، با مکان‌نما. */
    TYPEWRITER("typewriter"),
    /** محو شدن پرده‌ای در جهت نوشتن (راست به چپ برای خط‌های راست‌به‌چپ). */
    WIPE("wipe"),
    /** پرش: حرف‌ها از بالا می‌افتند و با جهش آرام می‌نشینند. */
    BOUNCE("bounce"),
    /** درخشش: نوار نوری رنگی از روی واژه رد می‌شود. */
    GLOW("glow"),
    /** قلم: دور حرف با ضخامتِ متغیر (مثل فشار قلم) کشیده و بعد پر می‌شود. */
    PEN("pen");

    companion object {
        fun byId(id: String?): AnimStyle = values().firstOrNull { it.id == id } ?: LETTERS
    }
}

/** اندازهٔ بومِ خروجی رندر خودکار؛ [AUTO] یعنی اندازه از روی واژه حساب می‌شود. */
enum class CanvasSize(val id: String, val w: Int, val h: Int) {
    AUTO("auto", 0, 0),
    STORY("story", 1080, 1920),
    SQUARE("square", 1080, 1080),
    PORTRAIT("portrait", 1080, 1350),
    WIDE("wide", 1920, 1080),
    STICKER("sticker", 512, 512);

    val isFixed: Boolean get() = w > 0 && h > 0

    companion object {
        fun byId(id: String?): CanvasSize = values().firstOrNull { it.id == id } ?: AUTO
    }
}

object GlyphAnimStyles {

    private const val PREFS = "glyph_anim_style"

    fun load(ctx: Context): AnimStyle =
        AnimStyle.byId(ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("style", null))

    fun save(ctx: Context, s: AnimStyle) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("style", s.id).apply()
    }

    fun loadCanvas(ctx: Context): CanvasSize =
        CanvasSize.byId(ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("canvas", null))

    fun saveCanvas(ctx: Context, c: CanvasSize) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("canvas", c.id).apply()
    }

    fun canvasTitle(c: CanvasSize): String = when (c) {
        CanvasSize.AUTO -> AppLang.t("خودکار (مطابق واژه)", "Auto (fit the word)")
        CanvasSize.STORY -> AppLang.t("استوری ۹:۱۶ (۱۰۸۰×۱۹۲۰)", "Story 9:16 (1080×1920)")
        CanvasSize.SQUARE -> AppLang.t("مربع ۱:۱ (۱۰۸۰×۱۰۸۰)", "Square 1:1 (1080×1080)")
        CanvasSize.PORTRAIT -> AppLang.t("پست عمودی ۴:۵ (۱۰۸۰×۱۳۵۰)", "Portrait 4:5 (1080×1350)")
        CanvasSize.WIDE -> AppLang.t("افقی ۱۶:۹ (۱۹۲۰×۱۰۸۰)", "Wide 16:9 (1920×1080)")
        CanvasSize.STICKER -> AppLang.t("استیکر ۵۱۲×۵۱۲", "Sticker 512×512")
    }

    fun title(s: AnimStyle): String = when (s) {
        AnimStyle.LETTERS -> AppLang.t("ظاهر شدن حرف‌به‌حرف", "Letter by letter")
        AnimStyle.TRACE -> AppLang.t("ردگیری دور حرف و پر شدن", "Trace the outline, then fill")
        AnimStyle.WAVE -> AppLang.t("موج", "Wave")
        AnimStyle.TYPEWRITER -> AppLang.t("تایپ‌رایتر", "Typewriter")
        AnimStyle.WIPE -> AppLang.t("محو شدن پرده‌ای در جهت نوشتن", "Wipe in the writing direction")
        AnimStyle.BOUNCE -> AppLang.t("پرش و نشستن", "Drop and bounce")
        AnimStyle.GLOW -> AppLang.t("درخشش رنگی", "Colour glow sweep")
        AnimStyle.PEN -> AppLang.t("قلم با ضخامت متغیر", "Pen with variable width")
    }

    /** مدت طبیعیِ هر سبک برای واژه‌ای با [glyphCount] حرف. */
    fun naturalMs(style: AnimStyle, glyphCount: Int): Long {
        val n = glyphCount.coerceAtLeast(1)
        return when (style) {
            AnimStyle.LETTERS -> 900L + 450L * n
            AnimStyle.TRACE -> 1400L + 520L * n
            AnimStyle.WAVE -> 1000L + 420L * n
            AnimStyle.TYPEWRITER -> 700L + 260L * n
            AnimStyle.WIPE -> 1400L + 120L * n
            AnimStyle.BOUNCE -> 1000L + 380L * n
            AnimStyle.GLOW -> 2200L + 100L * n
            AnimStyle.PEN -> 1500L + 560L * n
        }.coerceIn(1500L, 7000L)
    }

    // ------------------------------------------------------------------ ریاضی خالص (قابل آزمون)

    fun ease(x: Float): Float { val c = x.coerceIn(0f, 1f); return 1f - (1f - c) * (1f - c) * (1f - c) }

    /** حرف شمارهٔ [k] از [n] حرف: آغاز نمایش در حالت «حرف‌به‌حرف». */
    fun letterAppear(p: Float, k: Int, n: Int): Float = ease((p - k.toFloat() / max(1, n) * 0.6f) / 0.4f)

    /** تعداد حرف‌های نمایان‌شده در تایپ‌رایتر؛ در ۸۵٪ پایانی همه نمایان‌اند. */
    fun typewriterShown(p: Float, n: Int): Int =
        floor((p / 0.85f).coerceIn(0f, 1f) * n + 1e-4f).toInt().coerceIn(0, n)

    /** بخشی (۰..۱) از دور حرف شمارهٔ [k] که تا این لحظه ردگیری شده است. */
    fun traceFraction(p: Float, k: Int, n: Int): Float =
        ((p - k.toFloat() / max(1, n) * 0.2f) / 0.55f).coerceIn(0f, 1f)

    /** میزان پر شدن (۰..۱) پس از ردگیری. */
    fun traceFill(p: Float): Float = ((p - 0.55f) / 0.3f).coerceIn(0f, 1f)

    /** جابه‌جایی عمودی موج برای حرف [k]؛ با پایان انیمیشن به صفر می‌رسد. */
    fun waveOffset(p: Float, k: Int, n: Int, amp: Float): Float {
        val q = p.coerceIn(0f, 1f)
        return (sin(2.0 * PI * (k.toDouble() / max(1, n) + (1f - q) * 2.0)) * amp * (1f - q)).toFloat()
    }

    fun waveAlpha(p: Float, k: Int, n: Int): Float = ease((p - k.toFloat() / max(1, n) * 0.5f) / 0.5f)

    /** مرز پیشرویِ پرده (مختصات x). برای [rtl] از راست به چپ و وگرنه چپ به راست. */
    fun wipeFront(p: Float, left: Float, right: Float, rtl: Boolean, edge: Float): Float {
        val reveal = ease(p / 0.9f)
        val dist = (right - left + edge) * reveal
        return if (rtl) right - dist else left + dist
    }

    /** پرشِ پایان‌یافته با جهش: در ۱ دقیقاً ۱ می‌شود. */
    fun bounceEase(x0: Float): Float {
        var x = x0.coerceIn(0f, 1f)
        val n1 = 7.5625f
        val d1 = 2.75f
        return when {
            x < 1f / d1 -> n1 * x * x
            x < 2f / d1 -> { x -= 1.5f / d1; n1 * x * x + 0.75f }
            x < 2.5f / d1 -> { x -= 2.25f / d1; n1 * x * x + 0.9375f }
            else -> { x -= 2.625f / d1; n1 * x * x + 0.984375f }
        }
    }

    /** پیشرفتِ افتادنِ حرف [k] در سبک پرش (۰..۱). */
    fun bounceProgress(p: Float, k: Int, n: Int): Float = ((p - k.toFloat() / max(1, n) * 0.5f) / 0.5f).coerceIn(0f, 1f)

    /** قدرت درخشش (۰..۱): فقط میان ۳۰٪ تا ۹۰٪ انیمیشن؛ آغاز و پایان صفر. */
    fun glowStrength(p: Float): Float =
        if (p <= 0.3f || p >= 0.9f) 0f else sin(PI * (p - 0.3f) / 0.6f).toFloat()

    /** مرکز نوار نور (مختصات x) در جهت نوشتن. */
    fun glowCenter(p: Float, left: Float, right: Float, rtl: Boolean, half: Float): Float {
        val s = ((p - 0.3f) / 0.6f).coerceIn(0f, 1f)
        val a = left - half
        val b = right + half
        return if (rtl) b + (a - b) * s else a + (b - a) * s
    }

    /** ضریب ضخامت قلم در لحظهٔ [u] (۰..۱) از ردگیری. */
    fun penPressure(u: Float): Float = 0.5f + 1.5f * sin(PI * u.coerceIn(0f, 1f)).toFloat()

    // ------------------------------------------------------------------ رسم

    private val lenCache by lazy { LruCache<RenderedGlyph, Float>(512) }

    private fun maxContour(g: RenderedGlyph): Float {
        lenCache.get(g)?.let { return it }
        val pm = PathMeasure(g.path, false)
        var m = 1f
        do { m = max(m, pm.length) } while (pm.nextContour())
        lenCache.put(g, m)
        return m
    }

    /** رسم واژه در پیشرفت [p] (۰..۱) با سبک [style] داخل [box]. */
    fun draw(canvas: Canvas, w: RenderedWord, box: RectF, ink: Int, p: Float, style: AnimStyle) {
        if (w.isEmpty) return
        val b = w.wholeBounds
        val s = min(box.width() / b.width(), box.height() / b.height())
        val dx = box.left + (box.width() - b.width() * s) / 2f - b.left * s
        val dy = box.top + (box.height() - b.height() * s) / 2f - b.top * s
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.FILL; color = ink }
        canvas.save()
        canvas.translate(dx, dy)
        canvas.scale(s, s)
        when (style) {
            AnimStyle.LETTERS -> letters(canvas, w, paint, p)
            AnimStyle.TRACE -> trace(canvas, w, paint, ink, p, false)
            AnimStyle.PEN -> trace(canvas, w, paint, ink, p, true)
            AnimStyle.BOUNCE -> bounce(canvas, w, paint, p)
            AnimStyle.GLOW -> glow(canvas, w, ink, p)
            AnimStyle.WAVE -> wave(canvas, w, paint, p)
            AnimStyle.TYPEWRITER -> typewriter(canvas, w, paint, p)
            AnimStyle.WIPE -> wipe(canvas, w, ink, p)
        }
        canvas.restore()
    }

    private fun letters(canvas: Canvas, w: RenderedWord, paint: Paint, p: Float) {
        val b = w.wholeBounds
        val order = GlyphRenderEngine.visualOrder(w)
        val n = max(1, order.size)
        for ((k, g) in order.withIndex()) {
            val u = letterAppear(p, k, n)
            if (u <= 0f) continue
            paint.alpha = (255 * u).toInt().coerceIn(0, 255)
            val gb = g.bounds
            canvas.save()
            val pop = 0.82f + 0.18f * u
            canvas.translate(gb.centerX(), gb.centerY() + (1f - u) * b.height() * 0.18f)
            canvas.scale(pop, pop)
            canvas.translate(-gb.centerX(), -gb.centerY())
            g.draw(canvas, paint)
            canvas.restore()
        }
    }

    private fun trace(canvas: Canvas, w: RenderedWord, fillPaint: Paint, ink: Int, p: Float, pen: Boolean) {
        val b = w.wholeBounds
        val order = GlyphRenderEngine.visualOrder(w)
        val n = max(1, order.size)
        val fill = traceFill(p)
        val baseStroke = (b.height() * 0.03f).coerceAtLeast(1.5f)
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = ink
            strokeWidth = baseStroke
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
            alpha = (255 * (1f - fill)).toInt().coerceIn(0, 255)
        }
        for ((k, g) in order.withIndex()) {
            if (fill > 0f) {
                fillPaint.alpha = (255 * fill).toInt().coerceIn(0, 255)
                g.draw(canvas, fillPaint)
            }
            if (fill < 1f) {
                val u = traceFraction(p, k, n)
                if (u <= 0f) continue
                if (pen) stroke.strokeWidth = baseStroke * penPressure(u)
                if (u < 1f) {
                    val len = maxContour(g)
                    stroke.pathEffect = DashPathEffect(floatArrayOf(len, len), len * (1f - u))
                } else {
                    stroke.pathEffect = null
                }
                g.draw(canvas, stroke)
            }
        }
    }

    private fun bounce(canvas: Canvas, w: RenderedWord, paint: Paint, p: Float) {
        val b = w.wholeBounds
        val order = GlyphRenderEngine.visualOrder(w)
        val n = max(1, order.size)
        for ((k, g) in order.withIndex()) {
            val u = bounceProgress(p, k, n)
            if (u <= 0f) continue
            paint.alpha = 255
            canvas.save()
            canvas.translate(0f, -(1f - bounceEase(u)) * b.height() * 1.1f)
            g.draw(canvas, paint)
            canvas.restore()
        }
    }

    private fun glow(canvas: Canvas, w: RenderedWord, ink: Int, p: Float) {
        val b = w.wholeBounds
        val pad = b.height() * 0.1f
        val layer = RectF(b.left - pad, b.top - pad, b.right + pad, b.bottom + pad)
        val saved = canvas.saveLayer(layer, null)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL; color = ink
            alpha = (255 * ease(p / 0.3f)).toInt().coerceIn(0, 255)
        }
        canvas.drawPath(w.whole, fill)
        val st = glowStrength(p)
        if (st > 0f) {
            val half = max(b.width() * 0.22f, 1f)
            val cx = glowCenter(p, b.left, b.right, w.rtl, half)
            val a = (255 * st).toInt().coerceIn(0, 255)
            val band = Paint().apply {
                shader = LinearGradient(
                    cx - half, 0f, cx + half, 0f,
                    intArrayOf(Color.argb(0, 255, 196, 64), Color.argb(a, 255, 196, 64), Color.argb(0, 255, 196, 64)),
                    floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
                )
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
            }
            canvas.drawRect(layer, band)
        }
        canvas.restoreToCount(saved)
    }

    private fun wave(canvas: Canvas, w: RenderedWord, paint: Paint, p: Float) {
        val b = w.wholeBounds
        val order = GlyphRenderEngine.visualOrder(w)
        val n = max(1, order.size)
        val amp = b.height() * 0.22f
        for ((k, g) in order.withIndex()) {
            val a = waveAlpha(p, k, n)
            if (a <= 0f) continue
            paint.alpha = (255 * a).toInt().coerceIn(0, 255)
            canvas.save()
            canvas.translate(0f, waveOffset(p, k, n, amp))
            g.draw(canvas, paint)
            canvas.restore()
        }
    }

    private fun typewriter(canvas: Canvas, w: RenderedWord, paint: Paint, p: Float) {
        val b = w.wholeBounds
        val logical = w.glyphs.sortedBy { it.index }
        val shown = typewriterShown(p, logical.size)
        for (i in 0 until shown) logical[i].draw(canvas, paint)
        if (p < 0.97f && ((p * 20f).toInt() % 2 == 0)) {
            // مکان‌نما در لبهٔ جلویی حرف‌های نمایان‌شده (جهت نوشتن)
            val edge = when {
                shown == 0 -> if (w.rtl) b.right else b.left
                w.rtl -> (0 until shown).minOf { logical[it].bounds.left }
                else -> (0 until shown).maxOf { logical[it].bounds.right }
            }
            val cw = (b.height() * 0.035f).coerceAtLeast(1.5f)
            val cx = if (w.rtl) edge - cw else edge
            val cursor = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = paint.color; alpha = 230 }
            canvas.drawRect(cx, b.top, cx + cw, b.bottom, cursor)
        }
    }

    private fun wipe(canvas: Canvas, w: RenderedWord, ink: Int, p: Float) {
        val b = w.wholeBounds
        val edge = max(b.width() * 0.18f, 1f)
        val front = wipeFront(p, b.left, b.right, w.rtl, edge)
        val pad = b.height() * 0.1f
        val layer = RectF(b.left - edge, b.top - pad, b.right + edge, b.bottom + pad)
        val saved = canvas.saveLayer(layer, null)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = ink }
        canvas.drawPath(w.whole, fill)
        val x1 = if (w.rtl) front + edge else front - edge
        val mask = Paint().apply {
            shader = LinearGradient(front, 0f, x1, 0f, Color.argb(0, 0, 0, 0), Color.argb(255, 0, 0, 0), Shader.TileMode.CLAMP)
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }
        canvas.drawRect(layer, mask)
        canvas.restoreToCount(saved)
    }
}
