package com.example.persianfontkeyboard

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.switchmaterial.SwitchMaterial

// =====================================================================================
// اجرای ظاهر «تنظیم سفارشی» روی کادر نمایش (رنگ + افکت خاموش/روشن + افکت متن آیتم‌های منو اصلی)
// =====================================================================================

/**
 * ظاهر سفارشیِ «دبیره ایرانی (سینک)» را روی [view] می‌نشاند و اجرا می‌کند:
 *  ▪ رنگ: همان روش‌های رنگ آیتم‌های «تنظیمات منو اصلی» (تم، تک‌رنگ، رنگین‌کمان، پالت)؛
 *  ▪ افکت خاموش و روشن شدن (پیش‌فرض ۳ ثانیه) مثل ارقام دیجیتالی یخچال؛
 *  ▪ افکت متن آیتم‌های منو اصلی (ثابت مثل نئون/درخشش، یا متحرک مثل تایپ‌رایتر و …).
 *
 * فقط وقتی «تنظیم سفارشی» روشن است به کار می‌رود؛ در «تنظیمات پیش‌فرض» این کلاس کاری نمی‌کند.
 * [view] باید [SevenSegTextView] باشد تا خاموش/روشن کار کند.
 */
class IraniSyncController(
    private val activity: AppCompatActivity,
    private val view: TextView
) {
    companion object {
        /** فاصلهٔ بین دو بار اجرای افکت‌های متحرک. */
        private const val EFFECT_GAP_MS = 1500L
        private const val MIN_BLINK_MS = 300L
    }

    private var active = false
    private var blinkRunnable: Runnable? = null
    private var blinkMs = 0L

    private class Fx {
        var animator: Animator? = null
        var pending: Runnable? = null
        var cancelled = false
        var full = ""
    }

    private var fx: Fx? = null

    /** [text] همان متنی است که هم‌اکنون (بدون span) در [view] نشسته است. */
    fun applyCustom(s: IraniSyncSettings, text: String) {
        active = true
        applyColor(s)
        // آثار جلوهٔ ثابتِ قبلی (زیرخط) پاک می‌شود؛ سایه و فاصلهٔ حروف را خود تنظیمات متن هر بار برمی‌گرداند
        view.paintFlags = view.paintFlags and Paint.UNDERLINE_TEXT_FLAG.inv()

        cancelFx()
        view.text = text

        val id = s.textEffectId
        if (id.startsWith(MainMenuSettings.PREFIX_TEXT)) {
            MainMenuEffects.applyTextEffect(view, id, accentOf(s), view.resources.displayMetrics.density)
        } else {
            MainMenuEffects.subtitleOf(id)?.let { startMotion(it, text) }
        }
        updateBlink(s)
    }

    /** هنگام رفتن صفحه به پس‌زمینه: همهٔ زمان‌سنج‌ها قطع می‌شوند (بازگشت، دوباره اجرا می‌شود). */
    fun pause() {
        stopBlink()
        val st = fx
        if (st != null) {
            cancelFx()
            view.text = st.full
        }
    }

    /** پایان حالت سفارشی: همهٔ آثار پاک می‌شود. رنگ اصلی را فراخوان خودش برمی‌گرداند. */
    fun stop() {
        if (!active) return
        pause()
        view.paint.shader = null
        view.paintFlags = view.paintFlags and Paint.UNDERLINE_TEXT_FLAG.inv()
        WelcomeIconEffects.reset(view, 1f)
        active = false
    }

    // ------------------------------- رنگ -------------------------------

    private fun gradientOf(s: IraniSyncSettings): IntArray = when (s.colorMode) {
        MenuColorMode.RAINBOW -> FreeDesignColors.rainbowStops()
        MenuColorMode.PALETTE -> FreeDesignColors.palette(s.paletteId).colors.copyOf()
        MenuColorMode.SOLID -> intArrayOf(s.solidColor, s.solidColor)
        MenuColorMode.THEME_SYNC -> intArrayOf(0, 0)
    }

    private fun accentOf(s: IraniSyncSettings): Int = when (s.colorMode) {
        MenuColorMode.THEME_SYNC -> ThemeManager.themeColor(activity, R.attr.appPrimary)
        MenuColorMode.SOLID -> s.solidColor
        else -> gradientOf(s).first()
    }

    private fun applyColor(s: IraniSyncSettings) {
        view.paint.shader = null
        when (s.colorMode) {
            MenuColorMode.THEME_SYNC ->
                view.setTextColor(ThemeManager.themeColor(activity, R.attr.appText))
            MenuColorMode.SOLID ->
                view.setTextColor(s.solidColor)
            MenuColorMode.RAINBOW, MenuColorMode.PALETTE -> {
                val colors = gradientOf(s)
                view.setTextColor(colors.first())
                val inner = view.width - view.paddingLeft - view.paddingRight
                // کادر هنوز چیده نشده: پس از چیدمان یک بار دیگر با عرض واقعی کشیده می‌شود
                if (inner <= 0) view.post { if (active) applyColor(s) }
                val w = (if (inner > 0) inner.toFloat()
                else view.paint.measureText(view.text?.toString().orEmpty())).coerceAtLeast(1f)
                view.paint.shader = LinearGradient(0f, 0f, w, 0f, colors, null, Shader.TileMode.MIRROR)
            }
        }
        view.invalidate()
    }

    // --------------------------- خاموش و روشن ---------------------------

    private fun updateBlink(s: IraniSyncSettings) {
        val v = view as? SevenSegTextView
        if (v == null || !s.blink) {
            stopBlink()
            return
        }
        val ms = (s.blinkSeconds * 1000f).toLong().coerceAtLeast(MIN_BLINK_MS)
        // با تایپ کاربر چرخهٔ خاموش/روشن از اول شروع نمی‌شود
        if (blinkRunnable != null && blinkMs == ms) return
        stopBlink()
        blinkMs = ms
        v.lit = true
        val r = object : Runnable {
            override fun run() {
                v.lit = !v.lit
                v.postDelayed(this, ms)
            }
        }
        blinkRunnable = r
        v.postDelayed(r, ms)
    }

    private fun stopBlink() {
        blinkRunnable?.let { view.removeCallbacks(it) }
        blinkRunnable = null
        blinkMs = 0L
        (view as? SevenSegTextView)?.lit = true
    }

    // ------------------------- افکت‌های متحرک منو -------------------------

    private fun startMotion(effect: SubtitleEffect, text: String) {
        if (text.isBlank()) return
        val st = Fx().also { it.full = text }
        fx = st

        fun launch() {
            if (st.cancelled || !view.isAttachedToWindow) return
            view.text = st.full
            WelcomeIconEffects.reset(view, 1f)
            val a = WelcomeTextEffects.build(view, effect)
            a.addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (st.cancelled) return
                    val r = Runnable { launch() }
                    st.pending = r
                    view.postDelayed(r, EFFECT_GAP_MS)
                }
            })
            st.animator = a
            a.start()
        }
        launch()
    }

    /** افکت متحرک را قطع می‌کند (متن را دست نمی‌زند). */
    private fun cancelFx() {
        val st = fx ?: return
        fx = null
        st.cancelled = true
        st.pending?.let { view.removeCallbacks(it) }
        st.animator?.cancel()
        WelcomeIconEffects.reset(view, 1f)
    }
}

