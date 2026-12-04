package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.util.LruCache
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.random.Random

/**
 * رندرِ مشترکِ «متن با قلم»؛ هم طراحی آزاد و هم ویرایشگر اصلی از همین‌جا می‌کشند،
 * پس ظاهر و رفتار هر دو یکی است. قلم همیشه از کاتالوگ زندهٔ [FreeDesignPens] خوانده می‌شود؛
 * اگر قلمی اضافه، تغییر یا حذف شود، رسم بعدی خودکار آن را اعمال می‌کند (قلم حذف‌شده → قلم پیش‌فرض).
 * متریال و سه‌بعدی‌سازی هم مثل ضربه‌های طراحی آزاد اعمال می‌شوند.
 */
object BrushTextRenderer {

    /** ساعتِ ثابت برای خروجی ایستا (تصویر نهایی) از قلم‌های متحرک. */
    const val STATIC_CLOCK_MS = 900L

    fun penFor(id: String): DesignPen {
        val p = FreeDesignPens.byId(id)
        return if (p.kind == PenKind.ERASER) FreeDesignPens.default else p
    }

    fun isAnimatedPen(id: String): Boolean = penFor(id).id.startsWith("anim_")

    /** ضخامت قلم برای این هندسه: روی خط مرکزی هم‌اندازهٔ خط حروف، روی دورِ حروف باریک‌تر. */
    fun sizeFor(geo: BrushGeometry, spec: BrushTextSpec): Float {
        val base = if (spec.mode == BrushTextSpec.MODE_OUTLINE) geo.strokeW * 0.4f else geo.strokeW
        return (base * spec.widthMul).coerceIn(2.5f, 140f)
    }

    private fun hasExtras(spec: BrushTextSpec, ctx: Context?): Boolean =
        spec.relief != null || (spec.material != null && ctx != null)

    /**
     * مستقیم (بدون کش) می‌کشد. مبدأ بوم باید مرکز چیدمان متن باشد.
     * [clockMs] ساعت قلم‌های متحرک؛ [seedBase] دانهٔ پایدار هر متن؛
     * [reveal] کسری از ضربه‌ها که دیده شوند (افکت تایپ‌رایتر)؛ [ctx] برای خواندن متریال.
     */
    fun draw(
        canvas: Canvas, geo: BrushGeometry, spec: BrushTextSpec,
        style: PenColorStyle, alpha: Int, clockMs: Long, seedBase: Int,
        reveal: Float = 1f, ctx: Context? = null
    ) {
        val pen = penFor(spec.penId)
        val animated = pen.id.startsWith("anim_")
        val size = sizeFor(geo, spec)
        val a = alpha.coerceIn(0, 255)
        val count = if (reveal >= 1f) geo.strokes.size
        else ceil((geo.strokes.size * reveal.coerceAtLeast(0f)).toDouble()).toInt().coerceIn(0, geo.strokes.size)

        val extras = hasExtras(spec, ctx)

        // چرخش سه‌بعدیِ کل متن (فقط قلم‌های سه‌بعدی): همهٔ حروف مثل یک جسم صلب دور مرکز متن می‌چرخند
        val rot: FloatArray? = if (FreeDesign3DRotate.is3D(pen)) spec.rotArray() else null
        // چرخیدن، متن را از جعبهٔ اولیه بیرون می‌برد؛ حاشیهٔ بوم موقتِ متریال/برجستگی به همان اندازه بزرگ می‌شود
        val rotExtra = if (rot != null) hypot(geo.maxX - geo.minX, geo.maxY - geo.minY) / 2f else 0f

        // متریال/برجستگی به مختصات مثبتِ داخل بوم نیاز دارند؛ نقطه‌ها جابه‌جا و بوم برعکس جابه‌جا می‌شود
        val margin = size * 8f + 48f + rotExtra
        val sx = margin - geo.minX
        val sy = margin - geo.minY
        val cw = ceil((geo.maxX - geo.minX + 2 * margin).toDouble()).toInt().coerceAtLeast(2)
        val ch = ceil((geo.maxY - geo.minY + 2 * margin).toDouble()).toInt().coerceAtLeast(2)
        val src = if (extras) geo.shifted(sx, sy) else geo.strokes
        if (extras) { canvas.save(); canvas.translate(-sx, -sy) }

        val prevRot = Mini3D.userRot.get()
        val prevOv = Mini3D.rotCenterOverride.get()
        if (rot != null) {
            val ox = (geo.minX + geo.maxX) / 2f + if (extras) sx else 0f
            val oy = (geo.minY + geo.maxY) / 2f + if (extras) sy else 0f
            Mini3D.userRot.set(rot)
            Mini3D.rotCenterOverride.set(floatArrayOf(ox, oy))
        }
        try {
            for (i in 0 until count) {
                val pts = src[i]
                if (pts.isEmpty()) continue
                val seed = seedBase + i * 7919
                val drawSeed = if (animated) seed xor (clockMs / FreeDesignPens.animSeedStep(pen)).toInt() else seed

                val paintBase: (Canvas) -> Unit = { c ->
                    var done = false
                    val mat = spec.material
                    if (mat != null && ctx != null) {
                        done = FreeDesignMaterials.drawWithMaterial(
                            ctx, c, cw, ch, pts, size, mat, if (animated) clockMs else -1L, style
                        ) { cc, st -> drawPlain(cc, pts, pen, st, size, a, drawSeed, animated, clockMs) }
                    }
                    if (!done) drawPlain(c, pts, pen, style, size, a, drawSeed, animated, clockMs)
                }

                val rel = spec.relief
                if (rel != null) {
                    val key: Any? = if (animated) null else listOf(
                        System.identityHashCode(geo), i, pen.id, size, a, style, spec.material, cw, ch,
                        System.identityHashCode(FreeDesignPens.all), spec.rot3d
                    )
                    val ok = try {
                        FreeDesignRelief.draw(canvas, cw, ch, pts, size, rel, null, animated, key, paintBase)
                    } catch (_: Throwable) { false }
                    if (ok) continue
                }
                paintBase(canvas)
            }
        } finally {
            if (rot != null) {
                Mini3D.userRot.set(prevRot)
                Mini3D.rotCenterOverride.set(prevOv)
            }
            if (extras) canvas.restore()
        }
    }

