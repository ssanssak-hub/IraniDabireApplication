package com.example.persianfontkeyboard

import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/**
 * ارتباط با مخزن فونت‌ها (فقط خواندن).
 *
 * اپلیکیشن فقط از مخزن عمومی زیر فونت را فهرست/دانلود/آپدیت می‌کند:
 *   https://github.com/ssanssak-hub/Ancient-Iranian-script-download-/tree/main/fonts
 * مخزن WebIraniDabire خصوصی و مخصوص سایت است و اپلیکیشن هیچ ارتباطی با آن ندارد
 * (workflow فقط فونت‌ها را در آن می‌ریزد).
 *
 * فهرست از fonts-manifest.json خوانده می‌شود که workflow «sync-fonts.yml» می‌سازد. اگر این فایل هنوز
 * در مخزن نباشد، به fonts.json (فقط نام‌ها) برمی‌گردد؛ در آن حالت دانلود ممکن است ولی تشخیص نسخهٔ جدید نه.
 * هر فایل دانلودشده با SHA-256 فهرست تطبیق داده می‌شود.
 */
object FontRemote {

    private const val TAG = "FontRemote"

    const val BASE_URL = "https://raw.githubusercontent.com/ssanssak-hub/Ancient-Iranian-script-download-/main/fonts/"

    private const val MANIFEST = "fonts-manifest.json"
    private const val LEGACY = "fonts.json"
    const val MAX_FONT_BYTES = 60L * 1024L * 1024L
    private const val MAX_MANIFEST_BYTES = 2L * 1024L * 1024L

    /** sha256 خالی یعنی فهرست قدیمی (فقط نام) و اطلاعات نسخه موجود نیست. */
    class RemoteFont(
        val file: String,
        val family: String,
        val revisionMilli: Long,
        val sha256: String,
        val size: Long
    ) {
        val hasVersionInfo: Boolean get() = sha256.isNotEmpty()
    }

    class FetchException(message: String, cause: Throwable? = null) : Exception(message, cause)

    // ---------------------------------------------------------------- فهرست

    /** فهرست فونت‌های مخزن (روی نخ پس‌زمینه صدا بزنید). در خطا FetchException می‌اندازد. */
    fun fetchCatalog(): List<RemoteFont> {
        var last: Exception? = null
        for (base in listOf(BASE_URL)) {
            try {
                return fetchFrom(base)
            } catch (e: Exception) {
                last = e
                Log.w(TAG, "catalog failed for $base: ${e.message}")
            }
        }
        throw FetchException(AppLang.t("اتصال به مخزن فونت‌ها برقرار نشد. اینترنت خود را بررسی کنید.", "Couldn't connect to the fonts repository. Check your internet."), last)
    }

    private fun fetchFrom(base: String): List<RemoteFont> {
        var manifestText: String? = null
        try {
            manifestText = getText(base + MANIFEST + bust())
        } catch (e: Exception) {
            Log.w(TAG, "manifest unavailable at $base: ${e.message}")
        }
        if (manifestText != null) {
            val parsed = parseManifest(manifestText)
            if (parsed != null) return parsed
        }
        return parseLegacy(getText(base + LEGACY + bust()))
    }

    fun isSafeFontName(name: String): Boolean =
        name.isNotBlank() &&
            name == name.trim() &&
            name.length <= 120 &&
            !name.contains('/') &&
            !name.contains('\\') &&
            !name.contains("..") &&
            FontManager.isFontName(name)

