package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

/** ScrollView با سقف ارتفاع؛ برای پنجره‌های گفتگو که نباید از صفحه بیرون بزنند. */
class MaxHeightScrollView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : ScrollView(context, attrs) {

    var maxHeightPx: Int = Int.MAX_VALUE

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val limited = if (maxHeightPx == Int.MAX_VALUE) heightMeasureSpec
        else MeasureSpec.makeMeasureSpec(maxHeightPx, MeasureSpec.AT_MOST)
        super.onMeasure(widthMeasureSpec, limited)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> parent?.requestDisallowInterceptTouchEvent(true)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> parent?.requestDisallowInterceptTouchEvent(false)
        }
        return super.dispatchTouchEvent(ev)
    }
}

/**
 * پنجرهٔ انتخاب رنگ: تک‌رنگ (با رنگ‌های آماده و رنگ دلخواه)، رنگین‌کمان و چندرنگی حرفه‌ای.
 * برای قلم، حروف و پس‌زمینه استفاده می‌شود.
 */
object FreeDesignColorDialog {

    enum class Mode { PEN, LETTER, BACKGROUND }

    /**
     * @param current سبک فعلی؛ null یعنی «رنگ‌بندی پیش‌فرض قلم» (فقط در حالت PEN)
     * @param onPick سبک انتخاب‌شده (null = پیش‌فرض قلم) و جهت گرادیان (فقط پس‌زمینه)
     */
    fun show(
        activity: AppCompatActivity,
        mode: Mode,
        current: PenColorStyle?,
        currentDir: Int = 0,
        allowDefault: Boolean = false,
        onPick: (PenColorStyle?, Int) -> Unit
    ) {
        val density = activity.resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density + 0.5f).toInt()
        fun themed(attr: Int): Int = ThemeManager.themeColor(activity, attr)

        var dialog: AlertDialog? = null
        var dir = currentDir

        fun apply(style: PenColorStyle?) {
            onPick(style, dir)
            dialog?.dismiss()
        }

        fun title(text: String): TextView = TextView(activity).apply {
            this.text = text
            textSize = 12f
            setTextColor(themed(R.attr.appSecondaryText))
            setPadding(dp(4), dp(10), dp(4), dp(4))
        }

