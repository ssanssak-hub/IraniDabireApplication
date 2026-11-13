package com.example.persianfontkeyboard.wordgame.ui

import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.persianfontkeyboard.wordgame.data.GameStats
import com.example.persianfontkeyboard.wordgame.domain.Achievements
import com.example.persianfontkeyboard.AppLang

/** پنجرهٔ «آمار و دستاوردها»: رتبه، XP، شمارنده‌ها و فهرست دستاوردها (باز/قفل). */
object GameStatsDialog {
    fun show(a: AppCompatActivity) {
        val st = GameStyle(a)
        val s = GameStats.read(a)
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(st.dp(18), st.dp(12), st.dp(18), st.dp(8))
            layoutDirection = AppLang.layoutDirection
            setBackgroundColor(st.surface)
        }
        box.addView(st.label(AppLang.t("${s.rankTitle} · سطح ${s.level}", "${s.rankTitle} · Level ${s.level}"), 17f, bold = true))
        box.addView(ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000
            progress = (s.levelProgress * 1000).toInt()
            progressTintList = android.content.res.ColorStateList.valueOf(st.accent)
            contentDescription = AppLang.t("پیشرفت سطح", "Level progress")
        }, st.lp(8))
        box.addView(st.label(AppLang.t("${s.xp} XP  ·  ${s.xpToNext} تا سطح بعد", "${s.xp} XP  ·  ${s.xpToNext} to the next level"), 12f, dim = true), st.lp(2))

        val lines = listOf(
            AppLang.t("مرحله‌های حل‌شده (متفاوت)", "Levels solved (distinct)") to s.solvedTotal,
            AppLang.t("مرحله‌های بی‌خطا", "Flawless levels") to s.flawlessTotal,
            AppLang.t("مرحله‌های سه‌ستاره", "Three-star levels") to s.threeStarTotal,
            AppLang.t("زنجیرهٔ بی‌خطای فعلی / بهترین", "Current / best flawless streak") to -1,
            AppLang.t("روزهای پیاپی فعلی / بهترین", "Current / best days in a row") to -1,
            AppLang.t("چالش‌های روزانهٔ کامل‌شده", "Daily challenges completed") to s.dailyTotal
        )
        val card = st.card()
        for ((title, v) in lines) {
            val value = when (title) {
                AppLang.t("زنجیرهٔ بی‌خطای فعلی / بهترین", "Current / best flawless streak") -> "${s.combo} / ${s.bestCombo}"
                AppLang.t("روزهای پیاپی فعلی / بهترین", "Current / best days in a row") -> "${s.streak} / ${s.bestStreak}"
                else -> v.toString()
            }
            val row = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(st.label(title, 12.5f), st.lp(0, 1f))
            row.addView(st.label(value, 12.5f, bold = true))
            card.addView(row, st.lp(4))
        }
        box.addView(card, st.lp(12))

        box.addView(st.label(AppLang.t("دستاوردها (${s.achievements.size}/${Achievements.all.size})", "Achievements (${s.achievements.size}/${Achievements.all.size})"), 14f, bold = true), st.lp(14))
        for (ach in Achievements.all) {
            val got = ach.id in s.achievements
            val row = st.card()
            row.alpha = if (got) 1f else 0.55f
            row.addView(st.label((if (got) ach.icon else "🔒") + " " + ach.title, 13f, bold = true))
            row.addView(st.label(ach.description, 11.5f, dim = true), st.lp(2))
            row.contentDescription = ach.title + "، " + ach.description + if (got) AppLang.t("، به‌دست‌آمده", ", earned") else AppLang.t("، قفل", ", locked")
            box.addView(row, st.lp(6))
        }
        AlertDialog.Builder(a)
            .setTitle(AppLang.t("آمار و دستاوردها", "Stats and achievements"))
            .setView(ScrollView(a).apply { addView(box) })
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .show()
    }
}
