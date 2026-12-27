package com.example.persianfontkeyboard.dictionary.vr

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** سازندهٔ شبکهٔ (مش) مثلثی؛ هر رأس: موقعیت(۳) + نرمال(۳) + uv(۲) + رنگ(۳) = ۱۱ عدد. */
internal class VrMeshBuilder {
    companion object { const val STRIDE_FLOATS = 11 }

    private var a = FloatArray(1 shl 14)
    var size = 0
        private set
    val vertexCount: Int get() = size / STRIDE_FLOATS

    fun toArray(): FloatArray = a.copyOf(size)

    fun v(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float, u: Float, v: Float, r: Float, g: Float, b: Float) {
        if (size + STRIDE_FLOATS > a.size) a = a.copyOf(a.size * 2)
        a[size++] = x; a[size++] = y; a[size++] = z
        a[size++] = nx; a[size++] = ny; a[size++] = nz
        a[size++] = u; a[size++] = v
        a[size++] = r; a[size++] = g; a[size++] = b
    }

    /** چهارضلعی با گوشه‌های bl, br, tr, tl و یک نرمال. */
    fun quad(
        x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float, x3: Float, y3: Float, z3: Float,
        nx: Float, ny: Float, nz: Float, uMax: Float, vMax: Float, r: Float, g: Float, b: Float
    ) {
        v(x0, y0, z0, nx, ny, nz, 0f, 0f, r, g, b)
        v(x1, y1, z1, nx, ny, nz, uMax, 0f, r, g, b)
        v(x2, y2, z2, nx, ny, nz, uMax, vMax, r, g, b)
        v(x0, y0, z0, nx, ny, nz, 0f, 0f, r, g, b)
        v(x2, y2, z2, nx, ny, nz, uMax, vMax, r, g, b)
        v(x3, y3, z3, nx, ny, nz, 0f, vMax, r, g, b)
    }

    /** مثلث با نرمال محاسبه‌شده (رو به بیرون نسبت به مبدأ مدل؛ مناسب شکل‌های محدب). */
    fun tri(p0: FloatArray, p1: FloatArray, p2: FloatArray, r: Float = 1f, g: Float = 1f, bl: Float = 1f) {
        val ux = p1[0] - p0[0]; val uy = p1[1] - p0[1]; val uz = p1[2] - p0[2]
        val vx = p2[0] - p0[0]; val vy = p2[1] - p0[1]; val vz = p2[2] - p0[2]
        var nx = uy * vz - uz * vy
        var ny = uz * vx - ux * vz
        var nz = ux * vy - uy * vx
        val l = sqrt(nx * nx + ny * ny + nz * nz)
        if (l < 1e-6f) return
        nx /= l; ny /= l; nz /= l
        val cx = (p0[0] + p1[0] + p2[0]) / 3f
        val cy = (p0[1] + p1[1] + p2[1]) / 3f
        val cz = (p0[2] + p1[2] + p2[2]) / 3f
        if (nx * cx + ny * cy + nz * cz < 0f) { nx = -nx; ny = -ny; nz = -nz }
        v(p0[0], p0[1], p0[2], nx, ny, nz, 0f, 0f, r, g, bl)
        v(p1[0], p1[1], p1[2], nx, ny, nz, 0f, 0f, r, g, bl)
        v(p2[0], p2[1], p2[2], nx, ny, nz, 0f, 0f, r, g, bl)
    }

    /** تیرک با مقطع مربع (ضخامت [thick]) بین دو نقطهٔ دلخواه؛ برای حلقه، زنجیر و میله. */
    fun beam(
        x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float,
        thick: Float, r: Float, g: Float, b: Float
    ) {
        var dx = x1 - x0; var dy = y1 - y0; var dz = z1 - z0
        val len = sqrt(dx * dx + dy * dy + dz * dz)
        if (len < 1e-4f) return
        dx /= len; dy /= len; dz /= len
        // محور کمکی: برای تیرک تقریباً عمودی X، وگرنه Y
        val vertical = abs(dy) > 0.9f
        val ax = if (vertical) 1f else 0f
        val ay = if (vertical) 0f else 1f
        var ux = -dz * ay
        var uy = dz * ax
        var uz = dx * ay - dy * ax
        val ul = sqrt(ux * ux + uy * uy + uz * uz)
        if (ul < 1e-5f) return
        ux /= ul; uy /= ul; uz /= ul
        val vx = dy * uz - dz * uy
        val vy = dz * ux - dx * uz
        val vz = dx * uy - dy * ux
        val h = thick / 2f
        val su = floatArrayOf(-1f, 1f, 1f, -1f)
        val sv = floatArrayOf(-1f, -1f, 1f, 1f)
        for (i in 0 until 4) {
            val j = (i + 1) % 4
            val ox0 = (ux * su[i] + vx * sv[i]) * h; val oy0 = (uy * su[i] + vy * sv[i]) * h; val oz0 = (uz * su[i] + vz * sv[i]) * h
            val ox1 = (ux * su[j] + vx * sv[j]) * h; val oy1 = (uy * su[j] + vy * sv[j]) * h; val oz1 = (uz * su[j] + vz * sv[j]) * h
            var nx = ox0 + ox1; var ny = oy0 + oy1; var nz = oz0 + oz1
            val nl = sqrt(nx * nx + ny * ny + nz * nz)
            if (nl > 1e-6f) { nx /= nl; ny /= nl; nz /= nl }
            quad(
                x0 + ox0, y0 + oy0, z0 + oz0, x0 + ox1, y0 + oy1, z0 + oz1,
                x1 + ox1, y1 + oy1, z1 + oz1, x1 + ox0, y1 + oy0, z1 + oz0,
                nx, ny, nz, 1f, 1f, r, g, b
            )
        }
    }

    /** حلقه (یا قرص، اگر [r0] = ۰) افقی روی کف/سقف در ارتفاع [y]. */
    fun disc(cx: Float, y: Float, cz: Float, r0: Float, r1: Float, seg: Int, r: Float, g: Float, b: Float) {
        for (i in 0 until seg) {
            val a0 = (2.0 * PI * i / seg).toFloat()
            val a1 = (2.0 * PI * (i + 1) / seg).toFloat()
            quad(
                cx + cos(a0) * r0, y, cz + sin(a0) * r0, cx + cos(a1) * r0, y, cz + sin(a1) * r0,
                cx + cos(a1) * r1, y, cz + sin(a1) * r1, cx + cos(a0) * r1, y, cz + sin(a0) * r1,
                0f, 1f, 0f, 1f, 1f, r, g, b
            )
        }
    }

    /** جعبه با مرکز و اندازهٔ کامل؛ [tile] = اندازهٔ یک تکرار بافت (متر). */
    fun box(cx: Float, cy: Float, cz: Float, sx: Float, sy: Float, sz: Float, r: Float, g: Float, b: Float, tile: Float = 2f) {
        val x0 = cx - sx / 2; val x1 = cx + sx / 2
        val y0 = cy - sy / 2; val y1 = cy + sy / 2
        val z0 = cz - sz / 2; val z1 = cz + sz / 2
        quad(x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, 0f, 0f, 1f, sx / tile, sy / tile, r, g, b)
        quad(x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, 0f, 0f, -1f, sx / tile, sy / tile, r, g, b)
        quad(x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, 1f, 0f, 0f, sz / tile, sy / tile, r, g, b)
        quad(x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, -1f, 0f, 0f, sz / tile, sy / tile, r, g, b)
        quad(x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, 0f, 1f, 0f, sx / tile, sz / tile, r, g, b)
        quad(x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, 0f, -1f, 0f, sx / tile, sz / tile, r, g, b)
    }

    /**
     * بدنهٔ چرخشی توپر دور محور عمودی: [prof] جفت‌های (ارتفاع، شعاع) از پایین به بالا؛ [flutes] شیارِ
     * فرورفته با عمق نسبیِ [depth] که داخلشان سایه می‌خورد. بالا و پایین بسته است.
     */
    fun revolve(cx: Float, cz: Float, prof: FloatArray, flutes: Int, depth: Float, r: Float, g: Float, b: Float) {
        val seg = if (flutes > 0) flutes * 4 else 24
        fun put(i: Int, s: Int, cap: Float) {
            val a = (2.0 * PI * s / seg).toFloat()
            val cut = if (flutes > 0) kotlin.math.abs(sin(a * flutes / 2f)) else 1f   // ۰ = لبهٔ تیز، ۱ = ته شیار
            val rad = prof[i * 2 + 1] * (1f - depth * cut)
            val sh = if (cap != 0f) 0.95f else 1f - depth * 4f * cut
            v(cx + cos(a) * rad, prof[i * 2], cz + sin(a) * rad, if (cap != 0f) 0f else cos(a), cap, if (cap != 0f) 0f else sin(a),
                s * 1.6f / seg, prof[i * 2] / 2f, r * sh, g * sh, b * sh)
        }
        val n = prof.size / 2
        for (s in 0 until seg) {
            for (i in 0 until n - 1) { put(i, s, 0f); put(i + 1, s, 0f); put(i + 1, s + 1, 0f); put(i, s, 0f); put(i + 1, s + 1, 0f); put(i, s + 1, 0f) }
            for ((i, up) in listOf(0 to -1f, n - 1 to 1f)) {
                v(cx, prof[i * 2], cz, 0f, up, 0f, 0.5f, 0.5f, r, g, b); put(i, s, up); put(i, s + 1, up)
            }
        }
    }

