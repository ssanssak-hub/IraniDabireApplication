package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SatPersianPresetsTest {
    @Test fun provincialAndPersianListsExistAndAreOnByDefault() {
        for (id in listOf("ir_provincial", "ir_national", "fa_all", "freetv_ir", "fa_sat_news", "fa_sat_movies")) {
            val p = SatPresets.byId(id)
            assertNotNull(id, p)
            assertTrue(id, p!!.defaultOn)
            assertEquals(id, SatOrigin.IRANIAN, p.hint)
            assertTrue(id, p.url.startsWith("https://"))
        }
    }

    @Test fun presetIdsAreUnique() {
        val ids = SatPresets.all.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test fun newPersianPresetsAreNotAdult() {
        val persian = SatPresets.all.filter { it.addedIn >= 4 && it.hint == SatOrigin.IRANIAN }
        assertTrue(persian.isNotEmpty())
        assertTrue(persian.none { SatPresets.isAdult(it.id) })
    }

    @Test fun adultPresetsAreOffByDefault() {
        assertTrue(SatPresets.all.filter { SatPresets.isAdult(it.id) }.none { it.defaultOn })
    }

    @Test fun provincialGroupTitleIsClassified() {
        val ch = SatChannel(
            id = "x", name = "Dena | شبکه دنا", rawName = "Dena | شبکه دنا", url = "https://h.tv/dena.m3u8",
            group = "IRIB Provincial Networks | شبکه‌های استانی", tvgId = "DenaTV.ir", logo = "", country = "", language = "fas",
            sourceId = "ir_provincial", headers = emptyMap(), hint = SatOrigin.IRANIAN
        )
        assertEquals(SatCategory.PROVINCIAL, SatClassifier.classify(ch).category)
    }
}
