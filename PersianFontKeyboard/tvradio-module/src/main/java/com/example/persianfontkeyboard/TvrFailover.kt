package com.example.persianfontkeyboard

import android.content.Context

/** منطق خالصِ انتخاب لینک بعدی (با TvrFailoverTest و TvrFailoverHlsTest آزموده می‌شود). */
object TvrFailoverLogic {
    /**
     * اندیس لینکِ بعدی برای امتحان، یا -۱ اگر چیزی نمانده.
     *  • لینکِ فعلی، لینک‌هایی که پیش‌تر در همین نشست امتحان شده‌اند ([tried]) و لینک‌های دارای شکستِ تازه ([failed]) رد می‌شوند
     *    (هر دو مجموعه از کلیدهای [StreamFailLogCodec.keyOf] هستند).
     *  • لینکِ مرده ([TvrHealth.DEAD]) هم رد می‌شود؛ لینکِ سالم ([TvrHealth.OK]) بر نامشخص مقدم است؛ بین هم‌رتبه‌ها اول کم‌شکست‌تر
     *    ([failCounts]: کلید ← تعداد شکستِ ثبت‌شده)، بعد ترتیب فهرست.
     *  • با [preferHls] لینکِ HLS بر غیر HLS مقدم است (حتی اگر نامشخص باشد)، چون ترجمه و دوبلهٔ زنده فقط روی HLS کار می‌کند.
     * [statuses] هم‌اندازهٔ [urls] است (کم‌بود = نامشخص).
     */
    fun pickNext(
        urls: List<String>, current: String, tried: Set<String>, statuses: List<Int>, failed: Set<String>,
        preferHls: Boolean = false, failCounts: Map<String, Int> = emptyMap()
    ): Int {
        val cur = StreamFailLogCodec.keyOf(current)
        var best = -1
        var bestRank = Int.MAX_VALUE
        var bestCount = Int.MAX_VALUE
        for (i in urls.indices) {
            val k = StreamFailLogCodec.keyOf(urls[i])
            if (k == cur || k in tried || k in failed) continue
            val st = statuses.getOrElse(i) { TvrHealth.UNKNOWN }
            if (st == TvrHealth.DEAD) continue
            val health = if (st == TvrHealth.OK) 0 else 1
            val rank = if (preferHls) (if (MovieFormat.isHls(urls[i])) 0 else 2) + health else health
            val cnt = failCounts[k] ?: 0
            if (rank < bestRank || (rank == bestRank && cnt < bestCount)) {
                bestRank = rank
                bestCount = cnt
                best = i
            }
        }
        return best
    }

    /** اندیس بهترین لینک HLSِ غیرمرده (سالم‌ها اول)؛ -۱ اگر نیست. */
    fun firstHls(urls: List<String>, statuses: List<Int>): Int {
        var best = -1
        for (i in urls.indices) {
            if (!MovieFormat.isHls(urls[i])) continue
            val st = statuses.getOrElse(i) { TvrHealth.UNKNOWN }
            if (st == TvrHealth.DEAD) continue
            val bestOk = best >= 0 && statuses.getOrElse(best) { TvrHealth.UNKNOWN } == TvrHealth.OK
            if (best < 0 || (st == TvrHealth.OK && !bestOk)) best = i
        }
        return best
    }

    /**
     * لینکِ شروعِ پخش: اگر [preferred] خودش HLS (و غیرمرده) است همان؛ وگرنه اولین لینک HLSِ غیرمرده؛ اگر HLS نبود همان [preferred].
     */
    fun preferHlsStart(urls: List<String>, statuses: List<Int>, preferred: Int): Int {
        if (preferred !in urls.indices) return preferred
        val st = statuses.getOrElse(preferred) { TvrHealth.UNKNOWN }
        if (MovieFormat.isHls(urls[preferred]) && st != TvrHealth.DEAD) return preferred
        val h = firstHls(urls, statuses)
        return if (h < 0) preferred else h
    }
}

/**
 * «لینک بعدی»: وقتی ترجمهٔ زنده یا پخش روی یک لینک شکست خورد، به‌جای رها کردن کانال، لینک دیگرِ همان کانال را
 * پیشنهاد می‌دهد (سالم‌ها اول؛ با تنظیم «HLS اول» لینک‌های HLS مقدم‌اند). پخش‌کننده باید لینکِ امتحان‌شده را در مجموعهٔ [tried] نگه دارد تا حلقه نشود.
 */
object TvrFailover {

    /**
     * لینک بعدی برای [item] پس از شکست [currentUrl]؛ null اگر لینک دیگری نیست.
     * اول لینک‌های بدون شکستِ تازه؛ اگر هیچ‌کدام نبود، لینک‌های دارای شکستِ قدیمیِ ثبت‌شده هم یک شانس دوباره می‌گیرند
     * (شاید در این فاصله درست شده باشند؛ کم‌شکست‌ترها اول). لینک‌های مرده و امتحان‌شده در این نشست هیچ‌وقت برنمی‌گردند.
     */
    fun next(ctx: Context, item: StreamItem, currentUrl: String, tried: Set<String>): StreamChannel? {
        val vs = item.variants
        if (vs.size < 2) return null
        val urls = vs.map { it.url }
        val failed = StreamFailLog.failedKeys(ctx, urls)
        val statuses = urls.map { TvrHealth.status(ctx, it) }
        val triedKeys = tried.map { StreamFailLogCodec.keyOf(it) }.toSet()
        val prefer = StreamSmartSettings.preferHls(ctx)
        val counts = HashMap<String, Int>()
        for (u in urls) {
            val f = StreamFailLog.get(ctx, u) ?: continue
            counts[StreamFailLogCodec.keyOf(u)] = f.count
        }
        var i = TvrFailoverLogic.pickNext(urls, currentUrl, triedKeys, statuses, failed, prefer, counts)
        if (i < 0 && failed.isNotEmpty()) i = TvrFailoverLogic.pickNext(urls, currentUrl, triedKeys, statuses, emptySet(), prefer, counts)
        return if (i < 0) null else vs[i]
    }

    /** اندیس لینکِ شروع با اعمال «HLS اول» (اگر تنظیم روشن باشد)؛ وگرنه همان [preferred]. */
    fun preferredStart(ctx: Context, item: StreamItem, preferred: Int): Int {
        if (item.variants.size < 2 || !StreamSmartSettings.preferHls(ctx)) return preferred
        val urls = item.variants.map { it.url }
        val statuses = urls.map { TvrHealth.status(ctx, it) }
        return TvrFailoverLogic.preferHlsStart(urls, statuses, preferred)
    }

    /** اندیس یک لینک HLSِ غیرمردهٔ همین کانال که فعلی نیست؛ -۱ اگر نیست. برای پیشنهاد رفتن به لینک دارای ترجمه/دوبله. */
    fun otherHlsIndex(ctx: Context, item: StreamItem, current: Int): Int {
        if (item.variants.size < 2) return -1
        val urls = item.variants.map { it.url }
        val statuses = urls.map { TvrHealth.status(ctx, it) }
        val i = TvrFailoverLogic.firstHls(urls, statuses)
        return if (i == current) -1 else i
    }
}
