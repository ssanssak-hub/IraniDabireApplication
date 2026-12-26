package com.example.persianfontkeyboard

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.DialogInterface
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import com.example.persianfontkeyboard.translate.HlsDoc
import com.example.persianfontkeyboard.translate.HlsParse
import com.example.persianfontkeyboard.translate.LiveEdgeQuality
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

enum class StreamDiagLevel { OK, WARN, FAIL, INFO }

/** [fix]: اگر این مرحله دکمهٔ رفع مشکل دارد (مثلاً باز کردن تنظیمات تاریخ و ساعت). */
class StreamDiagStep(val level: StreamDiagLevel, val title: String, val detail: String = "", val fix: StreamFixAction? = null)

/** منطق خالص گزارش (با TvrDiagnoseTest آزموده می‌شود). */
object StreamDiagnoseLogic {
    /** ۰ = سالم، ۱ = هشدار، ۲ = شکست. */
    fun severity(levels: List<StreamDiagLevel>): Int = when {
        StreamDiagLevel.FAIL in levels -> 2
        StreamDiagLevel.WARN in levels -> 1
        else -> 0
    }

    fun icon(l: StreamDiagLevel): String = when (l) {
        StreamDiagLevel.OK -> "✅"
        StreamDiagLevel.WARN -> "⚠️"
        StreamDiagLevel.FAIL -> "❌"
        StreamDiagLevel.INFO -> "ℹ️"
    }

    fun format(steps: List<StreamDiagStep>): String {
        val sb = StringBuilder()
        for (s in steps) {
            if (sb.isNotEmpty()) sb.append('\n')
            sb.append(icon(s.level)).append(' ').append(s.title)
            if (s.detail.isNotBlank()) sb.append('\n').append("    ").append(s.detail.trim().replace("\n", "\n    "))
        }
        return sb.toString()
    }
}

/**
 * «🩺 بررسی این کانال»: به‌جای حدس زدن، مرحله‌به‌مرحله نشان می‌دهد کجا مشکل است:
 *  ۱) فهرست HLS خوانده می‌شود؟  ۲) ساعت گوشی با سرور هم‌خوان است؟  ۳) زنده است؟  ۴) FFmpeg https دارد؟
 *  ۵) FFmpeg می‌تواند صدا بخواند؟  ۶) مدل تشخیص گفتار با زبان گفتار می‌خواند؟
 * نتیجه در [StreamFailLog] هم ثبت می‌شود (نشان ⚠ در فهرست کانال‌ها).
 * با اختلاف ساعت بیش از ۲۰ ثانیه، دکمهٔ «تاریخ و ساعت» هم نشان داده می‌شود و گزارش کپی‌شده بی‌رمز است ([StreamRedact]).
 */
object StreamDiagnose {
    private const val TIMEOUT_MS = 10_000
    private const val MAX_BYTES = 2 * 1024 * 1024

    private class Fetched(val code: Int, val text: String, val finalUrl: String, val ms: Long, val dateMs: Long)

