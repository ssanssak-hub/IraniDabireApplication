package com.example.persianfontkeyboard

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.os.SystemClock

/**
 * پس‌زمینهٔ ویرایشگر اصلی با جلوهٔ متحرک پشت متن (فهرست جلوه‌ها در [FreeDesignBackgroundFx]).
 * خودش را هر ~۴۰ میلی‌ثانیه دوباره می‌کشد و فقط برای نمایش است (در خروجی PDF/عکس/ویدئو نمی‌آید).
 */
class NatureBackgroundDrawable(private val inner: Drawable, private val fx: Int) : Drawable() {

    private var alphaValue = 255
    private val tick = Runnable { invalidateSelf() }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        inner.setBounds(b.left, b.top, b.right, b.bottom)
        inner.alpha = alphaValue
        inner.draw(canvas)
        canvas.save()
        canvas.translate(b.left.toFloat(), b.top.toFloat())
        canvas.clipRect(0f, 0f, b.width().toFloat(), b.height().toFloat())
        FreeDesignBackgroundFx.draw(
            canvas, b.width().toFloat(), b.height().toFloat(), fx,
            (SystemClock.uptimeMillis() % 1_000_000L) / 1000f, alphaValue
        )
        canvas.restore()
        scheduleSelf(tick, SystemClock.uptimeMillis() + 40L)
    }

    override fun setAlpha(alpha: Int) {
        alphaValue = alpha.coerceIn(0, 255)
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        inner.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
