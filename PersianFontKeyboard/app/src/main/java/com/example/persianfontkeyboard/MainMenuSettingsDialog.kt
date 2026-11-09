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
            text = "نوع منو اصلی را انتخاب کنید. هر نوع تنظیمات مخصوص خودش را دارد و بعد از «اعمال»، منوی اصلی با همان تنظیمات نمایش داده می‌شود."
            textSize = 12.5f
            setTextColor(secondary)
            textDirection = View.TEXT_DIRECTION_RTL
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
                text = if (isActive) "${mode.title}  ✓ فعال" else mode.title
                textSize = 15f
                setTextColor(if (isActive) primary else textColor)
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textDirection = View.TEXT_DIRECTION_RTL
                textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            })
            card.addView(TextView(activity).apply {
                text = mode.description
                textSize = 11.5f
                setTextColor(secondary)
                textDirection = View.TEXT_DIRECTION_RTL
                textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                setLineSpacing(0f, 1.2f)
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(activity, 4) })
            col.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = ui.dp(activity, 10) })
        }

        val builder = AlertDialog.Builder(activity)
            .setTitle("تنظیمات منو اصلی")
            .setView(col)
            .setNegativeButton("بستن", null)
        if (active != null) {
            builder.setNeutralButton("بازگشت به منوی پیش‌فرض") { _, _ ->
                MainMenuSettings.setActiveMode(activity, null)
                MainMenuStyler.refresh(activity)
                Toast.makeText(activity, "منوی اصلی به حالت پیش‌فرض برگشت", Toast.LENGTH_SHORT).show()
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
                textDirection = View.TEXT_DIRECTION_RTL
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
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                textDirection = View.TEXT_DIRECTION_RTL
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
        section("✨ افکت و جلوه")
        hint(
            if (mode == MainMenuMode.ANIMATED)
                "دو بخش مستقل: «قلم زیر آیتم‌ها» (قلم‌های متحرک طراحی آزاد) و «افکت متن آیتم‌ها» (افکت‌های ساخت زیرنویس و متن روی فیلم). می‌توانی هر دو را با هم فعال کنی."
            else
                "دو بخش مستقل: «قلم زیر آیتم‌ها» (قلم‌های ثابت طراحی آزاد) و «افکت متن آیتم‌ها» (سایه، درخشش و …). می‌توانی هر دو را با هم فعال کنی."
        )
        val penBtn = android.widget.Button(activity).apply { isAllCaps = false; textSize = 12.5f }
        val textFxBtn = android.widget.Button(activity).apply { isAllCaps = false; textSize = 12.5f }
        fun refreshEffectLabel() {
            penBtn.text = "قلم زیر آیتم‌ها: ${MainMenuEffects.titleOf(activity, cfg.effectId)}  ▾"
            textFxBtn.text = "افکت متن آیتم‌ها: ${MainMenuEffects.titleOf(activity, cfg.textEffectId)}  ▾"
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
            "سایهٔ متن (مثل زیرنویس)", 0, 8, cfg.shadowSize,
            { v -> if (v == 0) "بدون سایه" else "$v" }
        ) { v ->
            cfg = cfg.copy(shadowSize = v)
            refreshPreview()
        }
        switch("جعبهٔ پس‌زمینه پشت متن (مثل زیرنویس)", cfg.boxEnabled) { on ->
            cfg = cfg.copy(boxEnabled = on)
            refreshPreview()
        }
        seek("شفافیت جعبه", 10, 100, cfg.boxOpacity, { v -> "$v٪" }) { v ->
            cfg = cfg.copy(boxOpacity = v)
            refreshPreview()
        }

        // ===================== رنگ =====================
        section("🎨 رنگ آیتم‌ها")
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
            d = AlertDialog.Builder(activity).setTitle("انتخاب پالت رنگی").setView(sc)
                .setNegativeButton("بستن", null).showStyled(MenuTarget.MAIN_MENU_SETTINGS)
        }

        rebuildColor = {
            colorChips.removeAllViews()
            for (m in MenuColorMode.values()) {
                val c = chip(
                    when (m) {
                        MenuColorMode.THEME_SYNC -> "همگام با تم"
                        MenuColorMode.SOLID -> "تک‌رنگ"
                        MenuColorMode.RAINBOW -> "رنگین‌کمان"
                        MenuColorMode.PALETTE -> "پالت"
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
                        "رنگ متن و آیکون‌ها از تمِ انتخاب‌شده در دکمهٔ «انتخاب تم» گرفته می‌شود و با عوض شدن تم، خودکار عوض می‌شود.",
                        color = secondary, sizeSp = 11.5f
                    ))
                    val t = ThemeManager.currentTheme(activity)
                    val sw = if (ThemeManager.isDark(activity)) t.darkSwatch else t.lightSwatch
                    colorBody.addView(label("تم فعلی: ${t.title}", sizeSp = 12f))
                    colorBody.addView(stripView(sw, 22))
                }
                MenuColorMode.SOLID -> {
                    colorBody.addView(label("رنگ‌های تنظیمات متن:", sizeSp = 12f))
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
                        text = "رنگ‌های طراحی آزاد و رنگ دلخواه…"; isAllCaps = false; textSize = 12f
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
                    colorBody.addView(label("هر آیتم با طیف رنگین‌کمان (با شروع متفاوت) رنگ می‌شود.", color = secondary, sizeSp = 11.5f))
                    colorBody.addView(stripView(FreeDesignColors.rainbowStops(), 22))
                }
                MenuColorMode.PALETTE -> {
                    val pal = FreeDesignColors.palette(cfg.paletteId)
                    colorBody.addView(label("پالت فعلی: ${pal.title}", sizeSp = 12f))
                    colorBody.addView(stripView(pal.colors, 22))
                    colorBody.addView(android.widget.Button(activity).apply {
                        text = "انتخاب پالت…"; isAllCaps = false; textSize = 12f
                        setOnClickListener { pickPalette() }
                    })
                }
            }
        }
        rebuildColor()

        // ===================== فونت =====================
        section("🔤 فونت منو اصلی")
        hint("از همان پنجرهٔ «افزودن و انتخاب فونت» استفاده می‌شود. فونتی که اینجا انتخاب کنید فقط برای منوی اصلی و بخش‌هایی است که در «محل‌های اعمال» تیک بزنید؛ فونت بقیهٔ برنامه عوض نمی‌شود.")
        val fontBtn = android.widget.Button(activity).apply { isAllCaps = false; textSize = 12.5f }
        fun refreshFontLabel() {
            val f = cfg.fontFile
            fontBtn.text = "فونت: ${if (f.isNullOrBlank()) "پیش‌فرض" else FontManager.displayName(f)}  ▾"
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
            text = "فونت پیش‌فرض منو"; isAllCaps = false; textSize = 12f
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
        section("🔠 اندازهٔ متن منو اصلی")
        seek(
            "اندازهٔ متن", MainMenuSettings.MIN_TEXT_SP.toInt(), MainMenuSettings.MAX_TEXT_SP.toInt(),
            cfg.textSizeSp.toInt(),
            { v -> if (v == MainMenuSettings.DEFAULT_TEXT_SP.toInt()) "$v (پیش‌فرض)" else "$v" }
        ) { v ->
            cfg = cfg.copy(textSizeSp = v.toFloat())
            refreshPreview()
        }

        // ===================== ظاهر آیتم‌ها =====================
        section("🎛 ظاهر آیتم‌ها")
        switch("نمایش آیکون کنار آیتم‌ها", cfg.showIcons) { on ->
            cfg = cfg.copy(showIcons = on)
            refreshPreview()
        }
        switch("متن ضخیم", cfg.bold) { on ->
            cfg = cfg.copy(bold = on)
            refreshPreview()
        }
        seek(
            "فاصلهٔ اضافهٔ بالا و پایین هر آیتم",
            MainMenuSettings.MIN_ITEM_PADDING_DP, MainMenuSettings.MAX_ITEM_PADDING_DP,
            cfg.itemPaddingDp,
            { v -> if (v == 0) "پیش‌فرض" else "$v dp" }
        ) { v ->
            cfg = cfg.copy(itemPaddingDp = v)
            refreshPreview()
        }

        // ===================== فقط منوی متحرک =====================
        if (mode == MainMenuMode.ANIMATED) {
            section("⏱ زمان اجرای منوی متحرک")
            hint("بعد از هر بار باز شدن منو، حرکت به‌اندازهٔ این زمان اجرا می‌شود و بعد می‌ایستد. «همیشه» یعنی تا وقتی منو باز است ادامه دارد (پیش‌فرض).")
            val durChips = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            val durRow2 = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            fun rebuildDuration() {
                durChips.removeAllViews()
                durRow2.removeAllViews()
                MainMenuSettings.DURATION_OPTIONS.forEachIndexed { i, sec ->
                    val caption = if (sec == MainMenuSettings.DURATION_ALWAYS) "همیشه" else "$sec ثانیه"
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
                "سرعت حرکت",
                MainMenuSettings.MIN_SPEED_PERCENT, MainMenuSettings.MAX_SPEED_PERCENT,
                cfg.speedPercent,
                { v -> if (v == 100) "۱۰۰٪ (عادی)" else "$v٪" }
            ) { v ->
                cfg = cfg.copy(speedPercent = v)
                refreshPreview()
            }
            hint("سرعت روی قلم‌های متحرک اثر مستقیم دارد و در افکت‌های متنی، فاصلهٔ بین تکرارها را تنظیم می‌کند.")
        }

        // ===================== تعداد دفعات اعمال =====================
        section("🔁 تعداد دفعات اعمال روی متن و کیبورد")
        hint(
            "با هر بار زدن دکمهٔ «اعمال ظاهر منو روی متن»، افکت‌های حرکتی منو به همین تعداد پشت‌سرهم اجرا می‌شوند. " +
                "عدد را خودت وارد کن (۱ تا ۹۹)؛ «همیشه» یعنی تا وقتی دوباره دکمه را نزده‌ای (توقف) ادامه دارد. " +
                "پیش‌فرض: ۱ بار."
        )
        if (mode == MainMenuMode.FIXED) {
            hint("منو اصلی ثابت حرکتی ندارد؛ پس این عددها فقط در «منو اصلی متحرک» اثر دیده می‌شوند (برای این نوع منو هم ذخیره می‌شوند).")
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
                setHint("همیشه")
                isEnabled = !always
            }
            val chipHolder = LinearLayout(activity)
            fun renderChip() {
                chipHolder.removeAllViews()
                chipHolder.addView(
                    chip("همیشه", always) {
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

        applyTimesRow("تعداد اعمال روی متن (کادرهای تایپ و نمایش)", cfg.textApplyTimes) { v ->
            cfg = cfg.copy(textApplyTimes = v)
        }
        applyTimesRow("تعداد اعمال روی کیبورد اپلیکیشن", cfg.keyboardApplyTimes) { v ->
            cfg = cfg.copy(keyboardApplyTimes = v)
        }

        // ===================== محل‌های اعمال =====================
        section("📍 محل‌های اعمال ظاهر منو")
        hint(
            "پیش‌فرض: این ظاهر فقط روی خود منو اصلی اعمال می‌شود. هر جای دیگری را که تیک بزنی، همین فونت، رنگ، افکت، سایه و … در آن بخش هم دیده می‌شود؛ می‌توانی یکی، چند تا یا همه را انتخاب کنی. با برداشتن تیک، آن بخش به ظاهر اولش برمی‌گردد."
        )
        hint(
            if (mode == MainMenuMode.ANIMATED)
                "در کادرهای تایپ و نتیجه (کادر اصلی، تبدیل به دبیره، متن مستقل) فونت، اندازه، رنگ، سایه، جعبه، قلم زیر سطرها و حرکت ملایم رنگ و قلم اعمال می‌شود؛ افکت‌های حرکتی زیرنویس روی برچسب‌ها و جدول و تغییرات نسخه خودکار اجرا می‌شوند و روی متنی که در کادرها نوشته‌اید با زدن دکمهٔ «اعمال ظاهر منو روی متن» اجرا می‌شوند (نگه‌داشتن دکمه، افکت را دوباره اجرا می‌کند). متن شما بعد از افکت دقیقاً همان‌طور که بود برمی‌گردد."
            else
                "در کادرهای تایپ و نتیجه (کادر اصلی، تبدیل به دبیره، متن مستقل) فونت، اندازه، رنگ، افکت، سایه، جعبه و قلم زیر سطرها اعمال می‌شود. اندازه نسبت به اندازهٔ خود برنامه است و اسلایدر اندازه همچنان کار می‌کند. در کادرهای دارای حروف باستانی فونت خودِ دبیره می‌ماند تا حروف خراب نشوند."
        )
        col.addView(CheckBox(activity).apply {
            text = "منو اصلی  (همیشه)"
            textSize = 13f
            setTextColor(textColor)
            isChecked = true
            isEnabled = false
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            textDirection = View.TEXT_DIRECTION_RTL
        }, LinearLayout.LayoutParams(-1, -2))

        switch("اعمال ظاهر روی کادر اصلی صفحهٔ اول حتی وقتی کیبورد گوشی و کیبورد اپلیکیشن هر دو بسته‌اند", cfg.frameWhenClosed) { on ->
            cfg = cfg.copy(frameWhenClosed = on)
        }
        hint("دکمهٔ «اعمال ظاهر منو روی متن»: در صفحهٔ اصلی آیکون «ظاهر منو» بالای صفحه (کنار پاک کردن، تنظیمات متن و …) است و در «تنظیمات میانبرها» هم می‌توان آن را به میانبرها اضافه کرد؛ در بقیهٔ صفحه‌ها (مثل تبدیل به دبیره) کنار کادر متن است. بعد از نوشتن متن آن را بزنید تا ظاهر منو (حتی فونت روی حروف باستانی) کامل روی متن و کیبورد بنشیند. زدن دوباره، اعمال را متوقف می‌کند و نگه‌داشتن دکمه، افکت را دوباره پخش می‌کند.")

        val targetBoxes = ArrayList<Pair<MenuTarget, CheckBox>>()

        // «اولویت در تداخل» هر بخش؛ با دکمهٔ «اعمال» ذخیره می‌شود
        val policies = HashMap<String, LookPriority>()
        for (t in MenuTarget.values()) policies[t.key] = MenuLookPolicy.stored(activity, t)
        val priorityViews = HashMap<String, TextView>()

        fun priorityText(t: MenuTarget): String =
            "⚖️ اولویت در تداخل: ${(policies[t.key] ?: LookPriority.BOTH).title}  ▾"

        fun choosePriority(titleText: String, current: LookPriority, onPick: (LookPriority) -> Unit) {
            val all = LookPriority.values()
            val names = all.map { it.title + "\n" + it.description }.toTypedArray()
            AlertDialog.Builder(activity)
                .setTitle(titleText)
                .setSingleChoiceItems(names, all.indexOf(current)) { d, which ->
                    onPick(all[which])
                    d.dismiss()
                }
                .setNegativeButton("بستن", null)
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
                text = "همهٔ بخش‌ها"; isAllCaps = false; textSize = 11.5f
                setOnClickListener {
                    for ((_, box) in targetBoxes) box.isChecked = true
                    updateTargets()
                }
            }
            val none = android.widget.Button(activity).apply {
                text = "فقط منو اصلی"; isAllCaps = false; textSize = 11.5f
                setOnClickListener {
                    for ((_, box) in targetBoxes) box.isChecked = false
                    updateTargets()
                }
            }
            addView(all, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = ui.dp(activity, 4) })
            addView(none, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = ui.dp(activity, 4) })
        }
        col.addView(targetBulk, LinearLayout.LayoutParams(-1, -2))

        hint("اگر یک بخش تیک خورده باشد، زیر آن «اولویت در تداخل» دیده می‌شود. اگر همان بخش انیمیشن خودش یا تم متحرک اپلیکیشن را هم دارد، همین‌جا تعیین می‌کنید کدام اجرا شود: ظاهر منو اصلی، تم اپلیکیشن، یا انیمیشن خود بخش. در «صفحه‌ها» لایهٔ زندهٔ تم هم بر همین اساس خاموش می‌شود؛ در «پنجره‌ها» فقط ظاهر منو اعمال یا کنار گذاشته می‌شود.")
        val bulkPriority = android.widget.Button(activity).apply {
            text = "تعیین اولویت برای همهٔ بخش‌های تیک‌خورده"; isAllCaps = false; textSize = 11.5f
            setOnClickListener {
                choosePriority("اولویت همهٔ بخش‌های تیک‌خورده", LookPriority.BOTH) { p ->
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
                    layoutDirection = View.LAYOUT_DIRECTION_RTL
                    textDirection = View.TEXT_DIRECTION_RTL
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
        section("📋 آیتم‌های منو اصلی")
        hint("آیتم‌هایی که تیک ندارند از منوی اصلی پنهان می‌شوند (در میانبرها همچنان قابل استفاده‌اند). «تنظیمات منو اصلی» همیشه نمایش داده می‌شود.")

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
                text = "انتخاب همه"; isAllCaps = false; textSize = 11.5f
                setOnClickListener {
                    for ((_, box) in boxes) box.isChecked = true
                    updateHidden()
                }
            }
            val none = android.widget.Button(activity).apply {
                text = "هیچ‌کدام"; isAllCaps = false; textSize = 11.5f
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
                text = if (info.protectedItem) "${info.title}  (همیشه نمایش داده می‌شود)" else info.title
                textSize = 13f
                setTextColor(textColor)
                isChecked = info.name !in cfg.hiddenItems || info.protectedItem
                isEnabled = !info.protectedItem
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                textDirection = View.TEXT_DIRECTION_RTL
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
            .setPositiveButton("اعمال") { _, _ ->
                MainMenuSettings.save(activity, mode, cfg)
                MainMenuSettings.setActiveMode(activity, mode)
                for (t in MenuTarget.values()) MenuLookPolicy.set(activity, t, policies[t.key] ?: LookPriority.BOTH)
                MainMenuStyler.refresh(activity)
                MenuLookPolicy.refreshOverlays(activity)
                Toast.makeText(activity, "«${mode.title}» اعمال شد", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("بازنشانی") { _, _ ->
                MainMenuSettings.reset(activity, mode)
                MenuLookPolicy.resetAll(activity)
                if (MainMenuSettings.activeMode(activity) == mode) MainMenuStyler.refresh(activity)
                MenuLookPolicy.refreshOverlays(activity)
                Toast.makeText(activity, "تنظیمات «${mode.title}» به حالت اولیه برگشت", Toast.LENGTH_SHORT).show()
                showSettings(activity, mode)
            }
            .setNegativeButton("بستن", null)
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
