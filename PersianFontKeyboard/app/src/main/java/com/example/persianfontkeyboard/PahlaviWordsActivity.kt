package com.example.persianfontkeyboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

/**
 * جدول ۱۰۰ واژهٔ پهلوی (پارسی میانه) در چهار دبیره: پهلوی کتابی، مانوی، پارتی سنگ‌نبشته‌ای و
 * پهلوی سنگ‌نبشته‌ای. برای هر واژه این‌ها دیده می‌شود:
 *  - آوانویسی (transcription) لاتین، مثل mādar
 *  - واج‌نویسی (phonemic) میان دو خط مورب، مثل /maːdar/
 *  - معنی فارسی
 *  - شکل واژه در هر چهار دبیره و زیرِ هر کدام نویسه‌گردانی همان دبیره (مثلاً mʾdr)
 *
 * لمس هر کارت همهٔ شکل‌های آن واژه را کپی می‌کند؛ «کپی کل جدول» همهٔ واژه‌های نمایش‌داده‌شده را
 * به‌صورت جدول متنی (جداشده با Tab، آمادهٔ چسباندن در اکسل) کپی می‌کند.
 * داده‌ها از [CommonWordsPahlavi] می‌آیند و شکل دبیره‌ها را همان [ScriptConverter] می‌سازد.
 */
class PahlaviWordsActivity : AppCompatActivity() {

    private val entries = CommonWordsPahlavi.ENTRIES
    private val scripts = CommonWordsPahlavi.SCRIPTS

    private var glyphTypeface: Typeface = Typeface.DEFAULT
    private var query = ""
    private lateinit var countView: TextView
    private val cards = CardAdapter()

    /** شکل هر واژه در هر دبیره: rendered[واژه][دبیره]؛ یک‌بار ساخته می‌شود. */
    private val rendered: List<List<String>> by lazy {
        entries.map { e -> scripts.map { s -> e.glyphs(s) } }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun color(attr: Int): Int = ThemeManager.themeColor(this, attr)
    private fun textColor(): Int = TextColorManager.getColor(this)

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        glyphTypeface = AncientGlyphs.baseTypeface(this) ?: Typeface.DEFAULT

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(color(R.attr.appBackground))
        }

