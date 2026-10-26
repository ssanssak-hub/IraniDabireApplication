package com.example.persianfontkeyboard.wordgame.ui

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.example.persianfontkeyboard.dictionary.DictionaryHubActivity
import com.example.persianfontkeyboard.wordgame.data.GameSettings
import com.example.persianfontkeyboard.wordgame.data.WordMarkSettings
import com.example.persianfontkeyboard.wordgame.data.WordMarks
import com.example.persianfontkeyboard.wordgame.domain.GameText
import com.example.persianfontkeyboard.wordgame.domain.HintType
import com.example.persianfontkeyboard.wordgame.domain.LevelSet
import com.example.persianfontkeyboard.wordgame.domain.PlayKey

private fun scroll(st: GameStyle, inner: LinearLayout): ScrollView = ScrollView(st.ctx).apply {
    isFillViewport = true
    addView(inner, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
}

private fun column(st: GameStyle): LinearLayout = LinearLayout(st.ctx).apply {
    orientation = LinearLayout.VERTICAL
    layoutDirection = View.LAYOUT_DIRECTION_RTL
    setPadding(st.dp(14), st.dp(12), st.dp(14), st.dp(24))
}

// =====================================================================================
// صفحهٔ شروع: انتخاب زبان و خط (خودکار از دادهٔ برنامه)
// =====================================================================================
class HubScreen(private val st: GameStyle, private val vm: WordGameViewModel) {
    private val col = column(st)
    val view: View = scroll(st, col)

    private var selLang: String? = null
    private var selScript: String? = null
    private var lastPre: PlayKey? = null

    fun render(s: HubState) {
        col.removeAllViews()
        col.addView(st.label("بازی واژگان", 18f, bold = true))
        col.addView(
            st.label("حروف درهم‌ریختهٔ یک واژه را به ترتیب درست کنار هم بگذارید و دبیره‌ها و واژه‌های باستانی را یاد بگیرید.", 12.5f, dim = true),
            st.lp(4)
        )
        val cat = s.catalog
        when {
            s.loading && cat == null -> col.addView(st.label("در حال خواندن دیکشنری…", 13f, center = true), st.lp(24))
            s.error != null -> {
                col.addView(st.label(s.error, 13f, center = true), st.lp(24))
                col.addView(st.button("تلاش دوباره") { vm.refreshHub() }, st.lp(10))
            }
            cat == null || cat.isEmpty -> {
                val c = st.card()
                c.addView(st.label("دیکشنری خالی است", 14f, bold = true))
                c.addView(st.label("بازی از واژه‌های فرهنگ واژگان ساخته می‌شود. چند واژه (با معنی یا آوانگاری) بیفزایید یا یک دیکشنری دریافت کنید.", 12.5f, dim = true), st.lp(4))
                col.addView(c, st.lp(16))
                col.addView(st.button("باز کردن فرهنگ واژگان") {
                    col.context.startActivity(Intent(col.context, DictionaryHubActivity::class.java))
                }, st.lp(10))
            }
            else -> renderPicker(s, cat)
        }
    }

    private fun renderPicker(s: HubState, cat: com.example.persianfontkeyboard.wordgame.domain.GameCatalog) {
        if (s.preselect != lastPre || selLang == null || cat.language(selLang!!) == null) {
            lastPre = s.preselect
            selLang = s.preselect?.language?.takeIf { cat.language(it) != null } ?: cat.languages.first().languageId
            selScript = s.preselect?.takeIf { it.language == selLang }?.script
        }
        s.cont?.let { c ->
            col.addView(st.button("ادامه: ${c.title}") { vm.continueGame() }, st.lp(14))
        }
        val card = st.card()
        card.addView(st.label("زبان", 12.5f, bold = true))
        val langs = cat.languages
        val langSp: Spinner = st.spinner(langs.map { "${it.nameFa} (${it.nameEn}) — ${it.wordRows} واژه" })
        langSp.setSelection(langs.indexOfFirst { it.languageId == selLang }.coerceAtLeast(0))
        card.addView(langSp, st.lp(4))
        card.addView(st.label("خط", 12.5f, bold = true), st.lp(10))
        val scriptHolder = LinearLayout(st.ctx).apply { orientation = LinearLayout.VERTICAL }
        card.addView(scriptHolder, st.lp(4))
        val info = st.label("", 12f, dim = true)
        card.addView(info, st.lp(8))

        fun fillScripts() {
            scriptHolder.removeAllViews()
            val lang = cat.language(selLang ?: return) ?: return
            val sp = st.spinner(lang.scripts.map { "${it.key.script.ifBlank { "خط نامشخص" }} — ${it.wordRows} واژه" })
            val idx = lang.scripts.indexOfFirst { it.key.script == selScript }.coerceAtLeast(0)
            sp.setSelection(idx)
            selScript = lang.scripts[idx].key.script
            sp.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                    selScript = lang.scripts[pos].key.script
                }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
            scriptHolder.addView(sp)
            info.text = "واژه‌های ناسازگار با خط یا بدون سرنخ خودکار کنار گذاشته می‌شوند."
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
        col.addView(card, st.lp(14))
        col.addView(st.button("شروع بازی") {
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
        col.addView(st.label(s.title, 16f, bold = true))
        if (s.loading) {
            col.addView(st.label("در حال ساخت مرحله‌ها…", 13f, center = true), st.lp(24))
            return
        }
        val set = s.set
        if (set == null || set.isEmpty) {
            val c = st.card()
            c.addView(st.label(s.message ?: "مرحله‌ای نیست.", 13f))
            col.addView(c, st.lp(16))
            col.addView(st.button("بازگشت و انتخاب زبان/خط دیگر", filled = false) { vm.onBack() }, st.lp(10))
            return
        }
        val sum = s.summary
        val head = st.card()
        if (sum != null) {
            head.addView(st.label("امتیاز کل: ${sum.totalScore}   ·   ★ ${sum.stars}", 14f, bold = true))
            head.addView(st.label("${sum.solved} از ${sum.totalLevels} مرحله حل شده", 12f, dim = true), st.lp(2))
            head.addView(ProgressBar(st.ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = sum.totalLevels.coerceAtLeast(1)
                progress = sum.solved
                progressTintList = android.content.res.ColorStateList.valueOf(st.accent)
                contentDescription = "پیشرفت: ${sum.solved} از ${sum.totalLevels}"
            }, st.lp(8))
        }
        col.addView(head, st.lp(10))
        col.addView(st.button("ادامه از مرحلهٔ پیشنهادی") { vm.resumeLevel() }, st.lp(10))

        // دسته‌ها (صفحه‌بندی ۲۰تایی)
        if (set.packCount > 1) {
            val nav = LinearLayout(st.ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val r = set.packRange(s.pack)
            nav.addView(st.button("‹ بعدی", filled = false) { vm.showPack(s.pack + 1) }.apply { isEnabled = s.pack < set.packCount - 1 }, st.lp(0, 1f))
            nav.addView(st.label("مرحله‌های ${r.first + 1} تا ${r.last + 1}", 12.5f, center = true), st.lp(0, 1.4f))
            nav.addView(st.button("قبلی ›", filled = false) { vm.showPack(s.pack - 1) }.apply { isEnabled = s.pack > 0 }, st.lp(0, 1f))
            col.addView(nav, st.lp(12))
        }
        val range = set.packRange(s.pack)
        val perRow = 5
        var i = range.first
        while (i <= range.last) {
            val row = LinearLayout(st.ctx).apply { orientation = LinearLayout.HORIZONTAL }
            for (k in 0 until perRow) {
                val idx = i + k
                if (idx <= range.last) row.addView(levelCell(s, set, idx), cellLp())
                else row.addView(View(st.ctx), cellLp())
            }
            col.addView(row, st.lp(6))
            i += perRow
        }
        col.addView(st.label("مرحله‌ها از واژه‌های کوتاه به بلند مرتب‌اند؛ با حل هر مرحله مرحلهٔ بعد باز می‌شود.", 11.5f, dim = true), st.lp(12))
        col.addView(st.button("بازنشانی پیشرفت این بازی", filled = false) {
            AlertDialog.Builder(st.ctx)
                .setMessage("امتیاز و پیشرفت همین زبان و خط پاک شود؟")
                .setPositiveButton("پاک کن") { _, _ -> vm.resetProgress() }
                .setNegativeButton("انصراف", null)
                .show()
        }, st.lp(14))
    }

    private fun cellLp() = LinearLayout.LayoutParams(0, st.dp(64), 1f).apply { setMargins(st.dp(3), 0, st.dp(3), 0) }

    private fun levelCell(s: LevelsState, set: LevelSet, idx: Int): View {
        val w = set.words[idx]
        val p = s.progress[w.wordKey]
        val solved = p?.isSolved == true
        val locked = idx > s.unlocked
        val tv = TextView(st.ctx).apply {
            gravity = Gravity.CENTER
            textSize = 13f
            setTypeface(Typeface.DEFAULT_BOLD)
            val fill = when { solved -> st.green; locked -> st.surface; else -> st.accent }
            background = st.roundBg(fill, if (locked) st.secondary else 0, 12)
            setTextColor(if (locked) st.secondary else if (solved) Color.WHITE else st.onAccent)
            text = when {
                locked -> "${idx + 1}\n🔒"
                solved -> "${idx + 1}\n${st.stars(p?.bestStars ?: 1)}"
                else -> "${idx + 1}"
            }
            contentDescription = "مرحلهٔ ${idx + 1}، " + when {
                locked -> "قفل"
                solved -> "حل‌شده با ${p?.bestStars ?: 1} ستاره، امتیاز ${p?.bestScore ?: 0}"
                else -> "باز"
            }
            isClickable = true
            setOnClickListener { vm.startLevel(idx) }
        }
        return tv
    }
}

// =====================================================================================
// صفحهٔ بازی
// =====================================================================================
class PlayScreen(private val st: GameStyle, private val vm: WordGameViewModel) {
    private val col = column(st)
    val view: View = scroll(st, col)

    private val hud = st.label("", 12.5f)
    private val timer = st.label("", 12.5f, bold = true)
    private val mark = st.label("", 18f, bold = true)
    private val clueCard = st.card()
    private val slots = LinearLayout(st.ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
    private val preview = TextView(st.ctx).apply { gravity = Gravity.CENTER; setTextColor(st.text) }
    private val warn = st.label("", 11.5f, dim = true)
    private val board = LetterBoardView(st.ctx)
    private val feedback = st.label("", 12.5f, bold = true, center = true)
    private val controls = LinearLayout(st.ctx).apply { orientation = LinearLayout.VERTICAL }
    private val resultCard = st.card()

    private lateinit var bBack: Button
    private lateinit var bHigh: Button
    private lateinit var bReveal: Button
    private lateinit var bClue: Button
    private var last: PlayState? = null

    init {
        board.setColors(st.surface, st.text, st.accent, st.onAccent, st.green, st.gold, st.secondary)
        board.onTap = { vm.tapTile(it) }
        board.onPath = { vm.submitPath(it) }

        val top = LinearLayout(st.ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(hud, st.lp(0, 1f))
        top.addView(mark, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = st.dp(10) })
        top.addView(timer)
        col.addView(top)
        col.addView(clueCard, st.lp(8))
        col.addView(slots, st.lp(12))
        col.addView(preview, st.lp(6))
        col.addView(warn, st.lp(4))
        col.addView(board, st.lp(10))
        col.addView(feedback, st.lp(6))

        val edit = LinearLayout(st.ctx).apply { orientation = LinearLayout.HORIZONTAL }
        bBack = st.button("⌫ برگرداندن", false) { vm.backspace() }
        edit.addView(bBack, st.lp(0, 1f))
        edit.addView(st.button("پاک‌کردن", false) { vm.clearChosen() }, st.lp(0, 1f))
        edit.addView(st.button("🔀 درهم‌ریختن", false) { vm.reshuffle() }, st.lp(0, 1f))
        controls.addView(edit)

        controls.addView(st.label("راهنما (هر کدام از امتیاز کم می‌کند)", 11.5f, dim = true), st.lp(10))
        val hints = LinearLayout(st.ctx).apply { orientation = LinearLayout.HORIZONTAL }
        bHigh = st.button("💡 حرف بعدی\n−${HintType.HIGHLIGHT_NEXT.penaltyPercent}٪", false) { vm.hint(HintType.HIGHLIGHT_NEXT) }
        bReveal = st.button("✍ بگذار\n−${HintType.REVEAL_LETTER.penaltyPercent}٪", false) { vm.hint(HintType.REVEAL_LETTER) }
        bClue = st.button("📖 سرنخ دوم\n−${HintType.SHOW_CLUE.penaltyPercent}٪", false) { vm.hint(HintType.SHOW_CLUE) }
        hints.addView(bHigh, st.lp(0, 1f)); hints.addView(bReveal, st.lp(0, 1f)); hints.addView(bClue, st.lp(0, 1f))
        controls.addView(hints, st.lp(4))
        col.addView(controls, st.lp(8))
        col.addView(resultCard, st.lp(8))
    }

    fun tickTimer(ms: Long) {
        val show = GameSettings.showTimer(st.ctx)
        timer.visibility = if (show) View.VISIBLE else View.GONE
        val sec = (ms / 1000).toInt()
        timer.text = "%d:%02d".format(sec / 60, sec % 60)
    }

    fun rerender() { last?.let { render(it) } }

    fun message(text: String, color: Int) {
        feedback.text = text
        feedback.setTextColor(color)
        feedback.announceForAccessibility(text)
    }

    fun shake() = board.shake()

    fun render(s: PlayState) {
        last = s
        val tf = GameFonts.typeface(st.ctx)
        hud.text = "مرحلهٔ ${s.index + 1} از ${s.total}" + if (s.bestScore > 0) "   ·   بهترین: ${s.bestScore}" else ""
        val badge = WordMarks.badge(st.ctx, WordMarkSettings.SRC_GAME, s.word.markKey)
        mark.text = badge?.text.orEmpty()
        mark.setTextColor(badge?.color ?: st.text)
        mark.contentDescription = badge?.description
        tickTimer(vm.elapsedMs())

        // سرنخ‌ها
        clueCard.removeAllViews()
        clueCard.addView(st.label(if (s.clue.primaryIsPhonetic) "آوانگاری را به دبیره بنویسید" else "واژه‌ای با این معنی را بسازید", 11.5f, dim = true))
        clueCard.addView(st.label(s.clue.primary, 20f, bold = true, center = true), st.lp(4))
        if (s.clueRevealed && s.clue.hasSecondary) {
            clueCard.addView(st.label((if (s.clue.secondaryIsPhonetic) "آوانگاری: " else "معنی: ") + s.clue.secondary, 13f, center = true), st.lp(6))
        }

        // خانه‌های ساخت (جهت خط: RTL یا LTR)
        val dir = if (s.rtl) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        slots.layoutDirection = dir
        slots.removeAllViews()
        val n = s.word.units.size
        val byId = s.tiles.associateBy { it.id }
        val boxSp = if (n > 9) 17f else 22f
        for (i in 0 until n) {
            val tile = s.chosen.getOrNull(i)?.let { byId[it] }
            val tv = TextView(st.ctx).apply {
                gravity = Gravity.CENTER
                typeface = tf
                textSize = boxSp
                text = tile?.label ?: ""
                setTextColor(if (i < s.locked) Color.WHITE else st.text)
                background = st.roundBg(if (i < s.locked) st.green else st.surface, if (tile == null) st.secondary else st.accent, 10)
                contentDescription = if (tile == null) "خانهٔ ${i + 1} خالی" else "خانهٔ ${i + 1}: ${tile.label}، برای برداشتن لمس کنید"
                setOnClickListener { vm.tapSlot(i) }
            }
            slots.addView(tv, LinearLayout.LayoutParams(0, st.dp(52), 1f).apply { setMargins(st.dp(2), 0, st.dp(2), 0) })
        }
        // پیش‌نمایش پیوسته (حروف چسبان به هم متصل دیده می‌شوند)
        preview.typeface = tf
        preview.textSize = 28f
        preview.textDirection = if (s.rtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
        preview.setTextColor(st.text)
        preview.text = GameText.join(s.chosen.mapNotNull { byId[it]?.unit })
        preview.visibility = if (s.chosen.size > 1) View.VISIBLE else View.GONE

        val missing = GameFonts.lacksGlyphs(st.ctx, s.word)
        warn.text = if (missing) "⚠ فونت انتخابی بعضی حرف‌ها را ندارد؛ از تنظیمات «فونت برنامه» را انتخاب کنید." else ""
        warn.visibility = if (missing) View.VISIBLE else View.GONE

        board.bind(s.tiles, s.chosen, s.highlightId, s.locked, tf,
            GameSettings.inputMode(st.ctx) == GameSettings.INPUT_CONNECT, GameSettings.tileScalePercent(st.ctx))
        board.alpha = if (s.solved) 0.55f else 1f
        board.isEnabled = !s.solved

        controls.visibility = if (s.solved) View.GONE else View.VISIBLE
        bBack.isEnabled = s.chosen.size > s.locked
        bHigh.isEnabled = s.canPlaceHint
        bReveal.isEnabled = s.canPlaceHint
        bClue.isEnabled = s.canClueHint
        renderResult(s, tf)
    }

    private fun renderResult(s: PlayState, tf: Typeface) {
        resultCard.removeAllViews()
        if (!s.solved) { resultCard.visibility = View.GONE; return }
        resultCard.visibility = View.VISIBLE
        val r = s.result
        resultCard.addView(st.label("آفرین! ✓", 16f, bold = true, center = true))
        resultCard.addView(TextView(st.ctx).apply {
            text = GameText.join(s.word.units)
            typeface = tf
            textSize = 30f
            gravity = Gravity.CENTER
            setTextColor(st.text)
            textDirection = if (s.rtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
        }, st.lp(6))
        val sub = listOf(s.word.phonetic, s.word.meaning).filter { it.isNotBlank() }.joinToString("  ·  ")
        if (sub.isNotEmpty()) resultCard.addView(st.label(sub, 13f, center = true), st.lp(4))
        if (r == null) {
            resultCard.addView(st.label("در حال ذخیرهٔ امتیاز…", 12f, center = true, dim = true), st.lp(8))
            return
        }
        val b = r.score
        resultCard.addView(st.label("امتیاز: ${b.total}   ${st.stars(b.stars)}", 16f, bold = true, center = true), st.lp(10))
        if (r.isRecord && r.previousBest > 0) resultCard.addView(st.label("رکورد تازه! 🎉 (قبلی: ${r.previousBest})", 12.5f, center = true), st.lp(2))
        val lines = StringBuilder("پایه ${b.base}")
        if (b.timeBonus > 0) lines.append("  ·  زمان +${b.timeBonus}")
        if (b.wrongPenalty > 0) lines.append("  ·  غلط‌ها −${b.wrongPenalty} (${r.wrongAttempts})")
        if (b.hintPenalty > 0) lines.append("  ·  راهنما −${b.hintPenalty} (${r.hints.total})")
        resultCard.addView(st.label(lines.toString(), 11.5f, center = true, dim = true), st.lp(4))
        if (r.nextIndex != null) resultCard.addView(st.button("مرحلهٔ بعد ‹") { vm.nextLevel() }, st.lp(10))
        else resultCard.addView(st.label("همهٔ مرحله‌های این بازی را گذراندید 🏆", 13f, center = true), st.lp(10))
        resultCard.addView(st.button("تکرار این مرحله (برای امتیاز بهتر)", false) { vm.retryLevel() }, st.lp(6))
        resultCard.addView(st.button("فهرست مرحله‌ها", false) { vm.onBack() }, st.lp(6))
    }
}
