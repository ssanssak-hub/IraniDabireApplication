package com.example.persianfontkeyboard.translate

import android.content.Context
import com.example.persianfontkeyboard.AppLang
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/**
 * گرفتن فایل‌های زبان از پروژه‌های دیگر: GitHub و Hugging Face (مخزن مدل یا دیتاست) یا هر لینک مستقیم HTTPS.
 *
 * لینک‌های پذیرفته‌شده:
 *  • https://github.com/کاربر/مخزن   (یا /tree/شاخه/پوشه  یا /blob/شاخه/فایل)
 *  • https://raw.githubusercontent.com/…
 *  • https://huggingface.co/کاربر/مخزن   و   https://huggingface.co/datasets/کاربر/مخزن   (یا /tree/ و /blob/ و /resolve/)
 *  • مخفف‌ها:  gh:کاربر/مخزن     hf:کاربر/مخزن     hfd:کاربر/مخزن (دیتاست)
 *  • هر لینک مستقیم https به یک فایل
 *
 * دانلود قابل‌ادامه است (Range)، نشانی‌های تغییرمسیر را دستی دنبال می‌کند و توکن را فقط به همان میزبان می‌فرستد.
 */
object TranslateSources {

    /** یک مورد در فهرست پوشه. */
    class Item(val name: String, val path: String, val size: Long, val dir: Boolean, val url: String?)

    sealed class Target {
        class File(val url: String, val name: String) : Target()
        class GhDir(val owner: String, val repo: String, val branch: String?, val path: String) : Target()
        class HfDir(val dataset: Boolean, val repo: String, val rev: String, val path: String) : Target()
    }

    class Listing(val title: String, val items: List<Item>, val hiddenModels: Int, val hiddenOther: Int, val parent: Target?)

    private val MODEL_EXT = setOf("gguf", "onnx", "safetensors", "bin", "pt", "pth", "ckpt", "h5", "tflite", "model", "spm", "ct2", "npz", "msgpack")

    private fun enc(seg: String) = URLEncoder.encode(seg, "UTF-8").replace("+", "%20")

    private fun encPath(p: String) = p.split('/').filter { it.isNotEmpty() }.joinToString("/") { enc(it) }

    private fun err(fa: String, en: String): Nothing = throw IOException(AppLang.t(fa, en))

    // ───────────────────────── تشخیص لینک ─────────────────────────

    fun parse(ctx: Context, raw: String): Target {
        val s = raw.trim()
        if (s.isEmpty()) err("نشانی خالی است.", "The address is empty.")
        Regex("^(gh|hf|hfd):([\\w.-]+/[\\w.-]+)(?:/(.*))?$", RegexOption.IGNORE_CASE).find(s)?.let { m ->
            val kind = m.groupValues[1].lowercase(Locale.ROOT)
            val repo = m.groupValues[2]
            val path = m.groupValues[3].trim('/')
            return when (kind) {
                "gh" -> Target.GhDir(repo.substringBefore('/'), repo.substringAfter('/'), null, path)
                else -> Target.HfDir(kind == "hfd", repo, "main", path)
            }
        }
        val url = try { URL(if (s.startsWith("http")) s else "https://$s") } catch (_: Exception) { err("نشانی معتبر نیست.", "The address isn't valid.") }
        if (url.protocol != "https") err("فقط نشانی‌های https پذیرفته می‌شوند.", "Only https addresses are accepted.")
        val host = url.host.lowercase(Locale.ROOT)
        val seg = url.path.split('/').filter { it.isNotEmpty() }
        val hfHost = try { URL(TranslateSettings.hfEndpoint(ctx)).host.lowercase(Locale.ROOT) } catch (_: Exception) { "huggingface.co" }

        if (host == "github.com" || host == "www.github.com") {
            if (seg.size < 2) err("نشانی مخزن کامل نیست (کاربر/مخزن).", "The repository address is incomplete (user/repo).")
            val owner = seg[0]
            val repo = seg[1].removeSuffix(".git")
            if (seg.size == 2) return Target.GhDir(owner, repo, null, "")
            val kind = seg[2]
            val branch = seg.getOrNull(3)
            val path = seg.drop(4).joinToString("/")
            return when (kind) {
                "blob", "raw" -> {
                    if (branch == null || path.isEmpty()) err("نشانی فایل کامل نیست.", "The file address is incomplete.")
                    Target.File("https://raw.githubusercontent.com/$owner/$repo/${enc(branch)}/${encPath(path)}", path.substringAfterLast('/'))
                }
                "tree" -> Target.GhDir(owner, repo, branch, path)
                else -> Target.GhDir(owner, repo, null, "")
            }
        }
        if (host == "raw.githubusercontent.com" || host == "gist.githubusercontent.com") {
            return Target.File(url.toString(), seg.lastOrNull() ?: "file")
        }
        if (host == hfHost || host == "huggingface.co" || host == "www.huggingface.co" || host == "hf-mirror.com") {
            var i = 0
            var dataset = false
            if (seg.getOrNull(0) == "datasets") { dataset = true; i = 1 }
            else if (seg.getOrNull(0) == "spaces") err("Space‌ها پشتیبانی نمی‌شوند؛ مخزن مدل یا دیتاست بدهید.", "Spaces aren't supported; give a model or dataset repository.")
            if (seg.size <= i) err("نشانی مخزن کامل نیست.", "The repository address is incomplete.")
            val repo: String
            val rest: List<String>
            val nextSeg = seg.getOrNull(i + 1)
            if (nextSeg == "blob" || nextSeg == "resolve" || nextSeg == "tree" || seg.size == i + 1) {
                repo = seg[i]
                rest = seg.drop(i + 1)
            } else {
                repo = seg[i] + "/" + seg[i + 1]
                rest = seg.drop(i + 2)
            }
            val kind = rest.getOrNull(0)
            val rev = rest.getOrNull(1) ?: "main"
            val path = rest.drop(2).joinToString("/")
            return when (kind) {
                "blob", "resolve" -> {
                    if (path.isEmpty()) err("نشانی فایل کامل نیست.", "The file address is incomplete.")
                    Target.File(hfResolve(ctx, dataset, repo, rev, path), path.substringAfterLast('/'))
                }
                else -> Target.HfDir(dataset, repo, rev, if (kind == "tree") path else "")
            }
        }
        return Target.File(url.toString(), seg.lastOrNull()?.ifBlank { null } ?: "file")
    }

