package com.example.persianfontkeyboard

import android.content.Context
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** یک فایل پلی‌لیست پیداشده در یک مخزن؛ [urls] به ترتیب اولویت (آدرس اصلی، سپس آینه‌ها). */
class TvrFound(val label: String, val urls: List<String>, val size: Long)

/** یک مخزن گیت‌هاب که در جستجو پیدا شد. */
class TvrGhRepo(val owner: String, val name: String, val branch: String)

/**
 * منطق خالص (بدون اندروید؛ با TvrDiscoveryTest آزموده می‌شود) برای پیدا کردن فایل‌های M3U تازه در
 * مخزن‌های گیت‌هاب و هاگینگ‌فیس.
 */
object TvrDiscoveryLogic {
    const val MAX_FILE_BYTES = 12L * 1024 * 1024
    const val MAX_FILES_PER_REPO = 3
    const val MAX_FILES_TOTAL = 12

    /** با حالت ۱۸+ روشن، فایل‌های بیشتری (و از مخزن‌های بیشتر) خوانده می‌شود. */
    fun maxTotal(allowAdult: Boolean): Int = if (allowAdult) 40 else MAX_FILES_TOTAL
    fun maxPerRepo(allowAdult: Boolean): Int = if (allowAdult) 6 else MAX_FILES_PER_REPO

    private val ADULT = listOf("nsfw", "adult", "xxx", "porn", "sex")
    private val BAD = listOf("vod", "movie", "movies", "series", "film")
    private val WEAK = listOf("test", "sample", "example", "backup", "old", "dead", "broken", "offline")
    private val GOOD = listOf("index", "all", "playlist", "channels", "live", "tv", "iptv", "world", "satellite")
    private val IRAN = setOf("iran", "persian", "farsi", "fa", "ir", "afghan", "afghanistan", "dari", "af")

    fun isPlaylistPath(path: String): Boolean {
        val l = path.lowercase(Locale.ROOT)
        return l.endsWith(".m3u") || l.endsWith(".m3u8")
    }

    /** امتیاز یک مسیر: بالاتر = بهتر؛ منفی = کنار گذاشته می‌شود. */
    fun score(path: String, allowAdult: Boolean = false): Int {
        if (!isPlaylistPath(path)) return -100
        val l = path.lowercase(Locale.ROOT)
        val segs = l.split('/')
        val name = segs.last().substringBeforeLast('.')
        var s = 0
        if (segs.size == 1) s += 3 else if (segs.size == 2) s += 1
        if (GOOD.any { name == it || name.contains(it) }) s += 2
        val tokens = l.split('/', '.', '_', '-', ' ')
        if (tokens.any { it in IRAN }) s += 3
        if (WEAK.any { it in tokens }) s -= 4
        if (BAD.any { it in tokens }) s -= 20
        if (!allowAdult && ADULT.any { it in tokens }) s -= 20
        if (l.contains("node_modules/") || l.contains(".github/")) s -= 20
        return s
    }

    /** از فهرست (مسیر، اندازه) بهترین فایل‌ها را برمی‌دارد. اندازهٔ ۰ = نامعلوم. */
    fun pick(files: List<Pair<String, Long>>, max: Int = MAX_FILES_PER_REPO, allowAdult: Boolean = false): List<Pair<String, Long>> =
        files.filter { score(it.first, allowAdult) >= 0 && it.second <= MAX_FILE_BYTES && it.second >= 0 }
            .sortedWith(compareByDescending<Pair<String, Long>> { score(it.first, allowAdult) }.thenBy { it.first })
            .take(max)

