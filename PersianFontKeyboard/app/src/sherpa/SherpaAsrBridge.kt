package com.example.persianfontkeyboard.translate

import com.example.persianfontkeyboard.SubtitleSegmenter
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineCanaryModelConfig
import com.k2fsa.sherpa.onnx.OfflineCohereTranscribeModelConfig
import com.k2fsa.sherpa.onnx.OfflineDolphinModelConfig
import com.k2fsa.sherpa.onnx.OfflineFireRedAsrCtcModelConfig
import com.k2fsa.sherpa.onnx.OfflineFireRedAsrModelConfig
import com.k2fsa.sherpa.onnx.OfflineFunAsrNanoModelConfig
import com.k2fsa.sherpa.onnx.OfflineMedAsrCtcModelConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineMoonshineModelConfig
import com.k2fsa.sherpa.onnx.OfflineNemoEncDecCtcModelConfig
import com.k2fsa.sherpa.onnx.OfflineOmnilingualAsrCtcModelConfig
import com.k2fsa.sherpa.onnx.OfflineParaformerModelConfig
import com.k2fsa.sherpa.onnx.OfflineQwen3AsrModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineSenseVoiceModelConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import com.k2fsa.sherpa.onnx.OfflineWenetCtcModelConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import com.k2fsa.sherpa.onnx.OfflineZipformerCtcModelConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineNeMoCtcModelConfig
import com.k2fsa.sherpa.onnx.OnlineParaformerModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineToneCtcModelConfig
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import com.k2fsa.sherpa.onnx.OnlineZipformer2CtcModelConfig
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

    fun tokens(root: File): String = File(root, "tokens.txt").let { if (it.isFile) it.absolutePath else "" }
}

