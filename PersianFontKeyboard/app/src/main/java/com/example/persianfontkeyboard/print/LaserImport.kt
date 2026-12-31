package com.example.persianfontkeyboard.print

import com.example.persianfontkeyboard.AppLang
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * خواندن فایل‌های برداری (SVG، DXF) و G-code آماده. همه بدون وابستگی به Android هستند.
 * مختصات خروجی بر حسب میلی‌متر و در فضای طراحی (y به پایین) است.
 */

// =====================================================================================
//  SVG
// =====================================================================================

object LSvg {
    class Result(val paths: List<LPath>, val warnings: List<String>)

    private const val PX = 25.4 / 96.0
    private val NUM_RE = Regex("[-+]?(?:\\d*\\.\\d+|\\d+\\.?)(?:[eE][-+]?\\d+)?")
    private val SKIP_TAGS = setOf("defs", "clippath", "mask", "symbol", "marker", "pattern", "metadata", "title", "desc", "style", "script", "filter", "lineargradient", "radialgradient")

    private fun id(): DoubleArray = doubleArrayOf(1.0, 0.0, 0.0, 1.0, 0.0, 0.0)

    private fun mul(p: DoubleArray, q: DoubleArray): DoubleArray = doubleArrayOf(
        p[0] * q[0] + p[2] * q[1],
        p[1] * q[0] + p[3] * q[1],
        p[0] * q[2] + p[2] * q[3],
        p[1] * q[2] + p[3] * q[3],
        p[0] * q[4] + p[2] * q[5] + p[4],
        p[1] * q[4] + p[3] * q[5] + p[5]
    )

    private fun nums(s: String): DoubleArray {
        val l = ArrayList<Double>()
        for (m in NUM_RE.findAll(s)) {
            val v = m.value.toDoubleOrNull()
            if (v != null) l.add(v)
        }
        return l.toDoubleArray()
    }

    private fun numOf(s: String?, def: Float): Float {
        if (s == null) return def
        val m = Regex("^\\s*[-+]?(?:\\d*\\.\\d+|\\d+\\.?)(?:[eE][-+]?\\d+)?").find(s) ?: return def
        return m.value.trim().toFloatOrNull() ?: def
    }

    private fun lenMm(s: String?): Double? {
        if (s == null) return null
        val t = s.trim().lowercase(Locale.US)
        if (t.isEmpty() || t.endsWith("%")) return null
        val v = numOf(t, Float.NaN)
        if (v.isNaN()) return null
        return when {
            t.endsWith("mm") -> v.toDouble()
            t.endsWith("cm") -> v * 10.0
            t.endsWith("in") -> v * 25.4
            t.endsWith("pt") -> v * 25.4 / 72.0
            t.endsWith("pc") -> v * 25.4 / 6.0
            else -> v * PX
        }
    }

    private fun parseTransform(t: String?): DoubleArray {
        var m = id()
        if (t == null) return m
        val re = Regex("(matrix|translate|scale|rotate|skewX|skewY)\\s*\\(([^)]*)\\)")
        for (mt in re.findAll(t)) {
            val a = nums(mt.groupValues[2])
            val tm: DoubleArray = when (mt.groupValues[1]) {
                "matrix" -> if (a.size >= 6) doubleArrayOf(a[0], a[1], a[2], a[3], a[4], a[5]) else id()
                "translate" -> doubleArrayOf(1.0, 0.0, 0.0, 1.0, if (a.isNotEmpty()) a[0] else 0.0, if (a.size > 1) a[1] else 0.0)
                "scale" -> {
                    val sx = if (a.isNotEmpty()) a[0] else 1.0
                    val sy = if (a.size > 1) a[1] else sx
                    doubleArrayOf(sx, 0.0, 0.0, sy, 0.0, 0.0)
                }
                "rotate" -> {
                    val r = Math.toRadians(if (a.isNotEmpty()) a[0] else 0.0)
                    val cx = if (a.size >= 3) a[1] else 0.0
                    val cy = if (a.size >= 3) a[2] else 0.0
                    val c = Math.cos(r)
                    val s = Math.sin(r)
                    doubleArrayOf(c, s, -s, c, cx - c * cx + s * cy, cy - s * cx - c * cy)
                }
                "skewX" -> doubleArrayOf(1.0, 0.0, Math.tan(Math.toRadians(if (a.isNotEmpty()) a[0] else 0.0)), 1.0, 0.0, 0.0)
                else -> doubleArrayOf(1.0, Math.tan(Math.toRadians(if (a.isNotEmpty()) a[0] else 0.0)), 0.0, 1.0, 0.0, 0.0)
            }
            m = mul(m, tm)
        }
        return m
    }

