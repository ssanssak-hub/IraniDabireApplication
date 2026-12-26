package com.example.persianfontkeyboard

import android.content.Context
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * خواندن فایل‌های M3U یک مخزن دلخواه گیت‌هاب یا هاگینگ‌فیس ([TvrCustomRepo]).
 * فهرست فایل‌های مخزن ۶ ساعت نگه داشته می‌شود (تا سقف درخواست‌های API تمام نشود)، خود فایل‌ها هم کش دارند و
 * اگر اینترنت/سرور خطا داد نسخهٔ قبلی استفاده می‌شود. همهٔ توابع باید روی نخ پس‌زمینه صدا زده شوند.
 */
object TvrCustomRepoFetcher {
    private const val INDEX_TTL_MS = 6L * 3600_000L
    private const val INDEX_MANUAL_MIN_MS = 10L * 60_000L
    private const val FILE_TTL_MS = 6L * 3600_000L
    private const val MAX_CHANNELS = 40_000

    class Result(val channels: List<StreamChannel>, val files: Int, val error: String?, val fromNetwork: Boolean)

    private fun dir(ctx: Context): File = File(ctx.cacheDir, "satellite_tv").apply { mkdirs() }

    private fun client() = TvrRepo.http.newBuilder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .callTimeout(40, TimeUnit.SECONDS)
        .build()

    private fun getText(url: String, cap: Long, json: Boolean = false): String {
        val b = Request.Builder().url(url).header("User-Agent", TvrRepo.DEFAULT_UA)
        if (json) b.header("Accept", "application/vnd.github+json, application/json")
        client().newCall(b.build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP " + r.code)
            if (r.body.contentLength() > cap) throw IOException("too large")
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

    private fun friendly(e: Exception): String {
        val m = e.message ?: e.toString()
        return when {
            m.contains("HTTP 404") -> AppLang.t("مخزن یا شاخه پیدا نشد (یا خصوصی است)", "Repository or branch not found (or it is private)")
            m.contains("HTTP 401") -> AppLang.t("مخزن خصوصی یا نیازمند ورود است", "The repository is private or needs a login")
            m.contains("HTTP 403") || m.contains("HTTP 429") -> AppLang.t("محدودیت تعداد درخواست؛ کمی بعد دوباره امتحان کنید", "Rate-limited; try again a little later")
            m.contains("too large") -> AppLang.t("فایل خیلی بزرگ است", "The file is too large")
            else -> m
        }
    }

    // ------------------------------------------------------------------ پیدا کردن فایل‌ها

    private fun findFiles(spec: TvrRepoSpec, allowAdult: Boolean): List<TvrFound> {
        if (spec.isFile) {
            val label = spec.id + ":" + spec.path
            val urls = if (spec.isGithub) TvrRepoSpecLogic.githubUrls(spec.owner, spec.name, spec.ref.ifBlank { "main" }, spec.path)
            else listOf(TvrRepoSpecLogic.hfUrl(spec.kind, spec.id, spec.ref, spec.path))
            return listOf(TvrFound(label, urls, 0L))
        }
        val tree: List<Pair<String, Long>>
        val branch: String
        if (spec.isGithub) {
            branch = spec.ref.ifBlank {
                JSONObject(getText("https://api.github.com/repos/${spec.owner}/${spec.name}", 2_000_000L, true)).optString("default_branch").ifBlank { "main" }
            }
            val url = "https://api.github.com/repos/${spec.owner}/${spec.name}/git/trees/${URLEncoder.encode(branch, "UTF-8")}?recursive=1"
            tree = TvrDiscoveryLogic.parseGithubTree(getText(url, 8_000_000L, true))
        } else {
            branch = spec.ref.ifBlank { "main" }
            tree = TvrDiscoveryLogic.parseHfTree(getText(TvrRepoSpecLogic.hfTreeApi(spec.kind, spec.id, branch), 8_000_000L, true))
        }
        return TvrRepoSpecLogic.pickAll(tree, spec.path, TvrRepoSpecLogic.MAX_FILES, allowAdult).map { (path, size) ->
            val urls = if (spec.isGithub) TvrRepoSpecLogic.githubUrls(spec.owner, spec.name, branch, path)
            else listOf(TvrRepoSpecLogic.hfUrl(spec.kind, spec.id, branch, path))
            TvrFound(spec.id + ":" + path, urls, size)
        }
    }

    private fun readIndex(f: File): List<TvrFound>? = try {
        val a = JSONObject(f.readText()).getJSONArray("files")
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

    fun fetch(ctx: Context, repo: TvrCustomRepo, force: Boolean): Result {
        val app = ctx.applicationContext
        val idx = File(dir(app), "repo_${repo.id}_index.json")
        val age = if (idx.isFile) System.currentTimeMillis() - idx.lastModified() else Long.MAX_VALUE
        var files: List<TvrFound>? = if (age < (if (force) INDEX_MANUAL_MIN_MS else INDEX_TTL_MS)) readIndex(idx) else null
        var net = false
        var indexError: String? = null
        if (files == null) {
            try {
                val found = findFiles(repo.spec, TvrParental.adultEnabled(app))
                if (found.isNotEmpty()) writeIndex(idx, found)
                files = found
                net = true
            } catch (e: Exception) {
                indexError = friendly(e)
                files = if (idx.isFile) readIndex(idx) else null // اینترنت/محدودیت API: از فهرست قبلی استفاده کن
            }
        }
        val list = files ?: emptyList()
        if (list.isEmpty()) {
            return Result(emptyList(), 0, indexError ?: AppLang.t("فایل M3U در این مخزن پیدا نشد", "No M3U file was found in this repository"), net)
        }
        val pool = Executors.newFixedThreadPool(3)
        val channels = ArrayList<StreamChannel>()
        var ok = 0
        var lastError: String? = null
        try {
            val tasks = list.map { f -> Callable { download(app, repo, f, force) } }
            for (fu in pool.invokeAll(tasks, 55, TimeUnit.SECONDS)) {
                try {
                    val r = fu.get()
                    if (r.second) net = true
                    if (r.first.isNotEmpty()) { ok++; channels.addAll(r.first) }
                } catch (e: Exception) {
                    lastError = friendly((e.cause as? Exception) ?: e)
                }
            }
        } finally {
            pool.shutdownNow()
        }
        val err = if (channels.isEmpty()) (lastError ?: indexError ?: AppLang.t("کانال قابل‌پخشی در فایل‌ها نبود", "No playable channel in the files")) else null
        return Result(channels.take(MAX_CHANNELS), ok, err, net)
    }

    private fun download(app: Context, repo: TvrCustomRepo, f: TvrFound, force: Boolean): Pair<List<StreamChannel>, Boolean> {
        val cache = File(dir(app), "repo_${repo.id}_" + Integer.toHexString(f.urls.first().hashCode()) + ".m3u")
        val fresh = cache.isFile && System.currentTimeMillis() - cache.lastModified() < FILE_TTL_MS
        var text: String? = null
        var net = false
        if (fresh && !force) text = cache.readText()
        if (text == null) {
            var last: Exception? = null
            for (u in f.urls) {
                try {
                    val t = getText(u, TvrRepoSpecLogic.MAX_FILE_BYTES)
                    if (!TvrDiscoveryLogic.looksLikeM3u(t)) throw IOException("not an M3U playlist")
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
        return r.channels.map { it.copy(sourceId = repo.id) } to net
    }
}
