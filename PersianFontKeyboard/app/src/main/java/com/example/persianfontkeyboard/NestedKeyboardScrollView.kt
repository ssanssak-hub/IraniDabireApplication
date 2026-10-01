package com.example.persianfontkeyboard

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.widget.ScrollView

/**
 * ScrollView داخلی برای کیبورد اختصاصی که داخل ScrollView صفحه قرار می‌گیرد.
 *
 * بدون این کلاس، ScrollView بیرونی لمس را قبل از ScrollView داخلی می‌گیرد و کیبورد
 * «خشک» می‌شود و ردیف‌های پایین (بقیهٔ کاراکترها) هرگز قابل دیدن نیستند.
 * با هر لمسِ داخل کیبورد، به والدها می‌گوییم دخالت نکنند تا کیبورد خودش اسکرول شود.
 */
class NestedKeyboardScrollView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = android.R.attr.scrollViewStyle
) : ScrollView(context, attrs, defStyleAttr) {

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (canScrollVertically(-1) || canScrollVertically(1) || contentIsTallerThanView()) {
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                parent?.requestDisallowInterceptTouchEvent(false)
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun contentIsTallerThanView(): Boolean {
        val child = getChildAt(0) ?: return false
        return child.height > height - paddingTop - paddingBottom
    }
}
