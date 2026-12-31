package com.example.persianfontkeyboard.print

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import java.io.BufferedWriter
import java.io.File
import java.io.FileWriter
import java.util.BitSet
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import com.example.persianfontkeyboard.AppLang

class PreviewLayer(val z: Float, val seg: FloatArray, val type: ByteArray)

class SliceResult(
    val file: File,
    val layers: Int,
    val seconds: Double,
    val filamentMm: Double,
    val grams: Double,
    val preview: List<PreviewLayer>,
    val bedX: Float,
    val bedY: Float,
    val warnings: List<String>,
    /** زمان و فیلامنت تجمعی (mm) در پایان هر لایه — برای نمودار مصرف */
    val layerSeconds: DoubleArray,
    val layerFilamentMm: DoubleArray
)

class SliceCancelled : Exception(AppLang.t("لغو شد", "Canceled"))

/**
 * اسلایسر داخلی (ساده و قابل‌اتکا): دیواره‌ها، پرکنندهٔ خطی/شبکه‌ای، سقف و کف جامد، دورخط/لبه، پس‌کشی و Z-hop.
 * ساپورت ساده دارد (خطوط شبکه‌ای زیر بیرون‌زدگی)؛ رفت (Raft) ندارد؛ الگوهای gyroid/لانه‌زنبوری/لایتنینگ با نزدیک‌ترین الگوی خطی جایگزین می‌شوند.
 */
object Slicer3D {

    private class LayerGeo(val outlines: List<FloatArray>, val walls: List<List<FloatArray>>, val boundary: List<FloatArray>, val mask: BitSet?, val omask: BitSet?)

    // ---------------------------------------------------------------- هندسهٔ کمکی

    private fun polyArea(p: FloatArray): Float {
        var a = 0.0
        val n = p.size / 2
        for (i in 0 until n) {
            val j = (i + 1) % n
            a += p[2 * i].toDouble() * p[2 * j + 1] - p[2 * j].toDouble() * p[2 * i + 1]
        }
        return (a / 2.0).toFloat()
    }

    /** جابه‌جایی لبه‌ها به سمت چپ (داخل ماده) به اندازهٔ d؛ d منفی یعنی به بیرون. */
    private fun offsetLoop(p: FloatArray, d: Float): FloatArray? {
        val n = p.size / 2
        if (n < 3) return null
        val nx = FloatArray(n)
        val ny = FloatArray(n)
        for (i in 0 until n) {
            val j = (i + 1) % n
            val dx = p[2 * j] - p[2 * i]
            val dy = p[2 * j + 1] - p[2 * i + 1]
            val l = sqrt(dx * dx + dy * dy)
            if (l > 1e-6f) {
                nx[i] = -dy / l
                ny[i] = dx / l
            }
        }
        val out = FloatList(n * 4)
        for (i in 0 until n) {
            val pi = (i - 1 + n) % n
            val n1x = nx[pi]; val n1y = ny[pi]
            val n2x = nx[i]; val n2y = ny[i]
            val vx = p[2 * i]
            val vy = p[2 * i + 1]
            val dot = n1x * n2x + n1y * n2y
            if (1f + dot < 0.25f) {
                out.add(vx + d * n1x); out.add(vy + d * n1y)
                out.add(vx + d * n2x); out.add(vy + d * n2y)
            } else {
                val k = d / (1f + dot)
                out.add(vx + k * (n1x + n2x)); out.add(vy + k * (n1y + n2y))
            }
        }
        val res = out.toArray()
        val a0 = polyArea(p)
        val a1 = polyArea(res)
        if (a0 * a1 <= 0f || abs(a1) < 0.02f) return null
        if (a0 > 0f && d > 0f && a1 > a0) return null
        if (a0 < 0f && d > 0f && abs(a1) < abs(a0)) return null
        if (a0 > 0f && d < 0f && a1 < a0) return null
        return res
    }

    private fun crossings(loops: List<FloatArray>, y0: Float, sp: Float, rows: Int): Array<FloatList> {
        val res = Array(rows) { FloatList(8) }
        for (lp in loops) {
            val n = lp.size / 2
            for (i in 0 until n) {
                val j = (i + 1) % n
                val xa = lp[2 * i]; val ya = lp[2 * i + 1]
                val xb = lp[2 * j]; val yb = lp[2 * j + 1]
                if (ya == yb) continue
                val lo = min(ya, yb)
                val hi = max(ya, yb)
                var r0 = ceil((lo - y0) / sp).toInt()
                var r1 = ceil((hi - y0) / sp).toInt() - 1
                if (r0 < 0) r0 = 0
                if (r1 > rows - 1) r1 = rows - 1
                for (r in r0..r1) {
                    val y = y0 + r * sp
                    res[r].add(xa + (y - ya) * (xb - xa) / (yb - ya))
                }
            }
        }
        return res
    }

