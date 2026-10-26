package com.example.persianfontkeyboard.wordgame.domain

/** رتبهٔ بازیکن بر پایهٔ تجربه (XP). */
object Rank {
    private val titles = listOf(
        "نوآموز", "دبیرشاگرد", "واژه‌جو", "خوشه‌چین", "دبیر",
        "واژه‌شناس", "نویسندهٔ چیره", "استاد دبیره", "سالار دبیره"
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
    val achievements: Set<String> = emptySet()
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
        Achievement("first", "🌱", "نخستین گام", "نخستین مرحله را حل کنید") { it.solvedTotal >= 1 },
        Achievement("solve10", "📘", "ده واژه", "۱۰ مرحلهٔ متفاوت را حل کنید") { it.solvedTotal >= 10 },
        Achievement("solve50", "📚", "پنجاه واژه", "۵۰ مرحلهٔ متفاوت را حل کنید") { it.solvedTotal >= 50 },
        Achievement("solve200", "🏛️", "گنجینهٔ واژگان", "۲۰۰ مرحلهٔ متفاوت را حل کنید") { it.solvedTotal >= 200 },
        Achievement("combo3", "🔥", "زنجیرهٔ ۳", "۳ مرحلهٔ بی‌خطا پشت‌سرهم") { it.bestCombo >= 3 },
        Achievement("combo5", "⚡", "زنجیرهٔ ۵", "۵ مرحلهٔ بی‌خطا پشت‌سرهم") { it.bestCombo >= 5 },
        Achievement("combo10", "💎", "بی‌نقص", "۱۰ مرحلهٔ بی‌خطا پشت‌سرهم") { it.bestCombo >= 10 },
        Achievement("stars25", "⭐", "ستارهٔ درخشان", "در ۲۵ مرحله سه ستاره بگیرید") { it.threeStarTotal >= 25 },
        Achievement("streak3", "📅", "سه روز پیاپی", "۳ روز پشت‌سرهم بازی کنید") { it.bestStreak >= 3 },
        Achievement("streak7", "🗓️", "یک هفته", "۷ روز پشت‌سرهم بازی کنید") { it.bestStreak >= 7 },
        Achievement("streak30", "🏅", "یک ماه", "۳۰ روز پشت‌سرهم بازی کنید") { it.bestStreak >= 30 },
        Achievement("daily1", "🎯", "چالش‌پذیر", "یک چالش روزانه را کامل کنید") { it.dailyTotal >= 1 },
        Achievement("daily7", "🎖️", "چالش‌باز", "۷ چالش روزانه را کامل کنید") { it.dailyTotal >= 7 },
        Achievement("rank5", "👑", "دبیر شدید", "به سطح ۵ برسید") { it.level >= 5 }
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
}
