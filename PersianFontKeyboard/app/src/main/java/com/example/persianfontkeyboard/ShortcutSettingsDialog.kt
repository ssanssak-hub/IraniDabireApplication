package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.physical.showPersian
import android.graphics.Color
import android.graphics.Typeface
import android.content.ClipData
import android.graphics.drawable.GradientDrawable
import android.view.DragEvent
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat

/**
 * «تنظیمات میانبرها» (از دکمهٔ «تنظیمات متن» باز می‌شود).
 *
 * هر تغییر همان لحظه ذخیره و با [onChanged] روی صفحهٔ اصلی اعمال می‌شود؛ بالای دیالوگ هم پیش‌نمایش
 * زندهٔ نوار میانبرها دیده می‌شود.
 */
object ShortcutSettingsDialog {

    fun show(activity: AppCompatActivity, onChanged: () -> Unit) {
        val density = activity.resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density + 0.5f).toInt()
        fun themed(attr: Int): Int = ThemeManager.themeColor(activity, attr)

        val cText = themed(R.attr.appText)
        val cSub = themed(R.attr.appSecondaryText)
        val cAccent = themed(R.attr.appAccent)
        val cOnAccent = themed(R.attr.appOnAccent)

        var cfg = ShortcutsManager.load(activity)

        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(6), dp(18), dp(10))
        }

        val scroll = ScrollView(activity)

        lateinit var render: () -> Unit

        fun commit(newCfg: ShortcutsManager.Config) {
            cfg = newCfg
            ShortcutsManager.save(activity, newCfg)
            onChanged()
            render()
        }

        fun title(text: String, hint: String? = null): View {
            val box = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(16), 0, dp(4))
            }
            box.addView(TextView(activity).apply {
                this.text = text
                textSize = 13f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(cText)
            })
            if (hint != null) {
                box.addView(TextView(activity).apply {
                    this.text = hint
                    textSize = 10.5f
                    setTextColor(cSub)
                })
            }
            return box
        }

        fun chip(label: String, selected: Boolean, onClick: () -> Unit): TextView =
            TextView(activity).apply {
                text = label
                textSize = 12f
                gravity = Gravity.CENTER
                maxLines = 2
                setTextColor(if (selected) cOnAccent else cText)
                if (selected) tag = MainMenuApply.KEEP_COLOR
                setPadding(dp(8), dp(8), dp(8), dp(8))
                background = GradientDrawable().apply {
                    cornerRadius = dp(16).toFloat()
                    setColor(if (selected) cAccent else Color.TRANSPARENT)
                    setStroke(dp(1), cAccent)
                }
                setOnClickListener { onClick() }
            }

        /** چند گزینهٔ هم‌عرض کنار هم؛ فقط یکی انتخاب‌شده است. */
        fun chipRow(labels: List<String>, selected: Int, onSelect: (Int) -> Unit): View {
            val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            labels.forEachIndexed { i, label ->
                row.addView(
                    chip(label, i == selected) { onSelect(i) },
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        setMargins(dp(2), dp(2), dp(2), dp(2))
                    }
                )
            }
            return row
        }

        fun toggleChip(label: String, on: Boolean, onChange: (Boolean) -> Unit): View =
            chip(if (on) "✓  $label" else label, on) { onChange(!on) }.also {
                it.layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) }
            }

        fun smallButton(label: String, enabled: Boolean, onClick: () -> Unit): TextView =
            TextView(activity).apply {
                text = label
                textSize = 15f
                gravity = Gravity.CENTER
                setTextColor(cText)
                alpha = if (enabled) 1f else 0.25f
                setPadding(dp(11), dp(6), dp(11), dp(6))
                if (enabled) setOnClickListener { onClick() }
            }

        fun showCustomDialog() {
            val input = android.widget.EditText(activity).apply {
                hint = AppLang.t("نویسه یا عبارت (برای جای مکان‌نما از | استفاده کنید)", "Character or phrase (use | for the cursor position)")
                textSize = 14f
                setTextColor(cText)
                setHintTextColor(cSub)
                textDirection = AppLang.textDirection
                setPadding(dp(8), dp(10), dp(8), dp(10))
            }
            val box = LinearLayout(activity).apply {
                setPadding(dp(20), dp(8), dp(20), 0)
                addView(input, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            }
            AlertDialog.Builder(activity)
                .setTitle(AppLang.t("ساخت میانبر سفارشی", "Create a custom shortcut"))
                .setMessage(AppLang.t("متنی که بنویسید با زدن این میانبر در جای مکان‌نما درج می‌شود.\n\n", "The text you write is inserted at the cursor when you tap this shortcut.\n\n") +
                    AppLang.t("برای تعیین جای مکان‌نما پس از درج، نشانهٔ | بگذارید؛ مثلاً «‹|›» مکان‌نما را بین دو نشانه می‌گذارد، ", "To set where the cursor goes after insertion, put a | mark; for example “‹|›” puts the cursor between the two marks, ") +
                    AppLang.t("و اگر متنی انتخاب شده باشد، همان بین آن دو قرار می‌گیرد. برای خودِ نویسهٔ | دو بار بنویسید (||).", "and if some text is selected, it goes between them. For the | character itself, type it twice (||)."))
                .setView(box)
                .setPositiveButton(AppLang.t("ساخت و افزودن", "Create and add")) { _, _ ->
                    val text = input.text.toString()
                    if (text.isEmpty()) {
                        Toast.makeText(activity, AppLang.t("متنی وارد نشد", "No text was entered"), Toast.LENGTH_SHORT).show()
                    } else {
                        val key = ShortcutsManager.addCustom(activity, text)
                        commit(cfg.copy(keys = cfg.keys + key))
                    }
                }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                .showPersian()
        }

        fun showAddPicker() {
            val have = cfg.keys.toSet()
            val builtins = ShortcutsManager.builtinShortcuts().filter { it.key !in have }
            val menus = ShortcutsManager.menuShortcuts(activity, forPicker = true).filter { it.key !in have }
            val views = ShortcutsManager.viewShortcuts(activity).filter { it.key !in have }
            val customs = ShortcutsManager.customShortcuts(activity).filter { it.key !in have }
            if (builtins.isEmpty() && menus.isEmpty() && views.isEmpty() && customs.isEmpty()) {
                Toast.makeText(activity, AppLang.t("همهٔ میانبرها قبلاً اضافه شده‌اند", "All shortcuts are already added"), Toast.LENGTH_SHORT).show()
                return
            }

            val chosen = LinkedHashSet<String>()
            val list = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(10), dp(4), dp(10), dp(4))
            }

            fun header(text: String): View = TextView(activity).apply {
                this.text = text
                textSize = 12f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(cAccent)
                setPadding(dp(4), dp(12), dp(4), dp(4))
            }

            fun row(s: ShortcutsManager.Shortcut): View {
                val box = CheckBox(activity).apply {
                    isClickable = false
                    isFocusable = false
                    isChecked = s.key in chosen
                }
                return LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(2), dp(3), dp(2), dp(3))
                    addView(box)
                    addView(
                        ShortcutKeyView(activity, s, ShortcutsManager.STYLE_ICON),
                        LinearLayout.LayoutParams(dp(38), dp(38))
                    )
                    addView(
                        TextView(activity).apply {
                            text = s.label
                            textSize = 13.5f
                            setTextColor(cText)
                            setPadding(dp(10), 0, dp(6), 0)
                        },
                        LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    )
                    isClickable = true
                    setOnClickListener {
                        box.isChecked = !box.isChecked
                        if (box.isChecked) chosen += s.key else chosen -= s.key
                    }
                }
            }

            val insertPrefix = ShortcutsManager.ACT_PREFIX + ShortcutsManager.INS_PREFIX
            val mainBuiltins = builtins.filter { it.key in ShortcutsManager.MAIN_ONLY_KEYS }
            val editBuiltins = builtins.filter {
                !it.key.startsWith(insertPrefix) && it.key !in ShortcutsManager.MAIN_ONLY_KEYS
            }
            val charBuiltins = builtins.filter { it.key.startsWith(insertPrefix) }

            // گروه‌بندی نویسه‌ها؛ هر نویسهٔ جدیدی که در گروه‌ها نباشد خودکار به «علامت‌های دیگر» می‌رود
            val arrowIds = setOf("mod_left", "mod_right", "mod_up", "mod_down", "arrow_left", "arrow_up", "arrow_right", "arrow_down")
            val quoteIds = setOf("apostrophe", "guil_left", "guil_right", "single_guil_left", "single_guil_right", "prime", "prime_rev")
            val mathIds = setOf("plus", "hyphen", "equals", "times")
            val bracketIds = setOf("parens", "braces", "brackets")
            fun charGroup(sc: ShortcutsManager.Shortcut): Int {
                val id = sc.key.removePrefix(insertPrefix)
                return when (id) {
                    in arrowIds -> 0
                    in quoteIds -> 1
                    in mathIds -> 2
                    in bracketIds -> 3
                    else -> 4
                }
            }
            val charGroupNames = listOf(AppLang.t("فلش‌ها و پیکان‌ها", "Arrows"), AppLang.t("گیومه و نقل‌قول", "Quotation marks"), AppLang.t("ریاضی و برابری", "Math and equality"), AppLang.t("پرانتز و کروشه", "Parentheses and brackets"), AppLang.t("علامت‌های دیگر", "Other symbols"))
            val sortedChars = charBuiltins.sortedBy { charGroup(it) }

            val order = (editBuiltins + mainBuiltins + sortedChars + customs + menus + views).map { it.key }

            fun matches(sc: ShortcutsManager.Shortcut, q: String): Boolean =
                q.isEmpty() || sc.label.contains(q, true) || sc.caption.contains(q, true) ||
                    (sc.glyph?.contains(q) == true)

            fun rebuild(query: String) {
                val q = query.trim()
                list.removeAllViews()
                var shown = 0
                fun section(title: String, items: List<ShortcutsManager.Shortcut>) {
                    val f = items.filter { matches(it, q) }
                    if (f.isEmpty()) return
                    list.addView(header(title))
                    f.forEach { list.addView(row(it)) }
                    shown += f.size
                }
                section(AppLang.t("ویرایش و کیبورد", "Editing and keyboard"), editBuiltins)
                section(AppLang.t("دکمه‌ها و گزینه‌های صفحهٔ اصلی (فقط در صفحهٔ اصلی کار می‌کنند)", "Main-screen buttons and options (they only work on the main screen)"), mainBuiltins)
                for (g in charGroupNames.indices) {
                    section(AppLang.t("نویسه‌ها: ${charGroupNames[g]} (درج در متن)", "Characters: ${charGroupNames[g]} (insert into text)"), sortedChars.filter { charGroup(it) == g })
                }
                section(AppLang.t("میانبرهای سفارشی ساخته‌شده", "Custom shortcuts you made"), customs)
                section(AppLang.t("آیتم‌های منوی اصلی (خودکار با منو هماهنگ می‌شوند)", "Main menu items (automatically in sync with the menu)"), menus)
                section(AppLang.t("دکمه‌های دیگر صفحهٔ اصلی (خودکار با صفحه هماهنگ می‌شوند)", "Other main-screen buttons (automatically in sync with the screen)"), views)
                if (shown == 0) {
                    list.addView(TextView(activity).apply {
                        text = AppLang.t("موردی پیدا نشد.", "Nothing found.")
                        textSize = 12f
                        setTextColor(cSub)
                        setPadding(dp(4), dp(16), dp(4), dp(4))
                    })
                }
            }
            rebuild("")

            val search = android.widget.EditText(activity).apply {
                hint = AppLang.t("جستجو در میانبرها (نام یا نویسه)", "Search shortcuts (name or character)")
                textSize = 13f
                setSingleLine(true)
                setTextColor(cText)
                setHintTextColor(cSub)
                textDirection = AppLang.textDirection
                addTextChangedListener(object : android.text.TextWatcher {
                    override fun beforeTextChanged(t: CharSequence?, st: Int, c: Int, a: Int) {}
                    override fun onTextChanged(t: CharSequence?, st: Int, b: Int, c: Int) {}
                    override fun afterTextChanged(e: android.text.Editable?) = rebuild(e?.toString().orEmpty())
                })
            }
            val container = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(4), dp(14), 0)
                addView(search, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
                addView(ScrollView(activity).apply { addView(list) },
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        (activity.resources.displayMetrics.heightPixels * 0.5f).toInt()))
            }
            AlertDialog.Builder(activity)
                .setTitle(AppLang.t("افزودن میانبر", "Add a shortcut"))
                .setView(container)
                .setPositiveButton(AppLang.t("افزودن", "Add")) { _, _ ->
                    val added = order.filter { it in chosen }
                    if (added.isNotEmpty()) commit(cfg.copy(keys = cfg.keys + added))
                }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                .showPersian()
        }

        render = {
            content.removeAllViews()

            val all = ShortcutsManager.allKnown(activity)
            // موردی که دیگر در منو نیست یا نامعتبر است، خودکار کنار گذاشته می‌شود
            val current = cfg.keys.mapNotNull { all[it] }

            // ----- فعال / غیرفعال -----
            content.addView(SwitchCompat(activity).apply {
                text = AppLang.t("استفاده از میانبرها", "Use shortcuts")
                textSize = 14f
                setTextColor(cText)
                isChecked = cfg.enabled
                setPadding(0, dp(4), 0, dp(4))
                setOnCheckedChangeListener { _, on -> commit(cfg.copy(enabled = on)) }
            })
            content.addView(TextView(activity).apply {
                text = if (cfg.enabled) AppLang.t("فعال است.", "Enabled.") else AppLang.t("غیرفعال است؛ تا روشن نکنید هیچ آیکونی نشان داده نمی‌شود.", "Disabled; no icon is shown until you turn it on.")
                textSize = 10.5f
                setTextColor(cSub)
            })

            // ----- پیش‌نمایش -----
            content.addView(title(AppLang.t("پیش‌نمایش", "Preview")))
            if (current.isEmpty()) {
                content.addView(TextView(activity).apply {
                    text = AppLang.t("هنوز میانبری انتخاب نشده است. با «افزودن میانبر» شروع کنید.", "No shortcut has been chosen yet. Start with “Add a shortcut”.")
                    textSize = 11.5f
                    setTextColor(cSub)
                })
            } else {
                content.addView(
                    ShortcutBar(activity).apply {
                        bind(current, cfg, 2) { s ->
                            Toast.makeText(activity, s.label, Toast.LENGTH_SHORT).show()
                        }
                    },
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                )
            }

            // ----- محل نمایش -----
            content.addView(
                title(
                    AppLang.t("محل نمایش", "Where to show"),
                    AppLang.t("هر دو مورد را می‌توانید همزمان روشن کنید. در صفحه‌های فرهنگ واژگان هم، هر جا کیبورد اپلیکیشن باز باشد، میانبرهای ویرایش بالای کیبورد دیده می‌شوند.", "You can turn both on at the same time. In the dictionary pages too, wherever the app keyboard is open, the editing shortcuts appear above the keyboard.")
                )
            )
            content.addView(
                toggleChip(AppLang.t("صفحهٔ اصلی؛ زیر دکمه‌های بالا (پاک کردن، ظاهر منو، تنظیمات متن، PDF، عکس)", "Main screen; under the top buttons (Clear, Menu look, Text settings, PDF, Image)"), cfg.showTop) {
                    commit(cfg.copy(showTop = it))
                }
            )
            content.addView(
                toggleChip(AppLang.t("آیکون «ظاهر منو» (اعمال ظاهر منو روی متن) بین دکمه‌های بالای صفحه", "The “Menu look” icon (applying the menu look to text) among the top buttons of the page"), cfg.showApplyLookTop) {
                    commit(cfg.copy(showApplyLookTop = it))
                }
            )
            content.addView(
                toggleChip(AppLang.t("بالای دکمه‌های کیبورد؛ زیر نام خط", "Above the keyboard buttons; under the script name"), cfg.showKeyboard) {
                    commit(cfg.copy(showKeyboard = it))
                }
            )

            // ----- چیدمان -----
            content.addView(
                title(
                    AppLang.t("چیدمان وقتی آیکون‌ها زیاد شدند", "Layout when there are many icons"),
                    AppLang.t("در هر دو حالت، کادر و ترتیب آیکون‌ها به‌هم نمی‌ریزد.", "In both modes, the box and the order of icons stay tidy.")
                )
            )
            content.addView(
                chipRow(
                    listOf(AppLang.t("یک ردیف (کشیدن افقی)", "One row (swipe horizontally)"), AppLang.t("شبکهٔ مرتب (حداکثر ۲ ردیف + ⋯)", "Tidy grid (at most 2 rows + ⋯)")),
                    cfg.layoutMode
                ) { commit(cfg.copy(layoutMode = it)) }
            )

            // ----- اندازه -----
            content.addView(title(AppLang.t("اندازهٔ آیکون‌ها", "Icon size")))
            content.addView(
                chipRow(listOf(AppLang.t("کوچک", "Small"), AppLang.t("متوسط", "Medium"), AppLang.t("بزرگ", "Large")), cfg.sizeLevel) {
                    commit(cfg.copy(sizeLevel = it))
                }
            )

            // ----- سبک نمایش میانبرها -----
            content.addView(
                title(
                    AppLang.t("سبک نمایش میانبرها", "Shortcut display style"),
                    AppLang.t("برای میانبرها و دکمه‌های بالای صفحه (پاک کردن، ظاهر منو، تنظیمات متن، ذخیره PDF، ذخیره عکس). ", "For shortcuts and the top buttons of the page (Clear, Menu look, Text settings, Save PDF, Save image). ") +
                        AppLang.t("«هر دو» آیکون و نام را کنار هم نشان می‌دهد. برای عوض‌کردن سریع بین آیکون و متن، ", "“Both” shows the icon and name together. To quickly switch between icon and text, ") +
                        AppLang.t("۵ ثانیه انگشت را روی هر دکمه یا میانبر نگه دارید.", "hold your finger on any button or shortcut for 5 seconds.")
                )
            )
            content.addView(
                chipRow(
                    listOf(AppLang.t("آیکون", "Icon"), AppLang.t("متن", "Text"), AppLang.t("هر دو", "Both")),
                    cfg.displayStyle
                ) { index -> commit(cfg.copy(displayStyle = index)) }
            )

            // ----- میانبرهای من -----
            content.addView(
                title(
                    AppLang.t("میانبرهای من (${current.size})", "My shortcuts (${current.size})"),
                    AppLang.t("ترتیب نمایش از چپ به راست است. برای جابه‌جایی، ≡ را بگیرید و بکشید (یا از ▲ و ▼ استفاده کنید)؛ با ✕ حذف کنید.", "Display order is left to right. To reorder, hold and drag ≡ (or use ▲ and ▼); remove with ✕.")
                )
            )
            current.forEachIndexed { index, s ->
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(2), 0, dp(2))
                }
                // دستگیرهٔ کشیدن: با گرفتن ≡ و کشیدن، ردیف به جای دیگر برده می‌شود
                row.addView(TextView(activity).apply {
                    text = "≡"
                    textSize = 20f
                    gravity = Gravity.CENTER
                    setTextColor(cSub)
                    setPadding(dp(8), dp(4), dp(8), dp(4))
                    setOnTouchListener { _, e ->
                        if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                            val clip = ClipData.newPlainText("shortcut", index.toString())
                            row.startDragAndDrop(clip, View.DragShadowBuilder(row), index, 0)
                            true
                        } else false
                    }
                })
                row.setOnDragListener { v, ev ->
                    when (ev.action) {
                        DragEvent.ACTION_DRAG_STARTED -> true
                        DragEvent.ACTION_DRAG_ENTERED -> { v.alpha = 0.45f; true }
                        DragEvent.ACTION_DRAG_EXITED, DragEvent.ACTION_DRAG_ENDED -> { v.alpha = 1f; true }
                        DragEvent.ACTION_DRAG_LOCATION -> {
                            // نزدیک لبهٔ بالا/پایین پنجره، فهرست خودش اسکرول می‌شود
                            val y = v.top + ev.y - scroll.scrollY
                            if (y < dp(70)) scroll.scrollBy(0, -dp(14))
                            else if (y > scroll.height - dp(70)) scroll.scrollBy(0, dp(14))
                            true
                        }
                        DragEvent.ACTION_DROP -> {
                            v.alpha = 1f
                            val from = (ev.localState as? Int) ?: -1
                            if (from in current.indices && from != index) {
                                val keys = current.map { it.key }.toMutableList()
                                val moved = keys.removeAt(from)
                                keys.add(index, moved)
                                commit(cfg.copy(keys = keys))
                            }
                            true
                        }
                        else -> true
                    }
                }
                row.addView(ShortcutKeyView(activity, s, ShortcutsManager.STYLE_ICON), LinearLayout.LayoutParams(dp(38), dp(38)))
                row.addView(
                    TextView(activity).apply {
                        text = if (s.isMenu) AppLang.t("${s.label}  (منو)", "${s.label}  (menu)") else s.label
                        textSize = 13f
                        setTextColor(cText)
                        setPadding(dp(10), 0, dp(4), 0)
                    },
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                )
                fun move(delta: Int) {
                    val keys = current.map { it.key }.toMutableList()
                    val target = index + delta
                    if (target !in keys.indices) return
                    val moved = keys.removeAt(index)
                    keys.add(target, moved)
                    commit(cfg.copy(keys = keys))
                }
                row.addView(smallButton("▲", index > 0) { move(-1) })
                row.addView(smallButton("▼", index < current.size - 1) { move(1) })
                row.addView(smallButton("✕", true) {
                    // میانبر سفارشی با حذف از فهرست، برای همیشه پاک می‌شود
                    fun remove() {
                        ShortcutsManager.removeCustom(activity, s.key)
                        commit(cfg.copy(keys = cfg.keys.filter { it != s.key }))
                    }
                    if (ShortcutsManager.customShortcuts(activity).none { it.key == s.key }) remove()
                    else AlertDialog.Builder(activity)
                        .setMessage(AppLang.t("میانبر سفارشی «${s.label}» برای همیشه پاک شود؟", "Permanently delete the custom shortcut “${s.label}”?"))
                        .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ -> remove() }
                        .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                        .showPersian()
                })
                content.addView(row)
            }

            content.addView(
                chip(AppLang.t("＋  افزودن میانبر (ویرایش یا آیتم‌های منوی اصلی)", "＋  Add a shortcut (editing or main menu items)"), true) { showAddPicker() }.also {
                    it.layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { setMargins(dp(2), dp(10), dp(2), dp(2)) }
                }
            )
            content.addView(
                chip(AppLang.t("＋  ساخت میانبر سفارشی (نویسه یا عبارت)", "＋  Create a custom shortcut (character or phrase)"), false) { showCustomDialog() }.also {
                    it.layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { setMargins(dp(2), dp(4), dp(2), dp(2)) }
                }
            )
            content.addView(
                chip(AppLang.t("بازگشت به میانبرهای پیش‌فرض", "Back to default shortcuts"), false) {
                    AlertDialog.Builder(activity)
                        .setTitle(AppLang.t("بازگشت به پیش‌فرض", "Back to default"))
                        .setMessage(AppLang.t("فهرست میانبرها به حالت اولیه برگردد؟", "Reset the shortcut list to its initial state?"))
                        .setPositiveButton(AppLang.t("بله", "Yes")) { _, _ ->
                            commit(cfg.copy(keys = ShortcutsManager.DEFAULT_KEYS))
                        }
                        .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                        .showPersian()
                }.also {
                    it.layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { setMargins(dp(2), dp(4), dp(2), dp(2)) }
                }
            )
        }

        render()

        val dialog = AlertDialog.Builder(activity)
            .setTitle(AppLang.t("تنظیمات میانبرها", "Shortcut settings"))
            .setView(scroll.apply { addView(content) })
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .create()
        // اگر کاربر در «تنظیمات منو اصلی» این بخش را تیک زده باشد، ظاهر منو روی همین پنجره هم می‌نشیند
        MainMenuApply.show(dialog, MenuTarget.SHORTCUT_SETTINGS)
    }
}
