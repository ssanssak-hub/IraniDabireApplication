package com.example.persianfontkeyboard.dictionary.vr

import android.graphics.Bitmap
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.opengl.Matrix
import android.os.SystemClock
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** ورودی‌های کاربر که از نخ رابط به نخ OpenGL می‌رسند. */
class VrInput {
    @Volatile var touchMoveX = 0f
    @Volatile var touchMoveY = 0f
    @Volatile var padMoveX = 0f
    @Volatile var padMoveY = 0f
    @Volatile var padTurnX = 0f
    @Volatile var padLookY = 0f
    @Volatile var keyForward = false
    @Volatile var keyBack = false
    @Volatile var keyLeft = false
    @Volatile var keyRight = false

    private var lookDYaw = 0f
    private var lookDPitch = 0f

    @Synchronized fun addLook(dYaw: Float, dPitch: Float) { lookDYaw += dYaw; lookDPitch += dPitch }

    @Synchronized fun takeLook(out: FloatArray) {
        out[0] = lookDYaw; out[1] = lookDPitch
        lookDYaw = 0f; lookDPitch = 0f
    }
}

/**
 * رندرکنندهٔ OpenGL ES 2.0 «تالار کتیبه‌ها».
 *
 *  • حالت عادی: یک دید ۳بعدی تمام‌صفحه (برای گوشی یا پنجرهٔ ۲بعدی هدست‌ها).
 *  • حالت عینک: دو دید کنار هم برای هر چشم با اعوجاج بشکه‌ای عدسی و ردیابی سر با حسگر چرخش.
 *  • انتخاب با نگاه (نشانگر + حلقهٔ پیشرفت) یا لمس؛ جابه‌جایی با پرش‌های راحت روی نقطه‌های کف یا راه‌رفتن آزاد.
 */
class VrHallRenderer(private val listener: Listener) : GLSurfaceView.Renderer {

    interface Listener {
        /** شمارهٔ لوح انتخاب‌شده؛ −۱ = انتخاب برداشته شد. روی نخ OpenGL صدا زده می‌شود. */
        fun onSlotSelected(slot: Int)
        fun onExitRequested()
        fun onGlError(message: String)
    }

    val input = VrInput()

    private companion object {
        const val STRIDE = VrMeshBuilder.STRIDE_FLOATS * 4
        const val WALK_SPEED = 1.7f
        const val EYE_Y = VrHallLayout.EYE_Y

        const val SCENE_VS = """
            uniform mat4 uVP;
            uniform mat4 uModel;
            attribute vec3 aPos;
            attribute vec3 aNormal;
            attribute vec2 aUV;
            attribute vec3 aColor;
            varying vec3 vWorld;
            varying vec3 vNormal;
            varying vec2 vUV;
            varying vec3 vColor;
            void main() {
                vec4 w = uModel * vec4(aPos, 1.0);
                vWorld = w.xyz;
                vNormal = (uModel * vec4(aNormal, 0.0)).xyz;
                vUV = aUV;
                vColor = aColor;
                gl_Position = uVP * w;
            }
        """

        const val SCENE_FS = """
            precision mediump float;
            uniform sampler2D uTex;
            uniform vec3 uLightPos[8];
            uniform vec3 uEye;
            uniform float uTime;
            uniform vec4 uTint;
            uniform float uEmissive;
            uniform float uUnlit;
            varying vec3 vWorld;
            varying vec3 vNormal;
            varying vec2 vUV;
            varying vec3 vColor;
            void main() {
                vec4 t = texture2D(uTex, vUV);
                vec4 base = vec4(t.rgb * vColor * uTint.rgb, t.a * uTint.a);
                if (uUnlit > 0.5) {
                    gl_FragColor = base;
                    return;
                }
                vec3 n = normalize(vNormal);
                vec3 lit = vec3(0.17, 0.14, 0.13);
                for (int i = 0; i < 8; i++) {
                    vec3 l = uLightPos[i] - vWorld;
                    float d = length(l);
                    l = l / max(d, 0.001);
                    float flick = 0.9 + 0.1 * sin(uTime * 8.0 + float(i) * 2.1) * sin(uTime * 3.3 + float(i));
                    float att = 1.0 / (1.0 + 0.10 * d + 0.035 * d * d);
                    lit += vec3(1.0, 0.64, 0.34) * (max(dot(n, l), 0.0) * 0.85 + 0.15) * att * flick * 1.7;
                }
                vec3 col = base.rgb * (lit + uEmissive);
                float dist = length(uEye - vWorld);
                float fog = clamp(dist / 34.0, 0.0, 1.0);
                col = mix(col, vec3(0.05, 0.035, 0.03), fog * fog * 0.8);
                gl_FragColor = vec4(min(col, vec3(1.4)), base.a);
            }
        """

        const val RETICLE_FS = """
            precision mediump float;
            uniform float uProgress;
            uniform vec4 uColor;
            varying vec2 vUV;
            void main() {
                vec2 p = vUV - vec2(0.5);
                float r = length(p) * 2.0;
                float dotA = 1.0 - smoothstep(0.07, 0.10, r);
                float ring = smoothstep(0.62, 0.66, r) * (1.0 - smoothstep(0.80, 0.84, r));
                float ang = atan(p.x, -p.y);
                if (ang < 0.0) ang += 6.2831853;
                float on = step(ang, uProgress * 6.2831853);
                vec3 col = mix(vec3(1.0), uColor.rgb, on);
                float ringA = ring * mix(0.5, 1.0, on);
                gl_FragColor = vec4(col, max(dotA, ringA) * uColor.a);
            }
        """

        const val DIST_VS = """
            attribute vec2 aPos;
            attribute vec2 aUV;
            varying vec2 vUV;
            void main() {
                vUV = aUV;
                gl_Position = vec4(aPos, 0.0, 1.0);
            }
        """

        const val DIST_FS = """
            precision mediump float;
            uniform sampler2D uTex;
            uniform float uK1;
            uniform float uK2;
            varying vec2 vUV;
            void main() {
                vec2 p = (vUV - 0.5) * 2.0;
                float r2 = dot(p, p);
                float f = 1.0 + uK1 * r2 + uK2 * r2 * r2;
                vec2 s = p * f * 0.5 + 0.5;
                if (s.x < 0.0 || s.x > 1.0 || s.y < 0.0 || s.y > 1.0) {
                    gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0);
                } else {
                    gl_FragColor = texture2D(uTex, s);
                }
            }
        """
    }

