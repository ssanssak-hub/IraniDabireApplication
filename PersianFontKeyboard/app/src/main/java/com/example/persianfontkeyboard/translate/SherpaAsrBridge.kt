package com.example.persianfontkeyboard.translate

import com.example.persianfontkeyboard.SubtitleSegmenter
import java.io.File
import kotlin.math.max

/** کمک‌تابع‌های مشترک برای پیداکردن فایل‌های یک مدل sherpa. */
internal object SherpaFiles {
    private fun hasMarker(d: File) =
        File(d, "tokens.txt").isFile || File(d, "tokenizer").isDirectory ||
            (d.listFiles()?.any { it.isFile && it.name.startsWith("encoder_adaptor") } ?: false)

    fun locateRoot(dir: File, depth: Int = 0): File {
        if (hasMarker(dir)) return dir
        if (depth < 2) {
            dir.listFiles()?.filter { it.isDirectory }?.forEach { c ->
                val r = locateRoot(c, depth + 1)
                if (hasMarker(r)) return r
            }
        }
        return dir
    }

    /** نخستین فایل onnx/ort که نامش با [prefix] شروع شود؛ نسخهٔ int8 (کوچک‌تر) اولویت دارد. */
    fun pick(root: File, prefix: String): String {
        val c = root.listFiles()?.filter {
            it.isFile && it.name.startsWith(prefix) && (it.name.endsWith(".onnx") || it.name.endsWith(".ort"))
        } ?: return ""
        val best = c.firstOrNull { it.name.contains(".int8.") } ?: c.minByOrNull { it.name.length }
        return best?.absolutePath ?: ""
    }

    fun hint(root: File, modelDir: String): String = (root.name + " " + File(modelDir).name).lowercase()

    /**
     * آیا نام مدل نشان می‌دهد که مدل «جریانی» (streaming) است؟
     *
     * ⚠ باگ قبلی: نام مدل‌هایی مثل «…-non-streaming-2026-06-26» (مثلاً Shenava rizeh-pizeh) شامل رشتهٔ «streaming» است،
     * پس با `contains("streaming")` اشتباهاً جریانی حساب می‌شد و یک مدل آفلاین (NeMo CTC) به تشخیص‌گر جریانی (Online)
     * سپرده می‌شد؛ sherpa-onnx در این حالت خطای جاوایی نمی‌دهد و مستقیم برنامه را می‌بندد (پخش زندهٔ فیلم هم می‌پرید).
     * اینجا «non-streaming» / «nonstreaming» / «non_streaming» اول حذف می‌شود و بعد دنبال «streaming» می‌گردیم.
     */
    fun isStreamingName(hint: String): Boolean =
        hint.lowercase().replace(Regex("non[-_ .]?streaming"), " ").contains("streaming")

    fun tokens(root: File): String = File(root, "tokens.txt").let { if (it.isFile) it.absolutePath else "" }
}

/**
 * پل بین تشخیص‌گر زندهٔ برنامه و sherpa-onnx.
 *
 * این فایل (مثل SherpaDenoiseBridge و Sh) حالا در پوشهٔ منبع اصلی است و همیشه کامپایل می‌شود؛ چون همهٔ فراخوانی‌های
 * sherpa با بازتاب است و هیچ وابستگی زمان‌کامپایل به کلاس‌های com.k2fsa ندارد. (قبلاً در پوشهٔ جداگانهٔ src/sherpa بود و
 * با AGP 9 هیچ‌وقت کامپایل نمی‌شد؛ نتیجه‌اش خطای ClassNotFoundException: SherpaDenoiseBridge بود.)
 * اگر کلاس‌های sherpa-onnx در بیلد نباشند، پل سالم است ولی هنگام ساخت تشخیص‌گر خطای روشن می‌دهد.
 *
 * ⚙ همهٔ فراخوانی‌های sherpa با بازتاب انجام می‌شود (نگاه کنید به [Sh])؛ پس با هر نسخهٔ sherpa-onnx (از جمله «آخرین نسخه»)
 * کامپایل می‌شود و تغییر نام/افزودن پارامتر در نسخهٔ جدید بیلد را نمی‌شکند.
 *
 * نوع مدل از نام فایل‌های پوشه و نام پوشه تشخیص داده می‌شود (حدس است؛ اگر شناخته نشد خطای روشن می‌دهد).
 * مدل‌های که در نامشان «streaming» هست با تشخیص‌گر جریانی ([SherpaOnlineAsrBridge])، بقیه با تشخیص‌گر
 * دسته‌ای (همان منطق Whisper — برش در سکوت، تشخیص هر تکه) اجرا می‌شوند.
 *
 * خانواده‌های پشتیبانی‌شده: Transducer/Zipformer، Paraformer، NeMo CTC و Parakeet، Whisper، Canary، Cohere، SenseVoice،
 * Moonshine، Qwen3-ASR، FunASR-Nano، Dolphin، FireRed (AED و CTC)، WeNet CTC، Zipformer CTC، Omnilingual، MedASR، TeleSpeech؛
 * جریانی: Transducer، Paraformer، Zipformer2 CTC، NeMo CTC، T-One.
 */
