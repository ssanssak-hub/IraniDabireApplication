package com.example.persianfontkeyboard.dictionary.vr

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/** شخصیت‌های تاریخی: مدل سه‌بعدی ساده، رو به -Z و پا روی مبدأ. چهره‌ها برداشت هنری‌اند. */
internal enum class VrHero(
    val title: String, val robe: Int, val trim: Int, val hair: Int, val beard: Float,
    /** جای چهره در عکس (۰..۱): وسطِ افقی، خط چشم‌ها و خط لب‌ها؛ عکس روی صورت با همین‌ها میزان می‌شود. */
    val faceU: Float, val eyeV: Float, val mouthV: Float
) {
    CYRUS("کوروش بزرگ", 0xD9C9A0, 0x6B2A7A, 0x3A2518, 0.20f, 0.50f, 0.455f, 0.704f),
    DARIUS("داریوش", 0x1F3A7A, 0xD4AF37, 0x2C2016, 0.34f, 0.50f, 0.450f, 0.713f),
    SURENA("سورنا", 0x7A4A32, 0xB58B45, 0x1C130E, 0.10f, 0.47f, 0.460f, 0.735f),
    NADER("نادرشاه", 0x8E1F1F, 0xD4AF37, 0x33241B, 0.30f, 0.48f, 0.450f, 0.732f),
    REZA("رضا شاه", 0x5C5B3C, 0xB09A55, 0x8A857E, 0f, 0.48f, 0.455f, 0.705f);

    /** ارتفاع لب‌ها نسبت به مرکز سر (متر). */
    val mouthY: Float get() = VrCharacters.EYE_Y - (mouthV - eyeV) / VrCharacters.FACE_SCALE
}

internal object VrCharacters {
    /** مانع ویترین استوانهٔ کوروش: بازیکن از نزدیک‌ترین ضلع بیرون رانده می‌شود. */
    fun pushOutOfCase(x: Float, z: Float): FloatArray = pushOutOfBox(x, z, 1.4f, 3.4f, 6.3f, 7.7f)

    /** سفرهٔ هفت‌سین/یلدا یک جعبهٔ کامل است (با فاصلهٔ تن بازیکن)، تا از وسط آن هم رد نشود. */
    fun pushOutOfFeast(x: Float, z: Float): FloatArray =
        pushOutOfBox(x, z, VrFeast.X - 0.97f, VrFeast.X + 0.97f, VrFeast.Z - 1.45f, VrFeast.Z + 1.45f)

    fun pushOutOfBox(x: Float, z: Float, x0: Float, x1: Float, z0: Float, z1: Float): FloatArray {
        if (x <= x0 || x >= x1 || z <= z0 || z >= z1) return floatArrayOf(x, z)
        val near = minOf(x - x0, x1 - x, z - z0, z1 - z)
        return when (near) {
            x - x0 -> floatArrayOf(x0, z)
            x1 - x -> floatArrayOf(x1, z)
            z - z0 -> floatArrayOf(x, z0)
            else -> floatArrayOf(x, z1)
        }
    }

    const val BODY_RADIUS = 0.55f

    /** ارتفاع چشم‌ها نسبت به مرکز سر، و نسبت عکس به صورت (سهم عکس در هر متر؛ کمتر = چهرهٔ بزرگ‌تر). */
    const val EYE_Y = 0.022f
    const val FACE_SCALE = 3.2f

    private fun bump(x: Float, y: Float, cy: Float, sx: Float, sy: Float) = exp(-(x * x / (sx * sx) + (y - cy) * (y - cy) / (sy * sy)))

    /** بینی، ابرو، کاسهٔ چشم، لب و چانه؛ هماهنگ با جای لب در عکس. */
    private fun relief(x: Float, y: Float, mouthY: Float): Float {
        val nose = EYE_Y + (mouthY - EYE_Y) * 0.6f
        return 0.022f * bump(x, y, nose, 0.015f, 0.022f) + 0.008f * bump(x, y, nose + 0.022f, 0.009f, 0.03f) +
            0.004f * bump(abs(x) - 0.033f, y, EYE_Y + 0.018f, 0.024f, 0.009f) - 0.0022f * bump(abs(x) - 0.033f, y, EYE_Y, 0.016f, 0.009f) +
            0.004f * bump(x, y, mouthY, 0.022f, 0.009f) + 0.005f * bump(x, y, mouthY - 0.036f, 0.025f, 0.018f)
    }

    /** z سطح صورت در نقطهٔ (x, y نسبت به مرکز سر)؛ رو به جلو منفی است. */
    fun faceZ(h: VrHero, x: Float, y: Float): Float {
        val ny = (y / 0.147f).coerceIn(-1f, 1f)
        val c = kotlin.math.sqrt(1f - ny * ny)
        val nx = (x / (0.117f * c)).coerceIn(-1f, 1f)
        return -0.122f * c * kotlin.math.sqrt(1f - nx * nx) - relief(x, y, h.mouthY)
    }

    /** بازیکن از داخل دایرهٔ هر مانع (x, z) به لبهٔ آن رانده می‌شود تا از آدم‌ها رد نشود. */
    fun pushOutOfPeople(x: Float, z: Float, people: List<FloatArray>, radius: Float = BODY_RADIUS): FloatArray {
        var px = x; var pz = z
        for (c in people) {
            val dx = px - c[0]; val dz = pz - c[1]
            val d = kotlin.math.sqrt(dx * dx + dz * dz)
            if (d >= radius) continue
            if (d < 1e-4f) px = c[0] + radius else { px = c[0] + dx / d * radius; pz = c[1] + dz / d * radius }
        }
        return floatArrayOf(px, pz)
    }