    private fun infillLines(boundary: List<FloatArray>, angleDeg: Float, spacing: Float): FloatArray {
        if (boundary.isEmpty() || spacing < 0.05f) return FloatArray(0)
        val th = Math.toRadians(angleDeg.toDouble())
        val c = cos(th).toFloat()
        val sn = sin(th).toFloat()
        val rot = ArrayList<FloatArray>()
        var minY = Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (lp in boundary) {
            val r = FloatArray(lp.size)
            for (i in 0 until lp.size / 2) {
                val x = lp[2 * i]
                val y = lp[2 * i + 1]
                val xr = x * c + y * sn
                val yr = -x * sn + y * c
                r[2 * i] = xr
                r[2 * i + 1] = yr
                if (yr < minY) minY = yr
                if (yr > maxY) maxY = yr
            }
            rot.add(r)
        }
        val k0 = ceil(minY / spacing).toInt()
        val k1 = floor(maxY / spacing).toInt()
        val rows = k1 - k0 + 1
        if (rows <= 0 || rows > 30000) return FloatArray(0)
        val cr = crossings(rot, k0 * spacing, spacing, rows)
        val out = FloatList(256)
        for (r in 0 until rows) {
            val arr = cr[r].toArray()
            arr.sort()
            val y = (k0 + r) * spacing
            var i = 0
            while (i + 1 < arr.size) {
                val x0 = arr[i]
                val x1 = arr[i + 1]
                if (x1 - x0 > 0.2f) {
                    out.add(x0 * c - y * sn); out.add(x0 * sn + y * c)
                    out.add(x1 * c - y * sn); out.add(x1 * sn + y * c)
                }
                i += 2
            }
        }
        return out.toArray()
    }

    private fun chainLoops(seg: FloatArray, open: IntArray): List<FloatArray> {
        val n = seg.size / 4
        fun key(x: Float, y: Float): Long = (Math.round(x * 500f).toLong() shl 32) or (Math.round(y * 500f).toLong() and 0xFFFFFFFFL)
        val map = HashMap<Long, ArrayList<Int>>(n * 2 + 4)
        for (i in 0 until n) map.getOrPut(key(seg[4 * i], seg[4 * i + 1])) { ArrayList(2) }.add(i)
        val used = BooleanArray(n)
        val loops = ArrayList<FloatArray>()
        for (i in 0 until n) {
            if (used[i]) continue
            used[i] = true
            val pts = FloatList(64)
            pts.add(seg[4 * i]); pts.add(seg[4 * i + 1])
            var ex = seg[4 * i + 2]
            var ey = seg[4 * i + 3]
            val startKey = key(seg[4 * i], seg[4 * i + 1])
            var closed = false
            var guard = 0
            while (guard++ < n + 2) {
                val k = key(ex, ey)
                if (k == startKey) { closed = true; break }
                val cand = map[k]
                var next = -1
                if (cand != null) for (c in cand) if (!used[c]) { next = c; break }
                if (next < 0) break
                used[next] = true
                pts.add(ex); pts.add(ey)
                ex = seg[4 * next + 2]
                ey = seg[4 * next + 3]
            }
            if (closed && pts.n >= 6) {
                val arr = pts.toArray()
                if (abs(polyArea(arr)) > 0.02f) loops.add(arr)
            } else {
                open[0]++
            }
        }
        return loops
    }

    // ---------------------------------------------------------------- نویسندهٔ G-code

    private class Gw(val w: BufferedWriter, val s: Print3DSettings, val lineW: Float) {
        var x = 0f
        var y = 0f
        var z = 0f
        var retracted = false
        var hopped = false
        var eTotal = 0.0
        var seconds = 0.0
        var layerH = 0.2f
        var curF = -1
        val area = Math.PI * (s.filamentDiameter / 2.0) * (s.filamentDiameter / 2.0)
        val flow = s.flowPct.coerceIn(50, 150) / 100.0
        var recSeg: FloatList? = null
        var recType: FloatList? = null
        private val sb = StringBuilder(96)

        fun num(v: Float): String {
            val r = Math.round(v * 1000f)
            val neg = r < 0
            val a = abs(r)
            val ip = a / 1000
            val fp = a % 1000
            return (if (neg) "-" else "") + ip + "." + (if (fp < 10) "00" else if (fp < 100) "0" else "") + fp
        }

        fun raw(t: String) { w.write(t); w.write("\n") }

        private fun feed(speed: Float): String {
            val f = (speed * 60f).toInt()
            return if (f != curF) { curF = f; " F$f" } else ""
        }

        fun retract() {
            if (!retracted && s.retractionMm > 0.01f) {
                curF = -1
                raw("G1 E-${num(s.retractionMm)} F${s.retractionSpeed * 60}")
                seconds += s.retractionMm / s.retractionSpeed
                retracted = true
            }
        }

        private fun unretract() {
            if (retracted) {
                curF = -1
                raw("G1 E${num(s.retractionMm)} F${s.retractionSpeed * 60}")
                seconds += s.retractionMm / s.retractionSpeed
                retracted = false
            }
        }

        fun layerChange(zNew: Float, idx: Int, h: Float) {
            retract()
            z = zNew
            layerH = h
            hopped = false
            raw(";LAYER:$idx")
            raw("G0 Z${num(zNew)}${feed(s.travelSpeed.toFloat())}")
        }

        fun travelTo(nx: Float, ny: Float) {
            val d = hypot(nx - x, ny - y)
            if (d < 0.01f) return
            if (d > 2.5f) retract()
            if (s.zHop && retracted && !hopped) {
                raw("G0 Z${num(z + 0.4f)}${feed(s.travelSpeed.toFloat())}")
                hopped = true
            }
            raw("G0 X${num(nx)} Y${num(ny)}${feed(s.travelSpeed.toFloat())}")
            seconds += d / s.travelSpeed + 0.02
            x = nx
            y = ny
        }

        fun extrudeTo(nx: Float, ny: Float, speed: Float, type: Int) {
            val d = hypot(nx - x, ny - y)
            if (d < 0.005f) return
            if (hopped) {
                raw("G0 Z${num(z)}${feed(s.travelSpeed.toFloat())}")
                hopped = false
            }
            unretract()
            val e = d * layerH * lineW * flow / area
            raw("G1 X${num(nx)} Y${num(ny)} E${num(e.toFloat())}${feed(speed)}")
            eTotal += e
            seconds += d / speed + 0.015
            recSeg?.let { r ->
                if (r.n < 4 * 9000) { r.add(x); r.add(y); r.add(nx); r.add(ny); recType?.add(type.toFloat()) }
            }
            x = nx
            y = ny
        }
    }

