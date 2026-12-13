package com.example.persianfontkeyboard.mediatext

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.widget.TooltipCompat
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.ThemeManager

/**
 * نوار آیکونِ «موتورها» که بالای کادر متنِ بخش «متن ← صدا» می‌نشیند.
 *
 * هر آیکون یک میان‌بر به صفحهٔ همان موتور است (تبدیل صدا به متن، دست‌خط شخصی، موتور گفتار، موتور ترجمه)
 * تا بدون بیرون‌رفتن از این صفحه، موتورِ لازم برای متن را باز و تنظیم کنی.
 */
object EngineIconBar {

    /** یک آیکون: [emoji] نماد، [titleFa]/[titleEn] نام برای راهنمای کوتاه (نگه‌داشتن انگشت). */
    class Item(
        val emoji: String,
        val titleFa: String,
        val titleEn: String,
        val onClick: () -> Unit
    )

    private fun dp(ctx: Context, v: Int): Int = (v * ctx.resources.displayMetrics.density).toInt()

    /**
     * [edit] را با نوار آیکونِ [items] در یک کادر گرد می‌پیچد و آن کادر را برمی‌گرداند.
     * پس‌زمینه و حاشیهٔ خودِ EditText برداشته می‌شود و به کادر بیرونی می‌رود تا یکپارچه دیده شود.
     */
    fun wrap(ctx: Context, edit: EditText, items: List<Item>): View {
        val surface = ThemeManager.themeColor(ctx, R.attr.appSurface)
        val border = ThemeManager.themeColor(ctx, R.attr.appSecondaryText)

        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = AppLang.layoutDirection
            background = GradientDrawable().apply {
                setColor(surface)
                cornerRadius = dp(ctx, 10).toFloat()
                setStroke(dp(ctx, 1), border)
            }
        }

        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            setPadding(dp(ctx, 6), dp(ctx, 4), dp(ctx, 6), dp(ctx, 2))
        }
        for (it in items) row.addView(iconView(ctx, it), LinearLayout.LayoutParams(dp(ctx, 38), dp(ctx, 38)).apply {
            marginEnd = dp(ctx, 6)
        })
        box.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // خط جداکنندهٔ ظریف بین نوار و متن
        box.addView(View(ctx).apply { setBackgroundColor((border and 0x00FFFFFF) or 0x33000000) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 1)).apply {
                marginStart = dp(ctx, 8); marginEnd = dp(ctx, 8)
            })

        edit.background = null
        (edit.parent as? ViewGroup)?.removeView(edit)
        box.addView(edit, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return box
    }

    private fun iconView(ctx: Context, item: Item): TextView {
        val title = AppLang.t(item.titleFa, item.titleEn)
        return TextView(ctx).apply {
            text = item.emoji
            textSize = 19f
            gravity = Gravity.CENTER
            setTypeface(Typeface.DEFAULT)
            background = GradientDrawable().apply {
                setColor(ThemeManager.themeColor(ctx, R.attr.appBackground))
                cornerRadius = dp(ctx, 10).toFloat()
            }
            isClickable = true
            isFocusable = true
            contentDescription = title
            TooltipCompat.setTooltipText(this, title)
            setOnClickListener { item.onClick() }
        }
    }
}
