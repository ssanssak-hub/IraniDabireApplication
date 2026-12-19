package com.example.persianfontkeyboard.dictionary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TtsModelReposTest {

    @Test
    fun parseSpec_acceptsOwnerRepoAndUrls() {
        val a = TtsModelRepos.parseSpec("k2-fsa/sherpa-onnx")!!
        assertEquals(TtsModelRepos.Source.GITHUB, a.source)
        assertEquals("k2-fsa", a.owner)
        assertEquals("sherpa-onnx", a.name)

        val b = TtsModelRepos.parseSpec("https://huggingface.co/rhasspy/piper-voices/tree/main/fa")!!
        assertEquals(TtsModelRepos.Source.HF, b.source)
        assertEquals("rhasspy", b.owner)
        assertEquals("piper-voices", b.name)

        val c = TtsModelRepos.parseSpec("https://github.com/k2-fsa/sherpa-onnx/releases/tag/tts-models")!!
        assertEquals("sherpa-onnx", c.name)
        assertEquals(listOf("tts-models"), c.tags)

        val d = TtsModelRepos.parseSpec("hf:csukuangfj/vits-piper-fa_IR-gyro-medium")!!
        assertEquals(TtsModelRepos.Source.HF, d.source)
    }

    @Test
    fun parseSpec_rejectsGarbageAndRoundTrips() {
        assertNull(TtsModelRepos.parseSpec(""))
        assertNull(TtsModelRepos.parseSpec("not a repo"))
        val c = TtsModelRepos.parseSpec("gh:k2-fsa/sherpa-onnx@tts-models,vocoder-models")!!
        assertEquals(listOf("tts-models", "vocoder-models"), c.tags)
        val again = TtsModelRepos.parseSpec(c.stored())!!
        assertEquals(c.tags, again.tags)
        assertEquals(c.shortName, again.shortName)
    }

    @Test
    fun githubRelease_groupsArchivesRawPairsAndVocoders() {
        val json = """
            {"tag_name":"tts-models","name":"TTS","published_at":"2024-05-01T00:00:00Z","assets":[
              {"name":"vits-piper-fa_IR-gyro-medium.tar.bz2","size":65000000,"browser_download_url":"https://x/a.tar.bz2"},
              {"name":"kokoro-en-v0_19.tar.bz2","size":300,"browser_download_url":"https://x/k.tar.bz2"},
              {"name":"fa.onnx","size":5,"browser_download_url":"https://x/fa.onnx"},
              {"name":"fa.onnx.json","size":1,"browser_download_url":"https://x/fa.onnx.json"},
              {"name":"hifigan_v2.onnx","size":4,"browser_download_url":"https://x/h.onnx"},
              {"name":"espeak-ng-data.tar.bz2","size":1,"browser_download_url":"https://x/e.tar.bz2"},
              {"name":"notes.txt","size":1,"browser_download_url":"https://x/n.txt"}]}
        """.trimIndent()
        val releases = TtsModelRepos.parseGithubReleases(json)
        assertEquals(1, releases.size)
        assertEquals("2024-05-01", releases[0].date)
        val items = TtsModelRepos.itemsFromRelease(releases[0])
        val byId = items.associateBy { it.id }
        assertEquals(4, items.size)
        assertEquals(TtsModelRepos.Kind.ARCHIVE, byId["fa_IR-gyro-medium"]!!.kind)
        assertEquals(TtsModelRepos.Kind.ARCHIVE, byId["kokoro-en-v0_19"]!!.kind)
        val raw = byId["fa"]!!
        assertEquals(TtsModelRepos.Kind.RAW_PIPER, raw.kind)
        assertEquals("https://x/fa.onnx.json", raw.jsonUrl)
        assertEquals(TtsModelRepos.Kind.VOCODER, byId["hifigan_v2"]!!.kind)
        assertNull(byId["espeak-ng-data"])
    }

    @Test
    fun githubReleases_acceptsArrayResponse() {
        val json = """[{"tag_name":"v1","published_at":"2025-01-02T00:00:00Z","assets":[]},{"tag_name":"v0","published_at":"2024-01-01T00:00:00Z","assets":[]}]"""
        assertEquals(2, TtsModelRepos.parseGithubReleases(json).size)
    }

    @Test
    fun hfTree_findsRawPairsFoldersVocodersAndArchives() {
        val json = """
            [{"type":"file","path":"fa/fa_IR/gyro/medium/fa_IR-gyro-medium.onnx","size":100,"lfs":{"size":63000000}},
             {"type":"file","path":"fa/fa_IR/gyro/medium/fa_IR-gyro-medium.onnx.json","size":2000},
             {"type":"directory","path":"fa"},
             {"type":"file","path":"vocoders/hifigan_v2.onnx","size":4000000},
             {"type":"file","path":"pack/model.tar.bz2","size":10},
             {"type":"file","path":"full/m.onnx","size":9},
             {"type":"file","path":"full/tokens.txt","size":1},
             {"type":"file","path":"full/espeak-ng-data/phontab","size":1}]
        """.trimIndent()
        val files = TtsModelRepos.parseHfTree(json)
        assertEquals(7, files.size)
        assertEquals(63000000L, files.first { it.first.endsWith("medium.onnx") }.second)

        val spec = TtsModelRepos.Spec(TtsModelRepos.Source.HF, "rhasspy", "piper-voices")
        val items = TtsModelRepos.itemsFromHfTree(spec, "main", files)
        val kinds = items.map { it.kind }.toSet()
        assertEquals(
            setOf(TtsModelRepos.Kind.FOLDER, TtsModelRepos.Kind.RAW_PIPER, TtsModelRepos.Kind.VOCODER, TtsModelRepos.Kind.ARCHIVE),
            kinds
        )
        val raw = items.first { it.kind == TtsModelRepos.Kind.RAW_PIPER }
        assertEquals("fa_IR-gyro-medium", raw.id)
        assertEquals(
            "https://huggingface.co/rhasspy/piper-voices/resolve/main/fa/fa_IR/gyro/medium/fa_IR-gyro-medium.onnx",
            raw.urls[0]
        )
        assertTrue(raw.jsonUrl!!.endsWith(".onnx.json"))
        val folder = items.first { it.kind == TtsModelRepos.Kind.FOLDER }
        assertEquals("full", folder.id)
        assertEquals(3, folder.files.size)
        assertTrue(folder.files.any { it.rel == "espeak-ng-data/phontab" })
    }

    @Test
    fun nextLink_readsCursorHeader() {
        val link = "<https://huggingface.co/api/models/a/b/tree/main?cursor=abc>; rel=\"next\""
        assertEquals("https://huggingface.co/api/models/a/b/tree/main?cursor=abc", TtsModelRepos.nextLink(link))
        assertNull(TtsModelRepos.nextLink(null))
        assertNull(TtsModelRepos.nextLink("<x>; rel=\"prev\""))
    }

    @Test
    fun matches_needsEveryWord() {
        val it = TtsModelRepos.Item(TtsModelRepos.Kind.ARCHIVE, "fa_IR-gyro-medium", "vits-piper-fa_IR-gyro-medium.tar.bz2", "Piper · tts-models", 1, listOf("u"))
        assertTrue(TtsModelRepos.matches(it, "gyro FA"))
        assertTrue(TtsModelRepos.matches(it, ""))
        assertFalse(TtsModelRepos.matches(it, "gyro kokoro"))
        assertNotNull(it.toVoice())
    }

    @Test
    fun authHeader_onlyForGithubApi() {
        assertEquals("Bearer ghp_abc", TtsModelRepos.authHeader("https://api.github.com/repos/a/b/releases", " ghp_abc "))
        assertNull(TtsModelRepos.authHeader("https://api.github.com/repos/a/b/releases", ""))
        // توکن هرگز به Hugging Face یا میزبان‌های دیگر فرستاده نمی‌شود
        assertNull(TtsModelRepos.authHeader("https://huggingface.co/api/models/a/b", "ghp_abc"))
        assertNull(TtsModelRepos.authHeader("https://evil.example.com/api.github.com/x", "ghp_abc"))
        assertNull(TtsModelRepos.authHeader("not a url", "ghp_abc"))
    }

    @Test
    fun builtinRepos_includeVerifiedSherpaRepos() {
        val ids = TtsModelRepos.BUILTIN.map { it.stored() }
        assertTrue(ids.contains("gh:k2-fsa/sherpa-onnx@tts-models,vocoder-models"))
        assertTrue(ids.contains("hf:rhasspy/piper-voices"))
        assertTrue(ids.contains("hf:csukuangfj/vits-piper-fa_IR-gyro-medium"))
        assertTrue(ids.contains("hf:csukuangfj/kokoro-multi-lang-v1_1"))
        assertTrue(ids.contains("hf:csukuangfj/matcha-icefall-zh-baker"))
        assertEquals("every built-in repo can be parsed back", ids.size, ids.mapNotNull { TtsModelRepos.parseSpec(it) }.size)
    }

    @Test
    fun hfFolderRepo_withRootModelBecomesOneFolderItem() {
        // ساختار واقعی csukuangfj/kokoro-multi-lang-v1_1: مدل و tokens.txt در ریشهٔ مخزن
        val files = listOf(
            "model.onnx" to 326_000_000L, "tokens.txt" to 1_110L, "voices.bin" to 5_000_000L,
            "lexicon-us-en.txt" to 5L, "lexicon-zh.txt" to 2L, "date-zh.fst" to 3L,
            "dict/jieba.dict.utf8" to 4L, "espeak-ng-data/phontab" to 1L, ".gitattributes" to 1L, "README.md" to 1L
        )
        val spec = TtsModelRepos.Spec(TtsModelRepos.Source.HF, "csukuangfj", "kokoro-multi-lang-v1_1")
        val items = TtsModelRepos.itemsFromHfTree(spec, "main", files)
        assertEquals(1, items.size)
        val it = items[0]
        assertEquals(TtsModelRepos.Kind.FOLDER, it.kind)
        assertEquals("kokoro-multi-lang-v1_1", it.id)
        assertTrue(it.files.any { f -> f.rel == "dict/jieba.dict.utf8" })
        assertTrue(it.files.none { f -> f.rel.startsWith(".git") })
    }

    @Test
    fun vocoderAndArchiveNames() {
        assertTrue(TtsModelRepos.isVocoderName("vocos-22khz-univ.onnx"))
        assertTrue(TtsModelRepos.isVocoderName("hifigan_v2.onnx"))
        assertFalse(TtsModelRepos.isVocoderName("model.onnx"))
        assertTrue(TtsModelRepos.isArchive("x.TAR.BZ2"))
        assertFalse(TtsModelRepos.isArchive("x.onnx"))
        assertEquals("fa_IR-gyro-medium", TtsModelRepos.archiveId("vits-piper-fa_IR-gyro-medium.tar.bz2"))
    }
}
