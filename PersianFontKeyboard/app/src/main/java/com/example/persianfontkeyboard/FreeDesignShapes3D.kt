package com.example.persianfontkeyboard

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * نسخهٔ سه‌بعدیِ همهٔ ۳۰ شکل و خطِ طراحی آزاد ([FreeDesignShapePaths.menu]).
 *
 * هر شکل همان مسیر شکل تخت را دارد؛ فقط به‌جای خط ساده، حجم می‌گیرد:
 *  ▪ شکل‌های بسته (مربع، دایره، مثلث، ستاره، قلب، ...) → جسم اکسترودشده: رویهٔ جلویی با گرادیان و براقیت،
 *    و دیوارهٔ کناری که تکه‌تکه (هر ضلع یک چهارضلعی) بر اساس جهتش نسبت به نور سایه می‌خورد.
 *    شکل‌های سوراخ‌دار (حلقه) و مقعر (هلال، ستاره، ضربدر) هم درست رسم می‌شوند.
 *  ▪ شکل‌های باز (خط، پیکان، موج، سهمی، مارپیچ، بی‌نهایت، محورها، ...) → لولهٔ براق با سایه و هایلایت.
 *
 * رنگ، ضخامت، شفافیت و جای شکل همان مقدارهای [FreeDesignShape] هستند؛ پس انتخاب رنگ قلم، لایه‌ها،
 * جابه‌جایی، اتصال و ذخیرهٔ پروژه مثل شکل تخت کار می‌کنند. رسم کاملاً قطعی است (بدون Random و بدون ساعت).
 */
object FreeDesignShapes3D {

    /** شکل‌هایی که مسیرشان بسته نیست و به‌صورت لوله رسم می‌شوند. */
    private val OPEN_TYPES = setOf(
        FreeDesignShapeType.LINE,
        FreeDesignShapeType.ARROW,
        FreeDesignShapeType.DOUBLE_ARROW,
        FreeDesignShapeType.QUARTER_ARC,
        FreeDesignShapeType.SINE_WAVE,
        FreeDesignShapeType.PARABOLA,
        FreeDesignShapeType.SPIRAL,
        FreeDesignShapeType.INFINITY,
        FreeDesignShapeType.AXES
    )

    fun isOpen(type: FreeDesignShapeType): Boolean = type in OPEN_TYPES

    /** جهت نور (واحد، به‌سمت منبع نور: بالا-چپ). */
    private const val LX = -0.55f
    private const val LY = -0.83f

    /** جهت اکستروژن روی صفحه (عمق به‌سمت پایین-راست). */
    private const val VX = 0.62f
    private const val VY = 0.78f

    // ---------------------------------------------------------------- رنگ

    private fun mix(a: Int, b: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        return Color.rgb(
            (Color.red(a) + (Color.red(b) - Color.red(a)) * k).toInt(),
            (Color.green(a) + (Color.green(b) - Color.green(a)) * k).toInt(),
            (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * k).toInt()
        )
    }

    private fun dark(c: Int, f: Float): Int = mix(c, Color.BLACK, 1f - f)
    private fun light(c: Int, f: Float): Int = mix(c, Color.WHITE, f)

    // ---------------------------------------------------------------- مسیر شکل

    /** مسیر کامل شکل در مختصات بوم؛ شکل‌هایی که بوم خودش می‌کشد (خط، مستطیل، بیضی، پیکان) را هم می‌سازد. */
    private fun pathOf(s: FreeDesignShape, l: Float, t: Float, r: Float, b: Float): Path = when (s.type) {
        FreeDesignShapeType.LINE -> Path().apply { moveTo(s.x1, s.y1); lineTo(s.x2, s.y2) }
        FreeDesignShapeType.RECTANGLE -> Path().apply { addRect(l, t, r, b, Path.Direction.CW) }
        FreeDesignShapeType.OVAL -> Path().apply { addOval(RectF(l, t, r, b), Path.Direction.CW) }
        FreeDesignShapeType.ARROW -> Path().apply {
            moveTo(s.x1, s.y1); lineTo(s.x2, s.y2)
            val a = atan2((s.y2 - s.y1).toDouble(), (s.x2 - s.x1).toDouble())
            val len = max(10f, s.strokeWidth * 3f)
            val a1 = a + PI * .82
            val a2 = a - PI * .82
            moveTo(s.x2, s.y2); lineTo(s.x2 + (len * cos(a1)).toFloat(), s.y2 + (len * sin(a1)).toFloat())
            moveTo(s.x2, s.y2); lineTo(s.x2 + (len * cos(a2)).toFloat(), s.y2 + (len * sin(a2)).toFloat())
        }
        else -> FreeDesignShapePaths.path(s.type, l, t, r, b) ?: Path()
    }

