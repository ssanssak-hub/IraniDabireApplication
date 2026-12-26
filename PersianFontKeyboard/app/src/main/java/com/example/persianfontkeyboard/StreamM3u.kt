package com.example.persianfontkeyboard

import java.security.MessageDigest
import java.util.Locale

/**
 * یک کانال تلویزیونی خوانده‌شده از پلی‌لیست M3U (بدون وابستگی به اندروید؛ با TvrM3uTest آزموده می‌شود).
 *
 * [name] نام پاک‌شده (بدون «(720p)» و «[Geo-blocked]») و [rawName] نام اصلی پلی‌لیست است.
 * [headers] از خط‌های `#EXTVLCOPT` (Referer، User-Agent، …) یا از پسوند `|Header=value` آدرس می‌آید.
 */
data class StreamChannel(
    val id: String,
    val name: String,
    val rawName: String,
    val url: String,
    val logo: String = "",
    val group: String = "",
    val tvgId: String = "",
    /** کد دو حرفی کشور با حروف کوچک (از tvg-country یا پسوند tvg-id)؛ خالی = نامشخص */
    val country: String = "",
    val language: String = "",
    /** ارتفاع تصویر (۷۲۰، ۱۰۸۰، …)؛ ۰ = نامشخص */
    val height: Int = 0,
    val geoBlocked: Boolean = false,
    val not247: Boolean = false,
    val headers: Map<String, String> = emptyMap(),
    /** آدرس راهنمای برنامه‌ها (XMLTV) این کانال؛ از سرخط پلی‌لیست یا اشتراک Xtream. خالی = ندارد */
    val epgUrl: String = "",
    /** شناسهٔ منبع (پلی‌لیست آماده یا اشتراک کاربر) که این کانال از آن آمده */
    val sourceId: String = "",
    /** حدس مبدأ بر پایهٔ منبع (مثلاً پلی‌لیست «فارسی‌زبان» ← ایرانی)؛ فقط وقتی خود کانال نشانهٔ روشنی ندارد */
    val hint: StreamOrigin? = null
)

data class StreamParseResult(
    val channels: List<StreamChannel>,
    /** تعداد ورودی‌هایی که پروتکل‌شان (rtmp، rtsp، …) پشتیبانی نمی‌شود */
    val skipped: Int,
    /** آدرس راهنمای برنامه (EPG) اگر در سرخط `#EXTM3U` آمده بود */
    val epgUrl: String
)

object StreamM3u {

    /** پروتکل‌هایی که پخش‌کنندهٔ برنامه (Media3) بدون افزونهٔ اضافه می‌خواند */
    private val SUPPORTED = setOf("http", "https", "udp")

