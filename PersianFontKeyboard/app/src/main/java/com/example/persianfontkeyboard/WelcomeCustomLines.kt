package com.example.persianfontkeyboard

import android.content.Context
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.persianfontkeyboard.dictionary.AppKeyboardAttach
import com.example.persianfontkeyboard.dictionary.Language
import com.example.persianfontkeyboard.dictionary.LanguageCatalog
import com.google.android.material.switchmaterial.SwitchMaterial
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.util.UUID

/**
 * یک «خط دلخواه» در پیام خوش‌آمدگویی: کاربر زبان (از فرهنگ واژگان) و خط (از «تبدیل متن به دبیره‌های باستانی» و فرهنگ واژگان)
 * را انتخاب می‌کند و متن خوش‌آمدگویی را خودش می‌نویسد. همیشه با فونت پیش‌فرض برنامه نمایش داده می‌شود.
 *
 * @property scriptKey کلید خط: «ANC:نام AncientScript»، «PERSO» (فارسی/عربی) یا «LATIN».
 * @property name نامی که جای {name} می‌نشیند؛ خالی = نام فارسی تنظیمات.
 */
data class WelcomeCustomLine(
    val id: String = UUID.randomUUID().toString(),
    val enabled: Boolean = true,
    val langId: String = "",
    val scriptKey: String = "",
    val name: String = "",
    val text: String = "",
    val fx: Boolean = true
)

/** گزینه‌ای از فهرست خط‌ها. [ancient] برای خط‌هایی که مبدل برنامه دارند پر است. */
class WelcomeScriptOption(
    val key: String,
    val title: String,
    val rtl: Boolean,
    val ancient: AncientScript?
)

object WelcomeScripts {

    const val KEY_PERSO = "PERSO"
    const val KEY_LATIN = "LATIN"

    /** همهٔ خط‌های «تبدیل متن به دبیره‌های باستانی» + فارسی/عربی + لاتین. */
    fun options(): List<WelcomeScriptOption> =
        AncientScript.values().map { WelcomeScriptOption("ANC:${it.name}", it.title, it.rtl, it) } +
            WelcomeScriptOption(KEY_PERSO, "فارسی / عربی", true, null) +
            WelcomeScriptOption(KEY_LATIN, "لاتین", false, null)

    fun byKey(key: String): WelcomeScriptOption? = options().firstOrNull { it.key == key }

    /** خطِ پیشنهادی برای یک زبان بر پایهٔ ستون «خط» در فرهنگ واژگان. */
    fun suggestFor(lang: Language?): String {
        if (lang == null) return KEY_LATIN
        val all = options()
        val candidates = listOf(lang.script) + lang.scripts
        for (raw in candidates) {
            val s = raw.trim()
            if (s.isEmpty()) continue
            all.firstOrNull { it.title == s }?.let { return it.key }
            if (s.contains("پارسی باستان")) return "ANC:" + AncientScript.OLD_PERSIAN.name
            if (s.contains("پهلوی")) return "ANC:" + AncientScript.BOOK_PAHLAVI.name
            all.firstOrNull { it.ancient != null && (it.title.contains(s) || s.contains(it.title)) }
                ?.let { return it.key }
            if (s.contains("عربی") || s.contains("فارسی")) return KEY_PERSO
            if (s.contains("لاتین")) return KEY_LATIN
        }
        return if (lang.rtl) KEY_PERSO else KEY_LATIN
    }

    /** تبدیل متن به خط انتخابی بدون دست‌زدن به {name} و {emoji}. */
    fun convertKeepingTokens(text: String, script: AncientScript): String {
        val re = Regex("\\{name\\}|\\{emoji\\}")
        val sb = StringBuilder()
        var last = 0
        for (m in re.findAll(text)) {
            if (m.range.first > last) sb.append(convertPiece(text.substring(last, m.range.first), script))
            sb.append(m.value)
            last = m.range.last + 1
        }
        if (last < text.length) sb.append(convertPiece(text.substring(last), script))
        return sb.toString()
    }

    private fun convertPiece(piece: String, script: AncientScript): String =
        try { ScriptConverter.convert(piece, script) } catch (_: Exception) { piece }

