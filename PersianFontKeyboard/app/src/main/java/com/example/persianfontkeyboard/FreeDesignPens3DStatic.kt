package com.example.persianfontkeyboard

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * ۱۸ قلم سه‌بعدیِ «ثابت» (شناسه‌ها با 3d_ شروع می‌شوند و نوع آن‌ها PenKind.P3D_GEN است).
 *
 * مجموعهٔ قلم‌های Paint 3D قدیمی:
 *  ماژیک، قلم خوشنویسی، قلم‌موی روغنی، آبرنگ، قلم پیکسلی، مداد، مدادشمعی، اسپری
 *  و دو قلم «دودل سه‌بعدی» (لبه‌تیز و لبهٔ نرم)؛ به‌اضافهٔ هشت قلم تازه:
 *  گچ، مهرهٔ مرواریدی، مکعب، ستاره، روبان تخت، طناب دوتاب، نگین و هایلایتر.
 *
 * هر قلم از مش‌های واقعی [Mini3D] ساخته می‌شود (نورپردازی، براقیت و عمق)، ولی هیچ حرکتی ندارد:
 * همهٔ شکل‌ها قطعی‌اند (بدون Random و بدون ساعت انیمیشن)، پس هر بار که ضربه دوباره کشیده شود
 * دقیقاً همان شکل می‌آید.
 *
 * سازگاری با تنظیمات طراحی آزاد:
 *  - رنگ: همهٔ رنگ‌ها از پارامتر color می‌آیند؛ پس رنگ ساده، گرادیان و پالت (که ضربه را تکه‌تکه می‌کنند) کار می‌کنند.
 *  - اندازه و شفافیت: از size و a گرفته می‌شوند.
 *  - متریال و سه‌بعدی‌سازی (برجستگی): روی خروجی همین رسم اعمال می‌شوند ([FreeDesignMaterials] و [FreeDesignRelief]).
 *  - چرخش لمسی ([FreeDesign3DRotate]): کل ضربه مثل یک جسم صلب دور مرکز خودش می‌چرخد؛ هم جای قطعه‌ها
 *    و هم خودِ مش‌ها با ماتریس [Mini3D.userRot] می‌چرخند.
 *
 * از طریق [FreeDesignPens3DMore] به بوم و پیش‌نمایش نوار قلم وصل می‌شود.
 */
object FreeDesignPens3DStatic {

    const val PREFIX = "3d_"

    private const val V_MARKER = 0
    private const val V_CALLIGRAPHY = 1
    private const val V_OIL = 2
    private const val V_WATERCOLOR = 3
    private const val V_PIXEL = 4
    private const val V_PENCIL = 5
    private const val V_CRAYON = 6
    private const val V_SPRAY = 7
    private const val V_SHARP = 8
    private const val V_SOFT = 9
    private const val V_CHALK = 10
    private const val V_BEADS = 11
    private const val V_CUBES = 12
    private const val V_STAR = 13
    private const val V_RIBBON = 14
    private const val V_ROPE = 15
    private const val V_GEM = 16
    private const val V_HIGHLIGHT = 17

    class Spec(val id: String, val title: String, val color: Int, val variant: Int)

    private fun sp(id: String, title: String, c: Long, v: Int) = Spec(PREFIX + id, title, c.toInt(), v)

