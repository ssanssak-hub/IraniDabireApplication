package com.example.persianfontkeyboard

import kotlin.math.abs

/** کارهایی که دکمهٔ «رفع مشکل» در پنجرهٔ خطای پخش‌کننده می‌تواند انجام دهد. */
enum class StreamFixAction { DATE_SETTINGS, CHANGE_VPN, REFRESH_LINKS, OTHER_LINK, CREDENTIALS, RETRY, EXTERNAL_PLAYER }

/** توضیح ساده برای کاربر به‌همراه دکمه‌های پیشنهادی (به ترتیب اهمیت). ارقام لاتین‌اند؛ صفحه خودش فارسی می‌کند. */
class StreamExplained(val title: String, val detail: String, val actions: List<StreamFixAction>)

/**
 * منطق خالص «علت خطا به زبان ساده» (با TvrErrorExplainTest آزموده می‌شود).
 * ورودی: کد HTTP درخواستِ شکست‌خورده (مانیفست یا قطعه)، اختلاف ساعت گوشی با ساعت سرور (از سرآیند Date)،
 * روشن‌بودن VPN و اینکه کانال لینک دیگری هم دارد یا نه.
 */
object StreamErrorExplain {
    /** بیش از این اختلاف (ثانیه) یعنی ساعت گوشی مشکوک است. */
    const val CLOCK_SKEW_WARN_SEC = 20L

    /** اختلاف ساعت گوشی با سرور به ثانیه (مثبت = ساعت گوشی جلوتر)؛ ۰ اگر ساعت سرور نامعلوم است. */
    fun skewSec(serverDateMs: Long, nowMs: Long): Long =
        if (serverDateMs <= 0L) 0L else (nowMs - serverDateMs) / 1000L

    fun isClockSkewed(skewSec: Long): Boolean = abs(skewSec) > CLOCK_SKEW_WARN_SEC

    /** «۴ دقیقه» / "4 minutes" (ارقام لاتین). */
    fun skewText(skewSec: Long, en: Boolean): String {
        val a = abs(skewSec)
        return when {
            a < 90L -> if (en) "$a seconds" else "$a ثانیه"
            a < 5_400L -> { val m = (a + 30L) / 60L; if (en) "$m minutes" else "$m دقیقه" }
            a < 129_600L -> { val h = (a + 1_800L) / 3_600L; if (en) "$h hours" else "$h ساعت" }
            else -> { val d = (a + 43_200L) / 86_400L; if (en) "$d days" else "$d روز" }
        }
    }

    /** سرآیند Date (مثل «Sun, 06 Nov 1994 08:49:37 GMT») به میلی‌ثانیه؛ ۰ اگر خوانده نشد. */
    fun parseHttpDate(s: String?): Long {
        if (s.isNullOrBlank()) return 0L
        return try {
            val f = java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", java.util.Locale.US)
            f.timeZone = java.util.TimeZone.getTimeZone("GMT")
            f.parse(s.trim())?.time ?: 0L
        } catch (_: Throwable) {
            0L
        }
    }

