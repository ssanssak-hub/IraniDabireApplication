package com.example.persianfontkeyboard.stylus

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.vision.digitalink.DigitalInkRecognition
import com.google.mlkit.vision.digitalink.DigitalInkRecognitionModel
import com.google.mlkit.vision.digitalink.DigitalInkRecognitionModelIdentifier
import com.google.mlkit.vision.digitalink.DigitalInkRecognizer
import com.google.mlkit.vision.digitalink.DigitalInkRecognizerOptions
import com.google.mlkit.vision.digitalink.Ink
import com.google.mlkit.vision.digitalink.RecognitionContext
import com.google.mlkit.vision.digitalink.WritingArea

/**
 * تشخیص دست‌خط (فارسی، انگلیسی، عربی) با ML Kit Digital Ink.
 * مدل هر زبان (چند مگابایت) فقط بار اول دانلود می‌شود و بعد آفلاین کار می‌کند.
 */
class StylusRecognizer(val languageTag: String) {

    companion object {
        /** برچسب زبان‌های پشتیبانی‌شده در این صفحه. */
        const val FA = "fa"
        const val EN = "en-US"
        const val AR = "ar"
    }

    private var model: DigitalInkRecognitionModel? = null
    private var client: DigitalInkRecognizer? = null

    /**
     * مدل را آماده می‌کند: اگر دانلود نشده باشد [onDownloading] صدا زده و دانلود می‌شود.
     * همهٔ پاسخ‌ها روی ریسمان اصلی می‌آیند.
     */
    fun prepare(onDownloading: () -> Unit, onReady: () -> Unit, onError: (String) -> Unit) {
        val id = try {
            DigitalInkRecognitionModelIdentifier.fromLanguageTag(languageTag)
        } catch (e: Exception) {
            null
        }
        if (id == null) {
            onError("language")
            return
        }
        val m = DigitalInkRecognitionModel.builder(id).build()
        model = m
        val mgr = RemoteModelManager.getInstance()
        mgr.isModelDownloaded(m)
            .addOnSuccessListener { downloaded ->
                if (downloaded) {
                    if (safeCreateClient(m, onError)) onReady()
                } else {
                    onDownloading()
                    mgr.download(m, DownloadConditions.Builder().build())
                        .addOnSuccessListener {
                            if (safeCreateClient(m, onError)) onReady()
                        }
                        .addOnFailureListener { onError(it.message ?: "download") }
                }
            }
            .addOnFailureListener { onError(it.message ?: "check") }
    }

    /** ساخت کلاینت بدون اینکه خطا برنامه را ببندد؛ در صورت خطا onError صدا زده می‌شود. */
    private fun safeCreateClient(m: DigitalInkRecognitionModel, onError: (String) -> Unit): Boolean {
        return try {
            createClient(m)
            true
        } catch (e: Exception) {
            onError(e.message ?: "client")
            false
        }
    }

    private fun createClient(m: DigitalInkRecognitionModel) {
        client?.close()
        client = DigitalInkRecognition.getClient(DigitalInkRecognizerOptions.builder(m).build())
    }

    /** خط‌ها (نقطه‌ها با زمان) را می‌دهد و فهرست پیشنهادهای متن را برمی‌گرداند (بهترین اول). */
    fun recognize(
        strokes: List<List<InkPoint>>,
        pageW: Int,
        pageH: Int,
        onResult: (List<String>) -> Unit,
        onError: (String) -> Unit
    ) {
        val c = client
        if (c == null) {
            onError("not ready")
            return
        }
        try {
            val ink = Ink.builder()
            for (s in strokes) {
                if (s.isEmpty()) continue
                val sb = Ink.Stroke.builder()
                for (p in s) sb.addPoint(Ink.Point.create(p.x, p.y, p.t))
                ink.addStroke(sb.build())
            }
            // preContext اجباری است؛ بدون آن برنامه با IllegalStateException بسته می‌شد.
            val ctx = RecognitionContext.builder()
                .setPreContext("")
                .setWritingArea(WritingArea(pageW.toFloat(), pageH.toFloat()))
                .build()
            c.recognize(ink.build(), ctx)
                .addOnSuccessListener { r -> onResult(r.candidates.map { it.text }) }
                .addOnFailureListener { onError(it.message ?: "recognize") }
        } catch (e: Exception) {
            onError(e.message ?: "recognize")
        }
    }

    fun close() {
        client?.close()
        client = null
    }
}
