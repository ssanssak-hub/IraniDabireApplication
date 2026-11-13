package com.example.persianfontkeyboard.print

import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import com.example.persianfontkeyboard.AppLang

/** گزارش سلامت مش. */
class MeshReport(
    val triangles: Int,
    val vertices: Int,
    val openEdges: Int,
    val nonManifoldEdges: Int,
    val flippedEdges: Int,
    val degenerate: Int,
    val duplicates: Int,
    val shells: Int,
    val volume: Double
) {
    val watertight: Boolean get() = openEdges == 0 && nonManifoldEdges == 0 && flippedEdges == 0

    fun describe(): String {
        val sb = StringBuilder()
        sb.append(AppLang.t("مثلث‌ها: $triangles · رأس‌ها: $vertices · تکه‌های جدا: $shells\n", "Triangles: $triangles · Vertices: $vertices · Separate shells: $shells\n"))
        sb.append(AppLang.t("لبه‌های باز (سوراخ): $openEdges\n", "Open edges (holes): $openEdges\n"))
        sb.append(AppLang.t("لبه‌های ناهنجار (بیش از دو وجه): $nonManifoldEdges\n", "Non-manifold edges (more than two faces): $nonManifoldEdges\n"))
        sb.append(AppLang.t("لبه‌های با جهت نادرست: $flippedEdges\n", "Edges with wrong direction: $flippedEdges\n"))
        sb.append(AppLang.t("مثلث‌های تباهیده: $degenerate · تکراری: $duplicates\n", "Degenerate triangles: $degenerate · duplicates: $duplicates\n"))
        sb.append(AppLang.t("حجم: ${String.format(Locale.US, "%.1f", volume / 1000.0)} cm³", "Volume: ${String.format(Locale.US, "%.1f", volume / 1000.0)} cm³") + (if (volume < 0) AppLang.t(" (منفی: جهت وجه‌ها وارونه است)", " (negative: face directions are inverted)") else ""))
        sb.append("\n")
        sb.append(if (watertight) AppLang.t("✔ مش بسته و سالم است.", "✔ The mesh is closed and healthy.") else AppLang.t("⚠ مش بسته نیست؛ ممکن است اسلایسر خروجی ناقص بدهد.", "⚠ The mesh isn't closed; the slicer may give incomplete output."))
        return sb.toString()
    }
}

class RepairResult(val mesh: Mesh, val before: MeshReport, val after: MeshReport, val log: List<String>)

/** تحلیل و تعمیر مش: جوش‌دادن رأس‌ها، حذف مثلث بد، یکدست‌کردن جهت، پر‌کردن سوراخ، حذف تکه‌های ریز. */
object MeshRepair {

    const val MAX_TRIS = 400_000

    private class Indexed(val verts: FloatArray, var tris: IntArray)

    private fun weld(m: Mesh): Indexed {
        val tol = 0.001f
        val n = m.count * 3
        val map = HashMap<Long, Int>(max(16, n / 2))
        val verts = FloatList()
        val idx = IntArray(n)
        val t = m.tris
        for (i in 0 until n) {
            val x = t[i * 3]
            val y = t[i * 3 + 1]
            val z = t[i * 3 + 2]
            val qx = Math.round((x - m.minX) / tol).toLong() and 0x1FFFFF
            val qy = Math.round((y - m.minY) / tol).toLong() and 0x1FFFFF
            val qz = Math.round((z - m.minZ) / tol).toLong() and 0x1FFFFF
            val key = (qx shl 42) or (qy shl 21) or qz
            val found = map[key]
            if (found != null) {
                idx[i] = found
            } else {
                val id = verts.n / 3
                map[key] = id
                verts.add(x); verts.add(y); verts.add(z)
                idx[i] = id
            }
        }
        return Indexed(verts.toArray(), idx)
    }