    private fun encPath(path: String): String =
        path.split('/').joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }

    fun githubUrls(owner: String, repo: String, branch: String, path: String): List<String> {
        val p = encPath(path)
        return listOf(
            "https://raw.githubusercontent.com/$owner/$repo/$branch/$p",
            "https://cdn.jsdelivr.net/gh/$owner/$repo@$branch/$p"
        )
    }

    /** kind: datasets | models | spaces */
    fun hfUrl(kind: String, id: String, path: String): String {
        val p = encPath(path)
        return when (kind) {
            "datasets" -> "https://huggingface.co/datasets/$id/resolve/main/$p"
            "spaces" -> "https://huggingface.co/spaces/$id/resolve/main/$p"
            else -> "https://huggingface.co/$id/resolve/main/$p"
        }
    }

    /** پاسخ git/trees گیت‌هاب ← فهرست (مسیر، اندازه) فایل‌ها. */
    fun parseGithubTree(json: String): List<Pair<String, Long>> {
        val out = ArrayList<Pair<String, Long>>()
        val arr = JSONObject(json).optJSONArray("tree") ?: return out
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optString("type") != "blob") continue
            out.add(o.optString("path") to o.optLong("size", 0L))
        }
        return out
    }

    /** پاسخ search/repositories گیت‌هاب ← مخزن‌های قابل‌استفاده (بدون آرشیو، فورک و مخزن‌های ازپیش‌شناخته‌شده). */
    fun parseGithubSearch(json: String, skipOwners: Set<String> = emptySet()): List<TvrGhRepo> {
        val out = ArrayList<TvrGhRepo>()
        val arr = JSONObject(json).optJSONArray("items") ?: return out
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optBoolean("archived") || o.optBoolean("fork") || o.optBoolean("disabled")) continue
            val full = o.optString("full_name")
            val owner = full.substringBefore('/', "")
            val name = full.substringAfter('/', "")
            if (owner.isEmpty() || name.isEmpty() || owner.lowercase(Locale.ROOT) in skipOwners) continue
            out.add(TvrGhRepo(owner, name, o.optString("default_branch").ifBlank { "main" }))
        }
        return out
    }

    /** پاسخ api/datasets|models|spaces هاگینگ‌فیس ← شناسهٔ مخزن‌ها. */
    fun parseHfList(json: String): List<String> {
        val out = ArrayList<String>()
        val arr = JSONArray(json)
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            // gated در هاگینگ‌فیس یا false است یا رشتهٔ "auto"/"manual"؛ optBoolean رشته‌ها را false می‌خواند
            val gated = o.opt("gated")
            if (o.optBoolean("private") || (gated != null && gated != false && gated != JSONObject.NULL)) continue
            val id = o.optString("id").ifBlank { o.optString("modelId") }
            if (id.contains('/')) out.add(id)
        }
        return out
    }

    /** پاسخ api/…/tree/main هاگینگ‌فیس ← فهرست (مسیر، اندازه) فایل‌ها. */
    fun parseHfTree(json: String): List<Pair<String, Long>> {
        val out = ArrayList<Pair<String, Long>>()
        val arr = JSONArray(json)
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optString("type") != "file") continue
            out.add(o.optString("path") to o.optLong("size", 0L))
        }
        return out
    }

    /** آیا متن دریافتی واقعاً پلی‌لیست M3U است (نه صفحهٔ خطای HTML)؟ */
    fun looksLikeM3u(text: String): Boolean {
        val head = text.take(8192)
        return head.contains("#EXTM3U") || head.contains("#EXTINF")
    }

    fun searchDate(nowMs: Long, daysBack: Int): String {
        val f = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        f.timeZone = TimeZone.getTimeZone("UTC")
        return f.format(Date(nowMs - daysBack * 86_400_000L))
    }
}

/**
 * جمع‌آوری خودکار تازه‌ترین لینک‌ها: وقتی کاربر «به‌روزرسانی لینک کانال‌ها» را می‌زند، مخزن‌های فعال و
 * به‌روز گیت‌هاب (جستجوی مخزن‌های IPTV که این چند روز تازه‌سازی شده‌اند) و هاگینگ‌فیس (dataset/model/space)
 * بررسی می‌شوند و فایل‌های M3U آن‌ها دانلود می‌شود. همهٔ توابع باید روی نخ پس‌زمینه صدا زده شوند.
 *
 * فهرست‌های پیداشده «نامطمئن» حساب می‌شوند: پس از ادغام، سنجش سلامت برنامه فقط لینک‌های زنده را جلو می‌آورد.
 */
