package com.example.persianfontkeyboard

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.graphics.ColorUtils
import com.google.android.material.color.MaterialColors
import java.net.HttpURLConnection
import java.net.URL

/** «پیشنهاد سرآشپز و پیش‌گفتار»: از README.md مخزن (همراه APK؛ با اینترنت خودکار تازه می‌شود). */
object ReadmeIntro {
    private const val BASE = "https://raw.githubusercontent.com/ssanssak-hub/IraniDabireApplication/main/"
    private const val PREFS = "readme_intro"
    private val file get() = AppLang.t("README.md", "README.en.md")
    private val asset get() = AppLang.t("release-notes/APP_README.md", "release-notes/APP_README_EN.md")

    val title: String get() = AppLang.t("👨‍🍳 پیشنهاد سرآشپز و پیش‌گفتار", "👨‍🍳 Chef's pick & foreword")

    private fun local(a: Activity): String =
        a.getSharedPreferences(PREFS, Activity.MODE_PRIVATE).getString(file, null) ?: runCatching {
            a.assets.open(asset).bufferedReader().use { it.readText() }
        }.getOrDefault("")

    private fun chefHash(md: String) = md.lines()
        .filter { "پیشنهاد سرآشپز" in it || "Chef's pick:" in it }.joinToString().hashCode()

    /** عنوان دکمه؛ 🔴 یعنی پیشنهاد سرآشپز تازه شده و هنوز دیده نشده است. */
    fun buttonLabel(a: Activity): String {
        val seen = a.getSharedPreferences(PREFS, Activity.MODE_PRIVATE).getInt("seen_$file", 0)
        return if (chefHash(local(a)) != seen) "$title 🔴" else title
    }

    private class Card(val icon: String, val title: String, val body: String, val accent: Int)

    fun show(activity: Activity) {
        val prefs = activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE)
        val local = local(activity)
        val name = file
        prefs.edit().putInt("seen_$name", chefHash(local)).apply()

