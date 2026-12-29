package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.tvradio.TvRadioModule

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.util.LruCache
import android.widget.ImageView
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Collections
import java.util.Date
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** فهرست کلیدهای کانال‌هایی که پخش‌کننده برای پرش بین کانال‌ها (کانال بعدی/قبلی) می‌بیند. */
object TvrSession {
    @Volatile var queue: List<String> = emptyList()
}

/**
 * دریافت، کش و ادغام فهرست‌های کانال برای «پخش زنده شبکه‌های تلویزیونی و رادیویی».
 * تمام توابع شبکه‌ای این شیء باید از نخ پس‌زمینه صدا زده شوند.
 */
object TvrRepo {
    const val DEFAULT_UA = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"

    val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    class Loaded(
        val items: List<StreamItem>,
        val errors: List<String>,
        val skipped: Int,
        val fromNetwork: Boolean,
        /** تعداد لینک‌های تازه‌ای که نسبت به فهرست قبلی پیدا شد */
        val added: Int = 0,
        /** تعداد لینک‌هایی که دیگر در منبع‌ها نیستند (منقضی/حذف‌شده) */
        val removed: Int = 0,
        /** تعداد لینک‌هایی که جمع‌آوری خودکار از گیت‌هاب/هاگینگ‌فیس به فهرست اضافه کرد */
        val discovered: Int = 0,
        /** آمار هر منبع (چند لینک داد، خطا داشت یا نه) برای «گزارش به‌روزرسانی» */
        val sources: List<TvrSourceStat> = emptyList(),
        /** تعداد لینک‌های یکتای جمع‌شده از همهٔ منبع‌ها (پیش از کنار گذاشتن لینک‌های مرده) */
        val totalLinks: Int = 0
    )

    private class Fetched(
        val title: String,
        val channels: List<StreamChannel>,
        val skipped: Int,
        val error: String?,
        val fromNetwork: Boolean
    )

    @Volatile var current: List<StreamItem> = emptyList()
        private set
    @Volatile private var lastForce = 0L
    @Volatile private var index: Map<String, StreamItem> = emptyMap()

    /** همهٔ کانال‌های جمع‌شدهٔ آخرین بارگذاری (پیش از دسته‌بندی)؛ برای [rebuild] بدون شبکه. */
    @Volatile private var flat: List<StreamChannel> = emptyList()

    /** هم‌زمانیِ دو بارگذاری (مثلاً کارگر پس‌زمینه و صفحه) یک‌دیگر را خراب نکنند. */
    private val loadLock = Any()

    fun find(key: String): StreamItem? = index[key]

    private fun cacheDir(ctx: Context): File = File(ctx.cacheDir, "satellite_tv").apply { mkdirs() }
    private fun localDir(ctx: Context): File = File(ctx.filesDir, "satellite_tv_local").apply { mkdirs() }

    /** فایل M3U واردشده از گوشی را در حافظهٔ خصوصی برنامه کپی می‌کند و مسیرش را برمی‌گرداند. */
    fun saveLocalPlaylist(ctx: Context, id: String, text: String): String {
        val f = File(localDir(ctx), "$id.m3u")
        f.writeText(text)
        return f.absolutePath
    }

    // ------------------------------------------------------------------ بارگذاری

    fun load(ctx: Context, force: Boolean): Loaded = synchronized(loadLock) { loadLocked(ctx, force) }

