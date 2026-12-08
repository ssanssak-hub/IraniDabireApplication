package com.example.persianfontkeyboard.wordgame.data

import android.content.Context
import com.example.persianfontkeyboard.wordgame.domain.Achievements
import com.example.persianfontkeyboard.wordgame.domain.DailyChallenge
import com.example.persianfontkeyboard.wordgame.domain.PlayerStats
import com.example.persianfontkeyboard.wordgame.domain.Rank
import com.example.persianfontkeyboard.wordgame.domain.Rewards
import com.example.persianfontkeyboard.wordgame.domain.SolveReward

/**
 * آمار بازیکن (XP، زنجیرهٔ بی‌خطا، روزهای پیاپی، چالش روزانه، دستاوردها) در SharedPreferences.
 * پیشرفت مرحله‌ها همچنان در Room است؛ این‌جا فقط شمارنده‌های سبک و مستقل از زبان/خط می‌ماند،
 * پس تغییری در ساختار دیتابیس (و مهاجرت) لازم نیست.
 */
object GameStats {
    private const val PREFS = "word_game_stats"

    private fun p(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** زنجیرهٔ بی‌خطای فعلی (برای نمایش و پاداش). */
    fun combo(c: Context): Int = p(c).getInt("combo", 0)

    @Synchronized
    fun read(c: Context, today: Long = DailyChallenge.dayNumber()): PlayerStats {
        val sp = p(c)
        val last = sp.getLong("last_day", -1L)
        val alive = last >= 0L && (last == today || last == today - 1L)
        return PlayerStats(
            xp = sp.getInt("xp", 0),
            solvedTotal = sp.getInt("solved_total", 0),
            flawlessTotal = sp.getInt("flawless_total", 0),
            threeStarTotal = sp.getInt("three_star_total", 0),
            combo = sp.getInt("combo", 0),
            bestCombo = sp.getInt("best_combo", 0),
            streak = if (alive) sp.getInt("streak", 0) else 0,
            bestStreak = sp.getInt("best_streak", 0),
            dailyTotal = sp.getInt("daily_total", 0),
            achievements = HashSet(sp.getStringSet("achievements", emptySet()) ?: emptySet()),
            puzzleSolved = sp.getInt("puzzle_solved", 0),
            puzzleThreeStar = sp.getInt("puzzle_three_star", 0),
            puzzleBestPieces = sp.getInt("puzzle_best_pieces", 0),
            puzzleDaily = sp.getInt("puzzle_daily", 0)
        )
    }

    fun dailyDone(c: Context, playId: String, today: Long): Boolean =
        p(c).getLong("daily_done_$playId", -1L) == today

    /** شناسهٔ (کلید) واژهٔ چالش امروز برای این بازی؛ null اگر هنوز انتخاب نشده. */
    fun dailyPick(c: Context, playId: String, today: Long): String? {
        val raw = p(c).getString("daily_pick_$playId", null) ?: return null
        val i = raw.indexOf('|')
        if (i < 0) return null
        return if (raw.substring(0, i) == today.toString()) raw.substring(i + 1) else null
    }

    fun setDailyPick(c: Context, playId: String, today: Long, wordKey: String) {
        p(c).edit().putString("daily_pick_$playId", "$today|$wordKey").apply()
    }

    /**
     * ثبت یک دور بازی چندگزینه‌ای: XP (۲ به‌ازای هر پاسخ درست + ۵ برای تمام‌کردن دور) و روزهای پیاپی.
     * زنجیرهٔ بی‌خطا و تعداد مرحله‌های حل‌شده را تغییر نمی‌دهد. مقدار XP برگردانده می‌شود.
     */
    @Synchronized
    fun recordPractice(c: Context, correct: Int, total: Int, today: Long = DailyChallenge.dayNumber()): Int {
        if (total <= 0) return 0
        val sp = p(c)
        val last = sp.getLong("last_day", -1L)
        val streak = when {
            last == today -> maxOf(sp.getInt("streak", 1), 1)
            last >= 0L && last == today - 1L -> sp.getInt("streak", 0) + 1
            else -> 1
        }
        val gain = correct * 2 + 5
        sp.edit()
            .putInt("xp", sp.getInt("xp", 0) + gain)
            .putInt("streak", streak)
            .putInt("best_streak", maxOf(sp.getInt("best_streak", 0), streak))
            .putLong("last_day", today)
            .apply()
        return gain
    }

    /**
     * ثبت یک «جورچین نگاره»ی کامل‌شده: XP، روزهای پیاپی، شمارنده‌ها و دستاوردهای تازه.
     * زنجیرهٔ بی‌خطا و تعداد مرحله‌های واژگان را تغییر نمی‌دهد.
     */
    @Synchronized
    fun recordPuzzle(c: Context, pieces: Int, stars: Int, daily: Boolean, today: Long = DailyChallenge.dayNumber()): SolveReward {
        val sp = p(c)
        val before = read(c, today)
        val last = sp.getLong("last_day", -1L)
        val streak = when {
            last == today -> maxOf(sp.getInt("streak", 1), 1)
            last >= 0L && last == today - 1L -> sp.getInt("streak", 0) + 1
            else -> 1
        }
        val bestStreak = maxOf(sp.getInt("best_streak", 0), streak)
        val xpGain = Rewards.xpForPuzzle(pieces, stars, daily)
        val after = before.copy(
            xp = before.xp + xpGain,
            streak = streak,
            bestStreak = bestStreak,
            puzzleSolved = before.puzzleSolved + 1,
            puzzleThreeStar = before.puzzleThreeStar + if (stars >= 3) 1 else 0,
            puzzleBestPieces = maxOf(before.puzzleBestPieces, pieces),
            puzzleDaily = before.puzzleDaily + if (daily) 1 else 0
        )
        val fresh = Achievements.newlyUnlocked(after)
        val ach = HashSet(after.achievements)
        fresh.forEach { ach.add(it.id) }
        sp.edit()
            .putInt("xp", after.xp)
            .putInt("streak", streak)
            .putInt("best_streak", bestStreak)
            .putLong("last_day", today)
            .putInt("puzzle_solved", after.puzzleSolved)
            .putInt("puzzle_three_star", after.puzzleThreeStar)
            .putInt("puzzle_best_pieces", after.puzzleBestPieces)
            .putInt("puzzle_daily", after.puzzleDaily)
            .putStringSet("achievements", ach)
            .apply()
        return SolveReward(
            xp = xpGain,
            combo = before.combo,
            streak = streak,
            newAchievements = fresh.map { it.id },
            levelUp = Rank.levelOf(after.xp) > Rank.levelOf(before.xp),
            rankTitle = Rank.titleOf(Rank.levelOf(after.xp)),
            dailyBonus = daily
        )
    }

    /** ثبت یک مرحلهٔ حل‌شده و برگرداندن پاداش آن. */
    @Synchronized
    fun recordSolve(
        c: Context,
        firstSolve: Boolean,
        flawless: Boolean,
        stars: Int,
        score: Int,
        dailyPlayId: String?,
        today: Long
    ): SolveReward {
        val sp = p(c)
        val before = read(c, today)

        val last = sp.getLong("last_day", -1L)
        val streak = when {
            last == today -> maxOf(sp.getInt("streak", 1), 1)
            last >= 0L && last == today - 1L -> sp.getInt("streak", 0) + 1
            else -> 1
        }
        val bestStreak = maxOf(sp.getInt("best_streak", 0), streak)
        val combo = if (flawless) sp.getInt("combo", 0) + 1 else 0
        val bestCombo = maxOf(sp.getInt("best_combo", 0), combo)

        var dailyBonus = false
        var dailyTotal = sp.getInt("daily_total", 0)
        if (dailyPlayId != null && !dailyDone(c, dailyPlayId, today)) {
            dailyBonus = true
            dailyTotal += 1
        }

        val xpGain = Rewards.xpFor(score, stars, firstSolve, flawless, dailyBonus)
        val after = before.copy(
            xp = before.xp + xpGain,
            solvedTotal = before.solvedTotal + if (firstSolve) 1 else 0,
            flawlessTotal = before.flawlessTotal + if (flawless) 1 else 0,
            threeStarTotal = before.threeStarTotal + if (firstSolve && stars >= 3) 1 else 0,
            combo = combo,
            bestCombo = bestCombo,
            streak = streak,
            bestStreak = bestStreak,
            dailyTotal = dailyTotal
        )
        val fresh = Achievements.newlyUnlocked(after)
        val ach = HashSet(after.achievements)
        fresh.forEach { ach.add(it.id) }

        val ed = sp.edit()
            .putInt("xp", after.xp)
            .putInt("solved_total", after.solvedTotal)
            .putInt("flawless_total", after.flawlessTotal)
            .putInt("three_star_total", after.threeStarTotal)
            .putInt("combo", combo)
            .putInt("best_combo", bestCombo)
            .putInt("streak", streak)
            .putInt("best_streak", bestStreak)
            .putLong("last_day", today)
            .putInt("daily_total", dailyTotal)
            .putStringSet("achievements", ach)
        if (dailyBonus && dailyPlayId != null) ed.putLong("daily_done_$dailyPlayId", today)
        ed.apply()

        return SolveReward(
            xp = xpGain,
            combo = combo,
            streak = streak,
            newAchievements = fresh.map { it.id },
            levelUp = Rank.levelOf(after.xp) > Rank.levelOf(before.xp),
            rankTitle = Rank.titleOf(Rank.levelOf(after.xp)),
            dailyBonus = dailyBonus
        )
    }
}
