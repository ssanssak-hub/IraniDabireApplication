package com.example.persianfontkeyboard.translate

import java.io.File

/** نتیجهٔ حذف نویز: نمونه‌ها (float، −۱ تا ۱) و نرخ نمونهٔ خروجی مدل. */
class DenoiseOut(val samples: FloatArray, val rate: Int)

/** مدل «فقط گفتار». پیاده‌سازی واقعی [SherpaDenoiseBridge] است (با بازتاب؛ به کلاس‌های sherpa-onnx بیلد نیاز دارد). */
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

    /** علت ناموجودبودن به زبان ساده (جزئیات فنی در [SherpaDiagnostics.report])؛ اگر [available] درست باشد null. */
    fun unavailableReason(): String? {
        val t = lastUnavailable ?: return null
        return SherpaDiagnostics.friendly(t)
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
        } catch (t: Throwable) {
            throw IllegalStateException(SherpaDiagnostics.friendly(t).ifBlank { "sherpa-onnx (speech denoiser) is not in this build" }, t)
        }
        try {
            val m = cls.getMethod("create", String::class.java, String::class.java, Int::class.javaPrimitiveType)
            return m.invoke(null, model.absolutePath, kind, threads) as SpeechDenoiser
        } catch (ex: java.lang.reflect.InvocationTargetException) {
            throw IllegalStateException(ex.targetException?.message ?: ex.targetException?.javaClass?.simpleName ?: "denoiser", ex.targetException)
        }
    }

    class TestResult(val ok: Boolean, val message: String)

    /**
     * آزمایش سریع یک مدل: مدل را بار می‌کند، یک ثانیه صدای ساختگی (سینوسی + نویز) را از آن می‌گذراند و زمان را می‌سنجد.
     * روی نخ پس‌زمینه صدا بزنید.
     */
    fun selfTest(model: File, kind: String, threads: Int = 2): TestResult {
        if (!available()) {
            return TestResult(false, unavailableReason() ?: "sherpa-onnx is not available")
        }
        var den: SpeechDenoiser? = null
        return try {
            val t0 = System.nanoTime()
            val d = create(model, kind, threads)
            den = d
            val loaded = (System.nanoTime() - t0) / 1_000_000L
            val rate = 16_000
            val rnd = java.util.Random(7)
            val x = FloatArray(rate) { i ->
                (0.15 * Math.sin(i * 2.0 * Math.PI * 220.0 / rate) + 0.03 * rnd.nextGaussian()).toFloat()
            }
            val t1 = System.nanoTime()
            val out = d.run(x, rate)
            val ran = (System.nanoTime() - t1) / 1_000_000L
            if (out.samples.isEmpty()) {
                TestResult(false, "empty output")
            } else {
                TestResult(true, "load ${loaded} ms · 1 s audio in ${ran} ms · out ${out.rate} Hz")
            }
        } catch (t: Throwable) {
            TestResult(false, SherpaDiagnostics.friendly(t).ifBlank { t.javaClass.simpleName })
        } finally {
            try {
                den?.release()
            } catch (_: Throwable) {
            }
        }
    }
}
