package com.example.persianfontkeyboard.wordgame.learn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** قاعده‌های تازهٔ مبدل فارسی-عربی ← دبیره ایرانی: واو معادله، «ه» ناخوانا، IGi، Iy، iy، Pa، های/هایی و تغییر. */
class DabirehRulesTest {

    private fun k(fa: String) = DabirehCore.persianToKeys(fa)

    @Test fun vavMoadeleKeepsItsSkeleton() {
        assertEquals("xab", k("خواب"))
        assertEquals("xar", k("خوار"))
        assertEquals("xast", k("خواست"))
        assertEquals("xah", k("خواه"))
        assertEquals("xan", k("خوان"))
        assertEquals("xUr", k("خور"))
        assertEquals("xUd", k("خود"))
        assertEquals("xio", k("خویش"))
        assertEquals("xUo", k("خوش"))
        assertEquals("xajI", k("خواجه"))
    }

    @Test fun wordsContainingThoseWordsKeepTheSkeletonToo() {
        assertEquals("naxUo", k("ناخوش"))
        assertEquals("xabgah", k("خوابگاه"))
        assertEquals("bdxah", k("بدخواه"))
    }

    @Test fun khajegiIsIGi() {
        assertEquals("xajIGi", k("خواجگی"))
        assertEquals("xajIGi", k("خواجه گی"))
        assertEquals("xajIGi", k("خواجه\u200Cگی"))
        // برای واژه‌های دیگر گی‌دار، IGi فقط با گزینهٔ کاربر می‌آید
        assertEquals("rnGi", k("رنگی"))
        assertEquals("zndGi", k("زندگی"))
        assertEquals("rnIGi", DabirehCore.persianToKeys("رنگی", true, true))
        assertEquals("zndIGi", DabirehCore.persianToKeys("زندگی", true, true))
        assertEquals("rAnGi", k("رَنگی"))
    }

    @Test fun silentHeBeforeVowelMark() {
        assertEquals("xanI", k("خانه"))
        assertEquals("nAh", k("نَه"))
        assertEquals("gUh", k("گُه"))
        assertEquals("KI", k("کِه"))
        assertEquals("bI", k("به"))
        assertEquals("bIh", k("بِه"))
    }

    @Test fun kasraYaAndDoubleYa() {
        assertEquals("KIy", k("کِی"))
        assertEquals("Iy", k("اِی"))
        assertEquals("niy", k("نیی"))
    }

    @Test fun exceptionsHayeHayiAndTaghyir() {
        assertEquals("hayP", k("های"))
        assertEquals("hayi", k("هایی"))
        assertEquals("xanIhayP", k("خانه\u200Cهای"))
        assertEquals("tAPwir", k("تغییر"))
        assertEquals("tAPwirat", k("تغییرات"))
    }

    @Test fun dammaVavIsUv() {
        assertEquals("Uv", k("اُو"))
        assertEquals("nUv", k("نُو"))
        assertEquals("gUvhAr", k("گُوهَر"))
        assertEquals("sUvr", k("سُور"))
    }

    @Test fun middleAlefMaddIsPa() {
        assertEquals("qrPan", k("قرآن"))
        assertEquals("a", k("آ"))
    }

    @Test fun reverseWritesASingleYaExceptTaghyir() {
        assertEquals("تغییر", DabirehCore.keysToPersian("tAPwir"))
        assertEquals("کی", DabirehCore.keysToPersian("kiy").replace("\u0650", ""))
        assertEquals("قرآن", DabirehCore.keysToPersian("qUrPan"))
        assertEquals("خواجگی", DabirehCore.keysToPersian("xajIGi"))
    }

    @Test fun newMultiPronWordsRoundTrip() {
        for (w in LearnContent.multiPron) {
            assertTrue(w.keys, DabirehCore.usesOnly36(w.keys))
            assertTrue("${w.fa}: ${w.keys} vs ${w.latin}", DabirehCore.sameKeys(DabirehCore.latinToKeys(w.latin), w.keys))
        }
    }

    @Test fun uvDammaCanBeTurnedOff() {
        assertEquals("nUu", DabirehCore.persianToKeys("نُو", true, false, false))
        assertEquals("nUv", DabirehCore.persianToKeys("نُو", true, false, true))
        // «اُو» با ضمهٔ صریح همیشه Uv است
        assertEquals("Uv", DabirehCore.persianToKeys("اُو", true, false, false))
    }

    @Test fun personalExceptionsWinOverEveryRule() {
        val ex = mapOf(DabirehCore.canonPersian("رنگی") to "rAnGi")
        assertEquals("rAnGi xanI", DabirehCore.persianToKeys("رنگی خانه", true, true, true, ex))
        assertEquals("rnIGi", DabirehCore.persianToKeys("رنگی", true, true))
    }

