package com.example.persianfontkeyboard

import android.content.Context
import org.json.JSONArray
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * دریافت فهرست‌های آنلاین (مخزن مدل‌ها) با کش یک‌ساعته.
 * اگر اینترنت یا GitHub جواب ندهد، آخرین فهرست ذخیره‌شده (هر قدر هم قدیمی) به کار می‌رود.
 */
internal object CatalogHttp {
    private const val TTL_MS = 60L * 60L * 1000L

    fun getJson(ctx: Context, key: String, url: String, force: Boolean = false): String {
        val safe = key.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val cache = File(ctx.cacheDir, "catalog_$safe.json")
        val fresh = cache.isFile && System.currentTimeMillis() - cache.lastModified() < TTL_MS
        if (fresh && !force) return cache.readText()
        return try {
            val text = fetch(url)
            cache.writeText(text)
            text
        } catch (e: IOException) {
            if (cache.isFile) cache.readText() else throw e
        }
    }

    private fun fetch(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) DabireIrani")
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            val code = conn.responseCode
            if (code == 403 || code == 429) {
                throw IOException(
                    AppLang.t(
                        "گیت‌هاب موقتاً درخواست‌ها را محدود کرده است؛ کمی بعد دوباره امتحان کنید.",
                        "GitHub is temporarily limiting requests; try again a little later."
                    )
                )
            }
            if (code != 200) throw IOException(AppLang.t("پاسخ سرور $code", "Server response $code"))
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}

/** نام فارسی/انگلیسی کد زبان‌ها برای نمایش در فهرست مدل‌ها. */
object LangNames {
    private val NAMES: Map<String, Pair<String, String>> = mapOf(
        "en" to ("انگلیسی" to "English"), "fa" to ("فارسی" to "Persian"), "ar" to ("عربی" to "Arabic"),
        "ru" to ("روسی" to "Russian"), "uk" to ("اوکراینی" to "Ukrainian"), "es" to ("اسپانیایی" to "Spanish"),
        "it" to ("ایتالیایی" to "Italian"), "pt" to ("پرتغالی" to "Portuguese"), "uz" to ("ازبکی" to "Uzbek"),
        "km" to ("خمر" to "Khmer"), "fr" to ("فرانسوی" to "French"), "de" to ("آلمانی" to "German"),
        "id" to ("اندونزیایی" to "Indonesian"), "ms" to ("مالایی" to "Malay"), "tr" to ("ترکی" to "Turkish"),
        "az" to ("آذربایجانی" to "Azerbaijani"), "tk" to ("ترکمنی" to "Turkmen"), "hy" to ("ارمنی" to "Armenian"),
        "ka" to ("گرجی" to "Georgian"), "ps" to ("پشتو" to "Pashto"), "he" to ("عبری" to "Hebrew"),
        "ku" to ("کردی" to "Kurdish"), "ur" to ("اردو" to "Urdu"), "hi" to ("هندی" to "Hindi"),
        "zh" to ("چینی" to "Chinese"), "ja" to ("ژاپنی" to "Japanese"), "ko" to ("کره‌ای" to "Korean"),
        "nl" to ("هلندی" to "Dutch"), "pl" to ("لهستانی" to "Polish"), "cs" to ("چکی" to "Czech"),
        "sv" to ("سوئدی" to "Swedish"), "da" to ("دانمارکی" to "Danish"), "fi" to ("فنلاندی" to "Finnish"),
        "no" to ("نروژی" to "Norwegian"), "nb" to ("نروژی" to "Norwegian"), "el" to ("یونانی" to "Greek"),
        "hu" to ("مجاری" to "Hungarian"), "ro" to ("رومانیایی" to "Romanian"), "bg" to ("بلغاری" to "Bulgarian"),
        "vi" to ("ویتنامی" to "Vietnamese"), "ca" to ("کاتالان" to "Catalan"), "sr" to ("صربی" to "Serbian"),
        "sk" to ("اسلواکی" to "Slovak"), "sl" to ("اسلوونیایی" to "Slovenian"), "kk" to ("قزاقی" to "Kazakh"),
        "ne" to ("نپالی" to "Nepali"), "sw" to ("سواحیلی" to "Swahili"), "cy" to ("ولزی" to "Welsh"),
        "is" to ("ایسلندی" to "Icelandic"), "lv" to ("لتونیایی" to "Latvian"), "lb" to ("لوکزامبورگی" to "Luxembourgish"),
        "ml" to ("مالایالام" to "Malayalam"), "te" to ("تلوگو" to "Telugu"), "bn" to ("بنگالی" to "Bengali")
    )

    /** کد «fa_IR» یا «en-us» را به نام زبان برمی‌گرداند؛ ناشناخته = خودِ کد. */
    fun of(code: String): String {
        val base = code.lowercase().substringBefore('_').substringBefore('-')
        val p = NAMES[base] ?: return code
        return AppLang.t(p.first, p.second)
    }

    /** نام زبان‌های یک فهرست کد، با «، » یا «, » بین‌شان. */
    fun join(codes: List<String>): String = codes.joinToString(AppLang.t("، ", ", ")) { of(it) }
}

