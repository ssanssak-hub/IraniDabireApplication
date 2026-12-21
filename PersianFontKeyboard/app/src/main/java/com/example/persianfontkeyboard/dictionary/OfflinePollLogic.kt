package com.example.persianfontkeyboard.dictionary

/**
 * منطق خالص (بدون اندروید) نظرسنجی تالار: شمارش، مهلت، آزمون، ترتیب تصادفی و اعتبارسنجی رأی.
 * جدا شده تا با آزمون واحد بررسی شود.
 */
object OfflinePollLogic {

    class Tally(
        /** تعداد رأی هر گزینه */
        val counts: IntArray,
        /** تعداد رأی‌دهنده‌ها (هر نفر یک بار، حتی در چندگزینه‌ای) */
        val voters: Int,
        /** رأی‌دهنده ← گزینه‌هایش */
        val byVoter: Map<String, List<Int>>
    )

    /** مهلت‌های آماده؛ شمارهٔ ۰ = بدون مهلت. */
    val DEADLINE_HOURS: List<Int> = listOf(0, 1, 6, 24, 72, 168)

    /** زمان پایان برای یکی از [DEADLINE_HOURS]؛ ۰ = بی‌مهلت. */
    fun deadlineAt(hours: Int, now: Long): Long = if (hours <= 0) 0L else now + hours * 3_600_000L

    /** نظرسنجی بسته است: یا فرستنده بسته یا مهلت گذشته. */
    fun isClosed(a: OfflineAttach, closedAt: Long?, now: Long): Boolean =
        closedAt != null || (a.deadline > 0 && now >= a.deadline)

    /** رأی‌هایی که زمانشان از این لحظه دیرتر است شمرده نمی‌شوند. */
    fun cutoff(a: OfflineAttach, closedAt: Long?): Long {
        var c = Long.MAX_VALUE
        if (a.deadline > 0) c = minOf(c, a.deadline)
        if (closedAt != null) c = minOf(c, closedAt)
        return c
    }

    /** یک رأی را درست‌شده برمی‌گرداند: بی‌تکرار، مرتب، فقط گزینه‌های موجود، و با رعایت تک‌گزینه‌ای/سقف تعداد. */
    fun sanitizeChoice(a: OfflineAttach, picked: List<Int>): List<Int> {
        val ok = picked.filter { it in a.items.indices }.distinct().sorted()
        if (!a.multiChoice) return ok.take(1)
        val cap = a.maxChoices
        return if (cap in 1 until ok.size) ok.take(cap) else ok
    }

    fun tally(a: OfflineAttach, votes: List<OfflineState>, cutoff: Long): Tally {
        val counts = IntArray(a.items.size)
        val by = LinkedHashMap<String, List<Int>>()
        for (v in votes) {
            if (v.kind != "p" || v.value.isEmpty() || v.ts > cutoff) continue
            val choice = sanitizeChoice(a, v.value.split(',').mapNotNull { it.toIntOrNull() })
            if (choice.isEmpty()) continue
            by[v.slot] = choice
            for (i in choice) counts[i]++
        }
        return Tally(counts, by.size, by)
    }

    fun percent(n: Int, base: Int): Int = if (base <= 0) 0 else n * 100 / base

    fun correctSet(a: OfflineAttach): Set<Int> =
        if (!a.isQuiz) emptySet() else a.items.indices.filter { (a.correctMask shr it) and 1 == 1 }.toSet()

    /** پاسخ آزمون درست است: دقیقاً همهٔ گزینه‌های درست و هیچ نادرستی. */
    fun isCorrectAnswer(a: OfflineAttach, picked: List<Int>): Boolean {
        val c = correctSet(a)
        return c.isNotEmpty() && picked.toSet() == c
    }

    /** چند نفر آزمون را کاملاً درست جواب داده‌اند. */
    fun correctVoters(a: OfflineAttach, t: Tally): Int = t.byVoter.values.count { isCorrectAnswer(a, it) }

    /** اجازهٔ تغییر یا پس‌گرفتن رأی. */
    fun canChangeVote(a: OfflineAttach, hasVoted: Boolean): Boolean = !hasVoted || !(a.voteLocked || a.isQuiz)

    /** نتیجه دیده شود؟ نویسنده همیشه می‌بیند. */
    fun showResults(a: OfflineAttach, hasVoted: Boolean, closed: Boolean, isAuthor: Boolean): Boolean =
        !a.hideUntilVoted || hasVoted || closed || isAuthor

    /**
     * ترتیب نمایش گزینه‌ها (شمارهٔ اصلی‌ها). بدون تصادفی‌سازی همان ترتیب اصلی؛ وگرنه برای هر (پیام، بیننده)
     * یک ترتیب ثابت که با هر بار رسم دوباره عوض نمی‌شود.
     */
    fun displayOrder(a: OfflineAttach, msgId: String, viewerId: String): List<Int> {
        val order = a.items.indices.toMutableList()
        if (!a.shuffled || order.size < 2) return order
        val rnd = java.util.Random((msgId + "|" + viewerId).hashCode().toLong() * 1_000_003L + 17L)
        for (i in order.size - 1 downTo 1) {
            val j = rnd.nextInt(i + 1)
            val t = order[i]; order[i] = order[j]; order[j] = t
        }
        return order
    }

    /** زمان باقی‌مانده به (عدد، واحد) با واحد 'm' دقیقه، 'h' ساعت یا 'd' روز؛ گرد به بالا. */
    fun remaining(ms: Long): Pair<Long, Char> {
        val left = ms.coerceAtLeast(0L)
        val min = (left + 59_999L) / 60_000L
        return when {
            min < 60 -> Pair(maxOf(min, 1L), 'm')
            min < 60 * 24 -> Pair((min + 59) / 60, 'h')
            else -> Pair((min + 60 * 24 - 1) / (60 * 24), 'd')
        }
    }

    /** بیت‌ماسک گزینه‌های درست از فهرست شماره‌ها. */
    fun maskOf(indices: Collection<Int>): Int = indices.fold(0) { m, i -> if (i in 0..30) m or (1 shl i) else m }
}