    val specs: List<Spec> = listOf(
        sp("marker", "ماژیک", 0xFFE53935, V_MARKER),
        sp("calligraphy", "قلم خوشنویسی", 0xFF283593, V_CALLIGRAPHY),
        sp("oil", "قلم‌موی روغنی", 0xFFFF8F00, V_OIL),
        sp("watercolor", "آبرنگ", 0xFF29B6F6, V_WATERCOLOR),
        sp("pixel", "قلم پیکسلی", 0xFF43A047, V_PIXEL),
        sp("pencil", "مداد", 0xFF616161, V_PENCIL),
        sp("crayon", "مدادشمعی", 0xFFAB47BC, V_CRAYON),
        sp("spray", "اسپری", 0xFFEC407A, V_SPRAY),
        sp("doodle_sharp", "دودل لبه‌تیز", 0xFF00ACC1, V_SHARP),
        sp("doodle_soft", "دودل لبهٔ نرم", 0xFFFF7043, V_SOFT),
        sp("chalk", "گچ", 0xFFECEFF1, V_CHALK),
        sp("pearls", "مهرهٔ مرواریدی", 0xFFF8BBD0, V_BEADS),
        sp("cubes", "مکعب", 0xFF5C6BC0, V_CUBES),
        sp("stars", "ستاره", 0xFFFFCA28, V_STAR),
        sp("ribbon", "روبان تخت", 0xFFD81B60, V_RIBBON),
        sp("rope", "طناب دوتاب", 0xFFA1887F, V_ROPE),
        sp("gems", "نگین", 0xFF26C6DA, V_GEM),
        sp("highlighter", "هایلایتر", 0xFFFFEB3B, V_HIGHLIGHT)
    )

    private val byId: Map<String, Spec> = specs.associateBy { it.id }

    fun has(id: String): Boolean = byId.containsKey(id)

    /** مدخل‌های کاتالوگ برای FreeDesignPens. */
    val pens: List<DesignPen> = specs.map {
        DesignPen(it.id, "سه‌بعدی: ${it.title}", PenKind.P3D_GEN, it.color)
    }

    // ---------------------------------------------------------------- مش‌ها

    private val NO = IntArray(0)
    private val meshCache = HashMap<Int, Mini3D.Mesh>()

    private fun mesh(v: Int): Mini3D.Mesh = synchronized(meshCache) {
        meshCache.getOrPut(v) { buildMesh(v) }
    }

    private fun buildMesh(v: Int): Mini3D.Mesh = when (v) {
        // کپسول براق (محور Y)
        V_MARKER -> Mini3D.lathe(
            floatArrayOf(0f, -0.62f, 0.22f, -0.5f, 0.3f, -0.3f, 0.3f, 0.3f, 0.22f, 0.5f, 0f, 0.62f), NO, 8
        )
        // نوک تخت خوشنویسی
        V_CALLIGRAPHY -> Mini3D.box(1f, 0.2f, 0.34f)
        // لکهٔ رنگ روغنی: کرهٔ له‌شده
        V_OIL -> Mini3D.sphere(1f, 0f, 8).moved(sy = 0.5f)
        // قرص نازک آبرنگ
        V_WATERCOLOR -> Mini3D.lathe(floatArrayOf(0f, 0.14f, 1f, 0.1f, 1f, -0.1f, 0f, -0.14f), NO, 14)
        // مکعب پیکسل (وکسل)
        V_PIXEL -> Mini3D.box(1f, 1f, 1f)
        // میلهٔ شش‌ضلعی مداد با دو سر نوک‌دار
        V_PENCIL -> Mini3D.lathe(floatArrayOf(0f, -0.7f, 0.2f, -0.5f, 0.2f, 0.5f, 0f, 0.7f), NO, 6)
        // کلوخهٔ موم
        V_CRAYON -> Mini3D.lathe(floatArrayOf(0f, -0.55f, 0.3f, -0.5f, 0.34f, 0f, 0.3f, 0.5f, 0f, 0.55f), NO, 7)
        // قطرهٔ اسپری (کرهٔ کم‌وجه)
        V_SPRAY -> Mini3D.lathe(
            floatArrayOf(0f, -1f, 0.707f, -0.707f, 1f, 0f, 0.707f, 0.707f, 0f, 1f), NO, 8
        )
        // منشور لوزی‌مقطع: یال تیز در وسط
        V_SHARP -> Mini3D.lathe(floatArrayOf(0f, -0.62f, 0.4f, -0.62f, 0.4f, 0.62f, 0f, 0.62f), NO, 4)
        // گچ: کلوخهٔ پهن و مات
        V_CHALK -> Mini3D.lathe(floatArrayOf(0f, -0.35f, 0.45f, -0.3f, 0.5f, 0f, 0.45f, 0.3f, 0f, 0.35f), NO, 7)
        V_BEADS -> Mini3D.sphere(1f, 0f, 10)
        V_CUBES -> Mini3D.box(1f, 1f, 1f)
        // ستارهٔ پنج‌پر
        V_STAR -> Mini3D.lathe(floatArrayOf(0f, -0.8f, 0.55f, 0f, 0f, 0.8f), NO, 5)
        // نوار تخت و نازک
        V_RIBBON -> Mini3D.box(1.6f, 0.08f, 0.7f)
        // دانهٔ طناب (همان قطرهٔ کم‌وجه)
        V_ROPE -> mesh(V_SPRAY)
        // نگین تراش‌خورده
        V_GEM -> Mini3D.lathe(floatArrayOf(0f, -0.8f, 0.6f, 0f, 0.4f, 0.3f, 0f, 0.3f), NO, 8)
        // نوک تخت و نازک هایلایتر
        V_HIGHLIGHT -> Mini3D.box(1f, 0.1f, 0.3f)
        // گوی باد‌کرده
        else -> Mini3D.sphere(1f, 0f, 9)
    }

