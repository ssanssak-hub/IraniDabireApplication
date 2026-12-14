package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.graphics.Typeface
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.ThemeManager
import com.example.persianfontkeyboard.glyphrender.GlyphRenderUi
import com.example.persianfontkeyboard.glyphrender.Leitner
import com.example.persianfontkeyboard.glyphrender.RenderScript
import com.example.persianfontkeyboard.glyphrender.ReviewQueue
import com.example.persianfontkeyboard.glyphrender.ReviewUi
import com.example.persianfontkeyboard.showStyled
import java.util.Locale
import java.util.TimeZone

/**
 * داشبورد یادگیری: رشتهٔ روزها، آمار سه بخش (ترجمه AR، عکس کتیبه، جستجو با عکس)، روند اطمینان خوانش،
 * حرف‌هایی که مدام اشتباه خوانده می‌شوند، وضعیت صف مرور (لایتنر)، حافظهٔ ترجمه و پیشنهاد بعدی.
 */
object LearningDashboard {

    private fun dp(c: Context, v: Int) = (v * c.resources.displayMetrics.density).toInt()

    private fun tv(c: Context, text: String, size: Float = 13f, bold: Boolean = false, secondary: Boolean = false) =
        TextView(c).apply {
            this.text = text
            textSize = size
            if (bold) setTypeface(typeface, Typeface.BOLD)
            setTextColor(ThemeManager.themeColor(c, if (secondary) R.attr.appSecondaryText else R.attr.appText))
            textDirection = android.view.View.TEXT_DIRECTION_FIRST_STRONG_RTL
            setPadding(0, dp(c, 2), 0, dp(c, 2))
        }

    private fun featureTitle(key: String): String =
        ScanFeature.values().firstOrNull { it.key == key }?.title ?: key

    private fun pct(f: Float) = "%.0f".format(Locale.US, f * 100) + AppLang.t("٪", "%")

    private fun tipText(t: LearningCore.Tip, streak: Int, due: Int): String = when (t) {
        LearningCore.Tip.START -> AppLang.t("هنوز داده‌ای ثبت نشده؛ یک عکس کتیبه بگیرید یا ترجمهٔ AR را امتحان کنید.", "No data yet; take an inscription photo or try AR translation.")
        LearningCore.Tip.STREAK_RISK -> AppLang.t("امروز هنوز تمرینی نکرده‌اید؛ رشتهٔ ${streak} روزه‌تان در خطر است.", "You haven't practised today; your ${streak}-day streak is at risk.")
        LearningCore.Tip.REVIEW_DUE -> AppLang.t("${due} حرف برای مرور سررسید است؛ دکمهٔ «🧠 مرور» را بزنید.", "${due} letters are due for review; tap “🧠 Review”.")
        LearningCore.Tip.LOW_CONFIDENCE -> AppLang.t("اطمینان خوانش پایین است؛ عکس را نزدیک‌تر، صاف و با نور یکنواخت بگیرید.", "Reading confidence is low; shoot closer, straight-on and with even light.")
        LearningCore.Tip.MANY_CORRECTIONS -> AppLang.t("اصلاح‌های زیادی دارید؛ بعد از اصلاح، «فایل یادگیری» را ذخیره کنید تا از دست نرود.", "You make many corrections; save a “learning file” afterwards so nothing is lost.")
        LearningCore.Tip.CONFUSION -> AppLang.t("چند حرف مدام اشتباه خوانده می‌شوند؛ آن‌ها را در جدول آموزشی دبیره تمرین کنید.", "Some letters are misread again and again; practise them in the script learning table.")
        LearningCore.Tip.KEEP_GOING -> AppLang.t("عالی پیش می‌روید؛ ادامه بدهید.", "You're doing great; keep going.")
    }

