package com.example.persianfontkeyboard.translate

import java.io.File

/** نتیجهٔ حذف نویز: نمونه‌ها (float، −۱ تا ۱) و نرخ نمونهٔ خروجی مدل. */
class DenoiseOut(val samples: FloatArray, val rate: Int)

/** مدل «فقط گفتار». پیاده‌سازی واقعی در src/sherpa (فقط وقتی موتور sherpa-onnx در بیلد باشد) است. */
interface SpeechDenoiser {
    fun run(samples: FloatArray, rate: Int): DenoiseOut
    fun release()
}

object SpeechDenoiserFactory {
    private const val BRIDGE = "com.example.persianfontkeyboard.translate.SherpaDenoiseBridge"

    /** آیا موتور sherpa-onnx با پشتیبانی حذف نویز در این بیلد هست؟ */
    fun available(): Boolean = try {
        Class.forName(BRIDGE)
        Class.forName("com.k2fsa.sherpa.onnx.OfflineSpeechDenoiser")
        true
    } catch (_: Throwable) {
        false
    }

    /** ساخت مدل؛ در صورت خطا IllegalStateException با پیام روشن. */
    fun create(model: File, kind: String, threads: Int): SpeechDenoiser {
        val cls = try {
            Class.forName(BRIDGE)
        } catch (_: Throwable) {
            throw IllegalStateException("sherpa-onnx (speech denoiser) is not in this build")
        }
        try {
            val m = cls.getMethod("create", String::class.java, String::class.java, Int::class.javaPrimitiveType)
            return m.invoke(null, model.absolutePath, kind, threads) as SpeechDenoiser
        } catch (ex: java.lang.reflect.InvocationTargetException) {
            throw IllegalStateException(ex.targetException?.message ?: ex.targetException?.javaClass?.simpleName ?: "denoiser", ex.targetException)
        }
    }
}
