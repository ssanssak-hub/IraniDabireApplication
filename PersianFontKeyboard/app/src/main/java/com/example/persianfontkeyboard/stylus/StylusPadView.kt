package com.example.persianfontkeyboard.stylus

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.example.persianfontkeyboard.AppLang

/**
 * صفحهٔ «واسنجی و آزمون فشار»:
 *  • بالا: نمودار زندهٔ فشار خام در طول زمان (هرچه محکم‌تر بفشارید بالاتر می‌رود).
 *  • پایین: منحنی پاسخ (فشار خام ← ضخامت مؤثر) با نقطهٔ زنده؛ با تنظیم منحنی/حساسیت هم‌زمان عوض می‌شود.
 * نمونه‌های فشار به [calibrator] داده می‌شوند.
 */
class StylusPadView(context: Context) : View(context) {

    val calibrator = PressureCalibrator()

    var curve: PressureCurve = PressureCurve.NORMAL
        set(v) { field = v; invalidate() }
    var sensitivity: Float = 1f
        set(v) { field = v; invalidate() }
    var customMax: Float = 1f
        set(v) { field = v; invalidate() }

    var onSample: ((Float) -> Unit)? = null

    private val ring = FloatArray(220)
    private var ringN = 0
    private var live = 0f
    private var peak = 0f

    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x14808080 }
    private val axis = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x66808080; strokeWidth = 2f; style = Paint.Style.STROKE }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1E88E5.toInt(); strokeWidth = 4f; style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND }
    private val curveLine = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF43A047.toInt(); strokeWidth = 5f; style = Paint.Style.STROKE }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE53935.toInt(); style = Paint.Style.FILL }
    private val peakLine = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFB8C00.toInt(); strokeWidth = 3f; style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF888888.toInt(); textSize = 28f }
    private val path = Path()
    private val rect = RectF()

    fun resetTrace() {
        ringN = 0
        live = 0f
        peak = 0f
        calibrator.reset()
        invalidate()
    }

    private fun push(p: Float) {
        live = p
        if (p > peak) peak = p
        ring[ringN % ring.size] = p
        ringN++
        calibrator.add(p)
        onSample?.invoke(p)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                push(e.getPressure(0))
            }
            MotionEvent.ACTION_MOVE -> {
                for (h in 0 until e.historySize) push(e.getHistoricalPressure(0, h))
                push(e.getPressure(0))
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                live = 0f
                // یک صفر در نمودار تا پایان لمس مشخص شود
                ring[ringN % ring.size] = 0f
                ringN++
            }
        }
        invalidate()
        return true
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val pad = 14f
        val split = h * 0.46f

        // --- نمودار زمانی
        rect.set(pad, pad, w - pad, split - pad)
        c.drawRoundRect(rect, 16f, 16f, bg)
        c.drawText(AppLang.t("فشار خام در زمان", "Raw pressure over time"), rect.left + 10f, rect.top + 30f, text)
        val n = minOf(ringN, ring.size)
        if (n > 1) {
            path.reset()
            val start = if (ringN > ring.size) ringN % ring.size else 0
            for (i in 0 until n) {
                val v = ring[(start + i) % ring.size]
                val x = rect.left + rect.width() * i / (ring.size - 1).toFloat()
                val y = rect.bottom - rect.height() * v.coerceIn(0f, 1f)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            c.drawPath(path, line)
        }
        if (peak > 0f) {
            val y = rect.bottom - rect.height() * peak.coerceIn(0f, 1f)
            c.drawLine(rect.left, y, rect.right, y, peakLine)
            c.drawText(AppLang.t("بیشینه ", "Peak ") + "${(peak * 100).toInt()}%", rect.right - 190f, y - 8f, text)
        }

        // --- منحنی پاسخ
        rect.set(pad, split + pad, w - pad, h - pad)
        c.drawRoundRect(rect, 16f, 16f, bg)
        c.drawText(AppLang.t("منحنی پاسخ (فشار ← ضخامت)", "Response curve (pressure → width)"), rect.left + 10f, rect.top + 30f, text)
        c.drawLine(rect.left, rect.bottom, rect.right, rect.bottom, axis)
        c.drawLine(rect.left, rect.top, rect.left, rect.bottom, axis)
        path.reset()
        val steps = 40
        for (i in 0..steps) {
            val raw = i / steps.toFloat()
            val eff = StylusMath.applyCurve(raw, curve, sensitivity, customMax)
            val x = rect.left + rect.width() * raw
            val y = rect.bottom - rect.height() * eff
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        c.drawPath(path, curveLine)
        if (live > 0f) {
            val eff = StylusMath.applyCurve(live, curve, sensitivity, customMax)
            c.drawCircle(rect.left + rect.width() * live.coerceIn(0f, 1f), rect.bottom - rect.height() * eff, 12f, dot)
        }
    }
}