    // ---------------------------------------------------------------- برش اصلی

    fun slice(
        mesh: Mesh,
        s: Print3DSettings,
        out: File,
        progress: (Int, Int, String) -> Unit,
        cancelled: () -> Boolean
    ): SliceResult {
        val warnings = ArrayList<String>()
        // ---- تبدیل مدل: مقیاس، چرخش، قرارگیری وسط صفحه
        val sc = s.scalePct.coerceIn(1, 2000) / 100f
        val rad = Math.toRadians(s.rotateZ.toDouble())
        val cs = cos(rad).toFloat()
        val sn = sin(rad).toFloat()
        val tv = FloatArray(mesh.tris.size)
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var minZ = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE; var maxZ = -Float.MAX_VALUE
        var i = 0
        while (i < tv.size) {
            val x = mesh.tris[i] * sc
            val y = mesh.tris[i + 1] * sc
            val z = mesh.tris[i + 2] * sc
            val rx = x * cs - y * sn
            val ry = x * sn + y * cs
            tv[i] = rx; tv[i + 1] = ry; tv[i + 2] = z
            if (rx < minX) minX = rx
            if (ry < minY) minY = ry
            if (z < minZ) minZ = z
            if (rx > maxX) maxX = rx
            if (ry > maxY) maxY = ry
            if (z > maxZ) maxZ = z
            i += 3
        }
        val dx = s.bedX / 2f - (minX + maxX) / 2f
        val dy = s.bedY / 2f - (minY + maxY) / 2f
        val dz = -minZ
        i = 0
        while (i < tv.size) {
            tv[i] += dx; tv[i + 1] += dy; tv[i + 2] += dz
            i += 3
        }
        val bx0 = minX + dx; val bx1 = maxX + dx
        val by0 = minY + dy; val by1 = maxY + dy
        val height = maxZ - minZ
        if (bx0 < 0f || by0 < 0f || bx1 > s.bedX || by1 > s.bedY || height > s.bedZ) {
            warnings.add(AppLang.t("مدل از صفحهٔ چاپگر بیرون می‌زند؛ مقیاس را کم کنید.", "The model goes beyond the printer bed; reduce the scale."))
        }

        // لبه/دورخط بیرون از خود مدل چاپ می‌شود و باید جا داشته باشد
        val extra = when (s.adhesion) {
            AdhesionMode.NONE -> 0f
            AdhesionMode.SKIRT -> 3f
            else -> s.brimMm
        }
        if (extra > 0f && bx0 >= 0f && by0 >= 0f && bx1 <= s.bedX && by1 <= s.bedY &&
            (bx0 < extra || by0 < extra || bx1 > s.bedX - extra || by1 > s.bedY - extra)) {
            warnings.add(AppLang.t("لبه یا دورخط از صفحهٔ چاپگر بیرون می‌زند؛ مدل را کوچک‌تر کنید یا چسبندگی را کم کنید.", "The brim or skirt goes beyond the printer bed; scale the model down or reduce adhesion."))
        }

        val h = s.layerHeight.coerceIn(0.04f, 1.2f)
        val first = s.firstLayerHeight.coerceIn(0.05f, 1.2f)
        val lineW = s.nozzle.coerceIn(0.1f, 2f) * 1.1f
        val nL = if (height <= first) 1 else ceil((height - first) / h).toInt() + 1
        if (nL > 6000) throw IllegalStateException(AppLang.t("تعداد لایه‌ها ($nL) خیلی زیاد است؛ ارتفاع لایه را بیشتر کنید.", "The number of layers ($nL) is too high; increase the layer height."))
        fun zTop(k: Int): Float = if (k == 0) first else first + k * h
        fun thick(k: Int): Float = if (k == 0) first else h
        fun zs(k: Int): Float = zTop(k) - thick(k) / 2f
        fun kFor(z: Float): Int {
            if (z <= zs(0)) return 0
            var k = ceil((z - first) / h + 0.5f).toInt()
            if (k < 0) k = 0
            while (k > 0 && zs(k - 1) >= z) k--
            while (k < nL && zs(k) < z) k++
            return k
        }

        // ---- سطل‌بندی مثلث‌ها در لایه‌ها
        val T = tv.size / 9
        val counts = IntArray(nL + 1)
        val k0s = IntArray(T)
        val k1s = IntArray(T)
        for (t in 0 until T) {
            val z0 = tv[t * 9 + 2]; val z1 = tv[t * 9 + 5]; val z2 = tv[t * 9 + 8]
            val zmin = min(z0, min(z1, z2))
            val zmax = max(z0, max(z1, z2))
            val a = kFor(zmin)
            var b = kFor(zmax)
            if (b >= nL || zs(b) > zmax) b--
            if (b > nL - 1) b = nL - 1
            k0s[t] = a
            k1s[t] = b
            for (k in a..b) counts[k + 1]++
        }
        for (k in 0 until nL) counts[k + 1] += counts[k]
        val fillPos = counts.copyOf()
        val bucket = IntArray(counts[nL])
        for (t in 0 until T) {
            for (k in k0s[t]..k1s[t]) bucket[fillPos[k]++] = t
        }

        // ---- ناحیهٔ ماسک (برای تشخیص سقف/کف)
        val cell = 0.5f
        val mx0 = bx0 - 1f
        val my0 = by0 - 1f
        val mw = ceil((bx1 - bx0 + 2f) / cell).toInt() + 2
        val mh = ceil((by1 - by0 + 2f) / cell).toInt() + 2

        val walls = s.walls.coerceIn(0, 12)
        val geos = arrayOfNulls<LayerGeo>(nL)
        val openCount = intArrayOf(0)
        val supportOn = s.support != SupportMode.NONE

        fun fillMask(loops: List<FloatArray>): BitSet {
            val m = BitSet(mw * mh)
            if (loops.isEmpty()) return m
            val cr = crossings(loops, my0 + 0.5f * cell, cell, mh)
            for (r in 0 until mh) {
                val arr = cr[r].toArray()
                arr.sort()
                var q = 0
                while (q + 1 < arr.size) {
                    var c0 = ceil((arr[q] - mx0) / cell - 0.5f).toInt()
                    var c1 = floor((arr[q + 1] - mx0) / cell - 0.5f).toInt()
                    if (c0 < 0) c0 = 0
                    if (c1 > mw - 1) c1 = mw - 1
                    if (c1 >= c0) m.set(r * mw + c0, r * mw + c1 + 1)
                    q += 2
                }
            }
            return m
        }

        // ---- مرحلهٔ ۱: برش، حلقه‌ها، دیواره‌ها، ماسک
        for (k in 0 until nL) {
            if (cancelled()) throw SliceCancelled()
            progress(k, nL, AppLang.t("برش لایه‌ها", "Slicing layers"))
            val plane = zs(k)
            val sg = FloatList(256)
            for (q in counts[k] until counts[k + 1]) {
                val t = bucket[q]
                val o = t * 9
                val ax = tv[o]; val ay = tv[o + 1]; val az = tv[o + 2]
                val bx = tv[o + 3]; val by = tv[o + 4]; val bz = tv[o + 5]
                val cx = tv[o + 6]; val cy = tv[o + 7]; val cz = tv[o + 8]
                val ba = az < plane
                val bb = bz < plane
                val bc = cz < plane
                val below = (if (ba) 1 else 0) + (if (bb) 1 else 0) + (if (bc) 1 else 0)
                if (below == 0 || below == 3) continue
                // رأس تنها
                val lone: Int = if (below == 1) { if (ba) 0 else if (bb) 1 else 2 } else { if (!ba) 0 else if (!bb) 1 else 2 }
                val vx = floatArrayOf(ax, bx, cx)
                val vy = floatArrayOf(ay, by, cy)
                val vz = floatArrayOf(az, bz, cz)
                val o1 = (lone + 1) % 3
                val o2 = (lone + 2) % 3
                val t1 = (plane - vz[lone]) / (vz[o1] - vz[lone])
                val t2 = (plane - vz[lone]) / (vz[o2] - vz[lone])
                var p1x = vx[lone] + t1 * (vx[o1] - vx[lone])
                var p1y = vy[lone] + t1 * (vy[o1] - vy[lone])
                var p2x = vx[lone] + t2 * (vx[o2] - vx[lone])
                var p2y = vy[lone] + t2 * (vy[o2] - vy[lone])
                val ux = bx - ax; val uy = by - ay; val uz = bz - az
                val wx = cx - ax; val wy = cy - ay; val wz = cz - az
                val nxn = uy * wz - uz * wy
                val nyn = uz * wx - ux * wz
                val dirx = -nyn
                val diry = nxn
                val sx = p2x - p1x
                val sy = p2y - p1y
                if (sx * sx + sy * sy < 1e-10f) continue
                if (sx * dirx + sy * diry < 0f) {
                    val tx = p1x; val ty = p1y
                    p1x = p2x; p1y = p2y
                    p2x = tx; p2y = ty
                }
                sg.add(p1x); sg.add(p1y); sg.add(p2x); sg.add(p2y)
            }
            val outlines = chainLoops(sg.toArray(), openCount)
            val wallSets = ArrayList<List<FloatArray>>()
            val boundary = ArrayList<FloatArray>()
            for (o in outlines) {
                val ws = ArrayList<FloatArray>()
                for (j in 0 until walls) {
                    val l = offsetLoop(o, (j + 0.5f) * lineW) ?: break
                    ws.add(l)
                }
                wallSets.add(ws)
                val b = if (walls == 0) o else offsetLoop(o, walls * lineW - 0.15f * lineW)
                if (b != null) boundary.add(b)
            }
            val mask = fillMask(boundary)
            val omask = if (supportOn) fillMask(outlines) else null
            geos[k] = LayerGeo(outlines, wallSets, boundary, mask, omask)
        }
        if (openCount[0] > 0) warnings.add(AppLang.t("${openCount[0]} حلقهٔ باز در برش پیدا شد؛ مش بسته نیست. ابتدا «تعمیر مش» را بزنید.", "${openCount[0]} open loops were found in the slice; the mesh isn't closed. Tap “Repair mesh” first."))

        fun maskIn(j: Int, x: Float, y: Float): Boolean {
            if (j < 0 || j >= nL) return false
            val m = geos[j]?.mask ?: return false
            val c = ((x - mx0) / cell).toInt()
            val r = ((y - my0) / cell).toInt()
            if (c < 0 || r < 0 || c >= mw || r >= mh) return false
            return m.get(r * mw + c)
        }

        // ---- ساپورت ساده (ستون‌ها/خطوط زیر بیرون‌زدگی‌ها)
        val gapZ = 0.25f
        val supTop = FloatArray(if (supportOn) mw * mh else 0)
        val supIdx = ArrayList<Int>()
        fun occ(k: Int, c: Int, r: Int): Boolean {
            val m = geos[k]?.omask ?: return false
            for (dr in -1..1) for (dc in -1..1) {
                val cc = c + dc
                val rr = r + dr
                if (cc < 0 || rr < 0 || cc >= mw || rr >= mh) continue
                if (m.get(rr * mw + cc)) return true
            }
            return false
        }
        if (supportOn) {
            progress(0, nL, AppLang.t("تشخیص بیرون‌زدگی", "Detecting overhangs"))
            val lim = -sin(Math.toRadians(s.supportAngle.coerceIn(10, 80).toDouble())).toFloat()
            for (t in 0 until T) {
                val o = t * 9
                val ax = tv[o]; val ay = tv[o + 1]; val az = tv[o + 2]
                val bx = tv[o + 3]; val by = tv[o + 4]; val bz = tv[o + 5]
                val cx = tv[o + 6]; val cy = tv[o + 7]; val cz = tv[o + 8]
                val ux = bx - ax; val uy = by - ay; val uz = bz - az
                val wx = cx - ax; val wy = cy - ay; val wz = cz - az
                val nxn = uy * wz - uz * wy
                val nyn = uz * wx - ux * wz
                val nzn = ux * wy - uy * wx
                val len = sqrt(nxn * nxn + nyn * nyn + nzn * nzn)
                if (len < 1e-6f || nzn / len >= lim || len / 2f < 0.3f) continue
                if (max(az, max(bz, cz)) < 0.4f) continue
                val d = (by - cy) * (ax - cx) + (cx - bx) * (ay - cy)
                if (abs(d) < 1e-9f) continue
                val c0 = max(0, floor((min(ax, min(bx, cx)) - mx0) / cell).toInt())
                val c1 = min(mw - 1, ceil((max(ax, max(bx, cx)) - mx0) / cell).toInt())
                val r0 = max(0, floor((min(ay, min(by, cy)) - my0) / cell).toInt())
                val r1 = min(mh - 1, ceil((max(ay, max(by, cy)) - my0) / cell).toInt())
                for (r in r0..r1) for (c in c0..c1) {
                    val px = mx0 + (c + 0.5f) * cell
                    val py = my0 + (r + 0.5f) * cell
                    val l1 = ((by - cy) * (px - cx) + (cx - bx) * (py - cy)) / d
                    val l2 = ((cy - ay) * (px - cx) + (ax - cx) * (py - cy)) / d
                    val l3 = 1f - l1 - l2
                    if (l1 < 0f || l2 < 0f || l3 < 0f) continue
                    val z = l1 * az + l2 * bz + l3 * cz
                    if (z > supTop[r * mw + c]) supTop[r * mw + c] = z
                }
            }
            if (s.support == SupportMode.BUILD_PLATE) {
                for (idx in supTop.indices) {
                    val zt = supTop[idx]
                    if (zt <= 0f) continue
                    val c = idx % mw
                    val r = idx / mw
                    val topK = min(nL - 1, kFor(zt - gapZ))
                    var blocked = false
                    for (k in 0..topK) if (occ(k, c, r)) { blocked = true; break }
                    if (blocked) supTop[idx] = 0f
                }
            }
            for (idx in supTop.indices) if (supTop[idx] > 0f) supIdx.add(idx)
        }

        fun runs(bits: BitSet, step: Int, rowsMode: Boolean, out: FloatList) {
            if (rowsMode) {
                var r = 0
                while (r < mh) {
                    var c = 0
                    while (c < mw) {
                        if (bits.get(r * mw + c)) {
                            var c1 = c
                            while (c1 + 1 < mw && bits.get(r * mw + c1 + 1)) c1++
                            if (c1 > c) {
                                val y = my0 + (r + 0.5f) * cell
                                out.add(mx0 + c * cell + 0.1f); out.add(y); out.add(mx0 + (c1 + 1) * cell - 0.1f); out.add(y)
                            }
                            c = c1 + 1
                        } else c++
                    }
                    r += step
                }
            } else {
                var c = 0
                while (c < mw) {
                    var r = 0
                    while (r < mh) {
                        if (bits.get(r * mw + c)) {
                            var r1 = r
                            while (r1 + 1 < mh && bits.get((r1 + 1) * mw + c)) r1++
                            if (r1 > r) {
                                val x = mx0 + (c + 0.5f) * cell
                                out.add(x); out.add(my0 + r * cell + 0.1f); out.add(x); out.add(my0 + (r1 + 1) * cell - 0.1f)
                            }
                            r = r1 + 1
                        } else r++
                    }
                    c += step
                }
            }
        }

        // نوار باریکی که هیچ خط شبکه‌ای از آن رد نمی‌شود، یک خط در وسط خودش می‌گیرد
        fun thinStrips(bits: BitSet, step: Int, alongRows: Boolean, out: FloatList) {
            val extra = BitSet(mw * mh)
            val lines = if (alongRows) mw else mh
            val len = if (alongRows) mh else mw
            fun at(line: Int, p: Int) = if (alongRows) p * mw + line else line * mw + p
            for (line in 0 until lines) {
                var p = 0
                while (p < len) {
                    if (!bits.get(at(line, p))) { p++; continue }
                    var q = p
                    while (q + 1 < len && bits.get(at(line, q + 1))) q++
                    if ((p..q).none { it % step == 0 }) extra.set(at(line, (p + q) / 2))
                    p = q + 1
                }
            }
            if (!extra.isEmpty()) runs(extra, 1, alongRows, out)
        }

        fun supportSegs(k: Int, out: FloatList) {
            if (supIdx.isEmpty()) return
            val z = zTop(k)
            val normal = BitSet(mw * mh)
            val iface = BitSet(mw * mh)
            var any = false
            for (idx in supIdx) {
                val zt = supTop[idx]
                if (z >= zt - gapZ) continue
                val c = idx % mw
                val r = idx / mw
                if (occ(k, c, r)) continue
                if (zt - z < 0.7f) iface.set(idx) else normal.set(idx)
                any = true
            }
            if (!any) return
            val rowsMode = k % 2 == 0
            runs(normal, 5, rowsMode, out)
            runs(iface, 2, rowsMode, out)
            for (alongRows in booleanArrayOf(true, false)) {
                thinStrips(normal, 5, alongRows, out)
                thinStrips(iface, 2, alongRows, out)
            }
        }

        val top = s.topLayers.coerceIn(0, 30)
        val bottom = s.bottomLayers.coerceIn(0, 30)
        fun solidAt(k: Int, x: Float, y: Float): Boolean = !(maskIn(k + top, x, y) && maskIn(k - bottom, x, y))

        fun filterPieces(segs: FloatArray, wantSolid: Boolean, k: Int, out: FloatList) {
            var q = 0
            while (q + 3 < segs.size) {
                val x0 = segs[q]; val y0 = segs[q + 1]; val x1 = segs[q + 2]; val y1 = segs[q + 3]
                val len = hypot(x1 - x0, y1 - y0)
                val steps = max(1, ceil(len / 1.5f).toInt())
                var runStart = -1
                for (st in 0 until steps) {
                    val tm = (st + 0.5f) / steps
                    val ok = solidAt(k, x0 + (x1 - x0) * tm, y0 + (y1 - y0) * tm) == wantSolid
                    if (ok && runStart < 0) runStart = st
                    val last = st == steps - 1
                    if (runStart >= 0 && (!ok || last)) {
                        val endIdx = if (ok) st + 1 else st
                        val ta = runStart.toFloat() / steps
                        val tb = endIdx.toFloat() / steps
                        out.add(x0 + (x1 - x0) * ta); out.add(y0 + (y1 - y0) * ta)
                        out.add(x0 + (x1 - x0) * tb); out.add(y0 + (y1 - y0) * tb)
                        runStart = -1
                    }
                }
                q += 4
            }
        }

        // ---- مرحلهٔ ۲: ساخت G-code
        val writer = BufferedWriter(FileWriter(out), 1 shl 16)
        val g = Gw(writer, s, lineW)
        val preview = ArrayList<PreviewLayer>()
        val previewStep = max(1, nL / 300)
        val layerSec = DoubleArray(nL)
        val layerFil = DoubleArray(nL)
        try {
            fun fill(t: String): String = t.replace("{bed}", s.bedTemp.toString())
                .replace("{nozzle}", s.nozzleTemp.toString())
                .replace("{nozzle_first}", (s.nozzleTemp + 5).toString())
                .replace("{bedX}", s.bedX.toString()).replace("{bedY}", s.bedY.toString())
                .replace("{material}", s.material.name)
            g.raw(AppLang.t("; تولید شده توسط اسلایسر داخلی «دبیره ایرانی»", "; generated by the built-in slicer of “Iranian Script”"))
            g.raw(AppLang.t("; ماده: ${s.material.name}  ارتفاع لایه: $h  نازل: ${s.nozzle}  لایه‌ها: $nL", "; Material: ${s.material.name}  Layer height: $h  Nozzle: ${s.nozzle}  Layers: $nL"))
            g.raw(fill(s.startGcode))
            // ترتیب مهم است: در Marlin دستور G90 محور E را هم مطلق می‌کند، پس M83 باید بعد از آن باشد
            g.raw("G90")
            g.raw("M83")
            g.x = 70f; g.y = 10f

            val dens = (s.infillPct.coerceIn(0, 100) / 100f) * (if (s.infillPattern == InfillPattern.LIGHTNING) 0.6f else 1f)
            val outerSpeed = max(10f, s.printSpeed * 0.5f)
            val innerSpeed = max(10f, s.printSpeed * 0.7f)
            val solidSpeed = max(10f, s.printSpeed * 0.9f)

            for (k in 0 until nL) {
                if (cancelled()) throw SliceCancelled()
                progress(k, nL, AppLang.t("ساخت مسیر و G-code", "Building toolpaths and G-code"))
                val geo = geos[k]!!
                val stored = (k % previewStep == 0) || k == nL - 1
                g.recSeg = if (stored) FloatList(1024) else null
                g.recType = if (stored) FloatList(256) else null
                g.layerChange(zTop(k), k, thick(k))
                // دمای بالاتر فقط برای لایهٔ اول است
                if (k == 1 && s.startGcode.contains("{nozzle_first}")) g.raw("M104 S${s.nozzleTemp}")
                if (k == 1 && s.fanPct > 0) g.raw("M106 S${(s.fanPct * 255 / 100).coerceIn(0, 255)}")
                val firstLayer = k == 0
                fun sp(v: Float): Float = if (firstLayer) s.firstLayerSpeed.toFloat() else v

                // دورخط/لبه
                if (firstLayer && s.adhesion != AdhesionMode.NONE) {
                    for (o in geo.outlines) {
                        if (polyArea(o) <= 0f) continue
                        val loops = ArrayList<FloatArray>()
                        if (s.adhesion == AdhesionMode.SKIRT) {
                            offsetLoop(o, -3f)?.let { loops.add(it) }
                        } else {
                            val n = max(1, ceil(s.brimMm / lineW).toInt())
                            for (j in n downTo 1) offsetLoop(o, -(j - 0.5f) * lineW)?.let { loops.add(it) }
                        }
                        for (lp in loops) printLoop(g, lp, 4, sp(s.printSpeed.toFloat()))
                    }
                }

                // دیواره‌ها: نزدیک‌ترین جزیره، از داخل به بیرون
                val islands = ArrayList(geo.walls.filter { it.isNotEmpty() })
                while (islands.isNotEmpty()) {
                    var bi = 0
                    var bd = Float.MAX_VALUE
                    for ((ii, isl) in islands.withIndex()) {
                        val lp = isl[isl.size - 1]
                        for (v in 0 until lp.size / 2) {
                            val d = hypot(lp[2 * v] - g.x, lp[2 * v + 1] - g.y)
                            if (d < bd) { bd = d; bi = ii }
                        }
                    }
                    val isl = islands.removeAt(bi)
                    for (j in isl.size - 1 downTo 0) {
                        // دیوارهٔ بیرونی همیشه کامل چاپ می‌شود؛ از دیوارهٔ داخلی تکه‌های جای تنگ حذف می‌شود
                        if (j == 0) printLoop(g, isl[j], 0, sp(outerSpeed))
                        else printInnerWall(g, isl[j], geo.outlines, (j + 0.5f) * lineW * 0.9f, lineW, sp(innerSpeed))
                    }
                }

                // پرکننده
                if (geo.boundary.isNotEmpty()) {
                    val solidSeg = FloatList(256)
                    val sparseSeg = FloatList(256)
                    val solidAngle = if (k % 2 == 0) 45f else 135f
                    filterPieces(infillLines(geo.boundary, solidAngle, lineW * 0.95f), true, k, solidSeg)
                    if (dens >= 0.99f) {
                        // کاملاً پر
                    } else if (dens > 0.01f) {
                        val angles: FloatArray
                        var spacing = lineW / dens
                        when (s.infillPattern) {
                            InfillPattern.GRID -> { angles = floatArrayOf(0f, 90f); spacing *= 2f }
                            InfillPattern.TRIANGLES, InfillPattern.CUBIC -> angles = floatArrayOf((k % 3) * 60f)
                            else -> angles = floatArrayOf(if (k % 2 == 0) 45f else 135f)
                        }
                        for (a in angles) filterPieces(infillLines(geo.boundary, a, spacing), false, k, sparseSeg)
                    }
                    printSegments(g, solidSeg.toArray(), 2, sp(solidSpeed))
                    printSegments(g, sparseSeg.toArray(), 3, sp(s.printSpeed.toFloat()))
                }
                if (supportOn) {
                    val supSeg = FloatList(256)
                    supportSegs(k, supSeg)
                    printSegments(g, supSeg.toArray(), 5, sp(s.printSpeed * 0.8f))
                }
                layerSec[k] = g.seconds
                layerFil[k] = g.eTotal / g.area

                val rs = g.recSeg
                if (rs != null && rs.n > 0) {
                    val tl = g.recType!!.toArray()
                    val tb = ByteArray(tl.size) { tl[it].toInt().toByte() }
                    preview.add(PreviewLayer(zTop(k), rs.toArray(), tb))
                }
            }
            g.raw(fill(s.endGcode))
            writer.flush()
        } finally {
            try { writer.close() } catch (_: Exception) {}
        }
        val mm3 = g.eTotal * g.area
        val grams = mm3 / 1000.0 * s.material.density
        val total = g.seconds + 360.0
        if (supportOn) warnings.add(AppLang.t("ساپورت ساده ساخته شد (ستون‌های شبکه‌ای زیر بیرون‌زدگی‌ها)؛ برای مدل‌های پیچیده پیش‌نمایش لایه‌ها را با دقت ببینید.", "Simple support was built (grid columns under the overhangs); for complex models check the layer preview carefully."))
        else warnings.add(AppLang.t("ساپورت خاموش است؛ اگر مدل بیرون‌زدگی دارد، ساپورت را روشن کنید یا مدل را بچرخانید.", "Support is off; if the model has overhangs, turn support on or rotate the model."))
        if (s.infillPattern != InfillPattern.GRID && s.infillPattern != InfillPattern.LINES &&
            s.infillPattern != InfillPattern.TRIANGLES && s.infillPattern != InfillPattern.CUBIC) {
            warnings.add(AppLang.t("الگوی ${s.infillPattern.title} با الگوی خطی جایگزین شد.", "The ${s.infillPattern.title} pattern was replaced with the lines pattern."))
        }
        return SliceResult(out, nL, total, mm3 / g.area, grams, preview, s.bedX.toFloat(), s.bedY.toFloat(), warnings, layerSec, layerFil)
    }