    // ---------------------------------------------------------------- رسم اصلی

    /** شکل [s] را به‌صورت سه‌بعدی روی [canvas] می‌کشد (شفافیت کل شکل = s.alpha). */
    fun draw(canvas: Canvas, s: FreeDesignShape) {
        val l = min(s.x1, s.x2)
        val r = max(s.x1, s.x2)
        val t = min(s.y1, s.y2)
        val b = max(s.y1, s.y2)
        val path = pathOf(s, l, t, r, b)
        if (path.isEmpty) return

        val sw = s.strokeWidth.coerceAtLeast(2f)
        val minSide = min(r - l, b - t)
        val open = isOpen(s.type)
        if (!open && minSide < 1.5f) return

        val depth = if (open) 0f else
            max(sw * 1.6f, minSide * 0.16f).coerceAtMost(max(minSide * 0.4f, 8f)).coerceAtLeast(6f)
        val pad = sw * 2f + depth + 4f
        val layer = canvas.saveLayerAlpha(
            l - pad, t - pad, r + pad, b + pad, s.alpha.coerceIn(0, 255)
        )
        try {
            if (open) drawTube(canvas, path, s.color, sw)
            else drawSolid(canvas, path, s.color, l, t, r, b, depth, sw)
        } finally {
            canvas.restoreToCount(layer)
        }
    }

    // ---------------------------------------------------------------- لولهٔ براق (شکل‌های باز)

    private fun drawTube(canvas: Canvas, path: Path, base: Int, sw: Float) {
        val w = max(sw, 3f) * 1.3f
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        // سایهٔ روی زمین
        p.strokeWidth = w
        p.color = Color.argb(70, 0, 0, 0)
        canvas.save()
        canvas.translate(VX * w * 0.55f, VY * w * 0.65f)
        canvas.drawPath(path, p)
        canvas.restore()

        // لایه‌های استوانه: از لبهٔ تیره به هستهٔ روشن؛ هسته به‌سمت نور جابه‌جا می‌شود
        val steps = 7
        for (k in 0 until steps) {
            val u = k / (steps - 1).toFloat()
            p.strokeWidth = w * (1f - 0.8f * u)
            p.color = if (u < 0.5f) mix(dark(base, 0.45f), base, u / 0.5f)
            else mix(base, Color.WHITE, (u - 0.5f) / 0.5f * 0.62f)
            canvas.save()
            canvas.translate(LX * u * w * 0.2f, LY * u * w * 0.2f)
            canvas.drawPath(path, p)
            canvas.restore()
        }
    }

    // ---------------------------------------------------------------- جسم اکسترودشده (شکل‌های بسته)

    /** یک دور مسیر که به نقطه‌های پشت‌سرهم شکسته شده. */
    private class Contour(val xs: FloatArray, val ys: FloatArray, val area2: Float)

    private fun flatten(path: Path): List<Contour> {
        val out = ArrayList<Contour>()
        val pm = PathMeasure(path, false)
        val pos = FloatArray(2)
        do {
            val len = pm.length
            if (len < 1f) continue
            val n = ceil(len / max(2.5f, len / 220f)).toInt().coerceIn(4, 400)
            val xs = FloatArray(n)
            val ys = FloatArray(n)
            for (i in 0 until n) {
                pm.getPosTan(len * i / n, pos, null)
                xs[i] = pos[0]
                ys[i] = pos[1]
            }
            var a2 = 0f
            for (i in 0 until n) {
                val j = (i + 1) % n
                a2 += xs[i] * ys[j] - xs[j] * ys[i]
            }
            out.add(Contour(xs, ys, a2))
        } while (pm.nextContour())
        return out
    }

    private class Wall(val key: Float, val quad: FloatArray, val color: Int)

    private fun drawSolid(
        canvas: Canvas, path: Path, base: Int,
        l: Float, t: Float, r: Float, b: Float, depth: Float, sw: Float
    ) {
        val vx = VX * depth
        val vy = VY * depth
        val contours = flatten(path)
        val w = r - l
        val h = b - t

        // ---- سایهٔ روی زمین
        val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            this.color = Color.argb(60, 0, 0, 0)
        }
        canvas.save()
        canvas.translate(vx * 1.25f, vy * 1.25f)
        canvas.drawPath(path, shadow)
        canvas.restore()

