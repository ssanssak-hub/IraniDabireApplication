package com.example.persianfontkeyboard.wordgame.domain

import com.example.persianfontkeyboard.AppLang

/** رتبهٔ بازیکن بر پایهٔ تجربه (XP). */
object Rank {
    private val titles = listOf(
        AppLang.t("نوآموز", "Novice"), AppLang.t("دبیرشاگرد", "Apprentice"), AppLang.t("واژه‌جو", "Word seeker"), AppLang.t("خوشه‌چین", "Gleaner"), AppLang.t("دبیر", "Scribe"),
        AppLang.t("واژه‌شناس", "Lexicon expert"), AppLang.t("نویسندهٔ چیره", "Master writer"), AppLang.t("استاد دبیره", "Script master"), AppLang.t("سالار دبیره", "Grand master of scripts")
    )

    /** کمینهٔ XP لازم برای رسیدن به یک سطح (سطح ۱ = ۰). */
    fun xpForLevel(level: Int): Int {
        val l = (level - 1).coerceAtLeast(0)
        return 60 * l * l
    }

    fun levelOf(xp: Int): Int {
        var l = 1
        while (l < 99 && xpForLevel(l + 1) <= xp) l++
        return l
    }

    fun titleOf(level: Int): String = titles[((level - 1) / 3).coerceIn(0, titles.size - 1)]

    /** پیشرفت درون سطح فعلی (۰ تا ۱). */
    fun progress(xp: Int): Float {
        val l = levelOf(xp)
        val from = xpForLevel(l)
        val to = xpForLevel(l + 1)
        return if (to <= from) 1f else ((xp - from).toFloat() / (to - from)).coerceIn(0f, 1f)
    }

    fun xpToNext(xp: Int): Int = (xpForLevel(levelOf(xp) + 1) - xp).coerceAtLeast(0)
}

/** آمار کلی بازیکن (در همهٔ زبان‌ها و خط‌ها). */
data class PlayerStats(
    val xp: Int = 0,
    val solvedTotal: Int = 0,
    val flawlessTotal: Int = 0,
    val threeStarTotal: Int = 0,
    /** زنجیرهٔ فعلی مرحله‌های بی‌خطای پیاپی. */
    val combo: Int = 0,
    val bestCombo: Int = 0,
    /** روزهای پیاپی بازی (۰ اگر زنجیره شکسته). */
    val streak: Int = 0,
    val bestStreak: Int = 0,
    val dailyTotal: Int = 0,
    val achievements: Set<String> = emptySet(),
    /** «جورچین نگاره»: تعداد جورچین‌های حل‌شده. */
    val puzzleSolved: Int = 0,
    /** جورچین‌هایی که با سه ستاره حل شده‌اند. */
    val puzzleThreeStar: Int = 0,
    /** بیشترین تعداد تکه‌ای که در یک جورچین حل شده. */
    val puzzleBestPieces: Int = 0,
    /** تعداد «جورچین روز»های کامل‌شده. */
    val puzzleDaily: Int = 0
) {
    val level: Int get() = Rank.levelOf(xp)
    val rankTitle: String get() = Rank.titleOf(level)
    val levelProgress: Float get() = Rank.progress(xp)
    val xpToNext: Int get() = Rank.xpToNext(xp)
}

class Achievement(
    val id: String,
    val icon: String,
    val title: String,
    val description: String,
    val check: (PlayerStats) -> Boolean
)

