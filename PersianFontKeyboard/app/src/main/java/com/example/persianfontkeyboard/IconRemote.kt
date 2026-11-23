package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import android.util.LruCache
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/**
 * ارتباط با پوشهٔ آیکون‌های مخزن عمومی (فقط خواندن):
 *   https://github.com/ssanssak-hub/Ancient-Iranian-script-download-/tree/main/iconapp
 *
 * فهرست و نسخهٔ آیکون‌ها از iconapp/icons-manifest.json خوانده می‌شود (workflow مخزن می‌سازد).
 * اگر آن فایل نبود، فهرست از GitHub API گرفته می‌شود (نسخه نامشخص؛ تغییر با hash گیت تشخیص داده می‌شود).
 * فایل‌ها عکس (هر فرمتی) یا zip (بسته) هستند؛ دانلود با SHA-256 فهرست تطبیق داده می‌شود.
 */
object IconRemote {

    private const val TAG = "IconRemote"
    const val REPO = "ssanssak-hub/Ancient-Iranian-script-download-"
    const val BASE_URL = "https://raw.githubusercontent.com/$REPO/main/iconapp/"
    const val API_URL = "https://api.github.com/repos/$REPO/contents/iconapp"
    private const val MANIFEST = "icons-manifest.json"
    private const val CACHE_FILE = "catalog.json"
    const val MAX_FILE_BYTES = 40L * 1024L * 1024L
    private const val MAX_MANIFEST_BYTES = 4L * 1024L * 1024L

    enum class Kind { ICON, PACK }

    class Member(val id: String, val entry: String, val version: Int, val sha: String, val title: String)

    class RemoteItem(
        val kind: Kind,
        val id: String,
        val file: String,
        val titleFa: String,
        val titleEn: String,
        val version: Int,
        /** sha256 (۶۴ هگز) یا «git:…» یا «v<n>». */
        val sig: String,
        val size: Long,
        val members: List<Member>
    ) {
        val title: String get() = AppLang.t(titleFa.ifBlank { id }, titleEn.ifBlank { titleFa.ifBlank { id } })
        val hasVersionInfo: Boolean get() = version > 0
        val isSha256: Boolean get() = sig.length == 64 && sig.all { it in '0'..'9' || it in 'a'..'f' }
    }

    class Catalog(val items: List<RemoteItem>, val fromManifest: Boolean)

    class FetchException(message: String, cause: Throwable? = null) : Exception(message, cause)

    // ---------------------------------------------------------------- فهرست

    fun fetchCatalog(): Catalog {
        var last: Exception? = null
        try {
            val items = parseManifest(getText(BASE_URL + MANIFEST + bust()))
            if (items != null) return Catalog(items, true)
        } catch (e: Exception) {
            last = e
            Log.w(TAG, "manifest unavailable: ${e.message}")
        }
        try {
            return Catalog(fetchViaApi(), false)
        } catch (e: Exception) {
            last = e
            Log.w(TAG, "api listing failed: ${e.message}")
        }
        throw FetchException(
            AppLang.t(
                "اتصال به مخزن آیکون‌ها برقرار نشد. اینترنت خود را بررسی کنید.",
                "Couldn't connect to the icons repository. Check your internet."
            ), last
        )
    }

    private fun isSafePath(p: String, wantZip: Boolean): Boolean {
        if (p.isBlank() || p.length > 200 || p.startsWith("/") || p.contains('\\') || p.contains("..")) return false
        if (p.split('/').any { it.isEmpty() }) return false
        val ext = IconProcessor.extOf(p)
        return if (wantZip) ext == "zip" else ext in IconProcessor.IMAGE_EXT
    }