    private fun printLoop(g: Gw, lp: FloatArray, type: Int, speed: Float) {
        val n = lp.size / 2
        if (n < 2) return
        var si = 0
        var bd = Float.MAX_VALUE
        for (v in 0 until n) {
            val d = hypot(lp[2 * v] - g.x, lp[2 * v + 1] - g.y)
            if (d < bd) { bd = d; si = v }
        }
        g.travelTo(lp[2 * si], lp[2 * si + 1])
        for (k in 1..n) {
            val v = (si + k) % n
            g.extrudeTo(lp[2 * v], lp[2 * v + 1], speed, type)
        }
    }

    /** فاصلهٔ نقطه از نزدیک‌ترین لبهٔ برش کمتر از need است؟ */
    private fun tooClose(x: Float, y: Float, outlines: List<FloatArray>, need: Float): Boolean {
        for (o in outlines) {
            val n = o.size / 2
            for (i in 0 until n) {
                val j = (i + 1) % n
                val ax = o[2 * i]; val ay = o[2 * i + 1]; val bx = o[2 * j]; val by = o[2 * j + 1]
                if ((ax < x - need && bx < x - need) || (ax > x + need && bx > x + need)) continue
                if ((ay < y - need && by < y - need) || (ay > y + need && by > y + need)) continue
                val dx = bx - ax
                val dy = by - ay
                val l2 = dx * dx + dy * dy
                val t = if (l2 > 1e-12f) (((x - ax) * dx + (y - ay) * dy) / l2).coerceIn(0f, 1f) else 0f
                if (hypot(x - ax - t * dx, y - ay - t * dy) < need) return true
            }
        }
        return false
    }

