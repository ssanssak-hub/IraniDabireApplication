package com.example.persianfontkeyboard

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView

/**
 * ستون کناری قابل‌اسکرول برای طرح‌های افقی (landscape).
 *
 * - عرضش همیشه [widthFraction] از عرض والد است (نه وابسته به محتوا)، پس با چرخش و تغییر
 *   اندازهٔ صفحه به‌صورت پویا تنظیم می‌شود.
 * - اگر همهٔ فرزندان محتوایش GONE باشند (مثلاً کاربر نوار ابزارها را بسته)، عرضش صفر می‌شود
 *   تا بوم/ویرایشگر کنارش تمام عرض را بگیرد؛ بدون اینکه کد صفحه چیزی دربارهٔ این ستون بداند.
 */
class SidePaneScrollView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : ScrollView(context, attrs) {

    /** نسبت عرض ستون به عرض والد (۰ تا ۱). */
    var widthFraction: Float = 0.42f

    private fun hasVisibleContent(): Boolean {
        val content = getChildAt(0) as? ViewGroup ?: return false
        for (i in 0 until content.childCount) {
            if (content.getChildAt(i).visibility != View.GONE) return true
        }
        return false
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (!hasVisibleContent()) {
            setMeasuredDimension(0, MeasureSpec.getSize(heightMeasureSpec))
            return
        }
        val parentWidth = MeasureSpec.getSize(widthMeasureSpec)
        val target = (parentWidth * widthFraction).toInt().coerceAtLeast(1)
        super.onMeasure(
            MeasureSpec.makeMeasureSpec(target, MeasureSpec.EXACTLY),
            heightMeasureSpec
        )
    }
}
