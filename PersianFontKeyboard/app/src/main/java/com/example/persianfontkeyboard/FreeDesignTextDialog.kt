package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

/**
 * پنجرهٔ «نوشتن متن» طراحی آزاد.
 *  - متن با فونت پیش‌فرض (انتخاب‌شدهٔ) خود اپلیکیشن نشان داده می‌شود
 *  - کیبورد اختصاصی اپلیکیشن، مثل صفحهٔ اصلی، با نام خط در بالا؛
 *    اسکرول‌دار و با ارتفاع پویا (فقط به اندازهٔ نیاز، با سقف مشخص)
 *  - متن فارسی/لاتین به دبیرهٔ انتخابی تبدیل می‌شود؛ نویسه‌های خود دبیره همان‌طور می‌مانند
 */
object FreeDesignTextDialog {

    fun appTypeface(context: Context): Typeface {
        val files = listOfNotNull(
            FontManager.getSelectedFontFile(context),
            FontManager.getDefaultFontFile(context)
        ).distinct()
        for (file in files) {
            val tf = FontManager.createTypefaceOrNull(context, file)
            if (tf != null) return tf
        }
        return Typeface.DEFAULT
    }

    /** هر نویسه به‌همراه نشانه‌های ترکیبی‌اش یک «حرف» است؛ نویسه‌های قالب‌بندی (RLO/PDF) حذف می‌شوند. */
    fun splitClusters(text: String): List<String> {
        val out = ArrayList<String>()
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val len = Character.charCount(cp)
            val piece = text.substring(i, i + len)
            val type = Character.getType(cp)
            val isMark = type == Character.NON_SPACING_MARK.toInt() ||
                type == Character.ENCLOSING_MARK.toInt() ||
                type == Character.COMBINING_SPACING_MARK.toInt()
            val isFormat = type == Character.FORMAT.toInt()
            when {
                isFormat -> {}
                isMark && out.isNotEmpty() && out.last() != "\n" ->
                    out[out.lastIndex] = out.last() + piece
                cp == '\r'.code -> {
                    // CRLF is treated as a single line break; a standalone CR is normalized too.
                    if (i + len < text.length && text[i + len] == '\n') {
                        out.add("\n")
                        i += len
                    } else out.add("\n")
                }
                cp == '\n'.code -> out.add("\n")
                Character.isWhitespace(cp) -> {
                    if (out.isNotEmpty() && out.last() != " " && out.last() != "\n") out.add(" ")
                }
                else -> out.add(piece)
            }
            i += len
        }
        while (out.isNotEmpty() && (out.last() == " " || out.last() == "\n")) out.removeAt(out.lastIndex)
        return out
    }

    private fun isPlainText(text: String): Boolean {
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val us = Character.UnicodeScript.of(cp)
            val ok = us == Character.UnicodeScript.LATIN || us == Character.UnicodeScript.ARABIC ||
                us == Character.UnicodeScript.COMMON || us == Character.UnicodeScript.INHERITED
            if (!ok) return false
            i += Character.charCount(cp)
        }
        return true
    }

    /**
     * @param onResult فهرست حروف و اینکه باید با فونت اپلیکیشن کشیده شوند یا فونت پایهٔ دبیره
     */
    fun show(
        activity: AppCompatActivity,
        script: AncientScript,
        onResult: (letters: List<String>, useAppFont: Boolean) -> Unit
    ) {
        val density = activity.resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density + 0.5f).toInt()
        fun themed(attr: Int): Int = ThemeManager.themeColor(activity, attr)

        val typeface = appTypeface(activity)
        val input = EditText(activity).apply {
            hint = AppLang.t("واژه را بنویسید…", "Write the word…")
            minLines = 2
            maxLines = 4
            gravity = Gravity.TOP or Gravity.END
            textDirection = AppLang.textDirection
            this.typeface = typeface
            textSize = 22f
        }

        val autoConvert = CheckBox(activity).apply {
            text = AppLang.t("تبدیل خودکار فارسی/لاتین به ${script.title}", "Automatic Persian/Latin conversion to ${script.title}")
            isChecked = true
            textSize = 12f
            setTextColor(themed(R.attr.appText))
        }

        // ---------- کیبورد اپلیکیشن ----------
        val keyboard = CustomKeyboardView(activity).apply {
            setFontTypeface(typeface)
            setCharacterTextColor(themed(R.attr.appText))
        }
        val info = TextView(activity).apply {
            text = AppLang.t("کیبورد اختصاصی اپلیکیشن", "The app's dedicated keyboard")
            textSize = 12f
            setTextColor(themed(R.attr.appSecondaryText))
            setPadding(0, dp(6), 0, dp(6))
        }
        val maxKeyboardHeight = (activity.resources.displayMetrics.heightPixels * 0.34f).toInt().coerceAtLeast(dp(160))
        val keyboardScroll = MaxHeightScrollView(activity).apply {
            maxHeightPx = maxKeyboardHeight
            isFillViewport = false
            addView(keyboard, LinearLayout.LayoutParams(-1, -2))
        }
        val keyboardBox = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            addView(info)
            addView(keyboardScroll, LinearLayout.LayoutParams(-1, -2))
        }
        ScriptPickerBar.attach(info, keyboard)

        val toggle = Button(activity).apply {
            text = AppLang.t("کیبورد اپلیکیشن", "App keyboard")
            isAllCaps = false
            setOnClickListener {
                val show = keyboardBox.visibility != View.VISIBLE
                keyboardBox.visibility = if (show) View.VISIBLE else View.GONE
                text = if (show) AppLang.t("بستن کیبورد اپلیکیشن", "Close the app keyboard") else AppLang.t("کیبورد اپلیکیشن", "App keyboard")
                input.showSoftInputOnFocus = !show
                if (show) {
                    (activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                        .hideSoftInputFromWindow(input.windowToken, 0)
                    input.requestFocus()
                } else {
                    (activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                        .showSoftInput(input, 0)
                }
            }
        }

        val fontFile = FontManager.getSelectedFontFile(activity)
            ?: FontManager.getDefaultFontFile(activity)
        Thread {
            val scripts = try {
                val bytes = if (fontFile != null) {
                    FontManager.readFontBytes(activity, fontFile)
                } else ByteArray(0)
                UnicodeScripts.buildScripts(FontUnicodeReader.getSupportedCodePoints(bytes))
            } catch (_: Exception) {
                emptyList()
            }
            activity.runOnUiThread {
                if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                keyboard.setScripts(scripts)
                keyboard.listener = object : CustomKeyboardView.KeyboardListener {
                    override fun onCharacter(text: String) {
                        val start = input.selectionStart.coerceAtLeast(0)
                        val end = input.selectionEnd.coerceAtLeast(0)
                        val left = minOf(start, end)
                        input.text.replace(left, maxOf(start, end), text)
                        input.setSelection((left + text.length).coerceAtMost(input.length()))
                    }

                    override fun onBackspace() {
                        val start = input.selectionStart.coerceAtLeast(0)
                        val end = input.selectionEnd.coerceAtLeast(0)
                        if (start != end) {
                            input.text.delete(minOf(start, end), maxOf(start, end))
                        } else if (start > 0) {
                            // پهلوی کتابی با RLO/PDF درج می‌شود؛ هر سه نویسه با هم حذف شوند
                            val book = BookPahlavi.deleteStart(input.text, start)
                            val prev = if (book >= 0) book else Character.offsetByCodePoints(input.text, start, -1)
                            input.text.delete(prev, start)
                        }
                    }

                    override fun onEnter() {
                        input.text.insert(input.selectionStart.coerceAtLeast(0), "\n")
                    }

                    override fun onScriptChanged(scriptName: String, scriptIndex: Int, totalScripts: Int) {
                        val note = keyboard.currentScriptNote()
                        info.text = AppLang.t("خط: $scriptName  (${scriptIndex + 1}/$totalScripts)", "Script: ${ScriptNames.block(scriptName)}  (${scriptIndex + 1}/$totalScripts)") +
                            if (note.isNotEmpty()) "\n$note" else ""
                        // ارتفاع پویا: با عوض‌شدن خط، اندازهٔ ناحیه دوباره سنجیده می‌شود
                        keyboardScroll.requestLayout()
                    }
                }
            }
        }.start()

        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(8), dp(14), dp(4))
            addView(input, LinearLayout.LayoutParams(-1, -2))
            addView(autoConvert)
            addView(toggle)
            addView(keyboardBox, LinearLayout.LayoutParams(-1, -2))
        }
        MainMenuApply.bindKeyboard(keyboard, MenuTarget.FREE_DESIGN_TEXT)
        MainMenuApply.addApplyButton(content, MenuTarget.FREE_DESIGN_TEXT, 2)
        val scroll = MaxHeightScrollView(activity).apply {
            maxHeightPx = (activity.resources.displayMetrics.heightPixels * 0.78f).toInt()
            addView(content)
        }

        val dialog = AlertDialog.Builder(activity)
            .setTitle(AppLang.t("نوشتن متن", "Write text"))
            .setView(scroll)
            .setPositiveButton(AppLang.t("تأیید", "OK"), null)
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .create()
        MainMenuApply.bindBox(input, MenuTarget.FREE_DESIGN_TEXT, keepFont = true)
        MainMenuApply.show(dialog, MenuTarget.FREE_DESIGN_TEXT)
        dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val raw = input.text.toString().trim()
            if (raw.isEmpty()) {
                Toast.makeText(activity, AppLang.t("متنی نوشته نشده است", "No text was written"), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val convert = autoConvert.isChecked && isPlainText(raw)
            val finalText = if (convert) {
                try { ScriptConverter.convert(raw, script) } catch (_: Exception) { "" }
            } else raw
            val glyphs = splitClusters(finalText)
            if (glyphs.isEmpty()) {
                Toast.makeText(activity, AppLang.t("این متن تبدیل نشد", "This text couldn't be converted"), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            dialog.dismiss()
            // اگر مستقیم با خود دبیره (کیبورد اپلیکیشن) نوشته شده، فونت اپلیکیشن به کار می‌رود
            onResult(glyphs.take(40), !convert)
        }
    }
}
