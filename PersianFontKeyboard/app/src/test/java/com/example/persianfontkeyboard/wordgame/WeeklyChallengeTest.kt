package com.example.persianfontkeyboard.wordgame

import com.example.persianfontkeyboard.wordgame.domain.WeeklyChallenge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WeeklyChallengeTest {
    @Test fun weekStartsOnMonday() {
        // ۱۹۷۰-۰۱-۰۵ دوشنبه بود (روز ۴)؛ روز ۳ (یکشنبه) هنوز هفتهٔ قبل است
        assertEquals(WeeklyChallenge.weekNumber(0), WeeklyChallenge.weekNumber(3))
        assertEquals(WeeklyChallenge.weekNumber(4), WeeklyChallenge.weekNumber(10))
        assertTrue(WeeklyChallenge.weekNumber(11) > WeeklyChallenge.weekNumber(10))
    }

    @Test fun pickIsDeterministicDistinctAndSorted() {
        val a = WeeklyChallenge.pickIndices(2500, "fa|x", 100, 5)
        val b = WeeklyChallenge.pickIndices(2500, "fa|x", 100, 5)
        assertEquals(a, b)
        assertEquals(WeeklyChallenge.SIZE, a.size)
        assertEquals(a.distinct().size, a.size)
        assertEquals(a.sorted(), a)
    }

    @Test fun smallSetsReturnWhatTheyHave() {
        assertEquals(listOf(0, 1, 2), WeeklyChallenge.pickIndices(1, "p", 3, 0))
        assertTrue(WeeklyChallenge.pickIndices(1, "p", 0, 0).isEmpty())
    }
}
