package com.example.persianfontkeyboard.dictionary

import android.app.Activity
import android.app.Dialog
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.EmojiFontManager
import com.example.persianfontkeyboard.EmojiText
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.TextColorManager
import com.example.persianfontkeyboard.ThemeManager

/**
 * پنجرهٔ منوی پیام مثل تلگرام: بالای پیام یک نوار «واکنش سریع» و زیر آن فهرست گزینه‌ها (پاسخ، کپی لینک، …).
 * پیامِ لمس‌شده بین این دو دیده می‌شود. نوار واکنش دو ردیف دارد: «ثابت» و «متحرک»؛ هر کاربر می‌تواند از هر ردیف یکی بزند
 * (دو واکنش روی یک پیام). نوع هر ردیف (ایموجی یا استیکر) را کاربر با ⚙ تعیین می‌کند.
 */
object TalarMessageMenu {

    class Item(val label: String, val destructive: Boolean = false, val action: () -> Unit)

    class Spec(
        /** واکنش‌های سریعِ ردیف «ثابت»؛ هر رشته یک ایموجی یا توکن ایموجی/استیکر سفارشی. */
        val reactions: List<String>,
        /** واکنش ثابتِ فعلی من روی این پیام (برجسته می‌شود). */
        val myReaction: String?,
        /** واکنش‌های سریعِ ردیف «متحرک»؛ خالی = ردیف نشان داده نمی‌شود. */
        val animReactions: List<String>,
        /** واکنش متحرکِ فعلی من روی این پیام. */
        val myAnimReaction: String?,
        /** پیام کمکی زیر نوار (مثلاً «پک متحرکی نصب نیست»)؛ null = بدون پیام. */
        val hint: String?,
        val onReact: (String) -> Unit,
        val onReactAnim: (String) -> Unit,
        /** ➕ همهٔ ایموجی‌ها */
        val onMore: () -> Unit,
        /** ⚙ انتخاب نوع واکنش‌ها */
        val onKindSettings: () -> Unit,
        val items: List<Item>
    )

