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
 * ▪ سه نام: عربی/فارسی، دبیرهٔ ایرانی، لاتین.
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
                textDirection = View.TEXT_DIRECTION_RTL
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
                text = "درج نام"; isAllCaps = false; textSize = 11.5f
                setOnClickListener { insertAtCursor(et, WelcomeSettings.TOKEN_NAME) }
            }
            val b2 = Button(activity).apply {
                text = "درج ایموجی"; isAllCaps = false; textSize = 11.5f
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
        section("👤 نام من")
        hint(
            "نام شما در پیام خوش‌آمدگویی با همین سه شکل نمایش داده می‌شود. " +
                "نام عربی/فارسی و لاتین با فونت گوشی (یا فونتی که در «افزودن و انتخاب فونت» افزوده‌اید) " +
                "و نام دبیرهٔ ایرانی با فونت پیش‌فرض برنامه دیده می‌شود."
        )
        val etPersian = field(
            "نام به عربی / فارسی", cfg.namePersian, userTf, true,
            WelcomeSettings.DEFAULT_NAME_PERSIAN
        )
        val etDabire = field(
            "نام به دبیرهٔ ایرانی", cfg.nameDabire, dabireTf, true,
            WelcomeSettings.DEFAULT_NAME_DABIRE
        )
        hint("نام را همان‌طور که در تخته‌کلید دبیرهٔ ایرانی تایپ می‌کنید بنویسید (مثلاً dust).")
        val etLatin = field(
            "نام به لاتین", cfg.nameLatin, userTf, false,
            WelcomeSettings.DEFAULT_NAME_LATIN
        )
        val nameFields = listOf(etPersian, etDabire, etLatin)

        // دکمه‌های انتخاب کیبورد برای نوشتن نام‌ها
        val btnAppKb = Button(activity).apply { isAllCaps = false; textSize = 12.5f }
        val btnPhoneKb = Button(activity).apply { isAllCaps = false; textSize = 12.5f }
        val kbRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(btnAppKb, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = ui.dp(activity, 4) })
            addView(btnPhoneKb, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = ui.dp(activity, 4) })
        }
        col.addView(kbRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(activity, 10) })
        hint("برای نوشتن نام‌ها و متن‌ها می‌توانید از کیبورد اختصاصی اپلیکیشن (برای تایپ با دبیره‌ها) یا کیبورد گوشی استفاده کنید.")

        // ===================== خوش‌آمدگویی =====================
        section("👋 خوش‌آمدگویی")
        val switch = SwitchMaterial(activity).apply {
            text = "نمایش پیام خوش‌آمدگویی هنگام ورود به برنامه"
            textSize = 13f
            setTextColor(textColor)
            isChecked = cfg.enabled
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            textDirection = View.TEXT_DIRECTION_RTL
        }
        col.addView(switch, LinearLayout.LayoutParams(-1, -2))

        val etDuration = field(
            "مدت نمایش (ثانیه) — پیش‌فرض ${WelcomeSettings.DEFAULT_DURATION_SEC}",
            cfg.durationSec.toString(), null, false,
            WelcomeSettings.DEFAULT_DURATION_SEC.toString(), numeric = true
        )
        val etRepeat = field(
            "تعداد خوش‌آمدگویی (چند بار هنگام ورود نشان داده شود)",
            if (cfg.repeatCount == 0) "" else cfg.repeatCount.toString(), null, false,
            "∞ بی‌نهایت (همیشه)", numeric = true
        )
        hint("مثلاً ۱ یعنی فقط یک بار. خالی بگذارید تا همیشه نمایش داده شود (پیش‌فرض: بی‌نهایت).")
        val etSize = field(
            "اندازهٔ فونت پیام — پیش‌فرض ${WelcomeSettings.DEFAULT_FONT_SIZE_SP}",
            cfg.fontSizeSp.toString(), null, false,
            WelcomeSettings.DEFAULT_FONT_SIZE_SP.toString(), numeric = true
        )

        val etEmoji = field(
            "ایموجی کنار نام در پیام — پیش‌فرض ${WelcomeSettings.DEFAULT_EMOJI}",
            cfg.emoji, null, false, WelcomeSettings.DEFAULT_EMOJI
        )
        hint("برای نوشتن ایموجی از کیبورد گوشی استفاده کنید. خالی بگذارید تا ایموجی نمایش داده نشود.")

        // ===================== متن خوش‌آمدگویی =====================
        section("📝 متن خوش‌آمدگویی")
        hint(
            "پیام از سه جمله ساخته می‌شود: عربی/فارسی، دبیرهٔ ایرانی و لاتین/انگلیسی. در هر جمله " +
                "${WelcomeSettings.TOKEN_NAME} جای نام شما (نامِ همان جمله) و ${WelcomeSettings.TOKEN_EMOJI} " +
                "جای ایموجی می‌نشیند. جملهٔ دبیره‌ای با فونت پیش‌فرض برنامه نمایش داده می‌شود."
        )
        val etTextPersian = field(
            "جملهٔ عربی / فارسی", cfg.textPersian, userTf, true,
            WelcomeSettings.DEFAULT_TEXT_PERSIAN, multiline = true
        )
        tokenButtons(etTextPersian)
        val etTextDabire = field(
            "جملهٔ دبیرهٔ ایرانی", cfg.textDabire, dabireTf, true,
            WelcomeSettings.DEFAULT_TEXT_DABIRE, multiline = true
        )
        tokenButtons(etTextDabire)
        val etTextLatin = field(
            "جملهٔ لاتین / انگلیسی", cfg.textLatin, userTf, false,
            WelcomeSettings.DEFAULT_TEXT_LATIN, multiline = true
        )
        tokenButtons(etTextLatin)
        val textFields = listOf(etTextPersian, etTextDabire, etTextLatin)

        val btnResetTexts = Button(activity).apply {
            text = "بازگردانی متن‌ها و ایموجی به پیش‌فرض"
            isAllCaps = false
            textSize = 12f
            setOnClickListener {
                etEmoji.setText(WelcomeSettings.DEFAULT_EMOJI)
                etTextPersian.setText(WelcomeSettings.DEFAULT_TEXT_PERSIAN)
                etTextDabire.setText(WelcomeSettings.DEFAULT_TEXT_DABIRE)
                etTextLatin.setText(WelcomeSettings.DEFAULT_TEXT_LATIN)
            }
        }
        col.addView(btnResetTexts, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(activity, 8) })

        // ===================== توضیح جلوه‌ها =====================
        section("✨ جلوه‌ها و افکت‌ها")
        hint(
            "در پیام خوش‌آمدگویی، آیکون برنامه به‌صورت کم‌شفاف حرکت می‌کند. این جلوه‌ها و افکت‌ها " +
                "هر بار به‌صورت تصادفی از میان افکت‌ها و جلوه‌های موجود در خود اپلیکیشن " +
                "(مانند لرزش، پرش، چرخش، ضربان، گلیچ، رنگین‌کمان و فیلترهای رنگی) انتخاب می‌شوند. " +
                "هر سه جمله هم با یک افکت زیرنویسِ تصادفیِ متفاوت (مثل تایپ‌رایتر، کلمه‌به‌کلمه، کارائوکه، " +
                "موج، فنری و …) ظاهر می‌شوند. اگر نمی‌خواهید، افکت را برای هر جمله (یا همهٔ آن‌ها) خاموش کنید."
        )

        fun fxSwitch(label: String, checked: Boolean): SwitchMaterial {
            val sw = SwitchMaterial(activity).apply {
                text = label
                textSize = 13f
                setTextColor(textColor)
                isChecked = checked
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                textDirection = View.TEXT_DIRECTION_RTL
            }
            col.addView(sw, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(activity, 2) })
            return sw
        }
        val swFxAll = fxSwitch("افکت تصادفی روی هر سه جمله", cfg.fxPersian && cfg.fxDabire && cfg.fxLatin)
        val swFxPersian = fxSwitch("   افکت روی جملهٔ عربی / فارسی", cfg.fxPersian)
        val swFxDabire = fxSwitch("   افکت روی جملهٔ دبیرهٔ ایرانی", cfg.fxDabire)
        val swFxLatin = fxSwitch("   افکت روی جملهٔ لاتین / انگلیسی", cfg.fxLatin)

        // هماهنگی کلید «همه» با کلیدهای هر جمله
        var fxSyncing = false
        val lineSwitches = listOf(swFxPersian, swFxDabire, swFxLatin)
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
            btnAppKb.text = (if (appKeyboardOn) "✓ " else "") + "کیبورد اپلیکیشن"
            btnPhoneKb.text = (if (!appKeyboardOn) "✓ " else "") + "کیبورد گوشی"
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
            .setTitle("نام من و خوش‌آمدگویی")
            .setView(root)
            .setPositiveButton("ذخیره", null)
            .setNegativeButton("انصراف", null)
            .setNeutralButton("پیش‌نمایش", null)
            .create()

        /** مقدارهای فرم را می‌خواند و بررسی می‌کند؛ در صورت خطا پیام می‌دهد و null برمی‌گرداند. */
        fun readForm(): WelcomeConfig? {
            fun intOrNull(et: EditText): Int? =
                WelcomeSettings.normalizeDigits(et.text.toString()).toIntOrNull()

            val durRaw = WelcomeSettings.normalizeDigits(etDuration.text.toString())
            val duration = if (durRaw.isEmpty()) WelcomeSettings.DEFAULT_DURATION_SEC else intOrNull(etDuration)
            if (duration == null || duration !in WelcomeSettings.MIN_DURATION_SEC..WelcomeSettings.MAX_DURATION_SEC) {
                etDuration.error = "عددی بین ${WelcomeSettings.MIN_DURATION_SEC} تا ${WelcomeSettings.MAX_DURATION_SEC} وارد کنید"
                etDuration.requestFocus()
                return null
            }

            val repRaw = WelcomeSettings.normalizeDigits(etRepeat.text.toString())
            val repeat = if (repRaw.isEmpty()) 0 else intOrNull(etRepeat)
            if (repeat == null || repeat !in 0..WelcomeSettings.MAX_REPEAT_COUNT) {
                etRepeat.error = "عدد معتبر وارد کنید یا خالی بگذارید (بی‌نهایت)"
                etRepeat.requestFocus()
                return null
            }

            val sizeRaw = WelcomeSettings.normalizeDigits(etSize.text.toString())
            val size = if (sizeRaw.isEmpty()) WelcomeSettings.DEFAULT_FONT_SIZE_SP else intOrNull(etSize)
            if (size == null || size !in WelcomeSettings.MIN_FONT_SIZE_SP..WelcomeSettings.MAX_FONT_SIZE_SP) {
                etSize.error = "عددی بین ${WelcomeSettings.MIN_FONT_SIZE_SP} تا ${WelcomeSettings.MAX_FONT_SIZE_SP} وارد کنید"
                etSize.requestFocus()
                return null
            }

            return WelcomeConfig(
                enabled = switch.isChecked,
                durationSec = duration,
                repeatCount = repeat,
                fontSizeSp = size,
                namePersian = etPersian.text.toString().trim().take(WelcomeSettings.MAX_NAME_LENGTH)
                    .ifBlank { WelcomeSettings.DEFAULT_NAME_PERSIAN },
                nameDabire = etDabire.text.toString().trim().take(WelcomeSettings.MAX_NAME_LENGTH)
                    .ifBlank { WelcomeSettings.DEFAULT_NAME_DABIRE },
                nameLatin = etLatin.text.toString().trim().take(WelcomeSettings.MAX_NAME_LENGTH)
                    .ifBlank { WelcomeSettings.DEFAULT_NAME_LATIN },
                emoji = etEmoji.text.toString().trim().take(WelcomeSettings.MAX_EMOJI_LENGTH),
                textPersian = etTextPersian.text.toString().trim().take(WelcomeSettings.MAX_TEXT_LENGTH)
                    .ifBlank { WelcomeSettings.DEFAULT_TEXT_PERSIAN },
                textDabire = etTextDabire.text.toString().trim().take(WelcomeSettings.MAX_TEXT_LENGTH)
                    .ifBlank { WelcomeSettings.DEFAULT_TEXT_DABIRE },
                textLatin = etTextLatin.text.toString().trim().take(WelcomeSettings.MAX_TEXT_LENGTH)
                    .ifBlank { WelcomeSettings.DEFAULT_TEXT_LATIN },
                fxPersian = swFxPersian.isChecked,
                fxDabire = swFxDabire.isChecked,
                fxLatin = swFxLatin.isChecked
            )
        }

        dialog.setOnShowListener {
            // ذخیره: اگر فرم خطا داشت پنجره بسته نمی‌شود
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val newCfg = readForm() ?: return@setOnClickListener
                WelcomeSettings.save(activity, newCfg)
                Toast.makeText(
                    activity,
                    if (newCfg.enabled) "ذخیره شد؛ پیام خوش‌آمدگویی فعال است."
                    else "ذخیره شد؛ پیام خوش‌آمدگویی غیرفعال است.",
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
