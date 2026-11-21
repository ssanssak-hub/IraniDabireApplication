package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.dictionary.TalarNotifyPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TalarNotifyPolicyTest {

    @Test fun unmutedNotifiesEveryMessageFromOthers() {
        assertTrue(TalarNotifyPolicy.shouldNotify(muted = false, fromMe = false, hallVisible = false, repliesToMe = false))
    }

    @Test fun mutedNotifiesOnlyReplies() {
        assertFalse(TalarNotifyPolicy.shouldNotify(muted = true, fromMe = false, hallVisible = false, repliesToMe = false))
        assertTrue(TalarNotifyPolicy.shouldNotify(muted = true, fromMe = false, hallVisible = false, repliesToMe = true))
    }

    @Test fun neverNotifiesOwnMessagesOrVisibleHall() {
        assertFalse(TalarNotifyPolicy.shouldNotify(false, fromMe = true, hallVisible = false, repliesToMe = true))
        assertFalse(TalarNotifyPolicy.shouldNotify(false, fromMe = false, hallVisible = true, repliesToMe = true))
    }

    @Test fun freshness() {
        assertTrue(TalarNotifyPolicy.isFresh(1_000_000L, 1_000_000L + 60_000L))
        assertFalse(TalarNotifyPolicy.isFresh(1_000_000L, 1_000_000L + TalarNotifyPolicy.FRESH_MS + 1))
    }

    @Test fun plainStripsHiddenTagCharacters() {
        val hidden = StringBuilder("🙂").appendCodePoint(0xE0000 + 'a'.code).toString()
        assertEquals("🙂", TalarNotifyPolicy.plain(hidden))
        assertEquals("a b", TalarNotifyPolicy.plain("a\n b"))
    }

    @Test fun onlineReplyDetection() {
        val known = mapOf("m1" to "me", "m2" to "other")
        assertTrue(TalarNotifyPolicy.onlineRepliesToMe("me", "me", null, known, false))
        assertTrue(TalarNotifyPolicy.onlineRepliesToMe("me", null, "m1", known, false))
        assertFalse(TalarNotifyPolicy.onlineRepliesToMe("me", null, "m2", known, false))
        assertTrue(TalarNotifyPolicy.onlineRepliesToMe("me", null, null, known, true))
        assertFalse(TalarNotifyPolicy.onlineRepliesToMe("", "", "m1", known, false))
    }
}
