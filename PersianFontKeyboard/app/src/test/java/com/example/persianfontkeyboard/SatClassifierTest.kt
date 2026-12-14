package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** دسته‌بندی خودکار کانال‌های «تماشای آنلاین شبکه‌های ماهواره‌ای» (بدون وابستگی به اندروید). */
class SatClassifierTest {

    private fun ch(
        name: String,
        group: String = "",
        country: String = "",
        language: String = "",
        tvgId: String = ""
    ) = SatChannel(
        id = name, name = name, rawName = name, url = "http://example.com/${name.hashCode()}.m3u8",
        group = group, country = country, language = language, tvgId = tvgId
    )

    // ------------------------------------------------------------------ دسته

    @Test fun groupLabelDecidesTheCategory() {
        assertEquals(SatCategory.NEWS, SatClassifier.classify(ch("Whatever", group = "News;Business")).category)
        assertEquals(SatCategory.MOVIES, SatClassifier.classify(ch("Whatever", group = "Movies")).category)
        assertEquals(SatCategory.KIDS, SatClassifier.classify(ch("Whatever", group = "Animation")).category)
    }

    @Test fun channelNameDecidesWhenThereIsNoGroup() {
        assertEquals(SatCategory.KIDS, SatClassifier.classify(ch("Cartoon Network")).category)
        assertEquals(SatCategory.SPORTS, SatClassifier.classify(ch("beIN Sports 1")).category)
        assertEquals(SatCategory.NEWS, SatClassifier.classify(ch("BBC News")).category)
    }

    @Test fun weakGeneralGroupIsOverriddenByTheName() {
        assertEquals(SatCategory.NEWS, SatClassifier.classify(ch("BBC News", group = "General")).category)
        assertEquals(SatCategory.GENERAL, SatClassifier.classify(ch("Zzz Channel", group = "General")).category)
    }

    @Test fun fallbackIsGeneralForIribAndOtherForUnknown() {
        assertEquals(SatCategory.GENERAL, SatClassifier.classify(ch("IRIB TV1", country = "ir")).category)
        assertEquals(SatCategory.OTHER, SatClassifier.classify(ch("Zzz Channel")).category)
    }

    @Test fun provincialIribChannelIsRecognised() {
        val info = SatClassifier.classify(ch("IRIB Fars", country = "ir"))
        assertEquals(SatCategory.PROVINCIAL, info.category)
        assertEquals(SatOrigin.IRANIAN, info.origin)
    }

    @Test fun persianNameGetsPersianOriginAndCategory() {
        // «شبکه خبر»
        val info = SatClassifier.classify(ch("\u0634\u0628\u06a9\u0647 \u062e\u0628\u0631"))
        assertEquals(SatOrigin.IRANIAN, info.origin)
        assertEquals(SatCategory.NEWS, info.category)
    }

    // ------------------------------------------------------------------ مبدأ

    @Test fun originFollowsCountryCode() {
        assertEquals(SatOrigin.IRANIAN, SatClassifier.classify(ch("Some Channel", country = "ir")).origin)
        assertEquals(SatOrigin.AFGHAN, SatClassifier.classify(ch("Some Channel", country = "af")).origin)
        assertEquals(SatOrigin.AFGHAN, SatClassifier.classify(ch("Some Channel", country = "tj")).origin)
        assertEquals(SatOrigin.FOREIGN, SatClassifier.classify(ch("Some Channel", country = "us")).origin)
    }

    @Test fun originFollowsLanguageAndAfghanBeatsPersian() {
        assertEquals(SatOrigin.IRANIAN, SatClassifier.classify(ch("Some Channel", language = "fas")).origin)
        assertEquals(SatOrigin.AFGHAN, SatClassifier.classify(ch("Some Channel", language = "prs")).origin)
        assertEquals(SatOrigin.AFGHAN, SatClassifier.classify(ch("Some Channel", language = "fas;prs")).origin)
    }

    @Test fun originFollowsKnownNameWords() {
        val tolo = SatClassifier.classify(ch("Tolo News"))
        assertEquals(SatOrigin.AFGHAN, tolo.origin)
        assertEquals(SatCategory.NEWS, tolo.category)
        assertEquals(SatOrigin.IRANIAN, SatClassifier.classify(ch("Manoto")).origin)
    }

