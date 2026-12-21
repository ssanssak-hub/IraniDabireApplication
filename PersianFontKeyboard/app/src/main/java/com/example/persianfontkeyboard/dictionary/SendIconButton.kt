package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.widget.ImageView
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.ThemeManager

/**
 * دکمهٔ گردِ ارسال مثل تلگرام: دایرهٔ رنگ تأکید با هواپیمای کاغذی.
 * همهٔ کادرهای نوشتن (تالارها، پیام‌های ذخیره‌شده، پنل وویس) از همین یک دکمه استفاده می‌کنند تا یک‌شکل بمانند.
 */
object SendIconButton {

    /** [paddingDp] فاصلهٔ هواپیما تا لبهٔ دایره است. */
    fun create(ctx: Context, paddingDp: Int = 10): ImageView {
        val d = ctx.resources.displayMetrics.density
        val accent = ThemeManager.themeColor(ctx, R.attr.appAccent)
        val onAccent = ThemeManager.themeColor(ctx, R.attr.appOnAccent)
        return ImageView(ctx).apply {
            setImageResource(R.drawable.ic_send_telegram)
            imageTintList = ColorStateList.valueOf(onAccent)
            scaleType = ImageView.ScaleType.FIT_CENTER
            val p = (paddingDp * d).toInt()
            // هواپیما کمی به راست/بالا متمایل است؛ ۱dp جابه‌جایی آن را وسط دایره می‌نشاند
            setPadding(p, p, p, p)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(accent)
            }
            // جهت هواپیما در RTL هم عوض نمی‌شود (مثل خود تلگرام)
            layoutDirection = android.view.View.LAYOUT_DIRECTION_LTR
            isClickable = true
            isFocusable = true
        }
    }
}
