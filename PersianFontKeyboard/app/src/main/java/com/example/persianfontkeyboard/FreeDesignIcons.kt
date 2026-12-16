package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * آیکون‌های برداری که با کد کشیده می‌شوند (بدون نیاز به فایل تصویر) و کاشی‌های پیش‌نمایش قلم‌ها.
 */
object FreeDesignIcons {

    enum class Icon {
        AVESTAN_PEN, STYLUS, UNDO, REDO, TRASH, PLAY, PAUSE, SPEED, MOVE,
        SYM_OFF, SYM_H, SYM_V, SYM_QUAD,
        COLOR_DISC, TEXT_COLOR, BG_COLOR, BG_IMAGE, ERASER, PEN,
        ANIMATED_PEN,   // ★ آیکون دکمهٔ قلم‌های متحرک
        
        SAVE_IMAGE, SAVE_ANIM, MORE, KEYBOARD,
        TAG, SHARE, EDIT, VIEW, VIEW_OFF, CLOSE, SELECT_ALL, CHECK,
        SHAPES, GRID, TEMPLATE, FAVORITES, EYEDROPPER, FILL,
        COPY, MIRROR, CURVE,
        PEN_3D,       // ★ قلم‌های سه‌بعدی متحرک (قلم + مکعب)
        PEN_3D_STATIC, // ★ قلم‌های سه‌بعدیِ ثابت (قلم + مکعب پُر، بدون جرقه)
        MOVE_ART,     // ★ جابه‌جایی نقاشی
        CUT_PEN,      // ★ برش قلم‌ها
        JOIN_PEN,     // ★ اتصال قطعه‌ها
        ZOOM,         // ★ زوم با چند انگشت
        TEXT_EDIT,    // ★ ویرایش متن مستقل
        TEXT_DELETE,  // ★ حذف متن مستقل
        TEXT_FX,      // ★ افکت روی متن
        MATERIAL,     // ★ متریال قلم
        ROTATE_3D,    // ★ چرخش قلم‌های سه‌بعدی با لمس
        RELIEF,       // ★ سه‌بعدی‌سازی قلم‌ها (برجستگی + ضخامت)
        SOUND,        // ★ صدای قلم‌ها
        MUTE          // ★ قطع/ادامهٔ صدای زمینه
    }

    fun icon(
        context: Context,
        kind: Icon,
        tint: Int,
        label: String? = null,
        fill: PenColorStyle? = null,
        sizeDp: Int = 24
    ): Drawable {
        val px = (sizeDp * context.resources.displayMetrics.density).toInt().coerceAtLeast(8)
        return VecIcon(kind, tint, label, fill, px)
    }

    private class VecIcon(
        val kind: Icon,
        val tint: Int,
        val label: String?,
        val fillStyle: PenColorStyle?,
        val px: Int
    ) : Drawable() {

        private var alphaValue = 255
        private var cf: ColorFilter? = null

        override fun getIntrinsicWidth(): Int = px
        override fun getIntrinsicHeight(): Int = px
        override fun setAlpha(alpha: Int) {
            alphaValue = alpha
            invalidateSelf()
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            cf = colorFilter
            invalidateSelf()
        }

        @Suppress("OVERRIDE_DEPRECATION")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

        private fun base(): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = tint
            alpha = alphaValue * Color.alpha(tint) / 255
            colorFilter = cf
        }

        private fun line(w: Float = 2f): Paint = base().apply {
            style = Paint.Style.STROKE
            strokeWidth = w
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        private fun solid(alphaMul: Float = 1f): Paint = base().apply {
            style = Paint.Style.FILL
            alpha = (alphaValue * Color.alpha(tint) / 255 * alphaMul).toInt().coerceIn(0, 255)
        }

        private fun shaderPaint(): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            alpha = alphaValue
            colorFilter = cf
        }

        override fun draw(canvas: Canvas) {
            val b = bounds
            if (b.width() <= 0 || b.height() <= 0) return
            val s = b.width() / 24f
            canvas.save()
            canvas.translate(b.left.toFloat(), b.top.toFloat())
            canvas.scale(s, s)
            drawIcon(canvas)
            canvas.restore()
        }

        private fun poly(c: Canvas, p: Paint, close: Boolean, vararg xy: Float) {
            val path = Path()
            path.moveTo(xy[0], xy[1])
            var i = 2
            while (i + 1 < xy.size) {
                path.lineTo(xy[i], xy[i + 1])
                i += 2
            }
            if (close) path.close()
            c.drawPath(path, p)
        }

        private fun tri(c: Canvas, alphaMul: Float, vararg xy: Float) = poly(c, solid(alphaMul), true, *xy)