    /** دایره‌های مانع لوح ترجمهٔ منشور و دو لاماسو. */
    val SOLIDS: List<FloatArray> by lazy {
        listOf(-0.65f, 0f, 0.65f).map { floatArrayOf(BOARD_X + it * 0.707f, BOARD_Z + it * 0.707f) } +
            listOf(-4.4f, 4.4f).flatMap { x -> listOf(floatArrayOf(x, -12.9f), floatArrayOf(x, -12.3f)) }
    }

    /** آتشدان‌های تخت جمشید (x, z). */
    val ALTARS = arrayOf(floatArrayOf(-2.6f, -9.5f), floatArrayOf(2.6f, -9.5f))

    const val BODY = 0; const val THIGH = 1; const val SHIN = 2; const val ARM = 3; const val FOREARM = 4; const val FACE = 5

    private fun VrMeshBuilder.p(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float, u: Float, v: Float, c: Int, k: Float = 1f) =
        v(x, y, z, nx, ny, nz, u, v, rgbF(c, 0) * k, rgbF(c, 1) * k, rgbF(c, 2) * k)

    /** سطح نرم از حلقه‌های بیضی (y, rx, rz)؛ زاویهٔ صفر رو به جلو (-Z). */
    private fun VrMeshBuilder.loft(c: Int, vararg r: FloatArray, x: Float = 0f, z: Float = 0f, from: Float = 0f, to: Float = 360f, fold: Float = 0f) {
        val n = 36
        for (i in 0 until r.size - 1) for (s in 0 until n) {
            fun put(k: Int, t: Int) {
                val a = ((from + (to - from) * t / n) * PI / 180).toFloat()
                val q = r[k]
                val wave = sin(a * 11f + sin(a * 3f))
                val w = 1f + fold * wave
                val tilt = a + fold * 6f * cos(a * 11f + sin(a * 3f))
                val grain = 1f + 0.035f * sin(a * 47f + q[0] * 190f) + fold * 2.2f * wave
                p(x + q[1] * w * sin(a), q[0], z - q[2] * w * cos(a), sin(tilt), 0.15f, -cos(tilt), 0f, 0f, c, grain)
            }
            put(i, s); put(i + 1, s); put(i + 1, s + 1); put(i, s); put(i + 1, s + 1); put(i, s + 1)
        }
    }

    private fun e(y: Float, rx: Float, rz: Float = rx) = floatArrayOf(y, rx, rz)

    /** کرهٔ بیضی: سر، مو، ریش و دست. */
    private fun VrMeshBuilder.ball(c: Int, y: Float, rx: Float, ry: Float, rz: Float, x: Float = 0f, z: Float = 0f) {
        val small = maxOf(rx, ry, rz) < 0.04f
        val rows = if (small) 6 else 14
        val cols = if (small) 8 else 24
        fun put(i: Int, j: Int) {
            val la = (-PI / 2 + PI * i / rows).toFloat(); val a = (2 * PI * j / cols).toFloat()
            val nx = cos(la) * sin(a); val ny = sin(la); val nz = -cos(la) * cos(a)
            p(x + rx * nx, y + ry * ny, z + rz * nz, nx, ny, nz, 0f, 0f, c)
        }
        for (i in 0 until rows) for (j in 0 until cols) {
            put(i, j); put(i + 1, j); put(i + 1, j + 1); put(i, j); put(i + 1, j + 1); put(i, j + 1)
        }
    }

    /** صورت: پوستهٔ جلوی سر با بافت عکس و برجستگی بینی. */
    private fun face(m: VrMeshBuilder, h: VrHero) {
        val n = 40
        fun put(i: Int, j: Int) {
            val la = ((-58 + 108f * i / n) * PI / 180).toFloat(); val a = ((-68 + 136f * j / n) * PI / 180).toFloat()
            val nx = cos(la) * sin(a); val ny = sin(la); val nz = -cos(la) * cos(a)
            val x = 0.117f * nx; val y = 0.147f * ny
            m.p(x, 1.66f + y, 0.122f * nz - relief(x, y, h.mouthY), nx, ny, nz,
                h.faceU - x * FACE_SCALE, h.eyeV + (EYE_Y - y) * FACE_SCALE, 0xFFFFFF)
        }
        for (i in 0 until n) for (j in 0 until n) {
            put(i, j); put(i + 1, j); put(i + 1, j + 1); put(i, j); put(i + 1, j + 1); put(i, j + 1)
        }
    }

    /** سر (با مو و ریش و کلاه) را از تن جدا می‌کند تا بتواند بچرخد. */
    fun splitHead(h: VrHero, body: FloatArray, head: Boolean): FloatArray {
        val st = VrMeshBuilder.STRIDE_FLOATS
        val out = ArrayList<Float>(body.size)
        for (t in body.indices step st * 3) {
            val y = (body[t + 1] + body[t + st + 1] + body[t + 2 * st + 1]) / 3f
            val hairy = abs(body[t + 8] - rgbF(h.hair, 0)) < 0.05f && abs(body[t + 9] - rgbF(h.hair, 1)) < 0.05f
            if ((y > 1.48f || (hairy && y > 1.29f && body[t + 2] < -0.08f)) == head) for (i in t until t + st * 3) out.add(body[i])
        }
        return out.toFloatArray()
    }

    /** دهان باز هنگام حرف زدن (مرکز روی مبدأ). */
    fun mouthMesh(): FloatArray {
        val m = VrMeshBuilder()
        m.ball(0x2A0D0A, 0f, 0.021f, 0.009f, 0.006f)
        return m.toArray()
    }

