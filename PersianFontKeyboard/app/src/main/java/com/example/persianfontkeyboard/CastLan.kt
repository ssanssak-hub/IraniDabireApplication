package com.example.persianfontkeyboard

import android.content.Context
import android.net.Uri
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.ThreadFactory

/**
 * منطق خالص (بدون اندروید) سرور ارسال فایل به تلویزیون؛ تست‌پذیر.
 */
object CastLanLogic {
    const val FULL = 0
    const val PARTIAL = 1
    const val BAD = 2

    /** نتیجهٔ خواندن سرآیند Range: [kind] یکی از FULL / PARTIAL / BAD؛ [start] و [end] شامل‌اند. */
    class RangeResult(val kind: Int, val start: Long, val end: Long) {
        val length: Long get() = end - start + 1
    }

    /**
     * سرآیند Range ("bytes=a-b"، "bytes=a-"، "bytes=-n") را روی فایلی به طول [total] می‌خواند.
     * بدون Range (یا نوعی غیر از bytes) یعنی کل فایل؛ چندبازه‌ای فقط بازهٔ اول را می‌گیرد؛ نامعتبر = BAD (پاسخ ۴۱۶).
     */
    fun parseRange(header: String?, total: Long): RangeResult {
        val full = RangeResult(FULL, 0L, total - 1)
        if (header.isNullOrBlank()) return full
        val h = header.trim()
        if (!h.startsWith("bytes=", ignoreCase = true)) return full
        val bad = RangeResult(BAD, 0L, 0L)
        if (total <= 0L) return bad
        val first = h.substring(6).substringBefore(',').trim()
        val dash = first.indexOf('-')
        if (dash < 0) return bad
        val a = first.substring(0, dash).trim()
        val b = first.substring(dash + 1).trim()
        val start: Long
        var end: Long
        if (a.isEmpty()) {
            // «آخرین n بایت»
            val n = b.toLongOrNull() ?: return bad
            if (n <= 0L) return bad
            start = if (n >= total) 0L else total - n
            end = total - 1
        } else {
            start = a.toLongOrNull() ?: return bad
            end = if (b.isEmpty()) total - 1 else (b.toLongOrNull() ?: return bad)
            if (end >= total) end = total - 1
        }
        if (start < 0L || start >= total || start > end) return bad
        return RangeResult(PARTIAL, start, end)
    }

    /** نشانی IPv4 خصوصی (۱۰.x، ۱۷۲.۱۶–۳۱.x، ۱۹۲.۱۶۸.x)؟ */
    fun isPrivateIpv4(ip: String): Boolean {
        val p = ip.split('.')
        if (p.size != 4) return false
        val n = p.map { it.toIntOrNull() ?: return false }
        if (n.any { it < 0 || it > 255 }) return false
        return when {
            n[0] == 10 -> true
            n[0] == 172 && n[1] in 16..31 -> true
            n[0] == 192 && n[1] == 168 -> true
            else -> false
        }
    }

    /**
     * امتیاز یک کارت شبکه برای انتخاب نشانیِ شبکهٔ محلی: وای‌فای از همه بهتر؛ داده‌ٔ سیم‌کارت و تونل‌ها (منفی) کنار گذاشته می‌شوند.
     */
    fun ifaceScore(name: String): Int {
        val n = name.lowercase()
        return when {
            n.startsWith("rmnet") || n.startsWith("ccmni") || n.startsWith("pdp") || n.startsWith("ppp") ||
                n.startsWith("tun") || n.startsWith("tap") || n.startsWith("v4-") || n.startsWith("dummy") ||
                n.startsWith("lo") -> -1
            n.startsWith("wlan") || n.startsWith("wifi") -> 4
            n.startsWith("eth") || n.startsWith("en") -> 3
            n.startsWith("ap") || n.startsWith("swlan") || n.startsWith("softap") -> 2
            else -> 1
        }
    }

    /** نام فایل برای انتهای نشانی (پسوند حفظ می‌شود تا گیرنده نوع فایل را بشناسد)؛ بدون نویسهٔ مسیر. */
    fun safeUrlName(name: String): String {
        val cleaned = name.replace('/', '_').replace('\\', '_').trim().ifEmpty { "movie.mp4" }
        return URLEncoder.encode(cleaned, "UTF-8").replace("+", "%20")
    }
}

