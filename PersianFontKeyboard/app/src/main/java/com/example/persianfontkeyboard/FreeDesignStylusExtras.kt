package com.example.persianfontkeyboard

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import com.example.persianfontkeyboard.stylus.InkPoint
import com.example.persianfontkeyboard.stylus.ShapeSnap
import com.example.persianfontkeyboard.stylus.SnapShape
import com.example.persianfontkeyboard.stylus.StylusSettings
import com.example.persianfontkeyboard.stylus.StylusSystemActivity
import kotlin.math.hypot

/**
 * ابزارهای کمکی «سامانه قلم نوری» در طراحی آزاد:
 *  - خواندن شیب و جهت قلم از MotionEvent برای ذخیره روی خود نقطه‌های ضربه ([StrokePoint.tilt] و [StrokePoint.orient])
 *  - صاف‌کردن شکل (خط، بیضی، مستطیل) با نگه‌داشتن قلم در پایان خط؛ همان تشخیص شکل ماژول قلم نوری
 *    ([ShapeSnap]) و طبق تنظیم «صاف‌کردن شکل» آن. خطِ ساخته‌شده به یک «شکل» تبدیل می‌شود و با «برگرداندن»
 *    به حالت قبل می‌رود. فقط برای قلم نوری و در ابزار قلم؛ با تقارن (سه خط هم‌زمان) کار نمی‌کند.
 *  - «رنگ بعدی» در حرکات هوایی: چرخش روی چند رنگ پیش‌فرض
 *  - پنجرهٔ کوچک تنظیمات قلم نوری در طراحی آزاد + میانبر به تنظیمات کامل
 */
object FreeDesignStylusExtras {

    private const val HOLD_MS = 550L
    private const val MOVE_PX = 10f

    private var anchorX = 0f
    private var anchorY = 0f
    private var lastMoveMs = 0L
    private var lastAction = -1

    private var colorIdx = 0
    private val palette = intArrayOf(
        0xFF000000.toInt(), 0xFFD32F2F.toInt(), 0xFF1976D2.toInt(), 0xFF388E3C.toInt(),
        0xFFF9A825.toInt(), 0xFF6A1B9A.toInt(), 0xFF5D4037.toInt(), 0xFFFFFFFF.toInt()
    )

    // ---------------------------------------------------------------- شیب و جهت برای ذخیره روی نقطه‌ها

    private fun isStylusTool(t: Int): Boolean =
        t == MotionEvent.TOOL_TYPE_STYLUS || t == MotionEvent.TOOL_TYPE_ERASER

    fun tiltOf(e: MotionEvent, i: Int): Float =
        if (isStylusTool(e.getToolType(i))) e.getAxisValue(MotionEvent.AXIS_TILT, i) else -1f

    fun orientOf(e: MotionEvent, i: Int): Float =
        if (isStylusTool(e.getToolType(i))) e.getAxisValue(MotionEvent.AXIS_ORIENTATION, i) else Float.NaN

    fun tiltOfH(e: MotionEvent, i: Int, h: Int): Float =
        if (isStylusTool(e.getToolType(i))) e.getHistoricalAxisValue(MotionEvent.AXIS_TILT, i, h) else -1f

    fun orientOfH(e: MotionEvent, i: Int, h: Int): Float =
        if (isStylusTool(e.getToolType(i))) e.getHistoricalAxisValue(MotionEvent.AXIS_ORIENTATION, i, h) else Float.NaN

    // ---------------------------------------------------------------- صاف‌کردن شکل

    /** از بلوک دریافت رویداد قلم صدا زده می‌شود: تشخیص اینکه قلم کنار پایان خط متوقف مانده یا نه. */
    fun trackHold(e: MotionEvent, now: Long) {
        var si = -1
        for (i in 0 until e.pointerCount) {
            if (isStylusTool(e.getToolType(i))) {
                si = i
                break
            }
        }
        if (si < 0) return
        lastAction = e.actionMasked
        val x = e.getX(si)
        val y = e.getY(si)
        if (e.actionMasked == MotionEvent.ACTION_DOWN || e.actionMasked == MotionEvent.ACTION_POINTER_DOWN) {
            anchorX = x
            anchorY = y
            lastMoveMs = now
            return
        }
        if (hypot(x - anchorX, y - anchorY) > MOVE_PX) {
            anchorX = x
            anchorY = y
            lastMoveMs = now
        }
    }

    /** بعد از رهاکردن قلم: اگر متوقف مانده بود و خط شبیه خط/بیضی/مستطیل بود، آن را با شکل جایگزین می‌کند. */
    fun maybeSnap(v: View, canvas: FreeDesignCanvasView, s: StylusSettings, allowed: Boolean) {
        if (!allowed || !s.shapeSnap) return
        if (lastAction != MotionEvent.ACTION_UP) return
        if (canvas.tool != FreeDesignCanvasView.Tool.DRAW) return
        if (SystemClock.uptimeMillis() - lastMoveMs < HOLD_MS) return
        lastAction = -1
        v.post {
            try {
                val last = canvas.strokes.lastOrNull() ?: return@post
                val g = last.group
                if (canvas.strokes.count { it.group == g } != 1) return@post
                if (FreeDesignPens.byId(last.penId).kind == PenKind.ERASER) return@post
                val ink = last.points.map { InkPoint(it.x, it.y, it.pressure, it.t) }
                val shape = ShapeSnap.detect(ink) ?: return@post
                canvas.undo()
                when (shape) {
                    is SnapShape.Line ->
                        canvas.addShape(FreeDesignShapeType.LINE, shape.a.x, shape.a.y, shape.b.x, shape.b.y)
                    is SnapShape.Ellipse ->
                        canvas.addShape(
                            FreeDesignShapeType.OVAL,
                            shape.cx - shape.rx, shape.cy - shape.ry, shape.cx + shape.rx, shape.cy + shape.ry
                        )
                    is SnapShape.Rect ->
                        canvas.addShape(FreeDesignShapeType.RECTANGLE, shape.l, shape.t, shape.r, shape.b)
                }
                if (s.haptics) v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            } catch (_: Exception) {
            }
        }
    }

    // ---------------------------------------------------------------- رنگ بعدی (حرکت هوایی)

    fun nextColor(canvas: FreeDesignCanvasView) {
        colorIdx = (colorIdx + 1) % palette.size
        canvas.useDefaultPenStyle = false
        canvas.penStyle = PenColorStyle.solid(palette[colorIdx])
        canvas.invalidate()
    }

    // ---------------------------------------------------------------- تنظیمات

    fun showSettings(act: Activity) {
        val items = arrayOf(
            AppLang.t("فعال بودن قلم نوری در طراحی آزاد", "Stylus system in Free Design"),
            AppLang.t("رعایت «رفتار انگشت» (فقط‌قلم / جابه‌جایی)", "Follow the finger mode (pen only / pan)")
        )
        val checked = booleanArrayOf(FreeDesignStylus.isEnabled(act), FreeDesignStylus.honorFingerMode(act))
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("قلم نوری", "Stylus"))
            .setMultiChoiceItems(items, checked) { _, which, on ->
                if (which == 0) FreeDesignStylus.setEnabled(act, on) else FreeDesignStylus.setHonorFingerMode(act, on)
            }
            .setPositiveButton(AppLang.t("باشه", "OK"), null)
            .setNeutralButton(AppLang.t("تنظیمات کامل", "Full settings")) { _, _ ->
                act.startActivity(Intent(act, StylusSystemActivity::class.java))
            }
            .show()
    }
}
