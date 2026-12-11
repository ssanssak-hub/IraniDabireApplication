package com.example.persianfontkeyboard.mediatext

import java.io.File
import java.io.RandomAccessFile

/**
 * ابزار خالص برای فایل‌های WAV (PCM): خواندن مشخصات و چسباندن چند فایل پشت‌سرهم با سکوت کوتاه میانشان.
 * خروجی موتورهای گفتار (گوشی، Edge، Piper، XTTS) همه WAV است؛ برای متن بلند هر تکه جدا ساخته و اینجا یکی می‌شود.
 */
object WavTools {

    class Info(val channels: Int, val rate: Int, val bits: Int, val dataOffset: Long, val dataLength: Long) {
        val bytesPerSecond: Long get() = rate.toLong() * channels * (bits / 8)
        val seconds: Double get() = if (bytesPerSecond <= 0) 0.0 else dataLength.toDouble() / bytesPerSecond
        fun sameFormat(o: Info) = channels == o.channels && rate == o.rate && bits == o.bits
    }

    private fun le32(b: ByteArray, o: Int): Long =
        (b[o].toLong() and 0xFF) or ((b[o + 1].toLong() and 0xFF) shl 8) or ((b[o + 2].toLong() and 0xFF) shl 16) or ((b[o + 3].toLong() and 0xFF) shl 24)

    private fun le16(b: ByteArray, o: Int): Int = (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)

    /** مشخصات WAV، یا null اگر PCM معتبر نیست. اندازهٔ صفر/نامعتبر داده (سرآیند جریانی) تا پایان فایل در نظر گرفته می‌شود. */
    fun readInfo(f: File): Info? {
        if (!f.isFile || f.length() < 44) return null
        return try {
            RandomAccessFile(f, "r").use { raf ->
                val head = ByteArray(12)
                raf.readFully(head)
                if (String(head, 0, 4, Charsets.US_ASCII) != "RIFF" || String(head, 8, 4, Charsets.US_ASCII) != "WAVE") return null
                var channels = 0
                var rate = 0
                var bits = 0
                var fmtOk = false
                var pos = 12L
                val len = raf.length()
                while (pos + 8 <= len) {
                    raf.seek(pos)
                    val ch = ByteArray(8)
                    raf.readFully(ch)
                    val id = String(ch, 0, 4, Charsets.US_ASCII)
                    val size = le32(ch, 4)
                    if (id == "fmt ") {
                        val fmt = ByteArray(minOf(size, 16L).toInt().coerceAtLeast(16))
                        raf.readFully(fmt)
                        val tag = le16(fmt, 0)
                        channels = le16(fmt, 2)
                        rate = le32(fmt, 4).toInt()
                        bits = le16(fmt, 14)
                        fmtOk = (tag == 1 || tag == 0xFFFE) && channels > 0 && rate > 0 && bits in listOf(8, 16, 24, 32)
                    } else if (id == "data") {
                        if (!fmtOk) return null
                        val offset = pos + 8
                        var dl = size
                        if (dl <= 0L || offset + dl > len) dl = len - offset
                        return Info(channels, rate, bits, offset, dl)
                    }
                    pos += 8 + size + (size and 1L)
                }
                null
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun header(channels: Int, rate: Int, bits: Int, dataLen: Long): ByteArray {
        val byteRate = rate.toLong() * channels * (bits / 8)
        val b = java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray(Charsets.US_ASCII)).putInt((36 + dataLen).toInt())
        b.put("WAVE".toByteArray(Charsets.US_ASCII))
        b.put("fmt ".toByteArray(Charsets.US_ASCII)).putInt(16).putShort(1).putShort(channels.toShort())
        b.putInt(rate).putInt(byteRate.toInt()).putShort((channels * (bits / 8)).toShort()).putShort(bits.toShort())
        b.put("data".toByteArray(Charsets.US_ASCII)).putInt(dataLen.toInt())
        return b.array()
    }

    /**
     * فایل‌ها را پشت‌سرهم در [out] می‌نویسد، با [gapMs] میلی‌ثانیه سکوت میان هر دو تکه.
     * اگر قالب فایل‌ها (کانال، نرخ نمونه، بیت) یکی نباشد یا یکی خراب باشد، null برمی‌گرداند و چیزی نوشته نمی‌شود.
     * @return مشخصات فایل ساخته‌شده
     */
    fun merge(parts: List<File>, out: File, gapMs: Int = 250): Info? {
        if (parts.isEmpty()) return null
        val infos = parts.map { readInfo(it) ?: return null }
        val first = infos[0]
        if (infos.any { !it.sameFormat(first) }) return null
        val block = first.channels * (first.bits / 8)
        val gapBytes = (first.bytesPerSecond * gapMs / 1000 / block) * block
        val total = infos.sumOf { it.dataLength } + gapBytes * (parts.size - 1)
        if (total > 0xFFFFFFFFL - 36) return null  // سقف WAV معمولی (۴ گیگابایت)
        out.parentFile?.mkdirs()
        out.outputStream().buffered().use { os ->
            os.write(header(first.channels, first.rate, first.bits, total))
            val buf = ByteArray(64 * 1024)
            val silence = ByteArray(minOf(gapBytes, 64L * 1024).toInt())
            for ((i, p) in parts.withIndex()) {
                val inf = infos[i]
                RandomAccessFile(p, "r").use { raf ->
                    raf.seek(inf.dataOffset)
                    var left = inf.dataLength
                    while (left > 0) {
                        val n = raf.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                        if (n < 0) break
                        os.write(buf, 0, n)
                        left -= n
                    }
                    // اگر فایل کوتاه‌تر از ادعای سرآیند بود، با سکوت پر می‌شود تا اندازهٔ کل درست بماند
                    while (left > 0) {
                        val n = minOf(left, buf.size.toLong()).toInt()
                        java.util.Arrays.fill(buf, 0, n, 0.toByte())
                        os.write(buf, 0, n)
                        left -= n
                    }
                }
                if (i < parts.size - 1 && gapBytes > 0) {
                    var left = gapBytes
                    while (left > 0) {
                        val n = minOf(left, silence.size.toLong()).toInt()
                        os.write(silence, 0, n)
                        left -= n
                    }
                }
            }
        }
        return Info(first.channels, first.rate, first.bits, 44, total)
    }
}
