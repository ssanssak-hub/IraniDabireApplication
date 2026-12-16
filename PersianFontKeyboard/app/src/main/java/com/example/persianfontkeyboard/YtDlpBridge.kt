package com.example.persianfontkeyboard

import android.content.Context
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import org.json.JSONObject
import java.util.Locale

/**
 * پل به yt-dlp (کتابخانهٔ youtubedl-android) برای گرفتن «لینک مستقیم فیلم» از یوتیوب، اینستاگرام، آپارات و صدها سایت دیگر.
 *
 * فقط «لینک» را می‌گیرد (--dump-single-json)؛ خود دانلود/پخش را همان موتور قبلی برنامه انجام می‌دهد.
 * اگر yt-dlp همراه برنامه قدیمی شده باشد (یوتیوب مرتب تغییر می‌کند)، یک بار در هر اجرای برنامه خودکار به‌روز می‌شود.
 */
object YtDlpBridge {

    @Volatile private var inited = false
    @Volatile private var updatedThisRun = false
    private val lock = Any()

    private fun ensureInit(ctx: Context) {
        if (inited) return
        synchronized(lock) {
            if (inited) return
            try {
                YoutubeDL.getInstance().init(ctx.applicationContext)
                inited = true
            } catch (e: Exception) {
                throw MovieLinkResolver.ResolveException(
                    "موتور استخراج لینک راه‌اندازی نشد: ${e.message}",
                    "The link extractor couldn't start: ${e.message}"
                )
            }
        }
    }

    /** yt-dlp را به‌روز می‌کند (حداکثر یک بار در هر اجرا). خطا نادیده گرفته می‌شود. */
    private fun updateOnce(ctx: Context): Boolean {
        if (updatedThisRun) return false
        updatedThisRun = true
        return try {
            YoutubeDL.getInstance().updateYoutubeDL(ctx.applicationContext, YoutubeDL.UpdateChannel.STABLE)
            true
        } catch (_: Throwable) {
            false
        }
    }

    /** انتخاب‌گر قالب: یک فایل یکپارچه (تصویر+صدا) تا ارتفاع خواسته. */
    fun formatSelector(maxHeight: Int): String =
        if (maxHeight > 0) "b[height<=$maxHeight]/b/best" else "b/best"

    /** آرگومان‌های اضافهٔ یوتیوب؛ کلاینت android_vr نه PO-Token می‌خواهد نه موتور جاوااسکریپت. */
    private const val YT_ARGS = "youtube:player_client=android_vr,ios"

    fun resolve(ctx: Context, url: String, userHeaders: String, maxHeight: Int): MovieLinkResolver.Resolved {
        ensureInit(ctx)
        val isYoutube = MovieLinkResolver.kindOf(url) == MovieLinkResolver.Kind.YOUTUBE
        var lastError: Exception? = null
        // تلاش ۱: با کلاینت مخصوص یوتیوب؛ تلاش ۲: تنظیم پیش‌فرض؛ تلاش ۳ (پس از به‌روزرسانی): دوباره پیش‌فرض
        val plans = ArrayList<Boolean>() // true = با extractor-args
        if (isYoutube) plans.add(true)
        plans.add(false)
        for (round in 0..1) {
            for (useArgs in plans) {
                try {
                    return runOnce(url, userHeaders, maxHeight, useArgs)
                } catch (e: MovieLinkResolver.ResolveException) {
                    throw e
                } catch (e: Exception) {
                    lastError = e
                }
            }
            if (round == 0 && !updateOnce(ctx)) break
        }
        throw explain(lastError)
    }

    private fun runOnce(url: String, userHeaders: String, maxHeight: Int, ytArgs: Boolean): MovieLinkResolver.Resolved {
        val req = YoutubeDLRequest(url)
        req.addOption("--dump-single-json")
        req.addOption("--no-playlist")
        req.addOption("--no-warnings")
        req.addOption("--socket-timeout", "20")
        req.addOption("-f", formatSelector(maxHeight))
        if (ytArgs) req.addOption("--extractor-args", YT_ARGS)
        for ((k, v) in MovieFormat.parseHeaders(userHeaders)) req.addOption("--add-header", "$k:$v")
        val out = YoutubeDL.getInstance().execute(req).out
        return parseInfoJson(out)
    }

