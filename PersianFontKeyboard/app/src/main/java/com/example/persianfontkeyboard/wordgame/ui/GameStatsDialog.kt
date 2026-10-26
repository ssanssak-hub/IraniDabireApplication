package com.example.persianfontkeyboard.wordgame.ui

import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.persianfontkeyboard.wordgame.data.GameStats
import com.example.persianfontkeyboard.wordgame.domain.Achievements

/** پنجرهٔ «آمار و دستاوردها»: رتبه، XP، شمارنده‌ها و فهرست دستاوردها (باز/قفل). */
object GameStatsDialog {
    fun show(a: AppCompatActivity) {
        val st = GameStyle(a)
        val s = GameStats.read(a)
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(st.dp(18), st.dp(12), st.dp(18), st.dp(8))
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setBackgroundColor(st.surface)
        }
        box.addView(st.label("${s.rankTitle} · سطح ${s.level}", 17f, bold = true))
        box.addView(ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000
            progress = (s.levelProgress * 1000).toInt()
            progressTintList = android.content.res.ColorStateList.valueOf(st.accent)
            contentDescription = "پیشرفت سطح"
        }, st.lp(8))
        box.addView(st.label("${s.xp} XP  ·  ${s.xpToNext} تا سطح بعد", 12f, dim = true), st.lp(2))

        val lines = listOf(
            "مرحله‌های حل‌شده (متفاوت)" to s.solvedTotal,
            "مرحله‌های بی‌خطا" to s.flawlessTotal,
            "مرحله‌های سه‌ستاره" to s.threeStarTotal,
            "زنجیرهٔ بی‌خطای فعلی / بهترین" to -1,
            "روزهای پیاپی فعلی / بهترین" to -1,
            "چالش‌های روزانهٔ کامل‌شده" to s.dailyTotal
        )
        val card = st.card()
        for ((title, v) in lines) {
            val value = when (title) {
                "زنجیرهٔ بی‌خطای فعلی / بهترین" -> "${s.combo} / ${s.bestCombo}"
                "روزهای پیاپی فعلی / بهترین" -> "${s.streak} / ${s.bestStreak}"
                else -> v.toString()
            }
            val row = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(st.label(title, 12.5f), st.lp(0, 1f))
            row.addView(st.label(value, 12.5f, bold = true))
            card.addView(row, st.lp(4))
        }
        box.addView(card, st.lp(12))

        box.addView(st.label("دستاوردها (${s.achievements.size}/${Achievements.all.size})", 14f, bold = true), st.lp(14))
        for (ach in Achievements.all) {
            val got = ach.id in s.achievements
            val row = st.card()
            row.alpha = if (got) 1f else 0.55f
            row.addView(st.label((if (got) ach.icon else "🔒") + " " + ach.title, 13f, bold = true))
            row.addView(st.label(ach.description, 11.5f, dim = true), st.lp(2))
            row.contentDescription = ach.title + "، " + ach.description + if (got) "، به‌دست‌آمده" else "، قفل"
            box.addView(row, st.lp(6))
        }
        AlertDialog.Builder(a)
            .setTitle("آمار و دستاوردها")
            .setView(ScrollView(a).apply { addView(box) })
            .setPositiveButton("بستن", null)
            .show()
    }
}
