package com.example.persianfontkeyboard.translate

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.SrtSubtitleParser
import com.example.persianfontkeyboard.SubtitleLine
import com.example.persianfontkeyboard.SubtitleSegmenter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.abs

/**
 * ترجمهٔ یک فایل زیرنویس با «موتور ترجمه» (همان موتورها، ترتیب، حالت آفلاین/آنلاین/هوش مصنوعی،
 * واژه‌نامهٔ اصطلاحات و اصلاح‌های کاربر که در صفحهٔ «موتور ترجمه» تنظیم شده‌اند).
 *
 * ترجمه از جای فعلی فیلم به جلو پیش می‌رود ([setPlayPosition])؛ پس با پرش به جای دیگر، همان‌جا زودتر ترجمه می‌شود
 * و پخش هیچ‌وقت منتظر ترجمهٔ کل فایل نمی‌ماند. خط‌های هنوز ترجمه‌نشده با متن اصلی نشان داده می‌شوند.
 */
class LiveSubtitleTranslator(private val app: Context, private val scope: CoroutineScope) {

    class Progress(val done: Int, val total: Int, val failed: Int, val error: String?)

    @Volatile private var lines: List<SubtitleLine> = emptyList()
    @Volatile private var out: Array<String?> = arrayOfNulls(0)
    private var taken = BooleanArray(0)
    @Volatile private var done = 0
    @Volatile private var failed = 0
    @Volatile private var lastError: String? = null
    @Volatile private var playSec = 0.0
    @Volatile private var cacheFile: File? = null
    @Volatile var targetLang: String = ""
        private set
    @Volatile var sourceLang: String = ""
        private set

    private val lock = Any()
    private val main = Handler(Looper.getMainLooper())
    private var job: Job? = null
    private var lastNotify = 0L

    /** روی نخ اصلی صدا زده می‌شود (حداکثر چند بار در ثانیه). */
    @Volatile var onProgress: ((Progress) -> Unit)? = null

    val active: Boolean get() = job?.isActive == true
    val total: Int get() = lines.size
    val isComplete: Boolean get() = lines.isNotEmpty() && done >= lines.size

    fun progress(): Progress = Progress(done, lines.size, failed, lastError)

    /** ترجمهٔ خط [i] یا null اگر هنوز نشده/ناموفق بود. */
    fun translated(i: Int): String? = out.getOrNull(i)

    fun setPlayPosition(sec: Double) {
        playSec = sec
    }

    /** خط‌ها (اصلی یا دوزبانه یا فقط ترجمه) برای ذخیره به SRT. */
    fun exportLines(bilingual: Boolean): List<SubtitleLine> {
        val ls = lines
        val o = out
        return ls.mapIndexed { i, l -> SubtitleLine(CaptionMix.forExport(l.text, o.getOrNull(i), bilingual), l.startSeconds, l.endSeconds) }
    }

