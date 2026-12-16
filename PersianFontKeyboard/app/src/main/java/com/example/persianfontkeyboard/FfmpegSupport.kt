package com.example.persianfontkeyboard

import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode

/**
 * بررسی این‌که FFmpeg واقعاً در همین نسخهٔ نصب‌شده کار می‌کند و چه کدک‌هایی دارد.
 *
 * قبلاً هر خطایی (حتی نبودن کتابخانهٔ بومی روی گوشی، نبودن کدک، یا خطای خود دستور) در یک
 * `catch (Throwable)` بی‌صدا به null تبدیل می‌شد و کاربر فقط پیام کلی «FFmpeg ناموفق بود یا نصب نیست»
 * را می‌دید. این شیء علت دقیق را نگه می‌دارد تا در پیام خطا نمایش داده شود.
 */
object FfmpegSupport {

    class Caps(
        /** FFmpeg اجرا شد (کتابخانهٔ بومی بارگذاری شد). */
        val ok: Boolean,
        /** علت کار نکردن FFmpeg (فقط وقتی ok == false). */
        val problem: String?,
        /** رمزگشای libvpx-vp9 (لازم برای خواندن آلفای شفاف WEBM تلگرام). */
        val vp9Decoder: Boolean,
        val webpEncoder: Boolean,
        val webpAnimEncoder: Boolean
    ) {
        fun summary(): String =
            "libvpx-vp9=" + (if (vp9Decoder) "✓" else "✗") +
                ", libwebp=" + (if (webpEncoder) "✓" else "✗") +
                ", libwebp_anim=" + (if (webpAnimEncoder) "✓" else "✗")
    }

    /**
     * FFmpegKit چند جلسهٔ همزمان را می‌پذیرد ولی دانلود پک تلگرام با چند نخ، چندین تبدیل سنگین را
     * هم‌زمان می‌چیند (حافظه/پردازنده)؛ پس تبدیل‌ها پشت‌سرهم و زیر این قفل اجرا می‌شوند.
     */
    val lock = Any()

    @Volatile private var cached: Caps? = null
    @Volatile private var httpsCached: Boolean? = null

    /** نتیجهٔ موفق کش می‌شود؛ شکست کش نمی‌شود تا با رفع مشکل (مثلاً آزاد شدن حافظه) دوباره امتحان شود. */
    fun caps(): Caps {
        cached?.let { return it }
        synchronized(this) {
            cached?.let { return it }
            val c = probe()
            if (c.ok) cached = c
            return c
        }
    }

    /**
     * آیا FFmpegِ داخل برنامه پروتکل `https` (یعنی TLS) دارد؟
     * اگر نداشته باشد، خواندن نشانی‌های https با خطای «https protocol not found» شکست می‌خورد؛ در آن حالت
     * (مثلاً در خواندن صدای کانال زنده) باید از پراکسی محلی (LocalHlsProxy) استفاده کرد.
     * این تابع FFmpeg را اجرا می‌کند؛ از نخ اصلی صدا نزنید. اگر بررسی نشد، «ندارد» فرض می‌شود (پراکسی همیشه امن است).
     */
    fun supportsHttps(): Boolean {
        httpsCached?.let { return it }
        return try {
            val s = FFmpegKit.execute("-hide_banner -protocols")
            val out = s.allLogsAsString.orEmpty()
            if (out.contains("http", true)) {
                val has = Regex("\\bhttps\\b").containsMatchIn(out)
                httpsCached = has
                has
            } else {
                false
            }
        } catch (_: Throwable) {
            false
        }
    }

    /** آخرین خط‌های گزارش یک جلسه (کوتاه‌شده) برای نمایش در پیام خطا. */
    fun logTail(session: com.arthenica.ffmpegkit.Session?, max: Int = 220): String {
        if (session == null) return ""
        val all = try { session.allLogsAsString.orEmpty() } catch (_: Throwable) { "" }
        val lines = all.lines().map { it.trim() }.filter { it.isNotEmpty() }
        // خط‌های «Error»/«Unknown»/«not found» مهم‌ترند؛ اگر نبود، آخرین خط‌ها
        val important = lines.filter {
            it.contains("error", true) || it.contains("unknown", true) ||
                it.contains("not found", true) || it.contains("invalid", true) ||
                it.contains("unsupported", true) || it.contains("failed", true)
        }
        val pick = (if (important.isNotEmpty()) important else lines).takeLast(3).joinToString(" | ")
        return if (pick.length > max) pick.takeLast(max) else pick
    }

    private fun probe(): Caps {
        return try {
            val v = FFmpegKit.execute("-hide_banner -version")
            if (!ReturnCode.isSuccess(v.returnCode)) {
                return Caps(false, "FFmpeg -version → " + v.returnCode + " " + logTail(v), false, false, false)
            }
            val dec = try { FFmpegKit.execute("-hide_banner -decoders").allLogsAsString.orEmpty() } catch (_: Throwable) { "" }
            val enc = try { FFmpegKit.execute("-hide_banner -encoders").allLogsAsString.orEmpty() } catch (_: Throwable) { "" }
            Caps(
                ok = true,
                problem = null,
                vp9Decoder = dec.contains("libvpx-vp9"),
                webpEncoder = Regex("""\blibwebp\b""").containsMatchIn(enc),
                webpAnimEncoder = enc.contains("libwebp_anim")
            )
        } catch (t: Throwable) {
            // UnsatisfiedLinkError / NoClassDefFoundError / ExceptionInInitializerError و ...
            Caps(false, t.javaClass.simpleName + ": " + (t.message ?: "").take(160), false, false, false)
        }
    }
}