    private fun hfBase(ctx: Context) = TranslateSettings.hfEndpoint(ctx).trimEnd('/')

    private fun hfResolve(ctx: Context, dataset: Boolean, repo: String, rev: String, path: String): String =
        hfBase(ctx) + (if (dataset) "/datasets/" else "/") + repo + "/resolve/" + enc(rev) + "/" + encPath(path)

    fun title(t: Target): String = when (t) {
        is Target.File -> t.name
        is Target.GhDir -> "GitHub · ${t.owner}/${t.repo}" + (t.branch?.let { " @ $it" } ?: "") + (if (t.path.isNotEmpty()) " / ${t.path}" else "")
        is Target.HfDir -> "Hugging Face · ${if (t.dataset) "dataset " else ""}${t.repo} @ ${t.rev}" + (if (t.path.isNotEmpty()) " / ${t.path}" else "")
    }

    private fun parentOf(t: Target): Target? = when (t) {
        is Target.GhDir -> if (t.path.isEmpty()) null else Target.GhDir(t.owner, t.repo, t.branch, t.path.substringBeforeLast('/', ""))
        is Target.HfDir -> if (t.path.isEmpty()) null else Target.HfDir(t.dataset, t.repo, t.rev, t.path.substringBeforeLast('/', ""))
        else -> null
    }

    fun child(t: Target, item: Item): Target = when (t) {
        is Target.GhDir -> Target.GhDir(t.owner, t.repo, t.branch, item.path)
        is Target.HfDir -> Target.HfDir(t.dataset, t.repo, t.rev, item.path)
        else -> t
    }

    // ───────────────────────── هدرها و خطاها ─────────────────────────

    private fun headersFor(ctx: Context, url: String): Map<String, String> {
        val host = try { URL(url).host.lowercase(Locale.ROOT) } catch (_: Exception) { return emptyMap() }
        val h = HashMap<String, String>()
        val hfHost = try { URL(TranslateSettings.hfEndpoint(ctx)).host.lowercase(Locale.ROOT) } catch (_: Exception) { "huggingface.co" }
        if (host == "api.github.com" || host == "raw.githubusercontent.com") {
            val k = TranslateSettings.ghToken(ctx)
            if (k.isNotBlank()) h["Authorization"] = "Bearer $k"
            if (host == "api.github.com") h["Accept"] = "application/vnd.github+json"
        } else if (host == hfHost || host == "huggingface.co") {
            val k = TranslateSettings.hfToken(ctx)
            if (k.isNotBlank()) h["Authorization"] = "Bearer $k"
        }
        return h
    }

