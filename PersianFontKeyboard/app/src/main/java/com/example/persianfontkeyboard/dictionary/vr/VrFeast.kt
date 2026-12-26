package com.example.persianfontkeyboard.dictionary.vr

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** سفرهٔ هفت‌سین (با کتاب اوستا) و سفرهٔ یلدا. درازای سفره در امتداد z است و جلوی آن رو به +x. */
object VrFeast {
    const val X = -4.4f
    const val Z = 10f
    private const val TOP = 0.55f

    /** دو دایرهٔ مانع (x, z) تا بازیکن از میان سفره رد نشود. */
    val OBSTACLES = arrayOf(floatArrayOf(X, Z - 0.6f), floatArrayOf(X, Z + 0.6f))

    private const val TAU = (2 * PI).toFloat()

    private fun VrMeshBuilder.pt(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float, c: Int, u: Float = 0f, v: Float = 0f) =
        v(x, y, z, nx, ny, nz, u, v, rgbF(c, 0), rgbF(c, 1), rgbF(c, 2))

    /** چرخاندن نیم‌رخ (شعاع، ارتفاع) دور محور عمودی؛ [color] رنگ هر برش را می‌دهد. */
    private fun VrMeshBuilder.lathe(x: Float, y: Float, z: Float, prof: FloatArray, seg: Int = 20, color: (Int) -> Int) {
        for (i in 0 until prof.size / 2 - 1) {
            val r0 = prof[i * 2]; val y0 = prof[i * 2 + 1]; val r1 = prof[i * 2 + 2]; val y1 = prof[i * 2 + 3]
            var nr = y1 - y0; var ny = r0 - r1
            val l = sqrt(nr * nr + ny * ny).coerceAtLeast(1e-5f); nr /= l; ny /= l
            for (s in 0 until seg) {
                val c = color(s)
                fun put(r: Float, h: Float, k: Int) {
                    val a = TAU * k / seg
                    pt(x + r * cos(a), y + h, z + r * sin(a), nr * cos(a), ny, nr * sin(a), c)
                }
                put(r0, y0, s); put(r1, y1, s); put(r1, y1, s + 1)
                put(r0, y0, s); put(r1, y1, s + 1); put(r0, y0, s + 1)
            }
        }
    }

    private fun VrMeshBuilder.lathe(x: Float, y: Float, z: Float, c: Int, vararg prof: Float) = lathe(x, y, z, prof, 20) { c }

    /** بیضی‌گون. */
    private fun VrMeshBuilder.egg(c: Int, x: Float, y: Float, z: Float, rx: Float, ry: Float = rx, rz: Float = rx, seg: Int = 12) {
        val rows = (seg * 2 / 3).coerceAtLeast(5)
        fun put(i: Int, j: Int) {
            val la = (-PI / 2 + PI * i / rows).toFloat(); val a = TAU * j / seg
            val nx = cos(la) * cos(a); val ny = sin(la); val nz = cos(la) * sin(a)
            pt(x + rx * nx, y + ry * ny, z + rz * nz, nx, ny, nz, c)
        }
        for (i in 0 until rows) for (j in 0 until seg) {
            put(i, j); put(i + 1, j); put(i + 1, j + 1); put(i, j); put(i + 1, j + 1); put(i, j + 1)
        }
    }

    private fun VrMeshBuilder.bx(c: Int, x: Float, y: Float, z: Float, sx: Float, sy: Float, sz: Float) =
        box(x, y, z, sx, sy, sz, rgbF(c, 0), rgbF(c, 1), rgbF(c, 2), 1f)

    private fun VrMeshBuilder.line(c: Int, x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float, t: Float) =
        beam(x0, y0, z0, x1, y1, z1, t, rgbF(c, 0), rgbF(c, 1), rgbF(c, 2))

    /** کاسهٔ فیروزه‌ای پایه‌دار با محتوا. */
    private fun VrMeshBuilder.bowl(x: Float, z: Float, fill: Int) {
        lathe(x, TOP, z, 0x1F8A8A, 0.05f, 0f, 0.045f, 0.02f, 0.10f, 0.07f, 0.112f, 0.092f)
        lathe(x, TOP, z, 0xD4AF37, 0.112f, 0.092f, 0.104f, 0.096f)
        lathe(x, TOP, z, fill, 0.104f, 0.082f, 0.001f, 0.094f)
    }

