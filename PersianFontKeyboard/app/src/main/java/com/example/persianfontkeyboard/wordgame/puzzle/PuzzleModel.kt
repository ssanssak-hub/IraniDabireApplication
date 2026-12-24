package com.example.persianfontkeyboard.wordgame.puzzle

import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * «مدل پازل»: شکل قطعه‌ها و روش حل. خالص و بدون اندروید.
 * [turns] > 0 یعنی قطعه‌ها جابه‌جا نمی‌شوند و باید چرخانده شوند.
 * شناسه‌ها در حافظهٔ گوشی ذخیره می‌شوند؛ عوضشان نکنید.
 */
enum class PuzzleModel(val id: String, val icon: String, val fa: String, val en: String, val turns: Int = 0) {
    SQUARE("square", "🟦", "مربع", "Squares"),
    RECT("rect", "▭", "مستطیل", "Rectangles"),
    JIGSAW("jigsaw", "🧩", "دندانه‌دار (جیگ‌سا)", "Jigsaw"),
    RINGS("rings", "⭕", "دایره (حلقه‌های چرخان)", "Circle (rotating rings)", 12),
    SPIN("spin", "🔄", "کاشی چرخان", "Rotating tiles", 4),
    DIAMOND("diamond", "🔷", "لوزی", "Diamonds"),
    TRAPEZOID("trapezoid", "⏢", "ذوزنقه", "Trapezoids"),
    TRIANGLE("triangle", "🔺", "مثلث", "Triangles"),
    HEXAGON("hexagon", "⬢", "شش‌ضلعی", "Hexagons"),
    LEAF("leaf", "🍃", "برگ", "Leaves"),
    FLOWER("flower", "🌸", "گل", "Flowers"),
    HEART("heart", "❤️", "قلب", "Hearts"),
    STAR("star", "⭐", "ستاره", "Stars");

    val rotates: Boolean get() = turns > 0

    fun cols(n: Int): Int = n
    fun rows(n: Int): Int = if (this == RECT) n + maxOf(1, n / 2) else n

    /** تعداد قطعه‌ها (در حلقه‌ها هر حلقه یک قطعه است). */
    fun count(n: Int): Int = if (this == RINGS) n else cols(n) * rows(n)

    /** آیا قطعهٔ جای [i] درست نشسته است؟ (در مدل چرخشی مقدار = چند گام چرخیده). */
    fun isHome(perm: IntArray, i: Int): Boolean = if (rotates) perm[i] == 0 else perm[i] == i

    fun isSolved(perm: IntArray): Boolean = perm.indices.all { isHome(perm, it) }

    /** درهم‌ریختن: چرخشی‌ها همه ناجور؛ جابه‌جایی‌ها حداکثر یک‌سوم قطعه‌ها از اول درست. */
    fun scramble(n: Int, rnd: Random = Random()): IntArray {
        val total = count(n)
        if (rotates) return IntArray(total) { 1 + rnd.nextInt(turns - 1) }
        val p = IntArray(total) { it }
        do {
            for (i in total - 1 downTo 1) {
                val j = rnd.nextInt(i + 1)
                val t = p[i]; p[i] = p[j]; p[j] = t
            }
        } while (p.indices.count { p[it] == it } > total / 3)
        return p
    }

    /** دادهٔ ذخیره‌شده معتبر است؟ */
    fun isValid(n: Int, perm: IntArray): Boolean {
        if (perm.size != count(n)) return false
        if (rotates) return perm.all { it in 0 until turns }
        val seen = BooleanArray(perm.size)
        for (v in perm) {
            if (v < 0 || v >= perm.size || seen[v]) return false
            seen[v] = true
        }
        return true
    }

    companion object {
        fun of(id: String?): PuzzleModel = values().firstOrNull { it.id == id } ?: SQUARE
    }
}

/**
 * دور هر قطعه به‌صورت چندضلعی در مختصات خانهٔ خودش (۰ تا ۱)، آرایهٔ x,y پشت‌سرهم.
 * دندانه‌ها و نوک گلبرگ‌ها کمی از خانه بیرون می‌زنند.
 */
