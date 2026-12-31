package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.physical.showPersian
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.RatingBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject

/** فرم پیشرفتهٔ «انتقادات و پیشنهادات»: نوع، بخش، امتیاز، موضوع، دیکته، پیش‌نویس و تاریخچه. */
class FeedbackForm(private val act: Activity, private val root: View) {

    private val prefs = act.getSharedPreferences("feedback_prefs", Context.MODE_PRIVATE)
    private val group = root.findViewById<RadioGroup>(R.id.radioFeedbackType)
    private val message = root.findViewById<EditText>(R.id.editFeedbackText)
    private val column = root as LinearLayout

    private val subject = EditText(act).apply {
        hint = AppLang.t("موضوع (اختیاری)", "Subject (optional)")
        maxLines = 1
        inputType = android.text.InputType.TYPE_CLASS_TEXT
    }
    private val area = Spinner(act)
    private val rating = RatingBar(act).apply {
        numStars = 5
        stepSize = 1f
        contentDescription = AppLang.t("امتیاز شما به برنامه", "Your rating of the app")
    }
    private val deviceInfo = CheckBox(act).apply {
        text = AppLang.t("افزودن مشخصات گوشی و نسخهٔ برنامه", "Include phone and app version info")
        isChecked = true
    }
    private val counter = TextView(act).apply { textSize = 11f }

    private val attachments = FeedbackAttachments(act)

    init {
        listOf(
            AppLang.t("درخواست قابلیت تازه", "Feature request"),
            AppLang.t("پرسش", "Question"),
            AppLang.t("قدردانی", "Thanks")
        ).forEach { label ->
            group.addView(RadioButton(act).apply { id = View.generateViewId(); text = label })
        }

        area.adapter = ArrayAdapter(act, android.R.layout.simple_spinner_dropdown_item, listOf(
            AppLang.t("کل برنامه", "Whole app"),
            AppLang.t("کیبورد", "Keyboard"),
            AppLang.t("تبدیل دبیره و فونت", "Script converter and fonts"),
            AppLang.t("گفتار و صدا به متن", "Speech and speech to text"),
            AppLang.t("سخنگو (TalkBack)", "TalkBack"),
            AppLang.t("فرهنگ واژگان", "Dictionary"),
            AppLang.t("دیگر", "Other")
        ))
        area.contentDescription = AppLang.t("بخش برنامه", "App section")

        var at = column.indexOfChild(group) + 1
        column.addView(label(AppLang.t("مربوط به کدام بخش؟", "Which section?")), at++)
        column.addView(area, at++)
        column.addView(label(AppLang.t("امتیاز (اختیاری)", "Rating (optional)")), at++)
        column.addView(rating, at++, LinearLayout.LayoutParams(-2, -2))
        column.addView(subject, at)

        column.addView(counter)
        column.addView(button(AppLang.t("🎙 گفتن پیام با صدا", "🎙 Dictate the message")) {
            SpeechQuick.listen(act, ownScript = false) { spoken ->
                val start = message.selectionStart.coerceAtLeast(0)
                message.text.insert(start, "$spoken ")
            }
        })
        column.addView(button(AppLang.t("🔊 شنیدن پیام", "🔊 Hear the message")) {
            SpeechQuick.speak(act, message.text.toString())
        })
        attachments.addTo(column)
        column.addView(deviceInfo)
        column.addView(button(AppLang.t("📋 رونوشت پیام", "📋 Copy the message")) {
            if (ready()) copy(compose())
        })
        column.addView(button(AppLang.t("📤 ارسال با برنامه‌های دیگر", "📤 Send with another app")) {
            if (ready()) {
                val send = attachments.intent()
                    .putExtra(Intent.EXTRA_SUBJECT, title())
                    .putExtra(Intent.EXTRA_TEXT, compose())
                act.startActivity(Intent.createChooser(send, title()))
                remember()
            }
        })
        column.addView(button(AppLang.t("🕘 پیام‌های پیشین", "🕘 Previous messages")) { showHistory() })

        // پیش‌نویس
        message.setText(prefs.getString("draft", ""))
        subject.setText(prefs.getString("draft_subject", ""))
        watch(message) { prefs.edit().putString("draft", it).apply(); count(it) }
        watch(subject) { prefs.edit().putString("draft_subject", it).apply() }
        count(message.text.toString())
    }

    private fun label(t: String) = TextView(act).apply { text = t; textSize = 13f }

