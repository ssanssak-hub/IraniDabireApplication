package com.example.persianfontkeyboard

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.os.Build
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.widget.SwitchCompat
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

/**
 * کارت‌های مرور واژگان (روش لایتنر ساده).
 * مجموعهٔ کارت‌ها یا «علاقه‌مندی‌های همهٔ دبیره‌ها» است (ستاره‌ی صفحهٔ واژگان کاربردی)
 * یا همهٔ واژگان یک دبیره. هر کارت اول فقط شکل دبیره را نشان می‌دهد؛
 * با «نمایش پاسخ» آوانویسی و معنی دیده می‌شود. «می‌دانستم» کارت را به جعبهٔ بعدی می‌برد
 * (مرور بعدی دیرتر)، «نمی‌دانستم» آن را به جعبهٔ اول برمی‌گرداند و دوباره در همین دور می‌آورد.
 */
class ReviewCardsActivity : AppCompatActivity() {

    companion object {
        private const val PREFS = "review_prefs"
        private const val MAX_PER_SESSION = 20
        private val INTERVAL_DAYS = intArrayOf(0, 1, 3, 7, 14, 30)
        private val GREEN = Color.parseColor("#2E7D32")
        private val RED = Color.parseColor("#C62828")
    }

    private lateinit var content: LinearLayout
    private var glyphTypeface: Typeface = Typeface.DEFAULT
    private val scripts = AncientScript.values()
    private var deckIndex = 0      // 0 = علاقه‌مندی‌ها، بقیه = دبیره‌ی (index - 1)
    private var queue = ArrayList<CommonWord>()
    private var done = 0
    private var total = 0
    private var reminderSwitch: SwitchCompat? = null
    private var ignoreReminderSwitch = false

