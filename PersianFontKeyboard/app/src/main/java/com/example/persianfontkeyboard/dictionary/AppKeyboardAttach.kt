package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Build
import android.text.InputType
import android.text.Layout
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.persianfontkeyboard.AncientGlyphs
import com.example.persianfontkeyboard.BookPahlavi
import com.example.persianfontkeyboard.ClipboardHistory
import com.example.persianfontkeyboard.CustomKeyboardView
import com.example.persianfontkeyboard.EditActions
import com.example.persianfontkeyboard.EditHistory
import com.example.persianfontkeyboard.EmojiPicker
import com.example.persianfontkeyboard.FontManager
import com.example.persianfontkeyboard.FontUnicodeReader
import com.example.persianfontkeyboard.MaxHeightScrollView
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.ShortcutBar
import com.example.persianfontkeyboard.ShortcutsManager
import com.example.persianfontkeyboard.TextAlignChooser
import com.example.persianfontkeyboard.TextColorManager
import com.example.persianfontkeyboard.TextSettings
import com.example.persianfontkeyboard.ThemeManager
import com.example.persianfontkeyboard.UnicodeScripts
import com.example.persianfontkeyboard.stylus.StylusHandwriting
import com.example.persianfontkeyboard.showStyled
import com.example.persianfontkeyboard.AppLang

/**
 * کیبورد داخلی اپ برای چند کادر متنی یک صفحه: کیبورد روی آخرین کادرِ فوکوس‌شده تایپ می‌کند،
 * خط و توضیح آن بالای کیبورد نشان داده می‌شود و با دکمه می‌شود بین کیبورد اپ و کیبورد گوشی جابه‌جا شد.
 * پنل کیبورد در انتهای [host] اضافه می‌شود (پایین صفحه، ثابت).
 */
