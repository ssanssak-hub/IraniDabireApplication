package com.example.persianfontkeyboard.print

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * هندسهٔ هستهٔ برش لیزری: بدون وابستگی به Android تا با تست واحد (JVM) بررسی شود.
 * همهٔ مختصات بر حسب میلی‌متر و در «فضای طراحی» هستند (محور y به پایین، مثل صفحهٔ نمایش).
 */
object LGeo {

    private const val PIF = 3.14159265358979f

    /** ساخت مسیر تمیز: نقطه‌های پشت‌سرهم تکراری و تکرار نقطهٔ اول در پایان (برای مسیر بسته) حذف می‌شوند. */
    fun make(src: FloatArray, closed: Boolean): LPath {
        val n = src.size / 2
        val out = FloatList(src.size + 4)
        var lx = Float.NaN
        var ly = Float.NaN
        for (i in 0 until n) {
            val x = src[2 * i]
            val y = src[2 * i + 1]
            if (!lx.isNaN() && abs(x - lx) < 1e-4f && abs(y - ly) < 1e-4f) continue
            out.add(x)
            out.add(y)
            lx = x
            ly = y
        }
        var arr = out.toArray()
        if (closed && arr.size >= 6) {
            val m = arr.size / 2
            if (abs(arr[0] - arr[2 * (m - 1)]) < 1e-4f && abs(arr[1] - arr[2 * (m - 1) + 1]) < 1e-4f) {
                arr = arr.copyOf(2 * (m - 1))
            }
        }
        return LPath(arr, closed)
    }

    fun make(list: FloatList, closed: Boolean): LPath = make(list.toArray(), closed)

    fun lenOf(p: LPath): Float {
        val n = p.count
        var s = 0f
        for (i in 0 until n - 1) s += dist(p.x(i), p.y(i), p.x(i + 1), p.y(i + 1))
        if (p.closed && n > 2) s += dist(p.x(n - 1), p.y(n - 1), p.x(0), p.y(0))
        return s
    }

    fun dist(ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = bx - ax
        val dy = by - ay
        return sqrt(dx * dx + dy * dy)
    }

    /** [minX, minY, maxX, maxY] یا null اگر مسیری نباشد. */
    fun bounds(paths: List<LPath>): FloatArray? {
        var a = Float.MAX_VALUE
        var b = Float.MAX_VALUE
        var c = -Float.MAX_VALUE
        var d = -Float.MAX_VALUE
        var any = false
        for (p in paths) {
            for (i in 0 until p.count) {
                val x = p.x(i)
                val y = p.y(i)
                if (x < a) a = x
                if (y < b) b = y
                if (x > c) c = x
                if (y > d) d = y
                any = true
            }
        }
        return if (any) floatArrayOf(a, b, c, d) else null
    }

    fun boundsOf(p: LPath): FloatArray = bounds(listOf(p)) ?: floatArrayOf(0f, 0f, 0f, 0f)

    fun signedArea(p: LPath): Float {
        val n = p.count
        if (n < 3) return 0f
        var a = 0.0
        for (i in 0 until n) {
            val j = (i + 1) % n
            a += p.x(i).toDouble() * p.y(j) - p.x(j).toDouble() * p.y(i)
        }
        return (a / 2.0).toFloat()
    }

    /** x' = a·x + c·y + e ، y' = b·x + d·y + f */
    fun transform(p: LPath, a: Float, b: Float, c: Float, d: Float, e: Float, f: Float): LPath {
        val out = FloatArray(p.xy.size)
        for (i in 0 until p.count) {
            val x = p.x(i)
            val y = p.y(i)
            out[2 * i] = a * x + c * y + e
            out[2 * i + 1] = b * x + d * y + f
        }
        return LPath(out, p.closed)
    }

    fun translate(paths: List<LPath>, dx: Float, dy: Float): List<LPath> =
        paths.map { transform(it, 1f, 0f, 0f, 1f, dx, dy) }

    /** مسیرها را طوری جابه‌جا می‌کند که گوشهٔ بالا-چپ کادرشان روی (۰،۰) باشد. */
    fun normalize(paths: List<LPath>): List<LPath> {
        val b = bounds(paths) ?: return paths
        return translate(paths, -b[0], -b[1])
    }

