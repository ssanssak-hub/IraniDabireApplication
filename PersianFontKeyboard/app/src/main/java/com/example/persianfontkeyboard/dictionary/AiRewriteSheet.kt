package com.example.persianfontkeyboard.dictionary

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.TextColorManager
import com.example.persianfontkeyboard.ThemeManager
import com.example.persianfontkeyboard.assistant.AiModelUi
import com.example.persianfontkeyboard.assistant.AiOnline
import com.example.persianfontkeyboard.assistant.AiRuntime
import com.example.persianfontkeyboard.assistant.ChatLogic
import com.example.persianfontkeyboard.assistant.ChatSettings
import com.example.persianfontkeyboard.assistant.Markdown
import com.example.persianfontkeyboard.assistant.StarStore
import com.example.persianfontkeyboard.showStyled
import com.example.persianfontkeyboard.translate.TranslateDetect
import com.example.persianfontkeyboard.translate.TranslateEngine
import com.example.persianfontkeyboard.translate.TranslateLangs
import com.example.persianfontkeyboard.translate.TranslateSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/** دستور دادن به همان هوش مصنوعی و تنظیمات دکمهٔ ✨ صفحهٔ اصلی. */
object RewriteAi {
    fun ready(act: AppCompatActivity): Boolean {
        if (AiOnline.ready(act)) return true
        Toast.makeText(act, AppLang.t("اول هوش مصنوعی را تنظیم کنید.", "Set up the AI first."), Toast.LENGTH_LONG).show()
        AiModelUi.show(act)
        return false
    }

    /** [onDone]: متن نهایی، یا null و پیام خطا. بازگشتی: پرچم لغو. */
    fun run(act: Activity, order: String, text: String, onPart: (String) -> Unit, onDone: (String?, String?) -> Unit): AtomicBoolean {
        val app = act.applicationContext
        val stopped = AtomicBoolean(false)
        val limit = ChatSettings.int(app, "starTimeout", 60) * 1000L
        AiRuntime.executor.execute {
            val end = System.currentTimeMillis() + limit
            var last = 0L
            val result = runCatching {
                val raw = AiOnline.ask(app, ChatLogic.SYSTEM + ChatSettings.system(app), "$order\nفقط متن نهایی را بده، بدون توضیح:\n$text",
                    { stopped.get() || System.currentTimeMillis() > end }, { part ->
                        val now = System.currentTimeMillis()
                        if (now - last >= 150) {
                            last = now
                            val t = ChatLogic.clean(part)
                            act.runOnUiThread { if (!stopped.get()) onPart(t) }
                        }
                    })
                Markdown.parse(ChatLogic.clean(raw)).text.trim()
            }
            act.runOnUiThread {
                if (stopped.get() || act.isFinishing || act.isDestroyed) return@runOnUiThread
                val out = result.getOrNull().orEmpty()
                if (out.isEmpty()) onDone(null, result.exceptionOrNull()?.message ?: AppLang.t("پاسخی نیامد.", "No answer.")) else onDone(out, null)
            }
        }
        return stopped
    }
}

/** «ویرایشگر هوشمند» مثل تلگرام: ترجمه (موتور ترجمه) / سبک / اصلاح (هوش مصنوعی ✨). */
object AiRewriteSheet {
    private val STYLES = listOf(
        "📜 کهن" to "این متن را به نثر ادبی و کهن فارسی بازنویسی کن.",
        "🤝 رسمی" to "این متن را رسمی و مؤدبانه بازنویسی کن.",
        "🗿 آرام" to "این متن را آرام، متین و ساده بازنویسی کن.",
        "💼 اداری" to "این متن را به لحن اداری و کاری بازنویسی کن.",
        "🎯 کوتاه" to "این متن را تا جای ممکن کوتاه کن، بدون تغییر معنا.",
        "🪓 حماسی" to "این متن را با لحن حماسی شاهنامه‌ای بازنویسی کن.",
        "😊 صمیمی" to "این متن را صمیمی و خودمانی بازنویسی کن.",
        "✍️ شاعرانه" to "این متن را شاعرانه بازنویسی کن.",
        "🇮🇷 پارسی سره" to "این متن را به پارسی سره (بدون واژهٔ بیگانه) بازنویسی کن."
    )
    private val FIXES = listOf(
        "✅ املا و نگارش" to "غلط‌های املایی، دستوری و نشانه‌گذاری این متن را درست کن و معنا و لحن را تغییر نده.",
        "␣ نیم‌فاصله" to "فقط نیم‌فاصله‌ها و فاصله‌گذاری این متن را درست کن.",
        "💡 روان‌تر" to "این متن را روان‌تر و خواناتر کن."
    )
    private val LANGS = listOf("fa", "en", "ar", "tr", "fr", "de", "es", "ru", "zh")

