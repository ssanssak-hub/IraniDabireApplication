package com.example.persianfontkeyboard

import android.content.Context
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
import kotlin.math.sqrt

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

    /**
     * شکل [s] را به‌صورت سه‌بعدی روی [canvas] می‌کشد (شفافیت کل شکل = s.alpha).
     *
     *  ▪ رنگ: اگر شکل با رنگ‌بندی چندرنگ (رنگین‌کمان/پالت) کشیده شده باشد، همان رنگ‌بندی روی رویه و دیواره می‌نشیند.
     *  ▪ چرخش: اگر [FreeDesignShape.rot3d] داشته باشد، جسم واقعاً در فضا می‌چرخد (با پرسپکتیو ملایم).
     *  ▪ متریال: اگر [FreeDesignShape.material] داشته باشد و [ctx] داده شود، بافت متریال روی جسم می‌نشیند
     *    و سایه‌روشنِ سه‌بعدیِ جسم روی آن ضرب می‌شود.
     */
    fun draw(canvas: Canvas, s: FreeDesignShape, ctx: Context? = null, cw: Int = 0, ch: Int = 0) {
        val mat = s.material
        if (mat != null && ctx != null && cw > 0 && ch > 0) {
            val l = min(s.x1, s.x2); val r = max(s.x1, s.x2)
            val t = min(s.y1, s.y2); val b = max(s.y1, s.y2)
            val w = r - l; val h = b - t
            val sw = s.strokeWidth.coerceAtLeast(2f)
            val depth = depthOf(s, w, h, sw)
            val cx = (l + r) / 2f; val cy = (t + b) / 2f
            val rad = hypot(w, h) / 2f + depth + sw * 2f
            val pts = listOf(StrokePoint(cx - rad, cy - rad, 0L), StrokePoint(cx + rad, cy + rad, 0L))
            val look = s.style ?: PenColorStyle.solid(s.color)
            val ok = FreeDesignMaterials.drawWithMaterial(ctx, canvas, cw, ch, pts, sw, mat, -1L, look) { c, st ->
                drawCore(c, s, st)
            }
            if (ok) return
        }
        drawCore(canvas, s, null)
    }

    private fun depthOf(s: FreeDesignShape, w: Float, h: Float, sw: Float): Float {
        if (isOpen(s.type)) return 0f
        val minSide = min(w, h)
        return max(sw * 1.6f, minSide * 0.16f).coerceAtMost(max(minSide * 0.4f, 8f)).coerceAtLeast(6f)
    }

    private fun isIdentity(m: FloatArray?): Boolean {
        if (m == null || m.size != 9) return true
        val id = FreeDesign3DRotate.identity()
        for (i in 0 until 9) if (abs(m[i] - id[i]) > 1e-3f) return false
        return true
    }

    /** رنگ‌بندی مؤثر: [override] (مثلاً رنگ خنثای متریال) وگرنه سبک خود شکل وگرنه رنگ ساده. */
    private fun lookOf(s: FreeDesignShape, override: PenColorStyle?): PenColorStyle =
        override ?: s.style ?: PenColorStyle.solid(s.color)

    /** نمونهٔ رنگ در جایگاه [t] (۰..۱) از رنگ‌بندی؛ برای رنگ ساده همیشه همان رنگ. */
    private fun colorAt(look: PenColorStyle, t: Float): Int {
        if (look.isSolid()) return look.color
        val c = look.gradientColors()
        if (c.size == 1) return c[0]
        val x = t.coerceIn(0f, 1f) * (c.size - 1)
        val i = x.toInt().coerceAtMost(c.size - 2)
        return mix(c[i], c[i + 1], x - i)
    }

    private fun drawCore(canvas: Canvas, s: FreeDesignShape, override: PenColorStyle?) {
        val l = min(s.x1, s.x2)
        val r = max(s.x1, s.x2)
        val t = min(s.y1, s.y2)
        val b = max(s.y1, s.y2)
        val path = pathOf(s, l, t, r, b)
        if (path.isEmpty) return

        val look = lookOf(s, override)
        val sw = s.strokeWidth.coerceAtLeast(2f)
        val minSide = min(r - l, b - t)
        val open = isOpen(s.type)
        if (!open && minSide < 1.5f) return

        val depth = depthOf(s, r - l, b - t, sw)
        val rot = s.rot3d?.takeIf { !isIdentity(it) }
        val alpha = s.alpha.coerceIn(0, 255)

        if (rot == null) {
            val pad = sw * 2f + depth + 4f
            val layer = canvas.saveLayerAlpha(l - pad, t - pad, r + pad, b + pad, alpha)
            try {
                if (open) drawTube(canvas, listOf(path), look, l, r, sw)
                else drawSolid(canvas, path, look, l, t, r, b, depth, sw)
            } finally {
                canvas.restoreToCount(layer)
            }
            return
        }

        // چرخیده: همهٔ نقطه‌ها دور مرکز شکل می‌چرخند
        val cx = (l + r) / 2f
        val cy = (t + b) / 2f
        val rad = (hypot(r - l, b - t) / 2f + depth + sw * 2f + 8f) * 1.6f
        val layer = canvas.saveLayerAlpha(cx - rad, cy - rad, cx + rad, cy + rad, alpha)
        try {
            val proj = Proj(cx, cy, if (open) 0f else depth / 2f, rot, 3.2f * (hypot(r - l, b - t) / 2f + depth) + 60f)
            if (open) drawTubeRotated(canvas, path, look, proj, l, r, sw)
            else drawSolidRotated(canvas, path, look, proj, l, t, r, b, depth, sw)
        } finally {
            canvas.restoreToCount(layer)
        }
    }

    // ---------------------------------------------------------------- لولهٔ براق (شکل‌های باز)

    private class Poly(val xs: FloatArray, val ys: FloatArray)

    /** مسیر باز را به نقطه‌های پشت‌سرهم می‌شکند (برخلاف [flatten]، نقطهٔ پایانی را هم نگه می‌دارد). */
    private fun flattenOpen(path: Path): List<Poly> {
        val out = ArrayList<Poly>()
        val pm = PathMeasure(path, false)
        val pos = FloatArray(2)
        do {
            val len = pm.length
            if (len < 1f) continue
            val n = ceil(len / max(2.5f, len / 220f)).toInt().coerceIn(3, 400)
            val xs = FloatArray(n + 1)
            val ys = FloatArray(n + 1)
            for (i in 0..n) {
                pm.getPosTan(len * i / n, pos, null)
                xs[i] = pos[0]; ys[i] = pos[1]
            }
            out.add(Poly(xs, ys))
        } while (pm.nextContour())
        return out
    }

    /** تکه‌های لوله: برای رنگ ساده یک تکه، برای رنگ‌بندی چندرنگ تکه‌های کوتاه با رنگ جایگاه خودشان. */
    private fun addSegs(
        px: FloatArray, py: FloatArray, ox: FloatArray,
        look: PenColorStyle, l: Float, r: Float, out: MutableList<Pair<Path, Int>>
    ) {
        val n = px.size
        if (n < 2) return
        val chunk = if (look.isSolid()) n else max(3, n / 36)
        var a = 0
        while (a < n - 1) {
            val e = min(n - 1, a + chunk)
            val p = Path()
            p.moveTo(px[a], py[a])
            for (i in a + 1..e) p.lineTo(px[i], py[i])
            val mid = ox[(a + e) / 2]
            out.add(p to colorAt(look, if (r > l) (mid - l) / (r - l) else 0f))
            a = e
        }
    }

    private fun drawTube(canvas: Canvas, paths: List<Path>, look: PenColorStyle, l: Float, r: Float, sw: Float) {
        val segs = ArrayList<Pair<Path, Int>>()
        if (look.isSolid()) {
            for (p in paths) segs.add(p to look.color)
        } else {
            for (p in paths) for (poly in flattenOpen(p)) addSegs(poly.xs, poly.ys, poly.xs, look, l, r, segs)
        }
        drawTubeSegs(canvas, segs, sw)
    }

    private fun drawTubeSegs(canvas: Canvas, segs: List<Pair<Path, Int>>, sw: Float) {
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
        for ((path, _) in segs) canvas.drawPath(path, p)
        canvas.restore()

        // لایه‌های استوانه: از لبهٔ تیره به هستهٔ روشن؛ هسته به‌سمت نور جابه‌جا می‌شود
        val steps = 7
        for (k in 0 until steps) {
            val u = k / (steps - 1).toFloat()
            p.strokeWidth = w * (1f - 0.8f * u)
            canvas.save()
            canvas.translate(LX * u * w * 0.2f, LY * u * w * 0.2f)
            for ((path, base) in segs) {
                p.color = if (u < 0.5f) mix(dark(base, 0.45f), base, u / 0.5f)
                else mix(base, Color.WHITE, (u - 0.5f) / 0.5f * 0.62f)
                canvas.drawPath(path, p)
            }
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

    /** شیدر رویه: رنگ ساده → گرادیان روشن‌به‌تیره؛ چندرنگ → رنگ‌بندی افقی. */
    private fun faceShader(look: PenColorStyle, l: Float, t: Float, r: Float, b: Float, k: Float = 1f): Shader {
        if (look.isSolid()) {
            val base = look.color
            return LinearGradient(
                l, t, r, b,
                intArrayOf(light(dark(base, k), 0.22f), dark(base, k), dark(base, 0.8f * k)),
                floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
            )
        }
        val cs = look.gradientColors()
        val cols = IntArray(cs.size) { dark(cs[it], k) }
        return LinearGradient(l, t, r + 0.01f, t, cols, null, Shader.TileMode.CLAMP)
    }

    /** برای رنگ‌بندی چندرنگ، سایه‌روشن قطری روی رنگ‌ها می‌افتد تا حجم دیده شود. */
    private fun drawFaceShade(canvas: Canvas, path: Path, l: Float, t: Float, r: Float, b: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = LinearGradient(
                l, t, r, b,
                intArrayOf(Color.argb(70, 255, 255, 255), Color.argb(0, 0, 0, 0), Color.argb(95, 0, 0, 0)),
                floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
            )
        }
        canvas.drawPath(path, p)
    }

    private fun drawSolid(
        canvas: Canvas, path: Path, look: PenColorStyle,
        l: Float, t: Float, r: Float, b: Float, depth: Float, sw: Float
    ) {
        val base = look.firstColor()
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
                        dark(colorAt(look, if (w > 0f) (mx - l) / w else 0f), f)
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

        // ---- رویهٔ جلویی
        val face = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = faceShader(look, l, t, r, b)
        }
        canvas.drawPath(path, face)
        if (!look.isSolid()) drawFaceShade(canvas, path, l, t, r, b)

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

    // ================================================================ چرخش سه‌بعدی

    /**
     * تصویرکردن نقطه‌های شکل بعد از چرخش [m] دور مرکز (cx, cy, cz).
     * دوربین روی محور Z و در فاصلهٔ [f] ایستاده؛ z کوچک‌تر = نزدیک‌تر به بیننده.
     */
    private class Proj(val cx: Float, val cy: Float, val cz: Float, val m: FloatArray, val f: Float) {
        /** نقطهٔ چرخیدهٔ نسبی به مرکز (بدون پرسپکتیو). */
        fun rel(x: Float, y: Float, z: Float, o: FloatArray) {
            val px = x - cx; val py = y - cy; val pz = z - cz
            o[0] = m[0] * px + m[1] * py + m[2] * pz
            o[1] = m[3] * px + m[4] * py + m[5] * pz
            o[2] = m[6] * px + m[7] * py + m[8] * pz
        }

        fun screenX(rx: Float, rz: Float) = cx + rx * f / (f + rz)
        fun screenY(ry: Float, rz: Float) = cy + ry * f / (f + rz)

        /** جهت چرخیدهٔ یک بردار (نرمال). */
        fun dir(x: Float, y: Float, z: Float, o: FloatArray) {
            o[0] = m[0] * x + m[1] * y + m[2] * z
            o[1] = m[3] * x + m[4] * y + m[5] * z
            o[2] = m[6] * x + m[7] * y + m[8] * z
        }

        /** آیا سطحی با نرمال [n] در نقطهٔ نسبی [p] به دوربین رو دارد؟ */
        fun faces(n: FloatArray, p: FloatArray): Boolean =
            n[0] * (0f - p[0]) + n[1] * (0f - p[1]) + n[2] * (-f - p[2]) > 0f
    }

    /** جهت نور (به‌سمت منبع نور: بالا-چپ و جلو). */
    private val LIGHT: FloatArray = run {
        val x = -0.45f; val y = -0.62f; val z = -0.64f
        val n = sqrt(x * x + y * y + z * z)
        floatArrayOf(x / n, y / n, z / n)
    }

    private fun lambert(n: FloatArray): Float =
        (n[0] * LIGHT[0] + n[1] * LIGHT[1] + n[2] * LIGHT[2]).coerceIn(0f, 1f)

    private fun drawTubeRotated(
        canvas: Canvas, path: Path, look: PenColorStyle, pr: Proj, l: Float, r: Float, sw: Float
    ) {
        val segs = ArrayList<Pair<Path, Int>>()
        val tmp = FloatArray(3)
        for (poly in flattenOpen(path)) {
            val n = poly.xs.size
            val px = FloatArray(n)
            val py = FloatArray(n)
            for (i in 0 until n) {
                pr.rel(poly.xs[i], poly.ys[i], 0f, tmp)
                px[i] = pr.screenX(tmp[0], tmp[2])
                py[i] = pr.screenY(tmp[1], tmp[2])
            }
            addSegs(px, py, poly.xs, look, l, r, segs)
        }
        drawTubeSegs(canvas, segs, sw)
    }

    private fun drawSolidRotated(
        canvas: Canvas, path: Path, look: PenColorStyle, pr: Proj,
        l: Float, t: Float, r: Float, b: Float, depth: Float, sw: Float
    ) {
        val contours = flatten(path)
        if (contours.isEmpty()) return
        val w = r - l
        val h = b - t
        val tmp = FloatArray(3)

        // نقطه‌های رویهٔ جلو (z=0) و پشت (z=depth) پس از چرخش و تصویر
        class Ring(
            val fx: FloatArray, val fy: FloatArray, val fz: FloatArray,
            val bx: FloatArray, val by: FloatArray, val bz: FloatArray,
            val rfx: FloatArray, val rfy: FloatArray, val rfz: FloatArray,
            val rbx: FloatArray, val rby: FloatArray, val rbz: FloatArray
        )

        val rings = ArrayList<Ring>()
        for (c in contours) {
            val n = c.xs.size
            val ring = Ring(
                FloatArray(n), FloatArray(n), FloatArray(n), FloatArray(n), FloatArray(n), FloatArray(n),
                FloatArray(n), FloatArray(n), FloatArray(n), FloatArray(n), FloatArray(n), FloatArray(n)
            )
            for (i in 0 until n) {
                pr.rel(c.xs[i], c.ys[i], 0f, tmp)
                ring.rfx[i] = tmp[0]; ring.rfy[i] = tmp[1]; ring.rfz[i] = tmp[2]
                ring.fx[i] = pr.screenX(tmp[0], tmp[2]); ring.fy[i] = pr.screenY(tmp[1], tmp[2])
                pr.rel(c.xs[i], c.ys[i], depth, tmp)
                ring.rbx[i] = tmp[0]; ring.rby[i] = tmp[1]; ring.rbz[i] = tmp[2]
                ring.bx[i] = pr.screenX(tmp[0], tmp[2]); ring.by[i] = pr.screenY(tmp[1], tmp[2])
            }
            rings.add(ring)
        }

        fun capPath(front: Boolean): Path {
            val p = Path()
            p.fillType = Path.FillType.EVEN_ODD
            for (ring in rings) {
                val xs = if (front) ring.fx else ring.bx
                val ys = if (front) ring.fy else ring.by
                p.moveTo(xs[0], ys[0])
                for (i in 1 until xs.size) p.lineTo(xs[i], ys[i])
                p.close()
            }
            return p
        }

        val frontPath = capPath(true)
        val backPath = capPath(false)

        // ---- نرمال و دیدِ دو رویه (جلو: -Z، پشت: +Z در فضای شکل)
        val nF = FloatArray(3); pr.dir(0f, 0f, -1f, nF)
        val nB = FloatArray(3); pr.dir(0f, 0f, 1f, nB)
        val pF = FloatArray(3); pr.rel(pr.cx, pr.cy, 0f, pF)
        val pB = FloatArray(3); pr.rel(pr.cx, pr.cy, depth, pB)
        val frontVisible = pr.faces(nF, pF)
        val backVisible = pr.faces(nB, pB)

        // ---- سایهٔ روی زمین (از رویهٔ دیده‌شده، کمی به پایین-راست)
        val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            this.color = Color.argb(60, 0, 0, 0)
        }
        canvas.save()
        canvas.translate(VX * depth * 1.25f, VY * depth * 1.25f)
        canvas.drawPath(if (frontVisible || !backVisible) frontPath else backPath, shadow)
        canvas.restore()

        // ---- دیواره‌ها
        val ref = contours.maxByOrNull { abs(it.area2) }
        val refSign = if (ref == null || ref.area2 >= 0f) 1f else -1f
        class RWall(val z: Float, val xs: FloatArray, val ys: FloatArray, val color: Int)

        val walls = ArrayList<RWall>()
        val nn = FloatArray(3)
        val mid = FloatArray(3)
        for ((ci, c) in contours.withIndex()) {
            val ring = rings[ci]
            val n = c.xs.size
            val isHole = (if (c.area2 >= 0f) 1f else -1f) != refSign
            val own = if (c.area2 >= 0f) 1f else -1f
            val flip = if (isHole) -1f else 1f
            for (i in 0 until n) {
                val j = (i + 1) % n
                val ex = c.xs[j] - c.xs[i]
                val ey = c.ys[j] - c.ys[i]
                val len = hypot(ex, ey)
                if (len < 1e-3f) continue
                val nx = own * flip * (ey / len)
                val ny = own * flip * (-ex / len)
                pr.dir(nx, ny, 0f, nn)
                mid[0] = (ring.rfx[i] + ring.rfx[j] + ring.rbx[i] + ring.rbx[j]) * 0.25f
                mid[1] = (ring.rfy[i] + ring.rfy[j] + ring.rby[i] + ring.rby[j]) * 0.25f
                mid[2] = (ring.rfz[i] + ring.rfz[j] + ring.rbz[i] + ring.rbz[j]) * 0.25f
                if (!pr.faces(nn, mid)) continue
                val f = 0.34f + 0.62f * lambert(nn)
                val mx = (c.xs[i] + c.xs[j]) * 0.5f
                walls.add(
                    RWall(
                        mid[2],
                        floatArrayOf(ring.fx[i], ring.fx[j], ring.bx[j], ring.bx[i]),
                        floatArrayOf(ring.fy[i], ring.fy[j], ring.by[j], ring.by[i]),
                        dark(colorAt(look, if (w > 0f) (mx - l) / w else 0f), f)
                    )
                )
            }
        }
        // دورترین دیواره اول (z بزرگ‌تر = دورتر)
        walls.sortByDescending { it.z }
        val wp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL_AND_STROKE
            strokeWidth = 1f
            strokeJoin = Paint.Join.ROUND
        }
        val q = Path()
        for (wl in walls) {
            wp.color = wl.color
            q.rewind()
            q.moveTo(wl.xs[0], wl.ys[0])
            for (k in 1..3) q.lineTo(wl.xs[k], wl.ys[k])
            q.close()
            canvas.drawPath(q, wp)
        }

        // ---- رویه‌ای که رو به بیننده است (جلو یا پشت)؛ اگر لبه‌به‌لبه باشد هیچ‌کدام
        val showFront = frontVisible
        val showBack = !frontVisible && backVisible
        if (!showFront && !showBack) return
        val cap = if (showFront) frontPath else backPath
        val capN = if (showFront) nF else nB
        val bounds = RectF()
        cap.computeBounds(bounds, true)
        if (bounds.width() < 0.5f || bounds.height() < 0.5f) return

        val k = 0.62f + 0.38f * lambert(capN)
        val face = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = faceShader(look, bounds.left, bounds.top, bounds.right, bounds.bottom, k)
        }
        canvas.drawPath(cap, face)
        if (!look.isSolid()) drawFaceShade(canvas, cap, bounds.left, bounds.top, bounds.right, bounds.bottom)

        val bevel = max(sw * 0.45f, min(w, h) * 0.05f).coerceIn(1.5f, 12f)
        canvas.save()
        canvas.clipPath(cap)
        val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeJoin = Paint.Join.ROUND
            strokeWidth = bevel * 2f
            this.color = Color.argb(80, 255, 255, 255)
        }
        canvas.drawPath(cap, rim)
        val gloss = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = RadialGradient(
                bounds.left + bounds.width() * 0.3f, bounds.top + bounds.height() * 0.27f,
                max(max(bounds.width(), bounds.height()) * 0.6f, 4f),
                intArrayOf(Color.argb((110 * lambert(capN)).toInt().coerceIn(30, 110), 255, 255, 255), Color.argb(0, 255, 255, 255)),
                floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(bounds.left - 2f, bounds.top - 2f, bounds.right + 2f, bounds.bottom + 2f, gloss)
        canvas.restore()

        val edgeDark = dark(look.firstColor(), 0.5f)
        val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeJoin = Paint.Join.ROUND
            strokeWidth = 1.2f
            this.color = Color.argb(200, Color.red(edgeDark), Color.green(edgeDark), Color.blue(edgeDark))
        }
        canvas.drawPath(cap, edge)
    }
}
