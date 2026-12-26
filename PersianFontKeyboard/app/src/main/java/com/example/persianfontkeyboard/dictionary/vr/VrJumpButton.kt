package com.example.persianfontkeyboard.dictionary.vr

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View

/** دکمهٔ گرد پرش: دو پیکان رو به بالا از روی خط زمین. */
class VrJumpButton(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val path = Path()

    init { contentDescription = "پرش"; isClickable = true; isFocusable = true }

    override fun onDraw(canvas: Canvas) {
        val s = minOf(width, height).toFloat()
        paint.style = Paint.Style.FILL
        paint.color = if (isPressed) 0xCCB8860B.toInt() else 0x99000000.toInt()
        canvas.drawCircle(width / 2f, height / 2f, s / 2f, paint)
        paint.style = Paint.Style.STROKE
        paint.color = 0xFFFFFFFF.toInt()
        paint.strokeWidth = s * 0.07f
        val cx = width / 2f; val top = (height - s) / 2f
        path.reset()
        for (y in floatArrayOf(0.36f, 0.56f)) {
            path.moveTo(cx - s * 0.2f, top + s * y); path.lineTo(cx, top + s * (y - 0.18f)); path.lineTo(cx + s * 0.2f, top + s * y)
        }
        canvas.drawPath(path, paint)
        canvas.drawLine(cx - s * 0.23f, top + s * 0.74f, cx + s * 0.23f, top + s * 0.74f, paint)
    }

    override fun drawableStateChanged() { super.drawableStateChanged(); invalidate() }
}