    fun parseManifest(text: String): List<RemoteItem>? {
        return try {
            val root = JSONObject(text)
            val out = ArrayList<RemoteItem>()
            val icons = root.optJSONArray("icons") ?: JSONArray()
            for (i in 0 until icons.length()) {
                val o = icons.optJSONObject(i) ?: continue
                val file = o.optString("file")
                if (!isSafePath(file, false)) continue
                val id = IconStore.safeId(o.optString("id").ifBlank { file })
                out += RemoteItem(
                    Kind.ICON, id, file, o.optString("title"), o.optString("title_en"),
                    o.optInt("version", 0), sigOf(o), o.optLong("size", -1L), emptyList()
                )
            }
            val packs = root.optJSONArray("packs") ?: JSONArray()
            for (i in 0 until packs.length()) {
                val o = packs.optJSONObject(i) ?: continue
                val file = o.optString("file")
                if (!isSafePath(file, true)) continue
                val id = IconStore.safeId(o.optString("id").ifBlank { file })
                val ms = ArrayList<Member>()
                val arr = o.optJSONArray("icons") ?: JSONArray()
                for (j in 0 until arr.length()) {
                    val m = arr.optJSONObject(j) ?: continue
                    val mid = m.optString("id")
                    if (mid.isEmpty()) continue
                    ms += Member(mid, m.optString("entry"), m.optInt("version", 0), m.optString("sha256").lowercase(Locale.ROOT), m.optString("title"))
                }
                out += RemoteItem(
                    Kind.PACK, id, file, o.optString("title"), o.optString("title_en"),
                    o.optInt("version", 0), sigOf(o), o.optLong("size", -1L), ms
                )
            }
            out
        } catch (_: Exception) {
            null
        }
    }

    private fun sigOf(o: JSONObject): String {
        val sha = o.optString("sha256").lowercase(Locale.ROOT)
        if (sha.isNotEmpty()) return sha
        val s = o.optString("sig")
        return if (s.isNotEmpty()) s else "v${o.optInt("version", 0)}"
    }

    fun toJson(items: List<RemoteItem>): String {
        val icons = JSONArray()
        val packs = JSONArray()
        for (it in items) {
            val o = JSONObject().put("id", it.id).put("file", it.file).put("title", it.titleFa).put("title_en", it.titleEn)
                .put("version", it.version).put("size", it.size)
            if (it.isSha256) o.put("sha256", it.sig) else o.put("sig", it.sig)
            if (it.kind == Kind.PACK) {
                val ms = JSONArray()
                for (m in it.members) ms.put(JSONObject().put("id", m.id).put("entry", m.entry).put("version", m.version).put("sha256", m.sha).put("title", m.title))
                o.put("icons", ms)
                packs.put(o)
            } else icons.put(o)
        }
        return JSONObject().put("schema", 1).put("icons", icons).put("packs", packs).toString()
    }

