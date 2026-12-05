package com.example.persianfontkeyboard

import java.net.URLDecoder
import java.util.Locale

/**
 * ابزارهای خالص (بدون وابستگی به اندروید) برای «پخش زنده فیلم»:
 * قالب‌بندی حجم/سرعت/زمان، ساختن نام فایل امن، و تشخیص نوع لینک.
 * چون به Context نیاز ندارد، با تست واحد (MovieFormatTest) بررسی می‌شود.
 * ارقام همیشه لاتین برگردانده می‌شوند؛ صفحه‌ها خودشان با TehranTime.faDigits فارسی می‌کنند.
 */
object MovieFormat {

    /** پسوندهای ویدئویی که برنامه می‌شناسد و در «فیلم‌های ساخته‌شده» نشان می‌دهد. */
    val VIDEO_EXTS: Set<String> = setOf("mp4", "mkv", "webm", "avi", "mov", "m4v", "3gp", "ts", "flv", "wmv", "mpg", "mpeg")

    /** حجم: «۱۲٫۳ مگابایت» / «12.3 MB». مقدار منفی یعنی نامشخص. */
    fun bytes(n: Long, fa: Boolean): String {
        if (n < 0) return if (fa) "نامشخص" else "unknown"
        val units = if (fa) arrayOf("بایت", "کیلوبایت", "مگابایت", "گیگابایت") else arrayOf("B", "KB", "MB", "GB")
        var v = n.toDouble()
        var i = 0
        while (v >= 1024.0 && i < units.size - 1) {
            v /= 1024.0
            i++
        }
        val num = if (i == 0) v.toLong().toString() else String.format(Locale.US, if (v >= 100.0) "%.0f" else "%.1f", v)
        return "$num ${units[i]}"
    }

    fun speed(bytesPerSec: Double, fa: Boolean): String {
        if (bytesPerSec <= 0.0 || bytesPerSec.isNaN()) return if (fa) "۰ بایت/ثانیه" else "0 B/s"
        return bytes(bytesPerSec.toLong(), fa) + (if (fa) "/ثانیه" else "/s")
    }

