package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.text.InputType
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import com.example.persianfontkeyboard.MaxHeightScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.example.persianfontkeyboard.showStyled
import androidx.appcompat.app.AppCompatActivity

/** پنجرهٔ ویرایش یک واژه (برای ادمین پیش از تأیید و سازنده تا وقتی در انتظار است). */
object WordEditDialog {

    fun show(
        act: AppCompatActivity,
        w: WordEntity,
        title: String,
        neutralLabel: String?,
        onSave: (edited: WordEntity, alsoApprove: Boolean) -> Unit
    ) {
        val d = act.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(4))
        }
        fun field(hint: String, value: String, lines: Int = 1): EditText = EditText(act).apply {
            this.hint = hint
            setText(value)
            if (lines > 1) {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                minLines = lines
            }
            box.addView(this)
        }
        val term = field("واژه (اجباری)", w.term)
        val farsi = field("ترجمهٔ فارسی (اجباری)", w.farsi)
        val english = field("ترجمهٔ انگلیسی", w.english)
        val phonetic = field("آوانگاری", w.phonetic)
        val script = field("دبیره (خط)", w.script)
        box.addView(TextView(act).apply { text = "زبان" })
        val langs = LanguageCatalog.all
        val langSpinner = Spinner(act).apply {
            adapter = ArrayAdapter(act, android.R.layout.simple_spinner_dropdown_item, langs.map { "${it.fa} (${it.en})" })
            setSelection(langs.indexOfFirst { it.id == w.language }.coerceAtLeast(0))
        }
        box.addView(langSpinner)
        box.addView(TextView(act).apply { text = "نوع واژه" })
        val posSpinner = Spinner(act).apply {
            adapter = ArrayAdapter(act, android.R.layout.simple_spinner_dropdown_item, listOf("— نامشخص —") + PartsOfSpeech.all)
            setSelection(PartsOfSpeech.all.indexOf(w.partOfSpeech) + 1)
        }
        box.addView(posSpinner)
        val etymology = field("ریشه‌شناسی", w.etymology)
        val notes = field("یادداشت", w.notes, 2)
        val examples = field("مثال‌ها (هر مثال در یک خط)", w.examples.joinToString("\n"), 2)
        val synonyms = field("مترادف‌ها (با ویرگول)", w.synonyms.joinToString("، "))
        val antonyms = field("متضادها (با ویرگول)", w.antonyms.joinToString("، "))
        val tags = field("برچسب‌ها (با ویرگول)", w.tags.joinToString("، "))
        val fields = listOf(term, farsi, english, phonetic, script, etymology, notes, examples, synonyms, antonyms, tags)

        // ─── محفظهٔ پنجره: بالا فرم (اسکرول‌شونده)، پایین کیبورد اپلیکیشن ───
        val outer = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        val scroll = MaxHeightScrollView(act).apply {
            maxHeightPx = (act.resources.displayMetrics.heightPixels * 0.42f).toInt()
            addView(box)
        }
        outer.addView(scroll, LinearLayout.LayoutParams(-1, -2))
        val kb = AppKeyboardAttach(act, outer, fields)

        // دو گزینهٔ کیبورد و گزینهٔ فونت، بالای فرم
        fun applyFont() { for (f in fields) DictFontPrefs.applyFace(f) }
        box.addView(kb.selector(), 0, LinearLayout.LayoutParams(-1, -2))
        box.addView(DictFontPrefs.checkBox(act) { applyFont() }, 1)
        applyFont()

        fun csv(e: EditText) = e.text.toString().split(',', '،', '\n').map { it.trim() }.filter { it.isNotEmpty() }

        val builder = AlertDialog.Builder(act)
            .setTitle(title)
            .setView(outer)
            .setPositiveButton("ذخیره", null)
            .setNegativeButton("انصراف", null)
        if (neutralLabel != null) builder.setNeutralButton(neutralLabel, null)
        val dlg = builder.create()
        dlg.setOnShowListener {
            fun commit(approve: Boolean) {
                val t = term.text.toString().trim()
                val f = farsi.text.toString().trim()
                if (t.isEmpty()) { term.error = "واژه را بنویسید"; return }
                if (f.isEmpty() && english.text.isNullOrBlank()) { farsi.error = "ترجمه را بنویسید"; return }
                val edited = w.copy(
                    term = t,
                    farsi = f,
                    english = english.text.toString().trim(),
                    phonetic = phonetic.text.toString().trim(),
                    script = script.text.toString().trim(),
                    language = langs[langSpinner.selectedItemPosition].id,
                    partOfSpeech = if (posSpinner.selectedItemPosition == 0) "" else PartsOfSpeech.all[posSpinner.selectedItemPosition - 1],
                    etymology = etymology.text.toString().trim(),
                    notes = notes.text.toString().trim(),
                    examples = examples.text.toString().split('\n').map { it.trim() }.filter { it.isNotEmpty() },
                    synonyms = csv(synonyms),
                    antonyms = csv(antonyms),
                    tags = csv(tags),
                    updatedAt = System.currentTimeMillis()
                ).reindexed()
                dlg.dismiss()
                onSave(edited, approve)
            }
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { commit(false) }
            if (neutralLabel != null) dlg.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener { commit(true) }
        }
        dlg.showStyled()
    }
}
