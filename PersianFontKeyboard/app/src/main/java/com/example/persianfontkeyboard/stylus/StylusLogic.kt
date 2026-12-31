package com.example.persianfontkeyboard.stylus

import java.net.URLDecoder
import java.net.URLEncoder
import java.util.IdentityHashMap
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * منطق خالص (بدون Android) «سامانه قلم نوری»: تاریخچهٔ عملیات، تشخیص شکل، برخورد پاک‌کن خطی و
 * ذخیرهٔ پریست‌ها. همهٔ این‌ها با تست واحد و بدون گوشی قابل اجرا هستند.
 */

/** نوع پاک‌کن. */
enum class EraserKind(val key: String) {
    /** پاک‌کردن پیکسلی (مثل پاک‌کن معمولی). */
    PIXEL("pixel"),

    /** با لمس هر خط، کل همان خط پاک می‌شود. */
    STROKE("stroke");

    companion object {
        fun fromKey(k: String?): EraserKind = values().firstOrNull { it.key == k } ?: PIXEL
    }
}

/**
 * فهرست خط‌ها همراه با تاریخچهٔ برگرداندن/جلو بردن بر پایهٔ «عملیات»؛ هم افزودن یک خط و هم
 * حذف چند خط (پاک‌کن خطی، پاک‌کردن لایه) قابل برگرداندن است.
 */
class StrokeStore<T> {

    private class Op<T>(val add: Boolean, val entries: List<Pair<Int, T>>)

    val items = ArrayList<T>()
    private val undoStack = ArrayList<Op<T>>()
    private val redoStack = ArrayList<Op<T>>()

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun add(item: T) {
        items.add(item)
        undoStack.add(Op(true, listOf(items.lastIndex to item)))
        redoStack.clear()
    }

    /** چند خط با هم (مثلاً خط و قرینه‌هایش)؛ با یک «برگرداندن» همه برمی‌گردند. */
    fun addAll(list: List<T>) {
        if (list.isEmpty()) return
        val entries = list.map { items.add(it); items.lastIndex to it }
        undoStack.add(Op(true, entries))
        redoStack.clear()
    }

    /** حذف چند خط (مقایسه با هویت شیء)؛ یک عملیات برگشت‌پذیر ثبت می‌شود. */
    fun remove(targets: Collection<T>) {
        if (targets.isEmpty()) return
        val set = IdentityHashMap<T, Boolean>()
        for (t in targets) set[t] = true
        val entries = ArrayList<Pair<Int, T>>()
        for ((i, item) in items.withIndex()) if (set.containsKey(item)) entries += i to item
        if (entries.isEmpty()) return
        for (e in entries.asReversed()) items.removeAt(e.first)
        undoStack.add(Op(false, entries))
        redoStack.clear()
    }

    fun undo(): Boolean {
        if (undoStack.isEmpty()) return false
        val op = undoStack.removeAt(undoStack.lastIndex)
        applyOp(op, forward = false)
        redoStack.add(op)
        return true
    }

    fun redo(): Boolean {
        if (redoStack.isEmpty()) return false
        val op = redoStack.removeAt(redoStack.lastIndex)
        applyOp(op, forward = true)
        undoStack.add(op)
        return true
    }

    private fun applyOp(op: Op<T>, forward: Boolean) {
        val inserting = op.add == forward
        if (inserting) {
            for (e in op.entries) items.add(e.first.coerceIn(0, items.size), e.second)
        } else {
            for (e in op.entries.asReversed()) {
                val i = e.first
                if (i in items.indices) items.removeAt(i)
            }
        }
    }

    /** پاک‌کردن همه (بدون امکان برگشت). */
    fun clear() {
        items.clear()
        undoStack.clear()
        redoStack.clear()
    }
}

object StylusGeometry {

    fun distToSegment(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = bx - ax
        val dy = by - ay
        val len2 = dx * dx + dy * dy
        if (len2 < 1e-6f) return hypot(px - ax, py - ay)
        val t = (((px - ax) * dx + (py - ay) * dy) / len2).coerceIn(0f, 1f)
        return hypot(px - (ax + t * dx), py - (ay + t * dy))
    }

