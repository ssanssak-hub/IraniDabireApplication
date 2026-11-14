package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import kotlin.math.max

/**
 * چیدمان «روان» (Flow): فرزندان کنار هم می‌آیند و وقتی جا نشد، به سطر بعد می‌روند.
 * برای ردیف‌های چک‌باکس/دکمه که در زبان انگلیسی (متن‌های بلندتر) از صفحه بیرون می‌زدند.
 * جهت چیدمان (راست‌به‌چپ یا چپ‌به‌راست) از جهت صفحه پیروی می‌کند.
 */
class WrapLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : ViewGroup(context, attrs) {

    /** فاصلهٔ افقی و عمودی بین فرزندان (px). */
    var hSpacing: Int = 0
    var vSpacing: Int = 0

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val widthMode = MeasureSpec.getMode(widthSpec)
        val maxLineW = MeasureSpec.getSize(widthSpec) - paddingLeft - paddingRight

        var lineW = 0
        var lineH = 0
        var totalH = 0
        var widest = 0

        for (i in 0 until childCount) {
            val c = getChildAt(i)
            if (c.visibility == View.GONE) continue
            measureChildWithMargins(c, widthSpec, 0, heightSpec, 0)
            val lp = c.layoutParams as MarginLayoutParams
            val cw = c.measuredWidth + lp.leftMargin + lp.rightMargin
            val ch = c.measuredHeight + lp.topMargin + lp.bottomMargin

            if (lineW > 0 && widthMode != MeasureSpec.UNSPECIFIED && lineW + hSpacing + cw > maxLineW) {
                widest = max(widest, lineW)
                totalH += lineH + vSpacing
                lineW = 0
                lineH = 0
            }
            lineW += (if (lineW > 0) hSpacing else 0) + cw
            lineH = max(lineH, ch)
        }
        widest = max(widest, lineW)
        totalH += lineH

        setMeasuredDimension(
            resolveSize(widest + paddingLeft + paddingRight, widthSpec),
            resolveSize(totalH + paddingTop + paddingBottom, heightSpec)
        )
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val rtl = layoutDirection == View.LAYOUT_DIRECTION_RTL
        val innerW = (r - l) - paddingLeft - paddingRight

        var x = 0          // مسافت از «ابتدای» سطر (چپ در LTR، راست در RTL)
        var y = paddingTop
        var lineH = 0

        for (i in 0 until childCount) {
            val c = getChildAt(i)
            if (c.visibility == View.GONE) continue
            val lp = c.layoutParams as MarginLayoutParams
            val cw = c.measuredWidth + lp.leftMargin + lp.rightMargin
            val ch = c.measuredHeight + lp.topMargin + lp.bottomMargin

            if (x > 0 && x + cw > innerW) {
                y += lineH + vSpacing
                x = 0
                lineH = 0
            }
            val left = if (rtl) paddingLeft + innerW - x - cw + lp.leftMargin else paddingLeft + x + lp.leftMargin
            val top = y + lp.topMargin
            c.layout(left, top, left + c.measuredWidth, top + c.measuredHeight)

            x += cw + hSpacing
            lineH = max(lineH, ch)
        }
    }

    override fun generateDefaultLayoutParams(): LayoutParams =
        MarginLayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)

    override fun generateLayoutParams(attrs: AttributeSet?): LayoutParams =
        MarginLayoutParams(context, attrs)

    override fun generateLayoutParams(p: LayoutParams): LayoutParams = MarginLayoutParams(p)

    override fun checkLayoutParams(p: LayoutParams): Boolean = p is MarginLayoutParams
}