    fun show(act: AppCompatActivity, original: String, place: String, onApply: (String) -> Unit, onSend: (String) -> Unit) {
        if (original.isBlank()) {
            Toast.makeText(act, AppLang.t("اول متن پیام را بنویسید.", "Write the message first."), Toast.LENGTH_SHORT).show()
            return
        }
        val d = act.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val textCol = TextColorManager.getColor(act)
        val accent = ThemeManager.themeColor(act, R.attr.appAccent)
        val surface = ThemeManager.themeColor(act, R.attr.appSurface)
        val back = ThemeManager.themeColor(act, R.attr.appBackground)
        fun round(fill: Int, r: Int, stroke: Int = 0) = GradientDrawable().apply {
            setColor(fill); cornerRadius = dp(r).toFloat()
            if (stroke != 0) setStroke(dp(1), stroke)
        }
        fun tv(t: String, size: Float = 14f) = TextView(act).apply {
            text = t; textSize = size; setTextColor(textCol); textDirection = View.TEXT_DIRECTION_FIRST_STRONG
        }

        val dlg = Dialog(act, android.R.style.Theme_Translucent_NoTitleBar)
        var running: AtomicBoolean? = null
        var runId = 0
        var result = ""
        var lastRun: (() -> Unit)? = null

        val output = tv("", 15f).apply { setTextIsSelectable(true); setPadding(0, dp(6), 0, dp(6)) }
        val chips = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        val emojify = CheckBox(act).apply {
            text = AppLang.t("همراه ایموجی", "emojify"); setTextColor(textCol)
        }
        val applyBtn = tv(AppLang.t("اعمال", "Apply"), 16f).apply {
            gravity = Gravity.CENTER
            setTextColor(ThemeManager.themeColor(act, R.attr.appOnAccent))
            background = round(accent, 24)
        }
        val sendBtn = SendIconButton.create(act)
        fun setResult(t: String, ready: Boolean) {
            result = if (ready) t else ""
            output.text = t
            applyBtn.alpha = if (ready) 1f else 0.4f
            sendBtn.alpha = if (ready) 1f else 0.4f
        }
        setResult(AppLang.t("یک گزینه را انتخاب کنید.", "Pick an option."), false)
        val waiting = AppLang.t("⏳ در حال آماده‌سازی…", "⏳ Working…")

        fun ai(order: String) {
            if (!RewriteAi.ready(act)) return
            running?.set(true)
            val id = ++runId
            setResult(waiting, false)
            val full = if (emojify.isChecked) "$order و ایموجی‌های مناسب اضافه کن." else order
            running = RewriteAi.run(act, full, original, { p -> if (id == runId) setResult(p, false) }) { out, err ->
                if (id == runId) setResult(out ?: ("⚠️ " + err), out != null)
            }
        }
        fun translate(to: String) {
            running?.set(true)
            val id = ++runId
            setResult(waiting, false)
            act.lifecycleScope.launch {
                try {
                    val from = TranslateDetect.detect(act, original)
                    val r = TranslateEngine.translate(act, original, from, to)
                    if (id == runId) setResult(r.text, r.text.isNotBlank())
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Throwable) {
                    if (id == runId) setResult("⚠️ " + (e.message ?: ""), false)
                }
            }
        }
        fun chip(label: String, action: () -> Unit) {
            chips.addView(tv(label, 13f).apply {
                setPadding(dp(12), dp(8), dp(12), dp(8))
                background = round(back, 14)
                setOnClickListener {
                    for (i in 0 until chips.childCount) chips.getChildAt(i).background = round(back, 14)
                    background = round(back, 14, accent)
                    lastRun = action
                    action()
                }
            }, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(6) })
        }

