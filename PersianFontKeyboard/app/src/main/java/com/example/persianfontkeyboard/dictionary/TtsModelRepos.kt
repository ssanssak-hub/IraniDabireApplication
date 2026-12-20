package com.example.persianfontkeyboard.dictionary

import android.content.Context
import com.example.persianfontkeyboard.AppLang
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

/**
 * مخزن‌های مدل صدا (GitHub و Hugging Face): فهرست جدیدترین نسخه‌ها، جستجو و دانلود.
 *
 * کاربر می‌تواند هر مخزن را وارد کند («owner/repo»، نشانی github.com/… یا huggingface.co/…) و فهرست را ببیند. چهار نوع مورد شناخته می‌شود:
 *  • [Kind.ARCHIVE] بستهٔ آمادهٔ sherpa-onnx (tar.bz2 / tar.gz / zip)؛ هر خانواده (Piper، VITS، Kokoro، Matcha، Kitten) خودکار تشخیص داده می‌شود؛
 *  • [Kind.RAW_PIPER] مدل خام Piper (x.onnx + x.onnx.json)؛ هنگام نصب روی گوشی به قالب sherpa تبدیل می‌شود ([PiperConvert])؛
 *  • [Kind.FOLDER] پوشه‌ای با tokens.txt و .onnx (مثل مخزن‌های csukuangfj در Hugging Face)؛ همهٔ فایل‌هایش گرفته می‌شود؛
 *  • [Kind.VOCODER] وکودر Matcha (hifigan / vocos)؛ در پوشهٔ مشترک وکودرها ذخیره می‌شود.
 * پاسخ‌های API نیم ساعت کش می‌شوند (محدودیت درخواست GitHub: ۶۰ در ساعت)؛ اگر اینترنت قطع بود، نسخهٔ کش‌شدهٔ قبلی نشان داده می‌شود.
 */
object TtsModelRepos {

    enum class Source { GITHUB, HF }

    enum class Kind { ARCHIVE, RAW_PIPER, FOLDER, VOCODER }

    class Spec(
        val source: Source,
        val owner: String,
        val name: String,
        /** فقط برای GitHub: نام انتشارهای مشخص (مثل tts-models). خالی = جدیدترین انتشارها. */
        val tags: List<String> = emptyList(),
        val title: String? = null,
        val builtin: Boolean = false
    ) {
        val shortName: String get() = "$owner/$name"
        val label: String get() = title ?: shortName
        val webUrl: String
            get() = if (source == Source.HF) "https://huggingface.co/$owner/$name" else "https://github.com/$owner/$name/releases"

        /** قالب ذخیره: gh:owner/name[@tag1,tag2] یا hf:owner/name */
        fun stored(): String =
            (if (source == Source.HF) "hf:" else "gh:") + shortName + (if (tags.isNotEmpty()) "@" + tags.joinToString(",") else "")
    }

    class RemoteFile(val rel: String, val url: String, val size: Long)

    class Item(
        val kind: Kind,
        val id: String,
        val title: String,
        val detail: String,
        val sizeBytes: Long,
        val urls: List<String>,
        val jsonUrl: String? = null,
        val files: List<RemoteFile> = emptyList()
    ) {
        val archiveName: String
            get() = urls.firstOrNull()?.substringBefore('?')?.substringBefore('#')?.substringAfterLast('/').orEmpty().ifBlank { "$id.bin" }

        fun toVoice(): PiperLocal.Voice =
            PiperLocal.Voice(id, title, archiveName, (sizeBytes / 1_048_576L).toInt(), urls, jsonUrl, files, kind == Kind.VOCODER)
    }

    class Asset(val name: String, val size: Long, val url: String)
    class Release(val tag: String, val name: String, val date: String, val assets: List<Asset>)
    class Listing(val items: List<Item>, val updated: String, val error: String?, val fromCache: Boolean)

    // ───────────────────────── مخزن‌های آماده و مخزن‌های کاربر ─────────────────────────