    /** مقیاس، چرخش (۰/۹۰/۱۸۰/۲۷۰)، آینه‌کردن؛ سپس نرمال‌سازی به (۰،۰). */
    fun layout(paths: List<LPath>, scalePct: Int, rotateDeg: Int, mirrorX: Boolean, mirrorY: Boolean): List<LPath> {
        val s = scalePct.coerceIn(1, 5000) / 100f
        val rot = ((rotateDeg % 360) + 360) % 360
        var a = 1f
        var b = 0f
        var c = 0f
        var d = 1f
        when (rot) {
            90 -> { a = 0f; b = 1f; c = -1f; d = 0f }
            180 -> { a = -1f; b = 0f; c = 0f; d = -1f }
            270 -> { a = 0f; b = -1f; c = 1f; d = 0f }
        }
        val mx = if (mirrorX) -1f else 1f
        val my = if (mirrorY) -1f else 1f
        // ابتدا چرخش، بعد آینه، بعد مقیاس
        val ra = (a * mx) * s
        val rb = (b * my) * s
        val rc = (c * mx) * s
        val rd = (d * my) * s
        val out = ArrayList<LPath>(paths.size)
        for (p in paths) out.add(transform(p, ra, rb, rc, rd, 0f, 0f))
        return normalize(out)
    }

    fun pointInPoly(px: Float, py: Float, p: LPath): Boolean {
        val n = p.count
        if (n < 3) return false
        var inside = false
        var j = n - 1
        for (i in 0 until n) {
            val xi = p.x(i)
            val yi = p.y(i)
            val xj = p.x(j)
            val yj = p.y(j)
            if (((yi > py) != (yj > py)) && (px < (xj - xi) * (py - yi) / (yj - yi) + xi)) inside = !inside
            j = i
        }
        return inside
    }

    /** عمق تو در تویی هر مسیر بسته (۰ = بیرونی، ۱ = سوراخ، ۲ = جزیرهٔ درون سوراخ …). مسیر باز همیشه ۰. */
    fun depths(paths: List<LPath>): IntArray {
        val n = paths.size
        val d = IntArray(n)
        var closedCount = 0
        for (p in paths) if (p.closed && p.count >= 3) closedCount++
        if (closedCount > 2500) return d
        val bb = Array(n) { boundsOf(paths[it]) }
        for (i in 0 until n) {
            val pi = paths[i]
            if (!pi.closed || pi.count < 3) continue
            // نقطهٔ نمایندهٔ مسیر: وسط یال اول (کمتر روی مرز دیگران می‌افتد)
            val rx = (pi.x(0) + pi.x(1)) / 2f
            val ry = (pi.y(0) + pi.y(1)) / 2f
            for (j in 0 until n) {
                if (i == j) continue
                val pj = paths[j]
                if (!pj.closed || pj.count < 3) continue
                val b = bb[j]
                if (rx < b[0] || rx > b[2] || ry < b[1] || ry > b[3]) continue
                if (pointInPoly(rx, ry, pj)) d[i]++
            }
        }
        return d
    }

    private fun segDist(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = bx - ax
        val dy = by - ay
        val l2 = dx * dx + dy * dy
        if (l2 <= 1e-12f) return dist(px, py, ax, ay)
        var t = ((px - ax) * dx + (py - ay) * dy) / l2
        if (t < 0f) t = 0f
        if (t > 1f) t = 1f
        return dist(px, py, ax + t * dx, ay + t * dy)
    }

    /** ساده‌سازی Douglas–Peucker (غیربازگشتی). */
    fun simplify(p: LPath, tol: Float): LPath {
        val n = p.count
        if (n < 4 || tol <= 0f) return p
        val m = if (p.closed) n + 1 else n
        val px = FloatArray(m)
        val py = FloatArray(m)
        for (i in 0 until n) { px[i] = p.x(i); py[i] = p.y(i) }
        if (p.closed) { px[n] = p.x(0); py[n] = p.y(0) }
        val keep = BooleanArray(m)
        keep[0] = true
        keep[m - 1] = true
        val stack = IntArray(4 * m + 8)
        var sp = 0
        stack[sp++] = 0
        stack[sp++] = m - 1
        while (sp > 0) {
            val hi = stack[--sp]
            val lo = stack[--sp]
            if (hi - lo < 2) continue
            var far = -1
            var fd = tol
            for (i in lo + 1 until hi) {
                val dd = segDist(px[i], py[i], px[lo], py[lo], px[hi], py[hi])
                if (dd > fd) { fd = dd; far = i }
            }
            if (far >= 0) {
                keep[far] = true
                stack[sp++] = lo
                stack[sp++] = far
                stack[sp++] = far
                stack[sp++] = hi
            }
        }
        val out = FloatList(n * 2)
        val lim = if (p.closed) m - 1 else m
        for (i in 0 until lim) if (keep[i]) { out.add(px[i]); out.add(py[i]) }
        if (p.closed && out.n < 6) return p
        return LPath(out.toArray(), p.closed)
    }

