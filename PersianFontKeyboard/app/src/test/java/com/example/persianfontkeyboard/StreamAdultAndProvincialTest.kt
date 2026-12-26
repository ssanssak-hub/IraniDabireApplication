package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** دستهٔ «۱۸+» و شناسایی شبکه‌های استانی (بدون وابستگی به اندروید). */
class StreamAdultAndProvincialTest {

    private fun ch(name: String, group: String = "", country: String = "") = StreamChannel(
        id = name, name = name, rawName = name, url = "http://example.com/${name.hashCode()}.m3u8",
        group = group, country = country
    )

    @Test fun adultChannelLandsInAdultCategoryWhenUnlocked() {
        val items = StreamClassifier.buildItems(listOf(ch("Playboy TV"), ch("BBC News")), includeAdult = true)
        val adult = items.first { it.name == "Playboy TV" }
        assertEquals(StreamCategory.ADULT, adult.info.category)
        assertTrue(adult.info.adult)
        assertEquals(StreamCategory.NEWS, items.first { it.name == "BBC News" }.info.category)
    }

    @Test fun adultCategoryIsAbsentWhenLocked() {
        val items = StreamClassifier.buildItems(listOf(ch("Playboy TV"), ch("Foo", group = "XXX"), ch("BBC News")))
        assertEquals(listOf("BBC News"), items.map { it.name })
        assertTrue(items.none { it.info.category == StreamCategory.ADULT })
    }

    @Test fun adultCategoryIsBilingual() {
        assertEquals("18+ (adults only)", StreamCategory.ADULT.title(true))
        assertTrue(StreamCategory.ADULT.title(false).isNotBlank())
    }

    @Test fun provincialNetworksByCityNameAreRecognised() {
        for (name in listOf("IRIB Tehran", "IRIB Mashhad", "IRIB Tabriz", "IRIB Shiraz", "IRIB Ahvaz", "IRIB Rasht", "IRIB Sanandaj")) {
            assertEquals(name, StreamCategory.PROVINCIAL, StreamClassifier.classify(ch(name, country = "ir")).category)
        }
    }

    @Test fun provincialGroupLabelIsRecognised() {
        assertEquals(StreamCategory.PROVINCIAL, StreamClassifier.classify(ch("Anything", group = "IRIB Provincial Networks")).category)
    }
}
