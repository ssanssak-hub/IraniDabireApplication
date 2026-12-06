package com.example.persianfontkeyboard.translate

import com.example.persianfontkeyboard.SubtitleLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

class LiveTranslateCoreTest {

    private val lines = listOf(
        SubtitleLine("a", 1.0, 2.0),
        SubtitleLine("b", 3.0, 4.0),
        SubtitleLine("c", 3.5, 6.0),
        SubtitleLine("d", 8.0, 9.0)
    )

    @Test fun cueLookup() {
        assertEquals(-1, SubtitleLookup.cueIndexAt(lines, 0.5))
        assertEquals(0, SubtitleLookup.cueIndexAt(lines, 1.5))
        assertEquals(-1, SubtitleLookup.cueIndexAt(lines, 2.5))
        assertEquals(2, SubtitleLookup.cueIndexAt(lines, 3.7))      // خط‌های هم‌پوشان: تازه‌ترین
        assertEquals(2, SubtitleLookup.cueIndexAt(lines, 5.0))      // b تمام شده، c هنوز هست
        assertEquals(3, SubtitleLookup.cueIndexAt(lines, 8.5))
        assertEquals(-1, SubtitleLookup.cueIndexAt(emptyList(), 1.0))
    }

    @Test fun firstIndexFrom() {
        assertEquals(0, SubtitleLookup.firstIndexFrom(lines, 0.0))
        assertEquals(1, SubtitleLookup.firstIndexFrom(lines, 2.5))
        assertEquals(3, SubtitleLookup.firstIndexFrom(lines, 100.0))
    }

    @Test fun translationOrderGoesForwardThenBack() {
        val taken = BooleanArray(5)
        assertEquals(2, TranslationOrder.next(taken, 2))
        taken[2] = true; taken[3] = true; taken[4] = true
        assertEquals(1, TranslationOrder.next(taken, 2))
        taken[1] = true; taken[0] = true
        assertEquals(-1, TranslationOrder.next(taken, 2))
        assertEquals(-1, TranslationOrder.next(BooleanArray(0), 0))
    }

    @Test fun captionMix() {
        val t = CaptionMix.mix("hello", "سلام", CaptionMix.SHOW_TRANSLATED)
        assertEquals("سلام", t.primary); assertNull(t.secondary)
        val b = CaptionMix.mix("hello", "سلام", CaptionMix.SHOW_BILINGUAL)
        assertEquals("سلام", b.primary); assertEquals("hello", b.secondary)
        assertEquals("hello", CaptionMix.mix("hello", "سلام", CaptionMix.SHOW_ORIGINAL).primary)
        assertEquals("hello", CaptionMix.mix("hello", null, CaptionMix.SHOW_TRANSLATED).primary)
        assertNull(CaptionMix.mix("hello", "hello", CaptionMix.SHOW_BILINGUAL).secondary)
        assertEquals("سلام\nhello", CaptionMix.forExport("hello", "سلام", true))
        assertEquals("hello", CaptionMix.forExport("hello", null, true))
    }

    @Test fun liveTrackOrderingAndReplace() {
        val track = LiveTrack()
        track.add(10.0, 12.0, "x")
        track.add(1.0, 3.0, "y")
        assertEquals(listOf("y", "x"), track.snapshot().map { it.original })
        // شناسایی دوبارهٔ همان بازه، خط قدیمی را عوض می‌کند
        track.add(1.1, 3.0, "y2")
        assertEquals(listOf("y2", "x"), track.snapshot().map { it.original })
        assertEquals("y2", track.cueAt(2.0)?.original)
        assertNull(track.cueAt(5.0))
        // ترجمهٔ دیررس تا زمان خواندن نمایش داده می‌شود
        val c = track.snapshot()[0]
        c.showUntil = 6.0
        assertNotNull(track.cueAt(5.0))
    }

    @Test fun liveTrackCap() {
        val track = LiveTrack(maxCues = 3)
        for (i in 0 until 6) track.add(i * 10.0, i * 10.0 + 2, "c$i")
        assertEquals(3, track.size)
        assertEquals("c3", track.snapshot().first().original)
    }

    private fun sine(rate: Int, seconds: Double, freq: Double, channels: Int = 1): ByteBuffer {
        val n = (rate * seconds).toInt()
        val bb = ByteBuffer.allocate(n * channels * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until n) {
            val v = (sin(2 * PI * freq * i / rate) * 16000).toInt().toShort()
            repeat(channels) { bb.putShort(v) }
        }
        bb.flip()
        return bb
    }