    /** جابه‌جایی مسیر بسته به اندازهٔ d (مثبت = به بیرون). گوشه‌ها با روش miter (حد ۴ برابر). برای مقدارهای کوچک (کرف) مناسب است. */
    fun offset(p: LPath, d: Float): LPath {
        val n = p.count
        if (!p.closed || n < 3 || d == 0f) return p
        val area = signedArea(p)
        if (area == 0f) return p
        val sgn = if (area > 0f) 1f else -1f
        val out = FloatArray(n * 2)
        for (i in 0 until n) {
            val ip = (i + n - 1) % n
            val inx = (i + 1) % n
            var e0x = p.x(i) - p.x(ip)
            var e0y = p.y(i) - p.y(ip)
            var e1x = p.x(inx) - p.x(i)
            var e1y = p.y(inx) - p.y(i)
            var l0 = sqrt(e0x * e0x + e0y * e0y)
            var l1 = sqrt(e1x * e1x + e1y * e1y)
            if (l0 < 1e-6f && l1 < 1e-6f) { out[2 * i] = p.x(i); out[2 * i + 1] = p.y(i); continue }
            if (l0 < 1e-6f) { e0x = e1x; e0y = e1y; l0 = l1 }
            if (l1 < 1e-6f) { e1x = e0x; e1y = e0y; l1 = l0 }
            e0x /= l0; e0y /= l0
            e1x /= l1; e1y /= l1
            val n0x = sgn * e0y
            val n0y = -sgn * e0x
            val n1x = sgn * e1y
            val n1y = -sgn * e1x
            val dot = n0x * n1x + n0y * n1y
            val k = max(1f + dot, 0.25f)
            out[2 * i] = p.x(i) + (n0x + n1x) * d / k
            out[2 * i + 1] = p.y(i) + (n0y + n1y) * d / k
        }
        return LPath(out, true)
    }

    /** وصل کردن مسیرهای بازی که سرشان به هم می‌رسد (تا فاصلهٔ tol) تا حرکت‌های بیهودهٔ لیزر کم شود. */
    fun join(paths: List<LPath>, tol: Float): List<LPath> {
        if (tol <= 0f) return paths
        val out = ArrayList<LPath>()
        val open = ArrayList<LPath>()
        for (p in paths) {
            if (p.closed || p.count < 2) out.add(p) else open.add(p)
        }
        if (open.size < 2) {
            out.addAll(open)
            return out
        }
        val inv = 1f / tol
        fun cell(v: Float): Long = Math.round(v * inv).toLong()
        fun key(cx: Long, cy: Long): Long = (cx shl 32) xor (cy and 0xFFFFFFFFL)
        val map = HashMap<Long, ArrayList<Int>>()
        for (i in open.indices) {
            val p = open[i]
            val sk = key(cell(p.x(0)), cell(p.y(0)))
            val ek = key(cell(p.x(p.count - 1)), cell(p.y(p.count - 1)))
            map.getOrPut(sk) { ArrayList() }.add(i * 2)
            map.getOrPut(ek) { ArrayList() }.add(i * 2 + 1)
        }
        val used = BooleanArray(open.size)

        /** نزدیک‌ترین سرِ آزاد به (x,y) در فاصلهٔ tol؛ کد = شمارهٔ مسیر×۲ + (۰ سر، ۱ ته) یا -۱ */
        fun find(x: Float, y: Float): Int {
            val cx = cell(x)
            val cy = cell(y)
            var best = -1
            var bd = tol
            for (ox in -1L..1L) {
                for (oy in -1L..1L) {
                    val lst = map[key(cx + ox, cy + oy)] ?: continue
                    for (code in lst) {
                        val id = code / 2
                        if (used[id]) continue
                        val q = open[id]
                        val qi = if (code % 2 == 0) 0 else q.count - 1
                        val dd = dist(x, y, q.x(qi), q.y(qi))
                        if (dd <= bd) { bd = dd; best = code }
                    }
                }
            }
            return best
        }

        fun reversePts(a: FloatArray): FloatArray {
            val m = a.size / 2
            val r = FloatArray(a.size)
            for (i in 0 until m) { r[2 * i] = a[2 * (m - 1 - i)]; r[2 * i + 1] = a[2 * (m - 1 - i) + 1] }
            return r
        }

        for (i in open.indices) {
            if (used[i]) continue
            used[i] = true
            var pts = open[i].xy.copyOf()
            for (round in 0 until 2) {
                while (true) {
                    val m = pts.size / 2
                    val code = find(pts[2 * (m - 1)], pts[2 * (m - 1) + 1])
                    if (code < 0) break
                    val id = code / 2
                    used[id] = true
                    var add = open[id].xy
                    if (code % 2 == 1) add = reversePts(add)
                    val merged = FloatArray(pts.size + add.size - 2)
                    System.arraycopy(pts, 0, merged, 0, pts.size)
                    System.arraycopy(add, 2, merged, pts.size, add.size - 2)
                    pts = merged
                }
                pts = reversePts(pts)
            }
            val m = pts.size / 2
            if (m >= 4 && dist(pts[0], pts[1], pts[2 * (m - 1)], pts[2 * (m - 1) + 1]) <= tol) {
                out.add(make(pts.copyOf(2 * (m - 1)), true))
            } else {
                out.add(LPath(pts, false))
            }
        }
        return out
    }

