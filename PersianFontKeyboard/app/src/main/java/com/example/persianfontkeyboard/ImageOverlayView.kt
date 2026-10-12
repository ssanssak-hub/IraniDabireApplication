package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View

/**
 * نمایش عکس انتخاب‌شده و یک متن قابل‌جابه‌جایی روی آن، با فونت انتخابی کاربر.
 * با کشیدن انگشت روی عکس، متن جابه‌جا می‌شود. renderFinalBitmap() نسخه‌ی
 * نهایی (عکس + متن) را در رزولوشن واقعی عکس، نه اندازه‌ی نمایش روی صفحه،
 * برای ذخیره برمی‌گرداند.
 */
class ImageOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var bitmap: Bitmap? = null
    private var imageColorMatrix: ColorMatrix? = null
    private var text: String = ""
    private var textColor: Int = Color.WHITE
    private var textSizeSp: Float = 28f
    private var textTypeface: Typeface = Typeface.DEFAULT

    // موقعیت متن به‌صورت نسبی (۰ تا ۱) نسبت به کادر عکس؛ با تغییر اندازه‌ی نما همچنان درست می‌ماند
    private var relX = 0.5f
    private var relY = 0.5f

    private var imageRect = RectF()
    private var dragging = false
    private var showChecker = false

    private val checkerPaint = Paint()

    private val previewPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }

    fun setImage(bmp: Bitmap, keepPosition: Boolean = false) {
        bitmap = bmp
        if (!keepPosition) {
            relX = 0.5f
            relY = 0.5f
        }
        invalidate()
    }

    /** افکت رنگی روی عکس؛ null افکت را پاک می‌کند. */
    fun setPhotoColorMatrix(matrix: ColorMatrix?) {
        imageColorMatrix = matrix
        invalidate()
    }

    /** موقعیت متن به‌صورت نسبی (۰ تا ۱) نسبت به کادر عکس. */
    fun setTextRelPosition(x: Float, y: Float) {
        relX = x.coerceIn(0f, 1f)
        relY = y.coerceIn(0f, 1f)
        invalidate()
    }

    /** برای عکس‌های شفاف (استیکر): زیر عکس صفحه‌ی شطرنجی کشیده می‌شود تا شفافیت دیده شود. */
    fun setShowChecker(show: Boolean) {
        showChecker = show
        invalidate()
    }

    fun setText(newText: String) {
        text = newText
        invalidate()
    }

    fun getCurrentText(): String = text

    fun saveState(out: android.os.Bundle) {
        out.putString("overlay_text", text)
        out.putInt("text_color", textColor)
        out.putFloat("overlay_rel_x", relX)
        out.putFloat("overlay_rel_y", relY)
    }

    fun restoreState(state: android.os.Bundle?) {
        if (state == null) return
        text = state.getString("overlay_text", text)
        textColor = state.getInt("text_color", textColor)
        relX = state.getFloat("overlay_rel_x", relX)
        relY = state.getFloat("overlay_rel_y", relY)
        invalidate()
    }

    fun setTextColor(color: Int) {
        textColor = color
        invalidate()
    }

    fun setTextSizeSp(sp: Float) {
        textSizeSp = sp
        invalidate()
    }

    fun setTypefaceForText(tf: Typeface) {
        textTypeface = tf
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val bmp = bitmap ?: return

        val viewW = width.toFloat()
        val viewH = height.toFloat()
        if (viewW <= 0f || viewH <= 0f) return

        val bmpRatio = bmp.width.toFloat() / bmp.height.toFloat()
        val viewRatio = viewW / viewH
        val drawW: Float
        val drawH: Float
        if (bmpRatio > viewRatio) {
            drawW = viewW
            drawH = viewW / bmpRatio
        } else {
            drawH = viewH
            drawW = viewH * bmpRatio
        }
        val left = (viewW - drawW) / 2f
        val top = (viewH - drawH) / 2f
        imageRect = RectF(left, top, left + drawW, top + drawH)
        if (showChecker) drawChecker(canvas, imageRect)
        val photoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            imageColorMatrix?.let { colorFilter = ColorMatrixColorFilter(it) }
        }
        canvas.drawBitmap(bmp, null, imageRect, photoPaint)

        if (text.isNotEmpty()) {
            previewPaint.color = textColor
            previewPaint.typeface = textTypeface
            previewPaint.textSize = textSizeSp * resources.displayMetrics.density
            val cx = imageRect.left + relX * imageRect.width()
            val cy = imageRect.top + relY * imageRect.height()
            drawMultilineText(canvas, previewPaint, cx, cy)
        }
    }

    private fun drawChecker(canvas: Canvas, rect: RectF) {
        val cell = 12f * resources.displayMetrics.density
        canvas.save()
        canvas.clipRect(rect)
        var row = 0
        var y = rect.top
        while (y < rect.bottom) {
            var col = 0
            var x = rect.left
            while (x < rect.right) {
                checkerPaint.color = if ((row + col) % 2 == 0) Color.parseColor("#E0E0E0") else Color.parseColor("#FAFAFA")
                canvas.drawRect(x, y, x + cell, y + cell, checkerPaint)
                x += cell
                col++
            }
            y += cell
            row++
        }
        canvas.restore()
    }

    private fun drawMultilineText(canvas: Canvas, paint: Paint, cx: Float, cy: Float) {
        val lines = text.split("\n")
        val fm = paint.fontMetrics
        val lineHeight = fm.descent - fm.ascent
        var startY = cy - (lineHeight * lines.size) / 2f - fm.ascent
        for (line in lines) {
            canvas.drawText(line, cx, startY, paint)
            startY += lineHeight
        }
    }

    /** نسخه‌ی نهایی برای ذخیره: همان عکس اصلی + متن، اما در رزولوشن واقعی عکس */
    fun renderFinalBitmap(): Bitmap? {
        val bmp = bitmap ?: return null
        val output = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val photoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            imageColorMatrix?.let { colorFilter = ColorMatrixColorFilter(it) }
        }
        canvas.drawBitmap(bmp, 0f, 0f, photoPaint)

        if (text.isNotEmpty() && imageRect.width() > 0f) {
            val scale = output.width.toFloat() / imageRect.width()
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textColor
                typeface = textTypeface
                textAlign = Paint.Align.CENTER
                textSize = textSizeSp * resources.displayMetrics.density * scale
            }
            val cx = relX * output.width
            val cy = relY * output.height
            drawMultilineText(canvas, paint, cx, cy)
        }
        return output
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (text.isEmpty() || bitmap == null) return super.onTouchEvent(event)
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                dragging = true
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragging && imageRect.width() > 0f && imageRect.height() > 0f) {
                    relX = ((event.x - imageRect.left) / imageRect.width()).coerceIn(0f, 1f)
                    relY = ((event.y - imageRect.top) / imageRect.height()).coerceIn(0f, 1f)
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragging = false
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
