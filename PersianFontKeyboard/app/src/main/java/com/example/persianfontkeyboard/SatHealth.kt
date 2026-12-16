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
 * تست سلامت لینک‌های «تماشای آنلاین شبکه‌های ماهواره‌ای».
 *
 * هر لینک با یک درخواست کوتاه سنجیده می‌شود (فقط چند کیلوبایت اول؛ برای HLS باید با `#EXTM3U` شروع شود).
 * نتیجه برای هر لینک نگه داشته می‌شود تا:
 *  • لینک‌های مرده ته فهرست بروند یا (اگر کاربر بخواهد) کلاً پنهان شوند،
 *  • کانالی که یک لینک سالم‌تر دارد، همان را اول بیاورد.
 *
 * پاسخ‌های ۴۰۱/۴۰۳ (نیازمند ورود یا محدودیت منطقه‌ای) «نامشخص» حساب می‌شوند و کانال را مرده نمی‌کنند.
 * همهٔ توابع شبکه‌ای باید روی نخ پس‌زمینه صدا زده شوند.
 */
object SatHealth {

    const val UNKNOWN = 0
    const val OK = 1
    const val DEAD = -1

    class Summary(val tested: Int, val ok: Int, val dead: Int, val unknown: Int, val cancelled: Boolean)

    private const val PREFS = "sat_health"
    private const val FILE = "sat_health.json"

    /** نتیجه‌ها بیش از این مدت قدیمی باشند دوباره سنجیده می‌شوند. */
    private const val FRESH_MS = 6L * 3600_000L

