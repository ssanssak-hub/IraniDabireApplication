package com.example.persianfontkeyboard

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale

/**
 * مخزن پک‌های ایموجی (بدون نیاز به توکن ربات تلگرام).
 *
 * هر پک یک فایل ZIP در پوشهٔ emoji-packs مخزن است (فایل‌های tgs / json / webp / gif / png و اختیاری pack.json با
 * عنوان و ایموجی جایگزین). نام فایل بدون پسوند = شناسهٔ پک؛ پس اگر پیامی ایموجی از پکی بفرستد که در گوشی نیست،
 * برنامه می‌تواند همان پک را بی‌صدا از مخزن بگیرد. فهرست از catalog.json (اگر باشد) یا از فهرست خود گیت‌هاب خوانده می‌شود.
 *
 * ساختار catalog.json:
 *   {"packs":[{"id":"my_pack","title":"عنوان","file":"my_pack.zip","count":24,"size":123456,"sha256":"…","animated":true}]}
 */
object AnimEmojiRepo {

    const val DEFAULT_BASE = "https://raw.githubusercontent.com/ssanssak-hub/Ancient-Iranian-script-download-/main/emoji-packs/"
    private const val API_URL = "https://api.github.com/repos/ssanssak-hub/Ancient-Iranian-script-download-/contents/emoji-packs?ref=main"
    const val PAGE_URL = "https://github.com/ssanssak-hub/Ancient-Iranian-script-download-/tree/main/emoji-packs"
    private const val MAX_ZIP = 40L * 1024 * 1024

    class RemotePack(
        val id: String,
        val title: String,
        val file: String,
        val size: Long,
        val count: Int,
        val animated: Boolean,
        val sha256: String,
        val gitSha: String
    ) {
        /** شناسهٔ نسخه؛ در pack.json محلی هم به همین شکل ذخیره می‌شود. */
        val tag: String get() = if (sha256.isNotEmpty()) sha256.lowercase(Locale.ROOT) else if (gitSha.isNotEmpty()) "git:" + gitSha.lowercase(Locale.ROOT) else ""
    }

    enum class Status { NOT_INSTALLED, UP_TO_DATE, UPDATE_AVAILABLE }

    @Volatile private var cached: List<RemotePack>? = null
    @Volatile private var cachedAt = 0L

    fun base(c: Context): String = AnimEmojiStore.repoBase(c).ifBlank { DEFAULT_BASE }.let { if (it.endsWith("/")) it else "$it/" }

    fun cachedCatalog(): List<RemotePack> = cached ?: emptyList()
    fun lastCheckAt(): Long = cachedAt

    private fun bust() = "?t=" + (System.currentTimeMillis() / 60000L)

    /** فهرست پک‌های مخزن (روی نخ پس‌زمینه). */
    fun fetchCatalog(c: Context): List<RemotePack> {
        val b = base(c)
        var last: Exception? = null
        try {
            val txt = String(AnimEmojiImporter.http(b + "catalog.json" + bust(), 2L * 1024 * 1024), Charsets.UTF_8)
            val arr = JSONObject(txt).getJSONArray("packs")
            val out = ArrayList<RemotePack>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val file = o.optString("file", o.optString("id") + ".zip")
                if (!isSafe(file)) continue
                val id = AnimEmojiStore.normalizeId(o.optString("id", file.substringBeforeLast('.')))
                out.add(RemotePack(id, o.optString("title", id), file, o.optLong("size", -1L), o.optInt("count", 0), o.optBoolean("animated", true), o.optString("sha256", ""), ""))
            }
            if (out.isNotEmpty()) return done(out)
        } catch (e: Exception) { last = e }
        if (AnimEmojiStore.repoBase(c).isBlank()) {
            try {
                val arr = JSONArray(String(AnimEmojiImporter.http(API_URL, 2L * 1024 * 1024), Charsets.UTF_8))
                val out = ArrayList<RemotePack>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val name = o.optString("name")
                    if (o.optString("type") != "file" || !name.endsWith(".zip", true) || !isSafe(name)) continue
                    val id = AnimEmojiStore.normalizeId(name.substringBeforeLast('.'))
                    out.add(RemotePack(id, id, name, o.optLong("size", -1L), 0, true, "", o.optString("sha", "")))
                }
                return done(out)
            } catch (e: Exception) { last = e }
        }
        throw IllegalStateException(AppLang.t("اتصال به مخزن پک‌های ایموجی برقرار نشد", "Couldn't connect to the emoji packs repository") + (last?.message?.let { ": $it" } ?: ""))
    }

    private fun done(l: List<RemotePack>): List<RemotePack> { cached = l; cachedAt = System.currentTimeMillis(); return l }

    private fun isSafe(name: String) = name.isNotBlank() && !name.contains('/') && !name.contains('\\') && !name.contains("..") && name.endsWith(".zip", true)

    fun statusOf(c: Context, r: RemotePack): Status {
        val local = AnimEmojiStore.pack(c, r.id) ?: return Status.NOT_INSTALLED
        if (r.tag.isEmpty() || local.tag.isEmpty()) return Status.UP_TO_DATE
        return if (local.tag == r.tag) Status.UP_TO_DATE else Status.UPDATE_AVAILABLE
    }

    private fun gitBlobSha(b: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-1")
        md.update("blob ${b.size}\u0000".toByteArray(Charsets.UTF_8)); md.update(b)
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /** دانلود، بررسی چک‌سام و نصب. */
    fun install(c: Context, r: RemotePack, progress: (Int, Int) -> Unit = { _, _ -> }): AnimEmojiImporter.Result {
        val app = c.applicationContext
        val bytes = try {
            AnimEmojiImporter.http(base(app) + URLEncoder.encode(r.file, "UTF-8").replace("+", "%20") + bust(), MAX_ZIP)
        } catch (e: Exception) {
            return AnimEmojiImporter.Result.Fail(AppLang.t("دانلود پک ناموفق بود: ", "Downloading the pack failed: ") + (e.message ?: ""))
        }
        val bad = when {
            r.sha256.isNotEmpty() -> !FontMeta.sha256(bytes).equals(r.sha256, true)
            r.gitSha.isNotEmpty() -> !gitBlobSha(bytes).equals(r.gitSha, true)
            else -> false
        }
        if (bad) return AnimEmojiImporter.Result.Fail(AppLang.t("چک‌سام پک با فهرست مخزن نمی‌خواند؛ کمی بعد دوباره تلاش کنید.", "The pack checksum doesn't match the repository list; try again later."))
        return AnimEmojiImporter.importZip(app, bytes, r.id, r.title, "repo", r.tag, progress)
    }

    /** پکی که در پیام دیده شده و در گوشی نیست؛ اگر در مخزن بود نصب می‌شود. true = نصب شد. */
    fun installById(c: Context, id: String): Boolean {
        val app = c.applicationContext
        val list = cached ?: try { fetchCatalog(app) } catch (_: Exception) { return false }
        val r = list.firstOrNull { it.id.equals(id, true) } ?: return false
        return install(app, r) is AnimEmojiImporter.Result.Ok
    }
}
