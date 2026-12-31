package com.example.persianfontkeyboard.wordgame.learn

import com.example.persianfontkeyboard.physical.showPersian
import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog

/** پنجره‌های «ویرایشگر واژه‌ها»، «این غلط است» (دفتر خطاها) و «آزمون واژه‌های دوگانه». */
object DabirehExtras {

    private fun column(a: Activity) = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 24, 40, 8) }
    private fun label(a: Activity, t: String, sp: Float = 13f) = TextView(a).apply { text = t; textSize = sp }
    private fun button(a: Activity, t: String, run: () -> Unit) = Button(a).apply { text = t; isAllCaps = false; setOnClickListener { run() } }
    private fun dialog(a: Activity, title: String, content: View) = AlertDialog.Builder(a).setTitle(title)
        .setView(ScrollView(a).also { it.addView(content) }).setPositiveButton("بستن", null).showPersian()

    private fun field(a: Activity, hintText: String, rtl: Boolean, face: Typeface? = null) = EditText(a).apply {
        hint = hintText
        setSingleLine()
        textDirection = if (rtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
        if (!rtl) inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        face?.let { typeface = it }
    }

    // ------------------------------------------------------------------ ویرایشگر واژه‌ها
    fun editor(a: Activity, appTf: Typeface, onImport: () -> Unit, onExport: () -> Unit, changed: () -> Unit) {
        val box = column(a)
        val fa = field(a, "واژهٔ فارسی-عربی", true)
        val keys = field(a, "دبیره (کلیدها)", false)
        val preview = label(a, "", 22f).apply { typeface = appTf }
        keys.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, x: Int, y: Int, z: Int) {}
            override fun onTextChanged(s: CharSequence?, x: Int, y: Int, z: Int) { preview.text = s }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        val search = field(a, "جستجو…", true)
        val list = column(a).apply { setPadding(0, 0, 0, 0) }
        fun refresh() {
            list.removeAllViews()
            val q = search.text.toString().trim()
            val all = LearnSettings.exceptions(a).filter { q.isEmpty() || q in it.first || q in it.second }
            list.addView(label(a, "${all.size} واژه (برای ویرایش لمس کنید)"))
            for ((w, k) in all.take(200)) list.addView(button(a, "$w  ←  $k") {
                AlertDialog.Builder(a).setTitle(w)
                    .setItems(arrayOf("ویرایش", "حذف")) { _, i ->
                        if (i == 0) { fa.setText(w); keys.setText(k) }
                        else { LearnSettings.removeException(a, w); refresh(); changed() }
                    }.showPersian()
            })
        }
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, x: Int, y: Int, z: Int) {}
            override fun onTextChanged(s: CharSequence?, x: Int, y: Int, z: Int) = refresh()
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        box.addView(label(a, "واژه‌های خودتان بر همهٔ فهرست‌ها و قاعده‌ها مقدم‌اند."))
        box.addView(fa); box.addView(keys); box.addView(preview)
        box.addView(button(a, "ذخیره") {
            val p = DabirehCsv.read(fa.text.toString().trim() + "," + keys.text.toString().trim())
            val word = p.words.firstOrNull()
            if (word == null) Toast.makeText(a, "یک واژه و کلیدهای ۳۶گانهٔ آن را بنویسید", Toast.LENGTH_SHORT).show()
            else {
                LearnSettings.setException(a, word.first, word.second)
                fa.setText(""); keys.setText(""); refresh(); changed()
            }
        })
        box.addView(button(a, "⬇ ورود از CSV") { onImport() })
        box.addView(button(a, "⬆ خروجی CSV") { onExport() })
        box.addView(search); box.addView(list)
        refresh()
        dialog(a, "واژه‌های سه‌خطی من", box)
    }

    // ------------------------------------------------------------------ دفتر خطاها
    /** [words]: (فارسی، دبیرهٔ نشان‌داده‌شده). */
    fun report(a: Activity, appTf: Typeface, words: List<Pair<String, String>>, changed: () -> Unit) {
        val box = column(a)
        val list = words.filter { it.first.isNotBlank() }.distinct()
        if (list.isEmpty()) box.addView(label(a, "اول متنی تبدیل کنید."))
        else box.addView(label(a, "کدام واژه غلط است؟"))
        for ((fa, wrong) in list.take(60)) box.addView(button(a, "$fa  ←  $wrong") {
            val word = DabirehCore.stripMarks(fa)
            val right = field(a, "شکل درست (کلیدها)", false, appTf).apply { setText(wrong) }
            AlertDialog.Builder(a).setTitle("شکل درست «$word»").setView(right)
                .setPositiveButton("ذخیره") { _, _ ->
                    val k = right.text.toString().trim()
                    if (k != wrong && DabirehCsv.read("$word,$k").words.isNotEmpty()) {
                        LearnSettings.setException(a, word, k)
                        LearnSettings.addError(a, word, wrong, k)
                        Toast.makeText(a, "ثبت شد و از این پس درست نوشته می‌شود", Toast.LENGTH_SHORT).show()
                        changed()
                    } else Toast.makeText(a, "شکل تازه‌ای با حرف‌های جدول ننوشتید", Toast.LENGTH_SHORT).show()
                }.setNegativeButton("لغو", null).showPersian()
        })
        val log = LearnSettings.errorLog(a)
        if (log.isNotEmpty()) {
            box.addView(button(a, "📤 فرستادن دفتر خطاها (${log.lines().size})") {
                a.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, "فارسی\tغلط\tدرست\n$log"), "دفتر خطاها"))
            })
            box.addView(button(a, "پاک‌کردن دفتر") { LearnSettings.clearErrors(a); Toast.makeText(a, "پاک شد", Toast.LENGTH_SHORT).show() })
        }
        dialog(a, "این غلط است", box)
    }

    // ------------------------------------------------------------------ آزمون واژه‌های دوگانه
    fun quiz(a: Activity, appTf: Typeface) {
        val items = DabirehWords.quiz.shuffled()
        var i = 0
        var score = 0
        val box = column(a)
        dialog(a, "آزمون واژه‌های دوگانه", box)
        fun show() {
            box.removeAllViews()
            if (i >= items.size) {
                box.addView(label(a, "نمرهٔ شما: $score از ${items.size}", 18f))
                box.addView(button(a, "دوباره") { i = 0; score = 0; show() })
                return
            }
            val q = items[i]
            val options = DabirehWords.homographs.getValue(q.word)
            box.addView(label(a, "${i + 1} از ${items.size}\n\n${q.sentence}\n\n«${q.word}» در این جمله چگونه نوشته می‌شود؟", 16f))
            val answer = label(a, "", 15f)
            var done = false
            options.indices.shuffled().forEach { n ->
                box.addView(button(a, options[n].keys) {
                    if (done) return@button
                    done = true
                    val ok = n == q.answer
                    if (ok) score++
                    val right = options[q.answer]
                    answer.text = (if (ok) "✓ درست" else "✗ نادرست") + " — ${right.latin}: ${right.meaning}"
                    box.addView(button(a, "بعدی") { i++; show() })
                }.apply { typeface = appTf; textSize = 22f })
            }
            box.addView(answer)
        }
        show()
    }
}
