package com.example.persianfontkeyboard

import android.content.Context
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * تست سلامت لینک‌های «پخش زنده شبکه‌های تلویزیونی و رادیویی».
 *
 * هر لینک با یک درخواست کوتاه سنجیده می‌شود (فقط چند کیلوبایت اول؛ برای HLS باید با `#EXTM3U` شروع شود).
 * نتیجه برای هر لینک نگه داشته می‌شود تا:
 *  • لینک‌های مرده ته فهرست بروند یا (اگر کاربر بخواهد) کلاً پنهان شوند،
 *  • کانالی که یک لینک سالم‌تر دارد، همان را اول بیاورد.
 *
 * پاسخ‌های ۴۰۱/۴۰۳ (نیازمند ورود یا محدودیت منطقه‌ای) «نامشخص» حساب می‌شوند و کانال را مرده نمی‌کنند.
 * همهٔ توابع شبکه‌ای باید روی نخ پس‌زمینه صدا زده شوند.
 */
object TvrHealth {

    const val UNKNOWN = 0
    const val OK = 1
    const val DEAD = -1

    /** [suspect] = تقریباً هیچ لینکی جواب نداد؛ احتمالاً اینترنت/VPN مشکل دارد، پس نتیجهٔ «مرده» ثبت نشد. */
    class Summary(val tested: Int, val ok: Int, val dead: Int, val unknown: Int, val cancelled: Boolean, val suspect: Boolean = false)

    private const val PREFS = "sat_health"
    private const val FILE = "sat_health.json"

    /** نتیجه‌ها بیش از این مدت قدیمی باشند دوباره سنجیده می‌شوند. */
    private const val FRESH_MS = 6L * 3600_000L

    private val lock = Any()
    // کلید لینک ← [وضعیت، زمان آخرین سنجش، تأخیر میلی‌ثانیه (۰ = نامعلوم)، شکست‌های پشت‌سرهم، زمان آخرین شکستِ شمرده‌شده]
    private var cache: HashMap<String, LongArray>? = null

    /** لینک‌های کنارگذاشته‌شده در آخرین [apply] و کلید کانال‌هایی که لینکشان کنار رفت (برای یافتن جایگزین و گزارش). */
    @Volatile private var droppedCount = 0
    @Volatile private var droppedKeys: Set<String> = emptySet()
    fun lastDroppedLinks(): Int = droppedCount
    fun lastDroppedKeys(): Set<String> = droppedKeys

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun hideDead(ctx: Context): Boolean = prefs(ctx).getBoolean("hide_dead", false)
    fun setHideDead(ctx: Context, v: Boolean) = prefs(ctx).edit().putBoolean("hide_dead", v).apply()

    private fun key(url: String): String = Integer.toHexString(url.hashCode()) + Integer.toHexString(url.length)

    private fun load(ctx: Context): HashMap<String, LongArray> {
        synchronized(lock) {
            cache?.let { return it }
            val m = HashMap<String, LongArray>()
            try {
                val f = File(ctx.applicationContext.filesDir, FILE)
                if (f.isFile) {
                    val o = JSONObject(f.readText())
                    for (k in o.keys()) {
                        val a = o.optJSONArray(k) ?: continue
                        m[k] = longArrayOf(a.optLong(0), a.optLong(1), a.optLong(2), a.optLong(3), a.optLong(4))
                    }
                }
            } catch (_: Throwable) {
            }
            cache = m
            return m
        }
    }

    private fun save(ctx: Context) {
        synchronized(lock) {
            val m = cache ?: return
            try {
                val o = JSONObject()
                for ((k, v) in m) o.put(k, org.json.JSONArray().put(v[0]).put(v[1]).put(v.getOrElse(2) { 0L }).put(v.getOrElse(3) { 0L }).put(v.getOrElse(4) { 0L }))
                File(ctx.applicationContext.filesDir, FILE).writeText(o.toString())
            } catch (_: Throwable) {
            }
        }
    }

    fun status(ctx: Context, url: String): Int = synchronized(lock) { load(ctx)[key(url)]?.get(0)?.toInt() ?: UNKNOWN }