    private fun addPoly(m: DoubleArray, pts: FloatArray, closed: Boolean, out: MutableList<LPath>) {
        val a = FloatArray(pts.size)
        for (i in 0 until pts.size / 2) {
            val x = pts[2 * i].toDouble()
            val y = pts[2 * i + 1].toDouble()
            a[2 * i] = (m[0] * x + m[2] * y + m[4]).toFloat()
            a[2 * i + 1] = (m[1] * x + m[3] * y + m[5]).toFloat()
        }
        val p = LGeo.make(a, closed)
        if (p.count >= 2) out.add(p)
    }

    fun parse(s: String): Result {
        val warnings = ArrayList<String>()
        val out = ArrayList<LPath>()
        val n = s.length
        val stack = ArrayList<DoubleArray>()
        val skipStack = ArrayList<Boolean>()
        stack.add(id())
        var skipDepth = 0
        var rootDone = false
        var warnedText = false
        var warnedUse = false
        var i = 0
        while (i < n) {
            val lt = s.indexOf('<', i)
            if (lt < 0) break
            if (s.startsWith("<!--", lt)) {
                val e = s.indexOf("-->", lt + 4)
                i = if (e < 0) n else e + 3
                continue
            }
            if (lt + 1 < n && (s[lt + 1] == '?' || s[lt + 1] == '!')) {
                val e = s.indexOf('>', lt)
                i = if (e < 0) n else e + 1
                continue
            }
            var j = lt + 1
            val closing = j < n && s[j] == '/'
            if (closing) j++
            val ns = j
            while (j < n && !s[j].isWhitespace() && s[j] != '>' && s[j] != '/') j++
            val name = s.substring(ns, j).substringAfter(':').lowercase(Locale.US)
            val attrs = HashMap<String, String>()
            var selfClose = false
            while (j < n) {
                while (j < n && s[j].isWhitespace()) j++
                if (j >= n) break
                if (s[j] == '>') { j++; break }
                if (s[j] == '/') { selfClose = true; j++; continue }
                val a0 = j
                while (j < n && s[j] != '=' && !s[j].isWhitespace() && s[j] != '>' && s[j] != '/') j++
                val an = s.substring(a0, j)
                while (j < n && s[j].isWhitespace()) j++
                if (j < n && s[j] == '=') {
                    j++
                    while (j < n && s[j].isWhitespace()) j++
                    if (j < n && (s[j] == '"' || s[j] == '\'')) {
                        val q = s[j]
                        val e = s.indexOf(q, j + 1)
                        val ev = if (e < 0) n else e
                        attrs[an] = s.substring(j + 1, ev)
                        j = if (e < 0) n else e + 1
                    } else {
                        val v0 = j
                        while (j < n && !s[j].isWhitespace() && s[j] != '>') j++
                        attrs[an] = s.substring(v0, j)
                    }
                }
            }
            i = j
            if (closing) {
                if (stack.size > 1) stack.removeAt(stack.size - 1)
                if (skipStack.isNotEmpty()) {
                    if (skipStack.removeAt(skipStack.size - 1)) skipDepth--
                }
                continue
            }
            var m = mul(stack[stack.size - 1], parseTransform(attrs["transform"]))
            if (name == "svg" && !rootDone) {
                rootDone = true
                val vb = nums(attrs["viewBox"] ?: "")
                val wMm = lenMm(attrs["width"])
                val hMm = lenMm(attrs["height"])
                val base: DoubleArray
                if (vb.size >= 4 && vb[2] > 0.0 && vb[3] > 0.0) {
                    val sx = if (wMm != null) wMm / vb[2] else PX
                    val sy = if (hMm != null) hMm / vb[3] else (if (wMm != null) sx else PX)
                    val stretch = (attrs["preserveAspectRatio"] ?: "").trim().startsWith("none")
                    base = if (stretch || wMm == null || hMm == null) {
                        doubleArrayOf(sx, 0.0, 0.0, sy, -vb[0] * sx, -vb[1] * sy)
                    } else {
                        // پیش‌فرض SVG: مقیاس یکسان و وسط‌چین، تا شکل کشیده نشود
                        val u = min(sx, sy)
                        doubleArrayOf(u, 0.0, 0.0, u, (wMm - vb[2] * u) / 2 - vb[0] * u, (hMm - vb[3] * u) / 2 - vb[1] * u)
                    }
                } else {
                    base = doubleArrayOf(PX, 0.0, 0.0, PX, 0.0, 0.0)
                }
                m = mul(m, base)
            }
            val style = (attrs["style"] ?: "").replace(" ", "").lowercase(Locale.US)
            val hidden = attrs["display"] == "none" || style.contains("display:none")
            if (skipDepth == 0 && !hidden) {
                when (name) {
                    "path" -> pathData(attrs["d"] ?: "", m, out)
                    "rect" -> {
                        val x = numOf(attrs["x"], 0f)
                        val y = numOf(attrs["y"], 0f)
                        val w = numOf(attrs["width"], 0f)
                        val h = numOf(attrs["height"], 0f)
                        val rx = numOf(attrs["rx"], 0f)
                        val ry = numOf(attrs["ry"], 0f)
                        if (w > 0f && h > 0f) {
                            val r = if (rx > 0f) rx else ry
                            val p = if (r > 0f) LGeo.roundRect(x, y, w, h, r) else LGeo.rect(x, y, w, h)
                            addPoly(m, p.xy, true, out)
                        }
                    }
                    "circle" -> {
                        val r = numOf(attrs["r"], 0f)
                        if (r > 0f) addPoly(m, LGeo.ellipse(numOf(attrs["cx"], 0f), numOf(attrs["cy"], 0f), r, r).xy, true, out)
                    }
                    "ellipse" -> {
                        val rx = numOf(attrs["rx"], 0f)
                        val ry = numOf(attrs["ry"], 0f)
                        if (rx > 0f && ry > 0f) addPoly(m, LGeo.ellipse(numOf(attrs["cx"], 0f), numOf(attrs["cy"], 0f), rx, ry).xy, true, out)
                    }
                    "line" -> addPoly(m, floatArrayOf(numOf(attrs["x1"], 0f), numOf(attrs["y1"], 0f), numOf(attrs["x2"], 0f), numOf(attrs["y2"], 0f)), false, out)
                    "polyline", "polygon" -> {
                        val v = nums(attrs["points"] ?: "")
                        val cnt = v.size / 2
                        if (cnt >= 2) {
                            val f = FloatArray(cnt * 2) { v[it].toFloat() }
                            addPoly(m, f, name == "polygon", out)
                        }
                    }
                    "text", "tspan" -> if (!warnedText) {
                        warnedText = true
                        warnings.add(AppLang.t("متن‌های SVG خوانده نمی‌شوند؛ در برنامهٔ طراحی متن را به مسیر (Convert to path) تبدیل کنید یا از منبع «متن» استفاده کنید.", "SVG text isn't read; convert the text to paths in your design app or use the “Text” source."))
                    }
                    "use", "image" -> if (!warnedUse) {
                        warnedUse = true
                        warnings.add(AppLang.t("عنصرهای use و image در SVG پشتیبانی نمی‌شوند.", "The use and image elements in SVG aren't supported."))
                    }
                }
            }
            if (!selfClose) {
                stack.add(m)
                val sk = SKIP_TAGS.contains(name) || hidden
                skipStack.add(sk)
                if (sk) skipDepth++
            }
        }
        return Result(out, warnings)
    }

