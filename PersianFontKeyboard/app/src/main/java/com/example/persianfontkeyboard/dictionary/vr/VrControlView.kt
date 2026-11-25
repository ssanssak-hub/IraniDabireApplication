package com.example.persianfontkeyboard.dictionary.vr

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot

/**
 * لایهٔ لمسی روی صحنه.
 *  • حالت عادی: جوی‌استیک در سمت چپ پایین، کشیدن برای چرخیدن، لمس سریع برای انتخاب.
 *  • حالت عینک: لمس سریع (یا دکمهٔ عینک) = انتخاب؛ نگه‌داشتن ~۰٫۸ ثانیه = تنظیم دوبارهٔ جهت.
 */
class VrControlView(ctx: Context, private val renderer: VrHallRenderer) : View(ctx) {

    var vrMode = false
        set(v) { field = v; releaseAll(); invalidate() }

    /** اجازهٔ چرخیدن با کشیدن (در حالت عینک فقط وقتی حسگر چرخش نیست) */
    var lookEnabled = true

    // ─── ماوس فیزیکی ───
    /** ماوس فعال است: جوی‌استیک مجازی ساخته و کشیده نمی‌شود (ماوس فقط نگاه و انتخاب است). */
    var mouseSeen = false
    /** ماوس چپ‌دست: کلیک چپ = بستن کارت */
    var swapButtons = false
    /** کلیک وسط ماوس */
    var onMiddleClick: (() -> Unit)? = null
    /** با لمس انگشت دوباره جوی‌استیک و دکمه‌ها برمی‌گردند */
    var onFingerTouch: (() -> Unit)? = null

    private val d = resources.displayMetrics.density
    private val handler = Handler(Looper.getMainLooper())

    private var stickId = -1
    private var stickCx = 0f
    private var stickCy = 0f
    private var stickX = 0f
    private var stickY = 0f
    private val stickR = 56f * d

    private var lookId = -1
    private var lastX = 0f
    private var lastY = 0f
    private var downX = 0f
    private var downY = 0f
    private var downTime = 0L
    private var moved = false
    private var longFired = false

    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 2.5f * d; color = 0x88FFFFFF.toInt()
    }
    private val knob = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = 0x66FFE9B0 }

    private val longPress = Runnable {
        if (lookId != -1 && !moved) {
            longFired = true
            renderer.requestRecenter()
        }
    }

    private fun releaseAll() {
        stickId = -1; lookId = -1
        handler.removeCallbacks(longPress)
        renderer.input.touchMoveX = 0f
        renderer.input.touchMoveY = 0f
    }

    private fun updateStick() {
        var vx = (stickX - stickCx) / stickR
        var vy = (stickY - stickCy) / stickR
        val m = hypot(vx, vy)
        if (m > 1f) { vx /= m; vy /= m }
        renderer.input.touchMoveX = vx
        renderer.input.touchMoveY = -vy
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = ev.actionIndex
                val id = ev.getPointerId(i)
                val x = ev.getX(i); val y = ev.getY(i)
                val isMouse = ev.getToolType(i) == MotionEvent.TOOL_TYPE_MOUSE
                if (isMouse) {
                    if (!mouseSeen) { mouseSeen = true; invalidate() }
                    if ((ev.buttonState and MotionEvent.BUTTON_TERTIARY) != 0) {
                        onMiddleClick?.invoke()
                        return true
                    }
                } else if (mouseSeen) {
                    mouseSeen = false
                    onFingerTouch?.invoke()
                    invalidate()
                }
                if (!vrMode && !isMouse && stickId == -1 && x < width * 0.4f && y > height * 0.4f) {
                    stickId = id; stickCx = x; stickCy = y; stickX = x; stickY = y
                    updateStick()
                } else if (lookId == -1) {
                    lookId = id; lastX = x; lastY = y; downX = x; downY = y
                    downTime = ev.eventTime; moved = false; longFired = false
                    if (vrMode) handler.postDelayed(longPress, 800L)
                }
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until ev.pointerCount) {
                    val id = ev.getPointerId(i)
                    val x = ev.getX(i); val y = ev.getY(i)
                    if (id == stickId) {
                        stickX = x; stickY = y
                        updateStick()
                    } else if (id == lookId) {
                        if (!moved && hypot(x - downX, y - downY) > 12f * d) {
                            moved = true
                            handler.removeCallbacks(longPress)
                        }
                        if (moved && lookEnabled) {
                            renderer.input.addLook((x - lastX) * 0.0045f, -(y - lastY) * 0.0045f)
                        }
                        lastX = x; lastY = y
                    }
                }
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                val i = ev.actionIndex
                val id = ev.getPointerId(i)
                val cancel = ev.actionMasked == MotionEvent.ACTION_CANCEL
                if (id == stickId || cancel) {
                    stickId = -1
                    renderer.input.touchMoveX = 0f
                    renderer.input.touchMoveY = 0f
                }
                if (id == lookId || cancel) {
                    handler.removeCallbacks(longPress)
                    if (!cancel && !moved && !longFired && ev.eventTime - downTime < 450L) {
                        performClick()
                        val mouse = ev.getToolType(i) == MotionEvent.TOOL_TYPE_MOUSE
                        if (mouse && swapButtons) renderer.requestCloseCard()
                        else if (vrMode) renderer.requestSelect() else renderer.requestTap(ev.getX(i), ev.getY(i))
                    }
                    lookId = -1
                }
                invalidate()
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onDraw(canvas: Canvas) {
        if (vrMode || mouseSeen) return
        if (stickId != -1) {
            canvas.drawCircle(stickCx, stickCy, stickR, ring)
            canvas.drawCircle(stickX.coerceIn(stickCx - stickR, stickCx + stickR), stickY.coerceIn(stickCy - stickR, stickCy + stickR), 22f * d, knob)
        } else {
            // نشانهٔ کم‌رنگ برای پیدا کردن جوی‌استیک
            val cx = width * 0.17f; val cy = height * 0.78f
            ring.alpha = 70
            canvas.drawCircle(cx, cy, stickR, ring)
            ring.alpha = 0x88
        }
    }
}