    /**
     * استوانه؛ [axis] ۰=X ، ۱=Y ، ۲=Z. حلقهٔ آغازین در (cx,cy,cz) است و به اندازهٔ [length] در جهت محور ادامه دارد.
     */
    fun cylinder(
        cx: Float, cy: Float, cz: Float, radius: Float, length: Float, axis: Int, seg: Int,
        r: Float, g: Float, b: Float, tile: Float = 2f
    ) {
        val circ = (2.0 * PI * radius).toFloat() / tile
        for (i in 0 until seg) {
            val a0 = (2.0 * PI * i / seg).toFloat()
            val a1 = (2.0 * PI * (i + 1) / seg).toFloat()
            val c0 = cos(a0); val s0 = sin(a0)
            val c1 = cos(a1); val s1 = sin(a1)
            val u0 = circ * i / seg; val u1 = circ * (i + 1) / seg
            val vm = length / tile
            // چهار گوشه: (a0,0) (a1,0) (a1,L) (a0,L)
            fun px(c: Float, s: Float, t: Float) = when (axis) { 0 -> cx + t; 1 -> cx + c * radius; else -> cx + c * radius }
            fun py(c: Float, s: Float, t: Float) = when (axis) { 0 -> cy + c * radius; 1 -> cy + t; else -> cy + s * radius }
            fun pz(c: Float, s: Float, t: Float) = when (axis) { 0 -> cz + s * radius; 1 -> cz + s * radius; else -> cz + t }
            fun nxf(c: Float, s: Float) = when (axis) { 0 -> 0f; 1 -> c; else -> c }
            fun nyf(c: Float, s: Float) = when (axis) { 0 -> c; 1 -> 0f; else -> s }
            fun nzf(c: Float, s: Float) = when (axis) { 0 -> s; 1 -> s; else -> 0f }
            v(px(c0, s0, 0f), py(c0, s0, 0f), pz(c0, s0, 0f), nxf(c0, s0), nyf(c0, s0), nzf(c0, s0), u0, 0f, r, g, b)
            v(px(c1, s1, 0f), py(c1, s1, 0f), pz(c1, s1, 0f), nxf(c1, s1), nyf(c1, s1), nzf(c1, s1), u1, 0f, r, g, b)
            v(px(c1, s1, length), py(c1, s1, length), pz(c1, s1, length), nxf(c1, s1), nyf(c1, s1), nzf(c1, s1), u1, vm, r, g, b)
            v(px(c0, s0, 0f), py(c0, s0, 0f), pz(c0, s0, 0f), nxf(c0, s0), nyf(c0, s0), nzf(c0, s0), u0, 0f, r, g, b)
            v(px(c1, s1, length), py(c1, s1, length), pz(c1, s1, length), nxf(c1, s1), nyf(c1, s1), nzf(c1, s1), u1, vm, r, g, b)
            v(px(c0, s0, length), py(c0, s0, length), pz(c0, s0, length), nxf(c0, s0), nyf(c0, s0), nzf(c0, s0), u0, vm, r, g, b)
        }
        // دو سرِ بسته، تا ستون‌ها و تکه‌های افتاده لولهٔ توخالی دیده نشوند
        for (end in 0..1) {
            val t = length * end; val n = if (end == 0) -1f else 1f
            fun put(a: Float, rr: Float) {
                val c = cos(a) * rr; val d = sin(a) * rr
                v(if (axis == 0) cx + t else cx + c, if (axis == 1) cy + t else if (axis == 0) cy + c else cy + d,
                    if (axis == 2) cz + t else cz + d, if (axis == 0) n else 0f, if (axis == 1) n else 0f, if (axis == 2) n else 0f,
                    0.5f + c / tile, 0.5f + d / tile, r, g, b)
            }
            for (i in 0 until seg) {
                val a0 = (2.0 * PI * i / seg).toFloat(); val a1 = (2.0 * PI * (i + 1) / seg).toFloat()
                put(0f, 0f); put(a0, radius); put(a1, radius)
            }
        }
    }
}

/** سه دستهٔ هندسهٔ ایستای تالار (بر اساس بافت): سنگ، چوب، و ساده (سفید، با رنگ رأس). */
internal class VrSceneMeshes(val stone: FloatArray, val wood: FloatArray, val plain: FloatArray, val sky: FloatArray)

internal object VrSceneBuilder {

    private const val HX = VrHallLayout.HALF_X
    private const val HZ = VrHallLayout.HALF_Z
    private const val H = VrHallLayout.HEIGHT

    /**
     * [stands] = پایه‌های زیر بلورهای تعاملی را هم بساز. بلورها فقط در حالت عینک و OpenXR هستند؛
     * در نمایش عادی تنظیم‌ها در پنل ⚙ روی صفحه‌اند و تالار پایه و بلور ندارد.
     */
    fun build(theme: VrTheme = VrTheme.CLASSIC, stands: Boolean = true, ruin: Float = 0f): VrSceneMeshes {
        val stone = VrMeshBuilder()
        val wood = VrMeshBuilder()
        val plain = VrMeshBuilder()
        val sky = VrMeshBuilder()

        if (ruin > 0f) {
            ruins(stone, plain, sky, theme, 1f - ruin.coerceAtMost(1f))
            if (stands) pedestals(stone, plain, theme)
            return VrSceneMeshes(stone.toArray(), wood.toArray(), plain.toArray(), sky.toArray())
        }

        shell(stone, wood, sky, theme)
        columns(stone, plain, theme)
        frames(stone)
        doorway(stone, plain)
        carpet(plain, theme)
        medallion(plain, theme)
        beams(wood)
        shelves(wood, plain)
        torches(stone, wood)
        // تزئینات تازه
        frieze(plain, theme)
        if (stands) pedestals(stone, plain, theme)
        skirting(stone)
        if (theme == VrTheme.PERSEPOLIS) { persepolisDecor(plain, theme); cyrusCylinder(stone, plain, theme) }

        return VrSceneMeshes(stone.toArray(), wood.toArray(), plain.toArray(), sky.toArray())
    }

    /** نویز نرمِ دوبعدی ۰..۱ برای ابر و کوه؛ همیشه یکسان. */
    private fun noise(x: Float, y: Float): Float {
        fun h(i: Int, j: Int): Float {
            var n = i * 374761393 + j * 668265263
            n = (n xor (n ushr 13)) * 1274126177
            return ((n xor (n ushr 16)) and 1023) / 1023f
        }
        val i = kotlin.math.floor(x).toInt(); val j = kotlin.math.floor(y).toInt()
        var u = x - i; var v = y - j
        u = u * u * (3f - 2f * u); v = v * v * (3f - 2f * v)
        val top = h(i, j) + (h(i + 1, j) - h(i, j)) * u
        val bottom = h(i, j + 1) + (h(i + 1, j + 1) - h(i, j + 1)) * u
        return top + (bottom - top) * v
    }

