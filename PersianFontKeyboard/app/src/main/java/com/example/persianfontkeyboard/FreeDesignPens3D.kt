package com.example.persianfontkeyboard

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * موتور سبک سه‌بعدی (بدون OpenGL): مش، چرخش، پرسپکتیو، نورپردازی لامبرت + براقیت
 * و مرتب‌سازی عمق (الگوریتم نقاش). هم برای نمایش قلم‌های سه‌بعدیِ چرخان در نوار قلم
 * و هم برای مکعب‌های سه‌بعدی روی بوم استفاده می‌شود.
 */
object Mini3D {

    class Mesh(val verts: FloatArray, val faces: List<IntArray>, val colors: IntArray) {

        operator fun plus(o: Mesh): Mesh {
            val off = verts.size / 3
            val nf = ArrayList<IntArray>(faces)
            for (f in o.faces) nf.add(IntArray(f.size) { f[it] + off })
            return Mesh(verts + o.verts, nf, colors + o.colors)
        }

        /** مقیاس غیریکنواخت، چرخش حول محور Y و سپس جابه‌جایی. */
        fun moved(
            dx: Float = 0f, dy: Float = 0f, dz: Float = 0f,
            sx: Float = 1f, sy: Float = 1f, sz: Float = 1f,
            rotY: Float = 0f
        ): Mesh {
            val out = FloatArray(verts.size)
            val c = cos(rotY)
            val s = sin(rotY)
            var i = 0
            while (i < verts.size) {
                val x = verts[i] * sx
                val y = verts[i + 1] * sy
                val z = verts[i + 2] * sz
                out[i] = x * c + z * s + dx
                out[i + 1] = y + dy
                out[i + 2] = -x * s + z * c + dz
                i += 3
            }
            return Mesh(out, faces, colors)
        }
    }

    fun box(sx: Float, sy: Float, sz: Float): Mesh {
        val hx = sx / 2f
        val hy = sy / 2f
        val hz = sz / 2f
        val v = floatArrayOf(
            -hx, -hy, -hz, hx, -hy, -hz, hx, hy, -hz, -hx, hy, -hz,
            -hx, -hy, hz, hx, -hy, hz, hx, hy, hz, -hx, hy, hz
        )
        val f = listOf(
            intArrayOf(0, 1, 2, 3), intArrayOf(4, 5, 6, 7),
            intArrayOf(0, 1, 5, 4), intArrayOf(2, 3, 7, 6),
            intArrayOf(1, 2, 6, 5), intArrayOf(0, 3, 7, 4)
        )
        return Mesh(v, f, IntArray(f.size))
    }

    /** پروفایل (شعاع، ارتفاع) را حول محور Y می‌چرخاند؛ segColors رنگ هر قطعه (۰ = رنگ پایه). */
    fun lathe(profile: FloatArray, segColors: IntArray, seg: Int = 12): Mesh {
        val rings = profile.size / 2
        val v = FloatArray(rings * seg * 3)
        val twoPi = 2f * PI.toFloat()
        for (i in 0 until rings) {
            val r = profile[i * 2]
            val y = profile[i * 2 + 1]
            for (j in 0 until seg) {
                val ang = j * twoPi / seg
                val o = (i * seg + j) * 3
                v[o] = r * cos(ang)
                v[o + 1] = y
                v[o + 2] = r * sin(ang)
            }
        }
        val faces = ArrayList<IntArray>()
        val cols = ArrayList<Int>()
        for (i in 0 until rings - 1) {
            for (j in 0 until seg) {
                val j2 = (j + 1) % seg
                faces.add(intArrayOf(i * seg + j, (i + 1) * seg + j, (i + 1) * seg + j2, i * seg + j2))
                cols.add(segColors.getOrElse(i) { 0 })
            }
        }
        return Mesh(v, faces, cols.toIntArray())
    }

    fun sphere(radius: Float, cy: Float, seg: Int = 10): Mesh {
        val steps = 8
        val prof = FloatArray((steps + 1) * 2)
        for (i in 0..steps) {
            val ang = -PI.toFloat() / 2f + i * PI.toFloat() / steps
            prof[i * 2] = radius * cos(ang)
            prof[i * 2 + 1] = cy + radius * sin(ang)
        }
        return lathe(prof, IntArray(steps), seg)
    }

