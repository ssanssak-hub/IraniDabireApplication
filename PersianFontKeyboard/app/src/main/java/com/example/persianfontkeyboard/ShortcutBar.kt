package com.example.persianfontkeyboard

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.text.TextPaint
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.TooltipCompat
import androidx.core.content.ContextCompat

/**
 * یک دکمهٔ میانبر؛ ظاهرش عمداً مثل کلیدهای کیبورد اپلیکیشن است (همان رنگ‌ها و گوشهٔ گرد).
 * نویسه‌های کیبورد (⌫ ⏎ ...) همان‌طور که هستند کشیده می‌شوند و بقیه با آیکون برداری.
 */
class ShortcutKeyView(
    context: Context,
    private val item: ShortcutsManager.Shortcut,
    private val displayStyle: Int
) : View(context) {

    private val density = resources.displayMetrics.density

    private fun sp(v: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)

    private val controlColor = ThemeManager.themeColor(context, R.attr.keyboardControl)

    private val keyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ThemeManager.themeColor(context, R.attr.keyboardKey)
        style = Paint.Style.FILL
    }
    private val pressedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ThemeManager.themeColor(context, R.attr.keyboardPressed)
        style = Paint.Style.FILL
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ThemeManager.themeColor(context, R.attr.keyboardStroke)
        style = Paint.Style.STROKE
        strokeWidth = 2f
    }
    private val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = controlColor
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
        textSize = sp(if (item.glyphSp > 0f) item.glyphSp else 18f)
    }
    private val captionPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = controlColor
        alpha = 215
        textAlign = Paint.Align.CENTER
        textSize = sp(8.5f)
    }

    private val icon: Drawable? = if (item.glyph != null) null else buildIcon()

    /** ظاهر منو اصلی برای نام دکمه، اگر کاربر «نوار میانبرها» را در تنظیمات منو تیک زده باشد. */
    private val look = MainMenuApply.paintLook(context, MenuTarget.SHORTCUT_BAR)

    init {
        isFocusable = false
        isFocusableInTouchMode = false
        // این View سفارشی با Canvas کشیده می‌شود؛ بدون این، TalkBack نام میانبر را نمی‌خواند
        contentDescription = item.label
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        look?.let { l ->
            if (l.typeface != null) {
                captionPaint.typeface = Typeface.create(l.typeface, if (l.bold) Typeface.BOLD else Typeface.NORMAL)
            } else if (l.bold) {
                captionPaint.typeface = Typeface.DEFAULT_BOLD
            }
            l.solidColor?.let {
                captionPaint.color = it
                captionPaint.alpha = 255
            }
            if (l.shadowRadius > 0f) {
                captionPaint.setShadowLayer(
                    l.shadowRadius, l.shadowRadius * 0.6f, l.shadowRadius * 0.6f, 0xCC000000.toInt()
                )
            }
        }
    }

    /** نام میانبر را وسط [centerY] می‌کشد؛ اگر جا نباشد کوچک و در نهایت کوتاه می‌شود. */
    private fun drawCaption(canvas: Canvas, rect: RectF, centerY: Float, baseSp: Float) {
        val maxW = rect.width() - 6f * density
        var size = baseSp
        captionPaint.textSize = sp(size)
        while (captionPaint.measureText(item.caption) > maxW && size > 6.5f) {
            size -= 0.5f
            captionPaint.textSize = sp(size)
        }
        val text = TextUtils.ellipsize(item.caption, captionPaint, maxW, TextUtils.TruncateAt.END).toString()
        val w = captionPaint.measureText(text)
        val g = look?.gradient
        captionPaint.shader = if (g != null && w > 0f) {
            LinearGradient(rect.centerX() - w / 2f, 0f, rect.centerX() + w / 2f, 0f, g, null, Shader.TileMode.CLAMP)
        } else null
        val fm = captionPaint.fontMetrics
        canvas.drawText(text, rect.centerX(), centerY - (fm.ascent + fm.descent) / 2f, captionPaint)
    }

    private fun buildIcon(): Drawable? {
        val raw: Drawable? = when {
            item.menuIcon != null ->
                item.menuIcon.constantState?.newDrawable()?.mutate() ?: item.menuIcon.mutate()
            item.iconRes != 0 -> ContextCompat.getDrawable(context, item.iconRes)?.mutate()
            else -> null
        } ?: ContextCompat.getDrawable(context, R.drawable.ic_sc_generic)?.mutate()
        raw?.colorFilter = PorterDuffColorFilter(controlColor, PorterDuff.Mode.SRC_IN)
        return raw
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val pad = 2f * density
        val rect = RectF(pad, pad, width - pad, height - pad)
        val radius = 10f * density
        canvas.drawRoundRect(rect, radius, radius, if (isPressed) pressedPaint else keyPaint)
        canvas.drawRoundRect(rect, radius, radius, strokePaint)

        val showMain = displayStyle != ShortcutsManager.STYLE_TEXT
        val showText = displayStyle != ShortcutsManager.STYLE_ICON
        val both = displayStyle == ShortcutsManager.STYLE_BOTH

        val captionHeight = if (both) 12f * density else 0f
        val contentBottom = rect.bottom - captionHeight
        val centerY = (rect.top + contentBottom) / 2f

        if (showMain) {
            val glyph = item.glyph
            if (glyph != null) {
                val fm = glyphPaint.fontMetrics
                canvas.drawText(glyph, rect.centerX(), centerY - (fm.ascent + fm.descent) / 2f, glyphPaint)
            } else if (icon != null) {
                val size = (minOf(rect.width(), contentBottom - rect.top) * 0.56f).toInt().coerceAtLeast(1)
                val cx = rect.centerX().toInt()
                val cy = centerY.toInt()
                icon.setBounds(cx - size / 2, cy - size / 2, cx + size / 2, cy + size / 2)
                icon.draw(canvas)
            }
        }

        if (showText) {
            if (both) {
                drawCaption(canvas, rect, rect.bottom - captionHeight / 2f, 8.5f)
            } else {
                // فقط متن: نام در وسط دکمه و کمی درشت‌تر
                captionPaint.isFakeBoldText = true
                drawCaption(canvas, rect, rect.centerY(), 10.5f)
                captionPaint.isFakeBoldText = false
            }
        }
    }
}

