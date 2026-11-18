package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.AdapterView
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.example.persianfontkeyboard.showStyled
import com.example.persianfontkeyboard.AppLang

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

/** تمرین و یادگیری: فلش‌کارت، آزمون چندگزینه‌ای، تمرین ترجمه و تمرین شنیداری. */
class StudyActivity : BaseDictActivity() {

    private lateinit var repo: DictionaryRepository
    private lateinit var area: LinearLayout
    private var dicts: List<DictionaryWithCount> = emptyList()
    private var queue: List<WordEntity> = emptyList()
    private var pool: List<WordEntity> = emptyList()
    private var idx = 0
    private var score = 0
    private var mode = 0
    private var realVoiceOnly = false

    private companion object {
        const val MODE_LISTEN_MEANING = 3
        const val MODE_LISTEN_WORD = 4
        fun isListening(m: Int) = m == MODE_LISTEN_MEANING || m == MODE_LISTEN_WORD
    }
    private val audio by lazy { AudioHelper(this) }
    private val stt = SttDialog(this)

    override fun screenTitle(): String = AppLang.t("تمرین و یادگیری", "Practice and learning")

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
        val dictSpinner = spinner(listOf(AppLang.t("همهٔ دیکشنری‌ها", "All dictionaries"), AppLang.t("★ علاقه‌مندی‌ها", "★ Favorites")) + dicts.map { it.dictionary.name })
        val modeSpinner = spinner(
            listOf(
                AppLang.t("فلش‌کارت (مرور با فاصله‌گذاری)", "Flashcards (spaced review)"),
                AppLang.t("آزمون چندگزینه‌ای", "Multiple-choice quiz"),
                AppLang.t("تمرین ترجمه (نوشتن آوانگاری)", "Translation practice (write the transcription)"),
                AppLang.t("🎧 شنیداری: تلفظ را بشنو، معنی را انتخاب کن", "🎧 Listening: hear the pronunciation, choose the meaning"),
                AppLang.t("🎧 شنیداری: تلفظ را بشنو، واژه را انتخاب کن", "🎧 Listening: hear the pronunciation, choose the word")
            )
        )
        val realVoiceCb = CheckBox(this).apply {
            text = AppLang.t("فقط واژه‌های دارای صدای واقعی (ضبط‌شده یا لینک)", "Only words with real audio (recorded or link)")
            textSize = 12f
            setTextColor(textColor())
            isChecked = realVoiceOnly
            visibility = View.GONE
        }
        modeSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                realVoiceCb.visibility = if (isListening(pos)) View.VISIBLE else View.GONE
            }
            override fun onNothingSelected(p: AdapterView<*>?) = Unit
        }
        val countSpinner = spinner(listOf(AppLang.t("۱۰ واژه", "10 words"), AppLang.t("۲۰ واژه", "20 words"), AppLang.t("۳۰ واژه", "30 words")))
        val stats = label("", 12f, secondary = true, center = true)

        area.addView(progressCard(), lp(0))
        area.addView(label(AppLang.t("منبع واژه‌ها", "Word source"), 11.5f, secondary = true), lp(12))
        area.addView(dictSpinner, lp(3))
        area.addView(label(AppLang.t("نوع تمرین", "Practice type"), 11.5f, secondary = true), lp(10))
        area.addView(modeSpinner, lp(3))
        area.addView(realVoiceCb, lp(4))
        area.addView(label(AppLang.t("تعداد", "Count"), 11.5f, secondary = true), lp(10))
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
                stats.text = AppLang.t("جدید: $fresh  ·  نیازمند مرور: $due  ·  یادگرفته‌شده: $learned", "New: $fresh  ·  Due for review: $due  ·  Learned: $learned")
            }
        }
        dictSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) = refreshStats()
            override fun onNothingSelected(p: AdapterView<*>?) = Unit
        }
        area.addView(button(AppLang.t("شروع", "Start")) {
            mode = modeSpinner.selectedItemPosition
            realVoiceOnly = realVoiceCb.isChecked
            start(selectedDict(), (countSpinner.selectedItemPosition + 1) * 10, favSelected())
        }, lp(10))
        area.addView(
            label(AppLang.t("واژه‌های درست‌پاسخ‌داده‌شده دیرتر و اشتباه‌ها زودتر دوباره می‌آیند (۱، ۲، ۴، ۸ و ۱۶ روز).", "Correctly answered words return later and mistakes sooner (1, 2, 4, 8 and 16 days)."), 10.5f, secondary = true, center = true),
            lp(10)
        )
    }

    /** هدف روزانه و روزهای پیاپی مرور. */
    private fun progressCard(): LinearLayout {
        val c = card()
        val goal = StudyProgress.goal(this)
        val today = StudyProgress.count(this, 0)
        c.addView(label(AppLang.t("هدف امروز: $today از $goal مرور", "Today's goal: $today of $goal reviews") + if (today >= goal) "  ✅" else "", 14f, bold = true))
        c.addView(android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = goal
            progress = today.coerceAtMost(goal)
        }, lp(6))
        val streak = StudyProgress.streak(this)
        c.addView(
            label(AppLang.t("🔥 $streak روز پیاپی  ·  بهترین: ${StudyProgress.best(this)} روز", "🔥 $streak days in a row  ·  best: ${StudyProgress.best(this)} days"), 12.5f, secondary = true),
            lp(6)
        )
        c.addView(button(AppLang.t("تغییر هدف روزانه", "Change daily goal"), filled = false) {
            val opts = StudyProgress.GOALS
            androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(AppLang.t("هدف روزانهٔ مرور", "Daily review goal"))
                .setSingleChoiceItems(opts.map { AppLang.t("$it مرور در روز", "$it reviews per day") }.toTypedArray(), opts.indexOf(goal)) { d, i ->
                    StudyProgress.setGoal(this, opts[i])
                    d.dismiss()
                    showSetup()
                }
                .setNegativeButton(AppLang.t("بستن", "Close"), null)
                .showStyled()
        }, lp(6))
        return c
    }

    private fun start(dictId: String, count: Int, fav: Boolean = false) {
        lifecycleScope.launch {
            val listening = isListening(mode)
            var all = repo.search(
                "", "", "", dictId, 600, 0, 0, "", fav,
                voiceOnly = listening && realVoiceOnly
            ).filter { it.farsi.isNotBlank() }
            if (mode == 2) all = all.filter { it.phonetic.isNotBlank() }
            // تمرین شنیداری: هر واژه باید چیزی برای پخش داشته باشد (صدای واقعی یا آوانگاری برای تلفظ ماشینی)
            if (listening) all = all.filter { audio.hasVoice(it) || (!realVoiceOnly && it.phonetic.isNotBlank()) }
            val need = if (mode == 1 || listening) 4 else 1
            if (all.size < need) {
                toast(
                    when {
                        listening && realVoiceOnly ->
                            AppLang.t("برای تمرین شنیداری دست‌کم ۴ واژهٔ دارای صدای واقعی لازم است. می‌توانید در «ضبط گروهی صدا» صدا اضافه کنید.", "Listening practice needs at least 4 words with real audio. You can add audio in “Batch audio recording”.")
                        listening -> AppLang.t("برای تمرین شنیداری دست‌کم ۴ واژهٔ دارای صدا یا آوانگاری لازم است.", "Listening practice needs at least 4 words with audio or transcription.")
                        mode == 2 -> AppLang.t("برای این تمرین واژه‌هایی با آوانگاری لازم است.", "This practice needs words with transcription.")
                        else -> AppLang.t("واژهٔ کافی برای این تمرین نیست.", "There aren't enough words for this practice.")
                    }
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
        return button(if (real) AppLang.t("🔊 تلفظ", "🔊 Pronunciation") else AppLang.t("🔈 تلفظ تقریبی", "🔈 Approximate pronunciation"), filled = false) {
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
        com.example.persianfontkeyboard.wordgame.data.WordMarks.record(this, com.example.persianfontkeyboard.wordgame.data.WordMarkSettings.SRC_DICT, w.script, w.term, correct)
        if (StudyProgress.recordReview(this)) {
            toast(AppLang.t("🎉 هدف امروز کامل شد! ${StudyProgress.streak(this)} روز پیاپی", "🎉 Today's goal is complete! ${StudyProgress.streak(this)} days in a row"))
        }
        if (correct) score++
    }

    private fun nextButton(): Button = button(if (idx + 1 >= queue.size) AppLang.t("پایان", "Finish") else AppLang.t("بعدی", "Next")) {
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
        area.addView(label(AppLang.t("${idx + 1} از ${queue.size}", "${idx + 1} of ${queue.size}"), 11.5f, secondary = true, center = true))
        when (mode) {
            0 -> flash(w)
            1 -> quiz(w)
            MODE_LISTEN_MEANING -> listen(w, pickWord = false)
            MODE_LISTEN_WORD -> listen(w, pickWord = true)
            else -> translate(w)
        }
    }

    private fun flash(w: WordEntity) {
        area.addView(termView(w), lp(10))
        addSpeaker(w)
        area.addView(label(metaOf(w), 11f, secondary = true, center = true), lp(6))
        val reveal = button(AppLang.t("نمایش پاسخ", "Show answer")) {
            area.removeAllViews()
            area.addView(label(AppLang.t("${idx + 1} از ${queue.size}", "${idx + 1} of ${queue.size}"), 11.5f, secondary = true, center = true))
            area.addView(termView(w), lp(10))
            addSpeaker(w)
            area.addView(label(w.farsi, 20f, bold = true, center = true), lp(14))
            if (w.phonetic.isNotBlank()) area.addView(label(w.phonetic, 15f, secondary = true, center = true), lp(4))
            if (w.english.isNotBlank()) area.addView(label(w.english, 13f, secondary = true, center = true), lp(2))
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(button(AppLang.t("نمی‌دانستم", "I didn't know"), filled = false) { record(w, false); idx++; showQuestion() }, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(button(AppLang.t("بلد بودم ✓", "I knew it ✓")) { record(w, true); idx++; showQuestion() }, LinearLayout.LayoutParams(0, -2, 1f))
            area.addView(row, lp(16))
        }
        area.addView(reveal, lp(16))
    }

    private fun quiz(w: WordEntity) {
        area.addView(termView(w), lp(10))
        addSpeaker(w)
        area.addView(label(metaOf(w), 11f, secondary = true, center = true), lp(6))
        area.addView(label(AppLang.t("معنی درست کدام است؟", "Which meaning is correct?"), 13f, center = true), lp(12))
        val others = pool.filter { it.farsi != w.farsi }.map { it.farsi }.distinct().shuffled().take(3)
        val options = (others + w.farsi).shuffled()
        val buttons = ArrayList<Button>()
        val feedback = label("", 13f, bold = true, center = true)
        for (opt in options) {
            val b = button(opt, filled = false) {
                val ok = opt == w.farsi
                record(w, ok)
                buttons.forEach { it.isEnabled = false }
                feedback.text = if (ok) AppLang.t("درست ✓", "Correct ✓") else AppLang.t("نادرست ✗  —  پاسخ: ${w.farsi}", "Wrong ✗  —  answer: ${w.farsi}")
                area.addView(nextButton(), lp(10))
            }
            buttons.add(b)
            area.addView(b, lp(6))
        }
        area.addView(feedback, lp(10))
    }

    /**
     * تمرین شنیداری: تلفظ واژه خودکار پخش می‌شود و کاربر
     *  - pickWord = false: معنی درست را از میان گزینه‌ها انتخاب می‌کند،
     *  - pickWord = true: واژهٔ درست (با خط خودش) را از میان گزینه‌ها انتخاب می‌کند.
     */
    private fun listen(w: WordEntity, pickWord: Boolean) {
        val real = audio.hasVoice(w)
        area.addView(
            label(
                if (pickWord) AppLang.t("تلفظ را بشنوید و واژهٔ درست را انتخاب کنید", "Hear the pronunciation and choose the right word") else AppLang.t("تلفظ را بشنوید و معنی درست را انتخاب کنید", "Hear the pronunciation and choose the right meaning"),
                13f, center = true
            ),
            lp(10)
        )
        val playRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        playRow.addView(button(if (real) AppLang.t("🔊 پخش دوباره", "🔊 Play again") else AppLang.t("🔈 پخش دوباره", "🔈 Play again")) { audio.playWord(w, { toast(it) }) }, LinearLayout.LayoutParams(0, -2, 1f))
        playRow.addView(button(AppLang.t("🐢 آهسته", "🐢 Slow"), filled = false) { audio.playWord(w, { toast(it) }, slow = true) }, LinearLayout.LayoutParams(0, -2, 1f))
        area.addView(playRow, lp(8))
        if (!real) {
            area.addView(label(AppLang.t("(تلفظ ماشینی تقریبی است؛ با ضبط صدای واقعی دقیق‌تر می‌شود)", "(The machine pronunciation is approximate; it's more accurate with real recorded audio)"), 10.5f, secondary = true, center = true), lp(2))
        }

        val feedback = label("", 13f, bold = true, center = true)
        val buttons = ArrayList<Button>()
        fun submit(ok: Boolean, answer: String) {
            record(w, ok)
            buttons.forEach { it.isEnabled = false }
            feedback.text = if (ok) AppLang.t("درست ✓", "Correct ✓") else AppLang.t("نادرست ✗  —  پاسخ: $answer", "Wrong ✗  —  answer: $answer")
            area.addView(termView(w), lp(10))
            if (pickWord) area.addView(label(w.farsi, 18f, bold = true, center = true), lp(8))
            if (w.phonetic.isNotBlank()) area.addView(label(w.phonetic, 14f, secondary = true, center = true), lp(2))
            area.addView(nextButton(), lp(10))
        }

        if (pickWord) {
            val candidates = pool.filter { it.id != w.id && it.term != w.term }
            val sameScript = candidates.filter { it.script == w.script }.distinctBy { it.term }
            val others = (if (sameScript.size >= 3) sameScript else candidates.distinctBy { it.term }).shuffled().take(3)
            for (opt in (others + w).shuffled()) {
                val b = button(opt.term, filled = false) { submit(opt.id == w.id, w.term) }
                b.typeface = FontResolver.forWord(
                    this, opt, dicts.firstOrNull { it.dictionary.id == opt.dictionaryId }?.dictionary?.defaultFont, glyphTypeface
                )
                b.textSize = 22f
                b.textDirection = if (WordFormat.isRtl(opt)) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
                buttons.add(b)
                area.addView(b, lp(6))
            }
        } else {
            val others = pool.filter { it.farsi != w.farsi }.map { it.farsi }.distinct().shuffled().take(3)
            for (opt in (others + w.farsi).shuffled()) {
                val b = button(opt, filled = false) { submit(opt == w.farsi, w.farsi) }
                buttons.add(b)
                area.addView(b, lp(6))
            }
        }
        area.addView(feedback, lp(10))

        // پخش خودکار (کمی صبر تا صفحه و موتور گفتار آماده شوند)
        area.postDelayed({
            if (!isFinishing && !isDestroyed && queue.getOrNull(idx) === w && isListening(mode)) {
                audio.playWord(w, { toast(it) })
            }
        }, 350)
    }

    private fun translate(w: WordEntity) {
        area.addView(label(AppLang.t("آوانگاری این واژه را بنویسید", "Write this word's transcription"), 12f, secondary = true, center = true), lp(8))
        area.addView(label(w.farsi, 24f, bold = true, center = true), lp(8))
        area.addView(label(metaOf(w), 11f, secondary = true, center = true), lp(4))
        val box: EditText = input(AppLang.t("آوانگاری (لاتین)", "Transcription (Latin)"))
        area.addView(box, lp(14))
        // ورودی صوتی: آوانگاری را بگویید تا نوشته شود (موتور تبدیل صدا به متن)
        area.addView(button(AppLang.t("🎤 گفتن آوانگاری", "🎤 Say the transcription"), filled = false) {
            stt.show(languageId = w.language.ifBlank { null }, scriptKey = SttScripts.LATIN) { pick ->
                box.setText(if (pick.ownScript) pick.searchText else pick.text)
                box.setSelection(box.text.length)
            }
        }, lp(6))
        val feedback = label("", 13f, bold = true, center = true)
        lateinit var check: Button
        check = button(AppLang.t("بررسی", "Check")) {
            val typed = TextNormalizer.normalize(box.text.toString())
            val ok = typed.isNotEmpty() && (typed == TextNormalizer.normalize(w.phonetic) || typed == w.termKey)
            record(w, ok)
            box.isEnabled = false
            check.isEnabled = false
            feedback.text = if (ok) AppLang.t("درست ✓", "Correct ✓") else AppLang.t("نادرست ✗  —  پاسخ: ${w.phonetic}", "Wrong ✗  —  answer: ${w.phonetic}")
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
        area.addView(label(AppLang.t("پایان تمرین", "Practice finished"), 18f, bold = true, center = true), lp(10))
        area.addView(label(AppLang.t("$score از $total درست", "$score of $total correct"), 22f, bold = true, center = true), lp(10))
        area.addView(label(StudyProgress.summaryLine(this), 12.5f, secondary = true, center = true), lp(6))
        val pct = if (total == 0) 0 else score * 100 / total
        area.addView(
            label(
                when {
                    pct >= 90 -> AppLang.t("عالی! 🌟", "Excellent! 🌟")
                    pct >= 60 -> AppLang.t("خوب بود؛ ادامه بده.", "Good; keep going.")
                    else -> AppLang.t("اشکال ندارد؛ اشتباه‌ها زودتر دوباره می‌آیند.", "No problem; mistakes come back sooner.")
                },
                13f, secondary = true, center = true
            ),
            lp(6)
        )
        area.addView(button(AppLang.t("تمرین تازه", "New practice")) { showSetup() }, lp(16))
    }
}