    /** پخش‌کننده بعد از پخش موفق یا خطای قطعی نتیجه را ثبت می‌کند (بدون شبکهٔ اضافه). */
    fun mark(ctx: Context, url: String, status: Int) {
        synchronized(lock) {
            val m = load(ctx)
            val old = m[key(url)]
            put(m, url, status, old?.getOrNull(2) ?: 0L, System.currentTimeMillis(), true)
        }
        save(ctx)
    }

    /** مقدار تازهٔ یک لینک را (با شمارندهٔ شکست پشت‌سرهم) در [m] می‌نویسد. فقط داخل synchronized(lock). */
    private fun put(m: HashMap<String, LongArray>, url: String, status: Int, ms: Long, now: Long, count: Boolean) {
        val k = key(url)
        val old = m[k]
        val (streak, at) = TvrDeadLogic.next(
            old?.getOrNull(0)?.toInt() ?: UNKNOWN, old?.getOrNull(3)?.toInt() ?: 0, old?.getOrNull(4) ?: 0L, status, now, count
        )
        m[k] = longArrayOf(status.toLong(), now, ms, streak.toLong(), at)
    }

    private fun isQuarantined(e: LongArray?, now: Long, threshold: Int): Boolean =
        e != null && e[0].toInt() == DEAD && TvrDeadLogic.isQuarantined(e.getOrElse(3) { 0L }.toInt(), e.getOrElse(4) { 0L }, now, threshold)

    /**
     * کاربر «این لینک خراب است» را زد: لینک بی‌درنگ مرده حساب می‌شود و (اگر «حذف خودکار لینک مرده» روشن باشد)
     * به‌اندازهٔ آستانه شکست می‌گیرد، یعنی تا وقتی کانال جایگزین دارد از فهرست کنار می‌رود.
     */
    fun reportBad(ctx: Context, url: String) {
        val app = ctx.applicationContext
        val now = System.currentTimeMillis()
        val thr = TvrUpdateSettings.deadThreshold(app)
        synchronized(lock) {
            val m = load(app)
            val old = m[key(url)]
            m[key(url)] = longArrayOf(DEAD.toLong(), now, old?.getOrNull(2) ?: 0L, maxOf((old?.getOrNull(3) ?: 0L) + 1L, thr.toLong()), now)
        }
        save(app)
    }

    /** تعداد لینک‌هایی که الان «کنار گذاشته» هستند (آستانهٔ جاری، هنوز در مهلت ۷ روزه). */
    fun quarantinedCount(ctx: Context): Int {
        val app = ctx.applicationContext
        val now = System.currentTimeMillis()
        val thr = TvrUpdateSettings.deadThreshold(app)
        return synchronized(lock) { load(app).values.count { isQuarantined(it, now, thr) } }
    }

    /** همهٔ لینک‌های کنارگذاشته‌شده را به حالت «نامشخص» برمی‌گرداند (دوباره آزموده می‌شوند). تعدادشان برمی‌گردد. */
    fun restoreQuarantined(ctx: Context): Int {
        val app = ctx.applicationContext
        val now = System.currentTimeMillis()
        val thr = TvrUpdateSettings.deadThreshold(app)
        val n = synchronized(lock) {
            val m = load(app)
            val keys = m.filter { isQuarantined(it.value, now, thr) }.keys.toList()
            keys.forEach { m.remove(it) }
            keys.size
        }
        if (n > 0) save(app)
        return n
    }

    fun clear(ctx: Context) {
        synchronized(lock) { cache = HashMap() }
        save(ctx)
    }

    fun testedCount(ctx: Context): Int = synchronized(lock) { load(ctx).size }
    fun deadCount(ctx: Context): Int = synchronized(lock) { load(ctx).values.count { it[0].toInt() == DEAD } }

