package com.example.persianfontkeyboard.translate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File

/** خواندن متادیتای ONNX (بررسی پیش از بارگذاری sherpa؛ بدون وابستگی به اندروید). */
class OnnxMetaTest {

    private fun varint(o: ByteArrayOutputStream, v0: Long) {
        var v = v0
        while (v >= 0x80) { o.write(((v and 0x7F) or 0x80).toInt()); v = v ushr 7 }
        o.write(v.toInt())
    }

    private fun field(o: ByteArrayOutputStream, f: Int, payload: ByteArray) {
        varint(o, (f shl 3 or 2).toLong()); varint(o, payload.size.toLong()); o.write(payload)
    }

    private fun entry(k: String, v: String): ByteArray {
        val o = ByteArrayOutputStream()
        field(o, 1, k.toByteArray()); field(o, 2, v.toByteArray())
        return o.toByteArray()
    }

    private fun model(meta: Map<String, String>): File {
        val o = ByteArrayOutputStream()
        varint(o, 8); varint(o, 8)                       // ir_version = 8
        field(o, 7, ByteArray(5000) { 1 })               // graph
        for ((k, v) in meta) field(o, 14, entry(k, v))   // metadata_props
        return File.createTempFile("onnxm", ".onnx").apply { writeBytes(o.toByteArray()); deleteOnExit() }
    }

    @Test fun readsMetadataAfterBigGraph() {
        val m = OnnxMeta.read(model(mapOf("model_type" to "zipformer2", "vocab_size" to "500", "x" to "فارسی")))!!
        assertEquals("zipformer2", m["model_type"])
        assertEquals("500", m["vocab_size"])
        assertEquals("فارسی", m["x"])
    }

    @Test fun onnxWithoutMetadataIsEmptyMap() {
        assertEquals(emptyMap<String, String>(), OnnxMeta.read(model(emptyMap())))
    }

    @Test fun nonOnnxAndTruncatedGiveNull() {
        val junk = File.createTempFile("junk", ".bin").apply { writeText("hello world ".repeat(50)); deleteOnExit() }
        assertNull(OnnxMeta.read(junk))
        val full = model(mapOf("a" to "b")).readBytes()
        val cut = File.createTempFile("cut", ".onnx").apply { writeBytes(full.copyOf(full.size - 3)); deleteOnExit() }
        assertNull(OnnxMeta.read(cut))
        assertNull(OnnxMeta.read(File("/no/such/file.onnx")))
    }
}