    /**
     * توضیح ساده؛ null یعنی علت مشخصی نمی‌شناسیم (پیام قبلیِ پخش‌کننده می‌ماند).
     * دکمه‌های RETRY و REFRESH_LINKS در پنجرهٔ خطا از قبل هستند؛ این‌جا فقط برای ترتیب و آزمون می‌آیند.
     */
    fun explain(httpCode: Int, skewSec: Long, vpnOn: Boolean, hasOtherLinks: Boolean, en: Boolean): StreamExplained? {
        fun t(fa: String, english: String) = if (en) english else fa
        val other = if (hasOtherLinks) listOf(StreamFixAction.OTHER_LINK) else emptyList()
        val clockCodes = httpCode == 400 || httpCode == 401 || httpCode == 403 || httpCode == 404 || httpCode == 410 || httpCode == 416
        if (clockCodes && isClockSkewed(skewSec)) {
            val amount = skewText(skewSec, en)
            return StreamExplained(
                t("ساعت گوشی $amount با سرور اختلاف دارد", "Your phone's clock is $amount off from the server"),
                t(
                    "لینک‌های توکن‌دار و پخش زندهٔ DASH به ساعت درست وابسته‌اند. تاریخ و ساعت را روی «خودکار» بگذارید؛ بعد از برگشت، پخش خودکار دوباره امتحان می‌شود.",
                    "Token links and live DASH depend on a correct clock. Set date & time to automatic; playback is retried when you come back."
                ),
                listOf(StreamFixAction.DATE_SETTINGS, StreamFixAction.RETRY)
            )
        }
        return when (httpCode) {
            401, 403 ->
                if (vpnOn) StreamExplained(
                    t("سرور قطعه‌ها را رد کرد ($httpCode) و VPN روشن است", "The server refused the stream ($httpCode) and a VPN is on"),
                    t(
                        "بعضی سرورها آی‌پی سرویس‌های VPN را نمی‌پذیرند. سرور یا کشور VPN را عوض کنید (یا VPN را خاموش کنید) و دوباره امتحان کنید.",
                        "Some servers reject VPN IP addresses. Switch the VPN server or country (or turn the VPN off) and try again."
                    ),
                    listOf(StreamFixAction.CHANGE_VPN) + other + listOf(StreamFixAction.REFRESH_LINKS)
                ) else StreamExplained(
                    t("سرور دسترسی را رد کرد ($httpCode)", "The server refused access ($httpCode)"),
                    t(
                        "یا لینکِ توکن‌دار منقضی شده، یا کانال نام کاربری و رمز (اشتراک) می‌خواهد، یا فقط از منطقهٔ دیگری باز می‌شود.",
                        "The tokenised link may have expired, the channel may need a username and password, or it may only open from another region."
                    ),
                    listOf(StreamFixAction.REFRESH_LINKS, StreamFixAction.CREDENTIALS) + other
                )
            404, 410 -> StreamExplained(
                t("لینک منقضی شده یا برداشته شده ($httpCode)", "The link has expired or been removed ($httpCode)"),
                t("لینک‌های تازهٔ این کانال را از منبع‌ها بگیرید.", "Fetch this channel's fresh links from the sources."),
                listOf(StreamFixAction.REFRESH_LINKS) + other
            )
            429 -> StreamExplained(
                t("سرور درخواست‌ها را محدود کرد (429)", "The server is rate-limiting you (429)"),
                t("چند دقیقه صبر کنید یا لینک دیگری را امتحان کنید.", "Wait a few minutes or try another link."),
                listOf(StreamFixAction.RETRY) + other
            )
            400, 416 -> StreamExplained(
                t("سرور درخواست را نپذیرفت ($httpCode)", "The server rejected the request ($httpCode)"),
                t("گاهی با تلاش دوباره یا لینک دیگر درست می‌شود.", "A retry or another link often fixes it."),
                listOf(StreamFixAction.RETRY) + other
            )
            in 500..599 -> StreamExplained(
                t("خطای سرور ($httpCode)؛ معمولاً موقتی است", "Server error ($httpCode); usually temporary"),
                t("کمی بعد دوباره امتحان کنید یا لینک دیگری را باز کنید.", "Try again shortly or open another link."),
                listOf(StreamFixAction.RETRY) + other
            )
            else -> null
        }
    }

    fun label(a: StreamFixAction, en: Boolean): String = when (a) {
        StreamFixAction.DATE_SETTINGS -> if (en) "🕒 Open date & time settings" else "🕒 باز کردن تنظیمات تاریخ و ساعت"
        StreamFixAction.CHANGE_VPN -> if (en) "🛡 Open VPN settings" else "🛡 باز کردن تنظیمات VPN"
        StreamFixAction.REFRESH_LINKS -> if (en) "🔄 Refresh links" else "🔄 به‌روزرسانی لینک‌ها"
        StreamFixAction.OTHER_LINK -> if (en) "🔁 Another link" else "🔁 لینک دیگر"
        StreamFixAction.CREDENTIALS -> if (en) "🔐 Username and password" else "🔐 نام کاربری و رمز"
        StreamFixAction.RETRY -> if (en) "🔁 Retry" else "🔁 تلاش دوباره"
        StreamFixAction.EXTERNAL_PLAYER -> if (en) "▶ Open in another player" else "▶ باز کردن در پلیر دیگر"
    }
}
