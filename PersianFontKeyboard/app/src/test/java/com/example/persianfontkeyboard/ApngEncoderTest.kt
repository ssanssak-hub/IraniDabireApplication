package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import javax.imageio.ImageIO

class ApngEncoderTest {

    private fun png(color: Int): ByteArray {
        val img = BufferedImage(4, 4, BufferedImage.TYPE_INT_ARGB)
        for (x in 0 until 4) for (y in 0 until 4) img.setRGB(x, y, color)
        val bo = ByteArrayOutputStream()
        ImageIO.write(img, "png", bo)
        return bo.toByteArray()
    }

    private class Chunk(val type: String, val data: ByteArray, val crcOk: Boolean)

    private fun chunks(b: ByteArray): List<Chunk> {
        val out = ArrayList<Chunk>()
        var pos = 8
        while (pos + 12 <= b.size) {
            val len = ((b[pos].toInt() and 255) shl 24) or ((b[pos + 1].toInt() and 255) shl 16) or
                ((b[pos + 2].toInt() and 255) shl 8) or (b[pos + 3].toInt() and 255)
            val type = String(b, pos + 4, 4, Charsets.US_ASCII)
            val data = b.copyOfRange(pos + 8, pos + 8 + len)
            val crc = CRC32().apply { update(b, pos + 4, 4 + len) }.value.toInt()
            val stored = ((b[pos + 8 + len].toInt() and 255) shl 24) or ((b[pos + 9 + len].toInt() and 255) shl 16) or
                ((b[pos + 10 + len].toInt() and 255) shl 8) or (b[pos + 11 + len].toInt() and 255)
            out.add(Chunk(type, data, crc == stored))
            pos += 12 + len
        }
        return out
    }

    @Test
    fun writesValidApngStructure() {
        val frames = listOf(png(0x80FF0000.toInt()), png(0x8000FF00.toInt()), png(0x800000FF.toInt()))
        val bo = ByteArrayOutputStream()
        ApngEncoder.write(frames, 12, bo)
        val b = bo.toByteArray()
        assertEquals(0x89, b[0].toInt() and 255)
        assertEquals("PNG", String(b, 1, 3, Charsets.US_ASCII))
        val cs = chunks(b)
        assertTrue(cs.all { it.crcOk })
        assertEquals("IHDR", cs.first().type)
        assertEquals("IEND", cs.last().type)
        assertEquals(1, cs.count { it.type == "acTL" })
        assertEquals(3, cs.count { it.type == "fcTL" })
        assertEquals(2, cs.count { it.type == "fdAT" })
        assertTrue(cs.count { it.type == "IDAT" } >= 1)
        val ac = cs.first { it.type == "acTL" }.data
        assertEquals(3, ((ac[0].toInt() and 255) shl 24) or ((ac[1].toInt() and 255) shl 16) or ((ac[2].toInt() and 255) shl 8) or (ac[3].toInt() and 255))
        // شمارهٔ ترتیب fcTL / fdAT پشت‌سرهم از صفر
        val seqs = cs.filter { it.type == "fcTL" || it.type == "fdAT" }.map {
            ((it.data[0].toInt() and 255) shl 24) or ((it.data[1].toInt() and 255) shl 16) or ((it.data[2].toInt() and 255) shl 8) or (it.data[3].toInt() and 255)
        }
        assertEquals(listOf(0, 1, 2, 3, 4), seqs)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsEmpty() {
        ApngEncoder.write(emptyList(), 12, ByteArrayOutputStream())
    }
}