    private fun printInnerWall(g: Gw, lp: FloatArray, outlines: List<FloatArray>, need: Float, piece: Float, speed: Float) {
        val n = lp.size / 2
        if (n < 2) return
        for (v in 0 until n) {
            val w = (v + 1) % n
            val ax = lp[2 * v]; val ay = lp[2 * v + 1]
            val dx = lp[2 * w] - ax
            val dy = lp[2 * w + 1] - ay
            val steps = max(1, ceil(hypot(dx, dy) / piece).toInt())
            var start = -1
            for (i in 0..steps) {
                val ok = i < steps && !tooClose(ax + dx * (i + 0.5f) / steps, ay + dy * (i + 0.5f) / steps, outlines, need)
                if (ok && start < 0) start = i
                if (!ok && start >= 0) {
                    val sx = ax + dx * start / steps
                    val sy = ay + dy * start / steps
                    if (hypot(sx - g.x, sy - g.y) > 0.01f) g.travelTo(sx, sy)
                    g.extrudeTo(ax + dx * i / steps, ay + dy * i / steps, speed, 1)
                    start = -1
                }
            }
        }
    }

    private fun printSegments(g: Gw, segs: FloatArray, type: Int, speed: Float) {
        var q = 0
        while (q + 3 < segs.size) {
            val ax = segs[q]; val ay = segs[q + 1]; val bx = segs[q + 2]; val by = segs[q + 3]
            val da = hypot(ax - g.x, ay - g.y)
            val db = hypot(bx - g.x, by - g.y)
            if (da <= db) {
                g.travelTo(ax, ay); g.extrudeTo(bx, by, speed, type)
            } else {
                g.travelTo(bx, by); g.extrudeTo(ax, ay, speed, type)
            }
            q += 4
        }
    }
}