class SherpaAsrBridge private constructor(
    modelDir: String,
    language: String,
    threads: Int,
    private val persian: Boolean,
    private val maxChars: Int
) : LiveRecognizer {

    companion object {
        @JvmStatic
        fun create(modelDir: String, language: String, threads: Int, persian: Boolean, maxChars: Int): LiveRecognizer {
            val root = SherpaFiles.locateRoot(File(modelDir))
            return if (SherpaFiles.isStreamingName(SherpaFiles.hint(root, modelDir))) {
                SherpaOnlineAsrBridge(modelDir, threads, persian, maxChars)
            } else {
                SherpaAsrBridge(modelDir, language, threads, persian, maxChars)
            }
        }

        private fun buildConfig(modelDir: String, language: String, threads: Int): Any {
            val root = SherpaFiles.locateRoot(File(modelDir))
            val hint = SherpaFiles.hint(root, modelDir)
            val lang = if (language == "auto") "" else language
            val mc = Sh.make("OfflineModelConfig", "tokens" to SherpaFiles.tokens(root), "numThreads" to threads)

            fun put(prop: String, cls: String, vararg p: Pair<String, Any>) = Sh.set(mc, prop, Sh.make(cls, *p))

            val enc = SherpaFiles.pick(root, "encoder")
            val dec = SherpaFiles.pick(root, "decoder")
            val join = SherpaFiles.pick(root, "joiner")
            val tokDir = File(root, "tokenizer")
            val fireRed = hint.contains("fire") && hint.contains("red")
            when {
                tokDir.isDirectory && SherpaFiles.pick(root, "conv_frontend").isNotEmpty() ->
                    put(
                        "qwen3Asr", "OfflineQwen3AsrModelConfig",
                        "convFrontend" to SherpaFiles.pick(root, "conv_frontend"), "encoder" to enc, "decoder" to dec,
                        "tokenizer" to tokDir.absolutePath
                    )
                SherpaFiles.pick(root, "encoder_adaptor").isNotEmpty() -> {
                    // FunASR-Nano: مبدل صدا + LLM + embedding و پوشهٔ توکنایزر Qwen
                    val tk = root.listFiles()?.firstOrNull {
                        it.isDirectory && (it.name.lowercase().contains("qwen") || it.name.lowercase().contains("token"))
                    }
                    Sh.set(mc, "tokens", "")
                    put(
                        "funasrNano", "OfflineFunAsrNanoModelConfig",
                        "encoderAdaptor" to SherpaFiles.pick(root, "encoder_adaptor"),
                        "llm" to SherpaFiles.pick(root, "llm"),
                        "embedding" to SherpaFiles.pick(root, "embedding"),
                        "tokenizer" to (tk ?: File(root, "Qwen3-0.6B")).absolutePath,
                        "language" to lang
                    )
                }
                SherpaFiles.pick(root, "encoder_model").isNotEmpty() && SherpaFiles.pick(root, "decoder_model_merged").isNotEmpty() ->
                    put(
                        "moonshine", "OfflineMoonshineModelConfig",
                        "encoder" to SherpaFiles.pick(root, "encoder_model"),
                        "mergedDecoder" to SherpaFiles.pick(root, "decoder_model_merged")
                    )
                SherpaFiles.pick(root, "preprocess").isNotEmpty() ->
                    put(
                        "moonshine", "OfflineMoonshineModelConfig",
                        "preprocessor" to SherpaFiles.pick(root, "preprocess"),
                        "encoder" to SherpaFiles.pick(root, "encode"),
                        "uncachedDecoder" to SherpaFiles.pick(root, "uncached_decode"),
                        "cachedDecoder" to SherpaFiles.pick(root, "cached_decode")
                    )
                join.isNotEmpty() -> {
                    // نوع از «متادیتای فایل» خوانده می‌شود، نه از نام پوشه: اگر نوع را اشتباه به sherpa بدهیم، sherpa خطا نمی‌دهد
                    // و کل برنامه را می‌بندد (_Exit). فقط اگر متادیتا خوانده نشد به حدس نام برمی‌گردیم.
                    val tType = SherpaPreflight.transducerType(enc, dec)
                    put("transducer", "OfflineTransducerModelConfig", "encoder" to enc, "decoder" to dec, "joiner" to join)
                    if (tType != null) {
                        Sh.set(mc, "modelType", tType)
                    } else if (SherpaPreflight.meta(enc) == null &&
                        (hint.contains("nemo") || hint.contains("parakeet") || hint.contains("tdt"))
                    ) {
                        Sh.set(mc, "modelType", "nemo_transducer")
                    }
                }
                hint.contains("canary") && enc.isNotEmpty() ->
                    put(
                        "canary", "OfflineCanaryModelConfig",
                        "encoder" to enc, "decoder" to dec,
                        "srcLang" to lang.ifBlank { "en" }, "tgtLang" to lang.ifBlank { "en" }
                    )
                hint.contains("cohere") && enc.isNotEmpty() && dec.isNotEmpty() ->
                    put("cohereTranscribe", "OfflineCohereTranscribeModelConfig", "encoder" to enc, "decoder" to dec, "language" to lang)
                fireRed && enc.isNotEmpty() && dec.isNotEmpty() ->
                    put("fireRedAsr", "OfflineFireRedAsrModelConfig", "encoder" to enc, "decoder" to dec)
                enc.isNotEmpty() && dec.isNotEmpty() -> {
                    SherpaPreflight.requireWhisper(enc)
                    put("whisper", "OfflineWhisperModelConfig", "encoder" to enc, "decoder" to dec, "language" to lang)
                }
                else -> {
                    val m = SherpaFiles.pick(root, "model")
                    if (m.isEmpty()) {
                        throw IllegalStateException("نوع این مدل sherpa شناخته نشد (فایل مدل پیدا نشد). / Unknown sherpa model layout.")
                    }
                    // نخست نوع از متادیتای خود فایل (مطمئن‌تر از نام پوشه)؛ اگر متادیتا نبود همان حدس نام مثل قبل
                    val family = SherpaPreflight.singleFileFamily(m)
                    when {
                        family == "nemo" -> put("nemo", "OfflineNemoEncDecCtcModelConfig", "model" to m)
                        family == "zipformer_ctc" -> put("zipformerCtc", "OfflineZipformerCtcModelConfig", "model" to m)
                        family == "wenet" -> put("wenetCtc", "OfflineWenetCtcModelConfig", "model" to m)
                        family == "telespeech" -> {
                            Sh.set(mc, "teleSpeech", m)
                            Sh.set(mc, "modelType", "telespeech_ctc")
                        }
                        family == "paraformer" -> {
                            SherpaPreflight.requireParaformer(m)
                            put("paraformer", "OfflineParaformerModelConfig", "model" to m)
                        }
                        hint.contains("sense") -> put("senseVoice", "OfflineSenseVoiceModelConfig", "model" to m, "language" to lang)
                        hint.contains("paraformer") -> {
                            SherpaPreflight.requireParaformer(m)
                            put("paraformer", "OfflineParaformerModelConfig", "model" to m)
                        }
                        hint.contains("dolphin") -> put("dolphin", "OfflineDolphinModelConfig", "model" to m)
                        hint.contains("telespeech") -> {
                            Sh.set(mc, "teleSpeech", m)
                            Sh.set(mc, "modelType", "telespeech_ctc")
                        }
                        hint.contains("wenet") -> put("wenetCtc", "OfflineWenetCtcModelConfig", "model" to m)
                        hint.contains("omnilingual") -> put("omnilingual", "OfflineOmnilingualAsrCtcModelConfig", "model" to m)
                        hint.contains("medasr") -> put("medasr", "OfflineMedAsrCtcModelConfig", "model" to m)
                        fireRed -> put("fireRedAsrCtc", "OfflineFireRedAsrCtcModelConfig", "model" to m)
                        hint.contains("zipformer") -> put("zipformerCtc", "OfflineZipformerCtcModelConfig", "model" to m)
                        else -> {
                            // آخرین حدس (NeMo CTC): اگر متادیتای فایل نشان می‌دهد NeMo CTC نیست، به‌جای بسته‌شدن برنامه خطا بده
                            SherpaPreflight.requireNemoCtc(m)
                            put("nemo", "OfflineNemoEncDecCtcModelConfig", "model" to m)
                        }
                    }
                }
            }

            val feat = Sh.make("FeatureConfig", "sampleRate" to 16000, "featureDim" to 80)
            return Sh.make("OfflineRecognizerConfig", "featConfig" to feat, "modelConfig" to mc)
        }
    }

    override var listener: LiveRecognizer.Listener? = null

    /** پس از نخستین رمزگشایی بی‌مشکل (و هنگام بستن) صدا زده می‌شود؛ برای [SherpaCrashGuard]. */
    @Volatile internal var onDecoded: (() -> Unit)? = null

    private val chunker = EnergyChunker()
    private val recognizer: Any = Sh.construct("OfflineRecognizer", buildConfig(modelDir, language, threads))

    override fun feed(pcm: ShortArray) {
        chunker.push(pcm)
        while (true) {
            val c = chunker.poll() ?: break
            transcribe(c)
        }
    }

    override fun restart() {
        chunker.drain()?.let { transcribe(it) }
        chunker.reset()
        chunker.resetClock()
    }

    private fun transcribe(c: EnergyChunker.Chunk) {
        if (!c.hasSpeech) return
        val floats = FloatArray(c.pcm.size) { c.pcm[it] / 32768f }
        val stream = Sh.call(recognizer, "createStream")!!
        try {
            Sh.call(stream, "acceptWaveform", floats, 16000)
            Sh.call(recognizer, "decode", stream)
            onDecoded?.invoke()
            val result = Sh.call(recognizer, "getResult", stream)!!
            val text = (Sh.get(result, "text") as String).trim()
            if (text.isEmpty()) return
            val start = c.startSample.toDouble() / 16_000.0
            val end = start + c.pcm.size.toDouble() / 16_000.0
            val lines = SubtitleSegmenter.fromSegments(listOf(SubtitleSegmenter.Seg(start, end, text)), maxChars, persian)
            if (lines.isNotEmpty()) listener?.onFinal(lines)
        } finally {
            Sh.call(stream, "release")
        }
    }

    override fun close() {
        onDecoded?.invoke()
        try {
            Sh.call(recognizer, "release")
        } catch (_: Throwable) {
        }
    }
}