    private fun pathData(d: String, m: DoubleArray, out: MutableList<LPath>) {
        val n = d.length
        var pos = 0
        fun skip() {
            while (pos < n && (d[pos].isWhitespace() || d[pos] == ',')) pos++
        }
        fun num(): Float {
            skip()
            val st = pos
            if (pos < n && (d[pos] == '-' || d[pos] == '+')) pos++
            var dot = false
            while (pos < n) {
                val c = d[pos]
                if (c.isDigit()) pos++
                else if (c == '.' && !dot) { dot = true; pos++ }
                else break
            }
            if (pos < n && (d[pos] == 'e' || d[pos] == 'E')) {
                var q = pos + 1
                if (q < n && (d[q] == '-' || d[q] == '+')) q++
                if (q < n && d[q].isDigit()) {
                    while (q < n && d[q].isDigit()) q++
                    pos = q
                }
            }
            return d.substring(st, pos).toFloatOrNull() ?: 0f
        }
        fun flag(): Int {
            skip()
            if (pos < n) {
                val c = d[pos]
                pos++
                return if (c == '1') 1 else 0
            }
            return 0
        }
        val scale = sqrt(abs(m[0] * m[3] - m[1] * m[2])).toFloat().coerceAtLeast(1e-6f)
        var cur = FloatList(64)
        var cx = 0f
        var cy = 0f
        var sx = 0f
        var sy = 0f
        var lcx = 0f
        var lcy = 0f
        var lastKind = ' '

        fun addPt(x: Float, y: Float) {
            val xd = x.toDouble()
            val yd = y.toDouble()
            cur.add((m[0] * xd + m[2] * yd + m[4]).toFloat())
            cur.add((m[1] * xd + m[3] * yd + m[5]).toFloat())
        }
        fun flush(closed: Boolean) {
            if (cur.n >= 4) {
                val p = LGeo.make(cur, closed)
                if (p.count >= 2) out.add(p)
            }
            cur = FloatList(64)
        }
        fun cubic(x0: Float, y0: Float, x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) {
            val pl = LGeo.dist(x0, y0, x1, y1) + LGeo.dist(x1, y1, x2, y2) + LGeo.dist(x2, y2, x3, y3)
            val steps = (pl * scale / 0.4f).toInt().coerceIn(4, 96)
            for (k in 1..steps) {
                val t = k.toFloat() / steps
                val u = 1f - t
                val a = u * u * u
                val b = 3f * u * u * t
                val c = 3f * u * t * t
                val e = t * t * t
                addPt(a * x0 + b * x1 + c * x2 + e * x3, a * y0 + b * y1 + c * y2 + e * y3)
            }
        }
        fun arc(x1: Float, y1: Float, rxIn: Float, ryIn: Float, phiDeg: Float, fa: Int, fs: Int, x2: Float, y2: Float) {
            var rx = abs(rxIn)
            var ry = abs(ryIn)
            if (rx < 1e-6f || ry < 1e-6f || (x1 == x2 && y1 == y2)) {
                addPt(x2, y2)
                return
            }
            val phi = Math.toRadians(phiDeg.toDouble()).toFloat()
            val cp = cos(phi)
            val sp = sin(phi)
            val dx2 = (x1 - x2) / 2f
            val dy2 = (y1 - y2) / 2f
            val x1p = cp * dx2 + sp * dy2
            val y1p = -sp * dx2 + cp * dy2
            val lam = (x1p * x1p) / (rx * rx) + (y1p * y1p) / (ry * ry)
            if (lam > 1f) {
                val sl = sqrt(lam)
                rx *= sl
                ry *= sl
            }
            val sign = if (fa == fs) -1f else 1f
            val num = rx * rx * ry * ry - rx * rx * y1p * y1p - ry * ry * x1p * x1p
            val den = rx * rx * y1p * y1p + ry * ry * x1p * x1p
            val coef = sign * sqrt(max(0f, num / den))
            val cxp = coef * (rx * y1p / ry)
            val cyp = coef * (-(ry * x1p / rx))
            val ccx = cp * cxp - sp * cyp + (x1 + x2) / 2f
            val ccy = sp * cxp + cp * cyp + (y1 + y2) / 2f
            val th1 = LGeo.angleOf(1f, 0f, (x1p - cxp) / rx, (y1p - cyp) / ry)
            var dth = LGeo.angleOf((x1p - cxp) / rx, (y1p - cyp) / ry, (-x1p - cxp) / rx, (-y1p - cyp) / ry)
            val twoPi = 6.2831853f
            if (fs == 0 && dth > 0f) dth -= twoPi
            if (fs == 1 && dth < 0f) dth += twoPi
            val nseg = ceil((abs(dth) / 1.5707963f).toDouble()).toInt().coerceAtLeast(1)
            val delta = dth / nseg
            val t = 4f / 3f * tan((delta / 4f).toDouble()).toFloat()
            var px = x1
            var py = y1
            for (k in 0 until nseg) {
                val a1 = th1 + k * delta
                val a2 = a1 + delta
                val c1x = cos(a1) - t * sin(a1)
                val c1y = sin(a1) + t * cos(a1)
                val c2x = cos(a2) + t * sin(a2)
                val c2y = sin(a2) - t * cos(a2)
                val ex = cos(a2)
                val ey = sin(a2)
                fun mx(ux: Float, uy: Float): Float = cp * rx * ux - sp * ry * uy + ccx
                fun my(ux: Float, uy: Float): Float = sp * rx * ux + cp * ry * uy + ccy
                val qx = if (k == nseg - 1) x2 else mx(ex, ey)
                val qy = if (k == nseg - 1) y2 else my(ex, ey)
                cubic(px, py, mx(c1x, c1y), my(c1x, c1y), mx(c2x, c2y), my(c2x, c2y), qx, qy)
                px = qx
                py = qy
            }
        }

        var cmd = ' '
        while (true) {
            skip()
            if (pos >= n) break
            val ch = d[pos]
            if (ch.isLetter()) {
                cmd = ch
                pos++
            } else if (cmd == ' ' || !(ch.isDigit() || ch == '-' || ch == '+' || ch == '.')) {
                // نویسهٔ ناشناخته: num() جلو نمی‌رود و حلقه بی‌پایان می‌شد
                break
            }
            val rel = cmd.isLowerCase()
            val uc = cmd.uppercaseChar()
            if (uc == 'Z') {
                flush(true)
                cx = sx
                cy = sy
                cur = FloatList(64)
                addPt(cx, cy)
                lastKind = ' '
                cmd = ' '
                continue
            }
            if (uc == 'M') {
                var x = num()
                var y = num()
                if (rel) { x += cx; y += cy }
                flush(false)
                cx = x; cy = y; sx = x; sy = y
                addPt(cx, cy)
                cmd = if (rel) 'l' else 'L'
                lastKind = ' '
                continue
            }
            if (cur.n == 0) addPt(cx, cy)
            when (uc) {
                'L' -> {
                    var x = num()
                    var y = num()
                    if (rel) { x += cx; y += cy }
                    addPt(x, y); cx = x; cy = y; lastKind = ' '
                }
                'H' -> {
                    var x = num()
                    if (rel) x += cx
                    addPt(x, cy); cx = x; lastKind = ' '
                }
                'V' -> {
                    var y = num()
                    if (rel) y += cy
                    addPt(cx, y); cy = y; lastKind = ' '
                }
                'C' -> {
                    var x1 = num(); var y1 = num(); var x2 = num(); var y2 = num(); var x = num(); var y = num()
                    if (rel) { x1 += cx; y1 += cy; x2 += cx; y2 += cy; x += cx; y += cy }
                    cubic(cx, cy, x1, y1, x2, y2, x, y)
                    lcx = x2; lcy = y2; lastKind = 'C'; cx = x; cy = y
                }
                'S' -> {
                    var x2 = num(); var y2 = num(); var x = num(); var y = num()
                    if (rel) { x2 += cx; y2 += cy; x += cx; y += cy }
                    val x1 = if (lastKind == 'C') 2f * cx - lcx else cx
                    val y1 = if (lastKind == 'C') 2f * cy - lcy else cy
                    cubic(cx, cy, x1, y1, x2, y2, x, y)
                    lcx = x2; lcy = y2; lastKind = 'C'; cx = x; cy = y
                }
                'Q' -> {
                    var qx = num(); var qy = num(); var x = num(); var y = num()
                    if (rel) { qx += cx; qy += cy; x += cx; y += cy }
                    cubic(cx, cy, cx + 2f / 3f * (qx - cx), cy + 2f / 3f * (qy - cy), x + 2f / 3f * (qx - x), y + 2f / 3f * (qy - y), x, y)
                    lcx = qx; lcy = qy; lastKind = 'Q'; cx = x; cy = y
                }
                'T' -> {
                    var x = num(); var y = num()
                    if (rel) { x += cx; y += cy }
                    val qx = if (lastKind == 'Q') 2f * cx - lcx else cx
                    val qy = if (lastKind == 'Q') 2f * cy - lcy else cy
                    cubic(cx, cy, cx + 2f / 3f * (qx - cx), cy + 2f / 3f * (qy - cy), x + 2f / 3f * (qx - x), y + 2f / 3f * (qy - y), x, y)
                    lcx = qx; lcy = qy; lastKind = 'Q'; cx = x; cy = y
                }
                'A' -> {
                    val rx = num(); val ry = num(); val rot = num()
                    val fa = flag(); val fs = flag()
                    var x = num(); var y = num()
                    if (rel) { x += cx; y += cy }
                    arc(cx, cy, rx, ry, rot, fa, fs, x, y)
                    cx = x; cy = y; lastKind = ' '
                }
                else -> break
            }
        }
        flush(false)
    }
}