/**
 * فهرست زندهٔ مدل‌های تشخیص گفتار tinyasr از پوشهٔ models مخزن dkaraush/tinyasr.
 * فهرست از API گیت‌هاب خوانده می‌شود، پس مدل تازه‌ای که به مخزن اضافه شود خودکار دیده می‌شود.
 * اگر فهرست آنلاین خوانده نشد، فهرست داخلی (مدل‌های شناخته‌شده) نشان داده می‌شود.
 */
object TinyAsrCatalog {
    const val REPO_URL = "https://github.com/dkaraush/tinyasr/tree/main/models"
    private const val API = "https://api.github.com/repos/dkaraush/tinyasr/contents/models?ref=main"
    private const val RAW = "https://raw.githubusercontent.com/dkaraush/tinyasr/main/models/"

    /** یک فایل داخل پوشهٔ models. [title] همان نامی است که پس از نصب در «فایل‌های موتور» دیده می‌شود. */
    class Item(val name: String, val sizeBytes: Long, val url: String, val langs: List<String>, val isVad: Boolean) {
        val title: String get() = name.removeSuffix(".gz").removeSuffix(".GZ")
    }

    class Result(val items: List<Item>, val fromFallback: Boolean, val error: String?)

    private val FALLBACK = listOf(
        "am.tzf.gz", "ar.tzf.gz", "be.tzf.gz", "bg-sr-hr-bs-sl-mk.tzf.gz", "bn.tzf.gz", "el.tzf.gz", "en-es-it-pt.tzf.gz", "en-fa.tzf.gz", "en-km.tzf.gz", "en-ru-uk.tzf.gz", "fa.tzf.gz", "fr-de.tzf.gz", "gu-bn-pa-si-or-as.tzf.gz", "he.tzf.gz", "hi-mr-ur.tzf.gz", "hu-fi-et.tzf.gz", "id-ms.tzf.gz", "ja.tzf.gz", "ka-hy.tzf.gz", "kk-ky.tzf.gz", "ko.tzf.gz", "ku.tzf.gz", "lt-lv.tzf.gz", "mn.tzf.gz", "my.tzf.gz", "nl-sv-no-da-is-af.tzf.gz", "pl-cs-sk.tzf.gz", "ro-sq.tzf.gz", "ta-te-kn-ml.tzf.gz", "tg.tzf.gz", "th-lo.tzf.gz", "tk.tzf.gz", "tr-az.tzf.gz", "tt-ba.tzf.gz", "uz.tzf.gz", "vi.tzf.gz", "yue.tzf.gz", "zh.tzf.gz",
        "silero_vad.onnx.gz"
    )

    private val SKIP_SUFFIXES = listOf(".md", ".txt", ".json", ".py", ".sh", ".yml", ".yaml", ".gitignore", ".gitattributes")

    fun isVadName(name: String): Boolean = name.lowercase().contains("silero_vad") || name.lowercase().removeSuffix(".gz").endsWith(".onnx")

    /** فایل‌هایی که مدل نیستند (راهنما، اسکریپت…) از فهرست کنار گذاشته می‌شوند. */
    fun isModelFile(name: String): Boolean {
        val n = name.lowercase()
        if (n.startsWith(".")) return false
        // tinylid (تشخیص زبان) و tinypar (پاراگراف‌بندی) مدل رونویسی نیستند و برنامه از آن‌ها استفاده نمی‌کند
        if (n.startsWith("tinylid") || n.startsWith("tinypar") || n.contains(".tpar")) return false
        return SKIP_SUFFIXES.none { n.endsWith(it) }
    }

    private fun item(name: String, size: Long, url: String) =
        Item(name, size, url, SpeechPacks.langsFromName(name.removeSuffix(".gz")), isVadName(name))

    private fun sorted(list: List<Item>) =
        list.sortedWith(compareBy<Item>({ it.isVad }, { it.name.lowercase() }))

    fun fallback(): List<Item> = sorted(FALLBACK.map { item(it, 0L, RAW + it) })

    /** روی نخ پس‌زمینه صدا بزنید. هیچ‌وقت استثنا نمی‌اندازد. */
    fun load(ctx: Context, force: Boolean = false): Result {
        return try {
            val arr = JSONArray(CatalogHttp.getJson(ctx, "tinyasr_models", API, force))
            val out = ArrayList<Item>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (o.optString("type") != "file") continue
                val name = o.optString("name")
                if (name.isBlank() || !isModelFile(name)) continue
                val url = o.optString("download_url").takeIf { it.startsWith("https://") } ?: (RAW + name)
                out.add(item(name, o.optLong("size", 0L), url))
            }
            if (out.isEmpty()) Result(fallback(), true, AppLang.t("فهرست مخزن خالی بود.", "The repository list was empty."))
            else Result(sorted(out), false, null)
        } catch (e: Exception) {
            Result(fallback(), true, e.message ?: e.javaClass.simpleName)
        }
    }

    /** آیا این فایل قبلاً نصب شده است؟ (از روی نام پس از باز کردن gz) */
    fun isInstalled(ctx: Context, it: Item): Boolean =
        SpeechPacks.all(ctx).any { e -> e.origin != SpeechPacks.Origin.BUILTIN && e.title.equals(it.title, ignoreCase = true) }
}