    /** خروجی --dump-single-json ← لینک مستقیم + عنوان + هدرهای لازم. (خالص؛ تست‌شدنی) */
    fun parseInfoJson(out: String): MovieLinkResolver.Resolved {
        val start = out.indexOf('{')
        if (start < 0) throw IllegalStateException("empty yt-dlp output")
        val o = JSONObject(out.substring(start))
        var url = o.optString("url")
        var headersObj: JSONObject? = o.optJSONObject("http_headers")
        if (!MovieFormat.isHttpUrl(url)) {
            val rd = o.optJSONArray("requested_downloads")?.optJSONObject(0)
            val rf = o.optJSONArray("requested_formats")?.optJSONObject(0)
            val src = rd ?: rf
            url = src?.optString("url").orEmpty()
            if (src?.optJSONObject("http_headers") != null) headersObj = src.optJSONObject("http_headers")
        }
        if (!MovieFormat.isHttpUrl(url)) throw IllegalStateException("yt-dlp returned no url")
        val title = o.optString("title").takeIf { it.isNotBlank() }
        return MovieLinkResolver.Resolved(url, title, headerText(headersObj), "yt-dlp")
    }

    /** فقط هدرهایی که برای پخش/دانلود لازم‌اند؛ Accept-Encoding عمداً حذف می‌شود (فایل خراب می‌شد). */
    fun headerText(h: JSONObject?): String {
        if (h == null) return ""
        val keep = setOf("user-agent", "referer", "origin", "cookie")
        val lines = ArrayList<String>()
        val it = h.keys()
        while (it.hasNext()) {
            val k = it.next()
            if (k.lowercase(Locale.ROOT) in keep) {
                val v = h.optString(k)
                if (v.isNotBlank()) lines.add("$k: $v")
            }
        }
        return lines.joinToString("\n")
    }

    /** پیام خطای yt-dlp را به توضیح قابل‌فهم و راه‌حل تبدیل می‌کند. */
    fun explain(e: Exception?): MovieLinkResolver.ResolveException {
        val raw = (e?.message ?: "").trim()
        val low = raw.lowercase(Locale.ROOT)
        fun ex(fa: String, en: String) = MovieLinkResolver.ResolveException(fa, en)
        return when {
            "private video" in low || "this video is private" in low ->
                ex("این ویدیو خصوصی است", "This video is private")
            "login required" in low || "log in" in low || "sign in" in low || "cookies" in low || "rate-limit" in low || "empty media response" in low ->
                ex(
                    "این سایت برای این ویدیو ورود به حساب می‌خواهد (اینستاگرام و یوتیوب گاهی چنین‌اند). " +
                        "در کادر «هدرهای پیشرفته» خطی به شکل «Cookie: …» با کوکی حساب خودتان بگذارید و دوباره امتحان کنید.",
                    "This site wants you to be logged in for this video (Instagram and YouTube sometimes do). " +
                        "Put a line like “Cookie: …” with your own account's cookie in the Advanced headers box and try again."
                )
            "unavailable" in low || "not available" in low || "removed" in low ->
                ex("این ویدیو در دسترس نیست (حذف شده یا در منطقهٔ شما محدود است)", "This video isn't available (removed or region-restricted)")
            "unsupported url" in low ->
                ex("این آدرس پشتیبانی نمی‌شود یا فیلمی در آن پیدا نشد", "This address isn't supported or no video was found in it")
            "unable to download" in low || "timed out" in low || "network" in low || "urlopen" in low ->
                ex("اتصال به سایت برقرار نشد؛ اینترنت یا فیلترشکن را بررسی کنید", "Couldn't reach the site; check the internet or VPN")
            else -> ex(
                "استخراج لینک فیلم ناموفق بود" + (if (raw.isNotEmpty()) ": " + raw.lines().last { it.isNotBlank() }.take(160) else ""),
                "Extracting the movie link failed" + (if (raw.isNotEmpty()) ": " + raw.lines().last { it.isNotBlank() }.take(160) else "")
            )
        }
    }
}
