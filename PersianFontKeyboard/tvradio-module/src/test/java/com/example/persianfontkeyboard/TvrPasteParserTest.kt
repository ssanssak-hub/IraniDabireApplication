package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TvrPasteParserTest {

    private val glued = "#EXTM3U#EXTINF:-1.BRAZZERS TV +18http://83.139.104.112/Content/HLS/Live/Channel(BRAZZERS_TV)/Stream(03)/index.m3u8" +
        "#EXTINF:-1,PLAYBOY TV +18http://83.139.104.112/Content/HLS/Live/Channel(PLAYBOY_TV)/Stream(03)/index.m3u8" +
        "#EXTINF:0, Frenchlover TVhttp://iptv.sat-x.tv/iptv/abc/569/index.m3u8" +
        "#EXTINF:0, SCT HQhttp://iptv.sat-x.tv/iptv/abc/566/index.m3u8" +
        "#EXTINF:-1, pinkhttp://iptv.sat-x.tv/iptv/abc/567/index.m3u8Adult tvhttp://188.165.220.116:8081/live/z/chunks.m3u8" +
        "#EXTINF:0, Интрига ТВ\nhttps://iptvmate.net/files/xxx.m3u\nhttps://iptvmate.net/files/adult.m3u\n" +
        "https://raw.githubusercontent.com/sacuar/MyIPTV/main/Play1.m3u\n"

    @Test
    fun gluedTextIsSplitIntoNamedChannels() {
        val r = TvrPasteParser.parse(glued)
        assertEquals(listOf("BRAZZERS TV +18", "PLAYBOY TV +18", "Frenchlover TV", "SCT HQ", "pink", "Adult tv"), r.channels.map { it.name })
        assertTrue(r.channels[0].url.endsWith("Stream(03)/index.m3u8"))
        assertEquals("http://188.165.220.116:8081/live/z/chunks.m3u8", r.channels.last().url)
        assertEquals("http://iptv.sat-x.tv/iptv/abc/567/index.m3u8", r.channels[4].url)
    }

    @Test
    fun playlistsAreNotChannels() {
        val r = TvrPasteParser.parse(glued)
        assertEquals(3, r.playlists.size)
        assertTrue(r.playlists.contains("https://iptvmate.net/files/adult.m3u"))
        assertFalse(r.channels.any { it.url.endsWith(".m3u") })
    }

    @Test
    fun cleanM3uIsParsedToo() {
        val r = TvrPasteParser.parse("#EXTM3U\n#EXTINF:-1 tvg-id=\"x\" group-title=\"A,B\",My Chan\nhttp://a.b/c.m3u8\n#EXTINF:-1,Two\nhttp://d.e/f.m3u8?token=1&x=2\n")
        assertEquals(listOf("My Chan", "Two"), r.channels.map { it.name })
        assertEquals("http://d.e/f.m3u8?token=1&x=2", r.channels[1].url)
    }

    @Test
    fun urlsOnlyGetAFallbackName() {
        val r = TvrPasteParser.parse("http://host.tv/live/one.m3u8\nhttp://host.tv/two.m3u8")
        assertEquals("host.tv/one.m3u8", r.channels[0].name)
        assertEquals(2, r.channels.size)
    }

    @Test
    fun duplicatesAreDropped() {
        val r = TvrPasteParser.parse("A http://x.y/1.m3u8 B http://x.y/1.m3u8")
        assertEquals(1, r.channels.size)
    }

    @Test
    fun noUrlsMeansEmpty() {
        assertTrue(TvrPasteParser.parse("hello world #EXTINF:0, نام").isEmpty)
    }

    @Test
    fun toM3uRoundTripsAndMergeKeepsOldOnes() {
        val first = TvrPasteParser.parse("#EXTINF:-1,One\nhttp://a/1.m3u8").channels
        val text = TvrPasteParser.toM3u(first, "XXX 18+")
        assertTrue(text.contains("group-title=\"XXX 18+\""))
        val merged = TvrPasteParser.merge(text, TvrPasteParser.parse("#EXTINF:-1,Two\nhttp://a/2.m3u8\n#EXTINF:-1,One again\nhttp://a/1.m3u8").channels, "XXX 18+")
        val back = TvrPasteParser.parse(merged).channels
        assertEquals(listOf("One", "Two"), back.map { it.name })
    }

    @Test
    fun parserOutputIsAcceptedByTheM3uReader() {
        val text = TvrPasteParser.toM3u(TvrPasteParser.parse(glued).channels, "XXX 18+")
        val r = StreamM3u.parse(text)
        assertEquals(6, r.channels.size)
        assertTrue(r.channels.all { StreamClassifier.isAdult(it) })
    }
}
