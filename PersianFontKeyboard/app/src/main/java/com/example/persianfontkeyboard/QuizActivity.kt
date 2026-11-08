package com.example.persianfontkeyboard

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.util.Random

/**
 * کوییز و تمرین دبیره‌ها: ده پرسش چهارگزینه‌ای.
 *  - «نشانه‌ها»: یک نشانه نشان داده می‌شود و باید آوایش را پیدا کنید (از همان جدول آموزشی).
 *  - «واژه‌ها»: یک واژه به دبیره نشان داده می‌شود و باید معنایش را پیدا کنید (از واژگان کاربردی).
 * بهترین امتیاز هر دبیره و حالت جدا ذخیره می‌شود.
 */
class QuizActivity : AppCompatActivity() {

    private class Question(
        val glyph: String,
        val options: List<String>,
        val correct: Int,
        val explain: String,
        /** برای تیک واژه (فقط حالت «واژه‌ها»): نام دبیره و واژه. */
        val markScript: String = "",
        val markTerm: String = ""
    )

    private class Missed(val glyph: String, val answer: String)

    companion object {
        private const val PREFS = "quiz_prefs"
        private const val ROUND = 10
        private const val MODE_LETTERS = 0
        private const val MODE_WORDS = 1
        private val GREEN = Color.parseColor("#2E7D32")
        private val RED = Color.parseColor("#C62828")
    }

    private lateinit var content: LinearLayout
    private var glyphTypeface: Typeface = Typeface.DEFAULT
    private val scripts = AncientScript.values()
    private val random = Random()

