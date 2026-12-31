package com.example.persianfontkeyboard.onboarding

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.graphics.ColorUtils
import androidx.core.widget.doAfterTextChanged
import com.example.persianfontkeyboard.MainMenuApply
import com.example.persianfontkeyboard.MenuTarget
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.ThemeManager
import com.example.persianfontkeyboard.AppLang

/**
 * «ویرایش تور اولیه»: فهرست همهٔ پیام‌های تور؛ با لمس هر پیام می‌توان عنوان و متنش را عوض کرد،
 * آن را خاموش/روشن کرد، شمارندهٔ نمایشش را صفر کرد و پیش‌نمایشش را دید. پیام تازه برای هر
 * آیتم منوی اصلی هم می‌توان ساخت. ویرایش‌ها جدا از فایل تور ذخیره می‌شوند، پس بروزرسانی
 * فایل آن‌ها را از بین نمی‌برد.
 */
class OnboardingEditActivity : AppCompatActivity() {

    companion object {
        const val KEY_ADD = "onboarding_add"
        private const val MAX_TEXT = OnboardingStore.MAX_TEXT
        private const val MAX_TITLE = 80
    }

    private lateinit var list: LinearLayout
    private var textStyle: OnboardingTextStyle.Style? = null
    private var query = ""

    private fun dp(v: Int) = OnboardingUi.dp(this, v)
    private fun themed(attr: Int, fallback: Int) = OnboardingUi.themed(this, attr, fallback)
    private fun accent() = themed(R.attr.appAccent, 0xFF6C4CF1.toInt())
    private fun surface() = themed(R.attr.appSurface, Color.WHITE)
    private fun textColor() = OnboardingTextStyle.color(textStyle, themed(R.attr.appText, 0xFF1B1B1F.toInt()))
    private fun subColor() = themed(R.attr.appSecondaryText, 0xFF6B6B76.toInt())

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(themed(R.attr.appBackground, Color.WHITE))
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setBackgroundColor(themed(R.attr.appToolbar, accent()))
        }
        bar.addView(
            ImageButton(this).apply {
                setImageResource(R.drawable.ic_back)
                setColorFilter(themed(R.attr.appToolbarText, android.graphics.Color.WHITE))
                setBackgroundResource(android.R.color.transparent)
                contentDescription = AppLang.t("بازگشت", "Back")
                setOnClickListener { finish() }
            },
            LinearLayout.LayoutParams(dp(34), dp(34))
        )
        bar.addView(
            TextView(this).apply {
                text = AppLang.t("ویرایش تور اولیه", "Edit the intro tour")
                setTextColor(themed(R.attr.appToolbarText, Color.WHITE))
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(8), 0, 0, 0)
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        bar.addView(
            TextView(this).apply {
                text = AppLang.t("＋ پیام تازه", "＋ New message")
                setTextColor(themed(R.attr.appToolbarText, Color.WHITE))
                textSize = 12.5f
                typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(10), dp(6), dp(10), dp(6))
                isClickable = true
                setOnClickListener {
                    OnboardingTour.onKey(this@OnboardingEditActivity, KEY_ADD)
                    addDialog()
                }
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        root.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val search = EditText(this).apply {
            hint = AppLang.t("جستجو در پیام‌ها…", "Search messages…")
            setSingleLine()
            textSize = 13f
            textDirection = AppLang.textDirection
            gravity = Gravity.START
            setTextColor(textColor())
            setHintTextColor(subColor())
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = OnboardingUi.rounded(
                this@OnboardingEditActivity, surface(), 14f,
                strokeColor = ColorUtils.setAlphaComponent(textColor(), 0x22), strokeDp = 1
            )
            doAfterTextChanged {
                query = it?.toString().orEmpty()
                renderList()
            }
        }
        root.addView(
            search,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { setMargins(dp(14), dp(10), dp(14), dp(2)) }
        )

        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = AppLang.layoutDirection
            setPadding(dp(14), dp(6), dp(14), dp(24))
        }
        val scroll = ScrollView(this)
        scroll.addView(list, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        MainMenuApply.attach(this, MenuTarget.ONBOARDING)
    }

    override fun onResume() {
        super.onResume()
        renderList()
    }

    // ------------------------------------------------------------ فهرست

    private fun label(text: String, sizeSp: Float, bold: Boolean = false, color: Int = textColor()): TextView =
        TextView(this).apply {
            this.text = text
            setTextColor(color)
            textDirection = AppLang.textDirection
            gravity = Gravity.START
            setLineSpacing(0f, 1.2f)
            OnboardingTextStyle.apply(this, textStyle, sizeSp, bold)
        }

    private fun rowParams(top: Int = 8) =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = dp(top) }

    private fun renderList() {
        if (!::list.isInitialized) return
        list.removeAllViews()
        textStyle = OnboardingTextStyle.load(this)
        val all = OnboardingStore.allEntries(this)
        val q = OnboardingStore.norm(query)
        val shown = all.filter {
            q.isEmpty() || OnboardingStore.norm(it.title + it.key + it.text).contains(q)
        }
        if (!OnboardingStore.isInstalled(this)) {
            list.addView(label(AppLang.t("فایل تور در دسترس نیست؛ از صفحهٔ «تور آموزشی اولیه» «دانلود تور از مخزن» را بزنید.", "The tour file isn't available; on the “Intro tour” page tap “Download tour from repository”."), 13f, color = subColor()), rowParams(14))
            return
        }
        list.addView(
            label(OnboardingUi.fa(shown.size) + AppLang.t(" پیام", " messages") + (if (q.isNotEmpty()) AppLang.t(" (نتیجهٔ جستجو)", " (search results)") else ""), 11.5f, color = subColor()),
            rowParams(4)
        )
        if (shown.isEmpty()) {
            list.addView(label(AppLang.t("پیامی پیدا نشد.", "No message found."), 13f, color = subColor()), rowParams(12))
            return
        }
        for (e in shown) list.addView(row(e))
    }

    private fun row(e: TourEntry): View {
        val ov = OnboardingSettings.override(this, e.key)
        val tags = ArrayList<String>()
        if (ov != null && ov.custom) tags.add(AppLang.t("➕ سفارشی", "➕ Custom")) else if (ov != null) tags.add(AppLang.t("✏️ ویرایش‌شده", "✏️ Edited"))
        if (OnboardingSettings.isKeyDisabled(this, e.key)) tags.add(AppLang.t("🚫 خاموش", "🚫 Off"))
        val n = OnboardingSettings.shownCount(this, e.key)
        if (n > 0) tags.add(AppLang.t("نمایش: ", "Shown: ") + OnboardingUi.fa(n))

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = OnboardingUi.rounded(
                this@OnboardingEditActivity, surface(), 14f,
                strokeColor = ColorUtils.setAlphaComponent(textColor(), 0x1A), strokeDp = 1
            )
            layoutParams = rowParams()
            alpha = if (OnboardingSettings.isKeyDisabled(this@OnboardingEditActivity, e.key)) 0.6f else 1f
            isClickable = true
            setOnClickListener { editDialog(e) }
        }
        box.addView(
            TextView(this).apply {
                text = e.icon.ifBlank { "💡" }
                textSize = 20f
                gravity = Gravity.CENTER
            },
            LinearLayout.LayoutParams(dp(30), ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(label(e.title, 14f, bold = true))
        val snippet = if (e.text.length > 80) e.text.take(80) + "…" else e.text
        col.addView(label(snippet, 11.5f, color = subColor()))
        if (tags.isNotEmpty()) col.addView(label(tags.joinToString("  •  "), 10.5f, color = accent()))
        box.addView(
            col,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(10) }
        )
        return box
    }

    // ------------------------------------------------------------ افزودن و ویرایش

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

    private fun showDialog(b: AlertDialog.Builder): AlertDialog {
        val d = b.create()
        MainMenuApply.show(d, MenuTarget.ONBOARDING)
        return d
    }

    /** انتخاب یک آیتم منوی اصلی که هنوز پیامی ندارد و ساخت پیام برایش. */
    private fun addDialog() {
        val titles = OnboardingStore.menuTitles(this)
        val have = OnboardingStore.allEntries(this).map { it.key }.toSet()
        val keys = titles.keys.filter { k -> k !in have }
        if (keys.isEmpty()) {
            toast(AppLang.t("برای همهٔ آیتم‌های منو پیام هست؛ پیام‌ها را از فهرست ویرایش کنید.", "Every menu item already has a message; edit the messages from the list."))
            return
        }
        val names = keys.map { k -> titles[k].orEmpty().ifEmpty { k } }.toTypedArray()
        showDialog(
            AlertDialog.Builder(this)
                .setTitle(AppLang.t("پیام برای کدام آیتم منو؟", "Which menu item is the message for?"))
                .setItems(names) { _, i -> editDialog(TourEntry(keys[i], names[i], "", "")) }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
        )
    }

    private fun editDialog(entry: TourEntry) {
        val key = entry.key
        val base = OnboardingStore.load(this)?.entries?.get(key)
        val ov = OnboardingSettings.override(this, key)

        val lay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = AppLang.layoutDirection
            setPadding(dp(20), dp(10), dp(20), dp(4))
        }
        val etTitle = EditText(this).apply {
            setText(entry.title)
            hint = AppLang.t("عنوان پیام", "Message title")
            setSingleLine()
            textDirection = AppLang.textDirection
            gravity = Gravity.START
            filters = arrayOf(InputFilter.LengthFilter(MAX_TITLE))
        }
        val etText = EditText(this).apply {
            setText(entry.text)
            hint = AppLang.t("متن پیام (کوتاه و روشن بنویسید)", "Message text (write it short and clear)")
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 4
            maxLines = 9
            textDirection = AppLang.textDirection
            gravity = Gravity.TOP or Gravity.START
            filters = arrayOf(InputFilter.LengthFilter(MAX_TEXT))
        }
        val sw = SwitchCompat(this).apply {
            text = AppLang.t("نمایش این پیام", "Show this message")
            isChecked = !OnboardingSettings.isKeyDisabled(this@OnboardingEditActivity, key)
        }
        lay.addView(etTitle, rowParams(0))
        lay.addView(etText, rowParams(6))
        lay.addView(sw, rowParams(8))
        lay.addView(
            label(
                AppLang.t("نام آیتم: ", "Item name: ") + key + AppLang.t("  •  نمایش‌های انجام‌شده: ", "  •  Times shown: ") +
                    OnboardingUi.fa(OnboardingSettings.shownCount(this, key)),
                10.5f, color = subColor()
            ).apply { setTextIsSelectable(true) },
            rowParams(8)
        )

        fun link(text: String, onClick: () -> Unit) {
            lay.addView(
                label(text, 12.5f, bold = true, color = accent()).apply {
                    paintFlags = paintFlags or Paint.UNDERLINE_TEXT_FLAG
                    setPadding(0, dp(6), 0, dp(6))
                    isClickable = true
                    setOnClickListener { onClick() }
                },
                rowParams(4)
            )
        }
        if (ov != null && base != null) {
            link(AppLang.t("↩️ بازگشت به متن فایل تور", "↩️ Back to the tour file's text")) {
                etTitle.setText(base.title)
                etText.setText(base.text)
            }
        }
        link(AppLang.t("🔁 صفر کردن شمارندهٔ نمایش این پیام", "🔁 Reset this message's display counter")) {
            OnboardingSettings.resetCount(this, key)
            toast(AppLang.t("شمارنده صفر شد.", "Counter reset."))
        }
        if (ov != null && ov.custom) {
            link(AppLang.t("🗑️ حذف این پیام سفارشی", "🗑️ Delete this custom message")) {
                OnboardingSettings.clearOverride(this, key)
                OnboardingSettings.setKeyDisabled(this, key, false)
                renderList()
                toast(AppLang.t("پیام حذف شد.", "Message deleted."))
            }
        }

        val scroll = ScrollView(this)
        scroll.addView(lay, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val d = showDialog(
            AlertDialog.Builder(this)
                .setTitle(AppLang.t("ویرایش پیام", "Edit message"))
                .setView(scroll)
                .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                    save(key, etTitle.text.toString().trim(), etText.text.toString().trim(), base, sw.isChecked)
                }
                .setNeutralButton(AppLang.t("پیش‌نمایش", "Preview"), null)
                .setNegativeButton(AppLang.t("بستن", "Close"), null)
        )
        // پیش‌نمایش پنجره را نمی‌بندد
        d.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener {
            val t = etTitle.text.toString().trim().ifEmpty { OnboardingStore.titleOfKey(this, key) }
            val x = etText.text.toString().trim()
            if (x.isEmpty()) {
                toast(AppLang.t("ابتدا متن پیام را بنویسید.", "First write the message text."))
            } else {
                OnboardingTour.preview(this, TourEntry(key, t, x, entry.icon))
            }
        }
    }

    private fun save(key: String, title: String, text: String, base: TourEntry?, enabled: Boolean) {
        OnboardingSettings.setKeyDisabled(this, key, !enabled)
        if (base != null) {
            val sameText = text.isEmpty() || text == base.text
            val sameTitle = title.isEmpty() || title == base.title
            if (sameText && sameTitle) {
                OnboardingSettings.clearOverride(this, key)
            } else {
                OnboardingSettings.setOverride(this, key, TourOverride(title, text, false))
            }
        } else {
            if (text.isEmpty()) {
                OnboardingSettings.clearOverride(this, key)
                toast(AppLang.t("پیام خالی ذخیره نمی‌شود.", "An empty message can't be saved."))
            } else {
                OnboardingSettings.setOverride(
                    this, key,
                    TourOverride(title.ifEmpty { OnboardingStore.titleOfKey(this, key) }, text, true)
                )
            }
        }
        renderList()
    }
}