    /** ScrollView با سقف ارتفاع (برای فهرست بلند گزینه‌ها در صفحه‌های کوتاه). */
    private class MaxHeightScroll(act: Activity, private val maxH: Int) : ScrollView(act) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(maxH, MeasureSpec.AT_MOST))
        }
    }

    fun show(act: Activity, anchor: View, mine: Boolean, spec: Spec) {
        if (act.isFinishing) return
        val dm = act.resources.displayMetrics
        val d = dm.density
        fun dp(v: Int) = (v * d).toInt()
        fun color(attr: Int) = ThemeManager.themeColor(act, attr)
        val textCol = TextColorManager.getColor(act)
        val surface = color(R.attr.appSurface)
        val accent = color(R.attr.appAccent)
        fun round(fill: Int, r: Int) = GradientDrawable().apply { setColor(fill); cornerRadius = dp(r).toFloat() }

        val dlg = Dialog(act, android.R.style.Theme_Translucent_NoTitleBar)
        val root = FrameLayout(act).apply {
            setBackgroundColor(0x66000000)
            setOnClickListener { dlg.dismiss() }
        }

        val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; alpha = 0f }
        // جهت مطلق (نه START/END): جای‌گذاریِ پایین هم با مختصات مطلق صفحه انجام می‌شود
        val side = if (mine) Gravity.RIGHT else Gravity.LEFT

        // ─── نوار واکنش سریع ───
        val face = EmojiFontManager.typeface(act)
        val strip = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        fun cell(text: String, sizeSp: Float, tint: Boolean, click: () -> Unit): TextView = TextView(act).apply {
            gravity = Gravity.CENTER
            textSize = sizeSp
            typeface = face
            EmojiText.setText(this, text)
            if (tint) background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor((accent and 0x00FFFFFF) or 0x44000000) }
            setOnClickListener { dlg.dismiss(); click() }
        }
        for (r in spec.reactions) {
            val shown = ReactionSource.displayForm(act, r)
            strip.addView(cell(shown, 26f, r == spec.myReaction) { spec.onReact(r) }, LinearLayout.LayoutParams(dp(40), dp(40)))
        }
        strip.addView(cell("➕", 20f, false) { spec.onMore() }, LinearLayout.LayoutParams(dp(40), dp(40)))
        strip.addView(cell("⚙️", 18f, false) { spec.onKindSettings() }, LinearLayout.LayoutParams(dp(36), dp(40)))
        val stripScroll = HorizontalScrollView(act).apply {
            isHorizontalScrollBarEnabled = false
            background = round(surface, 26)
            elevation = dp(6).toFloat()
            addView(strip)
        }
        col.addView(stripScroll, LinearLayout.LayoutParams(-2, -2).apply { gravity = side })

        // ردیف دوم: واکنش «متحرک» (جدا از ردیف ثابت؛ هر دو را می‌شود هم‌زمان زد)
        var animScroll: HorizontalScrollView? = null
        if (spec.animReactions.isNotEmpty()) {
            val animStrip = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(8), dp(6), dp(8), dp(6))
            }
            for (r in spec.animReactions) {
                val shown = ReactionSource.displayForm(act, r)
                animStrip.addView(cell(shown, 26f, r == spec.myAnimReaction) { spec.onReactAnim(r) }, LinearLayout.LayoutParams(dp(40), dp(40)))
            }
            animScroll = HorizontalScrollView(act).apply {
                isHorizontalScrollBarEnabled = false
                background = round(surface, 26)
                elevation = dp(6).toFloat()
                addView(animStrip)
            }
            col.addView(animScroll, LinearLayout.LayoutParams(-2, -2).apply { gravity = side; topMargin = dp(4) })
        }

        spec.hint?.let { h ->
            col.addView(
                TextView(act).apply {
                    text = h
                    textSize = 11f
                    setTextColor(Color.WHITE)
                    background = round(0xCC000000.toInt(), 10)
                    setPadding(dp(10), dp(4), dp(10), dp(4))
                    textDirection = View.TEXT_DIRECTION_FIRST_STRONG
                },
                LinearLayout.LayoutParams(-2, -2).apply { gravity = side; topMargin = dp(4) }
            )
        }

        // ─── نمای ثابتِ خود پیام (بین نوار و فهرست) ───
        val maxBubbleH = (dm.heightPixels * 0.30f).toInt()
        val snap: Bitmap? = try {
            if (anchor.width > 0 && anchor.height in 1..maxBubbleH)
                Bitmap.createBitmap(anchor.width, anchor.height, Bitmap.Config.ARGB_8888).also { anchor.draw(Canvas(it)) }
            else null
        } catch (_: Throwable) { null }
        if (snap != null) {
            col.addView(
                ImageView(act).apply { setImageBitmap(snap) },
                LinearLayout.LayoutParams(snap.width, snap.height).apply { gravity = side; topMargin = dp(6); bottomMargin = dp(6) }
            )
        } else {
            col.addView(View(act), LinearLayout.LayoutParams(1, dp(8)))
        }

        // ─── فهرست گزینه‌ها ───
        val list = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        for (item in spec.items) {
            list.addView(
                TextView(act).apply {
                    text = item.label
                    textSize = 15f
                    setTextColor(if (item.destructive) 0xFFE5484D.toInt() else textCol)
                    textDirection = AppLang.textDirection
                    setPadding(dp(18), dp(12), dp(18), dp(12))
                    minWidth = dp(220)
                    setOnClickListener { dlg.dismiss(); item.action() }
                },
                LinearLayout.LayoutParams(-1, -2)
            )
        }
        val scroller = MaxHeightScroll(act, (dm.heightPixels * 0.48f).toInt()).apply {
            background = round(surface, 16)
            elevation = dp(6).toFloat()
            isVerticalScrollBarEnabled = false
            addView(list)
        }
        col.addView(scroller, LinearLayout.LayoutParams(-2, -2).apply { gravity = side })

        root.addView(col, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.LEFT))
        dlg.setContentView(root)
        dlg.window?.apply {
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        }

        // جای‌گذاری پس از اندازه‌گیری: نوار درست بالای پیام، فهرست زیر آن؛ در صورت نیاز داخل صفحه کشیده می‌شود.
        root.viewTreeObserver.addOnGlobalLayoutListener(object : ViewTreeObserver.OnGlobalLayoutListener {
            override fun onGlobalLayout() {
                if (root.width == 0 || col.width == 0) return
                root.viewTreeObserver.removeOnGlobalLayoutListener(this)
                val rl = IntArray(2); root.getLocationOnScreen(rl)
                val al = IntArray(2); anchor.getLocationOnScreen(al)
                val ax = al[0] - rl[0]
                val ay = al[1] - rl[1]
                val m = dp(8)
                val stripH = stripScroll.height + (animScroll?.let { it.height + dp(4) } ?: 0) + (spec.hint?.let { dp(26) } ?: 0)
                val snapGap = dp(6)
                var top = ay - stripH - (if (snap != null) snapGap else 0)
                top = top.coerceIn(m, maxOf(m, root.height - col.height - m))
                var left = if (mine) ax + anchor.width - col.width else ax
                left = left.coerceIn(m, maxOf(m, root.width - col.width - m))
                (col.layoutParams as FrameLayout.LayoutParams).apply { leftMargin = left; topMargin = top }
                col.requestLayout()
                col.alpha = 1f
            }
        })
        dlg.show()
    }
}
