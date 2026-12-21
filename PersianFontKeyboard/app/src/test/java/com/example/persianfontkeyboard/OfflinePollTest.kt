package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.dictionary.AttachKind
import com.example.persianfontkeyboard.dictionary.OfflineAttach
import com.example.persianfontkeyboard.dictionary.OfflinePacket
import com.example.persianfontkeyboard.dictionary.OfflinePollLogic as L
import com.example.persianfontkeyboard.dictionary.OfflineState
import com.example.persianfontkeyboard.dictionary.OfflineTalarProtocol as P
import com.example.persianfontkeyboard.dictionary.PollFlags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** نظرسنجی مثل تلگرام با امکانات بیشتر: آزمون، مهلت، بستن، سقف پاسخ، ترتیب تصادفی. */
class OfflinePollTest {

    private val now = 1_800_000_000_000L
    private val me = "a1b2c3d4"
    private val other = "e5f6a7b8"

    private fun poll(
        flags: Int = 0, options: Int = 3, w: Int = 0, h: Int = 0, dur: Long = 0L, body: String = ""
    ) = OfflineAttach(AttachKind.POLL, name = "سؤال؟", body = body, items = List(options) { "گزینه ${it + 1}" }, flags = flags, w = w, h = h, dur = dur)

    private fun roundTrip(att: OfflineAttach): OfflineAttach? {
        val m = P.newMessage(me, "علی", "", now, att = att) ?: return null
        val bytes = P.encode(m)
        assertTrue(bytes.size <= P.MAX_PAYLOAD_BYTES)
        return (P.decodePacket(bytes, now) as OfflinePacket.Message).msg.att
    }

    private fun vote(who: String, value: String, ts: Long = now) = OfflineState("abcdefgh12", "p", who, value, ts, who)

    @Test
    fun plainPollKeepsOldBehaviour() {
        val a = P.cleanAttach(poll(flags = PollFlags.MULTI or PollFlags.ANONYMOUS))!!
        assertEquals(PollFlags.MULTI or PollFlags.ANONYMOUS, a.flags)
        assertFalse(a.isQuiz)
        assertEquals(0, a.w)
        assertEquals(a, roundTrip(a))
    }

    @Test
    fun upToTwentyOptionsAndLongQuestion() {
        val big = OfflineAttach(AttachKind.POLL, name = "س".repeat(300), items = List(25) { "o$it" })
        val a = P.cleanAttach(big)!!
        assertEquals(20, a.items.size)
        assertEquals(255, a.name.length)
        assertEquals(a, roundTrip(a))
    }

    @Test
    fun quizSurvivesRoundTripAndIsLocked() {
        val a = P.cleanAttach(poll(flags = PollFlags.QUIZ, w = 0b101, body = "چون ۲+۲=۴"))!!
        assertTrue(a.isQuiz)
        assertTrue(a.voteLocked)
        assertEquals(setOf(0, 2), L.correctSet(a))
        assertEquals("چون ۲+۲=۴", a.explanation)
        assertEquals(a, roundTrip(a))
    }

    @Test
    fun quizWithoutValidCorrectAnswerBecomesPlainPoll() {
        assertFalse(P.cleanAttach(poll(flags = PollFlags.QUIZ, w = 0, options = 3))!!.isQuiz)
        // بیت ۵ برای ۳ گزینه بیرون از دامنه است
        assertFalse(P.cleanAttach(poll(flags = PollFlags.QUIZ, w = 1 shl 5, options = 3))!!.isQuiz)
    }

    @Test
    fun explanationAndCorrectMaskDroppedOutsideQuiz() {
        val a = P.cleanAttach(poll(flags = 0, w = 3, body = "x"))!!
        assertEquals(0, a.w)
        assertEquals("", a.body)
    }

    @Test
    fun deadlineAndLimitAreSanitised() {
        val a = P.cleanAttach(poll(flags = PollFlags.MULTI, h = 9, dur = now + 1000, options = 4))!!
        assertEquals(4, a.maxChoices)
        assertEquals(now + 1000, a.deadline)
        assertEquals(0, P.cleanAttach(poll(flags = PollFlags.MULTI, h = 1))!!.maxChoices)
        assertEquals(0, P.cleanAttach(poll(flags = 0, h = 3))!!.maxChoices)
        assertEquals(0L, P.cleanAttach(poll(dur = -5))!!.deadline)
        assertEquals(0L, P.cleanAttach(poll(dur = Long.MAX_VALUE))!!.deadline)
    }

    @Test
    fun pollLabelShowsQuizIcon() {
        assertTrue(P.attachLabel(P.cleanAttach(poll(flags = PollFlags.QUIZ, w = 1))!!).startsWith("🧠"))
        assertTrue(P.attachLabel(P.cleanAttach(poll())!!).startsWith("📊"))
    }

    @Test
    fun closeStateOnlyValidFromItsOwnSlot() {
        val id = "abcdefgh12"
        val ok = OfflineState(id, "x", me, "1", now, me)
        assertNotNull(P.decodePacket(P.encodeStates(listOf(ok), 1), now))
        assertNull(P.decodePacket(P.encodeStates(listOf(OfflineState(id, "x", other, "1", now, me)), 1), now))
        assertNull(P.decodePacket(P.encodeStates(listOf(OfflineState(id, "x", me, "7", now, me)), 1), now))
        val book = P.StateBook()
        assertNull(book.closeState(id, me))
        assertTrue(book.apply(ok))
        assertEquals("1", book.closeState(id, me)!!.value)
        assertTrue(book.apply(ok.copy(value = "0", ts = now + 1)))
        assertEquals("0", book.closeState(id, me)!!.value)
        assertTrue(book.voteStates(id).isEmpty())
    }