    fun show(act: AppCompatActivity) {
        val now = System.currentTimeMillis()
        val tz = TimeZone.getDefault().getOffset(now).toLong()
        val events = LearningLog.events(act)
        val today = LearningCore.dayIndex(now, tz)
        val days = LearningCore.activeDays(events, tz)
        val streak = LearningCore.streak(days, today)
        val stats = LearningCore.byFeature(events)
        val conf = LearningCore.parseConf(LearningLog.confusions(act))
        val all = ReviewQueue.all(act)
        val due = ReviewQueue.due(act, now)

        val col = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(act, 18), dp(act, 8), dp(act, 18), dp(act, 4))
        }
        fun section(title: String) = col.addView(tv(act, title, 14f, bold = true).apply { setPadding(0, dp(act, 12), 0, dp(act, 2)) })

        // ۱) رشتهٔ روزها
        section(AppLang.t("🔥 پیوستگی", "🔥 Consistency"))
        col.addView(tv(act, AppLang.t("${streak} روز پیاپی", "${streak} days in a row") + "   " + LearningCore.weekBars(days, today), 15f))
        col.addView(tv(act, AppLang.t("روزهای فعال: ${days.size}", "Active days: ${days.size}"), 12f, secondary = true))

        // ۲) آمار هر بخش
        section(AppLang.t("📊 بخش‌ها", "📊 Features"))
        if (stats.isEmpty()) {
            col.addView(tv(act, AppLang.t("هنوز جلسه‌ای ثبت نشده.", "No sessions recorded yet."), 12.5f, secondary = true))
        }
        for (s in stats) {
            col.addView(tv(act, featureTitle(s.feature), 13f, bold = true))
            val confText = s.avgConf?.let { AppLang.t(" · اطمینان ${pct(it)}", " · confidence ${pct(it)}") } ?: ""
            col.addView(
                tv(
                    act,
                    AppLang.t(
                        "${s.sessions} جلسه · ${s.signs} نشانه$confText · ${s.corrections} اصلاح (${pct(s.correctionRate)})",
                        "${s.sessions} sessions · ${s.signs} signs$confText · ${s.corrections} corrections (${pct(s.correctionRate)})"
                    ),
                    12f, secondary = true
                )
            )
        }
        LearningCore.confidenceTrend(events)?.let { d ->
            val arrow = if (d > 0.02f) "▲" else if (d < -0.02f) "▼" else "▬"
            col.addView(tv(act, AppLang.t("روند اطمینان خوانش: ", "Reading-confidence trend: ") + arrow + " " + "%+.0f".format(Locale.US, d * 100) + AppLang.t(" نقطه", " pts"), 12.5f))
        }

        // ۳) حرف‌هایی که مدام اشتباه خوانده می‌شوند
        section(AppLang.t("🔀 اشتباه‌های پرتکرار", "🔀 Frequent misreadings"))
        if (conf.isEmpty()) {
            col.addView(tv(act, AppLang.t("هنوز اشتباهی ثبت نشده؛ وقتی نشانه‌ای را اصلاح کنید اینجا یاد گرفته می‌شود.", "No misreadings yet; they are learned here when you correct a sign."), 12.5f, secondary = true))
        }
        for (c in conf.take(8)) {
            val rs = RenderScript.all().firstOrNull { it.ancient?.name == c.script }
            val lw = rs?.let { GlyphRenderUi.latinOf(c.wrong, it) }.orEmpty()
            val lr = rs?.let { GlyphRenderUi.latinOf(c.right, it) }.orEmpty()
            fun lab(t: String, l: String) = if (l.isNotBlank() && l != t) "$t ($l)" else t
            col.addView(
                tv(
                    act,
                    AppLang.t(
                        "خوانده شد «${lab(c.wrong, lw)}» ولی درست «${lab(c.right, lr)}» بود  ×${c.count}",
                        "Read “${lab(c.wrong, lw)}” but it was “${lab(c.right, lr)}”  ×${c.count}"
                    ),
                    12.5f
                )
            )
        }

        // ۴) صف مرور فاصله‌دار
        section(AppLang.t("🧠 مرور فاصله‌دار", "🧠 Spaced review"))
        col.addView(tv(act, AppLang.t("سررسید: ${due.size} از ${all.size} حرف", "Due: ${due.size} of ${all.size} letters"), 13f))
        if (all.isNotEmpty()) {
            col.addView(tv(act, AppLang.t("جعبه‌ها  ", "Boxes  ") + (1..Leitner.MAX_BOX).joinToString("   ") { b -> "$b: ${all.count { it.item.box == b }}" }, 12f, secondary = true))
            val weak = all.filter { it.item.box == 1 }.take(12)
            if (weak.isNotEmpty()) {
                col.addView(tv(act, AppLang.t("ضعیف‌ترین‌ها: ", "Weakest: ") + weak.joinToString("  ") { it.text }, 12.5f))
            }
        }

        // ۵) حافظهٔ ترجمه و شکل نشانه‌ها
        section(AppLang.t("🗂 حافظهٔ موتور", "🗂 Engine memory"))
        col.addView(tv(act, TranslationMemory.summary(act), 12f, secondary = true))

        // ۶) پیشنهاد
        section(AppLang.t("💡 پیشنهاد", "💡 Suggestions"))
        val tips = LearningCore.tips(streak, today in days, due.size, stats, conf.size, events.size)
        for (t in tips) col.addView(tv(act, "• " + tipText(t, streak, due.size), 12.5f))

        val sv = ScrollView(act).apply { addView(col) }
        val b = AlertDialog.Builder(act)
            .setTitle(AppLang.t("داشبورد یادگیری", "Learning dashboard"))
            .setView(sv)
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .setNegativeButton(AppLang.t("پاک‌کردن آمار", "Clear stats")) { _, _ ->
                AlertDialog.Builder(act)
                    .setTitle(AppLang.t("پاک‌کردن آمار داشبورد؟", "Clear dashboard stats?"))
                    .setMessage(AppLang.t("فقط آمار جلسه‌ها و اشتباه‌های پرتکرار پاک می‌شود؛ ترجمه‌ها و نمونه‌های یادگرفته‌شده می‌مانند.", "Only session stats and frequent misreadings are cleared; learned translations and samples stay."))
                    .setPositiveButton(AppLang.t("پاک شود", "Clear")) { _, _ -> LearningLog.reset(act) }
                    .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                    .showStyled()
            }
        if (due.isNotEmpty()) b.setNeutralButton(AppLang.t("🧠 مرور (${due.size})", "🧠 Review (${due.size})")) { _, _ -> ReviewUi.start(act) }
        b.showStyled()
    }
}