/**
 * سرور HTTP کوچک روی شبکهٔ محلی (وای‌فای) برای فرستادن «فایل فیلم گوشی» به Chromecast.
 *
 * Chromecast فقط از نشانی HTTP می‌خواند؛ پس برای فیلم‌های روی گوشی (فایل، فایل انتخاب‌شده، فیلم ساخته‌شدهٔ
 * دوبله/زیرنویس‌دار) این سرور همان یک فایل را با پشتیبانی از Range (پرش در فیلم) می‌دهد.
 *  • فقط تا وقتی ارسال برقرار است روشن می‌ماند ([stop] با پایان ارسال/بستن پخش‌کننده صدا زده می‌شود).
 *  • یک توکن تصادفی در مسیر است؛ بدون آن هیچ فایلی داده نمی‌شود، و فقط همان یک فایلِ در حال ارسال خوانده می‌شود.
 *  • فقط نشانی‌های شبکهٔ محلی (۱۰.x / ۱۷۲.۱۶ / ۱۹۲.۱۶۸) به تلویزیون داده می‌شود؛ بدون وای‌فای ارسال انجام نمی‌شود.
 */
class CastLanServer {

    /** یک منبع قابل‌خواندن با پرش: فایل یا content:// */
    interface Source {
        val length: Long
        val mime: String
        val name: String
        fun open(from: Long): InputStream
    }

    companion object {
        fun fileSource(file: File, mimeType: String): Source = object : Source {
            override val length: Long = file.length()
            override val mime: String = mimeType
            override val name: String = file.name
            override fun open(from: Long): InputStream {
                val fis = FileInputStream(file)
                if (from > 0L) fis.channel.position(from)
                return fis
            }
        }

        /** منبع از نشانی content:// (فیلم انتخاب‌شده از گوشی)؛ null اگر اندازه یا دسترسی در دسترس نیست. */
        fun uriSource(ctx: Context, uri: Uri, displayName: String, mimeType: String): Source? {
            val app = ctx.applicationContext
            val len = try {
                app.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: -1L
            } catch (_: Throwable) {
                -1L
            }
            if (len <= 0L) return null
            return object : Source {
                override val length: Long = len
                override val mime: String = mimeType
                override val name: String = displayName
                override fun open(from: Long): InputStream {
                    val pfd = app.contentResolver.openFileDescriptor(uri, "r") ?: throw IOException("no descriptor")
                    val fis = FileInputStream(pfd.fileDescriptor)
                    if (from > 0L) fis.channel.position(from)
                    return object : FilterInputStream(fis) {
                        override fun close() {
                            try { super.close() } finally { try { pfd.close() } catch (_: Throwable) { } }
                        }
                    }
                }
            }
        }

        /** نشانی IPv4 شبکهٔ محلی (ترجیحاً وای‌فای)؛ null اگر به شبکهٔ محلی وصل نیستیم. */
        fun lanAddress(): String? {
            try {
                val all = NetworkInterface.getNetworkInterfaces() ?: return null
                var best: String? = null
                var bestScore = -1
                for (ni in Collections.list(all)) {
                    if (!ni.isUp || ni.isLoopback) continue
                    val score = CastLanLogic.ifaceScore(ni.name ?: "")
                    if (score < 0) continue
                    for (a in Collections.list(ni.inetAddresses)) {
                        if (a is Inet4Address && !a.isLoopbackAddress) {
                            val ip = a.hostAddress ?: continue
                            if (!CastLanLogic.isPrivateIpv4(ip)) continue
                            if (score > bestScore) {
                                best = ip
                                bestScore = score
                            }
                        }
                    }
                }
                return best
            } catch (_: Throwable) {
                return null
            }
        }
    }

    private val token: String = ByteArray(9).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
    @Volatile private var server: ServerSocket? = null
    @Volatile private var pool: ExecutorService? = null
    @Volatile private var source: Source? = null
    private val openSockets: MutableSet<Socket> = Collections.newSetFromMap(ConcurrentHashMap<Socket, Boolean>())

    val running: Boolean get() = server != null

    /**
     * سرور را (اگر روشن نیست) روشن می‌کند و نشانی فایل را برمی‌گرداند؛ null اگر وای‌فای/شبکهٔ محلی نیست.
     * با هر فراخوانی، فایلِ داده‌شده جایگزین فایل قبلی می‌شود.
     */
    @Synchronized
    fun serve(src: Source): String? {
        val ip = lanAddress() ?: return null
        if (server == null && !startServer()) return null
        val ss = server ?: return null
        source = src
        return "http://" + ip + ":" + ss.localPort + "/" + token + "/" + CastLanLogic.safeUrlName(src.name)
    }

