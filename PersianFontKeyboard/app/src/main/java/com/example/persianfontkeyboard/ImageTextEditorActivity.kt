package com.example.persianfontkeyboard

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.SeekBar
import android.widget.Toast
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.content.Context
import android.view.inputmethod.InputMethodManager
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.graphics.Matrix

/**
 * کاربر یک عکس از گوشی انتخاب می‌کند و با فونتی که از منوی «انتخاب فونت»
 * برگزیده، روی آن متن می‌نویسد. نتیجه به‌عنوان یک عکس PNG ذخیره می‌شود
 * (در همان پوشه‌ای که خروجی‌های «ذخیره عکس» ذخیره می‌شوند، پس در
 * «عکس‌های ذخیره‌شده» هم قابل مشاهده است).
 */
class ImageTextEditorActivity : AppCompatActivity() {

    private lateinit var overlayView: ImageOverlayView
    private var hasImage = false
    private var textTypeface: Typeface = Typeface.DEFAULT
    private var currentTextColor: Int = Color.WHITE
    private var currentImageUri: Uri? = null

    /** -1: نه قالب؛ ۰..n: شماره‌ی قالب آماده؛ STICKER_MODE: بوم شفاف استیکر. */
    private var baseKind: Int = NO_BASE

    companion object {
        private const val NO_BASE = -1
        private const val STICKER_MODE = -2
        private const val STICKER_SIZE = 512
    }

    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            currentImageUri = uri
            baseKind = NO_BASE
            overlayView.setShowChecker(false)
            loadImage(uri)
        } else if (!hasImage) {
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_image_editor)

        overlayView = findViewById(R.id.overlayView)

        val fontFile = FontManager.getSelectedFontFile(this)
        textTypeface = try {
            Typeface.createFromAsset(assets, "fonts/$fontFile")
        } catch (e: Exception) {
            Typeface.DEFAULT
        }
        overlayView.setTypefaceForText(textTypeface)
        currentTextColor = savedInstanceState?.getInt("text_color", Color.WHITE) ?: Color.WHITE
        overlayView.setTextColor(currentTextColor)
        overlayView.restoreState(savedInstanceState)
        currentImageUri = savedInstanceState?.getString("image_uri")?.let(Uri::parse)
        if (currentImageUri != null) {
            loadImage(currentImageUri!!)
        }
        baseKind = savedInstanceState?.getInt("base_kind", NO_BASE) ?: NO_BASE
        if (baseKind != NO_BASE) restoreBase()

        findViewById<ImageButton>(R.id.btnBackEditor).setOnClickListener { finish() }

        findViewById<Button>(R.id.btnPickImage).setOnClickListener {
            pickImageLauncher.launch("image/*")
        }

        findViewById<Button>(R.id.btnAddText).setOnClickListener { showTextInputDialog() }

        findViewById<Button>(R.id.btnTemplates).setOnClickListener { showTemplatePicker() }
        findViewById<Button>(R.id.btnTransparentSticker).setOnClickListener { startTransparentSticker() }

        val sizeBar = findViewById<SeekBar>(R.id.seekTextSize)
        savedInstanceState?.getInt("text_size", 32)?.let { sizeBar.progress = it.coerceIn(sizeBar.min, sizeBar.max) }
        sizeBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, progress: Int, fromUser: Boolean) {
                overlayView.setTextSizeSp(progress.coerceAtLeast(10).toFloat())
            }
            override fun onStartTrackingTouch(sb: SeekBar) {}
            override fun onStopTrackingTouch(sb: SeekBar) {}
        })
        if (savedInstanceState != null) {
            // مقدار نوار در شروع، بدون صدا زدن listener گذاشته شد؛ اندازه‌ی واقعی متن را هم هماهنگ می‌کنیم
            overlayView.setTextSizeSp(sizeBar.progress.coerceAtLeast(10).toFloat())
        }

        setupColorSwatches()

        findViewById<Button>(R.id.btnSaveImage).setOnClickListener { saveImage() }

        // در اولین باز شدن صفحه انتخاب‌گر عکس نمایش داده می‌شود؛ بعد از rotation همان عکس بازسازی می‌شود.
        if (currentImageUri == null && baseKind == NO_BASE && savedInstanceState == null) pickImageLauncher.launch("image/*")
    }

    private fun setupColorSwatches() {
        val swatches = listOf(
            R.id.colorWhite to Color.WHITE,
            R.id.colorBlack to Color.BLACK,
            R.id.colorRed to Color.parseColor("#E53935"),
            R.id.colorGold to Color.parseColor("#D4AF37"),
            R.id.colorBlue to Color.parseColor("#1565C0")
        )
        for ((viewId, color) in swatches) {
            findViewById<View>(viewId).setOnClickListener {
                currentTextColor = color
                overlayView.setTextColor(color)
            }
        }
    }

    private fun loadImage(uri: Uri) {
        val bmp = loadScaledBitmap(uri)
        if (bmp == null) {
            Toast.makeText(this, "بارگذاری عکس ناموفق بود", Toast.LENGTH_SHORT).show()
            return
        }
        hasImage = true
        overlayView.setImage(bmp)
    }

    /** برای جلوگیری از کمبود حافظه، عکس در اندازه‌ی معقول (حداکثر ۱۶۰۰ پیکسل) خوانده می‌شود */
    private fun loadScaledBitmap(uri: Uri, maxDim: Int = 1600): Bitmap? {
        return try {
            val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, boundsOptions) }
            if (boundsOptions.outWidth <= 0 || boundsOptions.outHeight <= 0) return null

            var sample = 1
            while (boundsOptions.outWidth / sample > maxDim || boundsOptions.outHeight / sample > maxDim) {
                sample *= 2
            }

            val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 }
            val decoded = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOptions) } ?: return null
            normalizeExifOrientation(uri, decoded)
        } catch (e: Exception) {
            null
        }
    }

    private fun normalizeExifOrientation(uri: Uri, bitmap: Bitmap): Bitmap {
        val orientation = try {
            contentResolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.setRotate(90f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.setRotate(-90f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
            else -> return bitmap
        }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) bitmap.recycle()
        return rotated
    }

    private fun showTextInputDialog() {
        val input = EditText(this).apply {
            hint = "متن مورد نظر را بنویسید..."
            setText(overlayView.getCurrentText())
            minLines = 2
            maxLines = 5
            gravity = Gravity.TOP or Gravity.END
            textDirection = View.TEXT_DIRECTION_RTL
            typeface = textTypeface
            textSize = 20f
            showSoftInputOnFocus = false
        }

        val keyboard = CustomKeyboardView(this).apply {
            setFontTypeface(textTypeface)
            setCharacterTextColor(currentTextColor)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                resources.displayMetrics.heightPixels.coerceAtMost(360).let { (it * 0.34f).toInt().coerceAtLeast(180) }
            )
        }
        val keyboardInfo = TextView(this).apply {
            text = "کیبورد اختصاصی اپلیکیشن"
            textSize = 12f
            setPadding(0, 8, 0, 8)
        }
        val keyboardScroll = ScrollView(this).apply {
            isFillViewport = true
            addView(keyboard)
        }
        val keyboardContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            addView(keyboardInfo)
            addView(keyboardScroll)
        }
        val toggleKeyboard = Button(this).apply {
            text = "استفاده از کیبورد اپلیکیشن"
            setOnClickListener {
                val show = keyboardContainer.visibility != View.VISIBLE
                keyboardContainer.visibility = if (show) View.VISIBLE else View.GONE
                text = if (show) "بستن کیبورد اپلیکیشن" else "استفاده از کیبورد اپلیکیشن"
                input.showSoftInputOnFocus = !show
                if (show) {
                    (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                        .hideSoftInputFromWindow(input.windowToken, 0)
                    input.requestFocus()
                }
            }
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 8, 24, 4)
            addView(input, LinearLayout.LayoutParams(-1, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(toggleKeyboard)
            addView(keyboardContainer, LinearLayout.LayoutParams(-1, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        keyboard.setOnTouchListener { _, _ -> false }
        val fontFile = FontManager.getSelectedFontFile(this)
        Thread {
            val scripts = try {
                val bytes = assets.open("fonts/${fontFile ?: "irani_dAbirI.ttf"}").use { it.readBytes() }
                UnicodeScripts.buildScripts(FontUnicodeReader.getSupportedCodePoints(bytes))
            } catch (_: Exception) { emptyList() }
            runOnUiThread {
                keyboard.setScripts(scripts)
                keyboard.listener = object : CustomKeyboardView.KeyboardListener {
                    override fun onCharacter(text: String) {
                        val start = input.selectionStart.coerceAtLeast(0)
                        val end = input.selectionEnd.coerceAtLeast(0)
                        val left = minOf(start, end)
                        input.text.replace(left, maxOf(start, end), text)
                        input.setSelection((left + text.length).coerceAtMost(input.length()))
                    }
                    override fun onBackspace() {
                        val start = input.selectionStart.coerceAtLeast(0)
                        val end = input.selectionEnd.coerceAtLeast(0)
                        if (start != end) input.text.delete(minOf(start, end), maxOf(start, end))
                        else if (start > 0) {
                            // پهلوی کتابی (بخش PUA) با RLO/PDF درج می‌شود؛ هر سه نویسه با هم حذف شوند
                            val book = BookPahlavi.deleteStart(input.text, start)
                            val prev = if (book >= 0) book else Character.offsetByCodePoints(input.text, start, -1)
                            input.text.delete(prev, start)
                        }
                    }
                    override fun onEnter() {
                        input.text.insert(input.selectionStart.coerceAtLeast(0), "\n")
                    }
                    override fun onScriptChanged(scriptName: String, scriptIndex: Int, totalScripts: Int) {
                        keyboardInfo.text = "کیبورد اختصاصی اپلیکیشن — خط: $scriptName (${scriptIndex + 1}/$totalScripts)"
                    }
                }
            }
        }.start()

        val dialog = AlertDialog.Builder(this)
            .setTitle("متن روی عکس")
            .setView(ScrollView(this).apply { addView(content) })
            .setPositiveButton("تایید") { _, _ -> overlayView.setText(input.text.toString()) }
            .setNegativeButton("انصراف", null)
            .create()
        dialog.show()
        dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.92f).toInt(),
            (resources.displayMetrics.heightPixels * 0.82f).toInt()
        )
    }

    // ---------------------------------------------------------------------------------
    // قالب‌های آماده و استیکر شفاف
    // ---------------------------------------------------------------------------------

    private fun showTemplatePicker() {
        val templates = ImageTemplates.all
        AlertDialog.Builder(this)
            .setTitle("قالب آماده")
            .setItems(templates.map { it.title }.toTypedArray()) { _, which ->
                applyTemplate(which)
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun applyTemplate(index: Int) {
        val template = ImageTemplates.all.getOrNull(index) ?: return
        baseKind = index
        currentImageUri = null
        hasImage = true
        overlayView.setShowChecker(false)
        overlayView.setImage(ImageTemplates.render(template))
        overlayView.setTextRelPosition(0.5f, template.textRelY)
        overlayView.setText(template.defaultText)

        currentTextColor = template.textColor
        overlayView.setTextColor(template.textColor)

        val sizeBar = findViewById<SeekBar>(R.id.seekTextSize)
        sizeBar.progress = template.textSizeSp.coerceIn(sizeBar.min, sizeBar.max)
        overlayView.setTextSizeSp(template.textSizeSp.toFloat())
    }

    private fun startTransparentSticker() {
        baseKind = STICKER_MODE
        currentImageUri = null
        hasImage = true
        restoreBase()
        overlayView.setTextRelPosition(0.5f, 0.5f)
        if (overlayView.getCurrentText().isEmpty()) overlayView.setText("متن شما")

        // متن روشن روی بوم شفاف دیده نمی‌شود؛ پیش‌فرض رنگ تیره
        currentTextColor = Color.BLACK
        overlayView.setTextColor(Color.BLACK)

        val sizeBar = findViewById<SeekBar>(R.id.seekTextSize)
        sizeBar.progress = 32.coerceIn(sizeBar.min, sizeBar.max)
        overlayView.setTextSizeSp(32f)

        Toast.makeText(this, "بوم شفاف ۵۱۲×۵۱۲؛ خروجی استیکر WebP با پس‌زمینه‌ی شفاف ذخیره می‌شود", Toast.LENGTH_LONG).show()
    }

    /** پس‌زمینه‌ی قالب یا بوم شفاف را بدون دست زدن به متن و موقعیت دوباره می‌سازد (بعد از چرخش صفحه). */
    private fun restoreBase() {
        hasImage = true
        if (baseKind == STICKER_MODE) {
            val bmp = Bitmap.createBitmap(STICKER_SIZE, STICKER_SIZE, Bitmap.Config.ARGB_8888)
            overlayView.setShowChecker(true)
            overlayView.setImage(bmp, keepPosition = true)
        } else {
            val template = ImageTemplates.all.getOrNull(baseKind) ?: return
            overlayView.setShowChecker(false)
            overlayView.setImage(ImageTemplates.render(template), keepPosition = true)
        }
    }

    private fun saveImage() {
        val finalBitmap = overlayView.renderFinalBitmap()
        if (finalBitmap == null) {
            Toast.makeText(this, "ابتدا یک عکس انتخاب کنید", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val isSticker = baseKind == STICKER_MODE
            val parentDir = getExternalFilesDir(null) ?: filesDir
            val dir = if (isSticker) File(parentDir, "Stickers") else parentDir
            if (!dir.exists() && !dir.mkdirs()) throw IllegalStateException("پوشه‌ی ذخیره‌سازی ساخته نشد")
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
            val extension = if (isSticker) "webp" else "png"
            val mime = if (isSticker) "image/webp" else "image/png"
            val prefix = if (isSticker) "sticker_512x512" else "image_text"
            var file = File(dir, "${prefix}_${stamp}.$extension")
            var counter = 1
            while (file.exists()) {
                file = File(dir, "${prefix}_${stamp}_$counter.$extension")
                counter++
            }
            FileOutputStream(file).use { out ->
                val format = if (isSticker) Bitmap.CompressFormat.WEBP_LOSSLESS else Bitmap.CompressFormat.PNG
                if (!finalBitmap.compress(format, 100, out)) throw IllegalStateException("تبدیل فایل ناموفق بود")
            }

            Toast.makeText(
                this,
                if (isSticker) "استیکر شفاف WebP ذخیره شد؛ در پوشه‌ی Stickers" else "تصویر ذخیره شد",
                Toast.LENGTH_LONG
            ).show()

            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(shareIntent, if (isSticker) "اشتراک‌گذاری استیکر" else "اشتراک‌گذاری عکس"))
        } catch (e: Exception) {
            Toast.makeText(this, "خطا در ذخیره‌ی فایل: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("has_image", hasImage)
        outState.putInt("base_kind", baseKind)
        currentImageUri?.toString()?.let { outState.putString("image_uri", it) }
        overlayView.saveState(outState)
        outState.putInt("text_color", currentTextColor)
        outState.putInt("text_size", findViewById<SeekBar>(R.id.seekTextSize).progress)
        super.onSaveInstanceState(outState)
    }
}
