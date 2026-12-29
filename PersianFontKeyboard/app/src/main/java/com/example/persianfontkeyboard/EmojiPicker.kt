package com.example.persianfontkeyboard

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.GridView
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.viewpager.widget.PagerAdapter
import androidx.viewpager.widget.ViewPager
import java.util.Collections
import java.util.WeakHashMap
import com.example.persianfontkeyboard.dictionary.GifStore

/**
 * انتخاب‌گر ایموجی با سه صفحهٔ کنار هم (مثل تلگرام؛ با کشیدن به چپ و راست جابه‌جا می‌شوند):
 *  ۱) «ایموجی»: ایموجی‌های استاندارد با فونت ایموجی انتخاب‌شده؛ جستجو، دسته‌بندی، اخیرها و رنگ پوست.
 *  ۲) «متحرک»: ایموجی‌های سفارشی پک‌های متحرک/ثابتی که کاربر اضافه کرده ([AnimEmojiStore]).
 *  ۳) «استیکر»: پک‌های استیکر ثابت/متحرک («سامانه استیکر»)؛ با لمس در کادر نوشتن درج (و در تالار و نظرها فوراً ارسال)
 *     می‌شود و با ضربهٔ طولانی به برنامه‌های دیگر فرستاده یا کپی می‌شود.
 * ایموجی و استیکر سفارشی فقط داخل کادر نوشتن درج می‌شود (در واکنش به پیام فقط صفحهٔ اول هست).
 */
object EmojiPicker {

    private const val RECENTS = -1
    private const val FAVS = -2

    fun show(
        activity: Activity,
        target: EditText?,
        closeOnPick: Boolean = false,
        allowCustom: Boolean = false,
        onSticker: (() -> Unit)? = null,
        onGif: ((java.io.File) -> Unit)? = null,
        onPicked: ((String) -> Unit)? = null
    ) {
        if (activity.isFinishing) return
        Session(activity, target, closeOnPick, allowCustom, onPicked, onSticker = onSticker, onGif = onGif).show()
    }

    /** پنل ایموجیِ جاسازی‌شده (به‌جای پنجره): [view] را جای کیبورد بگذارید و پس از بستن [stop] را صدا بزنید. */
    class Embedded(val view: View, private val stopper: () -> Unit) {
        fun stop() = stopper()
    }

    /**
     * ایموجی‌ها را داخل خودِ بخش کیبورد نشان می‌دهد (مثل تلگرام): بالا یک نوار با «ABC» (بازگشت به کیبورد)،
     * دو صفحهٔ «ایموجی / متحرک»، 🔍 جستجو، ⚙️ تنظیمات و ⌫ (نگه‌داشتن = پاک‌کردن پیاپی).
     * [targetProvider] کادری را می‌دهد که ایموجی در آن درج شود (کادر فعالِ صفحه).
     * ارتفاع را والد تعیین می‌کند.
     */
    fun embed(
        activity: Activity,
        targetProvider: () -> EditText?,
        onSticker: (() -> Unit)? = null,
        onGif: ((java.io.File) -> Unit)? = null,
        onBack: () -> Unit
    ): Embedded {
        val s = Session(activity, null, false, true, null, targetProvider, true, onBack, onSticker, onGif)
        val v = s.buildEmbedded()
        return Embedded(v) { s.stopAll() }
    }

