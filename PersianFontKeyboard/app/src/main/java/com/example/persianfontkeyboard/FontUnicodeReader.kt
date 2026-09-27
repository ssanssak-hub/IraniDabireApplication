package com.example.persianfontkeyboard

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * استخراج تمام Unicode code point هایی که فونت در cmap خود به آنها نگاشت دارد.
 *
 * نکته:
 * - همه Format های رایج cmap بررسی می‌شوند.
 * - Unicode های خارج از BMP پشتیبانی می‌شوند.
 * - Private Use Area حذف نمی‌شود.
 * - Combining marks حذف نمی‌شوند.
 * - Format 14 نیز برای Variation Selector ها بررسی می‌شود.
 * - در نهایت فقط scalar value های معتبر Unicode برگردانده می‌شوند.
 */
object FontUnicodeReader {

    fun getSupportedCodePoints(fontBytes: ByteArray): Set<Int> {
        return try {
            parseCmapCodePoints(fontBytes)
        } catch (_: Exception) {
            emptySet()
        }
    }

    private fun parseCmapCodePoints(data: ByteArray): Set<Int> {
        if (data.size < 12) return emptySet()

        val buf = ByteBuffer
            .wrap(data)
            .order(ByteOrder.BIG_ENDIAN)

        val fontOffsets = if (readTag(buf, 0) == "ttcf") {
            if (data.size < 16) return emptySet()

            val count = readU32(buf, 8)
                .toInt()
                .coerceIn(0, 128)

            buildList {
                for (i in 0 until count) {
                    val pos = 12 + i * 4
                    if (pos + 4 <= data.size) {
                        add(readU32(buf, pos).toInt())
                    }
                }
            }
        } else {
            listOf(0)
        }

        val result = sortedSetOf<Int>()

        for (fontOffset in fontOffsets) {
            parseFontCmap(
                buf = buf,
                size = data.size,
                base = fontOffset,
                result = result
            )
        }

        return result
            .filterTo(sortedSetOf()) { isValidUnicodeScalar(it) }
    }

    private fun parseFontCmap(
        buf: ByteBuffer,
        size: Int,
        base: Int,
        result: MutableSet<Int>
    ) {
        if (base < 0 || base + 12 > size) return

        val numTables = readU16(buf, base + 4)

        var record = base + 12
        var cmapOffset = -1

        for (i in 0 until numTables) {
            if (record + 16 > size) break

            val tag = readTag(buf, record)

            if (tag == "cmap") {
                val relativeOffset = readU32(buf, record + 8).toInt()
                val absoluteOffset = base + relativeOffset

                if (
                    absoluteOffset >= 0 &&
                    absoluteOffset + 4 <= size
                ) {
                    cmapOffset = absoluteOffset
                }
            }

            record += 16
        }

        if (cmapOffset < 0 || cmapOffset + 4 > size) return

        val subtableCount = readU16(buf, cmapOffset + 2)

        for (i in 0 until subtableCount) {
            val recordPos = cmapOffset + 4 + i * 8

            if (recordPos + 8 > size) break

            val subtableOffset =
                cmapOffset + readU32(buf, recordPos + 4).toInt()

            if (
                subtableOffset < 0 ||
                subtableOffset + 2 > size
            ) continue

            when (readU16(buf, subtableOffset)) {
                0 -> parseFormat0(buf, size, subtableOffset, result)
                2 -> parseFormat2(buf, size, subtableOffset, result)
                4 -> parseFormat4(buf, size, subtableOffset, result)
                6 -> parseFormat6(buf, size, subtableOffset, result)
                8 -> parseFormat8(buf, size, subtableOffset, result)
                10 -> parseFormat10(buf, size, subtableOffset, result)
                12 -> parseFormat12(buf, size, subtableOffset, result)
                13 -> parseFormat13(buf, size, subtableOffset, result)
                14 -> parseFormat14(buf, size, subtableOffset, result)
            }
        }
    }

    private fun isValidUnicodeScalar(cp: Int): Boolean {
        return cp in 0x0000..0x10FFFF &&
                cp !in 0xD800..0xDFFF
    }

    private fun readTag(
        buf: ByteBuffer,
        pos: Int
    ): String {
        if (pos < 0 || pos + 4 > buf.capacity()) {
            return ""
        }

        val bytes = ByteArray(4) {
            buf.get(pos + it)
        }

        return String(bytes, Charsets.US_ASCII)
    }

    private fun readU16(
        buf: ByteBuffer,
        pos: Int
    ): Int {
        return buf.getShort(pos).toInt() and 0xFFFF
    }

    private fun readU32(
        buf: ByteBuffer,
        pos: Int
    ): Long {
        return buf.getInt(pos).toLong() and 0xFFFFFFFFL
    }