    /** آسمان با ابرهای نرم، کوه رحمتِ چندلایه، سروها، علف و سنگ‌ریزه. */
    private fun landscape(plain: VrMeshBuilder, sky: VrMeshBuilder) {
        val f = 40f; val top = 30f
        fun skyV(x: Float, y: Float, z: Float) {
            val k = (y / top).coerceIn(0f, 1f)
            val cu = x * 0.09f + z * 0.05f; val cv = y * 0.22f + z * 0.07f
            val cloud = ((noise(cu, cv) * 0.65f + noise(cu * 3f, cv * 3f) * 0.35f - 0.5f) * 2.6f).coerceIn(0f, 1f) * (k * 4f).coerceAtMost(1f)
            fun mix(c: Float) = c + (0.97f - c) * cloud
            sky.v(x, y, z, 0f, -1f, 0f, 0f, 0f, mix(0.82f - 0.54f * k), mix(0.86f - 0.33f * k), mix(0.91f - 0.05f * k))
        }
        // هر وجه آسمان شبکه‌ای است تا ابرها نرم دیده شوند
        fun face(point: (Float, Float) -> FloatArray) {
            val nu = 32; val nv = 16
            for (i in 0 until nu) for (j in 0 until nv) {
                fun put(a: Int, b: Int) { val p = point(a / nu.toFloat(), b / nv.toFloat()); skyV(p[0], p[1], p[2]) }
                put(i, j); put(i + 1, j); put(i + 1, j + 1); put(i, j); put(i + 1, j + 1); put(i, j + 1)
            }
        }
        for (s in floatArrayOf(-f, f)) {
            face { u, v -> floatArrayOf(-f + 2f * f * u, -1f + (top + 1f) * v, s) }
            face { u, v -> floatArrayOf(s, -1f + (top + 1f) * v, -f + 2f * f * u) }
        }
        face { u, v -> floatArrayOf(-f + 2f * f * u, top, -f + 2f * f * v) }

        // سه رشته‌کوه پشت سر هم؛ دورترها کم‌رنگ و آبی‌تر
        for ((layer, spec) in listOf(floatArrayOf(-38f, 14f, 0.55f), floatArrayOf(-34f, 11f, 0.28f), floatArrayOf(-29f, 7.5f, 0f)).withIndex()) {
            val z = spec[0]; val peak = spec[1]; val haze = spec[2]
            fun ridge(x: Float) = peak * (0.35f + 0.5f * noise(x * 0.09f, layer * 7f) + 0.15f * noise(x * 0.35f, layer * 7f + 3f))
            var x = -40f
            while (x < 40f) {
                val h0 = ridge(x); val h1 = ridge(x + 1f)
                val shade = 0.9f + 0.2f * noise(x * 0.6f, layer.toFloat())
                val r = (0.50f * shade) * (1f - haze) + 0.68f * haze
                val g = (0.41f * shade) * (1f - haze) + 0.72f * haze
                val b = (0.31f * shade) * (1f - haze) + 0.80f * haze
                plain.tri(floatArrayOf(x, 0f, z), floatArrayOf(x + 1f, 0f, z), floatArrayOf(x + 1f, h1, z), r, g, b)
                plain.tri(floatArrayOf(x, 0f, z), floatArrayOf(x + 1f, h1, z), floatArrayOf(x, h0, z), r, g, b)
                x += 1f
            }
        }

        val rnd = Random(559)
        // سروها بیرون تالار
        for (side in floatArrayOf(-1f, 1f)) for (k in 0 until 9) {
            val x = side * (HX + 2.5f + rnd.nextFloat() * 6f); val z = -HZ + k * 3.4f + rnd.nextFloat() * 2f
            val h = 2.8f + rnd.nextFloat() * 2.6f; val g = 0.24f + rnd.nextFloat() * 0.1f
            plain.revolve(x, z, floatArrayOf(0f, 0.09f, 0.45f, 0.08f), 0, 0f, 0.36f, 0.24f, 0.15f)
            plain.revolve(x, z, floatArrayOf(0.4f, 0.12f, h * 0.3f, 0.48f, h * 0.55f, 0.4f, h * 0.8f, 0.22f, h, 0.01f), 9, 0.12f, g * 0.55f, g + 0.08f, g * 0.6f)
        }
        // دسته‌های علف خشک و سبز: بیشتر پای دیوارها و بیرون
        repeat(650) { n ->
            val inside = n < 200
            val x = if (inside) (if (rnd.nextBoolean()) 1f else -1f) * (HX - 0.1f - rnd.nextFloat() * rnd.nextFloat() * 2.5f) else (rnd.nextFloat() - 0.5f) * 36f
            val z = (rnd.nextFloat() - 0.5f) * (if (inside) HZ * 2f - 0.4f else 44f)
            val dry = rnd.nextFloat()
            repeat(4) {
                val bx = x + (rnd.nextFloat() - 0.5f) * 0.12f; val bz = z + (rnd.nextFloat() - 0.5f) * 0.12f
                val h = 0.07f + rnd.nextFloat() * 0.17f
                plain.tri(floatArrayOf(bx - 0.012f, 0f, bz), floatArrayOf(bx + 0.012f, 0f, bz),
                    floatArrayOf(bx + (rnd.nextFloat() - 0.5f) * 0.1f, h, bz + (rnd.nextFloat() - 0.5f) * 0.1f),
                    0.32f + 0.34f * dry, 0.42f + 0.14f * dry, 0.16f + 0.1f * dry)
            }
        }
        // سنگ‌ریزه
        repeat(220) {
            val x = (rnd.nextFloat() - 0.5f) * HX * 2.2f; val z = (rnd.nextFloat() - 0.5f) * HZ * 2.1f
            val s2 = 0.025f + rnd.nextFloat() * 0.055f; val t = 0.5f + rnd.nextFloat() * 0.22f
            plain.box(x, s2 * 0.25f, z, s2, s2 * 0.5f, s2 * (0.6f + rnd.nextFloat()), t, t * 0.92f, t * 0.8f, 1f)
        }
    }

    /** تخت جمشیدِ امروز: آسمان باز، دیوارهای فروریخته، ستون‌های شکسته و افتاده، و آوار. */
    private fun ruins(stone: VrMeshBuilder, plain: VrMeshBuilder, sky: VrMeshBuilder, theme: VrTheme, restore: Float) {
        /** بلندیِ نیمه‌بازسازی‌شده بین ویرانه و کامل. */
        fun up(broken: Float, full: Float) = broken + (full - broken) * restore
        val rnd = Random(330)   // ۳۳۰ پیش از میلاد، سال آتش‌سوزی؛ چیدمان همیشه یکسان است
        // دشت دورادور و سنگ‌فرش تالار
        stone.quad(-40f, -0.02f, 40f, 40f, -0.02f, 40f, 40f, -0.02f, -40f, -40f, -0.02f, -40f, 0f, 1f, 0f, 20f, 20f, 0.72f, 0.62f, 0.46f)
        stone.quad(-HX, 0f, HZ, HX, 0f, HZ, HX, 0f, -HZ, -HX, 0f, -HZ, 0f, 1f, 0f, HX, HZ, 0.80f, 0.74f, 0.66f)
        // آسمان روز: چهار دیوارهٔ دور و سقف
        landscape(plain, sky)

        // دیوارها: تکه‌سنگ‌های نیمه‌ریخته؛ پشت هر لوح آن‌قدر مانده که نوشته سر جایش باشد
        val slotZ = VrHallLayout.slots.filter { it.index < VrHallLayout.TEXT_SLOTS }.map { it.cz }.distinct()
        for (side in floatArrayOf(-1f, 1f)) {
            var z = -HZ
            while (z < HZ - 0.01f) {
                val c = z + 0.35f
                val h = up(if (slotZ.any { abs(c - it) < 1.95f }) 3.1f + rnd.nextFloat() * 0.35f else 0.5f + rnd.nextFloat() * 1.4f, VrHallLayout.HEIGHT)
                stone.box(side * (HX + 0.16f), h / 2f, c, 0.3f, h, 0.69f, 0.88f, 0.80f, 0.68f, 1f)
                z += 0.7f
            }
        }
        for (end in floatArrayOf(-1f, 1f)) {
            var x = -HX
            while (x < HX - 0.01f) {
                val c = x + 0.4f
                val half = if (end < 0f) 3.5f else 1.3f
                val h = up(if (abs(c) < half) 4.4f + rnd.nextFloat() * 0.3f else 0.5f + rnd.nextFloat() * 1.6f, VrHallLayout.HEIGHT)
                stone.box(c, h / 2f, end * (HZ + 0.16f), 0.79f, h, 0.3f, 0.86f, 0.78f, 0.66f, 1f)
                x += 0.8f
            }
        }

        // ستون‌ها: چندتا ایستاده، بیشترشان شکسته؛ تکه‌های استوانه‌ای کنارشان افتاده
        VrHallLayout.columns.forEachIndexed { i, c ->
            val x = c[0]; val z = c[1]
            val inward = if (x < 0f) 1f else -1f
            if (i == 1 || i == 6 || i == 9 || (i * 5 % 14) / 14f < restore) {   // ستون‌ها یکی‌یکی برپا می‌شوند
                persepolisColumn(stone, plain, x, z, theme.columnSegments)
                return@forEachIndexed
            }
            stone.box(x, 0.13f, z, 1.05f, 0.26f, 1.05f, 0.80f, 0.72f, 0.60f)
            stone.cylinder(x, 0.26f, z, 0.46f, 0.18f, 1, theme.columnSegments, 0.84f, 0.76f, 0.64f)
            val h = up(when { i == 3 || i == 12 -> 3.7f; i % 4 == 0 -> 0f; else -> 0.5f + rnd.nextFloat() * 2f }, 4.2f)
            if (h > 0f) {
                stone.cylinder(x, 0.44f, z, 0.31f, h, 1, theme.columnSegments, 0.90f, 0.82f, 0.70f)
                // لبهٔ دندانه‌دارِ شکستگی
                for (k in 0 until 9) {
                    val a0 = (2.0 * PI * k / 9).toFloat(); val a1 = (2.0 * PI * (k + 1) / 9).toFloat()
                    val am = (a0 + a1) / 2f
                    val y = 0.44f + h
                    plain.tri(floatArrayOf(x + cos(a0) * 0.31f, y, z + sin(a0) * 0.31f), floatArrayOf(x + cos(a1) * 0.31f, y, z + sin(a1) * 0.31f),
                        floatArrayOf(x + cos(am) * 0.22f, y + 0.08f + rnd.nextFloat() * 0.34f, z + sin(am) * 0.22f), 0.70f, 0.62f, 0.50f)
                }
            }
            if (i % 2 == 0) {   // دو تکهٔ افتاده، کج و جدا از هم
                stone.cylinder(x + inward * 0.55f, 0.31f, z + 0.5f, 0.31f, 1.1f, 2, theme.columnSegments, 0.86f, 0.78f, 0.66f)
                stone.cylinder(x + inward * 0.9f - 0.35f, 0.31f, z - 0.9f, 0.31f, 0.7f, 0, theme.columnSegments, 0.82f, 0.74f, 0.62f)
            }
        }
        // سرستونِ گاوِ افتاده
        for ((px, pz) in if (restore < 0.5f) listOf(5.3f to 2.1f, -5.2f to -6.6f) else emptyList()) {
            stone.box(px, 0.24f, pz, 1.3f, 0.45f, 0.45f, 0.82f, 0.74f, 0.62f)
            stone.box(px + 0.78f, 0.2f, pz + 0.1f, 0.34f, 0.38f, 0.34f, 0.84f, 0.76f, 0.64f)
        }
        // آوار
        repeat((260 * (1f - restore)).toInt()) {
            val alongWall = it % 3 != 0
            val x = if (alongWall) (if (rnd.nextBoolean()) 1f else -1f) * (5.6f + rnd.nextFloat() * 2.1f) else -5.5f + rnd.nextFloat() * 11f
            val z = -HZ + 0.4f + rnd.nextFloat() * (HZ * 2 - 0.8f)
            val s = if (alongWall) 0.1f + rnd.nextFloat() * 0.3f else 0.04f + rnd.nextFloat() * 0.09f
            val tone = 0.55f + rnd.nextFloat() * 0.3f
            stone.box(x, s * 0.3f, z, s, s * 0.6f, s * (0.6f + rnd.nextFloat()), tone, tone * 0.9f, tone * 0.75f, 1f)
        }
        // آنچه از نقش سربازان مانده (بعضی ریخته‌اند)
        for (side in floatArrayOf(-1f, 1f)) for (i in 0 until 34) {
            if (i % 5 == 3 || i % 7 == 2) continue
            val wx = side * (HX - 0.04f); val zc = -12.9f + i * 0.78f
            plain.box(wx, 0.42f, zc, 0.06f, 0.58f, 0.26f, 0.66f, 0.59f, 0.48f, 1f)
            plain.box(wx, 0.85f, zc, 0.07f, 0.30f, 0.30f, 0.62f, 0.55f, 0.45f, 1f)
            if (i % 3 != 0) plain.box(wx, 1.10f, zc - 0.03f, 0.07f, 0.13f, 0.13f, 0.66f, 0.59f, 0.48f, 1f)
        }
    }