    /** منشور پیچ‌خورده (برای قلم روبانی). */
    fun twistedPrism(rx: Float, rz: Float, y0: Float, y1: Float, slices: Int, twist: Float, sides: Int = 8): Mesh {
        val rings = slices + 1
        val v = FloatArray(rings * sides * 3)
        val twoPi = 2f * PI.toFloat()
        for (i in 0 until rings) {
            val u = i / slices.toFloat()
            val y = y0 + (y1 - y0) * u
            for (k in 0 until sides) {
                val ang = k * twoPi / sides + twist * u
                val o = (i * sides + k) * 3
                v[o] = rx * cos(ang)
                v[o + 1] = y
                v[o + 2] = rz * sin(ang)
            }
        }
        val faces = ArrayList<IntArray>()
        for (i in 0 until rings - 1) {
            for (k in 0 until sides) {
                val k2 = (k + 1) % sides
                faces.add(intArrayOf(i * sides + k, (i + 1) * sides + k, (i + 1) * sides + k2, i * sides + k2))
            }
        }
        faces.add(IntArray(sides) { it })
        faces.add(IntArray(sides) { (rings - 1) * sides + it })
        return Mesh(v, faces, IntArray(faces.size))
    }

    /** لولهٔ مارپیچی (فنر). */
    fun helixTube(radius: Float, tubeR: Float, y0: Float, pitch: Float, turns: Int, tubeSides: Int = 6): Mesh {
        val segs = turns * 12
        val twoPi = 2f * PI.toFloat()
        val rings = segs + 1
        val v = FloatArray(rings * tubeSides * 3)
        for (i in 0 until rings) {
            val phi = i * twoPi / 12f
            val cx = radius * cos(phi)
            val cy = y0 + pitch * phi / twoPi
            val cz = radius * sin(phi)
            // مماس
            var tx = -radius * sin(phi)
            var ty = pitch / twoPi
            var tz = radius * cos(phi)
            val tl = sqrt(tx * tx + ty * ty + tz * tz)
            tx /= tl; ty /= tl; tz /= tl
            // N = T × Y
            var nx = ty * 0f - tz * 1f
            var ny = tz * 0f - tx * 0f
            var nz = tx * 1f - ty * 0f
            val nl = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-4f)
            nx /= nl; ny /= nl; nz /= nl
            // B = T × N
            val bx = ty * nz - tz * ny
            val by = tz * nx - tx * nz
            val bz = tx * ny - ty * nx
            for (k in 0 until tubeSides) {
                val ang = k * twoPi / tubeSides
                val ca = cos(ang) * tubeR
                val sa = sin(ang) * tubeR
                val o = (i * tubeSides + k) * 3
                v[o] = cx + nx * ca + bx * sa
                v[o + 1] = cy + ny * ca + by * sa
                v[o + 2] = cz + nz * ca + bz * sa
            }
        }
        val faces = ArrayList<IntArray>()
        for (i in 0 until rings - 1) {
            for (k in 0 until tubeSides) {
                val k2 = (k + 1) % tubeSides
                faces.add(intArrayOf(i * tubeSides + k, (i + 1) * tubeSides + k, (i + 1) * tubeSides + k2, i * tubeSides + k2))
            }
        }
        return Mesh(v, faces, IntArray(faces.size))
    }

    /** چرخش دستیِ کاربر (ماتریس ۳×۳)؛ فقط هنگام کشیدن ضربه‌های بوم ست می‌شود، نه برای پیش‌نمایش‌ها. */
    val userRot = ThreadLocal<FloatArray?>()

    /** مرکز (x، y) کل ضربه هنگام چرخش؛ تا تکه‌های رنگیِ یک ضربه (گرادیان/پالت) دور یک مرکز بچرخند. */
    val rotCenter = ThreadLocal<FloatArray?>()

    /**
     * مرکز چرخشِ اجباری (x، y). وقتی چند ضربه یک جسمِ واحد را می‌سازند (مثل حروف یک متن با قلم سه‌بعدی)،
     * همه باید دور مرکز کل جسم بچرخند نه دور مرکز خودشان؛ [FreeDesignPens.drawStyled] اگر این مقدار ست باشد
     * آن را به‌جای مرکز جعبهٔ همان ضربه به کار می‌برد. برای ضربه‌های معمولی null است.
     */
    val rotCenterOverride = ThreadLocal<FloatArray?>()

    /**
     * دریافت‌کنندهٔ وجه‌های مش هنگام ساخت مدل چاپ سه‌بعدی ([FreeDesign3DPrint]).
     * رسم معمولی هیچ تغییری نمی‌کند؛ فقط اگر در همان نخ ست شده باشد، هر وجه (مختصات صفحه، عمق، مقیاس) را هم گزارش می‌دهد.
     */
    interface MeshRecorder {
        fun onFace(px: FloatArray, py: FloatArray, tz: FloatArray, scale: Float, face: IntArray)
    }

    val recorder = ThreadLocal<MeshRecorder?>()

    // نور از بالا-چپ-جلو
    private const val LX = -0.45f
    private const val LY = 0.65f
    private const val LZ = 0.62f

    /**
     * رسم مش. چرخش: ابتدا [spin] حول محور Y، سپس [tilt] حول X و در پایان [roll] حول Z (رادیان).
     * [scale] نصف طول واحد مش را به پیکسل می‌رساند.
     */
    fun draw(
        canvas: Canvas, m: Mesh, cx: Float, cy: Float, scale: Float,
        spin: Float, tilt: Float, roll: Float, base: Int, alpha: Int, gloss: Float = 0.55f
    ) {
        val n = m.verts.size / 3
        if (n == 0) return
        val tx = FloatArray(n)
        val ty = FloatArray(n)
        val tz = FloatArray(n)
        val px = FloatArray(n)
        val py = FloatArray(n)
        val cs = cos(spin); val ss = sin(spin)
        val ct = cos(tilt); val st = sin(tilt)
        val cr = cos(roll); val sr = sin(roll)
        val ur = userRot.get()
        for (i in 0 until n) {
            val x = m.verts[i * 3]
            val y = m.verts[i * 3 + 1]
            val z = m.verts[i * 3 + 2]
            val x1 = x * cs + z * ss
            val z1 = -x * ss + z * cs
            val y2 = y * ct - z1 * st
            val z2 = y * st + z1 * ct
            val x3 = x1 * cr - y2 * sr
            val y3 = x1 * sr + y2 * cr
            var fx = x3; var fy = y3; var fz = z2
            if (ur != null) {
                fx = ur[0] * x3 + ur[1] * y3 + ur[2] * z2
                fy = ur[3] * x3 + ur[4] * y3 + ur[5] * z2
                fz = ur[6] * x3 + ur[7] * y3 + ur[8] * z2
            }
            tx[i] = fx; ty[i] = fy; tz[i] = fz
            val persp = 1f / (1f - fz * 0.16f).coerceAtLeast(0.35f)
            px[i] = cx + fx * scale * persp
            py[i] = cy - fy * scale * persp
        }
        val rec = recorder.get()
        if (rec != null && alpha >= 20) {
            for (f in m.faces) if (f.size >= 3) rec.onFace(px, py, tz, scale, f)
        }
        val nf = m.faces.size
        val zAvg = FloatArray(nf)
        for (fi in 0 until nf) {
            val f = m.faces[fi]
            var z = 0f
            for (idx in f) z += tz[idx]
            zAvg[fi] = z / f.size
        }
        val order = (0 until nf).sortedBy { zAvg[it] }

        val hx = LX; val hy = LY; val hz = LZ + 1f
        val hl = sqrt(hx * hx + hy * hy + hz * hz)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.style = Paint.Style.FILL_AND_STROKE
        paint.strokeWidth = 0.8f
        paint.strokeJoin = Paint.Join.ROUND
        val path = Path()
        for (fi in order) {
            val f = m.faces[fi]
            var nx = 0f; var ny = 0f; var nz = 0f
            for (k in f.indices) {
                val i0 = f[k]
                val i1 = f[(k + 1) % f.size]
                nx += (ty[i0] - ty[i1]) * (tz[i0] + tz[i1])
                ny += (tz[i0] - tz[i1]) * (tx[i0] + tx[i1])
                nz += (tx[i0] - tx[i1]) * (ty[i0] + ty[i1])
            }
            val nl = sqrt(nx * nx + ny * ny + nz * nz)
            if (nl < 1e-6f) continue
            nx /= nl; ny /= nl; nz /= nl
            if (nz < 0f) { nx = -nx; ny = -ny; nz = -nz }
            val diff = max(0f, nx * LX + ny * LY + nz * LZ)
            val spec = if (diff > 0f) max(0f, (nx * hx + ny * hy + nz * hz) / hl).pow(26f) else 0f
            val c = if (m.colors[fi] != 0) m.colors[fi] else base
            val lit = 0.34f + 0.78f * diff
            val r = (Color.red(c) * lit + 255f * spec * gloss).toInt().coerceIn(0, 255)
            val g = (Color.green(c) * lit + 255f * spec * gloss).toInt().coerceIn(0, 255)
            val b = (Color.blue(c) * lit + 255f * spec * gloss).toInt().coerceIn(0, 255)
            paint.color = Color.argb(alpha.coerceIn(0, 255), r, g, b)
            path.rewind()
            for ((k, idx) in f.withIndex()) {
                if (k == 0) path.moveTo(px[idx], py[idx]) else path.lineTo(px[idx], py[idx])
            }
            path.close()
            canvas.drawPath(path, paint)
        }
    }
}

