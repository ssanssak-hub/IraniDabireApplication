package com.example.persianfontkeyboard.translate

import com.k2fsa.sherpa.onnx.OfflineSpeechDenoiser
import com.k2fsa.sherpa.onnx.OfflineSpeechDenoiserConfig
import com.k2fsa.sherpa.onnx.OfflineSpeechDenoiserDpdfNetModelConfig
import com.k2fsa.sherpa.onnx.OfflineSpeechDenoiserGtcrnModelConfig
import com.k2fsa.sherpa.onnx.OfflineSpeechDenoiserModelConfig

/**
 * پل اتصال «جداسازی گفتار» (دوبلهٔ پیشرفته) به sherpa-onnx.
 * مثل SherpaAsrBridge فقط وقتی کتابخانهٔ sherpa همراه بیلد باشد کامپایل می‌شود و برنامه آن را با Class.forName صدا می‌زند.
 */
object SherpaDenoiseBridge {

    @JvmStatic
    fun create(modelPath: String, kind: String, threads: Int): SpeechDenoiser {
        // نوع حدس‌زده‌شده از نام فایل اول امتحان می‌شود؛ اگر نشد نوع دیگر
        val order = if (kind == "gtcrn") listOf("gtcrn", "dpdfnet") else listOf("dpdfnet", "gtcrn")
        var last: Throwable? = null
        for (k in order) {
            try {
                return Impl(build(modelPath, k, threads))
            } catch (t: Throwable) {
                last = t
            }
        }
        throw IllegalStateException(last?.message ?: "could not load the separation model", last)
    }

    private fun build(path: String, kind: String, threads: Int): OfflineSpeechDenoiser {
        val m = OfflineSpeechDenoiserModelConfig(numThreads = threads.coerceIn(1, 4))
        if (kind == "dpdfnet") {
            m.dpdfnet = OfflineSpeechDenoiserDpdfNetModelConfig(model = path)
        } else {
            m.gtcrn = OfflineSpeechDenoiserGtcrnModelConfig(model = path)
        }
        return OfflineSpeechDenoiser(config = OfflineSpeechDenoiserConfig(model = m))
    }

    private class Impl(private val d: OfflineSpeechDenoiser) : SpeechDenoiser {
        override fun run(samples: FloatArray, rate: Int): DenoiseOut {
            val r = d.run(samples, rate)
            return DenoiseOut(r.samples, r.sampleRate)
        }

        override fun release() {
            try {
                d.release()
            } catch (_: Throwable) {
            }
        }
    }
}