        val tabs = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; background = round(back, 22) }
        val tabViews = ArrayList<TextView>()
        fun select(tab: Int) {
            running?.set(true)
            runId++
            lastRun = null
            tabViews.forEachIndexed { i, v -> v.background = if (i == tab) round((accent and 0x00FFFFFF) or 0x33000000, 22) else null }
            chips.removeAllViews()
            emojify.visibility = if (tab == 1) View.VISIBLE else View.GONE
            setResult(AppLang.t("یک گزینه را انتخاب کنید.", "Pick an option."), false)
            when (tab) {
                0 -> {
                    val preferred = TranslateSettings.toFor(act, place)
                    for (code in (listOf(preferred) + LANGS).distinct()) chip(TranslateLangs.nameOf(code)) { translate(code) }
                }
                1 -> {
                    chip("➕ " + AppLang.t("ساخت", "Create")) {
                        val input = EditText(act).apply { hint = AppLang.t("مثلاً: مثل یک گوینده خبر بنویس", "e.g. write it like a news anchor") }
                        AlertDialog.Builder(act).setView(input)
                            .setPositiveButton(AppLang.t("انجام", "Run")) { _, _ ->
                                val o = input.text.toString().trim()
                                if (o.isNotEmpty()) ai(o)
                            }
                            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showStyled()
                    }
                    STYLES.forEach { (n, o) -> chip(n) { ai(o) } }
                    StarStore.commands(act).forEach { (n, o) -> chip("⭐ $n") { ai(o) } }
                }
                else -> FIXES.forEach { (n, o) -> chip(n) { ai(o) } }
            }
        }
        listOf("🌐 " + AppLang.t("ترجمه", "Translate"), "✨ " + AppLang.t("سبک", "Style"), "🔍 " + AppLang.t("اصلاح", "Fix"))
            .forEachIndexed { i, name ->
                val v = tv(name).apply {
                    gravity = Gravity.CENTER
                    setPadding(0, dp(10), 0, dp(10))
                    setOnClickListener { select(i) }
                }
                tabViews.add(v)
                tabs.addView(v, LinearLayout.LayoutParams(0, -2, 1f))
            }
        emojify.setOnCheckedChangeListener { _, _ -> lastRun?.invoke() }

        val card = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = round(surface, 20)
            setPadding(dp(14), dp(12), dp(14), dp(14))
            isClickable = true
        }
        val head = LinearLayout(act).apply { gravity = Gravity.CENTER_VERTICAL }
        head.addView(tv(AppLang.t("✨ ویرایشگر هوشمند", "✨ AI Editor"), 18f), LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(tv("✕", 18f).apply { setPadding(dp(10), dp(4), dp(10), dp(4)); setOnClickListener { dlg.dismiss() } })
        card.addView(head)
        card.addView(tabs, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        card.addView(HorizontalScrollView(act).apply { isHorizontalScrollBarEnabled = false; addView(chips) },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        val texts = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(tv(AppLang.t("متن اصلی", "Original"), 12f).apply { setTextColor(accent) })
        texts.addView(tv(original, 14f))
        texts.addView(tv(AppLang.t("نتیجه", "Result"), 12f).apply { setTextColor(accent); setPadding(0, dp(8), 0, 0) })
        texts.addView(output)
        card.addView(ScrollView(act).apply { addView(texts) }, LinearLayout.LayoutParams(-1, dp(180)).apply { topMargin = dp(10) })
        card.addView(emojify)
        val bottom = LinearLayout(act).apply { gravity = Gravity.CENTER_VERTICAL }
        bottom.addView(applyBtn, LinearLayout.LayoutParams(0, dp(46), 1f).apply { marginEnd = dp(8) })
        bottom.addView(sendBtn, LinearLayout.LayoutParams(dp(46), dp(46)))
        card.addView(bottom, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        applyBtn.setOnClickListener { if (result.isNotEmpty()) { val r = result; dlg.dismiss(); onApply(r) } }
        sendBtn.setOnClickListener { if (result.isNotEmpty()) { val r = result; dlg.dismiss(); onSend(r) } }

        val root = FrameLayout(act).apply { setBackgroundColor(0x88000000.toInt()); setOnClickListener { dlg.dismiss() } }
        root.addView(card, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        dlg.setContentView(root)
        dlg.window?.apply {
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        dlg.setOnDismissListener { runId++; running?.set(true) }
        select(1)
        dlg.show()
    }
}