    private fun triArea2(v: FloatArray, a: Int, b: Int, c: Int): Double {
        val ux = (v[b * 3] - v[a * 3]).toDouble(); val uy = (v[b * 3 + 1] - v[a * 3 + 1]).toDouble(); val uz = (v[b * 3 + 2] - v[a * 3 + 2]).toDouble()
        val wx = (v[c * 3] - v[a * 3]).toDouble(); val wy = (v[c * 3 + 1] - v[a * 3 + 1]).toDouble(); val wz = (v[c * 3 + 2] - v[a * 3 + 2]).toDouble()
        val nx = uy * wz - uz * wy
        val ny = uz * wx - ux * wz
        val nz = ux * wy - uy * wx
        return sqrt(nx * nx + ny * ny + nz * nz)
    }

    private fun signedVolume(v: FloatArray, tris: IntArray): Double {
        var vol = 0.0
        var i = 0
        while (i < tris.size) {
            val a = tris[i]; val b = tris[i + 1]; val c = tris[i + 2]
            val ax = v[a * 3].toDouble(); val ay = v[a * 3 + 1].toDouble(); val az = v[a * 3 + 2].toDouble()
            val bx = v[b * 3].toDouble(); val by = v[b * 3 + 1].toDouble(); val bz = v[b * 3 + 2].toDouble()
            val cx = v[c * 3].toDouble(); val cy = v[c * 3 + 1].toDouble(); val cz = v[c * 3 + 2].toDouble()
            vol += (ax * (by * cz - bz * cy) - ay * (bx * cz - bz * cx) + az * (bx * cy - by * cx)) / 6.0
            i += 3
        }
        return vol
    }

    private fun find(p: IntArray, x: Int): Int {
        var r = x
        while (p[r] != r) {
            p[r] = p[p[r]]
            r = p[r]
        }
        return r
    }

    private fun shellCount(vCount: Int, tris: IntArray): Int {
        val p = IntArray(vCount) { it }
        val used = BooleanArray(vCount)
        var i = 0
        while (i < tris.size) {
            for (k in 0 until 3) used[tris[i + k]] = true
            val a = find(p, tris[i])
            val b = find(p, tris[i + 1])
            val c = find(p, tris[i + 2])
            p[b] = a
            p[find(p, c)] = a
            i += 3
        }
        var n = 0
        for (v in 0 until vCount) if (used[v] && find(p, v) == v) n++
        return n
    }

    /** تعداد لبه‌های باز/ناهنجار/وارونه. خروجی: [open, nonManifold, flipped] */
    private fun edgeStats(vCount: Int, tris: IntArray): IntArray {
        val t = tris.size / 3
        val keys = LongArray(t * 3)
        val V = vCount.toLong()
        for (i in 0 until t) {
            for (e in 0 until 3) {
                val a = tris[i * 3 + e]
                val b = tris[i * 3 + (e + 1) % 3]
                val lo = min(a, b)
                val hi = max(a, b)
                keys[i * 3 + e] = ((lo.toLong() * V + hi) shl 1) or (if (a == lo) 0L else 1L)
            }
        }
        java.util.Arrays.sort(keys)
        var open = 0
        var nm = 0
        var flipped = 0
        var i = 0
        while (i < keys.size) {
            val base = keys[i] shr 1
            var j = i
            var d1 = 0
            while (j < keys.size && (keys[j] shr 1) == base) {
                d1 += (keys[j] and 1L).toInt()
                j++
            }
            val cnt = j - i
            if (cnt == 1) open++
            else if (cnt == 2) {
                if (d1 != 1) flipped++
            } else nm++
            i = j
        }
        return intArrayOf(open, nm, flipped)
    }

    private fun report(vCount: Int, v: FloatArray, tris: IntArray, degenerate: Int, duplicates: Int): MeshReport {
        val es = edgeStats(vCount, tris)
        return MeshReport(tris.size / 3, vCount, es[0], es[1], es[2], degenerate, duplicates, shellCount(vCount, tris), signedVolume(v, tris))
    }

