package com.example.persianfontkeyboard.wordgame.ui

import android.view.View
import android.widget.CompoundButton
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.wordgame.data.GameSettings
import com.example.persianfontkeyboard.wordgame.data.WordMarkSettings
import com.example.persianfontkeyboard.wordgame.data.WordMarks
import kotlinx.coroutines.launch
import com.example.persianfontkeyboard.AppLang

private fun content(st: GameStyle): LinearLayout = LinearLayout(st.ctx).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(st.dp(18), st.dp(12), st.dp(18), st.dp(8))
    layoutDirection = AppLang.layoutDirection
    setBackgroundColor(st.surface)
}

private fun switchRow(st: GameStyle, title: String, on: Boolean, onChange: (Boolean) -> Unit): SwitchCompat =
    SwitchCompat(st.ctx).apply {
        text = title
        textSize = 13f
        setTextColor(st.text)
        isChecked = on
        minHeight = st.dp(48)
        setOnCheckedChangeListener { _: CompoundButton, v: Boolean -> onChange(v) }
    }

private fun radios(st: GameStyle, options: List<String>, selected: Int, onPick: (Int) -> Unit): RadioGroup =
    RadioGroup(st.ctx).apply {
        orientation = RadioGroup.VERTICAL
        options.forEachIndexed { i, t ->
            addView(RadioButton(st.ctx).apply {
                id = View.generateViewId()
                text = t
                textSize = 13f
                setTextColor(st.text)
                minHeight = st.dp(44)
                isChecked = i == selected
                setOnClickListener { onPick(i) }
            })
        }
    }

/** «پیشرفت یادگیری»: توزیع واژه‌ها در جعبه‌های مرور و واژه‌های یادگرفته‌شده در ۸ هفتهٔ اخیر. */
object GameProgressDialog {
    private fun bar(n: Int, max: Int): String {
        if (n <= 0 || max <= 0) return ""
        return "█".repeat(maxOf(1, (n * 20.0 / max).toInt()))
    }

    fun show(a: AppCompatActivity) {
        val sum = com.example.persianfontkeyboard.wordgame.data.GameSrs.summary(a, com.example.persianfontkeyboard.wordgame.domain.DailyChallenge.dayNumber())
        val sb = StringBuilder()
        if (sum.total == 0) {
            sb.append(AppLang.t("هنوز واژه‌ای در مرور فاصله‌دار نیست؛ چند مرحله را حل کنید.", "No word is in spaced review yet; solve a few levels."))
        } else {
            sb.append(AppLang.t("واژه‌های در حال یادگیری: ${sum.total}\nتسلط‌یافته (جعبهٔ ۴ به بالا): ${sum.mastered}\nموعد مرور امروز: ${sum.due}\n\n",
                "Words in learning: ${sum.total}\nMastered (box 4+): ${sum.mastered}\nDue today: ${sum.due}\n\n"))
            sb.append(AppLang.t("جعبه‌های مرور:\n", "Review boxes:\n"))
            val maxBox = sum.boxes.maxOrNull() ?: 0
            sum.boxes.forEachIndexed { i, n -> sb.append("${i}: ${bar(n, maxBox)} $n\n") }
            sb.append(AppLang.t("\nواژه‌های تازه در هر هفته (از قدیمی به جدید):\n", "\nNew words per week (oldest to newest):\n"))
            val maxWeek = sum.learnedPerWeek.maxOrNull() ?: 0
            sum.learnedPerWeek.forEachIndexed { i, n -> sb.append("${i + 1}: ${bar(n, maxWeek)} $n\n") }
        }
        AlertDialog.Builder(a)
            .setTitle(AppLang.t("📈 پیشرفت یادگیری", "📈 Learning progress"))
            .setMessage(sb.toString())
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .show()
    }
}