    private fun loadLocked(ctx: Context, force: Boolean): Loaded {
        val app = ctx.applicationContext
        val enabled = TvrStore.enabledIds(app)
        val accounts = TvrStore.accounts(app).filter { it.id in enabled }
        val adultOn = TvrParental.adultEnabled(app)
        // منبع‌های ۱۸+ تا وقتی بزرگسال حالت ۱۸+ را (با رمز) روشن نکرده دانلود نمی‌شوند؛ با روشن بودنش همه فعال‌اند
        val presets = TvrPresets.all.filter {
            if (it.id == "nsfw_extra") adultOn && TvrAdultTools.builtinExtra(app)
            else if (TvrPresets.isAdult(it.id)) adultOn else it.id in enabled
        }
        val customRepos = TvrCustomRepos.all(app).filter { it.enabled }
        val errors = ArrayList<String>()
        val results = ArrayList<Fetched>()
        val pool = Executors.newFixedThreadPool(4)
        try {
            val tasks = ArrayList<Callable<Fetched>>()
            accounts.forEach { a -> tasks.add(Callable { fetchAccount(app, a, force) }) }
            presets.forEach { p -> tasks.add(Callable { fetchPreset(app, p, force) }) }
            // ابزارهای ۱۸+ (اختیاری): کانال‌های چسبانده‌شدهٔ کاربر و لیست‌های اینترنتی خودش؛ فقط در حالت ۱۸+
            if (adultOn) {
                if (TvrAdultTools.userFile(app).isFile) tasks.add(Callable { fetchAdultUser(app) })
                TvrAdultTools.remoteLists(app).forEach { u -> tasks.add(Callable { fetchAdultRemote(app, u, force) }) }
            }
            // مخزن‌های دلخواه کاربر (گیت‌هاب/هاگینگ‌فیس): فایل‌های M3U آن‌ها هر بار دوباره خوانده می‌شود
            customRepos.forEach { r -> tasks.add(Callable { fetchCustom(app, r, force) }) }
            // جمع‌آوری خودکار تازه‌ترین لینک‌ها از مخزن‌های به‌روز گیت‌هاب و هاگینگ‌فیس (آخرین کار، تا منبع‌های اصلی اولویت داشته باشند)
            if (StreamSmartSettings.autoDiscover(app)) tasks.add(Callable { fetchDiscovered(app, force) })
            for (f in pool.invokeAll(tasks)) {
                try { results.add(f.get()) } catch (e: Exception) { errors.add(e.message ?: e.toString()) }
            }
        } finally {
            pool.shutdown()
        }
        val seen = HashSet<String>()
        val all = ArrayList<StreamChannel>()
        val stats = ArrayList<TvrSourceStat>()
        var skipped = 0
        var net = false
        for (f in results) {
            skipped += f.skipped
            if (f.fromNetwork) net = true
            f.error?.let { errors.add("${f.title}: $it") }
            stats.add(TvrSourceStat(f.title, f.channels.size, f.error, f.fromNetwork))
            for (c in f.channels) if (seen.add(c.url)) all.add(c)
        }
        val discovered = all.count { it.sourceId == "auto" }
        flat = all
        val items = build(app, all)
        // مقایسه با آخرین به‌روزرسانی (ماندگار؛ حتی بعد از بستن برنامه و برای کارگر پس‌زمینه):
        // چند لینک تازه آمده و چند لینک دیگر در منبع‌ها نیست. لینک‌های کنارگذاشته‌شدهٔ مرده «حذف‌شده از منبع» حساب نمی‌شوند.
        val hashes = HashSet<Int>(all.size * 2)
        all.forEach { hashes.add(it.url.hashCode()) }
        val base = TvrUpdateState.loadBaseline(app)
        val added = if (base == null) 0 else hashes.count { it !in base }
        val removed = if (base == null) 0 else base.count { it !in hashes }
        current = items
        index = items.associateBy { it.key }
        if (net) {
            TvrStore.setLastUpdate(app, System.currentTimeMillis())
            if (force) {
                lastForce = System.currentTimeMillis()
                // اگر منبعی خطا داده فهرست ناقص است؛ مبنا را با آن خراب نکن
                if (errors.isEmpty()) TvrUpdateState.saveBaseline(app, hashes)
            }
        }
        return Loaded(items, errors, skipped, net, added, removed, discovered, stats, all.size)
    }

    /** از کانال‌های جمع‌شده فهرست نهایی می‌سازد: دسته‌بندی، کنار گذاشتن لینک‌های مرده‌ای که جایگزین دارند و چیدن لینک‌ها به ترتیب سلامت. */
    private fun build(app: Context, channels: List<StreamChannel>): List<StreamItem> =
        TvrHealth.orderByHealth(app, StreamClassifier.buildItems(TvrHealth.apply(app, channels), null, TvrParental.adultEnabled(app)))

