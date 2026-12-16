package com.example.persianfontkeyboard.translate

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.ThreadFactory

/**
 * پراکسی HTTP محلی (فقط روی 127.0.0.1) برای وقتی که FFmpegِ داخل برنامه پروتکل `https` را ندارد.
 *
 * خطای «https protocol not found, recompile FFmpeg with openssl, gnutls or securetransport enabled» یعنی
 * FFmpeg بدون TLS ساخته شده؛ ولی `HttpURLConnection` اندروید TLS دارد. پس FFmpeg به‌جای نشانی https
 * به همین پراکسی (http محلی) وصل می‌شود و پراکسی با اتصال امنِ خود فهرست/قطعه‌ها را می‌آورد.
 *
 *  • فهرست‌های HLS (m3u8) بازنویسی می‌شوند: همهٔ نشانی‌ها (قطعه، کلید، MAP، مسیرها) مطلق و از همین پراکسی رد می‌شوند.
 *  • سرآیندهای کانال (User-Agent، Referer، …) روی هر درخواست بالادستی گذاشته می‌شود.
 *  • تغییر مسیر http↔https را خودش دنبال می‌کند.
 *  • یک توکن تصادفی در مسیر است تا برنامه‌های دیگر گوشی نتوانند از پراکسی استفاده کنند.
 */
