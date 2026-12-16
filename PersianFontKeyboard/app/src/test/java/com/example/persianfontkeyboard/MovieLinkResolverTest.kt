package com.example.persianfontkeyboard

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class MovieLinkResolverTest {

    @Test fun kindDetection() {
        assertEquals(MovieLinkResolver.Kind.DIRECT, MovieLinkResolver.kindOf("https://a.com/x/movie.mp4?token=1"))
        assertEquals(MovieLinkResolver.Kind.DIRECT, MovieLinkResolver.kindOf("https://a.com/live/index.m3u8"))
        assertEquals(MovieLinkResolver.Kind.YOUTUBE, MovieLinkResolver.kindOf("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals(MovieLinkResolver.Kind.YOUTUBE, MovieLinkResolver.kindOf("https://m.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals(MovieLinkResolver.Kind.YOUTUBE, MovieLinkResolver.kindOf("https://youtu.be/dQw4w9WgXcQ"))
        assertEquals(MovieLinkResolver.Kind.APARAT, MovieLinkResolver.kindOf("https://www.aparat.com/v/abCd123"))
        assertEquals(MovieLinkResolver.Kind.INSTAGRAM, MovieLinkResolver.kindOf("https://www.instagram.com/reel/Cxyz123/"))
        assertEquals(MovieLinkResolver.Kind.UNKNOWN, MovieLinkResolver.kindOf("https://example.com/watch/5"))
        assertTrue(MovieLinkResolver.needsResolve("https://youtu.be/dQw4w9WgXcQ"))
        assertFalse(MovieLinkResolver.needsResolve("https://a.com/movie.mkv"))
    }

    @Test fun youtubeIds() {
        val id = "dQw4w9WgXcQ"
        assertEquals(id, MovieLinkResolver.youtubeId("https://www.youtube.com/watch?v=$id&t=10"))
        assertEquals(id, MovieLinkResolver.youtubeId("https://youtu.be/$id?si=abc"))
        assertEquals(id, MovieLinkResolver.youtubeId("https://www.youtube.com/shorts/$id"))
        assertEquals(id, MovieLinkResolver.youtubeId("https://www.youtube.com/embed/$id"))
        assertNull(MovieLinkResolver.youtubeId("https://www.youtube.com/feed/subscriptions"))
    }

    @Test fun aparatHashes() {
        assertEquals("abCd123", MovieLinkResolver.aparatHash("https://www.aparat.com/v/abCd123"))
        assertEquals("abCd123", MovieLinkResolver.aparatHash("https://www.aparat.com/v/abCd123?playlist=5"))
        assertEquals("xyz9", MovieLinkResolver.aparatHash("https://www.aparat.com/video/video/embed/videohash/xyz9/vt/frame"))
        assertNull(MovieLinkResolver.aparatHash("https://www.aparat.com/"))
    }

    private val aparatJson = """
        {"data":{"attributes":{"title":"فیلم تست","file_link_all":[
          {"profile":"360p","urls":["https://c.aparat.cam/360.mp4"]},
          {"profile":"720p","urls":["https://c.aparat.cam/720.mp4"]},
          {"profile":"1080p","urls":["https://c.aparat.cam/1080.mp4"]}]}}}
    """.trimIndent()

    @Test fun aparatPicksQuality() {
        assertEquals("https://c.aparat.cam/1080.mp4", MovieLinkResolver.parseAparatJson(aparatJson, 0).url)
        val r = MovieLinkResolver.parseAparatJson(aparatJson, 720)
        assertEquals("https://c.aparat.cam/720.mp4", r.url)
        assertEquals("فیلم تست", r.title)
        assertEquals("https://c.aparat.cam/360.mp4", MovieLinkResolver.parseAparatJson(aparatJson, 240).url)
    }

    @Test fun aparatErrors() {
        try {
            MovieLinkResolver.parseAparatJson("""{"data":{"attributes":{"title":"x"}}}""", 0)
            fail("expected ResolveException")
        } catch (_: MovieLinkResolver.ResolveException) {
        }
    }

    @Test fun htmlMediaExtraction() {
        val html = """
            <html><head><title>My &amp; Video</title>
            <meta property="og:title" content="Cool clip">
            <meta property="og:video:secure_url" content="https://cdn.x.com/v/clip.mp4?a=1&amp;b=2">
            </head><body>
            <video src="/media/other.webm"></video>
            <script>var c={"hls":"https:\/\/cdn.x.com\/h\/index.m3u8?t=1\u0026e=2"};</script>
            </body></html>
        """.trimIndent()
        val list = MovieLinkResolver.parseHtmlForMedia(html, "https://x.com/page/1")
        assertEquals("https://cdn.x.com/v/clip.mp4?a=1&b=2", list.first())
        assertTrue(list.contains("https://x.com/media/other.webm"))
        assertTrue(list.contains("https://cdn.x.com/h/index.m3u8?t=1&e=2"))
        assertEquals("Cool clip", MovieLinkResolver.htmlTitle(html))
    }

    @Test fun htmlWithoutMedia() {
        assertTrue(MovieLinkResolver.parseHtmlForMedia("<html><body>nothing</body></html>", "https://x.com/").isEmpty())
    }

    @Test fun innertubeMuxedFormat() {
        val json = """
            {"playabilityStatus":{"status":"OK"},"videoDetails":{"title":"Song"},
             "streamingData":{"formats":[
               {"itag":18,"url":"https://rr1.googlevideo.com/videoplayback?a=1","height":360},
               {"itag":22,"url":"https://rr1.googlevideo.com/videoplayback?a=2","height":720}],
              "hlsManifestUrl":"https://manifest.googlevideo.com/x/index.m3u8"}}
        """.trimIndent()
        assertEquals("https://rr1.googlevideo.com/videoplayback?a=2", MovieLinkResolver.parseInnertube(json, 0, "UA/1").url)
        val r = MovieLinkResolver.parseInnertube(json, 360, "UA/1")
        assertEquals("https://rr1.googlevideo.com/videoplayback?a=1", r.url)
        assertEquals("Song", r.title)
        assertEquals("User-Agent: UA/1", r.headers)
    }

    @Test fun innertubeFallsBackToHls() {
        val json = """{"playabilityStatus":{"status":"OK"},"streamingData":{"hlsManifestUrl":"https://m.googlevideo.com/a/index.m3u8"}}"""
        assertEquals("https://m.googlevideo.com/a/index.m3u8", MovieLinkResolver.parseInnertube(json, 0, "UA").url)
    }

    @Test fun innertubeRefusal() {
        try {
            MovieLinkResolver.parseInnertube("""{"playabilityStatus":{"status":"LOGIN_REQUIRED","reason":"Sign in"}}""", 0, "UA")
            fail("expected ResolveException")
        } catch (e: MovieLinkResolver.ResolveException) {
            assertTrue(e.en.contains("Sign in"))
        }
    }

    @Test fun ytDlpJson() {
        val out = """WARNING noise
            {"title":"T","url":"https://v.cdn/x.mp4","http_headers":{"User-Agent":"UA","Accept-Encoding":"gzip","Referer":"https://r/"}}"""
        val r = YtDlpBridge.parseInfoJson(out)
        assertEquals("https://v.cdn/x.mp4", r.url)
        assertEquals("T", r.title)
        assertTrue(r.headers.contains("User-Agent: UA"))
        assertTrue(r.headers.contains("Referer: https://r/"))
        assertFalse(r.headers.contains("Accept-Encoding"))
    }

    @Test fun ytDlpJsonUsesRequestedDownloads() {
        val out = """{"title":"T","requested_downloads":[{"url":"https://v.cdn/y.m3u8","http_headers":{"User-Agent":"U2"}}]}"""
        val r = YtDlpBridge.parseInfoJson(out)
        assertEquals("https://v.cdn/y.m3u8", r.url)
        assertEquals("User-Agent: U2", r.headers)
    }

    @Test fun formatSelector() {
        assertEquals("b[height<=720]/b/best", YtDlpBridge.formatSelector(720))
        assertEquals("b/best", YtDlpBridge.formatSelector(0))
    }

    @Test fun userHeadersOverride() {
        val base = MovieLinkResolver.Resolved("https://a/b.mp4", null, "User-Agent: A\nReferer: https://r/")
        val m = MovieLinkResolver.mergeUserHeaders(base, "referer: https://mine/\nCookie: s=1")
        val parsed = MovieFormat.parseHeaders(m.headers)
        assertEquals("https://mine/", parsed.entries.first { it.key.equals("Referer", true) }.value)
        assertEquals("s=1", parsed["Cookie"])
        assertEquals("A", parsed["User-Agent"])
    }

    @Test fun jsonSanity() {
        assertTrue(JSONObject("{\"a\":1}").has("a"))
    }
}