/** قلم‌های سه‌بعدی متحرک: نمایش چرخان قلم در نوار قلم + شیوهٔ رسم سه‌بعدی روی بوم. */
object FreeDesignPens3D {

    fun isPen3D(kind: PenKind): Boolean = when (kind) {
        PenKind.P3D_TUBE, PenKind.P3D_CHROME, PenKind.P3D_RIBBON,
        PenKind.P3D_SPRING, PenKind.P3D_BEADS, PenKind.P3D_CUBES, PenKind.P3D_GEN -> true
        else -> false
    }

    // ---------------------------------------------------------------- مدل‌های سه‌بعدی قلم

    private const val METAL = 0xFFCFD8DC.toInt()
    private const val METAL_DARK = 0xFF78909C.toInt()
    private const val GOLD = 0xFFFFC107.toInt()
    private const val CHROME = 0xFFB0BEC5.toInt()
    private const val DARK = 0xFF263238.toInt()

    private val modelCache = HashMap<PenKind, Mini3D.Mesh>()
    private var cubeMesh: Mini3D.Mesh? = null

    internal fun penTip(gold: Boolean): Mini3D.Mesh {
        val c = if (gold) GOLD else METAL
        return Mini3D.lathe(
            floatArrayOf(0f, -1f, 0.07f, -0.9f, 0.19f, -0.62f),
            intArrayOf(c, if (gold) GOLD else METAL_DARK)
        )
    }

