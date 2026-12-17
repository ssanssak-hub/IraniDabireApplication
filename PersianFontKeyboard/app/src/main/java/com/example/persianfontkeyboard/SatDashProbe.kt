package com.example.persianfontkeyboard

import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import kotlin.math.abs

/**
 * Extra checks for DASH (.mpd) links used by the "diagnose" dialog.
 *
 * The manifest itself is already fetched by SatDiagnose. The player however also requests
 * the UTCTiming URL and the media segments, and ERROR_CODE_IO_BAD_HTTP_STATUS usually comes
 * from one of those. This probe tests them (with the same headers the player uses) and
 * compares the phone clock with the server clock, because live DASH computes segment numbers
 * from the device clock.
 */
object SatDashProbe {
    private const val TIMEOUT_MS = 10_000
    private const val CLOCK_SKEW_WARN_SEC = 20L

    /** Set by the last [run]: the phone clock is off by more than [CLOCK_SKEW_WARN_SEC] seconds. */
    @Volatile
    var clockSkewDetected: Boolean = false
        private set

    private class Probe(val code: Int, val dateMs: Long, val error: String)

    private fun request(url: String, headers: Map<String, String>): Probe {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = true
                val ua = headers.entries.firstOrNull { it.key.equals("User-Agent", true) }?.value
                setRequestProperty("User-Agent", ua ?: SatRepo.DEFAULT_UA)
                // ExoPlayer's DefaultHttpDataSource asks for identity encoding; mimic it.
                setRequestProperty("Accept-Encoding", "identity")
                for ((k, v) in headers) {
                    if (k.equals("User-Agent", true)) continue
                    val value = v.replace("\r", "").replace("\n", "")
                    if (k.isNotBlank() && value.isNotBlank()) setRequestProperty(k, value)
                }
                setRequestProperty("Range", "bytes=0-1023")
            }
            Probe(conn.responseCode, conn.getHeaderFieldDate("Date", 0L), "")
        } catch (t: Throwable) {
            Probe(-1, 0L, t.javaClass.simpleName + (t.message?.let { ": $it" } ?: ""))
        } finally {
            try { conn?.disconnect() } catch (_: Throwable) {}
        }
    }

    private fun attr(tag: String, name: String): String? =
        Regex("\\b" + name + "\\s*=\\s*\"([^\"]*)\"").find(tag)?.groupValues?.get(1)

    private fun resolve(base: String, ref: String): String? =
        try { URI(base).resolve(ref.trim()).toString() } catch (_: Throwable) { null }

    private fun explain(code: Int): String = when (code) {
        401, 403 -> AppLang.t(
            "سرور دسترسی به قطعه‌ها را رد کرده. معمولاً یعنی IP (به‌خصوص IP سرور VPN) یا منطقه پذیرفته نمی‌شود. کشور سرور VPN را عوض کنید.",
            "The server refuses the media segments. Usually the IP (esp. a VPN server IP) or region is rejected. Try another VPN country."
        )
        404, 410 -> AppLang.t(
            "قطعه پیدا نشد. لینک تغییر کرده یا ساعت گوشی با سرور هم‌خوان نیست؛ تاریخ و ساعت را روی «خودکار» بگذارید.",
            "Segment not found. The link changed or the phone clock is off; set date & time to automatic."
        )
        400, 416 -> AppLang.t(
            "سرور درخواست را نپذیرفت (شاید هدر یا Range). یک بار دیگر امتحان کنید.",
            "The server rejected the request (maybe headers or Range). Try again."
        )
        else -> AppLang.t("پاسخ غیرعادی از سرور.", "Unexpected server response.")
    }

    /** Runs the DASH-specific checks and reports each result through [emit]. */
    fun run(
        mpd: String,
        mpdUrl: String,
        headers: Map<String, String>,
        emit: (SatDiagLevel, String, String) -> Unit
    ) {
        clockSkewDetected = false

        // 1) phone clock vs server clock
        val srv = request(mpdUrl, headers)
        if (srv.dateMs > 0L) {
            val diffSec = (System.currentTimeMillis() - srv.dateMs) / 1000L
            if (abs(diffSec) > CLOCK_SKEW_WARN_SEC) {
                clockSkewDetected = true
                emit(
                    SatDiagLevel.WARN,
                    AppLang.t("ساعت گوشی ${abs(diffSec)} ثانیه با سرور اختلاف دارد",
                        "Phone clock differs from the server by ${abs(diffSec)}s"),
                    AppLang.t("در پخش زندهٔ DASH شمارهٔ قطعه از ساعت گوشی حساب می‌شود؛ با اختلاف زیاد قطعه‌ها ۴۰۴ می‌دهند. تاریخ و ساعت را روی «خودکار» بگذارید (دکمهٔ «تنظیمات ساعت» پایین همین پنجره).",
                        "Live DASH derives segment numbers from the device clock; a big skew gives 404 on segments. Set date & time to automatic (see the “Clock settings” button below).")
                )
            } else {
                emit(SatDiagLevel.OK, AppLang.t("ساعت گوشی با سرور هم‌خوان است", "Phone clock matches the server"), "")
            }
        }

        // 2) UTCTiming (only HTTP based schemes)
        val utc = Regex("<UTCTiming\\b[^>]*>").find(mpd)?.value
        if (utc != null) {
            val scheme = attr(utc, "schemeIdUri").orEmpty()
            val value = attr(utc, "value").orEmpty().trim().split(Regex("\\s+")).firstOrNull().orEmpty()
            if (scheme.contains("http", true) && value.startsWith("http", true)) {
                val r = request(value, headers)
                if (r.code in 200..299) {
                    emit(SatDiagLevel.OK, AppLang.t("آدرس ساعت DASH پاسخ داد", "DASH time source answered"), "HTTP ${r.code}")
                } else {
                    emit(
                        SatDiagLevel.FAIL,
                        AppLang.t("آدرس ساعت DASH خطا داد", "DASH time source failed"),
                        (if (r.code > 0) "HTTP ${r.code}" else r.error) + "\n" + value
                    )
                }
            }
        }

        // 3) first (initialization) segment
        val tpl = Regex("<SegmentTemplate\\b[^>]*>").find(mpd)?.value
        val init = tpl?.let { attr(it, "initialization") }
        val rep = Regex("<Representation\\b[^>]*>").find(mpd)?.value
        if (init == null || rep == null) {
            emit(
                SatDiagLevel.INFO,
                AppLang.t("قطعه‌های ویدیو آزموده نشد", "Media segments were not tested"),
                AppLang.t("این MPD الگوی initialization ندارد؛ فقط خود مانیفست بررسی شد.",
                    "This MPD has no initialization template; only the manifest was checked.")
            )
            return
        }
        val baseRaw = Regex("<BaseURL[^>]*>([^<]+)</BaseURL>").find(mpd)?.groupValues?.get(1)?.trim()
        val base = if (baseRaw != null) resolve(mpdUrl, baseRaw) ?: mpdUrl else mpdUrl
        val rel = init
            .replace("\$RepresentationID\$", attr(rep, "id").orEmpty())
            .replace("\$Bandwidth\$", attr(rep, "bandwidth").orEmpty())
        val segUrl = if (rel.contains('$')) null else resolve(base, rel)
        if (segUrl == null) {
            emit(
                SatDiagLevel.INFO,
                AppLang.t("قطعه‌های ویدیو آزموده نشد", "Media segments were not tested"),
                AppLang.t("آدرس قطعه از روی MPD ساخته نشد.", "Could not build the segment URL from the MPD.")
            )
            return
        }
        val r = request(segUrl, headers)
        val name = segUrl.substringAfterLast('/').substringBefore('?').take(40)
        when {
            r.code in 200..299 ->
                emit(SatDiagLevel.OK, AppLang.t("قطعهٔ آغازین خوانده شد", "First segment fetched"), "HTTP ${r.code} · $name")
            r.code == -1 ->
                emit(SatDiagLevel.FAIL, AppLang.t("قطعهٔ آغازین دریافت نشد", "First segment could not be fetched"), r.error)
            else ->
                emit(
                    SatDiagLevel.FAIL,
                    AppLang.t("قطعهٔ ویدیو خطا داد (HTTP ${r.code})", "Media segment failed (HTTP ${r.code})"),
                    name + "\n" + explain(r.code)
                )
        }
    }
}
