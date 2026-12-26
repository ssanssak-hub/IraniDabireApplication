package com.example.persianfontkeyboard.wordgame.ui

import android.animation.ObjectAnimator
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.MainMenuApply
import com.example.persianfontkeyboard.MenuTarget
import com.example.persianfontkeyboard.AncientScript
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.ScriptConverter
import com.example.persianfontkeyboard.wordgame.data.GameSettings
import com.example.persianfontkeyboard.wordgame.data.GameStats
import com.example.persianfontkeyboard.wordgame.domain.WordMatch
import com.example.persianfontkeyboard.ThemeManager
import com.example.persianfontkeyboard.dictionary.LanguageCatalog
import com.example.persianfontkeyboard.wordgame.data.GameRepository
import com.example.persianfontkeyboard.wordgame.data.GameSrs
import com.example.persianfontkeyboard.wordgame.data.WordMarkSettings
import com.example.persianfontkeyboard.wordgame.data.WordMarks
import com.example.persianfontkeyboard.wordgame.domain.ChoiceBuilder
import com.example.persianfontkeyboard.wordgame.domain.ChoiceMode
import com.example.persianfontkeyboard.wordgame.domain.ChoiceQuestion
import com.example.persianfontkeyboard.wordgame.domain.DailyChallenge
import com.example.persianfontkeyboard.wordgame.domain.GameWord
import com.example.persianfontkeyboard.wordgame.domain.MemoryCard
import com.example.persianfontkeyboard.wordgame.domain.MemoryDeck
import com.example.persianfontkeyboard.wordgame.domain.PlayKey
import kotlinx.coroutines.launch

/**
 * بازی‌های چندگزینه‌ای روی همان واژه‌های هر زبان و خط: معنی، واژه، شنیداری و خواندن دبیره؛ و «بازی حافظه».
 * پاسخ‌ها در تیک واژه‌ها و مرور فاصله‌دارِ بازی ثبت می‌شوند.
 */
class ChoiceGameActivity : AppCompatActivity() {

    companion object {
        private const val EXTRA_KEY = "play_key"
        private const val EXTRA_MODE = "mode"
        private const val EXTRA_MEMORY = "memory"
        private const val ROUND = 10

        fun intent(c: Context, key: PlayKey, mode: ChoiceMode): Intent =
            Intent(c, ChoiceGameActivity::class.java).putExtra(EXTRA_KEY, key.id).putExtra(EXTRA_MODE, mode.id)

        /** پنجرهٔ انتخاب نوع بازی. */
        fun pick(c: Context, key: PlayKey) {
            val modes = ChoiceMode.values()
            val names = arrayOf(
                AppLang.t("🔤 واژه را ببین، معنی را بزن", "🔤 See the word, pick the meaning"),
                AppLang.t("📖 معنی را ببین، واژه را بزن", "📖 See the meaning, pick the word"),
                AppLang.t("🔊 تلفظ را بشنو، واژه را بزن", "🔊 Hear it, pick the word"),
                AppLang.t("👁 دبیره را بخوان، آوانگاری را بزن", "👁 Read the script, pick the transcription"),
                AppLang.t("🃏 بازی حافظه: واژه و معنی را جفت کن", "🃏 Memory: match words with meanings")
            )
            AlertDialog.Builder(c)
                .setTitle(AppLang.t("بازی‌های دیگر", "More games"))
                .setItems(names) { _, i ->
                    c.startActivity(
                        if (i < modes.size) intent(c, key, modes[i])
                        else intent(c, key, ChoiceMode.MEANING).putExtra(EXTRA_MEMORY, true)
                    )
                }
                .setNegativeButton(AppLang.t("بستن", "Close"), null)
                .show()
        }
    }