// =====================================================================================
//  DXF (ASCII)
// =====================================================================================

object LDxf {
    class Result(val paths: List<LPath>, val warnings: List<String>)

    private fun bulgeArc(x0: Float, y0: Float, x1: Float, y1: Float, b: Float, out: FloatList) {
        val dx = x1 - x0
        val dy = y1 - y0
        val c = sqrt(dx * dx + dy * dy)
        if (c < 1e-6f) return
        val theta = 4f * atan2(abs(b), 1f) * (if (b < 0f) -1f else 1f)
        val h = (c / 2f) / tan((theta / 2f).toDouble()).toFloat()
        val mx = (x0 + x1) / 2f
        val my = (y0 + y1) / 2f
        val ccx = mx + (-dy / c) * h
        val ccy = my + (dx / c) * h
        val r = sqrt((x0 - ccx) * (x0 - ccx) + (y0 - ccy) * (y0 - ccy))
        val a0 = atan2(y0 - ccy, x0 - ccx)
        val n = (abs(theta) * max(r, 1f) / 0.4f).toInt().coerceIn(4, 720)
        for (i in 1 until n) {
            val t = a0 + theta * i / n
            out.add(ccx + r * cos(t))
            out.add(ccy + r * sin(t))
        }
    }

    private fun poly(xs: List<Float>, ys: List<Float>, bs: List<Float>, closed: Boolean): LPath {
        val out = FloatList(xs.size * 4)
        val n = xs.size
        for (i in 0 until n) {
            out.add(xs[i]); out.add(ys[i])
            val b = bs[i]
            val hasNext = i + 1 < n || closed
            if (b != 0f && hasNext) {
                val j = (i + 1) % n
                bulgeArc(xs[i], ys[i], xs[j], ys[j], b, out)
            }
        }
        return LGeo.make(out, closed)
    }

