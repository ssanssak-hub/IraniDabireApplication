package com.example.persianfontkeyboard

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * اشتراک «فهرست شخصی» کانال‌ها با QR (بدون وابستگی به اندروید؛ با TvrShareTest آزموده می‌شود).
 *
 * فهرست (نام، لینک، لوگو، گروه و هدرهای Referer/User-Agent) فشرده می‌شود و در یک یا چند QR می‌رود.
 * نام کاربری و رمز اشتراک‌ها و هدرهای Authorization/Cookie هرگز در QR گذاشته نمی‌شود.
 * هر تکه: `SATL1|شناسه|شمارهٔ تکه|تعداد|دادهٔ_base64`
 */
object TvrShare {
    const val PREFIX = "SATL1"
    const val CHUNK_CHARS = 900

    class Entry(val name: String, val url: String, val logo: String, val group: String, val referer: String, val ua: String)

    fun entriesOf(channels: List<StreamChannel>): List<Entry> = channels.filter { it.url.startsWith("http", true) }.map {
        Entry(
            it.name, it.url, it.logo, it.group,
            it.headers.entries.firstOrNull { h -> h.key.equals("Referer", true) }?.value.orEmpty(),
            it.headers.entries.firstOrNull { h -> h.key.equals("User-Agent", true) }?.value.orEmpty()
        )
    }

    // Base64 «امن برای نشانی» بدون پدینگ؛ java.util.Base64 روی اندروید ۷ (API 24) نیست
    private const val ALPHA = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    private fun b64enc(b: ByteArray): String {
        val sb = StringBuilder((b.size * 4 + 2) / 3)
        var i = 0
        while (i < b.size) {
            val b0 = b[i].toInt() and 0xFF
            val b1 = if (i + 1 < b.size) b[i + 1].toInt() and 0xFF else 0
            val b2 = if (i + 2 < b.size) b[i + 2].toInt() and 0xFF else 0
            sb.append(ALPHA[b0 shr 2]).append(ALPHA[((b0 and 3) shl 4) or (b1 shr 4)])
            if (i + 1 < b.size) sb.append(ALPHA[((b1 and 15) shl 2) or (b2 shr 6)])
            if (i + 2 < b.size) sb.append(ALPHA[b2 and 63])
            i += 3
        }
        return sb.toString()
    }

    private fun b64dec(s: String): ByteArray {
        val out = ByteArrayOutputStream()
        var acc = 0
        var bits = 0
        for (ch in s) {
            val v = ALPHA.indexOf(ch)
            require(v >= 0) { "bad base64" }
            acc = (acc shl 6) or v
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out.write((acc shr bits) and 0xFF)
            }
        }
        return out.toByteArray()
    }

    private fun gzip(b: ByteArray): ByteArray {
        val o = ByteArrayOutputStream()
        GZIPOutputStream(o).use { it.write(b) }
        return o.toByteArray()
    }

    private fun gunzip(b: ByteArray): ByteArray = GZIPInputStream(ByteArrayInputStream(b)).use { it.readBytes() }

    /** فهرست را به تکه‌های QR تبدیل می‌کند. */
    fun encode(entries: List<Entry>, id: String = java.lang.Long.toString(System.nanoTime() and 0xFFFFFF, 36)): List<String> {
        val arr = JSONArray()
        for (e in entries) {
            val o = JSONObject().put("n", e.name).put("u", e.url)
            if (e.logo.isNotBlank()) o.put("l", e.logo)
            if (e.group.isNotBlank()) o.put("g", e.group)
            if (e.referer.isNotBlank()) o.put("r", e.referer)
            if (e.ua.isNotBlank()) o.put("a", e.ua)
            arr.put(o)
        }
        val data = b64enc(gzip(arr.toString().toByteArray(Charsets.UTF_8)))
        val parts = data.chunked(CHUNK_CHARS)
        return parts.mapIndexed { i, p -> "$PREFIX|$id|${i + 1}|${parts.size}|$p" }
    }

    fun isChunk(text: String): Boolean = text.startsWith("$PREFIX|")

    /** تکه‌های اسکن‌شده را جمع می‌کند (ترتیب و تکرار مهم نیست). */
    class Assembler {
        private var id: String? = null
        private var total = 0
        private val parts = HashMap<Int, String>()

        val have: Int get() = parts.size
        val need: Int get() = total
        val complete: Boolean get() = total > 0 && parts.size == total

        /** true اگر تکه معتبر بود (و برای همین فهرست). */
        fun add(text: String): Boolean {
            val p = text.trim().split('|', limit = 5)
            if (p.size != 5 || p[0] != PREFIX) return false
            val i = p[2].toIntOrNull() ?: return false
            val n = p[3].toIntOrNull() ?: return false
            if (n < 1 || n > 200 || i < 1 || i > n) return false
            if (id != null && id != p[1]) { parts.clear() }
            id = p[1]
            total = n
            parts[i] = p[4]
            return true
        }

        fun entries(): List<Entry> {
            if (!complete) return emptyList()
            val data = (1..total).joinToString("") { parts[it].orEmpty() }
            val json = String(gunzip(b64dec(data)), Charsets.UTF_8)
            val arr = JSONArray(json)
            val out = ArrayList<Entry>()
            for (k in 0 until arr.length()) {
                val o = arr.getJSONObject(k)
                val u = o.optString("u")
                if (!u.startsWith("http", true)) continue
                out.add(Entry(o.optString("n"), u, o.optString("l"), o.optString("g"), o.optString("r"), o.optString("a")))
            }
            return out
        }
    }

    /** فهرست را به متن M3U تبدیل می‌کند تا مثل هر فایل M3U دیگر وارد شود. */
    fun toM3u(entries: List<Entry>): String {
        val sb = StringBuilder("#EXTM3U\n")
        for (e in entries) {
            val name = e.name.replace('\n', ' ').replace(',', '،')
            sb.append("#EXTINF:-1")
            if (e.logo.isNotBlank()) sb.append(" tvg-logo=\"").append(e.logo.replace("\"", "")).append('"')
            if (e.group.isNotBlank()) sb.append(" group-title=\"").append(e.group.replace("\"", "")).append('"')
            sb.append(',').append(name).append('\n')
            if (e.referer.isNotBlank()) sb.append("#EXTVLCOPT:http-referrer=").append(e.referer.replace('\n', ' ')).append('\n')
            if (e.ua.isNotBlank()) sb.append("#EXTVLCOPT:http-user-agent=").append(e.ua.replace('\n', ' ')).append('\n')
            sb.append(e.url.replace('\n', ' ')).append('\n')
        }
        return sb.toString()
    }
}