    fun part(h: VrHero, part: Int, skin: Int): FloatArray {
        val m = VrMeshBuilder()
        val royal = h == VrHero.CYRUS || h == VrHero.DARIUS || h == VrHero.NADER
        val leg = if (royal) h.trim else h.robe
        val boot = if (h == VrHero.REZA) 0x1A120C else 0x4A3020
        when (part) {
            FACE -> face(m, h)
            THIGH -> m.loft(leg, e(0.02f, 0.09f), e(-0.08f, 0.094f), e(-0.2f, 0.083f), e(-0.34f, 0.064f), e(-0.43f, 0.058f))
            SHIN -> {
                m.ball(leg, 0f, 0.06f, 0.06f, 0.06f)
                m.loft(boot, e(0f, 0.058f), e(-0.05f, 0.062f), e(-0.12f, 0.069f, 0.074f), e(-0.24f, 0.052f), e(-0.34f, 0.037f), e(-0.39f, 0.042f))
                m.ball(boot, -0.41f, 0.062f, 0.045f, 0.13f, z = -0.05f)
                m.ball(boot, -0.405f, 0.056f, 0.052f, 0.065f, z = 0.025f)
                m.ball(0x1A120C, -0.447f, 0.064f, 0.012f, 0.135f, z = -0.045f)
            }
            ARM -> { m.ball(h.robe, -0.025f, 0.078f, 0.095f, 0.082f); m.loft(h.robe, e(0f, 0.072f), e(-0.07f, 0.064f), e(-0.14f, 0.062f), e(-0.24f, 0.048f), e(-0.29f, 0.047f)) }
            FOREARM -> {
                m.ball(h.robe, 0f, 0.047f, 0.047f, 0.047f)
                m.loft(h.robe, e(0f, 0.047f), e(-0.22f, if (royal) 0.06f else 0.036f))
                m.loft(h.trim, e(-0.2f, 0.062f), e(-0.23f, 0.062f))
                m.loft(skin, e(-0.22f, 0.03f, 0.034f), e(-0.26f, 0.022f, 0.03f))
                m.ball(skin, -0.275f, 0.027f, 0.042f, 0.042f)
                for (f in 0 until 4) {
                    val fz = -0.028f + f * 0.019f
                    m.loft(skin, e(-0.3f, 0.01f), e(-0.34f, 0.009f), e(-0.357f, 0.004f), z = fz)
                }
                m.ball(skin, -0.29f, 0.011f, 0.03f, 0.011f, z = -0.047f)
            }
            else -> {
                m.loft(h.robe, e(0.94f, 0.165f, 0.115f), e(1.02f, 0.148f, 0.103f), e(1.1f, 0.152f, 0.106f), e(1.2f, 0.185f, 0.128f),
                    e(1.3f, 0.212f, 0.142f), e(1.37f, 0.228f, 0.128f), e(1.42f, 0.232f, 0.108f), e(1.455f, 0.185f, 0.09f), e(1.48f, 0.11f, 0.075f), e(1.495f, 0.065f))
                val hem = if (royal) 0.42f else 0.74f
                m.loft(h.robe, e(hem, if (royal) 0.27f else 0.2f, if (royal) 0.21f else 0.15f), e(0.7f, if (royal) 0.215f else 0.19f, if (royal) 0.165f else 0.14f), e(0.96f, 0.168f, 0.118f), fold = if (royal) 0.06f else 0.02f)
                m.loft(h.trim, e(hem, if (royal) 0.275f else 0.203f, if (royal) 0.215f else 0.153f), e(hem + 0.05f, if (royal) 0.268f else 0.2f, if (royal) 0.209f else 0.151f))
                m.loft(if (h == VrHero.REZA) 0x2A1C10 else h.trim, e(0.95f, 0.175f, 0.125f), e(1.01f, 0.168f, 0.118f))
                if (h != VrHero.SURENA) m.loft(h.trim, e(0.45f, 0.33f, 0.27f), e(1.0f, 0.22f, 0.16f), e(1.43f, 0.23f, 0.125f), from = 110f, to = 250f, fold = 0.05f)
                m.loft(skin, e(1.44f, 0.072f), e(1.49f, 0.058f), e(1.57f, 0.058f))
                m.ball(skin, 1.66f, 0.114f, 0.144f, 0.119f)
                for (s in floatArrayOf(-0.114f, 0.114f)) m.ball(skin, 1.65f, 0.018f, 0.033f, 0.022f, x = s)
                if (h != VrHero.REZA) m.loft(h.hair, e(1.50f, 0.15f, 0.14f), e(1.6f, 0.17f, 0.15f), e(1.72f, 0.125f, 0.132f), from = 80f, to = 280f)
                else m.loft(h.hair, e(1.62f, 0.117f, 0.123f), e(1.73f, 0.116f, 0.121f), from = 75f, to = 285f)
                if (h == VrHero.NADER || h == VrHero.CYRUS) {
                    val low = if (h == VrHero.CYRUS) 1.44f else 1.3f
                    m.loft(h.hair, e(low, 0.045f, 0.03f), e(1.5f, 0.085f, 0.11f), e(1.575f, 0.098f, 0.128f), from = -100f, to = 100f)
                }
                // شیب شانه تا گردن، شال آویزان کمر و شمشیر کنار ران
                for (s in floatArrayOf(-1f, 1f)) m.ball(h.robe, 1.425f, 0.11f, 0.055f, 0.085f, x = s * 0.125f)
                val hip = if (royal) -0.285f else -0.215f
                m.loft(0x3A2416, e(0.42f, 0.014f, 0.028f), e(0.9f, 0.022f, 0.035f), x = hip, z = 0.03f)
                m.loft(0xD4AF37, e(0.9f, 0.02f, 0.02f), e(1.0f, 0.018f, 0.018f), x = hip + 0.03f, z = 0.03f)
                m.ball(0xD4AF37, 0.9f, 0.055f, 0.012f, 0.02f, x = hip, z = 0.03f)
                m.ball(0xD4AF37, 0.42f, 0.018f, 0.025f, 0.03f, x = hip, z = 0.03f)
                if (royal) for (k in 0 until 2) m.loft(h.trim, e(0.62f - k * 0.07f, 0.034f, 0.008f), e(0.96f, 0.022f, 0.008f), x = 0.03f + k * 0.055f, z = -0.19f + k * 0.01f)
                details(m, h)
                when (h) {
                    VrHero.CYRUS -> { m.loft(0xB9A27A, e(1.73f, 0.128f, 0.134f), e(1.83f, 0.11f), e(1.87f, 0.01f)); m.loft(0xD4AF37, e(1.73f, 0.132f, 0.138f), e(1.765f, 0.13f, 0.136f)) }
                    VrHero.DARIUS -> {
                        m.loft(0xD4AF37, e(1.735f, 0.13f, 0.136f), e(1.81f, 0.14f, 0.144f))
                        for (k in 0 until 10) m.ball(0xD4AF37, 1.82f, 0.022f, 0.03f, 0.022f, x = 0.135f * sin(k * 0.628f), z = -0.138f * cos(k * 0.628f))
                        m.ball(h.hair, 1.78f, 0.12f, 0.06f, 0.12f)
                    }
                    VrHero.SURENA -> m.loft(0x6B4A30, e(1.72f, 0.15f), e(1.80f, 0.165f), e(1.87f, 0.12f), e(1.89f, 0.01f))
                    VrHero.NADER -> {
                        m.loft(0xD4AF37, e(1.73f, 0.132f, 0.138f), e(1.8f, 0.138f, 0.142f))
                        m.loft(h.robe, e(1.8f, 0.132f), e(1.96f, 0.15f), e(2.02f, 0.09f), e(2.04f, 0.01f))
                        m.ball(0x1F7A50, 1.77f, 0.025f, 0.03f, 0.012f, z = -0.145f)
                    }
                    VrHero.REZA -> {   // سر بی‌کلاه مانند عکس، با حمایل و نشان
                        for (k in 0 until 14) m.ball(0xEDE9DD, 1.42f - k * 0.034f, 0.03f, 0.028f, 0.01f, x = 0.15f - k * 0.022f, z = -0.13f)
                        m.ball(0xD9D9D0, 1.24f, 0.038f, 0.038f, 0.012f, x = -0.1f, z = -0.133f)
                        for (k in 0 until 5) m.ball(0xB09A55, 1.36f - k * 0.075f, 0.014f, 0.014f, 0.008f, z = -0.14f)
                    }
                }
            }
        }
        return m.toArray()
    }

