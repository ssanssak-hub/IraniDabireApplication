package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamRadioTest {
    private fun ch(name: String, url: String = "https://h.tv/a.m3u8", group: String = "") =
        StreamM3u.parse("#EXTM3U\n#EXTINF:-1 group-title=\"$group\",$name\n$url\n").channels.first()

    @Test fun radioAndVisualRadioAreSeparate() {
        assertEquals(StreamCategory.RADIO, StreamClassifier.classify(ch("رادیو ایران", group = "Radio")).category)
        assertEquals(StreamCategory.RADIO, StreamClassifier.classify(ch("Radio X", "http://h.fm/live.mp3")).category)
        assertEquals(StreamCategory.RADIO_VISUAL, StreamClassifier.classify(ch("Radio Javan TV")).category)
        assertTrue(StreamClassifier.classify(ch("Radio-Canada Télé")).category != StreamCategory.RADIO_VISUAL)
    }

    @Test fun telewebionKeepsOnlyRadiosWithPersianNames() {
        val text = "#EXTM3U\n#EXTINF:-1 tvg-name=\"شبکه یک\" group-title=\"National\",tv1\nhttps://h.tv/tv1.m3u8\n" +
            "#EXTINF:-1 tvg-name=\"رادیو قرآن \" group-title=\"Radio\",radioquran\nhttps://h.tv/q.m3u8\n"
        val list = StreamM3u.parse(StreamRadio.telewebionRadios(text)).channels
        assertEquals(listOf("رادیو قرآن"), list.map { it.name })
    }

    @Test fun iransedaPagesBecomePlaylist() {
        val page = "<article class=\"col-plus-lg-4 x\"><a href=\"../live/?VALID=TRUE&ch=26\"><img class=\"logo r\" src=\"../ImagesDynamic?c=a&s=c\">" +
            "<h4 class=\"ott-name\"><span></span>خبر</h4></article>"
        val text = StreamRadio.iransedaPlaylist { url ->
            if (url.contains("radiolist")) page else "<meta property=\"og:video:url\" content=\"https://s.ir/radio-khabar/playlist.m3u8\" />"
        }
        val list = StreamM3u.parse(text).channels
        assertEquals(3, list.size)
        assertEquals("رادیو خبر", list.first().name)
        assertEquals("رادیو نما خبر", list.last().name)
        assertEquals(StreamRadio.GROUP_VISUAL, list.last().group)
    }
}
