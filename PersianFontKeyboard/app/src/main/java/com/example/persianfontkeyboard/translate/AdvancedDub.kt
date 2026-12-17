package com.example.persianfontkeyboard.translate

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import com.example.persianfontkeyboard.AppLang
import java.io.File
import kotlin.math.max
import kotlin.math.min

/**
 * «دوبلهٔ پیشرفته» در پلیر زنده: مدل جداسازی را روی صدای فیلم جلوتر از پخش اجرا می‌کند و ماسک را به
 * [AmbienceSwapProcessor] می‌دهد تا هنگام پخش، گفتار بازیگر کم شود و صدای محیط بماند.
 *
 * بدون مدل نصب‌شده، بدون موتور sherpa-onnx یا برای منابعی که جلوتر دیکود نمی‌شوند (HLS/DASH)،
 * هیچ کاری نمی‌کند و دوبلهٔ معمولی (کم‌کردن/قطع صدای اصلی) مثل همیشه کار می‌کند.
 * همهٔ توابع از نخ اصلی صدا زده می‌شوند.
 */
class AdvancedDub(private val app: Context, private val swap: AmbienceSwapProcessor) {

    private val main = Handler(Looper.getMainLooper())
    private var store: AmbienceMaskStore? = null
    private var sep: DubSeparator? = null
    private var feeder: LookAheadAudioFeeder? = null
    private var key = ""
    private var loading = false
    private var loadGen = 0
    private var sessionStart = 0.0
    private var lastCheckWall = 0L
    private var tailFlushed = false
    private var problem: String? = null
    private var activeUri: Uri? = null
    private var headers: Map<String, String>? = null
    private var lang: String? = null
    @Volatile private var playhead = 0.0
    @Volatile private var lead = 60.0

    /** آیا کاربر دوبلهٔ پیشرفته با جداسازی را خواسته است؟ */
    fun wanted(): Boolean = LiveTranslateSettings.advDub(app) && LiveTranslateSettings.advSeparation(app)

    /** آیا ماسک همین الان روی صدای پلیر اعمال می‌شود؟ */
    fun active(): Boolean = swap.enabled && swap.appliedRecently()

    /** مدل نصب است و مسیر کار می‌کند (برای آماده‌سازی پیش از پخش)؟ */
    private fun usable(): Boolean = wanted() && feeder != null && sep != null && sep?.failure == null && problem == null

    fun tick(
        uri: Uri?, requestHeaders: Map<String, String>?, pos: Double, preferLang: String?,
        movieKey: String, decodable: Boolean, leadSec: Double
    ) {
        playhead = pos
        lead = leadSec
        if (!wanted()) {
            stop()
            return
        }
        if (uri == null) return
        val model = DubSepModels.selected(app)
        if (model == null) {
            problem = AppLang.t(
                "مدل جداسازی صدا نصب نیست؛ از «موتور گفتار ← جداسازی صدا برای دوبلهٔ پیشرفته» دانلود کنید. فعلاً دوبلهٔ معمولی کار می‌کند.",
                "No separation model is installed; download one in “Speech engine → Voice separation for advanced dubbing”. Regular dubbing works for now."
            )
            stop(keepProblem = true)
            return
        }
        if (!SpeechDenoiserFactory.available()) {
            problem = AppLang.t(
                "جداسازی گفتار در این نسخه کار نمی‌کند: ",
                "Speech separation can't run in this build: "
            ) + (SpeechDenoiserFactory.unavailableReason() ?: "") + AppLang.t(
                " فعلاً دوبلهٔ معمولی کار می‌کند. (جزئیات: موتور گفتار ← عیب‌یابی)",
                " Regular dubbing works for now. (Details: Speech engine → Diagnose)"
            )
            stop(keepProblem = true)
            return
        }
        if (!decodable) {
            problem = AppLang.t(
                "جداسازی فقط برای فایل محلی/دانلودشده و لینک مستقیم ممکن است؛ این منبع جلوتر دیکود نمی‌شود. دوبلهٔ معمولی کار می‌کند.",
                "Separation works for local/downloaded files and direct links only; this source can't be decoded ahead. Regular dubbing works."
            )
            stop(keepProblem = true)
            return
        }
        val k = movieKey + "." + model.id
        if (k != key) {
            begin(k, model, uri, requestHeaders, preferLang)
            return
        }
        activeUri = uri
        val s = store ?: return
        val sp = sep
        if (sp?.failure != null) {
            problem = AppLang.t("جداسازی با خطا متوقف شد: ", "Separation stopped with an error: ") + sp.failure
            swap.enabled = false
            return
        }
        swap.source = s
        swap.enabled = s.validFrames > 0
        val f = feeder ?: return
        val now = System.currentTimeMillis()
        if (now - lastCheckWall < 2000L) return
        lastCheckWall = now

        if (f.finished && !tailFlushed) {
            tailFlushed = true
            sp?.let { d -> Thread { d.flushTail() }.also { it.isDaemon = true }.start() }
        }
        val horizon = leadSec + 20.0
        val cov = s.coveredSeconds(pos, horizon)
        if (cov >= leadSec + 10.0) return
        val edge = pos + cov
        val running = f.active && !f.finished
        if (f.finished && edge >= f.decodedUntilSec - 2.0) return
        val inWindow = running && edge >= sessionStart - 1.0 && edge <= f.decodedUntilSec + 8.0
        if (!inWindow) restartAt(max(0.0, edge - 1.0), uri)
    }

