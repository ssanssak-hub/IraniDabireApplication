package com.example.persianfontkeyboard

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * فهرست آنلاین همهٔ نسخه‌های مدل‌های Vosk و Whisper، تا کاربر همیشه بتواند جدیدترین نسخه را بگیرد
 * (و هر نسخهٔ قدیمی را هم اگر خواست):
 *  • Vosk: فهرست رسمی alphacephei.com (model-list.json)
 *  • Whisper: فایل‌های ggml مخزن ggerganov/whisper.cpp در Hugging Face (با آینهٔ hf-mirror)
 *
 * نتیجه در حافظهٔ اپ ذخیره می‌شود تا بدون اینترنت هم دیده شود. نشانی‌ها در هنگام نصب همان روش قبلی
 * (منبع اصلی و آینه) را دارند. مدل‌هایی که قبلاً نصب شده‌اند هرگز از فهرست حذف نمی‌شوند، حتی اگر
 * از منبع آنلاین کنار رفته باشند.
 *
 * تماس با اینترنت فقط وقتی انجام می‌شود که کاربر صفحهٔ مدل‌ها را باز کند (۱۲ ساعت کش)،
 * نه در هر بار اجرای اپ.
 */
object SpeechCatalog {
    private const val VOSK_LIST = "https://alphacephei.com/vosk/models/model-list.json"
    private const val HF_TREE = "https://huggingface.co/api/models/ggerganov/whisper.cpp/tree/main"
    private const val HF_TREE_MIRROR = "https://hf-mirror.com/api/models/ggerganov/whisper.cpp/tree/main"
    private const val HF = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/"
    private const val HF_MIRROR = "https://hf-mirror.com/ggerganov/whisper.cpp/resolve/main/"
    private const val TTL_MS = 12L * 3600 * 1000
    private const val FILE = "_catalog.json"
    private const val MAX_BYTES = 8 * 1024 * 1024

    @Volatile private var refreshing = false

    private fun cacheFile(c: Context) = File(SpeechModels.root(c), FILE)

    /** زمان آخرین به‌روزرسانی موفق (میلی‌ثانیه)؛ ۰ = هرگز. */
    fun lastUpdated(c: Context): Long = cacheFile(c).let { if (it.isFile) it.lastModified() else 0L }

    // ─────────── ذخیره و بازخوانی ───────────

    private fun toJson(m: SpeechModels.Model): JSONObject = JSONObject().apply {
        put("id", m.id)
        put("engine", m.engine.name)
        put("title", m.title)
        put("note", m.note)
        put("file", m.fileName)
        put("mb", m.sizeMb)
        put("urls", JSONArray(m.urls))
        put("lang", m.lang)
        put("minRam", m.minRamMb)
        put("version", m.version)
        put("family", m.family)
        put("obsolete", m.obsolete)
    }

    private fun fromJson(o: JSONObject): SpeechModels.Model? = try {
        val urls = o.getJSONArray("urls")
        SpeechModels.Model(
            id = o.getString("id"),
            engine = SpeechModels.Engine.valueOf(o.getString("engine")),
            title = o.getString("title"),
            note = o.optString("note"),
            fileName = o.getString("file"),
            sizeMb = o.optInt("mb", 0),
            urls = (0 until urls.length()).map { urls.getString(it) },
            lang = o.optString("lang"),
            minRamMb = o.optInt("minRam", 0),
            version = o.optString("version"),
            family = o.optString("family"),
            builtIn = false,
            obsolete = o.optBoolean("obsolete", false)
        )
    } catch (_: Exception) {
        null
    }

