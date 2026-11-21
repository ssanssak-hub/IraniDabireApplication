package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.dictionary.OfflineMsg
import com.example.persianfontkeyboard.dictionary.OfflinePacket
import com.example.persianfontkeyboard.dictionary.OfflineReaction
import com.example.persianfontkeyboard.dictionary.OfflineWord
import com.example.persianfontkeyboard.dictionary.OfflineTalarProtocol as P
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** آزمون منطق خالص «تالار عمومی آفلاین» (بدون اندروید و بدون Nearby). */
class OfflineTalarProtocolTest {

    private val now = 1_800_000_000_000L
    private val me = "a1b2c3d4"

    private fun msg(id: String = "abcdefgh12", ts: Long = now, hop: Int = 0, text: String = "سلام") =
        OfflineMsg(id, me, "علی", text, ts, hop)

    // ───────── رمزگذاری ─────────

    @Test
    fun encode_decode_roundTrip() {
        val m = msg(text = "سلام دنیا 👋\nخط دوم")
        val back = P.decode(P.encode(m), now)
        assertEquals(m, back)
    }

    @Test
    fun decode_rejectsGarbageAndBadFields() {
        assertNull(P.decode(ByteArray(0), now))
        assertNull(P.decode("not json".toByteArray(), now))
        assertNull(P.decode("[1,2,3]".toByteArray(), now))
        assertNull(P.decode(ByteArray(P.MAX_PAYLOAD_BYTES + 1) { 'a'.code.toByte() }, now))
        // نسخهٔ پروتکل دیگر
        assertNull(P.decode("""{"v":2,"id":"abcdefgh12","s":"a1b2c3d4","n":"x","x":"hi","t":1,"h":0}""".toByteArray(), now))
        // شناسهٔ فرستندهٔ نامعتبر
        assertNull(P.decode("""{"v":1,"id":"abcdefgh12","s":"ZZ","n":"x","x":"hi","t":1,"h":0}""".toByteArray(), now))
        // متن خالی
        assertNull(P.decode("""{"v":1,"id":"abcdefgh12","s":"a1b2c3d4","n":"x","x":"   ","t":1,"h":0}""".toByteArray(), now))
        // پرش منفی
        assertNull(P.decode("""{"v":1,"id":"abcdefgh12","s":"a1b2c3d4","n":"x","x":"hi","t":1,"h":-1}""".toByteArray(), now))
        // نمونهٔ سالم
        assertNotNull(P.decode("""{"v":1,"id":"abcdefgh12","s":"a1b2c3d4","n":"x","x":"hi","t":1,"h":0}""".toByteArray(), now))
    }

    @Test
    fun decode_rejectsTooManyHops() {
        assertNotNull(P.decode(P.encode(msg(hop = P.MAX_HOPS)), now))
        assertNull(P.decode(P.encode(msg(hop = P.MAX_HOPS + 1)), now))
    }

    @Test
    fun decode_clampsFutureTimestamp() {
        val future = msg(ts = now + 60 * 60 * 1000L)
        assertEquals(now, P.decode(P.encode(future), now)!!.ts)
        val slightlyAhead = msg(ts = now + 60 * 1000L)
        assertEquals(now + 60 * 1000L, P.decode(P.encode(slightlyAhead), now)!!.ts)
    }

    @Test
    fun isFresh_usesSevenDays() {
        assertTrue(P.isFresh(now - 6 * 24 * 60 * 60 * 1000L, now))
        assertFalse(P.isFresh(now - 8 * 24 * 60 * 60 * 1000L, now))
    }

    // ───────── پاک‌سازی ─────────

    @Test
    fun cleanText_stripsControlAndBidiOverrides() {
        assertEquals("abc", P.cleanText("a\u202Eb\u0007c"))
        assertEquals("a\nb", P.cleanText("a\r\nb"))
        assertEquals("a\n\nb", P.cleanText("a\n\n\n\n\nb"))
        assertEquals("", P.cleanText(" \n \u200B".replace("\u200B", "")))
    }

    @Test
    fun cleanText_truncatesToLimit() {
        assertEquals(P.MAX_TEXT, P.cleanText("x".repeat(P.MAX_TEXT + 100)).length)
    }

    @Test
    fun cleanNick_rules() {
        assertEquals("a b", P.cleanNick("a|b"))
        assertEquals("x y", P.cleanNick("  x   y "))
        val emoji = "😀".repeat(30)
        val cut = P.cleanNick(emoji)
        assertEquals(P.MAX_NICK, cut.codePointCount(0, cut.length))
    }

