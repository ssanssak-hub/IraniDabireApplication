package com.example.persianfontkeyboard

import android.graphics.Matrix
import org.json.JSONArray
import kotlin.math.hypot
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * چرخش دستیِ قلم‌های سه‌بعدی با لمس (در هر جهت، ۳۶۰ درجه).
 * چرخش هر ضربه یک ماتریس ۳×۳ است (ردیف‌به‌ردیف) که بعد از چرخش خودِ قلم روی مش اعمال می‌شود
 * ([Mini3D.userRot]).
 *
 * قلم‌های سه‌بعدیِ «ثابت» (3d_*) جای قطعه‌ها را خودشان دور مرکز ضربه می‌چرخانند، ولی قلم‌های سه‌بعدیِ
 * «متحرک» (anim_3d_*) بیشترشان فقط با ترفند دوبعدی (مسیر و گرادیان) کشیده می‌شوند و فقط مش‌های تکی‌شان
 * از [Mini3D.userRot] می‌گیرند؛ پس جای قطعه‌ها هرگز نمی‌چرخید و چرخش لمسی عملاً اثری نداشت.
 * راه‌حل: مسیر ضربه‌های متحرک پیش از رسم با همین ماتریس دور مرکز ضربه چرخانده می‌شود ([projectPoints])،
 * و مش‌های داخل قلم هم همزمان با [Mini3D.userRot] می‌چرخند؛ در نتیجه کل ضربه مثل یک جسم صلب می‌چرخد.
 * استثنا: لوله‌ها و فنرهای متحرک اکنون مش واقعی‌اند ([FreeDesignAnimMesh]) و خودشان کامل (جا و جهت) می‌چرخند؛
 * مسیرشان پیش از رسم چرخانده نمی‌شود تا دوبار نچرخند.
 * قلم‌های سه‌بعدیِ ترند ([FreeDesignPensTrendDock]، چه ثابت چه متحرک) هم از همین دسته‌اند: لولهٔ آن‌ها
 * ([FreeDesignTube3D]) مسیر را خودش با [Mini3D.userRot] می‌چرخاند، پس مسیرشان پیش از رسم چرخانده نمی‌شود.
 */
object FreeDesign3DRotate {

