package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** خواندن پلی‌لیست M3U برای «پخش زنده شبکه‌های تلویزیونی و رادیویی» (بدون وابستگی به اندروید). */
class StreamM3uTest {

    @Test fun parsesAttributesNameAndEpg() {
        val text = """
            #EXTM3U url-tvg="http://epg.example/guide.xml"
            #EXTINF:-1 tvg-id="IranInternational.ir@SD" tvg-logo="http://x/logo.png" tvg-country="IR" group-title="News;Business",Iran International (720p) [Geo-blocked]
            https://example.com/live/ii.m3u8
        """.trimIndent()
        val r = StreamM3u.parse(text)
        assertEquals(1, r.channels.size)
        assertEquals(0, r.skipped)
        assertEquals("http://epg.example/guide.xml", r.epgUrl)
        val c = r.channels[0]
        assertEquals("Iran International", c.name)
        assertEquals("Iran International (720p) [Geo-blocked]", c.rawName)
        assertEquals(720, c.height)
        assertTrue(c.geoBlocked)
        assertEquals("ir", c.country)
        assertEquals("News;Business", c.group)
        assertEquals("http://x/logo.png", c.logo)
        assertEquals("IranInternational.ir@SD", c.tvgId)
        assertEquals("https://example.com/live/ii.m3u8", c.url)
    }

    @Test fun skipsUnsupportedProtocolsAndCountsThem() {
        val text = """
            #EXTM3U
            #EXTINF:-1,Chan A
            rtmp://example.com/live/a
            #EXTINF:-1,Chan B
            http://example.com/live/b.m3u8
        """.trimIndent()
        val r = StreamM3u.parse(text)
        assertEquals(1, r.skipped)
        assertEquals(1, r.channels.size)
        assertEquals("Chan B", r.channels[0].name)
    }

    @Test fun readsVlcOptionsAndKodiPipeHeaders() {
        val text = """
            #EXTM3U
            #EXTINF:-1,Chan
            #EXTVLCOPT:http-referrer=https://ref.example/
            #EXTVLCOPT:http-user-agent=TestAgent/1.0
            http://example.com/a.m3u8
            #EXTINF:-1,Kodi
            http://example.com/b.m3u8|Referer=https://kodi.example/&User-Agent=KodiAgent
        """.trimIndent()
        val r = StreamM3u.parse(text)
        assertEquals(2, r.channels.size)
        assertEquals("https://ref.example/", r.channels[0].headers["Referer"])
        assertEquals("TestAgent/1.0", r.channels[0].headers["User-Agent"])
        assertEquals("http://example.com/b.m3u8", r.channels[1].url)
        assertEquals("https://kodi.example/", r.channels[1].headers["Referer"])
        assertEquals("KodiAgent", r.channels[1].headers["User-Agent"])
    }

    @Test fun commaInsideQuotedAttributeDoesNotCutTheName() {
        val text = "#EXTINF:-1 tvg-name=\"A, B\" group-title=\"X\",Real Name\nhttp://example.com/x.m3u8"
        val r = StreamM3u.parse(text)
        assertEquals(1, r.channels.size)
        assertEquals("Real Name", r.channels[0].name)
    }

    @Test fun handlesBomAndFallbackNameFromUrl() {
        val text = "\uFEFF#EXTM3U url-tvg=\"http://e/x.xml\"\nhttp://example.com/live/some_channel.m3u8"
        val r = StreamM3u.parse(text)
        assertEquals("http://e/x.xml", r.epgUrl)
        assertEquals(1, r.channels.size)
        assertEquals("some_channel", r.channels[0].name)
    }

    @Test fun countryComesFromTvgIdSuffixWhenAttributeIsMissing() {
        val text = "#EXTINF:-1 tvg-id=\"TolotV.af@SD\",Tolo TV\nhttp://example.com/t.m3u8"
        assertEquals("af", StreamM3u.parse(text).channels[0].country)
    }

    @Test fun not247FlagIsDetected() {
        val text = "#EXTINF:-1,BBC News [Not 24/7]\nhttp://example.com/n.m3u8"
        val c = StreamM3u.parse(text).channels[0]
        assertTrue(c.not247)
        assertEquals("BBC News", c.name)
    }

    @Test fun cleanNameRemovesQualityAndBrackets() {
        assertEquals("Iran International", StreamM3u.cleanName("Iran International (1080p) [Geo-blocked]"))
        assertEquals("BBC News", StreamM3u.cleanName("BBC News [Not 24/7]"))
        assertEquals("Plain", StreamM3u.cleanName("Plain"))
    }

    @Test fun heightIsReadFromName() {
        assertEquals(720, StreamM3u.heightOf("Channel (720p)"))
        assertEquals(1080, StreamM3u.heightOf("Channel 1080i"))
        assertEquals(2160, StreamM3u.heightOf("Movie 4K"))
        assertEquals(1080, StreamM3u.heightOf("Sport FHD"))
        assertEquals(720, StreamM3u.heightOf("News HD"))
        assertEquals(0, StreamM3u.heightOf("Plain Name"))
    }

    @Test fun idIsStableAndDependsOnUrl() {
        val a = StreamM3u.idOf("x", "http://e/1")
        assertEquals(a, StreamM3u.idOf("x", "http://e/1"))
        assertNotEquals(a, StreamM3u.idOf("x", "http://e/2"))
        assertEquals(16, a.length)
        assertFalse(a.isBlank())
    }

    @Test fun parsesExthttpJsonHeaders() {
        val text = """
            #EXTM3U
            #EXTINF:-1 tvg-id="A.ir@SD",Channel A
            #EXTHTTP:{"referer":"https://site.example/","user-agent":"UA-1","cookie":"a=b"}
            https://example.com/live/a.m3u8
        """.trimIndent()
        val c = StreamM3u.parse(text).channels.single()
        assertEquals("https://site.example/", c.headers["Referer"])
        assertEquals("UA-1", c.headers["User-Agent"])
        assertEquals("a=b", c.headers["Cookie"])
    }
}