    /** زیورها و مو و ریش هر شخصیت. */
    private fun details(m: VrMeshBuilder, h: VrHero) {
        val gold = 0xD4AF37
        val rnd = java.util.Random(h.ordinal + 11L)
        fun curls(c: Int, n: Int, y0: Float, y1: Float, rx: Float, rz: Float, from: Float, to: Float, size: Float) {
            repeat(n) {
                val a = ((from + rnd.nextFloat() * (to - from)) * PI / 180).toFloat()
                m.ball(c, y0 + rnd.nextFloat() * (y1 - y0), size, size, size, x = rx * sin(a), z = -rz * cos(a))
            }
        }
        fun ring(c: Int, y: Float, rx: Float, rz: Float, n: Int, size: Float) {
            for (k in 0 until n) {
                val a = (2 * PI * k / n).toFloat()
                m.ball(c, y, size, size, size, x = rx * sin(a), z = -rz * cos(a))
            }
        }
        // ریش سه‌بعدی روی خط فک و چانه، درست روی ریشِ عکس (دهان باز می‌ماند)
        if (h.beard >= 0.2f) {
            val chinTop = h.mouthY - 0.034f
            repeat(110) {   // تارهای چانه (باریک و کشیده تا ریشِ عکس از لابه‌لا دیده شود)
                val x = (rnd.nextFloat() - 0.5f) * 0.10f
                val y = chinTop - rnd.nextFloat() * 0.032f - x * x * 2f
                m.ball(h.hair, 1.66f + y, 0.0028f, 0.0085f, 0.003f, x = x, z = faceZ(h, x, y))
            }
            for (s in floatArrayOf(-1f, 1f)) repeat(45) {   // دو طرف فک
                val t = rnd.nextFloat()
                val x = s * (0.099f - 0.052f * t + (rnd.nextFloat() - 0.5f) * 0.01f)
                val y = -0.045f + (chinTop - 0.012f + 0.045f) * t + (rnd.nextFloat() - 0.5f) * 0.012f
                m.ball(h.hair, 1.66f + y, 0.0028f, 0.0085f, 0.003f, x = x, z = faceZ(h, x, y))
            }
        }
        // یقه، کمربند و سگک
        ring(if (h == VrHero.REZA) 0x2A1C10 else gold, 1.475f, 0.085f, 0.085f, 28, 0.009f)
        ring(gold, 0.98f, 0.176f, 0.126f, 36, 0.01f)
        m.ball(gold, 0.98f, 0.035f, 0.03f, 0.012f, z = -0.132f)
        when (h) {
            VrHero.CYRUS, VrHero.DARIUS -> {
                // گل‌های دوازده‌پر و حاشیهٔ دامن
                for (row in 0 until 2) for (k in -2..2) {
                    val y = 0.55f + row * 0.22f
                    val a = k * 0.55f + row * 0.27f
                    val r = if (row == 0) 0.255f else 0.205f
                    val x = r * sin(a); val z = -r * 0.8f * cos(a)
                    m.ball(gold, y, 0.011f, 0.011f, 0.008f, x = x, z = z)
                    for (p in 0 until 8) m.ball(gold, y + 0.024f * sin(p * 0.785f), 0.007f, 0.007f, 0.005f, x = x + 0.024f * cos(p * 0.785f), z = z)
                }
                ring(gold, 0.45f, 0.285f, 0.222f, 56, 0.011f)
                curls(h.hair, 110, 1.48f, 1.66f, 0.15f, 0.14f, 95f, 265f, 0.022f)
                if (h == VrHero.CYRUS) curls(h.hair, 80, 1.46f, 1.575f, 0.082f, 0.122f, -75f, 75f, 0.016f)
                else for (i in -4..4) {   // ریش بلند استوانه‌ای داریوش
                    val rings = Array(13) { k -> e(1.30f + k * 0.022f, if (k % 2 == 0) 0.012f else 0.0085f) }
                    m.loft(h.hair, *rings, x = i * 0.019f, z = -0.128f + i * i * 0.0022f)
                }
            }
            VrHero.NADER -> {
                curls(h.hair, 120, 1.32f, 1.565f, 0.075f, 0.115f, -80f, 80f, 0.017f)
                for (k in -7..7) m.ball(gold, 1.3f + k * k * 0.0033f, 0.011f, 0.011f, 0.008f, x = k * 0.022f, z = -0.15f)
                m.ball(gold, 1.24f, 0.045f, 0.045f, 0.012f, z = -0.145f)
                ring(0xF2EEE2, 1.805f, 0.142f, 0.146f, 40, 0.009f)
                ring(0x1F7A50, 1.765f, 0.14f, 0.144f, 10, 0.012f)
            }
            VrHero.SURENA -> {
                curls(h.hair, 170, 1.47f, 1.68f, 0.16f, 0.14f, 75f, 285f, 0.025f)
                curls(0x6B4A30, 160, 1.73f, 1.86f, 0.158f, 0.158f, 0f, 360f, 0.019f)
                for (row in 0 until 7) ring(0x5A4636, 1.05f + row * 0.055f, 0.17f + row * 0.007f, 0.115f + row * 0.003f, 30, 0.012f)
            }
            VrHero.REZA -> {
                for (s in floatArrayOf(-0.17f, 0.17f)) {   // سردوشی
                    m.ball(0x3F3E28, 1.455f, 0.075f, 0.014f, 0.05f, x = s)
                    m.ball(gold, 1.47f, 0.012f, 0.008f, 0.012f, x = s)
                }
                for (k in 0 until 10) {
                    val a = k * 0.628f
                    m.ball(0xE6E2D6, 1.21f + 0.04f * sin(a), 0.01f, 0.01f, 0.007f, x = 0.085f + 0.04f * cos(a), z = -0.135f)
                }
                for (k in 0 until 3) {
                    m.ball(0x8E1F1F, 1.34f, 0.012f, 0.026f, 0.006f, x = 0.055f + k * 0.032f, z = -0.138f)
                    m.ball(gold, 1.305f, 0.013f, 0.013f, 0.007f, x = 0.055f + k * 0.032f, z = -0.14f)
                }
            }
        }
    }

