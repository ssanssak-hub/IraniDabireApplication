package com.example.persianfontkeyboard

import android.content.Context
import android.util.Xml
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.GZIPInputStream

/**
 * راهنمای برنامه‌ها (EPG) برای «پخش زنده شبکه‌های تلویزیونی و رادیویی».
 *
 * آدرس EPG از سرخط `#EXTM3U` (url-tvg) یا از اشتراک Xtream می‌آید (`StreamChannel.epgUrl`)؛ فایل XMLTV (ساده یا gzip)
 * یک‌بار دانلود و ۶ ساعت نگه داشته می‌شود و برای هر کانال فقط برنامه‌های همان کانال در بازهٔ «۱ ساعت پیش تا ۳۶ ساعت بعد»
 * خوانده می‌شود (جریانی؛ بدون بارگذاری کل فایل در حافظه).
 * همهٔ توابع مسدودکننده‌اند و باید روی نخ پس‌زمینه صدا زده شوند.
 */
object TvrEpg {

    class Prog(val start: Long, val stop: Long, val title: String, val desc: String)

    private const val TTL_MS = 6L * 3600_000L
    private const val MAX_BYTES = 150L * 1024 * 1024

    private class Cached(val at: Long, val list: List<Prog>)

    private val memo = HashMap<String, Cached>()

    private fun epgFile(ctx: Context, url: String): File {
        val dir = File(ctx.applicationContext.cacheDir, "satellite_tv").apply { mkdirs() }
        return File(dir, "epg_" + Integer.toHexString(url.hashCode()) + ".xml")
    }

    /** XMLTV را (در صورت نیاز) دانلود می‌کند؛ gzip خودکار باز می‌شود. */
    private fun ensureFile(ctx: Context, url: String): File {
        val f = epgFile(ctx, url)
        if (f.isFile && f.length() > 0 && System.currentTimeMillis() - f.lastModified() < TTL_MS) return f
        val req = Request.Builder().url(url).header("User-Agent", TvrRepo.DEFAULT_UA).build()
        val client = TvrRepo.http.newBuilder().readTimeout(90, java.util.concurrent.TimeUnit.SECONDS).build()
        client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw java.io.IOException("HTTP " + r.code)
            val tmp = File(f.parentFile, f.name + ".tmp")
            val raw = r.body.byteStream().buffered()
            raw.mark(4)
            val b0 = raw.read()
            val b1 = raw.read()
            raw.reset()
            val src: InputStream = if (b0 == 0x1f && b1 == 0x8b) GZIPInputStream(raw) else raw
            var total = 0L
            tmp.outputStream().buffered().use { out ->
                val buf = ByteArray(32 * 1024)
                while (true) {
                    val n = src.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > MAX_BYTES) throw java.io.IOException("EPG too large")
                    out.write(buf, 0, n)
                }
            }
            if (f.exists()) f.delete()
            tmp.renameTo(f)
        }
        return f
    }

    private val F_TZ = SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US)
    private val F_UTC = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }

    private fun parseTime(s: String?): Long {
        if (s.isNullOrBlank()) return 0L
        val t = s.trim()
        return try {
            synchronized(F_TZ) { if (t.length > 14) F_TZ.parse(t)!!.time else F_UTC.parse(t.take(14))!!.time }
        } catch (_: Throwable) {
            0L
        }
    }

    /** برنامه‌های کانال [tvgId]، مرتب‌شده بر اساس زمان شروع. خطا (شبکه، فایل خراب) پرتاب می‌شود. */
    fun programmes(ctx: Context, epgUrl: String, tvgId: String): List<Prog> {
        require(epgUrl.isNotBlank() && tvgId.isNotBlank())
        val memoKey = "$epgUrl|${tvgId.lowercase(Locale.ROOT)}"
        synchronized(memo) {
            memo[memoKey]?.let { if (System.currentTimeMillis() - it.at < 15 * 60_000L) return it.list }
        }
        val file = ensureFile(ctx, epgUrl)
        val now = System.currentTimeMillis()
        val from = now - 3600_000L
        val to = now + 36 * 3600_000L
        val out = ArrayList<Prog>()
        FileInputStream(file).buffered().use { ins ->
            val p = Xml.newPullParser()
            p.setInput(ins, null)
            var ev = p.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && p.name == "programme") {
                    val ch = p.getAttributeValue(null, "channel").orEmpty()
                    val match = ch.equals(tvgId, ignoreCase = true)
                    val st = if (match) parseTime(p.getAttributeValue(null, "start")) else 0L
                    val en = if (match) parseTime(p.getAttributeValue(null, "stop")) else 0L
                    var title = ""
                    var desc = ""
                    // محتوای این برنامه را تا پایانش می‌خوانیم (برای رد کردن برنامه‌های کانال‌های دیگر هم لازم است)
                    var depth = 1
                    while (depth > 0) {
                        ev = p.next()
                        if (ev == XmlPullParser.START_TAG) {
                            depth++
                            if (match && p.name == "title" && title.isEmpty()) title = readText(p)
                            else if (match && p.name == "desc" && desc.isEmpty()) desc = readText(p)
                            if (p.eventType == XmlPullParser.END_TAG) depth--
                        } else if (ev == XmlPullParser.END_TAG) {
                            depth--
                        } else if (ev == XmlPullParser.END_DOCUMENT) {
                            break
                        }
                    }
                    if (match && st > 0 && en > st && en >= from && st <= to && title.isNotBlank()) out.add(Prog(st, en, title.trim(), desc.trim()))
                }
                ev = p.next()
            }
        }
        out.sortBy { it.start }
        synchronized(memo) { memo[memoKey] = Cached(System.currentTimeMillis(), out) }
        return out
    }

    /** متن یک عنصر را می‌خواند و پارسر را روی برچسب پایانی همان عنصر می‌گذارد. */
    private fun readText(p: XmlPullParser): String {
        return try {
            val t = p.nextText().orEmpty()
            t
        } catch (_: Throwable) {
            ""
        }
    }

    /** «الان» و «بعدی» در لحظهٔ [now]. */
    fun nowNext(list: List<Prog>, now: Long = System.currentTimeMillis()): Pair<Prog?, Prog?> {
        val cur = list.firstOrNull { it.start <= now && now < it.stop }
        val next = list.firstOrNull { it.start > now }
        return cur to next
    }

    fun hhmm(ms: Long): String = SimpleDateFormat("HH:mm", Locale.US).format(Date(ms))
}