    /** حذف مثلث تباهیده و تکراری؛ خروجی (مثلث‌های سالم، تعداد تباهیده، تعداد تکراری). */
    private fun clean(ind: Indexed): Triple<IntArray, Int, Int> {
        val v = ind.verts
        val src = ind.tris
        val vc = v.size / 3
        val T = src.size / 3
        val keep = ArrayList<Int>(T)
        var degen = 0
        for (t in 0 until T) {
            val a = src[t * 3]; val b = src[t * 3 + 1]; val c = src[t * 3 + 2]
            if (a == b || b == c || a == c || triArea2(v, a, b, c) < 1e-9) degen++ else keep.add(t)
        }
        // تکراری‌ها
        val sortedKeys = LongArray(keep.size)
        val V = vc.toLong()
        for ((i, t) in keep.withIndex()) {
            val tri = intArrayOf(src[t * 3], src[t * 3 + 1], src[t * 3 + 2])
            tri.sort()
            sortedKeys[i] = (tri[0].toLong() * V + tri[1]) * V + tri[2]
        }
        val seen = HashSet<Long>(keep.size * 2)
        val out = IntArray(keep.size * 3)
        var n = 0
        var dups = 0
        for ((i, t) in keep.withIndex()) {
            if (!seen.add(sortedKeys[i])) { dups++; continue }
            out[n * 3] = src[t * 3]; out[n * 3 + 1] = src[t * 3 + 1]; out[n * 3 + 2] = src[t * 3 + 2]
            n++
        }
        return Triple(out.copyOf(n * 3), degen, dups)
    }

    private fun toMesh(v: FloatArray, tris: IntArray, name: String): Mesh {
        val out = FloatArray(tris.size * 3)
        for (i in tris.indices) {
            out[i * 3] = v[tris[i] * 3]
            out[i * 3 + 1] = v[tris[i] * 3 + 1]
            out[i * 3 + 2] = v[tris[i] * 3 + 2]
        }
        return Mesh(out, name)
    }

    fun analyze(m: Mesh): MeshReport {
        if (m.count > MAX_TRIS) throw IllegalStateException(AppLang.t("مدل برای تحلیل خیلی سنگین است (بیش از ${MAX_TRIS / 1000} هزار مثلث)", "The model is too heavy to analyze (over ${MAX_TRIS / 1000} thousand triangles)"))
        val ind = weld(m)
        val vc = ind.verts.size / 3
        var degen = 0
        val T = ind.tris.size / 3
        for (t in 0 until T) {
            val a = ind.tris[t * 3]; val b = ind.tris[t * 3 + 1]; val c = ind.tris[t * 3 + 2]
            if (a == b || b == c || a == c || triArea2(ind.verts, a, b, c) < 1e-9) degen++
        }
        val cl = clean(ind)
        return report(vc, ind.verts, cl.first, degen, cl.third)
    }

