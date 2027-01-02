package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.SpeechModels
import com.example.persianfontkeyboard.SpeechPacks
import com.example.persianfontkeyboard.SubtitleLine
import com.example.persianfontkeyboard.TinyAsrNative
import com.example.persianfontkeyboard.VoskEngine
import com.example.persianfontkeyboard.WhisperNative
import com.example.persianfontkeyboard.translate.LiveRecognizer
import com.example.persianfontkeyboard.translate.SherpaCrashGuard
import com.example.persianfontkeyboard.translate.SherpaModels
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.coroutines.resume

/** یک پیشنهاد برای «متنِ آنچه گفته شد». score بین ۰ و ۱ است. */
class SttCandidate(
    val text: String,
    val word: WordEntity?,
    val source: Int,
    val score: Float
)

class SttOutcome(
    val candidates: List<SttCandidate>,
    /** متن خامی که مدل/هوش مصنوعی شنید (اگر بود). */
    val heard: String,
    val steps: List<String>,
    val error: String? = null,
    /** آیا نتیجهٔ بالا مطمئن است؟ */
    val confident: Boolean = false
)

class SttParams(
    val langId: String,
    val scriptKey: String,
    val dictId: String,
    val strictness: Int,
    val useVoices: Boolean,
    val useTts: Boolean,
    val useModel: Boolean,
    val useAi: Boolean,
    val maxTts: Int,
    /** نوشتن واژهٔ پیداشده با خط و زبان خودش (تنظیم «نوشتن واژه با خط خودش»). */
    val ownScript: Boolean = false
) {
    companion object {
        fun fromSettings(c: Context, langId: String? = null, scriptKey: String? = null, dictId: String? = null, ownScript: Boolean? = null) = SttParams(
            langId ?: SttSettings.language(c),
            scriptKey ?: SttSettings.script(c),
            dictId ?: SttSettings.dictionary(c),
            SttSettings.strictness(c),
            SttSettings.useVoices(c),
            SttSettings.useTts(c),
            SttSettings.useModel(c),
            SttSettings.useAi(c),
            SttSettings.maxTtsWords(c),
            ownScript ?: SttSettings.writeOwnScript(c)
        )
    }
}

/** نسخهٔ همین پارامترها با زبانی دیگر (برای حالت «تشخیص خودکار زبان»). */
fun SttParams.withLang(id: String) = SttParams(id, scriptKey, dictId, strictness, useVoices, useTts, useModel, useAi, maxTts, ownScript)

class PracticeResult(val similarity: Float?, val reference: Int, val heard: String)

/** صدای مرجع واژه‌ها (ویژگی‌ها) از سه منبع: فایل صوتی دیکشنری، نشانی https صوتی، و تلفظ ماشینی. */
object SttRefs {

    private fun sha(s: String): String =
        MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }.take(24)

    fun hasVoice(c: Context, w: WordEntity): Boolean =
        (w.audioPath.isNotBlank() && AudioStore.exists(c, w.audioPath)) || w.audioUrl.startsWith("https://")

    /** ویژگی‌های صدای واقعی واژه؛ mayDownload برای محدود کردن دانلود نشانی‌های صوتی. */
    fun voiceFeatures(c: Context, w: WordEntity, mayDownload: () -> Boolean): VoiceFeatures? {
        val f = AudioStore.file(c, w.audioPath)
        if (f != null) {
            val key = "v_${f.name}_${f.length()}"
            FeatureCache.load(c, key)?.let { return it }
            val ft = PcmDecoder.decode(c, f, 8)?.let { VoiceMatcher.features(it) } ?: return null
            FeatureCache.save(c, key, ft)
            return ft
        }
        if (!w.audioUrl.startsWith("https://")) return null
        val key = "u_" + sha(w.audioUrl)
        FeatureCache.load(c, key)?.let { return it }
        if (!mayDownload()) return null
        val tmp = AudioStore.tempFile(c, "bin")
        return try {
            if (!download(w.audioUrl, tmp)) return null
            val ft = PcmDecoder.decode(c, tmp, 8)?.let { VoiceMatcher.features(it) } ?: return null
            FeatureCache.save(c, key, ft)
            ft
        } finally {
            tmp.delete()
        }
    }

    private fun download(url: String, out: File): Boolean {
        return try {
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 6000
            conn.readTimeout = 8000
            try {
                if (conn.responseCode != 200) return false
                var total = 0L
                conn.inputStream.use { ins ->
                    out.outputStream().use { o ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val n = ins.read(buf)
                            if (n < 0) break
                            total += n
                            if (total > AudioStore.MAX_LOCAL_BYTES) return false
                            o.write(buf, 0, n)
                        }
                    }
                }
                total > 0
            } finally {
                conn.disconnect()
            }
        } catch (_: Throwable) {
            false
        }
    }

    private suspend fun synth(helper: AudioHelper, plan: SpeechSettings.Plan, out: File): Boolean =
        withTimeoutOrNull(8000) {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine<Boolean> { cont ->
                    helper.synthesizeToFile(plan, out, applyEffect = helper.fxOnStt()) { ok, _ -> if (cont.isActive) cont.resume(ok) }
                }
            }
        } ?: false

    /** ویژگی‌های تلفظ ماشینی واژه (با تنظیمات «موتور گفتار»)؛ نتیجه کش می‌شود. */
    suspend fun ttsFeatures(c: Context, helper: AudioHelper, w: WordEntity): VoiceFeatures? {
        val plan = SpeechSettings.plan(c, w.phonetic, w.farsi) ?: return null
        val sig = "${plan.text}|${plan.langTag}|${SpeechSettings.engine(c)}|${SpeechSettings.voiceLatin(c)}|${SpeechSettings.voiceFarsi(c)}|${SpeechSettings.rate(c)}" +
            (if (helper.fxOnStt()) "|fx:" + SpeechSettings.fx(c).let { it.id + it.ff } else "")
        val key = "t_" + sha(sig)
        FeatureCache.load(c, key)?.let { return it }
        val tmp = AudioStore.tempFile(c, "wav")
        try {
            if (!synth(helper, plan, tmp)) return null
            val ft = withContext(Dispatchers.Default) {
                PcmDecoder.decode(c, tmp, 8)?.let { VoiceMatcher.features(it) }
            } ?: return null
            FeatureCache.save(c, key, ft)
            return ft
        } finally {
            tmp.delete()
        }
    }
}

