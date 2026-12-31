package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Typeface
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.persianfontkeyboard.dictionary.AppKeyboardAttach
import com.google.android.material.switchmaterial.SwitchMaterial

/**
 * پنجرهٔ «نام من و خوش‌آمدگویی» در منوی اصلی.
 *
 * ▪ پنج نام: عربی/فارسی، دبیرهٔ ایرانی، لاتین، پارسی باستان، پهلوی کتابی.
 *   نام فارسی و لاتین با فونت گوشی (یا فونتی که در «افزودن و انتخاب فونت» انتخاب شده)
 *   و نام دبیره‌ای با فونت پیش‌فرض برنامه نمایش داده می‌شود.
 * ▪ فعال/غیرفعال بودن پیام، مدت نمایش (پیش‌فرض ۵ ثانیه)، تعداد دفعات (پیش‌فرض بی‌نهایت)
 *   و اندازهٔ فونت (پیش‌فرض ۱۴).
 */
object WelcomeSettingsDialog {

    fun show(activity: AppCompatActivity) {
        val ui = WelcomeUi
        val cfg = WelcomeSettings.load(activity)

        val textColor = ui.text(activity)
        val secondary = ui.secondary(activity)
        val primary = ui.primary(activity)

        val userTf = WelcomeFonts.userTypeface(activity)
        val dabireTf = WelcomeFonts.dabireTypeface(activity)

        val col = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ui.dp(activity, 18), ui.dp(activity, 8), ui.dp(activity, 18), ui.dp(activity, 8))
        }

        fun label(value: String, bold: Boolean = false, color: Int = textColor, sizeSp: Float = 13f) =
            TextView(activity).apply {
                text = value
                textSize = sizeSp
                setTextColor(color)
                typeface = Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
                textDirection = AppLang.textDirection
                textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                setLineSpacing(0f, 1.2f)
            }

        fun section(title: String) {
            col.addView(
                label(title, bold = true, color = primary, sizeSp = 14f),
                LinearLayout.LayoutParams(-1, -2).apply {
                    topMargin = ui.dp(activity, 14)
                    bottomMargin = ui.dp(activity, 4)
                }
            )
        }

        fun hint(value: String) {
            col.addView(
                label(value, color = secondary, sizeSp = 11.5f),
                LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = ui.dp(activity, 4) }
            )
        }

        fun field(
            caption: String,
            value: String,
            tf: Typeface?,
            rtl: Boolean,
            hintText: String,
            numeric: Boolean = false,
            multiline: Boolean = false
        ): EditText {
            col.addView(
                label(caption),
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(activity, 8) }
            )
            val et = EditText(activity).apply {
                setText(value)
                this.hint = hintText
                if (!multiline) setSingleLine(true)
                textSize = 16f
                if (tf != null) typeface = tf
                setTextColor(textColor)
                setHintTextColor(ui.withAlpha(textColor, 90))
                textDirection = if (rtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                inputType = when {
                    numeric -> InputType.TYPE_CLASS_NUMBER
                    multiline -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    else -> InputType.TYPE_CLASS_TEXT
                }
                if (multiline) {
                    minLines = 2
                    maxLines = 6
                }
            }
            col.addView(et, LinearLayout.LayoutParams(-1, -2))
            return et
        }

        fun insertAtCursor(et: EditText, token: String) {
            val a = et.selectionStart.coerceAtLeast(0)
            val b = et.selectionEnd.coerceAtLeast(0)
            val left = minOf(a, b)
            et.text.replace(left, maxOf(a, b), token)
            et.setSelection((left + token.length).coerceAtMost(et.length()))
            et.requestFocus()
        }

        /** دو دکمهٔ «درج نام» و «درج ایموجی» زیر هر کادرِ متن (تایپ { } روی بعضی کیبوردها سخت است). */
        fun tokenButtons(et: EditText) {
            val b1 = Button(activity).apply {
                text = AppLang.t("درج نام", "Insert name"); isAllCaps = false; textSize = 11.5f
                setOnClickListener { insertAtCursor(et, WelcomeSettings.TOKEN_NAME) }
            }
            val b2 = Button(activity).apply {
                text = AppLang.t("درج ایموجی", "Insert emoji"); isAllCaps = false; textSize = 11.5f
                setOnClickListener { insertAtCursor(et, WelcomeSettings.TOKEN_EMOJI) }
            }
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(b1, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = ui.dp(activity, 4) })
                addView(b2, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = ui.dp(activity, 4) })
            }
            col.addView(row, LinearLayout.LayoutParams(-1, -2))
        }

        // ===================== نام من =====================
        section(AppLang.t("👤 نام من", "👤 My name"))
        hint(
            AppLang.t("نام شما در پیام خوش‌آمدگویی با همین پنج شکل نمایش داده می‌شود. ", "Your name is shown in the welcome message in these five forms. ") +
                AppLang.t("نام عربی/فارسی و لاتین با فونت گوشی (یا فونتی که در «افزودن و انتخاب فونت» افزوده‌اید) ", "The Arabic/Persian and Latin names use the phone's font (or a font you added in “Add and choose font”) ") +
                AppLang.t("و نام دبیرهٔ ایرانی با فونت پیش‌فرض برنامه دیده می‌شود.", "and the Iranian-script name uses the app's default font.")
        )
        val etPersian = field(
            AppLang.t("نام به عربی / فارسی", "Name in Arabic / Persian"), cfg.namePersian, userTf, true,
            WelcomeSettings.DEFAULT_NAME_PERSIAN
        )
        val etDabire = field(
            AppLang.t("نام به دبیرهٔ ایرانی", "Name in Iranian script"), cfg.nameDabire, dabireTf, true,
            WelcomeSettings.DEFAULT_NAME_DABIRE
        )
        hint(AppLang.t("نام را همان‌طور که در تخته‌کلید دبیرهٔ ایرانی تایپ می‌کنید بنویسید (مثلاً dust).", "Write the name the way you type it on the Iranian script keyboard (for example dust)."))
        val etLatin = field(
            AppLang.t("نام به لاتین", "Name in Latin"), cfg.nameLatin, userTf, false,
            WelcomeSettings.DEFAULT_NAME_LATIN
        )
        val etOldPersian = field(
            AppLang.t("نام به پارسی باستان (خط میخی هخامنشی)", "Name in Old Persian (Achaemenid cuneiform)"), cfg.nameOldPersian, dabireTf, false,
            WelcomeSettings.DEFAULT_NAME_OLD_PERSIAN
        )
        val etPahlavi = field(
            AppLang.t("نام به پهلوی کتابی", "Name in Book Pahlavi"), cfg.namePahlavi, dabireTf, true,
            WelcomeSettings.DEFAULT_NAME_PAHLAVI
        )
        hint(
            AppLang.t("نام‌های پارسی باستان و پهلوی را با کیبورد اپلیکیشن (بخش دبیره‌های باستانی یا «تبدیل متن به دبیره‌های باستانی») ", "Write or copy the Old Persian and Pahlavi names with the app keyboard (the ancient scripts section or “Convert text to ancient scripts”); ") +
                AppLang.t("بنویسید یا کپی کنید؛ هر دو با فونت پیش‌فرض برنامه دیده می‌شوند.", "both are shown with the app's default font.")
        )
        val nameFields = listOf(etPersian, etDabire, etLatin, etOldPersian, etPahlavi)

        // دکمه‌های انتخاب کیبورد برای نوشتن نام‌ها
        val btnAppKb = Button(activity).apply { isAllCaps = false; textSize = 12.5f }
        val btnPhoneKb = Button(activity).apply { isAllCaps = false; textSize = 12.5f }
        val kbRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(btnAppKb, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = ui.dp(activity, 4) })
            addView(btnPhoneKb, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = ui.dp(activity, 4) })
        }
        col.addView(kbRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(activity, 10) })
        hint(AppLang.t("برای نوشتن نام‌ها و متن‌ها می‌توانید از کیبورد اختصاصی اپلیکیشن (برای تایپ با دبیره‌ها) یا کیبورد گوشی استفاده کنید.", "To write names and texts you can use the app's own keyboard (for typing with the scripts) or the phone keyboard."))

        // ===================== خوش‌آمدگویی =====================
        section(AppLang.t("👋 خوش‌آمدگویی", "👋 Welcome"))
        val switch = SwitchMaterial(activity).apply {
            text = AppLang.t("نمایش پیام خوش‌آمدگویی هنگام ورود به برنامه", "Show the welcome message when entering the app")
            textSize = 13f
            setTextColor(textColor)
            isChecked = cfg.enabled
            layoutDirection = AppLang.layoutDirection
            textDirection = AppLang.textDirection
        }
        col.addView(switch, LinearLayout.LayoutParams(-1, -2))

        val etDuration = field(
            AppLang.t("مدت نمایش (ثانیه) — پیش‌فرض ${WelcomeSettings.DEFAULT_DURATION_SEC}", "Display time (seconds) — default ${WelcomeSettings.DEFAULT_DURATION_SEC}"),
            cfg.durationSec.toString(), null, false,
            WelcomeSettings.DEFAULT_DURATION_SEC.toString(), numeric = true
        )
        val etRepeat = field(
            AppLang.t("تعداد خوش‌آمدگویی (چند بار هنگام ورود نشان داده شود)", "Number of welcomes (how many times it's shown on entering)"),
            if (cfg.repeatCount == 0) "" else cfg.repeatCount.toString(), null, false,
            AppLang.t("∞ بی‌نهایت (همیشه)", "∞ Infinite (always)"), numeric = true
        )
        hint(AppLang.t("مثلاً ۱ یعنی فقط یک بار. خالی بگذارید تا همیشه نمایش داده شود (پیش‌فرض: بی‌نهایت).", "For example 1 means only once. Leave empty to always show (default: infinite)."))
        val etSize = field(
            AppLang.t("اندازهٔ فونت پیام — پیش‌فرض ${WelcomeSettings.DEFAULT_FONT_SIZE_SP}", "Message font size — default ${WelcomeSettings.DEFAULT_FONT_SIZE_SP}"),
            cfg.fontSizeSp.toString(), null, false,
            WelcomeSettings.DEFAULT_FONT_SIZE_SP.toString(), numeric = true
        )

        val etEmoji = field(
            AppLang.t("ایموجی کنار نام در پیام — پیش‌فرض ${WelcomeSettings.DEFAULT_EMOJI}", "Emoji next to the name in the message — default ${WelcomeSettings.DEFAULT_EMOJI}"),
            cfg.emoji, null, false, WelcomeSettings.DEFAULT_EMOJI
        )
        hint(AppLang.t("برای نوشتن ایموجی از کیبورد گوشی استفاده کنید. خالی بگذارید تا ایموجی نمایش داده نشود.", "Use the phone keyboard to type an emoji. Leave empty to show no emoji."))

        // ===================== متن خوش‌آمدگویی =====================
        section(AppLang.t("📝 متن خوش‌آمدگویی", "📝 Welcome text"))
        hint(
            AppLang.t("پیام از پنج جمله ساخته می‌شود: عربی/فارسی، دبیرهٔ ایرانی، لاتین/انگلیسی، پارسی باستان و پهلوی کتابی. در هر جمله ", "The message is made of five sentences: Arabic/Persian, Iranian script, Latin/English, Old Persian and Book Pahlavi. In each sentence ") +
                AppLang.t("${WelcomeSettings.TOKEN_NAME} جای نام شما (نامِ همان جمله) و ${WelcomeSettings.TOKEN_EMOJI} ", "${WelcomeSettings.TOKEN_NAME} is replaced by your name (the name of that sentence) and ${WelcomeSettings.TOKEN_EMOJI} ") +
                AppLang.t("جای ایموجی می‌نشیند. جمله‌های دبیره‌ای (ایرانی، پارسی باستان، پهلوی) با فونت پیش‌فرض برنامه نمایش داده می‌شوند.", "is replaced by the emoji. The script sentences (Iranian, Old Persian, Pahlavi) are shown with the app's default font.")
        )
        val etTextPersian = field(
            AppLang.t("جملهٔ عربی / فارسی", "Arabic / Persian sentence"), cfg.textPersian, userTf, true,
            WelcomeSettings.DEFAULT_TEXT_PERSIAN, multiline = true
        )
        tokenButtons(etTextPersian)
        val etTextDabire = field(
            AppLang.t("جملهٔ دبیرهٔ ایرانی", "Iranian script sentence"), cfg.textDabire, dabireTf, true,
            WelcomeSettings.DEFAULT_TEXT_DABIRE, multiline = true
        )
        tokenButtons(etTextDabire)
        val etTextLatin = field(
            AppLang.t("جملهٔ لاتین / انگلیسی", "Latin / English sentence"), cfg.textLatin, userTf, false,
            WelcomeSettings.DEFAULT_TEXT_LATIN, multiline = true
        )
        tokenButtons(etTextLatin)
        val etTextOldPersian = field(
            AppLang.t("جملهٔ پارسی باستان (خط میخی)", "Old Persian sentence (cuneiform)"), cfg.textOldPersian, dabireTf, false,
            WelcomeSettings.DEFAULT_TEXT_OLD_PERSIAN, multiline = true
        )
        tokenButtons(etTextOldPersian)
        val etTextPahlavi = field(
            AppLang.t("جملهٔ پهلوی کتابی", "Book Pahlavi sentence"), cfg.textPahlavi, dabireTf, true,
            WelcomeSettings.DEFAULT_TEXT_PAHLAVI, multiline = true
        )
        tokenButtons(etTextPahlavi)
        hint(
            AppLang.t("جملهٔ پارسی باستان و پهلوی برگردانِ جملهٔ فارسی‌اند (بازسازیِ تقریبی و نمایشی، نه متن تاریخی). ", "The Old Persian and Pahlavi sentences are renderings of the Persian sentence (an approximate, display-only reconstruction, not a historical text). ") +
                AppLang.t("می‌توانید آن‌ها را به دلخواه خودتان ویرایش کنید.", "You can edit them as you like.")
        )
        val textFields = listOf(etTextPersian, etTextDabire, etTextLatin, etTextOldPersian, etTextPahlavi)

        val btnResetTexts = Button(activity).apply {
            text = AppLang.t("بازگردانی متن‌ها و ایموجی به پیش‌فرض", "Restore texts and emoji to default")
            isAllCaps = false
            textSize = 12f
            setOnClickListener {
                etEmoji.setText(WelcomeSettings.DEFAULT_EMOJI)
                etTextPersian.setText(WelcomeSettings.DEFAULT_TEXT_PERSIAN)
                etTextDabire.setText(WelcomeSettings.DEFAULT_TEXT_DABIRE)
                etTextLatin.setText(WelcomeSettings.DEFAULT_TEXT_LATIN)
                etTextOldPersian.setText(WelcomeSettings.DEFAULT_TEXT_OLD_PERSIAN)
                etTextPahlavi.setText(WelcomeSettings.DEFAULT_TEXT_PAHLAVI)
            }
        }
        col.addView(btnResetTexts, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(activity, 8) })

        // ===================== انتخاب خط‌های نمایش =====================
        section(AppLang.t("🔤 خط‌هایی که نمایش داده شوند", "🔤 Lines to show"))
        hint(AppLang.t("از میان پنج خط، هر کدام را که می‌خواهید هنگام پیام خوش‌آمدگویی دیده شود روشن کنید (پیش‌فرض: سه خط اول؛ دست‌کم یک خط باید روشن بماند).", "Of the five lines, turn on the ones you want to see in the welcome message (default: the first three; at least one line must stay on)."))

        fun plainSwitch(label: String, checked: Boolean): SwitchMaterial {
            val sw = SwitchMaterial(activity).apply {
                text = label
                textSize = 13f
                setTextColor(textColor)
                isChecked = checked
                layoutDirection = AppLang.layoutDirection
                textDirection = AppLang.textDirection
            }
            col.addView(sw, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(activity, 2) })
            return sw
        }
        val swShowPersian = plainSwitch(AppLang.t("عربی / فارسی", "Arabic / Persian"), cfg.showPersian)
        val swShowDabire = plainSwitch(AppLang.t("دبیرهٔ ایرانی", "Iranian script"), cfg.showDabire)
        val swShowLatin = plainSwitch(AppLang.t("لاتین / انگلیسی", "Latin / English"), cfg.showLatin)
        val swShowOldPersian = plainSwitch(AppLang.t("پارسی باستان (خط میخی هخامنشی)", "Old Persian (Achaemenid cuneiform)"), cfg.showOldPersian)
        val swShowPahlavi = plainSwitch(AppLang.t("پهلوی کتابی", "Book Pahlavi"), cfg.showPahlavi)
        val showSwitches = listOf(swShowPersian, swShowDabire, swShowLatin, swShowOldPersian, swShowPahlavi)
        // ===================== خط‌های دلخواه =====================
        section(AppLang.t("➕ خط‌های دلخواه (زبان و خط به انتخاب شما)", "➕ Custom lines (language and script of your choice)"))
        hint(
            AppLang.t("هر زبانی از فرهنگ واژگان و هر خطی از «تبدیل متن به دبیره‌های باستانی» را انتخاب کنید و متن خوش‌آمدگویی را ", "Choose any language from the dictionary and any script from “Convert text to ancient scripts”, and write the welcome text ") +
                AppLang.t("خودتان بنویسید (با کیبورد اپلیکیشن یا کیبورد گوشی). این خط‌ها با فونت پیش‌فرض برنامه نمایش داده می‌شوند ", "yourself (with the app keyboard or the phone keyboard). These lines are shown with the app's default font ") +
                AppLang.t("(حداکثر ${WelcomeCustomStore.MAX_LINES} خط).", "(at most ${WelcomeCustomStore.MAX_LINES} lines).")
        )
        val customLines = cfg.customLines.toMutableList()
        val customBox = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        col.addView(customBox, LinearLayout.LayoutParams(-1, -2))
        val btnAddCustom = Button(activity).apply {
            text = AppLang.t("➕ افزودن خط دلخواه", "➕ Add a custom line")
            isAllCaps = false
            textSize = 12.5f
        }
        fun refreshCustom() {
            customBox.removeAllViews()
            customLines.forEachIndexed { idx, cl ->
                val sw = SwitchMaterial(activity).apply {
                    text = WelcomeScripts.labelOf(cl) + "\n" + cl.text.take(40)
                    textSize = 12.5f
                    setTextColor(textColor)
                    isChecked = cl.enabled
                    layoutDirection = AppLang.layoutDirection
                    textDirection = AppLang.textDirection
                    setOnCheckedChangeListener { _, checked -> customLines[idx] = customLines[idx].copy(enabled = checked) }
                }
                val btnEdit = Button(activity).apply {
                    text = AppLang.t("ویرایش", "Edit"); isAllCaps = false; textSize = 11.5f
                    setOnClickListener {
                        WelcomeCustomLineDialog.show(activity, customLines[idx]) { updated ->
                            customLines[idx] = updated
                            refreshCustom()
                        }
                    }
                }
                val btnDel = Button(activity).apply {
                    text = AppLang.t("حذف", "Delete"); isAllCaps = false; textSize = 11.5f
                    setOnClickListener {
                        customLines.removeAt(idx)
                        refreshCustom()
                    }
                }
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    addView(sw, LinearLayout.LayoutParams(0, -2, 1f))
                    addView(btnEdit, LinearLayout.LayoutParams(-2, -2).apply { marginStart = ui.dp(activity, 4) })
                    addView(btnDel, LinearLayout.LayoutParams(-2, -2).apply { marginStart = ui.dp(activity, 4) })
                }
                customBox.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(activity, 4) })
            }
            btnAddCustom.isEnabled = customLines.size < WelcomeCustomStore.MAX_LINES
        }
        btnAddCustom.setOnClickListener {
            WelcomeCustomLineDialog.show(activity, null) { created ->
                customLines.add(created)
                refreshCustom()
            }
        }
        col.addView(btnAddCustom, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(activity, 6) })
        refreshCustom()

        // دست‌کم یک خط باید روشن بماند
        for (sw in showSwitches) {
            sw.setOnCheckedChangeListener { _, checked ->
                if (!checked && showSwitches.none { it.isChecked } && customLines.none { it.enabled }) {
                    sw.isChecked = true
                    Toast.makeText(activity, AppLang.t("دست‌کم یک خط باید نمایش داده شود.", "At least one line must be shown."), Toast.LENGTH_SHORT).show()
                }
            }
        }

        section(AppLang.t("🎛️ نمایش", "🎛️ Display"))
        val swLabels = plainSwitch(AppLang.t("نمایش نام خط بالای هر جمله", "Show the script name above each sentence"), cfg.showLabels)
        val swProgress = plainSwitch(AppLang.t("نوار زمان باقی‌ماندهٔ پیام", "Remaining-time bar of the message"), cfg.showProgress)

        // ===================== توضیح جلوه‌ها =====================
        section(AppLang.t("✨ جلوه‌ها و افکت‌ها", "✨ Effects"))
        hint(
            AppLang.t("در پیام خوش‌آمدگویی، آیکون برنامه به‌صورت کم‌شفاف حرکت می‌کند. این جلوه‌ها و افکت‌ها ", "In the welcome message, the app icon moves with low opacity. These effects ") +
                AppLang.t("هر بار به‌صورت تصادفی از میان افکت‌ها و جلوه‌های موجود در خود اپلیکیشن ", "are chosen randomly each time from the effects available in the app itself ") +
                AppLang.t("(مانند لرزش، پرش، چرخش، ضربان، گلیچ، رنگین‌کمان و فیلترهای رنگی) انتخاب می‌شوند. ", "(such as shake, bounce, spin, pulse, glitch, rainbow and color filters). ") +
                AppLang.t("هر جمله هم با یک افکت زیرنویسِ تصادفیِ متفاوت (مثل تایپ‌رایتر، کلمه‌به‌کلمه، کارائوکه، ", "Each sentence also appears with a different random subtitle effect (like typewriter, word by word, karaoke, ") +
                AppLang.t("موج، فنری و …) ظاهر می‌شوند. اگر نمی‌خواهید، افکت را برای هر جمله (یا همهٔ آن‌ها) خاموش کنید.", "wave, spring, …). If you don't want it, turn the effect off for each sentence (or all of them).")
        )

        fun fxSwitch(label: String, checked: Boolean): SwitchMaterial {
            val sw = SwitchMaterial(activity).apply {
                text = label
                textSize = 13f
                setTextColor(textColor)
                isChecked = checked
                layoutDirection = AppLang.layoutDirection
                textDirection = AppLang.textDirection
            }
            col.addView(sw, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(activity, 2) })
            return sw
        }
        val swFxAll = fxSwitch(
            AppLang.t("افکت تصادفی روی همهٔ جمله‌ها", "Random effect on all sentences"),
            cfg.fxPersian && cfg.fxDabire && cfg.fxLatin && cfg.fxOldPersian && cfg.fxPahlavi
        )
        val swFxPersian = fxSwitch(AppLang.t("   افکت روی جملهٔ عربی / فارسی", "   Effect on the Arabic / Persian sentence"), cfg.fxPersian)
        val swFxDabire = fxSwitch(AppLang.t("   افکت روی جملهٔ دبیرهٔ ایرانی", "   Effect on the Iranian script sentence"), cfg.fxDabire)
        val swFxLatin = fxSwitch(AppLang.t("   افکت روی جملهٔ لاتین / انگلیسی", "   Effect on the Latin / English sentence"), cfg.fxLatin)
        val swFxOldPersian = fxSwitch(AppLang.t("   افکت روی جملهٔ پارسی باستان", "   Effect on the Old Persian sentence"), cfg.fxOldPersian)
        val swFxPahlavi = fxSwitch(AppLang.t("   افکت روی جملهٔ پهلوی کتابی", "   Effect on the Book Pahlavi sentence"), cfg.fxPahlavi)

        // هماهنگی کلید «همه» با کلیدهای هر جمله
        var fxSyncing = false
        val lineSwitches = listOf(swFxPersian, swFxDabire, swFxLatin, swFxOldPersian, swFxPahlavi)
        swFxAll.setOnCheckedChangeListener { _, checked ->
            if (fxSyncing) return@setOnCheckedChangeListener
            fxSyncing = true
            lineSwitches.forEach { it.isChecked = checked }
            fxSyncing = false
        }
        for (sw in lineSwitches) {
            sw.setOnCheckedChangeListener { _, _ ->
                if (fxSyncing) return@setOnCheckedChangeListener
                fxSyncing = true
                swFxAll.isChecked = lineSwitches.all { it.isChecked }
                fxSyncing = false
            }
        }

        // ===================== ساخت پنجره =====================
        val scroll = ScrollView(activity).apply { addView(col) }

        // ریشهٔ پنجره: محتوا بالا (قابل اسکرول) و پنل کیبورد اپلیکیشن پایین
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            minimumHeight = (activity.resources.displayMetrics.heightPixels * 0.78f).toInt()
        }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val attach = AppKeyboardAttach(activity, root, nameFields + textFields)

        var appKeyboardOn = false
        fun refreshKbButtons() {
            btnAppKb.text = (if (appKeyboardOn) "✓ " else "") + AppLang.t("کیبورد اپلیکیشن", "App keyboard")
            btnPhoneKb.text = (if (!appKeyboardOn) "✓ " else "") + AppLang.t("کیبورد گوشی", "Phone keyboard")
        }
        refreshKbButtons()
        btnAppKb.setOnClickListener {
            if (!appKeyboardOn) {
                attach.toggleButton().performClick() // نمایش کیبورد اپلیکیشن و بستن کیبورد گوشی
                appKeyboardOn = true
                refreshKbButtons()
            }
        }
        btnPhoneKb.setOnClickListener {
            if (appKeyboardOn) {
                attach.toggleButton().performClick() // بستن کیبورد اپلیکیشن و باز شدن کیبورد گوشی
                appKeyboardOn = false
                refreshKbButtons()
            } else {
                val f = (nameFields + textFields).firstOrNull { it.hasFocus() } ?: etPersian
                f.requestFocus()
                val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showSoftInput(f, 0)
            }
        }

        val dialog = AlertDialog.Builder(activity)
            .setTitle(AppLang.t("نام من و خوش‌آمدگویی", "My name and welcome"))
            .setView(root)
            .setPositiveButton(AppLang.t("ذخیره", "Save"), null)
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .setNeutralButton(AppLang.t("پیش‌نمایش", "Preview"), null)
            .create()

        /** مقدارهای فرم را می‌خواند و بررسی می‌کند؛ در صورت خطا پیام می‌دهد و null برمی‌گرداند. */
        fun readForm(): WelcomeConfig? {
            fun intOrNull(et: EditText): Int? =
                WelcomeSettings.normalizeDigits(et.text.toString()).toIntOrNull()

            val durRaw = WelcomeSettings.normalizeDigits(etDuration.text.toString())
            val duration = if (durRaw.isEmpty()) WelcomeSettings.DEFAULT_DURATION_SEC else intOrNull(etDuration)
            if (duration == null || duration !in WelcomeSettings.MIN_DURATION_SEC..WelcomeSettings.MAX_DURATION_SEC) {
                etDuration.error = AppLang.t("عددی بین ${WelcomeSettings.MIN_DURATION_SEC} تا ${WelcomeSettings.MAX_DURATION_SEC} وارد کنید", "Enter a number between ${WelcomeSettings.MIN_DURATION_SEC} and ${WelcomeSettings.MAX_DURATION_SEC}")
                etDuration.requestFocus()
                return null
            }

            val repRaw = WelcomeSettings.normalizeDigits(etRepeat.text.toString())
            val repeat = if (repRaw.isEmpty()) 0 else intOrNull(etRepeat)
            if (repeat == null || repeat !in 0..WelcomeSettings.MAX_REPEAT_COUNT) {
                etRepeat.error = AppLang.t("عدد معتبر وارد کنید یا خالی بگذارید (بی‌نهایت)", "Enter a valid number or leave empty (infinite)")
                etRepeat.requestFocus()
                return null
            }

            val sizeRaw = WelcomeSettings.normalizeDigits(etSize.text.toString())
            val size = if (sizeRaw.isEmpty()) WelcomeSettings.DEFAULT_FONT_SIZE_SP else intOrNull(etSize)
            if (size == null || size !in WelcomeSettings.MIN_FONT_SIZE_SP..WelcomeSettings.MAX_FONT_SIZE_SP) {
                etSize.error = AppLang.t("عددی بین ${WelcomeSettings.MIN_FONT_SIZE_SP} تا ${WelcomeSettings.MAX_FONT_SIZE_SP} وارد کنید", "Enter a number between ${WelcomeSettings.MIN_FONT_SIZE_SP} and ${WelcomeSettings.MAX_FONT_SIZE_SP}")
                etSize.requestFocus()
                return null
            }

            return WelcomeConfig(
                enabled = switch.isChecked,
                durationSec = duration,
                repeatCount = repeat,
                fontSizeSp = size,
                namePersian = etPersian.text.toString().trim().takeSafe(WelcomeSettings.MAX_NAME_LENGTH)
                    .ifBlank { WelcomeSettings.DEFAULT_NAME_PERSIAN },
                nameDabire = etDabire.text.toString().trim().takeSafe(WelcomeSettings.MAX_NAME_LENGTH)
                    .ifBlank { WelcomeSettings.DEFAULT_NAME_DABIRE },
                nameLatin = etLatin.text.toString().trim().takeSafe(WelcomeSettings.MAX_NAME_LENGTH)
                    .ifBlank { WelcomeSettings.DEFAULT_NAME_LATIN },
                emoji = etEmoji.text.toString().trim().takeSafe(WelcomeSettings.MAX_EMOJI_LENGTH),
                textPersian = etTextPersian.text.toString().trim().takeSafe(WelcomeSettings.MAX_TEXT_LENGTH)
                    .ifBlank { WelcomeSettings.DEFAULT_TEXT_PERSIAN },
                textDabire = etTextDabire.text.toString().trim().takeSafe(WelcomeSettings.MAX_TEXT_LENGTH)
                    .ifBlank { WelcomeSettings.DEFAULT_TEXT_DABIRE },
                textLatin = etTextLatin.text.toString().trim().takeSafe(WelcomeSettings.MAX_TEXT_LENGTH)
                    .ifBlank { WelcomeSettings.DEFAULT_TEXT_LATIN },
                fxPersian = swFxPersian.isChecked,
                fxDabire = swFxDabire.isChecked,
                fxLatin = swFxLatin.isChecked,
                nameOldPersian = etOldPersian.text.toString().trim().takeSafe(WelcomeSettings.MAX_NAME_LENGTH)
                    .ifBlank { WelcomeSettings.DEFAULT_NAME_OLD_PERSIAN },
                namePahlavi = etPahlavi.text.toString().trim().takeSafe(WelcomeSettings.MAX_NAME_LENGTH)
                    .ifBlank { WelcomeSettings.DEFAULT_NAME_PAHLAVI },
                textOldPersian = etTextOldPersian.text.toString().trim().takeSafe(WelcomeSettings.MAX_TEXT_LENGTH)
                    .ifBlank { WelcomeSettings.DEFAULT_TEXT_OLD_PERSIAN },
                textPahlavi = etTextPahlavi.text.toString().trim().takeSafe(WelcomeSettings.MAX_TEXT_LENGTH)
                    .ifBlank { WelcomeSettings.DEFAULT_TEXT_PAHLAVI },
                fxOldPersian = swFxOldPersian.isChecked,
                fxPahlavi = swFxPahlavi.isChecked,
                showPersian = swShowPersian.isChecked,
                showDabire = swShowDabire.isChecked,
                showLatin = swShowLatin.isChecked,
                showOldPersian = swShowOldPersian.isChecked,
                showPahlavi = swShowPahlavi.isChecked,
                showLabels = swLabels.isChecked,
                showProgress = swProgress.isChecked,
                customLines = customLines.toList()
            )
        }

        dialog.setOnShowListener {
            // ذخیره: اگر فرم خطا داشت پنجره بسته نمی‌شود
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val newCfg = readForm() ?: return@setOnClickListener
                val nothingToShow = !(newCfg.showPersian || newCfg.showDabire || newCfg.showLatin ||
                    newCfg.showOldPersian || newCfg.showPahlavi) && newCfg.customLines.none { it.enabled }
                if (newCfg.enabled && nothingToShow) {
                    Toast.makeText(activity, AppLang.t("دست‌کم یک خط باید نمایش داده شود", "At least one line must be shown"), Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                WelcomeSettings.save(activity, newCfg)
                Toast.makeText(
                    activity,
                    if (newCfg.enabled) AppLang.t("ذخیره شد؛ پیام خوش‌آمدگویی فعال است.", "Saved; the welcome message is on.")
                    else AppLang.t("ذخیره شد؛ پیام خوش‌آمدگویی غیرفعال است.", "Saved; the welcome message is off."),
                    Toast.LENGTH_SHORT
                ).show()
                dialog.dismiss()
            }
            // پیش‌نمایش: با مقدارهای فعلی فرم (بدون ذخیره)
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                val previewCfg = readForm() ?: return@setOnClickListener
                dialog.dismiss()
                WelcomeOverlay.showPreview(activity, previewCfg)
            }
        }

        // اگر کاربر در «تنظیمات منو اصلی» این بخش را تیک زده باشد، ظاهر منو روی همین پنجره هم می‌نشیند
        MainMenuApply.show(dialog, MenuTarget.WELCOME)
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    }
}
