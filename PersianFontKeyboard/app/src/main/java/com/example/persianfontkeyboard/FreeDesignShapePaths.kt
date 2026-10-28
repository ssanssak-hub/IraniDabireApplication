package com.example.persianfontkeyboard

import android.graphics.Path
import android.graphics.RectF
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * مسیر شکل‌های ریاضی و هندسیِ طراحی آزاد؛ همه داخل کادر (l,t,r,b) رسم می‌شوند و با کشیدن کادر
 * کوچک و بزرگ می‌شوند. شکل‌های پایهٔ خط، مستطیل، بیضی و پیکان در خود بوم رسم می‌شوند.
 */
object FreeDesignShapePaths {

    /** ترتیب و نام فارسی شکل‌ها در فهرست انتخاب. */
    val menu: List<Pair<FreeDesignShapeType, String>> = listOf(
        FreeDesignShapeType.LINE to "خط صاف",
        FreeDesignShapeType.RECTANGLE to "مربع / مستطیل",
        FreeDesignShapeType.OVAL to "دایره / بیضی",
        FreeDesignShapeType.ARROW to "پیکان",
        FreeDesignShapeType.DOUBLE_ARROW to "پیکان دوطرفه",
        FreeDesignShapeType.TRIANGLE to "مثلث",
        FreeDesignShapeType.RIGHT_TRIANGLE to "مثلث قائم‌الزاویه",
        FreeDesignShapeType.DIAMOND to "لوزی",
        FreeDesignShapeType.PARALLELOGRAM to "متوازی‌الاضلاع",
        FreeDesignShapeType.TRAPEZOID to "ذوزنقه",
        FreeDesignShapeType.ROUNDED_RECT to "مستطیل گوشه‌گرد",
        FreeDesignShapeType.PENTAGON to "پنج‌ضلعی",
        FreeDesignShapeType.HEXAGON to "شش‌ضلعی",
        FreeDesignShapeType.HEPTAGON to "هفت‌ضلعی",
        FreeDesignShapeType.OCTAGON to "هشت‌ضلعی",
        FreeDesignShapeType.STAR5 to "ستارهٔ پنج‌پر",
        FreeDesignShapeType.STAR6 to "ستارهٔ شش‌پر",
        FreeDesignShapeType.STAR8 to "ستارهٔ هشت‌پر",
        FreeDesignShapeType.CROSS to "به‌علاوه (+)",
        FreeDesignShapeType.CHEVRON to "شورون",
        FreeDesignShapeType.SEMICIRCLE to "نیم‌دایره",
        FreeDesignShapeType.QUARTER_ARC to "کمان ربع‌دایره",
        FreeDesignShapeType.RING to "حلقه (دو دایرهٔ هم‌مرکز)",
        FreeDesignShapeType.CRESCENT to "هلال",
        FreeDesignShapeType.HEART to "قلب",
        FreeDesignShapeType.SINE_WAVE to "موج سینوسی",
        FreeDesignShapeType.PARABOLA to "سهمی",
        FreeDesignShapeType.SPIRAL to "مارپیچ",
        FreeDesignShapeType.INFINITY to "بی‌نهایت (∞)",
        FreeDesignShapeType.AXES to "محورهای مختصات"
    )

    fun title(type: FreeDesignShapeType): String = menu.firstOrNull { it.first == type }?.second ?: type.name

