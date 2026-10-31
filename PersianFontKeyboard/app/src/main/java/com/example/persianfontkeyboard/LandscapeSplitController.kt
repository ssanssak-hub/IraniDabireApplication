package com.example.persianfontkeyboard

import android.content.res.Configuration
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout

/**
 * چیدمان پویای «عمودی ⇄ افقی» برای صفحه‌هایی که چرخش را خودشان مدیریت می‌کنند
 * (android:configChanges) و به همین دلیل با چرخش دوباره ساخته نمی‌شوند؛ پس layout-land برایشان
 * هیچ‌وقت بارگذاری نمی‌شد و همان چیدمان عمودی در صفحهٔ افقی کش می‌آمد (بوم/عکس/پیش‌نمایش به
 * یک نوار باریک تبدیل می‌شد و ابزارها کل ارتفاع را می‌خوردند).
 *
 * این کلاس همان View‌های موجود را (بدون ساخت دوبارهٔ آن‌ها؛ پس همهٔ listenerها، حالت بوم،
 * undo و … دست‌نخورده می‌ماند) جابه‌جا می‌کند:
 *  - عمودی: همه زیر هم، مثل قبل.
 *  - افقی: ستون اصلی ([main] + [mainExtras]) در یک سمت و [side] در ستون کناری، کنار هم.
 *
 * @param root          والد عمودی که همهٔ Viewهای زیر قبلاً داخلش اضافه شده‌اند
 * @param main          View اصلی (بوم/عکس/پیش‌نمایش)؛ فضای باقی‌ماندهٔ ستون اصلی را می‌گیرد
 * @param side          Viewهایی که در حالت افقی به ستون کناری می‌روند (به همین ترتیب)
 * @param fraction      نسبت عرض ستون کناری به عرض صفحه
 * @param mainExtras    Viewهایی که در حالت افقی زیر [main] در همان ستون اصلی می‌مانند
 * @param sideScrolls   اگر true ستون کناری خودش قابل‌اسکرول است (برای چند ابزار پشت‌سرهم).
 *                      اگر خود [side] یک ScrollView/RecyclerView باشد false بدهید.
 * @param sideParamsInLandscape برای Viewهایی که در ستون کناری پارامتر چیدمان دیگری می‌خواهند
 */
class LandscapeSplitController(
    private val root: LinearLayout,
    private val main: View,
    private val side: List<View>,
    private val fraction: Float = 0.42f,
    private val mainExtras: List<View> = emptyList(),
    private val sideScrolls: Boolean = true,
    private val sideParamsInLandscape: (View, ViewGroup.LayoutParams) -> ViewGroup.LayoutParams =
        { _, original -> original }
) {
    private val ctx = root.context

    private val mainLp: ViewGroup.LayoutParams = main.layoutParams
    private val extraLps: List<ViewGroup.LayoutParams> = mainExtras.map { it.layoutParams }
    private val sideLps: List<ViewGroup.LayoutParams> = side.map { it.layoutParams }

    private val body = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        isBaselineAligned = false
    }
    private val leftColumn = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    private val inner = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    private val pane: SidePaneScrollView? =
        if (sideScrolls) SidePaneScrollView(ctx).apply {
            widthFraction = fraction
            isVerticalScrollBarEnabled = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            addView(
                inner,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        } else null

    /** آیا چیدمان فعلی افقی است؟ */
    var isLandscape: Boolean = false
        private set

    init {
        body.addView(
            leftColumn,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        )
        if (pane != null) {
            body.addView(
                pane,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
        } else {
            val w = fraction.coerceIn(0.1f, 0.9f)
            body.addView(
                inner,
                LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    w / (1f - w)
                )
            )
        }
    }

    /** چیدمان را با جهت فعلی صفحه هماهنگ می‌کند (بی‌اثر است اگر تغییری لازم نباشد). */
    fun sync(config: Configuration = ctx.resources.configuration) {
        update(config.orientation == Configuration.ORIENTATION_LANDSCAPE)
    }

    fun update(landscape: Boolean) {
        if (landscape == isLandscape) return
        if (landscape) toLandscape() else toPortrait()
        isLandscape = landscape
    }

    private fun detach(v: View) {
        (v.parent as? ViewGroup)?.removeView(v)
    }

    private fun toLandscape() {
        val index = root.indexOfChild(main).coerceAtLeast(0)
        detach(main)
        mainExtras.forEach { detach(it) }
        side.forEach { detach(it) }

        leftColumn.addView(
            main,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).also { lp ->
                (mainLp as? ViewGroup.MarginLayoutParams)?.let {
                    lp.setMargins(it.leftMargin, it.topMargin, it.rightMargin, it.bottomMargin)
                }
            }
        )
        mainExtras.forEachIndexed { i, v -> leftColumn.addView(v, extraLps[i]) }
        side.forEachIndexed { i, v -> inner.addView(v, sideParamsInLandscape(v, sideLps[i])) }

        root.addView(
            body,
            index,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )
    }

    private fun toPortrait() {
        val index = root.indexOfChild(body).coerceAtLeast(0)
        detach(body)
        leftColumn.removeAllViews()
        inner.removeAllViews()

        root.addView(main, index, mainLp)
        mainExtras.forEachIndexed { i, v -> root.addView(v, index + 1 + i, extraLps[i]) }
        side.forEachIndexed { i, v -> root.addView(v, index + 1 + mainExtras.size + i, sideLps[i]) }
    }
}