    // ───────────────────────── تنظیم‌هایی که از نخ رابط می‌آیند ─────────────────────────

    @Volatile private var vrMode = false
    @Volatile private var lens = 0.6f
    @Volatile private var ipd = 0.063f
    @Volatile private var dwellMs = 1400L
    @Volatile private var freeWalk = true
    @Volatile private var headTracking = false
    @Volatile private var recenterRequested = true
    @Volatile private var selectRequested = false

    fun setVrMode(on: Boolean) { vrMode = on; recenterRequested = true }
    fun setLensStrength(v: Float) { lens = v.coerceIn(0f, 1.2f) }
    fun setIpdMeters(v: Float) { ipd = v.coerceIn(0.05f, 0.075f) }
    fun setDwell(ms: Long) { dwellMs = ms; dwell = VrDwell(ms) }
    fun setFreeWalk(on: Boolean) { freeWalk = on }
    fun setHeadTrackingAvailable(on: Boolean) { headTracking = on }
    fun requestRecenter() { recenterRequested = true }
    fun requestSelect() { selectRequested = true }

    private val tapLock = Any()
    private var tapX = -1f
    private var tapY = -1f
    private var tapPending = false

    /** لمس سریع در حالت عادی (مختصات پیکسلی). */
    fun requestTap(x: Float, y: Float) = synchronized(tapLock) { tapX = x; tapY = y; tapPending = true }

    private val headLock = Any()
    private val headM = FloatArray(16)
    @Volatile private var headValid = false

    /** ماتریس چرخش سر (جهان→دستگاه، ستون‌مبنا) که از حسگر آمده و به دستگاه مختصات صحنه تبدیل شده. */
    fun setHeadRotation(m: FloatArray) {
        synchronized(headLock) { System.arraycopy(m, 0, headM, 0, 16) }
        headValid = true
    }

    // لوح‌ها و کارت
    private val lock = Any()
    private val panelBmp = arrayOfNulls<Bitmap>(VrHallLayout.SLOT_COUNT)
    private val panelDirty = BooleanArray(VrHallLayout.SLOT_COUNT)
    private val panelTex = IntArray(VrHallLayout.SLOT_COUNT)
    private var cardBmp: Bitmap? = null
    private var cardDirty = false
    @Volatile private var cardSlot = -1
    private var cardTex = 0

    fun setPanelBitmap(slot: Int, bmp: Bitmap?) {
        if (slot < 0 || slot >= VrHallLayout.SLOT_COUNT) return
        synchronized(lock) { panelBmp[slot] = bmp; panelDirty[slot] = true }
    }

    fun setCardBitmap(slot: Int, bmp: Bitmap?) {
        synchronized(lock) {
            cardBmp = bmp
            cardDirty = true
            cardSlot = if (bmp == null) -1 else slot
            if (bmp == null) selectedSlot = -1
        }
    }

    private fun present(slot: Int): Boolean = slot >= 0 && slot < VrHallLayout.SLOT_COUNT && panelBmp[slot] != null

    /** آزاد کردن تصویرها (پس از متوقف شدن نخ OpenGL صدا بزنید). */
    fun release() {
        synchronized(lock) {
            for (i in panelBmp.indices) { panelBmp[i]?.recycle(); panelBmp[i] = null }
            cardBmp?.recycle(); cardBmp = null
        }
    }

    // ───────────────────────── وضعیت نخ OpenGL ─────────────────────────

    private var width = 1
    private var height = 1

    private var posX = VrHallLayout.START_X
    private var posZ = VrHallLayout.START_Z
    private var bodyYaw = 0f
    private var pitch = 0f
    private var recenterYaw = 0f