/**
 * نوار میانبرها. دو حالت چیدمان دارد که در هر دو، تعداد زیاد آیکون هرگز چیدمان صفحه را به‌هم نمی‌ریزد:
 *  - «یک ردیف»: یک ردیف ثابت که با کشیدن افقی اسکرول می‌شود.
 *  - «شبکه»: آیکون‌ها در ستون‌های هم‌اندازه و ردیف‌های مرتب می‌آیند؛ اگر از [bind].maxGridRows ردیف بیشتر
 *    شدند، آخرین خانه تبدیل به دکمهٔ «⋯» می‌شود که همهٔ میانبرها را در یک فهرست نشان می‌دهد.
 * ترتیب آیکون‌ها همیشه چپ‌به‌راست و مثل خود کیبورد است.
 */
class ShortcutBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    private val density = resources.displayMetrics.density

    private fun dp(v: Int): Int = (v * density + 0.5f).toInt()

    init {
        orientation = VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_LTR
    }

    private var lastItems: List<ShortcutsManager.Shortcut> = emptyList()
    private var lastMaxRows = 2
    private var lastOnClick: ((ShortcutsManager.Shortcut) -> Unit)? = null

    // با هر تغییر «سبک نمایش» (از تنظیمات یا با نگه‌داشتن ۵ ثانیه‌ای) نوار خودش دوباره ساخته می‌شود
    private var styleListener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (styleListener == null) {
            styleListener = ShortcutsManager.addStyleListener(context) { rebind() }
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        styleListener?.let { ShortcutsManager.removeStyleListener(context, it) }
        styleListener = null
    }

    private fun rebind() {
        val cb = lastOnClick ?: return
        if (lastItems.isEmpty()) return
        bind(lastItems, ShortcutsManager.load(context), lastMaxRows, cb)
    }

    fun bind(
        items: List<ShortcutsManager.Shortcut>,
        cfg: ShortcutsManager.Config,
        maxGridRows: Int = 2,
        onClick: (ShortcutsManager.Shortcut) -> Unit
    ) {
        lastItems = items
        lastMaxRows = maxGridRows
        lastOnClick = onClick
        removeAllViews()
        if (items.isEmpty()) return

        val cellW = dp(cfg.sizeDp)
        val cellH = cellW + if (cfg.showLabels) dp(13) else 0

        fun makeKey(item: ShortcutsManager.Shortcut, action: () -> Unit): ShortcutKeyView =
            ShortcutKeyView(context, item, cfg.displayStyle).apply {
                contentDescription = item.label
                TooltipCompat.setTooltipText(this, item.label)
                // ۵ ثانیه نگه‌داشتن: سبک نمایش بین آیکون و متن عوض می‌شود
                StyleHold.attach(this)
                setOnClickListener {
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    action()
                }
            }

        if (cfg.layoutMode == ShortcutsManager.LAYOUT_GRID) {
            val keys = items.map { item -> makeKey(item) { onClick(item) } }
            val moreItem = ShortcutsManager.Shortcut(
                key = "more",
                label = AppLang.t("همهٔ میانبرها", "All shortcuts"),
                caption = AppLang.t("بیشتر", "More"),
                glyph = null,
                glyphSp = 0f,
                iconRes = R.drawable.ic_sc_more,
                menuIcon = null,
                isMenu = false
            )
            val more = makeKey(moreItem) { showAll(items, onClick) }
            addView(
                ShortcutGrid(context, keys, more, cellW, cellH, maxGridRows.coerceAtLeast(1)),
                LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
            )
        } else {
            val row = LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER
                layoutDirection = View.LAYOUT_DIRECTION_LTR
            }
            for (item in items) {
                row.addView(
                    makeKey(item) { onClick(item) },
                    LayoutParams(cellW, cellH).apply { setMargins(dp(2), 0, dp(2), 0) }
                )
            }
            val scroller = HorizontalScrollView(context).apply {
                isHorizontalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_NEVER
                isFillViewport = true
                isHorizontalFadingEdgeEnabled = true
                setFadingEdgeLength(dp(18))
                layoutDirection = View.LAYOUT_DIRECTION_LTR
                addView(row)
            }
            addView(scroller, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }

        setPadding(dp(4), dp(2), dp(4), dp(2))
    }

    /** فهرست کامل میانبرها (آیکون + نام)؛ با دکمهٔ «⋯» در حالت شبکه باز می‌شود. */
    private fun showAll(
        items: List<ShortcutsManager.Shortcut>,
        onClick: (ShortcutsManager.Shortcut) -> Unit
    ) {
        val textColor = ThemeManager.themeColor(context, R.attr.appText)
        val list = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }
        var dialog: AlertDialog? = null
        for (item in items) {
            val row = LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(4), dp(3), dp(4), dp(3))
                isClickable = true
                setOnClickListener {
                    dialog?.dismiss()
                    onClick(item)
                }
            }
            row.addView(ShortcutKeyView(context, item, ShortcutsManager.STYLE_ICON), LayoutParams(dp(40), dp(40)))
            row.addView(
                TextView(context).apply {
                    text = item.label
                    textSize = 14f
                    setTextColor(textColor)
                    setPadding(dp(12), 0, dp(12), 0)
                },
                LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            )
            list.addView(row, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
        val created = AlertDialog.Builder(context)
            .setTitle(AppLang.t("میانبرها", "Shortcuts"))
            .setView(ScrollView(context).apply { addView(list) })
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .create()
        dialog = created
        created.show()
    }
}

