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

class WordAdapter(
    private val glyph: Typeface,
    private val onClick: (WordEntity) -> Unit
) : RecyclerView.Adapter<WordAdapter.VH>() {

    private var items: List<WordEntity> = emptyList()
    var showEnglish = true
    var showPhonetic = true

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

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val ctx = parent.context
        val density = ctx.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        val text = TextColorManager.getColor(ctx)
        val secondary = ThemeManager.themeColor(ctx, R.attr.appSecondaryText)

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(ThemeManager.themeColor(ctx, R.attr.appSurface))
                cornerRadius = dp(12).toFloat()
            }
            setPadding(dp(14), dp(10), dp(14), dp(10))
            layoutParams = RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp(4), 0, dp(4)) }
        }
        val term = TextView(ctx).apply {
            typeface = glyph
            textSize = 26f
            setTextColor(text)
            gravity = Gravity.START
        }
        val farsi = TextView(ctx).apply {
            textSize = 15f
            setTextColor(text)
            setTypeface(Typeface.DEFAULT_BOLD)
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG_RTL
        }
        val extra = TextView(ctx).apply {
            textSize = 12.5f
            setTextColor(secondary)
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG_RTL
        }
        val meta = TextView(ctx).apply {
            textSize = 11f
            setTextColor(secondary)
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG_RTL
        }
        card.addView(term, LinearLayout.LayoutParams(-1, -2))
        card.addView(farsi, LinearLayout.LayoutParams(-1, -2))
        card.addView(extra, LinearLayout.LayoutParams(-1, -2))
        card.addView(meta, LinearLayout.LayoutParams(-1, -2))
        return VH(card, term, farsi, extra, meta)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val w = items[position]
        holder.term.text = w.term
        holder.term.textDirection =
            if (WordFormat.isRtl(w)) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
        holder.farsi.text = w.farsi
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

        holder.card.setOnClickListener { onClick(w) }
    }

    override fun getItemCount(): Int = items.size
}