    /** جای تندیس‌ها (x, z) به ترتیب شخصیت‌ها، و لوح‌های پنهان. */
    val STATUES = Array(5) { floatArrayOf(-3.2f, 6f - it * 3.8f) }
    val TABLETS = arrayOf(floatArrayOf(6.3f, 11.5f), floatArrayOf(-6.3f, 8f), floatArrayOf(6.3f, -3f), floatArrayOf(-6.3f, -10f), floatArrayOf(2f, -11.5f))

    /** جای نگهبان و پیشکش‌آور (x, z, زاویه) در ثانیهٔ [sec]؛ رفت‌وبرگشت در سمت راست تالار. */
    fun walker(i: Int, sec: Float): FloatArray {
        val p = (sec * 0.8f / 28f + i * 0.37f) % 1f
        val forward = p < 0.5f
        val z = if (forward) 7f - p * 28f else -7f + (p - 0.5f) * 28f
        return floatArrayOf(4.6f + (i % 2) * 0.9f, z, if (forward) 0f else 180f)
    }

    private const val SKIN = 0xB98260
    private const val HAIR = 0x24180F

    /** سر کامل: چشم و ابرو و بینی و لب، ریش و موی مجعد و کلاه پارسی. */
    private fun VrMeshBuilder.walkerHead(cap: Int, rnd: java.util.Random) {
        loft(SKIN, e(1.43f, 0.055f), e(1.53f, 0.048f))
        ball(SKIN, 1.63f, 0.096f, 0.125f, 0.102f)
        for (s in floatArrayOf(-1f, 1f)) {
            ball(SKIN, 1.63f, 0.015f, 0.028f, 0.018f, x = s * 0.096f)
            ball(0xF1EBE0, 1.648f, 0.017f, 0.0085f, 0.006f, x = s * 0.033f, z = -0.094f)
            ball(0x1A1008, 1.648f, 0.0075f, 0.0075f, 0.004f, x = s * 0.033f, z = -0.1f)
            ball(HAIR, 1.668f, 0.025f, 0.0055f, 0.007f, x = s * 0.035f, z = -0.095f)
            ball(HAIR, 1.583f, 0.027f, 0.009f, 0.01f, x = s * 0.022f, z = -0.098f)   // سبیل
        }
        loft(SKIN, e(1.605f, 0.018f, 0.018f), e(1.65f, 0.007f, 0.007f), z = -0.098f)
        ball(SKIN, 1.606f, 0.018f, 0.012f, 0.016f, z = -0.104f)
        ball(0x8A4A3C, 1.566f, 0.022f, 0.006f, 0.007f, z = -0.092f)
        loft(HAIR, e(1.43f, 0.028f, 0.018f), e(1.49f, 0.062f, 0.045f), e(1.553f, 0.072f, 0.05f), z = -0.048f)
        repeat(70) {   // ریش مجعد
            val a = (rnd.nextFloat() - 0.5f) * 2.2f
            val y = 1.45f + rnd.nextFloat() * 0.105f
            ball(HAIR, y, 0.012f, 0.012f, 0.012f, x = 0.072f * sin(a), z = -0.05f - 0.048f * cos(a))
        }
        repeat(90) {   // موی پشت سر تا شانه
            val a = ((80f + rnd.nextFloat() * 200f) * PI / 180).toFloat()
            ball(HAIR, 1.5f + rnd.nextFloat() * 0.17f, 0.019f, 0.019f, 0.019f, x = 0.105f * sin(a), z = -0.1f * cos(a))
        }
        loft(cap, e(1.69f, 0.102f, 0.108f), e(1.8f, 0.112f, 0.118f), e(1.815f, 0.01f))
        loft(0xD4AF37, e(1.69f, 0.106f, 0.112f), e(1.715f, 0.106f, 0.112f))
    }

