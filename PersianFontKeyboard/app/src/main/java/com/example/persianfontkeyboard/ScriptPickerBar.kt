package com.example.persianfontkeyboard

import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView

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
        val query = EditText(ctx).apply {
            hint = AppLang.t("نام خط (مثلاً پهلوی)", "Script name (e.g. Pahlavi)")
            isSingleLine = true
            textSize = 13f
            // کادر کوتاه: فونت سیستم و بدون فاصلهٔ اضافهٔ بالا و پایین
            typeface = Typeface.DEFAULT
            includeFontPadding = false
            setPadding(dp(ctx, 10), dp(ctx, 6), dp(ctx, 10), dp(ctx, 8))
            imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_ACTION_DONE
            visibility = View.GONE
        }
        val ime = ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        var previousFocus: View? = null
        fun close() {
            scroll.visibility = View.GONE
            if (query.visibility != View.VISIBLE) return
            query.visibility = View.GONE
            query.text.clear()
            ime.hideSoftInputFromWindow(query.windowToken, 0)
            query.clearFocus()
            previousFocus?.requestFocus()
        }
        val favStrip = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        val favScroll = HorizontalScrollView(ctx).apply {
            visibility = View.GONE
            isHorizontalScrollBarEnabled = false
            addView(favStrip)
        }
        var shownState = ""
        fun state() = "${showStar(ctx)}|${showRecent(ctx)}|${saved(ctx, KEY_FAV)}|${saved(ctx, KEY_RECENT)}"
        fun renderFavorites() {
            favStrip.removeAllViews()
            val fav = if (showStar(ctx)) saved(ctx, KEY_FAV) else emptyList()
            val recent = if (showRecent(ctx)) saved(ctx, KEY_RECENT).filter { it !in fav }.take(3) else emptyList()
            val scripts = keyboard.scriptList()
            for (s in (fav + recent).mapNotNull { n -> scripts.firstOrNull { it.name == n } }) {
                favStrip.addView(TextView(ctx).apply {
                    text = (if (s.name in fav) "★ " else "🕘 ") + display(s.name)
                    textSize = 12f
                    typeface = Typeface.DEFAULT
                    includeFontPadding = false
                    setTextColor(ThemeManager.themeColor(ctx, R.attr.appText))
                    setPadding(dp(ctx, 10), dp(ctx, 5), dp(ctx, 10), dp(ctx, 5))
                    setOnClickListener { close(); choose(ctx, keyboard, s.name); favStrip.post { renderFavorites() } }
                    // نگه‌داشتن روی ★: تغییر ترتیب یا برداشتن ستاره
                    if (s.name in fav) setOnLongClickListener { view ->
                        arrangeFavorite(view, s.name) { favStrip.post { renderFavorites() } }
                        true
                    }
                })
            }
            favScroll.visibility = if (favStrip.childCount > 0) View.VISIBLE else View.GONE
            // تا خط‌ها بارگذاری نشده‌اند، وضعیت «نمایش‌داده‌شده» ثبت نمی‌شود
            if (scripts.isNotEmpty()) shownState = state()
        }
        // خط‌های کیبورد ممکن است دیرتر بارگذاری شوند
        keyboard.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (shownState != state()) favStrip.post { renderFavorites() }
        }
        favStrip.post { renderFavorites() }
        fun render() = showStrip(
            scroll, strip, keyboard, query.text.toString(),
            { close(); favStrip.post { renderFavorites() } }, ::renderFavorites
        )
        query.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (query.visibility == View.VISIBLE) render()
            }
        })
        val calligraphy = icon(ctx, "🖋", AppLang.t("فهرست خط‌ها", "Script list")) {
            val wasStrip = scroll.visibility == View.VISIBLE && query.visibility != View.VISIBLE
            close()
            if (!wasStrip) render()
        }
        val search = icon(ctx, "🔍", AppLang.t("جستجوی خط", "Search scripts")) {
            if (query.visibility == View.VISIBLE) close()
            else {
                previousFocus = query.rootView.findFocus()
                query.visibility = View.VISIBLE
                render()
                query.requestFocus()
                query.post { ime.showSoftInput(query, InputMethodManager.SHOW_IMPLICIT) }
            }
        }
        row.addView(calligraphy)
        row.addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(search)

        val box = Box(ctx, label) { if (shownState != state()) renderFavorites() }.apply {
            orientation = LinearLayout.VERTICAL
            background = label.background?.constantState?.newDrawable()
            addView(favScroll, LinearLayout.LayoutParams(-1, -2))
            addView(query, LinearLayout.LayoutParams(-1, -2))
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

    /** [refocused]: با بسته‌شدن پنجرهٔ «ابعاد کیبورد» ردیف خط‌ها دوباره ساخته می‌شود. */
    private class Box(ctx: Context, private val label: View, private val refocused: () -> Unit) : LinearLayout(ctx) {
        override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
            super.onWindowFocusChanged(hasWindowFocus)
            if (hasWindowFocus) post { refocused() }
        }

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

    private fun showStar(ctx: Context) = KeyboardSizeSettings(ctx).showFavoriteScripts

    private fun showRecent(ctx: Context) = KeyboardSizeSettings(ctx).showRecentScripts

    /**
     * نشانهٔ نمونهٔ خط، بر اساس اندازهٔ واقعی جوهر در قابی کوتاه کشیده می‌شود. فونت‌های باستانی
     * فاصلهٔ بالا و پایین بسیار بزرگی دارند و با TextView معمولی ردیف را بی‌دلیل بلند می‌کنند.
     */
    private class GlyphView(ctx: Context, private val text: String, face: Typeface, tint: Int) : View(ctx) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = 100f; color = tint }
        private val ink = Rect().also { paint.getTextBounds(text, 0, text.length, it) }
        private val box = dp(ctx, 18)
        private val scale = if (ink.isEmpty) 0f else
            minOf(box.toFloat() / ink.height(), box * 1.6f / ink.width())

        override fun onMeasure(w: Int, h: Int) =
            setMeasuredDimension(kotlin.math.ceil(ink.width() * scale).toInt(), box)

        override fun onDraw(canvas: android.graphics.Canvas) {
            if (scale <= 0f) return
            canvas.translate(0f, (height - ink.height() * scale) / 2f)
            canvas.scale(scale, scale)
            canvas.drawText(text, -ink.left.toFloat(), -ink.top.toFloat(), paint)
        }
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

    private fun arrangeFavorite(anchor: View, name: String, changed: () -> Unit) {
        val ctx = anchor.context
        val menu = android.widget.PopupMenu(ctx, anchor)
        fun item(title: String, edit: (MutableList<String>, Int) -> Unit) =
            menu.menu.add(title).setOnMenuItemClickListener {
                val list = saved(ctx, KEY_FAV).toMutableList()
                val at = list.indexOf(name)
                if (at >= 0) { edit(list, at); save(ctx, KEY_FAV, list); changed() }
                true
            }
        item(AppLang.t("⏮ اول ردیف", "⏮ Move first")) { l, i -> l.add(0, l.removeAt(i)) }
        item(AppLang.t("یک جا جلوتر", "Move earlier")) { l, i -> if (i > 0) java.util.Collections.swap(l, i, i - 1) }
        item(AppLang.t("یک جا عقب‌تر", "Move later")) { l, i -> if (i < l.lastIndex) java.util.Collections.swap(l, i, i + 1) }
        item(AppLang.t("✕ برداشتن ستاره", "✕ Remove star")) { l, i -> l.removeAt(i) }
        menu.show()
    }

    private fun choose(ctx: Context, keyboard: CustomKeyboardView, name: String) {
        if (!keyboard.selectScriptByName(name)) return
        save(ctx, KEY_RECENT, (listOf(name) + saved(ctx, KEY_RECENT).filter { it != name }).take(5))
    }

    private fun showStrip(
        scroll: HorizontalScrollView,
        strip: LinearLayout,
        keyboard: CustomKeyboardView,
        query: String,
        done: () -> Unit,
        favoritesChanged: () -> Unit
    ) {
        val ctx = scroll.context
        val scripts = keyboard.scriptList()
        if (scripts.isEmpty()) return
        strip.removeAllViews()
        val current = keyboard.currentScript()?.name
        val star = showStar(ctx)
        val favorites = if (star) saved(ctx, KEY_FAV) else emptyList()
        val matches = ordered(ctx, scripts)
            .filter { SearchNorm.matches("${it.name} ${ScriptNames.block(it.name)} ${it.note}", query) }
        if (matches.isEmpty()) {
            strip.addView(TextView(ctx).apply {
                text = AppLang.t("خطی با این نام پیدا نشد.", "No script with this name.")
                setPadding(dp(ctx, 12), dp(ctx, 8), dp(ctx, 12), dp(ctx, 8))
            })
        }
        var anyMissing = false
        for (s in matches) {
            val active = s.name == current
            val sample = s.codePoints.firstOrNull { Character.isLetter(it) } ?: s.codePoints.firstOrNull()
            val color = ThemeManager.themeColor(ctx, if (active) R.attr.appOnAccent else R.attr.appText)
            val glyph = GlyphView(ctx, sample?.let { String(Character.toChars(it)) }.orEmpty(), keyboard.currentTypeface(), color)
            val missing = blankCount(keyboard.currentTypeface(), s)
            anyMissing = anyMissing || missing > 0
            val name = TextView(ctx).apply {
                text = (if (s.name in favorites) "★ " else "") + display(s.name) +
                    if (missing > 0) AppLang.t("  · $missing خالی", "  · $missing empty") else ""
                textSize = 12f
                typeface = Typeface.DEFAULT
                includeFontPadding = false
                maxLines = 1
                setTextColor(color)
            }
            // یک سطر جمع‌وجور: نشانه + نام؛ ارتفاع از خود متن به دست می‌آید
            val chip = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(dp(ctx, 10), dp(ctx, 5), dp(ctx, 10), dp(ctx, 5))
                background = GradientDrawable().apply {
                    cornerRadius = dp(ctx, 14).toFloat()
                    setColor(ThemeManager.themeColor(ctx, if (active) R.attr.appAccent else R.attr.appSurface))
                    setStroke(dp(ctx, 1), ThemeManager.themeColor(ctx, R.attr.appSecondaryText))
                }
                addView(glyph)
                addView(name, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(ctx, 6) })
                setOnClickListener {
                    done()
                    choose(ctx, keyboard, s.name)
                }
                // نگه‌داشتن: افزودن/حذف از محبوب‌ها
                if (star) setOnLongClickListener {
                    val fav = saved(ctx, KEY_FAV)
                    save(ctx, KEY_FAV, if (s.name in fav) fav - s.name else fav + s.name)
                    favoritesChanged()
                    showStrip(scroll, strip, keyboard, query, done, favoritesChanged)
                    true
                }
            }
            strip.addView(chip, LinearLayout.LayoutParams(-2, -2).apply { setMargins(dp(ctx, 3), dp(ctx, 2), dp(ctx, 3), dp(ctx, 2)) })
        }
        if (anyMissing) strip.addView(TextView(ctx).apply {
            text = AppLang.t("⬇ دانلود فونت", "⬇ Get fonts")
            setPadding(dp(ctx, 12), dp(ctx, 6), dp(ctx, 12), dp(ctx, 6))
            setOnClickListener {
                done()
                ctx.startActivity(Intent(ctx, FontDownloadActivity::class.java))
            }
        })
        scroll.visibility = View.VISIBLE
    }

    private val blanks = HashMap<Pair<Typeface, String>, Int>()

    /** شمار نویسه‌هایی از خط که فونت فعلی کیبورد برایشان گلیف ندارد (یک بار حساب می‌شود). */
    private fun blankCount(face: Typeface, script: ScriptBlock): Int = blanks.getOrPut(face to script.name) {
        val paint = Paint().apply { typeface = face; textSize = 64f }
        val bounds = Rect()
        script.codePoints.count { GlyphFilter.measureBlank(paint, it, bounds) }
    }
}
