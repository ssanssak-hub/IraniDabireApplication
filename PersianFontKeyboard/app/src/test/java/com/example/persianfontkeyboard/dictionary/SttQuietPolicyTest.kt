package com.example.persianfontkeyboard.dictionary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** آزمون منطق «حالت بی‌پنجره»ی موتور تبدیل صدا به متن. */
class SttQuietPolicyTest {
    @Test
    fun visible_filtersByMatchAndLimitsCount() {
        val scores = listOf(1.0f, 0.8f, 0.6f, 0.3f)
        assertEquals(listOf(0, 1, 2), SttQuietPolicy.visible(scores, 50, 5))
        assertEquals(listOf(0, 1), SttQuietPolicy.visible(scores, 50, 2))
        assertEquals(listOf(0, 1, 2, 3), SttQuietPolicy.visible(scores, 0, 8))
    }

    @Test
    fun visible_keepsBestWhenNothingReachesLimit() {
        assertEquals(listOf(0), SttQuietPolicy.visible(listOf(0.2f, 0.1f), 70, 5))
        assertTrue(SttQuietPolicy.visible(emptyList(), 0, 5).isEmpty())
    }

    @Test
    fun autoPick_followsModeAndThreshold() {
        assertFalse(SttQuietPolicy.autoPick(SttQuietPolicy.ASK, 50, 1f))
        assertTrue(SttQuietPolicy.autoPick(SttQuietPolicy.ALWAYS_BEST, 99, 0.1f))
        assertTrue(SttQuietPolicy.autoPick(SttQuietPolicy.AUTO_IF_SURE, 80, 0.8f))
        assertFalse(SttQuietPolicy.autoPick(SttQuietPolicy.AUTO_IF_SURE, 80, 0.79f))
    }
}