    /** نقطه‌هایی روی مسیر از فاصلهٔ a تا b (برای مسیر بسته می‌تواند دور بزند). خروجی x,y پشت‌سرهم. */
    fun walk(p: LPath, a0: Float, b0: Float): FloatArray {
        val n = p.count
        val total = lenOf(p)
        if (n < 2 || total <= 0f) return FloatArray(0)
        val segCount = if (p.closed) n else n - 1
        val cum = FloatArray(segCount + 1)
        for (k in 0 until segCount) {
            val j = (k + 1) % n
            cum[k + 1] = cum[k] + dist(p.x(k), p.y(k), p.x(j), p.y(j))
        }
        var a = a0
        var b = b0
        if (p.closed) {
            val span = (b0 - a0).coerceIn(0f, total)
            while (a < 0f) a += total
            while (a >= total) a -= total
            b = a + span
        } else {
            a = a.coerceIn(0f, total)
            b = b.coerceIn(0f, total)
            if (b < a) return FloatArray(0)
        }
        fun cumU(k: Int): Float = (k / segCount) * total + cum[k % segCount]
        fun segIndexFor(d: Float): Int {
            var k = 0
            val lim = if (p.closed) segCount * 2 - 1 else segCount - 1
            while (k < lim && cumU(k + 1) <= d) k++
            return k
        }
        fun pointOn(k: Int, d: Float, out: FloatList) {
            val s = k % segCount
            val j = (s + 1) % n
            val l = cum[s + 1] - cum[s]
            val t = if (l <= 1e-9f) 0f else ((d - cumU(k)) / l).coerceIn(0f, 1f)
            out.add(p.x(s) + (p.x(j) - p.x(s)) * t)
            out.add(p.y(s) + (p.y(j) - p.y(s)) * t)
        }
        val out = FloatList(64)
        val s0 = segIndexFor(a)
        pointOn(s0, a, out)
        var k = s0 + 1
        while (k <= segCount * 2 && cumU(k) < b) {
            val s = k % segCount
            out.add(p.x(s))
            out.add(p.y(s))
            k++
        }
        val e0 = segIndexFor(b)
        pointOn(e0, b, out)
        return out.toArray()
    }

    /** پل‌های نگهدارنده: مسیر بسته به چند تکهٔ باز تبدیل می‌شود و در جای پل‌ها بریده نمی‌شود. */
    fun splitTabs(p: LPath, count: Int, width: Float): List<LPath> {
        if (!p.closed || count <= 0 || width <= 0f) return listOf(p)
        val total = lenOf(p)
        if (total < count * width * 3f) return listOf(p)
        val out = ArrayList<LPath>()
        val step = total / count
        for (k in 0 until count) {
            val c0 = k * step + step / 2f
            val c1 = (k + 1) * step + step / 2f
            val pts = walk(p, c0 + width / 2f, c1 - width / 2f)
            if (pts.size >= 4) out.add(LPath(pts, false))
        }
        return out
    }

    /** مسیر بسته با رأس اول = رأس شمارهٔ k */
    fun rotateStart(p: LPath, k: Int): LPath {
        val n = p.count
        if (!p.closed || k <= 0 || k >= n) return p
        val out = FloatArray(p.xy.size)
        for (i in 0 until n) {
            val s = (i + k) % n
            out[2 * i] = p.x(s)
            out[2 * i + 1] = p.y(s)
        }
        return LPath(out, true)
    }

