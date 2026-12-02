package com.example.persianfontkeyboard.wordgame.learn

import android.content.Context

/** تنظیمات و پیشرفت «آموزش دبیره ایرانی» (SharedPreferences). */
object LearnSettings {
    private const val PREF = "irani_learn"
    private fun p(c: Context) = c.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun qScript(c: Context) = p(c).getInt("q_script", 3)
    fun setQScript(c: Context, v: Int) = p(c).edit().putInt("q_script", v).apply()
    fun aScript(c: Context) = p(c).getInt("a_script", 0)
    fun setAScript(c: Context, v: Int) = p(c).edit().putInt("a_script", v).apply()

    /** 0 = به سبک بازی واژگان (مهره/گزینه)، 1 = نوشتن */
    fun inputMode(c: Context) = p(c).getInt("input_mode", 0)
    fun setInputMode(c: Context, v: Int) = p(c).edit().putInt("input_mode", v).apply()

    fun minPercent(c: Context) = p(c).getInt("min_percent", 50)
    fun setMinPercent(c: Context, v: Int) = p(c).edit().putInt("min_percent", v.coerceIn(0, 100)).apply()
    fun maxScore(c: Context) = p(c).getInt("max_score", 100)
    fun setMaxScore(c: Context, v: Int) = p(c).edit().putInt("max_score", v.coerceIn(1, 10000)).apply()

    fun lockStages(c: Context) = p(c).getBoolean("lock_stages", true)
    fun setLockStages(c: Context, v: Boolean) = p(c).edit().putBoolean("lock_stages", v).apply()

    /** اصلاح خودکار k,g / c,ɟ؛ فقط با اجازهٔ کاربر (پیش‌فرض خاموش). */
    fun autoFixKg(c: Context) = p(c).getBoolean("auto_fix_kg", false)
    fun setAutoFixKg(c: Context, v: Boolean) = p(c).edit().putBoolean("auto_fix_kg", v).apply()

    /** اعمال خودکار دستور ذ (پیش‌فرض روشن). */
    fun zalRule(c: Context) = p(c).getBoolean("zal_rule", true)
    fun setZalRule(c: Context, v: Boolean) = p(c).edit().putBoolean("zal_rule", v).apply()

    fun looseLatin(c: Context) = p(c).getBoolean("loose_latin", true)
    fun setLooseLatin(c: Context, v: Boolean) = p(c).edit().putBoolean("loose_latin", v).apply()

    fun config(c: Context) = QuizConfig(qScript(c), aScript(c), minPercent(c), maxScore(c), looseLatin(c))

    // پیشرفت هر مرحله
    fun bestPercent(c: Context, id: String) = p(c).getInt("best_$id", -1)
    fun passed(c: Context, id: String) = p(c).getBoolean("pass_$id", false)
    fun record(c: Context, id: String, percent: Int, passed: Boolean) {
        val e = p(c).edit()
        if (percent > bestPercent(c, id)) e.putInt("best_$id", percent)
        if (passed) e.putBoolean("pass_$id", true)
        e.apply()
    }
    fun markDone(c: Context, id: String) = p(c).edit().putBoolean("pass_$id", true).apply()
    fun resetProgress(c: Context) {
        val e = p(c).edit()
        for (k in p(c).all.keys) if (k.startsWith("best_") || k.startsWith("pass_")) e.remove(k)
        e.apply()
    }
}
