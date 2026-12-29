package com.example.persianfontkeyboard

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Typeface
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner

/**
 * پنجرهٔ «اپلیکیشن سخنگو»: توضیح اینکه چیست و به چه کار می‌آید، وضعیت TalkBack گوشی،
 * تنظیمات اعلام‌ها و میان‌برهای تنظیمات گوشی (روشن‌کردن TalkBack، صدا و سرعت گفتار).
 *
 * @param mainText متن فعلی کادر اصلی را برمی‌گرداند (برای دکمهٔ «خواندن متن کادر اصلی»).
 */
object SpeakingAppDialog {

    private val ABOUT: String get() =
        AppLang.t("«اپلیکیشن سخنگو» از TalkBack (صفحه‌خوان) خودِ گوشی استفاده می‌کند تا هر چیزی که روی صفحه است ", "“Talking app” uses your phone's own TalkBack (screen reader) so that everything on the screen ") +
            AppLang.t("(دکمه‌ها، کلیدهای کیبورد، متن و پیام‌ها) با صدا خوانده شود.\n\n", "(buttons, keyboard keys, text and messages) is read aloud.\n\n") +
            AppLang.t("برنامه موتور صدای جداگانه‌ای ندارد؛ صدا، زبان و سرعت گفتار همان است که در تنظیمات گوشی برای TalkBack گذاشته‌اید.", "The app has no separate voice engine; the voice, language and speech rate are the ones you've set for TalkBack in the phone's settings.")

    private val USES: String get() =
        AppLang.t("کاربرد:\n", "Uses:\n") +
            AppLang.t("• نابینایان و کم‌بینایان می‌توانند بدون دیدن صفحه از برنامه استفاده کنند.\n", "• Blind and low-vision users can use the app without seeing the screen.\n") +
            AppLang.t("• هر کسی می‌تواند متنی را که نوشته بشنود و درستی نوشتن را بسنجد.\n", "• Anyone can hear the text they wrote and check that it's written correctly.\n") +
            AppLang.t("• کلید کیبورد اپلیکیشن با لمس خوانده می‌شود و با دو بار ضربه نوشته می‌شود.", "• A key on the app keyboard is read when touched and typed with a double tap.")

    private val HOW_TO_START: String get() =
        AppLang.t("روشن‌کردن TalkBack:\n", "Turning on TalkBack:\n") +
            AppLang.t("تنظیمات گوشی ← دسترسی‌پذیری (Accessibility) ← TalkBack (در برخی گوشی‌ها «Voice Assistant» یا «Screen reader») ← روشن.\n", "Phone settings → Accessibility → TalkBack (on some phones “Voice Assistant” or “Screen reader”) → On.\n") +
            AppLang.t("برنامه‌ها اجازهٔ روشن‌کردن خودکار TalkBack را ندارند؛ فقط خودِ شما می‌توانید آن را روشن کنید. ", "Apps aren't allowed to turn TalkBack on automatically; only you can turn it on. ") +
            AppLang.t("اگر میان‌بر صفحه‌خوان در گوشی فعال باشد، نگه‌داشتن هم‌زمان هر دو کلید صدا به مدت ۳ ثانیه هم آن را روشن/خاموش می‌کند.", "If the screen-reader shortcut is enabled on your phone, holding both volume keys together for 3 seconds also turns it on/off.")

    private val KEYBOARD_TIP: String get() =
        AppLang.t("نوشتن با کیبورد اپلیکیشن هنگام TalkBack:\n", "Typing with the app keyboard while TalkBack is on:\n") +
            AppLang.t("انگشت را روی کیبورد بکشید تا نام هر کلید خوانده شود، سپس روی کلید دلخواه دو بار ضربه بزنید. ", "Slide your finger over the keyboard to hear each key's name, then double-tap the key you want. ") +
            AppLang.t("برای نویسه‌های دبیره‌های باستانی، نام یونی‌کد نویسه هم خوانده می‌شود. ", "For characters of ancient scripts, the character's Unicode name is read as well. ") +
            AppLang.t("تایپ کشیدنی (Swipe) هنگام روشن بودن TalkBack کار نمی‌کند.", "Swipe typing doesn't work while TalkBack is on.")