    @Test
    fun newMessage_buildsOrRejects() {
        assertNull(P.newMessage(me, "علی", "   ", now))
        val m = P.newMessage(me, "علی", "  hi  ", now)!!
        assertEquals("hi", m.text)
        assertEquals(0, m.hop)
        assertEquals(me, m.senderId)
        assertEquals(32, m.id.length)
        // دو پیام شناسهٔ یکسان نمی‌گیرند
        assertFalse(m.id == P.newMessage(me, "علی", "hi", now)!!.id)
    }

    // ───────── نام اتصال ─────────

    @Test
    fun endpointName_roundTripAndInvalid() {
        assertEquals("a1b2c3d4|Al i", P.buildEndpointName("a1b2c3d4", "Al|i"))
        val pn = P.parseEndpointName("a1b2c3d4|علی")!!
        assertEquals("a1b2c3d4", pn.id)
        assertEquals("علی", pn.nick)
        assertNull(P.parseEndpointName(null))
        assertNull(P.parseEndpointName("A1B2C3D4|x"))   // بزرگ‌حروف
        assertNull(P.parseEndpointName("a1b2c3d|x"))    // کوتاه
        assertNull(P.parseEndpointName("a1b2c3d4x"))    // بدون جداکننده
    }

    @Test
    fun newDeviceId_hasExpectedShape() {
        val id = P.newDeviceId()
        assertEquals(8, id.length)
        assertNotNull(P.parseEndpointName("$id|x"))
    }

    @Test
    fun shouldInitiate_onlyOneSide() {
        assertTrue(P.shouldInitiate("b0000000", "a0000000"))
        assertFalse(P.shouldInitiate("a0000000", "b0000000"))
        assertFalse(P.shouldInitiate("a0000000", "a0000000"))
    }

    // ───────── عبور پیام ─────────

    @Test
    fun relay_rules() {
        assertTrue(P.shouldRelay(msg(hop = 0)))
        assertTrue(P.shouldRelay(msg(hop = P.MAX_HOPS - 1)))
        assertFalse(P.shouldRelay(msg(hop = P.MAX_HOPS)))
        assertEquals(1, P.relayCopy(msg(hop = 0)).hop)
        assertEquals(P.MAX_HOPS, P.relayCopy(msg(hop = P.MAX_HOPS)).hop)
        // یک پیام تازه از مبدأ تا MAX_HOPS+۱ گوشی می‌رسد و بیشتر نه
        var m = msg(hop = 0)
        var forwards = 0
        while (P.shouldRelay(m)) {
            m = P.relayCopy(m)
            forwards++
        }
        assertEquals(P.MAX_HOPS, forwards)
    }

    @Test
    fun syncBatch_keepsNewest30WithinADay() {
        val list = ArrayList<OfflineMsg>()
        for (i in 0 until 40) list.add(msg(id = "id$i" + "xxxxxx", ts = now - i * 1000L))
        list.add(msg(id = "oldoldold1", ts = now - 25 * 60 * 60 * 1000L))
        val batch = P.syncBatch(list, now)
        assertEquals(P.SYNC_COUNT, batch.size)
        assertTrue(batch.none { it.id == "oldoldold1" })
        assertEquals(batch.sortedBy { it.ts }, batch)            // به ترتیب زمان
        assertEquals(now, batch.last().ts)                       // تازه‌ترین آخر
        assertEquals(now - 29 * 1000L, batch.first().ts)         // ۳۰تای تازه
    }

    // ───────── محافظ‌ها ─────────

    @Test
    fun seenCache_dedupesAndEvicts() {
        val c = P.SeenCache(capacity = 3)
        assertTrue(c.add("x"))
        assertFalse(c.add("x"))
        val d = P.SeenCache(capacity = 3)
        d.add("a"); d.add("b"); d.add("c"); d.add("d")
        assertFalse(d.contains("a"))
        assertTrue(d.contains("b"))
        assertTrue(d.contains("d"))
    }

    @Test
    fun rateLimiter_enforcesGap() {
        val r = P.RateLimiter(1000L)
        assertTrue(r.tryAcquire(5000L))
        assertFalse(r.tryAcquire(5500L))
        assertTrue(r.tryAcquire(6000L))
    }

    @Test
    fun burstLimiter_slidingWindow() {
        val b = P.BurstLimiter(3, 1000L)
        assertTrue(b.tryAcquire(0L))
        assertTrue(b.tryAcquire(1L))
        assertTrue(b.tryAcquire(2L))
        assertFalse(b.tryAcquire(3L))
        assertTrue(b.tryAcquire(1000L))   // اولین رویداد از پنجره بیرون رفت
    }