    /**
     * اعمال نتیجه‌ها روی فهرست کانال‌ها (پیش از دسته‌بندی): لینک سالم اول، مرده آخر؛
     * با «پنهان‌کردن مرده‌ها» لینک‌های مرده حذف می‌شوند.
     */
    fun apply(ctx: Context, channels: List<StreamChannel>): List<StreamChannel> {
        val app = ctx.applicationContext
        val m = synchronized(lock) { HashMap(load(app)) }
        droppedCount = 0
        droppedKeys = emptySet()
        if (m.isEmpty()) return channels
        val hide = hideDead(app)
        fun st(c: StreamChannel) = m[key(c.url)]?.get(0)?.toInt() ?: UNKNOWN
        // حذف خودکار لینک مرده: لینکی که چند بار پشت‌سرهم مرده بود کنار می‌رود، به شرط اینکه همان کانال لینک دیگری
        // (سالم یا هنوز آزمون‌نشده) داشته باشد؛ وگرنه کانال بی‌لینک می‌شد و همان ته فهرست می‌ماند.
        var base = channels
        val thr = TvrUpdateSettings.deadThreshold(app)
        if (TvrUpdateSettings.autoRemoveDead(app) && thr > 0) {
            val now = System.currentTimeMillis()
            val q = channels.map { isQuarantined(m[key(it.url)], now, thr) }
            if (q.any { it }) {
                val keys = channels.map { StreamClassifier.keyOf(it) }
                val drop = TvrDeadLogic.dropIndexes(keys, channels.map { st(it) }, q).toHashSet()
                if (drop.isNotEmpty()) {
                    droppedCount = drop.size
                    droppedKeys = drop.map { keys[it] }.toHashSet()
                    base = channels.filterIndexed { i, _ -> i !in drop }
                }
            }
        }
        val kept = if (hide) base.filter { st(it) != DEAD } else base
        // مرتب‌سازی پایدار: سالم، نامشخص، مرده
        return kept.sortedBy { when (st(it)) { OK -> 0; UNKNOWN -> 1; else -> 2 } }
    }

    /**
     * لینک‌های هر کانال را به ترتیب سلامت می‌چیند (سالم، نامشخص، مرده؛ پایدار). دسته‌بندی کانال‌ها لینک‌ها را بر پایهٔ کیفیت
     * مرتب می‌کند و یک لینک مردهٔ ۱۰۸۰p را جلوتر از لینک سالم ۷۲۰p می‌گذارد؛ این تابع آن را درست می‌کند.
     */
    fun orderByHealth(ctx: Context, items: List<StreamItem>): List<StreamItem> {
        val m = synchronized(lock) { HashMap(load(ctx.applicationContext)) }
        if (m.isEmpty()) return items
        fun rank(c: StreamChannel) = when (m[key(c.url)]?.get(0)?.toInt() ?: UNKNOWN) { OK -> 0; UNKNOWN -> 1; else -> 2 }
        return items.map { item ->
            if (item.variants.size < 2) item else {
                val sorted = item.variants.sortedBy { rank(it) }
                if (sorted.indices.all { sorted[it] === item.variants[it] }) item else item.copy(variants = sorted)
            }
        }
    }

    private fun online(ctx: Context): Boolean = try {
        val cm = ctx.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        cm.activeNetwork != null
    } catch (_: Throwable) { true }

    /** نتیجهٔ یک سنجش: وضعیت + زمانِ رسیدن اولین بایت‌ها (میلی‌ثانیه). */
    private class Probed(val status: Int, val ms: Long)

