package com.example.persianfontkeyboard.dictionary

import android.content.Context
import kotlin.math.abs
import kotlin.math.min

/**
 * استفاده از ماتریس اشتباه حروف در خوانش کتیبه.
 *
 * وقتی کاربر بارها نشان داده که «موتور حرف X را خواند ولی درستش Y بود»، اگر در خوانش بعدی برنده X باشد
 * و Y هم خیلی نزدیک به او امتیاز گرفته باشد، به Y یک پاداش کوچک داده می‌شود. پاداش عمداً کم است
 * (حداکثر ۰.۰۶) و فقط وقتی اعمال می‌شود که فاصلهٔ امتیازها از [MARGIN] کمتر باشد؛ پس فقط
 * تساوی‌های نزدیک را به نفع حرف درست می‌شکند و شکل واقعی نشانه همچنان معیار اصلی است.
 */
object LearningRerank {

    /** ۰ تا این فاصله از برنده = «تساوی نزدیک». */
    const val MARGIN = 0.15f

    /** پاداش به ازای هر بار اشتباه ثبت‌شده، تا سقف [MAX_STEPS] بار. */
    const val STEP = 0.012f
    const val MAX_STEPS = 5

    private const val TTL_MS = 5_000L

    /** اشتباه (خوانده‌شده) ← { درست ← پاداش } برای یک دبیره. */
    fun boostsFor(confs: List<LearningCore.Confusion>, script: String): Map<String, Map<String, Float>> {
        val out = HashMap<String, MutableMap<String, Float>>()
        for (c in confs) {
            if (c.script != script) continue
            out.getOrPut(c.wrong) { HashMap() }[c.right] = STEP * min(c.count, MAX_STEPS)
        }
        return out
    }

    /**
     * امتیازهای تصحیح‌شده (هم‌ترتیب با ورودی). اگر برندهٔ فعلی در ماتریس اشتباه نباشد، همان امتیازها برمی‌گردد.
     */
    fun rerank(texts: List<String>, scores: List<Float>, boosts: Map<String, Map<String, Float>>, margin: Float = MARGIN): List<Float> {
        if (texts.size != scores.size || scores.isEmpty() || boosts.isEmpty()) return scores
        var top = 0
        for (i in scores.indices) if (scores[i] > scores[top]) top = i
        val m = boosts[texts[top]] ?: return scores
        return scores.mapIndexed { i, s ->
            val b = if (i == top) null else m[texts[i]]
            if (b != null && abs(scores[top] - s) <= margin) min(1f, s + b) else s
        }
    }

    @Volatile
    private var cache: Pair<Long, List<LearningCore.Confusion>>? = null

    /** پاداش‌های یک دبیره؛ برای دوربین زنده هر ۵ ثانیه یک‌بار از حافظه خوانده می‌شود. */
    fun boosts(ctx: Context, script: String): Map<String, Map<String, Float>> {
        val now = System.currentTimeMillis()
        var c = cache
        if (c == null || now - c.first > TTL_MS) {
            c = now to LearningCore.parseConf(LearningLog.confusions(ctx))
            cache = c
        }
        return boostsFor(c.second, script)
    }
}
