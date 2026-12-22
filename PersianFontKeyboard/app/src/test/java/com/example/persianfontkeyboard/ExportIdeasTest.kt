package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.glyphrender.AnimStyle
import com.example.persianfontkeyboard.glyphrender.BatchNames
import com.example.persianfontkeyboard.glyphrender.CanvasSize
import com.example.persianfontkeyboard.glyphrender.GlyphAnimStyles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportIdeasTest {

    // ---- پیش‌تنظیم‌ها
    @Test fun storyPreset() {
        val o = AnimExportSettings.presetOpts(AnimExportSettings.Preset.STORY, 2000)
        assertEquals(6000L, o.durationMs); assertEquals(30, o.fps)
    }

    @Test fun telegramCapsAtThreeSeconds() {
        val long = AnimExportSettings.presetOpts(AnimExportSettings.Preset.TELEGRAM_STICKER, 5000)
        assertEquals(3000L, long.durationMs); assertTrue(long.fit)
        val short = AnimExportSettings.presetOpts(AnimExportSettings.Preset.TELEGRAM_STICKER, 2000)
        assertEquals(0L, short.durationMs); assertFalse(short.fit)
    }

    // ---- حافظه
    private val opts = AnimExportSettings.Opts(0L, 30, 0L, false)
    private val sz = AnimExportSettings.Sizing(1080, 600, 720, false)

    @Test fun fitsWhenMemoryIsPlentiful() {
        val a = AnimExportSettings.checkMemory(opts, 3000, 1f, sz, 2_000_000_000L)
        assertTrue(a.fits); assertNull(a.suggestion)
    }

    @Test fun suggestsSmallerSettingWhenTight() {
        val o = AnimExportSettings.Opts(20_000L, 30, 0L, false)
        val a = AnimExportSettings.checkMemory(o, 3000, 1f, sz, 120_000_000L)
        assertFalse(a.fits)
        val s = a.suggestion
        assertNotNull(s)
        val plan = AnimExportSettings.plan(s!!, 3000, 1f, 1080, 600, 720, false)
        assertTrue(AnimExportSettings.neededBytes(plan, false) <= (120_000_000L * AnimExportSettings.SAFE_FRACTION).toLong())
    }

    // ---- تاری و تیرگی
    @Test fun blurKeepsFlatColorAndSmoothsEdge() {
        val flat = IntArray(16 * 16) { 0xFF336699.toInt() }
        assertTrue(BoxBlur.blurArgb(flat, 16, 16, 3).all { it == 0xFF336699.toInt() })
        val edge = IntArray(16 * 16) { if (it % 16 < 8) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
        val out = BoxBlur.blurArgb(edge, 16, 16, 3)
        val mid = out[8] and 255
        assertTrue(mid in 10..245)
    }

    @Test fun dimAndRadius() {
        assertEquals(0, BoxBlur.dimAlpha(0)); assertEquals(204, BoxBlur.dimAlpha(500))
        assertEquals(0, BoxBlur.radiusFor(0, 300)); assertTrue(BoxBlur.radiusFor(1, 10) >= 1)
    }

    // ---- برچسب و ZIP
    @Test fun tagCodecRoundTrip() {
        val m = mapOf("bg_aa11bb.jpg" to "طبیعت", "bg_cc22dd.jpg" to "  ")
        val back = BgTagCodec.decode(BgTagCodec.encode(m))
        assertEquals(mapOf("bg_aa11bb.jpg" to "طبیعت"), back)
    }

    @Test fun archiveRulesRejectTraversal() {
        assertTrue(BgArchiveRules.isSafeImageName("bg_0123456789abcd.jpg"))
        assertFalse(BgArchiveRules.isSafeImageName("../bg_0123456789abcd.jpg"))
        assertFalse(BgArchiveRules.isSafeImageName("evil.sh"))
        assertEquals("bg_0123456789abcd.jpg", BgArchiveRules.baseName("x/../y/bg_0123456789abcd.jpg"))
    }

    // ---- امضا
    @Test fun signatureAnchor() {
        val (x, y) = ExportSignature.anchor(ExportSignature.Corner.BOTTOM_RIGHT, 1000f, 500f, 100f, 20f, 10f)
        assertEquals(890f, x); assertEquals(470f, y)
        val (x2, y2) = ExportSignature.anchor(ExportSignature.Corner.TOP_LEFT, 1000f, 500f, 100f, 20f, 10f)
        assertEquals(10f, x2); assertEquals(10f, y2)
    }

    // ---- سبک‌های انیمیشن: فریم آخر کامل است
    @Test fun finalFrameIsComplete() {
        assertEquals(1f, GlyphAnimStyles.letterAppear(1f, 4, 5), 1e-4f)
        assertEquals(5, GlyphAnimStyles.typewriterShown(1f, 5)); assertEquals(0, GlyphAnimStyles.typewriterShown(0f, 5))
        assertEquals(1f, GlyphAnimStyles.traceFill(1f), 1e-4f)
        assertEquals(1f, GlyphAnimStyles.traceFraction(1f, 4, 5), 1e-4f)
        assertEquals(0f, GlyphAnimStyles.waveOffset(1f, 2, 5, 30f), 1e-4f)
        assertEquals(1f, GlyphAnimStyles.waveAlpha(1f, 4, 5), 1e-4f)
        assertTrue(GlyphAnimStyles.wipeFront(1f, 0f, 100f, true, 20f) <= -20f + 1e-3f)
        assertTrue(GlyphAnimStyles.wipeFront(1f, 0f, 100f, false, 20f) >= 120f - 1e-3f)
        assertEquals(8, AnimStyle.values().size)
    }

    // ---- گروهی
    @Test fun batchNames() {
        assertEquals(listOf("الف", "ب"), BatchNames.parseWords("الف\n\n ب \nالف"))
        assertEquals(3, BatchNames.parseWords("a\nb\nc\nd", 3).size)
        assertEquals("a_b", BatchNames.safeName("a/b"))
        assertEquals("word", BatchNames.safeName("///"))
        assertEquals("01_x.png", BatchNames.entryName(1, 9, "x", "png"))
    }

    // ---- قالب من
    @Test fun templateCodecRoundTrip() {
        val t = ExportTemplates.Template("استوری من\tتست", mapOf("fps" to "30", "x_style" to "wave", "sig_text" to "a=b&c\nd"))
        val back = ExportTemplates.decode(ExportTemplates.encode(listOf(t)))
        assertEquals(1, back.size)
        assertEquals("استوری من\tتست", back[0].name)
        assertEquals(t.values, back[0].values)
        assertEquals(mapOf("style" to "wave"), ExportTemplates.extrasOf(back[0].values))
    }

    @Test fun templateUpsertAndLimit() {
        var list = emptyList<ExportTemplates.Template>()
        for (i in 1..25) list = ExportTemplates.upsert(list, ExportTemplates.Template("t$i", emptyMap()))
        assertEquals(ExportTemplates.MAX, list.size)
        assertEquals("t25", list.last().name)
        list = ExportTemplates.upsert(list, ExportTemplates.Template("t10", mapOf("a" to "1")))
        assertEquals("t10", list.last().name); assertEquals(ExportTemplates.MAX, list.size)
        assertEquals(ExportTemplates.MAX - 1, ExportTemplates.remove(list, "t10").size)
    }

    @Test fun templateOptsRoundTrip() {
        val base = AnimExportSettings.Opts(0L, 12, 0L, false)
        val o = AnimExportSettings.Opts(4500L, 24, 500L, true)
        assertEquals(o, ExportTemplates.mapToOpts(ExportTemplates.optsToMap(o), base))
        // مقدار نامعتبر: به پایه برمی‌گردد
        assertEquals(12, ExportTemplates.mapToOpts(mapOf("fps" to "999"), base).fps)
    }

    // ---- سبک‌های تازه
    @Test fun newStylesEndComplete() {
        assertEquals(1f, GlyphAnimStyles.bounceEase(1f), 1e-4f)
        assertEquals(0f, GlyphAnimStyles.bounceEase(0f), 1e-4f)
        assertEquals(1f, GlyphAnimStyles.bounceProgress(1f, 4, 5), 1e-4f)
        assertEquals(0f, GlyphAnimStyles.glowStrength(0f), 1e-4f)
        assertEquals(0f, GlyphAnimStyles.glowStrength(1f), 1e-4f)
        assertTrue(GlyphAnimStyles.glowStrength(0.6f) > 0.9f)
        assertTrue(GlyphAnimStyles.glowCenter(0.3f, 0f, 100f, true, 20f) > GlyphAnimStyles.glowCenter(0.9f, 0f, 100f, true, 20f))
        assertTrue(GlyphAnimStyles.penPressure(0.5f) > GlyphAnimStyles.penPressure(0f))
        assertEquals(8, AnimStyle.values().size)
    }

    // ---- امضای متحرک
    @Test fun signatureFade() {
        assertEquals(1f, ExportSignature.fadeFactor(0f, false), 1e-4f)
        assertEquals(0f, ExportSignature.fadeFactor(0.5f, true), 1e-4f)
        assertEquals(1f, ExportSignature.fadeFactor(1f, true), 1e-4f)
        assertTrue(ExportSignature.fadeFactor(0.85f, true) in 0.1f..0.9f)
    }

    // ---- اندازهٔ بوم
    @Test fun canvasSizes() {
        assertFalse(CanvasSize.AUTO.isFixed)
        assertEquals(1920, CanvasSize.STORY.h)
        assertEquals(CanvasSize.AUTO, CanvasSize.byId("???"))
        assertTrue(CanvasSize.values().filter { it.isFixed }.all { it.w % 2 == 0 && it.h % 2 == 0 })
    }
}
