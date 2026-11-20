package com.example.persianfontkeyboard.handwriting

import com.example.persianfontkeyboard.DesignStroke
import com.example.persianfontkeyboard.stylus.InkPoint
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * یک ضربهٔ قلم به‌صورت «شکل برداری».
 * [pts] = x و y پشت‌سرهم (فضای واحد: ضلع بلندتر دست‌خط = ۱۰۰۰)، [width] = ضخامت در همان فضا.
 */
class HwStroke(val color: Int, val width: Float, val pts: FloatArray) {
    val pointCount: Int get() = pts.size / 2
}

/**
 * دست‌خطِ اسکن‌شدهٔ یک واژه: فقط مسیر ضربه‌ها (نه عکس). به همین دلیل در هر اندازه‌ای تیز کشیده می‌شود،
 * با رنگ تم برنامه هماهنگ می‌شود و حجم آن چند کیلوبایت است.
 */
class HandwritingShape(val w: Float, val h: Float, val strokes: List<HwStroke>) {
    val isEmpty: Boolean get() = strokes.isEmpty() || w <= 0f || h <= 0f
    val pointCount: Int get() = strokes.sumOf { it.pointCount }
}

/** تبدیل بین بوم طراحی آزاد، شکل برداری و متن فشردهٔ JSON (برای دیتابیس و فایربیس). */
object HandwritingCodec {

    const val UNITS = 1000f
    private const val VERSION = 1
    private const val MIN_WIDTH = 4f
    private const val MAX_WIDTH = 60f
    private const val MAX_JSON_CHARS = 58_000

    // ---------------------------------------------------------------- JSON

    fun encode(s: HandwritingShape): String {
        val root = JSONObject()
        root.put("v", VERSION)
        root.put("w", s.w.roundToInt())
        root.put("h", s.h.roundToInt())
        val arr = JSONArray()
        for (st in s.strokes) {
            val o = JSONObject()
            o.put("c", st.color)
            o.put("k", st.width.roundToInt().coerceAtLeast(1))
            val p = JSONArray()
            for (v in st.pts) p.put(v.roundToInt())
            o.put("p", p)
            arr.put(o)
        }
        root.put("s", arr)
        return root.toString()
    }