    fun loadCached(c: Context): List<SpeechModels.Model> {
        val f = cacheFile(c)
        if (!f.isFile) return emptyList()
        return try {
            val arr = JSONArray(f.readText(Charsets.UTF_8))
            (0 until arr.length()).mapNotNull { fromJson(arr.getJSONObject(it)) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun save(c: Context, list: List<SpeechModels.Model>) {
        try {
            val arr = JSONArray()
            list.forEach { arr.put(toJson(it)) }
            val f = cacheFile(c)
            val tmp = File(f.parentFile, FILE + ".tmp")
            tmp.writeText(arr.toString(), Charsets.UTF_8)
            if (!tmp.renameTo(f)) {
                f.delete()
                tmp.renameTo(f)
            }
        } catch (_: Exception) {
        }
    }

    // ─────────── به‌روزرسانی از اینترنت ───────────

    /**
     * اگر فهرست کش‌شده قدیمی باشد (یا [force])، در پس‌زمینه از اینترنت می‌خواند.
     * [onDone] روی نخ اصلی صدا زده می‌شود؛ مقدارش true یعنی فهرست تازه است (همان الان یا از کش).
     */
    fun refresh(context: Context, force: Boolean = false, onDone: ((Boolean) -> Unit)? = null) {
        val app = context.applicationContext
        val main = Handler(Looper.getMainLooper())
        if (!force && System.currentTimeMillis() - lastUpdated(app) < TTL_MS) {
            onDone?.let { main.post { it(true) } }
            return
        }
        if (refreshing) {
            onDone?.let { main.post { it(false) } }
            return
        }
        refreshing = true
        Thread {
            var ok = false
            try {
                val previous = SpeechModels.all.filter { !it.builtIn }
                var vosk: List<SpeechModels.Model>? = null
                var whisper: List<SpeechModels.Model>? = null
                try {
                    vosk = parseVosk(httpGet(VOSK_LIST))
                } catch (_: Exception) {
                }
                try {
                    whisper = parseWhisper(fetchHfTree())
                } catch (_: Exception) {
                }
                if (vosk != null || whisper != null) {
                    // هر موتوری که این‌بار نیامد، فهرست قبلیش می‌ماند
                    val v = vosk ?: previous.filter { it.engine == SpeechModels.Engine.VOSK }
                    val w = whisper ?: previous.filter { it.engine == SpeechModels.Engine.WHISPER }
                    val fresh = v + w
                    val ids = fresh.map { it.id }.toSet()
                    // مدل‌های نصب‌شده هرگز از فهرست پاک نمی‌شوند
                    val keep = previous.filter { it.id !in ids && SpeechModels.isInstalled(app, it) }
                    val merged = fresh + keep
                    SpeechModels.setExtras(merged)
                    save(app, merged)
                    ok = true
                }
            } catch (_: Throwable) {
            } finally {
                refreshing = false
            }
            onDone?.let { cb -> main.post { cb(ok) } }
        }.start()
    }

    private fun fetchHfTree(): String = try {
        httpGet(HF_TREE)
    } catch (_: Exception) {
        httpGet(HF_TREE_MIRROR)
    }

    private fun httpGet(url: String): String {
        var current = url
        for (hop in 0 until 5) {
            val c = URL(current).openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) DabireIrani")
            c.setRequestProperty("Accept", "application/json")
            val code = c.responseCode
            if (code in intArrayOf(301, 302, 303, 307, 308)) {
                val loc = c.getHeaderField("Location") ?: throw IOException("redirect")
                c.disconnect()
                current = URL(URL(current), loc).toString()
                if (!current.startsWith("https://")) throw IOException("unsafe redirect")
                continue
            }
            try {
                if (code != 200) throw IOException("HTTP $code")
                if (c.contentLengthLong > MAX_BYTES) throw IOException("too large")
                return c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
            } finally {
                c.disconnect()
            }
        }
        throw IOException("too many redirects")
    }

    // ─────────── تحلیل فهرست‌ها ───────────

    /** کد زبان Vosk (مثل cn، gr، vn) ← کد استاندارد مورد استفادهٔ موتور ترجمه. */
    internal fun normLang(code: String): String {
        val base = code.trim().lowercase().substringBefore('-')
        return when (base) {
            "cn" -> "zh"
            "gr" -> "el"
            "vn" -> "vi"
            "ph" -> "tl"
            "kz" -> "kk"
            else -> base
        }
    }

    internal fun parseVosk(json: String): List<SpeechModels.Model> {
        val arr = JSONArray(json)
        val out = ArrayList<SpeechModels.Model>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val name = o.optString("name")
            if (name.isBlank() || name.startsWith("vosk-model-spk")) continue
            val url = o.optString("url").ifBlank { "https://alphacephei.com/vosk/models/$name.zip" }
            if (!url.startsWith("https://")) continue
            val rawLang = o.optString("lang").lowercase()
            val type = o.optString("type").ifBlank { "small" }
            val version = o.optString("version")
            val mb = (o.optLong("size") / 1_048_576L).toInt().coerceAtLeast(1)
            val obsolete = o.optString("obsolete").equals("true", true)
            val langText = o.optString("lang_text").ifBlank { rawLang }
            val file = url.substringAfterLast('/')
            out.add(
                SpeechModels.Model(
                    id = name,
                    engine = SpeechModels.Engine.VOSK,
                    title = "Vosk $langText ($type $version)",
                    note = "$langText · $type · v$version" + if (obsolete) " · obsolete" else "",
                    fileName = file,
                    sizeMb = mb,
                    urls = listOf(url),
                    lang = normLang(rawLang),
                    minRamMb = if (type == "small") 0 else mb * 4,
                    version = version,
                    family = "vosk:$rawLang:$type",
                    builtIn = false,
                    obsolete = obsolete
                )
            )
        }
        return out
    }

    internal fun parseWhisper(json: String): List<SpeechModels.Model> {
        val arr = JSONArray(json)
        val out = ArrayList<SpeechModels.Model>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optString("type") != "file") continue
            val path = o.optString("path")
            if (!path.startsWith("ggml-") || !path.endsWith(".bin")) continue
            if (path.contains("encoder") || path.contains("for-tests")) continue
            var bytes = o.optLong("size")
            if (bytes <= 0) bytes = o.optJSONObject("lfs")?.optLong("size") ?: 0L
            val mb = (bytes / 1_048_576L).toInt().coerceAtLeast(1)
            val core = path.removePrefix("ggml-").removeSuffix(".bin")
            val base = core.substringBefore("-q")
            val english = base.endsWith(".en") || base.contains(".en")
            out.add(
                SpeechModels.Model(
                    id = "whisper-$core",
                    engine = SpeechModels.Engine.WHISPER,
                    title = "Whisper $core",
                    note = (if (english) "English only" else "multilingual") + " · ggml",
                    fileName = path,
                    sizeMb = mb,
                    urls = listOf(HF_MIRROR + path, HF + path),
                    lang = if (english) "en" else "",
                    minRamMb = mb * 5,
                    version = "",
                    family = "whisper:$base",
                    builtIn = false
                )
            )
        }
        return out
    }

    // ─────────── نسخه‌ها ───────────

    /** مقایسهٔ نسخه‌های عددی مثل «0.42» و «0.22-lgraph». */
    internal fun compareVersion(a: String, b: String): Int {
        fun parts(s: String) = Regex("\\d+").findAll(s).map { it.value.toLongOrNull() ?: 0L }.toList()
        val x = parts(a)
        val y = parts(b)
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = (x.getOrElse(i) { 0L }).compareTo(y.getOrElse(i) { 0L })
            if (d != 0) return d
        }
        return 0
    }

    /** جدیدترین نسخهٔ همان خانواده (فقط Vosk) اگر از [m] جدیدتر باشد؛ وگرنه null. */
    fun newerVersion(m: SpeechModels.Model): SpeechModels.Model? {
        if (m.engine != SpeechModels.Engine.VOSK || m.family.isBlank() || m.version.isBlank()) return null
        val best = SpeechModels.all
            .filter { it.engine == SpeechModels.Engine.VOSK && it.family == m.family && !it.obsolete && it.version.isNotBlank() }
            .maxWithOrNull { a, b -> compareVersion(a.version, b.version) } ?: return null
        return if (compareVersion(best.version, m.version) > 0) best else null
    }

    /** آیا این جدیدترین نسخهٔ شناخته‌شده است؟ (Whisper: نسل large-v3). */
    fun isLatest(m: SpeechModels.Model): Boolean = when (m.engine) {
        SpeechModels.Engine.VOSK -> !m.obsolete && m.version.isNotBlank() && newerVersion(m) == null
        SpeechModels.Engine.WHISPER -> m.id.contains("large-v3")
    }
}