    internal fun modelFor(kind: PenKind): Mini3D.Mesh = synchronized(modelCache) {
        modelCache.getOrPut(kind) { buildModel(kind) }
    }

    private fun buildModel(kind: PenKind): Mini3D.Mesh = when (kind) {
        PenKind.P3D_TUBE -> {
            val body = Mini3D.lathe(
                floatArrayOf(0.19f, -0.62f, 0.2f, -0.58f, 0.2f, 0.6f, 0.17f, 0.66f, 0.17f, 0.9f, 0f, 0.9f),
                intArrayOf(DARK, 0, DARK, 0, DARK)
            )
            val clip = Mini3D.box(0.04f, 0.6f, 0.08f).moved(dx = 0.23f, dy = 0.45f)
            penTip(false) + body + clip
        }
        PenKind.P3D_CHROME -> {
            val body = Mini3D.lathe(
                floatArrayOf(
                    0.17f, -0.6f, 0.2f, -0.52f, 0.2f, 0.3f, 0.215f, 0.33f, 0.215f, 0.4f,
                    0.2f, 0.43f, 0.2f, 0.7f, 0.215f, 0.73f, 0.215f, 0.8f, 0.2f, 0.83f,
                    0.2f, 0.92f, 0f, 0.95f
                ),
                intArrayOf(
                    METAL_DARK, CHROME, GOLD, GOLD, GOLD,
                    CHROME, GOLD, GOLD, GOLD, CHROME,
                    CHROME, CHROME
                ),
                14
            )
            val nib = Mini3D.lathe(
                floatArrayOf(0f, -1f, 0.05f, -0.92f, 0.17f, -0.6f),
                intArrayOf(GOLD, GOLD)
            )
            nib + body
        }
        PenKind.P3D_RIBBON -> {
            val body = Mini3D.twistedPrism(0.34f, 0.07f, -0.6f, 0.92f, 28, 3f * PI.toFloat())
            penTip(false) + body
        }
        PenKind.P3D_SPRING -> {
            val core = Mini3D.lathe(
                floatArrayOf(0.1f, -0.6f, 0.1f, 0.9f),
                intArrayOf(DARK)
            )
            val coil = Mini3D.helixTube(0.17f, 0.05f, -0.58f, 0.2f, 7)
            penTip(false) + core + coil
        }
        PenKind.P3D_BEADS -> {
            var m = penTip(false)
            for (i in 0 until 5) m += Mini3D.sphere(0.21f, -0.38f + i * 0.32f, 10)
            m
        }
        PenKind.P3D_CUBES -> {
            var m = penTip(false)
            for (i in 0 until 4) {
                m += Mini3D.box(0.34f, 0.34f, 0.34f).moved(dy = -0.4f + i * 0.42f, rotY = i * 0.4f)
            }
            m
        }
        else -> penTip(false)
    }

