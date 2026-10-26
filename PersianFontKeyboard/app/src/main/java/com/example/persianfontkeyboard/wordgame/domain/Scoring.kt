package com.example.persianfontkeyboard.wordgame.domain

/** انواع راهنما و بهای هر کدام (درصدی از امتیاز پایهٔ مرحله). */
enum class HintType(val id: String, val penaltyPercent: Int, val titleFa: String) {
    /** حرف بعدی را روی مهره‌ها روشن می‌کند. */
    HIGHLIGHT_NEXT("highlight", 5, "نشان‌دادن حرف بعدی"),

    /** حرف بعدیِ درست را خودش می‌گذارد. */
    REVEAL_LETTER("reveal", 15, "گذاشتن یک حرف درست"),

    /** سرنخِ دیگر را نشان می‌دهد (اگر سرنخ آوانگاری است معنی، و برعکس). */
    SHOW_CLUE("clue", 10, "نمایش معنی / آوانگاری");

    companion object {
        fun fromId(id: String): HintType? = values().firstOrNull { it.id == id }
    }
}

data class HintUsage(val highlight: Int = 0, val reveal: Int = 0, val clue: Int = 0) {
    val total: Int get() = highlight + reveal + clue

    fun plus(type: HintType): HintUsage = when (type) {
        HintType.HIGHLIGHT_NEXT -> copy(highlight = highlight + 1)
        HintType.REVEAL_LETTER -> copy(reveal = reveal + 1)
        HintType.SHOW_CLUE -> copy(clue = clue + 1)
    }

    val penaltyPercent: Int
        get() = highlight * HintType.HIGHLIGHT_NEXT.penaltyPercent +
            reveal * HintType.REVEAL_LETTER.penaltyPercent +
            clue * HintType.SHOW_CLUE.penaltyPercent
}

/** نتیجهٔ امتیازدهی یک مرحله، همراه جزئیات برای نمایش به کاربر. */
data class ScoreBreakdown(
    val base: Int,
    val timeBonus: Int,
    val wrongPenalty: Int,
    val hintPenalty: Int,
    val total: Int,
    val maxPossible: Int,
    val stars: Int
)

/**
 * امتیاز بر پایهٔ درستی، زمان و تعداد راهنما:
 *  ▪ پایه = ۴۰ + ۲۰×(تعداد حرف‌ها)
 *  ▪ پاداش زمان تا ۲۰٪ پایه؛ تا «زمان مرجع» کامل است و تا سه برابرش به صفر می‌رسد
 *  ▪ هر پاسخ غلط ۱۰٪ پایه کم می‌کند (حداکثر ۴۰٪)
 *  ▪ هر راهنما درصد خودش را کم می‌کند (حداکثر ۶۰٪)
 *  ▪ مرحلهٔ حل‌شده دست‌کم ۱۰٪ پایه امتیاز دارد
 */
object Scoring {
    const val MAX_TIME_BONUS_PERCENT = 20
    const val WRONG_PERCENT = 10
    const val MAX_WRONG_PERCENT = 40
    const val MAX_HINT_PERCENT = 60
    const val MIN_SCORE_PERCENT = 10

    fun base(letters: Int): Int = 40 + 20 * letters.coerceIn(1, 14)

    fun parTimeMs(letters: Int): Long = 6_000L * letters.coerceIn(1, 14) + 6_000L

    fun compute(letters: Int, wrongAttempts: Int, hints: HintUsage, elapsedMs: Long): ScoreBreakdown {
        val base = base(letters)
        val par = parTimeMs(letters)
        val elapsed = elapsedMs.coerceAtLeast(0L)
        val bonusPercent: Int = when {
            elapsed <= par -> MAX_TIME_BONUS_PERCENT
            elapsed >= 3 * par -> 0
            else -> ((MAX_TIME_BONUS_PERCENT * (3 * par - elapsed)) / (2 * par)).toInt()
        }
        val timeBonus = base * bonusPercent / 100
        val wrongPenalty = base * (wrongAttempts.coerceAtLeast(0) * WRONG_PERCENT).coerceAtMost(MAX_WRONG_PERCENT) / 100
        val hintPenalty = base * hints.penaltyPercent.coerceAtMost(MAX_HINT_PERCENT) / 100
        val floor = base * MIN_SCORE_PERCENT / 100
        val total = (base + timeBonus - wrongPenalty - hintPenalty).coerceAtLeast(floor)
        val max = base + base * MAX_TIME_BONUS_PERCENT / 100
        val ratio = if (max == 0) 0.0 else total.toDouble() / max
        val stars = when {
            ratio >= 0.85 -> 3
            ratio >= 0.55 -> 2
            else -> 1
        }
        return ScoreBreakdown(base, timeBonus, wrongPenalty, hintPenalty, total, max, stars)
    }
}
