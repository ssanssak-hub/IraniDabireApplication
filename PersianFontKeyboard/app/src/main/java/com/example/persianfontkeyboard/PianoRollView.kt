package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * پیانو‌رول: لمس خالی = نت جدید، لمس نت = حذف، کشیدن نت = جابه‌جایی،
 * کشیدن فضای خالی = پیمایش. هر ردیف یک ربع‌پرده و هر ستون یک‌شانزدهم است.
 */
class PianoRollView(context: Context, private val engine: ComposerEngine, private val inst: () -> Inst) : View(context) {
    private val d = resources.displayMetrics.density
    private val cw = 28 * d
    private val rh = 22 * d
    private val left = 56 * d
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11 * d }
    private var scrollCol = 0f
    private var topPitch = (engine.notes().maxOfOrNull { it.pitch } ?: 72f) + 2f
    private var downX = 0f
    private var downY = 0f
    private var startCol = 0f
    private var startTop = 0f
    private var grabbed: Note? = null
    private var moved = false
    /** کار لمس روی نت: ۰ حذف، ۱ تغییر طول، ۲ تغییر شدت. */
    var mode = 0
    private val names = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

    private fun colOf(n: Note) = n.frame.toFloat() / engine.stepFrames()
    private fun xOf(col: Float) = left + (col - scrollCol) * cw
    private fun yOf(pitch: Float) = (topPitch - pitch) * 2 * rh
    private fun pitchAt(y: Float) = topPitch - floor(y / rh) / 2f
    private fun colAt(x: Float) = floor((x - left) / cw + scrollCol).toInt().coerceAtLeast(0)

    private fun label(p: Float): String {
        val low = floor(p).toInt()
        return names[low.mod(12)] + (low / 12 - 1) + if (p - low > 0.25f) "+¼" else ""
    }

    override fun onDraw(canvas: Canvas) {
        for (r in 0..(height / rh).toInt()) {
            val p = topPitch - r / 2f
            paint.color = if (p % 1f == 0f) Color.rgb(48, 48, 56) else Color.rgb(36, 36, 42)
            canvas.drawRect(0f, r * rh, width.toFloat(), (r + 1) * rh - 1, paint)
            paint.color = Color.LTGRAY
            canvas.drawText(label(p), 4 * d, r * rh + rh * 0.7f, paint)
        }
        var col = scrollCol.toInt()
        while (xOf(col.toFloat()) < width) {
            paint.color = if (col % 4 == 0) Color.GRAY else Color.rgb(70, 70, 78)
            val x = xOf(col.toFloat())
            if (x >= left) canvas.drawLine(x, 0f, x, height.toFloat(), paint)
            col++
        }
        for (n in engine.notes()) {
            val x = xOf(colOf(n))
            if (x < left || x > width) continue
            paint.color = Color.HSVToColor((255 * n.vel).toInt(), floatArrayOf(n.inst.ordinal * 55f % 360f, 0.65f, 0.95f))
            canvas.drawRoundRect(x + 1, yOf(n.pitch) + 1, x + cw * maxOf(1, n.len) - 1, yOf(n.pitch) + rh - 1, 6f, 6f, paint)
        }
        drawPlayhead(canvas)
    }

    private fun drawPlayhead(canvas: Canvas) {
        val f = engine.playFrame()
        if (f < 0) return
        val x = xOf(f.toFloat() / engine.stepFrames())
        paint.color = Color.RED
        if (x >= left) canvas.drawRect(x, 0f, x + 2 * d, height.toFloat(), paint)
        postInvalidateDelayed(30)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y; startCol = scrollCol; startTop = topPitch; moved = false
                grabbed = engine.notes().lastOrNull {
                    e.x >= xOf(colOf(it)) && e.x < xOf(colOf(it)) + cw && abs(pitchAt(e.y) - it.pitch) < 0.1f
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (abs(e.x - downX) > 8 * d || abs(e.y - downY) > 8 * d) moved = true
                if (moved && grabbed == null) {
                    scrollCol = (startCol - (e.x - downX) / cw).coerceAtLeast(0f)
                    topPitch = (startTop + ((e.y - downY) / rh).roundToInt() / 2f).coerceIn(30f, 100f)
                }
            }
            MotionEvent.ACTION_UP -> {
                val old = grabbed
                if (e.x < left && !moved) return true
                val frame = colAt(e.x) * engine.stepFrames()
                if (old != null) {
                    engine.replace(old, when {
                        moved -> old.copy(frame = frame, pitch = pitchAt(e.y))
                        mode == 1 -> old.copy(len = when (old.len) { 0 -> 1; 1 -> 2; 2 -> 4; 4 -> 8; 8 -> 16; else -> 0 })
                        mode == 2 -> old.copy(vel = if (old.vel > 0.8f) 0.65f else if (old.vel > 0.5f) 0.4f else 1f)
                        else -> null
                    })
                } else if (!moved) {
                    val n = Note(frame, inst(), pitchAt(e.y))
                    engine.replace(null, n)
                    engine.hit(n.inst, n.pitch)
                }
                grabbed = null
            }
        }
        invalidate()
        return true
    }
}
