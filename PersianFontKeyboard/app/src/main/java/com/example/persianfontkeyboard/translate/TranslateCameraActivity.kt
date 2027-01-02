package com.example.persianfontkeyboard.translate

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.media.ExifInterface
import android.net.Uri
import android.os.Bundle
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.dictionary.BaseDictActivity
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File

/**
 * ترجمهٔ عکس و دوربین با OCR: عکس گرفته یا انتخاب می‌شود، متن آن (خط لاتین) خوانده، بلوک‌به‌بلوک ترجمه و
 * روی خود عکس نوشته می‌شود. با لمس عکس، بین نسخهٔ اصلی و ترجمه‌شده جابه‌جا شوید.
 */
class TranslateCameraActivity : BaseDictActivity() {

    private val codes = TranslateLangs.targetCodes()
    private lateinit var spTo: Spinner
    private lateinit var image: ImageView
    private lateinit var status: android.widget.TextView
    private lateinit var progress: ProgressBar
    private lateinit var out: android.widget.TextView
    private var original: Bitmap? = null
    private var overlay: Bitmap? = null
    private var showingOverlay = false
    private var job: Job? = null
    private var captureUri: Uri? = null
    private var fullText = ""

    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    private val pickImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) run(uri) }
    private val takePhoto = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) captureUri?.let { run(it) } }
    private val camPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) launchCapture() else toast(AppLang.t("برای گرفتن عکس اجازهٔ دوربین لازم است؛ می‌توانید از گالری انتخاب کنید.", "Camera permission is needed to take a photo; you can choose from the gallery."))
    }

    override fun screenTitle(): String = AppLang.t("ترجمهٔ عکس و دوربین", "Photo and camera translation")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(24))
        }
        val sv = ScrollView(this)
        sv.addView(content, -1, -2)
        root.addView(sv, LinearLayout.LayoutParams(-1, 0, 1f))

        content.addView(label(AppLang.t("متن روی عکس (کتاب، تابلو، منو …) خوانده و به زبان دلخواه ترجمه می‌شود. خط‌های لاتین (اروپایی) پشتیبانی می‌شوند.", "Text in a photo (book, sign, menu …) is read and translated. Latin (European) scripts are supported."), 12f, secondary = true))
        spTo = spinner(codes.map { TranslateLangs.nameOf(it) })
        spTo.setSelection(codes.indexOf(TranslateSettings.toFor(this, "camera")).coerceAtLeast(0))
        content.addView(label(AppLang.t("ترجمه به", "Translate to"), 11.5f, secondary = true), lp(8))
        content.addView(spTo, lp(2))

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(button(AppLang.t("📷 گرفتن عکس", "📷 Take photo")) { captureClicked() }, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(button(AppLang.t("🖼 انتخاب عکس", "🖼 Choose photo")) { pickImage.launch("image/*") }, LinearLayout.LayoutParams(0, -2, 1f))
        content.addView(row, lp(8))

        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { visibility = View.GONE }
        content.addView(progress, LinearLayout.LayoutParams(-1, dp(8)))
        status = label("", 12f, secondary = true)
        content.addView(status, lp(4))

        image = ImageView(this).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            visibility = View.GONE
            setOnClickListener { toggle() }
        }
        content.addView(image, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        content.addView(label(AppLang.t("با لمس عکس، بین اصل و ترجمه جابه‌جا شوید.", "Tap the image to switch between original and translation."), 11f, secondary = true), lp(2))

        out = label("", 14f).apply { setTextIsSelectable(true) }
        content.addView(out, lp(10))
        content.addView(button(AppLang.t("📋 کپی متن ترجمه‌شده", "📋 Copy the translated text"), filled = false) {
            if (fullText.isNotBlank()) {
                (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("ocr", fullText))
                toast(AppLang.t("کپی شد.", "Copied."))
            }
        }, lp(6))
    }

    override fun onDestroy() {
        job?.cancel()
        super.onDestroy()
    }

    private fun toggle() {
        val o = original ?: return
        val v = overlay ?: return
        showingOverlay = !showingOverlay
        image.setImageBitmap(if (showingOverlay) v else o)
    }

    private fun captureClicked() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) launchCapture()
        else camPerm.launch(Manifest.permission.CAMERA)
    }

    private fun launchCapture() {
        try {
            val f = File(cacheDir, "translate_capture.jpg")
            if (!f.exists()) f.createNewFile()
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", f)
            captureUri = uri
            takePhoto.launch(uri)
        } catch (_: Exception) {
            toast(AppLang.t("دوربین باز نشد؛ عکس را از گالری انتخاب کنید.", "The camera didn't open; choose a photo from the gallery."))
        }
    }

    private fun loadBitmap(uri: Uri): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 2200) sample *= 2
        val bmp = contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        val rot = try {
            contentResolver.openInputStream(uri)?.use { s ->
                when (ExifInterface(s).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
        } catch (_: Exception) {
            0f
        }
        return if (rot == 0f) bmp else Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(rot) }, true)
    }

    private fun run(uri: Uri) {
        job?.cancel()
        val to = codes[spTo.selectedItemPosition.coerceIn(0, codes.size - 1)]
        progress.visibility = View.VISIBLE
        progress.isIndeterminate = true
        status.text = AppLang.t("در حال خواندن متن عکس…", "Reading the text in the photo…")
        out.text = ""
        job = lifecycleScope.launch {
            try {
                val bmp = withContext(Dispatchers.IO) { loadBitmap(uri) }
                if (bmp == null) {
                    status.text = AppLang.t("عکس باز نشد.", "The photo couldn't be opened.")
                    return@launch
                }
                original = bmp
                image.visibility = View.VISIBLE
                image.setImageBitmap(bmp)
                val text = recognizer.process(InputImage.fromBitmap(bmp, 0)).await()
                val blocks = text.textBlocks.filter { it.text.isNotBlank() && it.boundingBox != null }
                if (blocks.isEmpty()) {
                    status.text = AppLang.t("متنی در عکس پیدا نشد (فقط خط لاتین خوانده می‌شود).", "No text found in the photo (only Latin script is read).")
                    return@launch
                }
                progress.isIndeterminate = false
                progress.max = blocks.size
                progress.progress = 0
                val gate = Semaphore(3)
                var done = 0
                var error: String? = null
                val from = TranslateSettings.from(this@TranslateCameraActivity)
                val results = blocks.map { b ->
                    async {
                        gate.withPermit {
                            val src = b.text.replace('\n', ' ')
                            val r = try {
                                TranslateEngine.translate(this@TranslateCameraActivity, src, from, to).text
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (e: Throwable) {
                                error = (e as? TranslateEngine.Failure)?.details?.firstOrNull() ?: e.message
                                ""
                            }
                            done++
                            progress.progress = done
                            status.text = AppLang.t("ترجمهٔ بلوک‌ها: $done از ${blocks.size}", "Translating blocks: $done of ${blocks.size}")
                            r
                        }
                    }
                }.awaitAll()
                val rtl = TranslateLangs.isRtl(to)
                val ov = withContext(Dispatchers.Default) { drawOverlay(bmp, blocks.map { it.boundingBox!! }, results, rtl) }
                overlay = ov
                showingOverlay = true
                image.setImageBitmap(ov)
                fullText = results.filter { it.isNotBlank() }.joinToString("\n\n")
                out.text = fullText
                status.text = AppLang.t("آماده: ${results.count { it.isNotBlank() }} بلوک ترجمه شد.", "Done: ${results.count { it.isNotBlank() }} blocks translated.") +
                    // بلوک‌های ناموفق بی‌صدا نمانند
                    (if (results.any { it.isBlank() }) "\n" + error.orEmpty() else "")
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Throwable) {
                status.text = e.message ?: e.javaClass.simpleName
            } finally {
                progress.visibility = View.GONE
            }
        }
    }

    private fun drawOverlay(src: Bitmap, rects: List<Rect>, texts: List<String>, rtl: Boolean): Bitmap {
        val bmp = src.copy(Bitmap.Config.ARGB_8888, true)
        val c = Canvas(bmp)
        val bg = Paint().apply { color = Color.argb(225, 255, 255, 255); style = Paint.Style.FILL }
        for ((i, r) in rects.withIndex()) {
            val t = texts[i]
            if (t.isBlank()) continue
            c.drawRect(r, bg)
            val w = maxOf(r.width(), 60)
            var size = minOf(r.height().toFloat(), 64f).coerceAtLeast(12f)
            val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
            var layout: StaticLayout
            while (true) {
                tp.textSize = size
                layout = StaticLayout.Builder.obtain(t, 0, t.length, tp, w)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setTextDirection(if (rtl) android.text.TextDirectionHeuristics.RTL else android.text.TextDirectionHeuristics.FIRSTSTRONG_LTR)
                    .build()
                if (layout.height <= r.height() || size <= 10f) break
                size -= 2f
            }
            c.save()
            c.translate(r.left.toFloat(), r.top.toFloat())
            c.clipRect(0, 0, w, maxOf(r.height(), layout.height))
            layout.draw(c)
            c.restore()
        }
        return bmp
    }
}