    /**
     * [withRange] = false: بعضی سرورها به «Range» روی پلی‌لیست ۴۱۶/۴۰۰/۴۰۵ می‌دهند؛ آن‌ها نباید «مرده» حساب شوند،
     * پس یک بار بدون Range دوباره سنجیده می‌شوند. کد ۵xx موقتی است و «نامشخص» می‌ماند.
     * [fast] = true (برای «مسابقهٔ لینک‌ها» هنگام باز کردن کانال): مهلت‌ها کوتاه‌تر است.
     */
    private fun probe(ctx: Context, item: StreamItem, ch: StreamChannel, withRange: Boolean = true, fast: Boolean = false, attempt: Int = 0): Probed {
        if (!online(ctx)) return Probed(UNKNOWN, 0L) // اینترنت قطع است: هیچ کانالی را مرده علامت نزن
        val t0 = System.nanoTime()
        fun ms(): Long = (System.nanoTime() - t0) / 1_000_000L
        return try {
            val client = TvrRepo.http.newBuilder()
                .connectTimeout(if (fast) 3L else 6L, TimeUnit.SECONDS)
                .readTimeout(if (fast) 4L else 8L, TimeUnit.SECONDS)
                .callTimeout(if (fast) 5L else 12L, TimeUnit.SECONDS)
                .build()
            val b = Request.Builder().url(ch.url)
            var ua = false
            for ((k, v) in TvrRepo.headersFor(ctx, item, ch)) {
                if (k.equals("User-Agent", true)) ua = true
                b.header(k, v)
            }
            // تلاش دوم و سوم بعد از ۴۰۱/۴۰۳ (بیشتر کانال‌های ۱۸+ و سرورهای ضدربات): Referer/Origin مرورگرمانند، سپس User-Agent پخش‌کنندهٔ VLC
            val hdrs = TvrProbeHeaders.forAttempt(attempt, ch.url)
            for ((k, v) in hdrs) {
                if (k.equals("User-Agent", true)) { b.header(k, v); ua = true }
                else if (!TvrRepo.headersFor(ctx, item, ch).keys.any { it.equals(k, true) }) b.header(k, v)
            }
            if (!ua) b.header("User-Agent", TvrRepo.DEFAULT_UA)
            // با Range برخی سرورهای ضدربات ۴۰۳ می‌دهند؛ از تلاش دوم به بعد بدون Range می‌خوانیم
            if (withRange && attempt == 0) b.header("Range", "bytes=0-4095")
            client.newCall(b.build()).execute().use { r ->
                val code = r.code
                if ((code == 401 || code == 403) && attempt < TvrProbeHeaders.MAX_ATTEMPT) {
                    // اگر تلاش دوباره هم به خطای شبکه خورد، لینک مرده حساب نمی‌شود (سرور قبلاً جواب ۴۰۱/۴۰۳ داده و زنده است)
                    val q = probe(ctx, item, ch, false, fast, attempt + 1)
                    return if (q.status == DEAD) Probed(UNKNOWN, ms()) else q
                }
                // هنوز ۴۰۱/۴۰۳/۴۲۹: «نامشخص» (نیاز به ورود، منطقهٔ دیگر یا محدودیت نرخ)؛ کانال مرده حساب نمی‌شود
                if (code == 401 || code == 403 || code == 429) return Probed(UNKNOWN, ms())
                if (withRange && attempt == 0 && (code == 416 || code == 400 || code == 405 || code == 406 || code == 501)) {
                    return probe(ctx, item, ch, false, fast, attempt)
                }
                if (code >= 500) return Probed(UNKNOWN, ms())
                if (code !in 200..299) return Probed(DEAD, ms())
                val bytes = ByteArray(2048)
                val n = r.body.byteStream().use { ins ->
                    var t = 0
                    while (t < bytes.size) {
                        val k = ins.read(bytes, t, bytes.size - t)
                        if (k <= 0) break
                        t += k
                    }
                    t
                }
                if (n <= 0) return Probed(DEAD, ms())
                if (MovieFormat.isHls(ch.url)) {
                    val head = String(bytes, 0, n, Charsets.UTF_8).trimStart('\uFEFF', ' ', '\n', '\r')
                    if (head.startsWith("#EXTM3U")) Probed(OK, ms()) else Probed(DEAD, ms())
                } else {
                    Probed(OK, ms())
                }
            }
        } catch (_: java.io.IOException) {
            Probed(DEAD, ms())
        } catch (_: Throwable) {
            Probed(UNKNOWN, ms())
        }
    }