/** رتبهٔ هفتگیِ مسابقه (آنلاین، بی‌دردسر: بدون ورود یا آفلاین خالی می‌ماند). */
object WeeklyBoardDialog {
    fun show(a: AppCompatActivity) {
        val weekId = com.example.persianfontkeyboard.wordgame.domain.WeeklyChallenge.weekId(com.example.persianfontkeyboard.wordgame.domain.DailyChallenge.dayNumber())
        val dlg = AlertDialog.Builder(a)
            .setTitle(AppLang.t("📊 رتبهٔ هفتگی", "📊 Weekly ranking"))
            .setMessage(AppLang.t("در حال بارگیری…", "Loading…"))
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .show()
        a.lifecycleScope.launch {
            val rows = com.example.persianfontkeyboard.wordgame.data.WeeklyBoard.top(weekId)
            dlg.setMessage(
                if (rows.isEmpty()) AppLang.t("هنوز امتیازی ثبت نشده (یا وارد حساب نشده‌اید یا آفلاین هستید).", "No score yet (or you're signed out or offline).")
                else rows.joinToString("\n") { "${it.rank}. ${it.username}${if (it.isMe) " ⭐" else ""} — ${it.score} (${it.solved}/${com.example.persianfontkeyboard.wordgame.domain.WeeklyChallenge.SIZE})" }
            )
        }
    }
}

/** انتخاب دیکشنری و برچسبِ بازی (خالی = همه). */
object GameFilters {
    fun pickDictionary(a: AppCompatActivity, onDone: () -> Unit) {
        a.lifecycleScope.launch {
            val list = try { com.example.persianfontkeyboard.dictionary.DictionaryRepository.get(a).allDictionaries() } catch (e: Exception) { emptyList() }
            val names = (listOf(AppLang.t("همهٔ دیکشنری‌ها", "All dictionaries")) + list.map { "${it.dictionary.name} (${it.wordCount})" }).toTypedArray()
            AlertDialog.Builder(a)
                .setTitle(AppLang.t("بازی فقط با واژه‌های این دیکشنری", "Play only with this dictionary's words"))
                .setItems(names) { _, i ->
                    GameSettings.setDictFilter(a, if (i == 0) "" else list[i - 1].dictionary.id)
                    onDone()
                }
                .show()
        }
    }

    fun pickTag(a: AppCompatActivity, onDone: () -> Unit) {
        a.lifecycleScope.launch {
            val tags = try { com.example.persianfontkeyboard.wordgame.data.GameRepository.get(a).source.tags() } catch (e: Exception) { emptyList() }
            if (tags.isEmpty()) {
                android.widget.Toast.makeText(a, AppLang.t("هنوز واژه‌ای برچسب ندارد.", "No word has a tag yet."), android.widget.Toast.LENGTH_SHORT).show()
                return@launch
            }
            val names = (listOf(AppLang.t("همهٔ برچسب‌ها", "All tags")) + tags).toTypedArray()
            AlertDialog.Builder(a)
                .setTitle(AppLang.t("بازی فقط با واژه‌های این برچسب", "Play only with words of this tag"))
                .setItems(names) { _, i ->
                    GameSettings.setTagFilter(a, if (i == 0) "" else tags[i - 1])
                    onDone()
                }
                .show()
        }
    }
}

/** «چرا این واژه‌ها در بازی نیستند؟»: فهرست واژه‌های ردشده با دلیل؛ لمس هر واژه صفحهٔ ویرایشش را باز می‌کند. */
object SkippedWordsDialog {
    private fun reasonText(r: com.example.persianfontkeyboard.wordgame.domain.SkipReason): String = when (r) {
        com.example.persianfontkeyboard.wordgame.domain.SkipReason.MULTI_WORD -> AppLang.t("چندکلمه‌ای", "multi-word")
        com.example.persianfontkeyboard.wordgame.domain.SkipReason.TOO_SHORT -> AppLang.t("کمتر از ۲ حرف", "fewer than 2 letters")
        com.example.persianfontkeyboard.wordgame.domain.SkipReason.TOO_LONG -> AppLang.t("بیش از ۱۴ حرف", "more than 14 letters")
        com.example.persianfontkeyboard.wordgame.domain.SkipReason.NO_CLUE -> AppLang.t("بدون معنی و آوانگاری", "no meaning or transcription")
        com.example.persianfontkeyboard.wordgame.domain.SkipReason.SCRIPT_MISMATCH -> AppLang.t("ناسازگار با خط", "doesn't match the script")
        com.example.persianfontkeyboard.wordgame.domain.SkipReason.DUPLICATE -> AppLang.t("تکراری", "duplicate")
    }

