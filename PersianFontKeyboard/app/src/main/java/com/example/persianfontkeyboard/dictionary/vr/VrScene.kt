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
    }
}

/** سه دستهٔ هندسهٔ ایستای تالار (بر اساس بافت): سنگ، چوب، و ساده (سفید، با رنگ رأس). */
internal class VrSceneMeshes(val stone: FloatArray, val wood: FloatArray, val plain: FloatArray)

internal object VrSceneBuilder {

    private const val HX = VrHallLayout.HALF_X
    private const val HZ = VrHallLayout.HALF_Z
    private const val H = VrHallLayout.HEIGHT

    fun build(): VrSceneMeshes {
        val stone = VrMeshBuilder()
        val wood = VrMeshBuilder()
        val plain = VrMeshBuilder()

        shell(stone, wood)
        columns(stone)
        frames(stone)
        doorway(stone, plain)
        carpet(plain)
        beams(wood)
        shelves(wood, plain)
        torches(stone, wood)

        return VrSceneMeshes(stone.toArray(), wood.toArray(), plain.toArray())
    }

    private fun shell(stone: VrMeshBuilder, wood: VrMeshBuilder) {
        // کف
        stone.quad(-HX, 0f, HZ, HX, 0f, HZ, HX, 0f, -HZ, -HX, 0f, -HZ, 0f, 1f, 0f, HX * 2 / 2f, HZ * 2 / 2f, 0.82f, 0.78f, 0.74f)
        // سقف چوبی
        wood.quad(-HX, H, -HZ, HX, H, -HZ, HX, H, HZ, -HX, H, HZ, 0f, -1f, 0f, HX * 2 / 2f, HZ * 2 / 2f, 0.55f, 0.5f, 0.46f)
        // دیوار چپ / راست / انتها / ورودی (نرمال به سمت داخل)
        stone.quad(-HX, 0f, -HZ, -HX, 0f, HZ, -HX, H, HZ, -HX, H, -HZ, 1f, 0f, 0f, HZ * 2 / 2f, H / 2f, 0.92f, 0.88f, 0.84f)
        stone.quad(HX, 0f, HZ, HX, 0f, -HZ, HX, H, -HZ, HX, H, HZ, -1f, 0f, 0f, HZ * 2 / 2f, H / 2f, 0.92f, 0.88f, 0.84f)
        stone.quad(-HX, 0f, -HZ, HX, 0f, -HZ, HX, H, -HZ, -HX, H, -HZ, 0f, 0f, 1f, HX * 2 / 2f, H / 2f, 0.92f, 0.88f, 0.84f)
        stone.quad(HX, 0f, HZ, -HX, 0f, HZ, -HX, H, HZ, HX, H, HZ, 0f, 0f, -1f, HX * 2 / 2f, H / 2f, 0.92f, 0.88f, 0.84f)
    }

    private fun columns(stone: VrMeshBuilder) {
        for (c in VrHallLayout.columns) {
            val x = c[0]; val z = c[1]
            stone.box(x, 0.15f, z, 0.95f, 0.3f, 0.95f, 0.78f, 0.74f, 0.7f)
            stone.cylinder(x, 0.3f, z, 0.33f, 5.2f, 1, 14, 0.9f, 0.86f, 0.8f)
            stone.box(x, 5.65f, z, 0.9f, 0.3f, 0.9f, 0.78f, 0.74f, 0.7f)
            stone.box(x, 5.9f, z, 1.05f, 0.2f, 1.05f, 0.7f, 0.66f, 0.62f)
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

    private fun carpet(plain: VrMeshBuilder) {
        val y = 0.012f
        plain.quad(-1.2f, y, 12.4f, 1.2f, y, 12.4f, 1.2f, y, -12.4f, -1.2f, y, -12.4f, 0f, 1f, 0f, 1f, 1f, 0.42f, 0.07f, 0.08f)
        for (sx in floatArrayOf(-1f, 1f)) {
            val x0 = sx * 1.2f; val x1 = sx * 1.45f
            plain.quad(x0, y + 0.002f, 12.4f, x1, y + 0.002f, 12.4f, x1, y + 0.002f, -12.4f, x0, y + 0.002f, -12.4f, 0f, 1f, 0f, 1f, 1f, 0.78f, 0.6f, 0.2f)
            val x2 = sx * 0.95f; val x3 = sx * 1.0f
            plain.quad(x2, y + 0.003f, 12.0f, x3, y + 0.003f, 12.0f, x3, y + 0.003f, -12.0f, x2, y + 0.003f, -12.0f, 0f, 1f, 0f, 1f, 1f, 0.78f, 0.6f, 0.2f)
        }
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

    fun stoneTexture(): Bitmap {
        val b = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint()
        val rnd = Random(7)
        for (row in 0 until 4) {
            val off = if (row % 2 == 0) 0 else 64
            for (col in -1..2) {
                val x = col * 128 + off
                val tint = rnd.nextInt(30) - 15
                p.color = Color.rgb(184 + tint, 162 + tint, 126 + tint)
                c.drawRect(x.toFloat(), row * 64f, x + 128f, row * 64f + 64f, p)
            }
        }
        p.color = 0xFF6F5E44.toInt(); p.strokeWidth = 3f
        for (row in 0..4) c.drawLine(0f, row * 64f, 256f, row * 64f, p)
        for (row in 0 until 4) {
            val off = if (row % 2 == 0) 0 else 64
            c.drawLine(off.toFloat(), row * 64f, off.toFloat(), row * 64f + 64f, p)
            c.drawLine((off + 128).toFloat(), row * 64f, (off + 128).toFloat(), row * 64f + 64f, p)
        }
        for (i in 0 until 1800) {
            p.color = if (rnd.nextBoolean()) 0x22000000 else 0x22FFFFFF
            c.drawCircle(rnd.nextFloat() * 256f, rnd.nextFloat() * 256f, 0.6f + rnd.nextFloat() * 1.4f, p)
        }
        return b
    }

    fun woodTexture(): Bitmap {
        val b = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint()
        val rnd = Random(11)
        for (row in 0 until 4) {
            val tint = rnd.nextInt(24) - 12
            p.color = Color.rgb(98 + tint, 66 + tint, 40 + tint)
            c.drawRect(0f, row * 64f, 256f, row * 64f + 64f, p)
        }
        p.strokeWidth = 1.4f
        for (i in 0 until 90) {
            p.color = if (rnd.nextBoolean()) 0x33000000 else 0x22FFFFFF
            val y = rnd.nextFloat() * 256f
            c.drawLine(0f, y, 256f, y + (rnd.nextFloat() - 0.5f) * 6f, p)
        }
        p.color = 0xFF2E1D10.toInt(); p.strokeWidth = 3f
        for (row in 0..4) c.drawLine(0f, row * 64f, 256f, row * 64f, p)
        return b
    }

    fun glowTexture(): Bitmap {
        val b = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                64f, 64f, 62f,
                intArrayOf(0xFFFFF3C0.toInt(), 0xDDFFA83C.toInt(), 0x66FF6A10, 0x00FF4000),
                floatArrayOf(0f, 0.25f, 0.6f, 1f), Shader.TileMode.CLAMP
            )
        }
        c.drawCircle(64f, 64f, 64f, p)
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