    // ───────── پاسخ، منشن، کارت واژه ─────────

    private val e0 = P.REACTIONS[0]
    private val e1 = P.REACTIONS[1]
    private val other = "e5f6a7b8"

    @Test
    fun roundTrip_replyMentionsAndWord() {
        val w = P.newWord("w-123", "آتش", "fire", "پارسی", "دبیره")!!
        val m = OfflineMsg(
            "abcdefgh12", me, "علی", "سلام @Reza", now, 0,
            replyId = "zzzzzzzz99", replyNick = "رضا", replyText = "متن اصلی",
            mentions = listOf(other), word = w
        )
        assertEquals(m, P.decode(P.encode(m), now))
    }

    @Test
    fun decode_dropsReplyFieldsWhenReplyIdInvalid() {
        val raw = """{"v":1,"k":"m","id":"abcdefgh12","s":"a1b2c3d4","n":"x","x":"hi","t":1,"h":0,"r":"bad","rn":"n","rx":"t"}"""
        val m = P.decode(raw.toByteArray(), now)!!
        assertEquals("", m.replyId)
        assertEquals("", m.replyNick)
        assertEquals("", m.replyText)
    }

    @Test
    fun wordOnlyMessage_isAllowed_emptyIsNot() {
        val w = P.newWord("", "آتش", "", "", "")!!
        val m = P.newMessage(me, "علی", "   ", now, word = w)!!
        assertEquals("", m.text)
        assertEquals(m, P.decode(P.encode(m), now))
        assertNull(P.newMessage(me, "علی", "   ", now))
        assertNull(P.newWord("w1", "   ", "x", "", ""))
        assertEquals("", P.newWord("bad id!", "t", "", "", "")!!.id)
    }

    @Test
    fun newMessage_withReplyAndMentions() {
        val orig = msg(text = "متن بلند")
        val m = P.newMessage(me, "رضا", "پاسخ", now, orig, listOf(other, other, "BAD", me))!!
        assertEquals(orig.id, m.replyId)
        assertEquals("علی", m.replyNick)
        assertEquals("متن بلند", m.replyText)
        assertEquals(listOf(other), m.mentions)

        val many = (1..8).map { "0000000$it" }
        assertEquals(P.MAX_MENTIONS, P.newMessage(me, "n", "x", now, null, many)!!.mentions.size)
    }

    @Test
    fun quotePreview_textOrWord() {
        assertEquals("سلام", P.quotePreview(msg(text = "سلام")))
        val w = P.newWord("", "آتش", "", "", "")!!
        assertEquals("📚 آتش", P.quotePreview(msg(text = "").copy(word = w)))
    }

    @Test
    fun cleanLine_collapsesWhitespaceAndLimits() {
        assertEquals("a b c", P.cleanLine("a\n  b   c", 50))
        assertEquals(5, P.cleanLine("x".repeat(20), 5).length)
    }

    @Test
    fun mentions_rangesAndMatching() {
        val text = "سلام @Ali، چطوری؟"
        val r = P.mentionRanges(text)
        assertEquals(1, r.size)
        assertEquals("@Ali", text.substring(r[0].first, r[0].last + 1))

        assertEquals("@Ali_B", P.mentionToken("Ali B"))
        assertTrue(P.mentionsNick("hi @Ali_B!", "ali b"))
        assertFalse(P.mentionsNick("hi @Ali_B!", "Bob"))
        // ایمیل منشن نیست
        assertTrue(P.mentionRanges("mail a@b.com").isEmpty())
    }

    @Test
    fun isMentioned_byIdOrNick_butNeverOwnMessage() {
        val m = msg(text = "سلام @Reza").copy(mentions = listOf(other))
        assertTrue(P.isMentioned(m, other, "someone"))
        assertTrue(P.isMentioned(m.copy(mentions = emptyList()), "11112222", "reza"))
        assertFalse(P.isMentioned(m, me, "reza"))          // پیام خودم
        assertFalse(P.isMentioned(m.copy(mentions = emptyList()), "11112222", "zahra"))
    }

    // ───────── واکنش‌ها ─────────

    private fun rx(target: String = "abcdefgh12", sender: String = me, emoji: String = e0, ts: Long = now) =
        OfflineReaction(target, sender, emoji, ts)

    @Test
    fun reactionPacket_roundTrip() {
        val items = listOf(rx(), rx(sender = other, emoji = ""))
        val pk = P.decodePacket(P.encodeReactions(items, 2), now)
        assertTrue(pk is OfflinePacket.Reactions)
        pk as OfflinePacket.Reactions
        assertEquals(items, pk.items)
        assertEquals(2, pk.hop)
        // decode (فقط پیام) بستهٔ واکنش را نمی‌پذیرد
        assertNull(P.decode(P.encodeReactions(items, 0), now))
    }

