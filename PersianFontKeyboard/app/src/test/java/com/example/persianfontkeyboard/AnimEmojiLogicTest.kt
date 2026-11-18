package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** آزمون منطق خالص سامانهٔ ایموجی سفارشی (بدون اندروید): قالب توکن، تشخیص قالب فایل، لینک و پاک‌سازی توکن. */
class AnimEmojiLogicTest {

    @Test
    fun token_roundTrip() {
        val t = AnimEmojiToken.encode("😀", AnimEmojiToken.Ref("my_pack_01", 12))
        assertTrue(t.startsWith("😀"))
        val ref = AnimEmojiToken.decode(t)
        assertNotNull(ref)
        assertEquals("my_pack_01", ref!!.packId)
        assertEquals(12, ref.index)
    }

    @Test
    fun token_stickerRoundTrip() {
        val t = AnimEmojiToken.encode("😀", AnimEmojiToken.Ref("sticks_01", 7, sticker = true))
        val ref = AnimEmojiToken.decode(t)
        assertNotNull(ref)
        assertEquals("sticks_01", ref!!.packId)
        assertEquals(7, ref.index)
        assertTrue(ref.sticker)
        // ایموجی سفارشی معمولی استیکر حساب نمی‌شود
        assertFalse(AnimEmojiToken.decode(AnimEmojiToken.encode("😀", AnimEmojiToken.Ref("sticks_01", 7)))!!.sticker)
        // توکن استیکر هم یک بازهٔ ایموجی است (در متن یکجا پاک می‌شود)
        assertEquals(1, EmojiText.segments("سلام $t").count { it.emoji })
    }

    @Test
    fun token_isOneEmojiRun() {
        val t = AnimEmojiToken.encode("❤️", AnimEmojiToken.Ref("abc", 3))
        val runs = EmojiText.segments("سلام $t خوبی")
        assertEquals(1, runs.count { it.emoji })
    }

    @Test
    fun token_badFallbackBecomesDefault() {
        val t = AnimEmojiToken.encode("abc", AnimEmojiToken.Ref("p", 1))
        assertTrue(t.startsWith("🙂"))
    }

    @Test
    fun token_plainEmojiAndFlagsAreNotTokens() {
        assertNull(AnimEmojiToken.decode("😀"))
        assertNull(AnimEmojiToken.decode("🏴\uDB40\uDC67\uDB40\uDC62\uDB40\uDC65\uDB40\uDC6E\uDB40\uDC67\uDB40\uDC7F")) // 🏴 انگلستان
        assertNull(AnimEmojiToken.decode("😀" + String(Character.toChars(0xE0000 + 'A'.code)))) // بدون «:»
    }

    @Test
    fun segments_basicSequences() {
        assertEquals(1, EmojiText.segments("👨‍👩‍👧").count { it.emoji })
        assertEquals(1, EmojiText.segments("🇮🇷").count { it.emoji })
        assertEquals(1, EmojiText.segments("1️⃣").count { it.emoji })
        assertEquals(0, EmojiText.segments("abc 123 سلام").count { it.emoji })
    }

    @Test
    fun parseSetName_variants() {
        assertEquals("Pack_1", AnimEmojiImporter.parseSetName("https://t.me/addemoji/Pack_1"))
        assertEquals("Pack_1", AnimEmojiImporter.parseSetName("t.me/addstickers/Pack_1?x=1"))
        assertEquals("Pack_1", AnimEmojiImporter.parseSetName("tg://addemoji?set=Pack_1"))
        assertEquals("Pack_1", AnimEmojiImporter.parseSetName("Pack_1"))
        assertNull(AnimEmojiImporter.parseSetName("https://t.me/addemoji/"))
    }

    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() } + ByteArray(16)

    @Test
    fun kindOf_usesMagicBytesNotExtension() {
        assertEquals("tgs", AnimEmojiImporter.kindOf(bytes(0x1F, 0x8B, 8, 0), "x.png"))
        assertEquals("gif", AnimEmojiImporter.kindOf(bytes(0x47, 0x49, 0x46, 0x38), "x.txt"))
        assertEquals("png", AnimEmojiImporter.kindOf(bytes(0x89, 0x50, 0x4E, 0x47), "x.jpg"))
        assertEquals("webm", AnimEmojiImporter.kindOf(bytes(0x1A, 0x45, 0xDF, 0xA3), "x"))
        assertNull(AnimEmojiImporter.kindOf(bytes(1, 2, 3, 4), "x.bin"))
    }

    @Test
    fun webp_animationFlagFoundEvenAfterBigChunks() {
        fun le(n: Int) = intArrayOf(n and 0xFF, (n shr 8) and 0xFF, (n shr 16) and 0xFF, (n shr 24) and 0xFF)
        // RIFF....WEBP + VP8X(flags=0x02) + ICCP بزرگ‌تر از ۴ کیلوبایت + ANIM
        val head = "RIFF".toByteArray() + ByteArray(4) + "WEBP".toByteArray()
        val vp8x = "VP8X".toByteArray() + intArrayOf(*le(10)).map { it.toByte() }.toByteArray() + byteArrayOf(0x02) + ByteArray(9)
        assertTrue(AnimEmojiImporter.isAnimatedWebp(head + vp8x))
        val still = head + "VP8 ".toByteArray() + intArrayOf(*le(4)).map { it.toByte() }.toByteArray() + ByteArray(8)
        assertFalse(AnimEmojiImporter.isAnimatedWebp(still))
    }

    @Test
    fun apng_acTLBeforeIdat() {
        val sig = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        fun chunk(t: String, n: Int) = byteArrayOf(0, 0, 0, n.toByte()) + t.toByteArray() + ByteArray(n + 4)
        assertTrue(AnimEmojiImporter.isApng(sig + chunk("IHDR", 13) + chunk("acTL", 8) + chunk("IDAT", 4)))
        assertFalse(AnimEmojiImporter.isApng(sig + chunk("IHDR", 13) + chunk("IDAT", 4) + chunk("IEND", 0)))
    }

    @Test
    fun redact_removesBotToken() {
        val msg = "failed https://api.telegram.org/bot123456:ABC-def_GHI/getFile"
        val out = AnimEmojiImporter.redact(msg, "123456:ABC-def_GHI")
        assertFalse(out.contains("ABC-def_GHI"))
        assertTrue(out.contains("***"))
    }
}