/** دستاوردها؛ همه از شمارنده‌های بازیکن ساخته می‌شوند (هیچ واژه یا زبانی ثابت نیست). */
object Achievements {
    val all: List<Achievement> = listOf(
        Achievement("first", "🌱", AppLang.t("نخستین گام", "First step"), AppLang.t("نخستین مرحله را حل کنید", "Solve the first level")) { it.solvedTotal >= 1 },
        Achievement("solve10", "📘", AppLang.t("ده واژه", "Ten words"), AppLang.t("۱۰ مرحلهٔ متفاوت را حل کنید", "Solve 10 different levels")) { it.solvedTotal >= 10 },
        Achievement("solve50", "📚", AppLang.t("پنجاه واژه", "Fifty words"), AppLang.t("۵۰ مرحلهٔ متفاوت را حل کنید", "Solve 50 different levels")) { it.solvedTotal >= 50 },
        Achievement("solve200", "🏛️", AppLang.t("گنجینهٔ واژگان", "Treasury of words"), AppLang.t("۲۰۰ مرحلهٔ متفاوت را حل کنید", "Solve 200 different levels")) { it.solvedTotal >= 200 },
        Achievement("combo3", "🔥", AppLang.t("زنجیرهٔ ۳", "Chain of 3"), AppLang.t("۳ مرحلهٔ بی‌خطا پشت‌سرهم", "3 flawless levels in a row")) { it.bestCombo >= 3 },
        Achievement("combo5", "⚡", AppLang.t("زنجیرهٔ ۵", "Chain of 5"), AppLang.t("۵ مرحلهٔ بی‌خطا پشت‌سرهم", "5 flawless levels in a row")) { it.bestCombo >= 5 },
        Achievement("combo10", "💎", AppLang.t("بی‌نقص", "Flawless"), AppLang.t("۱۰ مرحلهٔ بی‌خطا پشت‌سرهم", "10 flawless levels in a row")) { it.bestCombo >= 10 },
        Achievement("stars25", "⭐", AppLang.t("ستارهٔ درخشان", "Shining star"), AppLang.t("در ۲۵ مرحله سه ستاره بگیرید", "Get three stars in 25 levels")) { it.threeStarTotal >= 25 },
        Achievement("streak3", "📅", AppLang.t("سه روز پیاپی", "Three days in a row"), AppLang.t("۳ روز پشت‌سرهم بازی کنید", "Play 3 days in a row")) { it.bestStreak >= 3 },
        Achievement("streak7", "🗓️", AppLang.t("یک هفته", "One week"), AppLang.t("۷ روز پشت‌سرهم بازی کنید", "Play 7 days in a row")) { it.bestStreak >= 7 },
        Achievement("streak30", "🏅", AppLang.t("یک ماه", "One month"), AppLang.t("۳۰ روز پشت‌سرهم بازی کنید", "Play 30 days in a row")) { it.bestStreak >= 30 },
        Achievement("daily1", "🎯", AppLang.t("چالش‌پذیر", "Challenger"), AppLang.t("یک چالش روزانه را کامل کنید", "Complete one daily challenge")) { it.dailyTotal >= 1 },
        Achievement("daily7", "🎖️", AppLang.t("چالش‌باز", "Challenge seeker"), AppLang.t("۷ چالش روزانه را کامل کنید", "Complete 7 daily challenges")) { it.dailyTotal >= 7 },
        Achievement("rank5", "👑", AppLang.t("دبیر شدید", "You became a scribe"), AppLang.t("به سطح ۵ برسید", "Reach level 5")) { it.level >= 5 },
        // ── جورچین نگاره ──
        Achievement("pz1", "🧩", AppLang.t("نخستین جورچین", "First puzzle"), AppLang.t("یک جورچین نگاره را کامل کنید", "Complete one picture puzzle")) { it.puzzleSolved >= 1 },
        Achievement("pz10", "🖼️", AppLang.t("ده جورچین", "Ten puzzles"), AppLang.t("۱۰ جورچین نگاره را کامل کنید", "Complete 10 picture puzzles")) { it.puzzleSolved >= 10 },
        Achievement("pz50", "🏺", AppLang.t("باستان‌شناس", "Archaeologist"), AppLang.t("۵۰ جورچین نگاره را کامل کنید", "Complete 50 picture puzzles")) { it.puzzleSolved >= 50 },
        Achievement("pz3star", "✨", AppLang.t("چشم تیزبین", "Sharp eye"), AppLang.t("۱۰ جورچین را بی‌کمک و با سه ستاره حل کنید", "Solve 10 puzzles with three stars")) { it.puzzleThreeStar >= 10 },
        Achievement("pzbig", "🧠", AppLang.t("تکه‌چین چیره", "Master of pieces"), AppLang.t("جورچینی با دست‌کم ۳۶ تکه را کامل کنید", "Complete a puzzle with 36+ pieces")) { it.puzzleBestPieces >= 36 },
        Achievement("pzhuge", "🏔️", AppLang.t("شکیبای بزرگ", "Great patience"), AppLang.t("جورچینی با دست‌کم ۱۰۰ تکه را کامل کنید", "Complete a puzzle with 100+ pieces")) { it.puzzleBestPieces >= 100 },
        Achievement("pzdaily7", "📜", AppLang.t("همیشه‌جورچین", "Daily puzzler"), AppLang.t("۷ «جورچین روز» را کامل کنید", "Complete 7 daily puzzles")) { it.puzzleDaily >= 7 }
    )

    fun byId(id: String): Achievement? = all.firstOrNull { it.id == id }

    fun newlyUnlocked(stats: PlayerStats): List<Achievement> =
        all.filter { it.id !in stats.achievements && it.check(stats) }
}

/** پاداش یک مرحلهٔ حل‌شده. */
data class SolveReward(
    val xp: Int,
    val combo: Int,
    val streak: Int,
    val newAchievements: List<String>,
    val levelUp: Boolean,
    val rankTitle: String,
    val dailyBonus: Boolean
)

object Rewards {
    /** تجربهٔ یک مرحله: پایه + ستاره + امتیاز + نخستین‌بار + بی‌خطا + چالش روزانه. */
    fun xpFor(score: Int, stars: Int, firstSolve: Boolean, flawless: Boolean, daily: Boolean): Int =
        8 + stars * 4 + score / 10 + (if (firstSolve) 15 else 0) + (if (flawless) 5 else 0) + (if (daily) 40 else 0)

    /** تجربهٔ یک جورچین نگاره: پایه + ستاره + اندازه (سقف ۴۰) + جورچین روز. */
    fun xpForPuzzle(pieces: Int, stars: Int, daily: Boolean): Int =
        6 + stars * 4 + (pieces / 2).coerceAtMost(40) + (if (daily) 30 else 0)
}