    fun show(a: AppCompatActivity, words: List<com.example.persianfontkeyboard.wordgame.domain.SkippedWord>) {
        val shown = words.take(100)
        val st = GameStyle(a)
        val mode = GameSettings.skippedFontMode(a)

        // هر ردیف: خودِ واژه (بالا) و دلیلِ کنارگذاشتنش (پایین)، هر دو با فونتِ انتخابیِ کاربر
        val adapter = object : android.widget.ArrayAdapter<com.example.persianfontkeyboard.wordgame.domain.SkippedWord>(a, 0, shown) {
            override fun getView(position: Int, convertView: View?, parent: android.view.ViewGroup): View {
                val w = getItem(position)!!
                val reason = reasonText(w.reason)
                val row = LinearLayout(a).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(st.dp(20), st.dp(10), st.dp(20), st.dp(10))
                    layoutDirection = AppLang.layoutDirection
                }
                row.addView(TextView(a).apply {
                    text = w.term
                    textSize = 18f
                    typeface = GameFonts.typefaceForText(a, mode, w.term)
                    setTextColor(st.text)
                    textDirection = View.TEXT_DIRECTION_FIRST_STRONG
                })
                row.addView(TextView(a).apply {
                    text = reason
                    textSize = 12.5f
                    typeface = GameFonts.typefaceForText(a, mode, reason)
                    setTextColor(st.secondary)
                    textDirection = View.TEXT_DIRECTION_FIRST_STRONG
                })
                return row
            }
        }
        val fontName = if (mode == GameSettings.FONT_SYSTEM) AppLang.t("فونت گوشی", "Phone font") else AppLang.t("فونت برنامه", "App font")
        AlertDialog.Builder(a)
            .setTitle(AppLang.t("واژه‌های کنارگذاشته‌شده (${words.size})", "Words set aside (${words.size})"))
            .setAdapter(adapter) { _, i ->
                a.startActivity(
                    android.content.Intent(a, com.example.persianfontkeyboard.dictionary.AddEditWordActivity::class.java)
                        .putExtra(com.example.persianfontkeyboard.dictionary.AddEditWordActivity.EXTRA_WORD_ID, shown[i].id)
                )
            }
            // کاربر همین‌جا فونت نمایش واژه و دلیل را عوض می‌کند (پیش‌فرض: فونت برنامه)
            .setNeutralButton(AppLang.t("🔤 فونت: $fontName", "🔤 Font: $fontName")) { _, _ ->
                GameSettings.setSkippedFontMode(
                    a,
                    if (mode == GameSettings.FONT_SYSTEM) GameSettings.FONT_APP else GameSettings.FONT_SYSTEM
                )
                show(a, words)
            }
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .show()
    }
}

