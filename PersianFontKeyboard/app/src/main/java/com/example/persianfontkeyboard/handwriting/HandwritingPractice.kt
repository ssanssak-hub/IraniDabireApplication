package com.example.persianfontkeyboard.handwriting

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.appcompat.app.AlertDialog
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.ThemeManager

/** تمرین دست‌خط: نمونه کم‌رنگ زیر است و کاربر با انگشت از روی آن می‌نویسد. چیزی ذخیره نمی‌شود. */
object HandwritingPractice {

    @SuppressLint("ClickableViewAccessibility")
    private class TraceView(ctx: Context) : View(ctx) {
        private val path = Path()
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 5f * resources.displayMetrics.density
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = ThemeManager.themeColor(ctx, R.attr.appAccent)
        }

        fun clear() {
            path.reset()
            invalidate()
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    parent.requestDisallowInterceptTouchEvent(true)
                    path.moveTo(e.x, e.y)
                    path.lineTo(e.x + 0.1f, e.y)
                }
                MotionEvent.ACTION_MOVE -> path.lineTo(e.x, e.y)
            }
            invalidate()
            return true
        }

        override fun onDraw(canvas: Canvas) = canvas.drawPath(path, paint)
    }

    fun show(act: Activity, shape: HandwritingShape) {
        val trace = TraceView(act)
        val box = FrameLayout(act).apply {
            val h = (260 * resources.displayMetrics.density).toInt()
            addView(HandwritingView(act).apply { setShape(shape); alpha = 0.25f }, FrameLayout.LayoutParams(-1, h))
            addView(trace, FrameLayout.LayoutParams(-1, h))
        }
        val dialog = AlertDialog.Builder(act)
            .setTitle(AppLang.t("تمرین دست‌خط", "Handwriting practice"))
            .setView(box)
            .setNeutralButton(AppLang.t("پاک کردن", "Clear"), null)
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .create()
        dialog.show()
        // «پاک کردن» پنجره را نبندد
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener { trace.clear() }
    }
}
