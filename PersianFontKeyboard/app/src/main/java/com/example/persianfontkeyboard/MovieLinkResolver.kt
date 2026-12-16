package com.example.persianfontkeyboard

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.Locale

/**
 * تبدیل «لینک صفحهٔ وب» (یوتیوب، آپارات، اینستاگرام، …) به «لینک واقعی فایل فیلم».
 *
 * چرا لازم است؟ پلیر (ExoPlayer) و دانلودر فقط لینک مستقیم فیلم (mp4، m3u8، …) می‌فهمند. لینکی مثل
 * youtube.com/watch?v=… یک صفحهٔ HTML است و همین باعث خطاهای
 * ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED / ERROR_CODE_IO_UNSPECIFIED / «این لینک، فایل فیلم نیست» می‌شد.
 *
 * ترتیب تلاش:
 *  • آپارات  : API رسمی صفحهٔ آپارات ← yt-dlp ← خواندن HTML صفحه
 *  • یوتیوب  : yt-dlp ← Innertube (کلاینت‌های android_vr و ios)
 *  • اینستاگرام: yt-dlp ← خواندن og:video از HTML
 *  • سایت‌های دیگر: اگر لینک HTML بود، yt-dlp ← خواندن HTML (og:video، <video>، m3u8/mp4 داخل صفحه)
 *
 * همهٔ توابع «parse…» خالص‌اند (بدون شبکه و Context) و در MovieLinkResolverTest تست می‌شوند.
 * خود [resolve] باید روی رشتهٔ پس‌زمینه صدا زده شود.
 */
object MovieLinkResolver {

    enum class Kind { DIRECT, YOUTUBE, APARAT, INSTAGRAM, UNKNOWN }

    /** نتیجه: [url] لینک مستقیم، [title] عنوان (اگر پیدا شد)، [headers] متن «Name: value» برای پلیر/دانلودر. */
    class Resolved(val url: String, val title: String?, val headers: String, val via: String = "")

    /** خطای قابل‌نمایش به کاربر. */
    class ResolveException(val fa: String, val en: String) : Exception(en) {
        fun userMessage(): String = AppLang.t(fa, en)
    }

    private const val UA_BROWSER =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"
    private const val UA_CRAWLER = "facebookexternalhit/1.1 (+http://www.facebook.com/externalhit_uatext.php)"
    private const val UA_ANDROID_VR =
        "com.google.android.apps.youtube.vr.oculus/1.62.27 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
    private const val UA_IOS =
        "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)"
    private const val MAX_PAGE_BYTES = 3 * 1024 * 1024

    // ------------------------------------------------------------------ تشخیص نوع لینک (خالص)

    fun hostOf(url: String): String? = try {
        URI(url.trim()).host?.lowercase(Locale.ROOT)?.removePrefix("www.")?.removePrefix("m.")
    } catch (_: Exception) {
        null
    }

    fun kindOf(url: String): Kind {
        if (MovieFormat.extFromUrl(url) != null || MovieFormat.isAdaptive(url)) return Kind.DIRECT
        val h = hostOf(url) ?: return Kind.UNKNOWN
        return when {
            h == "youtu.be" || h == "youtube.com" || h.endsWith(".youtube.com") || h == "youtube-nocookie.com" -> Kind.YOUTUBE
            h == "aparat.com" || h.endsWith(".aparat.com") -> Kind.APARAT
            h == "instagram.com" || h.endsWith(".instagram.com") || h == "instagr.am" -> Kind.INSTAGRAM
            else -> Kind.UNKNOWN
        }
    }

    /** آیا لینک باید پیش از پخش/دانلود به لینک واقعی تبدیل شود؟ (UNKNOWN را باید [probeIsPage] تعیین کند.) */
    fun needsResolve(url: String): Boolean = kindOf(url).let { it != Kind.DIRECT }

    private val ID11 = Regex("^[A-Za-z0-9_-]{11}$")

    fun youtubeId(url: String): String? {
        val u = try { URI(url.trim()) } catch (_: Exception) { return null }
        val host = u.host?.lowercase(Locale.ROOT)?.removePrefix("www.")?.removePrefix("m.") ?: return null
        val segs = (u.path ?: "").split('/').filter { it.isNotEmpty() }
        if (host == "youtu.be") return segs.firstOrNull()?.takeIf { ID11.matches(it) }
        val q = (u.rawQuery ?: "").split('&').mapNotNull {
            val i = it.indexOf('=')
            if (i > 0) it.substring(0, i) to it.substring(i + 1) else null
        }.toMap()
        q["v"]?.takeIf { ID11.matches(it) }?.let { return it }
        if (segs.size >= 2 && segs[0] in setOf("shorts", "embed", "live", "v", "e")) return segs[1].takeIf { ID11.matches(it) }
        return null
    }