/** تبدیل گفتار به متن با مدل‌های روی گوشی (Whisper / Vosk) و هوش مصنوعی سرور. */
object SttRecognizers {
    private val main = Handler(Looper.getMainLooper())
    private var native: WhisperNative? = null
    private var handle = 0L
    private var loadedPath = ""
    private var tinyNative: TinyAsrNative? = null
    private var tinyHandle = 0L
    private var tinyKey = ""
    private var tinyLangs: List<String> = emptyList()
    private var sherpaRec: LiveRecognizer? = null
    private var sherpaKey = ""
    // آزادسازی روی نخ جدا: release منتظر قفل transcribe می‌ماند و نباید رابط کاربری را قفل کند
    private val idle = Runnable { Thread { release() }.start() }

    /**
     * دلیل‌های ناموفق‌بودن موتورها در آخرین [transcribe]. پیش‌تر هر خطای موتور (مثلاً «بارگذاری مدل tinyasr ناموفق بود»)
     * بی‌صدا بلعیده می‌شد و کاربر فقط «نتیجه‌ای پیدا نشد» می‌دید؛ حالا دلیل واقعی نشان داده می‌شود.
     */
    private val issues = ArrayList<String>()

    @Synchronized
    fun lastIssues(): List<String> = ArrayList(issues)

    private fun issue(e: SpeechPacks.Engine, why: String) {
        val line = "• ${e.title}: $why"
        if (line !in issues) issues.add(line)
        android.util.Log.w("SttRecognizers", line)
    }

    @Synchronized
    fun release() {
        main.removeCallbacks(idle)
        if (handle != 0L) {
            try { native?.nFree(handle) } catch (_: Throwable) { }
        }
        handle = 0L
        native = null
        loadedPath = ""
        if (tinyHandle != 0L) {
            try { tinyNative?.nFree(tinyHandle) } catch (_: Throwable) { }
        }
        tinyHandle = 0L
        tinyNative = null
        tinyKey = ""
        try { sherpaRec?.close() } catch (_: Throwable) { }
        sherpaRec = null
        sherpaKey = ""
    }

    fun installed(c: Context): List<SpeechModels.Model> = SpeechModels.all.filter { SpeechModels.isInstalled(c, it) }

    /** نام آخرین موتوری که واقعاً متن داد (برای نمایش در مراحل). */
    @Volatile var lastUsedTitle: String = ""

    /**
     * موتورهای انتخاب‌شدهٔ کاربر (مدل‌ها، فایل‌های دستی، دانلودشده و پوشهٔ برنامه) به ترتیب اولویت.
     * اگر کاربر چیزی انتخاب نکرده باشد همهٔ موتورهای نصب‌شده بررسی می‌شوند. روی نخ پس‌زمینه صدا بزنید.
     */
    fun ranked(c: Context, code: String): List<SpeechPacks.Engine> =
        SpeechPacks.ranked(c, code, SttSettings.packSelection(c), WhisperNative.available)

    fun pickEngine(c: Context, code: String): SpeechPacks.Engine? = ranked(c, code).firstOrNull()

    private fun clean(s: String): String =
        s.replace(Regex("\\[[^\\]]*\\]|\\([^)]*\\)"), " ")
            .replace(Regex("[.,!?؟،…\"«»;:]"), " ")
            .replace(Regex("\\s+"), " ").trim()