    /**
     * فهرست را از کانال‌های همین حالا جمع‌شده دوباره می‌سازد (بدون شبکه)؛ بعد از آزمون سلامت صدا زده می‌شود تا لینک‌های سالم
     * جلو بیایند و لینک‌های مردهٔ جایگزین‌دار کنار بروند. اگر هنوز چیزی بارگذاری نشده، فهرست فعلی را برمی‌گرداند.
     */
    fun rebuild(ctx: Context): List<StreamItem> = synchronized(loadLock) {
        val src = flat
        if (src.isEmpty()) return@synchronized current
        val items = build(ctx.applicationContext, src)
        current = items
        index = items.associateBy { it.key }
        items
    }

    /** نتیجهٔ [replaceBroken]: [index] = اندیس لینک جایگزین در [item].variants یا ‎-۱ اگر چیزی پیدا نشد؛ [fresh] = تعداد لینک‌های تازه‌ای که از منبع‌ها آمد. */
    class Replacement(val item: StreamItem?, val index: Int, val fresh: Int, val verified: Boolean)

    /**
     * «این لینک خراب است»: لینک علامت‌گذاری می‌شود، منبع‌ها دوباره خوانده می‌شود (مگر همین حالا خوانده شده باشند) و
     * میان لینک‌های دیگر کانال، سالم‌ترین و سریع‌ترین آزموده و برگردانده می‌شود. باید روی نخ پس‌زمینه صدا زده شود.
     */
    fun replaceBroken(ctx: Context, key: String, badUrl: String): Replacement {
        val app = ctx.applicationContext
        val before = find(key)?.variants?.map { it.url }?.toSet() ?: emptySet()
        TvrHealth.reportBad(app, badUrl)
        if (System.currentTimeMillis() - lastForce > 120_000L) load(app, true) else rebuild(app)
        val item = find(key) ?: return Replacement(null, -1, 0, false)
        val badKey = StreamFailLogCodec.keyOf(badUrl)
        val cands = item.variants.indices.filter {
            StreamFailLogCodec.keyOf(item.variants[it].url) != badKey && TvrHealth.status(app, item.variants[it].url) != TvrHealth.DEAD
        }.take(6)
        val fresh = item.variants.count { it.url !in before }
        if (cands.isEmpty()) return Replacement(item, -1, fresh, false)
        val idx = TvrHealth.raceAmong(app, item, cands)
        if (idx < 0) return Replacement(item, -1, fresh, false)
        return Replacement(item, idx, fresh, TvrHealth.status(app, item.variants[idx].url) == TvrHealth.OK)
    }

    /**
     * لینک‌های تازهٔ یک کانال: وقتی همهٔ لینک‌های کانال از کار افتاده، پخش‌کننده این تابع را (در نخ پس‌زمینه)
     * صدا می‌زند. فهرست‌ها دوباره از اینترنت گرفته می‌شود و کانال با همان کلید (نام) پیدا می‌شود.
     * اگر فهرست‌ها همین حالا (کمتر از ۲ دقیقه پیش) به‌روز شده باشند، دوباره دانلود نمی‌شوند.
     */
    fun refreshItem(ctx: Context, key: String): StreamItem? {
        if (System.currentTimeMillis() - lastForce > 120_000L) load(ctx, true)
        return find(key)
    }

    private fun cachedText(file: File, ttlMs: Long, force: Boolean, fetch: () -> String): Pair<String, Boolean> {
        val fresh = file.isFile && System.currentTimeMillis() - file.lastModified() < ttlMs
        if (fresh && !force) return file.readText() to false
        return try {
            val t = fetch()
            file.writeText(t)
            t to true
        } catch (e: Exception) {
            // اینترنت نبود یا سرور خطا داد: نسخهٔ قبلی را نشان بده
            if (file.isFile) file.readText() to false else throw e
        }
    }

    private fun download(url: String, headers: Map<String, String>): String {
        val b = Request.Builder().url(url)
        var hasUa = false
        for ((k, v) in headers) {
            if (k.equals("User-Agent", true)) hasUa = true
            b.header(k, v)
        }
        if (!hasUa) b.header("User-Agent", DEFAULT_UA)
        http.newCall(b.build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP " + r.code)
            return r.body.string()
        }
    }

    /** دانلود با مهلت کوتاه، برای منبعی که صفحه‌های زیادی دارد و ممکن است در دسترس نباشد. */
    private fun downloadShort(url: String): String {
        val client = http.newBuilder().callTimeout(12, TimeUnit.SECONDS).build()
        client.newCall(Request.Builder().url(url).header("User-Agent", DEFAULT_UA).header("Referer", "https://radio.iranseda.ir/").build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP " + r.code)
            return r.body.string()
        }
    }

