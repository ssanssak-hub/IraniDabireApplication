package com.example.persianfontkeyboard.stylus

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Proxy
import kotlin.math.abs

/** یک حرکت هوایی شناخته‌شده. */
enum class AirGesture { CLICK, LEFT, RIGHT, UP, DOWN }

/**
 * تشخیص حرکت از روی رویدادهای S-Pen: وقتی دکمه پایین است، جابه‌جایی‌های قلم (deltaX/deltaY) جمع می‌شود و
 * با رها کردن دکمه، اگر جابه‌جایی کم بود «کلیک» و در غیر این صورت «کشیدن» در جهت غالب است.
 * این کلاس به اندروید وابسته نیست تا آزمون واحد داشته باشد.
 */
class AirGestureTracker {

    companion object {
        /** کمترین جابه‌جایی (جمع deltaها) برای اینکه حرکت «کشیدن» حساب شود، نه کلیک. */
        const val SWIPE_MIN = 0.35f

        fun classify(dx: Float, dy: Float): AirGesture {
            val ax = abs(dx)
            val ay = abs(dy)
            if (maxOf(ax, ay) < SWIPE_MIN) return AirGesture.CLICK
            return if (ax >= ay) {
                if (dx < 0) AirGesture.LEFT else AirGesture.RIGHT
            } else {
                // محور Y صفحه رو به پایین مثبت است
                if (dy < 0) AirGesture.UP else AirGesture.DOWN
            }
        }
    }

    private var down = false
    private var sx = 0f
    private var sy = 0f

    val isDown: Boolean get() = down

    fun press() {
        down = true
        sx = 0f
        sy = 0f
    }

    fun move(dx: Float, dy: Float) {
        if (!down) return
        sx += dx
        sy += dy
    }

    /** با رها شدن دکمه حرکت را می‌دهد (اگر دکمه پایین نبوده باشد null). */
    fun release(): AirGesture? {
        if (!down) return null
        down = false
        return classify(sx, sy)
    }

    fun reset() {
        down = false
        sx = 0f
        sy = 0f
    }
}

/**
 * حرکات هوایی سامسونگ (Air Actions) با «S Pen Remote SDK».
 *
 * کتابخانهٔ سامسونگ فقط با reflection صدا زده می‌شود؛ پس:
 *  • اگر فایل SDK (spenremote .aar/.jar) در پوشهٔ app/libs نباشد، برنامه عادی کار می‌کند و وضعیت [Status.NO_SDK] است.
 *  • در گوشی‌های غیرسامسونگ هیچ تماسی گرفته نمی‌شود ([Status.NOT_SAMSUNG]).
 * رویدادها روی نخ اصلی به [onGesture] می‌رسند.
 */