    private var gliding = false
    private var glideT = 0f
    private var glideDur = 0.8f
    private var gx0 = 0f; private var gz0 = 0f; private var gx1 = 0f; private var gz1 = 0f
    private var gyaw0 = 0f; private var gyaw1 = 0f; private var glideYaw = false

    @Volatile private var selectedSlot = -1
    private var focusCode = -1
    private var dwell = VrDwell(1400L)
    private var lastNanos = 0L

    private val base = FloatArray(16)
    private val vsTmp = FloatArray(16)
    private val view = FloatArray(16)
    private val proj = FloatArray(16)
    private val vp = FloatArray(16)
    private val inv = FloatArray(16)
    private val model = FloatArray(16)
    private val lookTmp = FloatArray(2)
    private val lightArr = FloatArray(24)
    private val vec4 = FloatArray(4)
    private val vec4o = FloatArray(4)

    private var fwdX = 0f
    private var fwdY = 0f
    private var fwdZ = -1f

    // ───────────────────────── منابع OpenGL ─────────────────────────

    private class Batch(val vbo: Int, val count: Int)

    private var sceneProg = 0
    private var sVP = -1; private var sModel = -1; private var sTex = -1; private var sLights = -1
    private var sEye = -1; private var sTime = -1; private var sTint = -1; private var sEmissive = -1; private var sUnlit = -1
    private var sPos = -1; private var sNorm = -1; private var sUv = -1; private var sCol = -1

    private var retProg = 0
    private var rVP = -1; private var rModel = -1; private var rProgress = -1; private var rColor = -1
    private var rPos = -1; private var rUv = -1

    private var distProg = 0
    private var dTex = -1; private var dK1 = -1; private var dK2 = -1; private var dPos = -1; private var dUv = -1

    private var stoneBatch: Batch? = null
    private var woodBatch: Batch? = null
    private var plainBatch: Batch? = null
    private var quadVbo = 0
    private var distVbo = 0

    private var stoneTex = 0
    private var woodTex = 0
    private var whiteTex = 0
    private var glowTex = 0
    private var markerTex = 0

    private var fbo = 0
    private var fboTex = 0
    private var fboDepth = 0
    private var fboW = 0
    private var fboH = 0
    private var fboFailed = false

