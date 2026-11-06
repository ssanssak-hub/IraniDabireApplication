package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import kotlin.math.max

/**
 * لایهٔ واقعیت افزوده روی پیش‌نمایش دوربین: کادر دور هر واژه و ترجمه‌اش روی تصویر.
 * مختصات برچسب‌ها روی تصویر تحلیل‌شده است و اینجا با همان قاعدهٔ FILL_CENTER پیش‌نمایش به صفحه نگاشت می‌شود.
 */
class ArOverlayView(ctx: Context) : View(ctx) {

    class Label(val rect: RectF, val text: String, val found: Boolean)

    var labelTypeface: Typeface = Typeface.DEFAULT
        set(v) { field = v; textPaint.typeface = v; invalidate() }

    private var labels: List<Label> = emptyList()
    private var imgW = 0
    private var imgH = 0
    private var roi: RectF? = null

    private val d = resources.displayMetrics.density
    private val okPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 2f * d; color = 0xFF00E5A8.toInt()
    }
    private val missPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 2f * d; color = 0xFFFFB300.toInt()
    }
    private val roiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 1.5f * d; color = 0xCCFFFFFF.toInt()
        pathEffect = DashPathEffect(floatArrayOf(14f * d, 8f * d), 0f)
    }
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = 0xCC101418.toInt() }
    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt(); textSize = 15f * d
    }

    /** w×h = اندازهٔ تصویر تحلیل‌شده (پس از چرخش)؛ roi = ناحیهٔ نشانه‌گیری روی همان تصویر (یا null). */
    fun setFrame(w: Int, h: Int, region: RectF?) {
        imgW = w; imgH = h; roi = region
        invalidate()
    }

    fun setLabels(list: List<Label>) {
        labels = list
        invalidate()
    }

    private fun mapRect(r: RectF): RectF {
        val s = max(width / imgW.toFloat(), height / imgH.toFloat())
        val dx = (width - imgW * s) / 2f
        val dy = (height - imgH * s) / 2f
        return RectF(r.left * s + dx, r.top * s + dy, r.right * s + dx, r.bottom * s + dy)
    }

    /** شمارهٔ برچسبی که این نقطه روی آن است، یا -1. */
    fun hit(x: Float, y: Float): Int {
        if (imgW == 0 || imgH == 0 || width == 0) return -1
        for (i in labels.indices.reversed()) {
            val r = mapRect(labels[i].rect)
            r.inset(-10f * d, -22f * d)
            if (r.contains(x, y)) return i
        }
        return -1
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (imgW == 0 || imgH == 0 || width == 0 || height == 0) return
        roi?.let { canvas.drawRoundRect(mapRect(it), 14f * d, 14f * d, roiPaint) }
        val pad = 6f * d
        val maxW = width - 2f * pad
        for (l in labels) {
            val r = mapRect(l.rect)
            canvas.drawRect(r, if (l.found) okPaint else missPaint)
            val raw = l.text.ifBlank { "؟" }
            val txt = TextUtils.ellipsize(raw, textPaint, maxW - 2 * pad, TextUtils.TruncateAt.END).toString()
            val tw = textPaint.measureText(txt)
            val fm = textPaint.fontMetrics
            val th = fm.descent - fm.ascent
            var left = r.centerX() - tw / 2f - pad
            left = left.coerceIn(pad, max(pad, width - tw - 3 * pad))
            var top = r.top - th - 2 * pad - 4f * d
            if (top < pad) top = r.bottom + 4f * d
            val box = RectF(left, top, left + tw + 2 * pad, top + th + 2 * pad)
            canvas.drawRoundRect(box, 8f * d, 8f * d, bgPaint)
            canvas.drawText(txt, box.left + pad, box.top + pad - fm.ascent, textPaint)
        }
    }
}
