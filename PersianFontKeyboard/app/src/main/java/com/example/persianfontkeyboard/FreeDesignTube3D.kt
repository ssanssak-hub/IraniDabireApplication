package com.example.persianfontkeyboard

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * ابزار مشترکِ قلم‌های سه‌بعدیِ ثابت برای رسم «یک‌دست و نرم»:
 *
 *  ۱) [smooth]: مسیر خامِ لمس (که ریزلرزش و نقطه‌های نامنظم دارد) را پاک‌سازی و صاف می‌کند و با
 *     منحنی کاتمول‌رام نقطه‌های میانی می‌گذارد؛ پس قطعه‌ها روی یک منحنی روان می‌نشینند و زاویه‌ها نمی‌پرند.
 *
 *  ۲) [spine] و [tube]: به‌جای ده‌ها «مهرهٔ» جدا که روی هم می‌افتند و گره و پله می‌سازند،
 *     یک مش پیوسته (لولهٔ جاروب‌شده) در طول مسیر می‌سازد. شعاع، جابه‌جایی، پیچش و رنگ هر حلقه
 *     از یک تابع می‌آید، پس ماژیک، دودل، روبان، طناب و … همه از یک سازندهٔ سبک ساخته می‌شوند.
 *
 * ایمنی و سبکی:
 *  - تعداد حلقه‌ها سقف دارد (حداکثر حدود ۱۵۰) و در حالت بدون چرخش فقط نیمهٔ رو به بیننده ساخته می‌شود؛
 *    پس تعداد وجه‌ها از رسم قبلی (چند هزار وجه) کمتر است و گوشی هنگام کشیدن کند نمی‌شود.
 *  - هیچ Random یا ساعتی در کار نیست؛ هر بار همان شکل قطعاً دوباره ساخته می‌شود.
 *  - مختصات غیرعددی (NaN/Infinity) حذف می‌شوند تا بوم هرگز خراب نشود.
 */
internal object FreeDesignTube3D {

    /** حداقل فاصلهٔ دو نقطهٔ پشت‌سرهم (پیکسل)؛ نزدیک‌تر از این‌ها لرزش لمس‌اند و حذف می‌شوند. */
    private const val MIN_GAP = 1.6f

    /** سقف تعداد نقطه‌ها پس از میان‌یابی؛ برای ضربه‌های بسیار بلند سبکی را نگه می‌دارد. */
    private const val MAX_POINTS = 1800

    /** تعداد حلقه‌های گردکنندهٔ هر سر لوله. */
    private const val CAP = 4

    // ---------------------------------------------------------------- صاف‌سازی مسیر

