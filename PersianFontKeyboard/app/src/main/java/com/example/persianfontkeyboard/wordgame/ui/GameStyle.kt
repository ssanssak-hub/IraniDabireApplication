package com.example.persianfontkeyboard.wordgame.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import com.example.persianfontkeyboard.AncientGlyphs
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.TextColorManager
import com.example.persianfontkeyboard.ThemeManager
import com.example.persianfontkeyboard.dictionary.ThemedSpinnerAdapter
import com.example.persianfontkeyboard.wordgame.data.GameSettings
import com.example.persianfontkeyboard.wordgame.domain.GameText
import com.example.persianfontkeyboard.wordgame.domain.GameWord

/** رنگ‌ها و ابزار ساخت نما؛ همه از تم برنامه (روشن/تاریک) خوانده می‌شود. */
class GameStyle(val ctx: Context) {
    val green = 0xFF2E7D32.toInt()
    val red = 0xFFC62828.toInt()
    val gold = 0xFFD9A400.toInt()

    fun dp(v: Int): Int = (v * ctx.resources.displayMetrics.density).toInt()
    fun color(attr: Int): Int = ThemeManager.themeColor(ctx, attr)
    val text: Int get() = TextColorManager.getColor(ctx)
    val secondary: Int get() = color(R.attr.appSecondaryText)
    val surface: Int get() = color(R.attr.appSurface)
    val accent: Int get() = color(R.attr.appAccent)
    val onAccent: Int get() = color(R.attr.appOnAccent)
    val background: Int get() = color(R.attr.appBackground)

    fun roundBg(fill: Int, stroke: Int = 0, radiusDp: Int = 14): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(radiusDp).toFloat()
            if (stroke != 0) setStroke(dp(1), stroke)
        }

    fun lp(top: Int = 0, weight: Float = 0f): LinearLayout.LayoutParams =
        if (weight > 0f) LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight).apply { topMargin = dp(top) }
        else LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(top) }

    fun label(t: CharSequence, sp: Float = 13f, bold: Boolean = false, center: Boolean = false, dim: Boolean = false): TextView =
        TextView(ctx).apply {
            text = t
            textSize = sp
            setTextColor(if (dim) secondary else this@GameStyle.text)
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG_RTL
            setLineSpacing(0f, 1.2f)
            if (bold) setTypeface(Typeface.DEFAULT_BOLD)
            if (center) gravity = Gravity.CENTER_HORIZONTAL
        }

    fun card(): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        background = roundBg(surface)
        setPadding(dp(14), dp(12), dp(14), dp(12))
    }

    fun button(t: String, filled: Boolean = true, onClick: () -> Unit): Button = Button(ctx).apply {
        text = t
        textSize = 12.5f
        isAllCaps = false
        minHeight = dp(48)
        if (filled) {
            setTextColor(onAccent)
            backgroundTintList = ColorStateList.valueOf(accent)
        } else {
            setTextColor(this@GameStyle.text)
            backgroundTintList = ColorStateList.valueOf(surface)
        }
        setOnClickListener { onClick() }
    }

    fun spinner(items: List<String>): Spinner = Spinner(ctx).apply {
        adapter = ThemedSpinnerAdapter(ctx, items, text, surface)
        background = roundBg(surface, secondary, 10)
        minimumHeight = dp(48)
    }

    fun stars(n: Int): String = "★".repeat(n.coerceIn(0, 3)) + "☆".repeat(3 - n.coerceIn(0, 3))
}

/** فونت حروف بازی: فونت برنامه (دبیره‌ها) یا فونت پیش‌فرض گوشی، به انتخاب کاربر. */
object GameFonts {
    fun typeface(ctx: Context): Typeface =
        if (GameSettings.fontMode(ctx) == GameSettings.FONT_SYSTEM) Typeface.DEFAULT
        else AncientGlyphs.baseTypeface(ctx) ?: Typeface.DEFAULT

    /** آیا فونت انتخابی بعضی حرف‌های این واژه را ندارد (به‌جای حرف، مربع خالی می‌کشد)؟ */
    fun lacksGlyphs(ctx: Context, word: GameWord): Boolean {
        val p = android.graphics.Paint()
        p.typeface = typeface(ctx)
        return word.units.any { !p.hasGlyph(GameText.displayUnit(it)) }
    }
}