object TvrDiscovery {
    private const val INDEX_TTL_MS = 3L * 3600_000L
    private const val INDEX_MANUAL_MIN_MS = 10L * 60_000L
    private const val FILE_TTL_MS = 6L * 3600_000L
    private const val MAX_CHANNELS = 25_000

    /** مخزن‌هایی که خودشان پیش‌تر جزو منبع‌های آماده‌اند و دوباره جستجو نمی‌شوند. */
    private val KNOWN_OWNERS = setOf("iptv-org", "free-tv", "streamline-iptv")

    class Result(
        val channels: List<StreamChannel>,
        val files: Int,
        val errors: List<String>,
        val fromNetwork: Boolean
    )

    private fun dir(ctx: Context): File = File(ctx.cacheDir, "satellite_tv").apply { mkdirs() }

    private fun client() = TvrRepo.http.newBuilder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .callTimeout(40, TimeUnit.SECONDS)
        .build()

    /** API گیت‌هاب برای کاربر بدون ورود فقط ساعتی ۶۰ درخواست می‌دهد؛ بعد از آن «HTTP 403» برمی‌گرداند. */
    private class GhRateLimit : IOException("HTTP 403 (rate limit)")

    /** تا این زمان (میلی‌ثانیه) به API گیت‌هاب درخواست نمی‌فرستیم، چون محدودیت نرخ خورده‌ایم. */
    @Volatile private var ghLimitedUntil = 0L

    private fun rateLimitText(): String = AppLang.t(
        "محدودیت درخواست گیت‌هاب (HTTP 403)؛ چند دقیقه بعد دوباره امتحان کنید. تا آن موقع از فهرست ذخیره‌شدهٔ قبلی استفاده می‌شود.",
        "GitHub rate limit (HTTP 403); try again in a few minutes. The previously saved list is used meanwhile."
    )