    private fun VrMeshBuilder.candle(x: Float, z: Float) {
        lathe(x, TOP, z, 0xD4AF37, 0.075f, 0f, 0.025f, 0.03f, 0.018f, 0.16f, 0.045f, 0.19f, 0.045f, 0.2f)
        lathe(x, TOP, z, 0xF5EFDC, 0.022f, 0.2f, 0.022f, 0.36f, 0.001f, 0.365f)
        egg(0xFF8A1E, x, TOP + 0.405f, z, 0.018f, 0.038f, 0.018f, 8)
        egg(0xFFF1A0, x, TOP + 0.395f, z + 0f, 0.01f, 0.02f, 0.01f, 8)
    }

    /** میز کوتاه با رومیزی، حاشیهٔ زرین و ریشه. */
    private fun VrMeshBuilder.table(cloth: Int, border: Int) {
        for (dx in floatArrayOf(-0.48f, 0.48f)) for (dz in floatArrayOf(-1.0f, 1.0f)) bx(0x4A2C17, X + dx, 0.24f, Z + dz, 0.09f, 0.48f, 0.09f)
        bx(cloth, X, TOP - 0.035f, Z, 1.2f, 0.07f, 2.3f)
        // آویز رومیزی
        for (s in floatArrayOf(-1f, 1f)) {
            bx(cloth, X + s * 0.61f, 0.40f, Z, 0.02f, 0.28f, 2.3f)
            bx(cloth, X, 0.40f, Z + s * 1.16f, 1.2f, 0.28f, 0.02f)
            bx(border, X + s * 0.623f, 0.30f, Z, 0.012f, 0.04f, 2.32f)
            bx(border, X, 0.30f, Z + s * 1.173f, 1.24f, 0.04f, 0.012f)
            bx(border, X + s * 0.53f, TOP + 0.001f, Z, 0.03f, 0.004f, 2.16f)
            bx(border, X, TOP + 0.001f, Z + s * 1.08f, 1.09f, 0.004f, 0.03f)
            for (i in 0..44) bx(border, X + s * 0.62f, 0.235f, Z - 1.12f + i * 0.051f, 0.008f, 0.05f, 0.012f)
        }
    }

    fun mesh(season: Int): FloatArray {
        val m = VrMeshBuilder()
        if (season == 1) haftSin(m) else yalda(m)
        return m.toArray()
    }