    val BUILTIN: List<Spec> = listOf(
        Spec(
            Source.GITHUB, "k2-fsa", "sherpa-onnx", listOf("tts-models", "vocoder-models"),
            AppLang.t("sherpa-onnx ← همهٔ مدل‌های گفتار و وکودرها (GitHub)", "sherpa-onnx ← all speech models and vocoders (GitHub)"), true
        ),
        Spec(
            Source.HF, "rhasspy", "piper-voices", emptyList(),
            AppLang.t("Piper ← صداهای اصلی، ۳۰+ زبان (Hugging Face؛ روی گوشی تبدیل می‌شوند)", "Piper ← original voices, 30+ languages (Hugging Face; converted on the phone)"), true
        ),
        Spec(
            Source.GITHUB, "ssanssak-hub", "Ancient-Iranian-script-download-", listOf("speech-models"),
            AppLang.t("مخزن خود برنامه (صداهای فارسی)", "The app's own repository (Persian voices)"), true
        ),
        // مخزن‌های رسمی sherpa-onnx در Hugging Face (پوشهٔ کامل و آمادهٔ مدل؛ وجودشان بررسی شده است)
        Spec(Source.HF, "csukuangfj", "vits-piper-fa_IR-gyro-medium", emptyList(),
            AppLang.t("فارسی · Gyro (آمادهٔ sherpa، Hugging Face)", "Persian · Gyro (sherpa-ready, Hugging Face)"), true),
        Spec(Source.HF, "csukuangfj", "vits-piper-fa_IR-amir-medium", emptyList(),
            AppLang.t("فارسی · Amir (آمادهٔ sherpa، Hugging Face)", "Persian · Amir (sherpa-ready, Hugging Face)"), true),
        Spec(Source.HF, "csukuangfj", "vits-piper-fa_en-rezahedayatfar-ibrahimwalk-medium", emptyList(),
            AppLang.t("فارسی + انگلیسی · دوزبانه (Hugging Face)", "Persian + English · bilingual (Hugging Face)"), true),
        Spec(Source.HF, "csukuangfj", "kokoro-multi-lang-v1_1", emptyList(),
            AppLang.t("Kokoro چندزبانه v1.1 ← انگلیسی، چینی و … (حدود ۴۳۰ مگابایت)", "Kokoro multi-language v1.1 ← English, Chinese … (about 430 MB)"), true),
        Spec(Source.HF, "csukuangfj", "kokoro-en-v0_19", emptyList(),
            AppLang.t("Kokoro انگلیسی v0.19 (سبک‌تر)", "Kokoro English v0.19 (lighter)"), true),
        Spec(Source.HF, "csukuangfj", "matcha-icefall-zh-baker", emptyList(),
            AppLang.t("Matcha چینی (Baker؛ وکودر خودکار گرفته می‌شود)", "Matcha Chinese (Baker; the vocoder is fetched automatically)"), true)
    )

    private const val PREFS = "tts_repos"
    private const val KEY = "custom"
    private const val KEY_TOKEN = "gh_token"

