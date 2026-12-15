package com.example.persianfontkeyboard.dictionary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** هستهٔ داشبورد یادگیری: رشته، آمار بخش‌ها، روند، ماتریس اشتباه و پیشنهادها (بدون اندروید). */
class LearningCoreTest {

    private fun ev(ts: Long, kind: String = "S", feature: String = "AR", signs: Int = 10, conf: Float = 0.8f, low: Int = 0) =
        LearningCore.Event(ts, kind, feature, "OLD_PERSIAN", 0, signs, conf, low)

    @Test
    fun streakCountsBackFromTodayOrYesterday() {
        assertEquals(3, LearningCore.streak(setOf(8L, 9L, 10L), 10))
        assertEquals(2, LearningCore.streak(setOf(8L, 9L), 10))   // امروز هنوز نیست، ولی دیروز بوده
        assertEquals(0, LearningCore.streak(setOf(7L, 8L), 10))   // دو روز وقفه
        assertEquals(1, LearningCore.streak(setOf(3L, 10L), 10))
        assertEquals(0, LearningCore.streak(emptySet(), 10))
    }

    @Test
    fun dayIndexRespectsTimezoneAndNegativeTimes() {
        assertEquals(0L, LearningCore.dayIndex(0L, 0L))
        assertEquals(1L, LearningCore.dayIndex(23L * 3_600_000L, 2L * 3_600_000L))
        assertEquals(-1L, LearningCore.dayIndex(-1L, 0L))
    }

    @Test
    fun weekBarsMarkActiveDays() {
        assertEquals("░░░░░██", LearningCore.weekBars(setOf(9L, 10L), 10))
        assertEquals("███████", LearningCore.weekBars((4L..10L).toSet(), 10))
    }

    @Test
    fun byFeatureWeightsConfidenceBySigns() {
        val list = listOf(
            ev(1, feature = "AR", signs = 10, conf = 0.9f),
            ev(2, feature = "AR", signs = 30, conf = 0.5f),
            ev(3, kind = "C", feature = "AR"),
            ev(4, feature = "PHOTO", signs = 5, conf = -1f)
        )
        val s = LearningCore.byFeature(list)
        assertEquals("AR", s[0].feature)
        assertEquals(2, s[0].sessions)
        assertEquals(40, s[0].signs)
        assertEquals(1, s[0].corrections)
        assertEquals(0.6f, s[0].avgConf!!, 1e-4f)            // (0.9*10 + 0.5*30) / 40
        assertEquals(0.025f, s[0].correctionRate, 1e-4f)
        assertNull(s[1].avgConf)                              // اطمینان نامعلوم
    }

    @Test
    fun confidenceTrendNeedsFourSessions() {
        assertNull(LearningCore.confidenceTrend(listOf(ev(1), ev(2), ev(3))))
        val up = listOf(ev(1, conf = 0.4f), ev(2, conf = 0.4f), ev(3, conf = 0.8f), ev(4, conf = 0.8f))
        assertEquals(0.4f, LearningCore.confidenceTrend(up)!!, 1e-4f)
        val down = up.reversed()
        assertEquals(-0.4f, LearningCore.confidenceTrend(down)!!, 1e-4f)
    }

    @Test
    fun pairTrackerPairsWrongAndRightInEitherOrder() {
        val t1 = LearningCore.PairTracker(15_000)
        assertNull(t1.onUnlearn("S", "x", 0))
        assertEquals("x" to "y", t1.onLearn("S", "y", 5_000))
        assertNull(t1.onLearn("S", "z", 6_000))               // جفت قبلی مصرف شد

        val t2 = LearningCore.PairTracker(15_000)
        assertNull(t2.onLearn("S", "y", 0))
        assertEquals("x" to "y", t2.onUnlearn("S", "x", 1_000))
    }

    @Test
    fun pairTrackerRejectsLateSameTextAndOtherScript() {
        val t = LearningCore.PairTracker(15_000)
        t.onUnlearn("S", "x", 0)
        assertNull(t.onLearn("S", "y", 20_000))               // خارج از پنجره
        val t2 = LearningCore.PairTracker(15_000)
        t2.onUnlearn("S", "x", 0)
        assertNull(t2.onLearn("S", "x", 1_000))               // همان حرف
        val t3 = LearningCore.PairTracker(15_000)
        t3.onUnlearn("A", "x", 0)
        assertNull(t3.onLearn("B", "y", 1_000))               // دبیرهٔ دیگر
    }

    @Test
    fun confusionsParseSortAndTrim() {
        val m = HashMap<String, Int>()
        m[LearningCore.confKey("A", "x", "y")] = 2
        m[LearningCore.confKey("A", "p", "q")] = 5
        m["broken"] = 9
        m[LearningCore.confKey("A", "m", "n")] = 0
        val list = LearningCore.parseConf(m)
        assertEquals(2, list.size)
        assertEquals("p", list[0].wrong)
        assertEquals(5, list[0].count)
        LearningCore.trimConf(m, 2)
        assertEquals(2, m.size)
        assertTrue(m.containsKey("broken"))
    }

    @Test
    fun tipsFollowPriorityAndAreCapped() {
        assertEquals(listOf(LearningCore.Tip.START), LearningCore.tips(0, false, 0, emptyList(), 0, 0))
        val low = listOf(LearningCore.FeatureStat("AR", 3, 20, 0.4f, 8))
        val tips = LearningCore.tips(3, false, 5, low, 4, 10)
        assertEquals(3, tips.size)
        assertEquals(LearningCore.Tip.STREAK_RISK, tips[0])
        assertEquals(LearningCore.Tip.REVIEW_DUE, tips[1])
        assertEquals(LearningCore.Tip.LOW_CONFIDENCE, tips[2])
        val ok = listOf(LearningCore.FeatureStat("AR", 3, 20, 0.9f, 0))
        assertEquals(listOf(LearningCore.Tip.KEEP_GOING), LearningCore.tips(2, true, 0, ok, 0, 3))
        assertNotNull(tips)
    }
}