    /** متن گفته‌شده، یا null اگر مدلی نبود/کار نکرد. تا ۳ موتور را به‌ترتیب امتحان می‌کند. روی نخ پس‌زمینه صدا بزنید. */
    @Synchronized
    fun transcribe(c: Context, code: String, pcm: ShortArray): String? {
        issues.clear()
        // پیش‌فرض همین زبان (از عیب‌یابی) اول امتحان می‌شود
        val preferred = SttExtras.langDefault(c, code)
        for (e in ranked(c, code).sortedBy { if (it.id == preferred) 0 else 1 }.take(3)) {
            val t = runEngine(c, e, code, pcm)
            if (!t.isNullOrBlank()) {
                lastUsedTitle = e.title
                return t
            }
        }
        return null
    }

    /** آزمایش یک موتور برای عیب‌یابی: (متن، دلیل خطا). */
    @Synchronized
    fun test(c: Context, e: SpeechPacks.Engine, code: String, pcm: ShortArray): Pair<String?, String?> {
        issues.clear()
        val text = runEngine(c, e, code, pcm)
        return text to issues.lastOrNull()?.substringAfter(": ")
    }

    /** رونویسی با مدل tinyasr (.tzf): کل گفتار یک‌جا، زبان خودکار یا همان زبان خواسته‌شده (اگر مدل داشته باشد). */
    private fun runTiny(c: Context, e: SpeechPacks.Engine, code: String, pcm: ShortArray): String? {
        if (!TinyAsrNative.available) {
            issue(e, AppLang.t("موتور بومی tinyasr روی این دستگاه بارگذاری نشد", "The native tinyasr engine didn't load on this device"))
            return null
        }
        val vad = SpeechPacks.vadFile(c) ?: run {
            issue(e, AppLang.t("فایل silero_vad.onnx نصب نیست", "silero_vad.onnx isn't installed"))
            return null
        }
        val key = e.path + "|" + vad.absolutePath
        main.removeCallbacks(idle)
        if (tinyHandle == 0L || tinyKey != key) {
            release()
            val n = TinyAsrNative()
            val threads = Runtime.getRuntime().availableProcessors().coerceIn(1, 2)
            val h = n.nLoad(e.path, vad.absolutePath, threads)
            if (h == 0L) {
                val why = try { n.nLastError() } catch (_: Throwable) { "" }
                issue(e, AppLang.t("بارگذاری مدل ناموفق بود", "loading the model failed") + if (why.isBlank()) "" else " ($why)")
                return null
            }
            tinyNative = n
            tinyHandle = h
            tinyKey = key
            tinyLangs = n.nLangs(h).split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        }
        // tinyasr گفتار را با VAD برش می‌زند: کلیپ کوتاه یا ضعیف و بدون سکوتِ دو طرف «بدون گفتار» می‌شد.
        // پس صدا تقویت و با ۰٫۵ ثانیه سکوت در آغاز و ۲ ثانیه در پایان پر می‌شود.
        var peak = 0
        for (s in pcm) peak = maxOf(peak, kotlin.math.abs(s.toInt()))
        val gain = if (peak < 160) 1f else (0.7f * 32768f / peak).coerceIn(1f, 20f)
        val lead = PcmDecoder.RATE / 2
        val samples = FloatArray(lead + pcm.size + PcmDecoder.RATE * 2)
        for (i in pcm.indices) samples[lead + i] = (pcm[i] * gain / 32768f).coerceIn(-1f, 1f)
        // زبان مدل را فقط وقتی ثابت می‌کنیم که مدل همان زبان را داشته باشد؛ وگرنه (و در حالت خودکار) همهٔ زبان‌های مدل
        val langs = if (code != "auto" && code.lowercase() in tinyLangs) code.lowercase() else null
        var bytes = tinyNative!!.nTranscribe(tinyHandle, samples, langs, 0)
        // اگر با زبان ثابت چیزی درنیامد، یک بار دیگر با همهٔ زبان‌های مدل
        if (langs != null && (bytes == null || !String(bytes, Charsets.UTF_8).contains("\"text\""))) {
            bytes = tinyNative!!.nTranscribe(tinyHandle, samples, null, 0)
        }
        main.postDelayed(idle, 45_000)
        if (bytes == null) {
            issue(e, AppLang.t("موتور خروجی نداد", "the engine returned nothing"))
            return null
        }
        val sb = StringBuilder()
        val lines = String(bytes, Charsets.UTF_8).split('\n')
        for (line in lines.drop(1)) {      // خط اول: کد زبان تشخیص‌داده‌شده
            if (line.isBlank()) continue
            try {
                val arr = org.json.JSONArray(line)
                for (i in 0 until arr.length()) sb.append(arr.getJSONObject(i).optString("text")).append(' ')
            } catch (_: Throwable) {
            }
        }
        val text = clean(sb.toString())
        if (text.isBlank()) issue(e, AppLang.t("گفتاری در صدا شناخته نشد", "no speech was recognized in the audio"))
        return text
    }

