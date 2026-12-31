package com.example.persianfontkeyboard.wordgame.ui

import com.example.persianfontkeyboard.physical.showPersian
import android.animation.ValueAnimator
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.AdapterView
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import com.example.persianfontkeyboard.dictionary.DictionaryHubActivity
import com.example.persianfontkeyboard.wordgame.data.GameSettings
import com.example.persianfontkeyboard.wordgame.data.WordMarkSettings
import com.example.persianfontkeyboard.wordgame.data.WordMarks
import com.example.persianfontkeyboard.wordgame.domain.Achievements
import com.example.persianfontkeyboard.wordgame.domain.GameCatalog
import com.example.persianfontkeyboard.wordgame.domain.GameMode
import com.example.persianfontkeyboard.wordgame.domain.GameText
import com.example.persianfontkeyboard.wordgame.domain.HintType
import com.example.persianfontkeyboard.wordgame.domain.LevelSet
import com.example.persianfontkeyboard.wordgame.domain.PlayKey
import com.example.persianfontkeyboard.wordgame.domain.PlayerStats
import com.example.persianfontkeyboard.wordgame.domain.Progression
import com.example.persianfontkeyboard.AppLang

private fun scroll(st: GameStyle, inner: LinearLayout): ScrollView = ScrollView(st.ctx).apply {
    isFillViewport = true
    addView(inner, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
}

private fun column(st: GameStyle): LinearLayout = LinearLayout(st.ctx).apply {
    orientation = LinearLayout.VERTICAL
    layoutDirection = AppLang.layoutDirection
    setPadding(st.dp(14), st.dp(12), st.dp(14), st.dp(24))
}

private fun fmtTime(ms: Long): String {
    val sec = (ms / 1000).toInt()
    return "%d:%02d".format(sec / 60, sec % 60)
}

private fun progressBar(st: GameStyle, max: Int, value: Int, tint: Int, desc: String): ProgressBar =
    ProgressBar(st.ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
        this.max = max.coerceAtLeast(1)
        progress = value.coerceIn(0, this.max)
        progressTintList = ColorStateList.valueOf(tint)
        contentDescription = desc
    }

/** کارت رتبه و آمار بازیکن: رتبه، نوار XP، روزهای پیاپی، زنجیرهٔ بی‌خطا و دستاوردها. */
private fun statsCard(st: GameStyle, s: PlayerStats, onOpen: () -> Unit): LinearLayout {
    val card = st.elevatedCard()
    val head = LinearLayout(st.ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    head.addView(st.label(s.rankTitle, 16f, bold = true), st.lp(0, 1f))
    head.addView(st.chip(AppLang.t("سطح ${s.level}", "Level ${s.level}"), st.accent, st.onAccent))
    card.addView(head)
    card.addView(progressBar(st, 1000, (s.levelProgress * 1000).toInt(), st.accent, AppLang.t("پیشرفت سطح", "Level progress")), st.lp(8))
    card.addView(st.label(AppLang.t("${s.xp} XP  ·  ${s.xpToNext} تا سطح بعد", "${s.xp} XP  ·  ${s.xpToNext} to the next level"), 11.5f, dim = true), st.lp(2))
    val chips = LinearLayout(st.ctx).apply { orientation = LinearLayout.HORIZONTAL }
    val m = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = st.dp(6) }
    chips.addView(
        st.chip(AppLang.t("🔥 ${s.streak} روز", "🔥 ${s.streak} days"), if (s.streak > 0) st.withAlpha(st.orange, 60) else st.withAlpha(st.secondary, 40), st.text),
        m
    )
    chips.addView(
        st.chip(AppLang.t("⚡ زنجیره ${s.combo}", "⚡ Streak ${s.combo}"), if (s.combo > 0) st.withAlpha(st.gold, 70) else st.withAlpha(st.secondary, 40), st.text),
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = st.dp(6) }
    )
    chips.addView(st.chip("🏆 ${s.achievements.size}/${Achievements.all.size}", st.withAlpha(st.accent, 50), st.text))
    card.addView(chips, st.lp(10))
    card.addView(st.button(AppLang.t("📊 آمار و دستاوردها", "📊 Stats and achievements"), filled = false) { onOpen() }, st.lp(8))
    return card
}

/** کارت یک شیوهٔ بازی (چالش روزانه، مرور…). */
private fun modeCard(
    st: GameStyle, icon: String, title: String, sub: String,
    accent: Int, enabled: Boolean, onClick: () -> Unit
): LinearLayout = LinearLayout(st.ctx).apply {
    orientation = LinearLayout.VERTICAL
    background = st.gradientBg(st.withAlpha(accent, if (enabled) 70 else 25), st.withAlpha(accent, if (enabled) 28 else 12), 16, st.withAlpha(accent, 120))
    setPadding(st.dp(12), st.dp(10), st.dp(12), st.dp(10))
    minimumHeight = st.dp(84)
    alpha = if (enabled) 1f else 0.7f
    isClickable = true
    isFocusable = true
    contentDescription = "$title. $sub"
    addView(st.label("$icon $title", 13.5f, bold = true))
    addView(st.label(sub, 11.5f, dim = true), st.lp(3))
    setOnClickListener { onClick() }
}

// =====================================================================================
// صفحهٔ شروع: رتبه + انتخاب زبان و خط (خودکار از دادهٔ برنامه)
// =====================================================================================
class HubScreen(private val st: GameStyle, private val vm: WordGameViewModel) {
    private val col = column(st)
    val view: View = scroll(st, col)

    private var selLang: String? = null
    private var selScript: String? = null
    private var lastPre: PlayKey? = null

    fun render(s: HubState) {
        col.removeAllViews()
        col.addView(st.label(AppLang.t("بازی واژگان و آموزش دبیره ایرانی", "Word game and Iranian script lessons"), 20f, bold = true))
        col.addView(
            st.label(AppLang.t("حروف درهم‌ریختهٔ یک واژه را به ترتیب درست کنار هم بگذارید و دبیره‌ها و واژه‌های باستانی را یاد بگیرید.", "Put the scrambled letters of a word in the right order and learn ancient scripts and words."), 12.5f, dim = true),
            st.lp(4)
        )
        col.addView(st.button(AppLang.t("📘 آموزش دبیره ایرانی (گام‌ها) و مبدل خط", "📘 Learn the Iranian script and converter")) {
            col.context.startActivity(Intent(col.context, com.example.persianfontkeyboard.wordgame.learn.IraniLearnActivity::class.java))
        }, st.lp(12))
        s.stats?.let { stats ->
            col.addView(statsCard(st, stats) { (st.ctx as? AppCompatActivity)?.let { GameStatsDialog.show(it) } }, st.lp(12))
            col.addView(st.button(AppLang.t("🏅 رتبه‌بندی بازیکنان", "🏅 Player leaderboard"), filled = false) {
                (st.ctx as? AppCompatActivity)?.let { GameLeaderboardDialog.show(it) }
            }, st.lp(8))
        }
        val cat = s.catalog
        when {
            s.loading && cat == null -> col.addView(st.label(AppLang.t("در حال خواندن دیکشنری…", "Reading the dictionary…"), 13f, center = true), st.lp(24))
            s.error != null -> {
                col.addView(st.label(s.error, 13f, center = true), st.lp(24))
                col.addView(st.button(AppLang.t("تلاش دوباره", "Try again")) { vm.refreshHub() }, st.lp(10))
            }
            cat == null || cat.isEmpty -> {
                val c = st.card()
                c.addView(st.label(AppLang.t("دیکشنری خالی است", "The dictionary is empty"), 14f, bold = true))
                c.addView(st.label(AppLang.t("بازی از واژه‌های فرهنگ واژگان ساخته می‌شود. چند واژه (با معنی یا آوانگاری) بیفزایید یا یک دیکشنری دریافت کنید.", "The game is built from the dictionary's words. Add a few words (with a meaning or transcription) or download a dictionary."), 12.5f, dim = true), st.lp(4))
                col.addView(c, st.lp(16))
                col.addView(st.button(AppLang.t("باز کردن فرهنگ واژگان", "Open the dictionary")) {
                    col.context.startActivity(Intent(col.context, DictionaryHubActivity::class.java))
                }, st.lp(10))
            }
            else -> renderPicker(s, cat)
        }
    }