    // ───────────────────────── چرخهٔ GLSurfaceView ─────────────────────────

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        try {
            // زمینهٔ تازه: همهٔ شناسه‌های قبلی بی‌اعتبارند
            sceneProg = 0; retProg = 0; distProg = 0
            stoneBatch = null; woodBatch = null; plainBatch = null
            quadVbo = 0; distVbo = 0
            stoneTex = 0; woodTex = 0; whiteTex = 0; glowTex = 0; markerTex = 0
            fbo = 0; fboTex = 0; fboDepth = 0; fboW = 0; fboH = 0; fboFailed = false
            java.util.Arrays.fill(panelTex, 0)
            cardTex = 0
            synchronized(lock) {
                java.util.Arrays.fill(panelDirty, true)
                cardDirty = cardBmp != null
            }

            sceneProg = link(SCENE_VS, SCENE_FS)
            sVP = GLES20.glGetUniformLocation(sceneProg, "uVP")
            sModel = GLES20.glGetUniformLocation(sceneProg, "uModel")
            sTex = GLES20.glGetUniformLocation(sceneProg, "uTex")
            sLights = GLES20.glGetUniformLocation(sceneProg, "uLightPos")
            sEye = GLES20.glGetUniformLocation(sceneProg, "uEye")
            sTime = GLES20.glGetUniformLocation(sceneProg, "uTime")
            sTint = GLES20.glGetUniformLocation(sceneProg, "uTint")
            sEmissive = GLES20.glGetUniformLocation(sceneProg, "uEmissive")
            sUnlit = GLES20.glGetUniformLocation(sceneProg, "uUnlit")
            sPos = GLES20.glGetAttribLocation(sceneProg, "aPos")
            sNorm = GLES20.glGetAttribLocation(sceneProg, "aNormal")
            sUv = GLES20.glGetAttribLocation(sceneProg, "aUV")
            sCol = GLES20.glGetAttribLocation(sceneProg, "aColor")

            retProg = link(SCENE_VS, RETICLE_FS)
            rVP = GLES20.glGetUniformLocation(retProg, "uVP")
            rModel = GLES20.glGetUniformLocation(retProg, "uModel")
            rProgress = GLES20.glGetUniformLocation(retProg, "uProgress")
            rColor = GLES20.glGetUniformLocation(retProg, "uColor")
            rPos = GLES20.glGetAttribLocation(retProg, "aPos")
            rUv = GLES20.glGetAttribLocation(retProg, "aUV")

            distProg = link(DIST_VS, DIST_FS)
            dTex = GLES20.glGetUniformLocation(distProg, "uTex")
            dK1 = GLES20.glGetUniformLocation(distProg, "uK1")
            dK2 = GLES20.glGetUniformLocation(distProg, "uK2")
            dPos = GLES20.glGetAttribLocation(distProg, "aPos")
            dUv = GLES20.glGetAttribLocation(distProg, "aUV")

            val meshes = VrSceneBuilder.build()
            stoneBatch = upload(meshes.stone)
            woodBatch = upload(meshes.wood)
            plainBatch = upload(meshes.plain)

            // چهارضلعی یکه (−۰٫۵..۰٫۵) برای لوح‌ها، کارت، نشانگر، شعله و نقطه‌های کف
            quadVbo = uploadRaw(
                floatArrayOf(
                    -0.5f, -0.5f, 0f, 0f, 0f, 1f, 0f, 1f, 1f, 1f, 1f,
                    0.5f, -0.5f, 0f, 0f, 0f, 1f, 1f, 1f, 1f, 1f, 1f,
                    0.5f, 0.5f, 0f, 0f, 0f, 1f, 1f, 0f, 1f, 1f, 1f,
                    -0.5f, 0.5f, 0f, 0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f
                )
            )
            // چهارضلعی تمام‌صفحه برای پس‌پردازش اعوجاج
            distVbo = uploadRaw(
                floatArrayOf(
                    -1f, -1f, 0f, 0f,
                    1f, -1f, 1f, 0f,
                    -1f, 1f, 0f, 1f,
                    1f, 1f, 1f, 1f
                )
            )

            stoneTex = texture(VrSceneBuilder.stoneTexture(), mip = true, repeat = true, existing = 0)
            woodTex = texture(VrSceneBuilder.woodTexture(), mip = true, repeat = true, existing = 0)
            whiteTex = texture(VrSceneBuilder.whiteTexture(), mip = false, repeat = true, existing = 0)
            glowTex = texture(VrSceneBuilder.glowTexture(), mip = false, repeat = false, existing = 0)
            markerTex = texture(VrSceneBuilder.markerTexture(), mip = false, repeat = false, existing = 0)

            val ls = VrHallLayout.lights
            for (i in 0 until 8) {
                lightArr[i * 3] = ls[i][0]; lightArr[i * 3 + 1] = ls[i][1]; lightArr[i * 3 + 2] = ls[i][2]
            }
            lastNanos = 0L
        } catch (t: Throwable) {
            listener.onGlError(t.message ?: t.javaClass.simpleName)
        }
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        width = max(1, w); height = max(1, h)
    }

    @Volatile private var failed = false

    override fun onDrawFrame(gl: GL10?) {
        if (failed) return
        try {
            val now = System.nanoTime()
            val dtNs = if (lastNanos == 0L) 16_000_000L else now - lastNanos
            lastNanos = now
            val dt = min(0.1f, dtNs / 1_000_000_000f)
            val dtMs = min(100L, dtNs / 1_000_000L)

            uploadPending()
            step(dt, dtMs)
            val t = (SystemClock.uptimeMillis() % 1_000_000L) / 1000f

            if (!vrMode) drawFlat(t) else drawStereo(t)
        } catch (t: Throwable) {
            failed = true
            listener.onGlError(t.message ?: t.javaClass.simpleName)
        }
    }

    // ───────────────────────── بروزرسانی (حرکت، نگاه، انتخاب) ─────────────────────────

    private fun smooth(k: Float): Float { val x = k.coerceIn(0f, 1f); return x * x * (3f - 2f * x) }

    private fun lerpAngle(a: Float, b: Float, k: Float): Float {
        var d = (b - a) % (2f * PI.toFloat())
        if (d > PI) d -= 2f * PI.toFloat()
        if (d < -PI) d += 2f * PI.toFloat()
        return a + d * k
    }

    private fun headActive(): Boolean = vrMode && headTracking && headValid

    private fun computeBase() {
        if (headActive()) {
            synchronized(headLock) { System.arraycopy(headM, 0, vsTmp, 0, 16) }
            if (recenterRequested) {
                recenterRequested = false
                // جهت نگاه فعلی = −(ردیف سوم ماتریس نما)
                recenterYaw = atan2(-vsTmp[2], vsTmp[10])
            }
            val a = Math.toDegrees((bodyYaw - recenterYaw).toDouble()).toFloat()
            Matrix.rotateM(base, 0, vsTmp, 0, a, 0f, 1f, 0f)
        } else {
            recenterRequested = false
            Matrix.setIdentityM(base, 0)
            Matrix.rotateM(base, 0, Math.toDegrees((-pitch).toDouble()).toFloat(), 1f, 0f, 0f)
            Matrix.rotateM(base, 0, Math.toDegrees(bodyYaw.toDouble()).toFloat(), 0f, 1f, 0f)
        }
        fwdX = -base[2]; fwdY = -base[6]; fwdZ = -base[10]
    }

    private fun step(dt: Float, dtMs: Long) {
        // نگاه با لمس / دسته
        input.takeLook(lookTmp)
        bodyYaw += lookTmp[0] + input.padTurnX * 1.9f * dt
        if (!headActive()) {
            pitch = (pitch + lookTmp[1] + input.padLookY * 1.4f * dt).coerceIn(-1.2f, 1.2f)
        }
        computeBase()

        // حرکت
        if (gliding) {
            glideT += dt / glideDur
            val k = smooth(glideT)
            val p = VrHallLayout.resolve(gx0 + (gx1 - gx0) * k, gz0 + (gz1 - gz0) * k)
            posX = p[0]; posZ = p[1]
            if (glideYaw && !headActive()) bodyYaw = lerpAngle(gyaw0, gyaw1, k)
            if (glideT >= 1f) gliding = false
        } else if (freeWalk) {
            var fwd = input.padMoveY + input.touchMoveY + (if (input.keyForward) 1f else 0f) - (if (input.keyBack) 1f else 0f)
            var str = input.padMoveX + input.touchMoveX + (if (input.keyRight) 1f else 0f) - (if (input.keyLeft) 1f else 0f)
            val mag = sqrt(fwd * fwd + str * str)
            if (mag > 1f) { fwd /= mag; str /= mag }
            if (mag > 0.05f) {
                val yaw = atan2(fwdX, -fwdZ)
                val d = VrHallLayout.moveDelta(yaw, str, fwd, WALK_SPEED * dt)
                val p = VrHallLayout.resolve(posX + d[0], posZ + d[1])
                posX = p[0]; posZ = p[1]
            }
        }

        // نشانه‌گیری
        val centerPick = VrPicker.pick(posX, EYE_Y, posZ, fwdX, fwdY, fwdZ) { present(it) }
        val code = if (gliding) -1 else (centerPick?.code ?: -1)
        if (code != focusCode) focusCode = code

        var action: VrPick? = null
        if (vrMode) {
            val fired = dwell.update(code, dtMs)
            if (fired) action = centerPick
        } else {
            dwell.reset()
        }
        if (selectRequested) {
            selectRequested = false
            if (!gliding && centerPick != null) action = centerPick
        }
        var tx = 0f; var ty = 0f; var tapped = false
        synchronized(tapLock) {
            if (tapPending) { tapPending = false; tx = tapX; ty = tapY; tapped = true }
        }
        if (tapped && !vrMode && !gliding) {
            val ray = unproject(tx, ty)
            if (ray != null) {
                val pk = VrPicker.pick(ray[0], ray[1], ray[2], ray[3], ray[4], ray[5]) { present(it) }
                if (pk != null) action = pk
            }
        } else if (tapped && vrMode && !gliding && centerPick != null) {
            action = centerPick
        }
        if (action != null) perform(action)
    }

    private fun perform(p: VrPick) {
        if (p.kind == VrPick.KIND_WAYPOINT) {
            startGlide(p.id)
            return
        }
        when (p.id) {
            VrHallLayout.SLOT_EXIT -> listener.onExitRequested()
            VrHallLayout.SLOT_GRAND -> {}
            else -> {
                selectedSlot = if (selectedSlot == p.id) -1 else p.id
                listener.onSlotSelected(selectedSlot)
            }
        }
    }

    private fun startGlide(index: Int) {
        val w = VrHallLayout.waypoints.getOrNull(index) ?: return
        gx0 = posX; gz0 = posZ; gx1 = w.x; gz1 = w.z
        val dist = sqrt((gx1 - gx0) * (gx1 - gx0) + (gz1 - gz0) * (gz1 - gz0))
        glideDur = (dist / 6f).coerceIn(0.45f, 1.1f)
        glideT = 0f
        gliding = true
        glideYaw = true
        gyaw0 = bodyYaw
        gyaw1 = w.facingYaw
    }

    /** پرتوی یک نقطهٔ صفحه در دنیای صحنه: [ox,oy,oz,dx,dy,dz] یا null. */
    private fun unproject(px: Float, py: Float): FloatArray? {
        if (!Matrix.invertM(inv, 0, vp, 0)) return null
        val nx = 2f * px / width - 1f
        val ny = 1f - 2f * py / height
        vec4[0] = nx; vec4[1] = ny; vec4[2] = -1f; vec4[3] = 1f
        Matrix.multiplyMV(vec4o, 0, inv, 0, vec4, 0)
        if (abs(vec4o[3]) < 1e-6f) return null
        val ax = vec4o[0] / vec4o[3]; val ay = vec4o[1] / vec4o[3]; val az = vec4o[2] / vec4o[3]
        vec4[2] = 1f
        Matrix.multiplyMV(vec4o, 0, inv, 0, vec4, 0)
        if (abs(vec4o[3]) < 1e-6f) return null
        val bx = vec4o[0] / vec4o[3] - ax; val by = vec4o[1] / vec4o[3] - ay; val bz = vec4o[2] / vec4o[3] - az
        val len = sqrt(bx * bx + by * by + bz * bz)
        if (len < 1e-6f) return null
        return floatArrayOf(ax, ay, az, bx / len, by / len, bz / len)
    }

    // ───────────────────────── رسم ─────────────────────────

    private fun eyeView(offset: Float, out: FloatArray): FloatArray {
        // راستِ سر (افقی) = ردیف اول ماتریس چرخش
        val rx = base[0]; val ry = base[4]; val rz = base[8]
        val rl = max(1e-4f, sqrt(rx * rx + ry * ry + rz * rz))
        val ex = posX + rx / rl * offset
        val ey = EYE_Y + ry / rl * offset
        val ez = posZ + rz / rl * offset
        Matrix.translateM(out, 0, base, 0, -ex, -ey, -ez)
        return floatArrayOf(ex, ey, ez)
    }

    private fun drawFlat(t: Float) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        GLES20.glViewport(0, 0, width, height)
        GLES20.glClearColor(0.04f, 0.03f, 0.03f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val e = eyeView(0f, view)
        Matrix.perspectiveM(proj, 0, VrLens.fovFor(0f, false), width / height.toFloat(), 0.05f, 60f)
        drawWorld(t, e, 0f)
    }

    private fun drawStereo(t: Float) {
        val eyeW = max(1, width / 2)
        val eyeH = height
        val strength = lens
        val useFbo = strength > 0.02f && !fboFailed && ensureFbo(eyeW, eyeH)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        GLES20.glViewport(0, 0, width, height)
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        for (eye in 0..1) {
            val off = if (eye == 0) -ipd / 2f else ipd / 2f
            val e = eyeView(off, view)
            Matrix.perspectiveM(proj, 0, VrLens.fovFor(strength, true), eyeW / eyeH.toFloat(), 0.05f, 60f)
            if (useFbo) {
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo)
                GLES20.glViewport(0, 0, eyeW, eyeH)
                GLES20.glClearColor(0.04f, 0.03f, 0.03f, 1f)
                GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
            } else {
                GLES20.glViewport(eye * eyeW, 0, eyeW, eyeH)
                GLES20.glClear(GLES20.GL_DEPTH_BUFFER_BIT)
            }
            drawWorld(t, e, off)
            if (useFbo) {
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
                GLES20.glViewport(eye * eyeW, 0, eyeW, eyeH)
                drawDistortion(strength)
            }
        }
        GLES20.glViewport(0, 0, width, height)
    }

    private fun setModel(
        xx: Float, xy: Float, xz: Float, yx: Float, yy: Float, yz: Float,
        zx: Float, zy: Float, zz: Float, tx: Float, ty: Float, tz: Float
    ) {
        model[0] = xx; model[1] = xy; model[2] = xz; model[3] = 0f
        model[4] = yx; model[5] = yy; model[6] = yz; model[7] = 0f
        model[8] = zx; model[9] = zy; model[10] = zz; model[11] = 0f
        model[12] = tx; model[13] = ty; model[14] = tz; model[15] = 1f
        GLES20.glUniformMatrix4fv(sModel, 1, false, model, 0)
    }

    private fun setLook(r: Float, g: Float, b: Float, a: Float, emissive: Float, unlit: Boolean) {
        GLES20.glUniform4f(sTint, r, g, b, a)
        GLES20.glUniform1f(sEmissive, emissive)
        GLES20.glUniform1f(sUnlit, if (unlit) 1f else 0f)
    }

    private fun bindTexture(id: Int) {
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id)
    }

    private fun attrib(loc: Int, size: Int, offsetBytes: Int, stride: Int) {
        if (loc < 0) return
        GLES20.glEnableVertexAttribArray(loc)
        GLES20.glVertexAttribPointer(loc, size, GLES20.GL_FLOAT, false, stride, offsetBytes)
    }

    private fun bindSceneVbo(vbo: Int) {
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo)
        attrib(sPos, 3, 0, STRIDE)
        attrib(sNorm, 3, 12, STRIDE)
        attrib(sUv, 2, 24, STRIDE)
        attrib(sCol, 3, 32, STRIDE)
    }

    private fun drawBatch(b: Batch?, tex: Int) {
        if (b == null || b.count == 0) return
        bindTexture(tex)
        bindSceneVbo(b.vbo)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, b.count)
    }

    private fun drawUnitQuad() {
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_FAN, 0, 4)
    }

    private fun drawWorld(t: Float, e: FloatArray, eyeOffset: Float) {
        Matrix.multiplyMM(vp, 0, proj, 0, view, 0)

        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthFunc(GLES20.GL_LEQUAL)
        GLES20.glDisable(GLES20.GL_CULL_FACE)
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glDepthMask(true)

        GLES20.glUseProgram(sceneProg)
        GLES20.glUniformMatrix4fv(sVP, 1, false, vp, 0)
        GLES20.glUniform3f(sEye, e[0], e[1], e[2])
        GLES20.glUniform1f(sTime, t)
        GLES20.glUniform3fv(sLights, 8, lightArr, 0)
        GLES20.glUniform1i(sTex, 0)

        // هندسهٔ ایستا (مختصات جهانی؛ ماتریس مدل = یکه)
        setModel(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f)
        setLook(1f, 1f, 1f, 1f, 0f, false)
        drawBatch(stoneBatch, stoneTex)
        drawBatch(woodBatch, woodTex)
        drawBatch(plainBatch, whiteTex)

        // لوح‌ها
        bindSceneVbo(quadVbo)
        for (s in VrHallLayout.slots) {
            val tex = panelTex[s.index]
            if (tex == 0 || !present(s.index)) continue
            val focused = focusCode == s.index
            val selected = selectedSlot == s.index
            val em = if (focused) 0.95f else if (selected) 0.8f else 0.55f
            bindTexture(tex)
            setLook(1f, 1f, 1f, 1f, em, false)
            setModel(s.rx * s.w, 0f, s.rz * s.w, 0f, s.h, 0f, s.nx, 0f, s.nz, s.cx, s.cy, s.cz)
            drawUnitQuad()
        }

        // ───── شفاف‌ها (بدون نوشتن عمق) ─────
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glDepthMask(false)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        // هالهٔ طلایی دور لوحِ زیر نگاه یا لوحِ انتخاب‌شده
        bindTexture(whiteTex)
        for (s in VrHallLayout.slots) {
            if (!present(s.index) || s.index == VrHallLayout.SLOT_GRAND) continue
            val focused = focusCode == s.index
            val selected = selectedSlot == s.index
            if (!focused && !selected) continue
            val a = if (focused) 0.5f + 0.2f * sin(t * 6f) else 0.35f
            setLook(1f, 0.78f, 0.3f, a, 0f, true)
            val w = s.w + 0.34f; val h = s.h + 0.34f
            setModel(s.rx * w, 0f, s.rz * w, 0f, h, 0f, s.nx, 0f, s.nz, s.cx + s.nx * 0.01f, s.cy, s.cz + s.nz * 0.01f)
            drawUnitQuad()
        }

        // نقطه‌های روی کف برای پرش راحت
        bindTexture(markerTex)
        val wps = VrHallLayout.waypoints
        for (i in wps.indices) {
            val w = wps[i]
            val dx = w.x - posX; val dz = w.z - posZ
            if (dx * dx + dz * dz < 1f) continue
            val f = focusCode == 100 + i
            val pulse = 1f + 0.06f * sin(t * 4f + i)
            val size = (if (f) 1.35f else 1.1f) * pulse
            setLook(1f, 0.86f, 0.5f, if (f) 0.95f else 0.38f, 0f, true)
            setModel(size, 0f, 0f, 0f, 0f, -size, 0f, 1f, 0f, w.x, 0.03f, w.z)
            drawUnitQuad()
        }

        // کارت ترجمه زیر لوح انتخاب‌شده
        val cs = cardSlot
        if (cardTex != 0 && cs in 0 until VrHallLayout.TEXT_SLOTS && present(cs)) {
            val s = VrHallLayout.slots[cs]
            val tilt = 0.35f
            val cw = 2.4f; val ch = 1.2f
            val ux = -s.nx * sin(tilt); val uz = -s.nz * sin(tilt)
            val nxT = s.nx * cos(tilt); val nzT = s.nz * cos(tilt)
            bindTexture(cardTex)
            setLook(1f, 1f, 1f, 1f, 1f, true)
            setModel(
                s.rx * cw, 0f, s.rz * cw,
                ux * ch, cos(tilt) * ch, uz * ch,
                nxT, sin(tilt), nzT,
                s.cx + s.nx * 0.5f, 0.78f, s.cz + s.nz * 0.5f
            )
            drawUnitQuad()
        }

        // شعلهٔ مشعل‌ها (افزایشی)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE)
        bindTexture(glowTex)
        var rx = view[0]; var rz = view[8]
        val rl = max(1e-4f, sqrt(rx * rx + rz * rz))
        rx /= rl; rz /= rl
        for (i in VrHallLayout.lights.indices) {
            val l = VrHallLayout.lights[i]
            val fl = 0.26f + 0.05f * sin(t * 11f + i * 1.9f) + 0.03f * sin(t * 17f + i)
            setLook(1f, 1f, 1f, 0.95f, 0f, true)
            setModel(rx * fl, 0f, rz * fl, 0f, fl * 1.5f, 0f, 0f, 0f, 1f, l[0], l[1] + 0.1f, l[2])
            drawUnitQuad()
            val halo = 1.5f + 0.15f * sin(t * 5f + i)
            setLook(1f, 0.7f, 0.4f, 0.16f, 0f, true)
            setModel(rx * halo, 0f, rz * halo, 0f, halo, 0f, 0f, 0f, 1f, l[0], l[1] + 0.1f, l[2])
            drawUnitQuad()
        }

        // نشانگر نگاه (در فضای چشم، روی عمق ثابت ۲ متر)
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glUseProgram(retProg)
        GLES20.glUniformMatrix4fv(rVP, 1, false, proj, 0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, quadVbo)
        attrib(rPos, 3, 0, STRIDE)
        attrib(rUv, 2, 24, STRIDE)
        val s = if (vrMode) 0.2f else 0.1f
        model[0] = s; model[1] = 0f; model[2] = 0f; model[3] = 0f
        model[4] = 0f; model[5] = s; model[6] = 0f; model[7] = 0f
        model[8] = 0f; model[9] = 0f; model[10] = 1f; model[11] = 0f
        model[12] = -eyeOffset; model[13] = 0f; model[14] = -2f; model[15] = 1f
        GLES20.glUniformMatrix4fv(rModel, 1, false, model, 0)
        val over = focusCode >= 0
        GLES20.glUniform1f(rProgress, if (vrMode) dwell.progress else 0f)
        GLES20.glUniform4f(rColor, 1f, 0.8f, 0.25f, if (over) 0.95f else 0.55f)
        drawUnitQuad()

        GLES20.glDepthMask(true)
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
    }

    private fun drawDistortion(strength: Float) {
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glUseProgram(distProg)
        bindTexture(fboTex)
        GLES20.glUniform1i(dTex, 0)
        GLES20.glUniform1f(dK1, VrLens.k1(strength))
        GLES20.glUniform1f(dK2, VrLens.k2(strength))
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, distVbo)
        attrib(dPos, 2, 0, 16)
        attrib(dUv, 2, 8, 16)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
    }

    // ───────────────────────── ابزارهای OpenGL ─────────────────────────

    private fun compile(type: Int, src: String): Int {
        val s = GLES20.glCreateShader(type)
        GLES20.glShaderSource(s, src)
        GLES20.glCompileShader(s)
        val ok = IntArray(1)
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) {
            val log = GLES20.glGetShaderInfoLog(s)
            GLES20.glDeleteShader(s)
            throw IllegalStateException("shader: $log")
        }
        return s
    }

    private fun link(vs: String, fs: String): Int {
        val v = compile(GLES20.GL_VERTEX_SHADER, vs)
        val f = compile(GLES20.GL_FRAGMENT_SHADER, fs)
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, v)
        GLES20.glAttachShader(p, f)
        GLES20.glLinkProgram(p)
        val ok = IntArray(1)
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) {
            val log = GLES20.glGetProgramInfoLog(p)
            GLES20.glDeleteProgram(p)
            throw IllegalStateException("program: $log")
        }
        return p
    }

    private fun uploadRaw(data: FloatArray): Int {
        val buf = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        buf.put(data)
        buf.position(0)
        val ids = IntArray(1)
        GLES20.glGenBuffers(1, ids, 0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, ids[0])
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, data.size * 4, buf, GLES20.GL_STATIC_DRAW)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        return ids[0]
    }

    private fun upload(data: FloatArray): Batch = Batch(uploadRaw(data), data.size / VrMeshBuilder.STRIDE_FLOATS)

    private fun texture(bmp: Bitmap, mip: Boolean, repeat: Boolean, existing: Int): Int {
        var id = existing
        if (id == 0) {
            val ids = IntArray(1)
            GLES20.glGenTextures(1, ids, 0)
            id = ids[0]
        }
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, if (mip) GLES20.GL_LINEAR_MIPMAP_LINEAR else GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        val wrap = if (repeat) GLES20.GL_REPEAT else GLES20.GL_CLAMP_TO_EDGE
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, wrap)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, wrap)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
        if (mip) GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D)
        return id
    }

    /** تصویرهای تازهٔ لوح‌ها و کارت را (روی نخ OpenGL) به بافت تبدیل می‌کند. */
    private fun uploadPending() {
        synchronized(lock) {
            for (i in 0 until VrHallLayout.SLOT_COUNT) {
                if (!panelDirty[i]) continue
                panelDirty[i] = false
                val b = panelBmp[i]
                if (b != null && !b.isRecycled) panelTex[i] = texture(b, mip = true, repeat = false, existing = panelTex[i])
            }
            if (cardDirty) {
                cardDirty = false
                val b = cardBmp
                if (b != null && !b.isRecycled) cardTex = texture(b, mip = false, repeat = false, existing = cardTex) else cardTex = 0
            }
        }
    }

    private fun ensureFbo(w: Int, h: Int): Boolean {
        if (fbo != 0 && fboW == w && fboH == h) return true
        releaseFbo()
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        fboTex = ids[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, fboTex)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)

        GLES20.glGenRenderbuffers(1, ids, 0)
        fboDepth = ids[0]
        GLES20.glBindRenderbuffer(GLES20.GL_RENDERBUFFER, fboDepth)
        GLES20.glRenderbufferStorage(GLES20.GL_RENDERBUFFER, GLES20.GL_DEPTH_COMPONENT16, w, h)

        GLES20.glGenFramebuffers(1, ids, 0)
        fbo = ids[0]
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo)
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, fboTex, 0)
        GLES20.glFramebufferRenderbuffer(GLES20.GL_FRAMEBUFFER, GLES20.GL_DEPTH_ATTACHMENT, GLES20.GL_RENDERBUFFER, fboDepth)
        val status = GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        if (status != GLES20.GL_FRAMEBUFFER_COMPLETE) {
            releaseFbo()
            fboFailed = true   // دستگاه پشتیبانی نمی‌کند؛ بدون اعوجاج ادامه می‌دهیم
            return false
        }
        fboW = w; fboH = h
        return true
    }

    private fun releaseFbo() {
        if (fbo != 0) GLES20.glDeleteFramebuffers(1, intArrayOf(fbo), 0)
        if (fboTex != 0) GLES20.glDeleteTextures(1, intArrayOf(fboTex), 0)
        if (fboDepth != 0) GLES20.glDeleteRenderbuffers(1, intArrayOf(fboDepth), 0)
        fbo = 0; fboTex = 0; fboDepth = 0; fboW = 0; fboH = 0
    }
}
