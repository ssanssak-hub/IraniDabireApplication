package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvrPersianPresetsTest {
    @Test fun provincialAndPersianListsExistAndAreOnByDefault() {
        for (id in listOf("ir_provincial", "ir_national", "fa_all", "freetv_ir", "fa_sat_news", "fa_sat_movies")) {
            val p = TvrPresets.byId(id)
            assertNotNull(id, p)
            assertTrue(id, p!!.defaultOn)
            assertEquals(id, StreamOrigin.IRANIAN, p.hint)
            assertTrue(id, p.url.startsWith("https://"))
        }
    }

    @Test fun presetIdsAreUnique() {
        val ids = TvrPresets.all.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test fun newPersianPresetsAreNotAdult() {
        val persian = TvrPresets.all.filter { it.addedIn >= 4 && it.hint == StreamOrigin.IRANIAN }
        assertTrue(persian.isNotEmpty())
        assertTrue(persian.none { TvrPresets.isAdult(it.id) })
    }

    @Test fun adultPresetsAreOffByDefault() {
        assertTrue(TvrPresets.all.filter { TvrPresets.isAdult(it.id) }.none { it.defaultOn })
    }

    @Test fun provincialGroupTitleIsClassified() {
        val ch = StreamChannel(
            id = "x", name = "Dena | شبکه دنا", rawName = "Dena | شبکه دنا", url = "https://h.tv/dena.m3u8",
            group = "IRIB Provincial Networks | شبکه‌های استانی", tvgId = "DenaTV.ir", logo = "", country = "", language = "fas",
            sourceId = "ir_provincial", headers = emptyMap(), hint = StreamOrigin.IRANIAN
        )
        assertEquals(StreamCategory.PROVINCIAL, StreamClassifier.classify(ch).category)
    }
}
