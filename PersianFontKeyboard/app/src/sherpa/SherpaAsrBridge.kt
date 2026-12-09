package com.example.persianfontkeyboard.translate

import com.example.persianfontkeyboard.SubtitleSegmenter
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineCanaryModelConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineMoonshineModelConfig
import com.k2fsa.sherpa.onnx.OfflineNemoEncDecCtcModelConfig
import com.k2fsa.sherpa.onnx.OfflineParaformerModelConfig
import com.k2fsa.sherpa.onnx.OfflineQwen3AsrModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineSenseVoiceModelConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import java.io.File

/**
 * پل بین تشخیص‌گر زندهٔ برنامه و sherpa-onnx (مدل‌های «دسته‌ای»: همان منطق Whisper — برش در سکوت، تشخیص هر تکه).
 *
 * این فایل خارج از پوشهٔ منبع اصلی است (src/sherpa) و فقط وقتی کتابخانهٔ sherpa-onnx همراه بیلد شود
 * (نگاه کنید به sherpa.gradle) کپی و کامپایل می‌شود. برنامه آن را با Class.forName صدا می‌زند، پس بدون آن هم بیلد می‌شود.
 *
 * نوع مدل از نام فایل‌های پوشه و نام پوشه تشخیص داده می‌شود (حدس است؛ اگر شناخته نشد خطای روشن می‌دهد).
 * مدل‌های «جریانی/streaming» فعلاً پشتیبانی نمی‌شوند.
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
        fun create(modelDir: String, language: String, threads: Int, persian: Boolean, maxChars: Int): LiveRecognizer =
            SherpaAsrBridge(modelDir, language, threads, persian, maxChars)

        private fun hasMarker(d: File) = File(d, "tokens.txt").isFile || File(d, "tokenizer").isDirectory

        private fun locateRoot(dir: File, depth: Int = 0): File {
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
        private fun pick(root: File, prefix: String): String {
            val c = root.listFiles()?.filter {
                it.isFile && it.name.startsWith(prefix) && (it.name.endsWith(".onnx") || it.name.endsWith(".ort"))
            } ?: return ""
            val best = c.firstOrNull { it.name.contains(".int8.") } ?: c.minByOrNull { it.name.length }
            return best?.absolutePath ?: ""
        }

        private fun buildConfig(modelDir: String, language: String, threads: Int): OfflineRecognizerConfig {
            val root = locateRoot(File(modelDir))
            val hint = (root.name + " " + File(modelDir).name).lowercase()
            if (hint.contains("streaming")) {
                throw IllegalStateException("مدل‌های جریانی (streaming) هنوز پشتیبانی نمی‌شوند — یک مدل دسته‌ای (offline) انتخاب کنید. / Streaming models aren't supported yet — choose an offline model.")
            }
            val tokens = File(root, "tokens.txt")
            val lang = if (language == "auto") "" else language
            val mc = OfflineModelConfig(tokens = if (tokens.isFile) tokens.absolutePath else "", numThreads = threads)
            val enc = pick(root, "encoder")
            val dec = pick(root, "decoder")
            val join = pick(root, "joiner")
            val tokDir = File(root, "tokenizer")
            when {
                tokDir.isDirectory && pick(root, "conv_frontend").isNotEmpty() ->
                    mc.qwen3Asr = OfflineQwen3AsrModelConfig(
                        convFrontend = pick(root, "conv_frontend"), encoder = enc, decoder = dec, tokenizer = tokDir.absolutePath
                    )
                pick(root, "encoder_model").isNotEmpty() && pick(root, "decoder_model_merged").isNotEmpty() ->
                    mc.moonshine = OfflineMoonshineModelConfig(
                        encoder = pick(root, "encoder_model"), mergedDecoder = pick(root, "decoder_model_merged")
                    )
                pick(root, "preprocess").isNotEmpty() ->
                    mc.moonshine = OfflineMoonshineModelConfig(
                        preprocessor = pick(root, "preprocess"), encoder = pick(root, "encode"),
                        uncachedDecoder = pick(root, "uncached_decode"), cachedDecoder = pick(root, "cached_decode")
                    )
                join.isNotEmpty() -> {
                    mc.transducer = OfflineTransducerModelConfig(encoder = enc, decoder = dec, joiner = join)
                    if (hint.contains("nemo") || hint.contains("parakeet") || hint.contains("tdt")) mc.modelType = "nemo_transducer"
                }
                hint.contains("canary") && enc.isNotEmpty() ->
                    mc.canary = OfflineCanaryModelConfig(
                        encoder = enc, decoder = dec, srcLang = lang.ifBlank { "en" }, tgtLang = lang.ifBlank { "en" }
                    )
                enc.isNotEmpty() && dec.isNotEmpty() ->
                    mc.whisper = OfflineWhisperModelConfig(encoder = enc, decoder = dec, language = lang)
                else -> {
                    val m = pick(root, "model")
                    if (m.isEmpty()) {
                        throw IllegalStateException("نوع این مدل sherpa شناخته نشد (فایل مدل پیدا نشد). / Unknown sherpa model layout.")
                    }
                    when {
                        hint.contains("sense") -> mc.senseVoice = OfflineSenseVoiceModelConfig(model = m, language = lang)
                        hint.contains("paraformer") -> mc.paraformer = OfflineParaformerModelConfig(model = m)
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