    private fun httpError(code: Int, host: String): IOException = IOException(
        when (code) {
            401 -> AppLang.t("دسترسی رد شد (۴۰۱): مخزن خصوصی یا نیازمند توکن است؛ توکن را در «تنظیمات منبع‌ها» بدهید.", "Access denied (401): the repository is private or needs a token; add it in “Source settings”.")
            403, 429 -> AppLang.t("سرور موقتاً درخواست‌ها را محدود کرده یا دسترسی نیست ($code). توکن بدهید یا کمی بعد دوباره امتحان کنید.", "The server is limiting requests or access is denied ($code). Add a token or retry later.")
            404 -> AppLang.t("پیدا نشد (۴۰۴): نشانی، شاخه یا مسیر را بررسی کنید.", "Not found (404): check the address, branch or path.")
            else -> AppLang.t("پاسخ سرور $host: $code", "Server $host answered: $code")
        }
    )

    // ───────────────────────── فهرست پوشه ─────────────────────────

    suspend fun list(ctx: Context, dir: Target): Listing = withContext(Dispatchers.IO) {
        val app = ctx.applicationContext
        val raw = ArrayList<Item>()
        when (dir) {
            is Target.GhDir -> {
                val url = "https://api.github.com/repos/${enc(dir.owner)}/${enc(dir.repo)}/contents/${encPath(dir.path)}" +
                    (dir.branch?.let { "?ref=" + enc(it) } ?: "")
                val r = TranslateHttp.request(url, "GET", headersFor(app, url))
                if (r.code !in 200..299) throw httpError(r.code, "GitHub")
                val arr = try { JSONArray(r.body) } catch (_: Exception) { null }
                    ?: err("این نشانی یک پوشه نیست.", "This address isn't a folder.")
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val isDir = o.optString("type") == "dir"
                    raw.add(Item(o.optString("name"), o.optString("path"), o.optLong("size", 0L), isDir, o.optString("download_url").ifBlank { null }))
                }
            }
            is Target.HfDir -> {
                val url = hfBase(app) + "/api/" + (if (dir.dataset) "datasets/" else "models/") + dir.repo + "/tree/" + enc(dir.rev) +
                    (if (dir.path.isNotEmpty()) "/" + encPath(dir.path) else "")
                val r = TranslateHttp.request(url, "GET", headersFor(app, url))
                if (r.code !in 200..299) throw httpError(r.code, "Hugging Face")
                val arr = try { JSONArray(r.body) } catch (_: Exception) { err("پاسخ Hugging Face خوانده نشد.", "Couldn't read the Hugging Face reply.") }
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val isDir = o.optString("type") == "directory"
                    val p = o.optString("path")
                    val size = o.optJSONObject("lfs")?.optLong("size", 0L)?.takeIf { it > 0 } ?: o.optLong("size", 0L)
                    raw.add(Item(p.substringAfterLast('/'), p, size, isDir, if (isDir) null else hfResolve(app, dir.dataset, dir.repo, dir.rev, p)))
                }
            }
            is Target.File -> raw.add(Item(dir.name, dir.name, 0L, false, dir.url))
        }
        var models = 0
        var other = 0
        val shown = ArrayList<Item>()
        for (it in raw) {
            val ext = it.name.substringAfterLast('.', "").lowercase(Locale.ROOT)
            when {
                it.dir -> shown.add(it)
                ext in PackParser.LIST_EXTENSIONS -> shown.add(it)
                ext in MODEL_EXT -> models++
                else -> other++
            }
        }
        shown.sortWith(compareByDescending<Item> { it.dir }.thenBy { it.name.lowercase(Locale.ROOT) })
        Listing(title(dir), shown, models, other, parentOf(dir))
    }

    // ───────────────────────── دانلود ─────────────────────────

    fun cacheDir(ctx: Context): File = File(ctx.cacheDir, "translate_dl").apply { mkdirs() }

    fun clearCache(ctx: Context) {
        cacheDir(ctx).listFiles()?.forEach { it.delete() }
    }

    /**
     * دانلود با گزارش پیشرفت. [onProgress] (بایت‌های گرفته‌شده، کل بایت‌ها یا -1، سرعت بایت بر ثانیه).
     * اگر نیمه‌کاره قطع شود، دفعهٔ بعد از همان‌جا ادامه می‌دهد. لغو کوروتین فایل نیمه‌کاره را نگه می‌دارد.
     */
    suspend fun download(
        ctx: Context,
        url: String,
        name: String,
        maxBytes: Long = PackParser.MAX_STREAM_BYTES,
        lfsTried: Boolean = false,
        onProgress: (Long, Long, Long) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val app = ctx.applicationContext
        // پیشوندِ برگرفته از نشانی: دو فایل هم‌نام در پوشه‌های مختلف (مثل train.json) روی هم نیفتند و ادامهٔ دانلود هم درست کار کند
        val safe = Integer.toHexString(url.hashCode()) + "_" + name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(70).ifBlank { "file" }
        val part = File(cacheDir(app), "$safe.part")
        val out = File(cacheDir(app), safe)
        var offset = if (part.isFile) part.length() else 0L
        var retried416 = false
        var current = url
        var hops = 0
        var conn: HttpURLConnection = URL(current).openConnection() as HttpURLConnection
        while (true) {
            ensureActive()
            conn = URL(current).openConnection() as HttpURLConnection
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            conn.setRequestProperty("User-Agent", "DabirehIrani/1.0 (Android)")
            for ((k, v) in headersFor(app, current)) conn.setRequestProperty(k, v)
            if (offset > 0) conn.setRequestProperty("Range", "bytes=$offset-")
            val code = try { conn.responseCode } catch (e: IOException) { conn.disconnect(); throw e }
            if (code in 300..399) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank() || ++hops > 6) throw IOException(AppLang.t("تغییر مسیرهای بیش از حد.", "Too many redirects."))
                current = URL(URL(current), loc).toString()
                if (!current.startsWith("https://")) throw IOException(AppLang.t("لینک به نشانی ناامن هدایت شد.", "The link redirected to an insecure address."))
                continue
            }
            if (code == 416 && !retried416) {
                conn.disconnect()
                part.delete()
                offset = 0L
                retried416 = true
                continue
            }
            if (code != 200 && code != 206) {
                val host = conn.url.host
                conn.disconnect()
                throw httpError(code, host)
            }
            break
        }
        try {
            val type = (conn.contentType ?: "").lowercase(Locale.ROOT)
            if (type.startsWith("text/html")) {
                throw IOException(AppLang.t("این لینک یک صفحهٔ وب است نه فایل؛ لینک «Raw» یا «Download» فایل را بدهید.", "This link is a web page, not a file; use the file's “Raw” or “Download” link."))
            }
            val append = conn.responseCode == 206 && offset > 0
            if (!append) offset = 0L
            val total: Long = run {
                val cr = conn.getHeaderField("Content-Range")
                if (append && cr != null && cr.contains('/')) cr.substringAfter('/').toLongOrNull() ?: -1L
                else conn.contentLengthLong.let { if (it >= 0) it + offset else -1L }
            }
            if (total > maxBytes) throw IOException(AppLang.t("فایل بزرگ‌تر از حد مجاز (${maxBytes / 1_048_576} مگابایت) است.", "The file exceeds the limit (${maxBytes / 1_048_576} MB)."))
            val free = app.cacheDir.usableSpace
            if (total > 0 && total - offset > free - 30L * 1024 * 1024) throw IOException(AppLang.t("فضای خالی گوشی کافی نیست.", "There isn't enough free space on the phone."))
            var done = offset
            var windowStart = System.currentTimeMillis()
            var windowBytes = 0L
            var bps = 0L
            var lastEmit = 0L
            conn.inputStream.use { ins ->
                FileOutputStream(part, append).use { fos ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        ensureActive()
                        val n = ins.read(buf)
                        if (n < 0) break
                        fos.write(buf, 0, n)
                        done += n
                        windowBytes += n
                        if (done > maxBytes) throw IOException(AppLang.t("فایل بزرگ‌تر از حد مجاز است.", "The file exceeds the limit."))
                        val now = System.currentTimeMillis()
                        if (now - windowStart >= 1000) {
                            bps = windowBytes * 1000 / (now - windowStart)
                            windowStart = now
                            windowBytes = 0
                        }
                        if (now - lastEmit >= 200) {
                            lastEmit = now
                            onProgress(done, total, bps)
                        }
                    }
                }
            }
            onProgress(done, total, bps)
            if (total > 0 && done < total) throw IOException(AppLang.t("دانلود ناقص ماند؛ دوباره امتحان کنید تا ادامه یابد.", "The download was cut short; try again to resume."))
        } finally {
            conn.disconnect()
        }
        if (out.exists()) out.delete()
        if (!part.renameTo(out)) {
            part.copyTo(out, overwrite = true)
            part.delete()
        }
        // فایل بزرگِ Git LFS در raw.githubusercontent.com فقط یک «اشاره‌گر» کوچک است؛ نسخهٔ واقعی را از media.githubusercontent.com می‌گیریم
        if (!lfsTried && out.length() < 600) {
            val head = try { out.readText(Charsets.UTF_8) } catch (_: Throwable) { "" }
            if (PackLfs.isPointer(head)) {
                val media = PackLfs.mediaUrl(url)
                if (media != null) {
                    out.delete()
                    return@withContext download(ctx, media, name, maxBytes, true, onProgress)
                }
            }
        }
        out
    }
}