    /**
     * رونویسی با مدل sherpa-onnx (همان تشخیص‌گرهای ترجمهٔ زنده): کل کلیپ را می‌دهیم و در پایان نیمه‌کاره‌ها را نهایی می‌کنیم.
     * تشخیص‌گر ساخته‌شده مثل Whisper و tinyasr حدود ۴۵ ثانیه نگه داشته می‌شود تا واژهٔ بعدی سریع‌تر شناخته شود.
     */
    private fun runSherpa(c: Context, e: SpeechPacks.Engine, code: String, pcm: ShortArray): String? {
        if (!SherpaModels.runtimeAvailable()) {
            issue(e, AppLang.t("موتور sherpa-onnx در این نسخهٔ برنامه نیست", "the sherpa-onnx engine isn't in this build"))
            return null
        }
        val entry = SherpaModels.installed(c).firstOrNull { it.id == e.sherpaId } ?: run {
            issue(e, AppLang.t("مدل نصب نیست", "the model isn't installed"))
            return null
        }
        main.removeCallbacks(idle)
        val lang = code.ifBlank { "auto" }
        val key = e.id + "|" + lang
        if (sherpaRec == null || sherpaKey != key) {
            release()
            val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
            sherpaRec = SherpaModels.createRecognizer(c, entry, lang, threads, 80)
            sherpaKey = key
        }
        val rec = sherpaRec!!
        val sb = StringBuilder()
        rec.listener = object : LiveRecognizer.Listener {
            override fun onPartial(text: String) {}
            override fun onFinal(lines: List<SubtitleLine>) {
                for (l in lines) sb.append(l.text).append(' ')
            }
        }
        try {
            // دست‌کم یک ثانیه سکوت در پایان تا برش‌دهندهٔ گفتار جملهٔ آخر را کامل ببیند
            val tail = ShortArray(PcmDecoder.RATE)
            var i = 0
            val step = PcmDecoder.RATE
            while (i < pcm.size) {
                rec.feed(pcm.copyOfRange(i, minOf(pcm.size, i + step)))
                i += step
            }
            rec.feed(tail)
            rec.restart()
            // تا اینجا برنامه نمرده است؛ نشانهٔ «در حال بارگذاری» محافظ کرش (حتی اگر گفتاری نبود و رمزگشایی انجام نشد) پاک می‌شود
            SherpaCrashGuard.end(c, entry.id)
        } catch (t: Throwable) {
            sherpaRec = null
            sherpaKey = ""
            try { rec.close() } catch (_: Throwable) { }
            throw t
        } finally {
            rec.listener = null
        }
        main.postDelayed(idle, 45_000)
        val text = clean(sb.toString())
        if (text.isBlank()) issue(e, AppLang.t("گفتاری در صدا شناخته نشد", "no speech was recognized in the audio"))
        return text
    }

    private fun runEngine(c: Context, e: SpeechPacks.Engine, code: String, pcm: ShortArray): String? {
        if (e.kind == SpeechPacks.Kind.TINYASR) return try {
            runTiny(c, e, code, pcm)
        } catch (t: Throwable) {
            issue(e, t.message ?: t.javaClass.simpleName)
            null
        }
        if (e.kind == SpeechPacks.Kind.SHERPA) return try {
            runSherpa(c, e, code, pcm)
        } catch (t: Throwable) {
            issue(e, t.message ?: t.javaClass.simpleName)
            null
        }
        val path = e.path
        return try {
            if (e.kind == SpeechPacks.Kind.VOSK) {
                val tmp = File(c.cacheDir, "stt_vosk_${System.nanoTime()}.pcm")
                try {
                    val bb = java.nio.ByteBuffer.allocate(pcm.size * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                    bb.asShortBuffer().put(pcm)
                    tmp.writeBytes(bb.array())
                    val words = VoskEngine.transcribe(path, tmp, { }, { false })
                    clean(words.joinToString(" ") { it.text })
                } finally {
                    tmp.delete()
                }
            } else {
                if (!WhisperNative.available) return null
                main.removeCallbacks(idle)
                if (handle == 0L || loadedPath != path) {
                    release()
                    val n = WhisperNative()
                    val h = n.nInit(path)
                    if (h == 0L) {
                        issue(e, AppLang.t("بارگذاری مدل ناموفق بود", "loading the model failed"))
                        return null
                    }
                    native = n
                    handle = h
                    loadedPath = path
                }
                // Whisper دست‌کم حدود یک ثانیه صدا می‌خواهد؛ با سکوت پر می‌شود
                val len = maxOf(pcm.size, (PcmDecoder.RATE * 1.3).toInt())
                val samples = FloatArray(len)
                for (i in pcm.indices) samples[i] = pcm[i] / 32768f
                val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
                val bytes = native!!.nTranscribe(handle, samples, code, threads, 1, null, null)
                main.postDelayed(idle, 45_000)
                if (bytes == null) null else {
                    val sb = StringBuilder()
                    for (line in String(bytes, Charsets.UTF_8).split('\n')) {
                        val parts = line.split('\t', limit = 3)
                        if (parts.size == 3) sb.append(parts[2]).append(' ')
                    }
                    clean(sb.toString())
                }
            }
        } catch (t: Throwable) {
            issue(e, t.message ?: t.javaClass.simpleName)
            null
        }
    }

    /** تبدیل با هوش مصنوعی سرور؛ در هر خطا null. */
    suspend fun transcribeAi(c: Context, clip: File, code: String): String? {
        if (!clip.isFile || clip.length() > 1_500_000L) return null
        return try {
            val mime = if (clip.extension.equals("wav", true)) "audio/wav" else "audio/mp4"
            val r = AiTranslateClient.transcribeAudio(clip.readBytes(), mime, code)
            clean(r.text).ifBlank { null }
        } catch (_: Throwable) {
            null
        }
    }
}

object SttEngine {
    const val SRC_VOICE = 0   // صدای واژه‌های دیکشنری
    const val SRC_TTS = 1     // تلفظ ماشینی (موتور گفتار)
    const val SRC_MODEL = 2   // مدل روی گوشی
    const val SRC_AI = 3      // هوش مصنوعی
    const val SRC_SYSTEM = 4  // تشخیص‌دهندهٔ گوشی

