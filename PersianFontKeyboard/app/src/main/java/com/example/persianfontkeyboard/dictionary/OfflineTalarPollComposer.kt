package com.example.persianfontkeyboard.dictionary

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputFilter
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.TehranTime
import com.example.persianfontkeyboard.TextColorManager
import com.example.persianfontkeyboard.ThemeManager
import com.example.persianfontkeyboard.showStyled

/**
 * ساخت نظرسنجی، مثل صفحهٔ «New Poll» تلگرام و با امکانات بیشتر.
 *
 * مثل تلگرام: پرسش، گزینه‌هایی که با نوشتن در آخرین کادر خودکار یکی تازه می‌شوند، و کلیدهای
 * «رأی ناشناس»، «چند پاسخ» و «حالت آزمون» (با انتخاب پاسخ درست و توضیح).
 * بیشتر از تلگرام: تا ۲۰ گزینه، چند پاسخ درست در آزمون، سقف تعداد پاسخ، مهلت (۱ ساعت تا ۷ روز)،
 * اجازهٔ تغییر رأی، پنهان‌بودن نتیجه تا رأی دادن، و ترتیب تصادفی گزینه‌ها برای هر نفر.
 *
 * @param onSend نظرسنجیِ درست‌شده را می‌گیرد (ارسال با خود تالار است)
 */
