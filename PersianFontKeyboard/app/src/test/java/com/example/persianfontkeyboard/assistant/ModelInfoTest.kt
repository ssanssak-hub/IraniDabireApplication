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

    @Test fun extractsGzippedModel() {
        val out = File.createTempFile("model", ".bin")
        val bytes = ByteArrayOutputStream()
        java.util.zip.GZIPOutputStream(bytes).use { it.write("GGUFdata".toByteArray()) }
        assertEquals("q.gguf", ModelInfo.extract(bytes.toByteArray().inputStream(), "q.gguf.gz", out))
        assertEquals("GGUFdata", out.readText())
        out.delete()
    }

    @Test fun collectsOnnxFolderFromZip() {
        val out = File.createTempFile("model", ".bin")
        val stage = java.nio.file.Files.createTempDirectory("onnx").toFile()
        val data = zip("m/genai_config.json" to "{}", "m/model.onnx" to "weights", "../x" to "y")
        assertNull(ModelInfo.extract(data.inputStream(), "m.zip", out, stage = stage))
        assertEquals(ModelInfo.ONNX, ModelInfo.format(stage))
        assertEquals("weights", File(stage, "model.onnx").readText())
        assertTrue(File(stage, "x").exists())
        stage.deleteRecursively()
        out.delete()
    }

    @Test fun zipAttachmentIsReadAsText() {
        val text = AttachReader.zipText(zip("notes.txt" to "salam", "p.bin" to "xx").inputStream())
        assertTrue("salam" in text && "p.bin" in text)
    }

    @Test fun unsupportedFormatsExplainWhy() {
        fun why(vararg names: String) = ModelInfo.unsupported(names.toList()).orEmpty()
        assertTrue("AWQ" in why("qwen-awq.safetensors"))
        assertTrue("SafeTensors" in why("model.safetensors", "config.json"))
        assertTrue("NVIDIA" in why("rank0.engine"))
        assertTrue("ExecuTorch" in why("llama.pte"))
        assertTrue("litertlm" in why("gemma.tflite"))
        assertTrue("genai_config.json" in why("model.onnx"))
        assertTrue(why("notes.txt").isEmpty())
    }
}
