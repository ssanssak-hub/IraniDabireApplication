package com.example.persianfontkeyboard.dictionary

import kotlin.math.abs
import kotlin.math.min

/**
 * هستهٔ خالص (بدون اندروید) داشبورد یادگیری: رشتهٔ روزهای پیاپی، آمار هر بخش، روند اطمینان خوانش،
 * ماتریس اشتباه حروف و پیشنهادهای هوشمند. همه تست‌پذیرند؛ ذخیره و نمایش در [LearningLog] و [LearningDashboard] است.
 */
object LearningCore {

    const val DAY_MS = 86_400_000L

    /** اطمینان خوانشی که کمتر از این باشد «پایین» به حساب می‌آید (هم‌خوان با ScanStats.LOW_CONFIDENCE). */
    const val LOW_CONF = 0.6f

    /** یک رویداد یادگیری: جلسهٔ اسکن (S) یا اصلاح کاربر (C). conf = ‎-1 یعنی اطمینان نامعلوم (مثل AR). */
    class Event(
        val ts: Long,
        val kind: String,
        val feature: String,
        val script: String,
        val hash: Int,
        val signs: Int,
        val conf: Float,
        val low: Int
    ) {
        companion object {
            const val SESSION = "S"
            const val CORRECTION = "C"
        }
    }

    // ───────────── روزها و رشته ─────────────

    fun dayIndex(ts: Long, tzOffsetMs: Long): Long = Math.floorDiv(ts + tzOffsetMs, DAY_MS)

    fun activeDays(events: List<Event>, tzOffsetMs: Long): Set<Long> =
        events.map { dayIndex(it.ts, tzOffsetMs) }.toSet()

    /** روزهای پیاپیِ فعال که به امروز (یا دیروز، اگر امروز هنوز فعالیتی نیست) ختم می‌شوند. */
    fun streak(days: Set<Long>, today: Long): Int {
        var d = if (today in days) today else today - 1
        var n = 0
        while (d in days) {
            n++
            d--
        }
        return n
    }

    /** هفت روز اخیر (قدیمی‌ترین سمت چپ): █ = فعال، ░ = بی‌فعالیت. */
    fun weekBars(days: Set<Long>, today: Long): String =
        (6 downTo 0).joinToString("") { if ((today - it) in days) "█" else "░" }

    // ───────────── آمار هر بخش ─────────────

    class FeatureStat(
        val feature: String,
        val sessions: Int,
        val signs: Int,
        /** میانگین اطمینان خوانش (وزن‌دار با شمار نشانه)؛ null اگر هیچ جلسه‌ای اطمینان نداشت. */
        val avgConf: Float?,
        val corrections: Int
    ) {
        val correctionRate: Float get() = if (signs <= 0) 0f else min(1f, corrections.toFloat() / signs)
    }

    fun byFeature(events: List<Event>): List<FeatureStat> =
        events.groupBy { it.feature }.map { (f, list) ->
            val sessions = list.filter { it.kind == Event.SESSION }
            val rated = sessions.filter { it.conf >= 0f && it.signs > 0 }
            val w = rated.sumOf { it.signs }
            val avg = if (w == 0) null else (rated.sumOf { it.conf.toDouble() * it.signs } / w).toFloat()
            FeatureStat(f, sessions.size, sessions.sumOf { it.signs }, avg, list.count { it.kind == Event.CORRECTION })
        }.sortedByDescending { it.sessions }

    /**
     * روند اطمینان خوانش: میانگین نیمهٔ دوم منهای نیمهٔ اول جلسه‌ها (رویدادها به ترتیب زمان).
     * مثبت = بهتر شده. اگر کمتر از ۴ جلسهٔ دارای اطمینان باشد null.
     */
    fun confidenceTrend(events: List<Event>): Float? {
        val v = events.filter { it.kind == Event.SESSION && it.conf >= 0f }.map { it.conf.toDouble() }
        if (v.size < 4) return null
        val h = v.size / 2
        return (v.drop(h).average() - v.take(h).average()).toFloat()
    }

