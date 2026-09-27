package com.example.persianfontkeyboard

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Extracts every Unicode code point that is mapped to a non-zero glyph in a
 * TrueType/OpenType cmap table. Supports TTF/OTF and TTC collections.
 *
 * The important rule here is: do not guess which Unicode blocks a font uses.
 * The cmap table is the source of truth.
 *
 * 🎯 Fix مهم:
 * در format 12، مقدار startGlyphID هر گروه هم بررسی می‌شود. اگر صفر باشد،
 * یعنی تمام codepointهای آن گروه به گلیف .notdef نگاشت دارند و فونت واقعاً
 * آنها را پشتیبانی نمی‌کند — حتی اگر در cmap حاضر باشند. این دقیقاً همان
 * باگی بود که باعث نمایش «a۹۳+» روی دکمه‌ها می‌شد.
 */
object FontUnicodeReader {

    fun getSupportedCodePoints(fontBytes: ByteArray): Set<Int> = try {
        parseCmapCodePoints(fontBytes)
    } catch (_: Exception) {
        emptySet()
    }

    private fun parseCmapCodePoints(data: ByteArray): Set<Int> {
        val buf = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN)
        if (data.size < 12) return emptySet()

        val fontOffsets = if (readTag(buf, 0) == "ttcf") {
            if (data.size < 16) return emptySet()
            val count = readU32(buf, 8).toInt().coerceIn(0, 64)
            buildList(count) {
                for (i in 0 until count) {
                    val p = 12 + i * 4
                    if (p + 4 <= data.size) add(readU32(buf, p).toInt())
                }
            }
        } else {
            listOf(0)
        }

        val result = sortedSetOf<Int>()
        for (fontOffset in fontOffsets) {
            parseFontCmap(buf, data.size, fontOffset, result)
        }

