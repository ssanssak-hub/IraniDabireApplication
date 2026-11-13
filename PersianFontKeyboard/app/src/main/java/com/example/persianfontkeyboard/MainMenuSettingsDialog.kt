package com.example.persianfontkeyboard

import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.switchmaterial.SwitchMaterial

/**
 * پنجرهٔ «تنظیمات منو اصلی».
 *
 * مرحلهٔ ۱: انتخاب نوع منو — «منو اصلی ثابت» یا «منو اصلی متحرک».
 * مرحلهٔ ۲: تنظیمات همان نوع (هر نوع تنظیمات جدا دارد) و دکمهٔ «اعمال».
 *
 * این پنجره به‌طور پیش‌فرض فقط منوی اصلی را تغییر می‌دهد؛ بخش «محل‌های اعمال» به کاربر اجازه می‌دهد
 * ظاهر منو را روی بخش‌های دیگر هم (یکی، چندتا یا همه) اعمال کند.
 */
object MainMenuSettingsDialog {

    fun show(activity: AppCompatActivity) {
        if (activity.isFinishing) return
        showChooser(activity)
    }

    // ------------------------------------------------------------------
    // مرحلهٔ ۱: انتخاب نوع منو
    // ------------------------------------------------------------------

    private fun showChooser(activity: AppCompatActivity) {
        val ui = WelcomeUi
        val textColor = ui.text(activity)
        val secondary = ui.secondary(activity)
        val primary = ui.primary(activity)
        val active = MainMenuSettings.activeMode(activity)
        var dialog: AlertDialog? = null

        val col = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ui.dp(activity, 18), ui.dp(activity, 8), ui.dp(activity, 18), ui.dp(activity, 4))
        }

        col.addView(TextView(activity).apply {
            text = AppLang.t("نوع منو اصلی را انتخاب کنید. هر نوع تنظیمات مخصوص خودش را دارد و بعد از «اعمال»، منوی اصلی با همان تنظیمات نمایش داده می‌شود.", "Choose the main menu type. Each type has its own settings, and after “Apply” the main menu is shown with those settings.")
            textSize = 12.5f
            setTextColor(secondary)
            textDirection = AppLang.textDirection
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            setLineSpacing(0f, 1.2f)
        }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = ui.dp(activity, 10) })

        for (mode in MainMenuMode.values()) {
            val isActive = mode == active
            val card = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(ui.dp(activity, 14), ui.dp(activity, 12), ui.dp(activity, 14), ui.dp(activity, 12))
                background = ui.rounded(
                    activity,
                    ui.withAlpha(primary, if (isActive) 40 else 14),
                    12,
                    if (isActive) primary else ui.withAlpha(secondary, 120)
                )
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    dialog?.dismiss()
                    showSettings(activity, mode)
                }
            }
            card.addView(TextView(activity).apply {
                text = if (isActive) AppLang.t("${mode.title}  ✓ فعال", "${mode.title}  ✓ Active") else mode.title
                textSize = 15f
                setTextColor(if (isActive) primary else textColor)
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textDirection = AppLang.textDirection
                textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            })
            card.addView(TextView(activity).apply {
                text = mode.description
                textSize = 11.5f
                setTextColor(secondary)
                textDirection = AppLang.textDirection
                textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                setLineSpacing(0f, 1.2f)
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(activity, 4) })
            col.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = ui.dp(activity, 10) })
        }

        val builder = AlertDialog.Builder(activity)
            .setTitle(AppLang.t("تنظیمات منو اصلی", "Main menu settings"))
            .setView(col)
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
        if (active != null) {
            builder.setNeutralButton(AppLang.t("بازگشت به منوی پیش‌فرض", "Back to the default menu")) { _, _ ->
                MainMenuSettings.setActiveMode(activity, null)
                MainMenuStyler.refresh(activity)
                Toast.makeText(activity, AppLang.t("منوی اصلی به حالت پیش‌فرض برگشت", "The main menu went back to the default"), Toast.LENGTH_SHORT).show()
            }
        }
        val created = builder.create()
        dialog = created
        created.showStyled(MenuTarget.MAIN_MENU_SETTINGS)
    }

    // ------------------------------------------------------------------
    // مرحلهٔ ۲: تنظیمات یک نوع منو
    // ------------------------------------------------------------------

    private fun showSettings(activity: AppCompatActivity, mode: MainMenuMode) {
        val ui = WelcomeUi
        val textColor = ui.text(activity)
        val secondary = ui.secondary(activity)
        val primary = ui.primary(activity)
        var cfg = MainMenuSettings.load(activity, mode)

        val col = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ui.dp(activity, 18), ui.dp(activity, 6), ui.dp(activity, 18), ui.dp(activity, 8))
        }

        fun label(value: String, bold: Boolean = false, color: Int = textColor, sizeSp: Float = 13f) =
            TextView(activity).apply {
                text = value
                textSize = sizeSp
                setTextColor(color)
                typeface = Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
                textDirection = AppLang.textDirection
                textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                setLineSpacing(0f, 1.2f)
            }

        fun section(title: String) {
            col.addView(
                label(title, bold = true, color = primary, sizeSp = 14f),
                LinearLayout.LayoutParams(-1, -2).apply {
                    topMargin = ui.dp(activity, 14)
                    bottomMargin = ui.dp(activity, 4)
                }
            )
        }

        fun hint(value: String) {
            col.addView(
                label(value, color = secondary, sizeSp = 11.5f),
                LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = ui.dp(activity, 4) }
            )
        }

        // ---------- پیش‌نمایش زنده ----------
        val previewBox = MainMenuPreviewView(activity).apply {
            background = ui.rounded(activity, ui.surface(activity), 10, ui.withAlpha(secondary, 120))
        }

        fun refreshPreview() {
            previewBox.setConfig(cfg)
        }

        fun seek(
            caption: String,
            min: Int,
            max: Int,
            value: Int,
            fmt: (Int) -> String,
            onChange: (Int) -> Unit
        ) {
            val header = label("$caption: ${fmt(value)}")
            col.addView(header, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(activity, 6) })
            val bar = SeekBar(activity).apply {
                this.max = max - min
                progress = value - min
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                        val v = min + p
                        header.text = "$caption: ${fmt(v)}"
                        if (fromUser) onChange(v)
                    }

                    override fun onStartTrackingTouch(sb: SeekBar?) {}
                    override fun onStopTrackingTouch(sb: SeekBar?) {}
                })
            }
            col.addView(bar, LinearLayout.LayoutParams(-1, -2))
        }

        fun switch(caption: String, on: Boolean, onChange: (Boolean) -> Unit) {
            val sw = SwitchMaterial(activity).apply {
                text = caption
                textSize = 13f
                setTextColor(textColor)
                isChecked = on
                layoutDirection = AppLang.layoutDirection
                textDirection = AppLang.textDirection
                setOnCheckedChangeListener { _, checked -> onChange(checked) }
            }
            col.addView(sw, LinearLayout.LayoutParams(-1, -2))
        }

        fun chip(caption: String, selected: Boolean, onClick: () -> Unit): TextView =
            TextView(activity).apply {
                text = caption
                textSize = 12f
                gravity = Gravity.CENTER
                setTextColor(if (selected) ui.surface(activity) else textColor)
                background = ui.rounded(
                    activity, if (selected) primary else ui.withAlpha(secondary, 40), 16
                )
                setPadding(ui.dp(activity, 10), ui.dp(activity, 6), ui.dp(activity, 10), ui.dp(activity, 6))
                setOnClickListener { onClick() }
            }

        fun stripView(colors: IntArray, heightDp: Int): View = View(activity).apply {
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                if (colors.size >= 2) colors else intArrayOf(colors.firstOrNull() ?: 0, colors.firstOrNull() ?: 0)
            ).apply { cornerRadius = ui.dp(activity, 8).toFloat() }
            layoutParams = LinearLayout.LayoutParams(-1, ui.dp(activity, heightDp))
        }

        fun circle(color: Int, selected: Boolean): View = View(activity).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(color)
                setStroke(ui.dp(activity, if (selected) 3 else 1), if (selected) primary else ui.withAlpha(secondary, 140))
            }
        }

        // ===================== جلوه =====================
        section(AppLang.t("✨ افکت و جلوه", "✨ Effects"))
        hint(
            if (mode == MainMenuMode.ANIMATED)
                AppLang.t("دو بخش مستقل: «قلم زیر آیتم‌ها» (قلم‌های متحرک طراحی آزاد) و «افکت متن آیتم‌ها» (افکت‌های ساخت زیرنویس و متن روی فیلم). می‌توانی هر دو را با هم فعال کنی.", "Two independent parts: “Pen under items” (animated Free Design pens) and “Item text effect” (subtitle and video-text effects). You can enable both together.")
            else
                AppLang.t("دو بخش مستقل: «قلم زیر آیتم‌ها» (قلم‌های ثابت طراحی آزاد) و «افکت متن آیتم‌ها» (سایه، درخشش و …). می‌توانی هر دو را با هم فعال کنی.", "Two independent parts: “Pen under items” (fixed Free Design pens) and “Item text effect” (shadow, glow, …). You can enable both together.")
        )
        val penBtn = android.widget.Button(activity).apply { isAllCaps = false; textSize = 12.5f }
        val textFxBtn = android.widget.Button(activity).apply { isAllCaps = false; textSize = 12.5f }
        fun refreshEffectLabel() {
            penBtn.text = AppLang.t("قلم زیر آیتم‌ها: ${MainMenuEffects.titleOf(activity, cfg.effectId)}  ▾", "Pen under items: ${MainMenuEffects.titleOf(activity, cfg.effectId)}  ▾")
            textFxBtn.text = AppLang.t("افکت متن آیتم‌ها: ${MainMenuEffects.titleOf(activity, cfg.textEffectId)}  ▾", "Item text effect: ${MainMenuEffects.titleOf(activity, cfg.textEffectId)}  ▾")
        }
        penBtn.setOnClickListener {
            MainMenuEffectPicker.show(activity, mode, cfg, false) { id ->
                cfg = cfg.copy(effectId = id)
                refreshEffectLabel()
                refreshPreview()
            }
        }
        textFxBtn.setOnClickListener {
            MainMenuEffectPicker.show(activity, mode, cfg, true) { id ->
                cfg = cfg.copy(textEffectId = id)
                refreshEffectLabel()
                refreshPreview()
            }
        }
        refreshEffectLabel()
        col.addView(penBtn, LinearLayout.LayoutParams(-1, -2))
        col.addView(textFxBtn, LinearLayout.LayoutParams(-1, -2))
        seek(
            AppLang.t("سایهٔ متن (مثل زیرنویس)", "Text shadow (like subtitles)"), 0, 8, cfg.shadowSize,
            { v -> if (v == 0) AppLang.t("بدون سایه", "No shadow") else "$v" }
        ) { v ->
            cfg = cfg.copy(shadowSize = v)
            refreshPreview()
        }
        switch(AppLang.t("جعبهٔ پس‌زمینه پشت متن (مثل زیرنویس)", "Background box behind the text (like subtitles)"), cfg.boxEnabled) { on ->
            cfg = cfg.copy(boxEnabled = on)
            refreshPreview()
        }
        seek(AppLang.t("شفافیت جعبه", "Box opacity"), 10, 100, cfg.boxOpacity, { v -> AppLang.t("$v٪", "$v%") }) { v ->
            cfg = cfg.copy(boxOpacity = v)
            refreshPreview()
        }

        // ===================== رنگ =====================
        section(AppLang.t("🎨 رنگ آیتم‌ها", "🎨 Item colors"))
        val colorChips = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        val colorBody = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        col.addView(colorChips, LinearLayout.LayoutParams(-1, -2))
        col.addView(colorBody, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(activity, 8) })

        lateinit var rebuildColor: () -> Unit

        fun pickPalette() {
            var d: AlertDialog? = null
            val list = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(ui.dp(activity, 14), ui.dp(activity, 6), ui.dp(activity, 14), ui.dp(activity, 6))
            }
            for (p in FreeDesignColors.palettes) {
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(ui.dp(activity, 6), ui.dp(activity, 5), ui.dp(activity, 6), ui.dp(activity, 5))
                    if (p.id == cfg.paletteId) background = ui.rounded(activity, 0, 10, primary)
                    setOnClickListener {
                        cfg = cfg.copy(colorMode = MenuColorMode.PALETTE, paletteId = p.id)
                        d?.dismiss()
                        rebuildColor()
                        refreshPreview()
                    }
                }
                row.addView(stripView(p.colors, 34), LinearLayout.LayoutParams(0, ui.dp(activity, 34), 1f))
                row.addView(label(p.title, sizeSp = 12f).apply { minWidth = ui.dp(activity, 72); gravity = Gravity.CENTER })
                list.addView(row)
            }
            val sc = MaxHeightScrollView(activity).apply {
                maxHeightPx = (activity.resources.displayMetrics.heightPixels * 0.6f).toInt()
                addView(list)
            }
            d = AlertDialog.Builder(activity).setTitle(AppLang.t("انتخاب پالت رنگی", "Choose a color palette")).setView(sc)
                .setNegativeButton(AppLang.t("بستن", "Close"), null).showStyled(MenuTarget.MAIN_MENU_SETTINGS)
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
                    }, m == cfg.colorMode
                ) {
                    cfg = cfg.copy(colorMode = m)
                    rebuildColor()
                    refreshPreview()
                }
                colorChips.addView(c, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = ui.dp(activity, 4) })
            }
            colorBody.removeAllViews()
            when (cfg.colorMode) {
                MenuColorMode.THEME_SYNC -> {
                    colorBody.addView(label(
                        AppLang.t("رنگ متن و آیکون‌ها از تمِ انتخاب‌شده در دکمهٔ «انتخاب تم» گرفته می‌شود و با عوض شدن تم، خودکار عوض می‌شود.", "The text and icon color comes from the theme chosen with the “Choose theme” button and changes automatically when the theme changes."),
                        color = secondary, sizeSp = 11.5f
                    ))
                    val t = ThemeManager.currentTheme(activity)
                    val sw = if (ThemeManager.isDark(activity)) t.darkSwatch else t.lightSwatch
                    colorBody.addView(label(AppLang.t("تم فعلی: ${t.title}", "Current theme: ${t.title}"), sizeSp = 12f))
                    colorBody.addView(stripView(sw, 22))
                }
                MenuColorMode.SOLID -> {
                    colorBody.addView(label(AppLang.t("رنگ‌های تنظیمات متن:", "Text settings colors:"), sizeSp = 12f))
                    val grid = android.widget.GridLayout(activity).apply { columnCount = 6 }
                    for (opt in TextColorManager.namedColors()) {
                        val col0 = opt.color ?: continue
                        val v = circle(col0, col0 == cfg.solidColor)
                        v.contentDescription = opt.name
                        v.setOnClickListener {
                            cfg = cfg.copy(solidColor = col0)
                            rebuildColor()
                            refreshPreview()
                        }
                        grid.addView(v, android.widget.GridLayout.LayoutParams().apply {
                            width = ui.dp(activity, 36); height = ui.dp(activity, 36)
                            setMargins(ui.dp(activity, 5), ui.dp(activity, 5), ui.dp(activity, 5), ui.dp(activity, 5))
                        })
                    }
                    colorBody.addView(grid)
                    colorBody.addView(android.widget.Button(activity).apply {
                        text = AppLang.t("رنگ‌های طراحی آزاد و رنگ دلخواه…", "Free Design colors and a custom color…"); isAllCaps = false; textSize = 12f
                        setOnClickListener {
                            FreeDesignColorDialog.show(
                                activity, FreeDesignColorDialog.Mode.LETTER,
                                PenColorStyle.solid(cfg.solidColor)
                            ) { style, _ ->
                                if (style != null) {
                                    cfg = cfg.copy(colorMode = MenuColorMode.SOLID, solidColor = style.firstColor())
                                    rebuildColor()
                                    refreshPreview()
                                }
                            }
                        }
                    })
                }
                MenuColorMode.RAINBOW -> {
                    colorBody.addView(label(AppLang.t("هر آیتم با طیف رنگین‌کمان (با شروع متفاوت) رنگ می‌شود.", "Each item is colored with the rainbow spectrum (with a different start)."), color = secondary, sizeSp = 11.5f))
                    colorBody.addView(stripView(FreeDesignColors.rainbowStops(), 22))
                }
                MenuColorMode.PALETTE -> {
                    val pal = FreeDesignColors.palette(cfg.paletteId)
                    colorBody.addView(label(AppLang.t("پالت فعلی: ${pal.title}", "Current palette: ${pal.title}"), sizeSp = 12f))
                    colorBody.addView(stripView(pal.colors, 22))
                    colorBody.addView(android.widget.Button(activity).apply {
                        text = AppLang.t("انتخاب پالت…", "Choose a palette…"); isAllCaps = false; textSize = 12f
                        setOnClickListener { pickPalette() }
                    })
                }
            }
        }
        rebuildColor()

        // ===================== فونت =====================
        section(AppLang.t("🔤 فونت منو اصلی", "🔤 Main menu font"))
        hint(AppLang.t("از همان پنجرهٔ «افزودن و انتخاب فونت» استفاده می‌شود. فونتی که اینجا انتخاب کنید فقط برای منوی اصلی و بخش‌هایی است که در «محل‌های اعمال» تیک بزنید؛ فونت بقیهٔ برنامه عوض نمی‌شود.", "The same “Add and choose font” window is used. The font you choose here is only for the main menu and the parts you tick in “Where to apply”; the font of the rest of the app doesn't change."))
        val fontBtn = android.widget.Button(activity).apply { isAllCaps = false; textSize = 12.5f }
        fun refreshFontLabel() {
            val f = cfg.fontFile
            fontBtn.text = AppLang.t("فونت: ${if (f.isNullOrBlank()) "پیش‌فرض" else FontManager.displayName(f)}  ▾", "Font: ${if (f.isNullOrBlank()) "Default" else FontManager.displayName(f)}  ▾")
        }
        fontBtn.setOnClickListener {
            val snap = FontManager.snapshotSelection(activity)
            FontManager.showFontPickerDialog(activity, forApp = false) { chosen ->
                // انتخاب فونت نباید فونت عمومی یا استودیوها را عوض کند
                FontManager.restoreSelection(activity, snap)
                cfg = cfg.copy(fontFile = chosen)
                refreshFontLabel()
                refreshPreview()
            }
        }
        val fontReset = android.widget.Button(activity).apply {
            text = AppLang.t("فونت پیش‌فرض منو", "Default menu font"); isAllCaps = false; textSize = 12f
            setOnClickListener {
                cfg = cfg.copy(fontFile = null)
                refreshFontLabel()
                refreshPreview()
            }
        }
        refreshFontLabel()
        col.addView(fontBtn, LinearLayout.LayoutParams(-1, -2))
        col.addView(fontReset, LinearLayout.LayoutParams(-1, -2))

        // ===================== اندازهٔ متن =====================
        section(AppLang.t("🔠 اندازهٔ متن منو اصلی", "🔠 Main menu text size"))
        seek(
            AppLang.t("اندازهٔ متن", "Text size"), MainMenuSettings.MIN_TEXT_SP.toInt(), MainMenuSettings.MAX_TEXT_SP.toInt(),
            cfg.textSizeSp.toInt(),
            { v -> if (v == MainMenuSettings.DEFAULT_TEXT_SP.toInt()) AppLang.t("$v (پیش‌فرض)", "$v (default)") else "$v" }
        ) { v ->
            cfg = cfg.copy(textSizeSp = v.toFloat())
            refreshPreview()
        }

        // ===================== ظاهر آیتم‌ها =====================
        section(AppLang.t("🎛 ظاهر آیتم‌ها", "🎛 Item look"))
        switch(AppLang.t("نمایش آیکون کنار آیتم‌ها", "Show an icon next to items"), cfg.showIcons) { on ->
            cfg = cfg.copy(showIcons = on)
            refreshPreview()
        }
        switch(AppLang.t("متن ضخیم", "Bold text"), cfg.bold) { on ->
            cfg = cfg.copy(bold = on)
            refreshPreview()
        }
        seek(
            AppLang.t("فاصلهٔ اضافهٔ بالا و پایین هر آیتم", "Extra space above and below each item"),
            MainMenuSettings.MIN_ITEM_PADDING_DP, MainMenuSettings.MAX_ITEM_PADDING_DP,
            cfg.itemPaddingDp,
            { v -> if (v == 0) AppLang.t("پیش‌فرض", "Default") else "$v dp" }
        ) { v ->
            cfg = cfg.copy(itemPaddingDp = v)
            refreshPreview()
        }

        // ===================== فقط منوی متحرک =====================
        if (mode == MainMenuMode.ANIMATED) {
            section(AppLang.t("⏱ زمان اجرای منوی متحرک", "⏱ Animated menu run time"))
            hint(AppLang.t("بعد از هر بار باز شدن منو، حرکت به‌اندازهٔ این زمان اجرا می‌شود و بعد می‌ایستد. «همیشه» یعنی تا وقتی منو باز است ادامه دارد (پیش‌فرض).", "Each time the menu opens, the motion runs for this long and then stops. “Always” means it continues as long as the menu is open (default)."))
            val durChips = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            val durRow2 = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            fun rebuildDuration() {
                durChips.removeAllViews()
                durRow2.removeAllViews()
                MainMenuSettings.DURATION_OPTIONS.forEachIndexed { i, sec ->
                    val caption = if (sec == MainMenuSettings.DURATION_ALWAYS) AppLang.t("همیشه", "Always") else AppLang.t("$sec ثانیه", "$sec seconds")
                    val target = if (i < 4) durChips else durRow2
                    target.addView(
                        chip(caption, cfg.durationSec == sec) {
                            cfg = cfg.copy(durationSec = sec)
                            rebuildDuration()
                        },
                        LinearLayout.LayoutParams(0, -2, 1f).apply {
                            marginEnd = ui.dp(activity, 4); topMargin = ui.dp(activity, 4)
                        }
                    )
                }
            }
            rebuildDuration()
            col.addView(durChips, LinearLayout.LayoutParams(-1, -2))
            col.addView(durRow2, LinearLayout.LayoutParams(-1, -2))

            seek(
                AppLang.t("سرعت حرکت", "Motion speed"),
                MainMenuSettings.MIN_SPEED_PERCENT, MainMenuSettings.MAX_SPEED_PERCENT,
                cfg.speedPercent,
                { v -> if (v == 100) AppLang.t("۱۰۰٪ (عادی)", "100% (normal)") else AppLang.t("$v٪", "$v%") }
            ) { v ->
                cfg = cfg.copy(speedPercent = v)
                refreshPreview()
            }
            hint(AppLang.t("سرعت روی قلم‌های متحرک اثر مستقیم دارد و در افکت‌های متنی، فاصلهٔ بین تکرارها را تنظیم می‌کند.", "Speed directly affects the animated pens, and in text effects it sets the gap between repeats."))
        }

        // ===================== تعداد دفعات اعمال =====================
        section(AppLang.t("🔁 تعداد دفعات اعمال روی متن و کیبورد", "🔁 Number of times applied to text and keyboard"))
        hint(
            AppLang.t("با هر بار زدن دکمهٔ «اعمال ظاهر منو روی متن»، افکت‌های حرکتی منو به همین تعداد پشت‌سرهم اجرا می‌شوند. ", "Each time you tap the “Apply menu look to text” button, the menu's motion effects run this many times in a row. ") +
                AppLang.t("عدد را خودت وارد کن (۱ تا ۹۹)؛ «همیشه» یعنی تا وقتی دوباره دکمه را نزده‌ای (توقف) ادامه دارد. ", "Type the number yourself (1 to 99); “Always” means it continues until you tap the button again (stop). ") +
                AppLang.t("پیش‌فرض: ۱ بار.", "Default: 1 time.")
        )
        if (mode == MainMenuMode.FIXED) {
            hint(AppLang.t("منو اصلی ثابت حرکتی ندارد؛ پس این عددها فقط در «منو اصلی متحرک» اثر دیده می‌شوند (برای این نوع منو هم ذخیره می‌شوند).", "The fixed main menu has no motion, so these numbers only show an effect in the “Animated main menu” (they are saved for this type too)."))
        }

        fun parseDigits(raw: String): Int? {
            val sb = StringBuilder()
            for (ch in raw) {
                when (ch) {
                    in '0'..'9' -> sb.append(ch)
                    in '۰'..'۹' -> sb.append('0' + (ch - '۰'))
                    in '٠'..'٩' -> sb.append('0' + (ch - '٠'))
                    else -> {}
                }
            }
            return sb.toString().toIntOrNull()
        }

        /** یک ردیف «عدد + همیشه»؛ [onChange] با مقدار معتبر (۱ تا ۹۹، یا ۰ برای همیشه) صدا زده می‌شود. */
        fun applyTimesRow(caption: String, initial: Int, onChange: (Int) -> Unit) {
            col.addView(
                label(caption),
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(activity, 8) }
            )
            var always = initial == MainMenuSettings.APPLY_ALWAYS
            var silent = false
            val input = android.widget.EditText(activity).apply {
                inputType = android.text.InputType.TYPE_CLASS_NUMBER
                gravity = Gravity.CENTER
                textSize = 14f
                setTextColor(textColor)
                setHintTextColor(secondary)
                setSingleLine()
                filters = arrayOf<android.text.InputFilter>(android.text.InputFilter.LengthFilter(2))
                setText(if (always) "" else initial.toString())
                setHint(AppLang.t("همیشه", "Always"))
                isEnabled = !always
            }
            val chipHolder = LinearLayout(activity)
            fun renderChip() {
                chipHolder.removeAllViews()
                chipHolder.addView(
                    chip(AppLang.t("همیشه", "Always"), always) {
                        always = !always
                        silent = true
                        if (always) {
                            input.setText("")
                            onChange(MainMenuSettings.APPLY_ALWAYS)
                        } else {
                            input.setText(MainMenuSettings.DEFAULT_APPLY_TIMES.toString())
                            onChange(MainMenuSettings.DEFAULT_APPLY_TIMES)
                        }
                        silent = false
                        input.isEnabled = !always
                        renderChip()
                    }
                )
            }
            input.addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
                override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
                override fun afterTextChanged(e: android.text.Editable?) {
                    if (silent || always) return
                    val v = parseDigits(e?.toString().orEmpty()) ?: return
                    onChange(v.coerceIn(MainMenuSettings.MIN_APPLY_TIMES, MainMenuSettings.MAX_APPLY_TIMES))
                }
            })
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            row.addView(input, LinearLayout.LayoutParams(ui.dp(activity, 90), -2))
            row.addView(
                chipHolder,
                LinearLayout.LayoutParams(-2, -2).apply { marginStart = ui.dp(activity, 12) }
            )
            col.addView(row, LinearLayout.LayoutParams(-1, -2))
            renderChip()
        }

        applyTimesRow(AppLang.t("تعداد اعمال روی متن (کادرهای تایپ و نمایش)", "Times applied to text (typing and display boxes)"), cfg.textApplyTimes) { v ->
            cfg = cfg.copy(textApplyTimes = v)
        }
        applyTimesRow(AppLang.t("تعداد اعمال روی کیبورد اپلیکیشن", "Times applied to the app keyboard"), cfg.keyboardApplyTimes) { v ->
            cfg = cfg.copy(keyboardApplyTimes = v)
        }

        // ===================== محل‌های اعمال =====================
        section(AppLang.t("📍 محل‌های اعمال ظاهر منو", "📍 Where the menu look applies"))
        hint(
            AppLang.t("پیش‌فرض: این ظاهر فقط روی خود منو اصلی اعمال می‌شود. هر جای دیگری را که تیک بزنی، همین فونت، رنگ، افکت، سایه و … در آن بخش هم دیده می‌شود؛ می‌توانی یکی، چند تا یا همه را انتخاب کنی. با برداشتن تیک، آن بخش به ظاهر اولش برمی‌گردد.", "Default: this look only applies to the main menu itself. Wherever else you tick, the same font, color, effect, shadow and so on will show there too; you can choose one, several or all. Unticking returns that part to its original look.")
        )
        hint(
            if (mode == MainMenuMode.ANIMATED)
                AppLang.t("در کادرهای تایپ و نتیجه (کادر اصلی، تبدیل به دبیره، متن مستقل) فونت، اندازه، رنگ، سایه، جعبه، قلم زیر سطرها و حرکت ملایم رنگ و قلم اعمال می‌شود؛ افکت‌های حرکتی زیرنویس روی برچسب‌ها و جدول و تغییرات نسخه خودکار اجرا می‌شوند و روی متنی که در کادرها نوشته‌اید با زدن دکمهٔ «اعمال ظاهر منو روی متن» اجرا می‌شوند (نگه‌داشتن دکمه، افکت را دوباره اجرا می‌کند). متن شما بعد از افکت دقیقاً همان‌طور که بود برمی‌گردد.", "In typing and result boxes (main box, Convert to Script, standalone text) the font, size, color, shadow, box, line pen and a soft color and pen motion apply; subtitle motion effects run automatically on labels, tables and version changes, and on the text you wrote in the boxes they run when you tap the “Apply menu look to text” button (holding the button replays the effect). Your text returns exactly as it was after the effect.")
            else
                AppLang.t("در کادرهای تایپ و نتیجه (کادر اصلی، تبدیل به دبیره، متن مستقل) فونت، اندازه، رنگ، افکت، سایه، جعبه و قلم زیر سطرها اعمال می‌شود. اندازه نسبت به اندازهٔ خود برنامه است و اسلایدر اندازه همچنان کار می‌کند. در کادرهای دارای حروف باستانی فونت خودِ دبیره می‌ماند تا حروف خراب نشوند.", "In typing and result boxes (main box, Convert to Script, standalone text) the font, size, color, effect, shadow, box and line pen apply. The size is relative to the app's own size and the size slider still works. In boxes with ancient letters the script's own font stays so the letters aren't broken.")
        )
        col.addView(CheckBox(activity).apply {
            text = AppLang.t("منو اصلی  (همیشه)", "Main menu  (always)")
            textSize = 13f
            setTextColor(textColor)
            isChecked = true
            isEnabled = false
            layoutDirection = AppLang.layoutDirection
            textDirection = AppLang.textDirection
        }, LinearLayout.LayoutParams(-1, -2))

        switch(AppLang.t("اعمال ظاهر روی کادر اصلی صفحهٔ اول حتی وقتی کیبورد گوشی و کیبورد اپلیکیشن هر دو بسته‌اند", "Apply the look to the main box on the first page even when both the phone keyboard and the app keyboard are closed"), cfg.frameWhenClosed) { on ->
            cfg = cfg.copy(frameWhenClosed = on)
        }
        hint(AppLang.t("دکمهٔ «اعمال ظاهر منو روی متن»: در صفحهٔ اصلی آیکون «ظاهر منو» بالای صفحه (کنار پاک کردن، تنظیمات متن و …) است و در «تنظیمات میانبرها» هم می‌توان آن را به میانبرها اضافه کرد؛ در بقیهٔ صفحه‌ها (مثل تبدیل به دبیره) کنار کادر متن است. بعد از نوشتن متن آن را بزنید تا ظاهر منو (حتی فونت روی حروف باستانی) کامل روی متن و کیبورد بنشیند. زدن دوباره، اعمال را متوقف می‌کند و نگه‌داشتن دکمه، افکت را دوباره پخش می‌کند.", "The “Apply menu look to text” button: on the main screen it is the “Menu look” icon at the top of the page (next to Clear, Text settings, …) and you can also add it to shortcuts in “Shortcut settings”; on other pages (like Convert to Script) it is next to the text box. After writing text, tap it so the menu look (even the font on ancient letters) fully applies to the text and keyboard. Tapping again stops the application, and holding the button replays the effect."))

        val targetBoxes = ArrayList<Pair<MenuTarget, CheckBox>>()

        // «اولویت در تداخل» هر بخش؛ با دکمهٔ «اعمال» ذخیره می‌شود
        val policies = HashMap<String, LookPriority>()
        for (t in MenuTarget.values()) policies[t.key] = MenuLookPolicy.stored(activity, t)
        val priorityViews = HashMap<String, TextView>()

        fun priorityText(t: MenuTarget): String =
            AppLang.t("⚖️ اولویت در تداخل: ${(policies[t.key] ?: LookPriority.BOTH).title}  ▾", "⚖️ Conflict priority: ${(policies[t.key] ?: LookPriority.BOTH).title}  ▾")

        fun choosePriority(titleText: String, current: LookPriority, onPick: (LookPriority) -> Unit) {
            val all = LookPriority.values()
            val names = all.map { it.title + "\n" + it.description }.toTypedArray()
            AlertDialog.Builder(activity)
                .setTitle(titleText)
                .setSingleChoiceItems(names, all.indexOf(current)) { d, which ->
                    onPick(all[which])
                    d.dismiss()
                }
                .setNegativeButton(AppLang.t("بستن", "Close"), null)
                .showStyled(MenuTarget.MAIN_MENU_SETTINGS)
        }

        fun updateTargets() {
            val chosen = HashSet<String>()
            for ((t, box) in targetBoxes) if (box.isChecked) chosen.add(t.key)
            cfg = cfg.copy(targets = chosen)
        }

        val targetBulk = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            val all = android.widget.Button(activity).apply {
                text = AppLang.t("همهٔ بخش‌ها", "All parts"); isAllCaps = false; textSize = 11.5f
                setOnClickListener {
                    for ((_, box) in targetBoxes) box.isChecked = true
                    updateTargets()
                }
            }
            val none = android.widget.Button(activity).apply {
                text = AppLang.t("فقط منو اصلی", "Main menu only"); isAllCaps = false; textSize = 11.5f
                setOnClickListener {
                    for ((_, box) in targetBoxes) box.isChecked = false
                    updateTargets()
                }
            }
            addView(all, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = ui.dp(activity, 4) })
            addView(none, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = ui.dp(activity, 4) })
        }
        col.addView(targetBulk, LinearLayout.LayoutParams(-1, -2))

        hint(AppLang.t("اگر یک بخش تیک خورده باشد، زیر آن «اولویت در تداخل» دیده می‌شود. اگر همان بخش انیمیشن خودش یا تم متحرک اپلیکیشن را هم دارد، همین‌جا تعیین می‌کنید کدام اجرا شود: ظاهر منو اصلی، تم اپلیکیشن، یا انیمیشن خود بخش. در «صفحه‌ها» لایهٔ زندهٔ تم هم بر همین اساس خاموش می‌شود؛ در «پنجره‌ها» فقط ظاهر منو اعمال یا کنار گذاشته می‌شود.", "If a part is ticked, “Conflict priority” appears under it. If that part also has its own animation or the app's animated theme, you decide here which one runs: the main menu look, the app theme, or the part's own animation. In “Screens” the theme's live layer is turned off accordingly; in “Windows” the menu look is just applied or set aside."))
        val bulkPriority = android.widget.Button(activity).apply {
            text = AppLang.t("تعیین اولویت برای همهٔ بخش‌های تیک‌خورده", "Set priority for all ticked parts"); isAllCaps = false; textSize = 11.5f
            setOnClickListener {
                choosePriority(AppLang.t("اولویت همهٔ بخش‌های تیک‌خورده", "Priority of all ticked parts"), LookPriority.BOTH) { p ->
                    for ((t, box) in targetBoxes) if (box.isChecked) {
                        policies[t.key] = p
                        priorityViews[t.key]?.text = priorityText(t)
                    }
                }
            }
        }
        col.addView(bulkPriority, LinearLayout.LayoutParams(-1, -2))

        for (group in MenuTarget.groups()) {
            col.addView(
                label(group, bold = true, color = secondary, sizeSp = 12f),
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(activity, 8) }
            )
            for (t in MenuTarget.inGroup(group)) {
                val box = CheckBox(activity).apply {
                    text = t.title
                    textSize = 13f
                    setTextColor(textColor)
                    isChecked = t.key in cfg.targets
                    layoutDirection = AppLang.layoutDirection
                    textDirection = AppLang.textDirection
                }
                val prio = label(priorityText(t), color = secondary, sizeSp = 11.5f).apply {
                    setPadding(ui.dp(activity, 36), ui.dp(activity, 2), ui.dp(activity, 8), ui.dp(activity, 6))
                    visibility = if (t.key in cfg.targets) View.VISIBLE else View.GONE
                    setOnClickListener {
                        choosePriority(t.title, policies[t.key] ?: LookPriority.BOTH) { p ->
                            policies[t.key] = p
                            text = priorityText(t)
                        }
                    }
                }
                priorityViews[t.key] = prio
                box.setOnCheckedChangeListener { _, checked ->
                    prio.visibility = if (checked) View.VISIBLE else View.GONE
                    updateTargets()
                }
                targetBoxes.add(t to box)
                col.addView(box, LinearLayout.LayoutParams(-1, -2))
                col.addView(prio, LinearLayout.LayoutParams(-1, -2))
            }
        }

        // ===================== آیتم‌های منو =====================
        section(AppLang.t("📋 آیتم‌های منو اصلی", "📋 Main menu items"))
        hint(AppLang.t("آیتم‌هایی که تیک ندارند از منوی اصلی پنهان می‌شوند (در میانبرها همچنان قابل استفاده‌اند). «تنظیمات منو اصلی» همیشه نمایش داده می‌شود.", "Items without a tick are hidden from the main menu (they can still be used in shortcuts). “Main menu settings” is always shown."))

        val items = MainMenuSettings.menuItems(activity)
        val boxes = ArrayList<Pair<MainMenuItemInfo, CheckBox>>()

        fun updateHidden() {
            val hidden = HashSet<String>()
            for ((info, box) in boxes) if (!box.isChecked && !info.protectedItem) hidden.add(info.name)
            cfg = cfg.copy(hiddenItems = hidden)
        }

        val bulkRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            val all = android.widget.Button(activity).apply {
                text = AppLang.t("انتخاب همه", "Select all"); isAllCaps = false; textSize = 11.5f
                setOnClickListener {
                    for ((_, box) in boxes) box.isChecked = true
                    updateHidden()
                }
            }
            val none = android.widget.Button(activity).apply {
                text = AppLang.t("هیچ‌کدام", "None"); isAllCaps = false; textSize = 11.5f
                setOnClickListener {
                    for ((info, box) in boxes) box.isChecked = info.protectedItem
                    updateHidden()
                }
            }
            addView(all, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = ui.dp(activity, 4) })
            addView(none, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = ui.dp(activity, 4) })
        }
        col.addView(bulkRow, LinearLayout.LayoutParams(-1, -2))

        for (info in items) {
            val box = CheckBox(activity).apply {
                text = if (info.protectedItem) AppLang.t("${info.title}  (همیشه نمایش داده می‌شود)", "${info.title}  (always shown)") else info.title
                textSize = 13f
                setTextColor(textColor)
                isChecked = info.name !in cfg.hiddenItems || info.protectedItem
                isEnabled = !info.protectedItem
                layoutDirection = AppLang.layoutDirection
                textDirection = AppLang.textDirection
                setOnCheckedChangeListener { _, _ -> updateHidden() }
            }
            boxes.add(info to box)
            col.addView(box, LinearLayout.LayoutParams(-1, -2))
        }

        // ---------- ساختار پنجره ----------
        val scroll = MaxHeightScrollView(activity).apply {
            maxHeightPx = (activity.resources.displayMetrics.heightPixels * 0.52f).toInt()
            addView(col)
        }
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ui.dp(activity, 16), ui.dp(activity, 8), ui.dp(activity, 16), 0)
            addView(previewBox, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = ui.dp(activity, 6) })
            addView(scroll, LinearLayout.LayoutParams(-1, -2))
        }
        refreshPreview()

        AlertDialog.Builder(activity)
            .setTitle(mode.title)
            .setView(root)
            .setPositiveButton(AppLang.t("اعمال", "Apply")) { _, _ ->
                MainMenuSettings.save(activity, mode, cfg)
                MainMenuSettings.setActiveMode(activity, mode)
                for (t in MenuTarget.values()) MenuLookPolicy.set(activity, t, policies[t.key] ?: LookPriority.BOTH)
                MainMenuStyler.refresh(activity)
                MenuLookPolicy.refreshOverlays(activity)
                Toast.makeText(activity, AppLang.t("«${mode.title}» اعمال شد", "“${mode.title}” applied"), Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton(AppLang.t("بازنشانی", "Reset")) { _, _ ->
                MainMenuSettings.reset(activity, mode)
                MenuLookPolicy.resetAll(activity)
                if (MainMenuSettings.activeMode(activity) == mode) MainMenuStyler.refresh(activity)
                MenuLookPolicy.refreshOverlays(activity)
                Toast.makeText(activity, AppLang.t("تنظیمات «${mode.title}» به حالت اولیه برگشت", "“${mode.title}” settings went back to the initial state"), Toast.LENGTH_SHORT).show()
                showSettings(activity, mode)
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .create()
            .also { dlg ->
                // راه برگشت همیشه خوانا بماند، حتی اگر ظاهر منو رنگ نامناسبی داشته باشد
                // (شنونده پیش از اعمال ظاهر اجرا می‌شود)
                dlg.setOnShowListener {
                    for (b in intArrayOf(AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEUTRAL, AlertDialog.BUTTON_NEGATIVE)) {
                        MainMenuApply.keepColor(dlg.getButton(b))
                    }
                }
                dlg.showStyled(MenuTarget.MAIN_MENU_SETTINGS)
            }
    }
}