    private fun renderPicker(s: HubState, full: GameCatalog) {
        // پیش‌فرض: همهٔ زبان‌ها و خط‌های فرهنگ واژگان (حتی بی‌واژه)؛ کاربر می‌تواند فقط دارای واژه‌ها را ببیند
        val onlyWords = GameSettings.onlyWithWords(st.ctx)
        val cat = if (onlyWords) full.onlyWithWords() else full
        if (s.preselect != lastPre || selLang == null || cat.language(selLang!!) == null) {
            lastPre = s.preselect
            selLang = s.preselect?.language?.takeIf { cat.language(it) != null } ?: cat.languages.first().languageId
            selScript = s.preselect?.takeIf { it.language == selLang }?.script
        }
        s.cont?.let { c ->
            col.addView(st.button(AppLang.t("▶ ادامه: ${c.title}", "▶ Continue: ${c.title}")) { vm.continueGame() }, st.lp(14))
        }
        val card = st.elevatedCard()
        val scriptTotal = full.languages.sumOf { it.scripts.size }
        card.addView(
            st.label(
                AppLang.t(
                    "${full.languages.size} زبان · $scriptTotal خط · ${full.totalWordRows} واژه در فرهنگ واژگان",
                    "${full.languages.size} languages · $scriptTotal scripts · ${full.totalWordRows} words in the dictionary"
                ), 11.5f, dim = true
            )
        )
        card.addView(st.label(AppLang.t("زبان", "Language"), 12.5f, bold = true), st.lp(8))
        val langs = cat.languages
        fun count(n: Int) = if (n > 0) AppLang.t("$n واژه", "$n words") else AppLang.t("هنوز بی‌واژه", "no words yet")
        val langSp: Spinner = st.spinner(langs.map { "${it.nameFa} (${it.nameEn}) — ${count(it.wordRows)}" })
        langSp.setSelection(langs.indexOfFirst { it.languageId == selLang }.coerceAtLeast(0))
        card.addView(langSp, st.lp(4))
        card.addView(st.label(AppLang.t("خط", "Script"), 12.5f, bold = true), st.lp(10))
        val scriptHolder = LinearLayout(st.ctx).apply { orientation = LinearLayout.VERTICAL }
        card.addView(scriptHolder, st.lp(4))
        val info = st.label("", 12f, dim = true)
        card.addView(info, st.lp(8))
        val addWords = st.button(AppLang.t("➕ افزودن واژه یا دریافت دیکشنری", "➕ Add words or download a dictionary"), filled = false) {
            col.context.startActivity(Intent(col.context, DictionaryHubActivity::class.java))
        }
        card.addView(addWords, st.lp(6))
        val onlySwitch = SwitchCompat(st.ctx).apply {
            text = AppLang.t("فقط زبان‌ها و خط‌های دارای واژه", "Only languages and scripts that have words")
            textSize = 12.5f
            setTextColor(st.text)
            isChecked = onlyWords
            minHeight = st.dp(44)
        }
        card.addView(onlySwitch, st.lp(6))
        // انتخاب دیکشنری و برچسب (مثلاً «فقط واژه‌های ایزدان») همین‌جا؛ شمارش‌ها بر پایهٔ همین انتخاب است
        val dictOn = GameSettings.dictFilter(st.ctx).isNotEmpty()
        val tagOn = GameSettings.tagFilter(st.ctx)
        (st.ctx as? AppCompatActivity)?.let { a ->
            card.addView(st.button(AppLang.t("📚 دیکشنری: ", "📚 Dictionary: ") + (if (dictOn) AppLang.t("انتخاب‌شده", "selected") else AppLang.t("همه", "all")), filled = false) {
                GameFilters.pickDictionary(a) { vm.reloadAfterSettings() }
            }, st.lp(6))
            card.addView(st.button(AppLang.t("🏷 برچسب: ", "🏷 Tag: ") + (if (tagOn.isEmpty()) AppLang.t("همه", "all") else tagOn), filled = false) {
                GameFilters.pickTag(a) { vm.reloadAfterSettings() }
            }, st.lp(4))
        }

        fun updateInfo() {
            val lang = cat.language(selLang ?: return) ?: return
            val n = lang.scripts.firstOrNull { it.key.script == selScript }?.wordRows ?: 0
            info.text = if (n > 0) {
                AppLang.t("واژه‌های ناسازگار با خط یا بدون سرنخ خودکار کنار گذاشته می‌شوند.", "Words that don't match the script or have no automatic clue are set aside.")
            } else {
                AppLang.t(
                    "برای این زبان و خط هنوز واژه‌ای نیست. هر واژه‌ای که به دیکشنری‌های آفلاین، آنلاین یا دانلودیِ همین زبان و خط افزوده شود خودکار به بازی می‌آید.",
                    "There is no word for this language and script yet. Any word added to the offline, online or downloaded dictionaries of this language and script comes to the game automatically."
                )
            }
            addWords.visibility = if (n > 0) View.GONE else View.VISIBLE
        }

        fun fillScripts() {
            scriptHolder.removeAllViews()
            val lang = cat.language(selLang ?: return) ?: return
            val sp = st.spinner(lang.scripts.map { sc ->
                val name = com.example.persianfontkeyboard.ScriptNames.label(sc.key.script).ifBlank { AppLang.t("خط نامشخص", "Unknown script") }
                "$name — ${count(sc.wordRows)}"
            })
            val idx = lang.scripts.indexOfFirst { it.key.script == selScript }.coerceAtLeast(0)
            sp.setSelection(idx)
            selScript = lang.scripts[idx].key.script
            sp.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                    selScript = lang.scripts[pos].key.script
                    updateInfo()
                }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
            scriptHolder.addView(sp)
            updateInfo()
        }
        fillScripts()
        langSp.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if (langs[pos].languageId != selLang) {
                    selLang = langs[pos].languageId
                    selScript = null
                    fillScripts()
                }
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        onlySwitch.setOnCheckedChangeListener { _, v ->
            GameSettings.setOnlyWithWords(st.ctx, v)
            render(s)
        }
        col.addView(card, st.lp(14))
        col.addView(st.button(AppLang.t("شروع بازی", "Start the game")) {
            val l = selLang ?: return@button
            vm.selectPlay(PlayKey(l, selScript.orEmpty()))
        }, st.lp(12))
    }
}

