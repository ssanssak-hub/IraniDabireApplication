package com.example.persianfontkeyboard.translate

import java.io.File
import java.io.RandomAccessFile
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** خواندن WAV و اندازه‌گیری سکوت ابتدا/انتهای جملهٔ ساخته‌شده (برای شروع دقیق دوبله روی آغاز واقعی گفتار). */
object CastWav {

    class Info(val rate: Int, val channels: Int, val bits: Int, val dataOffset: Long, val dataLength: Long) {
        val seconds: Double get() = if (rate <= 0) 0.0 else dataLength / (rate.toDouble() * channels * (bits / 8))
    }

    class Trim(val lead: Double, val tail: Double, val total: Double)

    private fun le16(b: ByteArray, o: Int) = (b[o].toInt() and 0xff) or ((b[o + 1].toInt() and 0xff) shl 8)
    private fun le32(b: ByteArray, o: Int) = le16(b, o).toLong() or (le16(b, o + 2).toLong() shl 16)

    fun read(f: File): Info? {
        try {
            RandomAccessFile(f, "r").use { raf ->
                if (raf.length() < 44) return null
                val h = ByteArray(12)
                raf.readFully(h)
                if (String(h, 0, 4) != "RIFF" || String(h, 8, 4) != "WAVE") return null
                var rate = 0
                var ch = 0
                var bits = 0
                var pos = 12L
                val hdr = ByteArray(8)
                while (pos + 8 <= raf.length()) {
                    raf.seek(pos)
                    raf.readFully(hdr)
                    val id = String(hdr, 0, 4)
                    val size = le32(hdr, 4)
                    if (id == "fmt ") {
                        val b = ByteArray(16)
                        raf.readFully(b)
                        ch = le16(b, 2); rate = le32(b, 4).toInt(); bits = le16(b, 14)
                    } else if (id == "data") {
                        var len = size
                        if (len == 0xFFFFFFFFL || pos + 8 + len > raf.length()) len = raf.length() - (pos + 8)
                        return if (rate > 0 && ch > 0 && bits > 0) Info(rate, ch, bits, pos + 8, len) else null
                    }
                    pos += 8 + size + (size and 1L)
                }
            }
        } catch (_: Throwable) {
        }
        return null
    }

    fun header(rate: Int, dataBytes: Long): ByteArray {
        val b = java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt((36 + dataBytes).toInt()).put("WAVE".toByteArray())
        b.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
        b.put("data".toByteArray()).putInt(dataBytes.toInt())
        return b.array()
    }

    /** نمونه‌های تک‌کاناله ۱۶بیتی بازهٔ [startSec, endSec) (کانال‌ها میانگین‌گیری می‌شوند). */
    fun readMono16(f: File, info: Info, startSec: Double = 0.0, endSec: Double = Double.MAX_VALUE): ShortArray {
        if (info.bits != 16) return ShortArray(0)
        val frame = info.channels * 2
        val total = info.dataLength / frame
        val a = (max(0.0, startSec) * info.rate).toLong().coerceAtMost(total)
        val b = if (endSec >= Double.MAX_VALUE / 2) total else min(total, (endSec * info.rate).toLong())
        val n = max(0L, b - a).coerceAtMost(40_000_000L).toInt()
        if (n == 0) return ShortArray(0)
        val buf = ByteArray(n * frame)
        RandomAccessFile(f, "r").use { it.seek(info.dataOffset + a * frame); it.readFully(buf) }
        return ShortArray(n) { i ->
            var s = 0
            for (c in 0 until info.channels) s += le16(buf, i * frame + c * 2).toShort().toInt()
            (s / info.channels).toShort()
        }
    }

    /** سکوتِ ابتدا و انتها (ثانیه)؛ کمی پیش‌غلتِ ایمن برای حرف‌های انفجاری نگه داشته می‌شود. */
    fun trim(f: File): Trim? {
        val info = read(f) ?: return null
        if (info.bits != 16 || info.dataLength < 400) return null
        val pcm = readMono16(f, info)
        if (pcm.isEmpty()) return null
        val block = max(1, info.rate / 200)
        val nb = pcm.size / block
        if (nb == 0) return null
        val mx = IntArray(nb)
        var peak = 0
        for (b in 0 until nb) {
            var m = 0
            for (i in b * block until (b + 1) * block) m = max(m, abs(pcm[i].toInt()))
            mx[b] = m
            if (m > peak) peak = m
        }
        if (peak < 100) return Trim(0.0, 0.0, pcm.size.toDouble() / info.rate)
        val thr = max(250, (peak * 0.03).toInt())
        var first = 0
        while (first < nb && mx[first] < thr) first++
        var last = nb - 1
        while (last > first && mx[last] < thr) last--
        val total = pcm.size.toDouble() / info.rate
        val lead = max(0.0, first * block.toDouble() / info.rate - 0.02)
        val tail = max(0.0, total - (last + 1) * block.toDouble() / info.rate - 0.04)
        return Trim(lead, tail, total)
    }

    fun profileOf(f: File): VoiceProfile? {
        val info = read(f) ?: return null
        val pcm = CastDsp.resampleTo8k(readMono16(f, info), info.rate)
        return CastDsp.analyze(pcm)
    }
}