    // ---------------------------------------------------------------- ابزارها

    /** عدد شبه‌تصادفی پایدار بین ۰ و ۱ برای شمارهٔ i و کلید k. */
    private fun hr(i: Int, k: Int): Float {
        var h = i * 374761393 + k * 668265263 + 0x1B873593
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h and 0xFFFF) / 65535f
    }

    private fun shade(c: Int, v: Float, s: Float = 1f): Int = FreeDesignPens3D.shade(c, v, s)

    private fun hueShift(c: Int, deg: Float): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(c, hsv)
        hsv[0] = ((hsv[0] + deg) % 360f + 360f) % 360f
        return Color.HSVToColor(hsv)
    }

    /** یک قطعهٔ سه‌بعدی روی بوم؛ x/y/z پس از چرخش کاربر عوض می‌شوند. */
    private class Stamp(
        var x: Float,
        var y: Float,
        val ez: Float,
        val mesh: Mini3D.Mesh,
        val spin: Float,
        val tilt: Float,
        val roll: Float,
        val scale: Float,
        val color: Int,
        val alpha: Int,
        val gloss: Float,
        val shadowR: Float
    ) {
        var z: Float = ez
    }

    /**
     * رسم قطعه‌ها: سایه‌ها، سپس مش‌ها از عقب به جلو.
     * اگر کاربر ضربه را چرخانده باشد ([Mini3D.userRot])، جای قطعه‌ها هم دور مرکز ضربه می‌چرخد
     * (مرکز را [Mini3D.rotCenter] می‌دهد تا تکه‌های رنگی یک ضربه دور یک مرکز بچرخند).
     */
    private fun render(canvas: Canvas, pts: List<StrokePoint>, list: List<Stamp>, shadowA: Int) {
        if (list.isEmpty()) return
        val ur = Mini3D.userRot.get()
        if (ur != null && ur.size >= 9) {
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
            for (s in list) {
                val vx = s.x - cx
                val vy = -(s.y - cy)
                val fx = ur[0] * vx + ur[1] * vy
                val fy = ur[3] * vx + ur[4] * vy
                val fz = ur[6] * vx + ur[7] * vy
                s.x = cx + fx
                s.y = cy - fy
                s.z = s.ez + fz
            }
        }
        val rotated = ur != null
        val order = list.sortedBy { it.z }
        if (shadowA > 0) {
            val sp = FreeDesignPens3D.fill(Color.BLACK, shadowA)
            for (s in order) {
                if (s.shadowR <= 0f) continue
                val k = if (rotated) (1f + s.z * 0.0009f).coerceIn(0.6f, 1.5f) else 1f
                val r = s.shadowR * k
                canvas.drawOval(RectF(s.x - r, s.y + r * 0.45f, s.x + r, s.y + r * 0.95f), sp)
            }
        }
        for (s in order) {
            val k = if (rotated) (1f + s.z * 0.0009f).coerceIn(0.6f, 1.5f) else 1f
            Mini3D.draw(canvas, s.mesh, s.x, s.y, s.scale * k, s.spin, s.tilt, s.roll, s.color, s.alpha, s.gloss)
        }
    }

    // ---------------------------------------------------------------- رسم اصلی

    fun draw(canvas: Canvas, pts: List<StrokePoint>, pen: DesignPen, color: Int, size: Float, a: Int) {
        if (pts.isEmpty()) return
        val spec = byId[pen.id] ?: return
        val s = max(size, 2f)
        val alpha = a.coerceIn(0, 255)
        val out = ArrayList<Stamp>()
        val shadow = when (spec.variant) {
            V_MARKER -> marker(out, pts, color, s, alpha)
            V_CALLIGRAPHY -> calligraphy(out, pts, color, s, alpha)
            V_OIL -> oil(out, pts, color, s, alpha)
            V_WATERCOLOR -> watercolor(out, pts, color, s, alpha)
            V_PIXEL -> pixel(out, pts, color, s, alpha)
            V_PENCIL -> pencil(out, pts, color, s, alpha)
            V_CRAYON -> crayon(out, pts, color, s, alpha)
            V_SPRAY -> spray(out, pts, color, s, alpha)
            V_SHARP -> sharp(out, pts, color, s, alpha)
            V_CHALK -> chalk(out, pts, color, s, alpha)
            V_BEADS -> pearls(out, pts, color, s, alpha)
            V_CUBES -> cubes(out, pts, color, s, alpha)
            V_STAR -> stars(out, pts, color, s, alpha)
            V_RIBBON -> ribbon(out, pts, color, s, alpha)
            V_ROPE -> rope(out, pts, color, s, alpha)
            V_GEM -> gems(out, pts, color, s, alpha)
            V_HIGHLIGHT -> highlighter(out, pts, color, s, alpha)
            else -> soft(out, pts, color, s, alpha)
        }
        render(canvas, pts, out, shadow)
    }

    /** ماژیک: کپسول‌های براق پشت‌سرهم که در جهت مسیر می‌خوابند. */
    private fun marker(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_MARKER)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.55f, 150))
        val pi = PI.toFloat()
        for (f in fr) {
            out.add(Stamp(f.x, f.y, 0f, m, 0f, 0f, -f.ang - pi / 2f, s * 1.67f, color, a, 0.75f, s * 0.5f))
        }
        return (a * 0.05f).toInt()
    }

    /** خوشنویسی: نوک تخت با زاویهٔ ثابت؛ خط‌های نازک و کلفت و حجم واقعی. */
    private fun calligraphy(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_CALLIGRAPHY)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.2f, 260))
        val pi = PI.toFloat()
        for ((i, f) in fr.withIndex()) {
            val c = if (i % 2 == 0) color else shade(color, 0.94f)
            out.add(Stamp(f.x, f.y, 0f, m, 0.3f, 0.55f, -pi / 4f, s * 1.5f, c, a, 0.6f, 0f))
        }
        return 0
    }

    /** قلم‌موی روغنی: لکه‌های برجستهٔ له‌شده با تغییر رنگ و جای اندک. */
    private fun oil(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_OIL)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.35f, 170))
        for ((i, f) in fr.withIndex()) {
            val nx = -sin(f.ang)
            val ny = cos(f.ang)
            val j = (hr(i, 1) - 0.5f) * 2f * s * 0.22f
            val col = hueShift(shade(color, 0.82f + 0.36f * hr(i, 2)), (hr(i, 3) - 0.5f) * 16f)
            out.add(
                Stamp(
                    f.x + nx * j, f.y + ny * j, 0f, m,
                    hr(i, 4) * 0.6f, 0.45f, -f.ang + (hr(i, 5) - 0.5f) * 0.5f,
                    s * 0.75f, col, a, 0.7f, s * 0.7f
                )
            )
        }
        return (a * 0.04f).toInt()
    }

    /** آبرنگ: قرص‌های شفاف روی هم که لکهٔ نرم می‌سازند. */
    private fun watercolor(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_WATERCOLOR)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.3f, 150))
        val pi = PI.toFloat()
        val al = (a * 0.2f).toInt().coerceAtLeast(6).coerceAtMost(a)
        for ((i, f) in fr.withIndex()) {
            val nx = -sin(f.ang)
            val ny = cos(f.ang)
            val j = (hr(i, 1) - 0.5f) * 2f * s * 0.3f
            val col = hueShift(shade(color, 0.92f + 0.16f * hr(i, 2)), (hr(i, 3) - 0.5f) * 20f)
            out.add(
                Stamp(
                    f.x + nx * j, f.y + ny * j, 0f, m,
                    hr(i, 4) * pi, 1.3f, hr(i, 5) * pi,
                    s * 0.85f, col, al, 0.05f, 0f
                )
            )
        }
        return 0
    }

    /** قلم پیکسلی: مکعب‌های ایزومتریک روی شبکهٔ منظم. */
    private fun pixel(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_PIXEL)
        val cell = max(s, 6f)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, cell * 0.5f, 400))
        val seen = HashSet<Long>()
        for (f in fr) {
            val gx = floor(f.x / cell + 0.5f).toInt()
            val gy = floor(f.y / cell + 0.5f).toInt()
            val key = gx.toLong() * 100003L + gy.toLong()
            if (!seen.add(key)) continue
            val px = gx * cell
            val py = gy * cell
            val v = (((gx * 7 + gy * 13) % 3) + 3) % 3
            val c = shade(color, 0.9f + 0.08f * v)
            out.add(Stamp(px, py, py * 0.001f, m, 0.785f, 0.62f, 0f, cell * 0.7f, c, a, 0.4f, cell * 0.45f))
        }
        return (a * 0.16f).toInt()
    }

    /** مداد: دو رشتهٔ شش‌ضلعی کنار هم با لرزش کوچک. */
    private fun pencil(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_PENCIL)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.85f, 140))
        val pi = PI.toFloat()
        for ((i, f) in fr.withIndex()) {
            val nx = -sin(f.ang)
            val ny = cos(f.ang)
            for (k in 0..1) {
                val off = (if (k == 0) -s * 0.26f else s * 0.26f) + (hr(i, k + 1) - 0.5f) * s * 0.12f
                val c = if (k == 0) color else shade(color, 0.82f)
                out.add(
                    Stamp(
                        f.x + nx * off, f.y + ny * off, 0f, m,
                        0f, 0f, -f.ang - pi / 2f + (hr(i, 3) - 0.5f) * 0.2f,
                        s * 1.1f, c, a, 0.35f, 0f
                    )
                )
            }
        }
        return 0
    }

    /** مدادشمعی: کلوخه‌های موم نامنظم با رنگ مات و دانه‌دار. */
    private fun crayon(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_CRAYON)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.38f, 110))
        val twoPi = 2f * PI.toFloat()
        val al = (a * 0.92f).toInt()
        for ((i, f) in fr.withIndex()) {
            for (k in 0..1) {
                val idx = i * 2 + k
                val ox = (hr(idx, 2) - 0.5f) * s * 0.9f
                val oy = (hr(idx, 3) - 0.5f) * s * 0.9f
                out.add(
                    Stamp(
                        f.x + ox, f.y + oy, 0f, m,
                        hr(idx, 4) * twoPi, hr(idx, 5) * 1.2f, hr(idx, 6) * twoPi,
                        s * (0.5f + 0.4f * hr(idx, 1)),
                        shade(color, 0.78f + 0.35f * hr(idx, 7)), al, 0.12f, 0f
                    )
                )
            }
        }
        return 0
    }

    /** اسپری: ابری از قطره‌های ریز براق دور مسیر. */
    private fun spray(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_SPRAY)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.5f, 70))
        val twoPi = 2f * PI.toFloat()
        for ((i, f) in fr.withIndex()) {
            for (k in 0..2) {
                val idx = i * 3 + k
                val ang = hr(idx, 1) * twoPi
                val rr = s * 1.4f * sqrt(hr(idx, 2))
                out.add(
                    Stamp(
                        f.x + cos(ang) * rr, f.y + sin(ang) * rr, 0f, m,
                        0f, 0f, 0f,
                        s * (0.1f + 0.2f * hr(idx, 3)),
                        shade(color, 0.8f + 0.4f * hr(idx, 4)),
                        (a * (0.5f + 0.45f * hr(idx, 5))).toInt(), 0.85f, 0f
                    )
                )
            }
        }
        return 0
    }

    /** دودل لبه‌تیز: منشور لوزی‌مقطع با یال تیز و وجه‌های تیره و روشن. */
    private fun sharp(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_SHARP)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.8f, 130))
        val pi = PI.toFloat()
        for (f in fr) {
            out.add(Stamp(f.x, f.y, 0f, m, 0f, 0f, -f.ang - pi / 2f, s * 1.5f, color, a, 0.5f, s * 0.55f))
        }
        return (a * 0.05f).toInt()
    }

    /** دودل لبهٔ نرم: گوی‌های بادکرده و بسیار براق که یک لولهٔ نرم می‌سازند. */
    private fun soft(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_SOFT)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.45f, 150))
        for (f in fr) {
            out.add(Stamp(f.x, f.y, 0f, m, 0f, 0.3f, 0f, s * 0.62f, color, a, 0.95f, s * 0.5f))
        }
        return (a * 0.05f).toInt()
    }

    /** گچ: کلوخه‌های پهن و مات با دانهٔ روشن و تیره. */
    private fun chalk(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_CHALK)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.35f, 110))
        val twoPi = 2f * PI.toFloat()
        for ((i, f) in fr.withIndex()) {
            for (k in 0..1) {
                val idx = i * 2 + k
                out.add(
                    Stamp(
                        f.x + (hr(idx, 2) - 0.5f) * s * 0.9f, f.y + (hr(idx, 3) - 0.5f) * s * 0.9f, 0f, m,
                        hr(idx, 4) * twoPi, 0.9f + hr(idx, 5) * 0.5f, hr(idx, 6) * twoPi,
                        s * (0.55f + 0.45f * hr(idx, 1)),
                        shade(color, 0.8f + 0.25f * hr(idx, 7), 0.9f), (a * 0.88f).toInt(), 0.04f, 0f
                    )
                )
            }
        }
        return 0
    }

    /** مهره: گوی‌های براق جدا از هم، مثل رشتهٔ مروارید. */
    private fun pearls(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_BEADS)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 1.25f, 120))
        for ((i, f) in fr.withIndex()) {
            val c = if (i % 2 == 0) color else shade(color, 0.93f)
            out.add(Stamp(f.x, f.y, 0f, m, 0f, 0.3f, 0f, s * 0.62f, c, a, 0.95f, s * 0.55f))
        }
        return (a * 0.16f).toInt()
    }

    /** مکعب‌های جدا که هر کدام زاویهٔ خودش را دارد. */
    private fun cubes(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_CUBES)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 1.5f, 90))
        val c2 = hueShift(color, 30f)
        for ((i, f) in fr.withIndex()) {
            val c = if (i % 2 == 0) color else c2
            out.add(Stamp(f.x, f.y, 0f, m, i * 0.7f + 0.4f, 0.55f + (i % 3) * 0.2f, i * 0.35f, s * 0.75f, c, a, 0.5f, s * 0.5f))
        }
        return (a * 0.16f).toInt()
    }

    /** ستاره‌های پنج‌پر سه‌بعدی. */
    private fun stars(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_STAR)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 1.6f, 90))
        val twoPi = 2f * PI.toFloat()
        for ((i, f) in fr.withIndex()) {
            val c = shade(color, 0.9f + 0.2f * hr(i, 1))
            out.add(Stamp(f.x, f.y, 0f, m, hr(i, 2) * twoPi, 0.5f, hr(i, 3) * twoPi, s * 0.9f, c, a, 0.8f, s * 0.5f))
        }
        return (a * 0.14f).toInt()
    }

    /** روبان تخت: نوار نازکی که در طول مسیر می‌پیچد و دو رو دارد. */
    private fun ribbon(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_RIBBON)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.5f, 200))
        val back = shade(color, 0.6f)
        for (f in fr) {
            val tw = f.dist / (s * 3f)
            val c = if (cos(tw) >= 0f) color else back
            out.add(Stamp(f.x, f.y, 0f, m, 0f, 0.9f * sin(tw), -f.ang, s * 1f, c, a, 0.6f, 0f))
        }
        return 0
    }

    /** طناب دوتاب: دو رشتهٔ دانه‌دار که دور هم می‌پیچند. */
    private fun rope(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_ROPE)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.4f, 140))
        for (f in fr) {
            val nx = -sin(f.ang)
            val ny = cos(f.ang)
            val th = f.dist / (s * 1.2f)
            for (k in 0..1) {
                val ph = th + k * PI.toFloat()
                val off = sin(ph) * s * 0.45f
                val d = cos(ph)
                out.add(
                    Stamp(
                        f.x + nx * off, f.y + ny * off, d * s * 0.3f, m, 0f, 0f, 0f,
                        s * 0.36f, shade(color, 0.85f + 0.2f * d), a, 0.6f, 0f
                    )
                )
            }
        }
        return 0
    }

    /** نگین‌های تراش‌خوردهٔ براق با رنگ‌های نزدیک به هم. */
    private fun gems(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_GEM)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 1.4f, 90))
        for ((i, f) in fr.withIndex()) {
            val c = hueShift(color, ((i % 3) - 1) * 18f)
            out.add(Stamp(f.x, f.y, 0f, m, i * 0.9f, 0.45f, (hr(i, 1) - 0.5f) * 0.8f, s * 0.85f, c, a, 1f, s * 0.5f))
        }
        return (a * 0.14f).toInt()
    }

    /** هایلایتر: نوار پهن و شفاف که زیرش دیده می‌شود. */
    private fun highlighter(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_HIGHLIGHT)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.2f, 240))
        val al = (a * 0.3f).toInt().coerceAtLeast(8).coerceAtMost(a)
        for (f in fr) {
            out.add(Stamp(f.x, f.y, 0f, m, 0f, 1.2f, -1.2f, s * 1.8f, color, al, 0.1f, 0f))
        }
        return 0
    }

    // ---------------------------------------------------------------- پیش‌نمایش نوار قلم

    /** پیش‌نمایش ثابت: همان رسم واقعی روی یک مسیر موج‌دار کوتاه. */
    fun renderPreview(canvas: Canvas, pen: DesignPen, w: Float, h: Float) {
        val spec = byId[pen.id] ?: return
        val pts = ArrayList<StrokePoint>()
        val n = 18
        for (i in 0..n) {
            val u = i / n.toFloat()
            pts.add(StrokePoint(w * (0.16f + 0.68f * u), h * 0.56f + sin(u * PI.toFloat() * 1.6f) * h * 0.1f, 0L))
        }
        canvas.save()
        canvas.clipRect(RectF(2f, 2f, w - 2f, h - 2f))
        val size = if (spec.variant == V_PIXEL) h * 0.17f else h * 0.19f
        draw(canvas, pts, pen, spec.color, size, 255)
        canvas.restore()
    }
}
