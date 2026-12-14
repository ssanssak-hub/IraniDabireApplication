package com.example.persianfontkeyboard.glyphrender

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.Rect
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.example.persianfontkeyboard.dictionary.SmartTranslateEngine
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min

/** یک واژهٔ خوانده‌شده؛ [box] کادرش روی تصویر (اگر خواننده کادر بدهد). */
class ReadWord(val text: String, val box: Rect?)

/** متن خوانده‌شده از عکس: سطرها، و در هر سطر واژه‌ها. */
class ReadResult(
    val lines: List<List<ReadWord>>,
    val error: String? = null,
    /** تصویری که کادرها به آن اشاره می‌کنند (اگر تحلیل ردیف‌بندی آن را صاف کرده باشد همان صاف‌شده). */
    val image: Bitmap? = null,
    /** حدس آفلاین: برای هر واژه (به ترتیب خواندن) چند پیشنهاد از فرهنگ‌های کاربر؛ خالی = خواندن آفلاین نبوده. */
    val alts: Map<Int, List<PaOffline.Candidate>> = emptyMap()
) {
    val words: List<ReadWord> get() = lines.flatten()
    val text: String get() = lines.joinToString("\n") { l -> l.joinToString(" ") { it.text } }
    val isEmpty: Boolean get() = words.isEmpty()
}

/**
 * خواندن عکس برای دو خطِ عمومی «لاتین» و «فارسی/عربی» در بخش‌های عکس کتیبه و جستجو با عکس کتیبه.
 *  • لاتین: ML Kit روی گوشی (آفلاین)، با کادر هر واژه.
 *  • فارسی/عربی: روی گوشی تشخیص‌دهندهٔ این خط در برنامه نیست؛ تصویر را هوش مصنوعی می‌خواند (نیازمند منبع ترجمهٔ شامل هوش مصنوعی).
 */
object ScanTextReader {

    private const val MAX_DIM = 1600