    fun decode(text: String?): HandwritingShape? {
        if (text.isNullOrBlank()) return null
        return try {
            val root = JSONObject(text)
            val w = root.optDouble("w", 0.0).toFloat()
            val h = root.optDouble("h", 0.0).toFloat()
            val arr = root.optJSONArray("s") ?: return null
            val list = ArrayList<HwStroke>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val p = o.optJSONArray("p") ?: continue
                val n = p.length() / 2
                if (n < 1) continue
                val pts = FloatArray(n * 2)
                for (j in 0 until n * 2) pts[j] = p.optDouble(j, 0.0).toFloat()
                list.add(HwStroke(o.optInt("c", 0xFF000000.toInt()), o.optDouble("k", 14.0).toFloat(), pts))
            }
            if (list.isEmpty() || w <= 0f || h <= 0f) null else HandwritingShape(w, h, list)
        } catch (_: Exception) {
            null
        }
    }

    // ---------------------------------------------------------------- ورودی از طراحی آزاد

    /** ضربه‌های خام (مختصات پیکسلی بوم) پیش از اسکن. */
    private class Raw(
        val color: Int,
        val width: Float,
        val xs: ArrayList<Float>,
        val ys: ArrayList<Float>,
        val eraser: Boolean
    )

    /** ضربه‌های بوم طراحی آزاد ← شکل برداری. پاک‌کن هم اعمال می‌شود. */
    fun fromDesignStrokes(strokes: List<DesignStroke>): HandwritingShape? {
        val raws = ArrayList<Raw>()
        for (s in strokes) {
            if (s.points.isEmpty()) continue
            val xs = ArrayList<Float>(s.points.size)
            val ys = ArrayList<Float>(s.points.size)
            for (p in s.points) {
                xs.add(p.x)
                ys.add(p.y)
            }
            raws.add(Raw(s.color, s.size, xs, ys, s.penId == "eraser"))
        }
        return build(raws)
    }

    /**
     * ضربه‌های نوشته‌شده روی کادر دست‌خطِ کوچک (نقطه‌های قلم/انگشت) ← شکل برداری.
     * [widthPx] ضخامت خط روی همان کادر است؛ شکل نهایی مثل دست‌خط طراحی آزاد ذخیره و نمایش داده می‌شود.
     */
    fun fromInk(strokes: List<List<InkPoint>>, widthPx: Float, color: Int): HandwritingShape? {
        val raws = ArrayList<Raw>()
        for (s in strokes) {
            if (s.isEmpty()) continue
            val xs = ArrayList<Float>(s.size)
            val ys = ArrayList<Float>(s.size)
            for (p in s) {
                xs.add(p.x)
                ys.add(p.y)
            }
            raws.add(Raw(color, widthPx.coerceAtLeast(1f), xs, ys, false))
        }
        return build(raws)
    }

    /** دست‌خط را از فایل project.json یک طراحی ذخیره‌شده درمی‌آورد (بدون نیاز به بوم). */
    fun fromProjectDir(dir: File): HandwritingShape? {
        return try {
            val f = File(dir, "project.json")
            if (!f.exists()) return null
            val root = JSONObject(f.readText(Charsets.UTF_8))
            val cw = root.optDouble("w", 0.0).toFloat()
            val ch = root.optDouble("h", 0.0).toFloat()
            if (cw <= 0f || ch <= 0f) return null
            val hidden = HashSet<Int>()
            val layers = root.optJSONArray("layers")
            if (layers != null) {
                for (i in 0 until layers.length()) {
                    val l = layers.optJSONObject(i) ?: continue
                    if (!l.optBoolean("visible", true)) hidden.add(l.optInt("id"))
                }
            }
            val arr = root.optJSONArray("strokes") ?: return null
            val raws = ArrayList<Raw>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (hidden.contains(o.optInt("layer"))) continue
                val p = o.optJSONArray("p") ?: continue
                val n = p.length() / 3
                if (n < 1) continue
                val xs = ArrayList<Float>(n)
                val ys = ArrayList<Float>(n)
                for (j in 0 until n) {
                    xs.add((p.optDouble(j * 3, 0.0) * cw).toFloat())
                    ys.add((p.optDouble(j * 3 + 1, 0.0) * ch).toFloat())
                }
                val width = (o.optDouble("s", 0.02) * cw).toFloat()
                raws.add(Raw(o.optInt("c", 0xFF000000.toInt()), width, xs, ys, o.optString("pen") == "eraser"))
            }
            build(raws)
        } catch (_: Exception) {
            null
        }
    }

    // ---------------------------------------------------------------- اسکن: پاک‌کن + مرزبندی + ساده‌سازی

    private fun build(input: List<Raw>): HandwritingShape? {
        // ۱) اعمال پاک‌کن روی ضربه‌های پیش از آن
        val ink = ArrayList<Raw>()
        for (r in input) {
            if (!r.eraser) {
                ink.add(r)
                continue
            }
            if (ink.isEmpty()) continue
            val er = densify(r, max(2f, r.width / 3f))
            val radius = r.width / 2f
            val next = ArrayList<Raw>()
            for (s in ink) next.addAll(erase(s, er, radius))
            ink.clear()
            ink.addAll(next)
        }
        if (ink.isEmpty()) return null

        // ۲) کادر دور همهٔ ضربه‌ها (با نیمهٔ ضخامت)
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (s in ink) {
            val hw = s.width / 2f
            for (i in s.xs.indices) {
                minX = min(minX, s.xs[i] - hw)
                maxX = max(maxX, s.xs[i] + hw)
                minY = min(minY, s.ys[i] - hw)
                maxY = max(maxY, s.ys[i] + hw)
            }
        }
        val bw = maxX - minX
        val bh = maxY - minY
        if (bw <= 0f || bh <= 0f) return null
        val scale = UNITS / max(bw, bh)

        // ۳) هر ضربه به فضای واحد می‌رود و ساده می‌شود
        var eps = 1.1f
        var result: HandwritingShape? = null
        while (true) {
            val out = ArrayList<HwStroke>()
            for (s in ink) {
                val n = s.xs.size
                val flat = FloatArray(n * 2)
                for (i in 0 until n) {
                    flat[i * 2] = (s.xs[i] - minX) * scale
                    flat[i * 2 + 1] = (s.ys[i] - minY) * scale
                }
                val simp = simplify(flat, eps)
                val w = (s.width * scale).coerceIn(MIN_WIDTH, MAX_WIDTH)
                out.add(HwStroke(s.color or 0xFF000000.toInt(), w, simp))
            }
            result = HandwritingShape(bw * scale, bh * scale, out)
            // اگر خیلی بزرگ شد، بیشتر ساده می‌کنیم تا در فایربیس جا شود
            if (encode(result!!).length <= MAX_JSON_CHARS || eps > 12f) break
            eps *= 1.8f
        }
        return result
    }

    /** نقطه‌های میانی می‌گذارد تا فاصلهٔ دو نقطهٔ پشت‌سرهم از step بیشتر نشود. */
    private fun densify(r: Raw, step: Float): Raw {
        val xs = ArrayList<Float>()
        val ys = ArrayList<Float>()
        for (i in r.xs.indices) {
            if (i > 0) {
                val dx = r.xs[i] - r.xs[i - 1]
                val dy = r.ys[i] - r.ys[i - 1]
                val d = hypot(dx, dy)
                val parts = (d / step).toInt()
                for (k in 1..parts) {
                    val t = k.toFloat() / (parts + 1)
                    xs.add(r.xs[i - 1] + dx * t)
                    ys.add(r.ys[i - 1] + dy * t)
                }
            }
            xs.add(r.xs[i])
            ys.add(r.ys[i])
        }
        return Raw(r.color, r.width, xs, ys, r.eraser)
    }

    /** ضربه را در جاهایی که پاک‌کن گذشته می‌شکند و تکه‌های سالم را برمی‌گرداند. */
    private fun erase(s: Raw, eraser: Raw, radius: Float): List<Raw> {
        val d = densify(s, max(2f, s.width / 3f))
        val limit = radius + d.width / 2f
        val limit2 = limit * limit
        val out = ArrayList<Raw>()
        var cx = ArrayList<Float>()
        var cy = ArrayList<Float>()
        fun flush() {
            if (cx.isNotEmpty()) out.add(Raw(d.color, d.width, cx, cy, false))
            cx = ArrayList()
            cy = ArrayList()
        }
        for (i in d.xs.indices) {
            val x = d.xs[i]
            val y = d.ys[i]
            var hit = false
            for (j in eraser.xs.indices) {
                val dx = x - eraser.xs[j]
                val dy = y - eraser.ys[j]
                if (dx * dx + dy * dy <= limit2) {
                    hit = true
                    break
                }
            }
            if (hit) flush() else {
                cx.add(x)
                cy.add(y)
            }
        }
        flush()
        return out
    }

    /** ساده‌سازی Ramer–Douglas–Peucker روی آرایهٔ x,y؛ نقطهٔ اول و آخر همیشه می‌ماند. */
    private fun simplify(p: FloatArray, eps: Float): FloatArray {
        val n = p.size / 2
        if (n <= 2) return fixDot(p)
        val keep = BooleanArray(n)
        keep[0] = true
        keep[n - 1] = true
        val stack = ArrayDeque<IntArray>()
        stack.addLast(intArrayOf(0, n - 1))
        while (stack.isNotEmpty()) {
            val seg = stack.removeLast()
            val a = seg[0]
            val b = seg[1]
            if (b <= a + 1) continue
            var best = -1
            var bestD = eps
            for (i in a + 1 until b) {
                val d = pointToSegment(p[i * 2], p[i * 2 + 1], p[a * 2], p[a * 2 + 1], p[b * 2], p[b * 2 + 1])
                if (d > bestD) {
                    bestD = d
                    best = i
                }
            }
            if (best >= 0) {
                keep[best] = true
                stack.addLast(intArrayOf(a, best))
                stack.addLast(intArrayOf(best, b))
            }
        }
        var cnt = 0
        for (k in keep) if (k) cnt++
        val out = FloatArray(cnt * 2)
        var o = 0
        for (i in 0 until n) if (keep[i]) {
            out[o++] = p[i * 2]
            out[o++] = p[i * 2 + 1]
        }
        return fixDot(out)
    }

    /** ضربهٔ «نقطه» (همهٔ نقطه‌ها یکی) را دو نقطهٔ کمی جدا می‌کند تا سرِ گرد دیده شود. */
    private fun fixDot(p: FloatArray): FloatArray {
        if (p.size < 4) {
            return if (p.size == 2) floatArrayOf(p[0], p[1], p[0] + 0.6f, p[1]) else p
        }
        var same = true
        for (i in 2 until p.size step 2) {
            if (abs(p[i] - p[0]) > 0.4f || abs(p[i + 1] - p[1]) > 0.4f) {
                same = false
                break
            }
        }
        if (same) return floatArrayOf(p[0], p[1], p[0] + 0.6f, p[1])
        return p
    }

    private fun pointToSegment(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = bx - ax
        val dy = by - ay
        val len2 = dx * dx + dy * dy
        if (len2 == 0f) return hypot(px - ax, py - ay)
        var t = ((px - ax) * dx + (py - ay) * dy) / len2
        t = t.coerceIn(0f, 1f)
        return sqrt((px - (ax + t * dx)).let { it * it } + (py - (ay + t * dy)).let { it * it })
    }
}
