package com.example.persianfontkeyboard

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * برای این‌که libass (کتابخانه‌ی رسم زیرنویس در FFmpeg) دقیقاً همان فونتی را
 * استفاده کند که کاربر در اپلیکیشن انتخاب کرده، باید نام خانواده‌ی فونت
 * (Family Name) را دقیقاً همان‌طور که در جدول 'name' خود فایل فونت نوشته شده
 * بخوانیم — نه اسم فایل را حدس بزنیم. اسم فایل («irani_dabirI.ttf») و نام
 * داخلی فونت («Irani Dabir») معمولاً یکی نیستند.
 */
object FontNameReader {

    /** نام خانواده‌ی فونت را برمی‌گرداند؛ اگر پیدا نشد null (فراخوان باید جایگزین مناسب بگذارد) */
    fun readFamilyName(fontBytes: ByteArray): String? {
        return try {
            val buffer = ByteBuffer.wrap(fontBytes).order(ByteOrder.BIG_ENDIAN)
            if (buffer.remaining() < 12) return null

            val tag = buffer.int
            // فونت‌های TrueType Collection (.ttc) را هم پشتیبانی می‌کنیم، اولین فونت مجموعه را می‌خوانیم
            val tableDirOffset = if (tag == 0x74746366) { // 'ttcf'
                buffer.position(12)
                buffer.int
            } else {
                0
            }

            buffer.position(tableDirOffset + 4)
            val numTables = buffer.short.toInt() and 0xFFFF
            buffer.position(tableDirOffset + 12)

            var nameTableOffset = -1
            for (i in 0 until numTables) {
                val recordOffset = tableDirOffset + 12 + i * 16
                if (recordOffset + 16 > buffer.capacity()) break
                buffer.position(recordOffset)
                val tagBytes = ByteArray(4)
                buffer.get(tagBytes)
                val tagStr = String(tagBytes, Charsets.US_ASCII)
                buffer.position(recordOffset + 8)
                val offset = buffer.int
                if (tagStr == "name") {
                    nameTableOffset = offset
                    break
                }
            }
            if (nameTableOffset < 0) return null

            parseNameTable(buffer, nameTableOffset)
        } catch (e: Exception) {
            null
        }
    }

    private fun parseNameTable(buffer: ByteBuffer, nameTableOffset: Int): String? {
        buffer.position(nameTableOffset + 2)
        val count = buffer.short.toInt() and 0xFFFF
        val stringOffset = buffer.short.toInt() and 0xFFFF

        var windowsUnicodeName: String? = null
        var macRomanName: String? = null
        var anyName: String? = null

        for (i in 0 until count) {
            val recordOffset = nameTableOffset + 6 + i * 12
            if (recordOffset + 12 > buffer.capacity()) break
            buffer.position(recordOffset)
            val platformId = buffer.short.toInt() and 0xFFFF
            val encodingId = buffer.short.toInt() and 0xFFFF
            buffer.short // languageId، فعلاً لازم نداریم
            val nameId = buffer.short.toInt() and 0xFFFF
            val length = buffer.short.toInt() and 0xFFFF
            val offset = buffer.short.toInt() and 0xFFFF

            // فقط Family Name (1) و Preferred Family Name (16، برای فونت‌های با چند وزن) را می‌خواهیم
            if (nameId != 1 && nameId != 16) continue

            val dataStart = nameTableOffset + stringOffset + offset
            if (dataStart < 0 || dataStart + length > buffer.capacity()) continue

            val bytes = ByteArray(length)
            val dup = buffer.duplicate()
            dup.position(dataStart)
            dup.get(bytes)

            val text = when {
                platformId == 3 -> String(bytes, Charsets.UTF_16BE) // Windows
                platformId == 0 -> String(bytes, Charsets.UTF_16BE) // Unicode
                platformId == 1 && encodingId == 0 -> String(bytes, Charsets.US_ASCII) // Mac Roman (تقریبی)
                else -> String(bytes, Charsets.UTF_16BE)
            }.trim()

            if (text.isEmpty()) continue

            anyName = anyName ?: text
            if (platformId == 3) windowsUnicodeName = text
            if (platformId == 1) macRomanName = text
            // اسم ترجیحی (nameId=16) اگر پیدا شد بلافاصله همان را برمی‌گردانیم
            if (nameId == 16 && platformId == 3) return text
        }

        return windowsUnicodeName ?: macRomanName ?: anyName
    }
}