    fun reversed(p: LPath): LPath {
        val n = p.count
        val out = FloatArray(p.xy.size)
        for (i in 0 until n) {
            out[2 * i] = p.x(n - 1 - i)
            out[2 * i + 1] = p.y(n - 1 - i)
        }
        return LPath(out, p.closed)
    }

    // ------------------------------------------------------------------ شکل‌ها

    fun rect(x: Float, y: Float, w: Float, h: Float): LPath =
        LPath(floatArrayOf(x, y, x + w, y, x + w, y + h, x, y + h), true)

    fun ellipse(cx: Float, cy: Float, rx: Float, ry: Float): LPath {
        val per = 2f * PIF * max(rx, ry)
        val n = (per / 0.4f).toInt().coerceIn(32, 720)
        val a = FloatArray(n * 2)
        for (i in 0 until n) {
            val t = 2f * PIF * i / n
            a[2 * i] = cx + rx * cos(t)
            a[2 * i + 1] = cy + ry * sin(t)
        }
        return LPath(a, true)
    }

    fun roundRect(x: Float, y: Float, w: Float, h: Float, rIn: Float): LPath {
        val r = rIn.coerceIn(0f, min(w, h) / 2f)
        if (r < 0.01f) return rect(x, y, w, h)
        val seg = (r * 1.5707963f / 0.4f).toInt().coerceIn(6, 90)
        val out = FloatList(seg * 8 + 8)
        val cx = floatArrayOf(x + r, x + w - r, x + w - r, x + r)
        val cy = floatArrayOf(y + r, y + r, y + h - r, y + h - r)
        val start = floatArrayOf(PIF, 1.5f * PIF, 0f, 0.5f * PIF)
        for (c in 0 until 4) {
            for (i in 0..seg) {
                val t = start[c] + (PIF / 2f) * i / seg
                out.add(cx[c] + r * cos(t))
                out.add(cy[c] + r * sin(t))
            }
        }
        return make(out, true)
    }

    fun polygon(cx: Float, cy: Float, radius: Float, sides: Int): LPath {
        val n = sides.coerceIn(3, 64)
        val a = FloatArray(n * 2)
        for (i in 0 until n) {
            val t = -PIF / 2f + 2f * PIF * i / n
            a[2 * i] = cx + radius * cos(t)
            a[2 * i + 1] = cy + radius * sin(t)
        }
        return LPath(a, true)
    }

    fun star(cx: Float, cy: Float, radius: Float, points: Int, ratio: Float): LPath {
        val n = points.coerceIn(3, 40)
        val a = FloatArray(n * 4)
        for (i in 0 until n * 2) {
            val t = -PIF / 2f + PIF * i / n
            val r = if (i % 2 == 0) radius else radius * ratio.coerceIn(0.1f, 0.95f)
            a[2 * i] = cx + r * cos(t)
            a[2 * i + 1] = cy + r * sin(t)
        }
        return LPath(a, true)
    }

    /** مرکز مسیر بسته‌ای که مختصاتش حول مبدأ است، با نقطه‌های قوس (برای DXF و SVG). */
    fun arcPoints(cx: Float, cy: Float, r: Float, a0: Float, sweep: Float, out: FloatList, includeStart: Boolean) {
        val n = (abs(sweep) * max(r, 1f) / 0.4f).toInt().coerceIn(8, 720)
        val from = if (includeStart) 0 else 1
        for (i in from..n) {
            val t = a0 + sweep * i / n
            out.add(cx + r * cos(t))
            out.add(cy + r * sin(t))
        }
    }

    fun angleOf(ux: Float, uy: Float, vx: Float, vy: Float): Float = atan2(ux * vy - uy * vx, ux * vx + uy * vy)
}

// =====================================================================================
//  خط‌خطی (Hatch) با اسکن‌لاین
// =====================================================================================

class HLine(val row: Int, val x0: Float, val y0: Float, val x1: Float, val y1: Float)

object LHatch {