    private const val MAX_POOL = 4000
    private const val MAX_DOWNLOADS = 25
    private const val CONFIDENT = 0.62f
    private val dlLock = Any()

    fun cutoff(strict: Int): Double = when (strict) {
        0 -> 5.2
        2 -> 4.2
        else -> 4.7
    }

    private fun voiceScore(best: Double, second: Double, cut: Double, top: Boolean): Float {
        val abs = ((cut - best) / (cut * 0.30)).coerceIn(0.0, 1.0)
        val rel = if (top) ((second - best) / (second * 0.22)).coerceIn(0.0, 1.0) else 0.0
        return (0.55 * rel + 0.45 * abs).toFloat()
    }

    private class Acc(val word: WordEntity?, var text: String, var source: Int, var score: Float)

    private suspend fun <T, R : Any> pmap(list: List<T>, parts: Int, f: (T) -> R?): List<R> = coroutineScope {
        if (list.isEmpty()) return@coroutineScope emptyList<R>()
        val size = (list.size + parts - 1) / parts
        list.chunked(size).map { chunk -> async(Dispatchers.Default) { chunk.mapNotNull { f(it) } } }.awaitAll().flatten()
    }

    /** واژه‌های دارای صدای واقعی برای یک زبان. */
    suspend fun voicePool(c: Context, langId: String, dictId: String): List<WordEntity> {
        val repo = DictionaryRepository.get(c)
        val all = ArrayList<WordEntity>()
        var off = 0
        while (all.size < MAX_POOL) {
            val page = repo.search("", langId, "", dictId, 400, off, voiceOnly = true)
            all.addAll(page)
            if (page.size < 400) break
            off += 400
        }
        return all.filter { repo.hasRealVoice(it) }
    }

    /** واژه‌های بدون صدای واقعی (حداکثر limit تا). */
    suspend fun silentPool(c: Context, langId: String, dictId: String, limit: Int): List<WordEntity> {
        val repo = DictionaryRepository.get(c)
        val out = ArrayList<WordEntity>()
        var off = 0
        while (out.size < limit && off < 6000) {
            val page = repo.search("", langId, "", dictId, 300, off)
            out.addAll(page.filter { !repo.hasRealVoice(it) && (it.phonetic.isNotBlank() || it.farsi.isNotBlank()) })
            if (page.size < 300) break
            off += 300
        }
        return out.take(limit)
    }

    private fun sim(a: String, b: String): Float {
        if (a.isEmpty() || b.isEmpty()) return 0f
        val m = maxOf(a.length, b.length)
        val d = StringDistance.levenshtein(a, b, m)
        return (1f - minOf(d, m).toFloat() / m).coerceIn(0f, 1f)
    }

    private fun loose(s: String) = TextNormalizer.normalize(s).replace(Regex("[\\s\\-]+"), "")

    private fun wordSim(heard: String, w: WordEntity): Float {
        val h = loose(heard)
        var best = 0f
        val fields = listOf(w.phonetic, w.term, w.farsi, w.english, w.latinWriting, w.arabicWriting, w.phonemic)
        for (f in fields) {
            if (f.isBlank()) continue
            best = maxOf(best, sim(h, loose(f)))
            for (t in TextNormalizer.tokens(f)) best = maxOf(best, sim(h, t))
        }
        return best
    }

