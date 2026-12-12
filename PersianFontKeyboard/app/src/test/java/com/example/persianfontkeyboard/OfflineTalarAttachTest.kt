package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.dictionary.AttachKind
import com.example.persianfontkeyboard.dictionary.OfflineAttach
import com.example.persianfontkeyboard.dictionary.OfflinePacket
import com.example.persianfontkeyboard.dictionary.OfflineState
import com.example.persianfontkeyboard.dictionary.OfflineTalarProtocol as P
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** آزمون پیوست‌ها، ویرایش پیام، رأی‌ها و تیک‌ها و بستهٔ فایل در «تالار عمومی آفلاین». */
class OfflineTalarAttachTest {

    private val now = 1_800_000_000_000L
    private val me = "a1b2c3d4"

    private fun roundTrip(att: OfflineAttach): OfflineAttach? {
        val m = P.newMessage(me, "علی", "", now, att = att) ?: return null
        val bytes = P.encode(m)
        assertTrue(bytes.size <= P.MAX_PAYLOAD_BYTES)
        return (P.decodePacket(bytes, now) as OfflinePacket.Message).msg.att
    }

    @Test
    fun smallKindsSurviveRoundTrip() {
        val list = listOf(
            OfflineAttach(AttachKind.LOCATION, name = "خانه", lat = 35.7, lon = 51.4),
            OfflineAttach(AttachKind.CONTACT, name = "علی", body = "+98 912 000 0000"),
            OfflineAttach(AttachKind.ARTICLE, name = "عنوان", body = "متن ".repeat(1000)),
            OfflineAttach(AttachKind.CHECKLIST, name = "خرید", items = listOf("نان", "شیر")),
            OfflineAttach(AttachKind.POLL, name = "کدام؟", items = listOf("الف", "ب", "ج"), flags = 3)
        )
        for (a in list) {
            val clean = P.cleanAttach(a)
            assertNotNull(a.kind, clean)
            assertEquals(a.kind, clean, roundTrip(a))
        }
    }

    @Test
    fun fileAttachIsValidatedAndSanitised() {
        val fid = P.newFileId()
        val a = OfflineAttach(AttachKind.IMAGE, fid = fid, name = "../x/a:b.jpg", mime = "image/jpeg", size = 1234, w = 10, h = 20)
        val back = roundTrip(a)!!
        assertEquals(fid, back.fid)
        assertFalse(back.name.contains("/"))
        assertFalse(back.name.contains(":"))
        assertNull(P.cleanAttach(a.copy(fid = "../x")))
        assertNull(P.cleanAttach(a.copy(size = 0)))
        assertNull(P.cleanAttach(a.copy(size = P.MAX_FILE_BYTES + 1)))
    }

    @Test
    fun invalidContentIsRejected() {
        assertNull(P.cleanAttach(OfflineAttach(AttachKind.POLL, name = "q", items = listOf("only"))))
        assertNull(P.cleanAttach(OfflineAttach(AttachKind.LOCATION, lat = 99.0, lon = 0.0)))
        assertNull(P.cleanAttach(OfflineAttach("exe", name = "x")))
        assertNull(P.cleanAttach(OfflineAttach(AttachKind.ARTICLE, name = "t", body = "   ")))
    }

    @Test
    fun onlyTheOriginalSenderCanEditAndOnlyForward() {
        val att = OfflineAttach(AttachKind.VOICE, fid = P.newFileId(), size = 10, dur = 1000, mime = "audio/mp4")
        val m = P.newMessage(me, "علی", "سلام", now)!!
        val edited = P.editedCopy(m, "سلام", att)!!
        assertEquals(1, edited.ev)
        assertTrue(P.isNewerEdit(m, edited))
        assertFalse(P.isNewerEdit(edited, m))
        assertFalse(P.isNewerEdit(m, edited.copy(senderId = "deadbeef")))
        val back = (P.decodePacket(P.encode(edited), now) as OfflinePacket.Message).msg
        assertEquals(1, back.ev)
        assertEquals(AttachKind.VOICE, back.att!!.kind)
        assertEquals("سلام", back.text)
    }

    @Test
    fun fileHeaderAndRequestPackets() {
        val fid = P.newFileId()
        val h = P.decodePacket(P.encodeFileHeader(fid, 99L, 500L), now) as OfflinePacket.FileHeader
        assertEquals(fid, h.fid)
        assertEquals(99L, h.pid)
        assertEquals(500L, h.size)
        assertTrue(P.decodePacket(P.encodeFileRequest(fid), now) is OfflinePacket.FileRequest)
        assertNull(P.decodePacket(P.encodeFileRequest("../../x"), now))
        assertNull(P.decodePacket(P.encodeFileHeader(fid, 1L, P.MAX_FILE_BYTES + 1), now))
    }

    @Test
    fun pollVotesAndChecklistTicksUseLatestWins() {
        val id = "abcdefgh12"
        val vote = OfflineState(id, "p", me, "0,2", now, me)
        val p = P.decodePacket(P.encodeStates(listOf(vote, OfflineState(id, "c", "3", "1", now, me)), 1), now) as OfflinePacket.States
        assertEquals(2, p.items.size)
        assertNull(P.decodePacket(P.encodeStates(listOf(OfflineState(id, "p", me, "99999", now, me)), 1), now))
        assertNull(P.decodePacket(P.encodeStates(listOf(OfflineState(id, "c", "55", "1", now, me)), 1), now))

        val book = P.StateBook()
        assertTrue(book.apply(vote))
        assertFalse(book.apply(vote))
        assertTrue(book.apply(vote.copy(ts = now + 5, value = "1")))
        assertEquals(listOf(1), book.myVote(id, me))
        assertTrue(book.apply(vote.copy(ts = now + 9, value = "")))
        assertTrue(book.votes(id).isEmpty())
        assertNull(book.check(id, 3))
        assertTrue(book.apply(OfflineState(id, "c", "3", "1", now, me)))
        assertNotNull(book.check(id, 3))
        assertTrue(book.apply(OfflineState(id, "c", "3", "0", now + 1, me)))
        assertNull(book.check(id, 3))
    }

    @Test
    fun executableFilesAreFlaggedRisky() {
        assertTrue(P.isRiskyFile("update.APK", ""))
        assertTrue(P.isRiskyFile("x", "application/vnd.android.package-archive"))
        assertFalse(P.isRiskyFile("book.pdf", "application/pdf"))
    }

    @Test
    fun attachmentShowsInQuotePreview() {
        val m = P.newMessage(me, "علی", "", now, att = OfflineAttach(AttachKind.POLL, name = "کدام؟", items = listOf("الف", "ب")))!!
        assertTrue(P.quotePreview(m).contains("کدام؟"))
    }
}
