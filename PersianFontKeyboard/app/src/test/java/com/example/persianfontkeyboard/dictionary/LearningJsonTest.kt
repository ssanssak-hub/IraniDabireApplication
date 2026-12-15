package com.example.persianfontkeyboard.dictionary

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LearningJsonTest {

    private val valid = setOf("OLD_PERSIAN", "PAHLAVI")

    @Test
    fun confusionsRoundTrip() {
        val src = listOf(LearningCore.Confusion("OLD_PERSIAN", "a", "b", 4))
        val back = LearningJson.confusionsFromJson(LearningJson.confusionsToJson(src), valid)
        assertEquals(1, back.size)
        assertEquals("a", back[0].wrong)
        assertEquals("b", back[0].right)
        assertEquals(4, back[0].count)
    }

    @Test
    fun badConfusionsAreSkippedNotFatal() {
        val json = JsonParser.parseString(
            """[
              {"script":"OLD_PERSIAN","wrong":"a","right":"b","count":2},
              {"script":"NOPE","wrong":"a","right":"b","count":2},
              {"script":"OLD_PERSIAN","wrong":"a","right":"a","count":2},
              {"script":"OLD_PERSIAN","wrong":"a","right":"b","count":0},
              {"script":"OLD_PERSIAN","wrong":"a\u0001x","right":"b","count":3},
              {"script":"OLD_PERSIAN","wrong":"","right":"b","count":3},
              {"script":"OLD_PERSIAN","wrong":"1234567890123456789","right":"b","count":3},
              {"script":"OLD_PERSIAN"},
              "junk"
            ]"""
        )
        val list = LearningJson.confusionsFromJson(json, valid)
        assertEquals(1, list.size)
        assertEquals(2, list[0].count)
        assertTrue(LearningJson.confusionsFromJson(null, valid).isEmpty())
        assertTrue(LearningJson.confusionsFromJson(JsonObject(), valid).isEmpty())
    }

    @Test
    fun progressRoundTripAndSorted() {
        val e1 = LearningCore.Event(2000, "S", "AR", "OLD_PERSIAN", 7, 10, 0.5f, 2)
        val e2 = LearningCore.Event(1000, "C", "AR", "OLD_PERSIAN", 0, 0, -1f, 0)
        val back = LearningJson.progressFromJson(LearningJson.progressToJson(listOf(e1, e2)))
        assertEquals(2, back.size)
        assertEquals(1000L, back[0].ts)                 // مرتب به ترتیب زمان
        assertEquals(0.5f, back[1].conf, 1e-6f)
        assertEquals(2, back[1].low)
    }

    @Test
    fun badProgressIsSanitized() {
        val json = JsonParser.parseString(
            """[
              {"ts":5,"kind":"S","feature":"AR","script":"X","signs":10,"conf":7.5,"low":1},
              {"ts":5,"kind":"Z","feature":"AR","script":"X","signs":10,"conf":0.5,"low":1},
              {"ts":-1,"kind":"S","feature":"AR","script":"X","signs":10,"conf":0.5,"low":1},
              {"ts":5,"kind":"S","feature":"AR","script":"X","signs":3,"conf":0.5,"low":9},
              {"ts":5,"kind":"S","feature":"AR","script":"X","signs":999999,"conf":0.5,"low":0},
              {"ts":5,"kind":"S","feature":"","script":"X","signs":3,"conf":0.5,"low":0}
            ]"""
        )
        val list = LearningJson.progressFromJson(json)
        assertEquals(1, list.size)
        assertEquals(-1f, list[0].conf, 1e-6f)          // اطمینان خارج از بازه ← نامعلوم
        assertTrue(LearningJson.progressFromJson(JsonArray()).isEmpty())
    }
}