// =====================================================================================
// فهرست مرحله‌ها
// =====================================================================================
class LevelsScreen(private val st: GameStyle, private val vm: WordGameViewModel) {
    private val col = column(st)
    val view: View = scroll(st, col)

    fun render(s: LevelsState) {
        col.removeAllViews()
        col.addView(st.label(s.title, 17f, bold = true))
        if (s.loading) {
            col.addView(st.label(AppLang.t("در حال ساخت مرحله‌ها…", "Building the levels…"), 13f, center = true), st.lp(24))
            return
        }
        val set = s.set
        if (set == null || set.isEmpty) {
            val c = st.card()
            c.addView(st.label(s.message ?: AppLang.t("مرحله‌ای نیست.", "There is no level."), 13f))
            col.addView(c, st.lp(16))
            if (set != null && set.totalRows == 0) {
                col.addView(st.button(AppLang.t("➕ افزودن واژه یا دریافت دیکشنری", "➕ Add words or download a dictionary")) {
                    col.context.startActivity(Intent(col.context, DictionaryHubActivity::class.java))
                }, st.lp(10))
            }
            col.addView(st.button(AppLang.t("بازگشت و انتخاب زبان/خط دیگر", "Go back and choose another language/script"), filled = false) { vm.onBack() }, st.lp(10))
            return
        }
        val sum = s.summary
        val head = st.elevatedCard()
        if (sum != null) {
            head.addView(st.label(AppLang.t("امتیاز کل: ${sum.totalScore}   ·   ★ ${sum.stars}", "Total score: ${sum.totalScore}   ·   ★ ${sum.stars}"), 15f, bold = true))
            head.addView(st.label(AppLang.t("${sum.solved} از ${sum.totalLevels} مرحله حل شده", "${sum.solved} of ${sum.totalLevels} levels solved"), 12f, dim = true), st.lp(2))
            head.addView(progressBar(st, sum.totalLevels, sum.solved, st.accent, AppLang.t("پیشرفت: ${sum.solved} از ${sum.totalLevels}", "Progress: ${sum.solved} of ${sum.totalLevels}")), st.lp(8))
            if (sum.solved > 0) {
                val extra = StringBuilder(AppLang.t("میانگین زمان ${fmtTime(sum.avgTimeMs)}", "Average time ${fmtTime(sum.avgTimeMs)}"))
                sum.accuracyPercent?.let { extra.append(AppLang.t("   ·   دقت $it٪", "   ·   Accuracy $it%")) }
                head.addView(st.label(extra.toString(), 11.5f, dim = true), st.lp(6))
            }
        }
        val hwCount = set.words.count { it.hasHandwriting }
        if (hwCount > 0) {
            head.addView(st.label(AppLang.t("✍ $hwCount واژهٔ این بازی دست‌خط اختصاصی دارند.", "✍ $hwCount words of this game have their own handwriting."), 11.5f, dim = true), st.lp(6))
        }
        col.addView(head, st.lp(10))
        col.addView(st.button(AppLang.t("▶ ادامه از مرحلهٔ پیشنهادی", "▶ Continue from the suggested level")) { vm.resumeLevel() }, st.lp(10))

        // شیوه‌های بازی: چالش روزانه و مرور واژه‌های سخت
        val modes = LinearLayout(st.ctx).apply { orientation = LinearLayout.HORIZONTAL }
        val dailySub = when {
            s.dailyIndex < 0 -> AppLang.t("امروز واژه‌ای نیست", "There is no word today")
            s.dailyDone -> AppLang.t("امروز انجام شد ✓ (بازی دوباره بدون پاداش)", "Done today ✓ (play again without a reward)")
            else -> AppLang.t("یک واژهٔ ویژه · +۴۰ XP", "One special word · +40 XP")
        }
        modes.addView(
            modeCard(st, "🎯", GameMode.DAILY.titleFa, dailySub, st.orange, s.dailyIndex >= 0) { vm.startDaily() },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = st.dp(4) }
        )
        val reviewSub = if (s.weakCount > 0) AppLang.t("${s.weakCount} واژه برای مرور", "${s.weakCount} words to review") else AppLang.t("هنوز واژهٔ سختی نیست", "There are no hard words yet")
        modes.addView(
            modeCard(st, "🧠", GameMode.REVIEW.titleFa, reviewSub, st.accent, s.weakCount > 0) { vm.startReview() },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = st.dp(4) }
        )
        col.addView(modes, st.lp(10))
        if (s.weeklyIndices.isNotEmpty()) {
            val weeklySub = AppLang.t(
                "${s.weeklyDone}/${s.weeklyIndices.size} واژه · ${s.weeklyScore} امتیاز این هفته",
                "${s.weeklyDone}/${s.weeklyIndices.size} words · ${s.weeklyScore} points this week"
            )
            col.addView(modeCard(st, "🏆", GameMode.WEEKLY.titleFa, weeklySub, st.gold, true) { vm.startWeekly() }, st.lp(8))
            col.addView(st.button(AppLang.t("📊 رتبهٔ هفتگی", "📊 Weekly ranking"), filled = false) {
                (st.ctx as? AppCompatActivity)?.let { a -> WeeklyBoardDialog.show(a) }
            }, st.lp(6))
        }
        col.addView(st.button(AppLang.t("📈 پیشرفت یادگیری", "📈 Learning progress"), filled = false) {
            (st.ctx as? AppCompatActivity)?.let { GameProgressDialog.show(it) }
        }, st.lp(8))
        col.addView(st.button(AppLang.t("🎲 بازی‌های دیگر (معنی، شنیداری، خواندن دبیره، حافظه)", "🎲 More games (meaning, listening, reading, memory)"), filled = false) {
            s.key?.let { ChoiceGameActivity.pick(st.ctx, it) }
        }, st.lp(8))
        if (set.skipped > 0) {
            col.addView(st.button(AppLang.t("❓ چرا ${set.skipped} واژه در بازی نیست؟", "❓ Why are ${set.skipped} words not in the game?"), filled = false) {
                (st.ctx as? AppCompatActivity)?.let { SkippedWordsDialog.show(it, set.skippedWords) }
            }, st.lp(8))
        }

        // دسته‌ها (صفحه‌بندی ۲۰تایی)
        if (set.packCount > 1) {
            val nav = LinearLayout(st.ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val r = set.packRange(s.pack)
            nav.addView(st.button(AppLang.t("‹ بعدی", "‹ Next"), filled = false) { vm.showPack(s.pack + 1) }.apply { isEnabled = s.pack < set.packCount - 1 }, st.lp(0, 1f))
            nav.addView(st.label(AppLang.t("مرحله‌های ${r.first + 1} تا ${r.last + 1}", "Levels ${r.first + 1} to ${r.last + 1}"), 12.5f, center = true), st.lp(0, 1.4f))
            nav.addView(st.button(AppLang.t("قبلی ›", "Previous ›"), filled = false) { vm.showPack(s.pack - 1) }.apply { isEnabled = s.pack > 0 }, st.lp(0, 1f))
            col.addView(nav, st.lp(12))
        }
        val solvedKeys = s.progress.filterValues { it.isSolved }.keys
        val current = Progression.resumeIndex(set.words, solvedKeys)
        val range = set.packRange(s.pack)
        val perRow = 5
        var i = range.first
        while (i <= range.last) {
            val row = LinearLayout(st.ctx).apply { orientation = LinearLayout.HORIZONTAL }
            for (k in 0 until perRow) {
                val idx = i + k
                if (idx <= range.last) row.addView(levelCell(s, set, idx, idx == current), cellLp())
                else row.addView(View(st.ctx), cellLp())
            }
            col.addView(row, st.lp(6))
            i += perRow
        }
        col.addView(st.label(AppLang.t("مرحله‌ها از واژه‌های کوتاه به بلند مرتب‌اند؛ با حل هر مرحله مرحلهٔ بعد باز می‌شود.", "Levels are sorted from short to long words; solving each level unlocks the next."), 11.5f, dim = true), st.lp(12))
        col.addView(st.button(AppLang.t("بازنشانی پیشرفت این بازی", "Reset this game's progress"), filled = false) {
            AlertDialog.Builder(st.ctx)
                .setMessage(AppLang.t("امتیاز و پیشرفت همین زبان و خط پاک شود؟", "Clear the score and progress of this language and script?"))
                .setPositiveButton(AppLang.t("پاک کن", "Clear")) { _, _ -> vm.resetProgress() }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                .showPersian()
        }, st.lp(14))
    }

    private fun cellLp() = LinearLayout.LayoutParams(0, st.dp(64), 1f).apply { setMargins(st.dp(3), 0, st.dp(3), 0) }

    private fun levelCell(s: LevelsState, set: LevelSet, idx: Int, isCurrent: Boolean): View {
        val w = set.words[idx]
        val p = s.progress[w.wordKey]
        val solved = p?.isSolved == true
        val locked = idx > s.unlocked
        return TextView(st.ctx).apply {
            gravity = Gravity.CENTER
            textSize = 13f
            setTypeface(Typeface.DEFAULT_BOLD)
            val base = when { solved -> st.green; locked -> st.surface; else -> st.accent }
            background = when {
                locked -> st.roundBg(base, st.secondary, 12)
                isCurrent -> st.gradientBg(st.shade(base, 1.12f), st.shade(base, 0.9f), 12, st.gold).also { it.setStroke(st.dp(3), st.gold) }
                else -> st.gradientBg(st.shade(base, 1.12f), st.shade(base, 0.9f), 12)
            }
            setTextColor(if (locked) st.secondary else if (solved) Color.WHITE else st.onAccent)
            val hw = if (w.hasHandwriting) " ✍" else ""
            text = when {
                locked -> "${idx + 1}\n🔒"
                solved -> "${idx + 1}$hw\n${st.stars(p?.bestStars ?: 1)}"
                else -> "${idx + 1}$hw"
            }
            contentDescription = AppLang.t("مرحلهٔ ${idx + 1}، ", "Level ${idx + 1}, ") + (if (w.hasHandwriting && !locked) AppLang.t("دارای دست‌خط، ", "with handwriting, ") else "") + when {
                locked -> AppLang.t("قفل", "Locked")
                solved -> AppLang.t("حل‌شده با ${p?.bestStars ?: 1} ستاره، امتیاز ${p?.bestScore ?: 0}", "Solved with ${p?.bestStars ?: 1} stars, score ${p?.bestScore ?: 0}")
                isCurrent -> AppLang.t("باز، مرحلهٔ پیشنهادی", "Open, suggested level")
                else -> AppLang.t("باز", "Open")
            }
            isClickable = true
            setOnClickListener { vm.startLevel(idx) }
        }
    }
}

