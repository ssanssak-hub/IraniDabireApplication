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
import com.example.persianfontkeyboard.physical.MouseMath
import com.example.persianfontkeyboard.physical.VrKeyMap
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

    // ─── کیبورد و ماوس فیزیکی ───
    /** Q / E: چرخش پیوسته (−۱ چپ، +۱ راست) */
    @Volatile var keyTurn = 0f
    /** Shift: دویدن */
    @Volatile var keyRun = false
    /** جای نشانگر ماوس روی صفحه (پیکسل) برای برجسته‌سازی؛ منفی = ماوس روی صفحه نیست */
    @Volatile var hoverX = -1f
    @Volatile var hoverY = -1f
    /** در هدست OpenXR: ماوس نشانگر شناور را می‌چرخاند تا این زمان (uptimeMillis) */
    @Volatile var mouseAimUntil = 0L

    private var wheelWalk = 0f
    private var turnSteps = 0
    private var xrClick = 0
    private val aim = floatArrayOf(0f, 0f)

    /** چرخ ماوس: مقدار متر راه رفتن (مثبت = جلو) */
    @Synchronized fun addWheelWalk(m: Float) { wheelWalk += m }
    @Synchronized fun takeWheelWalk(): Float { val v = wheelWalk; wheelWalk = 0f; return v }

    /** چرخش پله‌ای با کیبورد (هر فشار یک پله؛ −۱ چپ، +۱ راست) */
    @Synchronized fun pushTurnStep(dir: Int) { turnSteps += dir }
    @Synchronized fun takeTurnSteps(): Int { val v = turnSteps; turnSteps = 0; return v }

    /** کلیک ماوس در هدست: ۱ = انتخاب، ۲ = بستن کارت */
    @Synchronized fun pushXrClick(kind: Int) { xrClick = kind }
    @Synchronized fun takeXrClick(): Int { val v = xrClick; xrClick = 0; return v }

    /** نشانهٔ ماوس در هدست نسبت به جهت سر: [چرخش افقی، چرخش عمودی] به رادیان */
    @Synchronized fun addAim(dYaw: Float, dPitch: Float) { MouseMath.addAim(aim, dYaw, dPitch) }
    @Synchronized fun readAim(out: FloatArray) { out[0] = aim[0]; out[1] = aim[1] }
    @Synchronized fun resetAim() { aim[0] = 0f; aim[1] = 0f }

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
        /** بلور تم لمس/نگاه شد و تم تالار عوض شد (روی نخ OpenGL). پیش‌فرض: هیچ. */
        fun onThemeChanged(theme: VrTheme) {}
        /** بلور آب‌وهوا لمس شد (روی نخ OpenGL). */
        fun onWeatherChanged(weather: VrWeather) {}
        /** بلور بازی (۲) یا راهنمای صوتی (۳) لمس شد (روی نخ OpenGL). */
        fun onOrbPressed(index: Int) {}
        /** آلبوم عکسِ روی قفسه انتخاب شد. */
        fun onAlbum() {}
        /** لمس ستون، لاماسو یا آتشدان: کارت راهنمای بی‌صدا. */
        fun onInfo(kind: Int) {}
        /** دکمهٔ روی کارت ترجمه لمس/نگاه شد: ۰ = بلندگو (تلفظ)، ۱ = دست‌خط (روی نخ OpenGL). */
        fun onCardButton(index: Int) {}
    }

    val input = VrInput()

    private companion object {
        const val STRIDE = VrMeshBuilder.STRIDE_FLOATS * 4
        /** رنگ بلورها: ۰ از تم می‌آید؛ آب‌وهوا آبی، بازی سبز، راهنمای صوتی بنفش. */
        val ORB_RGB = intArrayOf(0, 0x8FD3FF, 0x7CFFA0, 0xE0A8FF)
        const val EYE_Y = VrHallLayout.EYE_Y
        const val GL_FRAMEBUFFER_SRGB_EXT = 0x8DB9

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
            uniform float uOutGamma;
            uniform float uRuin;
            uniform float uNature;
            uniform vec4 uFire[4];
            uniform vec3 uDay;
            uniform vec3 uAmbient;
            uniform vec3 uLightCol;
            uniform float uLightGain;
            uniform vec3 uFogCol;
            uniform float uFogDist;
            varying vec3 vWorld;
            varying vec3 vNormal;
            varying vec2 vUV;
            varying vec3 vColor;
            vec3 enc(vec3 c) {
                if (uOutGamma > 1.01) return pow(max(c, vec3(0.0)), vec3(uOutGamma));
                return c;
            }
            float hash(vec3 p) { p = fract(p * 0.1031); p += dot(p, p.yzx + 33.33); return fract((p.x + p.y) * p.z); }
            float grain(vec3 p) {
                vec3 i = floor(p);
                vec3 f = fract(p);
                f = f * f * (3.0 - 2.0 * f);
                i = mod(i, 64.0);
                return mix(mix(mix(hash(i), hash(i + vec3(1.0, 0.0, 0.0)), f.x), mix(hash(i + vec3(0.0, 1.0, 0.0)), hash(i + vec3(1.0, 1.0, 0.0)), f.x), f.y),
                    mix(mix(hash(i + vec3(0.0, 0.0, 1.0)), hash(i + vec3(1.0, 0.0, 1.0)), f.x), mix(hash(i + vec3(0.0, 1.0, 1.0)), hash(i + vec3(1.0, 1.0, 1.0)), f.x), f.y), f.z);
            }
            void main() {
                vec4 t = texture2D(uTex, vUV);
                vec4 base = vec4(t.rgb * vColor * uTint.rgb, t.a * uTint.a);
                if (uUnlit > 0.5) {
                    gl_FragColor = vec4(enc(base.rgb), base.a);
                    return;
                }
                vec3 n = normalize(vNormal);
                vec3 lit = uAmbient;
                for (int i = 0; i < 8; i++) {
                    vec3 l = uLightPos[i] - vWorld;
                    float d = length(l);
                    l = l / max(d, 0.001);
                    float flick = 0.9 + 0.1 * sin(uTime * 8.0 + float(i) * 2.1) * sin(uTime * 3.3 + float(i));
                    float att = 1.0 / (1.0 + 0.10 * d + 0.035 * d * d);
                    lit += uLightCol * (max(dot(n, l), 0.0) * 0.85 + 0.15) * att * flick * uLightGain;
                }
                for (int i = 0; i < 4; i++) {
                    vec3 l = uFire[i].xyz - vWorld;
                    float d = length(l);
                    float f = 0.8 + 0.2 * sin(uTime * 11.0 + float(i) * 1.7) * sin(uTime * 6.3 + float(i));
                    float facing = max(dot(n, l / max(d, 0.001)), 0.0) * 0.8 + 0.2;
                    lit += vec3(1.0, 0.5, 0.16) * (uFire[i].w * f * facing / (1.0 + 0.3 * d * d));
                }
                // طبیعی‌تر: لکه و دانهٔ سنگ، سایهٔ پای دیوار و نور سرد از بالا / بازتاب گرمِ کف
                float ground = 1.0;
                if (uNature > 0.5 && uEmissive < 0.2) {
                    float g = grain(vWorld * 1.7) * 0.65 + grain(vWorld * 7.0) * 0.35;
                    base.rgb *= 0.86 + 0.28 * g;
                    float wall = 1.0 - smoothstep(0.0, 0.9, vWorld.y);
                    ground = 1.0 - 0.28 * wall * (1.0 - abs(n.y));
                    lit *= mix(vec3(1.06, 0.98, 0.90), vec3(0.95, 0.99, 1.07), n.y * 0.5 + 0.5);
                }
                vec3 col = base.rgb * (lit + uEmissive) * ground;
                float dist = length(uEye - vWorld);
                float fog = clamp(dist / uFogDist, 0.0, 1.0);
                col = mix(col, uFogCol, fog * fog * 0.8);
                col *= uDay;
                if (uRuin > 0.001) {
                    col = mix(col, vec3(dot(col, vec3(0.3, 0.6, 0.1))) * vec3(1.1, 0.98, 0.8), uRuin * 0.35);
                }
                gl_FragColor = vec4(enc(min(col, vec3(1.4))), base.a);
            }
        """

        const val RETICLE_FS = """
            precision mediump float;
            uniform float uProgress;
            uniform float uStyle;
            uniform vec4 uColor;
            varying vec2 vUV;
            void main() {
                vec2 p = vUV - vec2(0.5);
                float r = length(p) * 2.0;
                if (uStyle > 0.5) {
                    // نشانگر ماوس: ۱ نقطه، ۲ حلقه، ۳ ضربدر، ۴ پیکان (نوک در مرکز)
                    float a = 0.0;
                    if (uStyle < 1.5) {
                        a = 1.0 - smoothstep(0.30, 0.38, r);
                    } else if (uStyle < 2.5) {
                        float rg = smoothstep(0.55, 0.60, r) * (1.0 - smoothstep(0.80, 0.86, r));
                        float dt = 1.0 - smoothstep(0.08, 0.12, r);
                        a = max(rg, dt);
                    } else if (uStyle < 3.5) {
                        vec2 q = abs(p) * 2.0;
                        float h = (1.0 - smoothstep(0.06, 0.09, q.y)) * (1.0 - smoothstep(0.85, 0.90, q.x)) * step(0.16, q.x);
                        float v = (1.0 - smoothstep(0.06, 0.09, q.x)) * (1.0 - smoothstep(0.85, 0.90, q.y)) * step(0.16, q.y);
                        a = max(h, v);
                    } else {
                        a = step(0.0, p.y) * step(p.y, 0.48) * step(0.0, p.x) * step(p.x, p.y * 0.68);
                    }
                    gl_FragColor = vec4(uColor.rgb, a * uColor.a);
                } else {
                    float dotA = 1.0 - smoothstep(0.07, 0.10, r);
                    float ring = smoothstep(0.62, 0.66, r) * (1.0 - smoothstep(0.80, 0.84, r));
                    float ang = atan(p.x, -p.y);
                    if (ang < 0.0) ang += 6.2831853;
                    float on = step(ang, uProgress * 6.2831853);
                    vec3 col = mix(vec3(1.0), uColor.rgb, on);
                    float ringA = ring * mix(0.5, 1.0, on);
                    gl_FragColor = vec4(col, max(dotA, ringA) * uColor.a);
                }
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

    @Volatile private var theme: VrTheme = VrTheme.CLASSIC
    @Volatile private var gazeFloor = true
    @Volatile private var autoWalkEnabled = true
    @Volatile private var walkSpeed = 1.7f
    /** راه رفتن خودکار (حالت عینک): جلو، به سمتی که نگاه می‌کنید. */
    @Volatile private var autoWalk = false

    /** تم تالار؛ پیش از ساخت زمینهٔ OpenGL صدا بزنید، یا بعدش (در فریم بعد بازسازی می‌شود). */
    fun setTheme(t: VrTheme) { theme = t }
    fun currentTheme(): VrTheme = theme
    fun setGazeFloorMove(on: Boolean) { gazeFloor = on }
    fun setAutoWalkEnabled(on: Boolean) { autoWalkEnabled = on; if (!on) autoWalk = false }
    fun setWalkSpeed(metersPerSecond: Float) { walkSpeed = metersPerSecond.coerceIn(0.8f, 4f) }

    @Volatile private var weather = VrWeather.CLEAR
    @Volatile private var envAuto = true
    @Volatile private var timeFixed = 0.7f
    @Volatile private var startPhase = 0.7f
    @Volatile private var minimapOn = true
    @Volatile private var visitedMask = 0
    @Volatile private var hintSlot = -1
    private val env = VrEnvState()
    private val envStart = SystemClock.uptimeMillis()
    private val wBuf = FloatArray(VrParticles.MAX * VrParticles.FLOATS)

    fun setWeather(w: VrWeather) { weather = w }
    fun currentWeather(): VrWeather = weather

    // ───────── صدا، نقشه و حالت‌های نمایش ─────────

    @Volatile private var audio: VrAudio? = null
    private val stepTracker = VrStepTracker()
    private var stepX = 0f
    private var stepZ = 0f
    private var stepInit = false
    /** سرعت صاف‌شدهٔ بیننده (م/ث) و اینکه می‌دود یا قدم می‌زند؛ از روی جابه‌جایی واقعی. */
    private var stepSpeed = 0f
    private var stepRunning = false
    private var prevFlash = 0f
    private var lastThunderT = -100f
    private var builtStands = true

    @Volatile private var headBob = true
    private var bobAge = 10f
    @Volatile private var pendingGlide = -1
    private var bannerBatch: Batch? = null
    private var chandBatch: Batch? = null
    private val chM = FloatArray(16)
    private val chIn = FloatArray(4)
    private val chOut = FloatArray(4)

    /** لرزش ملایم سر با هر قدم (فقط نمایش عادی؛ در عینک و OpenXR خاموش است). */
    fun setHeadBob(on: Boolean) { headBob = on }

    /** رفتن به یک نقطهٔ تالار (برای تور راهنما)؛ روی نخ OpenGL اجرا می‌شود. */
    fun requestGlideTo(waypoint: Int) { pendingGlide = waypoint }

    /** هنوز در حال جابه‌جایی (سرخوردن/پرش) به نقطهٔ درخواستی هستیم؟ */
    fun isMoving(): Boolean = gliding || blink.active || pendingTeleport >= 0 || pendingGlide >= 0

    /** موتور صدا (قدم‌ها، محیط، رعد)؛ می‌تواند null باشد. */
    fun setAudio(a: VrAudio?) { audio = a }

    /** بلورهای تعاملی (و پایه‌هایشان) فقط در حالت عینک و OpenXR در تالارند؛ نمایش عادی پنل ⚙ دارد. */
    private fun orbsActive(): Boolean = vrMode || xrActive

    private fun resolvePos(x: Float, z: Float): FloatArray {
        val p = VrHallLayout.resolve(x, z, orbsActive())
        val persepolis = theme == VrTheme.PERSEPOLIS
        // در ویرانه تندیسی نیست، پس مانع نامرئی هم نباشد
        val people = if (builtRuined) mutableListOf<FloatArray>() else VrCharacters.STATUES.toMutableList()
        if (guideOn) people.add(floatArrayOf(guideX, guideZ))
        if (System.currentTimeMillis() - peerSeen < 3000) people.add(floatArrayOf(peerX, peerZ))
        if (persepolis) {
            people.addAll(VrCharacters.ALTARS)
            if (!builtRuined) people.addAll(VrCharacters.SOLIDS)
            for (i in 0 until crowd) people.add(VrCharacters.walker(i, walkSec[i]))
        }
        val q = VrCharacters.pushOutOfPeople(p[0], p[1], people)
        val f = if (season != 0) VrCharacters.pushOutOfFeast(q[0], q[1]) else q
        return if (persepolis) VrCharacters.pushOutOfCase(f[0], f[1]) else f
    }
    @Volatile var hero = 0
    @Volatile var speaker = -1
    @Volatile var festival = false
    @Volatile var crowd = 2
    /** صدای در حال پخش؛ لب‌ها و دست‌ها فقط همراه آن می‌جنبند. */
    @Volatile internal var lips: VrLipSync? = null
    private var fire: Batch? = null
    /** گرافیک سبک برای گوشی‌های ضعیف: بدون نور آتش و جرقه و با زبانه‌های کمتر. */
    @Volatile var lowGraphics = false
    /** ساعتِ جدای هر رهگذر: کنار بازیکن می‌ایستد، رو می‌کند و سر فرود می‌آورد. */
    private val walkSec = FloatArray(8) { (SystemClock.uptimeMillis() % 600000L) / 1000f }
    private val bow = FloatArray(8)
    private var walkAt = 0L
    private val headTurn = FloatArray(10)
    private val heroBatch = arrayOfNulls<Batch>(72)
    /** ۰ تا ۴ چهره‌ها، ۵ استوانه، ۶ متن دیوار. */
    @Volatile var art: List<Bitmap> = emptyList()
    private val artTex = IntArray(10)
    @Volatile var running = false
    @Volatile var found = 0
    @Volatile var crown = false
    @Volatile var guideOn = false
    @Volatile var guideX = 0f
    @Volatile var guideZ = 0f
    @Volatile var guideYaw = 0f
    @Volatile var season = 0
    @Volatile var ruin = 0f
    private var builtRuin = 0f
    private val builtRuined get() = builtRuin > 0f
    /** آیا شخصیت‌ها در تالار هستند؟ فقط در ویرانهٔ امروزِ تخت جمشید نیستند. */
    fun heroesPresent() = wantRuin(currentTheme()) == 0f
    /** ۰ = آن روز، ۱ = امروز؛ پله‌های ده‌درصدی تا صحنه فقط هنگام تغییرِ واقعی دوباره ساخته شود. */
    private fun wantRuin(t: VrTheme) = if (t == VrTheme.PERSEPOLIS) Math.round(ruin.coerceIn(0f, 1f) * 10) / 10f else 0f
    @Volatile var liveClock = false
    @Volatile var chest = false
    @Volatile var peerX = 0f
    @Volatile var peerZ = 0f
    @Volatile var peerYaw = 0f
    @Volatile var peerHero = 0
    @Volatile var peerSeen = 0L
    val playerFacing get() = Math.toDegrees(-bodyYaw.toDouble()).toFloat()
    private var sNature = -1
    private var sRuin = -1; private var sDay = -1
    val playerX get() = posX
    val playerZ get() = posZ
    private val handGrip = BooleanArray(2)
    private var gait = 0f; private var gaitAmp = 0f; private var lastX = 0f; private var lastZ = 0f; private var lastMs = 0L

    /** برای نقشهٔ روی صفحه: [x، z، جهت x، جهت z] بیننده را در [out] می‌ریزد. */
    fun playerState(out: FloatArray) {
        out[0] = hudX; out[1] = hudZ; out[2] = hudFx; out[3] = hudFz
    }

    /** بیت i = لوح i دیده شده. */
    fun visitedBits(): Int = visitedMask

    /** بیت i = لوح i در تالار هست. */
    fun presentBits(): Int {
        var m = 0
        for (i in 0 until VrHallLayout.TEXT_SLOTS) if (present(i)) m = m or (1 shl i)
        return m
    }

    fun hintSlotNow(): Int = hintSlot
    fun selectedSlotNow(): Int = selectedSlot
    /** [hour] = ساعت شروع (یا ساعت ثابت اگر [auto] خاموش باشد)، ۰ تا ۲۳. */
    fun setEnv(auto: Boolean, hour: Int) {
        envAuto = auto
        val ph = (hour.coerceIn(0, 23)) / 24f
        timeFixed = ph; startPhase = ph
    }
    fun setMinimap(on: Boolean) { minimapOn = on }
    /** لوح‌های دیده‌شده (بیت i = لوح i) برای رنگ‌آمیزی نقشه. */
    fun setVisited(mask: Int) { visitedMask = mask }
    /** لوحی که با هالهٔ چشمک‌زن نشان داده می‌شود (راهنمای بازی)؛ −۱ = هیچ. */
    fun setHintSlot(slot: Int) { hintSlot = slot }

    private val labelBmp = arrayOfNulls<Bitmap>(VrHallLayout.ORB_COUNT)
    private val labelDirty = BooleanArray(VrHallLayout.ORB_COUNT)
    private val labelTex = IntArray(VrHallLayout.ORB_COUNT)
    private var hudBmp: Bitmap? = null
    private var hudDirty = false
    private var hudTex = 0
    @Volatile private var hudUntil = 0L

    /** برچسب شناور بالای بلور شمارهٔ [i] (تصویر ۵۱۲×۱۲۸ با زمینهٔ شفاف). */
    fun setOrbLabel(i: Int, bmp: Bitmap?) {
        if (i < 0 || i >= VrHallLayout.ORB_COUNT) return
        synchronized(lock) { labelBmp[i] = bmp; labelDirty[i] = true }
    }

    /** تابلوی شناور جلوی بیننده؛ [durationMs] = ۰ یعنی تا پاک شدن بماند؛ [bmp] = null یعنی پنهان. */
    fun setHud(bmp: Bitmap?, durationMs: Long) {
        synchronized(lock) {
            if (bmp == null) { hudUntil = 0L; return }
            hudBmp = bmp
            hudDirty = true
            hudUntil = if (durationMs > 0L) SystemClock.uptimeMillis() + durationMs else Long.MAX_VALUE
        }
    }

    private var hudX = 0f
    private var hudY = EYE_Y
    private var hudZ = 0f
    private var hudFx = 0f
    private var hudFz = -1f
    private var hudAnchorValid = false

    private fun setAnchor(px: Float, py: Float, pz: Float, fx: Float, fz: Float) {
        hudX = px; hudY = py; hudZ = pz
        val m = sqrt(fx * fx + fz * fz)
        if (m > 0.2f) { hudFx = fx / m; hudFz = fz / m }
        hudAnchorValid = true
    }

    private fun dayPhase(): Float {
        if (festival) return 0f
        if (!envAuto) return timeFixed
        val el = (SystemClock.uptimeMillis() - envStart) / 1000f
        val p = startPhase + el / VrEnvMath.DAY_SECONDS
        return p - kotlin.math.floor(p)
    }

    private fun updateEnv(t: Float) {
        val th = builtTheme ?: theme
        VrEnvMath.compute(th, weather, dayPhase(), t, env)
        val a = audio
        if (a != null) {
            a.setEnvironment(weather, if (th.ceiling == VrCeiling.SKY) 1f else 0.45f, env.night)
            // رعد دقیقاً در لحظهٔ شروع برق (هم‌زمانی تصویر و صدا). «رعد و برق»: قدرت برق فاصله و بلندی رعد را تعیین می‌کند
            // و فلاش‌های بعدیِ همان برق رعد تازه نمی‌سازند.
            if (env.flash > 0.6f && prevFlash <= 0.6f) {
                val nowS = t
                when (weather) {
                    VrWeather.STORM -> a.thunder()
                    VrWeather.THUNDER -> if (nowS - lastThunderT > 1.3f || nowS < lastThunderT) {
                        lastThunderT = nowS
                        a.thunder(env.strikeStrength.coerceAtLeast(0.35f))
                    }
                    else -> {}
                }
            }
        }
        prevFlash = env.flash
    }

    /** قدم‌ها را از روی جابه‌جایی واقعی بیننده می‌شمارد و برای هر قدم صدای متناسب با کف و آب‌وهوا را می‌دهد. */
    private fun trackSteps(x: Float, z: Float, dt: Float, stride: Float) {
        audio?.fires = if (builtRuined) emptyList() else fireSpots()
        audio?.setListener(x, z, hudFx, hudFz)
        if (!stepInit) { stepInit = true; stepX = x; stepZ = z; audio?.setMoving(false); return }
        val dx = x - stepX; val dz = z - stepZ
        stepX = x; stepZ = z
        val d = sqrt(dx * dx + dz * dz)
        if (d > VrStepMath.MAX_JUMP) { stepTracker.reset(); stepSpeed = 0f; stepRunning = false; audio?.setMoving(false); audio?.setRunning(false); return }
        // نفس‌نفس فقط وقتی واقعاً راه می‌رویم؛ ایستاده = نفس آرام
        val inst = if (dt > 0f) d / dt else 0f
        val walking = inst >= VrStepMath.MIN_SPEED
        audio?.setMoving(walking)
        if (!walking) { stepSpeed = 0f; stepRunning = false; audio?.setRunning(false); return }
        // سرعت کم = قدم زدن؛ سرعت متوسط و تند = دویدن
        stepSpeed = if (stepSpeed <= 0f) inst else stepSpeed + (inst - stepSpeed) * (1f - Math.exp((-dt / 0.2f).toDouble()).toFloat())
        stepRunning = VrStepMath.isRunning(stepSpeed, stepRunning)
        audio?.setRunning(stepRunning)
        if (stepTracker.advance(d, VrStepMath.stride(stride, stepSpeed, stepRunning)) > 0) {
            bobAge = 0f
            audio?.step(VrStepMath.onCarpet(x, z), stepRunning)
        }
    }

    private fun orbRgb(i: Int, th: VrTheme): Int = if (i == 0) th.orb else ORB_RGB[i]

    fun setVrMode(on: Boolean) { vrMode = on; recenterRequested = true; if (!on) autoWalk = false }
    fun setLensStrength(v: Float) { lens = v.coerceIn(0f, 1.2f) }
    fun setIpdMeters(v: Float) { ipd = v.coerceIn(0.05f, 0.075f) }
    fun setDwell(ms: Long) { dwellMs = ms; dwell = VrDwell(ms) }
    fun setFreeWalk(on: Boolean) { freeWalk = on }
    fun setHeadTrackingAvailable(on: Boolean) { headTracking = on }
    fun requestRecenter() { recenterRequested = true }
    fun requestSelect() { selectRequested = true }

    // ─── کیبورد و ماوس فیزیکی ───
    @Volatile private var closeCardRequested = false
    @Volatile private var slotRequested = -1
    @Volatile private var mouseCaptured = false
    @Volatile private var cursorStyle = 2f
    @Volatile private var cursorScale = 1f
    private val cursorRgb = floatArrayOf(1f, 0.8f, 0.25f)

    /** آخرین نتیجهٔ نشانه‌گیری با ماوس (برای تغییر شکل نشانگر روی هدف قابل‌لمس) */
    @Volatile var mouseHoverHit = false
        private set

    /** کارت ترجمهٔ باز را ببند (در صورت باز بودن). */
    fun requestCloseCard() { closeCardRequested = true }

    /** لوح شمارهٔ [slot] را باز یا بسته کن (کلیدهای ۱ تا ۹ و ۰). */
    fun requestSlot(slot: Int) { slotRequested = slot }

    /** آیا کارت ترجمه باز است؟ */
    fun isCardOpen(): Boolean = selectedSlot >= 0

    /** ماوس قفل‌شده (نگاه با ماوس): نشانگر وسط صفحه کشیده می‌شود. */
    fun setMouseCaptured(on: Boolean) { mouseCaptured = on }

    /** شکل، اندازه و رنگ نشانگر ماوس. [style] : ۰ نقطه، ۱ حلقه، ۲ ضربدر، ۳ پیکان؛ [size] : ۱ تا ۱۰. */
    fun setMouseCursor(style: Int, size: Int, rgb: FloatArray) {
        cursorStyle = (style.coerceIn(0, 3) + 1).toFloat()
        cursorScale = 0.4f + size.coerceIn(1, 10) * 0.12f
        cursorRgb[0] = rgb[0]; cursorRgb[1] = rgb[1]; cursorRgb[2] = rgb[2]
    }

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

    // نشان‌های فروهر (حرف فونت): ۰ = بالای لوح بزرگ، ۱ = بالای در خروج؛ فقط در تم تخت جمشید
    private val sigilBmp = arrayOfNulls<Bitmap>(2)
    private val sigilDirty = BooleanArray(2)
    private val sigilTex = IntArray(2)

    fun setSigil(which: Int, bmp: Bitmap?) {
        if (which !in 0..1) return
        synchronized(lock) { sigilBmp[which] = bmp; sigilDirty[which] = true }
    }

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

    /**
     * نزدیک‌ترین هدف روی پرتو: لوح‌ها، نقطه‌های کف، بلورها و (وقتی کارت ترجمه باز است) دو دکمهٔ روی کارت
     * (بلندگو و دست‌خط). دکمه‌ها جلوی دیوارند و اگر از لوح نزدیک‌تر باشند برنده می‌شوند.
     */
    private fun pickAll(ox: Float, oy: Float, oz: Float, dx: Float, dy: Float, dz: Float): VrPick? {
        var base = VrPicker.pickWithOrb(ox, oy, oz, dx, dy, dz, orbsActive()) { present(it) }
        if (!builtRuined) {
            val at = VrCharacters.hitAlbum(ox, oy, oz, dx, dy, dz)
            val b = base
            if (at > 0f && (b == null || at <= b.t || b.kind == VrPick.KIND_WAYPOINT)) base = VrPick(VrPick.KIND_ALBUM, 0, at)
        }
        if (builtTheme == VrTheme.PERSEPOLIS && !builtRuined && !vrMode && !xrActive) {
            val info = VrInfo.hit(ox, oy, oz, dx, dy, dz)
            val b = base
            if (info != null && (b == null || info.second < b.t)) base = VrPick(VrPick.KIND_INFO, info.first, info.second)
        }
        if (builtTheme == VrTheme.PERSEPOLIS && builtRuined && !vrMode && !xrActive) {
            val empty = VrInfo.hit(ox, oy, oz, dx, dy, dz, VrInfo.emptySpots)
            val b = base
            if (empty != null && (b == null || empty.second < b.t))
                base = VrPick(VrPick.KIND_INFO, VrInfo.spots.size + empty.first, empty.second)
        }
        val cs = cardSlot
        if (cardTex == 0 || cs !in 0 until VrHallLayout.TEXT_SLOTS || !present(cs)) return base
        val b = VrCard.hitButton(VrHallLayout.slots[cs], ox, oy, oz, dx, dy, dz) ?: return base
        return if (base == null || b.t <= base.t) b else base
    }

    /** آزاد کردن تصویرها (پس از متوقف شدن نخ OpenGL صدا بزنید). */
    fun release() {
        synchronized(lock) {
            for (i in panelBmp.indices) { panelBmp[i]?.recycle(); panelBmp[i] = null }
            cardBmp?.recycle(); cardBmp = null
            for (i in labelBmp.indices) { labelBmp[i]?.recycle(); labelBmp[i] = null }
            hudBmp?.recycle(); hudBmp = null
            hudUntil = 0L
        }
    }

    // ───────────────────────── وضعیت نخ OpenGL ─────────────────────────

    private var width = 1
    private var height = 1

    @Volatile var cameraMode = 0   // ۰ اول‌شخص، ۱ پشت سر، ۲ روبه‌رو، ۳ از بالا
    @Volatile private var jumpT = -1f
    private var jumpY = 0f
    /** فقط وقتی روی زمین است؛ true یعنی پرش شروع شد. */
    fun jump(): Boolean { if (jumpT >= 0f) return false; jumpT = 0f; return true }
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
    private var sGamma = -1
    private var sFire = -1
    private val fireArr = FloatArray(16)
    private var sAmbient = -1; private var sLightCol = -1; private var sLightGain = -1; private var sFogCol = -1; private var sFogDist = -1
    private var sPos = -1; private var sNorm = -1; private var sUv = -1; private var sCol = -1

    private var retProg = 0
    private var rVP = -1; private var rModel = -1; private var rProgress = -1; private var rColor = -1; private var rStyle = -1
    private var rPos = -1; private var rUv = -1

    private var distProg = 0
    private var dTex = -1; private var dK1 = -1; private var dK2 = -1; private var dPos = -1; private var dUv = -1

    private var stoneBatch: Batch? = null
    private var woodBatch: Batch? = null
    private var plainBatch: Batch? = null
    private var skyBatch: Batch? = null
    private var orbBatch: Batch? = null
    private var builtTheme: VrTheme? = null
    private var quadVbo = 0
    private var distVbo = 0

    private var stoneTex = 0
    private var woodTex = 0
    private var whiteTex = 0
    private var glowTex = 0
    private var markerTex = 0
    private var dotTex = 0

    private val pBuf = FloatArray(VrParticles.MAX * VrParticles.FLOATS)

    // هدف «نگاه به کف»
    private var floorValid = false
    private var floorX = 0f
    private var floorZ = 0f
    private var floorAnchorSet = false
    private var floorAnchorX = 0f
    private var floorAnchorZ = 0f
    private var stuckT = 0f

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
            stoneBatch = null; woodBatch = null; plainBatch = null; skyBatch = null; orbBatch = null; heroBatch.fill(null); fire = null; artTex.fill(0)
            bannerBatch = null; chandBatch = null
            builtTheme = null
            quadVbo = 0; distVbo = 0
            stoneTex = 0; woodTex = 0; whiteTex = 0; glowTex = 0; markerTex = 0; dotTex = 0
            fbo = 0; fboTex = 0; fboDepth = 0; fboW = 0; fboH = 0; fboFailed = false
            java.util.Arrays.fill(panelTex, 0)
            java.util.Arrays.fill(labelTex, 0)
            hudTex = 0
            cardTex = 0
            synchronized(lock) {
                java.util.Arrays.fill(panelDirty, true)
                java.util.Arrays.fill(sigilTex, 0)
                java.util.Arrays.fill(sigilDirty, true)
                cardDirty = cardBmp != null
                java.util.Arrays.fill(labelDirty, true)
                hudDirty = hudBmp != null
            }

            sceneProg = link(SCENE_VS, SCENE_FS)
            sVP = GLES20.glGetUniformLocation(sceneProg, "uVP")
            sModel = GLES20.glGetUniformLocation(sceneProg, "uModel")
            sTex = GLES20.glGetUniformLocation(sceneProg, "uTex")
            sLights = GLES20.glGetUniformLocation(sceneProg, "uLightPos")
            sFire = GLES20.glGetUniformLocation(sceneProg, "uFire")
        sRuin = GLES20.glGetUniformLocation(sceneProg, "uRuin")
        sNature = GLES20.glGetUniformLocation(sceneProg, "uNature")
        sDay = GLES20.glGetUniformLocation(sceneProg, "uDay")
            sEye = GLES20.glGetUniformLocation(sceneProg, "uEye")
            sTime = GLES20.glGetUniformLocation(sceneProg, "uTime")
            sTint = GLES20.glGetUniformLocation(sceneProg, "uTint")
            sEmissive = GLES20.glGetUniformLocation(sceneProg, "uEmissive")
            sUnlit = GLES20.glGetUniformLocation(sceneProg, "uUnlit")
            sGamma = GLES20.glGetUniformLocation(sceneProg, "uOutGamma")
            sAmbient = GLES20.glGetUniformLocation(sceneProg, "uAmbient")
            sLightCol = GLES20.glGetUniformLocation(sceneProg, "uLightCol")
            sLightGain = GLES20.glGetUniformLocation(sceneProg, "uLightGain")
            sFogCol = GLES20.glGetUniformLocation(sceneProg, "uFogCol")
            sFogDist = GLES20.glGetUniformLocation(sceneProg, "uFogDist")
            sPos = GLES20.glGetAttribLocation(sceneProg, "aPos")
            sNorm = GLES20.glGetAttribLocation(sceneProg, "aNormal")
            sUv = GLES20.glGetAttribLocation(sceneProg, "aUV")
            sCol = GLES20.glGetAttribLocation(sceneProg, "aColor")

            retProg = link(SCENE_VS, RETICLE_FS)
            rVP = GLES20.glGetUniformLocation(retProg, "uVP")
            rModel = GLES20.glGetUniformLocation(retProg, "uModel")
            rProgress = GLES20.glGetUniformLocation(retProg, "uProgress")
            rColor = GLES20.glGetUniformLocation(retProg, "uColor")
            rStyle = GLES20.glGetUniformLocation(retProg, "uStyle")
            rPos = GLES20.glGetAttribLocation(retProg, "aPos")
            rUv = GLES20.glGetAttribLocation(retProg, "aUV")

            distProg = link(DIST_VS, DIST_FS)
            dTex = GLES20.glGetUniformLocation(distProg, "uTex")
            dK1 = GLES20.glGetUniformLocation(distProg, "uK1")
            dK2 = GLES20.glGetUniformLocation(distProg, "uK2")
            dPos = GLES20.glGetAttribLocation(distProg, "aPos")
            dUv = GLES20.glGetAttribLocation(distProg, "aUV")

            applyThemeGl(theme)
            orbBatch = upload(VrSceneBuilder.orbMesh())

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

            whiteTex = texture(VrSceneBuilder.whiteTexture(), mip = false, repeat = true, existing = 0)
            markerTex = texture(VrSceneBuilder.markerTexture(), mip = false, repeat = false, existing = 0)
            dotTex = texture(VrSceneBuilder.dotTexture(), mip = false, repeat = false, existing = 0)

            val ls = VrHallLayout.lights
            for (i in 0 until 8) {
                lightArr[i * 3] = ls[i][0]; lightArr[i * 3 + 1] = ls[i][1]; lightArr[i * 3 + 2] = ls[i][2]
            }
            lastNanos = 0L
        } catch (t: Throwable) {
            listener.onGlError(t.message ?: t.javaClass.simpleName)
        }
    }

    /** هندسه و بافت‌های وابسته به تم را (دوباره) می‌سازد؛ فقط روی نخ OpenGL. */
    private fun applyThemeGl(t: VrTheme) {
        for (b in arrayOf(stoneBatch, woodBatch, plainBatch, skyBatch, bannerBatch, chandBatch)) {
            if (b != null && b.vbo != 0) GLES20.glDeleteBuffers(1, intArrayOf(b.vbo), 0)
        }
        val stands = orbsActive()
        builtRuin = wantRuin(t)
        val meshes = VrSceneBuilder.build(t, stands, builtRuin)
        builtStands = stands
        stoneBatch = upload(meshes.stone)
        woodBatch = upload(meshes.wood)
        plainBatch = upload(meshes.plain)
        skyBatch = upload(meshes.sky)
        bannerBatch = upload(VrSceneBuilder.bannerMesh(t))
        chandBatch = upload(VrSceneBuilder.chandelierMesh(t))
        stoneTex = texture(VrSceneBuilder.stoneTexture(t), mip = true, repeat = true, existing = stoneTex)
        woodTex = texture(VrSceneBuilder.woodTexture(t), mip = true, repeat = true, existing = woodTex)
        glowTex = texture(VrSceneBuilder.glowTexture(t), mip = false, repeat = false, existing = glowTex)
        builtTheme = t
    }

    /** ساخت منابع OpenGL روی نخ دلخواهی که زمینه‌اش فعال است (حالت OpenXR؛ بدون GLSurfaceView). */
    fun initGl() { onSurfaceCreated(null, null) }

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
            updateEnv(t)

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
        bodyYaw += lookTmp[0] + (input.padTurnX + input.keyTurn) * 1.9f * dt
        if (!headActive()) {
            pitch = (pitch + lookTmp[1] + input.padLookY * 1.4f * dt).coerceIn(-1.2f, 1.2f)
        }
        computeBase()

        bobAge += dt
        if (jumpT >= 0f) {
            jumpT += dt
            jumpY = VrJump.height(jumpT)
            if (jumpT >= VrJump.SECONDS) jumpT = -1f
        }
        val pg = pendingGlide
        if (pg >= 0) { pendingGlide = -1; if (!gliding) startGlide(pg) }

        // حرکت
        if (gliding) {
            glideT += dt / glideDur
            val k = smooth(glideT)
            val p = resolvePos(gx0 + (gx1 - gx0) * k, gz0 + (gz1 - gz0) * k)
            posX = p[0]; posZ = p[1]
            if (glideYaw && !headActive()) bodyYaw = lerpAngle(gyaw0, gyaw1, k)
            if (glideT >= 1f) gliding = false
        } else if (freeWalk) {
            // راه رفتن خودکار (حالت عینک): جلو به سمت نگاه افقی؛ اگر سر تقریباً عمودی است حرکت نمی‌کنیم
            val hmag = sqrt(fwdX * fwdX + fwdZ * fwdZ)
            val auto = autoWalk && vrMode && hmag > 0.25f
            var fwd = input.padMoveY + input.touchMoveY + (if (input.keyForward) 1f else 0f) - (if (input.keyBack) 1f else 0f) + (if (auto) 1f else 0f)
            var str = input.padMoveX + input.touchMoveX + (if (input.keyRight) 1f else 0f) - (if (input.keyLeft) 1f else 0f)
            val mag = sqrt(fwd * fwd + str * str)
            if (mag > 1f) { fwd /= mag; str /= mag }
            if (mag > 0.05f) {
                val yaw = atan2(fwdX, -fwdZ)
                val run = if (input.keyRun || running) VrKeyMap.RUN_FACTOR else 1f
                val d = VrHallLayout.moveDelta(yaw, str, fwd, walkSpeed * dt * run)
                val bx = posX; val bz = posZ
                val p = resolvePos(posX + d[0], posZ + d[1])
                posX = p[0]; posZ = p[1]
                if (auto) {
                    // به دیوار/ستون خوردیم؟ بعد از نیم ثانیه راه رفتن خودکار خودش خاموش می‌شود
                    val moved = sqrt((posX - bx) * (posX - bx) + (posZ - bz) * (posZ - bz))
                    stuckT = if (moved < walkSpeed * dt * 0.3f) stuckT + dt else 0f
                    if (stuckT > 0.5f) { autoWalk = false; stuckT = 0f }
                }
            } else {
                stuckT = 0f
            }
        }

        // چرخ ماوس = چند قدم جلو یا عقب
        val ww = input.takeWheelWalk()
        if (ww != 0f && !gliding && freeWalk) {
            val yaw = atan2(fwdX, -fwdZ)
            val d = VrHallLayout.moveDelta(yaw, 0f, if (ww > 0f) 1f else -1f, abs(ww))
            val p = resolvePos(posX + d[0], posZ + d[1])
            posX = p[0]; posZ = p[1]
        }

        // آدم‌های در حال حرکت هم از بازیکنِ ایستاده رد نشوند
        resolvePos(posX, posZ).let { posX = it[0]; posZ = it[1] }

        setAnchor(posX, EYE_Y, posZ, fwdX, fwdZ)
        trackSteps(posX, posZ, dt, if (gliding) VrStepMath.GLIDE_STRIDE else VrStepMath.WALK_STRIDE)

        // نشانه‌گیری
        val centerPick = pickAll(posX, EYE_Y, posZ, fwdX, fwdY, fwdZ)

        // نگاه به کف (حالت عینک): هر نقطهٔ کف را می‌شود با نگاه کردن و صبر کردن رفت
        var floorPt: FloatArray? = null
        if (vrMode && gazeFloor && !gliding && centerPick == null) {
            floorPt = VrPicker.floorPoint(posX, EYE_Y, posZ, fwdX, fwdY, fwdZ)
        }
        floorValid = floorPt != null
        if (floorPt != null) {
            floorX = floorPt[0]; floorZ = floorPt[1]
            val ax = floorX - floorAnchorX; val az = floorZ - floorAnchorZ
            if (!floorAnchorSet || ax * ax + az * az > 0.36f) {
                // نگاه روی کف جابه‌جا شده؛ شمارش از نو (باید حدود ۶۰ سانتی‌متر ثابت بماند)
                floorAnchorSet = true; floorAnchorX = floorX; floorAnchorZ = floorZ
                dwell.reset()
            }
        } else {
            floorAnchorSet = false
        }

        val code = when {
            gliding -> -1
            centerPick != null -> centerPick.code
            floorPt != null -> VrPick.CODE_FLOOR
            else -> -1
        }
        if (code != focusCode) focusCode = code

        // وقتی نزدیک یک لوح رسیدیم، راه رفتن خودکار می‌ایستد تا بتوان خواند
        if (autoWalk && centerPick != null && centerPick.kind == VrPick.KIND_SLOT && centerPick.t < 2.4f) autoWalk = false

        var action: VrPick? = null
        if (vrMode) {
            val fired = dwell.update(code, dtMs)
            if (fired) {
                if (centerPick != null) action = centerPick
                else if (floorPt != null) startGlideTo(floorPt[0], floorPt[1])
            }
        } else {
            dwell.reset()
        }
        if (selectRequested) {
            selectRequested = false
            if (!gliding) {
                if (centerPick != null) action = centerPick
                else if (vrMode && floorPt != null) startGlideTo(floorPt[0], floorPt[1])
                else if (vrMode && autoWalkEnabled && freeWalk) { autoWalk = !autoWalk; stuckT = 0f }
            }
        }
        if (closeCardRequested) {
            closeCardRequested = false
            if (selectedSlot >= 0) {
                selectedSlot = -1
                listener.onSlotSelected(-1)
            }
        }
        val rs = slotRequested
        if (rs >= 0) {
            slotRequested = -1
            if (rs < VrHallLayout.TEXT_SLOTS && present(rs) && !gliding) action = VrPick(VrPick.KIND_SLOT, rs, 1f)
        }
        // نشانگر ماوس روی صفحه: اگر روی هدفی است، نشانگر عوض شود
        val hx = input.hoverX
        val hy = input.hoverY
        if (!vrMode && !mouseCaptured && hx >= 0f && hy >= 0f && !gliding) {
            val hr = unproject(hx, hy)
            mouseHoverHit = hr != null && pickAll(hr[0], hr[1], hr[2], hr[3], hr[4], hr[5]) != null
        } else {
            mouseHoverHit = false
        }
        var tx = 0f; var ty = 0f; var tapped = false
        synchronized(tapLock) {
            if (tapPending) { tapPending = false; tx = tapX; ty = tapY; tapped = true }
        }
        if (tapped && !vrMode && !gliding) {
            val ray = unproject(tx, ty)
            if (ray != null) {
                val pk = pickAll(ray[0], ray[1], ray[2], ray[3], ray[4], ray[5])
                if (pk != null) action = pk
            }
        } else if (tapped && vrMode && !gliding && centerPick != null) {
            action = centerPick
        }
        if (action != null) perform(action)
    }

    private fun perform(p: VrPick) {
        if (p.kind == VrPick.KIND_CARD) {
            listener.onCardButton(p.id)
            return
        }
        if (p.kind == VrPick.KIND_ALBUM) {
            listener.onAlbum()
            return
        }
        if (p.kind == VrPick.KIND_INFO) {
            listener.onInfo(if (p.id < VrInfo.spots.size) VrInfo.spots[p.id][4].toInt() else 3)
            return
        }
        if (p.kind == VrPick.KIND_ORB) {
            when (p.id) {
                0 -> {
                    val next = theme.next()
                    theme = next
                    listener.onThemeChanged(next)
                }
                1 -> {
                    val w = weather.next()
                    weather = w
                    listener.onWeatherChanged(w)
                }
                else -> listener.onOrbPressed(p.id)
            }
            return
        }
        if (p.kind == VrPick.KIND_WAYPOINT) {
            if (xrActive) {
                if (!blink.active) { pendingTeleport = p.id; blink.start() }
            } else {
                startGlide(p.id)
            }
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

    /** سر خوردن نرم تا یک نقطهٔ دلخواه روی کف (بدون چرخاندن نگاه). */
    private fun startGlideTo(x: Float, z: Float) {
        autoWalk = false
        val t = resolvePos(x, z)
        gx0 = posX; gz0 = posZ; gx1 = t[0]; gz1 = t[1]
        val dist = sqrt((gx1 - gx0) * (gx1 - gx0) + (gz1 - gz0) * (gz1 - gz0))
        glideDur = (dist / 6f).coerceIn(0.45f, 1.1f)
        glideT = 0f
        gliding = true
        glideYaw = false
    }

    private fun startGlide(index: Int) {
        val w = VrHallLayout.waypoints.getOrNull(index) ?: return
        autoWalk = false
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

    // ───────────────────────── حالت واقعی OpenXR (هدست مستقل، مثل Meta Quest) ─────────────────────────
    //
    // در این حالت نخ OpenGL را VrXrRunner می‌چرخاند. هر فریم: xrUpdate (حرکت، نشانه‌گیری، انتخاب)
    // و سپس برای هر چشم xrDrawEye داخل FBO ای که لایهٔ بومی آماده کرده است.

    /** چرخش پله‌ای با استیک راست (آرام‌تر برای بدن)؛ خاموش = چرخش نرم. */
    @Volatile var xrSnapTurn = true

    private var xrActive = false
    private var xrYOff = EYE_Y
    private var xrSrgb = false
    private var srgbControl = false
    private var outGamma = 1f
    private val snap = VrSnapTurn()
    private val blink = VrBlink()
    private var pendingTeleport = -1
    private var xrHeadYawLocal = 0f
    private var xrGaze = true
    private var xrFadeAlpha = 0f
    private var lastHover = -1
    private var pointerHand = VrXrFrame.RIGHT

    private val rig = FloatArray(16)
    private val eyeM = FloatArray(16)
    private val worldM = FloatArray(16)
    private val identity = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
    private val eyePos = FloatArray(3)
    private val headWorld = FloatArray(3)
    private val headFwd = FloatArray(3)
    private val handM = Array(2) { FloatArray(16) }
    private val handOn = BooleanArray(2)
    private val handHit = FloatArray(2)
    private val handCode = IntArray(2) { -1 }
    private val handPick = arrayOfNulls<VrPick>(2)
    private val handTrig = BooleanArray(2)
    private val handPrim = BooleanArray(2)
    private val handSec = BooleanArray(2)

    // ماوس فیزیکی در هدست: نشانگر شناور نسبت به جهت سر
    private var mouseAimActive = false
    private val aimTmp = FloatArray(2)
    private var mouseDir = FloatArray(3)
    private var mousePick: VrPick? = null
    private var mouseHit = 3f

    /** پس از ساخت نشست OpenXR صدا بزنید (روی نخ OpenGL). */
    fun xrConfigure(floorLevel: Boolean, srgb: Boolean) {
        xrActive = true
        xrSrgb = srgb
        // اگر فضای «کف» نداشتیم، ارتفاع چشم را خودمان اضافه می‌کنیم تا قد کاربر درست دیده شود
        xrYOff = if (floorLevel) 0f else EYE_Y
        val ext = GLES20.glGetString(GLES20.GL_EXTENSIONS) ?: ""
        srgbControl = ext.contains("GL_EXT_sRGB_write_control")
        // قالب sRGB: یا تبدیل خودکار را خاموش می‌کنیم، یا رنگ را از پیش «خطی» می‌کنیم تا ظاهر همان بماند
        outGamma = if (srgb && !srgbControl) 2.2f else 1f
        blink.cancel()
        snap.reset()
        dwell.reset()
        pendingTeleport = -1
        lastHover = -1
        java.util.Arrays.fill(handTrig, false)
        java.util.Arrays.fill(handPrim, false)
        java.util.Arrays.fill(handSec, false)
    }

    fun xrEnd() {
        xrActive = false
        outGamma = 1f
        srgbControl = false
    }

    private fun turnAboutHead(dYaw: Float, hx: Float, hz: Float) {
        // دور سر می‌چرخیم نه دور مبدأ بدنه، تا کاربر جابه‌جا نشود
        val before = VrXrMath.localToWorld(hx, hz, bodyYaw, posX, posZ)
        bodyYaw += dYaw
        val after = VrXrMath.localToWorld(hx, hz, bodyYaw, posX, posZ)
        posX += before[0] - after[0]
        posZ += before[1] - after[1]
    }

    private fun doTeleport(hx: Float, hz: Float) {
        val w = VrHallLayout.waypoints.getOrNull(pendingTeleport)
        pendingTeleport = -1
        if (w == null) return
        // رو به لوح می‌ایستیم (نگاه فیزیکی سر را هم حساب می‌کنیم) و سر دقیقاً روی نقطه می‌نشیند
        bodyYaw = w.facingYaw - xrHeadYawLocal
        val target = resolvePos(w.x, w.z)
        val off = VrXrMath.localToWorld(hx, hz, bodyYaw, 0f, 0f)
        posX = target[0] - off[0]
        posZ = target[1] - off[1]
    }

    /** بروزرسانی منطق یک فریم OpenXR: حرکت، دسته‌ها، نشانه‌گیری و انتخاب. */
    fun xrUpdate(dt: Float, dtMs: Long, f: FloatArray) {
        if (jumpT >= 0f) {
            jumpT += dt
            jumpY = VrJump.height(jumpT)
            if (jumpT >= VrJump.SECONDS) jumpT = -1f
        }
        uploadPending()
        updateEnv((SystemClock.uptimeMillis() % 1_000_000L) / 1000f)

        val ho = VrXrFrame.HEAD
        val hx = f[ho]; val hz = f[ho + 2]
        val hf = VrXrMath.forward(f[ho + 3], f[ho + 4], f[ho + 5], f[ho + 6])
        xrHeadYawLocal = VrXrMath.yawOf(hf[0], hf[2])

        fun hv(h: Int, k: Int): Float = f[VrXrFrame.HAND + h * VrXrFrame.HAND_STRIDE + k]

        val busy = blink.active
        val pgx = pendingGlide
        if (pgx >= 0 && !busy) { pendingGlide = -1; pendingTeleport = pgx; blink.start() }

        // چرخش با کیبورد (Q/E): پله‌ای یا نرم مثل استیک راست
        if (!busy) {
            val ks = input.takeTurnSteps()
            if (xrSnapTurn) {
                if (ks != 0) turnAboutHead(ks * (30f * PI.toFloat() / 180f), hx, hz)
            } else if (input.keyTurn != 0f) {
                turnAboutHead(input.keyTurn * 1.9f * dt, hx, hz)
            }
        }

        // چرخش با استیک راست
        if (!busy) {
            val rawTurn = hv(VrXrFrame.RIGHT, VrXrFrame.H_STICK_X)
            if (xrSnapTurn) {
                val st = snap.update(rawTurn)
                if (st != 0) turnAboutHead(st * (30f * PI.toFloat() / 180f), hx, hz)
            } else {
                val sx = VrXrMath.deadzone(rawTurn)
                if (sx != 0f) turnAboutHead(sx * 1.9f * dt, hx, hz)
            }
        }

        // راه رفتن با استیک چپ (نسبت به جهت نگاه سر)
        if (!busy && freeWalk) {
            var mx = VrXrMath.deadzone(hv(VrXrFrame.LEFT, VrXrFrame.H_STICK_X)) +
                (if (input.keyRight) 1f else 0f) - (if (input.keyLeft) 1f else 0f)
            var my = VrXrMath.deadzone(hv(VrXrFrame.LEFT, VrXrFrame.H_STICK_Y)) +
                (if (input.keyForward) 1f else 0f) - (if (input.keyBack) 1f else 0f)
            val mag = sqrt(mx * mx + my * my)
            if (mag > 1f) { mx /= mag; my /= mag }
            if (mag > 0.05f) {
                val run = if (input.keyRun || running) VrKeyMap.RUN_FACTOR else 1f
                val d = VrHallLayout.moveDelta(bodyYaw + xrHeadYawLocal, mx, my, walkSpeed * dt * run)
                val p = resolvePos(posX + d[0], posZ + d[1])
                posX = p[0]; posZ = p[1]
            }
        }

        // چرخ ماوس = چند قدم جلو یا عقب
        val ww = input.takeWheelWalk()
        if (ww != 0f && !busy && freeWalk) {
            val d = VrHallLayout.moveDelta(bodyYaw + xrHeadYawLocal, 0f, if (ww > 0f) 1f else -1f, abs(ww))
            val p = resolvePos(posX + d[0], posZ + d[1])
            posX = p[0]; posZ = p[1]
        }

        // پرش راحت: جابه‌جایی در اوج تاریکی
        if (blink.update(dt)) doTeleport(hx, hz)
        xrFadeAlpha = blink.alpha

        // ماتریس بدنهٔ مجازی (دنیا ← فضای هدست)
        Matrix.setIdentityM(rig, 0)
        Matrix.translateM(rig, 0, posX, xrYOff, posZ)
        Matrix.rotateM(rig, 0, Math.toDegrees((-bodyYaw).toDouble()).toFloat(), 0f, 1f, 0f)

        // سر در دنیا
        VrXrMath.poseToMatrix(eyeM, f[ho], f[ho + 1], f[ho + 2], f[ho + 3], f[ho + 4], f[ho + 5], f[ho + 6])
        Matrix.multiplyMM(worldM, 0, rig, 0, eyeM, 0)
        headWorld[0] = worldM[12]; headWorld[1] = worldM[13]; headWorld[2] = worldM[14]
        headFwd[0] = -worldM[8]; headFwd[1] = -worldM[9]; headFwd[2] = -worldM[10]
        setAnchor(headWorld[0], headWorld[1], headWorld[2], headFwd[0], headFwd[2])
        trackSteps(headWorld[0], headWorld[2], dt, VrStepMath.WALK_STRIDE)

        // دسته‌ها: پرتو و نشانه‌گیری
        var anyHand = false
        for (h in 0..1) {
            val o = VrXrFrame.HAND + h * VrXrFrame.HAND_STRIDE
            handOn[h] = f[o + VrXrFrame.H_VALID] > 0.5f
            handPick[h] = null
            handCode[h] = -1
            handHit[h] = 5f
            if (!handOn[h]) continue
            anyHand = true
            VrXrMath.poseToMatrix(
                eyeM,
                f[o + VrXrFrame.H_POS], f[o + VrXrFrame.H_POS + 1], f[o + VrXrFrame.H_POS + 2],
                f[o + VrXrFrame.H_QUAT], f[o + VrXrFrame.H_QUAT + 1], f[o + VrXrFrame.H_QUAT + 2], f[o + VrXrFrame.H_QUAT + 3]
            )
            Matrix.multiplyMM(handM[h], 0, rig, 0, eyeM, 0)
            if (!busy) {
                val m = handM[h]
                val pk = pickAll(m[12], m[13], m[14], -m[8], -m[9], -m[10])
                handPick[h] = pk
                handCode[h] = pk?.code ?: -1
                if (pk != null) handHit[h] = pk.t
            }
        }
        if (!handOn[pointerHand] && handOn[1 - pointerHand]) pointerHand = 1 - pointerHand

        // کلیدها: ماشه یا A/X = انتخاب؛ B/Y = بستن کارت ترجمه
        for (h in 0..1) {
            val trig = hv(h, VrXrFrame.H_TRIGGER)
            val trigNow = if (handTrig[h]) trig > 0.4f else trig > 0.7f
            val primNow = hv(h, VrXrFrame.H_PRIMARY) > 0.5f
            val secNow = hv(h, VrXrFrame.H_SECONDARY) > 0.5f
            val pressed = (trigNow && !handTrig[h]) || (primNow && !handPrim[h])
            val closePressed = secNow && !handSec[h]
            val grip = hv(h, VrXrFrame.H_SQUEEZE) > 0.7f
            if (grip && !handGrip[h]) {
                if (h == 0) cameraMode = (cameraMode + 1) % 4 else hero = (hero + 1) % VrHero.values().size
            }
            handGrip[h] = grip
            if (closePressed && !isCardOpen() && jump()) VrJump.playSound()
            handTrig[h] = trigNow; handPrim[h] = primNow; handSec[h] = secNow
            if (pressed && handOn[h]) {
                pointerHand = h
                val pk = handPick[h]
                if (pk != null && !busy) {
                    perform(pk)
                    VrXrNative.nativeHaptic(h, 0.55f, 40)
                }
            }
            if (closePressed && selectedSlot >= 0) {
                selectedSlot = -1
                listener.onSlotSelected(-1)
            }
        }

        // ماوس فیزیکی: نشانگر شناور؛ تا چند ثانیه پس از آخرین حرکت یا کلیک، جای دسته و نگاه را می‌گیرد
        val clickKind = input.takeXrClick()
        mouseAimActive = SystemClock.uptimeMillis() < input.mouseAimUntil
        if (mouseAimActive) {
            input.readAim(aimTmp)
            val hd = headFwd
            mouseDir = MouseMath.aimDirection(hd[0], hd[1], hd[2], aimTmp[0], aimTmp[1])
            val pk = if (busy) null else pickAll(headWorld[0], headWorld[1], headWorld[2], mouseDir[0], mouseDir[1], mouseDir[2])
            mousePick = pk
            mouseHit = pk?.t ?: 3f
            xrGaze = false
            dwell.reset()
            focusCode = pk?.code ?: -1
            if (clickKind == 1 && pk != null && !busy) perform(pk)
            if (clickKind == 2 && selectedSlot >= 0) {
                selectedSlot = -1
                listener.onSlotSelected(-1)
            }
        } else {
            mousePick = null
            if (clickKind == 2 && selectedSlot >= 0) {
                selectedSlot = -1
                listener.onSlotSelected(-1)
            }
        }
        if (closeCardRequested) {
            closeCardRequested = false
            if (selectedSlot >= 0) { selectedSlot = -1; listener.onSlotSelected(-1) }
        }
        val rsx = slotRequested
        if (rsx >= 0) {
            slotRequested = -1
            if (rsx < VrHallLayout.TEXT_SLOTS && present(rsx) && !busy) perform(VrPick(VrPick.KIND_SLOT, rsx, 1f))
        }

        // بدون دستهٔ فعال (مثلاً فقط هدست): نگاه کن و صبر کن
        if (mouseAimActive) {
            // ماوس فعال است؛ بالا کار تمام شد
        } else {
        xrGaze = !anyHand
        if (!anyHand) {
            val pk = if (busy) null else pickAll(headWorld[0], headWorld[1], headWorld[2], headFwd[0], headFwd[1], headFwd[2])
            val code = pk?.code ?: -1
            focusCode = code
            if (dwell.update(code, dtMs) && pk != null) perform(pk)
        } else {
            dwell.reset()
            focusCode = handCode[pointerHand]
            if (focusCode != lastHover) {
                if (focusCode >= 0) VrXrNative.nativeHaptic(pointerHand, 0.12f, 15)
                lastHover = focusCode
            }
        }
        }
    }

    /** رسم یک چشم داخل FBO ای که هم‌اکنون بسته شده است. */
    fun xrDrawEye(eye: Int, f: FloatArray) {
        val o = VrXrFrame.EYE + eye * VrXrFrame.EYE_STRIDE
        VrXrMath.poseToMatrix(eyeM, f[o], f[o + 1], f[o + 2], f[o + 3], f[o + 4], f[o + 5], f[o + 6])
        Matrix.multiplyMM(worldM, 0, rig, 0, eyeM, 0)
        worldM[13] += jumpY * 0.5f   // نصف ارتفاع برای کاهش سرگیجه
        val cam = cameraMode
        if (cam != 0) {
            val fx = sin(bodyYaw); val fz = -cos(bodyYaw)
            if (cam == 2) {   // روبه‌رو: چرخش نیم‌دور حول کاراکتر
                val turn = FloatArray(16)
                Matrix.setIdentityM(turn, 0)
                Matrix.translateM(turn, 0, posX, 0f, posZ)
                Matrix.rotateM(turn, 0, 180f, 0f, 1f, 0f)
                Matrix.translateM(turn, 0, -posX, 0f, -posZ)
                val old = worldM.copyOf()
                Matrix.multiplyMM(worldM, 0, turn, 0, old, 0)
            }
            val back = when (cam) { 1 -> 2.2f; 2 -> -3f; else -> 1.5f }
            worldM[12] = (worldM[12] - fx * back).coerceIn(-VrHallLayout.HALF_X + 0.4f, VrHallLayout.HALF_X - 0.4f)
            worldM[14] = (worldM[14] - fz * back).coerceIn(-VrHallLayout.HALF_Z + 0.4f, VrHallLayout.HALF_Z - 0.4f)
            worldM[13] = (worldM[13] + if (cam == 3) 3.5f else 0.4f).coerceAtMost(VrHallLayout.HEIGHT - 0.3f)
        }
        if (!Matrix.invertM(view, 0, worldM, 0)) return
        eyePos[0] = worldM[12]; eyePos[1] = worldM[13]; eyePos[2] = worldM[14]
        val fr = VrXrMath.frustum(f[o + 7], f[o + 8], f[o + 9], f[o + 10], 0.05f)
        Matrix.frustumM(proj, 0, fr[0], fr[1], fr[2], fr[3], 0.05f, 60f)

        // بافت sRGB: اگر افزونه باشد تبدیل خودکار را خاموش می‌کنیم؛ رنگ‌های صحنه از قبل برای نمایش آماده‌اند
        if (xrSrgb && srgbControl) GLES20.glDisable(GL_FRAMEBUFFER_SRGB_EXT)
        val th = builtTheme ?: theme
        GLES20.glClearColor(env.fog[0], env.fog[1], env.fog[2], 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val t = (SystemClock.uptimeMillis() % 1_000_000L) / 1000f
        drawWorld(t, eyePos, 0f)
    }

    /** پرتوی دسته‌ها، نقطهٔ برخورد، نشانگر نگاه (بدون دسته) و تاریکیِ لحظهٔ پرش. */
    private fun drawXrOverlay(t: Float, e: FloatArray) {
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        val rx = view[0]; val ry = view[4]; val rz = view[8]   // راستِ دوربین
        val ux = view[1]; val uy = view[5]; val uz = view[9]   // بالای دوربین

        // ───── پرتو + نقطهٔ نشان دادن دسته (برنامهٔ صحنه فعال است) ─────
        bindSceneVbo(quadVbo)
        for (h in 0..1) {
            if (!handOn[h]) continue
            val m = handM[h]
            val len = handHit[h]
            val ox = m[12]; val oy = m[13]; val oz = m[14]
            val dx = -m[8]; val dy = -m[9]; val dz = -m[10]
            val mx = ox + dx * len * 0.5f; val my = oy + dy * len * 0.5f; val mz = oz + dz * len * 0.5f
            // پهنای پرتو رو به چشم: dir × (eye − mid)
            val tx = e[0] - mx; val ty = e[1] - my; val tz = e[2] - mz
            var wx = dy * tz - dz * ty; var wy = dz * tx - dx * tz; var wz = dx * ty - dy * tx
            val wl = sqrt(wx * wx + wy * wy + wz * wz)
            if (wl > 1e-4f) {
                val k = 0.005f / wl
                wx *= k; wy *= k; wz *= k
                val hit = handCode[h] >= 0
                val a = if (hit) 0.9f else if (h == pointerHand) 0.55f else 0.3f
                bindTexture(whiteTex)
                setLook(1f, if (hit) 0.82f else 0.92f, if (hit) 0.3f else 0.8f, a, 0f, true)
                setModel(wx, wy, wz, dx * len, dy * len, dz * len, dx, dy, dz, mx, my, mz)
                drawUnitQuad()
            }
            // نقطهٔ نورانی روی خود دسته
            bindTexture(glowTex)
            setLook(1f, 0.85f, 0.5f, 0.75f, 0f, true)
            val s = 0.07f
            setModel(rx * s, ry * s, rz * s, ux * s, uy * s, uz * s, 0f, 0f, 1f, ox, oy, oz)
            drawUnitQuad()
        }

        // ───── نقطهٔ برخورد و نشانگر نگاه (برنامهٔ نشانگر) ─────
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glUseProgram(retProg)
        GLES20.glUniformMatrix4fv(rVP, 1, false, vp, 0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, quadVbo)
        attrib(rPos, 3, 0, STRIDE)
        attrib(rUv, 2, 24, STRIDE)
        for (h in 0..1) {
            if (!handOn[h] || handCode[h] < 0) continue
            val m = handM[h]
            val len = handHit[h]
            val px = m[12] - m[8] * len; val py = m[13] - m[9] * len; val pz = m[14] - m[10] * len
            val s = (0.03f * len).coerceIn(0.05f, 0.22f)
            drawReticleAt(px, py, pz, s, rx, ry, rz, ux, uy, uz, 0f, 0.95f)
        }
        if (mouseAimActive) {
            val px = headWorld[0] + mouseDir[0] * mouseHit
            val py = headWorld[1] + mouseDir[1] * mouseHit
            val pz = headWorld[2] + mouseDir[2] * mouseHit
            val s = (0.03f * mouseHit).coerceIn(0.05f, 0.22f) * cursorScale
            drawReticleAt(px, py, pz, s, rx, ry, rz, ux, uy, uz, 0f, if (focusCode >= 0) 1f else 0.85f,
                cursorStyle, cursorRgb[0], cursorRgb[1], cursorRgb[2])
        }
        if (xrGaze) {
            val px = headWorld[0] + headFwd[0] * 2f
            val py = headWorld[1] + headFwd[1] * 2f
            val pz = headWorld[2] + headFwd[2] * 2f
            drawReticleAt(px, py, pz, 0.2f, rx, ry, rz, ux, uy, uz, dwell.progress, if (focusCode >= 0) 0.95f else 0.55f)
        }

        // ───── تاریکیِ لحظهٔ پرش (روی کل صفحه) ─────
        if (xrFadeAlpha > 0.01f) {
            GLES20.glUseProgram(sceneProg)
            GLES20.glUniformMatrix4fv(sVP, 1, false, identity, 0)
            bindSceneVbo(quadVbo)
            bindTexture(whiteTex)
            setLook(0f, 0f, 0f, xrFadeAlpha, 0f, true)
            setModel(2f, 0f, 0f, 0f, 2f, 0f, 0f, 0f, 1f, 0f, 0f, 0f)
            drawUnitQuad()
        }
    }

    private fun drawReticleAt(
        px: Float, py: Float, pz: Float, size: Float,
        rx: Float, ry: Float, rz: Float, ux: Float, uy: Float, uz: Float,
        progress: Float, alpha: Float,
        style: Float = 0f, cr: Float = 1f, cg: Float = 0.8f, cb: Float = 0.25f
    ) {
        model[0] = rx * size; model[1] = ry * size; model[2] = rz * size; model[3] = 0f
        model[4] = ux * size; model[5] = uy * size; model[6] = uz * size; model[7] = 0f
        model[8] = 0f; model[9] = 0f; model[10] = 1f; model[11] = 0f
        model[12] = px; model[13] = py; model[14] = pz; model[15] = 1f
        GLES20.glUniformMatrix4fv(rModel, 1, false, model, 0)
        GLES20.glUniform1f(rProgress, progress)
        GLES20.glUniform1f(rStyle, style)
        GLES20.glUniform4f(rColor, cr, cg, cb, alpha)
        drawUnitQuad()
    }

    // ───────────────────────── رسم ─────────────────────────

    private fun eyeView(offset: Float, out: FloatArray): FloatArray {
        // راستِ سر (افقی) = ردیف اول ماتریس چرخش
        val rx = base[0]; val ry = base[4]; val rz = base[8]
        val rl = max(1e-4f, sqrt(rx * rx + ry * ry + rz * rz))
        val ex = posX + rx / rl * offset
        val bob = if (headBob && !vrMode && !xrActive) -0.03f * sin(PI.toFloat() * min(1f, bobAge / 0.4f)) else 0f
        val ey = EYE_Y + bob + jumpY + ry / rl * offset
        val ez = posZ + rz / rl * offset
        val cam = if (xrActive) 0 else cameraMode
        val fl = max(1e-4f, sqrt(base[2] * base[2] + base[10] * base[10]))
        val fx = -base[2] / fl; val fz = -base[10] / fl
        if (vrMode && cam != 0) {   // بیرونی با حفظ چرخش سر
            val back = when (cam) { 1 -> 2f; 2 -> -3f; else -> 1.5f }
            val tx = (ex - fx * back).coerceIn(-VrHallLayout.HALF_X + 0.4f, VrHallLayout.HALF_X - 0.4f)
            val tz = (ez - fz * back).coerceIn(-VrHallLayout.HALF_Z + 0.4f, VrHallLayout.HALF_Z - 0.4f)
            val ty = (ey + if (cam == 3) 3.5f else 0.4f).coerceAtMost(VrHallLayout.HEIGHT - 0.3f)
            if (cam == 2) Matrix.rotateM(out, 0, base, 0, 180f, 0f, 1f, 0f) else System.arraycopy(base, 0, out, 0, 16)
            Matrix.translateM(out, 0, -tx, -ty, -tz)
            return floatArrayOf(tx, ty, tz)
        }
        if (cam != 0 && !vrMode) {
            val back = when (cam) { 1 -> 2.1f; 2 -> -3f; else -> 1.5f }
            val side = if (cam == 1) 0.55f else 0f
            val cx = (posX - fx * back - fz * side).coerceIn(-VrHallLayout.HALF_X + 0.4f, VrHallLayout.HALF_X - 0.4f)
            val cz = (posZ - fz * back + fx * side).coerceIn(-VrHallLayout.HALF_Z + 0.4f, VrHallLayout.HALF_Z - 0.4f)
            val cy = (if (cam == 3) VrHallLayout.HEIGHT - 0.3f else 2.05f) + jumpY * 0.4f
            val ahead = if (cam == 1) 3f else 0f
            val lookY = if (cam == 1) 1.45f - base[6] * 4f else 1.1f + jumpY
            Matrix.setLookAtM(out, 0, cx, cy, cz, posX + fx * ahead - fz * side, lookY, posZ + fz * ahead + fx * side, 0f, 1f, 0f)
            return floatArrayOf(cx, cy, cz)
        }
        Matrix.translateM(out, 0, base, 0, -ex, -ey, -ez)
        return floatArrayOf(ex, ey, ez)
    }

    private fun drawFlat(t: Float) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        GLES20.glViewport(0, 0, width, height)
        val th = builtTheme ?: theme
        GLES20.glClearColor(env.fog[0], env.fog[1], env.fog[2], 1f)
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
                val th = builtTheme ?: theme
                GLES20.glClearColor(env.fog[0], env.fog[1], env.fog[2], 1f)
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

    private fun artTexture(i: Int): Int {
        if (artTex[i] == 0) artTex[i] = texture(art[i], false, false, 0)
        return artTex[i]
    }

    private fun drawMesh(slot: Int, tex: Int, m: FloatArray? = null, mesh: () -> FloatArray) {
        val b = heroBatch[slot] ?: upload(mesh()).also { heroBatch[slot] = it }
        if (m == null) Matrix.setIdentityM(model, 0) else System.arraycopy(m, 0, model, 0, 16)
        GLES20.glUniformMatrix4fv(sModel, 1, false, model, 0)
        setLook(1f, 1f, 1f, 1f, 0.3f, false)
        drawBatch(b, tex)
    }

    /** بدن مفصلی: ران و ساق، بازو و ساعد؛ دامنه و آهنگ گام از سرعت واقعی می‌آید. */
    private fun drawHero(base: FloatArray) {
        val h = hero
        val now = SystemClock.uptimeMillis()
        val dt = (now - lastMs) / 1000f
        if (dt > 0.012f) {   // در VR دو چشم یک فریم‌اند
            val dist = sqrt((posX - lastX) * (posX - lastX) + (posZ - lastZ) * (posZ - lastZ))
            val speed = if (dt < 0.2f) dist / dt else 0f
            gaitAmp += ((speed / 2.5f).coerceAtMost(1.5f) - gaitAmp) * 0.2f
            if (dt < 0.2f) gait += dist * (if (speed > 3f) 2.6f else 3.6f)
            lastX = posX; lastZ = posZ; lastMs = now
        }
        val skin = art[h].getPixel(128, 8) and 0xFFFFFF
        fun mesh(part: Int, m: FloatArray) = drawMesh(h * 6 + part, if (part == VrCharacters.FACE) artTexture(h) else whiteTex, m) {
            VrCharacters.part(VrHero.values()[h], part, skin)
        }
        val fl = max(1e-4f, sqrt(base[2] * base[2] + base[10] * base[10]))
        val root = FloatArray(16)
        Matrix.setIdentityM(root, 0)
        Matrix.translateM(root, 0, posX, jumpY + abs(sin(gait)) * 0.035f * gaitAmp, posZ)
        val facing = if (xrActive) -bodyYaw else atan2(base[2] / fl, base[10] / fl)
        Matrix.rotateM(root, 0, Math.toDegrees(facing.toDouble()).toFloat(), 0f, 1f, 0f)
        Matrix.rotateM(root, 0, -7f * max(0f, gaitAmp - 0.8f), 1f, 0f, 0f)   // خم‌شدن در دویدن
        mesh(VrCharacters.BODY, root); mesh(VrCharacters.FACE, root)
        if (crown) drawMesh(33, whiteTex, root) { VrCharacters.crownMesh() }
        val air = if (jumpT >= 0f) 1f else 0f
        fun limb(x: Float, y: Float, a: Float, len: Float, b: Float, upper: Int, lower: Int) {
            val m = root.copyOf()
            Matrix.translateM(m, 0, x, y, 0f)
            if (upper == VrCharacters.ARM) Matrix.rotateM(m, 0, if (x < 0f) -6f else 6f, 0f, 0f, 1f)
            Matrix.rotateM(m, 0, a, 1f, 0f, 0f)
            mesh(upper, m)
            Matrix.translateM(m, 0, 0f, -len, 0f)
            Matrix.rotateM(m, 0, b, 1f, 0f, 0f)
            mesh(lower, m)
        }
        for (side in floatArrayOf(-1f, 1f)) {
            val s = sin(gait) * side; val c = cos(gait) * side
            limb(side * 0.095f, 0.91f, s * 32f * gaitAmp + air * 35f, 0.43f, -(max(0f, c) * 55f * gaitAmp + air * 65f), VrCharacters.THIGH, VrCharacters.SHIN)
            limb(side * 0.27f, 1.4f, -s * 28f * gaitAmp + air * 40f, 0.29f, 8f + 35f * gaitAmp, VrCharacters.ARM, VrCharacters.FOREARM)
        }
    }

    /** تندیس ایستاده رو به میانهٔ تالار. */
    private fun drawStatue(h: Int, x: Float, z: Float, yaw: Float = -90f) {
        val skin = art[h].getPixel(128, 8) and 0xFFFFFF
        fun mesh(part: Int, m: FloatArray) = drawMesh(h * 6 + part, if (part == VrCharacters.FACE) artTexture(h) else whiteTex, m) {
            VrCharacters.part(VrHero.values()[h], part, skin)
        }
        val now = SystemClock.uptimeMillis()
        val sec = (now % 600000L) / 1000f
        val fixed = yaw == -90f   // تندیس ثابت (نه راهنما یا بازیکن دیگر)
        val look = if (fixed) h else h + 5
        val level = if (fixed && speaker == h) lips?.level() ?: -1f else -1f
        val talking = level >= 0f
        // اگر بازیکن نزدیک است به او نگاه می‌کند، وگرنه دوروبر را می‌پاید
        val dx = posX - x; val dz = posZ - z
        val close = dx * dx + dz * dz < 25f
        var want = sin(sec * 0.45f + h * 1.7f) * 35f
        if (close) want = ((Math.toDegrees(atan2(-dx, -dz).toDouble()).toFloat() - yaw + 540f) % 360f) - 180f
        headTurn[look] += (want.coerceIn(-100f, 100f) - headTurn[look]) * 0.06f
        val bodyTurn = if (close) headTurn[look] * 0.45f else 0f
        val root = FloatArray(16)
        Matrix.setIdentityM(root, 0)
        Matrix.translateM(root, 0, x, 0f, z)
        Matrix.rotateM(root, 0, yaw + bodyTurn, 0f, 1f, 0f)
        val hv = VrHero.values()[h]
        drawMesh(54 + h, whiteTex, root) { VrCharacters.splitHead(hv, VrCharacters.part(hv, VrCharacters.BODY, skin), false) }
        val neck = root.copyOf()
        Matrix.translateM(neck, 0, 0f, 1.5f, 0f)
        Matrix.rotateM(neck, 0, headTurn[look] - bodyTurn, 0f, 1f, 0f)
        Matrix.rotateM(neck, 0, if (talking) 3f * sin(sec * 5f) else 0f, 1f, 0f, 0f)
        Matrix.translateM(neck, 0, 0f, -1.5f, 0f)
        drawMesh(48 + h, whiteTex, neck) { VrCharacters.splitHead(hv, VrCharacters.part(hv, VrCharacters.BODY, skin), true) }
        mesh(VrCharacters.FACE, neck)
        if (level > 0.06f) {   // دهان به اندازهٔ بلندیِ صدا باز می‌شود
            val mouth = neck.copyOf()
            Matrix.translateM(mouth, 0, 0f, 1.66f + hv.mouthY, VrCharacters.faceZ(hv, 0f, hv.mouthY) - 0.001f)
            Matrix.scaleM(mouth, 0, 0.8f + 0.3f * level, 0.15f + 1.1f * level, 1f)
            drawMesh(53, whiteTex, mouth) { VrCharacters.mouthMesh() }
        }
        for (side in floatArrayOf(-1f, 1f)) {
            for ((upper, lower, at) in listOf(Triple(VrCharacters.THIGH, VrCharacters.SHIN, floatArrayOf(side * 0.095f, 0.91f, 0.43f)),
                Triple(VrCharacters.ARM, VrCharacters.FOREARM, floatArrayOf(side * 0.27f, 1.4f, 0.29f)))) {
                val m = root.copyOf()
                val arm = upper == VrCharacters.ARM
                val breath = sin((SystemClock.uptimeMillis() % 4000L) / 4000f * 6.2832f + h)
                Matrix.translateM(m, 0, at[0], at[1] + if (arm) 0.004f * breath else 0f, 0f)
                Matrix.rotateM(m, 0, side * (if (arm) 7f + breath else 2f), 0f, 0f, 1f)
                mesh(upper, m)
                Matrix.translateM(m, 0, 0f, -at[2], 0f)
                if (arm) {
                    Matrix.rotateM(m, 0, -side * 3f, 0f, 0f, 1f)
                    Matrix.rotateM(m, 0, if (talking && side > 0f) 60f + 20f * sin(sec * 2.5f) else 14f, 1f, 0f, 0f)
                }
                mesh(lower, m)
            }
        }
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
        GLES20.glUniform1f(sGamma, outGamma)
        GLES20.glUniform3fv(sLights, 8, lightArr, 0)
        fireArr.fill(0f)
        if (!builtRuined && !lowGraphics) fireSpots().take(4).forEachIndexed { i, p ->
            fireArr[i * 4] = p[0]; fireArr[i * 4 + 1] = p[1] + 0.3f; fireArr[i * 4 + 2] = p[2]; fireArr[i * 4 + 3] = 1.6f
        }
        GLES20.glUniform4fv(sFire, 4, fireArr, 0)
        GLES20.glUniform1f(sRuin, builtRuin)
        GLES20.glUniform1f(sNature, if (lowGraphics) 0f else 1f)
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        val day = if (!liveClock) floatArrayOf(1f, 1f, 1f) else when (hour) {
            in 5..9 -> floatArrayOf(1f, 0.9f, 0.82f)
            in 10..15 -> floatArrayOf(1.1f, 1.07f, 1f)
            in 16..19 -> floatArrayOf(1.08f, 0.78f, 0.6f)
            else -> floatArrayOf(0.5f, 0.58f, 0.85f)
        }
        GLES20.glUniform3f(sDay, day[0], day[1], day[2])
        GLES20.glUniform1i(sTex, 0)
        val th = builtTheme ?: theme
        GLES20.glUniform3f(sAmbient, env.ambient[0], env.ambient[1], env.ambient[2])
        GLES20.glUniform3f(sLightCol, env.light[0], env.light[1], env.light[2])
        GLES20.glUniform1f(sLightGain, env.gain)
        GLES20.glUniform3f(sFogCol, env.fog[0], env.fog[1], env.fog[2])
        GLES20.glUniform1f(sFogDist, env.fogDist)
        if (builtRuined) {   // امروز همیشه زیر آفتاب است
            GLES20.glUniform3f(sAmbient, 0.66f, 0.63f, 0.57f)
            GLES20.glUniform3f(sFogCol, 0.72f, 0.80f, 0.90f)
            GLES20.glUniform1f(sFogDist, 70f)
            GLES20.glUniform3f(sDay, 1.08f, 1.04f, 0.96f)
        }

        // هندسهٔ ایستا (مختصات جهانی؛ ماتریس مدل = یکه)
        setModel(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f)
        setLook(1f, 1f, 1f, 1f, 0f, false)
        drawBatch(stoneBatch, stoneTex)
        drawBatch(woodBatch, woodTex)
        drawBatch(plainBatch, whiteTex)
        if (!builtRuined) drawSwayers(t)
        // آسمان (شب ستاره‌ای / روز / سقف غار): بدون نورپردازی، رنگ از رأس‌ها
        if (builtRuined) setLook(1f, 1f, 1f, 1f, 0f, true) else setLook(env.sky[0], env.sky[1], env.sky[2], 1f, 0f, true)
        drawBatch(skyBatch, whiteTex)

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

        // بلورهای تعاملی (تم، آب‌وهوا، بازی، راهنمای صوتی): چرخان و شناور روی پایه‌ها
        val ob = orbBatch
        if (orbsActive() && ob != null && ob.count > 0) {
            for (i in 0 until VrHallLayout.ORB_COUNT) {
                val o = VrHallLayout.orbs[i]
                val sc = if (focusCode == VrPick.CODE_ORB + i) 1.18f else 1f
                Matrix.setIdentityM(model, 0)
                Matrix.translateM(model, 0, o[0], o[1] + 0.06f * sin(t * 1.6f + i), o[2])
                Matrix.rotateM(model, 0, (t * 40f + i * 60f) % 360f, 0f, 1f, 0f)
                Matrix.scaleM(model, 0, sc, sc, sc)
                GLES20.glUniformMatrix4fv(sModel, 1, false, model, 0)
                val oc = orbRgb(i, th)
                setLook(rgbF(oc, 0), rgbF(oc, 1), rgbF(oc, 2), 1f, 0.95f, false)
                drawBatch(ob, whiteTex)
            }
            bindSceneVbo(quadVbo)
        }

        if (art.size > 7 && builtTheme == VrTheme.PERSEPOLIS && !builtRuined) {
            drawMesh(30, artTexture(5)) { VrCharacters.cylinderMesh() }
            drawMesh(31, artTexture(6)) { VrCharacters.wallMesh() }
            bindSceneVbo(quadVbo)
        }
        if (art.size > 7) {
            if (!builtRuined) VrCharacters.STATUES.forEachIndexed { i, p ->
                // فقط تندیس‌های نزدیک رسم می‌شوند تا روانی حفظ شود
                if (abs(p[1] - posZ) < 9f) drawStatue(i, p[0], p[1])
            }
            VrCharacters.TABLETS.forEachIndexed { i, p ->
                if (found and (1 shl i) == 0) {
                    val m = FloatArray(16)
                    Matrix.setIdentityM(m, 0)
                    Matrix.translateM(m, 0, p[0], 0.02f, p[1])
                    Matrix.rotateM(m, 0, t * 50f, 0f, 1f, 0f)
                    drawMesh(32, whiteTex, m) { VrCharacters.tabletMesh() }
                }
            }
            bindSceneVbo(quadVbo)
        }
        if (art.size > 7) {
            if (guideOn) drawStatue(if (hero == 0) 1 else 0, guideX, guideZ, guideYaw)
            drawMesh(34, whiteTex) { VrCharacters.gateMesh() }
            val s = season
            if (s == 1 || s == 2) {
                drawMesh(34 + s, whiteTex) { VrFeast.mesh(s) }
                drawMesh(44 + s, artTexture(6 + s)) { VrFeast.book(s) }
            }
            if (!builtRuined) {   // آلبوم عکس روی قفسهٔ کتاب‌ها
                drawMesh(47, artTexture(9)) { VrCharacters.albumMesh() }
            }
            if (chest) drawMesh(43, whiteTex) { VrCharacters.chestMesh() }
            if (festival) drawMesh(61, whiteTex) { VrCharacters.torchPole() }
            if (builtTheme == VrTheme.PERSEPOLIS && !builtRuined) drawWalkers()
            if (System.currentTimeMillis() - peerSeen < 3000) drawStatue(peerHero, peerX, peerZ, peerYaw)
            bindSceneVbo(quadVbo)
        }
        // کاراکتر تاریخی (در نماهای بیرونی؛ در VR گوشی فقط نمای اکشن)
        if (art.size > 7 && cameraMode != 0) drawHero(base)

        // ───── شفاف‌ها (بدون نوشتن عمق) ─────
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glDepthMask(false)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        // نشان فروهر (دو حرف فونت برنامه) بالای لوح بزرگ و بالای در خروج، فقط در تم تخت جمشید
        if (th == VrTheme.PERSEPOLIS && !builtRuined) {
            for (k in 0..1) {
                val tex = sigilTex[k]
                if (tex == 0) continue
                val s = VrHallLayout.slots[if (k == 0) VrHallLayout.SLOT_GRAND else VrHallLayout.SLOT_EXIT]
                val w = if (k == 0) 3.6f else 1.8f
                val h = w / 2f
                val cy = s.cy + s.h / 2f + 0.12f + h / 2f
                bindTexture(tex)
                setLook(1f, 1f, 1f, 1f, 0.5f, false)
                setModel(s.rx * w, 0f, s.rz * w, 0f, h, 0f, s.nx, 0f, s.nz, s.cx + s.nx * 0.03f, cy, s.cz + s.nz * 0.03f)
                drawUnitQuad()
            }
        }

        if (!builtRuined) drawFires(t)

        // هالهٔ طلایی دور لوحِ زیر نگاه یا لوحِ انتخاب‌شده
        bindTexture(whiteTex)
        for (s in VrHallLayout.slots) {
            if (!present(s.index) || s.index == VrHallLayout.SLOT_GRAND) continue
            val focused = focusCode == s.index
            val selected = selectedSlot == s.index
            val hinted = hintSlot == s.index
            if (!focused && !selected && !hinted) continue
            val a = if (focused) 0.5f + 0.2f * sin(t * 6f) else if (hinted) 0.35f + 0.3f * sin(t * 7f) else 0.35f
            if (hinted && !focused) setLook(0.45f, 1f, 0.55f, a, 0f, true) else setLook(1f, 0.78f, 0.3f, a, 0f, true)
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
            setModel(size, 0f, 0f, 0f, 0f, -size, 0f, 1f, 0f, w.x, 0.07f, w.z)
            drawUnitQuad()
        }

        // هدف «نگاه به کف»: حلقه روی نقطه‌ای که با نگاه ثابت به آن می‌روید
        if (floorValid && focusCode == VrPick.CODE_FLOOR) {
            val ps = 0.9f + 0.05f * sin(t * 5f)
            setLook(1f, 0.9f, 0.55f, 0.85f, 0f, true)
            setModel(ps, 0f, 0f, 0f, 0f, -ps, 0f, 1f, 0f, floorX, 0.075f, floorZ)
            drawUnitQuad()
        }

        // کارت ترجمه زیر لوح انتخاب‌شده (با دو دکمهٔ بلندگو و دست‌خط)
        val cs = cardSlot
        if (cardTex != 0 && cs in 0 until VrHallLayout.TEXT_SLOTS && present(cs)) {
            val s = VrHallLayout.slots[cs]
            val tilt = VrCard.TILT
            val cw = VrCard.WORLD_W; val ch = VrCard.WORLD_H
            val ux = -s.nx * sin(tilt); val uz = -s.nz * sin(tilt)
            val nxT = s.nx * cos(tilt); val nzT = s.nz * cos(tilt)
            val cc = VrCard.center(s)
            bindTexture(cardTex)
            setLook(1f, 1f, 1f, 1f, 1f, true)
            setModel(
                s.rx * cw, 0f, s.rz * cw,
                ux * ch, cos(tilt) * ch, uz * ch,
                nxT, sin(tilt), nzT,
                cc[0], cc[1], cc[2]
            )
            drawUnitQuad()

            // هالهٔ دکمه‌ای که زیر نگاه/اشاره‌گر است
            val fb = focusCode - VrPick.CODE_CARD
            if (fb in 0 until VrCard.BTN_COUNT) {
                val k = cw / VrCard.TEX_W            // متر بر پیکسل بافت
                val lx = (VrCard.buttonCx(fb) - VrCard.TEX_W / 2f) * k
                val ly = (VrCard.TEX_H / 2f - VrCard.BTN_CY) * ch / VrCard.TEX_H
                val d = (VrCard.BTN_RADIUS * 2f + 26f) * k
                val a = 0.55f + 0.2f * sin(t * 7f)
                bindTexture(glowTex)
                setLook(1f, 0.85f, 0.4f, a, 1f, true)
                setModel(
                    s.rx * d, 0f, s.rz * d,
                    ux * d, cos(tilt) * d, uz * d,
                    nxT, sin(tilt), nzT,
                    cc[0] + s.rx * lx + ux * ly + nxT * 0.01f,
                    cc[1] + cos(tilt) * ly + sin(tilt) * 0.01f,
                    cc[2] + s.rz * lx + uz * ly + nzT * 0.01f
                )
                drawUnitQuad()
            }
        }

        drawSkyBody(t, th)
        drawOrbLabels()

        // شعلهٔ مشعل‌ها (افزایشی)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE)
        bindTexture(glowTex)
        var rx = view[0]; var rz = view[8]
        val rl = max(1e-4f, sqrt(rx * rx + rz * rz))
        rx /= rl; rz /= rl
        if (!builtRuined) for (i in VrHallLayout.lights.indices) {
            val l = VrHallLayout.lights[i]
            val gu = env.gust
            val fl = 0.26f + 0.05f * sin(t * 11f + i * 1.9f) + 0.03f * sin(t * 17f + i) +
                gu * (0.05f * sin(t * 23f + i * 3.1f) + 0.03f)
            val sway = gu * 0.08f * sin(t * 6f + i * 1.3f)       // باد شعله را کج می‌کند
            setLook(1f, 1f, 1f, 0.95f, 0f, true)
            setModel(rx * fl, 0f, rz * fl, 0f, fl * 1.5f, 0f, 0f, 0f, 1f, l[0] + sway, l[1] + 0.1f, l[2])
            drawUnitQuad()
            val halo = 1.5f + 0.15f * sin(t * 5f + i)
            setLook(1f, 0.7f, 0.4f, 0.16f, 0f, true)
            setModel(rx * halo, 0f, rz * halo, 0f, halo, 0f, 0f, 0f, 1f, l[0], l[1] + 0.1f, l[2])
            drawUnitQuad()
        }

        // چلچراغ و هالهٔ بلورها
        run {
            val cy = VrHallLayout.CHANDELIER_Y + 0.2f
            if (!builtRuined) for (k in 0 until 8) {
                val a = (PI / 4.0 * k).toFloat()
                val fl = 0.2f + 0.04f * sin(t * 9f + k * 1.7f) + 0.02f * sin(t * 15f + k)
                setLook(1f, 1f, 1f, 0.95f, 0f, true)
                chIn[0] = VrHallLayout.CHANDELIER_R * cos(a); chIn[1] = cy; chIn[2] = VrHallLayout.CHANDELIER_R * sin(a); chIn[3] = 1f
                Matrix.multiplyMV(chOut, 0, chM, 0, chIn, 0)
                setModel(rx * fl, 0f, rz * fl, 0f, fl * 1.4f, 0f, 0f, 0f, 1f, chOut[0], chOut[1], chOut[2])
                drawUnitQuad()
            }
            bindTexture(dotTex)
            if (orbsActive()) for (i in 0 until VrHallLayout.ORB_COUNT) {
                val o = VrHallLayout.orbs[i]
                val oc = orbRgb(i, th)
                val halo = 1.1f + 0.1f * sin(t * 2f + i)
                setLook(rgbF(oc, 0), rgbF(oc, 1), rgbF(oc, 2), if (focusCode == VrPick.CODE_ORB + i) 0.55f else 0.3f, 0f, true)
                setModel(view[0] * halo, view[4] * halo, view[8] * halo, view[1] * halo, view[5] * halo, view[9] * halo, 0f, 0f, 1f,
                    o[0], o[1] + 0.06f * sin(t * 1.6f + i), o[2])
                drawUnitQuad()
            }
        }

        // ذره‌های شناور تم، ستاره‌های شب (تم‌های با آسمان)، آب‌وهوا و تابلو/نقشه
        drawParticleSet(th.particle, th.particleCount, th.particleColor, 1f, t)
        if (th.ceiling == VrCeiling.SKY && th.particle != VrParticleKind.STAR && env.night > 0.35f) {
            drawParticleSet(VrParticleKind.STAR, 50, 0xDCE8FF, ((env.night - 0.35f) / 0.65f).coerceIn(0f, 1f) * 0.9f, t)
        }
        drawWeather(t, th)
        if (festival) drawNightLights(t)
        drawLightningBolt(th)
        if (!builtRuined) drawSunShafts(t, th)
        drawHud(t)

        if (xrActive) {
            drawXrOverlay(t, e)
        } else {
            // نشانگر نگاه (در فضای چشم، روی عمق ثابت ۲ متر)
            GLES20.glDisable(GLES20.GL_DEPTH_TEST)
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            GLES20.glUseProgram(retProg)
            GLES20.glUniformMatrix4fv(rVP, 1, false, proj, 0)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, quadVbo)
            attrib(rPos, 3, 0, STRIDE)
            attrib(rUv, 2, 24, STRIDE)
            val showCenter = vrMode || mouseCaptured || input.hoverX < 0f
            val s = (if (vrMode) 0.2f else 0.1f) * (if (mouseCaptured && !vrMode) cursorScale else 1f)
            model[0] = s; model[1] = 0f; model[2] = 0f; model[3] = 0f
            model[4] = 0f; model[5] = s; model[6] = 0f; model[7] = 0f
            model[8] = 0f; model[9] = 0f; model[10] = 1f; model[11] = 0f
            model[12] = -eyeOffset; model[13] = 0f; model[14] = -2f; model[15] = 1f
            GLES20.glUniformMatrix4fv(rModel, 1, false, model, 0)
            val over = focusCode >= 0
            GLES20.glUniform1f(rProgress, if (vrMode) dwell.progress else 0f)
            val custom = mouseCaptured && !vrMode
            GLES20.glUniform1f(rStyle, if (custom) cursorStyle else 0f)
            if (autoWalk) GLES20.glUniform4f(rColor, 0.45f, 1f, 0.55f, 0.95f)
            else if (custom) GLES20.glUniform4f(rColor, cursorRgb[0], cursorRgb[1], cursorRgb[2], if (over) 1f else 0.85f)
            else GLES20.glUniform4f(rColor, 1f, 0.8f, 0.25f, if (over) 0.95f else 0.55f)
            if (showCenter) drawUnitQuad()

        }

        GLES20.glDepthMask(true)
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
    }

    /** پرچم‌ها و چلچراغ که با باد تاب می‌خورند (لولا در لبهٔ بالا/سقف). */
    private fun drawSwayers(t: Float) {
        val g = env.gust
        setLook(1f, 1f, 1f, 1f, 0f, false)
        val bb = bannerBatch
        if (bb != null && bb.count > 0) {
            for (k in 0..6) for (si in 0..1) {
                val x = if (si == 0) -5.4f else 5.4f
                val z = -12.6f + 4.2f * k
                val ang = (3f + 11f * g) * sin(t * (1.6f + 0.9f * g) + k * 1.3f + si * 2.1f)
                Matrix.setIdentityM(model, 0)
                Matrix.translateM(model, 0, x, 5.66f, z)
                Matrix.rotateM(model, 0, ang, 1f, 0f, 0f)
                GLES20.glUniformMatrix4fv(sModel, 1, false, model, 0)
                drawBatch(bb, whiteTex)
            }
        }
        val ax = (1.2f + 5f * g) * sin(t * 0.9f)
        val az = (1.0f + 4f * g) * sin(t * 0.7f + 1.1f)
        Matrix.setIdentityM(chM, 0)
        Matrix.translateM(chM, 0, 0f, VrHallLayout.HEIGHT, 0f)
        Matrix.rotateM(chM, 0, ax, 1f, 0f, 0f)
        Matrix.rotateM(chM, 0, az, 0f, 0f, 1f)
        Matrix.translateM(chM, 0, 0f, -VrHallLayout.HEIGHT, 0f)
        System.arraycopy(chM, 0, model, 0, 16)
        GLES20.glUniformMatrix4fv(sModel, 1, false, model, 0)
        drawBatch(chandBatch, whiteTex)
        setModel(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f)
    }

    /** پرتوهای نور خورشید میان ستون‌های تخت جمشید (روز و غروب، هوای صاف یا بادی). */
    private fun drawSunShafts(t: Float, th: VrTheme) {
        if (th != VrTheme.PERSEPOLIS || dotTex == 0) return
        if (weather != VrWeather.CLEAR && weather != VrWeather.WIND) return
        val day = 1f - env.night
        if (day < 0.15f) return
        val dusk = VrEnvMath.duskK(dayPhase())
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE)
        bindTexture(dotTex)
        var rx = view[0]; var rz = view[8]
        val rl = max(1e-4f, sqrt(rx * rx + rz * rz))
        rx /= rl; rz /= rl
        for (side in 0..1) for (k in 0..5) {
            val x = (if (side == 0) -1f else 1f) * (3.4f + 0.4f * sin(k * 1.7f))
            val z = -10.5f + 4.2f * k + 2.1f
            val a = 0.11f * day * (0.6f + 0.4f * sin(t * 0.8f + k + side * 2f))
            setLook(1f, 0.86f - 0.22f * dusk, 0.62f - 0.34f * dusk, a, 0f, true)
            setModel(rx * 0.9f, 0f, rz * 0.9f, 0f, VrHallLayout.HEIGHT, 0f, 0f, 0f, 1f, x, VrHallLayout.HEIGHT / 2f, z)
            drawUnitQuad()
        }
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
    }

    private fun drawParticleSet(kind: VrParticleKind, count: Int, color: Int, alphaMul: Float, t: Float) {
        val n = minOf(count, VrParticles.MAX)
        if (n <= 0 || dotTex == 0 || alphaMul <= 0.01f) return
        VrParticles.fill(kind, n, t, pBuf)
        val rx = view[0]; val ry = view[4]; val rz = view[8]   // راستِ دوربین
        val ux = view[1]; val uy = view[5]; val uz = view[9]   // بالای دوربین
        val pr = rgbF(color, 0); val pg = rgbF(color, 1); val pb = rgbF(color, 2)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE)
        bindTexture(dotTex)
        for (i in 0 until n) {
            val o = i * VrParticles.FLOATS
            val sz = pBuf[o + 3]
            setLook(pr, pg, pb, pBuf[o + 4] * alphaMul, 0f, true)
            setModel(rx * sz, ry * sz, rz * sz, ux * sz, uy * sz, uz * sz, 0f, 0f, 1f, pBuf[o], pBuf[o + 1], pBuf[o + 2])
            drawUnitQuad()
        }
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
    }

    /**
     * صاعقهٔ «رعد و برق»: خطی شکسته از آسمان بالای تالار (فقط تم‌های با آسمان باز)، با هالهٔ آبی‌سفید.
     * شکلش از شناسهٔ برق می‌آید، پس هر برق شکل خودش را دارد و دوتایی‌ها یک مسیر را تکرار می‌کنند.
     */
    private fun drawLightningBolt(th: VrTheme) {
        if (weather != VrWeather.THUNDER || th.ceiling != VrCeiling.SKY || dotTex == 0) return
        val flash = env.flash
        val seed = env.strikeSeed
        if (flash < 0.03f || seed < 0) return
        val top = VrHallLayout.HEIGHT - 0.08f
        val len = 3.4f
        val z = (VrParticles.hash(seed, 51) * 2f - 1f) * 10f
        var px = (VrParticles.hash(seed, 50) * 2f - 1f) * 6.2f
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE)
        bindTexture(dotTex)
        val rx = view[0]; val ry = view[4]; val rz = view[8]
        val ux = view[1]; val uy = view[5]; val uz = view[9]
        val n = 26
        for (i in 0 until n) {
            val k = i / (n - 1).toFloat()
            val y = top - k * len
            px += (VrParticles.hash(seed, 60 + i) - 0.5f) * 0.55f
            val core = 0.11f * (1f - 0.5f * k)
            val g = core * 5f
            setLook(0.7f, 0.8f, 1f, flash * 0.35f, 0f, true)
            setModel(rx * g, ry * g, rz * g, ux * g, uy * g, uz * g, 0f, 0f, 1f, px, y, z)
            drawUnitQuad()
            setLook(1f, 1f, 1f, flash, 0f, true)
            setModel(rx * core, ry * core, rz * core, ux * core, uy * core, uz * core, 0f, 0f, 1f, px, y, z)
            drawUnitQuad()
            // شاخهٔ کوچک کنار صاعقه
            if (i % 7 == 3) {
                val dir = if (VrParticles.hash(seed, 90 + i) > 0.5f) 1f else -1f
                for (j in 1..4) {
                    val c2 = core * 0.6f
                    setLook(0.9f, 0.95f, 1f, flash * 0.7f, 0f, true)
                    setModel(rx * c2, ry * c2, rz * c2, ux * c2, uy * c2, uz * c2, 0f, 0f, 1f, px + dir * j * 0.22f, y - j * 0.2f, z)
                    drawUnitQuad()
                }
            }
        }
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
    }

    /** باران/برف (فقط زیر سقف باز). زیر سقف چوبی فقط تاریکی و رعد در روشنایی دیده می‌شود. */
    private fun drawWalkers() {
        val sec = (SystemClock.uptimeMillis() % 600000L) / 1000f
        val colors = intArrayOf(0x8A6A3C, 0x2E5E4E, 0x7A2E3A)
        val now = SystemClock.uptimeMillis()
        val dt = if (now - walkAt > 12L) ((now - walkAt) / 1000f).coerceAtMost(0.1f) else 0f   // دو چشم یک فریم‌اند
        if (dt > 0f) walkAt = now
        for (i in 0 until crowd) {
            val w = VrCharacters.walker(i, walkSec[i])
            val dx = posX - w[0]; val dz = posZ - w[1]
            val near = dx * dx + dz * dz < 4f
            if (!near) walkSec[i] += dt
            bow[i] += ((if (near) 1f else 0f) - bow[i]) * (dt * 4f).coerceAtMost(1f)
            val step = if (near) 0f else sin(walkSec[i] * 4f + i)
            val root = FloatArray(16)
            Matrix.setIdentityM(root, 0)
            Matrix.translateM(root, 0, w[0], abs(step) * 0.025f, w[1])
            Matrix.rotateM(root, 0, if (near) Math.toDegrees(atan2(-dx, -dz).toDouble()).toFloat() else w[2], 0f, 1f, 0f)
            val kind = i % 3
            val upper = root.copyOf()   // تعظیم از کمر
            Matrix.translateM(upper, 0, 0f, 0.94f, 0f)
            Matrix.rotateM(upper, 0, -24f * bow[i] * (0.75f + 0.25f * sin(sec * 2f + i)), 1f, 0f, 0f)
            Matrix.translateM(upper, 0, 0f, -0.94f, 0f)
            drawMesh(if (kind == 0) 59 else 61 + kind, whiteTex, upper) { VrCharacters.walkerMesh(colors[kind], kind) }
            for (side in floatArrayOf(-1f, 1f)) {
                val leg = root.copyOf()
                Matrix.translateM(leg, 0, side * 0.09f, 0.94f, 0f)
                Matrix.rotateM(leg, 0, side * 20f * step, 1f, 0f, 0f)
                drawMesh(60, whiteTex, leg) { VrCharacters.walkerLeg() }
            }
            if (kind == 0) {
                val arm = upper.copyOf()
                Matrix.translateM(arm, 0, -0.245f, 1.38f, 0f)
                Matrix.rotateM(arm, 0, -5f, 0f, 0f, 1f)
                Matrix.rotateM(arm, 0, 22f * step, 1f, 0f, 0f)
                drawMesh(64, whiteTex, arm) { VrCharacters.walkerArm(colors[0]) }
            }
        }
    }

    private fun fireSpots(): List<FloatArray> {
        val spots = ArrayList<FloatArray>()
        for (l in VrHallLayout.lights) if (l[1] <= 2f) spots.add(floatArrayOf(l[0], 1.23f, l[2]))
        if (builtTheme == VrTheme.PERSEPOLIS) for (a in VrCharacters.ALTARS) spots.add(floatArrayOf(a[0], 1.27f, a[1]))
        return spots
    }

    /** آتش زنده: زبانه‌های سه‌بعدی که جدا از هم می‌لرزند و می‌پیچند، جرقه‌ها و هالهٔ نور. */
    private fun drawFires(t: Float) {
        val spots = fireSpots()
        val tongue = fire ?: upload(VrFire.tongue()).also { fire = it }
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE)
        bindTexture(whiteTex)
        bindSceneVbo(tongue.vbo)
        val f = FloatArray(VrFire.SIZE)
        spots.forEachIndexed { s, p ->
            for (i in 0 until if (lowGraphics) 5 else VrFire.TONGUES) {
                VrFire.pose(i, t + s * 1.7f, env.gust, f)
                setLook(1f, 1f, 1f, f[6], 0f, true)
                val c = cos(f[7]); val n = sin(f[7])
                setModel(c * f[2], 0f, n * f[2], f[4], f[3], f[5], -n * f[2], 0f, c * f[2], p[0] + f[0], p[1], p[2] + f[1])
                GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, tongue.count)
            }
        }
        if (dotTex != 0) {
            bindSceneVbo(quadVbo)
            bindTexture(dotTex)
            fun dot(x: Float, y: Float, z: Float, s: Float, g: Float, a: Float) {
                setLook(1f, g, 0.12f, a, 0f, true)
                setModel(view[0] * s, view[4] * s, view[8] * s, view[1] * s, view[5] * s, view[9] * s, 0f, 0f, 1f, x, y, z)
                drawUnitQuad()
            }
            spots.forEachIndexed { s, p ->
                dot(p[0], p[1] + 0.2f, p[2], 1.3f + 0.1f * sin(t * 11f + s) * sin(t * 6.3f), 0.45f, 0.2f)
                for (i in 0 until if (lowGraphics) 0 else 8) {   // جرقه‌ها
                    val k = (t * (0.55f + i * 0.06f) + i * 0.137f + s * 0.31f) % 1f
                    dot(p[0] + 0.14f * sin(i * 2.4f + k * 5f), p[1] + 0.25f + k * 1.1f, p[2] + 0.14f * cos(i * 1.9f + k * 4f),
                        0.035f * (1f - k), 0.7f, 1f - k)
                }
            }
        }
        bindSceneVbo(quadVbo)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
    }

    /** ستاره‌ها و شعلهٔ لرزان مشعل‌ها در شب تخت جمشید. */
    private fun drawNightLights(t: Float) {
        if (dotTex == 0) return
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE)
        bindTexture(dotTex)
        fun dot(x: Float, y: Float, z: Float, s: Float, r: Float, g: Float, b: Float, a: Float) {
            setLook(r, g, b, a, 0f, true)
            setModel(view[0] * s, view[4] * s, view[8] * s, view[1] * s, view[5] * s, view[9] * s, 0f, 0f, 1f, x, y, z)
            drawUnitQuad()
        }
        for (i in 0 until 70) {
            val twinkle = 0.6f + 0.4f * sin(t * 2f + i * 1.9f)
            dot((i * 37 % 61) - 30f, 9f + (i * 13 % 17), (i * 53 % 67) - 33f, 0.16f, 0.9f, 0.93f, 1f, twinkle)
        }
        var k = 0
        for (x in floatArrayOf(-7.3f, 7.3f)) for (z in floatArrayOf(-8f, 0f, 8f)) {
            val f = 1f + 0.18f * sin(t * 13f + k) * sin(t * 7f + k * 2)
            dot(x, 2.68f, z, 0.35f * f, 1f, 0.65f, 0.2f, 0.95f)
            dot(x, 2.6f, z, 2.2f * f, 1f, 0.45f, 0.1f, 0.22f)
            k++
        }
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
    }

    private fun drawWeather(t: Float, th: VrTheme) {
        val w = weather
        val sky = th.ceiling == VrCeiling.SKY
        when (w) {
            VrWeather.RAIN, VrWeather.STORM, VrWeather.THUNDER, VrWeather.SNOW,
            VrWeather.WIND, VrWeather.SANDSTORM -> {}
            VrWeather.FOG -> {}
            else -> return
        }
        if (dotTex == 0 || w == VrWeather.FOG) return
        if (w == VrWeather.WIND || w == VrWeather.SANDSTORM) {
            drawWindParticles(t, w, !sky)
            return
        }
        val n = 80
        VrEnvMath.weatherFill(w, n, t, wBuf)
        if (w == VrWeather.SNOW) {
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE)
            bindTexture(dotTex)
            for (i in 0 until n) {
                val o = i * VrParticles.FLOATS
                val sz = wBuf[o + 3]
                setLook(0.95f, 0.97f, 1f, wBuf[o + 4], 0f, true)
                setModel(view[0] * sz, view[4] * sz, view[8] * sz, view[1] * sz, view[5] * sz, view[9] * sz, 0f, 0f, 1f,
                    wBuf[o], wBuf[o + 1], wBuf[o + 2])
                drawUnitQuad()
            }
        } else {
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            bindTexture(whiteTex)
            var rx = view[0]; var rz = view[8]
            val rl = max(1e-4f, sqrt(rx * rx + rz * rz))
            rx /= rl; rz /= rl
            for (i in 0 until n) {
                val o = i * VrParticles.FLOATS
                setLook(0.7f, 0.8f, 1f, wBuf[o + 4], 0f, true)
                setModel(rx * 0.012f, 0f, rz * 0.012f, 0f, wBuf[o + 3], 0f, 0f, 0f, 1f, wBuf[o], wBuf[o + 1], wBuf[o + 2])
                drawUnitQuad()
            }
        }
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
    }

    /**
     * باد و طوفان شن: ذره‌هایی که از چپ به راست در تالار می‌دوند (باد: رگه‌های کشیده؛ شن: دانه‌های ریز).
     * شدتشان از همان تندبادی می‌آید که صدا هم می‌خواند. زیر سقف چوبی کمی کم‌تراکم‌ترند.
     */
    private fun drawWindParticles(t: Float, w: VrWeather, covered: Boolean) {
        val sand = w == VrWeather.SANDSTORM
        val full = if (sand) 90 else 48
        val count = if (covered) (full * 0.7f).toInt() else full
        VrEnvMath.weatherFill(w, count, t, wBuf)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        bindTexture(dotTex)
        val rx = view[0]; val ry = view[4]; val rz = view[8]   // راستِ دوربین
        val ux = view[1]; val uy = view[5]; val uz = view[9]   // بالای دوربین
        val cr = if (sand) 0.86f else 0.92f
        val cg = if (sand) 0.68f else 0.93f
        val cb = if (sand) 0.42f else 0.86f
        for (i in 0 until count) {
            val o = i * VrParticles.FLOATS
            val sz = wBuf[o + 3]
            val sx = if (sand) sz * 2.2f else sz * 3.2f      // کشیدگی در جهت باد
            val sy = if (sand) sz else sz * 0.35f
            setLook(cr, cg, cb, wBuf[o + 4], 0f, true)
            setModel(rx * sx, ry * sx, rz * sx, ux * sy, uy * sy, uz * sy, 0f, 0f, 1f, wBuf[o], wBuf[o + 1], wBuf[o + 2])
            drawUnitQuad()
        }
    }

    /** خورشید و ماه روی سقف آسمانی؛ مسیرشان از چرخهٔ شبانه‌روز می‌آید. */
    private fun drawSkyBody(t: Float, th: VrTheme) {
        if (th.ceiling != VrCeiling.SKY || dotTex == 0) return
        val phase = dayPhase()
        val elev = VrEnvMath.elevation(phase)
        val dim = if (weather == VrWeather.CLEAR || weather == VrWeather.SNOW) 1f else 0.35f
        val sx = 6.5f * sin(2.0 * PI * (phase - 0.5)).toFloat()
        bindTexture(dotTex)
        val sunA = ((elev + 0.1f) / 0.3f).coerceIn(0f, 1f) * dim
        if (sunA > 0.02f) {
            setLook(1f, 0.85f, 0.5f, sunA, 0f, true)
            setModel(1.5f, 0f, 0f, 0f, 0f, 1.5f, 0f, 1f, 0f, sx, VrHallLayout.HEIGHT - 0.06f, -2f)
            drawUnitQuad()
        }
        val moonA = ((0.1f - elev) / 0.3f).coerceIn(0f, 1f) * dim
        if (moonA > 0.02f) {
            setLook(0.85f, 0.9f, 1f, moonA, 0f, true)
            setModel(1.0f, 0f, 0f, 0f, 0f, 1.0f, 0f, 1f, 0f, -sx, VrHallLayout.HEIGHT - 0.06f, 3f)
            drawUnitQuad()
        }
    }

    /** برچسب شناور بالای هر بلور (نام و وضعیتش). */
    private fun drawOrbLabels() {
        if (!orbsActive()) return
        var rx = view[0]; var rz = view[8]
        val rl = max(1e-4f, sqrt(rx * rx + rz * rz))
        rx /= rl; rz /= rl
        for (i in 0 until VrHallLayout.ORB_COUNT) {
            val tex = labelTex[i]
            if (tex == 0) continue
            // برچسب فقط وقتی نشان داده می‌شود که به بلور نگاه/اشاره می‌کنید؛ همیشه روی ستون و دیوار نمی‌ماند
            if (focusCode != VrPick.CODE_ORB + i) continue
            val o = VrHallLayout.orbs[i]
            bindTexture(tex)
            setLook(1f, 1f, 1f, 1f, 0f, true)
            setModel(rx * 1.2f, 0f, rz * 1.2f, 0f, 0.3f, 0f, 0f, 0f, 1f, o[0], o[1] + 0.78f, o[2])
            drawUnitQuad()
        }
    }

    /**
     * تابلوی پیام/بازی (بالا) و نقشهٔ کوچک (پایین چپ) جلوی بیننده؛ بدون آزمون عمق تا پشت دیوار نروند.
     * نقشه: بالا = انتهای تالار (لوح بزرگ)؛ لوح‌ها = خط‌های کوچک (طلایی؛ دیده‌شده = سبز)، بلورها = نقطهٔ رنگی،
     * شما = نقطهٔ فیروزه‌ای با نقطهٔ سفید جهت نگاه.
     */
    private fun drawHud(t: Float) {
        val showHud = hudTex != 0 && SystemClock.uptimeMillis() < hudUntil
        // در نمایش عادی نقشه یک نمای ۲بعدی ثابت بالای صفحه است؛ این نقشهٔ شناور فقط برای عینک و OpenXR است
        val showMap = minimapOn && orbsActive()
        if ((!showHud && !showMap) || !hudAnchorValid) return
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        bindSceneVbo(quadVbo)
        val fx = hudFx; val fz = hudFz
        val rx = -fz; val rz = fx
        val cx = hudX + fx * 2.2f
        val cz = hudZ + fz * 2.2f
        if (showHud) {
            bindTexture(hudTex)
            setLook(1f, 1f, 1f, 1f, 0f, true)
            setModel(rx * 1.6f, 0f, rz * 1.6f, 0f, 0.8f, 0f, fx, 0f, fz, cx, hudY + 0.78f, cz)
            drawUnitQuad()
        }
        if (showMap) {
            val baseY = hudY + 0.42f
            val mapCx = -1.2f
            val s = 0.03125f
            fun put(mx: Float, my: Float, w: Float, h: Float) {
                setModel(rx * w, 0f, rz * w, 0f, h, 0f, 0f, 0f, 1f, cx + rx * mx, baseY + my, cz + rz * mx)
                drawUnitQuad()
            }
            bindTexture(whiteTex)
            setLook(1f, 0.85f, 0.45f, 0.5f, 0f, true); put(mapCx, 0f, 0.58f, 0.95f)
            setLook(0.02f, 0.02f, 0.05f, 0.62f, 0f, true); put(mapCx, 0f, 0.55f, 0.92f)
            for (i in 0 until VrHallLayout.TEXT_SLOTS) {
                if (!present(i)) continue
                val sl = VrHallLayout.slots[i]
                val visited = ((visitedMask shr i) and 1) == 1
                when {
                    hintSlot == i -> setLook(0.45f, 1f, 0.55f, 0.6f + 0.4f * sin(t * 7f), 0f, true)
                    selectedSlot == i -> setLook(1f, 1f, 1f, 1f, 0f, true)
                    visited -> setLook(0.4f, 1f, 0.5f, 0.95f, 0f, true)
                    else -> setLook(1f, 0.8f, 0.3f, 0.85f, 0f, true)
                }
                put(mapCx + sl.cx * s, -sl.cz * s, 0.022f, 0.06f)
            }
            setLook(1f, 0.8f, 0.3f, 0.85f, 0f, true)
            put(mapCx, 13.9f * s, 0.2f, 0.02f)
            bindTexture(dotTex)
            for (i in 0 until VrHallLayout.ORB_COUNT) {
                val o = VrHallLayout.orbs[i]
                val oc = orbRgb(i, builtTheme ?: theme)
                setLook(rgbF(oc, 0), rgbF(oc, 1), rgbF(oc, 2), 0.95f, 0f, true)
                put(mapCx + o[0] * s, -o[2] * s, 0.05f, 0.05f)
            }
            if (env.night < 0.5f) setLook(1f, 0.85f, 0.4f, 1f, 0f, true) else setLook(0.8f, 0.88f, 1f, 1f, 0f, true)
            put(mapCx + 0.2f, 0.41f, 0.06f, 0.06f)
            val px = mapCx + hudX * s
            val py = -hudZ * s
            setLook(0.3f, 0.9f, 1f, 1f, 0f, true); put(px, py, 0.07f, 0.07f)
            setLook(1f, 1f, 1f, 1f, 0f, true); put(px + fx * 0.05f, py - fz * 0.05f, 0.04f, 0.04f)
        }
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

    private fun upload(data: FloatArray): Batch =
        if (data.isEmpty()) Batch(0, 0) else Batch(uploadRaw(data), data.size / VrMeshBuilder.STRIDE_FLOATS)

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
        val bt = builtTheme
        if (bt != null && (bt !== theme || builtStands != orbsActive() || builtRuin != wantRuin(theme)) && sceneProg != 0) {
            try {
                applyThemeGl(theme)
            } catch (_: Throwable) {
                builtTheme = theme   // نشد؛ با همین تم ادامه می‌دهیم تا هر فریم تکرار نشود
                builtStands = orbsActive()
                builtRuin = wantRuin(theme)
            }
        }
        synchronized(lock) {
            for (i in 0 until VrHallLayout.SLOT_COUNT) {
                if (!panelDirty[i]) continue
                panelDirty[i] = false
                val b = panelBmp[i]
                if (b != null && !b.isRecycled) panelTex[i] = texture(b, mip = true, repeat = false, existing = panelTex[i])
            }
            for (i in 0..1) {
                if (!sigilDirty[i]) continue
                sigilDirty[i] = false
                val b = sigilBmp[i]
                if (b != null && !b.isRecycled) sigilTex[i] = texture(b, mip = true, repeat = false, existing = sigilTex[i])
            }
            if (cardDirty) {
                cardDirty = false
                val b = cardBmp
                if (b != null && !b.isRecycled) cardTex = texture(b, mip = false, repeat = false, existing = cardTex) else cardTex = 0
            }
            for (i in 0 until VrHallLayout.ORB_COUNT) {
                if (!labelDirty[i]) continue
                labelDirty[i] = false
                val b = labelBmp[i]
                if (b != null && !b.isRecycled) labelTex[i] = texture(b, mip = false, repeat = false, existing = labelTex[i])
            }
            if (hudDirty) {
                hudDirty = false
                val b = hudBmp
                if (b != null && !b.isRecycled) hudTex = texture(b, mip = false, repeat = false, existing = hudTex)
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
