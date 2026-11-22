package com.example.persianfontkeyboard

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.Locale
import java.util.concurrent.Executors

/**
 * «آیکون اپلیکیشن»: فهرست آیکون‌ها (از [AppIcons]) را در یک شبکه نشان می‌دهد؛ کاربر یکی را انتخاب می‌کند،
 * پیش‌نمایش و اطلاعاتش را می‌بیند و با یک دکمه آیکون واقعی برنامه در لانچر عوض می‌شود (مثل تلگرام).
 * تم برنامه و «ظاهر منو اصلی» ([MenuTarget.APP_ICON]) روی این صفحه اعمال می‌شود.
 */
class AppIconActivity : AppCompatActivity() {

    private val io = Executors.newFixedThreadPool(2)
    private lateinit var adapter: IconAdapter
    private lateinit var emptyView: TextView
    private lateinit var countView: TextView
    private var all: List<AppIcons.Entry> = emptyList()
    private var query = ""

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

        // راهنما + جستجو
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(4))
        }
        head.addView(label(AppLang.t(
            "یکی از آیکون‌ها را برای برنامه انتخاب کنید.",
            "Choose one of the icons for the app."
        ), 12.5f))
        countView = label("", 11f).apply { alpha = 0.75f }
        head.addView(countView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2) })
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
                    applyFilter()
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
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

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

    // ---------------------------------------------------------------------------------
    // داده
    // ---------------------------------------------------------------------------------

    private fun reload() {
        io.execute {
            val list = try { AppIcons.load(this, force = true) } catch (_: Throwable) { emptyList() }
            runOnUiThread {
                if (isDestroyed || isFinishing) return@runOnUiThread
                all = list
                applyFilter()
            }
        }
    }

    private fun applyFilter() {
        val shown = if (query.isEmpty()) all else all.filter {
            it.title().lowercase(Locale.ROOT).contains(query) ||
                it.titleFa.lowercase(Locale.ROOT).contains(query) ||
                it.titleEn.lowercase(Locale.ROOT).contains(query) ||
                it.category().lowercase(Locale.ROOT).contains(query) ||
                it.id.lowercase(Locale.ROOT).contains(query)
        }
        adapter.submit(shown)
        countView.text = AppLang.t("${all.size} آیکون", "${all.size} icons")
        when {
            all.isEmpty() -> {
                emptyView.text = AppLang.t("هنوز آیکونی اضافه نشده است.", "No icons have been added yet.")
                emptyView.visibility = View.VISIBLE
            }
            shown.isEmpty() -> {
                emptyView.text = AppLang.t("آیکونی با این نام پیدا نشد.", "No icon matches your search.")
                emptyView.visibility = View.VISIBLE
            }
            else -> emptyView.visibility = View.GONE
        }
    }

    // ---------------------------------------------------------------------------------
    // فهرست
    // ---------------------------------------------------------------------------------

    private inner class VH(val cell: LinearLayout, val img: ImageView, val title: TextView) : RecyclerView.ViewHolder(cell)

    private inner class IconAdapter : RecyclerView.Adapter<VH>() {
        private var items: List<AppIcons.Entry> = emptyList()

        fun submit(list: List<AppIcons.Entry>) {
            items = list
            notifyDataSetChanged()
        }

        // ردیف ۰ همیشه «آیکون پیش‌فرض» است
        override fun getItemCount(): Int = items.size + 1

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
            return VH(cell, img, title)
        }

        override fun onBindViewHolder(h: VH, position: Int) {
            val entry: AppIcons.Entry? = if (position == 0) null else items[position - 1]
            val current = AppIcons.currentId(this@AppIconActivity)
            val selected = if (entry == null) current == null else current == entry.id
            h.title.text = entry?.title() ?: AppLang.t("پیش‌فرض", "Default")
            h.cell.background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(color(R.attr.appSurface))
                setStroke(dp(if (selected) 2 else 1), if (selected) color(R.attr.appAccent) else Color.argb(50, 128, 128, 128))
            }
            val key = entry?.res ?: "__default"
            h.img.tag = key
            val cached = AppIcons.cachedThumb(entry, THUMB_PX)
            if (cached != null) {
                h.img.setImageBitmap(cached)
            } else {
                h.img.setImageDrawable(null)
                io.execute {
                    val bmp = AppIcons.thumb(this@AppIconActivity, entry, THUMB_PX)
                    runOnUiThread {
                        if (!isDestroyed && h.img.tag == key && bmp != null) h.img.setImageBitmap(bmp)
                    }
                }
            }
            h.cell.setOnClickListener { showDetails(entry) }
        }
    }

    // ---------------------------------------------------------------------------------
    // جزئیات و ثبت
    // ---------------------------------------------------------------------------------

    private fun showDetails(entry: AppIcons.Entry?) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(16), dp(20), dp(4))
        }
        val big = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        box.addView(big, LinearLayout.LayoutParams(dp(128), dp(128)))
        loadInto(big, entry, 384)

        fun line(text: String, size: Float, bold: Boolean = false, top: Int = 8) {
            if (text.isBlank()) return
            box.addView(
                TextView(this).apply {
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

        val builder = AlertDialog.Builder(this).setView(box)
        if (entry != null) {
            line(entry.title(), 15f, bold = true, top = 10)
            line(entry.category(), 11.5f, top = 2)
            line(entry.description(), 12.5f)
            if (entry.author.isNotBlank()) line(AppLang.t("سازنده: ${entry.author}", "By: ${entry.author}"), 11.5f, top = 6)
            line(AppLang.t(
                "آیکون برنامه در لانچر عوض می‌شود؛ ممکن است چند ثانیه طول بکشد و در بعضی گوشی‌ها برنامه یک بار بسته شود.",
                "The app icon in your launcher will change; this may take a few seconds and on some phones the app may close once."
            ), 11f, top = 10)
            val isCurrent = AppIcons.currentId(this) == entry.id
            if (!isCurrent) {
                builder.setPositiveButton(AppLang.t("استفاده به‌عنوان آیکون برنامه", "Use as app icon")) { _, _ -> choose(entry) }
            } else {
                line(AppLang.t("این آیکون هم‌اکنون فعال است.", "This icon is active now."), 12f, bold = true, top = 6)
            }
        } else {
            line(AppLang.t("آیکون پیش‌فرض برنامه", "Default app icon"), 15f, bold = true, top = 10)
            line(AppLang.t("آیکون اصلی و اولیهٔ برنامه.", "The app's original icon."), 12.5f)
            if (AppIcons.currentId(this) != null) {
                builder.setPositiveButton(AppLang.t("برگرداندن به آیکون پیش‌فرض", "Restore default icon")) { _, _ -> choose(null) }
            } else {
                line(AppLang.t("این آیکون هم‌اکنون فعال است.", "This icon is active now."), 12f, bold = true, top = 6)
            }
        }
        builder.setNegativeButton(AppLang.t("بستن", "Close"), null).showStyled(MenuTarget.APP_ICON)
    }

    private fun loadInto(view: ImageView, entry: AppIcons.Entry?, px: Int) {
        io.execute {
            val bmp: Bitmap? = AppIcons.thumb(this, entry, px)
            runOnUiThread { if (!isDestroyed && bmp != null) view.setImageBitmap(bmp) }
        }
    }

    private fun choose(entry: AppIcons.Entry?) {
        val ok = AppIcons.apply(this, entry)
        Toast.makeText(
            this,
            if (ok) AppLang.t("آیکون برنامه عوض شد؛ چند ثانیه بعد در لانچر دیده می‌شود.", "App icon changed; it will show in your launcher in a few seconds.")
            else AppLang.t("تغییر آیکون انجام نشد.", "Could not change the icon."),
            Toast.LENGTH_LONG
        ).show()
        adapter.notifyDataSetChanged()
    }

    private companion object {
        const val THUMB_PX = 160
    }
}
