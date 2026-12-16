package com.example.persianfontkeyboard

import android.content.Context

/** منطق خالصِ انتخاب لینک بعدی (با SatFailoverTest آزموده می‌شود). */
object SatFailoverLogic {
    /**
     * اندیس لینکِ بعدی برای امتحان، یا -۱ اگر چیزی نمانده.
     *  • لینکِ فعلی، لینک‌هایی که پیش‌تر در همین نشست امتحان شده‌اند ([tried]) و لینک‌های دارای شکستِ تازه ([failed]) رد می‌شوند
     *    (هر دو مجموعه از کلیدهای [SatFailLogCodec.keyOf] هستند).
     *  • لینکِ مرده ([SatHealth.DEAD]) هم رد می‌شود؛ لینکِ سالم ([SatHealth.OK]) بر نامشخص مقدم است؛ بین هم‌رتبه‌ها ترتیب فهرست.
     * [statuses] هم‌اندازهٔ [urls] است (کم‌بود = نامشخص).
     */
    fun pickNext(urls: List<String>, current: String, tried: Set<String>, statuses: List<Int>, failed: Set<String>): Int {
        val cur = SatFailLogCodec.keyOf(current)
        var best = -1
        var bestRank = Int.MAX_VALUE
        for (i in urls.indices) {
            val k = SatFailLogCodec.keyOf(urls[i])
            if (k == cur || k in tried || k in failed) continue
            val st = statuses.getOrElse(i) { SatHealth.UNKNOWN }
            if (st == SatHealth.DEAD) continue
            val rank = if (st == SatHealth.OK) 0 else 1
            if (rank < bestRank) {
                bestRank = rank
                best = i
            }
        }
        return best
    }
}

/**
 * «لینک بعدی»: وقتی ترجمهٔ زنده یا پخش روی یک لینک شکست خورد، به‌جای رها کردن کانال، لینک دیگرِ همان کانال را
 * پیشنهاد می‌دهد (سالم‌ها اول). پخش‌کننده باید لینکِ امتحان‌شده را در مجموعهٔ [tried] نگه دارد تا حلقه نشود.
 */
object SatFailover {

    /**
     * لینک بعدی برای [item] پس از شکست [currentUrl]؛ null اگر لینک دیگری نیست.
     * اول لینک‌های بدون شکستِ تازه؛ اگر هیچ‌کدام نبود، لینک‌های دارای شکستِ قدیمیِ ثبت‌شده هم یک شانس دوباره می‌گیرند
     * (شاید در این فاصله درست شده باشند). لینک‌های مرده و امتحان‌شده در این نشست هیچ‌وقت برنمی‌گردند.
     */
    fun next(ctx: Context, item: SatItem, currentUrl: String, tried: Set<String>): SatChannel? {
        val vs = item.variants
        if (vs.size < 2) return null
        val urls = vs.map { it.url }
        val failed = SatFailLog.failedKeys(ctx, urls)
        val statuses = urls.map { SatHealth.status(ctx, it) }
        val triedKeys = tried.map { SatFailLogCodec.keyOf(it) }.toSet()
        var i = SatFailoverLogic.pickNext(urls, currentUrl, triedKeys, statuses, failed)
        if (i < 0 && failed.isNotEmpty()) i = SatFailoverLogic.pickNext(urls, currentUrl, triedKeys, statuses, emptySet())
        return if (i < 0) null else vs[i]
    }
}