    private var scriptIndex = 0
    private var mode = MODE_LETTERS
    private var questions: List<Question> = emptyList()
    private var current = 0
    private var score = 0
    private val missed = ArrayList<Missed>()

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun color(attr: Int): Int = ThemeManager.themeColor(this, attr)
    private fun textColor(): Int = TextColorManager.getColor(this)

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)

        glyphTypeface = try {
            FontManager.createTypefaceOrNull(this, AncientGlyphs.BASE_FONT) ?: Typeface.DEFAULT
        } catch (_: Exception) {
            Typeface.DEFAULT
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(color(R.attr.appBackground))
        }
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
                contentDescription = "بازگشت"
                setOnClickListener { finish() }
            },
            LinearLayout.LayoutParams(dp(34), dp(34))
        )
        bar.addView(
            TextView(this).apply {
                text = "کوییز و تمرین دبیره‌ها"
                setTextColor(color(R.attr.appToolbarText))
                textSize = 13f
                setTypeface(Typeface.DEFAULT_BOLD)
                setPadding(dp(8), 0, 0, 0)
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        root.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(20))
        }
        val scroll = ScrollView(this)
        scroll.addView(content, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        MainMenuApply.attach(this, MenuTarget.QUIZ)

        scriptIndex = getSharedPreferences(PREFS, MODE_PRIVATE).getInt("last_script", 0).coerceIn(0, scripts.size - 1)
        mode = getSharedPreferences(PREFS, MODE_PRIVATE).getInt("last_mode", MODE_LETTERS)
        com.example.persianfontkeyboard.wordgame.data.WordMarks.preload(this)
        showSetup()
    }

    // ---------------------------------------------------------------------------------
    // ابزار ساخت نما
    // ---------------------------------------------------------------------------------

    private fun label(text: String, sizeSp: Float = 13f, bold: Boolean = false, center: Boolean = false): TextView =
        TextView(this).apply {
            this.text = text
            textSize = sizeSp
            setTextColor(textColor())
            textDirection = View.TEXT_DIRECTION_RTL
            setLineSpacing(0f, 1.2f)
            if (bold) setTypeface(Typeface.DEFAULT_BOLD)
            if (center) gravity = Gravity.CENTER_HORIZONTAL
        }

    private fun accentButton(text: String, onClick: () -> Unit): Button =
        Button(this).apply {
            this.text = text
            textSize = 13f
            setTextColor(color(R.attr.appOnAccent))
            backgroundTintList = ColorStateList.valueOf(color(R.attr.appAccent))
            setOnClickListener { onClick() }
        }

    private fun params(top: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = dp(top) }

    private fun bestKey(): String = "best_${scripts[scriptIndex].name}_$mode"
    private fun best(): Int = getSharedPreferences(PREFS, MODE_PRIVATE).getInt(bestKey(), -1)

    // ---------------------------------------------------------------------------------
    // صفحهٔ شروع
    // ---------------------------------------------------------------------------------

    private fun showSetup() {
        content.removeAllViews()
        content.addView(label("یک دبیره و یک حالت را انتخاب کنید؛ هر دور ده پرسش دارد.", 12.5f), params())

        val scriptSpinner = Spinner(this)
        scriptSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, scripts.map { it.title })
            .also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
        scriptSpinner.setSelection(scriptIndex)
        content.addView(scriptSpinner, params(10))

        val modeSpinner = Spinner(this)
        modeSpinner.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_item,
            listOf("نشانه‌ها (نشانه ← آوا)", "واژه‌ها (واژه ← معنی)")
        ).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
        modeSpinner.setSelection(mode)
        content.addView(modeSpinner, params(6))

        val bestText = label("", 12f)
        content.addView(bestText, params(10))
        fun refreshBest() {
            scriptIndex = scriptSpinner.selectedItemPosition.coerceAtLeast(0)
            mode = modeSpinner.selectedItemPosition.coerceAtLeast(0)
            val b = best()
            bestText.text = if (b < 0) "هنوز این دور را انجام نداده‌اید." else "بهترین امتیاز شما: $b از $ROUND"
        }
        val listener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: android.widget.AdapterView<*>?, v: View?, pos: Int, id: Long) = refreshBest()
            override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
        }
        scriptSpinner.onItemSelectedListener = listener
        modeSpinner.onItemSelectedListener = listener
        refreshBest()

        content.addView(accentButton("شروع") {
            refreshBest()
            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putInt("last_script", scriptIndex).putInt("last_mode", mode).apply()
            startRound()
        }, params(14))
        content.addView(com.example.persianfontkeyboard.wordgame.ui.MarkWidgets.settingsLink(this), params(10))
    }

    // ---------------------------------------------------------------------------------
    // ساخت پرسش‌ها
    // ---------------------------------------------------------------------------------

    private fun startRound() {
        val script = scripts[scriptIndex]
        questions = if (mode == MODE_LETTERS) letterQuestions(script) else wordQuestions(script)
        if (questions.isEmpty()) {
            content.removeAllViews()
            content.addView(label("برای این دبیره هنوز داده‌ی کافی برای کوییز نیست (دست‌کم چهار گزینهٔ متفاوت لازم است).", 13f), params())
            content.addView(accentButton("بازگشت") { showSetup() }, params(12))
            return
        }
        current = 0
        score = 0
        missed.clear()
        showQuestion()
    }

    private fun optionsFor(correct: String, pool: List<String>): Pair<List<String>, Int>? {
        val others = pool.filter { it != correct }.distinct().shuffled(random).take(3)
        if (others.size < 3) return null
        val all = (others + correct).shuffled(random)
        return all to all.indexOf(correct)
    }

    private fun letterQuestions(script: AncientScript): List<Question> {
        class Item(val glyph: String, val label: String)
        val items = ScriptConverter.alphabet(script)
            .filter { it.show == null && it.latin.trim() != "—" && it.latin.isNotBlank() }
            .map { e ->
                val p = e.persian.trim()
                val l = e.latin.trim()
                Item(e.text, if (p.isEmpty() || p == "—" || p == l) l else "$l  ·  $p")
            }
        if (items.map { it.label }.distinct().size < 4) return emptyList()
        val chosen = items.shuffled(random).take(ROUND)
        return chosen.mapNotNull { item ->
            val (opts, idx) = optionsFor(item.label, items.map { it.label }) ?: return@mapNotNull null
            Question(item.glyph, opts, idx, item.label)
        }
    }

    private fun wordQuestions(script: AncientScript): List<Question> {
        class Item(val glyph: String, val meaning: String, val latin: String)
        val items = CommonWords.forScript(script)
            .map { Item(it.converted(), it.meaning, it.latin) }
            .filter { it.glyph.isNotBlank() && it.meaning.isNotBlank() }
        if (items.map { it.meaning }.distinct().size < 4) return emptyList()
        val chosen = items.shuffled(random).take(ROUND)
        return chosen.mapNotNull { item ->
            val (opts, idx) = optionsFor(item.meaning, items.map { it.meaning }) ?: return@mapNotNull null
            Question(item.glyph, opts, idx, "${item.latin} = ${item.meaning}", script.title, item.glyph)
        }
    }

    // ---------------------------------------------------------------------------------
    // نمایش پرسش
    // ---------------------------------------------------------------------------------

    private fun showQuestion() {
        val script = scripts[scriptIndex]
        val q = questions[current]
        content.removeAllViews()

        content.addView(label("پرسش ${current + 1} از ${questions.size}  ·  امتیاز: $score", 12f), params())
        content.addView(
            label(if (mode == MODE_LETTERS) "این نشانه چه آوایی دارد؟" else "این واژه چه معنایی دارد؟", 13.5f, bold = true),
            params(8)
        )

        val glyph = TextView(this).apply {
            text = q.glyph
            typeface = glyphTypeface
            textSize = if (mode == MODE_LETTERS) 64f else 40f
            setTextColor(textColor())
            gravity = Gravity.CENTER
            textDirection = if (script.rtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
            setBackgroundColor(color(R.attr.appSurface))
            setPadding(dp(10), dp(18), dp(10), dp(18))
        }
        content.addView(glyph, params(10))
        // حالت «واژه‌ها»: دست‌خط واژه (اگر ثبت شده) زیر املای واژه
        if (mode != MODE_LETTERS) {
            val hwHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            content.addView(hwHolder, params(6))
            com.example.persianfontkeyboard.handwriting.HandwritingUi.fillText(
                this, hwHolder, listOf(q.glyph),
                com.example.persianfontkeyboard.handwriting.HandwritingSettings.Place.QUIZ, 90, tryWords = false
            )
        }
        if (q.markTerm.isNotEmpty()) {
            com.example.persianfontkeyboard.wordgame.ui.MarkWidgets.statusView(this, com.example.persianfontkeyboard.wordgame.data.WordMarkSettings.SRC_QUIZ, q.markScript, q.markTerm)?.let { content.addView(it, params(4)) }
        }

        val feedback = label("", 12.5f, bold = true)
        val buttons = ArrayList<Button>()
        val nextButton = accentButton(if (current == questions.size - 1) "دیدن نتیجه" else "پرسش بعدی") {
            if (current == questions.size - 1) showResult() else { current++; showQuestion() }
        }.apply { visibility = View.GONE }

        q.options.forEachIndexed { index, text ->
            val b = Button(this).apply {
                this.text = text
                textSize = 13f
                isAllCaps = false
                setTextColor(color(R.attr.appOnAccent))
                backgroundTintList = ColorStateList.valueOf(color(R.attr.appAccent))
            }
            b.setOnClickListener {
                buttons.forEach { it.isEnabled = false }
                if (index == q.correct) {
                    score++
                    if (q.markTerm.isNotEmpty()) com.example.persianfontkeyboard.wordgame.data.WordMarks.record(this, com.example.persianfontkeyboard.wordgame.data.WordMarkSettings.SRC_QUIZ, q.markScript, q.markTerm, true)
                    b.backgroundTintList = ColorStateList.valueOf(GREEN)
                    feedback.text = "درست ✓  ${q.explain}"
                } else {
                    b.backgroundTintList = ColorStateList.valueOf(RED)
                    buttons[q.correct].backgroundTintList = ColorStateList.valueOf(GREEN)
                    feedback.text = "نادرست ✗  پاسخ درست: ${q.explain}"
                    missed.add(Missed(q.glyph, q.explain))
                    if (q.markTerm.isNotEmpty()) com.example.persianfontkeyboard.wordgame.data.WordMarks.record(this, com.example.persianfontkeyboard.wordgame.data.WordMarkSettings.SRC_QUIZ, q.markScript, q.markTerm, false)
                }
                nextButton.visibility = View.VISIBLE
            }
            buttons.add(b)
            content.addView(b, params(8))
        }
        content.addView(feedback, params(12))
        content.addView(nextButton, params(10))
    }

    // ---------------------------------------------------------------------------------
    // نتیجه
    // ---------------------------------------------------------------------------------

    private fun showResult() {
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        val previous = best()
        val isRecord = score > previous
        if (isRecord) prefs.edit().putInt(bestKey(), score).apply()

        content.removeAllViews()
        content.addView(label("امتیاز شما: $score از ${questions.size}", 16f, bold = true, center = true), params())
        content.addView(
            label(
                when {
                    isRecord && previous >= 0 -> "رکورد تازه! 🎉"
                    score == questions.size -> "بی‌نقص بود! 🌟"
                    score >= questions.size * 0.7 -> "خیلی خوب بود."
                    else -> "با یک دور دیگر بهتر می‌شود."
                },
                13f, center = true
            ),
            params(6)
        )

        if (missed.isNotEmpty()) {
            content.addView(label("نشانه‌ها و واژه‌هایی که اشتباه شد:", 13f, bold = true), params(14))
            val script = scripts[scriptIndex]
            for (m in missed) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setBackgroundColor(color(R.attr.appSurface))
                    setPadding(dp(10), dp(8), dp(10), dp(8))
                }
                row.addView(
                    TextView(this).apply {
                        text = m.glyph
                        typeface = glyphTypeface
                        textSize = 26f
                        setTextColor(textColor())
                        textDirection = if (script.rtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
                    },
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                )
                row.addView(
                    label(m.answer, 12.5f),
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.6f)
                )
                content.addView(row, params(6))
            }
        }

        content.addView(accentButton("یک دور دیگر") { startRound() }, params(16))
        content.addView(accentButton("تغییر دبیره یا حالت") { showSetup() }, params(8))
    }
}