    private fun drawPlain(
        c: Canvas, pts: List<StrokePoint>, pen: DesignPen, st: PenColorStyle,
        size: Float, a: Int, drawSeed: Int, animated: Boolean, clockMs: Long
    ) {
        FreeDesignPens.animClockMs = if (animated) clockMs else -1L
        try {
            FreeDesignPens.drawStyled(c, pts, pen, st, size, a, Random(drawSeed))
        } catch (_: Throwable) {
            // یک قلمِ خراب نباید کل صفحه را بیندازد
        } finally {
            FreeDesignPens.animClockMs = -1L
        }
    }

    // ------------------------------------------------------------ کش قلم‌های ثابت

    private val bmpCache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    /**
     * برای قلم‌های ثابت نتیجه یک بار در بیت‌مپ ساخته و کش می‌شود (کشیدن/زوم صفحه سنگین نشود).
     * برای قلم متحرک یا وقتی بیت‌مپ ممکن نیست، مستقیم می‌کشد.
     */
    fun drawCached(
        canvas: Canvas, geo: BrushGeometry, spec: BrushTextSpec,
        style: PenColorStyle, alpha: Int, seedBase: Int,
        ctx: Context? = null, quality: Float = 1.5f
    ) {
        val pen = penFor(spec.penId)
        // متنِ چرخانده‌شده: جای حروف از جعبهٔ اولیه بیرون می‌زند و کش بیت‌مپ آن را می‌بُرد؛ پس مستقیم کشیده می‌شود
        if (pen.id.startsWith("anim_") || geo.strokes.isEmpty() || spec.rot3d != null) {
            draw(canvas, geo, spec, style, alpha, STATIC_CLOCK_MS, seedBase, 1f, ctx)
            return
        }
        val size = sizeFor(geo, spec)
        val m = size * 3f + 16f + (if (spec.relief != null) size * 4f else 0f)
        val left = geo.minX - m
        val top = geo.minY - m
        val bw = geo.maxX - geo.minX + 2 * m
        val bh = geo.maxY - geo.minY + 2 * m
        var q = quality
        while (q > 0.3f && (bw * q > 3000f || bh * q > 3000f)) q *= 0.8f
        val pw = ceil((bw * q).toDouble()).toInt()
        val ph = ceil((bh * q).toDouble()).toInt()
        if (pw < 2 || ph < 2 || pw.toLong() * ph > 6_000_000L) {
            draw(canvas, geo, spec, style, alpha, STATIC_CLOCK_MS, seedBase, 1f, ctx)
            return
        }
        val key = "${System.identityHashCode(geo)}|${pen.id}|${System.identityHashCode(FreeDesignPens.all)}|" +
            "${style.hashCode()}|$alpha|${spec.hashCode()}|$seedBase|$pw"
        var bmp = bmpCache.get(key)
        if (bmp == null || bmp.isRecycled) {
            bmp = try { Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888) } catch (_: Throwable) { null }
            if (bmp == null) {
                draw(canvas, geo, spec, style, alpha, STATIC_CLOCK_MS, seedBase, 1f, ctx)
                return
            }
            val c = Canvas(bmp)
            c.scale(q, q)
            c.translate(-left, -top)
            draw(c, geo, spec, style, alpha, STATIC_CLOCK_MS, seedBase, 1f, ctx)
            bmpCache.put(key, bmp)
        }
        val dst = android.graphics.RectF(left, top, left + bw, top + bh)
        canvas.drawBitmap(bmp, null, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
    }
}