    fun aparatHash(url: String): String? {
        val r1 = Regex("/v/([A-Za-z0-9]+)").find(url)?.groupValues?.get(1)
        if (r1 != null) return r1
        return Regex("videohash/([A-Za-z0-9]+)").find(url)?.groupValues?.get(1)
    }

    // ------------------------------------------------------------------ تجزیهٔ پاسخ‌ها (خالص)

    private fun heightOfProfile(p: String): Int = Regex("(\\d{3,4})").find(p)?.groupValues?.get(1)?.toIntOrNull() ?: 0

    /** پاسخ API آپارات. [maxHeight] ۰ = بالاترین کیفیت. */
    fun parseAparatJson(json: String, maxHeight: Int): Resolved {
        val root = try { JSONObject(json) } catch (_: Exception) { throw ResolveException("پاسخ آپارات خوانده نشد", "Couldn't read Aparat's reply") }
        val attr = root.optJSONObject("data")?.optJSONObject("attributes")
            ?: throw ResolveException("این ویدیو در آپارات پیدا نشد", "Aparat has no such video")
        val title = attr.optString("title").takeIf { it.isNotBlank() }
        val all = attr.optJSONArray("file_link_all")
        if (all != null) {
            var best: Pair<Int, String>? = null
            var lowest: Pair<Int, String>? = null
            for (i in 0 until all.length()) {
                val o = all.optJSONObject(i) ?: continue
                val h = heightOfProfile(o.optString("profile"))
                val urls = o.optJSONArray("urls") ?: continue
                val u = firstString(urls) ?: continue
                if (maxHeight <= 0 || h <= maxHeight) { if (best == null || h > best.first) best = h to u }
                if (lowest == null || h < lowest.first) lowest = h to u
            }
            val pick = best ?: lowest
            if (pick != null) return Resolved(pick.second, title, "Referer: https://www.aparat.com/", "aparat-api")
        }
        for (key in arrayOf("file_link", "hls_link")) {
            val v = attr.optString(key)
            if (MovieFormat.isHttpUrl(v)) return Resolved(v, title, "Referer: https://www.aparat.com/", "aparat-api")
        }
        throw ResolveException("آپارات لینک پخش این ویدیو را نداد (شاید خصوصی یا محدود باشد)", "Aparat returned no playable link (the video may be private or restricted)")
    }

    private fun firstString(a: JSONArray): String? {
        for (i in 0 until a.length()) {
            val s = a.optString(i)
            if (MovieFormat.isHttpUrl(s)) return s
        }
        return null
    }

    private fun unescapeHtml(s: String): String = s
        .replace("\\u0026", "&").replace("\\u003d", "=").replace("\\u002F", "/").replace("\\/", "/")
        .replace("&amp;", "&").replace("&#x2F;", "/").replace("&#38;", "&").replace("&quot;", "\"")