    /** آیا دایره‌ای به مرکز (x,y) و شعاع r به این خط می‌خورد؟ */
    fun hitsStroke(pts: List<InkPoint>, x: Float, y: Float, r: Float): Boolean {
        if (pts.isEmpty()) return false
        if (pts.size == 1) return hypot(pts[0].x - x, pts[0].y - y) <= r
        for (i in 1 until pts.size) {
            val a = pts[i - 1]
            val b = pts[i]
            if (distToSegment(x, y, a.x, a.y, b.x, b.y) <= r) return true
        }
        return false
    }

    /** کادر دور همهٔ نقطه‌ها: [minX, minY, maxX, maxY]؛ بدون نقطه ← null. */
    fun bounds(pts: List<InkPoint>): FloatArray? {
        if (pts.isEmpty()) return null
        var x0 = pts[0].x
        var y0 = pts[0].y
        var x1 = x0
        var y1 = y0
        for (p in pts) {
            x0 = min(x0, p.x); y0 = min(y0, p.y)
            x1 = max(x1, p.x); y1 = max(y1, p.y)
        }
        return floatArrayOf(x0, y0, x1, y1)
    }
}

/** نقطهٔ دوبعدی ساده. */
data class P2(val x: Float, val y: Float)

/** شکلی که از روی دست‌خط تشخیص داده می‌شود. */
sealed class SnapShape {
    data class Line(val a: P2, val b: P2) : SnapShape()
    data class Ellipse(val cx: Float, val cy: Float, val rx: Float, val ry: Float) : SnapShape()
    data class Rect(val l: Float, val t: Float, val r: Float, val b: Float) : SnapShape()

    /** نقطه‌های شکل با گام تقریبی [step]. */
    fun outline(step: Float = 6f): List<P2> = when (this) {
        is Line -> resample(listOf(a, b), step)
        is Ellipse -> {
            val n = max(24, ((Math.PI * 2 * max(rx, ry)) / step).toInt())
            (0..n).map {
                val ang = (it.toDouble() / n) * 2 * Math.PI
                P2(cx + rx * cos(ang).toFloat(), cy + ry * sin(ang).toFloat())
            }
        }
        is Rect -> resample(
            listOf(P2(l, t), P2(r, t), P2(r, b), P2(l, b), P2(l, t)), step
        )
    }

    companion object {
        fun resample(poly: List<P2>, step: Float): List<P2> {
            val out = ArrayList<P2>()
            if (poly.isEmpty()) return out
            out += poly[0]
            for (i in 1 until poly.size) {
                val a = poly[i - 1]
                val b = poly[i]
                val d = hypot(b.x - a.x, b.y - a.y)
                val n = max(1, (d / step).toInt())
                for (k in 1..n) {
                    val u = k.toFloat() / n
                    out += P2(a.x + (b.x - a.x) * u, a.y + (b.y - a.y) * u)
                }
            }
            return out
        }
    }
}

/**
 * تشخیص «خط راست، بیضی/دایره و مستطیل» از روی یک خط دست‌ساز (وقتی کاربر قلم را در پایان خط نگه می‌دارد).
 */
object ShapeSnap {

    /** کمترین اندازهٔ شکل (واحد صفحه) تا تشخیص داده شود. */
    private const val MIN_SIZE = 28f