    private fun haftSin(m: VrMeshBuilder) = with(m) {
        table(0x7A1F2B, 0xD4AF37)
        // آینه با قاب زرین (پشت سفره) و دو شمعدان
        bx(0xD4AF37, X - 0.45f, TOP + 0.34f, Z, 0.05f, 0.62f, 0.56f)
        bx(0xBFDDE3, X - 0.42f, TOP + 0.34f, Z, 0.012f, 0.52f, 0.46f)
        egg(0xD4AF37, X - 0.45f, TOP + 0.66f, Z, 0.028f, 0.1f, 0.2f, 16)
        line(0xFFFFFF, X - 0.413f, TOP + 0.2f, Z + 0.12f, X - 0.413f, TOP + 0.5f, Z - 0.04f, 0.008f)
        candle(X - 0.4f, Z - 0.42f); candle(X - 0.4f, Z + 0.42f)

        // ۱) سبزه: ظرف گرد، تیغه‌های سبز و روبان سرخ
        val gz = Z - 0.82f; val gx = X - 0.2f
        lathe(gx, TOP, gz, 0x1F8A8A, 0.12f, 0f, 0.17f, 0.07f, 0.16f, 0.075f)
        lathe(gx, TOP, gz, 0x5A3A20, 0.16f, 0.065f, 0.001f, 0.07f)
        val rnd = java.util.Random(13)
        repeat(230) {
            val a = rnd.nextFloat() * TAU; val r = sqrt(rnd.nextFloat()) * 0.135f
            val bx0 = gx + r * cos(a); val bz0 = gz + r * sin(a)
            val green = intArrayOf(0x3E8E2F, 0x57A83A, 0x77BF45)[rnd.nextInt(3)]
            line(green, bx0, TOP + 0.07f, bz0, bx0 + (rnd.nextFloat() - 0.5f) * 0.07f, TOP + 0.22f + rnd.nextFloat() * 0.09f,
                bz0 + (rnd.nextFloat() - 0.5f) * 0.07f, 0.008f)
        }
        lathe(gx, TOP, gz, 0xC8102E, 0.138f, 0.12f, 0.138f, 0.155f)
        egg(0xC8102E, gx + 0.145f, TOP + 0.137f, gz - 0.035f, 0.015f, 0.022f, 0.035f)
        egg(0xC8102E, gx + 0.145f, TOP + 0.137f, gz + 0.035f, 0.015f, 0.022f, 0.035f)

        // ۲) سمنو
        bowl(X + 0.3f, Z - 0.84f, 0x7A4418)
        egg(0x8A5220, X + 0.3f, TOP + 0.092f, Z - 0.84f, 0.07f, 0.018f)
        // ۳) سنجد
        bowl(X + 0.33f, Z - 0.53f, 0x6E3A14)
        repeat(24) {
            val a = rnd.nextFloat() * TAU; val r = sqrt(rnd.nextFloat()) * 0.075f
            egg(if (it % 3 == 0) 0xC0702A else 0xA9541F, X + 0.33f + r * cos(a), TOP + 0.1f + rnd.nextFloat() * 0.025f,
                Z - 0.53f + r * sin(a), 0.017f, 0.017f, 0.028f, 8)
        }
        // ۴) سیر: چند بوتهٔ سفید با نوک و خط‌های پره
        bowl(X + 0.33f, Z - 0.22f, 0xD8CFC0)
        for ((dx, dz) in listOf(-0.04f to -0.02f, 0.045f to -0.015f, 0f to 0.045f)) {
            val cx = X + 0.33f + dx; val cz = Z - 0.22f + dz
            lathe(cx, TOP + 0.08f, cz, floatArrayOf(0.012f, 0f, 0.042f, 0.015f, 0.045f, 0.038f, 0.026f, 0.064f, 0.007f, 0.078f, 0.005f, 0.11f), 12) {
                if (it % 2 == 0) 0xF4EFE6 else 0xDCCBD6
            }
        }
        // ۵) سیب سرخ با دمبرگ
        lathe(X + 0.3f, TOP, Z + 0.55f, 0xD4AF37, 0.07f, 0f, 0.17f, 0.035f, 0.17f, 0.042f)
        for ((dx, dy, dz) in listOf(Triple(-0.075f, 0.11f, -0.04f), Triple(0.07f, 0.11f, -0.05f), Triple(0.0f, 0.11f, 0.08f), Triple(0f, 0.2f, 0f))) {
            val ax = X + 0.3f + dx; val ay = TOP + dy; val az = Z + 0.55f + dz
            lathe(ax, ay, az, 0xC21D25, 0.012f, -0.062f, 0.05f, -0.055f, 0.074f, -0.01f, 0.072f, 0.03f, 0.048f, 0.063f, 0.01f, 0.052f)
            line(0x4A2C17, ax, ay + 0.05f, az, ax + 0.012f, ay + 0.1f, az, 0.008f)
            egg(0x3E8E2F, ax + 0.03f, ay + 0.085f, az, 0.028f, 0.004f, 0.014f, 8)
        }
        // ۶) سماق
        bowl(X + 0.33f, Z + 0.22f, 0x8C1C1C)
        lathe(X + 0.33f, TOP, Z + 0.22f, 0x9E2420, 0.085f, 0.088f, 0.001f, 0.135f)
        // ۷) سرکه در تُنگ بلور
        lathe(X + 0.3f, TOP, Z + 0.86f, 0xB9DCE0, 0.055f, 0f, 0.06f, 0.01f)
        lathe(X + 0.3f, TOP, Z + 0.86f, 0x8E3B12, 0.06f, 0.01f, 0.09f, 0.07f, 0.075f, 0.14f, 0.03f, 0.19f)
        lathe(X + 0.3f, TOP, Z + 0.86f, 0xB9DCE0, 0.03f, 0.19f, 0.022f, 0.27f, 0.038f, 0.3f)
        lathe(X + 0.3f, TOP, Z + 0.86f, 0xD4AF37, 0.038f, 0.3f, 0.001f, 0.345f)

        // سکه
        for ((k, p) in listOf(5 to (0.44f to 0.01f), 3 to (0.45f to 0.1f), 2 to (0.4f to 0.06f))) for (i in 0 until k)
            lathe(X + p.first, TOP + i * 0.014f, Z + p.second, if (i % 2 == 0) 0xF2C94C else 0xD4A52A, 0.035f, 0f, 0.035f, 0.011f, 0.001f, 0.012f)
        // تُنگ ماهی قرمز
        val fx = X - 0.18f; val fz = Z + 0.83f
        lathe(fx, TOP, fz, 0x9FD8E6, 0.06f, 0f, 0.075f, 0.01f)
        for (k in 0 until 10) {   // بدنهٔ شیشه‌ای به شکل حلقه‌های باریک تا ماهی‌ها دیده شوند
            val a = TAU * k / 10
            line(0xBFE9F2, fx + 0.075f * cos(a), TOP + 0.01f, fz + 0.075f * sin(a), fx + 0.17f * cos(a), TOP + 0.12f, fz + 0.17f * sin(a), 0.006f)
            line(0xBFE9F2, fx + 0.17f * cos(a), TOP + 0.12f, fz + 0.17f * sin(a), fx + 0.09f * cos(a), TOP + 0.25f, fz + 0.09f * sin(a), 0.006f)
        }
        lathe(fx, TOP, fz, 0x5CB8D6, 0.075f, 0.01f, 0.11f, 0.045f, 0.001f, 0.05f)
        lathe(fx, TOP, fz, 0xD4AF37, 0.09f, 0.25f, 0.105f, 0.27f)
        for ((dx, dy, dz) in listOf(Triple(0.03f, 0.1f, 0.03f), Triple(-0.04f, 0.16f, -0.05f))) {
            egg(0xFF5A14, fx + dx, TOP + dy, fz + dz, 0.022f, 0.026f, 0.052f)
            egg(0xFF8A3A, fx + dx, TOP + dy, fz + dz - 0.062f, 0.005f, 0.03f, 0.022f, 8)
            egg(0x101010, fx + dx + 0.02f, TOP + dy + 0.008f, fz + dz + 0.028f, 0.005f)
        }
        // تخم‌مرغ رنگی
        lathe(X + 0.05f, TOP, Z - 0.5f, 0xB08D57, 0.11f, 0f, 0.13f, 0.03f, 0.12f, 0.035f)
        listOf(0xD7263D, 0x1B9AAA, 0xF4B400, 0x6A4C93, 0x2E933C).forEachIndexed { i, c ->
            val a = TAU * i / 5
            val ex = X + 0.05f + 0.065f * cos(a); val ez = Z - 0.5f + 0.065f * sin(a)
            egg(c, ex, TOP + 0.082f, ez, 0.038f, 0.052f, 0.038f)
            lathe(ex, TOP + 0.082f, ez, 0xF5E9C0, 0.0395f, -0.008f, 0.0395f, 0.008f)
        }
        // رحلِ چوبی زیر کتاب اوستا (خود جلد با بافت کشیده می‌شود)
        bx(0x5A3418, X - 0.1f, TOP + 0.03f, Z, 0.34f, 0.06f, 0.5f)
        line(0x6B401F, X - 0.24f, TOP + 0.06f, Z - 0.2f, X - 0.24f, TOP + 0.24f, Z - 0.2f, 0.035f)
        line(0x6B401F, X - 0.24f, TOP + 0.06f, Z + 0.2f, X - 0.24f, TOP + 0.24f, Z + 0.2f, 0.035f)
    }