/**
 * شبکهٔ مرتب: ستون‌ها از روی عرض در دسترس حساب می‌شوند، همهٔ خانه‌ها هم‌اندازه‌اند و گروه آیکون‌ها
 * وسط‌چین است. اگر آیکون‌ها از [maxRows] ردیف بیشتر شوند، فقط به اندازهٔ جا نشان داده می‌شوند و
 * آخرین خانه دکمهٔ [more] است؛ خانه‌های اضافه با اندازهٔ صفر چیده می‌شوند (نه دیده می‌شوند و نه لمس).
 */
private class ShortcutGrid(
    context: Context,
    private val cells: List<View>,
    private val more: View,
    private val cellW: Int,
    private val cellH: Int,
    private val maxRows: Int
) : ViewGroup(context) {

    private var cols = 1
    private var shown = 0
    private var overflow = false
    private var colW = 0
    private var offsetX = 0

    init {
        for (c in cells) addView(c)
        addView(more)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val avail = (width - paddingLeft - paddingRight).coerceAtLeast(cellW)

        cols = (avail / cellW).coerceAtLeast(1)
        val capacity = cols * maxRows
        overflow = cells.size > capacity
        shown = if (overflow) (capacity - 1).coerceAtLeast(0) else cells.size

        val total = shown + if (overflow) 1 else 0
        val usedCols = minOf(cols, total.coerceAtLeast(1))
        colW = minOf(avail / cols, (cellW * 1.3f).toInt()).coerceAtLeast(cellW)
        offsetX = paddingLeft + (avail - colW * usedCols) / 2

        val rows = ((total + cols - 1) / cols).coerceAtLeast(1)

        val ws = MeasureSpec.makeMeasureSpec(cellW, MeasureSpec.EXACTLY)
        val hs = MeasureSpec.makeMeasureSpec(cellH, MeasureSpec.EXACTLY)
        for (i in 0 until childCount) getChildAt(i).measure(ws, hs)

        setMeasuredDimension(width, rows * cellH + paddingTop + paddingBottom)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        var slot = 0
        for (i in cells.indices) {
            if (i < shown) place(cells[i], slot++) else cells[i].layout(0, 0, 0, 0)
        }
        if (overflow) place(more, slot) else more.layout(0, 0, 0, 0)
    }

    private fun place(view: View, slot: Int) {
        val row = slot / cols
        val col = slot % cols
        val x = offsetX + col * colW + (colW - cellW) / 2
        val y = paddingTop + row * cellH
        view.layout(x, y, x + cellW, y + cellH)
    }
}
