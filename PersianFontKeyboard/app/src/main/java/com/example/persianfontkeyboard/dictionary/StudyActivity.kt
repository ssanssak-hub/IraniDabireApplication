package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.AdapterView
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

/** جعبهٔ لایتنر: هر پاسخ درست واژه را یک جعبه بالا می‌برد و فاصلهٔ مرور بعدی را بیشتر می‌کند. */
object StudyStore {
    private val DAYS = longArrayOf(0, 1, 2, 4, 8, 16)
    private const val DAY = 24L * 60 * 60 * 1000

    private fun p(c: Context) = c.getSharedPreferences("dictionary_study", Context.MODE_PRIVATE)

    fun box(c: Context, id: String): Int = p(c).getInt("b_$id", 0)

    fun isDue(c: Context, id: String): Boolean =
        box(c, id) == 0 || p(c).getLong("d_$id", 0L) <= System.currentTimeMillis()

    fun record(c: Context, id: String, correct: Boolean) {
        val nb = if (correct) (box(c, id) + 1).coerceAtMost(5) else 1
        p(c).edit().putInt("b_$id", nb)
            .putLong("d_$id", System.currentTimeMillis() + DAYS[nb] * DAY).apply()
    }

    /** (جدید، نیازمند مرور، یادگرفته‌شده) */
    fun stats(c: Context, ids: List<String>): Triple<Int, Int, Int> {
        var fresh = 0; var due = 0; var learned = 0
        for (id in ids) {
            val b = box(c, id)
            if (b == 0) fresh++ else if (isDue(c, id)) due++
            if (b >= 4) learned++
        }
        return Triple(fresh, due, learned)
    }
}

/** تمرین و یادگیری: فلش‌کارت، آزمون چندگزینه‌ای و تمرین ترجمه. */
class StudyActivity : BaseDictActivity() {

    private lateinit var repo: DictionaryRepository
    private lateinit var area: LinearLayout
    private var dicts: List<DictionaryWithCount> = emptyList()
    private var queue: List<WordEntity> = emptyList()
    private var pool: List<WordEntity> = emptyList()
    private var idx = 0
    private var score = 0
    private var mode = 0
    private val audio by lazy { AudioHelper(this) }