// =====================================================================================
// صفحهٔ بازی
// =====================================================================================
class PlayScreen(private val st: GameStyle, private val vm: WordGameViewModel, private val voice: GameVoice) {
    private val col = column(st)
    val view: View = scroll(st, col)

    private val chips = LinearLayout(st.ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private val mark = st.label("", 18f, bold = true)
    private val timer = st.label("", 12.5f, bold = true)
    private val clueCard = st.elevatedCard()
    private val slots = LinearLayout(st.ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
    private val preview = TextView(st.ctx).apply { gravity = Gravity.CENTER; setTextColor(st.text) }
    private val warn = st.label("", 11.5f, dim = true)
    private val board = LetterBoardView(st.ctx)
    private val feedback = st.label("", 12.5f, bold = true, center = true)
    private val controls = LinearLayout(st.ctx).apply { orientation = LinearLayout.VERTICAL }
    private val resultCard = st.elevatedCard()
    private val act: AppCompatActivity? = st.ctx as? AppCompatActivity

    // صدا (موتور گفتار / موتور صدا به متن) و دست‌خط اختصاصی واژه
    private val voiceRow = LinearLayout(st.ctx).apply { orientation = LinearLayout.HORIZONTAL }
    private val hwHolder = LinearLayout(st.ctx).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
    private var hwShownFor: String? = null
    private var bSpeak: Button
    private var bMic: Button
    private var bPen: Button

    // نوشتن واژه با کیبورد (املا): کیبورد اختصاصی برنامه برای دبیره‌هایی که دارند، وگرنه کیبورد گوشی
    val answerBox = android.widget.EditText(st.ctx).apply {
        setSingleLine(true)
        textSize = 22f
        gravity = Gravity.CENTER
        setTextColor(st.text)
        imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
        inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
    }
    private val typeCard = LinearLayout(st.ctx).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
    private var typeNote: TextView
    private var bType: Button
    private var typeToggled = false
    private var typeShownFor: String? = null

    /** کیبورد داخلی برنامه؛ Activity آن را به [answerBox] وصل می‌کند. */
    var keyboard: com.example.persianfontkeyboard.dictionary.AppKeyboardAttach? = null
    private var bHand: Button

    private var bBack: Button
    private var bHigh: Button
    private var bReveal: Button
    private var bExtras: Button
    private var bClue: Button
    private var last: PlayState? = null

    // برای انیمیشن خانه‌های تازه‌پرشده و نتیجه
    private var prevWordKey: String? = null
    private var prevChosen: List<Int> = emptyList()
    private var prevRun = -1
    private var resultAnimatedRun = -1
    private var scoreAnim: ValueAnimator? = null

    init {
        board.setColors(st.surface, st.text, st.accent, st.onAccent, st.green, st.gold, st.secondary, st.red)
        board.onTap = { vm.tapTile(it) }
        board.onPath = { vm.submitPath(it) }

        val top = LinearLayout(st.ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(chips, st.lp(0, 1f))
        top.addView(mark, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = st.dp(10) })
        top.addView(timer)
        col.addView(top)
        col.addView(clueCard, st.lp(8))
        bSpeak = st.button(AppLang.t("🔊 شنیدن سرنخ", "🔊 Hear the clue"), false) {
            last?.let {
                if (GameSettings.audioClueActive(st.ctx)) voice.pronounce(it.word) else voice.speakClue(it.word, it.clue.primaryIsPhonetic)
            }
        }
        bMic = st.button(AppLang.t("🎤 پاسخ با صدا", "🎤 Answer by voice"), false) {
            val key = vm.currentKey()
            if (last?.solved == false && key != null) {
                voice.listen(key) { pick -> vm.submitVoice(pick.text, pick.word?.id, pick.word?.term) }
            }
        }
        bPen = st.button(AppLang.t("✍ پاسخ با دست‌خط", "✍ Answer by handwriting"), false) {
            val a = act
            if (a != null && last?.solved == false) {
                // کادر نوشتن: تشخیص متن + تطبیق شکل با دست‌خط‌های موجود (آفلاین و آنلاین)؛ نتیجه همین‌جا سنجیده می‌شود
                com.example.persianfontkeyboard.handwriting.HandwritingPad.show(
                    a,
                    com.example.persianfontkeyboard.handwriting.HandwritingPad.Target(
                        insert = { piece -> vm.submitHandwriting(piece) },
                        source = com.example.persianfontkeyboard.handwriting.HandwritingQuick.SRC_PAD,
                        anchor = { bPen },
                        alive = { bPen.isShown }
                    )
                )
            }
        }
        act?.let { com.example.persianfontkeyboard.handwriting.ScreenInkFab.attach(it, bPen, com.example.persianfontkeyboard.handwriting.HandwritingQuick.SRC_PAD) }
        voiceRow.addView(bSpeak, st.lp(0, 1f))
        voiceRow.addView(bMic, st.lp(0, 1f))
        voiceRow.addView(bPen, st.lp(0, 1f))
        col.addView(voiceRow, st.lp(6))
        bType = st.button(AppLang.t("⌨ نوشتن با کیبورد", "⌨ Type with the keyboard"), false) {
            typeToggled = !typeToggled
            last?.let { render(it) }
        }
        col.addView(bType, st.lp(4))
        typeNote = st.label("", 11.5f, dim = true, center = true)
        typeCard.addView(typeNote)
        typeCard.addView(answerBox, st.lp(6))
        val typeRow = LinearLayout(st.ctx).apply { orientation = LinearLayout.HORIZONTAL }
        typeRow.addView(st.button(AppLang.t("✓ بررسی", "✓ Check")) { submitTyped() }, st.lp(0, 1f))
        typeRow.addView(st.button(AppLang.t("📖 سرنخ دوم", "📖 Second clue"), false) { vm.hint(HintType.SHOW_CLUE) }, st.lp(0, 1f))
        typeCard.addView(typeRow, st.lp(6))
        answerBox.setOnEditorActionListener { _, _, _ -> submitTyped(); true }
        col.addView(typeCard, st.lp(8))
        col.addView(hwHolder, st.lp(6))
        col.addView(slots, st.lp(12))
        col.addView(preview, st.lp(6))
        col.addView(warn, st.lp(4))
        col.addView(board, st.lp(10))
        col.addView(feedback, st.lp(6))

        val edit = LinearLayout(st.ctx).apply { orientation = LinearLayout.HORIZONTAL }
        bBack = st.button(AppLang.t("⌫ برگرداندن", "⌫ Undo"), false) { vm.backspace() }
        edit.addView(bBack, st.lp(0, 1f))
        edit.addView(st.button(AppLang.t("پاک‌کردن", "Clear"), false) { vm.clearChosen() }, st.lp(0, 1f))
        edit.addView(st.button(AppLang.t("🔀 درهم‌ریختن", "🔀 Shuffle"), false) { vm.reshuffle() }, st.lp(0, 1f))
        controls.addView(edit)

        controls.addView(st.label(AppLang.t("راهنما (هر کدام از امتیاز کم می‌کند و زنجیرهٔ بی‌خطا را می‌شکند)", "Hints (each one lowers the score and breaks the flawless streak)"), 11.5f, dim = true), st.lp(10))
        bHigh = st.button(AppLang.t("💡 حرف بعدی\n−${HintType.HIGHLIGHT_NEXT.penaltyPercent}٪", "💡 Next letter\n−${HintType.HIGHLIGHT_NEXT.penaltyPercent}%"), false) { vm.hint(HintType.HIGHLIGHT_NEXT) }
        bReveal = st.button(AppLang.t("✍ بگذار\n−${HintType.REVEAL_LETTER.penaltyPercent}٪", "✍ Place\n−${HintType.REVEAL_LETTER.penaltyPercent}%"), false) { vm.hint(HintType.REVEAL_LETTER) }
        bExtras = st.button(AppLang.t("🧹 حذف اضافه‌ها\n−${HintType.REMOVE_EXTRAS.penaltyPercent}٪", "🧹 Remove extras\n−${HintType.REMOVE_EXTRAS.penaltyPercent}%"), false) { vm.hint(HintType.REMOVE_EXTRAS) }
        bClue = st.button(AppLang.t("📖 سرنخ دوم\n−${HintType.SHOW_CLUE.penaltyPercent}٪", "📖 Second clue\n−${HintType.SHOW_CLUE.penaltyPercent}%"), false) { vm.hint(HintType.SHOW_CLUE) }
        val h1 = LinearLayout(st.ctx).apply { orientation = LinearLayout.HORIZONTAL }
        h1.addView(bHigh, st.lp(0, 1f)); h1.addView(bReveal, st.lp(0, 1f))
        val h2 = LinearLayout(st.ctx).apply { orientation = LinearLayout.HORIZONTAL }
        h2.addView(bExtras, st.lp(0, 1f)); h2.addView(bClue, st.lp(0, 1f))
        bHand = st.button(AppLang.t("✍ دست‌خط واژه\n−${HintType.SHOW_HANDWRITING.penaltyPercent}٪", "✍ Word handwriting\n−${HintType.SHOW_HANDWRITING.penaltyPercent}%"), false) { vm.hint(HintType.SHOW_HANDWRITING) }
        controls.addView(h1, st.lp(4))
        controls.addView(h2, st.lp(2))
        controls.addView(bHand, st.lp(2))
        col.addView(controls, st.lp(8))
        col.addView(resultCard, st.lp(8))
    }

    fun tickTimer(ms: Long) {
        val show = GameSettings.showTimer(st.ctx)
        timer.visibility = if (show) View.VISIBLE else View.GONE
        timer.text = fmtTime(ms)
    }

    fun rerender() { last?.let { render(it) } }

    fun message(text: String, color: Int) {
        feedback.text = text
        feedback.setTextColor(color)
        feedback.announceForAccessibility(text)
    }

    fun shake() = board.shake()

    /** چشمک قرمز روی مهره‌های تلاش غلط. */
    fun flashWrong(ids: List<Int>) = board.flash(ids, st.red, false)

    /** موج سبز روی مهره‌های واژهٔ درست. */
    fun celebrate(ids: List<Int>) = board.flash(ids, st.green, true)

    private fun chipMargin() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = st.dp(6) }

    fun render(s: PlayState) {
        last = s
        val effects = GameSettings.effects(st.ctx)
        val tf = GameFonts.typefaceFor(st.ctx, s.word)

        // نوار بالا: مرحله، شیوه، زنجیره، بهترین امتیاز
        chips.removeAllViews()
        chips.addView(st.chip(AppLang.t("مرحلهٔ ${s.index + 1}/${s.total}", "Level ${s.index + 1}/${s.total}"), st.withAlpha(st.accent, 60), st.text), chipMargin())
        if (s.mode != GameMode.CLASSIC) {
            val t = when (s.mode) {
                GameMode.REVIEW -> "🧠 ${s.queuePos + 1}/${s.queueSize}"
                GameMode.WEEKLY -> "🏆 ${s.queuePos + 1}/${s.queueSize}"
                else -> AppLang.t("🎯 روزانه", "🎯 Daily")
            }
            chips.addView(st.chip(t, st.withAlpha(st.orange, 70), st.text), chipMargin())
        }
        if (s.combo > 0) chips.addView(st.chip("🔥 ×${s.combo}", st.withAlpha(st.gold, 80), st.text), chipMargin())
        if (s.bestScore > 0) chips.addView(st.chip(AppLang.t("بهترین ${s.bestScore}", "Best ${s.bestScore}"), st.withAlpha(st.secondary, 40), st.text), chipMargin())
        if (s.wrongAttempts > 0) chips.addView(st.chip("✗ ${s.wrongAttempts}", st.withAlpha(st.red, 60), st.text), chipMargin())

        val badge = WordMarks.badge(st.ctx, WordMarkSettings.SRC_GAME, s.word.markKey)
        mark.text = badge?.text.orEmpty()
        mark.setTextColor(badge?.color ?: st.text)
        mark.contentDescription = badge?.description
        tickTimer(vm.elapsedMs())

        // سرنخ‌ها
        clueCard.removeAllViews()
        val dictation = GameSettings.dictation(st.ctx) && !s.solved
        val audioMode = GameSettings.audioClueActive(st.ctx) && !s.solved
        if (audioMode && !s.clueRevealed) {
            clueCard.addView(st.label(AppLang.t("🎧 به تلفظ گوش دهید و حرف‌ها را بچینید", "🎧 Listen to the pronunciation and arrange the letters"), 12.5f, dim = true, center = true))
            clueCard.addView(st.button(AppLang.t("🔊 شنیدن تلفظ", "🔊 Hear the word")) { voice.pronounce(s.word) }, st.lp(6))
        } else clueCard.addView(st.label(if (s.clue.primaryIsPhonetic) AppLang.t("آوانگاری را به دبیره بنویسید", "Write the transcription in the script") else AppLang.t("واژه‌ای با این معنی را بسازید", "Build a word with this meaning"), 11.5f, dim = true, center = true))
        if (!(audioMode && !s.clueRevealed)) clueCard.addView(st.label(s.clue.primary, 21f, bold = true, center = true), st.lp(4))
        if (s.clueRevealed && s.clue.hasSecondary) {
            clueCard.addView(st.label((if (s.clue.secondaryIsPhonetic) AppLang.t("آوانگاری: ", "Transcription: ") else AppLang.t("معنی: ", "Meaning: ")) + s.clue.secondary, 13f, center = true), st.lp(6))
        }

        // خانه‌های ساخت (جهت خط: RTL یا LTR)
        val dir = if (s.rtl) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        slots.layoutDirection = dir
        slots.removeAllViews()
        val n = s.word.units.size
        val byId = s.tiles.associateBy { it.id }
        val boxSp = if (n > 9) 17f else 22f
        val sameWord = prevWordKey == s.word.wordKey && prevRun == s.runId
        if (!sameWord) {
            voice.stop()   // با رفتن به مرحلهٔ دیگر، صدای مرحلهٔ قبل قطع می‌شود
            if (audioMode) voice.pronounce(s.word)   // حالت شنیداری: تلفظ مرحله خودکار پخش می‌شود
        }
        for (i in 0 until n) {
            val tile = s.chosen.getOrNull(i)?.let { byId[it] }
            val tv = TextView(st.ctx).apply {
                gravity = Gravity.CENTER
                typeface = tf
                textSize = boxSp
                text = tile?.label ?: ""
                setTextColor(if (i < s.locked) Color.WHITE else st.text)
                background = when {
                    i < s.locked -> st.gradientBg(st.shade(st.green, 1.1f), st.shade(st.green, 0.88f), 10)
                    tile != null -> st.gradientBg(st.shade(st.surface, 1.1f), st.shade(st.surface, 0.94f), 10, st.accent)
                    else -> st.roundBg(st.withAlpha(st.surface, 140), st.secondary, 10)
                }
                contentDescription = if (tile == null) AppLang.t("خانهٔ ${i + 1} خالی", "Slot ${i + 1} empty") else AppLang.t("خانهٔ ${i + 1}: ${tile.label}، برای برداشتن لمس کنید", "Slot ${i + 1}: ${tile.label}, tap to remove")
                setOnClickListener { vm.tapSlot(i) }
            }
            slots.addView(tv, LinearLayout.LayoutParams(0, st.dp(52), 1f).apply { setMargins(st.dp(2), 0, st.dp(2), 0) })
            if (effects && sameWord && tile != null && prevChosen.getOrNull(i) != tile.id) {
                tv.scaleX = 0.6f
                tv.scaleY = 0.6f
                tv.animate().scaleX(1f).scaleY(1f).setDuration(160).setInterpolator(OvershootInterpolator()).start()
            }
        }
        prevWordKey = s.word.wordKey
        prevRun = s.runId
        prevChosen = s.chosen

        // پیش‌نمایش پیوسته (حروف چسبان به هم متصل دیده می‌شوند)
        preview.typeface = tf
        preview.textSize = 28f
        preview.textDirection = if (s.rtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
        preview.setTextColor(st.text)
        preview.text = GameText.join(s.chosen.mapNotNull { byId[it]?.unit })
        preview.visibility = if (s.chosen.size > 1) View.VISIBLE else View.GONE

        val missing = GameFonts.lacksGlyphs(st.ctx, s.word)
        warn.text = if (missing) AppLang.t("⚠ فونت انتخابی بعضی حرف‌ها را ندارد؛ از تنظیمات «فونت برنامه» را انتخاب کنید.", "⚠ The chosen font lacks some letters; choose “App font” from the settings.") else ""
        warn.visibility = if (missing) View.VISIBLE else View.GONE

        board.bind(
            s.tiles, s.chosen, s.highlightId, s.locked, tf,
            GameSettings.inputMode(st.ctx) == GameSettings.INPUT_CONNECT, GameSettings.tileScalePercent(st.ctx), effects
        )
        board.alpha = if (s.solved) 0.7f else 1f
        board.isEnabled = !s.solved

        controls.visibility = if (s.solved) View.GONE else View.VISIBLE
        voiceRow.visibility = if (s.solved) View.GONE else View.VISIBLE
        bMic.visibility = if (GameSettings.voiceAnswer(st.ctx)) View.VISIBLE else View.GONE
        bPen.visibility = if (GameSettings.handwritingAnswer(st.ctx)) View.VISIBLE else View.GONE
        bHand.visibility = if (s.hasHandwriting) View.VISIBLE else View.GONE
        bHand.isEnabled = s.canHandwritingHint

        // دست‌خط اختصاصی واژه، فقط وقتی با راهنما خواسته شده (پس از حل، در کارت نتیجه نشان داده می‌شود)
        val hwKey = if (s.handwritingRevealed && !s.solved) "${s.word.wordKey}#${s.runId}" else null
        if (hwKey != hwShownFor) {
            hwShownFor = hwKey
            if (hwKey != null && act != null) {
                GameHandwriting.show(act, hwHolder, s.word, 100)
            } else {
                hwHolder.removeAllViews()
                hwHolder.visibility = View.GONE
            }
        }
        // حالت املا: مهره‌ها و دکمه‌هایشان پنهان؛ فقط سرنخ شنیداری و کادر نوشتن می‌ماند
        if (dictation) {
            slots.visibility = View.GONE
            preview.visibility = View.GONE
            board.visibility = View.GONE
            controls.visibility = View.GONE
        } else {
            slots.visibility = View.VISIBLE
            board.visibility = View.VISIBLE
        }
        val typing = !s.solved && (dictation || typeToggled)
        bType.visibility = if (s.solved || dictation) View.GONE else View.VISIBLE
        typeCard.visibility = if (typing) View.VISIBLE else View.GONE
        answerBox.typeface = tf
        answerBox.textDirection = if (s.rtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
        val typeKey = if (typing) "${s.word.wordKey}#${s.runId}" else null
        if (typeKey != typeShownFor) {
            typeShownFor = typeKey
            if (typeKey != null) openTyping() else keyboard?.closeAll()
        }
        bBack.isEnabled = s.chosen.size > s.locked
        bHigh.isEnabled = s.canPlaceHint
        bReveal.isEnabled = s.canPlaceHint
        bExtras.isEnabled = s.canExtras
        bClue.isEnabled = s.canClueHint
        renderResult(s, tf, effects)
    }

    private fun shareText(s: PlayState, r: com.example.persianfontkeyboard.wordgame.domain.LevelResult): String {
        val b = r.score
        val sb = StringBuilder(AppLang.t("🎮 بازی واژگان (دبیره ایرانی)\n", "🎮 Word game (Iranian Script)\n"))
        sb.append(AppLang.t("مرحلهٔ ${s.index + 1}  ${st.stars(b.stars)}  امتیاز ${b.total}\n", "Level ${s.index + 1}  ${st.stars(b.stars)}  score ${b.total}\n"))
        sb.append(AppLang.t("زمان ${fmtTime(r.elapsedMs)}", "Time ${fmtTime(r.elapsedMs)}"))
        if (r.combo > 1) sb.append(AppLang.t("  ·  🔥 زنجیره ${r.combo}", "  ·  🔥 streak ${r.combo}"))
        if (r.streakDays > 1) sb.append(AppLang.t("  ·  📅 ${r.streakDays} روز پیاپی", "  ·  📅 ${r.streakDays} days in a row"))
        return sb.toString()
    }

    private fun submitTyped() {
        val t = answerBox.text.toString()
        if (t.isBlank()) return
        answerBox.setText("")
        vm.submitTyped(t)
    }

    /** کیبوردِ نوشتن: اگر کیبورد اپ برای خط این بازی گروهی دارد همان باز می‌شود، وگرنه کیبورد گوشی. */
    private fun openTyping() {
        val title = vm.currentKey()?.script
        val kb = keyboard
        answerBox.setText("")
        if (kb != null && kb.hasKeyboardFor(title)) {
            kb.preferScript(title)
            typeNote.text = AppLang.t("با کیبورد اختصاصی برنامه برای این خط بنویسید.", "Write with the app's own keyboard for this script.")
            kb.useAppKeyboard()
        } else {
            typeNote.text = AppLang.t("برای این خط کیبورد اختصاصیِ برنامه نیست؛ با کیبورد گوشی بنویسید.", "The app has no dedicated keyboard for this script; write with the phone keyboard.")
            if (kb != null) kb.usePhoneKeyboard() else answerBox.requestFocus()
        }
    }

    /** هنگام رفتن به صفحهٔ دیگر کیبورد بسته می‌شود. */
    fun closeKeyboard() {
        typeShownFor = null
        keyboard?.closeAll()
    }

    /** متن چالش دوستانه: سرنخ و شمار حرف‌ها را می‌دهد ولی خودِ واژه را لو نمی‌دهد. */
    private fun challengeText(s: PlayState, r: com.example.persianfontkeyboard.wordgame.domain.LevelResult): String {
        val title = vm.levels.value.title
        val sb = StringBuilder(AppLang.t("🤝 چالش بازی واژگان (دبیره ایرانی)\n", "🤝 Word game challenge (Iranian Script)\n"))
        if (title.isNotBlank()) sb.append(title).append('\n')
        sb.append(AppLang.t("می‌توانی این واژهٔ ${s.word.units.size} حرفی را بسازی؟\n", "Can you build this ${s.word.units.size}-letter word?\n"))
        sb.append(AppLang.t("سرنخ: ", "Clue: ")).append(s.clue.primary).append('\n')
        sb.append(AppLang.t("من با ${r.score.total} امتیاز و ${st.stars(r.score.stars)} حلش کردم!", "I solved it with ${r.score.total} points and ${st.stars(r.score.stars)}!"))
        return sb.toString()
    }

    private fun renderResult(s: PlayState, tf: Typeface, effects: Boolean) {
        resultCard.removeAllViews()
        if (!s.solved) {
            resultCard.visibility = View.GONE
            scoreAnim?.cancel()
            return
        }
        resultCard.visibility = View.VISIBLE
        val r = s.result
        resultCard.addView(st.label(AppLang.t("آفرین! ✓", "Well done! ✓"), 17f, bold = true, center = true))
        resultCard.addView(TextView(st.ctx).apply {
            text = GameText.join(s.word.units)
            typeface = tf
            textSize = 32f
            gravity = Gravity.CENTER
            setTextColor(st.text)
            textDirection = if (s.rtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
        }, st.lp(6))
        // پس از حل درست واژه: دست‌خط اختصاصی واژه (اگر دارد) زیر خود واژه
        act?.let { a ->
            val hwBox = LinearLayout(st.ctx).apply { orientation = LinearLayout.VERTICAL }
            resultCard.addView(hwBox, st.lp(6))
            GameHandwriting.show(a, hwBox, s.word, 100)
        }
        // تلفظ واژه با «موتور گفتار» و سنجش تلفظ کاربر با «موتور صدا به متن»
        val speakRow = LinearLayout(st.ctx).apply { orientation = LinearLayout.HORIZONTAL }
        speakRow.addView(st.button(AppLang.t("🔊 تلفظ", "🔊 Pronounce"), false) { voice.pronounce(s.word) }, st.lp(0, 1f))
        speakRow.addView(st.button(AppLang.t("🐢 آهسته", "🐢 Slowly"), false) { voice.pronounce(s.word, slow = true) }, st.lp(0, 1f))
        if (GameSettings.voiceAnswer(st.ctx)) {
            speakRow.addView(st.button(AppLang.t("🎤 تمرین تلفظ", "🎤 Practice"), false) {
                vm.currentKey()?.let { voice.practice(s.word, it) }
            }, st.lp(0, 1f))
        }
        resultCard.addView(speakRow, st.lp(8))
        // ریشه، هم‌ریشه‌ها، مثال و منبع واژه + پیوند به جزئیات فرهنگ واژگان
        act?.let { a ->
            val infoBox = LinearLayout(st.ctx).apply { orientation = LinearLayout.VERTICAL }
            resultCard.addView(infoBox, st.lp(6))
            GameWordInfo.show(a, infoBox, s.word)
        }
        val sub = listOf(s.word.phonetic, s.word.meaning).filter { it.isNotBlank() }.joinToString("  ·  ")
        if (sub.isNotEmpty()) resultCard.addView(st.label(sub, 13f, center = true), st.lp(4))
        if (s.word.english.isNotBlank() && s.word.english != s.word.meaning) {
            resultCard.addView(st.label(s.word.english, 12f, center = true, dim = true), st.lp(2))
        }
        if (r == null) {
            resultCard.addView(st.label(AppLang.t("در حال ذخیرهٔ امتیاز…", "Saving the score…"), 12f, center = true, dim = true), st.lp(8))
            return
        }
        val b = r.score
        val animate = effects && resultAnimatedRun != s.runId
        resultAnimatedRun = s.runId

        // ستاره‌ها (با انیمیشن پشت‌سرهم)
        val starsRow = LinearLayout(st.ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        for (k in 1..3) {
            val on = k <= b.stars
            val tv = TextView(st.ctx).apply {
                text = if (on) "★" else "☆"
                textSize = 34f
                setTextColor(if (on) st.gold else st.secondary)
                gravity = Gravity.CENTER
            }
            starsRow.addView(tv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(st.dp(4), 0, st.dp(4), 0) })
            if (animate && on) {
                tv.scaleX = 0f; tv.scaleY = 0f
                tv.animate().scaleX(1f).scaleY(1f).setStartDelay(160L * k).setDuration(320).setInterpolator(OvershootInterpolator(2.2f)).start()
            }
        }
        resultCard.addView(starsRow, st.lp(8))

        val scoreView = st.label(AppLang.t("امتیاز: ${b.total}", "Score: ${b.total}"), 17f, bold = true, center = true)
        resultCard.addView(scoreView, st.lp(4))
        if (animate) {
            scoreAnim?.cancel()
            scoreAnim = ValueAnimator.ofInt(0, b.total).apply {
                duration = 700L
                addUpdateListener { scoreView.text = AppLang.t("امتیاز: ${it.animatedValue as Int}", "Score: ${it.animatedValue as Int}") }
                start()
            }
        }
        if (r.isRecord && r.previousBest > 0) resultCard.addView(st.label(AppLang.t("رکورد تازه! 🎉 (قبلی: ${r.previousBest})", "New record! 🎉 (previous: ${r.previousBest})"), 12.5f, center = true), st.lp(2))
        val lines = StringBuilder(AppLang.t("پایه ${b.base}", "Base ${b.base}"))
        if (b.timeBonus > 0) lines.append(AppLang.t("  ·  زمان +${b.timeBonus}", "  ·  time +${b.timeBonus}"))
        if (b.comboBonus > 0) lines.append(AppLang.t("  ·  زنجیره +${b.comboBonus}", "  ·  streak +${b.comboBonus}"))
        if (b.wrongPenalty > 0) lines.append(AppLang.t("  ·  غلط‌ها −${b.wrongPenalty} (${r.wrongAttempts})", "  ·  wrong −${b.wrongPenalty} (${r.wrongAttempts})"))
        if (b.hintPenalty > 0) lines.append(AppLang.t("  ·  راهنما −${b.hintPenalty} (${r.hints.total})", "  ·  hints −${b.hintPenalty} (${r.hints.total})"))
        resultCard.addView(st.label(lines.toString(), 11.5f, center = true, dim = true), st.lp(4))

        // پاداش‌ها: XP، زنجیره، روزهای پیاپی، چالش روزانه
        val rewards = LinearLayout(st.ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        rewards.addView(st.chip("+${r.xpGained} XP", st.withAlpha(st.accent, 70), st.text), chipMargin())
        if (r.combo > 0) rewards.addView(st.chip(AppLang.t("🔥 زنجیره ${r.combo}", "🔥 streak ${r.combo}"), st.withAlpha(st.gold, 80), st.text), chipMargin())
        if (r.streakDays > 1) rewards.addView(st.chip(AppLang.t("📅 ${r.streakDays} روز", "📅 ${r.streakDays} days"), st.withAlpha(st.orange, 70), st.text), chipMargin())
        resultCard.addView(rewards, st.lp(8))
        if (r.dailyBonus) resultCard.addView(st.label(AppLang.t("🎯 چالش امروز کامل شد!", "🎯 Today's challenge is complete!"), 13f, bold = true, center = true), st.lp(6))
        if (r.levelUp) resultCard.addView(st.label(AppLang.t("⬆ رتبهٔ تازه: ${r.rankTitle}", "⬆ New rank: ${r.rankTitle}"), 13f, bold = true, center = true), st.lp(6))
        for (id in r.newAchievements) {
            val a = Achievements.byId(id) ?: continue
            resultCard.addView(st.label(AppLang.t("${a.icon} دستاورد تازه: ${a.title}", "${a.icon} New achievement: ${a.title}"), 12.5f, bold = true, center = true), st.lp(4))
        }

        if (r.nextIndex != null) {
            val t = if (r.mode == GameMode.REVIEW || r.mode == GameMode.WEEKLY) AppLang.t("واژهٔ بعدی ‹", "Next word ‹") else AppLang.t("مرحلهٔ بعد ‹", "Next level ‹")
            resultCard.addView(st.button(t) { vm.nextLevel() }, st.lp(10))
        } else {
            val done = when (r.mode) {
                GameMode.REVIEW -> AppLang.t("مرور این نوبت تمام شد 👏", "This review round is finished 👏")
                GameMode.WEEKLY -> AppLang.t("مسابقهٔ این هفته تمام شد 🏆 امتیازتان در «رتبهٔ هفتگی» ثبت شد", "This week's contest is finished 🏆 your score is in the weekly ranking")
                GameMode.DAILY -> AppLang.t("چالش روزانه تمام شد؛ فردا واژهٔ تازه‌ای می‌آید 🎯", "The daily challenge is finished; a new word comes tomorrow 🎯")
                GameMode.CLASSIC -> AppLang.t("همهٔ مرحله‌های این بازی را گذراندید 🏆", "You've finished all the levels of this game 🏆")
            }
            resultCard.addView(st.label(done, 13f, center = true), st.lp(10))
        }
        resultCard.addView(st.button(AppLang.t("تکرار این مرحله (برای امتیاز بهتر)", "Repeat this level (for a better score)"), false) { vm.retryLevel() }, st.lp(6))
        resultCard.addView(st.button(AppLang.t("🤝 چالش به دوست", "🤝 Challenge a friend"), false) {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, challengeText(s, r))
            }
            st.ctx.startActivity(Intent.createChooser(send, AppLang.t("چالش به دوست", "Challenge a friend")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }, st.lp(6))
        resultCard.addView(st.button(AppLang.t("📤 اشتراک نتیجه", "📤 Share the result"), false) {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, shareText(s, r))
            }
            st.ctx.startActivity(Intent.createChooser(send, AppLang.t("اشتراک نتیجه", "Share the result")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }, st.lp(6))
        resultCard.addView(st.button(AppLang.t("فهرست مرحله‌ها", "Level list"), false) { vm.onBack() }, st.lp(6))
    }
}
