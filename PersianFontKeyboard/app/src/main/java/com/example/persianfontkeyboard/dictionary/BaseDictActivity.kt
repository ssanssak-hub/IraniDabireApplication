package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.persianfontkeyboard.AncientGlyphs
import com.example.persianfontkeyboard.AncientScript
import com.example.persianfontkeyboard.MainMenuApply
import com.example.persianfontkeyboard.MenuTarget
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.TextColorManager
import com.example.persianfontkeyboard.ThemeManager
import com.example.persianfontkeyboard.AppLang

/** آداپتر اسپینر هم‌رنگ با تم برنامه (متن و پس‌زمینهٔ لیست باز‌شو). */
class ThemedSpinnerAdapter(
    ctx: Context,
    items: List<String>,
    private val fg: Int,
    private val bg: Int
) : ArrayAdapter<String>(ctx, android.R.layout.simple_spinner_item, items) {
    init {
        setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
    }

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
        (super.getView(position, convertView, parent) as TextView).apply {
            setTextColor(fg)
            textSize = 13f
            // متن‌های بلندتر (به‌ویژه در زبان انگلیسی) به‌جای شکستن چیدمان، با «…» کوتاه می‌شوند
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }

    override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View =
        (super.getDropDownView(position, convertView, parent) as TextView).apply {
            setTextColor(fg)
            setBackgroundColor(bg)
            textSize = 13f
        }
}

object WordFormat {
    /** جهت نوشتن واژه: اول از روی دبیره (مثلاً پارسی باستان چپ‌به‌راست)، بعد زبان. */
    fun isRtl(w: WordEntity): Boolean =
        AncientScript.values().firstOrNull { it.title == w.script }?.rtl
            ?: (LanguageCatalog.find(w.language)?.rtl ?: true)
}

/** پایهٔ همهٔ صفحه‌های فرهنگ واژگان: نوار بالا، تم برنامه، فونت پیش‌فرض و ابزارهای ساخت view. */
abstract class BaseDictActivity : AppCompatActivity() {

    protected lateinit var root: LinearLayout
    private lateinit var bar: LinearLayout
    protected lateinit var glyphTypeface: Typeface

    protected abstract fun screenTitle(): String

