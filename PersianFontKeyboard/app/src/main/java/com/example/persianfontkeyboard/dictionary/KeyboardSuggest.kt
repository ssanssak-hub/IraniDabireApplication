package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AncientGlyphs
import com.example.persianfontkeyboard.CustomKeyboardView
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.ThemeManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * نوار «پیشنهاد واژه» بالای کیبورد اپ: هنگام تایپ، واژه‌های فرهنگ‌ها که با نوشتهٔ فعلی شروع می‌شوند
 * (همراه با معنی) نشان داده می‌شوند؛ لمس یک پیشنهاد، واژه را کامل می‌کند. اگر واژه کامل تایپ شده باشد،
 * معنی‌اش نشان داده می‌شود و با لمس، جزئیات باز می‌شود. از «پیشنهاد واژه» در صفحهٔ فرهنگ واژگان خاموش می‌شود.
 */
class KeyboardSuggest private constructor(
    private val act: AppCompatActivity,
    private val target: () -> EditText?
) {
    private class Sug(val word: WordEntity, val insert: String, val exact: Boolean)

    private val strip = HorizontalScrollView(act)
    private val row = LinearLayout(act)
    private var job: Job? = null
    private val tf: Typeface = AncientGlyphs.baseTypeface(act) ?: Typeface.DEFAULT
    private val repo by lazy { DictionaryRepository.get(act) }

    init {
        strip.apply {
            visibility = View.GONE
            isHorizontalScrollBarEnabled = false
            setBackgroundColor(ThemeManager.themeColor(act, R.attr.appSurface))
        }
        row.orientation = LinearLayout.HORIZONTAL
        row.setPadding(dp(6), dp(4), dp(6), dp(4))
        strip.addView(row, LinearLayout.LayoutParams(-2, -2))
    }

    private fun dp(v: Int) = (v * act.resources.displayMetrics.density).toInt()

    /** پس از هر کلید کیبورد صدا زده می‌شود. */
    fun refresh() {
        job?.cancel()
        if (!enabled(act)) { hide(); return }
        val et = target() ?: run { hide(); return }
        val frag = fragmentBeforeCursor(et) ?: run { hide(); return }
        job = act.lifecycleScope.launch {
            delay(120)
            val words = runSafely { repo.suggestWords(frag.second) }.getOrNull().orEmpty()
            show(
                words.map {
                    val exact = it.term == frag.second || it.iranianWriting == frag.second
                    val ins = if (it.term.startsWith(frag.second)) it.term else it.iranianWriting
                    Sug(it, ins, exact)
                }
            )
        }
    }

    /** پیشنهادهای تایپ کشیدنی: واژهٔ اول درج شده؛ لمس هر پیشنهاد دیگر آن را جایگزین می‌کند. */
    fun showGlide(words: List<String>, keyboard: CustomKeyboardView) {
        job?.cancel()
        row.removeAllViews()
        if (words.size < 2) { strip.visibility = View.GONE; return }
        for (w in words) {
            val chip = TextView(act).apply {
                text = w
                typeface = tf
                textSize = 18f
                setPadding(dp(12), dp(6), dp(12), dp(6))
                setTextColor(ThemeManager.themeColor(act, R.attr.keyboardText))
                background = GradientDrawable().apply {
                    cornerRadius = dp(10).toFloat()
                    setColor(ThemeManager.themeColor(act, R.attr.keyboardKey))
                    setStroke(dp(1), ThemeManager.themeColor(act, R.attr.keyboardStroke))
                }
                setOnClickListener {
                    keyboard.replaceLastGlide(w)
                    hide()
                }
            }
            row.addView(chip, LinearLayout.LayoutParams(-2, -2).apply { setMargins(dp(3), 0, dp(3), 0) })
        }
        strip.visibility = View.VISIBLE
    }

    private fun hide() {
        row.removeAllViews()
        strip.visibility = View.GONE
    }

    private fun show(list: List<Sug>) {
        row.removeAllViews()
        if (list.isEmpty()) { strip.visibility = View.GONE; return }
        for (s in list) row.addView(chip(s), LinearLayout.LayoutParams(-2, -2).apply { setMargins(dp(3), 0, dp(3), 0) })
        strip.visibility = View.VISIBLE
    }

    private fun chip(s: Sug): View {
        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(4), dp(10), dp(4))
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(ThemeManager.themeColor(act, R.attr.keyboardKey))
                setStroke(dp(1), ThemeManager.themeColor(act, R.attr.keyboardStroke))
            }
        }
        box.addView(TextView(act).apply {
            text = s.insert
            typeface = tf
            textSize = 18f
            setTextColor(ThemeManager.themeColor(act, R.attr.keyboardText))
        })
        val meaning = s.word.farsi.ifBlank { s.word.phonetic }.let { if (it.length > 22) it.take(22) + "…" else it }
        if (meaning.isNotBlank()) {
            box.addView(TextView(act).apply {
                text = (if (s.exact) "✓ " else "") + meaning
                textSize = 10.5f
                setTextColor(ThemeManager.themeColor(act, R.attr.keyboardText))
                alpha = 0.8f
            })
        }
        box.setOnClickListener { pick(s) }
        return box
    }

    private fun pick(s: Sug) {
        if (s.exact) {
            act.startActivity(Intent(act, WordDetailActivity::class.java).putExtra(WordDetailActivity.EXTRA_WORD_ID, s.word.id))
            return
        }
        val et = target() ?: return
        val cursor = et.selectionStart.coerceAtLeast(0)
        val start = fragmentStart(et) ?: cursor
        et.text.replace(start, cursor, s.insert)
        et.setSelection((start + s.insert.length).coerceAtMost(et.length()))
        refresh()
    }

    companion object {
        private const val PREFS = "dictionary_prefs"
        private const val KEY = "kb_suggest"
        private const val CONTROLS = "\u202A\u202B\u202C\u202D\u202E\u200E\u200F"
        private const val SEPARATORS = ":.,،؛;؟?!()\"«»-"

        fun enabled(ctx: Context): Boolean = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, true)

        fun setEnabled(ctx: Context, on: Boolean) {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply()
        }

        private fun isSep(cp: Int) =
            Character.isWhitespace(cp) || cp == 0x103D0 || (cp < 0x10000 && SEPARATORS.indexOf(cp.toChar()) >= 0)

        private fun fragmentStart(et: EditText): Int? {
            val end = et.selectionStart
            if (end <= 0 || end != et.selectionEnd) return null
            val text = et.text
            var i = end
            while (i > 0) {
                val cp = Character.codePointBefore(text, i)
                if (isSep(cp)) break
                i -= Character.charCount(cp)
            }
            return i
        }

        /** (آغاز نوشتهٔ فعلی، نوشتهٔ فعلی بدون نویسه‌های کنترل جهت) یا null. */
        fun fragmentBeforeCursor(et: EditText): Pair<Int, String>? {
            val start = fragmentStart(et) ?: return null
            val raw = et.text.subSequence(start, et.selectionStart).toString()
            val clean = raw.filter { CONTROLS.indexOf(it) < 0 }
            return if (clean.isEmpty()) null else start to clean
        }

        /**
         * نوار را بالای کیبورد (در نزدیک‌ترین LinearLayout عمودیِ والد) می‌گذارد و به کلیدهای کیبورد وصل می‌کند.
         * اگر چنین جایی پیدا نشود، چیزی تغییر نمی‌کند.
         */
        fun attach(act: AppCompatActivity, keyboard: CustomKeyboardView, target: () -> EditText?): KeyboardSuggest? {
            var child: View = keyboard
            var parent = keyboard.parent
            while (parent != null && !(parent is LinearLayout && parent.orientation == LinearLayout.VERTICAL)) {
                child = parent as? View ?: return null
                parent = child.parent
            }
            val box = parent as? LinearLayout ?: return null
            val s = KeyboardSuggest(act, target)
            box.addView(s.strip, box.indexOfChild(child), LinearLayout.LayoutParams(-1, -2))
            keyboard.onTyped = { s.refresh() }
            keyboard.onGlideAlternatives = { list -> s.showGlide(list, keyboard) }
            return s
        }
    }
}
