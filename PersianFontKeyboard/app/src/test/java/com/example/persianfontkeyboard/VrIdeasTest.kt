package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.dictionary.vr.VrInfo
import com.example.persianfontkeyboard.dictionary.vr.VrSigns
import org.junit.Assert.assertEquals
import org.junit.Test

class VrIdeasTest {
    @Test fun signsSkipSpacesAndKeepSurrogatePairs() {
        assertEquals(listOf(0..1, 3..3), VrSigns.ranges("\uD800\uDFA0 a"))
    }

    @Test fun traceScore() {
        val sign = BooleanArray(100) { it in 40..49 }
        assertEquals(100, VrSigns.score(sign, sign.copyOf(), 10, 0))
        assertEquals(0, VrSigns.score(sign, BooleanArray(100), 10, 0))
    }

    @Test fun rayHitsAColumn() {
        val c = VrInfo.spots[0]
        val hit = VrInfo.hit(c[0] + 3f, 1.6f, c[1], -1f, 0f, 0f)!!
        assertEquals(0, hit.first)
        assertEquals(3f - c[2], hit.second, 1e-3f)
    }

    @Test fun unpracticedSignsComeFirst() {
        assertEquals(listOf("c", "b", "a"), VrSigns.weakFirst(listOf("a", "b", "c", "a"), mapOf("a" to 90, "b" to 20)))
    }

    @Test fun signOfDayRotates() {
        assertEquals("b", VrSigns.ofDay(listOf("b", "a"), 1))
        assertEquals("a", VrSigns.ofDay(listOf("b", "a"), 2))
        assertEquals(null, VrSigns.ofDay(emptyList(), 5))
    }

    @Test
    fun emptyStatueSpotIsTouchableAndHasACard() {
        val c = VrInfo.emptySpots[0]
        val hit = VrInfo.hit(c[0] + 2f, 1.6f, c[1], -1f, 0f, 0f, VrInfo.emptySpots)!!
        assertEquals(0, hit.first)
        assertEquals("جای خالی", VrInfo.cards[c[4].toInt()].first)
    }
}