    /** واژه‌های دیکشنری که به متن شنیده‌شده شبیه‌اند. */
    suspend fun textMatches(c: Context, heard: String, p: SttParams): List<Pair<WordEntity, Float>> {
        val repo = DictionaryRepository.get(c)
        val lang = SttLanguages.byId(p.langId)
        // «نوشتن واژه با خط خودش» روشن است: واژه در همهٔ زبان‌های دیکشنری (مثلاً پهلوی) جستجو می‌شود
        val searchLang = if (p.ownScript) "" else lang.catalogId
        val norm = TextNormalizer.normalize(heard)
        if (norm.isEmpty()) return emptyList()
        val variants = LinkedHashSet<String>()
        variants.add(norm)
        TextNormalizer.tokens(heard).take(4).forEach { variants.add(it) }
        val found = LinkedHashMap<String, WordEntity>()
        for (v in variants.take(5)) {
            for (w in repo.search(v, searchLang, "", p.dictId, 30, 0)) found[w.id] = w
        }
        if (found.size < 5) {
            for (s in repo.fuzzy(norm, 4)) {
                for (w in repo.search(s, searchLang, "", p.dictId, 10, 0)) found[w.id] = w
            }
        }
        return found.values.map { it to wordSim(heard, it) }.filter { it.second >= 0.55f }.sortedByDescending { it.second }.take(8)
    }

