package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.dictionary.OnlineUser
import com.example.persianfontkeyboard.dictionary.ReactionKind
import com.example.persianfontkeyboard.dictionary.TalarPresence
import com.example.persianfontkeyboard.dictionary.TalarLinks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** آزمون منطق خالص لینک پیام‌های تالار و نوع واکنش (بدون اندروید). */
class TalarLinksTest {
    private val id = "Ab3dEf6hIj9lMn2pQr5T"

    @Test
    fun build_and_extract_roundTrip() {
        val link = TalarLinks.build(id)
        assertEquals("dabire://talar/$id", link)
        assertEquals(id, TalarLinks.extractId("ببین این پیام: $link  ممنون"))
    }

    @Test
    fun extract_ignoresOtherText() {
        assertNull(TalarLinks.extractId("https://example.com/talar/$id"))
        assertNull(TalarLinks.extractId("dabire://talar/short"))
        assertNull(TalarLinks.extractId(""))
    }

    @Test
    fun uriParts_strict() {
        assertEquals(id, TalarLinks.idFromUriParts("dabire", "talar", "/$id"))
        assertNull(TalarLinks.idFromUriParts("http", "talar", "/$id"))
        assertNull(TalarLinks.idFromUriParts("dabire", "other", "/$id"))
        assertNull(TalarLinks.idFromUriParts("dabire", "talar", "/../etc"))
        assertNull(TalarLinks.idFromUriParts("dabire", "talar", null))
    }

    @Test
    fun validId() {
        assertTrue(TalarLinks.isValidId(id))
        assertFalse(TalarLinks.isValidId("a/b"))
        assertFalse(TalarLinks.isValidId(null))
        assertFalse(TalarLinks.isValidId("x".repeat(41)))
    }

    @Test
    fun reactionKind_fromKey_fallsBackToStaticEmoji() {
        assertEquals(ReactionKind.ANIMATED_STICKER, ReactionKind.fromKey("animated_sticker"))
        assertEquals(ReactionKind.STATIC_EMOJI, ReactionKind.fromKey(null))
        assertEquals(ReactionKind.STATIC_EMOJI, ReactionKind.fromKey("???"))
    }

    @Test
    fun presence_onlineOnly_dropsStaleUsers() {
        val now = 10_000_000L
        fun u(id: String, ago: Long) = OnlineUser(id, id, id, "", 0, now - ago)
        val list = listOf(u("fresh", 5_000L), u("edge", TalarPresence.ONLINE_WINDOW_MS), u("stale", TalarPresence.ONLINE_WINDOW_MS + 1))
        assertEquals(listOf("fresh", "edge"), TalarPresence.onlineOnly(list, now).map { it.uid })
    }
}
