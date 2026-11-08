package com.example.persianfontkeyboard

import java.nio.ByteBuffer
import java.security.MessageDigest

/**
 * خواندن اطلاعات داخلی فونت برای «تشخیص نسخهٔ جدید».
 *
 * معیار نسخه: fontRevision از جدول head (عدد ممیز ثابت ۱۶٫۱۶) که ×۱۰۰۰ و گرد می‌شود
 * (revisionMilli). فرمول عیناً همان است که اسکریپت .github/scripts/generate_fonts_manifest.py
 * برای manifest مخزن استفاده می‌کند؛ پس مقدار فونتِ محلی و فونتِ مخزن قابل مقایسه است.
 */
object FontMeta {

    class Info(val family: String, val revisionMilli: Long)

    /** نام خانواده + نسخه از روی بایت‌های فونت؛ در خطا مقدار خنثی (نسخه ۰) برمی‌گرداند. */
    fun read(bytes: ByteArray, fallbackName: String): Info {
        var family: String? = null
        try {
            family = FontNameReader.readFamilyName(bytes)
        } catch (_: Exception) {
        }
        val safeFamily = if (family.isNullOrBlank()) fallbackName.substringBeforeLast('.') else family
        return Info(safeFamily, readRevisionMilli(bytes))
    }

    fun readRevisionMilli(bytes: ByteArray): Long {
        return try {
            val buf = ByteBuffer.wrap(bytes) // BIG_ENDIAN پیش‌فرض
            if (buf.capacity() < 12) return 0L
            val dirOffset = if (buf.getInt(0) == 0x74746366) buf.getInt(12) else 0 // 'ttcf'
            val numTables = buf.getShort(dirOffset + 4).toInt() and 0xFFFF
            for (i in 0 until numTables) {
                val rec = dirOffset + 12 + i * 16
                if (rec + 16 > buf.capacity()) break
                if (buf.getInt(rec) == 0x68656164) { // 'head'
                    val tableOffset = buf.getInt(rec + 8)
                    val fixed = buf.getInt(tableOffset + 4).toLong()
                    return (fixed * 1000L + 32768L) shr 16
                }
            }
            0L
        } catch (_: Exception) {
            0L
        }
    }

    /** آیا ۴ بایت اولِ فایل شبیه TTF/OTF/TTC است؟ (نه اعتماد به پسوند نام) */
    fun looksLikeFont(bytes: ByteArray): Boolean {
        if (bytes.size < 64) return false
        val b0 = bytes[0].toInt()
        val b1 = bytes[1].toInt()
        val b2 = bytes[2].toInt()
        val b3 = bytes[3].toInt()
        if (b0 == 0 && b1 == 1 && b2 == 0 && b3 == 0) return true
        val tag = String(bytes, 0, 4, Charsets.ISO_8859_1)
        return tag == "true" || tag == "OTTO" || tag == "ttcf"
    }

    fun sha256(bytes: ByteArray): String =
        toHex(MessageDigest.getInstance("SHA-256").digest(bytes))

    fun sha256OfText(text: String): String = sha256(text.toByteArray(Charsets.UTF_8))

    private fun toHex(d: ByteArray): String {
        val sb = StringBuilder(d.size * 2)
        for (x in d) {
            val v = x.toInt() and 0xFF
            sb.append("0123456789abcdef"[v ushr 4]).append("0123456789abcdef"[v and 0x0F])
        }
        return sb.toString()
    }

    /** «۷٫۰۰۰» از روی revisionMilli (برای نمایش). */
    fun displayVersion(revisionMilli: Long): String {
        if (revisionMilli <= 0L) return "نامشخص"
        val whole = revisionMilli / 1000L
        val frac = revisionMilli % 1000L
        return TehranTime.faDigits("$whole.${frac.toString().padStart(3, '0')}")
    }
}