    /** عکس را با چرخش EXIF و اندازهٔ مناسب می‌خواند؛ null = ناموفق. روی نخ پس‌زمینه صدا بزنید. */
    fun decode(ctx: Context, uri: Uri): Bitmap? = try {
        val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / sample > MAX_DIM * 2 || bounds.outHeight / sample > MAX_DIM * 2) sample *= 2
        var bmp = BitmapFactory.decodeByteArray(
            bytes, 0, bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 }
        ) ?: return null
        val rot = try {
            when (ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } catch (_: Exception) { 0f }
        if (rot != 0f) {
            val r = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(rot) }, true)
            if (r !== bmp) bmp.recycle()
            bmp = r
        }
        val m = max(bmp.width, bmp.height)
        if (m > MAX_DIM) {
            val s = MAX_DIM.toFloat() / m
            val sc = Bitmap.createScaledBitmap(bmp, (bmp.width * s).toInt().coerceAtLeast(1), (bmp.height * s).toInt().coerceAtLeast(1), true)
            if (sc !== bmp) bmp.recycle()
            bmp = sc
        }
        bmp
    } catch (_: Throwable) {
        null
    }

    /** لاتین با ML Kit. هر سطر فهرست واژه‌هایش با کادر است. */
    suspend fun readLatin(bmp: Bitmap): ReadResult = withContext(Dispatchers.Default) {
        val rec = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val text = rec.process(InputImage.fromBitmap(bmp, 0)).await()
            val lines = ArrayList<List<ReadWord>>()
            for (block in text.textBlocks) for (ln in block.lines) {
                val ws = ArrayList<ReadWord>()
                for (el in ln.elements) {
                    val t = el.text.trim()
                    if (t.isNotEmpty()) ws.add(ReadWord(t, el.boundingBox))
                }
                if (ws.isNotEmpty()) lines.add(ws)
            }
            ReadResult(lines)
        } catch (e: Throwable) {
            ReadResult(emptyList(), e.message ?: e.javaClass.simpleName)
        } finally {
            try { rec.close() } catch (_: Throwable) {}
        }
    }

    /** خواندن با هوش مصنوعی (برای فارسی/عربی)؛ کادر واژه‌ها را نمی‌دهد. */
    suspend fun readWithAi(ctx: Context, bmp: Bitmap, script: RenderScript): ReadResult {
        val jpeg = withContext(Dispatchers.Default) { toJpeg(bmp, 1280) }
        val oc = SmartTranslateEngine.readImageWithAi(ctx, jpeg, script.scriptTitle, "lang:" + script.id)
        var lines = oc.original.lines().map { l ->
            l.trim().split(Regex("\\s+")).filter { it.isNotBlank() }.map { ReadWord(it, null) }
        }.filter { it.isNotEmpty() }
        // ردیف‌بندی خودکار: اگر ساختار سطر/واژه با متن هوش مصنوعی یکی بود، کادر هر واژه را می‌گذاریم
        // (مقایسهٔ شکل واژه‌به‌واژه ممکن می‌شود)
        if (lines.isNotEmpty()) {
            val lay = withContext(Dispatchers.Default) { ScanLayout.analyze(bmp, deskew = false) }
            if (lay != null && lay.lines.size == lines.size && lay.lines.indices.all { lay.lines[it].size == lines[it].size }) {
                lines = lines.mapIndexed { i, ln ->
                    val boxes = if (script.rtl) lay.lines[i].reversed() else lay.lines[i]
                    ln.mapIndexed { j, w -> ReadWord(w.text, boxes[j]) }
                }
            }
        }
        return ReadResult(lines, if (lines.isEmpty()) oc.aiError else null)
    }

    /**
     * حدس آفلاین (بدون هوش مصنوعی) برای فارسی/عربی: عکس صاف و ردیف‌بندی می‌شود و هر واژه با واژه‌های
     * فرهنگ‌های کاربر مقایسه می‌شود ([PaOffline]). حداکثر ۱۲ واژه؛ بقیه «؟» می‌مانند.
     */
    suspend fun readOffline(ctx: Context, bmp: Bitmap, script: RenderScript, onProgress: ((Int) -> Unit)? = null): ReadResult {
        val lay = withContext(Dispatchers.Default) { ScanLayout.analyze(bmp, deskew = true) }
            ?: return ReadResult(emptyList(), "no text layout found")
        val img = lay.image
        val lines = ArrayList<List<ReadWord>>()
        val alts = HashMap<Int, List<PaOffline.Candidate>>()
        var flat = 0
        val total = max(1, min(lay.wordCount, 12))
        for (ln in lay.lines) {
            val ordered = if (script.rtl) ln.reversed() else ln
            val ws = ArrayList<ReadWord>()
            for (box in ordered) {
                var cands: List<PaOffline.Candidate> = emptyList()
                if (flat < 12) {
                    val crop = crop(img, box, 0.08f)
                    if (crop != null) cands = PaOffline.recognize(ctx, crop, budgetMs = 2500L)
                    onProgress?.invoke(100 * (flat + 1) / total)
                }
                alts[flat] = cands
                ws.add(ReadWord(cands.firstOrNull()?.text ?: "؟", box))
                flat++
            }
            lines.add(ws)
        }
        return ReadResult(lines, null, img, alts)
    }

    fun toJpeg(bmp: Bitmap, maxDim: Int): ByteArray {
        var b = bmp
        val m = max(b.width, b.height)
        if (m > maxDim) {
            val s = maxDim / m.toFloat()
            b = Bitmap.createScaledBitmap(b, (b.width * s).toInt().coerceAtLeast(1), (b.height * s).toInt().coerceAtLeast(1), true)
        }
        val bos = ByteArrayOutputStream()
        b.compress(Bitmap.CompressFormat.JPEG, 82, bos)
        return bos.toByteArray()
    }

    /** برش یک کادر با کمی حاشیه؛ null = برش ممکن نبود. */
    fun crop(bmp: Bitmap, box: Rect?, padFrac: Float = 0.12f): Bitmap? {
        if (box == null || box.width() < 4 || box.height() < 4) return null
        val px = (box.width() * padFrac).toInt()
        val py = (box.height() * padFrac).toInt()
        val l = max(0, box.left - px)
        val t = max(0, box.top - py)
        val r = min(bmp.width, box.right + px)
        val b = min(bmp.height, box.bottom + py)
        if (r - l < 4 || b - t < 4) return null
        return try { Bitmap.createBitmap(bmp, l, t, r - l, b - t) } catch (_: Throwable) { null }
    }
}
