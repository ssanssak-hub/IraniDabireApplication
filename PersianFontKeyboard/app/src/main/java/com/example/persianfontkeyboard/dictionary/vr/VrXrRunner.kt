package com.example.persianfontkeyboard.dictionary.vr

import android.app.Activity
import android.opengl.EGL14
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.EGLConfig
import kotlin.math.min

/**
 * نخ رندر OpenXR: زمینهٔ EGL (OpenGL ES 3) می‌سازد، نشست OpenXR را از لایهٔ بومی می‌گیرد و حلقهٔ
 * «رویداد ← شروع فریم ← رسم هر چشم ← پایان فریم» را می‌چرخاند. صحنه را همان [VrHallRenderer] می‌کشد.
 *
 * چرخهٔ زندگی: در onResume بسازید و [start] بزنید؛ در onPause [stop]. هر بار از نو ساخته می‌شود.
 */
class VrXrRunner(
    private val activity: Activity,
    private val renderer: VrHallRenderer,
    private val callback: Callback
) {
    interface Callback {
        /** نشست ساخته شد و حلقه شروع می‌شود (روی نخ VrXr). */
        fun onXrReady()

        /** شروع OpenXR ممکن نشد؛ پیام فنی (روی نخ VrXr). */
        fun onXrFailed(message: String)

        /** کاربر از هدست بیرون رفت / سامانه نشست را بست (روی نخ VrXr). */
        fun onXrFinished()
    }

    @Volatile private var stopFlag = false
    private var thread: Thread? = null

    fun start() {
        val old = thread
        if (old != null && old.isAlive) {
            try { old.join(3000) } catch (_: InterruptedException) {}
            if (old.isAlive) { callback.onXrFailed("previous OpenXR thread is still running"); return }
        }
        stopFlag = false
        thread = Thread({ run() }, "VrXr").also { it.start() }
    }

    /** نخ را می‌بندد و منتظر پایانش می‌ماند (حداکثر چند ثانیه). */
    fun stop() {
        stopFlag = true
        val t = thread ?: return
        if (t !== Thread.currentThread()) {
            try { t.join(3000) } catch (_: InterruptedException) {}
        }
    }

    private fun run() {
        var dpy: EGLDisplay = EGL14.EGL_NO_DISPLAY
        var ctx: EGLContext = EGL14.EGL_NO_CONTEXT
        var surf: EGLSurface = EGL14.EGL_NO_SURFACE
        var nativeCreated = false
        var failure: String? = null
        var exitedByRuntime = false
        try {
            dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            val ver = IntArray(2)
            check(dpy != EGL14.EGL_NO_DISPLAY && EGL14.eglInitialize(dpy, ver, 0, ver, 1)) { "EGL init failed" }

            val attrs = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val num = IntArray(1)
            check(EGL14.eglChooseConfig(dpy, attrs, 0, configs, 0, 1, num, 0) && num[0] > 0) { "no OpenGL ES 3 EGL config" }
            val cfg = configs[0]!!

            ctx = EGL14.eglCreateContext(dpy, cfg, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
            check(ctx != EGL14.EGL_NO_CONTEXT) { "OpenGL ES 3 context failed" }
            // OpenXR روی تصاویر خودش رسم می‌کند؛ این سطح کوچک فقط برای فعال شدن زمینه لازم است
            surf = EGL14.eglCreatePbufferSurface(dpy, cfg, intArrayOf(EGL14.EGL_WIDTH, 16, EGL14.EGL_HEIGHT, 16, EGL14.EGL_NONE), 0)
            check(surf != EGL14.EGL_NO_SURFACE) { "EGL surface failed" }
            check(EGL14.eglMakeCurrent(dpy, surf, surf, ctx)) { "eglMakeCurrent failed" }

            check(VrXrNative.ensureLoaded()) { "native library: " + VrXrNative.loadFailure() }
            nativeCreated = true
            val err = VrXrNative.nativeCreate(activity, dpy.nativeHandle, cfg.nativeHandle, ctx.nativeHandle)
            check(err == null) { err.orEmpty() }

            val info = IntArray(5)
            VrXrNative.nativeInfo(info)
            renderer.initGl()
            renderer.xrConfigure(floorLevel = info[2] == 1, srgb = info[3] == 1)
            callback.onXrReady()

            exitedByRuntime = loop()
        } catch (t: Throwable) {
            failure = t.message ?: t.javaClass.simpleName
        } finally {
            renderer.xrEnd()
            if (nativeCreated) {
                try { VrXrNative.nativeDestroy() } catch (_: Throwable) {}
            }
            if (dpy != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                if (surf != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(dpy, surf)
                if (ctx != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(dpy, ctx)
            }
        }
        if (failure != null) callback.onXrFailed(failure)
        else if (exitedByRuntime && !stopFlag) callback.onXrFinished()
    }

    /** true = سامانه (کاربر) نشست را بست؛ false = خودِ ما ایستادیم. */
    private fun loop(): Boolean {
        val frame = FloatArray(VrXrFrame.SIZE)
        var last = System.nanoTime()
        while (!stopFlag) {
            val st = VrXrNative.nativePollEvents()
            if (st < 0) return true
            if (st == 0) {
                // نشست هنوز اجرا نمی‌شود (آماده نیست یا متوقف است)
                try { Thread.sleep(30) } catch (_: InterruptedException) {}
                last = System.nanoTime()
                continue
            }
            val r = VrXrNative.nativeBeginFrame(frame)
            if (r < 0) {
                try { Thread.sleep(8) } catch (_: InterruptedException) {}
                continue
            }
            var rendered = false
            if (r == 1) {
                val now = System.nanoTime()
                val dtNs = now - last
                last = now
                renderer.xrUpdate(min(0.1f, dtNs / 1_000_000_000f), min(100L, dtNs / 1_000_000L), frame)
                var ok = true
                for (eye in 0..1) {
                    if (!VrXrNative.nativeAcquireEye(eye)) { ok = false; break }
                    try {
                        renderer.xrDrawEye(eye, frame)
                    } finally {
                        VrXrNative.nativeReleaseEye(eye)
                    }
                }
                rendered = ok
            }
            VrXrNative.nativeEndFrame(rendered)
        }
        return false
    }
}