    private val GESTURES: String get() =
        AppLang.t("حرکات پایهٔ TalkBack:\n\n", "Basic TalkBack gestures:\n\n") +
            AppLang.t("• یک ضربه: انتخاب و خواندن مورد زیر انگشت\n", "• One tap: select and read the item under your finger\n") +
            AppLang.t("• دو ضربه: فعال‌کردن مورد انتخاب‌شده (مثل لمس معمولی)\n", "• Double tap: activate the selected item (like a normal tap)\n") +
            AppLang.t("• کشیدن انگشت به راست / چپ: رفتن به مورد بعدی / قبلی\n", "• Swipe right / left: go to the next / previous item\n") +
            AppLang.t("• کشیدن دو انگشت به بالا / پایین: اسکرول صفحه\n", "• Two-finger swipe up / down: scroll the screen\n") +
            AppLang.t("• کشیدن انگشت روی صفحه: کاوش و شنیدن موارد زیر انگشت\n\n", "• Sliding your finger on the screen: explore and hear items under your finger\n\n") +
            AppLang.t("برای آموزش کامل و تمرین، از تنظیمات TalkBack گزینهٔ «آموزش TalkBack» را باز کنید.", "For full training and practice, open “TalkBack tutorial” in TalkBack's settings.")

    fun show(
        act: AppCompatActivity,
        stt: com.example.persianfontkeyboard.dictionary.SttDialog,
        box: android.widget.EditText,
        insert: (String) -> Unit,
        mainText: () -> String = { "" }
    ) {
        fun dp(v: Int) = (v * act.resources.displayMetrics.density).toInt()

        val col = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(4))
            layoutDirection = AppLang.layoutDirection
        }

        fun text(t: String, size: Float = 12.5f, bold: Boolean = false, top: Int = 6) = TextView(act).apply {
            this.text = t
            textSize = size
            if (bold) setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(top), 0, dp(2))
            textDirection = AppLang.textDirection
        }

        fun button(label: String, onClick: () -> Unit) = Button(act).apply {
            text = label
            isAllCaps = false
            textSize = 12.5f
            setOnClickListener { onClick() }
        }

        fun toggle(label: String, hint: String, checked: Boolean, onChange: (Boolean) -> Unit): List<View> {
            val sw = SwitchCompat(act).apply {
                text = label
                textSize = 13f
                isChecked = checked
                setOnCheckedChangeListener { _, v -> onChange(v) }
            }
            return listOf(sw, text(hint, 10.5f, top = 0))
        }

        // ── وضعیت ──
        val status = text("", 13f, bold = true, top = 4)
        fun refreshStatus() {
            val names = SpeakingApp.screenReaderNames(act)
            status.text = if (SpeakingApp.isScreenReaderOn(act)) {
                AppLang.t("وضعیت: TalkBack روشن است", "Status: TalkBack is on") + if (names.isNotEmpty()) " (${names.joinToString(AppLang.t("، ", ", "))})" else ""
            } else {
                AppLang.t("وضعیت: TalkBack روشن نیست. برای شنیدن صدا، آن را از تنظیمات گوشی روشن کنید.", "Status: TalkBack is not on. To hear the voice, turn it on in the phone's settings.")
            }
        }
        refreshStatus()
        col.addView(status)

        // ── توضیحات ──
        col.addView(text(ABOUT, top = 4))
        col.addView(text(USES))
        col.addView(text(HOW_TO_START))
        col.addView(text(KEYBOARD_TIP))

        // ── تنظیمات ──
        col.addView(text(AppLang.t("تنظیمات سخنگو", "Talking app settings"), 14f, bold = true, top = 14))

        val options = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }

        toggle(
            AppLang.t("اعلام نتیجهٔ هر کلید کیبورد", "Announce the result of every keyboard key"),
            AppLang.t("پس از هر کلید، «حرف نوشته‌شده»، «حذف شد»، «فاصله» یا «خط جدید» خوانده می‌شود.", "After each key, “letter typed”, “deleted”, “space” or “new line” is read."),
            SpeakingApp.speakKeys(act)
        ) { SpeakingApp.setSpeakKeys(act, it) }.forEach { options.addView(it) }

        toggle(
            AppLang.t("خواندن واژه پس از هر فاصله", "Read the word after each space"),
            AppLang.t("واژه‌ای که تازه نوشته‌اید پس از فاصله یا خط جدید خوانده می‌شود.", "The word you just typed is read after a space or a new line."),
            SpeakingApp.speakWords(act)
        ) { SpeakingApp.setSpeakWords(act, it) }.forEach { options.addView(it) }

        toggle(
            AppLang.t("اعلام نام دبیره هنگام تغییر دبیره", "Announce the script name when changing scripts"),
            AppLang.t("با رفتن به دبیرهٔ بعدی یا قبلی، نام و شمارهٔ آن خوانده می‌شود.", "When you move to the next or previous script, its name and number are read."),
            SpeakingApp.speakScript(act)
        ) { SpeakingApp.setSpeakScript(act, it) }.forEach { options.addView(it) }

        toggle(
            AppLang.t("اعلام نام آیتم منو", "Announce the menu item name"),
            AppLang.t("پس از انتخاب هر آیتم منوی کناری، نام آن خوانده می‌شود.", "After selecting any side-menu item, its name is read."),
            SpeakingApp.speakMenu(act)
        ) { SpeakingApp.setSpeakMenu(act, it) }.forEach { options.addView(it) }

        fun refreshOptions(on: Boolean) {
            options.visibility = if (on) View.VISIBLE else View.GONE
        }

        val master = SwitchCompat(act).apply {
            text = AppLang.t("اعلام‌های اضافهٔ سخنگو در این اپلیکیشن", "Extra talking-app announcements in this app")
            textSize = 14f
            isChecked = SpeakingApp.enabled(act)
        }
        col.addView(master)
        col.addView(text(AppLang.t("با خاموش‌کردن، فقط خواندن عادی TalkBack می‌ماند و اعلام‌های بالا گفته نمی‌شوند.", "When off, only normal TalkBack reading remains and the announcements above aren't spoken."), 10.5f, top = 0))
        col.addView(options)
        refreshOptions(master.isChecked)
        master.setOnCheckedChangeListener { _, on ->
            SpeakingApp.setEnabled(act, on)
            refreshOptions(on)
            Toast.makeText(
                act,
                if (on) AppLang.t("اعلام‌های سخنگو روشن شد", "Talking announcements turned on") else AppLang.t("اعلام‌های سخنگو خاموش شد", "Talking announcements turned off"),
                Toast.LENGTH_SHORT
            ).show()
        }

        // ── گفتن با صدا (موتور تبدیل صدا به متن) ──
        col.addView(text(AppLang.t("گفتن با صدا", "Voice typing"), 14f, bold = true, top = 14))
        toggle(
            AppLang.t("بازخوانی متن دیکته‌شده", "Read back dictated text"),
            AppLang.t("پس از هر دیکته (حتی با کلید میکروفون کیبورد)، TalkBack متن نوشته‌شده را می‌خواند.", "After each dictation (including the keyboard mic key), TalkBack reads what was typed."),
            SpeakingVoice.readBack(act)
        ) { SpeakingVoice.setReadBack(act, it) }.forEach { col.addView(it) }
        col.addView(button(AppLang.t("🎙 بگویید تا بنویسم", "🎙 Speak and I'll write")) {
            SpeechQuick.listen(act, stt) { insert(it) }
        })
        col.addView(button(AppLang.t("🔁 دیکتهٔ پیوسته (برای پایان بگویید «تمام»)", "🔁 Continuous dictation (say “stop” to end)")) {
            SpeakingVoice.dictateContinuously(act, stt, insert)
        })
        col.addView(button(AppLang.t("🗣 فرمان صوتی", "🗣 Voice command")) {
            SpeakingVoice.listenCommand(act, stt, box, insert)
        })
        col.addView(text(SpeakingVoice.help(), 10.5f, top = 0))

        val signature = android.widget.EditText(act).apply {
            hint = AppLang.t("متن امضا (با گفتن «امضا» نوشته می‌شود)", "Signature (say “signature” to insert it)")
            textSize = 12.5f
            setText(SpeakingVoice.signature(act))
        }
        col.addView(signature)
        col.addView(button(AppLang.t("ذخیرهٔ امضا", "Save signature")) {
            SpeakingVoice.setSignature(act, signature.text.toString())
            Toast.makeText(act, AppLang.t("ذخیره شد", "Saved"), Toast.LENGTH_SHORT).show()
        })

        // ── دکمه‌ها ──
        col.addView(text(AppLang.t("ابزارها", "Tools"), 14f, bold = true, top = 14))

        col.addView(button(AppLang.t("آزمایش صدای سخنگو", "Test the talking voice")) {
            if (!SpeakingApp.isScreenReaderOn(act)) {
                Toast.makeText(act, AppLang.t("TalkBack روشن نیست؛ ابتدا آن را از تنظیمات گوشی روشن کنید", "TalkBack isn't on; first turn it on in the phone's settings"), Toast.LENGTH_LONG).show()
            } else {
                SpeakingApp.speak(col, AppLang.t("اپلیکیشن سخنگو آماده است", "The talking app is ready"), force = true)
            }
        })

        col.addView(button(AppLang.t("خواندن متن کادر اصلی", "Read the main box text")) {
            val t = mainText().trim()
            when {
                !SpeakingApp.isScreenReaderOn(act) ->
                    Toast.makeText(act, AppLang.t("TalkBack روشن نیست؛ ابتدا آن را از تنظیمات گوشی روشن کنید", "TalkBack isn't on; first turn it on in the phone's settings"), Toast.LENGTH_LONG).show()
                t.isEmpty() ->
                    SpeakingApp.speak(col, AppLang.t("کادر اصلی خالی است", "The main box is empty"), force = true)
                else ->
                    SpeakingApp.speak(col, if (t.length > 1500) t.take(1500) else t, force = true)
            }
        })

        col.addView(button(AppLang.t("باز کردن تنظیمات دسترسی‌پذیری گوشی (روشن/خاموش‌کردن TalkBack)", "Open the phone's accessibility settings (turn TalkBack on/off)")) {
            openSettings(act, Settings.ACTION_ACCESSIBILITY_SETTINGS)
        })

        col.addView(button(AppLang.t("تنظیمات صدا و سرعت گفتار (تبدیل متن به گفتار)", "Voice and speech rate settings (text-to-speech)")) {
            openSettings(act, "com.android.settings.TTS_SETTINGS", fallback = Settings.ACTION_ACCESSIBILITY_SETTINGS)
        })

        col.addView(button(AppLang.t("راهنمای حرکات TalkBack", "TalkBack gestures guide")) {
            AlertDialog.Builder(act)
                .setTitle(AppLang.t("حرکات پایهٔ TalkBack", "Basic TalkBack gestures"))
                .setMessage(GESTURES)
                .setPositiveButton(AppLang.t("باشه", "OK"), null)
                .showStyled(MenuTarget.SPEAKING_APP)
        })

        // وقتی کاربر از تنظیمات گوشی برمی‌گردد، وضعیت TalkBack دوباره خوانده شود
        val observer = object : DefaultLifecycleObserver {
            override fun onResume(owner: LifecycleOwner) {
                refreshStatus()
            }
        }
        act.lifecycle.addObserver(observer)

        AlertDialog.Builder(act)
            .setTitle(AppLang.t("اپلیکیشن سخنگو (TalkBack)", "Talking app (TalkBack)"))
            .setView(ScrollView(act).apply { addView(col) })
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .setOnDismissListener { act.lifecycle.removeObserver(observer) }
            .showStyled(MenuTarget.SPEAKING_APP)
    }

    private fun openSettings(act: AppCompatActivity, action: String, fallback: String? = null) {
        try {
            act.startActivity(Intent(action))
        } catch (_: ActivityNotFoundException) {
            if (fallback != null) {
                openSettings(act, fallback)
            } else {
                Toast.makeText(act, AppLang.t("این تنظیمات روی گوشی شما پیدا نشد؛ آن را دستی از تنظیمات گوشی باز کنید", "These settings weren't found on your phone; open them manually from the phone's settings"), Toast.LENGTH_LONG).show()
            }
        } catch (_: SecurityException) {
            Toast.makeText(act, AppLang.t("باز کردن این تنظیمات ممکن نشد؛ آن را دستی از تنظیمات گوشی باز کنید", "Couldn't open these settings; open them manually from the phone's settings"), Toast.LENGTH_LONG).show()
        }
    }
}