        private fun axis(c: Canvas, vertical: Boolean, alphaMul: Float) {
            val p = line(1.4f)
            p.alpha = (p.alpha * alphaMul).toInt()
            p.pathEffect = DashPathEffect(floatArrayOf(2.2f, 2.2f), 0f)
            if (vertical) c.drawLine(12f, 2.5f, 12f, 21.5f, p) else c.drawLine(2.5f, 12f, 21.5f, 12f, p)
        }

        private fun drawUndo(c: Canvas) {
            val p = line()
            val path = Path()
            path.moveTo(5f, 12f)
            path.lineTo(14f, 12f)
            path.cubicTo(18.5f, 12f, 20f, 14.5f, 20f, 18f)
            c.drawPath(path, p)
            poly(c, p, false, 10f, 7f, 5f, 12f, 10f, 17f)
        }

        private fun colors(): IntArray = fillStyle?.gradientColors() ?: FreeDesignColors.rainbowStops()

        /** جرقهٔ چهارپَر برای آیکون‌های متحرک. */
        private fun sparkle(c: Canvas, sx: Float, sy: Float, sr: Float, paint: Paint) {
            val path = Path().apply {
                moveTo(sx, sy - sr)
                lineTo(sx + sr * 0.28f, sy - sr * 0.28f)
                lineTo(sx + sr, sy)
                lineTo(sx + sr * 0.28f, sy + sr * 0.28f)
                lineTo(sx, sy + sr)
                lineTo(sx - sr * 0.28f, sy + sr * 0.28f)
                lineTo(sx - sr, sy)
                lineTo(sx - sr * 0.28f, sy - sr * 0.28f)
                close()
            }
            c.drawPath(path, paint)
        }

