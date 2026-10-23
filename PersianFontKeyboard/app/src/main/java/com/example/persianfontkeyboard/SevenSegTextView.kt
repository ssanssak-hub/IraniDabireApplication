package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Canvas
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatTextView

/**
 * TextView با قابلیت «خاموش/روشن» شدن متن، مثل ارقام دیجیتالی یخچال و ساعت.
 * فقط خودِ متن نامرئی می‌شود؛ پس‌زمینه و اندازهٔ کادر ثابت می‌مانند و چیدمان نمی‌پرد.
 */
class SevenSegTextView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = androidx.appcompat.R.attr.textViewStyle
) : AppCompatTextView(context, attrs, defStyleAttr) {

    /** true = متن دیده می‌شود (روشن)؛ false = خاموش. */
    var lit: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    override fun onDraw(canvas: Canvas) {
        if (lit) super.onDraw(canvas)
    }
}