class OfflineTalarPollComposer(
    private val act: AppCompatActivity,
    private val onSend: (OfflineAttach) -> Unit
) {
    private var dialog: Dialog? = null

    private lateinit var question: EditText
    private lateinit var optionsHolder: LinearLayout
    private lateinit var moreHint: TextView
    private lateinit var explainBox: LinearLayout
    private lateinit var explain: EditText
    private lateinit var maxRow: LinearLayout
    private lateinit var maxText: TextView
    private lateinit var quizHint: TextView

    private class Row(val edit: EditText)

    private val rows = ArrayList<Row>()
    private val correct = HashSet<EditText>()

    private var anonymous = true
    private var multi = false
    private var quiz = false
    private var revote = true
    private var hideResults = false
    private var shuffle = false
    private var maxPick = 0          // ۰ = بی‌سقف
    private var deadlineHours = 0

    private fun dp(v: Int): Int = (v * act.resources.displayMetrics.density).toInt()
    private fun fg(): Int = TextColorManager.getColor(act)
    private fun sec(): Int = ThemeManager.themeColor(act, R.attr.appSecondaryText)
    private fun accent(): Int = ThemeManager.themeColor(act, R.attr.appAccent)
    private fun onAccent(): Int = ThemeManager.themeColor(act, R.attr.appOnAccent)
    private fun surface(): Int = ThemeManager.themeColor(act, R.attr.appSurface)
    private fun toast(s: String) = Toast.makeText(act, s, Toast.LENGTH_LONG).show()
    private fun num(n: Int): String = if (AppLang.isEnglish) "$n" else TehranTime.faDigits("$n")

    private fun text(s: String, sp: Float, color: Int = fg(), bold: Boolean = false): TextView = TextView(act).apply {
        text = s
        textSize = sp
        setTextColor(color)
        textDirection = AppLang.textDirection
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
    }

    private fun header(s: String): TextView = text(s, 13f, accent(), true).apply { setPadding(dp(4), dp(18), dp(4), dp(6)) }

    private fun input(hint: String, lines: Int, max: Int): EditText = EditText(act).apply {
        this.hint = hint
        setHintTextColor(sec())
        setTextColor(fg())
        textSize = 15f
        textDirection = AppLang.textDirection
        gravity = Gravity.START or Gravity.CENTER_VERTICAL
        background = GradientDrawable().apply { setColor(surface()); cornerRadius = dp(10).toFloat(); setStroke(dp(1), Color.argb(70, 128, 128, 128)) }
        setPadding(dp(12), dp(10), dp(12), dp(10))
        if (lines > 1) { minLines = lines; inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES }
        else { setSingleLine(true); inputType = android.text.InputType.TYPE_CLASS_TEXT }
        if (max > 0) filters = arrayOf(InputFilter.LengthFilter(max))
    }

    private fun lp(top: Int = 0) = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(top) }

    // ------------------------------------------------------------------ صفحه

    fun show() {
        val d = Dialog(act)
        dialog = d
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        d.setCancelable(false)

        val page = ThemeManager.themeColor(act, R.attr.appBackground)
        val root = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(page)
        }

        // نوار بالا: ← عنوان ... ارسال (مثل تلگرام)
        val bar = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(8), dp(12), dp(8))
            setBackgroundColor(ThemeManager.themeColor(act, R.attr.appToolbar))
        }
        val tb = ThemeManager.themeColor(act, R.attr.appToolbarText)
        bar.addView(text("←", 22f, tb, true).apply {
            gravity = Gravity.CENTER
            contentDescription = AppLang.t("بازگشت", "Back")
            setPadding(dp(12), dp(4), dp(12), dp(4))
            setOnClickListener { tryClose() }
        })
        bar.addView(text(AppLang.t("نظرسنجی تازه", "New poll"), 18f, tb, true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(SendIconButton.create(act, 9).apply {
            contentDescription = AppLang.t("ارسال", "Send")
            setOnClickListener { submit() }
        }, LinearLayout.LayoutParams(dp(40), dp(40)))
        root.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val col = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(28))
        }

        col.addView(header(AppLang.t("پرسش", "Question")))
        question = input(AppLang.t("پرسش خود را بپرسید", "Ask a question"), 2, OfflineTalarProtocol.MAX_POLL_QUESTION)
        col.addView(question, lp())

        col.addView(header(AppLang.t("گزینه‌ها", "Poll options")))
        optionsHolder = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        col.addView(optionsHolder, lp())
        moreHint = text("", 12f, sec()).apply { setPadding(dp(4), dp(8), dp(4), 0) }
        col.addView(moreHint, lp())
        repeat(2) { addRow(focus = false) }

        col.addView(header(AppLang.t("تنظیمات", "Settings")))
        col.addView(switchRow(AppLang.t("رأی ناشناس", "Anonymous voting"),
            AppLang.t("نام رأی‌دهنده‌ها دیده نمی‌شود.", "Nobody sees who voted."), anonymous) { anonymous = it })
        col.addView(switchRow(AppLang.t("چند پاسخ", "Multiple answers"),
            AppLang.t("هر نفر بیش از یک گزینه را می‌تواند بزند.", "People can pick more than one option."), multi) {
            multi = it
            if (!it && correct.size > 1) { val keep = correct.firstOrNull(); correct.clear(); keep?.let { k -> correct.add(k) } }
            if (!it) maxPick = 0
            syncExtras(); rebuildRows()
        })
        col.addView(switchRow(AppLang.t("حالت آزمون", "Quiz mode"),
            AppLang.t("گزینهٔ درست را مشخص می‌کنید؛ رأی قطعی است.", "You mark the right answer; votes are final."), quiz) {
            quiz = it
            if (!it) correct.clear()
            syncExtras(); rebuildRows()
        })
        quizHint = text(AppLang.t("کنار گزینهٔ درست را بزنید. در چندپاسخی می‌شود چند گزینه را درست دانست.",
            "Tap the circle next to the right answer. With multiple answers you can mark several."), 12f, sec()).apply { setPadding(dp(4), dp(4), dp(4), dp(2)); visibility = View.GONE }
        col.addView(quizHint, lp())

        explainBox = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        explainBox.addView(text(AppLang.t("توضیح (اختیاری)", "Explanation (optional)"), 12.5f, sec()).apply { setPadding(dp(4), dp(8), dp(4), dp(4)) })
        explain = input(AppLang.t("چرا این پاسخ درست است؟ بعد از پاسخ‌دادن دیده می‌شود.", "Why is it right? Shown after answering."), 2, OfflineTalarProtocol.MAX_POLL_EXPLAIN)
        explainBox.addView(explain, lp())
        col.addView(explainBox, lp())

        col.addView(header(AppLang.t("امکانات بیشتر", "More options")))
        col.addView(switchRow(AppLang.t("اجازهٔ تغییر رأی", "Allow changing the vote"),
            AppLang.t("خاموش = رأی پس از ثبت قطعی است.", "Off = a vote is final once cast."), revote) { revote = it })
        col.addView(switchRow(AppLang.t("نتیجه پس از رأی‌دادن", "Results after voting"),
            AppLang.t("تا رأی نداده‌اند درصدها پنهان است.", "Percentages stay hidden until someone votes."), hideResults) { hideResults = it })
        col.addView(switchRow(AppLang.t("ترتیب تصادفی گزینه‌ها", "Shuffle options"),
            AppLang.t("هر نفر ترتیب متفاوتی می‌بیند.", "Everyone sees a different order."), shuffle) { shuffle = it })

        maxRow = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(10), dp(4), dp(2))
            visibility = View.GONE
        }
        maxRow.addView(text(AppLang.t("سقف تعداد پاسخ", "Answer limit"), 14f), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        maxRow.addView(stepBtn("−") { maxPick = if (maxPick <= 2) 0 else maxPick - 1; syncExtras() })
        maxText = text("", 14f, fg(), true).apply { gravity = Gravity.CENTER; minWidth = dp(64) }
        maxRow.addView(maxText)
        maxRow.addView(stepBtn("+") {
            val cap = filledCount().coerceAtLeast(2)
            maxPick = if (maxPick == 0) 2 else (maxPick + 1).coerceAtMost(cap)
            syncExtras()
        })
        col.addView(maxRow, lp())

        col.addView(text(AppLang.t("مهلت رأی‌دادن", "Voting deadline"), 14f).apply { setPadding(dp(4), dp(14), dp(4), dp(6)) })
        val chips = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        val chipViews = ArrayList<TextView>()
        fun paintChips() = chipViews.forEachIndexed { i, v ->
            val on = OfflinePollLogic.DEADLINE_HOURS[i] == deadlineHours
            v.background = GradientDrawable().apply { setColor(if (on) accent() else Color.argb(45, 128, 128, 128)); cornerRadius = dp(20).toFloat() }
            v.setTextColor(if (on) onAccent() else fg())
        }
        for (h in OfflinePollLogic.DEADLINE_HOURS) {
            val label = when (h) {
                0 -> AppLang.t("بدون مهلت", "No limit")
                1 -> AppLang.t("۱ ساعت", "1 hour")
                6 -> AppLang.t("۶ ساعت", "6 hours")
                24 -> AppLang.t("۱ روز", "1 day")
                72 -> AppLang.t("۳ روز", "3 days")
                else -> AppLang.t("۷ روز", "7 days")
            }
            val v = text(label, 13f, fg(), true).apply {
                setPadding(dp(14), dp(8), dp(14), dp(8))
                setOnClickListener { deadlineHours = h; paintChips() }
            }
            chipViews.add(v)
            chips.addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(8) })
        }
        paintChips()
        col.addView(HorizontalScrollView(act).apply { isHorizontalScrollBarEnabled = false; addView(chips) }, lp())

        root.addView(ScrollView(act).apply { isFillViewport = true; addView(col) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        d.setContentView(root)
        d.window?.apply {
            setBackgroundDrawable(ColorDrawable(page))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        d.setOnKeyListener { _, key, ev ->
            if (key == KeyEvent.KEYCODE_BACK && ev.action == KeyEvent.ACTION_UP) { tryClose(); true } else false
        }
        syncExtras()
        d.show()
        question.requestFocus()
    }

    // ------------------------------------------------------------------ گزینه‌ها

    private fun filledCount(): Int = rows.count { it.edit.text.toString().isNotBlank() }

    private fun addRow(focus: Boolean) {
        if (rows.size >= OfflineTalarProtocol.MAX_POLL_OPTIONS) return
        val e = input(AppLang.t("گزینه ${num(rows.size + 1)}", "Option ${rows.size + 1}"), 1, OfflineTalarProtocol.MAX_ITEM)
        e.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                // مثل تلگرام: با نوشتن در آخرین کادر، کادر تازه می‌آید
                if (rows.lastOrNull()?.edit === e && !s.isNullOrBlank() && rows.size < OfflineTalarProtocol.MAX_POLL_OPTIONS) addRow(false)
                updateMoreHint()
            }
        })
        val r = Row(e)
        rows.add(r)
        optionsHolder.addView(rowView(r), lp(6))
        updateMoreHint()
        if (focus) e.requestFocus()
    }

    private fun rowView(r: Row): View {
        val line = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        if (quiz) {
            val on = r.edit in correct
            line.addView(text(if (on) "◉" else "○", 22f, if (on) accent() else sec(), true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(4), 0, dp(10), 0)
                contentDescription = AppLang.t("پاسخ درست", "Right answer")
                setOnClickListener {
                    if (r.edit.text.isNullOrBlank()) { toast(AppLang.t("اول گزینه را بنویسید.", "Write the option first.")); return@setOnClickListener }
                    if (multi) { if (!correct.add(r.edit)) correct.remove(r.edit) } else { correct.clear(); correct.add(r.edit) }
                    rebuildRows()
                }
            })
        }
        (r.edit.parent as? ViewGroup)?.removeView(r.edit)
        line.addView(r.edit, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        line.addView(text("↑", 18f, sec(), true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(6), dp(6), dp(6))
            contentDescription = AppLang.t("بالا بردن", "Move up")
            setOnClickListener {
                val i = rows.indexOf(r)
                if (i > 0) { rows.removeAt(i); rows.add(i - 1, r); rebuildRows() }
            }
        })
        line.addView(text("✕", 16f, sec(), true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(6), dp(4), dp(6))
            contentDescription = AppLang.t("حذف گزینه", "Remove option")
            setOnClickListener {
                if (rows.size <= 2) { r.edit.setText(""); return@setOnClickListener }
                rows.remove(r); correct.remove(r.edit)
                // همیشه یک کادر خالی آخر می‌ماند
                if (rows.last().edit.text.isNotBlank() && rows.size < OfflineTalarProtocol.MAX_POLL_OPTIONS) addRow(false)
                rebuildRows()
            }
        })
        return line
    }

    private fun rebuildRows() {
        optionsHolder.removeAllViews()
        for (r in rows) optionsHolder.addView(rowView(r), lp(6))
        // شمارهٔ راهنما بعد از جابه‌جایی
        rows.forEachIndexed { i, r -> r.edit.hint = AppLang.t("گزینه ${num(i + 1)}", "Option ${i + 1}") }
        updateMoreHint()
    }

    private fun updateMoreHint() {
        val left = OfflineTalarProtocol.MAX_POLL_OPTIONS - rows.size
        moreHint.text = if (left > 0)
            AppLang.t("می‌توانید ${num(left)} گزینهٔ دیگر اضافه کنید.", "You can add $left more option(s).")
        else
            AppLang.t("به بیشترین تعداد گزینه رسیدید.", "You've reached the maximum number of options.")
    }

    private fun syncExtras() {
        explainBox.visibility = if (quiz) View.VISIBLE else View.GONE
        quizHint.visibility = if (quiz) View.VISIBLE else View.GONE
        maxRow.visibility = if (multi) View.VISIBLE else View.GONE
        maxText.text = if (maxPick == 0) AppLang.t("بی‌سقف", "No limit") else num(maxPick)
    }

    // ------------------------------------------------------------------ ابزار نما

    private fun switchRow(title: String, sub: String, initial: Boolean, onChange: (Boolean) -> Unit): View {
        val line = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(8), dp(4), dp(8))
        }
        val t = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        t.addView(text(title, 15f))
        t.addView(text(sub, 11.5f, sec()))
        line.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val sw = SwitchCompat(act).apply {
            isChecked = initial
            setOnCheckedChangeListener { _, on -> onChange(on) }
        }
        line.addView(sw)
        line.setOnClickListener { sw.toggle() }
        return line
    }

    private fun stepBtn(s: String, onClick: () -> Unit): TextView = text(s, 20f, fg(), true).apply {
        gravity = Gravity.CENTER
        background = GradientDrawable().apply { setColor(Color.argb(45, 128, 128, 128)); cornerRadius = dp(18).toFloat() }
        layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
        setOnClickListener { onClick() }
    }

    // ------------------------------------------------------------------ ارسال و بستن

    private fun hasContent(): Boolean =
        question.text.isNotBlank() || rows.any { it.edit.text.isNotBlank() }

    private fun tryClose() {
        if (!hasContent()) { dialog?.dismiss(); return }
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("نظرسنجی دور ریخته شود؟", "Discard this poll?"))
            .setPositiveButton(AppLang.t("دور بریز", "Discard")) { _, _ -> dialog?.dismiss() }
            .setNegativeButton(AppLang.t("ادامه", "Keep editing"), null)
            .showStyled()
    }

    private fun submit() {
        val q = question.text.toString().trim()
        if (q.isEmpty()) { toast(AppLang.t("پرسش را بنویسید.", "Write the question.")); question.requestFocus(); return }
        val filled = rows.filter { it.edit.text.isNotBlank() }
        if (filled.size < 2) { toast(AppLang.t("دست‌کم دو گزینه لازم است.", "At least two options are required.")); return }
        val options = filled.map { it.edit.text.toString().trim() }
        val right = filled.withIndex().filter { it.value.edit in correct }.map { it.index }
        if (quiz && right.isEmpty()) { toast(AppLang.t("گزینهٔ درست را مشخص کنید.", "Mark the right answer.")); return }

        var flags = 0
        if (multi) flags = flags or PollFlags.MULTI
        if (anonymous) flags = flags or PollFlags.ANONYMOUS
        if (quiz) flags = flags or PollFlags.QUIZ or PollFlags.LOCKED
        if (!revote) flags = flags or PollFlags.LOCKED
        if (hideResults) flags = flags or PollFlags.HIDE_RESULTS
        if (shuffle) flags = flags or PollFlags.SHUFFLE

        val att = OfflineTalarProtocol.cleanAttach(
            OfflineAttach(
                AttachKind.POLL,
                name = q,
                body = if (quiz) explain.text.toString() else "",
                items = options,
                flags = flags,
                w = if (quiz) OfflinePollLogic.maskOf(right) else 0,
                h = if (multi) maxPick else 0,
                dur = OfflinePollLogic.deadlineAt(deadlineHours, System.currentTimeMillis())
            )
        )
        if (att == null) { toast(AppLang.t("پرسش و دست‌کم دو گزینه لازم است.", "A question and at least two options are required.")); return }
        dialog?.dismiss()
        onSend(att)
    }
}