        fun circle(color: Int, selected: Boolean): GradientDrawable = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
            if (selected) setStroke(dp(3), themed(R.attr.appAccent)) else setStroke(dp(1), 0x66808080)
        }

        fun swatchGrid(list: List<Int>, selected: Int?, plus: (() -> Unit)?, onClick: (Int) -> Unit): GridLayout {
            val grid = GridLayout(activity).apply { columnCount = 6 }
            fun addCell(v: View) {
                val lp = GridLayout.LayoutParams().apply {
                    width = dp(40)
                    height = dp(40)
                    setMargins(dp(5), dp(5), dp(5), dp(5))
                }
                grid.addView(v, lp)
            }
            for (c in list) {
                val v = View(activity)
                v.background = circle(c, selected != null && selected == c)
                v.setOnClickListener { onClick(c) }
                addCell(v)
            }
            if (plus != null) {
                val v = TextView(activity).apply {
                    text = "+"
                    textSize = 22f
                    gravity = Gravity.CENTER
                    setTextColor(themed(R.attr.appAccent))
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setStroke(dp(2), themed(R.attr.appAccent))
                    }
                    setOnClickListener { plus() }
                }
                addCell(v)
            }
            return grid
        }

        fun strip(colors: IntArray, heightDp: Int): View = View(activity).apply {
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, colors).apply {
                cornerRadius = dp(10).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(-1, dp(heightDp))
        }

        fun chip(label: String, selected: Boolean, onClick: () -> Unit): TextView = TextView(activity).apply {
            text = label
            textSize = 12f
            gravity = Gravity.CENTER
            maxLines = 1
            setTextColor(if (selected) themed(R.attr.appOnAccent) else themed(R.attr.appText))
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(if (selected) themed(R.attr.appAccent) else themed(R.attr.appBackground))
                setStroke(dp(1), themed(R.attr.appAccent))
            }
            setOnClickListener { onClick() }
        }

        fun directionRow(): View {
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(6), 0, dp(6))
            }
            fun rebuild() {
                row.removeAllViews()
                val names = arrayOf(AppLang.t("عمودی", "Vertical"), AppLang.t("افقی", "Horizontal"), AppLang.t("مورب", "Diagonal"))
                for (i in names.indices) {
                    val ch = chip(names[i], dir == i) {
                        dir = i
                        rebuild()
                    }
                    row.addView(ch, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })
                }
            }
            rebuild()
            return row
        }

        fun solidPage(): View {
            val box = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(2), dp(2), dp(2), dp(2))
            }
            val selected = current?.takeIf { it.isSolid() }?.color
            box.addView(title(AppLang.t("رنگ‌های آماده", "Ready colors")))
            box.addView(swatchGrid(FreeDesignColors.swatches.toList(), selected, null) { apply(PenColorStyle.solid(it)) })

            box.addView(title(AppLang.t("رنگ‌های دلخواه من", "My custom colors")))
            val custom = FreeDesignColors.customColors(activity)
            box.addView(
                swatchGrid(custom, selected, {
                    // TextColorManager.showPicker رنگ متن «کل برنامه» را هم ذخیره می‌کند؛
                    // اینجا فقط رنگ همین طراحی می‌خواهیم، پس مقدار قبلی بعد از انتخاب برمی‌گردد.
                    val appPrefs = activity.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
                    val hadAppColor = appPrefs.contains("text_color")
                    val oldAppColor = appPrefs.getInt("text_color", 0)
                    TextColorManager.showPicker(
                        activity,
                        selected ?: Color.WHITE
                    ) { c: Int ->
                        val e = appPrefs.edit()
                        if (hadAppColor) e.putInt("text_color", oldAppColor) else e.remove("text_color")
                        e.apply()
                        FreeDesignColors.addCustomColor(activity, c)
                        apply(PenColorStyle.solid(c))
                    }
                }) { apply(PenColorStyle.solid(it)) }
            )

            box.addView(title(AppLang.t("کد رنگ (مثلاً #FF8800)", "Color code (for example #FF8800)")))
            val hexRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            val hex = EditText(activity).apply {
                hint = "#RRGGBB"
                setSingleLine(true)
                textDirection = View.TEXT_DIRECTION_LTR
            }
            hexRow.addView(hex, LinearLayout.LayoutParams(0, -2, 1f))
            hexRow.addView(Button(activity).apply {
                text = AppLang.t("افزودن", "Add")
                isAllCaps = false
                setOnClickListener {
                    var raw = hex.text.toString().trim()
                    if (raw.isNotEmpty() && !raw.startsWith("#")) raw = "#$raw"
                    val parsed = try { Color.parseColor(raw) } catch (_: Exception) { null }
                    if (parsed == null) {
                        Toast.makeText(activity, AppLang.t("کد رنگ درست نیست", "The color code isn't valid"), Toast.LENGTH_SHORT).show()
                    } else {
                        val c = parsed or 0xFF000000.toInt()
                        FreeDesignColors.addCustomColor(activity, c)
                        apply(PenColorStyle.solid(c))
                    }
                }
            })
            box.addView(hexRow)
            return box
        }

        fun rainbowPage(): View {
            val box = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(2), dp(8), dp(2), dp(2))
            }
            box.addView(strip(FreeDesignColors.rainbowStops(), 56))
            box.addView(TextView(activity).apply {
                text = when (mode) {
                    Mode.BACKGROUND -> AppLang.t("پس‌زمینه با طیف رنگین‌کمان پر می‌شود.", "The background is filled with the rainbow spectrum.")
                    Mode.LETTER -> AppLang.t("رنگ حروف از نویسه‌ای به نویسهٔ بعد به‌صورت رنگین‌کمان عوض می‌شود.", "The letter color changes like a rainbow from one character to the next.")
                    else -> AppLang.t("رنگ در طول خط به‌صورت رنگین‌کمان عوض می‌شود.", "The color changes like a rainbow along the line.")
                }
                textSize = 12f
                setTextColor(themed(R.attr.appSecondaryText))
                setPadding(dp(4), dp(8), dp(4), dp(4))
            })
            if (mode == Mode.BACKGROUND) {
                box.addView(title(AppLang.t("جهت رنگ‌ها", "Color direction")))
                box.addView(directionRow())
            }
            box.addView(Button(activity).apply {
                text = AppLang.t("استفاده از رنگین‌کمان", "Use rainbow")
                isAllCaps = false
                setOnClickListener { apply(PenColorStyle.rainbow()) }
            })
            return box
        }

        fun randomPage(): View {
            val box = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(18), dp(16), dp(18))
            }
            box.addView(TextView(activity).apply {
                text = if (mode == Mode.LETTER) AppLang.t("هر نویسه یک رنگ تصادفی و متفاوت می‌گیرد.", "Each character gets a different random color.")
                else AppLang.t("با هر حرکت قلم، رنگ به‌صورت خودکار تغییر می‌کند.", "With every pen movement the color changes automatically.")
                textSize = 15f
                setTextColor(themed(R.attr.appText))
            })
            box.addView(Button(activity).apply {
                text = AppLang.t("استفاده از رنگ تصادفی", "Use random color")
                isAllCaps = false
                setOnClickListener { apply(PenColorStyle.random()) }
            })
            return box
        }

        fun palettePage(): View {
            val box = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(2), dp(4), dp(2), dp(2))
            }
            if (mode == Mode.BACKGROUND) {
                box.addView(title(AppLang.t("جهت رنگ‌ها", "Color direction")))
                box.addView(directionRow())
            }
            val selectedId = current?.takeIf { it.kind == PenColorStyle.Kind.PALETTE }?.palette
            for (p in FreeDesignColors.palettes) {
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(4), dp(5), dp(4), dp(5))
                    if (p.id == selectedId) {
                        background = GradientDrawable().apply {
                            cornerRadius = dp(12).toFloat()
                            setStroke(dp(2), themed(R.attr.appAccent))
                        }
                    }
                    setOnClickListener { apply(PenColorStyle.ofPalette(p.id)) }
                }
                row.addView(strip(p.colors, 38), LinearLayout.LayoutParams(0, dp(38), 1f))
                row.addView(TextView(activity).apply {
                    text = p.title
                    textSize = 12f
                    gravity = Gravity.CENTER
                    setTextColor(themed(R.attr.appText))
                    minWidth = dp(70)
                })
                box.addView(row)
            }
            return box
        }

        // تب «پیش‌فرض»: برای قلم همیشه هست؛ برای رنگ حروف فقط وقتی [allowDefault] باشد (مثلاً متن مستقل)
        val hasDefault = mode == Mode.PEN || allowDefault

        fun defaultPage(): View {
            val box = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(4), dp(10), dp(4), dp(4))
            }
            // رنگ پیش‌فرض متن مستقل: همان رنگ متن برنامه (رنگی که بوم هنگام ساخت متن تازه با آن شروع می‌شود)
            val textDefault = TextColorManager.getColor(activity)
            box.addView(TextView(activity).apply {
                text = if (mode == Mode.PEN)
                    AppLang.t("هر قلم رنگ‌بندی ویژهٔ خودش را دارد. با این گزینه، قلم با همان رنگ‌های اصلی‌اش می‌کشد؛ ", "Each pen has its own special coloring. With this option the pen draws with its original colors; ") +
                        AppLang.t("با عوض‌کردن قلم هم رنگ‌بندی عوض می‌شود.", "changing the pen changes the coloring too.")
                else
                    AppLang.t("متن با رنگ پیش‌فرض متن برنامه نوشته می‌شود؛ هر رنگ، رنگین‌کمان یا چندرنگی که قبلاً روی این متن گذاشته‌اید برداشته می‌شود.", "The text goes back to the app's default text color; any color, rainbow or multicolor set on it before is removed.")
                textSize = 13f
                setTextColor(themed(R.attr.appText))
                setPadding(0, 0, 0, dp(10))
            })
            if (mode != Mode.PEN) {
                box.addView(View(activity).apply {
                    background = circle(textDefault, false)
                }, LinearLayout.LayoutParams(dp(36), dp(36)).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    bottomMargin = dp(10)
                })
            }
            box.addView(Button(activity).apply {
                text = if (mode == Mode.PEN) AppLang.t("رنگ‌بندی پیش‌فرض قلم", "The pen's default coloring")
                else AppLang.t("رنگ پیش‌فرض", "Default color")
                isAllCaps = false
                setOnClickListener {
                    // متن مستقل: همیشه یک رنگ ساده و مشخص (نه null و نه رنگ‌بندی چندرنگ بوم)
                    if (mode != Mode.PEN) apply(PenColorStyle.solid(textDefault)) else apply(null)
                }
            })
            return box
        }

        // ---------- ساخت تب‌ها ----------
        val names = ArrayList<String>()
        val pages = ArrayList<() -> View>()
        if (hasDefault) {
            names.add(AppLang.t("پیش‌فرض", "Default")); pages.add { defaultPage() }
        }
        names.add(AppLang.t("تک‌رنگ", "Solid color")); pages.add { solidPage() }
        // رنگین‌کمان، چندرنگی و تصادفی برای قلم، حروف و پس‌زمینه یکسان در دسترس است
        names.add(AppLang.t("رنگین‌کمان", "Rainbow")); pages.add { rainbowPage() }
        names.add(AppLang.t("چندرنگی", "Multicolor")); pages.add { palettePage() }
        names.add(AppLang.t("تصادفی", "Random")); pages.add { randomPage() }

        var startTab = 0
        val cur = current
        if (hasDefault && cur == null) startTab = 0
        else if (cur != null) {
            val off = if (hasDefault) 1 else 0
            startTab = when (cur.kind) {
                PenColorStyle.Kind.SOLID -> off
                PenColorStyle.Kind.RAINBOW -> off + 1
                PenColorStyle.Kind.PALETTE -> off + 2
                PenColorStyle.Kind.RANDOM -> off + 3
            }.coerceAtMost(names.size - 1)
        }

        val content = FrameLayout(activity)
        val tabBar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(6))
        }

        fun select(i: Int) {
            content.removeAllViews()
            content.addView(pages[i]())
            tabBar.removeAllViews()
            for (k in names.indices) {
                val t = chip(names[k], k == i) { }
                t.setOnClickListener { select(k) }
                tabBar.addView(t, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(4) })
            }
        }

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(8), dp(14), dp(4))
        }
        if (names.size > 1) root.addView(tabBar)
        val scroll = MaxHeightScrollView(activity).apply {
            maxHeightPx = (activity.resources.displayMetrics.heightPixels * 0.58f).toInt()
            addView(content)
        }
        root.addView(scroll, LinearLayout.LayoutParams(-1, -2))
        select(startTab)

        val titleText = when (mode) {
            Mode.PEN -> AppLang.t("رنگ قلم", "Pen color")
            Mode.LETTER -> AppLang.t("رنگ حروف", "Letter color")
            Mode.BACKGROUND -> AppLang.t("رنگ پس‌زمینه", "Background color")
        }
        dialog = AlertDialog.Builder(activity)
            .setTitle(titleText)
            .setView(root)
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .show()
    }
}