    /** لینک‌های فیلم داخل یک صفحهٔ HTML (به ترتیب اولویت). */
    fun parseHtmlForMedia(html: String, baseUrl: String): List<String> {
        val out = LinkedHashSet<String>()
        fun add(raw: String?) {
            if (raw.isNullOrBlank()) return
            val u = unescapeHtml(raw.trim())
            val abs = try { URL(URL(baseUrl), u).toString() } catch (_: Exception) { return }
            if (MovieFormat.isHttpUrl(abs)) out.add(abs)
        }
        val metaRe = Regex("<meta[^>]+>", RegexOption.IGNORE_CASE)
        val wanted = setOf("og:video:secure_url", "og:video:url", "og:video", "twitter:player:stream")
        for (m in metaRe.findAll(html)) {
            val tag = m.value
            val key = Regex("(?:property|name)\\s*=\\s*[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE).find(tag)?.groupValues?.get(1)?.lowercase(Locale.ROOT)
            if (key != null && key in wanted) add(Regex("content\\s*=\\s*[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE).find(tag)?.groupValues?.get(1))
        }
        for (m in Regex("<(?:video|source)[^>]+src\\s*=\\s*[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE).findAll(html)) add(m.groupValues[1])
        val loose = Regex("https?:(?:\\\\?/){2}(?:[^\"'\\s<>\\\\]|\\\\/)+?\\.(?:m3u8|mp4|webm)(?:\\?(?:[^\"'\\s<>\\\\]|\\\\u0026|\\\\/)*)?", RegexOption.IGNORE_CASE)
        for (m in loose.findAll(html)) add(m.value)
        // فایل‌های ویدئویی مستقیم را جلوتر از m3u8 و آن‌ها را جلوتر از بقیه قرار می‌دهیم
        return out.sortedBy { u ->
            val p = u.substringBefore('?').lowercase(Locale.ROOT)
            when {
                p.endsWith(".mp4") -> 0
                p.endsWith(".webm") -> 1
                p.endsWith(".m3u8") -> 2
                else -> 3
            }
        }
    }

    fun htmlTitle(html: String): String? {
        val og = Regex("<meta[^>]+property\\s*=\\s*[\"']og:title[\"'][^>]*content\\s*=\\s*[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1)
        val t = og ?: Regex("<title[^>]*>([^<]+)</title>", RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1)
        return t?.let { unescapeHtml(it).trim() }?.takeIf { it.isNotEmpty() }
    }

    /** پاسخ Innertube (youtubei/v1/player). [ua] = User-Agent کلاینتی که پاسخ را گرفته و برای دانلود هم لازم است. */
    fun parseInnertube(json: String, maxHeight: Int, ua: String): Resolved {
        val root = try { JSONObject(json) } catch (_: Exception) { throw ResolveException("پاسخ یوتیوب خوانده نشد", "Couldn't read YouTube's reply") }
        val ps = root.optJSONObject("playabilityStatus")
        val status = ps?.optString("status").orEmpty()
        if (status.isNotEmpty() && status != "OK") {
            val reason = ps?.optString("reason").orEmpty()
            throw ResolveException(
                "یوتیوب پخش این ویدیو را نپذیرفت" + (if (reason.isNotBlank()) " ($reason)" else "") + " — ویدیو خصوصی، محدودشده به سن/ورود به حساب، یا ناموجود است.",
                "YouTube refused this video" + (if (reason.isNotBlank()) " ($reason)" else "") + " — it may be private, age/login restricted, or unavailable."
            )
        }
        val title = root.optJSONObject("videoDetails")?.optString("title")?.takeIf { it.isNotBlank() }
        val sd = root.optJSONObject("streamingData")
            ?: throw ResolveException("یوتیوب لینک پخش نداد", "YouTube returned no stream data")
        val hdr = "User-Agent: $ua"
        // ۱) فایل‌های یکپارچه (تصویر+صدا) که لینک مستقیم دارند
        val formats = sd.optJSONArray("formats")
        if (formats != null) {
            var best: Pair<Int, String>? = null
            var lowest: Pair<Int, String>? = null
            for (i in 0 until formats.length()) {
                val f = formats.optJSONObject(i) ?: continue
                val u = f.optString("url")
                if (!MovieFormat.isHttpUrl(u)) continue
                val h = f.optInt("height", 0)
                if (maxHeight <= 0 || h <= maxHeight) { if (best == null || h > best.first) best = h to u }
                if (lowest == null || h < lowest.first) lowest = h to u
            }
            val pick = best ?: lowest
            if (pick != null) return Resolved(pick.second, title, hdr, "innertube")
        }
        // ۲) فهرست HLS
        val hls = sd.optString("hlsManifestUrl")
        if (MovieFormat.isHttpUrl(hls)) return Resolved(hls, title, hdr, "innertube-hls")
        throw ResolveException("یوتیوب لینک مستقیم قابل‌پخش نداد", "YouTube returned no directly playable link")
    }

    // ------------------------------------------------------------------ شبکه

    private fun httpRequest(
        url: String, method: String, headers: Map<String, String>, body: String? = null, maxBytes: Int = MAX_PAGE_BYTES
    ): Pair<Int, ByteArray> {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 15000
            c.readTimeout = 20000
            c.instanceFollowRedirects = true
            for ((k, v) in headers) c.setRequestProperty(k, v)
            if (body != null) {
                c.doOutput = true
                c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = c.responseCode
            val stream = if (code in 200..399) c.inputStream else (c.errorStream ?: return code to ByteArray(0))
            val bos = ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            stream.use { ins ->
                while (bos.size() < maxBytes) {
                    val n = ins.read(buf)
                    if (n < 0) break
                    bos.write(buf, 0, n)
                }
            }
            return code to bos.toByteArray()
        } finally {
            try { c.disconnect() } catch (_: Exception) {}
        }
    }

    private fun getText(url: String, headers: Map<String, String>): String {
        val (code, bytes) = httpRequest(url, "GET", headers)
        if (code !in 200..299) throw IOException("HTTP $code")
        return String(bytes, Charsets.UTF_8)
    }

    /** لینک ناشناس: صفحهٔ HTML است (true) یا فایل/استریم (false)؟ اگر نشد بفهمیم false (پلیر خودش خطا می‌دهد). */
    fun probeIsPage(url: String, userHeaders: String): Boolean {
        return try {
            val h = LinkedHashMap<String, String>()
            h["User-Agent"] = UA_BROWSER
            h["Range"] = "bytes=0-0"
            h.putAll(MovieFormat.parseHeaders(userHeaders))
            val c = URL(url).openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 12000
                c.readTimeout = 12000
                c.instanceFollowRedirects = true
                for ((k, v) in h) c.setRequestProperty(k, v)
                c.responseCode
                val ct = (c.contentType ?: "").lowercase(Locale.ROOT)
                ct.startsWith("text/html") || ct.startsWith("application/xhtml")
            } finally {
                try { c.disconnect() } catch (_: Exception) {}
            }
        } catch (_: Exception) {
            false
        }
    }

    // ------------------------------------------------------------------ روش‌های استخراج

    private fun aparatNative(url: String, maxHeight: Int): Resolved {
        val hash = aparatHash(url) ?: throw ResolveException("شناسهٔ ویدیوی آپارات در لینک پیدا نشد", "No Aparat video id in the link")
        val json = getText(
            "https://www.aparat.com/api/fa/v1/video/video/show/videohash/$hash",
            mapOf("User-Agent" to UA_BROWSER, "Accept" to "application/json", "Referer" to "https://www.aparat.com/")
        )
        return parseAparatJson(json, maxHeight)
    }

    private fun youtubeNative(url: String, maxHeight: Int): Resolved {
        val id = youtubeId(url) ?: throw ResolveException("شناسهٔ ویدیوی یوتیوب در لینک پیدا نشد", "No YouTube video id in the link")
        var last: Exception? = null
        for (cfg in listOf("android_vr", "ios")) {
            try {
                val client = if (cfg == "android_vr") JSONObject()
                    .put("clientName", "ANDROID_VR").put("clientVersion", "1.62.27")
                    .put("deviceMake", "Oculus").put("deviceModel", "Quest 3")
                    .put("osName", "Android").put("osVersion", "12L").put("androidSdkVersion", 32)
                    .put("hl", "en")
                else JSONObject()
                    .put("clientName", "IOS").put("clientVersion", "20.10.4")
                    .put("deviceMake", "Apple").put("deviceModel", "iPhone16,2")
                    .put("osName", "iPhone").put("osVersion", "18.3.2.22D82")
                    .put("hl", "en")
                val ua = if (cfg == "android_vr") UA_ANDROID_VR else UA_IOS
                val body = JSONObject()
                    .put("context", JSONObject().put("client", client))
                    .put("videoId", id)
                    .put("contentCheckOk", true).put("racyCheckOk", true)
                    .toString()
                val (code, bytes) = httpRequest(
                    "https://www.youtube.com/youtubei/v1/player?prettyPrint=false", "POST",
                    mapOf(
                        "Content-Type" to "application/json",
                        "User-Agent" to ua,
                        "X-YouTube-Client-Name" to (if (cfg == "android_vr") "28" else "5"),
                        "X-YouTube-Client-Version" to client.getString("clientVersion"),
                        "Origin" to "https://www.youtube.com"
                    ), body
                )
                if (code !in 200..299) throw IOException("HTTP $code")
                return parseInnertube(String(bytes, Charsets.UTF_8), maxHeight, ua)
            } catch (e: ResolveException) {
                last = e
            } catch (e: Exception) {
                last = e
            }
        }
        throw (last as? ResolveException) ?: ResolveException("اتصال به یوتیوب ناموفق بود", "Couldn't reach YouTube")
    }

    private fun htmlScrape(url: String, userHeaders: String, crawler: Boolean): Resolved {
        val h = LinkedHashMap<String, String>()
        h["User-Agent"] = if (crawler) UA_CRAWLER else UA_BROWSER
        h["Accept"] = "text/html,application/xhtml+xml"
        h["Accept-Language"] = "en-US,en;q=0.8,fa;q=0.6"
        h.putAll(MovieFormat.parseHeaders(userHeaders))
        val html = getText(url, h)
        val found = parseHtmlForMedia(html, url)
        if (found.isEmpty()) throw ResolveException(
            "لینک فیلم داخل این صفحه پیدا نشد (ممکن است خصوصی باشد یا نیاز به ورود به حساب داشته باشد)",
            "No video link was found in this page (it may be private or need a login)"
        )
        val referer = url.substringBefore('#')
        return Resolved(found.first(), htmlTitle(html), "Referer: $referer", "html")
    }

    // ------------------------------------------------------------------ ورودی اصلی

    /**
     * لینک را به لینک مستقیم فیلم تبدیل می‌کند (روی رشتهٔ پس‌زمینه صدا بزنید).
     * @param maxHeight بیشینهٔ ارتفاع تصویر؛ ۰ = بهترین کیفیت
     * @param onStatus پیام وضعیت برای نمایش به کاربر (اختیاری؛ روی همان رشتهٔ پس‌زمینه صدا زده می‌شود)
     */
    fun resolve(ctx: Context, url: String, userHeaders: String, maxHeight: Int, onStatus: (String) -> Unit = {}): Resolved {
        val kind = kindOf(url)
        if (kind == Kind.DIRECT) return Resolved(url, null, userHeaders, "direct")
        if (kind == Kind.UNKNOWN) {
            onStatus(AppLang.t("در حال بررسی لینک…", "Checking the link…"))
            if (!probeIsPage(url, userHeaders)) return Resolved(url, null, userHeaders, "direct")
        }
        val errors = ArrayList<ResolveException>()
        fun <T> attempt(label: String, block: () -> T): T? = try {
            onStatus(label)
            block()
        } catch (e: ResolveException) {
            errors.add(e); null
        } catch (e: Exception) {
            errors.add(ResolveException(e.message ?: e.javaClass.simpleName, e.message ?: e.javaClass.simpleName)); null
        }

        val msgNative = AppLang.t("در حال گرفتن لینک فیلم…", "Getting the movie link…")
        val msgYt = AppLang.t("در حال استخراج لینک فیلم (بار اول چند ثانیه طول می‌کشد)…", "Extracting the movie link (the first time takes a few seconds)…")

        val r: Resolved? = when (kind) {
            Kind.APARAT ->
                attempt(msgNative) { aparatNative(url, maxHeight) }
                    ?: attempt(msgYt) { YtDlpBridge.resolve(ctx, url, userHeaders, maxHeight) }
                    ?: attempt(msgNative) { htmlScrape(url, userHeaders, false) }
            Kind.YOUTUBE ->
                attempt(msgYt) { YtDlpBridge.resolve(ctx, url, userHeaders, maxHeight) }
                    ?: attempt(msgNative) { youtubeNative(url, maxHeight) }
            Kind.INSTAGRAM ->
                attempt(msgYt) { YtDlpBridge.resolve(ctx, url, userHeaders, maxHeight) }
                    ?: attempt(msgNative) { htmlScrape(url, userHeaders, true) }
            else ->
                attempt(msgYt) { YtDlpBridge.resolve(ctx, url, userHeaders, maxHeight) }
                    ?: attempt(msgNative) { htmlScrape(url, userHeaders, false) }
        }
        if (r != null) return mergeUserHeaders(r, userHeaders)
        // پرمعناترین خطا: اولین خطایی که پیام مشخص دارد (معمولاً از yt-dlp یا API خود سایت)
        val pick = errors.firstOrNull { it.en.length > 12 } ?: errors.firstOrNull()
        throw pick ?: ResolveException("استخراج لینک فیلم ناموفق بود", "Extracting the movie link failed")
    }

    /** هدرهای کاربر (Cookie، Referer، …) روی هدرهای پیشنهادی سایت برتری دارند. */
    fun mergeUserHeaders(r: Resolved, userHeaders: String): Resolved {
        val m = LinkedHashMap<String, String>()
        for ((k, v) in MovieFormat.parseHeaders(r.headers)) m[k] = v
        for ((k, v) in MovieFormat.parseHeaders(userHeaders)) {
            m.keys.firstOrNull { it.equals(k, true) }?.let { m.remove(it) }
            m[k] = v
        }
        return Resolved(r.url, r.title, m.entries.joinToString("\n") { "${it.key}: ${it.value}" }, r.via)
    }
}
