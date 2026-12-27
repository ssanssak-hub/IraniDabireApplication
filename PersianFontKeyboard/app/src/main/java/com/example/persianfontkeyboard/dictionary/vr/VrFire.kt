package com.example.persianfontkeyboard.dictionary.vr

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** آتش سه‌بعدی: یک زبانهٔ اشکی‌شکل که چند بار با اندازه، پیچش و خمِ متغیر کشیده می‌شود. */
internal object VrFire {
    const val TONGUES = 11
    const val SIZE = 8

    /** زبانه با قاعده روی مبدأ، ارتفاع ۱ و شعاع ۱؛ از زردِ داغ در پایین تا سرخ در نوک. */
    fun tongue(): FloatArray {
        val m = VrMeshBuilder()
        val ys = floatArrayOf(0f, 0.08f, 0.2f, 0.36f, 0.55f, 0.75f, 1f)
        val rs = floatArrayOf(0.35f, 0.85f, 1f, 0.82f, 0.52f, 0.25f, 0f)
        val colors = intArrayOf(0xFFE9A0, 0xFFD050, 0xFFA424, 0xFF7410, 0xE8480A, 0xB02604, 0x400800)
        val seg = 10
        fun put(i: Int, s: Int) {
            val a = (2.0 * PI * s / seg).toFloat()
            val c = colors[i]
            m.v(rs[i] * cos(a), ys[i], rs[i] * sin(a), 0f, 1f, 0f, 0f, 0f,
                ((c shr 16) and 255) / 255f, ((c shr 8) and 255) / 255f, (c and 255) / 255f)
        }
        for (i in 0 until ys.size - 1) for (s in 0 until seg) {
            put(i, s); put(i + 1, s); put(i + 1, s + 1); put(i, s); put(i + 1, s + 1); put(i, s + 1)
        }
        return m.toArray()
    }

    /**
     * حالت زبانهٔ [i] در ثانیهٔ [t]: [out] = جابه‌جایی x و z، پهنا، ارتفاع، خمِ نوک در x و z، شفافیت، چرخش.
     * زبانهٔ صفر هستهٔ پهنِ میانی است.
     */
    fun pose(i: Int, t: Float, wind: Float, out: FloatArray) {
        val a = i * 2.39996f
        val ring = if (i == 0) 0f else if (i < 5) 0.07f else 0.13f
        val flick = 0.72f + 0.18f * sin(t * (7.3f + i * 0.9f) + i * 2.1f) + 0.1f * sin(t * (17f + i) + i)
        val life = abs(sin(t * (1.9f + (i % 4) * 0.45f) + i * 1.3f))
        out[0] = ring * cos(a) + 0.012f * sin(t * 6f + i)
        out[1] = ring * sin(a) + 0.012f * cos(t * 5f + i)
        out[2] = if (i == 0) 0.15f else if (i < 5) 0.09f else 0.055f
        out[3] = (if (i == 0) 0.5f else if (i < 5) 0.46f else 0.32f) * flick * (0.75f + 0.25f * life)
        out[4] = 0.07f * sin(t * 4.1f + i * 1.7f) + 0.14f * wind - out[0] * 0.5f
        out[5] = 0.06f * cos(t * 3.4f + i * 2.3f) - out[1] * 0.5f
        out[6] = 0.3f + 0.25f * flick * life
        out[7] = t * (1.5f + (i % 3)) + a
    }
}