    fun parse(text: String): Result {
        val warnings = ArrayList<String>()
        val lines = text.split('\n')
        val cl = ArrayList<Int>()
        val vl = ArrayList<String>()
        var li = 0
        while (li + 1 < lines.size) {
            val c = lines[li].trim().toIntOrNull()
            if (c == null) { li++; continue }
            cl.add(c)
            vl.add(lines[li + 1].trim())
            li += 2
        }
        val m = cl.size
        var unit = 1.0f
        for (k in 0 until m - 1) {
            if (cl[k] == 9 && vl[k] == "\$INSUNITS" && cl[k + 1] == 70) {
                unit = when (vl[k + 1].toIntOrNull() ?: 4) {
                    1 -> 25.4f
                    2 -> 304.8f
                    5 -> 10f
                    6 -> 1000f
                    else -> 1f
                }
            }
        }
        fun g(code: Int, from: Int, to: Int): Float? {
            for (k in from until to) if (cl[k] == code) return vl[k].toFloatOrNull()
            return null
        }
        val paths = ArrayList<LPath>()
        var inEnt = false
        var pxs: ArrayList<Float>? = null
        var pys = ArrayList<Float>()
        var pbs = ArrayList<Float>()
        var pClosed = false
        var unsupported = 0
        var k = 0
        while (k < m) {
            if (cl[k] != 0) { k++; continue }
            val t = vl[k]
            var e = k + 1
            while (e < m && cl[e] != 0) e++
            val from = k + 1
            if (t == "SECTION") {
                if (from < m && cl[from] == 2 && vl[from] == "ENTITIES") inEnt = true
            } else if (t == "ENDSEC") {
                inEnt = false
            } else if (inEnt) {
                when (t) {
                    "LINE" -> {
                        val x1 = g(10, from, e); val y1 = g(20, from, e); val x2 = g(11, from, e); val y2 = g(21, from, e)
                        if (x1 != null && y1 != null && x2 != null && y2 != null) paths.add(LPath(floatArrayOf(x1, y1, x2, y2), false))
                    }
                    "CIRCLE" -> {
                        val x = g(10, from, e); val y = g(20, from, e); val r = g(40, from, e)
                        if (x != null && y != null && r != null && r > 0f) paths.add(LGeo.ellipse(x, y, r, r))
                    }
                    "ARC" -> {
                        val x = g(10, from, e); val y = g(20, from, e); val r = g(40, from, e)
                        val a0 = g(50, from, e); val a1 = g(51, from, e)
                        if (x != null && y != null && r != null && a0 != null && a1 != null && r > 0f) {
                            var sw = a1 - a0
                            if (sw <= 0f) sw += 360f
                            val o = FloatList(64)
                            LGeo.arcPoints(x, y, r, Math.toRadians(a0.toDouble()).toFloat(), Math.toRadians(sw.toDouble()).toFloat(), o, true)
                            paths.add(LGeo.make(o, false))
                        }
                    }
                    "ELLIPSE" -> {
                        val x = g(10, from, e); val y = g(20, from, e); val mx = g(11, from, e); val my = g(21, from, e)
                        val ratio = g(40, from, e); val t0 = g(41, from, e) ?: 0f; var t1 = g(42, from, e) ?: 6.2831853f
                        if (x != null && y != null && mx != null && my != null && ratio != null) {
                            val a = sqrt(mx * mx + my * my)
                            val b = a * ratio
                            val rot = atan2(my, mx)
                            if (t1 <= t0) t1 += 6.2831853f
                            val o = FloatList(256)
                            val cnt = 120
                            for (q in 0..cnt) {
                                val tt = t0 + (t1 - t0) * q / cnt
                                val ex = a * cos(tt)
                                val ey = b * sin(tt)
                                o.add(x + ex * cos(rot) - ey * sin(rot))
                                o.add(y + ex * sin(rot) + ey * cos(rot))
                            }
                            val full = abs((t1 - t0) - 6.2831853f) < 1e-3f
                            paths.add(LGeo.make(o, full))
                        }
                    }
                    "LWPOLYLINE" -> {
                        val xs = ArrayList<Float>()
                        val ys = ArrayList<Float>()
                        val bs = ArrayList<Float>()
                        for (q in from until e) {
                            when (cl[q]) {
                                10 -> { xs.add(vl[q].toFloatOrNull() ?: 0f); ys.add(0f); bs.add(0f) }
                                20 -> if (ys.isNotEmpty()) ys[ys.size - 1] = vl[q].toFloatOrNull() ?: 0f
                                42 -> if (bs.isNotEmpty()) bs[bs.size - 1] = vl[q].toFloatOrNull() ?: 0f
                            }
                        }
                        val closed = ((g(70, from, e) ?: 0f).toInt() and 1) != 0
                        if (xs.size >= 2) paths.add(poly(xs, ys, bs, closed))
                    }
                    "POLYLINE" -> {
                        pxs = ArrayList(); pys = ArrayList(); pbs = ArrayList()
                        pClosed = ((g(70, from, e) ?: 0f).toInt() and 1) != 0
                    }
                    "VERTEX" -> {
                        val lst = pxs
                        if (lst != null) {
                            lst.add(g(10, from, e) ?: 0f); pys.add(g(20, from, e) ?: 0f); pbs.add(g(42, from, e) ?: 0f)
                        }
                    }
                    "SEQEND" -> {
                        val lst = pxs
                        if (lst != null && lst.size >= 2) paths.add(poly(lst, pys, pbs, pClosed))
                        pxs = null
                    }
                    "SPLINE" -> {
                        val xs = ArrayList<Float>()
                        val ys = ArrayList<Float>()
                        val bs = ArrayList<Float>()
                        for (q in from until e) {
                            if (cl[q] == 10) { xs.add(vl[q].toFloatOrNull() ?: 0f); ys.add(0f); bs.add(0f) }
                            else if (cl[q] == 20 && ys.isNotEmpty()) ys[ys.size - 1] = vl[q].toFloatOrNull() ?: 0f
                        }
                        if (xs.size >= 2) paths.add(poly(xs, ys, bs, false))
                        warnings.add(AppLang.t("منحنی SPLINE فقط تقریبی (از روی نقاط کنترل) خوانده شد.", "A SPLINE curve was read only approximately (from its control points)."))
                    }
                    "POINT", "ATTRIB", "ATTDEF" -> {}
                    else -> unsupported++
                }
            }
            k = e
        }
        if (unsupported > 0) warnings.add(AppLang.t("$unsupported عنصر پشتیبانی‌نشده (مثل متن، هاشور یا بلوک) نادیده گرفته شد؛ آن‌ها را در برنامهٔ CAD به خطوط ساده (Explode) تبدیل کنید.", "$unsupported unsupported items (like text, hatch or blocks) were ignored; explode them to plain lines in your CAD app."))
        val out = ArrayList<LPath>(paths.size)
        // محور y در DXF رو به بالاست؛ به فضای طراحی (y به پایین) برمی‌گردانیم
        for (p in paths) out.add(LGeo.transform(p, unit, 0f, 0f, -unit, 0f, 0f))
        return Result(out, warnings.distinct())
    }
}

