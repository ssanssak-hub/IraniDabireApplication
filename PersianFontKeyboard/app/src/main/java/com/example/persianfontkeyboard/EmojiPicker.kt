package com.example.persianfontkeyboard

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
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

/**
 * انتخاب‌گر ایموجی با دو صفحهٔ کنار هم (مثل تلگرام؛ با کشیدن به چپ و راست جابه‌جا می‌شوند):
 *  ۱) «ایموجی»: ایموجی‌های استاندارد با فونت ایموجی انتخاب‌شده؛ جستجو، دسته‌بندی، اخیرها و رنگ پوست.
 *  ۲) «متحرک»: ایموجی‌های سفارشی پک‌های متحرک/ثابتی که کاربر اضافه کرده ([AnimEmojiStore]).
 * ایموجی سفارشی فقط داخل کادر نوشتن درج می‌شود (در واکنش به پیام فقط صفحهٔ اول هست).
 */
object EmojiPicker {

    private const val RECENTS = -1
    private const val FAVS = -2

    fun show(
        activity: Activity,
        target: EditText?,
        closeOnPick: Boolean = false,
        allowCustom: Boolean = false,
        onPicked: ((String) -> Unit)? = null
    ) {
        if (activity.isFinishing) return
        Session(activity, target, closeOnPick, allowCustom, onPicked).show()
    }

    private class Session(
        val act: Activity,
        val target: EditText?,
        val closeOnPick: Boolean,
        val allowCustom: Boolean,
        val onPicked: ((String) -> Unit)?
    ) {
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

        private fun supported(e: String): Boolean = supportCache.getOrPut(e) { EmojiText.hasGlyph(face, e) }

        // ------------------------------------------------------------------ ساخت

        fun show() {
            val bar = buildBar()
            val content: View
            if (target != null || allowCustom) {
                val header = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
                val pages = listOf(buildEmojiPage(), buildCustomPage())
                val titles = listOf(AppLang.t("😀 ایموجی", "😀 Emoji"), AppLang.t("✨ متحرک", "✨ Animated"))
                val heads = titles.map { t ->
                    TextView(act).apply {
                        text = t
                        textSize = 14f
                        gravity = Gravity.CENTER
                        setPadding(dp(8), dp(8), dp(8), dp(8))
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
            dialog?.setOnDismissListener { liveCells.toList().forEach { it.stop() } }
            dialog?.showStyled()
            refresh()
            if (target != null || allowCustom) refreshCustom()
        }

        private fun buildBar(): View {
            val back = Button(act).apply {
                text = "⌫"; isAllCaps = false
                setOnClickListener { target?.let { EmojiText.backspace(it) } }
                visibility = if (target == null) View.GONE else View.VISIBLE
            }
            val fonts = Button(act).apply {
                text = AppLang.t("فونت ایموجی", "Emoji font"); isAllCaps = false; textSize = 11f
                setOnClickListener { dialog?.dismiss(); act.startActivity(Intent(act, EmojiFontActivity::class.java)) }
            }
            val sys = Button(act).apply {
                text = AppLang.t("سامانه شکلک‌ها", "Emoji system"); isAllCaps = false; textSize = 11f
                setOnClickListener { dialog?.dismiss(); act.startActivity(Intent(act, EmojiSystemActivity::class.java)) }
            }
            return LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(back, LinearLayout.LayoutParams(dp(56), -2))
                addView(fonts, LinearLayout.LayoutParams(0, -2, 1f))
                addView(sys, LinearLayout.LayoutParams(0, -2, 1f))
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
            root.addView(TextView(act).apply {
                text = AppLang.t("فونت ایموجی: ", "Emoji font: ") + EmojiFontManager.displayName(act, EmojiFontManager.selectedId(act))
                textSize = 11f; alpha = 0.75f; maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(dp(4), dp(4), dp(4), 0)
            })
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
            if (target != null) {
                EmojiText.attachLive(target)
                if (!EmojiText.insertAtCursor(target, emoji)) {
                    Toast.makeText(act, AppLang.t("به حداکثر طول متن رسیده‌اید.", "You've reached the maximum text length."), Toast.LENGTH_SHORT).show()
                }
            }
            onPicked?.invoke(emoji)
            if (closeOnPick) dialog?.dismiss()
        }

        private fun refresh() {
            val list = items()
            adapter.submit(list)
            emptyView.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
            clearBtn.visibility = if (tab == RECENTS && query.isBlank() && list.isNotEmpty()) View.VISIBLE else View.GONE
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

        /** فهرست (شناسهٔ پک، شمارهٔ ایموجی) برای تب فعلی. */
        private fun parseRefs(list: List<String>): List<Pair<String, Int>> = list.mapNotNull { k ->
            val i = k.lastIndexOf(':')
            val id = k.substring(0, i.coerceAtLeast(0))
            val idx = k.substring(i + 1).toIntOrNull()
            if (i > 0 && idx != null && AnimEmojiStore.find(act, id, idx) != null) id to idx else null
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
            val t = target
            if (t != null) {
                EmojiText.attachLive(t)
                if (!EmojiText.insertAtCursor(t, token)) {
                    Toast.makeText(act, AppLang.t("به حداکثر طول متن رسیده‌اید (ایموجی سفارشی چند نویسهٔ نامرئی دارد).", "You've reached the maximum text length (a custom emoji uses a few invisible characters)."), Toast.LENGTH_SHORT).show()
                }
            }
            onPicked?.invoke(token)
            if (closeOnPick) dialog?.dismiss()
        }

        /** ضربهٔ طولانی: علاقه‌مندی، کپی/ارسال متحرک (GIF) به برنامهٔ دیگر یا مستقیم به مسنجر، حذف از پک محلی. */
        private fun itemMenu(id: String, idx: Int) {
            val fav = AnimEmojiStore.isFavorite(act, id, idx)
            val local = AnimEmojiStore.pack(act, id)?.source == "local"
            val labels = ArrayList<String>(); val acts = ArrayList<() -> Unit>()
            labels.add(if (fav) AppLang.t("⭐ حذف از علاقه‌مندی‌ها", "⭐ Remove from favorites") else AppLang.t("⭐ افزودن به علاقه‌مندی‌ها", "⭐ Add to favorites"))
            acts.add { AnimEmojiStore.toggleFavorite(act, id, idx); pAdapter.submit(customItems()) }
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
                acts.add { AnimEmojiStore.removeItem(act, id, idx); refreshCustom() }
            }
            AlertDialog.Builder(act).setItems(labels.toTypedArray()) { _, i -> acts[i]() }.showStyled()
        }

        private inner class CustomAdapter : BaseAdapter() {
            private var data: List<Pair<String, Int>> = emptyList()
            fun submit(l: List<Pair<String, Int>>) { data = l; notifyDataSetChanged() }
            override fun getCount() = data.size
            override fun getItem(position: Int): Pair<String, Int> = data[position]
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val iv = (convertView as? ImageView) ?: ImageView(act).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    layoutParams = AbsListView.LayoutParams(-1, dp(54))
                    setPadding(dp(4), dp(4), dp(4), dp(4))
                }
                (iv.drawable as? AnimEmojiDrawable)?.stop()
                val (id, idx) = data[position]
                val dr = AnimEmojiDrawable(act, id, idx, AnimEmojiStore.animateInPicker(act))
                liveCells.add(dr)
                iv.setImageDrawable(dr)
                iv.setOnLongClickListener { itemMenu(id, idx); true }
                dr.start()
                return iv
            }
        }
    }
}
