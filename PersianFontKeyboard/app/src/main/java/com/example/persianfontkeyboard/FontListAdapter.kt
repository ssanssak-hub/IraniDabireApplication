package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Typeface
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageButton
import android.widget.RadioButton
import android.widget.TextView

/** یک ردیف در فهرست فونت‌ها: یا عنوان بخش، یا یک فونت. */
sealed class FontRow {
    data class Header(val title: String) : FontRow()
    data class Item(val file: String, val custom: Boolean, val downloaded: Boolean = false) : FontRow()
}

/**
 * هر ردیف، اسم فونت و یک متن نمونه را با خود همان فونت نشان می‌دهد تا کاربر قبل از انتخاب،
 * شکل واقعی فونت را ببیند. برای فونت‌های کاربر دکمهٔ حذف هم نمایش داده می‌شود.
 */
class FontListAdapter(
    private val context: Context,
    private var rows: List<FontRow>,
    private var selectedFile: String,
    private val onDelete: (String) -> Unit,
    private val onUpdate: (String) -> Unit = {}
) : BaseAdapter() {

    private val typefaceCache = HashMap<String, Typeface>()

    fun submit(newRows: List<FontRow>, selected: String) {
        rows = newRows
        selectedFile = selected
        typefaceCache.clear()
        notifyDataSetChanged()
    }

    fun setSelected(file: String) {
        selectedFile = file
        notifyDataSetChanged()
    }

    override fun getCount(): Int = rows.size
    override fun getItem(position: Int): Any = rows[position]
    override fun getItemId(position: Int): Long = position.toLong()
    override fun getViewTypeCount(): Int = 2
    override fun getItemViewType(position: Int): Int = if (rows[position] is FontRow.Header) 0 else 1
    override fun isEnabled(position: Int): Boolean = rows[position] is FontRow.Item

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        return when (val row = rows[position]) {
            is FontRow.Header -> headerView(row, convertView)
            is FontRow.Item -> itemView(row, convertView, parent)
        }
    }

    private fun headerView(row: FontRow.Header, convertView: View?): View {
        val tv = (convertView as? TextView) ?: TextView(context).apply {
            textSize = 12f
            setPadding(24, 18, 24, 6)
            setTypeface(null, Typeface.BOLD)
            textDirection = AppLang.textDirection
        }
        tv.text = row.title
        return tv
    }

    private fun itemView(row: FontRow.Item, convertView: View?, parent: ViewGroup): View {
        val view = convertView ?: LayoutInflater.from(context).inflate(R.layout.item_font_choice, parent, false)
        val nameText = view.findViewById<TextView>(R.id.fontNameText)
        val sampleText = view.findViewById<TextView>(R.id.fontSampleText)
        val badge = view.findViewById<TextView>(R.id.fontBadge)
        val radio = view.findViewById<RadioButton>(R.id.radioSelected)
        val delete = view.findViewById<ImageButton>(R.id.btnDeleteFont)
        val update = view.findViewById<ImageButton>(R.id.btnUpdateFont)

        val tf = typefaceCache.getOrPut(row.file) { FontManager.createTypeface(context, row.file) }
        nameText.text = FontManager.displayName(row.file)
        nameText.typeface = tf
        sampleText.text = AppLang.t("نمونه متن ۱۲۳ — Sample Abc", "Sample text 123 — Sample Abc")
        sampleText.typeface = tf
        badge.text = when {
            row.custom -> AppLang.t("فونت من", "My font")
            row.downloaded -> AppLang.t("دانلودشده 🔒", "Downloaded 🔒")
            FontManager.hasUpdatedBundledVersion(context, row.file) -> AppLang.t("همراه برنامه (به‌روز)", "Bundled with the app (updated)")
            else -> AppLang.t("همراه برنامه", "Bundled with the app")
        }
        radio.isChecked = (row.file == selectedFile)

        // بررسی/نصب نسخهٔ جدید: برای فونت‌های همراه برنامه و دانلودشده (نه فونت‌هایی که کاربر از گوشی آورده)
        if (row.custom) {
            update.visibility = View.GONE
            update.setOnClickListener(null)
        } else {
            update.visibility = View.VISIBLE
            update.setColorFilter(
                if (FontUpdateManager.hasUpdate(context, row.file)) android.graphics.Color.parseColor("#EF6C00")
                else ThemeManager.themeColor(context, R.attr.appSecondaryText)
            )
            update.setOnClickListener { onUpdate(row.file) }
        }

        if (row.custom || row.downloaded) {
            delete.visibility = View.VISIBLE
            delete.setOnClickListener { onDelete(row.file) }
        } else {
            delete.visibility = View.GONE
            delete.setOnClickListener(null)
        }
        return view
    }
}
