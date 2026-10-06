package com.example.persianfontkeyboard

import android.graphics.Bitmap
import android.graphics.Color
import java.io.OutputStream

/**
 * کدگذار ساده‌ی GIF89a با پالت مکعبی ۲۱۶ رنگ (برای طراحی دستی کافی است).
 * حلقهٔ بی‌نهایت و تأخیر فریم قابل تنظیم است.
 */
class FreeDesignGifEncoder {

    private var out: OutputStream? = null
    private var width = 0
    private var height = 0
    private var started = false
    var delayCs: Int = 8
    var repeat: Int = 0

    fun start(os: OutputStream, w: Int, h: Int) {
        out = os
        width = w
        height = h
        os.write("GIF89a".toByteArray(Charsets.US_ASCII))
        writeShort(w)
        writeShort(h)
        os.write(0xF7) // global palette 256 colors
        os.write(0) // bg
        os.write(0) // aspect
        writePalette(os)
        if (repeat >= 0) {
            os.write(0x21)
            os.write(0xFF)
            os.write(11)
            os.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
            os.write(3)
            os.write(1)
            writeShort(repeat)
            os.write(0)
        }
        started = true
    }

    fun addFrame(bitmap: Bitmap) {
        val os = out ?: return
        val w = width
        val h = height
        val scaled = if (bitmap.width == w && bitmap.height == h) bitmap
        else Bitmap.createScaledBitmap(bitmap, w, h, true)
        val pixels = IntArray(w * h)
        scaled.getPixels(pixels, 0, w, 0, 0, w, h)
        if (scaled !== bitmap) scaled.recycle()

        os.write(0x21)
        os.write(0xF9)
        os.write(4)
        os.write(0x00)
        writeShort(delayCs.coerceAtLeast(2))
        os.write(0)
        os.write(0)

        os.write(0x2C)
        writeShort(0)
        writeShort(0)
        writeShort(w)
        writeShort(h)
        os.write(0)

        val indexed = ByteArray(w * h)
        for (i in pixels.indices) indexed[i] = quantize(pixels[i]).toByte()
        lzw(os, indexed, w)
    }

    fun finish() {
        out?.write(0x3B)
        out?.flush()
        started = false
    }

    private fun writePalette(os: OutputStream) {
        // 256 colors: 6×6×6 cube + greys
        val pal = ByteArray(256 * 3)
        var i = 0
        for (r in 0..5) for (g in 0..5) for (b in 0..5) {
            pal[i++] = (r * 51).toByte()
            pal[i++] = (g * 51).toByte()
            pal[i++] = (b * 51).toByte()
        }
        while (i < pal.size) {
            val g = ((i / 3 - 216) * 255 / 39).coerceIn(0, 255)
            pal[i++] = g.toByte()
            pal[i++] = g.toByte()
            pal[i++] = g.toByte()
        }
        os.write(pal)
    }

    private fun quantize(argb: Int): Int {
        val r = Color.red(argb)
        val g = Color.green(argb)
        val b = Color.blue(argb)
        val ri = (r + 25) / 51
        val gi = (g + 25) / 51
        val bi = (b + 25) / 51
        return (ri * 36 + gi * 6 + bi).coerceIn(0, 215)
    }

    private fun writeShort(v: Int) {
        val os = out ?: return
        os.write(v and 0xFF)
        os.write((v shr 8) and 0xFF)
    }

    /** LZW GIF, min code size 8. */
    private fun lzw(os: OutputStream, indexed: ByteArray, width: Int) {
        val minCodeSize = 8
        os.write(minCodeSize)
        val clear = 1 shl minCodeSize
        val end = clear + 1
        var codeSize = minCodeSize + 1
        var nextCode = end + 1
        val dict = HashMap<String, Int>(4096)
        fun reset() {
            dict.clear()
            for (i in 0 until clear) dict[i.toChar().toString()] = i
            codeSize = minCodeSize + 1
            nextCode = end + 1
        }
        reset()
        val packet = ByteArray(255)
        var packetLen = 0
        var acc = 0
        var accBits = 0
        fun emitByte(b: Int) {
            packet[packetLen++] = (b and 0xFF).toByte()
            if (packetLen == 255) {
                os.write(255)
                os.write(packet)
                packetLen = 0
            }
        }
        fun emit(code: Int, size: Int) {
            acc = acc or (code shl accBits)
            accBits += size
            while (accBits >= 8) {
                emitByte(acc)
                acc = acc ushr 8
                accBits -= 8
            }
        }
        emit(clear, codeSize)
        var w = indexed[0].toInt() and 0xFF
        var i = 1
        while (i < indexed.size) {
            val k = indexed[i].toInt() and 0xFF
            val key = w.toChar().toString() + k.toChar()
            val found = dict[key]
            if (found != null) {
                w = found
            } else {
                emit(w, codeSize)
                if (nextCode < 4096) {
                    dict[key] = nextCode++
                    if (nextCode == (1 shl codeSize) && codeSize < 12) codeSize++
                } else {
                    emit(clear, codeSize)
                    reset()
                }
                w = k
            }
            i++
        }
        emit(w, codeSize)
        emit(end, codeSize)
        if (accBits > 0) emitByte(acc)
        if (packetLen > 0) {
            os.write(packetLen)
            os.write(packet, 0, packetLen)
        }
        os.write(0)
    }
}
