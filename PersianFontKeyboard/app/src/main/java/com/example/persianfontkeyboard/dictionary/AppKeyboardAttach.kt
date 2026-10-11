package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.graphics.Typeface
import android.text.InputType
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.example.persianfontkeyboard.AncientGlyphs
import com.example.persianfontkeyboard.BookPahlavi
import com.example.persianfontkeyboard.CustomKeyboardView
import com.example.persianfontkeyboard.FontManager
import com.example.persianfontkeyboard.FontUnicodeReader
import com.example.persianfontkeyboard.MaxHeightScrollView
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.TextColorManager
import com.example.persianfontkeyboard.ThemeManager
import com.example.persianfontkeyboard.UnicodeScripts

/**
 * کیبورد داخلی اپ برای چند کادر متنی یک صفحه: کیبورد روی آخرین کادرِ فوکوس‌شده تایپ می‌کند،
 * خط و توضیح آن بالای کیبورد نشان داده می‌شود و با دکمه می‌شود بین کیبورد اپ و کیبورد گوشی جابه‌جا شد.
 * پنل کیبورد در انتهای [host] اضافه می‌شود (پایین صفحه، ثابت).
 */
class AppKeyboardAttach(
    private val act: AppCompatActivity,
    host: LinearLayout,
    private val inputs: List<EditText>
) {
    private var target: EditText = inputs.first()
    private var visible = false
    private val keyboard = CustomKeyboardView(act)
    private val info = TextView(act)
    private val panel = LinearLayout(act)
    private val toggle = Button(act)

    private fun dp(v: Int) = (v * act.resources.displayMetrics.density).toInt()

    init {
        val tf = AncientGlyphs.baseTypeface(act) ?: Typeface.DEFAULT
        keyboard.setFontTypeface(tf)
        keyboard.setCharacterTextColor(TextColorManager.getColor(act))

        info.apply {
            text = "کیبورد اختصاصی اپلیکیشن"
            textSize = 12f
            setTextColor(ThemeManager.themeColor(act, R.attr.appSecondaryText))
            setPadding(dp(12), dp(6), dp(12), dp(6))
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG_RTL
        }
        val scroll = MaxHeightScrollView(act).apply {
            maxHeightPx = (act.resources.displayMetrics.heightPixels * 0.34f).toInt().coerceAtLeast(dp(160))
            isFillViewport = false
            addView(keyboard, LinearLayout.LayoutParams(-1, -2))
        }
        panel.apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setBackgroundColor(ThemeManager.themeColor(act, R.attr.appSurface))
            addView(info)
            addView(scroll, LinearLayout.LayoutParams(-1, -2))
        }
        host.addView(panel, LinearLayout.LayoutParams(-1, -2))

        toggle.apply {
            text = "استفاده از کیبورد اپلیکیشن"
            isAllCaps = false
            textSize = 12.5f
            setOnClickListener { setVisible(!visible) }
        }
        for (e in inputs) {
            e.setOnFocusChangeListener { _, has -> if (has) target = e }
        }

        val fontFile = FontManager.getSelectedFontFile(act) ?: FontManager.getDefaultFontFile(act)
        Thread {
            val scripts = try {
                val bytes = if (fontFile != null) act.assets.open("fonts/$fontFile").use { it.readBytes() } else ByteArray(0)
                UnicodeScripts.buildScripts(FontUnicodeReader.getSupportedCodePoints(bytes))
            } catch (_: Exception) {
                emptyList()
            }
            act.runOnUiThread {
                if (act.isFinishing || act.isDestroyed) return@runOnUiThread
                keyboard.setScripts(scripts)
                keyboard.listener = object : CustomKeyboardView.KeyboardListener {
                    override fun onCharacter(text: String) = insert(text)
                    override fun onBackspace() = backspace()
                    override fun onEnter() {
                        if (target.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0) insert("\n")
                    }
                    override fun onScriptChanged(scriptName: String, scriptIndex: Int, totalScripts: Int) {
                        val note = keyboard.currentScriptNote()
                        info.text = "خط: $scriptName  (${scriptIndex + 1}/$totalScripts)" +
                            if (note.isNotEmpty()) "\n$note" else ""
                    }
                }
            }
        }.start()
    }

    /** دکمهٔ جابه‌جایی کیبورد؛ خودتان در فرم جایش بدهید. */
    fun toggleButton(): Button = toggle

    private fun setVisible(show: Boolean) {
        visible = show
        panel.visibility = if (show) View.VISIBLE else View.GONE
        toggle.text = if (show) "بستن کیبورد اپلیکیشن" else "استفاده از کیبورد اپلیکیشن"
        val imm = act.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        for (e in inputs) e.showSoftInputOnFocus = !show
        if (show) {
            imm.hideSoftInputFromWindow(target.windowToken, 0)
            target.requestFocus()
        } else {
            target.requestFocus()
            imm.showSoftInput(target, 0)
        }
    }

    private fun insert(text: String) {
        val e = target
        val start = e.selectionStart.coerceAtLeast(0)
        val end = e.selectionEnd.coerceAtLeast(0)
        val left = minOf(start, end)
        e.text.replace(left, maxOf(start, end), text)
        e.setSelection((left + text.length).coerceAtMost(e.length()))
    }

    private fun backspace() {
        val e = target
        val start = e.selectionStart.coerceAtLeast(0)
        val end = e.selectionEnd.coerceAtLeast(0)
        if (start != end) {
            e.text.delete(minOf(start, end), maxOf(start, end))
        } else if (start > 0) {
            // پهلوی کتابی با RLO/PDF درج می‌شود؛ هر سه نویسه با هم حذف شوند
            val book = BookPahlavi.deleteStart(e.text, start)
            val prev = if (book >= 0) book else Character.offsetByCodePoints(e.text, start, -1)
            e.text.delete(prev, start)
        }
    }
}
