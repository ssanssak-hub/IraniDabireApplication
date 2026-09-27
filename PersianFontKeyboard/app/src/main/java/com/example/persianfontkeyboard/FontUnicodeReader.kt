package com.example.persianfontkeyboard

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * این کلاس مستقل از هر کتابخانه‌ی خارجی، مستقیماً بایت‌های فایل فونت (TTF/OTF)
 * را می‌خواند و جدول cmap را پارس می‌کند تا لیست دقیق کاراکترهای یونیکدی که
 * آن فونت پشتیبانی می‌کند به دست بیاید.
 *
 * فایده: اگر روزی فایل فونت (fonts/irani_dabir.ttf) با نسخه‌ی جدیدی جایگزین شود
 * (با کاراکترهای بیشتر یا کمتر)، بدون تغییر حتی یک خط کد، کیبورد برنامه
 * خودش کاراکترهای جدید را در اجرای بعدی شناسایی و نمایش می‌دهد.
 */
object FontUnicodeReader {

    fun getSupportedCodePoints(fontBytes: ByteArray): Set<Int> {
        return try {
            parseCmapCodePoints(fontBytes)
        } catch (e: Exception) {
            emptySet()
        }
    }

    private fun parseCmapCodePoints(data: ByteArray): Set<Int> {
        val buf = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN)
        val baseOffsets = mutableListOf<Int>()
        if (data.size < 12) return emptySet()
        if (readTag(buf, 0) == "ttcf") {
            if (data.size < 16) return emptySet()
            val numFonts = buf.getInt(8).coerceIn(0, 64)
            for (i in 0 until numFonts) {
                val pos = 12 + i * 4
                if (pos + 4 <= data.size) baseOffsets.add(buf.getInt(pos))
            }
        } else {
            baseOffsets.add(0)
        }

        val result = mutableSetOf<Int>()
        for (baseOffset in baseOffsets) {
            if (baseOffset < 0 || baseOffset + 12 > data.size) continue
            val numTables = buf.getShort(baseOffset + 4).toInt() and 0xFFFF
            var cmapOffset = -1
            var recordPos = baseOffset + 12
            for (i in 0 until numTables) {
                if (recordPos + 16 > data.size) break
                val tag = readTag(buf, recordPos)
                val offset = buf.getInt(recordPos + 8)
                if (tag == "cmap") cmapOffset = baseOffset + offset
                recordPos += 16
            }
            if (cmapOffset < 0 || cmapOffset + 4 > data.size) continue
            val cmapNumTables = buf.getShort(cmapOffset + 2).toInt() and 0xFFFF
            for (i in 0 until cmapNumTables) {
                val recOffset = cmapOffset + 4 + i * 8
                if (recOffset + 8 > data.size) break
                val subOffset = cmapOffset + buf.getInt(recOffset + 4)
                if (subOffset <= 0 || subOffset + 2 > data.size) continue
                val format = buf.getShort(subOffset).toInt() and 0xFFFF
                try {
                    when (format) {
                        4 -> result.addAll(parseFormat4(buf, subOffset))
                        12 -> result.addAll(parseFormat12(buf, subOffset))
                        6 -> result.addAll(parseFormat6(buf, subOffset))
                        0 -> result.addAll(parseFormat0(buf, subOffset))
                    }
                } catch (_: Exception) {
                    // یک subtable خراب نباید بقیه‌ی فونت‌ها را متوقف کند.
                }
            }
        }
        return result.filterTo(mutableSetOf()) { it in 0..0x10FFFF && it !in 0xD800..0xDFFF }
    }

    private fun readTag(buf: ByteBuffer, pos: Int): String {
        val bytes = ByteArray(4) { buf.get(pos + it) }
        return String(bytes, Charsets.US_ASCII)
    }

    private fun parseFormat4(buf: ByteBuffer, offset: Int): Set<Int> {
        val result = mutableSetOf<Int>()
        val segCountX2 = buf.getShort(offset + 6).toInt() and 0xFFFF
        val segCount = segCountX2 / 2
        val endCodeOffset = offset + 14
        val startCodeOffset = endCodeOffset + segCountX2 + 2
        val idDeltaOffset = startCodeOffset + segCountX2
        val idRangeOffsetOffset = idDeltaOffset + segCountX2

        for (i in 0 until segCount) {
            val endCode = buf.getShort(endCodeOffset + i * 2).toInt() and 0xFFFF
            val startCode = buf.getShort(startCodeOffset + i * 2).toInt() and 0xFFFF
            val idDelta = buf.getShort(idDeltaOffset + i * 2).toInt()
            val idRangeOffset = buf.getShort(idRangeOffsetOffset + i * 2).toInt() and 0xFFFF

            if (startCode == 0xFFFF && endCode == 0xFFFF) continue

            for (c in startCode..endCode) {
                val glyphId: Int = if (idRangeOffset == 0) {
                    (c + idDelta) and 0xFFFF
                } else {
                    val addr = idRangeOffsetOffset + i * 2 + idRangeOffset + 2 * (c - startCode)
                    if (addr + 1 >= buf.capacity()) 0
                    else {
                        val g = buf.getShort(addr).toInt() and 0xFFFF
                        if (g == 0) 0 else (g + idDelta) and 0xFFFF
                    }
                }
                if (glyphId != 0) result.add(c)
            }
        }
        return result
    }

    private fun parseFormat12(buf: ByteBuffer, offset: Int): Set<Int> {
        val result = mutableSetOf<Int>()
        val numGroups = buf.getInt(offset + 12).coerceIn(0, 100000)
        var groupOffset = offset + 16
        for (i in 0 until numGroups) {
            if (groupOffset + 12 > buf.capacity()) break
            val startChar = buf.getInt(groupOffset)
            val endChar = buf.getInt(groupOffset + 4)
            val startGlyph = buf.getInt(groupOffset + 8)
            if (startChar >= 0 && endChar >= startChar && endChar <= 0x10FFFF && (endChar - startChar) < 200000) {
                for (c in startChar..endChar) {
                    val glyphId = startGlyph.toLong() + (c - startChar).toLong()
                    if (glyphId > 0) result.add(c)
                }
            }
            groupOffset += 12
        }
        return result
    }

    private fun parseFormat6(buf: ByteBuffer, offset: Int): Set<Int> {
        val result = mutableSetOf<Int>()
        val first = buf.getShort(offset + 6).toInt() and 0xFFFF
        val count = buf.getShort(offset + 8).toInt() and 0xFFFF
        for (i in 0 until count) {
            val glyphId = buf.getShort(offset + 10 + i * 2).toInt() and 0xFFFF
            if (glyphId != 0) result.add(first + i)
        }
        return result
    }

    private fun parseFormat0(buf: ByteBuffer, offset: Int): Set<Int> {
        val result = mutableSetOf<Int>()
        for (c in 0 until 256) {
            val glyphId = buf.get(offset + 6 + c).toInt() and 0xFF
            if (glyphId != 0) result.add(c)
        }
        return result
    }
}
