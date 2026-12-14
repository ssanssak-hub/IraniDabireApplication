package com.example.persianfontkeyboard.glyphrender

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** بخش خالص موتور رندر خودکار حروف: تقسیم به حرف، جهت، تشخیص خط و ماسک‌ها (بدون اندروید). */
class GlyphClustersTest {

    @Test fun cleanRemovesDirectionControls() {
        assertEquals("ab", GlyphClusters.clean("\u202Eab\u202C\u200F "))
    }

    @Test fun splitsLatinLetters() {
        val c = GlyphClusters.split("abc")
        assertEquals(listOf("a", "b", "c"), c.map { it.text })
    }

    @Test fun spacesAreNotLetters() {
        assertEquals(listOf("a", "b"), GlyphClusters.split("a b").map { it.text })
    }

    @Test fun combiningMarkAttachesToBase() {
        // a + COMBINING ACUTE ACCENT
        val c = GlyphClusters.split("a\u0301b")
        assertEquals(2, c.size)
        assertEquals("a\u0301", c[0].text)
    }

    @Test fun arabicHarakatAttach() {
        val c = GlyphClusters.split("\u0628\u064E\u0631")   // بَر
        assertEquals(2, c.size)
        assertEquals("\u0628\u064E", c[0].text)
    }

    @Test fun surrogatePairIsOneLetter() {
        val c = GlyphClusters.split("\uD800\uDF80\uD800\uDF81")   // پارسی باستان
        assertEquals(2, c.size)
        assertEquals(2, c[0].text.length)
    }

    @Test fun zwnjAttachesToPrevious() {
        val c = GlyphClusters.split("\u0645\u200C\u06CC")
        assertEquals(2, c.size)
    }

    @Test fun directionFollowsFirstStrong() {
        assertTrue(GlyphClusters.firstStrongRtl("\u0633\u0644\u0627\u0645"))
        assertFalse(GlyphClusters.firstStrongRtl("salam"))
        assertFalse(GlyphClusters.firstStrongRtl("123"))
        assertFalse(GlyphClusters.firstStrongRtl("1 abc \u0633"))
    }

    @Test fun detectsScripts() {
        assertTrue(GlyphClusters.looksLatin("Hello, world"))
        assertFalse(GlyphClusters.looksLatin("\u0633\u0644\u0627\u0645"))
        assertTrue(GlyphClusters.looksPersianArabic("\u0633\u0644\u0627\u0645 \u06CC\u06A9"))
        assertFalse(GlyphClusters.looksPersianArabic("\u0633\u0644\u0627\u0645 abc"))
    }

    @Test fun wordsSplitOnWhitespaceAndNewlines() {
        assertEquals(listOf("a", "b", "c"), GlyphClusters.words(" a  b\nc "))
    }

    // ---- MaskOps

    @Test fun binarizeTakesMinorityAsInk() {
        // زمینهٔ روشن با چند پیکسل تیره
        val bright = IntArray(100) { 230 }
        for (i in 10..14) bright[i] = 20
        val m1 = MaskOps.binarize(bright)
        assertTrue(m1[10]); assertFalse(m1[50])
        // زمینهٔ تیره با چند پیکسل روشن (سنگ‌نبشته)
        val dark = IntArray(100) { 30 }
        for (i in 10..14) dark[i] = 220
        val m2 = MaskOps.binarize(dark)
        assertTrue(m2[10]); assertFalse(m2[50])
    }

    @Test fun inkBoxAndFit() {
        val w = 20; val h = 10
        val mask = BooleanArray(w * h)
        for (y in 3..6) for (x in 5..14) mask[y * w + x] = true
        val box = MaskOps.inkBox(mask, w, h)
        assertNotNull(box)
        assertEquals(10, box!!.w); assertEquals(4, box.h)
        val out = MaskOps.fit(mask, w, box, 40, 16)
        assertTrue(out.any { it })
        // حاشیه خالی می‌ماند
        for (x in 0 until 40) assertFalse(out[x])
    }

    @Test fun emptyMaskHasNoBox() {
        assertNull(MaskOps.inkBox(BooleanArray(25), 5, 5))
    }

    @Test fun percentIsClamped() {
        assertEquals(1, MaskOps.percent(0f))
        assertEquals(99, MaskOps.percent(1f))
        assertEquals(50, MaskOps.percent(0.5f))
    }
}