class StylusAirActions(
    private val context: Context,
    private val onGesture: (AirGesture) -> Unit
) {

    enum class Status { IDLE, NOT_SAMSUNG, NO_SDK, UNSUPPORTED, CONNECTING, CONNECTED, FAILED }

    companion object {
        private const val PKG = "com.samsung.android.sdk.penremote"
        private const val REMOTE = "$PKG.SpenRemote"

        fun isSamsung(): Boolean = Build.MANUFACTURER.equals("samsung", ignoreCase = true)

        fun sdkPresent(): Boolean = try {
            Class.forName(REMOTE)
            true
        } catch (_: Throwable) {
            false
        }
    }

    @Volatile
    var status: Status = Status.IDLE
        private set

    val isConnected: Boolean get() = status == Status.CONNECTED

    private val main = Handler(Looper.getMainLooper())
    private val tracker = AirGestureTracker()
    private var remote: Any? = null
    private var manager: Any? = null
    private val units = ArrayList<Any>()
    private var started = false

    fun start() {
        if (started) return
        if (!isSamsung()) { status = Status.NOT_SAMSUNG; return }
        if (!sdkPresent()) { status = Status.NO_SDK; return }
        started = true
        status = Status.CONNECTING
        try {
            val remoteCls = Class.forName(REMOTE)
            val r = remoteCls.getMethod("getInstance").invoke(null)
            remote = r

            // اگر گوشی/قلم هیچ‌کدام از قابلیت‌های دکمه و حرکت هوایی را ندارد، اتصال لازم نیست
            val enabled = remoteCls.getMethod("isFeatureEnabled", Int::class.javaPrimitiveType)
            val btnFeature = remoteCls.getField("FEATURE_TYPE_BUTTON").getInt(null)
            val airFeature = remoteCls.getField("FEATURE_TYPE_AIR_MOTION").getInt(null)
            val hasBtn = enabled.invoke(r, btnFeature) as? Boolean ?: false
            val hasAir = enabled.invoke(r, airFeature) as? Boolean ?: false
            if (!hasBtn && !hasAir) {
                started = false
                status = Status.UNSUPPORTED
                return
            }

            val cbCls = Class.forName("$REMOTE\$ConnectionResultCallback")
            val cb = Proxy.newProxyInstance(cbCls.classLoader, arrayOf(cbCls), InvocationHandler { proxy, m, args ->
                when (m.name) {
                    "onSuccess" -> main.post { onConnected(args?.getOrNull(0), hasBtn, hasAir) }
                    "onFailure" -> main.post { onConnectFailed() }
                    "hashCode" -> return@InvocationHandler System.identityHashCode(proxy)
                    "equals" -> return@InvocationHandler proxy === args?.getOrNull(0)
                    "toString" -> return@InvocationHandler "AirActionsConnectionCallback"
                }
                null
            })
            remoteCls.getMethod("connect", Context::class.java, cbCls).invoke(r, context, cb)
        } catch (_: Throwable) {
            started = false
            status = Status.FAILED
        }
    }

    private fun onConnected(mgr: Any?, hasBtn: Boolean, hasAir: Boolean) {
        if (!started || mgr == null) return
        try {
            manager = mgr
            val unitCls = Class.forName("$PKG.SpenUnit")
            val listenerCls = Class.forName("$PKG.SpenEventListener")
            val getUnit = mgr.javaClass.getMethod("getUnit", Int::class.javaPrimitiveType)
            val register = mgr.javaClass.getMethod("registerSpenEventListener", listenerCls, unitCls)

            val listener = Proxy.newProxyInstance(listenerCls.classLoader, arrayOf(listenerCls), InvocationHandler { proxy, m, args ->
                when (m.name) {
                    "onEvent" -> { val ev = args?.getOrNull(0); if (ev != null) handleEvent(ev) }
                    "hashCode" -> return@InvocationHandler System.identityHashCode(proxy)
                    "equals" -> return@InvocationHandler proxy === args?.getOrNull(0)
                    "toString" -> return@InvocationHandler "AirActionsListener"
                }
                null
            })

            fun reg(typeField: String) {
                val type = unitCls.getField(typeField).getInt(null)
                val unit = getUnit.invoke(mgr, type) ?: return
                register.invoke(mgr, listener, unit)
                units += unit
            }
            if (hasBtn) reg("TYPE_BUTTON")
            if (hasAir) reg("TYPE_AIR_MOTION")
            status = if (units.isEmpty()) Status.UNSUPPORTED else Status.CONNECTED
        } catch (_: Throwable) {
            status = Status.FAILED
        }
    }

    private fun onConnectFailed() {
        if (!started) return
        started = false
        status = Status.FAILED
    }

    /** ButtonEvent (فشار/رها شدن دکمه) و AirMotionEvent (جابه‌جایی قلم) را می‌خواند. */
    private fun handleEvent(ev: Any) {
        try {
            when (ev.javaClass.simpleName) {
                "ButtonEvent" -> {
                    val action = ev.javaClass.getMethod("getAction").invoke(ev) as Int
                    val btnCls = Class.forName("$PKG.ButtonEvent")
                    val down = btnCls.getField("ACTION_DOWN").getInt(null)
                    val up = btnCls.getField("ACTION_UP").getInt(null)
                    when (action) {
                        down -> main.post { tracker.press() }
                        up -> main.post { tracker.release()?.let(onGesture) }
                    }
                }
                "AirMotionEvent" -> {
                    val dx = (ev.javaClass.getMethod("getDeltaX").invoke(ev) as Number).toFloat()
                    val dy = (ev.javaClass.getMethod("getDeltaY").invoke(ev) as Number).toFloat()
                    main.post { tracker.move(dx, dy) }
                }
            }
        } catch (_: Throwable) {
        }
    }

    fun stop() {
        if (!started) return
        started = false
        try {
            val m = manager
            if (m != null) {
                val unitCls = Class.forName("$PKG.SpenUnit")
                val unreg = m.javaClass.getMethod("unregisterSpenEventListener", unitCls)
                for (u in units) try { unreg.invoke(m, u) } catch (_: Throwable) { }
            }
            remote?.let { it.javaClass.getMethod("disconnect", Context::class.java).invoke(it, context) }
        } catch (_: Throwable) {
        }
        units.clear()
        manager = null
        remote = null
        tracker.reset()
        status = Status.IDLE
    }
}
