package com.example.persianfontkeyboard

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * کتابخانه‌ی خروجی‌های استودیوی عکس. خروجی‌ها قابل مشاهده، اشتراک، ارسال
 * به «عکس‌های دریافتی من» و حذف هستند.
 */
class ImageStudioLibraryActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_RECEIVED = "image_library_received"
        fun receivedDir(context: android.content.Context): File =
            File(context.filesDir, "ReceivedImages")
    }

    private var receivedOnly = false
    private lateinit var listRoot: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        receivedOnly = intent.getBooleanExtra(EXTRA_RECEIVED, false)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 12, 16, 12)
        }
        val title = TextView(this).apply {
            text = if (receivedOnly) "عکس‌های دریافتی من" else "عکس‌ها و استیکرهای ساخته‌شده"
            textSize = 20f
            setPadding(0, 8, 0, 12)
        }
        root.addView(title)
        val nav = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        nav.addView(Button(this).apply {
            text = "ساخته‌شده‌های من"
            setOnClickListener {
                startActivity(Intent(this@ImageStudioLibraryActivity, ImageStudioLibraryActivity::class.java))
                finish()
            }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        nav.addView(Button(this).apply {
            text = "دریافتی‌های من"
            setOnClickListener {
                startActivity(Intent(this@ImageStudioLibraryActivity, ImageStudioLibraryActivity::class.java)
                    .putExtra(EXTRA_RECEIVED, true))
                finish()
            }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(nav)
        val scroll = ScrollView(this)
        listRoot = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(listRoot)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        refreshList()
    }

    private fun outputFiles(): List<File> {
        val base = getExternalFilesDir(null) ?: filesDir
        if (receivedOnly) {
            val dir = receivedDir(this)
            return dir.listFiles()?.filter { it.isFile && it.extension.lowercase() in listOf("png", "webp", "jpg", "jpeg") }
                ?.sortedByDescending { it.lastModified() } ?: emptyList()
        }
        val received = receivedDir(this).absolutePath
        return (base.walkTopDown().maxDepth(3).filter {
            it.isFile && it.absolutePath != received &&
                it.extension.lowercase() in listOf("png", "webp", "jpg", "jpeg") &&
                (it.name.startsWith("image_text_") || it.name.startsWith("sticker_") || it.parentFile?.name == "Stickers")
        }.toList()).sortedByDescending { it.lastModified() }
    }

    /** بندانگشتی کوچک؛ باز کردن عکس‌های بزرگ با اندازهٔ کامل در لیست باعث کمبود حافظه و کرش می‌شد. */
    private fun decodeThumb(file: File): android.graphics.Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            var sample = 1
            while (bounds.outWidth / sample > 320 || bounds.outHeight / sample > 320) sample *= 2
            BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
        } catch (_: Throwable) {
            null
        }
    }

    private fun refreshList() {
        listRoot.removeAllViews()
        val files = outputFiles()
        if (files.isEmpty()) {
            listRoot.addView(TextView(this).apply {
                text = if (receivedOnly) "هنوز عکسی دریافت نکرده‌اید." else "هنوز عکس یا استیکری نساخته‌اید."
                textSize = 16f
                gravity = Gravity.CENTER
                setPadding(12, 36, 12, 36)
            })
            return
        }
        files.forEach { file ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(6, 8, 6, 8)
            }
            val preview = ImageView(this).apply {
                setImageBitmap(decodeThumb(file))
                scaleType = ImageView.ScaleType.CENTER_CROP
                contentDescription = file.name
            }
            card.addView(preview, LinearLayout.LayoutParams(dp(76), dp(76)))
            val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(10, 0, 0, 0) }
            column.addView(TextView(this).apply { text = file.name; textSize = 12f })
            val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            actions.addView(Button(this@ImageStudioLibraryActivity).apply {
                text = "مشاهده"
                setOnClickListener { openFile(file) }
            })
            actions.addView(Button(this@ImageStudioLibraryActivity).apply {
                text = "اشتراک"
                setOnClickListener { shareFile(file) }
            })
            if (!receivedOnly) actions.addView(Button(this@ImageStudioLibraryActivity).apply {
                text = "ارسال"
                setOnClickListener { sendToReceived(file) }
            })
            actions.addView(Button(this@ImageStudioLibraryActivity).apply {
                text = "حذف"
                setOnClickListener {
                    AlertDialog.Builder(this@ImageStudioLibraryActivity)
                        .setMessage("این فایل حذف شود؟")
                        .setNegativeButton("انصراف", null)
                        .setPositiveButton("حذف") { _, _ ->
                            if (file.delete()) refreshList()
                            else Toast.makeText(this@ImageStudioLibraryActivity, "حذف فایل ناموفق بود", Toast.LENGTH_SHORT).show()
                        }.show()
                }
            })
            column.addView(actions)
            card.addView(column, LinearLayout.LayoutParams(0, -2, 1f))
            listRoot.addView(card)
            val divider = View(this).apply { setBackgroundColor(0x33808080) }
            listRoot.addView(divider, LinearLayout.LayoutParams(-1, dp(1)))
        }
    }

    private fun openFile(file: File) {
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, if (file.extension.equals("webp", true)) "image/webp" else "image/*")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
        } catch (e: Exception) {
            Toast.makeText(this, "نمایشگر مناسبی پیدا نشد: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun shareFile(file: File) {
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type = if (file.extension.equals("webp", true)) "image/webp" else "image/*"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }, "اشتراک‌گذاری تصویر"))
        } catch (e: Exception) {
            Toast.makeText(this, "اشتراک‌گذاری ناموفق بود: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun sendToReceived(source: File) {
        try {
            val dir = receivedDir(this)
            if (!dir.exists() && !dir.mkdirs()) error("ساخت پوشه ناموفق بود")
            var target = File(dir, source.name)
            var i = 1
            while (target.exists()) {
                target = File(dir, "${source.nameWithoutExtension}_$i.${source.extension}")
                i++
            }
            FileInputStream(source).use { input ->
                FileOutputStream(target).use { output -> input.copyTo(output) }
            }
            Toast.makeText(this, "به عکس‌های دریافتی من ارسال شد", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "ارسال ناموفق بود: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