        return result.filterTo(sortedSetOf()) {
            it in 0..0x10FFFF && it !in 0xD800..0xDFFF
        }
    }

    private fun parseFontCmap(buf: ByteBuffer, size: Int, base: Int, result: MutableSet<Int>) {
        if (base < 0 || base + 12 > size) return
        val numTables = readU16(buf, base + 4)
        var record = base + 12
        var cmapOffset = -1

        for (i in 0 until numTables) {
            if (record + 16 > size) return
            if (readTag(buf, record) == "cmap") {
                val relative = readU32(buf, record + 8).toInt()
                val candidate = base + relative
                if (candidate >= 0 && candidate + 4 <= size) cmapOffset = candidate
            }
            record += 16
        }

        if (cmapOffset < 0) return
        val subtableCount = readU16(buf, cmapOffset + 2)
        for (i in 0 until subtableCount) {
            val rec = cmapOffset + 4 + i * 8
            if (rec + 8 > size) break
            val subOffset = cmapOffset + readU32(buf, rec + 4).toInt()
            if (subOffset < 0 || subOffset + 2 > size) continue

            when (readU16(buf, subOffset)) {
                0 -> parseFormat0(buf, size, subOffset, result)
                2 -> parseFormat2(buf, size, subOffset, result)
                4 -> parseFormat4(buf, size, subOffset, result)
                6 -> parseFormat6(buf, size, subOffset, result)
                8 -> parseFormat8(buf, size, subOffset, result)
                10 -> parseFormat10(buf, size, subOffset, result)
                12 -> parseFormat12(buf, size, subOffset, result)
                13 -> parseFormat13(buf, size, subOffset, result)
                // Format 14 contains Unicode Variation Sequences rather than
                // ordinary codepoint->glyph mappings, so it is not a standalone
                // character list and is intentionally not turned into keys.
            }
        }
    }

    private fun readTag(buf: ByteBuffer, pos: Int): String {
        if (pos < 0 || pos + 4 > buf.capacity()) return ""
        val bytes = ByteArray(4) { buf.get(pos + it) }
        return String(bytes, Charsets.US_ASCII)
    }

    private fun readU16(buf: ByteBuffer, pos: Int): Int =
        buf.getShort(pos).toInt() and 0xFFFF

    private fun readU32(buf: ByteBuffer, pos: Int): Long =
        buf.getInt(pos).toLong() and 0xFFFFFFFFL

    private fun parseFormat0(buf: ByteBuffer, size: Int, offset: Int, result: MutableSet<Int>) {
        if (offset + 262 > size) return
        for (cp in 0..255) {
            if ((buf.get(offset + 6 + cp).toInt() and 0xFF) != 0) result.add(cp)
        }
    }

    /** Format 2: high-byte mapping for older East Asian fonts. */
    private fun parseFormat2(buf: ByteBuffer, size: Int, offset: Int, result: MutableSet<Int>) {
        if (offset + 518 > size) return
        val subHeaderKeys = IntArray(256)
        for (i in 0 until 256) subHeaderKeys[i] = readU16(buf, offset + 6 + i * 2) / 8
        val subHeaderCount = (subHeaderKeys.maxOrNull() ?: -1) + 1
        val subHeadersOffset = offset + 518
        if (subHeadersOffset + subHeaderCount * 8 > size) return

        for (high in 0..255) {
            val index = subHeaderKeys[high]
            val sh = subHeadersOffset + index * 8
            if (sh + 8 > size) continue
            val firstCode = readU16(buf, sh)
            val entryCount = readU16(buf, sh + 2)
            val idDelta = buf.getShort(sh + 4).toInt()
            val idRangeOffset = readU16(buf, sh + 6)

            for (j in 0 until entryCount) {
                val low = firstCode + j
                if (low > 0xFF) break
                val cp = if (index == 0) low else (high shl 8) or low
                if (cp > 0x10FFFF || cp in 0xD800..0xDFFF) continue

                val glyphAddr = sh + 6 + idRangeOffset + j * 2
                if (glyphAddr + 2 > size) break
                val glyph = readU16(buf, glyphAddr)
                val mapped = if (glyph == 0) 0 else (glyph + idDelta) and 0xFFFF
                if (mapped != 0) result.add(cp)
            }
        }
    }

    private fun parseFormat4(buf: ByteBuffer, size: Int, offset: Int, result: MutableSet<Int>) {
        if (offset + 16 > size) return
        val segCount = readU16(buf, offset + 6) / 2
        val endCodeOffset = offset + 14
        val startCodeOffset = endCodeOffset + segCount * 2 + 2
        val idDeltaOffset = startCodeOffset + segCount * 2
        val idRangeOffsetOffset = idDeltaOffset + segCount * 2
        if (idRangeOffsetOffset + segCount * 2 > size) return

        for (i in 0 until segCount) {
            val end = readU16(buf, endCodeOffset + i * 2)
            val start = readU16(buf, startCodeOffset + i * 2)
            if (start > end || (start == 0xFFFF && end == 0xFFFF)) continue
            val delta = buf.getShort(idDeltaOffset + i * 2).toInt()
            val rangeOffset = readU16(buf, idRangeOffsetOffset + i * 2)

            for (cp in start..end) {
                val glyph = if (rangeOffset == 0) {
                    (cp + delta) and 0xFFFF
                } else {
                    val addr = idRangeOffsetOffset + i * 2 + rangeOffset + 2 * (cp - start)
                    if (addr + 2 > size) break
                    val raw = readU16(buf, addr)
                    if (raw == 0) 0 else (raw + delta) and 0xFFFF
                }
                if (glyph != 0) result.add(cp)
            }
        }
    }

    private fun parseFormat6(buf: ByteBuffer, size: Int, offset: Int, result: MutableSet<Int>) {
        if (offset + 10 > size) return
        val first = readU16(buf, offset + 6)
        val count = readU16(buf, offset + 8)
        if (offset + 10 + count * 2 > size) return
        for (i in 0 until count) {
            if (readU16(buf, offset + 10 + i * 2) != 0) result.add(first + i)
        }
    }

    /**
     * Format 8: mixed 16/32-bit coverage, represented by groups.
     *
     * ✅ هر گروه شامل startGlyphID است. اگر صفر باشد، یعنی گروه به
     * گلیف .notdef نگاشت دارد و نباید وارد لیست شود.
     */
    private fun parseFormat8(buf: ByteBuffer, size: Int, offset: Int, result: MutableSet<Int>) {
        if (offset + 8208 > size) return
        val numGroups = readU32(buf, offset + 8204).toInt().coerceAtMost(1_000_000)
        var group = offset + 8208
        for (i in 0 until numGroups) {
            if (group + 12 > size) break
            val start = readU32(buf, group).toInt()
            val end = readU32(buf, group + 4).toInt()
            val startGlyph = readU32(buf, group + 8).toInt()

            // ✅ چک کن گلیف واقعی وجود داشته باشد
            if (startGlyph != 0 && start >= 0 && end >= start && end <= 0x10FFFF) {
                for (cp in start..end) {
                    if (cp !in 0xD800..0xDFFF) result.add(cp)
                }
            }
            group += 12
        }
    }

    /** Format 10: trimmed 32-bit codepoint array. */
    private fun parseFormat10(buf: ByteBuffer, size: Int, offset: Int, result: MutableSet<Int>) {
        if (offset + 20 > size) return
        val start = readU32(buf, offset + 12).toInt()
        val count = readU32(buf, offset + 16).toInt().coerceAtMost(1_000_000)
        if (start < 0 || start > 0x10FFFF || offset + 20L + count * 2L > size) return
        for (i in 0 until count) {
            val cp = start + i
            if (cp > 0x10FFFF) break
            if (readU16(buf, offset + 20 + i * 2) != 0 && cp !in 0xD800..0xDFFF) {
                result.add(cp)
            }
        }
    }

    /**
     * ✅ Format 12 اصلاح‌شده:
     *
     * علاوه بر startCharCode و endCharCode، حالا startGlyphID هم خوانده
     * می‌شود. اگر صفر باشد، یعنی تمام codepointهای این گروه به گلیف
     * .notdef نگاشت دارند و فونت واقعاً آنها را پشتیبانی نمی‌کند — حتی
     * اگر در cmap حاضر باشند.
     *
     * این دقیقاً همان باگی بود که باعث نمایش «a۹۳+» روی دکمه‌ها می‌شد.
     */
    private fun parseFormat12(buf: ByteBuffer, size: Int, offset: Int, result: MutableSet<Int>) {
        if (offset + 16 > size) return
        val groups = readU32(buf, offset + 12).toInt().coerceAtMost(1_000_000)
        var p = offset + 16
        repeat(groups) {
            if (p + 12 > size) return
            val start = readU32(buf, p).toInt()
            val end = readU32(buf, p + 4).toInt()
            val startGlyph = readU32(buf, p + 8).toInt()   // ✅ حالا خوانده می‌شود

            if (startGlyph != 0 &&
                start >= 0 &&
                end >= start &&
                end <= 0x10FFFF &&
                end - start <= 2_000_000
            ) {
                for (cp in start..end) {
                    if (cp !in 0xD800..0xDFFF) result.add(cp)
                }
            }
            p += 12
        }
    }

    /**
     * Format 13: many codepoints may map to one glyph.
     *
     * ✅ گروه‌های خیلی بزرگ (بیشتر از ۲۰۰ کاراکتر) که همه به یک گلیف
     * map می‌شوند، مشکوک به placeholder هستند و رد می‌شوند.
     */
    private fun parseFormat13(buf: ByteBuffer, size: Int, offset: Int, result: MutableSet<Int>) {
        if (offset + 16 > size) return
        val groups = readU32(buf, offset + 12).toInt().coerceAtMost(1_000_000)
        var p = offset + 16
        repeat(groups) {
            if (p + 12 > size) return
            val start = readU32(buf, p).toInt()
            val end = readU32(buf, p + 4).toInt()
            val glyph = readU32(buf, p + 8)

            val rangeSize = if (end >= start) end - start + 1 else 0
            val isSuspicious = rangeSize > 200

            if (glyph != 0L &&
                !isSuspicious &&
                start >= 0 &&
                end >= start &&
                end <= 0x10FFFF &&
                rangeSize <= 2_000_000
            ) {
                for (cp in start..end) {
                    if (cp !in 0xD800..0xDFFF) result.add(cp)
                }
            }
            p += 12
        }
    }
}
