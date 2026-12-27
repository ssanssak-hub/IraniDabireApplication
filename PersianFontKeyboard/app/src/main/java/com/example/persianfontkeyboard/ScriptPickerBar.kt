package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog

/**
 * دو آیکون دو طرف نام خط در کیبورد اپلیکیشن:
 * 🔍 جستجوی خط با نام، و 🖋 فهرست افقی خط‌ها. برچسبِ موجود سر جای خودش می‌ماند و فقط دورش پوشانده می‌شود.
 */
object ScriptPickerBar {

    private const val PREFS = "script_picker"
    private const val KEY_FAV = "favorites"
    private const val KEY_RECENT = "recent"

    fun attach(label: TextView, keyboard: CustomKeyboardView) {
        val parent = label.parent as? ViewGroup ?: return
        if (parent is Row) return
        val ctx = label.context
        val index = parent.indexOfChild(label)
        val params = label.layoutParams
        parent.removeViewAt(index)

        val strip = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        val scroll = HorizontalScrollView(ctx).apply {
            visibility = View.GONE
            isHorizontalScrollBarEnabled = true
            addView(strip)
        }
        val row = Row(ctx, label).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val calligraphy = icon(ctx, "🖋", AppLang.t("فهرست خط‌ها", "Script list")) {
            if (scroll.visibility == View.VISIBLE) scroll.visibility = View.GONE
            else showStrip(scroll, strip, keyboard)
        }
        val search = icon(ctx, "🔍", AppLang.t("جستجوی خط", "Search scripts")) {
            scroll.visibility = View.GONE
            showSearch(ctx, keyboard)
        }
        row.addView(calligraphy)
        row.addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(search)

        val box = Box(ctx, label).apply {
            orientation = LinearLayout.VERTICAL
            background = label.background?.constantState?.newDrawable()
            addView(scroll, LinearLayout.LayoutParams(-1, -2))
            addView(row, LinearLayout.LayoutParams(-1, -2))
        }
        if (params != null) parent.addView(box, index, params) else parent.addView(box, index)
    }

    /** اگر برچسب پنهان شود (حالت تمرکز، پنل ایموجی)، آیکون‌ها هم جا نمی‌گیرند. */
    private class Row(ctx: Context, private val label: View) : LinearLayout(ctx) {
        override fun onMeasure(w: Int, h: Int) {
            if (label.visibility == View.GONE) setMeasuredDimension(0, 0) else super.onMeasure(w, h)
        }
    }

    private class Box(ctx: Context, private val label: View) : LinearLayout(ctx) {
        override fun onMeasure(w: Int, h: Int) {
            if (label.visibility == View.GONE) setMeasuredDimension(0, 0) else super.onMeasure(w, h)
        }
    }