    fun identity() = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)

    /** همان فرمول‌های spin/tilt/roll در Mini3D.draw */
    fun rotY(t: Float): FloatArray { val c = cos(t); val s = sin(t); return floatArrayOf(c, 0f, s, 0f, 1f, 0f, -s, 0f, c) }
    fun rotX(t: Float): FloatArray { val c = cos(t); val s = sin(t); return floatArrayOf(1f, 0f, 0f, 0f, c, -s, 0f, s, c) }
    fun rotZ(t: Float): FloatArray { val c = cos(t); val s = sin(t); return floatArrayOf(c, -s, 0f, s, c, 0f, 0f, 0f, 1f) }

    fun mul(a: FloatArray, b: FloatArray): FloatArray {
        val o = FloatArray(9)
        for (r in 0..2) for (c in 0..2) {
            o[r * 3 + c] = a[r * 3] * b[c] + a[r * 3 + 1] * b[3 + c] + a[r * 3 + 2] * b[6 + c]
        }
        return orthonormalize(o)
    }

    /** جلوگیری از خطای جمع‌شونده در چرخش‌های پشت‌سرهم. */
    private fun orthonormalize(m: FloatArray): FloatArray {
        fun norm(x: Float, y: Float, z: Float): Float = sqrt(x * x + y * y + z * z).coerceAtLeast(1e-6f)
        var l = norm(m[0], m[1], m[2])
        val r0 = floatArrayOf(m[0] / l, m[1] / l, m[2] / l)
        val d = r0[0] * m[3] + r0[1] * m[4] + r0[2] * m[5]
        val t = floatArrayOf(m[3] - d * r0[0], m[4] - d * r0[1], m[5] - d * r0[2])
        l = norm(t[0], t[1], t[2])
        val r1 = floatArrayOf(t[0] / l, t[1] / l, t[2] / l)
        val r2 = floatArrayOf(
            r0[1] * r1[2] - r0[2] * r1[1],
            r0[2] * r1[0] - r0[0] * r1[2],
            r0[0] * r1[1] - r0[1] * r1[0]
        )
        return floatArrayOf(r0[0], r0[1], r0[2], r1[0], r1[1], r1[2], r2[0], r2[1], r2[2])
    }

    /** چرخش جدید در فضای صفحه: [yaw] حول Y، [pitch] حول X، [roll] حول Z (رادیان). */
    fun rotated(old: FloatArray?, yaw: Float, pitch: Float, roll: Float): FloatArray {
        val delta = mul(rotZ(roll), mul(rotX(pitch), rotY(yaw)))
        return mul(delta, old ?: identity())
    }

    /** قلم سه‌بعدی (متحرک یا ثابت) که چرخش‌پذیر است. */
    fun is3D(pen: DesignPen): Boolean =
        pen.id.startsWith("anim_3d_") || pen.id.startsWith("3d_") || pen.id.contains("_3d_") ||
            FreeDesignPensTrendDock.isStatic3D(pen.id) ||
            FreeDesignPens3D.isPen3D(pen.kind)

    /**
     * آیا این ضربه با ابزار چرخش لمسی می‌چرخد؟ قلم سه‌بعدی (مش) یا هر ضربه‌ای که «سه‌بعدی‌سازی» دارد
     * ([DesignStroke.relief])؛ پس قلم‌های معمولی هم مثل یک ورق می‌چرخند.
     */
    fun canRotate(s: DesignStroke): Boolean = s.relief != null || is3D(FreeDesignPens.byId(s.penId))

    /** چرخش ورق (نه مش): فقط برای ضربه‌ای که سه‌بعدی‌سازی دارد و قلمش مش سه‌بعدیِ خودش را ندارد. */
    fun usesSheet(s: DesignStroke): Boolean = s.relief != null && !is3D(FreeDesignPens.byId(s.penId))

    /**
     * قلم سه‌بعدیِ متحرک (شناسه‌ها همه با anim_3d_ شروع می‌شوند: قدیمی، More، Pro، Elite، Ultra، Nature).
     * قلم‌های سه‌بعدیِ متحرکِ ترند (anim_3d_tr3_*) استثنا هستند چون لولهٔ خودشان مسیر را می‌چرخاند.
     */
    fun isAnimated3D(pen: DesignPen): Boolean =
        pen.id.startsWith("anim_3d_") && !FreeDesignPensTrendDock.isAnimated3D(pen.id)

    /** مرکز جعبهٔ دور نقطه‌ها؛ همان مرکزی که قلم‌های ثابت ([Mini3D.rotCenter]) دورش می‌چرخند. */
    fun centerOf(pts: List<StrokePoint>): FloatArray {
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
        return floatArrayOf((x0 + x1) / 2f, (y0 + y1) / 2f)
    }

    /**
     * نقطه‌های ضربه را با ماتریس چرخش [rot] دور ([cx]، [cy]) به صفحه می‌افکند (همان فرمول
     * `FreeDesignTube3D.projected` و `FreeDesignPens3DStatic.render`: محور Y بوم وارونه است).
     * فشار و زمان هر نقطه دست‌نخورده می‌ماند.
     */
    fun projectPoints(pts: List<StrokePoint>, rot: FloatArray, cx: Float, cy: Float): List<StrokePoint> {
        if (rot.size < 9 || pts.isEmpty()) return pts
        val out = ArrayList<StrokePoint>(pts.size)
        for (p in pts) {
            val vx = p.x - cx
            val vy = -(p.y - cy)
            val fx = rot[0] * vx + rot[1] * vy
            val fy = rot[3] * vx + rot[4] * vy
            out.add(p.copy(x = cx + fx, y = cy - fy))
        }
        return out
    }

    // ───── چرخش «ورق» برای متنِ با قلم دوبعدی (ثابت و متحرک) ─────
    // قلم دوبعدی مش ندارد؛ کل متن مثل یک ورق با همین ماتریس می‌چرخد (با پرسپکتیوِ ملایم)، همان‌طور که برای
    // قلم‌های سه‌بعدی می‌چرخید. محور Y بوم وارونه است (مثل [projectPoints]).

    private fun sheetDist(halfW: Float, halfH: Float): Float = (4f * hypot(halfW, halfH)).coerceAtLeast(200f)

    /** نقطهٔ (dx, dy) نسبت به مرکز ورق را با [rot] می‌چرخاند و می‌افکند؛ خروجی در [out] (dx', dy'). */
    private fun sheetPoint(rot: FloatArray, dx: Float, dy: Float, dist: Float, out: FloatArray) {
        val vx = dx
        val vy = -dy
        val fx = rot[0] * vx + rot[1] * vy
        val fy = rot[3] * vx + rot[4] * vy
        val fz = rot[6] * vx + rot[7] * vy
        val s = dist / (dist - fz).coerceAtLeast(dist * 0.2f)
        out[0] = fx * s
        out[1] = -fy * s
    }

    /** اندازهٔ جعبهٔ دربرگیرندهٔ ورقِ چرخیده: [پهنا، بلندی]؛ برای بزرگ کردن بلوک در ویرایشگر اصلی. */
    fun sheetBounds(rot: FloatArray, halfW: Float, halfH: Float): FloatArray {
        if (rot.size < 9) return floatArrayOf(halfW * 2f, halfH * 2f)
        val d = sheetDist(halfW, halfH)
        var x0 = Float.MAX_VALUE; var y0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
        val o = FloatArray(2)
        for ((cx, cy) in listOf(-halfW to -halfH, halfW to -halfH, halfW to halfH, -halfW to halfH)) {
            sheetPoint(rot, cx, cy, d, o)
            if (o[0] < x0) x0 = o[0]; if (o[0] > x1) x1 = o[0]
            if (o[1] < y0) y0 = o[1]; if (o[1] > y1) y1 = o[1]
        }
        return floatArrayOf(x1 - x0, y1 - y0)
    }

    /**
     * ماتریس (با پرسپکتیو) که جعبهٔ (±[halfW]، ±[halfH]) دور ([cx]، [cy]) را مثل ورقِ چرخیده با [rot] می‌کشد.
     * null = ورق لبه‌به‌لبه شده و چیزی دیده نمی‌شود.
     */
    fun sheetMatrix(rot: FloatArray, cx: Float, cy: Float, halfW: Float, halfH: Float): Matrix? {
        if (rot.size < 9) return Matrix()
        val d = sheetDist(halfW, halfH)
        val src = floatArrayOf(cx - halfW, cy - halfH, cx + halfW, cy - halfH, cx + halfW, cy + halfH, cx - halfW, cy + halfH)
        val dst = FloatArray(8)
        val o = FloatArray(2)
        for (i in 0 until 4) {
            sheetPoint(rot, src[i * 2] - cx, src[i * 2 + 1] - cy, d, o)
            dst[i * 2] = cx + o[0]
            dst[i * 2 + 1] = cy + o[1]
        }
        val m = Matrix()
        return if (m.setPolyToPoly(src, 0, dst, 0, 4)) m else null
    }

    fun toJson(m: FloatArray): JSONArray = JSONArray().also { a -> m.forEach { a.put(it.toDouble()) } }

    fun fromJson(a: JSONArray?): FloatArray? {
        if (a == null || a.length() != 9) return null
        return FloatArray(9) { a.optDouble(it, 0.0).toFloat() }
    }
}