    private fun shell(stone: VrMeshBuilder, wood: VrMeshBuilder, sky: VrMeshBuilder, theme: VrTheme) {
        // کف
        stone.quad(-HX, 0f, HZ, HX, 0f, HZ, HX, 0f, -HZ, -HX, 0f, -HZ, 0f, 1f, 0f, HX * 2 / 2f, HZ * 2 / 2f, 0.82f, 0.78f, 0.74f)
        // سقف: چوبی یا آسمان (با شیب رنگ از ورودی تا انتهای تالار)
        if (theme.ceiling == VrCeiling.WOOD) {
            wood.quad(-HX, H, -HZ, HX, H, -HZ, HX, H, HZ, -HX, H, HZ, 0f, -1f, 0f, HX * 2 / 2f, HZ * 2 / 2f, 0.55f, 0.5f, 0.46f)
        } else {
            val tr = rgbF(theme.skyTop, 0); val tg = rgbF(theme.skyTop, 1); val tb = rgbF(theme.skyTop, 2)
            val br = rgbF(theme.skyBottom, 0); val bg = rgbF(theme.skyBottom, 1); val bb = rgbF(theme.skyBottom, 2)
            sky.v(-HX, H, -HZ, 0f, -1f, 0f, 0f, 0f, tr, tg, tb)
            sky.v(HX, H, -HZ, 0f, -1f, 0f, 1f, 0f, tr, tg, tb)
            sky.v(HX, H, HZ, 0f, -1f, 0f, 1f, 1f, br, bg, bb)
            sky.v(-HX, H, -HZ, 0f, -1f, 0f, 0f, 0f, tr, tg, tb)
            sky.v(HX, H, HZ, 0f, -1f, 0f, 1f, 1f, br, bg, bb)
            sky.v(-HX, H, HZ, 0f, -1f, 0f, 0f, 1f, br, bg, bb)
        }
        // دیوار چپ / راست / انتها / ورودی (نرمال به سمت داخل)
        stone.quad(-HX, 0f, -HZ, -HX, 0f, HZ, -HX, H, HZ, -HX, H, -HZ, 1f, 0f, 0f, HZ * 2 / 2f, H / 2f, 0.92f, 0.88f, 0.84f)
        stone.quad(HX, 0f, HZ, HX, 0f, -HZ, HX, H, -HZ, HX, H, HZ, -1f, 0f, 0f, HZ * 2 / 2f, H / 2f, 0.92f, 0.88f, 0.84f)
        stone.quad(-HX, 0f, -HZ, HX, 0f, -HZ, HX, H, -HZ, -HX, H, -HZ, 0f, 0f, 1f, HX * 2 / 2f, H / 2f, 0.92f, 0.88f, 0.84f)
        stone.quad(HX, 0f, HZ, -HX, 0f, HZ, -HX, H, HZ, HX, H, HZ, 0f, 0f, -1f, HX * 2 / 2f, H / 2f, 0.92f, 0.88f, 0.84f)
    }

    private fun columns(stone: VrMeshBuilder, plain: VrMeshBuilder, theme: VrTheme) {
        for (c in VrHallLayout.columns) {
            val x = c[0]; val z = c[1]
            if (theme == VrTheme.PERSEPOLIS) { persepolisColumn(stone, plain, x, z, theme.columnSegments); continue }
            stone.box(x, 0.15f, z, 0.95f, 0.3f, 0.95f, 0.78f, 0.74f, 0.7f)
            stone.cylinder(x, 0.3f, z, 0.33f, 5.2f, 1, theme.columnSegments, 0.9f, 0.86f, 0.8f)
            stone.box(x, 5.65f, z, 0.9f, 0.3f, 0.9f, 0.78f, 0.74f, 0.7f)
            stone.box(x, 5.9f, z, 1.05f, 0.2f, 1.05f, 0.7f, 0.66f, 0.62f)
        }
    }

    // ───────────────────────── تم تخت جمشید ─────────────────────────

    /** ستون پارسی: پایهٔ زنگوله‌ای، تنهٔ شیاردار، سرستون با پیچ‌های دوسو و دو گاوِ پشت‌به‌پشت. ارتفاع کل = ۶ متر. */
    private fun persepolisColumn(stone: VrMeshBuilder, plain: VrMeshBuilder, x: Float, z: Float, segs: Int) {
        // کرسی و پایهٔ زنگوله‌ایِ گلبرگ‌دار
        stone.box(x, 0.13f, z, 1.05f, 0.26f, 1.05f, 0.80f, 0.77f, 0.72f)
        stone.revolve(x, z, floatArrayOf(0.26f, 0.48f, 0.32f, 0.50f, 0.40f, 0.47f, 0.52f, 0.39f, 0.62f, 0.34f), 24, 0.06f, 0.86f, 0.82f, 0.76f)
        stone.revolve(x, z, floatArrayOf(0.62f, 0.34f, 0.67f, 0.37f, 0.72f, 0.33f), 0, 0f, 0.90f, 0.86f, 0.80f)
        // تنهٔ توپر و شیاردار، کمی باریک‌شونده به سمت بالا (y از ۰٫۷۲ تا ۴٫۶۰)
        stone.revolve(x, z, floatArrayOf(0.72f, 0.320f, 2.0f, 0.312f, 3.3f, 0.295f, 4.60f, 0.270f), maxOf(12, segs), 0.075f, 0.93f, 0.89f, 0.82f)
        // گردن و سرستون
        stone.cylinder(x, 4.60f, z, 0.35f, 0.12f, 1, segs, 0.80f, 0.76f, 0.70f)
        stone.cylinder(x, 4.72f, z, 0.44f, 0.16f, 1, segs, 0.90f, 0.86f, 0.80f)
        stone.cylinder(x, 4.88f, z, 0.33f, 0.14f, 1, segs, 0.82f, 0.78f, 0.72f)
        stone.box(x, 5.10f, z, 0.62f, 0.30f, 0.90f, 0.90f, 0.86f, 0.80f)
        for (sx in floatArrayOf(-1f, 1f)) {
            // پیچ‌های سرستون: استوانه‌هایی با محور z در دو سوی ستون
            stone.cylinder(x + sx * 0.36f, 5.10f, z - 0.45f, 0.17f, 0.90f, 2, 10, 0.95f, 0.90f, 0.84f)
        }
        // دو گاو پشت‌به‌پشت: تنه در امتداد x، سرها در دو سو، شاخ‌ها رو به بالا
        stone.box(x, 5.50f, z, 1.30f, 0.42f, 0.40f, 0.88f, 0.84f, 0.78f)
        for (sx in floatArrayOf(-1f, 1f)) {
            val hx = x + sx * 0.80f
            stone.box(hx, 5.52f, z, 0.30f, 0.36f, 0.32f, 0.90f, 0.86f, 0.80f)
            stone.box(x + sx * 0.97f, 5.44f, z, 0.10f, 0.20f, 0.22f, 0.82f, 0.78f, 0.72f)
            for (sz in floatArrayOf(-1f, 1f)) {
                plain.beam(hx, 5.66f, z + sz * 0.11f, hx + sx * 0.05f, 5.82f, z + sz * 0.20f, 0.045f, 0.80f, 0.76f, 0.68f)
            }
        }
        // تخته‌پوش بالای سرستون زیر تیرهای سقف
        stone.box(x, 5.88f, z, 1.90f, 0.24f, 0.70f, 0.78f, 0.74f, 0.70f)
    }