        // ----- نوار بالا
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
                text = AppLang.t("۱۰۰ واژهٔ پهلوی در چهار دبیره", "100 Pahlavi words in four scripts")
                setTextColor(color(R.attr.appToolbarText))
                textSize = 13f
                setTypeface(Typeface.DEFAULT_BOLD)
                setPadding(dp(8), 0, 0, 0)
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        root.addView(
            bar,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        // ----- راهنما
        root.addView(
            TextView(this).apply {
                text = AppLang.t("آوانویسی: خوانش لاتین واژه. واج‌نویسی: واج‌ها میان دو خط مورب (IPA). ", "Transcription: the Latin reading of the word. Phonemic spelling: phonemes between two slashes (IPA). ") +
                    AppLang.t("زیر هر دبیره، نویسه‌گردانی همان دبیره آمده است. در پارتی و پهلوی سنگ‌نبشته‌ای همان واژهٔ ", "Under each script is the transliteration of that script. In Parthian and Inscriptional Pahlavi the same Middle Persian word ") +
                    AppLang.t("پارسی میانه با حرف‌های آن دبیره نوشته شده و املای هر چهار دبیره آموزشی و تقریبی است.", "is written with the letters of that script, and the spelling of all four scripts is instructional and approximate.")
                textSize = 10.5f
                setTextColor(color(R.attr.appSecondaryText))
                textDirection = AppLang.textDirection
                setPadding(dp(12), dp(8), dp(12), 0)
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        // ----- جستجو
        val search = EditText(this).apply {
            hint = AppLang.t("جستجو (آوانویسی، واج‌نویسی، معنی یا واژهٔ دبیره)", "Search (transcription, phonemic spelling, meaning or script word)")
            textDirection = AppLang.textDirection
            textSize = 14f
            maxLines = 1
            isSingleLine = true
            setTextColor(textColor())
            setBackgroundColor(color(R.attr.appSurface))
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        root.addView(
            search,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { setMargins(dp(10), dp(8), dp(10), dp(4)) }
        )

        // ----- دکمه‌ها و شمارنده
        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), 0, dp(10), dp(4))
        }
        btnRow.addView(
            Button(this).apply {
                text = AppLang.t("کپی کل جدول", "Copy the whole table")
                textSize = 12f
                setTextColor(color(R.attr.appOnAccent))
                backgroundTintList = ColorStateList.valueOf(color(R.attr.appAccent))
                setOnClickListener { copyTable() }
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        countView = TextView(this).apply {
            textSize = 12f
            setTextColor(color(R.attr.appSecondaryText))
            textDirection = AppLang.textDirection
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
            setPadding(dp(10), 0, 0, 0)
        }
        btnRow.addView(countView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(
            btnRow,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        // ----- فهرست کارت‌ها
        val list = ListView(this).apply {
            // فاصلهٔ شفاف میان کارت‌ها
            divider = ColorDrawable(Color.TRANSPARENT)
            dividerHeight = dp(6)
            setPadding(dp(10), dp(4), dp(10), dp(16))
            clipToPadding = false
            adapter = cards
            setOnItemClickListener { _, _, position, _ ->
                val index = cards.shown.getOrNull(position) ?: return@setOnItemClickListener
                copy(cardText(index), AppLang.t("شکل‌های واژه", "Word forms"))
            }
        }
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString().orEmpty()
                applyFilter()
            }
        })
        applyFilter()
    }

    // ---------------------------------------------------------------------------------
    // فیلتر و کپی
    // ---------------------------------------------------------------------------------

    private fun applyFilter() {
        val raw = query.trim()
        val q = raw.lowercase()
        cards.shown = entries.indices.filter { i ->
            if (q.isEmpty()) {
                true
            } else {
                val e = entries[i]
                e.latin.lowercase().contains(q) ||
                    e.phonemic.lowercase().contains(q) ||
                    e.meaning.contains(raw) || CommonWordsEnglish.show(e.meaning).contains(raw) ||
                    scripts.indices.any { j ->
                        e.inputFor(scripts[j]).lowercase().contains(q) || rendered[i][j].contains(raw)
                    }
            }
        }
        cards.notifyDataSetChanged()
        countView.text = AppLang.t("${cards.shown.size} واژه از ${entries.size}", "${cards.shown.size} words of ${entries.size}")
    }

    private fun copy(text: String, what: String) {
        (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager)
            .setPrimaryClip(ClipData.newPlainText("dabireh", text))
        Toast.makeText(this, AppLang.t("$what کپی شد", "$what copied"), Toast.LENGTH_SHORT).show()
    }

    /** متن یک کارت: آوانویسی، واج‌نویسی، معنی و شکل واژه در هر چهار دبیره. */
    private fun cardText(index: Int): String {
        val e = entries[index]
        val sb = StringBuilder()
        sb.append(e.latin).append("  ").append(e.phonemic).append("  —  ").append(CommonWordsEnglish.show(e.meaning))
        for ((j, script) in scripts.withIndex()) {
            sb.append('\n').append(script.title).append(": ").append(rendered[index][j])
                .append("  (").append(e.inputFor(script)).append(")")
        }
        return sb.toString()
    }

    /** جدول متنی با ستون‌های جداشده با Tab برای همهٔ واژه‌های نمایش‌داده‌شده. */
    private fun copyTable() {
        if (cards.shown.isEmpty()) {
            Toast.makeText(this, AppLang.t("واژه‌ای برای کپی نیست", "There is no word to copy"), Toast.LENGTH_SHORT).show()
            return
        }
        val sb = StringBuilder()
        sb.append(AppLang.t("#\tآوانویسی\tواج‌نویسی\tمعنی", "#\tTranscription\tPhonemic\tMeaning\n"))
        for (script in scripts) sb.append('\t').append(script.title).append('\t').append(AppLang.t("نویسه‌گردانی ", "Transliteration ")).append(script.title)
        for (i in cards.shown) {
            val e = entries[i]
            sb.append('\n').append(i + 1).append('\t').append(e.latin).append('\t')
                .append(e.phonemic).append('\t').append(CommonWordsEnglish.show(e.meaning))
            for ((j, script) in scripts.withIndex()) {
                sb.append('\t').append(rendered[i][j]).append('\t').append(e.inputFor(script))
            }
        }
        copy(sb.toString(), AppLang.t("جدول ${cards.shown.size} واژه", "Table of ${cards.shown.size} words"))
    }

    // ---------------------------------------------------------------------------------
    // کارت هر واژه
    // ---------------------------------------------------------------------------------

    private class Holder(
        val root: LinearLayout,
        val number: TextView,
        val latin: TextView,
        val phonemic: TextView,
        val meaning: TextView,
        val glyphs: List<TextView>,
        val translits: List<TextView>
    )

    private fun buildCard(): Holder {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(color(R.attr.appSurface))
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        val number = TextView(this).apply {
            textSize = 11f
            typeface = Typeface.DEFAULT
            setTextColor(color(R.attr.appSecondaryText))
            setPadding(0, 0, dp(8), 0)
        }
        val latin = TextView(this).apply {
            textSize = 17f
            setTypeface(Typeface.DEFAULT_BOLD)
            setTextColor(textColor())
            textDirection = View.TEXT_DIRECTION_LTR
        }
        val phonemic = TextView(this).apply {
            textSize = 13f
            typeface = Typeface.DEFAULT
            setTextColor(color(R.attr.appSecondaryText))
            textDirection = View.TEXT_DIRECTION_LTR
            setPadding(dp(8), 0, 0, 0)
        }
        head.addView(number)
        head.addView(latin)
        head.addView(phonemic)
        root.addView(
            head,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        val meaning = TextView(this).apply {
            textSize = 12f
            setTextColor(color(R.attr.appSecondaryText))
            textDirection = AppLang.textDirection
            gravity = Gravity.START
        }
        root.addView(
            meaning,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        val glyphs = ArrayList<TextView>()
        val translits = ArrayList<TextView>()
        for (script in scripts) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_LTR
            }
            val translit = TextView(this).apply {
                textSize = 11f
                typeface = Typeface.DEFAULT
                setTextColor(color(R.attr.appSecondaryText))
                textDirection = View.TEXT_DIRECTION_LTR
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
            }
            val glyph = TextView(this).apply {
                typeface = glyphTypeface
                textSize = 28f
                setTextColor(textColor())
                gravity = Gravity.CENTER
                textDirection = if (script.rtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
            }
            val label = TextView(this).apply {
                text = script.title
                textSize = 10.5f
                setTextColor(color(R.attr.appSecondaryText))
                textDirection = AppLang.textDirection
                gravity = Gravity.CENTER_VERTICAL or Gravity.END
            }
            row.addView(translit, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f))
            row.addView(glyph, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.6f))
            row.addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.1f))
            root.addView(
                row,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { topMargin = dp(2) }
            )
            glyphs.add(glyph)
            translits.add(translit)
        }
        return Holder(root, number, latin, phonemic, meaning, glyphs, translits)
    }

    private fun bind(h: Holder, index: Int) {
        val e = entries[index]
        h.number.text = "${index + 1}"
        h.latin.text = e.latin
        h.phonemic.text = e.phonemic
        h.meaning.text = CommonWordsEnglish.show(e.meaning)
        for ((j, script) in scripts.withIndex()) {
            val g = rendered[index][j]
            h.glyphs[j].text = if (g.isBlank()) "—" else AncientGlyphs.style(this, g) { false }
            h.translits[j].text = e.inputFor(script)
        }
    }

    private inner class CardAdapter : BaseAdapter() {
        var shown: List<Int> = emptyList()

        override fun getCount(): Int = shown.size
        override fun getItem(position: Int): Any = shown[position]
        override fun getItemId(position: Int): Long = shown[position].toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val holder: Holder
            val card: View
            if (convertView == null) {
                holder = buildCard()
                card = holder.root
                card.tag = holder
            } else {
                card = convertView
                holder = convertView.tag as Holder
            }
            bind(holder, shown[position])
            return card
        }
    }
}