    /** یکدست‌کردن جهت وجه‌ها با پیمایش همسایگی؛ سپس اگر حجم هر تکه منفی بود وارونه‌اش می‌کند. */
    private fun fixOrientation(vc: Int, v: FloatArray, tris: IntArray): Int {
        val T = tris.size / 3
        if (T == 0) return 0
        val V = vc.toLong()
        val keys = LongArray(T * 3)
        for (t in 0 until T) {
            for (e in 0 until 3) {
                val a = tris[t * 3 + e]
                val b = tris[t * 3 + (e + 1) % 3]
                val lo = min(a, b)
                val hi = max(a, b)
                val base = lo.toLong() * V + hi
                keys[t * 3 + e] = (base shl 20) or (t.toLong() shl 1) or (if (a == lo) 0L else 1L)
            }
        }
        java.util.Arrays.sort(keys)
        val nbr = IntArray(T * 3) { -1 }
        val same = BooleanArray(T * 3)
        val slots = IntArray(T)
        var i = 0
        while (i < keys.size) {
            val base = keys[i] shr 20
            var j = i
            while (j < keys.size && (keys[j] shr 20) == base) j++
            if (j - i == 2) {
                val t1 = ((keys[i] shr 1) and 0x7FFFF).toInt()
                val t2 = ((keys[i + 1] shr 1) and 0x7FFFF).toInt()
                val d1 = (keys[i] and 1L).toInt()
                val d2 = (keys[i + 1] and 1L).toInt()
                if (slots[t1] < 3 && slots[t2] < 3) {
                    nbr[t1 * 3 + slots[t1]] = t2; same[t1 * 3 + slots[t1]] = (d1 == d2); slots[t1]++
                    nbr[t2 * 3 + slots[t2]] = t1; same[t2 * 3 + slots[t2]] = (d1 == d2); slots[t2]++
                }
            }
            i = j
        }
        val flip = BooleanArray(T)
        val comp = IntArray(T) { -1 }
        val queue = IntArray(T)
        var flips = 0
        var compCount = 0
        for (s in 0 until T) {
            if (comp[s] != -1) continue
            var qh = 0
            var qt = 0
            queue[qt++] = s
            comp[s] = compCount
            while (qh < qt) {
                val t = queue[qh++]
                for (k in 0 until 3) {
                    val n = nbr[t * 3 + k]
                    if (n < 0 || comp[n] != -1) continue
                    flip[n] = if (same[t * 3 + k]) !flip[t] else flip[t]
                    comp[n] = compCount
                    queue[qt++] = n
                }
            }
            compCount++
        }
        for (t in 0 until T) {
            if (flip[t]) {
                val b = tris[t * 3 + 1]
                tris[t * 3 + 1] = tris[t * 3 + 2]
                tris[t * 3 + 2] = b
                flips++
            }
        }
        // حجم هر تکه
        val vol = DoubleArray(compCount)
        for (t in 0 until T) {
            val a = tris[t * 3]; val b = tris[t * 3 + 1]; val c = tris[t * 3 + 2]
            val ax = v[a * 3].toDouble(); val ay = v[a * 3 + 1].toDouble(); val az = v[a * 3 + 2].toDouble()
            val bx = v[b * 3].toDouble(); val by = v[b * 3 + 1].toDouble(); val bz = v[b * 3 + 2].toDouble()
            val cx = v[c * 3].toDouble(); val cy = v[c * 3 + 1].toDouble(); val cz = v[c * 3 + 2].toDouble()
            vol[comp[t]] += (ax * (by * cz - bz * cy) - ay * (bx * cz - bz * cx) + az * (bx * cy - by * cx)) / 6.0
        }
        for (t in 0 until T) {
            if (vol[comp[t]] < 0) {
                val b = tris[t * 3 + 1]
                tris[t * 3 + 1] = tris[t * 3 + 2]
                tris[t * 3 + 2] = b
            }
        }
        return flips
    }

    /** سوراخ‌ها را با مثلث‌های بادبزنی از مرکز پر می‌کند. خروجی: (مثلث‌های جدید، تعداد سوراخ). */
    private fun fillHoles(vList: FloatList, tris: IntArray): Pair<IntArray, Int> {
        val T = tris.size / 3
        val vc = vList.n / 3
        val V = vc.toLong()
        val keys = LongArray(T * 3)
        for (t in 0 until T) {
            for (e in 0 until 3) {
                val a = tris[t * 3 + e]
                val b = tris[t * 3 + (e + 1) % 3]
                val lo = min(a, b)
                val hi = max(a, b)
                keys[t * 3 + e] = ((lo.toLong() * V + hi) shl 1) or (if (a == lo) 0L else 1L)
            }
        }
        // لبه‌های تکی (باز) را با جهت اصلی جمع می‌کنیم
        val sorted = keys.copyOf()
        java.util.Arrays.sort(sorted)
        val openBase = HashSet<Long>()
        var i = 0
        while (i < sorted.size) {
            val base = sorted[i] shr 1
            var j = i
            while (j < sorted.size && (sorted[j] shr 1) == base) j++
            if (j - i == 1) openBase.add(base)
            i = j
        }
        if (openBase.isEmpty()) return Pair(tris, 0)
        val next = HashMap<Int, ArrayList<Int>>()
        for (t in 0 until T) {
            for (e in 0 until 3) {
                val a = tris[t * 3 + e]
                val b = tris[t * 3 + (e + 1) % 3]
                val base = min(a, b).toLong() * V + max(a, b)
                if (openBase.contains(base)) next.getOrPut(a) { ArrayList() }.add(b)
            }
        }
        val added = ArrayList<Int>()
        var holes = 0
        for (startKey in ArrayList(next.keys)) {
            while (true) {
                val list = next[startKey] ?: break
                if (list.isEmpty()) break
                val loop = ArrayList<Int>()
                var cur = startKey
                var ok = false
                while (loop.size <= 2000) {
                    val l = next[cur]
                    if (l == null || l.isEmpty()) break
                    val nx = l.removeAt(l.size - 1)
                    loop.add(cur)
                    cur = nx
                    if (cur == startKey) { ok = true; break }
                }
                if (!ok || loop.size < 3) break
                var cx = 0f; var cy = 0f; var cz = 0f
                for (vi in loop) { cx += vList.get(vi * 3); cy += vList.get(vi * 3 + 1); cz += vList.get(vi * 3 + 2) }
                cx /= loop.size; cy /= loop.size; cz /= loop.size
                val c = vList.n / 3
                vList.add(cx); vList.add(cy); vList.add(cz)
                for (k in loop.indices) {
                    val a = loop[k]
                    val b = loop[(k + 1) % loop.size]
                    added.add(b); added.add(a); added.add(c)
                }
                holes++
            }
        }
        val out = IntArray(tris.size + added.size)
        System.arraycopy(tris, 0, out, 0, tris.size)
        for (k in added.indices) out[tris.size + k] = added[k]
        return Pair(out, holes)
    }