    /** کرسی پایین و گیلویی پلکانی بالای دیوارهای بلند، برای عمق در همهٔ تم‌ها. */
    private fun skirting(stone: VrMeshBuilder) {
        for (side in floatArrayOf(-1f, 1f)) {
            for ((y, depth) in listOf(0.06f to 0.22f, 0.17f to 0.14f, 5.62f to 0.14f, 5.74f to 0.24f)) {
                stone.box(side * (HX - depth / 2f), y, 0f, depth, 0.12f, HZ * 2, 0.8f, 0.76f, 0.7f)
            }
        }
    }

    /** استوانهٔ کوروش (بازسازی بزرگ‌نمایی‌شده) در ویترین، روی پایهٔ سنگی. */
    private fun cyrusCylinder(stone: VrMeshBuilder, plain: VrMeshBuilder, theme: VrTheme) {
        val x = 2.4f; val z = 7f
        stone.box(x, 0.1f, z, 1.5f, 0.2f, 0.9f, 0.55f, 0.5f, 0.45f)
        stone.box(x, 0.55f, z, 1.15f, 0.7f, 0.6f, 0.7f, 0.65f, 0.58f)
        stone.box(x, 0.95f, z, 1.35f, 0.1f, 0.75f, 0.55f, 0.5f, 0.45f)
        // پایه و پشت‌بندِ لوح ترجمه (خود متن با بافت کشیده می‌شود)
        val bx = VrCharacters.BOARD_X; val bz = VrCharacters.BOARD_Z
        val k = 0.7071f
        for (s in floatArrayOf(-0.68f, 0.68f)) {
            val px = bx + s * k + 0.05f; val pz = bz + s * k - 0.05f
            plain.beam(px, 0f, pz, px, 2.2f, pz, 0.07f, 0.35f, 0.24f, 0.14f)
        }
        for (yy in floatArrayOf(0.62f, 2.18f)) {
            plain.beam(bx - 0.78f * k + 0.03f, yy, bz - 0.78f * k - 0.03f, bx + 0.78f * k + 0.03f, yy, bz + 0.78f * k - 0.03f, 0.08f, 0.55f, 0.45f, 0.32f)
        }
        // چهارچوب زرین ویترین
        val r = rgbF(theme.carpetTrim, 0); val g = rgbF(theme.carpetTrim, 1); val b = rgbF(theme.carpetTrim, 2)
        for (cx in floatArrayOf(x - 0.64f, x + 0.64f)) for (cz in floatArrayOf(z - 0.34f, z + 0.34f)) {
            plain.beam(cx, 1f, cz, cx, 1.7f, cz, 0.025f, r, g, b)
            plain.beam(x, 1.7f, cz, cx, 1.7f, cz, 0.025f, r, g, b)
            plain.beam(cx, 1.7f, z, cx, 1.7f, cz, 0.025f, r, g, b)
        }
    }

    /**
     * آرایهٔ تخت جمشید: ردیف سربازانِ نقش‌برجسته زیر لوح‌ها
     * (مثل پلکان آپادانا) و گل‌های رزت زرین زیر نوار بالایی دیوار.
     */
    private fun persepolisDecor(plain: VrMeshBuilder, theme: VrTheme) {
        // نشان فروهرِ بالای لوح بزرگ و بالای در خروج دیگر مش سه‌بعدی نیست: حرفِ فونت برنامه است (VrPainter.sigil)

        // کوه رحمت پشت کاخ، دو لایه
        for ((z, shade, top) in listOf(Triple(-34f, 0.42f, 15f), Triple(-28f, 0.55f, 11f))) {
            var x = -34f; var h = top * 0.6f
            for (i in 0 until 17) {
                val next = top * (0.6f + 0.4f * abs(sin(i * 2.3f + z)))
                plain.tri(floatArrayOf(x, 0f, z), floatArrayOf(x + 4f, 0f, z), floatArrayOf(x + 4f, next, z), shade, shade * 0.85f, shade * 0.72f)
                plain.tri(floatArrayOf(x, 0f, z), floatArrayOf(x + 4f, next, z), floatArrayOf(x, h, z), shade, shade * 0.85f, shade * 0.72f)
                x += 4f; h = next
            }
        }
        // درز سنگ‌فرش بزرگ کف
        for (i in -13..13 step 2) plain.box(0f, 0.003f, i.toFloat(), HX * 2 - 0.3f, 0.006f, 0.025f, 0.34f, 0.30f, 0.25f, 1f)
        for (i in -6..6 step 2) plain.box(i.toFloat(), 0.003f, 0f, 0.025f, 0.006f, HZ * 2 - 0.3f, 0.34f, 0.30f, 0.25f, 1f)
        // آتشدان‌های پلکانی با شعله
        for (a in VrCharacters.ALTARS) {
            val x = a[0]; val z = a[1]
            for (k in 0 until 3) plain.box(x, 0.06f + k * 0.11f, z, 0.7f - k * 0.14f, 0.11f, 0.7f - k * 0.14f, 0.78f, 0.73f, 0.64f, 1f)
            plain.box(x, 0.65f, z, 0.24f, 0.7f, 0.24f, 0.74f, 0.69f, 0.60f, 1f)
            for (k in 0 until 3) plain.box(x, 1.05f + k * 0.09f, z, 0.34f + k * 0.14f, 0.09f, 0.34f + k * 0.14f, 0.80f, 0.75f, 0.66f, 1f)
        }

        val gr = rgbF(theme.carpetTrim, 0); val gg = rgbF(theme.carpetTrim, 1); val gb = rgbF(theme.carpetTrim, 2)
        val cr = 0.80f; val cg = 0.75f; val cb = 0.66f
        for (side in floatArrayOf(-1f, 1f)) {
            val wx = side * (HX - 0.06f)
            // کرسی‌چینِ پایین دیوار
            plain.box(wx, 0.07f, 0f, 0.08f, 0.14f, HZ * 2 - 0.4f, cr * 0.8f, cg * 0.8f, cb * 0.8f, 1f)
            // لاماسو: گاو بالدار نگهبان با سر انسان، دو سوی لوح بزرگ
            val lx = side * 4.4f; val lz = -HZ + 0.8f
            plain.box(lx, 0.15f, lz, 1.0f, 0.3f, 1.4f, cr * 0.7f, cg * 0.7f, cb * 0.7f, 1f)
            for (dx in floatArrayOf(-0.25f, 0.25f)) for (dz in floatArrayOf(-0.4f, 0.4f)) plain.box(lx + dx, 0.75f, lz + dz, 0.2f, 0.9f, 0.22f, cr, cg, cb, 1f)
            plain.box(lx, 1.45f, lz, 0.75f, 0.6f, 1.15f, cr, cg, cb, 1f)
            for (k in 0 until 5) plain.box(lx, 1.8f + k * 0.17f, lz - 0.1f - k * 0.1f, 0.84f - k * 0.04f, 0.15f, 0.8f - k * 0.12f, cr * 0.9f, cg * 0.9f, cb * 0.9f, 1f)
            plain.box(lx, 2.05f, lz + 0.5f, 0.38f, 0.45f, 0.36f, cr, cg, cb, 1f)
            plain.box(lx, 1.75f, lz + 0.66f, 0.3f, 0.35f, 0.12f, cr * 0.7f, cg * 0.7f, cb * 0.7f, 1f)
            plain.box(lx, 2.37f, lz + 0.5f, 0.42f, 0.2f, 0.4f, gr, gg, gb, 1f)
            // نوار زرین و گل‌های سنگ‌فرش روی کف
            for (fxp in floatArrayOf(3.0f, 3.5f)) plain.box(side * fxp, 0.006f, 0f, 0.06f, 0.012f, HZ * 2 - 1f, gr, gg, gb, 1f)
            for (i in 0 until 26) plain.box(side * 3.25f, 0.006f, -12.5f + i, 0.24f, 0.012f, 0.24f, cr, cg, cb, 1f)
            // ردیف سربازان (همه رو به انتهای تالار)
            for (i in 0 until 34) {
                val zc = -12.9f + i * 0.78f
                plain.box(wx, 0.42f, zc, 0.06f, 0.58f, 0.26f, cr, cg, cb, 1f)           // جامه
                plain.box(wx, 0.85f, zc, 0.07f, 0.30f, 0.30f, cr * 0.95f, cg * 0.95f, cb * 0.95f, 1f)   // تنه
                plain.box(wx, 1.10f, zc - 0.03f, 0.07f, 0.13f, 0.13f, cr, cg, cb, 1f)  // سر
                plain.box(wx, 1.19f, zc - 0.02f, 0.07f, 0.05f, 0.17f, cr * 0.9f, cg * 0.9f, cb * 0.9f, 1f)  // کلاه
                plain.beam(wx, 0.12f, zc + 0.14f, wx, 1.22f, zc + 0.14f, 0.025f, cr * 0.85f, cg * 0.85f, cb * 0.85f)   // نیزه
                if (i % 2 == 1) plain.box(wx, 0.80f, zc - 0.17f, 0.08f, 0.26f, 0.08f, cr * 0.9f, cg * 0.9f, cb * 0.9f, 1f)   // سپر
            }
            // کنگره‌های پلکانی بالای دیوار و سروهای میان سربازان (مثل آپادانا)
            for (i in 0 until 30) {
                val zc = -13f + i * 0.9f
                for (k in 0 until 3) plain.box(wx, 4.6f + k * 0.14f, zc, 0.08f, 0.14f, 0.6f - k * 0.2f, cr, cg, cb, 1f)
            }
            for (i in 0 until 7) {   // سرو فقط در فاصلهٔ میان لوح‌ها، تا روی نوشته نیفتد
                val zc = -12.6f + i * 4.2f
                for (k in 0 until 6) plain.box(wx, 1.45f + k * 0.16f, zc, 0.07f, 0.17f, 0.42f - k * 0.065f, 0.42f, 0.47f, 0.32f, 1f)
            }
            // رزت‌های زرین زیر نوار بالا
            for (i in 0 until 28) {
                val zc = -12.6f + i * 0.9f
                plain.beam(wx, 3.60f, zc - 0.11f, wx, 3.60f, zc + 0.11f, 0.04f, gr, gg, gb)
                plain.beam(wx, 3.49f, zc, wx, 3.71f, zc, 0.04f, gr, gg, gb)
                plain.beam(wx, 3.52f, zc - 0.08f, wx, 3.68f, zc + 0.08f, 0.03f, gr * 0.85f, gg * 0.85f, gb * 0.85f)
                plain.beam(wx, 3.52f, zc + 0.08f, wx, 3.68f, zc - 0.08f, 0.03f, gr * 0.85f, gg * 0.85f, gb * 0.85f)
                plain.box(wx, 3.60f, zc, 0.06f, 0.07f, 0.07f, gr, gg, gb, 1f)
            }
        }
    }