/** نمایش لایه‌به‌لایهٔ نتیجهٔ برش. */
class GcodePreviewView(ctx: Context) : View(ctx) {
    private var layers: List<PreviewLayer> = emptyList()
    private var bedX = 220f
    private var bedY = 220f
    private var cur = 0
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val colors = intArrayOf(
        Color.rgb(255, 120, 60),   // دیوارهٔ بیرونی
        Color.rgb(255, 200, 60),   // دیوارهٔ داخلی
        Color.rgb(90, 170, 255),   // پرکنندهٔ جامد
        Color.rgb(120, 220, 140),  // پرکنندهٔ کم‌تراکم
        Color.rgb(200, 120, 255),  // دورخط/لبه
        Color.rgb(150, 150, 160)   // ساپورت
    )

    fun setData(l: List<PreviewLayer>, bx: Float, by: Float) {
        layers = l
        bedX = bx
        bedY = by
        cur = l.size - 1
        invalidate()
    }

    fun setLayer(i: Int) {
        cur = i.coerceIn(0, max(0, layers.size - 1))
        invalidate()
    }

    fun layerCount(): Int = layers.size

    fun layerZ(i: Int): Float = if (layers.isEmpty()) 0f else layers[i.coerceIn(0, layers.size - 1)].z

    override fun onDraw(c: Canvas) {
        c.drawColor(Color.rgb(24, 26, 32))
        if (layers.isEmpty()) return
        val pad = 12f * resources.displayMetrics.density
        val sc = min((width - 2 * pad) / bedX, (height - 2 * pad) / bedY)
        val ox = (width - bedX * sc) / 2f
        val oy = (height - bedY * sc) / 2f
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1f
        p.color = Color.rgb(70, 76, 90)
        c.drawRect(ox, oy, ox + bedX * sc, oy + bedY * sc, p)
        if (cur > 0) {
            val prev = layers[cur - 1]
            p.color = Color.argb(70, 160, 160, 170)
            p.strokeWidth = max(1f, 0.4f * sc)
            var q = 0
            while (q + 3 < prev.seg.size) {
                c.drawLine(ox + prev.seg[q] * sc, oy + (bedY - prev.seg[q + 1]) * sc, ox + prev.seg[q + 2] * sc, oy + (bedY - prev.seg[q + 3]) * sc, p)
                q += 4
            }
        }
        val l = layers[cur]
        p.strokeWidth = max(1.5f, 0.45f * sc)
        var q = 0
        var idx = 0
        while (q + 3 < l.seg.size) {
            p.color = colors[l.type[idx].toInt().coerceIn(0, 5)]
            c.drawLine(ox + l.seg[q] * sc, oy + (bedY - l.seg[q + 1]) * sc, ox + l.seg[q + 2] * sc, oy + (bedY - l.seg[q + 3]) * sc, p)
            q += 4
            idx++
        }
    }
}