    /**
     * آدرس‌های جایگزین برای پلی‌لیست‌های کشوری iptv-org (وقتی github.io در دسترس نیست).
     * اگر آدرس جایگزین هم باز نشود، همان خطای آدرس اصلی گزارش می‌شود و نسخهٔ ذخیره‌شده نمایش داده می‌شود.
     */
    internal fun mirrorsOf(p: TvrPreset): List<String> {
        val extra = ArrayList<String>()
        if (!TvrPresets.isAdult(p.id)) {
            val site = "https://iptv-org.github.io/iptv/"
            if (p.url.startsWith(site)) {
                // همان فایل از شاخهٔ gh-pages
                extra.add("https://raw.githubusercontent.com/iptv-org/iptv/gh-pages/" + p.url.removePrefix(site))
                val marker = "/countries/"
                val i = p.url.indexOf(marker)
                if (i >= 0) {
                    val cc = p.url.substring(i + marker.length)
                    extra.add("https://cdn.jsdelivr.net/gh/iptv-org/iptv@master/streams/$cc")
                    extra.add("https://raw.githubusercontent.com/iptv-org/iptv/master/streams/$cc")
                }
            }
            val freeTv = "https://raw.githubusercontent.com/Free-TV/IPTV/master/"
            if (p.url.startsWith(freeTv)) extra.add("https://cdn.jsdelivr.net/gh/Free-TV/IPTV@master/" + p.url.removePrefix(freeTv))
        }
        return (p.mirrors + extra).distinct()
    }

    /**
     * اولین آدرسِ سالم را برمی‌گرداند؛ پاسخی که پلی‌لیست M3U نباشد (مثلاً صفحهٔ خطا یا مخزن جابه‌جاشده)
     * هم «خراب» حساب می‌شود و آدرس بعدی (آینه) امتحان می‌شود.
     */
    private fun downloadFirst(urls: List<String>, headers: Map<String, String>): String {
        var first: Exception? = null
        for (u in urls) {
            try {
                val t = download(u, headers)
                if (TvrDiscoveryLogic.looksLikeM3u(t)) return t
                throw IOException("not an M3U playlist")
            } catch (e: Exception) { if (first == null) first = e }
        }
        throw first ?: IOException("no url")
    }

    /** لینک‌های تازهٔ جمع‌آوری‌شده از گیت‌هاب و هاگینگ‌فیس (خطاهای این بخش مانع منبع‌های اصلی نمی‌شود). */
    private fun fetchDiscovered(app: Context, force: Boolean): Fetched {
        val title = AppLang.t("جمع‌آوری خودکار (گیت‌هاب و هاگینگ‌فیس)", "Auto-collected (GitHub and Hugging Face)")
        return try {
            val r = TvrDiscovery.run(app, force, TvrParental.adultEnabled(app))
            Fetched(title, r.channels, 0, if (r.channels.isEmpty() && r.errors.isNotEmpty()) r.errors.first() else null, r.fromNetwork)
        } catch (e: Exception) {
            Fetched(title, emptyList(), 0, e.message ?: e.toString(), false)
        }
    }

    /** فایل‌های M3U یک مخزن دلخواه (گیت‌هاب/هاگینگ‌فیس). خطای یک مخزن مانع بقیهٔ منبع‌ها نمی‌شود. */
    private fun fetchCustom(app: Context, r: TvrCustomRepo, force: Boolean): Fetched {
        return try {
            val res = TvrCustomRepoFetcher.fetch(app, r, force)
            Fetched(r.title, res.channels, 0, res.error, res.fromNetwork)
        } catch (e: Exception) {
            Fetched(r.title, emptyList(), 0, e.message ?: e.toString(), false)
        }
    }