    private val ATTR = Regex("""([A-Za-z0-9_\-]+)\s*=\s*"([^"]*)"""")
    private val HTTP_JSON = Regex(""""([^"]+)"\s*:\s*"([^"]*)"""")
    private val QUALITY = Regex("""(\d{3,4})\s*[pPiI](?![A-Za-z])""")
    private val PAREN_QUALITY = Regex("""\s*\(\s*\d{3,4}\s*[pPiI]\s*\)""")
    private val BRACKETS = Regex("""\s*\[[^\]]*]""")
    private val COUNTRY_IN_ID = Regex("""\.([a-z]{2})(?:@|$)""")

    fun parse(text: String): StreamParseResult {
        val out = ArrayList<StreamChannel>()
        var skipped = 0
        var epg = ""
        var pending: Pending? = null

        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim().trimStart('\uFEFF')
            if (line.isEmpty()) continue
            if (line.startsWith("#")) {
                val up = line.uppercase(Locale.ROOT)
                when {
                    up.startsWith("#EXTM3U") -> {
                        val a = attrs(line)
                        epg = a["url-tvg"] ?: a["x-tvg-url"] ?: a["tvg-url"] ?: ""
                    }
                    up.startsWith("#EXTINF") -> pending = parseExtInf(line)
                    up.startsWith("#EXTGRP:") -> {
                        val p = pending ?: Pending().also { pending = it }
                        if (p.group.isEmpty()) p.group = line.substringAfter(':').trim()
                    }
                    up.startsWith("#EXTHTTP:") -> {
                        // قالب JSON ساده: #EXTHTTP:{"cookie":"...","referer":"..."} (بدون وابستگی به org.json)
                        val p = pending ?: Pending().also { pending = it }
                        for (m in HTTP_JSON.findAll(line.substringAfter(':'))) {
                            val v = m.groupValues[2].trim()
                            if (v.isEmpty()) continue
                            when (m.groupValues[1].lowercase(Locale.ROOT)) {
                                "referer", "referrer", "http-referrer" -> p.headers["Referer"] = v
                                "user-agent", "http-user-agent" -> p.headers["User-Agent"] = v
                                "origin" -> p.headers["Origin"] = v
                                "cookie" -> p.headers["Cookie"] = v
                            }
                        }
                    }
                    up.startsWith("#EXTVLCOPT:") -> {
                        val p = pending ?: Pending().also { pending = it }
                        val kv = line.substringAfter(':')
                        val k = kv.substringBefore('=').trim().lowercase(Locale.ROOT)
                        val v = kv.substringAfter('=', "").trim()
                        if (v.isNotEmpty()) {
                            when (k) {
                                "http-referrer", "http-referer" -> p.headers["Referer"] = v
                                "http-user-agent" -> p.headers["User-Agent"] = v
                                "http-origin" -> p.headers["Origin"] = v
                            }
                        }
                    }
                }
                continue
            }
            // خط آدرس
            val p = pending ?: Pending()
            pending = null
            var url = line
            val headers = LinkedHashMap(p.headers)
            // قالب کودی: آدرس|Referer=...&User-Agent=...
            val bar = url.indexOf('|')
            if (bar > 0) {
                val tail = url.substring(bar + 1)
                url = url.substring(0, bar).trim()
                for (pair in tail.split('&')) {
                    val k = pair.substringBefore('=').trim()
                    val v = pair.substringAfter('=', "").trim()
                    if (k.isEmpty() || v.isEmpty()) continue
                    when (k.lowercase(Locale.ROOT)) {
                        "referer", "referrer" -> headers["Referer"] = v
                        "user-agent" -> headers["User-Agent"] = v
                        "origin" -> headers["Origin"] = v
                        "cookie" -> headers["Cookie"] = v
                    }
                }
            }
            val scheme = url.substringBefore("://", "").lowercase(Locale.ROOT)
            if (scheme.isEmpty() || url.length < 8) continue
            if (scheme !in SUPPORTED) {
                skipped++
                continue
            }
            val raw = p.name.ifBlank { fallbackName(url) }
            val tvgId = p.attrs["tvg-id"].orEmpty().trim()
            val country = (p.attrs["tvg-country"].orEmpty().trim().take(2).lowercase(Locale.ROOT))
                .ifEmpty { COUNTRY_IN_ID.find(tvgId.lowercase(Locale.ROOT))?.groupValues?.get(1).orEmpty() }
            val lower = raw.lowercase(Locale.ROOT)
            out.add(
                StreamChannel(
                    id = idOf(tvgId, url),
                    name = cleanName(raw),
                    rawName = raw,
                    url = url,
                    logo = p.attrs["tvg-logo"].orEmpty().trim(),
                    group = (p.attrs["group-title"] ?: p.group).trim(),
                    tvgId = tvgId,
                    country = country,
                    language = p.attrs["tvg-language"].orEmpty().trim(),
                    height = heightOf(raw),
                    geoBlocked = lower.contains("geo-blocked") || lower.contains("geo blocked"),
                    not247 = lower.contains("not 24/7"),
                    headers = headers
                )
            )
        }
        return StreamParseResult(if (epg.isNotBlank()) out.map { it.copy(epgUrl = epg) } else out, skipped, epg)
    }

    private class Pending {
        var name: String = ""
        var group: String = ""
        val attrs = HashMap<String, String>()
        val headers = LinkedHashMap<String, String>()
    }

    private fun attrs(line: String): Map<String, String> {
        val m = HashMap<String, String>()
        for (r in ATTR.findAll(line)) m[r.groupValues[1].lowercase(Locale.ROOT)] = r.groupValues[2]
        return m
    }

    private fun parseExtInf(line: String): Pending {
        val p = Pending()
        val body = line.substringAfter(':')
        // نخستین ویرگولِ بیرون از گیومه، نام را از ویژگی‌ها جدا می‌کند
        var inQuote = false
        var cut = -1
        for (i in body.indices) {
            val c = body[i]
            if (c == '"') inQuote = !inQuote
            else if (c == ',' && !inQuote) { cut = i; break }
        }
        val head = if (cut >= 0) body.substring(0, cut) else body
        p.name = if (cut >= 0) body.substring(cut + 1).trim() else ""
        p.attrs.putAll(attrs(head))
        return p
    }

    private fun fallbackName(url: String): String {
        val path = url.substringBefore('?').substringBefore('#').trimEnd('/')
        val last = path.substringAfterLast('/')
        return last.substringBeforeLast('.').ifBlank { path.substringAfter("://").substringBefore('/') }
    }

    /** نام بدون برچسب کیفیت و علامت‌های داخل کروشه، مثل «Iran International (1080p) [Geo-blocked]» ← «Iran International» */
    fun cleanName(raw: String): String {
        var s = PAREN_QUALITY.replace(raw, "")
        s = BRACKETS.replace(s, "")
        return s.replace(Regex("\\s+"), " ").trim().ifEmpty { raw.trim() }
    }

    /** ارتفاع تصویر از نام: (720p) ← ۷۲۰ ؛ 4K ← ۲۱۶۰ ؛ FHD ← ۱۰۸۰ ؛ HD ← ۷۲۰ ؛ SD ← ۴۸۰ ؛ نامشخص ← ۰ */
    fun heightOf(name: String): Int {
        QUALITY.find(name)?.let { return it.groupValues[1].toIntOrNull()?.coerceIn(100, 4320) ?: 0 }
        val l = " " + name.lowercase(Locale.ROOT) + " "
        return when {
            l.contains(" 4k") || l.contains(" uhd") || l.contains("2160") -> 2160
            l.contains(" fhd") -> 1080
            l.contains(" hd ") || l.contains(" hd)") || l.contains("(hd") -> 720
            l.contains(" sd ") || l.contains(" sd)") || l.contains("(sd") -> 480
            else -> 0
        }
    }

    /** شناسهٔ پایدار کانال/لینک (برای علاقه‌مندی‌ها و آخرین دیده‌شده‌ها) */
    fun idOf(tvgId: String, url: String): String {
        val md = MessageDigest.getInstance("SHA-1").digest("$tvgId|$url".toByteArray(Charsets.UTF_8))
        return md.take(8).joinToString("") { String.format(Locale.US, "%02x", it) }
    }
}
