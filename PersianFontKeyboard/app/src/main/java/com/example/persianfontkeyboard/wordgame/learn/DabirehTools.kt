package com.example.persianfontkeyboard.wordgame.learn

import com.example.persianfontkeyboard.physical.showPersian
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.text.SpannableString
import android.text.Spanned
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.text.style.ForegroundColorSpan
import android.view.View
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.example.persianfontkeyboard.SpeechQuick

/** فهرست واژه‌های من، واژه‌های حدسی، پشتیبان و تمرین شنیداری. */
object DabirehTools {
    fun show(act: Activity, text: String, refresh: () -> Unit) {
        val items = arrayOf("📖 واژه‌های آشنای من", "🔎 واژه‌های حدسیِ این متن", "💾 پشتیبان‌گیری (خروجی)",
            "📥 بازیابی پشتیبان", "🎧 تمرین شنیداری")
        AlertDialog.Builder(act).setTitle("ابزارهای دبیره").setItems(items) { _, i ->
            when (i) {
                0 -> words(act, refresh)
                1 -> guessed(act, text, refresh)
                2 -> act.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, LearnSettings.backup(act)), "پشتیبان دبیره"))
                3 -> input(act, "متن پشتیبان را بچسبانید", "") {
                    toast(act, if (LearnSettings.restore(act, it)) "بازیابی شد" else "متن پشتیبان درست نیست")
                    refresh()
                }
                else -> listen(act)
            }
        }.showPersian()
    }

    private fun toast(act: Activity, s: String) = Toast.makeText(act, s, Toast.LENGTH_LONG).show()

    private fun input(act: Activity, title: String, value: String, done: (String) -> Unit) {
        val box = EditText(act).apply { setText(value) }
        AlertDialog.Builder(act).setTitle(title).setView(box)
            .setPositiveButton("ذخیره") { _, _ -> done(box.text.toString()) }.setNegativeButton("لغو", null).showPersian()
    }

    private fun words(act: Activity, refresh: () -> Unit) =
        input(act, "هر خط: واژه=دبیره یا واژهٔ اعراب‌دار", LearnSettings.knownText(act)) {
            LearnSettings.setKnownText(act, it)
            refresh()
        }

    /** واژه‌های حدسی رنگی‌اند؛ لمس هر کدام برای اصلاح. */
    private fun guessed(act: Activity, text: String, refresh: () -> Unit) {
        LearnSettings.loadKnown(act)
        val own = LearnSettings.exceptionMap(act)
        val marks = Regex("[\u064B-\u0651]")
        val span = SpannableString(text)
        var count = 0
        lateinit var dialog: AlertDialog
        for (m in Regex("[\u0621-\u0655\u067E\u0686\u0698\u06A9\u06AF\u06CC\u200c]+").findAll(text)) {
            val w = m.value
            if (marks.containsMatchIn(w) || DabirehCore.canonPersian(w) in own ||
                DabirehCore.knownKeys(w, LearnSettings.shenaseRule(act)) != null) continue
            count++
            val click = object : ClickableSpan() {
                override fun onClick(widget: View) {
                    dialog.dismiss()
                    input(act, "اعراب یا دبیرهٔ «$w»", DabirehCore.persianToKeys(w)) {
                        val v = it.trim()
                        if (v.isNotEmpty()) LearnSettings.setKnownText(act, LearnSettings.knownText(act) + "\n" + w + "=" + v)
                        refresh()
                    }
                }
            }
            val end = m.range.last + 1
            span.setSpan(click, m.range.first, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            span.setSpan(ForegroundColorSpan(Color.rgb(230, 120, 0)), m.range.first, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        val view = TextView(act).apply {
            this.text = span; textSize = 18f; setPadding(40, 24, 40, 24)
            movementMethod = LinkMovementMethod.getInstance()
        }
        dialog = AlertDialog.Builder(act).setTitle(if (count == 0) "واژهٔ حدسی نیست" else "برای اصلاح لمس کنید")
            .setView(android.widget.ScrollView(act).apply { addView(view) }).setPositiveButton("بستن", null).showPersian()
    }

    private fun listen(act: Activity, right: Int = 0, total: Int = 0) {
        LearnSettings.loadKnown(act)
        val (word, keys) = DabirehCore.userKnown.entries.randomOrNull()?.toPair() ?: return toast(act, "فهرست واژه‌ها خالی است").let {}
        val box = EditText(act).apply { hint = "به دبیره بنویسید" }
        val d = AlertDialog.Builder(act).setTitle("🎧 $right از $total").setView(box)
            .setPositiveButton("بررسی") { _, _ ->
                val ok = DabirehCore.sameKeys(box.text.toString().trim(), keys)
                toast(act, if (ok) "درست" else "پاسخ: $keys ($word)")
                listen(act, right + if (ok) 1 else 0, total + 1)
            }
            .setNeutralButton("🔊 دوباره", null).setNegativeButton("پایان", null).showPersian()
        // دکمهٔ «دوباره» پنجره را نبندد
        d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener { SpeechQuick.speak(act, word) }
        SpeechQuick.speak(act, word)
    }
}
