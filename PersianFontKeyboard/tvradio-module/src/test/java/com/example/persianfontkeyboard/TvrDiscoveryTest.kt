package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** جمع‌آوری خودکار لینک‌ها از گیت‌هاب و هاگینگ‌فیس (منطق خالص، بدون اندروید). */
class TvrDiscoveryTest {

    @Test fun pickSkipsAdultVodHugeAndNonPlaylistFiles() {
        val files = listOf(
            "index.m3u" to 100L, "countries/ir.m3u" to 50L, "nsfw/adult.m3u" to 10L,
            "vod/movies.m3u8" to 1L, "docs/readme.md" to 1L, "big.m3u" to 99_000_000L
        )
        val names = TvrDiscoveryLogic.pick(files).map { it.first }
        assertTrue("index.m3u" in names)
        assertTrue("countries/ir.m3u" in names)
        assertFalse(names.any { it.contains("nsfw") || it.contains("vod") || it == "big.m3u" || it.endsWith(".md") })
    }

    @Test fun pickPrefersPersianAndRootFilesAndHonoursLimit() {
        val files = (1..10).map { "deep/dir/x$it.m3u" to 1L } + listOf("iran.m3u" to 1L, "playlist.m3u" to 1L)
        val names = TvrDiscoveryLogic.pick(files, 2).map { it.first }
        assertEquals(2, names.size)
        assertTrue("iran.m3u" in names)
    }

    @Test fun urlsAreEncodedAndHaveMirror() {
        val u = TvrDiscoveryLogic.githubUrls("a", "b", "main", "dir/my file.m3u")
        assertEquals("https://raw.githubusercontent.com/a/b/main/dir/my%20file.m3u", u[0])
        assertEquals("https://cdn.jsdelivr.net/gh/a/b@main/dir/my%20file.m3u", u[1])
        assertEquals("https://huggingface.co/datasets/u/x/resolve/main/a.m3u", TvrDiscoveryLogic.hfUrl("datasets", "u/x", "a.m3u"))
        assertEquals("https://huggingface.co/u/x/resolve/main/a.m3u", TvrDiscoveryLogic.hfUrl("models", "u/x", "a.m3u"))
        assertEquals("https://huggingface.co/spaces/u/x/resolve/main/a.m3u", TvrDiscoveryLogic.hfUrl("spaces", "u/x", "a.m3u"))
    }

    @Test fun parsesGithubAndHuggingFaceResponses() {
        val tree = TvrDiscoveryLogic.parseGithubTree("""{"tree":[{"path":"a.m3u","type":"blob","size":12},{"path":"d","type":"tree"}]}""")
        assertEquals(listOf("a.m3u" to 12L), tree)
        val repos = TvrDiscoveryLogic.parseGithubSearch(
            """{"items":[{"full_name":"iptv-org/iptv","default_branch":"master"},{"full_name":"foo/bar","default_branch":"dev"},{"full_name":"x/y","archived":true},{"full_name":"f/g","fork":true}]}""",
            setOf("iptv-org")
        )
        assertEquals(1, repos.size)
        assertEquals("foo", repos[0].owner); assertEquals("bar", repos[0].name); assertEquals("dev", repos[0].branch)
        assertEquals(listOf("u/iptv"), TvrDiscoveryLogic.parseHfList("""[{"id":"u/iptv"},{"id":"p/q","private":true},{"id":"gated/z","gated":"auto"}]"""))
        assertEquals(listOf("a.m3u" to 3L), TvrDiscoveryLogic.parseHfTree("""[{"type":"file","path":"a.m3u","size":3},{"type":"directory","path":"d"}]"""))
    }

    @Test fun rejectsHtmlAndAcceptsPlaylists() {
        assertFalse(TvrDiscoveryLogic.looksLikeM3u("<html><body>404</body></html>"))
        assertTrue(TvrDiscoveryLogic.looksLikeM3u("#EXTM3U\n#EXTINF:-1,A\nhttp://x/a.m3u8"))
    }

    @Test fun streamlinePresetsExistWithMirrors() {
        for (id in listOf("sl_all", "sl_us", "sl_uk")) {
            val p = TvrPresets.byId(id)!!
            assertTrue(p.defaultOn)
            assertTrue(p.mirrors.isNotEmpty())
            assertTrue(p.addedIn > 1)
        }
        assertEquals("https://raw.githubusercontent.com/streamline-iptv/iptv-playlists/dist/index.m3u", TvrPresets.byId("sl_all")!!.url)
        assertEquals("https://raw.githubusercontent.com/streamline-iptv/iptv-playlists/dist/countries/us.m3u", TvrPresets.byId("sl_us")!!.url)
        assertEquals("https://cdn.jsdelivr.net/gh/streamline-iptv/iptv-playlists@dist/countries/uk.m3u", TvrPresets.byId("sl_uk")!!.url)
    }

    @Test fun adultFilesOnlyPickedWhenAllowed() {
        val files = listOf("nsfw/adult.m3u" to 10L, "index.m3u" to 10L)
        assertFalse(TvrDiscoveryLogic.pick(files).any { it.first.contains("nsfw") })
        assertTrue(TvrDiscoveryLogic.pick(files, allowAdult = true).any { it.first.contains("nsfw") })
    }

    @Test fun adultChannelsAreHiddenUnlessIncluded() {
        val chs = listOf(
            StreamChannel(id = "1", name = "Playboy TV", rawName = "Playboy TV", url = "http://x/a.m3u8"),
            StreamChannel(id = "2", name = "BBC News", rawName = "BBC News", url = "http://x/b.m3u8")
        )
        assertEquals(1, StreamClassifier.buildItems(chs).size)
        assertEquals(2, StreamClassifier.buildItems(chs, null, true).size)
        assertTrue(StreamClassifier.buildItems(chs, null, true).any { it.info.adult })
    }

    @Test fun adultModeReadsMoreFilesAndPresetsAreGated() {
        assertTrue(TvrDiscoveryLogic.maxTotal(true) > TvrDiscoveryLogic.maxTotal(false))
        assertTrue(TvrDiscoveryLogic.maxPerRepo(true) > TvrDiscoveryLogic.maxPerRepo(false))
        assertTrue(TvrPresets.isAdult("nsfw") && TvrPresets.isAdult("nsfw_xxx"))
        assertFalse(TvrPresets.isAdult("ir"))
        assertTrue(TvrPresets.all.filter { TvrPresets.isAdult(it.id) }.none { it.defaultOn })
    }
}