class AppKeyboardAttach(
    private val act: AppCompatActivity,
    host: LinearLayout,
    private val inputs: List<EditText>,
    /**
     * false = کیبورد «بدون کمک»: نه نوار پیشنهاد واژه و نه تایپ کشیدنی (هر دو خودِ واژه را از دیکشنری می‌دهند).
     * بازی واژگان در حالت املا این را false می‌دهد؛ صفحه‌های دیگر پیش‌فرض را نگه می‌دارند.
     */
    suggestions: Boolean = true
) : com.example.persianfontkeyboard.physical.AppKeyboardHider {
    private var hiddenByPhysicalKeyboard = false
    private var target: EditText = inputs.first()
    private var visible = false
    private val keyboard = CustomKeyboardView(act)
    private val info = TextView(act)
    private val panel = LinearLayout(act)
    private val toggle = Button(act)

    // پنل ایموجیِ جاسازی‌شده: وقتی باز است جای خودِ کیبورد را می‌گیرد
    private var kbScroll: MaxHeightScrollView
    private val emojiFrame = FrameLayout(act)
    private var emojiEmbedded: EmojiPicker.Embedded? = null

    /** صفحه‌هایی که پیام می‌فرستند (تالار، نظرها) اینجا «ارسال» را می‌دهند؛ با لمس یک استیکر فوراً صدا زده می‌شود. */
    var stickerSender: (() -> Unit)? = null

    /** اگر داده شود، پنل ایموجی صفحهٔ «گیف» هم دارد. */
    var gifSender: ((java.io.File) -> Unit)? = null

    // انتخابگر دوگزینه‌ای «کیبورد اپلیکیشن / کیبورد گوشی»
    private val selectorRow = LinearLayout(act)
    private val appBtn = Button(act)
    private val phoneBtn = Button(act)
    /** دکمهٔ «✍»: نوشتن با دست‌خط (قلم نوری یا انگشت) و تبدیل به متن در کادر فعلی. */
    private val handwritingBtn = Button(act)

    // خطی که باید هنگام باز شدن کیبورد اپ اول نشان داده شود (مثلاً خط انتخاب‌شدهٔ واژه)
    private var preferredScript: String? = null
    private var scriptNames: List<String> = emptyList()

    // نوار میانبرهای ویرایش (فقط وقتی در «تنظیمات میانبرها» فعال و محل «کنار کیبورد» روشن باشد)
    private val shortcutBar = ShortcutBar(act)
    private val histories: Map<EditText, EditHistory> = inputs.associateWith { EditHistory(it) }

    // تراز فعلی هر کادر برای میانبر «تراز متن» (۰ راست، ۱ وسط، ۲ چپ، ۳ دوطرفه)
    private val aligns = HashMap<EditText, Int>()

    private fun dp(v: Int) = (v * act.resources.displayMetrics.density).toInt()

    init {
        val tf = AncientGlyphs.baseTypeface(act) ?: Typeface.DEFAULT
        keyboard.setFontTypeface(tf)
        keyboard.setCharacterTextColor(TextColorManager.getColor(act))

        info.apply {
            text = AppLang.t("کیبورد اختصاصی اپلیکیشن", "The app's dedicated keyboard")
            textSize = 12f
            setTextColor(ThemeManager.themeColor(act, R.attr.appSecondaryText))
            setPadding(dp(12), dp(6), dp(12), dp(6))
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG_RTL
        }
        kbScroll = MaxHeightScrollView(act).apply {
            maxHeightPx = (act.resources.displayMetrics.heightPixels * 0.34f).toInt().coerceAtLeast(dp(160))
            isFillViewport = false
            addView(keyboard, LinearLayout.LayoutParams(-1, -2))
        }
        panel.apply {
            tag = com.example.persianfontkeyboard.handwriting.ScreenInk.KEYBOARD_TAG
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setBackgroundColor(ThemeManager.themeColor(act, R.attr.appSurface))
            addView(info)
            com.example.persianfontkeyboard.ScriptPickerBar.attach(info, keyboard)
            addView(shortcutBar, LinearLayout.LayoutParams(-1, -2))
            addView(kbScroll, LinearLayout.LayoutParams(-1, -2))
            emojiFrame.visibility = View.GONE
            addView(emojiFrame, LinearLayout.LayoutParams(-1, -2))
        }
        host.addView(panel, LinearLayout.LayoutParams(-1, -2))
        // نوار پیشنهاد واژه (با معنی) بالای کیبورد
        if (suggestions) KeyboardSuggest.attach(act, keyboard) { target } else keyboard.glideTypingAllowed = false

        toggle.apply {
            text = AppLang.t("استفاده از کیبورد اپلیکیشن", "Use the app keyboard")
            isAllCaps = false
            textSize = 12.5f
            setOnClickListener { setVisible(!visible) }
        }
        buildSelector()
        for (e in inputs) {
            e.setOnFocusChangeListener { _, has -> if (has) target = e }
        }

        val fontFile = FontManager.getSelectedFontFile(act) ?: FontManager.getDefaultFontFile(act)
        Thread {
            val scripts = try {
                val bytes = if (fontFile != null) FontManager.readFontBytes(act, fontFile) else ByteArray(0)
                UnicodeScripts.buildScripts(FontUnicodeReader.getSupportedCodePoints(bytes))
            } catch (_: Exception) {
                emptyList()
            }
            act.runOnUiThread {
                if (act.isFinishing || act.isDestroyed) return@runOnUiThread
                scriptNames = scripts.map { it.name }
                keyboard.setScripts(scripts)
                keyboard.listener = object : CustomKeyboardView.KeyboardListener {
                    override fun onCharacter(text: String) = insert(text)
                    override fun onBackspace() = backspace()
                    override fun onEnter() {
                        if (target.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0) insert("\n")
                    }
                    override fun onScriptChanged(scriptName: String, scriptIndex: Int, totalScripts: Int) {
                        val note = keyboard.currentScriptNote()
                        info.text = AppLang.t("خط: $scriptName  (${scriptIndex + 1}/$totalScripts)", "Script: ${com.example.persianfontkeyboard.ScriptNames.block(scriptName)}  (${scriptIndex + 1}/$totalScripts)") +
                            if (note.isNotEmpty()) "\n$note" else ""
                    }
                }
                // اگر کیبورد پیش از آماده‌شدن فونت باز شده بود، حالا خط مربوطه را نشان بده
                if (visible) applyPreferredScript()
                refreshInfo()
            }
        }.start()
        // با کیبورد فیزیکی (بلوتوثی، بی‌سیم، USB OTG) این کیبورد خودکار کنار می‌رود
        com.example.persianfontkeyboard.physical.PhysicalInputHook.registerHider(this)
    }

    /** کیبورد فیزیکی وصل است یا تایپ می‌کند: کیبورد روی صفحه بسته شود، بدون اینکه کیبورد گوشی باز شود. */
    override fun hideForPhysicalKeyboard() {
        act.runOnUiThread {
            if (!visible) return@runOnUiThread
            closeEmoji()
            visible = false
            hiddenByPhysicalKeyboard = true
            panel.visibility = View.GONE
            toggle.text = AppLang.t("استفاده از کیبورد اپلیکیشن", "Use the app keyboard")
            updateSelector()
            for (e in inputs) e.showSoftInputOnFocus = false
            val imm = act.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.hideSoftInputFromWindow(target.windowToken, 0)
        }
    }

    override fun restoreAfterPhysicalKeyboard() {
        act.runOnUiThread {
            if (!hiddenByPhysicalKeyboard) return@runOnUiThread
            hiddenByPhysicalKeyboard = false
            if (!visible) setVisible(true)
        }
    }

    /**
     * خط مربوط به واژه (نام دبیره، مثلاً «اوستایی» یا «فارسی / عربی») را تعیین می‌کند؛
     * هر بار کیبورد اپ باز شود، اول همین خط نشان داده می‌شود. اگر کیبورد هم‌اکنون باز است فوراً عوض می‌شود.
     */
    fun preferScript(title: String?) {
        preferredScript = title?.takeIf { it.isNotBlank() }
        if (visible) applyPreferredScript()
    }

    /** نام گروه کیبورد برای عنوان یک دبیره؛ null اگر در فونت چنین گروهی نبود. */
    private fun keyboardNameFor(title: String): String? {
        val names = scriptNames
        if (names.isEmpty()) return null
        val wanted = when (title) {
            "فارسی / عربی" -> listOf("عربی / فارسی")
            "لاتین" -> listOf("لاتین / Latin", "لاتین گسترش‌یافته A-E", "IPA+لاتین‌مکمل۱", "دبیره ایرانی پایه")
            else -> listOf(title)
        }
        for (w in wanted) names.firstOrNull { it == w }?.let { return it }
        for (w in wanted) names.firstOrNull { it.startsWith(w) }?.let { return it }
        return null
    }

    private fun applyPreferredScript() {
        val t = preferredScript ?: return
        val name = keyboardNameFor(t) ?: return
        keyboard.selectScriptByName(name)
    }

    /** آیا برای این دبیره (عنوان، مثلاً «اوستایی») گروه کیبوردی در کیبورد اپ هست؟ (پس از بارگیری فونت) */
    fun hasKeyboardFor(title: String?): Boolean = !title.isNullOrBlank() && keyboardNameFor(title) != null

    /** هر دو کیبورد (اپ و گوشی) بسته می‌شوند؛ برای صفحه‌هایی که کادر متن را موقتی نشان می‌دهند. */
    fun closeAll() {
        act.runOnUiThread {
            closeEmoji()
            if (visible) {
                visible = false
                panel.visibility = View.GONE
                toggle.text = AppLang.t("استفاده از کیبورد اپلیکیشن", "Use the app keyboard")
                updateSelector()
            }
            for (e in inputs) e.showSoftInputOnFocus = true
            val imm = act.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.hideSoftInputFromWindow(target.windowToken, 0)
        }
    }

    /** دکمهٔ جابه‌جایی کیبورد؛ خودتان در فرم جایش بدهید. */
    fun toggleButton(): Button = toggle

    /**
     * ردیف دو دکمه‌ای «استفاده از کیبورد اپلیکیشن» و «استفاده از کیبورد گوشی»؛ خودتان در فرم جایش بدهید.
     * دکمهٔ فعال پررنگ است. با زدن هر دکمه همان کیبورد باز می‌شود.
     */
    fun selector(): View = selectorRow

    /** آیا کیبورد اپلیکیشن هم‌اکنون باز است؟ (برای صفحه‌هایی که خودشان کیبورد گوشی را باز می‌کنند) */
    fun isAppKeyboardVisible(): Boolean = visible

    /** کیبورد اپلیکیشن را باز می‌کند (کیبورد گوشی بسته می‌شود)؛ اگر پنل ایموجی باز بود به کیبورد برمی‌گردد. */
    fun useAppKeyboard() {
        if (!visible) setVisible(true) else closeEmoji()
    }

    /** آیا پنل ایموجی (جاسازی‌شده در بخش کیبورد) هم‌اکنون باز است؟ */
    fun isEmojiOpen(): Boolean = emojiEmbedded != null

    /** دکمهٔ 😊: پنل ایموجی را به‌جای کیبورد نشان می‌دهد یا به کیبورد برمی‌گرداند. */
    fun toggleEmoji() {
        if (emojiEmbedded != null) closeEmoji() else openEmoji()
    }

    fun openEmoji() {
        if (!visible) setVisible(true)      // کیبورد گوشی بسته و پنل پایین باز می‌شود
        if (emojiEmbedded != null) return
        val h = (act.resources.displayMetrics.heightPixels * 0.40f).toInt().coerceIn(dp(250), dp(400))
        val e = EmojiPicker.embed(act, { target }, onSticker = { stickerSender?.invoke() }, onGif = gifSender) { closeEmoji() }
        emojiEmbedded = e
        emojiFrame.removeAllViews()
        emojiFrame.addView(e.view, FrameLayout.LayoutParams(-1, h))
        emojiFrame.visibility = View.VISIBLE
        kbScroll.visibility = View.GONE
        info.visibility = View.GONE
        shortcutBar.visibility = View.GONE
    }

    fun closeEmoji() {
        val e = emojiEmbedded ?: return
        emojiEmbedded = null
        e.stop()
        emojiFrame.removeAllViews()
        emojiFrame.visibility = View.GONE
        kbScroll.visibility = View.VISIBLE
        info.visibility = View.VISIBLE
        refreshShortcuts()
    }

    /** کیبورد گوشی را باز می‌کند (کیبورد اپلیکیشن بسته می‌شود). */
    fun usePhoneKeyboard() {
        if (visible) {
            setVisible(false)
        } else {
            val imm = act.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            target.requestFocus()
            imm.showSoftInput(target, 0)
        }
    }

    private fun buildSelector() {
        fun style(b: Button, label: String, onClick: () -> Unit) {
            b.apply {
                text = label
                isAllCaps = false
                textSize = 12f
                setOnClickListener { onClick() }
            }
        }
        style(appBtn, AppLang.t("استفاده از کیبورد اپلیکیشن", "Use the app keyboard")) { useAppKeyboard() }
        style(phoneBtn, AppLang.t("استفاده از کیبورد گوشی", "Use the phone keyboard")) { usePhoneKeyboard() }
        style(handwritingBtn, "✍") {
            com.example.persianfontkeyboard.handwriting.HandwritingPad.show(
                act,
                com.example.persianfontkeyboard.handwriting.HandwritingPad.Target(
                    source = com.example.persianfontkeyboard.handwriting.HandwritingQuick.SRC_KEYBOARD,
                    insert = { insert(it) },
                    fields = { listOf(target) },
                    anchor = { selectorRow },
                    alive = { selectorRow.isShown },
                    currentText = {
                        val a = target.selectionStart.coerceAtLeast(0)
                        val b = target.selectionEnd.coerceAtLeast(0)
                        if (a != b) target.text.substring(minOf(a, b), maxOf(a, b)) else ""
                    }
                )
            )
        }
        com.example.persianfontkeyboard.handwriting.ScreenInkFab.attach(act, handwritingBtn, com.example.persianfontkeyboard.handwriting.HandwritingQuick.SRC_KEYBOARD)
        handwritingBtn.apply {
            minWidth = 0
            minimumWidth = 0
            contentDescription = AppLang.t("نوشتن با دست‌خط", "Write by handwriting")
        }
        selectorRow.apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = AppLang.layoutDirection
            addView(appBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(3) })
            addView(phoneBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(3) })
            addView(handwritingBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(6) })
        }
        updateSelector()
    }

    private fun updateSelector() {
        fun paint(b: Button, active: Boolean) {
            b.backgroundTintList = ColorStateList.valueOf(
                ThemeManager.themeColor(act, if (active) R.attr.appAccent else R.attr.appSurface)
            )
            b.setTextColor(
                if (active) ThemeManager.themeColor(act, R.attr.appOnAccent) else TextColorManager.getColor(act)
            )
        }
        paint(appBtn, visible)
        paint(phoneBtn, !visible)
        paint(handwritingBtn, false)
    }

    /** نام و توضیح خط فعلی کیبورد را بالای آن می‌نویسد (مثل کیبورد صفحهٔ اصلی). */
    private fun refreshInfo() {
        val s = keyboard.currentScript() ?: return
        val idx = scriptNames.indexOf(s.name).coerceAtLeast(0)
        val note = keyboard.currentScriptNote()
        info.text = AppLang.t("خط: ${s.name}  (${idx + 1}/${scriptNames.size})", "Script: ${com.example.persianfontkeyboard.ScriptNames.block(s.name)}  (${idx + 1}/${scriptNames.size})") +
            if (note.isNotEmpty()) "\n$note" else ""
    }

    private fun setVisible(show: Boolean) {
        if (!show) closeEmoji()
        visible = show
        if (show) {
            refreshShortcuts()
            applyPreferredScript()
            refreshInfo()
        }
        panel.visibility = if (show) View.VISIBLE else View.GONE
        toggle.text = if (show) AppLang.t("بستن کیبورد اپلیکیشن", "Close the app keyboard") else AppLang.t("استفاده از کیبورد اپلیکیشن", "Use the app keyboard")
        updateSelector()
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

    /** نوار میانبرها را با تنظیمات فعلی می‌سازد؛ در این صفحه‌ها فقط میانبرهای ویرایشی کار می‌کنند. */
    private fun refreshShortcuts() {
        val cfg = ShortcutsManager.load(act)
        val items = if (cfg.enabled && cfg.showKeyboard) {
            ShortcutsManager.resolve(act, cfg, includeMenu = false)
        } else {
            emptyList()
        }
        if (items.isEmpty()) {
            shortcutBar.visibility = View.GONE
            return
        }
        shortcutBar.bind(items, cfg, 2) { runShortcut(it.key) }
        shortcutBar.visibility = View.VISIBLE
    }

    private fun runShortcut(key: String) {
        val e = target
        when (key.removePrefix(ShortcutsManager.ACT_PREFIX)) {
            "backspace" -> backspace()
            "enter" -> if (e.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0) insert("\n")
            "space" -> insert(" ")
            "script_next" -> keyboard.nextScript()
            "script_prev" -> keyboard.prevScript()
            "undo" -> if (histories[e]?.undo() != true) {
                Toast.makeText(act, AppLang.t("عملی برای بازگردانی وجود ندارد", "There is nothing to undo"), Toast.LENGTH_SHORT).show()
            }
            "redo" -> if (histories[e]?.redo() != true) {
                Toast.makeText(act, AppLang.t("عملی برای تکرار وجود ندارد", "There is nothing to redo"), Toast.LENGTH_SHORT).show()
            }
            "copy" -> EditActions.copy(act, e)
            "cut" -> EditActions.cut(act, e)
            "paste" -> EditActions.paste(act, e)
            "clipboard" -> ClipboardHistory.showDialog(act) { EditActions.insert(e, it) }
            "clear" -> if (e.length() > 0) {
                AlertDialog.Builder(act)
                    .setTitle(AppLang.t("پاک کردن متن", "Clear text"))
                    .setMessage(AppLang.t("متن این کادر پاک شود؟", "Clear the text of this box?"))
                    .setPositiveButton(AppLang.t("پاک کردن", "Clear")) { _, _ -> e.setText("") }
                    .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                    .showStyled()
            }
            "select_all" -> e.setSelection(0, e.length())
            "cursor_start" -> e.setSelection(0)
            "cursor_end" -> e.setSelection(e.length())
            "text_align" -> TextAlignChooser.show(act, aligns[e] ?: 0) { i ->
                // فقط روی همین کادر اعمال می‌شود (تنظیمات متنِ صفحهٔ اصلی تغییر نمی‌کند)
                aligns[e] = i
                e.gravity = (e.gravity and Gravity.VERTICAL_GRAVITY_MASK) or
                    TextSettings.alignmentGravity(TextSettings(alignment = i))
                if (Build.VERSION.SDK_INT >= 26) {
                    e.justificationMode =
                        if (i == 3) Layout.JUSTIFICATION_MODE_INTER_WORD else Layout.JUSTIFICATION_MODE_NONE
                }
            }
            else -> {
                // میانبرهای درج نویسه: . , ' / () : {} [] | - +
                ShortcutsManager.insertTextFor(act, key.removePrefix(ShortcutsManager.ACT_PREFIX))?.let { text ->
                    EditActions.insertShortcutText(e, text)
                }
            }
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