    /** مسیر شکل؛ برای LINE/RECTANGLE/OVAL/ARROW که بوم خودش می‌کشد null برمی‌گردد. */
    fun path(type: FreeDesignShapeType, l: Float, t: Float, r: Float, b: Float): Path? {
        val w = r - l
        val h = b - t
        fun poly(vararg n: Float): Path {
            val p = Path()
            var i = 0
            while (i + 1 < n.size) {
                val x = l + n[i] * w
                val y = t + n[i + 1] * h
                if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
                i += 2
            }
            p.close()
            return p
        }
        fun regular(n: Int, rot: Double = -PI / 2): Path {
            val p = Path()
            for (i in 0 until n) {
                val a = rot + 2 * PI * i / n
                val x = l + (0.5f + 0.5f * cos(a).toFloat()) * w
                val y = t + (0.5f + 0.5f * sin(a).toFloat()) * h
                if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
            }
            p.close()
            return p
        }
        fun star(points: Int, inner: Float): Path {
            val p = Path()
            for (i in 0 until points * 2) {
                val rad = if (i % 2 == 0) 0.5f else 0.5f * inner
                val a = -PI / 2 + PI * i / points
                val x = l + (0.5f + rad * cos(a).toFloat()) * w
                val y = t + (0.5f + rad * sin(a).toFloat()) * h
                if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
            }
            p.close()
            return p
        }
        fun curve(steps: Int, f: (Float) -> Pair<Float, Float>): Path {
            val p = Path()
            for (i in 0..steps) {
                val (nx, ny) = f(i / steps.toFloat())
                val x = l + nx * w
                val y = t + ny * h
                if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
            }
            return p
        }
        fun line(p: Path, x1: Float, y1: Float, x2: Float, y2: Float) {
            p.moveTo(l + x1 * w, t + y1 * h); p.lineTo(l + x2 * w, t + y2 * h)
        }
        val minSide = minOf(kotlin.math.abs(w), kotlin.math.abs(h))
        return when (type) {
            FreeDesignShapeType.LINE, FreeDesignShapeType.RECTANGLE,
            FreeDesignShapeType.OVAL, FreeDesignShapeType.ARROW -> null
            FreeDesignShapeType.TRIANGLE -> poly(.5f, 0f, 1f, 1f, 0f, 1f)
            FreeDesignShapeType.RIGHT_TRIANGLE -> poly(0f, 0f, 0f, 1f, 1f, 1f)
            FreeDesignShapeType.DIAMOND -> poly(.5f, 0f, 1f, .5f, .5f, 1f, 0f, .5f)
            FreeDesignShapeType.PARALLELOGRAM -> poly(.25f, 0f, 1f, 0f, .75f, 1f, 0f, 1f)
            FreeDesignShapeType.TRAPEZOID -> poly(.2f, 0f, .8f, 0f, 1f, 1f, 0f, 1f)
            FreeDesignShapeType.ROUNDED_RECT -> Path().apply {
                val rad = minSide * 0.22f
                addRoundRect(RectF(l, t, r, b), rad, rad, Path.Direction.CW)
            }
            FreeDesignShapeType.PENTAGON -> regular(5)
            FreeDesignShapeType.HEXAGON -> regular(6, 0.0)
            FreeDesignShapeType.HEPTAGON -> regular(7)
            FreeDesignShapeType.OCTAGON -> regular(8, PI / 8)
            FreeDesignShapeType.STAR5 -> star(5, 0.382f)
            FreeDesignShapeType.STAR6 -> star(6, 0.58f)
            FreeDesignShapeType.STAR8 -> star(8, 0.7f)
            FreeDesignShapeType.CROSS -> poly(
                .35f, 0f, .65f, 0f, .65f, .35f, 1f, .35f, 1f, .65f, .65f, .65f,
                .65f, 1f, .35f, 1f, .35f, .65f, 0f, .65f, 0f, .35f, .35f, .35f
            )
            FreeDesignShapeType.CHEVRON -> poly(0f, 0f, .6f, 0f, 1f, .5f, .6f, 1f, 0f, 1f, .4f, .5f)
            FreeDesignShapeType.SEMICIRCLE -> Path().apply {
                arcTo(RectF(l, t, r, t + h * 2f), 180f, 180f)
                close()
            }
            FreeDesignShapeType.QUARTER_ARC -> Path().apply {
                arcTo(RectF(l - w, t, l + w, b + h), 270f, 90f)
            }
            FreeDesignShapeType.RING -> Path().apply {
                addOval(RectF(l, t, r, b), Path.Direction.CW)
                val ix = w * 0.22f
                val iy = h * 0.22f
                addOval(RectF(l + ix, t + iy, r - ix, b - iy), Path.Direction.CCW)
                fillType = Path.FillType.EVEN_ODD
            }
            FreeDesignShapeType.CRESCENT -> {
                val outer = Path().apply { addOval(RectF(l, t, r, b), Path.Direction.CW) }
                val cut = Path().apply { addOval(RectF(l + w * 0.28f, t - h * 0.04f, r + w * 0.12f, b + h * 0.04f), Path.Direction.CW) }
                outer.op(cut, Path.Op.DIFFERENCE)
                outer
            }
            FreeDesignShapeType.HEART -> Path().apply {
                moveTo(l + w * .5f, t + h * .95f)
                cubicTo(l - w * .1f, t + h * .55f, l + w * .05f, t - h * .05f, l + w * .5f, t + h * .28f)
                cubicTo(l + w * .95f, t - h * .05f, l + w * 1.1f, t + h * .55f, l + w * .5f, t + h * .95f)
                close()
            }
            FreeDesignShapeType.SINE_WAVE -> curve(120) { u ->
                u to (0.5f - 0.5f * sin(u * 4f * PI.toFloat()))
            }
            FreeDesignShapeType.PARABOLA -> curve(80) { u ->
                val x = u * 2f - 1f
                u to (x * x)
            }
            FreeDesignShapeType.SPIRAL -> curve(220) { u ->
                val a = u * 6f * PI.toFloat()
                val rad = 0.5f * u
                (0.5f + rad * cos(a)) to (0.5f + rad * sin(a))
            }
            FreeDesignShapeType.INFINITY -> curve(160) { u ->
                val a = u * 2f * PI.toFloat()
                val d = 1f + sin(a) * sin(a)
                (0.5f + 0.5f * cos(a) / d * 1.0f) to (0.5f + 0.5f * sin(a) * cos(a) / d * 1.9f)
            }
            FreeDesignShapeType.DOUBLE_ARROW -> Path().apply {
                line(this, 0f, .5f, 1f, .5f)
                line(this, 0f, .5f, .1f, .5f - .3f); line(this, 0f, .5f, .1f, .5f + .3f)
                line(this, 1f, .5f, .9f, .5f - .3f); line(this, 1f, .5f, .9f, .5f + .3f)
            }
            FreeDesignShapeType.AXES -> Path().apply {
                line(this, 0f, .5f, 1f, .5f)
                line(this, .5f, 1f, .5f, 0f)
                line(this, 1f, .5f, .94f, .46f); line(this, 1f, .5f, .94f, .54f)
                line(this, .5f, 0f, .46f, .06f); line(this, .5f, 0f, .54f, .06f)
            }
        }
    }
}
