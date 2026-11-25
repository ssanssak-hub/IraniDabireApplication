package com.example.persianfontkeyboard.dictionary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** جدول مشترک CSV / Excel / Word: سرستون انگلیسی و فارسی، جدول بدون سرستون و متن آزاد. */
class DictionaryCsvTableTest {

    @Test fun csvStillParsesWithEnglishHeader() {
        val w = DictionaryCsv.parse("term,farsi,english,tags\r\nabc,الف,a,\"x | y\"\r\n")
        assertEquals(1, w.size)
        assertEquals("abc", w[0].term)
        assertEquals("الف", w[0].farsi)
        assertEquals(listOf("x", "y"), w[0].tags)
    }

    @Test fun csvWithoutTermHeaderIsStillRejected() {
        assertTrue(DictionaryCsv.parse("a,b\n1,2\n").isEmpty())
    }

    @Test fun persianHeadersAreRecognised() {
        val rows = listOf(
            listOf("واژه", "معنی", "آوانگاری", "یادداشت‌ها"),
            listOf("نام", "name", "nām", "قدیمی")
        )
        val w = DictionaryCsv.parseTable(rows)
        assertEquals("نام", w[0].term)
        assertEquals("name", w[0].farsi)
        assertEquals("nām", w[0].phonetic)
        assertEquals("قدیمی", w[0].notes)
    }

    @Test fun arabicYehAndZwnjInHeaderAreNormalised() {
        val rows = listOf(listOf("كلمه", "ريشه\u200cشناسي"), listOf("a", "b"))
        val w = DictionaryCsv.parseTable(rows)
        assertEquals("a", w[0].term)
        assertEquals("b", w[0].etymology)
    }

    @Test fun headerlessTableUsesFirstThreeColumns() {
        val rows = listOf(listOf("sun", "خورشید", "sun"), listOf("moon", "ماه", ""))
        assertTrue(DictionaryCsv.parseTable(rows).isEmpty()) // CSV: بدون سرستون پذیرفته نمی‌شود
        val w = DictionaryCsv.parseTable(rows, headerless = true)
        assertEquals(2, w.size)
        assertEquals("sun", w[0].term)
        assertEquals("خورشید", w[0].farsi)
        assertEquals("ماه", w[1].farsi)
        assertNull(w[1].english)
    }

    @Test fun partlyKnownHeadersTakeFirstUnknownColumnAsTerm() {
        val rows = listOf(listOf("Entry no", "معنی"), listOf("tree", "درخت"))
        val w = DictionaryCsv.parseTable(rows, headerless = true)
        assertEquals("tree", w[0].term)
        assertEquals("درخت", w[0].farsi)
    }

    @Test fun multilineCellSplitsIntoList() {
        val rows = listOf(listOf("term", "farsi", "examples"), listOf("a", "b", "یک\nدو | سه"))
        assertEquals(listOf("یک", "دو", "سه"), DictionaryCsv.parseTable(rows)[0].examples)
    }

    @Test fun customColumnsSurvive() {
        val rows = listOf(listOf("term", "farsi", "custom:منبع"), listOf("a", "b", "کتاب"))
        assertEquals(mapOf("منبع" to "کتاب"), DictionaryCsv.parseTable(rows)[0].custom)
    }

    @Test fun freeLinesBecomeTable() {
        val t = DictionaryCsv.tableFromLines(listOf("آب = water", "", "نان - bread", "no separator here", "sun\tخورشید"))
        assertEquals(listOf("term", "farsi"), t[0])
        assertEquals(listOf("آب", "water"), t[1])
        assertEquals(listOf("نان", "bread"), t[2])
        assertEquals(listOf("sun", "خورشید"), t[3])
        assertEquals(4, t.size)
    }
}