    private fun parseFormat0(
        buf: ByteBuffer,
        size: Int,
        offset: Int,
        result: MutableSet<Int>
    ) {
        if (offset + 262 > size) return

        for (cp in 0..255) {
            val glyphId =
                buf.get(offset + 6 + cp).toInt() and 0xFF

            if (glyphId != 0) {
                result.add(cp)
            }
        }
    }

    private fun parseFormat2(
        buf: ByteBuffer,
        size: Int,
        offset: Int,
        result: MutableSet<Int>
    ) {
        if (offset + 518 > size) return

        val subHeaderKeys = IntArray(256)

        for (i in 0 until 256) {
            subHeaderKeys[i] =
                readU16(buf, offset + 6 + i * 2) / 8
        }

        val subHeaderCount =
            (subHeaderKeys.maxOrNull() ?: -1) + 1

        val subHeadersOffset = offset + 518

        if (
            subHeadersOffset +
            subHeaderCount * 8 >
            size
        ) return

        for (highByte in 0..255) {

            val index = subHeaderKeys[highByte]

            val sh =
                subHeadersOffset + index * 8

            if (sh + 8 > size) continue

            val firstCode = readU16(buf, sh)
            val entryCount = readU16(buf, sh + 2)
            val idDelta = buf.getShort(sh + 4).toInt()
            val idRangeOffset = readU16(buf, sh + 6)

            for (j in 0 until entryCount) {

                val lowByte = firstCode + j

                if (lowByte > 0xFF) break

                val cp =
                    if (index == 0) {
                        lowByte
                    } else {
                        (highByte shl 8) or lowByte
                    }

                if (!isValidUnicodeScalar(cp)) continue

                val glyphAddress =
                    sh +
                            6 +
                            idRangeOffset +
                            j * 2

                if (glyphAddress + 2 > size) break

                val glyphId =
                    readU16(buf, glyphAddress)

                val mappedGlyph =
                    if (glyphId == 0) {
                        0
                    } else {
                        (glyphId + idDelta) and 0xFFFF
                    }

                if (mappedGlyph != 0) {
                    result.add(cp)
                }
            }
        }
    }

    private fun parseFormat4(
        buf: ByteBuffer,
        size: Int,
        offset: Int,
        result: MutableSet<Int>
    ) {
        if (offset + 16 > size) return

        val segCount =
            readU16(buf, offset + 6) / 2

        val endCodeOffset =
            offset + 14

        val startCodeOffset =
            endCodeOffset +
                    segCount * 2 +
                    2

        val idDeltaOffset =
            startCodeOffset +
                    segCount * 2

        val idRangeOffsetOffset =
            idDeltaOffset +
                    segCount * 2

        if (
            idRangeOffsetOffset +
            segCount * 2 >
            size
        ) return

        for (i in 0 until segCount) {

            val end =
                readU16(
                    buf,
                    endCodeOffset + i * 2
                )

            val start =
                readU16(
                    buf,
                    startCodeOffset + i * 2
                )

            if (start > end) continue

            if (
                start == 0xFFFF &&
                end == 0xFFFF
            ) continue

            val delta =
                buf.getShort(
                    idDeltaOffset + i * 2
                ).toInt()

            val rangeOffset =
                readU16(
                    buf,
                    idRangeOffsetOffset + i * 2
                )

            for (cp in start..end) {

                if (!isValidUnicodeScalar(cp)) continue

                val glyphId =
                    if (rangeOffset == 0) {

                        (cp + delta) and 0xFFFF

                    } else {

                        val address =
                            idRangeOffsetOffset +
                                    i * 2 +
                                    rangeOffset +
                                    2 * (cp - start)

                        if (address + 2 > size) {
                            break
                        }

                        val rawGlyph =
                            readU16(buf, address)

                        if (rawGlyph == 0) {
                            0
                        } else {
                            (rawGlyph + delta) and 0xFFFF
                        }
                    }

                if (glyphId != 0) {
                    result.add(cp)
                }
            }
        }
    }

    private fun parseFormat6(
        buf: ByteBuffer,
        size: Int,
        offset: Int,
        result: MutableSet<Int>
    ) {
        if (offset + 10 > size) return

        val firstCode =
            readU16(buf, offset + 6)

        val entryCount =
            readU16(buf, offset + 8)

        if (
            offset + 10 +
            entryCount * 2 >
            size
        ) return

        for (i in 0 until entryCount) {

            val glyphId =
                readU16(
                    buf,
                    offset + 10 + i * 2
                )

            if (glyphId == 0) continue

            val cp = firstCode + i

            if (isValidUnicodeScalar(cp)) {
                result.add(cp)
            }
        }
    }