    private fun removeSmallShells(vc: Int, tris: IntArray): Pair<IntArray, Int> {
        val p = IntArray(vc) { it }
        var i = 0
        while (i < tris.size) {
            val a = find(p, tris[i])
            p[find(p, tris[i + 1])] = a
            p[find(p, tris[i + 2])] = a
            i += 3
        }
        val count = HashMap<Int, Int>()
        i = 0
        while (i < tris.size) {
            val r = find(p, tris[i])
            count[r] = (count[r] ?: 0) + 1
            i += 3
        }
        var biggest = 0
        for (c in count.values) if (c > biggest) biggest = c
        val limit = max(20, biggest / 200)
        val out = IntArray(tris.size)
        var n = 0
        var removed = 0
        val gone = HashSet<Int>()
        i = 0
        while (i < tris.size) {
            val r = find(p, tris[i])
            if ((count[r] ?: 0) < limit && (count[r] ?: 0) < biggest) {
                if (gone.add(r)) removed++
            } else {
                out[n++] = tris[i]; out[n++] = tris[i + 1]; out[n++] = tris[i + 2]
            }
            i += 3
        }
        return Pair(out.copyOf(n), removed)
    }

    fun repair(m: Mesh, removeTinyShells: Boolean): RepairResult {
        if (m.count > MAX_TRIS) throw IllegalStateException(AppLang.t("مدل برای تعمیر خیلی سنگین است (بیش از ${MAX_TRIS / 1000} هزار مثلث)", "The model is too heavy to repair (over ${MAX_TRIS / 1000} thousand triangles)"))
        val log = ArrayList<String>()
        val ind = weld(m)
        val before = analyze(m)
        val cl = clean(ind)
        var tris = cl.first
        if (cl.second > 0) log.add(AppLang.t("${cl.second} مثلث تباهیده حذف شد", "${cl.second} degenerate triangles removed"))
        if (cl.third > 0) log.add(AppLang.t("${cl.third} مثلث تکراری حذف شد", "${cl.third} duplicate triangles removed"))
        val vl = FloatList()
        for (x in ind.verts) vl.add(x)
        val flips = fixOrientation(vl.n / 3, vl.toArray(), tris)
        if (flips > 0) log.add(AppLang.t("جهت $flips مثلث اصلاح شد", "The direction of $flips triangles was fixed"))
        val filled = fillHoles(vl, tris)
        tris = filled.first
        if (filled.second > 0) log.add(AppLang.t("${filled.second} سوراخ پر شد", "${filled.second} holes filled"))
        // بعد از پر کردن دوباره جهت‌ها را یکدست می‌کنیم
        val verts = vl.toArray()
        fixOrientation(verts.size / 3, verts, tris)
        if (removeTinyShells) {
            val rs = removeSmallShells(verts.size / 3, tris)
            tris = rs.first
            if (rs.second > 0) log.add(AppLang.t("${rs.second} تکهٔ ریز و جدا حذف شد", "${rs.second} tiny separate pieces removed"))
        }
        if (log.isEmpty()) log.add(AppLang.t("نیازی به تعمیر نبود", "No repair was needed"))
        val out = toMesh(verts, tris, m.name)
        return RepairResult(out, before, analyze(out), log)
    }
}