    /**
     * لینک‌های [items] را می‌سنجد (برای هر کانال حداکثر دو لینک اول). [onProgress] با (انجام‌شده، کل) صدا زده می‌شود.
     * لینک‌هایی که کمتر از ۶ ساعت پیش سنجیده شده‌اند دوباره سنجیده نمی‌شوند مگر [force].
     */
    fun check(
        ctx: Context,
        items: List<StreamItem>,
        force: Boolean,
        cancelled: () -> Boolean,
        onProgress: (Int, Int) -> Unit,
        maxVariants: Int = 2
    ): Summary {
        val app = ctx.applicationContext
        val now = System.currentTimeMillis()
        val jobs = ArrayList<Pair<StreamItem, StreamChannel>>()
        val seen = HashSet<String>()
        val m = synchronized(lock) { HashMap(load(app)) }
        for (item in items) for (ch in item.variants.take(maxVariants)) {
            if (!seen.add(ch.url)) continue
            val old = m[key(ch.url)]
            if (!force && old != null && now - old[1] < FRESH_MS) continue
            jobs.add(item to ch)
        }
        val total = jobs.size
        if (total == 0) return Summary(0, 0, 0, 0, false)
        val done = AtomicInteger(0)
        val results = java.util.concurrent.ConcurrentLinkedQueue<Triple<String, Int, Long>>()
        val pool = Executors.newFixedThreadPool(8)
        try {
            val tasks = jobs.map { (item, ch) ->
                Callable {
                    if (cancelled()) return@Callable
                    val pr = probe(app, item, ch)
                    results.add(Triple(ch.url, pr.status, pr.ms))
                    onProgress(done.incrementAndGet(), total)
                }
            }
            pool.invokeAll(tasks)
        } finally {
            pool.shutdown()
        }
        // نتیجه‌ها یک‌جا ثبت می‌شوند: اگر تقریباً همهٔ لینک‌ها مرده درآمدند مشکل از اینترنت/VPN است و «مرده» ثبت نمی‌شود
        val ok = results.count { it.second == OK }
        val dead = results.count { it.second == DEAD }
        val suspect = TvrDeadLogic.networkSuspect(ok, dead)
        val stamp = System.currentTimeMillis()
        synchronized(lock) {
            val hm = load(app)
            for ((url, st, ms) in results) {
                if (st == UNKNOWN || (suspect && st == DEAD)) continue
                put(hm, url, st, ms, stamp, true)
            }
        }
        save(app)
        val unknown = results.size - ok - dead + (if (suspect) dead else 0)
        return Summary(done.get(), ok, if (suspect) 0 else dead, unknown, cancelled(), suspect)
    }

    // ------------------------------------------------------------------ امکانات هوشمند

    /** وضعیت کل کانال ([OK] / [UNKNOWN] / [DEAD]) از روی نتیجهٔ ذخیره‌شدهٔ همهٔ لینک‌هایش؛ بدون شبکه. */
    fun itemState(ctx: Context, item: StreamItem): Int {
        val statuses = synchronized(lock) {
            val m = load(ctx.applicationContext)
            item.variants.map { v -> m[key(v.url)]?.get(0)?.toInt() ?: UNKNOWN }
        }
        return TvrPick.itemState(statuses)
    }

    /**
     * «مسابقهٔ لینک‌ها» هنگام باز کردن کانال: تا [maxLinks] لینک اول هم‌زمان و سریع سنجیده می‌شوند (حداکثر ۶ ثانیه)
     * و اندیس سالم‌ترین/سریع‌ترین لینک برمی‌گردد ([TvrPick.best]). نتیجه در حافظهٔ سلامت هم ثبت می‌شود.
     * باید روی نخ پس‌زمینه صدا زده شود. با کمتر از ۲ لینک همیشه ۰ برمی‌گردد.
     */
    fun raceBest(ctx: Context, item: StreamItem, maxLinks: Int = 4): Int {
        val vs = item.variants.take(maxLinks)
        if (vs.size < 2) return 0
        val app = ctx.applicationContext
        val probes = ArrayList<TvrProbe>()
        val pool = Executors.newFixedThreadPool(vs.size)
        try {
            val tasks = vs.mapIndexed { i, ch ->
                Callable {
                    val r = probe(app, item, ch, true, true)
                    TvrProbe(i, r.status, r.ms, ch.height)
                }
            }
            for (f in pool.invokeAll(tasks, 6, TimeUnit.SECONDS)) {
                if (f.isCancelled) continue
                try { probes.add(f.get()) } catch (_: Throwable) { }
            }
        } catch (_: InterruptedException) {
        } finally {
            pool.shutdownNow()
        }
        val now = System.currentTimeMillis()
        synchronized(lock) {
            val m = load(app)
            // مهلت‌های کوتاهِ «مسابقه» ممکن است لینک کند را مرده ببینند؛ فقط ترتیب عوض می‌شود و شکستی شمرده نمی‌شود
            for (p in probes) if (p.status != UNKNOWN) put(m, vs[p.index].url, p.status, p.latencyMs, now, false)
        }
        save(app)
        return TvrPick.best(probes, 0).coerceIn(0, vs.lastIndex)
    }