    private lateinit var st: GameStyle
    private lateinit var body: LinearLayout
    private val voice = GameVoice(this)
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var key: PlayKey
    private lateinit var mode: ChoiceMode
    private var rtl = false
    private var questions: List<ChoiceQuestion> = emptyList()
    private var index = 0
    private var score = 0
    private var answered = false
    private var streak = 0
    private lateinit var confetti: ConfettiView

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        LanguageCatalog.init(this)
        st = GameStyle(this)
        key = PlayKey.parse(intent.getStringExtra(EXTRA_KEY).orEmpty())
        mode = ChoiceMode.fromId(intent.getStringExtra(EXTRA_MODE))

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            layoutDirection = AppLang.layoutDirection
            setBackgroundColor(st.background)
        }
        val bar = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(st.dp(8), st.dp(8), st.dp(8), st.dp(8))
            setBackgroundColor(st.color(R.attr.appToolbar))
        }
        bar.addView(ImageButton(this).apply {
            setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
            setBackgroundResource(android.R.color.transparent)
            contentDescription = AppLang.t("بازگشت", "Back")
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(st.dp(44), st.dp(44)))
        bar.addView(TextView(this).apply {
            text = AppLang.t("بازی واژگان · بازی‌های دیگر", "Word game · More games")
            setTextColor(st.color(R.attr.appToolbarText))
            textSize = 14f
            setTypeface(Typeface.DEFAULT_BOLD)
            setPadding(st.dp(8), 0, st.dp(8), 0)
        })
        root.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = AppLang.layoutDirection
            setPadding(st.dp(14), st.dp(12), st.dp(14), st.dp(24))
        }
        root.addView(ScrollView(this).apply { isFillViewport = true; addView(body) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        MainMenuApply.attach(this, MenuTarget.WORD_GAME)
        // لایهٔ کاغذرنگی روی کل صفحه (لمس را مصرف نمی‌کند)
        confetti = ConfettiView(this)
        addContentView(confetti, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        start()
    }

    private fun start() {
        body.removeAllViews()
        body.addView(st.label(AppLang.t("در حال ساخت پرسش‌ها…", "Building the questions…"), 13f, center = true))
        lifecycleScope.launch {
            val set = try { GameRepository.get(this@ChoiceGameActivity).levelSet(key) } catch (e: Exception) { null }
            if (set == null || set.isEmpty) {
                body.removeAllViews()
                body.addView(st.label(AppLang.t("برای این زبان و خط واژهٔ مناسبی نیست.", "There is no suitable word for this language and script."), 13f, center = true))
                return@launch
            }
            rtl = set.rtl
            if (intent.getBooleanExtra(EXTRA_MEMORY, false)) {
                memory(set.words)
                return@launch
            }
            questions = ChoiceBuilder.build(mode, set.words, ROUND)
            if (questions.isEmpty()) {
                body.removeAllViews()
                body.addView(st.label(AppLang.t("برای این بازی واژهٔ کافی (با معنی یا آوانگاری) نیست؛ دست‌کم دو واژه لازم است.", "There aren't enough words (with a meaning or transcription) for this game; at least two are needed."), 13f, center = true))
                return@launch
            }
            index = 0
            score = 0
            streak = 0
            show()
        }
    }

    // ───────── بازی حافظه ─────────

    private fun memory(words: List<GameWord>) {
        body.removeAllViews()
        handler.removeCallbacksAndMessages(null)
        val deck = MemoryDeck.build(words)
        if (deck.isEmpty()) {
            body.addView(st.label(AppLang.t("برای بازی حافظه دست‌کم دو واژه با معنی یا آوانگاری لازم است.", "The memory game needs at least two words with a meaning or transcription."), 13f, center = true))
            return
        }
        val pairs = deck.size / 2
        var found = 0
        var tries = 0
        var open: Pair<MemoryCard, android.widget.Button>? = null
        var busy = false
        fun status() = AppLang.t("جفت $found از $pairs  ·  تلاش $tries", "Pairs $found of $pairs  ·  tries $tries")
        val chip = st.chip(status(), st.withAlpha(st.accent, 60), st.text)
        body.addView(chip)

        fun flip(b: android.widget.Button, card: MemoryCard?) {
            fun face() {
                b.text = card?.text ?: "❓"
                b.contentDescription = card?.text ?: AppLang.t("کارت پشت‌ورو", "Face-down card")
                b.typeface = if (card?.isWord == true) GameFonts.typefaceFor(this, card.word) else Typeface.DEFAULT
            }
            face()
            // متن اول عوض می‌شود تا قطع‌شدن انیمیشن کارت را پنهان نگذارد
            if (!GameSettings.effects(this)) return
            b.scaleX = 0f
            b.animate().scaleX(1f).setDuration(160).start()
        }

        var row: LinearLayout? = null
        deck.forEachIndexed { i, card ->
            if (i % 3 == 0) row = LinearLayout(this).also { body.addView(it, st.lp(6)) }
            val b = st.button("❓", false) {}
            b.isAllCaps = false
            b.minWidth = 0
            b.minimumWidth = 0
            b.textSize = 15f
            b.contentDescription = AppLang.t("کارت پشت‌ورو", "Face-down card")
            row?.addView(b, LinearLayout.LayoutParams(0, st.dp(92), 1f).apply { marginStart = st.dp(3); marginEnd = st.dp(3) })
            b.setOnClickListener {
                val first = open
                if (busy || first?.second === b) return@setOnClickListener
                flip(b, card)
                if (card.isWord) voice.pronounce(card.word)
                if (first == null) {
                    open = card to b
                    return@setOnClickListener
                }
                open = null
                tries++
                if (first.first.pair == card.pair) {
                    found++
                    for (x in listOf(first.second, b)) {
                        x.isEnabled = false
                        x.backgroundTintList = android.content.res.ColorStateList.valueOf(st.green)
                        x.setTextColor(android.graphics.Color.WHITE)
                    }
                    answerFx(true, b, null)
                    if (found == pairs) handler.postDelayed({ memoryDone(words, pairs, tries) }, 900L)
                } else {
                    busy = true
                    handler.postDelayed({
                        flip(first.second, null)
                        flip(b, null)
                        busy = false
                    }, 1100L)
                }
                chip.text = status()
            }
        }
    }

    private fun memoryDone(words: List<GameWord>, pairs: Int, tries: Int) {
        body.removeAllViews()
        // امتیاز کامل برای بازی کم‌خطا
        val correct = (pairs * 2 - tries / 2).coerceIn(1, pairs)
        val xp = GameStats.recordPractice(this, correct, pairs)
        val stars = if (tries <= pairs * 3 / 2) 3 else if (tries <= pairs * 5 / 2) 2 else 1
        val card = st.elevatedCard()
        card.addView(st.label(AppLang.t("همهٔ جفت‌ها پیدا شد 🎉", "All pairs found 🎉"), 18f, bold = true, center = true))
        card.addView(st.label(st.stars(stars), 34f, center = true), st.lp(6))
        card.addView(st.label(AppLang.t("$pairs جفت با $tries تلاش", "$pairs pairs in $tries tries"), 15f, center = true), st.lp(6))
        card.addView(st.label(AppLang.t("+$xp XP (به آمار و روزهای پیاپی شما افزوده شد)", "+$xp XP (added to your stats and streak)"), 12.5f, dim = true, center = true), st.lp(6))
        body.addView(card, st.lp(10))
        body.addView(st.button(AppLang.t("دوباره", "Again")) { memory(words) }, st.lp(12))
        body.addView(st.button(AppLang.t("بازگشت", "Back"), false) { finish() }, st.lp(6))
    }

    private fun show() {
        answered = false
        val q = questions[index]
        val tf = GameFonts.typefaceFor(this, q.word)
        body.removeAllViews()
        body.addView(st.chip(AppLang.t("پرسش ${index + 1}/${questions.size}  ·  امتیاز $score", "Question ${index + 1}/${questions.size}  ·  score $score"), st.withAlpha(st.accent, 60), st.text))
        val card = st.elevatedCard()
        val hint = when (mode) {
            ChoiceMode.MEANING -> AppLang.t("معنی این واژه کدام است؟", "What does this word mean?")
            ChoiceMode.WORD -> AppLang.t("کدام واژه این معنی را دارد؟", "Which word has this meaning?")
            ChoiceMode.LISTEN -> AppLang.t("تلفظ را بشنوید و واژه را انتخاب کنید", "Listen and choose the word")
            ChoiceMode.READ -> AppLang.t("آوانگاری این واژه کدام است؟", "What is the transcription of this word?")
        }
        card.addView(st.label(hint, 11.5f, dim = true, center = true))
        if (q.prompt.isNotBlank()) {
            card.addView(TextView(this).apply {
                text = q.prompt
                textSize = if (mode == ChoiceMode.WORD) 21f else 32f
                if (mode != ChoiceMode.WORD) typeface = tf
                gravity = Gravity.CENTER
                setTextColor(st.text)
                textDirection = if (mode != ChoiceMode.WORD && rtl) android.view.View.TEXT_DIRECTION_RTL else android.view.View.TEXT_DIRECTION_FIRST_STRONG
            }, st.lp(8))
        }
        if (mode == ChoiceMode.READ) letterGuide(q)?.let { card.addView(st.label(it, 12f, dim = true, center = true), st.lp(8)) }
        if (mode == ChoiceMode.LISTEN) {
            card.addView(st.button(AppLang.t("🔊 دوباره بشنو", "🔊 Hear again"), false) { voice.pronounce(q.word) }, st.lp(8))
        }
        body.addView(card, st.lp(10))
        val optionBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val buttons = ArrayList<android.widget.Button>()
        q.options.forEachIndexed { i, text ->
            val b = st.button(text, false) { onAnswer(i, buttons) }
            if (mode == ChoiceMode.WORD || mode == ChoiceMode.LISTEN) {
                b.typeface = tf
                b.textSize = 18f
            }
            buttons.add(b)
            optionBox.addView(b, st.lp(6))
        }
        body.addView(optionBox, st.lp(10))
        // وقتی پاسخ خودِ واژه است (معنی ← واژه، شنیداری)، می‌شود آن را گفت یا نوشت
        if (mode == ChoiceMode.WORD || mode == ChoiceMode.LISTEN) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            if (GameSettings.voiceAnswer(this)) {
                row.addView(st.button(AppLang.t("🎤 بگو", "🎤 Say it"), false) {
                    listenAnswer(q, buttons)
                }, st.lp(0, 1f))
            }
            if (GameSettings.handwritingAnswer(this)) {
                lateinit var penButton: android.widget.Button
                penButton = st.button(AppLang.t("✍ بنویس", "✍ Write it"), false) {
                    com.example.persianfontkeyboard.handwriting.HandwritingPad.show(
                        this,
                        com.example.persianfontkeyboard.handwriting.HandwritingPad.Target(
                            insert = { piece -> checkInput(q, piece, null, null, buttons) },
                            source = com.example.persianfontkeyboard.handwriting.HandwritingQuick.SRC_PAD,
                            // با عوض شدن پرسش دکمه از صفحه برداشته می‌شود و نوشتن هم بسته می‌شود
                            alive = { !answered && penButton.isAttachedToWindow },
                            once = true
                        )
                    )
                }
                com.example.persianfontkeyboard.handwriting.ScreenInkFab.attach(this, penButton, com.example.persianfontkeyboard.handwriting.HandwritingQuick.SRC_PAD)
                row.addView(penButton, st.lp(0, 1f))
            }
            if (row.childCount > 0) body.addView(row, st.lp(6))
        }
        if (mode == ChoiceMode.LISTEN) voice.pronounce(q.word)
    }

    /** راهنمای حرف‌های دبیرهٔ باستانی: هر نشانه با نویسه‌گردانی لاتین و فارسی‌اش. */
    private fun letterGuide(q: ChoiceQuestion): String? {
        val script = AncientScript.values().firstOrNull { it.title == key.script } ?: return null
        val table = try { ScriptConverter.alphabet(script) } catch (e: Exception) { return null }
        val parts = q.word.units.distinct().mapNotNull { u ->
            val e = table.firstOrNull { (it.seq ?: String(Character.toChars(it.cp))) == u } ?: return@mapNotNull null
            "$u = ${e.latin} (${e.persian})"
        }
        if (parts.isEmpty()) return null
        return AppLang.t("راهنمای حروف: ", "Letter guide: ") + parts.joinToString("  ·  ")
    }

    private fun listenAnswer(q: ChoiceQuestion, buttons: List<android.widget.Button>) {
        if (answered) return
        voice.listen(key) { pick -> checkInput(q, pick.text, pick.word?.id, pick.word?.term, buttons) }
    }

    /** گفتن یا نوشتنِ خودِ واژه: اگر درست بود همان گزینهٔ درست زده می‌شود؛ اگر نه فقط پیام (پاسخ غلط ثبت نمی‌شود). */
    private fun checkInput(q: ChoiceQuestion, text: String, heardId: String?, heardTerm: String?, buttons: List<android.widget.Button>) {
        if (answered) return
        if (WordMatch.matches(q.word, text, heardId, heardTerm)) onAnswer(q.correct, buttons)
        else Toast.makeText(this, AppLang.t("این همان واژه نبود؛ دوباره امتحان کنید.", "That wasn't the word; try again."), Toast.LENGTH_SHORT).show()
    }

    private fun onAnswer(i: Int, buttons: List<android.widget.Button>) {
        if (answered) return
        answered = true
        val q = questions[index]
        val ok = i == q.correct
        if (ok) score += 10
        fun paint(b: android.widget.Button, color: Int) {
            b.backgroundTintList = android.content.res.ColorStateList.valueOf(color)
            b.setTextColor(android.graphics.Color.WHITE)
        }
        paint(buttons[q.correct], st.green)
        if (!ok) paint(buttons[i], st.red)
        if (ok) streak++ else streak = 0
        answerFx(ok, buttons[q.correct], if (ok) null else buttons[i])
        WordMarks.record(this, WordMarkSettings.SRC_GAME, q.word.markKey, ok)
        GameSrs.record(this, key.id, q.word.wordKey, ok, DailyChallenge.dayNumber())
        val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(info, st.lp(10))
        val hw = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(hw, st.lp(6))
        GameHandwriting.show(this, hw, q.word, 90)
        GameWordInfo.show(this, info, q.word)
        if (mode != ChoiceMode.LISTEN) voice.pronounce(q.word)
        body.addView(st.button(if (index + 1 < questions.size) AppLang.t("بعدی ‹", "Next ‹") else AppLang.t("پایان", "Finish")) {
            index++
            if (index < questions.size) show() else finishScreen()
        }, st.lp(10))
    }

    /** جلوهٔ ویژهٔ درست و غلط: جهشِ گزینهٔ درست + کاغذرنگی، یا لرزشِ گزینهٔ نادرست؛ با تنظیم‌های جلوه و لرزشِ بازی. */
    private fun answerFx(ok: Boolean, correctBtn: View, wrongBtn: View?) {
        if (GameSettings.haptics(this)) {
            val sdk30 = android.os.Build.VERSION.SDK_INT >= 30
            window.decorView.performHapticFeedback(
                if (ok) (if (sdk30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.KEYBOARD_TAP)
                else (if (sdk30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS)
            )
        }
        if (!GameSettings.effects(this)) return
        correctBtn.animate().scaleX(1.06f).scaleY(1.06f).setDuration(180).withEndAction {
            correctBtn.animate().scaleX(1f).scaleY(1f).setDuration(260).setInterpolator(OvershootInterpolator(3f)).start()
        }.start()
        if (ok) {
            confetti.burst(intArrayOf(st.green, st.gold, st.accent, st.orange), if (streak >= 3) 90 else 45)
        } else wrongBtn?.let {
            ObjectAnimator.ofFloat(it, "translationX", 0f, 24f, -24f, 18f, -18f, 9f, -9f, 0f).apply { duration = 460 }.start()
        }
    }

    private fun finishScreen() {
        body.removeAllViews()
        val total = questions.size * 10
        val xp = GameStats.recordPractice(this, score / 10, questions.size)
        val card = st.elevatedCard()
        card.addView(st.label(AppLang.t("پایان بازی 🎉", "Game over 🎉"), 18f, bold = true, center = true))
        card.addView(st.label(AppLang.t("امتیاز شما: $score از $total", "Your score: $score of $total"), 15f, center = true), st.lp(8))
        card.addView(st.label(AppLang.t("+$xp XP (به آمار و روزهای پیاپی شما افزوده شد)", "+$xp XP (added to your stats and streak)"), 12.5f, dim = true, center = true), st.lp(6))
        body.addView(card, st.lp(10))
        body.addView(st.button(AppLang.t("دوباره", "Again")) { start() }, st.lp(12))
        body.addView(st.button(AppLang.t("بازگشت", "Back"), false) { finish() }, st.lp(6))
    }

    override fun onPause() {
        voice.stop()
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        voice.release()
        super.onDestroy()
    }
}