class LocalHlsProxy(
    private val headers: Map<String, String>,
    private val userAgent: String
) {
    companion object {
        private const val MAX_PLAYLIST_BYTES = 2 * 1024 * 1024
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 15_000
        private val URI_ATTR = Regex("URI=\"([^\"]*)\"")

        fun isPlaylistUrl(url: String): Boolean {
            val path = url.substringBefore('#').substringBefore('?').lowercase()
            return path.endsWith(".m3u8") || path.endsWith(".m3u")
        }

        private fun resolve(base: String, ref: String): String? {
            if (ref.isEmpty() || ref.startsWith("data:", true)) return null
            return try {
                val abs = URL(URL(base), ref).toString()
                if (abs.startsWith("http://", true) || abs.startsWith("https://", true)) abs else null
            } catch (_: Throwable) {
                null
            }
        }

        /** همهٔ نشانی‌های داخل فهرست HLS را مطلق می‌کند و با [wrap] به نشانی پراکسی می‌برد. */
        fun rewritePlaylist(text: String, base: String, wrap: (String) -> String): String {
            val sb = StringBuilder(text.length + 256)
            for (raw in text.split('\n')) {
                val line = raw.trimEnd('\r')
                when {
                    line.isBlank() -> {}
                    line.startsWith("#") -> sb.append(URI_ATTR.replace(line) { m ->
                        val abs = resolve(base, m.groupValues[1])
                        if (abs == null) m.value else "URI=\"" + wrap(abs) + "\""
                    })
                    else -> {
                        val abs = resolve(base, line.trim())
                        sb.append(if (abs == null) line else wrap(abs))
                    }
                }
                sb.append('\n')
            }
            return sb.toString()
        }
    }

    private val token: String = ByteArray(9).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
    @Volatile private var server: ServerSocket? = null
    @Volatile private var pool: ExecutorService? = null
    private val openSockets: MutableSet<Socket> = Collections.newSetFromMap(ConcurrentHashMap<Socket, Boolean>())

    val port: Int get() = server?.localPort ?: -1

    /** نشانیِ پراکسی‌شدهٔ یک نشانی http/https (پس از [start]). */
    fun wrap(url: String): String = "http://127.0.0.1:$port/$token/p?u=" + URLEncoder.encode(url, "UTF-8")

    fun start(): Boolean {
        return try {
            val ss = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
            server = ss
            val ex = Executors.newCachedThreadPool(ThreadFactory { r ->
                Thread(r, "hls-proxy").also { it.isDaemon = true }
            })
            pool = ex
            ex.execute { acceptLoop(ss, ex) }
            true
        } catch (_: Throwable) {
            stop()
            false
        }
    }

    fun stop() {
        try { server?.close() } catch (_: Throwable) { }
        server = null
        for (s in openSockets.toList()) {
            try { s.close() } catch (_: Throwable) { }
        }
        openSockets.clear()
        try { pool?.shutdownNow() } catch (_: Throwable) { }
        pool = null
    }

    private fun acceptLoop(ss: ServerSocket, ex: ExecutorService) {
        while (!ss.isClosed) {
            val s = try { ss.accept() } catch (_: Throwable) { break }
            try {
                ex.execute { handle(s) }
            } catch (_: Throwable) {
                try { s.close() } catch (_: Throwable) { }
                break
            }
        }
    }

    // ─────────── یک درخواست ───────────

    private fun handle(sock: Socket) {
        openSockets.add(sock)
        var conn: HttpURLConnection? = null
        try {
            sock.soTimeout = 30_000
            val ins = BufferedInputStream(sock.getInputStream())
            val out = sock.getOutputStream()
            val reqLine = readLine(ins) ?: return
            var range: String? = null
            while (true) {
                val l = readLine(ins) ?: break
                if (l.isEmpty()) break
                if (l.startsWith("range:", true)) range = l.substring(6).trim()
            }
            val parts = reqLine.split(' ')
            val prefix = "/$token/p?u="
            if (parts.size < 2 || !parts[1].startsWith(prefix)) {
                head(out, 403, null, 0, null)
                return
            }
            if (parts[0].equals("HEAD", true)) {
                head(out, 200, "application/octet-stream", -1, null)
                return
            }
            val target = try {
                URLDecoder.decode(parts[1].substring(prefix.length), "UTF-8")
            } catch (_: Throwable) {
                ""
            }
            if (!target.startsWith("http://", true) && !target.startsWith("https://", true)) {
                head(out, 400, null, 0, null)
                return
            }
            val opened = openUpstream(target, range)
            if (opened == null) {
                head(out, 502, null, 0, null)
                return
            }
            conn = opened.first
            val finalUrl = opened.second
            val code = conn.responseCode
            if (code != 200 && code != 206) {
                head(out, code, null, 0, null)
                return
            }
            val ct = conn.contentType ?: ""
            if (isPlaylistUrl(finalUrl) || ct.contains("mpegurl", true)) {
                val bytes = readLimited(conn.inputStream, MAX_PLAYLIST_BYTES)
                if (bytes == null) {
                    head(out, 502, null, 0, null)
                    return
                }
                val text = String(bytes, Charsets.UTF_8)
                if (text.trimStart('\uFEFF', ' ', '\t', '\r', '\n').startsWith("#EXTM3U")) {
                    val body = rewritePlaylist(text, finalUrl) { wrap(it) }.toByteArray(Charsets.UTF_8)
                    head(out, 200, "application/vnd.apple.mpegurl", body.size.toLong(), null)
                    out.write(body)
                    out.flush()
                    return
                }
                head(out, 200, if (ct.isEmpty()) null else ct, bytes.size.toLong(), null)
                out.write(bytes)
                out.flush()
                return
            }
            val len = conn.contentLengthLong
            head(out, code, if (ct.isEmpty()) "application/octet-stream" else ct, len, if (code == 206) conn.getHeaderField("Content-Range") else null)
            conn.inputStream.use { src ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = src.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                }
            }
            out.flush()
        } catch (_: Throwable) {
            // FFmpeg اتصال را بست یا اینترنت قطع شد؛ مهم نیست
        } finally {
            try { conn?.disconnect() } catch (_: Throwable) { }
            openSockets.remove(sock)
            try { sock.close() } catch (_: Throwable) { }
        }
    }

    /** اتصال بالادستی با دنبال‌کردن دستیِ تغییر مسیر (HttpURLConnection بین http و https خودکار دنبال نمی‌کند). */
    private fun openUpstream(url: String, range: String?): Pair<HttpURLConnection, String>? {
        var cur = url
        for (i in 0 until 6) {
            val c = URL(cur).openConnection() as HttpURLConnection
            c.connectTimeout = CONNECT_TIMEOUT_MS
            c.readTimeout = READ_TIMEOUT_MS
            c.instanceFollowRedirects = false
            c.setRequestProperty("User-Agent", userAgent)
            c.setRequestProperty("Accept-Encoding", "identity")
            for ((k, v) in headers) {
                if (k.equals("User-Agent", true)) continue
                val key = k.trim()
                val value = v.replace("\r", "").replace("\n", "").trim()
                if (key.isEmpty() || value.isEmpty() || key.any { it.isWhitespace() || it == ':' }) continue
                c.setRequestProperty(key, value)
            }
            if (range != null) c.setRequestProperty("Range", range)
            val code = c.responseCode
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                val loc = c.getHeaderField("Location")
                c.disconnect()
                if (loc.isNullOrBlank()) return null
                cur = URL(URL(cur), loc).toString()
            } else {
                return c to cur
            }
        }
        return null
    }

    private fun readLimited(ins: InputStream, max: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        ins.use { src ->
            val b = ByteArray(8192)
            while (true) {
                val n = src.read(b)
                if (n < 0) break
                out.write(b, 0, n)
                if (out.size() > max) return null
            }
        }
        return out.toByteArray()
    }

    private fun readLine(ins: InputStream): String? {
        val b = ByteArrayOutputStream()
        while (true) {
            val c = ins.read()
            if (c < 0) return if (b.size() == 0) null else b.toString("ISO-8859-1")
            if (c == '\n'.code) return b.toString("ISO-8859-1").trimEnd('\r')
            if (b.size() > 16 * 1024) return null
            b.write(c)
        }
    }

    private fun head(out: OutputStream, code: Int, contentType: String?, len: Long, contentRange: String?) {
        val reason = when (code) {
            200 -> "OK"
            206 -> "Partial Content"
            400 -> "Bad Request"
            403 -> "Forbidden"
            404 -> "Not Found"
            502 -> "Bad Gateway"
            else -> "Status"
        }
        val sb = StringBuilder()
        sb.append("HTTP/1.1 ").append(code).append(' ').append(reason).append("\r\n")
        if (contentType != null) sb.append("Content-Type: ").append(contentType).append("\r\n")
        if (len >= 0) sb.append("Content-Length: ").append(len).append("\r\n")
        if (contentRange != null) sb.append("Content-Range: ").append(contentRange).append("\r\n")
        sb.append("Connection: close\r\n\r\n")
        out.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
        out.flush()
    }
}