    /**
     * سطح داخل مسیرهای بسته را با خط‌های موازی پر می‌کند.
     * خروجی بر اساس شمارهٔ ردیف و سپس موقعیت مرتب است.
     * evenOdd=false یعنی قاعدهٔ «غیرصفر» (مناسب فونت‌ها و SVG)؛ true یعنی زوج‌فرد.
     */
    fun fill(paths: List<LPath>, intervalIn: Float, angleDeg: Float, evenOdd: Boolean): List<HLine> {
        val out = ArrayList<HLine>()
        var interval = intervalIn.coerceAtLeast(0.01f)
        val th = Math.toRadians(angleDeg.toDouble())
        val c = cos(th).toFloat()
        val s = sin(th).toFloat()
        // مختصات چرخیده: u = x·c + y·s ، v = −x·s + y·c
        var vmin = Float.MAX_VALUE
        var vmax = -Float.MAX_VALUE
        var any = false
        for (p in paths) {
            if (!p.closed || p.count < 3) continue
            for (i in 0 until p.count) {
                val v = -p.x(i) * s + p.y(i) * c
                if (v < vmin) vmin = v
                if (v > vmax) vmax = v
                any = true
            }
        }
        if (!any || vmax - vmin < 1e-4f) return out
        var rows = ceil(((vmax - vmin) / interval).toDouble()).toInt()
        if (rows > 20000) {
            interval = (vmax - vmin) / 20000f
            rows = 20000
        }
        if (rows < 1) rows = 1
        val base = vmin + interval / 2f
        val us = arrayOfNulls<FloatList>(rows)
        val ds = arrayOfNulls<FloatList>(rows)
        for (p in paths) {
            val n = p.count
            if (!p.closed || n < 3) continue
            for (i in 0 until n) {
                val j = (i + 1) % n
                val x0 = p.x(i)
                val y0 = p.y(i)
                val x1 = p.x(j)
                val y1 = p.y(j)
                val u0 = x0 * c + y0 * s
                val v0 = -x0 * s + y0 * c
                val u1 = x1 * c + y1 * s
                val v1 = -x1 * s + y1 * c
                if (v0 == v1) continue
                val dir = if (v1 > v0) 1f else -1f
                val vlo = min(v0, v1)
                val vhi = max(v0, v1)
                var k = ceil(((vlo - base) / interval).toDouble()).toInt()
                if (k < 0) k = 0
                while (k < rows) {
                    val v = base + k * interval
                    if (v >= vhi) break
                    if (v >= vlo) {
                        val u = u0 + (v - v0) * (u1 - u0) / (v1 - v0)
                        var lu = us[k]
                        if (lu == null) { lu = FloatList(8); us[k] = lu }
                        var ld = ds[k]
                        if (ld == null) { ld = FloatList(8); ds[k] = ld }
                        lu.add(u)
                        ld.add(dir)
                    }
                    k++
                }
            }
        }
        for (k in 0 until rows) {
            val lu = us[k] ?: continue
            val ld = ds[k] ?: continue
            val m = lu.n
            if (m < 2) continue
            val u = FloatArray(m) { lu.get(it) }
            val d = FloatArray(m) { ld.get(it) }
            // مرتب‌سازی درجی (تعداد برخورد در هر ردیف کم است)
            for (i in 1 until m) {
                val ku = u[i]
                val kd = d[i]
                var j = i - 1
                while (j >= 0 && u[j] > ku) { u[j + 1] = u[j]; d[j + 1] = d[j]; j-- }
                u[j + 1] = ku
                d[j + 1] = kd
            }
            val v = base + k * interval
            var wind = 0
            var segStart = 0f
            for (i in 0 until m) {
                val before = wind
                if (evenOdd) {
                    wind = if (wind == 0) 1 else 0
                } else {
                    wind += d[i].toInt()
                }
                if (before == 0 && wind != 0) {
                    segStart = u[i]
                } else if (before != 0 && wind == 0) {
                    val ua = segStart
                    val ub = u[i]
                    if (ub - ua >= 0.005f) {
                        out.add(HLine(k, ua * c - v * s, ua * s + v * c, ub * c - v * s, ub * s + v * c))
                    }
                }
            }
        }
        return out
    }
}

// =====================================================================================
//  ردیابی خط دور تصویر (باینری ← مسیر برداری)
// =====================================================================================

object LTrace {