    private val notifPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                ReviewReminder.setEnabled(this, true)
                Toast.makeText(this, "یادآور روشن شد (هر روز ساعت ۱۹)", Toast.LENGTH_LONG).show()
            } else {
                ignoreReminderSwitch = true
                reminderSwitch?.isChecked = false
                ignoreReminderSwitch = false
                Toast.makeText(this, "بدون اجازهٔ اعلان، یادآور روشن نمی‌شود", Toast.LENGTH_LONG).show()
            }
        }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun color(attr: Int): Int = ThemeManager.themeColor(this, attr)
    private fun textColor(): Int = TextColorManager.getColor(this)
    private fun prefs() = getSharedPreferences(PREFS, MODE_PRIVATE)

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)

        glyphTypeface = AncientGlyphs.baseTypeface(this) ?: Typeface.DEFAULT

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
                text = "کارت‌های مرور واژگان"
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
        MainMenuApply.attach(this, MenuTarget.REVIEW_CARDS)
        com.example.persianfontkeyboard.wordgame.data.WordMarks.preload(this)

        deckIndex = prefs().getInt("deck", 0).coerceIn(0, scripts.size)
        showSetup()
    }

    // ---------------------------------------------------------------------------------
    // ابزار نما
    // ---------------------------------------------------------------------------------

    private fun label(text: String, sizeSp: Float, bold: Boolean = false, center: Boolean = false): TextView =
        TextView(this).apply {
            this.text = text
            textSize = sizeSp
            setTextColor(textColor())
            textDirection = View.TEXT_DIRECTION_RTL
            setLineSpacing(0f, 1.2f)
            if (bold) setTypeface(Typeface.DEFAULT_BOLD)
            if (center) gravity = Gravity.CENTER_HORIZONTAL
        }

    private fun params(top: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = dp(top) }

    private fun button(text: String, tint: Int = color(R.attr.appAccent), onClick: () -> Unit): Button =
        Button(this).apply {
            this.text = text
            textSize = 13f
            setTextColor(if (tint == color(R.attr.appAccent)) color(R.attr.appOnAccent) else Color.WHITE)
            backgroundTintList = ColorStateList.valueOf(tint)
            setOnClickListener { onClick() }
        }

    // ---------------------------------------------------------------------------------
    // دادهٔ کارت‌ها
    // ---------------------------------------------------------------------------------

    private fun deckWords(): List<CommonWord> {
        val base: List<CommonWord> = if (deckIndex == 0) {
            scripts.flatMap { s ->
                val favs = WordFavorites.get(this, s)
                CommonWords.forScript(s).filter { favs.contains(it.key) }
            }
        } else {
            CommonWords.forScript(scripts[deckIndex - 1])
        }
        return base.filter { it.converted().isNotBlank() }
    }

    private fun today(): Long = DailyWord.dayNumber()

    private fun dueDay(w: CommonWord): Long = prefs().getLong("due_${w.key}", 0L)
    private fun box(w: CommonWord): Int = prefs().getInt("box_${w.key}", 0)

    private fun saveProgress(w: CommonWord, newBox: Int) {
        val b = newBox.coerceIn(0, INTERVAL_DAYS.size - 1)
        prefs().edit()
            .putInt("box_${w.key}", b)
            .putLong("due_${w.key}", today() + INTERVAL_DAYS[b])
            .apply()
    }

    // ---------------------------------------------------------------------------------
    // صفحهٔ شروع
    // ---------------------------------------------------------------------------------

    private fun showSetup() {
        content.removeAllViews()
        content.addView(
            label(
                "کارت‌های امروز برای مرور آماده است. برای ساختن مجموعه‌ی شخصی، در صفحهٔ «واژگان کاربردی و معروف» واژه‌ها را ستاره‌دار کنید یا در «واژهٔ روز» به مرور بیفزایید.",
                12.5f
            ),
            params()
        )

        val spinner = Spinner(this)
        val names = listOf("علاقه‌مندی‌های من (همهٔ دبیره‌ها)") + scripts.map { "همهٔ واژگان: ${it.title}" }
        spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, names)
            .also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
        spinner.setSelection(deckIndex)
        content.addView(spinner, params(10))

        val info = label("", 12.5f)
        content.addView(info, params(10))

        fun refresh() {
            deckIndex = spinner.selectedItemPosition.coerceAtLeast(0)
            prefs().edit().putInt("deck", deckIndex).apply()
            val words = deckWords()
            val due = words.count { dueDay(it) <= today() }
            info.text = when {
                words.isEmpty() -> "این مجموعه خالی است. چند واژه را ستاره‌دار کنید یا یک دبیره را انتخاب کنید."
                due == 0 -> "امروز کارتی برای مرور نیست (از ${words.size} کارت). می‌توانید همه را دوباره مرور کنید."
                else -> "$due کارت برای مرور امروز آماده است (از ${words.size} کارت)."
            }
        }
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) = refresh()
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        refresh()

        content.addView(button("مرور کارت‌های امروز") { startSession(onlyDue = true) }, params(12))
        content.addView(button("مرور همهٔ کارت‌ها") { startSession(onlyDue = false) }, params(6))
        reminderSwitch = SwitchCompat(this).apply {
            text = "یادآور روزانهٔ مرور (ساعت ۱۹، فقط وقتی کارت آماده باشد)"
            setTextColor(textColor())
            textSize = 13f
            isChecked = ReviewReminder.isEnabled(this@ReviewCardsActivity)
            setOnCheckedChangeListener { _, checked ->
                if (ignoreReminderSwitch) return@setOnCheckedChangeListener
                if (!checked) {
                    ReviewReminder.setEnabled(this@ReviewCardsActivity, false)
                    Toast.makeText(this@ReviewCardsActivity, "یادآور خاموش شد", Toast.LENGTH_SHORT).show()
                } else if (Build.VERSION.SDK_INT >= 33 &&
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    ReviewReminder.setEnabled(this@ReviewCardsActivity, true)
                    Toast.makeText(this@ReviewCardsActivity, "یادآور روشن شد (هر روز ساعت ۱۹)", Toast.LENGTH_LONG).show()
                }
            }
        }
        content.addView(reminderSwitch, params(14))
        content.addView(com.example.persianfontkeyboard.wordgame.ui.MarkWidgets.settingsLink(this), params(10))
    }

    private fun startSession(onlyDue: Boolean) {
        val words = deckWords()
        val picked = (if (onlyDue) words.filter { dueDay(it) <= today() } else words)
            .shuffled().take(MAX_PER_SESSION)
        if (picked.isEmpty()) {
            content.removeAllViews()
            content.addView(label("کارتی برای مرور نیست.", 14f, center = true), params(10))
            content.addView(button("بازگشت") { showSetup() }, params(12))
            return
        }
        queue = ArrayList(picked)
        total = picked.size
        done = 0
        showCard()
    }

    // ---------------------------------------------------------------------------------
    // نمایش کارت
    // ---------------------------------------------------------------------------------

    private fun showCard() {
        if (queue.isEmpty()) {
            showFinished()
            return
        }
        val word = queue.first()
        val script = word.script
        content.removeAllViews()

        content.addView(label("مانده: ${queue.size}  ·  یاد گرفته‌شده در این دور: $done از $total", 12f), params())
        content.addView(label(script.title, 12.5f, center = true), params(8))
        com.example.persianfontkeyboard.wordgame.ui.MarkWidgets.statusView(this, com.example.persianfontkeyboard.wordgame.data.WordMarkSettings.SRC_REVIEW, script.title, word.converted())?.let { content.addView(it, params(2)) }

        content.addView(
            TextView(this).apply {
                text = word.converted()
                typeface = glyphTypeface
                textSize = 46f
                setTextColor(textColor())
                gravity = Gravity.CENTER
                textDirection = if (script.rtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
                setBackgroundColor(color(R.attr.appSurface))
                setPadding(dp(10), dp(30), dp(10), dp(30))
            },
            params(8)
        )

        // دست‌خط واژه (اگر ثبت شده) زیر خود واژه
        val hwHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(hwHolder, params(8))
        com.example.persianfontkeyboard.handwriting.HandwritingUi.fillText(
            this, hwHolder, listOf(word.converted(), word.latin),
            com.example.persianfontkeyboard.handwriting.HandwritingSettings.Place.REVIEW, 100, tryWords = false
        )

        val answer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        answer.addView(label(word.latin, 17f, bold = true, center = true), params(12))
        answer.addView(label(word.meaning, 14f, center = true), params(4))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(
            button("نمی‌دانستم", RED) {
                saveProgress(word, 0)
                com.example.persianfontkeyboard.wordgame.data.WordMarks.record(this@ReviewCardsActivity, com.example.persianfontkeyboard.wordgame.data.WordMarkSettings.SRC_REVIEW, word.script.title, word.converted(), false)
                queue.removeAt(0)
                queue.add(word)          // همین دور دوباره می‌آید
                showCard()
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        row.addView(
            button("می‌دانستم", GREEN) {
                saveProgress(word, box(word) + 1)
                com.example.persianfontkeyboard.wordgame.data.WordMarks.record(this@ReviewCardsActivity, com.example.persianfontkeyboard.wordgame.data.WordMarkSettings.SRC_REVIEW, word.script.title, word.converted(), true)
                queue.removeAt(0)
                done++
                showCard()
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(8) }
        )
        answer.addView(row, params(14))
        content.addView(answer, params())

        val show = button("نمایش پاسخ") {}
        show.setOnClickListener {
            answer.visibility = View.VISIBLE
            show.visibility = View.GONE
        }
        content.addView(show, params(14))
        content.addView(button("پایان مرور") { showSetup() }, params(8))
    }

    private fun showFinished() {
        content.removeAllViews()
        content.addView(label("دور مرور تمام شد 🎉", 16f, bold = true, center = true), params(10))
        content.addView(label("$total کارت را مرور کردید. کارت‌ها به‌تدریج با فاصلهٔ بیشتر دوباره می‌آیند.", 13f, center = true), params(8))
        content.addView(button("بازگشت") { showSetup() }, params(16))
    }
}
