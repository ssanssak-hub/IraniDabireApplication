package com.example.persianfontkeyboard.dictionary

import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.TextColorManager
import com.example.persianfontkeyboard.ThemeManager

/** سه حالت نمایش: 0 = کارتی، 1 = لیستی (فشرده)، 2 = جدولی. */
class WordAdapter(
    private val glyph: Typeface,
    private val onClick: (WordEntity) -> Unit
) : RecyclerView.Adapter<WordAdapter.VH>() {

    companion object {
        const val MODE_CARD = 0
        const val MODE_LIST = 1
        const val MODE_TABLE = 2
    }

    private var items: List<WordEntity> = emptyList()
    var showEnglish = true
    var showPhonetic = true
    var mode = MODE_CARD

    /** شناسهٔ دیکشنری ← کلید فونت پیش‌فرض آن (از ویزارد ساخت دیکشنری). */
    var dictFonts: Map<String, String> = emptyMap()

    fun submit(list: List<WordEntity>) {
        items = list
        notifyDataSetChanged()
    }

    class VH(
        val card: LinearLayout,
        val term: TextView,
        val farsi: TextView,
        val extra: TextView,
        val meta: TextView
    ) : RecyclerView.ViewHolder(card)

    override fun getItemViewType(position: Int): Int = mode

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val ctx = parent.context
        val density = ctx.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        val text = TextColorManager.getColor(ctx)
        val secondary = ThemeManager.themeColor(ctx, R.attr.appSecondaryText)
        val surface = ThemeManager.themeColor(ctx, R.attr.appSurface)

        fun tv(size: Float, color: Int, bold: Boolean = false) = TextView(ctx).apply {
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(Typeface.DEFAULT_BOLD)
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG_RTL
        }

        val lp = RecyclerView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )

        when (viewType) {
            MODE_LIST -> {
                val row = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = GradientDrawable().apply { setColor(surface); cornerRadius = dp(8).toFloat() }
                    setPadding(dp(12), dp(6), dp(12), dp(6))
                    layoutParams = lp.apply { setMargins(0, dp(2), 0, dp(2)) }
                }
                val term = tv(20f, text).apply { typeface = glyph }
                val farsi = tv(14f, text, true)
                val extra = tv(11.5f, secondary)
                val meta = tv(10f, secondary)
                row.addView(term, LinearLayout.LayoutParams(dp(84), -2))
                row.addView(farsi, LinearLayout.LayoutParams(0, -2, 1f))
                row.addView(extra, LinearLayout.LayoutParams(-2, -2))
                return VH(row, term, farsi, extra, meta)
            }
            MODE_TABLE -> {
                val row = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutParams = lp
                }
                fun cell(t: TextView, weight: Float) {
                    t.gravity = Gravity.CENTER
                    t.setPadding(dp(4), dp(8), dp(4), dp(8))
                    t.background = GradientDrawable().apply { setStroke(dp(1), secondary); setColor(surface) }
                    row.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight))
                }
                val term = tv(18f, text).apply { typeface = glyph }
                val extra = tv(12f, text)       // آوانگاری
                val farsi = tv(13f, text, true)
                val meta = tv(12f, text)        // انگلیسی
                cell(term, 1.2f); cell(extra, 1f); cell(farsi, 1.6f); cell(meta, 1.2f)
                return VH(row, term, farsi, extra, meta)
            }
            else -> {
                val card = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    background = GradientDrawable().apply { setColor(surface); cornerRadius = dp(12).toFloat() }
                    setPadding(dp(14), dp(10), dp(14), dp(10))
                    layoutParams = lp.apply { setMargins(0, dp(4), 0, dp(4)) }
                }
                val term = tv(26f, text).apply { typeface = glyph; gravity = Gravity.START }
                val farsi = tv(15f, text, true)
                val extra = tv(12.5f, secondary)
                val meta = tv(11f, secondary)
                card.addView(term, LinearLayout.LayoutParams(-1, -2))
                card.addView(farsi, LinearLayout.LayoutParams(-1, -2))
                card.addView(extra, LinearLayout.LayoutParams(-1, -2))
                card.addView(meta, LinearLayout.LayoutParams(-1, -2))
                return VH(card, term, farsi, extra, meta)
            }
        }
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val w = items[position]
        val dir = if (WordFormat.isRtl(w)) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
        holder.term.text = w.term
        holder.term.textDirection = dir
        holder.term.typeface = FontResolver.forWord(holder.itemView.context, w, dictFonts[w.dictionaryId], glyph)
        holder.farsi.text = w.farsi

        when (holder.itemViewType) {
            MODE_LIST -> {
                holder.extra.text = if (showPhonetic) w.phonetic else ""
            }
            MODE_TABLE -> {
                holder.extra.text = if (showPhonetic) w.phonetic else ""
                holder.meta.text = if (showEnglish) w.english else ""
            }
            else -> {
                holder.farsi.visibility = if (w.farsi.isBlank()) View.GONE else View.VISIBLE
                val parts = ArrayList<String>()
                if (showPhonetic && w.phonetic.isNotBlank()) parts.add(w.phonetic)
                if (showEnglish && w.english.isNotBlank()) parts.add(w.english)
                holder.extra.text = parts.joinToString("  ·  ")
                holder.extra.visibility = if (parts.isEmpty()) View.GONE else View.VISIBLE
                val meta = listOf(LanguageCatalog.displayName(w.language), w.script, w.partOfSpeech)
                    .filter { it.isNotBlank() }.joinToString("  ·  ")
                holder.meta.text = meta
                holder.meta.visibility = if (meta.isEmpty()) View.GONE else View.VISIBLE
            }
        }
        holder.card.setOnClickListener { onClick(w) }
    }

    override fun getItemCount(): Int = items.size
}
