package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.physical.showPersian
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Typeface
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

/**
 * پنجرهٔ «واژگان کاربردی و معروف»: برای دبیرهٔ انتخاب‌شده فهرست واژه‌ها را با شکل لاتین (بخش لاتین)
 * و شکل دبیرهٔ مقصد (بخش دبیره) نشان می‌دهد. شکل دبیره با همان منطق تبدیل صفحه ساخته می‌شود.
 *
 * - لمس واژه: درج در کادر ورودی صفحهٔ تبدیل
 * - نگه‌داشتن واژه: کپی شکل دبیره
 * - ستاره: علاقه‌مندی (ذخیره برای هر دبیره)
 * - جستجو (آوانویسی، واج‌نویسی، معنی)، فیلتر علاقه‌مندی‌ها و آزمون واژگان
 * - برای چهار دبیرهٔ پهلوی: دکمهٔ «جدول ۱۰۰ واژه در چهار دبیره» ([PahlaviWordsActivity])
 */
class CommonWordsDialog(
    private val activity: AppCompatActivity,
    private val script: AncientScript,
    private val typeface: Typeface,
    private val covers: (Int) -> Boolean,
    private val onInsert: (String) -> Unit
) {

    private val all: List<CommonWord> = CommonWords.forScript(script)

    // شکل دبیرهٔ هر واژه یک‌بار ساخته می‌شود
    private val rendered: Map<String, String> = all.associate { it.key to it.converted() }

    private val adapter = WordAdapter()
    private var query = ""
    private var onlyFavorites = false

    private lateinit var hint: TextView
    private lateinit var emptyView: TextView
    private lateinit var favButton: Button

    fun show() {
        val view = LayoutInflater.from(activity).inflate(R.layout.dialog_common_words, null)
        val list = view.findViewById<ListView>(R.id.wordsList)
        val search = view.findViewById<EditText>(R.id.wordsSearch)
        hint = view.findViewById(R.id.wordsHint)
        emptyView = view.findViewById(R.id.wordsEmpty)
        favButton = view.findViewById(R.id.btnWordsFavorites)
        val quizButton = view.findViewById<Button>(R.id.btnWordsQuiz)
        // پهلوی کتابی، مانوی، پارتی و پهلوی سنگ‌نبشته‌ای: جدول ۱۰۰ واژه در هر چهار دبیره
        val fourButton = view.findViewById<Button>(R.id.btnWordsFourScripts)
        if (CommonWordsPahlavi.supports(script)) {
            fourButton.visibility = View.VISIBLE
            fourButton.setOnClickListener {
                activity.startActivity(
                    android.content.Intent(activity, PahlaviWordsActivity::class.java)
                )
            }
        }

        list.layoutParams = list.layoutParams.apply {
            height = (activity.resources.displayMetrics.heightPixels * 0.45f).toInt().coerceAtLeast(dp(220))
        }
        list.adapter = adapter

        list.setOnItemClickListener { _, _, position, _ ->
            val word = adapter.items.getOrNull(position) ?: return@setOnItemClickListener
            onInsert(word.input)
            Toast.makeText(activity, AppLang.t("درج شد: ${word.latin}", "Inserted: ${word.latin}"), Toast.LENGTH_SHORT).show()
        }
        list.setOnItemLongClickListener { _, _, position, _ ->
            val word = adapter.items.getOrNull(position) ?: return@setOnItemLongClickListener true
            val text = rendered[word.key].orEmpty()
            if (text.isNotBlank()) {
                val clip = ClipData.newPlainText("dabireh", text)
                (activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(clip)
                Toast.makeText(activity, AppLang.t("شکل دبیره کپی شد", "Script form copied"), Toast.LENGTH_SHORT).show()
            }
            true
        }

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString().orEmpty()
                refresh()
            }
        })

        favButton.setOnClickListener {
            onlyFavorites = !onlyFavorites
            favButton.text = if (onlyFavorites) AppLang.t("★ نمایش همهٔ واژه‌ها", "★ Show all words") else AppLang.t("☆ فقط علاقه‌مندی‌ها", "☆ Favorites only")
            refresh()
        }
        quizButton.setOnClickListener { startQuiz() }

        refresh()

        AlertDialog.Builder(activity)
            .setTitle(AppLang.t("واژگان کاربردی و معروف — ${script.title}", "Common and famous words — ${script.title}"))
            .setView(view)
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .showPersian()
    }

    private fun refresh() {
        val favs = WordFavorites.get(activity, script)
        val q = query.trim().lowercase()
        adapter.favs = favs
        adapter.items = all.filter { w ->
            (!onlyFavorites || favs.contains(w.key)) &&
                (q.isEmpty() ||
                    w.latin.lowercase().contains(q) ||
                    w.phonemic.lowercase().contains(q) ||
                    w.input.lowercase().contains(q) ||
                    w.meaning.contains(q) || w.localMeaning.contains(q) ||
                    rendered[w.key].orEmpty().contains(query.trim()))
        }
        adapter.notifyDataSetChanged()
        hint.visibility = if (adapter.items.isEmpty()) View.GONE else View.VISIBLE
        emptyView.text = if (onlyFavorites && q.isEmpty()) {
            AppLang.t("هنوز واژه‌ای را ستاره‌دار نکرده‌اید", "You haven't starred any word yet")
        } else {
            AppLang.t("واژه‌ای پیدا نشد", "No word found")
        }
        emptyView.visibility = if (adapter.items.isEmpty()) View.VISIBLE else View.GONE
    }

    // ---------------------------------------------------------------------------------
    // آزمون: شکل دبیره نشان داده می‌شود، کاربر معادل لاتین را از بین چهار گزینه انتخاب می‌کند
    // ---------------------------------------------------------------------------------

    private fun startQuiz() {
        if (all.distinctBy { it.latin }.size < 4) {
            Toast.makeText(activity, AppLang.t("برای آزمون واژه‌های کافی نیست", "There aren't enough words for the quiz"), Toast.LENGTH_SHORT).show()
            return
        }
        quizRound(asked = 0, score = 0, total = 10)
    }

    private fun quizRound(asked: Int, score: Int, total: Int) {
        if (asked >= total) {
            AlertDialog.Builder(activity)
                .setTitle(AppLang.t("نتیجهٔ آزمون", "Quiz result"))
                .setMessage(AppLang.t("$score پاسخ درست از $total", "$score correct answers out of $total"))
                .setPositiveButton(AppLang.t("دوباره", "Again")) { _, _ -> quizRound(0, 0, total) }
                .setNegativeButton(AppLang.t("بستن", "Close"), null)
                .showPersian()
            return
        }

        val pool = all.distinctBy { it.latin }
        val correct = pool.random()
        val options = (pool.filter { it.latin != correct.latin }.shuffled().take(3) + correct).shuffled()

        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        box.addView(TextView(activity).apply {
            text = AppLang.t("این واژه به لاتین کدام است؟", "Which of these is the Latin form of this word?")
            gravity = Gravity.CENTER
            textSize = 12f
            textDirection = AppLang.textDirection
            setTextColor(themeColor(R.attr.appSecondaryText, 0xFF888888.toInt()))
        })
        box.addView(TextView(activity).apply {
            this.typeface = this@CommonWordsDialog.typeface
            text = AncientGlyphs.style(activity, rendered[correct.key].orEmpty(), covers)
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 40f)
            textDirection = if (script.rtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
            setTextColor(TextColorManager.getColor(activity))
            setPadding(0, dp(10), 0, dp(10))
        })

        val dialog = AlertDialog.Builder(activity)
            .setTitle(AppLang.t("آزمون واژگان (${asked + 1}/$total)", "Word quiz (${asked + 1}/$total)"))
            .setView(box)
            .setNegativeButton(AppLang.t("پایان", "End"), null)
            .create()

        options.forEach { option ->
            val button = Button(activity).apply {
                text = option.latin
                isAllCaps = false
                textSize = 14f
                setOnClickListener {
                    val ok = option.latin == correct.latin
                    Toast.makeText(
                        activity,
                        if (ok) AppLang.t("درست ✅ — ${correct.localMeaning}", "Correct ✅ — ${correct.localMeaning}") else AppLang.t("نادرست ❌ — پاسخ: ${correct.latin} (${correct.localMeaning})", "Wrong ❌ — answer: ${correct.latin} (${correct.localMeaning})"),
                        Toast.LENGTH_SHORT
                    ).show()
                    dialog.dismiss()
                    quizRound(asked + 1, score + if (ok) 1 else 0, total)
                }
            }
            box.addView(
                button,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(6) }
            )
        }
        dialog.showPersian()
    }

    // ---------------------------------------------------------------------------------
    // کمکی‌ها
    // ---------------------------------------------------------------------------------

    private fun dp(value: Int): Int = (value * activity.resources.displayMetrics.density).toInt()

    private fun themeColor(attr: Int, fallback: Int): Int {
        val tv = TypedValue()
        return if (activity.theme.resolveAttribute(attr, tv, true)) tv.data else fallback
    }

    private inner class WordAdapter : BaseAdapter() {
        var items: List<CommonWord> = emptyList()
        var favs: Set<String> = emptySet()

        override fun getCount(): Int = items.size
        override fun getItem(position: Int): CommonWord = items[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val row = convertView
                ?: LayoutInflater.from(activity).inflate(R.layout.item_common_word, parent, false)
            val word = items[position]

            row.findViewById<TextView>(R.id.wordLatin).text = word.latin
            row.findViewById<TextView>(R.id.wordPhonemic).apply {
                text = word.phonemic
                visibility = if (word.phonemic.isEmpty()) View.GONE else View.VISIBLE
            }
            row.findViewById<TextView>(R.id.wordMeaning).text = word.localMeaning

            val scriptView = row.findViewById<TextView>(R.id.wordScript)
            scriptView.typeface = typeface
            scriptView.setTextSize(
                TypedValue.COMPLEX_UNIT_SP,
                TextSizeManager.get(activity).coerceIn(18f, 30f)
            )
            scriptView.setTextColor(TextColorManager.getColor(activity))
            scriptView.textDirection = if (script.rtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
            scriptView.text = AncientGlyphs.style(activity, rendered[word.key].orEmpty(), covers)

            val star = row.findViewById<TextView>(R.id.wordStar)
            star.text = if (favs.contains(word.key)) "★" else "☆"
            star.setOnClickListener {
                WordFavorites.toggle(activity, word)
                refresh()
            }
            return row
        }
    }
}