    private fun yalda(m: VrMeshBuilder) = with(m) {
        table(0x9B1B1B, 0xE0B64A)
        candle(X - 0.42f, Z - 0.55f); candle(X - 0.42f, Z + 0.55f)
        // هندوانهٔ درسته با راه‌راه
        lathe(X - 0.2f, TOP, Z - 0.8f, floatArrayOf(0.03f, 0f, 0.15f, 0.045f, 0.215f, 0.12f, 0.23f, 0.2f, 0.2f, 0.29f, 0.12f, 0.355f, 0.01f, 0.38f), 36) {
            if (it % 6 < 3) 0x1D5E2A else 0x63A04A
        }
        line(0x6B5A2A, X - 0.2f, TOP + 0.375f, Z - 0.8f, X - 0.17f, TOP + 0.43f, Z - 0.77f, 0.018f)
        // قاچ‌های هندوانه: پوست سبز، مغز سفید، گوشت سرخ و تخمه، رو به جلو
        lathe(X + 0.28f, TOP, Z - 0.62f, 0xD4AF37, 0.1f, 0f, 0.24f, 0.02f, 0.25f, 0.035f)
        for (i in 0 until 4) {
            val cz = Z - 0.77f + i * 0.1f
            val cx = X + 0.28f
            val layers = listOf(Triple(0.19f, 0x1D5E2A, 0.052f), Triple(0.17f, 0xE9F2C8, 0.054f), Triple(0.15f, 0xE0303A, 0.056f))
            for ((r, c, th) in layers) for (k in 0 until 10) {
                val a0 = PI.toFloat() * (0.18f + 0.064f * k); val a1 = a0 + PI.toFloat() * 0.066f
                val am = (a0 + a1) / 2f
                line(c, cx, TOP + 0.21f, cz, cx + r * 0.95f * cos(am), TOP + 0.21f - r * 0.95f * sin(am), cz, th * r / 0.15f)
            }
            for ((dx, dy) in listOf(-0.04f to -0.07f, 0.03f to -0.09f, 0f to -0.04f)) egg(0x1A0E08, cx + dx, TOP + 0.21f + dy, cz + 0.033f, 0.008f, 0.013f, 0.006f, 8)
        }
        // انار: چند درسته با تاج، یکی نصف‌شده با دانه‌ها
        lathe(X + 0.1f, TOP, Z + 0.02f, 0x1F8A8A, 0.08f, 0f, 0.2f, 0.06f, 0.215f, 0.075f)
        for ((dx, dy, dz) in listOf(Triple(-0.09f, 0.12f, -0.05f), Triple(0.08f, 0.12f, -0.07f), Triple(-0.02f, 0.12f, 0.1f), Triple(0f, 0.23f, -0.01f))) {
            val px = X + 0.1f + dx; val py = TOP + dy; val pz = Z + 0.02f + dz
            egg(0xA8141E, px, py, pz, 0.085f, 0.078f, 0.085f, 18)
            lathe(px, py, pz, 0x7A0F16, 0.022f, 0.07f, 0.02f, 0.095f, 0.034f, 0.12f)
        }
        val ox = X + 0.34f; val oz = Z + 0.34f
        lathe(ox, TOP, oz, 0xA8141E, 0.02f, 0f, 0.085f, 0.035f, 0.1f, 0.085f)
        lathe(ox, TOP, oz, 0xF1DDB0, 0.1f, 0.085f, 0.085f, 0.09f, 0.001f, 0.07f)
        val rnd = java.util.Random(30)
        repeat(60) {
            val a = rnd.nextFloat() * TAU; val r = sqrt(rnd.nextFloat()) * 0.075f
            egg(if (it % 4 == 0) 0xE8495A else 0xB80F2C, ox + r * cos(a), TOP + 0.087f + rnd.nextFloat() * 0.014f, oz + r * sin(a), 0.013f, 0.013f, 0.013f, 6)
        }
        // آجیل
        bowl(X + 0.33f, Z + 0.68f, 0x6E4A20)
        repeat(55) {
            val a = rnd.nextFloat() * TAU; val r = sqrt(rnd.nextFloat()) * 0.085f
            egg(intArrayOf(0xC8A15A, 0x8FA64A, 0x7A4A24, 0xE4CFA0, 0x3A2010)[it % 5], X + 0.33f + r * cos(a),
                TOP + 0.098f + rnd.nextFloat() * 0.035f * (1f - r / 0.09f), Z + 0.68f + r * sin(a), 0.018f, 0.012f, 0.014f, 6)
        }
        // خرمالو
        for ((dx, dz) in listOf(0.38f to 0.9f, 0.22f to 0.98f, 0.4f to 1.02f)) {
            egg(0xF07C12, X + dx, TOP + 0.055f, Z + dz, 0.065f, 0.055f, 0.065f, 16)
            for (k in 0 until 4) egg(0x4F6B22, X + dx + 0.022f * cos(k * 1.57f), TOP + 0.11f, Z + dz + 0.022f * sin(k * 1.57f), 0.024f, 0.006f, 0.016f, 8)
        }
        // سماور و قوری
        val sx = X - 0.25f; val sz = Z + 0.82f
        lathe(sx, TOP, sz, 0xC9A227, 0.11f, 0f, 0.09f, 0.03f, 0.05f, 0.06f, 0.13f, 0.11f, 0.15f, 0.22f, 0.11f, 0.31f, 0.05f, 0.33f, 0.04f, 0.38f)
        lathe(sx, TOP, sz, 0xF2EEE2, 0.03f, 0.38f, 0.07f, 0.41f, 0.072f, 0.45f, 0.03f, 0.48f, 0.001f, 0.5f)
        line(0xF2EEE2, sx + 0.06f, TOP + 0.43f, sz, sx + 0.14f, TOP + 0.48f, sz, 0.018f)
        line(0xC9A227, sx + 0.13f, TOP + 0.17f, sz, sx + 0.23f, TOP + 0.15f, sz, 0.03f)
        for (dz in floatArrayOf(-0.17f, 0.17f)) line(0x5A3418, sx, TOP + 0.18f, sz + dz, sx, TOP + 0.27f, sz + dz, 0.025f)
        // استکان چای
        for (dz in floatArrayOf(0.5f, 0.62f)) {
            lathe(X + 0.08f, TOP, Z + dz, 0xD4AF37, 0.055f, 0f, 0.058f, 0.008f, 0.001f, 0.009f)
            lathe(X + 0.08f, TOP, Z + dz, 0x9A3B0E, 0.025f, 0.009f, 0.02f, 0.04f, 0.032f, 0.08f, 0.001f, 0.08f)
            lathe(X + 0.08f, TOP, Z + dz, 0xDDEFF2, 0.032f, 0.08f, 0.035f, 0.095f)
        }
        // رحلِ دیوان حافظ
        bx(0x5A3418, X - 0.2f, TOP + 0.03f, Z - 0.3f, 0.34f, 0.06f, 0.5f)
    }