/** تنظیمات بازی: فونت، روش ساخت واژه، سرنخ، اندازهٔ مهره، لرزش، زمان‌سنج و جلوه‌های تصویری. */
object GameSettingsDialog {
    fun show(a: AppCompatActivity, onChanged: () -> Unit, onReload: () -> Unit = {}) {
        val st = GameStyle(a)
        val box = content(st)
        box.addView(st.label(AppLang.t("فونت حروف", "Letter font"), 13.5f, bold = true))
        box.addView(radios(st, listOf(AppLang.t("فونت برنامه (دبیره‌ها؛ پیشنهادی)", "App font (scripts; recommended)"), AppLang.t("فونت پیش‌فرض گوشی", "The phone's default font")), GameSettings.fontMode(a)) {
            GameSettings.setFontMode(a, it); onChanged()
        })
        box.addView(st.label(AppLang.t("فونت واژه‌های کنارگذاشته‌شده و دلیلشان", "Font of set-aside words and their reasons"), 13.5f, bold = true), st.lp(10))
        box.addView(radios(st, listOf(AppLang.t("فونت برنامه (پیش‌فرض)", "App font (default)"), AppLang.t("فونت پیش‌فرض گوشی", "The phone's default font")), GameSettings.skippedFontMode(a)) {
            GameSettings.setSkippedFontMode(a, it); onChanged()
        })
        box.addView(st.label(AppLang.t("روش ساخت واژه", "How to build the word"), 13.5f, bold = true), st.lp(10))
        box.addView(radios(st, listOf(AppLang.t("لمس مهره‌ها به ترتیب", "Tap the tiles in order"), AppLang.t("وصل‌کردن مهره‌ها با کشیدن انگشت (مناسب خط‌های پیوسته)", "Connect the tiles by dragging a finger (good for connected scripts)")), GameSettings.inputMode(a)) {
            GameSettings.setInputMode(a, it); onChanged()
        })
        box.addView(st.label(AppLang.t("سرنخ اصلی مرحله", "Main clue of the level"), 13.5f, bold = true), st.lp(10))
        box.addView(radios(st, listOf(AppLang.t("خودکار (آوانگاری اگر بود)", "Automatic (transcription if available)"), AppLang.t("معنی", "Meaning"), AppLang.t("آوانگاری", "Transcription")), GameSettings.clueMode(a)) {
            GameSettings.setClueMode(a, it); onChanged()
        })
        box.addView(st.label(AppLang.t("ترتیب مرحله‌ها", "Order of the levels"), 13.5f, bold = true), st.lp(10))
        box.addView(radios(st, listOf(AppLang.t("از واژهٔ کوتاه به بلند", "From short to long words"), AppLang.t("پرکاربردها اول (واژگان رسمی و پراطلاعات)", "Common words first (official and well-documented)")), GameSettings.levelOrder(a)) {
            GameSettings.setLevelOrder(a, it); onReload()
        })
        val dictBtn = st.button("", filled = false) {}
        fun dictLabel(name: String) = AppLang.t("📚 دیکشنری بازی: ", "📚 Game dictionary: ") + name
        dictBtn.text = dictLabel(if (GameSettings.dictFilter(a).isEmpty()) AppLang.t("همه", "All") else GameSettings.dictFilter(a))
        dictBtn.setOnClickListener {
            a.lifecycleScope.launch {
                val list = try { com.example.persianfontkeyboard.dictionary.DictionaryRepository.get(a).allDictionaries() } catch (e: Exception) { emptyList() }
                val names = (listOf(AppLang.t("همهٔ دیکشنری‌ها", "All dictionaries")) + list.map { "${it.dictionary.name} (${it.wordCount})" }).toTypedArray()
                AlertDialog.Builder(a)
                    .setTitle(AppLang.t("بازی فقط با واژه‌های این دیکشنری", "Play only with this dictionary's words"))
                    .setItems(names) { _, i ->
                        val id = if (i == 0) "" else list[i - 1].dictionary.id
                        GameSettings.setDictFilter(a, id)
                        dictBtn.text = dictLabel(if (i == 0) AppLang.t("همه", "All") else list[i - 1].dictionary.name)
                        onReload()
                    }
                    .show()
            }
        }
        box.addView(dictBtn, st.lp(6))
        box.addView(st.label(AppLang.t("اندازهٔ حروف روی مهره‌ها", "Size of letters on the tiles"), 13.5f, bold = true), st.lp(10))
        box.addView(SeekBar(a).apply {
            max = 60
            progress = GameSettings.tileScalePercent(a) - 80
            contentDescription = AppLang.t("اندازهٔ حروف", "Letter size")
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) { GameSettings.setTileScalePercent(a, 80 + p); onChanged() }
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        })
        box.addView(switchRow(st, AppLang.t("لرزش هنگام درست/غلط", "Vibration on correct/wrong"), GameSettings.haptics(a)) { GameSettings.setHaptics(a, it) }, st.lp(6))
        box.addView(switchRow(st, AppLang.t("نمایش زمان‌سنج", "Show timer"), GameSettings.showTimer(a)) { GameSettings.setShowTimer(a, it); onChanged() })
        box.addView(switchRow(st, AppLang.t("جلوه‌های تصویری (انیمیشن مهره‌ها و کاغذرنگی)", "Visual effects (tile animations and confetti)"), GameSettings.effects(a)) { GameSettings.setEffects(a, it); onChanged() })
        box.addView(st.label(AppLang.t("صدا و دست‌خط", "Voice and handwriting"), 13.5f, bold = true), st.lp(12))
        box.addView(switchRow(st, AppLang.t("پخش خودکار تلفظ پس از حل درست (موتور گفتار)", "Auto-play the pronunciation after a correct solve (speech engine)"), GameSettings.autoSpeak(a)) { GameSettings.setAutoSpeak(a, it) })
        box.addView(switchRow(st, AppLang.t("دکمه‌های صدا به متن: پاسخ با صدا و تمرین تلفظ", "Speech-to-text buttons: answer by voice and pronunciation practice"), GameSettings.voiceAnswer(a)) { GameSettings.setVoiceAnswer(a, it); onChanged() })
        box.addView(switchRow(st, AppLang.t("دکمهٔ پاسخ با دست‌خط (تطبیق با دست‌خط‌های موجود)", "Answer-by-handwriting button (matching existing handwritings)"), GameSettings.handwritingAnswer(a)) { GameSettings.setHandwritingAnswer(a, it); onChanged() })
        box.addView(switchRow(st, AppLang.t("حالت شنیداری: سرنخ فقط تلفظ است (حرف‌ها را از روی صدا بچینید)", "Listening mode: the clue is only the pronunciation (arrange the letters by ear)"), GameSettings.audioClue(a)) { GameSettings.setAudioClue(a, it); onChanged() })
        box.addView(switchRow(st, AppLang.t("حالت املا: تلفظ را بشنوید و واژه را با کیبورد بنویسید (کیبورد اختصاصی برنامه برای دبیره‌هایی که دارند)", "Dictation mode: hear the word and type it (the app's own keyboard for scripts that have one)"), GameSettings.dictation(a)) { GameSettings.setDictation(a, it); onChanged() })
        box.addView(switchRow(st, AppLang.t("یادآور روزانهٔ مرور واژه‌های بازی (ساعت ۱۹، فقط وقتی واژه‌ای آماده باشد)", "Daily game-word review reminder (7 PM, only when words are due)"), com.example.persianfontkeyboard.wordgame.data.GameReviewReminder.isEnabled(a)) { on ->
            if (on && android.os.Build.VERSION.SDK_INT >= 33 &&
                a.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                a.requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 4311)
            }
            com.example.persianfontkeyboard.wordgame.data.GameReviewReminder.setEnabled(a, on)
        })
        box.addView(st.button(AppLang.t("🏷 برچسب بازی", "🏷 Game tag"), filled = false) { GameFilters.pickTag(a) { onReload() } }, st.lp(4))
        box.addView(st.button(AppLang.t("🔊 موتور گفتار (صدا، سرعت، زبان)", "🔊 Speech engine (voice, speed, language)"), filled = false) {
            a.startActivity(android.content.Intent(a, com.example.persianfontkeyboard.dictionary.SpeechEngineActivity::class.java))
        }, st.lp(6))
        box.addView(st.button(AppLang.t("🎤 موتور صدا به متن", "🎤 Speech-to-text engine"), filled = false) {
            a.startActivity(android.content.Intent(a, com.example.persianfontkeyboard.dictionary.SttEngineActivity::class.java))
        }, st.lp(4))
        box.addView(st.button(AppLang.t("✍ تنظیمات نمایش دست‌خط واژه‌ها", "✍ Word handwriting display settings"), filled = false) {
            com.example.persianfontkeyboard.handwriting.HandwritingUi.showSettingsDialog(a)
        }, st.lp(4))
        box.addView(st.button(AppLang.t("تنظیمات تیک واژه‌ها (درست ✓ / خطا ✗)", "Word tick settings (correct ✓ / wrong ✗)"), filled = false) {
            WordMarkSettingsDialog.show(a) { onChanged() }
        }, st.lp(8))
        AlertDialog.Builder(a)
            .setTitle(AppLang.t("تنظیمات بازی واژگان", "Word game settings"))
            .setView(ScrollView(a).apply { addView(box) })
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .show()
    }
}