    /**
     * پیش‌نمایش قلم سه‌بعدی: قلم واقعی با مش سه‌بعدی که دور محور خودش می‌چرخد و آرام بالا و پایین می‌رود.
     */
    fun renderPenPreview(canvas: Canvas, kind: PenKind, color: Int, w: Float, h: Float, timeSec: Float) {
        val bob = sin(timeSec * 2f) * h * 0.035f
        val shadow = Paint(Paint.ANTI_ALIAS_FLAG)
        shadow.color = Color.argb(46, 0, 0, 0)
        canvas.drawOval(RectF(w * 0.2f, h * 0.84f, w * 0.8f, h * 0.96f), shadow)
        val spin = timeSec * 1.7f
        Mini3D.draw(
            canvas, modelFor(kind), w / 2f, h * 0.47f + bob, h * 0.4f,
            spin, 0.32f, -0.72f, color, 255,
            if (kind == PenKind.P3D_CHROME) 0.9f else 0.55f
        )
    }

    // ---------------------------------------------------------------- رسم قلم سه‌بعدی روی بوم

    internal class Fr(val x: Float, val y: Float, val ang: Float, val dist: Float)

    internal fun pathLen(pts: List<StrokePoint>): Float {
        var total = 0f
        for (i in 1 until pts.size) total += hypot(pts[i].x - pts[i - 1].x, pts[i].y - pts[i - 1].y)
        return total
    }

    internal fun capSp(pts: List<StrokePoint>, spacing: Float, maxCount: Int): Float =
        max(spacing, pathLen(pts) / maxCount)

    internal fun frames(pts: List<StrokePoint>, spacing: Float, offset: Float = 0f): List<Fr> {
        val out = ArrayList<Fr>()
        if (pts.isEmpty()) return out
        if (pts.size == 1) {
            out.add(Fr(pts[0].x, pts[0].y, 0f, 0f))
            return out
        }
        val sp = spacing.coerceAtLeast(2f)
        var next = ((offset % sp) + sp) % sp
        var cum = 0f
        for (i in 1 until pts.size) {
            val p0 = pts[i - 1]
            val p1 = pts[i]
            val dx = p1.x - p0.x
            val dy = p1.y - p0.y
            val len = hypot(dx, dy)
            if (len < 0.001f) continue
            val ang = atan2(dy, dx)
            while (next <= cum + len) {
                val f = (next - cum) / len
                out.add(Fr(p0.x + dx * f, p0.y + dy * f, ang, next))
                next += sp
            }
            cum += len
        }
        if (out.isEmpty()) {
            out.add(Fr(pts[0].x, pts[0].y, atan2(pts.last().y - pts[0].y, pts.last().x - pts[0].x), 0f))
        }
        return out
    }

    internal fun stroke(color: Int, alpha: Int, width: Float, cap: Paint.Cap): Paint =
        FreeDesignPens.strokePaint(color, alpha.coerceIn(0, 255), width, cap)

    internal fun fill(color: Int, alpha: Int): Paint = FreeDesignPens.fillPaint(color, alpha.coerceIn(0, 255))