    private fun fetch(url: String, headers: Map<String, String>): Fetched {
        var conn: HttpURLConnection? = null
        val t0 = System.nanoTime()
        fun ms() = (System.nanoTime() - t0) / 1_000_000L
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", headers.entries.firstOrNull { it.key.equals("User-Agent", true) }?.value ?: StreamNet.DEFAULT_UA)
                for ((k, v) in headers) {
                    if (k.equals("User-Agent", true)) continue
                    val value = v.replace("\r", "").replace("\n", "")
                    if (k.isNotBlank() && value.isNotBlank()) setRequestProperty(k, value)
                }
            }
            val code = conn.responseCode
            // ساعت سرور از سرآیند Date (حتی در پاسخ‌های خطا مثل 403 موجود است)
            val date = conn.getHeaderFieldDate("Date", 0L)
            if (code !in 200..299) return Fetched(code, "", url, ms(), date)
            val out = java.io.ByteArrayOutputStream()
            conn.inputStream.use { ins ->
                val b = ByteArray(8192)
                while (true) {
                    val n = ins.read(b)
                    if (n < 0) break
                    out.write(b, 0, n)
                    if (out.size() > MAX_BYTES) break
                }
            }
            Fetched(code, out.toString("UTF-8"), conn.url.toString(), ms(), date)
        } catch (t: Throwable) {
            Fetched(-1, "", url, ms(), 0L).also { lastError.set(t.javaClass.simpleName + (t.message?.let { ": $it" } ?: "")) }
        } finally {
            try { conn?.disconnect() } catch (_: Throwable) { }
        }
    }

    private val lastError = AtomicReference("")

    private fun explainHttp(code: Int): String = when (code) {
        -1 -> AppLang.t("اتصال برقرار نشد (${lastError.get()}). اینترنت، فیلترشکن یا آدرس را بررسی کنید.", "Couldn't connect (${lastError.get()}). Check your internet, VPN or the address.")
        401, 403 -> AppLang.t("سرور دسترسی نداد ($code): لینک نیاز به ورود/توکن دارد یا از کشور شما قابل دسترسی نیست.", "The server refused access ($code): the link needs a login/token or is geo-restricted.")
        404, 410 -> AppLang.t("لینک دیگر وجود ندارد ($code).", "The link no longer exists ($code).")
        429 -> AppLang.t("سرور درخواست‌ها را محدود کرد (429)؛ کمی بعد دوباره امتحان کنید.", "The server is rate-limiting you (429); try again shortly.")
        in 500..599 -> AppLang.t("خطای سرور ($code)؛ موقتی است.", "Server error ($code); probably temporary.")
        else -> AppLang.t("پاسخ غیرعادی ($code).", "Unexpected response ($code).")
    }

    /**
     * بررسی را اجرا می‌کند و بعد از هر مرحله [onStep] را صدا می‌زند. **روی نخ پس‌زمینه صدا بزنید.**
     * خروجی: [StreamDiagnoseLogic.severity].
     */
    fun run(ctx: Context, url: String, headers: Map<String, String>, onStep: (StreamDiagStep) -> Unit): Int {
        val app = ctx.applicationContext
        val levels = ArrayList<StreamDiagLevel>()
        var failTitle: String? = null
        fun emit(level: StreamDiagLevel, title: String, detail: String = "", fix: StreamFixAction? = null) {
            levels.add(level)
            if (level == StreamDiagLevel.FAIL && failTitle == null) failTitle = title
            onStep(StreamDiagStep(level, title, detail, fix))
        }

        // ۱) آدرس
        if (!url.startsWith("http", true)) {
            emit(StreamDiagLevel.FAIL, AppLang.t("آدرس پخش http/https نیست", "The address isn't http/https"), StreamRedact.redact(url).take(120))
            return finish(app, url, levels, failTitle)
        }

        // ۲) فهرست
        val first = fetch(url, headers)
        // اختلاف ساعت گوشی با سرور: لینک‌های توکن‌دار و DASH زنده به ساعت درست وابسته‌اند
        val skew = StreamErrorExplain.skewSec(first.dateMs, System.currentTimeMillis())
        val skewed = StreamErrorExplain.isClockSkewed(skew)
        fun clockStep() = emit(
            StreamDiagLevel.WARN,
            AppLang.t("ساعت گوشی ${StreamErrorExplain.skewText(skew, false)} با سرور اختلاف دارد", "Phone clock is ${StreamErrorExplain.skewText(skew, true)} off from the server"),
            AppLang.t(
                "لینک‌های توکن‌دار و پخش زندهٔ DASH به ساعت درست وابسته‌اند؛ تاریخ و ساعت را روی «خودکار» بگذارید.",
                "Token links and live DASH depend on a correct clock; set date & time to automatic."
            ),
            StreamFixAction.DATE_SETTINGS
        )
        if (first.code !in 200..299) {
            if (skewed) clockStep()
            if ((first.code == 401 || first.code == 403 || first.code == 429) && StreamPlayerAssist.isVpnActive(app)) {
                emit(StreamDiagLevel.INFO, AppLang.t("VPN روشن است", "A VPN is on"),
                    AppLang.t("بعضی سرورها آی‌پی VPN را رد می‌کنند؛ کشور یا سرور VPN را عوض کنید یا خاموشش کنید.", "Some servers reject VPN IPs; switch the VPN country/server or turn it off."))
            }
            emit(StreamDiagLevel.FAIL, AppLang.t("فهرست/لینک کانال خوانده نشد", "Couldn't read the channel link"), explainHttp(first.code))
            return finish(app, url, levels, failTitle)
        }
        emit(StreamDiagLevel.OK, AppLang.t("لینک کانال در ${first.ms} میلی‌ثانیه پاسخ داد", "The channel link answered in ${first.ms} ms"))

        val isHls = MovieFormat.isHls(url) || first.text.trimStart('\uFEFF', ' ', '\n', '\r').startsWith("#EXTM3U")
        val dashDoc = !isHls && first.text.contains("<MPD")
        var mediaUrl: String? = null
        if (skewed && !dashDoc) clockStep()
        // DASH (.mpd): علاوه بر خود مانیفست، ساعت گوشی، UTCTiming و اولین قطعه هم آزموده می‌شود
        if (dashDoc) {
            var dashFixUsed = false
            StreamDashProbe.run(first.text, first.finalUrl, headers) { lvl, title, detail ->
                // هشدارِ ساعتِ خود مانیفست‌پروب هم دکمهٔ «تاریخ و ساعت» می‌گیرد
                val fx = if (skewed && lvl == StreamDiagLevel.WARN && !dashFixUsed) {
                    dashFixUsed = true
                    StreamFixAction.DATE_SETTINGS
                } else null
                emit(lvl, title, detail, fx)
            }
        }
        if (!isHls) {
            emit(StreamDiagLevel.INFO, AppLang.t("این لینک HLS نیست", "This link isn't HLS"),
                AppLang.t("پخش عادی ممکن است کار کند، ولی ترجمه/دوبلهٔ لبهٔ زنده فقط روی کانال‌های HLS کار می‌کند.", "Normal playback may work, but live-edge translation/dubbing only works on HLS channels."))
        } else {
            // ۳) زنده بودن
            var doc = HlsParse.parse(first.text, first.finalUrl)
            var mediaFinal = first.finalUrl
            val d0 = doc
            if (d0 is HlsDoc.Master) {
                val chosen = HlsParse.pick(d0, LiveEdgeQuality.AUTO, 0L, false, null)
                if (chosen == null) {
                    emit(StreamDiagLevel.FAIL, AppLang.t("در فهرست اصلی هیچ مسیری پیدا نشد", "No stream found in the master playlist"))
                    return finish(app, url, levels, failTitle)
                }
                val second = fetch(chosen, headers)
                if (second.code !in 200..299) {
                    emit(StreamDiagLevel.FAIL, AppLang.t("فهرست مسیر انتخاب‌شده خوانده نشد", "Couldn't read the chosen stream's playlist"), explainHttp(second.code))
                    return finish(app, url, levels, failTitle)
                }
                doc = HlsParse.parse(second.text, second.finalUrl)
                mediaFinal = second.finalUrl
            }
            val media = doc as? HlsDoc.Media
            if (media == null) {
                emit(StreamDiagLevel.FAIL, AppLang.t("فهرست HLS معتبر نیست", "The HLS playlist isn't valid"))
                return finish(app, url, levels, failTitle)
            }
            val window = media.durations.sumOf { it.toDouble() }
            if (media.ended || media.durations.isEmpty()) {
                emit(StreamDiagLevel.WARN, AppLang.t("این پخش «زنده» نیست", "This stream isn't live"),
                    AppLang.t("فهرست پایان‌یافته است؛ ترجمهٔ لبهٔ زنده کار نمی‌کند (پخش عادی و ضبط مشکلی ندارد).", "The playlist has ended; live-edge translation won't work (normal playback and recording are fine)."))
            } else {
                emit(StreamDiagLevel.OK, AppLang.t("پخش زنده است", "The stream is live"),
                    AppLang.t("پنجرهٔ کانال حدود ${window.toInt()} ثانیه، هر قطعه حدود ${media.targetDuration.toInt()} ثانیه", "Channel window ≈ ${window.toInt()} s, segments ≈ ${media.targetDuration.toInt()} s"))
                mediaUrl = mediaFinal
            }
        }

        // ۴) FFmpeg و TLS
        val caps = try { FfmpegSupport.caps() } catch (_: Throwable) { null }
        if (caps == null || !caps.ok) {
            emit(StreamDiagLevel.FAIL, AppLang.t("FFmpeg روی این گوشی کار نمی‌کند", "FFmpeg doesn't work on this phone"), caps?.problem ?: "")
            return finish(app, url, levels, failTitle)
        }
        val https = try { FfmpegSupport.supportsHttps() } catch (_: Throwable) { false }
        if (https) {
            emit(StreamDiagLevel.OK, AppLang.t("FFmpeg از https پشتیبانی می‌کند", "FFmpeg supports https"))
        } else {
            emit(StreamDiagLevel.INFO, AppLang.t("FFmpeg https ندارد؛ از پراکسی محلی استفاده می‌شود", "FFmpeg has no https; the local proxy is used"),
                AppLang.t("خطای «https protocol not found» دیگر مانع نیست.", "The “https protocol not found” error no longer blocks you."))
        }

        // ۵) خواندن صدا با FFmpeg
        val target = mediaUrl
        if (target != null) {
            val h = FfmpegHttpsBridge.open(target, headers)
            val tmp = File(app.cacheDir, "diag_${System.currentTimeMillis()}.wav")
            try {
                val ua = (headers.entries.firstOrNull { it.key.equals("User-Agent", true) }?.value ?: StreamNet.DEFAULT_UA).replace("\"", "")
                val args = ArrayList<String>()
                args += listOf("-hide_banner", "-nostdin", "-y", "-loglevel", "warning", "-user_agent", ua)
                if (!h.proxied) {
                    val extra = StringBuilder()
                    for ((k, v) in headers) {
                        if (k.equals("User-Agent", true)) continue
                        val value = v.replace("\r", "").replace("\n", "").trim()
                        if (k.isBlank() || value.isEmpty() || k.any { it.isWhitespace() || it == ':' }) continue
                        extra.append(k.trim()).append(": ").append(value).append("\r\n")
                    }
                    if (extra.isNotEmpty()) args += listOf("-headers", extra.toString())
                }
                args += listOf("-allowed_extensions", "ALL", "-rw_timeout", "15000000", "-i", h.url,
                    "-t", "6", "-vn", "-map", "0:a:0?", "-ac", "1", "-ar", "16000", "-f", "wav", tmp.absolutePath)
                val latch = CountDownLatch(1)
                val success = AtomicBoolean(false)
                val tail = AtomicReference("")
                val session = FFmpegKit.executeWithArgumentsAsync(args.toTypedArray(), { s ->
                    success.set(ReturnCode.isSuccess(s.returnCode))
                    tail.set(FfmpegSupport.logTail(s))
                    latch.countDown()
                }, { }, { })
                val finished = latch.await(30, TimeUnit.SECONDS)
                if (!finished) try { FFmpegKit.cancel(session.sessionId) } catch (_: Throwable) { }
                // ۱٫۵ ثانیه صدای ۱۶ کیلوهرتزِ ۱۶ بیتی ≈ ۴۸ هزار بایت
                val bytes = if (tmp.isFile) tmp.length() else 0L
                when {
                    bytes > 48_000L -> emit(StreamDiagLevel.OK, AppLang.t("FFmpeg توانست صدای کانال را بخواند", "FFmpeg could read the channel's audio"),
                        AppLang.t("حدود ${bytes / 32_000L} ثانیه صدا دریافت شد.", "About ${bytes / 32_000L} s of audio was received."))
                    !finished -> emit(StreamDiagLevel.FAIL, AppLang.t("خواندن صدا زمان‌بر شد (۳۰ ثانیه)", "Reading the audio timed out (30 s)"),
                        AppLang.t("اینترنت کند یا لینک محدود/فیلتر است.", "Slow connection, or the link is restricted/filtered."))
                    else -> emit(StreamDiagLevel.FAIL, AppLang.t("از این کانال صدایی نرسید", "No audio arrived from this channel"), tail.get())
                }
            } catch (t: Throwable) {
                emit(StreamDiagLevel.FAIL, AppLang.t("اجرای FFmpeg شکست خورد", "Running FFmpeg failed"), t.message ?: t.javaClass.simpleName)
            } finally {
                h.close()
                try { tmp.delete() } catch (_: Throwable) { }
            }
        }

        // ۶) مدل تشخیص گفتار و زبان
        val lc = StreamLangCheck.checkSettings(app)
        when (lc.verdict) {
            StreamLangCheck.Verdict.MISMATCH -> emit(StreamDiagLevel.WARN, AppLang.t("مدل گفتار با زبان کانال نمی‌خواند", "The speech model doesn't match the channel language"), StreamLangCheck.describe(lc))
            StreamLangCheck.Verdict.OK -> emit(StreamDiagLevel.OK, AppLang.t("مدل گفتار با زبان تنظیم‌شده می‌خواند", "The speech model matches the configured language"))
            StreamLangCheck.Verdict.UNKNOWN -> emit(StreamDiagLevel.INFO, AppLang.t("سازگاری مدل گفتار با زبان قابل تشخیص نبود", "Couldn't tell whether the speech model matches the language"))
        }

        emit(StreamDiagLevel.INFO, AppLang.t("پلیر زنده این‌جا آزموده نمی‌شود", "The live player isn't tested here"),
            AppLang.t("اگر همهٔ مرحله‌ها سالم بود ولی «پلیر کانال زنده آماده نشد» دیدید، کانال را چند ثانیه صبر دهید یا لینک دیگری از همان کانال را امتحان کنید.", "If every step passes but you still see “live channel player wasn't ready”, give the channel a few more seconds or try another link of the same channel."))
        return finish(app, url, levels, failTitle)
    }

    private fun finish(app: Context, url: String, levels: List<StreamDiagLevel>, failTitle: String?): Int {
        val sev = StreamDiagnoseLogic.severity(levels)
        try {
            if (failTitle != null) StreamFailLog.record(app, url, failTitle) else if (sev == 0) StreamFailLog.clear(app, url)
        } catch (_: Throwable) {
        }
        return sev
    }

    /** پنجرهٔ «بررسی این کانال»؛ از هر نخی (معمولاً نخ اصلی) صدا بزنید. */
    fun show(act: Activity, name: String, url: String, headers: Map<String, String>) {
        val dp = act.resources.displayMetrics.density
        val tv = TextView(act).apply {
            textSize = 13f
            setTextIsSelectable(true)
            setPadding((20 * dp).toInt(), (12 * dp).toInt(), (20 * dp).toInt(), (12 * dp).toInt())
            text = AppLang.t("در حال بررسی…", "Checking…")
        }
        val sv = ScrollView(act).apply { addView(tv) }
        val report = AtomicReference("")
        val dlg = AlertDialog.Builder(act)
            .setTitle(AppLang.t("🩺 بررسی «$name»", "🩺 Checking “$name”"))
            .setView(sv)
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .setNeutralButton(AppLang.t("کپی گزارش", "Copy report")) { _, _ ->
                try {
                    val cm = act.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    // توکن‌ها، کلیدها، رمزها و user:pass@ پیش از کپی پنهان می‌شوند
                    cm.setPrimaryClip(ClipData.newPlainText("channel-check", StreamRedact.redact(report.get())))
                    Toast.makeText(act, AppLang.t("کپی شد؛ توکن‌ها و رمزها پنهان شدند", "Copied; tokens and passwords are hidden"), Toast.LENGTH_SHORT).show()
                } catch (_: Throwable) {
                }
            }
            .setNegativeButton(AppLang.t("🕒 تاریخ و ساعت", "🕒 Date & time")) { _, _ ->
                if (!StreamPlayerAssist.openDateSettings(act)) {
                    Toast.makeText(act, AppLang.t("تنظیمات تاریخ و ساعت باز نشد", "Couldn't open date & time settings"), Toast.LENGTH_SHORT).show()
                }
            }
            .create()
        dlg.show()
        // دکمهٔ «تاریخ و ساعت» فقط وقتی اختلاف ساعت پیدا شد نشان داده می‌شود
        dlg.getButton(DialogInterface.BUTTON_NEGATIVE)?.visibility = View.GONE
        val main = Handler(Looper.getMainLooper())
        val steps = ArrayList<StreamDiagStep>()
        Thread({
            val sev = try {
                run(act, url, headers) { s ->
                    steps.add(s)
                    val snap = StreamDiagnoseLogic.format(ArrayList(steps))
                    report.set(snap)
                    main.post {
                        tv.text = snap + "\n\n…"
                        if (s.fix == StreamFixAction.DATE_SETTINGS) dlg.getButton(DialogInterface.BUTTON_NEGATIVE)?.visibility = View.VISIBLE
                    }
                }
            } catch (t: Throwable) {
                steps.add(StreamDiagStep(StreamDiagLevel.FAIL, AppLang.t("بررسی با خطا متوقف شد", "The check stopped with an error"), t.message ?: t.javaClass.simpleName))
                2
            }
            val verdict = when (sev) {
                0 -> AppLang.t("نتیجه: همه‌چیز سالم است.", "Result: everything looks fine.")
                1 -> AppLang.t("نتیجه: کانال کار می‌کند ولی هشدار دارد.", "Result: the channel works but has warnings.")
                else -> AppLang.t("نتیجه: مشکل پیدا شد (مرحلهٔ ❌ را ببینید).", "Result: a problem was found (see the ❌ step).")
            }
            val full = StreamDiagnoseLogic.format(ArrayList(steps)) + "\n\n" + verdict
            report.set(full)
            main.post { tv.text = full }
        }, "sat-diagnose").also { it.isDaemon = true }.start()
    }
}
