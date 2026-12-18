package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SatErrorExplainTest {

    @Test
    fun clockSkewIsComputedFromServerDate() {
        assertEquals(240L, SatErrorExplain.skewSec(1_000_000L, 1_240_000L))
        assertEquals(0L, SatErrorExplain.skewSec(0L, 1_240_000L))
        assertTrue(SatErrorExplain.isClockSkewed(-21L))
        assertFalse(SatErrorExplain.isClockSkewed(20L))
    }

    @Test
    fun skewTextPicksReadableUnit() {
        assertEquals("45 ثانیه", SatErrorExplain.skewText(45L, false))
        assertEquals("4 دقیقه", SatErrorExplain.skewText(-240L, false))
        assertEquals("2 hours", SatErrorExplain.skewText(7_200L, true))
    }

    @Test
    fun parsesHttpDateHeader() {
        assertEquals(784_111_777_000L, SatErrorExplain.parseHttpDate("Sun, 06 Nov 1994 08:49:37 GMT"))
        assertEquals(0L, SatErrorExplain.parseHttpDate("not a date"))
        assertEquals(0L, SatErrorExplain.parseHttpDate(null))
    }

    @Test
    fun badClockBeatsEveryHttpExplanation() {
        val e = SatErrorExplain.explain(403, 240L, vpnOn = true, hasOtherLinks = true, en = false)
        assertNotNull(e)
        assertEquals(SatFixAction.DATE_SETTINGS, e!!.actions.first())
        assertTrue(e.title.contains("4 دقیقه"))
    }

    @Test
    fun forbiddenWithVpnSuggestsChangingVpn() {
        val e = SatErrorExplain.explain(403, 2L, vpnOn = true, hasOtherLinks = true, en = false)!!
        assertTrue(e.title.contains("VPN"))
        assertEquals(listOf(SatFixAction.CHANGE_VPN, SatFixAction.OTHER_LINK, SatFixAction.REFRESH_LINKS), e.actions)
    }

    @Test
    fun forbiddenWithoutVpnOffersRefreshAndCredentials() {
        val e = SatErrorExplain.explain(401, 0L, vpnOn = false, hasOtherLinks = false, en = true)!!
        assertEquals(listOf(SatFixAction.REFRESH_LINKS, SatFixAction.CREDENTIALS), e.actions)
    }

    @Test
    fun notFoundMeansExpiredLink() {
        val e = SatErrorExplain.explain(404, 0L, vpnOn = false, hasOtherLinks = true, en = false)!!
        assertEquals(listOf(SatFixAction.REFRESH_LINKS, SatFixAction.OTHER_LINK), e.actions)
    }

    @Test
    fun serverErrorsAreRetriable() {
        val e = SatErrorExplain.explain(503, 0L, vpnOn = false, hasOtherLinks = false, en = true)!!
        assertEquals(listOf(SatFixAction.RETRY), e.actions)
    }

    @Test
    fun unknownCodesGiveNoExplanation() {
        assertNull(SatErrorExplain.explain(0, 0L, vpnOn = false, hasOtherLinks = true, en = false))
        assertNull(SatErrorExplain.explain(200, 0L, vpnOn = true, hasOtherLinks = true, en = false))
        // ساعت خراب با کد 5xx مربوط به ساعت نیست: همان توضیح خطای سرور
        assertEquals(listOf(SatFixAction.RETRY), SatErrorExplain.explain(503, 500L, vpnOn = false, hasOtherLinks = false, en = true)!!.actions)
    }
}