    /**
     * مسیر خام را صاف می‌کند. ابتدا و انتهای ضربه ثابت می‌مانند.
     * خروجی همیشه حداقل یک نقطه دارد (اگر ورودی خالی نباشد).
     */
    fun smooth(pts: List<StrokePoint>): List<StrokePoint> {
        val n0 = pts.size
        if (n0 < 3) return pts

        // ۱) حذف نقطه‌های تکراری/نزدیک و مختصات نامعتبر
        var xs = FloatArray(n0)
        var ys = FloatArray(n0)
        val ps = FloatArray(n0)
        var n = 0
        for ((idx, p) in pts.withIndex()) {
            if (!p.x.isFinite() || !p.y.isFinite()) continue
            if (n > 0 && hypot(p.x - xs[n - 1], p.y - ys[n - 1]) < MIN_GAP) {
                // آخرین نقطهٔ واقعی را از دست نمی‌دهیم: جای آخرین نقطهٔ نگه‌داشته‌شده می‌نشیند
                if (idx == n0 - 1 && n >= 2) {
                    xs[n - 1] = p.x
                    ys[n - 1] = p.y
                    ps[n - 1] = p.pressure
                }
                continue
            }
            xs[n] = p.x
            ys[n] = p.y
            ps[n] = p.pressure
            n++
        }
        if (n == 0) return pts
        if (n == 1) return listOf(pts.first())
        if (n == 2) return listOf(StrokePoint(xs[0], ys[0], 0L, ps[0]), StrokePoint(xs[1], ys[1], 0L, ps[1]))

        // ۲) میانگین‌گیری وزنی [۱ ۲ ۱]؛ هرچه نقطه‌ها متراکم‌ترند (لرزش بیشتر) دورهای بیشتر
        var len = 0f
        for (i in 1 until n) len += hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1])
        val avg = len / (n - 1)
        val passes = if (avg < 6f) 3 else 2
        var bx = FloatArray(n)
        var by = FloatArray(n)
        repeat(passes) {
            bx[0] = xs[0]; by[0] = ys[0]
            bx[n - 1] = xs[n - 1]; by[n - 1] = ys[n - 1]
            for (i in 1 until n - 1) {
                bx[i] = (xs[i - 1] + 2f * xs[i] + xs[i + 1]) * 0.25f
                by[i] = (ys[i - 1] + 2f * ys[i] + ys[i + 1]) * 0.25f
            }
            val tx = xs; xs = bx; bx = tx
            val ty = ys; ys = by; by = ty
        }

        // ۳) میان‌یابی کاتمول‌رام: نقطه‌های نرم‌کنندهٔ میان نقطه‌های دور از هم
        var total = n
        for (i in 1 until n) {
            val d = hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1])
            total += (min(8, ceil(d / 4f).toInt()) - 1).coerceAtLeast(0)
        }
        val out = ArrayList<StrokePoint>(min(total, MAX_POINTS) + 2)
        val subdivide = total <= MAX_POINTS
        for (i in 0 until n - 1) {
            val p0x = xs[max(0, i - 1)]; val p0y = ys[max(0, i - 1)]
            val p1x = xs[i]; val p1y = ys[i]
            val p2x = xs[i + 1]; val p2y = ys[i + 1]
            val p3x = xs[min(n - 1, i + 2)]; val p3y = ys[min(n - 1, i + 2)]
            val d = hypot(p2x - p1x, p2y - p1y)
            val steps = if (subdivide) min(8, ceil(d / 4f).toInt()).coerceAtLeast(1) else 1
            for (k in 0 until steps) {
                val t = k / steps.toFloat()
                val t2 = t * t
                val t3 = t2 * t
                val x = 0.5f * ((2f * p1x) + (-p0x + p2x) * t +
                    (2f * p0x - 5f * p1x + 4f * p2x - p3x) * t2 +
                    (-p0x + 3f * p1x - 3f * p2x + p3x) * t3)
                val y = 0.5f * ((2f * p1y) + (-p0y + p2y) * t +
                    (2f * p0y - 5f * p1y + 4f * p2y - p3y) * t2 +
                    (-p0y + 3f * p1y - 3f * p2y + p3y) * t3)
                out.add(StrokePoint(x, y, 0L, ps[i] + (ps[i + 1] - ps[i]) * t))
            }
        }
        out.add(StrokePoint(xs[n - 1], ys[n - 1], 0L, ps[n - 1]))
        return out
    }

    /** مسیر را (در صورت چرخش لمسیِ کاربر) به صفحه می‌افکند و به‌صورت x0,y0,x1,y1,… برمی‌گرداند. */
    fun projected(pts: List<StrokePoint>): FloatArray {
        val out = FloatArray(max(2, pts.size) * 2)
        if (pts.isEmpty()) return out
        val ur = Mini3D.userRot.get()
        if (ur == null || ur.size < 9) {
            for ((i, p) in pts.withIndex()) {
                out[i * 2] = p.x
                out[i * 2 + 1] = p.y
            }
            if (pts.size == 1) {
                out[2] = pts[0].x + 0.01f
                out[3] = pts[0].y
            }
            return out
        }
        val rc = Mini3D.rotCenter.get()
        val cx: Float
        val cy: Float
        if (rc != null && rc.size >= 2) {
            cx = rc[0]
            cy = rc[1]
        } else {
            var x0 = Float.MAX_VALUE
            var y0 = Float.MAX_VALUE
            var x1 = -Float.MAX_VALUE
            var y1 = -Float.MAX_VALUE
            for (p in pts) {
                if (p.x < x0) x0 = p.x
                if (p.x > x1) x1 = p.x
                if (p.y < y0) y0 = p.y
                if (p.y > y1) y1 = p.y
            }
            cx = (x0 + x1) / 2f
            cy = (y0 + y1) / 2f
        }
        for ((i, p) in pts.withIndex()) {
            val vx = p.x - cx
            val vy = -(p.y - cy)
            val fx = ur[0] * vx + ur[1] * vy
            val fy = ur[3] * vx + ur[4] * vy
            out[i * 2] = cx + fx
            out[i * 2 + 1] = cy - fy
        }
        if (pts.size == 1) {
            out[2] = out[0] + 0.01f
            out[3] = out[1]
        }
        return out
    }

    // ---------------------------------------------------------------- ستون فقرات مسیر

    /**
     * نقطه‌های هم‌فاصلهٔ روی مسیر + زاویهٔ نرمِ مماس + مرکز و مقیاس برای مش.
     * [x]/[y] مختصات بوم، [d] فاصلهٔ پیموده‌شده، [ang] زاویهٔ مماس (رادیان، y رو به پایین).
     */
    class Spine(
        val x: FloatArray,
        val y: FloatArray,
        val d: FloatArray,
        val ang: FloatArray,
        val n: Int,
        val total: Float,
        val cx: Float,
        val cy: Float,
        val sc: Float
    ) {
        /** مسیر به‌صورت x0,y0,x1,y1,… (برای سایه). */
        fun polyline(): FloatArray {
            val o = FloatArray(n * 2)
            for (i in 0 until n) {
                o[i * 2] = x[i]
                o[i * 2 + 1] = y[i]
            }
            return o
        }
    }

    /**
     * @param step فاصلهٔ دلخواه حلقه‌ها (پیکسل)
     * @param maxRings سقف تعداد حلقه‌ها (برای ضربه‌های بلند؛ فاصله خودکار بیشتر می‌شود)
     * @param margin حاشیهٔ مرز (معمولاً چند برابر شعاع) برای محاسبهٔ مقیاس مش
     */
    fun spine(pts: List<StrokePoint>, step: Float, maxRings: Int, margin: Float): Spine? {
        val m = pts.size
        if (m == 0) return null
        val cum = FloatArray(m)
        var total = 0f
        for (i in 1 until m) {
            val dd = hypot(pts[i].x - pts[i - 1].x, pts[i].y - pts[i - 1].y)
            total += if (dd.isFinite()) dd else 0f
            cum[i] = total
        }
        if (!pts[0].x.isFinite() || !pts[0].y.isFinite()) return null

        val cnt: Int
        val x: FloatArray
        val y: FloatArray
        val d: FloatArray
        if (total < 0.5f) {
            // ضربهٔ تک‌نقطه‌ای (تپ): لولهٔ بسیار کوتاه = یک گوی
            cnt = 2
            x = floatArrayOf(pts[0].x, pts[0].x + 0.01f)
            y = floatArrayOf(pts[0].y, pts[0].y)
            d = floatArrayOf(0f, 0.01f)
            total = 0.01f
        } else {
            val sp = max(max(step, 1f), total / max(2, maxRings))
            cnt = (ceil(total / sp).toInt() + 1).coerceIn(2, max(2, maxRings) + 1)
            x = FloatArray(cnt)
            y = FloatArray(cnt)
            d = FloatArray(cnt)
            var seg = 0
            for (k in 0 until cnt) {
                val target = total * k / (cnt - 1)
                while (seg < m - 2 && cum[seg + 1] < target) seg++
                val segLen = cum[seg + 1] - cum[seg]
                val f = if (segLen < 1e-4f) 0f else ((target - cum[seg]) / segLen).coerceIn(0f, 1f)
                x[k] = pts[seg].x + (pts[seg + 1].x - pts[seg].x) * f
                y[k] = pts[seg].y + (pts[seg + 1].y - pts[seg].y) * f
                d[k] = target
            }
        }

        val ang = FloatArray(cnt)
        for (i in 0 until cnt) {
            val j0 = max(0, i - 2)
            val j1 = min(cnt - 1, i + 2)
            val dx = x[j1] - x[j0]
            val dy = y[j1] - y[j0]
            ang[i] = if (hypot(dx, dy) < 1e-5f) (if (i > 0) ang[i - 1] else 0f) else atan2(dy, dx)
        }

        var x0 = Float.MAX_VALUE
        var y0 = Float.MAX_VALUE
        var x1 = -Float.MAX_VALUE
        var y1 = -Float.MAX_VALUE
        for (i in 0 until cnt) {
            if (x[i] < x0) x0 = x[i]
            if (x[i] > x1) x1 = x[i]
            if (y[i] < y0) y0 = y[i]
            if (y[i] > y1) y1 = y[i]
        }
        val sc = max(max(x1 - x0, y1 - y0) / 2f + margin, 4f)
        return Spine(x, y, d, ang, cnt, total, (x0 + x1) / 2f, (y0 + y1) / 2f, sc)
    }

    // ---------------------------------------------------------------- لولهٔ جاروب‌شده

    /**
     * لولهٔ پیوسته در طول [sp].
     *
     * @param sides تعداد ضلع‌های مقطع کامل (مضرب ۴؛ مثلاً ۱۶ برای گرد، ۴ برای لوزی، ۶ برای شش‌ضلعی)
     * @param half true = فقط نیمهٔ رو به بیننده ساخته می‌شود (سبک‌تر؛ فقط وقتی چرخشی در کار نیست)
     * @param colorAt رنگ مطلق وجه‌های حلقهٔ i؛ ۰ یعنی رنگ پایهٔ قلم
     * @param ring برای هر حلقه پر می‌کند: o[0]=جابه‌جایی کناری، o[1]=جابه‌جایی عمقی،
     *             o[2]=نیم‌عرض، o[3]=نیم‌ضخامت، o[4]=پیچش دور محور مسیر (رادیان).
     *             پارامترها: (شمارهٔ حلقه، u بین ۰ و ۱، فاصلهٔ پیموده‌شده، زاویهٔ مماس، خروجی)
     */
    fun tube(
        sp: Spine,
        sides: Int,
        half: Boolean,
        colorAt: ((Int) -> Int)? = null,
        ring: (Int, Float, Float, Float, FloatArray) -> Unit
    ): Mini3D.Mesh {
        val n = sp.n
        val per = if (half) sides / 2 + 1 else sides
        val rings = n + 2 * CAP
        val verts = FloatArray(rings * per * 3)
        val ringMain = IntArray(rings)
        val inv = 1f / sp.sc
        val pi = PI.toFloat()

        val cs = FloatArray(per)
        val sn = FloatArray(per)
        for (k in 0 until per) {
            val phi = if (half) k * pi / (per - 1) else k * 2f * pi / sides
            cs[k] = cos(phi)
            sn[k] = sin(phi)
        }

        fun put(slot: Int, px: Float, py: Float, pz: Float, tx: Float, ty: Float, ra: Float, rb: Float, tw: Float) {
            val nx = -ty
            val ny = tx
            val ct = cos(tw)
            val st = sin(tw)
            val ux = ct * nx
            val uy = ct * ny
            val uz = st
            val vx = -st * nx
            val vy = -st * ny
            val vz = ct
            for (k in 0 until per) {
                val ca = ra * cs[k]
                val sb = rb * sn[k]
                val o = (slot * per + k) * 3
                verts[o] = (px + ux * ca + vx * sb - sp.cx) * inv
                verts[o + 1] = -(py + uy * ca + vy * sb - sp.cy) * inv
                verts[o + 2] = (pz + uz * ca + vz * sb) * inv
            }
        }

        val par = FloatArray(5)
        var s0x = 0f; var s0y = 0f; var s0z = 0f; var s0tx = 1f; var s0ty = 0f
        var s0a = 0f; var s0b = 0f; var s0tw = 0f
        var e0x = 0f; var e0y = 0f; var e0z = 0f; var e0tx = 1f; var e0ty = 0f
        var e0a = 0f; var e0b = 0f; var e0tw = 0f

        for (i in 0 until n) {
            val u = if (n <= 1) 0f else i / (n - 1).toFloat()
            par[0] = 0f; par[1] = 0f; par[2] = 1f; par[3] = 1f; par[4] = 0f
            ring(i, u, sp.d[i], sp.ang[i], par)
            val tx = cos(sp.ang[i])
            val ty = sin(sp.ang[i])
            val off = par[0]
            val px = sp.x[i] - ty * off
            val py = sp.y[i] + tx * off
            val pz = par[1]
            val ra = max(par[2], 0.05f)
            val rb = max(par[3], 0.05f)
            put(CAP + i, px, py, pz, tx, ty, ra, rb, par[4])
            ringMain[CAP + i] = i
            if (i == 0) {
                s0x = px; s0y = py; s0z = pz; s0tx = tx; s0ty = ty; s0a = ra; s0b = rb; s0tw = par[4]
            }
            if (i == n - 1) {
                e0x = px; e0y = py; e0z = pz; e0tx = tx; e0ty = ty; e0a = ra; e0b = rb; e0tw = par[4]
            }
        }

        // سرهای گرد: نیم‌کره‌ای که با چند حلقهٔ کوچک‌شونده ساخته می‌شود
        val sLen = (s0a + s0b) * 0.5f
        val eLen = (e0a + e0b) * 0.5f
        for (j in 1..CAP) {
            val th = j / CAP.toFloat() * (pi / 2f)
            val c = cos(th)
            val s = sin(th)
            val slotS = CAP - j
            put(slotS, s0x - s0tx * sLen * s, s0y - s0ty * sLen * s, s0z, s0tx, s0ty, s0a * c, s0b * c, s0tw)
            ringMain[slotS] = 0
            val slotE = CAP + n + (j - 1)
            put(slotE, e0x + e0tx * eLen * s, e0y + e0ty * eLen * s, e0z, e0tx, e0ty, e0a * c, e0b * c, e0tw)
            ringMain[slotE] = n - 1
        }

        val segs = if (half) per - 1 else per
        val faces = ArrayList<IntArray>((rings - 1) * segs)
        val cols = IntArray((rings - 1) * segs)
        var fi = 0
        for (r in 0 until rings - 1) {
            val col = colorAt?.invoke(ringMain[r]) ?: 0
            for (k in 0 until segs) {
                val k2 = if (half) k + 1 else (k + 1) % per
                faces.add(intArrayOf(r * per + k, (r + 1) * per + k, (r + 1) * per + k2, r * per + k2))
                cols[fi++] = col
            }
        }
        return Mini3D.Mesh(verts, faces, cols)
    }
}