    private fun fetchViaApi(): List<RemoteItem> {
        val text = String(httpGet(API_URL, MAX_MANIFEST_BYTES, null, github = true), Charsets.UTF_8)
        val arr = JSONArray(text)
        val out = ArrayList<RemoteItem>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optString("type") != "file") continue
            val name = o.optString("name")
            val sig = "git:" + o.optString("sha")
            val size = o.optLong("size", -1L)
            when {
                isSafePath(name, true) -> out += RemoteItem(Kind.PACK, IconStore.safeId(name), name, "", "", 0, sig, size, emptyList())
                isSafePath(name, false) -> out += RemoteItem(Kind.ICON, IconStore.safeId(name), name, "", "", 0, sig, size, emptyList())
            }
        }
        return out
    }

    // ---------------------------------------------------------------- کش فهرست (نمایش آفلاین)

    fun saveCache(ctx: Context, items: List<RemoteItem>) {
        try {
            File(IconStore.dir(ctx), CACHE_FILE).writeText(toJson(items), Charsets.UTF_8)
        } catch (_: Exception) {
        }
    }

    fun loadCache(ctx: Context): List<RemoteItem>? {
        return try {
            val f = File(IconStore.dir(ctx), CACHE_FILE)
            if (f.isFile) parseManifest(f.readText(Charsets.UTF_8)) else null
        } catch (_: Exception) {
            null
        }
    }

    // ---------------------------------------------------------------- دانلود

    fun download(item: RemoteItem, onProgress: (Long, Long) -> Unit): ByteArray {
        val bytes = httpGet(BASE_URL + encodePath(item.file) + bust(), MAX_FILE_BYTES, { d, t ->
            onProgress(d, if (t > 0L) t else item.size)
        })
        if (item.isSha256 && !IconStore.sha256Hex(bytes).equals(item.sig, ignoreCase = true)) {
            throw FetchException(
                AppLang.t(
                    "چک‌سام فایل با فهرست مخزن نمی‌خواند؛ شاید مخزن همین حالا در حال به‌روزرسانی است. کمی بعد دوباره تلاش کنید.",
                    "The file checksum doesn't match the repository list; the repository may be updating right now. Try again a little later."
                )
            )
        }
        return bytes
    }

    // ---------------------------------------------------------------- پیش‌نمایش (کش دیسکی + حافظه)

    private val thumbs = object : LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 16).toInt().coerceAtLeast(2 * 1024 * 1024)
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    private fun thumbKey(item: RemoteItem, px: Int) = "${item.file}:${item.sig}@$px"

    fun cachedThumb(item: RemoteItem, px: Int): Bitmap? = thumbs.get(thumbKey(item, px))

    fun thumb(ctx: Context, item: RemoteItem, px: Int): Bitmap? {
        if (item.kind == Kind.PACK) return null
        val k = thumbKey(item, px)
        thumbs.get(k)?.let { return it }
        val bmp = try {
            IconProcessor.preview(cachedBytes(ctx, item), px)
        } catch (_: Throwable) {
            null
        } ?: return null
        thumbs.put(k, bmp)
        return bmp
    }

    private fun fileKey(file: String) = file.replace('/', '_').replace('.', '_').replace(Regex("[^A-Za-z0-9_\\-]"), "_")

    private fun cachedBytes(ctx: Context, item: RemoteItem): ByteArray {
        val dir = File(ctx.applicationContext.cacheDir, "icon_remote").apply { mkdirs() }
        val prefix = fileKey(item.file) + "."
        val f = File(dir, prefix + item.sig.replace(Regex("[^A-Za-z0-9]"), "").takeLast(16))
        if (f.isFile && f.length() > 0L) return f.readBytes()
        val bytes = httpGet(BASE_URL + encodePath(item.file) + bust(), 8L * 1024L * 1024L, null)
        dir.listFiles()?.filter { it.name.startsWith(prefix) }?.forEach { it.delete() }
        f.writeBytes(bytes)
        return bytes
    }

    // ---------------------------------------------------------------- HTTP

    private fun bust(): String = "?t=" + (System.currentTimeMillis() / 60000L)

    private fun encodePath(p: String): String =
        p.split('/').joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }

    private fun getText(url: String): String = String(httpGet(url, MAX_MANIFEST_BYTES, null), Charsets.UTF_8)

    private fun httpGet(url: String, maxBytes: Long, onProgress: ((Long, Long) -> Unit)?, github: Boolean = false): ByteArray {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "GET"
            conn.connectTimeout = 15000
            conn.readTimeout = 30000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", "DabireIrani-App")
            conn.setRequestProperty("Cache-Control", "no-cache")
            if (github) conn.setRequestProperty("Accept", "application/vnd.github+json")
            val code = conn.responseCode
            if (code != 200) throw FetchException(AppLang.t("پاسخ سرور: $code", "Server response: $code"))
            val total = conn.contentLengthLong
            if (total > maxBytes) throw FetchException(AppLang.t("حجم فایل بیش از حد مجاز است", "The file is larger than allowed"))
            val out = ByteArrayOutputStream(if (total in 1L..maxBytes) total.toInt() else 64 * 1024)
            conn.inputStream.use { input ->
                val buf = ByteArray(32 * 1024)
                var done = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    done += n
                    if (done > maxBytes) throw FetchException(AppLang.t("حجم فایل بیش از حد مجاز است", "The file is larger than allowed"))
                    out.write(buf, 0, n)
                    onProgress?.invoke(done, total)
                }
            }
            return out.toByteArray()
        } finally {
            conn.disconnect()
        }
    }
}