    /**
     * توکن GitHub اختیاری کاربر: بدون آن GitHub ساعتی فقط ۶۰ درخواست API می‌دهد، با آن ۵٬۰۰۰. توکن فقط در حافظهٔ خصوصی برنامه
     * می‌ماند و فقط به api.github.com فرستاده می‌شود (هرگز به Hugging Face یا جای دیگر).
     */
    fun githubToken(ctx: Context): String = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_TOKEN, "").orEmpty()

    fun setGithubToken(ctx: Context, token: String) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_TOKEN, token.trim()).apply()
    }

    /** مقدار سرآیند Authorization برای [url]؛ null = نباید فرستاده شود (توکن خالی یا میزبان غیر از api.github.com). */
    internal fun authHeader(url: String, token: String): String? {
        if (token.isBlank()) return null
        val host = try { URL(url).host } catch (_: Exception) { return null }
        return if (host == "api.github.com") "Bearer " + token.trim() else null
    }

    fun customRepos(ctx: Context): List<Spec> =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "").orEmpty()
            .split('\n').mapNotNull { parseSpec(it) }

    fun allRepos(ctx: Context): List<Spec> = BUILTIN + customRepos(ctx)

    /** true = افزوده شد؛ false = تکراری. */
    fun addCustom(ctx: Context, spec: Spec): Boolean {
        val cur = customRepos(ctx)
        val dup = (BUILTIN + cur).any { it.stored() == spec.stored() }
        if (dup) return false
        save(ctx, cur + Spec(spec.source, spec.owner, spec.name, spec.tags))
        return true
    }

    fun removeCustom(ctx: Context, spec: Spec) {
        save(ctx, customRepos(ctx).filter { it.stored() != spec.stored() })
    }

    private fun save(ctx: Context, list: List<Spec>) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, list.joinToString("\n") { it.stored() }).apply()
    }

    // ───────────────────────── خواندن ورودی کاربر ─────────────────────────

    private val hfUrl = Regex("^https?://(?:www\\.)?huggingface\\.co/(?:models/)?([\\w.-]+)/([\\w.-]+)")
    private val ghUrl = Regex("^https?://(?:www\\.)?github\\.com/([\\w.-]+)/([\\w.-]+?)(?:\\.git)?(?:[/?#].*)?$")
    private val ghTag = Regex("/releases/tag/([^/?#]+)")
    private val plain = Regex("^([\\w.-]+)/([\\w.-]+)$")

    /** «owner/repo»، نشانی GitHub/Hugging Face، «gh:…» یا «hf:…» ← مشخصات مخزن؛ نامعتبر = null. */
    fun parseSpec(input: String): Spec? {
        val t = input.trim()
        if (t.isEmpty()) return null
        hfUrl.find(t)?.let { return Spec(Source.HF, it.groupValues[1], it.groupValues[2].removeSuffix(".git")) }
        ghUrl.find(t)?.let {
            val tag = ghTag.find(t)?.groupValues?.get(1)
            return Spec(Source.GITHUB, it.groupValues[1], it.groupValues[2], if (tag != null) listOf(tag) else emptyList())
        }
        var src = Source.GITHUB
        var body = t
        if (t.startsWith("hf:")) { src = Source.HF; body = t.removePrefix("hf:") } else if (t.startsWith("gh:")) body = t.removePrefix("gh:")
        val tags = if (body.contains('@')) body.substringAfter('@').split(',').filter { it.isNotBlank() } else emptyList()
        val m = plain.find(body.substringBefore('@')) ?: return null
        return Spec(src, m.groupValues[1], m.groupValues[2], tags)
    }

    // ───────────────────────── تشخیص نوع فایل‌ها ─────────────────────────

    private val archiveExt = listOf(".tar.bz2", ".tar.gz", ".tgz", ".zip")

    fun isArchive(name: String): Boolean = archiveExt.any { name.endsWith(it, ignoreCase = true) }

    /** وکودر Matcha: فایل .onnx با نام hifigan / vocos / vocoder. */
    fun isVocoderName(name: String): Boolean {
        val n = name.lowercase()
        return n.endsWith(".onnx") && (n.contains("hifigan") || n.contains("vocos") || n.contains("vocoder"))
    }

    fun archiveId(name: String): String {
        var n = name
        for (e in archiveExt) if (n.endsWith(e, ignoreCase = true)) { n = n.dropLast(e.length); break }
        return n.removePrefix("vits-piper-").ifBlank { name }
    }

    /** برچسب خانوادهٔ مدل از روی نام بسته (فقط برای نمایش؛ نصب از روی محتوا تشخیص می‌دهد). */
    fun familyLabel(name: String): String {
        val n = name.lowercase()
        return when {
            n.startsWith("vits-piper-") -> "Piper"
            n.contains("kokoro") -> "Kokoro"
            n.contains("matcha") -> "Matcha"
            n.contains("kitten") -> "Kitten"
            n.startsWith("vits-") || n.contains("vits") -> "VITS"
            else -> AppLang.t("بسته", "package")
        }
    }

    // ───────────────────────── GitHub ─────────────────────────

    private fun parseAsset(o: JSONObject) = Asset(o.optString("name"), o.optLong("size"), o.optString("browser_download_url"))

    private fun parseRelease(o: JSONObject): Release {
        val arr = o.optJSONArray("assets") ?: JSONArray()
        val assets = (0 until arr.length()).map { parseAsset(arr.getJSONObject(it)) }.filter { it.name.isNotEmpty() && it.url.isNotEmpty() }
        return Release(
            o.optString("tag_name"), o.optString("name").ifBlank { o.optString("tag_name") },
            o.optString("published_at").take(10), assets
        )
    }

    /** پاسخ API: آرایهٔ انتشارها یا یک انتشار. */
    fun parseGithubReleases(text: String): List<Release> {
        val t = text.trim()
        return if (t.startsWith("[")) {
            val a = JSONArray(t)
            (0 until a.length()).map { parseRelease(a.getJSONObject(it)) }
        } else listOf(parseRelease(JSONObject(t)))
    }

    fun itemsFromRelease(r: Release): List<Item> {
        val names = r.assets.associateBy { it.name }
        val out = ArrayList<Item>()
        val where = r.tag + if (r.date.isNotEmpty()) " · ${r.date}" else ""
        for (a in r.assets.sortedBy { it.name.lowercase() }) {
            val low = a.name.lowercase()
            when {
                isArchive(low) -> {
                    if (low.startsWith("espeak-ng-data")) continue
                    out.add(Item(Kind.ARCHIVE, archiveId(a.name), a.name, "${familyLabel(a.name)} · $where", a.size, listOf(a.url)))
                }
                low.endsWith(".onnx") -> {
                    val js = names[a.name + ".json"]
                    if (js != null) {
                        out.add(Item(Kind.RAW_PIPER, a.name.removeSuffix(".onnx"), a.name, "Piper (${AppLang.t("خام", "raw")}) · $where", a.size, listOf(a.url), js.url))
                    } else if (isVocoderName(a.name)) {
                        out.add(Item(Kind.VOCODER, a.name.removeSuffix(".onnx"), a.name, "${AppLang.t("وکودر Matcha", "Matcha vocoder")} · $where", a.size, listOf(a.url)))
                    }
                }
            }
        }
        return out
    }

    // ───────────────────────── Hugging Face ─────────────────────────

    /** پاسخ tree API ← فهرست (مسیر، اندازه) فقط فایل‌ها. اندازهٔ فایل‌های LFS از فیلد lfs.size می‌آید. */
    fun parseHfTree(text: String): List<Pair<String, Long>> {
        val a = JSONArray(text)
        val out = ArrayList<Pair<String, Long>>()
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            if (o.optString("type") != "file") continue
            val size = o.optJSONObject("lfs")?.optLong("size", 0L)?.takeIf { it > 0 } ?: o.optLong("size")
            out.add(o.optString("path") to size)
        }
        return out
    }

    fun hfFileUrl(spec: Spec, branch: String, path: String): String =
        "https://huggingface.co/${spec.owner}/${spec.name}/resolve/$branch/" +
            path.split('/').joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }

    /** مدل‌های یک مخزن Hugging Face از روی فهرست فایل‌ها. */
    fun itemsFromHfTree(spec: Spec, branch: String, files: List<Pair<String, Long>>): List<Item> {
        val size = files.toMap()
        val byDir = files.groupBy { it.first.substringBeforeLast('/', "") }

        // پوشه‌های کامل: tokens.txt + یک .onnx (غیر وکودر) در همان پوشه
        val folderDirs = byDir.filter { (_, list) ->
            list.any { it.first.substringAfterLast('/') == "tokens.txt" } &&
                list.any { it.first.endsWith(".onnx", true) && !isVocoderName(it.first.substringAfterLast('/')) }
        }.keys.toList()
        fun insideFolder(path: String) = folderDirs.any { d -> d.isEmpty() || path.startsWith("$d/") }

        val out = ArrayList<Item>()
        for (d in folderDirs.sorted()) {
            val prefix = if (d.isEmpty()) "" else "$d/"
            val members = files.filter { it.first.startsWith(prefix) && !it.first.substringAfterLast('/').startsWith(".git") }.take(4000)
            val rf = members.map { (p, s) -> RemoteFile(p.removePrefix(prefix), hfFileUrl(spec, branch, p), s) }
            val id = (if (d.isEmpty()) spec.name else d.substringAfterLast('/')).removePrefix("vits-piper-")
            out.add(
                Item(
                    Kind.FOLDER, id, id,
                    "${AppLang.t("پوشهٔ کامل", "complete folder")} · ${rf.size} ${AppLang.t("فایل", "files")}",
                    rf.sumOf { it.size }, listOf(hfFileUrl(spec, branch, prefix + "tokens.txt")), null, rf
                )
            )
        }
        for ((path, sz) in files.sortedBy { it.first.lowercase() }) {
            if (insideFolder(path)) continue
            val name = path.substringAfterLast('/')
            val dir = path.substringBeforeLast('/', "")
            when {
                isArchive(name) -> out.add(Item(Kind.ARCHIVE, archiveId(name), name, "${familyLabel(name)} · $dir", sz, listOf(hfFileUrl(spec, branch, path))))
                name.endsWith(".onnx", true) -> {
                    if (size.containsKey("$path.json")) {
                        out.add(
                            Item(
                                Kind.RAW_PIPER, name.removeSuffix(".onnx"), name,
                                "Piper (${AppLang.t("خام", "raw")}) · $dir", sz,
                                listOf(hfFileUrl(spec, branch, path)), hfFileUrl(spec, branch, "$path.json")
                            )
                        )
                    } else if (isVocoderName(name)) {
                        out.add(Item(Kind.VOCODER, name.removeSuffix(".onnx"), name, "${AppLang.t("وکودر Matcha", "Matcha vocoder")} · $dir", sz, listOf(hfFileUrl(spec, branch, path))))
                    }
                }
            }
        }
        return out
    }

    /** جستجو: همهٔ واژه‌های جستجو باید در نام/جزئیات باشند. */
    fun matches(item: Item, query: String): Boolean {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return true
        val hay = (item.id + " " + item.title + " " + item.detail).lowercase()
        return q.split(Regex("\\s+")).all { hay.contains(it) }
    }

    // ───────────────────────── شبکه (با کش) ─────────────────────────

    private const val TTL_MS = 30L * 60_000L
    private const val MAX_BYTES = 40_000_000

    private class Page(val body: String, val link: String?, val stale: Boolean)

    private fun cacheFile(ctx: Context, url: String): File {
        val h = MessageDigest.getInstance("SHA-1").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }
        return File(File(ctx.cacheDir, "tts_repos").apply { mkdirs() }, "$h.txt")
    }

    private fun fetch(url: String, token: String): Page {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 40_000
        conn.setRequestProperty("User-Agent", "persian-keyboard")
        conn.setRequestProperty("Accept", "application/vnd.github+json, application/json")
        authHeader(url, token)?.let { conn.setRequestProperty("Authorization", it) }
        try {
            val code = conn.responseCode
            if (code != 200) throw IOException("HTTP $code")
            val out = ByteArrayOutputStream()
            conn.inputStream.use { ins ->
                val buf = ByteArray(32 * 1024)
                while (true) {
                    val n = ins.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > MAX_BYTES) throw IOException("too large")
                }
            }
            return Page(out.toString("UTF-8"), conn.getHeaderField("Link"), false)
        } finally {
            conn.disconnect()
        }
    }

    private fun get(ctx: Context, url: String, force: Boolean): Page {
        val f = cacheFile(ctx, url)
        fun read(stale: Boolean): Page {
            val txt = f.readText()
            val nl = txt.indexOf('\n')
            val head = if (nl >= 0) txt.substring(0, nl) else ""
            return Page(if (nl >= 0) txt.substring(nl + 1) else txt, head.removePrefix("LINK:").ifBlank { null }, stale)
        }
        if (!force && f.isFile && System.currentTimeMillis() - f.lastModified() < TTL_MS) return read(false)
        return try {
            val p = fetch(url, githubToken(ctx))
            f.writeText("LINK:" + (p.link ?: "") + "\n" + p.body)
            p
        } catch (e: IOException) {
            if (f.isFile) read(true) else throw e
        }
    }

    private fun friendly(e: Exception): String {
        val m = e.message ?: e.toString()
        return when {
            m.contains("HTTP 404") -> AppLang.t("مخزن پیدا نشد (یا خصوصی است).", "Repository not found (or it is private).")
            m.contains("HTTP 401") -> AppLang.t("مخزن خصوصی است.", "The repository is private.")
            m.contains("HTTP 403") || m.contains("HTTP 429") -> AppLang.t(
                "محدودیت تعداد درخواست (GitHub بدون توکن ساعتی ۶۰ درخواست می‌دهد). یک توکن رایگان در «مخازن مدل ← 🔑 توکن GitHub» بگذارید یا کمی بعد دوباره امتحان کنید.",
                "Rate-limited (GitHub allows 60 requests per hour without a token). Add a free token in “Model stores → 🔑 GitHub token”, or try again later."
            )
            m.contains("too large") -> AppLang.t("پاسخ مخزن خیلی بزرگ است.", "The repository response is too large.")
            else -> AppLang.t("اتصال ناموفق بود: ", "Connection failed: ") + m
        }
    }

    /** آدرس صفحهٔ بعد از سرآیند Link (cursor) یا null. */
    fun nextLink(link: String?): String? {
        if (link.isNullOrBlank()) return null
        val m = Regex("<([^>]+)>;\\s*rel=\"next\"").find(link) ?: return null
        return m.groupValues[1]
    }

    /** فهرست مدل‌های یک مخزن. روی نخ پس‌زمینه صدا بزنید. */
    fun list(ctx: Context, spec: Spec, force: Boolean): Listing {
        return try {
            if (spec.source == Source.GITHUB) listGithub(ctx, spec, force) else listHf(ctx, spec, force)
        } catch (e: Exception) {
            Listing(emptyList(), "", friendly(e), false)
        }
    }

    private fun listGithub(ctx: Context, spec: Spec, force: Boolean): Listing {
        var stale = false
        val releases = ArrayList<Release>()
        if (spec.tags.isNotEmpty()) {
            for (t in spec.tags) {
                val p = get(ctx, "https://api.github.com/repos/${spec.owner}/${spec.name}/releases/tags/${URLEncoder.encode(t, "UTF-8")}", force)
                stale = stale || p.stale
                releases.addAll(parseGithubReleases(p.body))
            }
        } else {
            val p = get(ctx, "https://api.github.com/repos/${spec.owner}/${spec.name}/releases?per_page=20", force)
            stale = p.stale
            releases.addAll(parseGithubReleases(p.body))
        }
        val items = releases.sortedByDescending { it.date }.flatMap { itemsFromRelease(it) }.take(3000)
        return Listing(items, releases.maxOfOrNull { it.date }.orEmpty(), null, stale)
    }

    private fun listHf(ctx: Context, spec: Spec, force: Boolean): Listing {
        var stale = false
        var updated = ""
        try {
            val info = get(ctx, "https://huggingface.co/api/models/${spec.owner}/${spec.name}", force)
            stale = info.stale
            updated = JSONObject(info.body).optString("lastModified").take(10)
        } catch (_: Exception) {
            // تاریخ اختیاری است
        }
        val branch = "main"
        val files = ArrayList<Pair<String, Long>>()
        var url: String? = "https://huggingface.co/api/models/${spec.owner}/${spec.name}/tree/$branch?recursive=true"
        var pages = 0
        while (url != null && pages < 10) {
            val p = get(ctx, url, force)
            stale = stale || p.stale
            files.addAll(parseHfTree(p.body))
            url = nextLink(p.link)
            pages++
        }
        return Listing(itemsFromHfTree(spec, branch, files), updated, null, stale)
    }
}