        val list = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val p = dp(activity, 16)
            setPadding(p, p, p, p)
        }
        render(activity, list, local)
        val scroll = ScrollView(activity).apply {
            addView(list)
            background = GradientDrawable().apply {
                setColor(MaterialColors.getColor(activity, com.google.android.material.R.attr.colorSurface, Color.WHITE))
                cornerRadius = dp(activity, 24).toFloat()
            }
            clipToOutline = true
        }
        val dialog = AlertDialog.Builder(activity).setView(scroll)
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .setOnDismissListener { SpeechQuick.stop() }
            .create()
        MainMenuApply.show(dialog, MenuTarget.CHANGELOG)

        Thread {
            val fresh = runCatching {
                val c = URL(BASE + name).openConnection() as HttpURLConnection
                c.connectTimeout = 8000
                c.readTimeout = 8000
                try {
                    if (c.responseCode == 200) c.inputStream.bufferedReader().use { it.readText() } else null
                } finally { c.disconnect() }
            }.getOrNull()
            if (fresh.isNullOrBlank()) return@Thread
            prefs.edit().putString(name, fresh).apply()
            if (fresh != local) list.post {
                if (dialog.isShowing) {
                    prefs.edit().putInt("seen_$name", chefHash(fresh)).apply()
                    render(activity, list, fresh)
                }
            }
        }.start()
    }

    private fun render(a: Activity, list: LinearLayout, md: String) {
        list.removeAllViews()
        val chef = mutableListOf<Card>()
        val foreword = mutableListOf<Card>()
        val features = mutableListOf<String>()
        val links = mutableListOf<Pair<String, String>>()
        var section = ""
        md.lines().forEach { raw ->
            if (raw.startsWith("## ")) { section = raw; return@forEach }
            val line = raw.trim().trimStart('#', ' ').replace("**", "").replace("`", "")
            val link = Regex("^(.{2,30}?):\\s*(https?://\\S+)$").find(line)
            fun add(icon: String, t: String, color: Int) =
                foreword.add(Card(icon, t, line.substringAfter(':').trim(), color))
            when {
                line.isBlank() || section.contains("ساختار") || section.contains("ساخت برنامه") -> Unit
                link != null -> links.add(link.groupValues[1] to link.groupValues[2])
                line.startsWith("پیشنهاد سرآشپز") || line.startsWith("Chef's pick:") -> line.substringAfter(':')
                    .split(Regex("[،.;]\\s*(?=برای |for )")).map { it.trim(' ', '.') }.filter { it.isNotEmpty() }
                    .forEach { tip ->
                        val (icon, name) = when {
                            "ترجمه" in tip || tip.contains("translat", true) -> "🌐" to AppLang.t("ترجمه", "Translation")
                            "صدا به متن" in tip || tip.contains("speech to text", true) -> "🎙" to AppLang.t("صدا به متن", "Speech to text")
                            "گفتار" in tip || tip.contains("speech engine", true) -> "🗣" to AppLang.t("گفتار", "Speech")
                            "هوش مصنوعی" in tip || tip.contains("for AI", true) -> "✨" to AppLang.t("هوش مصنوعی", "AI")
                            "فونت" in tip || tip.contains("font", true) -> "🔤" to AppLang.t("فونت", "Font")
                            else -> "🍽" to AppLang.t("نکته", "Tip")
                        }
                        chef.add(Card(icon, name, tip, 0xFFE69500.toInt()))
                    }
                (section.contains("امکانات") || section.contains("Features")) && line.startsWith("- ") -> features.add(line.removePrefix("- "))
                section.isNotEmpty() -> Unit
                line.startsWith("نکته") || line.startsWith("Note:") -> add("📌", AppLang.t("نکتهٔ سازنده", "Maker's note"), 0xFF1E88E5.toInt())
                line.startsWith("شفافیت") || line.startsWith("Transparency:") -> add("🔎", AppLang.t("شفافیت", "Transparency"), 0xFF00897B.toInt())
                line.startsWith("هشدار") || line.startsWith("Warning:") -> add("⚠️", AppLang.t("هشدار", "Warning"), 0xFFE53935.toInt())
                line.startsWith("دعوت") || line.startsWith("Collaboration:") -> add("🤝", AppLang.t("دعوت به همکاری", "Join us"), 0xFF43A047.toInt())
                line.startsWith("این اپلیکیشن هیچ") -> foreword.add(Card("🔒", "حریم خصوصی", line, 0xFF6D4C9F.toInt()))
                line.startsWith("Privacy:") -> add("🔒", "Privacy", 0xFF6D4C9F.toInt())
                line.startsWith("اپلیکیشن دبیره") || line.startsWith("Iran Dabire") || line.startsWith("SanssAK") -> Unit
                else -> foreword.add(Card("📜", AppLang.t("پیش‌گفتار", "Foreword"), line, 0xFF8D6E63.toInt()))
            }
        }

        list.addView(label(a, title, 20f, true))
        if (chef.isEmpty() && foreword.isEmpty()) {
            list.addView(label(a, AppLang.t("متنی در دسترس نیست.", "No text available."), 14f, false))
            return
        }
        heading(a, list, AppLang.t("👨‍🍳 پیشنهاد سرآشپز", "👨‍🍳 Chef's pick"))
        chef.forEach { card(a, list, it, true) }
        heading(a, list, AppLang.t("📖 پیش‌گفتار (برای خواندن لمس کنید)", "📖 Foreword (tap to read)"))
        foreword.forEach { card(a, list, it, false) }
        if (features.isNotEmpty()) card(a, list, Card("🧭", AppLang.t("امکانات اپلیکیشن", "App features"),
            features.joinToString("\n\n") { "• $it" }, 0xFF3949AB.toInt()), false)

        val plain = (chef + foreword).joinToString("\n\n") { "${it.title}: ${it.body}" }
        heading(a, list, AppLang.t("🔗 ابزارها و پیوندها", "🔗 Tools & links"))
        pill(a, list, AppLang.t("🔊 شنیدن پیشنهاد سرآشپز", "🔊 Listen to the chef")) {
            SpeechQuick.speak(a, chef.joinToString(". ") { it.body })
        }
        pill(a, list, AppLang.t("📤 اشتراک‌گذاری", "📤 Share")) {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, plain)
            a.startActivity(Intent.createChooser(send, null))
        }
        links.forEach { (name, url) ->
            pill(a, list, "$name  ↗") { runCatching { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }
        }
    }

    private fun card(a: Activity, parent: LinearLayout, c: Card, open: Boolean) {
        val body = label(a, c.body, 14f, false).apply {
            setLineSpacing(0f, 1.35f)
            visibility = if (open) View.VISIBLE else View.GONE
        }
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            val p = dp(a, 14)
            setPadding(p, p, p, p)
            background = GradientDrawable().apply {
                cornerRadius = dp(a, 18).toFloat()
                setColor(ColorUtils.setAlphaComponent(c.accent, 0x1C))
                setStroke(dp(a, 1), ColorUtils.setAlphaComponent(c.accent, 0x88))
            }
            addView(label(a, "${c.icon}  ${c.title}", 15f, true))
            addView(body)
            if (!open) setOnClickListener {
                body.visibility = if (body.visibility == View.GONE) View.VISIBLE else View.GONE
            }
            alpha = 0f
            animate().alpha(1f).setStartDelay(parent.childCount * 40L).setDuration(250).start()
        }
        parent.addView(box, margin(a))
    }

    private fun heading(a: Activity, parent: LinearLayout, value: String) =
        parent.addView(label(a, value, 16f, true), margin(a).apply { topMargin = dp(a, 18) })

    private fun pill(a: Activity, parent: LinearLayout, value: String, onClick: () -> Unit) {
        val view = label(a, value, 14f, true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(a, 12), 0, dp(a, 12))
            background = GradientDrawable().apply {
                cornerRadius = dp(a, 14).toFloat()
                setStroke(dp(a, 1), ColorUtils.setAlphaComponent(currentTextColor, 0x55))
            }
            setOnClickListener { onClick() }
        }
        parent.addView(view, margin(a))
    }

    private fun label(a: Activity, value: String, size: Float, bold: Boolean) = TextView(a).apply {
        text = value
        textSize = size
        if (bold) setTypeface(typeface, Typeface.BOLD)
        setTextColor(MaterialColors.getColor(a, com.google.android.material.R.attr.colorOnSurface, Color.BLACK))
        textDirection = View.TEXT_DIRECTION_FIRST_STRONG
        textAlignment = View.TEXT_ALIGNMENT_VIEW_START
    }

    private fun margin(a: Activity) =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = dp(a, 8) }

    private fun dp(a: Activity, v: Int) = (v * a.resources.displayMetrics.density + 0.5f).toInt()
}
