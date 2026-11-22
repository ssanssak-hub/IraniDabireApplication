package com.example.persianfontkeyboard.dictionary.vr

import android.app.Activity

/**
 * پل JNI به لایهٔ بومی OpenXR (app/src/main/cpp/vr_xr.cpp).
 * همهٔ توابع باید روی همان نخی صدا زده شوند که زمینهٔ EGL به آن وصل است (نخ VrXr).
 */
object VrXrNative {

    @Volatile private var loaded = false
    @Volatile private var loadError: String? = null

    /** کتابخانهٔ بومی را بار می‌کند؛ اگر روی این دستگاه ممکن نباشد false می‌دهد. */
    @Synchronized
    fun ensureLoaded(): Boolean {
        if (loaded) return true
        if (loadError != null) return false
        return try {
            System.loadLibrary("vrxr")
            loaded = true
            true
        } catch (t: Throwable) {
            loadError = t.message ?: t.javaClass.simpleName
            false
        }
    }

    fun loadFailure(): String = loadError.orEmpty()

    /** null = موفق؛ وگرنه متن خطا. زمینهٔ EGL باید همین حالا روی این نخ فعال باشد. */
    @JvmStatic external fun nativeCreate(activity: Activity, display: Long, config: Long, context: Long): String?

    /** [w, h, floorLevel(0/1), srgb(0/1), msaaSamples] */
    @JvmStatic external fun nativeInfo(out: IntArray)

    /** −۱ = پایان؛ ۰ = نشست در حال اجرا نیست؛ ۱ = در حال اجرا (بدون فوکوس)؛ ۲ = در حال اجرا و فوکوس‌دار */
    @JvmStatic external fun nativePollEvents(): Int

    /** −۱ = خطا (فریمی شروع نشد)؛ ۰ = رسم لازم نیست؛ ۱ = رسم کنید. [out] را با اندازهٔ [VrXrFrame.SIZE] بدهید. */
    @JvmStatic external fun nativeBeginFrame(out: FloatArray): Int

    @JvmStatic external fun nativeAcquireEye(eye: Int): Boolean
    @JvmStatic external fun nativeReleaseEye(eye: Int)
    @JvmStatic external fun nativeEndFrame(rendered: Boolean)

    /** لرزش دسته؛ [hand]: ۰ چپ، ۱ راست. */
    @JvmStatic external fun nativeHaptic(hand: Int, amplitude: Float, durationMs: Int)

    @JvmStatic external fun nativeRequestExit()
    @JvmStatic external fun nativeDestroy()
}
