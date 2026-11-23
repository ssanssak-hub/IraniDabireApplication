package com.example.persianfontkeyboard.dictionary.vr

import java.util.Random

/**
 * بازی «لوح درست را پیدا کن»: هر دور یک ترجمه نشان داده می‌شود و بازیکن باید لوحِ آن واژه را انتخاب کند.
 * منطق خالص (بدون اندروید)؛ نمایش و صدا کار [VrHallContent] است.
 */
class VrGame(candidates: List<Int>, rounds: Int = 5, rnd: Random = Random()) {

    class Outcome(val correct: Boolean, val points: Int, val finished: Boolean)

    private val order: List<Int> = candidates.distinct().shuffled(rnd).take(rounds)
    private var roundStart = 0L

    val totalRounds: Int get() = order.size
    var round = 0
        private set
    var score = 0
        private set
    /** اشتباه‌های همین دور. */
    var mistakes = 0
        private set
    var totalMistakes = 0
        private set
    var finished = false
        private set

    /** شمارهٔ لوحِ هدفِ دور فعلی، یا −۱ بعد از پایان. */
    val target: Int get() = if (finished || round >= order.size) -1 else order[round]

    /** بعد از دو اشتباه، لوح درست با هالهٔ چشمک‌زن نشان داده می‌شود. */
    val needsHint: Boolean get() = mistakes >= 2

    fun start(nowMs: Long) { roundStart = nowMs }

    fun answer(slot: Int, nowMs: Long): Outcome {
        if (finished || order.isEmpty()) return Outcome(false, 0, true)
        if (slot != target) {
            mistakes++
            totalMistakes++
            return Outcome(false, 0, false)
        }
        val secs = ((nowMs - roundStart) / 1000f).coerceAtLeast(0f)
        val bonus = (50f - secs * 2f).coerceAtLeast(0f).toInt()
        val pts = (100 + bonus - 20 * mistakes).coerceAtLeast(20)
        score += pts
        round++
        mistakes = 0
        roundStart = nowMs
        if (round >= order.size) finished = true
        return Outcome(true, pts, finished)
    }
}
