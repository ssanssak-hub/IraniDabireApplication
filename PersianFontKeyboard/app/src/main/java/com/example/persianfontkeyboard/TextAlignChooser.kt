package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog

/**
 * کادر انتخاب «تراز متن» برای میانبر «تراز متن».
 *
 * چهار گزینه همان گزینه‌های «تنظیمات متن ← تراز» هستند ([TextSettings.alignLabels]):
 * ۰ راست، ۱ وسط، ۲ چپ، ۳ دوطرفه. هر گزینه آیکون خودش را دارد و گزینهٔ فعلی با «✓» مشخص می‌شود.
 */
object TextAlignChooser {

    /** آیکون هر گزینه، به همان ترتیب [TextSettings.alignLabels]. */
    val ICONS: IntArray = intArrayOf(
        R.drawable.ic_sc_align_right,
        R.drawable.ic_sc_align_center,
        R.drawable.ic_sc_align_left,
        R.drawable.ic_sc_align_justify
    )

    fun show(ctx: Context, current: Int, onPick: (Int) -> Unit) {
        val density = ctx.resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density + 0.5f).toInt()
        val textColor = ThemeManager.themeColor(ctx, R.attr.appText)

        val list = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }
        var dialog: AlertDialog? = null
        for (i in TextSettings.alignLabels.indices) {
            val selected = i == current
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(4), dp(6), dp(4), dp(6))
                isClickable = true
                setOnClickListener {
                    dialog?.dismiss()
                    onPick(i)
                }
            }
            row.addView(
                ImageView(ctx).apply {
                    setImageResource(ICONS[i])
                    setColorFilter(textColor)
                },
                LinearLayout.LayoutParams(dp(28), dp(28))
            )
            row.addView(
                TextView(ctx).apply {
                    text = if (selected) TextSettings.alignLabels[i] + "  ✓" else TextSettings.alignLabels[i]
                    textSize = 15f
                    setTextColor(textColor)
                    if (selected) setTypeface(typeface, Typeface.BOLD)
                    setPadding(dp(12), 0, dp(12), 0)
                },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
            list.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        val created = AlertDialog.Builder(ctx)
            .setTitle(AppLang.t("تراز متن", "Text alignment"))
            .setView(list)
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .create()
        dialog = created
        created.showStyled(MenuTarget.TEXT_SETTINGS)
    }
}