    @Test fun explainRulesNamesTheAppliedRules() {
        assertTrue(DabirehCore.explainRules("خواجگی").any { it.contains("IGi") })
        assertTrue(DabirehCore.explainRules("بِه").any { it.contains("bIh") })
        assertTrue(DabirehCore.explainRules("به").any { it.contains("bI") })
        assertTrue(DabirehCore.explainRules("تغییر").any { it.contains("tAPwir") })
        assertTrue(DabirehCore.explainRules("نُو").any { it.contains("Uv") })
        assertTrue(DabirehCore.explainRules("قرآن").any { it.contains("Pa") })
        // رنگی: بدون گزینه IGi اعمال نمی‌شود و به گزینه اشاره می‌شود
        assertTrue(DabirehCore.explainRules("رنگی").any { it.contains("Gi") && !it.contains("← IGi") })
        assertTrue(DabirehCore.explainRules("رنگی", igiAll = true).any { it.contains("← IGi") })
    }

    @Test fun ambiguousWordsGetAWarning() {
        assertTrue(DabirehCore.explainRules("خوان").any { it.startsWith("⚠") })
        assertTrue(DabirehCore.explainRules("خار").any { it.startsWith("⚠") })
        assertTrue(DabirehCore.explainRules("خانه").none { it.startsWith("⚠") })
    }

    @Test fun newLessonStagesRoundTrip() {
        val ids = listOf("silent_h_marks", "iy_rules", "hay_rules", "igi_rules", "pa_rules", "uv_rules")
        for (id in ids) {
            val st = LearnContent.stages.first { it.id == id }
            assertTrue(id, st.words.isNotEmpty())
            for (w in st.words) {
                assertTrue(w.keys, DabirehCore.usesOnly36(w.keys))
                assertTrue("${w.fa}: ${w.keys} vs ${w.latin}", DabirehCore.sameKeys(DabirehCore.latinToKeys(w.latin), w.keys))
            }
        }
    }

    // ───────── اَو / ـَو ⇄ AV ⇄ av ─────────

    @Test fun fathaVavIsAvInDabireh() {
        assertEquals("AV", k("اَو"))
        assertEquals("AV", k("\u0640\u064Eو"))   // ـَو (کشیده + فتحه + و)
        assertEquals("nAV", k("نَو"))
        assertEquals("sAV", k("سَو"))
        // بدون فتحه رفتار پیشین می‌ماند (و پس از همخوان = u)
        assertEquals("nu", k("نو"))
    }

    @Test fun avIsAvInLatinAndBack() {
        assertEquals("av", DabirehCore.keysToLatin("AV"))
        assertEquals("AV", DabirehCore.latinToKeys("av"))
        assertEquals("nav", DabirehCore.keysToLatin("nAV"))
        assertEquals("nAV", DabirehCore.latinToKeys("nav"))
    }

    @Test fun avWritesFathaVavInArabicPersian() {
        assertEquals("ا\u064Eو", DabirehCore.keysToPersian("AV"))
        assertEquals("ن\u064Eو", DabirehCore.keysToPersian("nAV"))
        // رفت‌وبرگشت: فارسی ← دبیره ← فارسی
        assertEquals("ا\u064Eو", DabirehCore.keysToPersian(k("اَو")))
        assertEquals("ن\u064Eو", DabirehCore.keysToPersian(k("نَو")))
        // لاتین ← دبیره ← فارسی
        assertEquals("ا\u064Eو", DabirehCore.keysToPersian(DabirehCore.latinToKeys("av")))
    }

    @Test fun explainRulesMentionsAv() {
        assertTrue(DabirehCore.explainRules("اَو").any { it.contains("AV") })
        assertTrue(DabirehCore.explainRules("نَو").any { it.contains("AV") })
    }

    // ───────── تشدید، K/G و ذ ─────────

    @Test fun shaddaDoublesTheConsonantNotTheVowel() {
        assertEquals("mUAllIm", k("مُعَلِّم"))
        assertEquals("nAjjar", k("نَجّار"))
        assertEquals("qUVVAt", k("قُوَّت"))
        assertEquals("sAyyId", k("سَیِّد"))
        assertEquals("AVVAl", k("اَوَّل"))
        assertEquals("sIKKI", k("سِکِّه"))
    }

    @Test fun kgAfterVowelBeforeConsonantOrEnd() {
        assertEquals("sAG", k("سَگ"))
        assertEquals("paK", k("پاک"))
        assertEquals("AKbAr", k("اَکبَر"))
        assertEquals("kar", k("کار"))
        assertEquals("sG", k("سگ"))
        assertEquals("snG", k("سنگ"))
        assertEquals("AsKndr", k("اسکندر"))
        assertEquals("grm", k("گرم"))
        assertEquals("saɟ", DabirehCore.fixBackFrontLatin("sag"))
        assertEquals("sag", DabirehCore.fixBackFrontLatin("sag", typing = true))
        assertEquals("kuoK", DabirehCore.closedKg("kuok"))
    }
}