// =====================================================================================
// پنل تنظیمات (درست زیر انتخاب دبیره مقصد، وقتی دبیره ایرانی انتخاب شده است)
// =====================================================================================

/**
 * «نمایش با دبیره ایرانی (سینک)» و تنظیمات زیر آن:
 *  ◉ استفاده از تنظیمات پیش‌فرض (همان ظاهر عادی برنامه و تنظیمات منو اصلی)
 *  ◉ تنظیم سفارشی: رنگ، افکت خاموش/روشن، مدت آن (پیش‌فرض ۳ ثانیه) و افکت متن آیتم‌های منو اصلی
 */
class IraniSyncPanel(
    private val activity: AppCompatActivity,
    initial: IraniSyncSettings,
    private val onChange: (IraniSyncSettings) -> Unit
) {
    val root = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

    private var s: IraniSyncSettings = initial

    private val ui = WelcomeUi
    private val textColor = ui.text(activity)
    private val secondary = ui.secondary(activity)
    private val primary = ui.primary(activity)

    private val body = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val custom = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val defaultHint: TextView
    private lateinit var rebuildColor: () -> Unit
    private lateinit var effectName: TextView

    private fun dp(v: Int) = ui.dp(activity, v)

    private fun setS(n: IraniSyncSettings) {
        s = n
        onChange(n)
    }

    private fun label(value: String, bold: Boolean = false, color: Int = textColor, sizeSp: Float = 12f) =
        TextView(activity).apply {
            text = value
            textSize = sizeSp
            setTextColor(color)
            typeface = Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
            textDirection = AppLang.textDirection
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            setLineSpacing(0f, 1.2f)
        }

    private fun chip(caption: String, selected: Boolean, onClick: () -> Unit) =
        TextView(activity).apply {
            text = caption
            textSize = 11.5f
            gravity = Gravity.CENTER
            setTextColor(if (selected) ui.surface(activity) else textColor)
            background = ui.rounded(activity, if (selected) primary else ui.withAlpha(secondary, 40), 16)
            setPadding(dp(8), dp(6), dp(8), dp(6))
            setOnClickListener { onClick() }
        }

    private fun stripView(colors: IntArray, heightDp: Int) = View(activity).apply {
        background = android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
            if (colors.size >= 2) colors else intArrayOf(colors.firstOrNull() ?: 0, colors.firstOrNull() ?: 0)
        ).apply { cornerRadius = dp(8).toFloat() }
        layoutParams = LinearLayout.LayoutParams(-1, dp(heightDp))
    }

    private fun circle(color: Int, selected: Boolean) = View(activity).apply {
        background = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.OVAL
            setColor(color)
            setStroke(dp(if (selected) 3 else 1), if (selected) primary else ui.withAlpha(secondary, 140))
        }
    }

    private fun secondsText(sec: Float): String =
        if (sec % 1f == 0f) AppLang.t("${sec.toInt()} ثانیه", "${sec.toInt()} seconds") else AppLang.t("$sec ثانیه", "$sec seconds")

    init {
        // ---------- گزینهٔ اصلی ----------
        val enableBox = CheckBox(activity).apply {
            text = AppLang.t("نمایش با دبیره ایرانی (سینک)", "Show with Iranian script (Sync)")
            textSize = 12f
            setTextColor(textColor)
            isChecked = s.enabled
        }
        root.addView(enableBox)
        root.addView(body)
        body.visibility = if (s.enabled) View.VISIBLE else View.GONE

        // ---------- انتخاب حالت ----------
        val group = RadioGroup(activity).apply { orientation = RadioGroup.VERTICAL }
        fun radio(caption: String) = RadioButton(activity).apply {
            id = View.generateViewId()
            text = caption
            textSize = 12f
            setTextColor(textColor)
        }
        val rbDefault = radio(AppLang.t("استفاده از تنظیمات پیش‌فرض", "Use default settings"))
        val rbCustom = radio(AppLang.t("تنظیم سفارشی", "Custom settings"))
        group.addView(rbDefault)
        group.addView(rbCustom)
        group.check(if (s.useDefault) rbDefault.id else rbCustom.id)
        body.addView(group)

        defaultHint = label(
            AppLang.t("همان تنظیمات پیش‌فرض اپلیکیشن اعمال می‌شود: رنگ و اندازهٔ متن، تنظیمات متن و ظاهر «تنظیمات منو اصلی» ", "The app's default settings are applied: text color and size, text settings and the look of “Main menu settings” ") +
                AppLang.t("(اگر «تبدیل متن به دبیره‌های باستانی» را در محل‌های اعمال تیک زده باشید).", "(if you've ticked “Convert text to ancient scripts” in the places to apply)."),
            color = secondary, sizeSp = 10.5f
        )
        body.addView(defaultHint)
        body.addView(custom)

        fun refresh() {
            body.visibility = if (s.enabled) View.VISIBLE else View.GONE
            defaultHint.visibility = if (s.useDefault) View.VISIBLE else View.GONE
            custom.visibility = if (s.useDefault) View.GONE else View.VISIBLE
        }

        enableBox.setOnCheckedChangeListener { _, checked ->
            setS(s.copy(enabled = checked))
            refresh()
        }
        group.setOnCheckedChangeListener { _, checkedId ->
            setS(s.copy(useDefault = checkedId == rbDefault.id))
            refresh()
        }

        buildCustom()
        refresh()
    }

    // ------------------------------------------------------------------
    // بخش «تنظیم سفارشی»
    // ------------------------------------------------------------------

    private fun buildCustom() {
        // ===================== رنگ (کپی از رنگ آیتم‌ها در تنظیمات منو اصلی) =====================
        custom.addView(label(AppLang.t("🎨 رنگ", "🎨 Color"), bold = true, color = primary, sizeSp = 12.5f).apply { setPadding(0, dp(8), 0, dp(2)) })
        val colorChips = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        val colorBody = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        custom.addView(colorChips, LinearLayout.LayoutParams(-1, -2))
        custom.addView(colorBody, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })

        fun pickPalette() {
            var d: AlertDialog? = null
            val list = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(6), dp(14), dp(6))
            }
            for (p in FreeDesignColors.palettes) {
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(6), dp(5), dp(6), dp(5))
                    if (p.id == s.paletteId) background = ui.rounded(activity, 0, 10, primary)
                    setOnClickListener {
                        setS(s.copy(colorMode = MenuColorMode.PALETTE, paletteId = p.id))
                        d?.dismiss()
                        rebuildColor()
                    }
                }
                row.addView(stripView(p.colors, 34), LinearLayout.LayoutParams(0, dp(34), 1f))
                row.addView(label(p.title).apply { minWidth = dp(72); gravity = Gravity.CENTER })
                list.addView(row)
            }
            val sc = MaxHeightScrollView(activity).apply {
                maxHeightPx = (activity.resources.displayMetrics.heightPixels * 0.6f).toInt()
                addView(list)
            }
            d = AlertDialog.Builder(activity).setTitle(AppLang.t("انتخاب پالت رنگی", "Choose a color palette")).setView(sc)
                .setNegativeButton(AppLang.t("بستن", "Close"), null).show()
        }

        rebuildColor = {
            colorChips.removeAllViews()
            for (m in MenuColorMode.values()) {
                val c = chip(
                    when (m) {
                        MenuColorMode.THEME_SYNC -> AppLang.t("همگام با تم", "Sync with theme")
                        MenuColorMode.SOLID -> AppLang.t("تک‌رنگ", "Single color")
                        MenuColorMode.RAINBOW -> AppLang.t("رنگین‌کمان", "Rainbow")
                        MenuColorMode.PALETTE -> AppLang.t("پالت", "Palette")
                    }, m == s.colorMode
                ) {
                    setS(s.copy(colorMode = m))
                    rebuildColor()
                }
                colorChips.addView(c, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(4) })
            }
            colorBody.removeAllViews()
            when (s.colorMode) {
                MenuColorMode.THEME_SYNC -> {
                    colorBody.addView(label(AppLang.t("رنگ متن از تمِ انتخاب‌شدهٔ برنامه گرفته می‌شود و با عوض شدن تم، خودکار عوض می‌شود.", "The text color is taken from the app's chosen theme and changes automatically when the theme changes."), color = secondary, sizeSp = 11f))
                    val t = ThemeManager.currentTheme(activity)
                    val sw = if (ThemeManager.isDark(activity)) t.darkSwatch else t.lightSwatch
                    colorBody.addView(label(AppLang.t("تم فعلی: ${t.title}", "Current theme: ${t.title}")))
                    colorBody.addView(stripView(sw, 22))
                }
                MenuColorMode.SOLID -> {
                    colorBody.addView(label(AppLang.t("رنگ‌های تنظیمات متن:", "Text settings colors:")))
                    val grid = GridLayout(activity).apply { columnCount = 6 }
                    for (opt in TextColorManager.namedColors()) {
                        val col0 = opt.color ?: continue
                        val v = circle(col0, col0 == s.solidColor)
                        v.contentDescription = opt.name
                        v.setOnClickListener {
                            setS(s.copy(solidColor = col0))
                            rebuildColor()
                        }
                        grid.addView(v, GridLayout.LayoutParams().apply {
                            width = dp(36); height = dp(36)
                            setMargins(dp(5), dp(5), dp(5), dp(5))
                        })
                    }
                    colorBody.addView(grid)
                    colorBody.addView(Button(activity).apply {
                        text = AppLang.t("رنگ‌های طراحی آزاد و رنگ دلخواه…", "Free Design colors and a custom color…"); isAllCaps = false; textSize = 12f
                        setOnClickListener {
                            FreeDesignColorDialog.show(
                                activity, FreeDesignColorDialog.Mode.LETTER,
                                PenColorStyle.solid(s.solidColor)
                            ) { style, _ ->
                                if (style != null) {
                                    setS(s.copy(colorMode = MenuColorMode.SOLID, solidColor = style.firstColor()))
                                    rebuildColor()
                                }
                            }
                        }
                    })
                }
                MenuColorMode.RAINBOW -> {
                    colorBody.addView(label(AppLang.t("متن با طیف رنگین‌کمان رنگ می‌شود.", "The text is colored with the rainbow spectrum."), color = secondary, sizeSp = 11f))
                    colorBody.addView(stripView(FreeDesignColors.rainbowStops(), 22))
                }
                MenuColorMode.PALETTE -> {
                    val pal = FreeDesignColors.palette(s.paletteId)
                    colorBody.addView(label(AppLang.t("پالت فعلی: ${pal.title}", "Current palette: ${pal.title}")))
                    colorBody.addView(stripView(pal.colors, 22))
                    colorBody.addView(Button(activity).apply {
                        text = AppLang.t("انتخاب پالت…", "Choose a palette…"); isAllCaps = false; textSize = 12f
                        setOnClickListener { pickPalette() }
                    })
                }
            }
        }
        rebuildColor()

        // ===================== افکت خاموش و روشن =====================
        custom.addView(label(AppLang.t("✨ افکت متن", "✨ Text effect"), bold = true, color = primary, sizeSp = 12.5f).apply { setPadding(0, dp(12), 0, dp(2)) })

        val seekHeader = label(AppLang.t("مدت خاموش و روشن شدن: ${secondsText(s.blinkSeconds)}", "Blink duration: ${secondsText(s.blinkSeconds)}")).apply { setPadding(0, dp(6), 0, 0) }
        val seekBar = SeekBar(activity).apply {
            // هر پله نیم ثانیه: ۰٫۵ تا ۳۰ ثانیه
            max = ((IraniSyncSettings.MAX_BLINK_SECONDS - IraniSyncSettings.MIN_BLINK_SECONDS) * 2).toInt()
            progress = ((s.blinkSeconds - IraniSyncSettings.MIN_BLINK_SECONDS) * 2).toInt().coerceIn(0, max)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    val sec = IraniSyncSettings.MIN_BLINK_SECONDS + p / 2f
                    seekHeader.text = AppLang.t("مدت خاموش و روشن شدن: ${secondsText(sec)}", "Blink duration: ${secondsText(sec)}")
                    if (fromUser) setS(s.copy(blinkSeconds = sec))
                }

                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }

        val blinkSwitch = SwitchMaterial(activity).apply {
            text = AppLang.t("افکت خاموش و روشن شدن (مثل ارقام دیجیتالی یخچال)", "Blink effect (like a fridge's digital digits)")
            textSize = 12f
            setTextColor(textColor)
            isChecked = s.blink
            layoutDirection = AppLang.layoutDirection
            textDirection = AppLang.textDirection
            setOnCheckedChangeListener { _, checked ->
                setS(s.copy(blink = checked))
                val vis = if (checked) View.VISIBLE else View.GONE
                seekHeader.visibility = vis
                seekBar.visibility = vis
            }
        }
        custom.addView(blinkSwitch, LinearLayout.LayoutParams(-1, -2))
        seekHeader.visibility = if (s.blink) View.VISIBLE else View.GONE
        seekBar.visibility = if (s.blink) View.VISIBLE else View.GONE
        custom.addView(seekHeader, LinearLayout.LayoutParams(-1, -2))
        custom.addView(seekBar, LinearLayout.LayoutParams(-1, -2))
        custom.addView(
            label(AppLang.t("متن به‌اندازهٔ این مدت روشن می‌ماند و به‌اندازهٔ همین مدت خاموش می‌شود. پیش‌فرض ۳ ثانیه است.", "The text stays on for this duration and goes off for the same duration. The default is 3 seconds."), color = secondary, sizeSp = 10.5f)
        )

        // ===================== افکت متن آیتم‌های منو اصلی =====================
        custom.addView(label(AppLang.t("افکت متن آیتم‌های «تنظیمات منو اصلی»", "Text effect of the “Main menu settings” items"), bold = true).apply { setPadding(0, dp(10), 0, dp(2)) })
        effectName = label(effectTitle(), color = secondary, sizeSp = 11.5f)
        custom.addView(effectName)
        val btnRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        btnRow.addView(Button(activity).apply {
            text = AppLang.t("انتخاب افکت…", "Choose effect…"); isAllCaps = false; textSize = 12f
            setOnClickListener { pickMenuEffect() }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        btnRow.addView(Button(activity).apply {
            text = AppLang.t("بدون افکت اضافه", "No extra effect"); isAllCaps = false; textSize = 12f
            setOnClickListener {
                setS(s.copy(textEffectId = MainMenuSettings.EFFECT_NONE))
                effectName.text = effectTitle()
            }
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(6) })
        custom.addView(btnRow)
    }

    private fun effectTitle(): String =
        AppLang.t("افکت فعلی: ", "Current effect: ") + MainMenuEffects.titleOf(activity, s.textEffectId)

    /** همان پنجرهٔ «افکت متن آیتم‌ها» در تنظیمات منو اصلی، با همهٔ افکت‌های ثابت و متحرک. */
    private fun pickMenuEffect() {
        val mode = MainMenuMode.ANIMATED
        val cfg = MainMenuSettings.load(activity, mode).copy(textEffectId = s.textEffectId)
        MainMenuEffectPicker.show(activity, mode, cfg, true) { id ->
            setS(s.copy(textEffectId = id))
            effectName.text = effectTitle()
        }
    }
}
