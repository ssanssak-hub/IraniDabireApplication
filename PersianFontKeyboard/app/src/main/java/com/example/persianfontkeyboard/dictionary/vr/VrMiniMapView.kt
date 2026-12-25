package com.example.persianfontkeyboard.dictionary.vr

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewConfiguration
import android.view.MotionEvent
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.sin

/**
 * نقشهٔ کوچک روی صفحه (نمایش عادی). جایش ثابت نیست: انگشت را روی نقشه نگه دارید (لرزش کوتاه) و به جای دلخواه بکشید؛
 * با رها کردن، همان‌جا «ثابت» می‌شود و در دفعهٔ بعد هم همان‌جا می‌ماند. اندازه‌اش هم از ⚙ عوض می‌شود.
 * اگر هنوز جایی انتخاب نشده، وسطِ بالای صفحه است.
 *
 * نقشهٔ کوچک (نمایش عادی). بالای نقشه = انتهای تالار (لوح بزرگ)، پایین = ورودی.
 * لوح‌ها خط‌های کوچک کنار دیوارند (طلایی؛ دیده‌شده = سبز؛ لوح انتخاب‌شده = سفید؛ لوحِ راهنمای بازی = سبزِ چشمک‌زن)
 * و شما یک پیکان فیروزه‌ای هستید که رو به جهت نگاهتان می‌چرخد. نقشه از خود رندرر می‌خواند و خودش را تازه می‌کند.
 */
class VrMiniMapView(ctx: Context, private val renderer: VrHallRenderer) : View(ctx) {