    @Test fun resampleLengthsAndChunkContinuity() {
        for (rate in listOf(48_000, 44_100, 16_000, 8_000)) {
            val r = PcmResampler16k(rate, 2, 2, false)
            assertTrue(r.supported())
            val out = r.convert(sine(rate, 1.0, 440.0, channels = 2))
            assertEquals(16_000.0, out.size.toDouble(), 2.0)
        }
        // تکه‌تکه دادن همان تعداد نمونه را می‌دهد
        val whole = PcmResampler16k(48_000, 1, 2, false).convert(sine(48_000, 2.0, 300.0)).size
        val r = PcmResampler16k(48_000, 1, 2, false)
        val src = sine(48_000, 2.0, 300.0)
        var parts = 0
        while (src.remaining() > 0) {
            val n = minOf(src.remaining(), 1001 * 2)
            val slice = ByteArray(n); src.get(slice)
            parts += r.convert(ByteBuffer.wrap(slice)).size
        }
        assertEquals(whole.toDouble(), parts.toDouble(), 3.0)
    }

    @Test fun resamplePreservesAmplitudeAndDownmixes() {
        val out = PcmResampler16k(48_000, 2, 2, false).convert(sine(48_000, 0.5, 200.0, channels = 2))
        val peak = out.maxOf { kotlin.math.abs(it.toInt()) }
        assertTrue("peak=$peak", peak in 14_000..16_500)
        // کانال‌های مخالف همدیگر را خنثی می‌کنند
        val bb = ByteBuffer.allocate(4 * 480).order(ByteOrder.LITTLE_ENDIAN)
        repeat(480) { bb.putShort(10_000); bb.putShort(-10_000) }
        bb.flip()
        assertTrue(PcmResampler16k(16_000, 2, 2, false).convert(bb).all { kotlin.math.abs(it.toInt()) <= 1 })
    }

    @Test fun resampleFloatAnd24Bit() {
        val f = ByteBuffer.allocate(4 * 480).order(ByteOrder.LITTLE_ENDIAN)
        repeat(480) { f.putFloat(0.5f) }
        f.flip()
        val o = PcmResampler16k(16_000, 1, 4, true).convert(f)
        assertEquals(480, o.size)
        assertEquals(16383.0, o[100].toDouble(), 2.0)
        val b = ByteBuffer.allocate(3 * 100).order(ByteOrder.LITTLE_ENDIAN)
        repeat(100) { b.put(0).put(0).put(0x40) }      // 0x400000 = 0.5
        b.flip()
        val o2 = PcmResampler16k(16_000, 1, 3, false).convert(b)
        assertEquals(16383.0, o2[10].toDouble(), 2.0)
        assertFalse(PcmResampler16k(16_000, 1, 1, false).supported())
    }

    private fun speech(seconds: Double, amp: Int): ShortArray =
        ShortArray((16_000 * seconds).toInt()) { (sin(2 * PI * 220 * it / 16_000) * amp).toInt().toShort() }

    @Test fun chunkerCutsAtSilence() {
        val c = EnergyChunker()
        c.push(speech(3.0, 6000))
        assertNull(c.poll())                        // هنوز سکوتِ پایانی نیامده
        c.push(ShortArray(16_000 / 2))              // نیم ثانیه سکوت
        val chunk = c.poll()
        assertNotNull(chunk)
        assertTrue(chunk!!.hasSpeech)
        assertEquals(0L, chunk.startSample)
        assertEquals(0, c.bufferedSamples)
    }

    @Test fun chunkerSkipsSilenceAndForcesCutOnLongSpeech() {
        val s = EnergyChunker()
        s.push(ShortArray(16_000 * 3))
        val silent = s.poll()
        assertNotNull(silent); assertFalse(silent!!.hasSpeech)

        val l = EnergyChunker()
        l.push(speech(10.0, 6000))
        val forced = l.poll()
        assertNotNull(forced)
        assertTrue(forced!!.pcm.size in 16_000 * 3..16_000 * 10)
        assertTrue(forced.hasSpeech)
        assertTrue(l.bufferedSamples > 0 || forced.pcm.size == 160_000)
    }

    @Test fun chunkerClockResets() {
        val c = EnergyChunker()
        c.push(speech(1.0, 6000))
        c.drain()
        c.resetClock()
        c.push(speech(3.0, 6000)); c.push(ShortArray(8_000))
        assertEquals(0L, c.poll()!!.startSample)
    }
}