    /** جلد کتابِ روی سفره (اوستا در نوروز، دیوان حافظ در یلدا)؛ کمی رو به بیننده خم است. */
    fun book(season: Int): FloatArray {
        val m = VrMeshBuilder()
        val z = if (season == 1) Z else Z - 0.3f
        val x = if (season == 1) X - 0.1f else X - 0.2f
        val x0 = x - 0.14f; val y0 = TOP + 0.33f   // لبهٔ بالای جلد (عقب)
        val x1 = x + 0.14f; val y1 = TOP + 0.08f   // لبهٔ پایین (جلو)
        fun put(u: Float, v: Float, d: Float = 0f) =
            m.pt(x0 + (x1 - x0) * v + d * 0.67f, y0 + (y1 - y0) * v + d * 0.75f, z + 0.21f - 0.42f * u, 0.67f, 0.75f, 0f, 0xFFFFFF, u, v)
        fun face(d: Float) { put(0f, 0f, d); put(0f, 1f, d); put(1f, 1f, d); put(0f, 0f, d); put(1f, 1f, d); put(1f, 0f, d) }
        face(0.035f)
        // ضخامت ورق‌ها در لبهٔ پایین
        fun edge(u: Float, d: Float) = m.pt(x1 + d * 0.67f, y1 + d * 0.75f, z + 0.21f - 0.42f * u, 0.75f, -0.67f, 0f, 0xFFF3D0, 0.5f, 0.02f)
        edge(0f, 0f); edge(1f, 0f); edge(1f, 0.035f); edge(0f, 0f); edge(1f, 0.035f); edge(0f, 0.035f)
        return m.toArray()
    }

    fun coverBitmap(title: String, sub: String, leather: Int): Bitmap {
        val bmp = Bitmap.createBitmap(384, 256, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(leather)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF2CF6A.toInt(); style = Paint.Style.STROKE; strokeWidth = 7f }
        c.drawRect(RectF(14f, 14f, 370f, 242f), p)
        p.strokeWidth = 2f
        c.drawRect(RectF(28f, 28f, 356f, 228f), p)
        p.style = Paint.Style.FILL; p.textAlign = Paint.Align.CENTER; p.isFakeBoldText = true
        p.textSize = 104f
        p.textSize = minOf(104f, 104f * 300f / maxOf(1f, p.measureText(title)))
        c.drawText(title, 192f, 140f, p)
        p.textSize = 34f
        c.drawText(sub, 192f, 200f, p)
        return bmp
    }
}
