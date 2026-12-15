package com.example.persianfontkeyboard.dictionary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** بازرتبه‌بندی خوانش با ماتریس اشتباه (بدون اندروید). */
class LearningRerankTest {

    private val boosts = mapOf("a" to mapOf("b" to 0.05f))

    @Test
    fun closeRightLetterOvertakesWrongTop() {
        val r = LearningRerank.rerank(listOf("a", "b", "c"), listOf(0.80f, 0.78f, 0.50f), boosts)
        assertEquals(0.80f, r[0], 1e-6f)
        assertEquals(0.83f, r[1], 1e-6f)          // 0.78 + 0.05
        assertEquals(0.50f, r[2], 1e-6f)          // در ماتریس نیست
        assertTrue(r[1] > r[0])
    }

    @Test
    fun farRightLetterIsNotTouched() {
        val r = LearningRerank.rerank(listOf("a", "b"), listOf(0.80f, 0.60f), boosts)   // فاصله 0.2 > 0.15
        assertEquals(0.60f, r[1], 1e-6f)
    }

    @Test
    fun unchangedWhenTopNotInMatrixOrBadInput() {
        val s = listOf(0.7f, 0.69f)
        assertEquals(s, LearningRerank.rerank(listOf("x", "b"), s, boosts))
        assertEquals(s, LearningRerank.rerank(listOf("a"), s, boosts))
        assertEquals(s, LearningRerank.rerank(listOf("a", "b"), s, emptyMap()))
    }

    @Test
    fun scoreIsCappedAtOne() {
        val r = LearningRerank.rerank(listOf("a", "b"), listOf(1.0f, 0.98f), boosts)
        assertEquals(1.0f, r[1], 1e-6f)
    }

    @Test
    fun boostGrowsWithCountUpToCap() {
        val confs = listOf(
            LearningCore.Confusion("S", "a", "b", 2),
            LearningCore.Confusion("S", "a", "c", 50),
            LearningCore.Confusion("OTHER", "a", "d", 9)
        )
        val m = LearningRerank.boostsFor(confs, "S")
        assertEquals(0.024f, m["a"]!!["b"]!!, 1e-6f)
        assertEquals(0.06f, m["a"]!!["c"]!!, 1e-6f)    // سقف ۵ بار
        assertEquals(null, m["a"]!!["d"])               // دبیرهٔ دیگر
    }
}
