package com.example.persianfontkeyboard.dictionary

import android.content.Context
import java.util.Calendar
import com.example.persianfontkeyboard.AppLang

/**
 * هدف روزانهٔ مرور و «روزهای پیاپی». هر پاسخ در تمرین یک مرور حساب می‌شود؛ روزی که شمارش به هدف برسد
 * در رشتهٔ روزهای پیاپی (streak) می‌آید. اگر امروز هنوز به هدف نرسیده‌اید، رشته تا دیروز شمرده می‌شود
 * و با نرسیدن به هدفِ یک روز کامل، از نو شروع می‌شود.
 */
object StudyProgress {
    private const val PREFS = "dictionary_study_progress"
    private const val KEY_GOAL = "goal"
    private const val KEY_BEST = "best"
    const val DEFAULT_GOAL = 10
    val GOALS = intArrayOf(5, 10, 15, 20, 30, 50)

    private fun p(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun key(daysAgo: Int): String {
        val cal = Calendar.getInstance()
        cal.add(Calendar.DAY_OF_YEAR, -daysAgo)
        return "n_%04d%02d%02d".format(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH))
    }

    fun goal(c: Context): Int = p(c).getInt(KEY_GOAL, DEFAULT_GOAL).coerceIn(1, 500)

    fun setGoal(c: Context, n: Int) {
        p(c).edit().putInt(KEY_GOAL, n.coerceIn(1, 500)).apply()
    }

    fun count(c: Context, daysAgo: Int = 0): Int = p(c).getInt(key(daysAgo), 0)

    /** یک مرور ثبت می‌شود. true یعنی همین مرور هدف امروز را کامل کرد. */
    fun recordReview(c: Context): Boolean {
        val k = key(0)
        val n = p(c).getInt(k, 0) + 1
        val e = p(c).edit().putInt(k, n)
        // فقط ۱۲۰ روز اخیر نگه داشته می‌شود
        val cutoff = key(120)
        for (existing in p(c).all.keys) if (existing.startsWith("n_") && existing < cutoff) e.remove(existing)
        e.apply()
        val reached = n == goal(c)
        if (reached) {
            val s = streak(c)
            if (s > best(c)) p(c).edit().putInt(KEY_BEST, s).apply()
        }
        return reached
    }

    fun streak(c: Context): Int {
        val g = goal(c)
        var s = 0
        var d = if (count(c, 0) >= g) 0 else 1   // امروز هنوز کامل نشده؛ از دیروز بشمار
        while (d < 400 && count(c, d) >= g) { s++; d++ }
        return s
    }

    fun best(c: Context): Int = maxOf(p(c).getInt(KEY_BEST, 0), streak(c))

    /** مرور هر یک از ۷ روز اخیر؛ اولین عنصر امروز. */
    fun last7(c: Context): List<Int> = (0..6).map { count(c, it) }

    fun summaryLine(c: Context): String {
        val g = goal(c)
        val n = count(c, 0)
        val s = streak(c)
        return (if (n >= g) AppLang.t("✅ هدف امروز کامل شد ($n از $g)", "✅ Today's goal is complete ($n of $g)") else AppLang.t("امروز $n از $g مرور", "Today $n of $g reviews")) +
            if (s > 0) AppLang.t("  ·  🔥 $s روز پیاپی", "  ·  🔥 $s days in a row") else ""
    }
}