    /** تن نگهبان (kind=0، نیزه در دست راست) یا پیشکش‌آور (سینی در دو دست). */
    fun walkerMesh(robe: Int, kind: Int): FloatArray {
        val m = VrMeshBuilder()
        val trim = 0xD4AF37
        m.loft(robe, e(0.22f, 0.215f, 0.165f), e(0.55f, 0.18f, 0.135f), e(0.9f, 0.152f, 0.108f), fold = 0.07f)
        m.loft(robe, e(0.9f, 0.152f, 0.108f), e(1.05f, 0.14f, 0.1f), e(1.22f, 0.185f, 0.125f), e(1.36f, 0.215f, 0.122f),
            e(1.43f, 0.185f, 0.095f), e(1.47f, 0.065f, 0.06f), fold = 0.012f)
        m.loft(trim, e(0.22f, 0.222f, 0.172f), e(0.27f, 0.218f, 0.168f))
        m.loft(trim, e(0.96f, 0.157f, 0.113f), e(1.01f, 0.153f, 0.11f))
        m.loft(trim, e(1.455f, 0.085f, 0.075f), e(1.475f, 0.075f, 0.068f))
        for (s in floatArrayOf(-1f, 1f)) m.ball(robe, 1.375f, 0.085f, 0.065f, 0.08f, x = s * 0.17f)
        m.walkerHead(if (kind == 0) 0x6B2A20 else robe, java.util.Random(31L + kind))
        if (kind == 0) {
            // دست راست دور نیزه
            m.loft(robe, e(1.38f, 0.06f), e(1.12f, 0.046f), x = 0.245f)
            m.loft(robe, e(1.12f, 0.046f), e(1.08f, 0.055f), x = 0.26f, z = -0.04f)
            m.ball(SKIN, 1.08f, 0.032f, 0.045f, 0.038f, x = 0.29f, z = -0.08f)
            m.loft(0x4A3020, e(0.02f, 0.015f), e(2.0f, 0.015f), x = 0.29f, z = -0.08f)
            m.loft(0xC9C9C0, e(2.0f, 0.02f, 0.012f), e(2.06f, 0.038f, 0.012f), e(2.18f, 0.003f, 0.003f), x = 0.29f, z = -0.08f)
            m.ball(trim, 0.03f, 0.028f, 0.035f, 0.028f, x = 0.29f, z = -0.08f)   // انار ته نیزه
        } else {
            for (s in floatArrayOf(-1f, 1f)) {
                m.loft(robe, e(1.38f, 0.058f), e(1.1f, 0.045f), x = s * 0.235f)
                for (k in 0 until 6) m.ball(robe, 1.1f, 0.043f, 0.043f, 0.043f, x = s * (0.235f - k * 0.02f), z = -k * 0.038f)
                m.ball(SKIN, 1.1f, 0.03f, 0.024f, 0.042f, x = s * 0.11f, z = -0.23f)
            }
            m.loft(trim, e(1.105f, 0.04f), e(1.12f, 0.17f, 0.11f), e(1.14f, 0.18f, 0.115f), e(1.13f, 0.01f), z = -0.25f)
            for (k in 0 until 7) m.ball(if (kind == 1) 0xC21D25 else 0xE08A1E, 1.165f, 0.033f, 0.033f, 0.033f,
                x = -0.105f + k * 0.035f, z = -0.25f + (k % 2) * 0.035f)
        }
        return m.toArray()
    }

    /** دست آزاد نگهبان؛ مبدأ = شانه، تا هنگام راه رفتن تاب بخورد. */
    fun walkerArm(robe: Int): FloatArray {
        val m = VrMeshBuilder()
        m.loft(robe, e(0.01f, 0.058f), e(-0.28f, 0.044f), e(-0.5f, 0.048f))
        m.loft(0xD4AF37, e(-0.47f, 0.052f), e(-0.5f, 0.052f))
        m.ball(SKIN, -0.55f, 0.026f, 0.055f, 0.034f)
        m.ball(SKIN, -0.53f, 0.011f, 0.028f, 0.011f, z = -0.035f)
        return m.toArray()
    }

    /** پا؛ مبدأ = لگن. دامنِ لباس بالای پا را می‌پوشاند. */
    fun walkerLeg(): FloatArray {
        val m = VrMeshBuilder()
        m.loft(0x5A4030, e(0f, 0.07f), e(-0.45f, 0.05f), e(-0.62f, 0.056f), e(-0.86f, 0.032f))
        m.ball(0x3A2416, -0.88f, 0.05f, 0.045f, 0.055f)
        m.ball(0x3A2416, -0.9f, 0.052f, 0.032f, 0.11f, z = -0.055f)
        m.ball(0x1A120C, -0.928f, 0.056f, 0.01f, 0.115f, z = -0.05f)
        return m.toArray()
    }

