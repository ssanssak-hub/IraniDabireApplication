package com.example.persianfontkeyboard.dictionary.vr

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.sin

/**
 * نقشهٔ کوچک و ثابت بالای صفحه (نمایش عادی). بالای نقشه = انتهای تالار (لوح بزرگ)، پایین = ورودی.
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

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension((74f * d).toInt(), (128f * d).toInt())
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        postInvalidateOnAnimation()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val pad = 6f * d
        val iw = w - 2 * pad; val ih = h - 2 * pad
        val hx = VrHallLayout.HALF_X; val hz = VrHallLayout.HALF_Z

        fun mx(x: Float) = pad + (x + hx) / (2f * hx) * iw
        fun mz(z: Float) = pad + (z + hz) / (2f * hz) * ih

        rect.set(0f, 0f, w, h)
        canvas.drawRoundRect(rect, 10f * d, 10f * d, bg)
        canvas.drawRoundRect(rect, 10f * d, 10f * d, edge)

        // فرش وسط تالار
        rect.set(mx(-1.2f), mz(-12.4f), mx(1.2f), mz(12.4f))
        canvas.drawRoundRect(rect, 2f * d, 2f * d, carpet)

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