    @Synchronized
    fun stop() {
        source = null
        try { server?.close() } catch (_: Throwable) { }
        server = null
        for (s in openSockets.toList()) {
            try { s.close() } catch (_: Throwable) { }
        }
        openSockets.clear()
        try { pool?.shutdownNow() } catch (_: Throwable) { }
        pool = null
    }

    private fun startServer(): Boolean {
        return try {
            val ss = ServerSocket(0, 16)
            server = ss
            val ex = Executors.newCachedThreadPool(ThreadFactory { r -> Thread(r, "cast-lan").also { it.isDaemon = true } })
            pool = ex
            ex.execute { acceptLoop(ss, ex) }
            true
        } catch (_: Throwable) {
            stop()
            false
        }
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

    private fun readLine(ins: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val c = ins.read()
            if (c < 0) return if (sb.isEmpty()) null else sb.toString()
            if (c == '\n'.code) return sb.toString().trimEnd('\r')
            sb.append(c.toChar())
            if (sb.length > 8192) return null
        }
    }

    private fun head(out: OutputStream, code: Int, msg: String, extra: List<Pair<String, String>>) {
        val sb = StringBuilder("HTTP/1.1 ").append(code).append(' ').append(msg).append("\r\n")
        sb.append("Access-Control-Allow-Origin: *\r\n")
        sb.append("Access-Control-Allow-Headers: Range, Content-Type\r\n")
        sb.append("Access-Control-Allow-Methods: GET, HEAD, OPTIONS\r\n")
        sb.append("Access-Control-Expose-Headers: Content-Length, Content-Range, Accept-Ranges\r\n")
        for ((k, v) in extra) sb.append(k).append(": ").append(v).append("\r\n")
        sb.append("Connection: close\r\n\r\n")
        out.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
    }

    private fun handle(sock: Socket) {
        openSockets.add(sock)
        try {
            sock.soTimeout = 30_000
            val ins = BufferedInputStream(sock.getInputStream())
            val out = sock.getOutputStream()
            val reqLine = readLine(ins) ?: return
            var range: String? = null
            while (true) {
                val h = readLine(ins) ?: break
                if (h.isEmpty()) break
                if (h.startsWith("range:", ignoreCase = true)) range = h.substring(6).trim()
            }
            val parts = reqLine.split(' ')
            val method = (parts.getOrNull(0) ?: "").uppercase()
            val path = parts.getOrNull(1) ?: ""
            if (method == "OPTIONS") {
                head(out, 204, "No Content", listOf("Content-Length" to "0"))
                out.flush()
                return
            }
            if (method != "GET" && method != "HEAD") {
                head(out, 405, "Method Not Allowed", listOf("Content-Length" to "0"))
                out.flush()
                return
            }
            val src = source
            if (src == null || !path.startsWith("/$token/")) {
                head(out, 404, "Not Found", listOf("Content-Length" to "0"))
                out.flush()
                return
            }
            val total = src.length
            val r = CastLanLogic.parseRange(range, total)
            if (r.kind == CastLanLogic.BAD) {
                head(out, 416, "Range Not Satisfiable", listOf("Content-Range" to "bytes */$total", "Content-Length" to "0"))
                out.flush()
                return
            }
            val len = if (total <= 0L) 0L else r.length
            val extra = ArrayList<Pair<String, String>>()
            extra.add("Content-Type" to src.mime)
            extra.add("Accept-Ranges" to "bytes")
            extra.add("Content-Length" to len.toString())
            if (r.kind == CastLanLogic.PARTIAL) extra.add("Content-Range" to "bytes ${r.start}-${r.end}/$total")
            head(out, if (r.kind == CastLanLogic.PARTIAL) 206 else 200, if (r.kind == CastLanLogic.PARTIAL) "Partial Content" else "OK", extra)
            if (method == "GET" && len > 0L) {
                src.open(if (r.kind == CastLanLogic.PARTIAL) r.start else 0L).use { body ->
                    val buf = ByteArray(64 * 1024)
                    var left = len
                    while (left > 0L) {
                        val n = body.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                        if (n < 0) break
                        out.write(buf, 0, n)
                        left -= n
                    }
                }
            }
            out.flush()
        } catch (_: Throwable) {
            // تلویزیون هنگام پرش اتصال را می‌بندد؛ خطای عادی است
        } finally {
            openSockets.remove(sock)
            try { sock.close() } catch (_: Throwable) { }
        }
    }
}
