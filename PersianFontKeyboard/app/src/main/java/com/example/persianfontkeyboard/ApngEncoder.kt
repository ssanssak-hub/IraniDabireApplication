package com.example.persianfontkeyboard

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.OutputStream
import java.util.zip.CRC32

/**
 * نویسندهٔ APNG (PNG متحرک با پس‌زمینهٔ شفاف و ۸ بیت آلفا؛ بدون افت کیفیتِ GIF).
 * ورودی: فریم‌های PNG هم‌اندازه (هر کدام یک PNG کامل)؛ فقط تکه‌های IHDR و IDAT آن‌ها خوانده می‌شود،
 * پس به اندروید وابسته نیست و روی JVM هم آزمون‌پذیر است.
 */
object ApngEncoder {

    private val SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

    private class Png(val ihdr: ByteArray, val idat: ByteArray)

    private fun readPng(b: ByteArray): Png {
        require(b.size > 33 && SIGNATURE.indices.all { b[it] == SIGNATURE[it] }) { "not a PNG" }
        var pos = 8
        var ihdr: ByteArray? = null
        val idat = ByteArrayOutputStream()
        while (pos + 12 <= b.size) {
            val len = ((b[pos].toInt() and 255) shl 24) or ((b[pos + 1].toInt() and 255) shl 16) or
                ((b[pos + 2].toInt() and 255) shl 8) or (b[pos + 3].toInt() and 255)
            val type = String(b, pos + 4, 4, Charsets.US_ASCII)
            if (len < 0 || pos + 12 + len > b.size) break
            when (type) {
                "IHDR" -> ihdr = b.copyOfRange(pos + 8, pos + 8 + len)
                "IDAT" -> idat.write(b, pos + 8, len)
                "IEND" -> pos = b.size
            }
            pos += 12 + len
        }
        return Png(ihdr ?: error("no IHDR"), idat.toByteArray())
    }

    private fun chunk(out: DataOutputStream, type: String, data: ByteArray) {
        out.writeInt(data.size)
        val t = type.toByteArray(Charsets.US_ASCII)
        out.write(t)
        out.write(data)
        val crc = CRC32()
        crc.update(t)
        crc.update(data)
        out.writeInt(crc.value.toInt())
    }

    private fun ints(vararg v: Int): ByteArray {
        val bo = ByteArrayOutputStream()
        val d = DataOutputStream(bo)
        for (x in v) d.writeInt(x)
        return bo.toByteArray()
    }

    /**
     * @param pngFrames فریم‌های PNG (حداقل یکی، همه هم‌اندازه)
     * @param fps       فریم بر ثانیه
     * @param loops     تعداد تکرار؛ ۰ = بی‌نهایت
     */
    fun write(pngFrames: List<ByteArray>, fps: Int, out: OutputStream, loops: Int = 0) {
        require(pngFrames.isNotEmpty()) { "no frames" }
        val frames = pngFrames.map { readPng(it) }
        val first = frames[0]
        val w = ((first.ihdr[0].toInt() and 255) shl 24) or ((first.ihdr[1].toInt() and 255) shl 16) or
            ((first.ihdr[2].toInt() and 255) shl 8) or (first.ihdr[3].toInt() and 255)
        val h = ((first.ihdr[4].toInt() and 255) shl 24) or ((first.ihdr[5].toInt() and 255) shl 16) or
            ((first.ihdr[6].toInt() and 255) shl 8) or (first.ihdr[7].toInt() and 255)
        for (f in frames) require(f.ihdr.contentEquals(first.ihdr)) { "frames differ in size/format" }

        val d = DataOutputStream(out)
        d.write(SIGNATURE)
        chunk(d, "IHDR", first.ihdr)
        chunk(d, "acTL", ints(frames.size, loops))
        val delayDen = fps.coerceIn(1, 60)
        var seq = 0
        frames.forEachIndexed { i, f ->
            val fc = ByteArrayOutputStream()
            val fd = DataOutputStream(fc)
            fd.writeInt(seq++)
            fd.writeInt(w); fd.writeInt(h); fd.writeInt(0); fd.writeInt(0)
            fd.writeShort(1); fd.writeShort(delayDen)
            fd.writeByte(0) // dispose: none
            fd.writeByte(0) // blend: source (جایگزینی کامل پیکسل‌ها)
            chunk(d, "fcTL", fc.toByteArray())
            if (i == 0) {
                chunk(d, "IDAT", f.idat)
            } else {
                val data = ByteArrayOutputStream()
                val dd = DataOutputStream(data)
                dd.writeInt(seq++)
                dd.write(f.idat)
                chunk(d, "fdAT", data.toByteArray())
            }
        }
        chunk(d, "IEND", ByteArray(0))
        d.flush()
    }
}
