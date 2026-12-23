package com.example.persianfontkeyboard.assistant

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ModelInfoTest {
    private fun zip(vararg files: Pair<String, String>) = ByteArrayOutputStream().also { bytes ->
        ZipOutputStream(bytes).use { z -> files.forEach { z.putNextEntry(ZipEntry(it.first)); z.write(it.second.toByteArray()) } }
    }.toByteArray()

    @Test fun extractsModelFromZip() {
        val out = File.createTempFile("model", ".bin")
        val data = zip("readme.txt" to "hello world", "../mmproj-x.gguf" to "GGUFimage", "a/qwen.gguf" to "GGUFdata-1234")
        assertEquals("qwen.gguf", ModelInfo.extract(data.inputStream(), "m.zip", out))
        assertEquals("GGUFdata-1234", out.readText())
        assertEquals(ModelInfo.GGUF, ModelInfo.format(out))
        assertNull(ModelInfo.extract(zip("a.txt" to "no model here").inputStream(), "m.zip", out))
        out.delete()
    }

    @Test fun zipAttachmentIsReadAsText() {
        val text = AttachReader.zipText(zip("notes.txt" to "salam", "p.bin" to "xx").inputStream())
        assertTrue("salam" in text && "p.bin" in text)
    }
}
