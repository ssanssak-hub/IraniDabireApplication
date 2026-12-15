package com.example.persianfontkeyboard.translate

/**
 * پل اتصال «جداسازی گفتار» (دوبلهٔ پیشرفته) به sherpa-onnx.
 * با بازتاب نوشته شده (نگاه کنید به [Sh]) تا با هر نسخهٔ sherpa-onnx کامپایل شود.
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

    private fun build(path: String, kind: String, threads: Int): Any {
        val m = Sh.make("OfflineSpeechDenoiserModelConfig", "numThreads" to threads.coerceIn(1, 4))
        if (kind == "dpdfnet") {
            Sh.set(m, "dpdfnet", Sh.make("OfflineSpeechDenoiserDpdfNetModelConfig", "model" to path))
        } else {
            Sh.set(m, "gtcrn", Sh.make("OfflineSpeechDenoiserGtcrnModelConfig", "model" to path))
        }
        val cfg = Sh.make("OfflineSpeechDenoiserConfig", "model" to m)
        return Sh.construct("OfflineSpeechDenoiser", cfg)
    }

    private class Impl(private val d: Any) : SpeechDenoiser {
        override fun run(samples: FloatArray, rate: Int): DenoiseOut {
            val r = Sh.call(d, "run", samples, rate)!!
            return DenoiseOut(Sh.get(r, "samples") as FloatArray, (Sh.get(r, "sampleRate") as Number).toInt())
        }

        override fun release() {
            try {
                Sh.call(d, "release")
            } catch (_: Throwable) {
            }
        }
    }
}
