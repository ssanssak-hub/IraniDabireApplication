package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** انتخاب بهترین لینک، وضعیت کانال، شماره‌گیری، ژست‌ها و جستجوی ±۱۰ ثانیه (بدون اندروید). */
class SatSmartTest {

    private fun p(i: Int, st: Int, ms: Long, h: Int = 0) = SatProbe(i, st, ms, h)

    @Test fun bestPicksFastestHealthyLink() {
        val r = SatPick.best(listOf(p(0, SatPick.DEAD, 50), p(1, SatPick.OK, 900), p(2, SatPick.OK, 200)))
        assertEquals(2, r)
    }

    @Test fun bestPrefersHigherQualityWhenLatencyIsClose() {
        // ۲۰۰ و ۳۰۰ میلی‌ثانیه: ۳۰۰ ≤ ۲۰۰×۱٫۵+۳۰۰ پس کیفیت بالاتر برنده است
        val r = SatPick.best(listOf(p(0, SatPick.OK, 200, 480), p(1, SatPick.OK, 300, 1080)))
        assertEquals(1, r)
        // ولی لینک خیلی کند با کیفیت بالا برنده نیست
        val r2 = SatPick.best(listOf(p(0, SatPick.OK, 200, 480), p(1, SatPick.OK, 3000, 1080)))
        assertEquals(0, r2)
    }

    @Test fun bestFallsBackToUnknownThenFallback() {
        assertEquals(1, SatPick.best(listOf(p(0, SatPick.DEAD, 10), p(1, SatPick.UNKNOWN, 0), p(2, SatPick.UNKNOWN, 0))))
        assertEquals(7, SatPick.best(listOf(p(0, SatPick.DEAD, 10)), 7))
        assertEquals(3, SatPick.best(emptyList(), 3))
    }

    @Test fun itemStateRules() {
        assertEquals(SatPick.OK, SatPick.itemState(listOf(SatPick.DEAD, SatPick.OK)))
        assertEquals(SatPick.UNKNOWN, SatPick.itemState(emptyList()))
        assertEquals(SatPick.UNKNOWN, SatPick.itemState(listOf(SatPick.UNKNOWN, SatPick.UNKNOWN)))
        // تک‌لینک مرده = کانال مرده
        assertEquals(SatPick.DEAD, SatPick.itemState(listOf(SatPick.DEAD)))
        // دو لینک، فقط یکی سنجیده‌شده و مرده → هنوز نامشخص
        assertEquals(SatPick.UNKNOWN, SatPick.itemState(listOf(SatPick.DEAD, SatPick.UNKNOWN)))
        assertEquals(SatPick.DEAD, SatPick.itemState(listOf(SatPick.DEAD, SatPick.DEAD, SatPick.UNKNOWN)))
    }

    @Test fun numberEntryCollectsAndCommits() {
        val e = TvNumberEntry(1500L, 3)
        assertEquals("1", e.press(1, 0))
        assertEquals("12", e.press(2, 500))
        assertFalse(e.due(1000))
        assertTrue(e.due(2100))
        assertEquals(11, e.commit(50)) // شمارهٔ ۱۲ ← اندیس ۱۱
        assertTrue(e.isEmpty)
    }

    @Test fun numberEntryRestartsAfterPauseAndRejectsOutOfRange() {
        val e = TvNumberEntry(1500L, 4)
        e.press(9, 0)
        assertEquals("5", e.press(5, 5000)) // مکث طولانی: از نو
        assertEquals(-1, e.commit(3)) // ۵ > ۳
        e.press(0, 0)
        assertEquals(-1, e.commit(10)) // ۰ نامعتبر
    }

    @Test fun numberEntryFullIsDueImmediately() {
        val e = TvNumberEntry(1500L, 2)
        e.press(1, 0); e.press(2, 10)
        assertTrue(e.isFull)
        assertTrue(e.due(11))
    }

    @Test fun gestureMath() {
        // انگشت ۸۰٪ ارتفاع بالا = +۱
        assertEquals(1f, TvGestureMath.fractionDelta(-800f, 1000f), 0.001f)
        assertEquals(-0.5f, TvGestureMath.fractionDelta(400f, 1000f), 0.001f)
        assertEquals(0f, TvGestureMath.fractionDelta(10f, 0f), 0f)
        assertEquals(1f, TvGestureMath.brightness(0.9f, 0.5f), 0f)
        assertEquals(0.02f, TvGestureMath.brightness(0.1f, -0.5f), 0f)
        assertEquals(15, TvGestureMath.volumeIndex(15, 1.4f))
        assertEquals(0, TvGestureMath.volumeIndex(15, -1f))
        assertEquals(8, TvGestureMath.volumeIndex(15, 0.5f))
        assertEquals(TvGestureMath.Zone.LEFT, TvGestureMath.zone(100f, 1000f))
        assertEquals(TvGestureMath.Zone.CENTER, TvGestureMath.zone(500f, 1000f))
        assertEquals(TvGestureMath.Zone.RIGHT, TvGestureMath.zone(900f, 1000f))
    }

    @Test fun seekMath() {
        assertEquals(-1L, TvSeekMath.target(5000, 10_000, 0))
        assertEquals(0L, TvSeekMath.target(5000, -10_000, 60_000))
        assertEquals(15_000L, TvSeekMath.target(5000, 10_000, 60_000))
        assertEquals(60_000L, TvSeekMath.target(55_000, 10_000, 60_000))
        assertTrue(TvSeekMath.reachesLiveEdge(58_000, 60_000))
        assertFalse(TvSeekMath.reachesLiveEdge(20_000, 60_000))
        assertFalse(TvSeekMath.reachesLiveEdge(20_000, 0))
    }
}
