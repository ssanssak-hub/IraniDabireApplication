package com.example.persianfontkeyboard.dictionary.vr

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * منطق خالص حالت واقعی OpenXR (بدون وابستگی به اندروید و OpenGL؛ قابل آزمون).
 *
 * دستگاه مختصات OpenXR با صحنهٔ تالار یکی است: x راست، y بالا، −z جلو؛ یکا = متر.
 */

/** چیدمان آرایهٔ فریمی که لایهٔ بومی پر می‌کند (باید با vr_xr.cpp یکی باشد). */
object VrXrFrame {
    const val SIZE = 64
    const val EYE = 0
    const val EYE_STRIDE = 11      // px py pz qx qy qz qw  angleLeft angleRight angleUp angleDown
    const val HEAD = 22            // px py pz qx qy qz qw
    const val HEAD_VALID = 29
    const val HAND = 30
    const val HAND_STRIDE = 14

    // جابه‌جایی‌ها درون بلوک هر دست
    const val H_VALID = 0
    const val H_POS = 1            // px py pz
    const val H_QUAT = 4           // qx qy qz qw
    const val H_TRIGGER = 8
    const val H_SQUEEZE = 9
    const val H_STICK_X = 10
    const val H_STICK_Y = 11
    const val H_PRIMARY = 12       // A / X
    const val H_SECONDARY = 13     // B / Y

    const val LEFT = 0
    const val RIGHT = 1
}

object VrXrMath {

    /** ماتریس ۴×۴ ستون‌مبنا (OpenGL) از وضعیت (مکان + چهارگانهٔ واحد). */
    fun poseToMatrix(out: FloatArray, px: Float, py: Float, pz: Float, qx: Float, qy: Float, qz: Float, qw: Float) {
        val xx = qx * qx; val yy = qy * qy; val zz = qz * qz
        val xy = qx * qy; val xz = qx * qz; val yz = qy * qz
        val wx = qw * qx; val wy = qw * qy; val wz = qw * qz
        out[0] = 1f - 2f * (yy + zz); out[1] = 2f * (xy + wz); out[2] = 2f * (xz - wy); out[3] = 0f
        out[4] = 2f * (xy - wz); out[5] = 1f - 2f * (xx + zz); out[6] = 2f * (yz + wx); out[7] = 0f
        out[8] = 2f * (xz + wy); out[9] = 2f * (yz - wx); out[10] = 1f - 2f * (xx + yy); out[11] = 0f
        out[12] = px; out[13] = py; out[14] = pz; out[15] = 1f
    }

    /** جهت «جلو» (−z محلی) پس از چرخش با چهارگانه. */
    fun forward(qx: Float, qy: Float, qz: Float, qw: Float): FloatArray {
        val xx = qx * qx; val yy = qy * qy
        val xz = qx * qz; val yz = qy * qz
        val wx = qw * qx; val wy = qw * qy
        return floatArrayOf(-2f * (xz + wy), -2f * (yz - wx), -(1f - 2f * (xx + yy)))
    }

    /** زاویهٔ چرخش افقی (از −z به سمت +x مثبت) برای یک بردار جلو؛ هم‌قرارداد با VrHallLayout. */
    fun yawOf(fx: Float, fz: Float): Float = atan2(fx, -fz)

    /**
     * نقطهٔ (x, z) در فضای محلی هدست ← دنیای تالار، وقتی بدنهٔ مجازی در (px, pz) ایستاده و [yaw] چرخیده است.
     * چرخش مثبت = نگاه به راست؛ پس جلوی محلی (0, −1) می‌شود (sin yaw, −cos yaw).
     */
    fun localToWorld(x: Float, z: Float, yaw: Float, px: Float, pz: Float): FloatArray {
        val c = cos(yaw); val s = sin(yaw)
        return floatArrayOf(px + x * c - z * s, pz + x * s + z * c)
    }

    fun deadzone(v: Float, dz: Float = 0.15f): Float {
        val a = abs(v)
        if (a < dz) return 0f
        val k = (a - dz) / (1f - dz)
        return if (v < 0f) -k else k
    }

    /**
     * پیکرهٔ نامتقارن دید OpenXR → پارامترهای glFrustum. زوایا به رادیان (چپ و پایین منفی).
     * خروجی: [left, right, bottom, top] در صفحهٔ نزدیک [near].
     */
    fun frustum(angleLeft: Float, angleRight: Float, angleUp: Float, angleDown: Float, near: Float): FloatArray {
        val t = { a: Float -> kotlin.math.tan(a) * near }
        return floatArrayOf(t(angleLeft), t(angleRight), t(angleDown), t(angleUp))
    }
}

/**
 * چرخش پله‌ای (Snap turn) با استیک: هر بار که استیک از آستانه رد شود یک پله می‌چرخد
 * و تا برنگردد به نزدیک وسط، دوباره نمی‌چرخد. خروجی: −۱، ۰ یا +۱ (پله به چپ / هیچ / پله به راست).
 */
class VrSnapTurn(private val on: Float = 0.7f, private val off: Float = 0.35f) {
    private var armed = true

    fun update(x: Float): Int {
        if (!armed) {
            if (abs(x) < off) armed = true
            return 0
        }
        if (x > on) { armed = false; return 1 }
        if (x < -on) { armed = false; return -1 }
        return 0
    }

    fun reset() { armed = true }
}

/**
 * پرش راحت (Blink): صفحه تیره می‌شود، جابه‌جایی در اوج تاریکی انجام می‌شود و دوباره روشن می‌شود.
 * به‌جای حرکت نرم، این روش در واقعیت مجازی حالت تهوع را بسیار کم می‌کند.
 */
class VrBlink(
    private val outSec: Float = 0.12f,
    private val holdSec: Float = 0.05f,
    private val inSec: Float = 0.16f
) {
    private var t = -1f
    private var jumped = false

    val active: Boolean get() = t >= 0f

    /** شفافیت لایهٔ سیاه (۰ = هیچ، ۱ = کاملاً تیره). */
    val alpha: Float
        get() = when {
            t < 0f -> 0f
            t < outSec -> t / outSec
            t < outSec + holdSec -> 1f
            else -> 1f - min(1f, (t - outSec - holdSec) / inSec)
        }

    fun start() { t = 0f; jumped = false }

    /** زمان را جلو می‌برد؛ فقط یک بار، در اوج تاریکی، true می‌دهد (همان لحظه جابه‌جا شوید). */
    fun update(dt: Float): Boolean {
        if (t < 0f) return false
        t += dt
        var jump = false
        if (!jumped && t >= outSec) { jumped = true; jump = true }
        if (t >= outSec + holdSec + inSec) t = -1f
        return jump
    }

    fun cancel() { t = -1f; jumped = false }
}