    private fun button(t: String, onClick: () -> Unit) = Button(act).apply {
        text = t
        isAllCaps = false
        setOnClickListener { onClick() }
    }

    private fun watch(box: EditText, onChange: (String) -> Unit) {
        box.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable?) = onChange(s?.toString().orEmpty())
        })
    }

    private fun count(t: String) {
        counter.text = AppLang.t("${t.length} نویسه", "${t.length} characters")
    }

    private fun typeLabel(): String =
        group.findViewById<RadioButton>(group.checkedRadioButtonId)?.text?.toString()
            ?: AppLang.t("سایر", "Other")

    private fun title(): String {
        val s = subject.text.toString().trim()
        val base = AppLang.t("بازخورد دبیره ایرانی - ${typeLabel()}", "Iranian Script feedback - ${typeLabel()}")
        return if (s.isEmpty()) base else "$base: $s"
    }

    private fun compose(): String = buildString {
        append(message.text.toString().trim())
        append("\n\n—\n")
        append(AppLang.t("بخش: ", "Section: ")).append(area.selectedItem)
        if (rating.rating > 0f) append("\n").append(AppLang.t("امتیاز: ", "Rating: ")).append(rating.rating.toInt()).append("/5")
        if (deviceInfo.isChecked) {
            val version = runCatching { act.packageManager.getPackageInfo(act.packageName, 0).versionName }.getOrNull().orEmpty()
            append("\nApp ").append(version).append(" | Android ").append(Build.VERSION.RELEASE)
            append(" | ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
        }
    }

    private fun ready(): Boolean {
        if (message.text.isNotBlank()) return true
        message.error = AppLang.t("لطفاً متن پیام را وارد کنید", "Please enter the message text")
        message.requestFocus()
        return false
    }

    private fun copy(t: String) {
        val clip = act.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clip.setPrimaryClip(ClipData.newPlainText("feedback", t))
        Toast.makeText(act, AppLang.t("رونوشت شد", "Copied"), Toast.LENGTH_SHORT).show()
    }

    private fun history(): JSONArray = runCatching { JSONArray(prefs.getString("history", "[]")) }.getOrDefault(JSONArray())

    /** پیام را در تاریخچه (۲۰ مورد آخر) نگه می‌دارد و پیش‌نویس را پاک می‌کند. */
    private fun remember() {
        val old = history()
        val next = JSONArray().put(JSONObject().put("t", title()).put("b", message.text.toString().trim()))
        for (i in 0 until minOf(old.length(), 19)) next.put(old.get(i))
        prefs.edit().putString("history", next.toString()).apply()
        message.setText("")
        subject.setText("")
    }

    private fun showHistory() {
        val items = history()
        if (items.length() == 0) {
            Toast.makeText(act, AppLang.t("هنوز پیامی نیست", "No messages yet"), Toast.LENGTH_SHORT).show()
            return
        }
        val titles = Array(items.length()) { i ->
            val o = items.getJSONObject(i)
            "${o.optString("t")}\n${o.optString("b").take(60)}"
        }
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("پیام‌های پیشین (برای استفادهٔ دوباره بزنید)", "Previous messages (tap to reuse)"))
            .setItems(titles) { _, i -> message.setText(items.getJSONObject(i).optString("b")) }
            .setNeutralButton(AppLang.t("پاک کردن تاریخچه", "Clear history")) { _, _ -> prefs.edit().remove("history").apply() }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showPersian()
    }

    /** ارسال ایمیل؛ اگر برنامهٔ ایمیل نباشد false برمی‌گرداند و متن از دست نمی‌رود. */
    fun sendEmail(address: String): Boolean {
        if (!ready()) return false
        val mailto = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
        val intent = (if (attachments.isEmpty()) mailto else attachments.intent().apply { selector = mailto })
            .putExtra(Intent.EXTRA_EMAIL, arrayOf(address))
            .putExtra(Intent.EXTRA_SUBJECT, title())
            .putExtra(Intent.EXTRA_TEXT, compose())
        return try {
            act.startActivity(intent)
            remember()
            true
        } catch (_: android.content.ActivityNotFoundException) {
            Toast.makeText(act, AppLang.t("برنامهٔ ایمیل پیدا نشد؛ از «رونوشت» یا «ارسال با برنامه‌های دیگر» استفاده کنید",
                "No email app found; use Copy or Send with another app"), Toast.LENGTH_LONG).show()
            false
        }
    }
}