    /** ساعت‌شمار فیلم: 5:07 یا 1:05:07. */
    fun clock(ms: Long): String {
        val total = (if (ms < 0) 0 else ms) / 1000
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s) else String.format(Locale.US, "%d:%02d", m, s)
    }

    /** زمان باقی‌مانده: «۲:۳۰ مانده». مقدار منفی یعنی نامشخص. */
    fun eta(seconds: Long, fa: Boolean): String {
        if (seconds < 0) return if (fa) "زمان نامشخص" else "time unknown"
        val c = clock(seconds * 1000)
        return if (fa) "$c مانده" else "$c left"
    }

    fun percent(done: Long, total: Long): Int =
        if (total <= 0L) 0 else ((done.toDouble() / total.toDouble()) * 100.0).toInt().coerceIn(0, 100)

    /** ثانیه‌های باقی‌مانده بر پایهٔ سرعت؛ ‎-1 یعنی نامشخص. */
    fun etaSeconds(done: Long, total: Long, bytesPerSec: Double): Long {
        if (total <= 0L || bytesPerSec < 1.0) return -1L
        val left = total - done
        if (left <= 0L) return 0L
        return Math.ceil(left / bytesPerSec).toLong()
    }

    fun speedLabel(s: Float): String {
        val r = Math.round(s * 100f) / 100f
        val txt = if (r == r.toInt().toFloat()) r.toInt().toString() else String.format(Locale.US, "%.2f", r).trimEnd('0').trimEnd('.')
        return txt + "×"
    }

    /** نام فایل امن (بدون نویسه‌های ممنوع)، حداکثر ۸۰ نویسه؛ اگر چیزی نماند «movie». */
    fun sanitize(name: String): String {
        val clean = name
            .replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trim('.')
            .trim()
            .take(80)
            .trim()
        return if (clean.isEmpty()) "movie" else clean
    }

    private fun pathOf(url: String): String = url.substringBefore('#').substringBefore('?').trimEnd('/')

    fun extFromUrl(url: String): String? {
        val last = pathOf(url).substringAfterLast('/')
        if (!last.contains('.')) return null
        val ext = last.substringAfterLast('.').lowercase(Locale.ROOT)
        return if (ext in VIDEO_EXTS) ext else null
    }

    fun titleFromUrl(url: String): String {
        var last = pathOf(url).substringAfterLast('/')
        last = try { URLDecoder.decode(last, "UTF-8") } catch (_: Exception) { last }
        if (last.contains('.')) {
            val ext = last.substringAfterLast('.').lowercase(Locale.ROOT)
            if (ext in VIDEO_EXTS || ext.length <= 4) last = last.substringBeforeLast('.')
        }
        return sanitize(last)
    }

    fun extFromMime(mime: String?): String? {
        val m = mime?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT) ?: return null
        return when (m) {
            "video/mp4", "application/mp4" -> "mp4"
            "video/x-matroska" -> "mkv"
            "video/webm" -> "webm"
            "video/quicktime" -> "mov"
            "video/x-msvideo" -> "avi"
            "video/mp2t" -> "ts"
            "video/3gpp" -> "3gp"
            "video/x-flv" -> "flv"
            "video/x-ms-wmv" -> "wmv"
            "video/mpeg" -> "mpg"
            else -> null
        }
    }

    fun isHls(url: String): Boolean {
        val p = pathOf(url).lowercase(Locale.ROOT)
        return p.endsWith(".m3u8") || p.endsWith(".m3u")
    }

    fun isDash(url: String): Boolean = pathOf(url).lowercase(Locale.ROOT).endsWith(".mpd")

    /** لینک http/https معتبر است؟ */
    fun isHttpUrl(url: String): Boolean {
        val u = url.trim().lowercase(Locale.ROOT)
        return (u.startsWith("http://") || u.startsWith("https://")) && u.length > 10 && !u.contains(' ')
    }

    /** از «bytes 100-999/1000» عدد ۱۰۰۰ را برمی‌گرداند؛ ‎-1 یعنی نامشخص. */
    fun contentRangeTotal(header: String?): Long {
        val tail = header?.substringAfterLast('/')?.trim() ?: return -1L
        return tail.toLongOrNull() ?: -1L
    }

    /** نام فایل از سرآیند Content-Disposition (اگر باشد). */
    fun filenameFromDisposition(header: String?): String? {
        if (header.isNullOrBlank()) return null
        val star = Regex("filename\\*\\s*=\\s*[^']*''([^;]+)", RegexOption.IGNORE_CASE).find(header)?.groupValues?.get(1)
        if (star != null) {
            return try { URLDecoder.decode(star.trim(), "UTF-8") } catch (_: Exception) { star.trim() }
        }
        val plain = Regex("filename\\s*=\\s*\"?([^\";]+)\"?", RegexOption.IGNORE_CASE).find(header)?.groupValues?.get(1)
        return plain?.trim()
    }

    /** متن هدرها («Name: value» در هر خط) را به نقشه تبدیل می‌کند؛ خط‌های نامعتبر و هدرهای ممنوع نادیده گرفته می‌شوند. */
    fun parseHeaders(text: String?): Map<String, String> {
        if (text.isNullOrBlank()) return emptyMap()
        val banned = setOf("range", "host", "content-length", "connection", "transfer-encoding")
        val out = LinkedHashMap<String, String>()
        for (raw in text.lines()) {
            val i = raw.indexOf(':')
            if (i <= 0) continue
            val k = raw.substring(0, i).trim()
            val v = raw.substring(i + 1).trim()
            if (k.isEmpty() || v.isEmpty() || k.any { it.isWhitespace() } || k.lowercase(Locale.ROOT) in banned) continue
            out[k] = v
        }
        return out
    }

    /** نخستین لینک http(s) داخل یک متن (مثلاً متن اشتراک‌گذاری شده از تلگرام)؛ null اگر نبود. */
    fun extractUrl(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val m = Regex("https?://[^\\s<>\"']+", RegexOption.IGNORE_CASE).find(text) ?: return null
        return m.value.trimEnd('.', ',', ')', ';', '،')
    }

    /** پخش تطبیقی (HLS/DASH) که با FFmpeg دانلود می‌شود. */
    fun isAdaptive(url: String): Boolean = isHls(url) || isDash(url)
}
