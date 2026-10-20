package com.example.persianfontkeyboard

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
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

        fun showAddPicker() {
            val have = cfg.keys.toSet()
            val builtins = ShortcutsManager.builtinShortcuts().filter { it.key !in have }
            val menus = ShortcutsManager.menuShortcuts(activity, forPicker = true).filter { it.key !in have }
            if (builtins.isEmpty() && menus.isEmpty()) {
                Toast.makeText(activity, "همهٔ میانبرها قبلاً اضافه شده‌اند", Toast.LENGTH_SHORT).show()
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
            val editBuiltins = builtins.filter { !it.key.startsWith(insertPrefix) }
            val charBuiltins = builtins.filter { it.key.startsWith(insertPrefix) }
            if (editBuiltins.isNotEmpty()) {
                list.addView(header("ویرایش و کیبورد"))
                editBuiltins.forEach { list.addView(row(it)) }
            }
            if (charBuiltins.isNotEmpty()) {
                list.addView(header("نویسه‌ها و علامت‌ها (درج در متن)"))
                charBuiltins.forEach { list.addView(row(it)) }
            }
            if (menus.isNotEmpty()) {
                list.addView(header("آیتم‌های منوی اصلی (خودکار با منو هماهنگ می‌شوند)"))
                menus.forEach { list.addView(row(it)) }
            }

            val order = (editBuiltins + charBuiltins + menus).map { it.key }
            AlertDialog.Builder(activity)
                .setTitle("افزودن میانبر")
                .setView(ScrollView(activity).apply { addView(list) })
                .setPositiveButton("افزودن") { _, _ ->
                    val added = order.filter { it in chosen }
                    if (added.isNotEmpty()) commit(cfg.copy(keys = cfg.keys + added))
                }
                .setNegativeButton("انصراف", null)
                .show()
        }

        render = {
            content.removeAllViews()

            val all = ShortcutsManager.allKnown(activity)
            // موردی که دیگر در منو نیست یا نامعتبر است، خودکار کنار گذاشته می‌شود
            val current = cfg.keys.mapNotNull { all[it] }

            // ----- فعال / غیرفعال -----
            content.addView(SwitchCompat(activity).apply {
                text = "استفاده از میانبرها"
                textSize = 14f
                setTextColor(cText)
                isChecked = cfg.enabled
                setPadding(0, dp(4), 0, dp(4))
                setOnCheckedChangeListener { _, on -> commit(cfg.copy(enabled = on)) }
            })
            content.addView(TextView(activity).apply {
                text = if (cfg.enabled) "فعال است." else "غیرفعال است؛ تا روشن نکنید هیچ آیکونی نشان داده نمی‌شود."
                textSize = 10.5f
                setTextColor(cSub)
            })

            // ----- پیش‌نمایش -----
            content.addView(title("پیش‌نمایش"))
            if (current.isEmpty()) {
                content.addView(TextView(activity).apply {
                    text = "هنوز میانبری انتخاب نشده است. با «افزودن میانبر» شروع کنید."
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
                    "محل نمایش",
                    "هر دو مورد را می‌توانید همزمان روشن کنید. در صفحه‌های فرهنگ واژگان هم، هر جا کیبورد اپلیکیشن باز باشد، میانبرهای ویرایش بالای کیبورد دیده می‌شوند."
                )
            )
            content.addView(
                toggleChip("صفحهٔ اصلی؛ زیر دکمه‌های بالا (پاک کردن، ظاهر منو، تنظیمات متن، PDF، عکس)", cfg.showTop) {
                    commit(cfg.copy(showTop = it))
                }
            )
            content.addView(
                toggleChip("آیکون «ظاهر منو» (اعمال ظاهر منو روی متن) بین دکمه‌های بالای صفحه", cfg.showApplyLookTop) {
                    commit(cfg.copy(showApplyLookTop = it))
                }
            )
            content.addView(
                toggleChip("بالای دکمه‌های کیبورد؛ زیر نام خط", cfg.showKeyboard) {
                    commit(cfg.copy(showKeyboard = it))
                }
            )

            // ----- چیدمان -----
            content.addView(
                title(
                    "چیدمان وقتی آیکون‌ها زیاد شدند",
                    "در هر دو حالت، کادر و ترتیب آیکون‌ها به‌هم نمی‌ریزد."
                )
            )
            content.addView(
                chipRow(
                    listOf("یک ردیف (کشیدن افقی)", "شبکهٔ مرتب (حداکثر ۲ ردیف + ⋯)"),
                    cfg.layoutMode
                ) { commit(cfg.copy(layoutMode = it)) }
            )

            // ----- اندازه -----
            content.addView(title("اندازهٔ آیکون‌ها"))
            content.addView(
                chipRow(listOf("کوچک", "متوسط", "بزرگ"), cfg.sizeLevel) {
                    commit(cfg.copy(sizeLevel = it))
                }
            )

            // ----- سبک نمایش میانبرها -----
            content.addView(
                title(
                    "سبک نمایش میانبرها",
                    "برای میانبرها و دکمه‌های بالای صفحه (پاک کردن، ظاهر منو، تنظیمات متن، ذخیره PDF، ذخیره عکس). " +
                        "«هر دو» آیکون و نام را کنار هم نشان می‌دهد. برای عوض‌کردن سریع بین آیکون و متن، " +
                        "۵ ثانیه انگشت را روی هر دکمه یا میانبر نگه دارید."
                )
            )
            content.addView(
                chipRow(
                    listOf("آیکون", "متن", "هر دو"),
                    cfg.displayStyle
                ) { index -> commit(cfg.copy(displayStyle = index)) }
            )

            // ----- میانبرهای من -----
            content.addView(
                title(
                    "میانبرهای من (${current.size})",
                    "ترتیب نمایش از چپ به راست است. با ▲ و ▼ جابه‌جا و با ✕ حذف کنید."
                )
            )
            current.forEachIndexed { index, s ->
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(2), 0, dp(2))
                }
                row.addView(ShortcutKeyView(activity, s, ShortcutsManager.STYLE_ICON), LinearLayout.LayoutParams(dp(38), dp(38)))
                row.addView(
                    TextView(activity).apply {
                        text = if (s.isMenu) "${s.label}  (منو)" else s.label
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
                    commit(cfg.copy(keys = current.map { it.key }.filter { it != s.key }))
                })
                content.addView(row)
            }

            content.addView(
                chip("＋  افزودن میانبر (ویرایش یا آیتم‌های منوی اصلی)", true) { showAddPicker() }.also {
                    it.layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { setMargins(dp(2), dp(10), dp(2), dp(2)) }
                }
            )
            content.addView(
                chip("بازگشت به میانبرهای پیش‌فرض", false) {
                    AlertDialog.Builder(activity)
                        .setTitle("بازگشت به پیش‌فرض")
                        .setMessage("فهرست میانبرها به حالت اولیه برگردد؟")
                        .setPositiveButton("بله") { _, _ ->
                            commit(cfg.copy(keys = ShortcutsManager.DEFAULT_KEYS))
                        }
                        .setNegativeButton("انصراف", null)
                        .show()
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
            .setTitle("تنظیمات میانبرها")
            .setView(ScrollView(activity).apply { addView(content) })
            .setPositiveButton("بستن", null)
            .create()
        // اگر کاربر در «تنظیمات منو اصلی» این بخش را تیک زده باشد، ظاهر منو روی همین پنجره هم می‌نشیند
        MainMenuApply.show(dialog, MenuTarget.SHORTCUT_SETTINGS)
    }
}