    /** قاب سنگی دور هر لوح. */
    private fun frames(stone: VrMeshBuilder) {
        for (s in VrHallLayout.slots) {
            if (s.index == VrHallLayout.SLOT_EXIT) continue
            val t = 0.14f
            val depth = 0.14f
            val ox = s.nx * 0.04f; val oz = s.nz * 0.04f
            val alongX = abs(s.nz) > 0.5f   // لوح روی دیوار ورودی/انتها: عرض در امتداد x
            fun strip(dxw: Float, dy: Float, along: Float, high: Float) {
                // dxw: جابه‌جایی در امتداد عرض لوح؛ dy: جابه‌جایی عمودی
                val cx = s.cx + ox + s.rx * dxw
                val cz = s.cz + oz + s.rz * dxw
                if (alongX) stone.box(cx, s.cy + dy, cz, along, high, depth, 0.95f, 0.9f, 0.84f)
                else stone.box(cx, s.cy + dy, cz, depth, high, along, 0.95f, 0.9f, 0.84f)
            }
            strip(0f, s.h / 2 + t / 2, s.w + 2 * t, t)
            strip(0f, -s.h / 2 - t / 2, s.w + 2 * t, t)
            strip(s.w / 2 + t / 2, 0f, t, s.h)
            strip(-s.w / 2 - t / 2, 0f, t, s.h)
        }
    }

    private fun doorway(stone: VrMeshBuilder, plain: VrMeshBuilder) {
        val z = HZ
        plain.box(0f, 1.4f, z - 0.02f, 2.2f, 2.8f, 0.3f, 0.03f, 0.025f, 0.02f)
        stone.box(-1.25f, 1.5f, z - 0.2f, 0.3f, 3.0f, 0.4f, 0.9f, 0.85f, 0.8f)
        stone.box(1.25f, 1.5f, z - 0.2f, 0.3f, 3.0f, 0.4f, 0.9f, 0.85f, 0.8f)
        stone.box(0f, 3.05f, z - 0.2f, 2.8f, 0.3f, 0.4f, 0.9f, 0.85f, 0.8f)
    }

    private fun carpet(plain: VrMeshBuilder, theme: VrTheme) {
        val y = 0.012f
        val cr = rgbF(theme.carpet, 0); val cg = rgbF(theme.carpet, 1); val cb = rgbF(theme.carpet, 2)
        val tr = rgbF(theme.carpetTrim, 0); val tg = rgbF(theme.carpetTrim, 1); val tb = rgbF(theme.carpetTrim, 2)
        plain.quad(-1.2f, y, 12.4f, 1.2f, y, 12.4f, 1.2f, y, -12.4f, -1.2f, y, -12.4f, 0f, 1f, 0f, 1f, 1f, cr, cg, cb)
        for (sx in floatArrayOf(-1f, 1f)) {
            val x0 = sx * 1.2f; val x1 = sx * 1.45f
            plain.quad(x0, y + 0.002f, 12.4f, x1, y + 0.002f, 12.4f, x1, y + 0.002f, -12.4f, x0, y + 0.002f, -12.4f, 0f, 1f, 0f, 1f, 1f, tr, tg, tb)
            val x2 = sx * 0.95f; val x3 = sx * 1.0f
            plain.quad(x2, y + 0.003f, 12.0f, x3, y + 0.003f, 12.0f, x3, y + 0.003f, -12.0f, x2, y + 0.003f, -12.0f, 0f, 1f, 0f, 1f, 1f, tr, tg, tb)
        }
    }

    /** نشان گردِ کف زیر چلچراغ (چند حلقهٔ هم‌مرکز). لایه‌ها بالاتر از فرش‌اند تا هم‌پوشانی عمق نکنند. */
    private fun medallion(plain: VrMeshBuilder, theme: VrTheme) {
        val cr = rgbF(theme.carpet, 0); val cg = rgbF(theme.carpet, 1); val cb = rgbF(theme.carpet, 2)
        val tr = rgbF(theme.carpetTrim, 0); val tg = rgbF(theme.carpetTrim, 1); val tb = rgbF(theme.carpetTrim, 2)
        plain.disc(0f, 0.035f, 0f, 0f, 1.55f, 40, tr, tg, tb)
        plain.disc(0f, 0.04f, 0f, 0f, 1.42f, 40, cr * 0.8f, cg * 0.8f, cb * 0.8f)
        plain.disc(0f, 0.045f, 0f, 0.95f, 1.05f, 40, tr, tg, tb)
        plain.disc(0f, 0.05f, 0f, 0f, 0.5f, 40, tr, tg, tb)
        plain.disc(0f, 0.055f, 0f, 0f, 0.4f, 40, cr, cg, cb)
    }

    /** نوار زرین بالای دیوارهای کناری (بالاتر از قاب لوح‌ها). */
    private fun frieze(plain: VrMeshBuilder, theme: VrTheme) {
        val r = rgbF(theme.carpetTrim, 0); val g = rgbF(theme.carpetTrim, 1); val b = rgbF(theme.carpetTrim, 2)
        for (sx in floatArrayOf(-1f, 1f)) {
            plain.box(sx * (HX - 0.05f), 3.95f, 0f, 0.1f, 0.14f, HZ * 2, r, g, b, 1f)
            plain.box(sx * (HX - 0.05f), 4.12f, 0f, 0.07f, 0.04f, HZ * 2, r * 0.7f, g * 0.7f, b * 0.7f, 1f)
        }
    }

    /** یک پرچم با لولا (مبدأ) در لبهٔ بالایش؛ رندرر ۱۴ بار با زاویهٔ تابِ باد می‌کشد. */
    fun bannerMesh(theme: VrTheme): FloatArray {
        val m = VrMeshBuilder()
        val br = rgbF(theme.banner, 0); val bg = rgbF(theme.banner, 1); val bb = rgbF(theme.banner, 2)
        val tr = rgbF(theme.bannerTrim, 0); val tg = rgbF(theme.bannerTrim, 1); val tb = rgbF(theme.bannerTrim, 2)
        val py = 5.66f
        m.box(0f, 4.54f - py, 0f, 0.8f, 2.2f, 0.03f, br, bg, bb, 1f)
        m.box(0f, 3.46f - py, 0f, 0.84f, 0.1f, 0.05f, tr, tg, tb, 1f)
        m.box(0f, 0f, 0f, 0.9f, 0.06f, 0.06f, tr, tg, tb, 1f)
        m.box(0f, 4.6f - py, 0f, 0.3f, 0.3f, 0.05f, tr, tg, tb, 1f)
        return m.toArray()
    }

    /** چلچراغ (مختصات جهانی)؛ رندرر آن را حول سقف تاب می‌دهد. */
    fun chandelierMesh(theme: VrTheme): FloatArray {
        val m = VrMeshBuilder()
        chandelier(m, theme)
        return m.toArray()
    }

    /** پرچم‌های آویخته از تیرهای سقف در دو سوی تالار (نسخهٔ ثابت قدیمی؛ دیگر استفاده نمی‌شود). */
    private fun banners(plain: VrMeshBuilder, theme: VrTheme) {
        val br = rgbF(theme.banner, 0); val bg = rgbF(theme.banner, 1); val bb = rgbF(theme.banner, 2)
        val tr = rgbF(theme.bannerTrim, 0); val tg = rgbF(theme.bannerTrim, 1); val tb = rgbF(theme.bannerTrim, 2)
        for (k in 0..6) {
            val z = -12.6f + 4.2f * k
            for (sx in floatArrayOf(-1f, 1f)) {
                val x = sx * 5.4f
                plain.box(x, 4.54f, z, 0.8f, 2.2f, 0.03f, br, bg, bb, 1f)
                plain.box(x, 3.46f, z, 0.84f, 0.1f, 0.05f, tr, tg, tb, 1f)
                plain.box(x, 5.66f, z, 0.9f, 0.06f, 0.06f, tr, tg, tb, 1f)
                plain.box(x, 4.6f, z, 0.3f, 0.3f, 0.05f, tr, tg, tb, 1f)
            }
        }
    }