    private fun dp(ctx: Context, v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    private fun icon(ctx: Context, symbol: String, desc: String, onClick: () -> Unit) = TextView(ctx).apply {
        text = symbol
        textSize = 18f
        gravity = Gravity.CENTER
        minWidth = dp(ctx, 48)
        minHeight = dp(ctx, 40)
        contentDescription = desc
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
    }

    private fun display(name: String) = if (AppLang.isEnglish) ScriptNames.block(name) else name

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun saved(ctx: Context, key: String): List<String> =
        prefs(ctx).getString(key, "").orEmpty().split('\n').filter { it.isNotEmpty() }

    private fun save(ctx: Context, key: String, list: List<String>) =
        prefs(ctx).edit().putString(key, list.joinToString("\n")).apply()

    /** محبوب‌ها، بعد اخیرها، بعد بقیه به ترتیب کیبورد. */
    private fun ordered(ctx: Context, scripts: List<ScriptBlock>): List<ScriptBlock> {
        val first = (saved(ctx, KEY_FAV) + saved(ctx, KEY_RECENT)).distinct()
        return first.mapNotNull { n -> scripts.firstOrNull { it.name == n } } + scripts.filter { it.name !in first }
    }

    private fun choose(ctx: Context, keyboard: CustomKeyboardView, name: String) {
        if (!keyboard.selectScriptByName(name)) return
        save(ctx, KEY_RECENT, (listOf(name) + saved(ctx, KEY_RECENT).filter { it != name }).take(5))
    }

    private fun showStrip(scroll: HorizontalScrollView, strip: LinearLayout, keyboard: CustomKeyboardView) {
        val ctx = scroll.context
        val scripts = keyboard.scriptList()
        if (scripts.isEmpty()) return
        strip.removeAllViews()
        val current = keyboard.currentScript()?.name
        val favorites = saved(ctx, KEY_FAV)
        for (s in ordered(ctx, scripts)) {
            val active = s.name == current
            val sample = s.codePoints.firstOrNull { Character.isLetter(it) } ?: s.codePoints.firstOrNull()
            val glyph = TextView(ctx).apply {
                text = sample?.let { String(Character.toChars(it)) }.orEmpty()
                typeface = keyboard.currentTypeface()
                textSize = 20f
                gravity = Gravity.CENTER
            }
            val name = TextView(ctx).apply {
                text = (if (s.name in favorites) "★ " else "") + display(s.name)
                textSize = 11f
                typeface = Typeface.DEFAULT
                gravity = Gravity.CENTER
            }
            val color = ThemeManager.themeColor(ctx, if (active) R.attr.appOnAccent else R.attr.appText)
            glyph.setTextColor(color)
            name.setTextColor(color)
            val chip = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(ctx, 12), dp(ctx, 4), dp(ctx, 12), dp(ctx, 4))
                background = GradientDrawable().apply {
                    cornerRadius = dp(ctx, 12).toFloat()
                    setColor(ThemeManager.themeColor(ctx, if (active) R.attr.appAccent else R.attr.appSurface))
                    setStroke(dp(ctx, 1), ThemeManager.themeColor(ctx, R.attr.appSecondaryText))
                }
                addView(glyph)
                addView(name)
                setOnClickListener {
                    scroll.visibility = View.GONE
                    choose(ctx, keyboard, s.name)
                }
            }
            strip.addView(chip, LinearLayout.LayoutParams(-2, -2).apply { setMargins(dp(ctx, 3), dp(ctx, 4), dp(ctx, 3), dp(ctx, 4)) })
        }
        scroll.visibility = View.VISIBLE
    }

    private fun showSearch(ctx: Context, keyboard: CustomKeyboardView) {
        val scripts = keyboard.scriptList()
        if (scripts.isEmpty()) return
        var shown = ordered(ctx, scripts)
        val adapter = ArrayAdapter<String>(ctx, android.R.layout.simple_list_item_1, ArrayList())
        val empty = TextView(ctx).apply {
            text = AppLang.t("خطی با این نام پیدا نشد.", "No script with this name.")
            gravity = Gravity.CENTER
            setPadding(0, dp(ctx, 12), 0, dp(ctx, 12))
        }
        val query = EditText(ctx).apply {
            hint = AppLang.t("نام خط (مثلاً پهلوی)", "Script name (e.g. Pahlavi)")
            isSingleLine = true
        }
        fun refresh() {
            val q = query.text.toString()
            shown = ordered(ctx, scripts).filter { SearchNorm.matches("${it.name} ${ScriptNames.block(it.name)} ${it.note}", q) }
            val fav = saved(ctx, KEY_FAV)
            adapter.clear()
            adapter.addAll(shown.map { (if (it.name in fav) "★ " else "") + display(it.name) })
            empty.visibility = if (shown.isEmpty()) View.VISIBLE else View.GONE
        }
        val list = ListView(ctx).apply { this.adapter = adapter }
        val hint = TextView(ctx).apply {
            text = AppLang.t("برای افزودن به محبوب‌ها، روی خط نگه دارید.", "Long-press a script to add it to favorites.")
            textSize = 11f
        }
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(ctx, 16), dp(ctx, 8), dp(ctx, 16), 0)
            addView(query)
            addView(hint)
            addView(empty)
            addView(list, LinearLayout.LayoutParams(-1, (ctx.resources.displayMetrics.heightPixels * 0.35f).toInt()))
        }
        val dialog = AlertDialog.Builder(ctx)
            .setTitle(AppLang.t("جستجوی خط", "Search scripts"))
            .setView(root)
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .create()
        list.setOnItemClickListener { _, _, i, _ ->
            shown.getOrNull(i)?.let { choose(ctx, keyboard, it.name) }
            dialog.dismiss()
        }
        list.setOnItemLongClickListener { _, _, i, _ ->
            val name = shown.getOrNull(i)?.name ?: return@setOnItemLongClickListener true
            val fav = saved(ctx, KEY_FAV)
            save(ctx, KEY_FAV, if (name in fav) fav - name else fav + name)
            refresh()
            true
        }
        query.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) = refresh()
        })
        refresh()
        dialog.showStyled()
    }
}