/**
 * تنظیم تیک واژه‌ها؛ از همهٔ بخش‌ها (بازی، کارت‌های مرور، واژهٔ روز، کوییز، فرهنگ واژگان) باز می‌شود.
 * خاموش‌بودن یعنی هم ثبت و هم نمایش تیک متوقف می‌شود.
 */
object WordMarkSettingsDialog {
    fun show(a: AppCompatActivity, onChanged: () -> Unit = {}) {
        val st = GameStyle(a)
        val box = content(st)
        val sourceSwitches = ArrayList<SwitchCompat>()
        fun refreshEnabled(on: Boolean) = sourceSwitches.forEach { it.isEnabled = on }

        box.addView(st.label(AppLang.t("کنار هر واژه‌ای که تمرین کرده‌اید، تیک «درست» یا «خطا» ثبت می‌شود.", "Next to each word you've practiced, a “correct” or “wrong” tick is recorded."), 12f, dim = true))
        box.addView(switchRow(st, AppLang.t("ثبت و نمایش تیک واژه‌ها", "Record and show word ticks"), WordMarkSettings.enabled(a)) {
            WordMarkSettings.setEnabled(a, it); refreshEnabled(it); onChanged()
        }, st.lp(6))
        box.addView(st.label(AppLang.t("بخش‌هایی که تیک دارند", "Sections that have ticks"), 13f, bold = true), st.lp(8))
        for (s in WordMarkSettings.SOURCES) {
            val sw = switchRow(st, s.title, WordMarkSettings.sourceEnabled(a, s.id)) {
                WordMarkSettings.setSourceEnabled(a, s.id, it); onChanged()
            }
            sw.isEnabled = WordMarkSettings.enabled(a)
            sourceSwitches.add(sw)
            box.addView(sw)
        }
        box.addView(st.label(AppLang.t("نوع تیک‌های نمایش‌داده‌شده", "Type of ticks shown"), 13f, bold = true), st.lp(8))
        box.addView(switchRow(st, AppLang.t("✓ درست", "✓ Correct"), WordMarkSettings.showCorrect(a)) { WordMarkSettings.setShowCorrect(a, it); onChanged() })
        box.addView(switchRow(st, AppLang.t("✗ خطا", "✗ Wrong"), WordMarkSettings.showWrong(a)) { WordMarkSettings.setShowWrong(a, it); onChanged() })

        val counts: TextView = st.label("", 12f, dim = true)
        box.addView(counts, st.lp(8))
        a.lifecycleScope.launch {
            try {
                val (ok, bad) = WordMarks.counts(a)
                counts.text = AppLang.t("تیک‌های ذخیره‌شده: $ok درست، $bad خطا", "Saved ticks: $ok correct, $bad wrong")
            } catch (e: Exception) {
                counts.text = ""
            }
        }
        box.addView(st.button(AppLang.t("پاک‌کردن همهٔ تیک‌ها", "Clear all ticks"), filled = false) {
            AlertDialog.Builder(a)
                .setMessage(AppLang.t("همهٔ تیک‌های درست و خطا پاک شود؟ این کار برگشت‌پذیر نیست.", "Clear all correct and wrong ticks? This can't be undone."))
                .setPositiveButton(AppLang.t("پاک کن", "Clear")) { _, _ ->
                    a.lifecycleScope.launch { WordMarks.clearAll(a); counts.text = AppLang.t("تیک‌های ذخیره‌شده: ۰", "Saved ticks: 0"); onChanged() }
                }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                .show()
        }, st.lp(8))
        AlertDialog.Builder(a)
            .setTitle(AppLang.t("تیک واژه‌ها", "Word ticks"))
            .setView(ScrollView(a).apply { addView(box) })
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .show()
    }
}