    @Test
    fun voteIndexesBeyondTwentyAreRejected() {
        val id = "abcdefgh12"
        assertNotNull(P.decodePacket(P.encodeStates(listOf(OfflineState(id, "p", me, "19", now, me)), 1), now))
        assertNull(P.decodePacket(P.encodeStates(listOf(OfflineState(id, "p", me, "20", now, me)), 1), now))
    }

    @Test
    fun tallyCountsEachVoterOnceAndIgnoresLateVotes() {
        val a = P.cleanAttach(poll(flags = PollFlags.MULTI, options = 3))!!
        val t = L.tally(a, listOf(vote(me, "0,1"), vote(other, "1"), vote("c9c9c9c9", "2", ts = now + 500)), cutoff = now + 100)
        assertEquals(listOf(1, 2, 0), t.counts.toList())
        assertEquals(2, t.voters)
        assertEquals(50, L.percent(1, t.voters))
    }

    @Test
    fun singleChoiceTakesFirstAndCapIsApplied() {
        val single = P.cleanAttach(poll(options = 3))!!
        assertEquals(listOf(0), L.sanitizeChoice(single, listOf(2, 0)))
        val capped = P.cleanAttach(poll(flags = PollFlags.MULTI, h = 2, options = 4))!!
        assertEquals(listOf(0, 1), L.sanitizeChoice(capped, listOf(3, 1, 0, 9)))
        assertEquals(2, L.sanitizeChoice(capped, listOf(0, 1, 3)).size)
        assertTrue(L.sanitizeChoice(single, listOf(9)).isEmpty())
    }

    @Test
    fun quizAnswerMustMatchEveryRightOption() {
        val q = P.cleanAttach(poll(flags = PollFlags.QUIZ or PollFlags.MULTI, w = 0b011, options = 3))!!
        assertTrue(L.isCorrectAnswer(q, listOf(0, 1)))
        assertFalse(L.isCorrectAnswer(q, listOf(0)))
        assertFalse(L.isCorrectAnswer(q, listOf(0, 1, 2)))
        val t = L.tally(q, listOf(vote(me, "0,1"), vote(other, "0")), Long.MAX_VALUE)
        assertEquals(1, L.correctVoters(q, t))
    }

    @Test
    fun closingByAuthorOrDeadline() {
        val open = P.cleanAttach(poll())!!
        assertFalse(L.isClosed(open, null, now))
        assertTrue(L.isClosed(open, now - 1, now))
        val timed = P.cleanAttach(poll(dur = now + 1000))!!
        assertFalse(L.isClosed(timed, null, now))
        assertTrue(L.isClosed(timed, null, now + 1000))
        assertEquals(now + 1000, L.cutoff(timed, null))
        assertEquals(now + 50, L.cutoff(timed, now + 50))
        assertEquals(Long.MAX_VALUE, L.cutoff(open, null))
    }

    @Test
    fun lockedPollsAndQuizzesCannotChangeAfterVoting() {
        val plain = P.cleanAttach(poll())!!
        val locked = P.cleanAttach(poll(flags = PollFlags.LOCKED))!!
        val quiz = P.cleanAttach(poll(flags = PollFlags.QUIZ, w = 1))!!
        assertTrue(L.canChangeVote(plain, true))
        assertFalse(L.canChangeVote(locked, true))
        assertTrue(L.canChangeVote(locked, false))
        assertFalse(L.canChangeVote(quiz, true))
    }

    @Test
    fun resultsHiddenUntilVotedClosedOrAuthor() {
        val a = P.cleanAttach(poll(flags = PollFlags.HIDE_RESULTS))!!
        assertFalse(L.showResults(a, hasVoted = false, closed = false, isAuthor = false))
        assertTrue(L.showResults(a, true, false, false))
        assertTrue(L.showResults(a, false, true, false))
        assertTrue(L.showResults(a, false, false, true))
        assertTrue(L.showResults(P.cleanAttach(poll())!!, false, false, false))
    }

    @Test
    fun shuffleIsStablePerViewerAndAPermutation() {
        val a = P.cleanAttach(poll(flags = PollFlags.SHUFFLE, options = 12))!!
        val o1 = L.displayOrder(a, "msg1", me)
        assertEquals(o1, L.displayOrder(a, "msg1", me))
        assertEquals((0 until 12).toList(), o1.sorted())
        val plain = P.cleanAttach(poll(options = 12))!!
        assertEquals((0 until 12).toList(), L.displayOrder(plain, "msg1", me))
    }

    @Test
    fun remainingTimeRoundsUpIntoUnits() {
        assertEquals(Pair(1L, 'm'), L.remaining(1))
        assertEquals(Pair(30L, 'm'), L.remaining(30 * 60_000L))
        assertEquals(Pair(2L, 'h'), L.remaining(61 * 60_000L + 1))
        assertEquals(Pair(1L, 'd'), L.remaining(24 * 3_600_000L))
        assertEquals(Pair(3L, 'd'), L.remaining(3 * 24 * 3_600_000L))
        assertEquals(1L, L.remaining(-5).first)
    }

    @Test
    fun deadlinePresetsAndMask() {
        assertEquals(0L, L.deadlineAt(0, now))
        assertEquals(now + 3_600_000L, L.deadlineAt(1, now))
        assertEquals(0b1010, L.maskOf(listOf(1, 3)))
    }
}
