package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** دسته‌بندی خودکار کانال‌های «پخش زنده شبکه‌های تلویزیونی و رادیویی» (بدون وابستگی به اندروید). */
class StreamClassifierTest {

    private fun ch(
        name: String,
        group: String = "",
        country: String = "",
        language: String = "",
        tvgId: String = ""
    ) = StreamChannel(
        id = name, name = name, rawName = name, url = "http://example.com/${name.hashCode()}.m3u8",
        group = group, country = country, language = language, tvgId = tvgId
    )

    // ------------------------------------------------------------------ دسته

    @Test fun groupLabelDecidesTheCategory() {
        assertEquals(StreamCategory.NEWS, StreamClassifier.classify(ch("Whatever", group = "News;Business")).category)
        assertEquals(StreamCategory.MOVIES, StreamClassifier.classify(ch("Whatever", group = "Movies")).category)
        assertEquals(StreamCategory.KIDS, StreamClassifier.classify(ch("Whatever", group = "Animation")).category)
    }

    @Test fun channelNameDecidesWhenThereIsNoGroup() {
        assertEquals(StreamCategory.KIDS, StreamClassifier.classify(ch("Cartoon Network")).category)
        assertEquals(StreamCategory.SPORTS, StreamClassifier.classify(ch("beIN Sports 1")).category)
        assertEquals(StreamCategory.NEWS, StreamClassifier.classify(ch("BBC News")).category)
    }

    @Test fun weakGeneralGroupIsOverriddenByTheName() {
        assertEquals(StreamCategory.NEWS, StreamClassifier.classify(ch("BBC News", group = "General")).category)
        assertEquals(StreamCategory.GENERAL, StreamClassifier.classify(ch("Zzz Channel", group = "General")).category)
    }

    @Test fun fallbackIsGeneralForIribAndOtherForUnknown() {
        assertEquals(StreamCategory.GENERAL, StreamClassifier.classify(ch("IRIB TV1", country = "ir")).category)
        assertEquals(StreamCategory.OTHER, StreamClassifier.classify(ch("Zzz Channel")).category)
    }

    @Test fun provincialIribChannelIsRecognised() {
        val info = StreamClassifier.classify(ch("IRIB Fars", country = "ir"))
        assertEquals(StreamCategory.PROVINCIAL, info.category)
        assertEquals(StreamOrigin.IRANIAN, info.origin)
    }

    @Test fun persianNameGetsPersianOriginAndCategory() {
        // «شبکه خبر»
        val info = StreamClassifier.classify(ch("\u0634\u0628\u06a9\u0647 \u062e\u0628\u0631"))
        assertEquals(StreamOrigin.IRANIAN, info.origin)
        assertEquals(StreamCategory.NEWS, info.category)
    }

    // ------------------------------------------------------------------ مبدأ

    @Test fun originFollowsCountryCode() {
        assertEquals(StreamOrigin.IRANIAN, StreamClassifier.classify(ch("Some Channel", country = "ir")).origin)
        assertEquals(StreamOrigin.AFGHAN, StreamClassifier.classify(ch("Some Channel", country = "af")).origin)
        assertEquals(StreamOrigin.AFGHAN, StreamClassifier.classify(ch("Some Channel", country = "tj")).origin)
        assertEquals(StreamOrigin.FOREIGN, StreamClassifier.classify(ch("Some Channel", country = "us")).origin)
    }

    @Test fun originFollowsLanguageAndAfghanBeatsPersian() {
        assertEquals(StreamOrigin.IRANIAN, StreamClassifier.classify(ch("Some Channel", language = "fas")).origin)
        assertEquals(StreamOrigin.AFGHAN, StreamClassifier.classify(ch("Some Channel", language = "prs")).origin)
        assertEquals(StreamOrigin.AFGHAN, StreamClassifier.classify(ch("Some Channel", language = "fas;prs")).origin)
    }

