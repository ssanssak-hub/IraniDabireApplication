package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ComposerEngineTest {
    private fun engine() = ComposerEngine().apply { replace(null, Note(0, Inst.SETAR, 63.5f)) }

    @Test fun undoRestoresNotes() {
        val e = engine(); e.duplicate()
        assertEquals(2, e.notes().size)
        e.undo()
        assertEquals(1, e.notes().size)
    }

    @Test fun projectKeepsQuarterTone() {
        val file = File.createTempFile("proj", ".csv")
        engine().save(file)
        val loaded = ComposerEngine().apply { load(file) }
        assertEquals(63.5f, loaded.notes()[0].pitch, 0.001f)
    }

    @Test fun canUndoOnlyWithHistory() {
        assertTrue(!ComposerEngine().canUndo())
        assertTrue(engine().canUndo())
    }

    @Test fun damagedTimelineLineIsSkipped() {
        val file = File.createTempFile("arr", ".tsv")
        file.writeText("C\tbroken\nP\t0\t100\t0.5")
        val song = Arrangement().apply { load(file) }
        assertEquals(0, song.clips.size)
        assertEquals(1, song.points.size)
    }

    @Test fun exportsWavAndMidi() {
        val wav = File.createTempFile("song", ".wav"); val mid = File.createTempFile("song", ".mid")
        val e = engine(); e.fade = true; e.exportWav(wav); e.exportMidi(mid)
        assertEquals("RIFF", String(wav.readBytes(), 0, 4))
        assertTrue(mid.length() > 30)
    }
}