    /**
     * تشخیص: ترتیب منبع‌ها
     * ۱) صدای واژه‌های دیکشنری (ضبط کاربر یا دانلودشده)، ۲) مدل/هوش مصنوعی برای نوشتن متن،
     * ۳) تلفظ ماشینی واژه‌های بی‌صدا (موتور گفتار) برای سنجش نزدیک‌ترین واژه‌ها.
     */
    suspend fun recognize(ctx: Context, clip: File, p: SttParams, onStage: (String) -> Unit): SttOutcome =
        withContext(Dispatchers.Default) {
            val app = ctx.applicationContext
            val steps = ArrayList<String>()
            val lang = SttLanguages.byId(p.langId)
            val pcm = PcmDecoder.decode(app, clip)
                ?: return@withContext SttOutcome(emptyList(), "", steps, AppLang.t("فایل صوتی خوانده نشد.", "The audio file couldn't be read."))
            val q = VoiceMatcher.features(pcm)
                ?: return@withContext SttOutcome(emptyList(), "", steps, AppLang.t("گفتار روشنی شنیده نشد؛ نزدیک‌تر و واضح‌تر بگویید.", "No clear speech was heard; speak closer and more clearly."))
            val acc = LinkedHashMap<String, Acc>()
            val cut = cutoff(p.strictness)
            var confident = false

            // ── ۱) صدای واژه‌های دیکشنری
            if (p.useVoices && lang.catalogId.isNotEmpty()) {
                onStage(AppLang.t("مقایسه با صدای واژه‌های دیکشنری…", "Comparing with the dictionary word voices…"))
                val pool = voicePool(app, lang.catalogId, p.dictId)
                var downloads = 0
                val scored = pmap(pool, 3) { w ->
                    val ref = SttRefs.voiceFeatures(app, w) {
                        synchronized(dlLock) { if (downloads < MAX_DOWNLOADS) { downloads++; true } else false }
                    }
                    if (ref == null) null else {
                        val d = VoiceMatcher.distance(q, ref)
                        if (d < 1e8) w to d else null
                    }
                }.sortedBy { it.second }
                steps.add(AppLang.t("${pool.size} واژهٔ دارای صدا بررسی شد", "${pool.size} words with audio were checked"))
                FeatureCache.trim(app)
                if (scored.isNotEmpty()) {
                    val best = scored[0].second
                    val second = scored.getOrNull(1)?.second ?: (best * 1.6)
                    for ((i, pair) in scored.take(5).withIndex()) {
                        if (pair.second > cut * 1.25) break
                        val s = voiceScore(pair.second, second, cut, i == 0)
                        if (s > 0.05f) acc[pair.first.id] = Acc(pair.first, "", SRC_VOICE, s)
                    }
                    confident = (acc.values.firstOrNull()?.score ?: 0f) >= CONFIDENT
                }
            }

            var heard = ""
            var modelIssues = ""
            var heardSource = SRC_MODEL
            var eff = p
            var effLang = lang
            if (!confident) {
                // ── ۲) نوشتن متن با مدل یا هوش مصنوعی
                if (p.useModel) {
                    val model = SttRecognizers.pickEngine(app, lang.recog)
                    if (model != null) {
                        onStage(AppLang.t("تشخیص گفتار با ${model.title}…", "Recognizing speech with ${model.title}…"))
                        SttRecognizers.lastUsedTitle = ""
                        heard = SttRecognizers.transcribe(app, lang.recog, pcm).orEmpty()
                        steps.add(AppLang.t("مدل: ${SttRecognizers.lastUsedTitle.ifBlank { model.title }}", "Model: ${SttRecognizers.lastUsedTitle.ifBlank { model.title }}"))
                        if (heard.isBlank()) modelIssues = SttRecognizers.lastIssues().joinToString("\n")
                    } else {
                        steps.add(AppLang.t("مدل تشخیص گفتار نصب نیست", "No speech model is installed"))
                    }
                }
                if (heard.isBlank() && p.useAi) {
                    onStage(AppLang.t("تشخیص با هوش مصنوعی…", "Recognizing with AI…"))
                    heard = SttRecognizers.transcribeAi(app, clip, lang.recog).orEmpty()
                    if (heard.isNotBlank()) heardSource = SRC_AI
                }
                // «تشخیص خودکار زبان»: زبان و خط از روی متن شنیده‌شده معلوم می‌شود
                if (p.langId == SttLanguages.AUTO && heard.isNotBlank()) {
                    val d = SttAuto.detect(heard)
                    eff = p.withLang(d.langId)
                    effLang = SttLanguages.byId(d.langId)
                    steps.add(AppLang.t("تشخیص خودکار: زبان ${effLang.title} · خط ${d.scriptTitle}", "Auto-detected: language ${effLang.title} · script ${d.scriptTitle}"))
                }
                val hits = if (heard.isNotBlank()) textMatches(app, heard, eff) else emptyList()
                for ((w, s) in hits) {
                    val old = acc[w.id]
                    if (old != null) old.score = minOf(1f, old.score + 0.25f * s)
                    else acc[w.id] = Acc(w, "", heardSource, s * 0.8f)
                }

                // ── ۳) تلفظ ماشینی (موتور گفتار) برای واژه‌های بی‌صدا
                if (p.useTts && effLang.catalogId.isNotEmpty()) {
                    val cands: List<Pair<WordEntity, Float>> = if (hits.isNotEmpty()) {
                        hits.filter { !SttRefs.hasVoice(app, it.first) }.take(p.maxTts)
                    } else {
                        silentPool(app, effLang.catalogId, p.dictId, p.maxTts).map { it to 0f }
                    }
                    if (cands.isNotEmpty()) {
                        onStage(AppLang.t("ساخت تلفظ ماشینی و مقایسه…", "Creating machine pronunciation and comparing…"))
                        val helper = AudioHelper(app)
                        try {
                            val ds = ArrayList<Pair<Pair<WordEntity, Float>, Double>>()
                            for (cw in cands) {
                                ensureActive()
                                val ref = SttRefs.ttsFeatures(app, helper, cw.first) ?: continue
                                val d = VoiceMatcher.distance(q, ref)
                                if (d < 1e8) ds.add(cw to d)
                            }
                            steps.add(AppLang.t("${ds.size} تلفظ ماشینی بررسی شد", "${ds.size} machine pronunciations were checked"))
                            if (ds.isNotEmpty()) {
                                val dmin = ds.minOf { it.second }
                                val dmax = ds.maxOf { it.second }
                                for ((cw, d) in ds) {
                                    val dn = (1.0 - (d - dmin) / (dmax - dmin + 1e-6)).toFloat()
                                    val s = if (heard.isNotBlank()) 0.55f * cw.second + 0.45f * dn else 0.30f + 0.30f * dn
                                    val old = acc[cw.first.id]
                                    if (old == null) acc[cw.first.id] = Acc(cw.first, "", SRC_TTS, s)
                                    else if (old.source != SRC_VOICE) {
                                        old.score = maxOf(old.score, s)
                                        old.source = SRC_TTS
                                    }
                                }
                            }
                        } finally {
                            withContext(Dispatchers.Main) { helper.release() }
                        }
                    }
                }
            }
            finish(app, acc, heard, heardSource, eff, steps, confident, modelIssues)
        }

    /** متن‌های آماده (مثلاً خروجی تشخیص‌دهندهٔ گوشی) را با دیکشنری می‌سنجد. */
    suspend fun fromTexts(ctx: Context, texts: List<String>, p: SttParams, source: Int = SRC_SYSTEM): SttOutcome =
        withContext(Dispatchers.Default) {
            val app = ctx.applicationContext
            val acc = LinkedHashMap<String, Acc>()
            val first = texts.firstOrNull { it.isNotBlank() }.orEmpty()
            for ((idx, t) in texts.take(4).withIndex()) {
                if (t.isBlank()) continue
                for ((w, s) in textMatches(app, t, p)) {
                    val v = s * (1f - 0.08f * idx) * 0.9f
                    val old = acc[w.id]
                    if (old == null || old.score < v) acc[w.id] = Acc(w, "", source, v)
                }
            }
            finish(app, acc, first, source, p, arrayListOf(AppLang.t("تشخیص‌دهندهٔ گوشی", "Phone recognizer")), false)
        }