        // ---- دیوارهٔ کناری
        val ref = contours.maxByOrNull { abs(it.area2) }
        val refSign = if (ref == null || ref.area2 >= 0f) 1f else -1f
        val walls = ArrayList<Wall>()
        for (c in contours) {
            val n = c.xs.size
            val isHole = (if (c.area2 >= 0f) 1f else -1f) != refSign
            val own = if (c.area2 >= 0f) 1f else -1f
            // برای دورِ بیرونی: نرمال بیرونیِ جسم؛ برای سوراخ: به‌سمت داخل سوراخ
            val flip = if (isHole) -1f else 1f
            for (i in 0 until n) {
                val j = (i + 1) % n
                val ex = c.xs[j] - c.xs[i]
                val ey = c.ys[j] - c.ys[i]
                val len = hypot(ex, ey)
                if (len < 1e-3f) continue
                val nx = own * flip * (ey / len)
                val ny = own * flip * (-ex / len)
                // فقط دیوارهایی که رو به بیننده‌اند (نرمالشان هم‌سو با جهت عمق است)
                if (nx * VX + ny * VY <= 0.02f) continue
                val lit = (0.5f + 0.5f * (nx * LX + ny * LY)).coerceIn(0f, 1f)
                val f = 0.36f + 0.5f * lit
                val mx = (c.xs[i] + c.xs[j]) * 0.5f
                val my = (c.ys[i] + c.ys[j]) * 0.5f
                walls.add(
                    Wall(
                        mx * VX + my * VY,
                        floatArrayOf(
                            c.xs[i], c.ys[i], c.xs[j], c.ys[j],
                            c.xs[j] + vx, c.ys[j] + vy, c.xs[i] + vx, c.ys[i] + vy
                        ),
                        dark(base, f)
                    )
                )
            }
        }
        // عقب‌ترین دیوارها اول (دور از بیننده = کوچک‌ترین تصویر روی جهت عمق)
        walls.sortBy { it.key }
        val wp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL_AND_STROKE
            strokeWidth = 1f
            strokeJoin = Paint.Join.ROUND
        }
        val q = Path()
        for (wl in walls) {
            wp.color = wl.color
            q.rewind()
            q.moveTo(wl.quad[0], wl.quad[1])
            q.lineTo(wl.quad[2], wl.quad[3])
            q.lineTo(wl.quad[4], wl.quad[5])
            q.lineTo(wl.quad[6], wl.quad[7])
            q.close()
            canvas.drawPath(q, wp)
        }

        // ---- رویهٔ جلویی: گرادیان از روشنِ بالا-چپ تا تیره‌ترِ پایین-راست
        val face = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = LinearGradient(
                l, t, r, b,
                intArrayOf(light(base, 0.22f), base, dark(base, 0.8f)),
                floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
            )
        }
        canvas.drawPath(path, face)

        // ---- لبهٔ پخ (هایلایت درونی) و برق نور؛ فقط داخل رویه
        val bevel = max(sw * 0.45f, min(w, h) * 0.05f).coerceIn(1.5f, 12f)
        canvas.save()
        canvas.clipPath(path)
        val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeJoin = Paint.Join.ROUND
            strokeWidth = bevel * 2f
            this.color = Color.argb(80, 255, 255, 255)
        }
        canvas.drawPath(path, rim)
        // سایهٔ لبهٔ پایین-راست: همان مسیر کمی جابه‌جا شده، فقط خارج از خودش دیده می‌شود
        val rimDark = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeJoin = Paint.Join.ROUND
            strokeWidth = bevel * 1.2f
            this.color = Color.argb(70, 0, 0, 0)
        }
        canvas.save()
        canvas.translate(-VX * bevel * 0.9f, -VY * bevel * 0.9f)
        canvas.drawPath(path, rimDark)
        canvas.restore()
        val gloss = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = RadialGradient(
                l + w * 0.3f, t + h * 0.27f, max(max(w, h) * 0.6f, 4f),
                intArrayOf(Color.argb(110, 255, 255, 255), Color.argb(0, 255, 255, 255)),
                floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(l - 2f, t - 2f, r + 2f, b + 2f, gloss)
        canvas.restore()

        // ---- خط دور رویه برای تیزی لبه
        val edgeDark = dark(base, 0.5f)
        val edgeColor = Color.argb(200, Color.red(edgeDark), Color.green(edgeDark), Color.blue(edgeDark))
        val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeJoin = Paint.Join.ROUND
            strokeWidth = 1.2f
            this.color = edgeColor
        }
        canvas.drawPath(path, edge)
    }
}