/**
 * تشخیص‌گر جریانی (streaming) sherpa-onnx: متن نیمه‌کاره بلافاصله می‌آید و با پایان جمله (endpoint) نهایی می‌شود.
 * زمان خط‌ها نسبت به آخرین restart() است (مثل Vosk)، و شروع هر جمله تقریبی است (۰٫۶ ثانیه پیش از اولین متن).
 * نوع مدل از نام فایل‌ها: encoder+decoder+joiner = transducer، encoder+decoder = paraformer، تک‌فایل = CTC
 * (NeMo / T-One / Zipformer2).
 */
class SherpaOnlineAsrBridge(
    modelDir: String,
    threads: Int,
    private val persian: Boolean,
    private val maxChars: Int
) : LiveRecognizer {

    override var listener: LiveRecognizer.Listener? = null

    /** پس از نخستین رمزگشایی بی‌مشکل (و هنگام بستن) صدا زده می‌شود؛ برای [SherpaCrashGuard]. */
    @Volatile internal var onDecoded: (() -> Unit)? = null

    private val recognizer: Any = Sh.construct("OnlineRecognizer", buildConfig(modelDir, threads))
    private var stream: Any = newStream()
    private var fed = 0L
    private var utterStart = -1.0
    private var lastText = ""
    private var lastEnd = 0.0

    private fun newStream(): Any = Sh.call(recognizer, "createStream", "")!!

    private fun resultText(): String = (Sh.get(Sh.call(recognizer, "getResult", stream)!!, "text") as String).trim()

    private fun decodeReady() {
        var any = false
        while (Sh.call(recognizer, "isReady", stream) as Boolean) {
            Sh.call(recognizer, "decode", stream)
            any = true
        }
        if (any) onDecoded?.invoke()
    }

    private fun buildConfig(modelDir: String, threads: Int): Any {
        val root = SherpaFiles.locateRoot(File(modelDir))
        val hint = SherpaFiles.hint(root, modelDir)
        val mc = Sh.make("OnlineModelConfig", "tokens" to SherpaFiles.tokens(root), "numThreads" to threads)
        val enc = SherpaFiles.pick(root, "encoder")
        val dec = SherpaFiles.pick(root, "decoder")
        val join = SherpaFiles.pick(root, "joiner")
        when {
            join.isNotEmpty() -> {
                SherpaPreflight.onlineTransducer(enc, dec)
                Sh.set(mc, "transducer", Sh.make("OnlineTransducerModelConfig", "encoder" to enc, "decoder" to dec, "joiner" to join))
            }
            enc.isNotEmpty() && dec.isNotEmpty() ->
                Sh.set(mc, "paraformer", Sh.make("OnlineParaformerModelConfig", "encoder" to enc, "decoder" to dec))
            else -> {
                val m = SherpaFiles.pick(root, "model")
                if (m.isEmpty()) throw IllegalStateException("نوع این مدل جریانی شناخته نشد. / Unknown streaming model layout.")
                when {
                    hint.contains("nemo") -> Sh.set(mc, "neMoCtc", Sh.make("OnlineNeMoCtcModelConfig", "model" to m))
                    hint.contains("t-one") || hint.contains("t_one") || hint.contains("tone-ctc") ->
                        Sh.set(mc, "toneCtc", Sh.make("OnlineToneCtcModelConfig", "model" to m))
                    else -> Sh.set(mc, "zipformer2Ctc", Sh.make("OnlineZipformer2CtcModelConfig", "model" to m))
                }
            }
        }
        val feat = Sh.make("FeatureConfig", "sampleRate" to 16000, "featureDim" to 80)
        return Sh.make("OnlineRecognizerConfig", "featConfig" to feat, "modelConfig" to mc, "enableEndpoint" to true)
    }

    override fun feed(pcm: ShortArray) {
        val floats = FloatArray(pcm.size) { pcm[it] / 32768f }
        Sh.call(stream, "acceptWaveform", floats, 16000)
        fed += pcm.size
        decodeReady()
        val text = resultText()
        val now = fed.toDouble() / 16_000.0
        if (text.isNotEmpty()) {
            if (utterStart < 0) utterStart = max(lastEnd, now - 0.6)
            if (text != lastText) {
                lastText = text
                listener?.onPartial(text)
            }
        }
        if (Sh.call(recognizer, "isEndpoint", stream) as Boolean) {
            finishUtterance(now)
            Sh.call(recognizer, "reset", stream)
        }
    }

    private fun finishUtterance(end: Double) {
        val text = lastText
        if (text.isNotBlank()) {
            val start = if (utterStart >= 0) utterStart else max(lastEnd, end - 1.0)
            val lines = SubtitleSegmenter.fromSegments(
                listOf(SubtitleSegmenter.Seg(start, max(end, start + 0.5), text)), maxChars, persian
            )
            if (lines.isNotEmpty()) listener?.onFinal(lines)
        }
        lastText = ""
        utterStart = -1.0
        lastEnd = end
    }

    override fun restart() {
        if (lastText.isNotBlank()) {
            // متن ناتمام را قبل از شروع مجدد نهایی کن
            Sh.call(stream, "inputFinished")
            decodeReady()
            val t = resultText()
            if (t.isNotEmpty()) lastText = t
            finishUtterance(fed.toDouble() / 16_000.0)
        }
        Sh.call(stream, "release")
        stream = newStream()
        fed = 0L
        utterStart = -1.0
        lastText = ""
        lastEnd = 0.0
    }

    override fun close() {
        onDecoded?.invoke()
        try {
            Sh.call(stream, "release")
            Sh.call(recognizer, "release")
        } catch (_: Throwable) {
        }
    }
}