    private val d = resources.displayMetrics.density
    private val state = FloatArray(4)

    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = 0xA0080A14.toInt() }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 1.6f * d; color = 0xB0FFD98A.toInt()
    }
    private val carpet = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = 0x55C03A44 }
    private val slab = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val me = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = 0xFF4DE6FF.toInt() }
    private val arrowPath = Path()

    private val rect = RectF()

    // جای انتخاب‌شده (کسر ۰..۱ از فضای خالی)؛ NO_POS = پیش‌فرض (وسطِ بالا)
    private var fx = VrPrefs.mapX(ctx)
    private var fy = VrPrefs.mapY(ctx)
    private var sizeScale = VrMapLayout.scaleFor(VrPrefs.mapSize(ctx))

    private var dragging = false
    private var downRawX = 0f
    private var downRawY = 0f
    private var startTx = 0f
    private var startTy = 0f
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
    private val startDrag = Runnable {
        dragging = true
        parent?.requestDisallowInterceptTouchEvent(true)
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension((74f * d * sizeScale).toInt(), (128f * d * sizeScale).toInt())
    }

    /** اندازهٔ نقشه را عوض می‌کند (۰ کوچک، ۱ متوسط، ۲ بزرگ) و ذخیره می‌کند. */
    fun setSizeIndex(i: Int) {
        sizeScale = VrMapLayout.scaleFor(i)
        VrPrefs.setMapSize(context, i)
        requestLayout()
    }

    /** نقشه را به جای پیش‌فرض (وسطِ بالای صفحه) برمی‌گرداند. */
    fun resetPosition() {
        fx = VrMapLayout.NO_POS
        fy = VrMapLayout.NO_POS
        VrPrefs.resetMapPos(context)
        applyPosition()
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        applyPosition()
    }

    /** جای دلخواه را با جابه‌جایی نسبت به جای چیدمانِ پیش‌فرض اعمال می‌کند. */
    private fun applyPosition() {
        val pv = parent as? View
        if (pv == null || pv.width <= 0 || !VrMapLayout.isSet(fx) || !VrMapLayout.isSet(fy)) {
            translationX = 0f
            translationY = 0f
            return
        }
        translationX = (VrMapLayout.toPx(fx, pv.width, width) - left).toFloat()
        translationY = (VrMapLayout.toPx(fy, pv.height, height) - top).toFloat()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = e.rawX; downRawY = e.rawY
                startTx = translationX; startTy = translationY
                postDelayed(startDrag, ViewConfiguration.getLongPressTimeout().toLong())
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging) {
                    if (Math.hypot((e.rawX - downRawX).toDouble(), (e.rawY - downRawY).toDouble()) > slop) removeCallbacks(startDrag)
                    return true
                }
                val pv = parent as? View ?: return true
                // درون صفحه بماند
                val minTx = -left.toFloat(); val maxTx = (pv.width - width - left).toFloat()
                val minTy = -top.toFloat(); val maxTy = (pv.height - height - top).toFloat()
                translationX = (startTx + e.rawX - downRawX).coerceIn(minOf(minTx, maxTx), maxOf(minTx, maxTx))
                translationY = (startTy + e.rawY - downRawY).coerceIn(minOf(minTy, maxTy), maxOf(minTy, maxTy))
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(startDrag)
                if (dragging) {
                    dragging = false
                    parent?.requestDisallowInterceptTouchEvent(false)
                    val pv = parent as? View
                    if (pv != null && pv.width > 0) {
                        fx = VrMapLayout.toFraction(left + translationX, pv.width, width)
                        fy = VrMapLayout.toFraction(top + translationY, pv.height, height)
                        VrPrefs.setMapPos(context, fx, fy)
                    }
                    invalidate()
                }
                return true
            }
        }
        return super.onTouchEvent(e)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        postInvalidateOnAnimation()
    }

    private val mark = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val pad = 6f * d
        val iw = w - 2 * pad; val ih = h - 2 * pad
        val hx = VrHallLayout.HALF_X; val hz = VrHallLayout.HALF_Z

        fun mx(x: Float) = pad + (x + hx) / (2f * hx) * iw
        fun mz(z: Float) = pad + (z + hz) / (2f * hz) * ih

        rect.set(0f, 0f, w, h)
        canvas.drawRoundRect(rect, 10f * d, 10f * d, bg)
        if (dragging) edge.color = 0xFF4DE6FF.toInt() else edge.color = 0xB0FFD98A.toInt()
        canvas.drawRoundRect(rect, 10f * d, 10f * d, edge)

        // فرش وسط تالار
        rect.set(mx(-1.2f), mz(-12.4f), mx(1.2f), mz(12.4f))
        canvas.drawRoundRect(rect, 2f * d, 2f * d, carpet)

        // تندیس‌ها، لوح‌های پیداشده، دروازه و راهنما
        VrCharacters.STATUES.forEach { canvas.drawCircle(mx(it[0]), mz(it[1]), 2.5f * d, mark.apply { color = 0xFFFFD54A.toInt() }) }
        VrCharacters.TABLETS.forEachIndexed { i, t ->
            if (renderer.found and (1 shl i) != 0) canvas.drawCircle(mx(t[0]), mz(t[1]), 2.5f * d, mark.apply { color = 0xFF6BE675.toInt() })
        }
        canvas.drawCircle(mx(VrMore.GATE_X), mz(VrMore.GATE_Z), 3f * d, mark.apply { color = 0xFFB57BFF.toInt() })
        if (renderer.guideOn) canvas.drawCircle(mx(renderer.guideX), mz(renderer.guideZ), 3f * d, mark.apply { color = 0xFFFF6B5E.toInt() })
        renderer.playerState(state)
        val visited = renderer.visitedBits()
        val present = renderer.presentBits()
        val hint = renderer.hintSlotNow()
        val sel = renderer.selectedSlotNow()
        val blink = 0.5f + 0.5f * sin(SystemClock.uptimeMillis() / 140f)

        // لوح‌های دیوار چپ و راست
        slab.alpha = 255
        for (i in 0 until VrHallLayout.TEXT_SLOTS) {
            if ((present shr i) and 1 == 0) continue
            val s = VrHallLayout.slots[i]
            val isVisited = (visited shr i) and 1 == 1
            slab.color = when {
                hint == i -> if (blink > 0.5f) 0xFF7CFFA0.toInt() else 0xFF2F8F52.toInt()
                sel == i -> 0xFFFFFFFF.toInt()
                isVisited -> 0xFF66E680.toInt()
                else -> 0xFFFFC94D.toInt()
            }
            val cx = mx(s.cx + s.nx * 0.2f)
            val half = s.w / 2f / (2f * hz) * ih
            rect.set(cx - 1.6f * d, mz(s.cz) - half, cx + 1.6f * d, mz(s.cz) + half)
            canvas.drawRoundRect(rect, 1.2f * d, 1.2f * d, slab)
        }
        // لوح بزرگِ انتها
        slab.color = 0xFFFFC94D.toInt()
        rect.set(mx(-3.2f), mz(-hz + 0.2f) - 1.6f * d, mx(3.2f), mz(-hz + 0.2f) + 1.6f * d)
        canvas.drawRoundRect(rect, 1.2f * d, 1.2f * d, slab)

        // بیننده: پیکان رو به جهت نگاه (بالای نقشه = −z)
        val px = mx(state[0]); val pz = mz(state[1])
        val ang = atan2(state[2], -state[3])           // ۰ = رو به انتهای تالار
        val c = canvas.save()
        canvas.rotate(Math.toDegrees(ang.toDouble()).toFloat(), px, pz)
        val r = max(4f * d, 3.5f * d)
        arrowPath.reset()
        arrowPath.moveTo(px, pz - r * 1.35f)
        arrowPath.lineTo(px + r * 0.85f, pz + r * 0.9f)
        arrowPath.lineTo(px, pz + r * 0.4f)
        arrowPath.lineTo(px - r * 0.85f, pz + r * 0.9f)
        arrowPath.close()
        canvas.drawPath(arrowPath, me)
        canvas.restoreToCount(c)

        postInvalidateOnAnimation()
    }
}