    fun torchPole(): FloatArray {
        val m = VrMeshBuilder()
        for (s in floatArrayOf(-7.3f, 7.3f)) for (z in floatArrayOf(-8f, 0f, 8f)) {
            m.box(s, 1.2f, z, 0.08f, 2.4f, 0.08f, 0.3f, 0.2f, 0.1f)
            m.box(s, 2.45f, z, 0.22f, 0.14f, 0.22f, 0.83f, 0.69f, 0.22f)
        }
        return m.toArray()
    }

    fun tabletMesh(): FloatArray {
        val m = VrMeshBuilder()
        m.box(0f, 0.25f, 0f, 0.34f, 0.44f, 0.09f, 0.72f, 0.48f, 0.3f)
        for (i in 0 until 6) m.box(0f, 0.1f + i * 0.062f, -0.05f, 0.25f - (i % 3) * 0.03f, 0.022f, 0.008f, 0.3f, 0.17f, 0.1f)
        return m.toArray()
    }

    fun crownMesh(): FloatArray {
        val m = VrMeshBuilder()
        for (k in 0 until 18) {
            val a = (2 * PI * k / 18).toFloat()
            m.ball(0xFFD54A, 2.12f + if (k % 2 == 0) 0.025f else 0f, 0.022f, 0.03f, 0.022f, x = 0.11f * sin(a), z = 0.11f * cos(a))
        }
        return m.toArray()
    }

    fun chestMesh(): FloatArray {
        val m = VrMeshBuilder()
        m.box(0f, 0.25f, -11.5f, 0.9f, 0.5f, 0.55f, 0.45f, 0.26f, 0.12f)
        m.box(0f, 0.55f, -11.5f, 0.94f, 0.1f, 0.59f, 0.83f, 0.69f, 0.22f)
        for (i in 0 until 12) m.ball(0xFFD54A, 0.64f, 0.07f, 0.05f, 0.07f, x = -0.33f + (i % 6) * 0.13f, z = -11.6f + (i / 6) * 0.18f)
        return m.toArray()
    }

    /** دروازهٔ زمان. */
    fun gateMesh(): FloatArray {
        val m = VrMeshBuilder()
        for (s in floatArrayOf(-0.75f, 0.75f)) m.box(VrMore.GATE_X + s, 1.3f, VrMore.GATE_Z, 0.3f, 2.6f, 0.35f, 0.75f, 0.68f, 0.55f)
        m.box(VrMore.GATE_X, 2.75f, VrMore.GATE_Z, 2.0f, 0.3f, 0.45f, 0.83f, 0.69f, 0.22f)
        return m.toArray()
    }

    // آلبوم عکس روی قفسهٔ کتاب‌های دیوار ورودی (رو به -z)
    private const val ALBUM_X = -2.7f
    private const val ALBUM_Y = 1.84f
    private const val ALBUM_Z = 13.34f
    private const val ALBUM_W = 0.9f
    private const val ALBUM_H = 0.6f

    fun albumMesh(): FloatArray {
        val m = VrMeshBuilder()
        m.box(ALBUM_X, ALBUM_Y, ALBUM_Z + 0.08f, ALBUM_W + 0.04f, ALBUM_H + 0.04f, 0.1f, 0.83f, 0.69f, 0.22f)
        fun put(u: Float, v: Float) = m.p(ALBUM_X + ALBUM_W * (0.5f - u), ALBUM_Y + ALBUM_H * (0.5f - v), ALBUM_Z, 0f, 0f, -1f, u, v, 0xFFFFFF)
        put(0f, 0f); put(0f, 1f); put(1f, 1f); put(0f, 0f); put(1f, 1f); put(1f, 0f)
        return m.toArray()
    }

    /** فاصلهٔ برخورد پرتو با آلبوم، یا −۱. */
    fun hitAlbum(ox: Float, oy: Float, oz: Float, dx: Float, dy: Float, dz: Float): Float {
        if (dz <= 1e-4f) return -1f
        val t = (ALBUM_Z - oz) / dz
        if (t <= 0f || abs(ox + dx * t - ALBUM_X) > ALBUM_W / 2f || abs(oy + dy * t - ALBUM_Y) > ALBUM_H / 2f) return -1f
        return t
    }

    /** استوانهٔ توپر و بشکه‌ای؛ بدنه و هر دو سر با خط میخی. */
    fun cylinderMesh(): FloatArray {
        val m = VrMeshBuilder()
        val n = 40; val segs = 64
        fun chip(x: Float, a: Float) = exp(-((x - 0.3f) * (x - 0.3f) / 0.006f + (a - 1.1f) * (a - 1.1f) / 0.12f)) +
            0.7f * exp(-((x + 0.45f) * (x + 0.45f) / 0.004f + (a - 4.2f) * (a - 4.2f) / 0.2f))
        fun radius(t: Float, a: Float): Float {
            val x = -0.45f + 0.9f * t
            val bump = 0.012f * sin(5f * a + x * 23f) + 0.008f * sin(13f * a - x * 61f)
            return (0.152f + 0.07f * sin(PI.toFloat() * t)) * (1f + bump - 0.2f * chip(x, a))
        }
        fun put(i: Int, j: Int) {
            val t = i / n.toFloat()
            val x = -0.45f + 0.9f * t
            val a = (2 * PI * j / segs).toFloat()
            val r = radius(t, a)
            m.p(2.4f + x, 1.25f + r * cos(a), 7f + r * sin(a), -0.45f * cos(PI.toFloat() * t), cos(a), sin(a),
                0.012f + 0.985f * t, j / segs.toFloat(), 0xFFFFFF, 1f - 0.35f * chip(x, a))
        }
        for (i in 0 until n) for (j in 0 until segs) {
            put(i, j); put(i + 1, j); put(i + 1, j + 1); put(i, j); put(i + 1, j + 1); put(i, j + 1)
        }
        // دو سر: نگاشت تخت از همان بافتِ نوشته‌دار (بافت ۲ به ۱ است، پس u نصفِ v)
        for (side in floatArrayOf(-1f, 1f)) {
            val t = if (side < 0f) 0f else 1f
            fun cap(j: Int, center: Boolean) {
                val a = (2 * PI * j / segs).toFloat()
                val r = if (center) 0f else radius(t, a)
                m.p(2.4f + side * 0.45f, 1.25f + r * cos(a), 7f + r * sin(a), side, 0f, 0f,
                    0.5f - side * r * sin(a) * 0.55f, 0.5f - r * cos(a) * 1.1f, 0xFFFFFF)
            }
            for (j in 0 until segs) { cap(j, true); cap(j, false); cap(j + 1, false) }
        }
        return m.toArray()
    }