    private fun parseFormat8(
        buf: ByteBuffer,
        size: Int,
        offset: Int,
        result: MutableSet<Int>
    ) {
        if (offset + 8208 > size) return

        val groupCount =
            readU32(
                buf,
                offset + 8204
            )
                .toInt()
                .coerceAtMost(1_000_000)

        var group =
            offset + 8208

        repeat(groupCount) {

            if (group + 12 > size) return

            val start =
                readU32(buf, group).toInt()

            val end =
                readU32(buf, group + 4).toInt()

            if (
                isValidUnicodeScalar(start) &&
                isValidUnicodeScalar(end) &&
                end >= start
            ) {
                for (cp in start..end) {
                    result.add(cp)
                }
            }

            group += 12
        }
    }

    private fun parseFormat10(
        buf: ByteBuffer,
        size: Int,
        offset: Int,
        result: MutableSet<Int>
    ) {
        if (offset + 20 > size) return

        val start =
            readU32(buf, offset + 12).toInt()

        val count =
            readU32(buf, offset + 16)
                .toInt()
                .coerceAtMost(1_000_000)

        if (
            start < 0 ||
            start > 0x10FFFF ||
            offset + 20L + count * 2L > size
        ) return

        for (i in 0 until count) {

            val cp = start + i

            if (!isValidUnicodeScalar(cp)) continue

            val glyphId =
                readU16(
                    buf,
                    offset + 20 + i * 2
                )

            if (glyphId != 0) {
                result.add(cp)
            }
        }
    }

    private fun parseFormat12(
        buf: ByteBuffer,
        size: Int,
        offset: Int,
        result: MutableSet<Int>
    ) {
        if (offset + 16 > size) return

        val groupCount =
            readU32(
                buf,
                offset + 12
            )
                .toInt()
                .coerceAtMost(1_000_000)

        var group =
            offset + 16

        repeat(groupCount) {

            if (group + 12 > size) return

            val start =
                readU32(buf, group).toInt()

            val end =
                readU32(buf, group + 4).toInt()

            if (
                start <= end &&
                start <= 0x10FFFF &&
                end <= 0x10FFFF
            ) {
                val safeStart = start.coerceAtLeast(0)

                for (cp in safeStart..end) {
                    if (isValidUnicodeScalar(cp)) {
                        result.add(cp)
                    }
                }
            }

            group += 12
        }
    }

    private fun parseFormat13(
        buf: ByteBuffer,
        size: Int,
        offset: Int,
        result: MutableSet<Int>
    ) {
        if (offset + 16 > size) return

        val groupCount =
            readU32(
                buf,
                offset + 12
            )
                .toInt()
                .coerceAtMost(1_000_000)

        var group =
            offset + 16

        repeat(groupCount) {

            if (group + 12 > size) return

            val start =
                readU32(buf, group).toInt()

            val end =
                readU32(buf, group + 4).toInt()

            val glyphId =
                readU32(buf, group + 8)

            if (
                glyphId != 0L &&
                start <= end &&
                start <= 0x10FFFF &&
                end <= 0x10FFFF
            ) {
                val safeStart = start.coerceAtLeast(0)

                for (cp in safeStart..end) {
                    if (isValidUnicodeScalar(cp)) {
                        result.add(cp)
                    }
                }
            }

            group += 12
        }
    }

    /**
     * cmap Format 14:
     * Unicode Variation Sequences.
     *
     * Variation Selector ها خودشان Unicode code point هستند و اگر فونت
     * در cmap از آنها استفاده کند، برای دسترسی کامل به Unicode آنها را
     * نیز وارد فهرست می‌کنیم.
     *
     * توجه: اینجا sequence را به عنوان یک کلید جداگانه نمایش نمی‌دهیم؛
     * چون کلید کیبورد باید یک code point درج کند.
     */
    private fun parseFormat14(
        buf: ByteBuffer,
        size: Int,
        offset: Int,
        result: MutableSet<Int>
    ) {
        if (offset + 10 > size) return

        val recordCount =
            readU32(
                buf,
                offset + 6
            )
                .toInt()
                .coerceAtMost(1_000_000)

        var record =
            offset + 10

        repeat(recordCount) {

            if (record + 11 > size) return

            val variationSelector =
                readU24(
                    buf,
                    record
                )

            if (isValidUnicodeScalar(variationSelector)) {
                result.add(variationSelector)
            }

            record += 11
        }
    }

    private fun readU24(
        buf: ByteBuffer,
        pos: Int
    ): Int {
        return ((buf.get(pos).toInt() and 0xFF) shl 16) or
                ((buf.get(pos + 1).toInt() and 0xFF) shl 8) or
                (buf.get(pos + 2).toInt() and 0xFF)
    }
}