    protected fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    protected fun color(attr: Int): Int = ThemeManager.themeColor(this, attr)
    protected fun textColor(): Int = TextColorManager.getColor(this)
    protected fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        LanguageCatalog.init(this)
        glyphTypeface = AncientGlyphs.baseTypeface(this) ?: Typeface.DEFAULT

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            layoutDirection = AppLang.layoutDirection
            setBackgroundColor(color(R.attr.appBackground))
        }
        bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setBackgroundColor(color(R.attr.appToolbar))
        }
        bar.addView(
            ImageButton(this).apply {
                setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
                setBackgroundResource(android.R.color.transparent)
                contentDescription = AppLang.t("بازگشت", "Back")
                setOnClickListener { finish() }
            },
            LinearLayout.LayoutParams(dp(34), dp(34))
        )
        bar.addView(
            TextView(this).apply {
                text = screenTitle()
                setTextColor(color(R.attr.appToolbarText))
                textSize = 14f
                setTypeface(Typeface.DEFAULT_BOLD)
                setPadding(dp(8), 0, dp(8), 0)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        root.addView(
            bar,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        setContentView(root)
        MainMenuApply.attach(this, menuTarget())
    }

    /** بخشی از «تنظیمات منو اصلی» که این صفحه به آن تعلق دارد: دست‌خط یا فرهنگ واژگان. */
    protected open fun menuTarget(): MenuTarget =
        if (javaClass.name.contains(".handwriting.")) MenuTarget.HANDWRITING else MenuTarget.DICTIONARY

    /** در زبان انگلیسی، دکمه‌های نوار بالا (متن‌های بلند) در یک ردیفِ قابل‌پیمایش زیر نوار می‌نشینند. */
    private var actionStrip: LinearLayout? = null

    /** دکمهٔ متنی در نوار بالا (سمت چپ در حالت راست‌به‌چپ). */
    protected fun addBarAction(text: String, onClick: () -> Unit) {
        val action = TextView(this).apply {
            this.text = text
            setTextColor(color(R.attr.appToolbarText))
            textSize = 12.5f
            setTypeface(Typeface.DEFAULT_BOLD)
            setPadding(dp(10), dp(6), dp(10), dp(6))
            maxLines = 1
            setOnClickListener { onClick() }
        }
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)

        if (!AppLang.isEnglish) {
            // فارسی: مثل قبل، دکمه‌ها کنار عنوان در خود نوار
            bar.addView(action, lp)
            return
        }

        // انگلیسی: عنوان جا بماند و دکمه‌ها به هم نریزند
        val strip = actionStrip ?: LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), 0, dp(4), dp(4))
        }.also { row ->
            actionStrip = row
            val scroll = android.widget.HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                setBackgroundColor(color(R.attr.appToolbar))
                addView(row)
            }
            root.addView(
                scroll,
                root.indexOfChild(bar) + 1,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
        }
        strip.addView(action, lp)
    }

    /** ردیف روانِ چک‌باکس/دکمه: وقتی جا نشد (مثلاً متن انگلیسی بلندتر است) به سطر بعد می‌رود. */
    protected fun flowRow(): WrapLayout = WrapLayout(this).apply {
        hSpacing = dp(6)
        vSpacing = 0
    }

    protected fun lp(top: Int = 0, weight: Float = 0f): LinearLayout.LayoutParams =
        if (weight > 0f) {
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight)
                .apply { topMargin = dp(top) }
        } else {
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(top) }
        }

    protected fun label(
        text: CharSequence,
        sp: Float = 13f,
        bold: Boolean = false,
        center: Boolean = false,
        secondary: Boolean = false
    ): TextView = TextView(this).apply {
        this.text = text
        textSize = sp
        setTextColor(if (secondary) color(R.attr.appSecondaryText) else textColor())
        textDirection = AppLang.textDirection
        setLineSpacing(0f, 1.2f)
        if (bold) setTypeface(Typeface.DEFAULT_BOLD)
        if (center) gravity = Gravity.CENTER_HORIZONTAL
    }

    protected fun roundBg(fill: Int, stroke: Int = 0, radiusDp: Int = 12): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(radiusDp).toFloat()
            if (stroke != 0) setStroke(dp(1), stroke)
        }

    protected fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = roundBg(color(R.attr.appSurface))
        setPadding(dp(14), dp(10), dp(14), dp(10))
    }

    protected fun button(text: String, filled: Boolean = true, onClick: () -> Unit): Button =
        Button(this).apply {
            this.text = text
            textSize = 12.5f
            isAllCaps = false
            if (filled) {
                setTextColor(color(R.attr.appOnAccent))
                backgroundTintList = ColorStateList.valueOf(color(R.attr.appAccent))
            } else {
                setTextColor(textColor())
                backgroundTintList = ColorStateList.valueOf(color(R.attr.appSurface))
            }
            setOnClickListener { onClick() }
        }

    protected fun input(hint: String, lines: Int = 1): EditText = EditText(this).apply {
        this.hint = hint
        setHintTextColor(color(R.attr.appSecondaryText))
        setTextColor(textColor())
        textSize = 14f
        textDirection = AppLang.textDirection
        gravity = Gravity.START or Gravity.TOP
        background = roundBg(color(R.attr.appSurface), color(R.attr.appSecondaryText), 10)
        setPadding(dp(12), dp(10), dp(12), dp(10))
        if (lines > 1) {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = lines
        } else {
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine(true)
            ellipsize = android.text.TextUtils.TruncateAt.END   // راهنمای بلند (hint) از کادر بیرون نزند
        }
    }

    protected fun spinner(items: List<String>): Spinner = Spinner(this).apply {
        adapter = ThemedSpinnerAdapter(
            this@BaseDictActivity, items, textColor(), color(R.attr.appSurface)
        )
        background = roundBg(color(R.attr.appSurface), color(R.attr.appSecondaryText), 10)
    }

    protected fun languageLabels(): List<String> =
        LanguageCatalog.all.map { "${it.fa} (${it.en})" }

    /** نام زبان‌ها به زبان برنامه (برای فهرست‌های انتخاب). */
    protected fun languageNames(): List<String> =
        LanguageCatalog.all.map { LanguageCatalog.nameOf(it) }
}
