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

        // گزینهٔ «اعمال پس‌زمینه در ویرایشگر اصلی اپلیکیشن»: اگر روشن باشد، طرح انتخاب‌شده
        // علاوه بر بوم طراحی، پس‌زمینهٔ ویرایشگر اصلی (کادر متن و کیبورد) هم می‌شود.
        val applyMain = android.widget.CheckBox(context).apply {
            text = AppLang.t("اعمال پس‌زمینه در ویرایشگر اصلی اپلیکیشن", "Apply the background in the app's main editor")
            setTextColor(ThemeManager.themeColor(context, R.attr.appText))
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        grid.addView(applyMain, GridLayout.LayoutParams().apply {
            width = GridLayout.LayoutParams.MATCH_PARENT
            height = GridLayout.LayoutParams.WRAP_CONTENT
            columnSpec = GridLayout.spec(0, 2, 1f)
            setMargins(dp(4), dp(4), dp(4), dp(4))
        })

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
                    if (applyMain.isChecked) showEditorPreview(context, preset.id, onSelected)
                    else onSelected(preset.id)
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

    /**
     * پیش‌نمایش پشت متن و کیبورد ویرایشگر اصلی؛ با لغزندهٔ شدت و انتخاب جلوهٔ متحرک.
     * «اعمال» هم ویرایشگر اصلی و هم بوم طراحی را تنظیم می‌کند؛ «فقط بوم» ویرایشگر را دست نمی‌زند.
     */
    private fun showEditorPreview(context: Context, presetId: String, onSelected: (String) -> Unit) {
        FreeDesignNatureSettings.load(context)
        val density = context.resources.displayMetrics.density
        fun dp(v: Int) = (v * density + .5f).toInt()
        var curAlpha = KeyboardBackgroundManager.mainEditorAlpha(context)
        var curFx = KeyboardBackgroundManager.mainEditorFx(context)
        val preview = EditorPreview(context, presetId).apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(230))
            this.alphaF = curAlpha
            this.fx = curFx
        }
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        box.addView(preview)
        box.addView(TextView(context).apply {
            text = AppLang.t("غلظت پس‌زمینه (کمتر = متن خواناتر)", "Background strength (lower = more readable text)")
            setPadding(0, dp(10), 0, 0)
        })
        box.addView(android.widget.SeekBar(context).apply {
            max = 80
            progress = ((curAlpha - 0.2f) / 0.8f * 80f).toInt().coerceIn(0, 80)
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: android.widget.SeekBar?, p: Int, fromUser: Boolean) {
                    curAlpha = 0.2f + 0.8f * p / 80f
                    preview.alphaF = curAlpha
                    preview.invalidate()
                }
                override fun onStartTrackingTouch(s: android.widget.SeekBar?) {}
                override fun onStopTrackingTouch(s: android.widget.SeekBar?) {}
            })
        })
        val names = arrayOf(
            AppLang.t("بدون جلوه", "No effect"), AppLang.t("باران", "Rain"),
            AppLang.t("برف", "Snow"), AppLang.t("برگ‌های ریزان", "Falling leaves")
        )
        val group = android.widget.RadioGroup(context).apply { orientation = android.widget.RadioGroup.HORIZONTAL }
        for ((i, n) in names.withIndex()) {
            group.addView(android.widget.RadioButton(context).apply { id = 2000 + i; text = n; textSize = 12f; isChecked = (i == curFx) })
        }
        group.setOnCheckedChangeListener { _, id ->
            curFx = (id - 2000).coerceIn(0, 3)
            preview.fx = curFx
            preview.invalidate()
        }
        box.addView(group)
        AlertDialog.Builder(context)
            .setTitle(AppLang.t("پیش‌نمایش در ویرایشگر اصلی", "Main editor preview"))
            .setView(ScrollView(context).apply { addView(box) })
            .setPositiveButton(AppLang.t("اعمال", "Apply")) { _, _ ->
                KeyboardBackgroundManager.setMainEditorLook(context, curAlpha, curFx)
                if (KeyboardBackgroundManager.applyPresetToMainEditor(context, presetId)) {
                    android.widget.Toast.makeText(
                        context,
                        AppLang.t("پس‌زمینه در ویرایشگر اصلی هم اعمال شد", "The background was also applied to the main editor"),
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                }
                onSelected(presetId)
            }
            .setNeutralButton(AppLang.t("فقط بوم", "Canvas only")) { _, _ -> onSelected(presetId) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .show()
    }

    /** نمونهٔ کوچکِ ویرایشگر: متن نمونه و ردیف کلیدها روی پس‌زمینه، با همان جلوهٔ متحرک. */
    private class EditorPreview(context: Context, private val presetId: String) : View(context) {
        var alphaF = 1f
        var fx = 0
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val a = (alphaF * 255f).toInt().coerceIn(0, 255)
            canvas.drawColor(ThemeManager.themeColor(context, R.attr.appSurface))
            FreeDesignBackgroundPresets.draw(canvas, width, height, presetId, a)
            if (fx != 0) {
                FreeDesignNatureArt.backgroundFx(canvas, width.toFloat(), height.toFloat(), fx, (android.os.SystemClock.uptimeMillis() % 1_000_000L) / 1000f, a)
            }
            val d = resources.displayMetrics.density
            paint.style = Paint.Style.FILL
            paint.color = ThemeManager.themeColor(context, R.attr.appText)
            paint.textSize = 16f * d
            paint.textAlign = Paint.Align.RIGHT
            canvas.drawText(AppLang.t("نمونهٔ متن در ویرایشگر اصلی", "Sample text in the main editor"), width - 12f * d, 30f * d, paint)
            canvas.drawText(AppLang.t("این‌جا متن شما نوشته می‌شود", "Your text is written here"), width - 12f * d, 56f * d, paint)
            paint.color = 0x33000000
            val top = height * 0.58f
            val kw = (width - 16f * d) / 8f
            for (row in 0 until 3) for (col in 0 until 8) {
                val x = 8f * d + col * kw
                val y = top + row * (height * 0.14f)
                canvas.drawRoundRect(x + 2f * d, y, x + kw - 2f * d, y + height * 0.11f, 6f * d, 6f * d, paint)
            }
            if (fx != 0) postInvalidateOnAnimation()
        }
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