// =====================================================================================
//  G-code آماده: پیش‌نمایش، تخمین زمان، تغییر سرعت و توان
// =====================================================================================

object LGcode {
    class Parsed(
        val data: LaserPreviewData,
        val seconds: Double,
        val cutMm: Double,
        val rapidMm: Double,
        val lines: Int,
        val warnings: List<String>
    )

    private val WORD = Regex("([A-Za-z])\\s*([-+]?(?:\\d*\\.\\d+|\\d+\\.?))")

    private fun stripComments(line: String): String {
        var t = line
        val sc = t.indexOf(';')
        if (sc >= 0) t = t.substring(0, sc)
        while (true) {
            val a = t.indexOf('(')
            if (a < 0) break
            val b = t.indexOf(')', a)
            t = if (b < 0) t.substring(0, a) else t.substring(0, a) + " " + t.substring(b + 1)
        }
        return t
    }

    fun parse(text: String): Parsed {
        val rec = PrevRec(700000)
        val warnings = ArrayList<String>()
        var x = 0f
        var y = 0f
        var abs = true
        var unit = 1f
        var motion = 0
        var feed = 1000f
        var on = false
        var s = 0f
        var cutMm = 0.0
        var rapidMm = 0.0
        var sec = 0.0
        var count = 0
        var arcWarn = false
        for (raw in text.split('\n')) {
            val line = stripComments(raw).trim()
            if (line.isEmpty() || line.startsWith("$")) continue
            count++
            var nx: Float? = null
            var ny: Float? = null
            var ii = 0f
            var jj = 0f
            var hasMotionWord = false
            for (mt in WORD.findAll(line)) {
                val letter = mt.groupValues[1].uppercase(Locale.US)[0]
                val v = mt.groupValues[2].toFloatOrNull() ?: continue
                when (letter) {
                    'G' -> when (v.toInt()) {
                        0 -> { motion = 0; hasMotionWord = true }
                        1 -> { motion = 1; hasMotionWord = true }
                        2 -> { motion = 2; hasMotionWord = true }
                        3 -> { motion = 3; hasMotionWord = true }
                        20 -> unit = 25.4f
                        21 -> unit = 1f
                        90 -> abs = true
                        91 -> abs = false
                    }
                    'M' -> when (v.toInt()) {
                        3, 4 -> on = true
                        5 -> on = false
                    }
                    'S' -> s = v
                    'F' -> feed = v * unit
                    'X' -> nx = v * unit
                    'Y' -> ny = v * unit
                    'I' -> ii = v * unit
                    'J' -> jj = v * unit
                }
            }
            if (nx == null && ny == null) continue
            val tx = if (nx == null) x else if (abs) nx else x + nx
            val ty = if (ny == null) y else if (abs) ny else y + ny
            val powered = on && s > 0f
            val type = if (motion == 0) 0 else if (powered) 1 else 0
            if ((motion == 2 || motion == 3) && hasMotionWord || (motion == 2 || motion == 3)) {
                val cx = x + ii
                val cy = y + jj
                val r = LGeo.dist(x, y, cx, cy)
                if (r < 1e-6f) {
                    if (!arcWarn) { arcWarn = true; warnings.add(AppLang.t("قوس با فرمت R پشتیبانی نمی‌شود؛ خط مستقیم رسم شد.", "Arcs in R format aren't supported; a straight line was drawn.")) }
                    rec.add(x, y, tx, ty, type)
                    val dd = LGeo.dist(x, y, tx, ty)
                    if (type == 0) rapidMm += dd else cutMm += dd
                    sec += dd / (max(feed, 1f) / 60f)
                } else {
                    val a0 = atan2(y - cy, x - cx)
                    val a1 = atan2(ty - cy, tx - cx)
                    var sw = a1 - a0
                    if (motion == 2) {
                        if (sw >= 0f) sw -= 6.2831853f
                    } else {
                        if (sw <= 0f) sw += 6.2831853f
                    }
                    val o = FloatList(64)
                    LGeo.arcPoints(cx, cy, r, a0, sw, o, true)
                    var px = x
                    var py = y
                    for (q in 0 until o.n / 2) {
                        val qx = o.get(2 * q)
                        val qy = o.get(2 * q + 1)
                        rec.add(px, py, qx, qy, type)
                        val dd = LGeo.dist(px, py, qx, qy)
                        cutMm += dd
                        sec += dd / (max(feed, 1f) / 60f)
                        px = qx
                        py = qy
                    }
                }
            } else {
                rec.add(x, y, tx, ty, type)
                val dd = LGeo.dist(x, y, tx, ty)
                if (type == 0 && motion == 0) {
                    rapidMm += dd
                    sec += dd / (5000f / 60f)
                } else {
                    cutMm += dd
                    sec += dd / (max(feed, 1f) / 60f)
                }
            }
            x = tx
            y = ty
        }
        if (rec.truncated) warnings.add(AppLang.t("فایل خیلی بزرگ است؛ پیش‌نمایش فقط بخش اول را نشان می‌دهد.", "The file is very large; the preview shows only the first part."))
        return Parsed(rec.toData(), sec, cutMm, rapidMm, count, warnings)
    }

