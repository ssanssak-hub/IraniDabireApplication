package com.example.persianfontkeyboard.translate

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** موتور اجرای یک مدل گفتار. هر خانواده موتور خودش را لازم دارد؛ مدل فقط فایل است. */
enum class AsrRuntime(val bundled: Boolean) {
    WHISPER_CPP(true),
    VOSK(true),
    /** نیازمند کتابخانهٔ بومی sherpa-onnx داخل APK؛ تا اضافه نشود false می‌ماند. */
    SHERPA_ONNX(false),
    /** ONNX Runtime + رمزگشایی CTC (مثل Wav2Vec 2.0). */
    ONNX_CTC(false),
    /** کلاینت سازگار با OpenAI /audio/transcriptions. */
    HTTP_OPENAI(true),
    /** کلاینت WebSocket (مثل WhisperLiveKit). */
    WEBSOCKET(true)
}

class ManifestFile(val name: String, val url: String, val sha256: String?, val sizeBytes: Long)

/** توصیف یک مدل قابل دانلود، مستقل از منبع (GitHub، Hugging Face یا فهرست داخلی). */
class AsrModelManifest(
    val id: String,
    val title: String,
    val runtime: AsrRuntime,
    val languages: List<String>,
    val files: List<ManifestFile>,
    val streaming: Boolean,
    val minRamMb: Int,
    val license: String,
    val source: String,
    val updatedAt: String
) {
    val totalBytes: Long get() = files.sumOf { it.sizeBytes }
    val runtimeAvailable: Boolean get() = runtime.bundled
}

class RemoteAsset(val name: String, val sizeBytes: Long, val url: String)
class RemoteRelease(val tag: String, val publishedAt: String, val assets: List<RemoteAsset>)
class RemoteRepo(val id: String, val lastModified: String, val downloads: Long)
class RemoteRepoFile(val path: String, val sizeBytes: Long, val url: String)

/** منبع‌هایی که فهرست آخرین نسخه‌ها از آن‌ها خوانده می‌شود. */
object KnownAsrSources {
    class Github(val label: String, val owner: String, val repo: String, val tag: String?)
    class Hf(val label: String, val author: String?, val query: String)

    val github = listOf(
        Github("sherpa-onnx (مدل‌های ASR)", "k2-fsa", "sherpa-onnx", "asr-models"),
        Github("whisper.cpp", "ggml-org", "whisper.cpp", null)
    )
    val huggingFace = listOf(
        Hf("whisper.cpp (ggml)", "ggerganov", "whisper.cpp"),
        Hf("sherpa-onnx", "csukuangfj", "sherpa-onnx"),
        Hf("Shenava", null, "shenava"),
        Hf("Qwen3-ASR", "Qwen", "Qwen3-ASR"),
        Hf("Moonshine", "UsefulSensors", "moonshine"),
        Hf("Parakeet / Canary", "nvidia", "parakeet")
    )
}

/**
 * خواندن فهرست نسخه‌ها از GitHub و Hugging Face. تماس شبکه‌ای و مسدودکننده است؛
 * فقط از نخ پس‌زمینه صدا بزنید و نتیجه را (مثلاً ۱۲ ساعت) کش کنید.
 */
object AsrModelSources {
    private const val UA = "PersianFontKeyboard"

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000
            c.readTimeout = 20_000
            c.setRequestProperty("User-Agent", UA)
            c.setRequestProperty("Accept", "application/json")
            val code = c.responseCode
            if (code != 200) throw IOException("HTTP $code for $url")
            return c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    private fun assetsOf(arr: JSONArray?): List<RemoteAsset> {
        if (arr == null) return emptyList()
        val out = ArrayList<RemoteAsset>()
        for (i in 0 until arr.length()) {
            val a = arr.getJSONObject(i)
            out.add(RemoteAsset(a.optString("name"), a.optLong("size"), a.optString("browser_download_url")))
        }
        return out
    }

    /** آخرین انتشارهای یک مخزن گیت‌هاب. */
    fun githubReleases(owner: String, repo: String, count: Int = 8): List<RemoteRelease> {
        val arr = JSONArray(get("https://api.github.com/repos/$owner/$repo/releases?per_page=$count"))
        val out = ArrayList<RemoteRelease>()
        for (i in 0 until arr.length()) {
            val r = arr.getJSONObject(i)
            out.add(RemoteRelease(r.optString("tag_name"), r.optString("published_at"), assetsOf(r.optJSONArray("assets"))))
        }
        return out
    }

    /** همهٔ فایل‌های یک انتشار با برچسب مشخص (صفحه‌به‌صفحه، چون مثلاً asr-models صدها فایل دارد). */
    fun githubTagAssets(owner: String, repo: String, tag: String, maxPages: Int = 10): List<RemoteAsset> {
        val rel = JSONObject(get("https://api.github.com/repos/$owner/$repo/releases/tags/$tag"))
        val id = rel.getLong("id")
        val out = ArrayList<RemoteAsset>()
        for (page in 1..maxPages) {
            val part = assetsOf(JSONArray(get("https://api.github.com/repos/$owner/$repo/releases/$id/assets?per_page=100&page=$page")))
            out.addAll(part)
            if (part.size < 100) break
        }
        return out
    }

    /** جست‌وجوی مدل در Hugging Face؛ تازه‌ترین‌ها اول. */
    fun hfSearch(query: String, author: String? = null, limit: Int = 30): List<RemoteRepo> {
        val q = URLEncoder.encode(query, "UTF-8")
        val a = if (author.isNullOrBlank()) "" else "&author=" + URLEncoder.encode(author, "UTF-8")
        val arr = JSONArray(get("https://huggingface.co/api/models?search=$q$a&limit=$limit&sort=lastModified&direction=-1"))
        val out = ArrayList<RemoteRepo>()
        for (i in 0 until arr.length()) {
            val m = arr.getJSONObject(i)
            out.add(RemoteRepo(m.optString("id"), m.optString("lastModified"), m.optLong("downloads")))
        }
        return out
    }

    /** فایل‌های شاخهٔ main یک مخزن Hugging Face با نشانی دانلود مستقیم. */
    fun hfFiles(repoId: String): List<RemoteRepoFile> {
        val arr = JSONArray(get("https://huggingface.co/api/models/$repoId/tree/main"))
        val out = ArrayList<RemoteRepoFile>()
        for (i in 0 until arr.length()) {
            val f = arr.getJSONObject(i)
            if (f.optString("type") != "file") continue
            val path = f.optString("path")
            out.add(RemoteRepoFile(path, f.optLong("size"), "https://huggingface.co/$repoId/resolve/main/$path"))
        }
        return out
    }
}
