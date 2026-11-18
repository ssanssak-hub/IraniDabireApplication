package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** آزمون منطق خالص «افکت پیام»: اعتبارسنجی، تشخیص سبک انیمیشن و قاعدهٔ پخش خودکار (بدون اندروید). */
class MessageEffectsTest {

    @Test
    fun sanitize_acceptsSingleEmoji() {
        assertEquals("🔥", MessageEffects.sanitize("🔥"))
        assertEquals("❤️", MessageEffects.sanitize("  ❤️ "))
        assertEquals("👍🏽", MessageEffects.sanitize("👍🏽"))
    }

    @Test
    fun sanitize_rejectsTextAndMultiple() {
        assertEquals("", MessageEffects.sanitize(null))
        assertEquals("", MessageEffects.sanitize(""))
        assertEquals("", MessageEffects.sanitize("سلام"))
        assertEquals("", MessageEffects.sanitize("🔥🔥"))
        assertEquals("", MessageEffects.sanitize("🔥 x"))
    }

    @Test
    fun sanitize_customEmojiOkButStickerRejected() {
        val custom = AnimEmojiToken.encode("😀", AnimEmojiToken.Ref("my_pack_01", 4))
        assertEquals(custom, MessageEffects.sanitize(custom))
        assertTrue(MessageEffects.isCustom(custom))
        val sticker = AnimEmojiToken.encode("😀", AnimEmojiToken.Ref("my_pack_01", 4, sticker = true))
        assertEquals("", MessageEffects.sanitize(sticker))
    }

    @Test
    fun sanitize_rejectsTooLong() {
        val longPack = "a".repeat(64)
        val big = AnimEmojiToken.encode("😀", AnimEmojiToken.Ref(longPack, 123456))
        assertTrue(big.length > MessageEffects.MAX_LEN)
        assertEquals("", MessageEffects.sanitize(big))
    }

    @Test
    fun baseEmoji_stripsInvisibleTagChars() {
        val custom = AnimEmojiToken.encode("🔥", AnimEmojiToken.Ref("pk", 1))
        assertEquals("🔥", MessageEffects.baseEmoji(custom))
        assertEquals("👍", MessageEffects.baseEmoji("👍"))
    }

    @Test
    fun styleFor_mapsEmojiToStyle() {
        assertEquals(MessageEffects.Style.FIRE, MessageEffects.styleFor("🔥"))
        assertEquals(MessageEffects.Style.HEARTS, MessageEffects.styleFor("❤️"))
        assertEquals(MessageEffects.Style.HEARTS, MessageEffects.styleFor("😍"))
        assertEquals(MessageEffects.Style.CONFETTI, MessageEffects.styleFor("🎉"))
        assertEquals(MessageEffects.Style.DROP, MessageEffects.styleFor("💩"))
        assertEquals(MessageEffects.Style.BURST, MessageEffects.styleFor("👍"))
        assertEquals(MessageEffects.Style.BURST, MessageEffects.styleFor("😂"))
        // ایموجی سفارشی با ایموجی جایگزین 🔥 هم سبک آتش می‌گیرد
        assertEquals(MessageEffects.Style.FIRE, MessageEffects.styleFor(AnimEmojiToken.encode("🔥", AnimEmojiToken.Ref("pk", 2))))
    }

    @Test
    fun presets_areAllValidEffects() {
        for (e in MessageEffects.PRESETS) assertEquals(e, MessageEffects.sanitize(e))
    }

    @Test
    fun shouldAutoPlay_rules() {
        val now = 1_000_000L
        // پیام تازه
        assertTrue(MessageEffects.shouldAutoPlay("🔥", now - 2_000, now, alreadyPlayed = false, firstLoad = false))
        // زمان سرور هنوز نیامده (ارسال در جریان)
        assertTrue(MessageEffects.shouldAutoPlay("🔥", 0L, now, alreadyPlayed = false, firstLoad = false))
        // بارِ اول، قبلاً پخش‌شده، بدون افکت، یا قدیمی
        assertFalse(MessageEffects.shouldAutoPlay("🔥", now, now, alreadyPlayed = false, firstLoad = true))
        assertFalse(MessageEffects.shouldAutoPlay("🔥", now, now, alreadyPlayed = true, firstLoad = false))
        assertFalse(MessageEffects.shouldAutoPlay("", now, now, alreadyPlayed = false, firstLoad = false))
        assertFalse(MessageEffects.shouldAutoPlay("🔥", now - MessageEffects.AUTO_WINDOW_MS - 1, now, alreadyPlayed = false, firstLoad = false))
    }
}