    private suspend fun finish(
        app: Context, acc: Map<String, Acc>, heard: String, heardSource: Int,
        p: SttParams, steps: List<String>, confident: Boolean, modelIssues: String = ""
    ): SttOutcome {
        val list = ArrayList<SttCandidate>()
        for (a in acc.values.sortedByDescending { it.score }.take(6)) {
            val w = a.word ?: continue
            val shown = if (p.ownScript) SttScripts.forWordOwn(app, w) else SttScripts.forWord(app, w, p.scriptKey)
            list.add(SttCandidate(shown, w, a.source, a.score.coerceIn(0f, 1f)))
        }
        if (heard.isNotBlank()) {
            list.add(SttCandidate(SttScripts.forText(heard, p.scriptKey), null, heardSource, 0.3f))
        }
        if (list.isEmpty()) {
            return SttOutcome(
                emptyList(), "", steps,
                AppLang.t(
                    "نتیجه‌ای پیدا نشد. برای دقت بیشتر: برای واژه‌ها صدا ضبط کنید، یک مدل (Whisper/Vosk/tinyasr/sherpa) دانلود کنید، یا «گفتن با تشخیص‌دهندهٔ گوشی» را بزنید.",
                    "No result was found. For better accuracy: record audio for the words, download a model (Whisper/Vosk/tinyasr/sherpa), or tap “Say with the phone recognizer”."
                ) + (if (modelIssues.isBlank()) "" else AppLang.t("\n\nدلیل موتور تشخیص گفتار:\n", "\n\nWhy the speech engine didn't answer:\n") + modelIssues)
            )
        }
        val top = list.first()
        return SttOutcome(list, heard, steps, null, confident || (top.word != null && top.score >= CONFIDENT))
    }

    /** سنجش تلفظ کاربر با تلفظ مرجع واژه (صدای واقعی، وگرنه ماشینی). */
    suspend fun compare(ctx: Context, clip: File, w: WordEntity): PracticeResult = withContext(Dispatchers.Default) {
        val app = ctx.applicationContext
        val pcm = PcmDecoder.decode(app, clip)
        val q = pcm?.let { VoiceMatcher.features(it) } ?: return@withContext PracticeResult(null, -1, "")
        var ref = SttRefs.voiceFeatures(app, w) { true }
        var kind = SRC_VOICE
        if (ref == null) {
            kind = SRC_TTS
            val helper = AudioHelper(app)
            try {
                ref = SttRefs.ttsFeatures(app, helper, w)
            } finally {
                withContext(Dispatchers.Main) { helper.release() }
            }
        }
        val lang = SttLanguages.byId(w.language.ifBlank { SttSettings.language(app) })
        val heard = if (SttSettings.useModel(app)) SttRecognizers.transcribe(app, lang.recog, pcm).orEmpty() else ""
        if (ref == null) return@withContext PracticeResult(null, -1, heard)
        val d = VoiceMatcher.distance(q, ref) - (if (kind == SRC_TTS) 0.4 else 0.0)
        val s = (1.0 - (d - 2.6) / (5.0 - 2.6)).coerceIn(0.0, 1.0).toFloat()
        PracticeResult(if (d >= 1e8) 0f else s, kind, heard)
    }

    /**
     * ساخت نمایهٔ صدا برای یک زبان (ویژگی‌های همهٔ صداها، و تلفظ ماشینی تا limit واژهٔ بی‌صدا) تا تشخیص‌های بعدی سریع شوند.
     * onProgress(انجام‌شده، کل).
     */
    suspend fun buildIndex(ctx: Context, langId: String, dictId: String, withTts: Boolean, ttsLimit: Int, onProgress: (Int, Int) -> Unit): Int =
        withContext(Dispatchers.Default) {
            val app = ctx.applicationContext
            val lang = SttLanguages.byId(langId)
            if (lang.catalogId.isEmpty()) return@withContext 0
            val voices = voicePool(app, lang.catalogId, dictId)
            val silent = if (withTts) silentPool(app, lang.catalogId, dictId, ttsLimit) else emptyList()
            val total = voices.size + silent.size
            var done = 0
            var ok = 0
            var downloads = 0
            for (w in voices) {
                ensureActive()
                if (SttRefs.voiceFeatures(app, w) { downloads++ < 200 } != null) ok++
                onProgress(++done, total)
            }
            if (silent.isNotEmpty()) {
                val helper = AudioHelper(app)
                try {
                    for (w in silent) {
                        ensureActive()
                        if (SttRefs.ttsFeatures(app, helper, w) != null) ok++
                        onProgress(++done, total)
                    }
                } finally {
                    withContext(Dispatchers.Main) { helper.release() }
                }
            }
            FeatureCache.trim(app)
            ok
        }
}