        private fun drawIcon(c: Canvas) {
            when (kind) {
                Icon.AVESTAN_PEN -> {
                    // ★ حروف اوستایی: حرف اوستایی از فونت برنامه (اگر آماده نبود، یک قلم ساده)
                    if (!FreeDesignPensAvestan.drawGlyphIcon(c, 0x10B00, 12f, 12f, 19f, solid())) {
                        val p = line(1.9f)
                        c.save()
                        c.rotate(-38f, 12f, 12f)
                        c.drawRoundRect(RectF(5f, 3.5f, 15f, 19f), 2.2f, 2.2f, p)
                        c.drawLine(5f, 8f, 15f, 8f, p)
                        poly(c, solid(0.9f), true, 15f, 3.5f, 20f, 8.5f, 15f, 13.5f)
                        c.restore()
                    }
                }
                Icon.STYLUS -> {
                    // ★ قلم نوری: بدنهٔ قلم، نوک و یک نقطهٔ فشار
                    val p = line(1.9f)
                    c.drawLine(6f, 18f, 17f, 7f, p)
                    c.drawLine(17f, 7f, 20f, 4f, p)
                    poly(c, solid(0.9f), true, 4.5f, 20f, 5.4f, 16.4f, 7.8f, 18.8f)
                    c.drawCircle(19f, 19f, 1.7f, solid(0.75f))
                }
                Icon.UNDO -> drawUndo(c)
                Icon.REDO -> {
                    c.save()
                    c.scale(-1f, 1f, 12f, 12f)
                    drawUndo(c)
                    c.restore()
                }
                Icon.TRASH -> {
                    val p = line()
                    c.drawLine(4f, 7f, 20f, 7f, p)
                    poly(c, p, false, 9f, 7f, 9f, 4.5f, 15f, 4.5f, 15f, 7f)
                    poly(c, p, false, 6.5f, 7f, 7.5f, 20f, 16.5f, 20f, 17.5f, 7f)
                    c.drawLine(10f, 10.5f, 10f, 16.5f, p)
                    c.drawLine(14f, 10.5f, 14f, 16.5f, p)
                }
                Icon.PLAY -> poly(c, solid(), true, 8f, 5f, 8f, 19f, 19f, 12f)
                Icon.PAUSE -> {
                    val f = solid()
                    c.drawRoundRect(RectF(6.5f, 5f, 10.5f, 19f), 1f, 1f, f)
                    c.drawRoundRect(RectF(13.5f, 5f, 17.5f, 19f), 1f, 1f, f)
                }
                Icon.SPEED -> {
                    val p = line(1.8f)
                    c.drawCircle(12f, 13.5f, 8f, p)
                    c.drawLine(9.5f, 2.8f, 14.5f, 2.8f, p)
                    c.drawLine(12f, 2.8f, 12f, 5.5f, p)
                    val txt = label
                    if (txt != null) {
                        val tp = base().apply {
                            textSize = 8.6f
                            typeface = Typeface.DEFAULT_BOLD
                            textAlign = Paint.Align.CENTER
                        }
                        c.drawText(txt, 12f, 16.6f, tp)
                    } else {
                        c.drawLine(12f, 13.5f, 16f, 9.5f, p)
                    }
                }
                Icon.MOVE -> {
                    val p = line()
                    c.drawLine(12f, 3f, 12f, 21f, p)
                    c.drawLine(3f, 12f, 21f, 12f, p)
                    poly(c, p, false, 9f, 6f, 12f, 3f, 15f, 6f)
                    poly(c, p, false, 9f, 18f, 12f, 21f, 15f, 18f)
                    poly(c, p, false, 6f, 9f, 3f, 12f, 6f, 15f)
                    poly(c, p, false, 18f, 9f, 21f, 12f, 18f, 15f)
                }
                Icon.SYM_OFF -> {
                    axis(c, true, 0.35f)
                    tri(c, 1f, 6f, 7.5f, 6f, 16.5f, 14f, 12f)
                }
                Icon.SYM_H -> {
                    axis(c, true, 1f)
                    tri(c, 1f, 3.5f, 7.5f, 3.5f, 16.5f, 10f, 12f)
                    tri(c, 0.55f, 20.5f, 7.5f, 20.5f, 16.5f, 14f, 12f)
                }
                Icon.SYM_V -> {
                    axis(c, false, 1f)
                    tri(c, 1f, 7.5f, 3.5f, 16.5f, 3.5f, 12f, 10f)
                    tri(c, 0.55f, 7.5f, 20.5f, 16.5f, 20.5f, 12f, 14f)
                }
                Icon.SYM_QUAD -> {
                    axis(c, true, 1f)
                    axis(c, false, 1f)
                    tri(c, 1f, 4f, 4f, 10f, 4f, 4f, 10f)
                    tri(c, 0.55f, 20f, 4f, 14f, 4f, 20f, 10f)
                    tri(c, 0.55f, 4f, 20f, 10f, 20f, 4f, 14f)
                    tri(c, 0.55f, 20f, 20f, 14f, 20f, 20f, 14f)
                }
                Icon.COLOR_DISC -> {
                    val cols = colors()
                    val loop = IntArray(cols.size + 1) { if (it < cols.size) cols[it] else cols[0] }
                    val fp = shaderPaint()
                    fp.shader = SweepGradient(12f, 12f, loop, null)
                    c.drawCircle(12f, 12f, 8f, fp)
                    c.drawCircle(12f, 12f, 10.3f, line(1.7f))
                }
                Icon.TEXT_COLOR -> {
                    val tp = base().apply {
                        textSize = 17f
                        typeface = Typeface.DEFAULT_BOLD
                        textAlign = Paint.Align.CENTER
                    }
                    c.drawText("A", 12f, 16.5f, tp)
                    val cols = colors()
                    val up = shaderPaint()
                    up.style = Paint.Style.STROKE
                    up.strokeWidth = 3f
                    up.shader = LinearGradient(3f, 0f, 21f, 0f, cols, null, Shader.TileMode.CLAMP)
                    c.drawLine(3f, 21f, 21f, 21f, up)
                }
                Icon.BG_COLOR -> {
                    val cols = colors()
                    val fp = shaderPaint()
                    fp.shader = LinearGradient(12f, 3f, 12f, 21f, cols, null, Shader.TileMode.CLAMP)
                    val r = RectF(3f, 3f, 21f, 21f)
                    c.drawRoundRect(r, 4f, 4f, fp)
                    c.drawRoundRect(r, 4f, 4f, line(1.6f))
                }
                Icon.BG_IMAGE -> {
                    c.drawRoundRect(RectF(3f, 4.5f, 21f, 19.5f), 3f, 3f, line(1.8f))
                    c.drawCircle(8f, 9.5f, 1.9f, solid())
                    poly(c, line(1.8f), false, 4.5f, 18f, 9.5f, 12.5f, 13f, 16f, 16f, 13f, 19.5f, 18f)
                }
                Icon.PEN -> {
                    // ★ قلم ثابت: قلم سادهٔ کج بدون جرقه
                    val p = line(1.9f)
                    c.save()
                    c.rotate(-38f, 12f, 12f)
                    c.drawRoundRect(RectF(5f, 3.5f, 15f, 19f), 2.2f, 2.2f, p)
                    c.drawLine(5f, 8f, 15f, 8f, p)
                    c.drawLine(10f, 3.5f, 10f, 19f, p)
                    poly(c, solid(0.9f), true, 15f, 3.5f, 20f, 8.5f, 15f, 13.5f)
                    c.restore()
                }
                Icon.ANIMATED_PEN -> {
                    // ★ قلم متحرک: قلم کج + جرقه‌های چهارپر اطراف
                    val p = line(1.7f)
                    c.save()
                    c.rotate(-32f, 12f, 13f)
                    // بدنهٔ قلم
                    c.drawRoundRect(RectF(9f, 5f, 15f, 17f), 1.6f, 1.6f, p)
                    c.drawLine(9f, 9.5f, 15f, 9.5f, p)
                    // نوک قلم
                    poly(c, solid(0.9f), true, 9f, 17f, 15f, 17f, 12f, 20.5f)
                    c.restore()
                    // جرقه‌های چهارپر (نشانهٔ حرکت)
                    val f = solid()
                    sparkle(c, 4.5f, 5.5f, 2.3f, f)
                    sparkle(c, 19.5f, 8f, 1.7f, f)
                    sparkle(c, 5.5f, 19f, 1.7f, f)
                    sparkle(c, 20f, 17.5f, 1.4f, f)
                }
                Icon.ERASER -> {
                    c.save()
                    c.rotate(-40f, 12f, 12f)
                    val p = line(1.8f)
                    c.drawRoundRect(RectF(3.5f, 8f, 20.5f, 16f), 2.5f, 2.5f, p)
                    c.drawLine(11f, 8f, 11f, 16f, p)
                    c.drawRoundRect(RectF(3.5f, 8f, 11f, 16f), 2.5f, 2.5f, solid(0.45f))
                    c.restore()
                }
                Icon.SAVE_IMAGE, Icon.SAVE_ANIM -> {
                    val p = line(1.8f)
                    c.drawRoundRect(RectF(3f, 3f, 21f, 15f), 2.5f, 2.5f, p)
                    if (kind == Icon.SAVE_IMAGE) {
                        poly(c, p, false, 4.5f, 13f, 9f, 8.5f, 12.5f, 12f, 15f, 9.5f, 19.5f, 13f)
                    } else {
                        poly(c, solid(), true, 10f, 6f, 10f, 12f, 15f, 9f)
                    }
                    c.drawLine(12f, 17f, 12f, 22f, p)
                    poly(c, p, false, 9f, 19.5f, 12f, 22.5f, 15f, 19.5f)
                }
                Icon.MORE -> {
                    val f = solid()
                    c.drawCircle(12f, 5f, 2f, f)
                    c.drawCircle(12f, 12f, 2f, f)
                    c.drawCircle(12f, 19f, 2f, f)
                }
                Icon.KEYBOARD -> {
                    c.drawRoundRect(RectF(2f, 6f, 22f, 18f), 3f, 3f, line(1.6f))
                    val f = solid()
                    for (x in floatArrayOf(6f, 10f, 14f, 18f)) c.drawCircle(x, 10f, 0.9f, f)
                    for (x in floatArrayOf(8f, 12f, 16f)) c.drawCircle(x, 13.5f, 0.9f, f)
                    c.drawLine(8f, 16f, 16f, 16f, line(1.2f))
                }
                Icon.TAG -> {
                    poly(c, line(1.8f), true, 3.5f, 12f, 12f, 3.5f, 20f, 3.5f, 20f, 11f, 11.5f, 19.5f)
                    c.drawCircle(16.2f, 7.3f, 1.3f, solid())
                }
                Icon.SHARE -> {
                    val f = solid()
                    c.drawCircle(18f, 5f, 2.8f, f)
                    c.drawCircle(6f, 12f, 2.8f, f)
                    c.drawCircle(18f, 19f, 2.8f, f)
                    val p = line(1.8f)
                    c.drawLine(8.5f, 10.7f, 15.5f, 6.3f, p)
                    c.drawLine(8.5f, 13.3f, 15.5f, 17.7f, p)
                }
                Icon.EDIT -> {
                    val p = line(1.8f)
                    poly(c, p, true, 4f, 20f, 5f, 15f, 16f, 4f, 20f, 8f, 9f, 19f)
                    c.drawLine(14f, 6f, 18f, 10f, p)
                }
                Icon.VIEW -> {
                    val p = line(1.8f)
                    val path = Path()
                    path.moveTo(2f, 12f)
                    path.quadTo(12f, 3f, 22f, 12f)
                    path.quadTo(12f, 21f, 2f, 12f)
                    c.drawPath(path, p)
                    c.drawCircle(12f, 12f, 3f, p)
                }
                Icon.VIEW_OFF -> {
                    val p = line(1.8f)
                    val path = Path()
                    path.moveTo(2f, 12f)
                    path.quadTo(12f, 3f, 22f, 12f)
                    path.quadTo(12f, 21f, 2f, 12f)
                    c.drawPath(path, p)
                    c.drawLine(4f, 4f, 20f, 20f, p)
                }
                Icon.CLOSE -> {
                    val p = line(2.2f)
                    c.drawLine(5f, 5f, 19f, 19f, p)
                    c.drawLine(19f, 5f, 5f, 19f, p)
                }
                Icon.SELECT_ALL -> {
                    val p = line(1.7f)
                    c.drawRoundRect(RectF(3f, 3.5f, 10f, 10.5f), 1.5f, 1.5f, p)
                    poly(c, p, false, 4.8f, 7f, 6.3f, 8.7f, 8.6f, 5.3f)
                    c.drawRoundRect(RectF(3f, 13.5f, 10f, 20.5f), 1.5f, 1.5f, p)
                    poly(c, p, false, 4.8f, 17f, 6.3f, 18.7f, 8.6f, 15.3f)
                    c.drawLine(13f, 7f, 21f, 7f, p)
                    c.drawLine(13f, 17f, 21f, 17f, p)
                }
                Icon.CHECK -> poly(c, line(2.4f), false, 5f, 12.5f, 10f, 17.5f, 19f, 7f)
                Icon.SHAPES -> {
                    val p = line(1.7f)
                    c.drawRect(RectF(3f, 3f, 11f, 11f), p)
                    c.drawCircle(16.5f, 7f, 4f, p)
                    poly(c, p, true, 4f, 20f, 10f, 13f, 16f, 20f)
                }
                Icon.CUT_PEN -> {
                    // قیچی: دو تیغه + دو حلقه
                    val p = line(1.8f)
                    c.drawLine(8f, 14f, 20f, 4f, p)
                    c.drawLine(8f, 10f, 20f, 20f, p)
                    c.drawCircle(6f, 8f, 2.6f, p)
                    c.drawCircle(6f, 16f, 2.6f, p)
                }
                Icon.JOIN_PEN -> {
                    // دو حلقهٔ زنجیر در هم
                    val p = line(1.9f)
                    c.drawRoundRect(RectF(3f, 8f, 14f, 16f), 4f, 4f, p)
                    c.drawRoundRect(RectF(10f, 8f, 21f, 16f), 4f, 4f, p)
                }
                Icon.ZOOM -> {
                    // ذره‌بین با علامت به‌علاوه
                    val p = line(1.9f)
                    c.drawCircle(10f, 10f, 6.5f, p)
                    c.drawLine(15f, 15f, 21f, 21f, p)
                    c.drawLine(7.2f, 10f, 12.8f, 10f, p)
                    c.drawLine(10f, 7.2f, 10f, 12.8f, p)
                }
                Icon.GRID -> {
                    val p = line(1.5f)
                    for (v in floatArrayOf(5f, 12f, 19f)) {
                        c.drawLine(v, 3f, v, 21f, p)
                        c.drawLine(3f, v, 21f, v, p)
                    }
                }
                Icon.TEMPLATE -> {
                    val p = line(1.7f)
                    c.drawRoundRect(RectF(4f, 3f, 20f, 21f), 2f, 2f, p)
                    c.drawLine(4f, 9f, 20f, 9f, p)
                    c.drawLine(9f, 9f, 9f, 21f, p)
                    c.drawCircle(16f, 6f, 1.1f, solid())
                }
                Icon.FAVORITES -> {
                    val p = line(1.7f)
                    val path = Path().apply {
                        moveTo(12f, 20f)
                        lineTo(4.2f, 12.4f)
                        cubicTo(0.8f, 9.1f, 3f, 3.5f, 7.2f, 4.1f)
                        cubicTo(9.4f, 4.4f, 11f, 5.9f, 12f, 7.3f)
                        cubicTo(13f, 5.9f, 14.6f, 4.4f, 16.8f, 4.1f)
                        cubicTo(21f, 3.5f, 23.2f, 9.1f, 19.8f, 12.4f)
                        close()
                    }
                    c.drawPath(path, p)
                    c.drawCircle(12f, 12f, 1.2f, solid())
                }
                Icon.EYEDROPPER -> {
                    val p = line(1.8f)
                    c.save()
                    c.rotate(-45f, 12f, 12f)
                    c.drawRoundRect(RectF(9f, 3f, 15f, 17f), 2f, 2f, p)
                    c.drawLine(9f, 7f, 15f, 7f, p)
                    c.drawLine(9f, 15f, 15f, 15f, p)
                    c.drawCircle(12f, 19f, 1.7f, solid())
                    c.restore()
                }
                Icon.FILL -> {
                    val p = line(1.7f)
                    c.drawPath(Path().apply {
                        moveTo(6f, 4f); lineTo(17f, 15f); lineTo(13f, 19f); lineTo(4f, 10f); close()
                    }, p)
                    c.drawCircle(17.5f, 17.5f, 3f, solid(0.75f))
                    c.drawLine(18f, 3f, 18f, 7f, p)
                    c.drawLine(16f, 5f, 20f, 5f, p)
                }
                Icon.COPY -> {
                    val p = line(1.6f)
                    c.drawRoundRect(RectF(5f, 8f, 15f, 20f), 2f, 2f, p)
                    c.drawRoundRect(RectF(9f, 4f, 19f, 16f), 2f, 2f, p)
                }
                Icon.MIRROR -> {
                    val p = line(1.6f)
                    c.drawLine(12f, 3f, 12f, 21f, p)
                    c.drawPath(Path().apply {
                        moveTo(10f, 6f); lineTo(4f, 12f); lineTo(10f, 18f); close()
                    }, p)
                    c.drawPath(Path().apply {
                        moveTo(14f, 6f); lineTo(20f, 12f); lineTo(14f, 18f); close()
                    }, p)
                }
                Icon.CURVE -> {
                    val p = line(1.8f)
                    c.drawPath(Path().apply {
                        moveTo(3f, 16f)
                        cubicTo(6f, 4f, 18f, 4f, 21f, 16f)
                    }, p)
                    c.drawCircle(7f, 10f, 1.4f, solid())
                    c.drawCircle(12f, 7f, 1.4f, solid())
                    c.drawCircle(17f, 10f, 1.4f, solid())
                }
                Icon.PEN_3D -> {
                    // ★ قلم سه‌بعدی متحرک: مکعب ایزومتریک + قلم کج + جرقه (هم‌خانوادهٔ آیکون قلم متحرک)
                    val p = line(1.5f)
                    // مکعب
                    poly(c, p, true, 8.5f, 10f, 13.3f, 12.75f, 13.3f, 18.25f, 8.5f, 21f, 3.7f, 18.25f, 3.7f, 12.75f)
                    poly(c, p, false, 3.7f, 12.75f, 8.5f, 15.5f, 13.3f, 12.75f)
                    c.drawLine(8.5f, 15.5f, 8.5f, 21f, p)
                    poly(c, solid(0.35f), true, 8.5f, 10f, 13.3f, 12.75f, 8.5f, 15.5f, 3.7f, 12.75f)
                    // قلم
                    val pp = line(1.6f)
                    c.save()
                    c.rotate(35f, 16f, 8f)
                    c.drawRoundRect(RectF(14f, 1.5f, 18f, 11.5f), 1.2f, 1.2f, pp)
                    c.drawLine(14f, 5f, 18f, 5f, pp)
                    poly(c, solid(0.9f), true, 14f, 11.5f, 18f, 11.5f, 16f, 15f)
                    c.restore()
                    val f = solid()
                    sparkle(c, 4.5f, 5f, 2.1f, f)
                    sparkle(c, 21f, 18.5f, 1.6f, f)
                }
                Icon.PEN_3D_STATIC -> {
                    // ★ قلم سه‌بعدی ثابت: مکعب ایزومتریک با وجه‌های پُر + قلم کج (بدون جرقهٔ متحرک)
                    val p = line(1.5f)
                    poly(c, p, true, 8.5f, 10f, 13.3f, 12.75f, 13.3f, 18.25f, 8.5f, 21f, 3.7f, 18.25f, 3.7f, 12.75f)
                    poly(c, p, false, 3.7f, 12.75f, 8.5f, 15.5f, 13.3f, 12.75f)
                    c.drawLine(8.5f, 15.5f, 8.5f, 21f, p)
                    poly(c, solid(0.35f), true, 8.5f, 10f, 13.3f, 12.75f, 8.5f, 15.5f, 3.7f, 12.75f)
                    poly(c, solid(0.6f), true, 8.5f, 15.5f, 13.3f, 12.75f, 13.3f, 18.25f, 8.5f, 21f)
                    val pp = line(1.6f)
                    c.save()
                    c.rotate(35f, 16f, 8f)
                    c.drawRoundRect(RectF(14f, 1.5f, 18f, 11.5f), 1.2f, 1.2f, pp)
                    c.drawLine(14f, 5f, 18f, 5f, pp)
                    poly(c, solid(0.9f), true, 14f, 11.5f, 18f, 11.5f, 16f, 15f)
                    c.restore()
                }
                Icon.MATERIAL -> {
                    // ★ متریال: کاشی بافت‌دار + کرهٔ براق
                    val p = line(1.6f)
                    c.drawRoundRect(RectF(3f, 3f, 21f, 21f), 3.5f, 3.5f, p)
                    val t = line(1.1f)
                    t.alpha = (t.alpha * 0.55f).toInt()
                    c.drawLine(3.8f, 11f, 11f, 3.8f, t)
                    c.drawLine(3.8f, 17f, 17f, 3.8f, t)
                    c.drawLine(7f, 20.2f, 20.2f, 7f, t)
                    c.drawLine(13f, 20.2f, 20.2f, 13f, t)
                    c.drawCircle(13f, 13f, 5f, solid(0.9f))
                    val g = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = 1.2f
                        strokeCap = Paint.Cap.ROUND
                        color = Color.WHITE
                        alpha = alphaValue
                    }
                    c.drawArc(RectF(9.8f, 9.8f, 16.2f, 16.2f), 200f, 70f, false, g)
                }
                Icon.ROTATE_3D -> {
                    // ★ مکعب با پیکان چرخش دور آن
                    val p = line(1.5f)
                    poly(c, p, true, 12f, 7.5f, 16.3f, 10f, 16.3f, 15f, 12f, 17.5f, 7.7f, 15f, 7.7f, 10f)
                    poly(c, p, false, 7.7f, 10f, 12f, 12.5f, 16.3f, 10f)
                    c.drawLine(12f, 12.5f, 12f, 17.5f, p)
                    poly(c, solid(0.35f), true, 12f, 7.5f, 16.3f, 10f, 12f, 12.5f, 7.7f, 10f)
                    val q = line(1.6f)
                    c.drawArc(RectF(2.5f, 2.5f, 21.5f, 21.5f), 200f, 130f, false, q)
                    poly(c, q, false, 19.6f, 4.6f, 21f, 7.4f, 17.9f, 7.6f)
                    c.drawArc(RectF(2.5f, 2.5f, 21.5f, 21.5f), 20f, 130f, false, q)
                    poly(c, q, false, 4.4f, 19.4f, 3f, 16.6f, 6.1f, 16.4f)
                }
                Icon.SOUND -> {
                    // ★ بلندگو با موج صدا
                    poly(c, solid(), true, 4f, 9.5f, 8f, 9.5f, 12.5f, 5.5f, 12.5f, 18.5f, 8f, 14.5f, 4f, 14.5f)
                    val q = line(1.7f)
                    c.drawArc(RectF(8.5f, 8f, 16f, 16f), -50f, 100f, false, q)
                    c.drawArc(RectF(6f, 4.5f, 20f, 19.5f), -50f, 100f, false, q)
                }
                Icon.MUTE -> {
                    // ★ بلندگو با ضربدر
                    poly(c, solid(), true, 3f, 9.5f, 7f, 9.5f, 11.5f, 5.5f, 11.5f, 18.5f, 7f, 14.5f, 3f, 14.5f)
                    val q = line(1.8f)
                    c.drawLine(15f, 9f, 21f, 15f, q)
                    c.drawLine(21f, 9f, 15f, 15f, q)
                }
                Icon.RELIEF -> {
                    // ★ سه‌بعدی‌سازی: خط برجسته با ضخامت (سایهٔ پشت) و برق
                    val back = line(3.6f)
                    back.alpha = (back.alpha * 0.45f).toInt()
                    val wave = Path().apply {
                        moveTo(3.5f, 14f)
                        cubicTo(7f, 5f, 11f, 5f, 12f, 11f)
                        cubicTo(13f, 17f, 17f, 17f, 20.5f, 8f)
                    }
                    c.save(); c.translate(1.2f, 2.2f); c.drawPath(wave, back); c.restore()
                    c.drawPath(wave, line(3.6f))
                    val g = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = 1.1f
                        strokeCap = Paint.Cap.ROUND
                        color = Color.WHITE
                        alpha = alphaValue
                    }
                    c.save(); c.translate(-0.7f, -0.8f); c.drawPath(wave, g); c.restore()
                }
                Icon.MOVE_ART -> {
                    // ★ جابه‌جایی نقاشی: خط قلم‌مو + پیکان‌های چهارجهته
                    val p = line(1.8f)
                    c.drawPath(Path().apply {
                        moveTo(2.5f, 10f)
                        cubicTo(5f, 2.5f, 10f, 2.5f, 11.5f, 8f)
                    }, p)
                    val q = line(1.6f)
                    c.drawLine(16.5f, 11.5f, 16.5f, 21.5f, q)
                    c.drawLine(11.5f, 16.5f, 21.5f, 16.5f, q)
                    poly(c, q, false, 14.9f, 13.2f, 16.5f, 11.5f, 18.1f, 13.2f)
                    poly(c, q, false, 14.9f, 19.8f, 16.5f, 21.5f, 18.1f, 19.8f)
                    poly(c, q, false, 13.2f, 14.9f, 11.5f, 16.5f, 13.2f, 18.1f)
                    poly(c, q, false, 19.8f, 14.9f, 21.5f, 16.5f, 19.8f, 18.1f)
                }
                Icon.TEXT_EDIT -> {
                    // ★ ویرایش متن مستقل: حرف + مداد
                    val tp = base().apply {
                        textSize = 15f
                        typeface = Typeface.DEFAULT_BOLD
                        textAlign = Paint.Align.CENTER
                    }
                    c.drawText("A", 8f, 17.5f, tp)
                    val pencil = line(3f)
                    c.drawLine(15f, 16f, 20.5f, 7.5f, pencil)
                    poly(c, solid(0.9f), true, 13.8f, 17.6f, 15.2f, 15.4f, 16.6f, 17f)
                }
                Icon.TEXT_FX -> {
                    // ★ افکت متن: حرف + جرقه
                    val tp = base().apply {
                        textSize = 15f
                        typeface = Typeface.DEFAULT_BOLD
                        textAlign = Paint.Align.CENTER
                    }
                    c.drawText("A", 9f, 18f, tp)
                    sparkle(c, 18f, 7f, 4.5f, solid())
                    sparkle(c, 20f, 16f, 2.5f, solid(0.8f))
                }
                Icon.TEXT_DELETE -> {
                    // ★ حذف متن مستقل: حرف + علامت ضربدر
                    val tp = base().apply {
                        textSize = 15f
                        typeface = Typeface.DEFAULT_BOLD
                        textAlign = Paint.Align.CENTER
                    }
                    c.drawText("A", 8f, 17.5f, tp)
                    val x = line(2f)
                    c.drawLine(14f, 6f, 21f, 13f, x)
                    c.drawLine(21f, 6f, 14f, 13f, x)
                }
            }
        }
    }

    // ---------- کاشی پیش‌نمایش قلم ----------

    fun penTile(context: Context, pen: DesignPen, colorStyle: PenColorStyle, sizePx: Int): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val s = sizePx.toFloat()
        val rect = RectF(0f, 0f, s, s)
        val corner = s * 0.2f
        val bg = Paint(Paint.ANTI_ALIAS_FLAG)
        bg.color = 0xFF0B0B10.toInt()
        bg.style = Paint.Style.FILL
        c.drawRoundRect(rect, corner, corner, bg)

        val clip = Path()
        clip.addRoundRect(rect, corner, corner, Path.Direction.CW)
        c.clipPath(clip)

        if (pen.kind == PenKind.ERASER) {
            val ic = VecIcon(Icon.ERASER, 0xFFFF80AB.toInt(), null, null, (s * 0.62f).toInt())
            val inset = (s * 0.19f).toInt()
            ic.setBounds(inset, inset, sizePx - inset, sizePx - inset)
            ic.draw(c)
            return bmp
        }

        if (FreeDesignPensAvestan.owns(pen.id)) {
            FreeDesignPensAvestan.drawTile(c, pen, s, colorStyle.firstColor())
            return bmp
        }

        val cx = s * 0.5f
        val cy = s * 0.38f
        val r = s * 0.2f
        val strokeSize = s * 0.075f

        val head = ArrayList<StrokePoint>()
        val steps = 44
        for (i in 0..steps) {
            val th = i / steps.toFloat() * (2.0 * PI).toFloat() * 1.05f
            val rr = r * (0.78f + 0.22f * sin(5f * th))
            head.add(StrokePoint(cx + rr * cos(th), cy + rr * sin(th), i * 12L))
        }

        val stem = ArrayList<StrokePoint>()
        val sy0 = cy + r * 0.95f
        val sy1 = s * 0.9f
        for (i in 0..14) {
            val u = i / 14f
            stem.add(StrokePoint(cx + s * 0.03f * sin(u * PI.toFloat()), sy0 + u * (sy1 - sy0), i * 12L))
        }

        val my = sy0 + 0.55f * (sy1 - sy0)
        val leafL = ArrayList<StrokePoint>()
        val leafR = ArrayList<StrokePoint>()
        for (i in 0..10) {
            val u = i / 10f
            val dy = -sin(u * PI.toFloat()) * s * 0.05f - u * s * 0.03f
            leafL.add(StrokePoint(cx - u * s * 0.17f, my + dy, i * 12L))
            leafR.add(StrokePoint(cx + u * s * 0.17f, my + dy, i * 12L))
        }

        val parts = listOf(head, stem, leafL, leafR)
        for ((k, pts) in parts.withIndex()) {
            try {
                FreeDesignPens.drawStyled(c, pts, pen, colorStyle, strokeSize, 255, Random(11 + k))
            } catch (_: Throwable) {
            }
        }
        return bmp
    }
}