    private fun restartAt(from: Double, uri: Uri) {
        val f = feeder ?: return
        sessionStart = from
        tailFlushed = false
        f.start(uri, headers, from, lang)
    }

    private fun begin(k: String, model: DubSepModels.Installed, uri: Uri, requestHeaders: Map<String, String>?, preferLang: String?) {
        stop()
        key = k
        headers = requestHeaders
        lang = preferLang
        activeUri = uri
        problem = null
        if (loading) return
        loading = true
        val gen = ++loadGen
        val dir = File(app.filesDir, "dub_sep").apply { mkdirs() }
        val st = AmbienceMaskStore(File(dir, safeName(k) + ".dsm"))
        val threads = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 3)
        Thread({
            var den: SpeechDenoiser? = null
            var err: String? = null
            try {
                st.load()
                den = SpeechDenoiserFactory.create(model.file, model.kind, threads)
            } catch (t: Throwable) {
                err = t.message ?: t.javaClass.simpleName
            }
            main.post {
                loading = false
                if (gen != loadGen || key != k) {
                    den?.release()
                    st.close()
                    return@post
                }
                if (den == null) {
                    problem = AppLang.t("مدل جداسازی باز نشد: ", "The separation model couldn't be opened: ") + err
                    st.close()
                    return@post
                }
                store = st
                val d = DubSeparator(st, den)
                sep = d
                val f = LookAheadAudioFeeder(app, d, { playhead }, { lead })
                feeder = f
                swap.source = st
                swap.enabled = st.validFrames > 0
                val pos = playhead
                val cov = st.coveredSeconds(pos, lead + 20.0)
                val u = activeUri
                if (u != null && cov < lead + 10.0) restartAt(max(0.0, pos + cov - 1.0), u)
            }
        }, "dub-sep-load").also { it.isDaemon = true }.start()
    }

    /** چند درصد از [target] ثانیهٔ پس از [startPos] ماسک آماده است (۰ تا ۱)؛ اگر این قابلیت کار نمی‌کند ۱. */
    fun readiness(startPos: Double, target: Double): Double {
        if (!usable() || target <= 0.0) return 1.0
        val f = feeder ?: return 1.0
        if (f.error != null && !f.active) return 1.0
        val s = store ?: return 1.0
        return (s.coveredSeconds(startPos, target) / target).coerceIn(0.0, 1.0)
    }

    /** متن وضعیت برای پنجرهٔ ترجمهٔ زنده؛ خالی اگر چیزی برای گفتن نیست. */
    fun status(): String {
        if (!LiveTranslateSettings.advDub(app)) return ""
        if (!LiveTranslateSettings.advSeparation(app)) {
            return AppLang.t("دوبلهٔ پیشرفته: بافر بلند (بدون جداسازی صدا).", "Advanced dubbing: long buffer (no voice separation).")
        }
        problem?.let { return AppLang.t("دوبلهٔ پیشرفته: ", "Advanced dubbing: ") + it }
        val s = store
        if (s == null) return AppLang.t("دوبلهٔ پیشرفته: در حال آماده‌سازی مدل جداسازی…", "Advanced dubbing: preparing the separation model…")
        val sec = (s.validFrames / AmbienceMaskStore.FRAMES_PER_SEC).toInt()
        val on = if (active()) AppLang.t("روی صدا اعمال می‌شود", "applied to the sound") else AppLang.t("آمادهٔ اعمال", "ready to apply")
        return AppLang.t(
            "دوبلهٔ پیشرفته: ${sec / 60}:${String.format("%02d", sec % 60)} از صدا جدا شده؛ $on.",
            "Advanced dubbing: ${sec / 60}:${String.format("%02d", sec % 60)} of audio separated; $on."
        )
    }

    /** منبع عوض شد یا تنظیمات تغییر کرد: همه‌چیز از نو. */
    fun stop(keepProblem: Boolean = false) {
        loadGen++
        loading = false
        swap.enabled = false
        swap.source = null
        try {
            feeder?.stop()
        } catch (_: Throwable) {
        }
        feeder = null
        val d = sep
        sep = null
        if (d != null) Thread { try { d.release() } catch (_: Throwable) {} }.also { it.isDaemon = true }.start()
        store?.close()
        store = null
        key = ""
        tailFlushed = false
        if (!keepProblem) problem = null
    }

    /** پاک کردن ماسک ذخیره‌شدهٔ همین فیلم. */
    fun clearCurrent() {
        val k = key
        val dirFile = if (k.isNotEmpty()) File(File(app.filesDir, "dub_sep"), safeName(k) + ".dsm") else null
        stop()
        try {
            dirFile?.delete()
        } catch (_: Throwable) {
        }
    }

    fun release() = stop()

    private fun safeName(s: String) = s.replace(Regex("[^A-Za-z0-9._-]"), "_").take(120)

    companion object {
        /** سقف حجم ماسک‌های ذخیره‌شده: قدیمی‌ترین‌ها پاک می‌شوند. */
        fun trimCache(ctx: Context, maxMb: Int) {
            try {
                val dir = File(ctx.filesDir, "dub_sep")
                val files = (dir.listFiles() ?: return).filter { it.isFile }.sortedByDescending { it.lastModified() }
                var sum = 0L
                val cap = max(20, min(maxMb, 2000)) * 1_048_576L / 4
                for (f in files) {
                    sum += f.length()
                    if (sum > cap) f.delete()
                }
            } catch (_: Throwable) {
            }
        }
    }
}
