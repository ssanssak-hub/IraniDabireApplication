package com.example.persianfontkeyboard

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** فهرست کانال‌های ۱۸+ همراه برنامه (assets/sat_adult_extra.m3u). */
class TvrAdultExtraAssetTest {

    private fun asset(): String = File("../tvradio-module/assets/sat_adult_extra.m3u").readText()

    @Test
    fun allNineChannelsParseAndAreAdult() {
        val r = StreamM3u.parse(asset())
        assertEquals(0, r.skipped)
        assertEquals(9, r.channels.size)
        assertTrue(r.channels.all { StreamClassifier.isAdult(it) })
        val names = r.channels.map { it.name }
        assertTrue(names.any { it.contains("BRAZZERS", true) })
        assertTrue(names.any { it.contains("PLAYBOY", true) })
        assertTrue(names.contains("Adult tv"))
    }

    @Test
    fun urlsKeepParenthesesAndAreUnique() {
        val r = StreamM3u.parse(asset())
        assertEquals(r.channels.size, r.channels.map { it.url }.toSet().size)
        assertTrue(r.channels.any { it.url == "http://83.139.104.112/Content/HLS/Live/Channel(BRAZZERS_TV)/Stream(03)/index.m3u8" })
    }

    @Test
    fun presetIsAdultGatedAndPointsAtTheAsset() {
        val p = TvrPresets.all.first { it.id == "nsfw_extra" }
        assertTrue(TvrPresets.isAdult(p.id))
        assertTrue(p.url.startsWith(TvrPresets.ASSET_PREFIX))
        assertTrue(File("../tvradio-module/assets/" + p.url.removePrefix(TvrPresets.ASSET_PREFIX)).isFile)
    }
}
