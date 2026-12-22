package com.example.persianfontkeyboard.mediatext

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TranscriptFormatsTest {
    private val lines = listOf(
        TLine(1.5, 3.0, "Hello world", "سلام دنیا"),
        TLine(3661.25, 3665.0, "Second", null)
    )

    @Test fun times() {
        assertEquals("00:00:01,500", TranscriptFormats.srtTime(1.5))
        assertEquals("01:01:01.250", TranscriptFormats.vttTime(3661.25))
        assertEquals("1:01:01.250", TranscriptFormats.sbvTime(3661.25))
        assertEquals("01:01.50", TranscriptFormats.lrcTime(61.5))
    }

    @Test fun lineTextModes() {
        assertEquals("Hello world", TranscriptFormats.lineText(lines[0], TextMode.ORIGINAL))
        assertEquals("سلام دنیا", TranscriptFormats.lineText(lines[0], TextMode.TRANSLATED))
        assertEquals("سلام دنیا\nHello world", TranscriptFormats.lineText(lines[0], TextMode.BOTH))
        assertEquals("Second", TranscriptFormats.lineText(lines[1], TextMode.TRANSLATED))
    }

    @Test fun srtAlwaysHasTimes() {
        val s = TranscriptFormats.render(lines, OutFormat.SRT, TextMode.ORIGINAL, false)
        assertTrue(s.startsWith("1\n00:00:01,500 --> 00:00:03,000\nHello world"))
        assertTrue(OutFormat.SRT.timeRequired)
    }

    @Test fun txtTimesOptional() {
        val with = TranscriptFormats.render(lines, OutFormat.TXT, TextMode.ORIGINAL, true)
        val without = TranscriptFormats.render(lines, OutFormat.TXT, TextMode.ORIGINAL, false)
        assertTrue(with.startsWith("[00:00:01] Hello world"))
        assertEquals("Hello world\nSecond\n", without)
        assertTrue(TranscriptFormats.effectiveTimes(OutFormat.VTT, false))
        assertFalse(TranscriptFormats.effectiveTimes(OutFormat.TXT, false))
    }

    @Test fun csvBothColumns() {
        val s = TranscriptFormats.render(lines, OutFormat.CSV, TextMode.BOTH, false)
        assertEquals("#,original,translation", s.lines().first())
        assertTrue(s.contains("\"Hello world\",\"سلام دنیا\""))
    }

    @Test fun fileNames() {
        assertEquals("a_b.fa.srt", TranscriptFormats.fileName("a/b.mp4", OutFormat.SRT, "fa"))
        assertEquals("transcript.txt", TranscriptFormats.fileName("", OutFormat.TXT))
    }

    @Test fun splitForSpeech() {
        val t = "Hello there. How are you? " + "word ".repeat(200)
        val parts = TranscriptFormats.splitForSpeech(t, 100)
        assertTrue(parts.size >= 3)
        assertTrue(parts.all { it.length <= 100 })
        assertTrue(TranscriptFormats.splitForSpeech("   ", 100).isEmpty())
    }

    @Test fun progress() {
        assertEquals(70, ProgressMath.remaining(30))
        assertEquals(-1L, ProgressMath.etaSeconds(1000, 50))
        assertEquals(10L, ProgressMath.etaSeconds(10_000, 50))
        assertEquals("1:05", ProgressMath.duration(65))
    }

    @Test fun mediaKinds() {
        assertEquals(MediaKinds.Kind.AUDIO, MediaKinds.kindOf("a.FLAC", null))
        assertEquals(MediaKinds.Kind.VIDEO, MediaKinds.kindOf("a.mkv", null))
        assertEquals(MediaKinds.Kind.AUDIO, MediaKinds.kindOf("x", "audio/mpeg"))
        assertEquals(MediaKinds.Kind.UNKNOWN, MediaKinds.kindOf("x.bin", null))
    }

    @Test fun transcriptJsonRoundTrip() {
        val d = TranscriptData("f.mp3", "fa")
        d.lines.add(TranscriptData.Base(0.0, 1.0, "a"))
        d.lines.add(TranscriptData.Base(1.0, 2.0, "b"))
        d.translations["en"] = arrayOf("A", null)
        val back = TranscriptData.fromJson(d.toJson())!!
        assertEquals(2, back.lines.size)
        val v = back.view("en")
        assertEquals("A", v[0].translated)
        assertNull(v[1].translated)
        assertNull(TranscriptData.fromJson("nope"))
    }

    @Test fun wavMerge() {
        fun wav(f: File, samples: Int, rate: Int) {
            val data = ByteArray(samples * 2)
            f.writeBytes(WavTools.header(1, rate, 16, data.size.toLong()) + data)
        }
        val a = File.createTempFile("wav_a", ".wav"); val b = File.createTempFile("wav_b", ".wav"); val o = File.createTempFile("wav_o", ".wav")
        wav(a, 1000, 16000); wav(b, 500, 16000)
        val info = WavTools.merge(listOf(a, b), o, 250)
        assertNotNull(info)
        assertEquals((1000 + 500 + 4000) * 2L, info!!.dataLength)
        assertEquals(info.dataLength, WavTools.readInfo(o)!!.dataLength)
        val c = File.createTempFile("wav_c", ".wav"); wav(c, 10, 8000)
        assertNull(WavTools.merge(listOf(a, c), o))
        listOf(a, b, c, o).forEach { it.delete() }
    }
}