    // ───────────── ماتریس اشتباه حروف ─────────────

    class Confusion(val script: String, val wrong: String, val right: String, val count: Int)

    private const val SEP = '\u0001'

    fun confKey(script: String, wrong: String, right: String) = "$script$SEP$wrong$SEP$right"

    /** نقشهٔ ذخیره‌شده ← فهرست مرتب (پراشتباه‌ترین اول). کلید خراب نادیده گرفته می‌شود. */
    fun parseConf(map: Map<String, Int>): List<Confusion> =
        map.mapNotNull { (k, n) ->
            val p = k.split(SEP)
            if (p.size != 3 || n <= 0 || p[1].isEmpty() || p[2].isEmpty()) null else Confusion(p[0], p[1], p[2], n)
        }.sortedWith(compareByDescending<Confusion> { it.count }.thenBy { it.script }.thenBy { it.wrong })

    /** فقط پراشتباه‌ترین‌ها را نگه می‌دارد تا حافظه بزرگ نشود. */
    fun trimConf(map: MutableMap<String, Int>, max: Int) {
        if (map.size <= max) return
        val keep = map.entries.sortedByDescending { it.value }.take(max).map { it.key to it.value }
        map.clear()
        for ((k, v) in keep) map[k] = v
    }

    /**
     * جفت‌کنندهٔ «اشتباه ← درست». وقتی کاربر نشانه‌ای را رد می‌کند (unlearn) و نشانهٔ درست را می‌پذیرد (learn)،
     * اگر این دو در یک پنجرهٔ کوتاه و برای یک دبیره بیایند، یک «اشتباه» ثبت می‌شود. ترتیب آمدن مهم نیست.
     * (تأییدِ ساده بدون رد کردن هیچ اشتباهی ثبت نمی‌کند.)
     */
    class PairTracker(private val windowMs: Long = 15_000L) {
        private class Mark(val script: String, val text: String, val ts: Long)

        private var wrong: Mark? = null
        private var right: Mark? = null

        @Synchronized
        fun onUnlearn(script: String, text: String, now: Long): Pair<String, String>? {
            wrong = Mark(script, text, now)
            return tryPair()
        }

        @Synchronized
        fun onLearn(script: String, text: String, now: Long): Pair<String, String>? {
            right = Mark(script, text, now)
            return tryPair()
        }

        private fun tryPair(): Pair<String, String>? {
            val w = wrong ?: return null
            val r = right ?: return null
            if (w.script != r.script || w.text == r.text || abs(w.ts - r.ts) > windowMs) return null
            wrong = null
            right = null
            return w.text to r.text
        }
    }

    // ───────────── پیشنهادهای هوشمند ─────────────

    enum class Tip { START, STREAK_RISK, REVIEW_DUE, LOW_CONFIDENCE, MANY_CORRECTIONS, CONFUSION, KEEP_GOING }

    fun tips(
        streak: Int,
        activeToday: Boolean,
        dueReviews: Int,
        stats: List<FeatureStat>,
        confusionCount: Int,
        totalEvents: Int,
        max: Int = 3
    ): List<Tip> {
        if (totalEvents == 0) return listOf(Tip.START)
        val out = ArrayList<Tip>()
        if (streak > 0 && !activeToday) out.add(Tip.STREAK_RISK)
        if (dueReviews > 0) out.add(Tip.REVIEW_DUE)
        val confs = stats.mapNotNull { it.avgConf }
        if (confs.isNotEmpty() && confs.average() < LOW_CONF) out.add(Tip.LOW_CONFIDENCE)
        val signs = stats.sumOf { it.signs }
        if (signs >= 10 && stats.sumOf { it.corrections }.toFloat() / signs > 0.25f) out.add(Tip.MANY_CORRECTIONS)
        if (confusionCount >= 3) out.add(Tip.CONFUSION)
        if (out.isEmpty()) out.add(Tip.KEEP_GOING)
        return out.take(max)
    }
}
