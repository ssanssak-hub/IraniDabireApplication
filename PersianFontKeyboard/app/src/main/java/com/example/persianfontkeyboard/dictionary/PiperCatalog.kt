package com.example.persianfontkeyboard.dictionary

import android.content.Context
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.CatalogHttp
import com.example.persianfontkeyboard.LangNames
import org.json.JSONArray
import org.json.JSONObject

/**
 * فهرست زندهٔ صداهای Piper آمادهٔ sherpa-onnx (بایگانی‌های vits-piper-*.tar.bz2) از انتشار «tts-models» مخزن k2-fsa/sherpa-onnx.
 * فقط بسته‌هایی که این برنامه می‌تواند نصب کند (دارای espeak-ng-data) نشان داده می‌شوند.
 * اگر فهرست آنلاین خوانده نشد، صداهای داخلی برنامه نشان داده می‌شود.
 */
object PiperCatalog {

    /** صفحهٔ انتشار؛ برای باز کردن در مرورگر. */
    const val RELEASE_PAGE = "https://github.com/k2-fsa/sherpa-onnx/releases/tag/tts-models"
    private const val RELEASE_API = "https://api.github.com/repos/k2-fsa/sherpa-onnx/releases/tags/tts-models"
    private const val PREFIX = "vits-piper-"
    private const val SUFFIX = ".tar.bz2"

    class Item(
        val id: String,
        val archive: String,
        val sizeBytes: Long,
        val url: String,
        val langCode: String,
        val speaker: String,
        val quality: String
    ) {
        val title: String
            get() = "${LangNames.of(langCode)} ($langCode) · $speaker" + if (quality.isNotEmpty()) " · $quality" else ""

        fun toVoice(): PiperLocal.Voice =
            PiperLocal.Voice(id, title, archive, (sizeBytes / 1_048_576L).toInt(), listOf(url))
    }

    class Result(val items: List<Item>, val fromFallback: Boolean, val error: String?)

    /** «fa_IR-gyro-medium» ← (fa_IR، gyro، medium). نام گوینده می‌تواند خط تیره داشته باشد. */
    fun parseVoiceId(id: String): Triple<String, String, String> {
        val first = id.indexOf('-')
        if (first < 0) return Triple(id, "", "")
        val last = id.lastIndexOf('-')
        val lang = id.substring(0, first)
        if (last == first) return Triple(lang, id.substring(first + 1), "")
        return Triple(lang, id.substring(first + 1, last), id.substring(last + 1))
    }

    /** «vits-piper-fa_IR-gyro-medium.tar.bz2» ← «fa_IR-gyro-medium»؛ اگر بسته از نوع Piper نبود null. */
    fun idFromArchive(name: String): String? {
        if (!name.startsWith(PREFIX) || !name.endsWith(SUFFIX)) return null
        return name.removePrefix(PREFIX).removeSuffix(SUFFIX).takeIf { it.isNotBlank() }
    }

    private fun make(name: String, size: Long, url: String): Item? {
        val id = idFromArchive(name) ?: return null
        val (lang, speaker, quality) = parseVoiceId(id)
        return Item(id, name, size, url, lang, speaker, quality)
    }

    private fun sorted(list: List<Item>) = list.sortedWith(
        compareBy<Item>(
            { if (it.langCode.startsWith("fa")) 0 else if (it.langCode.startsWith("en")) 1 else 2 },
            { it.langCode.lowercase() },
            { it.speaker.lowercase() },
            { it.quality }
        )
    )

    fun fallback(): List<Item> = sorted(PiperLocal.VOICES.mapNotNull { v ->
        make(v.archive, v.sizeMb * 1_048_576L, v.urls.last())
    })

    /** روی نخ پس‌زمینه صدا بزنید. هیچ‌وقت استثنا نمی‌اندازد. */
    fun load(ctx: Context, force: Boolean = false): Result {
        return try {
            val release = JSONObject(CatalogHttp.getJson(ctx, "piper_release", RELEASE_API, force))
            val relId = release.optLong("id", 0L)
            val out = ArrayList<Item>()
            fun take(arr: JSONArray?) {
                if (arr == null) return
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val url = o.optString("browser_download_url")
                    if (!url.startsWith("https://")) continue
                    make(o.optString("name"), o.optLong("size", 0L), url)?.let { out.add(it) }
                }
            }
            if (relId > 0L) {
                // فهرست فایل‌های انتشار صفحه‌به‌صفحه (۱۰۰ تا) خوانده می‌شود
                for (page in 1..12) {
                    val arr = JSONArray(
                        CatalogHttp.getJson(
                            ctx, "piper_assets_$page",
                            "https://api.github.com/repos/k2-fsa/sherpa-onnx/releases/$relId/assets?per_page=100&page=$page", force
                        )
                    )
                    take(arr)
                    if (arr.length() < 100) break
                }
            }
            if (out.isEmpty()) take(release.optJSONArray("assets"))
            if (out.isEmpty()) Result(fallback(), true, AppLang.t("فهرست صداها خالی بود.", "The voice list was empty."))
            else Result(sorted(out.distinctBy { it.id }), false, null)
        } catch (e: Exception) {
            Result(fallback(), true, e.message ?: e.javaClass.simpleName)
        }
    }

    /** فیلتر جستجو: بر پایهٔ شناسه، نام زبان و نام گوینده. */
    fun matches(it: Item, query: String): Boolean {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return true
        return it.id.lowercase().contains(q) || LangNames.of(it.langCode).lowercase().contains(q)
    }
}