    @Test
    fun reactionPacket_rejectsBadEmojiAndIds() {
        assertNull(P.decodePacket(P.encodeReactions(listOf(rx(emoji = "💩")), 0), now))
        assertNull(P.decodePacket(P.encodeReactions(listOf(rx(target = "bad")), 0), now))
        assertNull(P.decodePacket(P.encodeReactions(listOf(rx(sender = "ZZ")), 0), now))
        assertNull(P.decodePacket(P.encodeReactions(emptyList(), 0), now))
        assertNull(P.decodePacket(P.encodeReactions(listOf(rx()), P.MAX_HOPS + 1), now))
        // یک مورد بد، موردهای سالم را از بین نمی‌برد
        val pk = P.decodePacket(P.encodeReactions(listOf(rx(emoji = "💩"), rx(emoji = e1)), 0), now)
        assertEquals(1, (pk as OfflinePacket.Reactions).items.size)
    }

    @Test
    fun reactionPacket_clampsFutureTime() {
        val pk = P.decodePacket(P.encodeReactions(listOf(rx(ts = now + 3_600_000L)), 0), now)
        assertEquals(now, (pk as OfflinePacket.Reactions).items[0].ts)
    }

    @Test
    fun oldStyleMessageWithoutKind_isStillAMessage() {
        val raw = """{"v":1,"id":"abcdefgh12","s":"a1b2c3d4","n":"x","x":"hi","t":1,"h":0}"""
        assertTrue(P.decodePacket(raw.toByteArray(), now) is OfflinePacket.Message)
    }

    @Test
    fun reactionBook_lastWriteWins_andTombstones() {
        val b = P.ReactionBook()
        assertTrue(b.apply(rx(ts = 100)))
        assertFalse(b.apply(rx(ts = 100)))                  // تکراری: بدون تغییر
        assertFalse(b.apply(rx(emoji = e1, ts = 50)))       // قدیمی‌تر
        assertTrue(b.apply(rx(emoji = e1, ts = 200)))
        assertEquals(e1, b.mine("abcdefgh12", me))
        assertTrue(b.apply(rx(emoji = "", ts = 300)))       // برداشتن
        assertEquals("", b.mine("abcdefgh12", me))
        assertTrue(b.counts("abcdefgh12").isEmpty())
        assertFalse(b.apply(rx(emoji = e0, ts = 250)))      // قدیمی‌تر از برداشتن: زنده نمی‌شود
    }

    @Test
    fun reactionBook_sameTimestamp_isDeterministic() {
        val lo = minOf(e0, e1)
        val hi = maxOf(e0, e1)
        val b = P.ReactionBook()
        assertTrue(b.apply(rx(emoji = lo, ts = 10)))
        assertTrue(b.apply(rx(emoji = hi, ts = 10)))
        assertFalse(b.apply(rx(emoji = lo, ts = 10)))
        assertEquals(hi, b.mine("abcdefgh12", me))
    }

    @Test
    fun reactionBook_countsAndFilters() {
        val b = P.ReactionBook()
        b.apply(rx(sender = me, emoji = e0))
        b.apply(rx(sender = other, emoji = e0))
        b.apply(rx(sender = "11112222", emoji = e1))
        val c = b.counts("abcdefgh12")
        assertEquals(mapOf(e0 to 2, e1 to 1), c)
        assertEquals(listOf(e0, e1), c.keys.toList())       // به ترتیب REACTIONS
        assertEquals(mapOf(e0 to 1, e1 to 1), b.counts("abcdefgh12") { it != other })
        assertEquals(3, b.forTargets(setOf("abcdefgh12")).size)
        assertTrue(b.forTargets(setOf("nothing000")).isEmpty())
    }

    @Test
    fun reactionBook_trimsOldestWhenFull() {
        val b = P.ReactionBook(maxEntries = 10)
        for (i in 1..11) b.apply(rx(sender = "0000000" + (i % 10) + "", target = "abcdefgh1" + (i / 10), ts = i * 1000L))
        // ۱۱ ورودی متمایز (ترکیب هدف و فرستنده)؛ بعد از پر شدن، قدیمی‌ترین‌ها کنار می‌روند
        val all = b.all()
        assertTrue(all.size <= 10)
        assertTrue(all.any { it.ts == 11_000L })
        assertFalse(all.any { it.ts == 1_000L })
    }
}
