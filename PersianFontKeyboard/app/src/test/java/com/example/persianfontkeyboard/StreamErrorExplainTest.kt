package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamErrorExplainTest {

    @Test
    fun clockSkewIsComputedFromServerDate() {
        assertEquals(240L, StreamErrorExplain.skewSec(1_000_000L, 1_240_000L))
        assertEquals(0L, StreamErrorExplain.skewSec(0L, 1_240_000L))
        assertTrue(StreamErrorExplain.isClockSkewed(-21L))
        assertFalse(StreamErrorExplain.isClockSkewed(20L))
    }

    @Test
    fun skewTextPicksReadableUnit() {
        assertEquals("45 ثانیه", StreamErrorExplain.skewText(45L, false))
        assertEquals("4 دقیقه", StreamErrorExplain.skewText(-240L, false))
        assertEquals("2 hours", StreamErrorExplain.skewText(7_200L, true))
    }

    @Test
    fun parsesHttpDateHeader() {
        assertEquals(784_111_777_000L, StreamErrorExplain.parseHttpDate("Sun, 06 Nov 1994 08:49:37 GMT"))
        assertEquals(0L, StreamErrorExplain.parseHttpDate("not a date"))
        assertEquals(0L, StreamErrorExplain.parseHttpDate(null))
    }

    @Test
    fun badClockBeatsEveryHttpExplanation() {
        val e = StreamErrorExplain.explain(403, 240L, vpnOn = true, hasOtherLinks = true, en = false)
        assertNotNull(e)
        assertEquals(StreamFixAction.DATE_SETTINGS, e!!.actions.first())
        assertTrue(e.title.contains("4 دقیقه"))
    }

    @Test
    fun forbiddenWithVpnSuggestsChangingVpn() {
        val e = StreamErrorExplain.explain(403, 2L, vpnOn = true, hasOtherLinks = true, en = false)!!
        assertTrue(e.title.contains("VPN"))
        assertEquals(listOf(StreamFixAction.CHANGE_VPN, StreamFixAction.OTHER_LINK, StreamFixAction.REFRESH_LINKS), e.actions)
    }

    @Test
    fun forbiddenWithoutVpnOffersRefreshAndCredentials() {
        val e = StreamErrorExplain.explain(401, 0L, vpnOn = false, hasOtherLinks = false, en = true)!!
        assertEquals(listOf(StreamFixAction.REFRESH_LINKS, StreamFixAction.CREDENTIALS), e.actions)
    }

    @Test
    fun notFoundMeansExpiredLink() {
        val e = StreamErrorExplain.explain(404, 0L, vpnOn = false, hasOtherLinks = true, en = false)!!
        assertEquals(listOf(StreamFixAction.REFRESH_LINKS, StreamFixAction.OTHER_LINK), e.actions)
    }

    @Test
    fun serverErrorsAreRetriable() {
        val e = StreamErrorExplain.explain(503, 0L, vpnOn = false, hasOtherLinks = false, en = true)!!
        assertEquals(listOf(StreamFixAction.RETRY), e.actions)
    }

    @Test
    fun unknownCodesGiveNoExplanation() {
        assertNull(StreamErrorExplain.explain(0, 0L, vpnOn = false, hasOtherLinks = true, en = false))
        assertNull(StreamErrorExplain.explain(200, 0L, vpnOn = true, hasOtherLinks = true, en = false))
        // ساعت خراب با کد 5xx مربوط به ساعت نیست: همان توضیح خطای سرور
        assertEquals(listOf(StreamFixAction.RETRY), StreamErrorExplain.explain(503, 500L, vpnOn = false, hasOtherLinks = false, en = true)!!.actions)
    }
}
