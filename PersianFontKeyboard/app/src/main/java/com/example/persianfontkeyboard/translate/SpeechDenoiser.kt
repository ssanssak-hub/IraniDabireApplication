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
    private const val DENOISER = "com.k2fsa.sherpa.onnx.OfflineSpeechDenoiser"
    private const val DPDFNET_CONFIG = "com.k2fsa.sherpa.onnx.OfflineSpeechDenoiserDpdfNetModelConfig"

    /** آخرین خطای [available] (برای نمایش علت واقعی به‌جای پیام کلی). */
    @Volatile private var lastUnavailable: Throwable? = null

    /**
     * آیا موتور sherpa-onnx با پشتیبانی حذف نویز در این بیلد هست؟
     * توجه: Class.forName کلاس را مقداردهی هم می‌کند؛ پس اگر کتابخانهٔ بومی (libsherpa-onnx-jni.so)
     * برای معماری گوشی نباشد یا بار نشود، اینجا UnsatisfiedLinkError می‌گیریم و false برمی‌گردد.
     */
    fun available(): Boolean = try {
        Class.forName(BRIDGE)
        Class.forName(DENOISER)
        lastUnavailable = null
        true
    } catch (t: Throwable) {
        lastUnavailable = t
        false
    }

    /** علت کوتاه ناموجودبودن (نام خطا + پیام)؛ اگر [available] درست باشد null. */
    fun unavailableReason(): String? {
        val t = lastUnavailable ?: return null
        val msg = t.message?.take(160)
        return t.javaClass.simpleName + (if (msg.isNullOrBlank()) "" else ": $msg")
    }

    /** آیا نسخهٔ sherpa-onnx همراه برنامه مدل‌های DPDFNet را هم می‌شناسد (نسخه‌های قدیمی فقط GTCRN دارند)؟ */
    fun dpdfnetSupported(): Boolean = try {
        Class.forName(DPDFNET_CONFIG)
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