    fun parseManifest(text: String): List<RemoteFont>? {
        return try {
            val arr = JSONObject(text).getJSONArray("fonts")
            val out = ArrayList<RemoteFont>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val file = o.getString("file")
                if (!isSafeFontName(file)) continue
                out.add(
                    RemoteFont(
                        file = file,
                        family = o.optString("family", "").ifBlank { file.substringBeforeLast('.') },
                        revisionMilli = o.optLong("revision_milli", 0L),
                        sha256 = o.optString("sha256", "").lowercase(Locale.ROOT),
                        size = o.optLong("size", -1L)
                    )
                )
            }
            out
        } catch (_: Exception) {
            null
        }
    }

    private fun parseLegacy(text: String): List<RemoteFont> {
        val arr = JSONArray(text)
        val out = ArrayList<RemoteFont>()
        for (i in 0 until arr.length()) {
            val file = arr.optString(i, "")
            if (!isSafeFontName(file)) continue
            out.add(RemoteFont(file, file.substringBeforeLast('.'), 0L, "", -1L))
        }
        return out
    }

    /** برای ذخیرهٔ آخرین فهرست روی گوشی (نمایش آفلاین). */
    fun toManifestJson(list: List<RemoteFont>): String {
        val arr = JSONArray()
        for (f in list) {
            arr.put(
                JSONObject()
                    .put("file", f.file)
                    .put("family", f.family)
                    .put("revision_milli", f.revisionMilli)
                    .put("sha256", f.sha256)
                    .put("size", f.size)
            )
        }
        return JSONObject().put("schema", 1).put("fonts", arr).toString()
    }

    // ---------------------------------------------------------------- دانلود

    /**
     * فایل فونت را می‌گیرد و پیش از بازگرداندن، (۱) شکل فایل فونت و (۲) SHA-256 را با فهرست تطبیق می‌دهد.
     * @param onProgress (دریافت‌شده، کل) — کل ممکن است نامشخص (≤۰) باشد.
     */
    fun download(font: RemoteFont, onProgress: (Long, Long) -> Unit): ByteArray {
        var last: Exception? = null
        for (base in listOf(BASE_URL)) {
            try {
                val url = base + encodeName(font.file) + bust()
                val bytes = httpGet(url, MAX_FONT_BYTES) { done, total ->
                    onProgress(done, if (total > 0L) total else font.size)
                }
                if (!FontMeta.looksLikeFont(bytes)) {
                    throw FetchException(AppLang.t("فایل دریافتی فونت معتبر نیست", "The received font file isn't valid"))
                }
                if (font.sha256.isNotEmpty() && !FontMeta.sha256(bytes).equals(font.sha256, ignoreCase = true)) {
                    throw FetchException(AppLang.t("چک‌سام فایل با فهرست مخزن نمی‌خواند؛ شاید مخزن همین حالا در حال به‌روزرسانی است. کمی بعد دوباره تلاش کنید.", "The file checksum doesn't match the repository list; the repository may be updating right now. Try again a little later."))
                }
                return bytes
            } catch (e: Exception) {
                last = e
                Log.w(TAG, "download failed from $base: ${e.message}")
            }
        }
        throw FetchException(last?.message ?: AppLang.t("دانلود ناموفق بود", "The download failed"), last)
    }

    // ---------------------------------------------------------------- HTTP

    /** raw.githubusercontent.com پاسخ را چند دقیقه کش می‌کند؛ پارامتر دقیقه‌ای کش را دور می‌زند. */
    private fun bust(): String = "?t=" + (System.currentTimeMillis() / 60000L)

    private fun encodeName(name: String): String =
        URLEncoder.encode(name, "UTF-8").replace("+", "%20")

    private fun getText(url: String): String =
        String(httpGet(url, MAX_MANIFEST_BYTES, null), Charsets.UTF_8)

    private fun httpGet(url: String, maxBytes: Long, onProgress: ((Long, Long) -> Unit)?): ByteArray {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "GET"
            conn.connectTimeout = 15000
            conn.readTimeout = 30000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", "DabireIrani-App")
            conn.setRequestProperty("Cache-Control", "no-cache")
            val code = conn.responseCode
            if (code != 200) throw FetchException(AppLang.t("پاسخ سرور: $code", "Server response: $code"))
            val total = conn.contentLengthLong
            if (total > maxBytes) throw FetchException(AppLang.t("حجم فایل بیش از حد مجاز است", "The file is larger than allowed"))
            val initial = if (total in 1L..maxBytes) total.toInt() else 64 * 1024
            val out = ByteArrayOutputStream(initial)
            conn.inputStream.use { input ->
                val buf = ByteArray(32 * 1024)
                var done = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    done += n
                    if (done > maxBytes) throw FetchException(AppLang.t("حجم فایل بیش از حد مجاز است", "The file is larger than allowed"))
                    out.write(buf, 0, n)
                    if (onProgress != null) onProgress(done, total)
                }
            }
            return out.toByteArray()
        } finally {
            conn.disconnect()
        }
    }
}