/**
 * پل بین تشخیص‌گر زندهٔ برنامه و sherpa-onnx.
 *
 * این فایل خارج از پوشهٔ منبع اصلی است (src/sherpa) و فقط وقتی کتابخانهٔ sherpa-onnx همراه بیلد شود
 * (نگاه کنید به sherpa.gradle) کپی و کامپایل می‌شود. برنامه آن را با Class.forName صدا می‌زند، پس بدون آن هم بیلد می‌شود.
 *
 * نوع مدل از نام فایل‌های پوشه و نام پوشه تشخیص داده می‌شود (حدس است؛ اگر شناخته نشد خطای روشن می‌دهد).
 * مدل‌های که در نامشان «streaming» هست با تشخیص‌گر جریانی ([SherpaOnlineAsrBridge])، بقیه با تشخیص‌گر
 * دسته‌ای (همان منطق Whisper — برش در سکوت، تشخیص هر تکه) اجرا می‌شوند.
 *
 * خانواده‌های پشتیبانی‌شده (همه با همان کتابخانهٔ بومی داخل APK؛ هیچ حجمی اضافه نمی‌کنند):
 * Transducer/Zipformer، Paraformer، NeMo CTC و Parakeet، Whisper، Canary، Cohere، SenseVoice، Moonshine،
 * Qwen3-ASR، FunASR-Nano، Dolphin، FireRed (AED و CTC)، WeNet CTC، Zipformer CTC، Omnilingual، MedASR، TeleSpeech؛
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
            return if (SherpaFiles.hint(root, modelDir).contains("streaming")) {
                SherpaOnlineAsrBridge(modelDir, threads, persian, maxChars)
            } else {
                SherpaAsrBridge(modelDir, language, threads, persian, maxChars)
            }
        }

        private fun buildConfig(modelDir: String, language: String, threads: Int): OfflineRecognizerConfig {
            val root = SherpaFiles.locateRoot(File(modelDir))
            val hint = SherpaFiles.hint(root, modelDir)
            val lang = if (language == "auto") "" else language
            val mc = OfflineModelConfig(tokens = SherpaFiles.tokens(root), numThreads = threads)
            val enc = SherpaFiles.pick(root, "encoder")
            val dec = SherpaFiles.pick(root, "decoder")
            val join = SherpaFiles.pick(root, "joiner")
            val tokDir = File(root, "tokenizer")
            val fireRed = hint.contains("fire") && hint.contains("red")
            when {
                tokDir.isDirectory && SherpaFiles.pick(root, "conv_frontend").isNotEmpty() ->
                    mc.qwen3Asr = OfflineQwen3AsrModelConfig(
                        convFrontend = SherpaFiles.pick(root, "conv_frontend"), encoder = enc, decoder = dec, tokenizer = tokDir.absolutePath
                    )
                SherpaFiles.pick(root, "encoder_adaptor").isNotEmpty() -> {
                    // FunASR-Nano: مبدل صدا + LLM + embedding و پوشهٔ توکنایزر Qwen
                    val tk = root.listFiles()?.firstOrNull {
                        it.isDirectory && (it.name.lowercase().contains("qwen") || it.name.lowercase().contains("token"))
                    }
                    mc.tokens = ""
                    mc.funasrNano = OfflineFunAsrNanoModelConfig(
                        encoderAdaptor = SherpaFiles.pick(root, "encoder_adaptor"),
                        llm = SherpaFiles.pick(root, "llm"),
                        embedding = SherpaFiles.pick(root, "embedding"),
                        tokenizer = (tk ?: File(root, "Qwen3-0.6B")).absolutePath,
                        language = lang
                    )
                }
                SherpaFiles.pick(root, "encoder_model").isNotEmpty() && SherpaFiles.pick(root, "decoder_model_merged").isNotEmpty() ->
                    mc.moonshine = OfflineMoonshineModelConfig(
                        encoder = SherpaFiles.pick(root, "encoder_model"), mergedDecoder = SherpaFiles.pick(root, "decoder_model_merged")
                    )
                SherpaFiles.pick(root, "preprocess").isNotEmpty() ->
                    mc.moonshine = OfflineMoonshineModelConfig(
                        preprocessor = SherpaFiles.pick(root, "preprocess"), encoder = SherpaFiles.pick(root, "encode"),
                        uncachedDecoder = SherpaFiles.pick(root, "uncached_decode"), cachedDecoder = SherpaFiles.pick(root, "cached_decode")
                    )
                join.isNotEmpty() -> {
                    mc.transducer = OfflineTransducerModelConfig(encoder = enc, decoder = dec, joiner = join)
                    if (hint.contains("nemo") || hint.contains("parakeet") || hint.contains("tdt")) mc.modelType = "nemo_transducer"
                }
                hint.contains("canary") && enc.isNotEmpty() ->
                    mc.canary = OfflineCanaryModelConfig(
                        encoder = enc, decoder = dec, srcLang = lang.ifBlank { "en" }, tgtLang = lang.ifBlank { "en" }
                    )
                hint.contains("cohere") && enc.isNotEmpty() && dec.isNotEmpty() ->
                    mc.cohereTranscribe = OfflineCohereTranscribeModelConfig(encoder = enc, decoder = dec, language = lang)
                fireRed && enc.isNotEmpty() && dec.isNotEmpty() ->
                    mc.fireRedAsr = OfflineFireRedAsrModelConfig(encoder = enc, decoder = dec)
                enc.isNotEmpty() && dec.isNotEmpty() ->
                    mc.whisper = OfflineWhisperModelConfig(encoder = enc, decoder = dec, language = lang)
                else -> {
                    val m = SherpaFiles.pick(root, "model")
                    if (m.isEmpty()) {
                        throw IllegalStateException("نوع این مدل sherpa شناخته نشد (فایل مدل پیدا نشد). / Unknown sherpa model layout.")
                    }
                    when {
                        hint.contains("sense") -> mc.senseVoice = OfflineSenseVoiceModelConfig(model = m, language = lang)
                        hint.contains("paraformer") -> mc.paraformer = OfflineParaformerModelConfig(model = m)
                        hint.contains("dolphin") -> mc.dolphin = OfflineDolphinModelConfig(model = m)
                        hint.contains("telespeech") -> {
                            mc.teleSpeech = m
                            mc.modelType = "telespeech_ctc"
                        }
                        hint.contains("wenet") -> mc.wenetCtc = OfflineWenetCtcModelConfig(model = m)
                        hint.contains("omnilingual") -> mc.omnilingual = OfflineOmnilingualAsrCtcModelConfig(model = m)
                        hint.contains("medasr") -> mc.medasr = OfflineMedAsrCtcModelConfig(model = m)
                        fireRed -> mc.fireRedAsrCtc = OfflineFireRedAsrCtcModelConfig(model = m)
                        hint.contains("zipformer") -> mc.zipformerCtc = OfflineZipformerCtcModelConfig(model = m)
                        else -> mc.nemo = OfflineNemoEncDecCtcModelConfig(model = m)
                    }
                }
            }
            return OfflineRecognizerConfig(featConfig = FeatureConfig(sampleRate = 16000, featureDim = 80), modelConfig = mc)
        }
    }

    override var listener: LiveRecognizer.Listener? = null

    private val chunker = EnergyChunker()
    private val recognizer: OfflineRecognizer = OfflineRecognizer(config = buildConfig(modelDir, language, threads))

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
        val stream = recognizer.createStream()
        try {
            stream.acceptWaveform(floats, 16000)
            recognizer.decode(stream)
            val text = recognizer.getResult(stream).text.trim()
            if (text.isEmpty()) return
            val start = c.startSample.toDouble() / 16_000.0
            val end = start + c.pcm.size.toDouble() / 16_000.0
            val lines = SubtitleSegmenter.fromSegments(listOf(SubtitleSegmenter.Seg(start, end, text)), maxChars, persian)
            if (lines.isNotEmpty()) listener?.onFinal(lines)
        } finally {
            stream.release()
        }
    }

    override fun close() {
        try {
            recognizer.release()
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

    private val recognizer: OnlineRecognizer = OnlineRecognizer(config = buildConfig(modelDir, threads))
    private var stream: OnlineStream = recognizer.createStream()
    private var fed = 0L
    private var utterStart = -1.0
    private var lastText = ""
    private var lastEnd = 0.0

    private fun buildConfig(modelDir: String, threads: Int): OnlineRecognizerConfig {
        val root = SherpaFiles.locateRoot(File(modelDir))
        val hint = SherpaFiles.hint(root, modelDir)
        val mc = OnlineModelConfig(tokens = SherpaFiles.tokens(root), numThreads = threads)
        val enc = SherpaFiles.pick(root, "encoder")
        val dec = SherpaFiles.pick(root, "decoder")
        val join = SherpaFiles.pick(root, "joiner")
        when {
            join.isNotEmpty() -> mc.transducer = OnlineTransducerModelConfig(encoder = enc, decoder = dec, joiner = join)
            enc.isNotEmpty() && dec.isNotEmpty() -> mc.paraformer = OnlineParaformerModelConfig(encoder = enc, decoder = dec)
            else -> {
                val m = SherpaFiles.pick(root, "model")
                if (m.isEmpty()) throw IllegalStateException("نوع این مدل جریانی شناخته نشد. / Unknown streaming model layout.")
                when {
                    hint.contains("nemo") -> mc.neMoCtc = OnlineNeMoCtcModelConfig(model = m)
                    hint.contains("t-one") || hint.contains("t_one") || hint.contains("tone-ctc") ->
                        mc.toneCtc = OnlineToneCtcModelConfig(model = m)
                    else -> mc.zipformer2Ctc = OnlineZipformer2CtcModelConfig(model = m)
                }
            }
        }
        return OnlineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = 16000, featureDim = 80),
            modelConfig = mc,
            enableEndpoint = true
        )
    }

    override fun feed(pcm: ShortArray) {
        val floats = FloatArray(pcm.size) { pcm[it] / 32768f }
        stream.acceptWaveform(floats, 16000)
        fed += pcm.size
        while (recognizer.isReady(stream)) recognizer.decode(stream)
        val text = recognizer.getResult(stream).text.trim()
        val now = fed.toDouble() / 16_000.0
        if (text.isNotEmpty()) {
            if (utterStart < 0) utterStart = max(lastEnd, now - 0.6)
            if (text != lastText) {
                lastText = text
                listener?.onPartial(text)
            }
        }
        if (recognizer.isEndpoint(stream)) {
            finishUtterance(now)
            recognizer.reset(stream)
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
            stream.inputFinished()
            while (recognizer.isReady(stream)) recognizer.decode(stream)
            val t = recognizer.getResult(stream).text.trim()
            if (t.isNotEmpty()) lastText = t
            finishUtterance(fed.toDouble() / 16_000.0)
        }
        stream.release()
        stream = recognizer.createStream()
        fed = 0L
        utterStart = -1.0
        lastText = ""
        lastEnd = 0.0
    }

    override fun close() {
        try {
            stream.release()
            recognizer.release()
        } catch (_: Throwable) {
        }
    }
}
