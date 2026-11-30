package com.example.persianfontkeyboard.wordgame.domain

import com.example.persianfontkeyboard.AppLang

/** انواع راهنما و بهای هر کدام (درصدی از امتیاز پایهٔ مرحله). */
enum class HintType(val id: String, val penaltyPercent: Int, val titleFa: String) {
    /** حرف بعدی را روی مهره‌ها روشن می‌کند. */
    HIGHLIGHT_NEXT("highlight", 5, AppLang.t("نشان‌دادن حرف بعدی", "Show the next letter")),

    /** حرف بعدیِ درست را خودش می‌گذارد. */
    REVEAL_LETTER("reveal", 15, AppLang.t("گذاشتن یک حرف درست", "Place one correct letter")),

    /** مهره‌های انحرافی (حرف‌های اضافه) را از صفحه برمی‌دارد. */
    REMOVE_EXTRAS("extras", 10, AppLang.t("حذف حرف‌های اضافه", "Remove extra letters")),

    /** سرنخِ دیگر را نشان می‌دهد (اگر سرنخ آوانگاری است معنی، و برعکس). */
    SHOW_CLUE("clue", 10, AppLang.t("نمایش معنی / آوانگاری", "Show meaning / transcription")),

    /** دست‌خط اختصاصیِ واژه را پیش از حل نشان می‌دهد (چون شکل واژه را لو می‌دهد، از امتیاز کم می‌کند). */
    SHOW_HANDWRITING("handwriting", 10, AppLang.t("نمایش دست‌خط واژه", "Show the word's handwriting"));

    companion object {
        fun fromId(id: String): HintType? = values().firstOrNull { it.id == id }
    }
}

data class HintUsage(
    val highlight: Int = 0,
    val reveal: Int = 0,
    val clue: Int = 0,
    val extras: Int = 0,
    val handwriting: Int = 0
) {
    val total: Int get() = highlight + reveal + clue + extras + handwriting

    fun plus(type: HintType): HintUsage = when (type) {
        HintType.HIGHLIGHT_NEXT -> copy(highlight = highlight + 1)
        HintType.REVEAL_LETTER -> copy(reveal = reveal + 1)
        HintType.SHOW_CLUE -> copy(clue = clue + 1)
        HintType.REMOVE_EXTRAS -> copy(extras = extras + 1)
        HintType.SHOW_HANDWRITING -> copy(handwriting = handwriting + 1)
    }

    val penaltyPercent: Int
        get() = highlight * HintType.HIGHLIGHT_NEXT.penaltyPercent +
            reveal * HintType.REVEAL_LETTER.penaltyPercent +
            clue * HintType.SHOW_CLUE.penaltyPercent +
            extras * HintType.REMOVE_EXTRAS.penaltyPercent +
            handwriting * HintType.SHOW_HANDWRITING.penaltyPercent
}

/** نتیجهٔ امتیازدهی یک مرحله، همراه جزئیات برای نمایش به کاربر. */
data class ScoreBreakdown(
    val base: Int,
    val timeBonus: Int,
    val wrongPenalty: Int,
    val hintPenalty: Int,
    val total: Int,
    val maxPossible: Int,
    val stars: Int,
    /** پاداش زنجیرهٔ مرحله‌های بی‌خطا (۰ اگر زنجیره نبود یا این مرحله بی‌خطا نبود). */
    val comboBonus: Int = 0,
    /** طول زنجیره‌ای که پاداش را ساخته (تعداد مرحله‌های بی‌خطای پیاپی پیش از این مرحله). */
    val comboCount: Int = 0
)

/**
 * امتیاز بر پایهٔ درستی، زمان و تعداد راهنما:
 *  ▪ پایه = ۴۰ + ۲۰×(تعداد حرف‌ها)
 *  ▪ پاداش زمان تا ۲۰٪ پایه؛ تا «زمان مرجع» کامل است و تا سه برابرش به صفر می‌رسد
 *  ▪ هر پاسخ غلط ۱۰٪ پایه کم می‌کند (حداکثر ۴۰٪)
 *  ▪ هر راهنما درصد خودش را کم می‌کند (حداکثر ۶۰٪)
 *  ▪ مرحلهٔ حل‌شده دست‌کم ۱۰٪ پایه امتیاز دارد
 *  ▪ زنجیرهٔ بی‌خطا: اگر این مرحله «بی‌خطا» (بدون غلط و بدون راهنما) حل شود، به‌ازای هر مرحلهٔ بی‌خطای
 *    پیاپیِ قبلی ۵٪ پایه پاداش می‌گیرد (تا ۲۵٪). ستاره‌ها بدون این پاداش حساب می‌شوند تا عادلانه بمانند.
 */
object Scoring {
    const val MAX_TIME_BONUS_PERCENT = 20
    const val WRONG_PERCENT = 10
    const val MAX_WRONG_PERCENT = 40
    const val MAX_HINT_PERCENT = 60
    const val MIN_SCORE_PERCENT = 10
    const val COMBO_STEP_PERCENT = 5
    const val MAX_COMBO_STEPS = 5

    fun base(letters: Int): Int = 40 + 20 * letters.coerceIn(1, 14)

    fun parTimeMs(letters: Int): Long = 6_000L * letters.coerceIn(1, 14) + 6_000L

    /** «بی‌خطا» یعنی بدون پاسخ غلط و بدون هیچ راهنما. */
    fun isFlawless(wrongAttempts: Int, hints: HintUsage): Boolean = wrongAttempts <= 0 && hints.total == 0

    fun compute(
        letters: Int,
        wrongAttempts: Int,
        hints: HintUsage,
        elapsedMs: Long,
        combo: Int = 0
    ): ScoreBreakdown {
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
        val pre = (base + timeBonus - wrongPenalty - hintPenalty).coerceAtLeast(floor)
        val max = base + base * MAX_TIME_BONUS_PERCENT / 100
        val ratio = if (max == 0) 0.0 else pre.toDouble() / max
        val stars = when {
            ratio >= 0.85 -> 3
            ratio >= 0.55 -> 2
            else -> 1
        }
        val steps = combo.coerceIn(0, MAX_COMBO_STEPS)
        val comboBonus = if (isFlawless(wrongAttempts, hints)) base * steps * COMBO_STEP_PERCENT / 100 else 0
        return ScoreBreakdown(
            base = base,
            timeBonus = timeBonus,
            wrongPenalty = wrongPenalty,
            hintPenalty = hintPenalty,
            total = pre + comboBonus,
            maxPossible = max,
            stars = stars,
            comboBonus = comboBonus,
            comboCount = if (comboBonus > 0) steps else 0
        )
    }
}