    private fun fetchPreset(app: Context, p: TvrPreset, force: Boolean): Fetched {
        return try {
            val (text, net) = if (p.url.startsWith(TvrPresets.ASSET_PREFIX)) {
                // کانال‌های همراه برنامه: از assets خوانده می‌شود، بدون اینترنت و بدون ذخیرهٔ میانی
                TvRadioModule.openAsset(app, p.url.removePrefix(TvrPresets.ASSET_PREFIX)).bufferedReader(Charsets.UTF_8).use { it.readText() } to false
            } else {
                val file = File(cacheDir(app), "src_${p.id}.m3u")
                if (p.url == StreamRadio.IRANSEDA_URL) {
                    // ده‌ها صفحه خوانده می‌شود؛ فهرست یک هفته نگه داشته می‌شود
                    cachedText(file, 7L * 24 * 3600_000L, force) { StreamRadio.iransedaPlaylist(::downloadShort) }
                } else {
                    // radio-browser از برنامه‌ها می‌خواهد خودشان را معرفی کنند
                    val h = if (p.url.contains("radio-browser.info")) mapOf("User-Agent" to "PersianFontKeyboard/1.0") else emptyMap()
                    cachedText(file, 12L * 3600_000L, force) { downloadFirst(listOf(p.url) + mirrorsOf(p), h) }
                }
            }
            val r = StreamM3u.parse(if (p.id == "radio_irib") StreamRadio.telewebionRadios(text) else text)
            val channels = r.channels.map {
                it.copy(sourceId = p.id, hint = p.hint, group = p.group.ifEmpty { it.group }, country = it.country.ifEmpty { p.country })
            }
            Fetched(p.title(AppLang.isEnglish), channels, r.skipped, null, net)
        } catch (e: Exception) {
            Fetched(p.title(AppLang.isEnglish), emptyList(), 0, e.message ?: e.toString(), false)
        }
    }

    /** همهٔ کانال‌های این منبع‌ها ۱۸+ حساب می‌شوند (گروه ثابت)، حتی اگر فایل کاربر گروه نداشته باشد. */
    private fun asAdult(list: List<StreamChannel>, id: String): List<StreamChannel> =
        list.map { it.copy(sourceId = id, group = if (StreamClassifier.isAdult(it)) it.group else TvrAdultTools.GROUP) }

    private fun fetchAdultUser(app: Context): Fetched {
        val title = AppLang.t("🔞 کانال‌های چسبانده‌شده", "🔞 Pasted channels")
        return try {
            val r = StreamM3u.parse(TvrAdultTools.userText(app))
            Fetched(title, asAdult(r.channels, "nsfw_user"), r.skipped, null, false)
        } catch (e: Exception) {
            Fetched(title, emptyList(), 0, e.message ?: e.toString(), false)
        }
    }

    private fun fetchAdultRemote(app: Context, url: String, force: Boolean): Fetched {
        val title = AppLang.t("🔞 لیست من: ", "🔞 My list: ") + url.substringAfter("://").take(40)
        return try {
            val file = File(cacheDir(app), "src_nsfw_remote_" + Integer.toHexString(url.hashCode()) + ".m3u")
            val (text, net) = cachedText(file, 6L * 3600_000L, force) {
                val t = download(url, emptyMap())
                if (!TvrDiscoveryLogic.looksLikeM3u(t)) throw IOException("not an M3U playlist")
                t
            }
            val r = StreamM3u.parse(text)
            Fetched(title, asAdult(r.channels, "nsfw_remote"), r.skipped, null, net)
        } catch (e: Exception) {
            // آدرس از دسترس خارج است: نسخهٔ ذخیره‌شدهٔ قبلی (اگر باشد) خوانده می‌شود، وگرنه خطا گزارش می‌شود
            Fetched(title, emptyList(), 0, e.message ?: e.toString(), false)
        }
    }

    private fun basic(user: String, pass: String): String =
        "Basic " + Base64.encodeToString("$user:$pass".toByteArray(Charsets.UTF_8), Base64.NO_WRAP)

    private fun hostOf(url: String): String = try { java.net.URI(url).host.orEmpty().lowercase(Locale.ROOT) } catch (_: Exception) { "" }