    private val lock = Any()
    private var cache: HashMap<String, LongArray>? = null // کلید لینک ← [وضعیت، زمان، تأخیر میلی‌ثانیه (۰ = نامعلوم)]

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
                        m[k] = longArrayOf(a.optLong(0), a.optLong(1), a.optLong(2))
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
                for ((k, v) in m) o.put(k, org.json.JSONArray().put(v[0]).put(v[1]).put(v.getOrElse(2) { 0L }))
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
            m[key(url)] = longArrayOf(status.toLong(), System.currentTimeMillis(), old?.getOrNull(2) ?: 0L)
        }
        save(ctx)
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
    fun apply(ctx: Context, channels: List<SatChannel>): List<SatChannel> {
        val m = synchronized(lock) { HashMap(load(ctx)) }
        if (m.isEmpty()) return channels
        val hide = hideDead(ctx)
        fun st(c: SatChannel) = m[key(c.url)]?.get(0)?.toInt() ?: UNKNOWN
        val kept = if (hide) channels.filter { st(it) != DEAD } else channels
        // مرتب‌سازی پایدار: سالم، نامشخص، مرده
        return kept.sortedBy { when (st(it)) { OK -> 0; UNKNOWN -> 1; else -> 2 } }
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
    private fun probe(ctx: Context, item: SatItem, ch: SatChannel, withRange: Boolean = true, fast: Boolean = false): Probed {
        if (!online(ctx)) return Probed(UNKNOWN, 0L) // اینترنت قطع است: هیچ کانالی را مرده علامت نزن
        val t0 = System.nanoTime()
        fun ms(): Long = (System.nanoTime() - t0) / 1_000_000L
        return try {
            val client = SatRepo.http.newBuilder()
                .connectTimeout(if (fast) 3L else 6L, TimeUnit.SECONDS)
                .readTimeout(if (fast) 4L else 8L, TimeUnit.SECONDS)
                .callTimeout(if (fast) 5L else 12L, TimeUnit.SECONDS)
                .build()
            val b = Request.Builder().url(ch.url)
            var ua = false
            for ((k, v) in SatRepo.headersFor(ctx, item, ch)) {
                if (k.equals("User-Agent", true)) ua = true
                b.header(k, v)
            }
            if (!ua) b.header("User-Agent", SatRepo.DEFAULT_UA)
            if (withRange) b.header("Range", "bytes=0-4095")
            client.newCall(b.build()).execute().use { r ->
                val code = r.code
                if (code == 401 || code == 403 || code == 429) return Probed(UNKNOWN, ms())
                if (withRange && (code == 416 || code == 400 || code == 405 || code == 406 || code == 501)) {
                    return probe(ctx, item, ch, false, fast)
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
        items: List<SatItem>,
        force: Boolean,
        cancelled: () -> Boolean,
        onProgress: (Int, Int) -> Unit,
        maxVariants: Int = 2
    ): Summary {
        val app = ctx.applicationContext
        val now = System.currentTimeMillis()
        val jobs = ArrayList<Pair<SatItem, SatChannel>>()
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
        val ok = AtomicInteger(0)
        val dead = AtomicInteger(0)
        val unk = AtomicInteger(0)
        val pool = Executors.newFixedThreadPool(8)
        try {
            val tasks = jobs.map { (item, ch) ->
                Callable {
                    if (cancelled()) return@Callable
                    val pr = probe(app, item, ch)
                    val s = pr.status
                    when (s) { OK -> ok.incrementAndGet(); DEAD -> dead.incrementAndGet(); else -> unk.incrementAndGet() }
                    if (s != UNKNOWN) synchronized(lock) { load(app)[key(ch.url)] = longArrayOf(s.toLong(), System.currentTimeMillis(), pr.ms) }
                    onProgress(done.incrementAndGet(), total)
                }
            }
            pool.invokeAll(tasks)
        } finally {
            pool.shutdown()
        }
        save(app)
        return Summary(done.get(), ok.get(), dead.get(), unk.get(), cancelled())
    }

    // ------------------------------------------------------------------ امکانات هوشمند

    /** وضعیت کل کانال ([OK] / [UNKNOWN] / [DEAD]) از روی نتیجهٔ ذخیره‌شدهٔ همهٔ لینک‌هایش؛ بدون شبکه. */
    fun itemState(ctx: Context, item: SatItem): Int {
        val statuses = synchronized(lock) {
            val m = load(ctx.applicationContext)
            item.variants.map { v -> m[key(v.url)]?.get(0)?.toInt() ?: UNKNOWN }
        }
        return SatPick.itemState(statuses)
    }

    /**
     * «مسابقهٔ لینک‌ها» هنگام باز کردن کانال: تا [maxLinks] لینک اول هم‌زمان و سریع سنجیده می‌شوند (حداکثر ۶ ثانیه)
     * و اندیس سالم‌ترین/سریع‌ترین لینک برمی‌گردد ([SatPick.best]). نتیجه در حافظهٔ سلامت هم ثبت می‌شود.
     * باید روی نخ پس‌زمینه صدا زده شود. با کمتر از ۲ لینک همیشه ۰ برمی‌گردد.
     */
    fun raceBest(ctx: Context, item: SatItem, maxLinks: Int = 4): Int {
        val vs = item.variants.take(maxLinks)
        if (vs.size < 2) return 0
        val app = ctx.applicationContext
        val probes = ArrayList<SatProbe>()
        val pool = Executors.newFixedThreadPool(vs.size)
        try {
            val tasks = vs.mapIndexed { i, ch ->
                Callable {
                    val r = probe(app, item, ch, true, true)
                    SatProbe(i, r.status, r.ms, ch.height)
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
            for (p in probes) if (p.status != UNKNOWN) m[key(vs[p.index].url)] = longArrayOf(p.status.toLong(), now, p.latencyMs)
        }
        save(app)
        return SatPick.best(probes, 0).coerceIn(0, vs.lastIndex)
    }

    /**
     * «کانال‌های سالم من»: لینک‌های [items] (علاقه‌مندی‌ها؛ تا سه لینک اول هر کانال) را بی‌صدا و بدون توجه به تازگی
     * نتیجهٔ قبلی می‌سنجد. بعد از آن [itemState] برای نشان ⚠ و [SatHealthyList] برای فهرست سالم خوانده می‌شود.
     */
    fun checkQuiet(ctx: Context, items: List<SatItem>, cancelled: () -> Boolean): Summary =
        check(ctx, items, true, cancelled, { _, _ -> }, 3)
}
