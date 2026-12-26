package com.example.persianfontkeyboard.handwriting

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AncientGlyphs
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.TextColorManager
import com.example.persianfontkeyboard.ThemeManager
import com.example.persianfontkeyboard.dictionary.DictionaryRepository
import com.example.persianfontkeyboard.dictionary.runSafely
import com.example.persianfontkeyboard.showStyled
import com.example.persianfontkeyboard.stylus.InkPoint
import com.example.persianfontkeyboard.stylus.StylusRecognizer
import kotlinx.coroutines.launch

/** تمرین دست‌خط پهلوی کتابی: هر واژه سه بار نوشته می‌شود تا تشخیص، خط کاربر را بشناسد. */
object PahlaviPractice {

    private const val TIMES = 3

    /** زبان تشخیصِ هر واژه از روی خطش. */
    private fun langOf(term: String): String = when {
        WordForms.hasArabicScript(term) -> StylusRecognizer.FA
        WordForms.hasLatin(term) -> StylusRecognizer.EN
        else -> HandwritingPad.PAHLAVI_LANG
    }

    /** [only] = واژه‌های مشخص (از گزارش تمرین)؛ null = واژه‌های پهلوی کتابی فرهنگ‌ها. */
    fun show(act: AppCompatActivity, only: List<String>? = null) {
        act.lifecycleScope.launch {
            val rows: List<Pair<String, String>> = only?.map { it to "" }
                ?: runSafely { DictionaryRepository.get(act).glyphRows(HandwritingPad.PAHLAVI_SCRIPT) }
                    .getOrNull().orEmpty()
                    .filter { it.term.isNotBlank() && it.term.length <= 24 }
                    .distinctBy { it.term }
                    // کم‌تمرین‌ها اول
                    .shuffled()
                    .sortedBy { ScreenInkMemory.countOf(act, HandwritingPad.PAHLAVI_LANG, it.term) }
                    .map { it.term to it.farsi }
            if (act.isFinishing || act.isDestroyed) return@launch
            if (rows.isEmpty()) {
                Toast.makeText(
                    act,
                    AppLang.t("واژهٔ پهلوی کتابی در فرهنگ‌های شما نیست.", "There are no Book Pahlavi words in your dictionaries."),
                    Toast.LENGTH_LONG
                ).show()
                return@launch
            }
            val d = act.resources.displayMetrics.density
            fun dp(v: Int) = (v * d).toInt()
            var index = 0
            var done = 0

            val word = TextView(act).apply {
                textSize = 34f
                gravity = Gravity.CENTER
                typeface = AncientGlyphs.baseTypeface(act) ?: Typeface.DEFAULT
                setTextColor(TextColorManager.getColor(act))
            }
            val info = TextView(act).apply {
                textSize = 12.5f
                gravity = Gravity.CENTER
                setTextColor(ThemeManager.themeColor(act, R.attr.appSecondaryText))
            }
            val pad = Pad(act)
            fun render() {
                val (term, meaning) = rows[index]
                word.text = term
                info.text = listOf(meaning, AppLang.t("نوبت ${done + 1} از $TIMES", "Time ${done + 1} of $TIMES"))
                    .filter { it.isNotBlank() }.joinToString("  •  ")
                pad.clear()
            }
            fun next() {
                index = (index + 1) % rows.size
                done = 0
                render()
            }
            fun save() {
                val strokes = pad.strokes.toList()
                if (strokes.isEmpty()) return
                val term = rows[index].first
                ScreenInkMemory.add(act, langOf(term), ScreenInkMemory.featureOf(strokes), term)
                done++
                if (done < TIMES) { render(); return }
                HandwritingQuick.saveWrittenAsync(act, term, strokes, 3.2f * d, TextColorManager.getColor(act), HandwritingQuick.SRC_PAD)
                next()
            }
            fun button(t: String, onClick: () -> Unit) = Button(act).apply {
                text = t
                isAllCaps = false
                textSize = 13f
                setOnClickListener { onClick() }
            }
            val buttons = LinearLayout(act).apply {
                gravity = Gravity.CENTER
                addView(button(AppLang.t("ثبت", "Save")) { save() }, LinearLayout.LayoutParams(0, -2, 1f))
                addView(button(AppLang.t("پاک", "Clear")) { pad.clear() }, LinearLayout.LayoutParams(0, -2, 1f))
                addView(button(AppLang.t("واژهٔ بعد", "Next word")) { next() }, LinearLayout.LayoutParams(0, -2, 1f))
            }
            val col = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(8), dp(16), 0)
                addView(word, LinearLayout.LayoutParams(-1, -2))
                addView(info, LinearLayout.LayoutParams(-1, -2))
                addView(pad, LinearLayout.LayoutParams(-1, dp(200)).apply { topMargin = dp(8) })
                addView(buttons, LinearLayout.LayoutParams(-1, -2))
            }
            render()
            AlertDialog.Builder(act)
                .setTitle(AppLang.t("تمرین دست‌خط", "Handwriting practice"))
                .setView(col)
                .setNegativeButton(AppLang.t("بستن", "Close"), null)
                .showStyled()
        }
    }

    private class Pad(context: Context) : View(context) {
        val strokes = ArrayList<List<InkPoint>>()
        private var current: ArrayList<InkPoint>? = null
        private val d = resources.displayMetrics.density
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = 4f * d
            color = ScreenInk.penColor(context)
        }

        init {
            background = GradientDrawable().apply {
                cornerRadius = 12f * d
                setStroke(d.toInt().coerceAtLeast(1), ThemeManager.themeColor(context, R.attr.appAccent))
            }
        }

        fun clear() {
            strokes.clear()
            current = null
            invalidate()
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            val p = InkPoint(e.x, e.y, e.pressure.coerceIn(0f, 1f), e.eventTime)
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    current = arrayListOf(p)
                }
                MotionEvent.ACTION_MOVE -> current?.add(p)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    current?.let { it.add(p); strokes.add(it) }
                    current = null
                }
            }
            invalidate()
            return true
        }

        override fun onDraw(c: Canvas) {
            for (s in strokes + listOfNotNull(current)) {
                if (s.isEmpty()) continue
                val path = Path()
                path.moveTo(s[0].x, s[0].y)
                path.lineTo(s[0].x + 0.1f, s[0].y)
                for (pt in s) path.lineTo(pt.x, pt.y)
                c.drawPath(path, paint)
            }
        }
    }
}
