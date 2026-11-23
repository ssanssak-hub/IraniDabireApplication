package com.example.persianfontkeyboard

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.Locale
import java.util.concurrent.Executors

/**
 * «آیکون اپلیکیشن» با سه زبانه:
 *  ۱) داخلی    — آیکون‌های ساخته‌شده در برنامه ([AppIcons]؛ آیکون واقعی لانچر عوض می‌شود و برنامه خودکار بسته/باز می‌شود).
 *  ۲) آنلاین   — فهرست مخزن (iconapp/icons-manifest.json) با نسخه؛ دانلود / بروزرسانی / بروزرسانی همه.
 *  ۳) دانلودشده‌ها — آیکون‌های ذخیره‌شده (از مخزن، zip یا حافظهٔ گوشی)؛ هرکدام PNG ۵۱۲×۵۱۲ کم‌حجم؛ افزودن به صفحهٔ اصلی با میانبر.
 * تم برنامه و «ظاهر منو اصلی» ([MenuTarget.APP_ICON]) روی این صفحه اعمال می‌شود.
 */
class AppIconActivity : AppCompatActivity() {

    private sealed class Row {
        class Builtin(val entry: AppIcons.Entry?) : Row()
        class Online(val item: IconRemote.RemoteItem, val state: State) : Row()
        class Saved(val local: IconStore.Local) : Row()
    }

    private enum class State { NEW, INSTALLED, UPDATE }

    private val io = Executors.newFixedThreadPool(3)
    private lateinit var adapter: IconAdapter
    private lateinit var emptyView: TextView
    private lateinit var countView: TextView
    private lateinit var statusView: TextView
    private lateinit var progress: ProgressBar
    private lateinit var actionRow: LinearLayout
    private lateinit var updateAllBtn: TextView
    private lateinit var autoCheck: CheckBox
    private val tabViews = ArrayList<TextView>()

    private var tab = TAB_BUILTIN
    private var builtin: List<AppIcons.Entry> = emptyList()
    private var remote: List<IconRemote.RemoteItem> = emptyList()
    private var remoteLoaded = false
    private var remoteError: String? = null
    private var locals: List<IconStore.Local> = emptyList()
    private var pinned: Set<String> = emptySet()
    private var currentBuiltin: String? = null
    private var query = ""
    @Volatile private var busy = false
    private var catalogLoading = false