    internal fun shade(c: Int, v: Float, s: Float = 1f): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(c, hsv)
        hsv[1] = (hsv[1] * s).coerceIn(0f, 1f)
        hsv[2] = (hsv[2] * v).coerceIn(0f, 1f)
        return Color.HSVToColor(hsv)
    }

    fun draw(
        canvas: Canvas,
        pts: List<StrokePoint>,
        kind: PenKind,
        color: Int,
        size: Float,
        a: Int,
        @Suppress("UNUSED_PARAMETER") rng: Random
    ) {
        if (pts.isEmpty()) return
        val live = FreeDesignPens.isLive()
        val t = FreeDesignPens.animSeconds()
        val pi = PI.toFloat()
        val twoPi = 2f * pi

        // لوله، کروم و فنر: مش واقعی (چرخش سه‌بعدی)؛ اگر نشد همان رسم دوبعدیِ قدیمی ادامه می‌یابد
        if (kind == PenKind.P3D_TUBE || kind == PenKind.P3D_CHROME || kind == PenKind.P3D_SPRING) {
            val ov = if (kind == PenKind.P3D_TUBE) 0 else if (kind == PenKind.P3D_CHROME) 1 else 2
            if (FreeDesignAnimMesh.draw(canvas, pts, FreeDesignAnimMesh.F_OLD, ov, color, color, size, a, t, live)) return
        }

        fun dot() {
            val r = size * 0.6f
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.shader = RadialGradient(
                pts[0].x - r * 0.3f, pts[0].y - r * 0.35f, r * 1.3f,
                intArrayOf(shade(color, 1.4f, 0.4f), color, shade(color, 0.35f)),
                floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
            )
            p.alpha = a
            canvas.drawCircle(pts[0].x, pts[0].y, r, p)
        }

        when (kind) {

            // لولهٔ براق سه‌بعدی: سایه، حجم، نور و حلقه‌های لغزان
            PenKind.P3D_TUBE -> {
                val path = FreeDesignPens.smoothPath(pts)
                canvas.save()
                canvas.translate(size * 0.25f, size * 0.38f)
                canvas.drawPath(path, stroke(Color.BLACK, (a * 0.22f).toInt(), size * 1.35f, Paint.Cap.ROUND))
                canvas.restore()
                canvas.drawPath(path, stroke(shade(color, 0.42f), a, size * 1.4f, Paint.Cap.ROUND))
                canvas.drawPath(path, stroke(color, a, size * 1.15f, Paint.Cap.ROUND))
                canvas.save()
                canvas.translate(-size * 0.12f, -size * 0.16f)
                canvas.drawPath(path, stroke(shade(color, 1.3f, 0.8f), a, size * 0.68f, Paint.Cap.ROUND))
                canvas.restore()
                canvas.save()
                canvas.translate(-size * 0.22f, -size * 0.28f)
                canvas.drawPath(path, stroke(Color.WHITE, (a * 0.8f).toInt(), size * 0.2f, Paint.Cap.ROUND))
                canvas.restore()
                if (pts.size >= 2) {
                    val off = if (live) t * size * 3f else 0f
                    val ring = stroke(Color.BLACK, (a * 0.2f).toInt(), size * 0.1f, Paint.Cap.BUTT)
                    val ringHi = stroke(Color.WHITE, (a * 0.28f).toInt(), size * 0.06f, Paint.Cap.BUTT)
                    for (f in frames(pts, capSp(pts, size * 2f, 160), off)) {
                        val nx = -sin(f.ang)
                        val ny = cos(f.ang)
                        val l = size * 0.56f
                        canvas.drawLine(f.x - nx * l, f.y - ny * l, f.x + nx * l, f.y + ny * l, ring)
                        canvas.drawLine(f.x - nx * l + size * 0.1f, f.y - ny * l, f.x + nx * l + size * 0.1f, f.y + ny * l, ringHi)
                    }
                }
            }

            // کروم آینه‌ای: آسمان روشن، خط افق تیره و زمین روشن + جرقهٔ لغزان
            PenKind.P3D_CHROME -> {
                val path = FreeDesignPens.smoothPath(pts)
                canvas.save()
                canvas.translate(size * 0.2f, size * 0.4f)
                canvas.drawPath(path, stroke(Color.BLACK, (a * 0.25f).toInt(), size * 1.3f, Paint.Cap.ROUND))
                canvas.restore()
                canvas.drawPath(path, stroke(shade(color, 0.25f, 0.6f), a, size * 1.5f, Paint.Cap.ROUND))
                canvas.drawPath(path, stroke(shade(color, 1.25f, 0.15f), a, size * 1.3f, Paint.Cap.ROUND))
                canvas.save()
                canvas.translate(0f, size * 0.22f)
                canvas.drawPath(path, stroke(shade(color, 0.3f, 0.55f), a, size * 0.55f, Paint.Cap.ROUND))
                canvas.restore()
                canvas.save()
                canvas.translate(0f, size * 0.4f)
                canvas.drawPath(path, stroke(shade(color, 1.1f, 0.35f), (a * 0.85f).toInt(), size * 0.22f, Paint.Cap.ROUND))
                canvas.restore()
                canvas.save()
                canvas.translate(-size * 0.2f, -size * 0.34f)
                canvas.drawPath(path, stroke(Color.WHITE, a, size * 0.16f, Paint.Cap.ROUND))
                canvas.restore()
                val slide = if (live) t * size * 5f else 0f
                val gl = fill(Color.WHITE, a)
                val ray = stroke(Color.WHITE, a, max(1f, size * 0.06f), Paint.Cap.ROUND)
                for (f in frames(pts, capSp(pts, size * 5f, 80), slide)) {
                    val gx = f.x - size * 0.2f
                    val gy = f.y - size * 0.3f
                    canvas.drawCircle(gx, gy, size * 0.17f, gl)
                    canvas.drawLine(gx - size * 0.5f, gy, gx + size * 0.5f, gy, ray)
                    canvas.drawLine(gx, gy - size * 0.5f, gx, gy + size * 0.5f, ray)
                }
            }

            // روبان سه‌بعدی چرخان: پهنا و سایه‌روشن از زاویهٔ نسبت به نور
            PenKind.P3D_RIBBON -> {
                val fr = frames(pts, capSp(pts, size * 0.26f, 480))
                if (fr.size < 2) {
                    dot()
                } else {
                    val k = twoPi / (size * 5f)
                    val shift = if (live) t * 3.2f else 0f
                    val edge = stroke(shade(color, 0.3f), (a * 0.9f).toInt(), max(1f, size * 0.05f), Paint.Cap.ROUND)
                    for (i in 1 until fr.size) {
                        val f0 = fr[i - 1]
                        val f1 = fr[i]
                        val r0 = f0.dist * k + shift
                        val r1 = f1.dist * k + shift
                        val w0 = cos(r0) * size * 1.05f
                        val w1 = cos(r1) * size * 1.05f
                        val n0x = -sin(f0.ang); val n0y = cos(f0.ang)
                        val n1x = -sin(f1.ang); val n1y = cos(f1.ang)
                        val quad = Path()
                        quad.moveTo(f0.x + n0x * w0, f0.y + n0y * w0)
                        quad.lineTo(f1.x + n1x * w1, f1.y + n1y * w1)
                        quad.lineTo(f1.x - n1x * w1, f1.y - n1y * w1)
                        quad.lineTo(f0.x - n0x * w0, f0.y - n0y * w0)
                        quad.close()
                        val front = (w0 + w1) >= 0f
                        val lit = 0.5f + 0.5f * sin(r0 + 0.9f)
                        val c = if (front) shade(color, 0.6f + 0.6f * lit) else shade(color, 0.35f + 0.45f * lit, 0.9f)
                        canvas.drawPath(quad, fill(c, a))
                        if (lit > 0.88f && front) canvas.drawPath(quad, fill(Color.WHITE, (a * 0.35f).toInt()))
                        canvas.drawLine(
                            f0.x + n0x * w0, f0.y + n0y * w0, f1.x + n1x * w1, f1.y + n1y * w1, edge
                        )
                    }
                }
            }

            // فنر سه‌بعدی: دور مارپیچ با عمق واقعی؛ نیمهٔ پشتی تیره‌تر و نازک‌تر
            PenKind.P3D_SPRING -> {
                val sp = capSp(pts, size * 0.18f, 600)
                val fr = frames(pts, sp)
                if (fr.size < 2) {
                    dot()
                } else {
                    val k = twoPi / (size * 1.5f)
                    val shift = if (live) t * 4f else 0f
                    val rad = size * 0.8f
                    val n = fr.size
                    val xs = FloatArray(n)
                    val ys = FloatArray(n)
                    val ds = FloatArray(n)
                    for ((i, f) in fr.withIndex()) {
                        val th = f.dist * k + shift
                        val off = sin(th) * rad
                        xs[i] = f.x - sin(f.ang) * off
                        ys[i] = f.y + cos(f.ang) * off
                        ds[i] = cos(th)
                    }
                    val back = stroke(shade(color, 0.4f), a, size * 0.24f, Paint.Cap.ROUND)
                    for (i in 1 until n) {
                        if ((ds[i - 1] + ds[i]) / 2f < 0f) canvas.drawLine(xs[i - 1], ys[i - 1], xs[i], ys[i], back)
                    }
                    val front = stroke(color, a, size * 0.3f, Paint.Cap.ROUND)
                    val hi = stroke(Color.WHITE, (a * 0.55f).toInt(), size * 0.08f, Paint.Cap.ROUND)
                    for (i in 1 until n) {
                        val d = (ds[i - 1] + ds[i]) / 2f
                        if (d >= 0f) {
                            front.color = shade(color, 0.8f + 0.3f * d)
                            front.alpha = a
                            front.strokeWidth = size * (0.26f + 0.08f * d)
                            canvas.drawLine(xs[i - 1], ys[i - 1], xs[i], ys[i], front)
                            canvas.drawLine(xs[i - 1] - size * 0.06f, ys[i - 1] - size * 0.08f, xs[i] - size * 0.06f, ys[i] - size * 0.08f, hi)
                        }
                    }
                }
            }

            // مهره‌های کروی سه‌بعدی با گرادیان شعاعی و نور چرخان
            PenKind.P3D_BEADS -> {
                val s = FreeDesignPens.sample(pts, size * 1.15f)
                for ((i, p) in s.withIndex()) {
                    val bob = if (live) 1f + 0.1f * sin(t * 3f + i * 0.8f) else 1f
                    val r = size * 0.62f * bob
                    val orbit = if (live) t * 1.3f + i * 0.5f else 0.6f
                    val lx = cos(orbit) * r * 0.32f - r * 0.15f
                    val ly = -r * 0.32f + sin(orbit) * r * 0.14f
                    canvas.drawOval(
                        RectF(p.x - r * 0.9f, p.y + r * 0.78f, p.x + r * 0.9f, p.y + r * 1.08f),
                        fill(Color.BLACK, (a * 0.2f).toInt())
                    )
                    val ball = Paint(Paint.ANTI_ALIAS_FLAG)
                    ball.shader = RadialGradient(
                        p.x + lx, p.y + ly, r * 1.3f,
                        intArrayOf(shade(color, 1.5f, 0.4f), color, shade(color, 0.3f)),
                        floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
                    )
                    ball.alpha = a
                    canvas.drawCircle(p.x, p.y, r, ball)
                    canvas.drawCircle(p.x + lx * 0.9f, p.y + ly * 0.9f, r * 0.17f, fill(Color.WHITE, (a * 0.9f).toInt()))
                    canvas.drawArc(
                        RectF(p.x - r * 0.82f, p.y - r * 0.82f, p.x + r * 0.82f, p.y + r * 0.82f),
                        30f, 80f, false, stroke(Color.WHITE, (a * 0.18f).toInt(), max(1f, r * 0.08f), Paint.Cap.ROUND)
                    )
                }
            }

            // مکعب‌های سه‌بعدی واقعی که حول هر سه محور می‌چرخند
            PenKind.P3D_CUBES -> {
                val cube = cubeMesh ?: Mini3D.box(1f, 1f, 1f).also { cubeMesh = it }
                val fr = frames(pts, capSp(pts, size * 1.5f, 90))
                for ((i, f) in fr.withIndex()) {
                    val spin = if (live) t * 1.6f + i * 0.6f else i * 0.7f + 0.4f
                    val tilt = 0.55f + (if (live) 0.45f * sin(t * 1.1f + i * 0.5f) else (i % 3) * 0.2f)
                    val roll = if (live) t * 0.7f + i * 0.3f else i * 0.35f
                    canvas.drawOval(
                        RectF(f.x - size * 0.6f, f.y + size * 0.62f, f.x + size * 0.6f, f.y + size * 0.86f),
                        fill(Color.BLACK, (a * 0.18f).toInt())
                    )
                    Mini3D.draw(canvas, cube, f.x, f.y, size * 1.05f, spin, tilt, roll, color, a, 0.5f)
                }
            }

            else -> Unit
        }
    }

    @Suppress("unused")
    private fun absF(v: Float): Float = abs(v)
}