    override fun screenTitle(): String = "تمرین و یادگیری"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = DictionaryRepository.get(this)
        area = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(24))
        }
        val scroll = ScrollView(this)
        scroll.addView(area, -1, -2)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        lifecycleScope.launch {
            repo.ensureSeeded()
            dicts = repo.allDictionaries().filter { it.wordCount >= 2 }
            showSetup()
        }
    }

    private fun showSetup() {
        area.removeAllViews()
        val dictSpinner = spinner(listOf("همهٔ دیکشنری‌ها", "★ علاقه‌مندی‌ها") + dicts.map { it.dictionary.name })
        val modeSpinner = spinner(listOf("فلش‌کارت (مرور با فاصله‌گذاری)", "آزمون چندگزینه‌ای", "تمرین ترجمه (نوشتن آوانگاری)"))
        val countSpinner = spinner(listOf("۱۰ واژه", "۲۰ واژه", "۳۰ واژه"))
        val stats = label("", 12f, secondary = true, center = true)

        area.addView(label("منبع واژه‌ها", 11.5f, secondary = true))
        area.addView(dictSpinner, lp(3))
        area.addView(label("نوع تمرین", 11.5f, secondary = true), lp(10))
        area.addView(modeSpinner, lp(3))
        area.addView(label("تعداد", 11.5f, secondary = true), lp(10))
        area.addView(countSpinner, lp(3))
        area.addView(stats, lp(14))

        fun selectedDict(): String {
            val p = dictSpinner.selectedItemPosition
            return if (p <= 1) "" else dicts[p - 2].dictionary.id
        }
        fun favSelected() = dictSpinner.selectedItemPosition == 1

        fun refreshStats() {
            lifecycleScope.launch {
                val words = repo.search("", "", "", selectedDict(), 600, 0, 0, "", favSelected())
                val (fresh, due, learned) = StudyStore.stats(this@StudyActivity, words.map { it.id })
                stats.text = "جدید: $fresh  ·  نیازمند مرور: $due  ·  یادگرفته‌شده: $learned"
            }
        }
        dictSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) = refreshStats()
            override fun onNothingSelected(p: AdapterView<*>?) = Unit
        }
        area.addView(button("شروع") {
            mode = modeSpinner.selectedItemPosition
            start(selectedDict(), (countSpinner.selectedItemPosition + 1) * 10, favSelected())
        }, lp(10))
        area.addView(
            label("واژه‌های درست‌پاسخ‌داده‌شده دیرتر و اشتباه‌ها زودتر دوباره می‌آیند (۱، ۲، ۴، ۸ و ۱۶ روز).", 10.5f, secondary = true, center = true),
            lp(10)
        )
    }

    private fun start(dictId: String, count: Int, fav: Boolean = false) {
        lifecycleScope.launch {
            var all = repo.search("", "", "", dictId, 600, 0, 0, "", fav).filter { it.farsi.isNotBlank() }
            if (mode == 2) all = all.filter { it.phonetic.isNotBlank() }
            val need = if (mode == 1) 4 else 1
            if (all.size < need) {
                toast(
                    if (mode == 2) "برای این تمرین واژه‌هایی با آوانگاری لازم است."
                    else "واژهٔ کافی برای این تمرین نیست."
                )
                return@launch
            }
            pool = all
            val due = all.filter { StudyStore.isDue(this@StudyActivity, it.id) }.shuffled()
            val dueIds = due.map { it.id }.toSet()
            val rest = all.filter { it.id !in dueIds }.shuffled()
            queue = (due + rest).take(count)
            idx = 0
            score = 0
            showQuestion()
        }
    }

    private fun termView(w: WordEntity): TextView = TextView(this).apply {
        text = w.term
        typeface = FontResolver.forWord(
            this@StudyActivity, w,
            dicts.firstOrNull { it.dictionary.id == w.dictionaryId }?.dictionary?.defaultFont,
            glyphTypeface
        )
        textSize = 44f
        setTextColor(textColor())
        gravity = Gravity.CENTER
        textDirection = if (WordFormat.isRtl(w)) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
        background = roundBg(color(com.example.persianfontkeyboard.R.attr.appSurface))
        setPadding(dp(10), dp(26), dp(10), dp(26))
    }

    /** دکمهٔ تلفظ: 🔊 صدای واقعی واژه، 🔈 تلفظ ماشینی از روی آوانگاری (موتور گفتار). */
    private fun speakerButton(w: WordEntity): Button? {
        val real = audio.hasVoice(w)
        if (!real && w.phonetic.isBlank()) return null
        return button(if (real) "🔊 تلفظ" else "🔈 تلفظ تقریبی", filled = false) {
            audio.playWord(w, { toast(it) })
        }
    }

    private fun addSpeaker(w: WordEntity, top: Int = 6) {
        speakerButton(w)?.let { area.addView(it, lp(top)) }
    }

    override fun onDestroy() {
        audio.release()
        super.onDestroy()
    }

    private fun metaOf(w: WordEntity) =
        listOf(LanguageCatalog.displayName(w.language), w.script).filter { it.isNotBlank() }.joinToString("  ·  ")

    private fun record(w: WordEntity, correct: Boolean) {
        StudyStore.record(this, w.id, correct)
        if (correct) score++
    }

    private fun nextButton(): Button = button(if (idx + 1 >= queue.size) "پایان" else "بعدی") {
        idx++
        showQuestion()
    }

    private fun showQuestion() {
        if (idx >= queue.size) {
            showResult()
            return
        }
        val w = queue[idx]
        area.removeAllViews()
        area.addView(label("${idx + 1} از ${queue.size}", 11.5f, secondary = true, center = true))
        when (mode) {
            0 -> flash(w)
            1 -> quiz(w)
            else -> translate(w)
        }
    }

    private fun flash(w: WordEntity) {
        area.addView(termView(w), lp(10))
        addSpeaker(w)
        area.addView(label(metaOf(w), 11f, secondary = true, center = true), lp(6))
        val reveal = button("نمایش پاسخ") {
            area.removeAllViews()
            area.addView(label("${idx + 1} از ${queue.size}", 11.5f, secondary = true, center = true))
            area.addView(termView(w), lp(10))
            addSpeaker(w)
            area.addView(label(w.farsi, 20f, bold = true, center = true), lp(14))
            if (w.phonetic.isNotBlank()) area.addView(label(w.phonetic, 15f, secondary = true, center = true), lp(4))
            if (w.english.isNotBlank()) area.addView(label(w.english, 13f, secondary = true, center = true), lp(2))
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(button("نمی‌دانستم", filled = false) { record(w, false); idx++; showQuestion() }, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(button("بلد بودم ✓") { record(w, true); idx++; showQuestion() }, LinearLayout.LayoutParams(0, -2, 1f))
            area.addView(row, lp(16))
        }
        area.addView(reveal, lp(16))
    }

    private fun quiz(w: WordEntity) {
        area.addView(termView(w), lp(10))
        addSpeaker(w)
        area.addView(label(metaOf(w), 11f, secondary = true, center = true), lp(6))
        area.addView(label("معنی درست کدام است؟", 13f, center = true), lp(12))
        val others = pool.filter { it.farsi != w.farsi }.map { it.farsi }.distinct().shuffled().take(3)
        val options = (others + w.farsi).shuffled()
        val buttons = ArrayList<Button>()
        val feedback = label("", 13f, bold = true, center = true)
        for (opt in options) {
            val b = button(opt, filled = false) {
                val ok = opt == w.farsi
                record(w, ok)
                buttons.forEach { it.isEnabled = false }
                feedback.text = if (ok) "درست ✓" else "نادرست ✗  —  پاسخ: ${w.farsi}"
                area.addView(nextButton(), lp(10))
            }
            buttons.add(b)
            area.addView(b, lp(6))
        }
        area.addView(feedback, lp(10))
    }

    private fun translate(w: WordEntity) {
        area.addView(label("آوانگاری این واژه را بنویسید", 12f, secondary = true, center = true), lp(8))
        area.addView(label(w.farsi, 24f, bold = true, center = true), lp(8))
        area.addView(label(metaOf(w), 11f, secondary = true, center = true), lp(4))
        val box: EditText = input("آوانگاری (لاتین)")
        area.addView(box, lp(14))
        val feedback = label("", 13f, bold = true, center = true)
        lateinit var check: Button
        check = button("بررسی") {
            val typed = TextNormalizer.normalize(box.text.toString())
            val ok = typed.isNotEmpty() && (typed == TextNormalizer.normalize(w.phonetic) || typed == w.termKey)
            record(w, ok)
            box.isEnabled = false
            check.isEnabled = false
            feedback.text = if (ok) "درست ✓" else "نادرست ✗  —  پاسخ: ${w.phonetic}"
            area.addView(termView(w), lp(10))
            addSpeaker(w)
            area.addView(nextButton(), lp(10))
        }
        area.addView(check, lp(10))
        area.addView(feedback, lp(10))
    }

    private fun showResult() {
        area.removeAllViews()
        val total = queue.size
        area.addView(label("پایان تمرین", 18f, bold = true, center = true), lp(10))
        area.addView(label("$score از $total درست", 22f, bold = true, center = true), lp(10))
        val pct = if (total == 0) 0 else score * 100 / total
        area.addView(
            label(
                when {
                    pct >= 90 -> "عالی! 🌟"
                    pct >= 60 -> "خوب بود؛ ادامه بده."
                    else -> "اشکال ندارد؛ اشتباه‌ها زودتر دوباره می‌آیند."
                },
                13f, secondary = true, center = true
            ),
            lp(6)
        )
        area.addView(button("تمرین تازه") { showSetup() }, lp(16))
    }
}
