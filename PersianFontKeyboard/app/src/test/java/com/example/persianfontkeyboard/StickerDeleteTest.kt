package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** حذف استیکر/ایموجی سفارشی (ایموجی جایگزین + نویسه‌های نامرئی Tag) نباید توکن را نصفه رها کند. */
class StickerDeleteTest {

    private val token = AnimEmojiToken.encode("🙂", AnimEmojiToken.Ref("pack", 12, sticker = true))

    @Test
    fun runStartBeforeFindsWholeToken() {
        val text = "ab$token"
        assertEquals(2, EmojiText.emojiRunStartBefore(text, text.length))
        assertEquals(-1, EmojiText.emojiRunStartBefore("abc", 3))
        assertEquals(-1, EmojiText.emojiRunStartBefore(text, 0))
    }

    @Test
    fun removingLastTagCharMarksRemnantForCleanup() {
        val text = "x${token}y"
        val tokenEnd = 1 + token.length
        val r = EmojiText.damagedTokens(text, tokenEnd - 2, 2)   // آخرین نویسهٔ Tag (دو واحد UTF-16)
        assertEquals(1, r.size)
        assertEquals(1, r[0][0])
        assertEquals(token.length - 1, r[0][1])
    }

    @Test
    fun removingBaseEmojiMarksOrphanTags() {
        val text = "x${token}y"
        val r = EmojiText.damagedTokens(text, 1, 2)             // خود ایموجی جایگزین
        assertEquals(1, r.size)
        assertEquals(1, r[0][0])
        assertEquals(1 + token.length - 2, r[0][1])
    }

    @Test
    fun wholeOrUnrelatedDeletionsLeaveNothingToClean() {
        val text = "x${token}y"
        assertTrue(EmojiText.damagedTokens(text, 1, token.length).isEmpty())   // کل توکن
        assertTrue(EmojiText.damagedTokens(text, 0, 1).isEmpty())              // حرف پیش از توکن
        assertTrue(EmojiText.damagedTokens(text, 1 + token.length, 1).isEmpty()) // حرف پس از توکن
        assertTrue(EmojiText.damagedTokens("abc", 1, 1).isEmpty())
    }

    @Test
    fun neighbouringTokenIsNotTouched() {
        val a = AnimEmojiToken.encode("😀", AnimEmojiToken.Ref("pack", 3))
        val text = a + token
        // پاک‌کردن کاملِ توکن دوم، توکن اول را نباید خراب‌ کار حساب کند
        assertTrue(EmojiText.damagedTokens(text, a.length, token.length).isEmpty())
    }
}