    private class Session(
        val act: Activity,
        val target: EditText?,
        val closeOnPick: Boolean,
        val allowCustom: Boolean,
        val onPicked: ((String) -> Unit)?,
        val targetFn: (() -> EditText?)? = null,
        val embedded: Boolean = false,
        val onBack: (() -> Unit)? = null,
        /** بعد از درج یک استیکر در کادر صدا زده می‌شود (تالار و نظرها با آن فوراً می‌فرستند). */
        val onSticker: (() -> Unit)? = null,
        /** اگر داده شود صفحهٔ «گیف» هم ساخته می‌شود. */
        val onGif: ((java.io.File) -> Unit)? = null
    ) {
        /** کادر مقصد: در حالت جاسازی‌شده همیشه کادرِ فعالِ لحظه. */
        private val tgt: EditText? get() = targetFn?.invoke() ?: target
        private var emojiSearch: EditText? = null
        private var customSearch: EditText? = null
        private var stickerSearch: EditText? = null
        private var fontLabel: TextView? = null
        private var pagerRef: ViewPager? = null
        private var searchOn = false
        private val repeatHandler = Handler(Looper.getMainLooper())

        private val d = act.resources.displayMetrics.density
        private fun dp(v: Int) = (v * d).toInt()
        private fun color(attr: Int) = ThemeManager.themeColor(act, attr)
        private val face: Typeface = EmojiFontManager.typeface(act)
        private var dialog: AlertDialog? = null
        private val supportCache = HashMap<String, Boolean>()
        private val liveCells: MutableSet<AnimEmojiDrawable> = Collections.newSetFromMap(WeakHashMap<AnimEmojiDrawable, Boolean>())

        // صفحهٔ ایموجی
        private val cats = EmojiData.categories.withIndex().filter { it.index !in AnimEmojiStore.hiddenCategories(act) }.map { it.value }
        private var tab = if (EmojiFontManager.recents(act).isEmpty()) 0 else RECENTS
        private var query = ""
        private lateinit var grid: GridView
        private lateinit var emptyView: TextView
        private lateinit var tabRow: LinearLayout
        private lateinit var toneRow: LinearLayout
        private lateinit var clearBtn: Button
        private val adapter = CellAdapter()

        // صفحهٔ متحرک
        private var ptab = RECENTS
        private var pquery = ""
        private lateinit var pGrid: GridView
        private lateinit var pEmpty: LinearLayout
        private lateinit var pTabRow: LinearLayout
        private val pAdapter = CustomAdapter()

        // صفحهٔ استیکر
        private var stab = RECENTS
        private var squery = ""
        private lateinit var sGrid: GridView
        private lateinit var sEmpty: LinearLayout
        private lateinit var sTabRow: LinearLayout
        private val sAdapter = CustomAdapter(80)

        private fun supported(e: String): Boolean = supportCache.getOrPut(e) { EmojiText.hasGlyph(face, e) }

        // ------------------------------------------------------------------ ساخت

        fun show() {
            val bar = buildBar()
            val content: View
            if (tgt != null || allowCustom) {
                val header = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
                val pages = ArrayList<View>()
                pages.add(buildEmojiPage()); pages.add(buildCustomPage())
                if (tgt != null) pages.add(buildStickerPage())
                if (tgt != null && (onGif != null || onSticker == null)) pages.add(GifStore.panel(act) { f -> if (onGif != null) { dialog?.dismiss(); onGif.invoke(f) } else insertGif(f) })
                val pager = pagerWithHeads(header, pages)
                val h = (act.resources.displayMetrics.heightPixels * 0.5f).toInt().coerceIn(dp(320), dp(470))
                content = LinearLayout(act).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(8), dp(4), dp(8), 0)
                    addView(header, LinearLayout.LayoutParams(-1, -2))
                    addView(pager, LinearLayout.LayoutParams(-1, h))
                    addView(bar)
                }
            } else {
                val page = buildEmojiPage()
                val h = (act.resources.displayMetrics.heightPixels * 0.42f).toInt().coerceIn(dp(280), dp(420))
                content = LinearLayout(act).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(8), dp(4), dp(8), 0)
                    addView(page, LinearLayout.LayoutParams(-1, h))
                    addView(bar)
                }
            }
            dialog = AlertDialog.Builder(act)
                .setTitle(AppLang.t("ایموجی", "Emoji"))
                .setView(content)
                .setNegativeButton(AppLang.t("بستن", "Close"), null)
                .create()
            dialog?.setOnDismissListener { stopAll() }
            dialog?.showStyled()
            refresh()
            if (tgt != null || allowCustom) refreshCustom()
            if (tgt != null) refreshStickers()
        }

        /** دو تبِ «ایموجی / متحرک» را در [header] می‌سازد و صفحه‌ها را در یک ViewPager برمی‌گرداند. */
        private fun pagerWithHeads(header: LinearLayout, pages: List<View>): ViewPager {
            val titles = listOf(
                AppLang.t("😀 ایموجی", "😀 Emoji"),
                AppLang.t("✨ متحرک", "✨ Animated"),
                AppLang.t("🖼 استیکر", "🖼 Stickers"),
                AppLang.t("🎞 گیف", "🎞 GIF")
            ).take(pages.size)
            val compact = pages.size > 2
            val heads = titles.map { t ->
                TextView(act).apply {
                    text = t
                    textSize = if (compact) 12f else 14f
                    gravity = Gravity.CENTER
                    maxLines = 1
                    setPadding(dp(if (compact) 4 else 8), dp(8), dp(if (compact) 4 else 8), dp(8))
                }.also { header.addView(it, LinearLayout.LayoutParams(0, -2, 1f)) }
            }
            val pager = ViewPager(act)
            fun mark(sel: Int) {
                heads.forEachIndexed { i, h ->
                    h.alpha = if (i == sel) 1f else 0.55f
                    h.setTypeface(null, if (i == sel) Typeface.BOLD else Typeface.NORMAL)
                    h.background = if (i == sel) GradientDrawable().apply {
                        cornerRadius = dp(10).toFloat(); setColor(color(R.attr.appAccent)); alpha = 60
                    } else null
                }
            }
            pager.adapter = object : PagerAdapter() {
                override fun getCount() = pages.size
                override fun isViewFromObject(v: View, o: Any) = v === o
                override fun instantiateItem(container: ViewGroup, position: Int): Any {
                    container.addView(pages[position]); return pages[position]
                }
                override fun destroyItem(container: ViewGroup, position: Int, o: Any) { container.removeView(o as View) }
            }
            pager.addOnPageChangeListener(object : ViewPager.SimpleOnPageChangeListener() {
                override fun onPageSelected(position: Int) { mark(position) }
            })
            heads.forEachIndexed { i, h -> h.setOnClickListener { pager.currentItem = i } }
            mark(0)
            pagerRef = pager
            return pager
        }

        // ------------------------------------------------------------------ حالت جاسازی‌شده در کیبورد

        fun stopAll() {
            liveCells.toList().forEach { it.stop() }
            repeatHandler.removeCallbacksAndMessages(null)
        }

        private fun chip(label: String, desc: String): TextView = TextView(act).apply {
            text = label; textSize = 16f; typeface = face; gravity = Gravity.CENTER
            contentDescription = desc
            setPadding(dp(7), dp(6), dp(7), dp(6))
            minimumWidth = dp(34)
        }

        private fun doBackspace() { tgt?.let { EmojiText.backspace(it) } }

        private fun toggleSearch() {
            searchOn = !searchOn
            val vis = if (searchOn) View.VISIBLE else View.GONE
            emojiSearch?.visibility = vis
            customSearch?.visibility = vis
            stickerSearch?.visibility = vis
            val imm = act.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            if (searchOn) {
                val f = when (pagerRef?.currentItem) { 1 -> customSearch; 2 -> stickerSearch; else -> emojiSearch }
                f?.requestFocus()
                f?.post { imm?.showSoftInput(f, 0) }
            } else {
                emojiSearch?.setText(""); customSearch?.setText(""); stickerSearch?.setText("")
                emojiSearch?.windowToken?.let { imm?.hideSoftInputFromWindow(it, 0) }
            }
        }

        private fun settingsMenu() {
            val labels = arrayOf(
                AppLang.t("رنگ پوست", "Skin tone"),
                AppLang.t("فونت ایموجی", "Emoji font"),
                AppLang.t("سامانه شکلک‌ها (افزودن پک)", "Emoji system (add a pack)"),
                AppLang.t("سامانه استیکر (افزودن پک استیکر)", "Sticker system (add a sticker pack)"),
                AppLang.t("پاک‌کردن اخیرها", "Clear recents")
            )
            AlertDialog.Builder(act).setItems(labels) { _, i ->
                when (i) {
                    0 -> toneRow.visibility = if (toneRow.visibility == View.VISIBLE) View.GONE else View.VISIBLE
                    1 -> act.startActivity(Intent(act, EmojiFontActivity::class.java))
                    2 -> act.startActivity(Intent(act, EmojiSystemActivity::class.java))
                    3 -> act.startActivity(Intent(act, StickerSystemActivity::class.java))
                    else -> { EmojiFontManager.clearRecents(act); AnimEmojiStore.clearRecents(act); refresh(); refreshCustom(); refreshStickers() }
                }
            }.showStyled()
        }

        fun buildEmbedded(): View {
            val emojiPage = buildEmojiPage()
            val customPage = buildCustomPage()
            val stickerPage = buildStickerPage()
            // فضای کم: جستجو، رنگ پوست و برچسب فونت پیش‌فرض پنهان‌اند و با 🔍 / ⚙️ باز می‌شوند
            emojiSearch?.visibility = View.GONE
            customSearch?.visibility = View.GONE
            stickerSearch?.visibility = View.GONE
            toneRow.visibility = View.GONE
            fontLabel?.visibility = View.GONE

            val header = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutDirection = AppLang.layoutDirection
            }
            val abc = chip("ABC", AppLang.t("بازگشت به کیبورد", "Back to keyboard")).apply {
                textSize = 13f; typeface = Typeface.DEFAULT_BOLD
                background = GradientDrawable().apply { cornerRadius = dp(10).toFloat(); setStroke(dp(1), color(R.attr.appAccent)) }
                setOnClickListener { onBack?.invoke() }
            }
            header.addView(abc, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(4) })
            val pages = arrayListOf<View>(emojiPage, customPage, stickerPage)
            if (onGif != null || onSticker == null) pages.add(GifStore.panel(act) { f -> if (onGif != null) onGif.invoke(f) else insertGif(f) })
            val pager = pagerWithHeads(header, pages)
            val search = chip("🔍", AppLang.t("جستجو", "Search")).apply { setOnClickListener { toggleSearch() } }
            val gear = chip("⚙️", AppLang.t("تنظیمات ایموجی", "Emoji settings")).apply { setOnClickListener { settingsMenu() } }
            val back = chip("⌫", AppLang.t("پاک‌کردن", "Backspace"))
            val rep = object : Runnable {
                override fun run() { doBackspace(); repeatHandler.postDelayed(this, 60) }
            }
            back.setOnTouchListener { v, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { v.isPressed = true; doBackspace(); repeatHandler.postDelayed(rep, 400) }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { v.isPressed = false; repeatHandler.removeCallbacks(rep) }
                }
                true
            }
            header.addView(search); header.addView(gear); header.addView(back)

            val root = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(color(R.attr.appSurface))
                setPadding(dp(6), dp(2), dp(6), 0)
                addView(header, LinearLayout.LayoutParams(-1, -2))
                addView(pager, LinearLayout.LayoutParams(-1, 0, 1f))
            }
            refresh()
            refreshCustom()
            refreshStickers()
            return root
        }

        private fun insertGif(file: java.io.File) {
            val t = tgt ?: return
            EmojiText.attachLive(t)
            keepCaret(t)
            if (!EmojiText.insertAtCursor(t, GifInline.token(file.nameWithoutExtension))) {
                Toast.makeText(act, AppLang.t("به حداکثر طول متن رسیده‌اید.", "You've reached the maximum text length."), Toast.LENGTH_SHORT).show()
            }
            if (closeOnPick) dialog?.dismiss()
        }

        private fun buildBar(): View {
            val back = Button(act).apply {
                text = "⌫"; isAllCaps = false
                setOnClickListener { tgt?.let { EmojiText.backspace(it) } }
                visibility = if (tgt == null) View.GONE else View.VISIBLE
            }
            val fonts = Button(act).apply {
                text = AppLang.t("فونت ایموجی", "Emoji font"); isAllCaps = false; textSize = 11f
                setOnClickListener { dialog?.dismiss(); act.startActivity(Intent(act, EmojiFontActivity::class.java)) }
            }
            val sys = Button(act).apply {
                text = AppLang.t("سامانه شکلک‌ها", "Emoji system"); isAllCaps = false; textSize = 11f
                setOnClickListener { dialog?.dismiss(); act.startActivity(Intent(act, EmojiSystemActivity::class.java)) }
            }
            val stk = Button(act).apply {
                text = AppLang.t("سامانه استیکر", "Sticker system"); isAllCaps = false; textSize = 11f
                setOnClickListener { dialog?.dismiss(); act.startActivity(Intent(act, StickerSystemActivity::class.java)) }
            }
            return LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(back, LinearLayout.LayoutParams(dp(56), -2))
                addView(fonts, LinearLayout.LayoutParams(0, -2, 1f))
                addView(sys, LinearLayout.LayoutParams(0, -2, 1f))
                addView(stk, LinearLayout.LayoutParams(0, -2, 1f))
            }
        }

        // ------------------------------------------------------------------ صفحهٔ ۱: ایموجی

        private fun items(): List<String> {
            val tone = EmojiFontManager.skinTone(act)
            val raw = when {
                query.isNotBlank() -> EmojiData.search(query)
                tab == RECENTS -> EmojiFontManager.recents(act)
                else -> cats.getOrNull(tab)?.emojis ?: emptyList()
            }
            return raw.map { EmojiText.withTone(it, tone) }.filter { supported(it) }.distinct()
        }

        private fun buildEmojiPage(): View {
            val root = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
            val search = EditText(act).apply {
                hint = AppLang.t("جستجوی ایموجی… (مثلاً خنده، قلب، flag)", "Search emoji… (e.g. smile, heart, پرچم)")
                setSingleLine(true); textSize = 13f; textDirection = AppLang.textDirection
            }
            emojiSearch = search
            root.addView(search)
            tabRow = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
            root.addView(HorizontalScrollView(act).apply { isHorizontalScrollBarEnabled = false; addView(tabRow) },
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
            buildTabs()
            toneRow = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            root.addView(toneRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(2) })
            buildTones()
            grid = GridView(act).apply {
                numColumns = 8; verticalSpacing = dp(2); horizontalSpacing = dp(2)
                stretchMode = GridView.STRETCH_COLUMN_WIDTH
                selector = ColorDrawable(0)
                adapter = this@Session.adapter
                setOnItemClickListener { _, _, pos, _ -> pick(this@Session.adapter.getItem(pos)) }
            }
            root.addView(grid, LinearLayout.LayoutParams(-1, 0, 1f))
            emptyView = TextView(act).apply {
                text = AppLang.t("ایموجی‌ای پیدا نشد.", "No emoji found.")
                textSize = 13f; gravity = Gravity.CENTER; visibility = View.GONE
                setPadding(dp(8), dp(12), dp(8), dp(12))
            }
            root.addView(emptyView)
            fontLabel = TextView(act).apply {
                text = AppLang.t("فونت ایموجی: ", "Emoji font: ") + EmojiFontManager.displayName(act, EmojiFontManager.selectedId(act))
                textSize = 11f; alpha = 0.75f; maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(dp(4), dp(4), dp(4), 0)
            }
            root.addView(fontLabel)
            clearBtn = Button(act).apply {
                text = AppLang.t("پاک‌کردن اخیرها", "Clear recents"); isAllCaps = false; textSize = 12f
                setOnClickListener { EmojiFontManager.clearRecents(act); refresh() }
            }
            root.addView(clearBtn)
            search.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun afterTextChanged(s: Editable?) { query = s?.toString().orEmpty(); refresh() }
            })
            return root
        }

        private fun pick(emoji: String) {
            EmojiFontManager.addRecent(act, emoji)
            val t = tgt
            if (t != null) {
                EmojiText.attachLive(t)
                if (!EmojiText.insertAtCursor(t, emoji)) {
                    Toast.makeText(act, AppLang.t("به حداکثر طول متن رسیده‌اید.", "You've reached the maximum text length."), Toast.LENGTH_SHORT).show()
                }
                keepCaret(t)
            }
            onPicked?.invoke(emoji)
            if (closeOnPick) dialog?.dismiss()
        }

        /** در حالت جاسازی‌شده بعد از انتخاب، نشانگر متن را روی کادر نگه می‌دارد (مگر کاربر در کادر جستجو تایپ می‌کند). */
        private fun keepCaret(t: EditText) {
            if (embedded && act.currentFocus !is EditText) t.requestFocus()
        }

        private fun refresh() {
            val list = items()
            adapter.submit(list)
            emptyView.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
            clearBtn.visibility = if (!embedded && tab == RECENTS && query.isBlank() && list.isNotEmpty()) View.VISIBLE else View.GONE
            for (i in 0 until tabRow.childCount) {
                val t = tabRow.getChildAt(i) as TextView
                val active = query.isBlank() && (t.tag as Int) == tab
                t.background = if (active) GradientDrawable().apply {
                    cornerRadius = dp(10).toFloat(); setColor(color(R.attr.appAccent)); alpha = 70
                } else null
            }
        }

        private fun buildTabs() {
            fun add(icon: String, idx: Int, desc: String) {
                tabRow.addView(TextView(act).apply {
                    text = icon; typeface = face; textSize = 22f; tag = idx; contentDescription = desc
                    gravity = Gravity.CENTER; setPadding(dp(10), dp(4), dp(10), dp(4))
                    setOnClickListener { tab = idx; refresh(); grid.setSelection(0) }
                })
            }
            add("🕘", RECENTS, AppLang.t("اخیراً استفاده‌شده", "Recently used"))
            cats.forEachIndexed { i, c -> add(c.icon, i, c.title) }
        }

        private fun buildTones() {
            toneRow.addView(TextView(act).apply {
                text = AppLang.t("رنگ پوست:", "Skin tone:"); textSize = 11f; alpha = 0.75f
                setPadding(dp(4), 0, dp(6), 0)
            })
            val cur = EmojiFontManager.skinTone(act)
            for (t in 0..5) {
                toneRow.addView(TextView(act).apply {
                    text = EmojiText.withTone("✋", t); typeface = face; textSize = 18f; gravity = Gravity.CENTER
                    setPadding(dp(7), dp(2), dp(7), dp(2))
                    background = if (t == cur) GradientDrawable().apply { cornerRadius = dp(8).toFloat(); setStroke(dp(2), color(R.attr.appAccent)) } else null
                    setOnClickListener { EmojiFontManager.setSkinTone(act, t); toneRow.removeAllViews(); buildTones(); refresh() }
                })
            }
        }

        private inner class CellAdapter : BaseAdapter() {
            private var data: List<String> = emptyList()
            fun submit(l: List<String>) { data = l; notifyDataSetChanged() }
            override fun getCount() = data.size
            override fun getItem(position: Int): String = data[position]
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val tv = (convertView as? TextView) ?: TextView(act).apply {
                    textSize = 26f; gravity = Gravity.CENTER; typeface = face
                    layoutParams = AbsListView.LayoutParams(-1, dp(46)); includeFontPadding = false
                }
                tv.text = data[position]
                return tv
            }
        }

        // ------------------------------------------------------------------ صفحهٔ ۲: ایموجی سفارشی (متحرک و ثابت)

        private fun buildCustomPage(): View {
            val root = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
            val psearch = EditText(act).apply {
                hint = AppLang.t("جستجو با ایموجی جایگزین یا نام پک…", "Search by fallback emoji or pack name…")
                setSingleLine(true); textSize = 13f; textDirection = AppLang.textDirection
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                    override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                    override fun afterTextChanged(s: Editable?) { pquery = s?.toString().orEmpty(); pAdapter.submit(customItems()) }
                })
            }
            customSearch = psearch
            root.addView(psearch)
            pTabRow = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            root.addView(HorizontalScrollView(act).apply { isHorizontalScrollBarEnabled = false; addView(pTabRow) },
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
            pGrid = GridView(act).apply {
                numColumns = 6; verticalSpacing = dp(4); horizontalSpacing = dp(4)
                stretchMode = GridView.STRETCH_COLUMN_WIDTH
                selector = ColorDrawable(0)
                adapter = pAdapter
                setOnItemClickListener { _, _, pos, _ -> pickCustom(pAdapter.getItem(pos)) }
                // مهم: ضربهٔ طولانی باید روی خودِ گرید ثبت شود، نه روی هر ImageView؛
                // وگرنه ImageView ضربه را می‌بلعد و ضربهٔ ساده (درج ایموجی) هرگز به گرید نمی‌رسد.
                setOnItemLongClickListener { _, _, pos, _ ->
                    val (id, idx) = pAdapter.getItem(pos)
                    itemMenu(id, idx)
                    true
                }
            }
            root.addView(pGrid, LinearLayout.LayoutParams(-1, 0, 1f))
            pEmpty = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; visibility = View.GONE
                setPadding(dp(12), dp(24), dp(12), dp(12))
                addView(TextView(act).apply {
                    text = AppLang.t(
                        "هنوز پک ایموجی متحرک یا سفارشی اضافه نکرده‌اید.\nپک را از تلگرام یا از فایل در «سامانه شکلک‌ها» اضافه کنید.",
                        "You haven't added any animated or custom emoji pack yet.\nAdd a pack from Telegram or from files in the “Emoji system”."
                    )
                    textSize = 13f; gravity = Gravity.CENTER; textDirection = AppLang.textDirection
                })
                addView(Button(act).apply {
                    text = AppLang.t("افزودن پک", "Add a pack"); isAllCaps = false
                    setOnClickListener { dialog?.dismiss(); act.startActivity(Intent(act, EmojiSystemActivity::class.java)) }
                })
            }
            root.addView(pEmpty)
            return root
        }

        /** فهرست (شناسهٔ پک، شمارهٔ ایموجی) برای تب فعلی؛ [stickers] = true فقط استیکرها، false فقط ایموجی‌های سفارشی. */
        private fun parseRefs(list: List<String>, stickers: Boolean = false): List<Pair<String, Int>> = list.mapNotNull { k ->
            val i = k.lastIndexOf(':')
            if (i <= 0) return@mapNotNull null
            val id = k.substring(0, i)
            val idx = k.substring(i + 1).toIntOrNull() ?: return@mapNotNull null
            val found = AnimEmojiStore.find(act, id, idx) ?: return@mapNotNull null
            if ((found.first.kind == AnimEmojiStore.KIND_STICKER) == stickers) id to idx else null
        }

        private fun customItems(): List<Pair<String, Int>> {
            val packs = AnimEmojiStore.enabledPacks(act)
            if (pquery.isNotBlank()) {
                val q = pquery.trim()
                val std = EmojiData.search(q).map { it.replace("\uFE0F", "") }.toSet()
                return packs.flatMap { p ->
                    p.items.filter { it.emoji.replace("\uFE0F", "") in std || it.emoji.contains(q) || p.title.contains(q, true) }.map { p.id to it.index }
                }
            }
            if (ptab == RECENTS) return parseRefs(AnimEmojiStore.recents(act))
            if (ptab == FAVS) return parseRefs(AnimEmojiStore.favorites(act))
            val p = packs.getOrNull(ptab) ?: return emptyList()
            return p.items.map { p.id to it.index }
        }

        private fun refreshCustom() {
            val packs = AnimEmojiStore.enabledPacks(act)
            if (ptab >= packs.size) ptab = RECENTS
            if (ptab == RECENTS && AnimEmojiStore.recents(act).isEmpty() && packs.isNotEmpty()) ptab = if (AnimEmojiStore.favorites(act).isNotEmpty()) FAVS else 0
            pTabRow.removeAllViews()
            fun tabView(idx: Int, content: View, desc: String) {
                content.contentDescription = desc
                content.setPadding(dp(6), dp(4), dp(6), dp(4))
                content.background = if (idx == ptab) GradientDrawable().apply { cornerRadius = dp(10).toFloat(); setColor(color(R.attr.appAccent)); alpha = 70 } else null
                content.setOnClickListener { ptab = idx; refreshCustom(); pGrid.setSelection(0) }
                pTabRow.addView(content, LinearLayout.LayoutParams(dp(42), dp(42)))
            }
            tabView(RECENTS, TextView(act).apply { text = "🕘"; typeface = face; textSize = 20f; gravity = Gravity.CENTER }, AppLang.t("اخیراً استفاده‌شده", "Recently used"))
            tabView(FAVS, TextView(act).apply { text = "⭐"; typeface = face; textSize = 20f; gravity = Gravity.CENTER }, AppLang.t("علاقه‌مندی‌ها", "Favorites"))
            packs.forEachIndexed { i, p ->
                val iv = ImageView(act).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setImageDrawable(AnimEmojiDrawable(act, p.id, p.items.first().index, false))
                }
                tabView(i, iv, p.title)
            }
            pAdapter.submit(customItems())
            pEmpty.visibility = if (packs.isEmpty()) View.VISIBLE else View.GONE
            pGrid.visibility = if (packs.isEmpty()) View.GONE else View.VISIBLE
        }

        private fun pickCustom(ref: Pair<String, Int>) {
            val found = AnimEmojiStore.find(act, ref.first, ref.second) ?: return
            val token = AnimEmojiToken.encode(found.second.emoji, AnimEmojiToken.Ref(ref.first, ref.second))
            AnimEmojiStore.addRecent(act, ref.first, ref.second)
            val t = tgt
            if (t != null) {
                EmojiText.attachLive(t)
                keepCaret(t)
                if (!EmojiText.insertAtCursor(t, token)) {
                    Toast.makeText(act, AppLang.t("به حداکثر طول متن رسیده‌اید (ایموجی سفارشی چند نویسهٔ نامرئی دارد).", "You've reached the maximum text length (a custom emoji uses a few invisible characters)."), Toast.LENGTH_SHORT).show()
                }
            }
            onPicked?.invoke(token)
            if (closeOnPick) dialog?.dismiss()
        }

        /** ضربهٔ طولانی: علاقه‌مندی، کپی/ارسال متحرک (GIF) به برنامهٔ دیگر یا مستقیم به مسنجر، حذف از پک محلی. */
        private fun itemMenu(id: String, idx: Int, sticker: Boolean = false) {
            val fav = AnimEmojiStore.isFavorite(act, id, idx)
            val local = AnimEmojiStore.pack(act, id)?.source == "local"
            val labels = ArrayList<String>(); val acts = ArrayList<() -> Unit>()
            labels.add(if (fav) AppLang.t("⭐ حذف از علاقه‌مندی‌ها", "⭐ Remove from favorites") else AppLang.t("⭐ افزودن به علاقه‌مندی‌ها", "⭐ Add to favorites"))
            acts.add { AnimEmojiStore.toggleFavorite(act, id, idx); if (sticker) sAdapter.submit(stickerItems()) else pAdapter.submit(customItems()) }
            val fmt = AnimEmojiStore.find(act, id, idx)?.second?.fmt
            labels.add(AppLang.t("📋 کپی (متحرک) — در چت «چسباندن» بزنید", "📋 Copy (animated) — paste it in a chat"))
            acts.add { AnimEmojiShare.copy(act, id, idx) }
            labels.add(AppLang.t("📤 ارسال به برنامهٔ دیگر (متحرک)", "📤 Send to another app (animated)"))
            acts.add { AnimEmojiShare.share(act, id, idx) }
            AnimEmojiShare.installedTargets(act).forEach { t ->
                labels.add(AppLang.t("➡️ ارسال مستقیم به ${t.label}", "➡️ Send directly to ${t.label}"))
                acts.add { AnimEmojiShare.send(act, id, idx, t.pkg) }
            }
            if (fmt == "tgs" || fmt == "lottie") {
                labels.add(AppLang.t("⚪ ارسال با پس‌زمینهٔ سفید (اگر در مسنجر سیاه دیده شد)", "⚪ Send with a white background (if it looks black in the messenger)"))
                acts.add { AnimEmojiShare.share(act, id, idx, white = true) }
            }
            if (local) {
                labels.add(AppLang.t("حذف از پک", "Delete from the pack"))
                acts.add { AnimEmojiStore.removeItem(act, id, idx); if (sticker) refreshStickers() else refreshCustom() }
            }
            AlertDialog.Builder(act).setItems(labels.toTypedArray()) { _, i -> acts[i]() }.showStyled()
        }

        // ------------------------------------------------------------------ صفحهٔ ۳: استیکر

        private fun buildStickerPage(): View {
            val root = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
            val ssearch = EditText(act).apply {
                hint = AppLang.t("جستجو با ایموجی جایگزین یا نام پک استیکر…", "Search by fallback emoji or sticker pack name…")
                setSingleLine(true); textSize = 13f; textDirection = AppLang.textDirection
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                    override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                    override fun afterTextChanged(s: Editable?) { squery = s?.toString().orEmpty(); sAdapter.submit(stickerItems()) }
                })
            }
            stickerSearch = ssearch
            root.addView(ssearch)
            sTabRow = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            root.addView(HorizontalScrollView(act).apply { isHorizontalScrollBarEnabled = false; addView(sTabRow) },
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
            sGrid = GridView(act).apply {
                numColumns = 4; verticalSpacing = dp(4); horizontalSpacing = dp(4)
                stretchMode = GridView.STRETCH_COLUMN_WIDTH
                selector = ColorDrawable(0)
                adapter = sAdapter
                setOnItemClickListener { _, _, pos, _ -> pickSticker(sAdapter.getItem(pos)) }
                // ضربهٔ طولانی روی خودِ گرید (نه روی ImageView) تا ضربهٔ ساده بلعیده نشود
                setOnItemLongClickListener { _, _, pos, _ ->
                    val (id, idx) = sAdapter.getItem(pos)
                    itemMenu(id, idx, sticker = true)
                    true
                }
            }
            root.addView(sGrid, LinearLayout.LayoutParams(-1, 0, 1f))
            sEmpty = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; visibility = View.GONE
                setPadding(dp(12), dp(24), dp(12), dp(12))
                addView(TextView(act).apply {
                    text = AppLang.t(
                        "هنوز پک استیکری اضافه نکرده‌اید.\nلینک پک تلگرام (t.me/addstickers/…) یا فایل را در «سامانه استیکر» اضافه کنید.",
                        "You haven't added any sticker pack yet.\nAdd a Telegram pack link (t.me/addstickers/…) or files in the “Sticker system”."
                    )
                    textSize = 13f; gravity = Gravity.CENTER; textDirection = AppLang.textDirection
                })
                addView(Button(act).apply {
                    text = AppLang.t("افزودن پک استیکر", "Add a sticker pack"); isAllCaps = false
                    setOnClickListener { dialog?.dismiss(); act.startActivity(Intent(act, StickerSystemActivity::class.java)) }
                })
            }
            root.addView(sEmpty)
            return root
        }

        private fun stickerItems(): List<Pair<String, Int>> {
            val packs = AnimEmojiStore.enabledStickerPacks(act)
            if (squery.isNotBlank()) {
                val q = squery.trim()
                val std = EmojiData.search(q).map { it.replace("\uFE0F", "") }.toSet()
                return packs.flatMap { p ->
                    p.items.filter { it.emoji.replace("\uFE0F", "") in std || it.emoji.contains(q) || p.title.contains(q, true) }.map { p.id to it.index }
                }
            }
            if (stab == RECENTS) return parseRefs(AnimEmojiStore.recents(act), stickers = true)
            if (stab == FAVS) return parseRefs(AnimEmojiStore.favorites(act), stickers = true)
            val p = packs.getOrNull(stab) ?: return emptyList()
            return p.items.map { p.id to it.index }
        }

        private fun refreshStickers() {
            if (!::sGrid.isInitialized) return
            val packs = AnimEmojiStore.enabledStickerPacks(act)
            if (stab >= packs.size) stab = RECENTS
            if (stab == RECENTS && parseRefs(AnimEmojiStore.recents(act), stickers = true).isEmpty() && packs.isNotEmpty()) {
                stab = if (parseRefs(AnimEmojiStore.favorites(act), stickers = true).isNotEmpty()) FAVS else 0
            }
            sTabRow.removeAllViews()
            fun tabView(idx: Int, content: View, desc: String) {
                content.contentDescription = desc
                content.setPadding(dp(6), dp(4), dp(6), dp(4))
                content.background = if (idx == stab) GradientDrawable().apply { cornerRadius = dp(10).toFloat(); setColor(color(R.attr.appAccent)); alpha = 70 } else null
                content.setOnClickListener { stab = idx; refreshStickers(); sGrid.setSelection(0) }
                sTabRow.addView(content, LinearLayout.LayoutParams(dp(42), dp(42)))
            }
            tabView(RECENTS, TextView(act).apply { text = "🕘"; typeface = face; textSize = 20f; gravity = Gravity.CENTER }, AppLang.t("اخیراً استفاده‌شده", "Recently used"))
            tabView(FAVS, TextView(act).apply { text = "⭐"; typeface = face; textSize = 20f; gravity = Gravity.CENTER }, AppLang.t("علاقه‌مندی‌ها", "Favorites"))
            packs.forEachIndexed { i, p ->
                val iv = ImageView(act).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setImageDrawable(AnimEmojiDrawable(act, p.id, p.items.first().index, false))
                }
                tabView(i, iv, p.title)
            }
            sAdapter.submit(stickerItems())
            sEmpty.visibility = if (packs.isEmpty()) View.VISIBLE else View.GONE
            sGrid.visibility = if (packs.isEmpty()) View.GONE else View.VISIBLE
        }

        /** لمس استیکر: در کادر نوشتن درج می‌شود و اگر صفحه (تالار/نظرها) بخواهد فوراً فرستاده می‌شود. */
        private fun pickSticker(ref: Pair<String, Int>) {
            val found = AnimEmojiStore.find(act, ref.first, ref.second) ?: return
            val token = AnimEmojiToken.encode(found.second.emoji, AnimEmojiToken.Ref(ref.first, ref.second, sticker = true))
            AnimEmojiStore.addRecent(act, ref.first, ref.second)
            val t = tgt
            var inserted = false
            if (t != null) {
                EmojiText.attachLive(t)
                keepCaret(t)
                inserted = EmojiText.insertAtCursor(t, token)
                if (!inserted) {
                    Toast.makeText(act, AppLang.t("به حداکثر طول متن رسیده‌اید (استیکر چند نویسهٔ نامرئی دارد).", "You've reached the maximum text length (a sticker uses a few invisible characters)."), Toast.LENGTH_SHORT).show()
                }
            }
            onPicked?.invoke(token)
            if (closeOnPick) dialog?.dismiss()
            if (inserted) onSticker?.invoke()
        }

        private inner class CustomAdapter(private val cellDp: Int = 54) : BaseAdapter() {
            private var data: List<Pair<String, Int>> = emptyList()
            fun submit(l: List<Pair<String, Int>>) { data = l; notifyDataSetChanged() }
            override fun getCount() = data.size
            override fun getItem(position: Int): Pair<String, Int> = data[position]
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val iv = (convertView as? ImageView) ?: ImageView(act).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    layoutParams = AbsListView.LayoutParams(-1, dp(cellDp))
                    setPadding(dp(4), dp(4), dp(4), dp(4))
                }
                (iv.drawable as? AnimEmojiDrawable)?.stop()
                val (id, idx) = data[position]
                val dr = AnimEmojiDrawable(act, id, idx, AnimEmojiStore.animateInPicker(act))
                liveCells.add(dr)
                iv.setImageDrawable(dr)
                dr.start()
                return iv
            }
        }
    }
}