    /** لوح ترجمهٔ منشور: تابلوی ایستاده روی زمین، کنار ویترین استوانه و کمی رو به ورودی. */
    fun wallMesh(): FloatArray {
        val m = VrMeshBuilder()
        val cx = BOARD_X; val cz = BOARD_Z
        val k = 0.7071f
        // رو به (-x, +z)؛ راستِ بیننده (+x, +z)
        fun put(u: Float, v: Float) = m.p(cx + (u - 0.5f) * 1.5f * k, 2.15f - 1.5f * v, cz + (u - 0.5f) * 1.5f * k, -k, 0f, k, u, v, 0xFFFFFF)
        put(0f, 0f); put(0f, 1f); put(1f, 1f); put(0f, 0f); put(1f, 1f); put(1f, 0f)
        return m.toArray()
    }

    const val BOARD_X = 3.9f
    const val BOARD_Z = 6.0f

    /** ۰..۵ تصویرهای assets؛ ۶ لوح منشور؛ ۷ جلد اوستا؛ ۸ جلد دیوان حافظ؛ ۹ برچسب آلبوم. */
    fun loadArt(context: android.content.Context): List<android.graphics.Bitmap> =
        listOf("cyrus", "darius", "surena", "nader", "reza", "cylinder").map { n ->
            context.assets.open("vr_heroes/$n.jpg").use { android.graphics.BitmapFactory.decodeStream(it)!! }
        } + charterBitmap() + VrFeast.coverBitmap("اوستا", "Avesta", 0xFF1F4D34.toInt()) +
            VrFeast.coverBitmap("دیوان حافظ", "شب یلدا", 0xFF3B1F5C.toInt()) +
            VrFeast.coverBitmap("آلبوم عکس", "برای دیدن لمس کنید", 0xFF6B2A1A.toInt())

    /**
     * ترجمهٔ فارسیِ بخش‌های اصلیِ استوانه (سطرهای ۲۰ تا ۳۶) از متن اکدی، بر پایهٔ خوانش‌های انگلیسیِ پژوهشی.
     * [..] یعنی بخشی کوتاه شده است.
     */
    const val CHARTER_TEXT =
        "«من کوروش‌ام، شاه جهان، شاه بزرگ، شاه نیرومند، شاه بابل، شاه سومر و اکد، شاه چهار گوشهٔ جهان؛ " +
        "پسر کمبوجیه، شاه بزرگ، شاه شهر انشان؛ نوهٔ کوروش، شاه انشان؛ از تبار چیش‌پیش، شاه انشان. [..]\n" +
        "آنگاه که با آشتی به بابل درآمدم، در میان شادی و سرور بر تخت شاهی در کاخ فرمانروایی نشستم. [..]\n" +
        "سپاه بزرگم با آرامش در بابل گام برداشت. نگذاشتم کسی در سومر و اکد هراس بیافریند. " +
        "در پیِ آسایش شهر بابل و همهٔ نیایشگاه‌هایش برآمدم. مردم بابل را که بیگاریِ ناسزاوار بر آنان نهاده شده بود، " +
        "از خستگی رهاندم و بندشان را گشودم. [..]\n" +
        "خدایانِ شهرهای آن‌سوی دجله را، که نیایشگاه‌هایشان دیرزمانی ویران بود، به جای خود بازگرداندم " +
        "و برایشان جایگاه همیشگی ساختم. همهٔ مردمانشان را گرد آوردم و به خانه‌هایشان بازگرداندم.»"

    /** لوح کنار استوانه: ترجمهٔ سطرهای اصلی. */
    private fun charterBitmap(): android.graphics.Bitmap {
        val bmp = android.graphics.Bitmap.createBitmap(1024, 1024, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        c.drawColor(0xFFE6D3A8.toInt())
        val text = "استوانهٔ کوروش بزرگ\n(ترجمهٔ بخش‌های اصلی)\n\n" + CHARTER_TEXT
        val paint = android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF3A2410.toInt() }
        var size = 44f
        var layout: android.text.StaticLayout
        do {   // بزرگ‌ترین قلمی که همهٔ متن در لوح جا شود
            paint.textSize = size
            layout = android.text.StaticLayout.Builder.obtain(text, 0, text.length, paint, 960)
                .setAlignment(android.text.Layout.Alignment.ALIGN_CENTER).build()
            size -= 2f
        } while (layout.height > 984 && size > 20f)
        c.translate(32f, (1024 - layout.height) / 2f)
        layout.draw(c)
        return bmp
    }
}