    private fun fetchAccount(app: Context, a: TvrAccount, force: Boolean): Fetched {
        return try {
            val list: List<StreamChannel>
            var skipped = 0
            var net = false
            when (a.kind) {
                "file" -> {
                    val r = StreamM3u.parse(File(a.url).readText())
                    list = r.channels; skipped = r.skipped
                }
                "xtream" -> {
                    val (text, n) = cachedText(File(cacheDir(app), "src_${a.id}.json"), 6L * 3600_000L, force) { xtreamPlaylistJson(a) }
                    net = n
                    list = xtreamChannels(a, JSONObject(text))
                }
                else -> {
                    val headers = LinkedHashMap<String, String>()
                    if (a.userAgent.isNotBlank()) headers["User-Agent"] = a.userAgent
                    var url = a.url.trim().replace("{user}", Uri.encode(a.user)).replace("{pass}", Uri.encode(a.pass))
                    if (a.user.isNotBlank() && url == a.url.trim() && !url.contains("username=", true)) headers["Authorization"] = basic(a.user, a.pass)
                    val (text, n) = cachedText(File(cacheDir(app), "src_${a.id}.m3u"), 6L * 3600_000L, force) { download(url, headers) }
                    net = n
                    val r = StreamM3u.parse(text)
                    list = r.channels; skipped = r.skipped
                }
            }
            Fetched(a.title, list.map { it.copy(sourceId = a.id) }, skipped, null, net)
        } catch (e: Exception) {
            Fetched(a.title, emptyList(), 0, e.message ?: e.toString(), false)
        }
    }

    // ------------------------------------------------------------------ Xtream Codes

    private fun xtreamBase(a: TvrAccount): String {
        var b = a.url.trim().trimEnd('/')
        if (!b.contains("://")) b = "http://$b"
        return b
    }

    private fun xtreamApi(a: TvrAccount): String =
        xtreamBase(a) + "/player_api.php?username=" + Uri.encode(a.user) + "&password=" + Uri.encode(a.pass)

    private fun xtreamHeaders(a: TvrAccount): Map<String, String> =
        if (a.userAgent.isNotBlank()) mapOf("User-Agent" to a.userAgent) else emptyMap()

    /** فهرست کانال‌های زندهٔ Xtream (فقط کانال‌های زنده؛ نه فیلم/سریال VOD) به‌صورت یک JSON واحد. */
    private fun xtreamPlaylistJson(a: TvrAccount): String {
        val api = xtreamApi(a)
        val cats = download(api + "&action=get_live_categories", xtreamHeaders(a))
        val streams = download(api + "&action=get_live_streams", xtreamHeaders(a))
        val o = JSONObject()
        o.put("cats", JSONArray(cats))
        o.put("streams", JSONArray(streams))
        return o.toString()
    }

    private fun xtreamChannels(a: TvrAccount, o: JSONObject): List<StreamChannel> {
        val catNames = HashMap<String, String>()
        o.optJSONArray("cats")?.let { arr ->
            for (i in 0 until arr.length()) {
                val c = arr.optJSONObject(i) ?: continue
                catNames[c.opt("category_id")?.toString().orEmpty()] = c.optString("category_name")
            }
        }
        val base = xtreamBase(a)
        val ext = if (a.output == "ts") "ts" else "m3u8"
        val epg = base + "/xmltv.php?username=" + Uri.encode(a.user) + "&password=" + Uri.encode(a.pass)
        val headers = xtreamHeaders(a)
        val out = ArrayList<StreamChannel>()
        val arr = o.optJSONArray("streams") ?: return out
        for (i in 0 until arr.length()) {
            val s = arr.optJSONObject(i) ?: continue
            val sid = s.opt("stream_id")?.toString().orEmpty()
            if (sid.isEmpty()) continue
            val raw = s.optString("name").ifBlank { "Channel $sid" }
            val url = base + "/live/" + Uri.encode(a.user) + "/" + Uri.encode(a.pass) + "/" + sid + "." + ext
            val tvg = s.optString("epg_channel_id")
            out.add(
                StreamChannel(
                    id = StreamM3u.idOf(tvg, url), name = StreamM3u.cleanName(raw), rawName = raw, url = url,
                    logo = s.optString("stream_icon"), group = catNames[s.opt("category_id")?.toString().orEmpty()].orEmpty(),
                    tvgId = tvg, height = StreamM3u.heightOf(raw), headers = headers, epgUrl = epg
                )
            )
        }
        return out
    }

