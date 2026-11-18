package com.example.persianfontkeyboard

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/**
 * «ربات مرکزی»: سرور خودتان (پوشهٔ central-bot، Cloudflare Worker) که توکن ربات را دارد و پک‌های تلگرام را
 * کش می‌کند. کاربر هیچ توکنی نمی‌خواهد؛ اپ فقط نام پک را می‌دهد.
 *
 * ترتیب منبع‌ها هنگام نصب پک: مخزن پک‌ها ← ربات مرکزی ← ربات شخصی کاربر (توکن خودش).
 */
object AnimEmojiServer {

    fun base(c: Context): String = AnimEmojiStore.serverBase(c)
    fun enabled(c: Context): Boolean = base(c).startsWith("https://")

    private fun headers(c: Context): Map<String, String> =
        AnimEmojiStore.serverKey(c).let { if (it.isBlank()) emptyMap() else mapOf("X-App-Key" to it) }

    /** آزمایش اتصال؛ پیام آمادهٔ نمایش. */
    fun ping(c: Context): String {
        val b = base(c)
        if (!b.startsWith("https://")) return AppLang.t("آدرس باید با https:// شروع شود", "The address must start with https://")
        return try {
            val ok = String(AnimEmojiImporter.http("$b/v1/health", 1024, headers(c)), Charsets.UTF_8).trim() == "ok"
            if (ok) AppLang.t("اتصال برقرار است", "Connection OK") else AppLang.t("پاسخ نامعتبر از سرور", "Invalid response from the server")
        } catch (e: Exception) {
            AppLang.t("اتصال ناموفق: ", "Connection failed: ") + AnimEmojiImporter.redact(e.message ?: "")
        }
    }

    /** پک را از سرور می‌گیرد و نصب می‌کند (فایل‌ها ۴تا ۴تا موازی). */
    fun install(c: Context, packId: String, kind: String = AnimEmojiStore.KIND_EMOJI, progress: (Int, Int) -> Unit): AnimEmojiImporter.Result {
        val app = c.applicationContext
        if (!enabled(app)) return AnimEmojiImporter.Result.Fail(AppLang.t("ربات مرکزی تنظیم نشده است", "The central bot isn't configured"))
        val id = AnimEmojiStore.normalizeId(packId)
        val b = base(app)
        val h = headers(app)
        return try {
            val meta = JSONObject(String(AnimEmojiImporter.http("$b/v1/pack/$id", 2L * 1024 * 1024, h), Charsets.UTF_8))
            val arr = meta.getJSONArray("items")
            val total = arr.length()
            if (total == 0) return AnimEmojiImporter.Result.Fail(AppLang.t("پک خالی است", "The pack is empty"))
            // همان نسخه (tag یکسان) و کامل نصب است؛ چیزی برای دانلود نیست (صرفه‌جویی در مصرف اینترنت)
            val tag = meta.optString("tag", "")
            AnimEmojiStore.pack(app, id)?.let { ex ->
                if (tag.isNotBlank() && ex.tag == tag && ex.kind == kind && ex.items.size >= total) return AnimEmojiImporter.Result.Ok(ex, 0)
            }
            val pool = Executors.newFixedThreadPool(4)
            val done = java.util.concurrent.atomic.AtomicInteger(0)
            try {
                val jobs = (0 until total).map { n ->
                    Callable<Triple<String, ByteArray, String>?> {
                        val o = arr.getJSONObject(n)
                        val path = o.getString("file")
                        if (!path.startsWith("/v1/file/")) return@Callable null          // فقط مسیرهای خود سرور (نه آدرس دلخواه)
                        val ext = o.optString("ext", "bin").filter { it.isLetterOrDigit() }.take(5)
                        var bytes: ByteArray? = null
                        for (attempt in 0..1) {
                            bytes = try { AnimEmojiImporter.http(b + path, 8L * 1024 * 1024, h) } catch (_: Exception) { null }
                            if (bytes != null) break
                        }
                        progress(done.incrementAndGet(), total)
                        bytes?.let { Triple("${o.optInt("i", n)}.$ext", it, o.optString("emoji", "🙂")) }
                    }
                }
                val got = pool.invokeAll(jobs).mapNotNull { f -> try { f.get() } catch (_: Exception) { null } }
                if (got.isEmpty()) return AnimEmojiImporter.Result.Fail(AppLang.t("هیچ فایلی از سرور گرفته نشد", "No file could be fetched from the server"))
                val items = JSONArray()
                for (t in got) items.put(JSONObject().put("file", t.first).put("emoji", t.third))
                AnimEmojiImporter.importBlobs(
                    app, got.map { it.first to it.second }, id, meta.optString("title", id), "server", meta.optString("tag", ""),
                    JSONObject().put("items", items), kind, progress
                )
            } finally {
                pool.shutdownNow()
            }
        } catch (e: Exception) {
            AnimEmojiImporter.Result.Fail(AppLang.t("ربات مرکزی: ", "Central bot: ") + AnimEmojiImporter.redact(e.message ?: ""))
        }
    }

    /** آیا نسخهٔ جدیدتری از این پک روی سرور هست؟ (فقط فهرست خوانده می‌شود) */
    fun hasUpdate(c: Context, p: AnimEmojiStore.Pack): Boolean = try {
        if (!enabled(c)) false else {
            val tag = JSONObject(String(AnimEmojiImporter.http("${base(c)}/v1/pack/${p.id}", 2L * 1024 * 1024, headers(c)), Charsets.UTF_8)).optString("tag")
            tag.isNotEmpty() && tag != p.tag
        }
    } catch (_: Exception) { false }
}