    /**
     * بهترین لینک میان لینک‌های [indices] از [item] (هم‌زمان و سریع آزموده می‌شوند)؛ اندیس در [item].variants برمی‌گردد،
     * یا ‎-۱ اگر هیچ‌کدام جواب نداد. لینک سالم بر «نامشخص» (مثلاً نیازمند ورود) مقدم است. نخ پس‌زمینه.
     */
    fun raceAmong(ctx: Context, item: StreamItem, indices: List<Int>): Int {
        val vs = indices.filter { it in item.variants.indices }.distinct()
        if (vs.isEmpty()) return -1
        val app = ctx.applicationContext
        val probes = ArrayList<TvrProbe>()
        val pool = Executors.newFixedThreadPool(vs.size.coerceAtMost(6))
        try {
            val tasks = vs.mapIndexed { pos, i ->
                Callable {
                    val ch = item.variants[i]
                    val r = probe(app, item, ch, true, true)
                    TvrProbe(pos, r.status, r.ms, ch.height)
                }
            }
            for (f in pool.invokeAll(tasks, 8, TimeUnit.SECONDS)) {
                if (f.isCancelled) continue
                try { probes.add(f.get()) } catch (_: Throwable) { }
            }
        } catch (_: InterruptedException) {
        } finally {
            pool.shutdownNow()
        }
        val now = System.currentTimeMillis()
        synchronized(lock) {
            val m = load(app)
            for (p in probes) if (p.status != UNKNOWN) put(m, item.variants[vs[p.index]].url, p.status, p.latencyMs, now, false)
        }
        save(app)
        val pos = TvrPick.best(probes, -1)
        return if (pos in vs.indices) vs[pos] else -1
    }

    /**
     * «کانال‌های سالم من»: لینک‌های [items] (علاقه‌مندی‌ها؛ تا سه لینک اول هر کانال) را بی‌صدا و بدون توجه به تازگی
     * نتیجهٔ قبلی می‌سنجد. بعد از آن [itemState] برای نشان ⚠ و [TvrHealthyList] برای فهرست سالم خوانده می‌شود.
     */
    fun checkQuiet(ctx: Context, items: List<StreamItem>, cancelled: () -> Boolean): Summary =
        check(ctx, items, true, cancelled, { _, _ -> }, 3)
}


/**
 * سرآیندهای تلاش‌های پشت‌سرهم برای سنجش لینکی که ۴۰۱/۴۰۳ می‌دهد (بدون وابستگی به اندروید؛ با TvrProbeHeadersTest آزموده می‌شود).
 *  • تلاش ۰: همان سرآیندهای عادی؛
 *  • تلاش ۱: Referer و Origin از خود سرور لینک (مثل مرورگر)؛
 *  • تلاش ۲: User-Agent پخش‌کنندهٔ VLC + همان Referer.
 */
object TvrProbeHeaders {
    const val MAX_ATTEMPT = 2
    const val VLC_UA = "VLC/3.0.20 LibVLC/3.0.20"

    /** «https://host:port» لینک، یا خالی اگر خوانده نشد. */
    fun originOf(url: String): String {
        val i = url.indexOf("://")
        if (i < 0) return ""
        val rest = url.substring(i + 3)
        val end = rest.indexOfAny(charArrayOf('/', '?', '#')).let { if (it < 0) rest.length else it }
        val host = rest.substring(0, end).substringAfter('@')
        return if (host.isEmpty()) "" else url.substring(0, i + 3) + host
    }

    fun forAttempt(attempt: Int, url: String): Map<String, String> {
        if (attempt <= 0) return emptyMap()
        val origin = originOf(url)
        val out = LinkedHashMap<String, String>()
        if (origin.isNotEmpty()) {
            out["Referer"] = "$origin/"
            out["Origin"] = origin
        }
        if (attempt >= 2) out["User-Agent"] = VLC_UA
        return out
    }
}