    /** چلچراغ حلقه‌ای وسط تالار (شعله‌هایش در رندرر به‌صورت درخشش رسم می‌شود). */
    private fun chandelier(plain: VrMeshBuilder, theme: VrTheme) {
        val r = rgbF(theme.carpetTrim, 0); val g = rgbF(theme.carpetTrim, 1); val b = rgbF(theme.carpetTrim, 2)
        val cy = VrHallLayout.CHANDELIER_Y
        val rad = VrHallLayout.CHANDELIER_R
        val n = 16
        for (i in 0 until n) {
            val a0 = (2.0 * PI * i / n).toFloat()
            val a1 = (2.0 * PI * (i + 1) / n).toFloat()
            plain.beam(rad * cos(a0), cy, rad * sin(a0), rad * cos(a1), cy, rad * sin(a1), 0.07f, r, g, b)
        }
        for (k in 0 until 4) {
            val a = (PI / 2.0 * k).toFloat()
            plain.beam(rad * cos(a), cy, rad * sin(a), 0f, H, 0f, 0.035f, r * 0.8f, g * 0.8f, b * 0.8f)
        }
        for (k in 0 until 8) {
            val a = (PI / 4.0 * k).toFloat()
            plain.box(rad * cos(a), cy + 0.12f, rad * sin(a), 0.08f, 0.22f, 0.08f, 0.95f, 0.92f, 0.85f, 1f)
        }
        plain.box(0f, cy - 0.25f, 0f, 0.12f, 0.3f, 0.12f, r, g, b, 1f)
    }

    /** چهار پایهٔ سنگی زیر بلورهای تعاملی. */
    private fun pedestals(stone: VrMeshBuilder, plain: VrMeshBuilder, theme: VrTheme) {
        val r = rgbF(theme.carpetTrim, 0); val g = rgbF(theme.carpetTrim, 1); val b = rgbF(theme.carpetTrim, 2)
        for (p in VrHallLayout.pedestals) {
            stone.box(p[0], 0.06f, p[1], 0.85f, 0.12f, 0.85f, 0.95f, 0.9f, 0.84f)
            stone.box(p[0], 0.55f, p[1], 0.62f, 0.9f, 0.62f, 0.9f, 0.86f, 0.8f)
            stone.box(p[0], 1.04f, p[1], 0.85f, 0.08f, 0.85f, 0.95f, 0.9f, 0.84f)
            plain.box(p[0], 0.2f, p[1], 0.66f, 0.05f, 0.66f, r, g, b, 1f)
        }
    }

    /** بلور تم: دو هرمِ شش‌ضلعی به‌هم‌چسبیده؛ مرکز در مبدأ (رندرر آن را می‌چرخاند و بالا می‌برد). */
    fun orbMesh(): FloatArray {
        val m = VrMeshBuilder()
        val n = 6
        val r = 0.3f
        val top = floatArrayOf(0f, 0.5f, 0f)
        val bot = floatArrayOf(0f, -0.5f, 0f)
        fun ring(i: Int) = floatArrayOf(
            r * cos((2.0 * PI * i / n).toFloat()), 0f, r * sin((2.0 * PI * i / n).toFloat())
        )
        for (i in 0 until n) {
            val a = ring(i)
            val b = ring((i + 1) % n)
            m.tri(top, a, b)
            m.tri(bot, b, a)
        }
        return m.toArray()
    }

    private fun beams(wood: VrMeshBuilder) {
        var z = -12.6f
        while (z <= 12.7f) {
            wood.box(0f, H - 0.18f, z, HX * 2, 0.36f, 0.4f, 0.55f, 0.42f, 0.32f, 1f)
            z += 4.2f
        }
        for (x in floatArrayOf(-4f, 4f)) wood.box(x, H - 0.1f, 0f, 0.3f, 0.2f, HZ * 2, 0.5f, 0.38f, 0.28f, 1f)
    }

    /** قفسه‌های طومار و کتاب کنار دیوار ورودی (دو سوی در). */
    private fun shelves(wood: VrMeshBuilder, plain: VrMeshBuilder) {
        val rnd = Random(2024)
        val centers = floatArrayOf(-6.5f, -4.6f, -2.7f, 2.7f, 4.6f, 6.5f)
        val zc = HZ - 0.3f
        val levels = floatArrayOf(0.08f, 0.78f, 1.48f, 2.18f, 2.88f, 3.5f)
        for (cx in centers) {
            wood.box(cx - 0.93f, 1.75f, zc, 0.08f, 3.5f, 0.5f, 0.45f, 0.32f, 0.22f, 1f)
            wood.box(cx + 0.93f, 1.75f, zc, 0.08f, 3.5f, 0.5f, 0.45f, 0.32f, 0.22f, 1f)
            for (y in levels) wood.box(cx, y, zc, 1.9f, 0.07f, 0.5f, 0.5f, 0.37f, 0.26f, 1f)
            for (li in 0 until levels.size - 1) {
                val base = levels[li] + 0.04f
                var k = 0
                var x = cx - 0.78f
                while (x < cx + 0.78f) {
                    val tone = 0.7f + rnd.nextFloat() * 0.25f
                    if (rnd.nextFloat() < 0.35f) {
                        // کتاب
                        val h = 0.38f + rnd.nextFloat() * 0.2f
                        val pick = rnd.nextInt(4)
                        val cr = floatArrayOf(0.5f, 0.15f, 0.2f, 0.45f)[pick]
                        val cg = floatArrayOf(0.12f, 0.3f, 0.25f, 0.3f)[pick]
                        val cb = floatArrayOf(0.1f, 0.15f, 0.4f, 0.12f)[pick]
                        plain.box(x, base + h / 2, zc, 0.13f, h, 0.3f, cr, cg, cb, 1f)
                        x += 0.15f
                    } else {
                        // طومار افقی
                        plain.cylinder(x - 0.28f, base + 0.09f + (k % 2) * 0.0f, zc + (if (k % 2 == 0) 0.06f else -0.06f), 0.075f, 0.56f, 0, 8, tone, tone * 0.9f, tone * 0.7f, 1f)
                        x += 0.2f
                    }
                    k++
                }
            }
        }
    }

    private fun torches(stone: VrMeshBuilder, wood: VrMeshBuilder) {
        for (l in VrHallLayout.lights) {
            if (l[1] > 2f) {
                val side = if (l[0] < 0f) -1f else 1f
                wood.box(side * (HX - 0.12f), l[1] - 0.2f, l[2], 0.14f, 0.5f, 0.14f, 0.4f, 0.28f, 0.2f, 1f)
                stone.box(side * (HX - 0.2f), l[1] - 0.04f, l[2], 0.34f, 0.1f, 0.34f, 0.45f, 0.4f, 0.36f, 1f)
            } else {
                // آتشدان کنار لوح بزرگ
                stone.box(l[0], 0.55f, l[2], 0.6f, 1.1f, 0.6f, 0.78f, 0.74f, 0.7f)
                wood.box(l[0], 1.15f, l[2], 0.9f, 0.16f, 0.9f, 0.3f, 0.22f, 0.16f, 1f)
            }
        }
    }

    // ───────────────────────── بافت‌های رویه‌ای ─────────────────────────

    private fun clamp8(v: Int): Int = if (v < 0) 0 else if (v > 255) 255 else v

    private fun shade(rgb: Int, d: Int): Int =
        Color.rgb(clamp8(((rgb shr 16) and 0xFF) + d), clamp8(((rgb shr 8) and 0xFF) + d), clamp8((rgb and 0xFF) + d))

    private fun argb(rgb: Int, a: Int): Int = (a shl 24) or (rgb and 0xFFFFFF)

