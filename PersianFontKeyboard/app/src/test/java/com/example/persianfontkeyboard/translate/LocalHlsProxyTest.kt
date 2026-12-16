package com.example.persianfontkeyboard.translate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalHlsProxyTest {

    private val wrap = { u: String -> "W($u)" }
    private val base = "https://a.example/live/audio.m3u8"

    private fun rewrite(text: String, b: String = base) = LocalHlsProxy.rewritePlaylist(text, b, wrap).lines()

    @Test
    fun relativeSegmentsBecomeAbsoluteAndWrapped() {
        val out = rewrite("#EXTM3U\n#EXT-X-TARGETDURATION:6\n#EXTINF:6.0,\nseg1.ts\n#EXTINF:6.0,\nseg2.ts\n")
        assertEquals("#EXTM3U", out[0])
        assertEquals("#EXT-X-TARGETDURATION:6", out[1])
        assertEquals("W(https://a.example/live/seg1.ts)", out[3])
        assertEquals("W(https://a.example/live/seg2.ts)", out[5])
    }

    @Test
    fun rootRelativeAbsoluteAndQueryAreKept() {
        val out = rewrite("#EXTINF:6,\n/abs/seg.ts\n#EXTINF:6,\nhttp://other.example/x.ts\n#EXTINF:6,\nseg.ts?token=1&a=b\n")
        assertEquals("W(https://a.example/abs/seg.ts)", out[1])
        assertEquals("W(http://other.example/x.ts)", out[3])
        assertEquals("W(https://a.example/live/seg.ts?token=1&a=b)", out[5])
    }

    @Test
    fun keyAndMapUrisAreRewrittenInsideTheTag() {
        val out = rewrite("#EXT-X-KEY:METHOD=AES-128,URI=\"key.bin\",IV=0x01\n#EXT-X-MAP:URI=\"init.mp4\"\n")
        assertEquals("#EXT-X-KEY:METHOD=AES-128,URI=\"W(https://a.example/live/key.bin)\",IV=0x01", out[0])
        assertEquals("#EXT-X-MAP:URI=\"W(https://a.example/live/init.mp4)\"", out[1])
    }

    @Test
    fun masterPlaylistVariantsAndMediaTags() {
        val out = rewrite(
            "#EXTM3U\n#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"a\",URI=\"a/aud.m3u8\"\n" +
                "#EXT-X-STREAM-INF:BANDWIDTH=1000\nhttps://x.example/v1.m3u8\n"
        )
        assertEquals("#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"a\",URI=\"W(https://a.example/live/a/aud.m3u8)\"", out[1])
        assertEquals("#EXT-X-STREAM-INF:BANDWIDTH=1000", out[2])
        assertEquals("W(https://x.example/v1.m3u8)", out[3])
    }

    @Test
    fun dataUrisAndPlainTagsAreUntouched() {
        val key = "#EXT-X-KEY:METHOD=AES-128,URI=\"data:text/plain;base64,AAAA\""
        val out = rewrite("#EXT-X-VERSION:3\n$key\n")
        assertEquals("#EXT-X-VERSION:3", out[0])
        assertEquals(key, out[1])
    }

    @Test
    fun crlfLinesProduceNoCarriageReturns() {
        val text = LocalHlsProxy.rewritePlaylist("#EXTM3U\r\n#EXTINF:6,\r\nseg.ts\r\n", base, wrap)
        assertFalse(text.contains('\r'))
        assertTrue(text.contains("W(https://a.example/live/seg.ts)"))
    }

    @Test
    fun playlistUrlDetectionIgnoresQueryAndFragment() {
        assertTrue(LocalHlsProxy.isPlaylistUrl("https://a/b/index.M3U8?x=1"))
        assertTrue(LocalHlsProxy.isPlaylistUrl("https://a/b/list.m3u#frag"))
        assertFalse(LocalHlsProxy.isPlaylistUrl("https://a/b/seg.ts?name=x.m3u8"))
    }
}
