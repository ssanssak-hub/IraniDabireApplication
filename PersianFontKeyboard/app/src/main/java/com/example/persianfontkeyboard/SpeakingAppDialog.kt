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

    private const val ABOUT =
        "«اپلیکیشن سخنگو» از TalkBack (صفحه‌خوان) خودِ گوشی استفاده می‌کند تا هر چیزی که روی صفحه است " +
            "(دکمه‌ها، کلیدهای کیبورد، متن و پیام‌ها) با صدا خوانده شود.\n\n" +
            "برنامه موتور صدای جداگانه‌ای ندارد؛ صدا، زبان و سرعت گفتار همان است که در تنظیمات گوشی برای TalkBack گذاشته‌اید."

    private const val USES =
        "کاربرد:\n" +
            "• نابینایان و کم‌بینایان می‌توانند بدون دیدن صفحه از برنامه استفاده کنند.\n" +
            "• هر کسی می‌تواند متنی را که نوشته بشنود و درستی نوشتن را بسنجد.\n" +
            "• کلید کیبورد اپلیکیشن با لمس خوانده می‌شود و با دو بار ضربه نوشته می‌شود."

    private const val HOW_TO_START =
        "روشن‌کردن TalkBack:\n" +
            "تنظیمات گوشی ← دسترسی‌پذیری (Accessibility) ← TalkBack (در برخی گوشی‌ها «Voice Assistant» یا «Screen reader») ← روشن.\n" +
            "برنامه‌ها اجازهٔ روشن‌کردن خودکار TalkBack را ندارند؛ فقط خودِ شما می‌توانید آن را روشن کنید. " +
            "اگر میان‌بر صفحه‌خوان در گوشی فعال باشد، نگه‌داشتن هم‌زمان هر دو کلید صدا به مدت ۳ ثانیه هم آن را روشن/خاموش می‌کند."

    private const val KEYBOARD_TIP =
        "نوشتن با کیبورد اپلیکیشن هنگام TalkBack:\n" +
            "انگشت را روی کیبورد بکشید تا نام هر کلید خوانده شود، سپس روی کلید دلخواه دو بار ضربه بزنید. " +
            "برای نویسه‌های دبیره‌های باستانی، نام یونی‌کد نویسه هم خوانده می‌شود. " +
            "تایپ کشیدنی (Swipe) هنگام روشن بودن TalkBack کار نمی‌کند."

    private const val GESTURES =
        "حرکات پایهٔ TalkBack:\n\n" +
            "• یک ضربه: انتخاب و خواندن مورد زیر انگشت\n" +
            "• دو ضربه: فعال‌کردن مورد انتخاب‌شده (مثل لمس معمولی)\n" +
            "• کشیدن انگشت به راست / چپ: رفتن به مورد بعدی / قبلی\n" +
            "• کشیدن دو انگشت به بالا / پایین: اسکرول صفحه\n" +
            "• کشیدن انگشت روی صفحه: کاوش و شنیدن موارد زیر انگشت\n\n" +
            "برای آموزش کامل و تمرین، از تنظیمات TalkBack گزینهٔ «آموزش TalkBack» را باز کنید."

    fun show(act: AppCompatActivity, mainText: () -> String = { "" }) {
        fun dp(v: Int) = (v * act.resources.displayMetrics.density).toInt()

        val col = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(4))
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

        fun text(t: String, size: Float = 12.5f, bold: Boolean = false, top: Int = 6) = TextView(act).apply {
            this.text = t
            textSize = size
            if (bold) setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(top), 0, dp(2))
            textDirection = View.TEXT_DIRECTION_RTL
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
                "وضعیت: TalkBack روشن است" + if (names.isNotEmpty()) " (${names.joinToString("، ")})" else ""
            } else {
                "وضعیت: TalkBack روشن نیست. برای شنیدن صدا، آن را از تنظیمات گوشی روشن کنید."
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
        col.addView(text("تنظیمات سخنگو", 14f, bold = true, top = 14))

        val options = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }

        toggle(
            "اعلام نتیجهٔ هر کلید کیبورد",
            "پس از هر کلید، «حرف نوشته‌شده»، «حذف شد»، «فاصله» یا «خط جدید» خوانده می‌شود.",
            SpeakingApp.speakKeys(act)
        ) { SpeakingApp.setSpeakKeys(act, it) }.forEach { options.addView(it) }

        toggle(
            "خواندن واژه پس از هر فاصله",
            "واژه‌ای که تازه نوشته‌اید پس از فاصله یا خط جدید خوانده می‌شود.",
            SpeakingApp.speakWords(act)
        ) { SpeakingApp.setSpeakWords(act, it) }.forEach { options.addView(it) }

        toggle(
            "اعلام نام دبیره هنگام تغییر دبیره",
            "با رفتن به دبیرهٔ بعدی یا قبلی، نام و شمارهٔ آن خوانده می‌شود.",
            SpeakingApp.speakScript(act)
        ) { SpeakingApp.setSpeakScript(act, it) }.forEach { options.addView(it) }

        toggle(
            "اعلام نام آیتم منو",
            "پس از انتخاب هر آیتم منوی کناری، نام آن خوانده می‌شود.",
            SpeakingApp.speakMenu(act)
        ) { SpeakingApp.setSpeakMenu(act, it) }.forEach { options.addView(it) }

        fun refreshOptions(on: Boolean) {
            options.visibility = if (on) View.VISIBLE else View.GONE
        }

        val master = SwitchCompat(act).apply {
            text = "اعلام‌های اضافهٔ سخنگو در این اپلیکیشن"
            textSize = 14f
            isChecked = SpeakingApp.enabled(act)
        }
        col.addView(master)
        col.addView(text("با خاموش‌کردن، فقط خواندن عادی TalkBack می‌ماند و اعلام‌های بالا گفته نمی‌شوند.", 10.5f, top = 0))
        col.addView(options)
        refreshOptions(master.isChecked)
        master.setOnCheckedChangeListener { _, on ->
            SpeakingApp.setEnabled(act, on)
            refreshOptions(on)
            Toast.makeText(
                act,
                if (on) "اعلام‌های سخنگو روشن شد" else "اعلام‌های سخنگو خاموش شد",
                Toast.LENGTH_SHORT
            ).show()
        }

        // ── دکمه‌ها ──
        col.addView(text("ابزارها", 14f, bold = true, top = 14))

        col.addView(button("آزمایش صدای سخنگو") {
            if (!SpeakingApp.isScreenReaderOn(act)) {
                Toast.makeText(act, "TalkBack روشن نیست؛ ابتدا آن را از تنظیمات گوشی روشن کنید", Toast.LENGTH_LONG).show()
            } else {
                SpeakingApp.speak(col, "اپلیکیشن سخنگو آماده است", force = true)
            }
        })

        col.addView(button("خواندن متن کادر اصلی") {
            val t = mainText().trim()
            when {
                !SpeakingApp.isScreenReaderOn(act) ->
                    Toast.makeText(act, "TalkBack روشن نیست؛ ابتدا آن را از تنظیمات گوشی روشن کنید", Toast.LENGTH_LONG).show()
                t.isEmpty() ->
                    SpeakingApp.speak(col, "کادر اصلی خالی است", force = true)
                else ->
                    SpeakingApp.speak(col, if (t.length > 1500) t.take(1500) else t, force = true)
            }
        })

        col.addView(button("باز کردن تنظیمات دسترسی‌پذیری گوشی (روشن/خاموش‌کردن TalkBack)") {
            openSettings(act, Settings.ACTION_ACCESSIBILITY_SETTINGS)
        })

        col.addView(button("تنظیمات صدا و سرعت گفتار (تبدیل متن به گفتار)") {
            openSettings(act, "com.android.settings.TTS_SETTINGS", fallback = Settings.ACTION_ACCESSIBILITY_SETTINGS)
        })

        col.addView(button("راهنمای حرکات TalkBack") {
            AlertDialog.Builder(act)
                .setTitle("حرکات پایهٔ TalkBack")
                .setMessage(GESTURES)
                .setPositiveButton("باشه", null)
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
            .setTitle("اپلیکیشن سخنگو (TalkBack)")
            .setView(ScrollView(act).apply { addView(col) })
            .setPositiveButton("بستن", null)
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
                Toast.makeText(act, "این تنظیمات روی گوشی شما پیدا نشد؛ آن را دستی از تنظیمات گوشی باز کنید", Toast.LENGTH_LONG).show()
            }
        } catch (_: SecurityException) {
            Toast.makeText(act, "باز کردن این تنظیمات ممکن نشد؛ آن را دستی از تنظیمات گوشی باز کنید", Toast.LENGTH_LONG).show()
        }
    }
}