    fun stoneTexture(theme: VrTheme = VrTheme.CLASSIC): Bitmap {
        val b = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val rnd = Random(7)
        when (theme.wallStyle) {
            VrWallStyle.BRICK, VrWallStyle.SAND -> {
                for (row in 0 until 4) {
                    val off = if (row % 2 == 0) 0 else 64
                    for (col in -1..2) {
                        val x = col * 128 + off
                        val tint = rnd.nextInt(30) - 15
                        p.color = shade(theme.wall, tint)
                        c.drawRect(x.toFloat(), row * 64f, x + 128f, row * 64f + 64f, p)
                    }
                }
                if (theme.wallStyle == VrWallStyle.SAND) {
                    // لایه‌های ماسه‌سنگ و لکه‌های خزهٔ سبز
                    p.strokeWidth = 2f
                    for (i in 0 until 26) {
                        p.color = argb(theme.vein, 0x22 + rnd.nextInt(0x1C))
                        val y = rnd.nextFloat() * 256f
                        c.drawLine(0f, y, 256f, y + (rnd.nextFloat() - 0.5f) * 8f, p)
                    }
                    for (i in 0 until 16) {
                        p.color = argb(theme.vein, 0x26)
                        c.drawCircle(rnd.nextFloat() * 256f, 150f + rnd.nextFloat() * 106f, 8f + rnd.nextFloat() * 14f, p)
                    }
                }
                p.color = theme.joint or 0xFF000000.toInt(); p.strokeWidth = 3f
                for (row in 0..4) c.drawLine(0f, row * 64f, 256f, row * 64f, p)
                for (row in 0 until 4) {
                    val off = if (row % 2 == 0) 0 else 64
                    c.drawLine(off.toFloat(), row * 64f, off.toFloat(), row * 64f + 64f, p)
                    c.drawLine((off + 128).toFloat(), row * 64f, (off + 128).toFloat(), row * 64f + 64f, p)
                }
            }
            VrWallStyle.ASHLAR -> {
                // دو ردیف سنگ بزرگِ صیقلی (تخت جمشید): درزهای باریک، خراش‌های قلم و لکه‌های هوازدگی
                for (row in 0 until 2) {
                    val off = if (row == 0) 0 else 64
                    for (col in -1..2) {
                        p.color = shade(theme.wall, rnd.nextInt(22) - 11)
                        c.drawRect((col * 128 + off).toFloat(), row * 128f, (col * 128 + off + 128).toFloat(), row * 128f + 128f, p)
                    }
                }
                p.style = Paint.Style.FILL
                for (i in 0 until 14) {
                    p.color = argb(theme.vein, 0x16 + rnd.nextInt(0x10))
                    c.drawCircle(rnd.nextFloat() * 256f, rnd.nextFloat() * 256f, 10f + rnd.nextFloat() * 20f, p)
                }
                p.style = Paint.Style.STROKE
                p.strokeWidth = 1.2f
                for (i in 0 until 160) {
                    p.color = if (rnd.nextBoolean()) 0x24000000 else 0x20FFFFFF
                    val x = rnd.nextFloat() * 256f
                    val y = rnd.nextFloat() * 256f
                    val l = 4f + rnd.nextFloat() * 9f
                    c.drawLine(x, y, x + l, y - l * 0.55f, p)
                }
                p.color = theme.joint or 0xFF000000.toInt(); p.strokeWidth = 2f
                for (row in 0..2) c.drawLine(0f, row * 128f, 256f, row * 128f, p)
                for (row in 0 until 2) {
                    val off = if (row == 0) 0 else 64
                    c.drawLine(off.toFloat(), row * 128f, off.toFloat(), row * 128f + 128f, p)
                    c.drawLine((off + 128).toFloat(), row * 128f, (off + 128).toFloat(), row * 128f + 128f, p)
                }
                p.style = Paint.Style.FILL
            }
            VrWallStyle.MARBLE -> {
                for (row in 0 until 2) for (col in 0 until 2) {
                    p.color = shade(theme.wall, rnd.nextInt(14) - 7)
                    c.drawRect(col * 128f, row * 128f, col * 128f + 128f, row * 128f + 128f, p)
                }
                // رگه‌های مرمر: ضخیم و کم‌رنگ، سپس نازک و پررنگ
                p.style = Paint.Style.STROKE
                for (pass in 0 until 2) {
                    val strokes = if (pass == 0) 9 else 16
                    for (i in 0 until strokes) {
                        p.strokeWidth = if (pass == 0) 4f + rnd.nextFloat() * 3f else 0.9f + rnd.nextFloat() * 1.3f
                        p.color = argb(theme.vein, if (pass == 0) 0x16 else 0x34)
                        var x = rnd.nextFloat() * 256f
                        var y = rnd.nextFloat() * 256f
                        for (s in 0 until 7) {
                            val nx = x + (rnd.nextFloat() - 0.35f) * 60f
                            val ny = y + (rnd.nextFloat() - 0.5f) * 60f
                            c.drawLine(x, y, nx, ny, p)
                            x = nx; y = ny
                        }
                    }
                }
                p.style = Paint.Style.STROKE
                p.color = theme.joint or 0xFF000000.toInt(); p.strokeWidth = 3f
                c.drawLine(0f, 0f, 256f, 0f, p); c.drawLine(0f, 128f, 256f, 128f, p)
                c.drawLine(0f, 0f, 0f, 256f, p); c.drawLine(128f, 0f, 128f, 256f, p)
                p.style = Paint.Style.FILL
            }
            VrWallStyle.ROCK -> {
                p.color = theme.wall or 0xFF000000.toInt()
                c.drawRect(0f, 0f, 256f, 256f, p)
                for (i in 0 until 520) {
                    p.color = if (rnd.nextBoolean()) 0x1E000000 else argb(theme.wall, 0x2A)
                    c.drawCircle(rnd.nextFloat() * 256f, rnd.nextFloat() * 256f, 6f + rnd.nextFloat() * 18f, p)
                }
                p.color = theme.joint or 0xFF000000.toInt()
                p.alpha = 0x55
                for (i in 0 until 40) c.drawCircle(rnd.nextFloat() * 256f, rnd.nextFloat() * 256f, 2f + rnd.nextFloat() * 6f, p)
                // رگه‌های بلورین
                p.style = Paint.Style.STROKE
                p.strokeWidth = 1.6f
                for (i in 0 until 22) {
                    p.color = argb(theme.vein, 0x40 + rnd.nextInt(0x40))
                    val x = rnd.nextFloat() * 256f
                    val y = rnd.nextFloat() * 256f
                    val a = rnd.nextFloat() * 6.28f
                    val l = 14f + rnd.nextFloat() * 40f
                    c.drawLine(x, y, x + cos(a) * l, y + sin(a) * l, p)
                }
                p.style = Paint.Style.FILL
                for (i in 0 until 30) {
                    p.color = argb(theme.vein, 0xAA)
                    c.drawCircle(rnd.nextFloat() * 256f, rnd.nextFloat() * 256f, 0.8f + rnd.nextFloat() * 1.4f, p)
                }
            }
        }
        p.style = Paint.Style.FILL
        for (i in 0 until 1800) {
            p.color = if (rnd.nextBoolean()) 0x22000000 else 0x22FFFFFF
            c.drawCircle(rnd.nextFloat() * 256f, rnd.nextFloat() * 256f, 0.6f + rnd.nextFloat() * 1.4f, p)
        }
        // دانه‌بندی و رگه‌های ریز سنگ
        repeat(3500) {
            p.color = if (rnd.nextBoolean()) 0x22000000 else 0x1EFFFFFF
            c.drawCircle(rnd.nextFloat() * 256f, rnd.nextFloat() * 256f, 0.4f + rnd.nextFloat() * 1.2f, p)
        }
        return b
    }

    fun woodTexture(theme: VrTheme = VrTheme.CLASSIC): Bitmap {
        val b = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint()
        val rnd = Random(11)
        for (row in 0 until 4) {
            val tint = rnd.nextInt(24) - 12
            p.color = shade(theme.wood, tint)
            c.drawRect(0f, row * 64f, 256f, row * 64f + 64f, p)
        }
        p.strokeWidth = 1.4f
        for (i in 0 until 90) {
            p.color = if (rnd.nextBoolean()) 0x33000000 else 0x22FFFFFF
            val y = rnd.nextFloat() * 256f
            c.drawLine(0f, y, 256f, y + (rnd.nextFloat() - 0.5f) * 6f, p)
        }
        p.color = shade(theme.wood, -70) or 0xFF000000.toInt(); p.strokeWidth = 3f
        for (row in 0..4) c.drawLine(0f, row * 64f, 256f, row * 64f, p)
        return b
    }

    /** درخشش شعله/فانوس؛ رنگ هستهٔ داغ و رنگ شعله از تم می‌آید. */
    fun glowTexture(theme: VrTheme = VrTheme.CLASSIC): Bitmap {
        val b = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val flame = theme.flame
        val outer = Color.rgb(
            (((flame shr 16) and 0xFF) * 0.8f).toInt(), (((flame shr 8) and 0xFF) * 0.6f).toInt(), ((flame and 0xFF) * 0.4f).toInt()
        )
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                64f, 64f, 62f,
                intArrayOf(argb(theme.flameCore, 0xFF), argb(flame, 0xDD), argb(outer, 0x66), argb(outer, 0x00)),
                floatArrayOf(0f, 0.25f, 0.6f, 1f), Shader.TileMode.CLAMP
            )
        }
        c.drawCircle(64f, 64f, 64f, p)
        return b
    }

    /** نقطهٔ سفید نرم برای ذره‌های شناور (رنگ از تم با tint می‌آید). */
    fun dotTexture(): Bitmap {
        val b = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                32f, 32f, 31f,
                intArrayOf(0xFFFFFFFF.toInt(), 0x88FFFFFF.toInt(), 0x00FFFFFF),
                floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP
            )
        }
        c.drawCircle(32f, 32f, 32f, p)
        return b
    }

    fun markerTexture(): Bitmap {
        val b = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = 0x55FFFFFF }
        c.drawCircle(64f, 64f, 54f, fill)
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 7f; color = 0xFFFFFFFF.toInt() }
        c.drawCircle(64f, 64f, 56f, ring)
        ring.strokeWidth = 3f; ring.color = 0xCCFFFFFF.toInt()
        c.drawCircle(64f, 64f, 38f, ring)
        fill.color = 0xFFFFFFFF.toInt()
        c.drawCircle(64f, 64f, 7f, fill)
        return b
    }

    fun whiteTexture(): Bitmap {
        val b = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        b.setPixel(0, 0, Color.WHITE)
        return b
    }
}
