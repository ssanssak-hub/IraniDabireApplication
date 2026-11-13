package com.example.persianfontkeyboard

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

/**
 * پنجرهٔ مشترکِ «افزودن افکت» برای نوشتن روی عکس و طراحی آزاد.
 * فهرست خودکار از [TextEffectCatalog] می‌آید و هر افکت با پیش‌نمایش واقعی نشان داده می‌شود.
 */
object TextEffectPickerDialog {

    private class PreviewView(
        activity: AppCompatActivity,
        private val fx: SubtitleEffect,
        private val sample: String,
        private val tf: Typeface?,
        private val textColor: Int
    ) : View(activity) {
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1E1E24.toInt() }
        private val startMs = SystemClock.uptimeMillis()

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            canvas.drawRoundRect(RectF(0f, 0f, w, h), h * 0.15f, h * 0.15f, bgPaint)
            val size = h * 0.30f
            val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = size
                color = textColor
                typeface = tf ?: Typeface.DEFAULT_BOLD
                letterSpacing = TextFxStatic.extraLetterSpacing(fx)
            }
            val layout = StaticLayout.Builder.obtain(sample, 0, sample.length, tp, (w * 0.9f).toInt().coerceAtLeast(10))
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setIncludePad(false)
                .build()
            canvas.save()
            canvas.translate((w - layout.width) / 2f, (h * 0.42f - layout.height / 2f).coerceAtLeast(2f))
            val animated = TextFxStatic.isAnimated(fx)
            val clock = if (animated) SystemClock.uptimeMillis() - startMs else TextFxStatic.REST
            TextFxStatic.draw(canvas, layout, fx, textColor, size, 7, clock, true)
            canvas.restore()
            // پیش‌نمایش زنده: فقط تا وقتی ردیف دیده می‌شود بازکشی ادامه دارد
            if (animated) postInvalidateDelayed(40L)
        }
    }

    /**
     * @param offerApplyAll اگر true باشد گزینهٔ «اعمال روی همهٔ متن‌ها» هم نشان داده می‌شود
     * @param onPick افکت انتخابی و اینکه روی همهٔ متن‌ها اعمال شود یا نه
     */
    fun show(
        activity: AppCompatActivity,
        current: SubtitleEffect,
        sampleText: String,
        typeface: Typeface?,
        textColor: Int,
        offerApplyAll: Boolean,
        onPick: (SubtitleEffect, Boolean) -> Unit
    ) {
        if (activity.isFinishing) return
        TextEffectCatalog.sync(activity)
        val dm = activity.resources.displayMetrics
        fun dp(v: Int) = (v * dm.density).toInt()
        val fg = ThemeManager.themeColor(activity, R.attr.appText)
        val primary = Color.rgb(66, 165, 245)
        val sample = sampleText.replace("\n", " ").trim().take(14).ifEmpty { AppLang.t("متن نمونه", "Sample text") }

        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(4), dp(10), dp(8))
        }
        val applyAll = CheckBox(activity).apply { text = AppLang.t("اعمال روی همهٔ متن‌ها", "Apply to all texts"); setTextColor(fg) }
        if (offerApplyAll) box.addView(applyAll)

        var dialog: AlertDialog? = null
        fun header(t: String) = box.addView(TextView(activity).apply {
            text = t; textSize = 13.5f; setTextColor(primary); this.typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(4), dp(12), dp(4), dp(4))
        })
        fun row(fx: SubtitleEffect) {
            val r = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(8), dp(4), dp(8), dp(4))
                background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = dp(10).toFloat()
                    setStroke(dp(if (fx == current) 2 else 1), if (fx == current) primary else 0x55888888)
                }
                setOnClickListener { onPick(fx, offerApplyAll && applyAll.isChecked); dialog?.dismiss() }
            }
            r.addView(TextView(activity).apply {
                text = if (fx == SubtitleEffect.NONE) AppLang.t("بدون افکت", "No effect") else TextEffectCatalog.label(activity, fx)
                textSize = 12.5f; setTextColor(fg)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            r.addView(
                PreviewView(activity, fx, sample, typeface, textColor),
                LinearLayout.LayoutParams(dp(170), dp(70)).apply { marginStart = dp(8) }
            )
            box.addView(r, LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(2), 0, dp(2)) })
        }

        row(SubtitleEffect.NONE)
        header(AppLang.t("افکت‌های متحرک و ویژه", "Animated and special effects"))
        TextEffectCatalog.motion().forEach { row(it) }
        val styles = TextEffectCatalog.styles()
        if (styles.isNotEmpty()) {
            header(AppLang.t("جلوه‌های ثابت روی حروف", "Fixed effects on letters"))
            styles.forEach { row(it) }
        }

        val scroll = ScrollView(activity).apply { addView(box) }
        dialog = AlertDialog.Builder(activity)
            .setTitle(AppLang.t("افزودن افکت", "Add effect"))
            .setView(scroll)
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .create()
        dialog.setOnDismissListener { TextEffectCatalog.markSeen(activity) }
        dialog.showStyled(MenuTarget.TEXT_SETTINGS)
        dialog.window?.setLayout((dm.widthPixels * 0.94f).toInt(), (dm.heightPixels * 0.84f).toInt())
    }
}
