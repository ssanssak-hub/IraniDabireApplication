package com.example.persianfontkeyboard.translate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LookAheadMathTest {

    @Test fun percentileNearestRank() {
        val v = (1..100).map { it.toDouble() }
        assertEquals(95.0, LookAheadMath.percentile(v, 0.95), 0.0)
        assertEquals(1.0, LookAheadMath.percentile(v, 0.0), 0.0)
        assertEquals(100.0, LookAheadMath.percentile(v, 1.0), 0.0)
        assertEquals(0.0, LookAheadMath.percentile(emptyList(), 0.95), 0.0)
    }

    @Test fun leadIsDynamicAndClamped() {
        assertEquals(LookAheadMath.DEFAULT_LEAD_SUBTITLE, LookAheadMath.leadSeconds(null, false), 0.0)
        assertEquals(LookAheadMath.DEFAULT_LEAD_DUB, LookAheadMath.leadSeconds(null, true), 0.0)
        // p95 = ۲۰ ثانیه: ۲۰×۱٫۵ + ۱۰
        assertEquals(40.0, LookAheadMath.leadSeconds(20.0, false), 0.001)
        // دوبله حاشیهٔ بیشتر دارد
        assertEquals(50.0, LookAheadMath.leadSeconds(20.0, true), 0.001)
        // خیلی سریع: حداقل ۳۰ ثانیه
        assertEquals(LookAheadMath.MIN_LEAD_SEC, LookAheadMath.leadSeconds(1.0, false), 0.0)
        // خیلی کند: سقف
        assertEquals(LookAheadMath.MAX_LEAD_SEC, LookAheadMath.leadSeconds(1000.0, true), 0.0)
    }

    @Test fun prerollModes() {
        assertEquals(30.0, LookAheadMath.prerollSeconds(false, LookAheadMath.PREROLL_AUTO), 0.0)
        assertEquals(90.0, LookAheadMath.prerollSeconds(true, LookAheadMath.PREROLL_AUTO), 0.0)
        assertTrue(LookAheadMath.prerollSeconds(true, LookAheadMath.PREROLL_SHORT) < LookAheadMath.prerollSeconds(true, LookAheadMath.PREROLL_LONG))
    }

    @Test fun readinessAndThrottle() {
        assertEquals(0.5, LookAheadMath.readiness(15.0, 0.0, 30.0), 0.0001)
        assertEquals(1.0, LookAheadMath.readiness(100.0, 0.0, 30.0), 0.0)
        assertEquals(0.0, LookAheadMath.readiness(-5.0, 0.0, 30.0), 0.0)
        assertEquals(1.0, LookAheadMath.readiness(0.0, 0.0, 0.0), 0.0)
        assertTrue(LookAheadMath.shouldThrottle(100.0, 50.0, 45.0))
        assertFalse(LookAheadMath.shouldThrottle(90.0, 50.0, 45.0))
    }

    @Test fun seekDetection() {
        assertFalse(LookAheadMath.isSeek(10.0, 10.2, 0.2, 1.0, true))
        assertTrue(LookAheadMath.isSeek(10.0, 40.0, 0.2, 1.0, true))
        // مکث: موقعیت نباید جابه‌جا شود
        assertFalse(LookAheadMath.isSeek(10.0, 10.0, 5.0, 1.0, false))
        // سرعت ۴×: پیشروی عادی پرش نیست
        assertFalse(LookAheadMath.isSeek(10.0, 10.8, 0.2, 4.0, true))
    }

    @Test fun dubFitOnlySpeedsUp() {
        assertEquals(1.0, LookAheadMath.dubFitSpeed(3.0, 5.0), 0.0)     // کوتاه‌تر: سکوت، نه کشیدن
        assertEquals(1.2, LookAheadMath.dubFitSpeed(6.0, 5.0), 0.0001)
        assertEquals(1.25, LookAheadMath.dubFitSpeed(20.0, 5.0), 0.0)   // سقف
        assertEquals(1.0, LookAheadMath.dubFitSpeed(0.0, 5.0), 0.0)
    }

    @Test fun originalLevelByMode() {
        assertEquals(0f, LookAheadMath.originalLevel(LookAheadMath.ORIG_MUTE, 0.2f), 0f)
        assertEquals(1f, LookAheadMath.originalLevel(LookAheadMath.ORIG_KEEP, 0.2f), 0f)
        assertEquals(0.2f, LookAheadMath.originalLevel(LookAheadMath.ORIG_DUCK, 0.2f), 0f)
    }

    @Test fun latencyTracker() {
        val t = LatencyTracker(capacity = 5)
        assertNull(t.p95())
        t.record(1.0); t.record(2.0)
        assertNull(t.p95())                    // کمتر از سه نمونه
        t.record(3.0)
        assertNotNull(t.p95())
        repeat(10) { t.record(10.0) }
        assertEquals(10.0, t.p95()!!, 0.0)     // فقط پنج نمونهٔ آخر می‌ماند
        t.record(Double.NaN); t.record(-1.0)   // نمونهٔ نامعتبر نادیده گرفته می‌شود
        assertEquals(10.0, t.p95()!!, 0.0)
    }

    @Test fun languagePolicy() {
        // هر زبانی: همان متن اصلی
        assertEquals("hello", SubtitleLangPolicy.pick("hello", "سلام", "en", "fa", true, true, CaptionMix.SHOW_TRANSLATED)!!.primary)
        // فقط زبان انتخابی: تا ترجمه نیامده هیچ
        assertNull(SubtitleLangPolicy.pick("hello", null, "en", "fa", false, true, CaptionMix.SHOW_TRANSLATED))
        // ترجمهٔ آماده: فقط ترجمه (حتی اگر حالت دوزبانه انتخاب شده باشد)
        val c = SubtitleLangPolicy.pick("hello", "سلام", "en", "fa", false, true, CaptionMix.SHOW_BILINGUAL)!!
        assertEquals("سلام", c.primary); assertNull(c.secondary)
        // متن از قبل به زبان مقصد است
        assertEquals("hi", SubtitleLangPolicy.pick("hi", null, "en", "en", false, true, CaptionMix.SHOW_TRANSLATED)!!.primary)
        // بدون محدودیت: تا آماده‌شدن ترجمه، متن اصلی
        assertEquals("hello", SubtitleLangPolicy.pick("hello", null, "en", "fa", false, false, CaptionMix.SHOW_TRANSLATED)!!.primary)
        assertFalse(SubtitleLangPolicy.canShowPartial("en", "fa", false, true))
        assertTrue(SubtitleLangPolicy.canShowPartial("fa", "fa", false, true))
        assertTrue(SubtitleLangPolicy.canShowPartial("en", "fa", true, true))
    }

    @Test fun advancedCapsAndVeryLongPreroll() {
        // سقف پیش‌فرض ۲۴۰ بی‌تغییر؛ دوبلهٔ پیشرفته تا ۶۰۰
        assertEquals(240.0, LookAheadMath.leadSeconds(1000.0, true), 0.0)
        assertEquals(600.0, LookAheadMath.leadSeconds(1000.0, true, LookAheadMath.MAX_LEAD_ADVANCED_SEC), 0.0)
        assertEquals(600.0, LookAheadMath.prerollSeconds(true, LookAheadMath.PREROLL_VERY_LONG), 0.0)
        assertTrue(LookAheadMath.prerollSeconds(true, LookAheadMath.PREROLL_LONG) < LookAheadMath.prerollSeconds(true, LookAheadMath.PREROLL_VERY_LONG))
    }
}