    /**
     * mask: true = نقطهٔ «داخل». هر ناحیهٔ متصل به یک یا چند مسیر بسته تبدیل می‌شود.
     * pixelMm اندازهٔ هر نقطه؛ (ox, oy) گوشهٔ بالا-چپ تصویر.
     */
    fun trace(mask: BooleanArray, w: Int, h: Int, pixelMm: Float, ox: Float, oy: Float, minAreaPx: Int, tolPx: Float): List<LPath> {
        val vw = w + 1
        val total = vw * (h + 1)
        val out1 = IntArray(total) { -1 }
        val out2 = IntArray(total) { -1 }
        fun addEdge(a: Int, b: Int) {
            if (out1[a] < 0) out1[a] = b else out2[a] = b
        }
        for (y in 0 until h) {
            for (x in 0 until w) {
                if (!mask[y * w + x]) continue
                if (y == 0 || !mask[(y - 1) * w + x]) addEdge(y * vw + x, y * vw + x + 1)
                if (x == w - 1 || !mask[y * w + x + 1]) addEdge(y * vw + x + 1, (y + 1) * vw + x + 1)
                if (y == h - 1 || !mask[(y + 1) * w + x]) addEdge((y + 1) * vw + x + 1, (y + 1) * vw + x)
                if (x == 0 || !mask[y * w + x - 1]) addEdge((y + 1) * vw + x, y * vw + x)
            }
        }
        val loops = ArrayList<LPath>()
        val limit = total * 2 + 16
        for (start in 0 until total) {
            while (out1[start] >= 0 || out2[start] >= 0) {
                val pts = FloatList(64)
                var cur = start
                var guard = 0
                do {
                    val nxt: Int
                    if (out1[cur] >= 0) {
                        nxt = out1[cur]
                        out1[cur] = -1
                    } else {
                        nxt = out2[cur]
                        out2[cur] = -1
                    }
                    if (nxt < 0) break
                    pts.add((cur % vw).toFloat())
                    pts.add((cur / vw).toFloat())
                    cur = nxt
                    guard++
                } while (cur != start && guard < limit)
                if (pts.n < 8) continue
                var lp = LPath(pts.toArray(), true)
                if (abs(LGeo.signedArea(lp)) < minAreaPx) continue
                lp = LGeo.simplify(lp, tolPx)
                if (lp.count < 3) continue
                val a = FloatArray(lp.xy.size)
                for (i in 0 until lp.count) {
                    a[2 * i] = ox + lp.x(i) * pixelMm
                    a[2 * i + 1] = oy + lp.y(i) * pixelMm
                }
                loops.add(LPath(a, true))
            }
        }
        return loops
    }
}

// =====================================================================================
//  برش مش سه‌بعدی با یک صفحهٔ افقی (برای برش لایه‌ای از ورق)
// =====================================================================================

object LMeshSlice {

    private fun key(x: Float, y: Float): Long {
        val q = 1000f
        val a = Math.round(x * q).toLong()
        val b = Math.round(y * q).toLong()
        return (a shl 32) xor (b and 0xFFFFFFFFL)
    }

    /** مقطع مدل در ارتفاع z (واحد مدل). خروجی مسیرهای بسته (و در صورت خرابی مش، باز). */
    fun slice(tris: FloatArray, z: Float): List<LPath> {
        val nt = tris.size / 9
        val sx0 = FloatList(1024)
        val sy0 = FloatList(1024)
        val sx1 = FloatList(1024)
        val sy1 = FloatList(1024)
        val ip = FloatArray(4)
        for (t in 0 until nt) {
            val o = t * 9
            var cnt = 0
            for (e in 0 until 3) {
                val i0 = o + e * 3
                val i1 = o + ((e + 1) % 3) * 3
                var ax = tris[i0]
                var ay = tris[i0 + 1]
                var az = tris[i0 + 2]
                var bx = tris[i1]
                var by = tris[i1 + 1]
                var bz = tris[i1 + 2]
                val aUp = az >= z
                val bUp = bz >= z
                if (aUp == bUp) continue
                // ترتیب ثابت دو سر یال تا یال مشترک دو مثلث دقیقاً یک نقطه بدهد
                val swap = az > bz || (az == bz && (ax > bx || (ax == bx && ay > by)))
                if (swap) {
                    val tx = ax; ax = bx; bx = tx
                    val ty = ay; ay = by; by = ty
                    val tz = az; az = bz; bz = tz
                }
                val k = (z - az) / (bz - az)
                if (cnt < 2) {
                    ip[cnt * 2] = ax + (bx - ax) * k
                    ip[cnt * 2 + 1] = ay + (by - ay) * k
                }
                cnt++
            }
            if (cnt == 2) {
                if (abs(ip[0] - ip[2]) < 1e-6f && abs(ip[1] - ip[3]) < 1e-6f) continue
                sx0.add(ip[0]); sy0.add(ip[1]); sx1.add(ip[2]); sy1.add(ip[3])
            }
        }
        val m = sx0.n
        val map = HashMap<Long, ArrayList<Int>>()
        for (i in 0 until m) {
            map.getOrPut(key(sx0.get(i), sy0.get(i))) { ArrayList() }.add(i * 2)
            map.getOrPut(key(sx1.get(i), sy1.get(i))) { ArrayList() }.add(i * 2 + 1)
        }
        val used = BooleanArray(m)
        val loops = ArrayList<LPath>()
        for (s in 0 until m) {
            if (used[s]) continue
            used[s] = true
            val pts = FloatList(64)
            pts.add(sx0.get(s)); pts.add(sy0.get(s))
            pts.add(sx1.get(s)); pts.add(sy1.get(s))
            val startKey = key(sx0.get(s), sy0.get(s))
            var curKey = key(sx1.get(s), sy1.get(s))
            var closed = curKey == startKey
            var guard = 0
            while (!closed && guard < m + 8) {
                guard++
                val lst = map[curKey] ?: break
                var found = -1
                for (code in lst) {
                    if (!used[code / 2]) { found = code; break }
                }
                if (found < 0) break
                val id = found / 2
                used[id] = true
                val nx: Float
                val ny: Float
                if (found % 2 == 0) { nx = sx1.get(id); ny = sy1.get(id) } else { nx = sx0.get(id); ny = sy0.get(id) }
                pts.add(nx); pts.add(ny)
                curKey = key(nx, ny)
                if (curKey == startKey) closed = true
            }
            val lp = LGeo.make(pts, closed)
            if (lp.count >= 3 || (!closed && lp.count >= 2)) loops.add(lp)
        }
        return loops
    }
}