    private fun getText(url: String, cap: Long, json: Boolean = false): String {
        val b = Request.Builder().url(url).header("User-Agent", TvrRepo.DEFAULT_UA)
        if (json) b.header("Accept", "application/vnd.github+json, application/json")
        client().newCall(b.build()).execute().use { r ->
            if (!r.isSuccessful) {
                if ((r.code == 403 || r.code == 429) && url.startsWith("https://api.github.com/")) {
                    val now = System.currentTimeMillis()
                    val reset = r.header("x-ratelimit-reset")?.toLongOrNull()?.times(1000L) ?: (now + 20L * 60_000L)
                    ghLimitedUntil = reset.coerceIn(now + 60_000L, now + 60L * 60_000L)
                    throw GhRateLimit()
                }
                throw IOException("HTTP " + r.code)
            }
            val len = r.body.contentLength()
            if (len > cap) throw IOException("too large")
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            r.body.byteStream().use { ins ->
                while (true) {
                    val n = ins.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > cap) throw IOException("too large")
                }
            }
            return out.toString("UTF-8")
        }
    }

    // ------------------------------------------------------------------ پیدا کردن فایل‌ها

    private fun findOnGithub(errors: MutableList<String>, allowAdult: Boolean): List<TvrFound> {
        val found = ArrayList<TvrFound>()
        if (System.currentTimeMillis() < ghLimitedUntil) {
            errors.add("GitHub: " + rateLimitText())
            return found
        }
        try {
            val since = TvrDiscoveryLogic.searchDate(System.currentTimeMillis(), 14)
            val queries = listOf(
                "iptv m3u in:name,description,readme stars:>30 pushed:>$since fork:false archived:false",
                "iran persian iptv m3u in:name,description,readme pushed:>$since fork:false archived:false",
                "irib iran tv channels m3u8 in:name,description,readme pushed:>$since fork:false archived:false",
                "persian farsi iptv playlist in:name,description pushed:>$since fork:false archived:false"
            ) + (if (allowAdult) listOf(
                "adult iptv m3u in:name,description,readme pushed:>$since fork:false archived:false",
                "xxx iptv playlist in:name,description pushed:>$since fork:false archived:false",
                "nsfw iptv m3u8 in:name,description,readme pushed:>$since fork:false archived:false",
                "18+ iptv m3u playlist in:name,description pushed:>$since fork:false archived:false",
                "adult tv channels m3u8 in:name,description,readme pushed:>$since fork:false archived:false"
            ) else emptyList())
            val repos = LinkedHashMap<String, TvrGhRepo>()
            var limited = false
            for (q in queries) {
                if (limited) break
                try {
                    val url = "https://api.github.com/search/repositories?q=" + URLEncoder.encode(q, "UTF-8") + "&sort=updated&order=desc&per_page=6"
                    for (r in TvrDiscoveryLogic.parseGithubSearch(getText(url, 2_000_000L, true), KNOWN_OWNERS)) repos.putIfAbsent(r.owner + "/" + r.name, r)
                } catch (_: GhRateLimit) {
                    limited = true
                    errors.add("GitHub: " + rateLimitText())
                } catch (e: Exception) {
                    errors.add("GitHub: " + (e.message ?: e.toString()))
                }
            }
            for (r in repos.values.take(if (allowAdult) 20 else 8)) {
                if (limited) break
                try {
                    val tree = TvrDiscoveryLogic.parseGithubTree(
                        getText("https://api.github.com/repos/${r.owner}/${r.name}/git/trees/${URLEncoder.encode(r.branch, "UTF-8")}?recursive=1", 8_000_000L, true)
                    )
                    for ((path, size) in TvrDiscoveryLogic.pick(tree, TvrDiscoveryLogic.maxPerRepo(allowAdult), allowAdult)) {
                        found.add(TvrFound("${r.owner}/${r.name}:$path", TvrDiscoveryLogic.githubUrls(r.owner, r.name, r.branch, path), size))
                    }
                } catch (_: GhRateLimit) {
                    limited = true
                    errors.add("GitHub: " + rateLimitText())
                } catch (_: Exception) {
                    // مخزنی که فهرستش خوانده نشد را رد کن
                }
            }
        } catch (e: Exception) {
            errors.add("GitHub: " + (e.message ?: e.toString()))
        }
        return found
    }

    private fun findOnHuggingFace(errors: MutableList<String>, allowAdult: Boolean): List<TvrFound> {
        val found = ArrayList<TvrFound>()
        for (kind in listOf("datasets", "models", "spaces")) {
            try {
                val terms = if (allowAdult) listOf("iptv", "adult+iptv") else listOf("iptv")
                val ids = LinkedHashSet<String>()
                for (t in terms) {
                    val list = getText("https://huggingface.co/api/$kind?search=$t&sort=lastModified&direction=-1&limit=4", 2_000_000L, true)
                    ids.addAll(TvrDiscoveryLogic.parseHfList(list).take(3))
                }
                for (id in ids) {
                    try {
                        val tree = TvrDiscoveryLogic.parseHfTree(getText("https://huggingface.co/api/$kind/$id/tree/main", 2_000_000L, true))
                        for ((path, size) in TvrDiscoveryLogic.pick(tree, 2, allowAdult)) {
                            found.add(TvrFound("hf:$id:$path", listOf(TvrDiscoveryLogic.hfUrl(kind, id, path)), size))
                        }
                    } catch (_: Exception) {
                    }
                }
            } catch (e: Exception) {
                errors.add("HuggingFace: " + (e.message ?: e.toString()))
            }
        }
        return found
    }

    private fun readIndex(f: File): List<TvrFound>? = try {
        val o = JSONObject(f.readText())
        val a = o.getJSONArray("files")
        (0 until a.length()).map {
            val e = a.getJSONObject(it)
            val u = e.getJSONArray("urls")
            TvrFound(e.getString("label"), (0 until u.length()).map { i -> u.getString(i) }, e.optLong("size"))
        }
    } catch (_: Exception) {
        null
    }

    private fun writeIndex(f: File, list: List<TvrFound>) {
        try {
            val a = JSONArray()
            list.forEach { a.put(JSONObject().put("label", it.label).put("urls", JSONArray(it.urls)).put("size", it.size)) }
            f.writeText(JSONObject().put("files", a).toString())
        } catch (_: Exception) {
        }
    }

    // ------------------------------------------------------------------ اجرا

    fun run(ctx: Context, force: Boolean, allowAdult: Boolean = false): Result {
        val errors = ArrayList<String>()
        val idx = File(dir(ctx), if (allowAdult) "discovery_index_a.json" else "discovery_index.json")
        val age = if (idx.isFile) System.currentTimeMillis() - idx.lastModified() else Long.MAX_VALUE
        val minAge = if (force) INDEX_MANUAL_MIN_MS else INDEX_TTL_MS
        var files: List<TvrFound>? = if (age < minAge) readIndex(idx) else null
        var net = false
        if (files == null) {
            val g = findOnGithub(errors, allowAdult)
            val h = findOnHuggingFace(errors, allowAdult)
            val merged = (g + h).take(TvrDiscoveryLogic.maxTotal(allowAdult))
            if (merged.isEmpty() && idx.isFile) {
                files = readIndex(idx) ?: emptyList() // اینترنت/محدودیت نرخ: از فهرست قبلی استفاده کن
            } else {
                files = merged
                if (merged.isNotEmpty()) writeIndex(idx, merged)
                net = true
            }
        }
        val list = files ?: emptyList()
        if (list.isEmpty()) return Result(emptyList(), 0, errors, net)

        val pool = Executors.newFixedThreadPool(3)
        val channels = ArrayList<StreamChannel>()
        var ok = 0
        try {
            val tasks = list.map { f -> Callable { download(ctx, f, force) } }
            for (fu in pool.invokeAll(tasks, 55, TimeUnit.SECONDS)) {
                try {
                    val r = fu.get()
                    if (r.second) net = true
                    if (r.first.isNotEmpty()) { ok++; channels.addAll(r.first) }
                } catch (_: Exception) {
                }
            }
        } finally {
            pool.shutdownNow()
        }
        return Result(channels.take(MAX_CHANNELS), ok, errors, net)
    }

    /** دانلود (یا خواندن از کش) و خواندن یک فایل؛ جفت: (کانال‌ها، آیا از شبکه آمد). */
    private fun download(ctx: Context, f: TvrFound, force: Boolean): Pair<List<StreamChannel>, Boolean> {
        val name = "disc_" + Integer.toHexString(f.urls.first().hashCode()) + ".m3u"
        val cache = File(dir(ctx), name)
        val fresh = cache.isFile && System.currentTimeMillis() - cache.lastModified() < FILE_TTL_MS
        var text: String? = null
        var net = false
        if (fresh && !force) text = cache.readText()
        if (text == null) {
            var last: Exception? = null
            for (u in f.urls) {
                try {
                    val t = getText(u, TvrDiscoveryLogic.MAX_FILE_BYTES)
                    if (!TvrDiscoveryLogic.looksLikeM3u(t)) throw IOException("not m3u")
                    text = t
                    net = true
                    cache.writeText(t)
                    break
                } catch (e: Exception) {
                    last = e
                }
            }
            if (text == null) {
                if (cache.isFile) text = cache.readText() else throw last ?: IOException("no url")
            }
        }
        val body = text ?: throw IOException("empty")
        val r = StreamM3u.parse(body)
        return r.channels.map { it.copy(sourceId = "auto") } to net
    }
}