    /** وضعیت اشتراک (فعال/منقضی، تاریخ پایان، تعداد اتصال) برای دکمهٔ «آزمایش اتصال». */
    fun testAccount(app: Context, a: TvrAccount): String {
        return try {
            when (a.kind) {
                "xtream" -> {
                    val o = JSONObject(download(xtreamApi(a), xtreamHeaders(a)))
                    val u = o.optJSONObject("user_info") ?: return AppLang.t("پاسخ سرور معتبر نیست؛ آدرس سرور را بررسی کنید.", "The server's answer isn't valid; check the server address.")
                    val st = u.optString("status")
                    val exp = u.optString("exp_date").toLongOrNull()
                    val expText = if (exp != null && exp > 0) SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(exp * 1000)) else AppLang.t("بدون محدودیت", "no limit")
                    AppLang.t("وضعیت: $st\nپایان اشتراک: $expText\nاتصال همزمان: ${u.optString("active_cons")} از ${u.optString("max_connections")}",
                        "Status: $st\nExpires: $expText\nConnections: ${u.optString("active_cons")} of ${u.optString("max_connections")}")
                }
                "file" -> AppLang.t("${StreamM3u.parse(File(a.url).readText()).channels.size} کانال در فایل پیدا شد.", "${StreamM3u.parse(File(a.url).readText()).channels.size} channels found in the file.")
                else -> {
                    val fa = fetchAccount(app, a, true)
                    if (fa.error != null) fa.error else AppLang.t("اتصال موفق — ${fa.channels.size} کانال پیدا شد.", "Connected — ${fa.channels.size} channels found.")
                }
            }
        } catch (e: Exception) {
            AppLang.t("اتصال ناموفق: ", "Connection failed: ") + (e.message ?: e.toString())
        }
    }

    // ------------------------------------------------------------------ هدرهای پخش

    /** هدرهای درخواست لینک پخش: خود پلی‌لیست، اشتراک مربوطه و رمز اختصاصی کانال (که برتری دارد). */
    fun headersFor(ctx: Context, item: StreamItem, ch: StreamChannel): Map<String, String> {
        val h = LinkedHashMap(ch.headers)
        val acc = if (ch.sourceId.startsWith("acc_")) TvrStore.accountById(ctx, ch.sourceId) else null
        if (acc != null) {
            if (acc.userAgent.isNotBlank() && h.keys.none { it.equals("User-Agent", true) }) h["User-Agent"] = acc.userAgent
            // نام کاربری/رمز فقط برای همان سرور اشتراک فرستاده می‌شود (نشت رمز به سرورهای دیگر ممنوع)
            if (acc.kind == "m3u" && acc.user.isNotBlank() && hostOf(acc.url) == hostOf(ch.url) && !h.containsKey("Authorization")) {
                h["Authorization"] = basic(acc.user, acc.pass)
            }
        }
        TvrStore.channelCred(ctx, item.key)?.let { (u, p) ->
            if (u.isNotBlank() || p.isNotBlank()) h["Authorization"] = basic(u, p)
        }
        return h
    }
}

/** بارگذار سبک لوگوی کانال‌ها (کش حافظه، بدون وابستگی اضافه). */
object TvrLogos {
    private val cache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val pool = Executors.newFixedThreadPool(3)
    private val failed: MutableSet<String> = Collections.synchronizedSet(HashSet())

    fun load(url: String, into: ImageView) {
        into.tag = url
        if (url.isBlank()) { into.setImageDrawable(null); return }
        val hit = cache.get(url)
        if (hit != null) { into.setImageBitmap(hit); return }
        into.setImageDrawable(null)
        if (url in failed) return
        pool.execute {
            val bmp = try { fetch(url) } catch (_: Throwable) { null }
            if (bmp == null) { failed.add(url); return@execute }
            cache.put(url, bmp)
            into.post { if (into.tag == url) into.setImageBitmap(bmp) }
        }
    }

    private fun fetch(url: String): Bitmap? {
        val bytes = TvrRepo.http.newCall(Request.Builder().url(url).header("User-Agent", TvrRepo.DEFAULT_UA).build()).execute().use { r ->
            if (!r.isSuccessful) return null
            r.body.bytes()
        }
        if (bytes.isEmpty() || bytes.size > 3_000_000) return null
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        var sample = 1
        while (o.outWidth / sample > 256 || o.outHeight / sample > 256) sample *= 2
        val o2 = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o2)
    }
}