// =====================================================================================
//  فونت ساده‌ی ۷ قسمتی برای برچسب‌های عددی (تست متریال و شمارهٔ لایه‌ها)
// =====================================================================================

object LDigits {
    // بیت‌ها: a=1 بالا، b=2 بالا-راست، c=4 پایین-راست، d=8 پایین، e=16 پایین-چپ، f=32 بالا-چپ، g=64 وسط
    private fun mask(ch: Char): Int = when (ch) {
        '0' -> 1 + 2 + 4 + 8 + 16 + 32
        '1' -> 2 + 4
        '2' -> 1 + 2 + 64 + 16 + 8
        '3' -> 1 + 2 + 64 + 4 + 8
        '4' -> 32 + 64 + 2 + 4
        '5' -> 1 + 32 + 64 + 4 + 8
        '6' -> 1 + 32 + 64 + 16 + 4 + 8
        '7' -> 1 + 2 + 4
        '8' -> 127
        '9' -> 1 + 2 + 4 + 8 + 32 + 64
        '-' -> 64
        else -> 0
    }

    fun advance(h: Float): Float = h * 0.75f

    fun width(s: String, h: Float): Float = if (s.isEmpty()) 0f else advance(h) * (s.length - 1) + h * 0.5f

    /** رشتهٔ عددی را با ارتفاع h از نقطهٔ بالا-چپ (x, y) به‌صورت چندخطی‌های باز می‌سازد. */
    fun text(s: String, h: Float, x: Float, y: Float): List<LPath> {
        val out = ArrayList<LPath>()
        val w = h * 0.5f
        val m = h / 2f
        var cx = x
        for (ch in s) {
            val k = mask(ch)
            if (ch == '.') {
                out.add(LPath(floatArrayOf(cx + w * 0.4f, y + h, cx + w * 0.4f, y + h - h * 0.05f), false))
            }
            if (k and 1 != 0) out.add(LPath(floatArrayOf(cx, y, cx + w, y), false))
            if (k and 2 != 0) out.add(LPath(floatArrayOf(cx + w, y, cx + w, y + m), false))
            if (k and 4 != 0) out.add(LPath(floatArrayOf(cx + w, y + m, cx + w, y + h), false))
            if (k and 8 != 0) out.add(LPath(floatArrayOf(cx, y + h, cx + w, y + h), false))
            if (k and 16 != 0) out.add(LPath(floatArrayOf(cx, y + m, cx, y + h), false))
            if (k and 32 != 0) out.add(LPath(floatArrayOf(cx, y, cx, y + m), false))
            if (k and 64 != 0) out.add(LPath(floatArrayOf(cx, y + m, cx + w, y + m), false))
            cx += advance(h)
        }
        return out
    }
}