    /** برچسب کوتاه یک خط دلخواه، مثلاً «پارسی باستان · پارسی باستان (میخی هخامنشی)». */
    fun labelOf(line: WelcomeCustomLine): String {
        val lang = LanguageCatalog.byId(line.langId)
        val sc = byKey(line.scriptKey)
        val l = lang?.fa ?: AppLang.t("زبان دلخواه", "Custom language")
        return if (sc != null) "$l · ${sc.title}" else l
    }
}

/** ذخیره/خواندنِ خط‌های دلخواه (JSON در SharedPreferences پیام خوش‌آمدگویی). */
object WelcomeCustomStore {

    const val MAX_LINES = 8
    private val gson = Gson()

    fun fromJson(json: String?): List<WelcomeCustomLine> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val type = object : TypeToken<List<WelcomeCustomLine>>() {}.type
            (gson.fromJson<List<WelcomeCustomLine>>(json, type) ?: emptyList())
                .filter { it.text.isNotBlank() }
                .take(MAX_LINES)
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun toJson(lines: List<WelcomeCustomLine>): String = gson.toJson(lines.take(MAX_LINES))
}

/** پنجرهٔ افزودن/ویرایش یک خط دلخواه. */
object WelcomeCustomLineDialog {

    fun show(
        activity: AppCompatActivity,
        initial: WelcomeCustomLine?,
        onSave: (WelcomeCustomLine) -> Unit
    ) {
        val ui = WelcomeUi
        val textColor = ui.text(activity)
        val secondary = ui.secondary(activity)
        val primary = ui.primary(activity)
        val dabireTf = WelcomeFonts.dabireTypeface(activity)

        val languages = LanguageCatalog.all
        val scripts = WelcomeScripts.options()

        val col = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ui.dp(activity, 18), ui.dp(activity, 8), ui.dp(activity, 18), ui.dp(activity, 8))
        }

        fun label(value: String, bold: Boolean = false, color: Int = textColor, sizeSp: Float = 13f) =
            TextView(activity).apply {
                text = value
                textSize = sizeSp
                setTextColor(color)
                if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
                textDirection = AppLang.textDirection
                textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                setLineSpacing(0f, 1.2f)
            }

        fun add(v: View, topDp: Int = 8) =
            col.addView(v, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(activity, topDp) })

        add(label(AppLang.t("زبان را از فهرست زبان‌های فرهنگ واژگان و خط را از فهرست خط‌های «تبدیل متن به دبیره‌های باستانی» انتخاب کنید؛ ", "Choose the language from the dictionary's language list and the script from the script list of “Convert text to ancient scripts”; ") +
            AppLang.t("سپس متن خوش‌آمدگویی را خودتان بنویسید. متن با فونت پیش‌فرض برنامه نمایش داده می‌شود.", "then write the welcome text yourself. The text is shown with the app's default font."),
            color = secondary, sizeSp = 11.5f), 4)

        // ----- زبان -----
        add(label(AppLang.t("زبان", "Language"), bold = true, color = primary))
        val spLang = Spinner(activity)
        spLang.adapter = ArrayAdapter(
            activity, android.R.layout.simple_spinner_dropdown_item,
            languages.map { "${it.fa} — ${it.en}" }
        )
        add(spLang, 2)

        // ----- خط -----
        add(label(AppLang.t("خط", "Script"), bold = true, color = primary))
        val spScript = Spinner(activity)
        spScript.adapter = ArrayAdapter(
            activity, android.R.layout.simple_spinner_dropdown_item,
            scripts.map { it.title }
        )
        add(spScript, 2)
        val scriptHint = label("", color = secondary, sizeSp = 11.5f)
        add(scriptHint, 2)

        // ----- نام و متن -----
        add(label(AppLang.t("نام در این خط (جای {name}؛ خالی = نام فارسیِ تنظیمات)", "Name in this script (in place of {name}; empty = the Persian name from settings)")))
        val etName = EditText(activity).apply {
            setSingleLine(true)
            textSize = 16f
            typeface = dabireTf
            setTextColor(textColor)
            setText(initial?.name ?: "")
        }
        add(etName, 2)

        add(label(AppLang.t("متن خوش‌آمدگویی", "Welcome text")))
        val etText = EditText(activity).apply {
            textSize = 16f
            typeface = dabireTf
            setTextColor(textColor)
            setHintTextColor(ui.withAlpha(textColor, 90))
            hint = AppLang.t("متن را بنویسید…", "Write the text…")
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 2
            maxLines = 6
            setText(initial?.text ?: "")
        }
        add(etText, 2)

        fun insertAtCursor(token: String) {
            val a = etText.selectionStart.coerceAtLeast(0)
            val b = etText.selectionEnd.coerceAtLeast(0)
            val left = minOf(a, b)
            etText.text.replace(left, maxOf(a, b), token)
            etText.setSelection((left + token.length).coerceAtMost(etText.length()))
            etText.requestFocus()
        }
        val b1 = Button(activity).apply {
            text = AppLang.t("درج نام", "Insert name"); isAllCaps = false; textSize = 11.5f
            setOnClickListener { insertAtCursor(WelcomeSettings.TOKEN_NAME) }
        }
        val b2 = Button(activity).apply {
            text = AppLang.t("درج ایموجی", "Insert emoji"); isAllCaps = false; textSize = 11.5f
            setOnClickListener { insertAtCursor(WelcomeSettings.TOKEN_EMOJI) }
        }
        val tokRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(b1, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = ui.dp(activity, 4) })
            addView(b2, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = ui.dp(activity, 4) })
        }
        add(tokRow, 2)

        // تبدیل خودکار (فقط برای خط‌هایی که مبدل برنامه دارند)
        val btnConvert = Button(activity).apply {
            text = AppLang.t("تبدیل متن فارسی/لاتینِ نوشته‌شده به این خط", "Convert the written Persian/Latin text to this script")
            isAllCaps = false
            textSize = 12f
        }
        add(btnConvert, 4)
        val convertHint = label(
            AppLang.t("اگر متن را فارسی یا با آوانویسی لاتین نوشته‌اید، این دکمه آن را به خط انتخاب‌شده برمی‌گرداند ", "If you wrote the text in Persian or Latin transliteration, this button converts it to the chosen script ") +
                AppLang.t("(تبدیل تقریبی و نمایشی است؛ نتیجه را بخوانید و در صورت نیاز ویرایش کنید).", "(the conversion is approximate and for display; read the result and edit it if needed)."),
            color = secondary, sizeSp = 11.5f
        )
        add(convertHint, 2)

        // ----- کیبورد -----
        val btnAppKb = Button(activity).apply { isAllCaps = false; textSize = 12.5f }
        val btnPhoneKb = Button(activity).apply { isAllCaps = false; textSize = 12.5f }
        val kbRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(btnAppKb, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = ui.dp(activity, 4) })
            addView(btnPhoneKb, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = ui.dp(activity, 4) })
        }
        add(kbRow, 10)
        add(label(AppLang.t("برای نوشتن می‌توانید از کیبورد اختصاصی اپلیکیشن (با دبیره‌های باستانی) یا کیبورد گوشی استفاده کنید.", "To write you can use the app's dedicated keyboard (with ancient scripts) or the phone keyboard."),
            color = secondary, sizeSp = 11.5f), 2)

        // ----- افکت و فعال بودن -----
        val swFx = SwitchMaterial(activity).apply {
            text = AppLang.t("افکت تصادفی روی این جمله", "Random effect on this sentence")
            textSize = 13f
            setTextColor(textColor)
            isChecked = initial?.fx ?: true
            layoutDirection = AppLang.layoutDirection
            textDirection = AppLang.textDirection
        }
        add(swFx, 10)
        val swOn = SwitchMaterial(activity).apply {
            text = AppLang.t("نمایش این خط در پیام خوش‌آمدگویی", "Show this line in the welcome message")
            textSize = 13f
            setTextColor(textColor)
            isChecked = initial?.enabled ?: true
            layoutDirection = AppLang.layoutDirection
            textDirection = AppLang.textDirection
        }
        add(swOn, 2)

        val scroll = ScrollView(activity).apply { addView(col) }
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            minimumHeight = (activity.resources.displayMetrics.heightPixels * 0.78f).toInt()
        }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val attach = AppKeyboardAttach(activity, root, listOf(etText, etName))

        var appKeyboardOn = false
        fun refreshKbButtons() {
            btnAppKb.text = (if (appKeyboardOn) "✓ " else "") + AppLang.t("کیبورد اپلیکیشن", "App keyboard")
            btnPhoneKb.text = (if (!appKeyboardOn) "✓ " else "") + AppLang.t("کیبورد گوشی", "Phone keyboard")
        }
        refreshKbButtons()
        btnAppKb.setOnClickListener {
            if (!appKeyboardOn) {
                attach.toggleButton().performClick()
                appKeyboardOn = true
                refreshKbButtons()
            }
        }
        btnPhoneKb.setOnClickListener {
            if (appKeyboardOn) {
                attach.toggleButton().performClick()
                appKeyboardOn = false
                refreshKbButtons()
            } else {
                val f = if (etName.hasFocus()) etName else etText
                f.requestFocus()
                val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showSoftInput(f, 0)
            }
        }

        // ----- مقداردهی اولیه و هماهنگی انتخاب‌ها -----
        var scriptTouchedByUser = initial != null
        fun selectedLang(): Language? = languages.getOrNull(spLang.selectedItemPosition)
        fun selectedScript(): WelcomeScriptOption? = scripts.getOrNull(spScript.selectedItemPosition)

        fun applyScript() {
            val sc = selectedScript() ?: return
            val dir = if (sc.rtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
            etText.textDirection = dir
            etName.textDirection = dir
            btnConvert.visibility = if (sc.ancient != null) View.VISIBLE else View.GONE
            convertHint.visibility = btnConvert.visibility
            scriptHint.text = if (sc.rtl) AppLang.t("جهت نوشتن: از راست به چپ", "Writing direction: right to left") else AppLang.t("جهت نوشتن: از چپ به راست", "Writing direction: left to right")
            attach.preferScript(sc.title)
        }

        val initLangIdx = languages.indexOfFirst { it.id == initial?.langId }.let { if (it < 0) 0 else it }
        spLang.setSelection(initLangIdx)
        val initScriptKey = initial?.scriptKey?.takeIf { k -> scripts.any { it.key == k } }
            ?: WelcomeScripts.suggestFor(languages.getOrNull(initLangIdx))
        spScript.setSelection(scripts.indexOfFirst { it.key == initScriptKey }.coerceAtLeast(0))
        applyScript()

        spLang.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if (!scriptTouchedByUser) {
                    val key = WelcomeScripts.suggestFor(languages.getOrNull(pos))
                    val idx = scripts.indexOfFirst { it.key == key }
                    if (idx >= 0 && idx != spScript.selectedItemPosition) spScript.setSelection(idx)
                }
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        var firstScriptEvent = true
        spScript.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                // نخستین رویداد را خودِ Spinner هنگام ساخت می‌فرستد؛ انتخاب کاربر حساب نمی‌شود.
                if (firstScriptEvent) firstScriptEvent = false
                else if (WelcomeScripts.suggestFor(selectedLang()) != scripts.getOrNull(pos)?.key) scriptTouchedByUser = true
                applyScript()
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }

        btnConvert.setOnClickListener {
            val anc = selectedScript()?.ancient ?: return@setOnClickListener
            val src = etText.text.toString()
            if (src.isBlank()) {
                Toast.makeText(activity, AppLang.t("ابتدا متن را بنویسید.", "First write the text."), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            etText.setText(WelcomeScripts.convertKeepingTokens(src, anc))
            etText.setSelection(etText.length())
        }

        val dialog = AlertDialog.Builder(activity)
            .setTitle(if (initial == null) AppLang.t("افزودن خط دلخواه", "Add a custom line") else AppLang.t("ویرایش خط دلخواه", "Edit custom line"))
            .setView(root)
            .setPositiveButton(AppLang.t("ذخیره", "Save"), null)
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val text = etText.text.toString().trim().take(WelcomeSettings.MAX_TEXT_LENGTH)
                if (text.isBlank()) {
                    etText.error = AppLang.t("متن خوش‌آمدگویی را بنویسید", "Write the welcome text")
                    etText.requestFocus()
                    return@setOnClickListener
                }
                val line = WelcomeCustomLine(
                    id = initial?.id ?: UUID.randomUUID().toString(),
                    enabled = swOn.isChecked,
                    langId = selectedLang()?.id ?: "",
                    scriptKey = selectedScript()?.key ?: WelcomeScripts.KEY_LATIN,
                    name = etName.text.toString().trim().take(WelcomeSettings.MAX_NAME_LENGTH),
                    text = text,
                    fx = swFx.isChecked
                )
                onSave(line)
                dialog.dismiss()
            }
        }
        MainMenuApply.show(dialog, MenuTarget.WELCOME)
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    }
}
