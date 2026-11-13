package com.example.persianfontkeyboard

import androidx.appcompat.app.AlertDialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.Gravity
import android.view.View
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.graphics.drawable.GradientDrawable

/** انتخاب‌گر تصویری پس‌زمینه‌ها؛ پیش‌نمایش هر طرح را قبل از انتخاب نشان می‌دهد. */
object FreeDesignBackgroundPicker {

    fun show(context: Context, onSelected: (String) -> Unit) {
        var dialog: AlertDialog? = null
        val density = context.resources.displayMetrics.density
        fun dp(v: Int) = (v * density + .5f).toInt()
        val grid = GridLayout(context).apply {
            columnCount = 2
            useDefaultMargins = false
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }

        FreeDesignBackgroundPresets.all.forEach { preset ->
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(6), dp(6), dp(6), dp(6))
                background = GradientDrawable().apply {
                    cornerRadius = dp(12).toFloat()
                    setColor(0x16000000)
                }
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    dialog?.dismiss()
                    onSelected(preset.id)
                }
            }
            val preview = BackgroundPreview(context, preset.id).apply {
                layoutParams = LinearLayout.LayoutParams(-1, dp(105))
            }
            card.addView(preview)
            card.addView(TextView(context).apply {
                text = preset.title
                textSize = 12f
                gravity = Gravity.CENTER
                setPadding(0, dp(6), 0, dp(2))
                setTextColor(ThemeManager.themeColor(context, R.attr.appText))
                maxLines = 1
            })
            val lp = GridLayout.LayoutParams().apply {
                width = 0
                height = GridLayout.LayoutParams.WRAP_CONTENT
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(dp(4), dp(4), dp(4), dp(4))
            }
            grid.addView(card, lp)
        }

        val scroll = ScrollView(context).apply {
            isFillViewport = true
            addView(grid)
        }
        dialog = AlertDialog.Builder(context)
            .setTitle(AppLang.t("پس‌زمینه‌های آماده (${faCount(FreeDesignBackgroundPresets.all.size)})", "Ready backgrounds (${faCount(FreeDesignBackgroundPresets.all.size)})"))
            .setView(scroll)
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .show()
    }

    private class BackgroundPreview(context: Context, private val presetId: String) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            FreeDesignBackgroundPresets.draw(canvas, width, height, presetId, 255)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = resources.displayMetrics.density
            paint.color = 0x55FFFFFF
            canvas.drawRoundRect(1f, 1f, width - 1f, height - 1f, 12f, 12f, paint)
        }
    }
}