    private val picker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (!uris.isNullOrEmpty()) importUris(uris)
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun color(attr: Int): Int = ThemeManager.themeColor(this, attr)
    private fun textColor(): Int = TextColorManager.getColor(this)

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(color(R.attr.appBackground))
        }

        // نوار بالا
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setBackgroundColor(color(R.attr.appToolbar))
        }
        bar.addView(
            ImageButton(this).apply {
                setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
                setBackgroundResource(android.R.color.transparent)
                contentDescription = AppLang.t("بازگشت", "Back")
                setOnClickListener { finish() }
            },
            LinearLayout.LayoutParams(dp(34), dp(34))
        )
        bar.addView(
            TextView(this).apply {
                text = AppLang.t("آیکون اپلیکیشن", "App icon")
                setTextColor(color(R.attr.appToolbarText))
                textSize = 13f
                setTypeface(Typeface.DEFAULT_BOLD)
                setPadding(dp(8), 0, 0, 0)
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        root.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // زبانه‌ها
        val tabs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(10), dp(8), dp(10), 0)
        }
        for (t in 0..2) {
            val v = chip("") { selectTab(t) }
            tabViews += v
            tabs.addView(v, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
        }
        root.addView(tabs, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // راهنما + شمارنده + جستجو
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(8), dp(14), dp(4))
        }
        head.addView(label(AppLang.t(
            "یکی از آیکون‌ها را برای برنامه انتخاب کنید.",
            "Choose one of the icons for the app."
        ), 12.5f))
        countView = label("", 11f).apply { alpha = 0.75f }
        head.addView(countView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2) })

        // نوار کارها (فقط زبانهٔ آنلاین/دانلودشده‌ها)
        actionRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; visibility = View.GONE }
        actionRow.addView(chip(AppLang.t("⟳ بررسی بروزرسانی", "⟳ Check updates")) { loadCatalog(silent = false) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(0, 0, dp(3), 0) })
        updateAllBtn = chip("") { updateAll() }
        actionRow.addView(updateAllBtn,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
        actionRow.addView(chip(AppLang.t("📁 افزودن از حافظه", "📁 Add from storage")) {
            picker.launch(arrayOf("image/*", "application/zip", "application/x-zip-compressed", "application/octet-stream"))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(3), 0, 0, 0) })
        head.addView(actionRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })

        autoCheck = CheckBox(this).apply {
            text = AppLang.t("بروزرسانی خودکار آیکون‌های دانلودشده", "Auto-update downloaded icons")
            textSize = 11.5f
            setTextColor(textColor())
            isChecked = IconStore.autoUpdate(this@AppIconActivity)
            setOnCheckedChangeListener { _, on -> IconStore.setAutoUpdate(this@AppIconActivity, on) }
        }
        head.addView(autoCheck, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        statusView = label("", 11.5f).apply { visibility = View.GONE }
        head.addView(statusView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) })
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true
            max = 1000
            visibility = View.GONE
        }
        head.addView(progress, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(6)).apply { topMargin = dp(2) })

        val search = EditText(this).apply {
            hint = AppLang.t("جستجو در آیکون‌ها…", "Search icons…")
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT
            textSize = 13f
            textDirection = AppLang.textDirection
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
                override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    query = s?.toString().orEmpty().trim().lowercase(Locale.ROOT)
                    refreshViews()
                }
            })
        }
        head.addView(search, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
        root.addView(head, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // شبکه
        val span = (resources.displayMetrics.widthPixels / resources.displayMetrics.density / 96f).toInt().coerceIn(3, 8)
        adapter = IconAdapter()
        val grid = RecyclerView(this).apply {
            layoutManager = GridLayoutManager(this@AppIconActivity, span)
            this.adapter = this@AppIconActivity.adapter
            clipToPadding = false
            setPadding(dp(8), dp(4), dp(8), dp(16))
            setHasFixedSize(false)
        }
        root.addView(grid, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        emptyView = label("", 12.5f, center = true).apply { visibility = View.GONE; setPadding(dp(20), dp(10), dp(20), dp(20)) }
        root.addView(emptyView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        setContentView(root)
        MainMenuApply.attach(this, MenuTarget.APP_ICON)
        reload()
        loadCatalog(silent = true)
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    // ---------------------------------------------------------------------------------
    // ابزار نمایش
    // ---------------------------------------------------------------------------------

    private fun label(text: String, sizeSp: Float, bold: Boolean = false, center: Boolean = false): TextView =
        TextView(this).apply {
            this.text = text
            textSize = sizeSp
            setTextColor(textColor())
            textDirection = AppLang.textDirection
            setLineSpacing(0f, 1.2f)
            if (bold) setTypeface(Typeface.DEFAULT_BOLD)
            if (center) gravity = Gravity.CENTER_HORIZONTAL
        }

    private fun chip(text: String, onClick: () -> Unit): TextView = TextView(this).apply {
        this.text = text
        textSize = 11.5f
        gravity = Gravity.CENTER
        maxLines = 2
        setTextColor(textColor())
        setPadding(dp(6), dp(8), dp(6), dp(8))
        styleChip(this, false)
        setOnClickListener { onClick() }
    }

    private fun styleChip(v: TextView, selected: Boolean) {
        v.background = GradientDrawable().apply {
            cornerRadius = dp(16).toFloat()
            setColor(color(R.attr.appSurface))
            setStroke(dp(if (selected) 2 else 1), if (selected) color(R.attr.appAccent) else Color.argb(50, 128, 128, 128))
        }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

    private fun fmtSize(b: Long): String = when {
        b < 0 -> ""
        b < 1024 -> "$b B"
        b < 1024 * 1024 -> String.format(Locale.US, "%.1f KB", b / 1024.0)
        else -> String.format(Locale.US, "%.1f MB", b / 1048576.0)
    }

    // ---------------------------------------------------------------------------------
    // داده
    // ---------------------------------------------------------------------------------

    private fun reload() {
        io.execute {
            val b = try { AppIcons.load(this, force = true) } catch (_: Throwable) { emptyList() }
            val l = try { IconStore.list(this, force = true) } catch (_: Throwable) { emptyList() }
            val c = IconRemote.loadCache(this)
            val cur = try { AppIcons.currentId(this) } catch (_: Throwable) { null }
            val p = IconShortcuts.pinnedIds(this)
            runOnUiThread {
                if (isDestroyed || isFinishing) return@runOnUiThread
                builtin = b
                locals = l
                pinned = p
                currentBuiltin = cur
                if (c != null && remote.isEmpty()) remote = c
                refreshViews()
            }
        }
    }

    private fun reloadLocals(after: () -> Unit = {}) {
        io.execute {
            val l = IconStore.list(this, force = true)
            val p = IconShortcuts.pinnedIds(this)
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                locals = l
                pinned = p
                refreshViews()
                after()
            }
        }
    }

    private fun loadCatalog(silent: Boolean) {
        if (catalogLoading) return
        catalogLoading = true
        if (!silent) setStatus(AppLang.t("در حال بررسی مخزن آیکون‌ها…", "Checking the icons repository…"), indeterminate = true)
        io.execute {
            var items: List<IconRemote.RemoteItem>? = null
            var err: String? = null
            try {
                val c = IconRemote.fetchCatalog()
                items = c.items
                IconRemote.saveCache(this, c.items)
            } catch (e: Exception) {
                err = e.message
            }
            runOnUiThread {
                catalogLoading = false
                if (isDestroyed) return@runOnUiThread
                if (!busy) clearStatus()
                if (items != null) {
                    remote = items
                    remoteLoaded = true
                    remoteError = null
                    val n = updatesAvailable().size
                    if (!silent) toast(if (n > 0) AppLang.t("$n بروزرسانی موجود است", "$n update(s) available") else AppLang.t("همه‌چیز به‌روز است", "Everything is up to date"))
                    if (n > 0 && IconStore.autoUpdate(this) && !busy) installRemote(updatesAvailable(), silent = true)
                } else {
                    remoteError = err
                    if (!silent) toast(err ?: AppLang.t("اتصال برقرار نشد", "Couldn't connect"))
                }
                refreshViews()
            }
        }
    }

    // ---------------------------------------------------------------------------------
    // وضعیت نسخه
    // ---------------------------------------------------------------------------------

    private fun stateOf(item: IconRemote.RemoteItem): State {
        return if (item.kind == IconRemote.Kind.PACK) {
            val mine = locals.filter { it.packId == item.id }
            when {
                mine.isEmpty() -> State.NEW
                mine.any { it.packSig != item.sig } -> State.UPDATE
                else -> State.INSTALLED
            }
        } else {
            val l = locals.firstOrNull { it.id == item.id && it.packId.isEmpty() }
            when {
                l == null -> State.NEW
                l.sig != item.sig -> State.UPDATE
                else -> State.INSTALLED
            }
        }
    }

    private fun updatesAvailable(): List<IconRemote.RemoteItem> = remote.filter { stateOf(it) == State.UPDATE }

    // ---------------------------------------------------------------------------------
    // زبانه‌ها و فهرست
    // ---------------------------------------------------------------------------------

    private fun selectTab(t: Int) {
        tab = t
        refreshViews()
        if (t == TAB_ONLINE && !remoteLoaded && !catalogLoading) loadCatalog(silent = true)
    }

    private fun matches(vararg s: String): Boolean = query.isEmpty() || s.any { it.lowercase(Locale.ROOT).contains(query) }

    private fun rows(): List<Row> = when (tab) {
        TAB_BUILTIN -> {
            val shown = builtin.filter { matches(it.title(), it.titleFa, it.titleEn, it.category(), it.id) }
            listOf<Row>(Row.Builtin(null)) + shown.map { Row.Builtin(it) }
        }
        TAB_ONLINE -> remote.filter { matches(it.title, it.id, it.file) }.map { Row.Online(it, stateOf(it)) }
        else -> locals.filter { matches(it.title, it.id) }.map { Row.Saved(it) }
    }

    private fun refreshViews() {
        val upd = updatesAvailable().size
        val names = listOf(
            AppLang.t("داخلی", "Built-in"),
            AppLang.t("آنلاین", "Online") + if (upd > 0) " •$upd" else "",
            AppLang.t("دانلودشده", "Saved") + " (${locals.size})"
        )
        tabViews.forEachIndexed { i, v -> v.text = names[i]; styleChip(v, i == tab) }
        actionRow.visibility = if (tab == TAB_BUILTIN) View.GONE else View.VISIBLE
        autoCheck.visibility = if (tab == TAB_BUILTIN) View.GONE else View.VISIBLE
        updateAllBtn.text = if (upd > 0) AppLang.t("⬆ بروزرسانی همه ($upd)", "⬆ Update all ($upd)") else AppLang.t("✓ به‌روز", "✓ Up to date")
        updateAllBtn.alpha = if (upd > 0) 1f else 0.5f

        val shown = rows()
        adapter.submit(shown)
        countView.text = when (tab) {
            TAB_BUILTIN -> AppLang.t("${builtin.size} آیکون داخلی", "${builtin.size} built-in icons")
            TAB_ONLINE -> AppLang.t("${remote.size} مورد در مخزن", "${remote.size} items in the repository")
            else -> AppLang.t("${locals.size} آیکون دانلودشده", "${locals.size} saved icons")
        }
        val empty: String? = when {
            tab == TAB_BUILTIN && builtin.isEmpty() && shown.size <= 1 -> AppLang.t("هنوز آیکونی اضافه نشده است.", "No icons have been added yet.")
            tab == TAB_ONLINE && remote.isEmpty() -> remoteError
                ?: if (remoteLoaded) AppLang.t("هنوز آیکونی در مخزن نیست.", "The repository has no icons yet.")
                else AppLang.t("در حال دریافت فهرست…", "Loading the list…")
            tab == TAB_SAVED && locals.isEmpty() -> AppLang.t("هنوز آیکونی دانلود نشده؛ از زبانهٔ «آنلاین» دانلود کنید یا از حافظه اضافه کنید.", "Nothing saved yet — download from the “Online” tab or add from storage.")
            shown.isEmpty() -> AppLang.t("آیکونی با این نام پیدا نشد.", "No icon matches your search.")
            else -> null
        }
        if (empty != null) { emptyView.text = empty; emptyView.visibility = View.VISIBLE } else emptyView.visibility = View.GONE
    }

    // ---------------------------------------------------------------------------------
    // فهرست (RecyclerView)
    // ---------------------------------------------------------------------------------

    private inner class VH(val cell: LinearLayout, val img: ImageView, val title: TextView, val sub: TextView) : RecyclerView.ViewHolder(cell)

    private inner class IconAdapter : RecyclerView.Adapter<VH>() {
        private var items: List<Row> = emptyList()

        fun submit(list: List<Row>) {
            items = list
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val cell = LinearLayout(this@AppIconActivity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(4), dp(8), dp(4), dp(8))
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { setMargins(dp(3), dp(3), dp(3), dp(3)) }
            }
            val img = ImageView(this@AppIconActivity).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(dp(4), dp(4), dp(4), dp(4))
            }
            cell.addView(img, LinearLayout.LayoutParams(dp(64), dp(64)))
            val title = TextView(this@AppIconActivity).apply {
                textSize = 11f
                gravity = Gravity.CENTER_HORIZONTAL
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
                setTextColor(textColor())
                textDirection = AppLang.textDirection
            }
            cell.addView(title, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) })
            val sub = TextView(this@AppIconActivity).apply {
                textSize = 9.5f
                gravity = Gravity.CENTER_HORIZONTAL
                maxLines = 1
                alpha = 0.75f
                setTextColor(textColor())
            }
            cell.addView(sub, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            return VH(cell, img, title, sub)
        }

        override fun onBindViewHolder(h: VH, position: Int) {
            val row = items[position]
            var selected = false
            var key = ""
            var cached: android.graphics.Bitmap? = null
            var loader: (() -> android.graphics.Bitmap?)? = null
            when (row) {
                is Row.Builtin -> {
                    val e = row.entry
                    selected = if (e == null) currentBuiltin == null else currentBuiltin == e.id
                    h.title.text = e?.title() ?: AppLang.t("پیش‌فرض", "Default")
                    h.sub.text = ""
                    key = "b:" + (e?.res ?: "__default")
                    cached = AppIcons.cachedThumb(e, THUMB_PX)
                    loader = { AppIcons.thumb(this@AppIconActivity, e, THUMB_PX) }
                    h.cell.setOnClickListener { showDetails(e) }
                }
                is Row.Online -> {
                    val item = row.item
                    h.title.text = item.title
                    val badge = when (row.state) {
                        State.NEW -> "⬇"
                        State.INSTALLED -> "✓"
                        State.UPDATE -> "⬆"
                    }
                    val ver = if (item.hasVersionInfo) " v${item.version}" else ""
                    val pack = if (item.kind == IconRemote.Kind.PACK) " 📦${item.members.size.takeIf { n -> n > 0 } ?: ""}" else ""
                    h.sub.text = "$badge$ver$pack"
                    selected = row.state == State.UPDATE
                    key = "r:${item.file}:${item.sig}"
                    cached = IconRemote.cachedThumb(item, THUMB_PX)
                    loader = { IconRemote.thumb(this@AppIconActivity, item, THUMB_PX) }
                    h.cell.setOnClickListener { showOnline(item) }
                }
                is Row.Saved -> {
                    val l = row.local
                    h.title.text = l.title
                    h.sub.text = "v${l.version}" + if (l.id in pinned) " 📌" else ""
                    key = "l:${l.id}:${l.version}:${l.installedAt}"
                    cached = IconStore.cachedThumb(l, THUMB_PX)
                    loader = { IconStore.thumb(this@AppIconActivity, l, THUMB_PX) }
                    selected = l.id in pinned
                    h.cell.setOnClickListener { showSaved(l) }
                }
            }
            h.cell.background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(color(R.attr.appSurface))
                setStroke(dp(if (selected) 2 else 1), if (selected) color(R.attr.appAccent) else Color.argb(50, 128, 128, 128))
            }
            h.img.tag = key
            if (row is Row.Online && row.item.kind == IconRemote.Kind.PACK) {
                h.img.setImageResource(android.R.drawable.ic_menu_gallery)
                return
            }
            if (cached != null) {
                h.img.setImageBitmap(cached)
            } else {
                h.img.setImageDrawable(null)
                val load = loader
                io.execute {
                    val bmp = load?.invoke()
                    runOnUiThread { if (!isDestroyed && h.img.tag == key && bmp != null) h.img.setImageBitmap(bmp) }
                }
            }
        }
    }

    // ---------------------------------------------------------------------------------
    // گفتگوها
    // ---------------------------------------------------------------------------------

    private fun makeBox(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(20), dp(16), dp(20), dp(4))
    }

    private fun LinearLayout.preview(): ImageView {
        val big = ImageView(this@AppIconActivity).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        addView(big, LinearLayout.LayoutParams(dp(128), dp(128)))
        return big
    }

    private fun LinearLayout.line(text: String, size: Float, bold: Boolean = false, top: Int = 8) {
        if (text.isBlank()) return
        addView(
            TextView(this@AppIconActivity).apply {
                this.text = text
                textSize = size
                gravity = Gravity.CENTER_HORIZONTAL
                textDirection = AppLang.textDirection
                setLineSpacing(0f, 1.2f)
                if (bold) setTypeface(Typeface.DEFAULT_BOLD)
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(top) }
        )
    }

    private fun showDetails(entry: AppIcons.Entry?) {
        val box = makeBox()
        val big = box.preview()
        io.execute {
            val bmp = AppIcons.thumb(this, entry, 384)
            runOnUiThread { if (!isDestroyed && bmp != null) big.setImageBitmap(bmp) }
        }
        val builder = AlertDialog.Builder(this).setView(box)
        if (entry != null) {
            box.line(entry.title(), 15f, bold = true, top = 10)
            box.line(entry.category(), 11.5f, top = 2)
            box.line(entry.description(), 12.5f)
            if (entry.author.isNotBlank()) box.line(AppLang.t("سازنده: ${entry.author}", "By: ${entry.author}"), 11.5f, top = 6)
            box.line(AppLang.t(
                "آیکون برنامه در لانچر عوض می‌شود و برنامه به‌صورت خودکار یک بار بسته و دوباره باز می‌شود.",
                "The launcher icon will change and the app will close and reopen automatically once."
            ), 11f, top = 10)
            if (currentBuiltin != entry.id) {
                builder.setPositiveButton(AppLang.t("استفاده به‌عنوان آیکون برنامه", "Use as app icon")) { _, _ -> chooseBuiltin(entry) }
            } else box.line(AppLang.t("این آیکون هم‌اکنون فعال است.", "This icon is active now."), 12f, bold = true, top = 6)
        } else {
            box.line(AppLang.t("آیکون پیش‌فرض برنامه", "Default app icon"), 15f, bold = true, top = 10)
            box.line(AppLang.t("آیکون اصلی و اولیهٔ برنامه.", "The app's original icon."), 12.5f)
            if (currentBuiltin != null) {
                builder.setPositiveButton(AppLang.t("برگرداندن به آیکون پیش‌فرض", "Restore default icon")) { _, _ -> chooseBuiltin(null) }
            } else box.line(AppLang.t("این آیکون هم‌اکنون فعال است.", "This icon is active now."), 12f, bold = true, top = 6)
        }
        builder.setNegativeButton(AppLang.t("بستن", "Close"), null).showStyled(MenuTarget.APP_ICON)
    }

    private fun chooseBuiltin(entry: AppIcons.Entry?) {
        toast(AppLang.t("آیکون برنامه عوض می‌شود؛ برنامه یک لحظه بسته و دوباره باز می‌شود…", "Changing the app icon; the app will close and reopen in a moment…"))
        if (!AppIcons.applyAndRestart(this, entry)) toast(AppLang.t("تغییر آیکون انجام نشد.", "Could not change the icon."))
    }

    private fun showOnline(item: IconRemote.RemoteItem) {
        val st = stateOf(item)
        val box = makeBox()
        val big = box.preview()
        if (item.kind == IconRemote.Kind.PACK) big.setImageResource(android.R.drawable.ic_menu_gallery)
        else io.execute {
            val bmp = IconRemote.thumb(this, item, 384)
            runOnUiThread { if (!isDestroyed && bmp != null) big.setImageBitmap(bmp) }
        }
        box.line(item.title, 15f, bold = true, top = 10)
        val meta = ArrayList<String>()
        if (item.hasVersionInfo) meta += AppLang.t("نسخه ${item.version}", "Version ${item.version}")
        if (item.size >= 0) meta += fmtSize(item.size)
        if (item.kind == IconRemote.Kind.PACK) meta += AppLang.t("بستهٔ zip" + if (item.members.isNotEmpty()) " (${item.members.size} آیکون)" else "", "zip pack" + if (item.members.isNotEmpty()) " (${item.members.size} icons)" else "")
        box.line(meta.joinToString(" · "), 11.5f, top = 2)
        val local = if (item.kind == IconRemote.Kind.ICON) locals.firstOrNull { it.id == item.id } else null
        box.line(
            when (st) {
                State.NEW -> AppLang.t("دانلود نشده", "Not downloaded")
                State.INSTALLED -> AppLang.t("دانلود شده و به‌روز است", "Downloaded and up to date")
                State.UPDATE -> AppLang.t("نسخهٔ جدید موجود است" + (local?.let { " (v${it.version} ← v${item.version})" } ?: ""), "A new version is available" + (local?.let { " (v${it.version} → v${item.version})" } ?: ""))
            }, 12.5f, bold = true, top = 8
        )
        box.line(AppLang.t(
            "پس از دانلود: هر فرمت (jpg، svg، webp، …) به PNG و ۵۱۲×۵۱۲ تبدیل و بدون افت کیفیت کم‌حجم می‌شود؛ zip هم خودکار استخراج می‌شود.",
            "After download: any format (jpg, svg, webp, …) is converted to a 512×512 PNG and losslessly compressed; zip files are extracted automatically."
        ), 11f, top = 8)

        val b = AlertDialog.Builder(this).setView(box)
        when (st) {
            State.NEW -> b.setPositiveButton(AppLang.t("دانلود", "Download")) { _, _ -> installRemote(listOf(item), applyAfter = item.kind == IconRemote.Kind.ICON) }
            State.UPDATE -> b.setPositiveButton(AppLang.t("بروزرسانی", "Update")) { _, _ -> installRemote(listOf(item)) }
            State.INSTALLED -> {
                if (item.kind == IconRemote.Kind.ICON && local != null) b.setPositiveButton(AppLang.t("استفاده به‌عنوان آیکون", "Use as icon")) { _, _ -> applySaved(local) }
                else b.setPositiveButton(AppLang.t("نمایش دانلودشده‌ها", "Show saved")) { _, _ -> selectTab(TAB_SAVED) }
            }
        }
        b.setNegativeButton(AppLang.t("بستن", "Close"), null).showStyled(MenuTarget.APP_ICON)
    }

    private fun showSaved(l: IconStore.Local) {
        val box = makeBox()
        val big = box.preview()
        io.execute {
            val bmp = IconStore.thumb(this, l, 384)
            runOnUiThread { if (!isDestroyed && bmp != null) big.setImageBitmap(bmp) }
        }
        box.line(l.title, 15f, bold = true, top = 10)
        box.line(AppLang.t("نسخه ${l.version} · ${fmtSize(l.bytes)} · PNG ۵۱۲×۵۱۲", "Version ${l.version} · ${fmtSize(l.bytes)} · 512×512 PNG"), 11.5f, top = 2)
        val src = when (l.source) {
            "online" -> AppLang.t("دانلود از مخزن", "Downloaded from the repository")
            "zip" -> AppLang.t("استخراج‌شده از zip", "Extracted from a zip")
            else -> AppLang.t("افزوده از حافظه", "Added from storage")
        }
        box.line(src, 11.5f, top = 2)
        if (l.id in pinned) box.line(AppLang.t("📌 میانبر این آیکون روی صفحهٔ اصلی است", "📌 A shortcut with this icon is on your home screen"), 12f, bold = true, top = 6)
        AlertDialog.Builder(this).setView(box)
            .setPositiveButton(AppLang.t("استفاده به‌عنوان آیکون", "Use as icon")) { _, _ -> applySaved(l) }
            .setNeutralButton(AppLang.t("حذف", "Delete")) { _, _ -> confirmDelete(l) }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled(MenuTarget.APP_ICON)
    }

    private fun confirmDelete(l: IconStore.Local) {
        AlertDialog.Builder(this)
            .setMessage(AppLang.t("آیکون «${l.title}» از گوشی حذف شود؟", "Delete the icon “${l.title}” from this phone?"))
            .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ ->
                io.execute {
                    IconStore.delete(this, l.id)
                    IconShortcuts.disable(this, l.id)
                    runOnUiThread { if (!isDestroyed) reloadLocals() }
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled(MenuTarget.APP_ICON)
    }

    /**
     * اندروید آیکون اصلی برنامه را فقط از aliasهایی که هنگام بیلد در مانیفست آمده‌اند عوض می‌کند؛
     * پس آیکون دانلودشده به‌صورت میانبر برنامه (با همین عکس) به صفحهٔ اصلی اضافه می‌شود.
     */
    private fun applySaved(l: IconStore.Local) {
        if (!IconShortcuts.isSupported(this)) {
            toast(AppLang.t("لانچر شما افزودن میانبر را پشتیبانی نمی‌کند.", "Your launcher doesn't support adding shortcuts."))
            return
        }
        AlertDialog.Builder(this)
            .setTitle(l.title)
            .setMessage(AppLang.t(
                "اندروید اجازه نمی‌دهد آیکون اصلیِ برنامه بعد از نصب به عکسی تازه‌دانلودشده تبدیل شود (آیکون‌های اصلی باید هنگام ساخت برنامه در آن باشند). " +
                    "برای استفاده از این آیکون، یک میانبر برنامه با همین آیکون به صفحهٔ اصلی گوشی اضافه می‌شود. با بروزرسانی آیکون، میانبر هم خودکار بروز می‌شود.",
                "Android doesn't let an app's main icon become an image downloaded after install (main icons must be built into the app). " +
                    "Instead, an app shortcut with this icon will be added to your home screen. When the icon is updated, the shortcut updates automatically."
            ))
            .setPositiveButton(AppLang.t("افزودن میانبر", "Add shortcut")) { _, _ ->
                val ok = IconShortcuts.requestPin(this, l)
                toast(if (ok) AppLang.t("در پنجرهٔ سیستم تأیید کنید تا میانبر اضافه شود.", "Confirm in the system dialog to add the shortcut.")
                else AppLang.t("افزودن میانبر انجام نشد.", "Couldn't add the shortcut."))
                window.decorView.postDelayed({ if (!isDestroyed) reloadLocals() }, 2500)
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled(MenuTarget.APP_ICON)
    }

    // ---------------------------------------------------------------------------------
    // دانلود / نصب
    // ---------------------------------------------------------------------------------

    private fun setStatus(text: String, indeterminate: Boolean = true) {
        statusView.text = text
        statusView.visibility = View.VISIBLE
        progress.visibility = View.VISIBLE
        progress.isIndeterminate = indeterminate
    }

    private fun clearStatus() {
        statusView.visibility = View.GONE
        progress.visibility = View.GONE
    }

    private fun updateAll() {
        val list = updatesAvailable()
        if (list.isEmpty()) { loadCatalog(silent = false); return }
        installRemote(list)
    }

    private fun summarize(done: List<IconInstaller.Outcome>, failed: List<String>): String {
        val before = done.sumOf { it.inBytes.toLong() }
        val after = done.sumOf { it.outBytes.toLong() }
        val sb = StringBuilder(AppLang.t("${done.size} آیکون آماده شد", "${done.size} icon(s) ready"))
        sb.append(" (${fmtSize(before)} → ${fmtSize(after)})")
        if (failed.isNotEmpty()) sb.append("\n").append(AppLang.t("ناموفق: ", "Failed: ")).append(failed.take(3).joinToString("؛ "))
        return sb.toString()
    }

    private fun installRemote(items: List<IconRemote.RemoteItem>, silent: Boolean = false, applyAfter: Boolean = false) {
        if (items.isEmpty()) return
        if (busy) { if (!silent) toast(AppLang.t("یک عملیات در حال انجام است…", "Another operation is in progress…")); return }
        busy = true
        io.execute {
            val done = ArrayList<IconInstaller.Outcome>()
            val failed = ArrayList<String>()
            for ((i, item) in items.withIndex()) {
                val head = AppLang.t("در حال دریافت ${item.title}… (${i + 1}/${items.size})", "Downloading ${item.title}… (${i + 1}/${items.size})")
                runOnUiThread { if (!isDestroyed) setStatus(head) }
                try {
                    val b = IconInstaller.installRemote(this, item) { d, t ->
                        runOnUiThread {
                            if (isDestroyed) return@runOnUiThread
                            if (t > 0) { progress.isIndeterminate = false; progress.progress = (d * 1000L / t).toInt().coerceIn(0, 1000) }
                        }
                    }
                    done += b.done
                    failed += b.failed
                } catch (e: Exception) {
                    failed += "${item.title}: ${e.message}"
                }
            }
            done.filter { it.updated }.forEach { IconShortcuts.refresh(this, it.local) }
            runOnUiThread {
                busy = false
                if (isDestroyed) return@runOnUiThread
                clearStatus()
                reloadLocals {
                    if (done.isNotEmpty()) toast(summarize(done, failed))
                    else if (failed.isNotEmpty()) toast(failed.first())
                    if (applyAfter && done.size == 1 && failed.isEmpty()) applySaved(done[0].local)
                }
            }
        }
    }

    private fun importUris(uris: List<Uri>) {
        if (busy) { toast(AppLang.t("یک عملیات در حال انجام است…", "Another operation is in progress…")); return }
        busy = true
        setStatus(AppLang.t("در حال تبدیل و کم‌حجم‌سازی…", "Converting and compressing…"))
        io.execute {
            val done = ArrayList<IconInstaller.Outcome>()
            val failed = ArrayList<String>()
            for (u in uris) {
                try {
                    val b = IconInstaller.installUri(this, u)
                    done += b.done
                    failed += b.failed
                } catch (e: Exception) {
                    failed += (u.lastPathSegment ?: "file") + ": " + e.message
                }
            }
            done.filter { it.updated }.forEach { IconShortcuts.refresh(this, it.local) }
            runOnUiThread {
                busy = false
                if (isDestroyed) return@runOnUiThread
                clearStatus()
                reloadLocals {
                    if (done.isNotEmpty()) { toast(summarize(done, failed)); selectTab(TAB_SAVED) }
                    else toast(failed.firstOrNull() ?: AppLang.t("آیکونی افزوده نشد", "No icon was added"))
                }
            }
        }
    }

    private companion object {
        const val THUMB_PX = 160
        const val TAB_BUILTIN = 0
        const val TAB_ONLINE = 1
        const val TAB_SAVED = 2
    }
}