object PuzzleShapes {
    private val SQUARE = floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f)

    fun outline(model: PuzzleModel, piece: Int, n: Int): FloatArray = when (model) {
        PuzzleModel.DIAMOND -> floatArrayOf(.5f, -.06f, 1.06f, .5f, .5f, 1.06f, -.06f, .5f)
        PuzzleModel.TRAPEZOID -> floatArrayOf(.22f, .04f, .78f, .04f, 1.02f, .96f, -.02f, .96f)
        PuzzleModel.TRIANGLE -> floatArrayOf(.5f, -.04f, 1.06f, .98f, -.06f, .98f)
        PuzzleModel.HEXAGON -> floatArrayOf(.25f, .02f, .75f, .02f, 1.02f, .5f, .75f, .98f, .25f, .98f, -.02f, .5f)
        PuzzleModel.LEAF -> path(.04f, .96f) {
            curve(-.06f, .3f, .35f, -.05f, .96f, .04f)
            curve(1.05f, .65f, .7f, 1.06f, .04f, .96f)
        }
        PuzzleModel.HEART -> path(.5f, .2f) {
            curve(.62f, -.08f, 1.05f, -.02f, 1.03f, .34f)
            curve(1.02f, .62f, .72f, .8f, .5f, 1.02f)
            curve(.28f, .8f, -.02f, .62f, -.03f, .34f)
            curve(-.05f, -.02f, .38f, -.08f, .5f, .2f)
        }
        PuzzleModel.FLOWER -> polar(72) { a -> .46f + .08f * cos(6f * a) }
        PuzzleModel.STAR -> polar(10) { a -> if (Math.round(a / (PI / 5)) % 2L == 0L) .6f else .37f }
        PuzzleModel.JIGSAW -> jigsaw(piece / model.cols(n), piece % model.cols(n), model.rows(n), model.cols(n))
        else -> SQUARE
    }

    /** نقطه‌ها دور مرکز خانه؛ زاویهٔ صفر رو به بالا. */
    private fun polar(points: Int, radius: (Float) -> Float): FloatArray {
        val out = FloatArray(points * 2)
        for (i in 0 until points) {
            val a = (2 * PI * i / points).toFloat()
            val r = radius(a)
            out[i * 2] = .5f + r * sin(a)
            out[i * 2 + 1] = .5f - r * cos(a)
        }
        return out
    }

    private class Poly(x: Float, y: Float) {
        val pts = ArrayList<Float>().apply { add(x); add(y) }
        fun line(x: Float, y: Float) { pts.add(x); pts.add(y) }
        fun curve(x1: Float, y1: Float, x2: Float, y2: Float, x: Float, y: Float, steps: Int = 12) {
            val x0 = pts[pts.size - 2]
            val y0 = pts[pts.size - 1]
            for (i in 1..steps) {
                val t = i / steps.toFloat()
                val u = 1f - t
                line(
                    u * u * u * x0 + 3 * u * u * t * x1 + 3 * u * t * t * x2 + t * t * t * x,
                    u * u * u * y0 + 3 * u * u * t * y1 + 3 * u * t * t * y2 + t * t * t * y
                )
            }
        }
    }

    private fun path(x: Float, y: Float, build: Poly.() -> Unit): FloatArray = Poly(x, y).apply(build).pts.toFloatArray()

    /** جهت دندانهٔ هر درز (۱ یا ۱-)؛ ثابت است تا بازی نیمه‌کاره همان شکل‌ها را داشته باشد. */
    private fun tabSign(r: Int, c: Int, salt: Int): Float = if (((r * 7 + c * 13 + r * c + salt) % 5) % 2 == 0) 1f else -1f

    /** دندانه روی ضلع از (x0,y0) تا (x1,y1)؛ (ox,oy) سمت مثبت دندانه؛ s=0 یعنی لبهٔ صاف. */
    private fun Poly.edge(x0: Float, y0: Float, x1: Float, y1: Float, ox: Float, oy: Float, s: Float) {
        if (s == 0f) { line(x1, y1); return }
        fun x(t: Float, h: Float) = x0 + (x1 - x0) * t + ox * h * s
        fun y(t: Float, h: Float) = y0 + (y1 - y0) * t + oy * h * s
        line(x(.38f, 0f), y(.38f, 0f))
        curve(x(.46f, 0f), y(.46f, 0f), x(.28f, .22f), y(.28f, .22f), x(.5f, .22f), y(.5f, .22f), 8)
        curve(x(.72f, .22f), y(.72f, .22f), x(.54f, 0f), y(.54f, 0f), x(.62f, 0f), y(.62f, 0f), 8)
        line(x1, y1)
    }

    // هر درز مشترک یک علامت و یک جهت دارد تا دندانهٔ یکی دقیقاً در گودی دیگری بنشیند
    private fun jigsaw(r: Int, c: Int, rows: Int, cols: Int): FloatArray = path(0f, 0f) {
        edge(0f, 0f, 1f, 0f, 0f, 1f, if (r == 0) 0f else tabSign(r - 1, c, 0))
        edge(1f, 0f, 1f, 1f, 1f, 0f, if (c == cols - 1) 0f else tabSign(r, c, 1))
        edge(1f, 1f, 0f, 1f, 0f, 1f, if (r == rows - 1) 0f else tabSign(r, c, 0))
        edge(0f, 1f, 0f, 0f, 1f, 0f, if (c == 0) 0f else tabSign(r, c - 1, 1))
    }
}
