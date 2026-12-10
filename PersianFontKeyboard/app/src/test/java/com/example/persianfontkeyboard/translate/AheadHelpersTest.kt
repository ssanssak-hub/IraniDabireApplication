package com.example.persianfontkeyboard.translate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AheadHelpersTest {

    @Test
    fun retryDelayGrowsAndCaps() {
        assertEquals(1_500L, TranslateRetry.delayMs(1))
        assertEquals(3_000L, TranslateRetry.delayMs(2))
        assertEquals(6_000L, TranslateRetry.delayMs(3))
        assertEquals(30_000L, TranslateRetry.delayMs(20))
    }

    @Test
    fun contextWrapAndUnwrap() {
        val w = TranslateContext.wrap(listOf("Hello.", "How are you?"), "Fine.")
        assertEquals(2, w.previousCount)
        val answer = "سلام.\n${TranslateContext.MARK}\nحال شما چطور است؟\n${TranslateContext.MARK}\nخوبم."
        assertEquals("خوبم.", TranslateContext.unwrap(answer, 2))
    }

    @Test
    fun contextUnwrapFailsWhenSeparatorLost() {
        assertNull(TranslateContext.unwrap("فقط یک جمله", 2))
    }

    @Test
    fun contextWithoutPreviousIsPlain() {
        val w = TranslateContext.wrap(emptyList(), "Hi")
        assertEquals(0, w.previousCount)
        assertEquals("Hi", w.text)
        assertEquals("x", TranslateContext.unwrap("x", 0))
    }

    @Test
    fun hallucinationFilter() {
        assertTrue(AsrHallucinationFilter.isLikelyHallucination("Thanks for watching!", 2.0))
        assertTrue(AsrHallucinationFilter.isLikelyHallucination("la la la la la la la la la la", 4.0))
        assertFalse(AsrHallucinationFilter.isLikelyHallucination("We should leave before it gets dark.", 3.0))
    }

    @Test
    fun partialCachePlanFiresByMediaTimeAndNotWhenClean() {
        val p = PartialCachePlan(everyMediaSec = 120.0, everyWallMs = 90_000L)
        assertFalse(p.due(500.0, 1_000L, dirty = false))
        assertFalse(p.due(60.0, 1_000L, dirty = true))
        assertTrue(p.due(130.0, 2_000L, dirty = true))
        p.markSaved(130.0, 2_000L)
        assertFalse(p.due(200.0, 3_000L, dirty = true))
        assertTrue(p.due(200.0, 100_000L, dirty = true))
    }
}
