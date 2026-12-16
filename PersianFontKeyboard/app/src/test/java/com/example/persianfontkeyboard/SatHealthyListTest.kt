package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SatHealthyListTest {
    private fun ch(url: String, name: String = "Ch") = SatChannel(id = url, name = name, rawName = name, url = url)
    private fun item(key: String, vararg urls: String): SatItem {
        val vs = urls.map { ch(it, key) }
        return SatItem(key, key, "", SatInfo(SatCategory.NEWS, SatOrigin.FOREIGN, "", false), vs)
    }

    @Test fun urlSafety() {
        assertTrue(SatHealthyList.isUrlSafe("https://example.com/live/ii.m3u8"))
        assertTrue(SatHealthyList.isUrlSafe("http://cdn.test/a/index.m3u8?id=5"))
        assertFalse(SatHealthyList.isUrlSafe("rtmp://x/y"))
        assertFalse(SatHealthyList.isUrlSafe("https://user:pw@host/x.m3u8"))
        assertFalse(SatHealthyList.isUrlSafe("https://host/x.m3u8?token=abc"))
        assertFalse(SatHealthyList.isUrlSafe("https://host/x.m3u8?a=1&Password=zz"))
        assertFalse(SatHealthyList.isUrlSafe("http://srv:8080/live/me/secret/123.m3u8"))
    }

    @Test fun picksFirstHealthyLinkOfHealthyFavorites() {
        val a = item("a", "https://x/1.m3u8", "https://x/2.m3u8")
        val b = item("b", "https://y/1.m3u8")
        val c = item("c", "https://z/1.m3u8")
        val status = mapOf("https://x/1.m3u8" to SatPick.DEAD, "https://x/2.m3u8" to SatPick.OK, "https://y/1.m3u8" to SatPick.DEAD)
        val out = SatHealthyList.pick(listOf(a, b, c), setOf("a", "b"), { status[it.url] ?: SatPick.UNKNOWN }, { _, _ -> false })
        assertEquals(listOf("https://x/2.m3u8"), out.map { it.url })
    }

    @Test fun unknownLinkIsKeptButSecretsAndCredentialedAreNot() {
        val a = item("a", "https://x/1.m3u8")
        val s = item("s", "https://host/x.m3u8?token=t")
        val p = item("p", "https://pay/1.m3u8")
        val out = SatHealthyList.pick(listOf(a, s, p), setOf("a", "s", "p"), { SatPick.UNKNOWN }, { it, _ -> it.key == "p" })
        assertEquals(listOf("https://x/1.m3u8"), out.map { it.url })
    }
}