    fun detect(pts: List<InkPoint>): SnapShape? {
        if (pts.size < 6) return null
        val b = StylusGeometry.bounds(pts) ?: return null
        val w = b[2] - b[0]
        val h = b[3] - b[1]
        val diag = hypot(w, h)
        if (diag < MIN_SIZE) return null

        var len = 0f
        for (i in 1 until pts.size) len += StylusMath.dist(pts[i - 1], pts[i])
        if (len < 1f) return null

        val first = pts.first()
        val last = pts.last()
        val gap = StylusMath.dist(first, last)

        // ---- خط راست
        if (gap > len * 0.85f && gap > MIN_SIZE) {
            var maxDev = 0f
            for (p in pts) {
                maxDev = max(maxDev, StylusGeometry.distToSegment(p.x, p.y, first.x, first.y, last.x, last.y))
            }
            if (maxDev <= gap * 0.06f) {
                var a = P2(first.x, first.y)
                var c = P2(last.x, last.y)
                val ang = Math.toDegrees(atan2((c.y - a.y).toDouble(), (c.x - a.x).toDouble()))
                val m = abs(ang) % 180.0
                if (m < 5.0 || m > 175.0) {           // افقی
                    val y = (a.y + c.y) / 2f
                    a = P2(a.x, y); c = P2(c.x, y)
                } else if (abs(m - 90.0) < 5.0) {     // عمودی
                    val x = (a.x + c.x) / 2f
                    a = P2(x, a.y); c = P2(x, c.y)
                }
                return SnapShape.Line(a, c)
            }
            return null
        }

        // ---- شکل بسته
        if (gap > len * 0.25f) return null
        if (w < MIN_SIZE * 0.6f || h < MIN_SIZE * 0.6f) return null

        val cx = (b[0] + b[2]) / 2f
        val cy = (b[1] + b[3]) / 2f
        val rx = w / 2f
        val ry = h / 2f

        var ellErr = 0f
        var rectErr = 0f
        val side = min(w, h)
        for (p in pts) {
            val nx = (p.x - cx) / rx
            val ny = (p.y - cy) / ry
            ellErr += abs(sqrt(nx * nx + ny * ny) - 1f)
            val d = min(min(abs(p.x - b[0]), abs(p.x - b[2])), min(abs(p.y - b[1]), abs(p.y - b[3])))
            rectErr += d / side
        }
        ellErr /= pts.size
        rectErr /= pts.size

        val ellOk = ellErr < 0.12f
        val rectOk = rectErr < 0.05f
        return when {
            ellOk && (!rectOk || ellErr <= rectErr) -> SnapShape.Ellipse(cx, cy, rx, ry)
            rectOk -> SnapShape.Rect(b[0], b[1], b[2], b[3])
            else -> null
        }
    }

    /** شکل را به نقطه‌های قلم با فشار و زمان یکنواخت تبدیل می‌کند. */
    fun toInkPoints(shape: SnapShape, like: List<InkPoint>): List<InkPoint> {
        if (like.isEmpty()) return emptyList()
        var sum = 0f
        for (p in like) sum += p.pressure
        val pressure = sum / like.size
        val t0 = like.first().t
        val dt = max(1L, (like.last().t - t0) / max(1, like.size))
        return shape.outline().mapIndexed { i, p -> InkPoint(p.x, p.y, pressure, t0 + dt * i) }
    }
}

/** یک پریست قلم (نام + همهٔ مقدارهای قلم). */
data class StylusPreset(val name: String, val cfg: StylusConfig, val builtIn: Boolean = false)

/** نوشتن/خواندن پریست‌ها به‌صورت متن (قابل ذخیره در SharedPreferences). */
object StylusPresetCodec {

    private const val SEP = "|"

    fun encode(p: StylusPreset): String {
        val c = p.cfg
        return listOf(
            URLEncoder.encode(p.name, "UTF-8"), c.pen.key, c.baseSize, c.color, c.curve.key,
            c.pressureSensitivity, c.minWidthRatio, c.maxWidthRatio, c.tiltSensitivity,
            c.smoothing, c.velocityThinning, c.customMaxPressure, c.texture
        ).joinToString(SEP)
    }

    fun decode(line: String): StylusPreset? {
        return try {
            val f = line.split(SEP)
            if (f.size < 12) return null
            val name = URLDecoder.decode(f[0], "UTF-8")
            if (name.isBlank()) return null
            val cfg = StylusConfig(
                pen = StylusPenType.fromKey(f[1]),
                baseSize = f[2].toFloat().coerceIn(1f, 60f),
                color = f[3].toInt(),
                curve = PressureCurve.fromKey(f[4]),
                pressureSensitivity = f[5].toFloat().coerceIn(0f, 1f),
                minWidthRatio = f[6].toFloat().coerceIn(0.02f, 1f),
                maxWidthRatio = f[7].toFloat().coerceIn(1f, 6f),
                tiltSensitivity = f[8].toFloat().coerceIn(0f, 1f),
                smoothing = f[9].toFloat().coerceIn(0f, 0.92f),
                velocityThinning = f[10].toFloat().coerceIn(0f, 1f),
                customMaxPressure = f[11].toFloat().coerceIn(0.05f, 1f),
                texture = if (f.size > 12) f[12].toFloat().coerceIn(0f, 1f) else 0.5f
            )
            StylusPreset(name, cfg)
        } catch (_: Exception) {
            null
        }
    }

    fun encodeAll(list: List<StylusPreset>): String = list.joinToString("\n") { encode(it) }

    fun decodeAll(text: String?): List<StylusPreset> =
        if (text.isNullOrBlank()) emptyList()
        else text.lines().mapNotNull { if (it.isBlank()) null else decode(it) }
}
