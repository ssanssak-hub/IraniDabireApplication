package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvrUpdateLogicTest {
    private val OK = TvrDeadLogic.OK
    private val DEAD = TvrDeadLogic.DEAD
    private val UNK = TvrDeadLogic.UNKNOWN
    private val H = 3600_000L

    // ------------------------------------------------------------ شمارندهٔ شکست

    @Test fun streakCountsOnlySeparatedFailures() {
        var st = UNK; var streak = 0; var at = 0L
        fun hit(status: Int, now: Long, count: Boolean = true) {
            val (s, a) = TvrDeadLogic.next(st, streak, at, status, now, count)
            streak = s; at = a; st = status
        }
        hit(DEAD, 10 * H)
        assertEquals(1, streak)
        hit(DEAD, 10 * H + 600_000L) // ده دقیقه بعد: همان نشست؛ شمرده نمی‌شود
        assertEquals(1, streak)
        hit(DEAD, 20 * H)
        assertEquals(2, streak)
        hit(DEAD, 40 * H)
        assertEquals(3, streak)
    }

    @Test fun healthyLinkResetsStreakAndUnknownKeepsIt() {
        var (s, a) = TvrDeadLogic.next(UNK, 0, 0, DEAD, 5 * H)
        assertEquals(1, s)
        val u = TvrDeadLogic.next(DEAD, s, a, UNK, 9 * H)
        assertEquals(1 to a, u)
        val ok = TvrDeadLogic.next(DEAD, s, a, OK, 9 * H)
        assertEquals(0 to 0L, ok)
    }

    @Test fun uncountedFailureDoesNotRaiseStreak() {
        // «مسابقهٔ لینک‌ها» هنگام باز کردن کانال با مهلت کوتاه: ممکن است لینک کند را مرده ببیند؛ نباید شمرده شود
        val r = TvrDeadLogic.next(OK, 0, 0, DEAD, 5 * H, count = false)
        assertEquals(0, r.first)
        val r2 = TvrDeadLogic.next(DEAD, 2, 3 * H, DEAD, 50 * H, count = false)
        assertEquals(2 to 3 * H, r2)
    }

    @Test fun quarantineNeedsThresholdAndExpires() {
        assertFalse(TvrDeadLogic.isQuarantined(2, 10 * H, 11 * H, 3))
        assertTrue(TvrDeadLogic.isQuarantined(3, 10 * H, 11 * H, 3))
        assertTrue(TvrDeadLogic.isQuarantined(5, 10 * H, 10 * H + TvrDeadLogic.QUARANTINE_MS - 1, 3))
        assertFalse(TvrDeadLogic.isQuarantined(5, 10 * H, 10 * H + TvrDeadLogic.QUARANTINE_MS, 3)) // بعد از ۷ روز دوباره شانس می‌گیرد
        assertFalse(TvrDeadLogic.isQuarantined(9, 10 * H, 11 * H, 0)) // آستانهٔ صفر = خاموش
    }

    @Test fun expiredQuarantineCountsAgainImmediatelyIfStillDead() {
        val at = 10 * H
        val after = at + TvrDeadLogic.QUARANTINE_MS + H
        val (s, _) = TvrDeadLogic.next(DEAD, 3, at, DEAD, after)
        assertEquals(4, s)
        assertTrue(TvrDeadLogic.isQuarantined(s, after, after, 3))
    }

    @Test fun networkSuspectWhenNothingAnswers() {
        assertTrue(TvrDeadLogic.networkSuspect(0, 12))
        assertFalse(TvrDeadLogic.networkSuspect(0, 5)) // نمونهٔ کم
        assertFalse(TvrDeadLogic.networkSuspect(3, 30))
        assertTrue(TvrDeadLogic.networkSuspect(2, 98)) // ۹۸٪ مرده
        assertFalse(TvrDeadLogic.networkSuspect(10, 90))
    }

    @Test fun dropOnlyWhenAReplacementExists() {
        // کانال a: لینک ۰ کنارگذاشته، لینک ۱ سالم ← حذف ۰. کانال b: تنها لینکش کنارگذاشته ← می‌ماند. کانال c: جایگزینش هم مرده ← می‌ماند
        val keys = listOf("a", "a", "b", "c", "c")
        val st = listOf(DEAD, OK, DEAD, DEAD, DEAD)
        val q = listOf(true, false, true, true, false)
        assertEquals(listOf(0), TvrDeadLogic.dropIndexes(keys, st, q))
    }

    @Test fun unknownReplacementCounts() {
        val keys = listOf("a", "a")
        assertEquals(listOf(0), TvrDeadLogic.dropIndexes(keys, listOf(DEAD, UNK), listOf(true, false)))
    }

    // ------------------------------------------------------------ گزارش

    @Test fun refreshedChannelsNeedPreviousNonHealthyBestAndNowHealthy() {
        val problem = listOf("a", "b", "c", "d")
        val pre = mapOf("a" to DEAD, "b" to OK, "c" to UNK) // d اصلاً نبود (همهٔ لینک‌هایش کنار رفته بود)
        val post = mapOf("a" to OK, "b" to OK, "c" to DEAD, "d" to OK)
        assertEquals(listOf("a", "d"), TvrReportLogic.refreshed(problem, pre, post))
    }

    @Test fun selectKeysKeepsPriorityDedupesAndCaps() {
        val out = TvrReportLogic.selectKeys(listOf("p1", "p2"), listOf("f1", "p1"), listOf("r1"), listOf("d1", "f1"), 5)
        assertEquals(listOf("p1", "p2", "f1", "r1", "d1"), out)
        assertEquals(listOf("p1", "p2", "f1"), TvrReportLogic.selectKeys(listOf("p1", "p2"), listOf("f1", "p1"), listOf("r1"), listOf("d1"), 3))
    }

    private fun sample(auto: Boolean = false, suspect: Boolean = false) = TvrUpdateReport(
        time = 1_700_000_000_000L, auto = auto, offline = false,
        sources = listOf(TvrSourceStat("Iran", 120, null, true), TvrSourceStat("Free-TV", 0, "HTTP 404", false)),
        totalLinks = 100, added = 7, removed = 3, tested = 40, working = 30, dead = 10, suspect = suspect,
        droppedLinks = 4, quarantinedTotal = 9, refreshedChannels = 2, refreshedNames = listOf("BBC", "VOA")
    )

    @Test fun reportJsonRoundTrip() {
        val r = TvrUpdateReport.fromJson(sample().toJson())
        assertEquals(2, r.sources.size)
        assertEquals("HTTP 404", r.sources[1].error)
        assertNull(r.sources[0].error)
        assertEquals(120, r.sources[0].links)
        assertEquals(listOf("BBC", "VOA"), r.refreshedNames)
        assertEquals(9, r.quarantinedTotal)
        assertEquals(1, r.failedSources)
        assertFalse(r.auto)
    }

    @Test fun historyKeepsNewestFirstAndIsCapped() {
        var h: List<TvrUpdateReport> = emptyList()
        for (i in 1..15) h = TvrUpdateReport.pushHistory(h, TvrUpdateReport(i.toLong(), false, false, emptyList(), 0, 0, 0, 0, 0, 0, false, 0, 0, 0, emptyList()))
        assertEquals(TvrUpdateReport.MAX_HISTORY, h.size)
        assertEquals(15L, h.first().time)
        val back = TvrUpdateReport.decodeList(TvrUpdateReport.encodeList(h))
        assertEquals(h.map { it.time }, back.map { it.time })
        assertTrue(TvrUpdateReport.decodeList("not json").isEmpty())
        assertTrue(TvrUpdateReport.decodeList(null).isEmpty())
    }

    @Test fun reportTextMentionsEverySourceAndTheKeyNumbers() {
        val t = TvrReportLogic.text(sample(), true, { it.toString() }, "date")
        assertTrue(t.contains("Iran: 120 links"))
        assertTrue(t.contains("Free-TV: error — HTTP 404"))
        assertTrue(t.contains("100 unique links"))
        assertTrue(t.contains("7 new"))
        assertTrue(t.contains("40 links tested: 30 working, 10 dead"))
        assertTrue(t.contains("4 dead links were set aside"))
        assertTrue(t.contains("2 channels got a fresh healthy link"))
        assertTrue(t.contains("BBC"))
        assertTrue(t.contains("manual update"))
        val fa = TvrReportLogic.text(sample(auto = true, suspect = true), false, { it.toString() }, "d")
        assertTrue(fa.contains("به‌روزرسانی خودکار"))
        assertTrue(fa.contains("احتمالاً اینترنت یا VPN"))
    }

    // ------------------------------------------------------------ آدرس مخزن

    private fun p(s: String): TvrRepoSpec = TvrRepoSpecLogic.parse(s) ?: throw AssertionError("باید معتبر باشد: $s")

    @Test fun parsesGithubForms() {
        assertEquals(TvrRepoSpec("github", "iptv-org", "iptv"), p("https://github.com/iptv-org/iptv"))
        assertEquals(TvrRepoSpec("github", "iptv-org", "iptv"), p("github.com/iptv-org/iptv.git"))
        assertEquals(TvrRepoSpec("github", "iptv-org", "iptv"), p("iptv-org/iptv"))
        assertEquals(TvrRepoSpec("github", "o", "r", "dev", "lists", false), p("https://github.com/o/r/tree/dev/lists"))
        assertEquals(TvrRepoSpec("github", "o", "r", "main", "a/b.m3u", true), p("https://github.com/o/r/blob/main/a/b.m3u"))
        assertEquals(TvrRepoSpec("github", "o", "r", "main", "x.m3u8", true), p("https://raw.githubusercontent.com/o/r/main/x.m3u8"))
        assertEquals(TvrRepoSpec("github", "o", "r"), p("https://github.com/o/r/issues"))
        assertEquals(TvrRepoSpec("github", "o", "r"), p("https://www.github.com/o/r/"))
    }

    @Test fun parsesHuggingFaceForms() {
        assertEquals(TvrRepoSpec("datasets", "me", "tv"), p("https://huggingface.co/datasets/me/tv"))
        assertEquals(TvrRepoSpec("spaces", "me", "app", "main", "pl", false), p("https://huggingface.co/spaces/me/app/tree/main/pl"))
        assertEquals(TvrRepoSpec("models", "me", "m"), p("https://huggingface.co/me/m"))
        assertEquals(TvrRepoSpec("datasets", "me", "tv", "main", "all.m3u", true), p("https://huggingface.co/datasets/me/tv/resolve/main/all.m3u"))
        assertEquals(TvrRepoSpec("datasets", "me", "tv", "main", "all.m3u", true), p("https://huggingface.co/datasets/me/tv/blob/main/all.m3u"))
    }

    @Test fun rejectsBadAddresses() {
        for (bad in listOf("", "   ", "https://example.com/a/b", "ftp://github.com/a/b", "https://github.com/onlyowner",
            "https://github.com/a/b/tree/main/../x", "not an address", "https://huggingface.co/datasets/onlyone", "javascript:alert(1)",
            "https://github.com/a b/c", "https://evil.com/github.com/a/b")) {
            assertNull("باید رد شود: $bad", TvrRepoSpecLogic.parse(bad))
        }
    }

    @Test fun pickAllFiltersByPrefixSizeAndAdultWords() {
        val files = listOf(
            "README.md" to 100L, "all.m3u" to 500L, "lists/ir.m3u8" to 300L, "lists/nsfw.m3u" to 300L, "lists/sub/x.m3u" to 50L,
            "other/y.m3u" to 50L, "big.m3u" to TvrRepoSpecLogic.MAX_FILE_BYTES + 1, "lists/z.txt" to 5L
        )
        assertEquals(listOf("all.m3u", "lists/ir.m3u8", "other/y.m3u", "lists/sub/x.m3u"), TvrRepoSpecLogic.pickAll(files, "").map { it.first })
        assertEquals(listOf("lists/ir.m3u8", "lists/sub/x.m3u"), TvrRepoSpecLogic.pickAll(files, "lists").map { it.first })
        assertEquals(listOf("lists/ir.m3u8", "lists/nsfw.m3u", "lists/sub/x.m3u"), TvrRepoSpecLogic.pickAll(files, "/lists/", allowAdult = true).map { it.first })
        assertEquals(2, TvrRepoSpecLogic.pickAll(files, "", max = 2).size)
        // «lists» نباید «lists2/…» را بگیرد
        assertTrue(TvrRepoSpecLogic.pickAll(listOf("lists2/a.m3u" to 1L), "lists").isEmpty())
    }

    @Test fun urlsAreEncodedAndMirrored() {
        val g = TvrRepoSpecLogic.githubUrls("o", "r", "main", "my lists/ایران.m3u")
        assertEquals("https://raw.githubusercontent.com/o/r/main/my%20lists/%D8%A7%DB%8C%D8%B1%D8%A7%D9%86.m3u", g[0])
        assertTrue(g[1].startsWith("https://cdn.jsdelivr.net/gh/o/r@main/"))
        assertEquals("https://huggingface.co/datasets/me/tv/resolve/main/a.m3u", TvrRepoSpecLogic.hfUrl("datasets", "me/tv", "", "a.m3u"))
        assertEquals("https://huggingface.co/me/m/resolve/dev/a.m3u", TvrRepoSpecLogic.hfUrl("models", "me/m", "dev", "a.m3u"))
        assertEquals("https://huggingface.co/api/spaces/me/app/tree/main?recursive=true", TvrRepoSpecLogic.hfTreeApi("spaces", "me/app", ""))
    }

    @Test fun customRepoJsonRoundTripAndKey() {
        val spec = TvrRepoSpec("github", "Me", "Tv", "dev", "lists", false)
        val r = TvrCustomRepo("repo_ab12", spec, "عنوان", false, 55L)
        val back = TvrCustomRepo.decodeList(TvrCustomRepo.encodeList(listOf(r)))
        assertEquals(1, back.size)
        assertEquals(spec, back[0].spec)
        assertEquals("عنوان", back[0].title)
        assertFalse(back[0].enabled)
        assertEquals(55L, back[0].addedAt)
        assertEquals(TvrRepoSpec("github", "me", "tv", "dev", "lists", false).key, spec.key) // بزرگی/کوچکی حروف مهم نیست
        assertTrue(TvrCustomRepo.decodeList("[{\"id\":\"\"}]").isEmpty())
        assertEquals("GitHub Me/Tv/lists", spec.defaultTitle())
    }
}