    @Test fun sourceHintOnlyAppliesWhenChannelHasNoClearSign() {
        val unknown = ch("Some Channel")
        assertEquals(SatOrigin.IRANIAN, SatClassifier.classify(unknown, SatOrigin.IRANIAN).origin)
        assertEquals(SatOrigin.FOREIGN, SatClassifier.classify(unknown, null).origin)
        // نشانهٔ روشن خود کانال از حدس منبع مهم‌تر است
        assertEquals(SatOrigin.AFGHAN, SatClassifier.classify(ch("Some Channel", country = "af"), SatOrigin.IRANIAN).origin)
    }

    @Test fun urduLettersAreNotTakenAsPersian() {
        // «ٹی وی» حرف «ٹ» مخصوص اردو دارد
        assertEquals(SatOrigin.FOREIGN, SatClassifier.classify(ch("\u0679\u06cc \u0648\u06cc")).origin)
    }

    // ------------------------------------------------------------------ ۱۸+

    @Test fun adultChannelsAreDetected() {
        assertTrue(SatClassifier.isAdult(ch("Playboy TV")))
        assertTrue(SatClassifier.isAdult(ch("Hot XXX Movies")))
        assertTrue(SatClassifier.isAdult(ch("Foo", group = "XXX")))
        assertFalse(SatClassifier.isAdult(ch("BBC News")))
    }

    @Test fun adultChannelsNeverReachTheList() {
        val items = SatClassifier.buildItems(listOf(ch("Playboy TV"), ch("BBC News")))
        assertEquals(1, items.size)
        assertEquals("BBC News", items[0].name)
    }

    // ------------------------------------------------------------------ کلید و ادغام لینک‌ها

    @Test fun keyIgnoresQualitySuffixOfTvgId() {
        assertEquals("bbcnews.uk", SatClassifier.keyOf(ch("BBC News", tvgId = "BBCNews.uk@SD")))
        assertEquals("bbcnews", SatClassifier.keyOf(ch("BBC News")))
    }

    @Test fun variantsOfOneChannelMergeAndSortByQuality() {
        fun v(url: String, h: Int, geo: Boolean = false, logo: String = "") = SatChannel(
            id = url, name = "X News", rawName = "X News", url = url, tvgId = "X.us@SD",
            height = h, geoBlocked = geo, logo = logo
        )
        val items = SatClassifier.buildItems(
            listOf(v("http://e/a", 480), v("http://e/b", 1080, logo = "http://e/logo.png"), v("http://e/c", 720, geo = true), v("http://e/a", 480))
        )
        assertEquals(1, items.size)
        val it = items[0]
        // بدون محدودیت منطقه اول، بالاترین کیفیت اول، لینک تکراری حذف
        assertEquals(listOf("http://e/b", "http://e/a", "http://e/c"), it.variants.map { x -> x.url })
        assertEquals("http://e/b", it.best.url)
        assertEquals("http://e/logo.png", it.logo)
    }

    @Test fun iranianChannelsComeBeforeForeignOnes() {
        val items = SatClassifier.buildItems(listOf(ch("BBC News"), ch("Some Channel", country = "ir")))
        assertEquals(2, items.size)
        assertEquals(SatOrigin.IRANIAN, items[0].info.origin)
        assertEquals(SatOrigin.FOREIGN, items[1].info.origin)
    }

    // ------------------------------------------------------------------ نرمال‌سازی و نام کشورها

    @Test fun normUnifiesArabicLettersAndSeparators() {
        assertEquals("\u06cc \u06a9 \u0647 x", SatClassifier.norm("\u064a \u0643_\u0629-X"))
        assertEquals("a b", SatClassifier.norm("  A\u200cB ".replace("B", " B")))
    }

    @Test fun countryNames() {
        assertEquals("Iran", SatClassifier.countryName("ir", true))
        assertEquals("United Kingdom", SatClassifier.countryName("gb", true))
        assertEquals("United Kingdom", SatClassifier.countryName("uk", true))
        assertEquals("Unknown", SatClassifier.countryName("", true))
        assertEquals("ZZ", SatClassifier.countryName("zz", false))
    }

    @Test fun categoryTitlesAreBilingual() {
        assertEquals("News", SatCategory.NEWS.title(true))
        assertTrue(SatCategory.NEWS.title(false).isNotBlank())
        assertEquals("Iranian & Persian", SatOrigin.IRANIAN.title(true))
    }
}
