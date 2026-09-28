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

    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            currentImageUri = uri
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

        findViewById<ImageButton>(R.id.btnBackEditor).setOnClickListener { finish() }

        findViewById<Button>(R.id.btnPickImage).setOnClickListener {
            pickImageLauncher.launch("image/*")
        }

        findViewById<Button>(R.id.btnAddText).setOnClickListener { showTextInputDialog() }

        val sizeBar = findViewById<SeekBar>(R.id.seekTextSize)
        savedInstanceState?.getInt("text_size", 32)?.let { sizeBar.progress = it.coerceIn(sizeBar.min, sizeBar.max) }
        sizeBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, progress: Int, fromUser: Boolean) {
                overlayView.setTextSizeSp(progress.coerceAtLeast(10).toFloat())
            }
            override fun onStartTrackingTouch(sb: SeekBar) {}
            override fun onStopTrackingTouch(sb: SeekBar) {}
        })

        setupColorSwatches()

        findViewById<Button>(R.id.btnSaveImage).setOnClickListener { saveImage() }

        // در اولین باز شدن صفحه انتخاب‌گر عکس نمایش داده می‌شود؛ بعد از rotation همان عکس بازسازی می‌شود.
        if (currentImageUri == null && savedInstanceState == null) pickImageLauncher.launch("image/*")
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
            gravity = Gravity.TOP or Gravity.END
            textDirection = View.TEXT_DIRECTION_RTL
            typeface = textTypeface
        }

        AlertDialog.Builder(this)
            .setTitle("متن روی عکس")
            .setView(input)
            .setPositiveButton("تایید") { _, _ -> overlayView.setText(input.text.toString()) }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun saveImage() {
        val finalBitmap = overlayView.renderFinalBitmap()
        if (finalBitmap == null) {
            Toast.makeText(this, "ابتدا یک عکس انتخاب کنید", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val dir = getExternalFilesDir(null) ?: filesDir
            if (!dir.exists()) dir.mkdirs()
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
            var file = File(dir, "image_text_${stamp}.png")
            var counter = 1
            while (file.exists()) {
                file = File(dir, "image_text_${stamp}_$counter.png")
                counter++
            }
            FileOutputStream(file).use { out -> finalBitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }

            Toast.makeText(this, "عکس ذخیره شد", Toast.LENGTH_LONG).show()

            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(shareIntent, "اشتراک‌گذاری عکس"))
        } catch (e: Exception) {
            Toast.makeText(this, "خطا در ذخیره‌ی عکس: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("has_image", hasImage)
        currentImageUri?.toString()?.let { outState.putString("image_uri", it) }
        overlayView.saveState(outState)
        outState.putInt("text_color", currentTextColor)
        outState.putInt("text_size", findViewById<SeekBar>(R.id.seekTextSize).progress)
        super.onSaveInstanceState(outState)
    }
}
