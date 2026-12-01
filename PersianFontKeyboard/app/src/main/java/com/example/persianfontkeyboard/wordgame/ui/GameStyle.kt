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
    val orange = 0xFFEF6C00.toInt()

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

    fun withAlpha(c: Int, alpha: Int): Int = (c and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)

    /** روشن‌تر (factor>1) یا تیره‌تر (factor<1) کردن یک رنگ. */
    fun shade(c: Int, factor: Float): Int {
        val a = (c ushr 24) and 0xFF
        val r = (((c shr 16) and 0xFF) * factor).toInt().coerceIn(0, 255)
        val g = (((c shr 8) and 0xFF) * factor).toInt().coerceIn(0, 255)
        val b = ((c and 0xFF) * factor).toInt().coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun gradientBg(top: Int, bottom: Int, radiusDp: Int = 14, stroke: Int = 0): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(top, bottom)).apply {
            cornerRadius = dp(radiusDp).toFloat()
            if (stroke != 0) setStroke(dp(1), stroke)
        }

    /** برچسب گرد کوچک (چیپ). */
    fun chip(t: CharSequence, fill: Int, textColor: Int, sp: Float = 11.5f): TextView =
        TextView(ctx).apply {
            text = t
            textSize = sp
            setTextColor(textColor)
            setTypeface(Typeface.DEFAULT_BOLD)
            gravity = Gravity.CENTER
            background = roundBg(fill, 0, 12)
            setPadding(dp(10), dp(3), dp(10), dp(3))
        }

    /** کارت برجسته با گرادیان ملایم و سایه. */
    fun elevatedCard(): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        background = gradientBg(shade(surface, 1.06f), shade(surface, 0.96f), 16, withAlpha(secondary, 60))
        elevation = dp(3).toFloat()
        setPadding(dp(14), dp(12), dp(14), dp(12))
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

    private fun lacks(tf: Typeface, word: GameWord): Boolean {
        val p = android.graphics.Paint()
        p.typeface = tf
        return word.units.any { !p.hasGlyph(GameText.displayUnit(it)) }
    }

    /**
     * فونتِ همین واژه: فونت انتخابی کاربر؛ ولی اگر فونت برنامه حرف‌های این زبان/خط را نداشته باشد (مثلاً بعضی خط‌های
     * لاتین، سیریلیک، ارمنی، گرجی، هیروگلیف…) و فونت گوشی داشته باشد، خودکار فونت گوشی به کار می‌رود تا به‌جای حرف
     * مربع خالی دیده نشود. بدین ترتیب هر زبان و خطی که به فرهنگ واژگان اضافه شود قابل‌خواندن می‌ماند.
     */
    fun typefaceFor(ctx: Context, word: GameWord): Typeface {
        val chosen = typeface(ctx)
        if (GameSettings.fontMode(ctx) == GameSettings.FONT_SYSTEM) return chosen
        if (!lacks(chosen, word)) return chosen
        return if (!lacks(Typeface.DEFAULT, word)) Typeface.DEFAULT else chosen
    }

    /**
     * فونتِ یک متن دلخواه (مثلاً واژه یا دلیلِ کنارگذاشتنش) طبق [mode]؛ فونت گوشی یا فونت برنامه.
     * اگر فونت برنامه بعضی حرف‌های همین متن را نداشته باشد، برای همان متن فونت گوشی به کار می‌رود تا مربع خالی دیده نشود.
     */
    fun typefaceForText(ctx: Context, mode: Int, text: String): Typeface {
        if (mode == GameSettings.FONT_SYSTEM) return Typeface.DEFAULT
        val app = AncientGlyphs.baseTypeface(ctx) ?: return Typeface.DEFAULT
        val p = android.graphics.Paint()
        p.typeface = app
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            i += Character.charCount(cp)
            if (Character.isWhitespace(cp)) continue
            if (!p.hasGlyph(String(Character.toChars(cp)))) return Typeface.DEFAULT
        }
        return app
    }

    /** آیا حتی بعد از جایگزینیِ خودکار، فونت بعضی حرف‌های این واژه را ندارد (به‌جای حرف، مربع خالی می‌کشد)؟ */
    fun lacksGlyphs(ctx: Context, word: GameWord): Boolean = lacks(typefaceFor(ctx, word), word)
}
