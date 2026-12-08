package com.example.persianfontkeyboard

import androidx.appcompat.app.AlertDialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import android.graphics.drawable.GradientDrawable

/** انتخاب‌گر تصویری پس‌زمینه‌ها؛ پیش‌نمایش هر طرح را قبل از انتخاب نشان می‌دهد. */
object FreeDesignBackgroundPicker {

    private const val PREFS = "app_prefs"
    private const val KEY_SCOPE_CANVAS = "free_design_bg_scope_canvas"
    private const val KEY_SCOPE_EDITOR = "free_design_bg_scope_editor"

    fun show(context: Context, onSelected: (String) -> Unit) {
        var dialog: AlertDialog? = null
        val density = context.resources.displayMetrics.density
        fun dp(v: Int) = (v * density + .5f).toInt()
        val grid = GridLayout(context).apply {
            columnCount = 2
            useDefaultMargins = false
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }

        // اگر ویرایشگر اصلی پس‌زمینه دارد، همین‌جا هم می‌شود حذفش کرد
        if (KeyboardBackgroundManager.hasBackground(context)) {
            val remove = Button(context).apply {
                text = AppLang.t("حذف پس‌زمینهٔ ویرایشگر اصلی", "Remove the main editor background")
                isAllCaps = false
                setOnClickListener {
                    KeyboardBackgroundManager.removeMainEditorBackground(context)
                    Toast.makeText(
                        context,
                        AppLang.t("پس‌زمینهٔ ویرایشگر اصلی حذف شد", "The main editor background was removed"),
                        Toast.LENGTH_SHORT
                    ).show()
                    dialog?.dismiss()
                }
            }
            grid.addView(remove, GridLayout.LayoutParams().apply {
                width = GridLayout.LayoutParams.MATCH_PARENT
                height = GridLayout.LayoutParams.WRAP_CONTENT
                columnSpec = GridLayout.spec(0, 2, 1f)
                setMargins(dp(4), dp(4), dp(4), dp(4))
            })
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
                    showLookDialog(context, preset.id, preset.title, onSelected)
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
     * پنجرهٔ اعمال طرح (بعد از انتخاب هر طرح): پیش‌نمایش زنده، انتخاب جلوهٔ متحرک (یا بدون جلوه)،
     * و انتخاب اینکه روی کجا اعمال شود: بوم طراحی آزاد، ویرایشگر اصلی اپلیکیشن، یا هر دو (پیش‌فرض).
     * جلوه، چه انتخاب شود چه نه، روی هر جایی که تیک خورده اعمال می‌شود.
     */
    private fun showLookDialog(context: Context, presetId: String, title: String, onSelected: (String) -> Unit) {
        FreeDesignNatureSettings.load(context)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val density = context.resources.displayMetrics.density
        fun dp(v: Int) = (v * density + .5f).toInt()
        val textColor = ThemeManager.themeColor(context, R.attr.appText)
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

        // ---- محل اعمال
        box.addView(TextView(context).apply {
            text = AppLang.t("اعمال روی:", "Apply to:")
            setTextColor(textColor)
            setPadding(0, dp(10), 0, 0)
        })
        val cbCanvas = CheckBox(context).apply {
            text = AppLang.t("بوم طراحی آزاد", "Free Design canvas")
            setTextColor(textColor)
            isChecked = prefs.getBoolean(KEY_SCOPE_CANVAS, true)
        }
        val cbEditor = CheckBox(context).apply {
            text = AppLang.t("ویرایشگر اصلی اپلیکیشن (کادر متن و کیبورد)", "The app's main editor (text box and keyboard)")
            setTextColor(textColor)
            isChecked = prefs.getBoolean(KEY_SCOPE_EDITOR, true)
        }
        box.addView(cbCanvas)
        box.addView(cbEditor)

        // ---- جلوه
        box.addView(TextView(context).apply {
            text = AppLang.t("جلوهٔ متحرک (اختیاری):", "Animated effect (optional):")
            setTextColor(textColor)
            setPadding(0, dp(10), 0, dp(4))
        })
        val chips = ArrayList<TextView>()
        fun styleChip(tv: TextView, selected: Boolean) {
            tv.background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(if (selected) 0xFF00695C.toInt() else 0x22000000)
            }
            tv.setTextColor(if (selected) Color.WHITE else textColor)
        }
        val chipRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        for (fx in FreeDesignBackgroundFx.all) {
            val tv = TextView(context).apply {
                text = fx.title
                textSize = 12.5f
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(7), dp(12), dp(7))
                setOnClickListener {
                    curFx = fx.id
                    chips.forEachIndexed { i, c -> styleChip(c, i == curFx) }
                    preview.fx = curFx
                    preview.invalidate()
                }
            }
            styleChip(tv, fx.id == curFx)
            chips.add(tv)
            chipRow.addView(tv, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(dp(3), 0, dp(3), 0) })
        }
        box.addView(HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(chipRow)
        })

        // ---- غلظت (فقط ویرایشگر اصلی)
        box.addView(TextView(context).apply {
            text = AppLang.t("غلظت پس‌زمینه در ویرایشگر اصلی (کمتر = متن خواناتر)", "Background strength in the main editor (lower = more readable text)")
            setTextColor(textColor)
            setPadding(0, dp(10), 0, 0)
        })
        box.addView(SeekBar(context).apply {
            max = 80
            progress = ((curAlpha - 0.2f) / 0.8f * 80f).toInt().coerceIn(0, 80)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    curAlpha = 0.2f + 0.8f * p / 80f
                    preview.alphaF = curAlpha
                    preview.invalidate()
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        })

        val dlg = AlertDialog.Builder(context)
            .setTitle(title)
            .setView(ScrollView(context).apply { addView(box) })
            .setPositiveButton(AppLang.t("اعمال", "Apply"), null)
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .create()
        dlg.setOnShowListener {
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val toCanvas = cbCanvas.isChecked
                val toEditor = cbEditor.isChecked
                if (!toCanvas && !toEditor) {
                    Toast.makeText(
                        context,
                        AppLang.t("دست‌کم یکی از دو مورد را انتخاب کنید", "Choose at least one of the two"),
                        Toast.LENGTH_SHORT
                    ).show()
                    return@setOnClickListener
                }
                prefs.edit().putBoolean(KEY_SCOPE_CANVAS, toCanvas).putBoolean(KEY_SCOPE_EDITOR, toEditor).apply()
                if (toEditor) {
                    KeyboardBackgroundManager.setMainEditorLook(context, curAlpha, curFx)
                    if (KeyboardBackgroundManager.applyPresetToMainEditor(context, presetId)) {
                        Toast.makeText(
                            context,
                            AppLang.t("پس‌زمینه در ویرایشگر اصلی هم اعمال شد", "The background was also applied to the main editor"),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
                // جلوه در شناسهٔ طرح ذخیره می‌شود؛ پس همراه پروژهٔ طراحی ذخیره و بازیابی می‌شود
                if (toCanvas) onSelected(FreeDesignBackgroundFx.compose(presetId, curFx))
                dlg.dismiss()
            }
        }
        dlg.show()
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
                FreeDesignBackgroundFx.draw(canvas, width.toFloat(), height.toFloat(), fx, FreeDesignBackgroundFx.clock(), a)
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