    /** خط‌های فایل با متن اصلی و ترجمه (برای پنجرهٔ مشترک خروجی). */
    fun exportPairs(): List<com.example.persianfontkeyboard.mediatext.TLine> {
        val ls = lines
        val o = out
        return ls.mapIndexed { i, l -> com.example.persianfontkeyboard.mediatext.TLine(l.startSeconds, l.endSeconds, l.text, o.getOrNull(i)) }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    /**
     * ترجمه را شروع می‌کند (کار قبلی لغو می‌شود). [from] می‌تواند [TranslateLangs.AUTO] باشد.
     * اگر [cache] ترجمهٔ کامل و سازگاری داشته باشد، همان خوانده می‌شود و درخواستی به موتورها نمی‌رود.
     */
    fun start(newLines: List<SubtitleLine>, from: String, to: String, cache: File?): Job {
        stop()
        synchronized(lock) {
            lines = newLines
            out = arrayOfNulls(newLines.size)
            taken = BooleanArray(newLines.size)
            done = 0
            failed = 0
            lastError = null
            targetLang = to
            sourceLang = from
            cacheFile = cache
        }
        val j = scope.launch(Dispatchers.IO) { execute(from, to) }
        job = j
        notifyProgress(force = true)
        return j
    }

    private suspend fun execute(from: String, to: String) {
        val ls = lines
        if (ls.isEmpty()) return
        loadCache()?.let { texts ->
            synchronized(lock) {
                for (i in texts.indices) {
                    out[i] = texts[i]
                    taken[i] = true
                }
                done = ls.size
            }
            notifyProgress(force = true)
            return
        }
        val src = if (from == TranslateLangs.AUTO) {
            try {
                TranslateDetect.detect(app, ls.take(60).joinToString(" ") { it.text.replace('\n', ' ') })
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                TranslateLangs.AUTO
            }
        } else {
            from
        }
        sourceLang = src
        if (src == to) {
            // زیرنویس از پیش به زبان مقصد است
            synchronized(lock) {
                for (i in ls.indices) {
                    out[i] = ls[i].text
                    taken[i] = true
                }
                done = ls.size
            }
            notifyProgress(force = true)
            return
        }
        val streak = intArrayOf(0)
        coroutineScope {
            repeat(2) { launch { workerLoop(src, to, streak) } }
        }
        notifyProgress(force = true)
        if (isCompleteWithoutFailures()) saveCache()
    }

    private fun isCompleteWithoutFailures() = isComplete && failed == 0

    private suspend fun CoroutineScope.workerLoop(src: String, to: String, streak: IntArray) {
        while (isActive) {
            val i = claim()
            if (i < 0) break
            if (translateOne(i, src, to)) {
                streak[0] = 0
            } else if (++streak[0] >= 8) {
                // موتورها پشت‌سرهم جواب نمی‌دهند (مثلاً بدون اینترنت)؛ تلاش بی‌فایده نمی‌کنیم
                return
            }
        }
    }

    private fun claim(): Int = synchronized(lock) {
        val from = SubtitleLookup.firstIndexFrom(lines, playSec)
        val i = TranslationOrder.next(taken, from)
        if (i >= 0) taken[i] = true
        i
    }

    private suspend fun translateOne(i: Int, src: String, to: String): Boolean {
        val original = lines[i].text.replace('\n', ' ').trim()
        var text: String? = null
        var attempt = 0
        while (text == null && attempt < 2) {
            try {
                text = TranslateEngine.translate(app, original, src, to, useHistory = true, record = false, live = true).text
            } catch (ce: CancellationException) {
                throw ce
            } catch (f: TranslateEngine.Failure) {
                lastError = f.details.firstOrNull() ?: f.message
                attempt++
                if (attempt < 2) delay(500)
            } catch (t: Throwable) {
                lastError = t.message ?: t.javaClass.simpleName
                attempt++
                if (attempt < 2) delay(500)
            }
        }
        synchronized(lock) {
            if (text != null) out[i] = text else failed++
            done++
        }
        notifyProgress(force = done >= lines.size)
        return text != null
    }

    // ───────────── ذخیره و بازیابی ─────────────

    private fun loadCache(): List<String>? {
        val f = cacheFile ?: return null
        return try {
            if (!f.isFile) return null
            val cached = SrtSubtitleParser.parseBytes(f.readBytes())
            val ls = lines
            if (cached.size != ls.size) return null
            for (i in ls.indices) {
                if (abs(cached[i].startSeconds - ls[i].startSeconds) > 0.05) return null
            }
            cached.map { it.text }
        } catch (_: Exception) {
            null
        }
    }

    private fun saveCache() {
        val f = cacheFile ?: return
        try {
            f.parentFile?.mkdirs()
            val ls = lines
            val o = out
            val texts = ls.mapIndexed { i, l -> SubtitleLine(o.getOrNull(i) ?: l.text, l.startSeconds, l.endSeconds) }
            f.writeText(SubtitleSegmenter.toSrt(texts), Charsets.UTF_8)
        } catch (_: Exception) {
        }
    }

    private fun notifyProgress(force: Boolean) {
        val cb = onProgress ?: return
        val now = System.currentTimeMillis()
        if (!force && now - lastNotify < 400) return
        lastNotify = now
        val p = progress()
        main.post { cb(p) }
    }

    companion object {
        /** پیام کوتاه وضعیت برای نمایش در پنجره. */
        fun describe(p: Progress): String {
            if (p.total == 0) return AppLang.t("زیرنویسی بارگذاری نشده است.", "No subtitle is loaded.")
            val base = AppLang.t(
                "ترجمهٔ زیرنویس: ${p.done} از ${p.total} خط",
                "Subtitle translation: ${p.done} of ${p.total} lines"
            )
            val f = if (p.failed > 0) AppLang.t(" (${p.failed} خط ناموفق)", " (${p.failed} failed)") else ""
            val e = if (p.error != null && p.failed > 0) "\n" + p.error else ""
            return base + f + e
        }
    }
}