    @Test fun originFollowsKnownNameWords() {
        val tolo = StreamClassifier.classify(ch("Tolo News"))
        assertEquals(StreamOrigin.AFGHAN, tolo.origin)
        assertEquals(StreamCategory.NEWS, tolo.category)
        assertEquals(StreamOrigin.IRANIAN, StreamClassifier.classify(ch("Manoto")).origin)
    }

    @Test fun sourceHintOnlyAppliesWhenChannelHasNoClearSign() {
        val unknown = ch("Some Channel")
        assertEquals(StreamOrigin.IRANIAN, StreamClassifier.classify(unknown, StreamOrigin.IRANIAN).origin)
        assertEquals(StreamOrigin.FOREIGN, StreamClassifier.classify(unknown, null).origin)
        // نشانهٔ روشن خود کانال از حدس منبع مهم‌تر است
        assertEquals(StreamOrigin.AFGHAN, StreamClassifier.classify(ch("Some Channel", country = "af"), StreamOrigin.IRANIAN).origin)
    }

    @Test fun urduLettersAreNotTakenAsPersian() {
        // «ٹی وی» حرف «ٹ» مخصوص اردو دارد
        assertEquals(StreamOrigin.FOREIGN, StreamClassifier.classify(ch("\u0679\u06cc \u0648\u06cc")).origin)
    }

    // ------------------------------------------------------------------ ۱۸+

    @Test fun adultChannelsAreDetected() {
        assertTrue(StreamClassifier.isAdult(ch("Playboy TV")))
        assertTrue(StreamClassifier.isAdult(ch("Hot XXX Movies")))
        assertTrue(StreamClassifier.isAdult(ch("Foo", group = "XXX")))
        assertFalse(StreamClassifier.isAdult(ch("BBC News")))
    }

    @Test fun adultChannelsNeverReachTheList() {
        val items = StreamClassifier.buildItems(listOf(ch("Playboy TV"), ch("BBC News")))
        assertEquals(1, items.size)
        assertEquals("BBC News", items[0].name)
    }

    // ------------------------------------------------------------------ کلید و ادغام لینک‌ها

    @Test fun keyIgnoresQualitySuffixOfTvgId() {
        assertEquals("bbcnews.uk", StreamClassifier.keyOf(ch("BBC News", tvgId = "BBCNews.uk@SD")))
        assertEquals("bbcnews", StreamClassifier.keyOf(ch("BBC News")))
    }

    @Test fun variantsOfOneChannelMergeAndSortByQuality() {
        fun v(url: String, h: Int, geo: Boolean = false, logo: String = "") = StreamChannel(
            id = url, name = "X News", rawName = "X News", url = url, tvgId = "X.us@SD",
            height = h, geoBlocked = geo, logo = logo
        )
        val items = StreamClassifier.buildItems(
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
        val items = StreamClassifier.buildItems(listOf(ch("BBC News"), ch("Some Channel", country = "ir")))
        assertEquals(2, items.size)
        assertEquals(StreamOrigin.IRANIAN, items[0].info.origin)
        assertEquals(StreamOrigin.FOREIGN, items[1].info.origin)
    }

    // ------------------------------------------------------------------ نرمال‌سازی و نام کشورها

    @Test fun normUnifiesArabicLettersAndSeparators() {
        assertEquals("\u06cc \u06a9 \u0647 x", StreamClassifier.norm("\u064a \u0643_\u0629-X"))
        assertEquals("a b", StreamClassifier.norm("  A\u200cB ".replace("B", " B")))
    }

    @Test fun countryNames() {
        assertEquals("Iran", StreamClassifier.countryName("ir", true))
        assertEquals("United Kingdom", StreamClassifier.countryName("gb", true))
        assertEquals("United Kingdom", StreamClassifier.countryName("uk", true))
        assertEquals("Unknown", StreamClassifier.countryName("", true))
        assertEquals("ZZ", StreamClassifier.countryName("zz", false))
    }

    @Test fun categoryTitlesAreBilingual() {
        assertEquals("News", StreamCategory.NEWS.title(true))
        assertTrue(StreamCategory.NEWS.title(false).isNotBlank())
        assertEquals("Iranian & Persian", StreamOrigin.IRANIAN.title(true))
    }
}