    /** ضریب سرعت (F) و توان (S) را روی کل فایل اعمال می‌کند. */
    fun overrides(text: String, feedPct: Int, powerPct: Int): String {
        if (feedPct == 100 && powerPct == 100) return text
        val re = Regex("(?<![A-Za-z])([FfSs])\\s*([-+]?(?:\\d*\\.\\d+|\\d+\\.?))")
        val sb = StringBuilder(text.length + 16)
        val otherS = Regex("(?i)(G0*4|M(104|109|140|190|204))(?![0-9])")
        for (raw in text.split('\n')) {
            val line = raw.trimEnd('\r')
            if (line.trimStart().startsWith("$")) { sb.append(line).append('\n'); continue }
            val sc = line.indexOf(';')
            val code = if (sc >= 0) line.substring(0, sc) else line
            val comment = if (sc >= 0) line.substring(sc) else ""
            // S در مکث (G4)، دما و شتاب، توان لیزر نیست و نباید تغییر کند
            val keepS = otherS.containsMatchIn(code)
            val repl = re.replace(code) { mr ->
                val letter = mr.groupValues[1]
                val numStr = mr.groupValues[2]
                val v = numStr.toFloatOrNull() ?: return@replace mr.value
                val isF = letter == "F" || letter == "f"
                if (!isF && keepS) return@replace mr.value
                val pct = if (isF) feedPct else powerPct
                val nv = v * pct / 100f
                val txt = if (numStr.contains('.')) String.format(Locale.US, "%.3f", nv).trimEnd('0').trimEnd('.') else Math.round(nv).toString()
                letter + txt
            }
            sb.append(repl).append(comment).append('\n')
        }
        return sb.toString()
    }
}
